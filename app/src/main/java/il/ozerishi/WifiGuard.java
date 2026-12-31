package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.XmlResourceParser;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.UserManager;
import android.provider.Settings;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.xmlpull.v1.XmlPullParser;

/**
 * מכשיר שהגרסה שלו חסמה את ה-WiFi (מכשירים מסוננים): העוזר לא מדליק אותו ולא פותח את המסך שלו, כי זו פריצת סינון
 * (בקשת המשתמש, 31.12.2026). עד אנדרואיד 9 setWifiEnabled עובד גם כשהמסך הוסר מההגדרות, ולכן בודקים לפניו.
 * מה שקובע: האם יש WiFi במסך ההגדרות הראשי. אין שם שורה, אין מסך פעיל ל-ACTION_WIFI_SETTINGS, או שיש הגבלה של
 * מנהל המכשיר (no_config_wifi): חסום. כשאי אפשר לדעת אם יש שורה (הגדרות של יצרן אחר) - לא מנחשים, והסימנים נרשמים ביומן.
 */
final class WifiGuard {
    private WifiGuard() {
    }

    static final int OK = 0, BLOCKED = 1, NONE = 2;
    static final String BLOCKED_TEXT = "אני לא יכול לפתוח את ה-WiFi במכשיר הזה: הגרסה של המכשיר חסומה, וזו פריצת סינון.";
    static final String NONE_TEXT = "אין WiFi במכשיר הזה.";

    /** השורה במסך ההגדרות הראשי. */
    static final int ROW_UNKNOWN = 0, ROW_YES = 1, ROW_NO = 2;
    private static final String[] ROW = {"לא ידוע", "יש", "אין"};

    /** radio = יש במכשיר רכיב WiFi, גם אם המערכת לא מצהירה עליו. */
    static int decide(boolean radio, boolean screen, boolean restricted, int row) {
        if (restricted) return BLOCKED;
        if (screen && row != ROW_NO) return OK;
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
            boolean declared = pm.hasSystemFeature(PackageManager.FEATURE_WIFI), radio = declared || hardware(c);
            ActivityInfo on = screen(pm, false), any = on != null ? on : screen(pm, true);
            boolean restricted = restricted(c);
            ResolveInfo main = pm.resolveActivity(new Intent(Settings.ACTION_SETTINGS), 0);
            int xml = row(pm, main), row = shown(xml, declared);
            int s = decide(radio, on != null, restricted, row);
            // שורה אחת, בלי שמות רשתות
            Files.log("בדיקת WiFi: מסך " + (on != null ? "קיים" : any != null ? "מושבת" : "חסר") + name(any)
                    + ", ההגדרות" + name(main == null ? null : main.activityInfo)
                    + ", שורה בהגדרות " + ROW[row] + " (בקובץ " + ROW[xml] + ", הצהרה " + (declared ? "יש" : "אין") + ")"
                    + ", רכיב " + (radio ? "יש" : "אין") + ", הגבלה " + (restricted ? "יש" : "אין")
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

    private static String name(ActivityInfo a) {
        return a == null ? "" : " (" + a.packageName + "/" + a.name.substring(a.name.lastIndexOf('.') + 1) + ")";
    }

    /** רכיב WiFi שהמערכת לא מצהירה עליו: בגרסאות חסומות מוחקים את ההצהרה, וההגדרות מסתירות את השורה לפיה. */
    private static boolean hardware(Context c) {
        for (String f : new String[]{"/sys/class/net/wlan0", "/sys/module/wlan", "/system/bin/wpa_supplicant", "/vendor/bin/hw/wpa_supplicant"})
            if (new File(f).exists()) return true;
        WifiManager w = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
        return w != null && w.getWifiState() == WifiManager.WIFI_STATE_ENABLED;
    }

    /** ההגדרות של אנדרואיד מסירות את שורת ה-WiFi גם כשהיא בקובץ, אם המערכת לא מצהירה על רכיב WiFi. */
    static int shown(int xml, boolean declared) {
        return xml == ROW_YES && !declared ? ROW_NO : xml;
    }

    /**
     * שורת ה-WiFi ברשימה של אפליקציית ההגדרות. עד אנדרואיד 6 הרשימה הראשית היא קובץ XML אחד; אחר כך השורה בתפריט "רשת
     * ואינטרנט", ויש גם ערך שמכבה אותה. קובץ שלא נמצא או לא נקרא: לא ידוע.
     */
    private static int row(PackageManager pm, ResolveInfo main) {
        try {
            String pkg = main.activityInfo.packageName;
            Resources r = pm.getResourcesForApplication(pkg);
            boolean old = Build.VERSION.SDK_INT <= 23;
            if (!old) {
                int id = r.getIdentifier("config_show_wifi_settings", "bool", pkg);
                if (id != 0 && !r.getBoolean(id)) return ROW_NO;
            }
            for (String name : old ? new String[]{"settings_headers", "dashboard_categories"}
                    : new String[]{"network_provider_internet", "network_and_internet"}) {
                int id = r.getIdentifier(name, "xml", pkg);
                if (id == 0) continue;
                List<String> items = new ArrayList<>();
                XmlResourceParser x = r.getXml(id);
                try {
                    for (int e = x.next(); e != XmlPullParser.END_DOCUMENT; e = x.next()) {
                        if (e != XmlPullParser.START_TAG) continue;
                        StringBuilder b = new StringBuilder();
                        for (int i = 0; i < x.getAttributeCount(); i++) {
                            int ref = x.getAttributeResourceValue(i, 0);
                            String v = x.getAttributeValue(i);
                            if (ref != 0) {
                                try {
                                    v = r.getResourceEntryName(ref);
                                } catch (Resources.NotFoundException ignored) {
                                }
                            }
                            b.append(v).append(' ');
                        }
                        items.add(b.toString());
                    }
                } finally {
                    x.close();
                }
                return find(items, old);
            }
        } catch (Throwable ignored) {
        }
        return ROW_UNKNOWN;
    }

    /** items = הערכים של כל שורה בקובץ. "אין" רק כשזו באמת רשימת ההגדרות: יש בה שורות מוכרות אחרות. */
    static int find(List<String> items, boolean main) {
        int known = 0;
        for (String i : items) {
            String s = i.toLowerCase(Locale.ROOT);
            if (s.contains("wifi") || s.contains("wi_fi") || s.contains("wlan") || !main && s.contains("internet_settings")) return ROW_YES;
            for (String k : main ? new String[]{"display", "sound", "notification", "storage", "memory", "battery", "power_usage", "application", "location", "security", "privacy", "date_time", "about", "device_info", "language", "bluetooth"}
                    : new String[]{"mobile_network", "airplane", "tether", "vpn", "data_usage", "private_dns", "data_saver"})
                if (s.contains(k)) {
                    known++;
                    break;
                }
        }
        return known >= (main ? 4 : 2) ? ROW_NO : ROW_UNKNOWN;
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
        return opensWifi(i.getAction(), pkg, cls) ? refuse(c) : null;
    }
}
