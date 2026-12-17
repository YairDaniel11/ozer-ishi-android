package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

public class ModelSearchTest {
    @Test public void rank() {
        assertEquals(3, ModelSearch.rank("ozer-ishi-asr-model.zip"));
        assertEquals(3, ModelSearch.rank("OZER-ISHI-ASR-MODEL.ZIP"));
        assertEquals(2, ModelSearch.rank("ozer-ishi-asr-model (1).zip"));
        assertEquals(2, ModelSearch.rank("ozer-ishi-asr-model-1.zip"));
        assertEquals(1, ModelSearch.rank("ozer13-asr-model.zip"));
        assertEquals(0, ModelSearch.rank("ozer-ishi-asr-model.zip.part"));
        assertEquals(0, ModelSearch.rank("ozer-ishi.apk"));
        assertEquals(0, ModelSearch.rank("photos.zip"));
    }

    @Test public void rootFromAppDir() {
        assertEquals("/storage/sdcard1", ModelSearch.root("/storage/sdcard1/Android/data/il.ozerishi/files"));
        assertEquals("/storage/emulated/0", ModelSearch.root("/storage/emulated/0/Android/data/il.ozerishi/files"));
        assertNull(ModelSearch.root("/data/data/il.ozerishi/files"));
        assertNull(ModelSearch.root(null));
    }

    @Test public void rootsOrderAndDedupe() {
        List<String> r = ModelSearch.roots("/storage/emulated/0/",
                new String[]{"/storage/emulated/0/Android/data/il.ozerishi/files", null, "/storage/1A2B-3C4D/Android/data/il.ozerishi/files"},
                new String[]{"emulated", "self", "1A2B-3C4D", "sdcard1", ".hidden"});
        assertEquals("/storage/emulated/0", r.get(0));
        assertEquals("/storage/1A2B-3C4D", r.get(1));
        assertEquals("/storage/sdcard1", r.get(2));
        assertEquals(1, count(r, "/storage/1A2B-3C4D"));
        assertEquals(1, count(r, "/storage/sdcard1")); // גם ברשימת נקודות העגינה הישנות
        assertTrue(r.contains("/mnt/extSdCard"));
        assertTrue(!r.contains("/storage/emulated") && !r.contains("/storage/self") && !r.contains("/storage/.hidden"));
    }

    private static int count(List<String> l, String s) {
        int n = 0;
        for (String x : l) if (x.equals(s)) n++;
        return n;
    }

    @Test public void dirsStartWithWorkThenDownload() {
        List<File> d = ModelSearch.dirs(Arrays.asList("/sd", "/card"), new File("/sd/Ozer"));
        assertEquals(new File("/sd/Ozer"), d.get(0));
        assertEquals(new File("/sd/Download"), d.get(1));
        assertTrue(d.contains(new File("/sd")));
        assertTrue(d.contains(new File("/card/bluetooth")));
        assertEquals(1 + 2 * ModelSearch.SUBDIRS.length, d.size());
    }

    @Test public void findPicksBestNameThenNewest() throws IOException {
        File root = File.createTempFile("search", "");
        root.delete();
        File dl = new File(root, "Download"), bt = new File(root, "bluetooth");
        dl.mkdirs();
        bt.mkdirs();
        File old = touch(new File(dl, "ozer-ishi-asr-model.zip"), 1000000000000L);
        File newer = touch(new File(bt, "ozer-ishi-asr-model.zip"), 1100000000000L);
        File copy = touch(new File(dl, "ozer-ishi-asr-model (1).zip"), 1200000000000L);
        touch(new File(dl, "other.zip"), 1300000000000L);
        List<File> dirs = ModelSearch.dirs(Arrays.asList(root.getPath(), "/no/such/root"), null);
        // השם המדויק עדיף על עותק חדש יותר; בין שני המדויקים - החדש
        assertEquals(newer.getCanonicalPath(), ModelSearch.find(dirs).getCanonicalPath());
        newer.delete();
        assertEquals(old.getCanonicalPath(), ModelSearch.find(dirs).getCanonicalPath());
        old.delete();
        assertEquals(copy.getCanonicalPath(), ModelSearch.find(dirs).getCanonicalPath());
        copy.delete();
        assertNull(ModelSearch.find(dirs));
        new File(dl, "other.zip").delete();
        dl.delete();
        bt.delete();
        root.delete();
    }

    private static File touch(File f, long time) throws IOException {
        FileOutputStream o = new FileOutputStream(f);
        o.write(new byte[]{'P', 'K'});
        o.close();
        f.setLastModified(time);
        return f;
    }
}
