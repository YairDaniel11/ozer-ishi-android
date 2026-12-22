package il.ozerishi;

import android.content.Context;

import il.ozerishi.zim.HebText;
import il.ozerishi.zim.SplitSource;
import il.ozerishi.zim.ZimFile;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * חיפוש ערכים בקבצי ZIM (ויקיפדיה, המכלול וכו') והפיכתם לפסקאות טקסט להקראה.
 * הקבצים נפתחים פעם אחת ונשארים פתוחים (פתיחה זולה; המטמון של ZimFile מוגבל).
 */
final class Wiki {
    static final class Article {
        final String title;
        final String source;
        final List<String> paragraphs;

        Article(String t, String s, List<String> p) {
            title = t;
            source = s;
            paragraphs = p;
        }
    }

    private final List<ZimFile> books = new ArrayList<>();
    /** מתי הייתה הסריקה המלאה האחרונה (0 = עוד לא). */
    private static volatile long scannedAt;
    private final List<String> names = new ArrayList<>();
    private boolean scanned;

    synchronized int count(Context c) {
        scan(c);
        return books.size();
    }

    /**
     * כשאין קבצים: סריקה מלאה מחדש (אם לא נסרק בדקה האחרונה) - אולי הקבצים הועתקו אחרי הפתיחה,
     * או שהרשימה השמורה מהתקנה קודמת. null = עדיין אין.
     */
    int countFresh(Context c) {
        int n = count(c);
        if (n > 0 || System.currentTimeMillis() - scannedAt < 60 * 1000L) return n;
        rescan(c);
        return count(c);
    }

    synchronized List<String> names(Context c) {
        scan(c);
        return new ArrayList<>(names);
    }

    /**
     * סריקה מלאה של האחסון (איטית), עדכון המטמון והחלפת הרשימה.
     * הסריקה עצמה מחוץ לנעילה, כך שחיפושים בקבצים הקיימים ממשיכים בינתיים.
     */
    void rescan(Context c) {
        swap(fullScan(c));
    }

    private static List<File> fullScan(Context c) {
        long t0 = System.currentTimeMillis();
        List<File> files = Files.findZims(c);
        Collections.sort(files);
        Files.saveZimCache(c, files);
        Files.log("סריקת ZIM: " + files.size() + " קבצים ב-" + (System.currentTimeMillis() - t0) + "ms"
                + (files.isEmpty() ? " · נסרקו: " + Files.lastZimRoots : ""));
        scannedAt = System.currentTimeMillis();
        return files;
    }

    private void closeAll() {
        for (ZimFile z : books) {
            try {
                z.close();
            } catch (Exception ignored) {
            }
        }
        books.clear();
        names.clear();
    }

    private synchronized void swap(List<File> files) {
        closeAll();
        scanned = true;
        open(files);
    }

    /**
     * בפעם הראשונה: הרשימה מהמטמון (מהיר). סריקה מלאה רק כשצריך - בלי מטמון (סינכרונית, פעם ראשונה בלבד),
     * או ברקע אם קובץ מהמטמון חסר/השתנה או שלא נמצאו קבצים בכלל (אולי הועתקו מאז).
     * סריקה יזומה: rescan (מההגדרות, ואחרי אישור הרשאת אחסון).
     */
    private void scan(Context c) {
        if (scanned) return;
        scanned = true;
        closeAll(); // ניסיון חוזר אחרי שקובץ לא נפתח
        boolean[] stale = {false};
        List<File> files = Files.cachedZims(c, stale);
        if (files == null) {
            files = fullScan(c);
        } else if (stale[0] || files.isEmpty()) {
            final Context app = c.getApplicationContext();
            new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        rescan(app);
                    } catch (Throwable t) {
                        Files.log("סריקת ZIM ברקע נכשלה: " + t);
                    }
                }
            }, "zim-rescan").start();
        }
        Collections.sort(files);
        open(files);
    }

    private void open(List<File> files) {
        for (File f : files) {
            try {
                ZimFile z = SplitSource.isFirstPart(f.getName()) ? ZimFile.openSplit(f) : new ZimFile(f);
                books.add(z);
                String title = z.metadata("Title");
                names.add(title != null && title.length() > 0 ? title : f.getName().replaceAll("\\.zim(aa)?$", ""));
                Files.log("ZIM: " + f.getAbsolutePath());
            } catch (Throwable t) {
                Files.log("לא ניתן לפתוח " + f.getName() + ": " + t);
                if (t instanceof OutOfMemoryError) scanned = false; // רגע של עומס: לנסות שוב בבקשה הבאה, ולא לוותר על הקובץ
            }
        }
    }

    /** מחפש ערך לפי שם. מחזיר null אם לא נמצא. */
    synchronized Article lookup(Context c, String query) {
        return lookup(c, query, null);
    }

    /** האם יש קובץ ששמו מכיל את הטקסט (למשל "מילון"). */
    synchronized boolean has(Context c, String nameContains) {
        scan(c);
        for (String n : names) if (n.contains(nameContains)) return true;
        return false;
    }

    /** only: רק בקבצים ששמם מכיל את הטקסט (למשל "מילון", "ויקיטקסט"), או null לכולם. */
    synchronized Article lookup(Context c, String query, String only) {
        scan(c);
        String q = query.trim();
        if (q.length() == 0) return null;
        List<String> tries = new ArrayList<>();
        tries.add(q);
        // "הרמב"ם" -> "רמב"ם", "הכותל" -> "כותל"
        if (q.length() > 3 && q.charAt(0) == 'ה') tries.add(q.substring(1));
        for (String t : tries) {
            for (int i = 0; i < books.size(); i++) {
                if (only != null && !names.get(i).contains(only)) continue;
                try {
                    Article a = exact(books.get(i), names.get(i), t);
                    if (a != null) return a;
                } catch (Throwable e) {
                    Files.log("שגיאה בקריאת ZIM: " + e);
                }
            }
        }
        // התאמה חכמה (אותיות סופיות, אותיות שימוש, ראשי תיבות) - ההצעה הראשונה שמתחילה בשאילתה
        for (String t : tries) {
            for (int i = 0; i < books.size(); i++) {
                if (only != null && !names.get(i).contains(only)) continue;
                try {
                    ZimFile z = books.get(i);
                    for (ZimFile.Entry e : z.suggest(t, 4)) {
                        if (!close(ZimFile.displayTitle(e), t)) continue;
                        Article a = read(z, names.get(i), e);
                        if (a != null) return a;
                    }
                } catch (Throwable e) {
                    Files.log("שגיאה בחיפוש ZIM: " + e);
                }
            }
        }
        return null;
    }

    /** הכותרת קרובה מספיק לשאילתה (לא ערך אחר שרק מתחיל באותן אותיות). */
    private static boolean close(String title, String q) {
        String a = HebText.fold(title), b = HebText.fold(q);
        int paren = a.indexOf(" (");
        if (paren > 0) a = a.substring(0, paren);
        return a.equals(b) || a.length() <= b.length() + 2;
    }

    private static Article exact(ZimFile z, String source, String q) throws java.io.IOException {
        String url = q.replace(' ', '_');
        ZimFile.Entry e = z.find(z.contentNs, url);
        if (e == null && !z.newScheme) e = z.find('A', url);
        if (e == null) return null;
        return read(z, source, e);
    }

    private static Article read(ZimFile z, String source, ZimFile.Entry e) throws java.io.IOException {
        ZimFile.Entry t = z.resolve(e);
        if (t == null || t.mime == null || !t.mime.startsWith("text/html")) return null;
        String html = new String(z.content(t), ZimFile.UTF8);
        List<String> paras = paragraphs(html);
        if (paras.isEmpty()) return null;
        return new Article(ZimFile.displayTitle(t), source, paras);
    }

    // ---------- HTML -> פסקאות ----------

    private static final Pattern P = Pattern.compile("(?is)<p[^>]*>(.*?)</p>");
    private static final Pattern DROP = Pattern.compile(
            "(?is)<(script|style|sup|table|figure)[^>]*>.*?</\\1>|<span[^>]*class=\"[^\"]*(mwe-math|reference)[^\"]*\"[^>]*>.*?</span>");
    private static final Pattern TAGS = Pattern.compile("(?s)<[^>]*>");
    private static final Pattern REFS = Pattern.compile("\\[(\\d+|דרוש מקור|הערה \\d+|[a-z])\\]");
    private static final Pattern SPACES = Pattern.compile("\\s+");
    private static final Pattern ENTITY = Pattern.compile("&#(x?)([0-9a-fA-F]+);");

    // מילונים (ויקימילון): ההגדרות ברשימה ממוספרת ולא בפסקאות
    private static final Pattern OL = Pattern.compile("(?is)<ol[^>]*>(.*?)</ol>");
    private static final Pattern SUBLIST = Pattern.compile("(?is)<(ul|dl|ol)[^>]*>.*?</\\1>");
    private static final Pattern LI = Pattern.compile("(?is)<li[^>]*>(.*?)(?=<li[\\s>]|$)");

    private static final Pattern SENSE = Pattern.compile("(?is)<div class=['\"]sense['\"]>\\s*<span[^>]*>(.*?)</span>\\s*(?:<div class=['\"]src['\"]>(.*?)</div>)?");

    static List<String> paragraphs(String html) {
        List<String> out = new ArrayList<>();
        Matcher m = P.matcher(html);
        while (m.find() && out.size() < 40) {
            String t = clean(m.group(1));
            if (t.length() >= 25 && !META.matcher(t).find()) out.add(t);
        }
        // בוויקימילון הפסקה היחידה היא לפעמים הערה ("הקטגוריה מים בוויקימילון") וההגדרות ברשימה -
        // ההערה כבר סוננה (META), אז עוברים להגדרות (מהצילום, 17.12.2026)
        if (!out.isEmpty()) return out;
        // מילון כלי קודש (הגרסה מ-22.12.2026): <div class='sense'><span>פירוש</span><div class='src'>מקור: ...</div></div>
        List<String> senses = new ArrayList<>();
        Matcher s = SENSE.matcher(html);
        while (s.find() && senses.size() < 40) {
            String t = clean(s.group(1)), src = clean(s.group(2) == null ? "" : s.group(2)).replaceFirst("^מקור: ?", "");
            if (t.length() > 0) senses.add(src.length() > 0 ? t + " (" + src + ")" : t);
        }
        for (int i = 0; i < senses.size(); i++) out.add(senses.size() > 1 ? (i + 1) + ". " + senses.get(i) : senses.get(i));
        if (!out.isEmpty()) return out;
        // אין פסקאות - ההגדרות מהרשימות הממוספרות (בלי דוגמאות ותתי-רשימות)
        Matcher o = OL.matcher(html);
        while (o.find() && out.size() < 40) {
            List<String> items = new ArrayList<>();
            Matcher li = LI.matcher(SUBLIST.matcher(o.group(1)).replaceAll(" "));
            while (li.find()) {
                String t = clean(li.group(1));
                if (t.length() >= 2) items.add(t);
            }
            for (int i = 0; i < items.size() && out.size() < 40; i++) {
                out.add(items.size() > 1 ? (i + 1) + ". " + items.get(i) : items.get(i));
            }
        }
        return out;
    }

    /** פסקאות של הסבר על הדף עצמו, לא על הנושא. */
    private static final Pattern META = Pattern.compile("^(הקטגוריה|קטגוריה:|ערך זה|דף זה|ראו גם|לפירושים נוספים|ערך מורחב|יש להבחין"
            // שורות ניווט ("< הקודם · הבא >", "<< · ברכות ג. · >>") והסבר על המיזם
            + "|מטרת פרויקט פרשני)|^[<«]|מעבר לתחתית הדף$");

    private static String clean(String s) {
        String t = DROP.matcher(s).replaceAll(" ");
        t = TAGS.matcher(t).replaceAll("");
        t = entities(t);
        t = REFS.matcher(t).replaceAll("");
        t = SPACES.matcher(t).replaceAll(" ").trim();
        return t.replace(" ,", ",").replace(" .", ".").replace("( ", "(").replace(" )", ")");
    }

    private static String entities(String s) {
        s = s.replace("&nbsp;", " ").replace("&quot;", "\"").replace("&lt;", "<").replace("&gt;", ">")
                .replace("&#39;", "'").replace("&rlm;", "").replace("&lrm;", "");
        Matcher m = ENTITY.matcher(s);
        StringBuffer sb = new StringBuffer();
        while (m.find()) {
            String rep;
            try {
                int cp = Integer.parseInt(m.group(2), m.group(1).length() > 0 ? 16 : 10);
                rep = new String(Character.toChars(cp));
            } catch (RuntimeException e) {
                rep = "";
            }
            m.appendReplacement(sb, Matcher.quoteReplacement(rep));
        }
        m.appendTail(sb);
        return sb.toString().replace("&amp;", "&");
    }
}
