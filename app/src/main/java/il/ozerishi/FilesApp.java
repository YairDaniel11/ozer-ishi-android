package il.ozerishi;

import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import il.ozerishi.AssistantBase.Action;
import il.ozerishi.AssistantBase.Reply;

/**
 * האפליקציה "מנהל הקבצים" (il.ozerishi.files), מרחוק: "מה תופס לי מקום?" נספר אצלה, והעוזר מקריא ופותח בה את הרשימה.
 * הממשק: docs/link-files.md. הכול לקריאה בלבד, ורק בין אפליקציות שחתומות באותו מפתח (Link).
 * לפני כל בקשה נבדק שהגרסה המותקנת יודעת אותה (abilities).
 */
final class FilesApp {
    private FilesApp() { }

    static final String PKG = "il.ozerishi.files", NAME = "מנהל הקבצים";

    /** ability = שם היכולת, method = null כשרק פותחים מסך. */
    static final class Req {
        final String ability, method, key, value, open;

        Req(String ability, String method, String key, String value, String open) {
            this.ability = ability;
            this.method = method;
            this.key = key;
            this.value = value;
            this.open = open;
        }

        @Override public String toString() {
            return ability + (value == null ? "" : " " + value) + (open == null ? "" : " open=" + open);
        }
    }

    private static final String TAIL = "(?: (?:בטלפון|במכשיר|בזיכרון|בכרטיס|אצלי|הכי הרבה|הכי הרבה מקום|שלי|עכשיו|בבקשה))*$";
    private static final Pattern SPACE = Pattern.compile("^(?:(?:תבדוק|בדוק|תגיד|תראה|הצג|תציג)(?: לי)? )?(?:מה (?:תופס|תופסת|תופסים|אוכל|ממלא|מילא|גוזל)(?: לי)?(?: את)?(?: (?:כל )?ה?(?:מקום|זיכרון|זכרון|כרטיס|אחסון|דיסק|טלפון))?"
            + "|(?:לאן|על מה|איפה) הלך(?: לי)?(?: כל)? ה?(?:מקום|זיכרון|אחסון)|למה (?:הטלפון|הזיכרון|הזכרון|הכרטיס|האחסון) מלא|מי תופס(?: לי)?(?: את)? ה?מקום"
            + "|(?:נתח|תנתח|לנתח|ניתוח)(?: לי)?(?: את)?(?: של)? ה?(?:דיסק|אחסון|זיכרון|זכרון|כרטיס|מקום))" + TAIL);
    private static final Pattern HOW = Pattern.compile("^(?:כמה (?:מקום |זיכרון )?(?:תופס|תופסת|תופסים|תופסות)(?: לי)?|כמה (?:שוקלים|שוקלות|שוקלת)|מה הגודל של|מה גודל)(?: כל)? (.+?)" + TAIL);
    private static final Pattern FOLDERS = Pattern.compile("^(?:(?:הצג|תציג|תראה|הראה)(?: לי)?(?: את)? |אילו |איזה |איזו |מה |מהן )?ה?תיקיות (?:ה?(?:הכי )?גדולות(?: ביותר)?|שתופסות(?: הכי)? הרבה(?: מקום)?|לפי גודל|תופסות(?: הכי)? הרבה(?: מקום)?)" + TAIL);
    private static final Pattern TWINS = Pattern.compile("^(?:(?:הצג|תציג|תראה|הראה|חפש|תחפש|מצא|תמצא|יש)(?: לי)?(?: את)? )?ה?(?:קבצים|תמונות|סרטונים) ה?(?:כפולים|כפולות)" + TAIL);
    private static final Pattern OLD = Pattern.compile("^(?:(?:הצג|תציג|תראה|הראה|חפש|תחפש|מצא|תמצא)(?: לי)?(?: את)? )ה?קבצים ה?ישנים" + TAIL);
    private static final Pattern FOLDER = Pattern.compile("^ה?(?:תיקיית|תיקית|תיקיה|תיקייה|תקייה) (.+)$");
    private static final String[][] KINDS = {{"תמונות|צילומים", "IMAGE"}, {"סרטונים|סרטים|וידאו|וידיאו", "VIDEO"}, {"שירים|מוזיקה|הקלטות|קובצי שמע|קבצי שמע", "AUDIO"},
            {"מסמכים|קובצי pdf|קבצי pdf", "DOC"}, {"קובצי ה?התקנה|קבצי ה?התקנה|apk", "APK"}, {"קבצים דחוסים|קובצי zip|קבצי zip", "ARCHIVE"}};

    /** null = לא בקשה כזו. */
    static Req parse(String t) {
        t = t.trim();
        if (SPACE.matcher(t).matches()) return new Req("space", "space", null, null, null);
        if (FOLDERS.matcher(t).matches()) return new Req("folders", "folders", "count", "8", null);
        if (TWINS.matcher(t).matches()) return new Req("open", null, null, null, "twins");
        if (OLD.matcher(t).matches()) return new Req("open", null, null, null, "old");
        Matcher m = HOW.matcher(t);
        if (!m.matches()) return null;
        String what = m.group(1).trim();
        for (String[] k : KINDS) if (what.matches("ה?(?:" + k[0] + ")")) return new Req("kind", "kind", "kind", k[1], null);
        m = FOLDER.matcher(what);
        return m.matches() ? new Req("folder", "folder", "name", m.group(1).trim(), null) : null;
    }

    static Reply handle(Assistant as, String t, String raw) {
        Req q = parse(t);
        if (q == null) return null;
        Context c = as.ctx;
        Files.log(NAME + ": " + q.ability);
        if (!Link.installed(c, PKG)) {
            // עוד אין קישור ציבורי להורדה, ולכן רק אומרים שהיא נדרשת
            Reply r = AssistantBase.fail("לזה צריך את האפליקציה \"" + NAME + "\", והיא לא מותקנת בטלפון.");
            r.sure = true;
            return r;
        }
        Link.Result info = Link.call(c, PKG, "info", null);
        if (!info.ok) return bad(info);
        String[] can = info.data.getStringArray("abilities");
        if (can == null || !Arrays.asList(can).contains(q.ability)) return AssistantBase.fail("הגרסה של " + NAME + " שמותקנת עוד לא יודעת לעשות את זה. כדאי לעדכן אותה.");
        if (q.method == null) {
            Reply r = new Reply("פותח ב" + NAME + ".");
            return r.act(Action.Kind.INTENT, null, AssistantBase.uri(open(q.open, null, null)));
        }
        android.os.Bundle args = new android.os.Bundle();
        if ("count".equals(q.key)) args.putInt("count", Integer.parseInt(q.value));
        else if (q.key != null) args.putString(q.key, q.value);
        Link.Result x = Link.call(c, PKG, q.method, args);
        if (!x.ok) {
            if (x.data.getBoolean("wait")) {
                Reply r = new Reply(x.error == null ? NAME + " סופר עכשיו. אפשר לשאול שוב בעוד דקה." : x.error);
                r.title = NAME;
                return r.act(Action.Kind.ASK, "לשאול שוב", raw.trim());
            }
            Reply r = bad(x);
            // בלי אישור לקבצים: האישור ניתן באפליקציה עצמה
            if (!info.data.getBoolean("granted", true)) r.act(Action.Kind.INTENT, "פתיחת " + NAME, AssistantBase.uri(Link.launch(c, PKG)));
            return r;
        }
        return card(q, x);
    }

    /** התשובה של מנהל הקבצים ככרטיס: פס, שורות וכפתור פתיחה. */
    private static Reply card(Req q, Link.Result x) {
        String say = x.str("say");
        Reply r = new Reply(say == null ? "" : Downloads.sizes(say));
        r.title = NAME;
        r.speech = say;
        for (String[] row : rows(q.method, x.str("json"))) {
            Action a = new Action(Action.Kind.INTENT, row[0], AssistantBase.uri(open(row[1], row[2], row[3])));
            a.side = row[4];
            a.part = Integer.parseInt(row[5]);
            r.choices.add(a);
        }
        // "מה תופס לי מקום": הפס והשורות אומרים את הכול, ולכן המשפט הארוך רק מוקרא
        r.bars.putAll(bars(q.method, x.str("json")));
        if (!r.bars.isEmpty() && !r.choices.isEmpty()) r.text = "מה תופס את המקום:";
        if (x.str("open") != null) r.act(Action.Kind.INTENT, "הצג ב" + NAME, AssistantBase.uri(open(x.str("open"), x.str("open_text"), x.str("open_path"))));
        return r;
    }

    /** תשובה לחיפוש תמונות לפי מי או מה שמצולם. files ריק = לא נמצא; error = למה אי אפשר (למשל שהזיהוי לא הופעל שם). */
    static final class Photos {
        final List<java.io.File> files = new ArrayList<>();
        String say, error;
        Intent open;
    }

    private static final Pattern PHOTO = Pattern.compile("^.*?ה?(?:תמונות|תמונה|צילומים|צילום)(?: (?:שיש|שמופיע|שמופיעה|שמופיעים|שרואים))?(?: (?:בהן|בה|בהם))?(?: (?:של|עם|את))? (.+)$");

    static String photoText(String t) {
        Matcher m = PHOTO.matcher(t.trim());
        return m.matches() ? m.group(1).trim() : "";
    }

    /** null = מנהל הקבצים לא מותקן, או שהגרסה שלו לא מכירה את החיפוש הזה. */
    static Photos photos(Context c, String text) {
        if (text.length() == 0 || !Link.available(c, PKG)) return null;
        Link.Result x = Link.call(c, PKG, "photos", Link.args("text", text));
        if (x.unsupported()) return null;
        Photos p = new Photos();
        if (!x.ok) {
            p.error = x.error;
            return p;
        }
        p.say = x.str("say");
        for (String f : paths(x.str("json"))) {
            java.io.File g = new java.io.File(f);
            if (g.isFile()) p.files.add(g);
        }
        if (p.say == null) p.say = "מצאתי " + p.files.size() + " תמונות:";
        if (x.str("open") != null) p.open = open(x.str("open"), x.str("open_text"), x.str("open_path"));
        return p;
    }

    static List<String> paths(String json) {
        List<String> out = new ArrayList<>();
        try {
            JSONArray a = new JSONObject(json == null ? "{}" : json).optJSONArray("files");
            for (int i = 0; a != null && i < a.length(); i++) if (a.optString(i).startsWith("/")) out.add(a.optString(i));
        } catch (Exception e) {
            Files.log(NAME + ": " + e);
        }
        return out;
    }

    private static Reply bad(Link.Result x) {
        return AssistantBase.fail(x.unsupported() ? "הגרסה של " + NAME + " שמותקנת עוד לא יודעת לעשות את זה. כדאי לעדכן אותה."
                : x.error != null && x.error.length() > 0 ? x.error.replace(PKG, NAME) : NAME + " לא ענה.");
    }

    static Intent open(String what, String text, String path) {
        Intent i = new Intent("il.ozerishi.files.action.OPEN").setPackage(PKG).putExtra("open", what)
                // בלי CLEAR_TOP, כשהמסך כבר פתוח מבקשה קודמת אנדרואיד רק מחזיר אותו לחזית, עם הבקשה הישנה
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        if (text != null) i.putExtra("text", text);
        if (path != null) i.putExtra("path", path);
        return i;
    }

    /** הפסים של כמה תפוס בכל אחסון: "תפוס 11.2 ג'יגה, פנוי 2.1 ג'יגה" -> אחוז. */
    static java.util.Map<String, Integer> bars(String method, String json) {
        java.util.Map<String, Integer> out = new java.util.LinkedHashMap<>();
        if (!method.equals("space") || json == null) return out;
        try {
            JSONArray st = new JSONObject(json).optJSONArray("storages");
            for (int i = 0; st != null && i < st.length(); i++) {
                JSONObject s = st.getJSONObject(i);
                long total = s.optLong("total"), free = s.optLong("free");
                if (total <= 0 || free < 0 || free > total) continue;
                out.put((st.length() > 1 ? s.optString("name") + "\n" : "") + Downloads.sizes("תפוס " + il.ozerishi.files.engine.Tally.size(total - free) + ", פנוי " + il.ozerishi.files.engine.Tally.size(free)),
                        (int) Math.round((total - free) * 100.0 / total));
            }
        } catch (Exception e) {
            Files.log(NAME + ": " + e);
        }
        return out;
    }

    /** שורות לכרטיס: {טקסט, open, text, path, הערך שבצד השני, החלק מהשורה הגדולה ביותר 0-100}. בלי שורות ריקות; json שלא מובן = בלי שורות, והמשפט נשאר. */
    static List<String[]> rows(String method, String json) {
        List<String[]> out = new ArrayList<>();
        if (json == null) return out;
        try {
            JSONObject o = new JSONObject(json);
            if (method.equals("space")) {
                JSONArray st = o.optJSONArray("storages");
                for (int i = 0; st != null && i < st.length(); i++) {
                    JSONObject s = st.getJSONObject(i);
                    JSONArray k = s.optJSONArray("kinds");
                    long max = s.optLong("rest");
                    for (int j = 0; k != null && j < k.length(); j++) max = Math.max(max, k.getJSONObject(j).optLong("bytes"));
                    String pre = st.length() > 1 ? s.optString("name") + ": " : "";
                    long rest = s.optLong("rest");
                    for (int j = 0; k != null && j < k.length(); j++) {
                        JSONObject x = k.getJSONObject(j);
                        long b = x.optLong("bytes");
                        if (rest > 0 && rest >= b) {
                            out.add(row(pre + "אפליקציות ומערכת", il.ozerishi.files.engine.Tally.size(rest), rest, max, "apps", null, null));
                            rest = 0;
                        }
                        if (b > 0) out.add(row(pre + x.optString("title"), x.optString("size"), b, max, "kind", x.optString("kind"), null));
                    }
                    if (rest > 0) out.add(row(pre + "אפליקציות ומערכת", il.ozerishi.files.engine.Tally.size(rest), rest, max, "apps", null, null));
                }
            } else if (method.equals("folders")) {
                JSONArray f = o.optJSONArray("folders");
                long max = 0;
                for (int i = 0; f != null && i < f.length(); i++) max = Math.max(max, f.getJSONObject(i).optLong("bytes"));
                for (int i = 0; f != null && i < f.length(); i++) {
                    JSONObject x = f.getJSONObject(i);
                    out.add(row(x.optString("name"), x.optString("size"), x.optLong("bytes"), max, "folder", null, x.optString("path")));
                }
            }
        } catch (Exception e) {
            Files.log(NAME + ": " + e);
        }
        return out;
    }

    private static String[] row(String name, String size, long bytes, long max, String open, String text, String path) {
        size = Downloads.sizes(size);
        return new String[]{name + "  ·  " + size, open, text, path, size, String.valueOf(max <= 0 ? 0 : (int) Math.max(1, Math.round(bytes * 100.0 / max)))};
    }
}
