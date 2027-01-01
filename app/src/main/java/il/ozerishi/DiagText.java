// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/sys/Diag.java
package il.ozerishi;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * החלק ה"טהור" של יומן האבחון ({@link Diag}): בניית שורת JSON לכל בקשה (בלי org.json - כדי שהבדיקות ירוצו
 * גם ב-CI, שבו org.json של android.jar הוא סטאב), הסתרת הגדרות סודיות, הוספה לקובץ עם החלפה כשהוא גדל,
 * "מאיפה בקוד באה התשובה", ושאר עזרים. בלי אנדרואיד - נבדק ב-DiagTextTest.
 */
final class DiagText {
    static final String PRIVATE = "(תוכן פרטי, לא נרשם)";

    /** הבקשה כמו שהיא נכתבת ביומן: רשימת שמות וסכומים שהודבקה לא נכנסת אליו (31.12.2026). */
    static String request(String text) {
        try {
            if (text == null || !text.matches("(?s).*\\d.*\\d.*")) return text;
            Calc.Sum s = Calc.list(text);
            return s == null ? text : "(רשימת סכומים, " + s.items.size() + " שורות)";
        } catch (Throwable t) {
            return text;
        }
    }

    private DiagText() {}

    /** כמה תווים לכל היותר נשמרים מטקסט אחד (ערך מוויקיפדיה יכול להיות ארוך מאוד). */
    static final int MAX_FIELD = 1500;

    // ---------- JSON ----------

    /** מחרוזת JSON במירכאות, עם כל התווים שחייבים בריחה (וגם U+2028/9, שלא ישברו קוראי JavaScript). */
    static String quote(String s) {
        if (s == null) return "null";
        StringBuilder sb = new StringBuilder(s.length() + 2);
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                case '\b': sb.append("\\b"); break;
                case '\f': sb.append("\\f"); break;
                default:
                    if (ch < 0x20 || ch == '\u2028' || ch == '\u2029') {
                        sb.append(String.format(Locale.ROOT, "\\u%04x", (int) ch));
                    } else {
                        sb.append(ch);
                    }
            }
        }
        return sb.append('"').toString();
    }

    /** אובייקט JSON בשורה אחת. ערכי null ו-false לא נכתבים (שורה קצרה יותר). */
    static final class Obj {
        private final StringBuilder sb = new StringBuilder("{");

        private Obj key(String k) {
            if (sb.length() > 1) sb.append(',');
            sb.append(quote(k)).append(':');
            return this;
        }

        Obj put(String k, String v) {
            if (v == null) return this;
            return key(k).raw(quote(v));
        }

        Obj put(String k, long v) {
            return key(k).raw(Long.toString(v));
        }

        /** רק true נכתב. */
        Obj flag(String k, boolean v) {
            return v ? key(k).raw("true") : this;
        }

        /** מספר עשרוני (ביטחון 0..1), בשתי ספרות. */
        Obj put(String k, double v) {
            if (Double.isNaN(v) || Double.isInfinite(v)) return this;
            return key(k).raw(String.format(Locale.ROOT, "%.2f", v));
        }

        /** מערך מחרוזות; רשימה ריקה או null - לא נכתב. */
        Obj put(String k, List<String> l) {
            if (l == null || l.isEmpty()) return this;
            StringBuilder a = new StringBuilder("[");
            for (int i = 0; i < l.size(); i++) {
                if (i > 0) a.append(',');
                a.append(quote(l.get(i)));
            }
            return key(k).raw(a.append(']').toString());
        }

        /** אובייקט פנימי; null - לא נכתב. */
        Obj put(String k, Obj o) {
            if (o == null) return this;
            return key(k).raw(o.toString());
        }

        private Obj raw(String s) {
            sb.append(s);
            return this;
        }

        @Override public String toString() {
            return sb.toString() + "}";
        }
    }

    /** טקסט ארוך נחתך (עם ציון כמה נחתך), כדי שהיומן לא יתמלא בערך אחד. */
    static String clip(String s, int max) {
        if (s == null || s.length() <= max) return s;
        return s.substring(0, max) + "…(+" + (s.length() - max) + ")";
    }

    // ---------- הגדרות ----------

    /** האם מפתח הגדרה נראה סודי (קוד "איפה הטלפון", PIN, סיסמה, טוקן). */
    static boolean secretKey(String key) {
        String k = key == null ? "" : key.toLowerCase(Locale.ROOT);
        return k.equals("homeaddress") || k.contains("code") || k.contains("pin") || k.contains("pass") || k.contains("token") || k.contains("secret");
    }

    /** ערך הגדרה לייצוא: ערך של מפתח סודי מוחלף בציון אורכו בלבד. */
    static String mask(String key, Object value) {
        String s = String.valueOf(value);
        if (!secretKey(key) || value == null || s.isEmpty()) return s;
        return "(מוסתר, " + s.length() + " תווים)";
    }

    /** הגדרות שהמשתמש שומר בהן מספרים וקודים: פקודות, כינויים, חירום, מאקרו וכללים, ושיחות אחרונות. כל מספר בהן מוסתר. */
    static boolean numbersIn(String key) {
        return key.matches("commands|nicknames|emergency|macros|rules|learned|macros_wait|find_code|recent_calls|hearingFixes");
    }

    private static final String DIGIT = "(?:אפס|אחת|אחד|שתיים|שתים|שניים|שלוש|שלושה|ארבע|ארבעה|חמש|חמישה|שש|שישה|שבע|שבעה|שמונה|תשע|תשעה|עשר|עשרה|(?:אחת|שתים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע) עשרה|עשרים|שלושים|ארבעים|חמישים|שישים|שבעים|שמונים|תשעים|מאה|מאתיים|מאות|אלף|אלפיים)";
    /** מה שמקישים: ספרות או מספרים במילים, כוכבית וסולמית, ומה שמחבר ביניהם. */
    private static final String PRESS = "(?:[*#]?\\d[\\d*#]*|ו?" + DIGIT + "(?![א-ת])|ו?ה?(?:כוכבית|סולמית)(?![א-ת]))",
            PRESSES = PRESS + "(?:(?:[\\s,;.\\-]|ואז|אז|ואחר כך|אחר כך|פעמיים|ו-?(?=[\\d*#])|(?:ו?תקיש|ו?הקש|ו?לחץ|ו?תלחץ)(?![א-ת]))*" + PRESS + ")*";
    private static final Pattern DIAL = Pattern.compile("(?<![\\d.:])[+*#]?\\d{3,}[\\d\\-]*[*#]?(?:[,;pw]+[*#]?\\d[\\d*#]*)+(?![\\d.:])|[*#]\\d{2,}[\\d*#]*#?"),
            TEL = Pattern.compile("(?<![\\d.:/=-])(?:(?:\\+?972[- ]?\\d|0\\d|1[- ]?[5789]00)(?:[- ]?\\d){5,9}|5\\d{8})(?![\\d.:/])"),
            // "ואז תקיש 1 2 3 4 סולמית", "אחרי שעונים: כוכבית 1 2 34", "שלוחה 5": כל מה שמקישים
            TONES = Pattern.compile("((?<![א-ת])(?:[ושה]{0,2}(?:תקיש|תקישי|תקי|מקיש|להקיש|הקש|הקישי|תלחץ|תלחצי|לחץ|לחצי|ללחוץ|שלוחה|הקשה|הקשות)|אחרי שעונים|כשעונים|אחרי המענה)(?![א-ת])(?:[\\s:,.\\-]|על|את|ואז|אז|ה?מספר|ה?מקש|ה?קוד|ה?שלוחה)*)" + PRESSES),
            // "1234 סולמית", "כוכבית 1234"
            STAR = Pattern.compile("(?:\\d[\\d\\s,\\-]*)(?=ו?ה?(?:סולמית|כוכבית)(?![א-ת]))|((?<![א-ת])ו?ה?(?:סולמית|כוכבית)(?![א-ת])[\\s:,\\-]*)" + PRESSES),
            CODE = Pattern.compile("((?<![א-ת])[ושהבלמכ]{0,2}(?:קוד|סיסמ[אהת]|סיסמתי|פין)(?![א-ת])[^\\d\\n\"]{0,24}?|(?:PIN|pin|password)[^\\d\\n]{0,20})(?:\\d(?:[\\s,\\-]?\\d){2,}|" + DIGIT + "(?:[\\s,]+ו?" + DIGIT + "){2,})(?![\\d.:])");

    /**
     * לפני שליחת היומן: מספרי טלפון, מחרוזות חיוג עם הקשות (תא קולי), מה שמקישים אחרי שעונים, וקודים - מוסתרים
     * (25.12.2026). שעות, תאריכים, גדלים וזמנים נשארים. מהמספר נשארות שתי הספרות האחרונות, כדי שאפשר יהיה להבחין
     * בין מספרים. own - ביטויים פרטיים של הטלפון הזה ({@link #own}).
     */
    static String hide(String s, List<Pattern> own) {
        if (s == null || s.isEmpty()) return s;
        s = DIAL.matcher(s).replaceAll("(חיוג מוסתר)");
        s = TONES.matcher(s).replaceAll("$1(מוסתר)");
        Matcher t = STAR.matcher(s);
        StringBuffer x = new StringBuffer();
        while (t.find()) t.appendReplacement(x, Matcher.quoteReplacement((t.group(1) == null ? "" : t.group(1)) + "(מוסתר) "));
        s = CODE.matcher(t.appendTail(x).toString()).replaceAll("$1(מוסתר)");
        Matcher m = TEL.matcher(s);
        StringBuffer b = new StringBuffer();
        while (m.find()) m.appendReplacement(b, "(מספר ..." + m.group().substring(m.group().length() - 2) + ")");
        s = m.appendTail(b).toString();
        if (own != null) for (Pattern p : own) s = p.matcher(s).replaceAll("(מוסתר)");
        return s;
    }

    static String hide(String s) {
        return hide(s, null);
    }

    /**
     * מה שפרטי בטלפון הזה, ומוסתר בכל מקום ביומן, גם כשאין לידו מילה שמסבירה מה זה: ההקשות והקודים שבפקודות ובכינויים,
     * קוד מציאת הטלפון, וכתובת הבית.
     */
    static List<Pattern> own(Iterable<String> saved, String code, String address) {
        List<Pattern> out = new ArrayList<>();
        java.util.Set<String> digits = new java.util.LinkedHashSet<>();
        for (String v : saved) {
            if (v == null) continue;
            for (Pattern p : new Pattern[]{DIAL, TONES, STAR, CODE}) {
                Matcher m = p.matcher(v);
                while (m.find()) {
                    // "031234567,1234#": כל חלק לבד; "כוכבית 1 2 34": כל הספרות יחד
                    if (p == DIAL) for (String part : m.group().split("[^\\d]+")) digits.add(part);
                    else digits.add(m.group().replaceAll("[^\\d]+", ""));
                }
            }
        }
        if (code != null) digits.add(code.replaceAll("[^\\d]+", ""));
        for (String d : digits) if (d.length() >= 3) out.add(Pattern.compile("(?<![\\d.:])" + d.replaceAll("(?<=\\d)(?=\\d)", "[\\\\s,\\\\-]*") + "(?![\\d.:])"));
        if (code != null && code.trim().length() > 2 && !code.trim().matches("\\d+")) out.add(Pattern.compile(Pattern.quote(code.trim())));
        if (address != null && address.trim().length() > 3) out.add(Pattern.compile(Pattern.quote(address.trim())));
        return out;
    }

    /** כל המספרים (3 ספרות ומעלה) בהגדרה כמו "הפקודות שלי". */
    static String hideAll(String s) {
        return hide(s).replaceAll("[*#]?\\d[\\d\\-]{2,}[*#]?", "(מוסתר)");
    }

    // ---------- קבצים ----------

    /** השם של הקובץ הקודם: trace.jsonl -> trace.old.jsonl. */
    static File oldOf(File f) {
        String n = f.getName();
        int dot = n.lastIndexOf('.');
        return new File(f.getParentFile(), dot < 0 ? n + ".old" : n.substring(0, dot) + ".old" + n.substring(dot));
    }

    /** הוספה לקובץ; כשהוא כבר גדול מ-max הוא עובר ל-<שם>.old.<סיומת> (הקודם נמחק). */
    static synchronized void append(File f, long max, String s) throws IOException {
        if (f.length() > max) {
            File old = oldOf(f);
            //noinspection ResultOfMethodCallIgnored
            old.delete();
            if (!f.renameTo(old)) {
                //noinspection ResultOfMethodCallIgnored
                f.delete();
            }
        }
        FileOutputStream out = new FileOutputStream(f, true);
        try {
            out.write(utf8(s));
        } finally {
            out.close();
        }
    }

    static byte[] utf8(String s) {
        try {
            return s.getBytes("UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s.getBytes();
        }
    }

    /** השורות האחרונות (לא ריקות) של טקסט, כך שביחד לא יעברו את maxChars. בסדר המקורי. */
    static List<String> tail(String content, int maxChars) {
        List<String> out = new ArrayList<>();
        if (content == null) return out;
        String[] lines = content.split("\n");
        int total = 0;
        for (int i = lines.length - 1; i >= 0; i--) {
            String l = lines[i].trim();
            if (l.isEmpty()) continue;
            if (total + l.length() > maxChars && !out.isEmpty()) break;
            total += l.length();
            out.add(0, l);
        }
        return out;
    }

    // ---------- מאיפה התשובה ----------

    /** המחלקה של התשובה עצמה - לא מעניין לדווח עליה. */
    static final String REPLY_CLASS = "il.ozerishi.AssistantBase$Reply";

    /**
     * עד ארבע קריאות, מהפנימית, בתוך מחלקות העוזר (il.ozerishi.Assistant*):
     * "AssistantTools.time:40 &lt; Assistant.handleInner:172". נעצר ב-Assistant.handle. null אם אין.
     */
    static String origin(StackTraceElement[] st) {
        if (st == null) return null;
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (StackTraceElement e : st) {
            String c = e.getClassName();
            if (c == null || !c.startsWith("il.ozerishi.Assistant") || c.equals(REPLY_CLASS)) continue;
            String cls = c.substring(c.lastIndexOf('.') + 1), m = e.getMethodName();
            if (sb.length() > 0) sb.append(" < ");
            sb.append(cls).append('.').append(m);
            if (e.getLineNumber() > 0) sb.append(':').append(e.getLineNumber());
            if (++n == 4 || cls.equals("Assistant") && "handle".equals(m)) break;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    // ---------- מה נשמע ----------

    /**
     * האם מה שההכתבה שמעה שייך לבקשה הזו: בתוך 30 שניות, וגם הבקשה נשלחה בקול, או שהטקסט שלה הוא בדיוק מה
     * שנשמע (נשלח מהשדה בלי שינוי, כשהשליחה האוטומטית כבויה).
     */
    static boolean heardFits(long heardAt, long now, boolean voice, String request, String raw, String fixed) {
        if (heardAt <= 0 || now - heardAt > 30000 || now < heardAt) return false;
        if (voice) return true;
        String t = request == null ? "" : request.trim();
        return t.length() > 0 && (t.equals(fixed == null ? null : fixed.trim()) || t.equals(raw == null ? null : raw.trim()));
    }
}
