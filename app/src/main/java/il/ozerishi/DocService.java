package il.ozerishi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import android.os.Process;

import il.ozerishi.files.engine.DocIndex;
import il.ozerishi.files.engine.Job;
import il.ozerishi.files.engine.pdf.PdfBoxText;

/**
 * קריאת המסמכים לחיפוש בתוכם (1.7), בתהליך נפרד (:index): קובץ פגום או כבד מפיל רק אותו, והוא לא נפתח שוב.
 * מתחיל רק אחרי שהמשתמש ביקש פעם אחת לחפש בתוך מסמכים. אחר כך: לפני חיפוש, ובטעינה פעם ביום, כולל הקבצים הגדולים.
 */
public class DocService extends Service {
    static final String BIG = "big";
    private static final String DONE = "il.ozerishi.DOCS_READ", LEFT = "left", FOUND = "found", FAIL = "fail";
    private static final int ID = 47, JOB = 1717;
    /** בזמן חיפוש לא מחכים לקבצים גדולים; הם נקראים בטעינה. */
    private static final long SMALL = 20L << 20;

    private volatile Job job;
    private volatile boolean again;

    static void start(Context c, boolean big) {
        try {
            Intent i = new Intent(c, DocService.class).putExtra(BIG, big);
            if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
            else c.startService(i);
        } catch (Throwable t) {
            Files.log("קריאת מסמכים לא התחילה: " + t);
        }
    }

    /** פעם ביום, בטעינה (מאנדרואיד 5; ב-4.4 בחיבור המטען). */
    static void daily(Context c) {
        if (Build.VERSION.SDK_INT < 21 || !Prefs.docSearch(c)) return;
        try {
            JobScheduler s = (JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE);
            for (JobInfo i : s.getAllPendingJobs()) if (i.getId() == JOB) return;
            s.schedule(new JobInfo.Builder(JOB, new ComponentName(c, Nightly.class)).setRequiresCharging(true).setPeriodic(24 * 3600 * 1000L).setPersisted(true).build());
        } catch (Throwable t) {
            Files.log("קריאת מסמכים בטעינה: " + t);
        }
    }

    /** כיבוי: מה שנקרא נמחק, והמסמכים עצמם לא נפגעים. */
    static void forget(final Context c) {
        c.stopService(new Intent(c, DocService.class));
        if (Build.VERSION.SDK_INT >= 21) ((JobScheduler) c.getSystemService(Context.JOB_SCHEDULER_SERVICE)).cancel(JOB);
        new Thread(new Runnable() {
            @Override public void run() {
                DocIndex x = new DocIndex(c.getApplicationContext());
                try {
                    x.clear();
                } catch (Throwable t) {
                    Files.log("מחיקת אינדקס המסמכים: " + t);
                } finally {
                    x.close();
                }
            }
        }).start();
    }

    @Override public IBinder onBind(Intent i) { return null; }

    @Override public int onStartCommand(Intent i, int flags, int id) {
        if (Build.VERSION.SDK_INT >= 26) {
            try {
                startForeground(ID, note());
            } catch (Throwable t) {
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        if (job != null) {
            again = true;
            return START_NOT_STICKY;
        }
        final Job j = job = new Job();
        final boolean big = i != null && i.getBooleanExtra(BIG, false);
        new Thread(new Runnable() {
            @Override public void run() {
                do {
                    again = false;
                    read(DocService.this, j, big);
                } while (again && !j.cancelled());
                job = null;
                stopSelf();
            }
        }, "docs").start();
        return START_NOT_STICKY;
    }

    @Override public void onDestroy() {
        Job j = job;
        if (j != null) j.cancel();
        super.onDestroy();
    }

    /** קריאה אחת בכל פעם: החיפוש והקריאה בטעינה יכולים להתחיל יחד. */
    static synchronized void read(Context c, final Job j, boolean big) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND);
        long at = System.currentTimeMillis();
        String fail = null;
        DocIndex x = new DocIndex(c);
        try {
            PdfBoxText.connect(c);
            x.update(FileJobs.access(c), big ? 0 : SMALL, j);
        } catch (Throwable t) {
            fail = t.getClass().getSimpleName();
        }
        DocIndex.Stats s = null;
        try {
            s = x.stats();
        } catch (Throwable t) {
            if (fail == null) fail = t.getClass().getSimpleName();
        } finally {
            x.close();
        }
        c.sendBroadcast(new Intent(DONE).setClass(c, Read.class).putExtra(LEFT, s == null ? 0 : s.waiting).putExtra(FOUND, j.files)
                .putExtra(FAIL, fail).putExtra("ms", System.currentTimeMillis() - at).putExtra("s", s == null ? "" : s.ready + "/" + s.scanned + "/" + s.locked + "/" + s.broken));
    }

    private Notification note() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            ((NotificationManager) getSystemService(NOTIFICATION_SERVICE)).createNotificationChannel(new NotificationChannel("docs", "קריאת מסמכים לחיפוש", NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, "docs");
        } else b = new Notification.Builder(this);
        return b.setSmallIcon(R.drawable.ic_notify).setContentTitle("קורא את המסמכים לחיפוש").setOngoing(true).build();
    }

    /** התהליך סיים: רישום ביומן (בלי שמות), ותשובה למי שמחכה. */
    public static class Read extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            String fail = i.getStringExtra(FAIL);
            Files.log("קריאת מסמכים: " + i.getIntExtra(FOUND, 0) + " נקראו ב-" + i.getLongExtra("ms", 0) / 1000 + " שניות, מוכנים/סרוקים/נעולים/פגומים " + i.getStringExtra("s")
                    + ", מחכים " + i.getIntExtra(LEFT, 0) + (fail == null ? "" : ", נעצר: " + fail));
            FilesTalk.read(c, fail);
        }
    }

    /** אנדרואיד 4.4: חיבור המטען. בחדשים - Nightly. */
    public static class Plug extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent i) {
            if (Build.VERSION.SDK_INT < 21 && Prefs.docSearch(c)) start(c, true);
        }
    }

    @android.annotation.TargetApi(21)
    public static class Nightly extends android.app.job.JobService {
        private Job job;

        @Override public boolean onStartJob(final JobParameters p) {
            final Job j = job = new Job();
            new Thread(new Runnable() {
                @Override public void run() {
                    read(Nightly.this, j, true);
                    jobFinished(p, false);
                }
            }, "docs").start();
            return true;
        }

        @Override public boolean onStopJob(JobParameters p) {
            if (job != null) job.cancel();
            return false;
        }
    }
}
