package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * ממשק החיבור לארבע האפליקציות הנלוות (docs/ecosystem.md, פרק 2).
 * כל אפליקציה חושפת Provider בשם "<חבילה>.link", מוגן בהרשאת signature משותפת,
 * והפעולות עוברות ב-ContentResolver.call. נקרא רק מתהליכון הרקע ("brain") או מתהליכון משלו - לא מהממשק.
 */
final class Link {
    private Link() {}

    static final String PERMISSION = "il.ozerishi.permission.LINK";
    /** גרסת הממשק שהעוזר מכיר. אפליקציה עם api גבוה יותר - עדיין עובדת (api עולה רק כשמשהו נשבר, ואז מעדכנים כאן). */
    static final int API = 1;

    static final String CLOCK = "il.ozerishi.clock", NOTES = "il.ozerishi.notes", LUACH = "il.ozerishi.luach", RECORDER = "il.ozerishi.recorder";
    static final String[] PKGS = {CLOCK, NOTES, LUACH, RECORDER};
    static final String[] NAMES = {"שעון", "פנקס", "לוח", "מקליט"};
    /** מה כל אפליקציה מחליפה - באותו סדר. */
    static final String[] ORIGINALS = {"com.android.deskclock", "com.sprd.note", "com.sec.jewishcalendar", "com.android.soundrecorder"};
    static final String[] ORIGINAL_NAMES = {"השעון המקורי", "פנקס הפתקים המקורי", "הלוח העברי המקורי", "המקליט המקורי"};
    private static final String[] REPOS = {"ozer-clock-android", "ozer-notes-android", "ozer-luach-android", "ozer-recorder-android"};

    static int index(String pkg) {
        for (int i = 0; i < PKGS.length; i++) if (PKGS[i].equals(pkg)) return i;
        return -1;
    }

    static String name(String pkg) {
        int i = index(pkg);
        return i >= 0 ? NAMES[i] : pkg;
    }

    /** דף ההורדה (הגרסה האחרונה ב-GitHub). */
    static String downloadUrl(String pkg) {
        return "https://github.com/YairDaniel11/" + REPOS[index(pkg)] + "/releases/latest";
    }

    // ---------- מצב ----------

    static boolean installed(Context c, String pkg) {
        return info(c, pkg) != null;
    }

    static PackageInfo info(Context c, String pkg) {
        try {
            return c.getPackageManager().getPackageInfo(pkg, 0);
        } catch (PackageManager.NameNotFoundException e) {
            return null;
        } catch (Throwable t) {
            return null;
        }
    }

    static String version(Context c, String pkg) {
        PackageInfo p = info(c, pkg);
        return p == null ? null : p.versionName;
    }

    /**
     * האפליקציה מותקנת וחושפת את ממשק החיבור (בלי לפנות אליה - בדיקה זולה במנהל החבילות).
     * גרסה ישנה בלי Provider - false, והעוזר נופל למנגנון הפנימי שלו.
     */
    static boolean available(Context c, String pkg) {
        try {
            return c.getPackageManager().resolveContentProvider(pkg + ".link", 0) != null;
        } catch (Throwable t) {
            return false;
        }
    }

    static Intent launch(Context c, String pkg) {
        try {
            return c.getPackageManager().getLaunchIntentForPackage(pkg);
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------- קריאה ----------

    /** תשובה של קריאה אחת. ok=false עם error בעברית שאפשר להקריא כמו שהוא. */
    static final class Result {
        final boolean ok;
        final String error;
        final Bundle data;

        Result(boolean ok, String error, Bundle data) {
            this.ok = ok;
            this.error = error;
            this.data = data != null ? data : new Bundle();
        }

        /** המתודה לא קיימת בגרסה המותקנת. */
        boolean unsupported() {
            return !ok && "unsupported".equals(error);
        }

        String str(String k) {
            return data.getString(k);
        }

        long num(String k) {
            Object o = data.get(k);
            if (o instanceof Number) return ((Number) o).longValue();
            if (o instanceof String) {
                try {
                    return Long.parseLong((String) o);
                } catch (NumberFormatException ignored) {
                }
            }
            return 0;
        }

        /** הרשימה שבשדה json (מערך של אובייקטים). ריקה אם אין. */
        List<JSONObject> list() {
            List<JSONObject> out = new ArrayList<>();
            String j = data.getString("json");
            if (j == null) return out;
            try {
                JSONArray a = new JSONArray(j);
                for (int i = 0; i < a.length(); i++) {
                    JSONObject o = a.optJSONObject(i);
                    if (o != null) out.add(o);
                }
            } catch (Throwable ignored) {
            }
            return out;
        }

        /** הודעת שגיאה להצגה (unsupported -> הסבר שצריך לעדכן). */
        String message(String pkg) {
            if (unsupported()) return "הפעולה הזו לא קיימת בגרסה של ה" + name(pkg) + " שמותקנת. כדאי לעדכן אותה.";
            return error != null && error.length() > 0 ? error : "ה" + name(pkg) + " לא ענה.";
        }
    }

    /** Bundle מזוגות מפתח-ערך: ("id", 5L, "text", "חלב"). */
    static Bundle args(Object... kv) {
        Bundle b = new Bundle();
        for (int i = 0; i + 1 < kv.length; i += 2) {
            String k = (String) kv[i];
            Object v = kv[i + 1];
            if (v == null) continue;
            if (v instanceof Integer) b.putInt(k, (Integer) v);
            else if (v instanceof Long) b.putLong(k, (Long) v);
            else if (v instanceof Boolean) b.putBoolean(k, (Boolean) v);
            else b.putString(k, v.toString());
        }
        return b;
    }

    static Result call(Context c, String pkg, String method, Bundle extras) {
        if (!installed(c, pkg)) return new Result(false, "ה" + name(pkg) + " לא מותקן.", null);
        Uri uri = Uri.parse("content://" + pkg + ".link");
        try {
            Bundle b = c.getContentResolver().call(uri, method, null, extras != null ? extras : new Bundle());
            if (b == null) return new Result(false, "ה" + name(pkg) + " לא ענה.", null);
            boolean ok = b.getBoolean("ok", false);
            String err = b.getString("error");
            if (!ok) Files.log("Link " + pkg + "/" + method + ": " + err);
            return new Result(ok, err, b);
        } catch (SecurityException e) {
            Files.log("Link " + pkg + "/" + method + ": " + e);
            return new Result(false, "ה" + name(pkg) + " חתום במפתח אחר, ולכן העוזר לא יכול להתחבר אליו. "
                    + "צריך להתקין אותו מהדף של העוזר ב-GitHub.", null);
        } catch (IllegalArgumentException e) {
            // אין Provider כזה (גרסה ישנה של האפליקציה)
            Files.log("Link " + pkg + "/" + method + ": " + e);
            return new Result(false, "unsupported", null);
        } catch (Throwable t) {
            Files.log("Link " + pkg + "/" + method + ": " + t);
            return new Result(false, "לא הצלחתי לפנות ל" + name(pkg) + ": " + t.getMessage(), null);
        }
    }

    /** מתודת החובה: api, version ו-summary ("3 שעונים פעילים"). */
    static Result ping(Context c, String pkg) {
        return call(c, pkg, "info", null);
    }

    // ---------- root: החלפת האפליקציה המקורית ----------

    static boolean hasSu() {
        String[] paths = {"/system/xbin/su", "/system/bin/su", "/sbin/su", "/su/bin/su", "/system/sbin/su", "/vendor/bin/su"};
        for (String p : paths) if (new File(p).exists()) return true;
        return false;
    }

    /** האם האפליקציה המקורית מותקנת ומופעלת. null = לא מותקנת. */
    static Boolean originalEnabled(Context c, int i) {
        try {
            return c.getPackageManager().getApplicationInfo(ORIGINALS[i], PackageManager.GET_DISABLED_COMPONENTS).enabled;
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * גיבוי הנתונים של המקורית ל-Ozer/originals/<חבילה> והשבתה (pm disable-user, בלי מחיקה).
     * הייבוא לאפליקציה החדשה - באפליקציה החדשה עצמה. מחזיר את היומן.
     */
    static String replaceOriginal(Context c, int i) {
        String pkg = ORIGINALS[i];
        File dest = new File(new File(Files.dataDir(c), "originals"), pkg);
        dest.mkdirs();
        String d = dest.getAbsolutePath();
        String script = "cp -r /data/data/" + pkg + "/databases '" + d + "/' 2>&1; "
                + "cp -r /data/data/" + pkg + "/shared_prefs '" + d + "/' 2>&1; "
                + "chmod -R 777 '" + d + "' 2>&1; "
                + "pm disable-user " + pkg + " 2>&1 || pm disable " + pkg + " 2>&1";
        return su(script);
    }

    static String restoreOriginal(int i) {
        return su("pm enable " + ORIGINALS[i] + " 2>&1");
    }

    private static String su(String script) {
        StringBuilder out = new StringBuilder();
        try {
            Process p = Runtime.getRuntime().exec(new String[]{"su", "-c", script});
            java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(p.getInputStream(), "UTF-8"));
            String line;
            while ((line = r.readLine()) != null) out.append(line).append('\n');
            int code = p.waitFor();
            out.append("(קוד יציאה ").append(code).append(")");
        } catch (Throwable t) {
            out.append("su נכשל: ").append(t.getMessage());
        }
        Files.log("root: " + script + "\n" + out);
        return out.toString().trim();
    }
}
