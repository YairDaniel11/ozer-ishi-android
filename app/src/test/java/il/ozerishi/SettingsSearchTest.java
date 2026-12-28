package il.ozerishi;

import org.junit.Test;

import static org.junit.Assert.*;

/** 18.12.2026: חיפוש "לוג" בהגדרות לא מצא את שליחת היומן. */
public class SettingsSearchTest {
    @Test public void logRowFoundByCommonWords() {
        String a = SettingsActivity.searchAlias("שליחת יומן תקלות");
        assertTrue(a.contains("לוג"));
        assertTrue(a.contains("log"));
        assertTrue(SettingsActivity.searchAlias("היסטוריית בקשות").contains("היסטוריה"));
        assertEquals("", SettingsActivity.searchAlias("איש קשר לחירום"));
        assertEquals("", SettingsActivity.searchAlias(null));
    }
}
