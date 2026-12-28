package il.ozerishi;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.*;

/** רשימת הספרים לפי נושא, מפרש וספר. */
public class SeforimCatTest {
    private long id = 1;

    private SeforimRef.Book book(String title, String... path) {
        return new SeforimRef.Book(id++, title, SeforimRef.norm(title), path);
    }

    private List<SeforimRef.Book> commentaries() {
        List<SeforimRef.Book> l = new ArrayList<>();
        String[] on = {"דברים", "שמות", "בראשית", "ויקרא", "במדבר", "יהושע", "רות", "אסתר", "איוב", "משלי", "יונה", "עמוס", "הושע", "יואל", "חגי"};
        for (String a : new String[]{"רש\"י", "רמב\"ן", "אבן עזרא"}) {
            for (String b : on) l.add(book(a + " על " + b, "תנ״ך", "מפרשים ושאר הספרים"));
        }
        for (String b : new String[]{"רות", "איכה", "קהלת", "אסתר", "משלי"}) l.add(book("תרגום " + b, "תנ״ך", "מפרשים ושאר הספרים"));
        l.add(book("שפתי כהן על התורה", "תנ״ך", "מפרשים ושאר הספרים"));
        l.add(book("הכתב והקבלה", "תנ״ך", "מפרשים ושאר הספרים"));
        return l;
    }

    @Test public void onePackGroupsByAuthor() {
        List<SeforimRef.Book> all = commentaries();
        SeforimCat.Node root = SeforimCat.tree(all);
        assertEquals(1, root.kids.size());
        SeforimCat.Node t = root.kids.get(0);
        assertEquals("תנ״ך - מפרשים ושאר הספרים", t.title);
        assertEquals(all.size(), t.count());
        assertEquals(4, t.kids.size());
        assertEquals("רש\"י", t.kids.get(0).title);
        // בתוך המפרש - לפי סדר התנ"ך
        assertEquals("רש\"י על בראשית", t.kids.get(0).books.get(0).title);
        assertEquals("רש\"י על שמות", t.kids.get(0).books.get(1).title);
        assertEquals("תרגום", t.kids.get(3).title);
        assertEquals(2, t.books.size());
    }

    @Test public void byTarget() {
        SeforimCat.Node n = SeforimCat.byTarget(commentaries());
        assertEquals("בראשית", n.kids.get(0).title);
        assertEquals("שמות", n.kids.get(1).title);
        assertEquals(3, n.kids.get(1).books.size());
    }

    @Test public void topicsMerge() {
        List<SeforimRef.Book> l = commentaries();
        l.add(book("בראשית", "תנ״ך", "ספרי יסוד"));
        l.add(book("משנה ברכות", "משנה", "ספרי יסוד"));
        SeforimCat.Node root = SeforimCat.tree(l);
        assertEquals(2, root.kids.size());
        assertEquals("תנ״ך", root.kids.get(0).title);
        assertEquals(2, root.kids.get(0).kids.size());
        assertEquals("משנה - ספרי יסוד", root.kids.get(1).title);
        assertArrayEquals(new String[]{"תנ״ך", "מפרשים ושאר הספרים"}, Seforim.packPath("תנ״ך - מפרשים ושאר הספרים", "x"));
        assertArrayEquals(new String[]{"x.db"}, Seforim.packPath(null, "x.db"));
    }

    @Test public void missingBase() {
        List<SeforimRef.Book> l = commentaries();
        l.add(book("משנה ברכות", "משנה"));
        Map<String, List<SeforimRef.Book>> by = new HashMap<>();
        for (SeforimRef.Book b : l) {
            List<SeforimRef.Book> x = new ArrayList<>();
            x.add(b);
            by.put(b.norm, x);
        }
        assertArrayEquals(new String[]{"שמות", "יג"}, SeforimCat.missingBase("שמות יג", by));
        assertArrayEquals(new String[]{"ברכות", "ב א"}, SeforimCat.missingBase("מסכת ברכות ב א", by));
        assertNull(SeforimCat.missingBase("משנה ברכות א", by)); // קיים
        assertNull(SeforimCat.missingBase("רש\"י על שמות יג", by));
        assertEquals("רש\"י על שמות", SeforimCat.on("שמות", l).get(0).title);
        assertEquals("משנה ברכות", SeforimCat.on("ברכות", l).get(0).title);
    }
}
