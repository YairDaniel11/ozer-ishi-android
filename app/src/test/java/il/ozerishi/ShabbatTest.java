package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.TimeZone;

import org.junit.Test;

/**
 * מצב שבת: ימי מנוחה (שבת ויום טוב בארץ ישראל) וחישוב הרצף הקרוב - השתקה בהדלקת נרות, החזרה בצאת הכוכבים.
 * התאריכים נבדקו מול הלוח: שבועות תשפ"ז ביום שישי 11.6.2027, ראש השנה תשפ"ח בשבת-ראשון 2-3.10.2027,
 * פסח תשפ"ז ביום חמישי 22.4.2027, יום כיפור תשפ"ח ביום שני 11.10.2027.
 */
public class ShabbatTest {

    private static final TimeZone TZ = TimeZone.getTimeZone("Asia/Jerusalem");
    private static final Zmanim.City CITY = Zmanim.CITIES[0]; // בני ברק
    private static final int CANDLES = 20;

    static long rd(int y, int m, int d) {
        return HebDate.fixedFromGregorian(y, m, d);
    }

    static Calendar day(int y, int m, int d) {
        Calendar c = Calendar.getInstance(TZ);
        c.clear();
        c.set(y, m - 1, d);
        return c;
    }

    static long time(int y, int m, int d, int minutes) {
        Calendar c = day(y, m, d);
        c.set(Calendar.HOUR_OF_DAY, minutes / 60);
        c.set(Calendar.MINUTE, minutes % 60);
        return c.getTimeInMillis();
    }

    /** הדלקת נרות ביום הנתון (שקיעה פחות 20 דקות). */
    static long candle(int y, int m, int d) {
        int[] z = Zmanim.of(day(y, m, d), CITY);
        assertNotNull(z);
        return time(y, m, d, z[Zmanim.SHKIA] - CANDLES);
    }

    /** צאת הכוכבים ביום הנתון. */
    static long tzeit(int y, int m, int d) {
        int[] z = Zmanim.of(day(y, m, d), CITY);
        assertNotNull(z);
        return time(y, m, d, z[Zmanim.TZEIT]);
    }

    static Shabbat.Span span(long now, int before) {
        Shabbat.Span s = Shabbat.next(now, CITY, CANDLES, before, TZ);
        assertNotNull(s);
        return s;
    }

    @Test
    public void restDays() {
        assertTrue(Shabbat.restDay(rd(2026, 12, 12)));   // שבת
        assertFalse(Shabbat.restDay(rd(2026, 12, 11)));  // שישי
        assertTrue(Shabbat.restDay(rd(2027, 6, 11)));    // שבועות (שישי)
        assertTrue(Shabbat.restDay(rd(2027, 4, 22)));    // פסח ראשון (חמישי)
        assertFalse(Shabbat.restDay(rd(2027, 4, 23)));   // חול המועד (שישי)
        assertTrue(Shabbat.restDay(rd(2027, 4, 28)));    // שביעי של פסח (רביעי)
        assertTrue(Shabbat.restDay(rd(2027, 10, 3)));    // ראש השנה ב' (ראשון)
        assertTrue(Shabbat.restDay(rd(2027, 10, 11)));   // יום כיפור (שני)
        assertFalse(Shabbat.restDay(rd(2027, 10, 17)));  // סוכות ב' - חול המועד בארץ ישראל
        assertFalse(Shabbat.restDay(rd(2026, 12, 9)));   // רביעי רגיל
    }

    @Test
    public void regularShabbat() {
        Shabbat.Span s = span(time(2026, 12, 9, 12 * 60), 0);
        assertEquals(candle(2026, 12, 11), s.start);
        assertEquals(candle(2026, 12, 11), s.candle);
        assertEquals(tzeit(2026, 12, 12), s.end);
        assertEquals(rd(2026, 12, 12), s.firstRd);
        assertEquals(rd(2026, 12, 12), s.lastRd);
        assertEquals("השבת הקרובה", Shabbat.label(s));
    }

    @Test
    public void minutesBefore() {
        Shabbat.Span s = span(time(2026, 12, 9, 12 * 60), 30);
        assertEquals(candle(2026, 12, 11) - 30 * 60000L, s.start);
        assertEquals(candle(2026, 12, 11), s.candle);
        assertEquals(tzeit(2026, 12, 12), s.end);
    }

    @Test
    public void insideShabbatKeepsCurrentSpan() {
        Shabbat.Span s = span(time(2026, 12, 12, 10 * 60), 0);
        assertEquals(candle(2026, 12, 11), s.start);
        assertEquals(tzeit(2026, 12, 12), s.end);
    }

    @Test
    public void afterNightfallMovesToNextWeek() {
        Shabbat.Span s = span(tzeit(2026, 12, 12) + 60000L, 0);
        assertEquals(candle(2026, 12, 18), s.start);
        assertEquals(tzeit(2026, 12, 19), s.end);
    }

    @Test
    public void yomTovOnFridayJoinsShabbat() {
        // שבועות ביום שישי: מערב שבועות (חמישי) ועד צאת השבת - בלי החזרה ביניהם
        Shabbat.Span s = span(time(2027, 6, 9, 12 * 60), 0);
        assertEquals(candle(2027, 6, 10), s.start);
        assertEquals(tzeit(2027, 6, 12), s.end);
        assertEquals("השבת והחג הקרובים", Shabbat.label(s));
        // גם מתוך החג עצמו - אותו רצף
        assertEquals(tzeit(2027, 6, 12), span(time(2027, 6, 11, 22 * 60), 0).end);
    }

    @Test
    public void shabbatFollowedByRoshHashana() {
        // ראש השנה בשבת וראשון: מערב שבת ועד צאת יום ראשון
        Shabbat.Span s = span(time(2027, 9, 29, 12 * 60), 0);
        assertEquals(candle(2027, 10, 1), s.start);
        assertEquals(tzeit(2027, 10, 3), s.end);
    }

    @Test
    public void midweekYomTovThenShabbat() {
        // פסח ראשון ביום חמישי - רצף נפרד; שישי חול המועד; השבת שאחריו - רצף משלה
        Shabbat.Span p = span(time(2027, 4, 20, 12 * 60), 0);
        assertEquals(candle(2027, 4, 21), p.start);
        assertEquals(tzeit(2027, 4, 22), p.end);
        assertEquals("החג הקרוב", Shabbat.label(p));
        Shabbat.Span s = span(tzeit(2027, 4, 22) + 60000L, 0);
        assertEquals(candle(2027, 4, 23), s.start);
        assertEquals(tzeit(2027, 4, 24), s.end);
    }

    @Test
    public void yomKippur() {
        Shabbat.Span s = span(time(2027, 10, 10, 8 * 60), 0);
        assertEquals(candle(2027, 10, 10), s.start);
        assertEquals(tzeit(2027, 10, 11), s.end);
    }

    @Test
    public void startBeforeEnd() {
        long now = time(2026, 12, 9, 0);
        for (int i = 0; i < 60; i++) {
            Shabbat.Span s = span(now, 10);
            assertTrue(s.start < s.candle);
            assertTrue(s.candle < s.end);
            assertTrue(s.end > now);
            now = s.end + 1000;
        }
    }
}
