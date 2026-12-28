package il.ozerishi;

import org.junit.*;

import static org.junit.Assert.*;

/** efrul-port: whatsapp - "שלח בוואטסאפ ל..." ו"תכתוב לאבא" (בלי טקסט). */
public class WhatsAppTest {
    @BeforeClass public static void up() throws Exception { CorpusEvalTest.phone(); }
    @AfterClass public static void down() { WhatsApp.testInstalled = null; CorpusEvalTest.restore(); }
    @After public void reset() { WhatsApp.testInstalled = null; }

    static AssistantBase.Reply say(CorpusEvalTest.Phone p, String t) { return p.a.handle(t); }

    @Test public void request() {
        assertEquals("אבא שאני בדרך", WhatsApp.request(AssistantBase.normalize("שלח בוואטסאפ לאבא שאני בדרך")));
        assertNotNull(WhatsApp.request(AssistantBase.normalize("תשלח לדני בוואטסאפ שיתקשר")));
        assertNotNull(WhatsApp.request(AssistantBase.normalize("תכתוב בווצאפ לרחל שאני מגיע")));
        assertNull(WhatsApp.request(AssistantBase.normalize("שלח הודעה לאמא שאני בדרך")));
        assertNull(WhatsApp.request(AssistantBase.normalize("פתח וואטסאפ")));
    }

    @Test public void numbers() {
        assertEquals("972501111111", WhatsApp.intl("050-1111111"));
        assertEquals("972541112222", WhatsApp.intl("+972 54-111-2222"));
        assertNull(WhatsApp.intl("123"));
        String u = WhatsApp.url("972501111111", "אני בדרך");
        assertTrue(u, u.startsWith("https://api.whatsapp.com/send?phone=972501111111&text="));
        assertFalse(u, u.contains("+"));
    }

    @Test public void installedAsksAndOpens() {
        WhatsApp.testInstalled = "com.whatsapp";
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = say(p, "שלח בוואטסאפ לאמא שאני בדרך");
        assertEquals("לשלוח בוואטסאפ לאמא?", r.title);
        AssistantBase.Reply ok = p.a.confirm();
        assertTrue(ok.text, ok.text.startsWith("פותח את וואטסאפ"));
        assertEquals(AssistantBase.Action.Kind.INTENT, ok.actions.get(0).kind);
    }

    @Test public void notInstalledOffersSms() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = say(p, "תשלח וואטסאפ לאבא שאני מאחר");
        assertTrue(r.title, r.title.contains("וואטסאפ לא מותקן") && r.title.contains("SMS"));
        assertEquals("בוטל.", say(p, "לא").text);
    }

    @Test public void writeToContact() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = say(p, "תכתוב לאמא שאני מאחר");
        assertEquals("לשלוח לאמא?", r.title);
        say(p, "לא");
        r = say(p, "תכתוב לאבא");
        assertTrue(r.text, r.text.startsWith("מה לכתוב לאבא?"));
        // פתקים לא נפגעים
        r = say(p, "תכתוב לי שצריך לקנות חלב");
        assertFalse(r.title + r.text, (r.title + r.text).contains("לשלוח"));
    }
}
