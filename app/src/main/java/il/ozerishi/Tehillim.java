package il.ozerishi;

/** חלוקת תהילים לימי החודש ולימי השבוע, וגימטריה. */
final class Tehillim {
    private Tehillim() { }

    /** לפי ימי החודש: {פרק ראשון, פרק אחרון} ליום 1-30. ביום כ"ה וכ"ו - פרק קי"ט (פסוקים א-צו / צז-קעו). */
    private static final int[][] MONTH = {
            {1, 9}, {10, 17}, {18, 22}, {23, 28}, {29, 34}, {35, 38}, {39, 43}, {44, 48}, {49, 54}, {55, 59},
            {60, 65}, {66, 68}, {69, 71}, {72, 76}, {77, 78}, {79, 82}, {83, 87}, {88, 89}, {90, 96}, {97, 103},
            {104, 105}, {106, 107}, {108, 112}, {113, 118}, {119, 119}, {119, 119}, {120, 134}, {135, 139}, {140, 144}, {145, 150}};

    /** לפי ימי השבוע: ראשון..שבת. */
    private static final int[][] WEEK = {{1, 29}, {30, 50}, {51, 72}, {73, 89}, {90, 106}, {107, 119}, {120, 150}};

    /** day = יום בחודש העברי (1-30); monthDays = 29/30 (בחודש חסר - ביום כ"ט אומרים עד הסוף). */
    static String byMonth(int day, int monthDays) {
        if (day == 25) return "פרק קי\"ט, פסוקים א-צו";
        if (day == 26) return "פרק קי\"ט, פסוקים צז-קעו";
        int[] r = MONTH[Math.max(1, Math.min(30, day)) - 1];
        int to = day == 29 && monthDays == 29 ? 150 : r[1];
        return range(r[0], to);
    }

    static int firstOfMonthDay(int day) {
        return MONTH[Math.max(1, Math.min(30, day)) - 1][0];
    }

    /** dow: 0 = ראשון ... 6 = שבת. */
    static String byWeek(int dow) {
        int[] r = WEEK[dow];
        return range(r[0], r[1]);
    }

    static int firstOfWeekDay(int dow) {
        return WEEK[dow][0];
    }

    private static String range(int a, int b) {
        return a == b ? "פרק " + name(a) : "פרקים " + name(a) + " - " + name(b);
    }

    /** מספר פרק באותיות, בלי גרשיים (כמו בכותרות: "תהלים כג"). */
    static String plain(int n) {
        return HebDate.gematria(n).replace("\"", "").replace("'", "");
    }

    static String name(int n) {
        return HebDate.gematria(n);
    }

    /** "כג" / "כ"ג" / "23" -> 23, או 0. */
    static int parseChapter(String s) {
        String t = s.trim().replace("\"", "").replace("'", "").replace("״", "").replace("׳", "");
        if (t.matches("\\d{1,3}")) return Integer.parseInt(t);
        int v = gematria(t);
        return v > 0 && v <= 150 && t.matches("[א-ת]{1,4}") ? v : 0;
    }

    // ---------- גימטריה ----------

    private static final String LETTERS = "אבגדהוזחטיכלמנסעפצקרשת";
    private static final int[] VALUES = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 200, 300, 400};

    /** גימטריה רגילה (אותיות סופיות כרגילות). מתעלם מכל מה שאינו אות עברית. */
    static int gematria(String s) {
        int sum = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case 'ך': c = 'כ'; break;
                case 'ם': c = 'מ'; break;
                case 'ן': c = 'נ'; break;
                case 'ף': c = 'פ'; break;
                case 'ץ': c = 'צ'; break;
                default: break;
            }
            int k = LETTERS.indexOf(c);
            if (k >= 0) sum += VALUES[k];
        }
        return sum;
    }
}
