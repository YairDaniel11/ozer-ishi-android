package il.ozerishi.files.engine;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.UriPermission;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.SystemClock;
import android.os.storage.StorageManager;
import android.os.storage.StorageVolume;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** אילו אחסונים יש במכשיר, ומה הדרך לכתוב לכל אחד. אובייקט אחד לכל האפליקציה. */
public final class Access implements Storage {
    /** ההגדרה "כתיבה לכרטיס עם root". כבויה עד שהמשתמש מדליק. */
    public interface Settings {
        boolean rootAllowed();
    }

    private static final String[] LEGACY = {"/storage/sdcard1", "/storage/extSdCard", "/mnt/extSdCard", "/mnt/sdcard2", "/mnt/external_sd", "/storage/external_SD"};

    private final Context c;
    private final Settings settings;
    private List<File> roots;
    private long rootsAt;
    /** תוצאת הבדיקה לכל שורש, לדקה */
    private final Map<String, Object[]> writable = new java.util.concurrent.ConcurrentHashMap<>();
    /** בחירת הדרך יכולה לחכות לאישור root, ולכן לא נועלים איתה את roots ואת refresh, שנקראים מהמסך */
    private final Object choosing = new Object();
    private final Map<String, RootDisk> rootDisks = new HashMap<>();

    public Access(Context c, Settings s) {
        this.c = c.getApplicationContext();
        settings = s;
    }

    // ---------- אחסונים ----------

    @Override public synchronized List<File> roots() {
        long now = SystemClock.elapsedRealtime();
        if (roots != null && now - rootsAt < 5000) return roots;
        List<File> out = new ArrayList<>();
        out.add(Environment.getExternalStorageDirectory());
        try {
            if (Build.VERSION.SDK_INT >= 30) {
                for (StorageVolume v : ((StorageManager) c.getSystemService(Context.STORAGE_SERVICE)).getStorageVolumes()) add(out, v.getDirectory());
            }
            File[] l = c.getExternalFilesDirs(null);
            for (File f : l) {
                int i = f == null ? -1 : f.getPath().indexOf("/Android/");
                if (i > 0) add(out, new File(f.getPath().substring(0, i)));
            }
        } catch (Throwable ignored) {
            // יצרנים ישנים מחזירים כאן null או זורקים
        }
        if (Build.VERSION.SDK_INT < 23) for (String p : LEGACY) add(out, new File(p));
        roots = out;
        rootsAt = now;
        return out;
    }

    private static void add(List<File> out, File f) {
        if (f == null || !f.isDirectory() || !f.canRead()) return;
        for (File x : out) if (x.equals(f) || Paths.same(x, f)) return;
        // אותו אחסון בשם אחר (‎/storage/sdcard0 ו-‎/storage/emulated/0): אותו מקום בדיוק ואותן תיקיות
        for (File x : out) {
            if (x.getTotalSpace() != f.getTotalSpace() || x.getUsableSpace() != f.getUsableSpace()) continue;
            String[] a = x.list(), b = f.list();
            if (a != null && b != null && a.length > 0 && java.util.Arrays.asList(a).containsAll(java.util.Arrays.asList(b)) && a.length == b.length) return;
        }
        out.add(f);
    }

    public boolean isCard(File root) {
        List<File> l = roots();
        if (!l.isEmpty() && root.equals(l.get(0))) return Environment.isExternalStorageRemovable();
        try {
            if (Build.VERSION.SDK_INT >= 21) return Environment.isExternalStorageRemovable(root);
        } catch (Throwable ignored) {
        }
        // במכשיר שבו האחסון הראשי הוא הכרטיס, השני הוא הזיכרון הפנימי
        return l.isEmpty() || !Environment.isExternalStorageRemovable();
    }

    /** "זיכרון הטלפון", "כרטיס זיכרון" */
    public String name(File root) {
        boolean card = isCard(root);
        int n = 0, me = 0;
        for (File r : roots()) {
            if (isCard(r) != card) continue;
            n++;
            if (r.equals(root)) me = n;
        }
        return (card ? "כרטיס זיכרון" : "זיכרון הטלפון") + (me > 1 ? " " + me : "");
    }

    /** "זיכרון הטלפון › Download", כמו שאומרים */
    public String place(File f) {
        File r = Paths.root(this, f);
        if (r == null) return f.getPath();
        String in = Paths.inside(this, f);
        return in.length() == 0 ? name(r) : name(r) + " › " + in.replace("/", " › ");
    }

    /** אותו קובץ בנתיב שהאפליקציה מכירה: ‎/sdcard/x הוא ‎/storage/emulated/0/x */
    public File real(File f) {
        if (Paths.root(this, f) != null) return f;
        String p = f.getPath();
        for (String a : new String[]{"/sdcard", "/mnt/sdcard", "/storage/sdcard0", "/storage/emulated/legacy", "/storage/emulated/0", "/storage/self/primary"}) {
            if (!p.equals(a) && !p.startsWith(a + "/")) continue;
            File r = new File(roots().get(0), p.substring(a.length()));
            if (r.exists() || r.getParentFile().isDirectory()) return r;
        }
        return f;
    }

    // ---------- הרשאות ----------

    /** יש הרשאה לראות את הקבצים. מאנדרואיד 11: "גישה לכל הקבצים". */
    public boolean granted() {
        if (Build.VERSION.SDK_INT >= 30) return Environment.isExternalStorageManager();
        return Build.VERSION.SDK_INT < 23 || c.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED;
    }

    /** לקרוא אחרי שההרשאות, ההגדרות או הכרטיס השתנו */
    public synchronized void refresh() {
        roots = null;
        // מעטפת ה-root נשארת: אותו אישור, ולא מעטפת נוספת
        writable.clear();
        if (settings.rootAllowed()) return;
        // כובה בהגדרות: סוגרים. לא מהמסך, כי העתקה שרצה נועלת
        new Thread(new Runnable() {
            @Override public void run() {
                synchronized (choosing) {
                    for (RootDisk d : rootDisks.values()) d.close();
                    rootDisks.clear();
                }
            }
        }, "su-close").start();
    }

    @Override public Disk disk(File f) throws FileError {
        File root = Paths.root(this, f);
        if (root == null) throw new FileError(FileError.Code.READ_ONLY, f);
        if (!granted()) throw new FileError(FileError.Code.NEED_ACCESS, f);
        Object[] known = writable.get(root.getPath());
        if (known != null && SystemClock.elapsedRealtime() - (Long) known[1] < 60000) return (Disk) known[0];
        synchronized (choosing) {
            // מי שחיכה מקבל את מה שכבר נבחר
            known = writable.get(root.getPath());
            if (known != null && SystemClock.elapsedRealtime() - (Long) known[1] < 60000) return (Disk) known[0];
            Disk d = choose(root, f);
            writable.put(root.getPath(), new Object[]{d, SystemClock.elapsedRealtime()});
            return d;
        }
    }

    private Disk choose(File root, File f) throws FileError {
        // יש מכשירי 4.4 שהיצרן פתח בהם את הכרטיס, ולכן מנסים ולא מנחשים לפי הגרסה
        if (probe(root)) return Disk.PLAIN;
        if (Build.VERSION.SDK_INT < 21) {
            if (Build.VERSION.SDK_INT < 19 || !isCard(root) || Environment.MEDIA_MOUNTED_READ_ONLY.equals(state(root))) throw new FileError(FileError.Code.READ_ONLY, f);
            if (!settings.rootAllowed()) throw new FileError(FileError.Code.NEED_ROOT, f);
            RootDisk d = rootDisks.get(root.getPath());
            if (d == null) rootDisks.put(root.getPath(), d = new RootDisk(c.getCacheDir()));
            if (!d.works(root)) throw new FileError(FileError.Code.ROOT_REFUSED, f, new java.io.IOException(d.why));
            return d;
        }
        if (Build.VERSION.SDK_INT < 30) {
            Uri tree = tree(root);
            if (tree == null) throw new FileError(FileError.Code.NEED_CARD, root);
            return new SafDisk(c, root, tree);
        }
        throw new FileError(FileError.Code.READ_ONLY, f);
    }

    private static String state(File root) {
        try {
            return Environment.getStorageState(root);
        } catch (Throwable t) {
            return Environment.MEDIA_UNKNOWN;
        }
    }

    private static boolean probe(File root) {
        File t = new File(root, ".oz-" + Long.toString(System.nanoTime(), 36));
        try {
            return t.createNewFile();
        } catch (Exception e) {
            return false;
        } finally {
            t.delete();
        }
    }

    // ---------- כרטיס באנדרואיד 5 עד 10 ----------

    /** החלון של המערכת לבחירת הכרטיס. את התשובה מעבירים ל-accept. */
    public Intent askCard(File root) {
        if (Build.VERSION.SDK_INT >= 24 && Build.VERSION.SDK_INT < 29) {
            StorageVolume v = ((StorageManager) c.getSystemService(Context.STORAGE_SERVICE)).getStorageVolume(root);
            Intent i = v == null || v.isPrimary() ? null : v.createAccessIntent(null);
            if (i != null) return i;
        }
        if (Build.VERSION.SDK_INT >= 29) {
            StorageVolume v = ((StorageManager) c.getSystemService(Context.STORAGE_SERVICE)).getStorageVolume(root);
            if (v != null) return v.createOpenDocumentTreeIntent();
        }
        return new Intent(Intent.ACTION_OPEN_DOCUMENT_TREE);
    }

    /** true כשנבחר הכרטיס הנכון, מהשורש שלו. אחרת צריך לבקש שוב. */
    public boolean accept(File root, Intent data) {
        Uri u = data == null ? null : data.getData();
        if (u == null || Build.VERSION.SDK_INT < 21) return false;
        try {
            c.getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION);
        } catch (SecurityException e) {
            return false;
        }
        synchronized (this) {
            writable.clear();
        }
        return tree(root) != null;
    }

    private Uri tree(File root) {
        for (UriPermission p : c.getContentResolver().getPersistedUriPermissions()) {
            if (p.isWritePermission() && SafDisk.matches(c, p.getUri(), root)) return p.getUri();
        }
        return null;
    }
}
