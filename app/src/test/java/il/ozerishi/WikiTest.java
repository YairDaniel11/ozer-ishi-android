package il.ozerishi;

import static org.junit.Assert.assertEquals;

import java.util.List;

import org.junit.Test;

/** חילוץ טקסט מ-HTML של ZIM: פסקאות רגילות, ובמילון (ויקימילון) - ההגדרות מהרשימה הממוספרת. */
public class WikiTest {

    @Test
    public void dictionaryDefinitionFromList() {
        // כמו הערך "מים אחרונים" בויקימילון: אין <p>, ההגדרה ב-<ol><li>
        String html = "<h2>מַיִם אַחֲרוֹנִים</h2><table><tr><td>ניתוח דקדוקי</td></tr></table>"
                + "<ol><li>מנהג יהודי בו <span class=\"new\">נוטלים את הידיים</span> לאחר ה<a href=\"x\">סעודה</a> ולפני ברכת המזון.</li></ol>"
                + "<ul><li><a href=\"y\">מים ראשונים</a></li></ul>";
        List<String> p = Wiki.paragraphs(html);
        assertEquals(1, p.size());
        assertEquals("מנהג יהודי בו נוטלים את הידיים לאחר הסעודה ולפני ברכת המזון.", p.get(0));
    }

    @Test
    public void severalMeaningsNumberedWithoutExamples() {
        String html = "<ol><li>מכשיר הקולט שידורים.<dl><dd>דוגמה: שמעתי ברדיו.</dd></dl></li>\n<li>טכנולוגיה להעברת אותות.</li></ol>";
        List<String> p = Wiki.paragraphs(html);
        assertEquals(2, p.size());
        assertEquals("1. מכשיר הקולט שידורים.", p.get(0));
        assertEquals("2. טכנולוגיה להעברת אותות.", p.get(1));
    }

    @Test
    public void paragraphsWinOverLists() {
        String html = "<p>זו פסקה ראשונה ארוכה מספיק כדי להיכלל בתוצאה.</p><ol><li>פריט</li></ol>";
        List<String> p = Wiki.paragraphs(html);
        assertEquals(1, p.size());
        assertEquals("זו פסקה ראשונה ארוכה מספיק כדי להיכלל בתוצאה.", p.get(0));
    }

    @Test
    public void categoryNoteIsNotTheDefinition() {
        // כמו "מים" בוויקימילון: הפסקה היחידה היא הערה על הקטגוריה, וההגדרה ברשימה
        String html = "<p>הקטגוריה \"מים\" בוויקימילון כוללת עוד ערכים רבים.</p><ol><li>נוזל שקוף בלי טעם וריח.</li></ol>";
        List<String> p = Wiki.paragraphs(html);
        assertEquals(1, p.size());
        assertEquals("נוזל שקוף בלי טעם וריח.", p.get(0));
    }

    /** מילון כלי קודש בגרסה החדשה: בלי פסקאות ובלי רשימה ממוספרת. */
    @Test public void kleiKodeshDictionary() {
        String one = "<body><h1>ריספק</h1><div class='sense'><span>מרכבה</span><div class='src'>מקור: מילון ארמי עברי</div></div>"
                + "<h3>קישורים</h3><ul class='links'><li><span class='kind'>נרדף</span>: מרכבה</li></ul></body>";
        assertEquals("[מרכבה (מילון ארמי עברי)]", Wiki.paragraphs(one).toString());
        String two = "<div class='sense'><span>א</span></div><div class=\"sense\"><span>ב</span><div class=\"src\">מקור: מילון</div></div>";
        assertEquals("[1. א, 2. ב (מילון)]", Wiki.paragraphs(two).toString());
    }

    /** שורות ניווט של אתרי ויקי אינן תוכן. */
    @Test public void navigationIsNotText() {
        String h = "<p>&lt; הקודם · הבא &gt;מעבר לתחתית הדף ועוד קצת</p><p>וישא איוב את קולו ויאמר אל רעיו הבאים אליו</p>";
        assertEquals("[וישא איוב את קולו ויאמר אל רעיו הבאים אליו]", Wiki.paragraphs(h).toString());
    }
}
