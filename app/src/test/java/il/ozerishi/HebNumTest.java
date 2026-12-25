package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import java.util.Calendar;

import org.junit.Test;

/** מספרים, משכי זמן וזמנים בעברית מדוברת. "עכשיו" קבוע: יום שני 7.12.2026 10:00. */
public class HebNumTest {

    private static Calendar at(int y, int m, int d, int h, int min) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d, h, min, 0);
        return c;
    }

    private static Calendar now() {
        return at(2026, 12, 7, 10, 0);
    }

    private static void assertTime(Calendar exp, HebNum.When w) {
        assertNotNull(w);
        assertEquals(exp.get(Calendar.YEAR), w.at.get(Calendar.YEAR));
        assertEquals(exp.get(Calendar.MONTH), w.at.get(Calendar.MONTH));
        assertEquals(exp.get(Calendar.DAY_OF_MONTH), w.at.get(Calendar.DAY_OF_MONTH));
        assertEquals(exp.get(Calendar.HOUR_OF_DAY), w.at.get(Calendar.HOUR_OF_DAY));
        assertEquals(exp.get(Calendar.MINUTE), w.at.get(Calendar.MINUTE));
    }

    // ---------- parse ----------

    @Test
    public void parseNumbers() {
        HebNum.Num n = HebNum.parse(new String[]{"עשרים", "ושלוש"}, 0);
        assertEquals(23, n.value);
        assertEquals(2, n.words);
        n = HebNum.parse(new String[]{"אחת", "עשרה"}, 0);
        assertEquals(11, n.value);
        assertEquals(2, n.words);
        n = HebNum.parse(new String[]{"מאה"}, 0);
        assertEquals(100, n.value);
        n = HebNum.parse(new String[]{"שמונה", "בבוקר"}, 0);
        assertEquals(8, n.value);
        assertEquals(1, n.words);
        n = HebNum.parse(new String[]{"x", "240"}, 1);
        assertEquals(240, n.value);
        assertNull(HebNum.parse(new String[]{"שלום"}, 0));
        assertNull(HebNum.parse(new String[]{"שבע"}, 1));
    }

    // ---------- duration ----------

    private static int dur(String text, int expectUsed) {
        int[] used = {0};
        int m = HebNum.duration(text.split(" "), 0, used);
        if (expectUsed >= 0) assertEquals(text, expectUsed, used[0]);
        return m;
    }

    /** "תעיר אותי עוד שעה ועשרים דקות" נקבע לשעה (25.12.2026): כל צירוף של משכים. */
    @Test
    public void compoundDuration() {
        Object[][] l = {
                {"שעה ועשרים דקות", 80, 3}, {"שעה ו-20 דקות", 80, 3}, {"שעה ו 20 דקות", 80, 4}, {"שעה עשרים דקות", 80, 3}, {"שעה 20 דקות", 80, 3}, {"שעה ועשרים", 80, 2},
                {"שעה ועשרים וחמש דקות", 85, 4}, {"שעה וחמש דקות", 65, 3}, {"שעה ודקה", 61, 2}, {"שעתיים ורבע", 135, 2}, {"שעתיים וחצי", 150, 2}, {"שעתיים ועשר דקות", 130, 3},
                {"שלוש שעות וארבעים דקות", 220, 4}, {"3 שעות ו-40 דקות", 220, 4}, {"שעה ורבע שעה", 75, 3}, {"שעה וחצי שעה", 90, 3}, {"שעה ועוד עשר דקות", 70, 4}, {"שעה פחות עשר דקות", 50, 4},
                {"שעה פחות רבע", 45, 3}, {"שעתיים פחות רבע", 105, 3}, {"שלושת רבעי שעה", 45, 3}, {"שליש שעה", 20, 2}, {"יום וחצי", 36 * 60, 2}, {"יום ושלוש שעות", 27 * 60, 3}, {"יומיים ושעה", 49 * 60, 2},
                {"שעה אחת", 60, 2}, {"שעה אחת ועשר דקות", 70, 4}, {"שעה ועשרים להוציא", 80, 2},
                // לא מצטרף: זה כבר מה לעשות
                {"שעה ולקנות חלב", 60, 1}, {"שעה ושני חברים", 60, 1}, {"שעה לקנות", 60, 1}, {"שעה וחמישה בקבוקים", 60, 1}, {"עשר דקות ועשרים ביצים", 10, 2}, {"שעה עשרים ביצים", 60, 1},
        };
        StringBuilder bad = new StringBuilder();
        for (Object[] x : l) {
            int[] used = {0};
            int m = HebNum.duration(((String) x[0]).split(" "), 0, used);
            if (m != (Integer) x[1] || used[0] != (Integer) x[2]) bad.append("\n").append(x[0]).append(" -> ").append(m).append("/").append(used[0]);
        }
        assertEquals("", bad.toString());
        Object[][] sec = {{"דקה וחצי", 90}, {"חצי דקה", 30}, {"30 שניות", 30}, {"שתי דקות ועשר שניות", 130}, {"דקה ועשרים שניות", 80}, {"שעה ועשרים דקות", 4800}, {"חמש דקות", 300}};
        for (Object[] x : sec) assertEquals((String) x[0], x[1], (Object) HebNum.seconds(((String) x[0]).split(" "), 0, new int[]{0}));
        assertEquals("שעה ו-20 דקות", HebNum.lengthText(4800));
        assertEquals("דקה אחת ו-30 שניות", HebNum.lengthText(90));
        assertEquals("שעתיים", HebNum.lengthText(7200));
    }

    @Test
    public void duration() {
        assertEquals(15, dur("רבע שעה", 2));
        assertEquals(30, dur("חצי שעה", 2));
        assertEquals(60, dur("שעה", 1));
        assertEquals(90, dur("שעה וחצי", 2));
        assertEquals(75, dur("שעה ורבע", 2));
        assertEquals(120, dur("שעתיים", 1));
        assertEquals(1, dur("דקה", 1));
        assertEquals(10, dur("10 דקות", 2));
        assertEquals(25, dur("עשרים וחמש דקות", 3));
        assertEquals(210, dur("שלוש שעות וחצי", 3));
        assertEquals(24 * 60, dur("יום", 1));
        assertEquals(3 * 24 * 60, dur("3 ימים", 2));
        assertEquals(0, dur("5 שניות", -1));
        assertEquals(0, dur("שלום", -1));
        assertEquals(0, dur("רבע", -1));
    }

    // ---------- parseWhen ----------

    @Test
    public void inQuarterHour() {
        HebNum.When w = HebNum.parseWhen("תזכיר לי בעוד רבע שעה לשתות", now());
        assertTime(at(2026, 12, 7, 10, 15), w);
        assertEquals("תזכיר לי לשתות", w.rest);
    }

    @Test
    public void inMinutesAndHours() {
        assertTime(at(2026, 12, 7, 10, 10), HebNum.parseWhen("בעוד 10 דקות", now()));
        assertTime(at(2026, 12, 7, 12, 0), HebNum.parseWhen("בעוד שעתיים", now()));
        assertTime(at(2026, 12, 7, 13, 30), HebNum.parseWhen("בעוד שלוש שעות וחצי", now()));
    }

    @Test
    public void tomorrowAtEightInTheMorning() {
        HebNum.When w = HebNum.parseWhen("מחר בשמונה בבוקר", now());
        assertTime(at(2026, 12, 8, 8, 0), w);
        assertEquals("", w.rest);
    }

    @Test
    public void tomorrowWithClock() {
        assertTime(at(2026, 12, 8, 7, 30), HebNum.parseWhen("מחר ב-7:30", now()));
    }

    @Test
    public void hyphenatedHour() {
        // "תזכיר לי לקחת כדור כל יום ב-12" - המזהה כותב "ב-12"
        HebNum.When w = HebNum.parseWhen("לקחת כדור ב-12", now(), true);
        assertTime(at(2026, 12, 7, 12, 0), w);
        assertEquals("לקחת כדור", w.rest);
    }

    @Test
    public void minutesWithoutVav() {
        // מהיומן: "שעון מעורר לשבע ארבעים וחמש בבוקר" נקבע ל-7:00
        HebNum.When w = HebNum.parseWhen("ב שבע ארבעים וחמש בבוקר", now());
        assertTime(at(2026, 12, 8, 7, 45), w);
        assertEquals("", w.rest.trim());
        assertTime(at(2026, 12, 7, 20, 20), HebNum.parseWhen("ב שמונה עשרים בערב", now()));
    }

    @Test
    public void alarmRepeatDays() {
        String[] rest = new String[1];
        java.util.List<Integer> d = AssistantPeople.alarmDays("7 בבוקר רק בימי ראשון", rest);
        assertEquals(java.util.Arrays.asList(1), d);
        assertEquals("7 בבוקר", rest[0]);
        assertEquals(java.util.Arrays.asList(1, 3), AssistantPeople.alarmDays("בימי ראשון ושלישי בשש", rest));
        assertEquals("בשש", rest[0]);
        assertEquals(7, AssistantPeople.alarmDays("שש וחצי כל יום", rest).size());
        assertEquals(6, AssistantPeople.alarmDays("שש בימי חול", rest).size());
        assertEquals(null, AssistantPeople.alarmDays("שש וחצי בבוקר", rest));
        assertEquals(null, AssistantPeople.alarmDays("ביום ראשון בשש", rest));
        assertEquals("בכל יום ראשון", AssistantPeople.daysText(java.util.Arrays.asList(1)));
        assertEquals("בימי ראשון ושלישי", AssistantPeople.daysText(java.util.Arrays.asList(1, 3)));
    }

    @Test
    public void vavHeardInsteadOfBet() {
        // מהיומן: "תזכיר לי ושתיים בצהריים לקפוץ"
        HebNum.When w = HebNum.parseWhen("ושתיים בצהריים לקפוץ", now());
        assertTime(at(2026, 12, 7, 14, 0), w);
        assertEquals("לקפוץ", w.rest);
    }

    @Test
    public void tomorrowWithoutTimeIsNineAm() {
        HebNum.When w = HebNum.parseWhen("מחר להתקשר לאמא", now());
        assertTime(at(2026, 12, 8, 9, 0), w);
        assertEquals("להתקשר לאמא", w.rest);
    }

    @Test
    public void sixThirty() {
        // 6:30 כבר עבר ב-10:00 -> הערב
        assertTime(at(2026, 12, 7, 18, 30), HebNum.parseWhen("בשש וחצי", now()));
        // לפני 6:30 בבוקר -> הבוקר
        assertTime(at(2026, 12, 7, 6, 30), HebNum.parseWhen("בשש וחצי", at(2026, 12, 7, 5, 0)));
    }

    @Test
    public void gluedHour() {
        // בלי glued, "בשמונה" לבד אינו זמן (כדי לא לתפוס מילים שמתחילות בב')
        assertNull(HebNum.parseWhen("בשמונה", now()));
        assertTime(at(2026, 12, 7, 20, 0), HebNum.parseWhen("בשמונה", now(), true));
    }

    @Test
    public void clockAndDayPart() {
        assertTime(at(2026, 12, 7, 19, 30), HebNum.parseWhen("בשעה 7:30 בערב", now()));
        assertTime(at(2026, 12, 7, 20, 20), HebNum.parseWhen("בשעה שמונה ועשרים בערב", now()));
        assertTime(at(2026, 12, 7, 17, 0), HebNum.parseWhen("בשעה חמש אחרי הצהריים", now()));
        // 9 בבוקר כבר עבר -> מחר
        assertTime(at(2026, 12, 8, 9, 0), HebNum.parseWhen("בשעה תשע בבוקר", now()));
    }

    @Test
    public void noTime() {
        assertNull(HebNum.parseWhen("מה השעה", now()));
        assertNull(HebNum.parseWhen("תזכיר לי לקנות חלב", now()));
    }

    /** "בלילה": 1-4 לפנות בוקר (למחרת), 12 = חצות, 5-11 = ערב. */
    @Test
    public void twoAtNight() {
        assertTime(at(2026, 12, 8, 2, 0), HebNum.parseWhen("בשעה שתיים בלילה", now()));
    }

    @Test
    public void tenAtNight() {
        assertTime(at(2026, 12, 7, 22, 0), HebNum.parseWhen("בשעה עשר בלילה", now()));
    }

    @Test
    public void midnight() {
        assertTime(at(2026, 12, 8, 0, 0), HebNum.parseWhen("בשעה שתים עשרה בלילה", now()));
    }

    /** יומן 23.12.2026: "תזכיר לי עוד עשר שניות לשתות" נענה ב"מתי להזכיר?". */
    @Test public void seconds() {
        HebNum.When w = HebNum.parseWhen("עוד עשר שניות לשתות.", now());
        assertEquals(10, w.seconds);
        assertEquals("לשתות.", w.rest);
        assertEquals(now().getTimeInMillis() + 10000, w.at.getTimeInMillis());
        assertEquals(30, HebNum.parseWhen("בעוד 30 שניות", now()).seconds);
        assertEquals(0, HebNum.parseWhen("בעוד 10 דקות", now()).seconds);
        assertNull(HebNum.parseWhen("עוד שתי עוד", now()));
    }
}
