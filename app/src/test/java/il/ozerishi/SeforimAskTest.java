package il.ozerishi;

import org.junit.Test;

import static org.junit.Assert.*;

/** הבקשות לספרים שביומן 21-22.12.2026 קיבלו "לא הבנתי", וניסוחים קרובים. */
public class SeforimAskTest {
    private static void is(SeforimAsk.Kind k, String q, String t) {
        SeforimAsk.Req r = SeforimAsk.parse(t);
        assertNotNull(t, r);
        assertEquals(t, k, r.kind);
        assertEquals(t, q, r.q);
    }

    @Test public void list() {
        for (String t : new String[]{"תציג לי את רשימת הספרים", "רשימת הספרים", "הצג את רשימת הספרים", "אילו ספרים יש", "איזה ספרים יש לך",
                "אילו ספרים יש בטלפון", "מה יש באוצריא", "מה יש במאגר", "מה יש בתוך המאגר", "פתח את הספרים", "ספרי אוצריא", "הספרים שלי",
                "רשימה של כל הספרים", "כמה ספרים יש לי", "תראה לי את הספרים", "רשימת הספרים לפי נושא"}) {
            is(SeforimAsk.Kind.LIST, "", t);
        }
        is(SeforimAsk.Kind.LIST, "שמות", "אילו ספרים יש על שמות");
        is(SeforimAsk.Kind.LIST, "משנה", "רשימת הספרים של משנה");
    }

    @Test public void how() {
        for (String t : new String[]{"איך אני יכול לחפש בספרים", "איך מחפשים בספרים", "איך לחפש בספרים", "איך אפשר לחפש תוכן בספרים",
                "איך אני אמור לחפש בספרים", "איך פותחים ספר", "איך מחפשים באוצריא"}) {
            is(SeforimAsk.Kind.HOW, "", t);
        }
    }

    @Test public void search() {
        is(SeforimAsk.Kind.SEARCH, "מים אחרונים", "חפש בספרים מים אחרונים");
        is(SeforimAsk.Kind.SEARCH, "מים אחרונים", "תחפש לי באוצריא את מים אחרונים");
        is(SeforimAsk.Kind.SEARCH, "מים אחרונים", "חפש מים אחרונים בספרים");
        is(SeforimAsk.Kind.SEARCH, "שמע ישראל", "חיפוש בספרי הקודש שמע ישראל");
        is(SeforimAsk.Kind.SEARCH, "", "חפש בספרים");
    }

    @Test public void notBooks() {
        for (String t : new String[]{"הצג את רשימת הקניות", "רשימה חדשה", "חפש קובץ חוזה", "חפש בפתקים חשמלאי", "מה יש לי היום", "פתח את המצלמה",
                "איך מגיעים לחיפה", "תוסיף ספרים לרשימת הקניות", "תזכיר לי להחזיר את הספרים", "קרא את הפתק האחרון", "פתח את ספריית המוזיקה"}) {
            assertNull(t, SeforimAsk.parse(t));
        }
    }

    @Test public void place() {
        for (String t : new String[]{"יג", "ב א", "דף ב עמוד א", "פרק יג פסוק ב", "כג", "פרק ראשון", "12"}) assertTrue(t, SeforimAsk.isPlace(t));
        for (String t : new String[]{"", "פרק", "שלי", "לפני הבוקר", "דף הבית"}) assertFalse(t, SeforimAsk.isPlace(t));
    }

    @Test public void quote() {
        assertTrue(SeforimAsk.maybeQuote("מים אחרונים חובה"));
        assertTrue(SeforimAsk.maybeQuote("ואהבת לרעך כמוך"));
        for (String t : new String[]{"מים", "תתקשר לאמא בבקשה", "מתי יוצאת השבת", "חשב 5 ועוד 3", "איך קורא לו"}) assertFalse(t, SeforimAsk.maybeQuote(t));
    }
}
