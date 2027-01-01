package il.ozerishi;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import static org.junit.Assert.*;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.Assert.assertTrue;

/**
 * כמה בקשות העוזר מבין כשהן נאמרות אחרת: בקשות שנכתבו בלי לראות את הכללים (הטיות, סדר מילים, נימוס, מילים נרדפות,
 * בלי פועל, שגיאות הכתבה והקלדה), על טלפון מדומה עם שירים, אפליקציות ואנשי קשר. נבדקים גם הפעולה וגם הנושא
 * (הזמר, איש הקשר, השעה...). קובצי understand-*.tsv: קבוצה, תווית, נושא, סגנון, בקשה.
 * <p>
 * dev = הבקשות שלפיהן כותבים; held = בקשות שנשמרו בצד, ורק המספר הכולל שלהן נמדד. קובץ נוסף: -Dozer.understand=path.
 */
public class UnderstandTest {
    /** הטלפון המדומה: {אמן, שיר, תיקייה}. כל השמות מומצאים. */
    static final String[][] SONGS = {
            {"נחמן שטרנברג", "אורות בלילה", "נחמן שטרנברג"}, {"נחמן שטרנברג", "שבת אצל סבא", "נחמן שטרנברג"},
            {"נחמן שטרנברג", "ניגון הגעגועים", "נחמן שטרנברג"}, {"נחמן שטרנברג", "הלב שלי", "נחמן שטרנברג"},
            {"אליקים ברזילי", "תפילה לעני", "אליקים ברזילי"}, {"אליקים ברזילי", "מודה אני", "אליקים ברזילי"},
            {"אליקים ברזילי", "בואי בשלום", "שירי שבת"}, {"מקהלת ענבלי זהב", "ירושלים שלי", "מקהלות"},
            {"מקהלת ענבלי זהב", "שמחת בית השואבה", "מקהלות"}, {"מקהלת ענבלי זהב", "הללויה", "מקהלות"},
            {"איציק מלכיאל", "ילד של אבא", "איציק מלכיאל"}, {"איציק מלכיאל", "דרך ארוכה", "איציק מלכיאל"},
            {"איציק מלכיאל", "תחזיקו חזק", "חתונה"}, {"דודי פרנקל", "אשרי האיש", "דודי פרנקל"},
            {"דודי פרנקל", "ואהבת", "דודי פרנקל"}, {"דודי פרנקל", "לחיים לחיים", "חתונה"},
            {"שמוליק אדלשטיין", "מי האיש", "שמוליק אדלשטיין"}, {"שמוליק אדלשטיין", "רק ניגון", "שמוליק אדלשטיין"},
            {"שמוליק אדלשטיין", "לך דודי החדש", "שירי שבת"}};
    static final String[][] APPS = {{"נגן מקשים", "com.keyplayer.app"}, {"מוזיק מקשים", "com.key2.player"}, {"אמרי פי", "com.siduri.app"},
            {"מחשבון", "com.android.calculator2"}, {"מצלמה", "com.android.camera"}, {"גלריה", "com.android.gallery3d"},
            {"הגדרות", "com.android.settings"}, {"אנשי קשר", "com.android.contacts"}, {"הודעות", "com.android.mms"},
            {"מובידוס", "ari.moovidos.com"}, {"שעון", "com.android.deskclock"}, {"רשמקול", "com.android.soundrecorder"},
            {"מנהל קבצים", "com.example.filemanager"}, {"OsmAnd", "net.osmand"}, {"מראה לתפילין", "com.example.tefillin"},
            {"שלט למזגן", "com.example.remote"}, {"רדיו קול ברמה", "com.example.radio"}, {"לוח שנה", "com.android.calendar"},
            {"WhatsApp", "com.whatsapp"}, {"מילון כיס", "com.example.dict"}};

    @BeforeClass
    public static void phone() throws IOException {
        CorpusEvalTest.phone();
        world();
        Meaning.off = System.getenv("MEANING_OFF") != null;
    }

    /** SONGS, ואחריהם ספרייה גדולה מקובץ (אמן, שיר, תיקייה) - למדידה עם אלפי שירים. */
    private static String[][] library(String path) {
        if (path == null) return SONGS;
        List<String[]> l = new ArrayList<>(Arrays.asList(SONGS));
        try (BufferedReader r = new BufferedReader(new InputStreamReader(new FileInputStream(path), StandardCharsets.UTF_8))) {
            for (String x; (x = r.readLine()) != null; ) l.add(x.split("\t"));
        } catch (IOException e) {
            throw new RuntimeException(e);
        }
        return l.toArray(new String[0][]);
    }

    static void world() {
        Phone.testSongs = library(System.getenv("UNDERSTAND_LIB"));
        Phone.testApps = APPS;
        Phone.resetSongs();
        Phone.warmSongs(null);
    }

    @AfterClass
    public static void restore() {
        Meaning.off = false;
        Phone.testSongs = null;
        AssistantBase.testTrace = null;
        Phone.testApps = null;
        Phone.resetSongs();
        CorpusEvalTest.restore();
    }

    static List<String[]> read(InputStream in) throws IOException {
        List<String[]> out = new ArrayList<>();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        String l;
        while ((l = r.readLine()) != null) {
            if (l.startsWith("#") || l.trim().length() == 0) continue;
            String[] p = l.split("\t");
            if (p.length == 5) out.add(p);
        }
        r.close();
        return out;
    }

    /** כל מה שהמשתמש רואה או שהטלפון יעשה, לבדיקת הנושא. */
    static String blob(AssistantBase.Reply r) {
        StringBuilder b = new StringBuilder();
        for (String s : new String[]{r.title, r.text, r.speech}) if (s != null) b.append(s).append('\n');
        for (List<AssistantBase.Action> l : Arrays.asList(r.actions, r.choices)) {
            for (AssistantBase.Action a : l) b.append(a.label).append(' ').append(a.arg).append('\n');
        }
        return b.toString();
    }

    static String key(String s) {
        return s.replaceAll("[\u0591-\u05C7\"'״׳]", "").replace('-', ' ').toLowerCase();
    }

    /** התווית של התשובה: כמו במבחן הקבוע, ובנוסף הנושאים שאין שם. */
    static String label(CorpusEvalTest.Res x) {
        AssistantBase.Reply r = x.reply;
        if (r == null) return x.handler == null ? "EXC" : x.handler;
        String t = CorpusEvalTest.nz(r.title), s = CorpusEvalTest.nz(r.text);
        if (r.notUnderstood) return "nu";
        if (t.contains("סידור") || (s.contains("אמרי פי") || s.contains(SiddurLink.APP)) && !s.startsWith("פותח את אמרי פי") && !s.startsWith("פותח את " + SiddurLink.APP)
                || t.startsWith("אמרי פי")) return "prayer";
        if (t.startsWith("חיפוש בספרים") || s.contains("ספרי אוצריא") || s.contains("בספרים")) return "books_search";
        if (t.startsWith("ספרים") || s.contains("הספרים")) return "books_list";
        if (t.equals("גיבוי הגדרות")) return "settings_backup";
        return x.pred;
    }

    static final String OBJECT_ASK = "מה לעשות?";

    static Set<String> expand(String want) {
        Set<String> s = new HashSet<>();
        s.add(want);
        String[][] same = {{"play_artist", "music_play", "music_*"}, {"play_song", "music_play", "music_*"},
                {"play_any", "music_play", "music_*", "app_open"}, {"music_pause", "music_*"}, {"music_next", "music_*"},
                {"music_prev", "music_*"}, {"volume_up", "volume_*"}, {"volume_down", "volume_*"}, {"silent", "ringer_*"},
                {"vibrate", "ringer_*"}, {"ring_normal", "ringer_*"}, {"flashlight_on", "flashlight_*"},
                {"flashlight_off", "flashlight_*"}, {"missed_calls", "calls_log"}, {"calendar_view", "agenda"},
                {"camera", "camera_*", "app_open"}, {"record", "record_*", "app_open"}, {"hebdate", "date"},
                {"navigate", "transit", "map_search"}, {"books_list", "books_search"}, {"alarms_show", "alarm_set"},
                {"zmanim", "minyan"}, {"shabbat", "zmanim"}, {"where_am_i", "EXC"}, {"brightness", "EXC"}};
        for (String[] f : same) if (f[0].equals(want)) s.addAll(Arrays.asList(f));
        return s;
    }

    /** מה הובן: לפי המקום שהבקשה הגיעה אליו (AssistantBase.trace), ואם אין - לפי התשובה. */
    static boolean hits(CorpusEvalTest.Res x, List<String> trace, String want, String object) {
        String last = trace.isEmpty() ? null : trace.get(trace.size() - 1);
        String got = label(x), about = x.reply == null ? "" : blob(x.reply);
        if (last != null && !got.equals("nu")) {
            got = last.substring(0, last.indexOf('|'));
            about += last.substring(last.indexOf('|') + 1);
        }
        if (!expand(want).contains(got)) return false;
        if (object.equals("-")) return true;
        if (x.reply == null && last == null) return true; // הגיע למטפל הנכון, והתשובה לא אפשרית בלי טלפון
        String b = key(about);
        for (String o : object.split("\\|")) {
            String k = key(o);
            if (o.equals("שקיעה")) k = "שקיע";
            if (o.equals("הנץ") && b.contains("זריחה")) continue;
            boolean ok = b.replace("שעל ", "על ").contains(k.replace("שעל ", "על "));
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d+):(\\d\\d)$").matcher(o);
            if (!ok && m.find()) { // "בשבע" בערב = 19:00
                int h = Integer.parseInt(m.group(1));
                ok = b.contains((h + 12) % 24 + ":" + m.group(2));
            }
            if (!ok) return false;
        }
        return true;
    }

    /** מה הוצע בתשובה: "התכוונת ל..." או כפתורים אחרי "לא הבנתי" - האם אחת ההצעות הראשונות היא מה שהתכוונו. */
    static boolean offers(CorpusEvalTest.Res x, String want, String object) {
        if (x.reply == null) return false;
        int n = 0;
        for (AssistantBase.Action a : x.reply.actions) {
            if (a.kind != AssistantBase.Action.Kind.ASK || a.arg == null || "עזרה".equals(a.arg) || ++n > 3) continue;
            AssistantBase.testTrace = new ArrayList<>();
            CorpusEvalTest.Res y = CorpusEvalTest.run(new CorpusEvalTest.Phone(), a.arg);
            if (hits(y, AssistantBase.testTrace, want, object)) return true;
        }
        return false;
    }

    /**
     * right / offer (לא בוצע, אבל ההצעה הנכונה על המסך) / nu (לא הובן, בלי הצעה נכונה) / wrong (תשובה או שאלה לא נכונה,
     * בלי פעולה) / acted (פעולה לא נכונה שבוצעה מיד).
     */
    static String outcome(CorpusEvalTest.Res x, List<String> trace, String want, String object) {
        // "תפתח את החלון": "לא מצאתי אפליקציה בשם החלון" לא עשה דבר, כמו "לא הבנתי"
        if (x.reply != null && x.reply.text != null && x.reply.text.startsWith("לא מצאתי בטלפון אפליקציה בשם")) return want.equals("none") || want.equals("other") ? "right" : "nu";
        String got = label(x);
        boolean asks = x.reply != null && ("התכוונת ל…?".equals(x.reply.title) || OBJECT_ASK.equals(x.reply.title));
        boolean acted = !asks && CorpusEvalTest.acted(x);
        if (want.equals("none") || want.equals("other")) {
            if (got.equals("nu") || got.equals("no_skill") || asks) return "right";
            return acted ? "acted" : want.equals("other") ? "right" : "wrong";
        }
        if (!asks && !got.equals("nu") && hits(x, trace, want, object)) return "right";
        if (asks || got.equals("nu")) return offers(x, want, object) ? "offer" : asks ? "wrong" : "nu";
        return acted || got.equals("app_open") || !trace.isEmpty() && trace.get(trace.size() - 1).matches("(app_open|navigate).*") ? "acted" : "wrong";
    }

    static final class Sum {
        final Map<String, Integer> n = new TreeMap<>();
        int all;

        void add(String o) {
            all++;
            Integer v = n.get(o);
            n.put(o, v == null ? 1 : v + 1);
        }

        int get(String o) {
            Integer v = n.get(o);
            return v == null ? 0 : v;
        }

        double pct(String o) {
            return all == 0 ? 0 : 100.0 * get(o) / all;
        }

        @Override public String toString() {
            return String.format("%4d: right %.1f%% offer %.1f%% nu %.1f%% wrong %.1f%% acted %d", all, pct("right"), pct("offer"), pct("nu"), pct("wrong"), get("acted"));
        }
    }

    static Map<String, Sum> measure(List<String[]> rows, PrintWriter out, boolean details) {
        Map<String, Sum> m = new TreeMap<>();
        for (String[] p : rows) {
            List<String> trace = AssistantBase.testTrace = new ArrayList<>();
            CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), p[4]);
            String o = outcome(x, trace, p[1], p[2]);
            boolean none = p[1].equals("none") || p[1].equals("other");
            for (String k : new String[]{none ? "=none" : "=requests", p[0] + (none ? " none" : " requests"), "label " + p[1], none ? "" : "style " + p[3]}) {
                if (k.isEmpty()) continue;
                Sum s = m.get(k);
                if (s == null) m.put(k, s = new Sum());
                s.add(o);
            }
            if (details && out != null) out.println(o + "\t" + (trace.isEmpty() ? label(x) : trace.get(trace.size() - 1)) + "\t" + p[0] + "\t" + p[1] + "\t" + p[2] + "\t" + p[3] + "\t" + p[4] + "\t"
                    + (x.reply == null ? x.where : CorpusEvalTest.cut(CorpusEvalTest.nz(x.reply.title) + " / " + x.reply.text, 110) + " " + CorpusEvalTest.actions(x.reply.actions)));
        }
        return m;
    }

    /** הסף נמוך מעט מהתוצאה ביום הכתיבה (23.12.2026: 94% ו-83%; לפני ההבנה הכללית 55% ו-58%). */
    @Test
    public void wordingsAreUnderstood() throws IOException {
        check("understand-dev.tsv", 90, 84);
        check("understand-held.tsv", 80, 86);
        // סבב שני (23.12.2026): בקשות חדשות, שתי חצאים אקראיים; לפני ההבנה הכללית 61% ו-64%
        check("understand-dev2.tsv", 86, 85);
        check("understand-held2.tsv", 88, 80);
    }

    private static void check(String name, double min, double safe) throws IOException {
        Map<String, Sum> m = measure(read(UnderstandTest.class.getResourceAsStream("/corpus/" + name)), null, false);
        System.out.println(name + " " + m.get("=requests") + " | לא בקשות " + m.get("=none"));
        assertTrue(name + ": " + m.get("=requests"), m.get("=requests").pct("right") >= min);
        assertTrue(name + ": " + m.get("=requests"), m.get("=requests").get("acted") <= 5);
        assertTrue(name + ": " + m.get("=none"), m.get("=none").pct("right") >= safe);
    }

    private static AssistantBase.Reply ask(CorpusEvalTest.Phone p, String s) {
        return p.a.handle(s);
    }

    private static String trace(String s) {
        AssistantBase.testTrace = new ArrayList<>();
        CorpusEvalTest.run(new CorpusEvalTest.Phone(), s);
        return AssistantBase.testTrace.toString();
    }

    /** כל בקשה שההבנה הכללית מנסחת חייבת להיות מובנת לכללים. */
    @Test
    public void canonicalRequestsWork() {
        for (String c : Understand.canons()) {
            CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), c);
            assertTrue(c + " -> " + (x.reply == null ? x.where : x.reply.text), x.exc != null || !x.reply.notUnderstood /* קריסה ב-JVM = הגיע לביצוע */);
        }
        for (String[] k : Suggest.KNOWN) {
            CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), k[0]);
            assertTrue(k[0], x.exc != null || !x.reply.notUnderstood);
        }
    }

    @Test
    public void moreOfTheSameSinger() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(ask(p, "שירים של דודי פרנקל").text.contains("דודי פרנקל"));
        assertTrue(ask(p, "עוד שירים שלו").text.contains("דודי פרנקל"));
        // בלי תשובה קודמת אין למי לכוון
        assertTrue(!ask(new CorpusEvalTest.Phone(), "עוד שירים שלו").text.contains("דודי"));
    }

    @Test
    public void onlySubjectAsks() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = ask(p, "איציק מלכיאל");
        assertTrue(r.text, Meaning.ASK_TITLE.equals(r.title) && r.offer.get(0).arg.contains("איציק מלכיאל"));
        assertTrue(ask(p, "הראשון").text.contains("איציק מלכיאל"));
        // שם עם פועל שלא קשור אליו - לא שואלים
        assertTrue(!Meaning.ASK_TITLE.equals(ask(new CorpusEvalTest.Phone(), "תדליק את הדוד").title));
    }

    @Test
    public void answerCompletesTheQuestion() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(ask(p, "תזכיר לי לקנות חלב").text.startsWith("מתי להזכיר"));
        AssistantBase.Reply r = ask(p, "בשש בערב");
        assertTrue(r.title + r.text, r.title.startsWith("אזכיר") && r.text.contains("לקנות חלב"));
        p = new CorpusEvalTest.Phone();
        ask(p, "תזכיר לי לקנות חלב");
        assertTrue(ask(p, "מה השעה").text.startsWith("השעה")); // בקשה חדשה, לא תשובה
        p = new CorpusEvalTest.Phone();
        ask(p, "שלח הודעה לאמא");
        r = ask(p, "שאני בדרך");
        assertTrue(r.title + r.text, r.title.contains("אמא") && r.text.contains("אני בדרך"));
        p = new CorpusEvalTest.Phone();
        ask(p, "תוסיף חלב לרשימת הקניות");
        assertTrue(ask(p, "וגם ביצים").text.contains("ביצים"));
    }

    @Test
    public void playerNameIsWhereToPlay() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.testTrace = new ArrayList<>();
        assertTrue(ask(p, "פתח את דודי פרנקל בנגן מקשים").text.contains("דודי פרנקל"));
        assertTrue(!AssistantBase.testTrace.toString().contains("app_open"));
        assertTrue(trace("פתח את נגן מקשים").contains("נגן מקשים"));
    }

    @Test
    public void suggestionsAreChecked() {
        AssistantBase.Reply r = ask(new CorpusEvalTest.Phone(), "פתח את הנוסח הישן");
        for (AssistantBase.Action a : r.actions) assertTrue(a.arg, a.arg == null || !a.arg.contains("הנוסח"));
    }

    @Test
    public void ordinaryTalkDoesNothing() {
        for (String s : new String[]{"סגור את השער", "תשלח חבילה לאמא", "הוא תמיד מרים את הקול כשהוא כועס", "אבא כותב מכתב לסבתא", "תשלח את הילד הביתה",
                "תבשל לי משהו טעים", "יוסי לוי מוסר דרישת שלום", "איזה שיר יפה זה היה", "הפנס של האופניים נשבר",
                "תנקה את המסך של הרכב", "מתי אתה חוזר הביתה", "זה השיר האחרון ודי"}) {
            CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), s);
            assertTrue(s + " -> " + x.pred, x.exc == null && !CorpusEvalTest.acted(x));
        }
    }

    /** שם מתוך אלפי שירים, גם כשנשמע לא מדויק - וגם כשהוא האחרון ברשימה. */
    @Test
    public void everySongIsFound() {
        String[] a = {"שמחה", "נשמה", "ירושלים", "אמונה", "כנפיים", "מדבר", "חלום", "דמעה", "ציפור", "שושנה", "מנורה", "תקווה"}, b = {"רחוקה", "קרובה", "גדולה", "חדשה", "ישנה", "טובה", "לבנה", "כחולה"};
        List<String> n = new ArrayList<>(), by = new ArrayList<>();
        for (int i = 0; i < 9000; i++) {
            n.add(a[i % 12] + " " + b[i / 12 % 8] + " " + (i / 96 + 1));
            by.add("זמר מומצא");
        }
        n.add("ניגון הגעגועים");
        by.add("נחמן שטרנברג");
        Understand.World w = new Understand.World();
        w.songFinder = new NameFinder(n, by);
        w.artistFinder = new NameFinder(Arrays.asList("נחמן שטרנברג", "דודי פרנקל"), null);
        for (String s : new String[]{"תשמיע את השיר ניגון הגעגועים", "ניגון הגעגוים תנגן לי", "תנגן ניגון הגאגועים", "תנגן ניגון הגעגועימ"}) {
            List<Understand.Guess> g = Understand.read(s, w);
            assertTrue(s, !g.isEmpty() && "תפעיל את השיר ניגון הגעגועים".equals(g.get(0).canon));
        }
        assertTrue(Understand.read("שירים של נחמן שטנברג", w).get(0).canon.contains("נחמן שטרנברג"));
    }

    @Test
    public void openTheListShowsIt() {
        assertTrue(ask(new CorpusEvalTest.Phone(), "רשימת הקניות תפתח").text.contains("ריקה"));
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        ask(p, "תוסיף חלב לרשימת הקניות");
        assertTrue(ask(p, "רשימת הקניות תפתח").text.contains("חלב"));
        assertTrue(ask(p, "תפתח את רשימת הקניות").text.contains("חלב"));
    }

    /** יומן 23.12.2026: "עוד" נשמע כמו "עודיה", והבקשה הלכה לזמר אחר. */
    @Test
    public void theLastSingerStays() {
        Phone.testSongs = java.util.Arrays.copyOf(SONGS, SONGS.length + 1);
        Phone.testSongs[SONGS.length] = new String[]{"עודיה", "אחר", "עודיה אלמוג"};
        Phone.resetSongs();
        try {
            CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
            assertTrue(ask(p, "תביא לי את השירים של דודי פרנקל").text.contains("דודי פרנקל"));
            assertTrue(ask(p, "עוד שירים שלו?").text.contains("דודי פרנקל"));
            assertTrue(ask(p, "עוד שירים שלה").text.contains("דודי פרנקל"));
            assertTrue(ask(p, "עוד היה אלמוג").text.contains("עודיה אלמוג"));
        } finally {
            world();
        }
    }

    @Test
    public void songsAreShownOrPlayed() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        Assistant.Reply r = ask(p, "תראה לי אילו שירים יש לי של דודי פרנקל");
        assertTrue(r.title, r.title.startsWith("השירים של דודי פרנקל"));
        for (Assistant.Action a : r.actions) assertTrue(a.label != null); // שום דבר לא מתנגן לבד
        r = ask(p, "פתח את דודי פרנקל במיוזיק מקשים");
        assertTrue(r.text, r.text.contains("דודי פרנקל"));
        r = ask(p, "פתח את דודי פרנקל ומיוזיק מקשים");
        assertTrue(r.text, r.text.contains("דודי פרנקל"));
    }

    /** דיבור על דבר אחר, עם מילה אחת של הטלפון. */
    @Test
    public void foreignWordsStopQuickRules() {
        for (String s : new String[]{"הפנס של האופניים נשבר", "תנקה את המסך של הרכב"}) assertTrue(s, Understand.foreign(s));
        for (String s : new String[]{"תדליק את הפנס בבקשה", "תגביר קצת את הקול", "תנמיך לי את המוזיקה", "כבה את הפנס של הטלפון", "תנקה את המסך"}) assertTrue(s, !Understand.foreign(s));
    }

    /** הסידור הישן, החדש, או שניהם - וגם כשנאמר השם של זה שלא מותקן. */
    @Test
    public void bothSiddurs() {
        String[][] all = Phone.testApps;
        String[] old = {"אמרי פי", "com.siduri.app"}, now = {"הגיון ליבי", "il.hegyonlibi"};
        try {
            for (int k = 1; k < 4; k++) {
                List<String[]> l = new ArrayList<>();
                l.add(new String[]{"מחשבון", "com.android.calculator2"});
                if ((k & 1) != 0) l.add(old);
                if ((k & 2) != 0) l.add(now);
                Phone.testApps = l.toArray(new String[0][]);
                String want = (k & 2) != 0 ? now[0] : old[0];
                for (String s : new String[]{"תפתח תפילת מנחה", "פתח מנחה בסידור אמרי פי", "תפתח תפילת מנחה באמרי פי", "פתח מנחה בסידור הגיון ליבי", "תפתח מנחה בהגיון לבי"}) {
                    CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), s);
                    assertTrue(k + " " + s + " -> " + (x.reply == null ? x.where : x.reply.text), x.exc != null || x.reply.text.contains(want));
                }
            }
        } finally {
            Phone.testApps = all;
        }
    }

    @Test
    public void openingsAndPhones() {
        String[][] t = {{"כשתוכל תגביר קצת את הווליום", "תגביר את הקול"}, {"אם אתה יכול, תפתח את המחשבון", "פתח את מחשבון"},
                {"ליוסי לוי תעשה טלפון", "תתקשר ליוסי לוי"}, {"תביא לי את הטלפון של יוסי לוי", "מה המספר של יוסי לוי"},
                {"תכנס לווצאפ", "פתח את WhatsApp"}, {"תפתח אוסם אנד", "פתח את OsmAnd"}, {"נצלצל ליעל לראות מה איתה", "תתקשר ליעל"},
                {"תחזיר טלפון לסבתא", "תתקשר לסבתא"}, {"מה כתוב על השבת אבידה", "חפש בספרים השבת אבידה"},
                {"תזכורת לעוד שעה להתקשר לסבא", "תזכיר לי בעוד שעה להתקשר לסבא"}, {"שיר אחר בבקשה", "השיר הבא"},
                {"תכתוב לרוני אני כבר באוטובוס", "שלח הודעה לרוני אני כבר באוטובוס"}};
        for (String[] x : t) org.junit.Assert.assertEquals(x[0], x[1], Understand.read(x[0], Meaning.world(new CorpusEvalTest.Phone().a)).get(0).canon);
        // נימוס, לא כלל של "כש..."
        assertTrue(!ask(new CorpusEvalTest.Phone(), "כשתוכל תזכיר לי מחר בשמונה לקום").text.contains("להגיב"));
    }

    @Test
    public void times() {
        java.util.Calendar now = java.util.Calendar.getInstance();
        now.set(2026, java.util.Calendar.DECEMBER, 23, 10, 0, 0); // יום רביעי
        String[][] t = {{"מחר בבוקר בשמונה ועשרים להביא ספר", "24 08:20 להביא ספר"}, {"בצהריים לטפל במסמכים", "23 13:00 לטפל במסמכים"},
                {"בשבע פחות רבע בערב לצאת", "23 18:45 לצאת"}, {"ביום חמישי בשעה 9 לשלם", "24 09:00 לשלם"}, {"ביום שלישי בשמונה בערב שיעור", "29 20:00 שיעור"},
                {"מחרתיים בארבע אחרי הצהריים רופא", "25 16:00 רופא"}, {"רבע לשש בבוקר", "24 05:45 "}, {"בעוד שעה להוריד כביסה", "23 11:00 להוריד כביסה"},
                {"בחמש ארבעים וחמש לצאת", "23 17:45 לצאת"}};
        for (String[] x : t) {
            HebNum.When w = HebNum.parseWhen(Understand.clock(x[0], now), now, true);
            assertTrue(x[0], w != null);
            org.junit.Assert.assertEquals(x[0], x[1].trim(), (new java.text.SimpleDateFormat("dd HH:mm").format(w.at.getTime()) + " " + w.rest.trim()).trim());
        }
    }

    @Test
    public void singersAreDictationHints() {
        Set<String> h = new java.util.LinkedHashSet<>();
        Hotwords.addSingers(h, Phone.songNames(null));
        Hotwords.addSongs(h, Phone.songHints(null), 500);
        assertTrue(h.toString(), h.contains("דודי פרנקל") && h.contains("פרנקל") && h.contains("אשרי האיש"));
        assertTrue(h.toString(), !h.contains("ואהבת") && !h.contains("שירי שבת") && !h.contains("חתונה"));
    }

    @Test
    public void extraFile() throws IOException {
        String path = System.getenv("UNDERSTAND");
        if (path == null) return;
        boolean details = System.getenv("UNDERSTAND_BLIND") == null;
        try (PrintWriter w = CorpusEvalTest.out("understand-extra.tsv")) {
            for (Map.Entry<String, Sum> e : measure(read(new FileInputStream(new File(path))), w, details).entrySet()) {
                if (details || e.getKey().startsWith("=") || e.getKey().contains(" requests") || e.getKey().contains(" none")) System.out.println(e.getKey() + " " + e.getValue());
            }
        }
        assertTrue(true);
    }

    /** מהלוג של 79: סדר מילים הפוך לחיוג, "את" שנצמדה, וקובץ לפי שם. */
    @Test public void otherOrders() {
        Understand.World w = new Understand.World();
        w.people = new java.util.ArrayList<>();
        w.people.add(new Understand.Name("א אבא", null));
        for (String t : new String[]{"לאבא טלפון תעשה", "לי אבא בטלפון תעשה", "לאבא תעשה טלפון"}) assertEquals(t, "call", Understand.read(t, w).get(0).intent);
        assertEquals("contact_number", Understand.read("הטלפון של אבא", w).get(0).intent);
        assertEquals("מחק תזכורת", Understand.read("תמחקת תזכורת", w).get(0).canon);
        for (String t : new String[]{"תחפש לי מסמך בשם חוזה שכירות", "קובץ בשם חוזה שכירות במכשיר", "איפה הקובץ חוזה שכירות"}) {
            assertEquals(t, "חפש קובץ חוזה שכירות", Understand.read(t, w).get(0).canon);
            assertNotNull(FileFinder.parse(Understand.read(t, w).get(0).canon));
        }
    }

    /** שיר ששמו "את": לא חוטף בקשה של זמר (יומן 23.12.2026, 3 שניות על ניסיון שגוי). */
    @Test public void aSongNamedLikeAFiller() {
        Understand.World w = new Understand.World();
        w.songs = new java.util.ArrayList<>();
        w.artists = new java.util.ArrayList<>();
        for (String x : new String[]{"את", "שלי"}) w.songs.add(new Understand.Name(x, "דודי פרנקל"));
        w.artists.add(new Understand.Name("דודי פרנקל", null));
        assertEquals("play_artist", Understand.read("תביא לי את השירים של דודי פרנקל", w).get(0).intent);
        assertEquals("play_any", Understand.read("תביא לי את השירים שלי", w).get(0).intent);
        assertEquals("תפעיל את השיר שלי", Understand.read("תפעיל את השיר שלי", w).get(0).canon);
    }

    /** מה נמחק מהניסוחים שנלמדו בגרסאות קודמות, ומה נשאר. */
    @Test public void oldLearnedPairs() {
        Understand.World w = new Understand.World();
        assertTrue(Learned.stale("עוד שירים שלו", "נגן שירים של דודי פרנקל", w));
        assertTrue(Learned.stale("תזכורת לבנק", "תזכיר לי בעוד 3 שעות לבנק", w));
        assertFalse(Learned.stale("הדבר הקטן שמאיר", "הדלק פנס", w));
    }

    /** רישום בשמירת סדרים מגיע לאפליקציה לפני הפתקים, הקניות והספרים; בלי האפליקציה "סדר ב" לבד אינו רישום. */
    @Test public void sederGoesToItsApp() {
        String[][] all = Phone.testApps;
        try {
            Phone.testApps = new String[][]{{"שמירת סדרים", Sedarim.PKG}, {"מחשבון", "com.android.calculator2"}};
            for (String t : new String[]{"סדר ב", "סדר ב'.", "תרשום הגעה לסדר ב", "רשום שהגעתי לסדר א", "תוסיף הגעה לסדר א", "יצאתי מסדר ב", "מה רשום היום בסדרים", "בטל את ההגעה לסדר ב",
                    "איחרתי לסדר א, זה מאושר", "מתי הגעתי לסדר ב?", "אפשר בבקשה לרשום לי הגעה לסדר ב"}) {
                CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), t);
                assertTrue(t + " -> " + x.where + " " + (x.reply == null ? "" + x.exc : x.reply.text), x.reply != null && x.reply.text.contains("צריך לעדכן"));
            }
            for (String t : new String[]{"תזכיר לי להגיע לסדר ב בעוד שעה", "תרשום פתק לשאול על סדר ב", "חפש בספרים סדר נשים", "הכל בסדר"}) {
                CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), t);
                assertTrue(t, x.reply == null || !x.reply.text.contains("צריך לעדכן"));
            }
            Phone.testApps = new String[][]{{"מחשבון", "com.android.calculator2"}};
            CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), "הגעתי לסדר ב");
            assertTrue(x.reply.text.contains("לא מותקנת"));
        } finally {
            Phone.testApps = all;
        }
    }

    /** חזרה למי שהתקשר אחרון (יומן 24.12.2026), ולא לאיש קשר שנשמע דומה. */
    @Test public void callsBackTheLastCaller() {
        for (String t : new String[]{"תחזור למספר האחרון שהתקשר אליי", "תתקשר למי שהתקשר אליי", "תחזור למי שהתקשר עכשיו", "תחייג לאחרון שהתקשר", "תחזיר צלצול לשיחה האחרונה שלא נענתה", "תתקשר בחזרה למי שצלצל אליי"})
            assertTrue(t, AssistantPhone.isCallBack(AssistantBase.normalize(t)));
        for (String t : new String[]{"תתקשר ליוסי שהתקשר", "מי התקשר", "תתקשר עוד פעם", "תחזור על זה", "שיחות שלא נענו", "תזכיר לי לחזור למי שהתקשר"})
            assertFalse(t, AssistantPhone.isCallBack(AssistantBase.normalize(t)));
    }
}
