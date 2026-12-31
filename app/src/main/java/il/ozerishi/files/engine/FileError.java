package il.ozerishi.files.engine;

import java.io.File;
import java.io.IOException;

/** כישלון עם סיבה ידועה. say() הוא משפט בעברית שאפשר להציג ולהקריא כמו שהוא. */
public final class FileError extends IOException {
    public enum Code {
        /** הקובץ או התיקייה כבר לא קיימים */ GONE,
        EXISTS, NO_SPACE,
        /** אין דרך לכתוב לשם */ READ_ONLY,
        /** אנדרואיד 5 עד 10: צריך לבחור פעם אחת את הכרטיס בחלון של המערכת */ NEED_CARD,
        /** אנדרואיד 4.4: הכרטיס חסום, אפשר רק עם root, והאפשרות כבויה */ NEED_ROOT,
        /** root דלוק בהגדרות אבל המכשיר סירב או שאין בו root */ ROOT_REFUSED,
        /** חסרה הרשאת קבצים (מאנדרואיד 11: גישה לכל הקבצים) */ NEED_ACCESS,
        PROTECTED, INSIDE_ITSELF, BAD_NAME, TOO_BIG,
        /** המקור השתנה באמצע */ CHANGED,
        /** העותק לא זהה למקור */ NOT_SAME,
        /** מוגן בסיסמה */ LOCKED,
        DAMAGED, UNSUPPORTED, MEMORY, IO, CANCELLED
    }

    public final Code code;
    public final File file;

    public FileError(Code code, File file) {
        super(code + (file == null ? "" : " " + file.getPath()));
        this.code = code;
        this.file = file;
    }

    public FileError(Code code, File file, Throwable cause) {
        this(code, file);
        if (cause != null) initCause(cause);
    }

    /** כל חריגה כ-FileError, כדי שתמיד יהיה מה לומר. */
    public static FileError of(Throwable t, File f) {
        if (t instanceof FileError) return (FileError) t;
        if (t instanceof OutOfMemoryError) return new FileError(Code.MEMORY, f, t);
        String m = String.valueOf(t.getMessage());
        if (m.contains("ENOSPC") || m.contains("No space left")) return new FileError(Code.NO_SPACE, f, t);
        if (m.contains("EFBIG") || m.contains("File too large")) return new FileError(Code.TOO_BIG, f, t);
        if (m.contains("EROFS") || m.contains("EACCES") || m.contains("Permission denied") || m.contains("Read-only"))
            return new FileError(Code.READ_ONLY, f, t);
        if (t instanceof java.io.FileNotFoundException || m.contains("ENOENT")) return new FileError(f != null && f.exists() ? Code.READ_ONLY : Code.GONE, f, t);
        return new FileError(Code.IO, f, t);
    }

    public String say() {
        String n = file == null ? "" : " \"" + file.getName() + "\"";
        switch (code) {
            case GONE: return "לא נמצא" + n + ". אולי הוא כבר נמחק או הועבר.";
            case EXISTS: return "כבר יש שם פריט בשם" + (n.length() == 0 ? " הזה" : n) + ".";
            case NO_SPACE: return "אין מספיק מקום פנוי.";
            case READ_ONLY: return "אי אפשר לכתוב במקום הזה.";
            case NEED_CARD: return "צריך לאשר פעם אחת כתיבה לכרטיס הזיכרון.";
            case NEED_ROOT: return "באנדרואיד 4.4 אפליקציות לא יכולות לכתוב לכרטיס הזיכרון. במכשיר עם root אפשר להדליק זאת בהגדרות.";
            case ROOT_REFUSED: return "המכשיר לא נתן גישת root, ולכן אי אפשר לכתוב לכרטיס הזיכרון.";
            case NEED_ACCESS: return "חסרה הרשאה לגשת לקבצים.";
            case PROTECTED: return "זו תיקיית מערכת, ואי אפשר למחוק או להעביר אותה" + (n.length() == 0 ? "" : ":" + n) + ".";
            case INSIDE_ITSELF: return "אי אפשר להעתיק תיקייה לתוך עצמה.";
            case BAD_NAME: return "השם לא תקין. אי אפשר להשתמש בסימנים \\ / : * ? \" < > |";
            case TOO_BIG: return "הקובץ גדול מדי לכרטיס הזה. כרטיסים רבים לא מקבלים קובץ מעל 4 ג'יגה.";
            case CHANGED: return "הקובץ" + n + " השתנה באמצע, ולכן הוא נשאר במקומו.";
            case NOT_SAME: return "העותק של" + n + " יצא לא תקין, ולכן המקור נשאר במקומו.";
            case LOCKED: return "הקובץ" + n + " מוגן בסיסמה.";
            case DAMAGED: return "הקובץ" + n + " פגום.";
            case UNSUPPORTED: return "סוג הקובץ" + n + " לא נתמך.";
            case MEMORY: return "אין מספיק זיכרון פנוי כדי לפתוח את הקובץ" + n + ".";
            case CANCELLED: return "הפעולה בוטלה.";
            default: return "הפעולה לא הצליחה" + (n.length() == 0 ? "" : " על" + n) + ".";
        }
    }
}
