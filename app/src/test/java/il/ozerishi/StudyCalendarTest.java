package il.ozerishi;

import org.junit.Test;

import java.util.TreeMap;

import static org.junit.Assert.*;

public class StudyCalendarTest {
    private static final long A = HebDate.fixedFromGregorian(2026, 9, 12);

    @Test
    public void amudMatchesDirshuCalendar() {
        // נקודות מהלוח של דרשו (study_calendar.json)
        assertEquals("יומא ע.", StudyCalendar.amudText(StudyCalendar.amud(A)));
        assertEquals("יומא ע:", StudyCalendar.amudText(StudyCalendar.amud(A + 1)));
        assertEquals("יומא עא.", StudyCalendar.amudText(StudyCalendar.amud(A + 2)));
        assertEquals("יומא עב.", StudyCalendar.amudText(StudyCalendar.amud(HebDate.fixedFromGregorian(2026, 9, 16))));
        assertEquals("מגילה יז:", StudyCalendar.amudText(StudyCalendar.amud(HebDate.fixedFromGregorian(2027, 9, 29))));
        assertEquals("מגילה יח.", StudyCalendar.amudText(StudyCalendar.amud(HebDate.fixedFromGregorian(2027, 9, 30))));
        assertEquals("מגילה יח:", StudyCalendar.amudText(StudyCalendar.amud(HebDate.fixedFromGregorian(2027, 10, 1))));
    }

    @Test
    public void amudRangeEdges() {
        assertEquals("יומא ב.", StudyCalendar.amudText(StudyCalendar.amud(A - 136)));
        assertNull(StudyCalendar.amud(A - 137));
        // יומא פח. ואחריו סוכה ב.
        long yomaEnd = A + (88 - 70) * 2;
        assertEquals("יומא פח.", StudyCalendar.amudText(StudyCalendar.amud(yomaEnd)));
        assertEquals("סוכה ב.", StudyCalendar.amudText(StudyCalendar.amud(yomaEnd + 1)));
        assertEquals("חגיגה כז.", StudyCalendar.amudText(StudyCalendar.amud(A + 517)));
        assertNull(StudyCalendar.amud(A + 518));
    }

    @Test
    public void dafYomiMatchesCalendarToo() {
        assertEquals("חולין קלה", DafYomi.text(DafYomi.of(A)).replaceAll("[\"'׳״]", ""));
        assertEquals("שבת נד", DafYomi.text(DafYomi.of(HebDate.fixedFromGregorian(2027, 10, 1))).replaceAll("[\"'׳״]", ""));
    }

    @Test
    public void spoken() {
        assertEquals("יומא דף ע עמוד א", StudyCalendar.spoken("יומא ע."));
        assertEquals("ראש השנה דף ב עמוד ב", StudyCalendar.spoken("ראש השנה ב:"));
    }

    @Test
    public void parse() {
        String json = "{\"schedule\":[{\"gregorianDate\":\"2026-09-12\",\"hebrew_date\":\"א' תשרי\",\"daf_yomi\":\"חולין קלה\","
                + "\"amud_yomi\":\"יומא ע.\",\"daf_yomi_halacha\":\"סימן תל\\\"ה\"},"
                + "{\"gregorianDate\":\"2026-09-18\",\"amud_yomi\":\"יומא עג.\",\"daf_yomi_halacha\":\"\"},{\"x\":1}]}";
        TreeMap<String, String[]> m = StudyCalendar.parse(json);
        assertEquals(2, m.size());
        assertEquals("יומא ע.", m.get("2026-09-12")[0]);
        assertEquals("סימן תל\"ה", m.get("2026-09-12")[1]);
        assertEquals("", m.get("2026-09-18")[1]);
        assertTrue(StudyCalendar.parse("not json").isEmpty());
    }
}
