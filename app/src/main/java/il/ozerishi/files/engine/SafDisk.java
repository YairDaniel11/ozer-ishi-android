package il.ozerishi.files.engine;

import android.annotation.TargetApi;
import android.content.ContentResolver;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.ParcelFileDescriptor;
import android.provider.DocumentsContract;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/** כתיבה לכרטיס באנדרואיד 5 עד 10, דרך האישור שהמשתמש נתן בחלון של המערכת. הקריאה נשארת רגילה. */
@TargetApi(21)
final class SafDisk extends Disk {
    private static final String AUTHORITY = "com.android.externalstorage.documents";
    private final ContentResolver cr;
    private final File root;
    private final Uri tree;
    private final String volume;

    SafDisk(Context c, File root, Uri tree) {
        cr = c.getContentResolver();
        this.root = root;
        this.tree = tree;
        volume = DocumentsContract.getTreeDocumentId(tree);
    }

    /** האישור הוא לשורש של הכרטיס הזה: מזהה הכרטיס, או כשאין התאמה בשם, קובץ בדיקה */
    static boolean matches(Context c, Uri tree, File root) {
        try {
            if (!AUTHORITY.equals(tree.getAuthority())) return false;
            String id = DocumentsContract.getTreeDocumentId(tree);
            if (!id.endsWith(":") || id.startsWith("primary:")) return false;
            if (id.equalsIgnoreCase(root.getName() + ":")) return true;
            // באנדרואיד 5 התיקייה יכולה להיקרא sdcard1 והמזהה אחר
            SafDisk d = new SafDisk(c, root, tree);
            File t = new File(root, ".oz-" + Long.toString(System.nanoTime(), 36));
            d.create(t).close();
            boolean here = t.exists();
            DocumentsContract.deleteDocument(d.cr, d.doc(t));
            return here;
        } catch (Exception e) {
            return false;
        }
    }

    private Uri doc(File f) {
        String p = f.getAbsolutePath(), r = root.getAbsolutePath();
        return DocumentsContract.buildDocumentUriUsingTree(tree, volume + (p.length() <= r.length() ? "" : p.substring(r.length() + 1)));
    }

    private Uri make(File f, String mime) throws IOException {
        if (f.exists()) throw new FileError(FileError.Code.EXISTS, f);
        Uri u;
        try {
            u = DocumentsContract.createDocument(cr, doc(f.getParentFile()), mime, f.getName());
        } catch (Exception e) {
            throw new FileError(FileError.Code.READ_ONLY, f, e);
        }
        if (u == null) throw new FileError(FileError.Code.READ_ONLY, f);
        String id = DocumentsContract.getDocumentId(u);
        // יש גרסאות שמוסיפות סיומת לפי הסוג
        if (!id.substring(Math.max(id.lastIndexOf('/'), id.lastIndexOf(':')) + 1).equals(f.getName())) {
            try {
                Uri n = DocumentsContract.renameDocument(cr, u, f.getName());
                if (n != null) u = n;
            } catch (Exception e) {
                throw new FileError(FileError.Code.BAD_NAME, f, e);
            }
        }
        return u;
    }

    @Override public OutputStream create(File f) throws IOException {
        Uri u = make(f, "application/octet-stream");
        final ParcelFileDescriptor p = cr.openFileDescriptor(u, "w");
        if (p == null) throw new FileError(FileError.Code.READ_ONLY, f);
        return new FileOutputStream(p.getFileDescriptor()) {
            private boolean done;

            @Override public void close() throws IOException {
                if (done) return;
                done = true;
                try {
                    getFD().sync();
                } catch (IOException ignored) {
                } finally {
                    p.close();
                }
            }
        };
    }

    @Override public void mkdir(File d) throws IOException {
        if (!d.isDirectory()) make(d, DocumentsContract.Document.MIME_TYPE_DIR);
    }

    @Override public boolean rename(File from, File to) throws IOException {
        if (to.exists() && !Paths.same(from, to)) return false;
        try {
            File at = from;
            if (!from.getParentFile().equals(to.getParentFile())) {
                if (Build.VERSION.SDK_INT < 24) return false;
                // העברה שומרת על השם, ואם הוא תפוס בתיקיית היעד היא לא אפשרית
                File mid = new File(to.getParentFile(), from.getName());
                if (mid.exists()) return false;
                if (DocumentsContract.moveDocument(cr, doc(from), doc(from.getParentFile()), doc(to.getParentFile())) == null) return false;
                at = mid;
            }
            if (!at.getName().equals(to.getName())) DocumentsContract.renameDocument(cr, doc(at), to.getName());
            return to.exists();
        } catch (Exception e) {
            return to.exists() && !from.exists();
        }
    }

    @Override public void delete(File f) throws IOException {
        // מחיקה כאן מוחקת תיקייה על כל מה שבה, ולכן בודקים שהיא ריקה
        String[] in = f.list();
        if (in != null && in.length > 0) throw new FileError(FileError.Code.READ_ONLY, f);
        try {
            DocumentsContract.deleteDocument(cr, doc(f));
        } catch (Exception e) {
            if (f.exists()) throw new FileError(FileError.Code.READ_ONLY, f, e);
        }
        if (f.exists()) throw new FileError(FileError.Code.READ_ONLY, f);
    }

    /** אין דרך לשנות תאריך */
    @Override public void time(File f, long t) { }
}
