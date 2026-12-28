package il.ozerishi;

import java.io.File;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * חיפוש אוטומטי של קובץ מודל ההכתבה (ozer-ishi-asr-model.zip) במקומות שאליהם הוא בדרך כלל מגיע:
 * תיקיית ההורדות, שורש הזיכרון, תיקיית העוזר, תיקיית הבלוטות', וכרטיס הזיכרון. בלי סריקה עמוקה
 * (תיקייה אחת בכל מקום - מהיר גם ב-Qin). Java טהור: רשימת השורשים מגיעה מבחוץ (ModelImport).
 */
final class ModelSearch {
    private ModelSearch() {}

    /** שם הקובץ כפי שהוא מתפרסם בדף הגרסאות וב-CI. */
    static final String NAME = "ozer-ishi-asr-model.zip";
    private static final String PREFIX = "ozer-ishi-asr-model";

    /** שם ה-APK הקל בדף הגרסאות (המלא נשאר ozer-ishi.apk - המעדכן של גרסאות קודמות לוקח את ה-APK הראשון). */
    static final String LITE_APK = "ozer-ishi_lite.apk";

    /**
     * בעדכון מתוך האפליקציה: איזה APK מתוך הקבצים של גרסה: באותו סוג כמו המותקן. הקל נגמר ב-"_lite.apk"
     * (LITE_APK, בלי מודל ההכתבה); המלא הוא כל APK אחר (ozer-ishi.apk). גרסה עם APK אחד - אותו APK
     * (כך גם מעדכן קל מקבל משהו כשאין קל). -1 = אין APK.
     */
    static int pickApk(List<String> names, boolean lite) {
        int any = -1;
        for (int i = 0; i < names.size(); i++) {
            String n = names.get(i).toLowerCase(java.util.Locale.ROOT);
            if (!n.endsWith(".apk")) continue;
            if (n.endsWith("_lite.apk") == lite) return i;
            if (any < 0) any = i;
        }
        return any;
    }

    /** תיקיות המשנה שנבדקות בכל שורש, לפי הסדר ("" = השורש עצמו). */
    static final String[] SUBDIRS = {"Download", "Downloads", "download", "", "Ozer", "bluetooth", "Bluetooth",
            "Download/Bluetooth", "Documents"};

    /** נקודות עגינה ישנות של כרטיס זיכרון (אנדרואיד 4.x של יצרנים שונים). */
    static final String[] LEGACY_ROOTS = {"/storage/sdcard1", "/storage/extSdCard", "/mnt/extSdCard",
            "/mnt/sdcard2", "/mnt/external_sd", "/storage/external_SD"};

    /**
     * כמה הקובץ נראה כמו המודל: 3 = השם המדויק; 2 = השם עם תוספת של הדפדפן ("ozer-ishi-asr-model (1).zip",
     * "ozer-ishi-asr-model-1.zip"); 1 = zip אחר של מודל הכתבה ("ozer13-asr-model.zip" של הענף של אפרול,
     * אותם ארבעה קבצים); 0 = לא.
     */
    static int rank(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT).trim();
        if (!n.endsWith(".zip")) return 0;
        if (n.equals(NAME)) return 3;
        if (n.startsWith(PREFIX)) return 2;
        if (n.contains("asr-model") || n.contains("asr_model")) return 1;
        return 0;
    }

    /**
     * שורש האחסון מתוך תיקייה פרטית של אפליקציה בכרטיס ("/storage/sdcard1/Android/data/il.ozerishi/files"
     * -> "/storage/sdcard1"). null אם הנתיב לא בצורה הזו.
     */
    static String root(String appDir) {
        if (appDir == null) return null;
        int i = appDir.indexOf("/Android/data/");
        if (i <= 0) return null;
        return appDir.substring(0, i);
    }

    /**
     * השורשים לחיפוש, בלי כפילויות: הזיכרון הראשי, הכרטיסים שהמערכת מדווחת (getExternalFilesDirs),
     * מה שיש תחת /storage, ונקודות עגינה ישנות. storageChildren = שמות התיקיות שתחת /storage (או null).
     */
    static List<String> roots(String primary, String[] appDirs, String[] storageChildren) {
        List<String> out = new ArrayList<>();
        add(out, primary);
        if (appDirs != null) for (String d : appDirs) add(out, root(d));
        if (storageChildren != null) {
            for (String c : storageChildren) {
                // "self" ו-"emulated" הם קיצורים לזיכרון הראשי שכבר נבדק
                if (c == null || c.equals("self") || c.equals("emulated") || c.startsWith(".")) continue;
                add(out, "/storage/" + c);
            }
        }
        for (String l : LEGACY_ROOTS) add(out, l);
        return out;
    }

    private static void add(List<String> out, String p) {
        if (p == null || p.length() == 0) return;
        while (p.length() > 1 && p.endsWith("/")) p = p.substring(0, p.length() - 1);
        if (!out.contains(p)) out.add(p);
    }

    /** התיקיות לבדיקה, לפי הסדר: תיקיית העוזר (אם ידועה), ואז בכל שורש - SUBDIRS. */
    static List<File> dirs(List<String> roots, File work) {
        List<File> out = new ArrayList<>();
        if (work != null) out.add(work);
        for (String r : roots) {
            for (String s : SUBDIRS) out.add(s.length() == 0 ? new File(r) : new File(r, s));
        }
        return out;
    }

    /** מחפש בתיקיות (בלי להיכנס לתיקיות משנה) ומחזיר את המועמד הטוב ביותר, או null. */
    static File find(List<File> dirs) {
        List<File> found = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (File d : dirs) {
            File[] l;
            try {
                l = d.listFiles();
            } catch (SecurityException e) {
                continue;
            }
            if (l == null) continue;
            for (File f : l) {
                if (rank(f.getName()) == 0 || !f.isFile() || f.length() <= 0) continue;
                String key;
                try {
                    key = f.getCanonicalPath();
                } catch (Exception e) {
                    key = f.getAbsolutePath();
                }
                // "Download" ו-"download" באחסון שלא מבחין באותיות - אותו קובץ
                if (seen.add(key.toLowerCase(Locale.ROOT))) found.add(f);
            }
        }
        return pick(found);
    }

    /** הטוב ביותר: השם הקרוב ביותר, ואז החדש ביותר, ואז הגדול ביותר (הורדה שהושלמה). */
    static File pick(List<File> files) {
        File best = null;
        for (File f : files) {
            if (best == null || better(f, best)) best = f;
        }
        return best;
    }

    private static boolean better(File a, File b) {
        int ra = rank(a.getName()), rb = rank(b.getName());
        if (ra != rb) return ra > rb;
        if (a.lastModified() != b.lastModified()) return a.lastModified() > b.lastModified();
        return a.length() > b.length();
    }
}
