package il.ozerishi;

import org.junit.Test;

import java.util.Arrays;

import static org.junit.Assert.*;

public class FileFinderTest {
    private static FileFinder.Req p(String t) {
        return FileFinder.parse(t);
    }

    @Test
    public void parsesName() {
        FileFinder.Req r = p("חפש קובץ חוזה שכירות");
        assertEquals(Arrays.asList("חוזה", "שכירות"), r.words);
        assertTrue(r.exts.isEmpty());
        assertFalse(r.open);
        assertTrue(p("פתח את הקובץ בשם תהילים").open);
        assertEquals(Arrays.asList("תהילים"), p("פתח את הקובץ בשם תהילים").words);
        assertEquals(Arrays.asList("מכתב"), p("איפה נמצא הקובץ מכתב").words);
    }

    @Test
    public void parsesType() {
        FileFinder.Req r = p("חפש קבצי pdf");
        assertTrue(r.words.isEmpty());
        assertTrue(r.exts.contains("pdf"));
        r = p("פתח את המסמך וורד חשבונית");
        assertTrue(r.exts.contains("docx"));
        assertEquals(Arrays.asList("חשבונית"), r.words);
        r = p("חפש קובץ דוח נקודה xlsx");
        assertEquals(Arrays.asList("דוח"), r.words);
        assertTrue(r.exts.contains("xlsx"));
    }

    @Test
    public void notFileRequests() {
        assertNull(p("פתח קבצים"));
        assertNull(p("פתח את הקבצים שלי"));
        assertNull(p("מה השעה"));
        assertNull(p("פתח את המצלמה"));
        FileFinder.Req r = p("חפש קובץ");
        assertTrue(r.words.isEmpty() && r.exts.isEmpty());
    }

    @Test
    public void matching() {
        FileFinder.Req r = p("חפש קובץ חוזה שכירות");
        assertTrue(FileFinder.matches("חוזה_שכירות_2026.pdf", r) > 0);
        assertTrue(FileFinder.matches("חוזה שכירות.docx", r) > FileFinder.matches("חוזה_שכירות_2026.pdf", r));
        assertEquals(0, FileFinder.matches("חוזה עבודה.pdf", r));
        r = p("חפש קובץ החוזה");
        assertTrue(FileFinder.matches("חוזה.pdf", r) > 0);
        r = p("חפש קבצי pdf");
        assertTrue(FileFinder.matches("a.PDF", r) > 0);
        assertEquals(0, FileFinder.matches("a.txt", r));
        r = p("חפש קובץ Invoice");
        assertTrue(FileFinder.matches("invoice-march.pdf", r) > 0);
    }

    @Test
    public void ext() {
        assertEquals("pdf", FileFinder.extOf("a.b.PDF"));
        assertEquals("", FileFinder.extOf(".hidden"));
        assertEquals("", FileFinder.extOf("noext"));
    }
}
