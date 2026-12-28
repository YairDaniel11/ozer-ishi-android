package il.ozerishi;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * איתור קובצי הספרים בטלפון: המאגר המלא של אוצריא, חבילות ספרים (חלקים: תנ"ך, תלמוד בבלי...),
 * קובצי אינדקס, וקבצים דחוסים (.db.zst) שעוד לא נפתחו.
 * 21.12.2026: העוזר חיפש רק seforim.db ורק בתיקיות ההורדות/העוזר - חבילות שהועתקו לתיקייה אחרת, או ששמן שונה,
 * לא נמצאו. עכשיו: בכל התיקיות (עד עומק 4), לפי השם - ובשם אחר לפי מה שבתוך הקובץ.
 * החלק הזה Java טהור (בלי SQLite) - נבדק ב-JVM; את התוכן בודק Kinder.
 */
final class SeforimFiles {
    private SeforimFiles() {}

    static final int NONE = 0, FULL = 1, PACK = 2, INDEX = 3, UNKNOWN = -1;
    /** קבצים קטנים מזה אינם ספרים (מאגרי הגדרות של אפליקציות וכו'). */
    static final long MIN = 64 * 1024;

    /** מה יש בקובץ (פותח אותו) - SeforimFiles.FULL/PACK/INDEX/NONE. */
    interface Kinder {
        int kind(File f);
    }

    static final class Found {
        final List<File> full = new ArrayList<>();
        final List<File> packs = new ArrayList<>();
        final List<File> indexes = new ArrayList<>();
        /** קבצים דחוסים שאין לידם את הקובץ הפתוח. */
        final List<File> zst = new ArrayList<>();
        /** קבצים דחוסים שכבר נפתחו: הקובץ הפתוח לידם, או באותו שם בתיקייה אחרת. */
        final List<File> done = new ArrayList<>();

        /** לשמירה בין הפעלות: שורה לכל קובץ - סוג, גודל, נתיב. */
        String format() {
            StringBuilder b = new StringBuilder();
            add(b, 'F', full);
            add(b, 'P', packs);
            add(b, 'I', indexes);
            add(b, 'Z', zst);
            add(b, 'D', done);
            return b.toString();
        }

        private static void add(StringBuilder b, char kind, List<File> l) {
            for (File f : l) b.append(kind).append('\t').append(f.length()).append('\t').append(f.getAbsolutePath()).append('\n');
        }

        /** גודל כל קובץ כשנסרק (רק ברשימה שנקראה מהשמירה). */
        private final java.util.Map<File, Long> sizes = new java.util.HashMap<>();

        static Found parse(String s) {
            Found out = new Found();
            for (String line : s.split("\n")) {
                String[] p = line.split("\t", 3);
                if (p.length < 3 || p[0].length() != 1 || !p[1].matches("\\d{1,18}")) continue;
                File f = new File(p[2]);
                List<File> l = p[0].equals("F") ? out.full : p[0].equals("P") ? out.packs : p[0].equals("I") ? out.indexes : p[0].equals("D") ? out.done : out.zst;
                l.add(f);
                out.sizes.put(f, Long.parseLong(p[1]));
            }
            return out;
        }

        boolean isEmpty() {
            return full.isEmpty() && packs.isEmpty() && indexes.isEmpty() && zst.isEmpty();
        }

        /** כל הקבצים עוד במקומם ובאותו גודל. */
        boolean stillThere() {
            List<File> all = new ArrayList<>(full);
            all.addAll(packs);
            all.addAll(indexes);
            all.addAll(zst);
            all.addAll(done);
            for (File f : all) {
                Long n = sizes.get(f);
                if (!f.isFile() || n != null && n != f.length()) return false;
            }
            return true;
        }
    }

    /** הסוג לפי השם בלבד, או UNKNOWN כשצריך להסתכל בתוך הקובץ. */
    static int byName(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        if (!n.endsWith(".db")) return NONE;
        if (n.equals("seforim.db")) return FULL;
        if (n.startsWith("seforim-pack")) return PACK;
        if (n.startsWith("seforim-index")) return INDEX;
        return UNKNOWN;
    }

    static boolean isZst(String name) {
        return name.toLowerCase(Locale.ROOT).endsWith(".db.zst");
    }

    /** "seforim-pack-5.db.zst" -> "seforim-pack-5.db". */
    static String unzstName(String name) {
        return name.substring(0, name.length() - 4);
    }

    /** הקובץ שנפתח מהקובץ הדחוס: לידו, או באותו שם בתיקייה אחרת (בכרטיס שאי אפשר לכתוב בו), אם אינו ישן ממנו. */
    static File opened(File zst, List<File> files) {
        String name = unzstName(zst.getName());
        File near = new File(zst.getParentFile(), name);
        if (near.isFile()) return near;
        for (File f : files) if (f.getName().equals(name) && f.lastModified() >= zst.lastModified()) return f;
        return null;
    }

    private static long num(byte[] b, int at, int n, boolean little) {
        long v = 0;
        for (int i = 0; i < n; i++) v = v << 8 | b[little ? at + n - 1 - i : at + i] & 0xff;
        return v;
    }

    private static byte[] head(File f, int n) {
        byte[] b = new byte[n];
        try {
            java.io.FileInputStream in = new java.io.FileInputStream(f);
            try {
                int at = 0;
                for (int r; at < n && (r = in.read(b, at, n - at)) > 0; ) at += r;
                return at == n ? b : null;
            } finally {
                in.close();
            }
        } catch (java.io.IOException e) {
            return null;
        }
    }

    /** גודל התוכן שכתוב בתחילת קובץ zstd, או -1 כשלא כתוב. */
    static long zstSize(File f) {
        byte[] b = head(f, 18);
        if (b == null || num(b, 0, 4, true) != 0xFD2FB528L) return -1;
        int d = b[4] & 0xff, size = d >> 6;
        boolean single = (d & 0x20) != 0;
        int at = 5 + (single ? 0 : 1) + new int[]{0, 1, 2, 4}[d & 3];
        if (size == 0) return single ? num(b, at, 1, true) : -1;
        return size == 1 ? num(b, at, 2, true) + 256 : num(b, at, size == 2 ? 4 : 8, true);
    }

    /** הקובץ הפתוח שלם: מאגר SQLite שגודלו כמו שכתוב בו, וכמו שכתוב בקובץ הדחוס. לפני מחיקת המקורי. */
    static boolean whole(File zst, File db) {
        byte[] b = head(db, 100);
        if (b == null || !new String(b, 0, 15, java.nio.charset.Charset.forName("US-ASCII")).equals("SQLite format 3")) return false;
        long want = zstSize(zst), page = num(b, 16, 2, false), pages = num(b, 28, 4, false);
        if (page == 1) page = 65536;
        boolean known = pages > 0 && num(b, 24, 4, false) == num(b, 92, 4, false);
        if (known && page * pages != db.length()) return false;
        return want >= 0 ? want == db.length() : known;
    }

    /** מסווג את הקבצים שנמצאו. */
    static Found classify(List<File> files, Kinder k) {
        Found out = new Found();
        Set<String> seen = new HashSet<>();
        for (File f : files) {
            String name = f.getName();
            if (isZst(name)) {
                (opened(f, files) == null ? out.zst : out.done).add(f);
                continue;
            }
            int kind = byName(name);
            if (kind == UNKNOWN) kind = k.kind(f);
            else if (kind == FULL) {
                // 22.12.2026: חבילה ("תנ״ך - מפרשים") ששמה שונה ל-seforim.db נחשבה למאגר המלא ולא נפתחה
                int in = k.kind(f);
                if (in == PACK || in == INDEX) kind = in;
            }
            if (kind == NONE || !seen.add(f.getAbsolutePath())) continue;
            if (kind == FULL) out.full.add(f);
            else if (kind == PACK) out.packs.add(f);
            else if (kind == INDEX) out.indexes.add(f);
        }
        Collections.sort(out.packs);
        Collections.sort(out.indexes);
        Collections.sort(out.zst);
        Collections.sort(out.done);
        // המאגר הגדול ביותר ראשון; "seforim.db" לפני קובץ בשם אחר באותו גודל
        Collections.sort(out.full, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                boolean na = a.getName().equalsIgnoreCase("seforim.db"), nb = b.getName().equalsIgnoreCase("seforim.db");
                if (na != nb) return na ? -1 : 1;
                return Long.compare(b.length(), a.length());
            }
        });
        return out;
    }

    /** כל קובצי ה-.db וה-.db.zst (מגודל MIN) מהתיקיות האלה, עד העומק הנתון. בלי Android, DCIM ותיקיות מוסתרות. */
    static List<File> walk(List<File> roots, int depth) {
        List<File> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (File r : roots) if (r != null) walk(r, 0, depth, out, seen);
        return out;
    }

    private static void walk(File dir, int d, int max, List<File> out, Set<String> seen) {
        String key;
        try {
            key = dir.getCanonicalPath();
        } catch (Exception e) {
            key = dir.getAbsolutePath();
        }
        if (!seen.add(key)) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            String n = f.getName();
            if (n.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (d < max && !(d == 0 && n.equals("Android")) && !n.equals("LOST.DIR") && !n.equalsIgnoreCase("DCIM")) {
                    walk(f, d + 1, max, out, seen);
                }
                continue;
            }
            String low = n.toLowerCase(Locale.ROOT);
            if ((low.endsWith(".db") || low.endsWith(".db.zst")) && f.length() >= MIN) out.add(f);
        }
    }
}
