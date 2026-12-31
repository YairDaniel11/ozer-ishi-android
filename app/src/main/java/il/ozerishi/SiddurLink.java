package il.ozerishi;

import android.content.Context;
import android.content.Intent;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * פתיחת תפילה או קטע בסידור "אמרי פי" (com.siduri.app): "פתח לי את תפילת ערבית", "תפילת מנחה", "עלינו לשבח",
 * "שיר של יום", "אשרי של מנחה". העוזר רק מעביר את הבקשה; הסידור בוחר את התפילה הקרובה לפי הזמנים, ופותח קטע
 * שנאמר במפורש גם כשהוא שייך לתפילה אחרת.
 * <p>
 * החוזה: startActivity עם {@link #ACTION} לחבילה {@link #PKG}, extras: id ("prayer=maariv", "section=עלינו לשבח",
 * "prayer=shacharit&amp;section=אשרי"), text (הבקשה המקורית), source ("il.ozerishi").
 * <p>
 * {@link #parse} טהור (בלי Android) - הבדיקות ב-SiddurLinkTest. החיבור: Assistant.handleInner, לפני Phrasing
 * (שהופך "תפילת מנחה" ל"מתי מנחה"), לפני המניינים והזמנים ולפני פתיחת אפליקציה לפי שם.
 */
final class SiddurLink {
    private SiddurLink() {
    }

    static final String PKG = "com.siduri.app";
    static final String ACTION = "il.ozerishi.action.OPEN_ITEM";
    static final String APP = "הגיון ליבי";
    private static final String OLD = "אמרי פי";

    /** {חבילה, שם}: הסידור יוצא מחדש בשם "הגיון ליבי" ובחבילה אחרת, עם אותו חוזה. החדש קודם. */
    static final String[][] APPS = {{"il.hegyonlibi", APP}, {PKG, OLD}};

    static boolean installed(Context c) {
        return find(c) != null;
    }

    private static String[] find(Context c) {
        for (String[] a : APPS) {
            Boolean fake = Phone.testHas(a[0]);
            if (fake != null) {
                if (fake) return a;
                continue;
            }
            try {
                c.getPackageManager().getPackageInfo(a[0], 0);
                return a;
            } catch (Throwable t) {
                // לא מותקן
            }
        }
        return null;
    }

    /** שם הסידור שמותקן ("הגיון ליבי" כשאין). */
    static String app(Context c) {
        String[] a = find(c);
        return a == null ? APP : a[1];
    }

    /** הבקשה שזוהתה. */
    static final class Req {
        /** shacharit / mincha / maariv, או null. */
        final String prayer;
        /** שם הקטע כפי שנאמר (בלי ניקוד, מרכאות ומילות מילוי), או null. */
        final String section;
        /** לפתוח בסידור כשהוא מותקן. */
        final boolean open;
        /** כשהסידור לא מותקן: לענות שצריך אותו (אחרת - הבקשה ממשיכה לשאר הכללים). */
        final boolean needApp;
        /** נאמר במפורש "באמרי פי"/"בסידור". */
        final boolean siddur;
        /** מה שנאמר אחרי הפועל ומילות המילוי ("ברכת המזון") - לבדוק שאין אפליקציה בשם הזה. */
        final String spoken;

        Req(String prayer, String section, boolean open, boolean needApp, boolean siddur, String spoken) {
            this.prayer = prayer;
            this.section = section;
            this.open = open;
            this.needApp = needApp;
            this.siddur = siddur;
            this.spoken = spoken;
        }

        /** ה-id לסידור: "prayer=maariv", "section=עלינו לשבח", "prayer=shacharit&section=אשרי". */
        String id() {
            StringBuilder sb = new StringBuilder();
            if (prayer != null) sb.append("prayer=").append(prayer);
            if (section != null) sb.append(sb.length() > 0 ? "&" : "").append("section=").append(section);
            return sb.toString();
        }

        /** לכרטיס: "תפילת ערבית", "עלינו לשבח", "אשרי של מנחה". */
        String label() {
            if (section == null) return "תפילת " + prayerName(prayer);
            return prayer == null ? section : section + " של " + prayerName(prayer);
        }
    }

    static String prayerName(String p) {
        return "shacharit".equals(p) ? "שחרית" : "mincha".equals(p) ? "מנחה" : "ערבית";
    }

    static String prayerId(String w) {
        if (w == null) return null;
        switch (w) {
            case "שחרית": return "shacharit";
            case "מנחה": return "mincha";
            case "ערבית":
            case "מעריב": return "maariv";
            default: return null;
        }
    }

    /** שמות הקטעים והתפילות שאינן תפילות היום (כולל כינויים), בלי ניקוד ומרכאות. */
    private static final String[] NAMES = {
            "עלינו לשבח", "עלינו", "שיר של יום", "שיר של היום", "אשרי", "ובא לציון",
            "קריאת שמע", "קריאת שמע וברכותיה", "קריאת שמע שעל המיטה", "קריאת שמע על המיטה",
            "עמידה", "שמונה עשרה", "תפילת העמידה", "תפילת שמונה עשרה", "חזרת השץ", "חזרת הש\"ץ", "קדושה",
            "תחנון", "נפילת אפיים", "נפילת אפים", "ברכת כהנים", "הלל", "קריאת התורה", "הוצאת ספר תורה", "הכנסת ספר תורה",
            "ברכות השחר", "ברכות התורה", "פסוקי דזמרה", "ברוך שאמר", "שירת הים", "פתיחת אליהו",
            "סדר הקרבנות", "קרבנות", "קורבנות", "סדר הקורבנות", "פרשת העקדה", "עקדה", "העקדה", "איזהו מקומן", "למנצח",
            "סדר הקטורת", "פיטום הקטורת", "פטום הקטורת", "שיר המעלות", "שיר למעלות", "ואתה קדוש", "הושיענו",
            "מזמור לבית האבל", "שש זכירות", "עשר זכירות", "יג עיקרים", "י\"ג עיקרים", "שלושה עשר עיקרים",
            "אבינו מלכנו", "ברכת הגומל", "מודים דרבנן", "ספירת העומר", "ברכת המזון", "ברכה מעין שלוש",
            "מעין שלוש", "בורא נפשות", "אשר יצר", "תפילת הדרך", "קידוש לבנה", "תיקון חצות", "הבדלה",
            "תהילים יומי", "סליחות",
            "נשמת כל חי", "נשמת", "אל אדון", "לכה דודי", "ישתבח", "מודה אני",
    };

    /** השמות המוכרים (ל-{@link Understand}). */
    static String[] names() {
        return NAMES;
    }

    private static final Set<String> KNOWN = new HashSet<>();
    /** יש להם משמעות אחרת אצלנו (ספירת העומר = כמה לעומר, תהילים יומי = הפרקים): רק עם "פתח" או "באמרי פי". */
    private static final Set<String> AMBIG = new HashSet<>();
    /**
     * לא לבד, גם כשהם שתי מילים: "שמונה עשרה" = מספר (למשל תשובה ל"באיזו תחנה?"); "קריאת שמע" ו"תיקון חצות"
     * לבד עונים היום על זמן היום (ZMAN_WORDS). עם פועל ("פתח קריאת שמע") - כן.
     */
    private static final Set<String> NO_BARE = new HashSet<>();

    static {
        for (String n : NAMES) KNOWN.add(clean(n));
        AMBIG.add("ספירת העומר");
        AMBIG.add("תהילים יומי");
        NO_BARE.add("שמונה עשרה");
        NO_BARE.add("קריאת שמע");
        NO_BARE.add("תיקון חצות");
        // גם שמות של שירים
        NO_BARE.add("לכה דודי");
        NO_BARE.add("אל אדון");
        NO_BARE.add("מודה אני");
    }

    /** בלי ניקוד וטעמים, מרכאות וגרש; מקף ומקף עברי - רווח. */
    static String clean(String s) {
        String t = s.replace('\u05BE', ' ').replace('-', ' ');
        t = t.replaceAll("[\u0591-\u05BD\u05BF-\u05C7]", "");
        t = t.replaceAll("[\"'`\u05F3\u05F4\u201C\u201D\u2018\u2019]", "");
        t = t.replaceAll("[?!,.:;]+", " ");
        return t.replaceAll("\\s+", " ").trim();
    }

    /** "פתח" - פועל פתיחה מפורש (גם לשמות עם משמעות אחרת). */
    private static final Pattern OPEN_VERB = Pattern.compile("^(?:תפתח|פתח|תפתחי|פתחי|תפתחו|פתחו)(?: |$)");
    /** שאר הפעלים המפורשים. */
    private static final Pattern OTHER_VERB = Pattern.compile("^(?:(?:תראה|הראה|תראי|הראי|תראו) לי|תציג|הצג|תציגי|הציגי"
            + "|(?:תן|תני|תביא|תביאי) לי|(?:אני רוצה|אני צריך|אני צריכה|בוא|בואו|בואי) (?:להתפלל|נתפלל|להגיד|לומר|נגיד|נאמר)"
            + "|נתפלל)(?: |$)");
    /** "באמרי פי", "בסידור", "באפליקציית אמרי פי", "מהסידור". */
    private static final Pattern SIDDUR = Pattern.compile("(?:^| )(?:ב|מ)(?:ה)?(?:אפליקציית |אפליקציה |אפליקצית )?"
            + "(?:ה)?(?:סידור(?: אמרי פי| הגיון לי?בי)?|אמרי פי|הגיון לי?בי)$");
    private static final Pattern FILLER = Pattern.compile("^(?:לי|את|הקטע|קטע|בבקשה)(?: |$)");
    private static final Pattern TAIL = Pattern.compile(" (?:בבקשה|עכשיו|של היום|להיום|היום)$");
    private static final String PRAYERS = "(שחרית|מנחה|ערבית|מעריב)";
    private static final Pattern WITH_PRAYER = Pattern.compile("^(.+?) (?:של (?:תפילת )?|בתפילת |של ה|ב|ל)" + PRAYERS + "$");
    private static final Pattern PRAYER = Pattern.compile("^(תפילת )?(?:ה)?" + PRAYERS + "$");

    /**
     * בקשה לפתוח תפילה/קטע בסידור, או null. שם של תפילה לבד ("ערבית") פותח אותה. text - הבקשה (אחרי AssistantBase.normalize או כמו שנאמרה).
     * שמות לבד ("עלינו לשבח", "תפילת ערבית") - רק שמות של שתי מילים לפחות, או עם "תפילת"; מילה אחת לבד
     * ("מנחה", "שמע", "אשרי") לא נפתחת בלי פועל.
     */
    static Req parse(String text) {
        if (text == null) return null;
        String s = clean(text);
        if (s.isEmpty()) return null;
        s = s.replaceFirst("^בבקשה ", "");
        boolean siddur = false;
        Matcher m = SIDDUR.matcher(s);
        if (m.find()) {
            siddur = true;
            s = s.substring(0, m.start()).trim();
        }
        boolean openVerb = false, verb = false;
        if ((m = OPEN_VERB.matcher(s)).find()) {
            openVerb = verb = true;
            s = s.substring(m.end()).trim();
        } else if ((m = OTHER_VERB.matcher(s)).find()) {
            verb = true;
            s = s.substring(m.end()).trim();
        }
        boolean filler = false;
        while ((m = FILLER.matcher(s)).find()) {
            if (m.group().trim().contains("קטע")) filler = true;
            s = s.substring(m.end()).trim();
        }
        for (int i = 0; i < 2; i++) {
            Matcher tm = TAIL.matcher(s);
            if (tm.find() && tm.start() > 0) s = s.substring(0, tm.start()).trim();
        }
        if (s.isEmpty() || s.split(" ").length > 6) return null;
        String spoken = s;

        // תפילה לבד: "תפילת ערבית" (לבד), "ערבית" (רק עם פועל או "באמרי פי")
        if ((m = PRAYER.matcher(s)).find()) {
            // גם שם לבד ("ערבית"): פותח את התפילה (27.12.2026: "הוא לא מבין שהכוונה לפתוח את תפילת ערבית"). מניינים: "מתי ערבית".
            // בלי סידור מותקן - כמו קודם, המניינים
            boolean explicit = verb || siddur;
            return new Req(prayerId(m.group(2)), null, true, explicit, siddur, spoken);
        }

        String prayer = null;
        String name = s;
        if ((m = WITH_PRAYER.matcher(s)).find()) {
            String sec = m.group(1);
            if (known(sec) != null || siddur) {
                prayer = prayerId(m.group(2));
                name = sec;
            }
        }
        boolean tefilat = name.startsWith("תפילת ");
        String sec = known(name);
        if (sec == null) {
            // "ערווית בסידור", "שכרית בסידור": שם תפילה לפי הצליל
            if (siddur && name.indexOf(' ') < 0) {
                for (String p : new String[]{"שחרית", "מנחה", "ערבית", "מעריב"}) {
                    if (Understand.like(Lexicon.fold(name), Lexicon.fold(p), 1) >= 0.8) return new Req(prayerId(p), null, true, true, true, spoken);
                }
            }
            // שם שלא ברשימה - רק כשאמרו במפורש "באמרי פי"/"בסידור" (הסידור מחפש בכותרות שלו)
            if (!siddur || !name.matches("[א-ת0-9 ]+")) return null;
            sec = name;
        }
        boolean ambig = AMBIG.contains(sec);
        boolean bareOk = !ambig && (tefilat || filler || prayer != null || sec.contains(" ") && !NO_BARE.contains(sec));
        boolean open, needApp;
        if (siddur) {
            open = needApp = true;
        } else if (verb) {
            open = !ambig || openVerb;
            needApp = !ambig;
        } else {
            open = bareOk;
            needApp = false;
        }
        if (!open && !needApp) return null;
        return new Req(prayer, sec, open, needApp, siddur, spoken);
    }

    /**
     * השם כפי שנאמר אם הוא קטע מוכר, אחרת null. ה' הידיעה ("העמידה") ו"תפילת" ("תפילת העמידה") יורדים כשמה
     * שנשאר הוא שם מוכר; "תפילת הדרך" נשאר שלם.
     */
    static String known(String name) {
        if (name.startsWith("תפילת ")) {
            String rest = known(name.substring(6));
            if (rest != null) return rest;
        }
        if (KNOWN.contains(name)) return name;
        if (name.startsWith("ה") && KNOWN.contains(name.substring(1))) return name.substring(1);
        // שם של שתי מילים ומעלה שנשמע עם אות אחת שונה: "עלינו משבח" (יומן 22.12.2026)
        if (name.length() >= 9 && name.indexOf(' ') > 0) {
            String hit = null;
            int words = name.split(" ").length;
            for (String k : KNOWN) {
                if (k.length() < 9 || k.charAt(0) != name.charAt(0) || k.split(" ").length != words || Suggest.distance(k, name) != 1) continue;
                if (hit != null) return null;
                hit = k;
            }
            return hit;
        }
        return null;
    }

    /** ה-Intent לסידור. */
    static Intent intent(Context c, Req q, String text) {
        Intent i = new Intent(ACTION);
        String[] a = find(c);
        i.setPackage(a == null ? PKG : a[0]);
        i.putExtra("id", q.id());
        i.putExtra("text", text);
        i.putExtra("source", "il.ozerishi");
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }
}
