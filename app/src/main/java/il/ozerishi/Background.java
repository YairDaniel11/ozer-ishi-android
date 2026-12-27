package il.ozerishi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;

/**
 * פעולה ברקע: שירות "קדמי" עם סמל קבוע בשורת ההתראות.
 * שומר את התהליך (ואת מודל ההכתבה) בזיכרון, כך שהעוזר נפתח ומקשיב מיד.
 * לחיצה על ההתראה = פתיחה במצב הקשבה.
 * הקשבה רציפה בלי לחיצה לא אפשרית במכשיר עם 2 ליבות (המודל צורך כמעט את כל המעבד).
 */
public class Background extends Service {
    private static final String CHANNEL = "background";
    private static final int ID = 1;

    /** גם האייקון הצף (FloatIcon) צריך תהליך חי - אבל בלי לטעון בשבילו את המודל. */
    private static boolean needed(Context c) {
        return Downloads.active() || NowPlaying.notified() || Prefs.background(c) || FloatIcon.on(c) && FloatIcon.allowed(c);
    }

    /**
     * "ההכתבה מוכנה גם בלי הסמל": שירות רגיל, בלי סמל, עד אנדרואיד 7. מאנדרואיד 8 המערכת עוצרת שירות כזה אחרי דקה,
     * ולכן שם רק לא משחררים את המודל (Core), כל עוד המערכת משאירה את התהליך.
     */
    private static boolean quiet(Context c) {
        return Prefs.keepLoaded(c) && Build.VERSION.SDK_INT < 26;
    }

    private boolean booted, front;
    private static Background running;

    /** ההתקדמות של ההורדות בשורת ההתראה (תהליכון ראשי). */
    static void refresh() {
        Background b = running;
        if (b == null || !b.front) return;
        try {
            ((NotificationManager) b.getSystemService(Context.NOTIFICATION_SERVICE)).notify(ID, b.build());
        } catch (Throwable ignored) {
        }
    }

    @Override public void onDestroy() {
        if (running == this) running = null;
        super.onDestroy();
    }

    /** מפעיל או עוצר את השירות לפי ההגדרה. */
    static void apply(Context c) {
        Intent i = new Intent(c, Background.class);
        try {
            FloatIcon.apply(c);
            if (!needed(c) && !quiet(c)) {
                c.stopService(i);
            } else if (Build.VERSION.SDK_INT >= 26) {
                c.startForegroundService(i);
            } else {
                c.startService(i);
            }
        } catch (Throwable t) {
            Files.log("שירות הרקע לא הופעל: " + t);
        }
    }

    @Override public void onCreate() {
        super.onCreate();
        Files.initLog(this);
        if (needed(this) || !quiet(this)) {
            if (!toFront()) {
                stopSelf();
                return;
            }
        }
        running = this;
        load();
    }

    private boolean toFront() {
        if (front) return true;
        try {
            startForeground(ID, build());
            return front = true;
        } catch (Throwable t) {
            Files.log("שירות הרקע: " + t);
            return false;
        }
    }

    /** טעינת המודל מראש. */
    private void load() {
        if (booted || !Prefs.background(this)) {
            // בלי סמל: לא מיד (הדלקת הטלפון, או שהמערכת הפעילה את השירות שוב), ורק כשיש זיכרון
            if (!booted && quiet(this)) {
                booted = true;
                final Core core = Core.get(this);
                new android.os.Handler().postDelayed(new Runnable() {
                    @Override public void run() { core.loadQuiet(); }
                }, 30 * 1000L);
            }
            return;
        }
        booted = true;
        Core.get(this).boot();
    }

    /** סיבוב המסך: האייקון חוזר לקצה. */
    @Override public void onConfigurationChanged(android.content.res.Configuration n) {
        super.onConfigurationChanged(n);
        FloatIcon.apply(this);
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        String act = intent == null ? null : intent.getAction();
        if (act != null) NowPlaying.act(this, act); // עצור / השהה / הבא, מההתראה
        if (needed(this)) toFront();
        else if (quiet(this)) {
            if (front) stopForeground(true);
            front = false;
            load();
            return START_STICKY;
        } else {
            stopSelf();
            return START_NOT_STICKY;
        }
        load();
        FloatIcon.apply(this);
        refresh();
        return START_STICKY;
    }

    @SuppressWarnings("deprecation")
    private Notification build() {
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            NotificationChannel ch = new NotificationChannel(CHANNEL, "פעולה ברקע", NotificationManager.IMPORTANCE_LOW);
            ch.setShowBadge(false);
            nm.createNotificationChannel(ch);
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
            b.setPriority(Notification.PRIORITY_LOW);
        }
        String down = Downloads.line();
        boolean song = down == null && NowPlaying.notified();
        Intent listen = new Intent(this, down != null ? DownloadsActivity.class : MainActivity.class);
        if (song) listen.setAction(Intent.ACTION_MAIN);
        else if (down == null) listen.setAction(Widget.ACTION_LISTEN);
        else listen.putExtra(DownloadsActivity.ZIM, Downloads.zimRunning());
        listen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        b.setContentTitle("עוזר אישי").setContentText(down != null ? down : "לחץ כדי לדבר");
        if (song) NowPlaying.fill(this, b);
        return b.setSmallIcon(R.drawable.ic_notify)
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(PendingIntent.getActivity(this, 20000, listen, flags))
                .build();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
