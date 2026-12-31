package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** "תזכיר לי כל יום בשתיים לקחת ויטמנים" נשמר ל-02:00 (31.12.2026). */
public class RepeatHourTest {
    private static String said(String s) {
        AssistantBase.Reply r = new CorpusEvalTest.Phone().a.handle(s);
        return r.text.split("\\(הבאה")[0].trim().replace("\n", " | ");
    }

    @Test public void afternoonByDefault() {
        assertEquals("לקחת ויטמנים | כל יום ב-14:00 בצהריים", said("תזכיר לי כל יום בשתיים לקחת ויטמנים"));
        assertEquals("לקחת ויטמנים | כל יום ב-14:30 בצהריים", said("תזכיר לי כל יום בשתיים וחצי לקחת ויטמנים"));
        assertEquals("לקחת ויטמנים | כל יום ב-14:00 בצהריים", said("תזכיר לי כל יום ב-2 לקחת ויטמנים"));
        assertEquals("לקחת ויטמנים | כל יום ב-14:00 בצהריים", said("תזכיר לי לקחת ויטמנים כל יום בשתיים"));
        assertEquals("לקחת ויטמנים | כל יום ראשון ב-14:00 בצהריים", said("תזכיר לי כל יום ראשון בשתיים לקחת ויטמנים"));
        assertEquals("לאכול ארוחת ערב | כל יום ב-18:00 בערב", said("תזכיר לי כל יום בשש לאכול ארוחת ערב"));
    }

    @Test public void saidPartStays() {
        assertEquals("לקום | כל יום ב-05:00 בבוקר", said("תזכיר לי כל יום בחמש בבוקר לקום"));
        assertEquals("לקום | כל יום ב-05:00 בבוקר", said("תזכיר לי כל בוקר בחמש לקום"));
        assertEquals("לקחת כדור | כל יום ב-02:00 לפנות בוקר", said("תזכיר לי כל יום בשתיים בלילה לקחת כדור"));
        assertEquals("לקחת כדור | כל יום ב-14:00 בצהריים", said("תזכיר לי כל יום בשתיים בצהריים לקחת כדור"));
        assertEquals("לקחת כדור | כל יום ב-02:00 לפנות בוקר", said("תזכיר לי כל יום ב-02:00 לקחת כדור"));
    }

    @Test public void otherHoursStay() {
        assertEquals("לקחת כדור | כל יום ב-08:00 בבוקר", said("תזכיר לי כל יום בשמונה לקחת כדור"));
        assertEquals("לקחת כדור | כל יום ב-07:00 בבוקר", said("תזכיר לי כל יום בשבע לקחת כדור"));
        assertEquals("לקחת כדור | כל יום ב-12:00 בצהריים", said("תזכיר לי כל יום ב-12 לקחת כדור"));
        assertEquals("לקחת כדור | כל יום ב-20:00 בערב", said("תזכיר לי כל ערב בשמונה לקחת כדור"));
    }

    /** שעון מעורר חוזר: בלי הכלל של אחר הצהריים, והתשובה אומרת שעה מלאה. */
    @Test public void alarmSaysFullTime() {
        String s = said("תעיר אותי כל יום בחמש בבוקר");
        assertTrue(s, s.contains("ב-05:00 בבוקר"));
        System.out.println("alarm now: " + said("תעיר אותי כל יום בחמש"));
    }
}
