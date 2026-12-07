package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;

import org.junit.Test;

/** תאריך עברי מול hebcal: המרות, שנים מעוברות, אורכי שנים וחודשים, גימטריה. */
public class HebDateTest {

    /** "תאריך לועזי|שנה|חודש (מתשרי)|יום" - מתוך שדה hdate של hebcal, 2000-2060. */
    private static final String[] ROWS = {
            "2000-01-01|5760|4|23",
            "2000-03-04|5760|6|27",
            "2000-05-13|5760|9|8",
            "2000-07-15|5760|11|12",
            "2000-09-16|5760|13|16",
            "2000-12-09|5761|3|12",
            "2003-01-04|5763|5|1",
            "2003-03-08|5763|7|4",
            "2003-05-17|5763|9|15",
            "2003-07-19|5763|11|19",
            "2003-09-20|5763|13|23",
            "2003-12-13|5764|3|18",
            "2006-01-07|5766|4|7",
            "2006-03-11|5766|6|11",
            "2006-05-20|5766|8|22",
            "2006-07-22|5766|10|26",
            "2006-09-30|5767|1|8",
            "2006-12-16|5767|3|25",
            "2009-01-03|5769|4|7",
            "2009-03-07|5769|6|11",
            "2009-05-16|5769|8|22",
            "2009-07-18|5769|10|26",
            "2009-09-26|5770|1|8",
            "2009-12-12|5770|3|25",
            "2012-01-07|5772|4|12",
            "2012-03-10|5772|6|16",
            "2012-05-19|5772|8|27",
            "2012-07-21|5772|11|2",
            "2012-09-22|5773|1|6",
            "2012-12-01|5773|3|17",
            "2015-01-03|5775|4|12",
            "2015-03-07|5775|6|16",
            "2015-05-16|5775|8|27",
            "2015-07-18|5775|11|2",
            "2015-09-19|5776|1|6",
            "2015-11-28|5776|3|16",
            "2018-01-06|5778|4|19",
            "2018-03-10|5778|6|23",
            "2018-05-19|5778|9|5",
            "2018-07-21|5778|11|9",
            "2018-09-22|5779|1|13",
            "2018-12-01|5779|3|23",
            "2021-01-02|5781|4|18",
            "2021-03-06|5781|6|22",
            "2021-05-15|5781|9|4",
            "2021-07-17|5781|11|8",
            "2021-09-18|5782|1|12",
            "2021-11-27|5782|3|23",
            "2024-01-06|5784|4|25",
            "2024-03-09|5784|6|29",
            "2024-05-18|5784|9|10",
            "2024-07-20|5784|11|14",
            "2024-09-21|5784|13|18",
            "2024-12-07|5785|3|6",
            "2027-01-02|5787|4|23",
            "2027-03-06|5787|6|27",
            "2027-05-15|5787|9|8",
            "2027-07-17|5787|11|12",
            "2027-09-18|5787|13|16",
            "2027-12-11|5788|3|11",
            "2030-01-05|5790|5|1",
            "2030-03-09|5790|7|4",
            "2030-05-18|5790|9|15",
            "2030-07-20|5790|11|19",
            "2030-09-21|5790|13|23",
            "2030-12-14|5791|3|18",
            "2033-01-01|5793|5|1",
            "2033-03-05|5793|7|4",
            "2033-05-14|5793|9|15",
            "2033-07-16|5793|11|19",
            "2033-09-17|5793|13|23",
            "2033-12-10|5794|3|18",
            "2036-01-05|5796|4|5",
            "2036-03-08|5796|6|9",
            "2036-05-17|5796|8|20",
            "2036-07-19|5796|10|24",
            "2036-09-20|5796|12|28",
            "2036-11-29|5797|3|10",
            "2039-01-01|5799|4|5",
            "2039-03-05|5799|6|9",
            "2039-05-14|5799|8|20",
            "2039-07-16|5799|10|24",
            "2039-09-17|5799|12|28",
            "2039-11-26|5800|3|9",
            "2042-01-04|5802|4|12",
            "2042-03-08|5802|6|16",
            "2042-05-17|5802|8|27",
            "2042-07-19|5802|11|2",
            "2042-09-20|5803|1|6",
            "2042-11-29|5803|3|16",
            "2045-01-07|5805|4|18",
            "2045-03-11|5805|6|22",
            "2045-05-20|5805|9|4",
            "2045-07-22|5805|11|8",
            "2045-09-23|5806|1|12",
            "2045-12-02|5806|3|23",
            "2048-01-04|5808|4|18",
            "2048-03-07|5808|6|22",
            "2048-05-16|5808|9|4",
            "2048-07-18|5808|11|8",
            "2048-09-19|5809|1|12",
            "2048-11-28|5809|3|23",
            "2051-01-07|5811|4|23",
            "2051-03-11|5811|6|27",
            "2051-05-20|5811|9|9",
            "2051-07-22|5811|11|13",
            "2051-10-07|5812|2|1",
            "2051-12-09|5812|4|6",
            "2054-01-03|5814|4|23",
            "2054-03-07|5814|6|27",
            "2054-05-16|5814|9|8",
            "2054-07-18|5814|11|12",
            "2054-09-19|5814|13|16",
            "2054-12-12|5815|3|11",
            "2057-01-06|5817|5|1",
            "2057-03-10|5817|7|4",
            "2057-05-19|5817|9|15",
            "2057-07-21|5817|11|19",
            "2057-09-22|5817|13|23",
            "2057-12-15|5818|3|18",
            "2060-01-03|5820|5|1",
            "2060-03-06|5820|7|4",
            "2060-05-15|5820|9|15",
            "2060-07-17|5820|11|19",
            "2060-09-18|5820|13|23",
            "2060-12-11|5821|3|18",
    };

    static long rd(String iso) {
        return ParashaTest.rd(iso);
    }

    private static void assertHeb(HebDate h, int y, int m, int d) {
        assertEquals("year", y, h.year);
        assertEquals("month", m, h.month);
        assertEquals("day", d, h.day);
    }

    @Test
    public void roshHashana5787() {
        assertEquals(rd("2026-09-12"), HebDate.newYear(5787));
        assertHeb(HebDate.fromGregorian(2026, 9, 12), 5787, 1, 1);
        assertHeb(HebDate.fromGregorian(2026, 9, 11), 5786, 12, 29); // ערב ראש השנה, כ"ט באלול
        assertEquals(rd("2027-10-02"), HebDate.newYear(5788));
    }

    @Test
    public void hebcalTable() {
        assertEquals(126, ROWS.length);
        for (String row : ROWS) {
            String[] p = row.split("\\|");
            String[] g = p[0].split("-");
            int y = Integer.parseInt(p[1]), m = Integer.parseInt(p[2]), d = Integer.parseInt(p[3]);
            HebDate h = HebDate.fromGregorian(Integer.parseInt(g[0]), Integer.parseInt(g[1]), Integer.parseInt(g[2]));
            assertEquals(row, y * 10000 + m * 100 + d, h.year * 10000 + h.month * 100 + h.day);
            assertEquals(row, rd(p[0]), HebDate.rdOf(y, m, d));
            assertEquals(row, y, HebDate.yearOf(rd(p[0])));
        }
    }

    @Test
    public void toCalendarRoundTrip() {
        for (String row : ROWS) {
            String[] g = row.split("\\|")[0].split("-");
            Calendar c = HebDate.toCalendar(rd(row.split("\\|")[0]));
            assertEquals(row, Integer.parseInt(g[0]), c.get(Calendar.YEAR));
            assertEquals(row, Integer.parseInt(g[1]), c.get(Calendar.MONTH) + 1);
            assertEquals(row, Integer.parseInt(g[2]), c.get(Calendar.DAY_OF_MONTH));
            assertEquals(row, rd(row.split("\\|")[0]), HebDate.rdOf(c));
        }
    }

    @Test
    public void ofCalendarAndToString() {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(2026, Calendar.DECEMBER, 7);
        HebDate h = HebDate.of(c);
        assertHeb(h, 5787, 3, 27);
        assertTrue(h.leap);
        assertEquals("כסלו", h.monthName());
        assertEquals("כ\"ז בכסלו תשפ\"ז", h.toString());
    }

    @Test
    public void adarInLeapAndCommonYears() {
        // hebcal: פורים קטן 21.2.2027 (י"ד באדר א'), פורים 23.3.2027 (י"ד באדר ב'), פורים 3.3.2026
        HebDate a1 = HebDate.fromGregorian(2027, 2, 21);
        assertHeb(a1, 5787, 6, 14);
        assertEquals("אדר א'", a1.monthName());
        HebDate a2 = HebDate.fromGregorian(2027, 3, 23);
        assertHeb(a2, 5787, 7, 14);
        assertEquals("אדר ב'", a2.monthName());
        HebDate a = HebDate.fromGregorian(2026, 3, 3);
        assertHeb(a, 5786, 6, 14);
        assertEquals("אדר", a.monthName());
        assertHeb(HebDate.fromGregorian(2027, 4, 22), 5787, 8, 15); // פסח
        assertHeb(HebDate.fromGregorian(2026, 4, 2), 5786, 7, 15);
        assertEquals(8, HebDate.nisan(5787));
        assertEquals(7, HebDate.nisan(5786));
        assertEquals("ניסן", HebDate.monthName(5787, 8));
        assertEquals("ניסן", HebDate.monthName(5786, 7));
        assertEquals("אלול", HebDate.monthName(5787, 13));
    }

    @Test
    public void leapYears() {
        // מחזור 19 שנה: 3, 6, 8, 11, 14, 17, 19
        assertTrue(HebDate.isLeap(5782));
        assertTrue(HebDate.isLeap(5784));
        assertTrue(HebDate.isLeap(5787));
        assertTrue(HebDate.isLeap(5790));
        assertFalse(HebDate.isLeap(5783));
        assertFalse(HebDate.isLeap(5785));
        assertFalse(HebDate.isLeap(5786));
        assertFalse(HebDate.isLeap(5788));
    }

    @Test
    public void yearLengths() {
        // מראשי השנה של hebcal: 16.9.2023, 3.10.2024, 23.9.2025, 12.9.2026, 2.10.2027
        assertEquals(383, HebDate.daysInYear(5784));
        assertEquals(355, HebDate.daysInYear(5785));
        assertEquals(354, HebDate.daysInYear(5786));
        assertEquals(385, HebDate.daysInYear(5787));
        assertEquals(rd("2023-09-16"), HebDate.newYear(5784));
        assertEquals(rd("2024-10-03"), HebDate.newYear(5785));
        assertEquals(rd("2025-09-23"), HebDate.newYear(5786));
    }

    @Test
    public void monthLengths() {
        // 5787: שנה מעוברת שלמה (385)
        assertEquals(30, HebDate.daysInMonth(5787, 1));
        assertEquals(30, HebDate.daysInMonth(5787, 2));
        assertEquals(30, HebDate.daysInMonth(5787, 3));
        assertEquals(29, HebDate.daysInMonth(5787, 4));
        assertEquals(30, HebDate.daysInMonth(5787, 5));
        assertEquals(30, HebDate.daysInMonth(5787, 6));  // אדר א'
        assertEquals(29, HebDate.daysInMonth(5787, 7));  // אדר ב'
        assertEquals(30, HebDate.daysInMonth(5787, 8));  // ניסן
        assertEquals(29, HebDate.daysInMonth(5787, 9));  // אייר
        assertEquals(29, HebDate.daysInMonth(5787, 13)); // אלול
        // 5786: פשוטה כסדרה (354)
        assertEquals(29, HebDate.daysInMonth(5786, 2));
        assertEquals(30, HebDate.daysInMonth(5786, 3));
        assertEquals(29, HebDate.daysInMonth(5786, 6));  // אדר
        assertEquals(30, HebDate.daysInMonth(5786, 7));  // ניסן
        assertEquals(29, HebDate.daysInMonth(5786, 12)); // אלול
        // 5785: שלמה (355)
        assertEquals(30, HebDate.daysInMonth(5785, 2));
        assertEquals(30, HebDate.daysInMonth(5785, 3));
    }

    @Test
    public void monthsSumToYearLength() {
        for (int y = 5700; y <= 5900; y++) {
            int months = HebDate.isLeap(y) ? 13 : 12;
            int sum = 0;
            for (int m = 1; m <= months; m++) sum += HebDate.daysInMonth(y, m);
            assertEquals("year " + y, HebDate.daysInYear(y), sum);
            int len = HebDate.daysInYear(y);
            assertTrue("year " + y + " length " + len,
                    len == 353 || len == 354 || len == 355 || len == 383 || len == 384 || len == 385);
            assertEquals("year " + y, HebDate.isLeap(y), len > 360);
        }
    }

    @Test
    public void gematria() {
        assertEquals("ה'", HebDate.gematria(5));
        assertEquals("י'", HebDate.gematria(10));
        assertEquals("ט\"ו", HebDate.gematria(15));
        assertEquals("ט\"ז", HebDate.gematria(16));
        assertEquals("כ\"ז", HebDate.gematria(27));
        assertEquals("קי\"ט", HebDate.gematria(119));
        assertEquals("ר\"ע", HebDate.gematria(270));
        assertEquals("תשפ\"ז", HebDate.gematria(787));
        assertEquals("תשפ\"ו", HebDate.gematria(786));
        assertEquals("", HebDate.gematria(0));
    }
}
