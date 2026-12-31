package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.os.Build;
import android.os.Bundle;
import android.os.UserManager;
import android.provider.Settings;

import java.util.List;
import java.util.Locale;

import org.xmlpull.v1.XmlPullParser;

/**
 * מכשיר שהגרסה שלו חסמה את ה-WiFi (מכשירים מסוננים): העוזר לא מדליק אותו ולא פותח את המסך שלו, כי זו פריצת סינון
 * (בקשת המשתמש, 31.12.2026). עד אנדרואיד 9 setWifiEnabled עובד גם כשהמסך הוסר מההגדרות, ולכן בודקים לפניו.
 * הסימנים: אין מסך פעיל ל-ACTION_WIFI_SETTINGS, או הגבלה של מנהל המכשיר (no_config_wifi).
 * גרסה שרק הסתירה את השורה והשאירה את המסך לא מזוהה: התוצאה נרשמת ביומן, ולא מנחשים לפיה.
 */
final class WifiGuard {
    private WifiGuard() {
    }

    static final int OK = 0, BLOCKED = 1, NONE = 2;
    static final String BLOCKED_TEXT = "אני לא יכול לפתוח את ה-WiFi במכשיר הזה: הגרסה של המכשיר חסומה, וזו פריצת סינון.";
    static final String NONE_TEXT = "אין WiFi במכשיר הזה.";

    /** radio = יש רכיב WiFi לפי המערכת. מסך קיים בלי הצהרה על רכיב: סומכים על המסך. */
    static int decide(boolean radio, boolean screen, boolean restricted) {
        if (restricted) return BLOCKED;
        if (screen) return OK;
        return radio ? BLOCKED : NONE;
    }

    /** null = מותר להדליק ולפתוח; אחרת ההודעה למשתמש. */
    static String refuse(Context c) {
        int s = check(c);
        return s == BLOCKED ? BLOCKED_TEXT : s == NONE ? NONE_TEXT : null;
    }

    static int check(Context c) {
        try {
            PackageManager pm = c.getPackageManager();
            boolean radio = pm.hasSystemFeature(PackageManager.FEATURE_WIFI)
                    && c.getApplicationContext().getSystemService(Context.WIFI_SERVICE) != null;
            ActivityInfo on = screen(pm, false), any = on != null ? on : screen(pm, true);
            boolean restricted = restricted(c);
            int s = decide(radio, on != null, restricted);
            // שורה אחת, בלי שמות רשתות
            Files.log("בדיקת WiFi: מסך " + (on != null ? "קיים" : any != null ? "מושבת" : "חסר")
                    + (any != null ? " (" + any.packageName + "/" + any.name.substring(any.name.lastIndexOf('.') + 1) + ")" : "")
                    + ", שורה בהגדרות " + row(c, pm) + ", רכיב " + (radio ? "יש" : "אין") + ", הגבלה " + (restricted ? "יש" : "אין")
                    + " - " + (s == OK ? "מותר" : s == BLOCKED ? "חסום" : "אין WiFi"));
            return s;
        } catch (Throwable t) {
            Files.log("בדיקת WiFi נכשלה: " + t);
            return OK;
        }
    }

    /** המסך שמטפל בהגדרות ה-WiFi. disabled = לחפש גם מסכים מושבתים (רק ליומן). */
    @SuppressWarnings("deprecation")
    private static ActivityInfo screen(PackageManager pm, boolean disabled) {
        List<ResolveInfo> l = pm.queryIntentActivities(new Intent(Settings.ACTION_WIFI_SETTINGS),
                disabled ? PackageManager.GET_DISABLED_COMPONENTS : 0);
        if (l == null) return null;
        for (ResolveInfo r : l) if (r.activityInfo != null && (disabled || r.activityInfo.exported)) return r.activityInfo;
        return null;
    }

    /** הגבלה של מנהל המכשיר על שינוי ה-WiFi. */
    private static boolean restricted(Context c) {
        UserManager um = (UserManager) c.getSystemService(Context.USER_SERVICE);
        Bundle b = um == null ? null : um.getUserRestrictions();
        return b != null && (b.getBoolean("no_config_wifi") || b.getBoolean("no_change_wifi_state"));
    }

    /**
     * האם יש שורת WiFi ברשימה הראשית של ההגדרות (אנדרואיד 4.4 עד 6: הרשימה כתובה בקובץ XML באפליקציית ההגדרות).
     * רק ליומן: יצרנים משנים את הקובץ, ושורה יכולה להיות מוסתרת גם בקוד.
     */
    private static String row(Context c, PackageManager pm) {
        if (Build.VERSION.SDK_INT > 23) return "לא נבדקה";
        try {
            ResolveInfo main = pm.resolveActivity(new Intent(Settings.ACTION_SETTINGS), 0);
            String pkg = main.activityInfo.packageName;
            Resources r = pm.getResourcesForApplication(pkg);
            for (String name : new String[]{"settings_headers", "dashboard_categories"}) {
                int id = r.getIdentifier(name, "xml", pkg);
                if (id == 0) continue;
                XmlResourceParser x = r.getXml(id);
                try {
                    for (int e = x.next(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
                        if (e != XmlPullParser.START_TAG) continue;
                        for (int i = 0; i < x.getAttributeCount(); i++) {
                            String v = x.getAttributeValue(i);
                            int ref = x.getAttributeResourceValue(i, 0);
                            if (ref != 0) {
                                try {
                                    v = r.getResourceEntryName(ref);
                                } catch (Resources.NotFoundException ignored) {
                                }
                            }
                            if (v != null && v.toLowerCase(Locale.ROOT).contains("wifi")) return "יש";
                        }
                    }
                } finally {
                    x.close();
                }
                return "אין";
            }
        } catch (Throwable ignored) {
        }
        return "לא ידוע";
    }

    /** מסך שדרכו מדליקים WiFi (פקודה אישית שפותחת מסך של ההגדרות, או קיצור דרך אליו). */
    static boolean opensWifi(String action, String pkg, String cls) {
        String a = action == null ? "" : action.toLowerCase(Locale.ROOT);
        if (a.contains("wifi") || a.equals("android.settings.panel.action.internet_connectivity")) return true;
        return pkg != null && cls != null && pkg.toLowerCase(Locale.ROOT).contains("settings") && cls.toLowerCase(Locale.ROOT).contains("wifi");
    }

    /** כמו refuse, ל-Intent של פקודה אישית. במכשיר לא חסום, או כשזה לא מסך של WiFi: null. */
    static String refuse(Context c, Intent i) {
        String pkg = i.getComponent() != null ? i.getComponent().getPackageName() : i.getPackage();
        String cls = i.getComponent() != null ? i.getComponent().getClassName() : null;
        return opensWifi(i.getAction(), pkg, cls) && check(c) == BLOCKED ? BLOCKED_TEXT : null;
    }
}
