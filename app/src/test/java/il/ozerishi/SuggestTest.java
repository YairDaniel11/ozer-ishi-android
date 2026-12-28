package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class SuggestTest {
    @Test public void oneLetterOffRunsTheKnownRequest() {
        assertEquals("מתי השקיעה", Suggest.nearExact("מתי השקיע"));
        assertEquals("מה הדף היומי", Suggest.nearExact("מהדף היומי"));
    }

    @Test public void exactOrFarIsNotAFix() {
        assertNull(Suggest.nearExact("מתי השקיעה")); // כבר מוכרת - הכלל הרגיל מטפל
        assertNull(Suggest.nearExact("מתי הדלקת"));
        assertNull(Suggest.nearExact("שעה"));
    }

    @Test public void distance() {
        assertEquals(1, Suggest.distance("abc", "abd"));
        assertEquals(2, Suggest.distance("abc", "a"));
        assertEquals(0, Suggest.distance("", ""));
    }

    @Test public void thanksFromTypingNoiseIsDropped() {
        assertEquals(true, Recognizer.phantom("תודה רבה.", 2));
        assertEquals(false, Recognizer.phantom("תודה רבה.", 6));
        assertEquals(false, Recognizer.phantom("כן", 1));
    }
}
