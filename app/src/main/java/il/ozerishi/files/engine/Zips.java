package il.ozerishi.files.engine;

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** חילוץ של ZIP ושל 7Z, ויצירת ZIP. אפשר לבטל את שניהם ב-Ops.undo. */
public final class Zips {
    private final Storage storage;
    private final Ops ops;

    public Zips(Storage s, Ops ops) {
        storage = s;
        this.ops = ops;
    }

    /**
     * מחלץ לתיקייה חדשה בתוך dir, בשם הקובץ. only: נתיבים מתוך הארכיון (קובץ או תיקייה שלמה), או null לכולו.
     * אם נעצר באמצע, מה שחולץ נמחק.
     */
    public Ops.Result extract(final File file, File dir, final Collection<String> only, final Job job) {
        final Ops.Result r = new Ops.Result();
        File out = null;
        Disk disk = null;
        boolean ok = false;
        Archive a = null;
        try {
            a = Archive.open(file);
            long total = 0;
            int files = 0;
            boolean locked = false;
            for (Archive.Entry e : a.entries()) {
                if (e.dir || !chosen(e.path, only)) continue;
                total += Math.max(0, e.size);
                files++;
                locked |= e.locked;
            }
            if (locked) throw new FileError(FileError.Code.LOCKED, file);
            job.totalBytes = total;
            job.totalFiles = files;
            disk = storage.disk(new File(dir, "x"));
            disk.mkdirs(dir);
            long room = dir.getUsableSpace();
            if (room > 0 && total + (2 << 20) > room) throw new FileError(FileError.Code.NO_SPACE, dir);
            out = Paths.free(dir, Paths.cleanName(Paths.base(file.getName())));
            disk.mkdir(out);
            final File base = out;
            final Disk d = disk;
            for (Archive.Entry e : a.entries()) if (e.dir && chosen(e.path, only)) d.mkdirs(inside(base, e.path));
            a.read(new Archive.Sink() {
                @Override public boolean want(Archive.Entry e) { return chosen(e.path, only); }

                @Override public void data(Archive.Entry e, InputStream in) throws IOException {
                    job.current = e.name();
                    File f = inside(base, e.path);
                    d.mkdirs(f.getParentFile());
                    f = Paths.free(f.getParentFile(), f.getName());
                    OutputStream o = d.create(f);
                    try {
                        byte[] b = new byte[65536];
                        for (int n; (n = in.read(b)) > 0; ) {
                            o.write(b, 0, n);
                            job.add(n);
                        }
                    } finally {
                        o.close();
                    }
                    d.time(f, e.time);
                    job.files++;
                }
            }, job);
            ok = true;
            r.done = job.files;
            r.now.add(out);
            ops.record(Ops.Type.EXTRACT, "חילוץ של " + file.getName(), Collections.singletonList(out));
        } catch (Throwable t) {
            FileError e = FileError.of(t, file);
            if (e.code == FileError.Code.CANCELLED) r.cancelled = true;
            else r.errors.add(e);
        } finally {
            if (a != null) try { a.close(); } catch (IOException ignored) { }
            if (!ok && out != null) try { Ops.erase(disk, out, null); } catch (IOException ignored) { }
        }
        return r;
    }

    private static boolean chosen(String path, Collection<String> only) {
        if (only == null) return true;
        for (String o : only) if (path.equals(o) || path.startsWith(o + "/")) return true;
        return false;
    }

    /** נתיב מתוך הארכיון, תמיד בתוך התיקייה: ".." ושמות אסורים מוחלפים */
    static File inside(File base, String path) {
        File f = base;
        for (String p : path.split("/")) {
            if (p.length() == 0 || p.equals(".") || p.equals("..")) continue;
            f = new File(f, Paths.cleanName(p));
        }
        return f.equals(base) ? new File(base, "ללא שם") : f;
    }

    /** יוצר target מהקבצים והתיקיות. target לא קיים. */
    public Ops.Result zip(List<File> list, File target, Job job) {
        Ops.Result r = new Ops.Result();
        boolean ok = false;
        Disk d = null;
        File tmp = new File(target.getParentFile(), ".oz" + Long.toString(System.nanoTime(), 36) + ".part");
        try {
            if (!Paths.validName(target.getName())) throw new FileError(FileError.Code.BAD_NAME, target);
            if (target.exists()) throw new FileError(FileError.Code.EXISTS, target);
            Tally t = Tally.of(list, job);
            // ZipOutputStream של אנדרואיד ישן לא יודע ZIP64
            if (t.bytes > 4000000000L || t.files + t.dirs > 65000) throw new FileError(FileError.Code.TOO_BIG, target);
            job.totalBytes = t.bytes;
            job.totalFiles = t.files;
            d = storage.disk(target);
            ZipOutputStream z = new ZipOutputStream(new BufferedOutputStream(d.create(tmp), 65536));
            try {
                for (File f : list) add(z, f, f.getName(), job, new byte[65536]);
            } finally {
                z.close();
            }
            if (!d.rename(tmp, target)) throw new FileError(FileError.Code.READ_ONLY, target);
            ok = true;
            r.done = list.size();
            r.now.add(target);
            ops.record(Ops.Type.ZIP, "יצירת " + target.getName(), new ArrayList<>(r.now));
        } catch (Throwable e) {
            FileError x = FileError.of(e, target);
            if (x.code == FileError.Code.CANCELLED) r.cancelled = true;
            else r.errors.add(x);
        } finally {
            if (!ok && d != null && tmp.exists()) try { d.delete(tmp); } catch (IOException ignored) { }
        }
        return r;
    }

    private static void add(ZipOutputStream z, File f, String path, Job job, byte[] b) throws IOException {
        job.check();
        job.current = f.getName();
        File[] l = f.listFiles();
        if (l != null || f.isDirectory()) {
            ZipEntry e = new ZipEntry(path + "/");
            e.setTime(f.lastModified());
            z.putNextEntry(e);
            z.closeEntry();
            if (l == null) throw new FileError(FileError.Code.NEED_ACCESS, f);
            for (File x : l) add(z, x, path + "/" + x.getName(), job, b);
            return;
        }
        ZipEntry e = new ZipEntry(path);
        e.setTime(f.lastModified());
        // תמונות, סרטונים וקבצים דחוסים כבר דחוסים: דחיסה מהירה בלבד
        Kind k = Kind.of(f.getName());
        boolean packed = k == Kind.IMAGE || k == Kind.VIDEO || k == Kind.AUDIO || k == Kind.APK || k == Kind.ARCHIVE;
        z.setLevel(packed ? Deflater.BEST_SPEED : Deflater.DEFAULT_COMPRESSION);
        z.putNextEntry(e);
        InputStream in = new FileInputStream(f);
        try {
            for (int n; (n = in.read(b)) > 0; ) {
                z.write(b, 0, n);
                job.add(n);
            }
        } finally {
            in.close();
        }
        z.closeEntry();
        job.files++;
    }
}
