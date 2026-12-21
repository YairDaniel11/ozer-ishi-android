package il.ozerishi;

import org.junit.*;

import java.util.Calendar;
import java.util.List;

import static org.junit.Assert.*;

/** לוגים מה-Qin, 17-20.12.2026: ניווט, הקשת מקשים, שעון מעורר, טיימר, חשבון, תודה ותיקון שמיעה. כתובות ושמות - לדוגמה. */
public class LogFixes20Test {
    @BeforeClass public static void up() throws Exception { CorpusEvalTest.phone(); }
    @AfterClass public static void down() { CorpusEvalTest.restore(); }

    private static String dest(String t) {
        Navigate.Ask a = Navigate.parse(t);
        assertNotNull(t, a);
        return a.dest;
    }

    @Test public void navigateMishearings() {
        assertEquals("רחוב הרצל 5 בני ברק", dest("נובק ברחוב הרצל חמש, זה בני ברכת"));
        assertEquals("רחוב הרצל 5 בני ברק", dest("תת יווט זה רחוב את הרצל חמש, לבין יוסי ברק"));
        assertEquals("רחוב 600 בני ברק", dest("נביא את זה רחוב 600, בני ברק"));
        assertEquals("רחוב הגפן בני ברק", dest("נביץ ברחוב הגפן בני ברק"));
        assertEquals("רחוב הרצל 5 בני ברק", dest("נווט ברחוב הרצל חמש ניו ברק"));
        assertEquals("רחוב הגפן בני ברק", dest("נווט, זה רחוב הגפן, בני ברק."));
        assertEquals("רחוב הגפן 25 בני ברק", dest("נווט את רחוב הגפן מספר 25 בני ברק"));
        assertEquals("רחוב 600 25 בני ברק", dest("נווט לרחוב 600 מספר 25 בני ברק"));
        assertEquals("חיפה", dest("נווט לחיפה"));
        // "נביא" בלי כתובת - לא ניווט
        assertNull(Navigate.parse("נביא לי כוס מים"));
        assertNull(Navigate.parse("נביא את הספר"));
    }

    @Test public void navigateFollowUp() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("נווט").text.startsWith(Navigate.ASK));
        // אין בבדיקה אפליקציית ניווט - העיקר שזה הובן כניווט
        assertEquals("ניווט", p.a.handle("לבין אצל רחוב הגפן חמש בני ברק").title);
        assertTrue(p.a.handle("נווט").text.startsWith(Navigate.ASK));
        assertEquals("ניווט", p.a.handle("תל אביב").title);
        // רק התשובה הראשונה: בקשה אחר כך - כרגיל
        assertNotEquals("ניווט", p.a.handle("תל אביב").title);
    }

    @Test public void tonesAfterAnswer() {
        java.util.regex.Matcher m = AssistantPeople.TONES.matcher("אלי תא קולי אחרי שעונים כוכבית 2 5 80 כוכבית");
        assertTrue(m.find());
        assertEquals("אלי תא קולי", m.group(1));
        assertEquals("*2580*", AssistantPeople.tones(m.group(2)));
        m = AssistantPeople.TONES.matcher("אלי תא קולי אחרי שעונים תקיש 25-8-0 כוכבית");
        assertTrue(m.find());
        assertEquals("אלי תא קולי", m.group(1));
        assertEquals("2580*", AssistantPeople.tones(m.group(2)));
        assertEquals("2580*", AssistantPeople.tones("תקיש 2.5, 80, כוכבית"));
        assertEquals("2580*", AssistantPeople.tones("תקיש 2, 580, כוכבית."));
    }

    @Test public void callWithoutName() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("תתקשרה").text.startsWith("למי להתקשר"));
    }

    @Test public void alarmClockFormats() {
        Calendar now = Calendar.getInstance();
        now.set(2026, Calendar.DECEMBER, 20, 9, 26, 0);
        HebNum.When w = HebNum.parseWhen("ב שעה 9-47", now, true);
        assertNotNull(w);
        assertEquals(9, w.at.get(Calendar.HOUR_OF_DAY));
        assertEquals(47, w.at.get(Calendar.MINUTE));
        w = HebNum.parseWhen("שעה 9.47 דקות", now, true);
        assertNotNull(w);
        assertEquals(47, w.at.get(Calendar.MINUTE));
        assertEquals("", w.rest.trim());
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("שעון מעורר לשעה 9-47").text.contains(":47"));
        assertTrue(p.a.handle("שמעון מאורל שעה 9.47 דקות.").text.contains(":47"));
        assertTrue(p.a.handle("תעשה לי שעון מעורר לשעה 9.47").text.contains(":47"));
        // "לא, תמחק את השעון..." - מובן כמחיקת שעון (בבדיקה אין את אפליקציית השעון)
        assertTrue(p.a.handle("לא, תמחק את השעון של שעה תשע").text.startsWith("למחוק שעון מעורר"));
    }

    @Test public void timerFillers() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle("תפעיל טיימר אחד, זה במשך 60 דקות.");
        assertTrue(r.text, r.text.contains("לשעה"));
        r = new CorpusEvalTest.Phone().a.handle("תעשה טיימר חדש 35 דקות");
        assertTrue(r.text, r.text.contains("35 דקות"));
        r = new CorpusEvalTest.Phone().a.handle("תעשה טיימר ל-36 דקות");
        assertTrue(r.text, r.text.contains("36 דקות"));
    }

    @Test public void calcBigNumbers() {
        assertEquals(462.25, Calc.eval("5,547 לחלק ל-12").value, 1e-9);
        assertEquals(462.25, Calc.eval("חמשת אלפים, חמש מאות ארבעים ושבע לחלק עליה 12").value, 1e-9);
        assertEquals(2100, Calc.eval("ארבעת אלפים מאתיים לחלק לשתיים").value, 1e-9);
        assertEquals(2000, Calc.eval("אלף כפול שתיים").value, 1e-9);
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("אלף כפול שתיים.").text.endsWith("= 2000"));
        assertTrue(p.a.handle("ארבעת אלפים מאתיים לחלק לשתיים").text.endsWith("= 2100"));
        assertTrue(p.a.handle("כמה זה 5,547 לחלק ל-12").text.endsWith("= 462.25"));
    }

    @Test public void thanksTwice() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertEquals("בשמחה.", p.a.handle("תודה רבה. תודה רבה.").text);
    }

    @Test public void hearingFixIsAWord() {
        HearingFixes.Fix f = HearingFixes.parseCommand("כשאתה שומע מרחק, תבין שזה מחק");
        assertEquals("מרחק", f.heard);
        assertEquals("מחק", f.meant);
        assertFalse(HearingFixes.notAFix(f));
        f = HearingFixes.parseCommand("כשאתה שומע טמבל, תבין שזה אתה");
        assertTrue(HearingFixes.notAFix(f));
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("כשאתה שומע טמבל, תבין שזה אתה").text.startsWith("לא שמרתי"));
    }

    /** 20.12.2026 בלילה: OsmAnd לא מוצא "רחוב 600 מספר 25" - הרחוב לבד, ואז מספר הבית. */
    @Test public void houseNumberSplit() {
        assertArrayEquals(new String[]{"רחוב 600 בני ברק", "25"}, Navigate.splitHouse(dest("נווט לרחוב 600 מספר 25 בבני ברק")));
        assertArrayEquals(new String[]{"רחוב הרצל בני ברק", "5"}, Navigate.splitHouse("רחוב הרצל 5 בני ברק"));
        assertArrayEquals(new String[]{"רחוב שלמה המלך חולון", "12א"}, Navigate.splitHouse("רחוב שלמה המלך 12א חולון"));
        assertArrayEquals(new String[]{"רחוב 600 בני ברק", null}, Navigate.splitHouse("רחוב 600 בני ברק"));
        assertArrayEquals(new String[]{"חיפה", null}, Navigate.splitHouse("חיפה"));
    }

    /** טעינת המודל: ספירה לאחור ולא שניות שעולות. */
    @Test public void loadCountdown() {
        assertEquals("טוען את מודל ההכתבה... 0% · עוד 10 שניות", Core.loadText(10000, 0));
        assertEquals("טוען את מודל ההכתבה... 50% · עוד 5 שניות", Core.loadText(10000, 5000));
        assertEquals("טוען את מודל ההכתבה... 99% · עוד שנייה", Core.loadText(10000, 9900));
        // ארוך מהצפוי: הערכה כפולה, עדיין ספירה לאחור
        assertEquals("טוען את מודל ההכתבה... 60% · עוד 8 שניות", Core.loadText(10000, 12000));
        assertEquals("טוען את מודל ההכתבה... עוד רגע", Core.loadText(10000, 45000));
    }

    /** 21.12.2026: שם איש קשר לבד, ו"תודה רבה. אבא". השמות - מרשימת הבדיקה. */
    @Test public void bareContactName() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle("אבא");
        assertTrue(r.title, r.title.startsWith("להתקשר לאבא"));
        r = new CorpusEvalTest.Phone().a.handle("סבתא נייד");
        assertTrue(r.title, r.title.startsWith("להתקשר לסבתא"));
        r = new CorpusEvalTest.Phone().a.handle("תודה רבה. אבא");
        assertTrue(r.title, r.title.startsWith("להתקשר לאבא"));
        // לא שם של איש קשר - כרגיל
        assertTrue(new CorpusEvalTest.Phone().a.handle("שולחן כתיבה").text.startsWith("לא הבנתי"));
    }

    @Test public void callToMePrefersExactName() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle("תתקשר אלי משה כהן");
        assertTrue(r.title, r.title.contains("משה כהן"));
    }

    @Test public void unpackCommandIsUnderstood() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle(Seforim.UNPACK).text.contains("דחוסים"));
    }

    /** 21.12.2026: "מחק היסטוריה" מחק רק את המסך. */
    @Test public void clearHistoryForReal() {
        AssistantBase.Reply r = AssistantBase.clearChat("מחק היסטוריה");
        assertEquals(AssistantBase.HISTORY, r.actions.get(0).arg);
        r = AssistantBase.clearChat("תמחק את ההיסטוריה");
        assertEquals(AssistantBase.HISTORY, r.actions.get(0).arg);
        r = AssistantBase.clearChat("נקה את השיחה");
        assertNull(r.actions.get(0).arg);
    }

    /** 21.12.2026: "חשב לי את הסכום הכולל" - ענה "לא הבנתי" עם "מתי קו 150". שמות - לדוגמה. */
    @Test public void totalSum() {
        List<Calc.Item> it = Calc.items("אבא 150 אמא 142");
        assertEquals(2, it.size());
        assertEquals("אבא", it.get(0).label);
        assertEquals(142, it.get(1).value, 1e-9);
        it = Calc.items("שמעון 550\nראובן 580\n\nלוי 1,200 ש\"ח");
        assertEquals(3, it.size());
        assertEquals("לוי", it.get(2).label);
        assertEquals(1200, it.get(2).value, 1e-9);
        assertEquals("1,234.5", Calc.grouped(1234.5));
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle("חשב לי את הסכום הכולל הבא: אבא 150 אמא 142");
        assertTrue(r.text, r.text.endsWith("סך הכל: 292"));
        r = p.a.handle("חשב לי את הסכום הכולל הבא: 150 + 142");
        assertTrue(r.text, r.text.contains("292"));
        r = p.a.handle("תסכם לי:\nשמעון 550\nראובן 580\n\nלוי 1200");
        assertTrue(r.text, r.text.endsWith("סך הכל: 2,330"));
        r = p.a.handle("מה הסכום של 100 פחות 30");
        assertTrue(r.text, r.text.contains("70"));
        // בלי מספרים - לא סכום
        assertFalse(p.a.handle("סכום").text.startsWith("•"));
    }

    /** 21.12.2026: רשימת הוצאות ארוכה מפתק - כותרת בלי מספר, שורות ריקות, ופסיק בשם ("חשמל, מים 600"). */
    static final String LONG_LIST = "הוצאות\nשלוימי 550\nמוישי 580\nצהרון 130\nללי 1200\n\nמשכנתא 2100\nועד בית 244\nחשמל, מים 600\nעיתון 50\nטלפון 30\nביטוח חיים 40\nדירה 50\nביטוח לאומי 80\n \nמעשרות 930\nהשקעה 900";

    @Test public void longPastedList() {
        List<Calc.Item> it = Calc.items(LONG_LIST);
        assertEquals(14, it.size());
        assertEquals("שלוימי", it.get(0).label);
        assertEquals("חשמל, מים", it.get(6).label);
        for (String q : new String[]{"חשב לי את הסכום הכולל הבא:\n" + LONG_LIST, "תסכם לי:\n" + LONG_LIST, LONG_LIST}) {
            AssistantBase.Reply r = new CorpusEvalTest.Phone().a.handle(q);
            assertTrue(r.text, r.text.endsWith("סך הכל: 7,484"));
        }
        // אותה רשימה בשורה אחת (הדבקה לשדה של שורה אחת)
        AssistantBase.Reply r = new CorpusEvalTest.Phone().a.handle(LONG_LIST.replace('\n', ' '));
        assertTrue(r.text, r.text.endsWith("סך הכל: 7,484"));
        assertFalse(Calc.isAmountPairs("קו 5 לתחנה 2186"));
        assertFalse(Calc.isAmountList("שורה אחת 5"));
    }
}
