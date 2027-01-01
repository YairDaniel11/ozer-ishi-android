package il.ozerishi;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * מה אפשר להוריד (חבילות הספרים, ומאגרי ה-ZIM מדף הגרסאות של קורא ה-ZIM), ותור ההורדות עצמו.
 * ההורדות ממשיכות גם כשיוצאים מהמסך (DownloadsActivity): אחת בכל פעם, עם שירות הרקע (Background) שמחזיק את התהליך.
 */
final class Downloads {
    private Downloads() {}

    static final int BOOKS = 0, INDEX = 1, ZIM = 2;
    static final int IDLE = 0, WAITING = 1, RUNNING = 2, DONE = 3, FAILED = 4;

    /** דף הגרסאות של קורא ה-ZIM (23.12.2026: "לאפשר הורדה דרך האפליקציה - קבצי ה-ZIM שבכתובת הבאה"). */
    private static final String ZIM_API = "https://api.github.com/repos/YairDaniel11/otzaria-zim-plugin/releases?per_page=30";
    private static final String ZIM_BASE = "https://github.com/YairDaniel11/otzaria-zim-plugin/releases/download/v0.5.0/";
    /** תחילת שם הקובץ, השם בעברית, תיאור. */
    private static final String[][] ZIM_NAMES = {
            {"milon-klei-kodesh", "ויקימילון כלי קודש", "מילון עברי וארמי"},
            {"wikisugya", "ויקיסוגיה", ""},
            {"wikishiva", "ויקישיבה", ""},
            {"otzaria-wiki", "ויקיאוצריא", ""},
            {"otzar-hasfarim", "אוצר הספרים היהודי השיתופי", ""},
            {"temple_he", "ויקי בית המקדש", ""},
    };
    /** כשאי אפשר לקרוא את הרשימה (הגבלת בדיקות, או סינון): הקבצים והגדלים כפי שהיו ב-23.12.2026. */
    private static final String[][] ZIM_KNOWN = {
            {"milon-klei-kodesh.zim", "10680656"}, {"wikisugya.zim", "5109648"}, {"wikishiva.zim", "141129193"},
            {"otzaria-wiki.zim", "283643"}, {"otzar-hasfarim.zim", "833497500"}, {"temple_he_all_2026-10.zim", "23281726"},
    };

    static final class Item {
        int kind;
        String name, url, title, group, note = "";
        /** size = ההורדה; phone = המקום בטלפון. */
        long size, phone;
        /** הקובץ שכבר בטלפון, או null. */
        File have;
        /** בטלפון יש גרסה אחרת של אותו קובץ. */
        boolean other;
        /** חלק של אוצריא שעוד לא נפתח להורדה: מוצג עם הסבר. */
        boolean closed;
        Seforim.Pack pack;

        /** "הורדה 2.1 MB · בטלפון 3.4 MB". */
        String sizes() {
            if (size <= 0) return "";
            return phone > size ? "הורדה " + ltr(size) + " · בטלפון " + ltr(phone) : ltr(size);
        }
    }

    /** מצב הורדה אחת. */
    static final class State {
        final Item item;
        final AtomicBoolean cancel = new AtomicBoolean();
        volatile int state = WAITING, pct;
        volatile String error;

        State(Item i) { item = i; }
    }

    private static final Map<String, State> states = Collections.synchronizedMap(new LinkedHashMap<String, State>());
    private static final ExecutorService one = Executors.newSingleThreadExecutor();
    /** נוצר רק בשימוש, כדי שבדיקות יחידה לא יצטרכו Looper. */
    private static final class Main {
        static final Handler H = new Handler(Looper.getMainLooper());
    }
    /** המסך הפתוח, לעדכון (תהליכון ראשי). */
    static volatile Runnable onChange;

    // ---------- הרשימה ----------

    /** "430 KB", "2.1 MB", "162 MB", "1.3 GB": קובץ קטן לא מוצג כ-"0 MB". */
    static String bytes(long b) {
        if (b >= 1024L * 1024 * 1024) return String.format(Locale.ROOT, "%.1f GB", b / 1073741824.0);
        if (b >= 10L * 1024 * 1024) return Math.round(b / 1048576.0) + " MB";
        if (b >= 1024 * 1024) return String.format(Locale.ROOT, "%.1f MB", b / 1048576.0).replace(".0 ", " ");
        return Math.max(1, Math.round(b / 1024.0)) + " KB";
    }

    /** בתוך משפט בעברית: "4.9 MB" ולא "MB 4.9", ובלי שבירת שורה באמצע. */
    static String ltr(long b) {
        return "\u200E" + bytes(b).replace(' ', '\u00A0') + "\u200E";
    }

    private static final java.util.regex.Pattern WORDS = java.util.regex.Pattern.compile("(?<![\\d.,])(\\d+(?:\\.\\d+)?) (קילו|מגה|ג'יגה|טרה)(?![א-ת\\w'\"])");

    /** גדלים על המסך: "342 קילו" -> "342 KB", גם מגה, ג'יגה וטרה. ההקראה נשארת במילים. */
    static String sizes(String text) {
        if (text == null) return null;
        java.util.regex.Matcher m = WORDS.matcher(text);
        StringBuffer b = new StringBuffer();
        while (m.find()) {
            String u = m.group(2);
            m.appendReplacement(b, "\u200E" + m.group(1) + "\u00A0" + (u.equals("קילו") ? "KB" : u.equals("מגה") ? "MB" : u.equals("טרה") ? "TB" : "GB") + "\u200E");
        }
        return m.appendTail(b).toString();
    }

    /** חבילות הספרים (או האינדקס, כשיש בטלפון את המאגר המלא). רשת - בתהליכון רקע. */
    static List<Item> books(Context c) throws Exception {
        boolean full = Seforim.haveFull(c);
        long edition = Seforim.editionOf(c);
        List<File> here = new ArrayList<>(Seforim.packFiles(c));
        if (full) here.addAll(Seforim.indexes(c));
        List<Item> out = new ArrayList<>();
        List<Seforim.Pack> all = Seforim.packs(c);
        if (!Prefs.otzariaOpen(c)) all.addAll(closed(full));
        for (Seforim.Pack p : all) {
            if (!p.own && p.books == full) continue; // עם המאגר המלא מספיק אינדקס; בלעדיו - חבילות ספרים
            Item i = new Item();
            i.pack = p;
            i.kind = p.books ? BOOKS : INDEX;
            i.name = p.name;
            i.url = p.url;
            i.size = p.size;
            i.phone = Math.max(p.size, p.dbSize);
            String[] t = split(p.title);
            i.title = t[0];
            i.group = p.own ? t[1] : "אוצריא: " + (p.books ? t[1] : "אינדקס לחיפוש מהיר");
            i.closed = p.url == null;
            if (edition >= 0 && p.maxLineId >= 0 && p.maxLineId != edition) i.note = "למהדורה אחרת של המאגר";
            for (File f : here) if (f.getName().equalsIgnoreCase(p.name)) i.have = f;
            out.add(i);
        }
        distinct(out);
        return out;
    }

    /** החלקים של אוצריא, כמו שהם ברשימה האמיתית: {קובץ, שם, הורדה, בטלפון}. מוצגים כל עוד הרשימה עצמה לא פתוחה. */
    private static final String[][] OTZARIA = {
            {"seforim-pack-1-b.db", "תנ״ך - ספרי יסוד", "2344131", "3366912"},
            {"seforim-pack-12-b.db", "תלמוד בבלי - ספרי יסוד", "8233712", "11075584"},
            {"seforim-pack-19-b.db", "תלמוד ירושלמי - ספרי יסוד", "3554933", "4710400"},
            {"seforim-pack-25-b.db", "תוספתא - ספרי יסוד", "1287027", "1900544"},
            {"seforim-pack-33-b.db", "מדרש - ספרי יסוד", "22430064", "27545600"},
            {"seforim-pack-40-b.db", "בית שני - ספרי יסוד", "59744", "155648"},
            {"seforim-pack-43-b.db", "הלכה - ספרי יסוד", "9390135", "11718656"},
            {"seforim-pack-5-b.db", "משנה - ספרי יסוד", "1031064", "1519616"},
            {"seforim-pack-1.db", "תנ״ך - מפרשים ושאר הספרים", "154948733", "185806848"},
            {"seforim-pack-1150.db", "שו״ת - מפרשים ושאר הספרים", "288994571", "317997056"},
            {"seforim-pack-1158.db", "ספרות עזר - מפרשים ושאר הספרים", "89456926", "107589632"},
            {"seforim-pack-1178.db", "לימוד יומי - מפרשים ושאר הספרים", "7150949", "9302016"},
            {"seforim-pack-12.db", "תלמוד בבלי - מפרשים ושאר הספרים", "327665558", "384430080"},
            {"seforim-pack-184.db", "סדר התפילה - מפרשים ושאר הספרים", "11085076", "13864960"},
            {"seforim-pack-19.db", "תלמוד ירושלמי - מפרשים ושאר הספרים", "31360953", "38780928"},
            {"seforim-pack-25.db", "תוספתא - מפרשים ושאר הספרים", "1046651", "1527808"},
            {"seforim-pack-33.db", "מדרש - מפרשים ושאר הספרים", "20408823", "26157056"},
            {"seforim-pack-40.db", "בית שני - מפרשים ושאר הספרים", "1468576", "2154496"},
            {"seforim-pack-43.db", "הלכה - מפרשים ושאר הספרים", "423028575", "479305728"},
            {"seforim-pack-5.db", "משנה - מפרשים ושאר הספרים", "45768520", "56049664"},
            {"seforim-pack-522.db", "קבלה - מפרשים ושאר הספרים", "63312615", "73388032"},
            {"seforim-pack-546.db", "מחשבת ישראל - מפרשים ושאר הספרים", "34271184", "39714816"},
            {"seforim-pack-62.db", "חסידות - מפרשים ושאר הספרים", "71640436", "81862656"},
            {"seforim-pack-663.db", "ספרי מוסר - מפרשים ושאר הספרים", "24686139", "29954048"}
    };

    /** full: יש בטלפון את המאגר המלא, ואז מציעים את האינדקס שלו. */
    static List<Seforim.Pack> closed(boolean full) {
        List<Seforim.Pack> out = new ArrayList<>();
        for (String[] o : OTZARIA) {
            Seforim.Pack p = new Seforim.Pack();
            p.books = !full;
            p.name = full ? o[0].replace("-pack-", "-index-") : o[0];
            p.title = o[1];
            p.size = full ? 0 : Long.parseLong(o[2]);
            p.dbSize = full ? 0 : Long.parseLong(o[3]);
            p.maxLineId = -1;
            out.add(p);
        }
        return out;
    }

    /** "משנה" פעמיים (ספרי היסוד, והמפרשים): השנייה נקראת "משנה: מפרשים ועוד". */
    static void distinct(List<Item> items) {
        for (Item a : items) {
            if (a.pack == null || !split(a.pack.title)[1].startsWith("מפרשים")) continue;
            for (Item b : items) {
                if (a != b && b.title.equals(a.title)) {
                    a.title += ": מפרשים ועוד";
                    break;
                }
            }
        }
    }

    private static final String MORE = "ספרים נוספים";

    /** "תנ״ך - ספרי יסוד" -> {"תנ״ך", "ספרי יסוד"}. */
    static String[] split(String title) {
        int i = title.indexOf(" - ");
        // "תנ״ך - ספרים נוספים: תורה, נביאים" -> {"תנ״ך: תורה, נביאים", "ספרים נוספים"}: קבוצה אחת לכולם
        if (i > 0 && title.startsWith(MORE, i + 3)) return new String[]{title.substring(0, i).trim() + title.substring(i + 3 + MORE.length()), MORE};
        return i <= 0 ? new String[]{title, "ספרים"} : new String[]{title.substring(0, i).trim(), title.substring(i + 3).trim()};
    }

    /**
     * מאגרי ה-ZIM. כשרק דף הרשימה חסום - הרשימה הידועה. בלי רשת: רק מה שכבר בטלפון, ו-err[0] אומר למה
     * (31.12.2026: "אין לי גלישה בטלפון, ולמרות זה מוצגת רשימת קבצי הZIM להורדה, זה מטעה").
     */
    static List<Item> zims(Context c, String[] err) {
        List<Item> out;
        try {
            out = parseZims(Updater.json(ZIM_API));
        } catch (Throwable t) {
            Files.log("רשימת קובצי ה-ZIM: " + t);
            out = new ArrayList<>();
            if (!Updater.canDownload()) err[0] = NO_NET;
        }
        if (out.isEmpty()) for (String[] k : ZIM_KNOWN) out.add(zim(k[0], ZIM_BASE + k[0], Long.parseLong(k[1])));
        List<File> here = Files.cachedZims(c, new boolean[1]);
        if (here != null) {
            for (Item i : out) {
                for (File f : here) {
                    if (!f.getName().equalsIgnoreCase(i.name)) continue;
                    i.have = f;
                    i.other = i.size > 0 && f.length() != i.size;
                    if (!i.other) break;
                }
            }
        }
        if (err[0] != null) {
            for (int k = out.size() - 1; k >= 0; k--) {
                if (out.get(k).have == null) out.remove(k);
                else out.get(k).other = false; // אין איך לעדכן עכשיו
            }
        }
        return out;
    }

    static final String NO_NET = "אין עכשיו חיבור לאינטרנט, ולכן אי אפשר להוריד.";

    /** קובצי ה-.zim מכל הגרסאות, מהחדשה; אותו שם - פעם אחת. */
    static List<Item> parseZims(String json) throws org.json.JSONException {
        Map<String, Item> out = new LinkedHashMap<>();
        JSONArray rels = new JSONArray(json);
        for (int r = 0; r < rels.length(); r++) {
            JSONObject rel = rels.optJSONObject(r);
            JSONArray assets = rel == null || rel.optBoolean("draft") ? null : rel.optJSONArray("assets");
            if (assets == null) continue;
            for (int k = 0; k < assets.length(); k++) {
                JSONObject a = assets.optJSONObject(k);
                String n = a == null ? "" : a.optString("name", ""), url = a == null ? "" : a.optString("browser_download_url", "");
                if (!n.matches("[\\w.\\-]+\\.zim") || !url.startsWith("https://github.com/") || out.containsKey(n)) continue;
                out.put(n, zim(n, url, a.optLong("size", 0)));
            }
        }
        List<Item> l = new ArrayList<>(out.values());
        Collections.sort(l, new java.util.Comparator<Item>() {
            @Override public int compare(Item x, Item y) { return rank(x.name) - rank(y.name); }
        });
        return l;
    }

    private static int rank(String name) {
        for (int i = 0; i < ZIM_NAMES.length; i++) if (name.startsWith(ZIM_NAMES[i][0])) return i;
        return ZIM_NAMES.length;
    }

    private static Item zim(String name, String url, long size) {
        Item i = new Item();
        i.kind = ZIM;
        i.name = name;
        i.url = url;
        i.size = i.phone = size;
        i.group = "מאגרי ויקי תורניים (ZIM)";
        int k = rank(name);
        i.title = k < ZIM_NAMES.length ? ZIM_NAMES[k][1] : name.replaceAll("\\.zim$", "").replace('_', ' ').replace('-', ' ');
        i.note = k < ZIM_NAMES.length ? ZIM_NAMES[k][2] : "";
        return i;
    }

    // ---------- התור ----------

    static State state(Item i) {
        return states.get(i.name);
    }

    static boolean active() {
        synchronized (states) {
            for (State s : states.values()) if (s.state == WAITING || s.state == RUNNING) return true;
        }
        return false;
    }

    /** יורד עכשיו מאגר ZIM (ולא ספרים) - לאיזה מסך לפתוח מההתראה. */
    static boolean zimRunning() {
        synchronized (states) {
            for (State s : states.values()) if (s.state == RUNNING) return s.item.kind == ZIM;
        }
        return false;
    }

    /** לשורת ההתראה: "מוריד: תנ״ך · 45%". null = אין הורדה. */
    static String line() {
        synchronized (states) {
            for (State s : states.values()) if (s.state == RUNNING) return "מוריד: " + s.item.title + " · " + s.pct + "%";
        }
        return active() ? "מוריד..." : null;
    }

    static void cancel(Item i) {
        State s = states.get(i.name);
        if (s == null) return;
        s.cancel.set(true);
        if (s.state == WAITING) states.remove(i.name);
        changed();
    }

    static void start(Context ctx, Item i) {
        final Context c = ctx.getApplicationContext();
        final State s = new State(i);
        synchronized (states) {
            State old = states.get(i.name);
            if (old != null && (old.state == WAITING || old.state == RUNNING)) return;
            states.put(i.name, s);
        }
        changed();
        Background.apply(c);
        one.execute(new Runnable() {
            @Override public void run() {
                if (!s.cancel.get()) {
                    PowerManager.WakeLock wl = null;
                    try {
                        wl = ((PowerManager) c.getSystemService(Context.POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ozerishi:download");
                        wl.acquire(6 * 3600 * 1000L);
                    } catch (Throwable ignored) {
                    }
                    try {
                        fetch(c, s);
                    } finally {
                        if (wl != null && wl.isHeld()) wl.release();
                    }
                }
                // לא מיד: הורדה שנכשלת ברגע הראשון הייתה עוצרת את השירות לפני שהספיק לעלות (קריסה מאנדרואיד 8)
                Main.H.postDelayed(new Runnable() {
                    @Override public void run() { Background.apply(c); }
                }, 3000);
            }
        });
    }

    private static void fetch(Context c, final State s) {
        final Item i = s.item;
        s.state = RUNNING;
        changed();
        Updater.Progress p = new Updater.Progress() {
            @Override public void onProgress(int pct) {
                s.pct = pct;
                changed();
            }
        };
        String msg;
        try {
            File f = i.kind == ZIM ? zimFile(c, i, p, s.cancel) : Seforim.download(c, i.pack, p, s.cancel);
            i.have = f;
            i.other = false;
            if (i.kind == ZIM) Core.get(c).assistant.wiki().rescan(c);
            else Seforim.close();
            s.state = DONE;
            msg = "ירד: " + i.title;
            Files.log("הורדה הושלמה: " + f.getAbsolutePath());
        } catch (Throwable t) {
            if (s.cancel.get()) {
                states.remove(i.name);
                changed();
                return;
            }
            s.error = Files.why(t);
            s.state = FAILED;
            msg = "ההורדה של " + i.title + " נכשלה: " + s.error;
            Files.log(msg);
        }
        changed();
        final String m = msg;
        final Context app = c;
        if (onChange == null) Main.H.post(new Runnable() {
            @Override public void run() { android.widget.Toast.makeText(app, m, android.widget.Toast.LENGTH_LONG).show(); }
        });
    }

    /** לתיקייה שבה כבר נמצא הקובץ, או לתיקיית העוזר. הורדה שנקטעה ממשיכה מאותו מקום. */
    private static File zimFile(Context c, Item i, Updater.Progress p, AtomicBoolean cancel) throws IOException {
        File dir = i.have != null && i.have.getParentFile().canWrite() ? i.have.getParentFile() : Files.dataDir(c);
        File f = new File(dir, i.name);
        room(dir, i.size - new File(f.getPath() + ".part").length());
        return Updater.fetch(i.url, i.size, f, p, cancel);
    }

    /** זורק הודעה ברורה כשאין מקום. */
    static void room(File dir, long need) throws IOException {
        long free = dir.getUsableSpace();
        if (free > 0 && need + 20L * 1024 * 1024 > free) {
            throw new IOException("אין מספיק מקום בטלפון: צריך " + ltr(need) + ", ופנויים " + ltr(free) + ".");
        }
    }

    private static long told;

    private static void changed() {
        Main.H.post(new Runnable() {
            @Override public void run() {
                Runnable r = onChange;
                if (r != null) r.run();
                long now = android.os.SystemClock.uptimeMillis();
                if (now - told > 1500) {
                    told = now;
                    Background.refresh();
                }
            }
        });
    }

    /** סופר את מה שנקרא מהרשת (לפני הפתיחה מהדחיסה), ועוצר כשמבטלים. */
    static final class Counter extends FilterInputStream {
        private final long total;
        private final Updater.Progress p;
        private final AtomicBoolean cancel;
        private long got;
        private int last = -1;

        Counter(InputStream in, long total, Updater.Progress p, AtomicBoolean cancel) {
            super(in);
            this.total = total;
            this.p = p;
            this.cancel = cancel;
        }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b >= 0) step(1);
            return b;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) step(n);
            return n;
        }

        private void step(int n) throws IOException {
            if (cancel != null && cancel.get()) throw new IOException("בוטל");
            got += n;
            int pct = total > 0 ? (int) Math.min(100, got * 100 / total) : 0;
            if (p != null && pct != last) p.onProgress(last = pct);
        }
    }
}
