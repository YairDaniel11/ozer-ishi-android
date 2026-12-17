package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.json.JSONObject;
import org.junit.Assume;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;

/** קריאת שורת הפירוט לטקסט. צריך org.json אמיתי - ב-CI (סטאבים של android.jar) הבדיקה מדולגת. */
public class DiagRenderTest {
    @Before public void realJson() {
        boolean real;
        try {
            real = new JSONObject("{\"a\":\"\\\"x\\n\"}").optString("a").equals("\"x\n");
        } catch (Throwable t) {
            real = false;
        }
        Assume.assumeTrue(real);
    }

    @Test public void roundTrip() {
        String line = new DiagText.Obj().put("at", 0L).put("src", "קול").put("text", "מה \"השעה\"\nעכשיו").put("ms", 42L)
                .put("heard", new DiagText.Obj().put("engine", "הכתבה מובנית").put("raw", "מה השאה").put("fixed", "מה השעה"))
                .put("log", Arrays.asList("שורה א"))
                .put("reply", new DiagText.Obj().put("title", "שעה").put("text", "עשר\nבבוקר").flag("error", true)
                        .put("origin", "AssistantTools.time:5").put("actions", Arrays.asList("SPEAK הקרא")))
                .put("mode", "רשימה").toString();
        StringBuilder sb = new StringBuilder();
        Diag.render(line, sb);
        String s = sb.toString();
        assertTrue(s, s.contains("· קול · 42ms"));
        assertTrue(s, s.contains("  בקשה: מה \"השעה\"\nעכשיו"));
        assertTrue(s, s.contains("  נשמע (הכתבה מובנית): מה השאה -> אחרי תיקוני שמיעה: מה השעה"));
        assertTrue(s, s.contains("  יומן: שורה א"));
        assertTrue(s, s.contains("  מקור התשובה: AssistantTools.time:5"));
        assertTrue(s, s.contains("  תשובה (שגיאה): [שעה] עשר ⏎ בבוקר"));
        assertTrue(s, s.contains("  כפתור: SPEAK הקרא"));
        assertTrue(s, s.contains("  מצב: רשימה"));
    }

    @Test public void brokenLineKeptAsIs() {
        StringBuilder sb = new StringBuilder();
        Diag.render("{not json", sb);
        assertEquals("{not json\n", sb.toString());
    }
}
