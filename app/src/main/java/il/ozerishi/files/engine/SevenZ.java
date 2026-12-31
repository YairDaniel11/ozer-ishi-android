package il.ozerishi.files.engine;

import org.tukaani.xz.ARMOptions;
import org.tukaani.xz.ARMThumbOptions;
import org.tukaani.xz.DeltaOptions;
import org.tukaani.xz.FilterOptions;
import org.tukaani.xz.IA64Options;
import org.tukaani.xz.LZMA2InputStream;
import org.tukaani.xz.LZMAInputStream;
import org.tukaani.xz.PowerPCOptions;
import org.tukaani.xz.SPARCOptions;
import org.tukaani.xz.X86Options;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.Inflater;
import java.util.zip.InflaterInputStream;

/** קורא 7Z: LZMA, LZMA2, Deflate ובלי דחיסה, ומסנני קוד. הפענוח של ספריית XZ for Java (רשות הכלל). */
final class SevenZ extends Archive {
    private static final class Coder {
        long id;
        byte[] props;
    }

    private static final class Folder {
        Coder[] coders;
        /** סדר ההפעלה, מהקרוב לקובץ ועד לתוכן */
        int[] order;
        long[] sizes;
        long crc = -1;
        int firstPack, packs, files;

        long size() { return sizes[order[order.length - 1]]; }
    }

    private static final class SEntry extends Entry {
        long crc = -1;
        int folder = -1;
    }

    private final File file;
    private final RandomAccessFile raf;
    private final List<Entry> list = new ArrayList<>();
    private long packPos;
    private long[] packSizes = new long[0];
    private Folder[] folders = new Folder[0];
    private List<long[]> subs = new ArrayList<>();

    SevenZ(File f) throws IOException {
        file = f;
        raf = new RandomAccessFile(f, "r");
        boolean ok = false;
        try {
            byte[] h = new byte[32];
            raf.readFully(h);
            long off = le(h, 12, 8), size = le(h, 20, 8), crc = le(h, 28, 4);
            if (size == 0) {
                ok = true;
                return;
            }
            if (off < 0 || size < 0 || size > 64 << 20 || 32 + off + size > raf.length()) throw bad();
            byte[] b = new byte[(int) size];
            raf.seek(32 + off);
            raf.readFully(b);
            CRC32 c = new CRC32();
            c.update(b);
            if (c.getValue() != crc) throw bad();
            In in = new In(b);
            int id = in.u1();
            for (int i = 0; id == 0x17 && i < 4; i++) {
                streams(in);
                Folder d = folders[0];
                if (d.size() > 256 << 20) throw bad();
                byte[] n = new byte[(int) d.size()];
                InputStream s = open(d);
                new DataInputStream(s).readFully(n);
                s.close();
                in = new In(n);
                packSizes = new long[0];
                folders = new Folder[0];
                subs = new ArrayList<>();
                id = in.u1();
            }
            if (id != 1) throw bad();
            header(in);
            ok = true;
        } catch (RuntimeException e) {
            throw new FileError(FileError.Code.DAMAGED, f, e);
        } catch (java.io.EOFException e) {
            throw new FileError(FileError.Code.DAMAGED, f, e);
        } catch (OutOfMemoryError e) {
            throw new FileError(FileError.Code.MEMORY, f, e);
        } finally {
            if (!ok) raf.close();
        }
    }

    private FileError bad() { return new FileError(FileError.Code.DAMAGED, file); }

    private static long le(byte[] b, int at, int n) {
        long v = 0;
        for (int i = n - 1; i >= 0; i--) v = v << 8 | b[at + i] & 255;
        return v;
    }

    private static final class In {
        final byte[] b;
        int p;

        In(byte[] b) { this.b = b; }

        int u1() { return b[p++] & 255; }

        long num() {
            int first = u1(), mask = 0x80;
            long v = 0;
            for (int i = 0; i < 8; i++) {
                if ((first & mask) == 0) return v | (long) (first & mask - 1) << 8 * i;
                v |= (long) u1() << 8 * i;
                mask >>>= 1;
            }
            return v;
        }

        /** מספר שהוא כמות, ולכן לא יכול להיות גדול בהרבה מהכותרת עצמה */
        int count() {
            long n = num();
            if (n < 0 || n > b.length * 8L + 16) throw new IllegalStateException();
            return (int) n;
        }

        byte[] take(int n) {
            if (n < 0 || p + n > b.length) throw new IllegalStateException();
            byte[] x = java.util.Arrays.copyOfRange(b, p, p + n);
            p += n;
            return x;
        }

        BitSet bits(int n) {
            BitSet s = new BitSet(n);
            int mask = 0, v = 0;
            for (int i = 0; i < n; i++) {
                if (mask == 0) {
                    mask = 0x80;
                    v = u1();
                }
                if ((v & mask) != 0) s.set(i);
                mask >>>= 1;
            }
            return s;
        }

        BitSet all(int n) {
            if (u1() == 0) return bits(n);
            BitSet s = new BitSet(n);
            s.set(0, n);
            return s;
        }
    }

    private void streams(In in) throws IOException {
        int id = in.u1();
        if (id == 6) {
            packPos = in.num();
            int n = in.count();
            packSizes = new long[n];
            while ((id = in.u1()) != 0) {
                if (id == 9) for (int i = 0; i < n; i++) packSizes[i] = in.num();
                else if (id == 10) digests(in, n);
                else throw bad();
            }
            id = in.u1();
        }
        if (id == 7) {
            if (in.u1() != 11) throw bad();
            int n = in.count();
            if (in.u1() != 0) throw bad();
            folders = new Folder[n];
            int pack = 0;
            for (int i = 0; i < n; i++) {
                folders[i] = folder(in);
                folders[i].firstPack = pack;
                pack += folders[i].packs;
            }
            if (in.u1() != 12) throw bad();
            for (Folder f : folders) for (int i = 0; i < f.sizes.length; i++) f.sizes[i] = in.num();
            id = in.u1();
            if (id == 10) {
                long[] c = digests(in, n);
                for (int i = 0; i < n; i++) folders[i].crc = c[i];
                id = in.u1();
            }
            if (id != 0) throw bad();
            id = in.u1();
        }
        for (Folder f : folders) f.files = 1;
        if (id == 8) {
            id = in.u1();
            if (id == 13) {
                for (Folder f : folders) f.files = in.count();
                id = in.u1();
            }
            List<long[]> sizes = new ArrayList<>();
            int unknown = 0;
            for (int k = 0; k < folders.length; k++) {
                Folder f = folders[k];
                long sum = 0;
                for (int i = 0; i < f.files; i++) {
                    long s = f.size() - sum;
                    if (i < f.files - 1) {
                        if (id != 9) throw bad();
                        s = in.num();
                    }
                    if (s < 0) throw bad();
                    sum += s;
                    boolean known = f.files == 1 && f.crc >= 0;
                    if (!known) unknown++;
                    sizes.add(new long[]{k, s, known ? f.crc : -1});
                }
            }
            if (id == 9) id = in.u1();
            while (id != 0) {
                if (id == 10) {
                    long[] c = digests(in, unknown);
                    int j = 0;
                    for (long[] s : sizes) if (s[2] < 0) s[2] = c[j++];
                } else {
                    in.take(in.count());
                }
                id = in.u1();
            }
            subs = sizes;
            id = in.u1();
        } else {
            for (int k = 0; k < folders.length; k++) subs.add(new long[]{k, folders[k].size(), folders[k].crc});
        }
        if (id != 0) throw bad();
    }

    private static long[] digests(In in, int n) {
        BitSet s = in.all(n);
        long[] c = new long[n];
        for (int i = 0; i < n; i++) c[i] = s.get(i) ? le(in.take(4), 0, 4) : -1;
        return c;
    }

    private Folder folder(In in) throws IOException {
        Folder f = new Folder();
        int n = in.count(), ins = 0, outs = 0;
        if (n < 1 || n > 8) throw bad();
        f.coders = new Coder[n];
        boolean complex = false;
        for (int i = 0; i < n; i++) {
            Coder c = f.coders[i] = new Coder();
            int h = in.u1();
            for (byte x : in.take(h & 15)) c.id = c.id << 8 | x & 255;
            int a = 1, b = 1;
            if ((h & 16) != 0) {
                a = in.count();
                b = in.count();
                complex = true;
            }
            ins += a;
            outs += b;
            c.props = (h & 32) != 0 ? in.take(in.count()) : new byte[0];
        }
        int pairs = outs - 1;
        int[] pi = new int[pairs], po = new int[pairs];
        for (int i = 0; i < pairs; i++) {
            pi[i] = in.count();
            po[i] = in.count();
        }
        f.packs = ins - pairs;
        if (f.packs > 1) for (int i = 0; i < f.packs; i++) in.count();
        f.sizes = new long[outs];
        // BCJ2 (קובצי EXE) הוא עם כמה זרמים. לא נתמך, אבל שאר הקבצים בארכיון כן נקראים
        if (complex || f.packs != 1) {
            f.coders[0].id = -1;
            f.order = new int[]{outs - 1};
            boolean[] used = new boolean[outs];
            for (int o : po) used[o] = true;
            for (int i = 0; i < outs; i++) if (!used[i]) f.order[0] = i;
            return f;
        }
        f.order = new int[n];
        // הראשון קורא מהקובץ: הכניסה שלו לא מחוברת לאף יציאה
        int cur = -1;
        for (int i = 0; i < n; i++) {
            boolean bound = false;
            for (int x : pi) bound |= x == i;
            if (!bound) cur = i;
        }
        for (int k = 0; k < n; k++) {
            f.order[k] = cur;
            int next = -1;
            for (int i = 0; i < pairs; i++) if (po[i] == cur) next = pi[i];
            cur = next;
        }
        return f;
    }

    private void header(In in) throws IOException {
        int id = in.u1();
        if (id == 2) {
            while ((id = in.u1()) != 0) in.take(in.count());
            id = in.u1();
        }
        if (id == 3) throw new FileError(FileError.Code.UNSUPPORTED, file);
        if (id == 4) {
            streams(in);
            id = in.u1();
        }
        if (id == 0) return;
        if (id != 5) throw bad();
        int n = in.count();
        String[] names = new String[n];
        long[] times = new long[n];
        BitSet noStream = new BitSet(n), emptyFile = new BitSet(n), anti = new BitSet(n);
        while ((id = in.u1()) != 0) {
            int size = in.count(), end = in.p + size;
            if (id == 14) {
                noStream = in.bits(n);
            } else if (id == 15) {
                emptyFile = in.bits(noStream.cardinality());
            } else if (id == 16) {
                anti = in.bits(noStream.cardinality());
            } else if (id == 17) {
                if (in.u1() != 0) throw bad();
                for (int i = 0; i < n; i++) {
                    StringBuilder s = new StringBuilder();
                    for (char c; (c = (char) (in.u1() | in.u1() << 8)) != 0; ) s.append(c);
                    names[i] = s.toString();
                }
            } else if (id == 20) {
                BitSet has = in.all(n);
                if (in.u1() != 0) throw bad();
                for (int i = 0; i < n; i++) if (has.get(i)) times[i] = le(in.take(8), 0, 8) / 10000 - 11644473600000L;
            }
            in.p = end;
        }
        int sub = 0, empty = 0;
        for (int i = 0; i < n; i++) {
            SEntry e = new SEntry();
            e.path = names[i] == null ? "קובץ " + (i + 1) : clean(names[i]);
            e.time = times[i];
            e.index = i;
            if (noStream.get(i)) {
                e.dir = !emptyFile.get(empty) && !anti.get(empty);
                empty++;
            } else {
                long[] s = subs.get(sub++);
                e.folder = (int) s[0];
                e.size = s[1];
                e.crc = s[2];
                for (Coder c : folders[e.folder].coders) e.locked |= c.id == 0x06F10701L;
            }
            list.add(e);
        }
    }

    @Override public List<Entry> entries() { return list; }

    @Override public void read(Sink s, Job job) throws IOException {
        int i = 0;
        for (; i < list.size() && ((SEntry) list.get(i)).folder < 0; i++) empty(s, list.get(i));
        while (i < list.size()) {
            int folder = ((SEntry) list.get(i)).folder;
            // הקבצים בתיקייה דחוסים ברצף: צריך לעבור על כל מה שלפני מה שמבקשים, אבל לא על מה שאחריו
            int end = i, last = -1;
            List<Boolean> want = new ArrayList<>();
            for (; end < list.size(); end++) {
                SEntry e = (SEntry) list.get(end);
                if (e.folder >= 0 && e.folder != folder) break;
                boolean w = e.folder >= 0 && s.want(e);
                want.add(w);
                if (w) last = end;
            }
            if (last >= 0) {
                InputStream in = open(folders[folder]);
                try {
                    for (int k = i; k <= last; k++) {
                        SEntry e = (SEntry) list.get(k);
                        if (e.folder < 0) continue;
                        InputStream one = new ZipReader.Checked(in, e.size, e.crc, file);
                        if (want.get(k - i)) s.data(e, one);
                        byte[] b = new byte[32768];
                        while (one.read(b) >= 0) job.check();
                    }
                } catch (org.tukaani.xz.XZIOException e) {
                    throw new FileError(FileError.Code.DAMAGED, file, e);
                } finally {
                    in.close();
                }
            }
            for (int k = i; k < end; k++) if (((SEntry) list.get(k)).folder < 0) empty(s, list.get(k));
            i = end;
        }
    }

    private static void empty(Sink s, Entry e) throws IOException {
        if (!e.dir && s.want(e)) s.data(e, new ByteArrayInputStream(new byte[0]));
    }

    private InputStream open(Folder f) throws IOException {
        long at = 32 + packPos;
        for (int i = 0; i < f.firstPack; i++) at += packSizes[i];
        final long from = at, len = packSizes[f.firstPack];
        InputStream in = new BufferedInputStream(new InputStream() {
            long pos = from, left = len;

            @Override public int read() throws IOException {
                byte[] one = new byte[1];
                return read(one, 0, 1) < 0 ? -1 : one[0] & 255;
            }

            @Override public int read(byte[] b, int off, int n) throws IOException {
                if (left <= 0) return -1;
                raf.seek(pos);
                int r = raf.read(b, off, (int) Math.min(n, left));
                if (r > 0) {
                    pos += r;
                    left -= r;
                }
                return r;
            }
        }, 65536);
        try {
            for (int k : f.order) in = decode(in, f.coders[k], f.sizes[k]);
        } catch (OutOfMemoryError e) {
            throw new FileError(FileError.Code.MEMORY, file, e);
        }
        return in;
    }

    private InputStream decode(InputStream in, Coder c, long size) throws IOException {
        byte[] p = c.props;
        if (c.id == 0) return in;
        if (c.id == 0x030101) {
            LZMAInputStream l = new LZMAInputStream(in, size, p[0], fit(le(p, 1, 4)));
            // יש תוכנות שמוסיפות סימן סוף גם כשהגודל ידוע
            l.enableRelaxedEndCondition();
            return l;
        }
        if (c.id == 0x21) {
            int bits = p[0] & 63;
            long dict = bits >= 40 ? 0xFFFFFFFFL : (long) (2 | bits & 1) << bits / 2 + 11;
            return new LZMA2InputStream(in, fit(dict));
        }
        if (c.id == 0x040108) return new InflaterInputStream(new java.io.SequenceInputStream(in, new ByteArrayInputStream(new byte[1])), new Inflater(true));
        FilterOptions o = c.id == 0x03030103 || c.id == 4 ? new X86Options() : c.id == 0x03030205 || c.id == 5 ? new PowerPCOptions() : c.id == 0x03030401 || c.id == 6 ? new IA64Options()
                : c.id == 0x03030501 || c.id == 7 ? new ARMOptions() : c.id == 0x03030701 || c.id == 8 ? new ARMThumbOptions() : c.id == 0x03030805 || c.id == 9 ? new SPARCOptions()
                : c.id == 3 ? new DeltaOptions(p.length > 0 ? (p[0] & 255) + 1 : 1) : null;
        if (o != null) return o.getInputStream(in);
        throw new FileError(c.id == 0x06F10701L ? FileError.Code.LOCKED : FileError.Code.UNSUPPORTED, file);
    }

    /** המילון נטען לזיכרון. בטלפון חלש קובץ שנדחס ב"אולטרה" לא נכנס, ועדיף לומר זאת מראש. */
    private int fit(long dict) throws FileError {
        Runtime r = Runtime.getRuntime();
        long free = r.maxMemory() - r.totalMemory() + r.freeMemory();
        if (dict > Integer.MAX_VALUE - 16 || dict + (4 << 20) > free) throw new FileError(FileError.Code.MEMORY, file);
        return (int) dict;
    }

    @Override public void close() throws IOException { raf.close(); }
}
