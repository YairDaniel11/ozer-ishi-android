package il.ozerishi.files.engine;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/**
 * קורא ZIP. לא java.util.zip.ZipFile, כי ב-4.4 הוא מכיר רק שמות ב-UTF-8 ונכשל בקבצים שנוצרו ב-Windows בעברית.
 * תומך גם ב-ZIP64.
 */
public final class ZipReader extends Archive {
    public static final class ZEntry extends Entry {
        long offset, packed, crc;
        int method;
    }

    private final File file;
    private final RandomAccessFile raf;
    private final List<Entry> list = new ArrayList<>();

    public ZipReader(File f) throws IOException {
        file = f;
        raf = new RandomAccessFile(f, "r");
        boolean ok = false;
        try {
            directory();
            ok = true;
        } catch (RuntimeException e) {
            throw new FileError(FileError.Code.DAMAGED, f, e);
        } catch (java.io.EOFException e) {
            throw new FileError(FileError.Code.DAMAGED, f, e);
        } finally {
            if (!ok) raf.close();
        }
    }

    private static int u2(byte[] b, int i) { return b[i] & 255 | (b[i + 1] & 255) << 8; }
    private static long u4(byte[] b, int i) { return u2(b, i) | (long) u2(b, i + 2) << 16; }
    private static long u8(byte[] b, int i) { return u4(b, i) | u4(b, i + 4) << 32; }

    private void directory() throws IOException {
        long len = raf.length();
        int tail = (int) Math.min(len, 65557);
        byte[] b = new byte[tail];
        raf.seek(len - tail);
        raf.readFully(b);
        int e = tail - 22;
        while (e >= 0 && u4(b, e) != 0x06054b50L) e--;
        if (e < 0) throw new FileError(FileError.Code.DAMAGED, file);
        long count = u2(b, e + 10), size = u4(b, e + 12), at = u4(b, e + 16);
        long end = len - tail + e;
        if ((count == 0xFFFF || size == 0xFFFFFFFFL || at == 0xFFFFFFFFL) && e >= 20 && u4(b, e - 20) == 0x07064b50L) {
            byte[] z = new byte[56];
            raf.seek(u8(b, e - 20 + 8));
            raf.readFully(z);
            if (u4(z, 0) != 0x06064b50L) throw new FileError(FileError.Code.DAMAGED, file);
            count = u8(z, 32);
            size = u8(z, 40);
            at = u8(z, 48);
        }
        // קובץ שהודבק אחרי משהו אחר (התקנה שמחלצת את עצמה): כל המיקומים זזים
        long shift = 0;
        byte[] sig = new byte[4];
        if (at + 4 <= len) {
            raf.seek(at);
            raf.readFully(sig);
        }
        if (count > 0 && u4(sig, 0) != 0x02014b50L) shift = end - size - at;
        if (size < 0 || size > 256L << 20 || at + shift < 0 || at + shift + size > len) throw new FileError(FileError.Code.DAMAGED, file);
        byte[] d = new byte[(int) size];
        raf.seek(at + shift);
        raf.readFully(d);
        int p = 0;
        while (p + 46 <= d.length && u4(d, p) == 0x02014b50L) {
            ZEntry z = new ZEntry();
            int flags = u2(d, p + 8);
            z.locked = (flags & 1) != 0;
            z.method = u2(d, p + 10);
            z.time = time(u2(d, p + 12), u2(d, p + 14));
            z.crc = u4(d, p + 16);
            z.packed = u4(d, p + 20);
            z.size = u4(d, p + 24);
            int n = u2(d, p + 28), x = u2(d, p + 30), c = u2(d, p + 32);
            z.offset = u4(d, p + 42);
            String name = (flags & 0x800) != 0 ? new String(d, p + 46, n, "UTF-8") : Names8.utf8(d, p + 46, n, false);
            if (name == null) name = Names8.hebrew(d, p + 46, n);
            for (int q = p + 46 + n, qe = q + x; q + 4 <= qe; ) {
                int id = u2(d, q), sz = u2(d, q + 2), v = q + 4;
                if (id == 1) {
                    if (z.size == 0xFFFFFFFFL) { z.size = u8(d, v); v += 8; }
                    if (z.packed == 0xFFFFFFFFL) { z.packed = u8(d, v); v += 8; }
                    if (z.offset == 0xFFFFFFFFL) z.offset = u8(d, v);
                }
                q += 4 + sz;
            }
            z.offset += shift;
            z.dir = name.endsWith("/") || name.endsWith("\\");
            z.path = clean(name);
            z.index = list.size();
            if (z.path.length() > 0) list.add(z);
            p += 46 + n + x + c;
        }
    }

    private static long time(int t, int d) {
        if (d == 0) return 0;
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set((d >> 9) + 1980, (d >> 5 & 15) - 1, d & 31, t >> 11, t >> 5 & 63, (t & 31) * 2);
        return c.getTimeInMillis();
    }

    @Override public List<Entry> entries() { return list; }

    public Entry find(String path) {
        for (Entry e : list) if (e.path.equalsIgnoreCase(path)) return e;
        return null;
    }

    /** התוכן של פריט אחד. בסופו נבדק שהוא שלם. */
    public InputStream open(Entry e) throws IOException {
        final ZEntry z = (ZEntry) e;
        if (z.locked) throw new FileError(FileError.Code.LOCKED, file);
        if (z.method != 0 && z.method != 8) throw new FileError(FileError.Code.UNSUPPORTED, file);
        byte[] h = new byte[30];
        raf.seek(z.offset);
        raf.readFully(h);
        if (u4(h, 0) != 0x04034b50L) throw new FileError(FileError.Code.DAMAGED, file);
        final long from = z.offset + 30 + u2(h, 26) + u2(h, 28);
        InputStream raw = new InputStream() {
            long pos = from, left = z.packed;

            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
            }

            @Override public int read(byte[] b, int off, int len) throws IOException {
                if (left <= 0) return -1;
                raf.seek(pos);
                int n = raf.read(b, off, (int) Math.min(len, left));
                if (n > 0) {
                    pos += n;
                    left -= n;
                }
                return n;
            }
        };
        // בית אחד נוסף בסוף: Inflater ישן דורש אותו כשאין כותרת zlib
        InputStream in = z.method == 0 ? new BufferedInputStream(raw, 32768) : new InflaterInputStream(
                new java.io.SequenceInputStream(raw, new ByteArrayInputStream(new byte[1])), new Inflater(true), 32768) {
            @Override public void close() throws IOException {
                super.close();
                inf.end();
            }
        };
        return new Checked(in, z.size, z.crc, file);
    }

    @Override public void read(Sink s, Job job) throws IOException {
        for (Entry e : list) {
            job.check();
            if (e.dir || !s.want(e)) continue;
            InputStream in = open(e);
            try {
                s.data(e, in);
            } finally {
                in.close();
            }
        }
    }

    @Override public void close() throws IOException { raf.close(); }

    /** עוצר אחרי הגודל שנרשם, ובודק את סיכום הביקורת בסוף */
    static final class Checked extends InputStream {
        private final InputStream in;
        private final CRC32 crc = new CRC32();
        private final long want;
        private final File file;
        private long left;
        private boolean checked;

        /** want = -1: אין סיכום ביקורת */
        Checked(InputStream in, long size, long want, File file) {
            this.in = in;
            this.left = size;
            this.want = want;
            this.file = file;
        }

        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            if (len == 0) return 0;
            if (left <= 0) {
                if (!checked && want >= 0 && crc.getValue() != want) throw new FileError(FileError.Code.DAMAGED, file);
                checked = true;
                return -1;
            }
            int n;
            try {
                n = in.read(b, off, (int) Math.min(len, left));
            } catch (java.util.zip.ZipException e) {
                throw new FileError(FileError.Code.DAMAGED, file, e);
            } catch (java.io.EOFException e) {
                throw new FileError(FileError.Code.DAMAGED, file, e);
            }
            if (n < 0) throw new FileError(FileError.Code.DAMAGED, file);
            crc.update(b, off, n);
            left -= n;
            return n;
        }

        @Override public void close() throws IOException { in.close(); }
    }
}
