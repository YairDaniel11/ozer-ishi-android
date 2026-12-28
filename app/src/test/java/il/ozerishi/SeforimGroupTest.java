package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/** "איחוד תוצאות לפי ספר", והדגשת המילים שנמצאו (25.12.2026). */
public class SeforimGroupTest {
    @Test
    public void everyPlaceIsCounted() {
        SeforimGroup g = new SeforimGroup();
        assertTrue(g.isEmpty());
        for (int i = 0; i < 3000; i++) g.add(7, i * 2);
        g.add(3, 5);
        g.add(7, 9000);
        List<SeforimGroup.One> l = g.list();
        assertEquals(2, l.size());
        assertEquals("3001 מקומות", l.get(0).count());
        assertEquals(SeforimGroup.KEEP, l.get(0).kept());
        assertEquals(3998, l.get(0).line(1999));
        assertEquals("מקום אחד", l.get(1).count());
        assertEquals(5, l.get(1).line(0));
        assertEquals("2 ספרים, 3002 מקומות", g.summary());
        g.partial = true;
        assertEquals("לפחות 2 ספרים, 3002 מקומות", g.summary());
    }

    private static String marked(String s, String q, int from) {
        StringBuilder b = new StringBuilder();
        for (int[] x : Marks.spots(s, q, from)) b.append(b.length() > 0 ? "|" : "").append(s, x[0], x[1]);
        return b.toString();
    }

    @Test
    public void foundWordsAreMarked() {
        assertEquals("מים|אחרונים", marked("חולין · קה: מים אחרונים, חובה.", "מים אחרונים", 0));
        assertEquals("והמים|ומים", marked("אמר: והמים (ומים) רבים", "מים", 0)); // עם אותיות שימוש
        assertEquals("אֲחֲרוֹנִים", marked("מַיִם־אֲחֲרוֹנִים חובה", "אחרונים", 0)); // ניקוד ומקף
        assertEquals("שבת", marked("שבת · ב: יציאות השבת שתים. שבת", "שבת", 24)); // לא בשם הספר
        assertEquals("", marked("אין כאן", "דבר", 0));
    }
}
