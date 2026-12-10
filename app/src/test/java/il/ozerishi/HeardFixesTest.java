package il.ozerishi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** טעויות שמיעה קבועות בתחילת בקשה (מיומן המכשיר, 10.12.2026) - ושבקשות אמיתיות לא משתנות. */
public class HeardFixesTest {

    private static String n(String s) { return AssistantBase.normalize(s); }

    @Test public void deleteMisheard() {
        assertEquals("מחק טיימר", n("מרחק טיימר"));
        assertEquals("מחק טיימר", n("מרחק, טיימר"));
        assertEquals("מחק טיימר", n("מחאג טיימר"));
        assertEquals("מחק את כל הז'עונים", n("מרחק את כל הז'עונים"));
        assertEquals("מחק את כל השעונים", n("מיחק את כל השעונים"));
    }

    @Test public void otherFixes() {
        assertEquals("הוסף לפתק האחרון גבינה", n("אוסף לפתק האחרון גבינה"));
        assertEquals("רשום פתק לקנות חל", n("שם פתק לקנות חל"));
        assertEquals("שעון מעורר לשש רק בימי ראשון לשלישי", n("שעון מורר לשש, רק פעמי ראשון לשלישי"));
        assertEquals("עזרה", n("עזרא"));
    }

    @Test public void alarmPhrasings() {
        assertEquals("תעיר אותי עוד עשר דקות", n("תעשה לי שעון מעורר עוד עשר דקות"));
        assertEquals("תעיר אותי לשש", n("תקבע לי שעון לשש"));
        assertEquals("תעיר אותי בשש וחצי", n("קבע שעון מעורר בשש וחצי"));
        assertEquals("שעון מעורר לשש", n("שעון מעורר לשש"));
    }

    @Test public void spelledName() {
        assertEquals("אדז", AssistantBase.spelled("אלף ד' ז'"));
        assertEquals("אבג", AssistantBase.spelled("א ב ג"));
        assertEquals("משה כהן", AssistantBase.spelled("משה כהן"));
        assertEquals("אבא", AssistantBase.spelled("אבא"));
    }

    @Test public void realRequestsUntouched() {
        assertEquals("מה המרחק לירושלים", n("מה המרחק לירושלים"));
        assertEquals("מרחק לירושלים", n("מרחק לירושלים"));
        assertEquals("מי היה עזרא הסופר", n("מי היה עזרא הסופר"));
        assertEquals("שם של השיר", n("שם של השיר"));
    }
}
