package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileInputStream;
import java.util.Arrays;
import java.util.Collections;

public class DiagTextTest {
    @Rule public TemporaryFolder tmp = new TemporaryFolder();

    @Test public void quoteEscapes() {
        assertEquals("\"a\\\"b\\\\c\"", DiagText.quote("a\"b\\c"));
        assertEquals("\"1\\n2\\r3\\t4\\b5\\f\"", DiagText.quote("1\n2\r3\t4\b5\f"));
        assertEquals("\"\\u0001\\u001f\"", DiagText.quote("\u0001\u001f"));
        assertEquals("\"\\u2028\\u2029\"", DiagText.quote("\u2028\u2029"));
        // עברית ותווים רגילים נשארים כמו שהם (הקובץ ב-UTF-8)
        assertEquals("\"מה השעה? / ok\"", DiagText.quote("מה השעה? / ok"));
        assertEquals("null", DiagText.quote(null));
    }

    @Test public void objectSkipsNullsAndFalse() {
        DiagText.Obj inner = new DiagText.Obj().put("raw", "שלום").put("fixed", (String) null);
        String s = new DiagText.Obj().put("at", 12L).put("src", "קול").put("x", (String) null)
                .flag("error", false).flag("miss", true)
                .put("log", Arrays.asList("א", "ב\"ג")).put("empty", Collections.<String>emptyList())
                .put("heard", inner).put("none", (DiagText.Obj) null).put("c", 0.876).toString();
        assertEquals("{\"at\":12,\"src\":\"קול\",\"miss\":true,\"log\":[\"א\",\"ב\\\"ג\"],"
                + "\"heard\":{\"raw\":\"שלום\"},\"c\":0.88}", s);
        assertEquals("{}", new DiagText.Obj().toString());
        assertEquals("{}", new DiagText.Obj().put("n", Double.NaN).toString());
    }

    @Test public void objectIsOneLine() {
        String s = new DiagText.Obj().put("text", "שורה\nשנייה").toString();
        assertFalse(s.contains("\n"));
    }

    @Test public void clip() {
        assertEquals("abc", DiagText.clip("abc", 3));
        assertEquals("ab…(+2)", DiagText.clip("abcd", 2));
        assertNull(DiagText.clip(null, 2));
    }

    @Test public void masksSecretSettings() {
        assertEquals("(מוסתר, 8 תווים)", DiagText.mask("find_code", "איפה אתה"));
        assertEquals("(מוסתר, 4 תווים)", DiagText.mask("PIN", 1234));
        assertEquals("(מוסתר, 3 תווים)", DiagText.mask("api_token", "xyz"));
        assertEquals("(מוסתר, 2 תווים)", DiagText.mask("password", "pw"));
        assertEquals("(מוסתר, 1 תווים)", DiagText.mask("my_secret", "s"));
        // ערך ריק לא מוסתר (אין מה להסתיר), ומפתח רגיל - כמו שהוא
        assertEquals("", DiagText.mask("find_code", ""));
        assertEquals("true", DiagText.mask("find_calls", true));
        assertEquals("1.25", DiagText.mask("rate", 1.25f));
        assertTrue(DiagText.secretKey("Shabbat_PassCode"));
        assertFalse(DiagText.secretKey("emergency"));
        assertFalse(DiagText.secretKey(null));
    }

    @Test public void oldName() {
        File d = new File("/x");
        assertEquals("trace.old.jsonl", DiagText.oldOf(new File(d, "trace.jsonl")).getName());
        assertEquals("trace.old", DiagText.oldOf(new File(d, "trace")).getName());
    }

    @Test public void appendRotates() throws Exception {
        File dir = tmp.newFolder();
        File f = new File(dir, "trace.jsonl");
        File old = new File(dir, "trace.old.jsonl");
        DiagText.append(f, 10, "0123456789\n"); // 11 בתים
        assertEquals("0123456789\n", read(f));
        assertFalse(old.exists());
        DiagText.append(f, 10, "ab\n"); // הקובץ גדול מ-10 - עובר ל-old
        assertEquals("0123456789\n", read(old));
        assertEquals("ab\n", read(f));
        DiagText.append(f, 10, "cd\n");
        assertEquals("ab\ncd\n", read(f));
        DiagText.append(f, 5, "ef\n"); // שוב - הקודם הישן נמחק
        assertEquals("ab\ncd\n", read(old));
        assertEquals("ef\n", read(f));
        DiagText.append(f, 100, "עברית\n");
        assertEquals("ef\nעברית\n", read(f));
    }

    @Test public void tailKeepsLastLines() {
        assertEquals(Arrays.asList("c", "d"), DiagText.tail("a\nb\n\nc\nd\n", 2));
        assertEquals(Arrays.asList("a", "b", "c"), DiagText.tail("a\nb\nc", 100));
        // שורה אחרונה ארוכה מהמגבלה - עדיין נכנסת (לפחות אחת)
        assertEquals(Collections.singletonList("long line"), DiagText.tail("x\nlong line", 3));
        assertTrue(DiagText.tail(null, 5).isEmpty());
        assertTrue(DiagText.tail("\n\n", 5).isEmpty());
    }

    @Test public void originInsideAssistantClasses() {
        StackTraceElement[] st = {
                new StackTraceElement("java.lang.Thread", "getStackTrace", null, 1),
                new StackTraceElement("il.ozerishi.Diag", "origin", null, 2),
                new StackTraceElement("il.ozerishi.AssistantBase$Reply", "<init>", null, 3),
                new StackTraceElement("il.ozerishi.AssistantBase", "fail", null, 40),
                new StackTraceElement("il.ozerishi.AssistantPhone", "calls", null, 410),
                new StackTraceElement("il.ozerishi.Assistant", "handleInner", null, 172),
                new StackTraceElement("il.ozerishi.Assistant", "handle", null, 90),
                new StackTraceElement("il.ozerishi.Core$5", "run", null, 575),
        };
        assertEquals("AssistantBase.fail:40 < AssistantPhone.calls:410 < Assistant.handleInner:172 < Assistant.handle:90",
                DiagText.origin(st));
    }

    @Test public void originStopsAtHandleAndAtFour() {
        StackTraceElement[] st = {
                new StackTraceElement("il.ozerishi.AssistantTools", "time", null, 5),
                new StackTraceElement("il.ozerishi.Assistant", "handle", null, 90),
                new StackTraceElement("il.ozerishi.Assistant", "outer", null, 1),
        };
        assertEquals("AssistantTools.time:5 < Assistant.handle:90", DiagText.origin(st));
        StackTraceElement[] deep = new StackTraceElement[6];
        for (int i = 0; i < deep.length; i++) deep[i] = new StackTraceElement("il.ozerishi.AssistantLinks$1", "m" + i, null, -1);
        assertEquals("AssistantLinks$1.m0 < AssistantLinks$1.m1 < AssistantLinks$1.m2 < AssistantLinks$1.m3", DiagText.origin(deep));
        assertNull(DiagText.origin(new StackTraceElement[]{new StackTraceElement("il.ozerishi.Core", "deliver", null, 1)}));
        assertNull(DiagText.origin(null));
    }

    @Test public void originFromRealStack() {
        // דרך המחסנית האמיתית: הבדיקה עצמה לא במחלקת עוזר - אין מקור
        assertNull(DiagText.origin(new Throwable().getStackTrace()));
    }

    @Test public void heardFits() {
        long t = 100000;
        assertTrue(DiagText.heardFits(t, t + 1000, true, "מה השעה", "מה השעה", "מה השעה"));
        assertFalse("עבר יותר מ-30 שניות", DiagText.heardFits(t, t + 30001, true, "x", "x", "x"));
        assertFalse("לא נשמע כלום", DiagText.heardFits(0, t, true, "x", "x", "x"));
        // נשלח מהשדה (שליחה אוטומטית כבויה) - נחשב רק כשהטקסט זהה למה שנשמע
        assertTrue(DiagText.heardFits(t, t + 5000, false, " תתקשר לאבא ", "תתקשר לאבה", "תתקשר לאבא"));
        assertTrue(DiagText.heardFits(t, t + 5000, false, "תתקשר לאבה", "תתקשר לאבה", "תתקשר לאבא"));
        assertFalse(DiagText.heardFits(t, t + 5000, false, "תתקשר לאמא", "תתקשר לאבה", "תתקשר לאבא"));
        assertFalse(DiagText.heardFits(t, t + 5000, false, "", "", ""));
    }

    private static String read(File f) throws Exception {
        FileInputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[(int) f.length()];
            int n = 0;
            while (n < b.length) {
                int k = in.read(b, n, b.length - n);
                if (k < 0) break;
                n += k;
            }
            return new String(b, 0, n, "UTF-8");
        } finally {
            in.close();
        }
    }

    /** 25.12.2026: היומן שנשלח הכיל קוד של תא קולי ומספרי טלפון. */
    @Test
    public void numbersAreHiddenInTheSentLog() {
        String[][] l = {
                {"חיוג: 0501234567", "חיוג: (מספר ...67)"}, {"CALL התקשר → 050-123-4567 סוף", "CALL התקשר → (מספר ...67) סוף"}, {"+972501234567", "(מספר ...67)"}, {"031234567,14193#9#", "(חיוג מוסתר)"},
                {"תא קולי → 151,1234#", "תא קולי → (חיוג מוסתר)"}, {"*151", "(חיוג מוסתר)"}, {"הקוד שלי הוא 4821", "הקוד שלי הוא (מוסתר)"},
                {"2026-12-25 03:37:43 · 8700ms", "2026-12-25 03:37:43 · 8700ms"}, {"ALARM → 1798167058847|", "ALARM → 1798167058847|"}, {"מתי קו 17 בתחנה 2186", "מתי קו 17 בתחנה 2186"},
                {"תזכיר לי ב-9:10", "תזכיר לי ב-9:10"}, {"57 שורות, 10.5 שניות", "57 שורות, 10.5 שניות"}, {"\"line\":\"17\",\"code\":\"2186\"", "\"line\":\"17\",\"code\":\"2186\""},
        };
        for (String[] x : l) assertEquals(x[1], DiagText.hide(x[0]));
        assertEquals("1\tתא קולי\t(מוסתר)", DiagText.hideAll("1\tתא קולי\t4821"));
        assertTrue(DiagText.numbersIn("commands"));
    }

    /** 25.12.2026, ניסיון 98: קוד שמקישים אחרי שעונים, מספר בלי ה-0 שבהתחלה, וכתובת הבית נשארו גלויים. הערכים בדויים. */
    @Test
    public void pressedCodesAreHidden() {
        String[][] l = {
                {"פקודה: תא קולי -> תתקשר לתא הקולי ואז תקיש 7391 סולמית", "פקודה: תא קולי -> תתקשר לתא הקולי ואז תקיש (מוסתר)"},
                {"תתקשר לבנק, תקיש 7 3 9 1", "תתקשר לבנק, תקיש (מוסתר)"}, {"תתקשר לבנק ואז תקיש 1 ואז 3 בבקשה", "תתקשר לבנק ואז תקיש (מוסתר) בבקשה"},
                {"אחרי שעונים: כוכבית 7 3 91 סולמית", "אחרי שעונים: (מוסתר)"}, {"אחרי שעונים: 7, 3, 9, 1", "אחרי שעונים: (מוסתר)"},
                {"אחרי שעונים, כוכבית 7 39 1", "אחרי שעונים, (מוסתר)"}, {"ותקיש שבע שלוש תשע אחת סולמית", "ותקיש (מוסתר)"}, {"שלוחה 5", "שלוחה (מוסתר)"},
                {"7391 סולמית", "(מוסתר) סולמית"}, {"כוכבית 7391", "כוכבית (מוסתר)"}, {"הקוד הוא 7 3 9 1", "הקוד הוא (מוסתר)"}, {"הקוד שלי שבע שלוש תשע אחת", "הקוד שלי (מוסתר)"},
                {"501234567", "(מספר ...67)"}, {"\"text\":\"תקיש 7391#\",\"ms\":87", "\"text\":\"תקיש (מוסתר)\",\"ms\":87"},
                // נשארים
                {"הקלד שאלה או לחץ על המיקרופון", "הקלד שאלה או לחץ על המיקרופון"}, {"מנוע ההקראה לא נטען (קוד -1)", "מנוע ההקראה לא נטען (קוד -1)"},
                {"מתי קו 17 בתחנה 2186", "מתי קו 17 בתחנה 2186"}, {"תעיר אותי עוד שעה ועשרים דקות", "תעיר אותי עוד שעה ועשרים דקות"},
                {"# לתיקון ההכתבה", "# לתיקון ההכתבה"}, {"10-25 03:37:43 נקודה 1234", "10-25 03:37:43 נקודה 1234"}, {"אינדקס שירים: 1645 שירים, 230ms", "אינדקס שירים: 1645 שירים, 230ms"},
        };
        for (String[] x : l) assertEquals(x[1], DiagText.hide(x[0]).trim());
        java.util.List<java.util.regex.Pattern> own = DiagText.own(java.util.Arrays.asList("1\tתא קולי\tתתקשר ל-031234567 ואחרי שעונים כוכבית 7 3 91", "2\tהבית\tמתי קו 17 בתחנה 2186"), "גן ורדים", "הזית 3, עיר הדקל");
        assertEquals("אמרתי (מוסתר) או (מוסתר)", DiagText.hide("אמרתי 7391 או 7 3 9 1", own));
        assertEquals("מסלול מ(מוסתר) עד (מוסתר)", DiagText.hide("מסלול מהזית 3, עיר הדקל עד גן ורדים", own));
        assertEquals("מתי קו 17 בתחנה 2186, 17391ms", DiagText.hide("מתי קו 17 בתחנה 2186, 17391ms", own));
        assertEquals("(מספר ...67)|(מוסתר)", DiagText.hideAll("501234567|1798167058847"));
        assertTrue(DiagText.numbersIn("recent_calls"));
        assertTrue(DiagText.mask("homeAddress", "הזית 3, עיר הדקל").startsWith("(מוסתר"));
    }
}
