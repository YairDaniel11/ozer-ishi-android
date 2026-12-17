package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** "העתק את התשובה": זיהוי הבקשה והטקסט שמועתק. */
public class CopyAnswerTest {

    private static boolean is(String s) { return AssistantBase.isCopyAnswer(AssistantBase.normalize(s)); }

    @Test
    public void recognized() {
        assertTrue(is("העתק"));
        assertTrue(is("העתק את התשובה"));
        assertTrue(is("תעתיק לי את זה"));
        assertTrue(is("העתק את מה שאמרת."));
        assertTrue(is("העתיקי את התשובה האחרונה"));
    }

    @Test
    public void notOtherClipboardRequests() {
        assertFalse(is("מה העתקתי"));
        assertFalse(is("מה בלוח ההעתקה"));
        assertFalse(is("העתק את המספר של אבא"));
    }

    @Test
    public void textHasTitleThenBody() {
        AssistantBase.Reply r = new AssistantBase.Reply("גוף ");
        assertEquals("גוף", AssistantBase.copyText(r));
        r.title = "כותרת";
        assertEquals("כותרת\nגוף", AssistantBase.copyText(r));
    }
}
