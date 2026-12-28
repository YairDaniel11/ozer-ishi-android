package il.ozerishi;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

/** efrul-port: lite - העדכון מוריד את אותו סוג APK שמותקן (מלא או קל). */
public class LitePickTest {
    @Test public void sameKind() {
        java.util.List<String> both = Arrays.asList("ozer-ishi.apk", "ozer-ishi_lite.apk", "ozer-ishi-asr-model.zip");
        assertEquals(0, ModelSearch.pickApk(both, false));
        assertEquals(1, ModelSearch.pickApk(both, true));
        // הסדר לא משנה
        java.util.List<String> rev = Arrays.asList("ozer-ishi-asr-model.zip", "ozer-ishi_lite.apk", "ozer-ishi.apk");
        assertEquals(2, ModelSearch.pickApk(rev, false));
        assertEquals(1, ModelSearch.pickApk(rev, true));
    }

    @Test public void oldReleasesWithOneApk() {
        assertEquals(0, ModelSearch.pickApk(Collections.singletonList("ozer-ishi.apk"), true));
        assertEquals(0, ModelSearch.pickApk(Collections.singletonList("ozer-ishi.apk"), false));
        assertEquals(-1, ModelSearch.pickApk(Collections.singletonList("notes.txt"), false));
    }
}
