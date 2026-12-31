package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.List;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/** מציאת קבצים לבקשות בקול (1.7), על עץ תיקיות זמני. */
public class FileScanTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();
    private File phone, card;
    private long now;

    @Before public void tree() throws Exception {
        phone = tmp.newFolder("phone");
        card = tmp.newFolder("card");
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(2026, Calendar.DECEMBER, 31, 12, 0);
        now = c.getTimeInMillis();
        file(phone, "Download/חוזה שכירות.pdf", 300, 0);
        file(phone, "Download/report.docx", 20, 1);
        file(phone, "DCIM/Camera/a.jpg", 10, 0);
        file(phone, "DCIM/Camera/b.jpg", 11, 3);
        file(phone, "DCIM/Camera/clip.mp4", 5000, 3);
        file(phone, "Pictures/שמחות/c.jpg", 12, 40);
        file(phone, ".ozer-trash/x.jpg", 12, 0);
        file(phone, "Android/data/app/y.jpg", 12, 0);
        file(card, "מסמכים ישנים/d.txt", 13, 400);
        file(card, "שמחות/e.jpg", 14, 2);
        file(card, "קובץ בלי סיומת", 14, 2);
    }

    private void file(File root, String path, int size, int daysAgo) throws Exception {
        File f = new File(root, path);
        f.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(f)) {
            o.write(new byte[size]);
        }
        assertTrue(f.setLastModified(now - daysAgo * 86400000L));
    }

    private FileScan scan() {
        return new FileScan(Arrays.asList(phone, card), new FileScan.Shots() {
            @Override public FileScan.Shot of(File f, boolean place) {
                if (f.getName().equals("b.jpg")) return new FileScan.Shot(now - 10 * 86400000L, 31.79, 35.21); // צולמה לפני 10 ימים בירושלים
                return null;
            }
        }, 20000);
    }

    private String find(String said) {
        FileCmd c = FileCmd.parse(said, false, now);
        List<String> n = new ArrayList<>();
        for (File f : scan().find(c, false)) n.add(f.getName());
        return n.toString();
    }

    @Test public void find() {
        assertEquals("[חוזה שכירות.pdf, a.jpg]", sorted(find("אילו קבצים הגיעו היום")));
        assertEquals("[clip.mp4, חוזה שכירות.pdf, report.docx]", first3(find("מה הקבצים הכי גדולים")));
        assertEquals("[a.jpg]", find("תמונות מהיום"));
        assertEquals("[]", find("תמונות מ-28 בדצמבר")); // b צולמה ב-21, אף שהקובץ מה-28
        assertEquals("[b.jpg]", find("תמונות מ-21 בדצמבר"));
        assertEquals("[b.jpg]", find("תמונות מירושלים"));
        assertEquals("[]", find("תמונות מחיפה"));
        assertEquals("[e.jpg, c.jpg]", find("הצג תמונות של שמחות"));
        assertEquals("[e.jpg, c.jpg]", find("תמונות מתיקיית שמחות"));
    }

    private static String sorted(String s) {
        return s.equals("[a.jpg, חוזה שכירות.pdf]") ? "[חוזה שכירות.pdf, a.jpg]" : s;
    }

    private static String first3(String s) {
        String[] p = s.substring(1, s.length() - 1).split(", ");
        return "[" + p[0] + ", " + p[1] + ", " + p[2] + "]";
    }

    @Test public void folders() {
        FileScan s = scan();
        assertEquals(Arrays.asList(new File(phone, "Download")), s.folder(FileCmd.DOWNLOAD));
        assertEquals(Arrays.asList(card), s.folder(FileCmd.CARD));
        assertEquals(2, s.folder("שמחות").size());
        assertEquals(Arrays.asList(new File(card, "מסמכים ישנים")), s.folder("ישנים"));
        assertTrue(s.folder("אין כזו").isEmpty());
        List<File> l = FileScan.content(card);
        assertEquals("[מסמכים ישנים, שמחות, קובץ בלי סיומת]", Arrays.asList(l.get(0).getName(), l.get(1).getName(), l.get(2).getName()).toString());
        assertFalse(FileScan.content(phone).toString().contains(".ozer"));
    }

    @Test public void words() {
        assertEquals("3 תיקיות ו-2 קבצים", FileScan.count(3, 2));
        assertEquals("תיקייה אחת וקובץ אחד", FileScan.count(1, 1));
        assertEquals("אין קבצים", FileScan.count(0, 0));
        assertTrue(FileScan.near(31.80, 35.22, "ירושלים"));
        assertFalse(FileScan.near(31.80, 35.22, "בית שמש"));
        assertFalse(FileScan.near(48.85, 2.35, "ירושלים"));
    }

    @Test public void folderWithPlusAndAnyOrder() throws Exception {
        file(card, "ספרים + אינדקס - דוגמה/a.db", 14, 2);
        for (String q : new String[]{"ספרים פלוס אינדקס דוגמה", "ספרים + אינדקס - דוגמה", "אינדקס ספרים", "ספרים פלוס אינדקס"}) {
            List<File> l = scan().folder(q);
            assertEquals(q, 1, l.size());
            assertEquals("ספרים + אינדקס - דוגמה", l.get(0).getName());
        }
        assertTrue(scan().folder("אינדקס מוזיקה").isEmpty());
    }
}
