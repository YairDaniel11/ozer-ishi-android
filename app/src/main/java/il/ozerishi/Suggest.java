package il.ozerishi;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * "לא הבנתי" חכם יותר: 2-3 בקשות מוכרות שדומות למה שנאמר.
 * דמיון פשוט: מילים משותפות (אחרי הורדת ו/ה/ב/ל/ש/מ בתחילת מילה) ושגיאה של אות אחת.
 * כל בקשה ברשימה בטוחה ללחיצה: שאלה, או בקשה שעונה בשאלת המשך (למשל "תזכיר לי" שואל מתי).
 */
final class Suggest {
    private Suggest() { }

    /** {הבקשה שתישלח, מילים נוספות שמתאימות לה}. */
    static final String[][] KNOWN = {
            {"מה השעה", "שעה עכשיו זמן"},
            {"מה התאריך העברי", "תאריך היום יום עברי לועזי חודש"},
            {"מה פרשת השבוע", "פרשה שבת קריאה תורה"},
            {"זמני היום", "זמנים הלכה תפילה שחרית מנחה ערבית"},
            {"מתי השקיעה", "שקיעה שמש ערב"},
            {"סוף זמן קריאת שמע", "שמע קריאת זמן סוף"},
            {"מתי הדלקת נרות", "נרות שבת כניסת הדלקה"},
            {"מתי יוצאת שבת", "יציאת צאת מוצאי שבת"},
            {"מתי ראש חודש", "חודש ראש"},
            {"כמה ימים לפסח", "חג חגים מועד פורים חנוכה סוכות שבועות ימים"},
            {"ספירת העומר", "עומר ספירה"},
            {"מה הדף היומי", "דף גמרא תלמוד שיעור לימוד"},
            {"תהילים יומי", "תהילים פרק מזמור"},
            {"בוקר טוב", "סיכום יומי היום בוקר"},
            {"כמה סוללה", "סוללה בטריה טעינה"},
            {"מי התקשר", "שיחות שיחה התקשרו"},
            {"שיחות שלא נענו", "פספסתי שיחה נענו"},
            {"יש לי הודעות חדשות", "הודעות הודעה סמס"},
            {"מה יש לי היום", "יומן פגישות אירועים לוח"},
            {"מה התזכורות", "תזכורות תזכורת"},
            {"תזכיר לי", "תזכיר להזכיר תזכורת"},
            {"תעיר אותי", "שעון מעורר להעיר השכמה"},
            {"טיימר", "טיימר דקות"},
            {"מה רשמתי", "פתקים פתק רשמתי"},
            {"הצג את רשימת הקניות", "קניות רשימה סופר"},
            {"רשימת הספרים", "ספרים ספר אוצריא ספרי"},
            {"איך לחפש בספרים", "חיפוש ספרים אוצריא"},
            {"איפה אני", "מיקום מקום עיר"},
            {"כמה זה 5 מייל בקילומטרים", "המרה יחידות מייל קילומטר ליטר גרם מעלות"},
            {"מה התאריך העברי של 5 במרץ", "המרת תאריך לועזי עברי"},
            {"הדלק פנס", "פנס אור"},
            {"מצב שקט", "שקט השתק צלצול רטט"},
            {"כמה מקום פנוי", "מקום אחסון זיכרון"},
            {"עזרה", "עזרה אפשר יודע"},
    };

    private static String stem(String w) {
        String s = w;
        while (s.length() > 3 && "והבלשמ".indexOf(s.charAt(0)) >= 0) s = s.substring(1);
        return s.replace('ך', 'כ').replace('ם', 'מ').replace('ן', 'נ').replace('ף', 'פ').replace('ץ', 'צ');
    }

    private static final Set<String> STOP = new HashSet<>(java.util.Arrays.asList(
            "את", "של", "על", "מה", "לי", "אני", "זה", "יש", "אם", "גם", "רק", "עם", "בבקשה", "תגיד", "אותי", "לו", "לה", "כמה", "מי"));

    private static List<String> words(String s) {
        List<String> out = new ArrayList<>();
        for (String w : s.split("\\s+")) {
            if (w.length() < 2 || STOP.contains(w)) continue;
            out.add(stem(w));
        }
        return out;
    }

    /** דמיון בין 0 ל-1: כמה ממילות המשתמש נמצאות בבקשה המוכרת. */
    static double score(List<String> q, String known) {
        if (q.isEmpty()) return 0;
        List<String> k = words(known);
        double sum = 0;
        for (String a : q) {
            double best = 0;
            for (String b : k) {
                if (a.equals(b)) best = 1;
                else if (a.length() >= 3 && b.length() >= 3 && (a.startsWith(b) || b.startsWith(a))) best = Math.max(best, 0.7);
                else if (a.length() >= 3 && Contacts.editDistance(a, b) <= 1) best = Math.max(best, 0.6);
            }
            sum += best;
        }
        return sum / q.size();
    }

    /** עד max בקשות דומות (הטובות קודם), רק מעל סף. */
    static List<String> closest(String t, int max) {
        return closest(t, max, null);
    }

    /** extra = עוד בקשות אפשריות (השמות של "פקודות שלי"), שנבדקות יחד עם הרשימה הקבועה. */
    static List<String> closest(String t, int max, List<String> extra) {
        List<String> q = words(t);
        final List<String> out = new ArrayList<>();
        final List<Double> scores = new ArrayList<>();
        List<String[]> all = new ArrayList<>(java.util.Arrays.asList(KNOWN));
        if (extra != null) for (String e : extra) if (e != null && e.trim().length() > 0) all.add(new String[]{e.trim(), ""});
        for (String[] e : all) {
            if (out.contains(e[0])) continue;
            double s = score(q, e[0] + " " + e[1]);
            if (s < 0.45) continue;
            int pos = 0;
            while (pos < scores.size() && scores.get(pos) >= s) pos++;
            scores.add(pos, s);
            out.add(pos, e[0]);
        }
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /** efrul-port: typo - הדמיון הגבוה ביותר לבקשה מוכרת (או לשם של "פקודה שלי"): האם גרסה מתוקנת שווה הצעה. */
    static double bestScore(String t, List<String> extra) {
        List<String> q = words(t);
        double best = 0;
        for (String[] e : KNOWN) best = Math.max(best, score(q, e[0] + " " + e[1]));
        if (extra != null) for (String e : extra) if (e != null) best = Math.max(best, score(q, e));
        return best;
    }

    /** הבקשה בלי רווחים ובלי אותיות סופיות, להשוואה של המשפט כולו. */
    static String fold(String s) {
        return s.replaceAll("[\\s\"'.,?!-]", "").replace('ך', 'כ').replace('ם', 'מ').replace('ן', 'נ').replace('ף', 'פ').replace('ץ', 'צ');
    }

    static int distance(String a, String b) {
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + c);
            }
            int[] x = prev; prev = cur; cur = x;
        }
        return prev[b.length()];
    }

    /**
     * בקשה מוכרת שכמעט זהה למה שנאמר (אות אחת, או שתיים בבקשה ארוכה) - ורק אחת כזו: מפעילים אותה ישר
     * במקום "לא הבנתי, אולי התכוונת". "מתי השקיע" במקום "מתי השקיעה" (מהיומן, 17.12.2026). null = אין.
     */
    static String nearExact(String t) {
        String f = fold(t);
        if (f.length() < 6) return null;
        String hit = null;
        for (String[] e : KNOWN) {
            String k = fold(e[0]);
            if (k.length() < 6 || k.equals(f) || Math.abs(k.length() - f.length()) > 2) continue;
            int d = distance(f, k);
            int max = Math.min(k.length(), f.length()) >= 12 ? 2 : 1;
            if (d > max) continue;
            if (hit != null) return null; // שתי אפשרויות - לא מנחשים
            hit = e[0];
        }
        return hit;
    }
}
