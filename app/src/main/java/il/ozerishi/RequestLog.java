package il.ozerishi;

import android.content.Context;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * היסטוריית בקשות ארוכה (עד MAX בקשות, גם אחרי שהשיחה שעל המסך התקצרה ל-40 פריטים).
 * שורה לכל בקשה: "זמן\tטקסט". "היסטוריה" מציג את האחרונות, "חפש בהיסטוריה X" - את המתאימות,
 * וכל אחת היא כפתור שמבקש אותה שוב. "נקה את ההיסטוריה" מוחק גם אותה.
 * החלק הטהור (parse / search / trimmed) נבדק ב-RequestLogTest.
 */
final class RequestLog {
    private RequestLog() { }

    static final int MAX = 300;
    private static final String FILE = "requests.txt";

    static final class Item {
        final long at;
        final String text;

        Item(long at, String text) {
            this.at = at;
            this.text = text;
        }
    }

    private static File file(Context c) { return new File(c.getFilesDir(), FILE); }

    static synchronized void add(Context c, String text) {
        if (text == null) return;
        String t = text.replace('\n', ' ').replace('\t', ' ').trim();
        if (t.length() == 0) return;
        List<String> lines = trimmed(read(c), MAX - 1);
        lines.add(System.currentTimeMillis() + "\t" + t);
        write(c, lines);
    }

    static synchronized List<Item> load(Context c) {
        List<Item> out = new ArrayList<>();
        for (String l : read(c)) {
            Item i = parse(l);
            if (i != null) out.add(i);
        }
        return out;
    }

    static synchronized void clear(Context c) {
        file(c).delete();
    }

    /** "זמן\tטקסט" -> פריט; שורה פגומה -> null. */
    static Item parse(String line) {
        if (line == null) return null;
        int tab = line.indexOf('\t');
        if (tab <= 0 || tab == line.length() - 1) return null;
        try {
            return new Item(Long.parseLong(line.substring(0, tab)), line.substring(tab + 1).trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** max השורות האחרונות. */
    static List<String> trimmed(List<String> lines, int max) {
        int from = Math.max(0, lines.size() - max);
        return new ArrayList<>(lines.subList(from, lines.size()));
    }

    /**
     * הבקשות שמכילות את כל המילים של q (בלי הבדל ה' הידיעה בתחילת מילה), מהחדשה לישנה, בלי כפילויות.
     * q ריק - האחרונות. skip - בקשות שלא להציג (למשל "היסטוריה" עצמה).
     */
    static List<String> search(List<Item> items, String q, int max, Set<String> skip) {
        String[] words = q == null ? new String[0] : norm(q).split(" ");
        Set<String> out = new LinkedHashSet<>();
        for (int i = items.size() - 1; i >= 0 && out.size() < max; i--) {
            String t = items.get(i).text;
            if (skip != null && skip.contains(t)) continue;
            String n = " " + norm(t) + " ";
            boolean all = true;
            for (String w : words) {
                if (w.length() == 0) continue;
                String bare = w.startsWith("ה") && w.length() > 2 ? w.substring(1) : w;
                if (!n.contains(w) && !n.contains(" ה" + bare) && !n.contains(" " + bare)) {
                    all = false;
                    break;
                }
            }
            if (all) out.add(t);
        }
        return new ArrayList<>(out);
    }

    private static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[?!,.:;\"']+", " ").replaceAll("\\s+", " ").trim();
    }

    private static List<String> read(Context c) {
        List<String> out = new ArrayList<>();
        File f = file(c);
        if (!f.isFile()) return out;
        try {
            InputStream in = new FileInputStream(f);
            try {
                byte[] b = new byte[(int) Math.min(f.length(), 512 * 1024)];
                int n = 0, r;
                while (n < b.length && (r = in.read(b, n, b.length - n)) > 0) n += r;
                for (String l : new String(b, 0, n, "UTF-8").split("\n")) {
                    if (l.trim().length() > 0) out.add(l);
                }
            } finally {
                in.close();
            }
        } catch (IOException e) {
            Files.log("קריאת היסטוריית הבקשות: " + e);
        }
        return out;
    }

    private static void write(Context c, List<String> lines) {
        StringBuilder sb = new StringBuilder();
        for (String l : lines) sb.append(l).append('\n');
        File tmp = new File(c.getFilesDir(), FILE + ".tmp");
        try {
            OutputStream out = new FileOutputStream(tmp);
            try {
                out.write(sb.toString().getBytes("UTF-8"));
            } finally {
                out.close();
            }
            if (!tmp.renameTo(file(c))) {
                file(c).delete();
                tmp.renameTo(file(c));
            }
        } catch (IOException e) {
            Files.log("שמירת היסטוריית הבקשות: " + e);
        }
    }
}
