package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

/** "סדר ב" = רישום הגעה בשמירת סדרים, ומה שרק נשמע דומה לא נרשם. */
public class SedarimTest {
    private static Calendar at(int h, int m) {
        Calendar c = Calendar.getInstance();
        c.set(2026, Calendar.DECEMBER, 24, h, m, 0);
        return c;
    }

    private static String p(String t, int h, int m) {
        boolean q = t.endsWith("?");
        Sedarim.Req r = Sedarim.parse(AssistantBase.normalize(t), q, at(h, m));
        return r == null ? "-" : r.kind + " " + r.index + (r.part != null ? " " + r.part : "") + (r.time != null ? " " + r.time : "") + (r.excused ? " מאושר" : "") + (r.late > 0 ? " איחור " + r.late : "") + (r.period != null ? " " + r.period : "") + (r.kollel != null ? " " + r.kollel : "") + (r.back > 0 ? " -" + r.back : "");
    }

    @Test public void registers() {
        String[][] l = {
                {"סדר ב", "ARRIVE 1"}, {"סדר ב'", "ARRIVE 1"}, {"סדר בית", "ARRIVE 1"}, {"הסדר השני", "ARRIVE 1"}, {"לסדר א", "ARRIVE 0"},
                {"הגעתי לסדר ב", "ARRIVE 1"}, {"תרשום לי הגעה לסדר ב'", "ARRIVE 1"}, {"רשום שהגעתי לסדר ג", "ARRIVE 2"}, {"לסדר ב הגעתי עכשיו", "ARRIVE 1"},
                {"תוסיף הגעה לסדר א", "ARRIVE 0"}, {"נכנסתי לסדר א ב-9:10", "ARRIVE 0 09:10"}, {"הגעתי לסדר א בתשע ועשרה", "ARRIVE 0 09:10"},
                {"הגעתי לסדר א בשעה 9:10", "ARRIVE 0 09:10"}, {"הגעתי לסדר א לפני עשר דקות", "ARRIVE 0 16:10"}, {"הגעתי לסדר ב בארבע", "ARRIVE 1 16:00"},
                {"איחרתי לסדר א, זה מאושר", "ARRIVE 0 מאושר"}, {"איחור מאושר לסדר א", "ARRIVE 0 מאושר"}, {"איחרתי לסדר א בגלל ההסעה", "ARRIVE 0 מאושר"},
                {"יצאתי מסדר ב", "LEAVE 1"}, {"תרשום יציאה מסדר ב באחת", "LEAVE 1 13:00"}, {"סיימתי סדר א", "LEAVE 0"}, {"יצאתי מהסדר", "LEAVE -1"}, {"תרשום יציאה מהכולל", "LEAVE -1"}, {"הגעתי לסדר בוקר", "ARRIVE -1 בוקר"},
        };
        for (String[] x : l) assertEquals(x[0], x[1], p(x[0], 16, 20));
        // רק מה שכבר עבר: "בארבע" ב-10 בבוקר אינו 16:00
        assertEquals("ARRIVE 1 04:00", p("הגעתי לסדר ב בארבע", 10, 0));
        assertEquals("-", p("הגעתי לסדר א ב-14:00", 10, 0));
    }

    @Test public void asksAndUndoes() {
        String[][] l = {
                {"מתי הגעתי לסדר ב", "TODAY 1"}, {"הגעתי לסדר ב?", "TODAY 1"}, {"סדר ב?", "TODAY 1"}, {"מה רשום היום בסדרים", "TODAY -1"}, {"מה רשום היום בשמירת סדרים", "TODAY -1"},
                {"בטל את ההגעה לסדר ב", "UNDO 1"}, {"בטל את הרישום האחרון בשמירת סדרים", "UNDO -1"},
                {"לא הגעתי לסדר ב", "ABSENT 1"}, {"חיסרתי סדר א", "ABSENT 0"},
        };
        for (String[] x : l) assertEquals(x[0], x[1], p(x[0], 16, 20));
    }

    /** ניסיון 25.12.2026: היעדרות, ימים שעברו, ו"סדר" בלי איזה. 24.12.2026 הוא יום חמישי. */
    @Test public void absenceAndPastDays() {
        String[][] l = {
                {"לא הייתי אתמול סדר ג'", "ABSENT 2 -1"}, {"לא הייתי אתמול בסדר ג", "ABSENT 2 -1"}, {"אתמול לא הייתי בסדר ב", "ABSENT 1 -1"}, {"לא הגעתי שלשום לסדר א", "ABSENT 0 -2"},
                {"חיסרתי סדר ב ביום שני", "ABSENT 1 -3"}, {"נעדרתי מסדר א לפני שלושה ימים", "ABSENT 0 -3"}, {"פספסתי את סדר ב היום", "ABSENT 1"}, {"תרשום חיסור לסדר א", "ABSENT 0"},
                {"לא הייתי ביום חמישי בסדר א", "ABSENT 0 -7"}, {"הגעתי אתמול לסדר א בתשע ועשרה", "ARRIVE 0 09:10 -1"}, {"יצאתי אתמול מסדר ב בשבע בערב", "LEAVE 1 19:00 -1"},
                {"מה רשום אתמול בסדרים", "TODAY -1 -1"}, {"לא הייתי אתמול בכולל", "ABSENT -1 -1"}, {"לא הייתי היום בכולל", "ABSENT -1"},
                {"סדר", "WHICH -1"}, {"סדר מת", "WHICH -1"}, {"תסכם את שעות הלימוד של אתמול", "STUDY -1 yesterday"}, {"הסדר השני", "ARRIVE 1"},
                {"סדר פסח", "-"}, {"הכל בסדר", "-"}, {"לא הייתי אתמול בבית", "-"}, {"סדר נשים", "-"}, {"סדר יום", "-"}, {"מחר סדר א", "-"},
        };
        for (String[] x : l) assertEquals(x[0], x[1], p(x[0], 16, 20));
    }

    /** הדוגמאות של המשתמש (24.12.2026) וניסוחים דומים. */
    @Test public void moreRequests() {
        String[][] l = {
                {"יציאה סדר א", "LEAVE 0"}, {"איחור רבע שעה סדר ג", "ARRIVE 2 איחור 15"}, {"איחרתי עשר דקות לסדר א", "ARRIVE 0 איחור 10"}, {"איחרתי לסדר א בעשר דקות", "ARRIVE 0 איחור 10"},
                {"תסמן איחור של חצי שעה בסדר ב", "ARRIVE 1 איחור 30"}, {"איחור 20 דקות מאושר סדר א", "ARRIVE 0 מאושר איחור 20"}, {"איחרתי לסדר א הגעתי בתשע ועשרה", "ARRIVE 0 09:10"},
                {"חזרתי לסדר ב", "BACK 1"}, {"תרשום חזרה לסדר ב", "BACK 1"}, {"חזרתי לסדר ב בארבע", "BACK 1 16:00"}, {"חזרתי מההפסקה לסדר א", "BACK 0"},
                {"סכם לי את סך שעות הלימוד היום", "STUDY -1 today"}, {"כמה למדתי היום", "STUDY -1 today"}, {"כמה שעות למדתי השבוע", "STUDY -1 week"}, {"כמה זמן למדתי החודש בסדר ב", "STUDY 1 month"},
                {"תסכם את שעות הלימוד של אתמול", "STUDY -1 yesterday"}, {"סך שעות הלימוד אתמול", "STUDY -1 yesterday"},
                {"כמה אני אמור לקבל החודש בכולל", "PAY -1 month"}, {"כמה אני אמור לקבל החודש בכולל \"אור יעקב\"", "PAY -1 month אור יעקב"}, {"כמה אני אמור לקבל בכולל אור יעקב החודש", "PAY -1 month אור יעקב"},
                {"כמה כסף אקבל החודש מהכולל", "PAY -1 month"}, {"כמה מגיע לי בחודש שעבר בכולל", "PAY -1 last_month"}, {"מה המלגה שלי החודש", "PAY -1 month"}, {"כמה יוצא לי החודש מכל הכוללים", "PAY -1 month"},
                {"כמה אקבל החודש מכולל נחלת יעקב", "PAY -1 month נחלת יעקב"},
        };
        StringBuilder bad = new StringBuilder();
        for (String[] x : l) if (!x[1].equals(p(x[0], 16, 20))) bad.append(x[0]).append(": ").append(p(x[0], 16, 20)).append(" ולא ").append(x[1]).append('\n');
        assertEquals("", bad.toString());
        for (String t : new String[]{"כמה עולה כולל מעמ", "כמה אני אמור לקבל כולל מעמ", "כמה שעות יש ביום", "מה הזמן", "כמה זמן לימוד לוקח ללמוד גמרא", "חזרתי הביתה", "כמה זה חמש ועוד שש כולל הכל",
                "מתי אקבל את החבילה", "כמה שעות עבדתי היום", "חזרה על סדר ב"}) assertEquals(t, t.startsWith("חזרה על") ? "BACK 1" : "-", p(t, 16, 20));
        assertEquals("שעתיים ו-5 דקות", Sedarim.hours(125));
        assertEquals("1,850 ₪", Sedarim.shekels(1850));
    }

    @Test public void staysOut() {
        for (String t : new String[]{"בסדר", "הכל בסדר", "אני בסדר", "ליל הסדר", "מתי ליל הסדר", "סדר נשים", "סדר טהרות", "ספר סדר הדורות", "סדר היום", "סדר ליל שבת",
                "תזכיר לי להגיע לסדר ב", "תזכיר לי מחר סדר א", "חפש בספרים סדר ב", "תתקשר לסדר ב", "אגיע לסדר ב בעוד שעה", "שיר סדר ב", "סדר בראשית", "תשלח הודעה הגעתי לסדר ב לאבא",
                "יש לי שיעור בסדר ב", "מה הזמנים של סדר ב", "סדר ערב", "תוסיף סדר ב", "בטל את סדר ב", "פתח שמירת סדרים", "תרשום פתק הגעתי לסדר ב"})
            assertEquals(t, "-", p(t, 16, 20));
    }

    @Test public void findsTheSeder() {
        List<String[]> l = Arrays.asList(new String[]{"סדר א'", "09:00"}, new String[]{"סדר ב'", "16:00"}, new String[]{"סדר ג'", "20:00"});
        List<String[]> own = Arrays.asList(new String[]{"עיון", "09:15"}, new String[]{"בקיאות", "15:30"});
        Calendar now = at(16, 20);
        assertEquals(1, Sedarim.pick(Sedarim.parse("סדר ב", false, now), l));
        assertEquals(1, Sedarim.pick(Sedarim.parse("סדר ב", false, now), own));
        assertEquals(-1, Sedarim.pick(Sedarim.parse("סדר ג", false, now), own));
        assertEquals(0, Sedarim.pick(Sedarim.parse("הגעתי לסדר בוקר", false, now), own));
        assertEquals(2, Sedarim.pick(Sedarim.parse("הגעתי לסדר ערב", false, now), l));
    }

    @Test public void answers() {
        assertEquals("נרשמה הגעה ב-16:10. איחור של 10 דקות.", Sedarim.text(Sedarim.Kind.ARRIVE, "16:10", 10, false, false, false, null));
        assertEquals("כבר רשומה הגעה ב-16:00. לא שיניתי.", Sedarim.text(Sedarim.Kind.ARRIVE, "16:00", 0, false, true, false, null));
        assertEquals("ההגעה ב-16:10 בוטלה.", Sedarim.text(Sedarim.Kind.UNDO, "16:10", 0, false, false, false, "arrive"));
    }

    /** זמן לימוד בלי שעות, לסדר גמיש (27.12.2026). 24.12.2026 הוא יום חמישי. */
    private static String add(String t, Calendar now) {
        Sedarim.Req r = Sedarim.parse(AssistantBase.normalize(t), t.endsWith("?"), now);
        return r == null ? "-" : r.kind != Sedarim.Kind.ADD ? r.kind + "" : r.minutes + " " + r.index + (r.part != null ? " " + r.part : "") + (r.named != null ? " [" + r.named + "]" : "") + (r.unclear ? " ?" : "") + (r.back > 0 ? " -" + r.back : "");
    }

    @Test public void studyWithoutHours() {
        String[][] l = {
                {"למדתי שעתיים סדר ג'", "120 2"}, {"למדתי שעתיים בסדר ג", "120 2"}, {"למדתי סדר ג שעתיים", "120 2"}, {"סדר ג שעתיים", "120 2"}, {"שעתיים סדר ג", "120 2"},
                {"תוסיף לסדר ג שעתיים", "120 2"}, {"תרשום שעה וחצי לימוד בסדר ג", "90 2"}, {"רשום שלמדתי שעתיים ורבע בסדר ג", "135 2"}, {"למדתי 40 דקות סדר ג", "40 2"},
                {"למדתי ארבעים דקות בסדר גימל", "40 2"}, {"למדתי שעה ועשרים דקות סדר ג", "80 2"}, {"למדתי שלוש וחצי שעות בסדר ד", "210 3"}, {"למדתי שעתיים וחצי סדר ג", "150 2"},
                {"למדתי שלושת רבעי שעה בסדר ג", "45 2"}, {"למדתי שעה סדר ג", "60 2"}, {"הייתי שעתיים בסדר ג", "120 2"}, {"ישבתי ללמוד שעתיים בסדר ג", "120 2"}, {"למדתי כשעתיים בסדר ג", "120 2"},
                {"למדתי במשך שעתיים סדר ג", "120 2"}, {"למדתי שעתיים פחות רבע בסדר ג", "105 2"}, {"למדתי בערך שעה סדר ג", "60 2"}, {"למדתי עוד חצי שעה סדר ג", "30 2"}, {"למדנו שעתיים בסדר ערב", "120 -1 ערב"},
                {"למדתי שעתיים אתמול סדר ג", "120 2 -1"}, {"אתמול למדתי שעה וחצי בסדר ג", "90 2 -1"}, {"למדתי בשבת שלוש שעות", "180 -1 -5"}, {"למדתי שלוש שעות בשבת", "180 -1 -5"}, {"בשבת למדתי ארבע שעות", "240 -1 -5"},
                {"למדתי ביום שישי שעתיים", "120 -1 -6"}, {"למדתי בשישי שעתיים וחצי", "150 -1 -6"}, {"למדתי בליל שבת שעה", "60 -1 -6"}, {"למדתי בשבת אחר הצהריים שעה", "60 -1 -5"}, {"למדתי ביום שני שעתיים", "120 -1 -3"},
                {"למדתי שעתיים", "120 -1"}, {"למדתי היום שעתיים", "120 -1"}, {"תרשום לי שעתיים לימוד", "120 -1"}, {"תוסיף שעה לימוד לאתמול", "60 -1 -1"}, {"למדתי שעתיים בסדר הגמיש", "120 -1"},
                {"למדתי שעתיים סדר מת", "120 -1 ?"}, {"למדתי סדר ג", "0 2"}, {"למדתי אתמול סדר ג", "0 2 -1"}, {"למדתי מתשע עד אחת עשרה בסדר ג", "120 2"}, {"למדתי סדר ג מ-21:00 עד 22:30", "90 2"},
                {"למדתי שעתיים שישי ושבת", "120 -1 [שישי ושבת]"}, {"למדתי 1 שעות ו-30 דקות אתמול סדר גמיש 2", "90 -1 [2] -1"},
        };
        for (String[] x : l) assertEquals(x[0], x[1], add(x[0], at(16, 20)));
        // מה שהכפתורים שולחים נקרא בחזרה
        for (int n : new int[]{1, 30, 40, 60, 61, 90, 105, 120, 135, 180, 600, 719})
            for (String day : new String[]{"", " אתמול", " לפני שלושה ימים", " לפני שבוע"})
                assertEquals(n + " -1 [2]" + (day.isEmpty() ? "" : day.equals(" אתמול") ? " -1" : day.endsWith("שבוע") ? " -7" : " -3"), add("למדתי " + Sedarim.hours(n) + day + " סדר גמיש 2", at(16, 20)));
    }

    @Test public void saturdayNight() {
        Calendar c = at(20, 0);
        c.add(Calendar.DAY_OF_MONTH, 2); // שבת, 26.12.2026
        assertEquals("180 -1", add("למדתי בשבת שלוש שעות", c));
        assertEquals("180 -1 -1", add("למדתי בליל שבת שלוש שעות", c));
        assertEquals("ABSENT", add("לא הייתי בשבת בסדר א", c));
        c.add(Calendar.DAY_OF_MONTH, 1);
        assertEquals("180 -1 -1", add("למדתי בשבת שלוש שעות", c));
        assertEquals("180 2 -1", add("למדתי בשבת שלוש שעות סדר ג", c));
    }

    @Test public void notStudy() {
        String[] l = {"טיימר שעתיים", "תעיר אותי בעוד שעתיים", "תזכיר לי סדר ג בעוד שעתיים", "כמה למדתי אתמול בסדר ג", "כמה שעות למדתי בשבת", "איחרתי שעתיים לסדר ג", "איחור רבע שעה בסדר ב",
                "הגעתי לסדר ג לפני שעתיים", "לא למדתי שעתיים סדר ג", "הייתי שעתיים אצל הרופא", "שעתיים", "שעתיים וחצי", "למדתי היום", "למדתי הרבה", "תוסיף שעתיים לטיימר", "תוסיף שעתיים", "למדתי שעתיים סדר ג?",
                "תרשום שיעור בעוד שעתיים", "מתי שבת", "לימוד", "יצאתי מסדר ג", "סדר ג", "הייתי בסדר ג", "ישבתי שעתיים", "תזכיר לי ללמוד בעוד שעתיים", "תזכיר לי ללמוד שעתיים", "למדתי לפני שעתיים"};
        for (String x : l) {
            Sedarim.Req r = Sedarim.parse(AssistantBase.normalize(x), x.endsWith("?"), at(16, 20));
            assertTrue(x, r == null || r.kind != Sedarim.Kind.ADD);
        }
        assertEquals("נרשם לימוד של שעתיים.", Sedarim.added(120, 120));
        assertEquals("נרשם לימוד של שעתיים. יחד עם מה שכבר נרשם: 3 שעות.", Sedarim.added(120, 180));
        assertEquals("זמן הלימוד בוטל.", Sedarim.text(Sedarim.Kind.UNDO, "", 0, false, false, false, "add"));
        assertEquals("שישי ושבת", Sedarim.plain("סדר שישי-ושבת"));
    }
}
