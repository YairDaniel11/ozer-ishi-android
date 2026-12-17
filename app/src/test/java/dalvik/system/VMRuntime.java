package dalvik.system;

/**
 * efrul-port: corpus - שכבת בדיקה מקומית בלבד (כמו android.os.SystemProperties כאן): ב-android-all האמיתי
 * android.os.Build נטען דרך VMRuntime.is64Bit שהוא נייטיב. ב-Gradle לא בשימוש (המחלקה מוסתרת ואינה ב-android.jar).
 */
public final class VMRuntime {
    private static final VMRuntime RUNTIME = new VMRuntime();

    private VMRuntime() {}

    public static VMRuntime getRuntime() { return RUNTIME; }
    public boolean is64Bit() { return true; }
    public int getTargetSdkVersion() { return 0; }
    public String vmInstructionSet() { return ""; }
    public static String getCurrentInstructionSet() { return ""; }
}
