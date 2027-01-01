package il.ozerishi;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** תשובות שהיו שגויות אף שהבקשה הובנה. נמצאו בהרצה של כל מאגר הבקשות, 1.1.2027. */
public class AnswersTest {
    @BeforeClass public static void up() throws Exception { CorpusEvalTest.phone(); }
    @AfterClass public static void down() { CorpusEvalTest.restore(); }

    private final CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();

    private AssistantBase.Reply ask(String t) { return p.a.handle(t); }

    /** "איזה יום יהיה מחר" ענה את היום. */
    @Test public void otherDay() {
        for (String t : new String[]{"תאריך מחר", "איזה יום יהיה מחר", "מה התאריך מחר", "איזה תאריך יהיה מחר"}) {
            String a = ask(t).text;
            assertTrue(t + ": " + a, a.contains("(מחר)"));
        }
        assertTrue(ask("מה התאריך מחרתיים").text.contains("(בעוד "));
        assertTrue(ask("איזה יום היה אתמול").text.contains("(אתמול)"));
        assertTrue(ask("איזה יום היום").text.startsWith("היום "));
    }

    /** "מתי השקיעה ביום ראשון" ענתה את השקיעה של היום. */
    @Test public void weekday() {
        assertEquals(2, DayRef.offset("מתי השקיעה ביום ראשון", 6));
        assertEquals(1, DayRef.offset("מתי השקיעה בשבת", 6));
        assertEquals(8, DayRef.offset("מתי השקיעה בשבת הבאה", 6));
        assertEquals(0, DayRef.offset("מתי השקיעה ביום שישי", 6));
        assertEquals(0, DayRef.offset("מתי השקיעה", 6));
        assertEquals(0, DayRef.offset("מה הדין ביום ראשון של פסח", 6));
        assertEquals(2, DayRef.offset("מתי הנץ מחרתיים", 6));
        int d = (java.util.Calendar.getInstance().get(java.util.Calendar.DAY_OF_WEEK) + 2) % 7;
        assertFalse(ask("מתי הנץ ביום " + (d == 6 ? "ראשון" : DayRef.NAMES[d])).text.contains(" היום"));
    }

    @Test public void nextShabbat() {
        assertFalse(ask("כניסת שבת הבאה").text.equals(ask("כניסת שבת").text));
    }

    @Test public void halves() {
        assertTrue(ask("כמה גרם יש בקילו וחצי").text.contains("1500"));
        assertTrue(ask("כמה מטר זה שני קילומטר וחצי").text.contains("2500"));
        assertTrue(ask("כמה גרם יש בקילו").text.contains("1000"));
    }

    /** "משטרה" הוצעה כמילה ששובשה ("תחייג שוב"). */
    @Test public void emergency() {
        assertEquals("להתקשר למספר 1 0 0?", ask("תתקשר למשטרה").title);
        assertEquals("להתקשר למספר 1 0 1?", ask("תתקשר למגן דוד אדום").title);
        assertEquals("להתקשר למספר 1 0 2?", ask("תתקשר למכבי אש").title);
    }

    /** "תשלח את הרשימה" הוסיפה "תשלח לאמא" לרשימה. */
    @Test public void sendList() {
        AssistantBase.Reply r = ask("תשלח את רשימת הקניות לאמא");
        assertTrue(r.text, r.text.contains("לא יודע"));
        assertEquals("רשימת קניות (3)", ask("תוסיף חלב ביצים וגבינה לקניות").title);
    }

    /** "תזכורת כל שלישי" נקבעה פעם אחת, להיום; "כל שני וחמישי" רק ליום שני. */
    @Test public void everyWeekday() {
        AssistantBase.Reply r = ask("תזכורת כל שלישי 20:00 שיעור");
        assertEquals("תזכורת חוזרת", r.title);
        assertTrue(r.text, r.text.startsWith("שיעור\nכל יום שלישי ב-20:00"));
        r = ask("תזכיר לי כל שני וחמישי בשמונה שיעור");
        assertEquals("תזכורת חוזרת", r.title);
        assertTrue(r.text, r.text.contains("יום שני ויום חמישי"));
        int n = 0;
        for (Reminders.Item x : Reminders.all(p.a.ctx)) if (x.text.equals("שיעור") && x.repeats()) n++;
        assertEquals(3, n);
    }

    @Test public void sameWords() {
        assertTrue(AssistantBase.sameWords("להתקשר לבנק", "הבנק"));
        assertTrue(AssistantBase.sameWords("מידות הארון 80 על 200", "המידות של הארון"));
        assertFalse(AssistantBase.sameWords("להתקשר לבנק", "הרופא"));
        assertFalse(AssistantBase.sameWords("להתקשר לבנק", "של"));
    }

    /** שם של תיקייה מוכרת במקום הקבצים שבה. */
    @Test public void folderNames() {
        FileCmd c = FileCmd.parse("העבר הורדות לכרטיס", false, 0);
        assertEquals(FileCmd.Op.MOVE, c.op);
        assertEquals(FileCmd.DOWNLOAD, c.folder);
        assertEquals(FileCmd.CARD, c.dest);
        c = FileCmd.parse("תמחק את כל צילומי המסך", false, 0);
        assertEquals(FileCmd.Op.DELETE, c.op);
        assertEquals(FileCmd.SCREENS, c.folder);
        c = FileCmd.parse("תשנה את השם של התיקייה ישן לארכיון", false, 0);
        assertEquals("ישן", c.folder);
        assertEquals("ארכיון", c.name);
        assertTrue(c.pick.isEmpty());
    }

    /** "תפתח X" שאין בטלפון: לומר את זה, ולא "לא הבנתי". */
    @Test public void noSuchApp() {
        AssistantBase.Reply r = ask("תפתח טלגרם");
        assertFalse(r.notUnderstood);
        assertTrue(r.text, r.text.contains("טלגרם"));
    }

    /** כך ההכתבה כותבת לפעמים. */
    @Test public void imma() {
        assertTrue(ask("תתקשר לאימא").title.contains("אמא"));
    }
}
