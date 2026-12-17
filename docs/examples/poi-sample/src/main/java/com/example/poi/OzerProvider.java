package com.example.poi;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

/**
 * ממשק "עוזר אישי", גרסה 1 (docs/assistant-app-integration.md).
 * הנתונים כאן ציבוריים (רשימת עסקים), אז עונים לכל פונה. לנתונים אישיים - needs_consent=true וסעיף 9.2.
 */
public class OzerProvider extends ContentProvider {
    private static final int API = 1;

    @Override public boolean onCreate() {
        return true; // לא טוענים כאן את המאגר: העוזר מחכה לתשובה
    }

    @Override public Bundle call(String method, String arg, Bundle extras) {
        Bundle out = new Bundle();
        out.putInt("api", API);
        if (extras == null) extras = new Bundle();
        try {
            if ("info".equals(method)) return ok(out, info());
            if ("search".equals(method)) {
                String text = extras.getString("text");
                if (text == null) text = arg; // בדיקה מ-adb: content call --method search --arg "..."
                if (text == null || text.trim().length() == 0) return fail(out, "bad_request", null);
                double lat = extras.containsKey("lat") ? extras.getDouble("lat") : Double.NaN;
                double lon = extras.containsKey("lon") ? extras.getDouble("lon") : Double.NaN;
                return ok(out, PoiSearch.search(text, extras.getString("q"), extras.getString("hint_what"),
                        extras.getString("hint_where"), lat, lon, extras.getInt("offset", 0), extras.getInt("limit", 10),
                        extras.getString("request_id")));
            }
            if ("item".equals(method)) {
                String id = extras.getString("id");
                if (id == null) id = arg;
                JSONObject item = PoiSearch.item(id);
                return item != null ? ok(out, item) : fail(out, "not_found", "לא מצאתי את המקום הזה.");
            }
            if ("vocab".equals(method)) return ok(out, PoiSearch.vocab(extras.getInt("limit", 500)));
            return fail(out, "unsupported", null);
        } catch (Throwable t) {
            return fail(out, "internal", "משהו השתבש בנקודות עניין.");
        }
    }

    private JSONObject info() throws Exception {
        String version = getContext().getPackageManager().getPackageInfo(getContext().getPackageName(), 0).versionName;
        return new JSONObject()
                .put("api", API)
                .put("name", "נקודות עניין")
                .put("version", version == null ? "1" : version)
                .put("domains", new JSONArray().put("poi"))
                .put("triggers", new JSONArray().put("איפה יש").put("איפה נמצא").put("איפה אפשר לקנות"))
                .put("examples", new JSONArray().put("איפה יש פיצה ברחוב חזון איש בבני ברק"))
                .put("wants_location", true)
                .put("has_item", true)
                .put("has_vocab", true);
    }

    private static Bundle ok(Bundle out, JSONObject data) {
        out.putBoolean("ok", true);
        out.putString("json", data.toString());
        return out;
    }

    private static Bundle fail(Bundle out, String error, String message) {
        out.putBoolean("ok", false);
        out.putString("error", error);
        if (message != null) out.putString("message", message);
        return out;
    }

    // ה-Provider משמש רק ל-call()
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
