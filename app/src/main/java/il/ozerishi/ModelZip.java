// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/voice/ModelFiles.java (מורחב: רשימת תכולה עם SHA-256, מקום פנוי, התקדמות)
package il.ozerishi;

import java.io.File;
import java.io.FileOutputStream;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/**
 * מודל ההכתבה מקובץ zip, לגרסה הקלה (ה-APK בלי assets/asr): חילוץ בהזרמה ובדיקה. Java טהור, בלי אנדרואיד.
 * <p>
 * הקובץ נבנה ב-CI (ozer-ishi-asr-model.zip): ארבעת קובצי המודל כמו שהם, ו-{@link #MANIFEST} - גרסה, וגודל ו-SHA-256
 * לכל קובץ. כשיש רשימה כזו, כל קובץ חייב להתאים לה בדיוק; בלעדיה (zip שמישהו ארז בעצמו) - רק גבולות גודל סבירים.
 * הנתיבים שבתוך ה-zip לא משמשים לכתיבה: רק ארבעת השמות הידועים, מכל תיקייה שבתוכו, נכתבים לתוך התיקייה שקיבלנו.
 */
final class ModelZip {
    private ModelZip() {}

    /** שם רשימת התכולה בתוך ה-zip. */
    static final String MANIFEST = "manifest.txt";
    /** השורה הראשונה של רשימת התכולה (והגרסה של הפורמט). */
    static final String MAGIC = "ozer-ishi-asr-model";
    /** הקבצים שהמנוע צריך - באותו סדר כמו ModelInstaller.FILES (גם סדר "החתימה"). */
    static final String[] NAMES = {"encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"};
    /** גבולות גודל לכל קובץ, בבתים (המודל הנוכחי: כ-70MB, 1MB, 0.8MB ו-17KB). */
    static final long[] MIN = {1000000L, 100000L, 100000L, 1000L};
    static final long[] MAX = {400L << 20, 50L << 20, 50L << 20, 2L << 20};
    /** כמה מקום צריך כשאין רשימת תכולה שאומרת בדיוק (המודל הנוכחי כ-72MB). */
    static final long GUESS_TOTAL = 80L << 20;
    /** מרווח ביטחון מעבר לגודל הקבצים. */
    static final long MARGIN = 8L << 20;
    private static final int MAX_MANIFEST = 16 * 1024;

    // ---------- רשימת התכולה ----------

    static final class Manifest {
        String model = "", rev = "", app = "";
        /** שם -> {גודל}; ו-sha לפי אותו שם (אותיות קטנות). */
        final Map<String, Long> size = new LinkedHashMap<>();
        final Map<String, String> sha = new LinkedHashMap<>();

        long total() {
            long t = 0;
            for (Long n : size.values()) t += n;
            return t;
        }

        /** תיאור קצר לגרסה (ליומן ולהודעה). */
        String version() {
            String r = rev.length() > 8 ? rev.substring(0, 8) : rev;
            return (app.length() > 0 ? app : "") + (r.length() > 0 ? (app.length() > 0 ? " · " : "") + r : "");
        }
    }

    /**
     * פענוח רשימת התכולה. פורמט (שורה לכל ערך, # = הערה):
     * <pre>
     * ozer-ishi-asr-model 1
     * model ivrit-ai/zipformer2-66m-streaming-he
     * rev ee769a2...
     * app v1.7
     * file encoder.int8.onnx 70123456 6c6feb...
     * </pre>
     * זורק IllegalArgumentException עם הסבר אם הרשימה לא תקינה.
     */
    static Manifest parseManifest(String text) {
        Manifest m = new Manifest();
        boolean magic = false;
        String[] lines = text.replace("\r", "").split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.length() == 0 || line.startsWith("#")) continue;
            String[] p = line.split("\\s+");
            if (!magic) {
                if (!p[0].equals(MAGIC)) throw new IllegalArgumentException("זו לא רשימת התכולה של מודל ההכתבה");
                if (p.length > 1 && !p[1].equals("1")) throw new IllegalArgumentException("גרסת קובץ המודל חדשה מדי - צריך לעדכן את העוזר");
                magic = true;
                continue;
            }
            if (p[0].equals("file")) {
                if (p.length != 4) throw new IllegalArgumentException("שורה פגומה ברשימת התכולה: " + line);
                String name = p[1];
                if (index(name) < 0) continue; // קובץ שלא צריך (רישיון וכו')
                long n;
                try {
                    n = Long.parseLong(p[2]);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("גודל לא תקין ברשימת התכולה: " + line);
                }
                String h = p[3].toLowerCase(java.util.Locale.ROOT);
                if (!h.matches("[0-9a-f]{64}")) throw new IllegalArgumentException("חתימה לא תקינה ברשימת התכולה: " + name);
                if (m.size.containsKey(name)) throw new IllegalArgumentException("ברשימת התכולה יש פעמיים את " + name);
                m.size.put(name, n);
                m.sha.put(name, h);
            } else if (p.length > 1) {
                String v = line.substring(p[0].length()).trim();
                if (p[0].equals("model")) m.model = v;
                else if (p[0].equals("rev")) m.rev = v;
                else if (p[0].equals("app")) m.app = v;
                // מפתח לא מוכר - מתעלמים (תאימות קדימה)
            }
        }
        if (!magic) throw new IllegalArgumentException("רשימת התכולה ריקה");
        List<String> missing = new ArrayList<>();
        for (String n : NAMES) if (!m.size.containsKey(n)) missing.add(n);
        if (!missing.isEmpty()) throw new IllegalArgumentException("ברשימת התכולה חסר: " + join(missing));
        for (int i = 0; i < NAMES.length; i++) {
            long n = m.size.get(NAMES[i]);
            if (n < MIN[i] || n > MAX[i]) throw new IllegalArgumentException("גודל לא סביר ברשימת התכולה: " + NAMES[i]);
        }
        return m;
    }

    // ---------- חילוץ ----------

    /** כמה מקום פנוי יש עכשיו בתיקיית היעד (בבתים); מספר שלילי = לא ידוע. */
    interface Space {
        long usable();
    }

    interface Progress {
        void onProgress(int percent);
    }

    /** תוצאת חילוץ: error == null = הצליח. */
    static final class Result {
        String error;
        Manifest manifest;
        /** הגדלים בסדר NAMES (ל"חתימה" של ModelInstaller). */
        final long[] sizes = new long[NAMES.length];

        boolean ok() {
            return error == null;
        }
    }

    /**
     * מחלץ מה-zip את ארבעת הקבצים לתוך dir (שנוצרת אם צריך) ובודק אותם. לא סוגר את in.
     * zip שעוטף את קובץ המודל (Artifacts של GitHub) - נפתח פנימה.
     * zipLength = גודל קובץ ה-zip להתקדמות (0 = לא ידוע). קובץ פגום או קטוע זורק IOException
     * (ההסבר למשתמש: {@link #why(Throwable)}). בכישלון התיקייה נשארת חלקית - המחלקה הקוראת מוחקת אותה.
     */
    static Result extract(InputStream in, File dir, long zipLength, Space space, Progress progress) throws IOException {
        Result r = new Result();
        if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("לא ניתן ליצור את " + dir);
        Counting counted = new Counting(in);
        ZipInputStream zip = new ZipInputStream(counted);
        boolean[] got = new boolean[NAMES.length];
        String[] sha = new String[NAMES.length];
        boolean any = false;
        long written = 0;
        int lastPct = -1;
        byte[] buf = new byte[64 * 1024];
        ZipEntry e;
        while ((e = zip.getNextEntry()) != null) {
            any = true;
            if (e.isDirectory()) continue;
            String base = base(e.getName());
            if (ModelSearch.rank(base) > 0 && r.manifest == null && written == 0) {
                // zip בתוך zip: קובץ ה-Artifacts של GitHub Actions עוטף את ozer-ishi-asr-model.zip בעוד zip
                return extract(zip, dir, zipLength, space, progress);
            }
            if (base.equals(MANIFEST)) {
                if (r.manifest != null) return fail(r, "בקובץ יש פעמיים את " + MANIFEST);
                byte[] mb = readSmall(zip, MAX_MANIFEST);
                if (mb == null) return fail(r, "רשימת התכולה גדולה מדי");
                try {
                    r.manifest = parseManifest(new String(mb, "UTF-8"));
                } catch (IllegalArgumentException x) {
                    return fail(r, x.getMessage());
                }
                // קובץ שכבר חולץ לפני הרשימה (zip שנארז בסדר אחר) - נבדק בסוף
                continue;
            }
            int i = index(base);
            if (i < 0) continue; // רישיון, קובץ README וכו' - לא נכתבים
            if (got[i]) return fail(r, "בקובץ יש פעמיים את " + NAMES[i]);
            if (space != null) {
                // לפני כל קובץ: יש מקום לכל מה שנשאר? (לפי רשימת התכולה אם כבר נקראה, אחרת הערכה)
                long total = r.manifest != null ? r.manifest.total() : GUESS_TOTAL;
                long need = Math.max(0, total - written) + MARGIN;
                long free = space.usable();
                if (free >= 0 && free < need) return fail(r, noSpace(need, free));
            }
            MessageDigest md = sha256();
            long n = 0;
            FileOutputStream out = new FileOutputStream(new File(dir, NAMES[i]));
            try {
                int k;
                while ((k = zip.read(buf)) > 0) {
                    n += k;
                    if (n > MAX[i]) return fail(r, NAMES[i] + " גדול מדי - זה לא מודל ההכתבה");
                    out.write(buf, 0, k);
                    md.update(buf, 0, k);
                    if (progress != null) {
                        int pct = zipLength > 0 ? (int) Math.min(99, counted.count * 100 / zipLength)
                                : r.manifest != null ? (int) Math.min(99, (written + n) * 100 / Math.max(1, r.manifest.total())) : -1;
                        if (pct >= 0 && pct != lastPct) {
                            lastPct = pct;
                            progress.onProgress(pct);
                        }
                    }
                }
                out.getFD().sync();
            } finally {
                out.close();
            }
            if (n < MIN[i]) return fail(r, NAMES[i] + " קטן מדי - כנראה שהקובץ לא הורד עד הסוף");
            written += n;
            r.sizes[i] = n;
            sha[i] = hex(md.digest());
            got[i] = true;
        }
        if (!any) return fail(r, "זה לא קובץ zip, או שהוא ריק");
        List<String> missing = new ArrayList<>();
        for (int i = 0; i < NAMES.length; i++) if (!got[i]) missing.add(NAMES[i]);
        if (!missing.isEmpty()) return fail(r, "חסר בקובץ: " + join(missing));
        if (r.manifest != null) {
            for (int i = 0; i < NAMES.length; i++) {
                if (r.sizes[i] != r.manifest.size.get(NAMES[i]) || !sha[i].equals(r.manifest.sha.get(NAMES[i]))) {
                    return fail(r, NAMES[i] + " לא תואם לרשימת התכולה - הקובץ פגום או שהורד חלקית");
                }
            }
        }
        if (progress != null) progress.onProgress(100);
        return r;
    }

    private static Result fail(Result r, String why) {
        r.error = why;
        return r;
    }

    static String noSpace(long need, long free) {
        return "אין מספיק מקום פנוי בזיכרון הטלפון: צריך כ-" + mb(need) + "MB, ופנויים " + mb(free)
                + "MB. פנה מקום (למשל מחק הקלטות, סרטונים או קבצים מההורדות) ונסה שוב.";
    }

    private static long mb(long b) {
        return (b + (1 << 19)) >> 20;
    }

    /** הסבר בעברית לשגיאת קריאה/כתיבה בזמן החילוץ. */
    static String why(Throwable t) {
        String m = String.valueOf(t.getMessage());
        if (m.contains("ENOSPC") || m.contains("No space")) {
            return "נגמר המקום בזיכרון הטלפון באמצע הייבוא. פנה מקום ונסה שוב.";
        }
        if (t instanceof java.util.zip.ZipException || t instanceof java.io.EOFException) {
            return "קובץ ה-zip פגום או קטוע - כנראה שההורדה לא הושלמה. כדאי להוריד אותו שוב.";
        }
        return "לא הצלחתי לקרוא את הקובץ (" + m + ")";
    }

    /** "חתימת" הגרסה כמו ב-ModelInstaller: הגדלים מופרדים ברווח, בסדר NAMES. */
    static String stamp(long[] sizes) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < sizes.length; i++) {
            if (i > 0) sb.append(' ');
            sb.append(sizes[i]);
        }
        return sb.toString();
    }

    /** האם בתיקייה יש את כל ארבעת הקבצים, בגודל סביר. */
    static boolean complete(File dir) {
        for (int i = 0; i < NAMES.length; i++) {
            long n = new File(dir, NAMES[i]).length(); // 0 כשהקובץ חסר
            if (n < MIN[i] || n > MAX[i]) return false;
        }
        return true;
    }

    /** הגדלים של ארבעת הקבצים בתיקייה (0 לקובץ חסר). */
    static long[] sizes(File dir) {
        long[] s = new long[NAMES.length];
        for (int i = 0; i < NAMES.length; i++) s[i] = new File(dir, NAMES[i]).length();
        return s;
    }

    /** מחיקת תיקייה שטוחה (כמו תיקיית המודל) עם הקבצים שבתוכה. */
    static void delete(File dir) {
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) {
            if (f.isDirectory()) delete(f);
            else f.delete();
        }
        dir.delete();
    }

    /** שם הקובץ בלי התיקיות שלפניו (גם עם '\' של Windows). */
    static String base(String name) {
        return name.substring(Math.max(name.lastIndexOf('/'), name.lastIndexOf('\\')) + 1);
    }

    static int index(String name) {
        for (int i = 0; i < NAMES.length; i++) if (NAMES[i].equals(name)) return i;
        return -1;
    }

    private static byte[] readSmall(InputStream in, int max) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] b = new byte[4096];
        int n;
        while ((n = in.read(b)) > 0) {
            out.write(b, 0, n);
            if (out.size() > max) return null;
        }
        return out.toByteArray();
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    static String hex(byte[] b) {
        char[] d = "0123456789abcdef".toCharArray();
        char[] out = new char[b.length * 2];
        for (int i = 0; i < b.length; i++) {
            out[i * 2] = d[(b[i] >> 4) & 15];
            out[i * 2 + 1] = d[b[i] & 15];
        }
        return new String(out);
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(s);
        }
        return sb.toString();
    }

    /** סופר את הבתים הדחוסים שנקראו מה-zip (להתקדמות לפי גודל הקובץ). */
    private static final class Counting extends FilterInputStream {
        long count;

        Counting(InputStream in) {
            super(in);
        }

        @Override public int read() throws IOException {
            int b = super.read();
            if (b >= 0) count++;
            return b;
        }

        @Override public int read(byte[] b, int off, int len) throws IOException {
            int n = super.read(b, off, len);
            if (n > 0) count += n;
            return n;
        }

        @Override public long skip(long n) throws IOException {
            long s = super.skip(n);
            if (s > 0) count += s;
            return s;
        }
    }
}
