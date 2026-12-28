// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/nlu/TextNorm.kt
package il.ozerishi.nlu;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/** נרמול טקסט. המסווג וחילוץ המשבצות מתחילים שניהם מ-{@link #surface}. תרגום מדויק של TextNorm.kt. */
public final class TextNorm {
    private TextNorm() {
    }

    /** מילה אחת במשפט כפי שחילוץ המשבצות רואה אותה. w שומר סימנים בתוך המילה (ג'ימייל, אחה"צ, 7:30, ל-71). */
    public static final class Tok {
        public final String w;
        public final int start, end;
        /** סימן הפיסוק שאחרי המילה, או null. */
        public final Character punctAfter;

        Tok(String w, int start, int end, Character punctAfter) {
            this.w = w;
            this.start = start;
            this.end = end;
            this.punctAfter = punctAfter;
        }

        @Override
        public String toString() {
            return w;
        }
    }

    private static final Pattern WS = Pattern.compile("\\s+");

    public static boolean isHeb(char c) {
        return c >= 'א' && c <= 'ת';
    }

    public static boolean isDigit(char c) {
        return c >= '0' && c <= '9';
    }

    public static boolean isLatin(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
    }

    public static boolean isWordChar(char c) {
        return isHeb(c) || isDigit(c) || isLatin(c);
    }

    /** Kotlin's Char.isWhitespace (trim / isBlank שם). */
    static boolean ktSpace(char c) {
        return Character.isWhitespace(c) || Character.isSpaceChar(c);
    }

    /** Kotlin's String.trim(). */
    static String ktTrim(CharSequence s) {
        int a = 0, b = s.length();
        while (a < b && ktSpace(s.charAt(a))) a++;
        while (b > a && ktSpace(s.charAt(b - 1))) b--;
        return s.subSequence(a, b).toString();
    }

    /** Kotlin's String.isBlank(). */
    public static boolean isBlank(String s) {
        for (int i = 0; i < s.length(); i++) if (!ktSpace(s.charAt(i))) return false;
        return true;
    }

    /**
     * ניקוי יוניקוד שלא משנה מילים: NFC, בלי ניקוד וטעמים, בלי סימני כיווניות, סוג אחד של מירכאות ומקפים,
     * אותיות לטיניות קטנות, רווח אחד.
     */
    public static String surface(String s) {
        String t = Normalizer.normalize(s, Normalizer.Form.NFC);
        StringBuilder sb = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char ch = t.charAt(i);
            switch (ch) {
                case '\u05BE': case '\u2010': case '\u2011': case '\u2012': case '\u2013': case '\u2014': case '\u2212':
                    sb.append('-');
                    break;
                case '\u05F3': case '\u2018': case '\u2019': case '\u201B': case '`': case '\u00B4':
                    sb.append('\'');
                    break;
                case '\u05F4': case '\u201C': case '\u201D': case '\u201E': case '\u00AB': case '\u00BB':
                    sb.append('"');
                    break;
                case '\u00A0': case '\t': case '\n': case '\r': case '\u2009': case '\u202F':
                    sb.append(' ');
                    break;
                default:
                    if (ch >= '\u0591' && ch <= '\u05C7') break;
                    if (ch >= '\u200B' && ch <= '\u200F' || ch >= '\u202A' && ch <= '\u202E'
                            || ch >= '\u2066' && ch <= '\u2069' || ch == '\uFEFF') break;
                    sb.append(Character.toLowerCase(ch));
            }
        }
        return ktTrim(WS.matcher(sb).replaceAll(" "));
    }

    /** אפשרויות הנרמול של המסווג; נשמרות בקובץ המודל כדי שהאימון והריצה יסכימו. */
    public static final class Options {
        public final boolean numWords, maskDigits;

        public Options(boolean numWords, boolean maskDigits) {
            this.numWords = numWords;
            this.maskDigits = maskDigits;
        }
    }

    /**
     * הקלט של המסווג: אותיות, ספרות ורווחים בלבד. גרש וגרשיים נמחקים (ג'ימייל -> גימייל), '%' הופך למילה אחוז,
     * אות שימוש נפרדת ממספר (ל-71, ל71 -> ל 71), מספרים במילים הופכים לספרות (שבעים ואחת -> 71) והספרות
     * (לפי האפשרות) מוחלפות ב-0 (71 -> 00).
     */
    public static String forClassifier(String text, Options o) {
        String s = surface(text);
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (isHeb(ch)) {
                sb.append(ch);
                if (i + 1 < s.length() && isDigit(s.charAt(i + 1))) sb.append(' ');
            } else if (isLatin(ch) || isDigit(ch)) {
                sb.append(ch);
            } else if (ch == ':' && i > 0 && isDigit(s.charAt(i - 1)) && i + 1 < s.length() && isDigit(s.charAt(i + 1))) {
                sb.append(':');
            } else if (ch == '\'' || ch == '"') {
                // נמחק
            } else if (ch == '%') {
                sb.append(" אחוז ");
            } else {
                sb.append(' ');
            }
        }
        List<String> words = splitSpaces(sb);
        if (o.numWords) words = HebrewNumbers.wordsToDigits(words);
        String out = join(words, " ");
        return o.maskDigits ? maskDigits(out) : out;
    }

    /** המילים שבין הרווחים, בלי מילים ריקות. */
    static List<String> splitSpaces(CharSequence s) {
        List<String> out = new ArrayList<String>();
        int a = 0;
        for (int i = 0; i <= s.length(); i++) {
            if (i == s.length() || s.charAt(i) == ' ') {
                if (i > a) out.add(s.subSequence(a, i).toString());
                a = i + 1;
            }
        }
        return out;
    }

    static String join(List<String> l, String sep) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) sb.append(sep);
            sb.append(l.get(i));
        }
        return sb.toString();
    }

    public static String maskDigits(String s) {
        char[] c = s.toCharArray();
        for (int i = 0; i < c.length; i++) if (isDigit(c[i])) c[i] = '0';
        return new String(c);
    }

    private static boolean isSplit(char c) {
        switch (c) {
            case ',': case '?': case '!': case ';': case '(': case ')': case '[': case ']': case '{': case '}': case '\u2026':
                return true;
            default:
                return false;
        }
    }

    /**
     * המילים של מחרוזת (אחרי surface) לחילוץ המשבצות. פיסוק בתחילת מילה ובסופה מוסר, והסימן שבא אחריה נזכר
     * (':' פותח תוכן הודעה, ',' ו-'?' סוגרים שם).
     */
    public static List<Tok> tokens(String s) {
        List<Tok> out = new ArrayList<Tok>();
        int i = 0;
        while (i < s.length()) {
            if (s.charAt(i) == ' ') {
                i++;
                continue;
            }
            int j = i;
            while (j < s.length() && s.charAt(j) != ' ' && !isSplit(s.charAt(j))) j++;
            int a = i, b = j;
            while (a < b && !isWordChar(s.charAt(a))) a++;
            Character punct = null;
            while (b > a && !isWordChar(s.charAt(b - 1))) {
                // גרש של קיצור מיד אחרי אות עברית נשאר: א' , ג'
                if (s.charAt(b - 1) == '\'' && b - 2 >= a && isHeb(s.charAt(b - 2))) break;
                punct = s.charAt(b - 1);
                b--;
            }
            if (j < s.length() && isSplit(s.charAt(j))) punct = s.charAt(j);
            if (a < b) {
                out.add(new Tok(s.substring(a, b), a, b, punct));
            } else if (punct != null && !out.isEmpty() && out.get(out.size() - 1).punctAfter == null) {
                Tok l = out.remove(out.size() - 1);
                out.add(new Tok(l.w, l.start, l.end, punct));
            }
            i = j < s.length() && isSplit(s.charAt(j)) ? j + 1 : j;
        }
        return out;
    }
}
