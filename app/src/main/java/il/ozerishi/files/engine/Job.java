package il.ozerishi.files.engine;

import java.io.File;

/**
 * פעולה אחת שרצה ברקע: התקדמות, השהיה, ביטול, ומה עושים כששם תפוס.
 * המסך קורא את השדות מתי שנוח לו, והמנוע מעדכן אותם. אפשר לרשת ולהחליף את conflict ואת progress.
 */
public class Job {
    public enum Clash { SKIP, REPLACE, KEEP_BOTH, MERGE, CANCEL }

    public volatile long bytes, totalBytes;
    public volatile int files, totalFiles;
    /** שם הקובץ שמטפלים בו עכשיו */
    public volatile String current = "";
    private volatile boolean cancelled, paused;

    /**
     * כבר יש ביעד פריט באותו שם. נקרא בתהליכון של הפעולה, ומותר לחכות בו לתשובה של המשתמש.
     * REPLACE מעביר את הקיים לסל. MERGE מתאים רק כששניהם תיקיות. ברירת המחדל שומרת את שניהם.
     */
    public Clash conflict(File source, File existing) {
        return Clash.KEEP_BOTH;
    }

    /** נקרא לעתים קרובות בזמן עבודה */
    protected void progress() { }

    /** לקוד מחוץ למנוע שמעדכן את השדות בעצמו */
    public final void tick() throws FileError {
        progress();
        check();
    }

    public final void cancel() {
        cancelled = true;
        synchronized (this) { notifyAll(); }
    }

    public final boolean cancelled() { return cancelled; }

    public final void pause(boolean on) {
        paused = on;
        synchronized (this) { notifyAll(); }
    }

    public final boolean paused() { return paused; }

    /** 0 עד 100, או 1- כשעוד לא ידוע */
    public final int percent() {
        long t = totalBytes;
        if (t > 0) return (int) Math.min(100, bytes * 100 / t);
        return totalFiles > 0 ? Math.min(100, files * 100 / totalFiles) : -1;
    }

    /** עוצר כאן כשהושהה, וזורק CANCELLED כשבוטל. */
    public final void check() throws FileError {
        if (paused && !cancelled) {
            synchronized (this) {
                while (paused && !cancelled) {
                    try {
                        wait(500);
                    } catch (InterruptedException e) {
                        cancelled = true;
                    }
                }
            }
        }
        if (cancelled || Thread.currentThread().isInterrupted()) throw new FileError(FileError.Code.CANCELLED, null);
    }

    final void add(long n) throws FileError {
        bytes += n;
        progress();
        check();
    }
}
