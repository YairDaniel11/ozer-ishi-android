package il.ozerishi.files.engine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** יומן הפעולות האחרונות, כדי שאפשר יהיה לבטל. נשמר בקובץ פרטי של האפליקציה. */
public final class Undo {
    private static final int MOST = 20;

    /** פעולה אחת, ומה עושים כדי להחזיר אותה */
    public static final class Entry {
        public Ops.Type type;
        public long time;
        /** "מחיקה של 3 קבצים" */
        public String title = "";
        final List<String[]> steps = new ArrayList<>();

        /** עבר מ-from ל-to */
        void moved(File from, File to) { steps.add(new String[]{"M", from.getPath(), to.getPath()}); }

        /** נוצר */
        void made(File f) { steps.add(new String[]{"C", f.getPath()}); }

        /** עבר לסל */
        void trashed(String key) { steps.add(new String[]{"T", key}); }

        boolean empty() { return steps.isEmpty(); }
    }

    private final File file;

    public Undo(File file) {
        this.file = file;
    }

    synchronized void add(Entry e) {
        List<Entry> l = load();
        l.add(e);
        while (l.size() > MOST) l.remove(0);
        save(l);
    }

    /** הפעולה שתתבטל עכשיו, או null */
    public synchronized Entry last() {
        List<Entry> l = load();
        return l.isEmpty() ? null : l.get(l.size() - 1);
    }

    synchronized void drop(Entry e) {
        List<Entry> l = load();
        for (int i = l.size() - 1; i >= 0; i--) {
            if (l.get(i).time == e.time && l.get(i).type == e.type) {
                l.remove(i);
                save(l);
                return;
            }
        }
    }

    private List<Entry> load() {
        List<Entry> out = new ArrayList<>();
        try {
            FileInputStream in = new FileInputStream(file);
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            try {
                byte[] b = new byte[8192];
                for (int n; (n = in.read(b)) > 0; ) o.write(b, 0, n);
            } finally {
                in.close();
            }
            Entry e = null;
            for (String line : o.toString("UTF-8").split("\n")) {
                if (line.length() == 0) continue;
                String[] p = line.split("\t", -1);
                for (int i = 0; i < p.length; i++) p[i] = plain(p[i]);
                if (p[0].equals("E")) {
                    e = new Entry();
                    e.type = Ops.Type.valueOf(p[1]);
                    e.time = Long.parseLong(p[2]);
                    e.title = p[3];
                    out.add(e);
                } else if (e != null) {
                    e.steps.add(p);
                }
            }
        } catch (Exception ignored) {
            // אין יומן, או יומן פגום: אין מה לבטל
        }
        return out;
    }

    private void save(List<Entry> l) {
        StringBuilder b = new StringBuilder();
        for (Entry e : l) {
            b.append("E\t").append(e.type).append('\t').append(e.time).append('\t').append(safe(e.title)).append('\n');
            for (String[] s : e.steps) {
                for (int i = 0; i < s.length; i++) b.append(i == 0 ? "" : "\t").append(safe(s[i]));
                b.append('\n');
            }
        }
        File tmp = new File(file.getPath() + ".tmp");
        try {
            FileOutputStream o = new FileOutputStream(tmp);
            try {
                o.write(b.toString().getBytes("UTF-8"));
            } finally {
                o.close();
            }
            if (!tmp.renameTo(file)) {
                file.delete();
                tmp.renameTo(file);
            }
        } catch (IOException ignored) {
        }
    }

    private static String safe(String s) {
        return s.replace("%", "%25").replace("\t", "%09").replace("\n", "%0A");
    }

    private static String plain(String s) {
        return s.replace("%0A", "\n").replace("%09", "\t").replace("%25", "%");
    }
}
