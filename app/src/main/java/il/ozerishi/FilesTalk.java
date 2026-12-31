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

    FilesTalk(Assistant as) {
        this.as = as;
        ctx = as.ctx;
    }

    private boolean fresh() {
        return !shown.isEmpty() && System.currentTimeMillis() - shownAt < KEEP;
    }

    private static final Pattern MORE = Pattern.compile("^(?:עוד|עוד קבצים|הבאים|הלאה|תמשיך|המשך)$");
    private static final Pattern UP = Pattern.compile("^(?:לתיקייה (?:הקודמת|שמעל)|תיקייה (?:אחת )?למעלה|חזור לתיקייה (?:הקודמת|שמעל))$");
    private static final Pattern OPENED = Pattern.compile("^(?:הצג|פתח)(?: את)? התיקייה (.+)$");

    /** null = לא בקשת קבצים. */
    Reply handle(String t, String raw) {
        boolean ours = as.lastReply != null && TITLE.equals(as.lastReply.title) && fresh();
        if (ours && from + ROWS < shown.size() && MORE.matcher(t).matches()) return page(from + ROWS);
        if (cwd != null && fresh() && UP.matcher(t).matches()) {
            File up = cwd.getParentFile();
            if (roots().contains(cwd) || up == null) return new Reply("זו התיקייה הראשית.");
            return folder(up);
        }
        Matcher m = OPENED.matcher(raw.trim());
        if (m.matches() && named.containsKey(m.group(1).trim())) return folder(named.get(m.group(1).trim()));
        FileCmd c = FileCmd.parse(t, fresh(), System.currentTimeMillis());
        if (c == null) return null;
        Files.log("קבצים: " + c.op);
        Reply perm = access(c, raw);
        if (perm != null) return perm;
        switch (c.op) {
            case FOLDER: return openFolder(c);
            case LIST: return list(c);
            default: return null;
        }
    }

    /** הרשאת קבצים, לפני הכול. */
    private Reply access(FileCmd c, String raw) {
        int sdk = Build.VERSION.SDK_INT;
        if (sdk >= 23 && sdk < 30) {
            boolean write = c.op != FileCmd.Op.FOLDER && c.op != FileCmd.Op.LIST && c.op != FileCmd.Op.INSIDE;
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
        return Files.storageRoots(ctx);
    }

    private FileScan scan(boolean photos) {
        return new FileScan(roots(), photos ? new Album(ctx) : null, 20000);
    }

    // ---------- הצגה ----------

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
        String what = Files.place(ctx, d);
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
        FileScan s = scan(media);
        List<File> l = s.find(c, false);
        String what = c.kind == FileCmd.PHOTO ? "תמונות" : c.kind == FileCmd.VIDEO ? "סרטונים" : c.kind == FileCmd.DOC ? "מסמכים" : "קבצים";
        if (l.isEmpty()) {
            String no = "לא מצאתי " + what + " כאלה.";
            if (c.place != null) no += " החיפוש לפי מקום מוצא רק תמונות שהמצלמה שמרה בהן מיקום.";
            else if (media && !c.words.isEmpty()) no += " חיפשתי לפי שם הקובץ ושם התיקייה, כי אני לא מזהה מי או מה מצולם.";
            return as.fail(no);
        }
        String n = l.size() == 1 ? (c.kind == FileCmd.PHOTO ? "תמונה אחת" : "אחד") : l.size() + " " + what;
        return show(l, (c.big ? "הגדולים ביותר:" : c.recent ? "האחרונים:" : l.size() == 1 && c.kind != FileCmd.PHOTO ? "מצאתי אחד:" : "מצאתי " + n + (s.cutShort ? " ויותר" : "") + ":"));
    }

    /** מציג רשימה ממוספרת וזוכר אותה. */
    Reply show(List<File> l, String text) {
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
            boolean dir = f.isDirectory();
            String label = (i + 1) + ". " + name(f) + (dir ? "  ·  תיקייה" : "  ·  " + FileScan.size(f.length()) + "  ·  " + FileScan.when(f.lastModified()));
            if (dir) {
                String key = f.getName();
                File same = named.get(key);
                if (same != null && !same.equals(f)) key = key + " שב" + name(f.getParentFile());
                named.put(key, f);
                r.choices.add(new Action(Action.Kind.ASK, label, "הצג את התיקייה " + key));
            } else r.choices.add(new Action(Action.Kind.VIEW, label, f.getAbsolutePath()));
        }
        if (at + ROWS < shown.size()) r.act(Action.Kind.ASK, "עוד", "עוד קבצים");
        if (cwd != null && !roots().contains(cwd) && !shown.isEmpty() && cwd.equals(shown.get(0).getParentFile())) r.act(Action.Kind.ASK, "לתיקייה שמעל", "לתיקייה שמעל");
        return r;
    }

    private String name(File f) {
        List<File> r = roots();
        int i = r.indexOf(f);
        return i == 0 ? "זיכרון הטלפון" : i > 0 ? "כרטיס זיכרון" : f.getName().equalsIgnoreCase("Download") ? "הורדות" : f.getName();
    }

    private static final String[][] SAY = {{FileCmd.CARD, "כרטיס הזיכרון"}, {FileCmd.PHONE, "זיכרון הטלפון"}, {FileCmd.DOWNLOAD, "הורדות"}, {FileCmd.DOCUMENTS, "מסמכים"},
            {FileCmd.CAMERA, "מצלמה"}, {FileCmd.PICTURES, "תמונות"}, {FileCmd.SCREENS, "צילומי מסך"}, {FileCmd.MUSIC, "מוזיקה"}, {FileCmd.MOVIES, "סרטונים"},
            {FileCmd.WHATSAPP, "וואטסאפ"}, {FileCmd.RECORDS, "הקלטות"}};

    static String say(String key) {
        for (String[] s : SAY) if (s[0].equals(key)) return s[1];
        return key;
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

        @Override public FileScan.Shot of(File f, boolean place) {
            FileScan.Shot s = all.get(f.getAbsolutePath());
            if (s == null) s = all.get(FileScan.canon(f));
            if (!place || s != null && s.located()) return s;
            try {
                float[] at = new float[2];
                if (new ExifInterface(f.getAbsolutePath()).getLatLong(at)) return new FileScan.Shot(s == null ? 0 : s.time, at[0], at[1]);
            } catch (Throwable ignored) {
            }
            return s;
        }
    }
}
