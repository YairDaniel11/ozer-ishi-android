// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/voice/ModelFilesTest.java (מורחב לרשימת התכולה)
package il.ozerishi;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public class ModelZipTest {
    private File dir;
    /** קבצים מזויפים בגדלים הקטנים ביותר שמותרים (המודל האמיתי גדול בהרבה). */
    private final byte[][] data = new byte[4][];

    @Before public void setUp() throws IOException {
        dir = File.createTempFile("asr", "");
        dir.delete();
        for (int i = 0; i < 4; i++) {
            data[i] = new byte[(int) ModelZip.MIN[i] + 10 * i];
            for (int k = 0; k < data[i].length; k++) data[i][k] = (byte) (k * 31 + i);
        }
    }

    @After public void tearDown() {
        ModelZip.delete(dir);
    }

    private static String sha(byte[] b) throws Exception {
        return ModelZip.hex(MessageDigest.getInstance("SHA-256").digest(b));
    }

    private String manifest() throws Exception {
        StringBuilder sb = new StringBuilder("ozer-ishi-asr-model 1\n# הערה\nmodel ivrit-ai/zipformer2-66m-streaming-he\nrev ee769a2a13b8\napp v1.9\n");
        for (int i = 0; i < 4; i++) sb.append("file ").append(ModelZip.NAMES[i]).append(' ').append(data[i].length).append(' ').append(sha(data[i])).append('\n');
        sb.append("file LICENSE.txt 12 ").append(sha("x".getBytes())).append('\n');
        return sb.toString();
    }

    /** zip מרשימת זוגות שם/תוכן. */
    private static byte[] zip(Object... nameData) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        ZipOutputStream z = new ZipOutputStream(bo);
        for (int i = 0; i < nameData.length; i += 2) {
            z.putNextEntry(new ZipEntry((String) nameData[i]));
            Object d = nameData[i + 1];
            if (d != null) z.write(d instanceof String ? ((String) d).getBytes("UTF-8") : (byte[]) d);
            z.closeEntry();
        }
        z.close();
        return bo.toByteArray();
    }

    private ModelZip.Result run(byte[] zip) throws IOException {
        return ModelZip.extract(new ByteArrayInputStream(zip), dir, zip.length, null, null);
    }

    @Test public void withManifestFirst() throws Exception {
        byte[] z = zip(ModelZip.MANIFEST, manifest(), "encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1],
                "joiner.int8.onnx", data[2], "tokens.txt", data[3], "LICENSE.txt", "CC-BY-4.0");
        final List<Integer> pct = new ArrayList<>();
        ModelZip.Result r = ModelZip.extract(new ByteArrayInputStream(z), dir, z.length, null, new ModelZip.Progress() {
            @Override public void onProgress(int p) { pct.add(p); }
        });
        assertNull(r.error);
        assertNotNull(r.manifest);
        assertEquals("v1.9 · ee769a2a", r.manifest.version());
        assertTrue(ModelZip.complete(dir));
        assertFalse("הרישיון לא נכתב", new File(dir, "LICENSE.txt").exists());
        assertArrayEquals(ModelZip.sizes(dir), r.sizes);
        assertEquals(data[0].length + " " + data[1].length + " " + data[2].length + " " + data[3].length, ModelZip.stamp(r.sizes));
        assertEquals(Integer.valueOf(100), pct.get(pct.size() - 1));
        for (int i = 1; i < pct.size(); i++) assertTrue(pct.get(i) >= pct.get(i - 1));
    }

    @Test public void manifestLastAndFolders() throws Exception {
        // zip שנארז עם תיקייה (חילוץ ידני ואריזה מחדש), והרשימה בסוף
        byte[] z = zip("model/", null, "model/tokens.txt", data[3], "model/joiner.int8.onnx", data[2],
                "model\\decoder.int8.onnx", data[1], "model/encoder.int8.onnx", data[0], "model/" + ModelZip.MANIFEST, manifest());
        ModelZip.Result r = run(z);
        assertNull(r.error);
        assertTrue(ModelZip.complete(dir));
    }

    @Test public void zipInsideZipFromCiArtifact() throws Exception {
        byte[] inner = zip(ModelZip.MANIFEST, manifest(), "encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1],
                "joiner.int8.onnx", data[2], "tokens.txt", data[3]);
        ModelZip.Result r = run(zip("ozer-ishi-asr-model.zip", inner));
        assertNull(r.error);
        assertNotNull(r.manifest);
        assertTrue(ModelZip.complete(dir));
        // zip אחר בפנים (לא המודל) לא נפתח
        ModelZip.delete(dir);
        assertTrue(run(zip("photos.zip", inner)).error.startsWith("חסר בקובץ"));
    }

    @Test public void withoutManifestOnlySizes() throws Exception {
        byte[] z = zip("encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1], "joiner.int8.onnx", data[2], "tokens.txt", data[3]);
        ModelZip.Result r = run(z);
        assertNull(r.error);
        assertNull(r.manifest);
    }

    @Test public void corruptedFileFailsSha() throws Exception {
        String m = manifest();
        data[0][100] ^= 1; // הקובץ השתנה אחרי שהרשימה נכתבה
        byte[] z = zip(ModelZip.MANIFEST, m, "encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1],
                "joiner.int8.onnx", data[2], "tokens.txt", data[3]);
        ModelZip.Result r = run(z);
        assertNotNull(r.error);
        assertTrue(r.error, r.error.contains("encoder.int8.onnx") && r.error.contains("לא תואם"));
    }

    @Test public void missingFile() throws Exception {
        byte[] z = zip("encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1], "tokens.txt", data[3]);
        ModelZip.Result r = run(z);
        assertTrue(r.error, r.error.startsWith("חסר בקובץ") && r.error.contains("joiner.int8.onnx"));
    }

    @Test public void tooSmallMeansTruncatedDownload() throws Exception {
        byte[] small = new byte[1000];
        byte[] z = zip("encoder.int8.onnx", small, "decoder.int8.onnx", data[1], "joiner.int8.onnx", data[2], "tokens.txt", data[3]);
        assertTrue(run(z).error.contains("קטן מדי"));
    }

    @Test public void duplicate() throws Exception {
        byte[] z = zip("a/tokens.txt", data[3], "b/tokens.txt", data[3]);
        assertTrue(run(z).error.contains("פעמיים"));
    }

    @Test public void zipSlipIsIgnored() throws Exception {
        // נתיב שמנסה לצאת מהתיקייה: רק שם הקובץ נלקח, והקובץ נכתב בתוך התיקייה
        byte[] z = zip("../../evil/encoder.int8.onnx", data[0], "../x.sh", "rm -rf /", "decoder.int8.onnx", data[1],
                "joiner.int8.onnx", data[2], "tokens.txt", data[3]);
        assertNull(run(z).error);
        assertFalse(new File(dir.getParentFile(), "evil").exists());
        assertFalse(new File(dir.getParentFile(), "x.sh").exists());
        assertTrue(new File(dir, "encoder.int8.onnx").isFile());
    }

    @Test public void notAZip() throws Exception {
        byte[] junk = "זה לא zip בכלל, רק טקסט".getBytes("UTF-8");
        assertTrue(run(junk).error.contains("לא קובץ zip"));
    }

    @Test public void truncatedZipThrows() throws Exception {
        byte[] z = zip(ModelZip.MANIFEST, manifest(), "encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1]);
        byte[] cut = new byte[z.length / 2];
        System.arraycopy(z, 0, cut, 0, cut.length);
        try {
            ModelZip.Result r = run(cut);
            assertNotNull("קובץ קטוע לא עובר", r.error);
        } catch (IOException e) {
            assertTrue(ModelZip.why(e), ModelZip.why(e).contains("פגום או קטוע") || ModelZip.why(e).contains("לקרוא"));
        }
    }

    @Test public void lowSpaceStopsBeforeWriting() throws Exception {
        byte[] z = zip(ModelZip.MANIFEST, manifest(), "encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1],
                "joiner.int8.onnx", data[2], "tokens.txt", data[3]);
        ModelZip.Result r = ModelZip.extract(new ByteArrayInputStream(z), dir, z.length, new ModelZip.Space() {
            @Override public long usable() { return 5L << 20; }
        }, null);
        assertNotNull(r.error);
        assertTrue(r.error, r.error.contains("אין מספיק מקום") && r.error.contains("פנויים 5MB"));
        assertFalse("לא נכתב כלום", new File(dir, "encoder.int8.onnx").exists());
    }

    @Test public void spaceUsesManifestTotal() throws Exception {
        // הקבצים קטנים (כ-1.2MB) - 10MB מספיקים כשיש רשימה (הערכה בלי רשימה: 80MB)
        byte[] z = zip(ModelZip.MANIFEST, manifest(), "encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1],
                "joiner.int8.onnx", data[2], "tokens.txt", data[3]);
        ModelZip.Space ten = new ModelZip.Space() {
            @Override public long usable() { return 10L << 20; }
        };
        assertNull(ModelZip.extract(new ByteArrayInputStream(z), dir, z.length, ten, null).error);
        ModelZip.delete(dir);
        byte[] noManifest = zip("encoder.int8.onnx", data[0], "decoder.int8.onnx", data[1], "joiner.int8.onnx", data[2], "tokens.txt", data[3]);
        assertTrue(ModelZip.extract(new ByteArrayInputStream(noManifest), dir, 0, ten, null).error.contains("אין מספיק מקום"));
    }

    @Test public void noSpaceMessages() {
        assertTrue(ModelZip.why(new IOException("write failed: ENOSPC (No space left on device)")).contains("נגמר המקום"));
        assertTrue(ModelZip.why(new java.util.zip.ZipException("invalid entry")).contains("פגום"));
    }

    @Test public void manifestParsing() throws Exception {
        ModelZip.Manifest m = ModelZip.parseManifest(manifest().replace("\n", "\r\n"));
        assertEquals("ivrit-ai/zipformer2-66m-streaming-he", m.model);
        assertEquals(4, m.size.size()); // LICENSE לא נכנס
        long total = 0;
        for (byte[] d : data) total += d.length;
        assertEquals(total, m.total());
        bad("", "ריקה");
        bad("something else\n", "לא רשימת התכולה");
        bad("ozer-ishi-asr-model 2\n", "חדשה מדי");
        bad(manifest().replaceAll("file tokens.txt.*\n", ""), "חסר: tokens.txt");
        bad(manifest().replaceFirst("(file joiner.int8.onnx \\d+ )[0-9a-f]{64}", "$1xyz"), "חתימה");
        bad(manifest().replaceFirst("file joiner.int8.onnx \\d+", "file joiner.int8.onnx 5"), "גודל לא סביר");
        bad(manifest().replaceFirst("file joiner.int8.onnx \\d+", "file joiner.int8.onnx abc"), "גודל לא תקין");
        bad(manifest() + "file tokens.txt 1000 " + sha(data[3]) + "\n", "פעמיים");
    }

    private static void bad(String text, String why) {
        try {
            ModelZip.parseManifest(text);
            fail("עבר: " + text);
        } catch (IllegalArgumentException e) {
            assertTrue(e.getMessage() + " / " + why, e.getMessage().contains(why));
        }
    }

    @Test public void swapReplacesAtomically() throws Exception {
        File base = File.createTempFile("swap", "");
        base.delete();
        base.mkdirs();
        File tmp = new File(base, "asr-import"), d = new File(base, "asr"), old = new File(base, "asr-old");
        tmp.mkdirs();
        d.mkdirs();
        Files.writeUtf8(new File(d, "tokens.txt"), "ישן", false);
        Files.writeUtf8(new File(tmp, "tokens.txt"), "חדש", false);
        assertNull(ModelImport.swap(tmp, d, old));
        assertEquals("חדש", Files.readUtf8(new File(d, "tokens.txt")));
        assertFalse(tmp.exists());
        ModelZip.delete(old);
        ModelZip.delete(base);
    }

    @Test public void commandPhrases() {
        assertTrue(ModelImport.isCommand(ModelImport.COMMAND));
        assertTrue(ModelImport.isCommand("ייבוא מודל הכתבה"));
        assertTrue(ModelImport.isCommand("תתקין את מודל ההכתבה"));
        assertTrue(ModelImport.isCommand("יבא את מודל ההכתבה מההורדות"));
        assertTrue(ModelImport.isCommand("איפה מודל ההכתבה"));
        assertTrue(ModelImport.isCommand("מודל ההכתבה"));
        assertFalse(ModelImport.isCommand("ייבוא תיקוני שמיעה"));
        assertFalse(ModelImport.isCommand("מה השעה"));
        assertFalse(ModelImport.isCommand("הכתבה"));
        assertFalse(ModelImport.isCommand(ModelImport.DOWNLOAD));
    }

    @Test public void downloadPhrases() {
        assertTrue(ModelImport.isDownload(ModelImport.DOWNLOAD));
        assertTrue(ModelImport.isDownload("תוריד את מודל ההכתבה"));
        assertTrue(ModelImport.isDownload("להוריד מודל הכתבה מהאינטרנט"));
        assertTrue(ModelImport.isDownload("הורד את מודל זיהוי הדיבור"));
        assertFalse(ModelImport.isDownload("איך מורידים את מודל ההכתבה"));
        assertTrue(ModelImport.isCommand("איך מורידים את מודל ההכתבה"));
        assertFalse(ModelImport.isDownload("הורד את העוצמה"));
        assertFalse(ModelImport.isDownload(ModelImport.COMMAND));
    }

    private static String asset(String name, long size) {
        return "{\"name\":\"" + name + "\",\"size\":" + size
                + ",\"browser_download_url\":\"https://example.com/dl/" + name + "\"}";
    }

    @Test public void modelAssetFromReleases() throws Exception {
        String json = "["
                + "{\"tag_name\":\"v2.1\",\"draft\":true,\"prerelease\":false,\"assets\":[" + asset(ModelSearch.NAME, 1) + "]},"
                + "{\"tag_name\":\"v2.0\",\"draft\":false,\"prerelease\":false,\"assets\":[" + asset("ozer-ishi.apk", 5) + "]},"
                + "{\"tag_name\":\"v1.9\",\"draft\":false,\"prerelease\":true,\"assets\":[" + asset(ModelSearch.NAME, 2) + "]},"
                + "{\"tag_name\":\"v1.8\",\"draft\":false,\"prerelease\":false,\"assets\":["
                + asset("ozer-ishi_lite.apk", 3) + "," + asset(ModelSearch.NAME, 59000000) + "]}"
                + "]";
        Updater.Info i = Updater.modelAsset(json);
        assertEquals("v1.8", i.tag);
        assertEquals(59000000, i.size);
        assertEquals("https://example.com/dl/" + ModelSearch.NAME, i.url);
        assertNull(Updater.modelAsset("[{\"tag_name\":\"v1.4\",\"assets\":[" + asset("ozer-ishi.apk", 5) + "]}]"));
        assertNull(Updater.modelAsset("[]"));
    }
}
