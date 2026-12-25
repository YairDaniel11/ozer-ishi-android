package il.ozerishi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** אפליקציית "ספרים": מה מובן כהמשך קריאה, פירוש, סימניות ותוכן, ומה נשאר לשאר הכללים. */
public class SeforimAppTest {
    private static String p(String t) {
        SeforimApp.Req r = SeforimApp.parse(AssistantBase.normalize(t));
        return r == null ? "-" : r.kind + (r.q.isEmpty() ? "" : " [" + r.q + "]") + (r.author == null ? "" : " " + r.author);
    }

    private static void all(String[][] l) {
        StringBuilder bad = new StringBuilder();
        for (String[] x : l) if (!x[1].equals(p(x[0]))) bad.append("\n").append(x[0]).append(" -> ").append(p(x[0])).append(" (צריך ").append(x[1]).append(")");
        assertEquals("", bad.toString());
    }

    @Test public void goesOnReading() {
        all(new String[][]{
                {"תמשיך לקרוא", "LAST"}, {"המשך לקרוא", "LAST"}, {"תמשיך לקרוא בספר", "LAST"}, {"בוא נמשיך לקרוא", "LAST"}, {"אני רוצה להמשיך לקרוא", "LAST"},
                {"תמשיך את הקריאה", "LAST"}, {"תמשיך לקרוא מאיפה שעצרתי", "LAST"}, {"תמשיך לקרוא מהמקום שעצרתי בו", "LAST"}, {"תמשיך לקרוא מהמקום האחרון", "LAST"},
                {"תפתח את הספר שקראתי", "LAST"}, {"פתח את הספר האחרון", "LAST"}, {"תפתח לי את הספר האחרון שקראתי", "LAST"}, {"תחזור לספר", "LAST"}, {"תחזור לספר שקראתי אתמול", "LAST"},
                {"תחזור למקום שעצרתי בספר", "LAST"}, {"תפתח את המקום שעצרתי בו", "LAST"}, {"תפתח את הספר שאני קורא", "LAST"}, {"תמשיך בספר", "LAST"}, {"תפתח את הספר שהתחלתי לקרוא", "LAST"},
                {"איפה עצרתי", "WHERE"}, {"איפה עצרתי בספר", "WHERE"}, {"איפה הפסקתי לקרוא", "WHERE"}, {"באיזה פרק עצרתי", "WHERE"}, {"איפה אני אוחז בספר", "WHERE"}, {"מה קראתי", "WHERE"}, {"איזה ספר קראתי", "WHERE"},
                {"מה הספר האחרון שקראתי", "WHERE"}, {"מה קראתי לאחרונה", "RECENT"}, {"הספרים האחרונים", "RECENT"}, {"תראה לי את הספרים האחרונים שקראתי", "RECENT"}, {"אילו ספרים קראתי", "RECENT"},
        });
    }

    @Test public void marksContentsAndScreens() {
        all(new String[][]{
                {"הסימניות שלי", "MARKS"}, {"הסימניות שלי בספרים", "MARKS"}, {"תפתח את הסימניות", "MARKS"}, {"תראה לי את הסימניות שלי", "MARKS"}, {"אילו סימניות יש לי", "MARKS"}, {"רשימת הסימניות", "MARKS"}, {"הסימניות בספרים", "MARKS"},
                {"תוכן העניינים של משנה ברכות", "CONTENTS [משנה ברכות]"}, {"תפתח את תוכן העניינים של ספר שמות", "CONTENTS [שמות]"}, {"אילו פרקים יש במסכת שבת", "CONTENTS [מסכת שבת]"},
                {"הורדת ספרים", "DOWNLOADS"}, {"אני רוצה להוריד ספרים", "DOWNLOADS"}, {"איך מורידים ספרים", "DOWNLOADS"}, {"תוריד לי עוד ספרים", "DOWNLOADS"},
                {"פתח את אפליקציית ספרים", "LIBRARY"}, {"תפתח את אפליקציית הספרים", "LIBRARY"},
        });
    }

    @Test public void commentaries() {
        all(new String[][]{
                {"פירוש רש\"י על שמות יג", "COMMENT [שמות יג] רש\"י"}, {"מה אומר ברטנורא על אבות פרק א", "COMMENT [אבות פרק א] ברטנורא"}, {"מה רש\"י אומר על שמות יג", "COMMENT [שמות יג] רש\"י"},
                {"תפתח את הפירוש של הרמב\"ן על בראשית א", "COMMENT [בראשית א] רמב\"ן"}, {"איך מפרש הספורנו את דברים ו", "COMMENT [דברים ו] ספורנו"}, {"תראה לי מה אומר רש\"י על שמות", "-"},
                {"פתח שמות יג עם רש\"י", "COMMENT [שמות יג] רש\"י"}, {"שמות יג עם פירוש רש\"י", "COMMENT [שמות יג] רש\"י"}, {"פירוש על תהילים קיט", "COMMENT [תהילים קיט]"},
                {"תפתח מפרשים על שמות יג", "COMMENT [שמות יג]"}, {"אילו פירושים יש על שמות", "COMMENTS [שמות]"}, {"מפרשים על ברכות", "COMMENTS [ברכות]"}, {"על שמות יג תביא לי רש\"י", "COMMENT [שמות יג] רש\"י"}, {"שמות יג רש\"י", "COMMENT [שמות יג] רש\"י"}, {"בשמות יג מה אומר רש\"י", "COMMENT [שמות יג] רש\"י"}, {"תביא לי את אבן עזרא לבראשית א", "COMMENT [בראשית א] אבן עזרא"},
                {"מי מפרש את שמות", "COMMENTS [שמות]"}, {"איזה מפרשים יש לי על ברכות דף ב", "COMMENTS [ברכות דף ב]"},
        });
    }

    private static String u(String t, boolean app) {
        Understand.World w = new Understand.World();
        w.seforimApp = app;
        java.util.List<Understand.Guess> g = Understand.read(t, w);
        for (Understand.Guess x : g) if (x.conf >= Understand.RUN && x.intent.startsWith("books_") && !x.intent.equals("books_search") && !x.intent.equals("books_list")) {
            assertEquals(x.canon, true, SeforimApp.parse(AssistantBase.normalize(x.canon)) != null);
            return x.intent;
        }
        return "-";
    }

    /** ניסוחים שהכללים לא מכירים, בכל סדר - רק כשהאפליקציה מותקנת. */
    @Test public void otherWords() {
        StringBuilder bad = new StringBuilder();
        for (String[] x : new String[][]{
                {"את הספר שקראתי אתמול תפתח לי", "books_last"}, {"אני רוצה לדעת איפה עצרתי בספר שלי", "books_where"}, {"תראה לי איפה הפסקתי לקרוא", "books_last"}, {"אפשר לחזור לספר שהייתי בו", "books_last"},
                {"בא לי להמשיך את הספר", "books_last"}, {"יש לי סימניות", "books_marks"}, {"תעבור לסימניות", "books_marks"}, {"תוציא לי את הסימניות ששמרתי בספרים", "books_marks"}, {"תקפיץ לי את הספר האחרון", "books_last"},
                {"בספר איפה הפסקתי אתמול", "books_where"}, {"חפש בספרים מים אחרונים", "-"}, {"תמחק את הסימניות", "-"}, {"תזכיר לי להמשיך לקרוא בספר", "-"}, {"תמשיך את השיר", "-"}, {"איזה ספר אתה קורא", "-"}, {"תחזיר את הספר למקום", "-"}, {"כמה ספרים יש לי", "-"}, {"איפה עצרתי את הרכב", "-"},
        }) {
            if (!u(x[0], true).equals(x[1])) bad.append("\n").append(x[0]).append(" -> ").append(u(x[0], true)).append(" ").append(Understand.read(x[0], new Understand.World()));
            if (!u(x[0], false).equals("-")) bad.append("\nבלי האפליקציה: ").append(x[0]);
        }
        assertEquals("", bad.toString());
    }

    /** נשארים כמו היום. */
    @Test public void notMine() {
        for (String t : new String[]{"פתח תהילים קיט", "חפש בספרים מים אחרונים", "רשימת הספרים", "רש\"י על שמות יג", "ברכות דף ב", "תמשיך", "המשך", "תמשיך לנגן", "תמשיך את השיר", "המשך הקלטה", "מה אמא אומרת על שבת",
                "פירוש המילה שמיטה", "מה הפירוש של שמיטה", "מה הפירוש של חלום על נחש", "מה אומר הרב על שבת שלום", "איפה עצרתי את הרכב", "איפה הייתי אתמול", "תוסיף סימנייה", "הוסף סימנייה להקלטה", "תוריד את הקול",
                "תוריד לי שיר", "מי כתב את הספר", "ספר לי סיפור", "ספר בדיחה", "תפתח את האפליקציה האחרונה", "תפתח את הקובץ האחרון", "תחזור למספר האחרון שהתקשר אליי", "מה קראתי לך", "קנה ספר", "תזכיר לי להחזיר את הספר",
                "תזכיר לי להמשיך לקרוא", "תקרא את ההודעה האחרונה", "תקרא לי את הפתק האחרון", "תפתח את הספר יונה", "פתח את ספר שמות", "מה כתוב על שבת", "תגיד לאבא שאני ממשיך לקרוא", "פתח ספר דברים פרק ו", "פתח רש\"י על שמות יג", "תראה לי את רש\"י על שמות יג", "רמב\"ן על בראשית א"})
            assertEquals(t, "-", p(t));
    }
}
