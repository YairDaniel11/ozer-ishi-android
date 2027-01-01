package il.ozerishi;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * מילה שההכתבה שיבשה ("תשחק את כל התזכורות" = "תמחק את כל התזכורות"): מחפשים מילה שנשמעת דומה ושמתאימה למילים שלידה,
 * לפי משפטים של בקשות (phrases.txt, המאגר מ-1.1.2027). משפט שלם שמוכר מהמאגר, או שהכללים מבינים בביטחון - מתבצע עם
 * "(הבנתי: ...)"; מחיקה וביטול, וכל מה שפחות בטוח - שאלה אחת, "התכוונת ל...?". חיוג והודעה שואלים ממילא.
 */
final class Mishear {
    private Mishear() { }

    static final String TITLE = "התכוונת ל…?";
    /** עד כאן מבצעים; מעבר לזה שואלים. */
    private static final double SURE = 0.3, MAX = 0.52;
    /** פעולה (מוזיקה, עוצמה, פנס): מבצעים רק כשההבדל זעיר. דיבור רגיל דומה לפעמים לבקשה ("סגור את השער" / "השיר"). */
    private static final double ACT = 0.02;
    private static final int TRIES = 9;
    private static final Pattern DANGER = Pattern.compile("(?:^| )ו?(?:ת?מחקי?|ת?בטלי?|תסיר|הסר|ת?נקה|ת?אפס|תזרוק|זרוק|תרוקן|רוקן|תוריד|הורד|תכבה את כל|תוציא|למחוק|לבטל)(?: |$)");

    static boolean off;
    private static int depth;

    static boolean busy() { return depth > 0; }

    // ---------- המאגר ----------

    private static String[] words, folds;
    private static int[] masks;
    private static Map<String, Integer> ids;
    /** מילה ואחריה מילה, כמו שהן באות בבקשות. */
    private static Set<Long> pairs;
    private static Set<String> whole;
    private static final int STAR = 0, START = 1, END = 2;

    static void warm() {
        try {
            load();
            Cannot.is("-");
            Reword.known("-", null);
        } catch (Throwable ignored) { } // ייטען בבקשה עצמה
    }

    static synchronized void load() {
        if (ids != null) return;
        List<String> w = new ArrayList<>(), f = new ArrayList<>();
        Map<String, Integer> id = new HashMap<>(4000);
        Set<Long> p = new HashSet<>(8000);
        Set<String> all = new HashSet<>(4000);
        for (String x : new String[]{"*", "^", "$"}) {
            id.put(x, w.size());
            w.add(x);
            f.add(x);
        }
        try {
            InputStream in = Mishear.class.getResourceAsStream("/il/ozerishi/phrases.txt");
            BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
            try {
                for (String l = r.readLine(); l != null; l = r.readLine()) {
                    if (l.startsWith("#") || l.length() == 0) continue;
                    int last = START;
                    StringBuilder k = new StringBuilder();
                    for (String x : l.split(" ")) {
                        String g = x.equals("*") ? x : Lexicon.fold(x);
                        if (g.length() == 0) continue;
                        Integer i = id.get(g);
                        if (i == null) {
                            id.put(g, i = w.size());
                            w.add(x);
                            f.add(g);
                        }
                        p.add(key(last, i));
                        last = i;
                        if (!(i == STAR && k.length() > 1 && k.charAt(k.length() - 2) == '*')) k.append(g).append(' ');
                    }
                    p.add(key(last, END));
                    all.add(k.toString());
                }
            } finally {
                r.close();
            }
        } catch (Exception e) {
            Files.log("המאגר של הניסוחים לא נטען: " + e);
        }
        words = w.toArray(new String[0]);
        folds = f.toArray(new String[0]);
        masks = new int[folds.length];
        for (int i = 3; i < folds.length; i++) masks[i] = mask(folds[i]);
        pairs = p;
        whole = all;
        ids = id;
    }

    private static long key(int a, int b) { return (long) a << 32 | b; }

    private static int mask(String s) {
        int m = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = cls(s.charAt(i));
            if (!vowel(c)) m |= 1 << (c - 'א' & 31);
        }
        return m;
    }

    // ---------- דמיון בצליל ----------

    private static boolean vowel(char c) { return c == 'א' || c == 'ה' || c == 'ו' || c == 'י' || c == 'ע'; }

    private static char cls(char c) {
        switch (c) {
            case 'ט': return 'ת';
            case 'ח': case 'ק': return 'כ';
            case 'ע': case 'ה': return 'א';
            case 'ס': case 'ז': case 'צ': return 'ש';
            default: return c;
        }
    }

    private static final String NEAR = "בפ בו דת דט גכ גק מנ לר פו זש";

    private static double sub(char a, char b) {
        if (a == b) return 0;
        if (cls(a) == cls(b)) return a == 'צ' || b == 'צ' ? 0.5 : 0.25;
        if (vowel(a) && vowel(b)) return 0.4;
        for (int i = 0; i < NEAR.length(); i += 3) if (NEAR.charAt(i) == a && NEAR.charAt(i + 1) == b || NEAR.charAt(i) == b && NEAR.charAt(i + 1) == a) return 0.5;
        return 1;
    }

    private static double gap(String s, int i) { return i > 0 && s.charAt(i - 1) == s.charAt(i) ? 0.25 : vowel(s.charAt(i)) ? 0.35 : 1; }

    private static final double[] P = new double[40], Q = new double[40];

    static synchronized double distance(String a, String b, double max) {
        int n = a.length(), m = b.length();
        if (n > 38 || m > 38) return 99;
        double[] p = P, q = Q;
        p[0] = 0;
        for (int j = 0; j < m; j++) p[j + 1] = p[j] + gap(b, j);
        for (int i = 0; i < n; i++) {
            double ga = gap(a, i), min = q[0] = p[0] + ga;
            char x = a.charAt(i);
            for (int j = 0; j < m; j++) {
                double v = Math.min(p[j] + sub(x, b.charAt(j)), Math.min(p[j + 1] + ga, q[j] + gap(b, j)));
                q[j + 1] = v;
                if (v < min) min = v;
            }
            if (min > max) return 99;
            double[] z = p;
            p = q;
            q = z;
        }
        return p[m];
    }

    // ---------- המועמדים ----------

    static final class Fix {
        final String text;
        final double cost;
        final boolean known;
        /** המילה שהוחלפה אחרונה. */
        final String word;
        /** הפירוש הכללי של המשפט המתוקן, כשהמשפט עצמו לא מוכר מהמאגר. */
        String say;
        double rank;

        Fix(String text, double cost, boolean known, String word) {
            this.text = text;
            this.cost = cost;
            this.known = known;
            this.word = word;
            say = text;
            rank = cost - (known ? 0.18 : 0);
        }

        @Override public String toString() { return String.format(java.util.Locale.ROOT, "%.2f%s %s", cost, known ? "*" : "", text); }
    }

    private static int id(String w, Set<String> names) {
        String f = Lexicon.fold(w);
        Integer i = ids.get(f);
        return i == null || names.contains(f) ? STAR : i;
    }

    /** המשפט מוכר מהמאגר, עם שם או תוכן אחר במקום הכוכבית. */
    static boolean familiar(String t, Set<String> names) {
        load();
        StringBuilder k = new StringBuilder();
        int said = 0;
        boolean star = false;
        for (String x : t.split(" ")) {
            int i = id(x, names);
            if (i != STAR) said++;
            else star = true;
            if (i == STAR && k.length() > 1 && k.charAt(k.length() - 2) == '*') continue;
            if (Lexicon.fold(x).length() > 0) k.append(folds[i]).append(' ');
        }
        return (said > 1 || !star) && whole.contains(k.toString()); // "פתק *" מתאים לכל דבר
    }

    private static boolean name(String f, Set<String> names) {
        return names.contains(f) || f.length() > 3 && "לבמהוש".indexOf(f.charAt(0)) >= 0 && names.contains(f.substring(1));
    }

    /** משפטים מתוקנים, הטוב קודם. שם מהטלפון לא מחליפים. */
    static List<Fix> fixes(String t, Set<String> names) {
        load();
        Map<String, Fix> out = new HashMap<>();
        String[] w = t.split(" ");
        if (w.length < 2 && t.length() < 4 || w.length > 14) return new ArrayList<>();
        step(w, 0, 0, names, out);
        // מילה שנייה (ושלישית) שהשתבשה: ממשיכים מהתיקונים הטובים
        for (int round = 0; round < 2; round++) {
            List<Fix> l = sorted(out);
            int n = 0;
            for (Fix x : l) {
                if (n++ >= 3) break;
                if (!x.known) step(x.text.split(" "), x.cost, 1, names, out);
            }
        }
        return sorted(out);
    }

    private static List<Fix> sorted(Map<String, Fix> m) {
        List<Fix> l = new ArrayList<>(m.values());
        Collections.sort(l, new Comparator<Fix>() {
            @Override public int compare(Fix a, Fix b) { return Double.compare(a.cost - (a.known ? 0.18 : 0), b.cost - (b.known ? 0.18 : 0)); }
        });
        return l;
    }

    private static void step(String[] w, double base, int round, Set<String> names, Map<String, Fix> out) {
        for (int i = 0; i < w.length; i++) {
            String f = Lexicon.fold(w[i]);
            if (f.length() < 2 || Character.isDigit(f.charAt(0)) || f.charAt(0) < 'א' || name(f, names)) continue;
            int l = i == 0 ? START : id(w[i - 1], names), r = i == w.length - 1 ? END : id(w[i + 1], names);
            Integer me = ids.get(f);
            boolean fitsL = me != null && pairs.contains(key(l, me)), fitsR = me != null && pairs.contains(key(me, r));
            if (fitsL && fitsR || round > 0 && me != null) continue;
            double was = me == null ? 0 : fitsL || fitsR ? 0.3 : 0.14;
            int mk = mask(f);
            double[] top = {9, 9, 9, 9, 9};
            int[] at = new int[5];
            for (int v = 3; v < folds.length; v++) {
                String g = folds[v];
                int dl = g.length() - f.length();
                if (dl > 2 || dl < -2 || g.length() < 2 || Integer.bitCount(mk ^ masks[v]) > 3 || me != null && v == me) continue;
                int len = Math.max(f.length(), g.length());
                double d = distance(f, g, 0.56 * len) / len;
                if (d > 0.56) continue;
                boolean a = pairs.contains(key(l, v)), b = pairs.contains(key(v, r));
                if (!a && !b && (d > 0.2 || me != null)) continue;
                if (len <= 3 && !(a && b) && d > 0.15) continue;
                double c = d * (len <= 3 ? 1.15 : 1) + was + (a ? l == STAR ? 0.04 : 0 : 0.1) + (b ? r == STAR ? 0.04 : 0 : 0.1);
                for (int k = 0; k < top.length; k++) if (c < top[k]) {
                    for (int z = top.length - 1; z > k; z--) {
                        top[z] = top[z - 1];
                        at[z] = at[z - 1];
                    }
                    top[k] = c;
                    at[k] = v;
                    break;
                }
            }
            for (int k = 0; k < top.length && top[k] < 9; k++) {
                double c = base + top[k];
                if (c > MAX + 0.25) continue;
                String[] y = w.clone();
                y[i] = words[at[k]];
                String s = AssistantBase.join(java.util.Arrays.asList(y), " ");
                Fix old = out.get(s);
                if (old == null || old.cost > c) out.put(s, new Fix(s, c, familiar(s, names), words[at[k]]));
            }
        }
    }

    // ---------- בשרשרת הכללים ----------

    static boolean isName(Assistant a, String f) { return name(f, names(a)); }

    private static Set<String> names(Assistant a) {
        try {
            return TypoRescue.names(a.ctx, a.commandNames());
        } catch (Throwable e) {
            return new HashSet<>();
        }
    }

    /** לפני הכללים: רק משפט שאינו מוכר, שאחרי תיקון אחד קרוב הוא משפט שלם מהמאגר. null = לא. */
    static AssistantBase.Reply early(Assistant a, String t) {
        if (skip(a, t)) return null;
        Set<String> n = names(a);
        if (familiar(t, n)) return null;
        boolean odd = false;
        for (String x : t.split(" ")) {
            String f = Lexicon.fold(x);
            odd |= f.length() > 1 && f.charAt(0) >= 'א' && !ids.containsKey(f) && !name(f, n) && Lexicon.exact(f).isEmpty() && !Lexicon.filler(f) && !Vocab.contains(f);
        }
        if (!odd) return null;
        if (Cannot.is(t) || Reword.known(t, a) != null) return null; // ניסוח מוכר: אין מה לתקן
        List<Fix> l = new ArrayList<>();
        for (Fix x : fixes(t, n)) if (x.known && x.cost < 0.3) l.add(x);
        if (l.isEmpty()) return null;
        // שני תיקונים קרובים באותה מידה: לא כאן
        if (l.size() > 1 && l.get(1).cost - l.get(0).cost < 0.05 && DANGER.matcher(l.get(0).text).find() != DANGER.matcher(l.get(1).text).find()) return null;
        return run(a, t, l.subList(0, 1), n);
    }

    static boolean skip(Assistant a, String t) {
        if (depth > 0 || off || Meaning.busy() || TypoRescue.busy() || NluHook.busy() || Phrasing.busy() || Learned.busy() || a.stepping || a.commandDepth > 0 || a.listItems != null) return true;
        if (t.length() < 4 || t.length() > 90 || t.startsWith("כש")) return true;
        load();
        // סיפור, או משפט שרוב המילים שלו אינן של בקשות: דיבור רגיל
        Set<String> n = names(a);
        int odd = 0, all = 0;
        boolean named = false;
        for (String x : t.split(" ")) {
            String f = Lexicon.fold(x);
            boolean content = named; // השם שאחרי "תיקיית", "קובץ", "בשם": כל מילה
            named = x.matches("(?:ה|ל|ב|מ|מה)?(?:תיקיית|תיקייה|קובץ|פתק|שיר)|בשם|ששמה");
            if (content) continue;
            if (f.length() < 2 || Character.isDigit(f.charAt(0))) continue;
            all++;
            if (ids.containsKey(f) || name(f, n) || !Lexicon.exact(f).isEmpty() || Lexicon.filler(f)) continue;
            if (Lexicon.story(f)) return true;
            odd++;
        }
        return odd > 1 && odd * 5 > all * 2;
    }

    /** אחרי שאף כלל לא הבין. */
    static AssistantBase.Reply rescue(Assistant a, String t) {
        if (skip(a, t)) return null;
        Set<String> n = names(a);
        return run(a, t, fixes(t, n), n);
    }

    /** כלל תפס את הבקשה ונתקע ("לא מצאתי איש קשר בשם ..."): אולי מילה השתבשה. */
    static AssistantBase.Reply better(Assistant a, String t, AssistantBase.Reply r) {
        if (r == null || r.sure || r.notUnderstood || !Meaning.stuck(r) && !asksTime(r) || skip(a, t)) return r;
        Set<String> n = names(a);
        if (familiar(t, n)) return r;
        List<Fix> l = new ArrayList<>();
        for (Fix x : fixes(t, n)) if (x.cost < 0.36) l.add(x);
        AssistantBase.Reply u = l.isEmpty() ? null : run(a, t, l, n);
        return u == null ? r : u;
    }

    private static boolean asksTime(AssistantBase.Reply r) {
        return r.text != null && (r.text.startsWith("מתי להזכיר") || r.text.startsWith("באיזו שעה") || r.text.startsWith("לאיזו שעה"));
    }

    private static AssistantBase.Reply run(Assistant a, String t, List<Fix> fixes, Set<String> names) {
        long t0 = System.currentTimeMillis();
        List<String> ask = new ArrayList<>();
        List<Fix> good = weigh(a, t, fixes);
        int tries = 0;
        depth++;
        try {
            for (Fix x : good) {
                if (tries >= TRIES || System.currentTimeMillis() - t0 > 2500) break;
                if (AssistantBase.YES.matcher(x.text).matches() || AssistantBase.NO.matcher(x.text).matches()) continue;
                boolean danger = DANGER.matcher(x.text).find(), sure = x.rank <= (asks(x) ? t.indexOf(' ') == t.lastIndexOf(' ') && !ASKS_ITSELF.matcher(x.text).matches() ? 0.1 : SURE : ACT);
                if (danger || !sure || !ask.isEmpty()) {
                    if (x.rank > (x.known ? 0.5 : 0.44) || ask.size() == 1 && x.rank - good.get(0).rank > 0.1) break;
                    if (!ask.contains(x.say)) ask.add(x.say);
                    if (ask.size() >= 2) break;
                    continue;
                }
                tries++;
                AssistantBase.Reply r = a.handleInner(x.text, AssistantBase.normalize(x.text));
                if ((r == null || r.notUnderstood) && !x.say.equals(x.text)) r = a.handleInner(x.say, AssistantBase.normalize(x.say));
                if (r == null || r.notUnderstood || r.error && !x.known || !r.sure && Meaning.stuck(r) && !x.known) continue;
                if (immediate(r)) {
                    ask.add(x.say);
                    continue;
                }
                Files.log("מילה ששובשה: " + x + " (" + (System.currentTimeMillis() - t0) + "ms)");
                if (!r.error && r.text != null) r.text += "\n(הבנתי: \"" + x.say + "\")";
                r.sure = true;
                return r;
            }
        } finally {
            depth--;
        }
        return ask.isEmpty() ? null : question(ask);
    }

    /** רק תיקונים שיש להם פירוש: משפט מוכר, או משפט שהמילה החדשה היא זו שהסבירה אותו. */
    private static List<Fix> weigh(Assistant a, String t, List<Fix> fixes) {
        List<Fix> out = new ArrayList<>();
        Understand.World w = null;
        double was = 0;
        int n = 0;
        for (Fix x : fixes) {
            if (n++ >= 24 || x.rank > MAX) break;
            if (!x.known) {
                String f = Lexicon.fold(x.word);
                if (Lexicon.exact(f).isEmpty() || Lexicon.filler(f)) continue;
                try {
                    if (w == null) {
                        w = Meaning.world(a);
                        was = conf(Understand.read(t, w));
                    }
                    List<Understand.Guess> g = Understand.read(x.text, w);
                    double c = conf(g);
                    if (c < 0.7 || c < was + 0.1 || g.get(0).intent.matches(LOOSE)) continue;
                    x.say = g.get(0).canon;
                    x.rank -= (c - 0.7) * 0.3;
                } catch (Throwable e) {
                    continue;
                }
            }
            out.add(x);
        }
        Collections.sort(out, new Comparator<Fix>() {
            @Override public int compare(Fix p, Fix q) { return Double.compare(p.rank, q.rank); }
        });
        return out;
    }

    /** בקשות עם תוכן חופשי: כל מילה "מתאימה" להן, ולכן תיקון לא מלמד עליהן דבר. */
    private static final String LOOSE = "note_add|note_append|notes_search|shop_add|shop_remove|books_search|file_find|app_open|sms|whatsapp|ask_.*|songs_show";

    private static final Pattern QUESTION = Pattern.compile("^(?:ה?אם |עד |מ|ב|ל)?(?:מה|מהו|מהי|מתי|איזה|איזו|אילו|כמה|איפה|היכן|מי|עוד כמה|יש לי|סוף זמן|זמני|ממתי|איך)(?: |$).*");
    private static final Pattern ASKS_ITSELF = Pattern.compile("^(?:תתקשרי?|התקשר|תחייגי?|חייג|תצלצל|צלצל|תטלפן|תשלחי?|שלח|תודיע|תגיד ל|סמס|תסמס|תקריא|הקרא|תראה|הצג|תציג|תזכיר|תזכורת|תעיר|טיימר|נווט|תנווט|תנגן|תשמיע|נגן|השמע|תחפש|חפש|תמצא|תוסיף|הוסף|תרשום|רשום)(?: |$).*");

    /** תשובה בלבד, או בקשה ששואלת בעצמה או שקל לחזור ממנה: אפשר בלי לשאול קודם. */
    private static boolean asks(Fix x) {
        return QUESTION.matcher(x.text).matches() || ASKS_ITSELF.matcher(x.text).matches();
    }

    private static double conf(List<Understand.Guess> g) { return g.isEmpty() || g.get(0).canon == null ? 0 : g.get(0).conf; }

    private static boolean immediate(AssistantBase.Reply r) {
        for (AssistantBase.Action x : r.actions) if (x.label == null && x.kind == AssistantBase.Action.Kind.CALL) return true;
        return false;
    }

    static AssistantBase.Reply question(List<String> ask) {
        AssistantBase.Reply r = new AssistantBase.Reply(ask.size() == 1 ? "התכוונת ל\"" + ask.get(0) + "\"?" : "התכוונת ל:\n• " + ask.get(0) + "\n• " + ask.get(1));
        r.title = TITLE;
        r.speech = "התכוונת ל" + AssistantBase.join(ask, ", או ל") + "?" + (ask.size() == 1 ? "" : " אמור 'הראשון' או 'השני'.");
        r.sure = true;
        r.offer = new ArrayList<>();
        for (String s : ask) {
            AssistantBase.Action x = new AssistantBase.Action(AssistantBase.Action.Kind.ASK, s, s);
            r.actions.add(x);
            r.offer.add(x);
        }
        return r;
    }
}
