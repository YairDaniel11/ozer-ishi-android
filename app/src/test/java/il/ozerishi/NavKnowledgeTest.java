package il.ozerishi;

import org.junit.*;

import java.util.Arrays;

import static org.junit.Assert.*;

/** ניווט באפליקציה שנבחרה, חיפוש במפה ושאלות ידע מקובצי ה-ZIM (17.12.2026). */
public class NavKnowledgeTest {
    @BeforeClass public static void up() throws Exception { CorpusEvalTest.phone(); }
    @AfterClass public static void down() { CorpusEvalTest.restore(); }

    private static Navigate.Ask nav(String t) { return Navigate.parse(AssistantBase.normalize(t)); }

    @Test public void navigationRequests() {
        assertEquals("חיפה", nav("נווט לחיפה").dest);
        assertEquals("באר שבע", nav("תיקח אותי לבאר שבע").dest);
        assertEquals("טבריה", nav("אפשר לנווט אל טבריה").dest);
        assertEquals("ירושלים", nav("ניווט מתל אביב לירושלים").dest);
        assertEquals("חיפה", nav("תנווט לחיפה דרך ואדי ערה").dest);
        assertEquals("אילת", nav("תעשה לי מסלול לאילת").dest);
        Navigate.Ask w = nav("נווט לכותל ברגל");
        assertEquals("כותל", w.dest);
        assertTrue(w.walk);
        assertTrue(nav("נווט לחיפה בתחבורה ציבורית").transit);
        assertTrue(nav("תנווט הביתה").home);
        Navigate.Ask waze = nav("תפתח וייז לבני ברק");
        assertEquals("com.waze", waze.app);
        assertEquals("בני ברק", waze.dest);
        assertEquals("net.osmand.plus", nav("נווט באוסמנד לצפת").app);
        assertEquals("צפת", nav("נווט באוסמנד לצפת").dest);
        assertTrue(nav("וייז הביתה").home);
        // לא ניווט
        assertNull(nav("תעבור לשיר הבא"));
        assertNull(nav("תתקשר לאבא"));
        assertNull(nav("מה השעה"));
        assertNull(nav("איפה אני"));
    }

    @Test public void mapSearch() {
        Navigate.Ask a = nav("חפש במפה בית כנסת");
        assertTrue(a.map);
        assertEquals("בית כנסת", a.dest);
        assertEquals("תחנת הדלק", nav("איפה תחנת הדלק הקרובה").dest);
        assertEquals("צפת", nav("הראה את צפת במפה").dest);
        assertEquals("מסעדה כשרה", nav("תמצא לי מסעדה כשרה באזור").dest);
    }

    @Test public void knowledgeQuestions() {
        Knowledge.Q q = Knowledge.parse("מה בירת צרפת");
        assertEquals("צרפת", q.topic);
        assertEquals("מדינת ישראל", Knowledge.parse("מתי קמה המדינה").topic);
        assertEquals("ישראל", Knowledge.parse("כמה תושבים יש בישראל").topic);
        assertEquals("הטלפון", Knowledge.parse("מי המציא את הטלפון").topic);
        assertNull(Knowledge.parse("איפה נמצא הטלפון שלי"));
        assertNull(Knowledge.parse("מה השעה"));
        // המשפט שעונה על השאלה
        String ans = Knowledge.answer(Arrays.asList(
                "צרפת היא מדינה במערב אירופה. היא גובלת בספרד ובבלגיה.",
                "בירתה של צרפת והעיר הגדולה בה היא פריז. שפתה הרשמית צרפתית."), q);
        assertEquals("בירתה של צרפת והעיר הגדולה בה היא פריז.", ans);
        ans = Knowledge.answer(Arrays.asList("הטלפון הוא מכשיר תקשורת. הוא הומצא בשנת 1876 על ידי אלכסנדר גרהאם בל."),
                Knowledge.parse("מי המציא את הטלפון"));
        assertEquals("הוא הומצא בשנת 1876 על ידי אלכסנדר גרהאם בל.", ans);
    }

    @Test public void assistantAnswers() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        // בלי קובצי ZIM: ההודעה שמסבירה איך להוסיף (ולא "לא הבנתי")
        assertTrue(p.a.handle("מה בירת צרפת").text.startsWith("לא מצאתי בטלפון קובצי אנציקלופדיה"));
        // בלי אפליקציית ניווט (בבדיקה אין אף אחת): אומרים את זה
        AssistantBase.Reply r = p.a.handle("נווט לחיפה");
        assertEquals("ניווט", r.title);
        assertTrue(r.actions.isEmpty());
        // אחרי ניווט: "בעצם לירושלים" ממשיך את הניווט
        assertEquals("ניווט", p.a.handle("בעצם לירושלים").title);
        AssistantBase.Reply h = p.a.handle("כתובת הבית שלי היא הרצל 10 חולון");
        assertTrue(h.text.startsWith("כתובת הבית: הרצל 10 חולון"));
        assertEquals("הרצל 10 חולון", Prefs.homeAddress(p.ctx));
    }
}
