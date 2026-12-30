package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class WakeWordTest {
    @Test public void heard() {
        assertTrue(WakeWord.heard("עוזר", "עוזר"));
        assertTrue(WakeWord.heard("היי עוזר מה השעה", "עוזר"));
        assertTrue(WakeWord.heard("העוזר", "עוזר"));
        assertTrue(WakeWord.heard("עוזר אישי", "עוזר אישי"));
        assertTrue(WakeWord.heard(" עוזר, ", "עוזר"));
    }

    @Test public void notHeard() {
        assertFalse(WakeWord.heard("עוזרת", "עוזר"));
        assertFalse(WakeWord.heard("הוא עזר לי", "עוזר"));
        assertFalse(WakeWord.heard("", "עוזר"));
        assertFalse(WakeWord.heard("עוזר", "ע"));
        assertFalse(WakeWord.heard(null, "עוזר"));
    }

    @Test public void micIsFreeInCalls() {
        assertFalse(WakeWord.inCall(0)); // רגיל
        assertTrue(WakeWord.inCall(1));  // מצלצל
        assertTrue(WakeWord.inCall(2));  // שיחה
        assertTrue(WakeWord.inCall(3));  // שיחה באינטרנט
    }

    @Test public void threshold() {
        assertEquals(250, WakeWord.threshold(50), 0.01);
        assertEquals(600, WakeWord.threshold(200), 0.01);
    }
}
