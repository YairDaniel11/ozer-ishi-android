package il.ozerishi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** טקסט בסוגריים מוקרא (יש מנועים שמדלגים עליו). */
public class SpeakerTextTest {
    @Test public void brackets() {
        assertEquals("מחפש מיקום, עד דקה וחצי; בחוץ - מהר יותר...", Speaker.unbracket("מחפש מיקום (עד דקה וחצי; בחוץ - מהר יותר)..."));
        assertEquals("שיר - אחרי הכל, קליפ רשמי,", Speaker.unbracket("שיר - אחרי הכל (קליפ רשמי)"));
        assertEquals("א, ב", Speaker.unbracket("(א) ב"));
        assertEquals("בלי סוגריים", Speaker.unbracket("בלי סוגריים"));
    }
}
