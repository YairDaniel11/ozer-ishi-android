package il.ozerishi;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** 21.12.2026: חלקי המאגר (חבילות לפי קטגוריה) בתיקייה אחרת או בשם אחר לא נמצאו. */
public class SeforimFilesTest {
    private static File make(File dir, String name, int kb) throws IOException {
        File f = new File(dir, name);
        f.getParentFile().mkdirs();
        FileOutputStream o = new FileOutputStream(f);
        o.write(new byte[kb * 1024]);
        o.close();
        return f;
    }

    @Test public void byName() {
        assertEquals(SeforimFiles.FULL, SeforimFiles.byName("seforim.db"));
        assertEquals(SeforimFiles.PACK, SeforimFiles.byName("seforim-pack-5.db"));
        assertEquals(SeforimFiles.PACK, SeforimFiles.byName("seforim-pack-12-b.db"));
        assertEquals(SeforimFiles.INDEX, SeforimFiles.byName("seforim-index-5.db"));
        assertEquals(SeforimFiles.UNKNOWN, SeforimFiles.byName("תנך.db"));
        assertEquals(SeforimFiles.NONE, SeforimFiles.byName("notes.txt"));
        assertTrue(SeforimFiles.isZst("seforim-pack-5.db.zst"));
        assertEquals("seforim-pack-5.db", SeforimFiles.unzstName("seforim-pack-5.db.zst"));
    }

    @Test public void findsPartsAnywhere() throws IOException {
        File root = File.createTempFile("sforim", "");
        root.delete();
        root.mkdirs();
        try {
            make(root, "אוצריא/חלקים/seforim-pack-5.db", 100);
            make(root, "ספרים/תלמוד בבלי.db", 200);          // שם אחר - לפי התוכן
            make(root, "ספרים/הגדרות.db", 100);               // לא ספרים
            make(root, "Download/seforim-index-5.db", 80);
            make(root, "Download/seforim-pack-12.db.zst", 90); // דחוס, בלי הפתוח
            make(root, "Download/seforim-pack-5.db.zst", 90);
            make(root, "Download/seforim-pack-5.db", 90);     // הפתוח לידו - לא צריך לפתוח שוב
            make(root, "קטן/seforim-pack-1.db", 10);           // קטן מדי
            make(root, "Android/data/x/seforim-pack-9.db", 100); // Android - לא סורקים
            List<File> all = SeforimFiles.walk(Arrays.asList(root), 4);
            SeforimFiles.Found f = SeforimFiles.classify(all, new SeforimFiles.Kinder() {
                @Override public int kind(File x) {
                    return x.getName().startsWith("תלמוד") ? SeforimFiles.FULL : SeforimFiles.NONE;
                }
            });
            assertEquals(1, f.full.size());
            assertEquals("תלמוד בבלי.db", f.full.get(0).getName());
            assertEquals(2, f.packs.size());
            assertEquals(1, f.indexes.size());
            assertEquals(1, f.zst.size());
            assertEquals("seforim-pack-12.db.zst", f.zst.get(0).getName());
        } finally {
            CorpusEvalTest.deleteAll(root);
        }
    }

    @Test public void namedFullFirst() throws IOException {
        File root = File.createTempFile("sforim", "");
        root.delete();
        root.mkdirs();
        try {
            make(root, "a/seforim.db", 100);
            make(root, "b/גדול.db", 300);
            SeforimFiles.Found f = SeforimFiles.classify(SeforimFiles.walk(Arrays.asList(root), 4), new SeforimFiles.Kinder() {
                @Override public int kind(File x) { return SeforimFiles.FULL; }
            });
            assertEquals("seforim.db", f.full.get(0).getName());
            assertEquals(2, f.full.size());
        } finally {
            CorpusEvalTest.deleteAll(root);
        }
    }

    /** 22.12.2026: חבילה ששמה שונה ל-seforim.db (כדי שהעוזר ימצא אותה) נחשבה למאגר המלא, ולא נפתחה. */
    @Test public void packRenamedToFull() throws IOException {
        File root = File.createTempFile("sforim", "");
        root.delete();
        root.mkdirs();
        try {
            make(root, "a/seforim.db", 300);
            final int[] kind = {SeforimFiles.PACK};
            SeforimFiles.Kinder k = new SeforimFiles.Kinder() {
                @Override public int kind(File x) { return kind[0]; }
            };
            SeforimFiles.Found f = SeforimFiles.classify(SeforimFiles.walk(Arrays.asList(root), 4), k);
            assertEquals(0, f.full.size());
            assertEquals(1, f.packs.size());
            kind[0] = SeforimFiles.NONE; // לא נפתח לבדיקה - לפי השם
            assertEquals(1, SeforimFiles.classify(SeforimFiles.walk(Arrays.asList(root), 4), k).full.size());
        } finally {
            CorpusEvalTest.deleteAll(root);
        }
    }

    /** הרשימה נשמרת בין הפעלות, ותקפה רק כל עוד הקבצים במקומם ובאותו גודל. */
    @Test public void savedList() throws IOException {
        File root = File.createTempFile("sforim", "");
        root.delete();
        root.mkdirs();
        try {
            SeforimFiles.Found f = new SeforimFiles.Found();
            f.packs.add(make(root, "ספרים + אינדקס - אוצריא/seforim-pack-1.db", 100));
            f.zst.add(make(root, "x/seforim-pack-5.db.zst", 90));
            SeforimFiles.Found g = SeforimFiles.Found.parse(f.format());
            assertEquals(f.packs, g.packs);
            assertEquals(f.zst, g.zst);
            assertTrue(g.full.isEmpty());
            assertTrue(g.stillThere());
            make(root, "ספרים + אינדקס - אוצריא/seforim-pack-1.db", 120);
            assertFalse(g.stillThere());
            assertTrue(SeforimFiles.Found.parse("").isEmpty());
        } finally {
            CorpusEvalTest.deleteAll(root);
        }
    }
}
