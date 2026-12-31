package il.ozerishi.files.engine;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;

/**
 * הכתיבה לאחסון אחד. הקריאה תמיד רגילה (java.io.File); רק הכתיבה שונה: רגילה כאן,
 * דרך החלון של המערכת ב-SafDisk (כרטיס באנדרואיד 5 עד 10), ועם root ב-RootDisk (כרטיס ב-4.4).
 */
public class Disk {
    public static final Disk PLAIN = new Disk();

    /** קובץ חדש. close() זורק חריגה אם התוכן לא הגיע ליעד. */
    public OutputStream create(File f) throws IOException {
        if (f.exists()) throw new FileError(FileError.Code.EXISTS, f);
        return new FileOutputStream(f) {
            private boolean done;

            @Override public void close() throws IOException {
                if (done) return;
                done = true;
                try {
                    getFD().sync();
                } catch (IOException e) {
                    // יש מערכות קבצים בלי sync. כשל בכתיבה עצמה כבר נזרק ב-write
                } finally {
                    super.close();
                }
            }
        };
    }

    public void mkdir(File d) throws IOException {
        if (d.isDirectory()) return;
        if (!d.mkdir() && !d.isDirectory()) throw new FileError(d.exists() ? FileError.Code.EXISTS : FileError.Code.READ_ONLY, d);
    }

    /** שינוי שם או העברה בתוך אותו אחסון. היעד לא קיים. מחזיר false כשצריך להעתיק ולמחוק במקום. */
    public boolean rename(File from, File to) throws IOException {
        return from.renameTo(to);
    }

    /** קובץ, או תיקייה ריקה */
    public void delete(File f) throws IOException {
        if (!f.delete() && f.exists()) throw new FileError(FileError.Code.READ_ONLY, f);
    }

    public void time(File f, long t) {
        if (t > 0) f.setLastModified(t);
    }

    /** העתקה שהדיסק עושה בעצמו. false: המנוע מעתיק דרך create. */
    public boolean copy(File from, File to, Job job) throws IOException {
        return false;
    }

    /** תיקייה עם כל מה שמעליה */
    public final void mkdirs(File d) throws IOException {
        if (d.isDirectory()) return;
        File p = d.getParentFile();
        if (p != null) mkdirs(p);
        mkdir(d);
    }
}
