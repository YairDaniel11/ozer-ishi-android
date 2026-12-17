package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;

import org.junit.Test;

/** רשימות השמעה (m3u): כתיבה, קריאה, שם קובץ, התאמת שם, וזיהוי הבקשה. */
public class PlaylistsTest {

    @Test
    public void writeAndParse() {
        List<String> p = Arrays.asList("/sdcard/Music/a.mp3", "/sdcard/Music/ב ג.mp3");
        String m = Playlists.toM3u(p);
        assertTrue(m.startsWith("#EXTM3U\n"));
        assertEquals(p, Playlists.parse(m, "/x"));
    }

    @Test
    public void relativeCommentsWindowsAndUrls() {
        String m = "\uFEFF#EXTM3U\r\n#EXTINF:123,שיר\r\nsongs\\a.mp3\r\n\r\nfile:///sdcard/b%20c.mp3\r\nhttp://radio/x\r\n/abs/d+e.mp3\r\n";
        assertEquals(Arrays.asList("/sdcard/Music/songs/a.mp3", "/sdcard/b c.mp3", "/abs/d+e.mp3"),
                Playlists.parse(m, "/sdcard/Music"));
    }

    @Test
    public void names() {
        assertEquals("שירי שבת", Playlists.safeName("שירי/שבת"));
        assertEquals("רשימה", Playlists.safeName("  "));
        assertTrue(Playlists.isPlaylist("A.M3U8"));
        assertFalse(Playlists.isPlaylist("a.mp3"));
        assertEquals("שבת", Playlists.title(new java.io.File("/x/שבת.m3u")));
        assertTrue(Playlists.matches("שירי_שבת", "שבת"));
        assertTrue(Playlists.matches("שירי שבת", "השבת"));
        assertTrue(Playlists.matches("Shabbat Songs", "shabbat"));
        assertFalse(Playlists.matches("חתונה", "שבת"));
    }

    private static String q(String s) {
        Matcher m = AssistantPhone.PLAYLIST.matcher(AssistantBase.normalize(s));
        return m.matches() ? m.group(m.groupCount()).trim() : null;
    }

    @Test
    public void requests() {
        assertEquals("שבת", q("תפעיל את רשימת ההשמעה שבת"));
        assertEquals("שבת", q("תנגן פלייליסט שבת"));
        assertEquals("", q("רשימות השמעה"));
        assertEquals("", q("פלייליסטים"));
        assertEquals(null, q("תפעיל את השיר שבת"));
    }
}
