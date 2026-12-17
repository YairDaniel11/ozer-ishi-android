// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/nlu/HebrewNumbers.kt
package il.ozerishi.nlu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * מספרים עבריים 0-9999 במילים: זכר ונקבה, סמיכות (שלושת, שתי), 11-19, עשרות, מאות, אלפים, ו' החיבור לפני חלק
 * מאוחר (שבעים ואחת, מאה ועשרים, ארבע מאות ושמונים) ואותיות שימוש על המילה הראשונה (בשבע, לשמונה, השבעים).
 * יחידה לא מקבלת חלק אחריה, כך ש"שבע עשרים" הם שני מספרים (7, 20), ומפענח השעות קורא אותם 7:20.
 */
public final class HebrewNumbers {
    private HebrewNumbers() {
    }

    /** מספר על פני המילים [start, end). prefix = אותיות השימוש של המילה הראשונה (ל ב"לשמונה"). */
    public static final class Num {
        public final int start, end, value;
        public final String prefix, digits, suffix;
        public final boolean fromWords;

        Num(int start, int end, int value, String prefix, boolean fromWords, String digits, String suffix) {
            this.start = start;
            this.end = end;
            this.value = value;
            this.prefix = prefix;
            this.fromWords = fromWords;
            this.digits = digits;
            this.suffix = suffix;
        }
    }

    interface Pred {
        boolean ok(String s);
    }

    private static final int ZERO = 0, U = 1, TEN = 2, TENS = 3, TEEN = 4, H = 5, K = 6;

    static final Map<String, Integer> UNITS = new HashMap<String, Integer>();
    private static final Set<String> TEN_WORDS = set("עשר", "עשרה", "עשרת");
    private static final Map<String, Integer> TENS_MAP = new HashMap<String, Integer>();
    private static final Map<String, Integer> HUNDREDS = new HashMap<String, Integer>();
    private static final Map<String, Integer> THOUSANDS = new HashMap<String, Integer>();

    static {
        put(UNITS, 1, "אחד", "אחת");
        put(UNITS, 2, "שניים", "שנים", "שתיים", "שתים", "שני", "שתי");
        put(UNITS, 3, "שלושה", "שלוש", "שלשה", "שלש", "שלושת", "שלשת");
        put(UNITS, 4, "ארבעה", "ארבע", "ארבעת");
        put(UNITS, 5, "חמישה", "חמש", "חמשה", "חמשת");
        put(UNITS, 6, "שישה", "שש", "ששה", "ששת");
        put(UNITS, 7, "שבעה", "שבע", "שבעת");
        put(UNITS, 8, "שמונה", "שמונת");
        put(UNITS, 9, "תשעה", "תשע", "תשעת");
        put(TENS_MAP, 20, "עשרים");
        put(TENS_MAP, 30, "שלושים", "שלשים");
        put(TENS_MAP, 40, "ארבעים");
        put(TENS_MAP, 50, "חמישים", "חמשים");
        put(TENS_MAP, 60, "שישים", "ששים");
        put(TENS_MAP, 70, "שבעים");
        put(TENS_MAP, 80, "שמונים");
        put(TENS_MAP, 90, "תשעים");
        put(HUNDREDS, 100, "מאה");
        put(HUNDREDS, 200, "מאתיים", "מאתים");
        put(THOUSANDS, 1000, "אלף");
        put(THOUSANDS, 2000, "אלפיים");
    }

    private static void put(Map<String, Integer> m, int v, String... keys) {
        for (String k : keys) m.put(k, v);
    }

    static Set<String> set(String... a) {
        return new HashSet<String>(Arrays.asList(a));
    }

    /** אותיות שימוש שנבדקות על המילה הראשונה, הקצרות קודם. */
    static final List<String> PREFIXES = Arrays.asList(
            "ב", "ל", "מ", "ה", "ו", "ש", "כ", "וב", "ול", "ומ", "וה", "וש", "וכ", "שב", "של", "שה", "מה", "כש", "לכ");

    /** שמות קבועים שיש בהם מילת מספר: נשארים מילים. */
    private static final String[][] PROTECTED = {
            {"באר", "שבע"}, {"קריית", "שמונה"}, {"קרית", "שמונה"}, {"קריית", "ארבע"},
            {"קרית", "ארבע"}, {"מאה", "שערים"}, {"אחד", "העם"}, {"אלפי", "מנשה"},
            {"שבע", "ברכות"}, {"תשעה", "באב"}, {"יום", "שני"}, {"שני", "וחמישי"},
            {"שבעת", "ימי"}, {"עשרת", "ימי"}, {"ראשון", "לציון"},
    };

    public static boolean isNumberWord(String w) {
        return UNITS.containsKey(w) || TEN_WORDS.contains(w) || TENS_MAP.containsKey(w) || HUNDREDS.containsKey(w)
                || THOUSANDS.containsKey(w) || "אפס".equals(w);
    }

    static final Pred NUMBER_WORD = new Pred() {
        @Override
        public boolean ok(String s) {
            return isNumberWord(s);
        }
    };

    /** מפריד אותיות שימוש מ-w כך ש-ok מתקיים על השאר; קודם המילה כמו שהיא. {prefix, stem} או null. */
    static String[] splitPrefix(String w, Pred ok) {
        if (ok.ok(w)) return new String[]{"", w};
        for (String p : PREFIXES) {
            if (w.length() >= p.length() + 2 && w.startsWith(p) && ok.ok(w.substring(p.length()))) {
                return new String[]{p, w.substring(p.length())};
            }
        }
        return null;
    }

    /** אורך שם מוגן שמתחיל ב-i (למילה הראשונה מותרת אות שימוש), או 0. */
    static int protectedLen(List<String> words, int i) {
        for (String[] p : PROTECTED) {
            if (i + p.length > words.size()) continue;
            String first = words.get(i);
            int extra = first.length() - p[0].length();
            boolean firstOk = first.equals(p[0]) || first.endsWith(p[0]) && extra >= 1 && extra <= 2
                    && PREFIXES.contains(first.substring(0, extra));
            if (!firstOk) continue;
            boolean ok = true;
            for (int k = 1; k < p.length; k++) {
                if (!words.get(i + k).equals(p[k])) {
                    ok = false;
                    break;
                }
            }
            if (ok) return p.length;
        }
        return 0;
    }

    private static final class Part {
        final int value, kind, mag, consumed;

        Part(int value, int kind, int mag, int consumed) {
            this.value = value;
            this.kind = kind;
            this.mag = mag;
            this.consumed = consumed;
        }
    }

    private static Part classify(List<String> words, int j, String stem) {
        String next = j + 1 < words.size() ? words.get(j + 1) : null;
        Integer u = UNITS.get(stem);
        if (u != null) {
            if ("עשר".equals(next) || "עשרה".equals(next)) return new Part(10 + u, TEEN, 2, 2);
            if ("מאות".equals(next) && u >= 3) return new Part(u * 100, H, 3, 2);
            if ("אלפים".equals(next) && u >= 3) return new Part(u * 1000, K, 4, 2);
            return new Part(u, U, 1, 1);
        }
        if (TEN_WORDS.contains(stem)) return new Part(10, TEN, 2, 1);
        Integer x = TENS_MAP.get(stem);
        if (x != null) return new Part(x, TENS, 2, 1);
        x = HUNDREDS.get(stem);
        if (x != null) return new Part(x, H, 3, 1);
        x = THOUSANDS.get(stem);
        if (x != null) return new Part(x, K, 4, 1);
        if ("אפס".equals(stem)) return new Part(0, ZERO, 0, 1);
        return null;
    }

    /** מספר במילים שמתחיל במילה i. */
    public static Num parseWordsAt(List<String> words, int i) {
        if (protectedLen(words, i) > 0) return null;
        String[] first = splitPrefix(words.get(i), NUMBER_WORD);
        if (first == null) return null;
        int value = 0;
        int j = i;
        int lastKind = -1;
        int lastMag = 99;
        while (j < words.size()) {
            String stem;
            if (j == i) {
                stem = first[1];
            } else {
                String w = words.get(j);
                if (isNumberWord(w)) stem = w;
                else if (w.length() > 2 && w.charAt(0) == 'ו' && isNumberWord(w.substring(1))) stem = w.substring(1);
                else break;
            }
            if (j > i && protectedLen(words, j) > 0) break;
            Part part = classify(words, j, stem);
            if (part == null) break;
            if (j > i) {
                boolean hadVav = stem.length() < words.get(j).length();
                if (part.mag >= lastMag) break;
                if (lastKind == U || lastKind == ZERO || part.kind == ZERO) break;
                if (part.kind == U && (lastKind == TEEN || lastKind == TEN)) break;
                // אחרי אלפים רק מאות בלי ו': "אלף תשע מאות", "אלף ומאה" - אבל לא "רמות אלף, חמש"
                if (lastKind == K && part.kind != H && !hadVav) break;
            }
            value += part.value;
            lastKind = part.kind;
            lastMag = part.mag;
            j += part.consumed;
            if (part.kind == ZERO) break;
        }
        if (j == i) return null;
        if (j == i + 1 && first[1].equals("אלף")) return null; // "אלף" לבד היא האות (רמות אלף, 5 אלף)
        return new Num(i, j, value, first[0], true, String.valueOf(value), "");
    }

    private static final Pattern DIGITS_RE = Pattern.compile("^([ובכלמהש]{0,3})-?(\\d+)([א-ת]?)$");

    /** מספר בספרות, אולי עם אות שימוש ואות של קו: 71, ל-71, ה71, 5א. */
    public static Num parseDigitsAt(List<String> words, int i) {
        Matcher m = DIGITS_RE.matcher(words.get(i));
        if (!m.matches()) return null;
        String digits = m.group(2);
        if (digits.length() > 9) return null;
        return new Num(i, i + 1, Integer.parseInt(digits), m.group(1), false, digits, m.group(3));
    }

    public static Num parseAt(List<String> words, int i) {
        Num n = parseDigitsAt(words, i);
        return n != null ? n : parseWordsAt(words, i);
    }

    /** הנרמול של המסווג: מספרים במילים הופכים לספרות, ואות שימוש למילה נפרדת (לשבעים ואחת -> ל 71). */
    public static List<String> wordsToDigits(List<String> words) {
        List<String> out = new ArrayList<String>(words.size());
        int i = 0;
        while (i < words.size()) {
            int prot = protectedLen(words, i);
            if (prot > 0) {
                for (int k = 0; k < prot; k++) out.add(words.get(i + k));
                i += prot;
                continue;
            }
            Num n = parseWordsAt(words, i);
            if (n != null) {
                if (n.prefix.length() > 0) out.add(n.prefix);
                out.add(String.valueOf(n.value));
                i = n.end;
            } else {
                out.add(words.get(i));
                i++;
            }
        }
        return out;
    }
}
