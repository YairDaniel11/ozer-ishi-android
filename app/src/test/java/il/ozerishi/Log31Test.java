package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

/** בקשות מ-31.12.2026 שלא הובנו או שהובנו לא נכון. השמות והסכומים כאן מומצאים. */
public class Log31Test {
    @BeforeClass public static void up() throws Exception { CorpusEvalTest.phone(); }
    @AfterClass public static void down() { CorpusEvalTest.restore(); }

    private final CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();

    private AssistantBase.Reply say(String q) { return p.a.handle(q); }

    private static double total(String raw) {
        Calc.Sum s = Calc.list(raw);
        assertNotNull(raw, s);
        double d = 0;
        for (Calc.Item i : s.items) d += i.value;
        return d;
    }

    @Test public void pastedList() {
        assertEquals(1574.5, total("אלף - 100\nבית - 1,200\nגימל 50.5\nדלת - 224 - ?"), 0.001);
        assertEquals(300, total("כמה זה סך הכל\nאלף - 100\nבית - 200"), 0.001);
        assertEquals(350, total("אלף 3 ילדים - 350"  + "\nבית - 0"), 0.001);
        assertNull(Calc.list("שלח לאלף ניפגש ב-5 ליד בניין 12"));
        assertNull(Calc.list("תזכורת\nרופא - 17:30\nבנק - 9:00"));
        AssistantBase.Reply r = say("אלף - 100\nבית - 200\nגימל - ?");
        assertTrue(r.text, r.text.contains("300"));
        assertTrue(r.text, r.text.contains("גימל"));
    }

    /** הסכום של פתק, בלי להדביק אותו (1.1.2027). */
    @Test public void sumOfNote() throws Exception {
        for (String[] x : new String[][]{{"סכם לי את הסכום הכולל בפתק חובות בפנקס", "חובות"}, {"מסכם את רשימת החובות", "החובות"}, {"כמה יוצא בפתק טיול שנתי", "טיול שנתי"},
                {"מה הסכום של הפתק האחרון", "האחרון"}, {"תעשה סיכום לרשימה הוצאות שבפנקס", "הוצאות"}, {"כמה יש בסך הכל בפתק חובות", "חובות"}, {"סכם את הפתק", ""}})
            assertEquals(x[0], x[1], AssistantLinks.sumNoteName(AssistantBase.normalize(x[0])));
        for (String q : new String[]{"כמה זה 5 ועוד 7", "כמה סוללה יש", "תקרא את הפתק חובות", "מה השעה", "כמה פתקים יש לי"}) assertNull(q, AssistantLinks.sumNoteName(q));
        p.a.addNote("דוגמה\nאלף - 100\nבית 250\nגימל - ?");
        p.a.addNote("קניות: חלב ולחם");
        AssistantBase.Reply r = say("סכם לי את הסכום הכולל בפתק דוגמה בפנקס");
        assertTrue(r.text, r.text.contains("350"));
        assertTrue("לא ביומן", r.secret);
        assertEquals("האחרון", AssistantLinks.sumNoteName("מה יוצא בסך הכל בפתק האחרון"));
        assertNull("פתק חדש, לא סכום", Calc.list("רשום פתק דוגמה אלף - 100 בית - 250 גימל - 30"));
        r = p.a.sumOf("דוגמה\n\nאלף - 100\nבית 250\nגימל - ?");
        assertTrue(r.text, r.text.contains("350") && r.text.contains("גימל"));
        assertTrue(say("מסכם את רשימת הדוגמה").text.contains("350"));
        assertTrue(say("סכם את הפתק שאין").text.contains("לא מצאתי פתק"));
        assertTrue(say("סכם את הפתק האחרון").text.contains("לא מצאתי סכומים"));
        assertEquals("(רשימת סכומים, 3 שורות)", DiagText.request("אלף - 100\nבית - 200\nגימל - 300"));
        assertEquals("תתקשר ל-050 123", DiagText.request("תתקשר ל-050 123"));
    }

    @Test public void allAlarms() {
        for (String q : new String[]{"תפעיל לי את כל השעונים המעוררים", "תפעיל את כל השעונים המעוררים שמכובים", "תכבה את כל השעונים", "תבטל לי את כל השעונים המעוררים", "הפעל את השעונים הכבויים"}) {
            AssistantBase.Reply r = say(q);
            assertTrue(q + ": " + r.text, r.text.contains("כל השעונים המעוררים"));
        }
        assertFalse(say("תכבה את השעון של שש").text.contains("כל השעונים"));
    }

    @Test public void quoteIsNotARequest() {
        int before = Reminders.all(p.ctx).size();
        say("אמר רבי פלוני אמר רבי אלמוני הלכה כדברי האומר תזכורת בשעה שבע");
        assertEquals(before, Reminders.all(p.ctx).size());
        say("לקחת כביסה תזכורת בשעה שבע");
        assertEquals(before + 1, Reminders.all(p.ctx).size());
    }

    @Test public void unclearHourIsAsked() {
        int before = Reminders.all(p.ctx).size();
        AssistantBase.Reply r = say("תזכיר לי בשעה וחצי לקנות חלב");
        assertEquals(before, Reminders.all(p.ctx).size());
        assertTrue(r.text, r.text.contains("מתי"));
        say("בשבע וחצי");
        assertEquals(before + 1, Reminders.all(p.ctx).size());
    }

    @Test public void ruleWithUnclearAction() {
        assertTrue(say("כשאני מנתק את הטלפון מהמטען תגיד לי כמה זה עולה לי יש").text.contains("לא הבנתי את הפעולה"));
        for (String q : new String[]{"כשאני מנתק את הטלפון מהמטען תגיד לי כמה סוללה יש", "כשאני מחבר את הטלפון למטען תזכיר לי לנתק", "כשאני מחבר אוזניות תפתח את המפות"}) {
            AssistantBase.Reply r = new CorpusEvalTest.Phone().a.handle(q);
            assertFalse(q + ": " + r.text, r.text.contains("לא הבנתי את הפעולה"));
        }
    }

    @Test public void prayersByName() {
        for (String q : new String[]{"פתח נשמת כל חי", "פתח לכה דודי"}) assertNotNull(q, SiddurLink.parse(q));
        assertFalse(Guide.TEXT.contains("אמרי פי"));
    }

    @Test public void candleTimes() {
        assertEquals(Prefs.CANDLES.length, Prefs.CANDLES_NAMES.length);
        assertEquals(0, Prefs.candlesMinutes(p.ctx));
        p.ctx.getSharedPreferences("ozer", 0).edit().putBoolean("shabbat_remind", true).apply();
        assertEquals("מי שהפעיל קודם נשאר עם חצי שעה", 30, Prefs.candlesMinutes(p.ctx));
        for (int i = 0; i < Prefs.CANDLES.length; i++) {
            Prefs.setCandlesChoice(p.ctx, i);
            assertEquals(i, Prefs.candlesChoice(p.ctx));
            assertEquals(Prefs.CANDLES[i], Prefs.candlesMinutes(p.ctx));
        }
    }

    @Test public void versionWithoutBuild() {
        AssistantBase.Reply r = say("מה הגרסה");
        assertFalse(r.text, r.text.contains("("));
    }

    @Test public void keyThatOpenedTheAssistantIsIgnoredUntilReleased() {
        assertTrue("חזרה של אותה לחיצה", Keys.held(1000, 1600, true, 5000));
        assertTrue("חזרה של המקלדת עצמה", Keys.held(1650, 1600, true, 50));
        assertFalse("לחיצה חדשה", Keys.held(3000, 1600, true, 1400));
        assertFalse("מקש אחר", Keys.held(1650, 1600, false, 50));
    }

    @Test public void deleteKeyOfTheKeypadIsNotSwallowed() {
        assertFalse("מחיקה שהמקלדת שולחת בלי זמן לחיצה", Keys.held(0, 1600, false, 5000));
        assertTrue(Keys.stayed("שלום", 4, "שלום9", '9'));
        assertFalse(Keys.stayed("שלום", 4, "שלום", '9'));
        assertFalse("היתה שם קודם", Keys.stayed("שנת 1999", 8, "שנת 1999", '9'));
        assertEquals("התיקייה \u200E342\u00A0KB\u200E, \u200E1.5\u00A0MB\u200E (\u200E2\u00A0GB\u200E).", Downloads.sizes("התיקייה 342 קילו, 1.5 מגה (2 ג'יגה)."));
        assertEquals("5 קילומטר, 3 מגהפיקסל", Downloads.sizes("5 קילומטר, 3 מגהפיקסל"));
        assertEquals(1, Keys.typed("שלום", 4, "שלום9", 5, '9'));
        assertEquals("כמה ספרות בזמן ההחזקה", 3, Keys.typed("שנת 1999 ", 8, "שנת 1999999 ", 11, '9'));
        assertEquals("באמצע טקסט", 1, Keys.typed("אב", 1, "א9ב", 2, '9'));
        assertEquals("כבר הוסרה", 0, Keys.typed("שנת 1999", 8, "שנת 1999", 8, '9'));
        assertEquals("נכתב דבר אחר", 0, Keys.typed("א", 1, "אר9", 3, '9'));
        assertEquals("לא ידוע מה היה: אחת", 1, Keys.typed(null, 0, "199", 3, '9'));
        assertEquals(0, Keys.typed(null, 0, "שלום", 4, '9'));
        assertEquals(0, Keys.typed("", 0, "", 0, '9'));
        assertEquals(0, Keys.typed("", 0, null, 1, '9'));
    }

    /** "תסכם" עם ם סופית: עד טיוטה 151 הבקשה לא זוהתה. */
    @Test public void sumDebtsWhenAskedInWords() {
        for (String x : new String[]{"תסכם את רשימת החובות: משה 120 יוסי 50 דוד 300", "תסכם את רשימת החובות משה 120 יוסי 50 דוד 300", "תסכם לי רשימת חובות\nמשה 120\nיוסי 50\nדוד 300",
                "סכם לי את רשימת החובות הזו: משה - 120, יוסי - 50, דוד - 300", "תסכמי את החובות משה 120 יוסי 50 דוד 300", "תעשה לי סיכום של החובות משה 120 יוסי 50 דוד 300"}) {
            Calc.Sum s = Calc.list(x);
            assertTrue(x, s != null && s.items.size() == 3);
            double t = 0;
            for (Calc.Item i : s.items) t += i.value;
            assertEquals(x, 470, t, 0);
            assertEquals(x, "משה", s.items.get(0).label);
        }
        for (String x : new String[]{"תסכם את רשימת החובות", "תסכם לי את השיעור של היום", "תסכם את החדשות מ-5 בינואר"}) assertTrue(x, Calc.list(x) == null);
    }
}
