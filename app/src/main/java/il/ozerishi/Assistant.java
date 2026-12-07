package il.ozerishi;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * הבנת בקשות בעברית לפי כללים (בלי מודל שפה): שעה ותאריך, אנשי קשר, ויקיפדיה, פתקים, תזכורות.
 * מקבל טקסט ומחזיר Reply: מה להציג, מה להקריא, ופעולות/בחירות אפשריות.
 * לא נוגע בממשק - MainActivity מציג ומבצע.
 */
final class Assistant {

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
            LOCATE,
            /** arg = אינדקס עיר */ CITY
        }

        final Kind kind;
        final String label;
        final String arg;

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
        /** המשך של התשובה הקודמת (ערך באנציקלופדיה) - מצורף לאותו כרטיס. */
        boolean append;
        /** בצירוף לכרטיס: שורה חדשה בלבד, בלי שורה ריקה (מצב רשימה). */
        boolean tight;
        /** בצירוף לכרטיס: מפריד מדויק (הכתבה - רווח או כלום). גובר על tight. */
        String sep;

        Reply(String text) {
            this.text = text;
        }

        String speakText() {
            if (speech != null) return speech;
            return title != null ? title + ". " + text : text;
        }

        Reply act(Action.Kind k, String label, String arg) {
            actions.add(new Action(k, label, arg));
            return this;
        }
    }

    private final Context ctx;
    private final Wiki wiki = new Wiki();
    private final Notes notes;
    private final ShoppingList shop;

    // הקשר שיחה
    private Wiki.Article article;
    private int articlePos;
    private String pendingCall;      // מספר שמחכה לאישור חיוג
    private String pendingCallName;
    private boolean pendingClearNotes;
    private String pendingSmsNumber, pendingSmsName, pendingSmsText;
    private boolean pendingClearReminders;
    private Contacts.Person lastPerson;
    private Phone.Call lastCaller;
    private Phone.Sms lastSms;
    private long stopwatchStart;
    private Reply lastReply;
    /** מצב רשימה: כל משפט = פריט. null כשהמצב כבוי. */
    private volatile List<String> listItems;
    private String listTitle;
    private boolean listShop;
    /** מצב הכתבה: הטקסט נכתב ברצף (listItems = הקטעים), נשמר לקובץ ב"עצור הכתבה". */
    private boolean dictMode;

    /** תוכן לוח ההעתקה - MainActivity מעדכן לפני כל בקשה (קריאה מהלוח אפשרית רק בתהליכון הראשי). */
    static volatile String clip;

    Assistant(Context c) {
        ctx = c.getApplicationContext();
        notes = new Notes(ctx);
        shop = new ShoppingList(ctx);
    }

    Wiki wiki() { return wiki; }

    // ---------- נרמול ----------

    static String normalize(String s) {
        String t = s.replace('׳', '\'').replace('״', '"').replace('״', '"').replace('׳', '\'');
        t = t.replaceAll("(?i)(אס\\.? ?אם\\.? ?אס|אסאמאס|אס אמ אס|אסמס|s\\.?m\\.?s)", "סמס");
        t = t.replaceAll("[?!,.:;]+(\\s|$)", " ");
        t = t.replaceAll("\\s+", " ").trim();
        return t;
    }

    private static final Pattern YES = Pattern.compile("^((כן|אישור|בטח|נכון|אוקיי|אוקי|יאללה)( .*)?|(תתקשר|חייג|תחייג|שלח|תשלח)( את זה| אותה| אותו| לו| לה)?)$");
    private static final Pattern NO = Pattern.compile("^((לא|עזוב|תעזוב|אל תתקשר|אל תשלח)( .*)?|ביטול|בטל|תבטל)$");

    /** הנקודה המרכזית: טקסט מהמשתמש -> תשובה. רץ בתהליכון רקע (ויקיפדיה ואנשי קשר יכולים לקחת זמן). */
    Reply handle(String raw) {
        String t = normalize(raw);
        // "חזור על זה" - לפני בדיקת האישורים, כדי לא לבטל שאלה שמחכה לתשובה
        if (t.matches("^(חזור על זה|תחזור על זה|תחזור על זה שוב|תחזור שוב|חזור שוב|תגיד שוב|תגיד עוד פעם|עוד פעם|מה אמרת|לא שמעתי|תקריא שוב|הקרא שוב|תחזור על התשובה)$")) {
            if (lastReply == null) return new Reply("עוד לא אמרתי כלום בשיחה הזו.");
            Reply r = new Reply(lastReply.text);
            r.title = lastReply.title;
            r.speech = lastReply.speech;
            return r;
        }
        Reply r = handleInner(raw, t);
        boolean auto = false;
        for (Action a : r.actions) if (a.label == null) auto = true;
        if (!auto && !r.error) lastReply = r;
        return r;
    }

    private Reply handleInner(String raw, String t) {
        if (t.length() == 0) return new Reply("לא שמעתי כלום. נסה שוב.");
        if (listItems != null) return listStep(raw, t);

        Reply confirm = handlePending(t);
        if (confirm != null) return confirm;

        Matcher m;
        // חירום - לפני הכול (גם לפני "עזרה")
        if (t.matches("^(חירום|מצב חירום|עזרה דחופה|הצילו|קריאת חירום|שיחת חירום|אני צריך עזרה דחופה|אני צריכה עזרה דחופה|תעזור לי דחוף|עזרה מהר)$")) {
            return emergency();
        }
        if (t.matches("^(בוא |אני רוצה |תתחיל |התחל |פתח |תפתח )?(נכתיב |להכתיב |לעשות |נעשה )?(הכתבה|הכתבה חדשה|מצב הכתבה|הכתבה ארוכה)$")
                || t.matches("^(אני רוצה להכתיב|תכתוב מה שאני אומר|תקליד מה שאני אומר|כתוב מה שאני אומר)$")) {
            return listStart(false, null, true);
        }
        if ((m = Pattern.compile("^(בוא |אני רוצה |תתחיל |התחל |פתח |תפתח )?(להכתיב |לכתוב |לרשום |נכתוב |נרשום )?"
                + "(רשימה חדשה|רשימת קניות חדשה|מצב רשימה|רשימה ארוכה|רשימה)( של| בשם)?( (.+))?$").matcher(t)).find()
                && (m.group(1) != null || m.group(2) != null || !m.group(3).equals("רשימה") || m.group(4) == null && m.group(6) == null)) {
            return listStart(m.group(3).contains("קניות"), m.group(6), false);
        }
        if (t.matches("^(עזרה|מה אתה יודע( לעשות)?|מה אפשר( לעשות)?|איך משתמשים|תעזור לי)$")) return help();
        if (t.matches("^(המשך|תמשיך|עוד|הלאה|ועוד|המשך לקרוא|תמשיך לקרוא)$")) return more();
        Reply ext = extra(t, raw);
        if (ext != null) return ext;
        if (t.matches(".*(מה השעה|מה השעה עכשיו|כמה השעה|השעה עכשיו).*")) return time();
        if (t.matches(".*(פרשת השבוע|פרשת שבוע|איזו פרשה|איזה פרשה|מה הפרשה|פרשה השבוע).*")) return parasha(t.contains("הבא"));
        if (t.matches(".*(תאריך עברי|איזה תאריך עברי|מה התאריך העברי).*")) return date(true);
        if (t.matches(".*(מה התאריך|איזה תאריך|איזה יום היום|מה היום|תאריך היום|איזה יום).*")) return date(false);

        if (t.matches(".*(מה יש לי|מה מתוכנן|מה בלוח|לוח השנה|לוח שנה|יומן|אירועים|פגישות).*")) {
            int days = t.contains("מחר") ? -1 : t.contains("שבוע") ? 7 : 0;
            return agenda(days);
        }
        if (t.matches("^(תתקשר|התקשר|חייג) אליו$") && lastPerson != null && !lastPerson.numbers.isEmpty()) {
            return askCall(lastPerson.name, lastPerson.numbers.get(0));
        }
        if ((m = Pattern.compile("^(תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|תתקשרי|התקשרי)( אל| ל| ל-|)\\s*(.+)$").matcher(t)).find()) {
            return call(stripL(m.group(3)));
        }
        if ((m = Pattern.compile("^(מה )?(ה)?(מספר|טלפון|מספר הטלפון|הטלפון|המספר)( של| ל)\\s*(.+)$").matcher(t)).find()) {
            return number(m.group(5));
        }

        if ((m = Pattern.compile("^(תזכיר לי|הזכר לי|תזכורת|תזכירי לי|תעשה לי תזכורת|קבע תזכורת)\\s*(.*)$").matcher(t)).find()) {
            return remind(m.group(2));
        }
        if ((m = Pattern.compile("^(מחק|בטל|תמחק|תבטל|הסר|תסיר|מחקי|בטלי)( את)? (ה)?תזכורת( מספר)?\\s+(.+)$").matcher(t)).find()) {
            return deleteReminder(m.group(5));
        }
        if (t.matches(".*(אילו|איזה|מה ה|רשימת ה|הקרא את ה|תקריא את ה)?תזכורות.*") && !t.contains("מחק") && !t.contains("בטל")) {
            return listReminders();
        }
        if (t.matches("^(מחק|בטל|תמחק|תבטל|נקה) (את )?(כל )?(ה)?תזכורות$")) {
            pendingClearReminders = true;
            return new Reply("למחוק את כל התזכורות?").act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
        }

        if ((m = Pattern.compile("^(רשום|תרשום|תרשמי|רשמי|פתק|תכתוב|כתוב|שמור פתק|תשמור|רשום פתק|פתק חדש)( ש| לי| פתק|:)?\\s*(.+)$").matcher(t)).find()
                && !m.group(3).matches("^(ים|ים שלי)$")) {
            return addNote(m.group(3));
        }
        if (t.matches(".*(מה רשמתי|הפתקים|פתקים|תקרא פתקים|הקרא פתקים|מה כתבתי).*") && !t.startsWith("מחק")) {
            return listNotes();
        }
        if (t.matches("^(מחק|נקה|תמחק) (את )?(כל )?(ה)?פתקים$")) {
            pendingClearNotes = true;
            return new Reply("למחוק את כל הפתקים?").act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
        }

        String q = wikiQuery(t);
        if (q != null) return lookup(q, true);
        // לא זוהתה בקשה: אולי זה שם של ערך
        Reply r = lookup(t, false);
        if (r != null) return r;
        return notUnderstood(t);
    }

    /** "לא הבנתי" עם 2-3 הצעות לבקשות דומות (כפתורים). */
    private static Reply notUnderstood(String t) {
        List<String> near = Suggest.closest(t, 3);
        if (near.isEmpty()) {
            Reply none = new Reply("לא הבנתי את הבקשה. אפשר לנסות ניסוח אחר, או לומר \"עזרה\".");
            none.error = true;
            return none;
        }
        Reply r = new Reply("לא הבנתי את הבקשה. אולי התכוונת ל:\n• " + join(near, "\n• "));
        r.error = true;
        r.speech = "לא הבנתי. אולי התכוונת ל: " + join(near, ", או ");
        for (String s : near) r.act(Action.Kind.ASK, s, s);
        if (!near.contains("עזרה")) r.act(Action.Kind.ASK, "עזרה", "עזרה");
        return r;
    }

    private static String stripL(String s) {
        s = s.trim();
        if (s.startsWith("ל-")) return s.substring(2).trim();
        return s;
    }

    // ---------- אישורים ----------

    private Reply handlePending(String t) {
        boolean any = hasPending();
        if (!any) return null;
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

    /** אישור הפעולה הממתינה (גם מכפתור או ממקש החיוג). */
    Reply confirm() {
        try {
            if (pendingCall != null) {
                Reply r = new Reply("מתקשר ל" + pendingCallName + "...");
                r.act(Action.Kind.CALL, null, pendingCall);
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
                    Reply r = new Reply("השליחה נכשלה: " + e.getMessage());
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
    }

    boolean hasPending() {
        return pendingCall != null || pendingSmsNumber != null || pendingClearNotes || pendingClearReminders;
    }

    // ---------- מצב רשימה ----------

    /** האם להקשיב שוב לבד אחרי תשובה (שאלת אישור, או מצב רשימה). */
    boolean wantsListen() {
        return hasPending() || listItems != null;
    }

    boolean inList() {
        return listItems != null;
    }

    private Reply listStart(boolean shopping, String title, boolean dict) {
        listItems = new ArrayList<>();
        dictMode = dict;
        listShop = shopping;
        if (dict) {
            listTitle = null;
            Reply r = new Reply("דבר, ואני כותב. אפשר לומר \"פסיק\", \"נקודה\", \"סימן שאלה\", \"רד שורה\".\n"
                    + "\"מחק את האחרון\" - מוחק את הקטע האחרון. \"עצור הכתבה\" - שומר לקובץ. \"בטל הכתבה\" - בלי לשמור.");
            r.title = "הכתבה";
            r.speech = "מצב הכתבה. דבר.";
            return r;
        }
        listTitle = title == null || title.trim().length() == 0 ? null : title.trim();
        Reply r = new Reply("כל משפט שתגיד ייכנס כשורה נפרדת.\n"
                + "\"מחק את האחרון\" - מוחק שורה. \"סיים\" - שומר" + (shopping ? " ברשימת הקניות" : " כפתק") + ". \"בטל רשימה\" - בלי לשמור.");
        r.title = listCardTitle();
        r.speech = "מצב רשימה. אמור את הפריט הראשון.";
        return r;
    }

    private String listCardTitle() {
        if (dictMode) return "הכתבה";
        return listShop ? "רשימת קניות" : listTitle != null ? "רשימה: " + listTitle : "רשימה";
    }

    private Reply listLine(String text, String speech) {
        Reply r = new Reply(text);
        r.title = listCardTitle();
        r.append = true;
        r.tight = true;
        r.speech = speech;
        return r;
    }

    /** פיסוק מדובר: "פסיק" -> ",", "נקודה" -> ".", "רד שורה" -> שורה חדשה. */
    static String spoken(String raw) {
        String s = " " + raw.replace('\n', ' ') + " ";
        String nb = "(?<![א-ת])", na = "(?![א-ת])";
        s = s.replaceAll(nb + "(פסקה חדשה|פיסקה חדשה)" + na, "\n\n");
        s = s.replaceAll(nb + "(רד שורה|תרד שורה|ירד שורה|רדי שורה|לרדת שורה|שורה חדשה|ירידת שורה)" + na, "\n");
        s = s.replaceAll(nb + "(סימן שאלה)" + na, "?");
        s = s.replaceAll(nb + "(סימן קריאה)" + na, "!");
        s = s.replaceAll(nb + "(נקודתיים)" + na, ":");
        s = s.replaceAll(nb + "(נקודה|נקודה סופית)" + na, ".");
        s = s.replaceAll(nb + "(פסיק)" + na, ",");
        s = s.replaceAll("[ \t]+([,.?!:])", "$1");          // בלי רווח לפני סימן
        s = s.replaceAll("([,.?!:])(?=[^\\s,.?!:])", "$1 ");  // רווח אחרי סימן
        s = s.replaceAll("[ \t]*\n[ \t]*", "\n");
        s = s.replaceAll("[ \t]+", " ");
        return s.replaceAll("^ +| +$", "");
    }

    private Reply listStep(String raw, String t) {
        List<String> items = listItems;
        if (dictMode) return dictStep(raw, t);
        if (t.matches("^(סיים|סיימתי|תסיים|סיום|זהו|זה הכל|זה הכול|שמור|תשמור|שמור את הרשימה|סוף|סוף רשימה|סיים רשימה)$")) {
            return listFinish();
        }
        if (t.matches("^(בטל רשימה|בטל את הרשימה|תבטל את הרשימה|מחק את הרשימה|בטל הכל|בטל הכול|צא בלי לשמור)$")) {
            listItems = null;
            Reply r = new Reply("הרשימה בוטלה ולא נשמרה.");
            r.title = listCardTitle();
            return r;
        }
        if (t.matches("^(מחק|תמחק|בטל|תבטל|הסר|תסיר)( את)?( ה)?(אחרון|שורה האחרונה|פריט האחרון|האחרון|אחרונה)$|^(טעות|מחק)$")) {
            if (items.isEmpty()) return listLine("(הרשימה ריקה)", "הרשימה ריקה");
            String gone = items.remove(items.size() - 1);
            return listLine("✗ נמחק: " + gone, "נמחק");
        }
        if (t.matches("^(מה ברשימה|תקריא את הרשימה|הקרא את הרשימה|תקריא|כמה פריטים|כמה יש|מה יש ברשימה)$")) {
            if (items.isEmpty()) return listLine("(הרשימה ריקה)", "הרשימה ריקה");
            return listLine("עד עכשיו " + items.size() + " פריטים.", "עד עכשיו: " + android.text.TextUtils.join(", ", items));
        }
        String item = spoken(raw).trim().replaceAll("[.!?,;:]+$", "").replace('\n', ' ').trim();
        if (item.length() == 0) return listLine("(לא נשמע)", "");
        items.add(item);
        // בלי הקראה - כדי שאפשר יהיה להמשיך מיד לפריט הבא
        return listLine(items.size() + ". " + item, "");
    }

    private Reply dictStep(String raw, String t) {
        List<String> parts = listItems;
        if (t.matches("^(בטל הכתבה|בטל את ההכתבה|תבטל את ההכתבה|מחק את ההכתבה|צא בלי לשמור)$")) {
            listItems = null;
            dictMode = false;
            Reply r = new Reply("ההכתבה בוטלה ולא נשמרה.");
            r.title = "הכתבה";
            return r;
        }
        if (t.matches("^(מחק|תמחק|בטל|תבטל|הסר|תסיר)( את)?( ה)?(אחרון|קטע האחרון|משפט האחרון|האחרון|אחרונה)$|^(טעות|מחק)$")) {
            if (parts.isEmpty()) return listLine("(עוד לא נכתב כלום)", "");
            String gone = parts.remove(parts.size() - 1);
            return listLine("✗ נמחק: " + gone, "נמחק");
        }
        // "עצור הכתבה" - גם בסוף קטע ("... וזהו עצור הכתבה")
        Matcher m = Pattern.compile("^(.*?)[\\s,.]*(עצור|תעצור|עצרי|סיים|תסיים|סיום|סוף|הפסק|תפסיק|שמור|תשמור)( את)? (ה)?הכתבה[.!?]*$",
                Pattern.DOTALL).matcher(raw.trim());
        boolean stop = m.find();
        String text = spoken(stop ? m.group(1) : raw);
        Reply r = null;
        if (text.length() > 0) {
            parts.add(text);
            r = listLine(text, "");
            // ממשיכים באותה שורה; אחרי ירידת שורה / סימן - בלי רווח נוסף
            r.sep = parts.size() == 1 ? "\n" : text.matches("(?s)^[,.?!:\\n].*") ? "" : " ";
            if (r.sep.length() > 0 && dictText(parts.subList(0, parts.size() - 1)).endsWith("\n")) r.sep = "";
        }
        if (stop) return dictFinish();
        return r != null ? r : listLine("(לא נשמע)", "");
    }

    /** מחבר את הקטעים לטקסט אחד. */
    private static String dictText(List<String> parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0 && sb.charAt(sb.length() - 1) != '\n' && !p.matches("(?s)^[,.?!:\\n].*")) sb.append(' ');
            sb.append(p);
        }
        return sb.toString();
    }

    private Reply dictFinish() {
        List<String> parts = listItems;
        listItems = null;
        dictMode = false;
        String text = parts == null ? "" : dictText(parts).trim();
        if (text.length() == 0) {
            Reply r = new Reply("לא הוכתב כלום - לא נשמר קובץ.");
            r.title = "הכתבה";
            return r;
        }
        java.io.File f;
        try {
            java.io.File dir = new java.io.File(Files.dataDir(ctx), "הכתבות");
            dir.mkdirs();
            String name = "הכתבה " + new java.text.SimpleDateFormat("yyyy-MM-dd HH-mm", java.util.Locale.ROOT).format(new java.util.Date());
            f = new java.io.File(dir, name + ".txt");
            for (int i = 2; f.exists(); i++) f = new java.io.File(dir, name + " (" + i + ").txt");
            Files.writeUtf8(f, text + "\n", false);
        } catch (Throwable e) {
            return fail("השמירה נכשלה: " + e.getMessage());
        }
        Files.log("הכתבה נשמרה: " + f.getAbsolutePath());
        int words = text.split("\\s+").length;
        Reply r = new Reply(text);
        r.title = "ההכתבה נשמרה (" + words + " מילים)";
        r.speech = "ההכתבה נשמרה בקובץ.";
        android.content.Intent share = new android.content.Intent(android.content.Intent.ACTION_SEND);
        share.setType("text/plain");
        share.putExtra(android.content.Intent.EXTRA_TEXT, text.length() > 20000 ? text.substring(0, 20000) : text);
        r.act(Action.Kind.INTENT, "שתף / שלח", uri(share));
        r.text = text + "\n\n(נשמר ב: " + f.getAbsolutePath() + ")";
        return r;
    }

    private Reply listFinish() {
        List<String> items = listItems;
        listItems = null;
        if (items == null || items.isEmpty()) {
            Reply r = new Reply("הרשימה ריקה - לא נשמר כלום.");
            r.title = listCardTitle();
            return r;
        }
        try {
            if (listShop) {
                List<String> all = new ArrayList<>();
                for (String s : items) all.addAll(ShoppingList.split(s));
                shop.add(all);
            } else {
                notes.add((listTitle != null ? listTitle + ": " : "רשימה: ") + android.text.TextUtils.join(", ", items));
            }
        } catch (Throwable e) {
            return fail("השמירה נכשלה: " + e.getMessage());
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < items.size(); i++) sb.append(i + 1).append(". ").append(items.get(i)).append('\n');
        Reply r = new Reply(sb.toString().trim());
        r.title = (listShop ? "נוסף לרשימת הקניות" : "נשמר כפתק") + " (" + items.size() + " פריטים)";
        r.speech = "נשמרו " + items.size() + " פריטים" + (listShop ? " ברשימת הקניות." : " בפתק.");
        if (!listShop) r.act(Action.Kind.ASK, "הפתקים שלי", "הפתקים שלי");
        return r;
    }

    // ---------- עזרה ----------

    static final String[] EXAMPLES = {
            "מה השעה", "מה פרשת השבוע", "מתי השקיעה", "מתי חנוכה", "מי היה הרמב\"ם", "מה המספר של אבא",
            "תזכיר לי בעוד 10 דקות לכבות את הגז", "תעיר אותי בשש וחצי", "טיימר לעשר דקות",
            "כמה זה 15 אחוז מ-240", "כמה סוללה יש", "רשום פתק לקנות חלב",
            "מי התקשר אליי", "צלם תמונה", "תקליט", "תהילים יומי", "איפה אני",
            "בוקר טוב", "מה הדף היומי", "מתי כ\"ג אדר", "כמה זה 5 מייל בקילומטרים"};

    private Reply help() {
        Reply r = new Reply("אפשר לדבר או להקליד. דוגמאות:\n"
                + "• שעה ותאריך: \"מה השעה\", \"מה התאריך העברי\", \"מה פרשת השבוע\"\n"
                + "• זמני היום: \"מתי השקיעה\", \"סוף זמן קריאת שמע\", \"זמני היום\", \"מתי הדלקת נרות\", \"מתי יוצאת שבת\"\n"
                + "• חגים: \"מתי חנוכה\", \"כמה ימים לפסח\", \"ספירת העומר\", \"מתי ראש חודש\"\n"
                + "• אנשי קשר: \"מה המספר של משה\", \"תתקשר למשה\", \"שלח הודעה למשה שאני מאחר\"\n"
                + "• שעון: \"תעיר אותי בשש וחצי\", \"טיימר לרבע שעה\"\n"
                + "• תזכורות: \"תזכיר לי בעוד רבע שעה...\", \"תזכיר לי מחר בשמונה בבוקר...\"\n"
                + "• פתקים: \"רשום פתק...\", \"מה רשמתי\", \"מה רשמתי על החשמלאי\"\n"
                + "• לוח שנה: \"מה יש לי היום\", \"מה יש לי מחר\"\n"
                + "• אנציקלופדיה: \"מי היה הרמב\"ם\", \"מה זה פוטוסינתזה\" ואז \"המשך\"\n"
                + "• מחשבון: \"כמה זה 7 כפול 8\", \"15 אחוז מ-240\"\n"
                + "• רשימה ארוכה: \"רשימה חדשה\" - כל משפט נכנס כשורה, \"סיים\" שומר כפתק\n"
                + "• טקסט ארוך: \"הכתבה\" - כותב כל מה שאומרים (\"פסיק\", \"נקודה\", \"רד שורה\"), \"עצור הכתבה\" שומר לקובץ\n"
                + "• טלפון: \"כמה סוללה\", \"הדלק פנס\", \"מצב שקט\", \"הגבר את הקול\", \"הדלק WiFi\", \"כמה מקום פנוי\", \"פתח את הרדיו\"\n"
                + "• שיחות והודעות: \"מי התקשר\", \"שיחות שלא נענו\", \"תחזור אליו\", \"יש לי הודעות חדשות\", \"מה כתב לי משה\", \"תענה לו ש...\"\n"
                + "• יומן ואנשי קשר: \"תוסיף ליומן חתונה ביום שלישי בשמונה\", \"שמור את המספר 0501234567 בשם יוסי\"\n"
                + "• מצלמה והקלטה: \"צלם תמונה\", \"צלם סלפי\", \"צלם בעוד 5 שניות\", \"תקליט\", \"השמע את ההקלטה האחרונה\"\n"
                + "• עוד: \"איפה אני\", \"תהילים יומי\", \"כמה בגימטריה שלום\", \"מה פירוש המילה...\", \"הפעל סטופר\", \"מה העתקתי\", \"חזור על זה\", \"הפעל מצב לילה\"\n"
                + "• סיכום יומי: \"בוקר טוב\" - תאריך, פרשה, חגים קרובים, זמנים, יומן וסוללה\n"
                + "• דף יומי: \"מה הדף היומי\", \"מה הדף היומי מחר\"\n"
                + "• תאריכים: \"מתי כ\"ג אדר השנה\", \"מתי י' שבט הבא\", \"מה התאריך העברי של 5 במרץ\", \"כמה ימים עד 12.3.2027\"\n"
                + "• תזכורות לפי זמני היום: \"תזכיר לי עשר דקות לפני השקיעה להתפלל מנחה\", \"...בצאת הכוכבים\", \"...לפני הדלקת נרות\"\n"
                + "• תזכורות חוזרות: \"תזכיר לי כל יום בשמונה לקחת כדור\", \"כל ערב שבת לפני הדלקת נרות להפריש חלה\"; \"מחק תזכורת 2\"\n"
                + "• מספרים במילים: \"חייג אפס חמש אפס...\", \"תתקשר ל-0501234567\"\n"
                + "• כינויים: \"תשמור את רחל כהן בתור אמא\" ואז \"תתקשר לאמא\" (גם בהגדרות)\n"
                + "• המרת יחידות: \"כמה זה 5 מייל בקילומטרים\", \"30 מעלות פרנהייט בצלזיוס\", \"כמה מיליליטר בכוס\"\n"
                + "• חירום: \"חירום\" - הודעה עם המיקום לאיש הקשר שבהגדרות (רק באישור), וחיוג למד\"א, משטרה וכבאות");
        r.title = "מה אפשר לבקש";
        r.speech = "אפשר לשאול על השעה, התאריך, פרשת השבוע, זמני היום והחגים. להתקשר ולשלוח הודעות, "
                + "לקבוע שעון מעורר, טיימר ותזכורות, לרשום פתקים, לחשב, לשאול מי היה או מה זה, "
                + "ולשלוט בפנס, בצלצול ובעוצמה. לשאול מי התקשר, לקרוא הודעות, לצלם, להקליט, "
                + "לשאול איפה אני, ותהילים יומי. אחרי תשובה מהאנציקלופדיה אפשר לומר המשך. "
                + "אפשר גם לומר בוקר טוב לסיכום יומי, לשאול מה הדף היומי, להמיר תאריכים ויחידות, "
                + "לקבוע תזכורות לפי זמני היום או תזכורות חוזרות, ובמצב חירום לומר חירום.";
        return r;
    }

    // ---------- שעה ותאריך ----------

    private static final String[] DAYS = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
    private static final String[] MONTHS = {"בינואר", "בפברואר", "במרץ", "באפריל", "במאי", "ביוני",
            "ביולי", "באוגוסט", "בספטמבר", "באוקטובר", "בנובמבר", "בדצמבר"};

    private Reply time() {
        Calendar c = Calendar.getInstance();
        String hm = new SimpleDateFormat("HH:mm", Locale.ROOT).format(c.getTime());
        Reply r = new Reply("השעה " + hm);
        return r;
    }

    private Reply date(boolean hebrewFirst) {
        Calendar c = Calendar.getInstance();
        int dow = c.get(Calendar.DAY_OF_WEEK) - 1;
        String day = dow == 6 ? "שבת" : "יום " + DAYS[dow];
        String greg = c.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR);
        String heb = HebDate.of(c).toString();
        Reply r = new Reply(hebrewFirst ? "היום " + heb + "\n" + day + ", " + greg : "היום " + day + ", " + greg + "\n" + heb);
        return r;
    }

    /** פרשת השבוע (מנהג ארץ ישראל) לשבת הקרובה, או לזו שאחריה. */
    private Reply parasha(boolean next) {
        Calendar c = Parasha.nextShabbat(Calendar.getInstance());
        if (next) c.add(Calendar.DAY_OF_MONTH, 7);
        String name = Parasha.of(c);
        String when = "שבת " + HebDate.of(c).toString();
        if (name == null) return new Reply("לא הצלחתי לחשב את הפרשה.");
        String what = Parasha.isPortion(name) ? "פרשת " + name : name;
        Reply r = new Reply(what + "\n" + when);
        r.title = next ? "בשבת הבאה" : "פרשת השבוע";
        r.speech = (next ? "בשבת הבאה: " : "השבת: ") + what;
        return r;
    }

    // ---------- בקשות נוספות: זמנים, לוח, טלפון, מחשבון ----------

    /** בקשות שנבדקות לפני השעה והתאריך (כדי ש"כמה היום לעומר" לא ייתפס כ"מה היום"). null אם לא מתאים. */
    // ---------- מניינים (דרך האפליקציה "מניינים קרובים") ----------

    private Reply minyan(String t) {
        boolean word = t.matches(".*(?<![א-ת])(ה|ב|ל|מ)?(מניין|מנין|מניינים|מנינים|מנייני)(?![א-ת]).*");
        boolean prayerQ = t.matches("^(מתי|איפה|יש|מה|באיזה שעה|באיזו שעה).*(?<![א-ת])(ה)?(שחרית|מנחה|ערבית|מעריב)(?![א-ת]).*")
                && !t.matches(".*(מנחה גדולה|מנחה קטנה|פלג|זמן|זמני).*");
        if (!word && !prayerQ) return null;
        // "תזכיר לי ללכת למניין" / "רשום פתק..." / "מה זה מניין" - לא שאלה על המניין הקרוב
        if (t.matches("^(תזכיר|הזכר|תזכירי|תרשום|רשום|תרשמי|רשמי|כתוב|תכתוב|פתק|שלח|תשלח|מה זה|מה פירוש|מי ).*")) return null;
        if (!Minyanim.installed(ctx)) {
            return fail("כדי לדעת מה המניין הקרוב צריך להתקין את האפליקציה \"מניינים קרובים\" ולהגדיר בה אזור.");
        }
        List<Minyanim.Profile> profiles = Minyanim.profiles(ctx);
        if (profiles == null) {
            return fail("הגרסה של \"מניינים קרובים\" במכשיר ישנה מדי לחיבור עם העוזר. צריך לעדכן אותה.");
        }
        // מיקום שמור לפי שמו ("בית", "עבודה", "ישיבה"...) - גם עם ב/ל/מ/ה לפניו
        Minyanim.Profile chosen = null;
        for (Minyanim.Profile p : profiles) {
            String l = normalize(p.label == null ? "" : p.label);
            if (l.length() == 0) continue;
            if (t.matches(".*(?<![א-ת])(ו)?(ה|ב|ל|מ|מה|בה|לה)?" + Pattern.quote(l) + "(?![א-ת]).*")) {
                if (chosen == null || l.length() > normalize(chosen.label).length()) chosen = p;
            }
        }
        String prayer = null;
        if (t.matches(".*(שחרית).*")) prayer = "shacharit";
        else if (t.matches(".*(מנחה).*")) prayer = "mincha";
        else if (t.matches(".*(ערבית|מעריב).*")) prayer = "arvit";

        List<Minyanim.Row> rows = Minyanim.next(ctx, chosen == null ? -1 : chosen.slot, prayer, 3);
        if (rows == null) return fail("לא הצלחתי לקבל נתונים מ\"מניינים קרובים\".");
        String where = chosen != null ? chosen.label : "";
        if (rows.isEmpty()) {
            return fail("לא מצאתי מניינים" + (where.length() > 0 ? " ב" + where : "")
                    + ". כדאי לבדוק את האזור והרדיוס ב\"מניינים קרובים\".");
        }
        Minyanim.Row first = rows.get(0);
        if (where.length() == 0) where = first.profileLabel;
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        StringBuilder sb = new StringBuilder();
        for (Minyanim.Row r : rows) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(r.prayerLabel).append(' ').append(r.time);
            if ("tomorrow".equals(r.day)) sb.append(" (מחר)");
            sb.append(" · ").append(r.shul);
            if (r.nusach.length() > 0) sb.append(" (").append(r.nusach).append(')');
            if ("today".equals(r.day)) sb.append(" · ").append(inMinutes(r.minutes - nowMin));
        }
        Reply rep = new Reply(sb.toString());
        rep.title = (prayer != null ? "המניין הקרוב ל" + first.prayerLabel : "המניין הקרוב") + (where.length() > 0 ? " - " + where : "");
        rep.speech = "המניין הקרוב" + (where.length() > 0 ? " ב" + where : "") + ": " + first.prayerLabel
                + ("tomorrow".equals(first.day) ? " מחר" : "") + " בשעה " + first.time + ", ב" + first.shul
                + ("today".equals(first.day) ? ", " + inMinutes(first.minutes - nowMin) : "") + ".";
        android.content.Intent open = new android.content.Intent(Minyanim.ACTION_NEXT);
        open.setClassName(Minyanim.PKG, Minyanim.PKG + ".MainActivity");
        if (chosen != null) open.putExtra(Minyanim.EXTRA_PROFILE, chosen.slot);
        rep.act(Action.Kind.INTENT, "פתח במניינים קרובים", uri(open));
        // מיקומים נוספים שאפשר לשאול עליהם
        for (Minyanim.Profile p : profiles) {
            if (chosen != null ? p.slot == chosen.slot : p.active) continue;
            rep.act(Action.Kind.ASK, p.label, "מה המניין הקרוב " + p.label);
        }
        return rep;
    }

    private static String inMinutes(int m) {
        if (m <= 0) return "מתחיל עכשיו";
        if (m < 60) return m == 1 ? "בעוד דקה" : "בעוד " + m + " דקות";
        int h = m / 60, r = m % 60;
        String hs = h == 1 ? "שעה" : h == 2 ? "שעתיים" : h + " שעות";
        return "בעוד " + hs + (r > 0 ? " ו-" + r + " דקות" : "");
    }

    private Reply extra(String t, String raw) {
        Matcher m;
        Reply clear = clearChat(t);
        if (clear != null) return clear;
        Reply minyan = minyan(t);
        if (minyan != null) return minyan;
        Reply list = shopping(t, raw);
        if (list != null) return list;
        Reply dev = phoneTools(t, raw);
        if (dev != null) return dev;
        // פתקים: חיפוש
        if ((m = Pattern.compile("^(מה רשמתי|חפש בפתקים|תחפש בפתקים|מצא בפתקים|יש פתק|יש לי פתק)\\s+(על|לגבי|בנושא|עם|של|ש)?\\s*(.+)$").matcher(t)).find()) {
            return searchNotes(m.group(3));
        }
        // שעון מעורר וטיימר
        if ((m = Pattern.compile("^(תעיר אותי|תעירי אותי|הער אותי|תעיר|השכמה|(תכוון |כוון |תקבע |קבע |תפעיל |הפעל )?שעון מעורר)\\s*(ל|ב-|ל-)?\\s*(.*)$").matcher(t)).find()) {
            return alarm(m.group(4));
        }
        if ((m = Pattern.compile("^(תפעיל |הפעל |תקבע |קבע |תכוון |כוון )?(טיימר)\\s*(של|למשך|ל-|ל)?\\s*(.*)$").matcher(t)).find()) {
            return timer(m.group(4));
        }
        // SMS
        if ((m = Pattern.compile("^(שלח|תשלח|שלחי|תשלחי)((?: (?:הודעה|הודעת|את|סמס|מסרון|טקסט|הודעת טקסט))*)\\s+(ל-|אל |ל)\\s*(.+)$").matcher(t)).find()) {
            return sms(m.group(4));
        }
        // תזכורת או פתק שמזכירים "סוללה"/"חצות" - לא לבצע אותם, רק לרשום
        if (t.matches("^(תזכיר|הזכר|תזכורת|תזכירי|תעשה לי תזכורת|קבע תזכורת|רשום|תרשום|תרשמי|רשמי|פתק|תכתוב|כתוב|שמור פתק|תשמור|תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|תתקשרי|התקשרי|מה המספר|המספר של|מה הטלפון|הטלפון של|מספר של|טלפון של).*")) {
            return null;
        }
        // "מה זה פנס" / "מי היה..." - שאלה לאנציקלופדיה; רק תרגיל חשבון נבדק כאן
        if (t.matches("^(מי |מה זה|מה זאת|מה זו|מה פירוש|מה הפירוש|מה המשמעות).*")) {
            if ((m = Pattern.compile("^(מה זה|מה זאת|מה זו)\\s+(.+)$").matcher(t)).find()) return calc(m.group(2));
            return null;
        }
        // סיכום יומי, דף יומי, המרת תאריכים, המרת יחידות, כינויים
        Reply more = moreTools(t);
        if (more != null) return more;
        // סוללה, פנס, צלצול, עוצמה
        if (t.matches(".*(סוללה|בטריה|בטרייה|כמה טעינה|מצב הטעינה).*")) return battery();
        if (t.matches(".*(פנס|הפנס)( .*|$)")) {
            boolean off = t.matches(".*(כבה|תכבה|לכבות|כבי|תכבי|תסגור|סגור|לסגור).*");
            return torch(!off);
        }
        if (t.matches(".*(בטל|תבטל|הפסק|תפסיק|צא מ|לצאת מ)\\s*(את )?(ה)?(מצב שקט|השתקה|מצב רטט|רטט).*")
                || t.matches(".*(מצב רגיל|הפעל צלצול|תפעיל צלצול|החזר צלצול|תחזיר צלצול|תחזיר את הצלצול).*")) {
            return ringer(android.media.AudioManager.RINGER_MODE_NORMAL);
        }
        if (t.matches(".*(מצב רטט|רק רטט|תעביר לרטט|העבר לרטט).*")) return ringer(android.media.AudioManager.RINGER_MODE_VIBRATE);
        if (t.matches(".*(מצב שקט|השתק את הטלפון|תשתיק את הטלפון|השתק|תשתיק).*")) return ringer(android.media.AudioManager.RINGER_MODE_SILENT);
        if (t.matches(".*(הכי חזק|עוצמה מקסימלית|עוצמה מלאה).*")) return volume(t, 2);
        if (t.matches(".*(הגבר|תגביר|הגבירי|תגבירי|יותר חזק|חזק יותר|תעלה את ה?(קול|עוצמה)|להגביר).*")) return volume(t, 1);
        if (t.matches(".*(הנמך|תנמיך|הנמיכי|תנמיכי|יותר חלש|חלש יותר|תוריד את ה?(קול|עוצמה)|להנמיך).*")) return volume(t, -1);
        // WiFi, בלוטות', פתיחת אפליקציות
        Reply radio = radios(t);
        if (radio != null) return radio;
        if ((m = Pattern.compile("^(פתחי|תפתחי|פתח|תפתח|כנס ל|תיכנס ל|תכנס ל|היכנס ל|הפעל את|תפעיל את)\\s*(את )?(אפליקציית |האפליקציה |אפליקציה |יישום |היישום )?(.+)$").matcher(t)).find()) {
            Reply app = openApp(m.group(4));
            if (app != null) return app;
        }
        // לוח עברי: עומר, ראש חודש, חגים
        Holidays.Holiday hol = Holidays.find(t);
        if (hol == null && t.matches(".*(ספירת העומר|לעומר|בעומר|העומר).*")) return omer();
        if (t.contains("ראש חודש")) return roshChodesh();
        if (hol != null && t.matches(".*(מתי|כמה ימים|כמה זמן|עוד כמה|באיזה תאריך|באיזה יום|תאריך).*")) return holiday(hol, t);
        // זמני היום
        Reply z = zmanim(t);
        if (z != null) return z;
        // מחשבון
        if ((m = Pattern.compile("^(כמה זה|כמה יוצא|כמה|תחשב לי|תחשב|חשב לי|חשב|תחשבי|חשבי|מה התוצאה של|מה זה|מה יוצא)\\s+(.+)$").matcher(t)).find()) {
            Reply c = calc(m.group(2));
            if (c != null) return c;
        }
        if (t.matches("^[\\d(\\-].*")) {
            Reply c = calc(t);
            if (c != null) return c;
        }
        return null;
    }

    // ---------- כלי טלפון: שיחות, הודעות, יומן, מצלמה, הקלטה, מיקום, תהילים... ----------

    private boolean granted(String perm) {
        return ctx.checkCallingOrSelfPermission(perm) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }

    /** בקשת הרשאה מיד; אחרי האישור הבקשה נשלחת שוב לבד. */
    private static Reply needPerm(String why, String retry, String... perms) {
        Reply r = new Reply(why);
        StringBuilder sb = new StringBuilder();
        for (String p : perms) sb.append(sb.length() > 0 ? "," : "").append(p);
        r.act(Action.Kind.PERMIT, null, sb + "|" + retry);
        return r;
    }

    private static String uri(android.content.Intent i) {
        return i.toUri(android.content.Intent.URI_INTENT_SCHEME);
    }

    private static Reply fail(String text) {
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

    private Reply phoneTools(String t, String raw) {
        Matcher m;
        // יומן (לוח השנה של הטלפון): הוספת אירוע - לפני בדיקת "תרשום"
        String calWords = "(ביומן|ליומן|בלוח השנה|ללוח השנה|בלוח שנה|ללוח שנה|ביומן שלי|ליומן שלי)";
        if (t.matches("^(תוסיף|הוסף|תוסיפי|הוסיפי|תרשום|רשום|תרשמי|רשמי|קבע|תקבע|שים|תשים|תכניס|הכנס|תכתוב|כתוב)( לי)? .*")
                && t.matches(".*" + calWords + "( .*|$)")) {
            String rest = t.replaceFirst("^\\S+( לי)? ", "").replaceAll("\\s*" + calWords + "\\s*", " ").trim();
            rest = rest.replaceFirst("^(אירוע|פגישה|את)\\s+", "").trim();
            return calendarEvent(rest);
        }
        // תשובה להודעה - לפני הכול (הטקסט החופשי יכול להכיל כל מילה)
        if ((m = Pattern.compile("^(תענה|ענה|תעני|עני|תשיב|השב|תשיבי|תחזיר|החזר) (לו|לה|להם|להודעה|לאחרונה)( הודעה)?(:)?\\s*(.+)$").matcher(t)).find()) {
            return replySms(m.group(5));
        }
        // כינוי לאיש קשר: "תשמור את רחל כהן בתור אמא" - לפני הפתקים ("תשמור...")
        if ((m = Pattern.compile("^(שמור|תשמור|שמרי|תשמרי|קבע|תקבע)( את)? (.+?) (בתור|ככינוי|בכינוי|עם הכינוי|תחת הכינוי|בשם הכינוי) (.+)$").matcher(t)).find()) {
            return saveNickname(m.group(3), m.group(5));
        }
        // תזכורת/פתק/חיוג/שליחה - לא לגעת (הטקסט יכול להכיל כל מילה)
        if (t.matches("^(תזכיר|הזכר|תזכורת|תזכירי|תעשה לי תזכורת|קבע תזכורת|רשום|תרשום|תרשמי|רשמי|פתק|תכתוב|כתוב|שמור פתק|תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|שלח|תשלח|שלחי|תשלחי).*")
                && !t.matches("^(תתקשר|התקשר|חייג|תחייג) (אליו|אליה|בחזרה|למי שהתקשר|לשיחה האחרונה|לשיחה שפספסתי)( בחזרה)?$")) {
            return null;
        }

        // ---- יומן שיחות ----
        if (t.matches(".*(שיחות שלא נענו|שיחה שלא נענתה|שיחות שפספסתי|שיחה שפספסתי|פספסתי שיחה|שיחות שהחמצתי|מי חיפש אותי|שיחות שלא עניתי).*")) return calls(true);
        if (t.matches(".*(מי התקשר|מי יתקשר|מה התקשר|מי היתקשר|מי צלצל|מי התקשרה|שיחות אחרונות|השיחות האחרונות|יומן השיחות|יומן שיחות|השיחה האחרונה|רשימת השיחות).*")) return calls(false);
        if (t.matches("^(תחזור|חזור|תחזרי|חזרי|תתקשר|התקשר|חייג|תחייג) (אליו|אליה|בחזרה|למי שהתקשר|לשיחה האחרונה|לשיחה שפספסתי)( בחזרה)?$")
                && (lastCaller != null || !t.contains("אלי") || lastPerson == null)) {
            return callBack();
        }

        // ---- הודעות נכנסות ----
        if ((m = Pattern.compile("^(מה|מה הוא|מה היא) (כתב|כתבה|שלח|שלחה|רשם) לי\\s+(.+)$").matcher(t)).find()) return inbox(m.group(3), false);
        if ((m = Pattern.compile("^(מה|מה ש)?(.+?) (כתב|כתבה|שלח|שלחה) לי$").matcher(t)).find()) return inbox(m.group(2), false);
        if ((m = Pattern.compile("^(הקרא |תקריא |הראה |תראה |הצג )?(לי )?(את )?(ה)?(הודעות|הודעה|סמס|מסרונים)( האחרונות| האחרונה)? (מ-|של |מאת |מ)\\s*(.+)$").matcher(t)).find()
                && !t.matches(".*(שלח|תשלח).*")) {
            return inbox(m.group(8), false);
        }
        if (t.matches(".*(הודעות חדשות|הודעה חדשה|הודעות שלא קראתי|הודעות שלא נקראו|יש לי הודעות|יש הודעות|קיבלתי הודעה|קיבלתי הודעות|הגיעה הודעה|הגיעו הודעות).*")) return inbox(null, true);
        if (t.matches("^(הקרא |תקריא |הראה |תראה |הצג |מה )?(לי )?(את )?(ה)?(הודעות|הודעה|מסרונים|סמסים)( ה)?(אחרונות|אחרונה|שלי)?$")) return inbox(null, false);

        // ---- איש קשר חדש ----
        if (t.matches("^(שמור|תשמור|שמרי|תשמרי|הוסף|תוסיף|הוסיפי|תוסיפי|צור|תיצור) (את )?(ה)?(מספר|איש קשר|איש הקשר|כאיש קשר|לאנשי הקשר|לאנשי קשר).*")
                || t.matches(".*(איש קשר חדש).*")) {
            return addContact(t);
        }

        // ---- מצלמה ----
        if (t.matches("^(הראה|תראה|הצג|תציג|פתח|תפתח)( לי)?( את)? (ה)?(תמונה|צילום) (ה)?אחרונ(ה|ו)$")) {
            java.io.File f = Capture.lastPhoto(ctx);
            if (f == null) return new Reply("עוד לא צילמתי תמונות. אפשר לומר \"צלם תמונה\".");
            return new Reply("פותח את התמונה האחרונה").act(Action.Kind.VIEW, null, f.getAbsolutePath());
        }
        if (t.matches("^(פתח|תפתח|פתחי|תפתחי|הפעל|תפעיל)( את)? (ה)?מצלמה( .*)?$") && !t.contains("סלפי")) {
            android.content.Intent cam = new android.content.Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            return new Reply("פותח את המצלמה").act(Action.Kind.INTENT, null, uri(cam));
        }
        if (t.matches(".*(צילום מסך|צלם מסך|צלם את המסך|תצלם את המסך|תצלם מסך|צילום של המסך|סקרינשוט).*")) {
            if (android.os.Build.VERSION.SDK_INT < 28) {
                return fail("צילום מסך אפשרי רק באנדרואיד 9 ומעלה. באנדרואיד הזה אין דרך לאפליקציה לצלם את המסך - "
                        + "רק בצירוף המקשים של הטלפון עצמו (בדרך כלל כיבוי + הנמכת עוצמה).");
            }
            if (!Keys.running()) {
                return fail("כדי לצלם מסך צריך להפעיל את \"עוזר אישי - קיצור מקש\" בהגדרות הנגישות.")
                        .act(Action.Kind.INTENT, "להגדרות הנגישות", uri(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            }
            return Keys.screenshot() ? new Reply("צילמתי את המסך") : fail("צילום המסך נכשל.");
        }
        if (t.matches(".*(מסך).*")) {
            // משהו אחר על המסך - לא במצלמה
        } else if (t.matches("^(צלם|תצלם|צלמי|תצלמי|צילום)( .*)?$") || t.matches("^(סלפי|תמונה|תמונת סלפי)$")
                || t.matches("^(תעשה|עשה|תעשי|צור|תיצור|תצלם)( לי)? (תמונה|סלפי|תמונת סלפי)( .*)?$")) {
            return photo(t);
        }

        // ---- הקלטה קולית ----
        if (t.matches(".*(השמע|תשמיע|אשמיע|ישמיע|נשמיע|נגן|תנגן|השמיעי|תשמיעי|שמע|תשמע|הפעל את|תפעיל את)( לי)?( את)? (ה)?הקלטה( .*)?$")) {
            java.io.File f = Capture.lastMemo(ctx);
            if (f == null) return new Reply("אין הקלטות עדיין. אפשר לומר \"תקליט\".");
            return playReply(f);
        }
        if (t.matches("^((ה)?הקלטות( שלי)?|רשימת (ה)?הקלטות|אילו הקלטות יש|מה הקלטתי|תראה (לי )?(את )?ההקלטות|הצג (את )?ההקלטות)$")) return memoList();
        if (t.matches("^(עצור|תעצור|הפסק|תפסיק|סיים|תסיים|עצרי|סיימי)( את)? (ה)?הקלטה$")) {
            return new Reply("עוצר את ההקלטה").act(Action.Kind.MEMO, null, "stop");
        }
        if (t.matches("^(עצור|תעצור|הפסק|תפסיק)( את)? (ה)?(השמעה|ניגון)$")) {
            return new Reply("ההשמעה נעצרה").act(Action.Kind.PLAY, null, "");
        }
        if (t.matches("^(אני רוצה |תוכל |אפשר |בוא |)(להקליט|נקליט)( .*)?$") || t.matches("^(תקליט|הקלט|תקליטי|הקליטי|התחל הקלטה|תתחיל הקלטה|הקלטה חדשה|הקלטה קולית|תעשה הקלטה|תפעיל הקלטה|הפעל הקלטה|תפעיל מקליט|הפעל מקליט)( .*)?$")) {
            if (!granted(android.Manifest.permission.RECORD_AUDIO)) {
                return needPerm("כדי להקליט צריך הרשאת מיקרופון.", raw, android.Manifest.permission.RECORD_AUDIO);
            }
            Reply r = new Reply("לעצירה: לחיצה על המיקרופון, על ✱ או על \"עצור הקלטה\"."
                    + (android.os.Build.VERSION.SDK_INT >= 28 ? "\nההקלטה נעצרת אם יוצאים מהאפליקציה או מכבים את המסך." : ""));
            r.title = "מקליט...";
            r.speech = "";
            r.act(Action.Kind.MEMO, null, "start").act(Action.Kind.MEMO, "עצור הקלטה", "stop");
            return r;
        }

        // ---- מיקום ----
        if (t.matches("^(איפה אני|איפה אנחנו|מה המיקום שלי|מה המיקום|המיקום שלי|באיזו עיר אני|באיזה עיר אני|באיזה מקום אני|איפה אני נמצא|איפה אני עכשיו)$")) {
            if (!granted(android.Manifest.permission.ACCESS_FINE_LOCATION)) {
                return needPerm("כדי לדעת איפה אתה צריך הרשאת מיקום.", raw, android.Manifest.permission.ACCESS_FINE_LOCATION);
            }
            Reply r = new Reply("מחפש מיקום (עד דקה וחצי; בחוץ - מהר יותר)...");
            r.speech = "מחפש מיקום";
            r.act(Action.Kind.LOCATE, null, null);
            return r;
        }

        // ---- אחסון ----
        if (t.matches(".*(כמה מקום|מקום פנוי|נפח פנוי|זיכרון פנוי|כמה זיכרון|אחסון פנוי|מצב האחסון|כמה אחסון|נשאר מקום|הזיכרון מלא).*")) {
            try {
                long[] s = Phone.storage();
                int pct = s[1] > 0 ? (int) Math.round(s[0] * 100.0 / s[1]) : 0;
                Reply r = new Reply("פנוי: " + Phone.size(s[0]) + " מתוך " + Phone.size(s[1]) + " (" + pct + "%)");
                r.speech = "פנויים " + Phone.size(s[0]).replace("GB", "ג'יגה").replace("MB", "מגה") + " מתוך " + Phone.size(s[1]).replace("GB", "ג'יגה").replace("MB", "מגה");
                return r;
            } catch (Throwable e) {
                return fail("לא הצלחתי לקרוא את מצב האחסון.");
            }
        }

        // ---- מצב לילה ----
        if (t.matches(".*(מצב לילה|השתקה בלילה|שקט בלילה|מצב שינה).*") && !t.matches("^(מה זה|מה זאת|מה פירוש).*")) {
            boolean off = t.matches(".*(כבה|תכבה|בטל|תבטל|הפסק|תפסיק|לכבות|לבטל|צא מ).*");
            boolean on = !off && t.matches(".*(הפעל|תפעיל|הדלק|תדליק|הכנס|תכניס|להפעיל).*");
            if (!on && !off) {
                return new Reply("מצב לילה " + (Prefs.night(ctx) ? "פועל" : "כבוי") + ": שקט אוטומטי בין "
                        + Prefs.hm(Prefs.nightFrom(ctx)) + " ל-" + Prefs.hm(Prefs.nightTo(ctx))
                        + ". את השעות משנים בהגדרות.")
                        .act(Action.Kind.ASK, Prefs.night(ctx) ? "כבה" : "הפעל", Prefs.night(ctx) ? "כבה מצב לילה" : "הפעל מצב לילה");
            }
            Prefs.setNight(ctx, on);
            Guard.applyNight(ctx);
            if (!on) return new Reply("מצב לילה כבוי.");
            Reply r = new Reply("מצב לילה פועל: הטלפון יושתק בין " + Prefs.hm(Prefs.nightFrom(ctx))
                    + " ל-" + Prefs.hm(Prefs.nightTo(ctx)) + ". את השעות משנים בהגדרות.");
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                android.app.NotificationManager nm = (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                    r.text += "\nצריך לאשר לאפליקציה גישה ל\"נא לא להפריע\" (פעם אחת).";
                    r.act(Action.Kind.OPEN, "פתח הגדרות", "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS");
                }
            }
            return r;
        }

        // ---- סטופר ----
        boolean sw = t.matches(".*(סטופר|סטאפר|סטופּר|סטופער|שעון עצר|שעון העצר).*") && !t.matches("^(מה זה|מה זאת|מי ).*");
        boolean swQuery = t.matches("^(כמה זמן עבר|כמה זמן עבר בסטופר|מה הזמן בסטופר)$")
                || (sw && t.matches(".*(עצור|תעצור|עצרי|הפסק|תפסיק|כמה|מה הזמן|עצירה).*"));
        if (sw && !swQuery) {
            stopwatchStart = System.currentTimeMillis();
            Reply r = new Reply("הסטופר התחיל. אפשר לשאול \"כמה זמן עבר\" או לומר \"עצור סטופר\".");
            r.speech = "הסטופר התחיל";
            return r;
        }
        if (swQuery) {
            if (stopwatchStart == 0) return new Reply("הסטופר לא פועל. אפשר לומר \"הפעל סטופר\".");
            long sec = (System.currentTimeMillis() - stopwatchStart) / 1000;
            boolean stop = !t.matches(".*(כמה|מה הזמן).*");
            if (stop) stopwatchStart = 0;
            String len = sec >= 3600 ? (sec / 3600) + " שעות ו-" + Capture.duration(sec % 3600) : Capture.duration(sec);
            Reply r = new Reply((stop ? "הסטופר נעצר: " : "עברו ") + len);
            if (!stop) r.act(Action.Kind.ASK, "עצור", "עצור סטופר");
            return r;
        }

        // ---- לוח ההעתקה ----
        if (t.matches("^(מה העתקתי|מה יש בלוח( ה)?העתקה|מה בלוח ההעתקה|(הקרא|תקריא|הראה|תראה)( לי)? (את )?מה שהעתקתי|מה ההעתקה האחרונה|מה הטקסט שהעתקתי)$")) {
            String c = clip;
            if (c == null || c.trim().length() == 0) return new Reply("לוח ההעתקה ריק.");
            Reply r = new Reply(c.trim());
            r.title = "בלוח ההעתקה";
            r.act(Action.Kind.SHARE, "שתף", c.trim());
            return r;
        }

        // ---- תהילים ----
        if (t.matches("^(מה |איזה |אילו |מה ה|תגיד לי |)(ה)?(תהילים|תהלים)( .*)?$") || t.matches(".*(תהילים|תהלים) (יומי|היומי|להיום|של היום|לפי (ימי )?ה?(חודש|שבוע)|שבועי|לשבוע).*")) {
            return tehillim(t);
        }

        // ---- גימטריה ----
        if ((m = Pattern.compile("^(כמה|מה)( זה)?( יוצא)? (ה)?(בגימטריה|בגמטריה|גימטריה|גמטריה)( של)?\\s+(.+)$").matcher(t)).find()) return gematria(m.group(7));
        if ((m = Pattern.compile("^(כמה|מה)( זה)?\\s+(.+?)\\s+(בגימטריה|בגמטריה)$").matcher(t)).find()) return gematria(m.group(3));
        if ((m = Pattern.compile("^(גימטריה|גמטריה)( של)?\\s+(.+)$").matcher(t)).find()) return gematria(m.group(3));

        // ---- מילון ----
        if ((m = Pattern.compile("^(מה )?(ה)?(פירושה של|פירושו של|פירוש|המשמעות של|משמעות של|משמעות|ההגדרה של|הגדרה של)( ה)?(מילה|ביטוי|הביטוי|המילה)?\\s+(.+)$").matcher(t)).find()
                || (m = Pattern.compile("^(מה זה אומר|מה זאת אומרת|מה פירוש)()()()()\\s*(.+)$").matcher(t)).find()) {
            Reply d = dictionary(m.group(6));
            if (d != null) return d;
        }
        return null;
    }

    // ----- יומן שיחות -----

    private Reply calls(boolean missed) {
        String retry = missed ? "שיחות שלא נענו" : "מי התקשר";
        if (!granted(android.Manifest.permission.READ_CALL_LOG)) {
            return needPerm("כדי לדעת מי התקשר צריך הרשאה ליומן השיחות.", retry, android.Manifest.permission.READ_CALL_LOG);
        }
        List<Phone.Call> l;
        try {
            l = Phone.calls(ctx, missed, false, 6);
        } catch (SecurityException e) {
            return needPerm("כדי לדעת מי התקשר צריך הרשאה ליומן השיחות.", retry, android.Manifest.permission.READ_CALL_LOG);
        } catch (Throwable e) {
            return fail("לא הצלחתי לקרוא את יומן השיחות.");
        }
        if (l.isEmpty()) return new Reply(missed ? "אין שיחות שלא נענו." : "יומן השיחות ריק.");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            Phone.Call c = l.get(i);
            sb.append("• ").append(c.who()).append(" - ").append(missed ? "" : c.typeName() + ", ").append(ago(c.time)).append('\n');
            if (i < 3) sp.append(c.who()).append(", ").append(ago(c.time)).append(". ");
        }
        // "תחזור אליו" = השיחה הנכנסת/שלא נענתה האחרונה
        lastCaller = null;
        lastPerson = null;
        for (Phone.Call c : l) {
            if (c.type != android.provider.CallLog.Calls.OUTGOING_TYPE) {
                lastCaller = c;
                break;
            }
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = missed ? "שיחות שלא נענו" : "שיחות אחרונות";
        r.speech = (missed ? "שיחות שלא נענו: " : "שיחות אחרונות: ") + sp;
        if (lastCaller != null && !lastCaller.number.startsWith("מספר")) {
            r.act(Action.Kind.CALL, "חזור ל" + lastCaller.who(), lastCaller.number);
        }
        return r;
    }

    private Reply callBack() {
        if (lastCaller == null) {
            if (!granted(android.Manifest.permission.READ_CALL_LOG)) {
                return needPerm("כדי לחזור למי שהתקשר צריך הרשאה ליומן השיחות.", "תחזור אליו", android.Manifest.permission.READ_CALL_LOG);
            }
            try {
                List<Phone.Call> l = Phone.calls(ctx, false, true, 1);
                if (!l.isEmpty()) lastCaller = l.get(0);
            } catch (Throwable ignored) {
            }
        }
        if (lastCaller == null) return new Reply("אין שיחה נכנסת ביומן.");
        if (lastCaller.number.startsWith("מספר")) return new Reply("השיחה האחרונה הייתה ממספר חסוי.");
        if (Prefs.autoCall(ctx)) {
            Reply r = new Reply(lastCaller.number);
            r.title = "מתקשר ל" + lastCaller.who();
            r.act(Action.Kind.CALL, null, lastCaller.number);
            return r;
        }
        return askCall(lastCaller.who(), lastCaller.number);
    }

    // ----- הודעות נכנסות -----

    private Reply inbox(String from, boolean unreadOnly) {
        String retry = from != null ? "הודעות מ" + from : unreadOnly ? "יש לי הודעות חדשות" : "הקרא את ההודעות";
        if (!granted(android.Manifest.permission.READ_SMS)) {
            return needPerm("כדי לקרוא הודעות צריך הרשאה להודעות SMS.", retry, android.Manifest.permission.READ_SMS);
        }
        if (from != null) from = from.trim().replaceFirst("^את ", "").trim();
        List<Phone.Sms> l;
        try {
            l = Phone.inbox(ctx, unreadOnly, from, 5);
        } catch (SecurityException e) {
            return needPerm("כדי לקרוא הודעות צריך הרשאה להודעות SMS.", retry, android.Manifest.permission.READ_SMS);
        } catch (Throwable e) {
            return fail("לא הצלחתי לקרוא את ההודעות במכשיר הזה.");
        }
        if (l.isEmpty()) {
            if (unreadOnly) return new Reply("אין הודעות חדשות.").act(Action.Kind.ASK, "הודעות אחרונות", "הקרא את ההודעות האחרונות");
            return new Reply(from != null ? "לא מצאתי הודעות מ" + from + "." : "אין הודעות.");
        }
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            Phone.Sms s = l.get(i);
            sb.append("• ").append(s.who()).append(" (").append(ago(s.time)).append("):\n").append(s.body).append("\n\n");
            if (i < 3) sp.append("מ").append(s.who()).append(": ").append(s.body).append(". ");
        }
        lastSms = l.get(0);
        Reply r = new Reply(sb.toString().trim() + "\n\nאפשר לענות: \"תענה לו ש...\"");
        r.title = unreadOnly ? (l.size() == 1 ? "הודעה חדשה" : l.size() + " הודעות חדשות") : from != null ? "הודעות מ" + lastSms.who() : "הודעות אחרונות";
        r.speech = r.title + ". " + sp;
        if (lastSms.number != null) r.act(Action.Kind.CALL, "התקשר ל" + lastSms.who(), lastSms.number);
        lastPerson = null;
        return r;
    }

    private Reply replySms(String text) {
        if (lastSms == null && lastCaller == null) return new Reply("למי לענות? קודם אפשר לומר \"הקרא את ההודעות\".");
        String number = lastSms != null ? lastSms.number : lastCaller.number;
        String name = lastSms != null ? lastSms.who() : lastCaller.who();
        String body = text.trim();
        if (body.length() >= 3 && body.charAt(0) == 'ש' && "אהיתנ".indexOf(body.charAt(1)) >= 0) body = body.substring(1);
        if (body.length() == 0) return new Reply("מה לכתוב?");
        pendingSmsNumber = number;
        pendingSmsName = name;
        pendingSmsText = body;
        Reply r = new Reply(body);
        r.title = "לשלוח ל" + name + "?";
        r.speech = "לשלוח ל" + name + ": " + body + "? אמור כן או לחץ שלח.";
        r.act(Action.Kind.CONFIRM, "שלח", null).act(Action.Kind.CANCEL, "ביטול", null);
        return r;
    }

    // ----- איש קשר ואירוע -----

    private Reply addContact(String t) {
        Matcher n = Pattern.compile("(\\+?\\d[\\d\\- ]{5,}\\d)").matcher(t);
        String number = n.find() ? n.group(1).replaceAll("[\\s\\-]", "") : null;
        String name = null;
        String rest = (number != null ? t.replace(n.group(1), " ") : t).replaceAll("\\s+", " ").trim();
        if (number == null) {
            // מספר שהוכתב במילים: "שמור את המספר אפס חמש אפס... בשם יוסי"
            String[] w = t.split(" ");
            for (int i = 0; i < w.length; i++) {
                HebNum.Digits d = HebNum.digits(w, i);
                if (d == null || d.digits.length() < 7) continue;
                number = d.digits;
                List<String> keep = new ArrayList<>(java.util.Arrays.asList(w));
                keep.subList(i, i + d.words).clear();
                rest = join(keep, " ");
                break;
            }
        }
        Matcher nm = Pattern.compile("(בשם|של|עבור|ל)\\s+([^\\d]+?)$").matcher(rest);
        if (nm.find()) name = nm.group(2).trim();
        if (name != null && name.matches("^(איש קשר|אנשי הקשר|אנשי קשר|איש הקשר)$")) name = null;
        android.content.Intent i = new android.content.Intent(android.provider.ContactsContract.Intents.Insert.ACTION);
        i.setType(android.provider.ContactsContract.RawContacts.CONTENT_TYPE);
        if (name != null) i.putExtra(android.provider.ContactsContract.Intents.Insert.NAME, name);
        if (number != null) i.putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, number);
        Reply r = new Reply((name != null ? name : "איש קשר חדש") + (number != null ? "\n" + number : "")
                + "\n\nנפתח מסך אנשי הקשר - נשאר רק לשמור.");
        r.title = "איש קשר חדש";
        r.speech = "פותח איש קשר חדש" + (name != null ? " בשם " + name : "");
        r.act(Action.Kind.INTENT, null, uri(i));
        return r;
    }

    private Reply calendarEvent(String rest) {
        Calendar now = Calendar.getInstance();
        HebNum.When w = rest.length() > 0 ? HebNum.parseWhen(rest, now) : null;
        if (w == null) {
            return fail("מתי? למשל: \"תוסיף ליומן חתונה ביום שלישי בשמונה בערב\" או \"תרשום ביומן מחר בעשר רופא שיניים\".");
        }
        String title = w.rest.trim().replaceFirst("^(ל|ש|על|את)\\s+", "").trim();
        if (title.length() == 0) title = "אירוע";
        long begin = w.at.getTimeInMillis();
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_INSERT)
                .setData(android.provider.CalendarContract.Events.CONTENT_URI)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, begin + 60 * 60 * 1000L)
                .putExtra(android.provider.CalendarContract.Events.TITLE, title);
        Calendar c = w.at;
        String hm = new SimpleDateFormat("HH:mm", Locale.ROOT).format(c.getTime());
        Reply r = new Reply(title + "\n" + dayName(c) + ", " + gregText(c) + " ב-" + hm + "\n\nנפתח לוח השנה עם האירוע - נשאר רק לשמור.");
        r.title = "אירוע חדש ביומן";
        r.speech = "פותח את לוח השנה: " + title + ", " + dayName(c) + " ב" + hm;
        r.act(Action.Kind.INTENT, null, uri(i));
        return r;
    }

    // ----- מצלמה והקלטות -----

    private Reply photo(String t) {
        boolean front = t.matches(".*(סלפי|קדמית|את עצמי).*");
        int delay = front ? 3 : 0;
        Matcher m = Pattern.compile("בעוד (.+?) שניות").matcher(t);
        if (m.find()) {
            String[] w = m.group(1).split("\\s+");
            HebNum.Num n = HebNum.parse(w, 0);
            if (n != null && n.value > 0 && n.value <= 60) delay = n.value;
            else if (m.group(1).matches("\\d{1,2}")) delay = Integer.parseInt(m.group(1));
        } else if (t.matches(".*בעוד (שנייה|שניה).*")) {
            delay = 1;
        }
        if (!Capture.hasCamera(front)) return fail(front ? "אין מצלמה קדמית במכשיר הזה." : "במכשיר הזה אין מצלמה, ולכן אי אפשר לצלם.");
        Reply r = new Reply(delay > 0 ? "מצלם בעוד " + delay + " שניות..." : "מצלם...");
        r.speech = delay > 0 ? "מצלם בעוד " + delay + " שניות" : "";
        r.act(Action.Kind.PHOTO, null, (front ? "front" : "back") + "|" + delay);
        return r;
    }

    private Reply playReply(java.io.File f) {
        Reply r = new Reply(f.getName().replace(".m4a", "").replace('_', ' '));
        r.title = "משמיע הקלטה";
        r.speech = "";
        r.act(Action.Kind.PLAY, null, f.getAbsolutePath()).act(Action.Kind.PLAY, "עצור", "").act(Action.Kind.PLAY, "השמע שוב", f.getAbsolutePath());
        return r;
    }

    private Reply memoList() {
        List<java.io.File> l = Capture.memos(ctx, 8);
        if (l.isEmpty()) return new Reply("אין הקלטות עדיין. אפשר לומר \"תקליט\".");
        Reply r = new Reply(l.size() == 1 ? "הקלטה אחת:" : l.size() + " הקלטות אחרונות:");
        for (java.io.File f : l) {
            r.choices.add(new Action(Action.Kind.PLAY, ago(f.lastModified()), f.getAbsolutePath()));
        }
        r.speech = r.text;
        return r;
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

    // ----- תהילים, גימטריה, מילון -----

    private Reply tehillim(String t) {
        Matcher m = Pattern.compile("(תהילים|תהלים) (פרק |מזמור )?(\\S+)$").matcher(t);
        if (m.find()) {
            String tok = m.group(3);
            boolean explicitCh = m.group(2) != null || tok.matches("\\d+") || tok.length() <= 3 || tok.contains("\"");
            int ch = explicitCh ? Tehillim.parseChapter(tok) : 0;
            if (ch > 0) {
                Reply r = lookupIn("תהלים " + Tehillim.plain(ch), null);
                if (r != null) return r;
                return fail("לא מצאתי את תהילים פרק " + Tehillim.name(ch) + " בקובצי ה-ZIM שבמכשיר. "
                        + "צריך קובץ שמכיל את התנ\"ך (למשל ויקיטקסט).");
            }
        }
        Calendar now = Calendar.getInstance();
        int dow = now.get(Calendar.DAY_OF_WEEK) - 1;
        boolean week = t.matches(".*(שבוע|שבועי).*");
        Reply r;
        int first;
        if (week) {
            String day = dayName(now);
            r = new Reply("תהילים ל" + day + " (לפי ימי השבוע):\n" + Tehillim.byWeek(dow));
            first = Tehillim.firstOfWeekDay(dow);
            r.act(Action.Kind.ASK, "לפי ימי החודש", "תהילים לפי ימי החודש");
        } else {
            HebDate h = HebDate.of(now);
            int days = HebDate.daysInMonth(h.year, h.month);
            r = new Reply("תהילים ליום " + HebDate.gematria(h.day) + " בחודש:\n" + Tehillim.byMonth(h.day, days));
            first = Tehillim.firstOfMonthDay(h.day);
            r.act(Action.Kind.ASK, "לפי ימי השבוע", "תהילים לפי ימי השבוע");
        }
        r.title = "תהילים";
        if (wiki.count(ctx) > 0) r.actions.add(0, new Action(Action.Kind.ASK, "פתח פרק " + Tehillim.name(first), "תהילים פרק " + Tehillim.plain(first)));
        return r;
    }

    private static Reply gematria(String w) {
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

    private Reply dictionary(String word) {
        String q = word.trim().replaceAll("^(של |המילה |הביטוי )", "").replaceAll("^[\"']|[\"']$", "").trim();
        if (q.length() == 0) return null;
        for (String src : new String[]{"wiktionary", "ויקימילון", "מילון", "dictionary"}) {
            if (!wiki.has(ctx, src)) continue;
            Reply r = lookupIn(q, src);
            if (r != null) return r;
        }
        return lookup(q, true);
    }

    /** חיפוש ערך במקור מסוים (או בכולם), כולל "המשך". null אם לא נמצא. */
    private Reply lookupIn(String q, String only) {
        if (wiki.count(ctx) == 0) return null;
        Wiki.Article a = wiki.lookup(ctx, q, only);
        if (a == null) return null;
        article = a;
        articlePos = 0;
        return paragraph();
    }

    // ----- WiFi, בלוטות', אפליקציות -----

    private Reply radios(String t) {
        boolean wifi = t.matches("(?i).*(וויפי|ווייפיי|וייפיי|ויפי|וואי פיי|ווי פיי|וואיפיי|wifi|wi-fi|אינטרנט אלחוטי|רשת אלחוטית|ה-?wifi).*");
        boolean bt = t.matches("(?i).*(בלוטות|בלוטוס|בלוטוט|bluetooth).*");
        if (!wifi && !bt) return null;
        boolean off = t.matches(".*(כבה|תכבה|כבי|תכבי|לכבות|נתק|תנתק|סגור|תסגור|בטל|תבטל|הפסק|תפסיק).*");
        boolean on = !off && t.matches(".*(הדלק|תדליק|הדליקי|תדליקי|הפעל|תפעיל|פתח|תפתח|חבר|תחבר|להדליק|להפעיל).*");
        String name = wifi ? "ה-WiFi" : "הבלוטות'";
        String settings = wifi ? android.provider.Settings.ACTION_WIFI_SETTINGS : android.provider.Settings.ACTION_BLUETOOTH_SETTINGS;
        if ((!on && !off) || t.contains("הגדרות")) {
            return new Reply("פותח את הגדרות " + name).act(Action.Kind.INTENT, null, uri(new android.content.Intent(settings)));
        }
        String err = wifi ? Phone.wifi(ctx, on) : Phone.bluetooth(on);
        if ("settings".equals(err)) {
            Reply r = new Reply("באנדרואיד הזה אפליקציות לא יכולות " + (on ? "להדליק" : "לכבות") + " את " + name + " - פותח את ההגדרות.");
            r.act(Action.Kind.INTENT, null, uri(new android.content.Intent(settings)));
            return r;
        }
        if (err != null) return fail(err);
        return new Reply(name + (on ? " הופעל" : " כובה"));
    }

    private Reply openApp(String name) {
        String n = name.trim();
        if (n.matches("^(ה)?(הגדרות|הגדרות הטלפון|הגדרות המכשיר)$")) {
            return new Reply("פותח את ההגדרות").act(Action.Kind.INTENT, null, uri(new android.content.Intent(android.provider.Settings.ACTION_SETTINGS)));
        }
        Phone.App a;
        try {
            a = Phone.findApp(ctx, n);
        } catch (Throwable e) {
            a = null;
        }
        if (a == null) return null; // אולי זו בקשה אחרת (למשל ערך באנציקלופדיה)
        Reply r = new Reply("פותח את " + a.label);
        r.act(Action.Kind.INTENT, null, uri(a.intent()));
        return r;
    }

    // ---------- רשימת קניות ----------

    private static final String LIST = "(רשימת הקניות|רשימת קניות|הרשימה|רשימה)";

    /** טקסט כמעט גולמי - עם פסיקים (הנרמול הרגיל מוחק אותם), לפירוק פריטים. */
    private static String soft(String raw) {
        String t = raw.replace('׳', '\'').replace('״', '"').replace("״", "\"");
        t = t.replace(":", " ").replace(",", " , ").replaceAll("[?!.;]+(\\s|$)", " ");
        return t.replaceAll("\\s+", " ").trim();
    }

    private Reply shopping(String t, String raw) {
        if (!t.contains("רשימ") && !t.startsWith("קניתי")) return null;
        String s = soft(raw);
        Matcher m;
        try {
            // רשימה חדשה עם פריטים: "תעשה לי רשימה: שני לחם, תבנית ביצים, גבינה"
            if ((m = Pattern.compile("^(תיצור|צור|תכין|הכן|תעשה|עשה|תפתח|פתח|תרשום|רשום|תכתוב|כתוב)( לי)? " + LIST
                    + "( חדשה)?( של| עם| ב)?\\s+(.+)$").matcher(s)).find()) {
                List<String> items = ShoppingList.split(m.group(6));
                shop.replace(items);
                return showList("רשימה חדשה");
            }
            // רשימה חדשה ריקה
            if (t.matches("^(תיצור|צור|תכין|הכן|תעשה|עשה|תפתח|פתח|תתחיל|התחל)( לי)? " + LIST + "( חדשה)?$")) {
                List<String> old = shop.items();
                if (!old.isEmpty() && !t.endsWith("חדשה")) {
                    Reply r = new Reply("כבר יש רשימת קניות עם " + old.size() + " פריטים.");
                    r.act(Action.Kind.ASK, "הצג", "הצג את רשימת הקניות").act(Action.Kind.ASK, "רשימה חדשה", "צור רשימת קניות חדשה");
                    return r;
                }
                shop.replace(new ArrayList<String>());
                Reply r = new Reply("אפשר להוסיף, למשל: \"תוסיף ביצים לרשימת הקניות\".");
                r.title = "נוצרה רשימת קניות";
                r.speech = "יצרתי רשימת קניות. מה להוסיף?";
                return r;
            }
            // הוספה: "תוסיף ביצים לרשימת הקניות" / "תוסיף לרשימה ביצים וחלב"
            String verbs = "^(תוסיף|הוסף|תוסיפי|הוסיפי|תכניס|הכנס|תרשום|רשום|תרשמי|שים|תשים)( את)?";
            String what = null;
            if ((m = Pattern.compile(verbs + "\\s+(.+?)\\s+(אל |ל-|ל)" + LIST + "$").matcher(s)).find()) what = m.group(3);
            else if ((m = Pattern.compile(verbs + "\\s+(אל |ל-|ל)" + LIST + "\\s+(.+)$").matcher(s)).find()) what = m.group(5);
            if (what != null) {
                List<String> added = shop.add(ShoppingList.split(what));
                int n = shop.items().size();
                Reply r = new Reply(added.isEmpty() ? "כבר ברשימה." : "נוסף: " + join(added, ", "));
                r.title = "רשימת קניות (" + n + ")";
                r.speech = added.isEmpty() ? "זה כבר ברשימה" : "הוספתי " + join(added, ", ");
                r.act(Action.Kind.ASK, "הצג רשימה", "הצג את רשימת הקניות");
                return r;
            }
            // הסרה: "תמחק חלב מהרשימה", "קניתי ביצים"
            String rem = null;
            if ((m = Pattern.compile("^(תמחק|מחק|תסיר|הסר|תוריד|הורד)( את)?\\s+(.+?)\\s+מ(ה)?" + LIST + "$").matcher(t)).find()) rem = m.group(3);
            else if ((m = Pattern.compile("^קניתי( את)?\\s+(.+)$").matcher(t)).find()) rem = m.group(2);
            if (rem != null) {
                List<String> parts = ShoppingList.split(rem);
                List<String> gone = new ArrayList<>();
                for (String p : parts) {
                    String x = shop.remove(p);
                    if (x != null) gone.add(x);
                }
                if (gone.isEmpty()) return new Reply("לא מצאתי את זה ברשימת הקניות.");
                Reply r = new Reply("הוסר: " + join(gone, ", "));
                r.title = "רשימת קניות (" + shop.items().size() + ")";
                return r;
            }
            // ניקוי
            if (t.matches("^(נקה|תנקה|מחק|תמחק|רוקן|תרוקן|אפס|תאפס)( את)?( כל)? (רשימת הקניות|רשימת קניות|הרשימה)$")) {
                shop.clear();
                return new Reply("רשימת הקניות רוקנה (עותק אחרון נשמר ב-shopping.bak.txt).");
            }
            // הצגה
            if (t.matches(".*(רשימת הקניות|רשימת קניות|ברשימה|הרשימה).*")) return showList(null);
        } catch (java.io.IOException e) {
            Reply r = new Reply("לא הצלחתי לשמור את הרשימה: " + e.getMessage());
            r.error = true;
            return r;
        }
        return null;
    }

    private Reply showList(String title) {
        List<String> items = shop.items();
        if (items.isEmpty()) {
            Reply r = new Reply("רשימת הקניות ריקה. אפשר לומר \"תוסיף חלב לרשימת הקניות\".");
            r.title = title;
            return r;
        }
        StringBuilder sb = new StringBuilder(), plain = new StringBuilder("רשימת קניות:\n");
        for (int i = 0; i < items.size(); i++) {
            sb.append(i + 1).append(". ").append(items.get(i)).append('\n');
            plain.append("- ").append(items.get(i)).append('\n');
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = (title != null ? title + " - " : "") + "רשימת קניות (" + items.size() + ")";
        r.speech = "ברשימה: " + join(items, ", ");
        String txt = plain.toString().trim();
        r.act(Action.Kind.COPY, "העתק", txt).act(Action.Kind.SHARE, "שתף", txt).act(Action.Kind.SAVE_FILE, "שמור כקובץ", txt);
        return r;
    }

    // ---------- ניקוי השיחה ----------

    private static Reply clearChat(String t) {
        if (!t.matches("^(נקה|תנקה|נקי|תנקי|מחק|תמחק|מחקי|תמחקי|אפס|תאפס)( .*)?$")) {
            if (t.matches("^(שיחה חדשה|התחל שיחה חדשה|תתחיל שיחה חדשה|נתחיל מחדש)$")) {
                return new Reply("מתחילים שיחה חדשה.").act(Action.Kind.CLEAR_CHAT, null, null);
            }
            return null;
        }
        if (t.matches(".*(הבקשה|השאלה|ההודעה|התשובה|הפקודה) האחרונה.*")) {
            return new Reply("הבקשה האחרונה נמחקה.").act(Action.Kind.CLEAR_LAST, null, null);
        }
        if (t.matches(".*(שיחה|שיחות|היסטוריה|היסטוריית|המסך|הצ'אט|הצאט).*")) {
            return new Reply("השיחה נוקתה.").act(Action.Kind.CLEAR_CHAT, null, null);
        }
        return null;
    }

    // ---------- זמני היום ----------

    private Zmanim.City city() {
        return Zmanim.city(Prefs.city(ctx));
    }

    /** מילות מפתח -> אינדקס ב-Zmanim.NAMES. הארוך קודם. */
    private static final String[][] ZMAN_WORDS = {
            {"סוף זמן קריאת שמע", "4"}, {"סוף זמן ק\"ש", "4"}, {"זמן קריאת שמע", "4"}, {"קריאת שמע", "4"}, {"ק\"ש", "4"},
            {"סוף זמן תפילה", "6"}, {"זמן תפילה", "6"}, {"סוף זמן תפלה", "6"},
            {"עלות השחר", "0"}, {"הנץ", "2"}, {"נץ החמה", "2"}, {"זריחה", "2"}, {"הזריחה", "2"},
            {"חצות", "7"}, {"מנחה גדולה", "8"}, {"מנחה קטנה", "9"}, {"פלג המנחה", "10"}, {"פלג", "10"},
            {"השקיעה", "11"}, {"שקיעה", "11"}, {"צאת הכוכבים", "12"}, {"רבנו תם", "13"}};

    private Reply zmanim(String t) {
        boolean tomorrow = t.contains("מחר");
        // כניסת ויציאת שבת
        if (t.matches(".*(הדלקת נרות|כניסת שבת|כניסת השבת|נכנסת שבת|נכנסת השבת|מתי שבת).*")) return shabbat(true);
        if (t.matches(".*(יציאת שבת|יציאת השבת|מוצאי שבת|צאת שבת|יוצאת שבת|יוצאת השבת|מוצ\"ש).*")) return shabbat(false);
        Calendar day = Calendar.getInstance();
        if (tomorrow) day.add(Calendar.DAY_OF_MONTH, 1);
        if (t.matches(".*(זמני היום|זמני תפילה|זמני התפילה|זמנים להיום|זמני מחר|כל הזמנים|לוח זמנים).*")) return zmanimList(day, tomorrow);
        int idx = -1, len = 0;
        for (String[] kw : ZMAN_WORDS) {
            if (kw[0].length() > len && t.contains(kw[0])) {
                idx = Integer.parseInt(kw[1]);
                len = kw[0].length();
            }
        }
        if (idx < 0) return null;
        // "מה זה שקיעה" - שאלה על המושג, לא על הזמן
        if (t.matches("^(מה זה|מה זאת|מי זה|מה פירוש|מה הפירוש).*")) return null;
        Zmanim.City c = city();
        int[] z = Zmanim.of(day, c);
        if (z == null) return new Reply("לא ניתן לחשב את הזמנים למיקום הזה.");
        StringBuilder sb = new StringBuilder();
        String when = tomorrow ? "מחר" : "היום";
        sb.append(Zmanim.NAMES[idx]).append(" ").append(when).append(": ").append(Zmanim.hm(z[idx]));
        // לק"ש ותפילה - גם לפי השיטה השנייה
        if (idx == Zmanim.SHMA) sb.append("\n").append(Zmanim.NAMES[Zmanim.SHMA_MGA]).append(": ").append(Zmanim.hm(z[Zmanim.SHMA_MGA]));
        if (idx == Zmanim.TFILA) sb.append("\n").append(Zmanim.NAMES[Zmanim.TFILA_MGA]).append(": ").append(Zmanim.hm(z[Zmanim.TFILA_MGA]));
        if (idx == Zmanim.TZEIT) sb.append("\n").append(Zmanim.NAMES[Zmanim.TZEIT_RT]).append(": ").append(Zmanim.hm(z[Zmanim.TZEIT_RT]));
        Reply r = new Reply(sb.toString());
        r.title = c.name;
        r.speech = Zmanim.NAMES[idx].replaceAll("\\(.*\\)", "") + " " + when + " ב" + Zmanim.hm(z[idx]);
        r.act(Action.Kind.ASK, "כל זמני " + (tomorrow ? "מחר" : "היום"), tomorrow ? "זמני מחר" : "זמני היום");
        return r;
    }

    private Reply zmanimList(Calendar day, boolean tomorrow) {
        Zmanim.City c = city();
        int[] z = Zmanim.of(day, c);
        if (z == null) return new Reply("לא ניתן לחשב את הזמנים למיקום הזה.");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < z.length; i++) sb.append(Zmanim.NAMES[i]).append(": ").append(Zmanim.hm(z[i])).append("\n");
        sb.append("(חישוב אסטרונומי בגובה פני הים - לא תחליף ללוח מוסמך)");
        Reply r = new Reply(sb.toString());
        r.title = "זמני " + (tomorrow ? "מחר" : "היום") + " - " + c.name;
        r.speech = "זמני " + (tomorrow ? "מחר" : "היום") + " ב" + c.name + ": הנץ " + Zmanim.hm(z[Zmanim.NETZ])
                + ", סוף זמן קריאת שמע לפי הגר\"א " + Zmanim.hm(z[Zmanim.SHMA])
                + ", שקיעה " + Zmanim.hm(z[Zmanim.SHKIA]) + ", צאת הכוכבים " + Zmanim.hm(z[Zmanim.TZEIT]);
        return r;
    }

    /** enter: הדלקת נרות ביום שישי הקרוב; אחרת: יציאת שבת. */
    private Reply shabbat(boolean enter) {
        Zmanim.City c = city();
        Calendar d = Calendar.getInstance();
        int target = enter ? Calendar.FRIDAY : Calendar.SATURDAY;
        while (d.get(Calendar.DAY_OF_WEEK) != target) d.add(Calendar.DAY_OF_MONTH, 1);
        int[] z = Zmanim.of(d, c);
        if (z == null) return new Reply("לא ניתן לחשב את הזמנים למיקום הזה.");
        String date = HebDate.of(d).toString();
        Reply r;
        if (enter) {
            int mins = Zmanim.candleMinutes(c, Prefs.candles(ctx));
            String candle = Zmanim.hm(z[Zmanim.SHKIA] - mins);
            r = new Reply("הדלקת נרות: " + candle + " (" + mins + " דקות לפני השקיעה)\nשקיעה: " + Zmanim.hm(z[Zmanim.SHKIA])
                    + "\nערב שבת, " + date);
            r.speech = "הדלקת נרות ב" + c.name + " בשעה " + candle;
        } else {
            r = new Reply("צאת השבת: " + Zmanim.hm(z[Zmanim.TZEIT]) + "\nלרבנו תם: " + Zmanim.hm(z[Zmanim.TZEIT_RT])
                    + "\nשבת, " + date);
            r.speech = "צאת השבת ב" + c.name + " בשעה " + Zmanim.hm(z[Zmanim.TZEIT]) + ", ולרבנו תם " + Zmanim.hm(z[Zmanim.TZEIT_RT]);
        }
        r.title = c.name;
        return r;
    }

    // ---------- לוח עברי ----------

    private static String dayName(Calendar c) {
        int dow = c.get(Calendar.DAY_OF_WEEK) - 1;
        return dow == 6 ? "שבת" : "יום " + DAYS[dow];
    }

    private static String gregText(Calendar c) {
        return c.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR);
    }

    private Reply holiday(Holidays.Holiday h, String t) {
        long today = HebDate.rdOf(Calendar.getInstance());
        long s = Holidays.next(h, today);
        Calendar c = HebDate.toCalendar(s);
        long left = s - today;
        StringBuilder sb = new StringBuilder();
        String speech;
        if (left <= 0) {
            int dayNo = (int) (today - s) + 1;
            sb.append(h.days > 1 ? "היום היום ה-" + dayNo + " של " + h.name : "היום " + h.name);
            speech = sb.toString();
        } else {
            sb.append(h.name).append(": ").append(dayName(c)).append(", ").append(HebDate.of(c)).append("\n").append(gregText(c));
            sb.append("\n").append(left == 1 ? "מחר" : "בעוד " + left + " ימים");
            if (h.evening) sb.append(" (מתחיל בערב שלפני)");
            if (h.name.equals("חנוכה")) sb.append("\nהדלקת נר ראשון: ").append(dayName(HebDate.toCalendar(s - 1))).append(" בערב");
            speech = h.name + " יחול ב" + dayName(c) + ", " + HebDate.of(c) + ", " + (left == 1 ? "מחר" : "בעוד " + left + " ימים");
        }
        Reply r = new Reply(sb.toString());
        r.speech = speech;
        return r;
    }

    private Reply omer() {
        Calendar now = Calendar.getInstance();
        long today = HebDate.rdOf(now);
        // אחרי השקיעה סופרים כבר את היום הבא
        boolean night = false;
        int[] z = Zmanim.of(now, city());
        if (z != null) {
            int mins = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            night = mins >= z[Zmanim.SHKIA];
        }
        int n = Holidays.omer(night ? today + 1 : today);
        if (n == 0) {
            int y = HebDate.yearOf(today);
            long first = HebDate.rdOf(y, HebDate.nisan(y), 16);
            if (first <= today) first = HebDate.rdOf(y + 1, HebDate.nisan(y + 1), 16);
            return new Reply("עכשיו לא בימי ספירת העומר. הספירה מתחילה במוצאי יום ראשון של פסח (בעוד "
                    + (first - today) + " ימים).");
        }
        String txt = (night ? "הלילה סופרים: " : "היום ") + Holidays.omerText(n);
        Reply r = new Reply(txt);
        r.title = "ספירת העומר";
        return r;
    }

    private Reply roshChodesh() {
        long today = HebDate.rdOf(Calendar.getInstance());
        long[] rc = Holidays.nextRoshChodesh(today);
        if (rc == null) return new Reply("לא הצלחתי לחשב.");
        String month = HebDate.monthName((int) rc[2], (int) rc[3]);
        Calendar a = HebDate.toCalendar(rc[0]);
        StringBuilder sb = new StringBuilder("ראש חודש " + month + ": ");
        if (rc[1] == 2) {
            Calendar b = HebDate.toCalendar(rc[0] + 1);
            sb.append(dayName(a)).append(" ו").append(dayName(b).replace("יום ", ""));
        } else {
            sb.append(dayName(a));
        }
        sb.append("\n").append(gregText(a));
        long left = rc[0] - today;
        if (left == 0) sb.append("\nהיום");
        else if (left < 0) sb.append("\nהיום (היום השני)");
        else sb.append("\n").append(left == 1 ? "מחר" : "בעוד " + left + " ימים");
        return new Reply(sb.toString());
    }

    // ---------- שעון מעורר וטיימר ----------

    private Reply alarm(String rest) {
        Calendar now = Calendar.getInstance();
        HebNum.When w = HebNum.parseWhen(rest, now, true);
        if (w == null) w = HebNum.parseWhen("ב " + rest, now, true);
        if (w == null) {
            Reply r = new Reply("לאיזו שעה? למשל: \"תעיר אותי בשש וחצי\" או \"שעון מעורר לשבע בבוקר\".");
            r.error = true;
            return r;
        }
        String label = w.rest.trim().replaceFirst("^(כדי |ש|ל)\\s+", "").trim();
        String hm = new SimpleDateFormat("HH:mm", Locale.ROOT).format(w.at.getTime());
        boolean tomorrow = w.at.get(Calendar.DAY_OF_YEAR) != now.get(Calendar.DAY_OF_YEAR);
        Reply r = new Reply("שעון מעורר: " + (tomorrow ? "מחר " : "") + "ב-" + hm + (label.length() > 0 ? "\n" + label : ""));
        r.speech = "קובע שעון מעורר ל" + (tomorrow ? "מחר ב" : "") + hm;
        r.act(Action.Kind.ALARM, null, w.at.getTimeInMillis() + "|" + label);
        return r;
    }

    private Reply timer(String rest) {
        String s = rest.trim();
        String[] w = s.split("\\s+");
        if (w.length > 0 && w[0].length() > 1 && w[0].startsWith("ל") && !w[0].equals("למשך")) w[0] = w[0].substring(1);
        if (w.length > 0 && w[0].equals("למשך")) w = java.util.Arrays.copyOfRange(w, 1, w.length);
        int[] used = {0};
        int minutes = w.length > 0 ? HebNum.duration(w, 0, used) : 0;
        if (minutes <= 0) {
            Reply r = new Reply("לכמה זמן? למשל: \"טיימר לעשר דקות\" או \"טיימר לרבע שעה\".");
            r.error = true;
            return r;
        }
        String len = minutes < 60 ? minutes + " דקות" : minutes % 60 == 0 ? (minutes / 60) + " שעות" : (minutes / 60) + " שעות ו-" + (minutes % 60) + " דקות";
        if (minutes == 1) len = "דקה";
        if (minutes == 60) len = "שעה";
        Reply r = new Reply("טיימר: " + len);
        r.speech = "מפעיל טיימר ל" + len;
        r.act(Action.Kind.TIMER, null, (minutes * 60) + "|");
        return r;
    }

    // ---------- SMS ----------

    private Reply sms(String rest) {
        String[] w = rest.trim().split("\\s+");
        if (w.length < 2) return new Reply("מה לכתוב בהודעה? למשל: \"שלח הודעה לאבא שאני מאחר\".");
        // מספר ישיר: "שלח הודעה ל-0501234567 שאני מאחר" / "...לאפס חמש אפס... שאני מאחר"
        HebNum.Digits dg = HebNum.digits(w, 0);
        if (dg != null && dg.digits.replace("+", "").length() >= 7 && dg.words < w.length) {
            String[] body = java.util.Arrays.copyOfRange(w, dg.words, w.length);
            String num = dg.digits;
            List<String> b = new ArrayList<>(java.util.Arrays.asList(body));
            while (!b.isEmpty() && b.get(0).matches("^(הודעה|תכתוב|תכתבי|כתוב|תגיד|תגידי|ש)$")) b.remove(0);
            if (!b.isEmpty()) {
                String f = b.get(0);
                if (f.length() >= 3 && f.charAt(0) == 'ש' && "אהיתנ".indexOf(f.charAt(1)) >= 0) b.set(0, f.substring(1));
            }
            String text = join(b, " ").trim();
            if (text.length() == 0) return new Reply("מה לכתוב בהודעה?");
            pendingSmsNumber = num;
            pendingSmsName = num;
            pendingSmsText = text;
            Reply r = new Reply(text);
            r.title = "לשלוח ל-" + num + "?";
            r.speech = "לשלוח למספר " + Contacts.speakable(num) + ": " + text + "? אמור כן או לחץ שלח.";
            r.act(Action.Kind.CONFIRM, "שלח", null).act(Action.Kind.CANCEL, "ביטול", null);
            return r;
        }
        // שם איש הקשר: 1-3 המילים הראשונות - נבחר הצירוף עם ההתאמה הטובה ביותר (כינוי מההגדרות קודם)
        List<Contacts.Person> best = null;
        int bestK = 0;
        try {
            for (int k = Math.min(3, w.length - 1); k >= 1; k--) {
                String who = join(java.util.Arrays.asList(w).subList(0, k), " ");
                String mapped = nick(who);
                List<Contacts.Person> p = Contacts.find(ctx, mapped, 4);
                if (!p.isEmpty() && !mapped.equals(who)) {
                    // כינוי מפורש גובר על כל התאמה מקורבת
                    best = p;
                    bestK = k;
                    break;
                }
                if (p.isEmpty()) continue;
                if (best == null || p.get(0).score > best.get(0).score) {
                    best = p;
                    bestK = k;
                }
            }
        } catch (SecurityException e) {
            Reply r = new Reply("אין הרשאה לקרוא את אנשי הקשר. אפשר לאשר אותה בהגדרות האפליקציה.");
            r.error = true;
            return r;
        }
        if (best == null) {
            Reply r = new Reply("לא מצאתי איש קשר בשם \"" + w[0] + "\".");
            r.error = true;
            return r;
        }
        List<String> body = new ArrayList<>(java.util.Arrays.asList(w).subList(bestK, w.length));
        // "הודעה", "תכתוב לו", "תגיד לו" אחרי השם
        while (!body.isEmpty() && body.get(0).matches("^(הודעה|תכתוב|תכתבי|כתוב|תגיד|תגידי|ותגיד|ותכתוב|לו|לה|ש)$")) body.remove(0);
        if (!body.isEmpty()) {
            String f = body.get(0);
            // "שאני מאחר" -> "אני מאחר"
            if (f.length() >= 3 && f.charAt(0) == 'ש' && "אהיתנ".indexOf(f.charAt(1)) >= 0) body.set(0, f.substring(1));
        }
        String text = join(body, " ").trim();
        if (text.length() == 0) return new Reply("מה לכתוב בהודעה?");
        if (best.size() > 1 && best.get(0).score == best.get(1).score) {
            Reply r = new Reply("למי לשלוח?");
            for (Contacts.Person p : best) r.choices.add(new Action(Action.Kind.ASK, p.name, "שלח הודעה ל" + p.name + " " + text));
            return r;
        }
        Contacts.Person p = best.get(0);
        pendingSmsNumber = p.numbers.get(0);
        pendingSmsName = p.name;
        pendingSmsText = text;
        Reply r = new Reply(text);
        r.title = "לשלוח ל" + p.name + "?";
        r.speech = "לשלוח ל" + p.name + ": " + text + "? אמור כן או לחץ שלח.";
        r.act(Action.Kind.CONFIRM, "שלח", null).act(Action.Kind.CANCEL, "ביטול", null);
        return r;
    }

    // ---------- טלפון ----------

    private Reply battery() {
        int[] b = Device.battery(ctx);
        if (b == null) return new Reply("לא הצלחתי לקרוא את מצב הסוללה.");
        Reply r = new Reply("הסוללה: " + b[0] + "%" + (b[1] == 1 ? " (בטעינה)" : ""));
        r.speech = "הסוללה ב-" + b[0] + " אחוז" + (b[1] == 1 ? ", בטעינה" : "");
        return r;
    }

    private Reply torch(boolean on) {
        String err = Device.torch(ctx, on);
        if (err != null) {
            // אין גישה ישירה לנורה - אולי יש במכשיר אפליקציית פנס
            Phone.App a = null;
            if (on) try { a = Phone.findApp(ctx, "פנס"); } catch (Throwable ignored) { }
            if (a != null) {
                return new Reply("פותח את " + a.label).act(Action.Kind.INTENT, null, uri(a.intent()));
            }
            Reply r = new Reply(err.startsWith("אין פנס")
                    ? "אין לי גישה לפנס במכשיר הזה. אפשר להדליק אותו במקש או בתפריט של הטלפון עצמו."
                    : err);
            r.error = true;
            return r;
        }
        Reply r = new Reply(on ? "הפנס דולק" : "הפנס כבוי");
        if (on) r.act(Action.Kind.ASK, "כבה פנס", "כבה פנס");
        return r;
    }

    private Reply ringer(int mode) {
        String err = Device.ringer(ctx, mode);
        if ("dnd".equals(err)) {
            Reply r = new Reply("כדי להשתיק צריך לאשר לאפליקציה גישה ל\"נא לא להפריע\" (פעם אחת).");
            r.error = true;
            r.act(Action.Kind.OPEN, "פתח הגדרות", "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS");
            return r;
        }
        if (err != null) {
            Reply r = new Reply(err);
            r.error = true;
            return r;
        }
        if (mode == android.media.AudioManager.RINGER_MODE_SILENT) return new Reply("הטלפון במצב שקט");
        if (mode == android.media.AudioManager.RINGER_MODE_VIBRATE) return new Reply("הטלפון במצב רטט");
        return new Reply("הצלצול הופעל");
    }

    private Reply volume(String t, int dir) {
        boolean ring = t.contains("צלצול");
        int stream = ring ? android.media.AudioManager.STREAM_RING : android.media.AudioManager.STREAM_MUSIC;
        int pct = Device.volume(ctx, stream, dir);
        return new Reply((ring ? "עוצמת הצלצול: " : "עוצמת הקול: ") + pct + "%");
    }

    // ---------- מחשבון ----------

    private Reply calc(String expr) {
        Calc.Result c = Calc.eval(expr);
        if (c == null) return null;
        if (c.error != null) {
            Reply r = new Reply(c.error);
            r.error = true;
            return r;
        }
        String v = Calc.format(c.value);
        Reply r = new Reply(c.expr + " = " + v);
        r.speech = "התוצאה: " + v.replace("-", "מינוס ");
        r.act(Action.Kind.COPY, "העתק", v);
        return r;
    }

    // ---------- חיפוש בפתקים ----------

    private Reply searchNotes(String q) {
        String query = q.trim();
        List<Notes.Note> all = notes.all();
        List<Notes.Note> hits = new ArrayList<>();
        String[] words = query.split("\\s+");
        for (Notes.Note n : all) {
            boolean ok = true;
            for (String w : words) {
                String core = w.length() > 2 && "הול".indexOf(w.charAt(0)) >= 0 ? w.substring(1) : w;
                if (!n.text.contains(w) && !n.text.contains(core)) { ok = false; break; }
            }
            if (ok) hits.add(n);
        }
        if (hits.isEmpty()) return new Reply("לא מצאתי פתק על \"" + query + "\".");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (int i = 0; i < hits.size() && i < 10; i++) {
            sb.append("• ").append(hits.get(i).text).append("  (").append(hits.get(i).when()).append(")\n");
            if (i < 3) sp.append(hits.get(i).text).append(". ");
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = hits.size() == 1 ? "פתק אחד" : hits.size() + " פתקים";
        r.speech = r.title + ". " + sp;
        return r;
    }

    // ---------- לוח שנה ----------

    /** days: 0 = היום, -1 = מחר, 7 = שבעת הימים הקרובים. */
    private Reply agenda(int days) {
        long from, to;
        String label;
        if (days == -1) { from = PhoneCalendar.dayStart(1); to = PhoneCalendar.dayStart(2); label = "מחר"; }
        else if (days == 7) { from = System.currentTimeMillis(); to = PhoneCalendar.dayStart(8); label = "בשבוע הקרוב"; }
        else { from = PhoneCalendar.dayStart(0); to = PhoneCalendar.dayStart(1); label = "היום"; }
        List<PhoneCalendar.Event> ev;
        try {
            ev = PhoneCalendar.between(ctx, from, to);
        } catch (SecurityException e) {
            Reply r = new Reply("אין הרשאה לקרוא את לוח השנה. אפשר לאשר אותה בהגדרות האפליקציה.");
            r.error = true;
            return r;
        }
        if (ev == null) {
            Reply r = new Reply("לא נמצא לוח שנה במכשיר.");
            r.error = true;
            return r;
        }
        // תזכורות של העוזר באותו טווח
        List<Reminders.Item> rem = new ArrayList<>();
        for (Reminders.Item i : Reminders.all(ctx)) if (i.at >= from && i.at < to) rem.add(i);
        if (ev.isEmpty() && rem.isEmpty()) return new Reply("אין אירועים " + label + ".");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (PhoneCalendar.Event e : ev) {
            String when = (days == 7 ? e.day() + " " : "") + e.time();
            sb.append("• ").append(when).append(": ").append(e.title).append('\n');
            sp.append(e.allDay ? "" : "ב-" + e.time() + " ").append(e.title).append(". ");
        }
        Calendar now = Calendar.getInstance();
        for (Reminders.Item i : rem) {
            sb.append("• תזכורת ").append(i.when(now)).append(": ").append(i.text).append('\n');
            sp.append("תזכורת: ").append(i.text).append(". ");
        }
        int n = ev.size() + rem.size();
        Reply r = new Reply(sb.toString().trim());
        r.title = label + ": " + (n == 1 ? "פריט אחד" : n + " פריטים");
        r.speech = r.title + ". " + sp;
        return r;
    }

    // ---------- אנשי קשר ----------

    /** כינוי מההגדרות ("אמא" -> "רחל כהן"), או השם כפי שהוא. */
    private String nick(String name) {
        String n = Prefs.nickname(ctx, name);
        if (n == null && name.length() > 2 && name.charAt(0) == 'ל') n = Prefs.nickname(ctx, name.substring(1)); // "לאמא"
        return n != null ? n : name;
    }

    /** מספר טלפון שהוכתב (ספרות או מילים) - רק אם כל הטקסט הוא מספר. null אחרת. */
    private static String rawNumber(String s) {
        String q = s.trim().replaceFirst("^-", "").replaceFirst("^(ה|ל)?(מספר|טלפון)\\s+", "").trim();
        if (q.length() == 0) return null;
        String[] w = q.split("\\s+");
        HebNum.Digits d = HebNum.digits(w, 0);
        if (d == null || d.words != w.length || d.digits.replace("+", "").length() < 3) return null;
        return d.digits;
    }

    private List<Contacts.Person> people(String name, Reply[] err) {
        name = nick(name);
        try {
            List<Contacts.Person> p = Contacts.find(ctx, name, 4);
            if (p.isEmpty()) {
                err[0] = new Reply("לא מצאתי איש קשר בשם \"" + name + "\".");
                err[0].error = true;
            }
            return p;
        } catch (SecurityException e) {
            err[0] = new Reply("אין הרשאה לקרוא את אנשי הקשר. אפשר לאשר אותה בהגדרות האפליקציה.");
            err[0].error = true;
            return new ArrayList<>();
        }
    }

    private Reply number(String name) {
        Reply[] err = {null};
        List<Contacts.Person> list = people(name, err);
        if (err[0] != null) return err[0];
        if (list.size() > 1 && list.get(0).score == list.get(1).score) return choose(list, "למי התכוונת?", "מספר של ");
        Contacts.Person p = list.get(0);
        lastPerson = p;
        lastCaller = null;
        lastSms = null;
        Reply r = new Reply(join(p.numbers, "\n"));
        r.title = p.name;
        r.speech = "המספר של " + p.name + ": " + Contacts.speakable(p.numbers.get(0));
        for (String n : p.numbers) r.act(Action.Kind.CALL, "התקשר " + n, n);
        r.act(Action.Kind.COPY, "העתק", p.numbers.get(0));
        return r;
    }

    private Reply call(String name) {
        // "תתקשר ל-0501234567", "חייג אפס חמש אפס..." - מספר ישיר, תמיד עם אישור
        String raw = rawNumber(name);
        if (raw != null) {
            lastPerson = null;
            return askCall("מספר " + Contacts.speakable(raw), raw);
        }
        Reply[] err = {null};
        List<Contacts.Person> list = people(name, err);
        if (err[0] != null) return err[0];
        if (list.size() > 1 && list.get(0).score == list.get(1).score) return choose(list, "למי להתקשר?", "תתקשר ל");
        Contacts.Person p = list.get(0);
        lastPerson = p;
        lastCaller = null;
        lastSms = null;
        if (Prefs.autoCall(ctx)) {
            // לפי ההגדרות: התאמה אחת ברורה -> חיוג מיד, בלי שאלת אישור
            Reply r = new Reply(p.numbers.get(0));
            r.title = "מתקשר ל" + p.name;
            r.act(Action.Kind.CALL, null, p.numbers.get(0));
            return r;
        }
        return askCall(p.name, p.numbers.get(0));
    }

    private Reply askCall(String name, String number) {
        pendingCall = number;
        pendingCallName = name;
        Reply r = new Reply(number);
        r.title = "להתקשר ל" + name + "?";
        r.speech = "להתקשר ל" + name + "? אמור כן או לחץ אישור.";
        // המספר נשמר בכפתור: לחיצה עליו גם מאוחר יותר (גלילה אחורה) עדיין מחייגת
        r.act(Action.Kind.CONFIRM, "התקשר", number).act(Action.Kind.CANCEL, "ביטול", null);
        return r;
    }

    private Reply choose(List<Contacts.Person> list, String question, String prefix) {
        Reply r = new Reply(question);
        StringBuilder sp = new StringBuilder(question).append(" ");
        for (int i = 0; i < list.size(); i++) {
            String n = list.get(i).name;
            r.choices.add(new Action(Action.Kind.ASK, n, prefix + n));
            sp.append(i == 0 ? "" : i == list.size() - 1 ? " או " : ", ").append(n);
        }
        r.speech = sp.toString();
        return r;
    }

    // ---------- ויקיפדיה ----------

    private static final Pattern WIKI = Pattern.compile(
            "^(מי (זה|זאת|היה|הייתה|היתה|הוא|היא|הם|היו)|מה (זה|זאת|זו|הוא|היא|הם|הן|היה|הייתה|פירוש|המשמעות של)|"
                    + "ספר לי על|תספר לי על|ספרי לי על|מידע על|חפש|תחפש|חפשי|חפש בויקיפדיה|ויקיפדיה|אנציקלופדיה|"
                    + "מה אתה יודע על|הסבר על|תסביר על|תסביר לי מה זה|הסבר מה זה)\\s+(.+)$");

    static String wikiQuery(String t) {
        Matcher m = WIKI.matcher(t);
        if (!m.find()) return null;
        String q = m.group(m.groupCount()).trim();
        if (q.startsWith("על ")) q = q.substring(3);
        return q.length() > 0 ? q : null;
    }

    private Reply lookup(String q, boolean explicit) {
        if (wiki.count(ctx) == 0) {
            if (!explicit) return null;
            Reply r = new Reply("לא נמצאו קבצי אנציקלופדיה (ZIM) במכשיר. אפשר להעתיק קובץ .zim לתיקייה Ozer בזיכרון הטלפון.");
            r.error = true;
            return r;
        }
        Wiki.Article a = wiki.lookup(ctx, q);
        if (a == null) {
            if (!explicit) return null;
            Reply r = new Reply("לא מצאתי ערך בשם \"" + q + "\".");
            r.error = true;
            return r;
        }
        article = a;
        articlePos = 0;
        return paragraph();
    }

    /** קטע הבא של הערך: כמה פסקאות, עד כ-600 תווים (פסקה ארוכה - לבד). */
    private Reply paragraph() {
        boolean first = articlePos == 0;
        StringBuilder sb = new StringBuilder();
        while (articlePos < article.paragraphs.size()) {
            String p = article.paragraphs.get(articlePos);
            if (sb.length() > 0 && sb.length() + p.length() > 600) break;
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(p);
            articlePos++;
        }
        String chunk = sb.toString();
        Reply r = new Reply(chunk);
        r.title = article.title;
        r.append = !first;
        r.speech = first ? article.title + ". " + chunk : chunk;
        if (articlePos < article.paragraphs.size()) r.act(Action.Kind.MORE, "המשך", null);
        r.act(Action.Kind.COPY, "העתק", chunk);
        return r;
    }

    /** "המשך" כשיש ערך פתוח - לא מוצג כבועת בקשה (ההמשך מצטרף לכרטיס הקיים). */
    /** במצב רשימה כל קלט מצטרף לכרטיס הרשימה (בלי בועת בקשה). */
    boolean isContinue(String raw) {
        if (listItems != null) return true;
        return article != null && articlePos < article.paragraphs.size()
                && normalize(raw).matches("^(המשך|תמשיך|עוד|הלאה|ועוד|המשך לקרוא|תמשיך לקרוא)$");
    }

    private Reply more() {
        if (article != null && articlePos < article.paragraphs.size()) return paragraph();
        if (article != null) return new Reply("זה סוף הערך.");
        return new Reply("אין ערך פתוח להמשיך. שאל למשל \"מי היה הרמב\"ם\".");
    }

    // ---------- פתקים ----------

    private Reply addNote(String text) {
        try {
            notes.add(text);
            Reply r = new Reply(text);
            r.title = "נרשם";
            r.speech = "רשמתי: " + text;
            return r;
        } catch (java.io.IOException e) {
            Reply r = new Reply("לא הצלחתי לשמור את הפתק: " + e.getMessage());
            r.error = true;
            return r;
        }
    }

    private Reply listNotes() {
        List<Notes.Note> all = notes.all();
        if (all.isEmpty()) return new Reply("אין פתקים. אפשר לומר למשל \"רשום פתק לקנות חלב\".");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        int n = Math.min(all.size(), 10);
        for (int i = 0; i < n; i++) {
            Notes.Note note = all.get(i);
            sb.append("• ").append(note.text).append("  (").append(note.when()).append(")\n");
            if (i < 5) sp.append(note.text).append(". ");
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = all.size() == 1 ? "פתק אחד" : all.size() + " פתקים";
        r.speech = r.title + ". " + sp;
        return r;
    }

    // ---------- תזכורות ----------

    private Reply remind(String rest) {
        Calendar now = Calendar.getInstance();
        // חוזרת: "כל יום בשמונה...", "כל יום שישי ב...", "כל ערב שבת לפני הדלקת נרות"
        Matcher rp = REPEAT.matcher(rest);
        if (rp.find() && repeatIntended(rest, rp, now)) return remindRepeat(rest, rp, now);
        // לפי זמני היום: "עשר דקות לפני השקיעה", "בצאת הכוכבים", "לפני הדלקת נרות"
        ZmanSpec z = zmanIn(rest);
        if (z != null) return remindZman(z, now);
        HebNum.When w = HebNum.parseWhen(rest, now);
        if (w == null) {
            Reply r = new Reply("מתי להזכיר? למשל: \"תזכיר לי בעוד עשר דקות לכבות את הגז\" או \"תזכיר לי מחר בשמונה בבוקר להתקשר לאבא\".");
            r.error = true;
            return r;
        }
        // מסירים רק מילת קישור עומדת בפני עצמה ("על הפגישה", "ש אני") - לא את ה-ל' של "לכבות"
        String what = w.rest.trim().replaceFirst("^(ל|ש|על|את)\\s+", "").trim();
        if (what.length() == 0) what = "תזכורת";
        try {
            Reminders.Item it = Reminders.add(ctx, w.at.getTimeInMillis(), what);
            Reply r = new Reply(it.text);
            r.title = "אזכיר " + it.when(now);
            r.speech = "בסדר, אזכיר לך " + it.when(now) + ": " + it.text;
            return r;
        } catch (java.io.IOException e) {
            Reply r = new Reply("לא הצלחתי לשמור את התזכורת: " + e.getMessage());
            r.error = true;
            return r;
        }
    }

    private Reply listReminders() {
        List<Reminders.Item> all = Reminders.all(ctx);
        if (all.isEmpty()) return new Reply("אין תזכורות פתוחות.");
        Calendar now = Calendar.getInstance();
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        int k = 1;
        for (Reminders.Item i : all) {
            sb.append(k++).append(". ").append(i.when(now)).append(": ").append(i.text).append('\n');
            sp.append(i.text).append(", ").append(i.when(now)).append(". ");
        }
        sb.append("\nלמחיקה: \"מחק תזכורת 1\" (לפי המספר), או \"מחק את כל התזכורות\".");
        Reply r = new Reply(sb.toString().trim());
        r.title = all.size() == 1 ? "תזכורת אחת" : all.size() + " תזכורות";
        r.speech = r.title + ". " + sp;
        return r;
    }

    /** "מחק תזכורת 2" / "בטל את התזכורת לכבות את הגז". */
    private Reply deleteReminder(String q) {
        List<Reminders.Item> all = Reminders.all(ctx);
        if (all.isEmpty()) return new Reply("אין תזכורות פתוחות.");
        Calendar now = Calendar.getInstance();
        String s = q.trim().replaceFirst("^(של|על|ל|ש)\\s+", "").trim();
        String[] w = s.split("\\s+");
        int idx = -1;
        if (s.matches("\\d{1,3}")) idx = Integer.parseInt(s) - 1;
        else {
            HebNum.Num n = HebNum.parse(w, 0);
            if (n != null && n.words == w.length) idx = n.value - 1;
        }
        List<Reminders.Item> hits = new ArrayList<>();
        if (idx >= 0 && idx < all.size()) hits.add(all.get(idx));
        else if (s.equals("האחרונה")) hits.add(all.get(all.size() - 1));
        else if (s.equals("הראשונה")) hits.add(all.get(0));
        else if (idx < 0) {
            for (Reminders.Item i : all) if (i.text.contains(s) || s.contains(i.text)) hits.add(i);
        }
        if (hits.isEmpty()) return fail("לא מצאתי תזכורת כזו. אפשר לומר \"מה התזכורות\" ואז \"מחק תזכורת 2\".");
        if (hits.size() > 1) {
            Reply r = new Reply("איזו תזכורת למחוק?");
            for (Reminders.Item i : hits) {
                r.choices.add(new Action(Action.Kind.ASK, i.text + " - " + i.when(now), "מחק תזכורת " + (all.indexOf(i) + 1)));
            }
            return r;
        }
        Reminders.Item it = hits.get(0);
        Reminders.remove(ctx, it.id);
        Reply r = new Reply(it.text + (it.repeats() ? "\n(" + Reminders.ruleText(it.rule) + ")" : ""));
        r.title = "התזכורת נמחקה";
        r.speech = "מחקתי את התזכורת: " + it.text;
        return r;
    }

    // ----- תזכורות לפי זמני היום ותזכורות חוזרות -----

    /** זמן מזמני היום שזוהה במשפט. offset בדקות (שלילי = לפני), dow = יום מחייב (0 = כל יום). */
    private static final class ZmanSpec {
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
    private static final String[][] ZMAN_REMIND = {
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
    private static ZmanSpec zmanIn(String s) {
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

    private static String reminderText(String s) {
        String what = s.trim().replaceFirst("^(ל|ש|על|את)\\s+", "").trim();
        return what.length() == 0 ? "תזכורת" : what;
    }

    private Reply remindZman(ZmanSpec z, Calendar now) {
        Calendar day = (Calendar) now.clone();
        String rest = " " + z.rest + " ";
        boolean tomorrow = rest.contains(" מחר ");
        if (tomorrow) {
            rest = rest.replace(" מחר ", " ");
            day.add(Calendar.DAY_OF_MONTH, 1);
        }
        if (z.dow != 0) while (day.get(Calendar.DAY_OF_WEEK) != z.dow) day.add(Calendar.DAY_OF_MONTH, 1);
        long at = Reminders.timeOn(ctx, day, z.time());
        if (at > 0 && at <= now.getTimeInMillis()) {
            day.add(Calendar.DAY_OF_MONTH, z.dow != 0 ? 7 : 1);
            at = Reminders.timeOn(ctx, day, z.time());
        }
        if (at <= 0) return fail("לא הצלחתי לחשב את זמני היום לעיר שבהגדרות.");
        String what = reminderText(rest);
        try {
            Reminders.Item it = Reminders.add(ctx, at, what);
            Reply r = new Reply(it.text + "\n" + z.describe() + " (" + city().name + ")"
                    + (z.defaulted ? "\nלא נאמר כמה זמן לפני - קבעתי 10 דקות." : ""));
            r.title = "אזכיר " + it.when(now);
            r.speech = "בסדר, אזכיר לך " + it.when(now) + ", " + z.describe() + ": " + it.text;
            return r;
        } catch (java.io.IOException e) {
            return fail("לא הצלחתי לשמור את התזכורת: " + e.getMessage());
        }
    }

    private static final String[] WEEKDAYS = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי"};

    private static final Pattern REPEAT = Pattern.compile(
            "(^|\\s)כל (יום (ראשון|שני|שלישי|רביעי|חמישי|שישי)|שבוע ביום (ראשון|שני|שלישי|רביעי|חמישי|שישי)|ערב שבת|מוצאי שבת|מוצ\"ש|יום שבת|שבת|יום|בוקר|ערב|לילה)(?=\\s|$)");

    /** "כל יום" בתחילת הבקשה, או ממש לפני שעה/זמן - ולא "...לבדוק את כל יום ההולדת" בתוך הטקסט. */
    private static boolean repeatIntended(String rest, Matcher rp, Calendar now) {
        if (rest.matches("(^|.*\\s)(מחר|בעוד|עוד)(\\s.*|$)")) return false;
        if (rp.start() == 0) return true;
        String after = rest.substring(rp.end()).trim();
        if (after.length() == 0) return false;
        Calendar mid = (Calendar) now.clone();
        mid.set(Calendar.HOUR_OF_DAY, 0);
        mid.set(Calendar.MINUTE, 0);
        return zmanIn(after) != null || HebNum.parseWhen(after, mid, true) != null;
    }

    private Reply remindRepeat(String rest, Matcher rp, Calendar now) {
        String phrase = rp.group(2);
        String dayWord = rp.group(3) != null ? rp.group(3) : rp.group(4);
        String days;
        int part = 0; // 1 = ערב, 2 = לילה, 3 = ערב שבת (שעה 1-7 = אחר הצהריים)
        boolean motzash = false;
        if (dayWord != null) days = "W" + (java.util.Arrays.asList(WEEKDAYS).indexOf(dayWord) + 1);
        else if (phrase.equals("ערב שבת")) {
            days = "W6";
            part = 3;
        } else if (phrase.equals("שבת") || phrase.equals("יום שבת")) days = "W7";
        else if (phrase.equals("מוצאי שבת") || phrase.equals("מוצ\"ש")) {
            days = "W7";
            motzash = true;
            part = 1;
        } else {
            days = "D";
            if (phrase.equals("ערב")) part = 1;
            if (phrase.equals("לילה")) part = 2;
        }
        String remaining = (rest.substring(0, rp.start()) + " " + rest.substring(rp.end())).replaceAll("\\s+", " ").trim();
        String time, what;
        ZmanSpec z = zmanIn(remaining);
        if (z != null) {
            if (z.dow != 0) days = "W" + z.dow;
            time = z.time();
            what = z.rest;
        } else {
            Calendar mid = (Calendar) now.clone();
            mid.set(Calendar.HOUR_OF_DAY, 0);
            mid.set(Calendar.MINUTE, 0);
            mid.set(Calendar.SECOND, 0);
            mid.set(Calendar.MILLISECOND, 0);
            HebNum.When w = remaining.length() > 0 ? HebNum.parseWhen(remaining, mid, true) : null;
            if (w == null && motzash) {
                time = "z" + Zmanim.TZEIT + "+0"; // מוצאי שבת בלי שעה - בצאת השבת
                what = remaining;
            } else if (w == null) {
                return fail("באיזו שעה? למשל: \"תזכיר לי כל יום בשמונה בבוקר לקחת כדור\" או \"תזכיר לי כל ערב שבת לפני הדלקת נרות להפריש חלה\".");
            } else {
                int h = w.at.get(Calendar.HOUR_OF_DAY), mi = w.at.get(Calendar.MINUTE);
                if (part == 1 && h >= 1 && h < 12) h += 12;
                if (part == 2 && h >= 6 && h < 12) h += 12;
                if (part == 3 && h >= 1 && h <= 7) h += 12;
                time = String.format(Locale.ROOT, "%02d:%02d", h, mi);
                what = w.rest;
            }
        }
        String rule = days + "@" + time;
        long at = Reminders.next(ctx, rule, now.getTimeInMillis());
        if (at <= 0) return fail("לא הצלחתי לחשב את מועד התזכורת.");
        try {
            Reminders.Item it = Reminders.add(ctx, at, reminderText(what), rule);
            Reply r = new Reply(it.text + "\n" + it.when(now)
                    + (z != null && z.defaulted ? "\nלא נאמר כמה זמן לפני - קבעתי 10 דקות." : ""));
            r.title = "תזכורת חוזרת";
            r.speech = "בסדר, אזכיר לך " + Reminders.ruleText(rule) + ": " + it.text;
            return r;
        } catch (java.io.IOException e) {
            return fail("לא הצלחתי לשמור את התזכורת: " + e.getMessage());
        }
    }

    // ---------- סיכום יומי, דף יומי, תאריכים, יחידות, כינויים ----------

    private Reply moreTools(String t) {
        Matcher m;
        if (t.matches("^(בוקר טוב|בוקר אור|סיכום יומי|סיכום היום|סיכום בוקר|תדריך יומי|תדריך בוקר|מה מחכה לי היום)( לך| עוזר| עוזר אישי)?$")) {
            return daily(t.startsWith("בוקר"));
        }
        if (t.matches(".*(הדף היומי|דף יומי|דף היומי|הדף של היום|איזה דף היום|איזה דף לומדים).*")) {
            return dafYomi(t.contains("מחר") ? 1 : t.contains("אתמול") ? -1 : 0);
        }
        if (t.matches(".*(רמב\"ם|רמבם) (יומי|היומי|להיום|של היום).*")) {
            return new Reply("רמב\"ם יומי עוד לא נתמך: את סדר הפרקים המדויק לא מחשבים כאן בלי לוח מאומת. "
                    + "אפשר לשאול \"מה הדף היומי\".").act(Action.Kind.ASK, "הדף היומי", "מה הדף היומי");
        }
        Reply d = dates(t);
        if (d != null) return d;
        String[] u = Units.convert(t);
        if (u != null) {
            if (Units.KITCHEN.equals(u[0])) {
                return new Reply("כמה גרם יש בכוס או בכף תלוי במצרך ובאופן המילוי, ואין לי ערך מדויק לזה. "
                        + "אפשר להמיר נפחים, למשל \"כמה מיליליטר בכוס\".");
            }
            Reply r = new Reply(u[0]);
            r.title = "המרה";
            r.speech = u[1];
            r.act(Action.Kind.COPY, "העתק", u[2]);
            return r;
        }
        if (t.matches("^(מה |הצג |תציג |תראה |הראה |תקריא )?(לי )?(את )?(ה)?כינויים( שלי)?$")) return listNicknames();
        if ((m = Pattern.compile("^(מחק|תמחק|בטל|תבטל|הסר|תסיר)( את)? (ה)?כינוי (.+)$").matcher(t)).find()) {
            String nk = m.group(4).trim();
            if (Prefs.nickname(ctx, nk) == null) return fail("אין כינוי \"" + nk + "\".");
            Prefs.setNickname(ctx, nk, null);
            return new Reply("הכינוי \"" + nk + "\" נמחק.");
        }
        return null;
    }

    // ----- סיכום יומי -----

    private Reply daily(boolean greet) {
        Calendar now = Calendar.getInstance();
        long today = HebDate.rdOf(now);
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        String day = dayName(now);
        HebDate heb = HebDate.of(now);
        sb.append(day).append(", ").append(gregText(now)).append("\n").append(heb);
        sp.append("היום ").append(day).append(", ").append(heb).append(". ");
        int dow = now.get(Calendar.DAY_OF_WEEK);
        // פרשת השבוע - מיום חמישי עד שבת
        if (dow == Calendar.THURSDAY || dow == Calendar.FRIDAY || dow == Calendar.SATURDAY) {
            String name = Parasha.of(Parasha.nextShabbat(now));
            if (name != null) {
                String what = Parasha.isPortion(name) ? "פרשת " + name : name;
                sb.append("\nשבת: ").append(what);
                sp.append("השבת: ").append(what).append(". ");
            }
        }
        // חגים, צומות וראש חודש בשבוע הקרוב
        List<String> soon = new ArrayList<>();
        for (Holidays.Holiday h : Holidays.ALL) {
            long s = Holidays.next(h, today);
            long left = s - today;
            if (left <= 0) soon.add("היום " + h.name);
            else if (left <= 7) soon.add(h.name + " " + (left == 1 ? "מחר" : "בעוד " + left + " ימים"));
        }
        long[] rc = Holidays.nextRoshChodesh(today);
        if (rc != null) {
            long left = rc[0] - today;
            String month = HebDate.monthName((int) rc[2], (int) rc[3]);
            if (left <= 0) soon.add("היום ראש חודש " + month);
            else if (left <= 7) soon.add("ראש חודש " + month + " " + (left == 1 ? "מחר" : "בעוד " + left + " ימים"));
        }
        for (String s : soon) {
            sb.append("\n").append(s);
            sp.append(s).append(". ");
        }
        int[] daf = DafYomi.of(today);
        if (daf != null) sb.append("\nהדף היומי: ").append(DafYomi.text(daf));
        // זמני היום
        Zmanim.City city = city();
        int[] z = Zmanim.of(now, city);
        if (z != null) {
            sb.append("\n\nזמני היום (").append(city.name).append("):\nהנץ ").append(Zmanim.hm(z[Zmanim.NETZ]))
                    .append(" · סוף זמן ק\"ש (גר\"א) ").append(Zmanim.hm(z[Zmanim.SHMA]))
                    .append(" · שקיעה ").append(Zmanim.hm(z[Zmanim.SHKIA]));
            sp.append("סוף זמן קריאת שמע ").append(Zmanim.hm(z[Zmanim.SHMA])).append(", שקיעה ").append(Zmanim.hm(z[Zmanim.SHKIA])).append(". ");
            if (dow == Calendar.FRIDAY) {
                String candle = Zmanim.hm(z[Zmanim.SHKIA] - Zmanim.candleMinutes(city, Prefs.candles(ctx)));
                sb.append("\nהדלקת נרות: ").append(candle);
                sp.append("הדלקת נרות ").append(candle).append(". ");
            }
        }
        // יומן ותזכורות של היום
        long from = PhoneCalendar.dayStart(0), to = PhoneCalendar.dayStart(1);
        List<String> items = new ArrayList<>();
        if (granted(android.Manifest.permission.READ_CALENDAR)) {
            try {
                List<PhoneCalendar.Event> ev = PhoneCalendar.between(ctx, from, to);
                if (ev != null) for (PhoneCalendar.Event e : ev) items.add(e.time() + ": " + e.title);
            } catch (Throwable ignored) {
            }
        }
        for (Reminders.Item i : Reminders.all(ctx)) {
            if (i.at >= from && i.at < to) {
                items.add("תזכורת " + new SimpleDateFormat("HH:mm", Locale.ROOT).format(new java.util.Date(i.at)) + ": " + i.text);
            }
        }
        if (!items.isEmpty()) {
            sb.append("\n\nהיום ביומן:");
            for (String s : items) sb.append("\n• ").append(s);
            sp.append("ביומן היום: ").append(join(items, ". ")).append(". ");
        } else {
            sb.append("\n\nאין אירועים ביומן להיום.");
        }
        int[] b = Device.battery(ctx);
        if (b != null) {
            sb.append("\nסוללה: ").append(b[0]).append("%").append(b[1] == 1 ? " (בטעינה)" : "");
            if (b[0] <= 30 && b[1] != 1) sp.append("הסוללה ב-").append(b[0]).append(" אחוז. ");
        }
        Reply r = new Reply(sb.toString());
        boolean morning = now.get(Calendar.HOUR_OF_DAY) < 12;
        r.title = greet && morning ? "בוקר טוב" : "סיכום יומי";
        r.speech = (greet && morning ? "בוקר טוב. " : "") + sp;
        return r;
    }

    // ----- דף יומי -----

    private Reply dafYomi(int offset) {
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, offset);
        int[] d = DafYomi.of(c);
        if (d == null) return fail("לא הצלחתי לחשב את הדף היומי.");
        String when = offset == 0 ? "היום" : offset == 1 ? "מחר" : "אתמול";
        Reply r = new Reply("מסכת " + DafYomi.NAMES[d[0]] + ", דף " + HebDate.gematria(d[1]) + "\n(מחזור " + d[2] + ")");
        r.title = "הדף היומי " + when;
        r.speech = "הדף היומי " + when + ": מסכת " + DafYomi.NAMES[d[0]] + ", דף " + d[1];
        if (offset != 1) r.act(Action.Kind.ASK, "הדף של מחר", "מה הדף היומי מחר");
        r.act(Action.Kind.COPY, "העתק", DafYomi.text(d));
        return r;
    }

    // ----- המרת תאריכים -----

    private static String relDays(long left) {
        if (left == 0) return "היום";
        if (left == 1) return "מחר";
        if (left == -1) return "אתמול";
        return left > 0 ? "בעוד " + left + " ימים" : "לפני " + (-left) + " ימים";
    }

    private Reply dates(String t) {
        Matcher m;
        Calendar now = Calendar.getInstance();
        long today = HebDate.rdOf(now);
        int gy = now.get(Calendar.YEAR);
        // לועזי -> עברי: "מה התאריך העברי של 5 במרץ", "...של 12.3.2027"
        if (t.matches(".*(תאריך העברי|תאריך עברי|בלוח העברי|העברי של|עברי של).*")) {
            int[] g = DateTalk.gregorian(t);
            if (g != null) {
                long rd = DateTalk.gregRd(g, today, gy);
                if (rd < 0) return fail("אין תאריך כזה.");
                return hebrewOf(rd, today);
            }
            if (t.matches(".*(^|\\s)מחר(\\s|$).*")) return hebrewOf(today + 1, today);
            if (t.matches(".*(^|\\s)אתמול(\\s|$).*")) return hebrewOf(today - 1, today);
            return null;
        }
        // עברי -> לועזי: "מתי כ"ג אדר השנה", "מתי י' שבט הבא" (חג מוכר - נענה בתשובת החגים)
        if ((m = Pattern.compile("^(מתי|באיזה תאריך|באיזה יום|איזה יום|מה התאריך הלועזי של|מה התאריך של|התאריך הלועזי של|איזה תאריך לועזי)( לועזי)?( זה| חל| יחול| יוצא| יהיה| היה| יוצאים)?\\s+(.+)$").matcher(t)).find()
                && Holidays.find(t) == null) {
            DateTalk.Heb h = DateTalk.hebrew(m.group(4));
            if (h != null) return gregorianOf(h, t, today);
        }
        // "כמה ימים עד 5 במרץ" / "כמה ימים לכ"ג אדר"
        if ((m = Pattern.compile("^(עוד )?(כמה ימים|כמה זמן)( נשארו| נשאר| יש| נותרו)?( עד| ל-| ל)\\s*(.+)$").matcher(t)).find()
                && Holidays.find(t) == null) {
            String what = m.group(5);
            int[] g = DateTalk.gregorian(what);
            if (g != null) {
                long rd = DateTalk.gregRd(g, today, gy);
                if (rd < 0) return fail("אין תאריך כזה.");
                Calendar c = HebDate.toCalendar(rd);
                Reply r = new Reply(dayName(c) + ", " + gregText(c) + " (" + HebDate.of(c) + ")\n" + relDays(rd - today));
                r.speech = "עד " + gregText(c) + ": " + relDays(rd - today);
                return r;
            }
            DateTalk.Heb h = DateTalk.hebrew(what);
            if (h != null) return gregorianOf(h, t, today);
        }
        return null;
    }

    private Reply hebrewOf(long rd, long today) {
        Calendar c = HebDate.toCalendar(rd);
        HebDate h = HebDate.of(c), next = HebDate.of(HebDate.toCalendar(rd + 1));
        Reply r = new Reply(h + "\n" + dayName(c) + ", " + gregText(c) + (rd != today ? " (" + relDays(rd - today) + ")" : "")
                + "\n(ביום עצמו. מהשקיעה בערב - כבר " + HebDate.gematria(next.day) + " ב" + next.monthName() + ")");
        r.title = "תאריך עברי";
        r.speech = gregText(c) + " הוא " + h;
        return r;
    }

    /** תאריך עברי -> לועזי. "השנה" = בשנה העברית הנוכחית; "הבא" = המופע שאחרי היום; "בשנה הבאה" = בשנה העברית הבאה. */
    private Reply gregorianOf(DateTalk.Heb h, String t, long today) {
        int mode = t.matches(".*(שנה הבאה|לשנה הבאה).*") ? DateTalk.NEXT_YEAR
                : t.matches(".*(^|\\s)(הבא|הבאה)(\\s|$).*") ? DateTalk.STRICT_NEXT
                : t.matches(".*(^|\\s)השנה(\\s|$).*") ? DateTalk.THIS_YEAR : DateTalk.UPCOMING;
        List<long[]> l = DateTalk.hebRds(h, today, mode);
        if (l.isEmpty()) return fail("בשנה הזו אין " + HebDate.gematria(h.day) + " בחודש הזה (החודש קצר יותר).");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (long[] x : l) {
            Calendar c = HebDate.toCalendar(x[0]);
            String hd = HebDate.gematria(h.day) + " ב" + HebDate.monthName((int) x[1], (int) x[2]) + " " + HebDate.gematria((int) (x[1] % 1000));
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(hd).append(":\n").append(dayName(c)).append(", ").append(gregText(c)).append(" (").append(relDays(x[0] - today)).append(")");
            sp.append(hd).append(" יחול ב").append(dayName(c)).append(", ").append(gregText(c)).append(". ");
        }
        if (l.size() > 1) {
            sb.append("\n\nהשנה מעוברת: יש אדר א' ואדר ב', ולכן מוצגים שניהם. "
                    + "אפשר לשאול על \"אדר א'\" או \"אדר ב'\". ביארצייט ובר מצווה - כדאי לברר עם רב באיזה מהם.");
        }
        Reply r = new Reply(sb.toString());
        r.title = "תאריך לועזי";
        r.speech = sp.toString();
        return r;
    }

    // ----- כינויים -----

    private Reply saveNickname(String who, String nickName) {
        String nk = nickName.trim().replaceAll("^[\"']|[\"']$", "").trim();
        String target = who.trim();
        if (nk.length() == 0 || target.length() == 0) return null;
        List<Contacts.Person> list;
        try {
            list = Contacts.find(ctx, target, 4);
        } catch (SecurityException e) {
            return needPerm("כדי לשמור כינוי צריך הרשאה לאנשי הקשר.", "תשמור את " + target + " בתור " + nk,
                    android.Manifest.permission.READ_CONTACTS);
        }
        if (list.isEmpty()) return fail("לא מצאתי איש קשר בשם \"" + target + "\".");
        if (list.size() > 1 && list.get(0).score == list.get(1).score) {
            Reply r = new Reply("את מי לשמור בתור \"" + nk + "\"?");
            for (Contacts.Person p : list) r.choices.add(new Action(Action.Kind.ASK, p.name, "תשמור את " + p.name + " בתור " + nk));
            return r;
        }
        Contacts.Person p = list.get(0);
        Prefs.setNickname(ctx, nk, p.name);
        Reply r = new Reply("מעכשיו \"" + nk + "\" = " + p.name + ".\nאפשר לומר למשל \"תתקשר ל" + nk + "\". את הכינויים מנהלים בהגדרות.");
        r.title = "הכינוי נשמר";
        r.speech = "בסדר. מעכשיו " + nk + " זה " + p.name;
        return r;
    }

    private Reply listNicknames() {
        java.util.LinkedHashMap<String, String> m = Prefs.nicknames(ctx);
        if (m.isEmpty()) return new Reply("אין כינויים. אפשר לומר למשל \"תשמור את רחל כהן בתור אמא\", או להוסיף בהגדרות.");
        StringBuilder sb = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : m.entrySet()) sb.append("• ").append(e.getKey()).append(" = ").append(e.getValue()).append('\n');
        Reply r = new Reply(sb.toString().trim());
        r.title = "כינויים";
        return r;
    }

    // ----- חירום -----

    /** קישור מפה למיקום האחרון הידוע (בלי לחכות ל-GPS), או null. */
    private String emergencyLocation() {
        if (!granted(android.Manifest.permission.ACCESS_FINE_LOCATION) && !granted(android.Manifest.permission.ACCESS_COARSE_LOCATION)) return null;
        android.location.Location l = Phone.lastLocation(ctx);
        if (l == null) return null;
        long min = (System.currentTimeMillis() - l.getTime()) / 60000;
        return String.format(Locale.ROOT, "https://maps.google.com/?q=%.5f,%.5f", l.getLatitude(), l.getLongitude())
                + (min > 10 ? " (מלפני " + min + " דקות)" : "");
    }

    /** "חירום": SMS עם המיקום לאיש הקשר לחירום (רק אחרי אישור), וכפתורי חיוג למד"א, משטרה וכבאות. */
    private Reply emergency() {
        String em = Prefs.emergency(ctx).trim();
        String num = null, name = null;
        if (em.length() > 0) {
            String raw = rawNumber(em);
            if (raw != null) {
                num = raw;
                name = em;
            } else {
                try {
                    List<Contacts.Person> p = Contacts.find(ctx, nick(em), 1);
                    if (!p.isEmpty() && !p.get(0).numbers.isEmpty()) {
                        num = p.get(0).numbers.get(0);
                        name = p.get(0).name;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        Reply r;
        if (num != null) {
            String loc = emergencyLocation();
            String text = "הודעת חירום: צריך עזרה דחופה." + (loc != null ? " המיקום שלי: " + loc : "");
            pendingSmsNumber = num;
            pendingSmsName = name;
            pendingSmsText = text;
            r = new Reply("הודעה ל" + name + ":\n" + text + (loc == null ? "\n(המיקום לא ידוע)" : "")
                    + "\n\nההודעה תישלח רק אחרי אישור.");
            r.speech = "מצב חירום. לשלוח ל" + name + " הודעה" + (loc != null ? " עם המיקום" : "") + "? אמור כן או לחץ שלח. "
                    + "אפשר גם להתקשר למד\"א, מאה ואחת.";
            r.act(Action.Kind.CONFIRM, "שלח הודעת חירום", null);
            r.act(Action.Kind.CALL, "התקשר ל" + name, num);
        } else {
            r = new Reply(em.length() > 0
                    ? "לא מצאתי את איש הקשר לחירום \"" + em + "\". אפשר לתקן בהגדרות > אנשי קשר."
                    : "לא הוגדר איש קשר לחירום (בהגדרות > אנשי קשר).");
            r.speech = "מצב חירום. אפשר להתקשר למד\"א, מאה ואחת, למשטרה, מאה, או לכבאות, מאה ושתיים.";
        }
        r.title = "מצב חירום";
        r.act(Action.Kind.CALL, "מד\"א 101", "101").act(Action.Kind.CALL, "משטרה 100", "100").act(Action.Kind.CALL, "כבאות 102", "102");
        if (num != null) r.act(Action.Kind.CANCEL, "ביטול", null);
        return r;
    }

    private static String join(List<String> l, String sep) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) sb.append(sep);
            sb.append(s);
        }
        return sb.toString();
    }

}
