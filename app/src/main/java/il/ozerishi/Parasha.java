package il.ozerishi;

import java.util.Calendar;

/**
 * פרשת השבוע - מנהג ארץ ישראל.
 * הצירופים נקבעים לפי סוג השנה (אורך השנה והיום בשבוע של ראש השנה) - 14 סוגים.
 * הטבלה והאלגוריתם נבדקו מול hebcal על כל שבת בשנים 2000-2060 (3,183 שבתות, אפס שגיאות).
 */
final class Parasha {
    private Parasha() { }

    static final String[] NAMES = {
            "בראשית", "נח", "לך לך", "וירא", "חיי שרה", "תולדות", "ויצא", "וישלח", "וישב", "מקץ",
            "ויגש", "ויחי", "שמות", "וארא", "בא", "בשלח", "יתרו", "משפטים", "תרומה", "תצוה", "כי תשא",
            "ויקהל", "פקודי", "ויקרא", "צו", "שמיני", "תזריע", "מצורע", "אחרי מות", "קדושים", "אמור",
            "בהר", "בחוקותי", "במדבר", "נשא", "בהעלותך", "שלח", "קרח", "חוקת", "בלק", "פינחס", "מטות",
            "מסעי", "דברים", "ואתחנן", "עקב", "ראה", "שופטים", "כי תצא", "כי תבוא", "נצבים", "וילך", "האזינו"};

    private static final int VAYELECH = 51, HAAZINU = 52;

    /**
     * הפרשה הראשונה בכל צירוף, לפי סוג השנה. RD%7: 1=שני, 2=שלישי, 4=חמישי, 6=שבת.
     * 21 ויקהל-פקודי, 26 תזריע-מצורע, 28 אחרי מות-קדושים, 31 בהר-בחוקותי, 41 מטות-מסעי, 50 נצבים-וילך.
     */
    private static int[] combos(int yearLength, int rhDay) {
        switch (yearLength * 10 + rhDay) {
            case 3531: case 3542: case 3551: case 3556: return new int[]{21, 26, 28, 31, 41, 50};
            case 3536: return new int[]{21, 26, 28, 31, 41};
            case 3544: return new int[]{21, 26, 28, 41};
            case 3554: return new int[]{26, 28, 31, 41};
            case 3831: case 3836: case 3856: return new int[]{41, 50};
            case 3854: return new int[]{50};
            default: return new int[0]; // 383/5, 384/3, 385/2 - הכל בנפרד
        }
    }

    private static boolean contains(int[] a, int v) {
        for (int x : a) if (x == v) return true;
        return false;
    }

    /** true אם זו פרשה (ולא שם של חג). */
    static boolean isPortion(String name) {
        String first = name.split("-")[0];
        for (String n : NAMES) if (n.equals(first)) return true;
        return false;
    }

    /** השבת הקרובה (היום, אם היום שבת). */
    static Calendar nextShabbat(Calendar from) {
        Calendar c = (Calendar) from.clone();
        while (c.get(Calendar.DAY_OF_WEEK) != Calendar.SATURDAY) c.add(Calendar.DAY_OF_MONTH, 1);
        return c;
    }

    /** שם הקריאה בשבת הנתונה: פרשה ("מקץ", "ויקהל-פקודי") או שם החג. */
    static String of(Calendar shabbat) {
        long s = HebDate.fixedFromGregorian(shabbat.get(Calendar.YEAR), shabbat.get(Calendar.MONTH) + 1,
                shabbat.get(Calendar.DAY_OF_MONTH));
        return of(s);
    }

    static String of(long s) {
        int y = HebDate.yearOf(s);
        long rh = HebDate.newYear(y);
        int day = (int) (s - rh) + 1;
        if (day <= 22) {
            if (day <= 2) return "ראש השנה";
            if (day == 10) return "יום כיפור";
            if (day == 15) return "סוכות";
            if (day > 15 && day < 22) return "שבת חול המועד סוכות";
            if (day == 22) return "שמיני עצרת ושמחת תורה";
            // בין ראש השנה לסוכות: אם יש שתי שבתות - וילך ואז האזינו, אחרת האזינו
            long first = day <= 9 ? s : s - 7;
            int second = (int) (first + 7 - rh) + 1;
            boolean two = second >= 11 && second <= 14;
            return NAMES[two && s == first ? VAYELECH : HAAZINU];
        }
        long pesach = HebDate.rdOf(y, HebDate.nisan(y), 15);
        long shavuot = HebDate.rdOf(y, HebDate.nisan(y) + 2, 6);
        if (s == pesach) return "פסח";
        if (s == pesach + 6) return "שביעי של פסח";
        if (s > pesach && s < pesach + 6) return "שבת חול המועד פסח";
        if (s == shavuot) return "שבועות";

        int[] comb = combos(HebDate.daysInYear(y), (int) (rh % 7));
        // מספר השבתות הרגילות מתחילת המחזור (אחרי שמחת תורה) עד השבת המבוקשת
        long t = rh + 22;
        while (t % 7 != 6) t++;
        int k = 0;
        for (; t < s; t += 7) {
            if (!(t >= pesach && t <= pesach + 6) && t != shavuot) k++;
        }
        int last = contains(comb, 50) ? VAYELECH : 50;
        int i = 0;
        while (i <= last) {
            boolean pair = contains(comb, i);
            if (k == 0) return pair ? NAMES[i] + "-" + NAMES[i + 1] : NAMES[i];
            k--;
            i += pair ? 2 : 1;
        }
        return null; // לא אמור לקרות
    }
}
