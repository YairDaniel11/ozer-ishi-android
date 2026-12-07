package il.ozerishi;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;

/** קריאת WAV של 16 ביט מונו (לבדיקות הכתבה מקובץ). */
final class Wav {
    private Wav() {}

    /** מחזיר את הדגימות, או null אם הפורמט לא נתמך. sampleRateOut[0] מקבל את קצב הדגימה. */
    static short[] read16(File f, int[] sampleRateOut) throws IOException {
        byte[] b = new byte[(int) f.length()];
        FileInputStream in = new FileInputStream(f);
        try {
            int off = 0;
            while (off < b.length) {
                int n = in.read(b, off, b.length - off);
                if (n < 0) break;
                off += n;
            }
        } finally {
            in.close();
        }
        if (b.length < 44 || b[0] != 'R' || b[8] != 'W') return null;
        int channels = le16(b, 22), bits = le16(b, 34);
        sampleRateOut[0] = le32(b, 24);
        if (channels != 1 || bits != 16) return null;
        int p = 12;
        while (p + 8 <= b.length) {
            int len = le32(b, p + 4);
            if (b[p] == 'd' && b[p + 1] == 'a' && b[p + 2] == 't' && b[p + 3] == 'a') {
                int n = Math.min(len, b.length - p - 8) / 2;
                short[] out = new short[n];
                for (int i = 0; i < n; i++) out[i] = (short) le16(b, p + 8 + 2 * i);
                return out;
            }
            if (len < 0) return null;
            p += 8 + len + (len & 1);
        }
        return null;
    }

    private static int le16(byte[] b, int o) { return (b[o] & 0xff) | (b[o + 1] << 8); }

    private static int le32(byte[] b, int o) {
        return (b[o] & 0xff) | ((b[o + 1] & 0xff) << 8) | ((b[o + 2] & 0xff) << 16) | (b[o + 3] << 24);
    }
}
