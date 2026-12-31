package il.ozerishi;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * הבקשות לספרים: רשימה, הסבר איך מחפשים, וחיפוש בתוכן. טהור - נבדק ב-SeforimAskTest.
 * 21.12.2026: "תציג לי את רשימת הספרים", "איך אני יכול לחפש בספרים" ו"מים אחרונים חובה" קיבלו "לא הבנתי".
 */
final class SeforimAsk {
    private SeforimAsk() {}

    enum Kind { LIST, HOW, SEARCH }

    static final class Req {
        final Kind kind;
        final String q;   // SEARCH: מה לחפש; LIST: רק ספרים ששמם מכיל את זה (או "")

        Req(Kind kind, String q) {
            this.kind = kind;
            this.q = q == null ? "" : q.trim();
        }
    }

    /** "הספרים", "ספרי אוצריא", "ספרי הקודש", "מאגר הספרים", "אוצריא". */
    private static final String BOOKS = "(?:(?:ה)?ספרים(?: שלי| שלך| בטלפון| שבטלפון| באוצריא| של אוצריא| הקיימים| שיש לך| שיש)?"
            + "|(?:ה)?ספרי (?:אוצריא|זית|ה?קודש)|(?:ה)?מאגר(?: ה)?ספרים|(?:ה)?מאגר(?: של)? אוצריא|(?:ה)?ספרייה|(?:ה)?ספריה|אוצריא)";
    private static final String SHOW = "(?:(?:תציג|הצג|תציגי|תראה|הראה|תראי|תפתח|פתח|תפתחי|תן|תביא|תקרא|הקרא|תגיד|אני רוצה לראות|אפשר לראות)(?: לי)?(?: את)? )";

    /** חיפוש, גם כשההכתבה שמעה אותו קצת אחרת ("מחפש בספרים ..." - יומן 22.12.2026). */
    private static final String FIND_VERB = "(?:חפש|תחפש|תחפשי|חיפוש|לחפש|מחפש|מחפשת|אחפש|מצא|תמצא|למצוא|אני רוצה לחפש|אפשר לחפש)";
    /** "חפש בה ספרים", "תפתח מה ספרים" - כך ההכתבה שומעת "בספרים" (יומן 22.12.2026). */
    private static final Pattern MISHEARD = Pattern.compile("^(" + FIND_VERB + "|פתח|תפתח|תפתחי|קרא|תקרא|תקראי)( לי)? (?:בה|פה|מה|בא|בו|הב) ?(?:ה)?ספרים(?![א-ת])");

    static String heard(String t) {
        return MISHEARD.matcher(t).replaceFirst("$1$2 בספרים").replaceFirst("^(?:מחפש|מחפשת|אחפש) (?=ב?ספרים(?![א-ת]))", "חפש ");
    }

    /** הבקשה היא חיפוש בספרים: כל מה שאחרי "חפש בספרים" הוא מה לחפש, ולא בקשה נוספת ("חפש בספרים, מה זה ..."). */
    static boolean isSearch(String t) {
        return FIND.matcher(t.trim()).matches();
    }

    private static final Pattern ABOUT = Pattern.compile("^(?:(?:מה|מהו|מהי|מהם) )?(?:(?:זה|זו|זאת|הם|פירוש|הפירוש|המשמעות|משמעות)(?= ) ?)+(?:של )?(?:(?:ה)?(?:מילה|ביטוי|מושג|משפט) )?(.+)$"
            + "|^(?:את |על )?(?:ה)?(?:מילה|מילים|ביטוי|מושג|משפט|פסוק) (.+)$");

    /** "מה זה שמיטה", "מה הפירוש של המילה שמיטה" -> "שמיטה": מה לחפש כשהמשפט עצמו לא מופיע. null = אין מה לקצר. */
    static String about(String q) {
        Matcher m = ABOUT.matcher(q.trim());
        if (!m.matches()) return null;
        String x = (m.group(1) != null ? m.group(1) : m.group(2)).trim();
        return x.length() > 1 ? x : null;
    }

    private static final Pattern LIST = Pattern.compile("^" + SHOW + "?(?:(?:ה)?רשימת |(?:ה)?רשימה של |(?:ה)?תוכן של |כל )(?:כל )?" + BOOKS
            + "(?: (?:של|על|ב|לפי) ?(.+))?$");
    private static final Pattern OPEN = Pattern.compile("^" + SHOW + "ב?" + BOOKS + "$|^(?:ה)?ספרים(?: שלי)?$|^ספרי (?:אוצריא|הקודש|קודש)$");
    private static final Pattern WHAT = Pattern.compile("^(?:אילו|אלו|איזה|איזו|אלה|מה|כמה) (?:ה)?ספרים(?: (?:יש|קיימים|נמצאים|מותקנים|יש לך|יש לי|אפשר|אתה מכיר))?"
            + "(?: (?:לך|לי|פה|כאן|שם|בטלפון|באוצריא|במאגר|במאגר הספרים|בספריה|בספרייה|לקרוא))*(?: (?:על|של) (.+))?$");
    private static final Pattern INSIDE = Pattern.compile("^מה (?:יש|נמצא|מופיע|קיים)(?: לך| לי)? (?:בתוך |ב)(?:ה)?(?:ספרים|מאגר|מאגר הספרים|מאגר אוצריא|אוצריא|ספריה|ספרייה|ספרי אוצריא|ספרי הקודש)$"
            + "|^מה התוכן של (?:ה)?(?:ספרים|מאגר|מאגר הספרים|אוצריא)$");

    private static final Pattern HOW = Pattern.compile("^(?:איך|כיצד|תסביר(?: לי)?(?: איך)?)(?: אני| אפשר| אתה)?(?: יכול| יכולה| אמור| אמורה| צריך| צריכה| ניתן)?"
            + "(?: לחפש| מחפשים| מחפש| לקרוא| קוראים| קורא| לפתוח| פותחים| להשתמש| משתמשים| לראות| רואים)(?: משהו| תוכן| ספר| טקסט| מילים)?"
            + "(?: בתוך| את| ב-?)?\\s*(?:ב)?(?:ה)?(?:ספרים|ספר|ספרי אוצריא|ספרי הקודש|אוצריא|מאגר הספרים|מאגר|ספריה|ספרייה|תוכן הספרים|תוכן של הספרים)$");

    private static final String IN = "(?:ב|ב-|בתוך )?(?:ה)?(?:ספרים|ספרי אוצריא|אוצריא|זית|ספריה|ספרייה|ספרי הקודש|ספרי קודש|מאגר הספרים|תוכן הספרים)";
    private static final Pattern FIND = Pattern.compile("^" + FIND_VERB + "(?: לי)?(?: תוכן| טקסט)?\\s+" + IN
            + "(?![א-ת])(?: את| על)?\\s*:?\\s*(.*)$");
    /** "חפש מים אחרונים בספרים" - המקום בסוף. */
    private static final Pattern FIND_END = Pattern.compile("^" + FIND_VERB + "(?: לי)?(?: את| על)?\\s+(.+?)\\s+"
            + "(?:בתוך |ב)(?:ה)?(?:ספרים|ספרי אוצריא|אוצריא|זית|ספריה|ספרייה|ספרי הקודש|ספרי קודש|מאגר הספרים)$");

    /** התשובה ל"מה לחפש בספרים?": כמה מילים, ולא בקשה אחרת. */
    static boolean isAnswer(String t) {
        return maybeQuote(t) || maybeQuote(t.trim() + " " + t.trim()) && !t.trim().contains(" ");
    }

    /** הבקשה, או null אם היא לא על הספרים. t - אחרי normalize. */
    static Req parse(String t) {
        if (t == null) return null;
        String s = t.trim().replaceAll("[?!.]+$", "").trim();
        Matcher m;
        if (HOW.matcher(s).matches()) return new Req(Kind.HOW, "");
        if ((m = LIST.matcher(s)).matches()) return new Req(Kind.LIST, topic(m.group(1)));
        if (OPEN.matcher(s).matches()) return new Req(Kind.LIST, "");
        if ((m = WHAT.matcher(s)).matches()) return new Req(Kind.LIST, topic(m.group(1)));
        if (INSIDE.matcher(s).matches()) return new Req(Kind.LIST, "");
        if ((m = FIND.matcher(s)).matches()) return new Req(Kind.SEARCH, m.group(1));
        if ((m = FIND_END.matcher(s)).matches()) return new Req(Kind.SEARCH, m.group(1));
        return null;
    }

    private static String topic(String s) {
        if (s == null) return "";
        String x = s.trim();
        return x.matches("(?:ה)?(?:טלפון|אוצריא|מאגר|נושא|נושאים|נושא שלהם|קטגוריה|קטגוריות)") ? "" : x;
    }

    /**
     * הפניה ישירה בלי פועל: שם ספר ואחריו רק מספרים ומילות חלוקה ("שמות יג", "ברכות דף ב עמוד א", "רש"י על שמות יג").
     * rest - מה שנשאר אחרי שם הספר (SeforimRef.findBook).
     */
    static boolean isPlace(String rest) {
        String n = SeforimRef.norm(SeforimRef.amud(rest == null ? "" : rest));
        if (n.length() == 0) return false;
        boolean num = false;
        for (String w : n.split(" ")) {
            if (SeforimRef.LABELS.contains(w)) continue;
            if (SeforimRef.num(w) < 0 || w.matches("של|שלי|רק|קר|תן|קל")) return false; // מילים שהן גם גימטריה
            num = true;
        }
        return num;
    }

    private static final String SAGE = "(?:(?:מר |מר בר )?(?:רבי|רבה|רבא|רבינא|רבינו|רבן|רב|ריש|אביי|שמואל|עולא|לוי|זעירי|מר|ר'|ליה|להו|קרא|רחמנא)(?: (?:בר|בן|ברבי) (?:רב |רבי )?[א-ת']+| (?!אמר(?: |$))[א-ת']+(?: (?:בר|בן|ברבי) (?:רב |רבי )?[א-ת']+)?)?)";
    private static final Pattern OPENING = Pattern.compile("^(?:(?:(?:ו|ד|כד|וכן )?אמר " + SAGE + "(?: |$))+|(?:ד|ו)?(?:תנו רבנן|תנא דבי|תניא|תנן|איתמר|מיתיבי|מתיב)(?: |$))");

    /**
     * פתיחה של ציטוט מהגמרא ("אמר רבי יהודה אמר שמואל...", "תנו רבנן..."): מה שכדאי לחפש ממנו, עד 5 מילים אחרי שמות
     * החכמים. null = לא ציטוט כזה, או קצר מדי.
     */
    static String talmud(String t) {
        String s = t == null ? "" : t.trim().replaceAll("[.,!?;:]+", " ").replaceAll("\\s+", " ").trim();
        java.util.regex.Matcher m = OPENING.matcher(s);
        if (s.split(" ").length < 5 || !m.find()) return null;
        String[] w = s.substring(m.end()).trim().split(" ");
        if (w.length < 3) return s;
        return AssistantBase.join(java.util.Arrays.asList(w).subList(0, Math.min(5, w.length)), " ");
    }

    /**
     * בקשה שלא הובנה ואולי היא ציטוט: רק עברית, 2-8 מילים, ולא מתחילה בפועל של בקשה או במילת שאלה.
     * כזו נבדקת גם בספרים.
     */
    static boolean maybeQuote(String t) {
        String s = t == null ? "" : t.trim();
        if (!s.matches("[א-ת\"'\\-,. ]+")) return false;
        int n = SeforimRef.norm(s).split(" ").length;
        if (n < 2 || n > 8) return false;
        return !s.matches("^(?:מה|מי|איך|מתי|איפה|כמה|למה|האם|אילו|איזה|איזו|אלו|תפתח|פתח|תציג|הצג|תראה|תתקשר|התקשר|חייג|תזכיר|תפעיל|הפעל|תכבה|כבה"
                + "|תשלח|שלח|תמחק|מחק|תוסיף|הוסף|תעשה|תגיד|תקבע|תשים|תחפש|חפש|תקרא|תן|אני|אתה|לגבי|זה|תבטל|בטל|תעביר|תכתוב|תרשום|תשנה|תסגור|תחזור)(?: .*)?$");
    }
}
