package il.ozerishi.files.engine;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;

/** הטקסט של DOC ישן (Word 97 עד 2003): מוצא את הזרמים בתוך מעטפת OLE, וקורא את הטקסט לפי טבלת הקטעים. */
final class DocOld {
    private final RandomAccessFile f;
    private final File file;
    private int sector, mini, cutoff;
    private int[] fat, miniFat;
    private byte[] miniData;

    private DocOld(File file, RandomAccessFile f) {
        this.file = file;
        this.f = f;
    }

    static String read(File file, int max) throws IOException {
        RandomAccessFile f = new RandomAccessFile(file, "r");
        try {
            return new DocOld(file, f).text(max);
        } catch (java.io.EOFException e) {
            throw new FileError(FileError.Code.DAMAGED, file, e);
        } finally {
            f.close();
        }
    }

    private FileError bad() { return new FileError(FileError.Code.DAMAGED, file); }

    private static int u2(byte[] b, int i) { return b[i] & 255 | (b[i + 1] & 255) << 8; }
    private static int i4(byte[] b, int i) { return u2(b, i) | u2(b, i + 2) << 16; }

    private byte[] sector(int n) throws IOException {
        byte[] b = new byte[sector];
        f.seek((n + 1L) * sector);
        int got = 0;
        for (int k; got < sector && (k = f.read(b, got, sector - got)) > 0; ) got += k;
        if (got == 0) throw bad();
        return b;
    }

    /** כל השרשרת מהסקטור הזה, עד size בתים (או 1-: כולה) */
    private byte[] chain(int start, long size) throws IOException {
        if (size > 128 << 20) throw new FileError(FileError.Code.MEMORY, file);
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(size > 0 ? (int) size : sector);
        int n = 0;
        for (int s = start; s >= 0 && s < fat.length && (size < 0 || o.size() < size); s = fat[s]) {
            byte[] b = sector(s);
            o.write(b, 0, size < 0 ? b.length : (int) Math.min(b.length, size - o.size()));
            if (++n > fat.length) throw bad();
        }
        return o.toByteArray();
    }

    private byte[] stream(int start, long size) throws IOException {
        if (size >= cutoff) return chain(start, size);
        byte[] out = new byte[(int) size];
        int at = 0;
        for (int s = start; s >= 0 && s < miniFat.length && at < size; s = miniFat[s]) {
            int n = (int) Math.min(mini, size - at);
            System.arraycopy(miniData, s * mini, out, at, n);
            at += n;
        }
        return out;
    }

    private String text(int max) throws IOException {
        byte[] h = new byte[512];
        f.readFully(h);
        sector = 1 << u2(h, 30);
        mini = 1 << u2(h, 32);
        cutoff = i4(h, 56);
        if (sector < 512 || sector > 4096 || mini > sector) throw bad();
        int fats = i4(h, 44), extra = i4(h, 68), extras = i4(h, 72);
        if (fats < 0 || fats > 200000) throw bad();
        int per = sector / 4;
        fat = new int[fats * per];
        int k = 0;
        for (int i = 0; i < 109 && k < fats; i++) load(i4(h, 76 + i * 4), k++, per);
        while (extras-- > 0 && k < fats && extra >= 0) {
            byte[] d = sector(extra);
            for (int i = 0; i < per - 1 && k < fats; i++) load(i4(d, i * 4), k++, per);
            extra = i4(d, sector - 4);
        }
        byte[] dir = chain(i4(h, 48), -1);
        byte[] mf = i4(h, 64) > 0 ? chain(i4(h, 60), -1) : new byte[0];
        miniFat = new int[mf.length / 4];
        for (int i = 0; i < miniFat.length; i++) miniFat[i] = i4(mf, i * 4);
        int doc = -1, t0 = -1, t1 = -1;
        for (int p = 0; p + 128 <= dir.length; p += 128) {
            int n = u2(dir, p + 64);
            if (n < 2 || n > 64) continue;
            StringBuilder s = new StringBuilder();
            for (int i = 0; i + 2 < n; i += 2) s.append((char) u2(dir, p + i));
            String name = s.toString();
            if (dir[p + 66] == 5) miniData = chain(i4(dir, p + 116), i4(dir, p + 120) & 0xFFFFFFFFL);
            else if (dir[p + 66] != 2) continue;
            else if (name.equals("WordDocument")) doc = p;
            else if (name.equals("0Table")) t0 = p;
            else if (name.equals("1Table")) t1 = p;
        }
        if (doc < 0) throw new FileError(FileError.Code.UNSUPPORTED, file);
        byte[] w = stream(i4(dir, doc + 116), i4(dir, doc + 120) & 0xFFFFFFFFL);
        if (u2(w, 0) != 0xA5EC) throw new FileError(FileError.Code.UNSUPPORTED, file);
        int flags = u2(w, 10);
        if ((flags & 0x100) != 0) throw new FileError(FileError.Code.LOCKED, file);
        int tp = (flags & 0x200) != 0 ? t1 : t0;
        if (tp < 0) throw bad();
        byte[] t = stream(i4(dir, tp + 116), i4(dir, tp + 120) & 0xFFFFFFFFL);
        int clx = i4(w, 0x1A2), len = i4(w, 0x1A6), p = clx;
        while (p < clx + len && t[p] == 1) p += 3 + u2(t, p + 1);
        if (p >= clx + len || t[p] != 2) throw bad();
        int size = i4(t, p + 1), pieces = (size - 4) / 12;
        p += 5;
        StringBuilder out = new StringBuilder();
        int field = 0;
        boolean[] code = new boolean[64];
        for (int i = 0; i < pieces && out.length() < max; i++) {
            int a = i4(t, p + i * 4), b = i4(t, p + i * 4 + 4), fc = i4(t, p + (pieces + 1) * 4 + i * 8 + 2);
            boolean one = (fc & 0x40000000) != 0;
            int at = (fc & 0x3FFFFFFF) / (one ? 2 : 1);
            for (int j = 0; j < b - a && out.length() < max; j++) {
                int q = at + (one ? j : j * 2);
                if (q + (one ? 0 : 1) >= w.length) break;
                char c = one ? cp1252(w[q] & 255) : (char) u2(w, q);
                // שדות: ההוראה (קישור, מספור) מוסתרת, והתוצאה נשארת
                if (c == 0x13) {
                    if (++field < 64) code[field] = true;
                } else if (c == 0x14) {
                    if (field > 0 && field < 64) code[field] = false;
                } else if (c == 0x15) {
                    if (field > 0) field--;
                } else if (field == 0 || field < 64 && !code[field]) {
                    if (c == 13 || c == 7 || c == 11 || c == 12) out.append('\n');
                    else if (c >= ' ' || c == 9) out.append(c == 0xA0 || c == 9 ? ' ' : c);
                }
            }
        }
        return out.toString();
    }

    private static char cp1252(int c) {
        return c >= 0x80 && c < 0xA0 ? Names8.win1255(c) : (char) c;
    }

    private void load(int s, int k, int per) throws IOException {
        byte[] b = sector(s);
        for (int i = 0; i < per; i++) fat[k * per + i] = i4(b, i * 4);
    }
}
