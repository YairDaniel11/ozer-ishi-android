package il.ozerishi;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * הבנה כללית של בקשה, כשהכללים (שמכירים ניסוחים) לא זיהו אותה: כל מילה מתורגמת למושג ({@link Lexicon}, בכל הטיה),
 * הנושא מזוהה לפי מה שיש בטלפון (זמר, שיר, איש קשר, אפליקציה, תפילה), והפעולה נבחרת לפי המושגים - בלי תלות בסדר המילים.
 * התוצאה היא אותה בקשה בניסוח שהכללים מכירים ({@link Guess#canon}), כך שכל האישורים (חיוג, הודעה) נשארים כמו שהם.
 * <p>
 * כמה זה בטוח ({@link Guess#conf}): מילה שלא הוסברה מורידה, ומשפט שמספר על מה שהיה הוא לא בקשה. {@link #RUN} ומעלה -
 * מבצעים; {@link #OFFER} ומעלה - מציעים; פחות מזה - "לא הבנתי". טהור (בלי Android), הבדיקות ב-UnderstandTest.
 */
final class Understand {
    static final double RUN = 0.66, OFFER = 0.45;

    /** מה יש בטלפון. רשימה ריקה = לא ידוע. */
    static final class World {
        List<Name> people = new ArrayList<>(), artists = new ArrayList<>(), songs = new ArrayList<>(), apps = new ArrayList<>(), players = new ArrayList<>(), prayers = new ArrayList<>();
        /** הזמר מהתשובה הקודמת ("עוד שירים שלו"), או null. */
        String lastArtist;
        /** כל השירים וכל הזמרים שבטלפון: לכל בקשה נבחרים מהם המועמדים (songs, artists). */
        NameFinder songFinder, artistFinder;
        String siddurApp = SiddurLink.APP;
        /** אפליקציית "ספרים" מותקנת ומחוברת. */
        boolean seforimApp;
        Calendar now = Calendar.getInstance();
    }

    /** שם מוכן להשוואה. */
    static final class Name {
        final String name, all;
        final String[] words;
        /** לשיר - הזמר. */
        final String by;

        Name(String name, String by) {
            this.name = name;
            this.by = by;
            List<String> w = new ArrayList<>();
            StringBuilder b = new StringBuilder();
            for (String s : name.split("[\\s\\-–_.,()\"׳'״|/]+")) {
                String f = Lexicon.fold(s);
                if (f.length() == 0) continue;
                w.add(f);
                b.append(f);
            }
            words = w.toArray(new String[0]);
            all = b.toString();
        }
    }

    static final class Guess {
        final String intent, canon;
        double conf;
        /** הנושא שזוהה (לשאלה קצרה), או null. */
        String about;

        Guess(String intent, String canon, double conf) {
            this.intent = intent;
            this.canon = canon;
            this.conf = conf;
        }

        @Override public String toString() {
            return intent + " " + String.format(java.util.Locale.ROOT, "%.2f", conf) + " " + canon;
        }
    }

    private static final class Tok {
        String raw, f;
        Set<String> c = Collections.emptySet();
        int clause;
        /** זוהה לפי הצליל ולא במדויק. */
        boolean heard, filler, story, now;
    }

    /** שם שנמצא במשפט: מהמילה from עד to (לא כולל). */
    static final class Hit {
        Name name;
        int from, to;
        double sim;
        /** רק מילה אחת מהשם נאמרה ("ברזילי"). */
        boolean partial;
        String said;
    }

    private final World w;
    private final List<Tok> t = new ArrayList<>();
    private final List<Guess> out = new ArrayList<>();
    private int clauses;

    private Understand(World w) {
        this.w = w;
    }

    /** כל הפירושים, הבטוח קודם. */
    static List<Guess> read(String raw, World w) {
        Understand u = new Understand(w);
        String text = AssistantBase.whenFree(raw.trim());
        if (w.songFinder != null) {
            List<String> said = new ArrayList<>();
            for (String x : text.split("[\\s\\-–_.,;:!?()\"״|/]+")) {
                String f = Lexicon.fold(x);
                if (f.length() > 0) said.add(f);
            }
            w.songs = w.songFinder.near(said);
            w.artists = w.artistFinder.near(said);
        }
        u.tokens(text);
        if (u.t.isEmpty() || u.t.size() > 24) return u.out;
        u.guess();
        Collections.sort(u.out, new Comparator<Guess>() {
            @Override public int compare(Guess a, Guess b) { return Double.compare(b.conf, a.conf); }
        });
        return u.out;
    }

    /**
     * יש במשפט שם עצם או מעשה שאינם של הטלפון ("האופניים", "הלהבה", "נשבר"). כללים שדי להם במילה אחת ("פנס", "תנמיך")
     * לא מבצעים אז דבר; בלי זה כל משפט כזה היה צריך להיכנס לרשימה של יוצאים מהכלל.
     */
    static boolean foreign(String s) {
        for (String x : s.split("[\\s,.;:!?\"״]+")) {
            String f = Lexicon.fold(x);
            if (f.length() < 3 || number(x) || x.length() > 2 && number(x.substring(1))) continue;
            if (Lexicon.story(f) && !Lexicon.filler(f)) return true;
            if (Lexicon.filler(f) || !Lexicon.exact(f).isEmpty() || !Lexicon.heard(f).isEmpty() || !Lexicon.typo(f).isEmpty()) continue;
            if (f.charAt(0) == 'ו' && Lexicon.filler(f.substring(1))) continue;
            return true;
        }
        return false;
    }

    /** יש מילה של נגינה: כדאי לחכות לרשימת השירים. */
    static boolean musical(String s) {
        for (String x : s.split("[\\s,.;:!?]+")) {
            Set<String> c = Lexicon.exact(Lexicon.fold(x));
            if (c.contains("PLAY") || c.contains("HEAR") || c.contains("SONG")) return true;
        }
        return false;
    }

    /** כמה לחכות לרשימת השירים כשהבקשה לא הובנה בלעדיה: מעט, כשהיא מתחילה במילה מוכרת של פקודה אחרת ("גבה את אנשי הקשר"). */
    static long songsWait(String s) {
        if (musical(s)) return 8000;
        for (String x : s.split("[\\s,.;:!?]+")) {
            String f = Lexicon.fold(x);
            if (f.length() > 0 && !Lexicon.filler(f)) return Lexicon.exact(f).isEmpty() ? 3000 : 800;
        }
        return 3000;
    }

    // ---------- מילים ----------

    private void tokens(String raw) {
        String s = AssistantBase.heardFixes(raw.trim()).replace('־', ' ').replaceAll("(?<=[א-ת])-(?=[\\dא-ת])", " ").replaceAll("(?<=[א-ת])(?=\\d)|(?<=\\d)(?=[א-ת])", " ");
        int clause = 0;
        for (String part : s.split("\\s+")) {
            String x = part.replaceAll("^[,.;!?\"'׳״()]+|[,.;!?\"״()]+$", "");
            if (part.matches("^[,;.!?].*")) clause++;
            String f = Lexicon.fold(x);
            if (f.length() > 0) {
                Tok k = new Tok();
                k.raw = x;
                k.f = f;
                k.clause = clause;
                k.c = Lexicon.exact(f);
                k.filler = Lexicon.filler(f);
                k.story = Lexicon.story(f);
                k.now = Lexicon.present(f);
                String[] two = k.c.isEmpty() && !k.filler && !k.story ? glued(x, f) : null;
                if (two != null) {
                    for (String y : two) {
                        Tok z = new Tok();
                        z.raw = y;
                        z.f = Lexicon.fold(y);
                        z.clause = clause;
                        z.c = Lexicon.exact(z.f);
                        z.filler = Lexicon.filler(z.f);
                        z.now = Lexicon.present(z.f);
                        t.add(z);
                    }
                    if (part.matches(".*[,;.!?]$")) clause++;
                    continue;
                }
                if (k.c.isEmpty() && !k.filler && !k.story && !number(x) && !(x.length() > 2 && number(x.substring(1)))) {
                    k.c = Lexicon.heard(f);
                    if (k.c.isEmpty()) k.c = Lexicon.typo(f);
                    k.heard = !k.c.isEmpty();
                }
                t.add(k);
            }
            if (part.matches(".*[,;.!?]$")) clause++;
        }
        clauses = clause + 1;
        // שתי מילים שהן אחת: "בלו טוס", "ווי פי"
        for (int i = 0; i + 1 < t.size(); i++) {
            Tok a = t.get(i), b = t.get(i + 1);
            if (!a.c.isEmpty() && !b.c.isEmpty() || a.f.length() > 5 || b.f.length() > 5) continue;
            String j = a.f + b.f;
            Set<String> c = Lexicon.exact(j);
            if (c.isEmpty()) c = Lexicon.heard(j);
            if (c.isEmpty() || !c.contains("BT") && !c.contains("WIFI") && !c.contains("TIMER")) continue;
            a.raw += b.raw;
            a.f = j;
            a.c = c;
            a.filler = false;
            t.remove(i + 1);
        }
        // "לא על צלצול", "במקום צלצול" - מה שלא רוצים
        for (int i = 0; i < t.size(); i++) {
            int n = 0;
            if (t.get(i).f.equals("במקומ")) n = 2;
            else if (t.get(i).f.equals("לא") && i + 2 < t.size() && t.get(i + 1).f.equals("על")) n = 3;
            for (; n > 0 && i < t.size() && t.size() > 1; n--) t.remove(i);
        }
        // כינוי ("הוא") מספר רק כשאחריו פועל: "הוא שאל", "הוא תמיד מרים", ולא "מתי הוא בא", "כמה דקות הוא פה"
        if (t.size() > 1 && t.get(0).c.contains("TRIED") && t.get(0).f.equals("צלצלו")) t.get(0).c = Collections.singleton("CALL"); // בקשה ברבים
        for (int i = 1; i < t.size(); i++) if (t.get(i).f.matches("שהי[הו]|שהיתה") && t.get(i - 1).c.contains("SONG")) {
            t.get(i).story = false; // "השיר שהיה לפני כן"
            t.get(i).filler = true;
        }
        for (int i = 0; i < t.size(); i++) {
            Tok k = t.get(i);
            if (k.story && k.filler && (i > 0 && (t.get(i - 1).c.contains("Q") || t.get(i - 1).c.contains("WHEN"))
                    || i == t.size() - 1 || t.get(i + 1).filler && !t.get(i + 1).story)) k.story = false;
            // "אם לא קשה לך", "אם לא אכפת לך"
            if (k.c.contains("NEG") && i > 0 && t.get(i - 1).f.equals("אמ")) {
                k.c = Collections.emptySet();
                k.filler = true;
            }
        }
        // שם מדויק מהטלפון קודם למילה שרק נשמעת כמו מושג ("מקהלת" / "מכולת")
        for (List<Name> l : java.util.Arrays.asList(w.artists, w.songs, w.apps, w.people)) for (Name n : l) {
            if (n.words.length < 2) continue;
            for (int i = 0; i + n.words.length <= t.size(); i++) {
                boolean all = true;
                for (int j = 0; j < n.words.length && all; j++) all = t.get(i + j).f.equals(n.words[j]) || j == 0 && t.get(i).f.length() == n.words[0].length() + 1 && t.get(i).f.endsWith(n.words[0]);
                for (int j = 0; j < n.words.length && all; j++) if (t.get(i + j).heard) {
                    t.get(i + j).c = Collections.emptySet();
                    t.get(i + j).heard = false;
                }
            }
        }
    }

    /** מילים שנדבקו בהקלדה: "הודעהלדני", "רשימתקניות", "מסךגבוהה". שני החלקים צריכים להיות מוכרים. null = לא. */
    private String[] glued(String x, String f) {
        if (f.length() < 6 || x.length() != f.length() || knownName(f)) return null;
        for (int i = f.length() - 2; i >= 2; i--) {
            String a = f.substring(0, i), b = f.substring(i);
            boolean na = knownName(a), nb = knownName(b);
            if ((a.length() >= 3 && !Lexicon.exact(a).isEmpty() || na) && (b.length() >= 3 && !Lexicon.exact(b).isEmpty() || nb)
                    && (na || nb || a.length() >= 3 && b.length() >= 4)) return new String[]{x.substring(0, i), x.substring(i)};
        }
        return null;
    }

    private Set<String> nameWords;

    private boolean knownName(String f) {
        if (nameWords == null) {
            nameWords = new HashSet<>();
            for (List<Name> l : java.util.Arrays.asList(w.people, w.artists, w.apps, w.songs)) for (Name n : l) for (String x : n.words) if (x.length() >= 3) nameWords.add(x);
        }
        return nameWords.contains(f) || f.length() > 3 && PRE.indexOf(f.charAt(0)) >= 0 && nameWords.contains(f.substring(1));
    }

    private boolean has(String... any) {
        return at(any) >= 0;
    }

    private int at(String... any) {
        for (int i = 0; i < t.size(); i++) for (String c : any) if (t.get(i).c.contains(c)) return i;
        return -1;
    }

    private void mark(Set<Integer> used, String... any) {
        for (int i = 0; i < t.size(); i++) for (String c : any) if (t.get(i).c.contains(c)) used.add(i);
    }

    private Set<Integer> used(String... any) {
        Set<Integer> u = new HashSet<>();
        mark(u, any);
        return u;
    }

    private static void span(Set<Integer> used, Hit h) {
        for (int i = h.from; i < h.to; i++) used.add(i);
    }

    /** כמה המשפט נשאר לא מוסבר. main = המילים של הפעולה (לדעת באיזה חלק של המשפט היא). */
    private double unexplained(Set<Integer> used) {
        Set<Integer> mainClause = new HashSet<>();
        for (int i : used) mainClause.add(t.get(i).clause);
        double same = 0, other = 0, heard = 0;
        int content = 0;
        for (Tok k : t) if (!k.filler) content++;
        for (int i = 0; i < t.size(); i++) {
            Tok k = t.get(i);
            boolean in = mainClause.contains(k.clause);
            if (used.contains(i)) {
                if (k.heard) heard += 0.05;
                continue;
            }
            if (k.story) {
                if (in) same += 0.45;
                else other += 0.03;
                continue;
            }
            if (k.filler || k.c.contains("TIME") && !k.heard) continue;
            if (k.c.contains("NEG")) {
                if (in) same += 0.35;
                continue;
            }
            if (k.c.contains("BLOCK")) {
                same += 0.4;
                continue;
            }
            double cost = k.f.length() <= 2 ? 0.06 : (k.c.isEmpty() ? 0.17 : 0.13) * (content <= 2 ? 1.8 : content == 3 ? 1.35 : 1);
            if (in) same += cost;
            else other += cost * (used.size() == 1 ? 1 : 0.4);
        }
        return same + Math.min(0.28, other) + Math.min(0.1, heard);
    }

    private static final Set<String> ASKS = new HashSet<>(java.util.Arrays.asList("Q", "WHEN", "WHO", "WHERE", "UNTIL"));

    private Guess add(String intent, String canon, double base, Set<Integer> used) {
        // הפועל היחיד בהווה ("אבא כותב", "לא שומעים"): תיאור ולא בקשה
        boolean now = false, order = false;
        for (int i : used) {
            Tok k = t.get(i);
            if (k.now) now = true;
            else if (Lexicon.verb(k.f) || !Collections.disjoint(k.c, ASKS)) order = true;
        }
        if (now && !order && !t.get(0).now) base -= 0.15;
        Guess g = new Guess(intent, canon, base - unexplained(used));
        out.add(g);
        return g;
    }

    // ---------- שמות מהטלפון ----------

    private static final String PRE = "לבמהושכ";

    /** השם הכי דומה במשפט, או null. strict = שמות קצרים ("אבי", "דני") רק בדיוק. */
    private Hit find(List<Name> names, boolean partial, double min) {
        Hit best = null;
        for (Name n : names) {
            if (n.words.length == 0 || n.all.length() < 2) continue;
            int k = n.words.length;
            for (int len = Math.max(1, k - 1); len <= k + 1; len++) {
                for (int i = 0; i + len <= t.size(); i++) {
                    StringBuilder b = new StringBuilder();
                    for (int j = i; j < i + len; j++) b.append(t.get(j).f);
                    double s = like(b.toString(), n.all, k);
                    if (len == k && s < 1 && k > 1) s = Math.max(s, byWords(i, n));
                    if (len == k + 1 && k > 1 && s < 0.9) { // "הרדיו של קול ברמה"
                        StringBuilder z = new StringBuilder();
                        for (int j = i; j < i + len; j++) if (!t.get(j).f.equals("של")) z.append(t.get(j).f);
                        if (z.length() < b.length()) s = Math.max(s, like(z.toString(), n.all, k) - 0.03);
                    }
                    if (s >= min && (best == null || s > best.sim || s == best.sim && n.all.length() > best.name.all.length())) best = hit(n, i, i + len, s, false);
                }
            }
        }
        if (partial && (best == null || best.sim < 0.85)) {
            for (Name n : names) {
                if (n.words.length < 2) continue;
                for (String x : n.words) {
                    if (x.length() < 3 || Lexicon.filler(x) || !Lexicon.exact(x).isEmpty()) continue;
                    for (int i = 0; i < t.size(); i++) {
                        double s = like(t.get(i).f, x, 1) * 0.94;
                        if (s >= min && (best == null || s > best.sim)) best = hit(n, i, i + 1, s, true);
                    }
                }
            }
        }
        return best;
    }

    private Hit hit(Name n, int from, int to, double s, boolean partial) {
        Hit h = new Hit();
        h.name = n;
        h.from = from;
        h.to = to;
        h.sim = s;
        h.partial = partial;
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to; i++) b.append(i > from ? " " : "").append(t.get(i).raw);
        h.said = b.toString();
        return h;
    }

    private double byWords(int i, Name n) {
        double s = 0;
        for (int j = 0; j < n.words.length; j++) {
            double x = like(t.get(i + j).f, n.words[j], 1);
            if (x < 0.6) return 0;
            s += x;
        }
        return s / n.words.length * 0.98;
    }

    /** 1 = אותו שם; אות שימוש בתחילת המילה לא נחשבת. */
    static double like(String said, String name, int words) {
        double s = raw(said, name);
        if (name.equals("הבית") && said.equals("הביתה")) return 0.97;
        if (s < 1 && said.length() > 2 && PRE.indexOf(said.charAt(0)) >= 0) {
            s = Math.max(s, raw(said.substring(1), name));
            if (said.length() > 4 && PRE.indexOf(said.charAt(1)) >= 0) s = Math.max(s, raw(said.substring(2), name) - 0.02);
        }
        return s;
    }

    private static double raw(String a, String b) {
        if (a.equals(b)) return 1;
        int la = a.length(), lb = b.length();
        // שם קצר - רק בדיוק: "דני" ו"דוד" דומים לכל דבר
        if (lb <= 3 || Math.abs(la - lb) > 3) return 0;
        double cost = distance(a, b);
        double s = 1 - cost / Math.max(la, lb) * 1.25;
        return lb == 4 && cost > 0.5 ? 0 : s;
    }

    /** מרחק עריכה שבו אותיות שנשמעות אותו דבר ואמות קריאה עולות מעט. */
    static double distance(String a, String b) {
        int n = a.length(), m = b.length();
        double[] p = new double[m + 1], q = new double[m + 1];
        for (int j = 1; j <= m; j++) p[j] = p[j - 1] + gap(b, j - 1);
        for (int i = 1; i <= n; i++) {
            char x = a.charAt(i - 1);
            q[0] = p[0] + gap(a, i - 1);
            for (int j = 1; j <= m; j++) {
                char y = b.charAt(j - 1);
                double sub = p[j - 1] + (x == y ? 0 : Lexicon.cls(x) == Lexicon.cls(y) ? 0.25 : vowel(x) && vowel(y) ? 0.4 : x == 'ב' && y == 'ו' || x == 'ו' && y == 'ב' ? 0.4 : 1);
                q[j] = Math.min(sub, Math.min(p[j] + gap(a, i - 1), q[j - 1] + gap(b, j - 1)));
            }
            double[] z = p;
            p = q;
            q = z;
        }
        return p[m];
    }

    private static boolean vowel(char c) {
        return c == 'ו' || c == 'י' || c == 'א' || c == 'ה' || c == 'ע';
    }

    private static double gap(String s, int i) {
        char c = s.charAt(i);
        return i > 0 && s.charAt(i - 1) == c ? 0.25 : vowel(c) ? 0.35 : 1;
    }

    // ---------- טקסט חופשי ----------

    /** המילים שלא נוצלו, כמו שנאמרו ולפי הסדר. dropFiller = בלי מילות נימוס בקצוות. */
    private String rest(Set<Integer> used, boolean dropFiller) {
        int a = 0, b = t.size();
        List<Integer> keep = new ArrayList<>();
        for (int i = a; i < b; i++) if (!used.contains(i)) keep.add(i);
        if (dropFiller) {
            while (!keep.isEmpty() && edge(t.get(keep.get(0)))) keep.remove(0);
            while (!keep.isEmpty() && edge(t.get(keep.get(keep.size() - 1)))) keep.remove(keep.size() - 1);
        }
        StringBuilder s = new StringBuilder();
        for (int i : keep) s.append(s.length() > 0 ? " " : "").append(t.get(i).raw);
        return s.toString();
    }

    private static final Set<String> EDGE = new HashSet<>();

    static {
        for (String x : ("בבקשה נא אנא תודה רבה סליחה מחילה צדיק נשמה חביבי יישר ישר כוח כח רגע עכשיו כבר מהר לי לנו לך אותי אותנו אותו אותה אותם אותן את של אני אנחנו רוצה רוצים צריך צריכים מבקש אבקש"
                + " אשמח תוכל אפשר יכול אולי זה זאת הזה ממך על ש גם ו כל מה דבר לא_לשכוח טובה טובך בטובך לשכוח אשכח שוכח").split(" ")) EDGE.add(Lexicon.fold(x));
    }

    private static boolean edge(Tok k) {
        return EDGE.contains(k.f);
    }

    /** מילות הנימוס שסביב הפועל שייכות אליו ("תרשום לי בבקשה"). */
    private void around(Set<Integer> used, int i) {
        for (int j = i + 1; j < t.size() && edge(t.get(j)) && t.get(j).clause <= t.get(i).clause + 1; j++) used.add(j);
        for (int j = i - 1; j >= 0 && (edge(t.get(j)) || t.get(j).filler) && t.get(j).clause == t.get(i).clause; j--) used.add(j);
    }

    // ---------- הפירושים ----------

    private void guess() {
        boolean story = false;
        for (Tok k : t) if (k.story) story = true;
        for (Tok k : t) if (!k.story && !k.c.isEmpty()) story = false;
        if (story) {
            names(false);
            return;
        }
        free();
        phone();
        music();
        siddur();
        apps();
        times();
        numbers();
        books();
        files();
        table();
        names(true);
    }

    /** תזכורת, שעון, טיימר, פתק, קניות: פעולה ועוד תוכן חופשי. */
    private void free() {
        int remind = at("REMIND"), wake = at("WAKE", "ALARM"), note = at("NOTE"), write = at("WRITE", "KEEP"), shop = at("SHOP"), add = at("ADD", "WRITE", "PUT", "KEEP");
        String when;
        if (remind >= 0 && !has("DELETE")) {
            Set<Integer> u = new HashSet<>();
            u.add(remind);
            around(u, remind);
            String body = clock(rest(u, true), w.now);
            if (HebNum.parseWhen(body, w.now) != null) out.add(new Guess("reminder_add", "תזכיר לי " + body, 0.9 - storyBefore(remind)));
        } else if (at("REMINDER") >= 0 && !has("DELETE", "SHOW", "Q", "KNOW", "READALOUD")) {
            int i = at("REMINDER");
            Set<Integer> u = used("REMINDER", "PUT", "ADD", "WRITE");
            around(u, i);
            String body = clock(rest(u, true), w.now);
            if (body.length() > 0 && HebNum.parseWhen(body, w.now) != null) {
                // "... תזכורת בשעה שבע" אחרי משפט ארוך: אולי המילה סתם נשמעה בתוכו. מציעים, ולא קובעים
                out.add(new Guess("reminder_add", "תזכיר לי " + body, i >= 5 && at("PUT", "ADD", "WRITE", "WHEN") < 0 ? 0.6 : 0.85));
            }
        }
        // "אני קם כל יום בחמש" אינה בקשה; "מחר אני קם בשש, תדאג שאקום" - כן
        for (int i = wake; i >= 0 && i < t.size() && t.get(wake).now && !has("ALARM"); i++) if (t.get(i).c.contains("WAKE") && !t.get(i).now) wake = i;
        if (wake >= 0 && !has("ALARM") && t.get(wake).now) wake = -1;
        if (wake >= 0 && !has("DELETE", "SHOW", "OFF", "STOP") && remind < 0) {
            Set<Integer> u = used("WAKE", "ALARM", "CLOCK", "PUT", "ACTIVATE", "SHABBATX");
            when = time(u);
            if (when != null) {
                boolean people = has("Q", "WHEN", "KNOW");
                double c = 0.95 - 0.5 * unexplained(u) - (people ? 0.3 : 0);
                out.add(new Guess("alarm_set", "תעיר אותי " + when, c));
            } else if (has("SHOW", "KNOW", "Q", "LIST", "WHEN") || t.size() <= 3 && has("ALARM") && plural("ALARM")) {
                mark(u, "SHOW", "KNOW", "Q", "LIST", "WHEN", "WAKE", "NEXT");
                drop(u, "מכוונים מכוונות מכוון פעילים פעילות קבועים קבועות מוגדרים מוגדר הוגדרו כיוונתי קבעתי");
                add("alarms_show", "אילו שעונים מעוררים יש לי", 0.9, u);
            }
        }
        // "עשר דקות תצפצף לי", "למדוד עשרים דקות", "טיימר לביצה, תשע דקות"
        if (has("MEASURE", "BEEP", "TIMER") && !has("DELETE", "STOP", "Q")) {
            Set<Integer> u = used("MEASURE", "BEEP", "TIMER", "PUT", "ACTIVATE", "TIME");
            String d = duration(u);
            if (d != null) out.add(new Guess("timer", "טיימר ל-" + d, 0.95 - 0.4 * unexplained(u)));
        }
        // "שבע דקות על השעון"
        if (has("CLOCK") && (word("דקות") || word("דקה")) && !has("MEASURE", "BEEP", "TIMER", "WAKE", "ALARM", "Q", "WHEN", "OPEN", "DELETE")) {
            Set<Integer> u = used("CLOCK", "PUT", "ACTIVATE", "TIME");
            String d = duration(u);
            if (d != null) out.add(new Guess("timer", "טיימר ל-" + d, 0.8 - 0.4 * unexplained(u)));
        }
        // קניות: "ביצים, תוסיף אותן לקניות", "נייר אפיה לרשימת קניות"
        boolean list = shop >= 0 && (has("ADD", "WRITE", "PUT") || has("LIST") || t.get(shop).f.startsWith("ל") && !t.get(shop).heard && t.size() <= 4)
                || has("LIST") && !has("SONG", "BOOK", "NOTE", "PLAYER") && (has("ADD") || t.size() <= 3 && t.get(t.size() - 1).f.equals("לרשימה"));
        boolean told = false;
        for (Tok k : t) if (k.story) told = true;
        if (list && !told && note < 0 && !has("SHOW", "KNOW", "HEAR", "DELETE", "Q", "READALOUD") && !(has("READ") && add < 0)) {
            Set<Integer> u = used("SHOP", "LIST", "ADD", "PUT");
            if (at("ADD") < 0) mark(u, "WRITE", "KEEP");
            for (int i : new ArrayList<>(u)) around(u, i);
            drop(u, "נגמר נגמרה נגמרו אזל אזלה אזלו חסר חסרה חסרים שתהיה שיהיה שיהיו ביקשה ביקש אשתי שלא צריך צריכים חייב חייבים");
            String item = rest(u, true);
            boolean thing = false; // "רשימת הקניות תפתח": פועל אינו מצרך
            for (String x : item.split(" ")) if (!Lexicon.verbForm(x)) thing = true;
            if (thing && item.length() > 1 && item.split(" ").length <= 5) out.add(new Guess("shop_add", "תוסיף " + item + " לרשימת הקניות", add >= 0 || at("ADD") >= 0 ? 0.9 : 0.8));
        }
        // פתק
        if (note < 0 && has("Q", "WHO", "WHEN", "BLOCK")) return;
        if ((shop < 0 || note >= 0) && remind < 0 && !has("DELETE", "SEARCH", "SHOW", "MSG", "SMSV") && (note >= 0 && (write >= 0 || at("ADD", "PUT", "RAISE") >= 0) || write >= 0 && note < 0)) {
            int v = write >= 0 ? write : at("ADD", "PUT", "RAISE");
            Set<Integer> u = used("NOTE", "NEW");
            u.add(v);
            if (t.get(v).c.contains("KEEP") && note < 0) return;
            around(u, v);
            if (note >= 0) around(u, note);
            drop(u, "שאני שוכח לפני בפנים");
            String body = rest(u, true).replaceFirst("^ש(?=ה|א|י|ל|מ)", "");
            Hit who = find(w.people, false, 1);
            boolean toMan = who != null && who.from == v + 1 && t.get(who.from).f.startsWith("ל");
            boolean first = v == 0 || v == t.size() - 1 || t.get(v).clause != t.get(v - 1).clause || v + 1 < t.size() && t.get(v + 1).f.matches("לי|לנו");
            boolean me = word("לי") || word("לנו");
            boolean that = v == 0 && t.size() > 2 && t.get(1).f.startsWith("ש") && t.get(1).c.isEmpty() || v == 0 && t.size() > 2 && t.get(1).f.startsWith("שה");
            double c = note >= 0 ? 0.88 : first && (me || that) ? 0.72 : 0.5;
            if (t.get(v).now) c -= 0.3;
            if (body.length() > 1 && !toMan) out.add(new Guess("note_add", "רשום פתק " + body, c - storyBefore(v)));
        }
    }

    private void drop(Set<Integer> used, String words) {
        Set<String> s = new HashSet<>();
        for (String x : words.split(" ")) s.add(Lexicon.fold(x));
        for (int i = 0; i < t.size(); i++) if (s.contains(t.get(i).f)) used.add(i);
    }

    private double storyBefore(int i) {
        for (int j = 0; j < i; j++) if (t.get(j).story && t.get(j).clause == t.get(i).clause) return 0.5;
        return i > 0 && t.get(i - 1).c.contains("NEG") ? 0.5 : 0;
    }

    private boolean plural(String c) {
        int i = at(c);
        return i >= 0 && (t.get(i).f.endsWith("ימ") || t.get(i).f.endsWith("ות"));
    }

    /** השעה שבמשפט, בניסוח ש-HebNum מכיר; מסמן ב-used את המילים שלה. null = אין. */
    private String time(Set<Integer> used) {
        StringBuilder b = new StringBuilder();
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < t.size(); i++) {
            if (used.contains(i) && !t.get(i).c.contains("TIME") || !timeWord(i)) continue;
            b.append(b.length() > 0 ? " " : "").append(t.get(i).raw);
            idx.add(i);
        }
        if (idx.isEmpty()) return null;
        String s = clock(b.toString(), w.now);
        HebNum.When x = HebNum.parseWhen(s, w.now, true);
        if (x == null) {
            s = clock("ב" + (Character.isDigit(s.charAt(0)) ? "-" : "") + s.replaceFirst("^[לב]-?(?=\\d)", ""), w.now);
            x = HebNum.parseWhen(s, w.now, true);
        }
        if (x == null) return null;
        used.addAll(idx);
        return s;
    }

    private static final Set<String> TIME_WORDS = new HashSet<>();

    static {
        for (String x : ("מחר מחרתיים היום בעוד עוד עשרה בבוקר בערב בלילה בצהריים צהריים הצהריים אחרי אחה\"צ וחצי ורבע רבע חצי פחות שעה שעות שעתיים דקה דקות בשעה לשעה שעה לפנות יום ביום כל ראשון שני שלישי רביעי חמישי שישי"
                + " הבוקר הערב הלילה").split(" ")) TIME_WORDS.add(Lexicon.fold(x));
    }

    private boolean timeWord(int i) {
        String f = t.get(i).f, r = t.get(i).raw;
        if (TIME_WORDS.contains(f) || f.length() > 3 && "בלמה".indexOf(f.charAt(0)) >= 0 && TIME_WORDS.contains(f.substring(1)) || r.matches("[בל]?-?\\d{1,2}([:.]\\d{2})?")) return true;
        return number(r) || r.length() > 2 && "בלוה".indexOf(r.charAt(0)) >= 0 && number(r.substring(1));
    }

    static boolean startsWithNumber(String rest) {
        String s = rest.trim();
        return s.length() > 0 && number(s.split("\\s+")[0]);
    }

    private static boolean number(String r) {
        return r.matches("\\d{1,6}") || HebNum.parse(new String[]{r}, 0) != null || HebNum.big(new String[]{r}, 0) != null;
    }

    /** משך: "40 דקות", "רבע שעה". */
    private String duration(Set<Integer> used) {
        String[] x = new String[t.size()];
        for (int i = 0; i < x.length; i++) x[i] = i > 0 ? t.get(i).raw : t.get(i).raw;
        for (int i = 0; i < x.length; i++) {
            if (x[i].matches("היום|היומית?|יום")) continue; // "הספירה של היום"
            for (String first : new String[]{x[i], x[i].length() > 2 && "לבה".indexOf(x[i].charAt(0)) >= 0 ? x[i].substring(1).replaceFirst("^-", "") : x[i]}) {
                String[] y = x.clone();
                y[i] = first;
                int[] n = {0};
                int m = HebNum.duration(y, i, n);
                if (m <= 0) continue;
                for (int j = i; j < i + n[0]; j++) used.add(j);
                return m + " דקות";
            }
        }
        return null;
    }

    private static final Pattern HOUR = Pattern.compile(" (?:בשעה |לשעה |ב |ל )?([בל]?-?)(\\d{1,2}(?::\\d{2})?|[א-ת]+)((?: עשרה)?)( וחצי| ורבע| ו[א-ת]+(?: ו[א-ת]+)?)?(?= )");
    private static final String PART = "(?:אחרי הצהריים|אחר הצהריים|בצהריים|בבוקר|בערב|בלילה|לפנות בוקר|הבוקר|הערב|הלילה)";

    /**
     * ביטוי הזמן בניסוח ש-HebNum מכיר: היום, השעה וחלק היום זה אחרי זה ("מחר בבוקר בשמונה ועשרים" -> "מחר בשעה שמונה ועשרים בבוקר"),
     * "בחמש לאסוף" -> "בשעה חמש לאסוף", ו"בצהריים" בלי שעה -> שעה סבירה.
     */
    static String clock(String s, Calendar now) {
        String x = " " + HebNum.less(s.replaceAll("[,;]", " ").replaceAll("\\s+", " ").trim()) + " ";
        x = x.replaceAll(" לעוד (?=\\S)", " בעוד ").replaceAll(" ל(מחר|מחרתיים) ", " $1 ").replaceAll(" ליום (?=ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)", " ביום ");
        if (x.matches(".* (?:בעוד|עוד) .*") && HebNum.parseWhen(x.trim(), now) != null) return x.trim();
        x = x.replaceAll(" ([בל])-?(\\d{1,2})(?=[: ])", " ב $2");
        Matcher m = HOUR.matcher(x);
        int from = 0;
        while (m.find(from)) {
            from = m.start() + 1;
            String pre = m.group().trim(), n = m.group(2), more = m.group(4) == null ? "" : m.group(4);
            boolean marked = pre.startsWith("בשעה") || pre.startsWith("לשעה") || m.group(1).length() > 0 || pre.startsWith("ב ") || pre.startsWith("ל ");
            // המילה שאחרי הב' ("בשמונה") נבלעת בתבנית כמילה שלמה
            if (!marked && n.length() > 2 && "בל".indexOf(n.charAt(0)) >= 0 && HebNum.parse(new String[]{n}, 0) == null) {
                n = n.substring(1);
                marked = true;
            }
            int h = n.matches("\\d.*") ? Integer.parseInt(n.replaceAll(":.*", "")) : num(n);
            if (!marked || h < 1 || h > 23 || n.matches("[א-ת]+") && h > 12) continue;
            String tail = m.group(3);
            int end = m.end();
            if (more.length() > 0 && !more.equals(" וחצי") && !more.equals(" ורבע") && num(more.trim().substring(1).split(" ")[0]) <= 0) {
                end = m.end(3);
                more = "";
            }
            String next = x.substring(end).trim();
            // "בחמש ארבעים וחמש": הדקות במילים, בלי ו'
            String[] q = next.split(" ");
            if (more.length() == 0 && !n.contains(":") && num(q[0]) >= 10 && num(q[0]) < 60) {
                HebNum.Num mm = HebNum.parse(q, 0);
                h = n.matches("\\d+") ? h : num(n);
                n = h + ":" + mm.value;
                tail = "";
                for (int k = 0; k < mm.words; k++) end = x.indexOf(q[k], end) + q[k].length();
                next = x.substring(end).trim();
            }
            // "בשלושה שקלים", "לשני ילדים" - לא שעה
            boolean timeAfter = next.length() == 0 || more.length() > 0 || num(next.split(" ")[0]) >= 10 || n.contains(":") || next.matches("(?:ל|ש|את |ב|" + PART + "|מחר|היום|אחרי|דקות).*") || pre.startsWith("בשעה");
            if (!timeAfter) continue;
            String rest = x.substring(0, m.start()) + " " + x.substring(end).trim() + " ";
            String day = "", part = "";
            Matcher d = Pattern.compile(" (מחרתיים|מחר|היום|(?:ב)?יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת))(?= )").matcher(rest);
            if (d.find()) {
                day = d.group(1).equals("היום") ? "" : d.group(1) + " ";
                rest = rest.substring(0, d.start()) + rest.substring(d.end());
            }
            Matcher p = Pattern.compile(" (" + PART + ")(?= )").matcher(rest);
            if (p.find()) {
                String y = p.group(1);
                part = " " + (y.startsWith("אח") ? "אחרי הצהריים" : y.equals("הבוקר") || y.startsWith("לפנות") ? "בבוקר" : y.equals("הערב") ? "בערב" : y.equals("הלילה") ? "בלילה" : y);
                rest = rest.substring(0, p.start()) + rest.substring(p.end());
            }
            String hour = n + tail + more;
            return (day + "בשעה " + hour + part + " " + rest.trim()).replaceAll("\\s+", " ").trim();
        }
        // חלק של היום בלי שעה
        String[][] parts = {{" (?:אחרי|אחר) הצהריים ", "16:00"}, {" (?:ב|ה)צהריים ", "13:00"}, {" (?:ב|ה)בוקר ", "8:00"}, {" (?:ב|ה)ערב ", "19:00"}, {" (?:ב|ה)לילה ", "21:00"}};
        for (String[] p : parts) {
            String y = x.replaceFirst(p[0], " ");
            if (y.equals(x)) continue;
            Matcher d = Pattern.compile(" (מחרתיים|מחר|(?:ב)?יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת))(?= )").matcher(y);
            String day = "";
            if (d.find()) {
                day = d.group(1) + " ";
                y = y.substring(0, d.start()) + y.substring(d.end());
            }
            return (day + "בשעה " + p[1] + " " + y.trim()).trim();
        }
        return x.trim();
    }

    private static int num(String w) {
        HebNum.Num n = HebNum.parse(new String[]{w}, 0);
        return n == null ? 0 : n.value;
    }

    /** שיחה, הודעה, מספר. */
    private void phone() {
        int ph = at("PHONE");
        boolean by = ph >= 0 && t.get(ph).f.startsWith("ב");
        // "תעשה טלפון לאבא", "תרים טלפון ליוסי" - להתקשר; "תביא לי את הטלפון של יוסי" - המספר
        boolean ring = ph > 0 && !by && !has("NUMBER", "CALL", "CONNECT") && t.get(ph).f.equals("טלפונ")
                && (t.get(ph - 1).f.matches("[תלנ]?(?:עשה|עשי|עשות|עשו)") || ph + 1 < t.size() && !t.get(ph + 1).f.equals("של")
                && !Collections.disjoint(t.get(ph - 1).c, java.util.Arrays.asList("UP", "RAISE", "RETURN", "GET", "PUT")));
        // "לאבא טלפון תעשה", "אבא בטלפון תעשה"
        if (ph > 0 && ph + 1 < t.size() && !has("NUMBER", "CALL", "CONNECT") && t.get(ph + 1).f.matches("[תלנ]?(?:עשה|עשי|עשות|עשו)")) {
            ring = true;
            by = false;
        }
        boolean number = !ring && has("NUMBER") || !ring && ph >= 0 && !by && !has("CALL", "CONNECT", "CALLN");
        boolean msg = has("SEND", "MSG", "SMSV", "TELL");
        // "עם מיכל אני רוצה לדבר", "תנסה את אורי בטלפון" - לחיוג יש תמיד אישור
        boolean talk = has("TALK") && !has("Q", "WHEN", "NEG", "WHO") && (wish() || word("צריך") || word("תן") || word("אפשר")) || has("TRY") && by;
        boolean call = ring || talk || has("CALL", "CALLN", "CONNECT", "GET", "LINE") || has("RING") && (has("GET") || t.size() <= 3 && !has("RETURN", "ON", "OFF", "STOP", "ACTIVATE"));
        if (!number && !msg && !call && !has("SAY", "WRITE")) return;
        Hit h = find(w.people, true, 0.72);
        if (h == null) return;
        String who = h.partial ? t.get(h.from).f.equals(Lexicon.fold(h.name.words[0])) || h.sim > 0.9 ? onlyOne(h) : h.name.name : h.name.name;
        double sim = h.sim >= 0.9 ? 0 : (0.95 - h.sim) * 0.6;
        if (at("REMIND", "REMINDER") >= 0) return;
        int send = at("SEND");
        if (send >= 0 && !has("MSG", "SMSV") && (send + 1 < t.size() && t.get(send + 1).f.equals("את"))) msg = false;
        if (has("BLOCK")) msg = false;
        if (has("TELL") && !has("SEND", "MSG", "SMSV") && t.get(at("TELL")).now) msg = false;
        if (msg || has("SAY") && t.get(h.from).f.startsWith("ל") || has("WRITE") && !has("NOTE", "SHOP") && t.get(h.from).f.startsWith("ל")) {
            Set<Integer> u = used("SEND", "MSG", "SMSV", "TELL");
            if (!msg) mark(u, "SAY", "WRITE");
            span(u, h);
            for (int i : new ArrayList<>(u)) around(u, i);
            String text = body(h.to);
            if (text.indexOf(' ') < 0) text = rest(u, true);
            boolean shown = has("SHOW", "Q", "READALOUD", "READ", "KNOW", "LAST");
            boolean thin = !has("MSG", "SMSV") && text.indexOf(' ') < 0 && !text.startsWith("ש");
            // "תכתוב לרוני אני כבר באוטובוס": כתיבה לאדם היא הודעה; "תרשום לי..." - פתק
            boolean letter = !msg && h.from == 1 && !t.get(0).now && t.get(0).f.contains("כת") && has("WRITE") && text.split(" ").length > 1;
            if (text.length() > 1 && !shown && !thin) out.add(new Guess("sms", "שלח הודעה ל" + who + " " + text, (msg ? 0.88 : letter ? 0.86 : 0.6) - sim - storyBefore(at("SEND", "MSG", "SMSV", "TELL", "SAY", "WRITE"))));
        }
        if (number && !has("CALL", "SEND", "SMSV")) {
            Set<Integer> u = used("NUMBER", "PHONE", "Q", "KNOW", "GET", "SHOW", "SEARCH", "SAY");
            span(u, h);
            add("contact_number", "מה המספר של " + who, 0.92 - sim, u);
        }
        if (call) {
            Set<Integer> u = used("CALL", "CALLN", "CONNECT", "GET", "PHONE", "LINE", "OPEN", "TALK", "TRY");
            mark(u, "RING");
            span(u, h);
            if (ring) u.add(ph - 1);
            boolean sure = ring || has("CALL", "CONNECT") || has("CALLN")
                    || has("GET") && has("PHONE", "RING", "LINE") && !(ph >= 0 && (t.get(ph).f.startsWith("ה") || ph + 1 < t.size() && t.get(ph + 1).f.equals("של")));
            // שאלה אחרי השם היא הסיבה: "נצלצל ליעל לראות מה איתה"
            int ask = at("Q", "WHO", "WHEN");
            boolean why = ask > h.from && at("CALL", "CONNECT") >= 0 && at("CALL", "CONNECT") < h.from;
            if (why) for (int i = h.to; i < t.size(); i++) u.add(i);
            double miss = has("MISSED", "TRIED", "MSG", "SEND", "SMSV") || ask >= 0 && !why ? 0.4 : 0;
            add("call", who.equals("הבית") ? "תתקשר הביתה" : "תתקשר ל" + who, (sure ? 0.95 : 0.72) - sim - miss, u);
        }
    }

    /** תוכן ההודעה כשהוא בא אחרי השם ("תכתוב לרוני אני כבר באוטובוס"): כל המילים, חוץ מנימוס בקצוות. "" = הפועל בא אחרי השם. */
    private String body(int to) {
        if (to < t.size() && (t.get(to).c.contains("MSG") || t.get(to).c.contains("SMSV"))) to++; // "לשלוח לאורי הודעה תודה על הכול"
        for (int i = to; i < t.size(); i++) for (String c : new String[]{"SEND", "MSG", "SMSV", "TELL", "SAY", "WRITE"}) if (t.get(i).c.contains(c)) return "";
        int a = to, b = t.size();
        while (a < b && t.get(a).f.matches("בבקשה|נא|אנא")) a++; // "תודה על הכול" היא ההודעה עצמה
        while (b > a && t.get(b - 1).f.matches(POLITE)) b--;
        StringBuilder s = new StringBuilder();
        for (int i = a; i < b; i++) s.append(s.length() > 0 ? " " : "").append(t.get(i).raw);
        return s.toString();
    }

    private static final String POLITE = "בבקשה|נא|אנא|תודה|רבה|צדיק|נשמה|חביבי|יישר|ישר|כוח|כח";

    /** "לוי" כשיש שניים כאלה - השאלה "למי מהם" של הכללים; "כהן" כשיש אחד - השם המלא. */
    private String onlyOne(Hit h) {
        int n = 0;
        String x = null;
        for (String p : h.name.words) if (like(t.get(h.from).f, p, 1) * 0.94 >= h.sim - 0.001) x = p;
        for (Name p : w.people) for (String y : p.words) if (y.equals(x)) n++;
        if (n <= 1 || x == null) return h.name.name;
        for (String y : h.name.name.split("\\s+")) if (Lexicon.fold(y).equals(x)) return y;
        return h.name.name;
    }

    private void music() {
        boolean verb = has("PLAY", "HEAR", "ON", "PUT", "ACTIVATE"), soft = has("OPEN", "GET", "RAISE", "SHOW", "OUT", "SEARCH", "MOVE", "SKIP", "ADD");
        boolean song = has("SONG");
        if (has("BLOCK", "RECORD", "DELETE", "BOOK", "SIDDUR", "MSG")) return;
        // "עוד שירים שלו" - הזמר מהתשובה הקודמת, לפני כל שם שרק נשמע דומה ("עוד" נשמע כמו "עודיה")
        boolean his = song && (word("שלו") || word("שלה"));
        if (w.lastArtist != null && (his || song && has("MORE") && find(w.artists, true, 0.85) == null && song() == null) && !has("NEXT", "PREV", "STOP")) {
            add("play_artist", "נגן את כל השירים של " + w.lastArtist, 0.92, used("PLAY", "HEAR", "ON", "PUT", "ACTIVATE", "GET", "SONG", "MORE"));
            return;
        }
        Hit a = find(w.artists, true, 0.72), s = song();
        if (a != null && a.sim < 0.95) {
            // שם שכולו מילים של בקשה ("עוד", "תביא") אינו זמר, אלא אם נאמר בדיוק
            boolean known = true;
            for (int i = a.from; i < a.to; i++) known &= !t.get(i).c.isEmpty() || t.get(i).filler;
            if (known) a = null;
        }
        // שיר ששמו "את" או "שלי": לא כשהמילה הזו היא רק חלק מהבקשה ("תביא לי את השירים של דודי")
        if (s != null && s.to - s.from == 1 && t.get(s.from).filler && s.from > 0 && !t.get(s.from - 1).f.matches("[הבל]?שיר")
                && (a != null || t.get(s.from - 1).c.contains("SONG"))) s = null;
        Hit player = find(w.players, false, 0.76);
        if (player != null && (a != null && a.from < player.to && player.from < a.to || s != null && s.from < player.to && player.from < s.to)) player = null;
        String in = player == null ? "" : " בנגן " + player.name.name;
        // "שים שמוליק אדלשטיין לדרך": שם מלא של זמר קודם לשיר של מילה אחת, של מישהו אחר
        if (s != null && a != null && !a.partial && a.name.words.length > 1 && s.name.words.length == 1
                && (s.name.by == null || !Lexicon.fold(s.name.by).contains(Lexicon.fold(a.name.name)))) s = null;
        boolean cue = song || verb || soft || has("PLAYER") || wish();
        if (s != null && a != null && s.name.by != null && s.from < a.to && a.from < s.to && a.sim > s.sim) s = null;
        if (s != null && a != null && s.from < a.to && a.from < s.to) {
            if (s.sim >= a.sim) a = null;
            else s = null;
        }
        // שם שיר של מילה אחת מוכרת ("ואהבת") - רק עם פועל או "השיר"
        if (s != null && (cue || a != null || s.name.words.length >= 2)) {
            Set<Integer> u = used("PLAY", "HEAR", "ON", "PUT", "ACTIVATE", "OPEN", "GET", "RAISE", "SONG", "OUT", "PLAYER");
            span(u, s);
            boolean of = a != null && s.name.by != null && Lexicon.fold(s.name.by).contains(Lexicon.fold(a.name.name));
            if (a != null) span(u, a);
            boolean full = s.sim > 0.97 && s.name.words.length >= 3;
            double base = (song || verb ? 0.95 : soft || of ? 0.88 : full ? 0.86 : 0.74) - (s.sim >= 0.9 ? 0 : (0.95 - s.sim) * 0.7);
            if (!cue && a == null) {
                // רק שם, בלי פועל: משמיעים כשזה בדיוק השם ולא יותר ("בוא לאכול" אינו השיר "בוא לכלה")
                int left = 0;
                for (int i = 0; i < t.size(); i++) if ((i < s.from || i >= s.to) && !t.get(i).filler) left++;
                if (s.sim < 0.97 || left > 0 || !s.said.replace(" ", "").equals(s.name.name.replace(" ", ""))) base = s.sim < 0.9 || left > 1 ? 0.3 : 0.5;
            }
            if (player != null) span(u, player);
            add("play_song", "תפעיל את השיר " + s.name.name + in, base, u).about = s.name.name;
            if (a == null || of) return;
        }
        if (a != null) {
            Set<Integer> u = used("PLAY", "HEAR", "ON", "PUT", "ACTIVATE", "OPEN", "GET", "RAISE", "SONG", "OUT", "PLAYER", "MORE", "SEARCH", "SHOW", "MOVE", "SKIP", "ADD");
            span(u, a);
            drop(u, "כל קול ברקע דרך לדרך");
            double sim = a.sim >= 0.9 ? 0 : (0.95 - a.sim) * 0.7;
            double base = song || has("PLAY", "HEAR") ? 0.95 : verb || has("PLAYER") ? 0.88 : soft || wish() ? 0.78 : a.from > 0 && t.get(a.from - 1).f.equals("של") && (word("משהו") || word("קצת") || word("איזה")) ? 0.76 : 0.5;
            // "תראה לי אילו שירים יש של...": להראות את הרשימה, לא לנגן
            if (song && !verb && (has("LIST", "KNOW") || has("SHOW", "Q") && !has("GET"))) {
                Set<Integer> l = new HashSet<>(u);
                for (int i : used("LIST", "KNOW", "Q", "PHONE")) l.add(i);
                add("songs_show", "הצג את השירים של " + a.name.name, 0.95 - sim, l).about = a.name.name;
                return;
            }
            if (player != null) {
                span(u, player);
                base = Math.max(base, has("OPEN", "SEARCH", "SHOW") || verb ? 0.93 : 0.8);
            }
            add("play_artist", "נגן את כל השירים של " + a.name.name + in, base - sim, u).about = a.name.name;
            return;
        }
        if (song && a == null && s == null && has("UP", "RAISE") && (word("איזה") || word("לנו") && word("עם")) && !has("SOUND", "NEXT", "PREV")) {
            add("play_any", "תפעיל מוזיקה", 0.92, used("UP", "RAISE", "SONG"));
        }
    }

    /**
     * השיר שנאמר. בספרייה גדולה יש שיר כמעט לכל מילה ("השיר", "נשמה", "מהשקט"), ולכן שם של מילה אחת, או שם שכולו מילים
     * של בקשה, נחשב רק מיד אחרי "השיר" או "תנגן" וכשהוא בדיוק כזה.
     */
    private Hit song() {
        Hit best = null;
        for (Name n : w.songs) {
            Hit h = find(Collections.singletonList(n), false, 0.76);
            if (h == null || best != null && (h.sim < best.sim || h.sim == best.sim && n.all.length() <= best.name.all.length())) continue;
            int content = 0;
            for (int i = h.from; i < h.to; i++) if (t.get(i).c.isEmpty() && !t.get(i).filler && !t.get(i).story) content++;
            if (n.words.length == 1 || content == 0) {
                int i = h.from - 1;
                while (i >= 0 && t.get(i).filler && !t.get(i).c.contains("SONG")) i--;
                boolean named = i >= 0 && (t.get(i).c.contains("SONG") || t.get(i).c.contains("PLAY") || t.get(i).c.contains("HEAR"));
                int left = 0;
                for (int j = h.to; j < t.size(); j++) if (!t.get(j).filler && !t.get(j).c.contains("PLAY") && !t.get(j).c.contains("ACTIVATE")) left++;
                boolean by = n.by != null && find(Collections.singletonList(new Name(n.by, null)), true, 0.8) != null;
                if (!by && (!named || h.sim < 0.9 || left > 0)) continue;
            }
            best = h;
        }
        return best;
    }

    private boolean word(String x) {
        String f = Lexicon.fold(x);
        for (Tok k : t) if (k.f.equals(f)) return true;
        return false;
    }

    /** "אשמח ל...", "בא לי", "אני רוצה". */
    private boolean wish() {
        return word("אשמח") || word("נשמח") || word("רוצה") || word("רוצים") || word("מבקש") || word("אבקש") || word("מתאים") && word("לי") || word("בא") && (word("לי") || word("לנו"));
    }

    private void siddur() {
        if (w.prayers.isEmpty()) return;
        String prayer = null;
        int pi = -1;
        for (int i = 0; i < t.size() && prayer == null; i++) {
            for (String p : new String[]{"שחרית", "מנחה", "ערבית", "מעריב"}) {
                String f = Lexicon.fold(p);
                double s = Math.max(like(t.get(i).f, f, 1), like(t.get(i).f, "ד" + f, 1));
                if (s >= (f.length() > 4 ? 0.8 : 0.86) && (t.get(i).c.isEmpty() || t.get(i).heard || s >= 0.97)) {
                    prayer = p;
                    pi = i;
                }
            }
        }
        boolean verb = has("OPEN", "SHOW", "GET", "RAISE", "PRAY", "SAY", "READ", "READALOUD", "ACTIVATE"), book = has("SIDDUR"), tefila = false;
        Set<Integer> u = used("OPEN", "SHOW", "GET", "RAISE", "PRAY", "SAY", "READ", "READALOUD", "ACTIVATE", "SIDDUR", "RECITE");
        for (int i = 0; i < t.size(); i++) {
            String f = t.get(i).f;
            if (f.matches("[הבלומ]?תפיל[התו]+|[הבלומ]?נוסח|קטע|הברכה")) {
                u.add(i);
                tefila = true;
            }
        }
        if (book && prayer == null && !has("SEARCH", "BLOCK")) {
            Set<Integer> s = new HashSet<>(u);
            for (int i = 0; i < t.size(); i++) if (t.get(i).c.contains("Q")) s.add(i);
            add("app_open", "פתח את " + w.siddurApp, verb || wish() ? 0.9 : 0.72, s);
        }
        boolean when = has("WHEN", "UNTIL", "Q", "LEFT", "ARRIVE") || word("מניין") || word("המניין") || has("TIME");
        Hit h = find(w.prayers, false, 0.78);
        if (h != null && (prayer == null || h.to - h.from > 1) && !when) {
            span(u, h);
            if (prayer != null) u.add(pi);
            add("prayer", "פתח " + h.name.name, (verb || book ? 0.95 : h.name.words.length > 1 ? 0.8 : 0.5) - (h.sim >= 0.92 ? 0 : (0.95 - h.sim) * 0.7), u).about = h.name.name;
        } else if (prayer != null && !when) {
            u.add(pi);
            add("prayer", "פתח את תפילת " + prayer, verb || book ? 0.95 : tefila ? 0.85 : 0.5, u).about = "תפילת " + prayer;
        }
    }

    private void apps() {
        boolean verb = has("OPEN", "ACTIVATE", "SHOW", "GET", "RAISE", "PUT"), app = has("APP");
        if (has("BLOCK", "DELETE") && !verb) return;
        Hit h = find(w.apps, false, 0.76);
        if (h == null) h = latin();
        if (h == null && has("OPEN", "ACTIVATE")) h = find(w.apps, true, 0.9);
        if (h == null) return;
        Set<Integer> u = used("OPEN", "ACTIVATE", "SHOW", "APP", "RAISE");
        if (has("GET")) mark(u, "GET");
        span(u, h);
        boolean take = word("קח") || word("תיקח") || wish();
        drop(u, "קח תיקח");
        double c = (has("OPEN") || app ? 0.95 : verb || take ? 0.86 : h.name.words.length > 1 || h.sim > 0.99 && alone(h) ? 0.74 : 0.6) - (h.sim >= 0.9 ? 0 : (0.95 - h.sim) * (has("OPEN") || app ? 0.7 : 1.6));
        boolean when = has("WHEN", "WHO", "MISSED");
        add("app_open", "פתח את " + h.name.name, c - (when ? 0.4 : 0), u).about = h.name.name;
    }

    /** השם נאמר לבד, עם מילות נימוס בלבד, ואין איש קשר בשם הזה. */
    private boolean alone(Hit h) {
        for (int i = 0; i < t.size(); i++) if ((i < h.from || i >= h.to) && !t.get(i).filler) return false;
        return find(w.people, false, 0.9) == null;
    }

    /** "ווצאפ" = WhatsApp, "אוסם אנד" = OsmAnd: לפי העיצורים. */
    private Hit latin() {
        for (Name n : w.apps) {
            if (!n.name.matches("[A-Za-z][A-Za-z0-9 .+\\-]{2,}")) continue;
            Set<String> want = consonants(n.name.toLowerCase(java.util.Locale.ROOT));
            for (int len = 2; len >= 1; len--) for (int i = 0; i + len <= t.size(); i++) {
                String f = t.get(i).f + (len == 2 ? t.get(i + 1).f : "");
                if (len == 1 && !t.get(i).c.isEmpty()) continue;
                for (int cut = 0; cut < 2 && f.length() - cut > 3; cut++) {
                    if (cut == 1 && PRE.indexOf(f.charAt(0)) < 0) break;
                    String s = skeleton(f.substring(cut));
                    if (s.length() >= 3 && want.contains(s)) return hit(n, i, i + len, 0.92, false);
                }
            }
        }
        return null;
    }

    private static String skeleton(String f) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < f.length(); i++) {
            char c = f.charAt(i);
            if (c == 'א' || c == 'ה' || c == 'ע' || c == 'י' || c == 'ו' && i > 0) continue;
            c = c == 'ב' && i > 0 ? 'ו' : Lexicon.cls(c);
            if (b.length() == 0 || b.charAt(b.length() - 1) != c) b.append(c);
        }
        return b.toString();
    }

    /** העיצורים של שם באנגלית באותיות עבריות; כמה דרכים (ts = צ או תס). */
    private static Set<String> consonants(String s) {
        Set<String> out = new HashSet<>();
        String[][] pairs = {{"sh", "ש"}, {"ch", "צ"}, {"ph", "פ"}, {"th", "ת"}, {"wh", "ו"}, {"ck", "ק"}, {"x", "קס"}};
        for (String[] p : pairs) s = s.replace(p[0], p[1]);
        for (String ts : new String[]{"צ", "תס"}) {
            String x = s.replace("ts", ts).replace("ats", ts);
            StringBuilder b = new StringBuilder();
            String from = "bcdfgjklmnpqrstvwz", to = "בקדפגגקלמנפקרסתווז";
            for (int i = 0; i < x.length(); i++) {
                int k = from.indexOf(x.charAt(i));
                if (k >= 0) b.append(to.charAt(k));
                else if (x.charAt(i) >= 'א') b.append(x.charAt(i));
            }
            String y = b.toString();
            if (y.startsWith("ב")) out.add("ב" + skeleton("א" + y.substring(1)));
            out.add(skeleton(y));
        }
        return out;
    }

    /** זמני היום ושבת. */
    private void times() {
        boolean q = has("WHEN", "Q", "UNTIL", "KNOW", "TIME", "LEFT");
        if (has("REMIND", "REMINDER", "WAKE", "BLOCK", "MSG", "SEND")) return;
        Set<Integer> u = used("WHEN", "Q", "UNTIL", "KNOW", "TIME", "LEFT", "SAY");
        if (has("SUNSET") || has("SUN") && has("ARRIVE", "EXIT")) {
            mark(u, "SUNSET", "SUN");
            add("zmanim", "מתי השקיעה", 0.92, u);
        }
        if (has("STARS") && has("EXIT", "WHEN")) {
            mark(u, "STARS", "EXIT");
            add("zmanim", "מתי צאת הכוכבים", 0.95, u);
        }
        if (has("SUNRISE")) {
            mark(u, "SUNRISE", "SUN");
            add("zmanim", "מתי הנץ", 0.9, u);
        }
        if (has("MIDNIGHT") && q) {
            mark(u, "MIDNIGHT");
            add("zmanim", "מתי חצות", 0.85, u);
        }
        if (has("SHEMA") && has("RECITE", "SAY") && q && !word("המיטה")) {
            mark(u, "SHEMA", "RECITE", "SAY");
            add("zmanim", "סוף זמן קריאת שמע", 0.95, u);
        }
        if ((has("PRAY") || word("תפילה") || word("תפילת")) && has("UNTIL")) {
            mark(u, "PRAY");
            drop(u, "תפילה תפילת התפילה שחרית מספיקים מספיק אפשר בזמן");
            add("zmanim", "סוף זמן תפילה", 0.92, u);
        }
        if (has("CANDLES") && has("LIGHTS", "WHEN", "TIME", "ON")) {
            mark(u, "CANDLES", "LIGHTS", "ON", "SHABBAT");
            drop(u, "ביום יום שישי השבוע");
            add("shabbat", "מתי הדלקת נרות", 0.95, u);
        } else if (has("SHABBAT") && has("LIGHTS")) {
            mark(u, "SHABBAT", "LIGHTS", "ON");
            add("shabbat", "מתי הדלקת נרות", 0.85, u);
        }
        if (has("SHABBAT") && has("EXIT")) {
            mark(u, "SHABBAT", "EXIT");
            drop(u, "השבוע");
            add("shabbat", "מתי יוצאת שבת", 0.95, u);
        }
        if (has("OMER") || word("לאומר") && has("Q") || word("הספירה") && word("היום") || word("ספירה") && has("Q")) {
            mark(u, "OMER", "MEASURE");
            drop(u, "ספירת לאומר ספרנו סופרים היום");
            add("omer", "ספירת העומר", 0.9, u);
        }
    }

    /** חשבון, אוטובוסים. */
    private void numbers() {
        List<Integer> nums = new ArrayList<>();
        Set<Integer> u = new HashSet<>();
        List<Integer> at = new ArrayList<>();
        for (int i = 0; i < t.size(); i++) {
            String r = t.get(i).raw;
            int before = nums.size();
            for (String x : new String[]{r, r.length() > 2 && "בלמהו".indexOf(r.charAt(0)) >= 0 ? r.substring(1).replaceFirst("^-", "") : r}) {
                String[] y = new String[t.size() - i];
                for (int j = i; j < t.size(); j++) y[j - i] = j == i ? x : t.get(j).raw;
                HebNum.Num n = x.matches("\\d{5,6}") ? new HebNum.Num(Integer.parseInt(x), 1) : HebNum.big(y, 0);
                if (n == null) n = HebNum.parse(y, 0);
                if (n == null) continue;
                nums.add(n.value);
                at.add(i);
                for (int j = i; j < i + n.words; j++) u.add(j);
                i += n.words - 1;
                break;
            }
            if (nums.size() > before) continue;
        }
        if (nums.isEmpty()) return;
        if (nums.size() == 2) {
            int a = nums.get(0), b = nums.get(1);
            String op = has("PCT") ? null : has("MUL") ? "כפול" : has("DIV") ? "חלקי" : has("MINUS") ? "פחות" : has("PLUS") || has("CONNECT") ? "ועוד" : null;
            Set<Integer> x = new HashSet<>(u);
            mark(x, "MUL", "DIV", "MINUS", "PLUS", "CONNECT", "PCT", "Q", "CALC", "KNOW", "SAY");
            drop(x, "מקבלים יוצא יצא שווה אם זה");
            if (has("PCT")) add("calc", "כמה זה " + a + " אחוז מ-" + b, 0.92, x);
            else if (op != null) {
                // "תחסיר 5 מ-20"
                if (has("MINUS") && t.get(at.get(1)).raw.startsWith("מ") && !t.get(at("MINUS")).f.equals("פחות")) add("calc", "כמה זה " + b + " פחות " + a, 0.9, x);
                else add("calc", "כמה זה " + a + " " + op + " " + b, 0.92, x);
            }
        }
        boolean bus = has("BUS", "STOPN"), when = has("WHEN", "ARRIVE", "LEFT") || has("Q") && has("TIME") || has("Q", "KNOW") && bus;
        boolean the = false;
        for (int i : at) if (t.get(i).raw.matches("ה-?\\d+") || i > 0 && t.get(i - 1).f.equals("ה")) {
            the = true;
            if (i > 0 && t.get(i - 1).f.equals("ה")) u.add(i - 1);
        }
        if ((bus || when && the) && !has("SONG", "NUMBER", "CALL", "REMIND", "WAKE", "TIMER", "BLOCK", "PRICE")) {
            String line = null, stop = null;
            for (int i = 0; i < nums.size(); i++) {
                int n = nums.get(i), k = at.get(i);
                boolean st = k > 0 && (t.get(k - 1).c.contains("STOPN") || k > 1 && t.get(k - 1).c.contains("NUMBER") && t.get(k - 2).c.contains("STOPN"));
                if (n >= 1000 || st) stop = stop == null ? "" + n : stop;
                else if (line == null && (k == 0 || !t.get(k - 1).f.matches("עוד|בעוד"))) line = "" + n;
            }
            mark(u, "BUS", "STOPN", "WHEN", "ARRIVE", "LEFT", "Q", "TIME", "KNOW", "SAY", "NEXT", "MORE");
            drop(u, "הקרוב הקרובה מספר דקות כמה בעוד יש פה אמור תור מהתחנה");
            if (line != null && stop != null) add("transit", "מתי קו " + line + " בתחנה " + stop, 0.95, u);
            else if (stop != null) add("transit", "מתי האוטובוס בתחנה " + stop, 0.92, u);
            else if (line != null) add("transit", "מתי קו " + line, when || bus && t.size() <= 3 ? 0.92 : 0.75, u);
        } else if (t.size() == 2 && nums.size() == 1 && at.get(0) == 1 && t.get(0).f.matches("כמה|כו|גו|קול|כאן") && nums.get(0) < 1000) {
            // "כמה 17" - כך נשמע "קו 17"
            out.add(new Guess("transit", "מתי קו " + nums.get(0), 0.6));
        }
    }

    /** "קובץ בשם חוזה שכירות במכשיר", "תמצא לי מסמך שקוראים לו חשבון חשמל": FileFinder מחפש לפי השם. */
    private void files() {
        int f = at("FILE");
        if (f < 0 || has("BOOK", "BACKUP", "SEND", "MSG", "SONG", "PLAY", "DELETE", "SETTINGS", "REMIND", "WRITE", "NOTE")) return;
        boolean named = word("בשם") || word("שנקרא") || word("ששמו") || word("שקוראים") || word("שקוראימ");
        if (!has("SEARCH", "WHERE", "OPEN", "SHOW", "GET", "OUT") && !named) return;
        Set<Integer> u = used("FILE", "SEARCH", "WHERE", "OPEN", "SHOW", "GET", "OUT", "PHONE", "KNOW");
        drop(u, "בשם שנקרא ששמו שקוראים לו השם במכשיר בטלפון בזיכרון נמצא שמור יש איזה איזשהו את");
        String q = rest(u, true);
        if (q.length() > 1) out.add(new Guess("file_find", (has("OPEN") ? "פתח" : "חפש") + " קובץ " + q, (named ? 0.92 : 0.82) - Math.max(0, q.split(" ").length - 4) * 0.08));
    }

    /** אפליקציית "ספרים": המשך קריאה, "איפה עצרתי" והסימניות, בכל סדר. */
    private boolean reading() {
        if (!w.seforimApp || has("SONG", "PLAY", "DELETE", "BACKUP", "FILE", "REMIND", "NEG")) return false;
        boolean marks = false, book = has("BOOK");
        for (Tok k : t) {
            marks |= k.f.matches("[בהלמש]{0,2}סימניות");
            book |= k.f.equals("לספר") && (word("שהייתי") || word("שקראתי") || word("שעצרתי"));
        }
        if (marks && !has("RECORD")) {
            out.add(new Guess("books_marks", "הסימניות בספרים", book ? 0.95 : 0.8));
            return true;
        }
        boolean stopped = word("עצרתי") || word("שעצרתי") || word("שהפסקתי") || word("הפסקתי") || word("אחזתי") || word("אוחז") || word("אוחזת");
        boolean read = word("קראתי") || word("לקרוא") || word("קורא") || word("קריאה") || word("בקריאה") || word("הקריאה") || word("למדתי");
        boolean go = word("תמשיך") || word("להמשיך") || word("המשך") || word("נמשיך") || word("ממשיך") || word("ממשיכים") || word("תחזור") || word("לחזור") || word("נחזור") || word("חזור");
        if (!book && !(stopped && read)) return false;
        if (!stopped && !(word("קראתי") || word("שקראתי") || word("האחרון") || word("אחרון") || word("קורא") && (word("אני") || word("שאני")) || word("שהייתי")) && !go) return false;
        boolean ask = has("WHERE", "Q") && !has("OPEN", "RETURN", "SHOW");
        out.add(new Guess(ask ? "books_where" : "books_last", ask ? "איפה עצרתי בספר" : "תמשיך לקרוא בספר", stopped || word("קראתי") || word("שקראתי") ? 0.85 : 0.72));
        return true;
    }

    private void books() {
        if (reading()) return;
        if (!has("BOOK")) {
            // "מה כתוב על השבת אבידה", "איפה מוזכרת הכנסת אורחים"
            for (int i = 1; i + 1 < t.size() && has("Q", "WHERE"); i++) {
                if (!t.get(i).f.matches("כתוב|כתובה|מוזכר|מוזכרת|מובא|מובאת|נאמר|מופיע|מופיעה") || !t.get(i - 1).c.contains("Q") && !t.get(i - 1).c.contains("WHERE")) continue;
                Set<Integer> u = new HashSet<>();
                for (int j = 0; j <= i; j++) u.add(j);
                if (t.get(i + 1).f.matches("על|ב|לגבי|בעניינ|בנושא")) u.add(i + 1);
                String q = rest(u, true);
                boolean thing = has("MSG", "NOTE", "LIST", "DIARY", "SCREEN", "REMINDER");
                if (q.length() > 2 && !thing) out.add(new Guess("books_search", "חפש בספרים " + q, q.split(" ").length <= 5 ? 0.8 : 0.6));
                return;
            }
            return;
        }
        String bf = t.get(at("BOOK")).f;
        boolean in = bf.startsWith("ב") || bf.startsWith("מה");
        boolean search = has("SEARCH", "LEARN") || in && has("OUT", "GET") || has("Q", "WHERE") && (word("כתוב") || word("מובא") || word("מוזכר") || word("מופיע") || word("נאמר") || word("אומרים")) || word("מקורות")
                || at("BOOK") + 1 < t.size() && at("BOOK") <= 1 && t.get(at("BOOK") + 1).f.matches("על|בעניינ|בנושא|לגבי");
        Set<Integer> u = used("BOOK", "SEARCH", "LEARN", "OUT", "GET", "WHERE", "KNOW", "SAY", "SHOW", "OPEN");
        for (int i : new ArrayList<>(u)) around(u, i);
        drop(u, "מוזכר מוזכרים מוזכרת מופיע מופיעה מופיעים מובאת הקודש קודש כתוב הדין הדינים דין אומרים אומר בעניין לגבי בנושא מה איפה בקשר מכין שיעור ללמוד כתובים מובא נאמר");
        String q = rest(u, true);
        if ((search || t.get(at("BOOK")).f.matches("ב.*")) && q.length() > 1 && !has("DELETE")) {
            int n = q.split(" ").length;
            out.add(new Guess("books_search", "חפש בספרים " + q, (search ? 0.9 : 0.72) - Math.max(0, n - 5) * 0.05));
            return;
        }
        Set<Integer> l = used("BOOK", "LIST", "SHOW", "Q", "KNOW", "OPEN", "PHONE", "GET");
        drop(l, "ארון אוסף מדף ארונות לפניי תפרוס יש");
        boolean many = bf.endsWith("ימ") || bf.contains("ספרי") || word("ארון") || has("LIST");
        if (many && !has("SEARCH") && has("LIST", "SHOW", "Q", "KNOW", "OPEN", "GET") || word("ארון")) add("books_list", "רשימת הספרים", 0.9, l);
    }

    // ---------- פעולות בלי נושא ----------

    /** כוונה | בקשה שהכללים מכירים | בסיס | קבוצות מושגים (כולן נדרשות, | = אחד מהם) | אסור | נחשבות מוסברות. */
    private static final String[][] TABLE = {
            {"music_pause", "עצור את המוזיקה", "0.95", "STOP|OFF|MUTE SONG", "ALARM TIMER", "PHONE"},
            {"music_pause", "עצור את המוזיקה", "0.95", "ENOUGH SONG|PLAY|HEAR", "NEG Q ALARM LAST", "PHONE"},
            {"music_pause", "עצור את המוזיקה", "0.9", "PAUSE", "", "SONG STOP PUT"},
            {"volume_down", "תנמיך את הקול", "0.88", "LESS HIGH", "SCREEN BRIGHT", "SOUND"},
            {"volume_up", "תגביר את הקול", "0.88", "LESS LOW", "SCREEN BRIGHT", "SOUND"},
            {"where_am_i", "איפה אני", "0.85", "BEME WHERE", "SEARCH NAV", "SAY KNOW SHOW Q"},
            {"music_next", "השיר הבא", "0.85", "OTHER SONG", "Q WHO SEARCH KNOW", "SKIP MOVE PUT PLAY GET"},
            {"music_prev", "השיר הקודם", "0.85", "BEFORE SONG|PLAY", "REMIND WAKE TIME Q SHABBAT", "RETURN MOVE SKIP PUT GET"},
            {"music_next", "השיר הבא", "0.95", "NEXT SONG", "", "MOVE SKIP PLAY PUT GET"},
            {"music_next", "השיר הבא", "0.8", "SKIP|MOVE NEXT", "", "SONG"},
            {"music_next", "השיר הבא", "0.85", "SKIP SONG", "PREV RETURN", ""},
            {"music_prev", "השיר הקודם", "0.95", "PREV SONG", "", "RETURN MOVE SKIP PLAY PUT GET"},
            {"music_prev", "השיר הקודם", "0.8", "RETURN SONG", "", "PREV"},
            {"music_prev", "השיר הקודם", "0.7", "RETURN PLAY", "", "PREV TIME"},
            {"play_any", "תפעיל מוזיקה", "0.9", "PLAY|HEAR|ACTIVATE|PUT|ON|OPEN|GET SONG", "Q WHO NEXT PREV STOP RECORD", "PLAYER"},
            {"play_any", "תפעיל מוזיקה", "0.7", "SONG", "Q WHO NEXT PREV STOP RECORD PLAY HEAR", ""},
            {"play_any", "תפעיל מוזיקה", "0.85", "PLAYER", "Q WHO NEXT PREV STOP", "OPEN ACTIVATE ON PUT SONG"},
            {"volume_up", "תגביר את הקול", "0.95", "UP|RAISE|HIGH SOUND", "RECORD SONG MSG", "PHONE MORE HIGH"},
            {"volume_up", "תגביר את הקול", "0.85", "MORE SOUND", "DOWN LOW", "HIGH"},
            {"volume_down", "תנמיך את הקול", "0.95", "DOWN|LOW SOUND", "RECORD MSG", "PHONE MORE LOW"},
            {"volume_up", "תגביר את הקול", "0.8", "UP SONG", "", "SOUND"},
            {"volume_down", "תנמיך את הקול", "0.8", "DOWN SONG", "DOWNLOAD", "SOUND"},
            {"silent", "מצב שקט", "0.9", "SILENT", "RETURN OUT STOP DELETE", "MOVE PUT ACTIVATE ON PHONE OPEN SOUND"},
            {"silent", "מצב שקט", "0.9", "MUTE PHONE|RING|SOUND", "SONG", ""},
            {"silent", "מצב שקט", "0.9", "NEG NOISE|SOUND|RING", "RETURN SONG", "HEAR PLAY PHONE EXIT CALL"},
            {"vibrate", "מצב רטט", "0.92", "VIB", "OFF STOP DELETE", "MOVE PUT ACTIVATE ON PHONE RETURN RING"},
            {"ring_normal", "מצב רגיל", "0.95", "RETURN|ON|ACTIVATE RING", "", "NORMAL PHONE MOVE"},
            {"ring_normal", "מצב רגיל", "0.95", "OUT|DELETE|STOP|OFF SILENT|VIB", "", "RING CALL PHONE"},
            {"ring_normal", "מצב רגיל", "0.88", "RING NORMAL", "", "MOVE PUT PHONE"},
            {"ring_normal", "מצב רגיל", "0.88", "RETURN SOUND", "SONG", "PHONE NORMAL"},
            {"flashlight_off", "כבה פנס", "0.95", "OFF|STOP FLASH", "", ""},
            {"flashlight_on", "הדלק פנס", "0.95", "ON|ACTIVATE|OPEN|PUT FLASH", "OFF", "LIGHT"},
            {"flashlight_on", "הדלק פנס", "0.9", "LIGHTV", "SCREEN BRIGHT", "ON FLASH LIGHT"},
            {"brightness", "תגביר את הבהירות", "0.95", "UP|RAISE BRIGHT|SCREEN", "", "BRIGHT SCREEN LIGHTER MORE"},
            {"brightness", "תגביר את הבהירות", "0.95", "BRIGHTUP|LIGHTER SCREEN|BRIGHT", "BRIGHTDOWN", "MORE HIGH"},
            {"brightness", "תנמיך את הבהירות", "0.95", "DOWN|BRIGHTDOWN SCREEN|BRIGHT", "", "BRIGHT SCREEN"},
            {"brightness", "תנמיך את הבהירות", "0.9", "DARKER SCREEN", "", "MORE"},
            {"brightness", "מה הבהירות", "0.9", "BRIGHT", "UP DOWN", "SCREEN Q MOVE"},
            {"battery", "כמה סוללה", "0.92", "BATTERY", "BLOCK", "Q LEFT PCT KNOW PHONE SHOW"},
            {"storage", "כמה מקום פנוי", "0.92", "STORAGE Q|LEFT|KNOW|PHONE|SPACE|FREE|SHOW", "", "Q LEFT KNOW PHONE SPACE FREE MORE SHOW"},
            {"storage", "כמה מקום פנוי", "0.7", "STORAGE", "", ""},
            {"storage", "כמה מקום פנוי", "0.88", "SPACE PHONE|FREE", "WHERE BEME", "LEFT Q KNOW MORE FREE PHONE"},
            {"wifi", "הדלק WiFi", "0.95", "ON|ACTIVATE|OPEN|CONNECT WIFI", "OFF STOP SETTINGS", ""},
            {"wifi", "כבה WiFi", "0.95", "OFF|STOP|DOWN WIFI", "", ""},
            {"wifi", "הגדרות WiFi", "0.9", "WIFI", "ON ACTIVATE OFF STOP CONNECT", "SETTINGS SHOW OPEN"},
            {"bluetooth", "הדלק בלוטות'", "0.95", "ON|ACTIVATE|OPEN|CONNECT BT", "OFF STOP SETTINGS", ""},
            {"bluetooth", "כבה בלוטות'", "0.95", "OFF|STOP|DOWN BT", "", ""},
            {"bluetooth", "הגדרות בלוטות'", "0.9", "BT", "ON ACTIVATE OFF STOP CONNECT", "SETTINGS SHOW OPEN"},
            {"camera", "תצלם תמונה", "0.93", "PHOTO", "SCREEN", "PICTURE OPEN CAMERA"},
            {"record", "תקליט", "0.93", "RECORD", "PLAY HEAR READ SHOW STOP LAST DELETE", "ACTIVATE OPEN PUT ON SOUND"},
            {"where_am_i", "איפה אני", "0.95", "WHERE BEME", "", "Q SAY KNOW"},
            {"where_am_i", "איפה אני", "0.88", "Q SPACE BEME", "", "SAY"},
            {"where_am_i", "איפה אני", "0.85", "Q|WHERE SPACE ME", "STORAGE PHONE", "SAY"},
            {"missed_calls", "שיחות שלא נענו", "0.95", "CALLN|WHO MISSED", "", "Q SHOW KNOW TRIED"},
            {"missed_calls", "שיחות שלא נענו", "0.88", "WHO TRIED", "", "GET CALL"},
            {"missed_calls", "מי התקשר", "0.85", "CALLN LAST|NEW|SHOW|KNOW", "", "Q"},
            {"messages_read", "יש לי הודעות חדשות", "0.92", "MSG READALOUD|READ|SHOW|NEW|LAST|Q|KNOW|HEAR", "SEND DELETE", "WRITE SAY SOUND PLAY WHO"},
            {"reminder_delete", "מחק תזכורת", "0.9", "DELETE REMINDER", "ADD SHOW Q", "KEEP"},
            {"reminders_list", "מה התזכורות", "0.92", "REMINDER SHOW|Q|KNOW|LIST|READALOUD|READ|OPEN", "ADD DELETE", "SAY"},
            {"reminders_list", "מה התזכורות", "0.85", "Q REMEMBER", "", ""},
            {"settings_backup", "גבה את ההגדרות", "0.88", "KEEP COPYN", "CONTACTS PEOPLE", ""},
            {"notes_list", "הצג פתקים", "0.92", "NOTE SHOW|Q|KNOW|LIST|READALOUD|READ|OPEN", "ADD DELETE NEW", "LAST SAY"},
            {"shop_show", "הצג את רשימת הקניות", "0.92", "SHOP SHOW|Q|KNOW|READALOUD|READ|OPEN", "ADD DELETE WRITE", "LIST SAY"},
            {"shop_show", "הצג את רשימת הקניות", "0.72", "SHOP LIST", "ADD DELETE WRITE", ""},
            {"settings_backup", "גבה את ההגדרות", "0.95", "BACKUP|COPYN SETTINGS", "CONTACTS", "KEEP PHONE GET FILE"},
            {"settings_backup", "גבה את ההגדרות", "0.7", "BACKUP", "CONTACTS PEOPLE SETTINGS", "PHONE"},
            {"contacts_backup", "גיבוי אנשי קשר", "0.95", "BACKUP|COPYN CONTACTS", "SETTINGS", "PEOPLE KEEP"},
            {"calendar_view", "מה יש לי היום", "0.88", "DIARY SHOW|Q|KNOW|READALOUD|OPEN", "ADD", ""},
            {"time", "מה השעה", "0.88", "Q CLOCK", "ALARM WAKE PUT", "SHOW SAY KNOW"},
            {"parasha", "מה פרשת השבוע", "0.85", "PARASHA Q|KNOW|SHOW|SAY", "BOOK", "SHABBAT"}};

    /** הניסוחים הקבועים שבטבלה (לבדיקה שהכללים מבינים את כולם). */
    static Set<String> canons() {
        Set<String> s = new java.util.LinkedHashSet<>();
        for (String[] r : TABLE) s.add(r[1]);
        Collections.addAll(s, "מתי השקיעה", "מתי צאת הכוכבים", "מתי הנץ", "מתי חצות", "סוף זמן קריאת שמע", "סוף זמן תפילה", "מתי הדלקת נרות", "מתי יוצאת שבת",
                "ספירת העומר", "רשימת הספרים", "אילו שעונים מעוררים יש לי");
        return s;
    }

    private void table() {
        for (String[] r : TABLE) {
            Set<Integer> u = new HashSet<>();
            boolean ok = true;
            for (String g : r[3].split(" ")) {
                String[] any = g.split("\\|");
                int i = g.equals("ME") ? (word("אני") ? 0 : -1) : at(any);
                if (i < 0) {
                    ok = false;
                    break;
                }
                if (!g.equals("ME")) mark(u, any);
            }
            if (!ok) continue;
            // שתי קבוצות שונות לא יכולות להישען על אותה מילה אחת
            if (r[3].equals("BEME WHERE")) {
                if (!word("מיקום") && !word("המיקום") && !word("מיקומי")) continue;
            } else if (r[3].indexOf(' ') > 0 && u.size() < 2 && !r[3].contains("ME")) continue;
            boolean bad = false;
            for (String f : r[4].split(" ")) if (f.length() > 0 && has(f)) bad = true;
            if (bad) continue;
            if (r[3].startsWith("NEG ")) {
                int n = at("NEG"), z = at("NOISE", "SOUND", "RING");
                if (n > z || z - n > 4 || t.get(n).clause != t.get(z).clause) continue;
            }
            for (String x : r[5].split(" ")) if (x.length() > 0) mark(u, x);
            add(r[0], r[1], Double.parseDouble(r[2]), u);
        }
    }

    // ---------- רק הנושא ברור ----------

    static final String ASK_ARTIST = "ask_artist", ASK_PERSON = "ask_person", ASK_APP = "ask_app";

    /** שם מהטלפון בלי פעולה: שאלה קצרה עם כפתורים. */
    private void names(boolean any) {
        if (t.size() > 5 || clauses > 3) return;
        Hit a = find(w.artists, false, 0.8);
        if (a != null) ask(ASK_ARTIST, a);
        Hit p = find(w.people, false, 0.86);
        if (p != null) ask(ASK_PERSON, p);
        Hit x = find(w.apps, false, 0.84);
        if (x != null) ask(ASK_APP, x);
    }

    private void ask(String kind, Hit h) {
        Set<Integer> u = new HashSet<>();
        span(u, h);
        Guess g = add(kind, null, 0.62 * h.sim, u);
        g.about = h.name.name;
    }
}
