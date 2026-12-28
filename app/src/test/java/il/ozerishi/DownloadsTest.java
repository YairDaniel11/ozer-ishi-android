package il.ozerishi;

import static org.junit.Assert.*;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/** מסך ההורדות (23.12.2026): גדלים, שמות וקבוצות, ורשימת קובצי ה-ZIM. */
public class DownloadsTest {
    @Test public void sizesNeverShowZero() {
        assertEquals("277 KB", Downloads.bytes(283643));
        assertEquals("1 KB", Downloads.bytes(10));
        assertEquals("4.9 MB", Downloads.bytes(5109648));
        assertEquals("2 MB", Downloads.bytes(2 * 1024 * 1024));
        assertEquals("22 MB", Downloads.bytes(23281726));
        assertEquals("795 MB", Downloads.bytes(833497500));
        assertEquals("1.5 GB", Downloads.bytes(1610612736L));
    }

    @Test public void titleSplitsToGroup() {
        assertArrayEquals(new String[]{"תנ״ך", "ספרי יסוד"}, Downloads.split("תנ״ך - ספרי יסוד"));
        assertArrayEquals(new String[]{"שו״ת", "מפרשים ושאר הספרים"}, Downloads.split("שו״ת - מפרשים ושאר הספרים"));
        assertArrayEquals(new String[]{"הכול", "ספרים"}, Downloads.split("הכול"));
    }

    @Test public void zimsFromReleases() throws Exception {
        String base = "https://github.com/YairDaniel11/otzaria-zim-plugin/releases/download/";
        String j = "[{\"tag_name\":\"v0.7\",\"assets\":[{\"name\":\"a.otzplugin\",\"size\":5,\"browser_download_url\":\"" + base + "v0.7/a.otzplugin\"},"
                + "{\"name\":\"wikisugya.zim\",\"size\":20,\"browser_download_url\":\"" + base + "v0.7/wikisugya.zim\"}]},"
                + "{\"tag_name\":\"v0.6\",\"draft\":true,\"assets\":[{\"name\":\"draft.zim\",\"size\":1,\"browser_download_url\":\"" + base + "v0.6/draft.zim\"}]},"
                + "{\"tag_name\":\"v0.5.0\",\"assets\":[{\"name\":\"new_file.zim\",\"size\":7,\"browser_download_url\":\"" + base + "v0.5.0/new_file.zim\"},"
                + "{\"name\":\"evil.zim\",\"size\":7,\"browser_download_url\":\"http://example.com/evil.zim\"},"
                + "{\"name\":\"temple_he_all_2026-12.zim\",\"size\":9,\"browser_download_url\":\"" + base + "v0.5.0/temple_he_all_2026-12.zim\"},"
                + "{\"name\":\"wikisugya.zim\",\"size\":10,\"browser_download_url\":\"" + base + "v0.5.0/wikisugya.zim\"}]}]";
        List<Downloads.Item> l = Downloads.parseZims(j);
        assertEquals(3, l.size());
        assertEquals("ויקיסוגיה", l.get(0).title);
        assertEquals(20, l.get(0).size); // מהגרסה החדשה
        assertEquals("ויקי בית המקדש", l.get(1).title);
        assertEquals("new file", l.get(2).title);
    }

    @Test public void counterReportsAndCancels() throws Exception {
        final List<Integer> seen = new ArrayList<>();
        AtomicBoolean stop = new AtomicBoolean();
        Downloads.Counter c = new Downloads.Counter(new ByteArrayInputStream(new byte[100]), 100, new Updater.Progress() {
            @Override public void onProgress(int pct) { seen.add(pct); }
        }, stop);
        byte[] b = new byte[50];
        assertEquals(50, c.read(b));
        assertEquals(50, c.read(b));
        assertEquals("[50, 100]", seen.toString());
        stop.set(true);
        assertEquals(-1, c.read(b));
        Downloads.Counter d = new Downloads.Counter(new ByteArrayInputStream(new byte[100]), 100, null, stop);
        try {
            d.read(b);
            fail();
        } catch (java.io.IOException e) {
            assertEquals("בוטל", e.getMessage());
        }
    }

    private static Downloads.Item pack(String title) {
        Downloads.Item i = new Downloads.Item();
        i.pack = new Seforim.Pack();
        i.pack.title = title;
        i.title = Downloads.split(title)[0];
        return i;
    }

    /** צילום 23.12.2026: חיפוש "משנה" הציג שתי שורות באותו שם. */
    @Test public void sameNameTwiceSaysWhichIsTheCommentaries() {
        java.util.List<Downloads.Item> l = java.util.Arrays.asList(pack("משנה - ספרי יסוד"), pack("משנה - מפרשים ושאר הספרים"), pack("קבלה - מפרשים ושאר הספרים"));
        Downloads.distinct(l);
        assertEquals("משנה", l.get(0).title);
        assertEquals("משנה: מפרשים ועוד", l.get(1).title);
        assertEquals("קבלה", l.get(2).title);
    }

    /** 28.12.2026: רק הספרים הנוספים מוצעים להורדה, גם אם הרשימה שלהם הוחלפה בטעות ברשימה של אוצריא. */
    @Test public void onlyTheAdditionalBooksAreOffered() throws Exception {
        String at = "https://github.com/YairDaniel11/ozer-seforim-index/releases/download/";
        String json = "{\"files\":[{\"type\":\"pack\",\"name\":\"seforim-pack-u-tanach-1.db\",\"title\":\"תנ״ך - ספרים נוספים: תורה, נביאים\",\"url\":\"" + at + "unofficial-58/seforim-pack-u-tanach-1.db.zst\"},"
                + "{\"type\":\"pack\",\"name\":\"seforim-pack-1-b.db\",\"title\":\"תנ״ך - ספרי יסוד\",\"url\":\"" + at + "idx-v44-20261218123905-z2/seforim-pack-1-b.db.zst\"},"
                + "{\"type\":\"index\",\"name\":\"seforim-index-1.db\",\"title\":\"תנ״ך\",\"url\":\"" + at + "unofficial-58/seforim-index-1.db.zst\"}]}";
        java.util.List<Seforim.Pack> l = Seforim.parsePacks(json, true);
        assertEquals(1, l.size());
        assertEquals("seforim-pack-u-tanach-1.db", l.get(0).name);
        assertEquals(3, Seforim.parsePacks(json, false).size());
        assertEquals("תנ״ך: תורה, נביאים", Downloads.split(l.get(0).title)[0]);
        assertEquals("ספרים נוספים", Downloads.split(l.get(0).title)[1]);
        assertEquals("מדרש", Downloads.split("מדרש - ספרים נוספים")[0]);
    }

    /** 28.12.2026: החלקים של אוצריא מוצגים גם לפני האישור, בלי כתובת להורדה. */
    @Test public void otzariaPartsAreShownButClosed() {
        java.util.List<Seforim.Pack> l = Downloads.closed(false);
        assertEquals(24, l.size());
        for (Seforim.Pack p : l) {
            assertEquals(null, p.url);
            org.junit.Assert.assertTrue(p.name, p.books && p.size > 0 && p.name.matches("seforim-pack-\\d+(-b)?\\.db"));
        }
        assertEquals("תנ״ך - ספרי יסוד", l.get(0).title);
        assertEquals("seforim-index-1-b.db", Downloads.closed(true).get(0).name);
    }
}
