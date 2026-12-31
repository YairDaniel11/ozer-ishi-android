package il.ozerishi.files.engine;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** קובץ דחוס פתוח: ZIP או 7Z. */
public abstract class Archive implements Closeable {
    public static class Entry {
        /** הנתיב בתוך הקובץ, עם /, בלי / בסוף */
        public String path;
        public boolean dir, locked;
        /** 1- כשלא ידוע */
        public long size, time;
        int index;

        public String name() { return path.substring(path.lastIndexOf('/') + 1); }
    }

    public interface Sink {
        /** null: לדלג על הפריט */
        boolean want(Entry e) throws IOException;

        void data(Entry e, InputStream in) throws IOException;
    }

    public abstract List<Entry> entries();

    /** עובר על הפריטים לפי הסדר שבקובץ, ונותן את התוכן של מי ש-want ביקש */
    public abstract void read(Sink s, Job job) throws IOException;

    public static boolean supported(String name) {
        String e = Paths.ext(name);
        return e.equals("zip") || e.equals("7z") || e.equals("jar");
    }

    /** לפי התוכן ולא רק לפי השם */
    public static Archive open(File f) throws IOException {
        byte[] h = new byte[6];
        java.io.FileInputStream in = new java.io.FileInputStream(f);
        int n;
        try {
            n = in.read(h);
        } finally {
            in.close();
        }
        if (n >= 6 && h[0] == '7' && h[1] == 'z' && h[2] == (byte) 0xBC && h[3] == (byte) 0xAF) return new SevenZ(f);
        if (n >= 4 && h[0] == 'P' && h[1] == 'K') return new ZipReader(f);
        if (n >= 4 && h[0] == 'R' && h[1] == 'a' && h[2] == 'r') throw new FileError(FileError.Code.UNSUPPORTED, f);
        throw new FileError(FileError.Code.DAMAGED, f);
    }

    static String clean(String p) {
        p = p.replace('\\', '/');
        while (p.startsWith("/")) p = p.substring(1);
        while (p.endsWith("/")) p = p.substring(0, p.length() - 1);
        return p;
    }
}
