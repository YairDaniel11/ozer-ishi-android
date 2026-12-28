package il.ozerishi;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * מאגר הספרים של אוצריא (seforim.db) מהטלפון או מכרטיס הזיכרון: פתיחת ספר בהפניה ("ברכות ב א"),
 * קריאת הקטע, וחיפוש בתוכן דרך קובץ אינדקס (seforim-index*.db, FTS4) שנבנה מראש
 * (tools/seforim-index/build_index.py) ומורד מ-GitHub או מועתק מהמחשב.
 * בלי המאגר המלא אפשר להוריד חבילות ספרים (seforim-pack*.db): חלק מהמאגר באותה סכמה + האינדקס שלו.
 * כל הקבצים נפתחים יחד; ספר שנמצא בכמה קבצים נקרא מהראשון (המאגר המלא קודם).
 * המאגר נפתח לקריאה בלבד. בגרסאות החדשות של אוצריא (סכמה 6+) כל שורה דחוסה ב-zstd עם מילון (zstd_dict).
 * כל הפעולות כאן איטיות (דיסק) - לקרוא רק מתהליכון הרקע של העוזר.
 */
final class Seforim {
    private Seforim() {}

    private static final String FILES = "https://github.com/YairDaniel11/ozer-seforim-index/releases/download/";
    /** רשימת הספרים הנוספים (המאגר הלא רשמי), שאפשר להוריד. */
    static final String OWN_LIST = FILES + "unofficial/index.json";
    /**
     * רשימת הספרים של אוצריא. 28.12.2026: עוד אין אישור, ולכן השחרור מוסתר והכתובת הזו לא קיימת.
     * כשיגיע אישור מפעילים במאגר את "ספרי אוצריא" עם "להציג", והם נפתחים בלי גרסה חדשה של העוזר. עד אז: Downloads.closed.
     */
    static final String OTZARIA_LIST = FILES + "otzaria/index.json";
    static final String CLOSED = "ספרי אוצריא לא זמינים כרגע להורדה. מי שכבר יש לו את הקבצים יכול להעתיק אותם לטלפון, והעוזר ימצא אותם.";


    /** קובץ ספרים פתוח: המאגר המלא או חבילה. */
    private static final class Src {
        SQLiteDatabase db;
        File file;
        boolean split;   // line_content (סכמה 6+)
        boolean pack;
        // פורמט 2 (build_pack): טקסט בבלוקים ואינדקס משלנו
        boolean v2;
        int block;
        long dict;                    // מילון zstd של הבלוקים
        long[] firsts = new long[0];  // ord של השורה הראשונה בכל ספר, ממוין
        long[] firstBook = new long[0];
        final Map<Long, long[]> bookPos = new HashMap<>(); // bookId -> {first, n}
        final Map<Long, byte[]> cache = new java.util.LinkedHashMap<Long, byte[]>(16, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Long, byte[]> e) {
                return size() > 12;
            }
        };
    }

    private static final List<Src> srcs = new ArrayList<>();
    private static final Map<Long, Src> bookSrc = new HashMap<>();
    private static String openSig;
    private static final Map<Long, Long> dicts = new HashMap<>(); // dictID -> מילון טעון
    private static long anyDict;
    private static List<SeforimRef.Book> books;
    private static Map<String, List<SeforimRef.Book>> byNorm;
    private static final Map<Long, String> titles = new HashMap<>();

    // ---------- איתור ופתיחה ----------

    /** המאגר שנבחר/נמצא, או null. מחפש אם עוד לא נמצא (עד כמה שניות). */
    static synchronized File locate(Context c) {
        String saved = Prefs.seforimDb(c);
        if (saved.length() > 0) {
            File s = new File(saved);
            if (s.isFile()) {
                int k = kindOf(s);
                if (k != SeforimFiles.PACK && k != SeforimFiles.INDEX) return s;
                // חבילה בשם seforim.db: נפתחת כחבילה (files), לא כמאגר המלא
                Files.log("מאגר הספרים: " + s.getName() + " הוא חבילת ספרים, לא המאגר המלא");
                Prefs.setSeforimDb(c, "");
                if (Prefs.seforimDir(c).length() == 0) Prefs.setSeforimDir(c, s.getParent());
                rescan();
            }
        }
        File f = find(c);
        if (f != null) Prefs.setSeforimDb(c, f.getAbsolutePath());
        return f;
    }

    /** כל המאגרים המלאים שנמצאו (seforim.db, או קובץ בשם אחר עם אותו מבנה), הגדול ביותר ראשון. */
    static List<File> findAll(Context c) {
        return new ArrayList<>(files(c).full);
    }

    private static File find(Context c) {
        List<File> all = findAll(c);
        return all.isEmpty() ? null : all.get(0);
    }

    private static SeforimFiles.Found scanned;
    private static long scannedAt;
    /** סוג כל קובץ שנפתח לבדיקה (נתיב|גודל|זמן -> סוג), כדי לא לפתוח שוב. */
    private static final Map<String, Integer> kinds = new HashMap<>();

    /** התוצאה הנוכחית היא מהסריקה הקודמת (הקבצים עוד שם), וסריקה חדשה רצה ברקע. */
    private static boolean fromCache;
    private static final String CACHE = "seforim-files.txt";
    private static volatile boolean scanning;
    /** אחרי rescan(): לא להסתפק ברשימה השמורה. */
    private static boolean forceScan;

    /**
     * כל קובצי הספרים בטלפון. הסריקה לקחה עד 3.5 שניות כשהטלפון עמוס, גם בבקשות שאינן על ספרים ("פתח <אפליקציה>",
     * יומן 22.12.2026) - לכן התוצאה נשמרת גם לפעם הבאה, וכל עוד הקבצים במקומם משתמשים בה וסורקים שוב ברקע.
     */
    static synchronized SeforimFiles.Found files(Context c) {
        if (scanned != null && System.currentTimeMillis() - scannedAt < 2 * 60 * 1000L) return scanned;
        if (Files.testDir == null && !forceScan) {
            SeforimFiles.Found old = scanned != null ? scanned : readCache(c);
            if (old != null && old.stillThere()) {
                scanned = old;
                scannedAt = System.currentTimeMillis();
                fromCache = true;
                refresh(c.getApplicationContext());
                return old;
            }
        }
        return scan(c);
    }

    /** מסך הספרים הפתוח: נקרא (מתהליכון רקע) כשסריקה ברקע מצאה קבצים אחרים. */
    static volatile Runnable onChange;

    private static void refresh(final Context app) {
        if (scanning) return;
        scanning = true;
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    SeforimFiles.Found f = look(app);
                    boolean changed;
                    synchronized (Seforim.class) {
                        changed = scanned == null || !scanned.format().equals(f.format());
                        scanned = f;
                        scannedAt = System.currentTimeMillis();
                        fromCache = false;
                    }
                    Runnable r = onChange;
                    if (changed && r != null) r.run();
                } catch (Throwable e) {
                    Files.log("סריקת ספרים ברקע: " + e);
                } finally {
                    scanning = false;
                }
            }
        }, "seforim-rescan");
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static File cacheFile(Context c) {
        return new File(c.getFilesDir(), CACHE);
    }

    private static SeforimFiles.Found readCache(Context c) {
        try {
            File f = cacheFile(c);
            return f.isFile() ? SeforimFiles.Found.parse(Files.readUtf8(f)) : null;
        } catch (Throwable t) {
            return null;
        }
    }

    /** סריקה עכשיו, והתוצאה נשמרת. */
    private static synchronized SeforimFiles.Found scan(Context c) {
        forceScan = false;
        scanned = look(c);
        scannedAt = System.currentTimeMillis();
        fromCache = false;
        return scanned;
    }

    private static SeforimFiles.Found look(Context c) {
        long t0 = System.currentTimeMillis();
        // efrul-port: corpus - בבדיקות JVM רק התיקייה הזמנית
        List<File> roots = Files.testDir != null ? new ArrayList<File>() : new ArrayList<>(Files.storageRoots(c));
        try {
            roots.add(Files.dataDir(c));
        } catch (Throwable ignored) {
        }
        String saved = Prefs.seforimDb(c);
        if (saved.length() > 0) roots.add(new File(saved).getParentFile());
        String dir = Prefs.seforimDir(c);
        if (dir.length() > 0) roots.add(0, new File(dir));
        SeforimFiles.Found out = SeforimFiles.classify(SeforimFiles.walk(roots, 4), new SeforimFiles.Kinder() {
            @Override public int kind(File f) { return kindOf(f); }
        });
        String save = out.format();
        String was = "";
        try {
            File f = cacheFile(c);
            if (f.isFile()) was = Files.readUtf8(f);
            if (!was.equals(save)) Files.writeUtf8(f, save, false);
        } catch (Throwable t) {
            Files.log("שמירת רשימת קובצי הספרים: " + t);
        }
        Files.log("קובצי ספרים: " + out.full.size() + " מאגרים, " + out.packs.size() + " חבילות, "
                + out.indexes.size() + " אינדקסים, " + out.zst.size() + " דחוסים, " + (System.currentTimeMillis() - t0) + "ms"
                + (was.equals(save) ? "" : "\n" + save.trim()));
        return out;
    }

    /** לסרוק מחדש בפעם הבאה (קובץ נוסף, או שהמשתמש ביקש לחפש שוב). */
    static synchronized void rescan() {
        scanned = null;
        forceScan = true;
    }

    /** מה בתוך קובץ .db ששמו לא אומר: מאגר מלא, חבילה, אינדקס, או לא ספרים. */
    private static synchronized int kindOf(File f) {
        String key = f.getAbsolutePath() + "|" + f.length() + "|" + f.lastModified();
        Integer k = kinds.get(key);
        if (k != null) return k;
        int kind = SeforimFiles.NONE;
        SQLiteDatabase d = null;
        try {
            if (isSqlite(f)) {
                d = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null,
                        SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                Set<String> t = tables(d);
                if (t.contains("block") && t.contains("word") && t.contains("book")) kind = SeforimFiles.PACK;
                else if (t.contains("book") && t.contains("line") && t.contains("tocEntry")) kind = SeforimFiles.FULL;
                else if (t.contains("fts")) kind = SeforimFiles.INDEX;
            }
        } catch (Throwable ignored) {
        } finally {
            if (d != null) {
                try {
                    d.close();
                } catch (Throwable ignored) {
                }
            }
        }
        kinds.put(key, kind);
        return kind;
    }

    /** חבילות הספרים שירדו (ליד המאגר, בתיקיית Ozer ובהורדות). */
    static List<File> packFiles(Context c) {
        SeforimFiles.Found f = files(c);
        List<File> out = new ArrayList<>(f.packs);
        // עוד מאגרים באותו מבנה (למשל חלק של המאגר בשם אחר) - נפתחים כחבילות, אחרי המאגר הראשי
        String main = Prefs.seforimDb(c);
        for (int i = 1; i < f.full.size(); i++) {
            File x = f.full.get(i);
            if (!x.getAbsolutePath().equals(main) && !x.getName().equalsIgnoreCase("seforim.db")) out.add(x);
        }
        if (main.length() > 0 && f.full.size() > 0 && !f.full.get(0).getAbsolutePath().equals(main)) {
            File x = f.full.get(0);
            if (!x.getName().equalsIgnoreCase("seforim.db")) out.add(x);
        }
        return out;
    }

    /** הקבצים הדחוסים המקוריים שאפשר למחוק: כבר נפתחו, והקובץ הפתוח נבדק ושלם. */
    static List<File> originals(Context c) {
        SeforimFiles.Found f = files(c);
        List<File> open = new ArrayList<>(f.full), out = new ArrayList<>();
        open.addAll(f.packs);
        open.addAll(f.indexes);
        for (File z : f.done) {
            File db = SeforimFiles.opened(z, open);
            if (z.isFile() && db != null && SeforimFiles.whole(z, db)) out.add(z);
        }
        return out;
    }

    static String deleteAsk(List<File> z) {
        long n = 0;
        for (File x : z) n += x.length();
        return (z.size() == 1 ? "למחוק את הקובץ הדחוס המקורי (" + z.get(0).getName() + ")?" : "למחוק את " + z.size() + " הקבצים הדחוסים המקוריים?")
                + " " + (n < 1 << 20 ? "" : "יתפנו " + (n >> 20) + "MB, ו") + "הספרים יישארו.";
    }

    /** אחרי אישור בלבד. z - מ-{@link #originals}. */
    static String deleteOriginals(List<File> z) {
        int ok = 0;
        long n = 0;
        StringBuilder left = new StringBuilder();
        for (File x : z) {
            long size = x.length();
            if (x.delete()) {
                ok++;
                n += size;
                Files.log("נמחק קובץ ספרים דחוס: " + x.getAbsolutePath());
            } else left.append("\n• ").append(x.getName());
        }
        rescan();
        return (ok == 0 ? "" : (ok == 1 ? "נמחק קובץ אחד" : "נמחקו " + ok + " קבצים") + (n < 1 << 20 ? "." : ", והתפנו " + (n >> 20) + "MB."))
                + (left.length() == 0 ? "" : (ok == 0 ? "" : "\n") + "הטלפון לא נתן למחוק:" + left);
    }

    /** קבצים דחוסים (.db.zst) שעוד לא נפתחו. */
    static List<File> zstFiles(Context c) {
        return new ArrayList<>(files(c).zst);
    }

    /** יש מאגר או חבילת ספרים (בדיקה מהירה, בלי לפתוח). */
    static boolean available(Context c) {
        return Prefs.seforimDb(c).length() > 0 || !packFiles(c).isEmpty() || !zstFiles(c).isEmpty();
    }

    /** פותח את המאגר ואת החבילות (פעם אחת, ומחדש כשנוסף קובץ). null = הצליח, אחרת הודעת שגיאה בעברית. */
    static synchronized String open(Context c) {
        File f = locate(c);
        List<File> packs = packFiles(c);
        if (f == null && packs.isEmpty() && fromCache) {
            // הרשימה השמורה ריקה או ישנה - לפני שאומרים "לא מצאתי" סורקים באמת
            scan(c);
            f = locate(c);
            packs = packFiles(c);
        }
        if (f == null && packs.isEmpty()) {
            List<File> z = zstFiles(c);
            if (!z.isEmpty()) return zstMessage(z);
            return "לא מצאתי ספרים בטלפון. אפשר להוריד ספרים בהגדרות של העוזר, או להעתיק לטלפון קובצי ספרים של אוצריא שכבר יש לך."
                    + (Files.needAllFiles() ? " באנדרואיד הזה צריך לאשר לעוזר \"גישה לכל הקבצים\"." : "");
        }
        StringBuilder sig = new StringBuilder();
        if (f != null) sig.append(f.getAbsolutePath()).append(':').append(f.length()).append('|');
        for (File p : packs) sig.append(p.getAbsolutePath()).append(':').append(p.length()).append('|');
        if (!srcs.isEmpty() && sig.toString().equals(openSig)) return null;
        close();
        String err = null;
        if (f != null && (err = add(f, false)) != null) Files.log("מאגר הספרים " + f.getName() + ": " + err);
        for (File p : packs) {
            String e = add(p, true);
            if (e != null) Files.log("חבילת ספרים " + p.getName() + ": " + e);
        }
        if (srcs.isEmpty()) {
            close();
            return err != null ? err : "לא הצלחתי לפתוח את חבילות הספרים.";
        }
        openSig = sig.toString();
        return null;
    }

    /** פותח קובץ אחד ומוסיף לרשימה. null = הצליח. */
    private static String add(File f, boolean pack) {
        SQLiteDatabase d = null;
        try {
            d = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            Set<String> tables = tables(d);
            // לפי מה שבקובץ, לא לפי השם: חבילה ששמה seforim.db (22.12.2026)
            boolean v2 = tables.contains("block") && tables.contains("word") && tables.contains("book");
            if (v2) pack = true;
            if (!v2 && (!tables.contains("book") || !tables.contains("line") || !tables.contains("tocEntry"))) {
                d.close();
                return "הקובץ " + f.getName() + " אינו מאגר ספרים של אוצריא.";
            }
            Src s = new Src();
            s.db = d;
            s.file = f;
            s.pack = pack;
            s.v2 = v2;
            s.split = tables.contains("line_content");
            if (v2) {
                String b = metaValue(d, "block");
                s.block = b == null ? 64 : Integer.parseInt(b);
                Cursor cur = d.rawQuery("SELECT data FROM dict WHERE id = 1", null);
                try {
                    if (cur.moveToFirst()) s.dict = Native.zstdDictLoad(cur.getBlob(0));
                } finally {
                    cur.close();
                }
                if (s.dict == 0) {
                    d.close();
                    return "חבילת הספרים " + f.getName() + " פגומה (אין מילון).";
                }
            }
            if (tables.contains("zstd_dict")) loadDicts(d);
            srcs.add(s);
            Files.log((pack ? "חבילת ספרים: " : "מאגר ספרים: ") + f.getAbsolutePath() + (s.split ? " (סכמה 6+)" : "")
                    + (dicts.isEmpty() ? "" : " · " + dicts.size() + " מילוני zstd"));
            return null;
        } catch (Throwable t) {
            Files.log("פתיחת " + f.getName() + ": " + t);
            if (d != null) {
                try {
                    d.close();
                } catch (Throwable ignored) {
                }
            }
            String m = String.valueOf(t.getMessage());
            if (m.contains("malformed") || m.contains("unsupported") || m.contains("syntax")) {
                return "המאגר נוצר בגרסה חדשה של SQLite שהמכשיר הזה לא יודע לקרוא.";
            }
            return "לא הצלחתי לפתוח את " + (pack ? "חבילת הספרים " + f.getName() : "מאגר הספרים") + ": " + Files.why(t);
        }
    }

    static synchronized void close() {
        for (Src s : srcs) {
            try {
                s.db.close();
            } catch (Throwable ignored) {
            }
            if (s.dict != 0) {
                try {
                    Native.zstdDictFree(s.dict);
                } catch (Throwable ignored) {
                }
            }
        }
        srcs.clear();
        bookSrc.clear();
        openSig = null;
        books = null;
        byNorm = null;
        titles.clear();
        for (long d : dicts.values()) {
            try {
                Native.zstdDictFree(d);
            } catch (Throwable ignored) {
            }
        }
        dicts.clear();
        anyDict = 0;
    }

    /** המאגר המלא אם נפתח, אחרת null. */
    private static Src full() {
        for (Src s : srcs) if (!s.pack) return s;
        return null;
    }

    private static Set<String> tables(SQLiteDatabase d) {
        Set<String> out = new HashSet<>();
        Cursor cur = d.rawQuery("SELECT name FROM sqlite_master WHERE type IN ('table','view')", null);
        try {
            while (cur.moveToNext()) out.add(cur.getString(0));
        } finally {
            cur.close();
        }
        return out;
    }

    private static void loadDicts(SQLiteDatabase db) {
        Cursor cur = db.rawQuery("SELECT dict FROM zstd_dict", null);
        try {
            while (cur.moveToNext()) {
                byte[] b = cur.getBlob(0);
                if (b == null || b.length < 8) continue;
                // מזהה המילון: בתים 4-7 (little endian) אחרי ה-magic של מילון zstd
                long id = (b[4] & 0xFFL) | (b[5] & 0xFFL) << 8 | (b[6] & 0xFFL) << 16 | (b[7] & 0xFFL) << 24;
                if (dicts.containsKey(id)) continue; // אותו מילון כבר נטען מקובץ אחר
                long h = Native.zstdDictLoad(b);
                if (h == 0) continue;
                dicts.put(id, h);
                if (anyDict == 0) anyDict = h;
            }
        } finally {
            cur.close();
        }
    }

    /** טקסט של שורה: מחרוזת כמו שהיא, או BLOB דחוס ב-zstd. */
    private static String content(Cursor cur, int col) {
        if (cur.isNull(col)) return "";
        if (cur.getType(col) != Cursor.FIELD_TYPE_BLOB) return cur.getString(col);
        byte[] b = cur.getBlob(col);
        if (b == null) return "";
        byte[] out = null;
        try {
            out = Native.zstdDecompress(dictFor(b), b);
        } catch (Throwable t) {
            Files.log("פענוח שורה: " + t);
        }
        if (out == null) return "";
        try {
            return new String(out, "UTF-8");
        } catch (Exception e) {
            return "";
        }
    }

    /** המילון שה-frame מבקש (לפי ה-header של zstd), או הראשון. */
    private static long dictFor(byte[] f) {
        if (f.length < 6 || (f[0] & 0xFF) != 0x28 || (f[1] & 0xFF) != 0xB5) return anyDict;
        int fhd = f[4] & 0xFF;
        int dictFlag = fhd & 3;
        boolean single = (fhd & 0x20) != 0;
        int pos = 5 + (single ? 0 : 1);
        int size = dictFlag == 0 ? 0 : dictFlag == 1 ? 1 : dictFlag == 2 ? 2 : 4;
        if (size == 0 || f.length < pos + size) return anyDict;
        long id = 0;
        for (int i = 0; i < size; i++) id |= (f[pos + i] & 0xFFL) << (8 * i);
        Long h = dicts.get(id);
        return h != null ? h : anyDict;
    }

    // ---------- ספרים ----------

    private static void loadBooks() {
        if (books != null) return;
        List<SeforimRef.Book> all = new ArrayList<>();
        Map<String, List<SeforimRef.Book>> by = new HashMap<>();
        for (Src s : srcs) {
            Map<Long, String[]> cats = s.v2 ? null : categories(s.db);
            boolean byCat = cats != null && !cats.isEmpty();
            String[] packPath = s.v2 ? packPath(metaValue(s.db, "title"), s.file.getName())
                    : new String[]{s.pack ? s.file.getName().replaceFirst("(?i)\\.db$", "") : "כל הספרים"};
            Cursor cur = s.db.rawQuery(s.v2 ? "SELECT id, title, first, n FROM book ORDER BY first"
                    : byCat ? "SELECT id, title, categoryId FROM book ORDER BY id" : "SELECT id, title FROM book ORDER BY id", null);
            List<long[]> pos = new ArrayList<>();
            try {
                while (cur.moveToNext()) {
                    long id = cur.getLong(0);
                    if (s.v2) {
                        pos.add(new long[]{cur.getLong(2), id});
                        s.bookPos.put(id, new long[]{cur.getLong(2), cur.getLong(3)});
                    }
                    if (bookSrc.containsKey(id)) continue; // כבר נמצא בקובץ קודם
                    String[] path = byCat ? cats.get(cur.getLong(2)) : packPath;
                    SeforimRef.Book b = new SeforimRef.Book(id, cur.getString(1), SeforimRef.norm(cur.getString(1)),
                            path != null ? path : new String[]{"שונות"});
                    all.add(b);
                    bookSrc.put(id, s);
                    titles.put(b.id, b.title);
                    put(by, b.norm, b);
                }
            } finally {
                cur.close();
            }
            if (s.v2) {
                s.firsts = new long[pos.size()];
                s.firstBook = new long[pos.size()];
                for (int i = 0; i < pos.size(); i++) {
                    s.firsts[i] = pos.get(i)[0];
                    s.firstBook[i] = pos.get(i)[1];
                }
            }
        }
        books = all;
        byNorm = by;
        acronyms = false;
    }

    private static boolean acronyms;

    /** ראשי התיבות (עשרות אלפים) נטענים רק כשמחפשים ספר לפי שם, ולא לרשימה ולחיפוש בתוכן. */
    private static void loadAcronyms() {
        if (acronyms) return;
        acronyms = true;
        Map<String, List<SeforimRef.Book>> by = byNorm;
        Map<Long, SeforimRef.Book> ids = new HashMap<>();
        for (SeforimRef.Book b : books) ids.put(b.id, b);
        for (Src s : srcs) {
            String at = s.v2 ? "acronym" : "book_acronym";
            if (!tables(s.db).contains(at)) continue;
            Cursor a = s.db.rawQuery("SELECT bookId, term FROM " + at, null);
            try {
                while (a.moveToNext()) {
                    SeforimRef.Book b = ids.get(a.getLong(0));
                    if (b == null || bookSrc.get(b.id) != s) continue;
                    String n = SeforimRef.norm(a.getString(1));
                    if (n.length() > 1 && !by.containsKey(n)) put(by, n, b);
                }
            } finally {
                a.close();
            }
        }
    }

    /** "תנ״ך - מפרשים ושאר הספרים" -> {"תנ״ך", "מפרשים ושאר הספרים"}. */
    static String[] packPath(String title, String file) {
        String t = title == null || title.trim().length() == 0 ? file : title.trim();
        return t.split("\\s+-\\s+");
    }

    /** הקטגוריות של המאגר המלא: מזהה -> הנתיב מהשורש. ריק אם אין טבלה כזו. */
    private static Map<Long, String[]> categories(SQLiteDatabase d) {
        Map<Long, String[]> out = new HashMap<>();
        try {
            if (!tables(d).contains("category")) return out;
            Map<Long, Long> parent = new HashMap<>();
            Map<Long, String> name = new HashMap<>();
            Cursor cur = d.rawQuery("SELECT id, parentId, title FROM category", null);
            try {
                while (cur.moveToNext()) {
                    long id = cur.getLong(0);
                    if (!cur.isNull(1)) parent.put(id, cur.getLong(1));
                    name.put(id, cur.getString(2) == null ? "" : cur.getString(2));
                }
            } finally {
                cur.close();
            }
            for (Long id : name.keySet()) {
                java.util.LinkedList<String> p = new java.util.LinkedList<>();
                Long x = id;
                int guard = 0;
                while (x != null && name.containsKey(x) && guard++ < 20) {
                    p.addFirst(name.get(x));
                    x = parent.get(x);
                }
                out.put(id, p.toArray(new String[0]));
            }
            d.rawQuery("SELECT categoryId FROM book LIMIT 1", null).close();
        } catch (Throwable t) {
            Files.log("קטגוריות הספרים: " + t);
            out.clear();
        }
        return out;
    }

    private static void put(Map<String, List<SeforimRef.Book>> m, String k, SeforimRef.Book b) {
        List<SeforimRef.Book> l = m.get(k);
        if (l == null) m.put(k, l = new ArrayList<>());
        l.add(b);
    }

    /** קטע שנקרא מהספר. */
    static final class Passage {
        String book, where, text;
        long bookId;
        int from, next;     // lineIndex של תחילת הקטע ושל הקטע הבא (-1 = סוף)
    }

    /** כמה לכל היותר בקטע אחד. */
    private static final int MAX_LINES = 60, MAX_CHARS = 5000;

    /**
     * "ברכות ב א", "משנה תורה הלכות שבת פרק א", "תהלים כג", "ברכות שורה 120".
     * null בתוצאה = אין ספר כזה; err[0] = שגיאה.
     */
    static synchronized Passage read(Context c, String request, boolean loose, String[] err) {
        String e = open(c);
        if (e != null) {
            err[0] = e;
            return null;
        }
        try {
            loadBooks();
            loadAcronyms();
            SeforimRef.Found f = SeforimRef.findBook(request, byNorm, books, loose);
            if (f == null) return null;
            Passage p = new Passage();
            p.book = f.book.title;
            p.bookId = f.book.id;
            int start = 0, end = -1;
            p.where = "";
            int li = SeforimRef.lineRef(f.rest);
            if (li >= 0) {
                start = li;
                p.where = "שורה " + (li + 1);
            } else if (f.rest.length() > 0) {
                List<SeforimRef.Entry> toc = toc(f.book.id);
                int i = SeforimRef.match(toc, f.rest), verse = -1;
                if (i < 0) {
                    // "שמות טז ד": הכותרות הן הפרקים, והפסוקים כתובים בתוך השורות
                    int cut = f.rest.lastIndexOf(' ');
                    if (cut > 0) verse = SeforimRef.num(SeforimRef.norm(f.rest.substring(cut + 1)));
                    if (verse > 0) i = SeforimRef.match(toc, f.rest.substring(0, cut).replaceAll("\\s+(?:פסוק|פס)$", ""));
                }
                if (i < 0) {
                    err[0] = "לא מצאתי \"" + f.rest + "\" ב" + f.book.title + ".";
                    return null;
                }
                start = toc.get(i).line;
                end = SeforimRef.sectionEnd(toc, i);
                int at = verse > 0 ? verseLine(f.book.id, start, end, verse) : -1;
                if (verse > 0 && at < 0) {
                    err[0] = "לא מצאתי \"" + f.rest + "\" ב" + f.book.title + ".";
                    return null;
                }
                p.where = SeforimRef.pathOf(toc, i);
                if (p.where.length() == 0) p.where = SeforimRef.clean(toc.get(i).text);
                if (at >= 0) {
                    start = at;
                    p.where += " · פסוק " + SeforimRef.letters(verse);
                }
            }
            readLines(f.book.id, start, end, p);
            return p;
        } catch (Throwable t) {
            Files.log("קריאה ממאגר הספרים: " + t);
            err[0] = "שגיאה בקריאה ממאגר הספרים: " + Files.why(t);
            return null;
        }
    }

    // ---------- רשימת הספרים וקריאה לפי מקום (BooksActivity) ----------

    /** כל הספרים שבטלפון. err[0] = שגיאה. */
    static synchronized List<SeforimRef.Book> allBooks(Context c, String[] err) {
        String e = open(c);
        if (e == null) {
            try {
                loadBooks();
                return new ArrayList<>(books);
            } catch (Throwable t) {
                Files.log("רשימת הספרים: " + t);
                e = "לא הצלחתי לקרוא את רשימת הספרים: " + Files.why(t);
            }
        }
        err[0] = e;
        return new ArrayList<>();
    }

    private static SeforimCat.Node tree;
    private static List<SeforimRef.Book> treeOf;

    /** העץ של כל הספרים, פעם אחת לכל פתיחה של הקבצים (יומן 22.12.2026: "רשימת ספרים" - 4 שניות). */
    static synchronized SeforimCat.Node tree(Context c) {
        List<SeforimRef.Book> all = allBooks(c, new String[1]);
        if (tree == null || treeOf != books) {
            tree = SeforimCat.tree(all);
            treeOf = books;
        }
        return tree;
    }

    /** "718 ספרים: תנ״ך - מפרשים ושאר הספרים" - להגדרות. null = אין ספרים. */
    static String describe(Context c) {
        if (!available(c)) return null;
        List<SeforimRef.Book> all = allBooks(c, new String[1]);
        if (all.isEmpty()) return null;
        StringBuilder b = new StringBuilder(SeforimCat.amount(all) + ": ");
        List<SeforimCat.Node> kids = tree(c).kids;
        for (int i = 0; i < kids.size(); i++) b.append(i > 0 ? ", " : "").append(kids.get(i).title);
        return b.toString();
    }

    /** הכותרות של ספר (פרקים, דפים, סימנים). */
    static synchronized List<SeforimRef.Entry> contents(Context c, long bookId) {
        if (open(c) != null) return new ArrayList<>();
        loadBooks();
        return bookSrc.containsKey(bookId) ? toc(bookId) : new ArrayList<SeforimRef.Entry>();
    }

    /** קטע מספר, משורה from עד end (-1 = סוף הספר), לכל היותר קטע אחד (MAX_LINES). null = אין ספר כזה. */
    static synchronized Passage readAt(Context c, long bookId, int from, int end) {
        if (open(c) != null) return null;
        loadBooks();
        if (!bookSrc.containsKey(bookId)) return null;
        Passage p = new Passage();
        p.bookId = bookId;
        p.book = titles.get(bookId);
        p.where = "";
        readLines(bookId, Math.max(0, from), end, p);
        return p;
    }

    /**
     * ספר תנ"ך או מסכת שאינם בטלפון, אבל יש עליהם פירושים: {השם, ההפניה}. "שמות יג" כשיש רק את המפרשים.
     * on מתמלא בפירושים. null = לא המקרה הזה.
     */
    static synchronized String[] missingBase(Context c, String request, List<SeforimRef.Book> on) {
        if (open(c) != null) return null;
        try {
            loadBooks();
            loadAcronyms();
            String[] m = SeforimCat.missingBase(request, byNorm);
            if (m != null) on.addAll(SeforimCat.on(m[0], books));
            return m;
        } catch (Throwable t) {
            Files.log("רשימת הספרים: " + t);
            return null;
        }
    }

    /** ספר והפניה בלי פועל ("שמות יג"): רק שם ספר מדויק ואחריו מספרים. null = לא. */
    static synchronized Passage place(Context c, String request) {
        if (open(c) != null) return null;
        try {
            loadBooks();
            loadAcronyms();
            SeforimRef.Found f = SeforimRef.findBook(request, byNorm, books, false);
            if (f == null || !SeforimAsk.isPlace(f.rest)) return null;
            String[] err = new String[1];
            return read(c, request, false, err);
        } catch (Throwable t) {
            Files.log("קריאה ממאגר הספרים: " + t);
            return null;
        }
    }

    private static List<SeforimRef.Entry> toc(long bookId) {
        Src src = bookSrc.get(bookId);
        if (src.v2) {
            List<SeforimRef.Entry> out = new ArrayList<>();
            Cursor cur = src.db.rawQuery("SELECT ord, parent, level, text, line FROM toc WHERE bookId = ? ORDER BY ord",
                    new String[]{String.valueOf(bookId)});
            try {
                while (cur.moveToNext()) {
                    out.add(new SeforimRef.Entry(out.size(), cur.getInt(1), cur.getInt(2), cur.getString(3), cur.getInt(4)));
                }
            } finally {
                cur.close();
            }
            return out;
        }
        List<SeforimRef.Entry> out = new ArrayList<>();
        Map<Long, Integer> idx = new HashMap<>();
        List<Long> parents = new ArrayList<>();
        Cursor cur = bookSrc.get(bookId).db.rawQuery("SELECT t.id, t.parentId, t.level, x.text, l.lineIndex FROM tocEntry t"
                + " JOIN tocText x ON x.id = t.textId JOIN line l ON l.id = t.lineId"
                + " WHERE t.bookId = ? ORDER BY l.lineIndex, t.level", new String[]{String.valueOf(bookId)});
        try {
            while (cur.moveToNext()) {
                idx.put(cur.getLong(0), out.size());
                parents.add(cur.isNull(1) ? -1L : cur.getLong(1));
                out.add(new SeforimRef.Entry(out.size(), -1, cur.getInt(2), cur.getString(3), cur.getInt(4)));
            }
        } finally {
            cur.close();
        }
        // ההורים לפי מיקום ברשימה
        List<SeforimRef.Entry> fixed = new ArrayList<>(out.size());
        for (int i = 0; i < out.size(); i++) {
            SeforimRef.Entry e = out.get(i);
            Integer p = idx.get(parents.get(i));
            fixed.add(new SeforimRef.Entry(i, p == null ? -1 : p, e.level, e.text, e.line));
        }
        return fixed;
    }

    /** השורה שמתחילה בפסוק הזה, "(ד) ויאמר"; -1 = אין. */
    private static int verseLine(long bookId, int from, int end, int verse) {
        Src src = bookSrc.get(bookId);
        if (src.v2) {
            long[] bp = src.bookPos.get(bookId);
            int stop = Math.min(end >= 0 ? end : (int) bp[1], from + 400);
            for (int li = from; li < stop; li++) if (SeforimRef.verse(line(src, bp[0] + li)) == verse) return li;
            return -1;
        }
        Cursor cur = src.db.rawQuery((src.split
                ? "SELECT l.lineIndex, lc.content FROM line l LEFT JOIN line_content lc ON lc.id = l.id"
                : "SELECT l.lineIndex, l.content FROM line l")
                + " WHERE l.bookId = ? AND l.lineIndex >= ? AND l.lineIndex < ? ORDER BY l.lineIndex LIMIT 400",
                new String[]{String.valueOf(bookId), String.valueOf(from), String.valueOf(end >= 0 ? end : from + 400)});
        try {
            while (cur.moveToNext()) {
                String t = content(cur, 1);
                if (t != null && SeforimRef.verse(t) == verse) return cur.getInt(0);
            }
        } finally {
            cur.close();
        }
        return -1;
    }

    private static void readLines(long bookId, int from, int end, Passage p) {
        Src src = bookSrc.get(bookId);
        if (src.v2) {
            long[] bp = src.bookPos.get(bookId);
            int n = (int) bp[1];
            int stop = end >= 0 ? Math.min(end, n) : n;
            StringBuilder sb = new StringBuilder();
            int last = from - 1, count = 0;
            boolean more = false;
            for (int li = Math.max(0, from); li < stop; li++) {
                if (count >= MAX_LINES || sb.length() >= MAX_CHARS) {
                    more = true;
                    break;
                }
                String t = SeforimRef.clean(line(src, bp[0] + li));
                last = li;
                count++;
                if (t.length() == 0) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(t);
            }
            p.from = from;
            p.text = sb.toString();
            p.next = more ? last + 1 : (stop < n ? stop : -1);
            return;
        }
        String sql = src.split
                ? "SELECT l.lineIndex, lc.content FROM line l LEFT JOIN line_content lc ON lc.id = l.id"
                : "SELECT l.lineIndex, l.content FROM line l";
        sql += " WHERE l.bookId = ? AND l.lineIndex >= ?" + (end >= 0 ? " AND l.lineIndex < ?" : "")
                + " ORDER BY l.lineIndex LIMIT " + (MAX_LINES + 1);
        String[] args = end >= 0 ? new String[]{String.valueOf(bookId), String.valueOf(from), String.valueOf(end)}
                : new String[]{String.valueOf(bookId), String.valueOf(from)};
        StringBuilder sb = new StringBuilder();
        int last = from - 1, n = 0;
        boolean more = false;
        Cursor cur = src.db.rawQuery(sql, args);
        try {
            while (cur.moveToNext()) {
                if (n >= MAX_LINES || sb.length() >= MAX_CHARS) {
                    more = true;
                    break;
                }
                String t = SeforimRef.clean(content(cur, 1));
                last = cur.getInt(0);
                n++;
                if (t.length() == 0) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(t);
            }
        } finally {
            cur.close();
        }
        p.from = from;
        p.text = sb.toString();
        p.next = more ? last + 1 : end; // end = הכותרת הבאה, או -1 בסוף הספר
    }

    // ---------- פורמט 2: בלוקים ומילים ----------

    private static String metaValue(SQLiteDatabase d, String key) {
        try {
            Cursor cur = d.rawQuery("SELECT value FROM meta WHERE key = ?", new String[]{key});
            try {
                return cur.moveToFirst() ? cur.getString(0) : null;
            } finally {
                cur.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    /** הבלוק שבו השורה, פתוח (UTF-8). לא מפענחים לטקסט שורות שלא צריך. */
    private static byte[] block(Src s, long ord) {
        long k = ord / s.block;
        byte[] raw = s.cache.get(k);
        if (raw == null) {
            byte[] data = null;
            Cursor cur = s.db.rawQuery("SELECT data FROM block WHERE k = ?", new String[]{String.valueOf(k)});
            try {
                if (cur.moveToFirst()) data = cur.getBlob(0);
            } finally {
                cur.close();
            }
            raw = data == null ? null : Native.zstdDecompress(s.dict, data);
            if (raw == null) raw = new byte[0];
            s.cache.put(k, raw);
        }
        return raw;
    }

    /** שורה לפי המספר הרץ שלה בחבילה. "" אם אין. */
    private static String line(Src s, long ord) {
        byte[] raw = block(s, ord);
        int[] at = PackCodec.segment(raw, (int) (ord % s.block));
        if (at == null) return "";
        try {
            return new String(raw, at[0], at[1] - at[0], "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            return "";
        }
    }

    private static boolean hasPhrase(Src s, long ord, PackCodec.Phrase p) {
        byte[] raw = block(s, ord);
        int[] at = PackCodec.segment(raw, (int) (ord % s.block));
        return at != null && p.in(raw, at[0], at[1]);
    }

    /** מוסיף ל-into את השורות (ord) שבהן המילה מופיעה. false = אין מילה כזאת. */
    private static boolean postings(Src s, String w, java.util.BitSet into) {
        int parts = chunk(s, w, true, into);
        for (int p = 1; p < parts; p++) if (chunk(s, w + "\u0001" + p, false, into) < 0) break;
        return parts > 0;
    }

    /** קטע אחד של רשימת המילה. מחזיר את מספר הקטעים (head), או -1 כשאין. */
    private static int chunk(Src s, String key, boolean head, java.util.BitSet into) {
        long h = PackCodec.fnv(key);
        for (int probe = 0; probe < 64; probe++) {
            Cursor cur = s.db.rawQuery("SELECT t, data FROM word WHERE h = ?", new String[]{String.valueOf(h)});
            try {
                if (!cur.moveToFirst()) return -1;
                if (key.equals(cur.getString(0))) {
                    byte[] d = cur.getBlob(1);
                    if (d == null || d.length == 0) return head ? -1 : 0;
                    if (d[0] == 1) {
                        byte[] z = new byte[d.length - 1];
                        System.arraycopy(d, 1, z, 0, z.length);
                        d = null;
                        byte[] raw = Native.zstdDecompress(0, z);
                        return raw == null ? -1 : PackCodec.decode(raw, 0, head, into);
                    }
                    return PackCodec.decode(d, 1, head, into);
                }
            } finally {
                cur.close();
            }
            h = (h + 1) & 0x7FFFFFFFFFFFFFFFL;
        }
        return -1;
    }

    /** ביט לכל שורה בחבילה שיש בה כל המילים (גם ביטוי ארוך של מילים נפוצות לוקח כך מעט זיכרון). null = אין. */
    private static java.util.BitSet candidates(Src s, String[] words, int pass) {
        java.util.BitSet cand = null;
        long t0 = System.currentTimeMillis();
        for (String w : words) {
            java.util.BitSet set = new java.util.BitSet();
            boolean any = false;
            if (pass != FORMS) any = postings(s, w, set);
            else for (String f : SeforimRef.forms(w)) any |= postings(s, f, set);
            if (!any) return null;
            if (cand == null) cand = set;
            else cand.and(set);
            if (cand.isEmpty()) return null;
            if (over()) {
                cutShort = true;
                return null;
            }
        }
        wordsMs += System.currentTimeMillis() - t0;
        return cand;
    }

    /** מסך הספרים עבר הלאה: החיפוש שרץ כבר לא נחוץ. */
    static volatile boolean stop;

    private static boolean over() {
        return stop || System.currentTimeMillis() > deadline;
    }

    /** חיפוש בחבילה בפורמט 2: כל המילים בשורה, ובביטוי - גם ברצף (נבדק מול הטקסט). */
    private static void findV2(Src s, String query, int pass, Set<Long> only, int max, int perBook, List<Hit> out, Set<String> seen) {
        boolean phrase = pass == PHRASE;
        String n = SeforimRef.norm(query);
        if (n.length() == 0) return;
        String[] words = n.split(" ");
        java.util.BitSet cand = candidates(s, words, pass);
        if (cand == null) return;
        boolean check = phrase && words.length > 1;
        PackCodec.Phrase find = check ? new PackCodec.Phrase(n) : null;
        int checked = 0, lastBook = -1, inBook = 0;
        for (int ord = cand.nextSetBit(0); ord >= 0; ord = cand.nextSetBit(ord + 1)) {
            if (out.size() >= max) break;
            int i = PackCodec.owner(s.firsts, ord);
            if (i < 0 || only != null && !only.contains(s.firstBook[i]) || bookSrc.get(s.firstBook[i]) != s) continue;
            if (i != lastBook) {
                lastBook = i;
                inBook = 0;
            } else if (perBook > 0 && inBook >= perBook) {
                // מספיק מהספר הזה: ישר לתחילת הספר הבא
                if (i + 1 >= s.firsts.length) break;
                ord = (int) s.firsts[i + 1] - 1;
                continue;
            }
            linesRead++;
            if (check) {
                if (++checked > 5000 || over()) {
                    cutShort = true;
                    break;
                }
                if (!hasPhrase(s, ord, find)) continue;
            }
            String text = line(s, ord);
            Hit h = new Hit();
            h.bookId = s.firstBook[i];
            h.book = titles.get(s.firstBook[i]);
            if (h.book == null) h.book = "";
            h.line = (int) (ord - s.firsts[i]);
            h.ref = h.book + " שורה " + (h.line + 1);
            if (!seen.add(h.ref)) continue;
            h.snippet = SeforimRef.snippet(text, query, 90);
            out.add(h);
            inBook++;
        }
    }

    /** כל המקומות בחבילה, לפי ספר. מילה אחת, או מילים שאינן ברצף: מהאינדקס לבדו, בלי לקרוא טקסט. */
    private static void countV2(Src s, String query, int pass, Set<Long> only, SeforimGroup out, Set<Long> had) {
        String n = SeforimRef.norm(query);
        if (n.length() == 0) return;
        String[] words = n.split(" ");
        java.util.BitSet cand = candidates(s, words, pass);
        if (cand == null) return;
        boolean check = pass == PHRASE && words.length > 1;
        PackCodec.Phrase find = check ? new PackCodec.Phrase(n) : null;
        int tick = 0;
        for (int i = PackCodec.owner(s.firsts, cand.nextSetBit(0)); i >= 0 && i < s.firsts.length; i++) {
            int end = i + 1 < s.firsts.length ? (int) s.firsts[i + 1] : Integer.MAX_VALUE;
            long book = s.firstBook[i];
            int ord = cand.nextSetBit((int) s.firsts[i]);
            if (ord < 0) break;
            if (ord >= end) { // אין בספר הזה: ישר לספר של המקום הבא
                i = PackCodec.owner(s.firsts, ord) - 1;
                continue;
            }
            if (only != null && !only.contains(book) || bookSrc.get(book) != s || had.contains(book)) continue;
            for (; ord >= 0 && ord < end; ord = cand.nextSetBit(ord + 1)) {
                if (check || (++tick & 1023) == 0) {
                    if (over()) {
                        cutShort = true;
                        return;
                    }
                }
                if (check) {
                    linesRead++;
                    if (!hasPhrase(s, ord, find)) continue;
                }
                out.add(book, (int) (ord - s.firsts[i]));
                found = out.places;
            }
        }
    }

    /** לא יותר מזה מקובץ אינדקס אחד: כל מקום צריך חיפוש של הספר שלו. */
    private static final int COUNT_MAX = 60000;

    /** כל המקומות מקובץ אינדקס (FTS), לפי ספר. */
    private static void count(SQLiteDatabase x, String q, Set<Long> only, SeforimGroup out, Set<Long> had) {
        Cursor cur = x.rawQuery("SELECT docid FROM fts WHERE fts MATCH ? LIMIT " + (COUNT_MAX + 1), new String[]{q});
        try {
            StringBuilder ids = new StringBuilder();
            int n = 0, all = 0;
            while (true) {
                boolean more = cur.moveToNext();
                if (more && ++all > COUNT_MAX || over()) {
                    cutShort = true;
                    more = false;
                }
                if (more) {
                    ids.append(n++ > 0 ? "," : "").append(cur.getLong(0));
                    if (n < 500) continue;
                }
                if (n > 0) countLines(ids.toString(), n, only, out, had);
                ids.setLength(0);
                n = 0;
                if (!more) return;
            }
        } finally {
            cur.close();
        }
    }

    private static void countLines(String ids, int n, Set<Long> only, SeforimGroup out, Set<Long> had) {
        Set<Long> done = new HashSet<>();
        for (Src s : srcs) {
            if (s.v2 || done.size() == n) continue;
            Cursor cur = s.db.rawQuery("SELECT id, bookId, lineIndex FROM line WHERE id IN (" + ids + ") ORDER BY id", null);
            try {
                while (cur.moveToNext()) {
                    long book = cur.getLong(1);
                    if (!done.add(cur.getLong(0)) || only != null && !only.contains(book) || had.contains(book)) continue;
                    out.add(book, cur.getInt(2));
                }
            } finally {
                cur.close();
            }
        }
        found = out.places;
    }

    /**
     * כל המקומות של החיפוש לפי ספר, באותם שלבים של {@link #search}. partial כשהזמן נגמר לפני הסוף.
     * המקומות עצמם: {@link #hits}.
     */
    static SeforimGroup groups(Context c, String query, Set<Long> only, String[] err) {
        part = parts = found = 0;
        searchingSince = System.currentTimeMillis();
        try {
            return groupsNow(c, query, only, err);
        } finally {
            searchingSince = 0;
        }
    }

    private static synchronized SeforimGroup groupsNow(Context c, String query, Set<Long> only, String[] err) {
        SeforimGroup out = new SeforimGroup();
        long began = System.currentTimeMillis();
        deadline = began + SEARCH_MS;
        cutShort = stop = false;
        wordsMs = 0;
        linesRead = 0;
        String e = open(c);
        if (e != null) {
            err[0] = e;
            return out;
        }
        List<File> idx = indexes(c);
        List<Src> packs = new ArrayList<>();
        for (Src s : srcs) if (s.pack) packs.add(s);
        if (idx.isEmpty() && packs.isEmpty()) {
            err[0] = noIndex(c);
            return out;
        }
        loadBooks();
        long maxId = edition();
        boolean fits = !packs.isEmpty();
        for (int pass = PHRASE; pass <= FORMS; pass++) {
            String q = pass == FORMS ? SeforimRef.ftsForms(query) : SeforimRef.ftsQuery(query, pass == PHRASE);
            if (q == null) {
                err[0] = "על מה לחפש?";
                return out;
            }
            part = 0;
            parts = packs.size() + idx.size();
            for (Src s : packs) {
                part++;
                Set<Long> had = booksOf(out);
                try {
                    if (s.v2) countV2(s, query, pass, only, out, had);
                    else if (tables(s.db).contains("fts")) count(s.db, q, only, out, had);
                } catch (Throwable t) {
                    out.partial = true;
                    Files.log("ספירה בחבילה " + s.file.getName() + ": " + t);
                }
            }
            for (File f : idx) {
                part++;
                Set<Long> had = booksOf(out);
                SQLiteDatabase x = null;
                try {
                    x = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null, SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                    if (!matches(x, maxId)) continue;
                    fits = true;
                    count(x, q, only, out, had);
                } catch (Throwable t) {
                    out.partial = true;
                    Files.log("ספירה באינדקס " + f.getName() + ": " + t);
                } finally {
                    if (x != null) x.close();
                }
            }
            if (!out.isEmpty() || cutShort) break;
        }
        out.partial |= cutShort;
        if (!fits) err[0] = otherIndex(c);
        for (SeforimGroup.One o : out.list()) {
            String t = titles.get(o.book);
            o.title = t == null ? "" : t;
        }
        long ms = System.currentTimeMillis() - began;
        if (ms > 1500) Files.log("ספירה בספרים: " + ms + "ms · מילים " + wordsMs + " · " + linesRead + " שורות · " + out.summary());
        return out;
    }

    /** ספר שכבר נספר בקובץ אחר לא נספר פעמיים. */
    private static Set<Long> booksOf(SeforimGroup g) {
        Set<Long> s = new HashSet<>();
        for (SeforimGroup.One o : g.list()) s.add(o.book);
        return s;
    }

    /** המקומות מ-from (עד n) בספר אחד מתוך {@link #groups}, עם הנתיב והציטוט. */
    static synchronized List<Hit> hits(Context c, String query, SeforimGroup.One o, int from, int n) {
        List<Hit> out = new ArrayList<>();
        if (open(c) != null) return out;
        loadBooks();
        Src s = bookSrc.get(o.book);
        if (s == null) return out;
        List<SeforimRef.Entry> toc = s.v2 ? null : toc(o.book);
        long[] at = s.bookPos.get(o.book);
        for (int i = from; i < Math.min(from + n, o.kept()); i++) {
            Hit h = new Hit();
            h.bookId = o.book;
            h.book = o.title;
            h.line = o.line(i);
            h.ref = h.book + " שורה " + (h.line + 1);
            String text = "";
            if (s.v2) text = at == null ? "" : line(s, at[0] + h.line);
            else {
                Cursor cur = s.db.rawQuery(s.split
                        ? "SELECT lc.content FROM line l LEFT JOIN line_content lc ON lc.id = l.id WHERE l.bookId = ? AND l.lineIndex = ?"
                        : "SELECT content FROM line WHERE bookId = ? AND lineIndex = ?", new String[]{String.valueOf(o.book), String.valueOf(h.line)});
                try {
                    if (cur.moveToFirst()) text = content(cur, 0);
                } finally {
                    cur.close();
                }
            }
            h.snippet = SeforimRef.snippet(text, query, 90);
            h.where = s.v2 ? whereAt(s, o.book, h.line) : SeforimRef.whereAt(toc, h.line);
            out.add(h);
        }
        return out;
    }

    // ---------- חיפוש באינדקס ----------

    static final class Hit {
        String book, ref, snippet;
        /** הפרק והפסוק (או הדף) של השורה, או "". */
        String where = "";
        long bookId;
        int line;
    }

    /** קובצי האינדקס ליד המאגר, בתיקיית Ozer ובהורדות. */
    static List<File> indexes(Context c) {
        return new ArrayList<>(files(c).indexes);
    }

    /** ההודעה כשיש רק קבצים דחוסים. הטקסט "דחוס" מסמן לעוזר להוסיף כפתור לפתיחה. */
    static String zstMessage(List<File> z) {
        long total = 0;
        StringBuilder b = new StringBuilder();
        for (File x : z) {
            total += x.length();
            if (b.length() < 120) b.append(b.length() > 0 ? ", " : "").append(x.getName());
        }
        return "מצאתי בטלפון קובצי ספרים דחוסים (" + b + ", " + (total >> 20) + "MB). צריך לפתוח אותם פעם אחת,"
                + " וזה לוקח כמה דקות. אפשר ללחוץ על \"פתיחת הקבצים\" או לומר \"" + UNPACK + "\".";
    }

    /** הבקשה שפותחת את הקבצים הדחוסים. */
    static final String UNPACK = "פתח את קבצי הספרים הדחוסים";

    /**
     * פותח את הקבצים הדחוסים ליד המקור (או בתיקיית העוזר אם אין הרשאת כתיבה). ארוך - בתהליכון רקע.
     * הקבצים הדחוסים עצמם נשארים, עד שהמשתמש מאשר למחוק אותם. מחזיר סיכום בעברית. האחוזים לפי הבתים שנקראו
     * (27.12.2026: "כל הזמן כתוב 33%" - קודם התקדמו רק בין קובץ לקובץ).
     */
    static String unpackAll(Context c, Updater.Progress p, java.util.concurrent.atomic.AtomicBoolean cancel) {
        if (!unpacking.compareAndSet(false, true)) return "הקבצים כבר נפתחים עכשיו.";
        try {
            return unpackFiles(c, p, cancel);
        } finally {
            unpacking.set(false);
        }
    }

    private static final java.util.concurrent.atomic.AtomicBoolean unpacking = new java.util.concurrent.atomic.AtomicBoolean();

    static boolean unpacking() {
        return unpacking.get();
    }

    /** סופר את מה שנקרא, ועוצר בביטול. */
    static final class Meter extends java.io.FilterInputStream {
        private final Updater.Progress p;
        private final java.util.concurrent.atomic.AtomicBoolean cancel;
        private final long total;
        private long at;
        private int last = -1;

        Meter(InputStream in, long before, long total, Updater.Progress p, java.util.concurrent.atomic.AtomicBoolean cancel) {
            super(in);
            at = before;
            this.total = Math.max(1, total);
            this.p = p;
            this.cancel = cancel;
        }

        @Override public int read(byte[] b, int off, int len) throws java.io.IOException {
            if (cancel != null && cancel.get()) throw new java.io.IOException("הפתיחה בוטלה");
            int n = super.read(b, off, len);
            if (n > 0) at += n;
            int pct = (int) Math.min(99, at * 100 / total);
            if (pct != last) p.onProgress(last = pct);
            return n;
        }
    }

    private static String unpackFiles(Context c, Updater.Progress p, java.util.concurrent.atomic.AtomicBoolean cancel) {
        List<File> z = zstFiles(c);
        if (z.isEmpty()) return "אין קבצים דחוסים לפתוח.";
        long total = 0, before = 0;
        for (File x : z) total += x.length();
        int ok = 0;
        StringBuilder fails = new StringBuilder();
        for (int i = 0; i < z.size(); i++) {
            File src = z.get(i);
            long start = before;
            before += src.length();
            if (cancel != null && cancel.get()) {
                fails.append("\n• ").append(src.getName()).append(": הפתיחה בוטלה");
                continue;
            }
            File dir = src.getParentFile() != null && src.getParentFile().canWrite() ? src.getParentFile() : Files.dataDir(c);
            File dest = new File(dir, SeforimFiles.unzstName(src.getName()));
            File part = new File(dir, dest.getName() + ".part");
            long open = SeforimFiles.zstSize(src), need = open > 0 ? open + (10 << 20) : src.length() * 3;
            if (dir.getUsableSpace() < need) {
                fails.append("\n• ").append(src.getName()).append(": אין מספיק מקום פנוי (צריך כ-")
                        .append(need >> 20).append("MB)");
                continue;
            }
            try {
                InputStream in = new Meter(new java.io.FileInputStream(src), start, total, p, cancel);
                OutputStream out = new FileOutputStream(part);
                try {
                    unzstd(in, out);
                } finally {
                    out.close();
                    in.close();
                }
                if (!isSqlite(part)) throw new java.io.IOException("הקובץ שנפתח אינו מאגר ספרים");
                if (!part.renameTo(dest)) throw new java.io.IOException("לא הצלחתי לשמור את " + dest.getName());
                ok++;
                Files.log("נפתח קובץ ספרים: " + dest.getAbsolutePath() + " (" + (dest.length() >> 20) + "MB)");
            } catch (Throwable t) {
                part.delete();
                fails.append("\n• ").append(src.getName()).append(": ").append(Files.why(t));
            }
        }
        rescan();
        return (ok > 0 ? (ok == 1 ? "נפתח קובץ ספרים אחד." : "נפתחו " + ok + " קובצי ספרים.") + " אפשר לבקש ספר או לחפש בספרים." : "")
                + (fails.length() > 0 ? (ok > 0 ? "\n" : "") + "לא נפתחו:" + fails : "");
    }


    /** חיפוש בתוכן: בקובצי האינדקס ובחבילות הספרים. err[0] = שגיאה / אין אינדקס. */
    static List<Hit> search(Context c, String query, int max, String[] err) {
        return search(c, query, null, FORMS, max, err);
    }

    /** שלבי החיפוש: המילים ברצף; כל המילים בשורה; כל המילים, גם עם אותיות שימוש ("אחרונים" - "האחרונים"). */
    static final int PHRASE = 0, WORDS = 1, FORMS = 2;
    /** חיפוש לא נמשך יותר מזה: מילים נפוצות נבדקות מול הטקסט שורה-שורה, ובטלפון זה איטי. */
    static final long SEARCH_MS = 25000;
    private static long deadline;
    /** החיפוש האחרון נעצר בגלל הזמן (אולי יש עוד). */
    static volatile boolean cutShort;

    /** only != null: רק בספרים האלה. upTo: השלב האחרון (PHRASE = רק ברצף). */
    static List<Hit> search(Context c, String query, Set<Long> only, int upTo, int max, String[] err) {
        return search(c, query, only, upTo, max, SEARCH_MS, err);
    }

    // ---------- חיווי בזמן החיפוש ----------

    /** חיפוש רץ עכשיו (0 = לא): מתי התחיל. */
    static volatile long searchingSince;
    private static volatile int part, parts, found;

    /** "קובץ 2 מתוך 5 · נמצאו 12 · 4 שניות". */
    static String searchLine() {
        long since = searchingSince;
        if (since == 0) return "";
        long sec = (System.currentTimeMillis() - since) / 1000;
        StringBuilder b = new StringBuilder();
        if (parts > 1 && part > 0) b.append("קובץ ").append(Math.min(part, parts)).append(" מתוך ").append(parts);
        if (found > 0) b.append(b.length() > 0 ? " · " : "").append(found == 1 ? "נמצא מקום אחד" : "נמצאו " + found);
        if (sec > 0) b.append(b.length() > 0 ? " · " : "").append(sec == 1 ? "שנייה" : sec + " שניות");
        return b.toString();
    }

    static List<Hit> search(Context c, String query, Set<Long> only, int upTo, int max, long ms, String[] err) {
        return search(c, query, only, upTo, max, 0, ms, err);
    }

    /** perBook: לא יותר מזה מאותו ספר (0 = בלי הגבלה) - חוסך קריאה של טקסט שלא יוצג. */
    static List<Hit> search(Context c, String query, Set<Long> only, int upTo, int max, int perBook, long ms, String[] err) {
        part = parts = found = 0;
        searchingSince = System.currentTimeMillis();
        try {
            return searchNow(c, query, only, upTo, max, perBook, ms, err);
        } finally {
            searchingSince = 0;
        }
    }

    private static String noIndex(Context c) {
        return "כדי לחפש בתוכן הספרים צריך קובץ אינדקס (seforim-index). " + (Prefs.otzariaOpen(c)
                ? "אפשר להוריד אותו מההגדרות של העוזר, או להעתיק מהמחשב לתיקייה של המאגר."
                : "הוא לא זמין כרגע להורדה. מי שיש לו את הקובץ מעתיק אותו לתיקייה של המאגר.");
    }

    private static String otherIndex(Context c) {
        return "קובץ האינדקס נבנה למהדורה אחרת של מאגר הספרים. " + (Prefs.otzariaOpen(c)
                ? "צריך להוריד אינדקס שמתאים למאגר שבטלפון." : "צריך אינדקס שמתאים למאגר שבטלפון, והוא לא זמין כרגע להורדה.");
    }

    private static synchronized List<Hit> searchNow(Context c, String query, Set<Long> only, int upTo, int max, int perBook, long ms, String[] err) {
        List<Hit> out = new ArrayList<>();
        long began = System.currentTimeMillis();
        deadline = began + ms;
        cutShort = stop = false;
        wordsMs = 0;
        linesRead = 0;
        String e = open(c);
        if (e != null) {
            err[0] = e;
            return out;
        }
        List<File> idx = indexes(c);
        List<Src> packs = new ArrayList<>();
        for (Src s : srcs) if (s.pack) packs.add(s);
        if (idx.isEmpty() && packs.isEmpty()) {
            err[0] = noIndex(c);
            return out;
        }
        loadBooks();
        long opened = System.currentTimeMillis();
        long maxId = edition();
        Set<String> seen = new HashSet<>();
        int stale = 0;
        for (int pass = PHRASE; pass <= upTo; pass++) {
            boolean phrase = pass == PHRASE;
            String q = pass == FORMS ? SeforimRef.ftsForms(query) : SeforimRef.ftsQuery(query, phrase);
            if (q == null) {
                err[0] = "על מה לחפש?";
                return out;
            }
            // קודם החבילות (הטקסט באותו קובץ), אחר כך קובצי האינדקס של המאגר המלא
            part = 0;
            parts = packs.size() + idx.size();
            for (Src s : packs) {
                if (out.size() >= max) break;
                part++;
                found = out.size();
                try {
                    if (s.v2) findV2(s, query, pass, only, max, perBook, out, seen);
                    else if (tables(s.db).contains("fts")) find(s.db, q, query, s, only, max, out, seen);
                } catch (Throwable t) {
                    Files.log("חיפוש בחבילה " + s.file.getName() + ": " + t);
                }
            }
            for (File f : idx) {
                if (out.size() >= max) break;
                part++;
                found = out.size();
                SQLiteDatabase x = null;
                try {
                    x = SQLiteDatabase.openDatabase(f.getAbsolutePath(), null,
                            SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
                    if (!matches(x, maxId)) {
                        if (phrase) stale++;
                        continue;
                    }
                    find(x, q, query, full(), only, max, out, seen);
                } catch (Throwable t) {
                    Files.log("חיפוש באינדקס " + f.getName() + ": " + t);
                } finally {
                    if (x != null) x.close();
                }
            }
            if (!out.isEmpty()) break;
        }
        if (out.isEmpty() && packs.isEmpty() && stale == idx.size()) {
            err[0] = otherIndex(c);
        }
        found = out.size();
        long textAt = System.currentTimeMillis();
        Map<Long, List<SeforimRef.Entry>> tocs = new HashMap<>();
        for (Hit h : out) {
            try {
                if (bookSrc.get(h.bookId).v2) {
                    h.where = whereAt(bookSrc.get(h.bookId), h.bookId, h.line);
                    continue;
                }
                List<SeforimRef.Entry> t = tocs.get(h.bookId);
                if (t == null) {
                    if (tocs.size() >= 4) tocs.clear(); // לספר יכולות להיות אלפי כותרות
                    tocs.put(h.bookId, t = toc(h.bookId));
                }
                h.where = SeforimRef.whereAt(t, h.line);
            } catch (Throwable ignored) {
            }
        }
        long now = System.currentTimeMillis();
        if (now - began > 1500) {
            Files.log("חיפוש בספרים: " + (now - began) + "ms · פתיחה " + (opened - began) + ", מילים " + wordsMs + ", טקסט "
                    + (textAt - opened - wordsMs) + " (" + linesRead + " שורות), כותרות " + (now - textAt) + " · " + out.size() + " תוצאות");
        }
        return out;
    }

    /** לאן הלך הזמן בחיפוש האחרון - ליומן. */
    private static long wordsMs;
    private static int linesRead;

    /** הנתיב לשורה בחבילה, בלי לקרוא את כל הכותרות של הספר (אלפים): הכותרת האחרונה שלפניה, וההורים שלה. */
    private static String whereAt(Src s, long bookId, int line) {
        String id = String.valueOf(bookId);
        StringBuilder b = new StringBuilder();
        Cursor cur = s.db.rawQuery("SELECT parent, level, text FROM toc WHERE bookId = ? AND line <= ? ORDER BY ord DESC LIMIT 1",
                new String[]{id, String.valueOf(line)});
        for (int guard = 0; guard < 20; guard++) {
            int parent;
            try {
                if (!cur.moveToFirst()) break;
                parent = cur.getInt(0);
                if (parent < 0 && cur.getInt(1) == 0) break;
                String t = SeforimRef.clean(cur.getString(2));
                b.insert(0, b.length() > 0 ? t + " · " : t);
            } finally {
                cur.close();
            }
            if (parent < 0) break;
            cur = s.db.rawQuery("SELECT parent, level, text FROM toc WHERE bookId = ? AND ord = ?", new String[]{id, String.valueOf(parent)});
        }
        cur.close();
        return b.toString();
    }

    private static void find(SQLiteDatabase x, String q, String query, Src first, Set<Long> only, int max, List<Hit> out, Set<String> seen) {
        Cursor cur = x.rawQuery("SELECT docid FROM fts WHERE fts MATCH ? LIMIT " + (only != null ? 5000 : max - out.size()), new String[]{q});
        try {
            while (cur.moveToNext() && out.size() < max) {
                Hit h = hit(cur.getLong(0), query, first);
                if (h != null && (only == null || only.contains(h.bookId)) && seen.add(h.ref)) out.add(h);
            }
        } finally {
            cur.close();
        }
    }

    /** מהדורת הספרים שפתוחים: max(line.id) של המאגר המלא, או מה שכתוב בחבילה. -1 = לא ידוע. */
    private static long edition() {
        Src f = full();
        if (f != null) return maxLineId(f.db);
        for (Src s : srcs) {
            try {
                Cursor cur = s.db.rawQuery("SELECT value FROM meta WHERE key = 'max_line_id'", null);
                try {
                    // בחבילות של Otzarya-Unofficial-Books אין מהדורה (-1)
                    if (cur.moveToFirst() && Long.parseLong(cur.getString(0)) >= 0) return Long.parseLong(cur.getString(0));
                } finally {
                    cur.close();
                }
            } catch (Throwable ignored) {
            }
        }
        return -1;
    }

    private static long maxLineId(SQLiteDatabase db) {
        Cursor cur = db.rawQuery("SELECT max(id) FROM line", null);
        try {
            return cur.moveToFirst() ? cur.getLong(0) : -1;
        } finally {
            cur.close();
        }
    }

    /** האינדקס נבנה מאותה מהדורה (אותו מספר שורות מקסימלי). */
    private static boolean matches(SQLiteDatabase x, long maxId) {
        Cursor cur = x.rawQuery("SELECT value FROM meta WHERE key = 'max_line_id'", null);
        try {
            return maxId < 0 || !cur.moveToFirst() || Long.parseLong(cur.getString(0)) == maxId;
        } catch (NumberFormatException e) {
            return true;
        } finally {
            cur.close();
        }
    }

    /** השורה מהקובץ first (אם יש בו), אחרת מכל קובץ פתוח. */
    private static Hit hit(long lineId, String query, Src first) {
        if (first != null && !first.v2) {
            Hit h = hit(lineId, query, first.db, first.split);
            if (h != null) return h;
        }
        for (Src s : srcs) {
            if (s == first || s.v2) continue;
            Hit h = hit(lineId, query, s.db, s.split);
            if (h != null) return h;
        }
        return null;
    }

    private static Hit hit(long lineId, String query, SQLiteDatabase db, boolean split) {
        String sql = split
                ? "SELECT l.bookId, l.lineIndex, lc.content FROM line l LEFT JOIN line_content lc ON lc.id = l.id WHERE l.id = ?"
                : "SELECT l.bookId, l.lineIndex, l.content FROM line l WHERE l.id = ?";
        Cursor cur = db.rawQuery(sql, new String[]{String.valueOf(lineId)});
        try {
            if (!cur.moveToFirst()) return null;
            Hit h = new Hit();
            h.bookId = cur.getLong(0);
            h.book = titles.get(h.bookId);
            if (h.book == null) h.book = "";
            h.line = cur.getInt(1);
            h.ref = h.book + " שורה " + (h.line + 1);
            h.snippet = SeforimRef.snippet(content(cur, 2), query, 90);
            return h;
        } finally {
            cur.close();
        }
    }

    // ---------- הורדת אינדקס ----------

    /** קובץ להורדה מהרשימה (index.json): אינדקס בלבד, או חבילת ספרים (טקסט + אינדקס). */
    static final class Pack {
        String name, url, title;
        boolean books;      // חבילת ספרים (seforim-pack)
        /** size = גודל ההורדה; dbSize = הגודל בטלפון אחרי הפתיחה (0 = לא ידוע). */
        long size, dbSize, maxLineId;
        boolean base;
        /** מהמאגר הלא רשמי, ולא מאוצריא. */
        boolean own;
    }

    /** מה שאפשר להוריד: הספרים הנוספים, וספרי אוצריא רק כשהרשימה שלהם פתוחה. זורק שגיאה בעברית. */
    static List<Pack> packs(Context c) throws Exception {
        List<Pack> own = parsePacks(list(OWN_LIST), true), otz = new ArrayList<>();
        try {
            otz = parsePacks(list(testList(c)), false);
        } catch (Exception e) {
            Files.log("ספרי אוצריא לא פתוחים להורדה: " + e.getMessage());
        }
        Prefs.setOtzariaOpen(c, !otz.isEmpty());
        otz.addAll(own);
        return otz;
    }

    /** בדיקה בלבד: הכתובת מקובץ. */
    private static String testList(Context c) {
        for (File d : new File[]{new File("/sdcard/Ozer"), Files.dataDir(c)}) {
            File f = new File(d, "otz.txt");
            if (f.exists()) try {
                java.io.BufferedReader r = new java.io.BufferedReader(new java.io.FileReader(f));
                try { return r.readLine().trim(); } finally { r.close(); }
            } catch (Exception e) { Files.log("otz.txt " + e); }
        }
        return OTZARIA_LIST;
    }

    private static String list(String url) throws Exception {
        HttpURLConnection conn = Updater.open(url, null);
        try {
            InputStream in = conn.getInputStream();
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bo.write(buf, 0, n);
            return bo.toString("UTF-8");
        } finally {
            conn.disconnect();
        }
    }

    /** own: רק קבצים של המאגר הלא רשמי, גם אם הרשימה התחלפה בטעות. */
    static List<Pack> parsePacks(String json, boolean own) throws org.json.JSONException {
        org.json.JSONArray a = new org.json.JSONObject(json).getJSONArray("files");
        List<Pack> out = new ArrayList<>();
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.getJSONObject(i);
            Pack p = new Pack();
            p.name = o.getString("name");
            p.url = o.getString("url");
            p.title = o.optString("title", p.name);
            p.size = o.optLong("size", 0);
            p.maxLineId = o.optLong("max_line_id", -1);
            p.dbSize = o.optLong("db_size", 0);
            p.base = o.optBoolean("base", false);
            p.books = "pack".equals(o.optString("type")) || p.name.startsWith("seforim-pack");
            p.own = own;
            if (own && !(p.books && p.url.startsWith(FILES + "unofficial"))) continue;
            if (p.name.matches("seforim-(index|pack)[\\w.-]*\\.db") && p.url.startsWith("https://")) out.add(p);
        }
        return out;
    }

    /** מוריד לתיקיית המאגר (או Ozer). מחזיר את הקובץ. ארוך - בתהליכון רקע. */
    static File download(Context c, Pack p, Updater.Progress progress, java.util.concurrent.atomic.AtomicBoolean cancel) throws Exception {
        File db0 = locate(c);
        File dir = db0 != null && db0.getParentFile().canWrite() ? db0.getParentFile() : Files.dataDir(c);
        File part = new File(dir, p.name + ".part");
        File dest = new File(dir, p.name);
        Downloads.room(dir, Math.max(p.size, p.dbSize));
        HttpURLConnection conn = Updater.open(p.url, null);
        try {
            InputStream in = new Downloads.Counter(conn.getInputStream(), p.size, progress, cancel);
            if (p.url.endsWith(".gz")) in = new java.util.zip.GZIPInputStream(in, 65536);
            OutputStream out = new FileOutputStream(part);
            try {
                if (p.url.endsWith(".zst")) unzstd(in, out);
                else {
                    byte[] buf = new byte[65536];
                    int n;
                    while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                }
            } finally {
                out.close();
            }
        } catch (Exception e) {
            part.delete();
            throw e;
        } finally {
            conn.disconnect();
        }
        if (!isSqlite(part)) {
            part.delete();
            throw new java.io.IOException("הקובץ שירד אינו אינדקס תקין. נסה שוב.");
        }
        if (dest.exists() && !dest.delete()) throw new java.io.IOException("לא הצלחתי להחליף את " + dest.getName());
        if (!part.renameTo(dest)) throw new java.io.IOException("לא הצלחתי לשמור את " + dest.getName());
        rescan();
        return dest;
    }

    /** פותח zstd תוך כדי ההורדה, בלי לשמור את הקובץ הדחוס. */
    static void unzstd(InputStream in, OutputStream out) throws java.io.IOException {
        long h = Native.zstdStreamNew();
        if (h == 0) throw new java.io.IOException("אין מספיק זיכרון לפתיחת הקובץ");
        try {
            byte[] src = new byte[65536], dst = new byte[131072];
            int[] io = new int[2];
            long r = 1;
            int n;
            while ((n = in.read(src)) > 0) {
                int off = 0;
                // ממשיכים גם כשהקלט נגמר, כל עוד המפענח ממלא את כל הפלט
                do {
                    r = Native.zstdStreamRun(h, src, off, n - off, dst, io);
                    if (r < 0) throw new java.io.IOException("הקובץ הדחוס פגום");
                    off += io[0];
                    out.write(dst, 0, io[1]);
                } while (off < n || io[1] == dst.length);
            }
            if (r != 0) throw new java.io.IOException("ההורדה נקטעה באמצע");
        } finally {
            Native.zstdStreamFree(h);
        }
    }

    static boolean isSqlite(File f) {
        byte[] head = new byte[16];
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                return in.read(head) == 16 && new String(head, 0, 15, "US-ASCII").equals("SQLite format 3");
            } finally {
                in.close();
            }
        } catch (java.io.IOException e) {
            return false;
        }
    }

    /** קובץ ספרים שכמעט כולו נמצא גם בקבצים אחרים (עותק ישן בשם אחר). */
    static final class Copy {
        File file;
        int total, also;

        String ask() {
            int only = total - also;
            return also + " מתוך " + total + " החלקים שבקובץ " + file.getName() + " נמצאים גם בקבצים אחרים."
                    + (only == 0 ? "" : only == 1 ? " חלק אחד נמצא רק בו, ולא יהיה ברשימה אחרי המחיקה." : " " + only + " נמצאים רק בו, ולא יהיו ברשימה אחרי המחיקה.")
                    + "\n\nלמחוק אותו? יתפנו " + (file.length() >> 20) + "MB.";
        }
    }

    /** העותק הכפול הישן ביותר, או null. 26.12.2026: seforim.db מ-21.12 לצד seforim-pack-1.db מ-25.12, אותם ספרים. */
    static synchronized Copy copy(Context c) {
        if (open(c) != null) return null;
        loadBooks();
        Copy best = null;
        for (Src s : srcs) {
            Set<Long> ids = ids(s);
            if (ids.size() < 20) continue;
            boolean newer = false;
            Set<Long> rest = new HashSet<>();
            for (Src o : srcs) {
                if (o == s || o.file.lastModified() < s.file.lastModified()) continue;
                newer = true;
                rest.addAll(ids(o));
            }
            if (!newer) continue;
            int also = 0;
            for (Long id : ids) if (rest.contains(id)) also++;
            if (also * 10 < ids.size() * 9 || best != null && best.file.lastModified() <= s.file.lastModified()) continue;
            best = new Copy();
            best.file = s.file;
            best.total = ids.size();
            best.also = also;
        }
        return best;
    }

    private static Set<Long> ids(Src s) {
        if (s.v2) return s.bookPos.keySet();
        Set<Long> out = new HashSet<>();
        Cursor cur = s.db.rawQuery("SELECT id FROM book", null);
        try {
            while (cur.moveToNext()) out.add(cur.getLong(0));
        } finally {
            cur.close();
        }
        return out;
    }

    /** אחרי אישור בלבד. */
    static String deleteCopy(File f) {
        close();
        long n = f.length();
        boolean ok = f.delete();
        rescan();
        Files.log("מחיקת עותק כפול של ספרים: " + f.getAbsolutePath() + (ok ? "" : " - נכשלה"));
        return ok ? "הקובץ נמחק, והתפנו " + (n >> 20) + "MB." : "הטלפון לא נתן למחוק את " + f.getName() + ".";
    }

    /** מהדורת המאגר שבטלפון (לבחירת אינדקס מתאים), או -1. */
    static synchronized long editionOf(Context c) {
        if (open(c) != null) return -1;
        return edition();
    }

    /** יש את המאגר המלא (אז מספיק להוריד אינדקס, בלי חבילות ספרים). */
    static synchronized boolean haveFull(Context c) {
        return open(c) == null && full() != null;
    }
}
