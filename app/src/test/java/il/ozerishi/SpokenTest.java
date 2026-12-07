package il.ozerishi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** פיסוק מדובר בהכתבה: "פסיק", "נקודה", "רד שורה" - גם כשהמזהה כבר הוסיף פיסוק משלו. */
public class SpokenTest {

    @Test
    public void spokenMarks() {
        assertEquals("שלום, מה שלומך?", AssistantBase.spoken("שלום פסיק מה שלומך סימן שאלה"));
    }

    @Test
    public void replacesRecognizerPunctuation() {
        // מהיומן במכשיר: יצא "מהגדר., ואז עלו למעלה,."
        assertEquals("מה הדין? שניים שקפצו יחד מהגדר, ואז עלו למעלה.",
                AssistantBase.spoken("מה הדין? שניים שקפצו יחד מהגדר. פסיק ואז עלו למעלה, נקודה"));
    }

    @Test
    public void newLine() {
        assertEquals("שורה אחת.\nשורה שתיים", AssistantBase.spoken("שורה אחת נקודה רד שורה שורה שתיים"));
    }
}
