package il.ozerishi;

import static org.junit.Assert.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.json.JSONObject;
import org.junit.Test;

/** הלוגיקה של חיפוש באפליקציות חיצוניות (docs/assistant-app-integration.md) - בלי אנדרואיד. */
public class AppSearchTest {

    @Test public void normIgnoresFinalLettersPunctuationAndNikud() {
        assertEquals("נקודות עניינ", AppSearch.norm("נקודות-עניין"));
        assertEquals("חזונ איש", AppSearch.norm("  חֲזוֹן   אִ\"יש "));
        assertEquals("abc", AppSearch.norm("ABC?"));
        assertEquals("", AppSearch.norm(null));
    }

    @Test public void triggerNeedsTwoWordsAndPicksLongest() {
        List<String> tr = Arrays.asList("איפה יש", "איפה יש חנות", "פיצה");
        String[] m = AppSearch.matchTrigger("איפה יש חנות פיצה ברחוב חזון איש", tr);
        assertNotNull(m);
        assertEquals("איפה יש חנות", m[0]);
        assertEquals("פיצה ברחוב חזון איש", m[1]);
        assertNull(AppSearch.matchTrigger("פיצה בבני ברק", tr)); // מילה אחת לא מספיקה
        assertNull(AppSearch.matchTrigger("מה השעה", tr));
    }

    @Test public void triggerMatchesAcrossFinalLetters() {
        String[] m = AppSearch.matchTrigger("איפה יש-מאפיה קרובה", Arrays.asList("איפה יש"));
        assertNotNull(m);
        assertEquals("מאפיה קרובה", m[1]);
    }

    @Test public void askByName() {
        assertEquals("פיצה בבני ברק", AppSearch.matchName("חפש בנקודות עניין פיצה בבני ברק", "נקודות עניין"));
        assertEquals("פיצה", AppSearch.matchName("תבדוק לי ב-נקודות עניין פיצה", "נקודות עניין"));
        assertEquals("", AppSearch.matchName("חפש בנקודות עניין", "נקודות עניין"));
        assertEquals("מה פתוח", AppSearch.matchName("תשאל את נקודות עניין על מה פתוח", "נקודות עניין"));
        assertNull(AppSearch.matchName("חפש בויקיפדיה פיצה", "נקודות עניין"));
        assertNull(AppSearch.matchName("נקודות עניין", "נקודות עניין"));
    }

    @Test public void placeHints() {
        String[] h = AppSearch.hints("פיצה ברחוב חזון איש בבני ברק");
        assertNotNull(h);
        assertEquals("פיצה", h[0]);
        assertEquals("רחוב חזון איש בבני ברק", h[1]);
        h = AppSearch.hints("מאפיה ליד בית הכנסת הגדול");
        assertEquals("מאפיה", h[0]);
        assertEquals("ליד בית הכנסת הגדול", h[1]);
        h = AppSearch.hints("סופר קרוב אליי");
        assertEquals("סופר", h[0]);
        assertEquals("קרוב", h[1]);
        assertNull(AppSearch.hints("פיצה"));
    }

    @Test public void phoneRejectsSystemCodes() {
        assertEquals("031234567", AppSearch.safePhone("03-123 4567"));
        assertEquals("+97231234567", AppSearch.safePhone("+972 3 123 4567"));
        assertNull(AppSearch.safePhone("*#06#"));
        assertNull(AppSearch.safePhone("*21*0501234567#"));
        assertNull(AppSearch.safePhone("tel:123"));
        assertNull(AppSearch.safePhone(null));
    }

    @Test public void distanceAndLabel() {
        assertEquals("350 מ'", AppSearch.distance(350));
        assertEquals("1.2 ק\"מ", AppSearch.distance(1200));
        assertEquals("15 ק\"מ", AppSearch.distance(15400));
        assertNull(AppSearch.distance(-1));
        AppSearch.Hit h = new AppSearch.Hit();
        h.title = "פיצה הכיכר";
        h.subtitle = "חזון איש 12";
        h.detail = "פתוח עד 23:00";
        h.distance = 350;
        assertEquals("2. פיצה הכיכר\nחזון איש 12 · פתוח עד 23:00 · 350 מ'", AppSearch.label(2, h));
    }

    @Test public void readsAnswerAndSkipsBadResults() throws Exception {
        JSONObject o = new JSONObject("{\"handled\":true,\"confidence\":140,\"speech\":\"מצאתי שלוש\",\"total\":3,"
                + "\"next_offset\":2,\"results\":["
                + "{\"id\":\"p1\",\"title\":\"פיצה הכיכר\",\"phone\":\"*#06#\",\"lat\":32.08,\"lon\":34.83,\"distance_m\":350},"
                + "{\"title\":\"בלי מזהה\"},"
                + "{\"id\":\"p3\",\"title\":\"\u202eפיצה\u202c שלום\",\"lat\":0,\"lon\":0}]}");
        AppSearch.Answer a = new AppSearch.Answer();
        a.ok = true;
        AppSearch.readAnswer(a, o, 10);
        assertTrue(a.found());
        assertEquals(100, a.confidence);
        assertEquals(2, a.results.size());
        AppSearch.Hit h = a.results.get(0);
        assertNull(h.phone);
        assertTrue(h.hasPlace());
        assertEquals(350, h.distance);
        assertEquals("פיצה שלום", a.results.get(1).title); // תווי כיוון הוסרו
        assertFalse(a.results.get(1).hasPlace()); // 0,0 = אין מיקום
        assertEquals(2, a.nextOffset);
    }

    @Test public void limitCapsResults() throws Exception {
        StringBuilder b = new StringBuilder("{\"results\":[");
        for (int i = 0; i < 80; i++) b.append(i > 0 ? "," : "").append("{\"id\":\"").append(i).append("\",\"title\":\"t\"}");
        AppSearch.Answer a = new AppSearch.Answer();
        AppSearch.readAnswer(a, new JSONObject(b.append("]}").toString()), 200);
        assertEquals(AppSearch.MAX_RESULTS, a.results.size());
    }

    @Test public void rankPutsFoundFirst() {
        AppSearch.Answer none = answer(true, true, 90, 0);
        AppSearch.Answer low = answer(true, true, 30, 2);
        AppSearch.Answer high = answer(true, true, 80, 1);
        AppSearch.Answer failed = answer(false, false, 100, 0);
        List<AppSearch.Answer> l = new ArrayList<>(Arrays.asList(failed, none, low, high));
        AppSearch.rank(l);
        assertSame(high, l.get(0));
        assertSame(low, l.get(1));
        assertSame(none, l.get(2));
        assertSame(failed, l.get(3));
    }

    @Test public void errorsInHebrew() {
        assertEquals("נקודות עניין לא ענתה בזמן.", AppSearch.errorText("נקודות עניין", "timeout", null));
        assertEquals("צריך להוריד מפות", AppSearch.errorText("X", "not_ready", "צריך להוריד מפות"));
        assertEquals("משהו השתבש בX.", AppSearch.errorText("X", "weird", "english only"));
    }

    @Test public void searchArgsSendLocationOnlyWhenGiven() throws Exception {
        JSONObject o = AppSearch.searchArgs("איפה יש פיצה", "פיצה", "איפה יש", new String[]{"פיצה", "רחוב חזון איש"},
                Double.NaN, Double.NaN, 0, -1, 999, -5, true, 2500, "r1");
        assertFalse(o.has("lat"));
        assertEquals(AppSearch.MAX_RESULTS, o.getInt("limit"));
        assertEquals(0, o.getInt("offset"));
        assertEquals("רחוב חזון איש", o.getString("hint_where"));
        o = AppSearch.searchArgs("x", "x", null, null, 32.08, 34.83, 20, 60, 10, 0, false, 2500, "r2");
        assertEquals(32.08, o.getDouble("lat"), 1e-9);
        assertEquals(20, o.getInt("accuracy_m"));
        assertFalse(o.has("trigger"));
    }

    @Test public void appInfoRoundTrip() throws Exception {
        AppSearch.App a = new AppSearch.App();
        a.pkg = "com.example.poi";
        a.authority = "com.example.poi.ozer";
        a.readInfo(new JSONObject("{\"name\":\"נקודות עניין\",\"version\":\"2.1\",\"triggers\":[\"איפה יש\"],"
                + "\"wants_location\":true,\"has_item\":true}"));
        a.state = AppSearch.ON;
        AppSearch.App b = AppSearch.App.fromJson(a.toJson());
        assertEquals("נקודות עניין", b.name);
        assertEquals(Arrays.asList("איפה יש"), b.triggers);
        assertTrue(b.wantsLocation && b.hasItem && b.on());
        assertFalse(b.location); // מיקום - רק אחרי אישור המשתמש
        b.readInfo(new JSONObject("{\"name\":\"\"}"));
        assertEquals("נקודות עניין", b.name); // שם ריק לא מוחק
    }

    private static AppSearch.Answer answer(boolean ok, boolean handled, int conf, int hits) {
        AppSearch.Answer a = new AppSearch.Answer();
        a.ok = ok;
        a.handled = handled;
        a.confidence = conf;
        for (int i = 0; i < hits; i++) {
            AppSearch.Hit h = new AppSearch.Hit();
            h.id = "" + i;
            h.title = "t";
            a.results.add(h);
        }
        return a;
    }
}
