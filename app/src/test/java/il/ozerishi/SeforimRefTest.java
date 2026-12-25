package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SeforimRefTest {
    @Test public void normAndClean() {
        assertEquals("בראשית ברא אלהים", SeforimRef.norm("<b>בְּרֵאשִׁ֖ית</b> בָּרָ֣א אֱלֹהִ֑ים"));
        assertEquals("דף ב עא", SeforimRef.norm("דף ב׳ ע\"א"));
        assertEquals("שולחן ערוך אורח חיים", SeforimRef.norm("שולחן ערוך, אורח חיים"));
        assertEquals("a b", SeforimRef.clean("a&nbsp;<br/>b"));
        assertEquals("יהוה אלהינו", SeforimRef.clean("יהוה&thinsp;אלהינו"));
    }

    @Test public void numbers() {
        assertEquals(2, SeforimRef.num("ב"));
        assertEquals(123, SeforimRef.num("קכג"));
        assertEquals(15, SeforimRef.num("טו"));
        assertEquals(16, SeforimRef.num("טז"));
        assertEquals(1, SeforimRef.num("ראשון"));
        assertEquals(3, SeforimRef.num("שלוש"));
        assertEquals(12, SeforimRef.num("12"));
        assertEquals(-1, SeforimRef.num("עם"));
        assertEquals(-1, SeforimRef.num("אב"));
        assertEquals(-1, SeforimRef.num("מאימתי"));
    }

    private static List<SeforimRef.Entry> bavli() {
        List<SeforimRef.Entry> e = new ArrayList<>();
        e.add(new SeforimRef.Entry(0, -1, 2, "פרק ראשון - מאימתי", 0));
        e.add(new SeforimRef.Entry(1, 0, 3, "דף ב.", 1));
        e.add(new SeforimRef.Entry(2, 0, 3, "דף ב:", 10));
        e.add(new SeforimRef.Entry(3, 0, 3, "דף ג.", 20));
        e.add(new SeforimRef.Entry(4, -1, 2, "פרק שני - היה קורא", 30));
        e.add(new SeforimRef.Entry(5, 4, 3, "דף יא.", 31));
        e.add(new SeforimRef.Entry(6, 4, 3, "דף יא:", 40));
        return e;
    }

    @Test public void talmud() {
        List<SeforimRef.Entry> e = bavli();
        assertEquals(1, SeforimRef.match(e, "ב א"));
        assertEquals(2, SeforimRef.match(e, "דף ב עמוד ב"));
        assertEquals(2, SeforimRef.match(e, "דף ב ע\"ב"));
        assertEquals(1, SeforimRef.match(e, "דף ב"));
        assertEquals(5, SeforimRef.match(e, "יא"));
        assertEquals(6, SeforimRef.match(e, "דף יא עמוד ב"));
        assertEquals(4, SeforimRef.match(e, "פרק שני"));
        assertEquals(-1, SeforimRef.match(e, "דף צ"));
        assertEquals(10, SeforimRef.sectionEnd(e, 1));
        assertEquals(30, SeforimRef.sectionEnd(e, 3));
        assertEquals(-1, SeforimRef.sectionEnd(e, 6));
    }

    @Test public void chapters() {
        List<SeforimRef.Entry> e = new ArrayList<>();
        e.add(new SeforimRef.Entry(0, -1, 2, "פרק א", 0));
        e.add(new SeforimRef.Entry(1, 0, 3, "הלכה א", 1));
        e.add(new SeforimRef.Entry(2, 0, 3, "הלכה ב", 2));
        e.add(new SeforimRef.Entry(3, -1, 2, "פרק ב", 3));
        e.add(new SeforimRef.Entry(4, 3, 3, "הלכה א", 4));
        e.add(new SeforimRef.Entry(5, 3, 3, "הלכה ב", 5));
        assertEquals(2, SeforimRef.match(e, "פרק א הלכה ב"));
        assertEquals(5, SeforimRef.match(e, "פרק ב הלכה ב"));
        assertEquals(5, SeforimRef.match(e, "ב ב"));
        assertEquals(3, SeforimRef.match(e, "פרק ב"));
        assertEquals(119, SeforimRef.lineRef("שורה 120"));
        assertEquals(-1, SeforimRef.lineRef("פרק ב"));
    }

    @Test public void books() {
        List<SeforimRef.Book> all = new ArrayList<>();
        all.add(new SeforimRef.Book(1, "ברכות", "ברכות"));
        all.add(new SeforimRef.Book(2, "משנה ברכות", "משנה ברכות"));
        all.add(new SeforimRef.Book(3, "משנה תורה, הלכות שבת", "משנה תורה הלכות שבת"));
        all.add(new SeforimRef.Book(4, "שולחן ערוך, אורח חיים", "שולחן ערוך אורח חיים"));
        Map<String, List<SeforimRef.Book>> by = new HashMap<>();
        for (SeforimRef.Book b : all) {
            if (!by.containsKey(b.norm)) by.put(b.norm, new ArrayList<SeforimRef.Book>());
            by.get(b.norm).add(b);
        }
        SeforimRef.Found f = SeforimRef.findBook("מסכת ברכות דף ב", by, all, true);
        assertEquals(1, f.book.id);
        assertEquals("דף ב", f.rest);
        assertEquals(2, SeforimRef.findBook("משנה ברכות פרק א", by, all, true).book.id);
        f = SeforimRef.findBook("הלכות שבת פרק א", by, all, true);
        assertEquals(3, f.book.id);
        assertEquals("פרק א", f.rest);
        assertEquals(4, SeforimRef.findBook("שולחן ערוך אורח חיים סימן א", by, all, true).book.id);
        assertNull(SeforimRef.findBook("וואטסאפ", by, all, true));
        assertNull(SeforimRef.findBook("הלכות שבת פרק א", by, all, false));
        assertEquals(1, SeforimRef.findBook("ברכות ב א", by, all, false).book.id);
    }

    @Test public void search() {
        assertEquals("\"שמע ישראל\"", SeforimRef.ftsQuery("שְׁמַע יִשְׂרָאֵל", true));
        assertEquals("שמע ישראל", SeforimRef.ftsQuery("שמע ישראל", false));
        assertNull(SeforimRef.ftsQuery("!!", true));
        String s = SeforimRef.snippet("אאא בבב גגג דדד שמע ישראל ה' אלהינו ה' אחד וכו", "ישראל", 20);
        assertEquals(true, s.contains("ישראל"));
    }

    private static List<SeforimRef.Entry> rashi() {
        List<SeforimRef.Entry> l = new ArrayList<>();
        l.add(new SeforimRef.Entry(0, -1, 0, "רש\"י על שמות", 0));
        int line = 2;
        for (String ch : new String[]{"א", "ב", "יג"}) {
            int c = l.size();
            l.add(new SeforimRef.Entry(c, 0, 1, "פרק " + ch, line++));
            for (String v : new String[]{"ב", "יג", "יח"}) {
                l.add(new SeforimRef.Entry(l.size(), c, 2, "פסוק " + v, line));
                line += 3;
            }
        }
        return l;
    }

    /** "רש"י על שמות יג": פרק יג, ולא פסוק יג של פרק א. */
    @Test public void chapterBeforeVerse() {
        List<SeforimRef.Entry> l = rashi();
        assertEquals("פרק יג", SeforimRef.pathOf(l, SeforimRef.match(l, "יג")));
        assertEquals("פרק יג · פסוק ב", SeforimRef.pathOf(l, SeforimRef.match(l, "יג ב")));
        assertEquals("פרק א · פסוק יג", SeforimRef.pathOf(l, SeforimRef.match(l, "פסוק יג")));
    }

    @Test public void browsing() {
        List<SeforimRef.Entry> l = rashi();
        assertEquals(3, SeforimRef.children(l, -1).size()); // מדלגים על השורש (שם הספר)
        assertEquals(3, SeforimRef.children(l, 1).size());
        assertEquals("פרק א · פסוק יג", SeforimRef.whereAt(l, 7));
        assertEquals("", SeforimRef.whereAt(l, 1));
        assertEquals(l.get(5).line, SeforimRef.readEnd(l, 7)); // פסוק קצר - עד סוף הפרק
        assertEquals(-1, SeforimRef.readEnd(l, l.get(l.size() - 1).line));
    }

    @Test public void snippetAroundTheWords() {
        String t = "ורצו בבשר מן השמים ובגדר דג אך זה לא דזה מזוהם גדול יותר מדגים ועוד דברים רבים שנאמרו כאן וצריך מים אחרונים לדברי הכל";
        String s = SeforimRef.snippet(t, "מים אחרונים", 50);
        assertTrue(s, s.contains("מים אחרונים"));
        assertTrue(SeforimRef.snippet(t.replace("מים אחרונים", "ומים האחרונים"), "מים אחרונים", 50).contains("ומים האחרונים"));
    }

    @Test public void looseForms() {
        assertEquals("אחרונים", SeforimRef.forms("אחרונים").get(0));
        assertTrue(SeforimRef.forms("אחרונים").contains("האחרונים"));
        assertTrue(SeforimRef.forms("בתפילה").contains("תפילה"));
        assertFalse(SeforimRef.forms("לך").contains("ך"));
        assertTrue(SeforimRef.ftsForms("מים אחרונים").contains("מים OR ומים"));
        assertTrue(SeforimRef.ftsForms("מים אחרונים").contains(" אחרונים OR "));
    }

    @Test public void verseInsideChapter() {
        assertEquals(4, SeforimRef.verse("(ד) וַיֹּ֤אמֶר"));
        assertEquals(15, SeforimRef.verse("<b>(טו)</b> ויאמר"));
        assertEquals(-1, SeforimRef.verse("<h2>פרק טז</h2>"));
        assertEquals("ד", SeforimRef.letters(4));
        assertEquals("טו", SeforimRef.letters(15));
        assertEquals("קטז", SeforimRef.letters(116));
        assertEquals("קכג", SeforimRef.letters(123));
        for (int n = 1; n < 177; n++) assertEquals(n, SeforimRef.num(SeforimRef.letters(n)));
    }

    /** 25.12.2026: "רש"י על חומש בראשית" נפתח ברש"י על נחמיה, ו"קח את רש"י בראשית" לא הובן. */
    @Test public void commentaryOnTheRightBook() {
        List<SeforimRef.Book> all = new ArrayList<>();
        String[] titles = {"רש\"י על נחמיה", "רש\"י על בראשית", "רש\"י על שמות", "שמות"};
        Map<String, List<SeforimRef.Book>> by = new HashMap<>();
        for (int i = 0; i < titles.length; i++) {
            SeforimRef.Book b = new SeforimRef.Book(i, titles[i], SeforimRef.norm(titles[i]));
            all.add(b);
            by.put(b.norm, new ArrayList<>(java.util.Collections.singletonList(b)));
        }
        assertEquals(1, SeforimRef.findBook("רש\"י על חומש בראשית", by, all, true).book.id);
        assertEquals(1, SeforimRef.findBook("רש\"י על ספר בראשית פרק ב", by, all, false).book.id);
        assertEquals("יג", SeforimRef.findBook("חומש שמות יג", by, all, false).rest);
        assertNull(SeforimRef.findBook("רש\"י על ויקרא", by, all, true)); // אין כזה בטלפון: לא ספר אחר
        String[][] l = {{"קח את רש\"י בראשית", "פתח רש\"י על בראשית"}, {"רשי אל בראשית", "פתח רשי על בראשית"}, {"פתח את רש\"י על חומש בראשית", "פתח רש\"י על בראשית"},
                {"תביא לי את רמב\"ן על שמות יג", "פתח רמב\"ן על שמות יג"}, {"רש\"י לשמות יג", "פתח רש\"י על שמות יג"}, {"אור החיים על ספר ויקרא", "פתח אור החיים על ויקרא"}};
        for (String[] x : l) assertEquals(x[1], SeforimApp.commentary(x[0]));
        for (String x : new String[]{"קח את זה", "תביא לי תרגום של שלום", "פתח את בראשית", "תרגום לאנגלית", "קח אותי לברכות", "רש\"י"}) assertNull(x, SeforimApp.commentary(x));
        assertEquals("תנ״ך - ספרי יסוד", SeforimCat.packOf("שמות"));
        assertEquals("תלמוד בבלי - ספרי יסוד", SeforimCat.packOf("ברכות"));
        assertEquals("משנה - ספרי יסוד", SeforimCat.packOf("משנה ברכות"));
    }
}
