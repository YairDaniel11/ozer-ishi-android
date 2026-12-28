package il.ozerishi;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** עדכון מקובץ שהגיע בבלוטות' או מהמחשב: זיהוי קובץ והשוואת גרסאות. */
public class UpdaterLocalTest {

    @Test
    public void apkNames() {
        assertTrue(Updater.looksLikeApk("ozer-ishi-v1.20.apk"));
        assertTrue(Updater.looksLikeApk("APP-RELEASE.APK"));
        assertFalse(Updater.looksLikeApk("ozer-ishi-v1.20.apk.part"));
        assertFalse(Updater.looksLikeApk("notes.txt"));
    }

    @Test
    public void versionNameVersusTag() {
        assertTrue(Updater.newer("1.20", "v1.19"));
        assertFalse(Updater.newer("1.19", "1.19"));
        assertFalse(Updater.newer("v1.18", "1.19"));
        assertTrue(Updater.newer("1.19.1", "1.19"));
    }

    @Test
    public void bluetoothAndDownloadFoldersAreSearched() {
        java.util.List<String> d = java.util.Arrays.asList(Updater.LOCAL_SUBDIRS);
        assertTrue(d.contains("Download"));
        assertTrue(d.contains("bluetooth"));
        assertTrue(d.contains("Download/שליחה קלה"));
    }
}
