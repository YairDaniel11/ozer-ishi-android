package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.TimeZone;

import org.junit.Test;

/**
 * זמני היום מול hebcal (גובה פני הים, Asia/Jerusalem), ירושלים-מרכז ובני ברק, ארבעה תאריכים (חורף/קיץ).
 * סבולת: דקה אחת (hebcal מעגל לדקות).
 */
public class ZmanimTest {

    private static final int SKIP = -1;

    /** דקות מחצות לפי סדר Zmanim.NAMES; ALOT72 לא קיים ב-hebcal (נבדק בנפרד). */
    private static final Object[][] CASES = {
            {"ירושלים - מרכז העיר", 2026, 12, 7, new int[]{309, SKIP, 386, 502, 538, 565, 589, 690, 716, 868, 932, 995, 1035, 1067}},
            {"ירושלים - מרכז העיר", 2027, 3, 20, new int[]{271, SKIP, 344, 489, 525, 562, 586, 707, 737, 919, 995, 1070, 1106, 1142}},
            {"ירושלים - מרכז העיר", 2027, 6, 21, new int[]{246, SKIP, 334, 512, 548, 595, 619, 761, 796, 1010, 1099, 1188, 1230, 1260}},
            {"ירושלים - מרכז העיר", 2027, 9, 22, new int[]{315, SKIP, 387, 533, 569, 606, 630, 752, 782, 964, 1040, 1116, 1153, 1188}},
            {"בני ברק", 2026, 12, 7, new int[]{310, SKIP, 388, 504, 540, 567, 591, 692, 717, 869, 933, 996, 1036, 1068}},
            {"בני ברק", 2027, 3, 20, new int[]{273, SKIP, 345, 491, 527, 563, 587, 708, 739, 920, 996, 1072, 1108, 1144}},
            {"בני ברק", 2027, 6, 21, new int[]{247, SKIP, 335, 513, 549, 596, 620, 762, 798, 1012, 1101, 1190, 1233, 1262}},
            {"בני ברק", 2027, 9, 22, new int[]{316, SKIP, 389, 535, 571, 608, 632, 753, 784, 966, 1042, 1118, 1154, 1190}},
    };

    static Calendar day(int y, int m, int d) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("Asia/Jerusalem"));
        c.clear();
        c.set(y, m - 1, d);
        return c;
    }

    static Zmanim.City city(String name) {
        for (Zmanim.City c : Zmanim.CITIES) if (c.name.equals(name)) return c;
        throw new AssertionError("no city " + name);
    }

    @Test
    public void matchesHebcal() {
        for (Object[] k : CASES) {
            Zmanim.City c = city((String) k[0]);
            Calendar d = day((Integer) k[1], (Integer) k[2], (Integer) k[3]);
            int[] exp = (int[]) k[4];
            int[] got = Zmanim.of(d, c);
            assertNotNull(got);
            assertEquals(Zmanim.NAMES.length, got.length);
            for (int i = 0; i < exp.length; i++) {
                if (exp[i] == SKIP) continue;
                String msg = k[0] + " " + k[1] + "-" + k[2] + "-" + k[3] + " " + Zmanim.NAMES[i]
                        + " expected " + Zmanim.hm(exp[i]) + " got " + Zmanim.hm(got[i]);
                assertTrue(msg, Math.abs(got[i] - exp[i]) <= 1);
            }
            assertEquals(got[Zmanim.NETZ] - 72, got[Zmanim.ALOT72]);
            assertEquals(got[Zmanim.SHKIA] + 72, got[Zmanim.TZEIT_RT]);
        }
    }

    @Test
    public void sunTimesComputeMatchesZmanim() {
        for (Object[] k : CASES) {
            Zmanim.City c = city((String) k[0]);
            Calendar d = day((Integer) k[1], (Integer) k[2], (Integer) k[3]);
            SunTimes.Result r = SunTimes.compute(c.lat, c.lon, d);
            assertTrue(r.valid);
            int[] z = Zmanim.of(d, c);
            assertEquals(z[Zmanim.NETZ], r.sunriseMinutes);
            assertEquals(z[Zmanim.SHKIA], r.sunsetMinutes);
            int[] exp = (int[]) k[4];
            assertTrue(Math.abs(r.sunriseMinutes - exp[Zmanim.NETZ]) <= 1);
            assertTrue(Math.abs(r.sunsetMinutes - exp[Zmanim.SHKIA]) <= 1);
        }
    }

    @Test
    public void polarDayIsInvalid() {
        assertFalse(SunTimes.compute(80.0, 0.0, day(2027, 6, 21)).valid);
        assertFalse(SunTimes.computeZmanim(80.0, 0.0, day(2027, 6, 21)).valid);
    }

    @Test
    public void indexConstantsMatchNames() {
        assertEquals(14, Zmanim.NAMES.length);
        assertTrue(Zmanim.NAMES[Zmanim.ALOT].startsWith("עלות השחר (16.1"));
        assertEquals("עלות השחר (72 דקות)", Zmanim.NAMES[Zmanim.ALOT72]);
        assertEquals("הנץ החמה", Zmanim.NAMES[Zmanim.NETZ]);
        assertEquals("סוף זמן ק\"ש - מג\"א", Zmanim.NAMES[Zmanim.SHMA_MGA]);
        assertEquals("סוף זמן ק\"ש - גר\"א", Zmanim.NAMES[Zmanim.SHMA]);
        assertEquals("סוף זמן תפילה - מג\"א", Zmanim.NAMES[Zmanim.TFILA_MGA]);
        assertEquals("סוף זמן תפילה - גר\"א", Zmanim.NAMES[Zmanim.TFILA]);
        assertEquals("חצות היום", Zmanim.NAMES[Zmanim.CHATZOT]);
        assertEquals("מנחה גדולה", Zmanim.NAMES[Zmanim.MINCHA_G]);
        assertEquals("מנחה קטנה", Zmanim.NAMES[Zmanim.MINCHA_K]);
        assertEquals("פלג המנחה", Zmanim.NAMES[Zmanim.PLAG]);
        assertEquals("שקיעת החמה", Zmanim.NAMES[Zmanim.SHKIA]);
        assertTrue(Zmanim.NAMES[Zmanim.TZEIT].startsWith("צאת הכוכבים (8.5"));
        assertTrue(Zmanim.NAMES[Zmanim.TZEIT_RT].startsWith("צאת הכוכבים - ר\"ת"));
    }

    @Test
    public void helpers() {
        assertEquals("6:26", Zmanim.hm(386));
        assertEquals("0:05", Zmanim.hm(5));
        assertEquals("23:59", Zmanim.hm(-1));
        assertEquals(40, Zmanim.candleMinutes(city("ירושלים - מרכז העיר"), 0));
        assertEquals(20, Zmanim.candleMinutes(city("בני ברק"), 0));
        assertEquals(30, Zmanim.candleMinutes(city("חיפה"), 0));
        assertEquals(18, Zmanim.candleMinutes(city("בני ברק"), 1));
        assertEquals(40, Zmanim.candleMinutes(city("בני ברק"), 4));
        assertEquals(Zmanim.CITIES[0], Zmanim.city(-5));
        assertEquals(Zmanim.CITIES[0], Zmanim.city(999));
        assertEquals(Zmanim.CITIES.length, Zmanim.cityNames().length);
    }
}
