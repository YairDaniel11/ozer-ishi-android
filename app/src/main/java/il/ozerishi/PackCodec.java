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

    /** מספרי varint מ-data[off..]. */
    static int[] varints(byte[] data, int off) {
        int[] out = new int[Math.max(4, data.length - off)];
        int n = 0, v = 0, sh = 0;
        for (int i = off; i < data.length; i++) {
            int b = data[i] & 0xFF;
            v |= (b & 0x7F) << sh;
            sh += 7;
            if (b < 0x80) {
                out[n++] = v;
                v = 0;
                sh = 0;
            }
        }
        int[] r = new int[n];
        System.arraycopy(out, 0, r, 0, n);
        return r;
    }

    /** הפרשים (הראשון: ערך + 1) -> ערכים, מ-from עד סוף המערך. */
    static int[] undelta(int[] d, int from) {
        int[] r = new int[Math.max(0, d.length - from)];
        int prev = -1;
        for (int i = from; i < d.length; i++) {
            prev += d[i];
            r[i - from] = prev;
        }
        return r;
    }

    static int[] concat(int[] a, int[] b) {
        int[] r = new int[a.length + b.length];
        System.arraycopy(a, 0, r, 0, a.length);
        System.arraycopy(b, 0, r, a.length, b.length);
        return r;
    }

    /** חיתוך שתי רשימות ממוינות. */
    static int[] intersect(int[] a, int[] b) {
        int[] r = new int[Math.min(a.length, b.length)];
        int i = 0, j = 0, n = 0;
        while (i < a.length && j < b.length) {
            if (a[i] < b[j]) i++;
            else if (a[i] > b[j]) j++;
            else {
                r[n++] = a[i];
                i++;
                j++;
            }
        }
        int[] out = new int[n];
        System.arraycopy(r, 0, out, 0, n);
        return out;
    }

    /** איחוד שתי רשימות ממוינות (null = ריקה). */
    static int[] union(int[] a, int[] b) {
        if (a == null) return b;
        if (b == null) return a;
        int[] r = new int[a.length + b.length];
        int i = 0, j = 0, n = 0;
        while (i < a.length || j < b.length) {
            int v = j >= b.length || i < a.length && a[i] <= b[j] ? a[i] : b[j];
            if (i < a.length && a[i] == v) i++;
            if (j < b.length && b[j] == v) j++;
            r[n++] = v;
        }
        int[] out = new int[n];
        System.arraycopy(r, 0, out, 0, n);
        return out;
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
