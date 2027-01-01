// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/core/ExamplesTest.java ו-RuleFixesTest.java (Fix)
package il.ozerishi;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

/** תיקון שגיאות הקלדה והכתבה: {@link TypoFix} (טהור), {@link Vocab}, והחיבור לשרשרת הכללים ({@link TypoRescue}). */
public class TypoFixTest {
    @BeforeClass
    public static void phone() throws IOException {
        CorpusEvalTest.phone();
    }

    @AfterClass
    public static void restore() {
        CorpusEvalTest.restore();
    }

    static List<TypoFix.Candidate> cands(String s) {
        return TypoFix.candidates(s, new HashSet<String>(), null, 8);
    }

    static AssistantBase.Reply ask(String s) {
        return new CorpusEvalTest.Phone().a.handle(s);
    }

    static String all(AssistantBase.Reply r) {
        StringBuilder sb = new StringBuilder(r.title + " | " + r.text);
        for (AssistantBase.Action a : r.actions) sb.append(" [").append(a.kind).append(' ').append(a.label).append(' ').append(a.arg).append(']');
        return sb.toString();
    }

    // ---------- טהור ----------

    @Test
    public void distanceWeights() {
        assertEquals(0.5, TypoFix.distance("תזכר", "תזכיר", 2), 1e-9);    // אם קריאה
        assertEquals(0.5, TypoFix.distance("סולה", "סוללה", 2), 1e-9);    // אות כפולה
        assertEquals(0.75, TypoFix.distance("פמס", "פנס", 2), 1e-9);      // מקש סמוך
        assertEquals(0.5, TypoFix.distance("להפריא", "להפריע", 2), 1e-9); // א/ע
        assertEquals(0.75, TypoFix.distance("תזכרות", "תזכורת", 2), 1e-9); // היפוך
        assertEquals(0.5, TypoFix.distance("תיימר", "טיימר", 2), 1e-9);   // ט/ת
        assertTrue(TypoFix.distance("פיצה", "פנס", 2) > 1);
    }

    @Test
    public void unknownWordsBlockASureFix() {
        assertEquals(0, TypoFix.unknownWords("הדלק פנס", null, null));
        assertTrue(TypoFix.unknownWords("מה ההר הגבוה בעוצמה", null, null) > 0);
    }

    @Test
    public void cheapFixIsSure() {
        List<TypoFix.Candidate> c = cands("מה השעע");
        assertEquals("מה השעה", c.get(0).text);
        assertTrue(c.get(0).sure);
        // שתי מילים שנכתבו צמוד
        boolean split = false;
        for (TypoFix.Candidate x : cands("תזכירלי מחר בשמונה לקנות חלב")) split |= x.text.startsWith("תזכיר לי ");
        assertTrue(split);
    }

    @Test
    public void firstLetterChangeIsNotSure() {
        // "טבריה" (עיר) אינה "בטריה": שינוי של האות הראשונה - רק הצעה
        for (TypoFix.Candidate c : cands("נווט לטבריה")) if (c.text.contains("בטריה")) assertFalse(c.toString(), c.sure);
        // צליל דומה באות הראשונה (ט/ת) - כן בטוח
        boolean timer = false;
        for (TypoFix.Candidate c : cands("תיימר לחמש דקות")) timer |= c.sure && c.text.startsWith("טיימר");
        assertTrue(timer);
    }

    @Test
    public void namesAreKnown() {
        HashSet<String> names = new HashSet<>(TypoFix.foldWords(java.util.Arrays.asList("אבי לוי")));
        for (TypoFix.Candidate c : TypoFix.candidates("תתקשק לאבי", names, null, 8)) assertTrue(c.text, c.text.endsWith("לאבי"));
    }

    @Test
    public void vocabularyIsMasculineAndSorted() {
        String[] w = Vocab.words();
        assertTrue(w.length > 500);
        for (int i = 1; i < w.length; i++) assertTrue(w[i - 1] + " " + w[i], w[i - 1].compareTo(w[i]) < 0);
        assertTrue(Vocab.contains("שלח"));
        assertTrue(Vocab.contains("תזכיר"));
        assertFalse(Vocab.contains("שלחי"));
        assertFalse(Vocab.contains("תעירי"));
        assertFalse(Vocab.contains("הדליקי"));
        assertTrue(Vocab.contains("עברי")); // לא נקבה
    }

    // ---------- דרך העוזר ----------

    /** התווית של "מבחן העוזר" ({@link CorpusEvalTest#predict}) - עובד גם כשהמטפל קורס ב-JVM (חומרה). */
    static String label(String s) {
        return CorpusEvalTest.run(new CorpusEvalTest.Phone(), s).pred;
    }

    /** גרסה עם שגיאה מגיעה לאותו מטפל כמו הבקשה הנכונה (בלי תלות במה שהחומרה מחזירה ב-JVM). */
    static void same(String right, String typo) {
        String a = label(right), b = label(typo);
        assertFalse(right + " -> " + a, a.equals("nu"));
        assertEquals(typo, a, b);
    }

    @Test
    public void commonMistakes() {
        same("מה השעה", "מה השעע");
        same("כמה סוללה", "כמה סולה");
        same("מה התאריך העברי", "מה התאריח העברי");
        same("כמה מקום פנוי", "כמה מקום פנואי");
        same("תדליק את הפנס", "תדליק את הפמס");
        same("טיימר לרבע שעה", "טימר לרבע שעה");
        same("תזכיר לי בעוד רבע שעה לכבות את הגז", "תזכר לי בעוד רבע שעה לכבות את הגז");
        same("תזכיר לי מחר בשמונה לקנות חלב", "תזכירלי מחר בשמונה לקנות חלב");
    }

    @Test
    public void callAfterFixStillAsks() {
        AssistantBase.Reply r = ask("תתקשק למשה");
        assertTrue(all(r), r.title != null && r.title.startsWith("להתקשר ל"));
        for (AssistantBase.Action a : r.actions) assertFalse("חיוג מיד: " + all(r), a.label == null && a.kind == AssistantBase.Action.Kind.CALL);
    }

    @Test
    public void autoCallIsNotUsedOnAGuess() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        Prefs.setAutoCall(p.ctx, true);
        AssistantBase.Reply r = p.a.handle("תתקשק למשה");
        for (AssistantBase.Action a : r.actions) assertFalse("חיוג מיד: " + all(r), a.label == null && a.kind == AssistantBase.Action.Kind.CALL);
        // ההצעה מריצה את הבקשה המתוקנת בבחירה ("כן")
        boolean offered = false;
        if (r.offer != null) for (AssistantBase.Action a : r.offer) offered |= a.arg != null && a.arg.startsWith("תתקשר למשה");
        assertTrue(all(r), offered);
    }

    @Test
    public void contentIsNotCorrected() {
        // הפועל מתוקן, הפריט ("סוכר" - לא באוצר המילים) נשאר כמו שנאמר
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle("תרשמו סוכר לרשימה");
        assertTrue(all(r), all(r).contains("סוכר"));
        assertFalse(all(r), all(r).contains("סופר"));
    }

    @Test
    public void deleteIsNotRunOnAGuess() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle("תמחק את כל התזכרות");
        assertFalse(all(r), all(r).contains("נמחק"));
    }

    @Test
    public void unrelatedIsNotCorrected() {
        // אין ניווט: "נווט לטבריה" לא הופך לשאלה על הסוללה (לכל היותר הצעה בכפתור)
        assertFalse(label("נווט לטבריה").equals("battery"));
    }

    @Test
    public void unsureFixIsOfferedAndPickedByVoice() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle("הדלק את הפנמ");
        assertNotNull(all(r), r.offer);
        boolean offered = false;
        for (AssistantBase.Action a : r.offer) offered |= a.arg.matches("הדלק (?:את ה)?פנס");
        assertTrue(all(r), offered);
    }
}
