package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * ניווט וחיפוש כתובת באפליקציית מפות: "נווט לרחוב הרצל 5 בני ברק", "תראה במפה את הכותל".
 * עדיפות לאפליקציות שעובדות בלי אינטרנט (OsmAnd, Organic Maps), ואחריהן MAPS.ME, ויז ומפות Google.
 * אפשר לבחור אפליקציה בסוף הבקשה: "...בויז", "...באוסמאנד", "...באורגניק".
 * החלק הטהור (parse / geoUri) נבדק ב-MapsTest.
 */
final class Maps {
    private Maps() { }

    /** חבילה, שם לתצוגה, ומילים בעברית שבוחרות אותה בסוף הבקשה. */
    static final String[][] APPS = {
            {"net.osmand.plus", "OsmAnd+", "אוסמאנד|אוסמנד|אוסם אנד|osmand"},
            {"net.osmand", "OsmAnd", "אוסמאנד|אוסמנד|אוסם אנד|osmand"},
            {"app.organicmaps", "Organic Maps", "אורגניק|אורגניק מאפס|אורגני|organic"},
            {"com.mapswithme.maps.pro", "MAPS.ME", "מאפס מי|מפס מי|maps me"},
            {"com.waze", "ויז", "ויז|וויז|waze"},
            {"com.google.android.apps.maps", "מפות Google", "גוגל מפות|מפות גוגל|גוגל"},
    };

    static final class Req {
        final String place;
        final boolean navigate;
        final String app; // חבילה שנבחרה במפורש, או null

        Req(String place, boolean navigate, String app) {
            this.place = place;
            this.navigate = navigate;
            this.app = app;
        }
    }

    private static final String APP_WORDS;
    static {
        StringBuilder b = new StringBuilder();
        for (String[] a : APPS) b.append(b.length() == 0 ? "" : "|").append(a[2]);
        APP_WORDS = b.toString();
    }

    private static final Pattern VIA = Pattern.compile("\\s+(ב|עם |דרך |באפליקציית |באפליקציה )(ה)?(" + APP_WORDS + ")$");
    private static final Pattern NAV = Pattern.compile(
            "^(תנווט|נווט|תנווטי|נווטי|ניווט|תתחיל ניווט|התחל ניווט|תפעיל ניווט|הפעל ניווט|קח אותי|תיקח אותי|תקח אותי|קחי אותי|תיקחי אותי)"
                    + "( לי(?= ))?( בבקשה)?( אל| עד| ל-| ל)?\\s*(.+)$");
    private static final Pattern MAP_WORD = Pattern.compile("\\s*(במפה|במפות|על המפה|על גבי המפה|באפליקציית המפות|באפליקציית מפות)\\s*");
    private static final Pattern SHOW = Pattern.compile(
            "^(תראה|הראה|תראי|הראי|הצג|תציג|תציגי|הציגי|תמצא|מצא|תמצאי|מצאי|חפש|תחפש|חפשי|תחפשי|פתח|תפתח|פתחי|תפתחי)( לי(?= ))?( את)?\\s+(.+)$");
    private static final Pattern MAP_OF = Pattern.compile("^(תראה לי |הראה לי |פתח |תפתח )?(את )?(ה)?(מפה|מפת) (של |ל)?(.+)$");

    /** הבקשה כניווט/חיפוש במפה, או null אם זו לא בקשה כזו. */
    static Req parse(String t) {
        String s = t.trim();
        String app = null;
        Matcher v = VIA.matcher(s);
        if (v.find()) {
            app = pkgFor(v.group(3));
            s = s.substring(0, v.start()).trim();
        }
        Matcher m = NAV.matcher(s);
        if (m.find()) {
            String place = clean(MAP_WORD.matcher(m.group(5)).replaceAll(" "));
            // "נווט" לבד, "נווט הביתה" נשאר בלי מקום מוגדר - שואלים
            if (place.matches("^(ה)?(ניווט|מפה|מפות|הביתה|בית|הבית|בית שלי)?$")) place = "";
            return new Req(place, true, app);
        }
        boolean mapWord = MAP_WORD.matcher(s).find();
        if (mapWord && (m = SHOW.matcher(s)).find()) {
            String place = clean(MAP_WORD.matcher(m.group(4)).replaceAll(" "));
            if (place.length() == 0 || place.matches("^(ה)?(מפה|מפות|אפליקציה)$")) return null;
            return new Req(place, false, app);
        }
        if (mapWord && s.matches("^(איפה|היכן) (נמצא|נמצאת|נמצאים|זה|יש)\\s+.+")) {
            String place = clean(MAP_WORD.matcher(s.replaceFirst("^(איפה|היכן) (נמצא|נמצאת|נמצאים|זה|יש)\\s+", "")).replaceAll(" "));
            return place.length() == 0 ? null : new Req(place, false, app);
        }
        if ((m = MAP_OF.matcher(s)).find() && !m.group(6).matches("^(ה)?(אוטובוסים|קווים|רכבת).*")) {
            return new Req(clean(m.group(6)), false, app);
        }
        if (s.matches("^(תנווט|נווט|תנווטי|נווטי|ניווט|תתחיל ניווט|התחל ניווט|תפעיל ניווט|הפעל ניווט)$")) return new Req("", true, app);
        return null;
    }

    static String clean(String p) {
        return Navigate.cleanAddress(p.trim().replaceFirst("^(אל |עד |את )", "").replaceFirst("^(ה)?(כתובת|מקום|מיקום של) ", "")
                .replaceAll("\\s+", " ").trim());
    }

    static String pkgFor(String word) {
        String w = word.toLowerCase(Locale.ROOT);
        for (String[] a : APPS) for (String k : a[2].split("\\|")) if (k.equals(w)) return a[0];
        return null;
    }

    static String labelOf(String pkg) {
        for (String[] a : APPS) if (a[0].equals(pkg)) return a[1];
        return pkg;
    }

    /** geo:0,0?q=... - כל אפליקציות המפות מבינות את זה כחיפוש כתובת. */
    static String geoUri(String place) {
        return "geo:0,0?q=" + Uri.encode(place);
    }

    static boolean installed(Context c, String pkg) {
        try {
            c.getPackageManager().getPackageInfo(pkg, 0);
            return true;
        } catch (PackageManager.NameNotFoundException e) {
            return false;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** האפליקציה הראשונה מהרשימה שמותקנת, או null. */
    static String firstInstalled(Context c) {
        for (String[] a : APPS) if (installed(c, a[0])) return a[0];
        return null;
    }

    /** Intent לפתיחת המקום (או ניווט אליו) באפליקציה pkg. */
    static Intent intent(String pkg, String place, boolean navigate) {
        Intent i;
        String q = Uri.encode(place);
        if ("com.waze".equals(pkg)) {
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("https://waze.com/ul?q=" + q + (navigate ? "&navigate=yes" : "")));
        } else if (navigate && ("com.google.android.apps.maps".equals(pkg) || pkg.startsWith("net.osmand"))) {
            // OsmAnd ומפות Google מבינים google.navigation - מתחיל מסלול מהמיקום הנוכחי
            i = new Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=" + q));
        } else {
            // Organic Maps ו-MAPS.ME: חיפוש הכתובת; משם לוחצים "מסלול"
            i = new Intent(Intent.ACTION_VIEW, Uri.parse(geoUri(place)));
        }
        return i.setPackage(pkg).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    /** Intent כללי (בלי חבילה), אם יש במכשיר אפליקציה כלשהי שמבינה geo. */
    static Intent anyGeo(Context c, String place) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(geoUri(place))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            return i.resolveActivity(c.getPackageManager()) != null ? i : null;
        } catch (RuntimeException e) {
            return null;
        }
    }
}
