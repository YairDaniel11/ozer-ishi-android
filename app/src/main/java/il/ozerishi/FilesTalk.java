package il.ozerishi;

import android.content.Context;
import android.database.Cursor;
import android.media.ExifInterface;
import android.os.Build;
import android.provider.MediaStore;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import il.ozerishi.AssistantBase.Action;
import il.ozerishi.AssistantBase.Reply;
import il.ozerishi.files.engine.DocIndex;
import il.ozerishi.files.engine.FileError;
import il.ozerishi.files.engine.Job;
import il.ozerishi.files.engine.Ops;
import il.ozerishi.files.engine.Paths;
import il.ozerishi.files.engine.Tally;
import il.ozerishi.files.engine.Trash;
import il.ozerishi.files.engine.Undo;
import il.ozerishi.files.engine.pdf.PdfBoxText;

/**
 * ניהול קבצים בקול (1.7): התשובות, הרשימות והאישורים. ההבנה ב-FileCmd, המציאה ב-FileScan, והפעולות עצמן ב-FileJobs.
 * הרשימה האחרונה שהוצגה נשמרת כאן, כדי שאפשר יהיה לומר "מחק את השני" או "העתק את 1 ו-3 לכרטיס".
 */
final class FilesTalk {
    static final String TITLE = "קבצים";
    private static final long KEEP = 15 * 60 * 1000L;
    /** שורות בכרטיס: יותר מזה כבד ב-Qin, והשאר ב"עוד". */
    private static final int ROWS = 20;

    private final Assistant as;
    private final Context ctx;
    /** מה שמוצג עכשיו, לפי הסדר והמספרים שבכרטיס. */
    private List<File> shown = new ArrayList<>();
    private long shownAt;
    private int from;
    private String head;
    /** תיקייה שהוצגה בשם הזה: לחיצה על השורה שלה פותחת אותה ולא אחרת באותו שם. */
    private final Map<String, File> named = new HashMap<>();
    private File cwd;
    /** מתי בוצעה הפעולה האחרונה: "בטל" לבד מיד אחריה מבטל אותה. */
    private volatile long actedAt;

    FilesTalk(Assistant as) {
        this.as = as;
        ctx = as.ctx;
    }

    private boolean fresh() {
        return !shown.isEmpty() && System.currentTimeMillis() - shownAt < KEEP;
    }

    private static final Pattern MORE = Pattern.compile("^(?:עוד|הבאים|הלאה|תמשיך|המשך)$");
    private static final Pattern UP = Pattern.compile("^(?:לתיקייה (?:הקודמת|שמעל)|תיקייה (?:אחת )?למעלה|חזור לתיקייה (?:הקודמת|שמעל))$");
    private static final Pattern OPENED = Pattern.compile("^(?:הצג|פתח)(?: את)? התיקייה (.+)$");
    private static final Pattern BACK = Pattern.compile("^(?:בטל|תבטל|ביטול|תחזיר|החזר|תחזיר את זה|בטל את זה)$");

    /** null = לא בקשת קבצים. */
    /** הבקשה עצמה, כשצריך להעביר למנהל הקבצים את מה שמחפשים בתמונות. */
    private String asked = "";

    Reply handle(String t, String raw) {
        boolean ours = as.lastReply != null && TITLE.equals(as.lastReply.title) && fresh();
        if (fresh() && from + ROWS < shown.size() && (t.equals("עוד קבצים") || ours && MORE.matcher(t).matches())) return page(from + ROWS);
        if (cwd != null && fresh() && UP.matcher(t).matches()) {
            File up = cwd.getParentFile();
            if (roots().contains(cwd) || up == null) return new Reply("זו התיקייה הראשית.");
            return folder(up);
        }
        if (BACK.matcher(t).matches() && System.currentTimeMillis() - actedAt < 2 * 60 * 1000L) return undo("");
        Matcher m = OPENED.matcher(raw.trim());
        if (m.matches() && named.containsKey(m.group(1).trim())) return folder(named.get(m.group(1).trim()));
        FileCmd c = FileCmd.parse(t, fresh(), System.currentTimeMillis());
        if (c == null) return named(t, false);
        c.commas(raw);
        if (c.op == FileCmd.Op.STOP && !FileJobs.busy()) return t.matches("^ב.*|^תב.*") ? undo(t) : null;
        if (c.op == FileCmd.Op.STATE && !FileJobs.busy()) return null;
        Files.log("קבצים: " + c.op);
        AssistantBase.trace("file_" + c.op, c + " " + t);
        asked = t;
        if (c.op == FileCmd.Op.STOP) return FileJobs.stop();
        if (c.op == FileCmd.Op.STATE) return FileJobs.progress();
        Reply perm = access(c, raw);
        if (perm != null) return perm;
        switch (c.op) {
            case FOLDER: return openFolder(c);
            case LIST: return list(c);
            case OPEN: return open(c);
            case INSIDE: return inside(c);
            case DELETE: return delete(c);
            case COPY:
            case MOVE: return carry(c);
            case RENAME: return rename(c);
            case MKDIR: return mkdir(c);
            case UNDO: return undo(c.text);
            case TRASH: return trash();
            case RESTORE: return restore(c);
            default: return empty();
        }
    }

    /** הרשאת קבצים, לפני הכול. */
    private Reply access(FileCmd c, String raw) {
        int sdk = Build.VERSION.SDK_INT;
        if (sdk >= 23 && sdk < 30) {
            boolean write = c.op != FileCmd.Op.FOLDER && c.op != FileCmd.Op.LIST && c.op != FileCmd.Op.INSIDE && c.op != FileCmd.Op.OPEN;
            String need = write ? android.Manifest.permission.WRITE_EXTERNAL_STORAGE : android.Manifest.permission.READ_EXTERNAL_STORAGE;
            if (!as.granted(need)) return as.needPerm("כדי לטפל בקבצים שבטלפון צריך הרשאה לקבצים.", raw, need);
        }
        if (Files.needAllFiles()) {
            Reply r = new Reply("כדי לטפל בקבצים צריך לאשר לעוזר \"גישה לכל הקבצים\", ואז לבקש שוב.");
            r.title = TITLE;
            return r.act(Action.Kind.INTENT, "אישור גישה לקבצים", AssistantBase.uri(Files.allFilesIntent(ctx)));
        }
        return null;
    }

    private List<File> roots() {
        return FileJobs.access(ctx).roots();
    }

    private FileScan scan(boolean photos) {
        return new FileScan(roots(), photos ? new Album(ctx) : null, 20000);
    }

    // ---------- הצגה ----------

    private static final Pattern FIND = Pattern.compile("^(?:ת?מצאי?|ת?חפשי?|איפה)(?: נמצאת?)?(?: לי)?(?: את)? (.+)$");

    /**
     * "מצא את ozer", "חפש לי ספרים פלוס אינדקס": שם בלי המילה "קובץ" או "תיקייה". last = אחרי שאף כלל לא הבין, ואז גם
     * שם רגיל בעברית אחרי "מצא". null = אין כזה, והבקשה ממשיכה.
     */
    Reply named(String t, boolean last) {
        Matcher m = FIND.matcher(t.replaceAll("[?!.]+$", ""));
        if (!m.matches()) return null;
        String n = m.group(1).trim();
        if (last ? !t.matches("^ת?מצא.*") : !n.matches("[A-Za-z0-9][A-Za-z0-9 _.+-]{1,40}") && !n.matches(".+ (?:פלוס|\\+) .+")) return null;
        int sdk = Build.VERSION.SDK_INT;
        if (sdk >= 23 && sdk < 30 && !as.granted(android.Manifest.permission.READ_EXTERNAL_STORAGE) || Files.needAllFiles()) return null;
        List<File> l = new FileScan(roots(), null, 4000).folder(n);
        if (l.size() == 1) return folder(l.get(0));
        if (l.size() > 1) return show(l, "יש כמה תיקיות כאלה. איזו להציג?");
        FileCmd c = FileCmd.parse("חפש קובץ " + n, false, System.currentTimeMillis());
        if (c == null || c.op != FileCmd.Op.LIST || c.words.isEmpty()) return null;
        l = new FileScan(roots(), null, 4000).find(c, false);
        return l.isEmpty() ? null : show(l, l.size() == 1 ? "מצאתי אחד:" : "מצאתי " + l.size() + " קבצים:");
    }

    private Reply openFolder(FileCmd c) {
        List<File> l = scan(false).folder(c.folder);
        if (l.isEmpty()) return as.fail(FileCmd.CARD.equals(c.folder) ? "לא מצאתי כרטיס זיכרון במכשיר." : "לא מצאתי תיקייה בשם \"" + say(c.folder) + "\".");
        if (l.size() == 1) return folder(l.get(0));
        return show(l, "יש כמה תיקיות כאלה. איזו להציג?");
    }

    private Reply folder(File d) {
        List<File> l = FileScan.content(d);
        if (l == null) return as.fail("אנדרואיד לא נותן לקרוא את התיקייה \"" + name(d) + "\".");
        cwd = d;
        int dirs = 0;
        for (File f : l) if (f.isDirectory()) dirs++;
        String what = FileJobs.access(ctx).place(d);
        if (l.isEmpty()) {
            Reply r = new Reply(what + "\nהתיקייה ריקה.");
            r.title = TITLE;
            return r;
        }
        return show(l, what + "\n" + FileScan.count(dirs, l.size() - dirs) + ".");
    }

    private Reply list(FileCmd c) {
        boolean media = c.kind == FileCmd.PHOTO || c.kind == FileCmd.VIDEO;
        if (c.folder != null && scan(false).folder(c.folder).isEmpty()) return as.fail("לא מצאתי תיקייה בשם \"" + say(c.folder) + "\".");
        if (c.place != null && Build.VERSION.SDK_INT >= 29 && !as.granted("android.permission.ACCESS_MEDIA_LOCATION"))
            return as.needPerm("כדי לדעת איפה צולמה תמונה צריך הרשאה למיקום של התמונות.", "תמונות מ" + c.place, "android.permission.ACCESS_MEDIA_LOCATION");
        // "תמונות של משה", "תמונות עם כלב": מנהל הקבצים מזהה מה מצולם. לא מצא או לא יודע = לפי שמות, כאן
        FilesApp.Photos seen = null;
        if (c.kind == FileCmd.PHOTO && !c.words.isEmpty() && c.from == 0 && c.folder == null && c.place == null && !c.big && !c.recent && c.exts.isEmpty()) {
            seen = FilesApp.photos(ctx, FilesApp.photoText(asked));
            if (seen != null && !seen.files.isEmpty()) {
                Reply r = show(seen.files, seen.say);
                r.speech = seen.say;
                return seen.open == null ? r : r.act(Action.Kind.INTENT, "הצג ב" + FilesApp.NAME, AssistantBase.uri(seen.open));
            }
        }
        FileScan s = scan(media);
        List<File> l = s.find(c, false);
        String what = c.kind == FileCmd.PHOTO ? "תמונות" : c.kind == FileCmd.VIDEO ? "סרטונים" : c.kind == FileCmd.DOC ? "מסמכים" : "קבצים";
        // "קובץ ההגדרות של ozer": אין קובץ בשם הזה, אבל יש תיקייה בשם הזה
        if (l.isEmpty() && c.words.size() > 1 && c.folder == null && !media && c.from == 0 && !c.big && !c.recent) {
            List<File> d = scan(false).folder(c.words.get(c.words.size() - 1));
            if (d.size() == 1) {
                Reply r = folder(d.get(0));
                if (!r.error) r.text = head = "לא מצאתי קובץ בשם הזה, אבל יש תיקייה בשם הזה:\n" + r.text;
                return r;
            }
        }
        if (l.isEmpty()) {
            String no = "לא מצאתי " + what + " כאלה.";
            if (c.place != null) no += " החיפוש לפי מקום מוצא רק תמונות שהמצלמה שמרה בהן מיקום.";
            else if (seen != null && seen.error != null) no += " " + seen.error;
            else if (seen == null && media && !c.words.isEmpty()) no += " חיפשתי לפי שם הקובץ ושם התיקייה, כי אני לא מזהה מי או מה מצולם.";
            return as.fail(no);
        }
        String n = l.size() == 1 ? (c.kind == FileCmd.PHOTO ? "תמונה אחת" : "אחד") : l.size() + " " + what;
        if (c.big) {
            show(l, "הגדולים ביותר:");
            sizes = true;
            return page(0);
        }
        return show(l, c.recent ? "האחרונים:" : l.size() == 1 && c.kind != FileCmd.PHOTO ? "מצאתי אחד:" : "מצאתי " + n + (s.cutShort ? " ויותר" : "") + ":");
    }

    /** מציג רשימה ממוספרת וזוכר אותה. */
    Reply show(List<File> l, String text) {
        sizes = false;
        shown = new ArrayList<>(l);
        head = text;
        return page(0);
    }

    private Reply page(int at) {
        from = at;
        shownAt = System.currentTimeMillis();
        Reply r = new Reply(at == 0 ? head : "המשך:");
        r.title = TITLE;
        r.speech = r.text.replace('›', ',');
        for (int i = at; i < shown.size() && i < at + ROWS; i++) {
            File f = shown.get(i);
            if (f.isDirectory()) r.choices.add(new Action(Action.Kind.ASK, row(i), "הצג את התיקייה " + key(f)));
            else r.choices.add(new Action(Action.Kind.VIEW, row(i), f.getAbsolutePath()));
        }
        if (at + ROWS < shown.size()) r.act(Action.Kind.ASK, "עוד", "עוד קבצים");
        if (cwd != null && !roots().contains(cwd) && !shown.isEmpty() && cwd.equals(shown.get(0).getParentFile())) r.act(Action.Kind.ASK, "לתיקייה שמעל", "לתיקייה שמעל");
        return r;
    }

    /** הגודל מוצג רק כשביקשו לפי גודל ("הקבצים הכי גדולים"). */
    private boolean sizes;

    private static final String RTL = "\u200F";

    private String row(int i) {
        File f = shown.get(i);
        // הסימן שאחרי השם: בלעדיו "חוזה.pdf · 31.12.26" הוצג כשהסיומת והתאריך מעורבבים
        return (i + 1) + ". " + RTL + name(f) + RTL + (f.isDirectory() ? "  ·  תיקייה" : (sizes ? "  ·  " + Downloads.sizes(Tally.size(f.length())) : "") + "  ·  " + FileScan.when(f.lastModified()));
    }

    /** שם לתיקייה שאפשר לומר ולהדפיס בבקשה, ושמצביע רק עליה. */
    private String key(File f) {
        String key = f.getName();
        File same = named.get(key);
        if (same != null && !same.equals(f)) key = key + " שב" + name(f.getParentFile());
        named.put(key, f);
        return key;
    }

    private String name(File f) {
        List<File> r = roots();
        return r.contains(f) ? FileJobs.access(ctx).name(f) : f.getName().equalsIgnoreCase("Download") ? "הורדות" : f.getName();
    }

    private static final String[][] SAY = {{FileCmd.CARD, "כרטיס הזיכרון"}, {FileCmd.PHONE, "זיכרון הטלפון"}, {FileCmd.DOWNLOAD, "הורדות"}, {FileCmd.DOCUMENTS, "מסמכים"},
            {FileCmd.CAMERA, "מצלמה"}, {FileCmd.PICTURES, "תמונות"}, {FileCmd.SCREENS, "צילומי מסך"}, {FileCmd.MUSIC, "מוזיקה"}, {FileCmd.MOVIES, "סרטונים"},
            {FileCmd.WHATSAPP, "וואטסאפ"}, {FileCmd.RECORDS, "הקלטות"}};

    static String say(String key) {
        for (String[] s : SAY) if (s[0].equals(key)) return s[1];
        return key;
    }

    private Reply open(FileCmd c) {
        List<File> l = picked(c);
        if (l == null) return lost();
        File f = l.get(0);
        if (f.isDirectory()) return folder(f);
        Reply r = new Reply("פותח את " + f.getName());
        r.speech = "פותח";
        return r.act(Action.Kind.VIEW, null, f.getAbsolutePath());
    }

    // ---------- על מה הפעולה ----------

    /** מה שנבחר מהרשימה שמוצגת. null = אין רשימה, או שאין בה מספר כזה. */
    private List<File> picked(FileCmd c) {
        if (!fresh()) return null;
        List<File> out = new ArrayList<>();
        for (int i : c.pick) {
            int k = i == FileCmd.LAST ? shown.size() - 1 : i == FileCmd.THIS ? (shown.size() == 1 ? 0 : -1) : i;
            if (k < 0 || k >= shown.size()) return null;
            if (!out.contains(shown.get(k))) out.add(shown.get(k));
        }
        return out.isEmpty() ? null : out;
    }

    private Reply lost() {
        return as.fail(fresh() ? "ברשימה יש " + shown.size() + ". אמור למשל \"את הקובץ השני\"." : "לאיזה קובץ הכוונה? אפשר לומר את השם שלו, או להציג תיקייה ואז לומר את המספר.");
    }

    /** הקבצים של הפעולה אל out, או תשובה: לא נמצא, או שאלה איזה מהם. verb = "מחק", tail = " לכרטיס". */
    private Reply target(FileCmd c, String verb, String tail, List<File> out) {
        skipped = null;
        // "הקבצים טיול חנוכה": קודם קבצים שבשמם כל המילים, ורק אחר כך כמה שמות
        if (c.names.size() > 1 || c.names.size() == 1 && scan(c.kind == FileCmd.PHOTO || c.kind == FileCmd.VIDEO).find(c, true).isEmpty()) return several(c, out);
        if (!c.pick.isEmpty()) {
            List<File> l = picked(c);
            if (l == null) return lost();
            out.addAll(l);
            return null;
        }
        if (c.kind == FileCmd.FOLDER) {
            if (c.folder == null) return lost();
            List<File> l = new ArrayList<>();
            for (File f : scan(false).folder(c.folder)) if (!roots().contains(f)) l.add(f);
            if (l.isEmpty()) return as.fail("לא מצאתי תיקייה בשם \"" + say(c.folder) + "\".");
            if (l.size() > 1) return which(l, "איזו תיקייה?", verb, tail);
            out.addAll(l);
            return null;
        }
        if (!c.narrowed()) {
            if (!c.all) return lost();
            if (!fresh()) return as.fail("אילו? אפשר לומר למשל \"מהיום\", \"מתיקיית הורדות\", או להציג רשימה ואז לומר \"את כולם\".");
            // "העתק מסמכים לכרטיס" כשמוצגים סרטונים: לא הם
            for (File f : shown) if (c.kind == FileCmd.FILE || FileScan.types(c.kind).contains(FileFinder.extOf(f.getName()))) out.add(f);
            if (out.isEmpty()) return as.fail("אילו? ברשימה שמוצגת אין כאלה. אפשר לומר למשל \"מהיום\" או \"מתיקיית הורדות\".");
            return null;
        }
        if (c.folder != null && scan(false).folder(c.folder).isEmpty()) return as.fail("לא מצאתי תיקייה בשם \"" + say(c.folder) + "\".");
        FileScan s = scan(c.kind == FileCmd.PHOTO || c.kind == FileCmd.VIDEO);
        List<File> l = s.find(c, true);
        if (l.isEmpty()) return as.fail(c.words.isEmpty() ? "לא מצאתי קבצים כאלה." : "לא מצאתי קובץ בשם \"" + AssistantBase.join(c.words, " ") + "\".");
        if (c.plural && s.cutShort) return as.fail("יש יותר מדי קבצים לפעולה אחת. אפשר לומר תיקייה או תאריך.");
        if (!c.plural && l.size() > 1) {
            String q = AssistantBase.join(c.words, " ");
            if (!(FileFinder.norm(FileFinder.base(l.get(0).getName())).equals(q) && !FileFinder.norm(FileFinder.base(l.get(1).getName())).equals(q)))
                return which(l.size() > ROWS ? l.subList(0, ROWS) : l, "מצאתי " + l.size() + ". איזה מהם?", verb, tail);
            l = l.subList(0, 1);
        }
        out.addAll(l);
        return null;
    }

    /** מה שלא נכלל בפעולה על כמה שמות, לשורה שמתחת לשאלה. null = הכול נמצא. */
    private String skipped;

    /** "את הקבצים חוזה, תקציב ורשימת קניות": מעבר אחד על הטלפון, ואז כל שם לבדו. שם שמתאים לכמה קבצים לא נכלל, ואומרים זאת. */
    private Reply several(FileCmd c, List<File> out) {
        if (c.folder != null && scan(false).folder(c.folder).isEmpty()) return as.fail("לא מצאתי תיקייה בשם \"" + say(c.folder) + "\".");
        FileCmd every = new FileCmd();
        every.kind = c.kind;
        every.folder = c.folder;
        every.exts.addAll(c.exts);
        FileScan s = new FileScan(roots(), null, 20000);
        final List<File> all = s.find(every, true);
        List<String> missing = new ArrayList<>(), many = new ArrayList<>();
        for (String n : FileCmd.pieces(c.names, new FileCmd.Match() {
            @Override public int count(String name) { return byName(all, name).size(); }
        }, missing)) {
            List<File> l = byName(all, n);
            if (l.size() > 1) many.add("\"" + n + "\" (" + l.size() + ")");
            else if (!out.contains(l.get(0))) out.add(l.get(0));
        }
        StringBuilder b = new StringBuilder();
        if (!missing.isEmpty()) b.append("לא מצאתי: ").append(AssistantBase.join(missing, ", ")).append(".");
        if (!many.isEmpty()) b.append(b.length() > 0 ? "\n" : "").append("יש כמה קבצים בשם ").append(AssistantBase.join(many, ", ")).append(", ולכן הם לא נכללו. אפשר לבקש אותם אחר כך.");
        if (out.isEmpty()) return as.fail(many.isEmpty() ? "לא מצאתי אף אחד מהקבצים האלה." : b.toString());
        if (b.length() > 0) skipped = b.toString();
        return null;
    }

    /** הקבצים בשם הזה: השם המדויק קודם; אחרת כל שם שיש בו כל המילים. */
    static List<File> byName(List<File> all, String name) {
        List<String> w = new ArrayList<>();
        for (String x : FileFinder.norm(name).split("\\s+")) if (x.length() > 0) w.add(x);
        List<File> exact = new ArrayList<>(), some = new ArrayList<>();
        if (w.isEmpty()) return some;
        FileFinder.Req q = new FileFinder.Req(w, java.util.Collections.<String>emptySet(), false);
        String plain = AssistantBase.join(w, " ");
        for (File f : all) {
            String n = " " + FileFinder.norm(FileFinder.base(f.getName())).replaceAll("\\s+", " ") + " ";
            if (n.trim().equals(plain) || FileFinder.norm(f.getName()).equals(plain)) exact.add(f);
            else if (FileFinder.matches(f.getName(), q) > 1 + w.size()) some.add(f);
        }
        return exact.isEmpty() ? some : exact;
    }

    /** רשימה שבה לחיצה על שורה (או "השני") היא הבקשה המלאה על הקובץ הזה. */
    private Reply which(List<File> l, String ask, String verb, String tail) {
        show(l, ask);
        Reply r = new Reply(ask);
        r.title = TITLE;
        for (int i = 0; i < l.size(); i++) r.choices.add(new Action(Action.Kind.ASK, row(i), verb + " מספר " + (i + 1) + tail));
        return r;
    }

    // ---------- אישור ----------

    private interface Go {
        Reply run();
    }

    private Reply ask(String question, List<File> l, String yes, String note, final Go go) {
        StringBuilder b = new StringBuilder(l == null ? Downloads.sizes(question) : question);
        if (l != null) for (int i = 0; i < l.size() && i < 8; i++) b.append("\n• ").append(name(l.get(i)));
        if (l != null && l.size() > 8) b.append("\nועוד ").append(l.size() - 8);
        if (note != null) b.append("\n").append(note);
        Reply r = new Reply(b.toString());
        r.title = TITLE;
        r.speech = question.replace('›', ',');
        as.pendingLater = new AssistantBase.Later() {
            @Override public Reply run() { return go.run(); }
        };
        return r.act(Action.Kind.CONFIRM, yes, null).act(Action.Kind.CANCEL, "לא", null);
    }

    /** "3 קבצים"; לקובץ אחד - השם שלו. */
    private String amount(List<File> l) {
        String words = l.size() + " פריטים";
        try {
            words = Tally.of(l, new Job()).words();
        } catch (FileError ignored) {
        }
        return (l.size() == 1 ? (l.get(0).isDirectory() ? "את התיקייה \"" : "את \"") + l.get(0).getName() + "\"" + (l.get(0).isDirectory() ? ", " + words.replaceFirst("^תיקייה אחת (?:עם )?", "") : "") : words);
    }

    // ---------- הפעולות ----------

    private Reply delete(FileCmd c) {
        final List<File> l = new ArrayList<>();
        Reply r = target(c, "מחק את", "", l);
        if (r != null) return r;
        return ask("למחוק " + amount(l) + "?", l.size() == 1 ? null : l, "כן, למחוק", (skipped == null ? "" : skipped + "\n") + "אפשר יהיה להחזיר מסל המחזור במשך 30 יום.", new Go() {
            @Override public Reply run() {
                return FileJobs.run(ctx, "מוחק", new FileJobs.Work() {
                    @Override public Ops.Result run(Ops o, Job j) { return o.delete(l, j); }
                }, result("נמחק", "נמחקו", null));
            }
        });
    }

    private Reply carry(final FileCmd c) {
        final boolean move = c.op == FileCmd.Op.MOVE;
        final String verb = move ? "העבר את" : "העתק את";
        if (c.dest == null) {
            Reply r = new Reply("לאן " + (move ? "להעביר" : "להעתיק") + "?");
            r.title = TITLE;
            for (String k : new String[]{FileCmd.CARD, FileCmd.PHONE, FileCmd.DOWNLOAD, FileCmd.DOCUMENTS, FileCmd.PICTURES}) {
                if (k.equals(FileCmd.CARD) && roots().size() < 2) continue;
                r.choices.add(new Action(Action.Kind.ASK, say(k), (move ? "העבר " : "העתק ") + c.what + to(k)));
            }
            return r;
        }
        final List<File> l = new ArrayList<>();
        Reply r = target(c, verb, to(c.dest), l);
        if (r != null) return r;
        File dir = named.get(c.dest);
        boolean fresh = false;
        if (dir == null || !dir.isDirectory()) {
            List<File> d = scan(false).folder(c.dest);
            d.removeAll(l);
            if (d.size() > 1) {
                Reply w = new Reply("יש כמה תיקיות כאלה. לאיזו?");
                w.title = TITLE;
                for (File f : d) w.choices.add(new Action(Action.Kind.ASK, FileJobs.access(ctx).place(f), (move ? "העבר " : "העתק ") + c.what + " לתיקיית " + key(f)));
                return w;
            }
            if (d.isEmpty()) {
                if (c.dest.equals(FileCmd.CARD)) return as.fail("לא מצאתי כרטיס זיכרון במכשיר.");
                if (!Paths.validName(c.dest) && !c.dest.startsWith("@")) return as.fail(new FileError(FileError.Code.BAD_NAME, null).say());
                fresh = true;
                dir = new File(roots().get(0), c.dest.startsWith("@") ? FileScan.known(c.dest) : c.dest);
            } else dir = d.get(0);
        }
        final File into = dir;
        final Go go = new Go() {
            @Override public Reply run() {
                return FileJobs.run(ctx, move ? "מעביר" : "מעתיק", new FileJobs.Work() {
                    @Override public Ops.Result run(Ops o, Job j) { return move ? o.move(l, into, j) : o.copy(l, into, j); }
                }, move ? result("הועבר", "הועברו", into) : result("הועתק", "הועתקו", into));
            }
        };
        // העתקה של קובץ אחד לתיקייה שקיימת לא דורסת כלום ואפשר לבטל אותה: בלי שאלה
        if (!move && l.size() == 1 && !fresh && skipped == null && !l.get(0).isDirectory()) return go.run();
        String where = FileJobs.access(ctx).place(into);
        return ask((move ? "להעביר " : "להעתיק ") + amount(l) + " אל " + (fresh ? "תיקייה חדשה, " : "") + where + "?", l.size() == 1 ? null : l, move ? "כן, להעביר" : "כן, להעתיק", skipped, go);
    }

    private static String to(String dest) {
        return dest.startsWith("@") ? " ל" + say(dest) : " לתיקיית " + dest;
    }

    private Reply rename(final FileCmd c) {
        final List<File> l = new ArrayList<>();
        Reply r = target(c, "שנה את השם של", c.name == null ? "" : " ל" + c.name, l);
        if (r != null) return r;
        if (l.size() != 1) return as.fail("אפשר לשנות שם לקובץ אחד בכל פעם.");
        final File f = l.get(0);
        if (c.name == null) {
            as.pendingAnswer = new AssistantBase.Answer() {
                @Override public Reply run(String said) {
                    String n = said.replaceAll("[.?!,]+$", "").replaceFirst("^(?:לשם |בשם |השם (?:הוא|יהיה) )", "").trim();
                    return n.isEmpty() || n.split("\\s+").length > 8 ? null : rename(f, n);
                }
            };
            as.answerAt = System.currentTimeMillis();
            Reply q = new Reply("לאיזה שם לשנות את \"" + f.getName() + "\"?");
            q.title = TITLE;
            q.speech = "לאיזה שם?";
            return q.act(Action.Kind.ASK, "ביטול", "ביטול");
        }
        return rename(f, c.name);
    }

    private Reply rename(final File f, String to) {
        String ext = f.isDirectory() ? "" : FileFinder.extOf(f.getName());
        final String name = to.toLowerCase(java.util.Locale.ROOT).endsWith("." + ext) || ext.isEmpty() ? to : to + "." + f.getName().substring(f.getName().length() - ext.length());
        if (!Paths.validName(name)) return as.fail(new FileError(FileError.Code.BAD_NAME, null).say());
        return ask("לשנות את השם של \"" + f.getName() + "\" ל-\"" + name + "\"?", null, "כן, לשנות", null, new Go() {
            @Override public Reply run() {
                return FileJobs.run(ctx, "משנה שם", new FileJobs.Work() {
                    @Override public Ops.Result run(Ops o, Job j) { return o.rename(f, name); }
                }, result("השם שונה", "השם שונה", null));
            }
        });
    }

    private Reply mkdir(FileCmd c) {
        List<File> in = c.dest == null ? java.util.Collections.singletonList(cwd != null && fresh() ? cwd : roots().get(0)) : scan(false).folder(c.dest);
        if (in.isEmpty()) return as.fail("לא מצאתי את המקום \"" + say(c.dest) + "\".");
        if (!Paths.validName(c.name)) return as.fail(new FileError(FileError.Code.BAD_NAME, null).say());
        final File d = in.get(0);
        final String n = c.name;
        return FileJobs.run(ctx, "יוצר תיקייה", new FileJobs.Work() {
            @Override public Ops.Result run(Ops o, Job j) { return o.newFolder(d, n); }
        }, result("התיקייה נוצרה", "התיקייה נוצרה", d));
    }

    /** התשובה אחרי פעולה: כמה הצליחו, מה לא ולמה, וכפתור ביטול. */
    private FileJobs.Then result(final String one, final String many, final File into) {
        return new FileJobs.Then() {
            @Override public Reply done(Ops.Result x) {
                StringBuilder b = new StringBuilder();
                if (x.done > 0) {
                    actedAt = System.currentTimeMillis();
                    boolean named = one.startsWith("השם") || one.startsWith("התיקייה");
                    b.append(named ? one + (x.now.isEmpty() ? "" : ": " + x.now.get(0).getName()) : x.done == 1 ? one + (x.now.size() == 1 ? ": " + x.now.get(0).getName() : x.gone.size() == 1 ? ": " + x.gone.get(0).getName() : " פריט אחד") : many + " " + x.done + " פריטים");
                    if (into != null) b.append("\n").append(named ? "ב: " : "אל ").append(FileJobs.access(ctx).place(into));
                    b.append(".");
                    shown = new ArrayList<>(x.now);
                    shownAt = System.currentTimeMillis();
                    from = 0;
                }
                if (x.skipped > 0) b.append(b.length() > 0 ? "\n" : "").append("דולגו: ").append(x.skipped).append(".");
                if (x.cancelled) b.append(b.length() > 0 ? "\n" : "").append("הפעולה נעצרה.");
                if (!x.errors.isEmpty()) b.append(b.length() > 0 ? "\nלא הצליחו: " + x.errors.size() + ". " : "").append(FileJobs.errors(x.errors));
                Reply r = new Reply(b.length() == 0 ? "אין מה לעשות." : b.toString());
                r.title = TITLE;
                r.speech = r.text.replace('›', ',');
                r.error = x.done == 0 && !x.errors.isEmpty();
                r.sure = true;
                help(r, x);
                if (x.done > 0) r.act(Action.Kind.ASK, "בטל", "בטל את הפעולה האחרונה");
                return r;
            }
        };
    }

    /** כפתור לצעד שחסר: אישור לכרטיס, הגדרת root, או הרשאת קבצים. */
    private void help(Reply r, Ops.Result x) {
        for (FileError e : x.errors) {
            if (e.code == FileError.Code.NEED_CARD) {
                File root = Paths.root(FileJobs.access(ctx), e.file == null ? roots().get(roots().size() - 1) : e.file);
                r.act(Action.Kind.INTENT, "אישור לכרטיס", AssistantBase.uri(CardActivity.intent(ctx, root)));
            } else if (e.code == FileError.Code.NEED_ROOT || e.code == FileError.Code.ROOT_REFUSED) {
                r.text += "\nההגדרה: " + SettingsTopics.path(SettingsTopics.PHONE) + ", בחלק של הקבצים.";
            } else if (e.code == FileError.Code.NEED_ACCESS && Files.needAllFiles()) {
                r.act(Action.Kind.INTENT, "אישור גישה לקבצים", AssistantBase.uri(Files.allFilesIntent(ctx)));
            } else continue;
            return;
        }
    }

    // ---------- ביטול וסל ----------

    /** said: מה ביקשו לבטל. אם הפעולה האחרונה היא מסוג אחר - שואלים קודם. */
    private Reply undo(String said) {
        final Undo.Entry e = FileJobs.ops(ctx).undoLog().last();
        if (e == null) return as.fail("אין פעולה על קבצים שאפשר לבטל.");
        Ops.Type want = said.matches(".*(?:מחיקה|מחקתי|מחקת|נמחק).*") ? Ops.Type.DELETE : said.contains("העתק") ? Ops.Type.COPY : said.contains("העבר") ? Ops.Type.MOVE
                : said.contains("שם") ? Ops.Type.RENAME : e.type;
        final Go go = new Go() {
            @Override public Reply run() {
                return FileJobs.run(ctx, "מבטל", new FileJobs.Work() {
                    @Override public Ops.Result run(Ops o, Job j) { return o.undo(j); }
                }, new FileJobs.Then() {
                    @Override public Reply done(Ops.Result x) {
                        actedAt = 0;
                        if (x == null) return as.fail("אין פעולה על קבצים שאפשר לבטל.");
                        shown = new ArrayList<>(x.now);
                        shownAt = System.currentTimeMillis();
                        from = 0;
                        Reply r = new Reply((x.done > 0 ? "בוטל: " + e.title + "." : "") + (x.errors.isEmpty() ? "" : (x.done > 0 ? "\n" : "") + FileJobs.errors(x.errors)));
                        r.error = x.done == 0;
                        help(r, x);
                        return r;
                    }
                });
            }
        };
        boolean old = System.currentTimeMillis() - e.time > 24 * 3600 * 1000L;
        return want == e.type && !old ? go.run() : ask("הפעולה האחרונה היא " + e.title + ", " + AssistantBase.ago(e.time) + ". לבטל אותה?", null, "כן, לבטל", null, go);
    }

    private List<Trash.Item> bin = new ArrayList<>();

    private Reply trash() {
        bin = FileJobs.ops(ctx).trash.list();
        if (bin.isEmpty()) {
            Reply r = new Reply("סל המחזור ריק.");
            r.title = TITLE;
            return r;
        }
        long sum = 0;
        for (Trash.Item i : bin) sum += i.bytes;
        Reply r = new Reply("בסל המחזור " + (bin.size() == 1 ? "פריט אחד" : bin.size() + " פריטים") + " (" + Tally.size(sum) + "). בחירה מחזירה את הפריט למקומו.");
        r.speech = r.text;
        r.text = Downloads.sizes(r.text);
        r.title = TITLE;
        for (int i = 0; i < bin.size() && i < ROWS; i++) {
            Trash.Item t = bin.get(i);
            r.choices.add(new Action(Action.Kind.ASK, (i + 1) + ". " + t.name + "  ·  נמחק " + AssistantBase.ago(t.time), "החזר את מספר " + (i + 1) + " מהסל"));
        }
        return r.act(Action.Kind.ASK, "רוקן את הסל", "רוקן את סל המחזור");
    }

    private Reply restore(FileCmd c) {
        List<Trash.Item> l = bin.isEmpty() || c.pick.isEmpty() ? FileJobs.ops(ctx).trash.list() : bin;
        final List<Trash.Item> out = new ArrayList<>();
        if (c.all && !c.narrowed()) {
            for (Trash.Item i : l) if (c.kind == FileCmd.FILE || !i.dir && FileScan.types(c.kind).contains(FileFinder.extOf(i.name))) out.add(i);
        }
        for (int i : c.pick) {
            int k = i == FileCmd.LAST ? l.size() - 1 : i;
            if (k >= 0 && k < l.size()) out.add(l.get(k));
        }
        if (!c.words.isEmpty()) {
            FileFinder.Req q = new FileFinder.Req(c.words, c.exts, false);
            for (Trash.Item i : l) if (FileFinder.matches(i.name, q) > 0) out.add(i);
        }
        if (out.isEmpty()) return as.fail("לא מצאתי את זה בסל המחזור.");
        if (out.size() > 1 && !c.all && c.pick.isEmpty()) return trash();
        return FileJobs.run(ctx, "מחזיר מהסל", new FileJobs.Work() {
            @Override public Ops.Result run(Ops o, Job j) {
                Ops.Result r = new Ops.Result();
                for (Trash.Item i : out) {
                    try {
                        r.now.add(o.trash.restore(i, j));
                        r.done++;
                    } catch (Throwable e) {
                        r.errors.add(FileError.of(e, i.from));
                    }
                }
                return r;
            }
        }, new FileJobs.Then() {
            @Override public Reply done(Ops.Result x) {
                bin = new ArrayList<>();
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < x.now.size() && i < 5; i++) b.append(i > 0 ? "\n" : "הוחזר: ").append(FileJobs.access(ctx).place(x.now.get(i)));
                if (!x.errors.isEmpty()) b.append(b.length() > 0 ? "\n" : "").append(FileJobs.errors(x.errors));
                Reply r = new Reply(b.toString());
                r.speech = x.done > 0 ? "הוחזר" : r.text;
                r.error = x.done == 0;
                if (x.done > 0) {
                    shown = new ArrayList<>(x.now);
                    shownAt = System.currentTimeMillis();
                    from = 0;
                }
                help(r, x);
                return r;
            }
        });
    }

    private Reply empty() {
        List<Trash.Item> l = FileJobs.ops(ctx).trash.list();
        if (l.isEmpty()) return new Reply("סל המחזור כבר ריק.");
        long sum = 0;
        for (Trash.Item i : l) sum += i.bytes;
        return ask("לרוקן את סל המחזור? " + (l.size() == 1 ? "פריט אחד יימחק" : l.size() + " פריטים יימחקו") + " לגמרי (" + Tally.size(sum) + "), ואי אפשר יהיה להחזיר.", null, "כן, לרוקן", null, new Go() {
            @Override public Reply run() {
                return FileJobs.run(ctx, "מרוקן את הסל", new FileJobs.Work() {
                    @Override public Ops.Result run(Ops o, Job j) {
                        Ops.Result r = new Ops.Result();
                        try {
                            r.done = o.trash.empty(j);
                        } catch (Throwable e) {
                            r.errors.add(FileError.of(e, null));
                        }
                        return r;
                    }
                }, new FileJobs.Then() {
                    @Override public Reply done(Ops.Result x) {
                        bin = new ArrayList<>();
                        return x.errors.isEmpty() ? new Reply("סל המחזור רוקן.") : as.fail(FileJobs.errors(x.errors));
                    }
                });
            }
        });
    }

    // ---------- בתוך מסמכים ----------

    /** חיפוש שמחכה לסוף קריאת המסמכים. */
    private volatile FileCmd waiting;
    private volatile long readAt;

    private Reply inside(FileCmd c) {
        if (c.text == null) return as.fail("מה לחפש במסמכים? אפשר לומר למשל \"באיזה מסמך כתוב הסכם שכירות\".");
        if (!Prefs.docSearch(ctx)) {
            Prefs.setDocSearch(ctx, true);
            DocService.daily(ctx);
            waiting = c;
            DocService.start(ctx, false);
            Reply r = new Reply("זו הפעם הראשונה, אז אני קורא עכשיו את המסמכים שבטלפון ובכרטיס. כשאסיים אכתוב כאן מה מצאתי.");
            r.title = TITLE;
            return r;
        }
        Reply r = hits(c);
        boolean stale = System.currentTimeMillis() - readAt > 10 * 60 * 1000L;
        if (stale && r == null) {
            waiting = c;
            DocService.start(ctx, false);
            r = new Reply("בודק אם נוספו מסמכים. כשאסיים אכתוב כאן מה מצאתי.");
            r.title = TITLE;
            return r;
        }
        if (stale) DocService.start(ctx, false);
        return r != null ? r : none(c, null);
    }

    /** התוצאות, עם המשפט שבו נמצאו המילים. null = אין. */
    private Reply hits(FileCmd c) {
        DocIndex x = new DocIndex(ctx);
        List<File> l = new ArrayList<>();
        try {
            for (DocIndex.Hit h : x.search(c.text, null, c.exts.isEmpty() ? 60 : 300)) {
                if (!FileScan.own(h.file) && (c.exts.isEmpty() || c.exts.contains(FileFinder.extOf(h.file.getName()))) && l.size() < 60) l.add(h.file);
            }
        } catch (Throwable t) {
            Files.log("חיפוש במסמכים: " + t);
        } finally {
            x.close();
        }
        if (l.isEmpty()) return null;
        Reply r = show(l, l.size() == 1 ? "כתוב במסמך אחד:" : "כתוב ב-" + l.size() + " מסמכים:");
        long until = System.currentTimeMillis() + 6000;
        for (int i = 0; i < r.choices.size() && i < 6 && System.currentTimeMillis() < until; i++) {
            File f = l.get(i);
            if (f.length() > 4L << 20) continue;
            int[] at = new int[2];
            String s = null;
            try {
                PdfBoxText.connect(ctx);
                s = DocIndex.snippet(f, c.text, at, new Job());
            } catch (Throwable ignored) {
            }
            if (s == null) continue;
            String head = r.choices.get(i).label + "\n";
            Action a = new Action(Action.Kind.VIEW, head + s, f.getAbsolutePath());
            a.mark = c.text;
            a.markFrom = head.length();
            r.choices.set(i, a);
        }
        return r;
    }

    private Reply none(FileCmd c, String fail) {
        DocIndex.Stats s = null;
        DocIndex x = new DocIndex(ctx);
        try {
            s = x.stats();
        } catch (Throwable ignored) {
        } finally {
            x.close();
        }
        StringBuilder b = new StringBuilder("לא מצאתי מסמך שכתוב בו \"" + c.text + "\".");
        if (s != null) {
            b.append(" בדקתי ").append(s.ready == 1 ? "מסמך אחד" : s.ready + " מסמכים").append(".");
            if (s.scanned > 0) b.append("\n").append(s.scanned == 1 ? "PDF אחד הוא סרוק, ואי אפשר לחפש בו כאן." : s.scanned + " קובצי PDF סרוקים, ואי אפשר לחפש בהם כאן.");
            if (s.waiting > 0) b.append("\n").append(s.waiting == 1 ? "קובץ גדול אחד ייקרא" : s.waiting + " קבצים גדולים ייקראו").append(" כשהטלפון יהיה בטעינה.");
        }
        if (fail != null) b.append("\nהקריאה נעצרה באמצע, וחלק מהמסמכים לא נבדקו.");
        return as.fail(b.toString());
    }

    /** קריאת המסמכים הסתיימה (DocService.Read, בתהליכון הראשי). */
    static void read(Context c, final String fail) {
        final Core core = Core.peek();
        if (core == null) return;
        final FilesTalk me = core.assistant.files;
        me.readAt = System.currentTimeMillis();
        final FileCmd q = me.waiting;
        me.waiting = null;
        if (q == null) return;
        new Thread(new Runnable() {
            @Override public void run() {
                Reply r = me.hits(q);
                if (r == null) r = me.none(q, fail);
                r.title = TITLE;
                core.deliver(r);
            }
        }, "docs-hits").start();
    }

    // ---------- זמן ומקום של תמונות ----------

    /** מאגר המדיה של אנדרואיד נקרא פעם אחת לבקשה; המקום מאנדרואיד 10 - רק מהקובץ עצמו. */
    private static final class Album implements FileScan.Shots {
        private final Map<String, FileScan.Shot> all = new HashMap<>();

        @SuppressWarnings("deprecation")
        Album(Context c) {
            boolean geo = Build.VERSION.SDK_INT < 29;
            for (int k = 0; k < 2; k++) {
                Cursor q = null;
                try {
                    String[] cols = geo ? new String[]{MediaStore.MediaColumns.DATA, "datetaken", "latitude", "longitude"} : new String[]{MediaStore.MediaColumns.DATA, "datetaken"};
                    q = c.getContentResolver().query(k == 0 ? MediaStore.Images.Media.EXTERNAL_CONTENT_URI : MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cols, null, null, null);
                    while (q != null && q.moveToNext()) {
                        String p = q.getString(0);
                        if (p != null) all.put(p, new FileScan.Shot(q.getLong(1), geo ? q.getDouble(2) : 0, geo ? q.getDouble(3) : 0));
                    }
                } catch (Throwable t) {
                    Files.log("מאגר התמונות: " + t);
                } finally {
                    if (q != null) q.close();
                }
            }
        }

        /** מה שחסר במאגר (קובץ שהועתק ולא נסרק) נקרא מהתמונה עצמה. */
        @Override public FileScan.Shot of(File f, boolean place) {
            FileScan.Shot s = all.get(f.getAbsolutePath());
            if (s == null) s = all.get(FileScan.canon(f));
            boolean timed = s != null && s.time > 0;
            if (timed && (!place || s.located()) || !f.getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.jpe?g")) return s;
            try {
                ExifInterface x = new ExifInterface(f.getAbsolutePath());
                float[] at = new float[2];
                boolean where = x.getLatLong(at);
                String d = x.getAttribute(ExifInterface.TAG_DATETIME);
                long time = timed ? s.time : 0;
                if (!timed && d != null) {
                    java.util.Date t = new java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", java.util.Locale.US).parse(d, new java.text.ParsePosition(0));
                    if (t != null) time = t.getTime();
                }
                s = new FileScan.Shot(time, where ? at[0] : 0, where ? at[1] : 0);
                all.put(f.getAbsolutePath(), s);
            } catch (Throwable ignored) {
            }
            return s;
        }
    }
}
