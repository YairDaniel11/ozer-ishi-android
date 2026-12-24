package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "שמירת סדרים" (il.ozerishi.sedarim): "סדר ב", "הגעתי לסדר א בתשע ועשרה", "יצאתי מסדר ב", "מה רשום היום בסדרים".
 * החוזה - docs/ecosystem.md, פרק 2. בקשה נרשמת רק כשכל המילים שבה מוכרות: "סדר נשים", "ליל הסדר" ו"בסדר" אינם רישום.
 * החלק הטהור (parse, pick) נבדק ב-SedarimTest.
 */
final class Sedarim {
    private Sedarim() {
    }

    static final String PKG = "il.ozerishi.sedarim", NAME = "שמירת סדרים";

    enum Kind { ARRIVE, LEAVE, BACK, TODAY, UNDO, ABSENT, STUDY, PAY }

    static final class Req {
        Kind kind;
        /** 0 = א, 1 = ב...; -1 = לא נאמר, או שנאמר חלק יום. */
        int index = -1;
        /** "בוקר", "צהריים", "ערב" או null. */
        String part;
        /** "HH:mm", או null = עכשיו. */
        String time;
        boolean excused;
        /** "איחור רבע שעה": כמה דקות אחרי תחילת הסדר. 0 = לא נאמר. */
        int late;
        /** STUDY: "today" / "yesterday" / "week" / "month". PAY: "month" / "last_month". */
        String period;
        /** PAY: שם הכולל כפי שנאמר, או null = כל הכוללים. */
        String kollel;
        /** רק "סדר ב", בלי פועל. */
        boolean bare;
    }

    private static final String[] LETTERS = {"א|אלף|ראשון|הראשון", "ב|בי|בית|בט|שני|השני", "ג|גימל|שלישי|השלישי", "ד|דלת|רביעי|הרביעי"};
    private static final Pattern SEDER = Pattern.compile("(?:^|(?<= ))(?:[ושל]?[בלמה]|לה|בה|מה|ש|ו)?סדר ("
            + LETTERS[0] + "|" + LETTERS[1] + "|" + LETTERS[2] + "|" + LETTERS[3] + "|(?:ה)?בוקר|(?:אחר |אחרי )?(?:ה)?צהריי?ם|(?:ה)?ערב)(?= |$)");
    private static final Set<String> ARRIVE = set("הגעתי הגעה ההגעה נכנסתי כניסה באתי התחלתי הגענו שהגעתי שנכנסתי שבאתי הייתי נוכח נוכחות");
    private static final Set<String> LEAVE = set("יצאתי יציאה היציאה סיימתי גמרתי עזבתי שיצאתי שסיימתי הלכתי");
    private static final Set<String> BACK = set("חזרתי חזרה חזרנו שחזרתי מההפסקה");
    private static final Set<String> LATE = set("איחרתי איחור באיחור שאיחרתי מאחר");
    private static final Set<String> EXCUSED = set("מאושר מאושרת באישור מוצדק מוצדקת אושר ההסעה הסעה בהסעה מההסעה");
    private static final Set<String> ABSENT = set("חיסרתי חיסור נעדרתי החסרתי הפסדתי");
    private static final Set<String> FILL = set("לי את תרשום רשום תרשמי תכתוב כתוב תסמן סמן תדווח דווח תוסיף תכניס לדווח בבקשה עכשיו כעת זה הוא היה היום של על עם בגלל אני כבר רק הרגע ממש שוב");

    private static final Set<String> STUDY = set("סכם תסכם סיכום תעשה חשב תחשב תגיד תראה הצג תציג כמה מה מהו מהן לי את סך הסך סכום כל הכל הכול הכולל בסך כולל שעות השעות שעה זמן הזמן לימוד הלימוד לימודים "
            + "למדתי שלמדתי היום השבוע החודש אתמול בפועל עד עכשיו של בסדרים הסדרים בכל אני יש היה היו בשמירת סדרים ביחד יחד נטו");
    private static final Pattern PAY = Pattern.compile("^(?:אז )?(?:כמה|מה|מהו|תגיד|חשב|תחשב|סכם|תסכם|תראה|הצג|תציג|צפי)(?= )"),
            GET = Pattern.compile("(?:^| )(?:לקבל|אקבל|מקבל|שאקבל|מגיע|יגיע|יוצא|יצא|מרוויח|ארוויח|ירד|צפי|הצפי|תשלום|התשלום|משכורת|המשכורת|מלגה|המלגה|מלגת|מילגה|המילגה|שכר|השכר)(?= |$)"),
            KOLLEL = Pattern.compile("(?:^| )(?:ב|מ|מה|ל|ה|של ה)?(כוללים|כולל)(?= |$)(.*)$"),
            WHEN_PAY = Pattern.compile("(?:^| )(?:ב?ה?חודש (?:שעבר|הקודם|הזה|הנוכחי)|החודש|עד עכשיו|עד היום|היום|סך הכל|בסך הכל|לי|שלי|אני|אמור|אמורה|ביחד|יחד|לקבל|כסף)(?= |$)");

    private static Set<String> set(String s) {
        return new HashSet<>(Arrays.asList(s.split(" ")));
    }

    /** t = אחרי normalize. question = הבקשה נגמרה בסימן שאלה. null = לא על שמירת סדרים. */
    static Req parse(String t, boolean question, Calendar now) {
        t = t.replaceAll("['\"]", "").replaceAll("[,.]+(?= |$)", "").replaceAll("\\s+", " ").trim();
        boolean app = t.matches(".*(?:שמירת (?:ה)?סדרים|(?<![א-ת])[בלמ]?(?:ה)?סדרים(?![א-ת])).*");
        Req r = new Req();
        if (t.matches("^(?:תבטל|בטל|ביטול|תמחק|מחק)(?: את)?(?: כל)? .*")) {
            Matcher m = SEDER.matcher(t);
            boolean named = m.find();
            if (!named && !app || !t.matches(".*(?:רישום|הגעה|יציאה|כניסה).*")) return null;
            r.kind = Kind.UNDO;
            if (named) where(r, m.group(1));
            return r;
        }
        if (app && t.matches("^(?:מה|מתי|תראה|תציג|הצג|הראה|האם|איזה|אילו).*(?:רשום|נרשם|רשמתי|רשומים|הגעתי|יצאתי|היום).*")) {
            r.kind = Kind.TODAY;
            return r;
        }
        Matcher m = SEDER.matcher(t);
        boolean named = m.find();
        // "סכם לי את סך שעות הלימוד היום", "כמה למדתי החודש בסדר ב"
        String q = named ? (t.substring(0, m.start()) + " " + t.substring(m.end())).replaceAll("\\s+", " ").trim() : t;
        if (q.matches("^(?:סכם|תסכם|סיכום|תעשה|חשב|תחשב|תגיד|תראה|הצג|תציג|כמה|מה|מהו|סך) .*") && q.matches(".*(?:לימוד|למדתי).*") && STUDY.containsAll(Arrays.asList(q.split(" ")))) {
            r.kind = Kind.STUDY;
            r.period = q.contains("אתמול") ? "yesterday" : q.contains("השבוע") ? "week" : q.contains("החודש") ? "month" : "today";
            if (named) where(r, m.group(1));
            return r;
        }
        // בלי לומר איזה סדר: האפליקציה סוגרת את זה שפתוח עכשיו
        if (!named && t.matches("^(?:(?:תרשום|רשום|תסמן|סמן)(?: לי)? )?(?:ש?יצאתי|יציאה) (?:מהסדר|מהכולל)(?: עכשיו)?$") && !question) {
            r.kind = Kind.LEAVE;
            return r;
        }
        if (!named) return pay(t);
        where(r, m.group(1));
        String rest = (t.substring(0, m.start()) + " " + t.substring(m.end())).replaceAll("\\s+", " ").trim();
        if (rest.isEmpty()) {
            if (r.index < 0) return null; // "סדר ערב" לבד - לא ברור
            r.kind = question ? Kind.TODAY : Kind.ARRIVE;
            r.bare = true;
            return r;
        }
        if (rest.matches("^(?:מתי|באיזה שעה|באיזו שעה|האם|מה)(?: (?:הגעתי|יצאתי|נכנסתי|רשום|נרשם|רשמתי|רשומה|ההגעה|היציאה|היום|לי|על|של|הייתי))+$")) {
            r.kind = Kind.TODAY;
            return r;
        }
        boolean no = false, late = false;
        Kind kind = null;
        StringBuilder left = new StringBuilder();
        for (String w : rest.split(" ")) {
            if (w.equals("לא")) no = true;
            else if (ABSENT.contains(w)) kind = Kind.ABSENT;
            else if (ARRIVE.contains(w)) kind = kind == null ? Kind.ARRIVE : kind;
            else if (LEAVE.contains(w)) kind = Kind.LEAVE;
            else if (BACK.contains(w)) kind = Kind.BACK;
            else if (LATE.contains(w)) late = true;
            else if (EXCUSED.contains(w)) r.excused = true;
            else if (!FILL.contains(w)) left.append(left.length() > 0 ? " " : "").append(w);
        }
        // "סדר ב מאושר" בלי פועל, או "תוסיף סדר ב" - לא ברור מה לרשום
        if (kind == null && !late) return null;
        if (kind == null) kind = Kind.ARRIVE;
        if (late && left.length() > 0) r.late = minutes(left.toString());
        if (left.length() > 0 && r.late == 0 && (r.time = time(left.toString(), now)) == null) return null;
        if (question) kind = Kind.TODAY;
        else if (no) {
            if (late || kind != Kind.ARRIVE) return null;
            kind = Kind.ABSENT;
        }
        r.kind = kind;
        return r;
    }

    /** "כמה אני אמור לקבל החודש בכולל", "מה המלגה שלי מכולל אור יעקב". null = לא על הכולל. */
    private static Req pay(String t) {
        if (!PAY.matcher(t).find() || !GET.matcher(t).find()) return null;
        Matcher k = KOLLEL.matcher(t);
        boolean kollel = k.find();
        // "כולל" הוא גם "עם": רק עם אות שימוש ("בכולל"), ברבים, או כשמדובר במלגה
        if (!kollel ? !t.matches(".*מי?לג.*") : k.group(1).equals("כולל") && k.group().trim().startsWith("כולל")) return null;
        Req r = new Req();
        r.kind = Kind.PAY;
        r.period = t.matches(".*חודש (?:שעבר|הקודם).*") ? "last_month" : "month";
        if (kollel && k.group(1).equals("כולל")) {
            String n = WHEN_PAY.matcher(WHEN_PAY.matcher(" " + k.group(2).trim()).replaceAll("")).replaceAll("").trim();
            if (n.length() > 1) r.kollel = n;
        }
        return r;
    }

    /** "רבע שעה", "של 10 דקות", "בעשר דקות" -> דקות. 0 = לא משך. */
    private static int minutes(String s) {
        s = s.replaceFirst("^ב-?(?=[א-ת\\d]+ (?:דקות|דקה|שעה))", "").trim();
        String[] w = s.split(" ");
        int[] used = {0};
        int n = HebNum.duration(w, 0, used);
        return used[0] == w.length && n < 12 * 60 ? n : 0;
    }

    private static void where(Req r, String s) {
        for (int i = 0; i < LETTERS.length; i++) if (s.matches(LETTERS[i])) {
            r.index = i;
            return;
        }
        r.part = s.contains("בוקר") ? "בוקר" : s.contains("ערב") ? "ערב" : "צהריים";
    }

    /** "בתשע ועשרה", "9:10", "לפני רבע שעה" -> "HH:mm". שעה בלי חלק יום היא האחרונה שכבר עברה. null = לא זמן, או עתיד. */
    static String time(String s, Calendar now) {
        if (s.matches("^(?:בעוד|עוד|מחר|מחרתיים) .*")) return null;
        Calendar c;
        if (s.startsWith("לפני ")) {
            HebNum.When w = HebNum.parseWhen("בעוד " + s.substring(5), now);
            if (w == null || w.rest.trim().length() > 0) return null;
            c = (Calendar) now.clone();
            c.setTimeInMillis(2 * now.getTimeInMillis() - w.at.getTimeInMillis());
            if (c.get(Calendar.DAY_OF_YEAR) != now.get(Calendar.DAY_OF_YEAR)) return null;
            return String.format(Locale.ROOT, "%02d:%02d", c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE));
        }
        Matcher clock = Pattern.compile("^(?:בשעה |ב-?)?\\s*(\\d{1,2})(?:[:.](\\d{2}))?$").matcher(s);
        int h, min;
        boolean part = s.matches(".*(?:בוקר|צהריי?ם|ערב|לילה).*");
        if (clock.find()) {
            h = Integer.parseInt(clock.group(1));
            min = clock.group(2) == null ? 0 : Integer.parseInt(clock.group(2));
            if (h > 23 || min > 59) return null;
            part = h > 12 || clock.group(1).startsWith("0");
        } else {
            HebNum.When w = HebNum.parseWhen(s, now, true);
            if (w == null || w.rest.trim().length() > 0) return null;
            h = w.at.get(Calendar.HOUR_OF_DAY);
            min = w.at.get(Calendar.MINUTE);
        }
        int at = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        if (!part) {
            int late = (h % 12 + 12) * 60 + min, early = h % 12 * 60 + min;
            h = late <= at ? h % 12 + 12 : h % 12;
            if (late > at && early > at) return null;
        } else if (h * 60 + min > at) return null;
        return String.format(Locale.ROOT, "%02d:%02d", h, min);
    }

    /** המקום ברשימת הסדרים של האפליקציה ({שם, שעת התחלה} לפי הסדר ביום), או -1. */
    static int pick(Req r, List<String[]> l) {
        int found = -1;
        for (int i = 0; i < l.size(); i++) {
            String n = l.get(i)[0].replaceAll("['\"׳״]", "").trim();
            Matcher m = SEDER.matcher(n);
            Req x = new Req();
            if (m.find()) where(x, m.group(1));
            if (r.index >= 0 ? x.index == r.index : n.replace("צהרים", "צהריים").contains(r.part)) return i;
        }
        if (r.index >= 0) return r.index < l.size() ? r.index : -1;
        for (int i = 0; i < l.size(); i++) {
            if (!l.get(i)[1].matches("\\d{1,2}:\\d{2}")) continue;
            int h = Integer.parseInt(l.get(i)[1].split(":")[0]);
            if (!r.part.equals(h < 12 ? "בוקר" : h < 17 ? "צהריים" : "ערב")) continue;
            if (found >= 0) return -1;
            found = i;
        }
        return found;
    }

    // ---------- האפליקציה ----------

    static boolean installed(Context c) {
        Boolean fake = Phone.testHas(PKG);
        return fake != null ? fake : Link.installed(c, PKG);
    }

    /** תשובה, או הסבר בעברית ב-error. */
    static Link.Result call(Context c, String method, Object... kv) {
        if (!Link.available(c, PKG)) return new Link.Result(false, OLD, null);
        try {
            Bundle b = c.getContentResolver().call(Uri.parse("content://" + PKG + ".link"), method, null, Link.args(kv));
            if (b == null) return new Link.Result(false, NAME + " לא ענתה.", null);
            boolean ok = b.getBoolean("ok", false);
            String err = b.getString("error");
            if (!ok) Files.log("Link " + PKG + "/" + method + ": " + err);
            return new Link.Result(ok, ok ? null : err == null || err.isEmpty() ? NAME + " לא ענתה." : "unsupported".equals(err) ? OLD : err, b);
        } catch (SecurityException e) {
            Files.log("Link " + PKG + "/" + method + ": " + e);
            return new Link.Result(false, NAME + " והעוזר לא מאותו מקור (חתימה שונה), ולכן הם לא מתחברים.", null);
        } catch (Throwable t) {
            Files.log("Link " + PKG + "/" + method + ": " + t);
            return new Link.Result(false, "לא הצלחתי לפנות ל" + NAME + ": " + Files.why(t), null);
        }
    }

    private static final String OLD = "הגרסה של " + NAME + " שמותקנת עוד לא מתחברת לעוזר. צריך לעדכן אותה.";

    /** הבקשה בוצעה או נענתה. null = לא על שמירת סדרים. */
    static AssistantBase.Reply handle(Assistant a, String t, String raw) {
        AssistantBase.Reply r = answer(a, t, raw);
        if (r != null) r.sure = true;
        return r;
    }

    private static AssistantBase.Reply answer(final Assistant a, String t, String raw) {
        final Context c = a.ctx;
        Req r = parse(t, raw.trim().endsWith("?"), Calendar.getInstance());
        if (r == null) return null;
        if (!installed(c)) {
            if (r.bare) return null;
            return AssistantBase.fail("בשביל זה צריך את האפליקציה \"" + NAME + "\", והיא לא מותקנת.");
        }
        if (r.kind == Kind.ABSENT) return open(c, new AssistantBase.Reply("חיסור רושמים בתוך " + NAME + "."));
        if (r.kind == Kind.TODAY) return today(c);
        if (r.kind == Kind.PAY) return pay(c, r);
        String id = null;
        if (r.index >= 0 || r.part != null) {
            Link.Result all = call(c, "sedarim");
            if (!all.ok) return open(c, AssistantBase.fail(all.error));
            List<JSONObject> l = all.list();
            List<String[]> names = new ArrayList<>();
            StringBuilder said = new StringBuilder();
            for (JSONObject o : l) {
                names.add(new String[]{o.optString("name"), o.optString("start")});
                said.append(said.length() > 0 ? ", " : "").append(o.optString("name"));
            }
            int i = pick(r, names);
            if (i < 0) return open(c, AssistantBase.fail(l.isEmpty() ? "עוד לא הוגדרו סדרים ב" + NAME + "." : "לא מצאתי את הסדר הזה. מוגדרים: " + said + "."));
            id = l.get(i).optString("id");
        }
        if (r.kind == Kind.STUDY) return study(c, id, r.period);
        Link.Result x = r.kind == Kind.UNDO ? call(c, "undo", "seder", id)
                : r.kind == Kind.BACK ? call(c, "back", "seder", id, "time", r.time)
                : r.kind == Kind.LEAVE ? call(c, "leave", "seder", id, "time", r.time)
                : call(c, "arrive", "seder", id, "time", r.time, "late_minutes", r.late > 0 ? r.late : null, "excused", r.excused);
        if (!x.ok && r.kind == Kind.BACK && "no_leave".equals(x.str("code"))) return noLeave(a, id, x.str("name"));
        if (!x.ok) return open(c, AssistantBase.fail(x.error));
        AssistantBase.Reply out = new AssistantBase.Reply(text(r.kind, x.str("time"), (int) x.num("late"), x.data.getBoolean("excused"), x.data.getBoolean("already"), r.excused, x.str("what")));
        out.title = x.str("name");
        String closed = x.str("closed");
        if (closed != null && closed.length() > 0) out.text += "\n" + closed + " עוד היה פתוח, ונסגר.";
        if (r.kind != Kind.UNDO && (!x.data.getBoolean("already") || r.excused)) out.act(AssistantBase.Action.Kind.ASK, "ביטול הרישום", "בטל את הרישום האחרון בשמירת סדרים");
        return open(c, out);
    }

    /** חזרה בלי יציאה: השאלה בנוסח שהמשתמש כתב (24.12.2026), ו"כן" פותח את היום הזה באפליקציה. */
    private static AssistantBase.Reply noLeave(final Assistant a, String id, String name) {
        final Intent edit = new Intent(PKG + ".action.EDIT_DAY").setPackage(PKG).putExtra("seder", id).putExtra("add", "mid");
        final Intent i = edit.resolveActivity(a.ctx.getPackageManager()) != null ? edit : Link.launch(a.ctx, PKG);
        AssistantBase.Reply r = new AssistantBase.Reply("לא זוהתה יציאה באמצע " + (name == null || name.isEmpty() ? "הסדר" : name)
                + ". האם תרצה לעבור לאפליקציית שמירת סדרים ולסמן מתי יצאת ומתי חזרת?");
        if (i == null) return r;
        a.pendingLater = new AssistantBase.Later() {
            @Override public AssistantBase.Reply run() {
                return new AssistantBase.Reply("פותח את " + NAME + ".").act(AssistantBase.Action.Kind.INTENT, null, AssistantBase.uri(i));
            }
        };
        return r.act(AssistantBase.Action.Kind.CONFIRM, "כן, לעבור", null).act(AssistantBase.Action.Kind.CANCEL, "לא", null);
    }

    static String hours(int min) {
        int h = min / 60, m = min % 60;
        String a = h == 0 ? "" : h == 1 ? "שעה" : h == 2 ? "שעתיים" : h + " שעות", b = m == 0 ? "" : m == 1 ? "דקה" : m + " דקות";
        return a.isEmpty() ? b.isEmpty() ? "0 דקות" : b : b.isEmpty() ? a : a + " ו-" + b;
    }

    private static AssistantBase.Reply study(Context c, String id, String period) {
        Link.Result x = call(c, "study", "seder", id, "period", period);
        if (!x.ok) return open(c, AssistantBase.fail(x.error));
        int total = (int) x.num("minutes");
        StringBuilder b = new StringBuilder();
        for (JSONObject o : x.list()) b.append(b.length() > 0 ? "\n" : "").append(o.optString("name")).append(": ").append(hours(o.optInt("minutes"))).append(o.optBoolean("open") ? ", עוד לא סומנה יציאה" : "");
        String when = "yesterday".equals(period) ? "אתמול" : "week".equals(period) ? "השבוע" : "month".equals(period) ? "החודש" : "היום";
        AssistantBase.Reply r = new AssistantBase.Reply(b.length() > 0 ? b.toString() : "לא סומנו סדרים " + when + ".");
        r.title = when + " · " + hours(total);
        r.speech = b.length() > 0 ? "למדת " + when + " " + hours(total) + "." : r.text;
        return open(c, r);
    }

    static String shekels(double v) {
        return (v == Math.rint(v) ? String.format(Locale.US, "%,d", (long) v) : String.format(Locale.US, "%,.2f", v)) + " ₪";
    }

    private static AssistantBase.Reply pay(Context c, Req q) {
        Link.Result x = call(c, "pay", "kollel", q.kollel, "period", q.period);
        List<JSONObject> l = x.list();
        if (!x.ok) {
            AssistantBase.Reply r = AssistantBase.fail("no_kollel".equals(x.str("code")) && !l.isEmpty() ? "לא מצאתי כולל בשם \"" + q.kollel + "\". באיזה כולל?" : x.error);
            if ("no_kollel".equals(x.str("code"))) for (JSONObject o : l)
                r.choices.add(new AssistantBase.Action(AssistantBase.Action.Kind.ASK, o.optString("kollel"), "כמה אני אמור לקבל " + ("last_month".equals(q.period) ? "בחודש שעבר" : "החודש") + " בכולל " + o.optString("kollel")));
            return open(c, r);
        }
        StringBuilder b = new StringBuilder();
        double total = 0;
        for (JSONObject o : l) {
            total += o.optDouble("amount", 0);
            b.append(b.length() > 0 ? "\n\n" : "").append(o.optString("kollel")).append(": ").append(shekels(o.optDouble("amount", 0)));
            JSONArray lines = o.optJSONArray("lines");
            for (int i = 0; lines != null && i < lines.length(); i++) b.append("\n• ").append(lines.optString(i));
            JSONArray notes = o.optJSONArray("notes");
            for (int i = 0; notes != null && i < notes.length(); i++) b.append('\n').append(notes.optString(i));
        }
        if (l.isEmpty()) return open(c, new AssistantBase.Reply("עוד לא הוגדר תשלום של כולל ב" + NAME + "."));
        AssistantBase.Reply r = new AssistantBase.Reply(b + "\n\nזה צפי לפי מה שסומן עד עכשיו, ולא סכום סופי.");
        r.title = "צפי " + ("last_month".equals(q.period) ? "לחודש שעבר" : "לחודש") + " · " + shekels(total);
        final Intent more = new Intent(PKG + ".action.FORECAST").setPackage(PKG);
        r.speech = "הצפי הוא " + shekels(total).replace(" ₪", " שקלים").replace(",", "") + ".";
        if (more.resolveActivity(c.getPackageManager()) == null) return open(c, r);
        return r.act(AssistantBase.Action.Kind.INTENT, "הפירוט המלא", AssistantBase.uri(more));
    }

    static String text(Kind k, String time, int late, boolean excused, boolean already, boolean asked, String what) {
        String at = time == null || time.isEmpty() ? "" : " ב-" + time;
        if (k == Kind.UNDO) return ("leave".equals(what) ? "היציאה" + at + " בוטלה." : "back".equals(what) ? "החזרה" + at + " בוטלה." : "excuse".equals(what) ? "הסימון \"מאושר\" בוטל." : "ההגעה" + at + " בוטלה.");
        if (k == Kind.LEAVE) return already ? "כבר רשומה יציאה" + at + ". לא שיניתי." : "נרשמה יציאה" + at + ".";
        if (k == Kind.BACK) return already ? "כבר רשומה חזרה" + at + ". לא שיניתי." : "נרשמה חזרה" + at + ".";
        String lateText = late <= 0 ? "" : " איחור של " + (late == 1 ? "דקה" : late + " דקות") + (excused ? ", מאושר." : ".");
        if (already) return "כבר רשומה הגעה" + at + "." + (asked && excused ? " סימנתי אותה כמאושרת." : " לא שיניתי.");
        return "נרשמה הגעה" + at + "." + lateText;
    }

    private static AssistantBase.Reply today(Context c) {
        Link.Result x = call(c, "today");
        if (!x.ok) return open(c, AssistantBase.fail(x.error));
        StringBuilder b = new StringBuilder();
        for (JSONObject o : x.list()) {
            String in = o.optString("arrive"), out = o.optString("leave");
            int late = o.optInt("late");
            b.append(b.length() > 0 ? "\n" : "").append(o.optString("name")).append(": ")
                    .append(in.isEmpty() ? o.optBoolean("absent") ? "חיסור" : "לא רשומה הגעה" : "הגעה " + in + (late > 0 ? ", איחור " + late + " דק'" + (o.optBoolean("excused") ? " (מאושר)" : "") : ""))
                    .append(out.isEmpty() ? "" : ", יציאה " + out);
        }
        AssistantBase.Reply r = new AssistantBase.Reply(b.length() > 0 ? b.toString() : "עוד לא נרשם כלום היום.");
        r.title = NAME + " · היום";
        return open(c, r);
    }

    private static AssistantBase.Reply open(Context c, AssistantBase.Reply r) {
        Intent i = Link.launch(c, PKG);
        if (i != null) r.act(AssistantBase.Action.Kind.INTENT, "פתח", AssistantBase.uri(i));
        return r;
    }
}
