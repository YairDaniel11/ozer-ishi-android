// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/sys/NotifyListener.java (onNotificationPosted)
package il.ozerishi;

import android.app.Notification;
import android.content.ComponentName;
import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Bundle;
import android.os.Parcelable;
import android.provider.Settings;
import android.service.notification.NotificationListenerService;
import android.service.notification.StatusBarNotification;

/**
 * גישה להתראות (המשתמש מאשר בהגדרות המערכת; קיים מאנדרואיד 4.3): כללים כמו "כשמגיעה הודעה מרחל תקריא אותה".
 * שום דבר לא נשמר. כשאין כלל של התראות - יוצאים מיד, בלי לקרוא את ההתראה.
 * כל עוד הגישה פעילה המערכת מחזיקה את התהליך חי - ולכן גם ההאזנה למטען (אנדרואיד 8+) נרשמת מכאן.
 * שדות ההתראה נקראים לפי שמות המפתחות ("android.title"...) - הקבועים עצמם נוספו רק באנדרואיד מאוחר יותר.
 */
public final class NotifyListener extends NotificationListenerService {
    private static final int FLAG_GROUP_SUMMARY = 0x200; // Notification.FLAG_GROUP_SUMMARY (API 20)

    @Override
    public void onCreate() {
        super.onCreate();
        RuleRunner.start(this);
    }

    @Override
    public void onNotificationPosted(StatusBarNotification sbn) {
        try {
            if (sbn == null || sbn.getPackageName().equals(getPackageName()) || sbn.isOngoing()) return;
            if (!Rules.has(new RuleRunner.AndroidHost(this), Rules.NOTIF) && !MacroRunner.has(this, Macros.NOTIF)) return;
            Notification n = sbn.getNotification();
            if (n == null || (n.flags & FLAG_GROUP_SUMMARY) != 0 || n.extras == null) return;
            Bundle x = n.extras;
            String title = str(x.getCharSequence("android.title"));
            if (title == null) title = str(x.getCharSequence("android.conversationTitle"));
            String text = lastMessage(x);
            if (text == null) text = str(x.getCharSequence("android.bigText"));
            if (text == null) text = str(x.getCharSequence("android.text"));
            if (title == null && text == null) return;
            String pkg = sbn.getPackageName();
            String app = label(this, pkg);
            // חבילה \n אפליקציה \n כותרת \n טקסט (Rules.event)
            String data = pkg + "\n" + (app == null ? pkg : app) + "\n" + (title == null ? "" : flat(title)) + "\n"
                    + (text == null ? "" : text);
            RuleRunner.event(this, Rules.NOTIF, data);
        } catch (Throwable e) {
            Files.initLog(this);
            Files.log("כללים: התראה: " + e);
        }
    }

    /** באנדרואיד 4.3-4.4 המתודה מופשטת - חייבים לממש. */
    @Override
    public void onNotificationRemoved(StatusBarNotification sbn) {
    }

    private static String flat(String s) {
        return s.replace('\n', ' ');
    }

    private static String str(CharSequence s) {
        if (s == null) return null;
        String t = s.toString().trim();
        return t.length() == 0 ? null : t;
    }

    /** הודעה אחרונה בשיחה (MessagingStyle, אנדרואיד 7+). */
    private static String lastMessage(Bundle x) {
        Parcelable[] msgs;
        try {
            msgs = x.getParcelableArray("android.messages");
        } catch (Throwable e) {
            return null;
        }
        if (msgs == null || msgs.length == 0) return null;
        Parcelable p = msgs[msgs.length - 1];
        if (p instanceof Bundle) return str(((Bundle) p).getCharSequence("text"));
        return null;
    }

    private static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
            CharSequence l = pm.getApplicationLabel(ai);
            return l == null ? null : l.toString();
        } catch (Throwable e) {
            return null;
        }
    }

    /** האם המשתמש אישר לעוזר גישה להתראות. */
    static boolean allowed(Context c) {
        try {
            String s = Settings.Secure.getString(c.getContentResolver(), "enabled_notification_listeners");
            if (s == null) return false;
            String me = new ComponentName(c, NotifyListener.class).flattenToString();
            for (String x : s.split(":")) if (x.equals(me)) return true;
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** המסך במערכת שבו מאשרים גישה להתראות (קיים מאנדרואיד 4.3; הקבוע הציבורי - מ-5.1). */
    static final String SETTINGS_ACTION = "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS";
}
