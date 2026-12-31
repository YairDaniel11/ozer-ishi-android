package il.ozerishi.files.engine;

import java.io.File;
import java.util.List;

/** אילו אחסונים יש, ואיך כותבים לכל אחד. באפליקציה: Access. בבדיקות: מימוש קטן מעל תיקייה זמנית. */
public interface Storage {
    /** שורשי האחסון: הזיכרון, ואחריו כל כרטיס */
    List<File> roots();

    /** איך כותבים לנתיב הזה. זורק FileError עם הסיבה כשאי אפשר (NEED_CARD, NEED_ROOT, NEED_ACCESS, READ_ONLY). */
    Disk disk(File f) throws FileError;
}
