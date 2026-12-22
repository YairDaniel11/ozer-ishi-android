package il.ozerishi;

import java.nio.charset.Charset;

/**
 * החלקים הטהורים של חבילת ספרים בפורמט 2 (tools/seforim-index/build_index.py, build_pack):
 * גיבוב המילים, פענוח רשימות המספרים וחיתוך רשימות. בלי אנדרואיד, כדי שאפשר לבדוק.
 */
final class PackCodec {
    private PackCodec() {}

    private static final Charset UTF8 = Charset.forName("UTF-8");

    /** FNV-1a 64 על UTF-8, 63 ביטים (כמו fnv ב-build_index.py). */
    static long fnv(String t) {
        long h = 0xcbf29ce484222325L;
        for (byte b : t.getBytes(UTF8)) {
            h ^= (b & 0xFF);
            h *= 0x100000001b3L;
        }
        return h & 0x7FFFFFFFFFFFFFFFL;
    }

    /**
     * מוסיף ל-into את השורות שבקטע אחד של רשימת מילה: varint של הפרשים (הראשון: ערך + 1), ובקטע הראשון (head) - לפניהם מספר הקטעים.
     * ישר לביטים, בלי מערכי ביניים: ביטוי של מילים נפוצות מילא את 48MB של ה-Qin (מכשיר מדומה, 23.12.2026).
     * מחזיר את מספר הקטעים (head), אחרת 0.
     */
    static int decode(byte[] data, int off, boolean head, java.util.BitSet into) {
        int parts = 0, prev = -1, v = 0, sh = 0;
        boolean first = head;
        for (int i = off; i < data.length; i++) {
            int b = data[i] & 0xFF;
            v |= (b & 0x7F) << sh;
            sh += 7;
            if (b >= 0x80) continue;
            if (first) {
                parts = v;
                first = false;
            } else {
                prev += v;
                if (prev >= 0) into.set(prev);
            }
            v = 0;
            sh = 0;
        }
        return parts;
    }

    /** הביטוי (מילים מנורמלות) מופיע ברצף בשורה המנורמלת. */
    static boolean hasPhrase(String normLine, String normPhrase) {
        return (" " + normLine + " ").contains(" " + normPhrase + " ");
    }

    /** המקום ברשימת התחלות ממוינת (firsts) שבו נמצא ord. */
    static int owner(long[] firsts, long ord) {
        int lo = 0, hi = firsts.length - 1, r = -1;
        while (lo <= hi) {
            int m = (lo + hi) >>> 1;
            if (firsts[m] <= ord) {
                r = m;
                lo = m + 1;
            } else hi = m - 1;
        }
        return r;
    }
}
