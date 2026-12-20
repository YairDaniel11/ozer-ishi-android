package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ניווט ("נווט לחיפה", "קח אותי לכותל ברגל") וחיפוש במפה ("חפש במפה בית כנסת") דרך אפליקציית הניווט
 * שהמשתמש בחר: בפעם הראשונה שואלים (אם יש יותר מאחת), ואפשר לשנות בהגדרות. 17.12.2026.
 */
final class Navigate {
    private Navigate() {
    }

    /** אפליקציות ניווט מוכרות: {שם, חבילה, מילים שמזהות אותה במשפט}. */
    static final String[][] KNOWN = {
            {"וייז", "com.waze", "וייז|ווייז|ויז|waze"},
            {"OsmAnd", "net.osmand.plus", "אוסמנד|אוסמאנד|אוסם אנד|אוסמנאד|osmand"},
            {"OsmAnd", "net.osmand", "אוסמנד|אוסמאנד|אוסם אנד|אוסמנאד|osmand"},
            {"מפות גוגל", "com.google.android.apps.maps", "מפות גוגל|גוגל מפות|גוגל מאפס|google maps"},
            {"Organic Maps", "app.organicmaps", "אורגניק מפס|אורגניק מאפס|organic maps"},
            {"MAPS.ME", "com.mapswithme.maps.pro", "מאפס מי|maps me"},
            {"Here WeGo", "com.here.app.maps", "הייר|here"},
            {"Sygic", "com.sygic.aura", "סייג'יק|סייגיק|sygic"},
            {"Magic Earth", "com.generalmagic.magicearth", "מג'יק ארת'|magic earth"},
    };
    /** בחירה בהגדרות: אנדרואיד שואל בכל פעם באיזו אפליקציה לפתוח. */
    static final String SYSTEM = "geo";

    static final class App {
        final String label, pkg;

        App(String label, String pkg) {
            this.label = label;
            this.pkg = pkg;
        }
    }

    /** אפליקציות הניווט שמותקנות: המוכרות, ועוד כל אפליקציה שפותחת כתובת geo:. */
    static List<App> installed(Context c) {
        List<App> out = new ArrayList<>();
        android.content.pm.PackageManager pm;
        try {
            pm = c.getPackageManager();
        } catch (Throwable e) {
            return out;
        }
        if (pm == null) return out;
        for (String[] k : KNOWN) {
            try {
                pm.getPackageInfo(k[1], 0);
                out.add(new App(k[0], k[1]));
            } catch (Throwable ignored) {
            }
        }
        try {
            Intent geo = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=x"));
            for (android.content.pm.ResolveInfo ri : pm.queryIntentActivities(geo, 0)) {
                String p = ri.activityInfo.packageName;
                if (p.equals(c.getPackageName()) || find(out, p) != null) continue;
                out.add(new App(String.valueOf(ri.loadLabel(pm)), p));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    static App find(List<App> apps, String pkg) {
        for (App a : apps) if (a.pkg.equals(pkg)) return a;
        return null;
    }

    /** אפליקציה שנאמרה במשפט ("בוייז", "תפתח OsmAnd"): החבילה, או null. */
    static String named(String t) {
        String low = t.toLowerCase(java.util.Locale.ROOT);
        for (String[] k : KNOWN) {
            if (Pattern.compile("(?<![א-תa-z])(ב|את |של )?(אפליקציית |אפליקציה )?(" + k[2] + ")(?![א-תa-z])").matcher(low).find()) return k[1];
        }
        return null;
    }

    /** הסרת שם האפליקציה מהמשפט ("נווט בוייז לחיפה" -> "נווט לחיפה"). */
    static String stripApp(String t) {
        String s = t;
        for (String[] k : KNOWN) {
            s = s.replaceAll("(?i)(?<![א-תa-z])(עם |ב|את |של )?(אפליקציית |אפליקציה )?(" + k[2] + ")(?![א-תa-z])", " ");
        }
        return s.replaceAll("\\s+", " ").trim();
    }

    static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            return s;
        }
    }

    /** כוונת הניווט לאפליקציה. home = כתובת הבית (בוייז: המועדף "בית" כשאין כתובת). */
    static Intent route(String pkg, String dest, boolean walk, boolean home) {
        Intent i;
        if ("com.waze".equals(pkg)) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse(home && dest == null ? "waze://?favorite=home&navigate=yes"
                    : "https://waze.com/ul?q=" + enc(dest) + "&navigate=yes"));
        } else if ("com.google.android.apps.maps".equals(pkg)) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + enc(dest) + (walk ? "&mode=w" : "")));
        } else {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + enc(dest)));
        }
        if (pkg != null && !SYSTEM.equals(pkg)) i.setPackage(pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    /** חיפוש במפה (בלי ניווט): "בית כנסת", "צפת". */
    static Intent search(String pkg, String what) {
        Intent i = "com.waze".equals(pkg)
                ? new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=" + enc(what)))
                : new Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + enc(what)));
        if (pkg != null && !SYSTEM.equals(pkg)) i.setPackage(pkg);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    // ---------- זיהוי הבקשה ----------

    static final class Ask {
        String dest;          // null = הביתה (או "לשם" כשאין יעד)
        boolean home, walk, transit, map, there;
        String app;           // חבילה שנאמרה במשפט
    }

    private static final String ME = "( אותי| אותנו)?";
    private static final String TO = " ?(ל|אל |עד )(\\S.*)$";
    private static final Pattern GO = Pattern.compile("^(?:(?:אפשר|תוכל|תוכלו|בבקשה) )*(?:"
            + "(?:נווט|תנווט|תנווטו|לנווט|נווטי|תנווטי|ניווט)" + ME
            + "|(?:קח|קחי|תיקח|תקח|תיקחו|תקחו|לקחת|תיקחי)" + " (?:אותי|אותנו)"
            + "|(?:תוביל|תובילו|להוביל|הובל|תובילי)" + " (?:אותי|אותנו)"
            + "|(?:הבא|תביא|תביאו|להביא|הביאי|תביאי)" + " (?:אותי|אותנו)"
            + "|(?:סע|תסע|תיסע|ניסע|תיסעו)"
            + "|(?:תעשה|תעשי|תעשו|לעשות|תכין|תמצא)( לי| לנו)? (?:מסלול|ניווט|דרך)( נסיעה| הליכה)?"
            + "|(?:תראה|תראי|תראו|הראה|להראות)( לי| לנו)? (?:את )?(?:ה)?דרך"
            + "|(?:מה|איפה) (?:ה)?דרך|דרך|מסלול( נסיעה| הליכה)?|הוראות הגעה|הוראות נסיעה"
            + "|(?:אני )?(?:רוצה|צריך|צריכה|מבקש) (?:להגיע|לנסוע|לנווט)"
            + "|איך (?:אני )?(?:מגיעים|מגיע|נוסעים|נוסע|הולכים|הולך|אגיע|נגיע|להגיע)"
            + ")(?: מפה| מכאן)?(?: מ(\\S+(?: \\S+)?))?" + TO);
    private static final Pattern HOME = Pattern.compile("^(?:(?:אפשר|תוכל|בבקשה) )*(?:נווט|תנווט|תנווטו|לנווט|ניווט|קח אותי|תיקח אותי|תקח אותי"
            + "|סע|תסע|תיסע|איך (?:אני )?(?:מגיע|מגיעים|נוסע|הולך))( אותי)? (?:הביתה|לבית שלי|הבייתה|לבית)$");
    private static final Pattern MAP = Pattern.compile("^(?:(?:חפש|תחפש|חפשי|תמצא|מצא)( לי)? (?:ב|על ה)מפה (?:את )?(.+)"
            + "|(?:תראה|הראה|תראי|להראות)( לי)? (?:ב|על ה)מפה (?:את )?(.+)"
            + "|(?:תראה|הראה|תראי|להראות)( לי)? (?:את )?(.+?) (?:ב|על ה)מפה"
            + "|(?:איפה|היכן|איפוא) (?:יש |נמצא |נמצאת )?(.+?) (?:ה)?(?:קרוב|קרובה|קרובים|באזור|בסביבה|פתוח|פתוחה)(?: אליי| אלי| לכאן)?"
            + "|(?:תמצא|מצא|חפש|תחפש)( לי)? (.+?) (?:קרוב|קרובה|באזור|בסביבה|בקרבת מקום)(?: אליי| אלי)?)$");

    /** תחילת השאלה "לאן לנווט?": התשובה שאחריה (כתובת או מקום) היא היעד. */
    static final String ASK = "לאן לנווט?";

    /** שגיאות שמיעה של "נווט" בתחילת המשפט (לוגים 20.12.2026): נחשבות רק כשאחריהן כתובת עם רחוב. */
    private static final Pattern MISHEARD = Pattern.compile(
            "^(?:נובק|נביא|נביץ|נביט|נוויט|נוויץ|נווד|נווק|נבוט|נבוק|נבט|תנביט|תת יווט|ת יווט|תת ניווט|תניווט)(?=[ ,])");
    /** מילה של כתובת: רחוב, שדרות... (גם "ברחוב", "לרחוב"). */
    static final Pattern STREET = Pattern.compile("(?<![א-ת])(?:ב|ל)?(?:רחוב|רח'|שדרות|שד'|סמטת|סמטה|כיכר)(?![א-ת])");
    private static final Pattern VERB_TO_STREET = Pattern.compile(
            "^(נווט|תנווט|ניווט|לנווט)(?:,)?(?: (?:את|זה|אל|אותי|לי|אצל|לבין|בין),?)* (?:ב|ל)?(?=(?:רחוב|רח'|שדרות|שד'|סמטת|סמטה|כיכר)(?![א-ת]))");
    /** "בני ברק" כפי שנשמע: "ניו ברק", "בני ברכת", "לבין יוסי ברק"... */
    private static final Pattern BNEI_BRAK = Pattern.compile(
            "(?:^| )(?:ל|ב)?(?:בין|בני|ניו|יוסי|יהודה|ביני|בנה|בינה)(?: (?:יוסי|יהודה))? (?:ברק|ברכת|ברקת|ברך)$");

    /**
     * "נובק ברחוב הרצל חמש" -> "נווט לרחוב הרצל חמש", "נווט, זה רחוב 600" -> "נווט לרחוב 600".
     * בלי כתובת עם רחוב - המשפט חוזר כמו שהוא (ש"נביא" לבד לא יהפוך לניווט).
     */
    static String normalize(String t) {
        String s = t.trim().replaceAll("[?!.]+$", "").trim();
        Matcher m = MISHEARD.matcher(s);
        if (m.find()) {
            if (!STREET.matcher(s.substring(m.end())).find()) return s;
            s = "נווט" + s.substring(m.end());
        }
        m = VERB_TO_STREET.matcher(s);
        if (m.find()) s = m.group(1) + " ל" + s.substring(m.end());
        return s;
    }

    /**
     * ניקוי כתובת לפני שליחה לאפליקציה: פסיקים ומילות מילוי ("זה", "רחוב את"), "מספר 25" -> "25",
     * מספר במילים אחרי שם הרחוב ("הרצל חמש" -> "הרצל 5"), ו"בני ברק" כפי שנשמע. רק כשיש בה רחוב.
     */
    static String cleanAddress(String d) {
        String s = d.replace(',', ' ').replaceAll("[?!.]+$", "").replaceAll("\\s+", " ").trim();
        s = s.replaceFirst("^(?:(?:זה|את|אל) )+", "");
        Matcher st = STREET.matcher(s);
        if (!st.find()) return s;
        s = s.replaceAll("(?<![א-ת])(רחוב|שדרות|סמטת|כיכר) (?:את|זה) ", "$1 ");
        s = s.replaceAll(" (?:זה|את) (?=\\S)", " ");
        s = s.replaceAll(" מספר (?=\\d)", " ");
        s = BNEI_BRAK.matcher(s).replaceFirst(" בני ברק").trim();
        String[] w = s.split(" ");
        StringBuilder b = new StringBuilder();
        boolean afterStreet = false;
        for (int i = 0; i < w.length; i++) {
            String x = w[i];
            HebNum.Num n = afterStreet && i > 1 && !x.matches("\\d+") && !x.matches("^(שני|שתי|שלושת|ארבעת|חמשת|ששת|שבעת|שמונת|תשעת|עשרת|מאה)$")
                    ? HebNum.parse(w, i) : null;
            boolean prevNum = i > 0 && w[i - 1].matches("\\d+");
            if (n != null && !prevNum && n.value < 1000) {
                b.append(b.length() > 0 ? " " : "").append(n.value);
                i += n.words - 1;
                continue;
            }
            if (x.matches("^(?:ב|ל)?(?:רחוב|רח'|שדרות|שד'|סמטת|סמטה|כיכר)$")) afterStreet = true;
            b.append(b.length() > 0 ? " " : "").append(x);
        }
        return b.toString();
    }

    /**
     * מספר הבית בכתובת עם "רחוב": "רחוב 600 25 בני ברק" -> {"רחוב 600 בני ברק", "25"}, "רחוב הרצל 5" -> {"רחוב הרצל", "5"}.
     * מספר מיד אחרי "רחוב" הוא שם הרחוב ("רחוב 600"). בלי מספר בית - {dest, null}.
     * 20.12.2026: OsmAnd לא מוצא "רחוב 600 מספר 25 בני ברק" - צריך לחפש את הרחוב ואז לבחור את הבית.
     */
    static String[] splitHouse(String dest) {
        if (dest == null) return new String[]{null, null};
        String[] w = dest.trim().split("\\s+");
        int k = -1;
        for (int i = 0; i < w.length; i++) {
            if (w[i].matches("^(?:ב|ל)?(?:רחוב|רח'|שדרות|שד'|סמטת|סמטה|כיכר)$")) {
                k = i;
                break;
            }
        }
        if (k < 0) return new String[]{dest, null};
        for (int j = k + 2; j < w.length; j++) {
            if (w[j].matches("^\\d{1,4}[א-ת]?$")) {
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < w.length; i++) if (i != j) b.append(b.length() > 0 ? " " : "").append(w[i]);
                return new String[]{b.toString(), w[j]};
            }
        }
        return new String[]{dest, null};
    }

    static Ask parse(String t) {
        Ask a = new Ask();
        String s = normalize(t);
        Matcher m = MAP.matcher(s);
        if (m.find()) {
            String w = null;
            for (int g = m.groupCount(); g >= 1; g--) {
                String v = m.group(g);
                if (v != null && v.length() > 1 && !v.trim().matches("^(לי|לנו)$")) {
                    w = v;
                    break;
                }
            }
            if (w == null) return null;
            w = w.trim();
            if (w.matches("^(אני|הטלפון|המכשיר|השעון)$")) return null;
            a.map = true;
            a.dest = w;
            a.app = named(s);
            return a;
        }
        a.app = named(s);
        String core = a.app != null ? stripApp(s) : s;
        a.walk = core.matches(".*(?<![א-ת])(ברגל|בהליכה|הולכים|הולך|ללכת)(?![א-ת]).*") || core.matches(".*מסלול הליכה.*");
        a.transit = core.matches(".*(?<![א-ת])(בתחבורה ציבורית|בתחבורה|באוטובוס|ברכבת)(?![א-ת]).*");
        core = core.replaceAll(" (ברגל|בהליכה|ברכב|באוטו|במכונית|בתחבורה ציבורית|בתחבורה|באוטובוס|ברכבת)(?![א-ת])", "").trim();
        if (HOME.matcher(core).matches() || (a.app != null && core.matches("^(תפתח |פתח )?(את )?הביתה$"))) {
            a.home = true;
            return a;
        }
        if (core.matches("^(נווט|תנווט|לנווט|ניווט)( אותי)? (לשם|לשמה|לאותו מקום)$")) {
            a.there = true;
            return a;
        }
        m = GO.matcher(core);
        String dest = null;
        if (m.find()) {
            dest = m.group(m.groupCount());
        } else if (a.app != null) {
            Matcher n = Pattern.compile("^(?:תפתח |פתח |תפעיל |הפעל )?(?:את )?" + TO).matcher(core);
            if (n.find()) dest = n.group(n.groupCount());
        }
        if (dest == null) return null;
        dest = dest.trim().replaceFirst("^(ה)?(עיר|ישוב|יישוב) ", "").replaceAll("[?.!]+$", "").trim();
        if (dest.length() < 2 || dest.matches("^(שיר|השיר|הבא|הקודם|ההגדרות|הגדרות|האפליקציה|אפליקציה).*")) return null;
        dest = dest.replaceFirst("^(.+?) (דרך|ודרך|עם עצירה ב) \\S.*$", "$1"); // "לחיפה דרך ואדי ערה": היעד בלבד
        if (dest.matches("^(הביתה|בית|הבית|הבית שלי|בית שלי)$")) {
            a.home = true;
            return a;
        }
        a.dest = cleanAddress(dest);
        return a;
    }
}
