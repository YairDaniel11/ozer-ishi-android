package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;

import java.util.ArrayList;
import java.util.List;

/**
 * האפליקציות שבמכשיר והעוזר באמת מפעיל או שואל אותן, להגדרות: מה שמותקן מופיע לבד, עם הגרסה ומה אפשר לבקש.
 * לא כאן: ארבע האפליקציות הנלוות (שם גם הורדה ובדיקת חיבור), ואפליקציות שעונות לעוזר דרך {@link AppSearch}.
 */
final class Connected {
    private Connected() {
    }

    static final class App {
        final String pkg, name, version, what;

        App(String pkg, String name, String version, String what) {
            this.pkg = pkg;
            this.name = name;
            this.version = version;
            this.what = what;
        }
    }

    static List<App> list(Context c) {
        List<App> l = new ArrayList<>();
        String siddur = null;
        for (String[] a : SiddurLink.APPS) {
            if (!add(c, l, a[0], a[1], siddur == null ? "סידור, תהילים וברכות. למשל: \"פתח ברכת המזון\""
                    : "סידור וברכות. כששתיהן מותקנות נפתחת " + siddur)) continue;
            if (siddur == null) siddur = a[1];
        }
        add(c, l, Sedarim.PKG, Sedarim.NAME, Link.available(c, Sedarim.PKG) ? "רישום הגעה ויציאה. למשל: \"סדר ב\", \"יצאתי מסדר א\". בסדר גמיש: \"למדתי שעתיים סדר ג\"" : "הגרסה הזו עוד לא מתחברת לעוזר. צריך לעדכן אותה");
        add(c, l, SeforimApp.PKG, SeforimApp.NAME, SeforimApp.on(c) ? "קריאה בספרים. למשל: \"פתח תהילים קיט\", \"תמשיך לקרוא\", \"פירוש רש\"י על שמות יג\"" : "הגרסה הזו עוד לא מתחברת לעוזר. צריך לעדכן אותה");
        add(c, l, FilesApp.PKG, FilesApp.NAME, Link.available(c, FilesApp.PKG) ? "מה תופס מקום. למשל: \"מה תופס לי מקום\", \"כמה מקום תופסים הסרטונים\"" : "הגרסה הזו עוד לא מתחברת לעוזר. צריך לעדכן אותה");
        add(c, l, Moovidos.PKG, null, "אוטובוסים. למשל: \"מתי קו 9 בתחנה 2186\"");
        add(c, l, Minyanim.PKG, null, "מניינים. למשל: \"איפה יש מנחה קרוב\"");
        String music = Prefs.musicApp(c);
        if (music.length() > 0) add(c, l, music, null, "הנגן שבחרת. למשל: \"נגן שיר\"");
        String nav = Prefs.navApp(c);
        for (Navigate.App a : Navigate.installed(c)) add(c, l, a.pkg, a.label, a.pkg.equals(nav) ? "הניווט שבחרת. למשל: \"נווט לירושלים\"" : "ניווט. למשל: \"נווט ב" + a.label + " לירושלים\"");
        for (String p : WhatsApp.PACKAGES) add(c, l, p, null, "הודעות. למשל: \"שלח וואטסאפ\" ושם");
        add(c, l, MacroDroid.PKG, null, "מפעילה מאקרו שהגדרת, מתוך \"פקודות שלי\"");
        return l;
    }

    private static boolean add(Context c, List<App> l, String pkg, String name, String what) {
        for (App a : l) if (a.pkg.equals(pkg)) return true;
        try {
            PackageManager pm = c.getPackageManager();
            PackageInfo p = pm.getPackageInfo(pkg, 0);
            CharSequence label = name != null ? name : pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0));
            l.add(new App(pkg, label.toString(), p.versionName == null ? "" : p.versionName, what));
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static Intent launch(Context c, String pkg) {
        return c.getPackageManager().getLaunchIntentForPackage(pkg);
    }
}
