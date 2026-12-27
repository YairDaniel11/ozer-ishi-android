package il.ozerishi;

import android.content.Context;
import android.os.Environment;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** תיקיות וקבצים: תיקיית העבודה Ozer, לוג, וקריאה/כתיבה של טקסט. */
final class Files {
    private Files() {}

    /** efrul-port: corpus - בבדיקות JVM ("מבחן העוזר"): תיקייה זמנית במקום /sdcard/Ozer. null באפליקציה. */
    static File testDir;

    /** תיקיית העבודה: /sdcard/Ozer אם אפשר לכתוב אליה, אחרת התיקייה הפרטית של האפליקציה (אנדרואיד חדש). */
    static File dataDir(Context c) {
        if (testDir != null) return testDir; // efrul-port: corpus
        File d = new File(Environment.getExternalStorageDirectory(), "Ozer");
        if ((d.isDirectory() || d.mkdirs()) && d.canWrite()) return d;
        File ext = c.getExternalFilesDir(null);
        return ext != null ? ext : c.getFilesDir();
    }

    /** שורשי האחסון: הזיכרון הפנימי וכל כרטיס זיכרון (SD) שמחובר. */
    /** הנתיב כמו שאומרים אותו: "זיכרון הטלפון › Download", "כרטיס זיכרון › ספרים" (27.12.2026; קודם "/storage/emulated/0"). */
    static String place(Context c, File f) {
        List<File> roots = storageRoots(c);
        boolean card = false;
        try {
            card = Environment.isExternalStorageRemovable();
        } catch (Throwable ignored) {
        }
        List<String> names = new ArrayList<>();
        for (int i = 0; i < roots.size(); i++) names.add(i == 0 ? card ? "כרטיס זיכרון" : "זיכרון הטלפון" : i == 1 ? card ? "זיכרון הטלפון" : "כרטיס זיכרון" : "אחסון " + (i + 1));
        return place(f.getAbsolutePath(), roots, names);
    }

    static String place(String path, List<File> roots, List<String> names) {
        for (int i = 0; i < roots.size(); i++) {
            String r = roots.get(i).getAbsolutePath();
            if (path.equals(r)) return names.get(i);
            if (path.startsWith(r + "/")) return names.get(i) + " › " + path.substring(r.length() + 1).replace("/", " › ");
        }
        return path;
    }

    static List<File> storageRoots(Context c) {
        List<File> out = new ArrayList<>();
        File root = Environment.getExternalStorageDirectory();
        out.add(root);
        try {
            File[] ext = c.getExternalFilesDirs(null);
            if (ext != null) {
                for (File e : ext) {
                    if (e == null) continue;
                    String p = e.getAbsolutePath();
                    int i = p.indexOf("/Android/");
                    if (i <= 0) continue;
                    File r = new File(p.substring(0, i));
                    if (!r.equals(root) && !out.contains(r)) out.add(r);
                }
            }
        } catch (Throwable ignored) {
        }
        // מכשירים ישנים שלא מדווחים על הכרטיס דרך getExternalFilesDirs
        for (String p : new String[]{"/storage/sdcard1", "/storage/extSdCard", "/mnt/extSdCard", "/mnt/sdcard2", "/storage/external_SD"}) {
            File f = new File(p);
            if (f.isDirectory() && f.canRead() && !out.contains(f)) out.add(f);
        }
        return out;
    }

    /** כל קבצי ה-ZIM (גם מפוצלים, .zimaa) בזיכרון ובכרטיס, עד 6 רמות עומק, בתיקייה הפרטית, ב-Android/data (עד אנדרואיד 10) ובמאגר המדיה. */
    /** מה נסרק בפעם האחרונה (שורשים ומספר הפריטים בכל אחד) - ליומן, כשלא נמצא כלום. */
    static volatile String lastZimRoots = "";

    static List<File> findZims(Context c) {
        List<File> out = new ArrayList<>();
        if (testDir != null) return out; // efrul-port: corpus - בבדיקות לא סורקים את האחסון
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<File> roots = storageRoots(c);
        // יומן 20.12.2026: אחרי התקנה מחדש הסריקה מצאה 0 קבצים, אף שהיו בתיקייה בזיכרון. גם השמות הישנים של הזיכרון
        java.util.Set<String> canon = new java.util.HashSet<>();
        for (File r : roots) canon.add(canonical(r));
        for (String p : new String[]{"/sdcard", "/mnt/sdcard", "/storage/emulated/legacy", "/storage/sdcard0"}) {
            File f = new File(p);
            if (f.isDirectory() && f.canRead() && canon.add(canonical(f))) roots.add(f);
        }
        File priv = c.getExternalFilesDir(null);
        if (priv != null) roots.add(priv);
        StringBuilder diag = new StringBuilder();
        for (File r : roots) {
            String[] top = r.list();
            diag.append(diag.length() > 0 ? ", " : "").append(r.getAbsolutePath()).append(" [")
                    .append(top == null ? "אין גישה" : top.length + " פריטים").append(']');
            walk(r, 0, out, seen);
        }
        lastZimRoots = diag.toString();
        // Kiwix ואפליקציות דומות שומרות ב-Android/media/<חבילה> (את Android כולה לא סורקים - איטי)
        for (File r : roots) {
            File media = new File(r, "Android/media");
            if (media.isDirectory()) walk(media, 1, out, seen);
            // קוראי ZIM (Kiwix ואחרים) שומרים גם ב-Android/data/<חבילה>/files. עד אנדרואיד 10 אפשר לקרוא שם.
            if (android.os.Build.VERSION.SDK_INT < 30) {
                File[] apps = new File(r, "Android/data").listFiles();
                if (apps != null) {
                    for (File a : apps) {
                        File files = new File(a, "files");
                        if (files.isDirectory()) walk(files, 2, out, seen);
                    }
                }
            }
        }
        // מה שמערכת המדיה כבר מכירה - בכל עומק ובכל תיקייה (כך מוצאים גם קוראי ZIM אחרים)
        for (File f : zimsFromMediaStore(c)) {
            if (seen.add(f.getName() + ":" + f.length())) out.add(f);
        }
        return out;
    }

    private static String canonical(File f) {
        try {
            return f.getCanonicalPath();
        } catch (IOException e) {
            return f.getAbsolutePath();
        }
    }

    /** קובצי ZIM שרשומים במאגר הקבצים של המערכת (MediaStore), אם יש. */
    static List<File> zimsFromMediaStore(Context c) {
        List<File> out = new ArrayList<>();
        android.database.Cursor cur = null;
        try {
            cur = c.getContentResolver().query(android.provider.MediaStore.Files.getContentUri("external"),
                    new String[]{android.provider.MediaStore.MediaColumns.DATA},
                    "lower(" + android.provider.MediaStore.MediaColumns.DATA + ") LIKE ? OR lower("
                            + android.provider.MediaStore.MediaColumns.DATA + ") LIKE ?",
                    new String[]{"%.zim", "%.zimaa"}, null);
            while (cur != null && cur.moveToNext()) {
                String path = cur.getString(0);
                if (path == null) continue;
                File f = new File(path);
                if (f.isFile() && f.canRead()) out.add(f);
            }
        } catch (Throwable t) {
            log("חיפוש ZIM במאגר המדיה נכשל: " + t);
        } finally {
            if (cur != null) cur.close();
        }
        return out;
    }

    /**
     * אנדרואיד 11+: קובץ ZIM אינו קובץ מדיה, ולכן בלי "גישה לכל הקבצים" האפליקציה לא רואה אותו.
     * true = צריך לבקש את ההרשאה הזו.
     */
    static boolean needAllFiles() {
        if (android.os.Build.VERSION.SDK_INT < 30) return false;
        try {
            return !android.os.Environment.isExternalStorageManager();
        } catch (Throwable t) {
            return false;
        }
    }

    /** מסך ההגדרות שבו מאשרים "גישה לכל הקבצים" לאפליקציה. */
    static android.content.Intent allFilesIntent(Context c) {
        return new android.content.Intent("android.settings.MANAGE_APP_ALL_FILES_ACCESS_PERMISSION",
                android.net.Uri.parse("package:" + c.getPackageName())).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    // ---------- מטמון רשימת קובצי ה-ZIM ----------
    // סריקת כל האחסון איטית (כרטיס זיכרון גדול ב-Qin), ולכן שומרים את מה שנמצא:
    // שורה לכל קובץ "נתיב<TAB>גודל<TAB>זמן שינוי", בתיקייה הפרטית.

    private static File zimCacheFile(Context c) {
        return new File(c.getFilesDir(), "zims.txt");
    }

    /**
     * הקבצים מהמטמון שעדיין קיימים באותו גודל ובאותו זמן שינוי, או null אם אין מטמון.
     * stale[0] = true אם קובץ כלשהו חסר או השתנה (אז כדאי לסרוק מחדש).
     */
    static List<File> cachedZims(Context c, boolean[] stale) {
        File f = zimCacheFile(c);
        if (!f.isFile()) return null;
        String s;
        try {
            s = readUtf8(f);
        } catch (IOException e) {
            return null;
        }
        List<File> out = new ArrayList<>();
        for (String line : s.split("\n")) {
            String[] p = line.replace("\r", "").split("\t");
            if (p.length != 3) continue;
            File z = new File(p[0]);
            boolean same;
            try {
                same = z.isFile() && z.length() == Long.parseLong(p[1]) && z.lastModified() == Long.parseLong(p[2]);
            } catch (NumberFormatException e) {
                same = false;
            }
            if (same) out.add(z);
            else stale[0] = true;
        }
        return out;
    }

    static void saveZimCache(Context c, List<File> files) {
        StringBuilder sb = new StringBuilder();
        for (File z : files) {
            sb.append(z.getAbsolutePath()).append('\t').append(z.length()).append('\t').append(z.lastModified()).append('\n');
        }
        try {
            File tmp = new File(c.getFilesDir(), "zims.tmp");
            writeUtf8(tmp, sb.toString(), false);
            File dst = zimCacheFile(c);
            if (!tmp.renameTo(dst)) {
                dst.delete();
                tmp.renameTo(dst);
            }
        } catch (IOException e) {
            log("שמירת רשימת קובצי ZIM נכשלה: " + e);
        }
    }

    private static void walk(File dir, int depth, List<File> out, java.util.Set<String> seen) {
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                // לא נכנסים לתיקיות מערכת/נתוני אפליקציות (איטי ולא רלוונטי)
                if (depth < 6 && !n.equals("Android") && !n.equals("LOST.DIR") && !n.equalsIgnoreCase("DCIM")) {
                    walk(f, depth + 1, out, seen);
                }
                continue;
            }
            String low = n.toLowerCase(Locale.ROOT);
            if (!(low.endsWith(".zim") || low.endsWith(".zimaa"))) continue;
            if (seen.add(n + ":" + f.length())) out.add(f);
        }
    }

    static String readUtf8(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            return readUtf8(in);
        } finally {
            in.close();
        }
    }

    static String readUtf8(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[16384];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        String s = out.toString("UTF-8");
        if (s.length() > 0 && s.charAt(0) == '﻿') s = s.substring(1);
        return s;
    }

    static void writeUtf8(File f, String s, boolean append) throws IOException {
        FileOutputStream out = new FileOutputStream(f, append);
        try {
            out.write(s.getBytes("UTF-8"));
        } finally {
            out.close();
        }
    }

    // ---------- לוג ----------

    private static File logFile;

    static synchronized void initLog(Context c) {
        logFile = new File(dataDir(c), "log.txt");
        // שומרים רק את הסוף כדי שהקובץ לא יגדל בלי סוף
        if (logFile.length() > 512 * 1024) {
            try {
                String s = readUtf8(logFile);
                writeUtf8(logFile, s.substring(s.length() - 128 * 1024), false);
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * תיאור שגיאה בעברית למשתמש (ההודעה המקורית, לרוב באנגלית, נשמרת רק ביומן).
     * הודעה שכבר כתובה בעברית (חריגה שלנו) מוחזרת כמו שהיא.
     */
    /** מאפס את היומן (אחרי שליחה). */
    static synchronized void resetLog() {
        if (logFile == null) return;
        try {
            writeUtf8(logFile, "", false);
        } catch (Throwable ignored) {
        }
        Diag.reset(); // efrul-port: diag
        log("היומן אופס אחרי שליחה");
    }

    static String why(Throwable t) {
        if (t == null) return "תקלה לא צפויה.";
        log("שגיאה: " + t); // המקור (באנגלית) - ליומן בלבד
        String m = t.getMessage();
        if (m != null && m.matches("(?s).*[\\u05D0-\\u05EA].*")) return m;
        String low = (String.valueOf(m) + " " + t.getClass().getName()).toLowerCase(java.util.Locale.ROOT);
        if (t instanceof java.net.UnknownHostException)
            return "אין חיבור לאינטרנט, או שהאתר חסום ברשת.";
        if (t instanceof java.net.SocketTimeoutException)
            return "השרת לא ענה בזמן. כדאי לנסות שוב.";
        if (t instanceof java.net.ConnectException || t instanceof java.net.NoRouteToHostException)
            return "לא הצלחתי להתחבר לשרת. כדאי לבדוק את החיבור לאינטרנט.";
        if (t instanceof javax.net.ssl.SSLException)
            return "החיבור המאובטח לשרת נכשל. אולי התאריך או השעה בטלפון לא נכונים, או שהרשת חוסמת.";
        if (t instanceof java.io.FileNotFoundException)
            return "הקובץ לא נמצא.";
        if (low.contains("enospc") || low.contains("no space"))
            return "אין מספיק מקום פנוי בטלפון.";
        if (t instanceof SecurityException || low.contains("eacces") || low.contains("permission denied"))
            return "אין הרשאה לפעולה הזו.";
        if (t instanceof OutOfMemoryError)
            return "אין מספיק זיכרון פנוי.";
        if (t instanceof android.content.ActivityNotFoundException)
            return "אין בטלפון אפליקציה שיכולה לעשות את זה.";
        if (t instanceof org.json.JSONException)
            return "התשובה שהתקבלה לא תקינה.";
        if (t instanceof java.io.IOException)
            return "תקלה בקריאה או בכתיבה (הפרטים נשמרו ביומן התקלות).";
        return "תקלה לא צפויה (הפרטים נשמרו ביומן התקלות).";
    }

    static synchronized void log(String s) {
        Diag.note(s); // efrul-port: diag
        try {
            android.util.Log.i("Ozer", s);
        } catch (Throwable ignored) { // efrul-port: corpus - ב-JVM (בדיקות) Log הוא נייטיב
        }
        if (logFile == null) return;
        try {
            String line = new java.text.SimpleDateFormat("MM-dd HH:mm:ss", Locale.ROOT).format(new java.util.Date())
                    + " " + s + "\n";
            writeUtf8(logFile, line, true);
        } catch (Throwable ignored) {
        }
    }

    static synchronized File logFile() {
        return logFile;
    }
}
