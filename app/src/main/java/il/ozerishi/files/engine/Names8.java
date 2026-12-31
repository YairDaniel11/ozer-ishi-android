package il.ozerishi.files.engine;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.CodingErrorAction;

/** בתים לטקסט כשהקידוד לא ידוע: UTF-8, UTF-16, עברית של Windows ועברית של DOS. */
final class Names8 {
    private Names8() { }

    /** null כשזה לא UTF-8 תקין. partial: מותר שהתו האחרון ייחתך. */
    static String utf8(byte[] b, int off, int len, boolean partial) {
        try {
            return Charset.forName("UTF-8").newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(b, off, len)).toString();
        } catch (CharacterCodingException e) {
            if (!partial) return null;
            for (int cut = 1; cut <= 3 && cut < len; cut++) {
                String s = utf8(b, off, len - cut, false);
                if (s != null) return s;
            }
            return null;
        }
    }

    static String decode(byte[] b, int off, int len, boolean partial) {
        if (len >= 3 && b[off] == (byte) 0xEF && b[off + 1] == (byte) 0xBB && b[off + 2] == (byte) 0xBF) {
            off += 3;
            len -= 3;
        } else if (len >= 2 && b[off] == (byte) 0xFF && b[off + 1] == (byte) 0xFE) {
            return utf16(b, off + 2, len - 2, false);
        } else if (len >= 2 && b[off] == (byte) 0xFE && b[off + 1] == (byte) 0xFF) {
            return utf16(b, off + 2, len - 2, true);
        } else {
            // UTF-16 בלי סימון: אפסים כמעט בכל בית שני
            int even = 0, odd = 0, n = Math.min(len, 400);
            for (int i = 0; i < n; i++) if (b[off + i] == 0 || b[off + i] == 5) { if ((i & 1) == 0) even++; else odd++; }
            if (n >= 8 && odd > n * 0.4 && even < n * 0.05) return utf16(b, off, len, false);
            if (n >= 8 && even > n * 0.4 && odd < n * 0.05) return utf16(b, off, len, true);
        }
        String s = utf8(b, off, len, partial);
        return s != null ? s : hebrew(b, off, len);
    }

    private static String utf16(byte[] b, int off, int len, boolean big) {
        StringBuilder s = new StringBuilder(len / 2);
        for (int i = off; i + 1 < off + len; i += 2)
            s.append((char) (big ? (b[i] & 255) << 8 | b[i + 1] & 255 : (b[i + 1] & 255) << 8 | b[i] & 255));
        return s.toString();
    }

    /** קידוד של בית אחד לאות: Windows-1255 או DOS 862, לפי הטווח שבו רוב האותיות */
    static String hebrew(byte[] b, int off, int len) {
        int win = 0, dos = 0;
        for (int i = off; i < off + len; i++) {
            int c = b[i] & 255;
            if (c >= 0xE0 && c <= 0xFA) win++;
            else if (c >= 0x80 && c <= 0x9A) dos++;
        }
        StringBuilder s = new StringBuilder(len);
        for (int i = off; i < off + len; i++) s.append(dos > win ? dos862(b[i] & 255) : win1255(b[i] & 255));
        return s.toString();
    }

    private static char dos862(int c) {
        return c >= 0x80 && c <= 0x9A ? (char) (0x05D0 + c - 0x80) : c < 0x80 ? (char) c : '\u00B7';
    }

    private static final String W80 = "\u20AC\u0081\u201A\u0192\u201E\u2026\u2020\u2021\u02C6\u2030\u008A\u2039\u008C\u008D\u008E\u008F"
            + "\u0090\u2018\u2019\u201C\u201D\u2022\u2013\u2014\u02DC\u2122\u009A\u203A\u009C\u009D\u009E\u009F";

    static char win1255(int c) {
        if (c < 0x80) return (char) c;
        if (c < 0xA0) return W80.charAt(c - 0x80);
        if (c == 0xA4) return '\u20AA';
        if (c >= 0xE0 && c <= 0xFA) return (char) (0x05D0 + c - 0xE0);
        if (c >= 0xC0 && c <= 0xD3) return (char) (0x05B0 + c - 0xC0);
        if (c == 0xD7) return '\u05F3';
        if (c == 0xD8) return '\u05F4';
        if (c == 0xFD) return '\u200E';
        if (c == 0xFE) return '\u200F';
        return (char) c;
    }

}
