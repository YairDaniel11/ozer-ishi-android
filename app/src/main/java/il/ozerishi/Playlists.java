package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * רשימות השמעה (m3u): כתיבה, קריאה, חיפוש קבצים במכשיר ופתיחה בנגן שנבחר בהגדרות.
 * רשימה שנמצאה במכשיר מועתקת לתיקיית Ozer/playlists עם נתיבים מלאים (נתיב יחסי לא עובד מחוץ לתיקייה שלה),
 * ומשם מוגשת לנגן: עד אנדרואיד 6 כנתיב קובץ, מ-7 דרך PlaylistProvider.
 * החלק הטהור (toM3u / parse / safeName / matches) נבדק ב-PlaylistsTest.
 */
final class Playlists {
    private Playlists() { }

    static final String AUTHORITY = "il.ozerishi.playlist";
    static final String MIME = "audio/x-mpegurl";

    static File dir(Context c) {
        File d = new File(Files.dataDir(c), "playlists");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    // ---------- טהור ----------

    static String toM3u(List<String> paths) {
        StringBuilder sb = new StringBuilder("#EXTM3U\n");
        for (String p : paths) sb.append(p).append('\n');
        return sb.toString();
    }

    /** שורות הקבצים ברשימה (בלי הערות), נתיב יחסי - ביחס ל-baseDir. */
    static List<String> parse(String text, String baseDir) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        for (String l : text.split("\r?\n|\r")) {
            String s = l.trim();
            if (s.length() == 0 || s.startsWith("#")) continue;
            if (s.startsWith("file://")) s = pctDecode(s.substring("file://".length()));
            s = s.replace('\\', '/');
            if (s.matches("^[a-z]+://.*")) continue; // כתובות רשת - לא משמיעים אופליין
            if (!s.startsWith("/") && baseDir != null) s = baseDir + (baseDir.endsWith("/") ? "" : "/") + s;
            out.add(s);
        }
        return out;
    }

    /** %20 וכו' בכתובת file:// (בלי לגעת ב-+, שהוא תו רגיל בשם קובץ). */
    static String pctDecode(String s) {
        try {
            java.io.ByteArrayOutputStream b = new java.io.ByteArrayOutputStream();
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '%' && i + 2 < s.length()) {
                    b.write(Integer.parseInt(s.substring(i + 1, i + 3), 16));
                    i += 2;
                } else {
                    b.write(String.valueOf(ch).getBytes("UTF-8"));
                }
            }
            return b.toString("UTF-8");
        } catch (Exception e) {
            return s;
        }
    }

    /** שם קובץ בטוח (גם בכרטיס FAT): בלי תווים אסורים, לא ריק, עד 60 תווים. */
    static String safeName(String name) {
        String s = name == null ? "" : name.replaceAll("[\\\\/:*?\"<>|\\x00-\\x1f]", " ").replaceAll("\\s+", " ").trim();
        if (s.length() > 60) s = s.substring(0, 60).trim();
        return s.length() == 0 ? "רשימה" : s;
    }

    static boolean isPlaylist(String fileName) {
        String n = fileName.toLowerCase(Locale.ROOT);
        return n.endsWith(".m3u") || n.endsWith(".m3u8");
    }

    /** שם הרשימה בלי הסיומת. */
    static String title(File f) {
        return f.getName().replaceFirst("(?i)\\.m3u8?$", "");
    }

    /** האם השם שנאמר מתאים לשם הרשימה (כל המילים מופיעות, בלי ה' הידיעה ובלי הבדלי רישיות). */
    static boolean matches(String title, String q) {
        String t = " " + norm(title) + " ";
        for (String w : norm(q).split(" ")) {
            if (w.length() == 0) continue;
            String bare = w.startsWith("ה") && w.length() > 2 ? w.substring(1) : w;
            if (!t.contains(w) && !t.contains(bare)) return false;
        }
        return true;
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[_\\-.,'\"]+", " ").replaceAll("\\s+", " ").trim();
    }

    // ---------- קבצים ----------

    /** כותב רשימה בשם name לתיקיית הרשימות של העוזר. */
    static File write(Context c, String name, List<String> paths) throws IOException {
        File f = new File(dir(c), safeName(name) + ".m3u");
        OutputStream out = new FileOutputStream(f);
        try {
            out.write(toM3u(paths).getBytes("UTF-8"));
        } finally {
            out.close();
        }
        f.setReadable(true, false);
        return f;
    }

    static String read(File f) throws IOException {
        InputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[(int) Math.min(f.length(), 1024 * 1024)];
            int n = 0, r;
            while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
            return new String(b, 0, n, "UTF-8");
        } finally {
            in.close();
        }
    }

    /** השירים שברשימה שקיימים בפועל במכשיר. */
    static List<String> songs(File f) throws IOException {
        File parent = f.getParentFile();
        List<String> out = new ArrayList<>();
        for (String p : parse(read(f), parent == null ? null : parent.getAbsolutePath())) {
            if (new File(p).isFile()) out.add(p);
        }
        return out;
    }

    /** כל קובצי הרשימות בזיכרון ובכרטיס (עד 3 רמות עומק, בלי תיקיות מערכת), עד 200. */
    static List<File> find(Context c) {
        List<File> out = new ArrayList<>();
        List<File> roots = Files.storageRoots(c);
        File mine = dir(c);
        if (!roots.contains(mine)) roots.add(0, mine);
        for (File r : roots) scan(r, 0, out);
        return out;
    }

    private static void scan(File d, int depth, List<File> out) {
        if (out.size() >= 200) return;
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) {
            String n = f.getName();
            if (f.isDirectory()) {
                if (depth < 3 && !n.startsWith(".") && !n.equals("Android") && !n.equals("LOST.DIR")) scan(f, depth + 1, out);
            } else if (isPlaylist(n)) {
                boolean dup = false;
                for (File o : out) if (o.getAbsolutePath().equals(f.getAbsolutePath())) dup = true;
                if (!dup) out.add(f);
            }
            if (out.size() >= 200) return;
        }
    }

    /**
     * פתיחת רשימה בנגן pkg: מעתיקים לתיקיית העוזר עם נתיבים מלאים, ומחזירים Intent מכוון לנגן.
     * null אם לא נבחר נגן, או שהנגן לא מצהיר במפורש על רשימות השמעה: נגן שמצהיר רק על "קובץ שמע" כלשהו מקבל את הבקשה
     * ואז כותב "לא ניתן לנגן את הקובץ" (23.12.2026, מוזיק מקשים).
     */
    static Intent inPlayer(Context c, String pkg, String name, List<String> paths) {
        if (pkg.length() == 0 || paths.isEmpty() || pkg.equals(Prefs.listsFail(c))) return null;
        try {
            Intent probe = new Intent(Intent.ACTION_VIEW).setDataAndType(uri(new File("/x.m3u")), MIME).setPackage(pkg);
            if (!declared(c, probe)) return null;
            Uri u = uri(write(c, name, paths));
            return new Intent(Intent.ACTION_VIEW).setDataAndType(u, MIME).setPackage(pkg)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (Throwable t) {
            Files.log("רשימת השמעה לנגן: " + t);
            return null;
        }
    }

    private static Uri uri(File f) {
        return Build.VERSION.SDK_INT >= 24 ? Uri.parse("content://" + AUTHORITY + "/" + Uri.encode(f.getName())) : Uri.fromFile(f);
    }

    private static boolean declared(Context c, Intent i) {
        for (android.content.pm.ResolveInfo r : c.getPackageManager().queryIntentActivities(i, android.content.pm.PackageManager.GET_RESOLVED_FILTER)) {
            if (r.filter == null) continue;
            for (int k = 0; k < r.filter.countDataTypes(); k++) if (listType(r.filter.getDataType(k))) return true;
        }
        return false;
    }

    /** סוג שמצהיר על רשימות השמעה, ולא על כל קובץ שמע ("audio", "audio/*"). */
    static boolean listType(String type) {
        return type != null && type.toLowerCase(Locale.ROOT).matches(".*(mpegurl|m3u|playlist|scpls).*");
    }

    /** מגיש רשימה מתיקיית הרשימות של העוזר לנגן (אנדרואיד 7+ לא מקבל נתיב קובץ). */
    public static final class Provider extends android.content.ContentProvider {
        @Override public boolean onCreate() { return true; }

        private File file(Uri uri) throws java.io.FileNotFoundException {
            String name = uri.getLastPathSegment();
            if (name == null || name.contains("/") || name.contains("..") || !isPlaylist(name)) {
                throw new java.io.FileNotFoundException(String.valueOf(uri));
            }
            File f = new File(dir(getContext()), name);
            if (!f.isFile()) throw new java.io.FileNotFoundException(f.getPath());
            return f;
        }

        @Override public android.os.ParcelFileDescriptor openFile(Uri uri, String mode) throws java.io.FileNotFoundException {
            return android.os.ParcelFileDescriptor.open(file(uri), android.os.ParcelFileDescriptor.MODE_READ_ONLY);
        }

        @Override public String getType(Uri uri) { return MIME; }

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
