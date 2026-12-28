package il.ozerishi;

import org.junit.*;

import java.util.Calendar;
import java.util.TimeZone;

import static org.junit.Assert.*;

/** efrul-port: skills - עוצמה למספר, בהירות, שעה בחו"ל, שיר קודם. */
public class SkillsTest {
    @BeforeClass public static void up() throws Exception { CorpusEvalTest.phone(); }
    @AfterClass public static void down() { CorpusEvalTest.restore(); }

    @Test public void percents() {
        assertEquals(Integer.valueOf(50), AssistantPhone.pctOf("50"));
        assertEquals(Integer.valueOf(30), AssistantPhone.pctOf("30 אחוז"));
        assertEquals(Integer.valueOf(50), AssistantPhone.pctOf("חמישים"));
        assertNull(AssistantPhone.pctOf("ישראל"));
    }

    @Test public void worldClock() {
        TimeZone keep = TimeZone.getDefault();
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Asia/Jerusalem"));
            Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
            c.set(2026, Calendar.DECEMBER, 17, 13, 0, 0);
            AssistantBase.Reply r = WorldClock.answer("מה השעה בניו יורק", c.getTimeInMillis());
            assertEquals("השעה בניו יורק: 8:00 (7 שעות אחרינו).", r.text);
            r = WorldClock.answer("מה השעה עכשיו בטוקיו", c.getTimeInMillis());
            assertTrue(r.text, r.text.startsWith("השעה בטוקיו: 22:00"));
            assertNull(WorldClock.answer("מה השעה בבקשה", c.getTimeInMillis()));
            assertNull(WorldClock.answer("מה השעה", c.getTimeInMillis()));
        } finally {
            TimeZone.setDefault(keep);
        }
    }

    @Test public void requestsAreUnderstood() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("השיר הקודם").text.startsWith("אין שיר קודם"));
        assertTrue(p.a.handle("מה השעה בלונדון").text.startsWith("השעה בלונדון"));
        assertTrue(p.a.handle("תגביר את הבהירות").text.contains("בהירות"));
        // "תעצור" בלי שיר מתנגן - לא עושה כלום
        assertTrue(p.a.handle("תעצור").actions.isEmpty());
    }

    /** 18.12.2026: "לא יודע שעות בחו\"ל" - אחרי "באיזו עיר?" שם מקום לבד לא הובן. */
    @Test public void abroadTimeFollowUp() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("מה השעה בחו\"ל").text.startsWith("באיזו עיר"));
        assertTrue(p.a.handle("לונדון").text.startsWith("השעה בלונדון"));
        assertTrue(p.a.handle("שעה בחו\"ל").text.startsWith("באיזו עיר"));
        assertTrue(p.a.handle("בפריז").text.startsWith("השעה בפריז"));
        // בלי שאלה לפני - שם עיר לבד לא נענה כשעה
        CorpusEvalTest.Phone q = new CorpusEvalTest.Phone();
        assertFalse(q.a.handle("לונדון").text.startsWith("השעה"));
    }

    /** 18.12.2026: "לא מבין בקשה בהירות מסך 52", "לא מבין חזקה ממספר 5". */
    @Test public void reportedPhrases() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("בהירות מסך 52").text.contains("בהירות"));
        assertTrue(p.a.handle("בהירות 52").text.contains("בהירות"));
        assertTrue(p.a.handle("חזקה ממספר 5").text.contains("25"));
    }

    /** 18.12.2026: אחרי "באיזו תחנה?" מספר לבד לא הובן. */
    @Test public void bareStopNumber() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertNotNull(p.a.stopFollowUp("2575"));
        assertNotNull(p.a.stopFollowUp("אלפיים חמש מאות שבעים וחמש"));
        assertNull(p.a.stopFollowUp("שלום"));
        assertNull(p.a.stopFollowUp("2575 ועוד משהו"));
    }
}
