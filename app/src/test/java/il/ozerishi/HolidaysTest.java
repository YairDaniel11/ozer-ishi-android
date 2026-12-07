package il.ozerishi;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

/** חגים, צומות נדחים, ספירת העומר וראש חודש - מול hebcal (Israel). */
public class HolidaysTest {

    /** "שם|שנה עברית|תאריך לועזי של היום הראשון (אחרי דחייה)|נדחה?" מ-hebcal. */
    private static final String[] ROWS = {
            "ראש השנה|5761|2000-09-30|False",
            "ראש השנה|5768|2007-09-13|False",
            "ראש השנה|5775|2014-09-25|False",
            "ראש השנה|5782|2021-09-07|False",
            "ראש השנה|5789|2028-09-21|False",
            "ראש השנה|5796|2035-10-04|False",
            "ראש השנה|5803|2042-09-15|False",
            "ראש השנה|5810|2049-09-27|False",
            "ראש השנה|5817|2056-09-11|False",
            "צום גדליה|5761|2000-10-02|False",
            "צום גדליה|5768|2007-09-16|True",
            "צום גדליה|5775|2014-09-28|True",
            "צום גדליה|5778|2017-09-24|True",
            "צום גדליה|5782|2021-09-09|False",
            "צום גדליה|5785|2024-10-06|True",
            "צום גדליה|5789|2028-09-24|True",
            "צום גדליה|5792|2031-09-21|True",
            "צום גדליה|5795|2034-09-17|True",
            "צום גדליה|5796|2035-10-07|True",
            "צום גדליה|5798|2037-09-13|True",
            "צום גדליה|5799|2038-10-03|True",
            "צום גדליה|5803|2042-09-17|False",
            "צום גדליה|5810|2049-09-29|False",
            "צום גדליה|5817|2056-09-13|False",
            "יום כיפור|5761|2000-10-09|False",
            "יום כיפור|5768|2007-09-22|False",
            "יום כיפור|5775|2014-10-04|False",
            "יום כיפור|5782|2021-09-16|False",
            "יום כיפור|5789|2028-09-30|False",
            "יום כיפור|5796|2035-10-13|False",
            "יום כיפור|5803|2042-09-24|False",
            "יום כיפור|5810|2049-10-06|False",
            "יום כיפור|5817|2056-09-20|False",
            "סוכות|5761|2000-10-14|False",
            "סוכות|5768|2007-09-27|False",
            "סוכות|5775|2014-10-09|False",
            "סוכות|5782|2021-09-21|False",
            "סוכות|5789|2028-10-05|False",
            "סוכות|5796|2035-10-18|False",
            "סוכות|5803|2042-09-29|False",
            "סוכות|5810|2049-10-11|False",
            "סוכות|5817|2056-09-25|False",
            "שמחת תורה|5761|2000-10-21|False",
            "שמחת תורה|5768|2007-10-04|False",
            "שמחת תורה|5775|2014-10-16|False",
            "שמחת תורה|5782|2021-09-28|False",
            "שמחת תורה|5789|2028-10-12|False",
            "שמחת תורה|5796|2035-10-25|False",
            "שמחת תורה|5803|2042-10-06|False",
            "שמחת תורה|5810|2049-10-18|False",
            "שמחת תורה|5817|2056-10-02|False",
            "חנוכה|5761|2000-12-22|False",
            "חנוכה|5768|2007-12-05|False",
            "חנוכה|5775|2014-12-17|False",
            "חנוכה|5782|2021-11-29|False",
            "חנוכה|5789|2028-12-13|False",
            "חנוכה|5796|2035-12-26|False",
            "חנוכה|5803|2042-12-08|False",
            "חנוכה|5810|2049-12-20|False",
            "חנוכה|5817|2056-12-03|False",
            "עשרה בטבת|5761|2001-01-05|False",
            "עשרה בטבת|5768|2007-12-19|False",
            "עשרה בטבת|5775|2015-01-01|False",
            "עשרה בטבת|5782|2021-12-14|False",
            "עשרה בטבת|5789|2028-12-28|False",
            "עשרה בטבת|5796|2036-01-10|False",
            "עשרה בטבת|5803|2042-12-23|False",
            "עשרה בטבת|5810|2050-01-04|False",
            "עשרה בטבת|5817|2056-12-17|False",
            "ט\"ו בשבט|5761|2001-02-08|False",
            "ט\"ו בשבט|5768|2008-01-22|False",
            "ט\"ו בשבט|5775|2015-02-04|False",
            "ט\"ו בשבט|5782|2022-01-17|False",
            "ט\"ו בשבט|5789|2029-01-31|False",
            "ט\"ו בשבט|5796|2036-02-13|False",
            "ט\"ו בשבט|5803|2043-01-26|False",
            "ט\"ו בשבט|5810|2050-02-07|False",
            "ט\"ו בשבט|5817|2057-01-20|False",
            "תענית אסתר|5761|2001-03-08|False",
            "תענית אסתר|5768|2008-03-20|False",
            "תענית אסתר|5775|2015-03-04|False",
            "תענית אסתר|5777|2017-03-09|True",
            "תענית אסתר|5782|2022-03-16|False",
            "תענית אסתר|5784|2024-03-21|True",
            "תענית אסתר|5788|2028-03-09|True",
            "תענית אסתר|5789|2029-02-28|False",
            "תענית אסתר|5791|2031-03-06|True",
            "תענית אסתר|5794|2034-03-02|True",
            "תענית אסתר|5795|2035-03-22|True",
            "תענית אסתר|5796|2036-03-12|False",
            "תענית אסתר|5797|2037-02-26|True",
            "תענית אסתר|5798|2038-03-18|True",
            "תענית אסתר|5803|2043-03-25|False",
            "תענית אסתר|5810|2050-03-07|False",
            "תענית אסתר|5817|2057-03-19|False",
            "פורים|5761|2001-03-09|False",
            "פורים|5768|2008-03-21|False",
            "פורים|5775|2015-03-05|False",
            "פורים|5782|2022-03-17|False",
            "פורים|5789|2029-03-01|False",
            "פורים|5796|2036-03-13|False",
            "פורים|5803|2043-03-26|False",
            "פורים|5810|2050-03-08|False",
            "פורים|5817|2057-03-20|False",
            "שושן פורים|5761|2001-03-10|False",
            "שושן פורים|5768|2008-03-22|False",
            "שושן פורים|5775|2015-03-06|False",
            "שושן פורים|5782|2022-03-18|False",
            "שושן פורים|5789|2029-03-02|False",
            "שושן פורים|5796|2036-03-14|False",
            "שושן פורים|5803|2043-03-27|False",
            "שושן פורים|5810|2050-03-09|False",
            "שושן פורים|5817|2057-03-21|False",
            "פסח|5761|2001-04-08|False",
            "פסח|5768|2008-04-20|False",
            "פסח|5775|2015-04-04|False",
            "פסח|5782|2022-04-16|False",
            "פסח|5789|2029-03-31|False",
            "פסח|5796|2036-04-12|False",
            "פסח|5803|2043-04-25|False",
            "פסח|5810|2050-04-07|False",
            "פסח|5817|2057-04-19|False",
            "ל\"ג בעומר|5761|2001-05-11|False",
            "ל\"ג בעומר|5768|2008-05-23|False",
            "ל\"ג בעומר|5775|2015-05-07|False",
            "ל\"ג בעומר|5782|2022-05-19|False",
            "ל\"ג בעומר|5789|2029-05-03|False",
            "ל\"ג בעומר|5796|2036-05-15|False",
            "ל\"ג בעומר|5803|2043-05-28|False",
            "ל\"ג בעומר|5810|2050-05-10|False",
            "ל\"ג בעומר|5817|2057-05-22|False",
            "שבועות|5761|2001-05-28|False",
            "שבועות|5768|2008-06-09|False",
            "שבועות|5775|2015-05-24|False",
            "שבועות|5782|2022-06-05|False",
            "שבועות|5789|2029-05-20|False",
            "שבועות|5796|2036-06-01|False",
            "שבועות|5803|2043-06-14|False",
            "שבועות|5810|2050-05-27|False",
            "שבועות|5817|2057-06-08|False",
            "י\"ז בתמוז|5761|2001-07-08|False",
            "י\"ז בתמוז|5768|2008-07-20|False",
            "י\"ז בתמוז|5775|2015-07-05|True",
            "י\"ז בתמוז|5776|2016-07-24|True",
            "י\"ז בתמוז|5778|2018-07-01|True",
            "י\"ז בתמוז|5779|2019-07-21|True",
            "י\"ז בתמוז|5782|2022-07-17|True",
            "י\"ז בתמוז|5789|2029-07-01|True",
            "י\"ז בתמוז|5792|2032-06-27|True",
            "י\"ז בתמוז|5796|2036-07-13|True",
            "י\"ז בתמוז|5799|2039-07-10|True",
            "י\"ז בתמוז|5803|2043-07-26|True",
            "י\"ז בתמוז|5810|2050-07-07|False",
            "י\"ז בתמוז|5817|2057-07-19|False",
            "תשעה באב|5761|2001-07-29|False",
            "תשעה באב|5768|2008-08-10|False",
            "תשעה באב|5775|2015-07-26|True",
            "תשעה באב|5776|2016-08-14|True",
            "תשעה באב|5778|2018-07-22|True",
            "תשעה באב|5779|2019-08-11|True",
            "תשעה באב|5782|2022-08-07|True",
            "תשעה באב|5789|2029-07-22|True",
            "תשעה באב|5792|2032-07-18|True",
            "תשעה באב|5796|2036-08-03|True",
            "תשעה באב|5799|2039-07-31|True",
            "תשעה באב|5803|2043-08-16|True",
            "תשעה באב|5810|2050-07-28|False",
            "תשעה באב|5817|2057-08-09|False",
    };

    static long rd(String iso) {
        return ParashaTest.rd(iso);
    }

    static Holidays.Holiday byName(String name) {
        for (Holidays.Holiday h : Holidays.ALL) if (h.name.equals(name)) return h;
        throw new AssertionError("no holiday " + name);
    }

    @Test
    public void startDatesIncludingPostponedFasts() {
        int moved = 0;
        for (String row : ROWS) {
            String[] p = row.split("\\|");
            Holidays.Holiday h = byName(p[0]);
            assertEquals(row, rd(p[2]), Holidays.start(h, Integer.parseInt(p[1])));
            if (p[3].equals("True")) moved++;
        }
        assertEquals(38, moved);
    }

    @Test
    public void postponedFastWeekdays() {
        // RD % 7: 0 = ראשון, 4 = חמישי
        assertEquals(0, Holidays.start(byName("תשעה באב"), 5782) % 7);   // 7.8.2022, ט' באב בשבת
        assertEquals(rd("2022-08-07"), Holidays.start(byName("תשעה באב"), 5782));
        assertEquals(rd("2022-07-17"), Holidays.start(byName("י\"ז בתמוז"), 5782));
        assertEquals(rd("2024-10-06"), Holidays.start(byName("צום גדליה"), 5785));
        assertEquals(rd("2024-03-21"), Holidays.start(byName("תענית אסתר"), 5784));
        assertEquals(4, Holidays.start(byName("תענית אסתר"), 5784) % 7);
        // לא נדחה
        assertEquals(rd("2026-09-14"), Holidays.start(byName("צום גדליה"), 5787));
        assertEquals(rd("2026-07-23"), Holidays.start(byName("תשעה באב"), 5786));
    }

    @Test
    public void find() {
        assertEquals("פסח", Holidays.find("כמה ימים לפסח").name);
        assertEquals("שושן פורים", Holidays.find("מתי שושן פורים").name);
        assertEquals("יום כיפור", Holidays.find("מתי יום הכיפורים").name);
        assertEquals("ל\"ג בעומר", Holidays.find("מתי לג בעומר").name);
        assertNull(Holidays.find("מה השעה"));
    }

    @Test
    public void next() {
        long today = rd("2026-12-07"); // כ"ז בכסלו תשפ"ז, באמצע חנוכה
        assertEquals(rd("2026-12-05"), Holidays.next(byName("חנוכה"), today));
        assertEquals(rd("2027-04-22"), Holidays.next(byName("פסח"), today));
        assertEquals(rd("2027-10-02"), Holidays.next(byName("ראש השנה"), today));
        assertEquals(rd("2027-01-23"), Holidays.next(byName("ט\"ו בשבט"), today));
        // ביום השני של ראש השנה - עדיין החג הנוכחי
        assertEquals(rd("2026-09-12"), Holidays.next(byName("ראש השנה"), rd("2026-09-13")));
        // אחרי שפסח תשפ"ו הסתיים
        assertEquals(rd("2027-04-22"), Holidays.next(byName("פסח"), rd("2026-04-09")));
    }

    @Test
    public void omer() {
        // hebcal 2027: פסח 22.4, ל"ג בעומר 25.5, ערב שבועות 10.6, שבועות 11.6
        assertEquals(0, Holidays.omer(rd("2027-04-22")));
        assertEquals(1, Holidays.omer(rd("2027-04-23")));
        assertEquals(33, Holidays.omer(rd("2027-05-25")));
        assertEquals(49, Holidays.omer(rd("2027-06-10")));
        assertEquals(0, Holidays.omer(rd("2027-06-11")));
        assertEquals(33, Holidays.omer(rd("2026-05-05")));
        assertEquals(0, Holidays.omer(rd("2026-12-07")));
    }

    @Test
    public void omerText() {
        assertEquals("יום אחד לעומר", Holidays.omerText(1));
        assertEquals("6 ימים לעומר", Holidays.omerText(6));
        assertEquals("7 ימים לעומר, שהם שבוע אחד", Holidays.omerText(7));
        assertEquals("8 ימים לעומר, שהם שבוע אחד ויום אחד", Holidays.omerText(8));
        assertEquals("33 ימים לעומר, שהם 4 שבועות ו-5 ימים", Holidays.omerText(33));
        assertEquals("49 ימים לעומר, שהם 7 שבועות", Holidays.omerText(49));
    }

    @Test
    public void nextRoshChodesh() {
        // ראש חודש טבת תשפ"ז: ל' בכסלו + א' בטבת = 10-11.12.2026 (חנוכה מתחיל כ"ה בכסלו = 5.12)
        long[] tevet = {rd("2026-12-10"), 2, 5787, 4};
        assertArrayEquals(tevet, Holidays.nextRoshChodesh(rd("2026-12-07")));
        assertArrayEquals(tevet, Holidays.nextRoshChodesh(rd("2026-12-10")));
        assertArrayEquals(tevet, Holidays.nextRoshChodesh(rd("2026-12-11")));
        // ראש חודש שבט - יום אחד (טבת חסר): ט"ו בשבט 23.1.2027 -> א' בשבט 9.1.2027
        assertArrayEquals(new long[]{rd("2027-01-09"), 1, 5787, 5}, Holidays.nextRoshChodesh(rd("2026-12-20")));
        // באלול: מדלגים על תשרי (ראש השנה) לראש חודש חשוון תשפ"ח - ל' בתשרי = 31.10.2027
        assertArrayEquals(new long[]{rd("2027-10-31"), 2, 5788, 2}, Holidays.nextRoshChodesh(rd("2027-09-25")));
        assertNotNull(Holidays.nextRoshChodesh(rd("2030-01-01")));
    }
}
