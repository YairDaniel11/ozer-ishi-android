package il.ozerishi;

import org.junit.*;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** יומן מה-Qin, 21-22.12.2026: ספרים, תזכורות, הגדרות, סידור ומספר הגרסה. */
public class LogFixes22Test {
    @BeforeClass public static void up() throws Exception { CorpusEvalTest.phone(); }
    @AfterClass public static void down() { CorpusEvalTest.restore(); }

    private final CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();

    private AssistantBase.Reply ask(String t) {
        return p.a.handle(t);
    }

    /** בלי ספרים בטלפון: תשובה שאומרת מה לעשות, ולא "לא הבנתי". */
    @Test public void booksWithoutFiles() {
        for (String t : new String[]{"תציג לי את רשימת הספרים", "אילו ספרים יש", "חפש בספרים מים אחרונים", "חפש מים אחרונים בספרים"}) {
            AssistantBase.Reply r = ask(t);
            assertFalse(t, r.notUnderstood);
            assertTrue(t + ": " + r.text, r.text.contains("ספרים"));
        }
        assertEquals("חיפוש בספרים", ask("איך אני יכול לחפש בספרים").title);
        assertEquals("חיפוש בספרים", ask("איך לחפש בספרים").title);
    }

    @Test public void whatCanYouDo() {
        for (String t : new String[]{"אלו יכולות יש לך", "היינו יכולות יש לך", "אילו יכולות יש לך"}) {
            assertTrue(t, ask(t).title.startsWith("נעים להכיר"));
        }
    }

    @Test public void deleteLastTwoReminders() {
        ask("תזכיר לי מחר בשעה 7 בבוקר לקחת מטרייה");
        ask("תזכיר לי מחר בשעה 6 בבוקר לקום");
        assertEquals(4, Reminders.all(p.ctx).size());
        AssistantBase.Reply r = ask("תמחק את שתי התזכורות האחרונות.");
        assertEquals("מחיקת תזכורות", r.title);
        assertTrue(r.text, r.text.contains("מטרייה") && r.text.contains("לקום"));
        assertEquals(4, Reminders.all(p.ctx).size()); // רק אחרי אישור
        assertEquals("2 תזכורות נמחקו.", ask("כן").text);
        List<Reminders.Item> left = Reminders.all(p.ctx);
        assertEquals(2, left.size());
        for (Reminders.Item i : left) assertFalse(i.text, i.text.contains("מטרייה") || i.text.contains("לקום"));
        ask("מחק שתי תזכורות");
        ask("לא");
        assertEquals(2, Reminders.all(p.ctx).size());
        assertEquals(2, ask("מחק את התזכורות האחרונות").choices.size());
        // "כל התזכורות" - כמו קודם
        assertEquals("למחוק את כל התזכורות?", ask("מחק את כל התזכורות").text);
    }

    /** תזכורת שנקטעה בלי תוכן, ומיד אחריה אותה תזכורת עם תוכן - נשארת אחת. */
    @Test public void blankReminderReplaced() {
        int before = Reminders.all(p.ctx).size();
        ask("תזכיר לי מחר בשעה 12 וחצי");
        assertEquals(before + 1, Reminders.all(p.ctx).size());
        ask("תזכיר לי מחר בשעה 12 וחצי להוריד את הכביסה");
        assertEquals(before + 1, Reminders.all(p.ctx).size());
        ask("תזכיר לי מחר בשעה 12 וחצי להתקשר לבנק");
        assertEquals(before + 2, Reminders.all(p.ctx).size());
    }

    @Test public void backupMisheard() {
        assertTrue("לגבי הגדרות".matches(AssistantTools.BACKUP_RX));
        assertTrue("תחזר הגדרות".matches(AssistantTools.RESTORE_RX));
        assertTrue("תחזיר את ההגדרות".matches(AssistantTools.RESTORE_RX));
        assertFalse("הגדרות".matches(AssistantTools.RESTORE_RX));
        assertEquals("• מראה: 2\n• הכתבה: 1\n• אחר: 1", Backup.groups(Arrays.asList("palette", "mode", "beep", "x")));
    }

    /** כל הגדרה שבגיבוי שייכת לקבוצה בתשובה "אילו הגדרות שוחזרו". */
    @Test public void everyKeyHasAGroup() {
        for (Backup.Key k : Backup.KEYS) assertFalse(k.name, Backup.groups(Arrays.asList(k.name)).contains("אחר"));
    }

    @Test public void siddurMisheard() {
        assertEquals("עלינו לשבח", SiddurLink.parse("עלינו משבח").section);
        assertEquals("עלינו לשבח", SiddurLink.parse("עלינו לשבח").section);
        assertNull(SiddurLink.parse("ברכת הבנים שלי"));
    }

    @Test public void draftNumberInVersion() {
        assertEquals("v1.5 (38)", SettingsActivity.versionText("v1.5", 38));
        assertEquals("v1.5-lite (38)", SettingsActivity.versionText("v1.5-lite", 38));
        assertEquals("v1.5", SettingsActivity.versionText("1.5", 1));
        // העדכון משווה לפי versionName ("v1.5"), שלא השתנה
        assertTrue(Updater.newer("v1.6", "v1.5"));
        assertFalse(Updater.newer("v1.5", "v1.5"));
    }

    @Test public void questionIsNotAContact() {
        assertNull(p.a.bareContact("איך קורא לו"));
    }
}
