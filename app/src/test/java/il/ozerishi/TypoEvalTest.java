// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/core/ExamplesTest.java (typosStillUnderstood)
package il.ozerishi;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.Assert.assertTrue;

/**
 * עמידות לשגיאות הקלדה ("מבחן העוזר" עם שגיאות): לכל בקשה ב-ozer.tsv של כישור שיש לנו - חמש גרסאות עם שגיאה
 * במילה הארוכה ביותר (השמטה, אות כפולה, היפוך, מקש סמוך, אם קריאה), כמו במקור. כל גרסה רצה פעמיים: בלי תיקון
 * ({@link TypoRescue#off}) ועם תיקון. הפלט: typos.txt בתיקיית הפלט של {@link CorpusEvalTest}, וגם מודפס.
 * הבדיקה נכשלת אם התיקון מוריד את מספר הנכונות, או מוסיף יותר מ-{@link #MAX_NEW_ACTED} פעולות שגויות שבוצעו
 * (כרגע 2 מתוך 2,722: "צלל לסבתא" -> "צלם", "תמיך לנגן" -> "תנמיך" - השמטה שיצרה פקודה אמיתית אחרת).
 */
public class TypoEvalTest {
    @BeforeClass
    public static void phone() throws IOException {
        CorpusEvalTest.phone();
    }

    @AfterClass
    public static void restore() {
        TypoRescue.off = false;
        CorpusEvalTest.restore();
    }

    static final int MAX_NEW_ACTED = 3;

    private static final String[] KEYS = {"  קראטוןםפ", "שדגכעיחלךף", "זסבהנמצתץ "};

    private static char neighbor(char c) {
        for (String row : KEYS) {
            int i = row.indexOf(c);
            if (i < 0 || c == ' ') continue;
            if (i + 1 < row.length() && row.charAt(i + 1) != ' ') return row.charAt(i + 1);
            if (i > 0 && row.charAt(i - 1) != ' ') return row.charAt(i - 1);
        }
        return 0;
    }

    private static boolean name(String w) {
        for (String[] p : CorpusEvalTest.PEOPLE) for (String n : p[0].split(" ")) if (w.contains(n)) return true;
        return false;
    }

    /** המילה שבה השגיאה: הארוכה ביותר (4 אותיות ומעלה) שאינה שם של איש קשר. */
    private static int target(String[] w) {
        int best = -1;
        for (int i = 0; i < w.length; i++) {
            if (!w[i].matches("[א-ת]{4,}") || name(w[i])) continue;
            if (best < 0 || w[i].length() > w[best].length()) best = i;
        }
        return best;
    }

    /** {סוג, גרסה}: השמטה, אות כפולה, היפוך, מקש סמוך, הוספת אות קריאה. */
    static List<String[]> typos(String s) {
        List<String[]> out = new ArrayList<>();
        String[] w = s.split(" ");
        int i = target(w);
        if (i < 0) return out;
        String x = w[i];
        int m = x.length() / 2;
        String[] v = {
                x.substring(0, m) + x.substring(m + 1),
                x.substring(0, m) + x.charAt(m) + x.substring(m),
                x.substring(0, m - 1) + x.charAt(m) + x.charAt(m - 1) + x.substring(m + 1),
                neighbor(x.charAt(m)) == 0 ? null : x.substring(0, m) + neighbor(x.charAt(m)) + x.substring(m + 1),
                x.substring(0, m) + "י" + x.substring(m),
        };
        String[] kinds = {"השמטה", "כפולה", "היפוך", "מקש סמוך", "אם קריאה"};
        for (int k = 0; k < v.length; k++) {
            if (v[k] == null || v[k].equals(x)) continue;
            String[] c = w.clone();
            c[i] = v[k];
            out.add(new String[]{kinds[k], AssistantBase.join(java.util.Arrays.asList(c), " ")});
        }
        return out;
    }

    @Test
    public void typosStillUnderstood() throws IOException {
        Map<String, Integer> off = new HashMap<>(), on = new HashMap<>();
        List<String> lost = new ArrayList<>(), bad = new ArrayList<>();
        int total = 0;
        for (String[] row : CorpusEvalTest.tsv("ozer.tsv")) {
            if (row.length < 4) continue;
            String expect = row[2];
            if (expect.equals("oos") || CorpusEvalTest.outOfScope(expect)) continue;
            for (String[] t : typos(row[3])) {
                total++;
                TypoRescue.off = true;
                CorpusEvalTest.Res a = CorpusEvalTest.run(new CorpusEvalTest.Phone(), t[1]);
                CorpusEvalTest.score(a, expect);
                TypoRescue.off = false;
                CorpusEvalTest.Res b = CorpusEvalTest.run(new CorpusEvalTest.Phone(), t[1]);
                CorpusEvalTest.score(b, expect);
                CorpusEvalTest.Tally.inc(off, a.outcome);
                CorpusEvalTest.Tally.inc(on, b.outcome);
                String line = t[0] + ": " + t[1] + " (" + expect + ") " + a.outcome + " -> " + b.outcome + " / " + b.pred
                        + " / " + CorpusEvalTest.cut(CorpusEvalTest.clean(b.reply == null ? "" : CorpusEvalTest.nz(b.reply.text)), 80);
                if (a.outcome.equals("right") && !b.outcome.equals("right")) lost.add(line);
                if (!a.outcome.equals("acted") && b.outcome.equals("acted")) bad.add(line);
            }
        }
        StringBuilder sb = new StringBuilder("שגיאות הקלדה (TypoEvalTest): " + total + " גרסאות של בקשות מ-ozer.tsv\n");
        sb.append(summary("בלי תיקון", off, total)).append(summary("עם תיקון", on, total));
        sb.append("נכונות שאבדו בגלל התיקון: ").append(lost.size()).append('\n');
        for (String l : lost) sb.append("  ").append(l).append('\n');
        sb.append("פעולות שגויות חדשות: ").append(bad.size()).append('\n');
        for (String l : bad) sb.append("  ").append(l).append('\n');
        System.out.print(sb);
        CorpusEvalTest.write("typos.txt", sb.toString());
        int r0 = CorpusEvalTest.Tally.get(off, "right"), r1 = CorpusEvalTest.Tally.get(on, "right");
        assertTrue("התיקון הוריד את הנכונות: " + r0 + " -> " + r1, r1 >= r0);
        assertTrue("התיקון הוסיף פעולות שגויות: " + bad, bad.size() <= MAX_NEW_ACTED
                && CorpusEvalTest.Tally.get(on, "acted") <= CorpusEvalTest.Tally.get(off, "acted") + MAX_NEW_ACTED);
    }

    private static String summary(String head, Map<String, Integer> m, int total) {
        return String.format(Locale.ROOT, "  %s: נכון %d (%.1f%%) | לא הבין %d | תשובה שגויה %d | פעולה שגויה הוצעה %d | בוצעה %d | קריסה %d%n",
                head, CorpusEvalTest.Tally.get(m, "right"), 100.0 * CorpusEvalTest.Tally.get(m, "right") / Math.max(1, total),
                CorpusEvalTest.Tally.get(m, "nu"), CorpusEvalTest.Tally.get(m, "wrong"), CorpusEvalTest.Tally.get(m, "propose"),
                CorpusEvalTest.Tally.get(m, "acted"), CorpusEvalTest.Tally.get(m, "exc"));
    }
}
