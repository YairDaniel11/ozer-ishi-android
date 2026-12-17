package il.ozerishi;

import android.content.Context;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * הודעה בוואטסאפ: "שלח בוואטסאפ לאבא שאני בדרך", "תכתוב בווטסאפ לרחל שאני מגיע", "וואטסאפ לאמא שאני מאחר".
 * עד עכשיו בקשה כזו נשלחה כ-SMS (או נרשמה כפתק). אין דרך לשלוח בוואטסאפ בלי המשתמש: פותחים את השיחה בוואטסאפ
 * עם ההודעה כבר כתובה, ונשאר ללחוץ שם על "שלח". לפני כן - אישור כמו ב-SMS. בלי וואטסאפ במכשיר מציעים SMS.
 * החלק הטהור (זיהוי, מספר בינלאומי, כתובת) כאן; הנעילה והאישור ב-AssistantPeople.whatsapp.
 */
final class WhatsApp {
    private WhatsApp() {
    }

    static final String[] PACKAGES = {"com.whatsapp", "com.whatsapp.w4b"};

    /** המילה וואטסאפ בכל הכתיבים, עם ב/ל/מ צמודה ו"הודעת" לפניה. */
    private static final Pattern WORD = Pattern.compile(
            "(?:^| )(?:(?:הודעת|הודעה ב|הודעה)[ -]?)?[בל]?-?(?:וואטסאפ|ווטסאפ|וואצאפ|ווצאפ|וואטספ|ווטספ|ואטסאפ|whatsapp)(?= |$)");
    /** אחרי הסרת המילה: פועל שליחה/כתיבה (אם יש), ואז "ל..." - הנמען והתוכן. */
    private static final Pattern SEND = Pattern.compile(
            "^(?:(?:שלח|תשלח|כתוב|תכתוב|תשלח לי|שלח לי)(?: (?:הודעה|הודעת|את|סמס|טקסט))*\\s+)?(?:ל-|אל |ל)\\s*(\\S.*)$");

    /** "לאבא שאני בדרך" (הנמען והתוכן) אם זו בקשה לשלוח בוואטסאפ, אחרת null. */
    static String request(String t) {
        if (t == null) return null;
        Matcher w = WORD.matcher(t);
        if (!w.find()) return null;
        String rest = (t.substring(0, w.start()) + " " + t.substring(w.end())).replaceAll("\\s+", " ").trim();
        Matcher m = SEND.matcher(rest);
        if (!m.find()) return null;
        // שאלות ("מה כתבו לי בווטסאפ") לא מגיעות לכאן: הן לא מתחילות בפועל שליחה או ב"ל"
        return m.group(1).trim();
    }

    /** מספר בינלאומי בלי + ("972501234567"), או null למספר קצר/לא תקין. */
    static String intl(String num) {
        if (num == null) return null;
        String d = num.replaceAll("[^0-9+]", "");
        if (d.startsWith("+")) d = d.substring(1);
        else if (d.startsWith("00")) d = d.substring(2);
        else if (d.startsWith("0")) d = "972" + d.substring(1);
        if (!d.matches("^[0-9]{9,15}$")) return null;
        return d;
    }

    /** הכתובת שפותחת בוואטסאפ שיחה עם המספר וההודעה כבר כתובה בה. */
    static String url(String intlNumber, String text) {
        String q;
        try {
            q = java.net.URLEncoder.encode(text == null ? "" : text, "UTF-8").replace("+", "%20");
        } catch (java.io.UnsupportedEncodingException e) {
            q = "";
        }
        return "https://api.whatsapp.com/send?phone=" + intlNumber + "&text=" + q;
    }

    /** החבילה של וואטסאפ שמותקנת במכשיר, או null. */
    /** לבדיקות בלבד: החבילה "המותקנת" (ב-JVM אין PackageManager). null = בודקים במכשיר. */
    static String testInstalled;

    static String installed(Context c) {
        if (testInstalled != null) return testInstalled;
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            if (pm == null) return null;
            for (String p : PACKAGES) {
                try {
                    pm.getPackageInfo(p, 0);
                    return p;
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    /** Intent (כ-URI, ל-Action.Kind.INTENT) שפותח את השיחה בוואטסאפ. */
    static String intent(String pkg, String intlNumber, String text) {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse(url(intlNumber, text)));
        i.setPackage(pkg);
        return AssistantBase.uri(i);
    }
}
