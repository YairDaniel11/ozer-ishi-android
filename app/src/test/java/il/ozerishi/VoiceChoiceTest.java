package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Arrays;

import org.junit.Test;

/** בחירה בקול מתוך הצעות ("השני", "כן", "ביטול"), ופיצול משפט עם "ואז" לכמה בקשות. */
public class VoiceChoiceTest {

    @Test
    public void yesIsFirst() {
        assertEquals(0, AssistantBase.pickIndex("כן", 3));
        assertEquals(0, AssistantBase.pickIndex("בסדר", 3));
        assertEquals(0, AssistantBase.pickIndex("סבבה", 2));
        assertEquals(0, AssistantBase.pickIndex("אוקיי", 2));
    }

    @Test
    public void ordinals() {
        assertEquals(0, AssistantBase.pickIndex("הראשון", 3));
        assertEquals(0, AssistantBase.pickIndex("אחת", 3));
        assertEquals(1, AssistantBase.pickIndex("השנייה", 3));
        assertEquals(1, AssistantBase.pickIndex("2", 3));
        assertEquals(2, AssistantBase.pickIndex("את השלישי", 3));
        assertEquals(3, AssistantBase.pickIndex("הרביעי", 4));
        assertEquals(1, AssistantBase.pickIndex("אפשרות שתיים", 3));
    }

    @Test
    public void last() {
        assertEquals(2, AssistantBase.pickIndex("האחרון", 3));
        assertEquals(0, AssistantBase.pickIndex("האחרונה", 1));
    }

    @Test
    public void outOfRangeIsReturned() {
        // הקורא בודק את הטווח ועונה "יש רק 2 אפשרויות"
        assertEquals(3, AssistantBase.pickIndex("הרביעי", 2));
    }

    @Test
    public void cancel() {
        assertEquals(AssistantBase.PICK_CANCEL, AssistantBase.pickIndex("לא", 3));
        assertEquals(AssistantBase.PICK_CANCEL, AssistantBase.pickIndex("ביטול", 3));
        assertEquals(AssistantBase.PICK_CANCEL, AssistantBase.pickIndex("עזוב", 3));
    }

    @Test
    public void otherRequestIsNotAPick() {
        assertEquals(AssistantBase.PICK_NONE, AssistantBase.pickIndex("מה השעה", 3));
        assertEquals(AssistantBase.PICK_NONE, AssistantBase.pickIndex("תדליק פנס", 3));
    }

    @Test
    public void splitTwoCommands() {
        assertEquals(Arrays.asList("תדליק פנס", "תגביר"), AssistantBase.splitSteps("תדליק פנס ואז תגביר"));
        assertEquals(Arrays.asList("תפתח את צליל", "תפעיל את השיר אדון עולם"),
                AssistantBase.splitSteps("תפתח את צליל ואחר כך תפעיל את השיר אדון עולם"));
        assertEquals(Arrays.asList("מה השעה", "מה התאריך"), AssistantBase.splitSteps("מה השעה אחר כך מה התאריך"));
    }

    @Test
    public void noSplitOnBareVav() {
        assertNull(AssistantBase.splitSteps("תדליק פנס ותגביר"));
        assertNull(AssistantBase.splitSteps("מה השעה"));
    }

    @Test
    public void noSplitWhenContent() {
        assertNull(AssistantBase.splitSteps("תזכיר לי מחר לקנות חלב ואז ללכת לדואר"));
        assertNull(AssistantBase.splitSteps("תרשום לקנות חלב ואז ביצים"));
        assertNull(AssistantBase.splitSteps("שלח הודעה למשה שאני בדרך ואז אגיע"));
        assertNull(AssistantBase.splitSteps("תגיד למשה שאני מגיע ואז נדבר"));
        assertNull(AssistantBase.splitSteps("תתקשר לבנק ואז תקיש 1"));
        assertNull(AssistantBase.splitSteps("תוסיף ליומן חתונה ואז שבע ברכות"));
    }

    @Test
    public void noSplitOnTonesOrEmpty() {
        assertNull(AssistantBase.splitSteps("הבנק ואז תקיש 1"));
        assertNull(AssistantBase.splitSteps("אחר כך תגביר"));
    }
}
