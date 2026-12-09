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
final class Assistant extends AssistantCommands {

    Assistant(Context c) {
        super(c);
    }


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
        // הכתבה/רשימה שנשכחה פתוחה (10 דקות בלי דיבור): נשמרת ונסגרת, והבקשה מטופלת כרגיל
        String closed = null;
        if (listItems != null && System.currentTimeMillis() - listAt > 10 * 60 * 1000L) {
            String kind = dictMode ? "ההכתבה" : "הרשימה";
            Reply saved = dictMode ? dictFinish() : listFinish();
            closed = "(" + kind + " הקודמת נסגרה אחרי 10 דקות בלי דיבור" + (saved.error ? "" : " ונשמרה") + ".)";
            Files.log("מצב רשימה/הכתבה נסגר אוטומטית: " + saved.title);
        }
        Reply r = handleInner(raw, t);
        if (closed != null) r.text = closed + "\n\n" + r.text;
        boolean auto = false;
        for (Action a : r.actions) if (a.label == null) auto = true;
        if (!auto && !r.error) lastReply = r;
        return r;
    }

    Reply handleInner(String raw, String t) {
        if (t.length() == 0) return new Reply("לא שמעתי כלום. נסה שוב.");
        if (listItems != null) {
            listAt = System.currentTimeMillis();
            return listStep(raw, t);
        }
        // "פקודות שלי": מחכים לשם של פקודה - המשפט הזה הוא השם (או בקשה רגילה שמבטלת את ההמתנה)
        if (namingId != 0) {
            Reply named = namingStep(t);
            if (named != null) return named;
        }
        // מיד אחרי שנשמר שם: "ביטול" מוחק אותו
        if (undoName != null) {
            Reply undone = undoStep(t);
            if (undone != null) return undone;
        }
        if (t.matches("^(המשך|תמשיך|להמשיך|נמשיך)( את)? (ה)?הכתבה( האחרונה| הקודמת)?$")) return dictContinue();
        // מזג אוויר דורש אינטרנט
        if (t.matches(".*(מזג|תחזית|ירד גשם|יהיה גשם|יורד גשם|כמה מעלות בחוץ|כמה מעלות היום|חם היום|קר היום|יהיה חם|יהיה קר).*")
                && !t.matches(".*(צלזיוס|פרנהייט|פרנהיט).*")) {
            Reply r = new Reply("את מזג האוויר אני לא יודע: הוא דורש חיבור לאינטרנט, ואני עובד בלי אינטרנט.");
            r.title = "מזג האוויר";
            return r;
        }

        Reply confirm = handlePending(t);
        if (confirm != null) return confirm;

        Matcher m;
        // חירום - לפני הכול (גם לפני "עזרה")
        if (t.matches("^(חירום|מצב חירום|עזרה דחופה|הצילו|קריאת חירום|שיחת חירום|אני צריך עזרה דחופה|אני צריכה עזרה דחופה|תעזור לי דחוף|עזרה מהר)$")) {
            return emergency();
        }
        // "פקודות שלי": שם שהמשתמש בחר גובר על הכללים הרגילים; גם ניהול הפקודות בקול
        Reply mine = commands(t);
        if (mine != null) return mine;
        if (t.matches("^(בוא |אני רוצה |תתחיל |התחל |פתח |תפתח )?(נכתיב |להכתיב |לעשות |נעשה )?(הכתבה|הכתבה חדשה|מצב הכתבה|הכתבה ארוכה)$")
                || t.matches("^(אני רוצה להכתיב|תכתוב מה שאני אומר|תקליד מה שאני אומר|כתוב מה שאני אומר)$")) {
            return listStart(false, null, true);
        }
        if ((m = Pattern.compile("^(בוא |אני רוצה |תתחיל |התחל |פתח |תפתח )?(להכתיב |לכתוב |לרשום |נכתוב |נרשום )?"
                + "(רשימה חדשה|רשימת קניות חדשה|מצב רשימה|רשימה ארוכה|רשימה)( של| בשם)?( (.+))?$").matcher(t)).find()
                && (m.group(1) != null || m.group(2) != null || !m.group(3).equals("רשימה") || m.group(4) == null && m.group(6) == null)) {
            return listStart(m.group(3).contains("קניות"), m.group(6), false);
        }
        if (t.matches("^(עזרה|מה אפשר( לעשות)?|איך משתמשים)$")) return help();
        // היכרות: "מי אתה", "מה היכולות שלך", "איך אתה יכול לעזור לי"
        if (t.matches("^(מי אתה|מה אתה|ספר( לי)? על עצמך|תציג את עצמך|הצג את עצמך|מה שמך|איך קוראים לך"
                + "|מה (ה)?יכולות שלך|מה היכולות|אילו יכולות יש לך|מה אתה יודע( לעשות)?|מה אתה יכול( לעשות)?"
                + "|(איך|במה) (אתה )?(יכול|תוכל) לעזור( לי)?|במה תוכל לעזור( לי)?|תעזור לי|מה השימושים שלך)$")) {
            return intro();
        }
        // מיד אחרי שינוי עוצמה: "תגביה", "עוד קצת", "פחות" - ממשיכים אותו (לא "עוד" לבד - הוא "המשך")
        if (System.currentTimeMillis() - volumeAt < 3 * 60 * 1000L) {
            if (t.matches("^(עוד קצת|עוד יותר|עוד פעם|יותר|קצת יותר|עוד אחד|תגביה|הגבה|תגביהי|תגבה|להגביה|תעלה|למעלה|חזק|יותר חזק|עוד למעלה|תגביר עוד|עוד חזק)( (את )?(ה)?(קול|עוצמה|ווליום))?$")) {
                return volume(volumeRing ? "צלצול" : "", t.matches(".*(תגביה|הגבה|תגביהי|תגבה|להגביה|תעלה|למעלה|חזק|תגביר).*") ? 1 : volumeDir);
            }
            if (t.matches("^(פחות|קצת פחות|תנמיך|תנמיך עוד|למטה|עוד למטה|תוריד|חלש|יותר חלש|עוד חלש|נמוך|יותר נמוך)( (את )?(ה)?(קול|עוצמה|ווליום))?$")) {
                return volume(volumeRing ? "צלצול" : "", -1);
            }
        }
        if (t.matches("^(המשך|תמשיך|עוד|הלאה|ועוד|המשך לקרוא|תמשיך לקרוא)$")) return more();
        // "מתי פרשת וישב", "מתי היה יום שישי של פרשת וישב"
        Reply pd = parashaDate(t);
        if (pd != null) return pd;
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
        // "מרחק" - כך המזהה שומע לפעמים "מחק"
        if ((m = Pattern.compile("^(מחק|מרחק|בטל|תמחק|תבטל|הסר|תסיר|מחקי|בטלי)( את)? (ה)?תזכורת( מספר)?\\s+(.+)$").matcher(t)).find()) {
            return deleteReminder(m.group(5));
        }
        if ((t.matches(".*(אילו|איזה|מה ה|רשימת ה|הקרא את ה|תקריא את ה)?תזכורות.*") || t.matches("^(מה|איזו|אילו|יש) (ה)?תזכורת( יש לי)?$"))
                && !t.contains("מחק") && !t.contains("בטל")) {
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
        // שם של פקודה עם שגיאת הכתבה קטנה - כשאף כלל לא הבין, לפני ניחוש ערך מהמשפט כולו
        Reply near = fuzzyCommand(t);
        if (near != null) return near;
        // לא זוהתה בקשה: אולי זה שם של ערך
        Reply r = lookup(t, false);
        if (r != null) return r;
        return notUnderstood(t, commandNames());
    }

    Reply extra(String t, String raw) {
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
        if (t.matches(".*(הגבר|תגביר|הגבירי|תגבירי|תגביה|הגבה|תגביהי|הגביהי|להגביה|יותר חזק|חזק יותר|תעלה את ה?(קול|עוצמה|ווליום|מוזיקה|מוסיקה)|להגביר).*")) return volume(t, 1);
        if (t.matches(".*(הנמך|תנמיך|הנמיכי|תנמיכי|יותר חלש|חלש יותר|תוריד את ה?(קול|עוצמה|ווליום|מוזיקה|מוסיקה)|להנמיך).*")) return volume(t, -1);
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

}
