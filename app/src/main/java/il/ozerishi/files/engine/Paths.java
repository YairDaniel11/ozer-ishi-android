package il.ozerishi.files.engine;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** שמות ונתיבים: שורש האחסון, תיקיות מוגנות, שם תקין ושם פנוי. */
public final class Paths {
    private Paths() { }

    /** תיקיות שאי אפשר למחוק, להעביר או לשנות את שמן. מה שבתוכן פתוח, חוץ מהסל עצמו. */
    private static final Set<String> KEEP = new HashSet<>(Arrays.asList("android", "android/data", "android/obb", "android/media", "lost.dir",
            "dcim", "dcim/camera", "download", "pictures", "music", "movies", "documents", "ringtones", "notifications", "alarms", "podcasts", "ozer"));

    public static File root(Storage s, File f) {
        String p = f.getAbsolutePath();
        File best = null;
        for (File r : s.roots()) {
            String x = r.getAbsolutePath();
            if ((p.equals(x) || p.startsWith(x + "/")) && (best == null || x.length() > best.getPath().length())) best = r.getAbsoluteFile();
        }
        return best;
    }

    /** הנתיב בתוך האחסון, ריק לשורש, null כשהוא מחוץ לכל אחסון */
    public static String inside(Storage s, File f) {
        File r = root(s, f);
        if (r == null) return null;
        String p = f.getAbsolutePath(), x = r.getPath();
        return p.length() <= x.length() ? "" : p.substring(x.length() + 1);
    }

    /** תיקיית מערכת או משהו מחוץ לאחסון: לא מוחקים, לא מעבירים ולא משנים שם. */
    public static boolean isProtected(Storage s, File f) {
        String in = inside(s, f);
        if (in == null || in.length() == 0) return true;
        String l = in.toLowerCase(Locale.ROOT);
        return KEEP.contains(l) || l.equals(Trash.DIR) || l.startsWith(Trash.DIR + "/");
    }

    static void allow(Storage s, File f) throws FileError {
        if (isProtected(s, f)) throw new FileError(FileError.Code.PROTECTED, f);
    }

    public static boolean validName(String n) {
        if (n == null) return false;
        if (n.trim().length() == 0 || n.equals(".") || n.equals("..") || n.endsWith(".") || n.endsWith(" ") || n.startsWith(" ")) return false;
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (c < 32 || "\\/:*?\"<>|".indexOf(c) >= 0) return false;
        }
        return bytes(n) <= 255;
    }

    /** שם שהגיע מבחוץ (מתוך ZIP, או מהכתבה) כשם שאפשר לשמור */
    public static String cleanName(String n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; n != null && i < n.length(); i++) {
            char c = n.charAt(i);
            b.append(c < 32 || "\\/:*?\"<>|".indexOf(c) >= 0 ? '_' : c);
        }
        String s = b.toString().trim();
        while (s.endsWith(".") || s.endsWith(" ")) s = s.substring(0, s.length() - 1);
        if (s.length() == 0) s = "ללא שם";
        return bytes(s) > 255 ? cut(s, 255) : s;
    }

    private static int bytes(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            n += c < 0x80 ? 1 : c < 0x800 || Character.isSurrogate(c) ? 2 : 3;
        }
        return n;
    }

    /** מקצר את השם בלי לפגוע בסיומת */
    private static String cut(String name, int max) {
        String e = ext(name).length() > 0 && ext(name).length() < 12 ? name.substring(name.lastIndexOf('.')) : "";
        String b = name.substring(0, name.length() - e.length());
        while (b.length() > 1 && bytes(b) + bytes(e) > max) b = b.substring(0, b.length() - (Character.isLowSurrogate(b.charAt(b.length() - 1)) ? 2 : 1));
        return b + e;
    }

    /** הסיומת באותיות קטנות, בלי נקודה; ריק כשאין */
    public static String ext(String name) {
        int i = name.lastIndexOf('.');
        return i <= 0 || i == name.length() - 1 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    /** השם בלי הסיומת */
    public static String base(String name) {
        return ext(name).length() == 0 ? name : name.substring(0, name.lastIndexOf('.'));
    }

    /** שם פנוי בתיקייה: "חוזה.pdf", ואם תפוס "חוזה (2).pdf" */
    public static File free(File dir, String name) {
        File f = new File(dir, name);
        if (!f.exists()) return f;
        String b = base(name), e = name.substring(b.length());
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(.*) \\((\\d{1,4})\\)$").matcher(b);
        int n = 2;
        if (m.matches()) {
            b = m.group(1);
            n = Integer.parseInt(m.group(2)) + 1;
        }
        for (; ; n++) {
            String t = " (" + n + ")" + e;
            f = new File(dir, cut(b, 255 - bytes(t)) + t);
            if (!f.exists()) return f;
        }
    }

    static boolean within(File dir, File f) {
        String a = canon(dir), b = canon(f);
        return b.equals(a) || b.startsWith(a + "/");
    }

    static boolean same(File a, File b) {
        return canon(a).equals(canon(b));
    }

    private static String canon(File f) {
        try {
            return f.getCanonicalPath();
        } catch (Exception e) {
            return f.getAbsolutePath();
        }
    }
}
