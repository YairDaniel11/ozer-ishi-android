package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

/** הבקשות מהצילומים של 25.12.2026, ומשפחת הניסוחים שמאחורי כל אחת. השמות בדויים. */
public class Shots25Test {
    @BeforeClass
    public static void world() throws java.io.IOException {
        UnderstandTest.phone();
        Phone.testSongs = Arrays.copyOf(UnderstandTest.SONGS, UnderstandTest.SONGS.length + 2);
        Phone.testSongs[UnderstandTest.SONGS.length] = new String[]{"עודיה", "שיר ראשון", "עודיה"};
        Phone.testSongs[UnderstandTest.SONGS.length + 1] = new String[]{"לא ידוע", "עודיה - שיר שני", "הורדות"};
        Phone.resetSongs();
    }

    @AfterClass
    public static void back() throws java.io.IOException {
        UnderstandTest.phone();
    }

    /** בכמה דקות מעכשיו השעון המעורר או התזכורת. */
    private static long minutes(String s) {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        AssistantBase.Reply r = p.a.handle(s);
        for (AssistantBase.Action a : r.actions) if (a.kind == AssistantBase.Action.Kind.ALARM) {
            String[] x = a.arg.split("\\|", -1);
            assertEquals(s + ": תווית", "", x[1]);
            return Math.round((Long.parseLong(x[0]) - System.currentTimeMillis()) / 60000.0);
        }
        return -1;
    }

    @Test
    public void wakeMeInHourAndTwenty() {
        for (String s : new String[]{"תעיר אותי עוד שעה ועשרים דקות", "תעיר אותי בעוד שעה ו-20 דקות", "תעיר אותי עוד שעה ועשרים", "עוד שעה ועשרים דקות תעיר אותי",
                "שעה ועשרים דקות מעכשיו תעיר אותי", "שעון מעורר לעוד שעה ועשרים דקות"}) assertEquals(s, 80, minutes(s));
        assertEquals(135, minutes("תעיר אותי עוד שעתיים ורבע"));
        assertEquals(190, minutes("תעיר אותי בעוד שלוש שעות ועשר דקות"));
        assertEquals(50, minutes("תעיר אותי עוד שעה פחות עשר דקות"));
    }

    @Test
    public void remindersAndTimersToo() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        for (String s : new String[]{"תזכיר לי בעוד שעה ועשרים דקות להוציא את העוגה", "תזכיר לי להוציא את העוגה עוד שעה ועשרים דקות", "תזכיר לי תוך שעה ועשרים להוציא את העוגה",
                "תזכיר לי שעה ועשרים דקות מעכשיו להוציא את העוגה"}) assertEquals(s, "להוציא את העוגה", p.a.handle(s).text);
        assertEquals("טיימר: שעה ו-20 דקות", p.a.handle("טיימר לשעה ועשרים דקות").title);
        assertEquals("טיימר: דקה אחת ו-30 שניות", p.a.handle("תפעיל טיימר של דקה וחצי").title);
    }

    @Test
    public void moreOfTheSameSinger() {
        for (String s : new String[]{"עוד שירים שלה", "עוד שיר שלה", "תשמיע עוד משלה", "יש לך עוד ממנה", "מה עוד יש לה", "משהו אחר שלה", "אפשר לשמוע עוד שיר שלה?"}) {
            CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
            p.a.handle("שירים של עודיה אזולאי"); // בטלפון כתוב רק השם הפרטי
            assertTrue(s, p.a.handle(s).text.contains("השירים של עודיה"));
        }
        // בלי מוזיקה לפני כן "מה עוד יש לה" אינו בקשה לשירים
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        p.a.handle("שירים של עודיה");
        p.a.handle("כמה זה 5 ועוד 3");
        assertTrue(p.a.handle("מה עוד יש לה").notUnderstood);
    }

    @Test
    public void himAndHer() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        assertTrue(p.a.handle("תשלח לו הודעה אני בדרך").error); // לא דובר על אף אחד
        assertTrue(p.a.handle("מה המספר שלו").error);
        String name = p.a.handle("מה המספר של רוני לביא").title;
        assertEquals(name, p.a.handle("מה המספר שלו").title);
        AssistantBase.Reply r = p.a.handle("תשלח לו הודעה אני בדרך");
        assertTrue(r.title, r.title.contains(name));
        assertEquals("אני בדרך", r.text);
        assertEquals(AssistantBase.Action.Kind.CONFIRM, r.actions.get(0).kind); // רק אחרי אישור
    }

    @Test
    public void contactsBackup() {
        for (String s : new String[]{"גבה לי את אנשי הקשר שלי", "גיבוי אנשי הקשר", "תעשה גיבוי לאנשי הקשר", "לגבות את האנשי קשר", "תגבה את הטלפונים שלי", "ייצא את אנשי הקשר לקובץ",
                "תשמור לי את כל אנשי הקשר לקובץ", "תגבה לי את כל המספרים שבטלפון", "גבה את ספר הטלפונים"}) {
            assertTrue(s, s.matches(AssistantTools.CONTACTS_RX) || new CorpusEvalTest.Phone().a.handle(s).text.contains("הגיבוי"));
        }
        for (String s : new String[]{"גבה את ההגדרות", "תשמור את המספר של אמא", "תזכיר לי לגבות את אנשי הקשר", "תשמור את המספרים", "גיבוי הטלפון"}) assertTrue(s, !s.matches(AssistantTools.CONTACTS_RX));
    }

    @Test
    public void lastCaller() {
        for (String s : new String[]{"תחזור למספר האחרון שהתקשר אליי", "תתקשר למי שהתקשר אליי אחרון", "חייג חזרה למספר האחרון", "תחזיר שיחה לאחרון שחייג", "תחזור למספר האחרון", "תחזור לזה שהתקשר עכשיו"})
            assertTrue(s, AssistantPhone.isCallBack(s));
        for (String s : new String[]{"תתקשר ליוסי שהתקשר", "חייג למספר האחרון", "תחזור לשיר האחרון", "תחזור לפרק האחרון", "תתקשר לאמא"}) assertTrue(s, !AssistantPhone.isCallBack(s));
    }

    @Test
    public void knownPassages() {
        for (String s : new String[]{"פרשת המן", "אמירת פרשת המן", "תפתח לי את פרשת המן", "תקרא לי את פרשת המן", "איפה כתובה פרשת המן בתורה"}) assertEquals(s, "שמות טז ד", SeforimRef.named(s));
        assertEquals("משלי לא י", SeforimRef.named("תפתח אשת חיל"));
        for (String s : new String[]{"פרשת השבוע", "פרשת המן של שבת", "תזכיר לי לומר פרשת המן", "מה פרשת השבוע"}) assertNull(s, SeforimRef.named(s));
    }

    @Test
    public void lineAtStop() {
        assertEquals("הרב לוי דוד כהן", AssistantLinks.stopName("עוד כמה זמן מגיע קו 17 לתחנה הרב לוי דוד כהן"));
        assertEquals("הרב לוי", AssistantLinks.stopName("מתי האוטובוס 17 בתחנה של הרב לוי"));
    }

    /** בחירת חברה לקו נענית, ולא נשאלת שוב. */
    @Test
    public void lineCompany() {
        final String[] ag = {"דן", "דן בדרום", "אגד", "קווים"};
        Moovidos.test = new Moovidos.Fake() {
            @Override public Moovidos.Answer answer(org.json.JSONObject q) {
                try {
                    if (!q.optString("type").equals("line")) return new Moovidos.Answer(false, null, "not_found");
                    org.json.JSONArray r = new org.json.JSONArray();
                    for (int i = 0; i < ag.length; i++) r.put(new org.json.JSONObject().put("agency", ag[i]).put("agency_id", "" + (i + 1))
                            .put("directions", new org.json.JSONArray().put(new org.json.JSONObject().put("headsign", "יעד של " + ag[i]))));
                    return new Moovidos.Answer(true, new org.json.JSONObject().put("routes", r), null);
                } catch (org.json.JSONException e) {
                    throw new RuntimeException(e);
                }
            }
        };
        try {
            CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
            for (String s : new String[]{"דן", "של חברת דן", "קו 17 של חברת דן", "קו 17 של דן"}) {
                assertTrue(p.a.handle("קו 17").choices.size() > 1);
                AssistantBase.Reply r = p.a.handle(s);
                assertTrue(s + ": " + r.text, r.choices.isEmpty() && r.text.contains("קו 17 (דן)") && !r.text.contains("אגד"));
            }
        } finally {
            Moovidos.test = null;
        }
    }

    @Test
    public void stopsByAllTheWords() {
        java.util.List<String[]> l = new java.util.ArrayList<>(Arrays.asList(new String[]{"1", "השקד/הרצל", "", "חיפה"}, new String[]{"2", "השקד", "", "חיפה"},
                new String[]{"3", "אבו לביא/השקד", "", "תל אביב"}, new String[]{"4", "אבו לביא/השקד", "", "ירושלים"}));
        AssistantLinks.rankStops(l, "אבולביא השקד", "ירושלים");
        assertEquals("4", l.get(0)[0]);
        assertEquals("3", l.get(1)[0]);
        assertTrue(AssistantLinks.stopScore("אבולביא השקד", "אבו לביא/השקד") > 0.9);
        assertTrue(AssistantLinks.stopScore("אבולביא השקד", "השקד") < 0.7);
    }

    @Test
    public void nextAndMoreSongs() {
        CorpusEvalTest.Phone p = new CorpusEvalTest.Phone();
        String first = p.a.handle("תשמיע שיר של עודיה").text, second = p.a.handle("עוד שיר שלו").text;
        assertTrue(first + " / " + second, !first.equals(second));
    }

    @Test
    public void wakeMePlural() {
        for (String s : new String[]{"תאר אותי בשבע בבוקר", "תארו אותי בשבע בבוקר"}) {
            boolean alarm = false;
            for (AssistantBase.Action a : new CorpusEvalTest.Phone().a.handle(s).actions) alarm |= a.kind == AssistantBase.Action.Kind.ALARM;
            assertTrue(s, alarm);
        }
    }

    /** "גבה את אנשי הקשר" חיכה בטלפון לרשימת השירים (8.7 שניות, יומן 25.12). */
    @Test
    public void shortWaitForSongs() {
        assertEquals(800, Understand.songsWait("גבה את אנשי הקשר"));
        assertEquals(8000, Understand.songsWait("תשמיע שיר יפה"));
        assertEquals(3000, Understand.songsWait("אדון עולם אשר מלך"));
    }

    @Test
    public void updateCheck() {
        for (String x : new String[]{"תבדוק אם יש עדכון", "יש עדכון חדש", "תעדכן את העוזר", "בדוק עדכונים", "יש גרסה חדשה", "עדכון גרסה"}) assertTrue(x, x.matches(AssistantCommands.UPDATE_RX));
        for (String x : new String[]{"תבדוק אם יש עדכון במזג האוויר", "תעדכן את התזכורת", "עדכן את אמא שאני בדרך", "יש עדכון על האוטובוס"}) assertTrue(x, !x.matches(AssistantCommands.UPDATE_RX));
    }

    /** הניסיון של 98 בטלפון (25.12.2026): מספר קו לא ברור, זמן ביום אחר, ושעה בלי נקודתיים. */
    @Test
    public void triedOn98() {
        String[] u = AssistantLinks.unclearLine("מתי קו השבעה ישראל בתחנת השקד");
        assertEquals("17", u[1]);
        assertEquals("מתי קו 17 בתחנת השקד", u[3]);
        assertEquals("מתי קו 7 בתחנת השקד", u[2]);
        for (String x : new String[]{"קו שבע עשרה", "קו 7 בתחנת השקד", "קו 7 של חברת דן", "קו שבע"}) org.junit.Assert.assertNull(x, AssistantLinks.unclearLine(x));
        java.util.Calendar fri = new java.util.GregorianCalendar(2026, 11, 25, 14, 50);
        assertEquals("במוצאי שבת", AssistantLinks.busIn(27 * 60 + 10, fri));
        assertEquals("מחר", AssistantLinks.busIn(20 * 60, fri));
        assertEquals("ביום ראשון", AssistantLinks.busIn(40 * 60, fri));
        assertEquals("הלילה", AssistantLinks.busIn(10 * 60, fri));
        assertEquals("בעוד שעתיים", AssistantLinks.busIn(120, fri));
        java.util.Calendar at = HebNum.parseWhen("תזכיר לי בשעה 946 לצאת", fri).at;
        assertEquals(46, at.get(java.util.Calendar.MINUTE));
    }
}
