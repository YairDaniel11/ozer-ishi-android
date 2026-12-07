package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Calendar;

import org.junit.Test;

/** רמב"ם יומי - עוגנים לפי @hebcal/learning: 9.7.2020 סיום שני המחזורים. */
public class RambamYomiTest {

    private static Calendar day(int y, int m, int d) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d, 12, 0);
        return c;
    }

    @Test
    public void endOfCycle() {
        String[] one = RambamYomi.one(day(2020, 7, 9));
        assertEquals("הלכות מלכים ומלחמות", one[0]);
        assertEquals("י\"ב", one[1]);
        assertEquals("הלכות מלכים ומלחמות י', י\"א, י\"ב", RambamYomi.joinThree(RambamYomi.three(day(2020, 7, 9))));
    }

    @Test
    public void startOfCycle() {
        String[] one = RambamYomi.one(day(2020, 7, 10));
        assertEquals("מסירת תורה שבעל פה", one[0]);
        assertEquals("1-21", one[1]);
    }

    @Test
    public void sample() {
        // 8.12.2026: פרק אחד - שחיטה י"א; שלושה - טוען ונטען ט"ז, נחלות א'-ב'
        assertEquals("הלכות שחיטה", RambamYomi.one(day(2026, 12, 8))[0]);
        assertEquals("הלכות טוען ונטען ט\"ז; הלכות נחלות א', ב'", RambamYomi.joinThree(RambamYomi.three(day(2026, 12, 8))));
    }

    @Test
    public void beforeStart() {
        assertNull(RambamYomi.one(day(1984, 4, 28)));
    }
}
