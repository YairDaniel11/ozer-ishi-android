package il.ozerishi;

import org.junit.Test;

import static org.junit.Assert.*;

public class RootKeysTest {
    @Test
    public void eventTime() {
        assertEquals(1234567L, RootKeys.eventMs("[    1234.567890] /dev/input/event2: EV_KEY       KEY_9                DOWN"));
        assertEquals(5100L, RootKeys.eventMs("[5.1] /dev/input/event0: EV_KEY KEY_9 UP"));
        assertEquals(-1L, RootKeys.eventMs("/dev/input/event2: EV_KEY       KEY_9                DOWN"));
    }

    @Test
    public void longHold() {
        assertTrue(RootKeys.heldLong(1000, 1600));
        assertFalse(RootKeys.heldLong(1000, 1200));
        assertFalse(RootKeys.heldLong(-1, 5000));
        assertFalse(RootKeys.heldLong(1000, -1));
    }

    /** 18.12.2026: חץ למטה נשמר כמקש הקיצור, וכל גלילה פתחה את העוזר/ההכתבה. */
    @Test public void navigationKeysAreNotShortcuts() {
        assertTrue(RootKeys.unsafeKey("KEY_DOWN"));
        assertTrue(RootKeys.unsafeKey("KEY_UP"));
        assertTrue(RootKeys.unsafeKey("KEY_RIGHT"));
        assertTrue(RootKeys.unsafeKey("KEY_BACK"));
        assertTrue(RootKeys.unsafeKey("KEY_ENTER"));
        assertTrue(RootKeys.unsafeKey("KEY_SEND"));
        assertTrue(RootKeys.unsafeKey(null));
        assertFalse(RootKeys.unsafeKey("KEY_9"));
        assertFalse(RootKeys.unsafeKey("KEY_VOLUMEDOWN"));
        assertFalse(RootKeys.unsafeKey("KEY_KPASTERISK"));
    }

    /** אירוע שהגיע באיחור (פלט getevent נאגר) לא מפעיל לחיצה ארוכה. */
    @Test public void lateEventsAreStale() {
        assertFalse(RootKeys.stale(10000, 10500, 0));
        assertTrue(RootKeys.stale(10000, 13000, 0));
        assertFalse(RootKeys.stale(-1, 99999, 0));
        long wall = 1766000000000L;
        assertTrue(RootKeys.stale(wall - 5000, 1000, wall));
        assertFalse(RootKeys.stale(wall - 200, 1000, wall));
        // שעון אחר לגמרי (הפרש עצום) - לא מחליטים לפיו
        assertFalse(RootKeys.stale(10000, 10000 + 7200000L, 0));
    }
}
