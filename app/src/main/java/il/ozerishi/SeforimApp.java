package il.ozerishi;

import android.content.Context;
import android.content.Intent;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "נר לרגלי" (il.ozerishi.seforim; עד 25.12.2026 "ספרים"), אפליקציית הקריאה: פתיחה במקום, המשך קריאה, פירושים, סימניות ותוכן.
 * החוזה - docs/ecosystem.md, פרק 2. כשהיא לא מותקנת, או ישנה ובלי ממשק חיבור, נשארים הספרים שבתוך העוזר
 * (AssistantTools.seforim, BooksActivity). {@link #parse} טהור ונבדק ב-SeforimAppTest.
 */
final class SeforimApp {
    private SeforimApp() {
    }

    static final String PKG = "il.ozerishi.seforim", NAME = "נר לרגלי";

    enum Kind { LAST, WHERE, RECENT, MARKS, COMMENT, COMMENTS, CONTENTS, DOWNLOADS, LIBRARY }

    static final class Req {
        final Kind kind;
        /** הספר והמקום ("שמות יג"), או "". */
        String q = "";
        /** המפרש ("רש"י"), או null. */
        String author;
        /** הספרים הוזכרו במפורש: גם בלי האפליקציה יש מה לענות. */
        boolean named;

        Req(Kind kind) {
            this.kind = kind;
        }
    }

    private static final String SHOW = "(?:(?:תפתח|פתח|תפתחי|תציג|הצג|תציגי|תראה|תראי|הראה|תן|תני|תביא|תביאי|תגיד|תקרא|קרא|הקרא|תקריא|אני רוצה(?: לראות| לפתוח| לקרוא| ללמוד)?|אפשר(?: לראות| לפתוח)?)(?: לי)?(?: גם)?(?: את)? )";
    private static final String BOOK = "(?:(?:ה|ב|מה|לה?|של ה)?ספר(?:ים)?|(?:ה|ב|מה)?ספרייה|(?:ה|ב|מה)?ספריה|ב?אפליקציית (?:ה)?ספרים)";
    private static final String STOPPED = "(?:(?:מ|ל|ב)?(?:ה)?(?:מקום|איפה|היכן|הנקודה|פרק|דף|קטע)(?: האחרון| האחרונה)?(?: בו| שבו)? ?(?:ש?(?:עצרתי|הפסקתי|הייתי|קראתי|אחזתי))?(?: בו)?)";

    private static final Pattern LAST = Pattern.compile("^(?:" + SHOW + "|בוא )?(?:תמשיך|המשך|תמשיכי|להמשיך|נמשיך|ממשיכים|המשיכי)(?: לי)?(?: את)? (?:לקרוא|(?:ה|ב)?קריאה|(?:ב|מה|את ה|ה)?ספר)(?: " + STOPPED + ")?(?: " + BOOK + ")?(?: האחרון| שקראתי| שלי)*$"
            + "|^(?:" + SHOW + "|(?:תחזור|חזור|תחזיר אותי|לחזור|תעבור)(?: לי)? )(?:ל|אל )?(?:ה)?ספר(?: האחרון| שלי| ש(?:קראתי|הייתי|עצרתי|אני קורא|התחלתי|פתחתי|אני לומד)(?: בו| לקרוא(?: בו)?| לאחרונה| אתמול| בפעם הקודמת| קודם)*)+$"
            + "|^(?:תחזור|חזור|תחזיר אותי|לחזור|בוא נחזור|נחזור) לספר$"
            + "|^(?:" + SHOW + "|(?:תחזור|חזור|תחזיר אותי|לחזור)(?: לי)? )(?:ל)?(?:ה)?(?:מקום|פרק|דף) (?:האחרון )?(?:ש(?:עצרתי|הפסקתי|הייתי|קראתי)|שבו (?:עצרתי|הפסקתי))(?: בו)?(?: (?:ב|מה)ספר(?:ים)?| בקריאה)?$");
    private static final Pattern WHERE = Pattern.compile("^(?:תגיד(?: לי)? |תזכיר לי )?(?:איפה|היכן|באיזה (?:מקום|פרק|דף|ספר))(?: אני)? (?:עצרתי|הפסקתי|אוחז|אוחזת|אחזתי)(?: (?:לקרוא|ללמוד|בקריאה|בלימוד|" + BOOK + "))*$"
            + "|^(?:תגיד(?: לי)? )?(?:מה|איזה ספר)(?: ה?ספר)?(?: האחרון)?(?: ש)? ?קראתי(?: בפעם (?:ה)?אחרונה| (?:ה)?אחרון| קודם| אתמול)?$|^מה הספר האחרון(?: שלי| שקראתי| שפתחתי)?$");
    private static final Pattern RECENT = Pattern.compile("^(?:" + SHOW + "|אילו |איזה |אלו |מה )?(?:ה)?ספרים (?:ה)?אחרונים(?: שקראתי| שלי| שפתחתי)?$|^(?:אילו|איזה|אלו|מה) (?:ספרים )?קראתי (?:לאחרונה|השבוע|בזמן האחרון)$|^(?:אילו|איזה|אלו) ספרים קראתי$|^" + SHOW + "(?:ה)?ספרים שקראתי(?: לאחרונה)?$");
    private static final Pattern MARKS = Pattern.compile("^(?:" + SHOW + "|אילו |איזה |מה |איפה |תפתח ב?|כל )*(?:רשימת )?(?:ה)?סימניות(?: שלי| שיש לי| יש לי| ששמרתי| שסימנתי| ששמתי| שבספרים| (?:ש)?בספר(?:ים)?| של הספרים| של ספרים| מהספרים| באפליקציית (?:ה)?ספרים)*$");
    private static final Pattern COMMENTS = Pattern.compile("^(" + SHOW + "|יש(?: לך| לי)? |אילו |איזה |אלו |מה )?(?:כל )?(?:ה)?(?:פירושים|פרושים|מפרשים|פרשנים|פרשנויות|ביאורים)(?: יש| קיימים| לך| לי| בטלפון| שיש)*(?: על | של | ל| ב)(.+)$"
            + "|^מי (?:מפרש|מסביר|פירש|ביאר)(?: את| על)? (.+)$");
    private static final String SAYS = "(?:אומר|אומרת|אומרים|כותב|כותבים|כתב|מפרש|מפרשים|פירש|מסביר|מסבירים|הסביר|מבאר|מבארים|ביאר|אמר)";
    private static final Pattern BY = Pattern.compile("^(?:" + SHOW + "|מה )?(?:ה)?(?:פירוש|פרוש|פירושו|פרשנות|ביאור|דברי)(?: של)? (.+?) (?:על |ל(?=\\S+ )|ב(?=\\S+ ))(.+)$"),
            SAID = Pattern.compile("^(?:תגיד(?: לי)? )?(?:מה|איך) (?:" + SAYS + " (.+?)|(.+?) " + SAYS + ") (?:על |את |ב)(.+)$"),
            WITH = Pattern.compile("^" + SHOW + "?(.+?) עם (?:ה)?(?:פירוש |פרוש |ביאור )?(?:של )?(.+)$"),
            PLAIN = Pattern.compile("^(" + SHOW + "|מה )?(?:ה)?(?:פירוש|פרוש|ביאור|הסבר)(?: של)? ?(?:על |ל|של )(.+)$");
    private static final Pattern CONTENTS = Pattern.compile("^(?:" + SHOW + "|מה )?(?:ה)?תוכן (?:ה)?(?:עניינים|ענינים|ענייניים|עיניינים)(?: של | ב| ל|)(?: ?(?:ה)?(?:ספר|מסכת) )?(.+)$"
            + "|^(?:אילו|איזה|אלו|כמה) פרקים יש (?:ב|ל)(.+)$");
    private static final Pattern DOWNLOADS = Pattern.compile("^(?:" + SHOW + "|איך |איפה |אפשר |אני רוצה |רוצה |אני |צריך )*(?:להוריד|מורידים|מוריד|תוריד|הורד|תורידי|הורדת|הורדות|הורדה של|הורדות של|להוסיף|מוסיפים|הוספת)(?: לי| עוד)* (?:ה)?ספרים(?: נוספים| חדשים| של אוצריא| לטלפון| לעוזר| תורניים| מהאינטרנט| לאפליקציה)*$");
    private static final Pattern LIBRARY = Pattern.compile("^" + SHOW + "(?:ה)?(?:אפליקציית|אפליקציה של|תוכנת) (?:ה)?ספרים$");

    /** מפרשים ששמם לבדו מספיק ("מה רש"י אומר על שמות"). אחרי SeforimRef.norm. */
    private static final Set<String> AUTHORS = new HashSet<>();
    static {
        for (String s : ("רש\"י|רמב\"ן|רמב\"ם|רשב\"ם|אבן עזרא|ספורנו|אור החיים|מלבי\"ם|ברטנורא|הברטנורא|תוספות|תוס|מצודת דוד|מצודת ציון|מצודות|אונקלוס|תרגום אונקלוס|תרגום יונתן|תרגום|כלי יקר|בעל הטורים|אברבנאל|רבנו בחיי|רבינו בחיי|"
                + "חזקוני|תוספות יום טוב|תוי\"ט|מהרש\"א|מהרש\"ל|רשב\"א|ריטב\"א|ר\"ן|רא\"ש|רי\"ף|מאירי|המאירי|שפתי חכמים|גור אריה|תורה תמימה|מזרחי|העמק דבר|רד\"ק|רלב\"ג|תולדות יצחק|אלשיך|פני יהושע|שיטה מקובצת|תפארת ישראל|יכין|בועז|"
                + "עיקר תוספות יום טוב|רבי עקיבא איגר|רעק\"א|מגיד משנה|כסף משנה|לחם משנה|קרבן העדה|פני משה|דעת זקנים|הכתב והקבלה|משך חכמה").split("\\|"))
            AUTHORS.add(SeforimRef.norm(s));
    }

    /** שם המפרש כמו שהוא כתוב בספרים ("הרמב"ן" -> "רמב"ן"); null = לא מהמוכרים. */
    static String author(String s) {
        s = s.trim();
        if (AUTHORS.contains(SeforimRef.norm(s))) return s.startsWith("הברטנורא") || s.startsWith("המאירי") ? s.substring(1) : s;
        return s.startsWith("ה") && AUTHORS.contains(SeforimRef.norm(s.substring(1))) ? s.substring(1) : null;
    }

    /** {ספר תנ"ך או מסכת, המקום בו או ""}; null = לא מתחיל בשם כזה, או שאחריו באות מילים אחרות ("שבת שלום"). */
    static String[] base(String q) {
        String[] m = SeforimCat.missingBase(q, new HashMap<String, List<SeforimRef.Book>>());
        return m == null || m[1].length() > 0 && !SeforimAsk.isPlace(m[1]) ? null : m;
    }

    private static final Pattern VERB = Pattern.compile("^(?:אני רוצה |רוצה |בוא |אפשר |תן לי |תני לי )*(?:(?:פתח|תפתח|תפתחי|לפתוח|נפתח|קח|תיקח|תקח|לקחת|ניקח|תביא|הבא|תביאי|להביא|תן|תני|תוציא|הוצא)(?: לי)? )?(?:את )?(?:ה?ספר )?(.+)$");

    /**
     * מפרש וספר, בכל פועל ומילת חיבור: "קח את רש"י בראשית", "רש"י אל בראשית", "פתח את רש"י על חומש בראשית" ->
     * "פתח רש"י על בראשית" (25.12.2026). null = לא זו הבקשה.
     */
    static String commentary(String t) {
        Matcher m = VERB.matcher(t.replaceAll("[?!.,]+(?= |$)", "").replaceAll("\\s+", " ").trim());
        if (!m.matches()) return null;
        String[] w = m.group(1).split(" ");
        for (int n = Math.min(3, w.length - 1); n >= 1; n--) {
            String a = author(join(w, 0, n));
            if (a == null) continue;
            String on = join(w, n, w.length).replaceAll("^(?:על|אל|של|ל|עם) ", "").replaceAll("^(?:ה?(?:ספר|חומש|מסכת|גמרא) )+", "");
            if (base(on) == null && on.matches("[לב]\\S{3,}.*")) on = on.substring(1); // "רש"י לבראשית"
            return base(on) == null ? null : "פתח " + a + " על " + on;
        }
        return null;
    }

    /** ספר תנ"ך או מסכת עם פרק או דף. */
    private static boolean placed(String q) {
        String[] m = base(q);
        return m != null && m[1].length() > 0;
    }

    /** t = אחרי normalize. null = לא בקשה כזו; פתיחת ספר, חיפוש ורשימת הספרים נשארים ב-SeforimAsk וב-AssistantTools.seforim. */
    static Req parse(String t) {
        if (t == null) return null;
        String s = t.replaceAll("[?!.,]+(?= |$)", "").replaceAll("\\s+", " ").trim();
        if (s.length() < 4) return null;
        boolean named = s.matches(".*(?<![א-ת])(?:ש?[בהלמ]{0,2})?(?:ספר|ספרים|ספרייה|ספריה)(?![א-ת]).*");
        Req r = null;
        Matcher m;
        if (LAST.matcher(s).matches()) r = new Req(Kind.LAST);
        else if (WHERE.matcher(s).matches()) r = new Req(Kind.WHERE);
        else if (RECENT.matcher(s).matches()) r = new Req(Kind.RECENT);
        else if (MARKS.matcher(s).matches()) r = new Req(Kind.MARKS);
        else if (DOWNLOADS.matcher(s).matches()) r = new Req(Kind.DOWNLOADS);
        else if (LIBRARY.matcher(s).matches()) r = new Req(Kind.LIBRARY);
        else if ((m = CONTENTS.matcher(s)).matches()) {
            r = new Req(Kind.CONTENTS);
            r.q = m.group(1) != null ? m.group(1) : m.group(2);
            if (m.group(2) != null && base(r.q) == null) return null;
        } else if ((m = COMMENTS.matcher(s)).matches()) {
            String q = m.group(2) != null ? m.group(2) : m.group(3);
            if (base(q) == null) return null;
            // "תפתח מפרשים על שמות יג": הפירוש על הקטע; "אילו פירושים יש על שמות": הרשימה
            r = new Req(m.group(1) != null && m.group(1).matches(SHOW) && placed(q) ? Kind.COMMENT : Kind.COMMENTS);
            r.q = q;
        } else if ((m = SAID.matcher(s)).matches()) r = by(m.group(1) != null ? m.group(1) : m.group(2), m.group(3), false);
        else if ((m = BY.matcher(s)).matches() && (r = by(m.group(1), m.group(2), true)) != null) r.named = true;
        else if ((m = WITH.matcher(s)).matches() && author(m.group(2)) != null) r = by(m.group(2), m.group(1), true);
        if (r == null && (m = PLAIN.matcher(s)).matches() && placed(m.group(2))) {
            r = new Req(Kind.COMMENT);
            r.q = m.group(2);
        }
        if (r == null) r = anyOrder(s);
        if (r != null) r.named |= named;
        return r;
    }

    private static final Set<String> FILL = new HashSet<>(Arrays.asList(("מה איך תביא תביאי הבא תראה תראי הראה תפתח פתח תפתחי תציג הצג תן תני לי את על של גם בבקשה אני רוצה צריך לראות לשמוע לפתוח לקרוא "
            + "פירוש הפירוש פרוש הפרוש ביאור הביאור דברי פירושו אומר אומרת אומרים כותב כתב מפרש פירש מסביר מבאר יש אפשר שם").split(" ")));

    /** "על שמות יג תביא לי רש"י", "שמות יג רש"י": מפרש מוכר, ספר תנ"ך או מסכת עם פרק או דף, וחוץ מהם רק מילות מילוי. */
    private static Req anyOrder(String s) {
        String[] w = s.split(" ");
        if (w.length < 3 || w.length > 12) return null;
        for (int n = Math.min(3, w.length - 2); n >= 1; n--) for (int i = 0; i + n <= w.length; i++) {
            String a = author(join(w, i, i + n));
            if (a == null) continue;
            // "רש"י על שמות יג", "פתח רש"י על שמות יג": זה שם של ספר, והוא נפתח כספר
            if (i + n < w.length && w[i + n].equals("על") && (i == 0 || opens(w[0]))) return null;
            List<String> rest = new ArrayList<>();
            for (int j = 0; j < w.length; j++) if (j < i || j >= i + n) rest.add(w[j]);
            while (!rest.isEmpty() && FILL.contains(rest.get(0))) rest.remove(0);
            while (!rest.isEmpty() && FILL.contains(rest.get(rest.size() - 1))) rest.remove(rest.size() - 1);
            if (rest.isEmpty()) continue;
            String q = join(rest.toArray(new String[0]), 0, rest.size());
            if (!placed(q) && q.matches("[בל]\\S+ .+")) q = q.substring(1);
            if (!placed(q)) continue;
            Req r = new Req(Kind.COMMENT);
            r.q = q;
            r.author = a;
            return r;
        }
        return null;
    }

    private static boolean opens(String w) {
        return w.matches("פתח|תפתח|תפתחי|הצג|תציג|תראה|הראה|קרא|תקרא|תקראי|הקרא|תקריא|תקריאי");
    }

    private static String join(String[] w, int from, int to) {
        StringBuilder b = new StringBuilder();
        for (int i = from; i < to; i++) b.append(i > from ? " " : "").append(w[i]);
        return b.toString();
    }

    /** מפרש ומקום. loose: המילה "פירוש" נאמרה, ואז גם מפרש שלא ברשימה, אם אחריו פרק או דף. */
    private static Req by(String author, String q, boolean loose) {
        String known = author(author);
        if (known != null ? base(q) == null : !loose || !placed(q) || author.split(" ").length > 4) return null;
        Req r = new Req(Kind.COMMENT);
        r.q = q;
        r.author = known != null ? known : author.trim();
        return r;
    }

    // ---------- השם של האפליקציה ----------

    /** "נר לרגלי" כמו שאומרים, וכמו שההכתבה עלולה לשמוע. */
    private static final String HEARD_NAME = "(?:ה)?(?:נר|ניר|נייר|נהר|מר|גר|נל|נער|נרות)(?:[ -]?(?:ל[ -]?|לי[ -]|אל[ -])רגל(?:י|יי|ים|יו|ך|ה|)|[ -]רגלי?י)(?![א-ת])";
    /** "נר לרגלי דברך" הוא פסוק, ולא שם של אפליקציה. */
    private static final String NOT_VERSE = "(?! דבר[א-ת]*| ו?אור )";
    private static final Pattern NAME_ALONE = Pattern.compile("^(?:(?:אני רוצה |רוצה |בא לי |אפשר )?(?:פתח|תפתח|תפתחי|פתחי|לפתוח|הפעל|תפעיל|להפעיל|היכנס|כנס|תיכנס|תכנס|להיכנס|עבור|תעבור)(?: לי)?(?: את| אל)? )?"
            + "(?:[בל](?:ה)?)?(?:ה?אפליקצי(?:ית|ה)(?: של)? |ה?תוכנ(?:ת|ה)(?: של)? )?(?:ה)?" + HEARD_NAME + "(?: בבקשה)?$");
    private static final Pattern NAME_IN = Pattern.compile("(?:^| )(?:(?:ש?[בלמ]|מה ?|מתוך |של )(?:ה)?(?:אפליקציית |תוכנת )?|אפליקציית |תוכנת )" + HEARD_NAME + NOT_VERSE);
    private static final Pattern READS = Pattern.compile("^(?:אני רוצה |רוצה |בא לי |אפשר |איך אני |איך |בוא |תן לי |בבקשה )*(?:תחפש|חפש|חפשי|תחפשי|מחפש|מחפשים|לחפש|חיפוש|תמצא|מצא|למצוא|פתח|תפתח|תפתחי|פתחי|לפתוח"
            + "|קרא|תקרא|תקראי|הקרא|תקריא|לקרוא|הצג|תציג|תראה|הראה|תביא|הבא|תן|תמשיך|תמשיכי|המשך|להמשיך|נמשיך|תחזור|חזור|איפה|היכן|איזה|אילו|אלו|מה|כמה|ה?סימניות|ה?סימנייה|ה?פירוש|ה?פירושים|ה?מפרשים|תוכן"
            + "|תוריד|הורד|תורידי|להוריד|מורידים|רשימת|ה?ספרים)(?![א-ת]).*$");

    /**
     * הבקשה בנוסח שהכללים מכירים: "תחפש בנר לרגלי מים אחרונים" -> "תחפש בספרים מים אחרונים". null = השם לא נאמר בה,
     * או שהוא התוכן עצמו ("חפש בספרים נר לרגלי דברך", "תשמיע נר לרגלי", "תזכיר לי לפתוח את נר לרגלי").
     */
    static String byName(String raw) {
        String s = raw.replaceAll("[?!.,]+(?= |$)", "").replaceAll("\\s+", " ").trim();
        if (NAME_ALONE.matcher(s).matches()) return "פתח את אפליקציית ספרים";
        Matcher m = NAME_IN.matcher(s);
        if (!m.find()) return null;
        String before = s.substring(0, m.start()).trim(), after = s.substring(m.end()).trim();
        // "בנר לרגלי תפתח תהילים קיט"
        if (before.isEmpty()) return READS.matcher(after).matches() ? after + " בספרים" : null;
        if (!READS.matcher(before).matches()) return null;
        boolean said = (before + " " + after).matches("(?:.* )?[הבל]?ספר(?:ים)?(?: .*)?");
        return (before + (said ? "" : " בספרים") + " " + after).trim();
    }

    /** השם נאמר, והאפליקציה לא מותקנת. */
    static AssistantBase.Reply missing(Context c) {
        return installed(c) ? null : AssistantBase.fail("האפליקציה \"" + NAME + "\" לא מותקנת בטלפון.");
    }

    // ---------- האפליקציה ----------

    static boolean installed(Context c) {
        return Link.installed(c, PKG);
    }

    /** מותקנת ועם ממשק החיבור. */
    static boolean on(Context c) {
        return Link.available(c, PKG);
    }

    private static Link.Result call(Context c, String method, Object... kv) {
        try {
            Link.Result r = Link.call(c, PKG, method, Link.args(kv));
            if (r.unsupported()) return new Link.Result(false, "הגרסה של \"" + NAME + "\" שמותקנת לא מכירה את הבקשה הזו. צריך לעדכן אותה.", r.data);
            return r;
        } catch (Throwable t) {
            return new Link.Result(false, "לא הצלחתי לפנות אל \"" + NAME + "\": " + Files.why(t), null);
        }
    }

    /**
     * המסך שנפתח באפליקציה (OpenPlace). הפעולה שונה בכל פעם: כשהאפליקציה כבר פתוחה מבקשה קודמת, Intent זהה (בלי
     * להתחשב ב-extras) רק היה מחזיר אותה לחזית, במקום הקודם.
     */
    static Intent screen(String what, Object... kv) {
        return new Intent(PKG + ".open." + what + "." + System.nanoTime()).setClassName(PKG, PKG + ".OpenPlace").putExtra("do", what).putExtras(Link.args(kv));
    }

    /** ספר במקום מדויק. המזהים אותם מזהים בשתי האפליקציות: הן קוראות את אותם קבצים. */
    static Intent at(long id, String title, int line) {
        return screen("read", "id", id, "title", title, "line", line);
    }

    /** התשובה, ואחריה המסך נפתח מעצמו. */
    private static AssistantBase.Reply open(String title, String text, Intent i) {
        AssistantBase.Reply r = new AssistantBase.Reply(text);
        r.title = title;
        r.speech = title == null ? text : text.replaceFirst("\\.$", "") + ": " + title + ".";
        return r.act(AssistantBase.Action.Kind.INTENT, null, AssistantBase.uri(i));
    }

    /** "פתח תהילים קיט": הספר נפתח באפליקציה. */
    static AssistantBase.Reply opened(long id, String title, String where, int line) {
        return open(title + (where.length() > 0 ? " · " + where : ""), "פותח בנר לרגלי.", at(id, title, line));
    }

    /** מקום שהעוזר עצמו לא מצא (אין לו קבצים, או אין לו גישה אליהם). null = גם האפליקציה לא. */
    static AssistantBase.Reply find(Context c, String q) {
        Link.Result x = call(c, "find", "q", q);
        return x.ok ? opened(x.num("id"), x.str("title"), x.str("where") == null ? "" : x.str("where"), (int) x.num("line")) : null;
    }

    static AssistantBase.Reply handle(Assistant a, String t) {
        Req r = parse(t);
        if (r == null) return null;
        AssistantBase.Reply out = on(a.ctx) ? answer(a, r) : without(a, r);
        if (out != null) out.sure = true;
        return out;
    }

    private static AssistantBase.Reply answer(Assistant a, Req r) {
        Context c = a.ctx;
        switch (r.kind) {
            case LAST:
            case WHERE: {
                Link.Result x = call(c, "last");
                if (!x.ok) return button(AssistantBase.fail(x.error), "פתיחת נר לרגלי", screen("library"));
                String at = x.str("title") + (x.str("where") == null || x.str("where").isEmpty() ? "" : " · " + x.str("where"));
                if (r.kind == Kind.LAST) return open(at, "ממשיך מהמקום שעצרת בו.", screen("last"));
                AssistantBase.Reply o = new AssistantBase.Reply(x.str("text") == null || x.str("text").isEmpty() ? "זה המקום האחרון שקראת בו." : x.str("text"));
                o.title = at;
                o.speech = "עצרת ב" + at.replace(" · ", ", ") + ".";
                return button(o, "להמשיך לקרוא", screen("last"));
            }
            case RECENT:
            case MARKS: {
                boolean marks = r.kind == Kind.MARKS;
                Link.Result x = call(c, marks ? "bookmarks" : "recent", "limit", 25);
                Intent all = screen(marks ? "bookmarks" : "library");
                if (!x.ok) return button(AssistantBase.fail(x.error), "פתיחת נר לרגלי", all);
                List<JSONObject> l = x.list();
                if (l.isEmpty()) return button(new AssistantBase.Reply(marks ? "עוד אין סימניות בנר לרגלי. שמים אותן שם, בזמן הקריאה." : "עוד לא פתחת ספר לקריאה."), "פתיחת נר לרגלי", all);
                AssistantBase.Reply o = new AssistantBase.Reply((l.size() == 1 ? marks ? "יש סימנייה אחת" : "יש ספר אחד" : "יש " + l.size() + (marks ? " סימניות" : " ספרים")) + ". בחר כדי לפתוח:");
                o.title = marks ? "הסימניות בנר לרגלי" : "הספרים האחרונים";
                o.speech = o.text.replace(". בחר כדי לפתוח:", ".");
                for (JSONObject m : l) {
                    String where = m.optString("where"), text = m.optString("text");
                    o.choices.add(new AssistantBase.Action(AssistantBase.Action.Kind.INTENT, m.optString("title") + (where.isEmpty() ? "" : " · " + where) + (text.isEmpty() ? "" : ": " + brief(text)),
                            AssistantBase.uri(at(m.optLong("id"), m.optString("title"), m.optInt("line")))));
                }
                return marks ? button(o, "כל הסימניות", all) : o;
            }
            case COMMENTS:
                return comments(a, r, true);
            case COMMENT: {
                Seforim.Passage p = Seforim.available(c) ? Seforim.place(c, r.q) : null;
                // הספר עצמו לא בטלפון, והפירוש כן: הפירוש נפתח כספר
                if (p == null) {
                    AssistantBase.Reply own = own(a, r);
                    if (own != null) return own;
                }
                String of = p == null ? r.q : p.book + (p.where.length() > 0 ? " · " + p.where : "");
                Intent i = p == null ? screen("commentary", "q", r.q, "author", r.author)
                        : screen("commentary", "id", p.bookId, "title", p.book, "line", p.from, "author", r.author);
                return open(of, r.author == null ? "פותח את הפירוש בנר לרגלי." : "פותח את הפירוש של " + r.author + " בנר לרגלי.", i);
            }
            case CONTENTS:
                return open(r.q, "פותח את תוכן העניינים בנר לרגלי.", screen("contents", "q", r.q));
            case DOWNLOADS:
                return open(null, "פותח את הורדת הספרים.", screen("downloads"));
            default:
                return open(null, "פותח את נר לרגלי.", screen("library"));
        }
    }

    /** בלי האפליקציה: מה שהעוזר יודע לבד. null = הבקשה ממשיכה לשאר הכללים. */
    private static AssistantBase.Reply without(Assistant a, Req r) {
        switch (r.kind) {
            case COMMENT:
                return own(a, r);
            case COMMENTS:
                return comments(a, r, false);
            case DOWNLOADS:
                return open(null, "פותח את הורדת הספרים.", DownloadsActivity.intent(a.ctx, false));
            case CONTENTS:
            case LIBRARY:
                return null;
            default:
                if (!r.named) return null;
                return AssistantBase.fail(installed(a.ctx) ? "הגרסה של \"" + NAME + "\" שמותקנת עוד לא מתחברת לעוזר. צריך לעדכן אותה."
                        : "בשביל זה צריך את האפליקציה \"" + NAME + "\", והיא לא מותקנת.");
        }
    }

    /** הפירוש כספר בפני עצמו, מהקבצים שהעוזר קורא ("רש"י על שמות יג"). */
    private static AssistantBase.Reply own(Assistant a, Req r) {
        if (!Seforim.available(a.ctx)) return null;
        if (r.author != null) {
            Seforim.Passage p = Seforim.place(a.ctx, r.author + " על " + r.q);
            if (p != null) return a.passage(p, false);
        }
        return comments(a, r, false);
    }

    /** "אילו פירושים יש על שמות": רשימה לבחירה. */
    private static AssistantBase.Reply comments(Assistant a, Req r, boolean app) {
        String[] b = base(r.q);
        String place = b == null || b[1].isEmpty() ? "" : " " + b[1], of = b == null ? r.q : b[0];
        List<String> names = new ArrayList<>();
        int count = 0;
        if (Seforim.available(a.ctx)) {
            for (SeforimRef.Book x : SeforimCat.on(of, Seforim.allBooks(a.ctx, new String[1]))) names.add(x.title);
            count = names.size();
        }
        if (names.isEmpty() && app) {
            Link.Result x = call(a.ctx, "commentaries", "q", of, "limit", 25);
            if (!x.ok) return button(AssistantBase.fail(x.error), "פתיחת נר לרגלי", screen("library"));
            for (JSONObject o : x.list()) names.add(o.optString("title"));
            count = (int) x.num("count");
        }
        if (names.isEmpty()) return app ? button(new AssistantBase.Reply("אין בטלפון פירושים על " + of + "."), "הורדת ספרים", screen("downloads")) : null;
        AssistantBase.Reply o = new AssistantBase.Reply((count == 1 ? "יש בטלפון פירוש אחד" : "יש בטלפון " + count + " פירושים") + " על " + of + ". מה לפתוח?");
        o.title = "פירושים על " + of + place;
        o.speech = o.text;
        for (String n : names) {
            if (o.choices.size() >= 25) break;
            o.choices.add(new AssistantBase.Action(AssistantBase.Action.Kind.ASK, n, "פתח בספרים " + n + place));
        }
        return o;
    }

    static String brief(String s) {
        s = s.replace('\n', ' ').trim();
        if (s.length() <= 60) return s;
        int i = s.lastIndexOf(' ', 60);
        return s.substring(0, i > 20 ? i : 60) + "…";
    }

    private static AssistantBase.Reply button(AssistantBase.Reply r, String label, Intent i) {
        return r.act(AssistantBase.Action.Kind.INTENT, label, AssistantBase.uri(i));
    }

    /** הרמזים להכתבה. */
    static final List<String> HINTS = Arrays.asList("נר לרגלי", "ספרים", "תמשיך לקרוא", "איפה עצרתי", "סימניות", "פירושים", "מפרשים", "תוכן העניינים", "רש\"י", "רמב\"ן", "ברטנורא");
}
