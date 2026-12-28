package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class PackCodecTest {
    @Test public void fnvMatchesBuilder() {
        // הערכים מ-build_index.py (fnv)
        assertEquals(816303661878326700L, PackCodec.fnv("שבת"));
        assertEquals(3414815163700866188L, PackCodec.fnv("a"));
        assertEquals(6947831575881051166L, PackCodec.fnv("רבי עקיבא"));
    }

    /** 1, 127, 128, 300, 70000 כמו שנכתבו ב-build_index.py: מספר הקטעים, ואחריו הפרשים (הראשון: ערך + 1). */
    @Test public void decodeMatchesBuilder() {
        byte[] b = {9, 1, 127, (byte) 128, 1, (byte) 172, 2, (byte) 240, (byte) 162, 4};
        java.util.BitSet s = new java.util.BitSet();
        assertEquals(1, PackCodec.decode(b, 1, true, s));
        assertEquals("{126, 254, 554, 70554}", s.toString());
        java.util.BitSet rest = new java.util.BitSet();
        assertEquals(0, PackCodec.decode(new byte[]{1, 2, 5}, 0, false, rest)); // קטע המשך: 0, 2, 7
        assertEquals("{0, 2, 7}", rest.toString());
    }

    @Test public void phrase() {
        assertTrue(PackCodec.hasPhrase("א בראשית ברא אלהים", "בראשית ברא"));
        assertFalse(PackCodec.hasPhrase("א בראשית בראו", "בראשית ברא"));
        assertFalse(PackCodec.hasPhrase("ברא בראשית", "בראשית ברא"));
    }

    @Test public void owner() {
        long[] f = {0, 10, 25};
        assertEquals(0, PackCodec.owner(f, 0));
        assertEquals(0, PackCodec.owner(f, 9));
        assertEquals(1, PackCodec.owner(f, 10));
        assertEquals(2, PackCodec.owner(f, 1000));
    }

    /** הבדיקה המהירה על הבתים צריכה לתת בדיוק את מה ש-SeforimRef.norm נותן. */
    @Test public void phraseInBytes() throws Exception {
        String[] lines = {"", "(ד) וַיֹּ֤אמֶר <b>יְהֹוָה֙</b> אֶל־מֹשֶׁ֔ה", "<big>בְּ</big>רֵאשִׁית ברא", "רש\"י ע\"א, וכו'", "א<br/>ב<br>ג",
                "<h2>פרק טז</h2>", "לכל&thinsp;דבר&nbsp;ועניין &quot;כך&quot; &amp; עוד", "ABC def 12", "a < b", "<span class=\"x\">מים</span> אחרונים",
                "‏“מים” – אחרונים’", "😀 שלום", "<bold>א</bold>ב"};
        PackCodec.Phrase p = new PackCodec.Phrase("מים אחרונים");
        for (String l : lines) {
            byte[] b = ("קודם\0" + l + "\0אחרי").getBytes("UTF-8");
            int[] at = PackCodec.segment(b, 1);
            if (p.normalize(b, at[0], at[1])) assertEquals(l, SeforimRef.norm(l), p.text());
            assertEquals(l, PackCodec.hasPhrase(SeforimRef.norm(l), "מים אחרונים"), p.in(b, at[0], at[1]));
        }
        assertEquals(null, PackCodec.segment("א\0ב".getBytes("UTF-8"), 2));
    }
}
