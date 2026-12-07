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

    /** מפעיל או עוצר את השירות לפי ההגדרה. */
    static void apply(Context c) {
        Intent i = new Intent(c, Background.class);
        try {
            if (!Prefs.background(c)) {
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
        try {
            startForeground(ID, build());
        } catch (Throwable t) {
            Files.log("שירות הרקע: " + t);
            stopSelf();
            return;
        }
        Core.get(this).boot(); // טעינת המודל מראש
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Prefs.background(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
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
        Intent listen = new Intent(this, MainActivity.class);
        listen.setAction(Widget.ACTION_LISTEN);
        listen.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return b.setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("עוזר אישי")
                .setContentText("לחץ כדי לדבר")
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(PendingIntent.getActivity(this, 20000, listen, flags))
                .build();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }
}
