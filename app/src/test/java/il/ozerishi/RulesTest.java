// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/core/RulesTest.java
package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.Test;

/** כללי אוטומציה: פענוח מהדיבור, שמירה, אירועים, המתנה, מחיקה, ומה שלא נחשב כלל. */
public class RulesTest {

    /** הטלפון המדומה: העדפות, שעונים, אנשי קשר וכינויים. */
    static final class FakeHost implements Rules.Host {
        String rules = "", due = "";
        long now = 1700000000000L;
        final Map<Integer, Long> scheduled = new HashMap<>();
        final Map<String, List<String>> contacts = new HashMap<>();
        final Map<String, String> nicks = new HashMap<>();

        FakeHost() {
            List<String> dad = new ArrayList<>();
            dad.add("052-7654321");
            contacts.put("אבא", dad);
            List<String> rachel = new ArrayList<>();
            rachel.add("0541112222");
            contacts.put("רחל לוי", rachel);
            nicks.put("אמא", "רחל לוי");
        }

        @Override public String rules() { return rules; }
        @Override public void setRules(String s) { rules = s; }
        @Override public String due() { return due; }
        @Override public void setDue(String s) { due = s; }
        @Override public long now() { return now; }
        @Override public void schedule(int id, long at) { scheduled.put(id, at); }
        @Override public void unschedule(int id) { scheduled.remove(id); }

        @Override public boolean callerIs(String name, String number) {
            String n = nickname(name);
            List<String> nums = contacts.get(n != null ? n : name);
            if (nums == null) return false;
            for (String x : nums) if (Rules.sameNumber(x, number)) return true;
            return false;
        }

        @Override public String nickname(String name) { return nicks.get(name); }

        void advance(int minutes) { now += minutes * 60000L; }
    }

    static Rules.Rule parse(String s) {
        return Rules.parse(AssistantBase.normalize(s));
    }

    static void rule(String said, String trigger, String arg, int delay, String action) {
        Rules.Rule r = parse(said);
        assertNotNull(said, r);
        assertEquals(said, trigger, r.trigger);
        assertEquals(said, arg, r.arg);
        assertEquals(said, delay, r.delay);
        assertEquals(said, action, r.action);
    }

    static Rules.Rule save(FakeHost h, String said) {
        Rules.Rule r = parse(said);
        assertNotNull(said, r);
        assertNotNull(said, r.trigger);
        if (said.contains("וואטסאפ")) r.pkg = "com.whatsapp"; // כמו Phone.findApp בשיחה
        return Rules.add(h, r);
    }

    @Test
    public void parsesTriggersDelaysAndActions() {
        rule("חצי שעה אחרי שאני מחבר את המטען תזכיר לי לנתק אותו", Rules.CHARGE_ON, "", 30, "תזכיר לי לנתק אותו");
        rule("כשהטלפון מתחיל להיטען, אחרי 10 דקות תזכיר לי לנתק", Rules.CHARGE_ON, "", 10, "תזכיר לי לנתק");
        rule("כשהטלפון מתחיל להיטען תגיד לי", Rules.CHARGE_ON, "", 0, "תגיד לי");
        rule("כשאני מחבר את הטלפון לחשמל תכבה את הוויפי", Rules.CHARGE_ON, "", 0, "תכבה את הוויפי");
        rule("כשאני מנתק את הטלפון מהמטען תדליק את הפנס", Rules.CHARGE_OFF, "", 0, "תדליק את הפנס");
        rule("כשהטעינה נגמרת תחכה רבע שעה ותגיד לי מה השעה", Rules.CHARGE_OFF, "", 15, "תגיד לי מה השעה");
        rule("כשאבא מתקשר תדליק את הפנס", Rules.CALL, "אבא", 0, "תדליק את הפנס");
        rule("כשרחל מתקשרת תגיד מי מתקשר", Rules.CALL, "רחל", 0, "תגיד מי מתקשר");
        rule("כשמישהו מתקשר תגיד מי מתקשר", Rules.CALL, "", 0, "תגיד מי מתקשר");
        rule("כשמגיעה הודעה מרחל תקריא אותה", Rules.NOTIF, "רחל", 0, "תקריא אותה");
        rule("כשמגיעה הודעה מוואטסאפ תקריא אותה", Rules.NOTIF, "וואטסאפ", 0, "תקריא אותה");
        rule("כשמגיעה הודעה מוואטסאפ אז תקריא אותה", Rules.NOTIF, "וואטסאפ", 0, "תקריא אותה");
        rule("כשמגיעה הודעה מרחל תשלח לה תודה", Rules.NOTIF, "רחל", 0, "תשלח לה תודה");
        rule("שעתיים אחרי שאבא מתקשר תזכיר לי לחזור אליו", Rules.CALL, "אבא", 120, "תזכיר לי לחזור אליו");
        // הפעולה יכולה לכלול "ואז" - היא רצה כבקשה רגילה (ושם מתפצלת)
        rule("כשאבא מתקשר תדליק את הפנס ואז תגביר", Rules.CALL, "אבא", 0, "תדליק את הפנס ואז תגביר");
    }

    @Test
    public void unsupportedTriggerAndNotARule() {
        Rules.Rule r = parse("כשאני מגיע הביתה תזכיר לי לכבות את הדוד");
        assertNotNull(r);
        assertNull(r.trigger);
        assertEquals("אני מגיע הביתה", r.arg);

        // "כש..." בלי פעולה - לא כלל
        assertNull(parse("כשאני עצוב מה לעשות"));
        assertNull(parse("מה השעה"));
        assertNull(parse("חצי שעה אחרי"));
        assertNull(parse("תזכיר לי בעוד חצי שעה לנתק את המטען"));
        // פקודה של המשתמש ותיקון שמיעה נשארים שלהם
        assertNull(parse("כשאני אומר רדיו תפתח את אפליקציית הרדיו"));
        assertNull(parse("כשאני אגיד לילה טוב תפעיל מאקרו לילה"));
        assertNull(parse("כשאתה שומע מרחק התכוונתי למחק"));
        assertNull(parse("כשאתה שומע מרחק תכתוב מחק"));
        // "כשר" אינו "כאשר"; "X אחרי ש..." בלי טריגר מוכר - לא כלל
        assertNull(parse("כשר לפסח תגיד לי"));
        assertNull(parse("שעה אחרי שקיעה תזכיר לי להתפלל"));
    }

    @Test
    public void typoInTrigger() {
        Rules.Rule r = Rules.fixTrigger(AssistantBase.normalize("כשהטלפון מתחיל להיתען תדליק את הפנס"));
        assertNotNull(r);
        assertEquals(Rules.CHARGE_ON, r.trigger);
        assertEquals("תדליק את הפנס", r.action);
        // טריגר שבאמת לא נתמך - אין תיקון
        assertNull(Rules.fixTrigger("כשאני מגיע הביתה תזכיר לי לכבות את הדוד"));
        // טריגר תקין - אין מה לתקן
        assertNull(Rules.fixTrigger("כשאבא מתקשר תדליק את הפנס"));
    }

    @Test
    public void saveDelayDueListAndRemove() {
        FakeHost h = new FakeHost();
        Rules.Rule r = save(h, "כשהטלפון מתחיל להיטען, אחרי חצי שעה תזכיר לי לנתק");
        assertEquals(1, r.id);
        assertEquals(30, r.delay);
        assertEquals("כשהטלפון מתחיל להיטען, אחרי חצי שעה: \"תזכיר לי לנתק\"", r.describe());

        // אירוע אחר - כלום; האירוע הנכון - שעון בעוד חצי שעה, לא הפעלה מיידית
        assertTrue(Rules.event(h, Rules.CHARGE_OFF, "").isEmpty());
        assertTrue(Rules.event(h, Rules.CHARGE_ON, "").isEmpty());
        assertEquals(Long.valueOf(h.now + 30 * 60000L), h.scheduled.get(Rules.ALARM_BASE + 1));
        assertTrue(Rules.isAlarm(Rules.ALARM_BASE + 1));
        assertFalse(Rules.isAlarm(5));

        // השעון צלצל: מקבלים את הכלל, והממתין נמחק; שידור נוסף (בלי המתנה פתוחה) לא מפעיל
        Rules.Rule due = Rules.due(h, Rules.ALARM_BASE + 1);
        assertNotNull(due);
        assertEquals("תזכיר לי לנתק", due.action);
        assertEquals("", h.due);
        assertNull(Rules.due(h, Rules.ALARM_BASE + 1));

        // שמירה וטעינה: אותם כללים
        Rules.Rule now = save(h, "כשאני מנתק את הטלפון מהמטען תדליק את הפנס");
        assertEquals(2, now.id);
        List<Rules.Rule> all = Rules.load(h);
        assertEquals(2, all.size());
        assertEquals(Rules.CHARGE_OFF, all.get(1).trigger);
        assertEquals(1, Rules.event(h, Rules.CHARGE_OFF, "").size());

        Rules.event(h, Rules.CHARGE_ON, "");
        assertTrue(Rules.remove(h, 1));
        assertFalse(Rules.remove(h, 1));
        assertNull(h.scheduled.get(Rules.ALARM_BASE + 1));
        assertEquals("", h.due);
        assertEquals(1, Rules.load(h).size());
    }

    @Test
    public void encodeKeepsLinesClean() {
        Rules.Rule r = new Rules.Rule();
        r.id = 7;
        r.trigger = Rules.NOTIF;
        r.arg = "רחל\tלוי";
        r.action = "תקריא\nאותה";
        List<Rules.Rule> l = new ArrayList<>();
        l.add(r);
        List<Rules.Rule> back = Rules.decode(Rules.encode(l) + "שורה פגומה\nx\ty\tz\tw\tv\n");
        assertEquals(1, back.size());
        assertEquals("רחל לוי", back.get(0).arg);
        assertEquals("תקריא אותה", back.get(0).action);
        assertEquals("", back.get(0).pkg);
    }

    @Test
    public void callAndNotificationMatching() {
        FakeHost h = new FakeHost();
        Rules.Rule dad = save(h, "כשאבא מתקשר תדליק את הפנס");
        Rules.Rule anyone = save(h, "כשמישהו מתקשר תגיד מי מתקשר");
        Rules.Rule rachel = save(h, "כשמגיעה הודעה מרחל תקריא אותה");
        Rules.Rule whatsapp = save(h, "כשמגיעה הודעה מוואטסאפ תקריא אותה");
        Rules.Rule mom = save(h, "כשמגיעה הודעה מאמא תקריא אותה");

        // שיחה: אותו מספר בכתיב אחר (+972), מספר אחר, מספר חסוי
        assertEquals(2, Rules.event(h, Rules.CALL, "+972527654321\nאבא").size());
        List<Rules.Rule> other = Rules.event(h, Rules.CALL, "0509999999\n");
        assertEquals(1, other.size());
        assertEquals(anyone.id, other.get(0).id);
        assertEquals(1, Rules.event(h, Rules.CALL, "").size());
        assertEquals(dad.id, Rules.event(h, Rules.CALL, "052-7654321").get(0).id);

        // התראה: מהשולח (בכותרת), מהאפליקציה (לפי החבילה), מכינוי ("אמא" = רחל לוי), ולא משם האפליקציה בטקסט
        List<Rules.Rule> fromRachel = Rules.event(h, Rules.NOTIF, "com.whatsapp\nWhatsApp\nרחל לוי\nמה נשמע");
        assertEquals(3, fromRachel.size());
        List<Rules.Rule> sms = Rules.event(h, Rules.NOTIF, "com.android.mms\nהודעות\nרחל לוי\nמה נשמע");
        assertEquals(2, sms.size());
        assertEquals(rachel.id, sms.get(0).id);
        assertEquals(mom.id, sms.get(1).id);
        assertTrue(Rules.event(h, Rules.NOTIF, "com.android.mms\nהודעות\nמשה כהן\nוואטסאפ לא עובד").isEmpty());
        assertTrue(Rules.has(h, Rules.NOTIF));
        assertFalse(Rules.has(h, Rules.CHARGE_ON));
        assertEquals(whatsapp.id, Rules.event(h, Rules.NOTIF, "com.whatsapp\nWhatsApp\nקבוצה\nשלום").get(0).id);
    }

    @Test
    public void eventReplies() {
        Rules.Rule rachel = parse("כשמגיעה הודעה מרחל תקריא אותה");
        AssistantBase.Reply read = Rules.eventReply(rachel, "com.android.mms\nהודעות\nרחל לוי\nמה נשמע");
        assertNotNull(read);
        assertEquals("הודעה מרחל לוי", read.title);
        assertEquals("מה נשמע", read.text);
        assertEquals("הודעה מרחל לוי. מה נשמע", read.speech);

        Rules.Rule anyone = parse("כשמישהו מתקשר תגיד מי מתקשר");
        assertEquals("שיחה נכנסת מ-0509999999", Rules.eventReply(anyone, "0509999999\n").text);
        assertEquals("משה כהן מתקשר", Rules.eventReply(anyone, "0509999999\nמשה כהן").speech);
        assertEquals("שיחה נכנסת", Rules.eventReply(anyone, "").text);
        Rules.Rule rachelCall = parse("כשרחל מתקשרת תגיד מי מתקשר");
        assertEquals("רחל מתקשר", Rules.eventReply(rachelCall, "0541112222\n").text);
        // פעולה רגילה - בקשה לעוזר
        assertNull(Rules.eventReply(parse("כשאבא מתקשר תדליק את הפנס"), "052-7654321\nאבא"));
        // "תגיד לי" בכלל של מטען - אין אירוע להקריא
        assertNull(Rules.eventReply(parse("כשהטלפון מתחיל להיטען תגיד לי"), ""));
    }

    @Test
    public void reminderActionFiresNow() {
        Rules.Rule r = parse("חצי שעה אחרי שאני מחבר את המטען תזכיר לי לנתק אותו");
        assertEquals("לנתק אותו", Rules.reminderText(r));
        r.action = "תזכיר לי שצריך לכבות את הדוד";
        assertEquals("צריך לכבות את הדוד", Rules.reminderText(r));
        // תזכורת עם זמן משלה - בקשה רגילה לעוזר
        r.action = "תזכיר לי מחר בשמונה לקנות חלב";
        assertNull(Rules.reminderText(r));
        r.action = "תדליק את הפנס";
        assertNull(Rules.reminderText(r));
    }

    @Test
    public void rescheduleAfterBoot() {
        FakeHost h = new FakeHost();
        save(h, "כשהטלפון מתחיל להיטען, אחרי חצי שעה תזכיר לי לנתק");
        save(h, "כשהטלפון מתנתק מהמטען, אחרי שעה תגיד לי מה השעה");
        Rules.event(h, Rules.CHARGE_ON, "");
        Rules.event(h, Rules.CHARGE_OFF, "");
        h.scheduled.clear();
        // אחרי 45 דקות כבוי: הראשון פוספס (לפני רבע שעה) - בעוד דקה; השני עוד לא הגיע - בזמנו
        long start = h.now;
        h.advance(45);
        Rules.rescheduleAll(h);
        assertEquals(Long.valueOf(h.now + 60000L), h.scheduled.get(Rules.ALARM_BASE + 1));
        assertEquals(Long.valueOf(start + 60 * 60000L), h.scheduled.get(Rules.ALARM_BASE + 2));
        // פוספס לפני יותר משעה - לא מפעילים באיחור
        h.scheduled.clear();
        h.advance(180);
        Rules.rescheduleAll(h);
        assertTrue(h.scheduled.isEmpty());
        assertEquals("", h.due);
    }

    @Test
    public void voiceManagementPatterns() {
        assertTrue(Rules.LIST.matcher("הכללים שלי").matches());
        assertTrue(Rules.LIST.matcher("אילו כללים יש לי").matches());
        assertTrue(Rules.LIST.matcher("האוטומציות שלי").matches());
        assertFalse(Rules.LIST.matcher("הפקודות שלי").matches());
        java.util.regex.Matcher m = Rules.REMOVE.matcher("מחק את הכלל 2");
        assertTrue(m.find());
        assertEquals(2, Rules.number(m.group(6)));
        m = Rules.REMOVE.matcher("תמחק את הכלל של אבא");
        assertTrue(m.find());
        assertEquals("אבא", m.group(6));
        assertEquals(-1, Rules.number("אבא"));
        assertEquals(3, Rules.number("שלוש"));
        assertEquals(2, Rules.number("השני"));

        FakeHost h = new FakeHost();
        save(h, "כשאבא מתקשר תדליק את הפנס");
        save(h, "כשמגיעה הודעה מוואטסאפ תקריא אותה");
        save(h, "כשאני מנתק את הטלפון מהמטען תדליק את הפנס");
        List<Rules.Rule> all = Rules.load(h);
        assertEquals(1, Rules.byText(all, "אבא").get(0).id);
        assertEquals(2, Rules.byText(all, "וואטסאפ").get(0).id);
        assertEquals(2, Rules.byText(all, "פנס").size());
        assertTrue(Rules.byText(all, "זלמן").isEmpty());
    }

    @Test
    public void minutesText() {
        assertEquals("רבע שעה", Rules.minutesText(15));
        assertEquals("שעתיים", Rules.minutesText(120));
        assertEquals("3 שעות", Rules.minutesText(180));
        assertEquals("40 דקות", Rules.minutesText(40));
    }
}
