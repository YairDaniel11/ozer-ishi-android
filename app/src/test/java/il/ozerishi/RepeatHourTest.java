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

    private static String alarm(String s, int hour, int minute) {
        java.util.Calendar now = java.util.Calendar.getInstance();
        now.set(2026, java.util.Calendar.DECEMBER, 31, hour, minute, 30);
        String[] rest = {s};
        java.util.List<Integer> days = AssistantPeople.alarmDays(s, rest);
        HebNum.When w = AssistantPeople.alarmTime(s, days == null ? s : rest[0], now);
        assertTrue(s, w.at.after(now) && w.at.getTimeInMillis() - now.getTimeInMillis() <= 24 * 3600 * 1000L);
        return new java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(w.at.getTime());
    }

    /** בלי חלק יום: השעה הקרובה, כמו שהמשתמש ביקש ב-31.12.2026. */
    @Test public void alarmTakesTheNearestHour() {
        String d = "כל יום בחמש";
        assertEquals("05:00", alarm(d, 0, 10));
        assertEquals("05:00", alarm(d, 4, 59));
        assertEquals("17:00", alarm(d, 5, 1));
        assertEquals("17:00", alarm(d, 16, 59));
        assertEquals("05:00", alarm(d, 17, 1));
        assertEquals("05:00", alarm(d, 23, 0));
        assertEquals("19:30", alarm("כל יום בשבע וחצי", 12, 0));
        assertEquals("07:30", alarm("כל יום בשבע וחצי", 20, 0));
        assertEquals("22:00", alarm("בעשר כל יום", 11, 0));
        assertEquals("10:00", alarm("בעשר כל יום", 23, 0));
    }

    @Test public void alarmKeepsTheSaidPart() {
        for (int h : new int[]{1, 9, 18, 23}) {
            for (String s : new String[]{"כל יום בחמש בבוקר", "כל בוקר בחמש", "כל יום ב-05:00", "כל יום בחמש לפנות בוקר"}) assertEquals(s, "05:00", alarm(s, h, 0));
            for (String s : new String[]{"כל יום בחמש אחר הצהריים", "כל יום ב-17:00"}) assertEquals(s, "17:00", alarm(s, h, 0));
            for (String s : new String[]{"כל יום בשבע בערב", "כל ערב בשבע"}) assertEquals(s, "19:00", alarm(s, h, 0));
            assertEquals("02:00", alarm("כל לילה בשתיים", h, 0));
        }
    }

    /** שעון מעורר חוזר: התשובה אומרת שעה מלאה. */
    @Test public void alarmSaysFullTime() {
        String s = said("תעיר אותי כל יום בחמש בבוקר");
        assertTrue(s, s.contains("ב-05:00 בבוקר"));
    }
}
