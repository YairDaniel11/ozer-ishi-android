package il.ozerishi;

import android.content.Context;
import android.os.PowerManager;

import java.io.File;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import il.ozerishi.AssistantBase.Action;
import il.ozerishi.AssistantBase.Reply;
import il.ozerishi.files.engine.Access;
import il.ozerishi.files.engine.FileError;
import il.ozerishi.files.engine.Job;
import il.ozerishi.files.engine.MediaSync;
import il.ozerishi.files.engine.Ops;
import il.ozerishi.files.engine.Undo;

/**
 * הפעולות על קבצים (1.7), דרך המנוע המשותף עם אפליקציית הקבצים (il.ozerishi.files.engine). פעולה אחת בכל פעם.
 * מה שנגמר מהר נענה מיד; העתקה ארוכה ממשיכה ברקע, והתשובה מגיעה לשיחה כשהיא מסתיימת.
 */
final class FileJobs {
    private FileJobs() { }

    private static final long QUICK = 5000;
    private static Access access;
    private static Ops ops;
    private static volatile Job running;
    private static volatile String title;

    static synchronized Access access(Context c) {
        if (access == null) {
            final Context app = c.getApplicationContext();
            access = new Access(app, new Access.Settings() {
                @Override public boolean rootAllowed() { return Prefs.rootCard(app); }
            });
        }
        return access;
    }

    static synchronized Ops ops(Context c) {
        if (ops == null) {
            ops = new Ops(access(c), new Undo(new File(c.getApplicationContext().getFilesDir(), "files-undo")));
            try {
                int n = ops.trash.expire(il.ozerishi.files.engine.Trash.DAYS);
                if (n > 0) Files.log("סל המחזור: נמחקו " + n + " פריטים ישנים");
            } catch (Throwable t) {
                Files.log("סל המחזור: " + t);
            }
        }
        return ops;
    }

    interface Work {
        Ops.Result run(Ops o, Job job);
    }

    interface Then {
        Reply done(Ops.Result r);
    }

    /** what = "מעתיק", לתשובת הביניים. then בונה את התשובה כשהפעולה נגמרה. */
    static Reply run(final Context c, final String what, final Work w, final Then then) {
        if (running != null) return AssistantBase.fail("עוד לא סיימתי: " + title + ". אפשר לומר \"עצור את הפעולה\".");
        final Job job = new Job();
        running = job;
        title = what;
        final Reply[] out = new Reply[1];
        final boolean[] late = new boolean[1];
        final CountDownLatch end = new CountDownLatch(1);
        final Context app = c.getApplicationContext();
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                PowerManager.WakeLock wl = null;
                Reply r;
                try {
                    wl = ((PowerManager) app.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ozer:files");
                    wl.acquire(3 * 3600 * 1000L);
                    Ops.Result res = w.run(ops(app), job);
                    log(what, res);
                    if (res != null) MediaSync.after(app, res);
                    r = then.done(res);
                } catch (Throwable e) {
                    Files.log("קבצים, " + what + ": " + e);
                    r = AssistantBase.fail("הפעולה לא הצליחה. " + FileError.of(e, null).say());
                } finally {
                    running = null;
                    if (wl != null && wl.isHeld()) wl.release();
                }
                synchronized (late) {
                    if (r.title == null) r.title = FilesTalk.TITLE;
                    if (late[0]) Core.get(app).deliver(r);
                    else out[0] = r;
                }
                end.countDown();
            }
        }, "files");
        t.start();
        try {
            end.await(QUICK, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ignored) {
        }
        synchronized (late) {
            if (out[0] != null) return out[0];
            late[0] = true;
        }
        Reply r = new Reply(what + "... אכתוב כאן כשאסיים.");
        r.title = FilesTalk.TITLE;
        return r.act(Action.Kind.ASK, "עצור", "עצור את הפעולה");
    }

    static boolean busy() {
        return running != null;
    }

    static Reply stop() {
        Job j = running;
        if (j == null) return new Reply("אין עכשיו פעולה על קבצים.");
        j.cancel();
        return new Reply("עוצר. מה שכבר הועתק נשאר, ואפשר לבטל אותו.");
    }

    static Reply progress() {
        Job j = running;
        if (j == null) return new Reply("אין עכשיו פעולה על קבצים.");
        int p = j.percent();
        return new Reply(title + (p >= 0 ? ": " + p + " אחוז" : "") + ".");
    }

    /** ביומן: כמה וסיבות, בלי שמות קבצים. */
    private static void log(String what, Ops.Result r) {
        StringBuilder b = new StringBuilder("קבצים, " + what.split(" ")[0] + ": ");
        if (r == null) b.append("אין מה לעשות");
        else {
            b.append(r.done).append(" הצליחו");
            if (r.cancelled) b.append(", נעצר");
            for (int i = 0; i < r.errors.size() && i < 5; i++) b.append(", ").append(r.errors.get(i).code);
        }
        Files.log(b.toString());
    }

    /** מה לא הצליח ולמה, במשפט אחד לכל סיבה. */
    static String errors(List<FileError> l) {
        StringBuilder b = new StringBuilder();
        java.util.Set<FileError.Code> seen = new java.util.HashSet<>();
        for (FileError e : l) if (seen.add(e.code)) b.append(b.length() > 0 ? "\n" : "").append(e.say());
        return b.toString();
    }
}
