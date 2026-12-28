package il.ozerishi;

import org.junit.*;

import static org.junit.Assert.*;

/** efrul-port: understanding - פנייה ברבים, "אפשר ל...", מחשבון (שורש, חזקה, שבר). */
public class UnderstandingTest {
    @Test public void politeForms() {
        assertEquals("תתקשר לאמא", AssistantBase.polite("תתקשרו לאמא"));
        assertEquals("תוסיף חלב לקניות", AssistantBase.polite("אפשר בבקשה להוסיף חלב לקניות"));
        assertEquals("תציג לי את ההודעות", AssistantBase.polite("אפשר להציג לי את ההודעות"));
        assertEquals("אפשר לדעת מה השעה", AssistantBase.polite("אפשר לדעת מה השעה"));
        assertEquals("תזכיר לי לקנות חלב", AssistantBase.polite("תזכיר לי לקנות חלב"));
    }

    @Test public void calc() {
        assertEquals(12, Calc.eval("השורש של 144").value, 1e-9);
        assertEquals(1024, Calc.eval("2 בחזקת 10").value, 1e-9);
        assertEquals(49, Calc.eval("שבע בריבוע").value, 1e-9);
        assertEquals(45, Calc.eval("חצי מ-90").value, 1e-9);
        assertEquals(200, Calc.eval("שליש של 600").value, 1e-9);
        assertEquals(20, Calc.eval("רבע מ 80").value, 1e-9);
        assertNull(Calc.eval("שורש של הבעיה"));
    }
}
