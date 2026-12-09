package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** "תיקוני שמיעה": החלפה במילים שלמות, פקודה קולית, ייצוא/ייבוא ומיזוג (HearingFixes - בלי Context). */
public class HearingFixesTest {

    private static List<HearingFixes.Fix> fixes(String... pairs) {
        List<HearingFixes.Fix> l = new ArrayList<>();
        for (int i = 0; i + 1 < pairs.length; i += 2) l.add(new HearingFixes.Fix(pairs[i], pairs[i + 1]));
        return l;
    }

    @Test
    public void replacesWholeWordOnly() {
        List<HearingFixes.Fix> l = fixes("מרחק", "מחק");
        assertEquals("מחק תזכורת 2", HearingFixes.apply(l, "מרחק תזכורת 2"));
        assertEquals("בבקשה מחק", HearingFixes.apply(l, "בבקשה מרחק"));
        assertEquals("במרחק של קילומטר", HearingFixes.apply(l, "במרחק של קילומטר"));
        assertEquals("מה המרחק", HearingFixes.apply(l, "מה המרחק"));
        assertEquals("מרחקים", HearingFixes.apply(l, "מרחקים"));
    }

    @Test
    public void replacesPhrase() {
        List<HearingFixes.Fix> l = fixes("יום רישון", "יום ראשון");
        assertEquals("יום ראשון בבוקר", HearingFixes.apply(l, "יום  רישון בבוקר"));
        assertEquals("ביום רישון", HearingFixes.apply(l, "ביום רישון"));
    }

    @Test
    public void longestFirstAndNoChains() {
        List<HearingFixes.Fix> l = fixes("ושתיים", "בשתיים", "חמישים ושתיים", "52");
        assertEquals("52", HearingFixes.apply(l, "חמישים ושתיים"));
        assertEquals("בשתיים בצהריים", HearingFixes.apply(l, "ושתיים בצהריים"));
        // מה שהוחלף לא מוחלף שוב
        List<HearingFixes.Fix> chain = fixes("א", "ב", "ב", "ג");
        assertEquals("ב ג", HearingFixes.apply(chain, "א ב"));
    }

    @Test
    public void regexCharsAreLiteral() {
        List<HearingFixes.Fix> l = fixes("א.ב", "אב");
        assertEquals("אxב", HearingFixes.apply(l, "אxב"));
        assertEquals("אב", HearingFixes.apply(l, "א.ב"));
        List<HearingFixes.Fix> d = fixes("כסף", "$1 ש\"ח");
        assertEquals("$1 ש\"ח", HearingFixes.apply(d, "כסף"));
    }

    @Test
    public void emptyListOrTextUnchanged() {
        assertEquals("מרחק", HearingFixes.apply(new ArrayList<HearingFixes.Fix>(), "מרחק"));
        assertNull(HearingFixes.apply(fixes("א", "ב"), (String) null));
    }

    @Test
    public void voiceCommandParsed() {
        HearingFixes.Fix f = HearingFixes.parseCommand("תיקון שמיעה: מרחק זה מחק");
        assertNotNull(f);
        assertEquals("מרחק", f.heard);
        assertEquals("מחק", f.meant);
        f = HearingFixes.parseCommand("כשאתה שומע מרחק התכוונתי למחק");
        assertNotNull(f);
        assertEquals("מרחק", f.heard);
        assertEquals("מחק", f.meant);
        f = HearingFixes.parseCommand("אם אתה שומע ושתיים אני מתכוון לבשתיים");
        assertNotNull(f);
        assertEquals("ושתיים", f.heard);
        assertEquals("בשתיים", f.meant);
        f = HearingFixes.parseCommand("כשאתה שומע יום רישון תכתוב יום ראשון");
        assertNotNull(f);
        assertEquals("יום רישון", f.heard);
        assertEquals("יום ראשון", f.meant);
        assertNull(HearingFixes.parseCommand("מה השעה"));
        assertNull(HearingFixes.parseCommand("מרחק תזכורת 2"));
    }

    @Test
    public void voiceCommandItselfNotCorrected() {
        List<HearingFixes.Fix> l = fixes("מרחק", "מחק");
        String cmd = "תיקון שמיעה מרחק זה מחק";
        assertEquals(cmd, HearingFixes.apply(l, cmd));
    }

    @Test
    public void listPattern() {
        assertTrue(HearingFixes.LIST.matcher("תיקוני שמיעה").matches());
        assertTrue(HearingFixes.LIST.matcher("מה תיקוני השמיעה שלי").matches());
    }

    @Test
    public void storageRoundTrip() {
        List<HearingFixes.Fix> l = fixes("מרחק", "מחק", "יום רישון", "יום ראשון");
        List<HearingFixes.Fix> back = HearingFixes.parse(HearingFixes.format(l));
        assertEquals(2, back.size());
        assertEquals("יום רישון", back.get(1).heard);
        assertEquals("יום ראשון", back.get(1).meant);
    }

    @Test
    public void exportImportRoundTrip() {
        List<HearingFixes.Fix> l = fixes("מרחק", "מחק", "יום רישון", "יום ראשון");
        String text = HearingFixes.exportText(l);
        assertTrue(text.startsWith("#"));
        assertTrue(text.contains("מרחק => מחק\n"));
        List<HearingFixes.Fix> back = HearingFixes.parseExport(text);
        assertEquals(2, back.size());
        assertEquals("מרחק", back.get(0).heard);
        assertEquals("מחק", back.get(0).meant);
        assertEquals("יום ראשון", back.get(1).meant);
    }

    @Test
    public void importSkipsCommentsAndBadLines() {
        String text = "﻿# כותרת\r\n\r\n  מרחק=>מחק  \r\nשורה בלי חץ\r\nזהה => זהה\r\n => ריק\r\nאחד\tשניים\r\n";
        List<HearingFixes.Fix> back = HearingFixes.parseExport(text);
        assertEquals(2, back.size());
        assertEquals("מרחק", back.get(0).heard);
        assertEquals("מחק", back.get(0).meant);
        assertEquals("אחד", back.get(1).heard);
        assertEquals("שניים", back.get(1).meant);
    }

    @Test
    public void mergeSkipsDuplicates() {
        List<HearingFixes.Fix> into = fixes("מרחק", "מחק");
        int added = HearingFixes.merge(into, fixes("מרחק", "מחק", "מרחק", "מרחב", "ושתיים", "בשתיים", "ושתיים", "בשתיים"));
        assertEquals(1, added);
        assertEquals(2, into.size());
        assertEquals("מחק", into.get(0).meant);
    }

    @Test
    public void problems() {
        List<HearingFixes.Fix> l = fixes("מרחק", "מחק");
        assertNotNull(HearingFixes.problem(l, -1, "", "מחק"));
        assertNotNull(HearingFixes.problem(l, -1, "שלום", ""));
        assertNotNull(HearingFixes.problem(l, -1, "שלום", "שלום"));
        assertNotNull(HearingFixes.problem(l, -1, "מרחק", "מחקי"));
        assertNull(HearingFixes.problem(l, 0, "מרחק", "מחקי"));
        assertNull(HearingFixes.problem(l, -1, "ושתיים", "בשתיים"));
        assertNotNull(HearingFixes.problem(l, -1, "א ב ג ד ה ו ז", "א"));
    }
}
