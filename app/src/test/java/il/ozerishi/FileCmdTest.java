package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Calendar;

import org.junit.Test;

/** בקשות של ניהול קבצים בקול (1.7). היום בבדיקה: יום חמישי, 31.12.2026. */
public class FileCmdTest {
    private static long now() {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(2026, Calendar.DECEMBER, 31, 12, 0);
        return c.getTimeInMillis();
    }

    private static String p(String s, boolean shown) {
        FileCmd c = FileCmd.parse(AssistantBase.normalize(s), shown, now());
        return c == null ? null : c.toString();
    }

    private static void is(String said, String want) {
        assertEquals(said, want, p(said, false));
    }

    private static void list(String said, String want) {
        assertEquals(said, want, p(said, true));
    }

    @Test public void folders() {
        is("הצג את תיקיית ההורדות", "FOLDER kind=0 in=@download");
        is("פתח את התיקייה שמחות", "FOLDER kind=0 in=שמחות");
        is("מה יש בתיקיית מסמכים", "FOLDER kind=0 in=@documents");
        is("מה יש בכרטיס הזיכרון?", "FOLDER kind=0 in=@card");
        is("צור תיקייה חדשה בשם שמחות", "MKDIR kind=0 name=שמחות");
        is("צור תיקייה חתונות בכרטיס", "MKDIR kind=0 to=@card name=חתונות");
    }

    @Test public void lists() {
        is("אילו קבצים הגיעו היום", "LIST kind=0+ days=1@31.12.2026");
        is("מה הקבצים הכי גדולים", "LIST kind=0+ big");
        is("הצג את הקבצים האחרונים", "LIST kind=0+ recent");
        is("הצג את התמונות מהשבוע שעבר", "LIST kind=2+ days=7@20.12.2026");
        is("תמונות מאתמול", "LIST kind=2+ days=1@30.12.2026");
        is("תמונות מחנוכה", "LIST kind=2+ days=9@4.12.2026");
        is("תמונות מכסלו", "LIST kind=2+ days=30@11.11.2026");
        is("תמונות מדצמבר", "LIST kind=2+ days=31@1.12.2026");
        is("תמונות מ-3 בדצמבר", "LIST kind=2+ days=1@3.12.2026");
        is("תמונות מיום שלישי", "LIST kind=2+ days=1@29.12.2026");
        is("תמונות מירושלים", "LIST kind=2+ place=ירושלים");
        is("הצג תמונות מבני ברק מהחודש", "LIST kind=2+ days=31@1.12.2026 place=בני ברק");
        is("תמונות מתיקיית שמחות", "LIST kind=2+ in=שמחות");
        is("הצג תמונות של טיול", "LIST kind=2+ words=[טיול]");
        is("קבצי pdf מהיום", "LIST kind=0+ exts=1 days=1@31.12.2026");
        // החיפוש לפי שם שכבר קיים
        is("חפש קבצי pdf", null);
        is("חפש קובץ חוזה שכירות", null);
        is("פתח את המסמך תהילים", null);
    }

    @Test public void inside() {
        is("באיזה מסמך כתוב הסכם שכירות", "INSIDE kind=1 text=הסכם שכירות");
        is("חפש בקבצי PDF את המילים ערב קבלן", "INSIDE kind=1 exts=1 text=ערב קבלן");
        is("חפש בתוך הקבצים חשבון חשמל", "INSIDE kind=1 text=חשבון חשמל");
        is("חפש במסמכים את המילה ארנונה", "INSIDE kind=1 text=ארנונה");
        is("מצא קובץ שכתוב בו ערב קבלן", "INSIDE kind=1 text=ערב קבלן");
        is("קבצים עם המילה ארנונה", "INSIDE kind=1 text=ארנונה");
    }

    @Test public void copyMove() {
        is("העתק את הקובץ חוזה לכרטיס", "COPY kind=0 words=[חוזה] to=@card");
        is("העבר את התמונות מהיום לתיקיית שמחות", "MOVE kind=2+ days=1@31.12.2026 to=שמחות");
        is("תעביר את הקובץ מכתב לרב לכרטיס הזיכרון", "MOVE kind=0 words=[מכתב, לרב] to=@card");
        is("העבר את כל התמונות מתיקיית הורדות לכרטיס", "MOVE kind=2+ all in=@download to=@card");
        is("העתק את תיקיית שמחות לכרטיס", "COPY kind=4 in=שמחות to=@card");
        is("העתק את הקובץ חוזה", "COPY kind=0 words=[חוזה]");
        list("העתק את השני לכרטיס", "COPY kind=0 pick=[1] to=@card");
        list("העבר אותו להורדות", "MOVE kind=0 pick=[-2] to=@download");
        list("תעביר את כולם לתיקיית חתונה של דוד", "MOVE kind=0 all to=חתונה של דוד");
        is("העתק את השני לכרטיס", null);
        is("תעביר שיר", null);
        is("העבר את השיר הבא", null);
        is("העתק את התשובה", null);
        is("תעביר לי את השיחה", null);
    }

    @Test public void delete() {
        is("מחק את הקובץ חוזה ישן", "DELETE kind=0 words=[חוזה, ישן]");
        is("מחק את הקובץ השני", "DELETE kind=0 pick=[1]");
        is("מחק את כל התמונות", "DELETE kind=2+ all");
        is("מחק את תיקיית זמני", "DELETE kind=4 in=זמני");
        is("מחק את הסרטונים מהחודש שעבר", "DELETE kind=3+ days=30@1.11.2026");
        list("מחק את השני והשלישי", "DELETE kind=0+ pick=[1, 2]");
        list("מחק את 1, 3 ו-5", "DELETE kind=0+ pick=[0, 2, 4]");
        list("מחק קבצים 2 עד 4", "DELETE kind=0+ pick=[1, 2, 3]");
        list("מחק את האחרון", "DELETE kind=0 pick=[-1]");
        list("מחק את התזכורת השנייה", null);
        list("מחק את הפתק", null);
        is("מחק את התזכורת", null);
        is("מחק את השני", null);
        is("מחק את השעון המעורר", null);
        is("הסר חלב מהרשימה", null);
    }

    @Test public void rename() {
        list("שנה את השם לחוזה חדש", "RENAME kind=0 pick=[-2] name=חוזה חדש");
        is("שנה את השם לחוזה חדש", null);
        is("שנה את השם של הקובץ חוזה להסכם", "RENAME kind=0 words=[חוזה] name=הסכם");
        is("שנה את השם של הקובץ מכתב לרב לחוזה", "RENAME kind=0 words=[מכתב, לרב] name=חוזה");
        list("שנה את השם של השני לחוזה לדירה", "RENAME kind=0 pick=[1] name=חוזה לדירה");
        is("שנה את שם הקובץ חוזה להסכם", "RENAME kind=0 words=[חוזה] name=הסכם");
        is("תקרא לקובץ חוזה בשם הסכם", "RENAME kind=0 words=[חוזה] name=הסכם");
    }

    @Test public void undo() {
        is("בטל את המחיקה", "UNDO kind=0 text=בטל את המחיקה");
        is("בטל את ההעברה", "UNDO kind=0 text=בטל את ההעברה");
        is("שחזר את הקובץ שמחקתי", "UNDO kind=0 text=שחזר את הקובץ שמחקתי");
        is("הצג את סל המחזור", "TRASH kind=0");
        is("רוקן את סל המחזור", "EMPTY kind=0");
        is("החזר את מספר 2 מהסל", "RESTORE kind=0 pick=[1]");
        is("תחזיר את הקובץ חוזה מסל המחזור", "RESTORE kind=0 words=[חוזה]");
        is("עצור את הפעולה", "STOP kind=0");
        is("כמה נשאר להעתקה", "STATE kind=0");
        list("פתח את השלישי", "OPEN kind=0 pick=[2]");
        list("מחק מספר 3", "DELETE kind=0 pick=[2]");
        list("העתק את מספר 2 לכרטיס הזיכרון", "COPY kind=0 pick=[1] to=@card");
        list("שנה את השם של מספר 2 לחוזה חדש", "RENAME kind=0 pick=[1] name=חוזה חדש");
        is("פתח את השלישי", null);
        list("פתח את וואטסאפ", null);
        is("בטל את התזכורת", null);
        is("בטל", null);
    }

    @Test public void notOurs() {
        for (String s : new String[]{"תצלם תמונה", "פתח את התמונה האחרונה", "הצג את התזכורות", "מה יש לי היום", "מה יש היום", "פתח את יומן", "תפתח את וואטסאפ",
                "תשנה את השעון לשבע", "חפש בספרים אבות", "תוסיף קבצים לרשימה", "פתח קבצים", "תרשום פתק להעביר קבצים", "העתק", "תזכיר לי למחוק קבצים", "מה בתמונה"})
            assertNull(s + " -> " + p(s, false), p(s, false));
    }
}
