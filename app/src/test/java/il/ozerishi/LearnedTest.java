package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.Arrays;

/** "התכוונת ל..." שנלמד ({@link Learned}): השמירה, החלון של 3 דקות, ומקצה לקצה דרך Assistant.handle. */
public class LearnedTest {
    @BeforeClass
    public static void phone() throws Exception {
        CorpusEvalTest.phone();
    }

    @AfterClass
    public static void restore() {
        CorpusEvalTest.restore();
    }

    @Test
    public void storeAddsReplacesAndCaps() {
        String s = Learned.add("", "תביא לי את הזמנים", "זמני היום");
        assertEquals("זמני היום", Learned.get(s, "תביא לי את הזמנים"));
        assertEquals("זמני היום", Learned.get(s, "  תביא לי את הזמנים? "));
        assertNull(Learned.get(s, "תביא לי את השעה"));
        s = Learned.add(s, "תביא לי את הזמנים", "מה השעה");
        assertEquals(1, Learned.parse(s).size());
        assertEquals("מה השעה", Learned.get(s, "תביא לי את הזמנים"));
        // בקשה שהיא כבר הבחירה - לא נשמרת; טאב ושורה חדשה לא שוברים את הפורמט
        assertEquals(s, Learned.add(s, "מה השעה", "מה השעה"));
        s = Learned.add(s, "א\tב", "ג\nד");
        assertEquals(2, Learned.parse(s).size());
        for (int i = 0; i < Learned.MAX + 5; i++) s = Learned.add(s, "בקשה " + i, "בחירה " + i);
        assertEquals(Learned.MAX, Learned.parse(s).size());
        assertNull("הישנים נמחקים", Learned.get(s, "תביא לי את הזמנים"));
        assertEquals("בחירה " + (Learned.MAX + 4), Learned.get(s, "בקשה " + (Learned.MAX + 4)));
    }

    @Test
    public void watchWindowAndPick() {
        Learned.Watch w = new Learned.Watch();
        w.failed("תביא לי את הזמנים", Arrays.asList("זמני היום", "מה השעה", "עזרה"), 1000);
        assertEquals("מה השעה", w.pick("מה השעה", null, 2000));
        assertNull("רק המשפט הבא", w.pick("מה השעה", null, 3000));
        w.failed("תביא לי את הזמנים", Arrays.asList("זמני היום", "מה השעה"), 1000);
        assertEquals("זמני היום", w.pick("הראשון", "זמני היום", 2000));
        w.failed("תביא לי את הזמנים", Arrays.asList("זמני היום"), 1000);
        assertNull("אחרי 3 דקות", w.pick("זמני היום", null, 1000 + Learned.WINDOW_MS + 1));
        w.failed("תביא לי את הזמנים", Arrays.asList("זמני היום"), 1000);
        assertNull("בקשה אחרת", w.pick("מה השעה", null, 2000));
        w.failed("משהו", Arrays.asList("עזרה"), 1000);
        assertNull("עזרה לא נלמדת", w.failed);
    }

    @Test
    public void voicePickIsLearnedAndRunsNextTime() {
        Mishear.off = true; // ההצעות של "לא הבנתי" עצמו
        try {
            voicePick();
        } finally {
            Mishear.off = false;
        }
    }

    private static void voicePick() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        CorpusEvalTest.Res x = CorpusEvalTest.run(p, "תביא לי את הזמנים");
        assertEquals("nu", x.pred);
        x = CorpusEvalTest.run(p, "הראשון"); // = "זמני היום"
        assertEquals("zmanim", x.pred);
        assertEquals("זמני היום", Learned.get(p.ctx, "תביא לי את הזמנים"));
        x = CorpusEvalTest.run(p, "תביא לי את הזמנים");
        assertEquals("zmanim", x.pred);
        assertTrue(x.reply.text, x.reply.text.contains("כמו שבחרת"));
        // בקשה אחרת לא מושפעת
        assertEquals("nu", CorpusEvalTest.run(p, "זמנים").pred);
    }

    /** יומן 23.12.2026: נשמרו בחירות שגם הן לא הובנו, והבקשה נשארה תקועה עליהן. */
    @Test
    public void onlyWorkingChoiceIsLearned() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        p.a.learnWatch.failed("בלה בלה", java.util.Collections.singletonList("קשקוש אחר לגמרי"), System.currentTimeMillis());
        p.a.handle("קשקוש אחר לגמרי");
        assertNull(Learned.get(p.ctx, "בלה בלה"));
        // זוג ישן שלא עובד נמחק בשימוש הראשון
        Learned.add(p.ctx, "בלה בלה", "קשקוש אחר לגמרי");
        assertTrue(p.a.handle("בלה בלה").notUnderstood);
        assertNull(Learned.get(p.ctx, "בלה בלה"));
    }

    @Test
    public void tapIsLearned() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertEquals("nu", CorpusEvalTest.run(p, "שמש").pred);
        CorpusEvalTest.run(p, "מתי השקיעה"); // לחיצה על ההצעה = אותו נוסח דרך handle
        assertEquals("מתי השקיעה", Learned.get(p.ctx, "שמש"));
        assertEquals("zmanim", CorpusEvalTest.run(p, "שמש").pred);
    }

    @Test
    public void otherRequestOrCancelIsNotLearned() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        CorpusEvalTest.run(p, "תביא לי את הזמנים");
        CorpusEvalTest.run(p, "ביטול");
        assertNull(Learned.get(p.ctx, "תביא לי את הזמנים"));
        CorpusEvalTest.run(p, "תביא לי את הזמנים");
        CorpusEvalTest.run(p, "מה התאריך");
        CorpusEvalTest.run(p, "מה השעה"); // כבר לא מיד אחרי "לא הבנתי"
        assertNull(Learned.get(p.ctx, "תביא לי את הזמנים"));
    }

    @Test
    public void forgetWithConfirmationAndList() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(CorpusEvalTest.run(p, "מה למדת").reply.text.startsWith("עוד לא למדתי"));
        assertTrue(CorpusEvalTest.run(p, "שכח מה שלמדת").reply.text.startsWith("עוד לא למדתי"));
        CorpusEvalTest.run(p, "שמש");
        CorpusEvalTest.run(p, "מתי השקיעה");
        CorpusEvalTest.Res x = CorpusEvalTest.run(p, "מה למדת");
        assertTrue(x.reply.text, x.reply.text.contains("\"שמש\" = \"מתי השקיעה\""));
        x = CorpusEvalTest.run(p, "שכח מה שלמדת");
        assertTrue(CorpusEvalTest.proposed(x));
        assertEquals("בוטל.", CorpusEvalTest.run(p, "לא").reply.text);
        assertEquals("מתי השקיעה", Learned.get(p.ctx, "שמש"));
        CorpusEvalTest.run(p, "תשכח את כל מה שלמדת");
        x = CorpusEvalTest.run(p, "כן");
        assertTrue(x.reply.text, x.reply.text.startsWith("שכחתי"));
        assertNull(Learned.get(p.ctx, "שמש"));
        assertEquals("", Prefs.learned(p.ctx));
        assertFalse(Learned.busy());
    }
}
