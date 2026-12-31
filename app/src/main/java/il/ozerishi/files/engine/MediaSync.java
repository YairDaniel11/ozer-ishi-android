package il.ozerishi.files.engine;

import android.content.ContentResolver;
import android.content.Context;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** מעדכן את הגלריה ואת הנגן אחרי פעולה: מה שזז או נמחק לא יישאר שם כתמונה ריקה. */
public final class MediaSync {
    private MediaSync() { }

    public static void after(Context c, Ops.Result r) {
        if (r == null) return;
        gone(c, r.gone);
        added(c, r.now);
    }

    private static void gone(Context c, Collection<File> l) {
        ContentResolver cr = c.getContentResolver();
        Uri all = MediaStore.Files.getContentUri("external");
        for (File f : l) {
            // רק נתיב שכבר לא קיים: מחיקה מהרשימה של המערכת מוחקת גם את הקובץ, אם הוא עוד שם
            if (f.exists()) continue;
            try {
                String p = f.getPath();
                cr.delete(all, "_data=?", new String[]{p});
                cr.delete(all, "_data LIKE ? ESCAPE '!'", new String[]{p.replace("!", "!!").replace("%", "!%").replace("_", "!_") + "/%"});
            } catch (Throwable ignored) {
            }
        }
    }

    private static void added(Context c, Collection<File> l) {
        List<String> out = new ArrayList<>();
        for (File f : l) walk(f, out, 0);
        if (!out.isEmpty()) {
            try {
                MediaScannerConnection.scanFile(c.getApplicationContext(), out.toArray(new String[0]), null, null);
            } catch (Throwable ignored) {
            }
        }
    }

    private static void walk(File f, List<String> out, int depth) {
        if (out.size() >= 3000 || depth > 20 || f.getName().startsWith(".")) return;
        File[] l = f.listFiles();
        if (l == null) {
            if (f.isFile()) out.add(f.getPath());
            return;
        }
        for (File x : l) walk(x, out, depth + 1);
    }
}
