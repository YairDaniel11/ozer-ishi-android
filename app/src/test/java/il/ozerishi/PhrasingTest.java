// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/core/PhrasingTest.java (מותאם)
package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * ניסוחים נפוצים ({@link Phrasing}): ההמרה עצמה, וכל יעד בטבלה עובר ב-Assistant.handle ומגיע לכלל הנכון
 * (לא "לא הבנתי" ולא ניחוש מהאנציקלופדיה). הטלפון המדומה של CorpusEvalTest.
 */
public class PhrasingTest {
    @BeforeClass
    public static void phone() throws Exception {
        CorpusEvalTest.phone();
    }

    @AfterClass
    public static void restore() {
        CorpusEvalTest.restore();
    }

    private static final Phrasing.Knows CONTACTS = new Phrasing.Knows() {
        @Override
        public boolean knows(String name) {
            return name.equals("דני") || name.equals("אמא");
        }
    };

    private static String rw(String s) {
        return Phrasing.rewrite(AssistantBase.normalize(s), CONTACTS);
    }

    /**
     * יעד מייצג לכל יעד בטבלה -> מה הכלל שלנו עונה (תווית של CorpusEvalTest.predict; "title:"/"text:" = בדיקה לפי
     * התשובה; "@Capture" = מטפל ההקלטה/הנגן הפנימי, שתלוי בנגן ולא נבדק עד הסוף ב-JVM).
     */
    private static final String[][] SAMPLES = {
            {"מה השעה", "time"}, {"חירום", "emergency"},
            {"תתקשר לדני", "call"}, {"תתקשר אליו", "call"}, {"מי התקשר", "calls_log"},
            {"מה המספר של דני", "contact_number"},
            {"שלח הודעה לדני", "sms"}, {"שלח הודעה לדני שאני בדרך", "sms"}, {"תענה לו שאני בדרך", "reply_msg"},
            {"יש לי הודעות חדשות", "messages_read"}, {"תקריא לי את ההודעות", "messages_read"},
            {"שיחות שלא נענו", "calls_log"}, {"השיחות האחרונות", "calls_log"},
            {"שעון מעורר לשש וחצי", "alarm_set"}, {"תעיר אותי בשש", "alarm_set"},
            {"הצג את השעונים המעוררים", "alarms_show"},
            {"מה השעונים המעוררים", "alarms_show"}, {"תקריא את ההודעות", "messages_read"}, {"מתי השקיעה", "zmanim"},
            {"מתי יוצאת שבת", "shabbat"}, {"איפה אני", "where_am_i"},
            {"מה התאריך העברי של 5 בינואר", "hebdate"},
            {"מתי מנחה", "text:מניין"}, // אצלנו "מתי מנחה" = המניין הקרוב (דרך "מניינים קרובים")
            {"הכתבה", "dictation"}, {"השמע את ההקלטה האחרונה", "@Capture"}, {"הפעל סטופר", "stopwatch"},
            {"תזכיר לי בשעה שמונה לקנות חלב", "reminder_add"}, {"תזכיר לי לקנות חלב", "reminder_add"},
            {"תזכיר לי מחר לקנות חלב", "reminder_add"}, {"אוטובוס", "transit"}, {"מה התזכורות שלי", "reminders_list"},
            {"רשום פתק לקנות נורות", "note_add"}, {"חפש בפתקים חלב", "notes_search"},
            {"רשימה חדשה", "list_new"}, {"רשימה חדשה של ספרים", "list_new"},
            {"תוסיף חלב לרשימת הקניות", "shop_add"}, {"הצג את רשימת הקניות", "shop_show"},
            {"הגבר את הקול", "volume_up"}, {"הנמך את הקול", "volume_down"}, {"הגבר את הצלצול", "volume_up"},
            {"הנמך את המוזיקה", "volume_down"},
            {"נגן מוזיקה", "music_play"}, {"עצור את המוזיקה", "music_pause"}, {"השיר הבא", "@Capture"},
            {"מצב שקט", "silent"}, {"מצב רטט", "vibrate"}, {"מצב רגיל", "ring_normal"},
            {"הדלק פנס", "flashlight_on"}, {"כבה פנס", "flashlight_off"}, {"כמה מקום פנוי", "storage"},
            {"צלם סלפי", "selfie"}, {"עזרה", "help"}, {"הכללים שלי", "title:הכללים שלי"}, {"הפקודות שלי", "my_commands"},
            {"מה יש לי השבוע", "agenda"}, {"מה יש לי היום", "agenda"}, {"מה יש לי מחר", "agenda"},
            {"תוסיף ליומן את פגישה מחר בעשר", "event_add"},
            {"סוף זמן תפילה", "zmanim"}, {"סוף זמן קריאת שמע", "zmanim"},
            {"מתי כניסת שבת", "shabbat"}, {"מתי יוצאת שבת", "shabbat"}, {"מה פרשת השבוע", "parasha"},
            {"תהילים יומי", "tehillim"},
    };

    /** פתיחת אפליקציה (Phone.ALIASES: גלריה) - ב-JVM אין PackageManager, נבדק רק במכשיר. */
    private static final Set<String> DEVICE_ONLY = new HashSet<>(Arrays.asList("פתח את הגלריה"));

    private static Pattern template(String target) {
        StringBuilder re = new StringBuilder();
        for (String part : target.split("\\$\\d", -1)) {
            if (re.length() > 0) re.append(".*");
            re.append(Pattern.quote(part));
        }
        return Pattern.compile(re.toString());
    }

    private static void understood(String text, String expect) {
        CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), text);
        String what = text + " -> " + x.pred + " " + x.where + " " + (x.reply == null ? x.exc : x.reply.title + " / " + x.reply.text);
        if (expect.equals("@Capture")) {
            // מקומית Capture לא נטען (Looper אמיתי) - ההגעה למטפל ניכרת בקריסה; ב-CI (בדלי android) התוצאה תלויה בנגן
            if (x.exc != null) assertTrue(what, String.valueOf(x.exc.getMessage()).contains("Capture"));
            return;
        }
        assertFalse(what, "nu".equals(x.pred) || "wiki".equals(x.pred));
        if (expect.startsWith("title:")) {
            assertEquals(what, expect.substring(6), x.reply.title);
        } else if (expect.startsWith("text:")) {
            assertTrue(what, x.reply.text.contains(expect.substring(5)));
        } else {
            assertTrue(what, CorpusEvalTest.ok(x.pred, expect));
        }
    }

    @Test
    public void everyTargetIsUnderstoodByOurRules() {
        for (String[] s : SAMPLES) understood(s[0], s[1]);
    }

    @Test
    public void everyTargetHasASample() {
        for (int i = 0; i < Phrasing.size(); i++) {
            String target = Phrasing.target(i);
            if (DEVICE_ONLY.contains(target)) continue;
            Pattern p = template(target);
            boolean found = false;
            for (String[] s : SAMPLES) if (p.matcher(s[0]).matches()) found = true;
            assertTrue("אין דוגמה ליעד \"" + target + "\" (שורה " + i + ")", found);
        }
    }

    @Test
    public void otherWaysToAskTheTime() {
        for (String s : new String[]{"איזה שעה עכשיו", "איזו שעה", "תקריא לי את השעה", "כמה שעה", "שעה", "מה הזמן"}) {
            assertEquals(s, "מה השעה", rw(s));
        }
    }

    @Test
    public void callAndContactPhrasings() {
        assertEquals("תתקשר לדני", rw("טלפן לדני"));
        assertEquals("תתקשר לדני", rw("תחבר אותי לדני"));
        assertEquals("תחבר אותי לוויפי", rw("תחבר אותי לוויפי"));
        assertEquals("מה המספר של דני", rw("יש לך את הטלפון של דני"));
        assertEquals("מה המספר של דני", rw("איך משיגים את דני"));
        assertEquals("מי התקשר", rw("מי זה שהתקשר עכשיו"));
        assertEquals("תתקשר לאמא", rw("תתקשר עכשיו לאמא שלי בטלפון"));
        assertEquals("חירום", rw("תזמין אמבולנס"));
        assertEquals("חירום", rw("תתקשר למשטרה"));
    }

    @Test
    public void messagesOnlyToKnownContacts() {
        assertEquals("שלח הודעה לדני שאני בדרך", rw("תכתוב לדני שאני בדרך"));
        assertEquals("שלח הודעה לדני שאני בדרך", rw("תגיד לדני שאני בדרך"));
        assertEquals("תגיד לפלוני שאני בדרך", rw("תגיד לפלוני שאני בדרך"));
        assertEquals("תגיד לדני שאני בדרך", Phrasing.rewrite("תגיד לדני שאני בדרך", null));
        assertEquals("תכתוב לרשימה שצריך חלב", rw("תכתוב לרשימה שצריך חלב"));
    }

    @Test
    public void remindersAlarmsAndShopping() {
        assertEquals("תזכיר לי לקנות חלב", rw("אל תיתן לי לשכוח לקנות חלב"));
        assertEquals("תזכיר לי לקנות חלב", rw("לא לשכוח לקנות חלב"));
        assertEquals("מה התזכורות שלי", rw("מה הזכרתי לעצמי"));
        assertEquals("תזכיר לי בעוד חצי שעה לכבות את התנור", rw("בעוד חצי שעה תזכיר לי לכבות את התנור"));
        assertEquals("תזכיר לי בעוד שעה לכבות", rw("תוסיף תזכורת לעוד שעה לכבות"));
        assertEquals("תזכיר לי בשעה שמונה לקנות חלב", rw("תוסיף תזכורת לשמונה לקנות חלב"));
        assertEquals("תעיר אותי בשש וחצי", rw("כוון את השעון לשש וחצי"));
        assertEquals("תוסיף ביצים לרשימת הקניות", rw("נגמרו לנו הביצים"));
        assertEquals("נגמרה לנו הסוללה", rw("נגמרה לנו הסוללה"));
        assertEquals("תוסיף חלב לרשימת הקניות", rw("צריך לקנות חלב"));
    }

    @Test
    public void soundLightAndMore() {
        assertEquals("מצב רטט", rw("רטט"));
        assertEquals("מצב שקט", rw("תעביר לשקט"));
        assertEquals("הדלק פנס", rw("אני צריך אור"));
        assertEquals("כבה פנס", rw("תכבה את האור"));
        assertEquals("הגבר את הקול", rw("תרים את הווליום"));
        assertEquals("עצור את המוזיקה", rw("עצור לי את המוזיקה"));
        assertEquals("הכתבה", rw("בוא נכתיב מכתב"));
        assertEquals("מתי מנחה", rw("מנחה"));
        assertEquals("אוטובוס", rw("מסלול"));
    }

    /** ניסוחים שהכללים כבר מבינים - לא משתנים. */
    @Test
    public void knownPhrasingsStayAsTheyAre() {
        for (String s : new String[]{"מה השעה", "תתקשר לאמא", "הדלק פנס", "תזכיר לי מחר בשמונה להתקשר לדוד",
                "כמה זה 5 ועוד 3", "רשום פתק ההודעות החדשות של הבנק", "מה זה פרשת השבוע"}) {
            assertEquals(s, AssistantBase.normalize(s), rw(s));
        }
    }

    /** מקצה לקצה: הניסוח המקורי, דרך handle, מגיע לכלל הנכון. */
    @Test
    public void endToEnd() {
        understood("טלפן לדני", "call");
        understood("איזו שעה?", "time");
        understood("יש לך את הטלפון של דני?", "contact_number");
        understood("תכתוב לדני שאני בדרך", "sms");
        understood("תגיד לדני שאני בדרך", "sms");
        understood("אני צריך אור", "flashlight_on");
        understood("נגמרו לנו הביצים", "shop_add");
        understood("מה הזכרתי לעצמי", "reminders_list");
        CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), "תגיד לפלוני שאני בדרך");
        assertFalse(x.pred, "sms".equals(x.pred));
        assertFalse(Phrasing.busy());
    }

    @Test
    public void tableIsNotEmpty() {
        assertTrue(Phrasing.size() > 50);
        assertNotNull(Phrasing.target(0));
    }
}
