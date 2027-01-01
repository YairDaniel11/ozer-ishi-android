package il.ozerishi;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** בסיס העוזר: מבני התשובה, המצב המשותף ועזרים. הפיצול לשכבות - רק לקריאוּת (ראה Assistant). */
abstract class AssistantBase {
    /** לבדיקות בלבד: מה הובן (פעולה ונושא), כשהביצוע עצמו לא אפשרי בלי טלפון. null = כבוי. */
    static List<String> testTrace;

    static void trace(String what, String about) {
        if (testTrace != null) testTrace.add(what + "|" + about);
    }

    /** פעולה שאפשר לבצע מתוך תשובה (כפתור). */
    static final class Action {
        enum Kind {
            CALL, COPY, MORE, SPEAK, CONFIRM, CANCEL, ASK, ALARM, TIMER, SMS_APP, OPEN, CLEAR_CHAT, CLEAR_LAST, SHARE, SAVE_FILE,
            /** arg = Intent.toUri */ INTENT,
            /** arg = "הרשאה,הרשאה|בקשה לחזור עליה אחרי האישור" */ PERMIT,
            /** arg = "front|שניות" */ PHOTO,
            /** arg = נתיב קובץ */ VIEW,
            /** arg = start / stop */ MEMO,
            /** arg = נתיב, או ריק לעצירה */ PLAY,
            /** arg = SongList.arg: חלון עם כל השירים, לבחירה */ SONGS,
            LOCATE,
            /** arg = אינדקס עיר */ CITY,
            /** "נסה שוב" אחרי שגיאה בהכתבה: מתחיל להקשיב שוב (ואם המודל לא נטען - מנסה לטעון) */ LISTEN,
            /** arg = הבקשה שלא הובנה - מוחזרת לשדה ההקלדה לתיקון */ EDIT
        }

        final Kind kind;
        final String label;
        final String arg;
        /** המילים שחיפשו, להדגשה בצהוב בתוך label מהתו markFrom (הציטוט, בלי שם הספר). null = בלי. */
        String mark;
        int markFrom;
        /** שורה עם ערך בצד השני ("סרטונים" ... "4.3 ג'יגה"), ופס דק באורך החלק שלו (0 עד 100). null = שורה רגילה. */
        String side;
        int part;

        Action(Kind k, String label, String arg) {
            kind = k;
            this.label = label;
            this.arg = arg;
        }
    }

    /** תשובה להצגה ולהקראה. */
    static final class Reply {
        String title;
        String text;
        /** מה להקריא (אם שונה מהטקסט המוצג). */
        String speech;
        final List<Action> actions = new ArrayList<>();
        /** רשימת בחירה (למשל כמה אנשי קשר דומים). */
        final List<Action> choices = new ArrayList<>();
        boolean error;
        /** הבקשה הובנה בוודאות, גם אם נכשלה: לא מחפשים לה פירוש אחר (סירוב של "שמירת סדרים" נרשם כפתק). */
        boolean sure;
        /** תוכן פרטי (פתק, רשימת סכומים): מוצג ומוקרא, ולא נכתב ביומן התקלות. */
        boolean secret;
        /** המשך של התשובה הקודמת (ערך באנציקלופדיה) - מצורף לאותו כרטיס. */
        boolean append;
        /** בצירוף לכרטיס: שורה חדשה בלבד, בלי שורה ריקה (מצב רשימה). */
        boolean tight;
        /** בצירוף לכרטיס: מפריד מדויק (הכתבה - רווח או כלום). גובר על tight. */
        String sep;
        /** הצעות שאפשר לבחור בקול ("הראשון", "השני", "כן") - כמו choices, אבל מוצגות ככפתורים (למשל "לא הבנתי"). */
        List<Action> offer;
        /** תשובת "לא הבנתי את הבקשה" (לא נשמר בהיסטוריה) - להצעת תיקון שמיעה אם הבקשה הבאה מוקלדת. */
        boolean notUnderstood;
        /** מאיפה בקוד נוצרה התשובה (ליומן האבחון). */
        final String origin = Diag.origin(); // efrul-port: diag
        // efrul-port: design - תצוגה בלבד (המראה החדש); בלעדיהם הכרטיס מוצג כרגיל מ-title/text
        /** ערך בולט וגדול בכרטיס (שעה, אחוז, תוצאה). */
        String hero;
        /** במראה החדש, כשיש hero: השורה שמתחתיו במקום text (null = text). */
        String heroNote;
        /** שורות מסודרות (מסלול, יציאות); במראה החדש מוצגות במקום text. */
        final List<CardRow> rows = new ArrayList<>();
        /** פסים של כמה תפוס: טקסט -> אחוז. מוצגים מתחת לטקסט. */
        final java.util.Map<String, Integer> bars = new java.util.LinkedHashMap<>();

        Reply(String text) {
            this.text = text;
        }

        String speakText() {
            if (speech != null) return speech;
            return title != null ? title + ". " + text : text;
        }

        /** לכפתור "הקרא": גם כשההקראה האוטומטית ריקה בכוונה (שורות רשימה/הכתבה). */
        String readText() {
            // הטקסט כולל סוגריים ("מחפש מיקום (עד דקה וחצי...)", שם שיר "(קליף רשמי)") וההקראה הקצרה בלעדיהם:
            // "הקרא" מקריא את כל מה שעל המסך
            if (speech != null && text != null && text.indexOf('(') >= 0 && speech.indexOf('(') < 0 && speech.length() < text.length()) {
                return title != null ? title + ". " + text : text;
            }
            String s = speakText();
            if (s != null && s.trim().length() > 0) return s;
            return title != null ? title + ". " + text : text;
        }

        Reply act(Action.Kind k, String label, String arg) {
            actions.add(new Action(k, label, arg));
            return this;
        }

        /** efrul-port: design - ערך בולט, והשורה שמתחתיו במראה החדש (note = null - הטקסט הרגיל). */
        Reply hero(String value, String note) {
            hero = value;
            heroNote = note;
            return this;
        }
    }

    final Context ctx;
    final Wiki wiki = new Wiki();
    final Notes notes;
    final ShoppingList shop;

    // הקשר שיחה
    Wiki.Article article;
    int articlePos;
    String pendingCall;      // מספר שמחכה לאישור חיוג
    String pendingCallName;
    boolean pendingClearNotes;
    String pendingSmsNumber, pendingSmsName, pendingSmsText;
    String pendingWhatsApp; // efrul-port: whatsapp - החבילה של וואטסאפ כשההודעה הממתינה היא לוואטסאפ
    boolean pendingClearReminders;
    Contacts.Person lastPerson;
    long lastPersonAt;
    /** התשובה הקודמת הייתה על שירים של {@link #lastArtist}. */
    boolean afterMusic;
    /** הזמר של רשימת השירים האחרונה שהושמעה בתוך העוזר, והשיר הבודד האחרון (הנתיב). */
    String listOf, lastSong;
    /** "עוד שירים שלו": הרשימה מתחילה אחרי השיר שכבר הושמע. */
    boolean more;
    Phone.Call lastCaller;
    Phone.Sms lastSms;
    long stopwatchStart;
    Reply lastReply;
    /** מצב רשימה: כל משפט = פריט. null כשהמצב כבוי. */
    volatile List<String> listItems;
    String listTitle;
    boolean listShop;
    /** מצב הכתבה: הטקסט נכתב ברצף (listItems = הקטעים), נשמר לקובץ ב"עצור הכתבה". */
    boolean dictMode;
    /** שינוי עוצמה אחרון - כדי ש"תגביה"/"עוד קצת"/"פחות" מיד אחריו ימשיכו אותו. */
    long volumeAt;
    /** שאלת המשך של העוזר ("מתי להזכיר?") - הבקשה שאליה התשובה תצורף, ומתי נשאלה. */
    String askStem;
    char askKind;
    long askAt;
    /** הזמר שהושמע לאחרונה ("עוד שירים שלו"), ומתי. */
    String lastArtist;
    long lastArtistAt;
    int volumeDir;
    boolean volumeRing;
    /** "המשך הכתבה": הקובץ שאליו נשמור (null = קובץ חדש). */
    java.io.File dictFile;
    /** מתי נאמר הפריט האחרון במצב רשימה/הכתבה (אחרי 10 דקות שקט - נשמר ונסגר לבד). */
    long listAt;
    /** "פקודות שלי": הפקודה שמחכה לשם (0 = לא במצב מתן שם), ומתי זה התחיל. */
    long namingId, namingAt;
    /** שם שנשמר עכשיו במצב מתן שם: "ביטול" מיד אחריו מוחק אותו (אולי זו הייתה בקשה ולא שם). */
    String undoName;
    long undoNameAt;
    /** עומק הפעלה של פקודה שהיא בקשה לעוזר - נגד לולאה של פקודה שמפנה לעצמה. */
    int commandDepth;
    /** הפקודות שרצות עכשיו (בקשה שמפעילה בקשה): פקודה לא מפעילה את עצמה, והבקשה עוברת לכללים הרגילים. */
    final List<Long> runningCmds = new ArrayList<>();
    /** פקודה שמחכה לאישור מחיקה. */
    Commands.Cmd pendingDeleteCmd;
    /** "שחזר הגדרות" - מחכה לאישור (ההגדרות הנוכחיות יוחלפו). */
    boolean pendingRestore;

    /** פעולה כללית שמחכה לאישור (מחיקת הפתק האחרון, מחיקת כל השעונים...). */
    interface Later {
        Reply run();
    }

    Later pendingLater;

    /** שאלה שהתשובה עליה היא טקסט חופשי ("לאיזה שם?"): המשפט הבא, עד דקה. */
    interface Answer {
        Reply run(String said);
    }

    Answer pendingAnswer;
    long answerAt;

    /** תוכן לוח ההעתקה - MainActivity מעדכן לפני כל בקשה (קריאה מהלוח אפשרית רק בתהליכון הראשי). */
    static volatile String clip;

    AssistantBase(Context c) {
        ctx = c.getApplicationContext();
        notes = new Notes(ctx);
        shop = new ShoppingList(ctx);
    }

    Wiki wiki() { return wiki; }

    // ---------- נרמול ----------

    /** "קריאת שמע שעל המיטה תפתח", "רשימת הקניות תפתח לי": הפועל עובר להתחלה, כמו שהכללים מכירים. */
    static String front(String t) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\S+ .*?),? (פתח|תפתח|תפתחי|פתחי)(?: (?:לי|לנו|בבקשה|אותו|אותה))*$").matcher(t);
        return m.find() && !Lexicon.verbForm(m.group(1).split(" ")[0]) ? m.group(2) + " " + m.group(1) : t;
    }

    static String normalize(String s) {
        String t = s.replace('׳', '\'').replace('״', '"').replace('״', '"').replace('׳', '\'');
        t = t.replaceAll("(?i)(אס\\.? ?אם\\.? ?אס|אסאמאס|אס אמ אס|אסמס|s\\.?m\\.?s)", "סמס");
        t = t.replaceAll("[?!,.:;]+(\\s|$)", " ");
        t = t.replaceAll("\\s+", " ").trim();
        return polite(heardFixes(front(t)));
    }

    // efrul-port: understanding - פנייה ברבים ("תתקשרו לאמא") ובקשה מנומסת ("אפשר בבקשה להוסיף חלב") -> הציווי שהכללים מכירים
    private static final String[][] VERBS = {
            {"תתקשר", "להתקשר"}, {"תחייג", "לחייג"}, {"תצלצל", "לצלצל"}, {"תטלפן", "לטלפן"}, {"תוסיף", "להוסיף"}, {"תרשום", "לרשום"},
            {"תשים", "לשים"}, {"תכניס", "להכניס"}, {"תציג", "להציג"}, {"תראה", "להראות"}, {"תקריא", "להקריא"}, {"תכתוב", "לכתוב"},
            {"תשמור", "לשמור"}, {"תדליק", "להדליק"}, {"תכבה", "לכבות"}, {"תפעיל", "להפעיל"}, {"תפתח", "לפתוח"}, {"תמחק", "למחוק"},
            {"תעצור", "לעצור"}, {"תגביר", "להגביר"}, {"תנמיך", "להנמיך"}, {"תקבע", "לקבוע"}, {"תזכיר", "להזכיר"}, {"תשלח", "לשלוח"},
            {"תנגן", "לנגן"}, {"תצלם", "לצלם"}, {"תעיר", "להעיר"}, {"תכוון", "לכוון"}, {"תבטל", "לבטל"}, {"תחפש", "לחפש"},
            {"תגיד", "להגיד"}, {"תספר", "לספר"}, {"תקליט", "להקליט"}, {"תשתיק", "להשתיק"}, {"תעביר", "להעביר"}, {"תעלה", "להעלות"}, {"תוריד", "להוריד"}, {"תחזק", "לחזק"}, {"תחליש", "להחליש"}};
    private static final String[][] PLURAL = {{"תתקשרו", "תתקשר"}, {"תחייגו", "תחייג"}, {"תצלצלו", "תצלצל"}, {"תטלפנו", "תטלפן"},
            {"תוסיפו", "תוסיף"}, {"תרשמו", "תרשום"}, {"תשימו", "תשים"}, {"תכניסו", "תכניס"}, {"תציגו", "תציג"}, {"תראו", "תראה"},
            {"תקריאו", "תקריא"}, {"תכתבו", "תכתוב"}, {"תשמרו", "תשמור"}, {"תדליקו", "תדליק"}, {"תכבו", "תכבה"}, {"תפעילו", "תפעיל"},
            {"תפתחו", "תפתח"}, {"תמחקו", "תמחק"}, {"תעצרו", "תעצור"}, {"תגבירו", "תגביר"}, {"תנמיכו", "תנמיך"}, {"תקבעו", "תקבע"},
            {"תזכירו", "תזכיר"}, {"תשלחו", "תשלח"}, {"תנגנו", "תנגן"}, {"תצלמו", "תצלם"}, {"תעירו", "תעיר"}, {"תבטלו", "תבטל"},
            {"תחפשו", "תחפש"}, {"תגידו", "תגיד"}, {"תספרו", "תספר"}, {"תקליטו", "תקליט"}, {"תעבירו", "תעביר"}, {"תעלו", "תעלה"}, {"תורידו", "תוריד"}, {"תחזקו", "תחזק"}, {"תחלישו", "תחליש"}};

    /** "כשתוכל", "אם לא קשה לך", "כשיהיה לך זמן" בפתיחה: נימוס, לא תנאי ולא כלל של "כש...". */
    private static final java.util.regex.Pattern WHEN_FREE = java.util.regex.Pattern.compile(
            "^(?:(?:כש|כאשר |אם )(?:תוכלי?|יהיה לך (?:זמן|רגע|נוח)|יש לך (?:זמן|רגע)|נוח לך|זה נוח לך|יתאפשר(?: לך)?|אפשר|את(?:ה)? יכולה?|את(?:ה)? פנויה?|תתפנה|תתפני|לא קשה לך|"
                    + "זה לא קשה לך|לא אכפת לך|תהיה פנוי|תהיי פנויה))(?: בבקשה)?[, ]+(?=\\S+ \\S)");

    static String whenFree(String t) {
        return WHEN_FREE.matcher(t).replaceFirst("");
    }

    static String polite(String s) {
        String t = whenFree(s);
        String[] w = t.split(" ", 2);
        for (String[] p : PLURAL) {
            if (w[0].equals(p[0])) return w.length > 1 ? p[1] + " " + w[1] : p[1];
        }
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(?:אפשר|תוכל)(?: בבקשה)? (ל\\S+)( .+)?$").matcher(t);
        if (m.find()) {
            for (String[] v : VERBS) {
                if (m.group(1).equals(v[1])) return v[0] + (m.group(2) == null ? "" : m.group(2));
            }
        }
        return t;
    }

    /** שם שנאמר באותיות ("אלף ד' ז'") - מחובר למילה אחת ("אדז"). אחרת - כמו שהוא. */
    static String spelled(String q) {
        String[] w = q.trim().split("\\s+");
        if (w.length < 2) return q;
        StringBuilder sb = new StringBuilder();
        for (String x : w) {
            String l = letterOf(x.replace("'", "").replace("\u05F3", ""));
            if (l == null) return q;
            sb.append(l);
        }
        return sb.toString();
    }

    private static String letterOf(String x) {
        if (x.matches("^[\u05D0-\u05EA]$")) return x;
        String[][] names = {{"אלף", "א"}, {"אלכסנדר", "א"}, {"בית", "ב"}, {"בת", "ב"}, {"גימל", "ג"}, {"דלת", "ד"}, {"דלד", "ד"},
                {"הא", "ה"}, {"הי", "ה"}, {"ואו", "ו"}, {"וו", "ו"}, {"זין", "ז"}, {"חית", "ח"}, {"טית", "ט"}, {"יוד", "י"},
                {"כף", "כ"}, {"למד", "ל"}, {"מם", "מ"}, {"נון", "נ"}, {"סמך", "ס"}, {"עין", "ע"}, {"פא", "פ"}, {"פה", "פ"},
                {"צדי", "צ"}, {"צדיק", "צ"}, {"קוף", "ק"}, {"ריש", "ר"}, {"שין", "ש"}, {"תו", "ת"}, {"תיו", "ת"}};
        for (String[] n : names) if (n[0].equals(x)) return n[1];
        return null;
    }

    /**
     * טעויות שמיעה קבועות של מודל ההכתבה בתחילת בקשה (מהיומנים מהמכשיר). רק בהקשר ברור,
     * כדי לא לשנות בקשות אמיתיות ("מה המרחק לירושלים" לא נוגעים).
     */
    /** "העתק את התשובה" / "העתק" - מעתיק את התשובה האחרונה ללוח (t אחרי normalize). */
    static boolean isCopyAnswer(String t) {
        return t.matches("^(העתק|תעתיק|העתיקי|תעתיקי)( לי)?( את)?( (התשובה|התשובה האחרונה|התשובה הזאת|התשובה הזו|זה|מה שאמרת|הטקסט|הכל|הכול))?$");
    }

    /** הטקסט שמועתק מתשובה: כותרת (אם יש) ואחריה גוף התשובה. */
    static String copyText(Reply r) {
        String body = r.text == null ? "" : r.text.trim();
        return r.title != null && r.title.trim().length() > 0 ? r.title.trim() + "\n" + body : body;
    }

    static String heardFixes(String t) {
        t = t.replaceAll("^(מרחק|מיחק|מחאג|מחאק|מחח|מחאח)(?= (את |כל |ה?טיימר|ה?שעון|ה?פתק|ה?תזכורת))", "מחק");
        t = t.replaceAll("^אוסף(?= (ל|את |עוד ))", "הוסף");
        t = t.replaceAll("^(שם|רשם|רשמ) (?=פתק)", "רשום ");
        t = t.replaceAll("(^| )מורר(?= |$)", "$1מעורר");
        t = t.replaceAll("(^| )פעמי(?= (ראשון|שני|שלישי|רביעי|חמישי|שישי|חול))", "$1בימי");
        if (t.equals("עזרא")) t = "עזרה";
        t = t.replaceAll("^מחפש(?:ת)? לי (?=\\S)", "חפש לי ");
        // מספר שנשמע עם ס: "עסרים וחמש", "סלוש"
        t = t.replaceAll("(^| )([בלומה]?)עסר(ים|ה)?(?= |$)", "$1$2עשר$3").replaceAll("(^| )([בלומה]?)סלוש(ה|ים)?(?= |$)", "$1$2שלוש$3").replaceAll("(^| )([בלומה]?)סמונ(ה|ים)(?= |$)", "$1$2שמונ$3");
        t = t.replaceAll("(^| )(כמה|היום)( היום)? לאומר(?= |$)", "$1$2$3 לעומר");
        t = SeforimAsk.heard(t);
        // קבצים (31.12.2026): "ניצגת את תיקיית...", "מייצג את הקבצים" -> הצג; "העלו קבצים" -> אילו; "באיזה מסמך כתום" -> כתוב; "לתיקי ההורדות"
        String files = "(?:קבצים|קבצי|קובצי|מסמכים|מסמכי|תמונות|סרטונים|תיקיות|תיקיית|תיקית|תיקייה|תיקיה|תיקי)";
        t = t.replaceAll("^[א-ת]{0,3}צ[יו]?ג[א-ת]?(?= (?:לי )?(?:את )?ה?" + files + "(?: |$))", "הצג");
        t = t.replaceAll("^(?:העלו|העילו|הילו|עילו|אלו|אלה|אי לו)(?= " + files + " )", "אילו");
        t = t.replaceAll("^(באיזה|באיזו|באילו) (מסמך|קובץ|מסמכים|קבצים) (?:כתום|כתומים|קטוב|כתובת|כותב|כתוף)(?= |$)", "$1 $2 כתוב");
        t = t.replaceAll("(^| )([לבמ]?)תיקי(?= (?:ה\\S|תורדות|הורדות))", "$1$2תיקיית");
        // "תזכיר לי כל יום משתיים" -> בשתיים. "משתיים עד ארבע" נשאר
        if (t.matches("^(?:תזכירי?|הזכר|הזכירי|תעירי?|העירי?)(?: לי| אותי)? .*") && !t.contains(" עד "))
            t = t.replaceAll("(כל (?:יום|בוקר|ערב|לילה)) מ(?=(?:אחת|שתיים|שתים|שלוש|ארבע|חמש|שש|שבע|שמונה|תשע|עשר|אחת עשרה|שתים עשרה)(?: |$))", "$1 ב");
        // "רבנו תם" (יומן 22.12.2026)
        t = t.replaceAll("(^| )(?:רב בן אדם|רבנו אדם|רבינו אדם|רב נותם)(?= |$)", "$1רבנו תם");
        // פעלים שנשמעו לא נכון בתחילת בקשה (יומן 11.12.2026): "תפיל את השיר", "תיפתח את..."
        t = t.replaceAll("^(תפיל|טפעיל|תפאיל|תיפעיל)(?= )", "תפעיל");
        t = t.replaceAll("^תפעל(?= (את|לי|ה?שיר|ה?מוזיקה|כל) )", "תפעיל");
        t = t.replaceAll("^(תיפתח|טפתח|תפתחח)(?= )", "תפתח");
        t = t.replaceAll("^(תידליק|טדליק)(?= )", "תדליק");
        // מילות פתיחה לפני הבקשה: "אז תתקשר לאבא", "נו תפעיל..."
        t = t.replaceAll("^(אז|נו|טוב|היי|הי|תראה) (?=(תתקשר|תפעיל|תדליק|תפתח|תזכיר|תעיר|חייג|תחייג|תרשום|תוסיף|להתקשר|תשמיע|תנגן) )", "");
        t = t.replaceAll("^להתקשר (?=ל)", "תתקשר ");
        // "תעשה לי שעון מעורר עוד עשר דקות", "תקבע שעון לשש" - כמו "תעיר אותי ..."
        t = t.replaceAll("^(תעשה|תעשי|תקבע|תקבעי|קבע|תכוון|תכווני|כוון|תשים|תשימי|שים|תגדיר|הגדר)( לי)? (שעון מעורר|שעון|השכמה)(?= )", "תעיר אותי");
        return t;
    }

    /** "תודה רבה" ואחריה עוד משהו. */
    static final Pattern THANKS = Pattern.compile("^(?:תודה רבה לך|תודה רבה|תודה לך|תודה)[ ,.!]+(\\S.*)$");
    static final Pattern YES = Pattern.compile("^((כן|אישור|בטח|נכון|אוקיי|אוקי|יאללה)( .*)?|(תתקשר|חייג|תחייג|שלח|תשלח)( את זה| אותה| אותו| לו| לה)?)$");
    static final Pattern NO = Pattern.compile("^((לא|עזוב|תעזוב|אל תתקשר|אל תשלח)( .*)?|ביטול|בטל|תבטל)$");

    /** "לא הבנתי" עם 2-3 הצעות לבקשות דומות (כפתורים). */
    static Reply notUnderstood(String t) {
        return notUnderstood(t, null);
    }

    /** extra = עוד בקשות אפשריות להצעה (השמות של "פקודות שלי"). */
    static Reply notUnderstood(String t, List<String> extra) {
        List<String> near = Suggest.closest(t, 3, extra);
        if (near.isEmpty()) {
            Reply none = new Reply("לא הבנתי את הבקשה. אפשר לנסות ניסוח אחר, או לומר \"עזרה\".");
            none.error = true;
            none.notUnderstood = true;
            return none;
        }
        Reply r = new Reply("לא הבנתי את הבקשה. אולי התכוונת ל:\n• " + join(near, "\n• "));
        r.error = true;
        r.notUnderstood = true;
        r.speech = "לא הבנתי. אולי התכוונת ל: " + join(near, ", או ")
                + (near.size() > 1 ? ". אמור 'הראשון' או 'השני'." : ". אמור 'כן' כדי לבחור.");
        r.offer = new ArrayList<>();
        for (String s : near) {
            Action a = new Action(Action.Kind.ASK, s, s);
            r.actions.add(a);
            r.offer.add(a);
        }
        if (!near.contains("עזרה")) r.act(Action.Kind.ASK, "עזרה", "עזרה");
        return r;
    }

    // ---------- בחירה בקול מתוך הצעות ----------

    /** pickIndex: לא תשובה לבחירה / ביטול הבחירה. */
    static final int PICK_NONE = -2, PICK_CANCEL = -1;

    static final String[][] ORDINALS = {
            {"הראשון", "הראשונה", "ראשון", "ראשונה", "אחת", "אחד", "1"},
            {"השני", "השנייה", "השניה", "שני", "שנייה", "שניה", "שתיים", "שתים", "2"},
            {"השלישי", "השלישית", "שלישי", "שלישית", "שלוש", "3"},
            {"הרביעי", "הרביעית", "רביעי", "רביעית", "ארבע", "4"},
            {"החמישי", "החמישית", "חמישי", "חמישית", "חמש", "5"},
            {"השישי", "השישית", "שישי", "שישית", "שש", "6"}};

    /**
     * תשובה קולית לרשימת הצעות (n אפשרויות): "כן"/"בסדר" = הראשונה, "השני" = 1, "האחרון" = n-1,
     * "לא"/"ביטול"/"עזוב" = PICK_CANCEL. אחרת PICK_NONE. אינדקס יכול לצאת מחוץ לטווח ("הרביעי" מתוך 2) - הקורא בודק.
     */
    /** "דן", "של חברת דן", "אבו לביא": בחירה מהרשימה לפי מה שכתוב בה. רק כשזה מתאים לשורה אחת. */
    static int pickLabel(String t, java.util.List<Action> opts) {
        String q = SeforimRef.norm(t).replaceFirst("^(?:אני רוצה |תבחר |בחר |תבחרי )?(?:את )?(?:של )?(?:חברת |החברה |תחנת )?", "");
        if (q.length() < 2 || q.split(" ").length > 5 || q.matches("עוד|עזרה|תודה|עצור|די")) return PICK_NONE;
        int whole = PICK_NONE, part = PICK_NONE;
        for (int i = 0; i < opts.size(); i++) {
            Action a = opts.get(i);
            if (a.kind != Action.Kind.ASK || a.label == null) continue;
            String head = SeforimRef.norm(a.label.split(" · | \\(|: ")[0]);
            if (head.equals(q)) {
                if (whole != PICK_NONE) return PICK_NONE;
                whole = i;
            } else if (q.length() > 3 && (" " + head + " ").contains(" " + q + " ")) part = part == PICK_NONE ? i : -100;
        }
        return whole != PICK_NONE ? whole : part >= 0 ? part : PICK_NONE;
    }

    static int pickIndex(String t, int n) {
        String s = t.trim();
        if (s.matches("^(כן|בסדר|נכון|סבבה|אוקיי|אוקי|בטח|יאללה)( בבקשה| תודה)?$")) return 0;
        if (s.matches("^(לא|ביטול|בטל|תבטל|עזוב|תעזוב|עזבי|לא משנה|לא תודה|לא צריך|אף אחד|אף אחת|אף אחד מהם|שום דבר)$")) return PICK_CANCEL;
        s = s.replaceFirst(" בבקשה$", "");
        s = s.replaceFirst("^(כן |אז )?(את |אני רוצה (את )?|תן לי (את )?|תני לי (את )?|תבחר (את )?|בחר (את )?)?", "");
        s = s.replaceFirst("^(ה)?(אפשרות|מספר|בחירה) ", "");
        if (s.matches("^(האחרון|האחרונה|אחרון|אחרונה)$")) return n > 0 ? n - 1 : PICK_NONE;
        for (int i = 0; i < ORDINALS.length; i++) {
            for (String w : ORDINALS[i]) if (s.equals(w)) return i;
        }
        return PICK_NONE;
    }

    // ---------- שתי בקשות במשפט אחד ----------

    /** בקשות שבהן "ואז" הוא חלק מהתוכן (תזכורת, פתק, הודעה, חיוג עם מקשים, הגדרת פקודה) - לא מפצלים. */
    static final Pattern NO_SPLIT = Pattern.compile("^(תזכיר|הזכר|תזכורת|תזכירי|תעשה לי תזכורת|קבע תזכורת|תקבע תזכורת|"
            + "רשום|תרשום|תרשמי|רשמי|פתק|תכתוב|כתוב|תכתבי|כתבי|שמור פתק|תשמור|רשום פתק|פתק חדש|"
            + "שלח|תשלח|שלחי|תשלחי|תענה|ענה|תעני|"
            + "תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|תתקשרי|התקשרי|"
            + "כשאני|כשאגיד|כשאומר|אם אני אומר|אם אני אומרת|אם אגיד|ברגע שאני|"
            + "תוסיף ליומן|הוסף ליומן|תוסיפי ליומן|הוסיפי ליומן)( .*|$)|^(תגיד|תגידי|תאמר|תאמרי) ל.*");
    static final Pattern STEP_SEP = Pattern.compile("\\s+(?:ואז|ואחר כך|אחר כך)\\s+");
    static final Pattern TONE_START = Pattern.compile("^(ו)?(תקיש|הקש|תקישי|הקישי|תלחץ|לחץ|תלחצי|לחצי|שלוחה|הקשה|הקשות|מקשים)( .*|$)");

    /**
     * "תדליק פנס ואז תגביר" -> ["תדליק פנס", "תגביר"]. מפצל רק על "ואז" / "ואחר כך" / "אחר כך" (לא על ו' לבד).
     * null = לא לפצל (אין מפריד, חלק ריק, יותר מ-4 חלקים, או בקשה שבה "ואז" הוא תוכן).
     */
    static List<String> splitSteps(String t) {
        if (t == null || !STEP_SEP.matcher(t).find()) return null;
        if (NO_SPLIT.matcher(t).matches() || t.matches(".*(ביומן|ליומן|בלוח השנה|ללוח השנה|בלוח שנה|ללוח שנה)( .*|$)")) return null;
        String[] a = STEP_SEP.split(t, -1);
        if (a.length < 2 || a.length > 4) return null;
        List<String> out = new ArrayList<>();
        for (String p : a) {
            String s = p.trim();
            if (s.length() == 0 || TONE_START.matcher(s).matches()) return null;
            out.add(s);
        }
        return out;
    }

    static String stripL(String s) {
        s = s.trim();
        if (s.startsWith("ל-")) return s.substring(2).trim();
        return s;
    }

    // ---------- אישורים ----------

    Reply handlePending(String t) {
        boolean any = hasPending();
        if (!any) return null;
        // "תודה רבה. לא": ה"תודה רבה" הוא רעש לפני התשובה (יומן 22.12.2026)
        java.util.regex.Matcher th = THANKS.matcher(t);
        if (th.find() && (YES.matcher(th.group(1)).matches() || NO.matcher(th.group(1)).matches())) t = th.group(1);
        boolean yes = YES.matcher(t).matches(), no = NO.matcher(t).matches();
        if (!yes && !no) {
            clearPending();
            return null; // בקשה חדשה מבטלת את ההמתנה
        }
        if (no) {
            clearPending();
            return new Reply("בוטל.");
        }
        return confirm();
    }

    /** שם מדויק של אפליקציה מותקנת. */
    abstract boolean appExact(String name);

    /** אישור הפעולה הממתינה (גם מכפתור או ממקש החיוג). */
    Reply confirm() {
        try {
            if (pendingCall != null) {
                Reply r = new Reply("מתקשר ל" + pendingCallName + "...");
                r.act(Action.Kind.CALL, null, pendingCall);
                return r;
            }
            if (pendingSmsNumber != null && pendingWhatsApp != null) { // efrul-port: whatsapp
                String n = WhatsApp.intl(pendingSmsNumber);
                Reply r = new Reply("פותח את וואטסאפ עם ההודעה ל" + pendingSmsName + ". נשאר ללחוץ שם על שלח.");
                r.act(Action.Kind.INTENT, null, WhatsApp.intent(pendingWhatsApp, n, pendingSmsText));
                Files.log("וואטסאפ נפתח לשליחה ל" + pendingSmsName);
                return r;
            }
            if (pendingSmsNumber != null) {
                if (!Device.canSendSms(ctx)) {
                    // אין הרשאה / אין טלפון: פותחים את אפליקציית ההודעות עם הטקסט מוכן
                    Reply r = new Reply("פותח את ההודעות לשליחה ל" + pendingSmsName + "...");
                    r.act(Action.Kind.SMS_APP, null, pendingSmsNumber + "|" + pendingSmsText);
                    return r;
                }
                try {
                    Device.sendSms(pendingSmsNumber, pendingSmsText);
                    Files.log("SMS נשלח ל" + pendingSmsName);
                    return new Reply("ההודעה נשלחה ל" + pendingSmsName + ".");
                } catch (Throwable e) {
                    Reply r = new Reply("השליחה נכשלה: " + Files.why(e));
                    r.error = true;
                    return r;
                }
            }
            if (pendingClearNotes) {
                notes.clear();
                return new Reply("הפתקים נמחקו (עותק אחרון נשמר בקובץ notes.bak.txt).");
            }
            if (pendingClearReminders) {
                Reminders.clear(ctx);
                return new Reply("כל התזכורות נמחקו.");
            }
            if (pendingDeleteCmd != null) {
                Commands.remove(ctx, pendingDeleteCmd.id);
                return new Reply("הפקודה \"" + pendingDeleteCmd.name() + "\" נמחקה.");
            }
            if (pendingRestore) {
                pendingRestore = false;
                return restoreConfirmed();
            }
            if (pendingLater != null) {
                Later l = pendingLater;
                pendingLater = null;
                return l.run();
            }
            return new Reply("אין פעולה שמחכה לאישור.");
        } finally {
            clearPending();
        }
    }

    void clearPending() {
        pendingCall = null;
        pendingCallName = null;
        pendingClearNotes = false;
        pendingClearReminders = false;
        pendingSmsNumber = null;
        pendingSmsName = null;
        pendingSmsText = null;
        pendingWhatsApp = null; // efrul-port: whatsapp
        pendingDeleteCmd = null;
        pendingRestore = false;
        pendingLater = null;
        pendingAnswer = null;
        namingId = 0;
    }

    boolean hasPending() {
        return pendingCall != null || pendingSmsNumber != null || pendingClearNotes || pendingClearReminders || pendingDeleteCmd != null
                || pendingRestore || pendingLater != null;
    }

    /** פיסוק מדובר: "פסיק" -> ",", "נקודה" -> ".", "רד שורה" -> שורה חדשה. */
    static String spoken(String raw) {
        String s = " " + raw.replace('\n', ' ') + " ";
        String nb = "(?<![א-ת])", na = "(?![א-ת])";
        s = s.replaceAll(nb + "(פסקה חדשה|פיסקה חדשה)" + na, "\n\n");
        s = s.replaceAll(nb + "(רד שורה|תרד שורה|ירד שורה|רדי שורה|לרדת שורה|שורה חדשה|ירידת שורה)" + na, "\n");
        // המזהה מוסיף לפעמים פיסוק משלו סביב המילה ("מהגדר. פסיק", "למעלה, נקודה") - הסימן שנאמר מחליף אותו
        String asr = "[,.?!:;]*[ \\t]*", after = "[,.;]?";
        s = s.replaceAll(asr + nb + "(סימן שאלה)" + na + after, "?");
        s = s.replaceAll(asr + nb + "(סימן קריאה)" + na + after, "!");
        s = s.replaceAll(asr + nb + "(נקודתיים)" + na + after, ":");
        s = s.replaceAll(asr + nb + "(נקודה|נקודה סופית)" + na + after, ".");
        s = s.replaceAll(asr + nb + "(פסיק)" + na + after, ",");
        s = s.replaceAll("[ \t]+([,.?!:])", "$1");          // בלי רווח לפני סימן
        s = s.replaceAll("([,.?!:])(?=[^\\s,.?!:])", "$1 ");  // רווח אחרי סימן
        s = s.replaceAll("[ \t]*\n[ \t]*", "\n");
        s = s.replaceAll("[ \t]+", " ");
        return s.replaceAll("^ +| +$", "");
    }

    /** מחבר את הקטעים לטקסט אחד. */
    static String dictText(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n' && !p.matches("(?s)^[,.?!:\\n].*")) sb.append(' ');
            sb.append(p);
        }
        return sb.toString();
    }

    // ---------- עזרה ----------

    static final String[] EXAMPLES = {
            "מה השעה", "מה פרשת השבוע", "מתי השקיעה", "מתי חנוכה", "מי היה הרמב\"ם", "מה המספר של אבא",
            "תזכיר לי בעוד 10 דקות לכבות את הגז", "תעיר אותי בשש וחצי", "טיימר לעשר דקות",
            "כמה זה 15 אחוז מ-240", "כמה סוללה יש", "רשום פתק לקנות חלב",
            "מי התקשר אליי", "צלם תמונה", "תקליט", "תהילים יומי", "איפה אני",
            "בוקר טוב", "מה הדף היומי", "מתי כ\"ג אדר", "כמה זה 5 מייל בקילומטרים"};

    // ---------- שעה ותאריך ----------

    static final String[] DAYS = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
    static final String[] MONTHS = {"בינואר", "בפברואר", "במרץ", "באפריל", "במאי", "ביוני",
            "ביולי", "באוגוסט", "בספטמבר", "באוקטובר", "בנובמבר", "בדצמבר"};

    static String inMinutes(int m) {
        if (m <= 0) return "מתחיל עכשיו";
        if (m < 60) return m == 1 ? "בעוד דקה" : "בעוד " + m + " דקות";
        int h = m / 60, r = m % 60;
        String hs = h == 1 ? "שעה" : h == 2 ? "שעתיים" : h + " שעות";
        return "בעוד " + hs + (r > 0 ? " ו-" + r + " דקות" : "");
    }

    // ---------- כלי טלפון: שיחות, הודעות, יומן, מצלמה, הקלטה, מיקום, תהילים... ----------

    boolean granted(String perm) {
        return ctx.checkCallingOrSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** בקשת הרשאה מיד; אחרי האישור הבקשה נשלחת שוב לבד. */
    static Reply needPerm(String why, String retry, String... perms) {
        Reply r = new Reply(why);
        StringBuilder sb = new StringBuilder();
        for (String p : perms) sb.append(sb.length() > 0 ? "," : "").append(p);
        r.act(Action.Kind.PERMIT, null, sb + "|" + retry);
        return r;
    }

    static String uri(android.content.Intent i) {
        if (i == null) return null; // בבדיקות על בדלי android שרשור כמו putExtra מחזיר null
        return i.toUri(android.content.Intent.URI_INTENT_SCHEME);
    }

    static Reply fail(String text) {
        Reply r = new Reply(text);
        r.error = true;
        return r;
    }

    /** "היום 14:05" / "אתמול 09:30" / "3.12 18:00" */
    static String ago(long t) {
        Calendar c = Calendar.getInstance(), now = Calendar.getInstance();
        c.setTimeInMillis(t);
        String hm = new SimpleDateFormat("HH:mm", Locale.ROOT).format(c.getTime());
        long days = HebDate.rdOf(now) - HebDate.rdOf(c);
        if (days == 0) return "היום " + hm;
        if (days == 1) return "אתמול " + hm;
        if (days < 7) return dayName(c) + " " + hm;
        return c.get(Calendar.DAY_OF_MONTH) + "." + (c.get(Calendar.MONTH) + 1) + " " + hm;
    }

    /** תשובה למיקום שנמצא (או null). נבנית בתהליכון הראשי. */
    static Reply locationReply(Context c, android.location.Location l) {
        if (l == null) {
            Reply r = fail("לא הצלחתי למצוא מיקום. בדוק שה-GPS דלוק, ונסה ליד חלון או בחוץ.");
            r.act(Action.Kind.INTENT, "הגדרות מיקום", uri(new android.content.Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
            return r;
        }
        double[] near = Phone.nearestCity(l.getLatitude(), l.getLongitude());
        int idx = (int) near[0];
        Zmanim.City city = Zmanim.city(idx);
        long ageMin = (System.currentTimeMillis() - l.getTime()) / 60000;
        String dist = near[1] < 1 ? "" : String.format(Locale.ROOT, " (%.0f ק\"מ)", near[1]);
        StringBuilder sb = new StringBuilder();
        sb.append(near[1] < 8 ? "ב" + city.name : "העיר הקרובה ברשימה: " + city.name + dist);
        sb.append(String.format(Locale.ROOT, "\n%.5f, %.5f (דיוק %d מ')", l.getLatitude(), l.getLongitude(), Math.round(l.getAccuracy())));
        if (ageMin > 2) sb.append("\nמיקום מלפני ").append(ageMin).append(" דקות");
        Reply r = new Reply(sb.toString());
        r.title = "המיקום שלך";
        r.speech = near[1] < 8 ? "אתה ב" + city.name : "העיר הקרובה היא " + city.name + ", במרחק " + Math.round(near[1]) + " קילומטר";
        String text = String.format(Locale.ROOT, "https://maps.google.com/?q=%.5f,%.5f", l.getLatitude(), l.getLongitude());
        if (idx != Prefs.city(c)) r.act(Action.Kind.CITY, "זמני היום לפי " + city.name, String.valueOf(idx));
        r.act(Action.Kind.COPY, "העתק מיקום", text);
        return r;
    }

    static Reply gematria(String w) {
        String s = w.trim().replaceAll("^(של |המילה |את )", "").trim();
        if (s.matches("\\d{1,4}")) {
            int n = Integer.parseInt(s);
            if (n <= 0 || n >= 1000) return new Reply("אפשר לכתוב באותיות מספרים בין 1 ל-999.");
            Reply r = new Reply(n + " = " + HebDate.gematria(n));
            r.title = "באותיות";
            return r;
        }
        int v = Tehillim.gematria(s);
        if (v == 0) return fail("אפשר לחשב גימטריה רק לאותיות עבריות.");
        Reply r = new Reply(s + " = " + v);
        r.title = "גימטריה";
        r.speech = s + " בגימטריה " + v;
        r.act(Action.Kind.COPY, "העתק", String.valueOf(v));
        return r;
    }

    // ---------- רשימת קניות ----------

    static final String LIST = "(רשימת הקניות|רשימת קניות|הרשימה|רשימה)";

    /** טקסט כמעט גולמי - עם פסיקים (הנרמול הרגיל מוחק אותם), לפירוק פריטים. */
    static String soft(String raw) {
        String t = raw.replace('׳', '\'').replace('״', '"').replace("״", "\"");
        t = t.replace(":", " ").replace(",", " , ").replaceAll("[?!.;]+(\\s|$)", " ");
        return t.replaceAll("\\s+", " ").trim();
    }

    // ---------- ניקוי השיחה ----------

    /** ארגומנט של CLEAR_CHAT: למחוק גם את יומן הבקשות ("היסטוריה"). */
    static final String HISTORY = "history";

    static Reply clearChat(String t) {
        if (!t.matches("^(נקה|תנקה|נקי|תנקי|מחק|תמחק|מחקי|תמחקי|אפס|תאפס)( .*)?$")) {
            if (t.matches("^(שיחה חדשה|התחל שיחה חדשה|תתחיל שיחה חדשה|נתחיל מחדש)$")) {
                return new Reply("מתחילים שיחה חדשה.").act(Action.Kind.CLEAR_CHAT, null, null);
            }
            return null;
        }
        if (t.matches(".*(הבקשה|השאלה|ההודעה|התשובה|הפקודה) האחרונה.*")) {
            return new Reply("הבקשה האחרונה נמחקה.").act(Action.Kind.CLEAR_LAST, null, null);
        }
        // "מחק היסטוריה" - גם יומן הבקשות, לא רק המסך (21.12.2026: "היסטוריה" בשיחה הבאה הביא הכול)
        if (t.matches(".*(היסטוריה|היסטוריית|ההיסטוריה|ההיסטוריית).*")) {
            return new Reply("השיחה וההיסטוריה נמחקו.").act(Action.Kind.CLEAR_CHAT, null, HISTORY);
        }
        if (t.matches(".*(שיחה|שיחות|המסך|הצ'אט|הצאט).*") && !Understand.foreign(t)) { // "תנקה את המסך של הרכב"
            return new Reply("השיחה נוקתה.").act(Action.Kind.CLEAR_CHAT, null, null);
        }
        return null;
    }

    /** מילות מפתח -> אינדקס ב-Zmanim.NAMES. הארוך קודם. */
    static final String[][] ZMAN_WORDS = {
            {"סוף זמן קריאת שמע", "4"}, {"סוף זמן ק\"ש", "4"}, {"זמן קריאת שמע", "4"}, {"קריאת שמע", "4"}, {"ק\"ש", "4"},
            {"סוף זמן תפילה", "6"}, {"זמן תפילה", "6"}, {"סוף זמן תפלה", "6"},
            {"עלות השחר", "0"}, {"הנץ", "2"}, {"נץ החמה", "2"}, {"זריחה", "2"}, {"הזריחה", "2"},
            {"חצות", "7"}, {"מנחה גדולה", "8"}, {"מנחה קטנה", "9"}, {"פלג המנחה", "10"}, {"פלג", "10"},
            {"השקיעה", "11"}, {"שקיעה", "11"}, {"צאת הכוכבים", "12"}, {"רבנו תם", "13"}, {"רבינו תם", "13"},
            {"רבנותם", "13"}, {"רבינותם", "13"}, {"ר\"ת", "13"}};

    // ---------- לוח עברי ----------

    static String dayName(Calendar c) {
        int dow = c.get(Calendar.DAY_OF_WEEK) - 1;
        return dow == 6 ? "שבת" : "יום " + DAYS[dow];
    }

    static String gregText(Calendar c) {
        return c.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR);
    }

    /** מספר טלפון שהוכתב (ספרות או מילים) - רק אם כל הטקסט הוא מספר. null אחרת. */
    static String rawNumber(String s) {
        String q = s.trim().replaceFirst("^-", "").replaceFirst("^(ה|ל)?(מספר|טלפון)\\s+", "").trim();
        if (q.length() == 0) return null;
        String[] w = q.split("\\s+");
        HebNum.Digits d = HebNum.digits(w, 0);
        if (d == null || d.words != w.length || d.digits.replace("+", "").length() < 3) return null;
        return d.digits;
    }

    // ---------- ויקיפדיה ----------

    static final Pattern WIKI = Pattern.compile(
            "^(מי (זה|זאת|היה|הייתה|היתה|הוא|היא|הם|היו)|מה (זה|זאת|זו|הוא|היא|הם|הן|היה|הייתה|פירוש|המשמעות של)|"
                    + "ספר לי על|תספר לי על|ספרי לי על|מידע על|חפש|תחפש|חפשי|חפש בויקיפדיה|ויקיפדיה|אנציקלופדיה|"
                    + "מה אתה יודע על|הסבר על|תסביר על|תסביר לי מה זה|הסבר מה זה)\\s+(.+)$");

    /** "ערך ברית מילה", "תחפש לי את הערך ברית מילה", "פתח את הערך של ..." (23.12.2026). */
    static final Pattern ENTRY = Pattern.compile("^(?:(?:חפש|תחפש|חפשי|פתח|תפתח|פתחי|הצג|תציג|הראה|תראה|קרא|תקרא|הקרא|תקריא|מצא|תמצא|תביא|תן)\\s+)?"
            + "(?:לי\\s+)?(?:את\\s+)?ה?ערך\\s+(?:של\\s+|על\\s+|בשם\\s+)?(.+)$");
    /** מילים שבין "חפש" לשם הערך: "חפש לי ...", "חפש בויקישיבה ...". */
    private static final Pattern ENTRY_LEAD = Pattern.compile("^(?:לי\\s+|על\\s+|ב(?:ויקי|ווקי)\\S*\\s+(?:את\\s+)?|באנציקלופדיה\\s+(?:את\\s+)?|במכלול\\s+(?:את\\s+)?|(?:את\\s+)?ה?ערך\\s+)+(?=\\S)");

    static String wikiQuery(String t) {
        Matcher m = ENTRY.matcher(t);
        if (!m.find()) {
            m = WIKI.matcher(t);
            if (!m.find()) return null;
        }
        String q = ENTRY_LEAD.matcher(m.group(m.groupCount()).trim()).replaceFirst("").trim();
        return q.length() > 0 ? q : null;
    }

    // ----- תזכורות לפי זמני היום ותזכורות חוזרות -----

    /** זמן מזמני היום שזוהה במשפט. offset בדקות (שלילי = לפני), dow = יום מחייב (0 = כל יום). */
    static final class ZmanSpec {
        final int idx, offset, dow;
        final String rest;
        final boolean defaulted;

        ZmanSpec(int idx, int offset, int dow, String rest, boolean defaulted) {
            this.idx = idx;
            this.offset = offset;
            this.dow = dow;
            this.rest = rest;
            this.defaulted = defaulted;
        }

        String time() {
            return "z" + idx + (offset < 0 ? "-" : "+") + Math.abs(offset);
        }

        String describe() {
            return Reminders.offsetText(Math.abs(offset), offset < 0) + Reminders.zmanName(idx);
        }
    }

    /** {ביטוי, אינדקס ב-Zmanim (99 = הדלקת נרות), יום מחייב}. "חצות" לבד לא נכלל (אולי הכוונה לחצות הלילה). */
    static final String[][] ZMAN_REMIND = {
            {"הדלקת נרות", "99", "6"}, {"הדלקת הנרות", "99", "6"}, {"כניסת שבת", "99", "6"}, {"כניסת השבת", "99", "6"},
            {"סוף זמן קריאת שמע", "4", "0"}, {"סוף זמן ק\"ש", "4", "0"}, {"זמן קריאת שמע", "4", "0"}, {"קריאת שמע", "4", "0"},
            {"סוף זמן תפילה", "6", "0"}, {"סוף זמן תפלה", "6", "0"}, {"זמן תפילה", "6", "0"},
            {"עלות השחר", "0", "0"}, {"נץ החמה", "2", "0"}, {"הנץ", "2", "0"}, {"הזריחה", "2", "0"}, {"זריחה", "2", "0"},
            {"חצות היום", "7", "0"}, {"מנחה גדולה", "8", "0"}, {"מנחה קטנה", "9", "0"}, {"פלג המנחה", "10", "0"},
            {"שקיעת החמה", "11", "0"}, {"השקיעה", "11", "0"}, {"שקיעה", "11", "0"},
            {"צאת הכוכבים", "12", "0"}, {"צאת השבת", "12", "7"}, {"יציאת שבת", "12", "7"}, {"יציאת השבת", "12", "7"}};

    /**
     * "עשר דקות לפני השקיעה", "רבע שעה אחרי צאת הכוכבים", "בצאת הכוכבים", "לפני הדלקת נרות" (בלי כמה - 10 דקות).
     * בלי לפני/אחרי - רק עם ב' צמודה או "בזמן"/"עם", כדי ש"לקרוא קריאת שמע" לא ייתפס כזמן.
     */
    static ZmanSpec zmanIn(String s) {
        String[] w = s.trim().split("\\s+");
        String[] best = null;
        int bi = -1, bn = 0;
        boolean glued = false;
        for (String[] z : ZMAN_REMIND) {
            if (best != null && z[0].length() <= best[0].length()) continue;
            String[] a = z[0].split(" ");
            for (int i = 0; i + a.length <= w.length; i++) {
                boolean ok = true, g = false;
                for (int k = 0; k < a.length && ok; k++) {
                    String x = w[i + k];
                    if (k == 0 && !x.equals(a[0])) {
                        String pre = x.length() > a[0].length() && x.endsWith(a[0]) ? x.substring(0, x.length() - a[0].length()) : null;
                        ok = pre != null && pre.matches("^(ב|ב-|ל|ל-)$");
                        g = ok && pre.startsWith("ב");
                    } else if (k > 0) {
                        ok = x.equals(a[k]);
                    }
                }
                if (ok) {
                    best = z;
                    bi = i;
                    bn = a.length;
                    glued = g;
                    break;
                }
            }
        }
        if (best == null) return null;
        int start = bi, end = bi + bn, sign = 0, off = 0;
        boolean defaulted = false;
        int j = bi - 1;
        if (j >= 0 && (w[j].equals("לפני") || w[j].equals("אחרי") || w[j].equals("קודם"))) {
            sign = w[j].equals("אחרי") ? 1 : -1;
            start = j;
            j--;
            for (int k = Math.min(3, j + 1); k >= 1; k--) {
                String[] sub = java.util.Arrays.copyOfRange(w, j - k + 1, j + 1);
                int[] used = {0};
                int mins = HebNum.duration(sub, 0, used);
                if (mins > 0 && used[0] == k) {
                    off = Math.min(mins, 24 * 60);
                    start = j - k + 1;
                    break;
                }
            }
            if (off == 0) {
                off = 10;
                defaulted = true;
            }
        } else if (j >= 0 && (w[j].equals("בזמן") || w[j].equals("עם") || w[j].equals("ב"))) {
            start = j;
        } else if (!glued) {
            return null;
        }
        StringBuilder rest = new StringBuilder();
        for (int k = 0; k < w.length; k++) {
            if (k >= start && k < end) continue;
            if (rest.length() > 0) rest.append(' ');
            rest.append(w[k]);
        }
        return new ZmanSpec(Integer.parseInt(best[1]), sign * off, Integer.parseInt(best[2]), rest.toString(), defaulted);
    }

    static String reminderText(String s) {
        String what = s.trim().replaceFirst("^(ל|ש|על|את)\\s+", "").trim();
        return what.length() == 0 ? "תזכורת" : what;
    }

    static final String[] WEEKDAYS = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי"};

    static final Pattern REPEAT = Pattern.compile(
            "(^|\\s)כל (יום (ראשון|שני|שלישי|רביעי|חמישי|שישי)|שבוע ביום (ראשון|שני|שלישי|רביעי|חמישי|שישי)|ערב שבת|מוצאי שבת|מוצ\"ש|יום שבת|שבת|יום|בוקר|ערב|לילה)(?=\\s|$)");

    /** "כל יום" בתחילת הבקשה, או ממש לפני שעה/זמן - ולא "...לבדוק את כל יום ההולדת" בתוך הטקסט. */
    static boolean repeatIntended(String rest, Matcher rp, Calendar now) {
        if (rest.matches("(^|.*\\s)(מחר|בעוד|עוד)(\\s.*|$)")) return false;
        if (rp.start() == 0) return true;
        String after = rest.substring(rp.end()).trim();
        if (after.length() == 0) return false;
        Calendar mid = (Calendar) now.clone();
        mid.set(Calendar.HOUR_OF_DAY, 0);
        mid.set(Calendar.MINUTE, 0);
        return zmanIn(after) != null || HebNum.parseWhen(after, mid, true) != null;
    }

    // ----- המרת תאריכים -----

    static String relDays(long left) {
        if (left == 0) return "היום";
        if (left == 1) return "מחר";
        if (left == -1) return "אתמול";
        return left > 0 ? "בעוד " + left + " ימים" : "לפני " + (-left) + " ימים";
    }

    private static String bare(String w) {
        return w.length() > 3 ? w.replaceFirst("^[ולבמהכש]{1,2}(?=..)", "") : w;
    }

    /** כל מילות התוכן של q נמצאות בטקסט, גם עם אות שימוש אחרת: "הבנק" ב"להתקשר לבנק", "המידות של הארון" ב"מידות הארון". */
    static boolean sameWords(String text, String q) {
        java.util.Set<String> in = new java.util.HashSet<>();
        for (String w : text.split("[^א-תa-zA-Z0-9\"']+")) {
            in.add(w);
            in.add(bare(w));
        }
        int n = 0;
        for (String w : q.trim().split("\\s+")) {
            if (w.length() < 2 || w.matches("של|על|את|עם|לגבי|בנושא")) continue;
            n++;
            if (!in.contains(w) && !in.contains(bare(w))) return false;
        }
        return n > 0;
    }

    static String join(List<String> l, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) sb.append(sep);
            sb.append(s);
        }
        return sb.toString();
    }

    // ---------- מתודות שמוגדרות בשכבות העליונות ----------

    abstract Zmanim.City city();
    abstract Reply saveNickname(String who, String nickName);
    abstract Reply time();
    /** אחרי "כן" ל"שחזר הגדרות" (AssistantTools). */
    abstract Reply restoreConfirmed();
    /** סדר הכללים (Assistant) - פקודה שהיא בקשה לעוזר מריצה דרכו את הבקשה. */
    abstract Reply handleInner(String raw, String t);


}
