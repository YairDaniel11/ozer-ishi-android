package il.ozerishi;

import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertArrayEquals;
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

    @Test public void varintsMatchBuilder() {
        byte[] b = {9, 1, 127, (byte) 128, 1, (byte) 172, 2, (byte) 240, (byte) 162, 4};
        assertArrayEquals(new int[]{1, 127, 128, 300, 70000}, PackCodec.varints(b, 1));
    }

    @Test public void undeltaAndIntersect() {
        int[] a = PackCodec.undelta(new int[]{3, 1, 2, 5}, 1); // 0, 2, 7
        assertArrayEquals(new int[]{0, 2, 7}, a);
        assertArrayEquals(new int[]{2, 7}, PackCodec.intersect(a, new int[]{1, 2, 3, 7, 9}));
        assertArrayEquals(new int[0], PackCodec.intersect(a, new int[0]));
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

    @Test public void union() {
        assertArrayEquals(new int[]{1, 2, 3, 5, 9}, PackCodec.union(new int[]{1, 3, 9}, new int[]{2, 3, 5}));
        assertArrayEquals(new int[]{4}, PackCodec.union(null, new int[]{4}));
        assertNull(PackCodec.union(null, null));
    }
}
