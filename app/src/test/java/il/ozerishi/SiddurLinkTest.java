package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** "פתח לי את תפילת ערבית", "עלינו לשבח" - בקשות לסידור "אמרי פי" (SiddurLink.parse, בלי Android). */
public class SiddurLinkTest {
    /** ה-id כשהבקשה נפתחת בסידור (כשהוא מותקן), אחרת null. */
    private static String open(String text) {
        SiddurLink.Req q = SiddurLink.parse(AssistantBase.normalize(text));
        return q != null && q.open ? q.id() : null;
    }

    /** האם כשהסידור לא מותקן עונים שצריך אותו. */
    private static boolean needApp(String text) {
        SiddurLink.Req q = SiddurLink.parse(AssistantBase.normalize(text));
        return q != null && q.needApp;
    }

    @Test public void prayers() {
        assertEquals("prayer=maariv", open("פתח לי את תפילת ערבית"));
        assertEquals("prayer=maariv", open("תפתח לי תפילת ערבית"));
        assertEquals("prayer=mincha", open("תפילת מנחה"));
        assertEquals("prayer=shacharit", open("תפילת שחרית"));
        assertEquals("prayer=maariv", open("תפילת מעריב"));
        assertEquals("prayer=mincha", open("תפתח מנחה"));
        assertEquals("prayer=mincha", open("אני רוצה להתפלל מנחה"));
        assertEquals("prayer=maariv", open("בוא נתפלל ערבית"));
        assertEquals("prayer=shacharit", open("תפתח שחרית באמרי פי"));
        assertEquals("prayer=mincha", open("אפשר לפתוח את תפילת מנחה?"));
    }

    @Test public void sections() {
        assertEquals("section=עלינו לשבח", open("עלינו לשבח"));
        assertEquals("section=שיר של יום", open("שיר של יום"));
        assertEquals("section=שיר של יום", open("תפתח לי את השיר של יום"));
        assertEquals("section=שיר של יום", open("פתח שיר של יום של היום"));
        assertEquals("section=עלינו לשבח", open("תפתח לי את הקטע עלינו לשבח"));
        assertEquals("section=עלינו", open("תפתח עלינו"));
        assertEquals("section=ברכת המזון", open("ברכת המזון"));
        assertEquals("section=תפילת הדרך", open("תפילת הדרך"));
        assertEquals("section=תפילת הדרך", open("פתח את תפילת הדרך"));
        assertEquals("section=קריאת שמע שעל המיטה", open("קריאת שמע שעל המיטה"));
        assertEquals("section=פסוקי דזמרה", open("פסוקי דזמרה"));
        assertEquals("section=ברכות השחר", open("ברכות השחר"));
        assertEquals("section=עמידה", open("תפתח את העמידה"));
        assertEquals("section=עמידה", open("תפילת העמידה"));
        assertEquals("section=שמונה עשרה", open("תפילת שמונה עשרה"));
        assertEquals("section=שמונה עשרה", open("תפתח שמונה עשרה"));
        assertEquals("section=הלל", open("תפתח את ההלל"));
        assertEquals("section=יג עיקרים", open("תפתח י\"ג עיקרים"));
        assertEquals("section=חזרת השץ", open("פתח חזרת הש\"ץ"));
        assertEquals("section=קריאת שמע", open("תפתח קריאת שמע"));
        assertEquals("section=ספירת העומר", open("פתח את ספירת העומר"));
        assertEquals("section=תהילים יומי", open("תהילים יומי באמרי פי"));
        assertEquals("section=אשרי", open("אשרי בסידור"));
        // ניקוד ומקף
        assertEquals("section=עלינו לשבח", open("עָלֵינוּ לְשַׁבֵּחַ"));
        assertEquals("section=שיר של יום", open("שִׁיר־שֶׁל־יוֹם"));
    }

    @Test public void sectionOfPrayer() {
        assertEquals("prayer=mincha&section=אשרי", open("אשרי של מנחה"));
        assertEquals("prayer=mincha&section=אשרי", open("תפתח אשרי במנחה"));
        assertEquals("prayer=maariv&section=עלינו לשבח", open("עלינו לשבח של ערבית"));
        assertEquals("prayer=shacharit&section=קדושה", open("פתח לי את הקדושה של תפילת שחרית"));
        assertEquals("prayer=maariv&section=עלינו", open("עלינו בערבית"));
    }

    @Test public void siddurMentionPassesAnyName() {
        assertEquals("section=מודה אני", open("תפתח מודה אני באמרי פי"));
        assertEquals("section=מודה אני", open("מודה אני בסידור"));
        assertTrue(needApp("תפתח מודה אני באמרי פי"));
        assertNull(open("מודה אני"));
        assertEquals("section=מודה אני", open("תפתח מודה אני"));
        assertNull(open("תפתח ברכת הלבנה הקטנה"));
    }

    @Test public void noSeparators() {
        for (String t : new String[]{"עלינו לשבח", "אשרי של מנחה", "פתח שיר של יום", "תפתח מודה אני & x=1 באמרי פי"}) {
            SiddurLink.Req q = SiddurLink.parse(t);
            if (q == null) continue;
            String sec = q.section == null ? "" : q.section;
            assertFalse(t, sec.contains("&") || sec.contains("="));
        }
    }

    @Test public void labels() {
        assertEquals("תפילת ערבית", SiddurLink.parse("פתח לי את תפילת ערבית").label());
        assertEquals("עלינו לשבח", SiddurLink.parse("עלינו לשבח").label());
        assertEquals("אשרי של מנחה", SiddurLink.parse("אשרי של מנחה").label());
    }

    /** 27.12.2026: "ערבית" לבד - התפילה עצמה; "מתי ערבית" - המניינים. בלי סידור לא אומרים "צריך להתקין". */
    @Test public void prayerNameAlone() {
        for (String t : new String[]{"מנחה", "ערבית", "שחרית", "מעריב", "ערבית בבקשה"}) {
            assertTrue(t, SiddurLink.parse(t).open);
            assertFalse(t, needApp(t));
        }
        for (String t : new String[]{"מתי ערבית", "מניין לערבית", "ערבית מחר", "איפה יש ערבית"}) assertNull(t, open(t));
    }

    /** מה שהיה לפני - נשאר: מילה אחת לבד, שאלות על זמנים ומניינים, פתיחת אפליקציות. */
    @Test public void notStolen() {
        String[] keep = {
                "שמע", "אשרי", "עמידה", "הלל", "קדושה", "תחנון", "הבדלה", "סליחות",
                "מתי מנחה", "מתי ערבית", "איפה יש מניין ערבית", "מה המניין הקרוב", "זמני היום", "מתי מנחה גדולה",
                "מתי פלג המנחה", "סוף זמן קריאת שמע", "עד מתי אפשר לקרוא קריאת שמע", "קריאת שמע", "תיקון חצות",
                "שמונה עשרה", "ספירת העומר", "כמה היום לעומר", "תהילים יומי", "מה התהילים היומי", "מתי הבדלה",
                "תפתח את השעון", "פתח וואטסאפ", "תפתח את הלוח", "פתח את אמרי פי", "תפתח את הסידור", "תפתח בסידור",
                "תפתח לי תפילת ערבית בתפילון", "תראה לי מנחה גדולה", "תראה לי זמני ערבית", "אני רוצה להתפלל",
                "אני רוצה להתפלל ערבית במניין", "תתקשר להלל", "נגן שיר", "השיר הבא", "שיר של", "תזכיר לי להתפלל מנחה",
                "שים תזכורת להתפלל מנחה", "מה זה עלינו לשבח", "מי כתב את עלינו לשבח", "פרשת השבוע",
                "תראה לי תהילים יומי", "תן לי ספירת העומר",
        };
        for (String t : keep) assertNull(t, open(t));
        // בלי הסידור: לא עונים "צריך את אמרי פי" על בקשות שהיו להן תשובה
        for (String t : keep) assertFalse(t, needApp(t));
        assertFalse(needApp("פתח את ספירת העומר"));
        assertFalse(needApp("עלינו לשבח"));
        assertFalse(needApp("תפילת מנחה"));
    }

    @Test public void needAppWhenExplicit() {
        assertTrue(needApp("פתח לי את תפילת ערבית"));
        assertTrue(needApp("תפתח שיר של יום"));
        assertTrue(needApp("עלינו לשבח באמרי פי"));
        assertTrue(needApp("תהילים יומי באמרי פי"));
    }

    @Test public void parsePure() {
        assertNull(SiddurLink.parse(null));
        assertNull(SiddurLink.parse(""));
        assertNotNull(SiddurLink.parse("עלינו לשבח"));
        assertNull(SiddurLink.parse("תפתח לי את בבקשה"));
    }
}
