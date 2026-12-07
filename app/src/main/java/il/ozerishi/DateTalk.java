package il.ozerishi;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * זיהוי תאריכים במשפט: עברי ("כ"ג אדר", "ט"ו בשבט", "י' שבט הבא") ולועזי ("5 במרץ", "12.3.2027").
 * הכול ב-RD (ימים רציפים) כמו HebDate.
 */
final class DateTalk {
    private DateTalk() { }

    // ---------- עברי ----------

    /** סוג חודש: 1-5 תשרי..שבט, ADAR, ADAR1, ADAR2, ונ"ס+k לניסן..אלול. */
    static final int ADAR = 50, ADAR1 = 51, ADAR2 = 52, NISAN = 100;

    private static final String[][] HEB_MONTHS = {
            {"1", "תשרי"}, {"2", "חשוון", "חשון", "מרחשוון", "מרחשון", "חשוואן"}, {"3", "כסלו", "כסליו"}, {"4", "טבת"},
            {"5", "שבט"}, {"50", "אדר"}, {"100", "ניסן"}, {"101", "אייר", "איר"}, {"102", "סיוון", "סיון"},
            {"103", "תמוז"}, {"104", "אב", "מנחם אב"}, {"105", "אלול"}};

    /** תאריך עברי שזוהה: יום, סוג חודש, ומה נשאר מהמשפט. */
    static final class Heb {
        final int day, kind;
        final String rest;

        Heb(int day, int kind, String rest) {
            this.day = day;
            this.kind = kind;
            this.rest = rest;
        }
    }

    private static int monthKind(String w) {
        for (String[] row : HEB_MONTHS) for (int i = 1; i < row.length; i++) if (row[i].equals(w)) return Integer.parseInt(row[0]);
        return 0;
    }

    /** יום בחודש עברי: ספרות, אותיות (כ"ג, י', טו) או מילים. [יום, מילים] או null. */
    private static int[] hebDay(String[] w, int i, boolean lettersOk) {
        String a = w[i].replaceFirst("^(ב|ה|ל)-", "");
        if (a.matches("\\d{1,2}")) return new int[]{Integer.parseInt(a), 1};
        String letters = a.replace("\"", "").replace("'", "");
        boolean marked = a.contains("\"") || a.endsWith("'");
        if ((marked || lettersOk) && letters.matches("[א-ת]{1,2}") && !letters.matches("^(אב|אל|בו|כל|לא|על|מה|זה|את|עד|של|גם|רק)$")) {
            int v = Tehillim.gematria(letters);
            if (v >= 1 && v <= 30) return new int[]{v, 1};
        }
        HebNum.Num n = HebNum.parse(w, i);
        if (n != null && n.value >= 1 && n.value <= 30) return new int[]{n.value, n.words};
        return null;
    }

    /** תאריך עברי ראשון במשפט, או null. */
    static Heb hebrew(String t) {
        String[] w = t.trim().split("\\s+");
        for (int i = 0; i < w.length - 1; i++) {
            int[] d = hebDay(w, i, true);
            if (d == null) continue;
            int j = i + d[1];
            if (j >= w.length) continue;
            String mw = w[j];
            int kind = monthKind(mw);
            if (kind == 0 && mw.length() > 2 && mw.charAt(0) == 'ב') kind = monthKind(mw.substring(1));
            if (kind == 0 && mw.startsWith("לחודש") && j + 1 < w.length) {
                j++;
                kind = monthKind(w[j]);
            }
            if (kind == 0 && (mw.equals("מנחם") || mw.equals("במנחם")) && j + 1 < w.length && w[j + 1].equals("אב")) {
                j++;
                kind = 104;
            }
            if (kind == 0) continue;
            // אותיות בלי גרשיים ("טו בשבט") - רק כשבאמת אחריהן שם חודש, וזה המצב כאן
            int end = j + 1;
            if (kind == ADAR && end < w.length) {
                String q = w[end];
                if (q.equals("א'") || q.equals("א") || q.equals("ראשון") || q.equals("א׳")) { kind = ADAR1; end++; }
                else if (q.equals("ב'") || q.equals("ב") || q.equals("שני") || q.equals("ב׳")) { kind = ADAR2; end++; }
            }
            StringBuilder rest = new StringBuilder();
            for (int k = 0; k < w.length; k++) {
                if (k >= i && k < end) continue;
                if (rest.length() > 0) rest.append(' ');
                rest.append(w[k]);
            }
            return new Heb(d[0], kind, rest.toString());
        }
        return null;
    }

    /** החודש (מספור מתשרי) בשנה y. באדר סתם בשנה מעוברת - מחזיר את אדר א' (הקורא בודק גם את אדר ב'). */
    static int month(int kind, int y) {
        boolean leap = HebDate.isLeap(y);
        if (kind == ADAR || kind == ADAR1) return 6;
        if (kind == ADAR2) return leap ? 7 : 6;
        if (kind >= NISAN) return HebDate.nisan(y) + (kind - NISAN);
        return kind;
    }

    /**
     * המופעים לבדיקה בשנה y: בדרך כלל אחד. "אדר" סתם בשנה מעוברת - גם אדר א' וגם אדר ב'
     * (לא מכריעים: יום הולדת/פורים נוהגים באדר ב', ויש מנהגים שונים ביארצייט - מציגים את שניהם).
     */
    static int[] months(int kind, int y) {
        if (kind == ADAR && HebDate.isLeap(y)) return new int[]{6, 7};
        return new int[]{month(kind, y)};
    }

    // ---------- לועזי ----------

    private static final String[][] GREG_MONTHS = {
            {"ינואר"}, {"פברואר"}, {"מרץ", "מרס"}, {"אפריל"}, {"מאי"}, {"יוני"}, {"יולי"}, {"אוגוסט"},
            {"ספטמבר"}, {"אוקטובר"}, {"נובמבר"}, {"דצמבר"}};

    private static int gregMonth(String w) {
        String a = w;
        for (int pass = 0; pass < 2; pass++) {
            for (int m = 0; m < 12; m++) for (String n : GREG_MONTHS[m]) if (n.equals(a)) return m + 1;
            if (a.length() > 2 && (a.charAt(0) == 'ב' || a.charAt(0) == 'ל')) a = a.substring(1).replaceFirst("^-", "");
            else break;
        }
        return 0;
    }

    private static final Pattern NUMERIC = Pattern.compile("(?:^|\\s|-)(\\d{1,2})[./](\\d{1,2})(?:[./](\\d{2,4}))?(?=\\s|$)");

    /**
     * תאריך לועזי במשפט: {שנה, חודש, יום, שנה צוינה (1/0)}, או null.
     * "5 במרץ", "חמישה במרץ 2027", "ה-5 במרץ", "12.3.2027", "12/3".
     */
    static int[] gregorian(String t) {
        Matcher m = NUMERIC.matcher(t);
        if (m.find()) {
            int d = Integer.parseInt(m.group(1)), mo = Integer.parseInt(m.group(2));
            int y = 0;
            if (m.group(3) != null) {
                y = Integer.parseInt(m.group(3));
                if (y < 100) y += 2000;
            }
            if (mo >= 1 && mo <= 12 && d >= 1 && d <= 31) return new int[]{y, mo, d, y > 0 ? 1 : 0};
        }
        String[] w = t.trim().split("\\s+");
        for (int i = 0; i < w.length - 1; i++) {
            String a = w[i].replaceFirst("^(ה|ב|ל)-", "");
            int day = 0, used = 1;
            if (a.matches("\\d{1,2}")) day = Integer.parseInt(a);
            else {
                HebNum.Num n = HebNum.parse(w, i);
                if (n != null) {
                    day = n.value;
                    used = n.words;
                }
            }
            if (day < 1 || day > 31 || i + used >= w.length) continue;
            int mo = gregMonth(w[i + used]);
            if (mo == 0) continue;
            int y = 0;
            if (i + used + 1 < w.length && w[i + used + 1].matches("\\d{4}")) y = Integer.parseInt(w[i + used + 1]);
            return new int[]{y, mo, day, y > 0 ? 1 : 0};
        }
        return null;
    }

    private static final int[] GREG_LEN = {31, 29, 31, 30, 31, 30, 31, 31, 30, 31, 30, 31};

    /** RD של תאריך לועזי; שנה 0 = המופע הקרוב (היום או אחריו). -1 אם התאריך לא קיים. */
    static long gregRd(int[] g, long today, int thisYear) {
        int y = g[0], mo = g[1], d = g[2];
        if (d > GREG_LEN[mo - 1]) return -1;
        if (y > 0) {
            if (mo == 2 && d == 29 && !((y % 4 == 0 && y % 100 != 0) || y % 400 == 0)) return -1;
            return HebDate.fixedFromGregorian(y, mo, d);
        }
        for (int k = 0; k < 8; k++) {
            int yy = thisYear + k;
            if (mo == 2 && d == 29 && !((yy % 4 == 0 && yy % 100 != 0) || yy % 400 == 0)) continue;
            long rd = HebDate.fixedFromGregorian(yy, mo, d);
            if (rd >= today) return rd;
        }
        return -1;
    }

    /** UPCOMING = הקרוב (גם היום); STRICT_NEXT = הקרוב אחרי היום; THIS_YEAR = בשנה העברית הנוכחית; NEXT_YEAR = בשנה העברית הבאה. */
    static final int UPCOMING = 0, STRICT_NEXT = 1, THIS_YEAR = 2, NEXT_YEAR = 3;

    /** המופעים של תאריך עברי: {RD, שנה, חודש}. שניים רק ב"אדר" סתם בשנה מעוברת. ריק אם אין יום כזה. */
    static List<long[]> hebRds(Heb h, long today, int mode) {
        List<long[]> out = new ArrayList<>();
        int y0 = HebDate.yearOf(today);
        if (mode == NEXT_YEAR) y0++;
        boolean fixed = mode == THIS_YEAR || mode == NEXT_YEAR;
        for (int k = 0; k < 3 && out.isEmpty(); k++) {
            int y = y0 + k;
            for (int m : months(h.kind, y)) {
                if (h.day > HebDate.daysInMonth(y, m)) continue;
                long rd = HebDate.rdOf(y, m, h.day);
                if (fixed || (mode == STRICT_NEXT ? rd > today : rd >= today)) out.add(new long[]{rd, y, m});
            }
            if (fixed) break;
        }
        return out;
    }
}
