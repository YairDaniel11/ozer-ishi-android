package android.os;

/**
 * efrul-port: corpus - שכבת בדיקה מקומית בלבד. ב-check.sh המקומי מחלקות android.* הן הקוד האמיתי (android-all),
 * ו-SystemProperties שם נייטיב: כל גישה ל-Build.VERSION.SDK_INT זורקת. המחלקה הזו (מוקדמת ב-classpath של הבדיקות)
 * מחזירה ערכי ברירת מחדל - כמו ב-CI, שבו android.jar מחזיר ערכי ברירת מחדל (SDK_INT = 0).
 * ב-Gradle היא לא בשימוש (SystemProperties מוסתרת ואינה ב-android.jar).
 */
public class SystemProperties {
    private SystemProperties() {}

    public static String get(String key) { return get(key, ""); }

    public static String get(String key, String def) {
        // Build.<clinit> לוקח את SUPPORTED_ABIS[0] - רשימה ריקה זורקת
        if (key == null) return def;
        if (key.startsWith("ro.product.cpu.abilist")) return key.endsWith("32") ? "" : "x86_64";
        // Build.VERSION.<clinit>: גרסה "רשמית" (REL), אחרת הוא לוקח ACTIVE_CODENAMES[0] מרשימה ריקה
        if (key.equals("ro.build.version.codename") || key.endsWith("_codenames")) return "REL";
        return def;
    }
    public static int getInt(String key, int def) { return def; }
    public static long getLong(String key, long def) { return def; }
    public static boolean getBoolean(String key, boolean def) { return def; }
    public static void set(String key, String val) {}
    public static void addChangeCallback(Runnable r) {}
    public static void removeChangeCallback(Runnable r) {}
    public static void reportSyspropChanged() {}
}
