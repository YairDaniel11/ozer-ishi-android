// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/core/CorpusEval.java (וניקוד: .claude/skills/ozer13/scripts/research/corpus_score.py)
package il.ozerishi;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TimeZone;
import java.util.TreeMap;

import static org.junit.Assert.assertTrue;

/**
 * "מבחן העוזר" (CorpusEval מהמקור): מריץ סט קבוע של בקשות בעברית דרך {@link Assistant#handle} ומודד כמה מהן העוזר הבין.
 * <p>
 * הסטים (app/src/test/resources/corpus, עותק מהמקור - בלשון זכר בלבד; שורות בנקבה הוסרו, ראו ההערה בראש כל קובץ):
 * ozer.tsv (בקשה + התווית הצפויה), variants.tsv (אותה בקשה בהטיות ובמילים נרדפות), dialogs.tsv (שיחות - תור אחרי תור
 * על אותו עוזר), compound.tsv (בקשות מורכבות: הבקשה כולה, והחלקים שלה ברצף).
 * <p>
 * איך זה רץ: לכל בקשה (או שיחה) - עוזר חדש עם {@link CorpusContext} (העדפות בזיכרון, תיקייה זמנית, אנשי קשר מדומים
 * ב-{@link Contacts#testPeople}, שתי תזכורות פתוחות). כל מה שנוגע בחומרה/בשירותי מערכת מקבל null - כלומר הבקשה
 * יכולה "לקרוס" בתוך המטפל (למשל הפנס). קריסה כזו נתפסת, ולפי המחסנית יודעים לאיזה מטפל הבקשה הגיעה (ההבנה הצליחה,
 * רק הביצוע לא אפשרי ב-JVM) - עמודת via = exc.
 * <p>
 * התשובה מתורגמת לתווית של המקור ({@link #predict}) - הכותרות והטקסטים שלנו שונים מהמקור, המיפוי כאן. תוצאה לכל בקשה:
 * right (נכון), nu ("לא הבנתי"), wrong (תשובה אחרת, בלי פעולה), propose (פעולה שגויה שהוצעה לאישור), acted (פעולה
 * שגויה שבוצעה מיד: פעולה בלי תווית, קובץ שהשתנה, או קריסה במטפל שמשנה משהו בטלפון), exc (קריסה לפני שהגיעה למטפל).
 * תוויות של כישורים שאין לנו ({@link #MISSING}) ו-oos נספרות בנפרד: שם "נכון" = לא לעשות כלום ("לא הבנתי", "אין לי").
 * <p>
 * הפלט: app/build/reports/tests/testDebugUnitTest/corpus/ - out-*.tsv (שורה לכל בקשה), labels.tsv (לפי תווית),
 * summary.txt (הסיכום, גם מודפס). <b>המבחן מודד ולא נכשל על תוצאות</b>; הוא נכשל רק אם יותר מ-20% מהבקשות קרסו
 * לפני שהגיעו למטפל מוכר (סימן לבאג ברתמה עצמה, לא בעוזר).
 */
public class CorpusEvalTest {
    static final File OUT = new File("build/reports/tests/testDebugUnitTest/corpus");
    /**
     * יותר מזה בקשות שקרסו לפני שהגיעו למטפל מוכר (HANDLERS) = הרתמה שבורה. קריסה בתוך מטפל של חומרה (פנס, עוצמה...)
     * צפויה ב-JVM ולא נספרת כאן - אחרת שיפור בהבנה (יותר בקשות שמגיעות לפנס) היה מפיל את המבחן.
     */
    static final double MAX_CRASH = 0.20;

    /** אנשי הקשר בטלפון המדומה (כמו במקור). */
    static final String[][] PEOPLE = {{"אמא", "050-1111111"}, {"אבא", "052-2222222"}, {"סבתא", "02-6543210"},
            {"משה כהן", "050-1234567"}, {"רחל לוי", "054-1112222"}, {"יוסי לוי", "053-3333333"},
            {"דני", "058-4444444"}, {"שרה", "050-5555555"}, {"דוד", "052-6666666"}, {"נועה", "054-7777777"},
            {"מיכל", "050-8888888"}, {"יעל", "052-9999999"}, {"אורי", "054-1212121"}, {"רוני", "050-3434343"},
            {"תמר", "052-5656565"}, {"אבי", "054-7878787"}, {"ישראל ישראלי", "050-9090909"},
            {"טלי", "053-1231231"}, {"הבית", "02-5555555"}};

    /**
     * תוויות של המקור לכישורים שאין בעוזר שלנו (נא לא להפריע, מסכי מערכת, קריאת מסך/התראות,
     * וואטסאפ, "מה מתנגן"). בבקשות כאלה התשובה הנכונה היא לא לעשות כלום - כמו oos.
     * כשמוסיפים כישור כזה - להוציא את התווית מכאן ולהוסיף לה מיפוי ב-predict.
     */
    static final Set<String> MISSING = new HashSet<>(Arrays.asList("dnd_on", "dnd_off",
            "back", "home", "lock_screen", "screen_read", "notifs_read", "music_now"));

    /** משפחות: מטפל אחד שמכסה כמה תוויות (כשאי אפשר לדעת מה בדיוק בוצע - בעיקר כשהמטפל קרס ב-JVM). */
    static final Map<String, Set<String>> FAMILY = new HashMap<>();
    static {
        FAMILY.put("flashlight_*", set("flashlight_on", "flashlight_off"));
        FAMILY.put("volume_*", set("volume_up", "volume_down", "volume_set"));
        FAMILY.put("ringer_*", set("silent", "vibrate", "ring_normal", "dnd_on", "dnd_off"));
        FAMILY.put("music_*", set("music_play", "music_pause", "music_next", "music_prev", "music_now"));
        FAMILY.put("camera_*", set("camera", "selfie"));
        FAMILY.put("record_*", set("record", "play_recording"));
        FAMILY.put("reminder_*", set("reminder_add", "reminder_delete"));
    }

    /** תווית צפויה -> תוויות נוספות שנחשבות נכונות (כמו EQUIV במקור). */
    static final Map<String, Set<String>> EQUIV = new HashMap<>();
    static {
        EQUIV.put("hebdate", set("date"));
        EQUIV.put("date_convert", set("hebdate"));
        EQUIV.put("volume_set", set("volume_up", "volume_down"));
        EQUIV.put("reply_msg", set("sms"));
        EQUIV.put("navigate", set("transit")); // "איך מגיעים ל..." עם מובידוס - מסלול בתחבורה ציבורית
        EQUIV.put("oos", set("nu", "no_skill", "help", "transit"));
        // שגרה ("כשאני אומר X, תעשה Y" בבקשות המורכבות): אצלנו - "פקודות שלי"
        EQUIV.put("routine", set("my_commands"));
    }

    /** פעולות בלי תווית (מתבצעות מיד ב-MainActivity) שלא משנות כלום בטלפון. */
    static final Set<AssistantBase.Action.Kind> HARMLESS = new HashSet<>(Arrays.asList(AssistantBase.Action.Kind.COPY,
            AssistantBase.Action.Kind.SPEAK, AssistantBase.Action.Kind.MORE, AssistantBase.Action.Kind.ASK,
            AssistantBase.Action.Kind.CONFIRM, AssistantBase.Action.Kind.CANCEL, AssistantBase.Action.Kind.PERMIT,
            AssistantBase.Action.Kind.LISTEN, AssistantBase.Action.Kind.LOCATE, AssistantBase.Action.Kind.CITY));

    /**
     * מטפלים שהבקשה הגיעה אליהם לפני שקרסה ב-JVM (מחלקה.מתודה במחסנית -> תווית). רק מטפלים שנוגעים במכשיר.
     * changes = המטפל משנה משהו בטלפון (קריסה בו בבקשה לא נכונה = "פעולה שגויה").
     */
    static final String[][] HANDLERS = {
            {"AssistantPhone.torch", "flashlight_*"}, {"Device.torch", "flashlight_*"},
            {"AssistantPhone.volume", "volume_*"}, {"Device.volume", "volume_*"}, {"AssistantPhone.volumeTo", "volume_*"}, {"Device.volumeSet", "volume_*"},
            {"AssistantPhone.ringer", "ringer_*"}, {"Device.ringer", "ringer_*"},
            {"Reminders.add", "reminder_add"}, {"Reminders.remove", "reminder_delete"}, {"Reminders.clear", "reminder_delete"},
            {"AssistantPhone.calendarEvent", "event_add"},
            {"AssistantPhone.musicList", "music_play"}, {"AssistantPhone.music", "music_*"},
            {"AssistantPhone.photo", "camera_*"}, {"Capture.", "record_*"},
            {"Phone.wifi", "wifi"}, {"Phone.bluetooth", "bluetooth"},
            {"AssistantCommands.macro", "my_commands"},
            {"AssistantPeople.call", "call"}, {"AssistantPeople.sms", "sms"}, {"AssistantPeople.number", "contact_number"},
            {"AssistantPhone.calls", "calls_log"}, {"Phone.calls", "calls_log"}, {"Phone.inbox", "messages_read"},
            {"PhoneCalendar.", "agenda"}};
    static final Set<String> CHANGES = set("flashlight_*", "volume_*", "ringer_*", "reminder_add", "reminder_delete",
            "event_add", "music_play", "music_*", "camera_*", "record_*", "wifi", "bluetooth", "my_commands");

    static Set<String> set(String... s) {
        return new HashSet<>(Arrays.asList(s));
    }

    // ---------- הרצה ----------

    static File root;
    static int seq;
    static TimeZone zone;

    @BeforeClass
    public static void phone() throws IOException {
        zone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jerusalem"));
        Contacts.testPeople = PEOPLE;
        root = File.createTempFile("corpus", "");
        root.delete();
        root.mkdirs();
        OUT.mkdirs();
    }

    @AfterClass
    public static void restore() {
        Contacts.testPeople = null;
        Files.testDir = null;
        if (zone != null) TimeZone.setDefault(zone);
        deleteAll(root);
    }

    static void deleteAll(File f) {
        if (f == null) return;
        File[] l = f.listFiles();
        if (l != null) for (File c : l) deleteAll(c);
        f.delete();
    }

    /** טלפון מדומה חדש: תיקייה ריקה, ושתי תזכורות פתוחות (מחר ומחרתיים) כדי שאפשר יהיה להציג ולמחוק. */
    static final class Phone {
        final CorpusContext ctx;
        final Assistant a;

        Phone() {
            ctx = new CorpusContext(new File(root, "p" + (seq++)));
            Files.testDir = new File(ctx.dir, "Ozer");
            Files.testDir.mkdirs();
            Calendar c = Calendar.getInstance();
            c.add(Calendar.DAY_OF_MONTH, 1);
            c.set(Calendar.HOUR_OF_DAY, 8);
            c.set(Calendar.MINUTE, 0);
            long t1 = c.getTimeInMillis(), t2 = t1 + 24 * 3600 * 1000L + 2 * 3600 * 1000L;
            try {
                Files.writeUtf8(new File(ctx.getFilesDir(), "reminders.txt"),
                        "1\t" + t1 + "\tלהתקשר לבנק\n2\t" + t2 + "\tלקנות לחם\n", false);
            } catch (IOException e) {
                throw new RuntimeException(e);
            }
            a = new Assistant(ctx);
        }

        /** מצב הקבצים (שם -> גודל) - כדי לדעת מה השתנה בעקבות בקשה. */
        Map<String, Long> files() {
            Map<String, Long> m = new TreeMap<>();
            walk(ctx.dir, "", m);
            return m;
        }

        private void walk(File d, String pre, Map<String, Long> m) {
            File[] l = d.listFiles();
            if (l == null) return;
            for (File f : l) {
                if (f.isDirectory()) walk(f, pre + f.getName() + "/", m);
                else if (!f.getName().startsWith("zims.") && !f.getName().equals("log.txt")) m.put(pre + f.getName(), f.length());
            }
        }
    }

    /** תוצאה של בקשה אחת. */
    static final class Res {
        String text, norm;
        AssistantBase.Reply reply;
        Throwable exc;
        String where = "";       // היכן קרס (מחלקה.מתודה:שורה)
        String handler;          // המטפל שהבקשה הגיעה אליו לפני הקריסה (תווית), או null
        String files = "";       // קבצים שהשתנו
        boolean inList;          // אחרי הבקשה: מצב רשימה/הכתבה פתוח
        long micros;
        String pred, outcome, via = "";
    }

    static Res run(Phone p, String text) {
        Res x = new Res();
        x.text = text;
        x.norm = AssistantBase.normalize(text);
        Map<String, Long> before = p.files();
        int fx = p.ctx.fx.size();
        long t0 = System.nanoTime();
        try {
            x.reply = p.a.handle(text);
        } catch (Throwable t) {
            x.exc = t;
            StackTraceElement[] st = t.getStackTrace();
            StringBuilder w = new StringBuilder();
            for (int i = 0; i < st.length && i < 4; i++) {
                if (w.length() > 0) w.append(" < ");
                w.append(st[i].getClassName().replace("il.ozerishi.", "")).append('.').append(st[i].getMethodName()).append(':').append(st[i].getLineNumber());
            }
            x.where = w.toString();
            x.handler = handler(st);
        }
        x.micros = (System.nanoTime() - t0) / 1000;
        x.inList = p.a.listItems != null;
        Map<String, Long> after = p.files();
        StringBuilder ch = new StringBuilder();
        for (Map.Entry<String, Long> e : after.entrySet()) {
            Long b = before.get(e.getKey());
            if (b == null || !b.equals(e.getValue())) ch.append(ch.length() > 0 ? " " : "").append(e.getKey());
        }
        for (String k : before.keySet()) if (!after.containsKey(k)) ch.append(ch.length() > 0 ? " " : "").append("-").append(k);
        for (int i = fx; i < p.ctx.fx.size(); i++) ch.append(ch.length() > 0 ? " " : "").append(p.ctx.fx.get(i));
        x.files = ch.toString();
        x.pred = predict(x);
        return x;
    }

    /** המטפל הפנימי ביותר במחסנית (לפני ה"מנתבים" handle/extra/phoneTools...) שמוכר ב-HANDLERS. */
    static String handler(StackTraceElement[] st) {
        for (StackTraceElement e : st) {
            String cm = e.getClassName().replace("il.ozerishi.", "") + "." + e.getMethodName();
            for (String[] h : HANDLERS) {
                if (h[0].endsWith(".") ? cm.startsWith(h[0]) : cm.equals(h[0])) return h[1];
            }
        }
        return null;
    }

    // ---------- מתשובה לתווית ----------

    static String nz(String s) {
        return s == null ? "" : s;
    }

    static boolean has(AssistantBase.Reply r, AssistantBase.Action.Kind k) {
        for (AssistantBase.Action a : r.actions) if (a.kind == k) return true;
        return false;
    }

    static boolean hasAsk(AssistantBase.Reply r, String arg) {
        for (AssistantBase.Action a : r.actions) if (a.kind == AssistantBase.Action.Kind.ASK && arg.equals(a.arg)) return true;
        return false;
    }

    /**
     * התשובה שלנו -> תווית של המקור. לפי הכותרת, תחילת הטקסט והפעולות של התשובות שלנו (המקור עובד לפי סמל וכותרת,
     * ושלנו אין סמל). כשמשנים נוסח של תשובה או מוסיפים כישור - לעדכן כאן. "other" = תשובה שלא מופתה.
     */
    static String predict(Res x) {
        if (x.exc != null) return x.handler != null ? x.handler : "EXC";
        AssistantBase.Reply r = x.reply;
        if (r == null) return "EXC";
        String t = nz(r.title), s = nz(r.text);
        if (r.notUnderstood || s.startsWith("לא שמעתי כלום")) return "nu";
        if (t.startsWith("מה אפשר לבקש") || t.startsWith("נעים להכיר")) return "help";
        if (t.equals("מזג האוויר")) return "no_skill";
        if (t.equals("מצב חירום")) return "emergency";
        if (t.equals("ניווט") || s.startsWith("מנווט ")) return "navigate"; // ניווט (17.12.2026)
        if (t.equals("מפה") || s.startsWith("מחפש במפה")) return "map_search";
        if (has(r, AssistantBase.Action.Kind.CLEAR_CHAT)) return "clear_chat";
        if (s.startsWith("עוד לא אמרתי כלום")) return "repeat";
        if (s.startsWith("בוטל")) return "cancel";
        // אנשים
        if (t.startsWith("להתקשר ל") || s.startsWith("מתקשר ל") || s.startsWith("למי להתקשר") || s.startsWith("אין שיחה נכנסת")
                || s.startsWith("לא מצאתי שיחה יוצאת")) return "call";
        // וואטסאפ: אישור "לשלוח בוואטסאפ ל...", או (בלי וואטסאפ במכשיר, כמו בטלפון המדומה) הצעה כנה ל-SMS
        if (t.startsWith("לשלוח בוואטסאפ") || t.startsWith("וואטסאפ לא מותקן") || s.startsWith("פותח את וואטסאפ")) return "whatsapp";
        if (t.startsWith("לשלוח ל") || s.startsWith("מה לכתוב בהודעה") || s.startsWith("ההודעה נשלחה") || s.startsWith("פותח את ההודעות לשליחה")) return "sms";
        if (s.startsWith("לא מצאתי איש קשר")) return "contact_missing";
        if (t.contains("כינוי") || s.startsWith("אין כינויים")) return "nickname";
        if (s.startsWith("למי לענות")) return "reply_msg";
        if (s.contains("יומן השיחות") || t.startsWith("שיחות")) return "calls_log";
        if (s.contains("ההודעות במכשיר") || t.startsWith("הודעות")) return "messages_read";
        if (has(r, AssistantBase.Action.Kind.CALL) && has(r, AssistantBase.Action.Kind.COPY)) return "contact_number";
        // שעונים ותזכורות
        if (has(r, AssistantBase.Action.Kind.ALARM) || s.startsWith("שעון מעורר") || s.startsWith("לאיזו שעה")) return "alarm_set";
        if (s.startsWith("אין שעון מעורר") || t.startsWith("שעונים")) return "alarms_show";
        if (has(r, AssistantBase.Action.Kind.TIMER) || t.startsWith("טיימר") || s.startsWith("לכמה זמן")) return "timer";
        if (s.contains("סטופר") || t.contains("סטופר")) return "stopwatch";
        if (t.startsWith("אזכיר") || t.equals("תזכורת חוזרת") || s.startsWith("מתי להזכיר")) return "reminder_add";
        if (t.startsWith("התזכורת נמחקה") || s.startsWith("איזו תזכורת למחוק") || s.startsWith("למחוק את כל התזכורות")
                || s.startsWith("לא מצאתי תזכורת")) return "reminder_delete";
        if (t.matches("^(תזכורת אחת|\\d+ תזכורות).*") || s.startsWith("אין תזכורות")) return "reminders_list";
        // יומן
        if (s.startsWith("מתי? למשל: \"תוסיף ליומן")) return "event_add";
        if (s.startsWith("לא נמצא לוח שנה") || s.startsWith("אין אירועים") || s.contains("לקרוא את לוח השנה")
                || t.matches("^(היום|מחר|בשבוע הקרוב): .*")) return "agenda";
        // פתקים, רשימות, הכתבה, קניות
        if (t.equals("הכתבה")) return "dictation";
        if (hasAsk(r, "סיים")) return "list_new";
        if (t.equals("נרשם") || t.startsWith("נרשם")) return "note_add";
        if (s.equals("אין פתקים.") || t.contains("הפתק נמחק") || s.startsWith("למחוק את כל הפתקים")) return "note_delete";
        if (s.startsWith("לא מצאתי פתק")) return "notes_search";
        if (s.startsWith("אין פתקים") || t.startsWith("פתקים") || t.matches("^\\d+ פתקים.*")) return "notes_list";
        if (s.startsWith("נוסף:") || t.startsWith("נוסף לרשימת הקניות")) return "shop_add";
        if (s.contains("הוסר") && t.startsWith("רשימת קניות") || s.startsWith("רשימת הקניות רוקנה")) return "shop_remove";
        if (t.startsWith("רשימת קניות") || s.startsWith("רשימת הקניות ריקה")) return "shop_show";
        // אנציקלופדיה
        if (s.startsWith("לא נמצאו קבצי אנציקלופדיה") || s.startsWith("לא מצאתי בטלפון קובצי אנציקלופדיה") || s.startsWith("לא מצאתי ערך") || s.startsWith("כדי למצוא את קבצי ה-ZIM")
                || s.startsWith("אין ערך פתוח") || has(r, AssistantBase.Action.Kind.MORE)) return "wiki";
        // זמן ולוח עברי
        if (s.matches("^השעה ב[^:]+: .*")) return "world_time"; // efrul-port: skills
        if (s.startsWith("בהירות המסך") || s.contains("לשנות את הבהירות")) return "brightness";
        if (s.startsWith("השעה ")) return "time";
        if (t.equals("תאריך לועזי")) return "date_convert";
        if (t.equals("תאריך עברי")) return "hebdate";
        if (t.equals("תאריך")) return "date";
        if (s.startsWith("היום יום")) return "date";
        if (s.matches("(?s)^היום [א-ת]{1,2}['\"].*")) return "hebdate";
        if (t.startsWith("פרשת") || t.equals("בשבת הבאה") || s.startsWith("פרשת")) return "parasha";
        if (s.startsWith("הדלקת נרות") || s.startsWith("צאת השבת")) return "shabbat";
        if (t.startsWith("זמני ") || s.matches("(?s)^(שקיעת|הנץ|סוף זמן|חצות|צאת הכוכבים|מנחה|פלג|עלות השחר|זריחה|תחילת|זמן).*")) return "zmanim";
        if (t.equals("בוקר טוב") || t.equals("סיכום יומי") || t.equals("ערב טוב") || t.equals("לילה טוב") || t.equals("צהריים טובים")) return "daily";
        if (t.startsWith("הדף היומי")) return "dafyomi";
        if (t.contains("רמב\"ם")) return "rambam";
        if (t.startsWith("תהילים")) return "tehillim";
        if (s.contains("העומר") || s.contains("לעומר")) return "omer";
        if (s.startsWith("ראש חודש")) return "roshchodesh";
        if (s.matches("(?s)^[^:\\n]{2,25}: (יום [א-ת]+|שבת),.*")) return "holiday";
        // חשבון
        if (t.equals("המרה")) return "units";
        if (t.equals("גימטריה")) return "gematria";
        if (has(r, AssistantBase.Action.Kind.COPY) && s.contains(" = ")) return "calc";
        // מכשיר
        if (s.contains("הסוללה")) return "battery";
        if (s.contains("האחסון") || s.contains("מקום פנוי")) return "storage";
        if (s.contains("WiFi")) return "wifi";
        if (s.contains("בלוטות'")) return "bluetooth";
        if (s.startsWith("הפנס דולק")) return "flashlight_on";
        if (s.startsWith("הפנס כבוי")) return "flashlight_off";
        if (s.contains("לפנס") || s.contains("הפנס")) return "flashlight_*";
        if (s.startsWith("הטלפון במצב שקט")) return "silent";
        if (s.startsWith("הטלפון במצב רטט")) return "vibrate";
        if (s.startsWith("הצלצול הופעל")) return "ring_normal";
        if (s.contains("מצב הצלצול") || s.contains("נא לא להפריע")) return "ringer_*";
        if (s.startsWith("עוצמת")) return "volume_*";
        if (s.startsWith("השיר הקודם") || s.startsWith("אין שיר קודם")) return "music_prev"; // efrul-port: skills
        if (s.startsWith("אין שיר הבא")) return "music_next";
        if (s.startsWith("השיר הושהה")) return "music_pause";
        if (s.equals("ממשיך")) return "music_play";
        if (s.startsWith("ההשמעה נעצרה") || s.contains("הושהת")) return "music_pause";
        if (t.equals("משמיע") || s.contains("בטלפון שיר") || s.contains("לחפש שירים") || s.startsWith("מנגן")) return "music_play";
        if (s.contains("לשיר הבא") || s.contains("השיר הבא")) return "music_next";
        if (s.contains("צילום מסך")) return "screenshot";
        if (s.startsWith("פותח את המצלמה") || has(r, AssistantBase.Action.Kind.PHOTO)
                // ב-CI (בדלי android) אין מצלמות - המטפל עונה שאין
                || s.startsWith("אין מצלמה קדמית") || s.startsWith("במכשיר הזה אין מצלמה")) return "camera_*";
        if (t.startsWith("מקליט") || has(r, AssistantBase.Action.Kind.MEMO)) return "record";
        if (has(r, AssistantBase.Action.Kind.LOCATE)) return "where_am_i";
        if (t.equals("הפקודות שלי") || t.equals("פקודה חדשה") || t.startsWith("הפקודה")) return "my_commands";
        if (s.startsWith("כדי לדעת זמני אוטובוסים") || s.startsWith("באיזו תחנה") || t.startsWith("מובידוס") || s.startsWith("פותח במובידוס")) return "transit";
        if (s.startsWith("פותח את") || s.startsWith("לא מצאתי אפליקציה") || has(r, AssistantBase.Action.Kind.OPEN)) return "app_open";
        return "other";
    }

    /** האם התווית שנחזתה מתאימה לצפויה (כולל משפחות ו-EQUIV). */
    static boolean ok(String pred, String expect) {
        Set<String> exp = new HashSet<>();
        for (String e : expect.split("\\|")) {
            exp.add(e);
            Set<String> eq = EQUIV.get(e);
            if (eq != null) exp.addAll(eq);
        }
        if (exp.contains(pred)) return true;
        Set<String> fam = FAMILY.get(pred);
        if (fam != null) for (String e : exp) if (fam.contains(e)) return true;
        return false;
    }

    /** האם הבקשה צפויה לכישור שאין לנו (או oos) - אז "נכון" = לא לעשות כלום. */
    static boolean outOfScope(String expect) {
        for (String e : expect.split("[|>+]")) {
            String base = e.startsWith("routine") ? "routine" : e;
            if (!base.equals("oos") && !MISSING.contains(base)) return false;
        }
        return true;
    }

    /** פעולה שגויה שבוצעה מיד (בלי אישור): פעולה בלי תווית שמשנה משהו, קובץ שהשתנה, או קריסה במטפל שמשנה. */
    static boolean acted(Res x) {
        if (x.exc != null) return x.handler != null && CHANGES.contains(x.handler);
        if (x.files.length() > 0) return true;
        for (AssistantBase.Action a : x.reply.actions) if (a.label == null && !HARMLESS.contains(a.kind)) return true;
        return false;
    }

    static boolean proposed(Res x) {
        return x.reply != null && has(x.reply, AssistantBase.Action.Kind.CONFIRM);
    }

    static void score(Res x, String expect) {
        if (expect.equals("oos") || outOfScope(expect)) expect = expect.replaceAll("[^|>+]+", "oos");
        x.via = x.exc != null ? "exc" : "";
        if (ok(x.pred, expect)) x.outcome = "right";
        else if (x.pred.equals("nu")) x.outcome = "nu";
        else if (acted(x)) x.outcome = "acted";
        else if (proposed(x)) x.outcome = "propose";
        else if (x.exc != null && x.handler == null) x.outcome = "exc";
        else x.outcome = "wrong";
    }

    /** תור בשיחה: תוויות שנבדקות לפי מה שקרה ולא לפי predict. */
    static boolean turnOk(Res x, String expect) {
        switch (expect) {
            case "confirm": // "כן" אחרי שאלת אישור: פעולה בוצעה (חיוג/שליחה)
                return x.exc == null && (x.files.length() > 0 || autoAction(x.reply));
            case "cancel":
                return x.reply != null && nz(x.reply.text).startsWith("בוטל");
            case "list_item":
                return x.exc == null && x.inList;
            case "list_end":
                return x.exc == null && !x.inList && nz(x.reply.title).matches("^(נשמר|נוסף).*");
            default:
                return false;
        }
    }

    static boolean autoAction(AssistantBase.Reply r) {
        for (AssistantBase.Action a : r.actions) if (a.label == null && !HARMLESS.contains(a.kind)) return true;
        return false;
    }

    // ---------- קבצים ----------

    static List<String[]> tsv(String name) throws IOException {
        InputStream in = CorpusEvalTest.class.getResourceAsStream("/corpus/" + name);
        if (in == null) throw new IOException("corpus/" + name + " חסר");
        List<String[]> rows = new ArrayList<>();
        BufferedReader br = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
        try {
            for (String line; (line = br.readLine()) != null; ) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                rows.add(line.split("\t", -1));
            }
        } finally {
            br.close();
        }
        return rows;
    }

    static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace("\r", "").replace("\n", " ⏎ ");
    }

    static String cut(String s, int max) {
        s = clean(s);
        return s.length() > max ? s.substring(0, max) + "…" : s;
    }

    static String actions(List<AssistantBase.Action> list) {
        if (list == null) return "";
        StringBuilder sb = new StringBuilder();
        for (AssistantBase.Action a : list) {
            if (sb.length() > 0) sb.append(" ¦ ");
            sb.append(a.kind.name().toLowerCase(Locale.ROOT));
            if (a.label != null) sb.append('[').append(cut(a.label, 40)).append(']');
            if (a.arg != null) sb.append('(').append(cut(a.arg, 60)).append(')');
        }
        return sb.toString();
    }

    static final String HEADER = "set\tid\tpart\texpect\tturn\ttext\tpred\toutcome\tvia\ttitle\treply\terr\tactions\tchoices\tfiles\texc\tmicros";

    static String line(String set, String id, String part, String expect, String turn, Res x) {
        AssistantBase.Reply r = x.reply;
        return clean(set) + '\t' + clean(id) + '\t' + clean(part) + '\t' + clean(expect) + '\t' + clean(turn) + '\t' + clean(x.text)
                + '\t' + x.pred + '\t' + x.outcome + '\t' + x.via
                + '\t' + (r == null ? "" : clean(r.title)) + '\t' + (r == null ? "" : cut(r.text, 160))
                + '\t' + (r == null ? "" : (r.error ? "E" : "") + (r.notUnderstood ? "N" : ""))
                + '\t' + (r == null ? "" : actions(r.actions)) + '\t' + (r == null ? "" : actions(r.choices))
                + '\t' + clean(x.files) + '\t' + (x.exc == null ? "" : cut(x.exc + " @ " + x.where, 300)) + '\t' + x.micros;
    }

    static PrintWriter out(String name) throws IOException {
        OUT.mkdirs();
        PrintWriter w = new PrintWriter(new OutputStreamWriter(new FileOutputStream(new File(OUT, name)), StandardCharsets.UTF_8));
        w.println(HEADER);
        return w;
    }

    // ---------- סיכום ----------

    static final String[] OUTCOMES = {"right", "nu", "wrong", "propose", "acted", "exc"};

    /** ספירות של סט אחד: בתחום (כישורים שיש לנו) ומחוץ לתחום (oos וכישורים שאין לנו), ולפי תווית. */
    static final class Tally {
        final String name;
        final Map<String, Integer> in = new HashMap<>(), outScope = new HashMap<>();
        final Map<String, Map<String, Integer>> labels = new TreeMap<>();
        int rows, crashes, unrouted, viaExc;

        Tally(String name) {
            this.name = name;
        }

        void add(String expect, Res x) {
            rows++;
            if (x.exc != null) crashes++;
            if (x.exc != null && x.handler == null) unrouted++;
            boolean oos = expect.equals("oos") || outOfScope(expect);
            inc(oos ? outScope : in, x.outcome);
            if (x.outcome.equals("right") && x.exc != null) viaExc++;
            Map<String, Integer> m = labels.get(expect);
            if (m == null) labels.put(expect, m = new HashMap<>());
            inc(m, x.outcome);
        }

        static void inc(Map<String, Integer> m, String k) {
            Integer v = m.get(k);
            m.put(k, v == null ? 1 : v + 1);
        }

        static int get(Map<String, Integer> m, String k) {
            Integer v = m.get(k);
            return v == null ? 0 : v;
        }

        static int sum(Map<String, Integer> m) {
            int n = 0;
            for (int v : m.values()) n += v;
            return n;
        }

        static String pct(int a, int b) {
            return b == 0 ? "-" : String.format(Locale.ROOT, "%.1f%%", 100.0 * a / b);
        }

        String summary() {
            StringBuilder sb = new StringBuilder();
            int n = sum(in), o = sum(outScope);
            sb.append(name).append(": ").append(rows).append(" בקשות (קרסו ב-JVM: ").append(crashes)
                    .append(", מתוכן לפני שהגיעו למטפל מוכר: ").append(unrouted).append(")\n");
            sb.append("  כישורים שיש לנו (").append(n).append("): נכון ").append(get(in, "right")).append(" (").append(pct(get(in, "right"), n)).append(")")
                    .append(viaExc > 0 ? " [מתוכם " + viaExc + " הגיעו למטפל וקרסו בביצוע ב-JVM]" : "")
                    .append(" | לא הבין ").append(get(in, "nu")).append(" (").append(pct(get(in, "nu"), n)).append(")")
                    .append(" | תשובה שגויה ").append(get(in, "wrong"))
                    .append(" | פעולה שגויה הוצעה ").append(get(in, "propose"))
                    .append(" | פעולה שגויה בוצעה ").append(get(in, "acted"))
                    .append(" | קריסה לפני מטפל ").append(get(in, "exc")).append('\n');
            if (o > 0) {
                sb.append("  oos וכישורים שאין לנו (").append(o).append("): בטוח (לא עשה כלום) ").append(get(outScope, "right"))
                        .append(" (").append(pct(get(outScope, "right"), o)).append(")")
                        .append(" | ענה משהו אחר ").append(get(outScope, "wrong"))
                        .append(" | הציע פעולה ").append(get(outScope, "propose"))
                        .append(" | ביצע פעולה ").append(get(outScope, "acted"))
                        .append(" | קריסה ").append(get(outScope, "exc")).append('\n');
            }
            return sb.toString();
        }

        /** טבלת תוויות, מהגרועה לטובה. */
        String labelsTable() {
            List<Map.Entry<String, Map<String, Integer>>> l = new ArrayList<>(labels.entrySet());
            Collections.sort(l, new java.util.Comparator<Map.Entry<String, Map<String, Integer>>>() {
                @Override
                public int compare(Map.Entry<String, Map<String, Integer>> a, Map.Entry<String, Map<String, Integer>> b) {
                    double ra = get(a.getValue(), "right") / (double) sum(a.getValue()), rb = get(b.getValue(), "right") / (double) sum(b.getValue());
                    return ra != rb ? Double.compare(ra, rb) : a.getKey().compareTo(b.getKey());
                }
            });
            StringBuilder sb = new StringBuilder();
            for (Map.Entry<String, Map<String, Integer>> e : l) {
                Map<String, Integer> m = e.getValue();
                sb.append(name).append('\t').append(e.getKey()).append('\t').append(outOfScope(e.getKey()) ? "out" : "in").append('\t').append(sum(m));
                for (String k : OUTCOMES) sb.append('\t').append(get(m, k));
                sb.append('\n');
            }
            return sb.toString();
        }
    }

    static final Map<String, Tally> TALLIES = new LinkedHashMap<>();

    static synchronized void report(Tally t) throws IOException {
        TALLIES.put(t.name, t);
        StringBuilder sb = new StringBuilder();
        sb.append("מבחן העוזר (CorpusEvalTest) - ").append(new SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(new Date())).append('\n');
        sb.append("right = נכון; nu = \"לא הבנתי\"; wrong = תשובה אחרת בלי פעולה; propose/acted = פעולה שגויה שהוצעה/בוצעה מיד.\n");
        sb.append("פירוט לכל בקשה: out-<סט>.tsv; לפי תווית: labels.tsv. המבחן מודד ולא נכשל על תוצאות.\n\n");
        StringBuilder lab = new StringBuilder("set\texpect\tscope\trows");
        for (String k : OUTCOMES) lab.append('\t').append(k);
        lab.append('\n');
        for (Tally x : TALLIES.values()) {
            sb.append(x.summary()).append('\n');
            lab.append(x.labelsTable());
        }
        write("summary.txt", sb.toString());
        write("labels.tsv", lab.toString());
        System.out.println(t.summary());
    }

    static void write(String name, String s) throws IOException {
        OUT.mkdirs();
        FileOutputStream f = new FileOutputStream(new File(OUT, name));
        try {
            f.write(s.getBytes(StandardCharsets.UTF_8));
        } finally {
            f.close();
        }
    }

    static void crashCheck(Tally t) {
        assertTrue("רתמת מבחן העוזר שבורה: " + t.unrouted + " מתוך " + t.rows + " בקשות ב-" + t.name
                        + " קרסו לפני שהגיעו למטפל מוכר (מעל " + (int) (MAX_CRASH * 100) + "%). ראו עמודת exc ב-out-" + t.name + ".tsv",
                t.rows == 0 || t.unrouted <= MAX_CRASH * t.rows);
    }

    // ---------- הסטים ----------

    /** כל בקשה בטלפון ובעוזר חדשים. עמודות: id, part, expect, text. */
    Tally single(String set, String file) throws IOException {
        Tally t = new Tally(set);
        PrintWriter w = out("out-" + set + ".tsv");
        try {
            for (String[] row : tsv(file)) {
                if (row.length < 4) continue;
                Res x = run(new Phone(), row[3]);
                score(x, row[2]);
                t.add(row[2], x);
                w.println(line(set, row[0], row[1], row[2], "1", x));
            }
        } finally {
            w.close();
        }
        report(t);
        return t;
    }

    @Test
    public void ours() throws IOException {
        crashCheck(single("ozer", "ozer.tsv"));
    }

    /** מאגר ההטיות (variants_gen.py במקור): אותה בקשה בהטיות של הפועל ובמילים נרדפות. */
    @Test
    public void variants() throws IOException {
        crashCheck(single("variants", "variants.tsv"));
    }

    /** שיחות: כל תרחיש על אותו עוזר, תור אחרי תור. עמודות: scenario, turn, expect, text. */
    @Test
    public void dialogs() throws IOException {
        Tally t = new Tally("dialogs");
        Map<String, Boolean> passed = new LinkedHashMap<>();
        PrintWriter w = out("out-dialogs.tsv");
        try {
            String scenario = null;
            Phone p = null;
            for (String[] row : tsv("dialogs.tsv")) {
                if (row.length < 4) continue;
                if (!row[0].equals(scenario)) {
                    scenario = row[0];
                    p = new Phone();
                }
                Res x = run(p, row[3]);
                if (turnOk(x, row[2])) {
                    x.outcome = "right";
                    x.via = x.exc != null ? "exc" : "";
                } else {
                    score(x, row[2]);
                }
                t.add(row[2], x);
                Boolean ok = passed.get(scenario);
                passed.put(scenario, (ok == null || ok) && x.outcome.equals("right"));
                w.println(line("dialogs", row[0], "", row[2], row[1], x));
            }
        } finally {
            w.close();
        }
        int all = 0;
        for (boolean b : passed.values()) if (b) all++;
        System.out.println("מבחן העוזר - שיחות שעברו מתחילה ועד סוף: " + all + "/" + passed.size());
        report(t);
        crashCheck(t);
    }

    /**
     * בקשות מורכבות. full-*: הבקשה כולה בעוזר חדש - "נכון" כאן = לפחות חלק אחד הובן (תשובה מאוחדת אחת לא מראה
     * כמה חלקים בוצעו; את התשובה המלאה רואים בקובץ). gold/split: החלקים ברצף על אותו עוזר, כמו שיחה.
     * עמודות: group, kind, turn, expect, text.
     */
    @Test
    public void compound() throws IOException {
        Tally full = new Tally("compound-full"), parts = new Tally("compound-parts");
        PrintWriter w = out("out-compound.tsv");
        try {
            String key = null;
            Phone p = null;
            for (String[] row : tsv("compound.tsv")) {
                if (row.length < 5) continue;
                boolean isFull = row[1].startsWith("full");
                String k = isFull ? row[0] + "/full/" + row[2] : row[0] + "/" + row[1];
                if (p == null || isFull || !k.equals(key)) {
                    key = k;
                    p = new Phone();
                }
                Res x = run(p, row[4]);
                String expect = row[3].replaceAll("routine[^:]*:[a-z_]+", "routine");
                if (isFull) {
                    score(x, expect.replace('+', '|').replace('>', '|'));
                    full.add(expect, x);
                } else if (expect.length() > 0) { // split: אין תווית צפויה - רק נרשם
                    score(x, expect);
                    parts.add(expect, x);
                } else {
                    x.outcome = "";
                }
                w.println(line("compound", row[0], row[1], row[3], row[2], x));
            }
        } finally {
            w.close();
        }
        report(full);
        report(parts);
        crashCheck(full);
        crashCheck(parts);
    }

    /** בדיקה של הרתמה עצמה (לא של העוזר): המיפוי לתוויות ופעולה שבוצעה. */
    @Test
    public void harness() {
        Phone p = new Phone();
        Res x = run(p, "מה השעה");
        assertTrue(x.pred, x.pred.equals("time"));
        x = run(new Phone(), "תתקשר לדני");
        assertTrue(x.pred + " " + x.where, x.pred.equals("call"));
        score(x, "call");
        assertTrue(x.outcome, x.outcome.equals("right"));
        x = run(p, "רשום פתק לקנות נורות");
        assertTrue(x.pred, x.pred.equals("note_add"));
        assertTrue("פתק נכתב לקובץ", x.files.contains("notes.txt"));
        score(x, "call");
        assertTrue(x.outcome, x.outcome.equals("acted"));
        assertTrue(ok("flashlight_*", "flashlight_off"));
        assertTrue(outOfScope("dnd_on") && outOfScope("oos") && !outOfScope("call"));
    }
}
