package il.ozerishi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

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

    private static final Set<String> INLINE_TAGS = new HashSet<>(Arrays.asList("b", "i", "u", "big", "small", "span", "font", "em", "strong"));

    /** שם של תגית מ-INLINE, באותיות קטנות. */
    static boolean inlineTag(String name) {
        return INLINE_TAGS.contains(name);
    }

    private static final Pattern VERSE = Pattern.compile("^\\s*(?:<[^>]*>\\s*)*[({\\[]([א-ת\"״']{1,5})[)}\\]]");

    /** מספר הפסוק (או ההלכה) שבתחילת השורה, "(ד) ויאמר"; -1 = אין. */
    static int verse(String line) {
        java.util.regex.Matcher m = VERSE.matcher(line);
        return m.find() ? num(norm(m.group(1))) : -1;
    }

    /** HTML -> טקסט רגיל: בלי תגיות וישויות, רווחים מכווצים. */
    static String clean(String html) {
        if (html == null) return "";
        String s = html;
        // תגיות עיצוב בתוך מילה (<big>בְּ</big>רֵאשִׁית) נמחקות בלי רווח; כל השאר הופכות לרווח
        if (s.indexOf('<') >= 0) {
            s = TAG_BR.matcher(s).replaceAll(" ");
            s = TAG_INLINE.matcher(s).replaceAll("");
            s = TAG_ANY.matcher(s).replaceAll(" ");
        }
        if (s.indexOf('&') >= 0) {
            s = ENT_SPACE.matcher(s).replaceAll(" ");
            s = ENT_NONE.matcher(s).replaceAll("");
            s = s.replace("&nbsp;", " ").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
                    .replace("&#39;", "'").replace("&amp;", "&");
        }
        return squeeze(s);
    }

    // הביטויים מוכנים מראש, והטקסט הרגיל (בלי תגיות) לא עובר בהם: לספר יש אלפי כותרות, ובטלפון
    // "רש"י על בראשית פרק יד" לקח בגלל זה 5 שניות (יומן 22.12.2026)
    private static final Pattern TAG_BR = Pattern.compile("(?i)<br\\s*/?>"), TAG_INLINE = Pattern.compile(INLINE),
            TAG_ANY = Pattern.compile("<[^>]*>"),
            ENT_SPACE = Pattern.compile("&(?:thinsp|ensp|emsp|#8201|#8194|#8195);"),
            ENT_NONE = Pattern.compile("&(?:zwnj|zwj|lrm|rlm|shy);"),
            AMUD_A = Pattern.compile("ע[\"״']?א(?![א-ת])"), AMUD_B = Pattern.compile("ע[\"״']?ב(?![א-ת])"),
            LINE_REF = Pattern.compile("(?:^|\\s)שורה\\s+(\\d{1,7})\\s*$");

    /** רצף רווחים (מכל סוג) -> רווח אחד, ובלי רווחים בקצוות. */
    static String squeeze(String s) {
        int n = s.length();
        StringBuilder b = new StringBuilder(n);
        boolean gap = false;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c <= ' ' || c >= '\u0085' && (Character.isSpaceChar(c) || Character.isWhitespace(c))) {
                gap = b.length() > 0;
                continue;
            }
            if (gap) b.append(' ');
            gap = false;
            b.append(c);
        }
        return b.toString();
    }

    /**
     * לחיפוש: בלי ניקוד וטעמים, בלי גרש/גרשיים/מרכאות (ע"א -> עא), מקף ופיסוק -> רווח.
     * (אותו כלל בדיוק ב-build_index.py)
     */
    static String norm(String s) {
        if (s == null) return "";
        // מעבר אחד: נקרא לכל מילה בכל תוצאה של חיפוש
        if (s.indexOf('<') >= 0 || s.indexOf('&') >= 0) s = clean(s);
        int n = s.length();
        StringBuilder b = new StringBuilder(n);
        boolean gap = false;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c >= '\u0591' && c <= '\u05C7' && c != '\u05BE') continue; // ניקוד וטעמים (בלי מקף)
            if (c == '"' || c == '\'' || c == '\u05F3' || c == '\u05F4' || c == '\u2019' || c == '\u201D' || c == '\u201C') continue;
            if (c >= 'A' && c <= 'Z') c += 32;
            else if (!((c >= '\u05D0' && c <= '\u05EA') || (c >= '0' && c <= '9') || (c >= 'a' && c <= 'z'))) {
                gap = b.length() > 0;
                continue;
            }
            if (gap) b.append(' ');
            gap = false;
            b.append(c);
        }
        return b.toString();
    }

    // ---------- מספרים ----------

    private static final Map<Character, Integer> LETTER = new HashMap<>();
    static {
        String l = "אבגדהוזחטיכלמנסעפצקרשת";
        int[] v = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 200, 300, 400};
        // בלי אותיות סופיות: "עם", "בן" הן מילים, לא מספרים
        for (int i = 0; i < l.length(); i++) LETTER.put(l.charAt(i), v[i]);
    }

    /** 15 -> "טו", 123 -> "קכג" (עד 499). */
    static String letters(int n) {
        String l = "אבגדהוזחטיכלמנסעפצקרשת";
        StringBuilder b = new StringBuilder();
        for (int i = l.length() - 1; i >= 0; i--) {
            int v = LETTER.get(l.charAt(i));
            if (n == 15 || n == 16) return b.append(n == 15 ? "טו" : "טז").toString();
            if (n >= v) {
                b.append(l.charAt(i));
                n -= v;
            }
        }
        return b.toString();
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
        if (s.indexOf('ע') >= 0) s = AMUD_B.matcher(AMUD_A.matcher(s).replaceAll(" א ")).replaceAll(" ב ");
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
            // "רש"י על שמות יג": פרק יג, ולא פסוק יג של פרק א (22.12.2026)
            score -= e.level * 10L;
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
        java.util.regex.Matcher m = LINE_REF.matcher(ref == null ? "" : ref.trim());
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
        /** הנושא: קטגוריות מהכללית לפרטית (המאגר המלא), או חלקי השם של החבילה ("תנ״ך", "ספרי יסוד"). */
        final String[] path;

        Book(long id, String title, String norm) {
            this(id, title, norm, new String[0]);
        }

        Book(long id, String title, String norm, String[] path) {
            this.id = id;
            this.title = title;
            this.norm = norm;
            this.path = path;
        }
    }

    /** שמות ספרים בהגייה אשכנזית, כמו שההכתבה כותבת אותם ("בריישיס" - יומן 22.12.2026). n - אחרי norm. */
    static String spoken(String n) {
        String s = " " + n + " ";
        s = s.replaceAll(" (?:בריישיס|בראשיס|ברישיס|בריישית|ברישית) ", " בראשית ").replaceAll(" (?:שמויס|שמוס) ", " שמות ")
                .replaceAll(" דוורים ", " דברים ").replaceAll(" (?:ברוכוס|ברוכויס|בראכוס) ", " ברכות ");
        // "רש"י על חומש בראשית", "חומש שמות יג", "רש"י על ספר שמות" (25.12.2026: נפתח רש"י על נחמיה)
        return s.replaceAll(" (?:ספר )?ה?חומש (?:ספר )?(?=(?:בראשית|שמות|ויקרא|במדבר|דברים) )", " ").replaceAll(" על (?:ספר|מסכת) ", " על ").trim();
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
        String[] w = spoken(norm(text)).split(" ");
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
            // "רש"י על" ואחריו שם של ספר אחר: לא פותחים את רש"י על נחמיה כשביקשו בראשית
            String on = best == null ? null : SeforimCat.target(best.title);
            if (on != null && !SeforimCat.isBase(cand)) for (int i = start + k; i < w.length; i++) for (int n = 1; n <= 2 && i + n <= w.length; n++) {
                String said = join(w, i, i + n);
                if (SeforimCat.isBase(said) && !(" " + norm(on) + " ").contains(" " + said + " ")) return null;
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

    private static final String[] PREFIX = {"ו", "ה", "ב", "ל", "מ", "ש", "כ", "וה", "שה", "כש"};

    /** צורות של מילה לחיפוש גמיש: "אחרונים" גם "האחרונים", "ואחרונים"; "בתפילה" גם "תפילה". הראשונה - המילה עצמה. */
    static List<String> forms(String w) {
        java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
        out.add(w);
        if (w.length() >= 3) for (String p : PREFIX) out.add(p + w);
        if (w.length() >= 4 && "והבלמשכ".indexOf(w.charAt(0)) >= 0) {
            String bare = w.substring(1);
            out.add(bare);
            for (String p : PREFIX) out.add(p + bare);
        }
        return new ArrayList<>(out);
    }

    /** כמו ftsQuery, עם הצורות של כל מילה. ב-FTS4 "OR" קודם ל"וגם": a OR b c OR d = (a או b) וגם (c או d). */
    static String ftsForms(String q) {
        String n = norm(q);
        if (n.length() == 0) return null;
        StringBuilder b = new StringBuilder();
        for (String w : n.split(" ")) {
            boolean first = true;
            for (String f : forms(w)) {
                b.append(first ? (b.length() > 0 ? " " : "") : " OR ").append(f);
                first = false;
            }
        }
        return b.toString();
    }

    /** קטע קצר מזה (פסוק בפירוש) נקרא עם ההמשך, עד סוף הפרק. */
    private static final int SHORT = 15;

    /** עד איפה לקרוא מהשורה: סוף הסעיף שבו היא, ובסעיף קצר - סוף הפרק שמעליו. -1 = סוף הספר. */
    static int readEnd(List<Entry> toc, int line) {
        int at = -1;
        for (int i = 0; i < toc.size(); i++) {
            if (toc.get(i).line > line) break;
            at = i;
        }
        int guard = 0;
        while (at >= 0 && guard++ < 20) {
            int end = sectionEnd(toc, at);
            if (end < 0 || end - toc.get(at).line >= SHORT || toc.get(at).parent < 0 || toc.get(at).level <= 1) return end;
            at = toc.get(at).parent;
        }
        return -1;
    }

    /** הנתיב לכותרת שבה נמצאת השורה: "פרק יג · פסוק ב" (בלי שם הספר). "" = לפני הכותרת הראשונה. */
    static String whereAt(List<Entry> toc, int line) {
        int at = -1;
        for (int i = 0; i < toc.size(); i++) {
            if (toc.get(i).line > line) break;
            at = i;
        }
        return pathOf(toc, at);
    }

    /** הנתיב של כותרת, בלי השורש (שם הספר). */
    static String pathOf(List<Entry> toc, int i) {
        StringBuilder b = new StringBuilder();
        int guard = 0;
        while (i >= 0 && i < toc.size() && guard++ < 20) {
            Entry e = toc.get(i);
            if (e.parent < 0 && e.level == 0) break;
            String t = clean(e.text);
            b.insert(0, b.length() > 0 ? t + " · " : t);
            i = e.parent;
        }
        return b.toString();
    }

    /** הילדים הישירים של כותרת (-1 = הרמה העליונה; שורש יחיד עם שם הספר - הילדים שלו). */
    static List<Integer> children(List<Entry> toc, int parent) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < toc.size(); i++) if (toc.get(i).parent == parent) out.add(i);
        if (parent < 0 && out.size() == 1) {
            List<Integer> in = children(toc, out.get(0));
            if (!in.isEmpty()) return in;
        }
        return out;
    }

    /**
     * המקום בטקסט שמתחיל ממנו מה שחיפשו: הרצף הארוך ביותר של מילות החיפוש (22.12.2026: "מים אחרונים" הראה
     * את הקטע סביב "השמים"), ובלעדיו מילה שמכילה את הראשונה. -1 = אין.
     */
    private static int spot(String t, String[] q) {
        if (q.length == 0 || q[0].length() == 0) return -1;
        String[] words = t.split(" ");
        String[] nw = new String[words.length];
        int[] start = new int[words.length];
        int pos = 0;
        for (int i = 0; i < words.length; i++) {
            nw[i] = norm(words[i]);
            start[i] = pos;
            pos += words[i].length() + 1;
        }
        int best = 0, at = -1;
        for (int i = 0; i < nw.length; i++) {
            for (int j = 0; j < q.length; j++) {
                int k = 0;
                while (i + k < nw.length && j + k < q.length && same(nw[i + k], q[j + k])) k++;
                if (k > best) {
                    best = k;
                    at = start[i];
                }
            }
        }
        if (at < 0) for (int i = 0; i < nw.length && at < 0; i++) if (nw[i].contains(q[0])) at = start[i];
        return at;
    }

    /** אותה מילה, גם עם אות שימוש לפניה. */
    private static boolean same(String word, String q) {
        return word.equals(q) || word.length() == q.length() + 1 && word.endsWith(q) && "והבלמשכ".indexOf(word.charAt(0)) >= 0;
    }

    /** קטע קצר סביב המילה הראשונה של החיפוש (לרשימת התוצאות). */
    static String snippet(String text, String q, int max) {
        String t = clean(text);
        if (t.length() <= max) return t;
        int at = spot(t, norm(q).split(" "));
        int from = at < 0 ? 0 : Math.max(0, at - max / 3);
        int to = Math.min(t.length(), from + max);
        return (from > 0 ? "…" : "") + t.substring(from, to).trim() + (to < t.length() ? "…" : "");
    }

    /** קטעים בתנ"ך שמבקשים בשמם. שם אחר לאותו קטע - אחרי |. */
    private static final String[][] NAMED = {
            {"פרשת המן|פרשת המן שלמה", "שמות טז ד"}, {"עשרת הדיברות|עשרת הדברות|עשרת הדיברות בפרשת יתרו", "שמות כ ב"}, {"עשרת הדיברות בפרשת ואתחנן|עשרת הדברות בפרשת ואתחנן", "דברים ה ו"},
            {"שירת הים|אז ישיר", "שמות טו א"}, {"שירת האזינו", "דברים לב א"}, {"שירת דבורה", "שופטים ה א"}, {"שירת דוד", "שמואל ב כב א"}, {"תפילת חנה|שירת חנה", "שמואל א ב א"},
            {"עקידת יצחק|עקדת יצחק|פרשת העקידה|פרשת העקדה", "בראשית כב א"}, {"ברית בין הבתרים", "בראשית טו א"}, {"חלום יעקב|סולם יעקב", "בראשית כח י"}, {"ברכת יעקב|ברכות יעקב", "בראשית מט א"},
            {"קריעת ים סוף", "שמות יד א"}, {"מעמד הר סיני", "שמות יט א"}, {"חטא העגל", "שמות לב א"}, {"פרשת שקלים", "שמות ל יא"}, {"פרשת זכור", "דברים כה יז"}, {"פרשת פרה", "במדבר יט א"},
            {"פרשת החודש", "שמות יב א"}, {"אשת חיל", "משלי לא י"}, {"תפילת יונה", "יונה ב א"}, {"חזון העצמות היבשות", "יחזקאל לז א"}, {"מעשה המרכבה|מעשה מרכבה", "יחזקאל א א"},
            {"דור המבול", "בראשית ו ט"}, {"מגדל בבל|דור הפלגה", "בראשית יא א"},
    };
    private static final Map<String, String> NAMED_AT = new HashMap<>();
    static {
        for (String[] x : NAMED) for (String n : x[0].split("\\|")) NAMED_AT.put(norm(n), x[1]);
    }

    /** "תפתח לי את פרשת המן" -> "שמות טז ד"; null = לא קטע מוכר, או שנאמר עוד משהו. */
    static String named(String t) {
        String s = norm(t).replaceFirst("^(?:(?:תפתח|פתח|תפתחי|פתחי|תראה|תראי|הראה|תציג|הצג|תביא|תביאי|תן|תני|תקרא|קרא|תקריא|הקרא|תקראי|אני רוצה|לקרוא|לומר|להגיד|לראות|איפה|היכן|לי|את|כתובה|כתוב|מופיעה|מופיע|אמירת|קריאת|נוסח|הנוסח של) )+", "")
                .replaceFirst(" (?:בתורה|בתנך|בספרים|בחומש|בבקשה|מהתורה|עכשיו)$", "");
        return NAMED_AT.get(s);
    }
}
