package il.ozerishi;

import android.content.Context;
import android.content.res.AssetFileDescriptor;
import android.content.res.AssetManager;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * מודל ההכתבה ארוז ב-assets/asr של ה-APK. בהפעלה הראשונה
 * הקבצים מחולצים לתיקייה הפרטית files/asr, כי ONNX Runtime טוען מודל מנתיב קובץ.
 * חילוץ מחדש רק אם המודל הארוז השתנה.
 */
final class ModelInstaller {
    private ModelInstaller() {}

    static final String[] FILES = {"encoder.int8.onnx", "decoder.int8.onnx", "joiner.int8.onnx", "tokens.txt"};

    interface Progress {
        void onProgress(int percent);
    }

    static File dir(Context c) {
        return new File(c.getFilesDir(), "asr");
    }

    /** מיקום שלושת קובצי המודל בתוך ה-APK (הם לא דחוסים), לטעינה ישירה בלי חילוץ. */
    static final class Packed {
        final String apk;
        final long[] off = new long[3], len = new long[3];

        Packed(String apk) {
            this.apk = apk;
        }
    }

    /** null אם אי אפשר (קובץ דחוס או חסר) - ואז מחלצים כמו פעם. */
    static Packed packed(Context c) {
        try {
            Packed p = new Packed(c.getApplicationInfo().sourceDir);
            for (int i = 0; i < 3; i++) {
                AssetFileDescriptor fd = c.getAssets().openFd("asr/" + FILES[i]);
                p.off[i] = fd.getStartOffset();
                p.len[i] = fd.getLength();
                fd.close();
                if (p.len[i] <= 0) return null;
            }
            return p;
        } catch (Throwable t) {
            return null;
        }
    }

    /** בטעינה הישירה צריך רק את tokens.txt (קטן) בתיקייה הפרטית. */
    static void installTokens(Context c) throws IOException {
        File d = dir(c);
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("לא ניתן ליצור את " + d);
        File dst = new File(d, "tokens.txt");
        long want;
        try {
            AssetFileDescriptor fd = c.getAssets().openFd("asr/tokens.txt");
            want = fd.getLength();
            fd.close();
        } catch (IOException e) {
            throw new IOException("מודל ההכתבה חסר בחבילה (asr/tokens.txt)");
        }
        if (dst.isFile() && dst.length() == want) return;
        File tmp = new File(d, "tokens.txt.tmp");
        InputStream in = c.getAssets().open("asr/tokens.txt");
        FileOutputStream out = new FileOutputStream(tmp);
        try {
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        } finally {
            out.close();
            in.close();
        }
        dst.delete();
        if (!tmp.renameTo(dst)) throw new IOException("לא ניתן לשמור את " + dst);
    }

    /** מוחק עותק מחולץ של המודל מגרסאות קודמות (כ-70MB) - אחרי שהטעינה הישירה הצליחה. */
    static void dropExtracted(Context c) {
        File d = dir(c);
        long freed = 0;
        for (int i = 0; i < 3; i++) {
            File f = new File(d, FILES[i]);
            long n = f.length();
            if (f.isFile() && f.delete()) freed += n;
        }
        new File(d, "installed").delete();
        if (freed > 0) Files.log("נמחק עותק מחולץ של המודל: " + (freed >> 20) + "MB");
    }

    /** חתימת הגרסה הארוזה: גודלי הקבצים ב-assets (לא דחוסים - ראו noCompress ב-build.gradle). */
    private static String stamp(Context c) {
        StringBuilder sb = new StringBuilder();
        for (String f : FILES) {
            try {
                sb.append(c.getAssets().openFd("asr/" + f).getLength()).append(' ');
            } catch (IOException e) {
                sb.append("? ");
            }
        }
        return sb.toString().trim();
    }

    static boolean installed(Context c) {
        File marker = new File(dir(c), "installed");
        try {
            if (!marker.isFile() || !Files.readUtf8(marker).trim().equals(stamp(c))) return false;
        } catch (IOException e) {
            return false;
        }
        for (String f : FILES) if (!new File(dir(c), f).isFile()) return false;
        return true;
    }

    /** מחלץ את הקבצים (אם צריך). זורק שגיאה עם הסבר בעברית אם נכשל. */
    static void install(Context c, Progress p) throws IOException {
        if (installed(c)) return;
        File d = dir(c);
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("לא ניתן ליצור את " + d);
        new File(d, "installed").delete();
        AssetManager am = c.getAssets();
        long total = 0;
        long[] sizes = new long[FILES.length];
        for (int i = 0; i < FILES.length; i++) {
            try {
                sizes[i] = am.openFd("asr/" + FILES[i]).getLength();
            } catch (IOException e) {
                throw new IOException("מודל ההכתבה חסר בחבילה (asr/" + FILES[i] + ")");
            }
            total += sizes[i];
        }
        long free = d.getUsableSpace();
        if (free > 0 && free < total + 8L * 1024 * 1024) {
            throw new IOException("אין מספיק מקום פנוי: צריך " + (total >> 20) + "MB, פנוי " + (free >> 20) + "MB");
        }
        byte[] buf = new byte[64 * 1024];
        long done = 0;
        int lastPct = -1;
        for (int i = 0; i < FILES.length; i++) {
            File tmp = new File(d, FILES[i] + ".tmp");
            InputStream in = am.open("asr/" + FILES[i], AssetManager.ACCESS_STREAMING);
            FileOutputStream out = new FileOutputStream(tmp);
            try {
                int n;
                while ((n = in.read(buf)) > 0) {
                    out.write(buf, 0, n);
                    done += n;
                    int pct = (int) Math.min(99, done * 100 / Math.max(1, total));
                    if (pct != lastPct && p != null) {
                        lastPct = pct;
                        p.onProgress(pct);
                    }
                }
                out.getFD().sync();
            } finally {
                out.close();
                in.close();
            }
            File dst = new File(d, FILES[i]);
            dst.delete();
            if (!tmp.renameTo(dst)) throw new IOException("לא ניתן לשמור את " + dst);
        }
        Files.writeUtf8(new File(d, "installed"), stamp(c), false);
        if (p != null) p.onProgress(100);
    }
}
