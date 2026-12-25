// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/Fix.java
package il.ozerishi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import il.ozerishi.zim.HebText;

/**
 * תיקון שגיאות הקלדה והכתבה במילים, לפי אוצר המילים שהכללים מכירים ({@link Vocab}). טהור (בלי אנדרואיד).
 * לא משנה בקשה לבד: {@link #candidates} מחזיר גרסאות מתוקנות לפי הסדר (הזולה קודם), ו-{@link TypoRescue} מריץ
 * כל גרסה בטוחה שוב דרך הכללים ולוקח את הראשונה שהובנה - ורק אחרי שאף כלל לא הבין את המקור, כך שתיקון
 * לא "גונב" בקשה שכבר הובנה, ומילה בתוכן ("תזכיר לי לקנות...") נשארת כמו שהיא אם התיקון שלה לא נדרש.
 * עלות כל שגיאה: אם קריאה (ו/י) חסרה או מיותרת, אות שהוקלדה פעמיים, ואותיות שנשמעות דומה (לפי {@link HebSound}:
 * ט/ת, כ/ח/ק, א/ע/ה, ס/ש, ב/ו; וגם ס/צ) - חצי; מקשים סמוכים במקלדת העברית ושתי אותיות שהתחלפו - שלושה רבעים;
 * כל השאר - 1. מילה של 3-4 אותיות מתוקנת עד עלות 1, 5-7 עד 1.5, וארוכה יותר עד 2.
 */
final class TypoFix {
    private TypoFix() {
    }

    /** אותיות שימוש שיכולות לבוא לפני מילה מוכרת ("והפנס", "לרשימת"). */
    private static final String PREFIXES = "והבכלמש";
    /** המקלדת העברית, שורה אחרי שורה (עמודות מקבילות למקשים הלטיניים). */
    private static final String[] KEYS = {"  קראטוןםפ", "שדגכעיחלךף", "זסבהנמצתץ "};
    private static final int MAX_WORDS = 3;

    /** גרסה מתוקנת של משפט, עם העלות הכוללת. */
    static final class Candidate {
        final String text;
        final double cost;
        /** כל התיקונים בו בטוחים: אפשר לבצע בלי לשאול. אחרת - רק להציע ("אולי התכוונת ל..."). */
        final boolean sure;
        /** תוקנה רק המילה הראשונה (הפועל): שאר המשפט נשאר כמו שנאמר, גם מילים לא מוכרות בתוכן. */
        final boolean firstOnly;

        Candidate(String text, double cost, boolean sure) {
            this(text, cost, sure, false);
        }

        Candidate(String text, double cost, boolean sure, boolean firstOnly) {
            this.text = text;
            this.cost = cost;
            this.sure = sure;
            this.firstOnly = firstOnly;
        }

        @Override
        public String toString() {
            return text + " (" + cost + (sure ? ", בטוח" : "") + ")";
        }
    }

    /** תיקון של מילה אחת במקום i. */
    private static final class Edit {
        final int index;
        final String word;
        final double cost;
        /**
         * טעות זולה (אם קריאה, אות כפולה, צליל דומה, מקש סמוך, היפוך), או אות אחת שנשמטה/נוספה במילה ארוכה.
         * החלפה של אות באות אחרת ("תשלם" -> "תצלם", "מכינים" -> "מנינים") היא בדרך כלל מילה אמיתית אחרת - רק הצעה.
         */
        final boolean sure;

        Edit(int index, String word, double cost, String from, boolean firstKept) {
            this.index = index;
            this.word = word;
            this.cost = cost;
            int a = HebText.fold(from).length(), b = HebText.fold(word).replace(" ", "").length();
            // האות הראשונה של המילה כמעט אף פעם לא שגויה (חוץ מצליל דומה): "טבריה" אינה "בטריה" - רק הצעה
            this.sure = firstKept && (cost < 0.95 || (cost < 1.15 && b >= 5 && a != b));
        }
    }

    private static final Comparator<Edit> BY_EDIT_COST = new Comparator<Edit>() {
        @Override
        public int compare(Edit a, Edit b) {
            return Double.compare(a.cost, b.cost);
        }
    };
    private static final Comparator<Candidate> BY_COST = new Comparator<Candidate>() {
        @Override
        public int compare(Candidate a, Candidate b) {
            return Double.compare(a.cost, b.cost);
        }
    };

    /** המילים המקופלות של שמות (אנשי קשר, אפליקציות, פקודות) - מילים שלא "מתקנים". */
    static Set<String> foldWords(Iterable<String> names) {
        Set<String> out = new HashSet<>();
        if (names == null) return out;
        for (String k : names) {
            if (k == null) continue;
            for (String w : k.split("\\s+")) if (w.length() > 0) out.add(HebText.fold(w));
        }
        return out;
    }

    /**
     * גרסאות מתוקנות של המשפט (מילה אחת מתוקנת, ואז שתיים ושלוש), מהזולה ליקרה, עד max.
     * known - מילים מקופלות שאסור "לתקן" (שמות אנשי קשר, אפליקציות, כינויים ופקודות), בנוסף לאוצר המילים.
     * extra - מילים מקופלות נוספות שאפשר לתקן אליהן (המילים בשמות של "פקודות שלי" ושל אפליקציות).
     */
    static List<Candidate> candidates(String t, Set<String> known, Set<String> extra, int max) {
        String[] vocab = Vocab.words();
        if (extra != null && !extra.isEmpty()) {
            List<String> w = new ArrayList<>(java.util.Arrays.asList(vocab));
            for (String x : extra) if (x.length() >= 3 && onlyHebrew(x) && !Vocab.contains(x)) w.add(x);
            vocab = w.toArray(new String[0]);
        }
        Set<String> knownF = known == null ? new HashSet<String>() : known;
        String[] words = t.split(" ");
        // לכל מילה לא מוכרת: עד 3 תיקונים בעלות הקרובה לטובה ביותר (תיקו לא נפסל - הכללים יכריעו)
        List<List<Edit>> alts = new ArrayList<>();
        for (int i = 0; i < words.length && alts.size() < 6; i++) {
            List<Edit> e = best(i, words[i], knownF, extra, vocab);
            if (!e.isEmpty()) alts.add(e);
        }
        List<Candidate> out = new ArrayList<>();
        // כל תת-קבוצה של עד MAX_WORDS מילים מתוקנות (רוב המשפטים: 1-2 מילים לא מוכרות)
        int n = alts.size();
        for (int mask = 1; mask < (1 << n); mask++) {
            if (Integer.bitCount(mask) > MAX_WORDS) continue;
            combine(words, alts, mask, 0, new ArrayList<Edit>(), out);
        }
        Collections.sort(out, BY_COST);
        List<Candidate> uniq = new ArrayList<>();
        for (Candidate c : out) {
            boolean dup = false;
            for (Candidate u : uniq) dup |= u.text.equals(c.text);
            if (!dup) uniq.add(c);
            if (uniq.size() >= max) break;
        }
        return uniq;
    }

    private static void combine(String[] words, List<List<Edit>> alts, int mask, int b, List<Edit> chosen, List<Candidate> out) {
        if (b == alts.size()) {
            String[] w = words.clone();
            double cost = 0;
            boolean sure = true, first = true;
            for (Edit e : chosen) {
                w[e.index] = e.word;
                cost += e.cost;
                sure &= e.sure;
                first &= e.index == 0;
            }
            // יותר מילים מתוקנות = פחות בטוח, גם אם כל אחת זולה
            cost += 0.25 * (chosen.size() - 1);
            out.add(new Candidate(AssistantBase.join(java.util.Arrays.asList(w), " ").replaceAll("\\s+", " ").trim(), cost, sure, first));
            return;
        }
        if ((mask & (1 << b)) == 0) {
            combine(words, alts, mask, b + 1, chosen, out);
            return;
        }
        for (Edit e : alts.get(b)) {
            chosen.add(e);
            combine(words, alts, mask, b + 1, chosen, out);
            chosen.remove(chosen.size() - 1);
        }
    }

    /** המשפט עם התיקון הזול ביותר, או null. */
    static String correct(String t, Set<String> known) {
        List<Candidate> c = candidates(t, known, null, 1);
        return c.isEmpty() ? null : c.get(0).text;
    }

    /**
     * כמה מילים במשפט אינן מוכרות (לא באוצר המילים, לא שם של איש קשר, אפליקציה או פקודה). משפט שנשארו בו מילים
     * לא מוכרות גם אחרי התיקון הוא כנראה לא פקודה עם שגיאת הקלדה אלא משפט על משהו אחר ("מי האיש הכי מבוגר בעולם"),
     * והמילה ש"תוקנה" בו הייתה מילה אמיתית - אז לא מבצעים את התיקון בלי לשאול.
     */
    static int unknownWords(String text, Set<String> known, Set<String> extra) {
        int n = 0;
        for (String w : text.split(" ")) if (w.length() > 0 && !known(w, known, extra)) n++;
        return n;
    }

    /**
     * מילים יומיומיות שאינן בכללים אבל הן מילים אמיתיות, ובמרחק אות אחת ממילה של פקודה ("בעולם" - "בעוצמה",
     * "המניה" - "המניין"): לא "מתקנים" אותן. רשימה קצרה של מה שנתפס במדידה.
     */
    private static final Set<String> REAL = new HashSet<>();

    static {
        for (String w : ("עולם מניה מניות משימה משימות מדינה ממשלה מלחמה חדשות כסף עבודה משפחה חיים אהבה סרט סרטים "
                + "ילד ילדים ילדה אנשים איש אישה בית ספר חבר חברים חברה עיר ארץ שנה שנים חודש שבוע דבר דברים "
                + "מקום זמן דרך יד ראש לב מים אוכל משחק משחקים שיר שירים תמונה סיפור שאלה תשובה בעיה מחיר תסביר הסבר "
                + "חשבון תשלם לשלם מכינים להכין טלפן תטלפן לטלפן").split(" ")) {
            REAL.add(HebText.fold(w));
        }
        // שמות ערים: "לבאר שבע" הפך ל"לבהר שבע"
        for (Zmanim.City c : Zmanim.CITIES) for (String w : c.name.split("[^א-ת]+")) if (w.length() > 2) REAL.add(HebText.fold(w));
    }

    /** האם המילה מוכרת: באוצר המילים, בשמות, ברשימה הנוספת, או אחרי הורדת אות שימוש אחת או שתיים. */
    static boolean known(String w, Set<String> knownF, Set<String> extra) {
        String f = HebText.fold(w);
        if (f.length() < 3 || !hasHebrew(f)) return true;
        for (int p = 0; p <= 2 && p < f.length() - 1; p++) {
            if (p > 0 && PREFIXES.indexOf(f.charAt(p - 1)) < 0) break;
            String rest = f.substring(p);
            if (REAL.contains(rest) || Vocab.contains(rest) || knownF != null && knownF.contains(rest)
                    || extra != null && extra.contains(rest)) return true;
        }
        return false;
    }

    private static boolean hasHebrew(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c >= 'א' && c <= 'ת') return true;
        }
        return false;
    }

    private static boolean onlyHebrew(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < 'א' || c > 'ת') return false;
        }
        return true;
    }

    private static double limit(int len) {
        return len <= 4 ? 1 : len <= 7 ? 1.5 : 2;
    }

    /** התיקונים הטובים למילה לא מוכרת: עד 3, בעלות של עד 0.3 מעל הטוב ביותר (הזול קודם). */
    private static List<Edit> best(int index, String w, Set<String> knownF, Set<String> extra, String[] vocab) {
        List<Edit> out = new ArrayList<>();
        if (!onlyHebrew(w) || known(w, knownF, extra)) return out;
        String f = HebText.fold(w);
        double lim = limit(f.length());
        // הוראה כמו שהיא, או אחרי אות שימוש אחת/שתיים (שנשארות לפני המילה המתוקנת)
        for (int p = 0; p <= 2 && p < f.length() - 2; p++) {
            if (p > 0 && PREFIXES.indexOf(f.charAt(p - 1)) < 0) break;
            String rest = f.substring(p);
            for (String vf : vocab) {
                if (vf.length() < 3 || Math.abs(vf.length() - rest.length()) > 2) continue;
                double c = distance(rest, vf, lim);
                if (c > lim) continue;
                // הורדת אות שימוש: קנס קטן, כדי שמילה שלמה תקדם בתיקו
                boolean firstKept = rest.charAt(0) == vf.charAt(0) || sameSound(rest.charAt(0), vf.charAt(0));
                add(out, new Edit(index, HebText.finalizeWord(f.substring(0, p) + vf), c + 0.05 * p, w, firstKept));
            }
        }
        // שתי מילים שנכתבו צמוד: "תזכירלי" -> "תזכיר לי"
        if (f.length() >= 5) {
            for (int i = 2; i <= f.length() - 2; i++) {
                String a = f.substring(0, i), b = f.substring(i);
                if (inVocab(a) && inVocab(b) && (a.length() >= 3 || b.length() >= 3)) {
                    add(out, new Edit(index, HebText.finalizeWord(a + " " + b), 0.5, w, true));
                    break;
                }
            }
        }
        Collections.sort(out, BY_EDIT_COST);
        List<Edit> top = new ArrayList<>();
        for (Edit e : out) if (top.size() < 3 && e.cost <= out.get(0).cost + 0.3) top.add(e);
        return top;
    }

    /** הוספה בלי כפילויות (לפי הצורה המקופלת), עם העלות הנמוכה מביניהן. */
    private static void add(List<Edit> l, Edit e) {
        String k = HebText.fold(e.word);
        for (int i = 0; i < l.size(); i++) {
            if (HebText.fold(l.get(i).word).equals(k)) {
                if (e.cost < l.get(i).cost) l.set(i, e);
                return;
            }
        }
        l.add(e);
    }

    private static boolean inVocab(String folded) {
        return Vocab.contains(folded) || SHORT.contains(folded);
    }

    /** מילים קצרות שמותר לפצל אליהן ("תזכירלי"). */
    private static final Set<String> SHORT = new HashSet<>(java.util.Arrays.asList("לי", "את", "של", "על", "לו", "לה", "מה", "זה", "יש"));

    // ---------- מרחק עריכה משוקלל ----------

    /** נשמעות דומה: אותו סוג צליל ב-{@link HebSound}, או ס/צ. */
    static boolean sameSound(char a, char b) {
        if (HebSound.cls(a) == HebSound.cls(b)) return true;
        return (a == 'ס' || a == 'צ') && (b == 'ס' || b == 'צ');
    }

    private static int[] pos(char c) {
        if (c == ' ') return null;
        for (int r = 0; r < KEYS.length; r++) {
            int i = KEYS[r].indexOf(c);
            if (i >= 0) return new int[]{r, i};
        }
        return null;
    }

    static boolean adjacentKeys(char a, char b) {
        int[] pa = pos(a), pb = pos(b);
        if (pa == null || pb == null) return false;
        int dr = Math.abs(pa[0] - pb[0]), dc = pb[1] - pa[1];
        if (dr == 0) return Math.abs(dc) == 1;
        if (dr == 1) return dc == 0 || (pb[0] > pa[0] ? dc == -1 : dc == 1);
        return false;
    }

    private static double sub(char a, char b) {
        if (a == b) return 0;
        if (sameSound(a, b)) return 0.5;
        if (adjacentKeys(a, b) || adjacentKeys(finalOf(a), b) || adjacentKeys(a, finalOf(b))) return 0.75;
        return 1;
    }

    private static char finalOf(char c) {
        switch (c) {
            case 'כ': return 'ך';
            case 'מ': return 'ם';
            case 'נ': return 'ן';
            case 'פ': return 'ף';
            case 'צ': return 'ץ';
            default: return c;
        }
    }

    /** עלות הוספה/השמטה של c כשלידו prev/next: אם קריאה ואות כפולה - חצי. */
    private static double indel(char c, char prev, char next) {
        if (c == 'ו' || c == 'י') return 0.5;
        if (c == prev || c == next) return 0.5;
        return 1;
    }

    /** מרחק Damerau-Levenshtein משוקלל (בלי תת-מחרוזות חוזרות), עם יציאה מוקדמת מעל limit. */
    static double distance(String a, String b, double limit) {
        int n = a.length(), m = b.length();
        double[][] d = new double[n + 1][m + 1];
        for (int i = 1; i <= n; i++) d[i][0] = d[i - 1][0] + indel(a.charAt(i - 1), i > 1 ? a.charAt(i - 2) : 0, i < n ? a.charAt(i) : 0);
        for (int j = 1; j <= m; j++) d[0][j] = d[0][j - 1] + indel(b.charAt(j - 1), j > 1 ? b.charAt(j - 2) : 0, j < m ? b.charAt(j) : 0);
        for (int i = 1; i <= n; i++) {
            double rowMin = Double.MAX_VALUE;
            char ca = a.charAt(i - 1);
            for (int j = 1; j <= m; j++) {
                char cb = b.charAt(j - 1);
                double best = d[i - 1][j - 1] + sub(ca, cb);
                best = Math.min(best, d[i - 1][j] + indel(ca, i > 1 ? a.charAt(i - 2) : 0, cb));
                best = Math.min(best, d[i][j - 1] + indel(cb, j > 1 ? b.charAt(j - 2) : 0, ca));
                if (i > 1 && j > 1 && ca == b.charAt(j - 2) && a.charAt(i - 2) == cb && ca != cb) {
                    best = Math.min(best, d[i - 2][j - 2] + 0.75);
                }
                d[i][j] = best;
                rowMin = Math.min(rowMin, best);
            }
            if (rowMin > limit + 1) return rowMin;
        }
        return d[n][m];
    }
}
