package il.ozerishi.files.engine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * סל המחזור: תיקייה מוסתרת בכל אחסון, משותפת לעוזר ולאפליקציית הקבצים. מה שנמחק באחת מופיע בשתיהן.
 * לכל פריט תיקייה משלו: info (מאיפה ומתי) ו-f (הפריט עצמו, בשמו).
 */
public final class Trash {
    public static final String DIR = ".ozer-trash";
    public static final int DAYS = 30;
    private static final String INFO = "info", DATA = "f";
    private static int counter;

    public static final class Item {
        public String id, name;
        /** איפה הפריט היה */
        public File from;
        /** איפה הוא עכשיו, בתוך הסל */
        public File file;
        public File root;
        public long time, bytes;
        public boolean dir;
    }

    private final Storage storage;

    public Trash(Storage s) {
        storage = s;
    }

    /** מעביר לסל. מחזיר את המזהה בצורה root + "\t" + id, לשימוש בביטול. */
    String put(File f, Job job) throws IOException {
        File root = Paths.root(storage, f);
        if (root == null) throw new FileError(FileError.Code.PROTECTED, f);
        if (!f.exists()) throw new FileError(FileError.Code.GONE, f);
        Disk d = storage.disk(f);
        File bin = new File(root, DIR);
        if (!bin.isDirectory()) {
            d.mkdir(bin);
            try {
                d.create(new File(bin, ".nomedia")).close();
            } catch (IOException ignored) {
            }
        }
        String id = newId(bin);
        File box = new File(bin, id), data = new File(box, DATA), to = new File(data, f.getName());
        Tally t = Tally.of(Collections.singletonList(f), job);
        boolean moved = false;
        try {
            d.mkdir(box);
            OutputStream o = d.create(new File(box, INFO));
            try {
                o.write(("1\n" + System.currentTimeMillis() + "\n" + t.bytes + "\n" + (f.isDirectory() ? "d" : "f") + "\n"
                        + f.getAbsolutePath().substring(root.getAbsolutePath().length() + 1)).getBytes("UTF-8"));
            } finally {
                o.close();
            }
            d.mkdir(data);
            Ops.shift(d, f, to, job);
            moved = true;
        } finally {
            if (!moved && !to.exists()) wipe(d, box);
        }
        return root.getPath() + "\t" + id;
    }

    private static synchronized String newId(File bin) {
        String id;
        do {
            id = Long.toString(System.currentTimeMillis(), 36) + "-" + Integer.toString(++counter, 36);
        } while (new File(bin, id).exists());
        return id;
    }

    /** כל מה שבסל, מהחדש לישן */
    public List<Item> list() {
        List<Item> out = new ArrayList<>();
        for (File root : storage.roots()) {
            File[] l = new File(root, DIR).listFiles();
            if (l == null) continue;
            for (File box : l) {
                Item i = read(root, box);
                if (i != null) out.add(i);
            }
        }
        Collections.sort(out, (a, b) -> Long.compare(b.time, a.time));
        return out;
    }

    Item find(String key) {
        int i = key.indexOf('\t');
        File root = new File(key.substring(0, i));
        return read(root, new File(new File(root, DIR), key.substring(i + 1)));
    }

    private static Item read(File root, File box) {
        if (!box.isDirectory()) return null;
        File[] data = new File(box, DATA).listFiles();
        if (data == null || data.length != 1) return null;
        Item it = new Item();
        it.id = box.getName();
        it.root = root;
        it.file = data[0];
        it.name = data[0].getName();
        it.dir = data[0].isDirectory();
        it.time = box.lastModified();
        it.from = new File(root, it.name);
        try {
            InputStream in = new FileInputStream(new File(box, INFO));
            try {
                ByteArrayOutputStream o = new ByteArrayOutputStream();
                byte[] b = new byte[4096];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
                String[] p = o.toString("UTF-8").split("\n", 5);
                it.time = Long.parseLong(p[1]);
                it.bytes = Long.parseLong(p[2]);
                // נתיב שיוצא מהאחסון לא מתקבל
                if (p[4].length() > 0 && !("/" + p[4] + "/").contains("/../")) it.from = new File(root, p[4]);
            } finally {
                in.close();
            }
        } catch (Exception e) {
            it.bytes = it.dir ? 0 : data[0].length();
        }
        return it;
    }

    /** מחזיר למקום. כשהמקום תפוס, הפריט חוזר בשם פנוי לידו. */
    public File restore(Item it, Job job) throws IOException {
        if (!it.file.exists()) throw new FileError(FileError.Code.GONE, it.from);
        File to = Paths.free(it.from.getParentFile(), it.from.getName());
        Disk d = storage.disk(to);
        d.mkdirs(to.getParentFile());
        Ops.shift(d, it.file, to, job);
        wipe(d, new File(new File(it.root, DIR), it.id));
        return to;
    }

    /** מחיקה לתמיד של פריט מהסל */
    public void purge(Item it) throws IOException {
        File box = new File(new File(it.root, DIR), it.id);
        Ops.erase(storage.disk(box), box, null);
    }

    /** מחיקה לתמיד של כל הסל. מחזיר כמה פריטים נמחקו. */
    public int empty(Job job) throws IOException {
        int n = 0;
        for (Item i : list()) {
            job.check();
            job.current = i.name;
            purge(i);
            n++;
        }
        return n;
    }

    /** מוחק לתמיד מה שנמצא בסל יותר מ-days ימים. בשקט: אחסון שאי אפשר לכתוב אליו נשאר כמו שהוא. */
    public int expire(int days) {
        int n = 0;
        long limit = System.currentTimeMillis() - days * 86400000L;
        for (Item i : list()) {
            // תאריך שבור (שעון המכשיר התאפס) לא מוחק כלום
            if (i.time >= limit || i.time < 1500000000000L) continue;
            try {
                purge(i);
                n++;
            } catch (IOException ignored) {
            }
        }
        return n;
    }

    public long bytes() {
        long n = 0;
        for (Item i : list()) n += i.bytes;
        return n;
    }

    /** מנקה תיקיית פריט שהתרוקנה. לא נוגע בה אם נשאר בה קובץ. */
    private static void wipe(Disk d, File box) {
        String[] left = new File(box, DATA).list();
        if (left != null && left.length > 0) return;
        try {
            if (new File(box, DATA).exists()) d.delete(new File(box, DATA));
            if (new File(box, INFO).exists()) d.delete(new File(box, INFO));
            if (box.exists()) d.delete(box);
        } catch (IOException ignored) {
        }
    }
}
