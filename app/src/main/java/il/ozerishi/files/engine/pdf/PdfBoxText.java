package il.ozerishi.files.engine.pdf;

import android.content.Context;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.io.MemoryUsageSetting;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException;
import com.tom_roush.pdfbox.text.PDFTextStripper;
import com.tom_roush.pdfbox.text.TextPosition;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import il.ozerishi.files.engine.DocText;
import il.ozerishi.files.engine.FileError;
import il.ozerishi.files.engine.Heb;
import il.ozerishi.files.engine.Job;

/**
 * הטקסט של PDF, עם PdfBox-Android (Apache 2.0). נפרד משאר המנוע: מי שלא צריך PDF משמיט את התיקייה הזאת ואת הספרייה.
 * חיבור: PdfBoxText.connect(context) פעם אחת בתחילת התהליך.
 */
public final class PdfBoxText implements DocText.PdfReader {
    private final File temp;

    private PdfBoxText(File temp) {
        this.temp = temp;
    }

    public static void connect(Context c) {
        PDFBoxResourceLoader.init(c.getApplicationContext());
        DocText.pdf = new PdfBoxText(c.getCacheDir());
    }

    @Override public String read(File f, int max, Job job) throws IOException {
        PDDocument d = null;
        try {
            // הקובץ מפוענח לקובץ זמני ולא לזיכרון, בשביל טלפון עם 512 מגה
            d = PDDocument.load(f, MemoryUsageSetting.setupTempFileOnly().setTempDir(temp));
            if (d.isEncrypted()) throw new FileError(FileError.Code.LOCKED, f);
            Lines s = new Lines();
            StringBuilder b = new StringBuilder();
            int pages = d.getNumberOfPages(), empty = 0;
            for (int i = 1; i <= pages && b.length() < max; i++) {
                job.check();
                s.setStartPage(i);
                s.setEndPage(i);
                int before = b.length();
                b.append(s.getText(d));
                boolean none = true;
                for (int k = before; k < b.length() && none; k++) none = b.charAt(k) <= ' ';
                // סרוק: 12 עמודים ראשונים בלי אף אות
                if (none && ++empty >= 12 && empty == i) return "";
            }
            if (b.length() > max) b.setLength(max);
            return b.toString();
        } catch (InvalidPasswordException e) {
            throw new FileError(FileError.Code.LOCKED, f, e);
        } catch (NoClassDefFoundError e) {
            // בלי ספריית ההצפנה, שהושמטה בגלל הגודל
            throw new FileError(FileError.Code.LOCKED, f, e);
        } catch (OutOfMemoryError e) {
            throw new FileError(FileError.Code.MEMORY, f, e);
        } catch (StackOverflowError e) {
            throw new FileError(FileError.Code.DAMAGED, f, e);
        } catch (RuntimeException e) {
            throw new FileError(FileError.Code.DAMAGED, f, e);
        } catch (FileError e) {
            throw e;
        } catch (IOException e) {
            throw new FileError(FileError.Code.DAMAGED, f, e);
        } finally {
            if (d != null) {
                try {
                    d.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * PdfBox בונה שורה בהנחה שהיא משמאל לימין, ובעברית המספרים והמילים יוצאים לא במקומם. כאן כל שורה נבנית
     * לפי מקום האותיות בדף, משמאל לימין, ואז נהפכת כולה חוץ ממספרים ומאנגלית.
     */
    private static final class Lines extends PDFTextStripper {
        private final List<TextPosition> line = new ArrayList<>();

        Lines() throws IOException {
            setSuppressDuplicateOverlappingText(false);
        }

        @Override protected void writeString(String text, List<TextPosition> positions) {
            line.addAll(positions);
        }

        @Override protected void writeWordSeparator() { }

        @Override protected void writeLineSeparator() throws IOException { flushLine(); }

        @Override protected void writePageEnd() throws IOException {
            flushLine();
            super.writePageEnd();
        }

        private void flushLine() throws IOException {
            if (line.isEmpty()) return;
            // מיון יציב: אותיות באותו מקום (ניקוד) נשארות בסדר שלהן
            Collections.sort(line, (a, b) -> Float.compare(a.getXDirAdj(), b.getXDirAdj()));
            StringBuilder b = new StringBuilder();
            float end = 0;
            boolean heb = false;
            for (TextPosition p : line) {
                String u = p.getUnicode();
                if (u == null) continue;
                float x = p.getXDirAdj(), space = p.getWidthOfSpace(), size = p.getFontSizeInPt();
                if (!(space > 0 && space < size)) space = size * 0.25f;
                if (b.length() > 0 && x - end > Math.max(space * 0.4f, 0.5f) && b.charAt(b.length() - 1) != ' ') b.append(' ');
                for (int i = 0; i < u.length(); i++) {
                    char c = u.charAt(i);
                    heb |= Heb.isHebrew(c) || c >= 0xFB1D && c <= 0xFB4F;
                    b.append(c);
                }
                end = Math.max(end, x + p.getWidthDirAdj());
            }
            line.clear();
            output.write(heb ? Heb.unreverse(b.toString()) : b.toString());
            output.write('\n');
        }
    }
}
