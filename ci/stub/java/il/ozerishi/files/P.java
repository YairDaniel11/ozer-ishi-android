package il.ozerishi.files;
import android.content.*; import android.database.Cursor; import android.net.Uri; import android.os.Bundle;
/** בדיקה בלבד: עונה לפי LINK.md, עם נתונים מומצאים. הבקשה הראשונה ל-space עונה "עוד סופר". */
public class P extends ContentProvider {
    int n;
    @Override public boolean onCreate() { return true; }
    @Override public Bundle call(String m, String arg, Bundle x) {
        Bundle b = new Bundle(); b.putInt("api", 1); b.putBoolean("ok", true);
        if (m.equals("info")) { b.putString("version", "1.0"); b.putString("summary", "s"); b.putBoolean("granted", true); b.putStringArray("abilities", new String[]{"space", "kind", "folder", "folders", "open", "delete"}); }
        else if (m.equals("space")) {
            if (n++ == 0) { b.putBoolean("ok", false); b.putBoolean("wait", true); b.putString("error", "סופר עכשיו. אפשר לשאול שוב בעוד דקה."); return b; }
            b.putString("say", "תפוס 11.2 ג'יגה ופנוי 2.1 ג'יגה. הכי הרבה מקום: סרטונים 4.3 ג'יגה, תמונות 1.9 ג'יגה.");
            b.putString("json", "{\"storages\":[{\"name\":\"זיכרון הטלפון\",\"kinds\":[{\"kind\":\"VIDEO\",\"title\":\"סרטונים\",\"bytes\":4,\"size\":\"4.3 ג'יגה\"},{\"kind\":\"IMAGE\",\"title\":\"תמונות\",\"bytes\":2,\"size\":\"1.9 ג'יגה\"}]}]}"); b.putString("open", "space"); }
        else if (m.equals("kind")) { b.putString("say", "KIND " + x.getString("kind")); b.putString("json", "{}"); b.putString("open", "kind"); b.putString("open_text", x.getString("kind")); }
        else if (m.equals("folder")) { b.putString("say", "FOLDER " + x.getString("name")); b.putString("open", "folder"); b.putString("open_path", "/sdcard/Download"); }
        else if (m.equals("folders")) { b.putString("say", "FOLDERS " + x.getInt("count")); b.putString("json", "{\"folders\":[{\"name\":\"Download\",\"path\":\"/sdcard/Download\",\"bytes\":9,\"size\":\"2 ג'יגה\"}]}"); b.putString("open", "folders"); }
        else if (m.equals("photos")) { String t = x.getString("text");
            if (t.equals("כלב") || t.equals("משה עם כלב")) { b.putString("say", "מצאתי תמונה אחת עם " + t + "."); b.putString("json", "{\"count\":1,\"files\":[\"" + android.os.Environment.getExternalStorageDirectory() + "/DCIM/Camera/IMG_1.jpg\"]}"); b.putString("open", "photos"); b.putString("open_text", t); }
            else if (t.equals("חתול")) { b.putBoolean("ok", false); b.putString("error", "הזיהוי בתמונות עוד לא הופעל."); }
            else { b.putString("say", "לא מצאתי."); b.putString("json", "{\"count\":0,\"files\":[]}"); } }
        else { b.putBoolean("ok", false); b.putString("error", "unsupported"); }
        return b;
    }
    @Override public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
    @Override public String getType(Uri u) { return null; }
    @Override public Uri insert(Uri u, ContentValues v) { return null; }
    @Override public int delete(Uri u, String s, String[] a) { return 0; }
    @Override public int update(Uri u, ContentValues v, String s, String[] a) { return 0; }
}
