package il.ozerishi.files.engine;

import java.io.File;
import java.util.Collection;

/** כמה קבצים, כמה תיקיות ומה הגודל. לשאלה שלפני מחיקה ולפס ההתקדמות. */
public final class Tally {
    public int files, dirs;
    public long bytes;

    public static Tally of(Collection<File> list, Job job) throws FileError {
        Tally t = new Tally();
        for (File f : list) t.walk(f, 0, job);
        return t;
    }

    private void walk(File f, int depth, Job job) throws FileError {
        if (job != null) job.check();
        File[] l = depth > 80 ? null : f.listFiles();
        if (l == null) {
            if (f.isDirectory()) {
                dirs++;
            } else {
                files++;
                bytes += f.length();
            }
            return;
        }
        dirs++;
        for (File x : l) walk(x, depth + 1, job);
    }

    /** "קובץ אחד", "3 קבצים", "תיקייה אחת עם 12 קבצים" */
    public String words() {
        String f = files == 1 ? "קובץ אחד" : files + " קבצים";
        if (dirs == 0) return f;
        String d = dirs == 1 ? "תיקייה אחת" : dirs + " תיקיות";
        return files == 0 ? d + (dirs == 1 ? " ריקה" : " ריקות") : dirs == 1 ? d + " עם " + f : d + " ו" + (files == 1 ? "" : "-") + f;
    }

    /** "1.4 ג'יגה", "230 מגה", "12 קילו" */
    public static String size(long b) {
        if (b < 0) return "";
        if (b < 1024) return b + " בתים";
        double k = b / 1024.0;
        if (k < 1000) return Math.max(1, Math.round(k)) + " קילו";
        double m = k / 1024;
        if (m < 1000) return num(m) + " מגה";
        double g = m / 1024;
        return g < 1000 ? num(g) + " ג'יגה" : num(g / 1024) + " טרה";
    }

    private static String num(double d) {
        if (d >= 100) return String.valueOf(Math.round(d));
        String s = String.format(java.util.Locale.US, "%.1f", d);
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }
}
