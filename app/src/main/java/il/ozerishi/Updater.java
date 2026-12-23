package il.ozerishi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.net.ConnectivityManager;
import android.net.NetworkInfo;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;

/**
 * עדכון גרסה מתוך האפליקציה: בודק את ה-Release האחרון ב-GitHub, מוריד את ה-APK ופותח את מסך ההתקנה.
 * זו הפעולה היחידה באפליקציה שמשתמשת ברשת. בדיקה אוטומטית - רק כשיש חיבור, לכל היותר פעם ב-12 שעות.
 */
final class Updater {
    private Updater() {}

    private static final String API = "https://api.github.com/repos/YairDaniel11/ozer-ishi-android/releases/latest";
    /** דף הגרסה האחרונה (להורדה ידנית; בגרסה הקלה - גם קובץ מודל ההכתבה). */
    static final String PAGE = "https://github.com/YairDaniel11/ozer-ishi-android/releases/latest";
    /** כל הגרסאות (מהחדשה): קובץ מודל ההכתבה לא חייב להיות בגרסה האחרונה. */
    private static final String RELEASES = "https://api.github.com/repos/YairDaniel11/ozer-ishi-android/releases?per_page=15";
    private static final long CHECK_EVERY = 12 * 3600 * 1000L;
    private static final long POSTPONE = 3 * 24 * 3600 * 1000L;
    static final String AUTHORITY = "il.ozerishi.apk";

    static final class Info {
        String tag, notes, url;
        long size;
    }

    interface Progress {
        void onProgress(int pct);
    }

    /** נוצר רק בשימוש הראשון, כדי שבדיקות יחידה של הפונקציות הטהורות לא יצטרכו Looper. */
    private static final class Main {
        static final Handler H = new Handler(Looper.getMainLooper());
    }
    private static volatile boolean busy;

    // ---------- גרסאות ----------

    /** הגרסה כפי שמציגים אותה, עם מספר הבנייה: "v1.5 (43)". */
    static String shown(Context c) {
        try {
            return SettingsActivity.versionText(current(c), c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode);
        } catch (Exception e) {
            return current(c);
        }
    }

    static String current(Context c) {
        try {
            String v = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
            return v == null ? "" : v;
        } catch (Exception e) {
            return "";
        }
    }

    /** "v1.12" -> {1, 12}. */
    static int[] parse(String v) {
        List<Integer> out = new ArrayList<>();
        for (String p : v.replaceAll("[^0-9.]", "").split("\\.")) {
            if (p.length() == 0) continue;
            try { out.add(Integer.parseInt(p)); } catch (NumberFormatException ignored) { }
        }
        int[] a = new int[out.size()];
        for (int i = 0; i < a.length; i++) a[i] = out.get(i);
        return a;
    }

    static boolean newer(String latest, String current) {
        int[] a = parse(latest), b = parse(current);
        for (int i = 0; i < Math.max(a.length, b.length); i++) {
            int x = i < a.length ? a[i] : 0, y = i < b.length ? b[i] : 0;
            if (x != y) return x > y;
        }
        return false;
    }

    static boolean online(Context c) {
        try {
            ConnectivityManager cm = (ConnectivityManager) c.getSystemService(Context.CONNECTIVITY_SERVICE);
            NetworkInfo ni = cm == null ? null : cm.getActiveNetworkInfo();
            return ni != null && ni.isConnected();
        } catch (Throwable t) {
            return false;
        }
    }

    // ---------- רשת ----------

    /** כמה מחכים לתשובה ראשונה מהאתר. "מחובר" עדיין לא אומר שיש אינטרנט, ובלי זה בירור הכתובת לבדו חיכה חצי דקה ויותר. */
    static final int REACH_MS = 6000;
    private static volatile String reachedHost = "";
    private static volatile long reachedAt;

    /**
     * בדיקה מהירה שהאתר עונה: בירור הכתובת וחיבור, יחד עד ms. זורק UnknownHostException כשאין תשובה
     * (Files.why: "אין חיבור לאינטרנט, או שהאתר חסום ברשת"). הצלחה בתוקף לדקה.
     */
    static void reach(final String host, final int port, int ms) throws IOException {
        if (host.equals(reachedHost) && System.currentTimeMillis() - reachedAt < 60000) return;
        final java.util.concurrent.CountDownLatch done = new java.util.concurrent.CountDownLatch(1);
        final boolean[] ok = {false};
        final int each = ms;
        // InetAddress לא מקבל הגבלת זמן, ולכן בתהליכון נפרד: אם הוא תקוע - ממשיכים בלעדיו
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    for (InetAddress a : InetAddress.getAllByName(host)) {
                        Socket s = new Socket();
                        try {
                            s.connect(new java.net.InetSocketAddress(a, port), each);
                            ok[0] = true;
                            break;
                        } catch (IOException ignored) {
                        } finally {
                            try { s.close(); } catch (IOException ignored) { }
                        }
                    }
                } catch (Throwable ignored) {
                }
                done.countDown();
            }
        }, "net-reach");
        t.setDaemon(true);
        t.start();
        try {
            done.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            throw new java.io.InterruptedIOException("בוטל");
        }
        if (!ok[0]) throw new java.net.UnknownHostException(host);
        reachedHost = host;
        reachedAt = System.currentTimeMillis();
    }

    /** יש שרת מתווך (proxy) בהגדרות הרשת: חיבור ישיר לא אומר כלום. */
    private static boolean viaProxy(URL u) {
        try {
            for (java.net.Proxy p : java.net.ProxySelector.getDefault().select(u.toURI())) {
                if (p.type() != java.net.Proxy.Type.DIRECT) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    /** ההצפנה של הטלפון עצמו: אנדרואיד 4.4 תומך ב-TLS 1.2 אבל לא מפעיל אותו כברירת מחדל. ראו גם ModernTls. */
    private static final class Tls12 extends SSLSocketFactory {
        private final SSLSocketFactory base;

        Tls12() throws Exception {
            SSLContext ctx = SSLContext.getInstance("TLSv1.2");
            ctx.init(null, null, null);
            base = ctx.getSocketFactory();
        }

        private Socket fix(Socket s) {
            if (s instanceof SSLSocket) {
                SSLSocket ss = (SSLSocket) s;
                List<String> p = new ArrayList<>();
                for (String x : ss.getSupportedProtocols()) if (x.startsWith("TLS")) p.add(x);
                ss.setEnabledProtocols(p.toArray(new String[0]));
            }
            return s;
        }

        @Override public String[] getDefaultCipherSuites() { return base.getDefaultCipherSuites(); }
        @Override public String[] getSupportedCipherSuites() { return base.getSupportedCipherSuites(); }
        @Override public Socket createSocket(Socket s, String host, int port, boolean auto) throws IOException { return fix(base.createSocket(s, host, port, auto)); }
        @Override public Socket createSocket(String host, int port) throws IOException { return fix(base.createSocket(host, port)); }
        @Override public Socket createSocket(String host, int port, InetAddress la, int lp) throws IOException { return fix(base.createSocket(host, port, la, lp)); }
        @Override public Socket createSocket(InetAddress host, int port) throws IOException { return fix(base.createSocket(host, port)); }
        @Override public Socket createSocket(InetAddress a, int port, InetAddress la, int lp) throws IOException { return fix(base.createSocket(a, port, la, lp)); }
    }

    private static SSLSocketFactory tls;

    /** פתיחת חיבור עם מעקב ידני אחרי הפניות (כדי שכל קפיצה תקבל TLS 1.2). */
    static HttpURLConnection open(String url, String accept) throws IOException {
        return open(url, accept, 0);
    }

    /**
     * חיבור אחד, אחרי שהתשובה הגיעה. עד אנדרואיד 5 - קודם ההצפנה המעודכנת (ModernTls), ואם היא נכשלת
     * גם ההצפנה של הטלפון עצמו (Tls12): יש רשתות שרק איתה עובדות.
     */
    private static HttpURLConnection connect(URL u, String accept, long from) throws IOException {
        SSLSocketFactory modern = "https".equals(u.getProtocol()) ? ModernTls.get() : null;
        if (modern == null) return connect(u, accept, from, null);
        try {
            return connect(u, accept, from, modern);
        } catch (javax.net.ssl.SSLException e) {
            try {
                return connect(u, accept, from, null);
            } catch (IOException e2) {
                android.util.Log.w("ozerishi", "Tls12", e2);
                throw e;
            }
        } catch (RuntimeException e) {
            android.util.Log.w("ozerishi", "ModernTls", e);
            return connect(u, accept, from, null);
        }
    }

    private static HttpURLConnection connect(URL u, String accept, long from, SSLSocketFactory with) throws IOException {
        HttpURLConnection c = (HttpURLConnection) u.openConnection();
        if (c instanceof HttpsURLConnection && Build.VERSION.SDK_INT < 21) {
            try {
                if (with == null && tls == null) tls = new Tls12();
                ((HttpsURLConnection) c).setSSLSocketFactory(with != null ? with : tls);
            } catch (Exception ignored) {
            }
        }
        c.setInstanceFollowRedirects(false);
        c.setConnectTimeout(10000);
        c.setReadTimeout(30000);
        c.setRequestProperty("User-Agent", "ozer-ishi-android");
        if (accept != null) c.setRequestProperty("Accept", accept);
        if (from > 0) c.setRequestProperty("Range", "bytes=" + from + "-");
        try {
            c.getResponseCode();
        } catch (IOException e) {
            c.disconnect();
            throw e;
        }
        return c;
    }

    /** from > 0: המשך הורדה מהבית הזה (Range); התשובה 206, או 200 כשהשרת שולח את הכול מההתחלה. */
    static HttpURLConnection open(String url, String accept, long from) throws IOException {
        for (int hop = 0; hop < 8; hop++) {
            URL u = new URL(url);
            if (!viaProxy(u)) reach(u.getHost(), u.getPort() > 0 ? u.getPort() : u.getDefaultPort(), REACH_MS);
            HttpURLConnection c = connect(u, accept, from);
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null) throw new IOException("הפניה בלי כתובת");
                url = new URL(new URL(url), loc).toString();
                continue;
            }
            if (code != 200 && !(code == 206 && from > 0)) {
                c.disconnect();
                throw new IOException(code == 403 || code == 418 || code == 451
                        ? "השרת חסם את הבקשה (אולי בגלל סינון הרשת, או יותר מדי בדיקות בזמן קצר). כדאי לנסות מאוחר יותר."
                        : code == 404 ? "הקובץ לא נמצא בשרת."
                        : code >= 500 ? "תקלה זמנית בשרת. כדאי לנסות מאוחר יותר."
                        : "השרת החזיר שגיאה (" + code + ").");
            }
            return c;
        }
        throw new IOException("יותר מדי הפניות");
    }

    /** הגרסה האחרונה ב-GitHub (APK מאותו סוג כמו המותקן: מלא או קל). */
    static Info check(Context c) throws Exception {
        return check(ModelImport.lite(c));
    }

    static Info check(boolean lite) throws Exception {
        JSONObject o = new JSONObject(json(API));
        Info i = new Info();
        i.tag = o.optString("tag_name", "");
        i.notes = o.optString("body", "");
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            List<String> names = new ArrayList<>();
            for (int k = 0; k < assets.length(); k++) names.add(assets.getJSONObject(k).optString("name", ""));
            int k = ModelSearch.pickApk(names, lite); // efrul-port: lite - אותו סוג כמו המותקן
            if (k >= 0) {
                JSONObject a = assets.getJSONObject(k);
                i.url = a.optString("browser_download_url", null);
                i.size = a.optLong("size", 0);
            }
        }
        if (i.tag.length() == 0 || i.url == null) throw new IOException("לא נמצא קובץ התקנה בגרסה האחרונה");
        return i;
    }

    static String json(String url) throws IOException {
        HttpURLConnection c = open(url, "application/vnd.github+json");
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        InputStream in = c.getInputStream();
        try {
            byte[] b = new byte[8192];
            int n;
            while ((n = in.read(b)) > 0) buf.write(b, 0, n);
        } finally {
            in.close();
            c.disconnect();
        }
        return buf.toString("UTF-8");
    }

    /** קובץ מודל ההכתבה בגרסה הציבורית החדשה ביותר שיש בה אותו (גרסה קלה). */
    static Info checkModel() throws Exception {
        Info i = modelAsset(json(RELEASES));
        if (i == null) throw new IOException("קובץ מודל ההכתבה עוד לא פורסם בדף הגרסאות של עוזר אישי.");
        return i;
    }

    /** מתוך רשימת הגרסאות של GitHub (מהחדשה לישנה): הראשונה שאינה טיוטה או גרסת ניסיון ויש בה את קובץ המודל. null = אין. Java טהור עם org.json. */
    static Info modelAsset(String json) throws org.json.JSONException {
        JSONArray rels = new JSONArray(json);
        for (int r = 0; r < rels.length(); r++) {
            JSONObject rel = rels.optJSONObject(r);
            if (rel == null || rel.optBoolean("draft") || rel.optBoolean("prerelease")) continue;
            JSONArray assets = rel.optJSONArray("assets");
            if (assets == null) continue;
            for (int k = 0; k < assets.length(); k++) {
                JSONObject a = assets.optJSONObject(k);
                if (a == null || !ModelSearch.NAME.equalsIgnoreCase(a.optString("name", ""))) continue;
                String url = a.optString("browser_download_url", "");
                if (!url.startsWith("https://")) continue;
                Info i = new Info();
                i.tag = rel.optString("tag_name", "");
                i.url = url;
                i.size = a.optLong("size", 0);
                return i;
            }
        }
        return null;
    }

    /**
     * הורדה לקובץ f עם המשך: חלק שכבר ירד (f.part) נשמר בין ניסיונות, כי ברשת איטית הורדה של עשרות MB נקטעת.
     * size = הגודל הצפוי (0 = לא ידוע).
     */
    static File fetch(String url, long size, File f, Progress p, AtomicBoolean cancel) throws IOException {
        if (f.isFile() && size > 0 && f.length() == size) return f;
        File tmp = new File(f.getPath() + ".part");
        long have = tmp.isFile() ? tmp.length() : 0;
        if (size > 0 && have >= size) {
            tmp.delete();
            have = 0;
        }
        HttpURLConnection conn = open(url, null, have);
        boolean resume = have > 0 && conn.getResponseCode() == 206;
        if (!resume) have = 0;
        int len = conn.getContentLength();
        long total = size > 0 ? size : len > 0 ? have + len : 0;
        InputStream in = conn.getInputStream();
        OutputStream out = new FileOutputStream(tmp, resume);
        try {
            byte[] b = new byte[64 * 1024];
            long got = have;
            int n, last = -1;
            while ((n = in.read(b)) > 0) {
                if (cancel.get()) throw new IOException("בוטל");
                out.write(b, 0, n);
                got += n;
                int pct = total > 0 ? (int) (got * 100 / total) : 0;
                if (pct != last) {
                    last = pct;
                    p.onProgress(pct);
                }
            }
        } finally {
            try { out.close(); } catch (IOException ignored) { }
            try { in.close(); } catch (IOException ignored) { }
            conn.disconnect();
        }
        if (size > 0 && tmp.length() != size) {
            if (tmp.length() > size) tmp.delete();
            throw new IOException("ההורדה נקטעה באמצע. כדאי לנסות שוב - היא תמשיך מאיפה שנעצרה.");
        }
        f.delete();
        if (!tmp.renameTo(f)) throw new IOException("לא הצלחתי לשמור את הקובץ");
        return f;
    }

    static File dir(Context c) {
        File d = c.getExternalFilesDir("update");
        if (d == null) d = new File(c.getFilesDir(), "update");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    /** מוריד את ה-APK (או משתמש בהורדה קודמת שהושלמה). */
    static File download(Context c, Info i, Progress p, AtomicBoolean cancel) throws IOException {
        File f = new File(dir(c), "ozer-ishi-" + i.tag.replaceAll("[^A-Za-z0-9.]", "") + ".apk");
        if (f.isFile() && i.size > 0 && f.length() == i.size) return f;
        File tmp = new File(f.getPath() + ".part");
        HttpURLConnection conn = open(i.url, null);
        long total = i.size > 0 ? i.size : conn.getContentLength();
        InputStream in = conn.getInputStream();
        OutputStream out = new FileOutputStream(tmp);
        try {
            byte[] b = new byte[64 * 1024];
            long got = 0;
            int n, last = -1;
            while ((n = in.read(b)) > 0) {
                if (cancel.get()) throw new IOException("בוטל");
                out.write(b, 0, n);
                got += n;
                int pct = total > 0 ? (int) (got * 100 / total) : 0;
                if (pct != last) {
                    last = pct;
                    p.onProgress(pct);
                }
            }
        } finally {
            try { out.close(); } catch (IOException ignored) { }
            try { in.close(); } catch (IOException ignored) { }
            conn.disconnect();
        }
        if (i.size > 0 && tmp.length() != i.size) {
            tmp.delete();
            throw new IOException("ההורדה לא הושלמה");
        }
        f.delete();
        if (!tmp.renameTo(f)) throw new IOException("לא הצלחתי לשמור את הקובץ");
        f.setReadable(true, false); // מתקין החבילות באנדרואיד ישן קורא את הקובץ ישירות
        return f;
    }

    /** מחיקת הורדות ישנות (אחרי שהעדכון הותקן). */
    static void clean(Context c) {
        File[] l = dir(c).listFiles();
        if (l == null) return;
        String cur = current(c);
        for (File f : l) {
            String n = f.getName();
            String v = n.replace("ozer-ishi-", "").replace(".apk.part", "").replace(".apk", "");
            if (!newer(v, cur)) f.delete();
        }
    }

    // ---------- ממשק ----------

    // ---------- עדכון בלי אינטרנט: קובץ APK שהגיע בבלוטות' או הורד במחשב ----------

    /** קובץ התקנה של העוזר שנמצא במכשיר. */
    static final class Local {
        File file;
        String version;
    }

    /** התיקיות שאליהן מגיעים קבצים: הורדות, בלוטות', "שליחה קלה", Ozer (גם בכרטיס הזיכרון). */
    static List<File> localDirs() {
        List<File> roots = new ArrayList<>();
        roots.add(android.os.Environment.getExternalStorageDirectory());
        for (String p : new String[]{"/storage/sdcard1", "/storage/extSdCard", "/mnt/extSdCard", "/mnt/sdcard2", "/storage/external_SD"}) {
            File f = new File(p);
            if (f.isDirectory()) roots.add(f);
        }
        List<File> out = new ArrayList<>();
        for (File r : roots) {
            for (String sub : LOCAL_SUBDIRS) {
                File d = new File(r, sub);
                if (d.isDirectory() && !out.contains(d)) out.add(d);
            }
        }
        return out;
    }

    static final String[] LOCAL_SUBDIRS = {"Download", "Download/Bluetooth", "Download/שליחה קלה", "bluetooth", "Bluetooth",
            "downloads", "Ozer"};

    /** האם שם הקובץ נראה כמו קובץ התקנה (בלי .part של הורדה שלא הסתיימה). */
    static boolean looksLikeApk(String name) {
        String n = name.toLowerCase(java.util.Locale.ROOT);
        return n.endsWith(".apk");
    }

    /** הגרסה החדשה ביותר של העוזר שנמצאה בתיקיות, אם היא חדשה מהמותקנת; אחרת null. */
    static Local findLocal(Context c) {
        String cur = current(c);
        Local best = null;
        android.content.pm.PackageManager pm = c.getPackageManager();
        for (File d : localDirs()) {
            File[] l = d.listFiles();
            if (l == null) continue;
            for (File f : l) {
                if (!f.isFile() || !looksLikeApk(f.getName()) || f.length() > 200L * 1024 * 1024) continue;
                try {
                    android.content.pm.PackageInfo pi = pm.getPackageArchiveInfo(f.getPath(), 0);
                    if (pi == null || !c.getPackageName().equals(pi.packageName) || pi.versionName == null) continue;
                    if (!newer(pi.versionName, cur)) continue;
                    if (best != null && !newer(pi.versionName, best.version)) continue;
                    best = new Local();
                    best.file = f;
                    best.version = pi.versionName;
                } catch (Throwable t) {
                    Files.log("בדיקת קובץ עדכון " + f.getName() + ": " + t);
                }
            }
        }
        return best;
    }

    /** הצעה להתקין קובץ שנמצא במכשיר. */
    static void offerLocal(final Activity a, final Ui ui, final Local l) {
        String where = l.file.getParentFile() == null ? "" : l.file.getParentFile().getName();
        String body = "נמצא במכשיר קובץ עדכון של עוזר אישי, בלי צורך באינטרנט.\nהגרסה המותקנת: " + shown(a)
                + "\nהגרסה בקובץ: " + l.version + "\nהקובץ: " + l.file.getName() + (where.length() > 0 ? " (בתיקייה " + where + ")" : "");
        ui.confirm("יש קובץ עדכון", body, "התקן", "אחר כך", new Runnable() {
            @Override public void run() { installLocal(a, ui, l); }
        }, new Runnable() {
            @Override public void run() { Prefs.setPostponed(a, l.version, System.currentTimeMillis()); }
        });
    }

    /** מעתיק את הקובץ לתיקיית העדכונים של העוזר (משם מתקין החבילות מקבל אותו בכל גרסת אנדרואיד) ומתקין. */
    private static void installLocal(final Activity a, final Ui ui, final Local l) {
        busy = true;
        final Context app = a.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                File copy = null;
                String err = null;
                try {
                    File f = new File(dir(app), "ozer-ishi-" + l.version.replaceAll("[^A-Za-z0-9.]", "") + ".apk");
                    File tmp = new File(f.getPath() + ".part");
                    InputStream in = new java.io.FileInputStream(l.file);
                    OutputStream out = new FileOutputStream(tmp);
                    try {
                        byte[] b = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(b)) > 0) out.write(b, 0, n);
                    } finally {
                        try { out.close(); } catch (IOException ignored) { }
                        try { in.close(); } catch (IOException ignored) { }
                    }
                    f.delete();
                    if (!tmp.renameTo(f)) throw new IOException("לא הצלחתי להעתיק את הקובץ");
                    f.setReadable(true, false);
                    copy = f;
                } catch (Throwable t) {
                    err = Files.why(t);
                    Files.log("העתקת קובץ עדכון: " + t);
                }
                final File apk = copy;
                final String e = err;
                Main.H.post(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        if (a.isFinishing()) return;
                        if (apk == null) ui.message("העדכון נכשל", "לא הצלחתי להכין את הקובץ להתקנה.\n" + e);
                        else install(a, ui, apk);
                    }
                });
            }
        }, "update-local").start();
    }

    private static boolean postponed(Context c, String tag) {
        return tag.equals(Prefs.postponedTag(c)) && System.currentTimeMillis() - Prefs.postponedAt(c) < POSTPONE;
    }

    /** בפתיחת האפליקציה: קודם קובץ עדכון שכבר במכשיר; אחר כך בדיקה שקטה ברשת (לכל היותר פעם ב-12 שעות). */
    static void autoCheck(final Activity a, final Ui ui) {
        if (!Prefs.autoUpdate(a) || busy) return;
        long now = System.currentTimeMillis();
        final boolean net = now - Prefs.lastUpdateCheck(a) >= CHECK_EVERY && online(a);
        if (net) Prefs.setLastUpdateCheck(a, now);
        final Context app = a.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    final Local l = findLocal(app);
                    if (l != null && !postponed(app, l.version)) {
                        Main.H.post(new Runnable() {
                            @Override public void run() {
                                if (!a.isFinishing() && !busy) offerLocal(a, ui, l);
                            }
                        });
                        return;
                    }
                } catch (Throwable t) {
                    Files.log("חיפוש קובץ עדכון: " + t);
                }
                if (!net) return;
                try {
                    clean(app);
                    final Info i = check(app);
                    if (!newer(i.tag, current(app))) return;
                    if (i.tag.equals(Prefs.postponedTag(app))
                            && System.currentTimeMillis() - Prefs.postponedAt(app) < POSTPONE) return;
                    Main.H.post(new Runnable() {
                        @Override public void run() {
                            if (!a.isFinishing()) offer(a, ui, i);
                        }
                    });
                } catch (Throwable t) {
                    Files.log("בדיקת עדכון: " + t);
                }
            }
        }, "update-check").start();
    }

    /** מההגדרות: בדיקה עם תשובה גלויה. */
    static void manualCheck(final Activity a, final Ui ui) {
        if (busy) return;
        if (!online(a)) {
            // בלי רשת: אולי הגיע קובץ עדכון בבלוטות' או הועתק מהמחשב
            final Ui.Progress p = ui.progress("עדכון גרסה", "אין רשת - מחפש קובץ עדכון במכשיר...", null);
            final Context app = a.getApplicationContext();
            new Thread(new Runnable() {
                @Override public void run() {
                    Local found = null;
                    try { found = findLocal(app); } catch (Throwable t) { Files.log("חיפוש קובץ עדכון: " + t); }
                    final Local l = found;
                    Main.H.post(new Runnable() {
                        @Override public void run() {
                            try { p.dialog.dismiss(); } catch (Throwable ignored) { }
                            if (a.isFinishing()) return;
                            if (l != null) {
                                offerLocal(a, ui, l);
                                return;
                            }
                            ui.message("עדכון גרסה", "אין חיבור לרשת. הגרסה המותקנת: " + shown(a) + ".\n\n"
                                    + "אפשר לעדכן גם בלי אינטרנט: לשלוח לטלפון את קובץ ה-APK בבלוטות' או להעתיק אותו מהמחשב לתיקיית ההורדות (Download). "
                                    + "העוזר ימצא אותו ויציע להתקין.");
                        }
                    });
                }
            }, "update-local-find").start();
            return;
        }
        final AtomicBoolean stop = new AtomicBoolean();
        final Ui.Progress d = ui.progress("עדכון גרסה", "בודק אם יש גרסה חדשה...", new Runnable() {
            @Override public void run() { stop.set(true); }
        });
        new Thread(new Runnable() {
            @Override public void run() {
                Info found = null;
                String err = null;
                try {
                    found = check(a);
                } catch (Throwable t) {
                    err = Files.why(t);
                    Files.log("בדיקת עדכון: " + t);
                }
                final Info i = found;
                final String e = err;
                Main.H.post(new Runnable() {
                    @Override public void run() {
                        if (stop.get()) return; // המשתמש ביטל
                        try { d.dialog.dismiss(); } catch (Throwable ignored) { } // המסך נסגר בינתיים
                        if (a.isFinishing()) return;
                        if (i == null) {
                            ui.message("עדכון גרסה", e + "\nהגרסה המותקנת: " + shown(a) + ".");
                        } else if (newer(i.tag, current(a))) {
                            offer(a, ui, i);
                        } else {
                            ui.message("עדכון גרסה", "יש לך את הגרסה האחרונה: " + shown(a) + ".");
                        }
                    }
                });
            }
        }, "update-check").start();
    }

    static void offer(final Activity a, final Ui ui, final Info i) {
        String notes = i.notes == null ? "" : i.notes.trim();
        if (notes.length() > 600) notes = notes.substring(0, 600) + "...";
        String body = "הגרסה המותקנת: " + shown(a) + "\nהגרסה החדשה: " + i.tag
                + (i.size > 0 ? "\nגודל ההורדה: " + (i.size / (1024 * 1024)) + "MB" : "")
                + (notes.length() > 0 ? "\n\n" + notes : "");
        ui.confirm("יש גרסה חדשה", body, "עדכן כעת", "אחר כך", new Runnable() {
            @Override public void run() { start(a, ui, i); }
        }, new Runnable() {
            @Override public void run() { Prefs.setPostponed(a, i.tag, System.currentTimeMillis()); }
        });
    }

    private static void start(final Activity a, final Ui ui, final Info i) {
        busy = true;
        final AtomicBoolean cancel = new AtomicBoolean();
        final Ui.Progress d = ui.progress("מוריד את " + i.tag, "0%", new Runnable() {
            @Override public void run() { cancel.set(true); }
        });
        final Context app = a.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                File f = null;
                String err = null;
                try {
                    f = download(app, i, new Progress() {
                        @Override public void onProgress(final int pct) {
                            Main.H.post(new Runnable() {
                                @Override public void run() { d.text.setText(pct + "%"); }
                            });
                        }
                    }, cancel);
                } catch (Throwable t) {
                    err = Files.why(t);
                    Files.log("הורדת עדכון: " + t);
                }
                final File apk = f;
                final String e = err;
                Main.H.post(new Runnable() {
                    @Override public void run() {
                        busy = false;
                        try { d.dialog.dismiss(); } catch (Throwable ignored) { }
                        if (cancel.get() || a.isFinishing()) return;
                        if (apk == null) ui.message("העדכון נכשל", "ההורדה נכשלה.\n" + e + "\nאפשר לנסות שוב מההגדרות > עזרה ועדכון > עדכון גרסה.");
                        else install(a, ui, apk);
                    }
                });
            }
        }, "update-download").start();
    }

    static void install(Activity a, Ui ui, File apk) {
        if (Build.VERSION.SDK_INT >= 26 && !a.getPackageManager().canRequestPackageInstalls()) {
            ui.message("צריך אישור אחד", "אנדרואיד מבקש לאשר לעוזר להתקין עדכונים. אשר במסך שייפתח, חזור ולחץ שוב \"עדכון גרסה\" בהגדרות (הקובץ כבר הורד).");
            try {
                a.startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:" + a.getPackageName())));
            } catch (Throwable ignored) {
            }
            return;
        }
        Uri u = Build.VERSION.SDK_INT >= 24
                ? Uri.parse("content://" + AUTHORITY + "/" + Uri.encode(apk.getName()))
                : Uri.fromFile(apk);
        Intent i = new Intent(Intent.ACTION_VIEW);
        i.setDataAndType(u, "application/vnd.android.package-archive");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        try {
            a.startActivity(i);
        } catch (Throwable t) {
            Files.log("פתיחת ההתקנה: " + t);
            ui.message("העדכון", "לא הצלחתי לפתוח את מסך ההתקנה. הקובץ נמצא ב:\n" + apk.getAbsolutePath());
        }
    }

    /** מגיש את קובץ העדכון למתקין החבילות (אנדרואיד 7+ לא מקבל נתיב קובץ). */
    public static final class ApkProvider extends android.content.ContentProvider {
        @Override public boolean onCreate() { return true; }

        private File file(Uri uri) throws java.io.FileNotFoundException {
            String name = uri.getLastPathSegment();
            if (name == null || name.contains("/") || name.contains("..") || !name.endsWith(".apk")) {
                throw new java.io.FileNotFoundException(String.valueOf(uri));
            }
            File f = new File(dir(getContext()), name);
            if (!f.isFile()) throw new java.io.FileNotFoundException(f.getPath());
            return f;
        }

        @Override public android.os.ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
            return android.os.ParcelFileDescriptor.open(file(uri), android.os.ParcelFileDescriptor.MODE_READ_ONLY);
        }

        @Override public String getType(Uri uri) { return "application/vnd.android.package-archive"; }

        @Override public android.database.Cursor query(Uri uri, String[] proj, String sel, String[] args, String sort) {
            try {
                File f = file(uri);
                android.database.MatrixCursor c = new android.database.MatrixCursor(
                        new String[]{android.provider.OpenableColumns.DISPLAY_NAME, android.provider.OpenableColumns.SIZE});
                c.addRow(new Object[]{f.getName(), f.length()});
                return c;
            } catch (java.io.FileNotFoundException e) {
                return null;
            }
        }

        @Override public Uri insert(Uri uri, android.content.ContentValues v) { return null; }
        @Override public int delete(Uri uri, String s, String[] a) { return 0; }
        @Override public int update(Uri uri, android.content.ContentValues v, String s, String[] a) { return 0; }
    }
}
