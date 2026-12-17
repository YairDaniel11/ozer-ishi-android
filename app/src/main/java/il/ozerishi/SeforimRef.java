package il.ozerishi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * החלק בלי Android של מאגר הספרים (Seforim): ניקוי טקסט, נרמול לחיפוש, והתאמה של הפניה ("ברכות ב א",
 * "פרק א הלכה ב", "סימן ג") לכותרות של הספר. נבדק ב-SeforimRefTest.
 * הנרמול (norm) חייב להיות זהה לזה של בונה האינדקס (tools/seforim-index/build_index.py).
 */
final class SeforimRef {
    private SeforimRef() {}

    // ---------- טקסט ----------

    /** תגיות עיצוב שלא מפרידות בין מילים. (אותו ביטוי ב-build_index.py) */
    static final String INLINE = "(?i)</?(?:b|i|u|big|small|span|font|em|strong)(?:\\s[^>]*)?>";

    /** HTML -> טקסט רגיל: בלי תגיות וישויות, רווחים מכווצים. */
    static String clean(String html) {
        if (html == null) return "";
        // תגיות עיצוב בתוך מילה (<big>בְּ</big>רֵאשִׁית) נמחקות בלי רווח; כל השאר הופכות לרווח
        String s = html.replaceAll("(?i)<br\\s*/?>", " ").replaceAll(INLINE, "").replaceAll("<[^>]*>", " ");
        s = s.replaceAll("&(?:thinsp|ensp|emsp|#8201|#8194|#8195);", " ").replaceAll("&(?:zwnj|zwj|lrm|rlm|shy);", "");
        s = s.replace("&nbsp;", " ").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&#39;", "'").replace("&amp;", "&");
        return s.replaceAll("\\s+", " ").trim();
    }

    /**
     * לחיפוש: בלי ניקוד וטעמים, בלי גרש/גרשיים/מרכאות (ע"א -> עא), מקף ופיסוק -> רווח.
     * (אותו כלל בדיוק ב-build_index.py)
     */
    static String norm(String s) {
        if (s == null) return "";
        s = clean(s);
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= '\u0591' && c <= '\u05C7' && c != '\u05BE') continue; // ניקוד וטעמים (בלי מקף)
            if (c == '"' || c == '\'' || c == '\u05F3' || c == '\u05F4' || c == '\u2019' || c == '\u201D' || c == '\u201C') continue;
            if ((c >= '\u05D0' && c <= '\u05EA') || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z')) b.append(c);
            else if (c >= 'A' && c <= 'Z') b.append((char) (c + 32));
            else b.append(' ');
        }
        return b.toString().replaceAll("\\s+", " ").trim();
    }

    // ---------- מספרים ----------

    private static final Map<Character, Integer> LETTER = new HashMap<>();
    static {
        String l = "אבגדהוזחטיכלמנסעפצקרשת";
        int[] v = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 200, 300, 400};
        // בלי אותיות סופיות: "עם", "בן" הן מילים, לא מספרים
        for (int i = 0; i < l.length(); i++) LETTER.put(l.charAt(i), v[i]);
    }

    private static final String[] ORDINAL = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שביעי", "שמיני", "תשיעי", "עשירי"};
    private static final String[] SPOKEN = {"אחת", "שתיים", "שלוש", "ארבע", "חמש", "שש", "שבע", "שמונה", "תשע", "עשר"};
    private static final String[] SPOKEN_M = {"אחד", "שניים", "שלושה", "ארבעה", "חמישה", "שישה", "שבעה", "שמונה", "תשעה", "עשרה"};

    /** מספר מאותיות ("קכג", "טו"), ספרות, או מילה ("ראשון", "שתיים"); -1 = לא מספר. */
    static int num(String tok) {
        if (tok == null || tok.length() == 0) return -1;
        if (tok.matches("\\d{1,4}")) return Integer.parseInt(tok);
        for (int i = 0; i < ORDINAL.length; i++) {
            if (tok.equals(ORDINAL[i]) || tok.equals("ה" + ORDINAL[i])) return i + 1;
            if (tok.equals(SPOKEN[i]) || tok.equals(SPOKEN_M[i])) return i + 1;
        }
        if (tok.length() > 4) return -1;
        int sum = 0, prev = Integer.MAX_VALUE;
        for (int i = 0; i < tok.length(); i++) {
            Integer v = LETTER.get(tok.charAt(i));
            if (v == null) return -1;
            // מספר עברי: מהגדול לקטן (טו/טז הם יוצאי הדופן היחידים - 9 לפני 6/7)
            if (v > prev && !(prev == 9 && (v == 6 || v == 7))) return -1;
            prev = v;
            sum += v;
        }
        return sum;
    }

    // ---------- הפניות וכותרות ----------

    /** מילים שאומרות איזה סוג חלוקה זו, ולא חלק מהמספר. */
    static final Set<String> LABELS = new HashSet<>(Arrays.asList(
            "דף", "דפים", "עמוד", "עמ", "פרק", "פרקים", "הלכה", "סימן", "סימנים", "סעיף", "סעיפים", "פסוק", "פסוקים",
            "משנה", "מזמור", "אות", "שער", "מאמר", "פרשה", "פרשת", "חלק", "עמודים", "סי", "סק"));

    /** עמוד א/ב בכותרת: "דף ב." "דף ב ע"א" "דף ב:" -> "דף ב א" / "דף ב ב". */
    static String amud(String heading) {
        String s = clean(heading).trim();
        s = s.replaceAll("ע[\"״']?א(?![א-ת])", " א ").replaceAll("ע[\"״']?ב(?![א-ת])", " ב ");
        if (s.endsWith(".")) s = s.substring(0, s.length() - 1) + " א";
        else if (s.endsWith(":")) s = s.substring(0, s.length() - 1) + " ב";
        return s;
    }

    /** תו של הפניה: מספר (#n) או מילה. */
    static final class Tok {
        final int n;      // -1 = מילה
        final String w;

        Tok(int n, String w) {
            this.n = n;
            this.w = w;
        }

        boolean same(Tok o) {
            return n >= 0 ? n == o.n : o.n < 0 && w.equals(o.w);
        }

        @Override public String toString() {
            return n >= 0 ? "#" + n : w;
        }
    }

    /** מילים של כותרת או של הפניה, בלי מילות הסוג (labels נאספות ל-labelsOut אם לא null). */
    static List<Tok> toks(String text, Set<String> labelsOut) {
        List<Tok> out = new ArrayList<>();
        String n = norm(amud(text));
        if (n.length() == 0) return out;
        for (String w : n.split(" ")) {
            if (LABELS.contains(w)) {
                if (labelsOut != null) labelsOut.add(w.startsWith("דף") || w.startsWith("עמ") ? "דף" : w);
                continue;
            }
            int v = num(w);
            out.add(new Tok(v, w));
        }
        return out;
    }

    /** כותרת בספר (מ-tocEntry), עם הנתיב אליה. */
    static final class Entry {
        final int index;     // סדר בספר
        final int parent;    // אינדקס ההורה ברשימה, -1 = שורש
        final int level;
        final String text;
        final int line;      // lineIndex של הכותרת
        List<Tok> self;
        Set<String> labels;

        Entry(int index, int parent, int level, String text, int line) {
            this.index = index;
            this.parent = parent;
            this.level = level;
            this.text = text;
            this.line = line;
        }
    }

    /**
     * הכותרת שמתאימה להפניה: כל מילות ההפניה מופיעות לפי הסדר בנתיב (מהשורש עד הכותרת),
     * כמה שיותר מהן בכותרת עצמה (ולא בהורים), עדיפות לסוג שנאמר ("דף", "פרק"), ובתיקו - הראשונה בספר.
     * -1 = אין התאמה.
     */
    static int match(List<Entry> entries, String ref) {
        Set<String> want = new HashSet<>();
        List<Tok> req = toks(ref, want);
        if (req.isEmpty()) return -1;
        for (Entry e : entries) {
            if (e.self == null) {
                e.labels = new HashSet<>();
                e.self = toks(e.text, e.labels);
                if (!amud(e.text).equals(clean(e.text).trim())) e.labels.add("דף");
            }
        }
        int best = -1;
        long bestScore = Long.MIN_VALUE;
        for (int i = 0; i < entries.size(); i++) {
            Entry e = entries.get(i);
            // נתיב: הורים ואז הכותרת עצמה
            List<List<Tok>> path = new ArrayList<>();
            int p = i, guard = 0;
            while (p >= 0 && guard++ < 50) {
                path.add(0, entries.get(p).self);
                p = entries.get(p).parent;
            }
            List<Tok> all = new ArrayList<>();
            for (List<Tok> part : path) all.addAll(part);
            int selfStart = all.size() - e.self.size();
            // התאמה מהסוף: המילה האחרונה בהפניה למילה הכי עמוקה שמתאימה
            int r = req.size() - 1, selfMatched = 0;
            for (int k = all.size() - 1; k >= 0 && r >= 0; k--) {
                if (req.get(r).same(all.get(k))) {
                    if (k >= selfStart) selfMatched++;
                    r--;
                }
            }
            if (r >= 0 || selfMatched == 0) continue;
            // הכותרת עצמה צריכה להתחיל באחת המילים שהותאמו (לא "ב" שבסוף "פרק שני דף יא ב")
            int selfNums = 0;
            for (Tok t : e.self) if (t.n >= 0) selfNums++;
            long score = selfMatched * 1000L - (selfNums - Math.min(selfNums, selfMatched)) * 100L;
            if (!want.isEmpty()) {
                boolean kind = false;
                for (String w : want) if (e.labels.contains(w)) kind = true;
                if (kind) score += 500;
            }
            score -= i / 100000; // תיקו: הראשונה בספר
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    /** "שורה 120" בהפניה -> 119 (אינדקס), אחרת -1. */
    static int lineRef(String ref) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(?:^|\\s)שורה\\s+(\\d{1,7})\\s*$").matcher(ref == null ? "" : ref.trim());
        return m.find() ? Math.max(0, Integer.parseInt(m.group(1)) - 1) : -1;
    }

    /** איפה נגמר הקטע של כותרת i: השורה של הכותרת הבאה באותה רמה או גבוהה ממנה (בלעדי), או -1 = סוף הספר. */
    static int sectionEnd(List<Entry> entries, int i) {
        Entry e = entries.get(i);
        for (int k = i + 1; k < entries.size(); k++) {
            Entry o = entries.get(k);
            if (o.level <= e.level && o.line > e.line) return o.line;
        }
        return -1;
    }

    // ---------- שם הספר ----------

    /** מילים בתחילת הבקשה שאינן חלק משם הספר. */
    static final Set<String> LEAD = new HashSet<>(Arrays.asList("ספר", "מסכת", "גמרא", "את", "בספר", "במסכת", "בגמרא"));

    /** ספר במאגר: מזהה ושם מנורמל. */
    static final class Book {
        final long id;
        final String title;
        final String norm;

        Book(long id, String title, String norm) {
            this.id = id;
            this.title = title;
            this.norm = norm;
        }
    }

    /** תוצאה: הספר ומה שנשאר מהבקשה (ההפניה). */
    static final class Found {
        final Book book;
        final String rest;

        Found(Book b, String rest) {
            book = b;
            this.rest = rest;
        }
    }

    /**
     * הספר שהבקשה מתחילה בו: השם הארוך ביותר (במילים) שמתאים בדיוק לשם ספר או לראשי תיבות;
     * אחרת שם ספר שמכיל את המילים ברצף (הקצר ביותר), רק משתי מילים או ממילה של 4 אותיות ומעלה.
     * byNorm: שם מנורמל -> ספרים; all: כל הספרים (לחיפוש "מכיל"). loose=false: רק שם מדויק
     * (כשלא נאמר "ספר"/"באוצריא" - כדי לא לתפוס בקשות אחרות כמו "קרא את הפתק").
     */
    static Found findBook(String text, Map<String, List<Book>> byNorm, List<Book> all, boolean loose) {
        String[] w = norm(text).split(" ");
        int start = 0;
        while (start < w.length - 1 && LEAD.contains(w[start])) start++;
        int max = Math.min(w.length - start, 10);
        for (int k = max; k >= 1; k--) {
            String cand = join(w, start, start + k);
            List<Book> b = byNorm.get(cand);
            if (b != null && !b.isEmpty()) return new Found(b.get(0), join(w, start + k, w.length));
        }
        if (!loose) return null;
        for (int k = max; k >= 1; k--) {
            String cand = join(w, start, start + k);
            if (k == 1 && cand.length() < 4) continue;
            Book best = null;
            String pad = " " + cand + " ";
            for (Book b : all) {
                if ((" " + b.norm + " ").contains(pad) && (best == null || b.norm.length() < best.norm.length())) best = b;
            }
            if (best != null) return new Found(best, join(w, start + k, w.length));
        }
        return null;
    }

    private static String join(String[] w, int from, int to) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to && i < w.length; i++) {
            if (w[i].length() == 0) continue;
            if (b.length() > 0) b.append(' ');
            b.append(w[i]);
        }
        return b.toString();
    }

    // ---------- חיפוש ----------

    /** שאילתת FTS4: ביטוי מדויק ("...") או כל המילים (AND). null = אין מילים. */
    static String ftsQuery(String q, boolean phrase) {
        String n = norm(q);
        if (n.length() == 0) return null;
        return phrase && n.indexOf(' ') > 0 ? "\"" + n + "\"" : n;
    }

    /** קטע קצר סביב המילה הראשונה של החיפוש (לרשימת התוצאות). */
    static String snippet(String text, String q, int max) {
        String t = clean(text);
        String first = norm(q).split(" ")[0];
        int at = -1;
        if (first.length() > 0) {
            // מחפשים במקביל בטקסט מנורמל של כל מילה
            String[] words = t.split(" ");
            int pos = 0;
            for (String w : words) {
                if (norm(w).contains(first)) {
                    at = pos;
                    break;
                }
                pos += w.length() + 1;
            }
        }
        if (t.length() <= max) return t;
        int from = at < 0 ? 0 : Math.max(0, at - max / 3);
        int to = Math.min(t.length(), from + max);
        return (from > 0 ? "…" : "") + t.substring(from, to).trim() + (to < t.length() ? "…" : "");
    }
}
