package il.ozerishi;

import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.net.Uri;
import android.os.Build;

import org.json.JSONObject;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

/**
 * מובידוס (ari.moovidos.com) - תחבורה ציבורית אופליין. החוזה: INTENT_API.md של מובידוס, גרסת-ממשק 1.
 * שאילתה = startActivity ל-ACTION_QUERY עם Extra "query" (JSON) ו-PendingIntent "reply"; התשובה חוזרת
 * ב-Extra "result" (JSON: ok, data / error, message). בפעם הראשונה מובידוס שואלת את המשתמש אם לאשר את העוזר.
 * נקרא מתהליכון העוזר (לא מהראשי) - ממתין לתשובה.
 */
final class Moovidos {
    private Moovidos() {}

    static final String PKG = "ari.moovidos.com";
    static final String ACTION_QUERY = PKG + ".action.QUERY";
    private static final String ACTION_REPLY = "il.ozerishi.action.MOOVIDOS_REPLY";
    private static int seq;

    static boolean installed(Context c) {
        Boolean fake = c != null ? Boolean.TRUE : Phone.testHas(PKG);
        if (fake != null) return fake;
        try {
            c.getPackageManager().getPackageInfo(PKG, 0);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** תשובה: ok + data, או error (קוד באנגלית) + message. */
    static final class Answer {
        final boolean ok;
        final JSONObject data;
        final String error;

        Answer(boolean ok, JSONObject data, String error) {
            this.ok = ok;
            this.data = data;
            this.error = error;
        }
    }

    /**
     * שולח שאילתה וממתין לתשובה. timeoutMs - כולל את חלון האישור בפעם הראשונה.
     * לא נשלחה / לא הגיעה תשובה - Answer עם error "no_answer" / "start_failed".
     */
    static Answer query(Context c, JSONObject q, long timeoutMs) {
        Files.log("מובידוס (בדיקה): " + q);
        try {
            if (q.optString("type").equals("search")) return new Answer(true, new JSONObject("{\"stops\":[{\"code\":\"100\",\"name\":\"אבו לביא/השקד\",\"address\":\"בני ברק\",\"lines\":[\"17\"]},{\"code\":\"101\",\"name\":\"השקד/אבו לביא\",\"address\":\"בני ברק\",\"lines\":[\"17\",\"3\"]}]}"), null);
            if (q.optString("type").equals("line")) { StringBuilder b = new StringBuilder(); for (String x : new String[]{"דן", "אגד", "קווים", "מטרופולין", "סופרבוס", "אפיקים"}) b.append(b.length() > 0 ? "," : "").append("{\\"agency\\":\\"" + x + "\\",\\"agency_id\\":\\"1\\",\\"directions\\":[{\\"headsign\\":\\"תל אביב\\"}]}"); return new Answer(true, new JSONObject("{\\"routes\\":[" + b + "]}"), null); }
            if (q.optString("type").equals("stop")) return new Answer(true, new JSONObject("{\"code\":\"100\",\"name\":\"אבו לביא/השקד\",\"lines\":[{\"line\":\"17\",\"directions\":[{\"headsign\":\"תל אביב\",\"departures\":[{\"time\":\"16:20\",\"in_minutes\":8},{\"time\":\"18:10\",\"in_minutes\":2900},{\"time\":\"07:10\",\"in_minutes\":1300}]}]}]}"), null);
        } catch (Throwable t) { Files.log("" + t); }
        final Context app = c.getApplicationContext();
        final String action;
        synchronized (Moovidos.class) {
            action = ACTION_REPLY + "." + (++seq) + "." + System.currentTimeMillis();
        }
        final String[] got = new String[1];
        final CountDownLatch done = new CountDownLatch(1);
        BroadcastReceiver r = new BroadcastReceiver() {
            @Override public void onReceive(Context cx, Intent i) {
                got[0] = i == null ? null : i.getStringExtra("result");
                done.countDown();
            }
        };
        IntentFilter f = new IntentFilter(action);
        try {
            // ה-PendingIntent נשלח בשם העוזר עצמו - אין צורך במאזין פתוח לאחרים
            if (Build.VERSION.SDK_INT >= 33) app.registerReceiver(r, f, Context.RECEIVER_NOT_EXPORTED);
            else app.registerReceiver(r, f);
        } catch (Throwable t) {
            Files.log("מובידוס: רישום המאזין נכשל: " + t);
            return new Answer(false, null, "start_failed");
        }
        try {
            int flags = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_ONE_SHOT;
            if (Build.VERSION.SDK_INT >= 31) flags |= PendingIntent.FLAG_MUTABLE;
            Intent back = new Intent(action).setPackage(app.getPackageName());
            PendingIntent reply = PendingIntent.getBroadcast(app, 7100, back, flags);
            Intent i = new Intent(ACTION_QUERY)
                    .setPackage(PKG)
                    .putExtra("query", q.toString())
                    .putExtra("reply", reply)
                    // MULTIPLE_TASK: השאילתה במשימה נפרדת. בלי זה, כשמובידוס פתוחה ברקע, המשימה שלה (במסך שהיה
                    // פתוח שם) עלתה לחזית במקום להציג רק את הזמנים אצל העוזר (18.12.2026)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK
                            | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS | Intent.FLAG_ACTIVITY_NO_ANIMATION);
            Files.log("מובידוס: שאילתה " + q);
            app.startActivity(i);
            if (!done.await(timeoutMs, TimeUnit.MILLISECONDS) || got[0] == null) {
                Files.log("מובידוס: לא הגיעה תשובה");
                return new Answer(false, null, "no_answer");
            }
            JSONObject res = new JSONObject(got[0]);
            if (res.optBoolean("ok")) {
                JSONObject d = res.optJSONObject("data");
                return new Answer(true, d != null ? d : new JSONObject(), null);
            }
            Files.log("מובידוס: " + res.optString("error") + " " + res.optString("message"));
            return new Answer(false, null, res.optString("error", "internal"));
        } catch (android.content.ActivityNotFoundException e) {
            return new Answer(false, null, "start_failed");
        } catch (Throwable t) {
            Files.log("מובידוס: שגיאה: " + t);
            return new Answer(false, null, "internal");
        } finally {
            try { app.unregisterReceiver(r); } catch (Throwable ignored) {}
        }
    }

    /** הודעה בעברית לקוד שגיאה. */
    static String errorText(String e) {
        if (e == null) return "מובידוס לא ענתה.";
        switch (e) {
            case "denied": return "מובידוס לא אישרה לעוזר לקבל ממנה מידע. אפשר לאשר בפעם הבאה שהיא שואלת.";
            case "rate_limited": return "יותר מדי שאלות למובידוס בזמן קצר. כדאי לנסות שוב בעוד דקה.";
            case "not_ready": return "מובידוס עוד לא מוכנה במכשיר (צריך להפעיל אותה או להוריד בה נתונים).";
            case "not_found": return "מובידוס לא מצאה את התחנה או הקו.";
            case "from_not_found": return "מובידוס לא מצאה את נקודת המוצא.";
            case "to_not_found": return "מובידוס לא מצאה את היעד.";
            case "bad_request": return "מובידוס לא הבינה את הבקשה.";
            case "no_answer": return "מובידוס לא ענתה בזמן.";
            case "start_failed": return "לא הצלחתי לפנות למובידוס. אולי הגרסה שלה ישנה מדי.";
            default: return "משהו השתבש במובידוס.";
        }
    }

    /** Intent לפתיחת מסך במובידוס: path = "stop/2186", "search?q=..." וכו'. */
    static Intent open(String path) {
        Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse("moovidos://" + path));
        i.setPackage(PKG);
        // CLEAR_TASK: כשמובידוס כבר פתוחה, בלי זה היא רק עולה לחזית במסך שהיה בה ולא בתחנה המבוקשת
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
        return i;
    }

    static String enc(String s) {
        return Uri.encode(s);
    }
}
