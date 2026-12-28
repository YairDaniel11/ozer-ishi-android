package il.ozerishi;

import java.util.Calendar;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** efrul-port: skills - "מה השעה בניו יורק": שעה בעיר או במדינה אחרת (בלי אינטרנט, לפי אזורי הזמן של הטלפון). */
final class WorldClock {
    private WorldClock() {
    }

    private static final String[][] PLACES = {
            {"ניו יורק|ניו-יורק|ניויורק|ארצות הברית|ארה\"ב|ארהב|אמריקה|מיאמי|וושינגטון|בוסטון|פילדלפיה|לייקווד|מונסי|ברוקלין|בורו פארק|וויליאמסבורג", "America/New_York"},
            {"לוס אנג'לס|לוס אנגלס|קליפורניה|סן פרנסיסקו|לאס וגאס", "America/Los_Angeles"},
            {"שיקגו|טקסס|יוסטון|דאלאס", "America/Chicago"},
            {"טורונטו|מונטריאול|קנדה", "America/Toronto"},
            {"מקסיקו", "America/Mexico_City"},
            {"ברזיל|סאו פאולו|ריו", "America/Sao_Paulo"},
            {"ארגנטינה|בואנוס איירס", "America/Argentina/Buenos_Aires"},
            {"לונדון|אנגליה|בריטניה|מנצ'סטר|גייטסהד|סטמפורד היל", "Europe/London"},
            {"פריז|צרפת|ליון|מרסיי", "Europe/Paris"},
            {"ברלין|גרמניה|פרנקפורט|מינכן", "Europe/Berlin"},
            {"אנטוורפן|בלגיה|בריסל", "Europe/Brussels"},
            {"אמסטרדם|הולנד", "Europe/Amsterdam"},
            {"שוויץ|ציריך|ז'נבה", "Europe/Zurich"},
            {"איטליה|רומא|מילאנו", "Europe/Rome"},
            {"ספרד|מדריד|ברצלונה", "Europe/Madrid"},
            {"וינה|אוסטריה", "Europe/Vienna"},
            {"פולין|ורשה|קרקוב", "Europe/Warsaw"},
            {"הונגריה|בודפשט", "Europe/Budapest"},
            {"אוקראינה|קייב|אומן|אודסה", "Europe/Kiev"},
            {"מוסקבה|רוסיה", "Europe/Moscow"},
            {"יוון|אתונה", "Europe/Athens"},
            {"טורקיה|איסטנבול", "Europe/Istanbul"},
            {"דובאי|איחוד האמירויות|אבו דאבי", "Asia/Dubai"},
            {"הודו|מומבאי|דלהי", "Asia/Kolkata"},
            {"תאילנד|בנגקוק", "Asia/Bangkok"},
            {"סין|בייג'ינג|שנגחאי|הונג קונג", "Asia/Shanghai"},
            {"יפן|טוקיו", "Asia/Tokyo"},
            {"אוסטרליה|סידני|מלבורן", "Australia/Sydney"},
            {"דרום אפריקה|יוהנסבורג", "Africa/Johannesburg"},
    };

    private static final Pattern ASK = Pattern.compile(
            "^(?:מה|כמה|איזו|איזה) (?:ה)?שעה(?: עכשיו)? (?:ב|ב-)(.+?)(?: עכשיו)?$|^(?:ה)?שעה (?:ב|ב-)(.+?)(?: עכשיו)?$|^מה השעון (?:ב|ב-)(.+)$");
    /** פתיחות שלא משנות את השאלה: "תגיד לי מה השעה בלונדון", "אתה יודע מה השעה בפריז". */
    private static final String LEAD = "^(?:(?:תגיד|תגידי|אמור|תאמר|תאמרי) לי |(?:אתה יודע|את יודעת|תבדוק|תבדקי) |(?:בבקשה|רגע) )+";
    private static final String ABROAD = "חו\"ל|חול|חוץ לארץ|חוצה לארץ|העולם|מקום אחר|ארץ אחרת|מדינה אחרת";

    /** "ניו יורק" -> שם אזור הזמן, או null. */
    static String zone(String place) {
        String p = place.trim().replaceFirst("^-", "");
        for (String[] e : PLACES) {
            if (p.matches("^(?:" + e[0] + ")$")) return e[1];
        }
        return null;
    }

    /** כותרת השאלה "באיזו עיר?": תשובה של שם מקום לבד ("לונדון") מובנת כהמשך שלה. */
    static final String ASK_TITLE = "שעה בעולם";

    private static AssistantBase.Reply whichPlace() {
        AssistantBase.Reply r = new AssistantBase.Reply("באיזו עיר או מדינה? למשל: \"מה השעה בניו יורק\", \"מה השעה בלונדון\".");
        r.title = ASK_TITLE;
        r.speech = "באיזו עיר? למשל, מה השעה בניו יורק.";
        return r;
    }

    /** המשך לשאלה "באיזו עיר?": "לונדון", "בלונדון", "בפריז" -> התשובה; null אם זה לא מקום מוכר. */
    static AssistantBase.Reply followUp(String t, long now) {
        String p = t.trim().replaceFirst("^(?:ב|ב-)(?=\\S)", "");
        if (zone(p) == null) p = t.trim();
        if (zone(p) == null) return null;
        return answer("מה השעה ב" + p, now);
    }

    /** תשובה לבקשה, או null אם זו לא שאלה על שעה במקום אחר / המקום לא מוכר. */
    static AssistantBase.Reply answer(String t, long now) {
        t = t.replaceFirst(LEAD, "").replaceFirst("( בבקשה| עכשיו)+$", "").trim();
        if (t.matches("^(?:(?:מה|תפתח|פתח|תראה|הראה|תפעיל|הפעל) (?:את )?)?(?:ה)?שעון (?:ה)?עולמי$|^(?:ה)?שעות בעולם$|^(?:מה|איזו|איזה) (?:ה)?שע(?:ה|ות) (?:ב|ב-)(?:" + ABROAD + ")$")) {
            return whichPlace();
        }
        Matcher m = ASK.matcher(t);
        if (!m.find()) return null;
        String place = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
        String z = zone(place);
        if (z == null && place.trim().matches("^(?:ה)?(?:" + ABROAD + ")$")) return whichPlace(); // "שעה בחו\"ל"
        if (z == null) return null;
        TimeZone tz = TimeZone.getTimeZone(z);
        Calendar there = Calendar.getInstance(tz);
        there.setTimeInMillis(now);
        Calendar here = Calendar.getInstance();
        here.setTimeInMillis(now);
        String hm = String.format(java.util.Locale.ROOT, "%d:%02d", there.get(Calendar.HOUR_OF_DAY), there.get(Calendar.MINUTE));
        int diffMin = (tz.getOffset(now) - TimeZone.getDefault().getOffset(now)) / 60000;
        String diff;
        if (diffMin == 0) diff = "כמו אצלנו";
        else {
            int h = Math.abs(diffMin) / 60, mm = Math.abs(diffMin) % 60;
            String amt = (h == 1 ? "שעה" : h == 2 ? "שעתיים" : h + " שעות") + (mm > 0 ? " ו-" + mm + " דקות" : "");
            if (h == 0) amt = mm + " דקות";
            diff = amt + (diffMin < 0 ? " אחרינו" : " לפנינו");
        }
        int dd = there.get(Calendar.DAY_OF_YEAR) - here.get(Calendar.DAY_OF_YEAR);
        String day = dd == 0 ? "" : (dd > 0 || dd < -300) ? ", כבר מחר" : ", עוד אתמול";
        AssistantBase.Reply r = new AssistantBase.Reply("השעה ב" + place.trim() + ": " + hm + day + " (" + diff + ").");
        r.speech = "ב" + place.trim() + " השעה " + hm + day + ".";
        return r;
    }
}
