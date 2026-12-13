package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;

import org.junit.Test;

/** השוואה לפי צליל (HebSound), חיפוש איש קשר לפי שם שנשמע אחרת, והצעת תיקון שמיעה. */
public class HebSoundTest {

    @Test
    public void confusableLettersSoundTheSame() {
        assertTrue(HebSound.same("טל", "תל"));          // ט/ת
        assertTrue(HebSound.same("רחל", "רכל"));        // כ/ח
        assertTrue(HebSound.same("יצחק", "יצחכ"));      // ק/כ
        assertTrue(HebSound.same("שרה", "סרא"));        // ס/ש, א/ה
        assertTrue(HebSound.same("משה", "מושה"));       // ו חסרה
        assertTrue(HebSound.same("גבריאל", "גבראל"));     // י חסרה
        assertTrue(HebSound.same("לביא", "לוויא"));       // ב/וו
        assertTrue(HebSound.same("עמי", "אמי"));        // ע/א בתחילת מילה
        assertTrue(HebSound.same("נסיעה", "נסיה"));     // ע שנבלעה
    }

    @Test
    public void differentWordsStayDifferent() {
        assertFalse(HebSound.same("דוד", "רון"));
        assertFalse(HebSound.same("רבקה", "רקה"));      // ב באמצע מילה לא נשמטת
        assertFalse(HebSound.same("שמעון", "שמואל"));
        assertFalse(HebSound.same("", ""));
        assertFalse(HebSound.near("א", "ב"));
    }

    @Test
    public void contactsMatchBySound() {
        // נשמע אותו דבר: כמעט כמו מילה זהה, ויותר משגיאת אות אחת
        int sound = Contacts.score(Contacts.norm("סרה כהן"), Contacts.norm("שרה כהן"));
        int typo = Contacts.score(Contacts.norm("שרב כהן"), Contacts.norm("שרה כהן"));
        assertTrue(sound > typo);
        assertTrue(typo > 0);
        assertTrue(Contacts.score(Contacts.norm("יצחק"), Contacts.norm("יצכק")) > 0);
        assertTrue(Contacts.score(Contacts.norm("טוהר"), Contacts.norm("תוהר")) > 0);
        assertEquals(0, Contacts.score(Contacts.norm("דוד"), Contacts.norm("שמעון")));
    }

    @Test
    public void suggestsHearingFixFromCorrection() {
        ArrayList<HearingFixes.Fix> none = new ArrayList<>();
        HearingFixes.Fix f = HearingFixes.suggest(none, "מה השאה עכשיו", "מה השעה עכשיו");
        assertNotNull(f);
        assertEquals("השאה", f.heard);
        assertEquals("השעה", f.meant);
        f = HearingFixes.suggest(none, "תפעיל מצב נסיה", "תפעיל מצב נסיעה");
        assertNotNull(f);
        assertEquals("נסיה", f.heard);
        assertEquals("נסיעה", f.meant);
    }

    @Test
    public void noSuggestionForADifferentRequest() {
        ArrayList<HearingFixes.Fix> none = new ArrayList<>();
        assertNull(HearingFixes.suggest(none, "מה השעה", "מה השעה"));
        assertNull(HearingFixes.suggest(none, "מה השעה", "תתקשר לבנק עכשיו בבקשה"));
        assertNull(HearingFixes.suggest(none, "פרשת השבוע", "זמני היום"));
        assertNull(HearingFixes.suggest(none, "את", "עד"));
        // כבר יש תיקון למה ששמעו
        ArrayList<HearingFixes.Fix> has = new ArrayList<>();
        has.add(new HearingFixes.Fix("השאה", "השעה"));
        assertNull(HearingFixes.suggest(has, "מה השאה", "מה השעה"));
        // "זה" בתוך מה ששמעו - הפקודה לא תחזור לאותו זוג
        assertNull(HearingFixes.suggest(none, "מה זה השאה", "מה השעה"));
    }

    @Test
    public void commandRoundTrip() {
        HearingFixes.Fix f = new HearingFixes.Fix("מרחק", "מחק");
        HearingFixes.Fix back = HearingFixes.parseCommand(HearingFixes.command(f));
        assertNotNull(back);
        assertEquals("מרחק", back.heard);
        assertEquals("מחק", back.meant);
    }
}
