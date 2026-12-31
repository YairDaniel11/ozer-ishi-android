package il.ozerishi.files.engine;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;

import java.io.Closeable;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * חיפוש בתוך מסמכים. האינדקס שומר רק באילו מסמכים כל מילה מופיעה, ולא את הטקסט, ולכן הוא קטן.
 * update סורק מה השתנה; כדאי להריץ אותו בתהליך נפרד, ואז קובץ שמפיל אותו נרשם ולא נפתח שוב.
 * החיפוש אפשרי גם בזמן העדכון.
 */
public final class DocIndex implements Closeable {
    /** מצב של מסמך באינדקס */
    public static final int OK = 0, SCANNED = 1, LOCKED = 2, BROKEN = 3, WAITING = 4;
    private static final int VERSION = 1;
    /** מסמך ארוך יותר נקרא עד כאן, בערך 800 עמודים */
    private static final int MAX_TEXT = 1500000;

    public static final class Hit {
        public File file;
        public long size, time;
        /** כל המילים מופיעות ברצף, כמו שנאמרו */
        public boolean phrase;
    }

    public static final class Stats {
        public int ready, scanned, locked, broken, waiting;
    }

    private final Helper db;

    public DocIndex(Context c) {
        this(c, "docs-index.db");
    }

    public DocIndex(Context c, String name) {
        db = new Helper(c.getApplicationContext(), name);
    }

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context c, String name) {
            super(c, name, null, VERSION);
            setWriteAheadLoggingEnabled(true);
        }

        @Override public void onCreate(SQLiteDatabase d) {
            d.execSQL("CREATE TABLE docs (id INTEGER PRIMARY KEY AUTOINCREMENT, path TEXT NOT NULL UNIQUE, size INTEGER, time INTEGER, state INTEGER)");
            d.execSQL("CREATE TABLE dead (id INTEGER PRIMARY KEY)");
            // בלי תוכן: רק המילים. שורות לא נמחקות מכאן, ומסמך שהשתנה מקבל מספר חדש
            d.execSQL("CREATE VIRTUAL TABLE words USING fts4(content=\"\", t)");
        }

        @Override public void onUpgrade(SQLiteDatabase d, int a, int b) {
            d.execSQL("DROP TABLE IF EXISTS docs");
            d.execSQL("DROP TABLE IF EXISTS dead");
            d.execSQL("DROP TABLE IF EXISTS words");
            onCreate(d);
        }

        @Override public void onDowngrade(SQLiteDatabase d, int a, int b) { onUpgrade(d, a, b); }
    }

    // ---------- עדכון ----------

    /**
     * מביא את האינדקס למצב של האחסון. מסמכים קטנים קודם, כך שרובם מוכנים מהר.
     * big: קובץ גדול מזה (בתים) נשאר WAITING, 0 בלי הגבלה. job.files מתוך job.totalFiles הוא ההתקדמות.
     * אפשר לבטל בכל רגע ולהמשיך אחר כך מאותו מקום.
     */
    public void update(Storage storage, long big, Job job) throws FileError {
        SQLiteDatabase d = db.getWritableDatabase();
        // הפעם הקודמת נפלה באמצע הקובץ הזה: לא פותחים אותו שוב
        d.execSQL("UPDATE docs SET state=" + BROKEN + " WHERE state=-1");
        Map<String, long[]> old = new HashMap<>();
        Cursor c = d.rawQuery("SELECT path,size,time,state,id FROM docs", null);
        try {
            while (c.moveToNext()) old.put(c.getString(0), new long[]{c.getLong(1), c.getLong(2), c.getLong(3), c.getLong(4)});
        } finally {
            c.close();
        }
        List<File> found = new ArrayList<>();
        Set<String> absent = new HashSet<>();
        for (File r : storage.roots()) {
            if (r.list() == null) absent.add(r.getPath());
            else walk(r, found, job, 0);
        }
        List<File> todo = new ArrayList<>();
        for (File f : found) {
            String p = f.getPath();
            long[] o = old.remove(p);
            boolean same = o != null && o[0] == f.length() && o[1] == f.lastModified();
            if (!same || o[2] == WAITING && (big == 0 || o[0] <= big)) todo.add(f);
        }
        d.beginTransaction();
        try {
            for (Map.Entry<String, long[]> e : old.entrySet()) {
                // כרטיס שהוצא: המסמכים שלו נשארים באינדקס, ולא מוצגים עד שיחזור
                boolean out = false;
                for (String r : absent) out |= e.getKey().startsWith(r + "/");
                if (!out && Paths.root(storage, new File(e.getKey())) != null) kill(d, e.getKey(), e.getValue()[3]);
            }
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
        Collections.sort(todo, (a, b) -> Long.compare(weight(a), weight(b)));
        job.totalFiles = todo.size();
        for (File f : todo) {
            job.check();
            job.current = f.getName();
            one(d, f, big, job);
            job.files++;
            job.progress();
        }
        tidy(d);
    }

    /** PDF כבד בהרבה ממסמך אחר באותו גודל */
    private static long weight(File f) {
        return f.length() * (Paths.ext(f.getName()).equals("pdf") ? 4 : 1);
    }

    private static void walk(File dir, List<File> out, Job job, int depth) throws FileError {
        job.check();
        File[] l = depth > 60 ? null : dir.listFiles();
        if (l == null) return;
        for (File f : l) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth == 1 && dir.getName().equalsIgnoreCase("Android") && !n.equals("media")) continue;
                walk(f, out, job, depth + 1);
            } else if (DocText.supported(n)) {
                out.add(f);
            }
        }
    }

    private static void kill(SQLiteDatabase d, String path, long id) {
        d.execSQL("INSERT OR IGNORE INTO dead VALUES (" + id + ")");
        d.delete("docs", "path=?", new String[]{path});
    }

    private void one(SQLiteDatabase d, File f, long big, Job job) throws FileError {
        long size = f.length(), time = f.lastModified();
        long id;
        d.beginTransaction();
        try {
            Cursor c = d.rawQuery("SELECT id FROM docs WHERE path=?", new String[]{f.getPath()});
            try {
                if (c.moveToFirst()) kill(d, f.getPath(), c.getLong(0));
            } finally {
                c.close();
            }
            ContentValues v = new ContentValues();
            v.put("path", f.getPath());
            v.put("size", size);
            v.put("time", time);
            v.put("state", big > 0 && size > big ? WAITING : -1);
            id = d.insertOrThrow("docs", null, v);
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
        if (big > 0 && size > big) return;
        int state;
        String text = "";
        try {
            text = Heb.norm(DocText.read(f, MAX_TEXT, job));
            state = text.length() == 0 && Paths.ext(f.getName()).equals("pdf") ? SCANNED : OK;
        } catch (Throwable t) {
            FileError e = FileError.of(t, f);
            if (e.code == FileError.Code.CANCELLED) {
                // לא באשמת הקובץ: בפעם הבאה הוא ייקרא שוב
                d.execSQL("INSERT OR IGNORE INTO dead VALUES (" + id + ")");
                d.execSQL("DELETE FROM docs WHERE id=" + id);
                throw e;
            }
            state = e.code == FileError.Code.LOCKED ? LOCKED : BROKEN;
        }
        d.beginTransaction();
        try {
            if (text.length() > 0) d.execSQL("INSERT INTO words(docid, t) VALUES (?, ?)", new Object[]{id, text});
            d.execSQL("UPDATE docs SET state=" + state + " WHERE id=" + id);
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    /** כשרוב האינדקס הוא מסמכים שהשתנו או נמחקו, בונים אותו מחדש בפעם הבאה */
    private static void tidy(SQLiteDatabase d) {
        long dead = count(d, "SELECT COUNT(*) FROM dead"), live = count(d, "SELECT COUNT(*) FROM docs");
        if (dead < 200 || dead < live) return;
        d.beginTransaction();
        try {
            d.execSQL("DROP TABLE words");
            d.execSQL("DELETE FROM docs");
            d.execSQL("DELETE FROM dead");
            d.execSQL("CREATE VIRTUAL TABLE words USING fts4(content=\"\", t)");
            d.setTransactionSuccessful();
        } finally {
            d.endTransaction();
        }
    }

    private static long count(SQLiteDatabase d, String sql) {
        Cursor c = d.rawQuery(sql, null);
        try {
            return c.moveToFirst() ? c.getLong(0) : 0;
        } finally {
            c.close();
        }
    }

    public Stats stats() {
        Stats s = new Stats();
        Cursor c = db.getReadableDatabase().rawQuery("SELECT state, COUNT(*) FROM docs GROUP BY state", null);
        try {
            while (c.moveToNext()) {
                int n = c.getInt(1);
                switch (c.getInt(0)) {
                    case OK: s.ready = n; break;
                    case SCANNED: s.scanned = n; break;
                    case LOCKED: s.locked = n; break;
                    case WAITING: s.waiting = n; break;
                    default: s.broken += n;
                }
            }
        } finally {
            c.close();
        }
        return s;
    }

    /** מצב של מסמך אחד, או 1- כשהוא לא באינדקס. לתשובה "הקובץ סרוק, אי אפשר לחפש בו". */
    public int state(File f) {
        Cursor c = db.getReadableDatabase().rawQuery("SELECT state FROM docs WHERE path=?", new String[]{f.getPath()});
        try {
            return c.moveToFirst() ? c.getInt(0) : -1;
        } finally {
            c.close();
        }
    }

    // ---------- חיפוש ----------

    /**
     * המסמכים שבהם כל המילים מופיעות. קודם מי שהן מופיעות בו ברצף, ואחר כך החדש קודם.
     * מוצא גם מילים עם אותיות שימוש ("בהסכם"), ואם לא נמצא כלום, גם המשך של המילה ("שכירות" ל"שכירותו").
     * ext: סיומת בלבד (למשל "pdf"), או null.
     */
    public List<Hit> search(String text, String ext, int limit) {
        List<String> words = Heb.words(text);
        List<Hit> out = new ArrayList<>();
        if (words.isEmpty()) return out;
        SQLiteDatabase d = db.getReadableDatabase();
        Set<Long> seen = new HashSet<>();
        if (words.size() > 1) {
            StringBuilder rest = new StringBuilder();
            for (int i = 1; i < words.size(); i++) rest.append(' ').append(words.get(i));
            StringBuilder q = new StringBuilder();
            for (String f : Heb.forms(words.get(0))) q.append(q.length() > 0 ? " OR " : "").append('"').append(f).append(rest).append('"');
            run(d, Collections.singletonList(q.toString()), ext, limit, true, seen, out);
        }
        run(d, each(words, false), ext, limit, words.size() == 1, seen, out);
        if (out.isEmpty()) run(d, each(words, true), ext, limit, false, seen, out);
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }

    /** לכל מילה: "הסכם OR בהסכם OR והסכם ..." */
    private static List<String> each(List<String> words, boolean longer) {
        List<String> out = new ArrayList<>();
        for (String w : words) {
            StringBuilder q = new StringBuilder();
            for (String f : Heb.forms(w)) q.append(q.length() > 0 ? " OR " : "").append(f).append(longer && w.length() > 2 ? "*" : "");
            out.add(q.toString());
        }
        return out;
    }

    /** מסמכים שמתאימים לכל התנאים. INTERSECT ולא תחביר של FTS, כי קדימות ה-OR תלויה באיך שה-SQLite של המכשיר נבנה */
    private static void run(SQLiteDatabase d, List<String> match, String ext, int limit, boolean phrase, Set<Long> seen, List<Hit> out) {
        StringBuilder q = new StringBuilder("SELECT id, path, size, time FROM docs WHERE id IN (");
        for (int i = 0; i < match.size(); i++) q.append(i == 0 ? "" : " INTERSECT ").append("SELECT docid FROM words WHERE words MATCH ?");
        List<String> args = new ArrayList<>(match);
        q.append(")");
        if (ext != null && ext.length() > 0) {
            q.append(" AND path LIKE ?");
            args.add("%." + ext);
        }
        Cursor c = d.rawQuery(q.append(" ORDER BY time DESC LIMIT ").append(limit * 2).toString(), args.toArray(new String[0]));
        try {
            while (c.moveToNext()) {
                if (!seen.add(c.getLong(0))) continue;
                Hit h = new Hit();
                h.file = new File(c.getString(1));
                h.size = c.getLong(2);
                h.time = c.getLong(3);
                h.phrase = phrase;
                if (h.file.exists()) out.add(h);
            }
        } finally {
            c.close();
        }
    }

    /**
     * המשפט שבו המילים מופיעות, מתוך המסמך עצמו. קורא את הקובץ, ולכן לא מהתהליכון הראשי, ורק למה שמוצג.
     * at[0], at[1]: מה להדגיש. null כשלא נמצא.
     */
    public static String snippet(File f, String query, int[] at, Job job) {
        String t;
        try {
            t = DocText.read(f, MAX_TEXT, job);
        } catch (Exception e) {
            return null;
        }
        return snippet(t, query, at);
    }

    static String snippet(String t, String query, int[] at) {
        List<String> words = Heb.words(query);
        if (words.isEmpty()) return null;
        // חלונות של מילים מהמסמך: המקום שבו הכי הרבה מהמילים המבוקשות קרובות
        List<Set<String>> forms = new ArrayList<>();
        for (String w : words) forms.add(new HashSet<>(Heb.forms(w)));
        int best = -1, bestScore = 0, bestEnd = 0;
        int[] last = new int[words.size()];
        java.util.Arrays.fill(last, -1000000);
        int n = t.length(), i = 0;
        while (i < n) {
            while (i < n && t.charAt(i) <= ' ') i++;
            int s = i;
            while (i < n && t.charAt(i) > ' ') i++;
            if (i == s || i - s > 60) continue;
            String[] parts = Heb.norm(t.substring(s, i)).split(" ");
            for (String p : parts) {
                for (int k = 0; k < words.size(); k++) {
                    if (!forms.get(k).contains(p) && !(words.get(k).length() > 2 && p.startsWith(words.get(k)))) continue;
                    last[k] = s;
                    int score = 0, from = s;
                    for (int m = 0; m < words.size(); m++) {
                        if (s - last[m] > 120) continue;
                        score += 1000 - (s - last[m]);
                        from = Math.min(from, last[m]);
                    }
                    if (score > bestScore) {
                        bestScore = score;
                        best = from;
                        bestEnd = i;
                    }
                }
            }
        }
        if (best < 0) return null;
        int a = Math.max(0, best - 50), b = Math.min(n, bestEnd + 70);
        while (a > 0 && t.charAt(a - 1) > ' ') a--;
        while (b < n && t.charAt(b) > ' ') b++;
        String pre = t.substring(a, best).replaceAll("\\s+", " "), mid = t.substring(best, bestEnd).replaceAll("\\s+", " "), post = t.substring(bestEnd, b).replaceAll("\\s+", " ");
        if (a > 0) pre = "… " + pre;
        if (at != null) {
            at[0] = pre.length();
            at[1] = pre.length() + mid.length();
        }
        return pre + mid + post + (b < n ? " …" : "");
    }

    /** מוחק את האינדקס. המסמכים עצמם לא נפגעים. */
    public void clear() {
        SQLiteDatabase d = db.getWritableDatabase();
        db.onUpgrade(d, 0, VERSION);
    }

    @Override public void close() { db.close(); }
}
