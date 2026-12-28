package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Calendar;
import java.util.List;
import java.util.regex.Matcher;

import org.junit.Test;

import il.ozerishi.nlu.Day;
import il.ozerishi.nlu.Nlu;
import il.ozerishi.nlu.NluFallback;
import il.ozerishi.nlu.NluFallback.Decision;
import il.ozerishi.nlu.SlotResult;

/**
 * הגיבוי של המסווג הקטן: מדיניות הביצוע/ההצעה, ההפך והמשפט הרעוע (כמו NluFallbackTest של efrul), והניסוח הקנוני -
 * שהכללים שלנו (HebNum.parseWhen, הטיימר, transit) באמת מבינים אותו. "היום": יום רביעי 9.12.2026.
 */
public class NluFallbackTest {
    private static final Day TODAY = Day.of(2026, 12, 9);

    private static SlotResult slots(String... kv) {
        SlotResult r = new SlotResult();
        for (int i = 0; i + 1 < kv.length; i += 2) r.set(kv[i], kv[i + 1]);
        return r;
    }

    private static String canon(String intent, String... kv) {
        return NluFallback.canonical(intent, slots(kv), TODAY);
    }

    // ---------------------------------------------------------------- מדיניות

    @Test
    public void sureThresholds() {
        assertTrue(NluFallback.sureAt("FLASHLIGHT") > 1.0); // פנס - אף פעם לא לבד
        assertEquals(0.95, NluFallback.sureAt("SET_ALARM"), 1e-9);
        assertEquals(0.95, NluFallback.sureAt("OPEN_APP"), 1e-9);
        assertEquals(0.95, NluFallback.sureAt("WEATHER_QUERY"), 1e-9);
        assertEquals(0.95, NluFallback.sureAt("GET_DEPARTURES"), 1e-9);
        assertEquals(0.9, NluFallback.sureAt("GET_TIME_DATE"), 1e-9);
        assertEquals(0.9, NluFallback.sureAt("BATTERY_STATUS"), 1e-9);
        assertEquals(Nlu.executeAt(), NluFallback.sureAt("MAKE_CALL"), 1e-9); // הכלל שואל לפני החיוג
        assertEquals(Nlu.executeAt(), NluFallback.sureAt("SEND_SMS"), 1e-9);
        assertEquals(0.56, Nlu.executeAt(), 1e-9);
        assertEquals(0.2, Nlu.askAt(), 1e-9);
    }

    private static Decision decide(String t) {
        Decision d = NluFallback.decide(t, TODAY);
        System.out.println(t + " -> " + d);
        return d;
    }

    @Test
    public void paraphrasesRunInOurPhrasing() {
        Decision d = decide("שים לי תזכורת לעוד עשר דקות להוציא את הכביסה");
        assertEquals(Decision.RUN, d.kind);
        assertEquals("תזכיר לי בעוד 10 דקות להוציא את הכביסה", d.canon);

        d = decide("אני צריך שתעיר אותי בעוד חצי שעה");
        assertEquals(Decision.RUN, d.kind);
        assertEquals("תעיר אותי בעוד 30 דקות", d.canon);

        d = decide("תכין לי טיימר של רבע שעה");
        assertEquals(Decision.RUN, d.kind);
        assertEquals("טיימר ל-15 דקות", d.canon);

        d = decide("אני רוצה לדבר עם משה בטלפון"); // 0.84: שיחה - מהסף הרגיל
        assertEquals(Decision.RUN, d.kind);
        assertEquals("תתקשר למשה", d.canon);

        d = decide("כמה אחוז נשאר לי בבטריה");
        assertEquals(Decision.RUN, d.kind);
        assertEquals("מצב הסוללה", d.canon);

        d = decide("איך אני מגיע מרמות לגילה");
        assertEquals(Decision.RUN, d.kind);
        assertEquals("איך מגיעים מרמות לגילה", d.canon);

        d = decide("מתי מגיע קו 71 לתחנה 2186");
        assertEquals(Decision.RUN, d.kind);
        assertEquals("מתי קו 71 בתחנה 2186", d.canon);

        d = decide("איך יהיה מזג האוויר מחר בתל אביב");
        assertEquals(Decision.RUN, d.kind);
        assertEquals("מזג אוויר", d.canon);
    }

    @Test
    public void belowSureIsOnlyOffered() {
        Decision d = decide("תדליק את האור בסלון"); // 0.98 - אבל פנס לא מבצעים מהמסווג
        assertEquals(Decision.OFFER, d.kind);
        assertEquals("הדלק פנס", d.canon);

        d = decide("תעשה לי שעון שיעיר אותי עוד רבע שעה"); // 0.92 < 0.95
        assertEquals(Decision.OFFER, d.kind);
        assertEquals("תעיר אותי בעוד 15 דקות", d.canon);

        d = decide("אחד ועוד אחד תעיר"); // חשבון עם מילה של שעון: בטוח, אבל רעוע
        assertEquals(Decision.OFFER, d.kind);

        d = decide("ירושלים"); // 0.8 מזג אוויר - רק הצעה, ו-NluHook מציע רק אם אין ערך באנציקלופדיה
        assertEquals(Decision.OFFER, d.kind);

        d = decide("בא לי לדבר עם משה"); // מתחת לסף הביצוע - רק ב"לא הבנתי"
        assertEquals(Decision.NONE, d.kind);
        List<String> s = NluFallback.suggestions("בא לי לדבר עם משה", TODAY, 2);
        assertTrue(s.toString(), s.contains("תתקשר למשה"));
    }

    @Test
    public void nothingWhenOurRulesWouldLoseSomething() {
        assertEquals(Decision.NONE, decide("אל תעיר אותי מחר בבוקר").kind);
        assertEquals(Decision.NONE, decide("תכבה את הטיימר").kind);
        assertEquals(Decision.NONE, decide("תשים טיימר לשלושים שניות").kind); // שניות - הטיימר שלנו לא יודע
        assertEquals(Decision.NONE, decide("תזכיר לי כל יום חמישי להשקות את העציצים").kind); // יום בשבוע
        assertEquals(Decision.NONE, NluFallback.decide("", TODAY).kind);
        assertTrue(NluFallback.suggestions("   ", TODAY, 2).isEmpty());
    }

    @Test
    public void oppositeIsNeverGuessed() {
        assertTrue(NluFallback.opposite("אל תעיר אותי מחר", "SET_ALARM"));
        assertTrue(NluFallback.opposite("תבטל את השעון של מחר", "SET_ALARM"));
        assertTrue(NluFallback.opposite("תשלח מייל למשה", "SEND_SMS"));
        assertFalse(NluFallback.opposite("אל תיתן לי לשכוח את הפגישה", "SET_REMINDER"));
        assertFalse(NluFallback.opposite("תזכיר לי לבטל את המנוי", "SET_REMINDER"));
        assertFalse(NluFallback.opposite("תעיר אותי בשבע", "SET_ALARM"));
        assertTrue(NluFallback.opposite("תנמיך את האש", "SET_VOLUME"));
        assertFalse(NluFallback.opposite("תנמיך את המוזיקה", "SET_VOLUME"));
        assertTrue(NluFallback.opposite("תשלח חבילה לאמא", "SEND_SMS"));
        assertTrue(NluFallback.opposite("שלח פקס למשרד", "SEND_SMS"));
        assertFalse(NluFallback.opposite("תשלח הודעה לאמא", "SEND_SMS"));
    }

    @Test
    public void shakyClockSentences() {
        assertTrue(NluFallback.shaky("שלוש ועוד ארבע תעיר", "SET_ALARM", ""));
        assertTrue(NluFallback.shaky("5 כפול 6 טיימר", "SET_TIMER", ""));
        assertFalse(NluFallback.shaky("תעיר אותי בשלוש", "SET_ALARM", ""));
        assertFalse(NluFallback.shaky("שלוש ועוד ארבע", "GET_TIME_DATE", ""));
        assertTrue(NluFallback.shaky("כל יום חמישי תזכיר לי להשקות", "SET_REMINDER", "תזכיר לי ביום חמישי להשקות"));
        assertFalse(NluFallback.shaky("כל יום חמישי תזכיר לי להשקות", "SET_REMINDER", "תזכיר לי כל יום חמישי להשקות"));
        assertTrue(NluFallback.shaky("שעה לפני שבת תזכיר לי להשקות", "SET_REMINDER", "תזכיר לי להשקות"));
    }

    // ---------------------------------------------------------------- הניסוח

    @Test
    public void canonicalPhrasing() {
        assertEquals("תעיר אותי ב-7:00 בבוקר", canon("SET_ALARM", "time", "7:00"));
        SlotResult amb = slots("time", "7:00");
        amb.meta.put("time_ambiguous", "true");
        assertEquals("תעיר אותי ב-7:00", NluFallback.canonical("SET_ALARM", amb, TODAY));
        assertEquals("תעיר אותי מחר ב-0:30 בלילה", canon("SET_ALARM", "time", "0:30", "date", "tomorrow"));
        assertEquals("תעיר אותי מחר ב-12:00 בצהריים", canon("SET_ALARM", "time", "12:00", "date", "2026-12-10"));
        assertEquals("תעיר אותי ב-19:30", canon("SET_ALARM", "time", "19:30", "date", "today"));
        assertNull(canon("SET_ALARM", "time", "7:00", "date", "tue")); // parseWhen שלנו לא מכיר ימים בשבוע
        assertNull(canon("SET_ALARM", "time", "7:00", "date", "day_after"));
        assertEquals("תעיר אותי בעוד דקה", canon("SET_ALARM", "in", "60"));
        assertEquals("טיימר ל-90 דקות", canon("SET_TIMER", "duration", "5400"));
        assertEquals("טיימר לדקה", canon("SET_TIMER", "duration", "60"));
        assertNull(canon("SET_TIMER", "duration", "45"));
        assertEquals("תזכיר לי בעוד 10 דקות לצאת", canon("SET_REMINDER", "in", "600", "task", "לצאת"));
        assertEquals("תזכיר לי מחר ב-9:00 בבוקר להתקשר לרופא", canon("SET_REMINDER", "time", "9:00", "date", "tomorrow", "task", "להתקשר לרופא"));
        assertEquals("תזכיר לי מחר לשלם חשבון", canon("SET_REMINDER", "date", "tomorrow", "task", "לשלם חשבון"));
        assertNull(canon("SET_REMINDER", "task", "לקנות חלב")); // בלי זמן הכלל רק שואל "מתי?"
        assertEquals("תתקשר למשה", canon("MAKE_CALL", "contact", "משה"));
        assertEquals("תתקשר ל0501234567", canon("MAKE_CALL", "phone", "0501234567"));
        assertNull(canon("MAKE_CALL", "contact", "@CONTEXT"));
        assertEquals("שלח הודעה למשה אני מאחר", canon("SEND_SMS", "contact", "משה", "message", "אני מאחר"));
        assertEquals("שלח הודעה ל-0501234567 אני בדרך", canon("SEND_SMS", "phone", "0501234567", "message", "אני בדרך"));
        assertEquals("מה השעה", canon("GET_TIME_DATE"));
        assertEquals("מה התאריך", canon("GET_TIME_DATE", "what", "weekday"));
        assertEquals("מה התאריך העברי", canon("GET_TIME_DATE", "what", "hebrew_date"));
        assertEquals("כבה פנס", canon("FLASHLIGHT", "state", "off"));
        assertEquals("הדלק פנס", canon("FLASHLIGHT"));
        assertEquals("הנמך את הקול", canon("SET_VOLUME", "vol_dir", "down"));
        assertEquals("מצב רטט", canon("SET_VOLUME", "vol_dir", "vibrate"));
        assertNull(canon("SET_VOLUME", "vol_dir", "set", "level", "30")); // אין לנו כלל לאחוזים
        assertNull(canon("SET_VOLUME"));
        assertEquals("הגדרות WiFi", canon("TOGGLE_WIFI", "state", "on"));
        assertEquals("פתח את וואטסאפ", canon("OPEN_APP", "app", "whatsapp"));
        assertEquals("פתח את הבנק", canon("OPEN_APP", "app", "הבנק"));
        assertNull(canon("OUT_OF_SCOPE"));
        assertNull(canon("WEB_SEARCH", "query", "משהו"));
    }

    @Test
    public void transitPhrasing() {
        assertEquals("מתי האוטובוס בתחנה 21456", canon("GET_DEPARTURES", "stop_code", "21456"));
        assertEquals("מתי קו 71", canon("GET_DEPARTURES", "line", "71"));
        assertNull(canon("GET_DEPARTURES", "line", "48", "stop", "רחוב יפו")); // תחנה בשם - אין לנו
        assertNull(canon("GET_DEPARTURES", "line", "5א"));
        assertNull(canon("GET_DEPARTURES", "stop_code", "2186", "time", "08:00"));
        assertEquals("לאן נוסע קו 18", canon("LINE_INFO", "line", "18"));
        assertEquals("תחנה 2186", canon("SEARCH_STOP", "stop_code", "2186"));
        assertEquals("איך מגיעים מתל אביב לבית שמש", canon("FIND_ROUTE", "from", "תל אביב", "to", "בית שמש"));
        assertEquals("איך מגיעים לשערי צדק", canon("FIND_ROUTE", "from", "@HERE", "to", "שערי צדק"));
        assertNull(canon("FIND_ROUTE", "to", "@HOME"));
        assertNull(canon("FIND_ROUTE", "to", "שערי צדק", "time", "9:00", "arrive_by", "true"));
        assertNull(canon("NEARBY_STOPS"));

        // מה ש-transit() שלנו קורא מהניסוחים האלה
        Matcher m = AssistantLinks.ROUTE.matcher("איך מגיעים מתל אביב לבית שמש");
        assertTrue(m.find());
        assertEquals("תל אביב", m.group(6));
        assertEquals("בית שמש", m.group(8).trim());
        m = AssistantLinks.ROUTE.matcher("איך מגיעים לשערי צדק");
        assertTrue(m.find());
        assertNull(m.group(6));
        assertEquals("שערי צדק", m.group(8).trim());
        assertEquals("2186", AssistantLinks.leadingNumber("2186"));
        assertEquals("71", AssistantLinks.leadingNumber("71 בתחנה 2186"));
    }

    // ---------------------------------------------------------------- הכללים שלנו מבינים את הניסוח

    private static Calendar at(int y, int m, int d, int h, int min) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(y, m - 1, d, h, min, 0);
        return c;
    }

    /** כמו alarm(): אחרי "תעיר אותי" הביטוי הרגולרי בולע "ב-" אחד, ואז parseWhen (ואם לא - עם "ב " לפני). */
    private static HebNum.When alarmWhen(String canon, Calendar now) {
        String rest = canon.substring("תעיר אותי ".length()).replaceFirst("^(ל|ב-|ל-)", "").trim();
        HebNum.When w = HebNum.parseWhen(rest, now, true);
        if (w == null) w = HebNum.parseWhen("ב " + rest, now, true);
        return w;
    }

    private static void assertAt(Calendar exp, HebNum.When w) {
        assertNotNull(w);
        assertEquals(exp.get(Calendar.DAY_OF_MONTH), w.at.get(Calendar.DAY_OF_MONTH));
        assertEquals(exp.get(Calendar.HOUR_OF_DAY), w.at.get(Calendar.HOUR_OF_DAY));
        assertEquals(exp.get(Calendar.MINUTE), w.at.get(Calendar.MINUTE));
    }

    @Test
    public void ourRulesReadTheClockPhrasing() {
        Calendar now = at(2026, 12, 9, 10, 0);
        assertAt(at(2026, 12, 10, 7, 0), alarmWhen(canon("SET_ALARM", "time", "7:00"), now));
        SlotResult amb = slots("time", "7:00");
        amb.meta.put("time_ambiguous", "true");
        assertAt(at(2026, 12, 9, 19, 0), alarmWhen(NluFallback.canonical("SET_ALARM", amb, TODAY), now));
        assertAt(at(2026, 12, 10, 0, 30), alarmWhen(canon("SET_ALARM", "time", "0:30", "date", "tomorrow"), now));
        assertAt(at(2026, 12, 9, 12, 0), alarmWhen(canon("SET_ALARM", "time", "12:00"), now));
        assertAt(at(2026, 12, 9, 19, 30), alarmWhen(canon("SET_ALARM", "time", "19:30"), now));
        assertAt(at(2026, 12, 10, 7, 0), alarmWhen(canon("SET_ALARM", "time", "7:00", "date", "tomorrow"), now));
        assertAt(at(2026, 12, 9, 10, 15), alarmWhen(canon("SET_ALARM", "in", "900"), now));
        assertAt(at(2026, 12, 9, 10, 1), alarmWhen(canon("SET_ALARM", "in", "60"), now));
        assertAt(at(2026, 12, 9, 11, 30), alarmWhen(canon("SET_ALARM", "in", "5400"), now));

        // תזכורת: remind() קורא parseWhen על מה שאחרי "תזכיר לי"
        HebNum.When w = HebNum.parseWhen(canon("SET_REMINDER", "in", "600", "task", "לצאת").substring("תזכיר לי ".length()), now);
        assertAt(at(2026, 12, 9, 10, 10), w);
        assertEquals("לצאת", w.rest.trim());
        w = HebNum.parseWhen(canon("SET_REMINDER", "time", "9:00", "date", "tomorrow", "task", "להתקשר לרופא").substring("תזכיר לי ".length()), now);
        assertAt(at(2026, 12, 10, 9, 0), w);
        assertEquals("להתקשר לרופא", w.rest.trim());
        w = HebNum.parseWhen(canon("SET_REMINDER", "date", "tomorrow", "task", "לשלם חשבון").substring("תזכיר לי ".length()), now);
        assertNotNull(w);
        assertEquals(10, w.at.get(Calendar.DAY_OF_MONTH));
        assertEquals("לשלם חשבון", w.rest.trim());

        // טיימר: timer() מקבל את מה שאחרי "טיימר ל-" / "טיימר ל"
        int[] used = {0};
        assertEquals(15, HebNum.duration("15 דקות".split(" "), 0, used));
        assertEquals(90, HebNum.duration("90 דקות".split(" "), 0, used));
        assertEquals(1, HebNum.duration(new String[]{"דקה"}, 0, used));
        assertEquals("טיימר ל-15 דקות", canon("SET_TIMER", "duration", "900"));
    }

    @Test
    public void canonicalSurvivesOurNormalize() {
        String[] forms = {"תעיר אותי ב-7:00 בבוקר", "טיימר ל-15 דקות", "תתקשר ל0501234567", "הגדרות בלוטות'", "מתי קו 71 בתחנה 2186"};
        for (String f : forms) assertEquals(f, AssistantBase.normalize(f));
    }
}
