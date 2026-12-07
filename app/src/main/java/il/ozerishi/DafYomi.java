package il.ozerishi;

import java.util.Calendar;

/**
 * הדף היומי בתלמוד בבלי - מחושב במכשיר.
 * מחזור של 2711 ימים (שקלים 22 דפים, לפי הש"ס של וילנא - כך מאז המחזור השמיני, 24.6.1975).
 * כל מסכת מתחילה בדף ב' ונלמדת עד הדף האחרון שלה. קינים, תמיד ומידות נלמדות כהמשך למעילה
 * (מעילה ב-כב, קינים כג-כה, תמיד כו-לג, מידות לד-לז) - כמו בלוח המקובל (וכמו ב-KosherJava).
 * עוגנים (נבדקו גם בסקריפט מחוץ למאגר):
 *   3.8.2012 - ברכות ב' (מחזור 13); 5.1.2020 - ברכות ב' (מחזור 14, 2711 יום אחרי);
 *   8.3.2020 - שבת ב'; 7.6.2027 - נדה ע"ג (סיום הש"ס); 8.6.2027 - ברכות ב' (מחזור 15).
 */
final class DafYomi {
    private DafYomi() { }

    static final String[] NAMES = {
            "ברכות", "שבת", "עירובין", "פסחים", "שקלים", "יומא", "סוכה", "ביצה", "ראש השנה", "תענית",
            "מגילה", "מועד קטן", "חגיגה", "יבמות", "כתובות", "נדרים", "נזיר", "סוטה", "גיטין", "קידושין",
            "בבא קמא", "בבא מציעא", "בבא בתרא", "סנהדרין", "מכות", "שבועות", "עבודה זרה", "הוריות",
            "זבחים", "מנחות", "חולין", "בכורות", "ערכין", "תמורה", "כריתות", "מעילה", "קינים", "תמיד",
            "מידות", "נדה"};

    /** הדף האחרון של כל מסכת (קינים/תמיד/מידות - מספר הימים + 1, ראו OFFSET). */
    private static final int[] LAST = {
            64, 157, 105, 121, 22, 88, 56, 40, 35, 31,
            32, 29, 27, 122, 112, 91, 66, 49, 90, 82,
            119, 119, 176, 113, 24, 49, 76, 14,
            120, 110, 142, 61, 34, 34, 28, 22, 4, 9,
            5, 73};

    /** תוספת למספר הדף: קינים מתחילה בדף כ"ג, תמיד בכ"ו, מידות בל"ד. */
    private static final int[] OFFSET = new int[LAST.length];

    static {
        OFFSET[36] = 21;
        OFFSET[37] = 24;
        OFFSET[38] = 32;
    }

    static final int CYCLE = 2711;
    /** תחילת מחזור 14: 5 בינואר 2020. */
    private static final long START14 = HebDate.fixedFromGregorian(2020, 1, 5);
    /** תחילת מחזור 8 (שקלים 22 דפים מכאן והלאה). */
    private static final long START8 = HebDate.fixedFromGregorian(1975, 6, 24);

    /** [מסכת, דף, מחזור], או null לפני 1975. */
    static int[] of(long rd) {
        if (rd < START8) return null;
        long diff = rd - START14;
        // חלוקה מעוגלת כלפי מטה (Math.floorDiv קיים רק מ-API 24)
        long cycle = diff >= 0 ? diff / CYCLE : -((-diff + CYCLE - 1) / CYCLE);
        int n = (int) (diff - cycle * CYCLE);
        int total = 0;
        for (int i = 0; i < LAST.length; i++) {
            int days = LAST[i] - 1;
            if (n < total + days) return new int[]{i, 2 + (n - total) + OFFSET[i], (int) (14 + cycle)};
            total += days;
        }
        return null;
    }

    static int[] of(Calendar c) {
        return of(HebDate.rdOf(c));
    }

    /** "ערכין כ'" */
    static String text(int[] d) {
        return NAMES[d[0]] + " " + HebDate.gematria(d[1]);
    }
}
