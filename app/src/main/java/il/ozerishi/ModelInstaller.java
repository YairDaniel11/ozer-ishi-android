package il.ozerishi;

import android.content.Context;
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
