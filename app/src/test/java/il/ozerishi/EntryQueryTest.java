package il.ozerishi;

import static org.junit.Assert.*;

import org.junit.Test;

public class EntryQueryTest {
    @Test public void entryNameWithoutTheWordsAroundIt() {
        for (String s : new String[]{"מה זה ברית מילה", "חפש ברית מילה", "תחפש לי ברית מילה", "תחפש לי את הערך ברית מילה", "ערך ברית מילה", "הערך ברית מילה",
                "פתח ערך ברית מילה", "פתח את הערך של ברית מילה", "חפש בויקישיבה ברית מילה", "חפש בויקיפדיה את ברית מילה", "חפש על ברית מילה", "מידע על ברית מילה",
                "חפש באנציקלופדיה ברית מילה"}) assertEquals(s, "ברית מילה", AssistantBase.wikiQuery(s));
        assertNull(AssistantBase.wikiQuery("תתקשר לאבא"));
        assertNull(AssistantBase.wikiQuery("ערך"));
        assertEquals("ערכין", AssistantBase.wikiQuery("מה זה ערכין"));
    }
}
