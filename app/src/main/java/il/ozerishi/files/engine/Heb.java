package il.ozerishi.files.engine;

import java.util.ArrayList;
import java.util.List;

/** עברית לחיפוש: בלי ניקוד, בלי הבדל בין אות סופית לרגילה, ועם אותיות השימוש. */
public final class Heb {
    private Heb() { }

    private static final String FINAL = "ךםןףץ", PLAIN = "כמנפצ";

    /** מילים מופרדות ברווח אחד, אותיות קטנות, בלי ניקוד וסימנים. רש"י ורש״י הופכים לרשי. */
    public static String norm(CharSequence s) {
        StringBuilder b = new StringBuilder(s.length());
        boolean gap = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 0x0591 && c <= 0x05C7 && c != 0x05BE && c != 0x05C0 && c != 0x05C3 || c == 0x200E || c == 0x200F || c == 0x00AD || c >= 0x202A && c <= 0x202E || c >= 0x2066 && c <= 0x2069) continue;
            if (c >= 0xFB1D && c <= 0xFB4F) c = presentation(c);
            // גרש וגרשיים בתוך מילה
            if ((c == '"' || c == '\'' || c == 0x05F3 || c == 0x05F4 || c == 0x201D || c == 0x2019) && b.length() > 0 && !gap) {
                continue;
            }
            // 5,000 הוא 5000
            if (c == ',' && !gap && digit(s, i - 1) && digit(s, i + 1) && digit(s, i + 2) && digit(s, i + 3) && !digit(s, i + 4)) continue;
            if (!Character.isLetterOrDigit(c) && !Character.isSurrogate(c)) {
                gap = true;
                continue;
            }
            if (gap && b.length() > 0) b.append(' ');
            gap = false;
            int f = FINAL.indexOf(c);
            b.append(f >= 0 ? PLAIN.charAt(f) : Character.toLowerCase(c));
        }
        return b.toString();
    }

    private static boolean digit(CharSequence s, int i) {
        return i >= 0 && i < s.length() && s.charAt(i) >= '0' && s.charAt(i) <= '9';
    }

    /** אותיות מוכנות עם דגש או ניקוד (ﬡ עד ﭏ), שנפוצות ב-PDF, חזרה לאות רגילה */
    private static char presentation(char c) {
        if (c >= 0xFB2A && c <= 0xFB2D) return 'ש';
        if (c >= 0xFB2E && c <= 0xFB30) return 'א';
        if (c >= 0xFB31 && c <= 0xFB4A) {
            // FB31=ב ... FB4A=ת, לפי סדר הא"ב כולל הסופיות
            final String abc = "בגדהוזחטיךכלםמןנסעףפץצקרשת";
            return abc.charAt(c - 0xFB31);
        }
        switch (c) {
            case 0xFB1D: return 'י';
            case 0xFB1F: return 'י';
            case 0xFB20: return 'ע';
            case 0xFB21: return 'א';
            case 0xFB22: return 'ד';
            case 0xFB23: return 'ה';
            case 0xFB24: return 'כ';
            case 0xFB25: return 'ל';
            case 0xFB26: return 'ם';
            case 0xFB27: return 'ר';
            case 0xFB28: return 'ת';
            case 0xFB4B: return 'ו';
            case 0xFB4C: return 'ב';
            case 0xFB4D: return 'כ';
            case 0xFB4E: return 'פ';
            case 0xFB4F: return 'א';
            default: return c;
        }
    }

    public static List<String> words(CharSequence s) {
        List<String> out = new ArrayList<>();
        for (String w : norm(s).split(" ")) if (w.length() > 0) out.add(w);
        return out;
    }

    public static boolean isHebrew(char c) {
        return c >= 0x05D0 && c <= 0x05EA;
    }

    private static final String[] PREFIX = {"ו", "ה", "ב", "ל", "מ", "ש", "כ", "וה", "וב", "ול", "ומ", "וש", "שה", "שב", "של", "שמ", "מה", "כש", "כשה", "ושה"};

    /** המילה, והמילה עם אותיות השימוש לפניה: "הסכם" מוצא גם "בהסכם" ו"וההסכם" */
    public static List<String> forms(String word) {
        List<String> out = new ArrayList<>();
        out.add(word);
        if (word.length() > 1 && isHebrew(word.charAt(0))) for (String p : PREFIX) out.add(p + word);
        return out;
    }

    /**
     * טקסט שנשמר הפוך (קובצי PDF עבריים ישנים). הסימן: אותיות סופיות בתחילת מילים ולא בסופן.
     */
    public static boolean reversed(CharSequence s) {
        int start = 0, end = 0;
        int n = Math.min(s.length(), 200000);
        for (int i = 0; i < n; i++) {
            if (FINAL.indexOf(s.charAt(i)) < 0) continue;
            boolean l = i > 0 && isHebrew(s.charAt(i - 1)), r = i + 1 < s.length() && isHebrew(s.charAt(i + 1));
            if (l && !r) end++;
            else if (r && !l) start++;
        }
        return start >= 3 && start > end * 2;
    }

    /** הופך כל שורה, ומשאיר מספרים ומילים באנגלית בכיוון הנכון */
    public static String unreverse(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (String line : s.split("\n", -1)) {
            if (out.length() > 0) out.append('\n');
            boolean heb = false;
            for (int i = 0; i < line.length() && !heb; i++) heb = isHebrew(line.charAt(i));
            if (!heb) {
                out.append(line);
                continue;
            }
            int i = line.length();
            while (i > 0) {
                char c = line.charAt(i - 1);
                if (latin(line, i - 1)) {
                    int j = i;
                    while (j > 0 && (latin(line, j - 1) || j > 1 && latin(line, j - 2)
                            && (".,:/-".indexOf(line.charAt(j - 1)) >= 0 || line.charAt(j - 1) == ' ' && (letter(line, j) || letter(line, j - 2))))) j--;
                    out.append(line, j, i);
                    i = j;
                } else {
                    out.append(c == '(' ? ')' : c == ')' ? '(' : c == '[' ? ']' : c == ']' ? '[' : c);
                    i--;
                }
            }
        }
        return out.toString();
    }

    private static boolean latin(String s, int i) {
        return s.charAt(i) < 128 && Character.isLetterOrDigit(s.charAt(i));
    }

    private static boolean letter(String s, int i) {
        return i < s.length() && latin(s, i) && !Character.isDigit(s.charAt(i));
    }
}
