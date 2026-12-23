// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/Compound.java
package il.ozerishi;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * שתי בקשות במשפט: "תדליק פנס ותזכיר לי בעוד עשר דקות לכבות אותו", "מה השעה וכמה סוללה נשארה". בלי זה העוזר
 * קרא אותן כבקשה אחת, ושאר המשפט נכנס לפרטים ("אני מאחר ותתקשר לאמא" נשלח כהודעה). כאן חותכים לחלקים, ו-
 * {@link Assistant#multiStep} מריץ אותם לפי הסדר (כמו "ואז").
 *
 * חותכים רק לפני פועל מרשימה סגורה של פעולות לעוזר (או מילת שאלה), אחרי ו' החיבור, פסיק, נקודה, "ואז",
 * "ואחר כך", "וגם". לא לפני שם עצם ("חלב וביצים"), שם פועל ("ולהתקשר"), גוף ראשון ("ואגיע") או מילה אחרת
 * שמתחילה בת' ("תשעים ותשע", "לאבא ותמר", "ותתחילו בלעדיי"). לשון זכר בלבד (בלי צורות נקבה ורבים: "ותסגרו"
 * בתוך הודעה לקבוצה לא ייחתך).
 * לא חותכים בכלל: הגדרה של פקודה או כלל ("כשאני אומר...", "כש..."), "אל ת..." (לא ברור על מה חל ה"אל"), ובקשה
 * שמתחילה ב"בעוד" (הדחייה חלה על הכול, כמו קודם).
 * פונקציה טהורה (בלי אנדרואיד) - נבדקת ב-CompoundTest.
 */
final class Compound {
    private Compound() {}

    private static final String IMP = "שלח|התקשר|חייג|הדלק|כבה|נווט|הפעל|קבע|רשום|הוסף|שים|פתח|עצור|הקרא|תן|הגבר|הנמך|העבר|נגן|צלם|מחק|ספר|"
            + "אמור|הזכר|כוון|הורד|נעל|ענה|בדוק|מצא|הראה";
    private static final String[] FUT = ("תשלח תתקשר תחייג תדליק תכבה תנווט תפעיל תקבע תרשום תוסיף תשים תפתח תעצור תקריא תיתן תתן תגביר תנמיך "
            + "תעביר תנגן תצלם תמחק תספר תגיד תאמר תזכיר תכוון תוריד תנעל תענה תבדוק תמצא תראה תעשה תכתוב תקרא תחפש "
            + "תבטל תעלה תכניס תסגור תשמור תחזיר תעדכן תעיר תשמיע תחבר תנתק תדלג תמשיך תציג תשתיק תפסיק תחשב תמיר "
            + "תסמן תעבור תוציא תשנה תכין תבחר תשתף תצור תתחבר תתנתק תנקה תאפס").split(" ");
    private static final String QWORDS = "מה|כמה|מתי|איפה|האם";

    private static final Pattern CUT;
    /** חלק שמתחיל בטקסט חופשי (הודעה, פתק, תזכורת): מילת שאלה בהמשך היא כנראה חלק מהתוכן ("תשאל את אמא מה שלומה ומתי היא באה"). */
    private static final Pattern FREE_TEXT = Pattern.compile("^(שלח|תשלח|כתוב|תכתוב|רשום|תרשום|תזכיר|הזכר|תגיד|תאמר|תענה|ענה|תודיע|תשאל|שאל|וואטסאפ|סמס|פתק|הודעה)( |$)");
    /** "תגיד לי מה השעה ומה יש לי ביומן" - פנייה לעוזר, לא הודעה למישהו. */
    private static final Pattern TELL_ME = Pattern.compile("^(תגיד|תאמר) לי ");
    private static final Pattern QUESTION = Pattern.compile("^(" + QWORDS + ")( |$)");
    /** הגדרה של פקודה או כלל ("כשאני אומר לילה טוב, תעביר לשקט ותכבה את הפנס") - הבקשה כולה נשמרת, לא נחתכת. */
    private static final Pattern WHOLE = Pattern.compile("^(כש|אם |ברגע ש|כל פעם|בכל פעם|מעכשיו|כל יום|בכל יום|כל בוקר|בכל בוקר|כל ערב|בכל ערב|"
            + "תיצור פקודה|צור פקודה|תוסיף פקודה|הוסף פקודה|תגדיר פקודה|הגדר פקודה|תעשה ש|מי שאני אומר|מה שאני אומר|"
            + "(\\S+ ){0,3}אחרי ש|לפני ש|בעוד ).*"
            // "אל תתקשר לאמא ותדליק פנס": לא ברור על מה חל ה"אל" - לא חותכים
            + "|^(אל (?!תשכח|תיתן לי לשכוח|תתן לי לשכוח|תפריע)ת[א-ת]{2,}|לא (?!להפריע|לשכוח)ל[א-ת]{3,})( .*|$)");
    private static final String TRIM = "^[\\s,.?!;:]+|[\\s,.?!;:]+$";

    static {
        Set<String> forms = new LinkedHashSet<>();
        Collections.addAll(forms, FUT);
        List<String> sorted = new ArrayList<>(forms);
        // הארוך קודם, כדי ש"תתקשר" לא ייתפס כ"תתק..." של מילה קצרה יותר
        Collections.sort(sorted, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                return b.length() - a.length();
            }
        });
        StringBuilder alt = new StringBuilder();
        for (String f : sorted) alt.append(alt.length() > 0 ? "|" : "").append(f);
        String head = "(?:(?:" + alt + ")(?![א-ת])|(?:" + IMP + ")(?![א-ת])|(?:" + QWORDS + ")(?![א-ת]))";
        CUT = Pattern.compile("[?.!]\\s+(?=" + head + ")|\\s*,\\s*(?=" + head + ")|\\s+(?:ואחר כך|ואחרי זה|אחר כך|ואז|וגם)\\s+(?=" + head + ")|\\s+ו(?=" + head + ")");
    }

    /**
     * החלקים להרצה בזה אחר זה, או null = בקשה אחת. src = הבקשה כפי שנאמרה (עם פסיקים ונקודות), t = המנורמלת.
     * קודם {@link #split}; אם לא נחתכה - "ואז" / "אחר כך" לפני כל מילה ({@link AssistantBase#splitSteps}, כמו קודם:
     * "תקריא לי את ההודעות ואז את ההתראות").
     */
    static List<String> steps(String src, String t) {
        List<String> parts = split(src);
        if (parts.size() > 1 && parts.size() <= MAX_PARTS) return parts;
        if (parts.size() > MAX_PARTS) return null;
        return AssistantBase.splitSteps(t);
    }

    /** יותר מזה - כנראה לא רשימת בקשות (וגם ככה ארוך מדי להקריא בחזרה). כמו "ואז". */
    static final int MAX_PARTS = 4;

    /** החלקים של הבקשה לפי הסדר. חלק אחד = הבקשה לא נחתכה. */
    static List<String> split(String raw) {
        List<String> out = new ArrayList<>();
        String s = raw == null ? "" : raw.trim();
        if (s.isEmpty()) return out;
        String whole = AssistantBase.normalize(s);
        if (WHOLE.matcher(whole).matches() || SeforimAsk.isSearch(whole)) {
            out.add(s);
            return out;
        }
        Matcher m = CUT.matcher(s);
        int from = 0;
        while (m.find()) {
            String before = s.substring(from, m.start()).replaceAll(TRIM, "");
            String after = s.substring(m.end());
            if (before.isEmpty()) continue;
            // מילת שאלה אחרי בקשה של טקסט חופשי נשארת בתוכן שלה
            String nb = AssistantBase.normalize(before);
            if (QUESTION.matcher(after).find() && FREE_TEXT.matcher(nb).find() && !TELL_ME.matcher(nb).find()) continue;
            out.add(before);
            from = m.end();
        }
        String last = s.substring(from).replaceAll(TRIM, "");
        if (!last.isEmpty()) out.add(last);
        return out;
    }
}
