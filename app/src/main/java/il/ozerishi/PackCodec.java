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

    /** מחפש ביטוי בשורה כפי שהיא בבלוק (UTF-8), בלי לבנות מחרוזות: בטלפון חיפוש של 199 שורות לקח 10 שניות. */
    static final class Phrase {
        private final char[] want;
        private char[] buf = new char[4096];
        private int n;
        private boolean gap;

        Phrase(String norm) {
            want = norm.toCharArray();
        }

        private void put(char c) {
            if (gap && n > 0) add(' ');
            gap = false;
            add(c);
        }

        private void add(char c) {
            if (n == buf.length) buf = java.util.Arrays.copyOf(buf, n * 2);
            buf[n++] = c;
        }

        /** השורה המנורמלת, תו בתו כמו SeforimRef.norm; נבדק ב-PackCodecTest. false = יש בה סימן נדיר, וצריך את הדרך הרגילה. */
        boolean normalize(byte[] b, int from, int to) {
            n = 0;
            gap = false;
            for (int i = from; i < to; i++) {
                int c = b[i];
                if (c >= 0) {
                    if (c >= '0' && c <= '9' || c >= 'a' && c <= 'z') put((char) c);
                    else if (c >= 'A' && c <= 'Z') put((char) (c + 32));
                    else if (c == '"' || c == '\'') continue;
                    else if (c == '<') {
                        int e = i + 1;
                        while (e < to && b[e] != '>') e++;
                        if (e >= to) return false;
                        if (!inline(b, i + 1, e)) gap = true;
                        i = e;
                    } else if (c == '&') {
                        int e = i + 1;
                        while (e < to && e < i + 9 && b[e] != ';') e++;
                        if (e >= to || b[e] != ';') return false;
                        if (is(b, i + 1, e, "nbsp") || is(b, i + 1, e, "thinsp") || is(b, i + 1, e, "ensp") || is(b, i + 1, e, "emsp")) gap = true;
                        else if (!is(b, i + 1, e, "quot") && !is(b, i + 1, e, "#39")) return false;
                        i = e;
                    } else gap = true;
                    continue;
                }
                c &= 0xFF;
                if (c < 0xE0) {
                    if (i + 1 >= to) return false;
                    int u = (c & 0x1F) << 6 | b[++i] & 0x3F;
                    if (u >= 0x5D0 && u <= 0x5EA) put((char) u);
                    else if (u >= 0x591 && u <= 0x5C7 && u != 0x5BE || u == 0x5F3 || u == 0x5F4) continue;
                    else gap = true;
                } else if (c < 0xF0) {
                    if (i + 2 >= to) return false;
                    int u = (c & 0x0F) << 12 | (b[i + 1] & 0x3F) << 6 | b[i + 2] & 0x3F;
                    i += 2;
                    if (u != 0x2019 && u != 0x201D && u != 0x201C) gap = true;
                } else {
                    i += 3;
                    gap = true;
                }
            }
            return true;
        }

        private static boolean is(byte[] b, int from, int to, String s) {
            if (to - from != s.length()) return false;
            for (int i = 0; i < s.length(); i++) if (b[from + i] != s.charAt(i)) return false;
            return true;
        }

        /** תגית עיצוב שנמחקת בלי רווח (SeforimRef.INLINE). */
        private static boolean inline(byte[] b, int from, int to) {
            if (from < to && b[from] == '/') from++;
            int e = from;
            while (e < to && (b[e] >= 'a' && b[e] <= 'z' || b[e] >= 'A' && b[e] <= 'Z' || b[e] >= '0' && b[e] <= '9')) e++;
            if (e == from || e < to && b[e] > ' ') return false;
            StringBuilder s = new StringBuilder();
            for (int i = from; i < e; i++) s.append((char) (b[i] | 0x20));
            return SeforimRef.inlineTag(s.toString());
        }

        String text() {
            return new String(buf, 0, n);
        }

        /** הביטוי מופיע ברצף, במילים שלמות. */
        boolean in(byte[] b, int from, int to) {
            if (!normalize(b, from, to)) {
                try {
                    return hasPhrase(SeforimRef.norm(new String(b, from, to - from, "UTF-8")), new String(want));
                } catch (java.io.UnsupportedEncodingException e) {
                    return false;
                }
            }
            int w = want.length;
            next:
            for (int i = 0; i + w <= n; i++) {
                if (i > 0 && buf[i - 1] != ' ' || i + w < n && buf[i + w] != ' ') continue;
                for (int k = 0; k < w; k++) if (buf[i + k] != want[k]) continue next;
                return true;
            }
            return false;
        }
    }

    /** {תחילה, סוף} של השורה ה-i בבלוק (השורות מופרדות ב-0), או null. */
    static int[] segment(byte[] raw, int i) {
        int at = 0;
        for (int k = 0; k < i; k++) {
            while (at < raw.length && raw[at] != 0) at++;
            if (at >= raw.length) return null;
            at++;
        }
        int e = at;
        while (e < raw.length && raw[e] != 0) e++;
        return new int[]{at, e};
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
