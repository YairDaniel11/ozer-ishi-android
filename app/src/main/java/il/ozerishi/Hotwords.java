package il.ozerishi;

import android.Manifest;
import android.content.Context;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * ביטויים שמזהה ההכתבה מעדיף (hotwords): שמות אנשי קשר, הפקודות של המשתמש, מה שתוקן ב"תיקוני שמיעה",
 * זמרים ושירים, שמות אפליקציות ומילות הפקודה של העוזר. המנוע (beam.h) נותן בונוס לרצף טוקנים שמתאים לביטוי שלם.
 */
final class Hotwords {
    private Hotwords() { }

    /** כמה ביטויים לכל היותר (גרף גדול מאט את הפענוח ותופס זיכרון). */
    static final int MAX = 3000;

    /** מילות הפקודה של העוזר עצמו (מה שהבקשות מתחילות בו). */
    static final String[] BUILTIN = {
            "תתקשר", "התקשר", "חייג", "תחייג", "שלח הודעה", "תשלח הודעה", "מי התקשר", "אנשי קשר", "גבה", "גיבוי", "גבה את אנשי הקשר", "גבה לי את אנשי הקשר", "גיבוי אנשי קשר", "גיבוי אנשי הקשר",
            "שעון מעורר", "תעיר אותי", "תעיר אותי עוד שעה", "טיימר", "תזכורת", "מה השעה", "תאריך עברי", "זמני היום", "פרשת השבוע",
            "הקלטה", "הכתבה", "רשימת קניות", "רשימה חדשה", "מחק", "פנס", "סוללה", "מצלמה", "צלם",
            "תפעיל", "הפעל", "תפתח", "פתח", "עצור", "המשך", "ביטול", "אישור", "עזרה", "תיקון שמיעה"};

    /** אותיות עבריות, ספרות ורווחים בלבד (ניקוד, גרשיים ופיסוק יורדים; מקף = רווח). */
    static String clean(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= 'א' && ch <= 'ת') || (ch >= '0' && ch <= '9')) sb.append(ch);
            else if (ch == ' ' || ch == '-' || ch == '_' || ch == '\t') sb.append(' ');
        }
        return sb.toString().trim().replaceAll(" +", " ");
    }

    private static boolean hebrew(String s) {
        for (int i = 0; i < s.length(); i++) if (s.charAt(i) >= 'א' && s.charAt(i) <= 'ת') return true;
        return false;
    }

    /** שם מלא, ובנוסף כל מילה בו (אומרים "תתקשר ל<שם פרטי>"). מילה של אות אחת - לא. */
    static void addName(Set<String> out, String name) {
        String n = clean(name);
        if (n.length() < 2 || !hebrew(n)) return;
        out.add(n);
        String[] w = n.split(" ");
        if (w.length > 1) for (String x : w) if (x.length() >= 2 && hebrew(x)) out.add(x);
    }

    /** כמה ביטויים של זמרים (שם מלא, ושם המשפחה לבד), שלא ידחקו את השאר. */
    static final int MAX_SINGERS = 1200;

    /**
     * כמה שמות של שירים, מעבר לביטויים האחרים: לפי הזיכרון של הטלפון. אלה רק רמזים להכתבה - שיר שלא נכנס נמצא אחר כך
     * לפי הצליל בכל הספרייה ({@link NameFinder}).
     */
    static int maxSongs(int memoryClass) {
        return memoryClass >= 192 ? 2000 : memoryClass >= 96 ? 1000 : 500;
    }

    /** הזמרים, מי שיש לו הכי הרבה שירים קודם. */
    static void addSingers(Set<String> out, List<String[]> songs) {
        if (songs == null) return;
        final java.util.Map<String, Integer> n = new java.util.HashMap<>();
        for (String[] s : songs) for (int i = 1; i < 3 && i < s.length; i++) if (s[i] != null && (i == 1 || !s[i].equals(s[1]))) {
            Integer k = n.get(s[i]);
            n.put(s[i], k == null ? 1 : k + 1);
        }
        List<String> by = new ArrayList<>(n.keySet());
        java.util.Collections.sort(by, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) {
                int d = n.get(b) - n.get(a);
                return d != 0 ? d : a.compareTo(b);
            }
        });
        int max = Math.min(MAX, out.size() + MAX_SINGERS);
        for (String x : by) {
            if (out.size() >= max) break;
            if (Meaning.singer(x)) addName(out, x);
        }
    }

    /** שירים ששמם שתי מילים ומעלה (שם של מילה אחת מושך אליו דיבור רגיל), לפי הסדר שהתקבל. */
    static void addSongs(Set<String> out, List<String> titles, int max) {
        int n = 0;
        for (String s : titles) {
            if (n >= max) break;
            String t = clean(s);
            if (t.indexOf(' ') > 0 && t.split(" ").length <= 5 && hebrew(t) && out.add(t)) n++;
        }
    }

    /** כל הביטויים מהמכשיר. רץ בתהליכון רקע (שאילתת אנשי קשר). */
    static List<String> collect(Context c) {
        Set<String> out = new LinkedHashSet<>();
        for (String b : BUILTIN) out.add(b);
        try {
            for (Commands.Cmd cmd : Commands.load(c)) for (String n : cmd.names) addName(out, n);
        } catch (Throwable t) {
            Files.log("הטיית הזיהוי: קריאת הפקודות נכשלה: " + Files.why(t));
        }
        try {
            for (HearingFixes.Fix f : HearingFixes.load(c)) addName(out, f.meant);
        } catch (Throwable t) {
            Files.log("הטיית הזיהוי: קריאת תיקוני השמיעה נכשלה: " + Files.why(t));
        }
        if (c.checkCallingOrSelfPermission(Manifest.permission.READ_CONTACTS) == PackageManager.PERMISSION_GRANTED) {
            Cursor cur = null;
            try {
                cur = c.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI,
                        new String[]{ContactsContract.Contacts.DISPLAY_NAME}, null, null, null);
                while (cur != null && cur.moveToNext() && out.size() < MAX) addName(out, cur.getString(0));
            } catch (Throwable t) {
                Files.log("הטיית הזיהוי: קריאת אנשי הקשר נכשלה: " + Files.why(t));
            } finally {
                if (cur != null) cur.close();
            }
        }
        if (Sedarim.installed(c)) out.addAll(java.util.Arrays.asList("סדר א", "סדר ב", "סדר ג", "הגעתי לסדר", "יצאתי מסדר", "איחרתי לסדר", "למדתי שעתיים", "שמירת סדרים"));
        if (SeforimApp.on(c)) out.addAll(SeforimApp.HINTS);
        // זמרים, מהאינדקס שכבר בזיכרון (יומן 23.12.2026: שם של זמר שהוכתב ארבע פעמים יצא ארבעה דברים אחרים)
        try {
            addSingers(out, Phone.songNames(c));
        } catch (Throwable t) {
            Files.log("הטיית הזיהוי: רשימת הזמרים נכשלה: " + Files.why(t));
        }
        // שמות מהאפליקציות החיצוניות הפעילות (רחובות, עסקים) - מהקובץ ששמר AppSearch, בלי לפנות אליהן
        try {
            for (String p : AppSearch.vocab(c)) {
                if (out.size() >= MAX) break;
                String n = clean(p);
                if (n.length() >= 2 && hebrew(n)) out.add(n);
            }
        } catch (Throwable t) {
            Files.log("הטיית הזיהוי: המילים מהאפליקציות נכשלו: " + Files.why(t));
        }
        try {
            for (Phone.App a : Phone.apps(c)) {
                if (out.size() >= MAX) break;
                if (!a.pkg.equals(c.getPackageName())) addName(out, a.label);
            }
        } catch (Throwable t) {
            Files.log("הטיית הזיהוי: רשימת האפליקציות נכשלה: " + Files.why(t));
        }
        List<String> l = new ArrayList<>(out);
        if (l.size() > MAX) out = new LinkedHashSet<>(l.subList(0, MAX));
        // השירים אחרונים, ובנוסף ל-MAX: מה שהושמע בעוזר ומה שנוסף לאחרונה קודם
        try {
            addSongs(out, Phone.songHints(c), maxSongs(((android.app.ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryClass()));
        } catch (Throwable t) {
            Files.log("הטיית הזיהוי: רשימת השירים נכשלה: " + Files.why(t));
        }
        return new ArrayList<>(out);
    }

    /** טוקנים לכל ביטוי: {flat, lens}. ביטוי שאי אפשר לקודד במילון - מדולג. dropped[0] = כמה דולגו. */
    static int[][] encode(List<String> phrases, Recognizer.Tokens t, int[] dropped) {
        List<int[]> enc = new ArrayList<>();
        int total = 0, skip = 0;
        for (String p : phrases) {
            int[] ids = t.encode(p);
            if (ids == null || ids.length == 0) {
                skip++;
                continue;
            }
            enc.add(ids);
            total += ids.length;
        }
        int[] flat = new int[total], lens = new int[enc.size()];
        int pos = 0;
        for (int i = 0; i < enc.size(); i++) {
            System.arraycopy(enc.get(i), 0, flat, pos, enc.get(i).length);
            pos += enc.get(i).length;
            lens[i] = enc.get(i).length;
        }
        if (dropped != null && dropped.length > 0) dropped[0] = skip;
        return new int[][]{flat, lens};
    }
}
