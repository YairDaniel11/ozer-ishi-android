package il.ozerishi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ניהול קבצים בקול (1.7): מה התבקש. "הצג את תיקיית ההורדות", "העבר את התמונות מהיום לתיקיית שמחות", "מחק את הקובץ השני",
 * "באיזה מסמך כתוב הסכם שכירות", "תמונות מחנוכה". בלי אנדרואיד ובלי קבצים: הביצוע ב-FilesTalk, והבדיקות ב-FileCmdTest.
 * מחיקה, העברה, העתקה ושינוי שם דורשים את המילה קובץ, מסמך, תמונה, סרטון או תיקייה, או בחירה מרשימה שמוצגת:
 * "מחק תזכורת", "מחק את הפתק" ו"תעביר שיר" לא שלנו.
 */
final class FileCmd {
    enum Op { FOLDER, LIST, INSIDE, OPEN, COPY, MOVE, DELETE, RENAME, UNDO, TRASH, RESTORE, EMPTY, MKDIR, STOP, STATE }

    static final int FILE = 0, DOC = 1, PHOTO = 2, VIDEO = 3, FOLDER = 4;
    /** בחירה מהרשימה שמוצגת: מספר מ-0, LAST = האחרון, THIS = "אותו" (היחיד שמוצג, או האחרון שנפתח). */
    static final int LAST = -1, THIS = -2;
    /** יעדים ותיקיות מוכרים. */
    static final String CARD = "@card", PHONE = "@phone", DOWNLOAD = "@download", DOCUMENTS = "@documents", CAMERA = "@camera",
            PICTURES = "@pictures", SCREENS = "@screens", MUSIC = "@music", MOVIES = "@movies", WHATSAPP = "@whatsapp", RECORDS = "@records";

    Op op;
    int kind = FILE;
    boolean plural;
    final List<Integer> pick = new ArrayList<>();
    /** "את כולם", "את כל הקבצים". */
    boolean all;
    final List<String> words = new ArrayList<>();
    final Set<String> exts = new HashSet<>();
    /** כמה שמות בבקשה אחת: "את הקבצים חוזה, תקציב ורשימת קניות". כל אחד כמו שנאמר; החלוקה הסופית לפי הקבצים שיש (split). */
    final List<String> names = new ArrayList<>();
    /** טווח זמן באלפיות השנייה, to לא כולל. 0 = בלי. */
    long from, to;
    /** מה שנאמר על הזמן, לתשובה ("מחנוכה"). */
    String when = "";
    /** תיקיית המקור, עיר (לתמונות), יעד, שם חדש, והטקסט לחיפוש בתוך מסמכים. */
    String folder, place, dest, name, text;
    /** המילים שאחרי הפועל, בלי היעד: כדי לבנות מהן בקשה מלאה ("העתק את הקובץ חוזה" + " לכרטיס"). */
    String what = "";
    /** big = לפי גודל, recent = האחרונים. */
    boolean big, recent;

    /** יש סינון כלשהו (שם, סוג, זמן, תיקייה, מקום). */
    boolean narrowed() {
        return !words.isEmpty() || !exts.isEmpty() || from > 0 || folder != null || place != null || recent || big;
    }

    private static final String DO_COPY = "העתק|תעתיק|העתיקי|תעתיקי|להעתיק|שכפל|תשכפל|לשכפל";
    private static final String DO_MOVE = "העבר|העברת|תעביר|העבירי|תעבירי|להעביר|הזז|תזיז|להזיז";
    private static final String DO_DELETE = "מחק|תמחק|מחקי|תמחקי|למחוק|הסר|תסיר|להסיר";
    private static final String SHOW = "הצג|תציג|הציגי|תציגי|להציג|הראה|תראה|תראי|להראות|פתח|תפתח|פתחי|תפתחי|לפתוח|חפש|תחפש|לחפש|מצא|תמצא|למצוא|תביא|הבא";
    private static final String FOLDER_WORD = "תיקיית|תיקית|תיקי(?= )|תיקיה|תיקייה|תקיית|תקייה|תקיה|תקית";
    private static final String NOUN = "קובץ|קבצים|קבצי|קובצי|מסמך|מסמכים|מסמכי|תמונה|תמונות|תמונת|צילום|צילומים|צילומי|סרטון|סרטונים|סרטוני|" + FOLDER_WORD + "|תיקיות|תיקיות";
    private static final String CREATE = "צור|תיצור|תצור|ליצור|יצור|תעשה|תוסיף|הוסף|פתח|תפתח";

    private static final Pattern VERB = Pattern.compile("^(" + DO_COPY + "|" + DO_MOVE + "|" + DO_DELETE + ")(?: לי)?(?: בבקשה)? (.+)$");
    private static final Pattern HEAD = Pattern.compile("^(?:את )?(כל )?(?:ה)?(" + NOUN + ")(?= |$)\\s*(.*)$");
    private static final Pattern UNDO = Pattern.compile("^(?:בטל|תבטל|לבטל|החזר|תחזיר|להחזיר|שחזר|תשחזר|לשחזר)(?: לי)?(?: את)? (?:"
            + "ה?פעולה האחרונה(?: על ה?קבצים)?|"
            + "ה?(?:מחיקה|העברה|העתקה|שינוי (?:ה)?שם)(?: האחרונה| האחרון)?(?: של ה?(?:" + NOUN + ").*)?"
            + "|ה?(?:" + NOUN + ") (?:האחרונה? |האחרונים |האחרונות )?(?:שמחקתי|שמחקת|שנמחקו?|שנמחקה|שהעברתי|שהעברת))$");
    private static final Pattern TRASH = Pattern.compile("^(?:(?:" + SHOW + ")(?: לי)?(?: את)? |מה יש ב)?(?:ה?סל (?:ה)?מחזור(?: של הקבצים)?|ה?קבצים (?:שמחקתי|שנמחקו|המחוקים)|ה?תמונות (?:שמחקתי|שנמחקו|המחוקות))$");
    private static final Pattern EMPTY = Pattern.compile("^(?:רוקן|תרוקן|לרוקן|נקה|תנקה|לנקות)(?: לי)?(?: את)? (?:ה?סל|סל (?:ה)?מחזור|סל הקבצים)$");
    private static final Pattern RESTORE = Pattern.compile("^(?:החזר|תחזיר|להחזיר|שחזר|תשחזר|לשחזר)(?: לי)?(?: את)? (.+?)(?: מה?סל(?: ה?מחזור)?)$");
    private static final Pattern STOP = Pattern.compile("^(?:עצור|תעצור|הפסק|תפסיק|בטל|תבטל)(?: את)? ה?(?:פעולה|העתקה|העברה|מחיקה)(?: של ה?קבצים)?$");
    private static final Pattern STATE = Pattern.compile("^(?:כמה נשאר (?:להעתקה|להעברה|לפעולה)|מה מצב ה(?:העתקה|העברה|פעולה)|ה?(?:העתקה|העברה) הסתיימה|איפה ה(?:העתקה|העברה) עומדת)$");
    private static final Pattern OPEN = Pattern.compile("^(?:פתח|תפתח|פתחי|תפתחי|הצג|תציג|הראה|תראה)(?: לי)? (.+)$");
    private static final Pattern MAKE = Pattern.compile("^(?:" + CREATE + ")(?: לי)? (?:ה)?(?:" + FOLDER_WORD + ")( חדשה)?(?: בשם| שנקראת| שקוראים לה| עם השם)? (.+)$");
    private static final Pattern RENAME = Pattern.compile("^(?:שנה|תשנה|שני|תשני|לשנות|החלף|תחליף)(?: לי)?(?: את)? (?:ה)?שם(?: של)?(?: (.*?))? ?(?<= )ל(?:שם |-)?(\\S.*)$");
    /** "שנה את שם הקובץ מים" בלי השם החדש: שואלים לאיזה שם. */
    private static final Pattern RENAME_WHAT = Pattern.compile("^(?:שנה|תשנה|שני|תשני|לשנות|החלף|תחליף)(?: לי)?(?: את)? (?:ה)?שם(?: של)? (.+)$");
    /** "באיזה מסמך כתוב" בלי מה לחפש. */
    private static final Pattern INSIDE_WHAT = Pattern.compile("^(?:באיזה|באיזו|באילו|באלו) (?:קובץ|קבצים|מסמך|מסמכים) (?:כתוב|כתובות|כתובים|כתובה|מופיע|מופיעה)$");
    private static final Pattern NAMED = Pattern.compile("^(?:תקרא|קרא|תקראי|לקרוא|תן|תיתן) ל((?:" + NOUN + "|קובץ).*?) (?:בשם|את השם|שם) (.+)$");
    private static final Pattern INSIDE = Pattern.compile("^(?:"
            + "(?:באיזה|באיזו|באילו|באלו|באיזשהו|איפה באיזה) (קובץ|קבצים|מסמך|מסמכים|קובצי \\S+|קבצי \\S+|מסמכי \\S+|pdf|וורד|אקסל)(?: שלי)? (?:כתוב|כתובות|כתובים|כתובה|מופיע|מופיעה|מופיעים|מופיעות|מוזכר|מוזכרת|נמצא|נמצאת|נמצאות|יש|רשום|רשמתי|כתבתי)(?: בו| בהם)?"
            + "|(?:חפש|תחפש|חפשי|תחפשי|לחפש|מצא|תמצא)(?: לי)? ב(?:תוך |תוכן )?(?:של )?ה?(קבצים|מסמכים|קובצי ה?\\S+|קבצי ה?\\S+|מסמכי ה?\\S+)(?: שלי)?"
            + "|(?:(?:חפש|תחפש|חפשי|תחפשי|לחפש|מצא|תמצא|איזה|אילו|איפה)(?: לי)?(?: את)? )?ה?(קובץ|קבצים|מסמך|מסמכים|קובצי \\S+|קבצי \\S+|מסמכי \\S+) (?:ש(?:כתוב|מופיע|מופיעה|מופיעות|מוזכר|מוזכרת|רשום|יש) (?:בו|בהם|בתוכו|בתוכם)|שכולל|שכוללים|שמכיל|שמכילים|עם(?= ה?(?:מילה|מילים|ביטוי|משפט|טקסט) ))"
            + ")(?: את)?(?: ה?(?:מילה|מילים|ביטוי|משפט|טקסט|צירוף))? (.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern IN_FOLDER = Pattern.compile("(?:^| )(?:מתוך |שב|מ|ב|של )?(?:ה)?(?:" + FOLDER_WORD + ") (.+)$");
    private static final Pattern OPEN_FOLDER = Pattern.compile("^(?:(?:" + SHOW + ")(?: לי)?(?: את)?|מה יש ב|מה נמצא ב|מה ב|אילו קבצים יש ב|איזה קבצים יש ב|אילו קבצים ב|רשימת הקבצים ב) ?(?:ה)?(?:" + FOLDER_WORD + ") (.+)$");
    private static final Pattern OPEN_PLACE = Pattern.compile("^(?:מה יש ב|מה נמצא ב|אילו קבצים יש ב|איזה קבצים יש ב|(?:הצג|תציג|הראה|תראה)(?: לי)?(?: את)? (?:הקבצים ב|מה יש ב|ה)?)ה?(כרטיס(?: ה?זיכרון)?|זיכרון(?: ה?פנימי| של הטלפון| של המכשיר)?|הורדות|תיקיות)$");
    private static final Pattern LIST = Pattern.compile("^(?:(?:(?:" + SHOW + ")(?: לי)?(?: את)?|אילו|איזה|איזו|אלו|מה|מהם|מהן|יש לי|יש) )?(?:כל )?(?:ה)?(קבצים|קבצי|קובצי|מסמכים|מסמכי|תמונות|צילומים|צילומי|סרטונים|סרטוני)(?= |$)\\s*(.*)$");

    /** "העבר הורדות לכרטיס", "תמחק את כל צילומי המסך": שם של תיקייה מוכרת במקום הקבצים שבה. "קובצי ה-PDF" = "קובצי PDF". */
    static String plain(String t) {
        t = t.replaceFirst("(?<=^| )(קובצי|קבצי|מסמכי) ה[- ]?(?=(?i:pdf|word|excel)|וורד|אקסל|פי די אף)", "$1 ");
        t = t.replaceFirst("^((?:" + DO_COPY + "|" + DO_MOVE + "|" + DO_DELETE + ")(?: לי)?)(?: את)?(?: כל)? ה?הורדות(?= ל|$)", "$1 את כל הקבצים מתיקיית הורדות");
        return t.replaceFirst("^((?:" + DO_COPY + "|" + DO_MOVE + "|" + DO_DELETE + "|" + SHOW + ")(?: לי)?)(?: את)?(?: כל)? ה?צילומי ה?מסך(?= |$)", "$1 את כל התמונות מתיקיית צילומי מסך");
    }

    /** shown = יש רשימת קבצים שהוצגה עכשיו, ואפשר לומר "מחק את השני". now = לתאריכים. null = לא בקשת קבצים. */
    static FileCmd parse(String t, boolean shown, long now) {
        t = plain(t.trim().replaceAll("\\s+", " "));
        FileCmd c = new FileCmd();
        Matcher m;
        if (UNDO.matcher(t).matches()) {
            c.text = t;
            return c.op(Op.UNDO);
        }
        if (STOP.matcher(t).matches()) return c.op(Op.STOP);
        if (STATE.matcher(t).matches()) return c.op(Op.STATE);
        if ((m = RESTORE.matcher(t)).matches()) return c.target(m.group(1), true, now) || c.picks(m.group(1)) ? c.op(Op.RESTORE) : null;
        if (TRASH.matcher(t).matches()) return c.op(Op.TRASH);
        if (EMPTY.matcher(t).matches()) return c.op(Op.EMPTY);
        if ((m = MAKE.matcher(t)).matches() && (m.group(1) != null || t.matches("^(?:צור|תיצור|תצור|ליצור|יצור) .*"))) {
            c.name = m.group(2).trim();
            Matcher in = Pattern.compile("^(.+?) (?:ב|בתוך )(כרטיס(?: ה?זיכרון)?|תיקיית .+|זיכרון.*|הורדות)$").matcher(c.name);
            if (in.matches()) {
                c.name = in.group(1);
                c.dest = folderKey(in.group(2));
            }
            return c.op(Op.MKDIR);
        }
        if ((m = RENAME.matcher(t)).matches()) {
            String what = m.group(1) == null ? "" : m.group(1).trim(), to = m.group(2).trim();
            // "שנה את השם של הקובץ מכתב לרב לחוזה": ה-ל' האחרונה היא השם החדש. בבחירה מהרשימה - הראשונה
            if (HEAD.matcher(what).matches() && !c.target(what, shown, now)) return null;
            if (HEAD.matcher(what).matches() && c.pick.isEmpty()) {
                int i = to.lastIndexOf(" ל");
                if (i > 0) {
                    FileCmd d = new FileCmd();
                    if (d.target(what + " ל" + to.substring(0, i), shown, now)) {
                        c = d;
                        to = to.substring(i + 2);
                    }
                }
            } else if (!HEAD.matcher(what).matches() && !(shown && (what.isEmpty() || c.picks(what)))) return null;
            if (c.pick.isEmpty() && c.words.isEmpty() && c.kind != FOLDER) c.pick.add(THIS);
            c.name = to;
            return c.op(Op.RENAME);
        }
        if ((m = RENAME_WHAT.matcher(t)).matches() && c.target(m.group(1).trim(), shown, now)) return c.op(Op.RENAME);
        c = new FileCmd();
        if ((m = NAMED.matcher(t)).matches() && c.target(m.group(1), shown, now)) {
            if (c.pick.isEmpty() && c.words.isEmpty()) c.pick.add(THIS);
            c.name = m.group(2).trim();
            return c.op(Op.RENAME);
        }
        if ((m = VERB.matcher(t)).matches()) {
            Op op = m.group(1).matches(DO_COPY) ? Op.COPY : m.group(1).matches(DO_MOVE) ? Op.MOVE : Op.DELETE;
            String what = m.group(2).trim();
            if (op != Op.DELETE) {
                String[] d = destination(what);
                if (d != null) {
                    what = d[0];
                    c.dest = d[1];
                }
            }
            c.what = what;
            return c.target(what, shown, now) ? c.op(op) : null;
        }
        if (INSIDE_WHAT.matcher(t).matches()) return c.op(Op.INSIDE);
        if ((m = INSIDE.matcher(t)).matches()) {
            String type = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
            c.kind = DOC;
            c.type(" " + type.replaceFirst("^(?:קובצי|קבצי|מסמכי) ", "") + " ");
            c.text = m.group(4).trim().replaceAll("^\"|\"$", "").trim();
            return c.text.length() < 2 ? null : c.op(Op.INSIDE);
        }
        if ((m = OPEN_FOLDER.matcher(t)).matches()) {
            c.folder = folderKey(m.group(1));
            return c.op(Op.FOLDER);
        }
        if ((m = OPEN_PLACE.matcher(t)).matches()) {
            c.folder = m.group(1).equals("תיקיות") ? PHONE : folderKey(m.group(1));
            return c.op(Op.FOLDER);
        }
        if (shown && (m = OPEN.matcher(t)).matches() && c.picks(m.group(1)) && !c.all) return c.op(Op.OPEN);
        c.pick.clear();
        c.all = false;
        if ((m = LIST.matcher(t)).matches()) {
            c.plural = true;
            c.noun(m.group(1));
            String rest = m.group(2).trim().replaceFirst("^(?:ה?(?:חדשים|חדשות) (?=(?:ש?הגיעו|ש?נוספו|ש?ירדו|ש?הורדתי|ש?קיבלתי) .))?(?:יש(?: לי)?|הגיעו|נוספו|ירדו|הורדו|הורדתי|נשמרו|קיבלתי|שהגיעו|שירדו|שהורדתי|שנוספו|שקיבלתי|שצילמתי|שצולמו|צילמתי|צולמו)(?= |$) ?", "");
            boolean ours = c.kind == PHOTO || c.kind == VIDEO;
            c.filter(rest, now);
            // "חפש קבצי pdf", "חפש קבצים חוזה": החיפוש לפי שם (FileFinder), שכבר קיים
            if (c.from > 0 || c.folder != null || c.place != null || c.big || c.recent) return c.op(Op.LIST);
            if (!ours) return null;
            // "תמונות של אבא", "תמונות" לבד
            return rest.length() == 0 && !t.contains(" ") ? null : c.op(Op.LIST);
        }
        return null;
    }

    private FileCmd op(Op o) {
        op = o;
        return this;
    }

    private void noun(String n) {
        if (n.startsWith("מסמ")) kind = DOC;
        else if (n.startsWith("תמונ") || n.startsWith("צילום") || n.startsWith("צילומ")) kind = PHOTO;
        else if (n.startsWith("סרטונ") || n.equals("סרטון")) kind = VIDEO;
        else if (n.startsWith("תיק") || n.startsWith("תקי")) kind = FOLDER;
        else kind = FILE;
        if (n.matches("קבצים|קבצי|קובצי|מסמכים|מסמכי|תמונות|צילומים|צילומי|סרטונים|סרטוני|תיקיות")) plural = true;
    }

    /** על מה הפעולה: "את הקובץ השני", "את כל התמונות מהיום", "את תיקיית שמחות", "את השני והשלישי". */
    private boolean target(String s, boolean shown, long now) {
        s = s.trim();
        Matcher m = HEAD.matcher(s);
        if (!m.matches()) return shown && picks(s);
        noun(m.group(2));
        all = m.group(1) != null;
        String rest = m.group(3).trim();
        // "קובצי ה-PDF", "מסמכי וורד"
        if (rest.isEmpty() || rest.matches("(?:הזה|הזאת|הזו|האלה|האלו|שמוצגים|ברשימה|שברשימה|הזאתי)")) {
            if (plural) all = true;
            else pick.add(THIS);
            return true;
        }
        if (picks(rest)) return true;
        if (kind == FOLDER) {
            Matcher in = Pattern.compile("^(?:בשם |שנקראת )?(.+)$").matcher(rest);
            if (in.matches()) folder = folderKey(in.group(1));
            return true;
        }
        filter(rest, now);
        if (from > 0 || place != null || recent || big) return true;
        if (plural && words.size() > 1) names.add(AssistantBase.join(words, " "));
        else if (!plural && folder == null && rest.matches(".+(?:,| )ו?(?:את )?ה?(?:קובץ|מסמך|תמונה|סרטון) .+")) {
            // "את הקובץ חוזה ואת הקובץ תקציב"
            for (String x : rest.split("(?:,? )ו?(?:את )?ה?(?:קובץ|מסמך|תמונה|סרטון) ")) if (FileFinder.norm(x).length() > 0) names.add(x.trim());
            plural = names.size() > 1;
            if (!plural) names.clear();
        }
        return true;
    }

    /** הפסיקים נעלמים לפני שהבקשה מובנת (normalize), ולכן החלוקה לשמות נלקחת מהטקסט כמו שנכתב. */
    void commas(String raw) {
        if (names.size() != 1 || raw.indexOf(',') < 0) return;
        String n = " " + names.get(0) + " ";
        Matcher m = Pattern.compile("(\\S+)\\s*,").matcher(raw);
        while (m.find()) {
            String w = " " + FileFinder.norm(m.group(1)) + " ";
            int i = n.indexOf(w, n.lastIndexOf(',') + 1);
            if (i >= 0) n = n.substring(0, i + w.length() - 1) + " ," + n.substring(i + w.length() - 1);
        }
        names.clear();
        for (String x : n.split(",")) if (x.trim().length() > 0) names.add(x.trim());
    }

    interface Match {
        /** כמה קבצים מתאימים לשם הזה. */
        int count(String name);
    }

    /**
     * החלוקה הסופית לשמות, לפי מה שיש בטלפון: בכל קטע לוקחים כל פעם את השם הארוך ביותר שיש לו קובץ. "ו" בתחילת מילה
     * היא חיבור כשבלעדיה יש קובץ. מילים שאין להן קובץ חוזרות יחד ב-missing.
     */
    static List<String> pieces(List<String> names, Match m, List<String> missing) {
        List<String> out = new ArrayList<>();
        for (String n : names) {
            String[] w = n.trim().split("\\s+");
            List<String> hits = new ArrayList<>(), said = new ArrayList<>();
            boolean lost = false;
            for (int i = 0; i < w.length; ) {
                String hit = null;
                boolean and = false;
                int next = i + 1;
                for (int e = w.length; e > i && hit == null; e--) {
                    String s = AssistantBase.join(Arrays.asList(w).subList(i, e), " ");
                    boolean joined = (i > 0 || !out.isEmpty() || !missing.isEmpty()) && s.length() > 2 && s.startsWith("ו");
                    if (joined && m.count(s.substring(1)) > 0) {
                        hit = s.substring(1);
                        and = true;
                    } else if (m.count(s) > 0) hit = s;
                    if (hit != null) next = e;
                }
                if (hit == null) and = i > 0 && w[i].length() > 3 && w[i].startsWith("ו");
                // "ו" סוגרת את השם שלפניה. שם שחלק ממנו לא נמצא ("מכתב ישן", כשיש רק "מכתב לוועד") לא נמצא כולו: לא מנחשים קובץ אחר
                if (and) {
                    close(hits, said, lost, out, missing);
                    lost = false;
                }
                if (hit == null) lost = true;
                else hits.add(hit);
                String s = AssistantBase.join(Arrays.asList(w).subList(i, next), " ");
                said.add(and ? s.substring(1) : s);
                i = next;
            }
            close(hits, said, lost, out, missing);
        }
        return out;
    }

    private static void close(List<String> hits, List<String> said, boolean lost, List<String> out, List<String> missing) {
        if (lost) missing.add(AssistantBase.join(said, " "));
        else for (String h : hits) if (!out.contains(h)) out.add(h);
        hits.clear();
        said.clear();
    }

    private static final Pattern PICK = Pattern.compile("(?:מספר |מס' |ה-?)?(\\d{1,2})");

    /** "השני", "1 ו-3", "2 עד 5", "את הראשון והשלישי", "כולם", "אותו". */
    private boolean picks(String s) {
        String q = s.replaceAll("(?:^| )(?:את|ברשימה|מהרשימה|ה?קובץ|ה?קבצים|ה?תמונה|ה?תמונות|מספר|מספרים)(?= |$)", " ").replaceAll("\\s+", " ").trim();
        if (q.isEmpty()) return false;
        if (q.matches("כולם|כולן|הכל|הכול|כל אלה|כל אלו|כל הרשימה|כל ה?קבצים")) return all = true;
        if (q.matches("אותו|אותה|זה|הזה|הזאת|הזו")) return pick.add(THIS);
        if (q.matches("אותם|אותן|אלה|האלה|אלו")) return all = true;
        Matcher r = Pattern.compile("^מ?-?(\\d{1,2})\\s*(?:עד|-)\\s*(\\d{1,2})$").matcher(q);
        List<Integer> out = new ArrayList<>();
        if (r.matches()) {
            int a = Integer.parseInt(r.group(1)), b = Integer.parseInt(r.group(2));
            if (a < 1 || b < a || b - a > 60) return false;
            for (int i = a; i <= b; i++) out.add(i - 1);
        } else {
            for (String w : q.split("\\s*,\\s*(?:ו-?(?=[\\dהש]))?|\\s+ו-?(?=\\S)|\\s+")) {
                if (w.isEmpty()) continue;
                Matcher n = PICK.matcher(w);
                int i = n.matches() ? Integer.parseInt(n.group(1)) - 1 : ordinal(w);
                if (i < 0 && i != LAST) return false;
                out.add(i);
            }
        }
        if (out.isEmpty()) return false;
        pick.addAll(out);
        if (out.size() > 1) plural = true;
        return true;
    }

    private static int ordinal(String w) {
        if (w.matches("ה?אחרו(?:ן|נה)")) return LAST;
        String[] o = {"ראשו(?:ן|נה)", "שני(?:יה|ה)?|שנייה", "שלישית?", "רביעית?", "חמישית?", "שישית?", "שביעית?", "שמינית?", "תשיעית?", "עשירית?"};
        for (int i = 0; i < o.length; i++) if (w.matches("ה?(?:" + o[i] + ")")) return i;
        return -9;
    }

    /** סוג, תיקייה, זמן, מקום, "הכי גדולים", ומה שנשאר הוא שם. */
    private void filter(String s, long now) {
        String r = " " + s.trim() + " ";
        String b = r.replaceAll(" (?:ה)?(?:הכי גדולים|הכי גדולות|גדולים|גדולות|כבדים|הכי כבדים)(?: ביותר)?(?= )", "");
        big = !b.equals(r);
        r = b;
        b = r.replaceAll(" ה?(?:אחרונים|אחרונות|חדשים|חדשות)(?= )", "");
        recent = !b.equals(r);
        r = type(b);
        Matcher f = IN_FOLDER.matcher(r.replaceAll("\\s+$", ""));
        String after = null;
        if (f.find()) {
            after = f.group(1);
            r = r.substring(0, f.start()) + " ";
        } else if ((f = Pattern.compile(" (?:מ|ב|של )ה?(כרטיס(?: ה?זיכרון)?|הורדות|וואטסאפ|ווטסאפ|מצלמה|צילומי ה?מסך|זיכרון ה?פנימי|זיכרון של הטלפון)(?= )").matcher(r)).find()) {
            folder = folderKey(f.group(1));
            r = r.substring(0, f.start()) + r.substring(f.end());
        }
        // "מתיקיית שמחות מהיום": הזמן אחרי שם התיקייה
        long[] w = new long[2];
        if (after != null) {
            String left = range(after, now, w);
            folder = folderKey(w[0] > 0 && left.length() > 0 ? left : after);
            if (left.length() == 0) w[0] = 0;
        }
        if (w[0] == 0) {
            String left = range(r.trim(), now, w);
            if (w[0] > 0) {
                when = r.trim();
                r = " " + left + " ";
            }
        }
        from = w[0];
        to = w[1];
        if (kind == PHOTO || kind == VIDEO) {
            Matcher p = Pattern.compile(" (?:מ|ב)([א-ת].*?) $").matcher(r);
            if (p.find()) {
                String city = city(p.group(1).trim());
                if (city != null) {
                    place = city;
                    r = r.substring(0, p.start()) + " ";
                } else r = r.substring(0, p.start()) + " " + p.group(1) + " ";
            }
        }
        for (String x : r.trim().split("\\s+")) {
            String n = FileFinder.norm(x);
            if (n.length() > 0 && !n.matches("שלי|בטלפון|במכשיר|של|בשם|שנקרא|שנקראים|ששמו|שלנו|עם|את|יש|לי|בזיכרון|שיש|כל|שצולמו|שצילמתי|ביותר|הכי")) words.add(n);
        }
    }

    /** מוציא סוג קובץ ("pdf", "וורד") מהטקסט. */
    private String type(String s) {
        for (String[] ty : FileFinder.TYPES) {
            Matcher w = Pattern.compile(" (?:ה-?|ב-?)?(?:" + ty[0] + ")(?= )", Pattern.CASE_INSENSITIVE).matcher(s);
            if (w.find() && !(ty[1].startsWith("jpg") && kind == PHOTO)) {
                Collections.addAll(exts, ty[1].split(" "));
                s = s.substring(0, w.start()) + s.substring(w.end());
            }
        }
        return s;
    }

    /** "את הקובץ חוזה לכרטיס" -> {"את הקובץ חוזה", יעד}. null = לא נאמר לאן. */
    static String[] destination(String s) {
        Matcher m = Pattern.compile("^(.*?)(?: |^)(?:אל ה?|ל|לתוך ה?)(?:" + FOLDER_WORD + ") (.+)$").matcher(s);
        if (m.matches() && m.group(1).trim().length() > 0) return new String[]{m.group(1).trim(), folderKey(m.group(2))};
        m = Pattern.compile("^(.+) (?:אל |לתוך |ל-?)(\\S+(?: ה?(?:זיכרון|ה?פנימי|של הטלפון|של המכשיר))*)$").matcher(s);
        if (!m.matches()) return null;
        String k = folderKey(m.group(2));
        return new String[]{m.group(1).trim(), k};
    }

    private static final String[][] KEYS = {
            {"כרטיס|כרטיס ה?זיכרון|ה?כרטיס sd|sd", CARD}, {"זיכרון|זיכרון ה?פנימי|זיכרון של ה(?:טלפון|מכשיר)|טלפון|מכשיר|זיכרון ה(?:טלפון|מכשיר)", PHONE},
            {"הורדות|download|downloads", DOWNLOAD}, {"מסמכים|documents", DOCUMENTS}, {"מצלמה|camera|dcim", CAMERA}, {"תמונות|pictures", PICTURES},
            {"צילומי ה?מסך|screenshots", SCREENS}, {"מוזיקה|שירים|music", MUSIC}, {"סרטים|סרטונים|movies", MOVIES}, {"וואטסאפ|ווטסאפ|ואטסאפ|whatsapp", WHATSAPP}, {"הקלטות", RECORDS}};

    /** שם של תיקייה מוכרת, או השם כמו שנאמר. */
    static String folderKey(String s) {
        String q = s.trim().replaceFirst("^(?:בשם|שנקראת|של) ", "");
        q = q.replaceAll("^\"|\"$", "").trim();
        String low = q.toLowerCase(Locale.ROOT);
        for (String[] k : KEYS) if (low.matches("ה?(?:" + k[0] + ")")) return k[1];
        return q;
    }

    /** "התורדות" -> הורדות: תיקייה מוכרת שנשמעה עם אות אחת שונה. רק אחרי שלא נמצאה תיקייה בשם שנאמר. null = אין. */
    static String near(String s) {
        String q = s.trim();
        for (String[] k : KEYS)
            for (String w : k[0].split("\\|"))
                if (w.length() >= 6 && w.matches("[א-ת]+") && (Suggest.distance(w, q) == 1 || q.startsWith("ה") && Suggest.distance(w, q.substring(1)) == 1)) return k[1];
        return null;
    }

    /** עיר מרשימת הערים של הזמנים, או null. ירושלים = כל השכונות. */
    static String city(String s) {
        String q = s.replaceAll("[\"'-]", " ").replaceAll("\\s+", " ").trim().replace("קרית", "קריית").replace("פתח תקוה", "פתח תקווה");
        for (Zmanim.City c : Zmanim.CITIES) if (c.name.equals(q) || c.name.startsWith(q + " - ")) return q;
        return null;
    }

    // ---------- זמן שעבר ----------

    /** מוציא מהטקסט זמן שעבר ("מהיום", "מהשבוע שעבר", "מחנוכה", "מכסלו", "מ-3 בדצמבר") אל out, ומחזיר את השאר. */
    static String range(String s, long now, long[] out) {
        String r = " " + s.trim() + " ";
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        long today = HebDate.rdOf(c);
        Object[][] fixed = {
                {"(?:ה|מה|ב)?יום(?:יים)? האחרון", 0L, 1L}, {"מהיום|היום|של היום", 0L, 1L}, {"מאתמול|אתמול|של אתמול", -1L, 0L}, {"משלשום|שלשום", -2L, -1L},
                {"(?:מה|ב|ה)שבוע (?:שעבר|הקודם)", -(today % 7) - 7, -(today % 7)}, {"(?:מה|ב|ה)שבוע האחרון", -6L, 1L}, {"(?:מה|ה)שבוע", -(today % 7), 1L},
                {"(?:מה|ב|ה)ימים האחרונים", -3L, 1L}, {"(?:מה|ב|ה)חודש האחרון", -30L, 1L}};
        for (Object[] f : fixed) {
            Matcher m = Pattern.compile(" (?:" + f[0] + ")(?= )").matcher(r);
            if (m.find()) return cut(r, m.start(), m.end(), out, today + (Long) f[1], today + (Long) f[2]);
        }
        Matcher m = Pattern.compile(" (?:מה|ב|ה)(חודש|שנה)( שעבר| שעברה| הקודם| הקודמת)?(?= )").matcher(r);
        if (m.find()) {
            boolean prev = m.group(2) != null, year = m.group(1).equals("שנה");
            int y = c.get(Calendar.YEAR) - (year && prev ? 1 : 0), mo = year ? 0 : c.get(Calendar.MONTH) - (prev ? 1 : 0);
            return cut(r, m.start(), m.end(), out, first(y, mo), year ? first(y + 1, 0) : first(y, mo + 1));
        }
        m = Pattern.compile(" (?:מ|ב|של )?יום (ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)(?= )").matcher(r);
        if (m.find()) {
            int d = Arrays.asList("ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת").indexOf(m.group(1));
            long back = (today % 7 - d + 7) % 7;
            return cut(r, m.start(), m.end(), out, today - back, today - back + 1);
        }
        // חג: המופע האחרון, או הנוכחי. חג שנכנס בערב כולל את היום שלפניו
        Holidays.Holiday h = Holidays.find(r);
        if (h != null) {
            for (String a : h.aliases) {
                m = Pattern.compile(" (?:מה|מ|ב|של )?(?:חג ה?)?" + Pattern.quote(a) + "(?= )").matcher(r);
                if (!m.find()) continue;
                long next = Holidays.next(h, today), s0 = next - (h.evening ? 1 : 0) <= today ? next : Holidays.prev(h, today);
                return cut(r, m.start(), m.end(), out, s0 - (h.evening ? 1 : 0), s0 + h.days);
            }
        }
        String plain = r.replaceAll(" (?:מה|מ|ב)-?(?=\\d)", " ").replaceAll(" מה?(?=(?:אחד|שניים|שני|שלושה|ארבעה|חמישה|שישה|שבעה|שמונה|תשעה|עשרה|עשרים|שלושים) )", " ");
        int[] g = DateTalk.gregorian(plain.trim());
        if (g != null && g[1] >= 1) {
            int y = g[3] == 1 ? g[0] : c.get(Calendar.YEAR);
            long rd = HebDate.fixedFromGregorian(y, g[1], g[2]);
            if (g[3] == 0 && rd > today) rd = HebDate.fixedFromGregorian(y - 1, g[1], g[2]);
            m = Pattern.compile(" (?:(?:מה|מ|ב)-?)?(?:\\d{1,2}[./]\\d{1,2}(?:[./]\\d{2,4})?|\\S+(?: \\S+)? ב?-?(?:" + GREG + ")(?: \\d{4})?)(?= )").matcher(r);
            if (m.find()) return cut(r, m.start(), m.end(), out, rd, rd + 1);
        }
        m = Pattern.compile(" (?:מחודש |בחודש |מ|ב)(" + GREG + ")(?: (\\d{4}))?(?= )").matcher(r);
        if (m.find()) {
            int mo = Arrays.asList(GREG.replace("מרץ|מרס", "מרץ").split("\\|")).indexOf(m.group(1).replace("מרס", "מרץ"));
            int y = m.group(2) != null ? Integer.parseInt(m.group(2)) : c.get(Calendar.YEAR);
            if (m.group(2) == null && mo > c.get(Calendar.MONTH)) y--;
            return cut(r, m.start(), m.end(), out, first(y, mo), first(y, mo + 1));
        }
        int hy = HebDate.yearOf(today);
        DateTalk.Heb hd = DateTalk.hebrew(r.trim().replaceFirst("^(?:מ|ב)-?(?=[א-ת]{1,2}[\"'])", ""));
        for (String[] k : HEB) {
            m = Pattern.compile(" (?:(?:מ|ב)?-?(\\S{1,5}) )?(?:מחודש |בחודש |מ|ב)?(" + k[1] + ")(?= )").matcher(r);
            if (!m.find()) continue;
            int kind = Integer.parseInt(k[0]);
            boolean day = hd != null && m.group(1) != null;
            if (!day && !m.group().matches(" (?:מחודש |בחודש |מ|ב).*") && m.group(1) == null) continue;
            for (int y = hy; y > hy - 3; y--) {
                int mo = DateTalk.month(kind, y);
                long a = HebDate.rdOf(y, mo, day ? hd.day : 1), e = day ? a + 1 : a + HebDate.daysInMonth(y, mo);
                if (kind == 50 && !day && HebDate.isLeap(y)) e += HebDate.daysInMonth(y, 7);
                int st = day || m.group(1) == null ? m.start() : m.start(1) + m.group(1).length();
                if (a <= today) return cut(r, st, m.end(), out, a, e);
            }
        }
        return s.trim();
    }

    private static final String GREG = "ינואר|פברואר|מרץ|מרס|אפריל|מאי|יוני|יולי|אוגוסט|ספטמבר|אוקטובר|נובמבר|דצמבר";
    private static final String[][] HEB = {{"1", "תשרי"}, {"2", "חשוון|חשון|מרחשוון"}, {"3", "כסלו"}, {"4", "טבת"}, {"5", "שבט"}, {"50", "אדר"},
            {"100", "ניסן"}, {"101", "אייר"}, {"102", "סיוון|סיון"}, {"103", "תמוז"}, {"104", "אב|מנחם אב"}, {"105", "אלול"}};

    private static long first(int y, int month) {
        while (month < 0) {
            month += 12;
            y--;
        }
        return HebDate.fixedFromGregorian(y + month / 12, month % 12 + 1, 1);
    }

    private static String cut(String r, int a, int b, long[] out, long from, long to) {
        out[0] = HebDate.toCalendar(from).getTimeInMillis();
        out[1] = HebDate.toCalendar(to).getTimeInMillis();
        for (int i = 0; i < 2; i++) {
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(out[i]);
            c.set(Calendar.HOUR_OF_DAY, 0);
            c.set(Calendar.MINUTE, 0);
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            out[i] = c.getTimeInMillis();
        }
        return (r.substring(0, a) + r.substring(b)).trim();
    }

    @Override public String toString() {
        return op + " kind=" + kind + (plural ? "+" : "") + (all ? " all" : "") + (pick.isEmpty() ? "" : " pick=" + pick) + (names.isEmpty() ? words.isEmpty() ? "" : " words=" + words : " names=" + names)
                + (exts.isEmpty() ? "" : " exts=" + exts.size()) + (from > 0 ? " days=" + Math.round((to - from) / 86400000.0) + "@" + day(from) : "") + (folder == null ? "" : " in=" + folder)
                + (place == null ? "" : " place=" + place) + (dest == null ? "" : " to=" + dest) + (name == null ? "" : " name=" + name)
                + (text == null ? "" : " text=" + text) + (big ? " big" : "") + (recent ? " recent" : "");
    }

    private static String day(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return c.get(Calendar.DAY_OF_MONTH) + "." + (c.get(Calendar.MONTH) + 1) + "." + c.get(Calendar.YEAR);
    }
}
