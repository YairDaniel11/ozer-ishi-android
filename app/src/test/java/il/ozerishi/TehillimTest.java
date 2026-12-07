package il.ozerishi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** חלוקת תהילים לחודש ולשבוע (המנהג המקובל), וגימטריה. */
public class TehillimTest {

    @Test
    public void byMonth() {
        assertEquals("פרקים א' - ט'", Tehillim.byMonth(1, 30));
        assertEquals("פרקים י' - י\"ז", Tehillim.byMonth(2, 30));
        assertEquals("פרקים ע\"ז - ע\"ח", Tehillim.byMonth(15, 30));
        assertEquals("פרק קי\"ט, פסוקים א-צו", Tehillim.byMonth(25, 30));
        assertEquals("פרק קי\"ט, פסוקים צז-קעו", Tehillim.byMonth(26, 29));
        assertEquals("פרקים ק\"כ - קל\"ד", Tehillim.byMonth(27, 30));
        assertEquals("פרקים קמ\"ה - ק\"נ", Tehillim.byMonth(30, 30));
    }

    @Test
    public void day29() {
        // בחודש מלא: ק"מ-קמ"ד; בחודש חסר אומרים ביום כ"ט עד סוף הספר
        assertEquals("פרקים ק\"מ - קמ\"ד", Tehillim.byMonth(29, 30));
        assertEquals("פרקים ק\"מ - ק\"נ", Tehillim.byMonth(29, 29));
    }

    @Test
    public void firstChapterOfEachDay() {
        int[] first = {1, 10, 18, 23, 29, 35, 39, 44, 49, 55, 60, 66, 69, 72, 77, 79, 83, 88, 90, 97,
                104, 106, 108, 113, 119, 119, 120, 135, 140, 145};
        for (int d = 1; d <= 30; d++) assertEquals("day " + d, first[d - 1], Tehillim.firstOfMonthDay(d));
    }

    @Test
    public void byWeek() {
        assertEquals("פרקים א' - כ\"ט", Tehillim.byWeek(0));
        assertEquals("פרקים ל' - נ'", Tehillim.byWeek(1));
        assertEquals("פרקים נ\"א - ע\"ב", Tehillim.byWeek(2));
        assertEquals("פרקים ע\"ג - פ\"ט", Tehillim.byWeek(3));
        assertEquals("פרקים צ' - ק\"ו", Tehillim.byWeek(4));
        assertEquals("פרקים ק\"ז - קי\"ט", Tehillim.byWeek(5));
        assertEquals("פרקים ק\"כ - ק\"נ", Tehillim.byWeek(6));
        assertEquals(73, Tehillim.firstOfWeekDay(3));
    }

    @Test
    public void gematria() {
        assertEquals(485, Tehillim.gematria("תהלים"));
        assertEquals(376, Tehillim.gematria("שלום"));
        assertEquals(18, Tehillim.gematria("חי"));
        assertEquals(441, Tehillim.gematria("אמת"));
        assertEquals(0, Tehillim.gematria("abc"));
    }

    @Test
    public void chapters() {
        assertEquals(23, Tehillim.parseChapter("כ\"ג"));
        assertEquals(23, Tehillim.parseChapter("כג"));
        assertEquals(23, Tehillim.parseChapter("23"));
        assertEquals(150, Tehillim.parseChapter("קנ"));
        assertEquals(0, Tehillim.parseChapter("קנא"));
        assertEquals("כג", Tehillim.plain(23));
        assertEquals("קיט", Tehillim.plain(119));
        assertEquals("כ\"ג", Tehillim.name(23));
    }
}
