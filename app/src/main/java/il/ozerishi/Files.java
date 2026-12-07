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

    /** תיקיית העבודה: /sdcard/Ozer אם אפשר לכתוב אליה, אחרת התיקייה הפרטית של האפליקציה (אנדרואיד חדש). */
    static File dataDir(Context c) {
        File d = new File(Environment.getExternalStorageDirectory(), "Ozer");
        if ((d.isDirectory() || d.mkdirs()) && d.canWrite()) return d;
        File ext = c.getExternalFilesDir(null);
        return ext != null ? ext : c.getFilesDir();
    }

    /** שורשי האחסון: הזיכרון הפנימי וכל כרטיס זיכרון (SD) שמחובר. */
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

    /** כל קבצי ה-ZIM (גם מפוצלים, .zimaa) בזיכרון ובכרטיס, עד 4 רמות עומק, וגם בתיקייה הפרטית. */
    static List<File> findZims(Context c) {
        List<File> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        List<File> roots = storageRoots(c);
        File priv = c.getExternalFilesDir(null);
        if (priv != null) roots.add(priv);
        for (File r : roots) walk(r, 0, out, seen);
        return out;
    }

    private static void walk(File dir, int depth, List<File> out, java.util.Set<String> seen) {
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                // לא נכנסים לתיקיות מערכת/נתוני אפליקציות (איטי ולא רלוונטי)
                if (depth < 4 && !n.equals("Android") && !n.equals("LOST.DIR") && !n.equalsIgnoreCase("DCIM")) {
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

    static synchronized void log(String s) {
        android.util.Log.i("Ozer", s);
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
