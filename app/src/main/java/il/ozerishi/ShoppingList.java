package il.ozerishi;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/** רשימת קניות: קובץ טקסט פשוט (פריט בכל שורה) בתיקיית העבודה - Ozer/shopping.txt. */
final class ShoppingList {
    private final File file;

    ShoppingList(Context c) {
        file = new File(Files.dataDir(c), "shopping.txt");
    }

    synchronized boolean exists() {
        return file.isFile();
    }

    synchronized List<String> items() {
        List<String> out = new ArrayList<>();
        if (!file.isFile()) return out;
        try {
            for (String line : Files.readUtf8(file).split("\n")) {
                String s = line.trim();
                if (s.length() > 0) out.add(s);
            }
        } catch (java.io.IOException ignored) {
        }
        return out;
    }

    private void write(List<String> items) throws java.io.IOException {
        StringBuilder sb = new StringBuilder();
        for (String s : items) sb.append(s).append('\n');
        Files.writeUtf8(file, sb.toString(), false);
    }

    /** מוסיף פריטים (בלי כפילויות). מחזיר את מה שנוסף בפועל. */
    synchronized List<String> add(List<String> items) throws java.io.IOException {
        List<String> all = items();
        List<String> added = new ArrayList<>();
        for (String s : items) {
            String clean = s.replace('\n', ' ').trim();
            if (clean.length() == 0 || indexOf(all, clean) >= 0) continue;
            all.add(clean);
            added.add(clean);
        }
        write(all);
        return added;
    }

    /** רשימה חדשה (הקודמת נשמרת כ-shopping.bak.txt). */
    synchronized void replace(List<String> items) throws java.io.IOException {
        backup();
        write(new ArrayList<String>());
        add(items);
    }

    /** מסיר פריט שמתאים לטקסט. מחזיר את הפריט שהוסר, או null. */
    synchronized String remove(String query) throws java.io.IOException {
        List<String> all = items();
        int i = indexOf(all, query.trim());
        if (i < 0) return null;
        String s = all.remove(i);
        write(all);
        return s;
    }

    synchronized void clear() throws java.io.IOException {
        backup();
        write(new ArrayList<String>());
    }

    private void backup() {
        if (!file.isFile()) return;
        File bak = new File(file.getParentFile(), "shopping.bak.txt");
        bak.delete();
        file.renameTo(bak);
    }

    /** התאמה גמישה: זהה, מכיל, או בלי ה' הידיעה ("החלב" = "חלב", "ביצים" ~ "תבנית ביצים"). */
    private static int indexOf(List<String> all, String q) {
        String nq = norm(q);
        if (nq.length() == 0) return -1;
        for (int i = 0; i < all.size(); i++) if (norm(all.get(i)).equals(nq)) return i;
        for (int i = 0; i < all.size(); i++) {
            String n = norm(all.get(i));
            if (n.contains(nq) || nq.contains(n)) return i;
        }
        return -1;
    }

    private static String norm(String s) {
        StringBuilder sb = new StringBuilder();
        for (String w : s.trim().split("\\s+")) {
            if (w.length() > 2 && w.charAt(0) == 'ה') w = w.substring(1);
            if (sb.length() > 0) sb.append(' ');
            sb.append(w);
        }
        return sb.toString();
    }

    /**
     * פירוק טקסט לפריטים: לפי פסיקים; בלי פסיקים (הכתבה) - לפי מילים שמתחילות ב-ו'
     * ("חלב ביצים ולחם" -> חלב / ביצים / לחם; "חלב סויה ולחם" -> חלב סויה / לחם). "שני לחם" נשאר פריט אחד.
     */
    private static final java.util.Set<String> ALONE = new java.util.HashSet<>(java.util.Arrays.asList(("חלב ביצים לחם גבינה קוטג' שמנת חמאה סוכר מלח קמח אורז שמן "
            + "עגבניות מלפפונים גזר בצל שום תפוחי חסה כרוב בננות תפוחים תפוזים ענבים לימונים חלות חלה יין מיץ קפה תה עוף בשר דגים טונה פסטה פתיתים קטניות "
            + "שמרים דבש חומוס טחינה זיתים במבה ביסלי עוגיות עוגה חיתולים מגבונים סבון שמפו נרות מפיות").split(" ")));

    static List<String> split(String text) {
        List<String> out = new ArrayList<>();
        String t = text.replace('،', ',').replace(';', ',').replace(" וגם ", ",");
        if (t.contains(",")) {
            for (String p : t.split(",")) {
                String s = p.trim().replaceFirst("^(ו|וגם )", "").trim();
                if (s.length() > 0) out.add(s);
            }
            return out;
        }
        StringBuilder cur = new StringBuilder();
        boolean list = t.contains(" ו"); // "חלב ביצים וגבינה": רשימה, ושני מצרכים שלא הולכים יחד הם שניים
        for (String w : t.trim().split("\\s+")) {
            if (list && cur.length() > 0 && ALONE.contains(cur.toString()) && ALONE.contains(w)) {
                out.add(cur.toString());
                cur.setLength(0);
            }
            if (w.length() > 2 && w.charAt(0) == 'ו' && cur.length() > 0) {
                out.add(cur.toString());
                cur.setLength(0);
                w = w.substring(1);
            }
            if (cur.length() > 0) cur.append(' ');
            cur.append(w);
        }
        if (cur.length() > 0) out.add(cur.toString());
        return out;
    }
}
