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
}
