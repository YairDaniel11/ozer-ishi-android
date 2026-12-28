package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** מחשבון בעברית מדוברת. הערכים הצפויים - חשבון פשוט. */
public class CalcTest {

    private static double value(String text) {
        Calc.Result r = Calc.eval(text);
        assertNotNull("not parsed: " + text, r);
        assertNull("unexpected error for " + text + ": " + r.error, r.error);
        return r.value;
    }

    @Test
    public void hebrewWords() {
        assertEquals(56, value("שבע כפול שמונה"), 1e-9);
        assertEquals(7, value("עשר פחות שלוש"), 1e-9);
        assertEquals(14, value("שתיים ועוד שלוש כפול ארבע"), 1e-9);
        assertEquals(100, value("עשרים וחמש כפול ארבע"), 1e-9);
        assertEquals(40, value("חצי מ 80"), 1e-9);
    }

    @Test
    public void shownExpression() {
        assertEquals("7 * 8", Calc.eval("שבע כפול שמונה").expr);
    }

    @Test
    public void percent() {
        assertEquals(36, value("15 אחוז מ240"), 1e-9);
        assertEquals(36, value("15 אחוז מ 240"), 1e-9);
        assertEquals(36, value("15% מ-240"), 1e-9);
    }

    @Test
    public void division() {
        assertEquals(30, value("90 לחלק לשלוש"), 1e-9);
        assertEquals(4, value("12 לחלק ל 3"), 1e-9);
        assertEquals(4, value("12 חלקי 3"), 1e-9);
        assertEquals(100.0 / 3, value("מאה לחלק לשלוש"), 1e-9);
        assertEquals("33.3333", Calc.format(value("מאה לחלק לשלוש")));
    }

    @Test
    public void symbolsAndPrecedence() {
        assertEquals(14, value("2+3*4"), 1e-9);
        assertEquals(20, value("(2+3)*4"), 1e-9);
        assertEquals(20, value("( 2 + 3 ) כפול 4"), 1e-9);
        assertEquals(7, value("10-3"), 1e-9);
        assertEquals(-3, value("2 - 5"), 1e-9);
        assertEquals(-2, value("מינוס 5 ועוד 3"), 1e-9);
        assertEquals(12, value("3×4"), 1e-9);
        assertEquals(2.5, value("5÷2"), 1e-9);
    }

    @Test
    public void divisionByZero() {
        Calc.Result r = Calc.eval("5 חלקי 0");
        assertNotNull(r);
        assertEquals("אי אפשר לחלק באפס.", r.error);
        Calc.Result r2 = Calc.eval("0/0");
        assertNotNull(r2);
        assertNotNull(r2.error);
    }

    @Test
    public void notArithmetic() {
        assertNull(Calc.eval("מה השעה"));
        assertNull(Calc.eval("7"));
        assertNull(Calc.eval("שבע"));
        assertNull(Calc.eval("תזכיר לי לקנות חלב"));
    }

    @Test
    public void format() {
        assertEquals("56", Calc.format(56));
        assertEquals("-2", Calc.format(-2));
        assertEquals("2.5", Calc.format(2.5));
        assertEquals("0.3333", Calc.format(1.0 / 3));
        assertEquals("0.1", Calc.format(0.1));
    }

    @Test public void powerAndRootPhrasings() {
        assertEquals(25.0, Calc.eval("חזקה ממספר 5").value, 1e-9);
        assertEquals(25.0, Calc.eval("חזקה מ5").value, 1e-9);
        assertEquals(25.0, Calc.eval("החזקה של 5").value, 1e-9);
        assertEquals(25.0, Calc.eval("חמש בחזקת שתיים").value, 1e-9);
        assertEquals(4.0, Calc.eval("שורש ממספר 16").value, 1e-9);
        assertEquals(4.0, Calc.eval("שורש של 16").value, 1e-9);
    }
}
