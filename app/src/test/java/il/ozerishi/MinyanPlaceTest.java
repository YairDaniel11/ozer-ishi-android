package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class MinyanPlaceTest {
    @Test public void city() {
        assertEquals("בני ברק", Minyanim.place("מה המניין הקרוב בבני ברק"));
        assertEquals("ירושלים", Minyanim.place("מתי מנחה בירושלים"));
        assertEquals("ביתר עילית", Minyanim.place("מניין ערבית הקרוב בביתר עילית"));
        assertEquals("ירושלים", Minyanim.place("מתי המניין הבא בירושלים היום"));
    }

    @Test public void address() {
        assertEquals("רבי עקיבא 100 בני ברק", Minyanim.place("איפה יש מניין מנחה ליד רבי עקיבא 100 בני ברק"));
        assertEquals("רבי עקיבא בני ברק", Minyanim.place("מניין קרוב ברחוב רבי עקיבא בני ברק"));
        assertEquals("רמות", Minyanim.place("מה המניין לשחרית בשכונת רמות"));
        assertEquals("הכותל", Minyanim.place("מניין קרוב להכותל"));
    }

    @Test public void noPlace() {
        assertNull(Minyanim.place("מה המניין הקרוב"));
        assertNull(Minyanim.place("מתי מנחה היום"));
        assertNull(Minyanim.place("מתי מנחה מחר בבוקר"));
        assertNull(Minyanim.place("מניין שחרית בשעה שמונה"));
        assertNull(Minyanim.place("מה המניין הקרוב בבית"));
        assertNull(Minyanim.place("מתי ערבית בבית הכנסת"));
        assertNull(Minyanim.place("מתי המניין למחר"));
        assertNull(Minyanim.place("מניין בנוסח ספרד"));
        assertNull(Minyanim.place("מה השעה"));
    }
}
