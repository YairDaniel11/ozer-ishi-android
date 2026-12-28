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
        assertEquals("2575", AssistantLinks.leadingNumber("אלפיים חמש מאות שבעים וחמש"));
        assertEquals("3100", AssistantLinks.leadingNumber("שלושת אלפים ומאה"));
        assertEquals("1240", AssistantLinks.leadingNumber("אלף מאתיים וארבעים"));
        assertEquals("700", AssistantLinks.leadingNumber("שבע מאות"));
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

    @Test public void splitStopNumbers() throws Exception {
        assertEquals("331849", AssistantLinks.leadingNumber(AssistantLinks.joinDigits("3-3, 1, 8, 4, 9")));
        assertEquals("4173", AssistantLinks.leadingNumber(AssistantLinks.joinDigits("4-1 ו-7-3")));
        assertEquals("5031 קו 9", AssistantLinks.joinDigits("5031 קו 9"));
        java.util.List<String> all = java.util.Arrays.asList("אגד", "דן", "דן בדרום", "קווים", "אלקטרה אפיקים");
        assertEquals("דן", AssistantLinks.saidAgency("קו 17 של דן בתחנה הרצל, יוספטל", all));
        assertEquals("דן בדרום", AssistantLinks.saidAgency("מתי קו 17 של דן בדרום", all));
        assertEquals("אלקטרה אפיקים", AssistantLinks.saidAgency("קו 17 של חברת אפיקים", all));
        assertNull(AssistantLinks.saidAgency("קו 17 בתחנה דן פגיס", all));
        assertEquals("הרצל, יוספטל", AssistantLinks.stopName("קו 17 של דן בתחנה הרצל, יוספטל"));
        assertEquals("הרצל", AssistantLinks.stopName("בתחנת הרצל קו 17 של דן"));
        assertNull(AssistantLinks.stopName("מתי קו 17 בתחנה 2186"));
        assertEquals("הרב לוי, הירקון", AssistantLinks.stopName("מתי קו 17 מגיע לתחנה הרב לוי, הירקון"));
        org.json.JSONArray stops = new org.json.JSONArray("[{\"code\":\"100\",\"name\":\"הרב לוי/הירקון\",\"lines\":[\"17\",\"3\"],\"address\":\"בני ברק\"},"
                + "{\"code\":\"101\",\"name\":\"הירקון/הרב לוי\",\"lines\":[\"170\"]},"
                + "{\"code\":\"102\",\"name\":\"הירקון\",\"line_context\":{\"line\":\"17\",\"agency_id\":\"5\",\"headsign\":\"הים\"}}]");
        assertEquals(2, AssistantLinks.stopsOf(stops, "17", null).size());
        assertEquals("100", AssistantLinks.stopsOf(stops, "17", null).get(0)[0]);
        assertEquals("להים", AssistantLinks.stopsOf(stops, "17", "5").get(1)[2]);
        assertEquals(1, AssistantLinks.stopsOf(stops, "17", "9").size());
    }

    @Test public void dialOneLine() {
        assertEquals("031234567,14193#9#", AssistantLinks.dialForLine("031234567,14193#*#", "9"));
        assertEquals("031234567,14193#*#", AssistantLinks.dialForLine("031234567,14193#*#", "קו"));
    }

    @Test public void shorterJourneyFirst() {
        // 11:58-12:20 עם החלפה, מול 12:05-12:24 ישיר: הישיר קודם
        assertTrue(AssistantLinks.journeyCost("12:05", "12:24", 19, 0) < AssistantLinks.journeyCost("11:58", "12:20", 22, 1));
        // אחרי חצות
        assertTrue(AssistantLinks.journeyCost("23:40", "23:55", 15, 0) < AssistantLinks.journeyCost("23:50", "00:10", 20, 0));
    }

    @Test public void normalizedStopNumbers() {
        String t = AssistantBase.normalize("מה האוטובוס הקרוב, התחנה 4, 1, 9, 3");
        assertEquals("4193", AssistantLinks.leadingNumber(AssistantLinks.joinDigits(t.substring(t.indexOf("תחנה") + 5))));
        t = AssistantBase.normalize("קו תשע, קרוב תחנה, 4-1 ו-7-3");
        assertEquals("4173", AssistantLinks.leadingNumber(AssistantLinks.joinDigits(t.substring(t.indexOf("תחנה") + 5))));
    }
}
