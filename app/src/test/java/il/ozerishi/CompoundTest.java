// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/core/CompoundTest.java
package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;

/** שתי בקשות במשפט ({@link Compound}): "תדליק פנס ותזכיר לי..." נחתך; בקשה אחת עם "ו" בתוכן - לא נחתכת. */
public class CompoundTest {

    @Test
    public void splitsOnlyBeforeARequest() {
        assertEquals(Arrays.asList("תדליק פנס", "תזכיר לי בעוד עשר דקות לכבות אותו"), Compound.split("תדליק פנס ותזכיר לי בעוד עשר דקות לכבות אותו"));
        assertEquals(Arrays.asList("מה השעה", "כמה סוללה נשארה"), Compound.split("מה השעה וכמה סוללה נשארה"));
        assertEquals(Arrays.asList("תעביר לשקט", "תכבה את הפנס", "תכוון שעון לשש"), Compound.split("תעביר לשקט, תכבה את הפנס ותכוון שעון לשש"));
        assertEquals(Arrays.asList("תתקשר לאמא", "תזכיר לי להתקשר לאבא"), Compound.split("תתקשר לאמא ואחר כך תזכיר לי להתקשר לאבא"));
        assertEquals(Arrays.asList("תגיד לי מה השעה", "מה יש לי ביומן היום"), Compound.split("תגיד לי מה השעה ומה יש לי ביומן היום"));
        assertEquals(Arrays.asList("מתי נכנסת שבת", "תקבע לי תזכורת חצי שעה לפני"), Compound.split("מתי נכנסת שבת? תקבע לי תזכורת חצי שעה לפני"));
        assertEquals(Arrays.asList("תשלח לאבא שאני מאחר", "תתקשר לאמא"), Compound.split("תשלח לאבא שאני מאחר ותתקשר לאמא"));
        assertEquals(Arrays.asList("מה השעה", "מה התאריך"), Compound.split("מה השעה וגם מה התאריך"));
        // ציווי (לא רק עתיד)
        assertEquals(Arrays.asList("הדלק פנס", "נגן מוזיקה"), Compound.split("הדלק פנס ונגן מוזיקה"));
    }

    @Test
    public void oneRequestStaysWhole() {
        for (String s : new String[]{
                "תזכיר לי לקנות חלב וביצים", "תוסיף לרשימת הקניות חלב, לחם וביצים", "תשלח לאמא שאני בדרך ואגיע בשמונה",
                "תרשום פתק: לקנות ורדים ולהתקשר לווטרינר", "תעיר אותי בשש ורבע", "תשאל את אמא מה שלומה ומתי היא באה",
                "תנווט לחיפה דרך ואדי ערה", "תזכיר לי מחר בבוקר להתקשר לדוד ולשאול אותו על המסיבה",
                "תשלח לרחל שאני אתקשר אליה ואז נקבע", "תוסיף לקניות חלב ותפוחים", "מה השעה", ""}) {
            assertEquals(s, s.isEmpty() ? 0 : 1, Compound.split(s).size());
        }
    }

    /** המלכודות מהמחקר של המקור: מספרים, מצרכים ושמות שמתחילים בת', ו-"ות..." בתוך הודעה. */
    @Test
    public void traps() {
        for (String s : new String[]{
                "תקבע טיימר לתשעים ותשע שניות", "תזכיר לי בעשרים ותשעה בדצמבר להתקשר לאמא", "כמה זה חמש וגם תשע",
                "כמה זה מאה ותשעים ועוד שלוש", "תוסיף לרשימת הקניות חלב ותירס", "תוסיף לרשימת הקניות לחם ותות",
                "תוסיף לרשימת הקניות חלב וגם תפוחים", "תוסיף לרשימת הקניות תמרים ותפוזים", "תוסיף לרשימת הקניות שמן ותבלינים",
                "תשלח לאבא ותמר שאני בדרך", "תשלח לאמא שאני מביא תפוחים ותמרים", "תשלח לקבוצה שאני מאחר ותתחילו בלעדיי",
                "תכתוב ליוסי שיביא את הספר ותודה", "תפתח את וייז", "תנווט עם וייז לחיפה"}) {
            assertEquals(s, 1, Compound.split(s).size());
        }
    }

    /** לשון זכר בלבד: צורות נקבה ורבים לא חותכות (למשל "ותסגרו" בתוך הודעה לילדים). */
    @Test
    public void masculineOnly() {
        assertEquals(1, Compound.split("תשלח לילדים שאני בדרך ותסגרו את הדלת").size());
        assertEquals(1, Compound.split("תדליק פנס ותכבי את האור").size());
        assertEquals(2, Compound.split("תדליק פנס ותכבה את האור").size());
    }

    /** הגדרה של פקודה או כלל, "אל ת...", ו"בעוד" בהתחלה - הבקשה כולה נשארת אחת. */
    @Test
    public void definitionsAndRulesAreNotSplit() {
        for (String s : new String[]{
                "כשאני אומר לילה טוב, תעביר לשקט ותכבה את הפנס", "כשאבא מתקשר תדליק את הפנס ותגביר",
                "אם אני אומר נוסע תדליק בלוטות' ותפתח את וייז", "חצי שעה אחרי שאני מגיע הביתה תדליק פנס ותגביר",
                "מעכשיו בכל בוקר בשבע תקריא לי את סדר היום ומה השעה", "תיצור פקודה בשם בוקר טוב שאומרת מה השעה, מה התאריך העברי ומה הפרשה",
                "אל תתקשר לאמא ותדליק פנס", "בעוד עשר דקות תכבה פנס ותעביר לשקט"}) {
            assertEquals(s, 1, Compound.split(s).size());
        }
        assertEquals(2, Compound.split("אל תשכח לקנות חלב ותתקשר לאמא").size());
    }

    /** steps(): קודם המפצל החדש; אחר כך "ואז" לפני כל מילה, כמו קודם; null = בקשה אחת. */
    @Test
    public void stepsKeepsThenBehavior() {
        assertEquals(Arrays.asList("תדליק פנס", "תגביר"), steps("תדליק פנס ותגביר"));
        assertEquals(Arrays.asList("תדליק פנס", "תגביר"), steps("תדליק פנס ואז תגביר"));
        assertEquals(Arrays.asList("מה השעה", "מה התאריך"), steps("מה השעה אחר כך מה התאריך"));
        assertEquals(Arrays.asList("תקריא לי את ההודעות החדשות", "את ההתראות"), steps("תקריא לי את ההודעות החדשות ואז את ההתראות"));
        assertNull(steps("מה השעה"));
        assertNull(steps("תתקשר לבנק ואז תקיש 1"));
        assertNull(steps("שלח הודעה למשה שאני בדרך ואז אגיע"));
        assertNull(steps("תזכיר לי מחר לקנות חלב ואז ללכת לדואר"));
        assertNull(steps("כשאני אומר לילה טוב, תעביר לשקט ותכבה את הפנס"));
        // יותר מארבעה חלקים - לא רשימת בקשות
        assertNull(steps("מה השעה, מה התאריך, מה הפרשה, מה הדף היומי ומה הזמנים"));
    }

    private static java.util.List<String> steps(String s) {
        return Compound.steps(s, AssistantBase.normalize(s));
    }

    // ---------- הבקשה כולה בעוזר (טלפון מדומה של CorpusEvalTest) ----------

    @BeforeClass
    public static void phone() throws IOException {
        CorpusEvalTest.phone();
    }

    @AfterClass
    public static void restore() {
        CorpusEvalTest.restore();
    }

    private static AssistantBase.Reply say(CorpusEvalTest.Phone p, String s) {
        AssistantBase.Reply r = p.a.handle(s);
        assertNotNull(s, r);
        return r;
    }

    @Test
    public void bothPartsAnswerInOneCard() {
        AssistantBase.Reply r = say(new CorpusEvalTest.Phone(), "מה השעה ומה התאריך?");
        String[] lines = r.text.split("\n");
        assertTrue(r.text, lines.length >= 2 && lines[0].startsWith("השעה") && r.text.contains("היום"));
    }

    @Test
    public void aPartThatIsNotUnderstoodIsSaid() {
        AssistantBase.Reply r = say(new CorpusEvalTest.Phone(), "מה השעה ותעשה משהו מוזר");
        assertTrue(r.text, r.text.startsWith("השעה") && r.text.contains("לא הבנתי את \"תעשה משהו מוזר\""));
    }

    @Test
    public void firstPartNotUnderstoodLeavesTheWholeRequest() {
        // החלק הראשון לא מובן - המשפט כולו מטופל כרגיל (לא "לא הבנתי את ..." על חלק)
        AssistantBase.Reply r = say(new CorpusEvalTest.Phone(), "תעשה משהו מוזר ומה השעה");
        assertTrue(r.text, !r.text.contains("לא הבנתי את \""));
    }

    @Test
    public void commandDefinitionIsNotRun() {
        AssistantBase.Reply r = say(new CorpusEvalTest.Phone(), "כשאני אומר לילה טוב, תעביר לשקט ותכבה את הפנס");
        assertEquals(r.text, "פקודה חדשה", r.title);
    }
}
