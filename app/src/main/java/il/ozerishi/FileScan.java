package il.ozerishi;

import java.io.File;
import java.text.Collator;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * מציאת קבצים ותיקיות לבקשות של FileCmd: תוכן תיקייה, תיקייה לפי שם, וקבצים לפי סוג, שם, זמן וגודל. קריאה בלבד.
 * השורשים (זיכרון, כרטיס) ומאגר התמונות של אנדרואיד מגיעים מ-FilesTalk, כדי שהבדיקות ירוצו במחשב (FileScanTest).
 */
final class FileScan {
    static final int MAX = 60;
    private static final int DEPTH = 8, VISITS = 60000;
    static final Set<String> PHOTOS = set("jpg jpeg png gif bmp webp heic heif dng"), VIDEOS = set("mp4 3gp mkv avi webm mov m4v ts"),
            DOCS = set("pdf doc docx odt rtf txt xls xlsx ods csv ppt pptx odp epub htm html");

    /** זמן ומקום של תמונה, ממאגר המדיה או מהקובץ עצמו. */
    static final class Shot {
        final long time;
        final double lat, lon;

        Shot(long time, double lat, double lon) {
            this.time = time;
            this.lat = lat;
            this.lon = lon;
        }

        boolean located() {
            return lat != 0 || lon != 0;
        }
    }

    /** הזמן והמקום של קובץ. null = לא ידוע (אז הזמן הוא זמן השינוי של הקובץ). */
    interface Shots {
        Shot of(File f, boolean place);
    }

    final List<File> roots;
    final Shots shots;
    private final long until;
    private int visited;
    /** החיפוש נעצר לפני הסוף (זמן או כמות). */
    boolean cutShort;

    FileScan(List<File> roots, Shots shots, long millis) {
        this.roots = roots;
        this.shots = shots;
        until = System.currentTimeMillis() + millis;
    }

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    static boolean photo(File f) {
        return PHOTOS.contains(FileFinder.extOf(f.getName()));
    }

    /** תיקייה שלא נכנסים אליה בחיפוש: מוסתרת (גם סל המחזור), ונתונים של אפליקציות. */
    static boolean skip(File dir) {
        String n = dir.getName();
        if (n.startsWith(".")) return true;
        File p = dir.getParentFile();
        return p != null && p.getName().equals("Android") && (n.equals("data") || n.equals("obb"));
    }

    /**
     * קבצים של האפליקציות שלנו בתיקייה Ozer: יומנים, גיבויים והגדרות. הם מתעדכנים מעצמם ויש בהם תוכן פרטי, ולכן הם
     * לא תוצאה של חיפוש ("אילו קבצים הגיעו היום", "באיזה מסמך כתוב"). הקלטות, תמלולים ותמונות נשארים, וגם תוכן התיקייה כשפותחים אותה.
     */
    static boolean own(File f) {
        File p = f.getParentFile();
        if (p == null) return false;
        String n = f.getName().toLowerCase(Locale.ROOT);
        if (p.getName().equals("files")) return n.matches("(?:log|autotest)[^/]*\\.txt");
        if (n.matches("(?:ozer|clock|notes|luach|recorder|sedarim|seforim|minyanim|siddur)[-_](?:backup|log|settings)[^/]*\\.(?:json|txt|zip)")) return true;
        for (File d = p; d != null; d = d.getParentFile())
            if (d.getName().equals("Ozer")) return n.matches("[^/]*\\.(?:json|log|bak|db|tmp)") || n.matches("(?:[^/]*[-_])?(?:log|autotest|backup|crash)[^/]*\\.(?:txt|zip)");
        return false;
    }

    // ---------- תיקיות ----------

    /** התיקיות שמתאימות לשם או למפתח (FileCmd.DOWNLOAD...). ריק = אין. */
    List<File> folder(String key) {
        List<File> out = new ArrayList<>();
        if (key == null) return out;
        if (key.equals(FileCmd.PHONE)) {
            if (!roots.isEmpty()) out.add(roots.get(0));
            return out;
        }
        if (key.equals(FileCmd.CARD)) {
            if (roots.size() > 1) out.add(roots.get(1));
            return out;
        }
        if (key.startsWith("@")) {
            for (String p : KNOWN.get(key).split("\\|"))
                for (File r : roots) {
                    File f = new File(r, p);
                    if (f.isDirectory() && !out.contains(f) && !has(out, f)) out.add(f);
                }
            return out.size() > 1 && !key.equals(FileCmd.WHATSAPP) ? new ArrayList<>(out.subList(0, 1)) : out;
        }
        if (key.startsWith("/")) {
            File f = new File(key);
            if (f.isDirectory()) out.add(f);
            return out;
        }
        List<File> part = new ArrayList<>();
        String q = FileFinder.plain(key), bare = q.startsWith("ה") && q.length() > 3 ? q.substring(1) : q;
        for (File r : roots) dirs(r, 0, q, bare, out, part);
        if (out.isEmpty() && part.isEmpty() && FileCmd.near(key) != null) return folder(FileCmd.near(key));
        return out.isEmpty() ? part : out;
    }

    private static final Map<String, String> KNOWN = new HashMap<>();
    static {
        KNOWN.put(FileCmd.DOWNLOAD, "Download|Downloads");
        KNOWN.put(FileCmd.DOCUMENTS, "Documents");
        KNOWN.put(FileCmd.CAMERA, "DCIM/Camera|DCIM");
        KNOWN.put(FileCmd.PICTURES, "Pictures|DCIM");
        KNOWN.put(FileCmd.SCREENS, "Pictures/Screenshots|DCIM/Screenshots|Screenshots");
        KNOWN.put(FileCmd.MUSIC, "Music");
        KNOWN.put(FileCmd.MOVIES, "Movies|DCIM/Camera");
        KNOWN.put(FileCmd.WHATSAPP, "Android/media/com.whatsapp/WhatsApp/Media|WhatsApp/Media|WhatsApp");
        KNOWN.put(FileCmd.RECORDS, "Recordings|Sounds|Ozer");
    }

    /** איפה תיקייה מוכרת אמורה להיות, כשהיא עוד לא קיימת. */
    static String known(String key) {
        return KNOWN.get(key).split("\\|")[0];
    }

    private static boolean has(List<File> l, File f) {
        for (File x : l) if (canon(x).equals(canon(f))) return true;
        return false;
    }

    static String canon(File f) {
        try {
            return f.getCanonicalPath();
        } catch (Exception e) {
            return f.getAbsolutePath();
        }
    }

    private void dirs(File d, int depth, String q, String bare, List<File> whole, List<File> part) {
        if (depth > 6 || stop()) return;
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (++visited > VISITS) return;
            if (!f.isDirectory() || skip(f)) continue;
            String n = FileFinder.plain(f.getName());
            if ((n.equals(q) || n.equals(bare)) && !has(whole, f)) whole.add(f);
            else if (q.length() > 2 && (" " + n + " ").contains(" " + bare + " ") && !has(part, f)) part.add(f);
            else if (q.indexOf(' ') > 0 && FileFinder.allIn(n, q) && !has(part, f)) part.add(f);
            dirs(f, depth + 1, q, bare, whole, part);
        }
    }

    private boolean stop() {
        if (System.currentTimeMillis() <= until && visited <= VISITS) return false;
        return cutShort = true;
    }

    /** תוכן תיקייה: תיקיות ואחריהן קבצים, לפי שם. null = אי אפשר לקרוא אותה. */
    static List<File> content(File dir) {
        File[] l = dir.listFiles();
        if (l == null) return null;
        List<File> out = new ArrayList<>();
        for (File f : l) if (!f.getName().startsWith(".")) out.add(f);
        final Map<File, Boolean> isDir = new HashMap<>();
        for (File f : out) isDir.put(f, f.isDirectory());
        final Collator he = Collator.getInstance(new Locale("he"));
        Collections.sort(out, new Comparator<File>() {
            @Override public int compare(File a, File b) {
                boolean x = isDir.get(a), y = isDir.get(b);
                return x != y ? (x ? -1 : 1) : he.compare(a.getName(), b.getName());
            }
        });
        return out;
    }

    // ---------- קבצים ----------

    private static final class Hit {
        final File f;
        final int score;
        final long time, size;

        Hit(File f, int score, long time, long size) {
            this.f = f;
            this.score = score;
            this.time = time;
            this.size = size;
        }
    }

    /** הקבצים שמתאימים לבקשה, מסודרים: לפי גודל, או לפי התאמה ואז מהחדש לישן. all = בלי הגבלה (לפעולה על כולם). */
    List<File> find(final FileCmd c, boolean all) {
        List<File> from = c.folder == null ? roots : folder(c.folder);
        List<Hit> hits = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        FileFinder.Req q = new FileFinder.Req(c.words, c.exts.isEmpty() ? types(c.kind) : c.exts, false);
        for (File r : from) walk(r, 0, c, q, hits, seen);
        Collections.sort(hits, new Comparator<Hit>() {
            @Override public int compare(Hit a, Hit b) {
                if (c.big) return Long.compare(b.size, a.size);
                return a.score != b.score ? b.score - a.score : Long.compare(b.time, a.time);
            }
        });
        List<File> out = new ArrayList<>();
        int max = c.big || c.recent ? 20 : all ? Integer.MAX_VALUE : MAX;
        if (hits.size() > max && !(c.big || c.recent)) cutShort = true;
        for (Hit h : hits) if (out.size() < max) out.add(h.f);
        return out;
    }

    private static Set<String> types(int kind) {
        return kind == FileCmd.PHOTO ? PHOTOS : kind == FileCmd.VIDEO ? VIDEOS : kind == FileCmd.DOC ? DOCS : Collections.<String>emptySet();
    }

    private void walk(File d, int depth, FileCmd c, FileFinder.Req q, List<Hit> out, Set<String> seen) {
        if (depth > DEPTH || stop()) return;
        File[] l = d.listFiles();
        if (l == null) return;
        for (File f : l) {
            if (++visited > VISITS) return;
            String n = f.getName();
            if (n.startsWith(".") || own(f)) continue;
            if (f.isDirectory()) {
                if (!skip(f)) walk(f, depth + 1, c, q, out, seen);
                continue;
            }
            int score = FileFinder.matches(n, q);
            // "תמונות של טיול": גם תמונות בתיקייה בשם הזה
            if (score == 0 && !c.words.isEmpty() && (c.kind == FileCmd.PHOTO || c.kind == FileCmd.VIDEO) && q.exts.contains(FileFinder.extOf(n))
                    && FileFinder.matches(d.getName() + ".x", new FileFinder.Req(c.words, Collections.<String>emptySet(), false)) > 0) score = 1;
            if (score == 0) continue;
            long time = f.lastModified();
            if (c.kind == FileCmd.PHOTO || c.kind == FileCmd.VIDEO || c.place != null) {
                Shot s = shots == null ? null : shots.of(f, false);
                if (s != null && s.time > 0) time = s.time;
                if (c.from > 0 && (time < c.from || time >= c.to)) continue;
                if (c.place != null) {
                    if (s == null || !s.located()) s = shots == null ? null : shots.of(f, true);
                    if (s == null || !s.located() || !near(s.lat, s.lon, c.place)) continue;
                }
            }
            if (c.from > 0 && (time < c.from || time >= c.to)) continue;
            if (seen.add(canon(f))) out.add(new Hit(f, score, time, f.length()));
        }
    }

    // ---------- מקום ----------

    /** התמונה צולמה בעיר הזו: היא הקרובה ביותר מרשימת הערים, ועד 15 ק"מ ממנה. */
    static boolean near(double lat, double lon, String city) {
        double best = 1e9;
        String name = null;
        for (Zmanim.City c : Zmanim.CITIES) {
            double d = km(lat, lon, c.lat, c.lon);
            if (d < best) {
                best = d;
                name = c.name;
            }
        }
        return best <= 15 && name != null && (name.equals(city) || name.startsWith(city + " - "));
    }

    static double km(double a, double b, double c, double d) {
        double x = Math.toRadians(d - b) * Math.cos(Math.toRadians((a + c) / 2)), y = Math.toRadians(c - a);
        return Math.sqrt(x * x + y * y) * 6371;
    }

    // ---------- תצוגה ----------

    static String when(long t) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(t);
        return c.get(Calendar.DAY_OF_MONTH) + "." + (c.get(Calendar.MONTH) + 1) + "." + c.get(Calendar.YEAR) % 100;
    }

    /** "3 קבצים", "תיקייה אחת ו-2 קבצים". */
    static String count(int dirs, int files) {
        String d = dirs == 0 ? "" : dirs == 1 ? "תיקייה אחת" : dirs + " תיקיות", f = files == 0 ? "" : files == 1 ? "קובץ אחד" : files + " קבצים";
        return d.isEmpty() ? f.isEmpty() ? "אין קבצים" : f : f.isEmpty() ? d : d + " ו" + (files == 1 ? "" : "-") + f;
    }
}
