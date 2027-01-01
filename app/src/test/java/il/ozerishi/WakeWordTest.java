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
        assertEquals(200, WakeWord.threshold(50), 0.01);
        assertEquals(440, WakeWord.threshold(200), 0.01);
    }

    /** 31.12.2026: המילה לבדה הוכתבה פעם "חוזר". */
    @Test public void nearOnlyWhenAlone() {
        for (String t : new String[]{"חוזר", "אוזר", "עוזר.", "עוסר", "או זר", "עוצר"}) assertTrue(t, WakeWord.near(t, "עוזר"));
        for (String t : new String[]{"הוא חוזר הביתה", "אומר", "שלום", "", "עוזרים", "מה"}) assertFalse(t, WakeWord.near(t, "עוזר"));
    }

    @Test public void opensSentence() {
        for (String t : new String[]{"עוזר, מה השעה", "היי עוזר תפתח", "העוזר בבית"}) assertTrue(t, WakeWord.opens(t, "עוזר"));
        for (String t : new String[]{"הוא עוזר לי", "עוזרים לי", "עוזר", ""}) assertFalse(t, WakeWord.opens(t, "עוזר"));
    }

    @Test public void aloneOrInSpeech() {
        for (String t : new String[]{"עוזר", "עוזר, עוזר.", "העוזר", "היי עוזר"}) assertTrue(t, WakeWord.alone(t, "עוזר"));
        for (String t : new String[]{"עוזר בסרט", "לא עוזר", "שלום", ""}) assertFalse(t, WakeWord.alone(t, "עוזר"));
        assertTrue(WakeWord.alone("היי מחשב", "היי מחשב"));
        assertEquals(0, WakeWord.words(" ... "));
        assertEquals(2, WakeWord.words("עוזר, בסרט."));
    }
}
