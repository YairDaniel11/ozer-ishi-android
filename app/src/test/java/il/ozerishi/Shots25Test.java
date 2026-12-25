package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

/** הבקשות מהצילומים של 25.12.2026, ומשפחת הניסוחים שמאחורי כל אחת. השמות בדויים. */
public class Shots25Test {
    @BeforeClass
    public static void world() throws java.io.IOException {
        UnderstandTest.phone();
        Phone.testSongs = Arrays.copyOf(UnderstandTest.SONGS, UnderstandTest.SONGS.length + 2);
        Phone.testSongs[UnderstandTest.SONGS.length] = new String[]{"עודיה", "שיר ראשון", "עודיה"};
        Phone.testSongs[UnderstandTest.SONGS.length + 1] = new String[]{"לא ידוע", "עודיה - שיר שני", "הורדות"};
        Phone.resetSongs();
    }

    @AfterClass
    public static void back() throws java.io.IOException {
        UnderstandTest.phone();
    }

    /** בכמה דקות מעכשיו השעון המעורר או התזכורת. */
    private static long minutes(String s) {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle(s);
        for (AssistantBase.Action a : r.actions) if (a.kind == AssistantBase.Action.Kind.ALARM) {
            String[] x = a.arg.split("\\|", -1);
            assertEquals(s + ": תווית", "", x[1]);
            return Math.round((Long.parseLong(x[0]) - System.currentTimeMillis()) / 60000.0);
        }
        return -1;
    }

    @Test
    public void wakeMeInHourAndTwenty() {
        for (String s : new String[]{"תעיר אותי עוד שעה ועשרים דקות", "תעיר אותי בעוד שעה ו-20 דקות", "תעיר אותי עוד שעה ועשרים", "עוד שעה ועשרים דקות תעיר אותי",
                "שעה ועשרים דקות מעכשיו תעיר אותי", "שעון מעורר לעוד שעה ועשרים דקות"}) assertEquals(s, 80, minutes(s));
        assertEquals(135, minutes("תעיר אותי עוד שעתיים ורבע"));
        assertEquals(190, minutes("תעיר אותי בעוד שלוש שעות ועשר דקות"));
        assertEquals(50, minutes("תעיר אותי עוד שעה פחות עשר דקות"));
    }

    @Test
    public void remindersAndTimersToo() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        for (String s : new String[]{"תזכיר לי בעוד שעה ועשרים דקות להוציא את העוגה", "תזכיר לי להוציא את העוגה עוד שעה ועשרים דקות", "תזכיר לי תוך שעה ועשרים להוציא את העוגה",
                "תזכיר לי שעה ועשרים דקות מעכשיו להוציא את העוגה"}) assertEquals(s, "להוציא את העוגה", p.a.handle(s).text);
        assertEquals("טיימר: שעה ו-20 דקות", p.a.handle("טיימר לשעה ועשרים דקות").title);
        assertEquals("טיימר: דקה אחת ו-30 שניות", p.a.handle("תפעיל טיימר של דקה וחצי").title);
    }

    @Test
    public void moreOfTheSameSinger() {
        for (String s : new String[]{"עוד שירים שלה", "עוד שיר שלה", "תשמיע עוד משלה", "יש לך עוד ממנה", "מה עוד יש לה", "משהו אחר שלה", "אפשר לשמוע עוד שיר שלה?"}) {
            CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
            p.a.handle("שירים של עודיה אזולאי"); // בטלפון כתוב רק השם הפרטי
            assertTrue(s, p.a.handle(s).text.contains("השירים של עודיה"));
        }
        // בלי מוזיקה לפני כן "מה עוד יש לה" אינו בקשה לשירים
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        p.a.handle("שירים של עודיה");
        p.a.handle("כמה זה 5 ועוד 3");
        assertTrue(p.a.handle("מה עוד יש לה").notUnderstood);
    }

    @Test
    public void himAndHer() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("תשלח לו הודעה אני בדרך").error); // לא דובר על אף אחד
        assertTrue(p.a.handle("מה המספר שלו").error);
        String name = p.a.handle("מה המספר של רוני לביא").title;
        assertEquals(name, p.a.handle("מה המספר שלו").title);
        AssistantBase.Reply r = p.a.handle("תשלח לו הודעה אני בדרך");
        assertTrue(r.title, r.title.contains(name));
        assertEquals("אני בדרך", r.text);
        assertEquals(AssistantBase.Action.Kind.CONFIRM, r.actions.get(0).kind); // רק אחרי אישור
    }

    @Test
    public void contactsBackup() {
        for (String s : new String[]{"גבה לי את אנשי הקשר שלי", "גיבוי אנשי הקשר", "תעשה גיבוי לאנשי הקשר", "לגבות את האנשי קשר", "תגבה את הטלפונים שלי", "ייצא את אנשי הקשר לקובץ",
                "תשמור לי את כל אנשי הקשר לקובץ", "תגבה לי את כל המספרים שבטלפון", "גבה את ספר הטלפונים"}) {
            assertTrue(s, s.matches(AssistantTools.CONTACTS_RX) || new CorpusEvalTest.Phone().a.handle(s).text.contains("הגיבוי"));
        }
        for (String s : new String[]{"גבה את ההגדרות", "תשמור את המספר של אמא", "תזכיר לי לגבות את אנשי הקשר", "תשמור את המספרים", "גיבוי הטלפון"}) assertTrue(s, !s.matches(AssistantTools.CONTACTS_RX));
    }

    @Test
    public void lastCaller() {
        for (String s : new String[]{"תחזור למספר האחרון שהתקשר אליי", "תתקשר למי שהתקשר אליי אחרון", "חייג חזרה למספר האחרון", "תחזיר שיחה לאחרון שחייג", "תחזור למספר האחרון", "תחזור לזה שהתקשר עכשיו"})
            assertTrue(s, AssistantPhone.isCallBack(s));
        for (String s : new String[]{"תתקשר ליוסי שהתקשר", "חייג למספר האחרון", "תחזור לשיר האחרון", "תחזור לפרק האחרון", "תתקשר לאמא"}) assertTrue(s, !AssistantPhone.isCallBack(s));
    }

    @Test
    public void knownPassages() {
        for (String s : new String[]{"פרשת המן", "אמירת פרשת המן", "תפתח לי את פרשת המן", "תקרא לי את פרשת המן", "איפה כתובה פרשת המן בתורה"}) assertEquals(s, "שמות טז ד", SeforimRef.named(s));
        assertEquals("משלי לא י", SeforimRef.named("תפתח אשת חיל"));
        for (String s : new String[]{"פרשת השבוע", "פרשת המן של שבת", "תזכיר לי לומר פרשת המן", "מה פרשת השבוע"}) assertNull(s, SeforimRef.named(s));
    }

    @Test
    public void lineAtStop() {
        assertEquals("הרב לוי דוד כהן", AssistantLinks.stopName("עוד כמה זמן מגיע קו 17 לתחנה הרב לוי דוד כהן"));
        assertEquals("הרב לוי", AssistantLinks.stopName("מתי האוטובוס 17 בתחנה של הרב לוי"));
    }
}
