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

    /** יומן טיוטה 48: הבקשות האלה הלכו לאנציקלופדיה או נענו ב"לא הבנתי". */
    @Test public void booksMisheard() {
        for (String t : new String[]{"מחפש בספרים מים אחרונים.", "חפש בספרים, מה זה שמיטה?", "תחפש בה ספרים", "חפש פה ספרים מה פירוש של המילה שמיטה",
                "תפתח בספרים", "תפתח מה ספרים, רש\"י על שמות, פרק י\"ד."}) {
            AssistantBase.Reply r = ask(t);
            assertFalse(t, r.notUnderstood);
            assertFalse(t + ": " + r.text, r.text.contains("ZIM") || r.text.contains("\"\"") || r.text.contains("אנציקלופדיה"));
            assertTrue(t + ": " + r.text, r.text.contains("ספרים"));
        }
    }

    /** "תודה רבה" שנשמע מרעש לפני התשובה לא מבטל אותה. */
    @Test public void thanksBeforeAnswer() {
        ask("תזכיר לי מחר בשעה 4 אחר הצהריים להשקות עציץ");
        assertEquals("למחוק את כל התזכורות?", ask("מחק את כל התזכורות").text);
        assertEquals("בוטל.", ask("תודה רבה. לא").text);
        assertEquals("בשמחה.", ask("תודה רבה").text);
        assertFalse(ask("תודה רבה. מה השעה").notUnderstood);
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
        assertEquals("\u200Ev1.5\u200E · בנייה 38", SettingsActivity.versionText("v1.5", 38));
        assertEquals("\u200Ev1.5-lite\u200E · בנייה 38", SettingsActivity.versionText("v1.5-lite", 38));
        assertEquals("v1.5", SettingsActivity.versionText("1.5", 1));
        assertEquals("v1.5", SettingsActivity.versionText("v1.5"));
        // העדכון משווה לפי versionName ("v1.5"), שלא השתנה
        assertTrue(Updater.newer("v1.6", "v1.5"));
        assertFalse(Updater.newer("v1.5", "v1.5"));
    }

    @Test public void questionIsNotAContact() {
        assertNull(p.a.bareContact("איך קורא לו"));
    }

    // ---------- רשימת התיקונים עם הצילומים, 22.12.2026 ----------

    /** צילום 1: "תאריך את הטיימר בעוד עשר דקות". */
    @Test public void extendTimer() {
        ask("טיימר לחמש דקות");
        AssistantBase.Reply r = ask("תאריך את הטיימר בעוד עשר דקות.");
        assertFalse(r.notUnderstood);
        assertTrue(r.title + " " + r.text, (r.title + " " + r.text).contains("10 דקות"));
    }

    /** צילום 11: הציע "מה התאריך". */
    @Test public void rabbenuTam() {
        for (String t : new String[]{"מתי זמן רבינו תם היום", "מתי רבינו תם", "רבנו תם", "מתי ר\"ת היום"}) {
            assertTrue(t + ": " + ask(t).text, ask(t).text.contains("72 דקות"));
        }
        assertFalse(String.valueOf(ask("קרא רבינו תם על ברכות").text).contains("72 דקות"));
    }

    /** צילומים 19 ו-23: "סבתא נייד", ושם שלא באנשי הקשר חייג לתחנת אוטובוס. */
    @Test public void contactNumbers() {
        String[][] was = Contacts.testPeople;
        try {
            Contacts.testPeople = new String[][]{{"סבתא", "02-6543210", "2"}, {"סבתא", "050-7654321", "2"}, {"תחנה רחוב הגפן/איש שלום", "*1234"},
                    {"דוד נייד", "052-1112222"}, {"דוד", "03-1112222"}, {"אשר אלמוג", "053-1231234"}};
            for (String t : new String[]{"סבתא נייד", "תתקשר לסבתא נייד", "תתקשר לסבתא בנייד", "סבתא בנייד"}) {
                AssistantBase.Reply r = ask(t);
                assertEquals(t + ": " + r.text, "0507654321", r.actions.get(0).arg);
            }
            assertEquals("026543210", ask("תתקשר לסבתא בבית").actions.get(0).arg);
            assertEquals("0521112222", ask("תתקשר לדוד נייד").actions.get(0).arg);
            // אין נייד - המספר שיש, ואומרים את זה
            assertTrue(ask("תתקשר לאשר אלמוג בבית").text.contains("אין מספר של הבית"));
            assertEquals(0, Contacts.score(Contacts.norm("תחנה רחוב הגפן/איש שלום"), Contacts.norm("אשר אלמוג")));
            assertEquals(0, Contacts.score(Contacts.norm("תחנה רחוב הגפן/איש שלום"), Contacts.norm("משה אשר אלמוג")));
            // שם שרק דומה: תמיד שאלה, לא חיוג מיד
            assertFalse(Contacts.find(p.ctx, "אשר אלמג", 4).isEmpty());
        } finally {
            Contacts.testPeople = was;
        }
    }

    /** צילומים 24 ו-25. */
    @Test public void sums() {
        assertTrue(ask("חשב לי את הסכום הכולל הבא:\nאבא 60 אמא 35").text.contains("95"));
        assertTrue(ask("חשב לי את הסכום הכולל הבא:\n60 + 35").text.contains("95"));
    }

    @Test public void versionAsked() {
        for (String t : new String[]{"מה הגרסה", "איזו גרסה מותקנת", "איזה גרסה יש לי"}) assertEquals(t, "עוזר אישי", ask(t).title);
    }

    /** צילומים 30 ו-31: הפסקה קצרה משנייה. המספר השמור של הבחירות הישנות לא משתנה. */
    @Test public void pauses() {
        assertArrayEquals(new int[]{9, 15, 25}, Arrays.copyOf(Prefs.PAUSES, 3));
        assertEquals(Prefs.PAUSES.length, Prefs.PAUSE_NAMES.length);
        int last = 0;
        for (int i : Prefs.PAUSE_ORDER) {
            assertTrue(Prefs.PAUSES[i] > last);
            last = Prefs.PAUSES[i];
        }
        assertEquals(3, Recognizer.silenceNeeded(3, false, false));
        assertEquals(3, Recognizer.silenceNeeded(3, true, false));
        assertEquals(7, Recognizer.silenceNeeded(15, true, false));
        assertEquals(30, Recognizer.silenceNeeded(15, false, true));
        assertEquals(15, Recognizer.silenceNeeded(5, true, true));
    }

    /** צילום 14: הפעלה עם root לא מכבה שירותי נגישות אחרים, ולא מעבירה לפקודה טקסט זר. */
    @Test public void accessibilityList() {
        assertEquals("il.ozerishi/il.ozerishi.Keys", Keys.withService(null));
        assertEquals("il.ozerishi/il.ozerishi.Keys", Keys.withService("null"));
        assertEquals("a.b/a.b.C:il.ozerishi/il.ozerishi.Keys", Keys.withService("a.b/a.b.C:il.ozerishi/il.ozerishi.Keys"));
        assertEquals("a.b/.C:il.ozerishi/il.ozerishi.Keys", Keys.withService("a.b/.C:x'; reboot/y"));
    }

    /** צילומים 41 ו-42: ההסבר מחולק לנושאים קצרים, ולכל שאלה יש תשובה. */
    @Test public void guideAndFaq() {
        List<Guide.Topic> l = Guide.topics();
        assertTrue(l.size() > 12);
        assertEquals("איך מדברים עם העוזר", l.get(0).title);
        for (Guide.Topic g : l) assertFalse(g.title, g.lines.isEmpty());
        for (String[] q : Faq.ALL) assertTrue(q[0], q.length == 2 && q[1].length() > 20 && q[1].length() < 320);
        for (String x : new String[]{"CC-BY-4.0", "MIT", "hebcal", "BSD-2", "zstd-jni", "aircompressor", "XZ for Java"}) {
            assertTrue(x, SettingsActivity.CREDITS.contains(x));
        }
        java.util.regex.Matcher m = Ui.QUOTED.matcher("• \"מי היה הרמב\"ם\", \"מה זה\" - ועוד רמב\"ם אחד");
        assertTrue(m.find());
        assertEquals("\"מי היה הרמב\"ם\"", m.group(1));
        assertTrue(m.find());
        assertEquals("\"מה זה\"", m.group(1));
        assertFalse(m.find());
    }

    /** צילום 37: רק אוצריא. */
    @Test public void onlyOtzaria() {
        for (Guide.Topic g : Guide.topics()) for (String x : g.lines) assertFalse(x, x.contains("אוצריא/זית"));
        assertFalse(ask("עזרה").text.contains("זית"));
    }

    /** צילום 38: שורה קצרה במקום נתיב מלא. */
    @Test public void booksRow() {
        assertEquals("לא נמצא. לחיצה לחיפוש", SettingsActivity.seforimFilesText(null, new java.util.ArrayList<java.io.File>()));
        assertEquals("a.db · 0 MB", SettingsActivity.seforimFilesText(new java.io.File("/x/y/a.db"), new java.util.ArrayList<java.io.File>()));
    }

    /** צילום 43: אתר שלא עונה - שגיאה מהר, ולא אחרי חצי דקה. */
    @Test public void noNetworkIsQuick() throws Exception {
        long t0 = System.currentTimeMillis();
        try {
            Updater.reach("ozer-test.invalid", 443, 1500);
            fail();
        } catch (java.net.UnknownHostException e) {
            assertTrue(System.currentTimeMillis() - t0 < 3000);
        }
        java.net.ServerSocket s = new java.net.ServerSocket(0);
        try {
            Updater.reach("127.0.0.1", s.getLocalPort(), 1500);
        } finally {
            s.close();
        }
    }

    /** אנדרואיד 4.4 לא מכיר את תעודות השורש החדשות: הן מגיעות עם האפליקציה, וכולן צריכות להיקרא. */
    @Test public void extraRootsAreReadable() throws Exception {
        java.util.List<java.security.cert.X509Certificate> all = ModernTls.roots();
        assertEquals(11, all.size());
        for (java.security.cert.X509Certificate c : all) {
            c.checkValidity();
            assertTrue(c.getBasicConstraints() >= 0);
            c.verify(c.getPublicKey());
        }
    }
}
