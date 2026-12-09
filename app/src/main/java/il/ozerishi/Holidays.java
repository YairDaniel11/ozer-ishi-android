package il.ozerishi;

/**
 * חגים, צומות, ספירת העומר וראש חודש - לפי הלוח העברי (מנהג ארץ ישראל).
 * כל החישובים ב-RD (ימים רציפים) דרך HebDate.
 */
final class Holidays {
    private Holidays() { }

    /** חג: שם, חודש (מספור מתשרי; ניסן ואילך - יחסית לניסן), יום, מספר ימים, האם מתחיל בערב שלפני. */
    static final class Holiday {
        final String name;
        final String[] aliases;
        final int month;      // 1..6 מתשרי; 100+k = k חודשים אחרי ניסן; 50 = אדר (או אדר ב')
        final int day, days;
        final boolean evening;
        /** סוג דחייה: 0 בלי, 1 = משבת ליום ראשון, 2 = משבת לחמישי (תענית אסתר), 3 = משבת ליום ראשון (צום גדליה). */
        final int postpone;

        Holiday(String name, int month, int day, int days, boolean evening, int postpone, String... aliases) {
            this.name = name;
            this.month = month;
            this.day = day;
            this.days = days;
            this.evening = evening;
            this.postpone = postpone;
            this.aliases = aliases;
        }
    }

    static final Holiday[] ALL = {
            new Holiday("ראש השנה", 1, 1, 2, true, 0, "ראש השנה", "ר\"ה"),
            new Holiday("צום גדליה", 1, 3, 1, false, 1, "צום גדליה", "צום גדליהו"),
            new Holiday("יום כיפור", 1, 10, 1, true, 0, "יום כיפור", "יום הכיפורים", "כיפור"),
            new Holiday("סוכות", 1, 15, 7, true, 0, "סוכות", "חג הסוכות"),
            new Holiday("שמחת תורה", 1, 22, 1, true, 0, "שמחת תורה", "שמיני עצרת"),
            new Holiday("חנוכה", 3, 25, 8, true, 0, "חנוכה"),
            new Holiday("עשרה בטבת", 4, 10, 1, false, 0, "עשרה בטבת", "צום עשרה בטבת"),
            new Holiday("ט\"ו בשבט", 5, 15, 1, false, 0, "ט\"ו בשבט", "טו בשבט", "חמישה עשר בשבט"),
            new Holiday("תענית אסתר", 50, 13, 1, false, 2, "תענית אסתר"),
            new Holiday("פורים", 50, 14, 1, true, 0, "פורים"),
            new Holiday("שושן פורים", 50, 15, 1, true, 0, "שושן פורים"),
            new Holiday("פסח", 100, 15, 7, true, 0, "פסח", "חג הפסח"),
            new Holiday("ל\"ג בעומר", 101, 18, 1, true, 0, "ל\"ג בעומר", "לג בעומר"),
            new Holiday("שבועות", 102, 6, 1, true, 0, "שבועות", "חג השבועות"),
            new Holiday("י\"ז בתמוז", 103, 17, 1, false, 1, "י\"ז בתמוז", "יז בתמוז", "שבעה עשר בתמוז"),
            new Holiday("תשעה באב", 104, 9, 1, true, 1, "תשעה באב", "ט' באב", "ט באב"),
    };

    /** מחפש חג לפי טקסט חופשי ("מתי חנוכה", "כמה ימים לפסח"). הכינוי הארוך ביותר שמתאים גובר. */
    static Holiday find(String text) {
        Holiday best = null;
        int bestLen = 0;
        for (Holiday h : ALL) {
            for (String a : h.aliases) {
                if (a.length() > bestLen && text.contains(a)) {
                    best = h;
                    bestLen = a.length();
                }
            }
        }
        return best;
    }

    /** RD של היום הראשון של החג בשנה העברית y (אחרי דחייה). */
    static long start(Holiday h, int y) {
        int m;
        if (h.month == 50) m = HebDate.isLeap(y) ? 7 : 6;
        else if (h.month >= 100) m = HebDate.nisan(y) + (h.month - 100);
        else m = h.month;
        long rd = HebDate.rdOf(y, m, h.day);
        boolean shabbat = rd % 7 == 6;
        if (shabbat && h.postpone == 1) rd += 1;
        if (shabbat && h.postpone == 2) rd -= 2;
        return rd;
    }

    /** המופע הקרוב של החג שעוד לא הסתיים (ייתכן שהוא היום). */
    static long next(Holiday h, long today) {
        int y = HebDate.yearOf(today);
        for (int k = 0; k < 2; k++) {
            long s = start(h, y + k);
            if (s + h.days - 1 >= today) return s;
        }
        return start(h, y + 1);
    }

    /** המופע האחרון של החג שכבר התחיל לפני היום (לא כולל מופע שמתחיל היום). */
    static long prev(Holiday h, long today) {
        int y = HebDate.yearOf(today);
        for (int k = 0; k < 3; k++) {
            long s = start(h, y - k);
            if (s < today) return s;
        }
        return start(h, y - 2);
    }

    /** יום העומר (1..49) ביום הנתון, או 0. */
    static int omer(long rd) {
        int y = HebDate.yearOf(rd);
        long first = HebDate.rdOf(y, HebDate.nisan(y), 16);
        long d = rd - first + 1;
        return d >= 1 && d <= 49 ? (int) d : 0;
    }

    /** "שהם שבוע אחד ושלושה ימים" וכו'. */
    static String omerText(int n) {
        StringBuilder sb = new StringBuilder();
        sb.append(n == 1 ? "יום אחד לעומר" : n + " ימים לעומר");
        if (n >= 7) {
            int w = n / 7, d = n % 7;
            sb.append(", שהם ").append(w == 1 ? "שבוע אחד" : w + " שבועות");
            if (d > 0) sb.append(d == 1 ? " ויום אחד" : " ו-" + d + " ימים");
        }
        return sb.toString();
    }

    /** ראש החודש הקרוב: [RD ראשון, מספר ימים (1/2), שנה, חודש]. */
    static long[] nextRoshChodesh(long today) {
        int y = HebDate.yearOf(today);
        for (int k = 0; k < 2; k++) {
            int yy = y + k;
            int months = HebDate.isLeap(yy) ? 13 : 12;
            for (int m = 2; m <= months + 1; m++) {
                // ראש חודש m (תשרי של השנה הבאה אינו ראש חודש רגיל - ראש השנה)
                if (m > months) break;
                long first = HebDate.rdOf(yy, m, 1);
                int prevLen = HebDate.daysInMonth(yy, m - 1);
                long begin = prevLen == 30 ? first - 1 : first;
                if (first >= today) return new long[]{begin, prevLen == 30 ? 2 : 1, yy, m};
            }
        }
        return null;
    }
}
