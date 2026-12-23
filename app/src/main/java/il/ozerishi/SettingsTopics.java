package il.ozerishi;

/**
 * תפריט ההגדרות (23.12.2026: "זה לא נגמר כמות ההגדרות", ונבחר תפריט נושאים): תשעה נושאים, כל אחד במסך משלו, ובמקשים
 * נפתח במספר שלו. השורות עצמן ב-SettingsActivity.topicRows, באותו סדר. טהור - נבדק ב-SettingsTopicsTest.
 */
final class SettingsTopics {
    private SettingsTopics() {}

    static final int DICTATION = 0, ANSWERS = 1, QUICK = 2, PHONE = 3, COMMANDS = 4, TIMES = 5, BOOKS = 6, CHAT = 7, HELP = 8;

    static final String[] NAMES = {"הכתבה", "תשובות ומראה", "פתיחה מהירה", "טלפון ואפליקציות", "פקודות ומאקרו", "זמנים ותזכורות",
            "ספרים ומאגרים", "שיחה וגיבוי", "עזרה ועדכון"};

    /** שורת ההסבר במסך גבוה (במסך קטן אין לה מקום, כדי שכל התפריט ייראה בבת אחת). */
    static final String[] HINTS = {"הפסקה, צפצוף, תיקוני שמיעה", "הקראה, גודל טקסט, צבע", "קיצור מקש, אייקון צף", "חיוג, מוזיקה, ניווט",
            "פקודות שלי, מאקרו דרואיד", "עיר, שבת, לילה, תזכורת", "ספרי אוצריא, קובצי ZIM", "ניקוי, היסטוריה, גיבוי", "הסבר, יומן תקלות, גרסה"};

    /** הנושא של מקש ספרה (KEYCODE_1 = 8 ... KEYCODE_9 = 16), או -1. */
    static int ofKey(int keyCode) {
        int i = keyCode - 8;
        return i >= 0 && i < NAMES.length ? i : -1;
    }

    /** "הגדרות > שיחה וגיבוי" - להפניות בתשובות. */
    static String path(int topic) {
        return "הגדרות > " + NAMES[topic];
    }
}
