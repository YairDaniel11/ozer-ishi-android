package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.regex.Matcher;

import org.junit.Test;

/** זיהוי בקשות התחבורה (מובידוס): מספרי תחנה/קו ומוצא/יעד של מסלול. */
public class TransitTest {

    @Test public void numbers() {
        assertEquals("2186", AssistantLinks.leadingNumber("2186"));
        assertEquals("71", AssistantLinks.leadingNumber("71 לגילה"));
        assertEquals("71", AssistantLinks.leadingNumber("שבעים ואחת"));
        assertEquals("2186", AssistantLinks.leadingNumber("שתיים אחת שמונה שש"));
        assertNull(AssistantLinks.leadingNumber("הבאה"));
        assertNull(AssistantLinks.leadingNumber(""));
    }

    @Test public void routeFromTo() {
        Matcher m = AssistantLinks.ROUTE.matcher("איך מגיעים מירושלים לבני ברק");
        assertTrue(m.find());
        assertEquals("ירושלים", m.group(6));
        assertEquals("בני ברק", m.group(8));
        m = AssistantLinks.ROUTE.matcher("איך מגיעים ממאה שערים לרמות");
        assertTrue(m.find());
        assertEquals("מאה שערים", m.group(6));
        assertEquals("רמות", m.group(8));
    }

    @Test public void routeToOnly() {
        Matcher m = AssistantLinks.ROUTE.matcher("איך מגיעים למאה שערים");
        assertTrue(m.find());
        assertNull(m.group(6));
        assertEquals("מאה שערים", m.group(8));
        m = AssistantLinks.ROUTE.matcher("באיזה אוטובוס נוסעים לגילה");
        assertTrue(m.find());
        assertEquals("גילה", m.group(8));
    }

    @Test public void notRoute() {
        assertFalse(AssistantLinks.ROUTE.matcher("מה המרחק לירושלים").find());
        assertFalse(AssistantLinks.ROUTE.matcher("איך קוראים לך").find());
    }

    @Test public void splitStopNumbers() {
        assertEquals("222764", AssistantLinks.leadingNumber(AssistantLinks.joinDigits("2-2, 2, 7, 6, 4")));
        assertEquals("2656", AssistantLinks.leadingNumber(AssistantLinks.joinDigits("2-6 ו-5-6")));
        assertEquals("2186 קו 9", AssistantLinks.joinDigits("2186 קו 9"));
    }

    @Test public void dialOneLine() {
        assertEquals("031234567,12575#9#", AssistantLinks.dialForLine("031234567,12575#*#", "9"));
        assertEquals("031234567,12575#*#", AssistantLinks.dialForLine("031234567,12575#*#", "קו"));
    }

    @Test public void shorterJourneyFirst() throws Exception {
        org.json.JSONObject a = new org.json.JSONObject("{\"departure\":\"11:58\",\"arrival\":\"12:20\",\"duration_minutes\":22,\"transfers\":1}");
        org.json.JSONObject b = new org.json.JSONObject("{\"departure\":\"12:05\",\"arrival\":\"12:24\",\"duration_minutes\":19,\"transfers\":0}");
        assertTrue(AssistantLinks.journeyCost(b) < AssistantLinks.journeyCost(a));
    }

    @Test public void normalizedStopNumbers() {
        String t = AssistantBase.normalize("מה האוטובוס הקרוב, התחנה 2, 5, 7, 5");
        assertEquals("2575", AssistantLinks.leadingNumber(AssistantLinks.joinDigits(t.substring(t.indexOf("תחנה") + 5))));
        t = AssistantBase.normalize("קו תשע, קרוב תחנה, 2-6 ו-5-6");
        assertEquals("2656", AssistantLinks.leadingNumber(AssistantLinks.joinDigits(t.substring(t.indexOf("תחנה") + 5))));
    }
}
