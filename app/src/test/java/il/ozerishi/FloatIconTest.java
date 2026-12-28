package il.ozerishi;

import static org.junit.Assert.*;

import org.junit.Test;

public class FloatIconTest {
    @Test public void corners() {
        assertArrayEquals(new int[]{4, 416}, FloatIcon.position("", 800, 480, 60, 4)); // שמאל למטה
        assertArrayEquals(new int[]{736, 4}, FloatIcon.position("R0", 800, 480, 60, 4));
    }

    @Test public void savedAndBack() {
        for (String s : new String[]{"L0.0", "L0.5", "R1.0", "R0.25"}) {
            int[] p = FloatIcon.position(s, 1024, 600, 56, 4);
            assertEquals(s, FloatIcon.saved(p[0], p[1], 1024, 600, 56, 4));
            // אחרי סיבוב המסך נשארים בתוכו, באותו צד
            int[] q = FloatIcon.position(s, 600, 1024, 56, 4);
            assertTrue(q[0] >= 0 && q[0] + 56 <= 600 && q[1] >= 0 && q[1] + 56 <= 1024);
            assertEquals(s.charAt(0) == 'R', q[0] > 300);
        }
        assertEquals("L1.0", FloatIcon.saved(100, 5000, 1024, 600, 56, 4));
        assertEquals("L0.0", FloatIcon.saved(100, -20, 1024, 600, 56, 4));
    }

    @Test public void damagedPlace() {
        for (String bad : new String[]{null, "", "R", "Lx", "RNaN", "L-3", "R9"}) {
            int[] p = FloatIcon.position(bad, 240, 320, 56, 4);
            assertTrue(String.valueOf(bad), p[0] >= 0 && p[0] + 56 <= 240 && p[1] >= 0 && p[1] + 56 <= 320);
        }
    }
}
