package il.ozerishi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * רשימת הספרים לפי נושא (22.12.2026: "איך אני יכול לדעת מה יש - תנ"ך, משנה, תלמוד בבלי"): עץ של נושאים וספרים.
 * במאגר המלא הנושאים הם הקטגוריות של אוצריא; בחבילה יש רק את שם החבילה ("תנ״ך - מפרשים ושאר הספרים"), ולכן
 * נושא גדול מחולק כאן לפי השמות: "רש"י על שמות" בקבוצה "רש"י" (לפי המפרש), או בקבוצה "שמות" (לפי הספר).
 * Java טהור - נבדק ב-SeforimCatTest.
 */
final class SeforimCat {
    private SeforimCat() {}

    /** מעל זה נושא מחולק לקבוצות. */
    static final int GROUP_FROM = 40;

    static final class Node {
        String title;
        final List<Node> kids = new ArrayList<>();
        final List<SeforimRef.Book> books = new ArrayList<>();

        Node(String title) {
            this.title = title;
        }

        /** כל הספרים שמתחת לנושא, לפי הסדר. */
        List<SeforimRef.Book> all() {
            List<SeforimRef.Book> out = new ArrayList<>();
            collect(out);
            return out;
        }

        private void collect(List<SeforimRef.Book> out) {
            for (Node k : kids) k.collect(out);
            out.addAll(books);
        }

        int count() {
            int n = books.size();
            for (Node k : kids) n += k.count();
            return n;
        }
    }

    /** העץ של כל הספרים, לפי Book.path. */
    static Node tree(List<SeforimRef.Book> books) {
        Node root = new Node("ספרים");
        Map<Node, Map<String, Node>> idx = new HashMap<>();
        for (SeforimRef.Book b : books) {
            Node n = root;
            for (String p : b.path) {
                String key = SeforimRef.norm(p);
                Map<String, Node> m = idx.get(n);
                if (m == null) idx.put(n, m = new HashMap<>());
                Node k = m.get(key);
                if (k == null) {
                    m.put(key, k = new Node(p));
                    n.kids.add(k);
                }
                n = k;
            }
            n.books.add(b);
        }
        for (Node k : root.kids) tidy(k);
        return root;
    }

    /** נושא שיש בו רק נושא אחד: "תנ״ך" > "מפרשים" -> "תנ״ך - מפרשים". נושא גדול: לפי המפרש. */
    private static void tidy(Node n) {
        while (n.kids.size() == 1 && n.books.isEmpty()) {
            Node k = n.kids.get(0);
            n.title = n.title + " - " + k.title;
            n.kids.clear();
            n.kids.addAll(k.kids);
            n.books.addAll(k.books);
        }
        for (Node k : n.kids) tidy(k);
        if (n.books.size() > GROUP_FROM) {
            Node g = byAuthor(n.books);
            n.books.clear();
            n.kids.addAll(g.kids);
            n.books.addAll(g.books);
        }
    }

    private static final String ON = " על ";

    /** "רש"י על שמות" -> "רש"י"; null = אין "על" בשם. */
    static String author(String title) {
        int i = title.indexOf(ON);
        return i > 0 ? title.substring(0, i).trim() : null;
    }

    /** "רמב"ם על משנה ברכות" -> "משנה ברכות"; null = אין "על" בשם. */
    static String target(String title) {
        int i = title.indexOf(ON);
        String t = i > 0 ? title.substring(i + ON.length()).trim() : "";
        return t.length() > 0 ? t : null;
    }

    /** כמה חיבורים: רש"י על כל ספרי התנ"ך הוא אחד, וגם "משנה תורה, הלכות שבת" ו"משנה תורה, הלכות עירובין". */
    static int works(List<SeforimRef.Book> books) {
        java.util.Set<String> out = new HashSet<>();
        for (SeforimRef.Book b : books) {
            int on = b.title.indexOf(ON), comma = b.title.indexOf(", ");
            int cut = on > 0 && comma > 0 ? Math.min(on, comma) : Math.max(on, comma);
            out.add(cut > 0 ? SeforimRef.norm(b.title.substring(0, cut)) : b.norm);
        }
        return out.size();
    }

    /**
     * "294 ספרים, ב-757 חלקים". 27.12.2026: "נראה לי מספר הספרים שהוא מציג - לא מדוייק" - כל פירוש על כל חומש נספר לבד.
     */
    static String amount(List<SeforimRef.Book> books) {
        int n = books.size(), w = works(books);
        return (w == 1 ? "ספר אחד" : w + " ספרים") + (n == w ? "" : ", ב-" + n + " חלקים");
    }

    /** קבוצות לפי המפרש (שניים ומעלה), או לפי המילה הראשונה (5 ומעלה: "יכין ברכות"); השאר - ספרים בודדים. */
    static Node byAuthor(List<SeforimRef.Book> books) {
        return group(books, true);
    }

    /** קבוצות לפי הספר שעליו הפירוש: "שמות" -> רש"י על שמות, רמב"ן על שמות... רק ספרים שיש בשמם "על". */
    static Node byTarget(List<SeforimRef.Book> books) {
        Node n = group(books, false);
        n.books.clear();
        Collections.sort(n.kids, new Comparator<Node>() {
            @Override public int compare(Node a, Node b) {
                int x = place(a.title), y = place(b.title);
                return x != y ? (x < y ? -1 : 1) : a.title.compareTo(b.title);
            }
        });
        return n;
    }

    private static Node group(List<SeforimRef.Book> books, boolean author) {
        Map<String, Integer> firstWord = new HashMap<>();
        if (author) {
            for (SeforimRef.Book b : books) {
                if (author(b.title) != null) continue;
                String w = b.norm.split(" ")[0];
                Integer c = firstWord.get(w);
                firstWord.put(w, c == null ? 1 : c + 1);
            }
        }
        Map<String, Node> by = new LinkedHashMap<>();
        Map<SeforimRef.Book, String> keyOf = new HashMap<>();
        for (SeforimRef.Book b : books) {
            String name = author ? author(b.title) : target(b.title);
            if (name == null && author) {
                String w = b.norm.split(" ")[0];
                Integer c = firstWord.get(w);
                if (c != null && c >= 5 && c < books.size() && b.norm.length() > w.length()) name = b.title.split(" ")[0];
            }
            if (name == null) continue;
            String key = SeforimRef.norm(name);
            Node g = by.get(key);
            if (g == null) by.put(key, g = new Node(name));
            g.books.add(b);
            keyOf.put(b, key);
        }
        Node out = new Node("");
        for (Node g : by.values()) if (g.books.size() >= 2) out.kids.add(g);
        // קודם המפרשים שיש מהם הרבה ספרים (רש"י, מלבי"ם)
        Collections.sort(out.kids, new Comparator<Node>() {
            @Override public int compare(Node a, Node b) {
                return b.books.size() - a.books.size();
            }
        });
        final Map<SeforimRef.Book, Integer> places = new HashMap<>();
        if (author) for (Node g : out.kids) for (SeforimRef.Book b : g.books) places.put(b, placeOfBook(b));
        Comparator<SeforimRef.Book> order = new Comparator<SeforimRef.Book>() {
            @Override public int compare(SeforimRef.Book a, SeforimRef.Book b) {
                int x = places.get(a), y = places.get(b);
                return x < y ? -1 : x > y ? 1 : 0;
            }
        };
        if (author) for (Node g : out.kids) Collections.sort(g.books, order);
        for (SeforimRef.Book b : books) {
            String k = keyOf.get(b);
            if (k == null || by.get(k).books.size() < 2) out.books.add(b);
        }
        return out;
    }

    private static int placeOfBook(SeforimRef.Book b) {
        String t = target(b.title);
        if (t == null) t = b.title.substring(b.title.indexOf(' ') + 1);
        return place(t);
    }

    // ---------- סדר התנ"ך והש"ס ----------

    private static final String[] TANACH = {
            "בראשית", "שמות", "ויקרא", "במדבר", "דברים", "יהושע", "שופטים", "שמואל א", "שמואל ב", "מלכים א", "מלכים ב",
            "ישעיהו", "ירמיהו", "יחזקאל", "הושע", "יואל", "עמוס", "עובדיה", "יונה", "מיכה", "נחום", "חבקוק", "צפניה", "חגי",
            "זכריה", "מלאכי", "תהילים", "משלי", "איוב", "שיר השירים", "רות", "איכה", "קהלת", "אסתר", "דניאל", "עזרא", "נחמיה",
            "דברי הימים א", "דברי הימים ב"};
    private static final String[] SHAS = {
            "ברכות", "פאה", "דמאי", "כלאים", "שביעית", "תרומות", "מעשרות", "מעשר שני", "חלה", "ערלה", "ביכורים",
            "שבת", "עירובין", "פסחים", "שקלים", "יומא", "סוכה", "ביצה", "ראש השנה", "תענית", "מגילה", "מועד קטן", "חגיגה",
            "יבמות", "כתובות", "נדרים", "נזיר", "סוטה", "גיטין", "קידושין",
            "בבא קמא", "בבא מציעא", "בבא בתרא", "סנהדרין", "מכות", "שבועות", "עדיות", "עבודה זרה", "אבות", "הוריות",
            "זבחים", "מנחות", "חולין", "בכורות", "ערכין", "תמורה", "כריתות", "מעילה", "תמיד", "מדות", "קינים",
            "כלים", "אהלות", "נגעים", "פרה", "טהרות", "מקואות", "נדה", "מכשירין", "זבים", "טבול יום", "ידים", "עוקצים"};
    private static final Map<String, Integer> PLACE = new HashMap<>();
    private static final Set<String> BASE = new HashSet<>();
    static {
        int i = 0;
        for (String s : TANACH) {
            PLACE.put(s, i++);
            BASE.add(s);
        }
        for (String s : SHAS) {
            PLACE.put(s, i++);
            BASE.add(s);
        }
        BASE.add("תהלים");
        PLACE.put("תהלים", PLACE.get("תהילים"));
    }

    /** המקום של ספר או מסכת בסדר הרגיל; שם אחר - בסוף. */
    static int place(String name) {
        String n = SeforimRef.norm(name);
        Integer p = PLACE.get(n);
        if (p == null && n.startsWith("משנה ")) p = PLACE.get(n.substring(5));
        return p == null ? 10000 : p;
    }

    /** החבילה שהספר עצמו בתוכה, בשם שכתוב במסך ההורדות. null = לא ידוע. */
    static String packOf(String base) {
        String n = SeforimRef.norm(base);
        if (n.startsWith("משנה ")) return "משנה - ספרי יסוד";
        Integer p = PLACE.get(n);
        return p == null ? null : p < TANACH.length ? "תנ״ך - ספרי יסוד" : p < TANACH.length + 37 ? "תלמוד בבלי - ספרי יסוד" : null;
    }

    /** שם של ספר בתנ"ך או של מסכת. */
    static boolean isBase(String name) {
        return BASE.contains(SeforimRef.norm(name));
    }

    /**
     * ספר תנ"ך או מסכת בתחילת הבקשה כשהספר עצמו לא בטלפון: "שמות יג" -> {"שמות", "יג"}. null = לא ספר כזה.
     * byNorm: הספרים שיש (כדי לא לענות על ספר שקיים).
     */
    static String[] missingBase(String text, Map<String, List<SeforimRef.Book>> byNorm) {
        String[] w = SeforimRef.norm(text).split(" ");
        int start = 0;
        while (start < w.length - 1 && SeforimRef.LEAD.contains(w[start])) start++;
        for (int k = Math.min(3, w.length - start); k >= 1; k--) {
            StringBuilder b = new StringBuilder();
            for (int i = start; i < start + k; i++) b.append(i > start ? " " : "").append(w[i]);
            // "משנה ברכות א": השם במאגר הוא "משנה ברכות"
            boolean mishna = b.toString().startsWith("משנה ") && place(b.toString()) < 10000;
            if (!mishna && !BASE.contains(b.toString())) continue;
            if (byNorm.containsKey(b.toString())) return null;
            StringBuilder rest = new StringBuilder();
            for (int i = start + k; i < w.length; i++) rest.append(rest.length() > 0 ? " " : "").append(w[i]);
            return new String[]{b.toString(), rest.toString()};
        }
        return null;
    }

    /** הפירושים על ספר מסוים ("שמות" -> רש"י על שמות...), הידועים קודם. */
    static List<SeforimRef.Book> on(String base, List<SeforimRef.Book> all) {
        final String b = SeforimRef.norm(base);
        List<SeforimRef.Book> out = new ArrayList<>();
        final String mishna = "משנה " + b;
        for (SeforimRef.Book x : all) {
            if (x.norm.equals(mishna)) out.add(x); // ביקשו "ברכות ב א" ויש רק את המשנה
            String t = target(x.title);
            if (t == null) continue;
            String n = SeforimRef.norm(t);
            if (n.equals(b) || n.equals(mishna) || n.equals("מסכת " + b)) out.add(x);
        }
        final String[] first = {"רשי", "רמבן", "אבן עזרא", "תרגום אונקלוס", "ספורנו", "אור החיים", "מצודת דוד", "ברטנורא", "רמבם", "תוספות"};
        Collections.sort(out, new Comparator<SeforimRef.Book>() {
            private int rank(SeforimRef.Book x) {
                if (x.norm.equals(mishna)) return -1;
                for (int i = 0; i < first.length; i++) if (x.norm.startsWith(first[i] + " ")) return i;
                return first.length;
            }
            @Override public int compare(SeforimRef.Book x, SeforimRef.Book y) {
                return rank(x) - rank(y);
            }
        });
        return out;
    }
}
