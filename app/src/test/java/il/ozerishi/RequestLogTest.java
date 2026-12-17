package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;

import org.junit.Test;

/** היסטוריית בקשות: פענוח שורות, חיפוש, וזיהוי הבקשה "היסטוריה". */
public class RequestLogTest {

    private static List<RequestLog.Item> items(String... t) {
        List<RequestLog.Item> l = new ArrayList<>();
        for (int i = 0; i < t.length; i++) l.add(new RequestLog.Item(i, t[i]));
        return l;
    }

    @Test
    public void parse() {
        RequestLog.Item i = RequestLog.parse("1797400000000\tמה השעה");
        assertEquals("מה השעה", i.text);
        assertNull(RequestLog.parse("שורה בלי זמן"));
        assertNull(RequestLog.parse("abc\tטקסט"));
    }

    @Test
    public void searchNewestFirstWithoutDuplicates() {
        List<RequestLog.Item> l = items("מתי האוטובוס בתחנה 2186", "מה השעה", "קו 71 לבני ברק", "מתי האוטובוס בתחנה 2186", "מה השעה");
        assertEquals(Arrays.asList("מה השעה", "מתי האוטובוס בתחנה 2186", "קו 71 לבני ברק"),
                RequestLog.search(l, "", 8, null));
        assertEquals(Arrays.asList("מתי האוטובוס בתחנה 2186"), RequestLog.search(l, "אוטובוס", 8, null));
        assertEquals(Arrays.asList("קו 71 לבני ברק"), RequestLog.search(l, "בני ברק", 8, null));
        assertTrue(RequestLog.search(l, "שקיעה", 8, null).isEmpty());
        assertEquals(1, RequestLog.search(l, "", 1, null).size());
        assertEquals(Arrays.asList("מתי האוטובוס בתחנה 2186", "קו 71 לבני ברק"),
                RequestLog.search(l, "", 8, Collections.singleton("מה השעה")));
    }

    @Test
    public void trimmedKeepsTheNewest() {
        assertEquals(Arrays.asList("c", "d"), RequestLog.trimmed(Arrays.asList("a", "b", "c", "d"), 2));
    }

    private static String query(String s) {
        Matcher m = AssistantPhone.HISTORY.matcher(AssistantBase.normalize(s));
        if (!m.matches()) return null;
        String q = m.group(m.groupCount());
        return q == null ? "" : q.trim();
    }

    @Test
    public void historyRequests() {
        assertEquals("", query("היסטוריה"));
        assertEquals("", query("הראה לי את ההיסטוריה"));
        assertEquals("", query("מה ביקשתי"));
        assertEquals("אוטובוס", query("חפש בהיסטוריה אוטובוס"));
        assertEquals("השקיעה", query("מה שאלתי על השקיעה"));
        assertNull(query("נקה את ההיסטוריה"));
        assertFalse(AssistantPhone.HISTORY.matcher("מה השעה").matches());
    }
}
