package il.ozerishi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * מחשבון בעברית מדוברת: "כמה זה שבע כפול שמונה", "15 אחוז מ-240", "100 חלקי 3", "12+5*2".
 * מחזיר null אם הטקסט אינו תרגיל.
 */
final class Calc {
    private Calc() { }

    /** תוצאה: הביטוי כפי שהובן, והערך. */
    static final class Result {
        final String expr;
        final double value;
        final String error;

        Result(String expr, double value, String error) {
            this.expr = expr;
            this.value = value;
            this.error = error;
        }
    }

    private static final String PCT = "%";

    // efrul-port: understanding - שורש וחזקה ("מה השורש של 144", "2 בחזקת 10", "7 בריבוע")
    private static final java.util.regex.Pattern SQRT = java.util.regex.Pattern.compile(
            "^(?:ה)?שורש(?: (?:ה)?ריבועי)?(?: של| ממספר| מהמספר| מ-?)? ?(?:המספר |מספר )?(\\S+(?: \\S+){0,3})$");
    private static final java.util.regex.Pattern POW = java.util.regex.Pattern.compile(
            "^(?:המספר |מספר )?(\\S+(?: \\S+){0,3}) (?:בחזקת (\\S+(?: \\S+)?)|(בריבוע|בשלישית))$");
    /** "חזקה ממספר 5", "חזקה מ5", "מה החזקה של 5" - ריבוע המספר. */
    private static final java.util.regex.Pattern SQUARE = java.util.regex.Pattern.compile(
            "^(?:ה)?חזקה(?: (?:ה)?(?:שנייה|ריבועית))?(?: של| ממספר| מהמספר| מ-?)? ?(?:המספר |מספר )?(\\S+(?: \\S+){0,3})$");

    private static Double num(String x) {
        x = x.trim();
        if (x.matches("\\d+(\\.\\d+)?")) return Double.parseDouble(x);
        String[] w = x.split("\\s+");
        HebNum.Num n = HebNum.parse(w, 0);
        return n != null && n.words == w.length ? (double) n.value : null;
    }

    static Result eval(String text) {
        java.util.regex.Matcher mm = SQRT.matcher(text.trim());
        if (mm.find()) {
            Double v = num(mm.group(1));
            if (v == null) return null;
            if (v < 0) return new Result("√" + format(v), 0, "אין שורש למספר שלילי.");
            return new Result("√" + format(v), Math.sqrt(v), null);
        }
        mm = SQUARE.matcher(text.trim());
        if (mm.find()) {
            Double b = num(mm.group(1));
            if (b == null) return null;
            return new Result(format(b) + "^2", b * b, null);
        }
        mm = POW.matcher(text.trim());
        if (mm.find()) {
            Double b = num(mm.group(1));
            Double e = mm.group(3) != null ? (mm.group(3).equals("בריבוע") ? 2.0 : 3.0) : num(mm.group(2));
            if (b == null || e == null || e > 64) return null;
            return new Result(format(b) + "^" + format(e), Math.pow(b, e), null);
        }
        // "3,162" = 3162 (פסיק של אלפים); פסיק אחר - הפסקה בדיבור ("שלושת אלפים, מאה...") - יומן 17.12.2026
        String s = " " + text.replaceAll("(?<=\\d),(?=\\d{3}(?!\\d))", "").replace(',', ' ') + " ";
        // סימנים -> מילים מופרדות
        s = s.replace("×", " * ").replace("÷", " / ").replace("+", " + ").replace("*", " * ")
                .replace("/", " / ").replace("(", " ( ").replace(")", " ) ").replace("%", " אחוז ");
        // מינוס בין מספרים (לא "מ-240")
        s = s.replaceAll("(\\d)\\s*-\\s*(\\d)", "$1 - $2");
        s = s.replaceAll(" מ-", " מ").replaceAll(" ([לב])-(?=\\d)", " $1"); // "לחלק ל-12"
        String[] w = s.trim().split("\\s+");
        List<String> tok = new ArrayList<>();
        StringBuilder shown = new StringBuilder();
        int i = 0;
        boolean anyOp = false;
        while (i < w.length) {
            String a = w[i];
            String op = op(w, i);
            if (op != null) {
                // "לחלק ל 3", "מחולק ב 3" - מילת היחס שייכת לאופרטור
                int used = (a.equals("לחלק") || a.equals("מחולק")) && i + 1 < w.length
                        && (w[i + 1].equals("ל") || w[i + 1].equals("ב")) ? 2 : 1;
                tok.add(op);
                shown.append(' ').append(op.equals(PCT) ? "% מ-" : op).append(' ');
                anyOp = true;
                i += used;
                // "לחלק על 12", "לחלק עליה 12" (כך נשמע)
                if (op.equals("/") && i + 1 < w.length && w[i].matches("^(על|עליה|עלי|עליו)$")) i++;
                // "לחלק ל3", "לחלק לשלוש"
                if (op.equals("/") && i < w.length && w[i].length() > 1 && (w[i].charAt(0) == 'ל' || w[i].charAt(0) == 'ב')
                        && (Character.isDigit(w[i].charAt(1)) || HebNum.parse(new String[]{w[i].substring(1)}, 0) != null)) {
                    w[i] = w[i].substring(1);
                }
                // "אחוז מ240" / "אחוז מ 240": ה-מ' שייכת לאופרטור
                if (op.equals(PCT) && i < w.length) {
                    if (w[i].equals("מ") || w[i].equals("מתוך")) i++;
                    else if (w[i].startsWith("מ") && w[i].length() > 1 && Character.isDigit(w[i].charAt(1))) w[i] = w[i].substring(1);
                }
                continue;
            }
            if (a.equals("(") || a.equals(")")) {
                tok.add(a);
                shown.append(a);
                i++;
                continue;
            }
            if (a.matches("\\d+(\\.\\d+)?")) {
                tok.add(a);
                shown.append(a);
                i++;
                continue;
            }
            // "אלף", "ארבעת אלפים מאתיים", "חמשת אלפים חמש מאות ארבעים ושבע" - לפני המספרים הקטנים
            HebNum.Num n = HebNum.big(w, i);
            if (n == null) n = HebNum.parse(w, i);
            if (n != null) {
                tok.add(String.valueOf(n.value));
                shown.append(n.value);
                i += n.words;
                continue;
            }
            // "חצי מ-90", "שליש של 600", "רבע מ80" (efrul-port: understanding)
            String frac = a.equals("חצי") ? "0.5" : a.equals("שליש") ? "(1/3)" : a.equals("רבע") ? "0.25" : null;
            if (frac != null && i + 1 < w.length) {
                String nx = w[i + 1];
                boolean prep = nx.equals("מ") || nx.equals("של") || nx.equals("מתוך");
                boolean glued = nx.length() > 1 && nx.charAt(0) == 'מ' && Character.isDigit(nx.charAt(1));
                if (prep || glued) {
                    if (frac.equals("(1/3)")) { tok.add("1"); tok.add("/"); tok.add("3"); } else tok.add(frac);
                    tok.add("*");
                    shown.append(a).append(" מ- ");
                    anyOp = true;
                    if (glued) { w[i + 1] = nx.substring(1); i += 1; } else i += 2;
                    continue;
                }
            }
            return null; // מילה שאינה חלק מתרגיל
        }
        if (!anyOp || tok.isEmpty()) return null;
        String expr = shown.toString().replaceAll("\\s+", " ").trim();
        try {
            Parser p = new Parser(tok);
            double v = p.expr();
            if (p.pos != tok.size()) return null;
            if (Double.isInfinite(v) || Double.isNaN(v)) return new Result(expr, 0, "אי אפשר לחלק באפס.");
            return new Result(expr, v, null);
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String op(String[] w, int i) {
        String a = w[i];
        switch (a) {
            case "+": case "ועוד": case "פלוס": case "וגם": return "+";
            case "-": case "פחות": case "מינוס": return "-";
            case "*": case "כפול": case "כפל": case "פעמים": case "x": case "X": return "*";
            case "/": case "חלקי": case "חלק": return "/";
            case "אחוז": case "אחוזים": return PCT;
            case "לחלק": case "מחולק": return "/";
            default: return null;
        }
    }

    // ---------- מנתח רקורסיבי: expr = term (+|- term)* ; term = factor (*|/|% factor)* ----------

    private static final class Parser {
        final List<String> l;
        int pos;

        Parser(List<String> l) { this.l = l; }

        boolean at(String t) { return pos < l.size() && l.get(pos).equals(t); }

        double expr() {
            double v = term();
            while (at("+") || at("-")) {
                String o = l.get(pos++);
                double r = term();
                v = o.equals("+") ? v + r : v - r;
            }
            return v;
        }

        double term() {
            double v = factor();
            while (at("*") || at("/") || at(PCT)) {
                String o = l.get(pos++);
                double r = factor();
                if (o.equals("*")) v *= r;
                else if (o.equals("/")) v /= r;
                else v = v * r / 100.0;
            }
            return v;
        }

        double factor() {
            String t = l.get(pos++);
            if (t.equals("-")) return -factor();
            if (t.equals("(")) {
                double v = expr();
                if (!l.get(pos++).equals(")")) throw new IllegalStateException();
                return v;
            }
            return Double.parseDouble(t);
        }
    }

    // ---------- סכום של רשימה ("חשב לי את הסכום הכולל: אבא 60 אמא 35") - 21.12.2026 ----------

    /** בקשה לסכום, והרשימה שאחריה (קבוצה 1). */
    static final java.util.regex.Pattern SUM = java.util.regex.Pattern.compile(
            "^(?:(?:תחשב|חשב|תחשבי|חשבי|תגיד|אמור|תגידי|מה|כמה)(?: לי)?(?: את)? )?(?:ה)?(?:סכום|סך הכל|סה\"כ|סיכום|סך)(?: (?:ה)?(?:כולל|כללי|כולו))?"
                    + "(?: (?:של|הבא|הבאה|הבאים|מ|מתוך|ל))*\\s*:?\\s*([\\s\\S]+)$"
                    + "|^(?:תסכם|סכם|תסכמי|סכמי|תחבר|חבר|תחברי)(?: לי)?(?: את)?(?: (?:ה)?(?:מספרים|סכומים|רשימה))?(?: הבאים| הבאה| הבא)?\\s*:?\\s*([\\s\\S]+)$");

    /** פריט ברשימה: התווית (יכולה להיות ריקה) והסכום. */
    static final class Item {
        final String label;
        final double value;

        Item(String l, double v) {
            label = l;
            value = v;
        }
    }

    /**
     * הפריטים ברשימה: כל מספר (בספרות, גם 1,200 ו-12.5) עם המילים שלפניו כתווית - "אבא 60 אמא 35",
     * שורות מפתק ("שמעון 40\nראובן 25"), "60 + 35". מילת מטבע אחרי מספר לא נחשבת תווית. ריק = אין מספרים.
     */
    static List<Item> items(String body) {
        List<Item> out = new ArrayList<>();
        String b = body.replaceAll("(?<=\\d),(?=\\d{3}(?!\\d))", "").replace("₪", " ש\"ח ");
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(-?\\d+(?:\\.\\d+)?)").matcher(b);
        int last = 0;
        while (m.find()) {
            String seg = b.substring(last, m.start());
            // ברשימה של שורות: התווית היא מה שבשורה של המספר (כותרת כמו "הוצאות" בשורה משלה - לא חלק ממנה)
            int nl = seg.lastIndexOf('\n');
            String label = (nl >= 0 ? seg.substring(nl + 1) : seg).replaceAll("[+=:;\\r\\t]", " ")
                    .replaceFirst("^\\s*(ש\"ח|שקל|שקלים|שח|ש'ח|דולר|דולרים|אירו|ו-?)(?![א-ת])", "")
                    .replaceAll("\\s+", " ").trim().replaceAll("^[,.]+|[,.]+$", "").trim();
            label = label.replaceFirst("^ו(?=\\S)", "").trim();
            // "פחות שכירות 3000", "- 20": מורידים מהסכום; "ועוד", "פלוס", "+" - רק מחברים
            boolean minus = label.matches("^(פחות|מינוס|-)(\\s.*|$)");
            label = label.replaceFirst("^(פחות|מינוס|ועוד|פלוס|-)(\\s+|$)", "").trim();
            double v = Double.parseDouble(m.group(1));
            out.add(new Item(label, minus ? -v : v));
            last = m.end();
        }
        return out;
    }

    /**
     * טקסט שהודבק בלי בקשה, שהוא רשימת סכומים: לפחות 3 שורות שכל אחת מהן נגמרת במספר (אפשר עם ש"ח),
     * ושאר השורות כותרות בלי מספרים או ריקות. 21.12.2026: רשימת הוצאות מפתק.
     */
    static boolean isAmountList(String raw) {
        String[] lines = raw.split("\\r?\\n");
        int amounts = 0;
        for (String l : lines) {
            String x = l.trim();
            if (x.length() == 0) continue;
            if (x.matches(".*\\S\\s+-?[\\d,]*\\d(\\.\\d+)?\\s*(ש\"ח|שקל|שקלים|₪)?")) amounts++;
            else if (x.matches(".*\\d.*")) return false;
        }
        return amounts >= 3;
    }

    /** "לחם 7 גבינה 15 דבק 6" בשורה אחת: לפחות 3 זוגות של מילים ומספר, ולא יותר מזה. */
    static boolean isAmountPairs(String t) {
        String x = t.trim().replaceAll("(?<=\\d),(?=\\d{3}(?!\\d))", "");
        return x.matches("^(?:[^\\d\\n]*[א-ת][^\\d\\n]*\\s+\\d+(?:\\.\\d+)?\\s*(?:ש\"ח|שקל|שקלים|₪)?[,.]?\\s*){3,}$");
    }

    // ---------- רשימה של שמות וסכומים, כמו שמדביקים מפתק (31.12.2026) ----------

    /** מה נספר, ליד מה כתוב סימן שאלה, ולמי אין סכום. */
    static final class Sum {
        final List<Item> items = new ArrayList<>();
        final List<String> unsure = new ArrayList<>(), none = new ArrayList<>();
    }

    private static final java.util.regex.Pattern AMOUNT = java.util.regex.Pattern.compile("\\d{1,3}(?:,\\d{3})+(?![\\d])(?:\\.\\d+)?|\\d+(?:\\.\\d+)?");
    private static final String MONEY = "(?:ש\"ח|ש''ח|שקלים|שקל|שח|₪|דולרים|דולר|אירו)";
    /** מילים של בקשה לסכום לפני הרשימה: "כמה זה סך הכל", "חשב את זה", "כמה זה חובות". */
    private static final java.util.regex.Pattern ASK_WORD = java.util.regex.Pattern.compile("(?:ת?חשבי?|ת?סכ(?:ם|מי)|ת?חברי?|תגידי?|אמור|לי|את|זה|זו|זאת|ה?הזו|ה?הזה|מה|כמה|ה?סך|ה?כו?ל|סה\"כ|בסה\"כ|ביחד|יחד|יוצאי?ם?"
            + "|ה?סכום|ה?סכומים|ה?סיכום|ה?כולל|של|ה?חובות|ה?הוצאות|ה?רשימה|רשימת|ת?עשה|ה?באה?|ה?באים|בסך|כולם|יש|פה|כאן|בבקשה|עכשיו)[:,?]*");
    private static final java.util.regex.Pattern ASKS = java.util.regex.Pattern.compile("(?:^| )(?:ת?חשבי?|ת?סכ(?:ם|מי)|ת?חברי?|כמה|ה?סך|סה\"כ|ה?סכום|ה?סיכום)(?: |$)");
    /** שורה שמתחילה כך היא בקשה, לא שם ברשימה. */
    private static final java.util.regex.Pattern REQUEST = java.util.regex.Pattern.compile("^(?:ת?שלחי?|ת?כתובי?|ת?רשו?מי?|ת?רשום|תוסיפי?|הוסף|תזכירי?|הזכר|תזכורת|פתק|תתקשר|התקשר|ת?חייג|ת?מחקי?|תפתח|פתח|נווט|תנווט|קו|תעיר|טיימר|תפעיל|הפעל|תעביר|העבר|ת?קרא|ת?חפש|ת?מצא|מתי|איפה|איך|מי|למה)(?: .*|$)");

    /**
     * רשימה של "שם - סכום": בשורות, או כמה זוגות בשורה אחת. גם "שם סכום", 1,200, 99.5, "224 - ?". אפשר עם בקשה לפניה.
     * null = לא רשימה כזו. בלי בקשה צריך שהמבנה יהיה ברור: כדי שהודעה או כתובת עם מספרים לא תסוכם.
     */
    static Sum list(String raw) {
        String s = raw.trim().replace('\u2013', '-').replace('\u2014', '-').replace('\u05BE', '-').replaceAll("[\u200e\u200f]", "");
        String first = s.replaceAll("(?s)\\n.*", "").replaceAll("[ \\t]+", " ");
        if (REQUEST.matcher(first).matches() && !first.matches("^[^\\d\\s]+(?: [^\\d\\s]+)? - ?\\d.*")) return null;
        int at = 0;
        java.util.regex.Matcher w = java.util.regex.Pattern.compile("\\S+").matcher(s);
        while (w.find() && ASK_WORD.matcher(w.group()).matches()) {
            String next = s.substring(w.end()).trim();
            if (next.matches("(?s)^(?:- ?)?\\d.*") && at > 0) break; // "כמה זה חובות 300": המילה האחרונה היא התווית
            at = w.end();
        }
        if (s.indexOf('\n') < 0 && s.matches(".*(?:^| )(?:לחלק|חלקי|כפול|אחוז|אחוזים)(?: .*|$)|.*\\d ?[*×/÷%+] ?.*")) return null; // תרגיל
        boolean asked = ASKS.matcher(s.substring(0, at).replaceAll("[:,?\\s]+", " ")).find();
        if (!asked) at = 0;
        String[] lines = s.substring(at).split("\\r?\\n");
        Sum out = new Sum();
        int marks = 0, amounts = 0, plain = 0, named = 0;
        for (String line : lines) {
            String x = line.replaceAll("^\\s*[•*·]\\s*|^\\s*-\\s+", "").replaceAll("^\\s*\\d{1,2}[.)]\\s+(?=[^\\d\\s])", "").trim();
            if (x.isEmpty()) continue;
            if (!x.matches(".*\\d.*")) {
                String l = label(x);
                if (x.matches(".*(?:\\?|-)\\s*$") && l.length() > 0) out.none.add(l);
                else if (amounts > 0) {
                    if (l.split(" ").length > 4) return null;
                    out.none.add(l);
                } else if (x.split("\\s+").length > 5) return null; // כותרת קצרה - לא נספרת ולא מוזכרת
                continue;
            }
            // תאריך, שעה, טלפון או קישור: לא סכום
            if (x.matches(".*(?:\\d[/:]\\d|\\d\\.\\d+\\.\\d|\\d{7,}|0\\d{1,2}-\\d|://).*")) {
                if (!asked) return null;
                out.none.add(x);
                continue;
            }
            java.util.regex.Matcher m = AMOUNT.matcher(x);
            int last = 0;
            String carry = "";
            while (m.find()) {
                String before = carry + x.substring(last, m.start()), l = label(before), rest = x.substring(m.end());
                // "3 ילדים - 200": המספר הראשון שייך לשם
                if (l.isEmpty() && last == 0 && rest.matches("^ [א-תa-zA-Z].*\\d.*") && !rest.matches("^ ?" + MONEY + "(?![א-ת]).*") && carry.isEmpty()) {
                    carry = x.substring(0, m.end());
                    last = m.end();
                    continue;
                }
                // "משה 3 ילדים - 350": מספר קטן באמצע השם
                if (!l.isEmpty() && !before.matches(".*[-:=]\\s*$") && m.group().matches("\\d|1[0-2]") && rest.matches("^ [א-ת][^\\d]*[-:=]\\s*\\d.*") && !rest.matches("^ ?" + MONEY + "(?![א-ת]).*")) {
                    carry = before + m.group();
                    last = m.end();
                    continue;
                }
                carry = "";
                last = m.end();
                java.util.regex.Matcher cur = java.util.regex.Pattern.compile("^\\s*" + MONEY + "(?![א-ת])").matcher(rest);
                if (cur.find()) {
                    last += cur.end();
                    plain++;
                }
                boolean minus = l.matches("^(?:פחות|מינוס)(?: .*|$)");
                l = l.replaceFirst("^(?:פחות|מינוס|ועוד|פלוס)(?: |$)", "").trim();
                if (l.split(" ").length > 6) return null;
                double v = Double.parseDouble(m.group().replace(",", ""));
                out.items.add(new Item(l, minus ? -v : v));
                amounts++;
                if (l.matches(".*[א-תa-zA-Z].*")) named++;
                if (before.matches(".*[-:=]\\s*$")) marks++;
                String after = x.substring(last);
                java.util.regex.Matcher q = java.util.regex.Pattern.compile("^\\s*-?\\s*\\?+").matcher(after);
                if (q.find()) {
                    out.unsure.add(l.isEmpty() ? grouped(v) : l);
                    last += q.end();
                }
            }
            String tail = x.substring(last).replaceAll("[\\s,.;()\\-]+", " ").trim();
            if (tail.length() > 0) {
                Item e = out.items.isEmpty() ? null : out.items.get(out.items.size() - 1);
                if (e == null || !asked || tail.split(" ").length > 6) return null;
                if (e.label.isEmpty()) {
                    out.items.set(out.items.size() - 1, new Item(tail, e.value)); // "350 משה"
                    named++;
                }
            }
        }
        if (amounts < 2 || named < 2 || named * 2 < amounts) return null;
        if (asked) return out;
        // בלי בקשה: רוב הזוגות עם מקף, נקודתיים או מטבע; בלעדיהם צריך שלוש שורות, כמו קודם
        int clear = Math.max(marks, plain);
        if (lines.length > 1) return clear * 2 >= amounts || amounts >= 3 ? out : null;
        return amounts >= 3 && marks * 3 >= amounts * 2 ? out : null;
    }

    private static String label(String s) {
        return s.replaceAll("[+=:;,?\\t]", " ").replaceAll("(?:^|\\s)[-.]+(?=\\s|$)|[-.]+$|^[-.]+", " ").replaceAll("\\s+", " ").trim();
    }

    /** 1234.5 -> "1,234.5" */
    static String grouped(double v) {
        String f = format(Math.abs(v));
        int dot = f.indexOf('.');
        String whole = dot < 0 ? f : f.substring(0, dot), frac = dot < 0 ? "" : f.substring(dot);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < whole.length(); i++) {
            if (i > 0 && (whole.length() - i) % 3 == 0) b.append(',');
            b.append(whole.charAt(i));
        }
        return (v < 0 ? "-" : "") + b + frac;
    }

    /** 56 / 2.5 / 33.3333 */
    static String format(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 1e15) return String.valueOf((long) Math.rint(v));
        String s = String.format(Locale.ROOT, "%.4f", v);
        s = s.replaceAll("0+$", "");
        return s.endsWith(".") ? s.substring(0, s.length() - 1) : s;
    }
}
