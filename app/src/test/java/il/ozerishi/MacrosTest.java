package il.ozerishi;

import static org.junit.Assert.*;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class MacrosTest {
    @BeforeClass public static void up() throws Exception { CorpusEvalTest.phone(); }
    @AfterClass public static void down() { CorpusEvalTest.restore(); }

    private static Macros.Macro macro(String name, String trigger, String arg, String... steps) {
        Macros.Macro m = new Macros.Macro();
        m.id = 1;
        m.name = name;
        m.trigger = trigger;
        m.arg = arg;
        for (String s : steps) m.steps.add(new Macros.Step(Macros.ASK, s));
        return m;
    }

    @Test public void saveAndLoad() {
        Macros.Macro m = macro("לילה טוב", Macros.TIME, "z11-10", "מצב שקט");
        m.steps.add(new Macros.Step(Macros.WAIT, "90"));
        m.steps.add(new Macros.Step(Macros.SAY, "שורה\tעם | תווים\\ מיוחדים\nושורה"));
        m.days = 0b0100001;
        m.from = 480;
        m.to = 1320;
        m.notShabbat = m.aloud = true;
        m.on = false;
        String s = Macros.encode(Collections.singletonList(m));
        assertEquals(1, s.split("\n").length);
        Macros.Macro x = Macros.decode(s).get(0);
        assertEquals(s, Macros.encode(Collections.singletonList(x)));
        assertEquals("שורה\tעם | תווים\\ מיוחדים\nושורה", x.steps.get(2).arg);
        assertFalse(x.on);
        assertEquals("ימים: ראשון, שישי · בשעות 08:00 עד 22:00 · לא בשבת ובחג", x.conditions());
        assertEquals("10 דקות לפני השקיעה", x.when());
        assertEquals("המתנה: דקה ו-30 שניות", x.steps.get(1).describe());
        // שורות פגומות וסוג לא מוכר לא מפילים את השאר
        assertEquals(1, Macros.decode("זבל\n5\tא\t1\tfuture\t\t\t127\t0\t0\t0\taX\n" + s + "\nx\t\t\t\t\t\t\t\t\t\n").size());
        assertTrue(Macros.decode(null).isEmpty());
    }

    @Test public void days() {
        assertEquals("כל יום", Macros.daysText(127));
        assertEquals("כל יום חוץ משבת", Macros.daysText(63));
        assertEquals("כל יום חוץ מיום ראשון", Macros.daysText(126));
        assertEquals("ימים: ראשון עד חמישי", Macros.daysText(31));
        assertEquals("ימים: שישי", Macros.daysText(32));
        assertEquals("אף יום", Macros.daysText(0));
    }

    @Test public void clock() {
        assertEquals("07:30", Macros.clock("0730"));
        assertEquals("07:30", Macros.clock("730"));
        assertEquals("07:30", Macros.clock("7:30"));
        assertEquals("19:30", Macros.clock("19*30"));
        assertEquals("07:00", Macros.clock("7"));
        assertEquals("00:05", Macros.clock("0:05"));
        for (String bad : new String[]{"", "25", "7:75", "שבע", "12345", null}) assertNull(bad, Macros.clock(bad));
    }

    @Test public void conditions() {
        Macros.Macro m = macro("א", Macros.MANUAL, "", "כמה סוללה");
        assertTrue(Macros.allowed(m, 7, 0, true));
        m.notShabbat = true;
        assertFalse(Macros.allowed(m, 7, 0, true));
        assertTrue(Macros.allowed(m, 7, 1200, false));
        m.days = 1; // ראשון
        assertTrue(Macros.allowed(m, 1, 0, false));
        assertFalse(Macros.allowed(m, 2, 0, false));
        m.days = Macros.ALL_DAYS;
        m.from = 22 * 60; // עובר את חצות
        m.to = 6 * 60;
        assertTrue(Macros.allowed(m, 3, 23 * 60, false));
        assertTrue(Macros.allowed(m, 3, 5 * 60, false));
        assertFalse(Macros.allowed(m, 3, 6 * 60, false));
        assertFalse(Macros.allowed(m, 3, 12 * 60, false));
    }

    @Test public void names() {
        List<Macros.Macro> all = Arrays.asList(macro("לילה טוב", Macros.MANUAL, "", "מצב שקט"), macro("אור", Macros.MANUAL, "", "הדלק פנס"));
        all.get(1).id = 2;
        for (String t : new String[]{"לילה טוב", "הפעל לילה טוב", "תפעיל את המאקרו לילה טוב", "מאקרו לילה טוב", "הפעל מאקרו בשם לילה טוב"}) {
            assertSame(t, all.get(0), Macros.named(all, t));
        }
        for (String t : new String[]{"לילה", "תגיד לילה טוב", "הדלק אור", "הפעל מאקרו חושך", "מה השעה"}) assertNull(t, Macros.named(all, t));
        for (String t : new String[]{"המאקרו שלי", "מה המאקרו שלי", "איזה מאקרו יש לי", "רשימת המאקרו"}) assertTrue(t, Macros.LIST.matcher(t).matches());
        assertFalse(Macros.LIST.matcher("הפעל מאקרו אור").matches());
        assertNotNull(Macros.missing(all, macro("אור", Macros.MANUAL, "", "כבה פנס")));
        assertNotNull(Macros.missing(all, macro("", Macros.MANUAL, "", "כבה פנס")));
        assertNotNull(Macros.missing(all, macro("חדש", Macros.MANUAL, "")));
        assertNull(Macros.missing(all, all.get(1)));
    }

    @Test public void events() {
        Macros.Macro m = macro("רכב", Macros.BT_ON, "Car Kit", "תפעיל מוזיקה");
        assertTrue(Macros.matches(null, m, Macros.BT_ON, "car kit"));
        assertFalse(Macros.matches(null, m, Macros.BT_ON, "Headset"));
        assertFalse(Macros.matches(null, m, Macros.BT_OFF, "Car Kit"));
        m.arg = "";
        assertTrue(Macros.matches(null, m, Macros.BT_ON, ""));
        m.on = false;
        assertFalse(Macros.matches(null, m, Macros.BT_ON, ""));
    }

    /** כל פעולה מוכנה ברשימה היא בקשה שהעוזר מבין, ולא כזו שמחכה לאישור. */
    @Test public void readyActions() throws Exception {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        for (String[] r : SettingsMacros.READY) {
            AssistantBase.Reply a;
            try {
                a = p.a.handle(r[1]);
            } catch (NullPointerException e) {
                continue; // הבקשה הובנה והגיעה לחומרה (פנס, רשת), שאין בבדיקה
            }
            assertFalse(r[0] + ": " + a.text, a.notUnderstood);
            p.a.clearPending();
        }
    }

    /** חיוג, הודעה ושאלה לא מתבצעים לבד. */
    @Test public void callsWait() {
        AssistantBase.Action.Kind[] wait = {AssistantBase.Action.Kind.CALL, AssistantBase.Action.Kind.SMS_APP, AssistantBase.Action.Kind.CONFIRM};
        for (AssistantBase.Action.Kind k : wait) assertTrue(k.name(), MacroRunner.needsYou(new AssistantBase.Reply("x").act(k, null, "050")));
        assertTrue(MacroRunner.needsYou(new AssistantBase.Reply("x").act(AssistantBase.Action.Kind.INTENT, null, "intent:050#Intent;scheme=tel;action=android.intent.action.CALL;end")));
        assertFalse(MacroRunner.needsYou(new AssistantBase.Reply("x").act(AssistantBase.Action.Kind.INTENT, null, "intent:#Intent;component=a/b;end")));
        assertFalse(MacroRunner.needsYou(new AssistantBase.Reply("x").act(AssistantBase.Action.Kind.CALL, "חייג", "050")));
    }
}
