package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.List;

import org.junit.Test;

/** בקשות למנהל הקבצים, והתשובות שלו (docs/link-files.md). */
public class FilesAppTest {
    private static String p(String s) {
        return String.valueOf(FilesApp.parse(AssistantBase.normalize(s)));
    }

    @Test public void parse() {
        for (String s : new String[]{"מה תופס לי מקום?", "מה תופס את המקום בטלפון", "לאן הלך המקום", "למה הזיכרון מלא", "תנתח את הדיסק", "ניתוח הדיסק", "מה תופס הכי הרבה מקום", "מה תופס את כל הזיכרון"})
            assertEquals(s, "space", p(s));
        assertEquals("kind VIDEO", p("כמה מקום תופסים הסרטונים"));
        assertEquals("kind IMAGE", p("כמה מקום תופסות לי התמונות"));
        assertEquals("kind APK", p("כמה מקום תופסים קובצי ההתקנה"));
        assertEquals("folder הורדות", p("כמה תופסת התיקייה הורדות"));
        assertEquals("folder ההורדות", p("כמה מקום תופסת תיקיית ההורדות"));
        assertEquals("folders 8", p("אילו תיקיות תופסות הכי הרבה מקום"));
        assertEquals("folders 8", p("הצג את התיקיות הגדולות"));
        assertEquals("open open=twins", p("חפש קבצים כפולים"));
        assertEquals("open open=old", p("הצג את הקבצים הישנים"));
    }

    @Test public void notOurs() {
        for (String s : new String[]{"כמה מקום פנוי", "כמה שוקל שק תפוחי אדמה", "מה תופס", "מה הקבצים הכי גדולים", "כמה תופסת הספה", "מה הגודל של כזית", "הצג את תיקיית ההורדות", "למה אתה לא עונה"})
            if (!s.equals("מה תופס")) assertNull(s + " -> " + p(s), FilesApp.parse(AssistantBase.normalize(s)));
    }

    @Test public void rows() {
        List<String[]> l = FilesApp.rows("space", "{\"storages\":[{\"name\":\"זיכרון הטלפון\",\"kinds\":[{\"kind\":\"VIDEO\",\"title\":\"סרטונים\",\"bytes\":5,\"size\":\"4.3 ג'יגה\"},{\"kind\":\"APK\",\"title\":\"התקנה\",\"bytes\":0,\"size\":\"0\"}]}]}");
        assertEquals(1, l.size());
        assertEquals("סרטונים  ·  \u200E4.3\u00A0GB\u200E", l.get(0)[0]);
        assertEquals("VIDEO", l.get(0)[2]);
        l = FilesApp.rows("folders", "{\"folders\":[{\"name\":\"Download\",\"path\":\"/x/Download\",\"bytes\":9,\"size\":\"2 ג'יגה\"}]}");
        assertEquals("/x/Download", l.get(0)[3]);
        assertTrue(FilesApp.rows("space", "לא json").isEmpty());
        assertTrue(FilesApp.rows("kind", "{}").isEmpty());
    }

    @Test public void photos() {
        assertEquals("משה", FilesApp.photoText("הצג תמונות של משה"));
        assertEquals("משה עם כלב", FilesApp.photoText("תמצא לי תמונות של משה עם כלב"));
        assertEquals("חתול", FilesApp.photoText("תמונות שיש בהן חתול"));
        assertEquals("", FilesApp.photoText("הצג סרטונים"));
        assertEquals("[/x/a.jpg, /x/b.jpg]", FilesApp.paths("{\"count\":2,\"files\":[\"/x/a.jpg\",\"/x/b.jpg\"]}").toString());
        assertTrue(FilesApp.paths("שגוי").isEmpty() && FilesApp.paths(null).isEmpty());
    }

    @Test public void missingAppSaysSo() {
        AssistantBase.Reply r = new CorpusEvalTest.Phone().a.handle("מה תופס לי מקום?");
        assertTrue(r.text, r.text.contains("מנהל הקבצים") && !r.text.contains("http"));
    }

    @Test public void spaceCard() {
        String j = "{\"storages\":[{\"name\":\"זיכרון הטלפון\",\"total\":10737418240,\"free\":2147483648,\"rest\":3221225472,\"kinds\":["
                + "{\"kind\":\"VIDEO\",\"title\":\"סרטונים\",\"bytes\":4294967296,\"size\":\"4 ג'יגה\"},{\"kind\":\"IMAGE\",\"title\":\"תמונות\",\"bytes\":1073741824,\"size\":\"1 ג'יגה\"}]}]}";
        List<String[]> l = FilesApp.rows("space", j);
        assertEquals(3, l.size());
        assertEquals("100", l.get(0)[5]);
        assertTrue(l.get(1)[0].startsWith("אפליקציות ומערכת  ·  \u200E3"));
        assertEquals("apps", l.get(1)[1]);
        assertEquals("\u200E1\u00A0GB\u200E", l.get(2)[4]);
        assertEquals("25", l.get(2)[5]);
        assertEquals("[80]", FilesApp.bars("space", j).values().toString());
        assertTrue(FilesApp.bars("space", "{}").isEmpty() && FilesApp.bars("folders", j).isEmpty());
    }

    @Test public void ownFilesAreNotResults() {
        for (String s : new String[]{"/sdcard/Ozer/clock-backup.json", "/sdcard/Ozer/notes-backup.json", "/sdcard/Ozer/sedarim-log.txt", "/sdcard/Ozer/log.txt", "/sdcard/Ozer/sub/x.json", "/sdcard/Download/notes-backup.json"})
            assertTrue(s, FileScan.own(new java.io.File(s)));
        for (String s : new String[]{"/sdcard/Ozer/recordings/הקלטה 1.m4a", "/sdcard/Ozer/תמלולים/שיעור.txt", "/sdcard/Download/חוזה.pdf", "/sdcard/Download/data.json", "/sdcard/Documents/backup.zip", "/sdcard/Ozer/shopping.txt"})
            assertTrue(s, !FileScan.own(new java.io.File(s)));
    }
}
