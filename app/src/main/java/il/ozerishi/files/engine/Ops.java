package il.ozerishi.files.engine;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.zip.CRC32;

/**
 * הפעולות על קבצים: העתקה, העברה, מחיקה לסל, שינוי שם, תיקייה חדשה וביטול. לא מהתהליכון הראשי.
 * אף פעולה לא דורסת קובץ קיים: מה שהוחלף עובר לסל. בהעברה בין אחסונים המקור נמחק רק אחרי שהעותק נקרא מחדש ונמצא זהה.
 */
public final class Ops {
    public enum Type { COPY, MOVE, DELETE, RENAME, FOLDER, EXTRACT, ZIP }

    /** מה יצא מהפעולה. גם כשיש שגיאות, מה שהצליח נשאר ואפשר לבטל אותו. */
    public static final class Result {
        /** כמה פריטים מהרשימה שביקשו הצליחו, וכמה דולגו לפי הבחירה */
        public int done, skipped;
        /** מה נוצר או איפה הפריטים עכשיו */
        public final List<File> now = new ArrayList<>();
        /** מה כבר לא נמצא במקומו */
        public final List<File> gone = new ArrayList<>();
        public final List<FileError> errors = new ArrayList<>();
        public boolean cancelled;

        public boolean ok() { return errors.isEmpty() && !cancelled; }
    }

    private static final int BUF = 128 * 1024;
    /** מספיק מקום לעותק, ועוד קצת */
    private static final long SPARE = 2 * 1024 * 1024;

    private final Storage storage;
    private final Undo undo;
    public final Trash trash;

    public Ops(Storage s, Undo u) {
        storage = s;
        undo = u;
        trash = new Trash(s);
    }

    public Undo undoLog() { return undo; }

    // ---------- הפעולות ----------

    public Result copy(List<File> list, File dir, Job job) {
        return transfer(list, dir, job, false);
    }

    public Result move(List<File> list, File dir, Job job) {
        return transfer(list, dir, job, true);
    }

    private Result transfer(List<File> list, File dir, Job job, boolean move) {
        Result r = new Result();
        Undo.Entry u = entry(move ? Type.MOVE : Type.COPY, list, move ? "העברה של " : "העתקה של ");
        try {
            Disk to = storage.disk(new File(dir, "x"));
            if (!dir.isDirectory()) to.mkdirs(dir);
            // בהעברה בתוך אותו אחסון לא מעתיקים, ולכן לא צריך מקום
            List<File> heavy = new ArrayList<>();
            for (File f : list) if (!move || !sameRoot(f, dir)) heavy.add(f);
            Tally t = Tally.of(heavy, job);
            job.totalBytes = t.bytes * (move ? 2 : 1);
            job.totalFiles = heavy.isEmpty() ? list.size() : t.files;
            long room = dir.getUsableSpace();
            if (room > 0 && t.bytes > 0 && t.bytes + SPARE > room) throw new FileError(FileError.Code.NO_SPACE, dir);
        } catch (Throwable e) {
            return fail(r, e, dir);
        }
        for (File f : list) {
            try {
                job.check();
                job.current = f.getName();
                if (!f.exists()) throw new FileError(FileError.Code.GONE, f);
                if (move) Paths.allow(storage, f);
                if (f.isDirectory() && Paths.within(f, dir)) throw new FileError(FileError.Code.INSIDE_ITSELF, f);
                if (move && Paths.same(f.getAbsoluteFile().getParentFile(), dir)) {
                    r.skipped++;
                    continue;
                }
                if (put(f, new File(dir, f.getName()), job, move, r, u)) r.done++;
                else r.skipped++;
            } catch (Throwable e) {
                fail(r, e, f);
                if (r.cancelled || r.errors.size() > 200 || fatal(r)) break;
            }
        }
        finish(u);
        return r;
    }

    /** מניח פריט אחד ביעד. false: דולג. */
    private boolean put(File from, File to, Job job, boolean move, Result r, Undo.Entry u) throws IOException {
        Disk d = storage.disk(to);
        if (to.exists()) {
            Job.Clash c = Paths.same(from, to) ? Job.Clash.KEEP_BOTH : job.conflict(from, to);
            job.check();
            if (c == Job.Clash.MERGE && !(from.isDirectory() && to.isDirectory())) c = Job.Clash.KEEP_BOTH;
            switch (c) {
                case CANCEL:
                    job.cancel();
                    job.check();
                case SKIP:
                    return false;
                case REPLACE:
                    Paths.allow(storage, to);
                    if (Paths.within(to, from)) throw new FileError(FileError.Code.INSIDE_ITSELF, from);
                    u.trashed(trash.put(to, job));
                    break;
                case MERGE:
                    File[] l = from.listFiles();
                    if (l == null) throw new FileError(FileError.Code.NEED_ACCESS, from);
                    boolean all = true;
                    for (File x : l) all &= put(x, new File(to, x.getName()), job, move, r, u);
                    // תיקיית המקור נמחקת רק כשהתרוקנה
                    String[] left = move && all ? from.list() : null;
                    if (left != null && left.length == 0) {
                        storage.disk(from).delete(from);
                        r.gone.add(from);
                    }
                    return true;
                default:
                    to = Paths.free(to.getParentFile(), to.getName());
            }
        }
        if (!move) {
            copyTree(d, from, to, job, false);
            u.made(to);
        } else {
            Disk s = storage.disk(from);
            if (!(sameRoot(from, to) && s.rename(from, to))) {
                copyTree(d, from, to, job, true);
                // מכאן העותק שלם ובדוק. מחיקת המקור לא נעצרת באמצע בגלל ביטול
                u.moved(from, to);
                r.now.add(to);
                r.gone.add(from);
                erase(s, from, null);
                return true;
            }
            job.files++;
            u.moved(from, to);
            r.gone.add(from);
        }
        r.now.add(to);
        return true;
    }

    /** מחיקה לסל המחזור. לשאול את המשתמש לפני הקריאה. */
    public Result delete(List<File> list, Job job) {
        Result r = new Result();
        Undo.Entry u = entry(Type.DELETE, list, "מחיקה של ");
        job.totalFiles = list.size();
        for (File f : list) {
            try {
                job.check();
                job.current = f.getName();
                Paths.allow(storage, f);
                u.trashed(trash.put(f, job));
                r.gone.add(f);
                r.done++;
                job.files++;
            } catch (Throwable e) {
                fail(r, e, f);
                if (r.cancelled || fatal(r)) break;
            }
        }
        finish(u);
        return r;
    }

    /** מחיקה לתמיד, בלי סל ובלי ביטול. לשאול את המשתמש במפורש לפני הקריאה. */
    public Result deleteForever(List<File> list, Job job) {
        Result r = new Result();
        job.totalFiles = list.size();
        for (File f : list) {
            try {
                job.check();
                job.current = f.getName();
                Paths.allow(storage, f);
                erase(storage.disk(f), f, job);
                r.gone.add(f);
                r.done++;
                job.files++;
            } catch (Throwable e) {
                fail(r, e, f);
                if (r.cancelled || fatal(r)) break;
            }
        }
        return r;
    }

    /** השם החדש כולל סיומת. */
    public Result rename(File f, String name) {
        return renameAll(Collections.singletonList(f), Collections.singletonList(name), new Job());
    }

    /**
     * שינוי שם לכמה קבצים יחד, שם חדש לכל אחד לפי הסדר. גם כשהשמות מתחלפים ביניהם (א' ל-ב', ב' ל-א').
     * נבדק כולו לפני שמתחילים: אם שם אחד תפוס או לא תקין, שום דבר לא משתנה.
     */
    public Result renameAll(List<File> list, List<String> names, Job job) {
        return renameAll(list, names, job, true);
    }

    private Result renameAll(List<File> list, List<String> names, Job job, boolean log) {
        Result r = new Result();
        Undo.Entry u = entry(Type.RENAME, list, "שינוי שם של ");
        job.totalFiles = list.size();
        List<File> targets = new ArrayList<>();
        java.util.Set<String> used = new java.util.HashSet<>(), old = new java.util.HashSet<>();
        try {
            for (File f : list) old.add(key(f));
            for (int i = 0; i < list.size(); i++) {
                File f = list.get(i);
                if (!f.exists()) throw new FileError(FileError.Code.GONE, f);
                Paths.allow(storage, f);
                if (!Paths.validName(names.get(i))) throw new FileError(FileError.Code.BAD_NAME, f);
                File t = new File(f.getParentFile(), names.get(i));
                // אחסון של טלפון לא מבחין בין אותיות גדולות לקטנות
                if (!used.add(key(t)) || t.exists() && !old.contains(key(t))) throw new FileError(FileError.Code.EXISTS, t);
                targets.add(t);
            }
        } catch (Throwable e) {
            return fail(r, e, null);
        }
        // מי שהשם שלו נדרש לאחר מהרשימה מפנה אותו קודם, דרך שם זמני
        List<File> held = new ArrayList<>(list);
        for (int i = 0; i < list.size(); i++) {
            File f = list.get(i), t = targets.get(i);
            try {
                if (f.getName().equals(t.getName()) || !used.contains(key(f))) continue;
                File tmp = new File(f.getParentFile(), ".oz" + Integer.toHexString(i) + "-" + Long.toString(System.nanoTime(), 36));
                step(f, tmp);
                held.set(i, tmp);
            } catch (Throwable e) {
                fail(r, e, f);
            }
        }
        for (int i = 0; i < list.size(); i++) {
            File f = list.get(i), t = targets.get(i), h = held.get(i);
            job.current = f.getName();
            try {
                if (h.getName().equals(t.getName())) {
                    r.skipped++;
                    continue;
                }
                if (t.exists()) throw new FileError(FileError.Code.EXISTS, t);
                step(h, t);
                u.moved(f, t);
                r.now.add(t);
                r.gone.add(f);
                r.done++;
                job.files++;
            } catch (Throwable e) {
                fail(r, e, f);
                try {
                    if (h != f && !f.exists()) step(h, f);
                } catch (Throwable ignored) {
                }
            }
        }
        if (log) finish(u);
        return r;
    }

    private static String key(File f) {
        return f.getAbsolutePath().toLowerCase(java.util.Locale.ROOT);
    }

    private void step(File a, File b) throws IOException {
        if (!storage.disk(a).rename(a, b)) throw new FileError(FileError.Code.READ_ONLY, a);
    }

    public Result newFolder(File dir, String name) {
        Result r = new Result();
        File f = new File(dir, name);
        try {
            if (!Paths.validName(name)) throw new FileError(FileError.Code.BAD_NAME, f);
            if (f.exists()) throw new FileError(FileError.Code.EXISTS, f);
            storage.disk(f).mkdirs(f);
            Undo.Entry u = new Undo.Entry();
            u.type = Type.FOLDER;
            u.time = System.currentTimeMillis();
            u.title = "יצירת התיקייה " + name;
            u.made(f);
            undo.add(u);
            r.now.add(f);
            r.done = 1;
        } catch (Throwable e) {
            fail(r, e, f);
        }
        return r;
    }

    /** מבטל את הפעולה האחרונה. null כשאין מה לבטל. מה שלא חזר נמצא ב-errors. */
    public Result undo(Job job) {
        Undo.Entry e = undo.last();
        if (e == null) return null;
        Result r = new Result();
        job.totalFiles = e.steps.size();
        if (e.type == Type.RENAME) {
            // שמות שהתחלפו ביניהם חוזרים יחד
            List<File> l = new ArrayList<>();
            List<String> names = new ArrayList<>();
            for (String[] s : e.steps) {
                l.add(new File(s[2]));
                names.add(new File(s[1]).getName());
            }
            r = renameAll(l, names, job, false);
            if (r.done > 0) undo.drop(e);
            return r;
        }
        for (int i = e.steps.size() - 1; i >= 0; i--) {
            String[] s = e.steps.get(i);
            File f = new File(s[1]);
            try {
                job.check();
                if (s[0].equals("T")) {
                    Trash.Item it = trash.find(s[1]);
                    if (it == null) throw new FileError(FileError.Code.GONE, null);
                    job.current = it.name;
                    r.now.add(trash.restore(it, job));
                } else if (s[0].equals("M")) {
                    File to = new File(s[2]);
                    job.current = to.getName();
                    if (!to.exists()) throw new FileError(FileError.Code.GONE, to);
                    if (f.exists() && !Paths.same(f, to)) throw new FileError(FileError.Code.EXISTS, f);
                    Disk d = storage.disk(f);
                    d.mkdirs(f.getParentFile());
                    if (!(sameRoot(f, to) && storage.disk(to).rename(to, f))) {
                        copyTree(d, to, f, job, true);
                        erase(storage.disk(to), to, null);
                    }
                    r.now.add(f);
                    r.gone.add(to);
                } else if (f.exists()) {
                    job.current = f.getName();
                    String[] in = f.list();
                    // תיקייה ריקה נמחקת. מה שהועתק או חולץ עובר לסל, למקרה שהוא השתנה מאז
                    if (in != null && in.length == 0) storage.disk(f).delete(f);
                    else trash.put(f, job);
                    r.gone.add(f);
                }
                r.done++;
                job.files++;
            } catch (Throwable x) {
                fail(r, x, f);
                if (r.cancelled) break;
            }
        }
        // ביטול שלא הצליח בכלל נשאר ביומן, ואפשר לנסות שוב
        if (r.done > 0 || r.ok()) undo.drop(e);
        return r;
    }

    // ---------- כלים ----------

    private static Undo.Entry entry(Type type, List<File> l, String verb) {
        Undo.Entry u = new Undo.Entry();
        u.type = type;
        u.time = System.currentTimeMillis();
        u.title = verb + (l.size() == 1 ? l.get(0).getName() : l.size() + " פריטים");
        return u;
    }

    /** רישום פעולה שיצרה קבצים מחוץ למחלקה הזאת (חילוץ, יצירת ZIP), כדי שאפשר יהיה לבטל אותה. */
    public void record(Type type, String title, List<File> made) {
        Undo.Entry u = new Undo.Entry();
        u.type = type;
        u.time = System.currentTimeMillis();
        u.title = title;
        for (File f : made) u.made(f);
        finish(u);
    }

    private void finish(Undo.Entry u) {
        if (!u.empty()) undo.add(u);
    }

    private static Result fail(Result r, Throwable e, File f) {
        FileError x = FileError.of(e, f);
        if (x.code == FileError.Code.CANCELLED) r.cancelled = true;
        else r.errors.add(x);
        return r;
    }

    /** אין טעם להמשיך לפריט הבא */
    private static boolean fatal(Result r) {
        switch (r.errors.get(r.errors.size() - 1).code) {
            case NO_SPACE: case NEED_CARD: case NEED_ROOT: case ROOT_REFUSED: case NEED_ACCESS: return true;
            default: return false;
        }
    }

    private boolean sameRoot(File a, File b) {
        File x = Paths.root(storage, a), y = Paths.root(storage, b);
        return x != null && x.equals(y);
    }

    /** העברה בתוך אחסון אחד; כשהמערכת לא יודעת להעביר, מעתיקים, בודקים ומוחקים. */
    static void shift(Disk d, File from, File to, Job job) throws IOException {
        if (d.rename(from, to)) return;
        copyTree(d, from, to, job == null ? new Job() : job, true);
        erase(d, from, null);
    }

    /** מוחק לתמיד קובץ או תיקייה על כל מה שבה. */
    static void erase(Disk d, File f, Job job) throws IOException {
        if (job != null) job.check();
        if (!link(f)) {
            File[] l = f.listFiles();
            if (l != null) for (File x : l) erase(d, x, job);
        }
        d.delete(f);
    }

    /** קישור לתיקייה אחרת: מוחקים את הקישור ולא את מה שהוא מצביע עליו */
    private static boolean link(File f) {
        try {
            File p = f.getAbsoluteFile().getParentFile();
            File c = p == null ? f : new File(p.getCanonicalFile(), f.getName());
            // הבדל באותיות גדולות וקטנות באחסון של טלפון הוא לא קישור
            return !c.getCanonicalPath().equalsIgnoreCase(c.getAbsolutePath());
        } catch (IOException e) {
            return true;
        }
    }

    /** מעתיק ליעד שלא קיים. אם נעצר באמצע, מה שנוצר נמחק והמקור לא נפגע. */
    private static void copyTree(Disk d, File from, File to, Job job, boolean verify) throws IOException {
        if (from.isFile()) {
            copyFile(d, from, to, job, verify);
            return;
        }
        boolean ok = false;
        d.mkdir(to);
        try {
            File[] l = from.listFiles();
            if (l == null) throw new FileError(from.exists() ? FileError.Code.NEED_ACCESS : FileError.Code.GONE, from);
            for (File x : l) copyTree(d, x, new File(to, x.getName()), job, verify);
            d.time(to, from.lastModified());
            ok = true;
        } finally {
            if (!ok) {
                try {
                    erase(d, to, null);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static void copyFile(Disk d, File from, File to, Job job, boolean verify) throws IOException {
        job.current = from.getName();
        job.check();
        long size = from.length(), time = from.lastModified();
        File tmp = new File(to.getParentFile(), ".oz" + Long.toString(System.nanoTime(), 36) + ".part");
        boolean ok = false;
        try {
            long crc;
            long before = job.bytes;
            if (d.copy(from, tmp, job)) {
                job.bytes = before + size;
                crc = verify ? crc(from, null) : 0;
            } else {
                crc = pump(d, from, tmp, job);
            }
            if (from.length() != size || from.lastModified() != time) throw new FileError(FileError.Code.CHANGED, from);
            if (tmp.length() != size) throw new FileError(FileError.Code.NOT_SAME, from);
            if (verify && crc(tmp, job) != crc) throw new FileError(FileError.Code.NOT_SAME, from);
            if (!d.rename(tmp, to)) throw new FileError(FileError.Code.READ_ONLY, to);
            ok = true;
            d.time(to, time);
            job.files++;
            job.progress();
        } catch (IOException e) {
            throw e instanceof FileError ? e : FileError.of(e, size > 4294967295L && tmp.length() >= 4294901760L ? null : from);
        } finally {
            if (!ok && tmp.exists()) {
                try {
                    d.delete(tmp);
                } catch (IOException ignored) {
                }
            }
        }
    }

    private static long pump(Disk d, File from, File to, Job job) throws IOException {
        CRC32 crc = new CRC32();
        InputStream in = new FileInputStream(from);
        try {
            OutputStream out = d.create(to);
            boolean ok = false;
            try {
                byte[] b = new byte[BUF];
                for (int n; (n = in.read(b)) > 0; ) {
                    out.write(b, 0, n);
                    crc.update(b, 0, n);
                    job.add(n);
                }
                ok = true;
            } finally {
                if (ok) {
                    out.close();
                } else {
                    try {
                        out.close();
                    } catch (IOException ignored) {
                    }
                }
            }
        } finally {
            in.close();
        }
        return crc.getValue();
    }

    private static long crc(File f, Job job) throws IOException {
        CRC32 crc = new CRC32();
        InputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[BUF];
            for (int n; (n = in.read(b)) > 0; ) {
                crc.update(b, 0, n);
                if (job != null) job.add(n);
            }
        } finally {
            in.close();
        }
        return crc.getValue();
    }
}
