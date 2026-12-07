package il.ozerishi;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** תזכורות: נשמרות בקובץ פרטי, מתוזמנות ב-AlarmManager, ומתוזמנות מחדש אחרי הפעלה מחדש של המכשיר. */
final class Reminders {
    private Reminders() {}

    static final String EXTRA_TEXT = "reminder_text";
    private static final String CHANNEL = "reminders";

    static final class Item {
        final int id;
        final long at;
        final String text;

        Item(int id, long at, String text) {
            this.id = id;
            this.at = at;
            this.text = text;
        }

        String when(Calendar now) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(at);
            String time = new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(at));
            if (sameDay(c, now)) return "היום ב-" + time;
            Calendar t = (Calendar) now.clone();
            t.add(Calendar.DAY_OF_MONTH, 1);
            if (sameDay(c, t)) return "מחר ב-" + time;
            return new SimpleDateFormat("d/M", Locale.ROOT).format(new Date(at)) + " ב-" + time;
        }

        private static boolean sameDay(Calendar a, Calendar b) {
            return a.get(Calendar.YEAR) == b.get(Calendar.YEAR) && a.get(Calendar.DAY_OF_YEAR) == b.get(Calendar.DAY_OF_YEAR);
        }
    }

    private static File file(Context c) {
        return new File(c.getFilesDir(), "reminders.txt");
    }

    static synchronized List<Item> all(Context c) {
        List<Item> out = new ArrayList<>();
        File f = file(c);
        if (!f.isFile()) return out;
        try {
            for (String line : Files.readUtf8(f).split("\n")) {
                String[] p = line.split("\t", 3);
                if (p.length < 3) continue;
                try {
                    out.add(new Item(Integer.parseInt(p[0]), Long.parseLong(p[1]), p[2]));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (java.io.IOException ignored) {
        }
        return out;
    }

    private static void save(Context c, List<Item> items) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        for (Item i : items) sb.append(i.id).append('\t').append(i.at).append('\t').append(i.text).append('\n');
        Files.writeUtf8(file(c), sb.toString(), false);
    }

    static synchronized Item add(Context c, long at, String text) throws java.io.IOException {
        List<Item> items = all(c);
        int id = 1;
        for (Item i : items) id = Math.max(id, i.id + 1);
        Item it = new Item(id, at, text.replace('\n', ' ').replace('\t', ' ').trim());
        items.add(it);
        save(c, items);
        schedule(c, it);
        return it;
    }

    static synchronized void remove(Context c, int id) {
        List<Item> items = all(c);
        List<Item> keep = new ArrayList<>();
        for (Item i : items) {
            if (i.id == id) cancel(c, i);
            else keep.add(i);
        }
        try {
            save(c, keep);
        } catch (java.io.IOException ignored) {
        }
    }

    static synchronized void clear(Context c) {
        for (Item i : all(c)) cancel(c, i);
        file(c).delete();
    }

    private static PendingIntent pending(Context c, Item it) {
        Intent i = new Intent(c, Receiver.class);
        i.putExtra("id", it.id);
        i.putExtra(EXTRA_TEXT, it.text);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getBroadcast(c, it.id, i, flags);
    }

    private static void schedule(Context c, Item it) {
        AlarmManager am = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        PendingIntent pi = pending(c, it);
        long at = Math.max(it.at, System.currentTimeMillis() + 1000);
        // מאנדרואיד 12 התראה מדויקת דורשת הרשאה מיוחדת; שם מסתפקים בתזמון רגיל
        if (Build.VERSION.SDK_INT >= 31) am.set(AlarmManager.RTC_WAKEUP, at, pi);
        else am.setExact(AlarmManager.RTC_WAKEUP, at, pi);
    }

    private static void cancel(Context c, Item it) {
        ((AlarmManager) c.getSystemService(Context.ALARM_SERVICE)).cancel(pending(c, it));
    }

    /** אחרי הפעלה מחדש של המכשיר - תזמון מחדש של כל התזכורות. */
    static void rescheduleAll(Context c) {
        for (Item i : all(c)) schedule(c, i);
    }

    /** מקבל את ההתראה: מסיר מהרשימה, מציג התראה ופותח את האפליקציה שתקריא את התזכורת. */
    public static final class Receiver extends BroadcastReceiver {
        @Override public void onReceive(Context c, Intent intent) {
            if (Intent.ACTION_BOOT_COMPLETED.equals(intent.getAction())) {
                rescheduleAll(c);
                try {
                    Guard.applyNight(c);
                } catch (Throwable ignored) {
                }
                Background.apply(c);
                return;
            }
            int id = intent.getIntExtra("id", 0);
            String text = intent.getStringExtra(EXTRA_TEXT);
            if (text == null) text = "";
            remove(c, id);
            Files.initLog(c);
            Files.log("תזכורת: " + text);
            notify(c, id, text);
            Intent open = new Intent(c, MainActivity.class);
            open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            open.putExtra(EXTRA_TEXT, text);
            try {
                c.startActivity(open);
            } catch (Throwable ignored) {
                // אנדרואיד חדש חוסם פתיחה מהרקע - ההתראה מספיקה
            }
        }

        @SuppressWarnings("deprecation")
        private static void notify(Context c, int id, String text) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            Notification.Builder b;
            if (Build.VERSION.SDK_INT >= 26) {
                nm.createNotificationChannel(new NotificationChannel(CHANNEL, "תזכורות", NotificationManager.IMPORTANCE_HIGH));
                b = new Notification.Builder(c, CHANNEL);
            } else {
                b = new Notification.Builder(c);
                b.setDefaults(Notification.DEFAULT_ALL);
                b.setPriority(Notification.PRIORITY_HIGH);
            }
            Intent open = new Intent(c, MainActivity.class);
            open.putExtra(EXTRA_TEXT, text);
            int flags = PendingIntent.FLAG_UPDATE_CURRENT;
            if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
            b.setSmallIcon(R.drawable.ic_notify)
                    .setContentTitle("תזכורת")
                    .setContentText(text)
                    .setAutoCancel(true)
                    .setContentIntent(PendingIntent.getActivity(c, 10000 + id, open, flags));
            nm.notify(id, b.build());
        }
    }
}
