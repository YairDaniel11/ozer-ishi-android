package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** "פקודות שלי": שמירה, השוואת שמות והתאמה לבקשה (Commands - בלי Context). */
public class CommandsTest {

    private static Commands.Cmd cmd(long id, int type, String target, int flags, String... names) {
        Commands.Cmd c = new Commands.Cmd();
        c.id = id;
        c.type = type;
        c.target = target;
        c.label = target;
        c.flags = flags;
        c.names.addAll(Arrays.asList(names));
        return c;
    }

    private static List<Commands.Cmd> sample() {
        List<Commands.Cmd> l = new ArrayList<>();
        l.add(cmd(1, Commands.APP, "com.whatsapp/com.whatsapp.Main", 0, "וואטסאפ", "ווטסאפ"));
        l.add(cmd(2, Commands.MACRO, "אור", Commands.REST, "אור"));
        l.add(cmd(3, Commands.MACRO, "אור בסלון", 0, "אור בסלון"));
        l.add(cmd(4, Commands.REQUEST, "מה הדף היומי", 0, "שיעור"));
        l.add(cmd(5, Commands.SHORTCUT, "intent:#Intent;action=x;end", 0, "מצב נסיעה"));
        return l;
    }

    @Test
    public void formatAndParseRoundTrip() {
        List<Commands.Cmd> l = new ArrayList<>();
        l.add(cmd(7, Commands.REQUEST, "שלח הודעה\tלאמא\nעם|קו ו\\לוכסן", Commands.REST | Commands.REPLY, "א|ב", "שם\tשני"));
        List<Commands.Cmd> back = Commands.parse(Commands.format(l));
        assertEquals(1, back.size());
        Commands.Cmd c = back.get(0);
        assertEquals(7, c.id);
        assertEquals(Commands.REQUEST, c.type);
        assertTrue(c.rest());
        assertTrue(c.reply());
        assertEquals("שלח הודעה\tלאמא\nעם|קו ו\\לוכסן", c.target);
        assertEquals(Arrays.asList("א|ב", "שם\tשני"), c.names);
    }

    @Test
    public void parseSkipsBrokenLines() {
        String s = "x\t0\t0\tשם\tתווית\tיעד\n"       // id לא מספר
                + "1\t9\t0\tשם\tתווית\tיעד\n"            // סוג לא קיים
                + "2\t0\t0\tשם\tתווית\t\n"               // בלי יעד
                + "3\t0\t0\t\tתווית\tיעד\n";            // בלי שמות - תקין
        List<Commands.Cmd> l = Commands.parse(s);
        assertEquals(1, l.size());
        assertEquals(3, l.get(0).id);
        assertTrue(l.get(0).names.isEmpty());
        assertEquals("תווית", l.get(0).name());
    }

    @Test
    public void keyIgnoresNikudQuotesAndFinalLetters() {
        assertEquals(Commands.key("שלום"), Commands.key("שָׁלוֹם"));
        assertEquals(Commands.key("רמבם"), Commands.key("רמב\"ם"));
        assertEquals(Commands.key("אור בסלון"), Commands.key("  אור,  בסלון! "));
        assertEquals(Commands.key("WhatsApp"), Commands.key("whatsapp"));
    }

    @Test
    public void exactName() {
        Commands.Match m = Commands.find(sample(), "וואטסאפ", false);
        assertNotNull(m);
        assertEquals(1, m.cmd.id);
        assertEquals("", m.rest);
        assertEquals(1, Commands.find(sample(), "ווטסאפ", false).cmd.id);
        assertEquals(4, Commands.find(sample(), "שיעור", false).cmd.id);
    }

    @Test
    public void nameAfterVerb() {
        assertEquals(1, Commands.find(sample(), "תפתח את וואטסאפ", false).cmd.id);
        assertEquals(1, Commands.find(sample(), "תפתח לי את הוואטסאפ", false).cmd.id);
        assertEquals(5, Commands.find(sample(), "הפעל מצב נסיעה", false).cmd.id);
        assertEquals(5, Commands.find(sample(), "תפעיל את הפקודה מצב נסיעה", false).cmd.id);
        assertEquals(3, Commands.find(sample(), "תפעיל את המאקרו אור בסלון", false).cmd.id);
    }

    @Test
    public void longerNameWins() {
        assertEquals(3, Commands.find(sample(), "אור בסלון", false).cmd.id);
        Commands.Match m = Commands.find(sample(), "אור במטבח", false);
        assertEquals(2, m.cmd.id);
        assertEquals("במטבח", m.rest);
    }

    @Test
    public void restKeepsTheOriginalWords() {
        Commands.Match m = Commands.find(sample(), "הפעל אור חזק מאוד ליד הספה", false);
        assertNotNull(m);
        assertEquals(2, m.cmd.id);
        assertEquals("חזק מאוד ליד הספה", m.rest);
    }

    @Test
    public void extraWordsWithoutRestDoNotMatch() {
        assertNull(Commands.find(sample(), "וואטסאפ של אמא", false));
        assertNull(Commands.find(sample(), "מה זה וואטסאפ", false));
        assertNull(Commands.find(sample(), "שיעור תורה", false));
        // "כבה" הוא לא פועל של הפעלה - "כבה אור בסלון" לא מדליק את האור
        assertNull(Commands.find(sample(), "כבה אור בסלון", false));
    }

    @Test
    public void glueLOnlyAfterEnterVerbs() {
        List<Commands.Cmd> l = new ArrayList<>();
        l.add(cmd(1, Commands.APP, "a/b", 0, "בנק"));
        l.add(cmd(2, Commands.REQUEST, "x", 0, "חם"));
        assertEquals(1, Commands.find(l, "תיכנס לבנק", false).cmd.id);
        assertNull(Commands.find(l, "תעשה לחם", false));
    }

    @Test
    public void fuzzyOnlyWhenAsked() {
        assertNull(Commands.find(sample(), "מצב נסיה", false));
        Commands.Match m = Commands.find(sample(), "מצב נסיה", true);
        assertNotNull(m);
        assertEquals(5, m.cmd.id);
        // שתי שגיאות - לא
        assertNull(Commands.find(sample(), "מצר נסירה", true));
        // שם קצר (פחות מ-4 אותיות) - בלי התאמה מקורבת
        assertNull(Commands.find(sample(), "אוד", true));
    }

    @Test
    public void fuzzyBySound() {
        // ב/ו ו-ע שנשמטה: שגיאה אחת לפי הצליל, ואחת שנשמעת אותו דבר
        Commands.Match m = Commands.find(sample(), "מצו נסיה", true);
        assertNotNull(m);
        assertEquals(5, m.cmd.id);
        // ט/ת, ס/ש וא/ע: נשמע אותו דבר - לא נחשב שגיאה
        assertNotNull(Commands.find(sample(), "וואתשאפ", true));
        assertNull(Commands.find(sample(), "וואתשאפ", false));
    }

    @Test
    public void within1() {
        assertTrue(Commands.within1("נסיעה", "נסיה"));
        assertTrue(Commands.within1("אבג", "אבד"));
        assertTrue(Commands.within1("אבג", "אבגד"));
        assertFalse(Commands.within1("אבג", "אגבד"));
        assertFalse(Commands.within1("אב", "אבגד"));
    }

    @Test
    public void nameProblems() {
        List<Commands.Cmd> l = sample();
        assertNull(Commands.nameProblem(l, null, "תאורה"));
        assertNotNull(Commands.nameProblem(l, null, "א"));
        assertNotNull(Commands.nameProblem(l, null, "עזרה"));
        assertNotNull(Commands.nameProblem(l, null, "כן"));
        assertNotNull(Commands.nameProblem(l, null, "וואטסאפ"));
        assertNotNull(Commands.nameProblem(l, null, "וַואטסאפ"));
        assertNotNull(Commands.nameProblem(l, null, "מילה מילה מילה מילה מילה מילה מילה"));
        // לפקודה עצמה - הודעה אחרת, אבל עדיין לא מותר
        assertNotNull(Commands.nameProblem(l, l.get(0), "וואטסאפ"));
    }

    @Test
    public void emergencyPhrasesAreNeverNames() {
        // כל הביטויים ש-Assistant מזהה כחירום - גם במצב מתן שם הם לא נשמרים כשם
        for (String s : new String[]{"חירום", "מצב חירום", "עזרה דחופה", "הצילו", "קריאת חירום", "שיחת חירום",
                "אני צריך עזרה דחופה", "אני צריכה עזרה דחופה", "תעזור לי דחוף", "עזרה מהר"}) {
            assertTrue(s, Commands.reserved(s));
        }
        assertFalse(Commands.reserved("רדיו"));
        assertFalse(Commands.reserved("עזרה בבית"));
        assertFalse(Commands.reserved("הצילום"));
    }

    @Test
    public void nameRequestPicksAnIdentifyingPhrase() {
        List<Commands.Cmd> l = sample();
        assertEquals("הוסף שם לפקודה וואטסאפ", Commands.nameRequest(l, l.get(0)));
        Commands.Cmd unnamedNewest = cmd(9, Commands.APP, "a/b", 0);
        Commands.Cmd unnamedOld = cmd(0, Commands.APP, "c/d", 0);
        l.add(unnamedNewest);
        l.add(unnamedOld);
        assertEquals("תן שם לפקודה החדשה", Commands.nameRequest(l, unnamedNewest));
        assertEquals("הוסף שם לפקודה c/d", Commands.nameRequest(l, unnamedOld));
    }

    @Test
    public void byNameFindsByNameLabelOrGluedLetter() {
        List<Commands.Cmd> l = sample();
        assertEquals(4, Commands.byName(l, "שיעור").id);
        assertEquals(4, Commands.byName(l, "מה הדף היומי").id);
        assertEquals(1, Commands.byName(l, "לוואטסאפ").id);
        assertNull(Commands.byName(l, "משהו אחר"));
    }

    @Test
    public void newestAndById() {
        List<Commands.Cmd> l = sample();
        assertEquals(5, Commands.newest(l).id);
        assertEquals(3, Commands.byId(l, 3).id);
        assertNull(Commands.byId(l, 99));
        assertNull(Commands.newest(new ArrayList<Commands.Cmd>()));
    }

    @Test
    public void component() {
        assertEquals("com.a", Commands.component("com.a/com.a.Main")[0]);
        assertEquals("com.a.Main", Commands.component("com.a/com.a.Main")[1]);
        assertNull(Commands.component("com.a"));
        assertNull(Commands.component("/x"));
        assertNull(Commands.component("x/"));
    }
}
