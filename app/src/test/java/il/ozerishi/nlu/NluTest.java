// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/nlu/NluTest.kt
package il.ozerishi.nlu;

import org.junit.Test;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

/**
 * המסווג הקטן אחרי התרגום ל-Java: המודל נטען מהמשאבים, ההסתברויות זהות לאלה שחושבו באימון (parity_sample.jsonl,
 * numpy) ולאלה של קוד ה-Kotlin המקורי (GOLDEN), וחילוץ המשבצות נותן בדיוק את התשובות של קבוצות הפיתוח
 * (slots_dev.jsonl). שני קובצי הבדיקה הועתקו כמו שהם מהמאגר של efrul. ההשוואה המלאה מול ה-Kotlin (3,800 משפטים,
 * כל הכוונות) נעשתה מחוץ לאפליקציה.
 */
public class NluTest {

    private static List<Map<String, Object>> lines(String name) throws Exception {
        InputStream in = NluTest.class.getResourceAsStream(name);
        assertNotNull("missing test resource " + name, in);
        List<Map<String, Object>> out = new ArrayList<Map<String, Object>>();
        BufferedReader r = new BufferedReader(new InputStreamReader(in, "UTF-8"));
        String l;
        while ((l = r.readLine()) != null) if (!TextNorm.isBlank(l)) out.add(MiniJson.obj(MiniJson.parse(l)));
        r.close();
        return out;
    }

    @Test
    public void modelLoadsFromResources() {
        IntentModel m = Nlu.model();
        assertEquals(22, m.labels.size());
        assertTrue(m.labels.containsAll(Nlu.TRANSIT));
        assertTrue(Nlu.executeAt() >= 0.3 && Nlu.executeAt() <= 0.9);
        assertTrue(Nlu.askAt() < Nlu.executeAt());
        assertEquals(0.56, Nlu.executeAt(), 1e-12);
        assertEquals(0.2, Nlu.askAt(), 1e-12);
    }

    /** אותן הסתברויות כמו באימון (המודל המכומת, חישוב ב-numpy): ההבדל המותר - שגיאת עיגול. */
    @Test
    public void parityWithTraining() throws Exception {
        double worst = 0;
        List<Map<String, Object>> rows = lines("parity_sample.jsonl");
        assertTrue(rows.size() > 50);
        for (Map<String, Object> r : rows) {
            List<Object> want = MiniJson.arr(r.get("probs"));
            double[] got = Nlu.classify((String) r.get("text")).probs;
            assertEquals(want.size(), got.length);
            for (int i = 0; i < got.length; i++) worst = Math.max(worst, Math.abs(got[i] - MiniJson.num(want.get(i), -1)));
        }
        assertTrue("max |dp| = " + worst, worst < 1e-9);
    }

    /** תוצאות של קוד ה-Kotlin המקורי (efrul, IntentModel.predict): כוונה והסתברות. */
    private static final String[][] GOLDEN = {
            {"תעשה לי שעון שיעיר אותי עוד רבע שעה", "SET_ALARM", "0.9206296515510439"},
            {"תזכיר לי מחרתיים בעשרים לשמונה בערב לצלצל לסבתא", "SET_REMINDER", "0.963609982624051"},
            {"שלח הודעה לאמא: אני בדרך הביתה", "SEND_SMS", "0.9852768277546509"},
            {"תתקשר ל 050-1234567", "MAKE_CALL", "0.9986785093020809"},
            {"מה מזג האוויר מחרתיים בירושלים", "WEATHER_QUERY", "0.9983540723714224"},
            {"תגביר ל-70%", "SET_VOLUME", "0.9955339971850705"},
            {"טיימר שעה ורבע", "SET_TIMER", "0.9998600615347101"},
            {"שָׁלוֹם, מָה שְׁלוֹמְךָ?", "OUT_OF_SCOPE", "0.960537831918627"},
            {"תחפש בגוגל איך מכינים עוגת שוקולד", "WEB_SEARCH", "0.999513852273652"},
            {"קו 5א מתי מגיע לתחנה 2186", "GET_DEPARTURES", "0.9976608913315994"},
            {"תדליק את האור בסלון", "FLASHLIGHT", "0.983667368906355"},
            {"אחד ועוד אחד תעיר", "SET_ALARM", "0.9960723289845385"},
    };

    @Test
    public void sameAsKotlin() {
        for (String[] g : GOLDEN) {
            Prediction p = Nlu.classify(g[0]);
            assertEquals(g[0], g[1], p.intent());
            assertEquals(g[0], Double.parseDouble(g[2]), p.confidence(), 1e-9);
        }
        assertEquals("תזכיר לי מחרתיים ב 00 ל 0 בערב לצלצל לסבתא", Nlu.classify(GOLDEN[1][0]).normalized);
        assertEquals("תגביר ל 00 אחוז", Nlu.classify("תגביר ל-70%").normalized);
        assertEquals("שלום מה שלומך", Nlu.classify("שָׁלוֹם, מָה שְׁלוֹמְךָ?").normalized);
    }

    private static String norm(String v) {
        return v.trim().replaceAll("[?!.,:;]+$", "").replaceAll("\\s+", " ");
    }

    /** כמו eval_slots.py: כל משבצת בתשובה נכונה (הערך הראשי או חלופה), ואין משבצות מיותרות. */
    @Test
    public void slotsMatchDevSets() throws Exception {
        Day ref = Day.parse("2026-12-13");
        List<String> bad = new ArrayList<String>();
        List<Map<String, Object>> rows = lines("slots_dev.jsonl");
        assertTrue(rows.size() > 250);
        for (Map<String, Object> r : rows) {
            Map<String, Object> gold = MiniJson.obj(r.get("slots"));
            String text = (String) r.get("text"), intent = (String) r.get("intent");
            SlotResult got = Nlu.slots(text, intent, ref);
            Set<String> keys = new LinkedHashSet<String>(gold.keySet());
            keys.addAll(got.values.keySet());
            for (String k : keys) {
                Object g = gold.get(k);
                boolean ok = false;
                if (g != null) for (String c : got.candidates(k)) if (norm(c).equals(norm(String.valueOf(g)))) ok = true;
                if (!ok) bad.add(text + " [" + intent + "] " + k + ": want=" + g + " got=" + got.get(k));
            }
        }
        assertTrue(bad.toString(), bad.isEmpty());
    }

    @Test
    public void classifiesTypicalRequests() {
        String[][] cases = {
                {"מתי מגיע קו 71 לתחנה ברחוב יפו", "GET_DEPARTURES"},
                {"איך מגיעים באוטובוס לתחנה המרכזית", "FIND_ROUTE"},
                {"אילו תחנות יש לידי", "NEARBY_STOPS"},
                {"תעיר אותי מחר בשש וחצי", "SET_ALARM"},
                {"תזכיר לי בעוד עשר דקות לכבות את הגז", "SET_REMINDER"},
                {"תתקשר לאמא", "MAKE_CALL"},
                {"תדליק את הפנס", "FLASHLIGHT"},
        };
        for (String[] c : cases) assertEquals(c[0], c[1], Nlu.classify(c[0]).intent());
    }

    @Test
    public void slotExamples() {
        Day ref = Day.parse("2026-12-13");
        SlotResult a = Nlu.slots("תעשה לי שעון שיעיר אותי עוד רבע שעה", "SET_ALARM", ref);
        assertEquals("900", a.get("in"));
        SlotResult r = Nlu.slots("תזכיר לי ב-25 בדצמבר לקנות מתנה", "SET_REMINDER", ref);
        assertEquals("2026-12-25", r.get("date"));
        assertEquals("לקנות מתנה", r.get("task"));
        // לפני היום -> בשנה הבאה; 29 בפברואר בשנה שאין בה - אין תאריך
        assertEquals("2027-01-02", Nlu.slots("תזכיר לי ב-2 בינואר לשלם", "SET_REMINDER", ref).get("date"));
        assertNull(Nlu.slots("תזכיר לי ב-30 בפברואר לשלם", "SET_REMINDER", ref).get("date"));
        SlotResult s = Nlu.slots("שלח הודעה לאמא: אני בדרך הביתה", "SEND_SMS", ref);
        assertEquals("אמא", s.get("contact"));
        assertEquals("אני בדרך הביתה", s.get("message"));
        SlotResult t = Nlu.slots("תעיר אותי מחר בשבע", "SET_ALARM", ref);
        assertEquals("tomorrow", t.get("date"));
        assertEquals("7:00", t.get("time"));
        assertEquals("true", t.meta.get("time_ambiguous"));
        assertEquals("4500", Nlu.slots("טיימר שעה ורבע", "SET_TIMER", ref).get("duration"));
        assertEquals("70", Nlu.slots("תגביר ל-70 אחוז", "SET_VOLUME", ref).get("level"));
        assertEquals("up", Nlu.slots("תגביר ל-70%", "SET_VOLUME", ref).get("vol_dir")); // כמו במקור: "%" צמוד לא נקרא
        SlotResult w = Nlu.slots("מה מזג האוויר מחרתיים בירושלים", "WEATHER_QUERY", ref);
        assertEquals("tue", w.get("when")); // 13.12.2026 הוא יום ראשון
        assertEquals("ירושלים", w.get("place"));
    }

    @Test
    public void dayHelper() {
        assertEquals("sun", Day.parse("2026-12-13").weekdayCode());
        assertEquals("thu", Day.parse("1970-01-01").weekdayCode());
        assertEquals("2027-03-01", Day.parse("2027-02-27").plusDays(2).toString());
        assertEquals("2028-02-28", Day.parse("2027-02-28").plusYears(1).toString());
        assertEquals("2029-02-28", Day.of(2028, 2, 29).plusYears(1).toString());
        assertNull(Day.of(2027, 2, 29));
        assertTrue(Day.parse("2026-12-13").isBefore(Day.parse("2027-01-01")));
        assertFalse(Day.parse("2027-01-01").isBefore(Day.parse("2027-01-01")));
    }

    @Test
    public void trimReloads() {
        Prediction before = Nlu.classify("מה השעה");
        Nlu.trim();
        assertFalse(Nlu.loaded());
        Prediction after = Nlu.classify("מה השעה");
        assertTrue(Nlu.loaded());
        assertEquals(before.intent(), after.intent());
        assertEquals(before.confidence(), after.confidence(), 0);
    }

    @Test
    public void miniJson() {
        Map<String, Object> o = MiniJson.obj(MiniJson.parse("{\"a\": [1, 2.5, \"x\\\"y\\u05d0\"], \"b\": true, \"c\": null}"));
        List<Object> a = MiniJson.arr(o.get("a"));
        assertEquals(1.0, MiniJson.num(a.get(0), 0), 0);
        assertEquals("x\"yא", a.get(2));
        assertEquals(Boolean.TRUE, o.get("b"));
        assertTrue(o.containsKey("c"));
    }
}
