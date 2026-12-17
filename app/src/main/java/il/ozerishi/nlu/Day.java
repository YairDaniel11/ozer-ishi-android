package il.ozerishi.nlu;

import java.util.Calendar;
import java.util.Locale;

/**
 * תאריך בלי שעה, במקום java.time.LocalDate (שאין באנדרואיד 4.4): רק מה שחילוץ המשבצות צריך.
 * אותה התנהגות כמו LocalDate: of() דוחה תאריך לא קיים, plusYears(1) מ-29 בפברואר נותן 28 בו.
 */
public final class Day {
    public final int year, month, day;

    private Day(int year, int month, int day) {
        this.year = year;
        this.month = month;
        this.day = day;
    }

    static boolean leap(int y) {
        return y % 4 == 0 && (y % 100 != 0 || y % 400 == 0);
    }

    static int monthLength(int y, int m) {
        switch (m) {
            case 2: return leap(y) ? 29 : 28;
            case 4: case 6: case 9: case 11: return 30;
            default: return 31;
        }
    }

    /** null כשאין תאריך כזה (30 בפברואר). */
    public static Day of(int y, int m, int d) {
        if (m < 1 || m > 12 || d < 1 || d > monthLength(y, m)) return null;
        return new Day(y, m, d);
    }

    public static Day of(Calendar c) {
        return new Day(c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    public static Day today() {
        return of(Calendar.getInstance());
    }

    /** "YYYY-MM-DD" -> תאריך, או null. */
    public static Day parse(String s) {
        if (s == null || s.length() != 10 || s.charAt(4) != '-' || s.charAt(7) != '-') return null;
        try {
            return of(Integer.parseInt(s.substring(0, 4)), Integer.parseInt(s.substring(5, 7)), Integer.parseInt(s.substring(8, 10)));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public boolean isBefore(Day o) {
        if (year != o.year) return year < o.year;
        if (month != o.month) return month < o.month;
        return day < o.day;
    }

    public Day plusYears(int n) {
        int y = year + n;
        return new Day(y, month, Math.min(day, monthLength(y, month)));
    }

    /** ימים מ-1.1.1970 (כמו LocalDate.toEpochDay). */
    long epochDay() {
        long y = year - (month <= 2 ? 1 : 0);
        long era = (y >= 0 ? y : y - 399) / 400;
        long yoe = y - era * 400;
        long mp = (month + 9) % 12;
        long doy = (153 * mp + 2) / 5 + day - 1;
        long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
        return era * 146097 + doe - 719468;
    }

    static Day ofEpochDay(long z) {
        z += 719468;
        long era = (z >= 0 ? z : z - 146096) / 146097;
        long doe = z - era * 146097;
        long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
        long y = yoe + era * 400;
        long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
        long mp = (5 * doy + 2) / 153;
        int d = (int) (doy - (153 * mp + 2) / 5 + 1);
        int m = (int) (mp < 10 ? mp + 3 : mp - 9);
        return new Day((int) (y + (m <= 2 ? 1 : 0)), m, d);
    }

    public Day plusDays(int n) {
        return ofEpochDay(epochDay() + n);
    }

    /** קוד היום בשבוע: sun..sat. */
    public String weekdayCode() {
        // 1.1.1970 היה יום חמישי
        int k = (int) (((epochDay() + 4) % 7 + 7) % 7); // 0 = ראשון (בלי Math.floorMod - API 24)
        return WEEK[k];
    }

    private static final String[] WEEK = {"sun", "mon", "tue", "wed", "thu", "fri", "sat"};

    @Override
    public String toString() {
        return String.format(Locale.ROOT, "%04d-%02d-%02d", year, month, day);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Day && ((Day) o).year == year && ((Day) o).month == month && ((Day) o).day == day;
    }

    @Override
    public int hashCode() {
        return (year * 13 + month) * 32 + day;
    }
}
