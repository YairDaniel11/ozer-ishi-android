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

    private static File write(File f, byte[] b) throws Exception {
        java.io.FileOutputStream o = new java.io.FileOutputStream(f);
        o.write(b);
        o.close();
        return f;
    }

    private static byte[] sqlite(int pages) {
        byte[] b = new byte[4096 * pages];
        System.arraycopy("SQLite format 3".getBytes(), 0, b, 0, 15);
        b[16] = 0x10;
        b[31] = (byte) pages;
        b[27] = b[95] = 7;
        return b;
    }

    private static byte[] zst(int size) {
        byte[] b = new byte[40];
        int[] h = {0x28, 0xb5, 0x2f, 0xfd, 0x80, 0x58, size & 255, size >> 8 & 255, size >> 16 & 255, 0};
        for (int i = 0; i < h.length; i++) b[i] = (byte) h[i];
        return b;
    }

    /** 27.12.2026: אחרי החילוץ שואלים אם למחוק את המקוריים - רק כשהקובץ הפתוח שלם. */
    @Test public void unpackedOriginals() throws Exception {
        File dir = java.nio.file.Files.createTempDirectory("zst").toFile(), other = new File(dir, "אחר");
        assertTrue(other.mkdir());
        File z = write(new File(dir, "seforim-pack-1.db.zst"), zst(4096 * 20));
        assertEquals(4096 * 20, SeforimFiles.zstSize(z));
        SeforimFiles.Kinder pack = new SeforimFiles.Kinder() {
            @Override public int kind(File f) { return SeforimFiles.PACK; }
        };
        SeforimFiles.Found f = SeforimFiles.classify(java.util.Arrays.asList(z), pack);
        assertEquals(1, f.zst.size());
        assertEquals(0, f.done.size());
        File db = write(new File(dir, "seforim-pack-1.db"), sqlite(20));
        f = SeforimFiles.classify(java.util.Arrays.asList(z, db), pack);
        assertEquals(0, f.zst.size());
        assertEquals(1, f.done.size());
        assertEquals(1, SeforimFiles.Found.parse(f.format()).done.size());
        assertTrue(SeforimFiles.whole(z, db));
        assertFalse(SeforimFiles.whole(z, write(db, sqlite(19)))); // גודל אחר מזה שבקובץ הדחוס
        assertFalse(SeforimFiles.whole(z, write(db, java.util.Arrays.copyOf(sqlite(20), 4096 * 12)))); // נקטע
        assertFalse(SeforimFiles.whole(z, write(db, new byte[4096 * 20]))); // לא מאגר
        // בכרטיס שאי אפשר לכתוב בו: הקובץ נפתח לתיקייה אחרת
        assertTrue(db.delete());
        File far = write(new File(other, "seforim-pack-1.db"), sqlite(20));
        assertTrue(far.setLastModified(z.lastModified() + 5000));
        assertEquals(far, SeforimFiles.opened(z, java.util.Arrays.asList(far)));
        assertTrue(far.setLastModified(z.lastModified() - 50000)); // ישן מהקובץ הדחוס: עוד לא נפתח
        assertEquals(null, SeforimFiles.opened(z, java.util.Arrays.asList(far)));
        assertEquals("קובץ אחד, 0 MB. לחיצה לפתיחה", SettingsActivity.zstText(java.util.Arrays.asList(z), new java.util.ArrayList<File>()));
        assertTrue(SettingsActivity.zstText(new java.util.ArrayList<File>(), java.util.Arrays.asList(z)).startsWith("הכול כבר נפתח"));
        assertEquals("אין", SettingsActivity.zstText(new java.util.ArrayList<File>(), new java.util.ArrayList<File>()));
        assertTrue(Seforim.deleteOriginals(java.util.Arrays.asList(z)).startsWith("נמחק קובץ אחד"));
        assertFalse(z.exists());
        for (String t : new String[]{"מחק את קבצי הספרים הדחוסים", "תמחק את הקבצים המקוריים", "מחק את הקבצים הדחוסים"}) assertTrue(t, t.matches(AssistantTools.DELETE_ORIGINALS_RX));
        for (String t : new String[]{"מחק את הקבצים", "מחק את קבצי הספרים", "מחק את התזכורות"}) assertFalse(t, t.matches(AssistantTools.DELETE_ORIGINALS_RX));
    }

    /** האחוזים לפי מה שנקרא, ולא לפי מספר הקבצים ("כל הזמן כתוב 33%"); ביטול עוצר. */
    @Test public void unpackProgress() throws Exception {
        final java.util.List<Integer> seen = new java.util.ArrayList<>();
        java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
        Seforim.Meter m = new Seforim.Meter(new java.io.ByteArrayInputStream(new byte[1000]), 1000, 2000, new Updater.Progress() {
            @Override public void onProgress(int pct) { seen.add(pct); }
        }, stop);
        byte[] b = new byte[250];
        assertEquals(250, m.read(b));
        assertEquals(250, m.read(b));
        assertEquals(java.util.Arrays.asList(62, 75), seen);
        stop.set(true);
        try {
            m.read(b);
            org.junit.Assert.fail();
        } catch (java.io.IOException e) {
            assertEquals("הפתיחה בוטלה", e.getMessage());
        }
    }

    @Test public void placeNames() {
        java.util.List<File> roots = java.util.Arrays.asList(new File("/storage/emulated/0"), new File("/storage/ABCD-1234"));
        java.util.List<String> names = java.util.Arrays.asList("זיכרון הטלפון", "כרטיס זיכרון");
        assertEquals("זיכרון הטלפון", Files.place("/storage/emulated/0", roots, names));
        assertEquals("זיכרון הטלפון › Ozer › ספרים", Files.place("/storage/emulated/0/Ozer/ספרים", roots, names));
        assertEquals("כרטיס זיכרון › a.db", Files.place("/storage/ABCD-1234/a.db", roots, names));
        assertEquals("/data/x", Files.place("/data/x", roots, names));
    }

    /** "796 ספרים" שרובם פירוש אחד שנספר על כל חומש ונביא לבד. */
    @Test public void bookCount() {
        java.util.List<SeforimRef.Book> l = new java.util.ArrayList<>();
        for (String t : new String[]{"בראשית", "שמות", "רש\"י על בראשית", "רש\"י על שמות", "רמב\"ן על שמות", "משנה תורה, הלכות שבת", "משנה תורה, הלכות עירובין"}) l.add(new SeforimRef.Book(l.size(), t, SeforimRef.norm(t)));
        assertEquals("5 ספרים, ב-7 חלקים", SeforimCat.amount(l));
        assertEquals("2 ספרים", SeforimCat.amount(l.subList(0, 2)));
        assertEquals("ספר אחד, ב-2 חלקים", SeforimCat.amount(l.subList(2, 4)));
        assertEquals("ספר אחד", SeforimCat.amount(l.subList(0, 1)));
    }
}
