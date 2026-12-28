package il.ozerishi;

import static org.junit.Assert.*;

import org.junit.Test;

public class BtMicTest {
    /** אחרי חיבור שנכשל הלחיצה הבאה כמעט לא מחכה; אחרי חצי שעה (או חיבור שהצליח) - שוב ההמתנה הרגילה. */
    @Test public void aFailedHeadsetDoesNotSlowEveryPress() {
        assertEquals(2500, BtMic.waitFor(0, 100000));
        assertEquals(700, BtMic.waitFor(100000, 103000));
        assertEquals(2500, BtMic.waitFor(100000, 100000 + 31 * 60 * 1000L));
    }
}
