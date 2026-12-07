package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;

import org.junit.Test;

/** המרת יחידות - גם בכתיבים שהמזהה הקולי מוציא. */
public class UnitsTest {

    private static String result(String q) {
        String[] r = Units.convert(q);
        assertNotNull(q, r);
        return r[2];
    }

    @Test
    public void fahrenheitAsWritten() {
        assertEquals("-1.11", result("כמה זה 30 מעלות פרנהייט בצלזיוס"));
    }

    @Test
    public void recognizerSpellings() {
        // מהיומן במכשיר: "שלושים מעלות פרנייט בצלזיס", "כמה זה 30 מעלות פרנייט בצל זיוס"
        assertEquals("-1.11", result("שלושים מעלות פרנייט בצלזיס"));
        assertEquals("-1.11", result("כמה זה 30 מעלות פרנייט בצל זיוס"));
    }

    @Test
    public void miles() {
        assertEquals("8.05", result("כמה זה 5 מייל בקילומטרים"));
    }
}
