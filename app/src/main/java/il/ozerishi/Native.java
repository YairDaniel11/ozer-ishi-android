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

    /** ניסויי מנוע למדידה במכשיר (Prefs.asrFlags), לפני הטעינה: 1 = memory pattern ל-encoder, 2 = בלי prepacking. */
    static native void asrSetFlags(int flags);

    /**
     * ביטויים שהזיהוי מעדיף (Hotwords): flat = כל הטוקנים ברצף, lens = אורך כל ביטוי, starts = הטוקנים שמתחילים מילה (Tokens.starts),
     * boost לכל טוקן, gate = log-ההסתברות שמתחתיה אין בונוס,
     * beam = רוחב החיפוש. beam &lt;= 1 או בלי ביטויים = greedy כמו קודם. לקרוא בין הקלטות, לפני asrReset.
     */
    static native boolean asrSetHotwords(long h, int[] flat, int[] lens, int[] starts, float boost, float gate, int beam);
    static native long asrLoadApk(String apk, long[] off, long[] len, int threads);

    static native boolean asrReset(long handle);

    /** מוסיף n דגימות 16kHz; finished=true מסיים את הזרם. false = שגיאה. */
    static native boolean asrAccept(long handle, short[] pcm, int n, boolean finished);

    /**
     * סיום אחרי שקט, בלי ריפוד של 1.5 שניות: trailing = כמה דגימות שקט יש בסוף מה שכבר נשלח
     * (מריצים רק את החלונות שמכסים את הדיבור). trailing < 0 = סוף הדיבור לפי הטוקן האחרון. false = שגיאה.
     */
    static native boolean asrFinish(long handle, int trailing);

    static native int[] asrTokens(long handle);

    /** הפריים (10ms) שבו נפלט כל טוקן, באותו סדר כמו asrTokens. */
    static native int[] asrFrames(long handle);

    /**
     * {חלונות, ms encoder, ms פענוח, ms חלון מקסימלי, ms מאפיינים, דגימות, פריים הטוקן האחרון (-1 = אין),
     * פריימים שעובדו, הרצות decoder, פלטי decoder מהמטמון, גודל ה-beam (1 = greedy), ביטויים בגרף ההקשר}
     */
    static native long[] asrStats(long handle);

    static native String asrError();

    static native void asrFree(long handle);

    // ---------- zstd (מאגר הספרים של אוצריא: שורות דחוסות עם מילון) ----------

    /** טוען מילון zstd. 0 = שגיאה. לשחרר ב-zstdDictFree. */
    static native long zstdDictLoad(byte[] dict);

    /** מפענח frame של zstd (dict = 0 בלי מילון). null = שגיאה. */
    static native byte[] zstdDecompress(long dict, byte[] src);

    static native void zstdDictFree(long dict);

    /** פענוח בזרם (אינדקס דחוס שיורד מהרשת). 0 = שגיאה. לשחרר ב-zstdStreamFree. */
    static native long zstdStreamNew();

    /**
     * מפענח מ-src[off..off+len) אל dst. io[0] = כמה נקרא, io[1] = כמה נכתב.
     * מחזיר 0 כשהקובץ הדחוס הסתיים, מספר חיובי כשצריך עוד, או -1 בשגיאה.
     */
    static native long zstdStreamRun(long h, byte[] src, int off, int len, byte[] dst, int[] io);

    static native void zstdStreamFree(long h);
}
