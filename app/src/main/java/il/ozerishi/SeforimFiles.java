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
 * איתור קובצי הספרים בטלפון: המאגר המלא של אוצריא/זית, חבילות ספרים (חלקים: תנ"ך, תלמוד בבלי...),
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

        /** לשמירה בין הפעלות: שורה לכל קובץ - סוג, גודל, נתיב. */
        String format() {
            StringBuilder b = new StringBuilder();
            add(b, 'F', full);
            add(b, 'P', packs);
            add(b, 'I', indexes);
            add(b, 'Z', zst);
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
                List<File> l = p[0].equals("F") ? out.full : p[0].equals("P") ? out.packs : p[0].equals("I") ? out.indexes : out.zst;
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

    /** מסווג את הקבצים שנמצאו. */
    static Found classify(List<File> files, Kinder k) {
        Found out = new Found();
        Set<String> seen = new HashSet<>();
        for (File f : files) {
            String name = f.getName();
            if (isZst(name)) {
                File open = new File(f.getParentFile(), unzstName(name));
                if (!open.isFile()) out.zst.add(f);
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
