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
        enum Kind { CALL, COPY, MORE, SPEAK, CONFIRM, CANCEL, ASK }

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

    // הקשר שיחה
    private Wiki.Article article;
    private int articlePos;
    private String pendingCall;      // מספר שמחכה לאישור חיוג
    private String pendingCallName;
    private boolean pendingClearNotes;
    private boolean pendingClearReminders;
    private Contacts.Person lastPerson;

    Assistant(Context c) {
        ctx = c.getApplicationContext();
        notes = new Notes(ctx);
    }

    Wiki wiki() { return wiki; }

    // ---------- נרמול ----------

    static String normalize(String s) {
        String t = s.replace('׳', '\'').replace('״', '"').replace('״', '"').replace('׳', '\'');
        t = t.replaceAll("[?!,.:;]+(\\s|$)", " ");
        t = t.replaceAll("\\s+", " ").trim();
        return t;
    }

    private static final Pattern YES = Pattern.compile("^(כן|אישור|בטח|נכון|תתקשר|חייג|תחייג|אוקיי|אוקי|יאללה)( .*)?$");
    private static final Pattern NO = Pattern.compile("^(לא|ביטול|בטל|עזוב|תעזוב|אל תתקשר)( .*)?$");

    /** הנקודה המרכזית: טקסט מהמשתמש -> תשובה. רץ בתהליכון רקע (ויקיפדיה ואנשי קשר יכולים לקחת זמן). */
    Reply handle(String raw) {
        String t = normalize(raw);
        if (t.length() == 0) return new Reply("לא שמעתי כלום. נסה שוב.");

        Reply confirm = handlePending(t);
        if (confirm != null) return confirm;

        Matcher m;
        if (t.matches("^(עזרה|מה אתה יודע( לעשות)?|מה אפשר( לעשות)?|איך משתמשים|תעזור לי)$")) return help();
        if (t.matches("^(המשך|תמשיך|עוד|הלאה|ועוד|המשך לקרוא|תמשיך לקרוא)$")) return more();
        if (t.matches(".*(מה השעה|מה השעה עכשיו|כמה השעה|השעה עכשיו).*")) return time();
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
        Reply none = new Reply("לא הבנתי את הבקשה. אפשר לנסות ניסוח אחר, או לומר \"עזרה\".");
        none.error = true;
        return none;
    }

    private static String stripL(String s) {
        s = s.trim();
        if (s.startsWith("ל-")) return s.substring(2).trim();
        return s;
    }

    // ---------- אישורים ----------

    private Reply handlePending(String t) {
        boolean any = pendingCall != null || pendingClearNotes || pendingClearReminders;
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
    }

    boolean hasPending() {
        return pendingCall != null || pendingClearNotes || pendingClearReminders;
    }

    // ---------- עזרה ----------

    static final String[] EXAMPLES = {
            "מה השעה", "מה התאריך העברי", "מי היה הרמב\"ם", "מה המספר של אבא",
            "תזכיר לי בעוד 10 דקות לכבות את הגז", "רשום פתק לקנות חלב", "מה רשמתי"};

    private Reply help() {
        Reply r = new Reply("אפשר לדבר או להקליד. דוגמאות:\n"
                + "• שעה ותאריך: \"מה השעה\", \"מה התאריך העברי\"\n"
                + "• אנשי קשר: \"מה המספר של משה\", \"תתקשר למשה\"\n"
                + "• אנציקלופדיה: \"מי היה הרמב\"ם\", \"מה זה פוטוסינתזה\" ואז \"המשך\"\n"
                + "• תזכורות: \"תזכיר לי בעוד רבע שעה...\", \"תזכיר לי מחר בשמונה...\"\n"
                + "• פתקים: \"רשום פתק...\", \"מה רשמתי\"\n"
                + "• לוח שנה: \"מה יש לי היום\", \"מה יש לי מחר\"");
        r.title = "מה אפשר לבקש";
        r.speech = "אפשר לשאול מה השעה או מה התאריך, לחפש מספר של איש קשר ולהתקשר, לשאול מי היה או מה זה, "
                + "לבקש תזכורת, לרשום פתקים, ולשאול מה יש לי היום בלוח השנה. אחרי תשובה מהאנציקלופדיה אפשר לומר המשך.";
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

    private List<Contacts.Person> people(String name, Reply[] err) {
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
        Reply r = new Reply(join(p.numbers, "\n"));
        r.title = p.name;
        r.speech = "המספר של " + p.name + ": " + Contacts.speakable(p.numbers.get(0));
        for (String n : p.numbers) r.act(Action.Kind.CALL, "התקשר " + n, n);
        r.act(Action.Kind.COPY, "העתק", p.numbers.get(0));
        return r;
    }

    private Reply call(String name) {
        Reply[] err = {null};
        List<Contacts.Person> list = people(name, err);
        if (err[0] != null) return err[0];
        if (list.size() > 1 && list.get(0).score == list.get(1).score) return choose(list, "למי להתקשר?", "תתקשר ל");
        Contacts.Person p = list.get(0);
        lastPerson = p;
        return askCall(p.name, p.numbers.get(0));
    }

    private Reply askCall(String name, String number) {
        pendingCall = number;
        pendingCallName = name;
        Reply r = new Reply(number);
        r.title = "להתקשר ל" + name + "?";
        r.speech = "להתקשר ל" + name + "? אמור כן או לחץ אישור.";
        r.act(Action.Kind.CONFIRM, "התקשר", null).act(Action.Kind.CANCEL, "ביטול", null);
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

    private Reply paragraph() {
        String p = article.paragraphs.get(articlePos);
        articlePos++;
        Reply r = new Reply(p);
        r.title = articlePos == 1 ? article.title : article.title + " (" + articlePos + "/" + article.paragraphs.size() + ")";
        r.speech = articlePos == 1 ? article.title + ". " + p : p;
        if (articlePos < article.paragraphs.size()) r.act(Action.Kind.MORE, "המשך", null);
        r.act(Action.Kind.COPY, "העתק", p);
        return r;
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
        HebNum.When w = HebNum.parseWhen(rest, now);
        if (w == null) {
            Reply r = new Reply("מתי להזכיר? למשל: \"תזכיר לי בעוד עשר דקות לכבות את הגז\" או \"תזכיר לי מחר בשמונה בבוקר להתקשר לאבא\".");
            r.error = true;
            return r;
        }
        String what = w.rest.replaceFirst("^(ל|ש|על|את) ?", "").trim();
        if (what.startsWith("ל") && what.length() > 2 && what.charAt(1) != ' ') what = what.substring(1);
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
        StringBuilder sb = new StringBuilder();
        for (Reminders.Item i : all) sb.append("• ").append(i.when(now)).append(": ").append(i.text).append('\n');
        Reply r = new Reply(sb.toString().trim());
        r.title = all.size() == 1 ? "תזכורת אחת" : all.size() + " תזכורות";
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
