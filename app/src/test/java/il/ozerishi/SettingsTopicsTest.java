package il.ozerishi;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class SettingsTopicsTest {
    @Test public void nineTopicsNineDigits() {
        assertEquals(9, SettingsTopics.NAMES.length);
        assertEquals(9, SettingsTopics.HINTS.length);
        assertEquals(-1, SettingsTopics.ofKey(7)); // 0
        assertEquals(SettingsTopics.DICTATION, SettingsTopics.ofKey(8)); // 1
        assertEquals(SettingsTopics.HELP, SettingsTopics.ofKey(16)); // 9
        assertEquals(-1, SettingsTopics.ofKey(17)); // ✱
        assertEquals("הגדרות > שיחה וגיבוי", SettingsTopics.path(SettingsTopics.CHAT));
    }

    /** כל תשובה או הסבר שאומרים "הגדרות > ..." מפנים לנושא שקיים בתפריט. */
    @Test public void everyPathInTextsNamesARealTopic() throws Exception {
        File dir = new File("src/main/java/il/ozerishi");
        Pattern p = Pattern.compile("הגדרות > ([^\"\\\\.>,()\\n]+)");
        int n = 0;
        StringBuilder bad = new StringBuilder();
        for (File f : dir.listFiles()) {
            if (!f.isFile()) continue;
            String s = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            Matcher m = p.matcher(s);
            while (m.find()) {
                String t = m.group(1).trim();
                if (t.startsWith("אפליקציות") || t.startsWith("שפה") || t.startsWith("נגישות") || t.startsWith("\"")) continue; // הגדרות הטלפון עצמו
                n++;
                boolean ok = false;
                for (String name : SettingsTopics.NAMES) if (t.startsWith(name)) ok = true;
                if (!ok) bad.append(f.getName()).append(": ").append(t).append('\n');
            }
        }
        assertEquals("", bad.toString());
        assertTrue("נמצאו רק " + n, n > 25);
    }

    /** הרישיון של אוצריא מחייב קרדיט בנוסח הזה. */
    @Test public void otzariaCreditInItsExactWords() {
        assertEquals("התכנים שלפניכם נאספו, מוינו, סוננו ונערכו בעמל רב ובמסירות על ידי צוות פרויקט 'אוצריא' (otzaria.org).", SettingsActivity.OTZARIA);
        assertTrue(SettingsActivity.CREDITS.contains(SettingsActivity.OTZARIA));
    }
}
