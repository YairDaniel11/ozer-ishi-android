package il.ozerishi.files.engine;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** שמות חדשים לכמה קבצים יחד, לתצוגה מקדימה ול-Ops.renameAll. הסיומת נשארת. */
public final class BulkName {
    private BulkName() { }

    /** "חתונה 01", "חתונה 02"... */
    public static List<String> numbered(List<File> l, String name, int start) {
        int width = Math.max(2, String.valueOf(start + l.size() - 1).length());
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) out.add(join(name + " " + pad(start + i, width), l.get(i)));
        return out;
    }

    /** החלפת מילה בשם. with ריק מוחק אותה. */
    public static List<String> replaced(List<File> l, String what, String with) {
        List<String> out = new ArrayList<>();
        for (File f : l) {
            String b = base(f), n = what.length() == 0 ? b : b.replace(what, with).trim();
            out.add(n.length() == 0 ? f.getName() : join(n, f));
        }
        return out;
    }

    /** תוספת לפני השם ואחריו */
    public static List<String> added(List<File> l, String before, String after) {
        List<String> out = new ArrayList<>();
        for (File f : l) out.add(join(before + base(f) + after, f));
        return out;
    }

    private static String base(File f) {
        return f.isDirectory() ? f.getName() : Paths.base(f.getName());
    }

    private static String join(String b, File f) {
        return b + f.getName().substring(base(f).length());
    }

    private static String pad(int n, int w) {
        StringBuilder s = new StringBuilder(String.valueOf(n));
        while (s.length() < w) s.insert(0, '0');
        return s.toString();
    }
}
