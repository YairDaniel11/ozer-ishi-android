package il.ozerishi.files.engine;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** חיפוש קבצים לפי שם, סוג, תאריך, גודל ותיקייה, במעבר על האחסון. */
public final class Finder {
    public enum Sort { NAME, NEW, OLD, BIG, SMALL, KIND }

    public static final class Query {
        /** מילים מהשם, בכל סדר. ריק: הכול */
        public String name = "";
        public Kind kind;
        /** סיומת, או ריק */
        public String ext = "";
        /** תאריך שינוי במילישניות, 0: בלי הגבלה. until לא כולל */
        public long since, until;
        public long min, max;
        /** רק בתיקייה הזאת, או null */
        public File in;
        public boolean hidden, folders;
        public Sort sort = Sort.NEW;
        public int limit = 500;
    }

    public static final class Hit {
        public final File file;
        public final long size, time;
        public final boolean dir;

        public Hit(File f, boolean dir) {
            file = f;
            this.dir = dir;
            size = dir ? 0 : f.length();
            time = f.lastModified();
        }
    }

    private final Storage storage;

    public Finder(Storage s) {
        storage = s;
    }

    public List<Hit> find(Query q, Job job) throws FileError {
        List<String> words = Heb.words(q.name);
        List<Hit> out = new ArrayList<>();
        if (q.in != null) walk(q.in, q, words, out, job, 0);
        else for (File r : storage.roots()) walk(r, q, words, out, job, 0);
        Collections.sort(out, order(q.sort));
        // המיון על הכול, והחיתוך רק אחריו: "הכי גדולים" באמת הכי גדולים
        return out.size() > q.limit ? new ArrayList<>(out.subList(0, q.limit)) : out;
    }

    private void walk(File d, Query q, List<String> words, List<Hit> out, Job job, int depth) throws FileError {
        job.check();
        File[] l = depth > 60 ? null : d.listFiles();
        if (l == null) return;
        for (File f : l) {
            String n = f.getName();
            if (n.equals(Trash.DIR) || !q.hidden && n.startsWith(".")) continue;
            boolean dir = f.isDirectory();
            if (dir) {
                if (depth == 1 && d.getName().equalsIgnoreCase("Android") && !q.hidden && !n.equals("media")) continue;
                walk(f, q, words, out, job, depth + 1);
                if (!q.folders) continue;
            }
            if (match(f, n, dir, q, words)) out.add(new Hit(f, dir));
            job.files++;
        }
        job.progress();
    }

    private static boolean match(File f, String n, boolean dir, Query q, List<String> words) {
        if (!dir) {
            if (q.kind != null && Kind.of(n) != q.kind) return false;
            if (q.ext.length() > 0 && !Paths.ext(n).equals(q.ext.toLowerCase(Locale.ROOT))) return false;
        } else if (q.kind != null || q.ext.length() > 0 || q.min > 0 || q.max > 0) {
            return false;
        }
        if (!words.isEmpty()) {
            String x = Heb.norm(n);
            for (String w : words) if (!x.contains(w)) return false;
        }
        if (q.since > 0 || q.until > 0) {
            long t = f.lastModified();
            if (q.since > 0 && t < q.since || q.until > 0 && t >= q.until) return false;
        }
        if (q.min > 0 || q.max > 0) {
            long s = f.length();
            if (s < q.min || q.max > 0 && s > q.max) return false;
        }
        return true;
    }

    /** תיקיות תמיד לפני קבצים */
    public static Comparator<Hit> order(final Sort s) {
        return (a, b) -> {
            if (a.dir != b.dir) return a.dir ? -1 : 1;
            int c = 0;
            switch (s) {
                case NEW: c = Long.compare(b.time, a.time); break;
                case OLD: c = Long.compare(a.time, b.time); break;
                case BIG: c = Long.compare(b.size, a.size); break;
                case SMALL: c = Long.compare(a.size, b.size); break;
                case KIND: c = Paths.ext(a.file.getName()).compareTo(Paths.ext(b.file.getName())); break;
                default:
            }
            return c != 0 ? c : natural(a.file.getName(), b.file.getName());
        };
    }

    /** "פרק 2" לפני "פרק 10" */
    public static int natural(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char x = a.charAt(i), y = b.charAt(j);
            if (x >= '0' && x <= '9' && y >= '0' && y <= '9') {
                int p = i, q = j;
                while (p < a.length() && a.charAt(p) == '0') p++;
                while (q < b.length() && b.charAt(q) == '0') q++;
                int e = p, f = q;
                while (e < a.length() && a.charAt(e) >= '0' && a.charAt(e) <= '9') e++;
                while (f < b.length() && b.charAt(f) >= '0' && b.charAt(f) <= '9') f++;
                if (e - p != f - q) return (e - p) - (f - q);
                int c = a.substring(p, e).compareTo(b.substring(q, f));
                if (c != 0) return c;
                i = e;
                j = f;
            } else {
                x = Character.toLowerCase(x);
                y = Character.toLowerCase(y);
                if (x != y) return x - y;
                i++;
                j++;
            }
        }
        int c = (a.length() - i) - (b.length() - j);
        return c != 0 ? c : a.compareTo(b);
    }
}
