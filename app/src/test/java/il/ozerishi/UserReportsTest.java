package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

/** דיווחי משתמשים מ-31.12.2026: עצירה באמצע משפט, ושירים שלא נמצאו. */
public class UserReportsTest {
    @Test public void modelNeverEndsBeforeTheChosenPause() {
        for (int end : Prefs.PAUSES) if (end > 15) {
            // המודל כותב מילה כשנייה אחרי שנאמרה: הסיום לפיו מאוחר מההפסקה שנבחרה ועוד שנייה לפחות
            assertTrue(end + "", Recognizer.modelEndFrames(end, false) >= end * 10 + 100);
            assertTrue(Recognizer.modelEndFrames(end, true) >= Recognizer.modelEndFrames(end, false));
        }
    }

    @Test public void everyPauseCanBeChosen() {
        assertEquals(Prefs.PAUSES.length, Prefs.PAUSE_ORDER.length);
        boolean[] seen = new boolean[Prefs.PAUSES.length];
        for (int i : Prefs.PAUSE_ORDER) seen[i] = true;
        for (boolean b : seen) assertTrue(b);
    }

    @Test public void songFolders() {
        for (String s : new String[]{"Music", "מוזיקה", "Download", "שירים 2025"}) assertTrue(s, Phone.songFolder(s));
        for (String s : new String[]{"Android", ".trash", "WhatsApp Audio", "Ringtones", "Recordings", "Ozer"}) assertFalse(s, Phone.songFolder(s));
    }

    @Test public void findsSongsOnDisk() throws Exception {
        File root = Files.createTempDirectory("songs").toFile();
        song(root, "Music/אלבום/שיר א.mp3", 600);
        song(root, "Music/אלבום/.nomedia", 0);
        song(root, "Music/צליל.mp3", 40);
        song(root, "Android/data/x/קול.mp3", 600);
        song(root, "שיר ב.FLAC", 600);
        List<String> out = new ArrayList<>();
        Phone.walk(root, 8, System.currentTimeMillis() + 10000, 100, out);
        assertEquals(out.toString(), 2, out.size());
        out.clear();
        Phone.walk(root, 8, System.currentTimeMillis() + 10000, 1, out);
        assertEquals(1, out.size());
    }

    @Test public void waitingDoesNotSoundLikeListening() {
        assertFalse(WakeWord.waiting("עוזר").contains("מקשיב"));
        assertTrue(WakeWord.waiting("עוזר").contains("\"עוזר\""));
    }

    private static void song(File root, String name, int kb) throws Exception {
        File f = new File(root, name);
        f.getParentFile().mkdirs();
        try (RandomAccessFile r = new RandomAccessFile(f, "rw")) { r.setLength(kb * 1024L); }
    }
}
