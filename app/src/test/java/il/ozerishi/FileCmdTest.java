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

    /** 31.12.2026: "זה יכול לעבוד גם עם מספר קבצים גדול שאגיד לו את השם של כל קובץ?" */
    @Test public void severalNames() {
        is("העבר את הקבצים חוזה, תקציב ורשימת קניות להורדות", "MOVE kind=0+ names=[חוזה תקציב ורשימת קניות] to=@download");
        is("מחק את הקבצים מים, אש", "DELETE kind=0+ names=[מים אש]");
        is("העתק את הקובץ חוזה ואת הקובץ תקציב לכרטיס", "COPY kind=0+ names=[חוזה, תקציב] to=@card");
        is("מחק את התמונות מהיום", "DELETE kind=2+ days=1@31.12.2026");
        is("מחק את קובצי ה-PDF", "DELETE kind=0+ exts=1");
        is("העתק את הקובץ מים ואש לכרטיס", "COPY kind=0 words=[מים, ואש] to=@card");
        String raw = "העבר את הקבצים חוזה, תקציב, ורשימת קניות להורדות";
        FileCmd c = FileCmd.parse(AssistantBase.normalize(raw), false, now());
        c.commas(raw);
        assertEquals("[חוזה, תקציב, ורשימת קניות]", c.names.toString());
        final java.util.List<java.io.File> all = new java.util.ArrayList<>();
        for (String n : new String[]{"חוזה.pdf", "תקציב.xlsx", "רשימת קניות.txt", "ורד.jpg", "הסכם שכירות.docx", "הסכם מכירה.docx"}) all.add(new java.io.File("/x/" + n));
        FileCmd.Match m = new FileCmd.Match() {
            @Override public int count(String name) { return FilesTalk.byName(all, name).size(); }
        };
        java.util.List<String> miss = new java.util.ArrayList<>();
        assertEquals("[חוזה, תקציב, רשימת קניות]", FileCmd.pieces(c.names, m, miss).toString());
        // בלי פסיקים, כמו בהכתבה
        assertEquals("[חוזה, תקציב, ורד]", FileCmd.pieces(java.util.Arrays.asList("חוזה תקציב ורד"), m, miss).toString());
        assertEquals("[]", miss.toString());
        assertEquals("[חוזה, תקציב]", FileCmd.pieces(java.util.Arrays.asList("חוזה", "מכתב ישן ותקציב", "אין כזה"), m, miss).toString());
        assertEquals("[מכתב ישן, אין כזה]", miss.toString());
        // "הסכם ישן" אינו "הסכם שכירות", ולא לוקחים אותו במקומו
        miss.clear();
        assertEquals("[חוזה]", FileCmd.pieces(java.util.Arrays.asList("חוזה", "ורשימת מתנות"), m, miss).toString());
        assertEquals("[רשימת מתנות]", miss.toString());
        assertEquals(2, FilesTalk.byName(all, "הסכם").size());
        assertEquals(1, FilesTalk.byName(all, "הסכם שכירות").size());
    }

    @Test public void heardWrong() {
        for (String s : new String[]{"ניצגת את תיקיית ההורדות", "מייצג את תיקיית ההורדות", "מציגת את התיקייה הורדות", "הציג לי את תיקיית ההורדות"}) is(s, "FOLDER kind=0 in=@download");
        for (String s : new String[]{"העלו קבצים חדשים הגיעו היום", "אלו קבצים הגיעו היום"}) is(s, s.contains("חדשים") ? "LIST kind=0+ days=1@31.12.2026" : "LIST kind=0+ days=1@31.12.2026");
        is("העברת קובץ חוזה לתיקי ההורדות", "MOVE kind=0 words=[חוזה] to=@download");
        is("העברת קובץ חוזה לתיקי התורדות", "MOVE kind=0 words=[חוזה] to=התורדות");
        assertEquals(FileCmd.DOWNLOAD, FileCmd.near("התורדות"));
        assertNull(FileCmd.near("חתונות"));
        assertNull(FileCmd.near("שמחות"));
        is("באיזה מסמך כתום הסכם שכירות", "INSIDE kind=1 text=הסכם שכירות");
        is("באיזה מסמך כתום", "INSIDE kind=0");
        is("שנה את שם הקובץ מים", "RENAME kind=0 words=[מים]");
        is("שנה את השם של הקובץ חוזה ישן", "RENAME kind=0 words=[חוזה, ישן]");
        assertEquals("תזכיר לי כל יום בשתיים לקחת ויטמין", AssistantBase.normalize("תזכיר לי כל יום משתיים לקחת ויטמין"));
        assertEquals("תזכיר לי כל יום משתיים עד שלוש ללמוד", AssistantBase.normalize("תזכיר לי כל יום משתיים עד שלוש ללמוד"));
        assertNull(p("העברת שיחה", false));
        assertNull(p("הנציג של התיקיות", false));
    }
}
