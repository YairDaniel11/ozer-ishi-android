package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.File;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.Assume;
import org.junit.Test;

/** גיבוי ושחזור הגדרות: JSON הלוך-חזור בכל הסוגים, החרגות, ורשומות לא מוכרות/לא תקינות (Backup - בלי Context). */
public class BackupTest {

    private static final Backup.Key[] ALL_TYPES = {
            new Backup.Key("flag", Backup.T_BOOL),
            new Backup.Key("count", Backup.T_INT, -100, 100),
            new Backup.Key("stamp", Backup.T_LONG),
            new Backup.Key("ratio", Backup.T_FLOAT),
            new Backup.Key("text", Backup.T_STRING),
            new Backup.Key("tags", Backup.T_SET),
    };

    private static Map<String, Object> sample() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("flag", Boolean.TRUE);
        m.put("count", -7);
        m.put("stamp", 1765000000123456789L);
        m.put("ratio", 1.25f);
        m.put("text", "שלום \"עולם\"\\ סוף\nשורה\tטאב\r\u0001\u2028 ✱");
        m.put("tags", new HashSet<>(Arrays.asList("א", "b\"c", "")));
        return m;
    }

    @Test
    public void roundTripKeepsAllTypes() {
        Map<String, Object> m = sample();
        String json = Backup.toJson(m, ALL_TYPES, "v1.2", 0L, 19);
        Backup.Parsed p = Backup.parse(json, ALL_TYPES);
        assertEquals(m, p.values);
        assertTrue(p.skipped.isEmpty());
        assertTrue(p.values.get("count") instanceof Integer);
        assertTrue(p.values.get("stamp") instanceof Long);
        assertTrue(p.values.get("ratio") instanceof Float);
        assertTrue(p.values.get("flag") instanceof Boolean);
        assertTrue(p.values.get("tags") instanceof Set);
        assertEquals("v1.2", p.version);
        assertEquals(19, p.sdk);
        assertEquals(Backup.FORMAT, p.format);
        assertEquals(Backup.dateText(0L), p.date);
    }

    @Test
    public void prettyPrintedWithTypes() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rate", 2);
        String json = Backup.toJson(m, Backup.KEYS, "v1.2", 0L, 30);
        assertTrue(json, json.contains("\n    \"rate\": {\"type\": \"int\", \"value\": 2}\n"));
        assertTrue(json.contains("\"app\": \"il.ozerishi\""));
        assertTrue(json.contains("\"sdk\": 30"));
    }

    @Test
    public void realKeysRoundTrip() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("rate", 2);
        m.put("night", true);
        m.put("night_from_m", 22 * 60 + 45);
        m.put("commands", "1\tAPP\t0\tרדיו|מוזיקה\tרדיו\tcom.radio/.Main\n");
        m.put("hearingFixes", "מרחק\tמחק\n");
        m.put("nicknames", "אמא\tרחל כהן\n");
        m.put("emergency", "אבא");
        m.put("musicApp", "");
        Backup.Parsed p = Backup.parse(Backup.toJson(m, Backup.KEYS, "v1.2", 5L, 19));
        assertEquals(m, p.values);
        assertTrue(p.skipped.isEmpty());
    }

    @Test
    public void excludedKeysNotWrittenAndNotRestored() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("beep", false);
        m.put("crash_at", 123L);
        m.put("update_check", 456L);
        m.put("update_later_tag", "v1.3");
        m.put("night_saved", 2);
        m.put("asked_perm", true);
        String json = Backup.toJson(m, Backup.KEYS, "", 0L, 19);
        assertFalse(json.contains("crash_at"));
        assertFalse(json.contains("update_check"));
        assertFalse(json.contains("update_later_tag"));
        assertFalse(json.contains("night_saved"));
        assertFalse(json.contains("asked_perm"));
        assertTrue(json.contains("\"beep\""));
        // גם בקובץ שנערך ידנית - לא משוחזרים
        String crafted = "{\"settings\": {\"night_saved\": {\"type\": \"int\", \"value\": 1},"
                + " \"beep\": {\"type\": \"boolean\", \"value\": true}}}";
        Backup.Parsed p = Backup.parse(crafted);
        assertEquals(1, p.values.size());
        assertEquals(Boolean.TRUE, p.values.get("beep"));
        assertTrue(p.skipped.contains("night_saved"));
    }

    @Test
    public void unknownKeysFromNewerVersionAreIgnored() {
        String json = "{\"app\": \"il.ozerishi\", \"format\": 7, \"version\": \"v9.0\", \"date\": \"2030-01-01 10:00\","
                + " \"settings\": {\"future_feature\": {\"type\": \"boolean\", \"value\": true},"
                + " \"rate\": {\"type\": \"int\", \"value\": 3}}, \"extra_header\": [1, 2, {\"x\": null}]}";
        Backup.Parsed p = Backup.parse(json);
        assertEquals(1, p.values.size());
        assertEquals(3, p.values.get("rate"));
        assertEquals(Arrays.asList("future_feature"), p.skipped);
        assertEquals(7, p.format);
        assertEquals("גיבוי מ-2030-01-01 10:00, גרסה v9.0, 1 הגדרה", Backup.summary(p));
    }

    @Test
    public void wrongTypesAndValuesAreSkipped() {
        String json = "{\"settings\": {"
                + "\"beep\": {\"type\": \"int\", \"value\": 1},"            // סוג אחר
                + "\"autosend\": {\"type\": \"boolean\", \"value\": \"true\"}," // ערך מסוג אחר
                + "\"rate\": {\"type\": \"int\", \"value\": 99},"            // מחוץ לטווח (היה מקריס)
                + "\"pause\": {\"type\": \"int\", \"value\": -1},"
                + "\"calls\": {\"type\": \"int\", \"value\": 1.5},"          // לא שלם
                + "\"city\": {\"type\": \"int\", \"value\": 99999999999999},"
                + "\"nicknames\": {\"type\": \"string\", \"value\": 5},"
                + "\"emergency\": \"אבא\","                                 // לא רשומה
                + "\"commands\": {\"type\": \"string\"},"                    // בלי ערך
                + "\"find_code\": {\"type\": \"string\", \"value\": null},"
                + "\"night\": {\"type\": \"boolean\", \"value\": true}"
                + "}}";
        Backup.Parsed p = Backup.parse(json);
        assertEquals(1, p.values.size());
        assertEquals(Boolean.TRUE, p.values.get("night"));
        assertEquals(10, p.skipped.size());
    }

    @Test
    public void setAndFloatValidation() {
        String json = "{\"settings\": {"
                + "\"tags\": {\"type\": \"set\", \"value\": [\"a\", 1]},"
                + "\"ratio\": {\"type\": \"float\", \"value\": 1e999},"
                + "\"stamp\": {\"type\": \"long\", \"value\": 9223372036854775808},"
                + "\"count\": {\"type\": \"int\", \"value\": 100},"
                + "\"text\": {\"type\": \"string\", \"value\": \"\\u05d0\\/\\u0062\"}"
                + "}}";
        Backup.Parsed p = Backup.parse(json, ALL_TYPES);
        assertEquals(2, p.values.size());
        assertEquals(100, p.values.get("count"));
        assertEquals("א/b", p.values.get("text"));
        assertTrue(p.skipped.containsAll(Arrays.asList("tags", "ratio", "stamp")));
    }

    @Test
    public void notABackupFile() {
        String[] bad = {"", "   ", "{", "[1, 2]", "שלום", "{\"settings\": []}", "{\"a\": 1}",
                "{\"app\": \"com.other\", \"settings\": {}}", "{\"settings\": {}} x", "{\"settings\": {\"a\": tru}}",
                "{\"settings\": {\"a\": \"\\q\"}}", "{\"settings\": {\"a\": 1,}}"};
        for (String s : bad) {
            try {
                Backup.parse(s);
                fail("לא נדחה: " + s);
            } catch (IllegalArgumentException e) {
                assertNotNull(e.getMessage());
            }
        }
        try {
            Backup.parse(null);
            fail("null לא נדחה");
        } catch (IllegalArgumentException e) {
            assertNotNull(e.getMessage());
        }
    }

    @Test
    public void bomAndEmptySettings() {
        Backup.Parsed p = Backup.parse("\uFEFF{\"settings\": {}}");
        assertTrue(p.values.isEmpty());
        assertEquals("", p.version);
        String json = Backup.toJson(new LinkedHashMap<String, Object>(), Backup.KEYS, "v1.2", 0L, 19);
        assertTrue(Backup.parse(json).values.isEmpty());
    }

    @Test
    public void keyTablesAreConsistent() {
        Set<String> seen = new HashSet<>();
        for (Backup.Key k : Backup.KEYS) {
            assertTrue("כפול: " + k.name, seen.add(k.name));
            assertFalse("גם מוחרג: " + k.name, Backup.excluded(k.name));
            assertTrue(k.min <= k.max);
        }
        assertNull(Backup.key(Backup.KEYS, "crash_at"));
    }

    /** כל מפתח שנקרא/נכתב ב-Prefs.java מופיע ב-KEYS או ב-EXCLUDED (מפתח חדש לא "נשכח" בגיבוי). */
    @Test
    public void everyPrefsKeyIsClassified() throws Exception {
        File f = new File("src/main/java/il/ozerishi/Prefs.java");
        if (!f.isFile()) f = new File("app/src/main/java/il/ozerishi/Prefs.java");
        Assume.assumeTrue(f.isFile());
        String src = new String(java.nio.file.Files.readAllBytes(f.toPath()), "UTF-8");
        Matcher m = Pattern.compile("\\.(?:get|put)(?:Boolean|Int|Long|Float|String|StringSet)\\(\"([^\"]+)\"").matcher(src);
        int n = 0;
        while (m.find()) {
            String k = m.group(1);
            n++;
            assertTrue("מפתח שלא סווג ב-Backup: " + k, Backup.key(Backup.KEYS, k) != null || Backup.excluded(k));
        }
        assertTrue(n > 40);
    }

    @Test
    public void quoteEscapes() {
        assertEquals("\"a\\\"b\\\\c\\n\\u0001\"", Backup.quote("a\"b\\c\n\u0001"));
    }
}
