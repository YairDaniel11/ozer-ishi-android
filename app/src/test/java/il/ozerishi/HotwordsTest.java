package il.ozerishi;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;

import org.junit.Test;

/** העדפת שמות ופקודות: ניקוי, פירוק שם לביטויים, וקידוד לטוקנים של המודל. */
public class HotwordsTest {

    // מילון קטן: 0 = blank, ואחריו חלקי מילים כמו ב-tokens.txt
    private static final Recognizer.Tokens T = Recognizer.Tokens.of(
            "<blk>", "▁", "▁ג", "▁גב", "ריאל", "ר", "י", "א", "ל", "▁לב", "יא", "▁מה", "▁ה", "שעה", "<unk>");

    @Test
    public void cleanKeepsHebrewDigitsAndSpaces() {
        assertEquals("גבריאל לביא", Hotwords.clean("  גַּבְרִיאֵל-לביא!! "));
        assertEquals("קומה 3 בית", Hotwords.clean("קומה 3 (בית)"));
        assertEquals("", Hotwords.clean("Office"));
    }

    @Test
    public void nameAddsFullNameAndEachWord() {
        Set<String> s = new LinkedHashSet<>();
        Hotwords.addName(s, "גבריאל לביא");
        assertEquals(Arrays.asList("גבריאל לביא", "גבריאל", "לביא"), Arrays.asList(s.toArray(new String[0])));
        Set<String> one = new LinkedHashSet<>();
        Hotwords.addName(one, "ג");          // אות אחת - לא
        Hotwords.addName(one, "Office");     // בלי עברית - לא
        assertTrue(one.isEmpty());
    }

    @Test
    public void encodeLongestMatchPerWord() {
        assertArrayEquals(new int[]{3, 4}, T.encode("גבריאל"));
        assertArrayEquals(new int[]{3, 4, 9, 10}, T.encode("גבריאל לביא"));
        assertArrayEquals(new int[]{11, 12, 13}, T.encode("מה השעה"));
        assertNull(T.encode("צבי"));                 // אין 'צ' במילון
        assertNull(T.encode(""));
    }

    @Test
    public void encodeListSkipsUnknown() {
        int[] dropped = {0};
        int[][] e = Hotwords.encode(Arrays.asList("גבריאל", "צבי", "מה השעה"), T, dropped);
        assertEquals(1, dropped[0]);
        assertArrayEquals(new int[]{2, 3}, e[1]);
        assertArrayEquals(new int[]{3, 4, 11, 12, 13}, e[0]);
    }

    /** הסימנים הפנימיים של המודל (30.12.2026: "<unk>" הופיע על המסך) לא מגיעים לטקסט. */
    @Test public void modelMarksAreNotText() {
        Recognizer.Tokens t = Recognizer.Tokens.of("<blk>", "<sos/eos>", "<unk>", "▁שלום", "<", "▁לך");
        assertEquals("", t.text(new int[]{2}));
        assertEquals("שלום לך", t.text(new int[]{3, 2, 5, 1}));
        assertEquals("שלום<", t.text(new int[]{3, 4}));
    }

    @Test public void brokenEngineIsExplained() {
        assertTrue(Recognizer.engineError("NaN").startsWith("ההכתבה לא עובדת במכשיר הזה"));
        assertEquals("שגיאה בזיהוי: x", Recognizer.engineError("x"));
    }
}
