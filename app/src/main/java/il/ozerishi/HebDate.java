package il.ozerishi;

import java.util.Calendar;

/**
 * תאריך עברי (בלי ספריות: android.icu קיים רק מאנדרואיד 7).
 * לפי האלגוריתם של Reingold-Dershowitz (Calendrical Calculations): מולד, דחיות ראש השנה ואורך השנה.
 */
final class HebDate {
    final int year;
    /** חודש לפי סדר מתשרי: 1=תשרי ... 13 (בשנה מעוברת). */
    final int month;
    final int day;
    final boolean leap;

    private HebDate(int y, int m, int d, boolean leap) {
        year = y;
        month = m;
        day = d;
        this.leap = leap;
    }

    private static final long EPOCH = -1373427; // RD של א' תשרי שנה 1

    static boolean isLeap(int y) {
        return (7L * y + 1) % 19 < 7;
    }

    private static long elapsedDays(int y) {
        long months = (235L * y - 234) / 19;
        long parts = 12084 + 13753 * months;
        long days = 29 * months + parts / 25920;
        return (3 * (days + 1)) % 7 < 3 ? days + 1 : days;
    }

    private static int yearLengthCorrection(int y) {
        long ny0 = elapsedDays(y - 1), ny1 = elapsedDays(y), ny2 = elapsedDays(y + 1);
        if (ny2 - ny1 == 356) return 2;
        if (ny1 - ny0 == 382) return 1;
        return 0;
    }

    static long newYear(int y) {
        return EPOCH + elapsedDays(y) + yearLengthCorrection(y);
    }

    static int daysInYear(int y) {
        return (int) (newYear(y + 1) - newYear(y));
    }

    /** ימים בחודש (מספור מתשרי). */
    static int daysInMonth(int y, int m) {
        boolean leap = isLeap(y);
        int len = daysInYear(y);
        switch (m) {
            case 1: return 30;                          // תשרי
            case 2: return len % 10 == 5 ? 30 : 29;     // חשוון (שלם)
            case 3: return len % 10 == 3 ? 29 : 30;     // כסלו (חסר)
            case 4: return 29;                          // טבת
            case 5: return 30;                          // שבט
            case 6: return leap ? 30 : 29;              // אדר א' / אדר
            case 7: return leap ? 29 : 30;              // אדר ב' / ניסן
            default:
                // מכאן ניסן..אלול, מוזז בשנה מעוברת
                int k = leap ? m - 8 : m - 7;           // 0=ניסן
                return k % 2 == 0 ? 30 : 29;
        }
    }

    /** RD של תאריך עברי (חודש לפי סדר מתשרי, 1=תשרי). */
    static long rdOf(int y, int m, int d) {
        long r = newYear(y);
        for (int k = 1; k < m; k++) r += daysInMonth(y, k);
        return r + d - 1;
    }

    /** השנה העברית שבה נמצא היום (RD). */
    static int yearOf(long rd) {
        int y = (int) (rd / 366) + 3761;
        while (newYear(y + 1) <= rd) y++;
        while (newYear(y) > rd) y--;
        return y;
    }

    /** תאריך לועזי (חצות מקומי) מ-RD. */
    static Calendar toCalendar(long rd) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(1970, Calendar.JANUARY, 1);
        c.add(Calendar.DAY_OF_MONTH, (int) (rd - fixedFromGregorian(1970, 1, 1)));
        return c;
    }

    /** RD של התאריך הלועזי ביומן (לפי השדות המקומיים). */
    static long rdOf(Calendar c) {
        return fixedFromGregorian(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    /** שם חודש (מספור מתשרי) בשנה הנתונה. */
    static String monthName(int y, int m) {
        return new HebDate(y, m, 1, isLeap(y)).monthName();
    }

    /** חודש ניסן לפי סדר מתשרי (7, או 8 בשנה מעוברת). */
    static int nisan(int y) {
        return isLeap(y) ? 8 : 7;
    }

    /** RD (ימים מ-1/1/1 גרגוריאני, יום 1) מתאריך גרגוריאני. */
    static long fixedFromGregorian(int y, int m, int d) {
        long py = y - 1;
        long f = 365 * py + py / 4 - py / 100 + py / 400
                + (367L * m - 362) / 12 + d;
        if (m > 2) f -= isGregLeap(y) ? 1 : 2;
        return f;
    }

    private static boolean isGregLeap(int y) {
        return (y % 4 == 0 && y % 100 != 0) || y % 400 == 0;
    }

    static HebDate of(Calendar c) {
        return fromGregorian(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    static HebDate fromGregorian(int gy, int gm, int gd) {
        long rd = fixedFromGregorian(gy, gm, gd);
        int y = gy + 3760;
        while (newYear(y + 1) <= rd) y++;
        while (newYear(y) > rd) y--;
        long left = rd - newYear(y);
        int m = 1;
        int months = isLeap(y) ? 13 : 12;
        while (m < months && left >= daysInMonth(y, m)) {
            left -= daysInMonth(y, m);
            m++;
        }
        return new HebDate(y, m, (int) left + 1, isLeap(y));
    }

    String monthName() {
        String[] common = {"תשרי", "חשוון", "כסלו", "טבת", "שבט", "אדר", "ניסן", "אייר", "סיוון", "תמוז", "אב", "אלול"};
        String[] leapNames = {"תשרי", "חשוון", "כסלו", "טבת", "שבט", "אדר א'", "אדר ב'", "ניסן", "אייר", "סיוון", "תמוז", "אב", "אלול"};
        return (leap ? leapNames : common)[month - 1];
    }

    /** למשל: כ"ז בכסלו תשפ"ז */
    @Override public String toString() {
        return gematria(day) + " ב" + monthName() + " " + gematria(year % 1000);
    }

    private static final String[] ONES = {"", "א", "ב", "ג", "ד", "ה", "ו", "ז", "ח", "ט"};
    private static final String[] TENS = {"", "י", "כ", "ל", "מ", "נ", "ס", "ע", "פ", "צ"};
    private static final String[] HUNDREDS = {"", "ק", "ר", "ש", "ת", "תק", "תר", "תש", "תת", "תתק"};

    /** מספר באותיות עם גרשיים: 15 -> ט"ו, 787 -> תשפ"ז, 5 -> ה'. */
    static String gematria(int n) {
        StringBuilder sb = new StringBuilder();
        sb.append(HUNDREDS[(n / 100) % 10]);
        int r = n % 100;
        if (r == 15) sb.append("טו");
        else if (r == 16) sb.append("טז");
        else sb.append(TENS[r / 10]).append(ONES[r % 10]);
        String s = sb.toString();
        if (s.length() == 0) return s;
        if (s.length() == 1) return s + "'";
        return s.substring(0, s.length() - 1) + "\"" + s.charAt(s.length() - 1);
    }
}
