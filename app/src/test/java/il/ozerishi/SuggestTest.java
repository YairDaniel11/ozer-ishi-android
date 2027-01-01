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
        boolean[] loud = new boolean[60];
        for (int i = 20; i < 40; i++) loud[i] = true; // דיבור מהשנייה השנייה
        assertEquals(false, Recognizer.heardUnder(60, 120, loud)); // "תודה רבה" מהשקט שלפניו
        assertEquals(true, Recognizer.heardUnder(225, 270, loud));
        Recognizer.Tokens k = Recognizer.Tokens.of("<blk>", "▁תודה", "▁רבה", ".", "▁מה", "▁השעה");
        int[] t = {1, 2, 3, 4, 5};
        assertEquals("מה השעה", Recognizer.lead(k, k.text(t), t, new int[]{60, 80, 90, 230, 270}, loud));
        assertEquals("נאמר באמת", k.text(t), Recognizer.lead(k, k.text(t), t, new int[]{225, 250, 270, 300, 340}, loud));
        int[] only = {1, 2, 3};
        assertEquals("לבד: phantom מטפל", k.text(only), Recognizer.lead(k, k.text(only), only, new int[]{60, 80, 90}, loud));
    }
}
