package il.ozerishi;

/** זיהוי דיבור בספרייה הנייטיבית (asr_jni.cpp, מעל ONNX Runtime). */
final class Native {
    private Native() {}

    static {
        // מתחת לאנדרואיד 6 המקשר לא מוצא תלויות בתיקיית הספריות של האפליקציה,
        // לכן טוענים קודם את onnxruntime ורק אחר כך את הספרייה שלנו.
        System.loadLibrary("onnxruntime");
        System.loadLibrary("ozer");
    }

    /** טוען encoder/decoder/joiner .int8.onnx מהתיקייה. מחזיר מזהה, או 0 בשגיאה (ראו asrError). */
    static native long asrLoad(String dir, int threads);

    /** טוען את המודל ישירות מה-APK (בלי עותק בתיקייה הפרטית). off/len = encoder, decoder, joiner. 0 בשגיאה. */
    static native void asrSetCache(String dir);
    static native int asrCacheInfo();
    static native long asrLoadApk(String apk, long[] off, long[] len, int threads);

    static native boolean asrReset(long handle);

    /** מוסיף n דגימות 16kHz; finished=true מסיים את הזרם. false = שגיאה. */
    static native boolean asrAccept(long handle, short[] pcm, int n, boolean finished);

    static native int[] asrTokens(long handle);

    /** {חלונות, ms encoder, ms פענוח, ms חלון מקסימלי, ms מאפיינים, דגימות} */
    static native long[] asrStats(long handle);

    static native String asrError();

    static native void asrFree(long handle);
}
