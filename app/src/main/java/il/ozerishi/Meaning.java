package il.ozerishi;

import android.content.Context;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * החיבור של {@link Understand} לשרשרת הכללים: כשאף כלל לא הבין (לפני כל הניחושים), וכשכלל הבין את הפעולה אבל לא מצא את
 * הנושא ("לא מצאתי איש קשר בשם דוד יישר כוח"). הבקשה נשלחת שוב לכללים בניסוח שהם מכירים, ולכן האישורים נשארים.
 */
final class Meaning {
    private Meaning() {
    }

    private static int depth;
    /** לבדיקות: בלי ההבנה הכללית - להשוות לפני ואחרי. */
    static boolean off;
    /** הגדרה של פקודה או כלל ("כשאני אומר...") - לא בקשה לעכשיו. */
    private static final String MACRO = "^(כש|בכל פעם|כל פעם|תיצור פקודה|צור פקודה|תעשה ש|הפעל מאקרו|תפעיל מאקרו).*";

    static boolean busy() {
        return depth > 0;
    }

    /** ההצעות מהבקשה האחרונה, כשלא היה בטוח מספיק כדי לבצע. */
    private static String offerFor;
    private static List<Understand.Guess> offers;

    /** התשובה, או null = לא הובן (ההצעות נשמרות ל-{@link #offer}). */
    static AssistantBase.Reply run(Assistant a, String raw, String t) {
        // בהרצות של ניחושים ותיקונים המשפט כבר שונה: "השער" -> "השיר" היה עוצר את המוזיקה
        if (depth > 0 || off || TypoRescue.busy() || NluHook.busy() || t.matches(MACRO)) return null;
        offerFor = null;
        offers = null;
        // שם של איש קשר לבד ("אבא", "סבתא נייד") - השאלה הרגילה אם להתקשר
        if (t.split(" ").length <= 3 && !a.stepping && a.commandDepth == 0) {
            AssistantBase.Reply who = a.bareContact(t);
            if (who != null) return who;
        }
        List<Understand.Guess> g;
        Understand.World w;
        long t0 = System.currentTimeMillis();
        try {
            boolean songs = Phone.songsReady();
            w = world(a);
            long tw = System.currentTimeMillis();
            g = Understand.read(raw, w);
            long tr = System.currentTimeMillis();
            if (!songs && (g.isEmpty() || g.get(0).conf < Understand.RUN) && Phone.awaitSongs(Understand.songsWait(raw))) g = Understand.read(raw, w = world(a));
            long t1 = System.currentTimeMillis();
            if (t1 - t0 > 1500) Files.log("הבנה איטית: " + (tw - t0) + "ms לשמות, " + (tr - tw) + "ms להבנה, " + (t1 - tr) + "ms לשירים"); // הבקשה עצמה כבר ביומן
        } catch (Throwable e) {
            Files.log("ההבנה הכללית נכשלה: " + e);
            return null;
        }
        if (g.isEmpty()) return null;
        int tries = 0;
        for (Understand.Guess x : g) {
            if (x.canon == null || x.conf < Understand.RUN || tries++ >= 2) continue;
            // שני פירושים שונים באותה מידה של ביטחון: לא מבצעים, מציעים את שניהם
            if (tries == 1 && close(g, x)) break;
            AssistantBase.Reply r = again(a, x.canon);
            if (r == null || r.notUnderstood) continue;
            if (immediateCall(r)) break; // "חיוג בלי אישור" לא חל על ניסוח שהובן מהקשר
            Files.log("הובן: " + x + " (" + (System.currentTimeMillis() - t0) + "ms)");
            return r;
        }
        AssistantBase.Reply ask = a.stepping || a.commandDepth > 0 || AssistantBase.THANKS.matcher(t).find() ? null : ask(a, g);
        if (ask != null) return ask;
        offerFor = t;
        offers = g;
        return null;
    }

    private static boolean close(List<Understand.Guess> g, Understand.Guess x) {
        for (Understand.Guess y : g) {
            if (y != x && y.canon != null && !y.intent.equals(x.intent) && x.conf - y.conf < 0.04 && !same(x.intent, y.intent)) return true;
        }
        return false;
    }

    /** כוונות שאחת מהן כוללת את השנייה: הראשונה ברשימה מנצחת. */
    private static boolean same(String a, String b) {
        String p = a + " " + b, q = b + " " + a;
        for (String s : new String[]{"play_song play_any", "play_artist play_any", "play_song play_artist", "music_next play_any", "music_prev play_any", "books_search books_list",
                "note_add shop_add", "zmanim shabbat"}) if (s.equals(p) || s.equals(q)) return true;
        return false;
    }

    /** כלל הבין את הפעולה אבל נתקע (לא נמצא, חסרה שעה): אם הפירוש הכללי מצליח - הוא. */
    static AssistantBase.Reply better(Assistant a, String raw, String t, AssistantBase.Reply r) {
        if (depth > 0 || off || r == null || r.sure || r.notUnderstood || !stuck(r) || t.matches(MACRO) || a.listItems != null) return r;
        List<Understand.Guess> g;
        try {
            g = Understand.read(raw, world(a));
        } catch (Throwable e) {
            return r;
        }
        for (Understand.Guess x : g) {
            if (x.canon == null || x.conf < Understand.RUN) break;
            if (AssistantBase.normalize(x.canon).equals(t)) break;
            AssistantBase.Reply u = again(a, x.canon);
            if (u == null || u.error || u.notUnderstood || stuck(u) || immediateCall(u)) continue;
            Files.log("הובן אחרי שהכלל נתקע: " + x);
            return u;
        }
        return r;
    }

    /** כלל עם פועל כללי עומד לבצע intent: אם הפירוש הברור הוא בקשה אחרת - התשובה שלה, אחרת null. */
    static AssistantBase.Reply instead(Assistant a, String raw, String intent) {
        if (depth > 0 || off || a.stepping) return null;
        List<Understand.Guess> g;
        try {
            g = Understand.read(raw, world(a));
        } catch (Throwable e) {
            return null;
        }
        if (g.isEmpty()) return null;
        Understand.Guess x = g.get(0);
        if (x.canon == null || x.conf < 0.82 || x.intent.equals(intent)) return null;
        AssistantBase.Reply r = again(a, x.canon);
        return r == null || r.notUnderstood || immediateCall(r) ? null : r;
    }

    /**
     * "לא הבנתי": קודם הפירושים הסבירים, ומההצעות האחרות - רק כאלה שיובנו (יומן 23.12.2026: הצעות שנלחצו ולא הובנו).
     */
    static AssistantBase.Reply tidy(Assistant a, String t, AssistantBase.Reply r) {
        if (r == null || depth > 0) return r;
        boolean unsure = "התכוונת ל…?".equals(r.title);
        if (!r.notUnderstood && !unsure) return r;
        List<String> near = near(t), cmds = a.commandNames();
        if (r.offer != null) for (AssistantBase.Action x : r.offer) {
            if (near.size() >= 3 || x.kind != AssistantBase.Action.Kind.ASK || x.arg == null || near.contains(x.arg)) continue;
            if (AssistantBase.normalize(x.arg).equals(t)) continue;
            if (cmds != null && cmds.contains(x.arg) || understood(a, x.arg)) near.add(x.arg);
        }
        if (near.isEmpty()) {
            AssistantBase.Reply n = new AssistantBase.Reply("לא הבנתי את הבקשה. אפשר לנסות ניסוח אחר, או לומר \"עזרה\".");
            n.error = true;
            n.notUnderstood = true;
            return n;
        }
        String head = unsure ? "לא בטוח שהבנתי" : "לא הבנתי את הבקשה";
        AssistantBase.Reply o = new AssistantBase.Reply(head + ". אולי התכוונת ל:\n• " + AssistantBase.join(near, "\n• "));
        o.title = r.title;
        o.error = r.error;
        o.notUnderstood = r.notUnderstood;
        o.speech = (unsure ? head : "לא הבנתי") + ". אולי התכוונת ל: " + AssistantBase.join(near, ", או ")
                + (near.size() > 1 ? ". אמור 'הראשון' או 'השני'." : ". אמור 'כן' כדי לבחור.");
        o.offer = new ArrayList<>();
        for (String s : near) {
            AssistantBase.Action x = new AssistantBase.Action(AssistantBase.Action.Kind.ASK, s, s);
            o.actions.add(x);
            o.offer.add(x);
        }
        if (o.notUnderstood) o.act(AssistantBase.Action.Kind.ASK, "עזרה", "עזרה");
        return o;
    }

    /** שם של זמר או שיר שנאמר יחד עם שם הנגן; null = לא מוכר. */
    static AssistantBase.Reply play(Assistant a, String what) {
        if (depth > 0) return null;
        for (Understand.Guess x : Understand.read("נגן " + what, world(a))) {
            if (x.canon == null || x.conf < Understand.RUN || !x.intent.matches("play_song|play_artist")) continue;
            AssistantBase.Reply r = again(a, x.canon);
            return r == null || r.notUnderstood ? null : r;
        }
        return null;
    }

    /** הכלל זיהה פעולה אבל לא השלים אותה: לא נמצא, או שאל על מה שכבר נאמר. */
    static boolean stuck(AssistantBase.Reply r) {
        if (r.error || AssistantLinks.STOP_ASK.equals(r.title)) return true;
        String s = r.text == null ? "" : r.text;
        return s.startsWith("לא מצאתי") || s.startsWith("רשימת הקניות ריקה") || s.startsWith("למי ל") || s.startsWith("מה לרשום") || s.startsWith("מה לכתוב") || s.startsWith("כדי לדעת מה המניין");
    }

    private static AssistantBase.Reply again(Assistant a, String canon) {
        depth++;
        try {
            return a.handleInner(canon, AssistantBase.normalize(canon));
        } finally {
            depth--;
        }
    }

    private static boolean immediateCall(AssistantBase.Reply r) {
        for (AssistantBase.Action x : r.actions) if (x.label == null && x.kind == AssistantBase.Action.Kind.CALL) return true;
        return false;
    }

    // ---------- תשובה לשאלה של העוזר ----------

    private static final long ASK_MS = 60 * 1000L;

    /** אחרי התשובה: אם העוזר שאל על פרט חסר ("מתי להזכיר?") - זוכרים את הבקשה, והמשפט הבא משלים אותה. */
    static void asked(Assistant a, String t, AssistantBase.Reply r) {
        a.askStem = null;
        if (off || r == null || r.text == null || a.listItems != null || !r.choices.isEmpty()) return;
        String s = r.text;
        char k = s.startsWith("מתי להזכיר") ? 'w' : s.startsWith("לאיזו שעה") ? 'w' : s.startsWith("מה לכתוב") ? 't' : s.startsWith("למי להתקשר") ? 'p' : 0;
        if (k == 0) return;
        if (s.startsWith("לאיזו שעה")) a.askStem = "תעיר אותי";
        else if (k == 'p') a.askStem = "תתקשר ל";
        // "תזכיר לי בשעה וחצי לקחת": השעה שתיאמר מחליפה את "בשעה וחצי"
        else a.askStem = k == 'w' ? t.replaceFirst(" ב-?שעה ו(?:חצי|רבע)(?= |$)", "") : t;
        a.askKind = k;
        a.askAt = System.currentTimeMillis();
    }

    /** המשפט כתשובה לשאלה הקודמת, או null (לא נשאל, או שזו בקשה חדשה). */
    static AssistantBase.Reply answer(Assistant a, String t) {
        String stem = a.askStem;
        if (stem == null || depth > 0 || a.stepping || System.currentTimeMillis() - a.askAt > ASK_MS) return null;
        a.askStem = null;
        if (t.matches("^(ביטול|בטל|תבטל|לא|עזוב|תעזוב|לא משנה|אין צורך|כלום)$")) return new AssistantBase.Reply("בסדר, ביטלתי.");
        String full;
        if (a.askKind == 'w') {
            // רק זמן, בלי שום דבר אחר
            java.util.Calendar now = java.util.Calendar.getInstance();
            HebNum.When w = HebNum.parseWhen(Understand.clock(t, now), now, true);
            if (w == null || w.rest.trim().length() > 0) return null;
            full = stem + " " + Understand.clock(t, now);
        } else {
            if (t.split(" ").length > 12 || t.matches("^ת?(?:כתוב|רשום|זכיר|שלח|תקשר|פתח|פעיל) .+") || understood(a, t)) return null;
            full = a.askKind == 'p' ? stem + t.replaceFirst("^ל-?", "") : stem + " " + t;
        }
        AssistantBase.Reply r = again(a, full);
        return r == null || r.notUnderstood || stuck(r) ? null : r;
    }

    // ---------- רק הנושא ברור ----------

    static final String ASK_TITLE = "מה לעשות?";

    private static AssistantBase.Reply ask(Assistant a, List<Understand.Guess> g) {
        if (g.get(0).canon != null && g.get(0).conf >= Understand.OFFER && !g.get(0).intent.equals("play_artist")) return null;
        String about = null;
        List<String[]> b = new ArrayList<>();
        for (Understand.Guess x : g) {
            if (x.canon != null || x.conf < 0.52) continue;
            if (about == null) about = x.about;
            if (x.intent.equals(Understand.ASK_ARTIST)) b.add(new String[]{"להשמיע שירים של " + x.about, "נגן את כל השירים של " + x.about});
            else if (x.intent.equals(Understand.ASK_PERSON)) {
                b.add(new String[]{"להתקשר ל" + x.about, "תתקשר ל" + x.about});
                b.add(new String[]{"לשלוח הודעה ל" + x.about, "שלח הודעה ל" + x.about});
            } else b.add(new String[]{"לפתוח את " + x.about, "פתח את " + x.about});
        }
        if (b.isEmpty()) return null;
        AssistantBase.Reply r = new AssistantBase.Reply("שמעתי \"" + about + "\". מה לעשות?");
        r.title = ASK_TITLE;
        r.speech = "שמעתי " + about + ". מה לעשות?" + (b.size() == 1 ? " " + b.get(0)[0] + "?" : "");
        r.offer = new ArrayList<>();
        for (String[] x : b) {
            if (r.offer.size() >= 3) break;
            AssistantBase.Action y = new AssistantBase.Action(AssistantBase.Action.Kind.ASK, x[0], x[1]);
            r.actions.add(y);
            r.offer.add(y);
        }
        return r;
    }

    /** "לא הבנתי": הפירושים שלא היו בטוחים מספיק - ראשונים ברשימת ההצעות. כולם בניסוחים שהכללים מבינים. */
    static List<String> near(String t) {
        List<String> out = new ArrayList<>();
        if (!t.equals(offerFor) || offers == null) return out;
        for (Understand.Guess x : offers) if (x.canon != null && x.conf >= Understand.OFFER && out.size() < 2 && !out.contains(x.canon)) out.add(x.canon);
        return out;
    }

    /** האם בקשה (הצעה, תיקון שנלמד) תובן - בלי לבצע אותה. */
    static boolean understood(Assistant a, String s) {
        String t = AssistantBase.normalize(s);
        for (String[] k : Suggest.KNOWN) if (k[0].equals(t)) return true;
        try {
            List<Understand.Guess> g = Understand.read(s, world(a));
            return !g.isEmpty() && g.get(0).canon != null && g.get(0).conf >= Understand.RUN;
        } catch (Throwable e) {
            return false;
        }
    }

    // ---------- מה יש בטלפון ----------

    private static final long APPS_MS = 5 * 60 * 1000L;
    private static Object songsOf, peopleOf;
    private static NameFinder songs, artists;
    private static List<Understand.Name> people = new ArrayList<>(), apps = new ArrayList<>(), prayers;
    private static long appsAt;

    private static final Object SONGS = new Object();

    /** בונה את החיפוש לפי צליל מרשימת השירים, כשהיא השתנתה. */
    static void warm(Context c) {
        synchronized (SONGS) {
            List<String[]> all = Phone.songNames(c);
            if (all != null && all != songsOf) {
                List<String> s = new ArrayList<>(), of = new ArrayList<>();
                Set<String> by = new LinkedHashSet<>(), seen = new HashSet<>();
                for (String[] x : all) {
                    if (hebrew(x[0])) {
                        s.add(x[0]);
                        of.add(x[1]);
                    }
                    for (int i = 1; i < x.length; i++) if (x[i] != null && seen.add(x[i]) && singer(x[i])) by.add(x[i].trim());
                }
                songs = new NameFinder(s, of);
                artists = new NameFinder(new ArrayList<>(by), null);
                songsOf = all;
            }
        }
    }

    static synchronized Understand.World world(Assistant a) {
        Context c = a.ctx;
        Understand.World w = new Understand.World();
        try {
            warm(c);
            w.songFinder = songs;
            w.artistFinder = artists;
        } catch (Throwable e) {
            Files.log("שמות השירים: " + e);
        }
        try {
            Object[] key = new Object[1];
            List<String> all = Contacts.names(c, key);
            if (key[0] != peopleOf || peopleOf == null) {
                List<Understand.Name> p = new ArrayList<>();
                for (String x : new HashSet<>(all)) p.add(new Understand.Name(x, null));
                people = p;
                peopleOf = key[0];
            }
            w.people = people;
        } catch (Throwable e) {
            // בלי הרשאה לאנשי קשר
        }
        try {
            long now = System.currentTimeMillis();
            if (apps.isEmpty() || now - appsAt > APPS_MS || Phone.testApps != null) {
                List<Understand.Name> p = new ArrayList<>();
                for (Phone.App x : Phone.apps(c)) if (x.label != null && x.label.length() > 1 && !x.pkg.equals(c.getPackageName())) p.add(new Understand.Name(x.label, null));
                apps = p;
                appsAt = now;
            }
            w.apps = apps;
            for (Phone.App x : Phone.players(c)) w.players.add(new Understand.Name(x.label, null));
        } catch (Throwable e) {
            // בלי רשימת אפליקציות
        }
        if (prayers == null) {
            List<Understand.Name> p = new ArrayList<>();
            for (String x : SiddurLink.names()) if (x.length() > 4) p.add(new Understand.Name(x, null));
            prayers = p;
        }
        if (SiddurLink.installed(c)) {
            w.prayers = prayers;
            w.siddurApp = SiddurLink.app(c);
        }
        w.seforimApp = SeforimApp.on(c);
        if (System.currentTimeMillis() - a.lastArtistAt < 15 * 60 * 1000L) w.lastArtist = a.lastArtist;
        return w;
    }

    /** שם שיכול להיות של זמר: בעברית, ולא כולו מילים כלליות ("מוזיקה", "שירים חדשים"). */
    static boolean singer(String s) {
        if (!hebrew(s) || s.length() > 40) return false;
        for (String x : new Understand.Name(s, null).words) if (x.length() > 1 && Lexicon.exact(x).isEmpty() && !Lexicon.filler(x)) return true;
        return false;
    }

    private static boolean hebrew(String s) {
        if (s == null || s.startsWith("<")) return false;
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= 'א' && s.charAt(i) <= 'ת') return true;
        return false;
    }
}
