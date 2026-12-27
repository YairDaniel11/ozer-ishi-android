package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "שמירת סדרים" (il.ozerishi.sedarim): "סדר ב", "למדתי שעתיים סדר ג", "הגעתי לסדר א בתשע ועשרה", "יצאתי מסדר ב", "מה רשום היום בסדרים".
 * החוזה - docs/ecosystem.md, פרק 2. בקשה נרשמת רק כשכל המילים שבה מוכרות: "סדר נשים", "ליל הסדר" ו"בסדר" אינם רישום.
 * החלק הטהור (parse, pick) נבדק ב-SedarimTest.
 */
final class Sedarim {
    private Sedarim() {
    }

    static final String PKG = "il.ozerishi.sedarim", NAME = "שמירת סדרים";

    enum Kind { ARRIVE, LEAVE, BACK, TODAY, UNDO, ABSENT, STUDY, PAY, WHICH, ADD }

    static final class Req {
        Kind kind;
        /** 0 = א, 1 = ב...; -1 = לא נאמר, או שנאמר חלק יום. */
        int index = -1;
        /** "בוקר", "צהריים", "ערב" או null. */
        String part;
        /** "HH:mm", או null = עכשיו. */
        String time;
        boolean excused;
        /** "איחור רבע שעה": כמה דקות אחרי תחילת הסדר. 0 = לא נאמר. */
        int late;
        /** STUDY: "today" / "yesterday" / "week" / "month". PAY: "month" / "last_month". */
        String period;
        /** PAY: שם הכולל כפי שנאמר, או null = כל הכוללים. */
        String kollel;
        /** כמה ימים אחורה: 0 = היום, 1 = אתמול. */
        int back;
        /** רק "סדר ב", בלי פועל. */
        boolean bare;
        /** ADD: כמה דקות נלמדו. 0 = לא נאמר, ושואלים. */
        int minutes;
        /** ADD: סדר שנאמר בשם אחר ("למדתי שעה שישי"), או null. */
        String named;
        /** ADD: אות הסדר לא נשמעה טוב ("סדר מת"). */
        boolean unclear;
    }

    private static final String[] LETTERS = {"א|אלף|ראשון|הראשון", "ב|בי|בית|בט|שני|השני", "ג|גימל|שלישי|השלישי", "ד|דלת|רביעי|הרביעי"};
    private static final Pattern SEDER = Pattern.compile("(?:^|(?<= ))(?:[ושל]?[בלמה]|לה|בה|מה|ש|ו)?סדר ("
            + LETTERS[0] + "|" + LETTERS[1] + "|" + LETTERS[2] + "|" + LETTERS[3] + "|(?:ה)?בוקר|(?:אחר |אחרי )?(?:ה)?צהריי?ם|(?:ה)?ערב)(?= |$)");
    private static final Set<String> ARRIVE = set("הגעתי הגעה ההגעה נכנסתי כניסה באתי התחלתי הגענו שהגעתי שנכנסתי שבאתי הייתי נוכח נוכחות");
    private static final Set<String> LEAVE = set("יצאתי יציאה היציאה סיימתי גמרתי עזבתי שיצאתי שסיימתי הלכתי");
    private static final Set<String> BACK = set("חזרתי חזרה חזרנו שחזרתי מההפסקה");
    private static final Set<String> LATE = set("איחרתי איחור באיחור שאיחרתי מאחר");
    private static final Set<String> EXCUSED = set("מאושר מאושרת באישור מוצדק מוצדקת אושר ההסעה הסעה בהסעה מההסעה");
    private static final Set<String> ABSENT = set("חיסרתי חיסור נעדרתי החסרתי הפסדתי פספסתי פיספסתי היעדרות העדרות חסר חסרתי");
    private static final Set<String> FILL = set("לי את תרשום רשום תרשמי תכתוב כתוב תסמן סמן תדווח דווח תוסיף תכניס לדווח בבקשה עכשיו כעת זה הוא היה היום של על עם בגלל אני כבר רק הרגע ממש שוב");

    private static final Set<String> STUDY = set("סכם תסכם סיכום תעשה חשב תחשב תגיד תראה הצג תציג כמה מה מהו מהן לי את סך הסך סכום כל הכל הכול הכולל בסך כולל שעות השעות שעה זמן הזמן לימוד הלימוד לימודים "
            + "למדתי שלמדתי היום השבוע החודש אתמול בפועל עד עכשיו של בסדרים הסדרים בכל אני יש היה היו בשמירת סדרים ביחד יחד נטו");
    private static final Pattern PAY = Pattern.compile("^(?:אז )?(?:כמה|מה|מהו|תגיד|חשב|תחשב|סכם|תסכם|תראה|הצג|תציג|צפי)(?= )"),
            GET = Pattern.compile("(?:^| )(?:לקבל|אקבל|מקבל|שאקבל|מגיע|יגיע|יוצא|יצא|מרוויח|ארוויח|ירד|צפי|הצפי|תשלום|התשלום|משכורת|המשכורת|מלגה|המלגה|מלגת|מילגה|המילגה|שכר|השכר)(?= |$)"),
            KOLLEL = Pattern.compile("(?:^| )(?:ב|מ|מה|ל|ה|של ה)?(כוללים|כולל)(?= |$)(.*)$"),
            WHEN_PAY = Pattern.compile("(?:^| )(?:ב?ה?חודש (?:שעבר|הקודם|הזה|הנוכחי)|החודש|עד עכשיו|עד היום|היום|סך הכל|בסך הכל|לי|שלי|אני|אמור|אמורה|ביחד|יחד|לקבל|כסף)(?= |$)");

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    private static final String[] DAYS = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
    private static final Pattern DAY = Pattern.compile("(?:^| )(?:(?:של |[בל])?(אתמול|שלשום|אמש)|לפני (יומיים|יום|שלושה ימים|ארבעה ימים|חמישה ימים|שישה ימים|שבוע)|ביום (ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)(?: (?:שעבר|האחרון))?"
            + "|(?:ב|ה|ב?מוצאי )(שבת)(?: (?:שעברה|האחרונה))?|(?:ב|ה)(שישי)(?: (?:שעבר|האחרון))?|ב?ליל (שישי|שבת))(?= |$)");

    /** {הבקשה בלי היום, כמה ימים אחורה}. "ביום שני" = יום שני האחרון שעבר. "בשבת" במוצאי שבת = היום. "בליל שבת" = יום שישי בערב. */
    static Object[] day(String t, Calendar now) {
        Matcher m = DAY.matcher(t);
        if (!m.find()) return new Object[]{t, 0};
        int n;
        if (m.group(1) != null) n = m.group(1).equals("שלשום") ? 2 : 1;
        else if (m.group(2) != null) n = m.group(2).equals("יום") ? 1 : m.group(2).equals("יומיים") ? 2 : m.group(2).equals("שבוע") ? 7 : 3 + Arrays.asList("שלושה", "ארבעה", "חמישה", "שישה").indexOf(m.group(2).split(" ")[0]);
        else {
            String d = m.group(3) != null ? m.group(3) : m.group(4) != null ? m.group(4) : m.group(5) != null ? m.group(5) : m.group(6);
            n = (now.get(Calendar.DAY_OF_WEEK) - 1 - Arrays.asList(DAYS).indexOf(d) + (m.group(6) != null ? 1 : 0) + 7) % 7;
            if (n == 0 && (m.group(6) != null || !d.equals("שבת"))) n = 7;
            if (n == 0) return new Object[]{(t.substring(0, m.start()) + " " + t.substring(m.end())).replaceAll("\\s+", " ").trim(), 0};
        }
        return new Object[]{(t.substring(0, m.start()) + " " + t.substring(m.end())).replaceAll("\\s+", " ").trim(), n};
    }

    /** מה שנשמע במקום אות הסדר: "סדר מת" הוא "סדר ב" (ניסיון 25.12.2026). שואלים איזה, ולא מנחשים. */
    private static final Pattern UNCLEAR = Pattern.compile("^(?:ה)?סדר(?: (?:מת|בת|בד|בר|בה|בא|וו|ו|פה|פ|מה|מ|את|אה|עלה|לה|על|גם|גימ|גמל|דה|דל|נו|ניה|טוב לי|הזה|של היום))?$");

    /** t = אחרי normalize. question = הבקשה נגמרה בסימן שאלה. null = לא על שמירת סדרים. */
    static Req parse(String t, boolean question, Calendar now) {
        t = t.replaceAll("['\"]", "").replaceAll("[,.]+(?= |$)", "").replaceAll("\\s+", " ").trim();
        boolean app = t.matches(".*(?:שמירת (?:ה)?סדרים|(?<![א-ת])[בלמ]?(?:ה)?סדרים(?![א-ת])).*");
        Req r = new Req();
        if (UNCLEAR.matcher(t).matches() && !question) {
            r.kind = Kind.WHICH;
            r.bare = true;
            return r;
        }
        if (!question) {
            Req add = add(t, now);
            if (add != null) return add;
        }
        // "לא הייתי אתמול סדר ג": היום יוצא מהמשפט. בסיכומים "אתמול" הוא תקופה, ונשאר
        if (!t.matches("^(?:סכם|תסכם|סיכום|תעשה|חשב|תחשב|כמה|סך) .*")) {
            Object[] d = day(t, now);
            if (!t.equals(d[0]) && (app || SEDER.matcher((String) d[0]).find() || ((String) d[0]).matches(".*(?:^| )(?:ב|ל|מ)?(?:ה)?כולל$"))) {
                t = (String) d[0];
                r.back = (Integer) d[1];
            }
        }
        // "לא הייתי היום בכולל", "חיסרתי אתמול": בלי איזה סדר - שואלים
        if (!SEDER.matcher(t).find() && t.matches("^(?:לא (?:הייתי|הגעתי|באתי)|חיסרתי|נעדרתי|החסרתי|פספסתי|תרשום חיסור|רשום חיסור|חיסור)(?: היום)? (?:ב|ל|את )?(?:ה)?(?:כולל|סדר|סדרים)(?: היום)?$") && !question) {
            r.kind = Kind.ABSENT;
            return r;
        }
        if (t.matches("^(?:תבטל|בטל|ביטול|תמחק|מחק)(?: את)?(?: כל)? .*")) {
            Matcher m = SEDER.matcher(t);
            boolean named = m.find();
            if (!named && !app || !t.matches(".*(?:רישום|הגעה|יציאה|כניסה).*")) return null;
            r.kind = Kind.UNDO;
            if (named) where(r, m.group(1));
            return r;
        }
        if (app && t.matches("^(?:מה|מתי|תראה|תציג|הצג|הראה|האם|איזה|אילו).*(?:רשום|נרשם|רשמתי|רשומים|הגעתי|יצאתי|היום|היה).*")) {
            r.kind = Kind.TODAY;
            return r;
        }
        Matcher m = SEDER.matcher(t);
        boolean named = m.find();
        // "סכם לי את סך שעות הלימוד היום", "כמה למדתי החודש בסדר ב"
        String q = named ? (t.substring(0, m.start()) + " " + t.substring(m.end())).replaceAll("\\s+", " ").trim() : t;
        if (q.matches("^(?:סכם|תסכם|סיכום|תעשה|חשב|תחשב|תגיד|תראה|הצג|תציג|כמה|מה|מהו|סך) .*") && q.matches(".*(?:לימוד|למדתי).*") && STUDY.containsAll(Arrays.asList(q.split(" ")))) {
            r.kind = Kind.STUDY;
            r.period = q.contains("אתמול") ? "yesterday" : q.contains("השבוע") ? "week" : q.contains("החודש") ? "month" : "today";
            if (named) where(r, m.group(1));
            return r;
        }
        // בלי לומר איזה סדר: האפליקציה סוגרת את זה שפתוח עכשיו
        if (!named && t.matches("^(?:(?:תרשום|רשום|תסמן|סמן)(?: לי)? )?(?:ש?יצאתי|יציאה) (?:מהסדר|מהכולל)(?: עכשיו)?$") && !question) {
            r.kind = Kind.LEAVE;
            return r;
        }
        if (!named) return pay(t);
        where(r, m.group(1));
        String rest = (t.substring(0, m.start()) + " " + t.substring(m.end())).replaceAll("\\s+", " ").trim();
        if (rest.isEmpty()) {
            if (r.index < 0) return null; // "סדר ערב" לבד - לא ברור
            r.kind = question ? Kind.TODAY : Kind.ARRIVE;
            r.bare = true;
            return r;
        }
        if (rest.matches("^(?:מתי|באיזה שעה|באיזו שעה|האם|מה)(?: (?:הגעתי|יצאתי|נכנסתי|רשום|נרשם|רשמתי|רשומה|ההגעה|היציאה|היום|לי|על|של|הייתי))+$")) {
            r.kind = Kind.TODAY;
            return r;
        }
        boolean no = false, late = false;
        Kind kind = null;
        StringBuilder left = new StringBuilder();
        for (String w : rest.split(" ")) {
            if (w.equals("לא")) no = true;
            else if (ABSENT.contains(w)) kind = Kind.ABSENT;
            else if (ARRIVE.contains(w)) kind = kind == null ? Kind.ARRIVE : kind;
            else if (LEAVE.contains(w)) kind = Kind.LEAVE;
            else if (BACK.contains(w)) kind = Kind.BACK;
            else if (LATE.contains(w)) late = true;
            else if (EXCUSED.contains(w)) r.excused = true;
            else if (!FILL.contains(w)) left.append(left.length() > 0 ? " " : "").append(w);
        }
        // "סדר ב מאושר" בלי פועל, או "תוסיף סדר ב" - לא ברור מה לרשום
        if (kind == null && !late) return null;
        if (kind == null) kind = Kind.ARRIVE;
        if (late && left.length() > 0) r.late = minutes(left.toString());
        if (left.length() > 0 && r.late == 0 && (r.time = time(left.toString(), r.back > 0 ? night(now) : now)) == null) return null;
        // ביום שעבר אין "השעה האחרונה שעברה": סדר א הוא בבוקר, והאחרים אחרי הצהריים
        if (r.back > 0 && r.time != null && !left.toString().matches(".*(?:בוקר|צהריי?ם|ערב|לילה|לפני|\\b1[3-9]:|\\b2\\d:|\\b0\\d:).*")) {
            int h = Integer.parseInt(r.time.substring(0, 2)) % 12;
            r.time = String.format(Locale.ROOT, "%02d", r.index == 0 && h >= 6 ? h : h + 12) + r.time.substring(2);
        }
        if (question) kind = Kind.TODAY;
        else if (no) {
            if (late || kind != Kind.ARRIVE) return null;
            kind = Kind.ABSENT;
        }
        r.kind = kind;
        return r;
    }

    private static final Set<String> LEARN = set("למדתי שלמדתי למדנו לימוד לימודים ללמוד");
    private static final Set<String> SAT = set("ישבתי הייתי שישבתי שהייתי");
    private static final Set<String> ADD_FILL = set("לי את תרשום רשום תרשמי תכתוב כתוב תסמן סמן תדווח דווח תוסיף הוסף תוסיפי תכניס בבקשה עכשיו כעת היום היה היו של זמן אני כבר עוד רק בערך בסך הכל הכול סך כ ב ל בשמירת סדרים שמירת "
            + "בסדר לסדר סדר הסדר גמיש הגמיש בכולל בבוקר בערב בלילה בצהריים בצהרים אחר אחרי הצהריים הצהרים הבוקר הערב הלילה");
    private static final Pattern UNCLEAR_SEDER = Pattern.compile("(?:^| )[בל]?סדר (?:מת|בת|בד|בר|בה|בא|וו|פה|מה|אה|גם|גמל|דה|דל)$"),
            FROM_TO = Pattern.compile("(?:^| )(?:מ-?|משעה |מהשעה )(\\S.*?) (?:ו?עד) (?:השעה |שעה )?(.+)$");

    /** זמן לימוד בלי שעות, לסדר גמיש: "למדתי שעתיים סדר ג", "תוסיף לסדר ג ארבעים דקות", "למדתי בשבת שלוש שעות". null = לא זה. */
    private static Req add(String t, Calendar now) {
        Object[] d = day(t, now);
        String s = ((String) d[0]).replaceAll("רבעי השעה", "רבעי שעה").replaceAll("(?<= |^)(\\S+) (וחצי|ורבע) שעות(?= |$)", "$1 שעות $2");
        Req r = new Req();
        r.kind = Kind.ADD;
        r.back = (Integer) d[1];
        Matcher m = SEDER.matcher(s);
        boolean named = m.find();
        if (named) {
            where(r, m.group(1));
            s = (s.substring(0, m.start()) + " " + s.substring(m.end())).replaceAll("\\s+", " ").trim();
        } else if ((m = UNCLEAR_SEDER.matcher(s)).find()) {
            r.unclear = true;
            s = s.substring(0, m.start()).trim();
        }
        // "סדר ג שעתיים" - רק משך, וזה מספיק. בלי משך צריך "למדתי"
        List<String> w = new ArrayList<>(Arrays.asList(s.split(" ")));
        for (int i = 0; i < w.size() && r.minutes == 0; i++) {
            if (i > 0 && w.get(i - 1).matches("לפני|בעוד|אחרי|בשעה|עד|כל")) continue;
            String[] x = w.toArray(new String[0]);
            int[] used = {0};
            int n = HebNum.duration(x, i, used);
            if (n == 0 && x[i].matches("(?:של|במשך|כ|ב|ל)-?\\S+")) {
                x[i] = x[i].replaceFirst("^[כבל]-?", "");
                n = x[i].isEmpty() ? 0 : HebNum.duration(x, i, used);
            }
            if (n <= 0) continue;
            if (n > 24 * 60) return null;
            r.minutes = n;
            for (int k = 0; k < used[0]; k++) w.remove(i);
        }
        if (r.minutes == 0 && (m = FROM_TO.matcher(s)).find()) {
            r.minutes = between(m.group(1), m.group(2), now);
            if (r.minutes == 0) return null;
            w = new ArrayList<>(Arrays.asList(s.substring(0, m.start()).trim().split(" ")));
        }
        boolean learn = false, sat = false;
        StringBuilder left = new StringBuilder();
        for (String x : w) {
            if (LEARN.contains(x)) learn = true;
            else if (SAT.contains(x)) sat = true;
            else if (x.equals("לא") || ARRIVE.contains(x) || LEAVE.contains(x) || BACK.contains(x) || LATE.contains(x) || ABSENT.contains(x)) return null;
            else if (!x.isEmpty() && !x.equals("במשך") && !ADD_FILL.contains(x)) left.append(left.length() > 0 ? " " : "").append(x);
        }
        if (!learn && !named) return null;
        if (r.minutes == 0 && (!learn || !named || !t.matches(".*(?:^| )ש?למד(?:תי|נו)(?= |$).*"))) return null;
        if (left.length() == 0) return r;
        // שם אחר של סדר, שנבדק מול מה שהוגדר: רק כשנאמר גם "למדתי" וגם כמה
        if (named || r.minutes == 0 || !t.matches(".*(?:^| )ש?למד(?:תי|נו)(?= |$).*")) return null;
        r.named = left.toString();
        return r;
    }

    /** "תשע", "אחת עשרה וחצי" -> דקות ביניהן, עד 12 שעות. 0 = לא שעות. */
    private static int between(String a, String b, Calendar now) {
        int x = clock(a, now), y = clock(b, now);
        return x < 0 || y < 0 ? 0 : (y - x + 1440) % 720;
    }

    private static int clock(String s, Calendar now) {
        Matcher m = Pattern.compile("^(\\d{1,2})(?:[:.](\\d{2}))?$").matcher(s);
        if (m.find()) return Integer.parseInt(m.group(1)) > 23 ? -1 : Integer.parseInt(m.group(1)) * 60 + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2)));
        HebNum.When w = HebNum.parseWhen("בשעה " + s, now, true);
        return w == null || w.rest.trim().length() > 0 ? -1 : w.at.get(Calendar.HOUR_OF_DAY) * 60 + w.at.get(Calendar.MINUTE);
    }

    /** ביום שעבר כל השעות כבר עברו. */
    private static Calendar night(Calendar now) {
        Calendar c = (Calendar) now.clone();
        c.set(Calendar.HOUR_OF_DAY, 23);
        c.set(Calendar.MINUTE, 59);
        return c;
    }

    /** "כמה אני אמור לקבל החודש בכולל", "מה המלגה שלי מכולל אור יעקב". null = לא על הכולל. */
    private static Req pay(String t) {
        if (!PAY.matcher(t).find() || !GET.matcher(t).find()) return null;
        Matcher k = KOLLEL.matcher(t);
        boolean kollel = k.find();
        // "כולל" הוא גם "עם": רק עם אות שימוש ("בכולל"), ברבים, או כשמדובר במלגה
        if (!kollel ? !t.matches(".*מי?לג.*") : k.group(1).equals("כולל") && k.group().trim().startsWith("כולל")) return null;
        Req r = new Req();
        r.kind = Kind.PAY;
        r.period = t.matches(".*חודש (?:שעבר|הקודם).*") ? "last_month" : "month";
        if (kollel && k.group(1).equals("כולל")) {
            String n = WHEN_PAY.matcher(WHEN_PAY.matcher(" " + k.group(2).trim()).replaceAll("")).replaceAll("").trim();
            if (n.length() > 1) r.kollel = n;
        }
        return r;
    }

    /** "רבע שעה", "של 10 דקות", "בעשר דקות" -> דקות. 0 = לא משך. */
    private static int minutes(String s) {
        s = s.replaceFirst("^ב-?(?=[א-ת\\d]+ (?:דקות|דקה|שעה))", "").trim();
        String[] w = s.split(" ");
        int[] used = {0};
        int n = HebNum.duration(w, 0, used);
        return used[0] == w.length && n < 12 * 60 ? n : 0;
    }

    private static void where(Req r, String s) {
        for (int i = 0; i < LETTERS.length; i++) if (s.matches(LETTERS[i])) {
            r.index = i;
            return;
        }
        r.part = s.contains("בוקר") ? "בוקר" : s.contains("ערב") ? "ערב" : "צהריים";
    }

    /** "בתשע ועשרה", "9:10", "לפני רבע שעה" -> "HH:mm". שעה בלי חלק יום היא האחרונה שכבר עברה. null = לא זמן, או עתיד. */
    static String time(String s, Calendar now) {
        if (s.matches("^(?:בעוד|עוד|מחר|מחרתיים) .*")) return null;
        Calendar c;
        if (s.startsWith("לפני ")) {
            HebNum.When w = HebNum.parseWhen("בעוד " + s.substring(5), now);
            if (w == null || w.rest.trim().length() > 0) return null;
            c = (Calendar) now.clone();
            c.setTimeInMillis(2 * now.getTimeInMillis() - w.at.getTimeInMillis());
            if (c.get(Calendar.DAY_OF_YEAR) != now.get(Calendar.DAY_OF_YEAR)) return null;
            return String.format(Locale.ROOT, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        }
        Matcher clock = Pattern.compile("^(?:בשעה |ב-?)?\\s*(\\d{1,2})(?:[:.](\\d{2}))?$").matcher(s);
        int h, min;
        boolean part = s.matches(".*(?:בוקר|צהריי?ם|ערב|לילה).*");
        if (clock.find()) {
            h = Integer.parseInt(clock.group(1));
            min = clock.group(2) == null ? 0 : Integer.parseInt(clock.group(2));
            if (h > 23 || min > 59) return null;
            part = h > 12 || clock.group(1).startsWith("0");
        } else {
            HebNum.When w = HebNum.parseWhen(s, now, true);
            if (w == null || w.rest.trim().length() > 0) return null;
            h = w.at.get(Calendar.HOUR_OF_DAY);
            min = w.at.get(Calendar.MINUTE);
        }
        int at = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        if (!part) {
            int late = (h % 12 + 12) * 60 + min, early = h % 12 * 60 + min;
            h = late <= at ? h % 12 + 12 : h % 12;
            if (late > at && early > at) return null;
        } else if (h * 60 + min > at) return null;
        return String.format(Locale.ROOT, "%02d:%02d", h, min);
    }

    /** המקום ברשימת הסדרים של האפליקציה ({שם, שעת התחלה} לפי הסדר ביום), או -1. */
    static int pick(Req r, List<String[]> l) {
        int found = -1;
        for (int i = 0; i < l.size(); i++) {
            String n = l.get(i)[0].replaceAll("['\"׳״]", "").trim();
            Matcher m = SEDER.matcher(n);
            Req x = new Req();
            if (m.find()) where(x, m.group(1));
            if (r.index >= 0 ? x.index == r.index : n.replace("צהרים", "צהריים").contains(r.part)) return i;
        }
        if (r.index >= 0) return r.index < l.size() ? r.index : -1;
        for (int i = 0; i < l.size(); i++) {
            if (!l.get(i)[1].matches("\\d{1,2}:\\d{2}")) continue;
            int h = Integer.parseInt(l.get(i)[1].split(":")[0]);
            if (!r.part.equals(h < 12 ? "בוקר" : h < 17 ? "צהריים" : "ערב")) continue;
            if (found >= 0) return -1;
            found = i;
        }
        return found;
    }

    // ---------- האפליקציה ----------

    static boolean installed(Context c) {
        Boolean fake = Phone.testHas(PKG);
        return fake != null ? fake : Link.installed(c, PKG);
    }

    /** תשובה, או הסבר בעברית ב-error. */
    static Link.Result call(Context c, String method, Object... kv) {
        if (!Link.available(c, PKG)) return new Link.Result(false, OLD, null);
        try {
            Bundle b = c.getContentResolver().call(Uri.parse("content://" + PKG + ".link"), method, null, Link.args(kv));
            if (b == null) return new Link.Result(false, NAME + " לא ענתה.", null);
            boolean ok = b.getBoolean("ok", false);
            String err = b.getString("error");
            if (!ok) Files.log("Link " + PKG + "/" + method + ": " + err);
            return new Link.Result(ok, ok ? null : err == null || err.isEmpty() ? NAME + " לא ענתה." : "unsupported".equals(err) ? OLD : err, b);
        } catch (SecurityException e) {
            Files.log("Link " + PKG + "/" + method + ": " + e);
            return new Link.Result(false, NAME + " והעוזר לא מאותו מקור (חתימה שונה), ולכן הם לא מתחברים.", null);
        } catch (Throwable t) {
            Files.log("Link " + PKG + "/" + method + ": " + t);
            return new Link.Result(false, "לא הצלחתי לפנות ל" + NAME + ": " + Files.why(t), null);
        }
    }

    private static final String OLD = "הגרסה של " + NAME + " שמותקנת עוד לא מתחברת לעוזר. צריך לעדכן אותה.";

    /** הבקשה בוצעה או נענתה. null = לא על שמירת סדרים. */
    static AssistantBase.Reply handle(Assistant a, String t, String raw) {
        AssistantBase.Reply r = answer(a, t, raw);
        if (r != null) r.sure = true;
        return r;
    }

    private static AssistantBase.Reply answer(final Assistant a, String t, String raw) {
        final Context c = a.ctx;
        Req r = parse(t, raw.trim().endsWith("?"), Calendar.getInstance());
        if (r == null) return null;
        if (!installed(c)) {
            if (r.bare || (r.kind == Kind.ABSENT || r.kind == Kind.ADD) && r.index < 0 && r.part == null) return null;
            return AssistantBase.fail("בשביל זה צריך את האפליקציה \"" + NAME + "\", והיא לא מותקנת.");
        }
        if (r.kind == Kind.ADD && api(c) < 3) {
            if (r.named != null) return null;
            return open(c, new AssistantBase.Reply("הגרסה של " + NAME + " שמותקנת לא מקבלת זמן לימוד בלי שעות, וצריך לעדכן אותה לגרסה 1.3. לא רשמתי כלום."));
        }
        if (r.kind != Kind.ADD && (r.kind == Kind.ABSENT || r.back > 0) && !past(c)) {
            return open(c, new AssistantBase.Reply((r.kind == Kind.ABSENT ? "הגרסה של " + NAME + " שמותקנת לא מקבלת חיסור מהעוזר, וצריך לעדכן אותה לגרסה 1.2." : "הגרסה של " + NAME + " שמותקנת מקבלת מהעוזר רק את היום, וצריך לעדכן אותה לגרסה 1.2.")
                    + " לא רשמתי כלום. אפשר לרשום בתוכה."));
        }
        String date = r.back > 0 ? date(r.back) : null;
        if (r.kind == Kind.ADD) return add(c, r, date);
        if (r.kind == Kind.TODAY) return today(c, date, r.back);
        if (r.kind == Kind.WHICH || r.kind == Kind.ABSENT && r.index < 0 && r.part == null) return which(c, r, date);
        if (r.kind == Kind.PAY) return pay(c, r);
        String id = null;
        if (r.index >= 0 || r.part != null) {
            Link.Result all = call(c, "sedarim", "date", date);
            if (!all.ok) return open(c, AssistantBase.fail(all.error));
            List<JSONObject> l = all.list();
            List<String[]> names = new ArrayList<>();
            StringBuilder said = new StringBuilder();
            for (JSONObject o : l) {
                names.add(new String[]{o.optString("name"), o.optString("start")});
                said.append(said.length() > 0 ? ", " : "").append(o.optString("name"));
            }
            int i = pick(r, names);
            if (i < 0) return open(c, AssistantBase.fail(l.isEmpty() ? "עוד לא הוגדרו סדרים ב" + NAME + "." : "לא מצאתי את הסדר הזה. מוגדרים: " + said + "."));
            id = l.get(i).optString("id");
        }
        if (r.kind == Kind.STUDY) return study(c, id, r.period);
        Link.Result x = r.kind == Kind.UNDO ? call(c, "undo", "seder", id)
                : r.kind == Kind.ABSENT ? call(c, "absent", "seder", id, "date", date)
                : r.kind == Kind.BACK ? call(c, "back", "seder", id, "time", r.time, "date", date)
                : r.kind == Kind.LEAVE ? call(c, "leave", "seder", id, "time", r.time, "date", date)
                : call(c, "arrive", "seder", id, "time", r.time, "date", date, "late_minutes", r.late > 0 ? r.late : null, "excused", r.excused);
        if (!x.ok && r.kind == Kind.BACK && "no_leave".equals(x.str("code"))) return noLeave(a, id, x.str("name"), date);
        if (!x.ok) return open(c, AssistantBase.fail(x.error));
        AssistantBase.Reply out = new AssistantBase.Reply(text(r.kind, x.str("time"), (int) x.num("late"), x.data.getBoolean("excused"), x.data.getBoolean("already"), r.excused, x.str("what")));
        out.title = x.str("name") + (r.back > 0 ? " · " + ago(r.back) : "");
        String closed = x.str("closed");
        if (closed != null && closed.length() > 0) out.text += "\n" + closed + " עוד היה פתוח, ונסגר.";
        if (r.kind != Kind.UNDO && (!x.data.getBoolean("already") || r.excused)) out.act(AssistantBase.Action.Kind.ASK, "ביטול הרישום", "בטל את הרישום האחרון בשמירת סדרים");
        return open(c, out);
    }

    /** חזרה בלי יציאה: השאלה בנוסח שהמשתמש כתב (24.12.2026), ו"כן" פותח את היום הזה באפליקציה. */
    private static AssistantBase.Reply noLeave(final Assistant a, String id, String name, String date) {
        final Intent edit = new Intent(PKG + ".action.EDIT_DAY").setPackage(PKG).putExtra("seder", id).putExtra("add", "mid");
        if (date != null) edit.putExtra("date", date);
        final Intent i = edit.resolveActivity(a.ctx.getPackageManager()) != null ? edit : Link.launch(a.ctx, PKG);
        AssistantBase.Reply r = new AssistantBase.Reply("לא זוהתה יציאה באמצע " + (name == null || name.isEmpty() ? "הסדר" : name)
                + ". האם תרצה לעבור לאפליקציית שמירת סדרים ולסמן מתי יצאת ומתי חזרת?");
        if (i == null) return r;
        a.pendingLater = new AssistantBase.Later() {
            @Override public AssistantBase.Reply run() {
                return new AssistantBase.Reply("פותח את " + NAME + ".").act(AssistantBase.Action.Kind.INTENT, null, AssistantBase.uri(i));
            }
        };
        return r.act(AssistantBase.Action.Kind.CONFIRM, "כן, לעבור", null).act(AssistantBase.Action.Kind.CANCEL, "לא", null);
    }

    /** שמירת סדרים שמכירה חיסור וימים שעברו. גרסה ישנה הייתה מתעלמת מהתאריך, ורושמת על היום. */
    private static boolean past(Context c) {
        return api(c) >= 2;
    }

    private static int api(Context c) {
        Link.Result x = call(c, "info");
        return x.ok ? (int) x.num("api") : 0;
    }

    private static final String NO_FLEX = "זמן לימוד בלי שעות נרשם רק בסדר גמיש, ועוד אין כזה. אפשר להגדיר ב" + NAME + ": הגדרות, הסדר, סוג, \"גמיש\".";

    /** השם של סדר, כמו שהוא נשמע: בלי גרשיים ובלי "סדר" בהתחלה. */
    static String plain(String n) {
        return n.replaceAll("['\"׳״]", "").replaceAll("[-־]", " ").replaceAll("\\s+", " ").trim().replaceFirst("^[בל]?ה?סדר ", "");
    }

    /** "למדתי שעתיים סדר ג". רק סדר גמיש: בסדר בשעות קבועות צריך הגעה ויציאה. */
    private static AssistantBase.Reply add(Context c, Req r, String date) {
        Link.Result all = call(c, "sedarim", "date", date);
        if (!all.ok) return open(c, AssistantBase.fail(all.error));
        List<JSONObject> l = all.list(), flex = new ArrayList<>();
        List<String[]> names = new ArrayList<>();
        for (JSONObject o : l) {
            names.add(new String[]{o.optString("name"), o.optString("start")});
            if (o.optBoolean("flexible")) flex.add(o);
        }
        JSONObject to = null;
        if (r.named != null) {
            for (JSONObject o : l) if (plain(o.optString("name")).equals(plain(r.named))) to = o;
            if (to == null && r.named.matches("\\d") && Integer.parseInt(r.named) >= 1 && Integer.parseInt(r.named) <= flex.size()) to = flex.get(Integer.parseInt(r.named) - 1);
            if (to == null) return null; // "למדתי שעתיים נגינה" - לא על הסדרים
        } else if (r.index >= 0 || r.part != null) {
            int i = pick(r, names);
            if (i >= 0) to = l.get(i);
        }
        if (to != null && !to.optBoolean("flexible")) {
            AssistantBase.Reply no = new AssistantBase.Reply(to.optString("name") + " הוא סדר בשעות קבועות, ורושמים בו מתי הגעת ומתי יצאת. לא רשמתי כלום.");
            no.title = to.optString("name");
            return open(c, no);
        }
        if (flex.isEmpty()) return open(c, new AssistantBase.Reply(NO_FLEX));
        String day = r.back == 0 ? "" : r.back == 1 ? " אתמול" : r.back == 2 ? " שלשום" : " לפני " + (r.back == 7 ? "שבוע" : new String[]{"שלושה", "ארבעה", "חמישה", "שישה"}[r.back - 3] + " ימים");
        if (to == null && (flex.size() > 1 || r.unclear || r.index >= 0 || r.part != null)) {
            AssistantBase.Reply q = new AssistantBase.Reply("לאיזה סדר לרשום " + hours(r.minutes) + (r.back > 0 ? " " + ago(r.back) : "") + "?");
            q.title = NAME;
            for (int i = 0; i < flex.size() && i < 9; i++) q.choices.add(new AssistantBase.Action(AssistantBase.Action.Kind.ASK, flex.get(i).optString("name"), "למדתי " + said(r.minutes) + day + " סדר גמיש " + (i + 1)));
            return q;
        }
        if (to == null) to = flex.get(0);
        if (r.minutes == 0) {
            AssistantBase.Reply q = new AssistantBase.Reply("כמה זמן למדת" + (r.back > 0 ? " " + ago(r.back) : "") + "?");
            q.title = to.optString("name");
            for (int n : new int[]{30, 60, 90, 120, 180}) q.choices.add(new AssistantBase.Action(AssistantBase.Action.Kind.ASK, n == 30 ? "חצי שעה" : n == 90 ? "שעה וחצי" : hours(n), "למדתי " + said(n) + day + " סדר גמיש " + (flex.indexOf(to) + 1)));
            return q;
        }
        Link.Result x = call(c, "add", "seder", to.optString("id"), "minutes", r.minutes, "date", date);
        if (!x.ok) return open(c, AssistantBase.fail(x.error));
        AssistantBase.Reply out = new AssistantBase.Reply(added((int) x.num("minutes"), (int) x.num("total")));
        out.title = x.str("name") + (r.back > 0 ? " · " + ago(r.back) : "");
        out.act(AssistantBase.Action.Kind.ASK, "ביטול הרישום", "בטל את הרישום האחרון בשמירת סדרים");
        return open(c, out);
    }

    static String added(int minutes, int total) {
        return "נרשם לימוד של " + hours(minutes) + "." + (total > minutes ? " יחד עם מה שכבר נרשם: " + hours(total) + "." : "");
    }

    /** משך בנוסח ש-parse קורא בחזרה. */
    static String said(int min) {
        int h = min / 60, m = min % 60;
        return h == 0 ? m + " דקות" : (h == 1 ? "שעה" : h + " שעות") + (m == 0 ? "" : " ו-" + m + " דקות");
    }

    static String date(int back) {
        Calendar d = Calendar.getInstance();
        d.add(Calendar.DAY_OF_MONTH, -back);
        return String.format(Locale.ROOT, "%04d-%02d-%02d", d.get(Calendar.YEAR), d.get(Calendar.MONTH) + 1, d.get(Calendar.DAY_OF_MONTH));
    }

    static String ago(int back) {
        return back == 0 ? "היום" : back == 1 ? "אתמול" : back == 2 ? "שלשום" : back == 7 ? "לפני שבוע" : "לפני " + back + " ימים";
    }

    /** "סדר" בלי איזה: בחירה מהסדרים שהוגדרו. */
    private static AssistantBase.Reply which(Context c, Req r, String date) {
        Link.Result all = call(c, "sedarim", "date", date);
        List<JSONObject> l = all.list();
        if (!all.ok || l.isEmpty()) return open(c, AssistantBase.fail(all.ok ? "עוד לא הוגדרו סדרים ב" + NAME + "." : all.error));
        boolean absent = r.kind == Kind.ABSENT;
        AssistantBase.Reply q = new AssistantBase.Reply(absent ? "באיזה סדר לא היית " + ago(r.back) + "?" : "הגעה לאיזה סדר?");
        q.title = NAME;
        String day = r.back == 0 ? "" : r.back == 1 ? " אתמול" : r.back == 2 ? " שלשום" : r.back == 7 ? " לפני שבוע" : null;
        if (day == null) return open(c, AssistantBase.fail("באיזה סדר? אפשר לומר למשל \"לא הייתי אתמול בסדר א\"."));
        for (int i = 0; i < l.size() && i < LETTERS.length; i++) {
            String n = l.get(i).optString("name"), letter = LETTERS[i].split("\\|")[0];
            q.choices.add(new AssistantBase.Action(AssistantBase.Action.Kind.ASK, n, absent ? "לא הייתי" + day + " בסדר " + letter : "הגעתי לסדר " + letter));
        }
        return q;
    }

    static String hours(int min) {
        int h = min / 60, m = min % 60;
        String a = h == 0 ? "" : h == 1 ? "שעה" : h == 2 ? "שעתיים" : h + " שעות", b = m == 0 ? "" : m == 1 ? "דקה" : m + " דקות";
        return a.isEmpty() ? b.isEmpty() ? "0 דקות" : b : b.isEmpty() ? a : a + " ו-" + b;
    }

    private static AssistantBase.Reply study(Context c, String id, String period) {
        Link.Result x = call(c, "study", "seder", id, "period", period);
        if (!x.ok) return open(c, AssistantBase.fail(x.error));
        int total = (int) x.num("minutes");
        StringBuilder b = new StringBuilder();
        for (JSONObject o : x.list()) b.append(b.length() > 0 ? "\n" : "").append(o.optString("name")).append(": ").append(hours(o.optInt("minutes"))).append(o.optBoolean("open") ? ", עוד לא סומנה יציאה" : "");
        String when = "yesterday".equals(period) ? "אתמול" : "week".equals(period) ? "השבוע" : "month".equals(period) ? "החודש" : "היום";
        AssistantBase.Reply r = new AssistantBase.Reply(b.length() > 0 ? b.toString() : "לא סומנו סדרים " + when + ".");
        r.title = when + " · " + hours(total);
        r.speech = b.length() > 0 ? "למדת " + when + " " + hours(total) + "." : r.text;
        return open(c, r);
    }

    static String shekels(double v) {
        return (v == Math.rint(v) ? String.format(Locale.US, "%,d", (long) v) : String.format(Locale.US, "%,.2f", v)) + " ₪";
    }

    private static AssistantBase.Reply pay(Context c, Req q) {
        Link.Result x = call(c, "pay", "kollel", q.kollel, "period", q.period);
        List<JSONObject> l = x.list();
        if (!x.ok) {
            AssistantBase.Reply r = AssistantBase.fail("no_kollel".equals(x.str("code")) && !l.isEmpty() ? "לא מצאתי כולל בשם \"" + q.kollel + "\". באיזה כולל?" : x.error);
            if ("no_kollel".equals(x.str("code"))) for (JSONObject o : l)
                r.choices.add(new AssistantBase.Action(AssistantBase.Action.Kind.ASK, o.optString("kollel"), "כמה אני אמור לקבל " + ("last_month".equals(q.period) ? "בחודש שעבר" : "החודש") + " בכולל " + o.optString("kollel")));
            return open(c, r);
        }
        StringBuilder b = new StringBuilder();
        double total = 0;
        for (JSONObject o : l) {
            total += o.optDouble("amount", 0);
            b.append(b.length() > 0 ? "\n\n" : "").append(o.optString("kollel")).append(": ").append(shekels(o.optDouble("amount", 0)));
            JSONArray lines = o.optJSONArray("lines");
            for (int i = 0; lines != null && i < lines.length(); i++) b.append("\n• ").append(lines.optString(i));
            JSONArray notes = o.optJSONArray("notes");
            for (int i = 0; notes != null && i < notes.length(); i++) b.append('\n').append(notes.optString(i));
        }
        if (l.isEmpty()) return open(c, new AssistantBase.Reply("עוד לא הוגדר תשלום של כולל ב" + NAME + "."));
        AssistantBase.Reply r = new AssistantBase.Reply(b + "\n\nזה צפי לפי מה שסומן עד עכשיו, ולא סכום סופי.");
        r.title = "צפי " + ("last_month".equals(q.period) ? "לחודש שעבר" : "לחודש") + " · " + shekels(total);
        final Intent more = new Intent(PKG + ".action.FORECAST").setPackage(PKG);
        r.speech = "הצפי הוא " + shekels(total).replace(" ₪", " שקלים").replace(",", "") + ".";
        if (more.resolveActivity(c.getPackageManager()) == null) return open(c, r);
        return r.act(AssistantBase.Action.Kind.INTENT, "הפירוט המלא", AssistantBase.uri(more));
    }

    static String text(Kind k, String time, int late, boolean excused, boolean already, boolean asked, String what) {
        String at = time == null || time.isEmpty() ? "" : " ב-" + time;
        if (k == Kind.UNDO) return ("leave".equals(what) ? "היציאה" + at + " בוטלה." : "back".equals(what) ? "החזרה" + at + " בוטלה." : "absent".equals(what) ? "החיסור בוטל." : "add".equals(what) ? "זמן הלימוד בוטל." : "excuse".equals(what) ? "הסימון \"מאושר\" בוטל." : "ההגעה" + at + " בוטלה.");
        if (k == Kind.ABSENT) return already ? "כבר רשום חיסור. לא שיניתי." : "נרשם חיסור.";
        if (k == Kind.LEAVE) return already ? "כבר רשומה יציאה" + at + ". לא שיניתי." : "נרשמה יציאה" + at + ".";
        if (k == Kind.BACK) return already ? "כבר רשומה חזרה" + at + ". לא שיניתי." : "נרשמה חזרה" + at + ".";
        String lateText = late <= 0 ? "" : " איחור של " + (late == 1 ? "דקה" : late + " דקות") + (excused ? ", מאושר." : ".");
        if (already) return "כבר רשומה הגעה" + at + "." + (asked && excused ? " סימנתי אותה כמאושרת." : " לא שיניתי.");
        return "נרשמה הגעה" + at + "." + lateText;
    }

    private static AssistantBase.Reply today(Context c, String date, int back) {
        Link.Result x = call(c, "today", "date", date);
        if (!x.ok) return open(c, AssistantBase.fail(x.error));
        StringBuilder b = new StringBuilder();
        for (JSONObject o : x.list()) {
            String in = o.optString("arrive"), out = o.optString("leave");
            int late = o.optInt("late");
            b.append(b.length() > 0 ? "\n" : "").append(o.optString("name")).append(": ")
                    .append(in.isEmpty() ? o.optBoolean("absent") ? "חיסור" : o.optBoolean("flexible") ? o.optInt("minutes") > 0 ? "לימוד " + hours(o.optInt("minutes")) : "לא נרשם לימוד" : "לא רשומה הגעה" : "הגעה " + in + (late > 0 ? ", איחור " + late + " דק'" + (o.optBoolean("excused") ? " (מאושר)" : "") : ""))
                    .append(out.isEmpty() ? "" : ", יציאה " + out);
        }
        AssistantBase.Reply r = new AssistantBase.Reply(b.length() > 0 ? b.toString() : back > 0 ? "לא נרשם כלום " + ago(back) + "." : "עוד לא נרשם כלום היום.");
        r.title = NAME + " · " + ago(back);
        return open(c, r);
    }

    private static AssistantBase.Reply open(Context c, AssistantBase.Reply r) {
        Intent i = Link.launch(c, PKG);
        if (i != null) r.act(AssistantBase.Action.Kind.INTENT, "פתח", AssistantBase.uri(i));
        return r;
    }
}
