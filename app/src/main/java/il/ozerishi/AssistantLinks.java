package il.ozerishi;

import android.content.Context;
import android.content.Intent;

import java.io.File;

import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * פקודות לארבע האפליקציות הנלוות: שעון, פנקס, לוח ומקליט (docs/ecosystem.md, פרקים 3.6, 4.5, 5.4, 6.4).
 * כשהאפליקציה מותקנת ומחוברת (Link) - היא מקור האמת. אחרת - המנגנון הפנימי של העוזר, והפקודות ממשיכות לעבוד.
 * רץ בתהליכון "brain", ולכן מותר לפנות ל-Link ישירות.
 */
abstract class AssistantLinks extends AssistantCommands {

    AssistantLinks(Context c) {
        super(c);
    }

    static final String TIMER_DONE = "הטיימר הסתיים";

    /** נקרא מ-Assistant.extra לפני שאר הכללים. null = לא בקשה של האפליקציות הנלוות. */
    Reply companion(String t, String raw) {
        Reply r = clockCommands(t);
        if (r == null) r = notesCommands(t);
        if (r == null) r = luachCommands(t);
        if (r == null) r = recorderCommands(t);
        if (r == null) r = openCompanion(t);
        return r;
    }

    // =====================================================================
    // עזרים
    // =====================================================================

    static String hm(long at) {
        return new SimpleDateFormat("HH:mm", Locale.ROOT).format(new java.util.Date(at));
    }

    /** "היום ב-06:30" / "מחר ב-06:30" / "יום שלישי ב-06:30" / "12.3 ב-06:30". */
    static String whenText(long at) {
        Calendar c = Calendar.getInstance(), now = Calendar.getInstance();
        c.setTimeInMillis(at);
        long days = HebDate.rdOf(c) - HebDate.rdOf(now);
        String d = days == 0 ? "היום" : days == 1 ? "מחר" : days > 1 && days < 7 ? dayName(c)
                : c.get(Calendar.DAY_OF_MONTH) + "." + (c.get(Calendar.MONTH) + 1);
        return d + " ב-" + hm(at);
    }

    /** "3 דקות ו-20 שניות". */
    static String leftText(long ms) {
        long s = Math.max(0, (ms + 999) / 1000);
        long h = s / 3600, m = (s % 3600) / 60, sec = s % 60;
        StringBuilder sb = new StringBuilder();
        if (h > 0) sb.append(h == 1 ? "שעה" : h + " שעות");
        if (m > 0) sb.append(sb.length() > 0 ? " ו-" : "").append(m == 1 ? "דקה" : m + " דקות");
        if (h == 0 && sec > 0) sb.append(sb.length() > 0 ? " ו-" : "").append(sec == 1 ? "שנייה" : sec + " שניות");
        return sb.length() > 0 ? sb.toString() : "פחות משנייה";
    }

    Reply linkFail(Link.Result res, String pkg) {
        return fail(res.message(pkg));
    }

    Reply openButton(Reply r, String pkg, String label) {
        Intent i = Link.launch(ctx, pkg);
        if (i != null) r.act(Action.Kind.INTENT, label, uri(i));
        return r;
    }

    // =====================================================================
    // שעון
    // =====================================================================

    private static final Pattern RINGING = Pattern.compile("^(?:(?:קמתי|התעוררתי|אני ער|אני ערה)(?: כבר)? ?)?(?:עצור|תעצור|תפסיק|הפסק|תשתיק|השתק|די|תכבה|כבה)(?: כבר)?(?: עם)?(?: את)? (?:ה)?(?:צלצול של ה)?(?:שעון(?: ה?מעורר)?|השכמה)(?: (?:ש)?(?:ה)?(?:מצלצל|עכשיו|בבקשה))*$"
            + "|^(?:קמתי|התעוררתי)(?: כבר)?$|^(?:ה)?שעון (?:ה?מעורר )?(?:עדיין |עוד )?מצלצל$");

    /** דחייה או עצירה של שעון שמצלצל עכשיו. */
    Reply snooze(String t) {
        Matcher m;
        // "תדחה את השעון בחמש דקות", "נודניק": דוחה שעון שמצלצל עכשיו
        if ((m = Pattern.compile("^(?:(?:תדחה|דחה|תדחי|לדחות|תעשה|עשה)(?: לי)?(?: את)? (?:ה)?(?:שעון|צלצול|השכמה|נודניק)(?: ה?מעורר)?|נודניק)(?: (?:ב|ל|עוד |בעוד |ב-)?-?(\\S+) דקות)?$").matcher(t)).matches()) {
            HebNum.Num n = m.group(1) == null ? null : HebNum.parse(new String[]{m.group(1)}, 0);
            int min = n == null ? 5 : Math.max(1, Math.min(60, n.value));
            if (!ClockLink.available(ctx)) return noClock("לדחות שעון מעורר");
            Link.Result res = ClockLink.snooze(ctx, min);
            return res.ok ? new Reply("השעון יצלצל שוב בעוד " + min + " דקות.") : fail("אין שעון מעורר שמצלצל עכשיו.");
        }
        // "עצור את השעון", "קמתי, תפסיק את השעון": מכבה את הצלצול של עכשיו. אין ביטול של שעון עתידי בלי לומר איזה
        if (RINGING.matcher(t).matches()) {
            if (!ClockLink.available(ctx)) return noClock("לעצור שעון שמצלצל");
            Link.Result res = ClockLink.dismiss(ctx);
            return res.ok ? new Reply("עצרתי את השעון.") : fail("אין שעון מעורר שמצלצל עכשיו. לביטול שעון שנקבע: \"בטל את השעון של שש\".");
        }
        return null;
    }

    Reply clockCommands(String t) {
        Matcher m;
        // "לא, תמחק את השעון של שעה תשע" (יומן 20.12.2026) - תיקון מיד אחרי שעון שנקבע
        t = t.replaceFirst("^(לא|רגע|בעצם|סליחה|אופס),? (?=(בטל|תבטל|בטלי|כבה|תכבה|כבי|מחק|תמחק|מחקי|מרחק) )", "");
        if (t.matches("^(מה|אילו|איזה|תקריא|הקרא|תראה|הצג)( לי)?( את)? (ה)?שעונים( ה?מעוררים)?( שלי| שיש לי| יש לי)?$")
                || t.matches("^(רשימת (ה)?שעונים|(ה)?שעונים (ה)?מעוררים( שלי)?)$")) {
            return alarmList();
        }
        if (t.matches("^(מתי|באיזו שעה|לאיזו שעה)( מצלצל| יצלצל)? (ה)?שעון( ה?מעורר)?( ה?הבא)?( יצלצל| מצלצל)?$")
                || t.matches("^(מה|מתי) (ה)?שעון (ה)?(מעורר )?(ה)?הבא$")) {
            return nextAlarm();
        }
        if (t.matches("^(מחק|תמחק|מחקי|מרחק)( את)? (כל )?(ה)?שעונים( ה?מעוררים)?$")) return deleteAllAlarms();
        if ((m = ALL_ALARMS.matcher(t)).matches()) return allAlarms(!m.group(1).matches(ALARMS_OFF));
        if (t.matches("^(אל|לא) (תעיר|תעירי|להעיר) אותי מחר$|^(בטל|תבטל|דלג על|תדלג על)( את)? (ה)?(שעון|השכמה)( ה?מעורר)? של מחר$")) {
            return skipTomorrow();
        }
        if ((m = Pattern.compile("^(בטל|תבטל|בטלי|כבה|תכבה|כבי|מחק|תמחק|מחקי|מרחק)( את)? (ה)?שעון( ה?מעורר)?( של| ל| ב| שב)?\\s*(.+)$").matcher(t)).find()) {
            boolean delete = m.group(1).contains("מחק") || m.group(1).equals("מרחק");
            return cancelAlarm(m.group(6), delete);
        }
        if (t.matches("^(בטל|תבטל|בטלי|עצור|תעצור|עצרי|הפסק|תפסיק|כבה|תכבה|מחק|תמחק|מחקי|הסר|תסיר)( את)? (כל )?(ה)?(טיימר|טיימרים)$")) return cancelTimer();
        // "תאריך את הטיימר בעשר דקות", "תוסיף לטיימר חמש דקות", "תוסיף עשר דקות לטיימר"
        Matcher ext = Pattern.compile("^(?:תאריך|הארך|תאריכי|האריכי|להאריך|תוסיף|הוסף|תוסיפי|הוסיפי)(?: לי)?(?: את)? (?:ה)?טיימר(?: עוד| ב-?| בעוד)? ?(.+)$"
                + "|^(?:תוסיף|הוסף|תוסיפי|הוסיפי)(?: עוד)? (.+?) (?:ל|ב)(?:ה)?טיימר$|^(?:תוסיף|הוסף|תוסיפי|הוסיפי) ל(?:ה)?טיימר(?: עוד)? (.+)$").matcher(t);
        if (ext.find()) {
            String d = ext.group(1) != null ? ext.group(1) : ext.group(2) != null ? ext.group(2) : ext.group(3);
            String[] w = d.trim().replaceFirst("^(עוד |ב-?|בעוד )", "").split("\\s+");
            int min = HebNum.duration(w, 0, new int[]{0});
            if (min > 0) return extendTimer(min);
        }
        if (t.matches("^(כמה|כמה זמן|מה) (נשאר|נותר|עוד נשאר)( ב| ל| עד ה| עד סוף ה)?(ה)?טיימר$|^(מה )?מצב (ה)?טיימר$|^(מה|מתי) (ה)?טיימר (נגמר|ייגמר|מסתיים)$")) {
            return timerLeft();
        }
        return null;
    }

    /** השעון הבא לפי המערכת (בלי השעון הנלווה): אנדרואיד 5+ - AlarmClockInfo, 4.4 - NEXT_ALARM_FORMATTED. */
    String systemNextAlarm() {
        try {
            if (android.os.Build.VERSION.SDK_INT >= 21) {
                android.app.AlarmManager am = (android.app.AlarmManager) ctx.getSystemService(Context.ALARM_SERVICE);
                android.app.AlarmManager.AlarmClockInfo i = am.getNextAlarmClock();
                return i != null ? whenText(i.getTriggerTime()) : null;
            }
            @SuppressWarnings("deprecation")
            String s = android.provider.Settings.System.getString(ctx.getContentResolver(), android.provider.Settings.System.NEXT_ALARM_FORMATTED);
            return s != null && s.trim().length() > 0 ? s.trim() : null;
        } catch (Throwable e) {
            return null;
        }
    }

    static String alarmLine(JSONObject o) {
        String time = String.format(Locale.ROOT, "%02d:%02d", o.optInt("hour"), o.optInt("minute"));
        String zman = o.optString("zman_text", "");
        StringBuilder sb = new StringBuilder(zman.length() > 0 ? zman + " (" + time + ")" : time);
        String daysText = o.optString("days_text", "");
        if (daysText.length() == 0) {
            int mask = o.optInt("days", 0);
            List<Integer> dl = new ArrayList<>();
            for (int d = 1; d <= 7; d++) if ((mask & (1 << (d - 1))) != 0) dl.add(d);
            if (!dl.isEmpty()) daysText = daysText(dl);
        }
        if (daysText.length() > 0) sb.append(", ").append(daysText);
        if (o.optLong("skip", 0) > 0) sb.append(" (מדלג על הפעם הבאה)");
        String label = o.optString("label", "");
        if (label.length() > 0) sb.append(" - ").append(label);
        if (!o.optBoolean("enabled", true)) sb.append(" (כבוי)");
        return sb.toString();
    }

    Reply alarmList() {
        if (!ClockLink.available(ctx)) {
            String next = systemNextAlarm();
            Reply r = new Reply((next != null ? "השעון הבא: " + next + "." : "אין שעון מעורר פעיל.")
                    + "\nאת הרשימה המלאה אפשר לקבל רק מהאפליקציה \"שעון\" של העוזר (הגדרות > טלפון ואפליקציות).");
            r.speech = next != null ? "השעון הבא " + next : "אין שעון מעורר פעיל.";
            return r.act(Action.Kind.INTENT, "פתח את השעון", uri(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)));
        }
        Link.Result res = ClockLink.list(ctx);
        if (!res.ok) return linkFail(res, Link.CLOCK);
        List<JSONObject> l = res.list();
        if (l.isEmpty()) return openButton(new Reply("אין שעונים מעוררים."), Link.CLOCK, "פתח את השעון");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        int on = 0;
        for (JSONObject o : l) {
            sb.append("• ").append(alarmLine(o)).append('\n');
            if (o.optBoolean("enabled", true)) {
                on++;
                if (on <= 4) sp.append(alarmLine(o)).append(". ");
            }
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = l.size() == 1 ? "שעון אחד" : l.size() + " שעונים" + (on < l.size() ? " (" + on + " פעילים)" : "");
        r.speech = on == 0 ? "כל השעונים כבויים." : (on == 1 ? "שעון אחד פעיל: " : on + " שעונים פעילים: ") + sp;
        return openButton(r, Link.CLOCK, "פתח את השעון");
    }

    Reply nextAlarm() {
        if (ClockLink.available(ctx)) {
            Link.Result res = ClockLink.next(ctx);
            if (res.ok) {
                long at = res.num("next_at");
                if (at <= 0) return new Reply("אין שעון מעורר פעיל.");
                String label = res.str("label");
                Reply r = new Reply("השעון הבא: " + whenText(at) + (label != null && label.length() > 0 ? "\n" + label : ""));
                r.speech = "השעון הבא " + whenText(at);
                return r;
            }
            if (!res.unsupported()) return linkFail(res, Link.CLOCK);
        }
        String next = systemNextAlarm();
        Reply r = new Reply(next != null ? "השעון הבא: " + next : "אין שעון מעורר פעיל.");
        r.speech = next != null ? "השעון הבא " + next : r.text;
        return r;
    }

    /** השעונים שמתאימים לתיאור: שעה ("של שש", "של שש וחצי") או תווית. */
    List<JSONObject> matchAlarms(List<JSONObject> l, String q) {
        List<JSONObject> out = new ArrayList<>();
        String s = q.trim().replaceFirst("^(של|ל|ב|שב)\\s+", "").replaceFirst("^(ב|ל)?(ה)?שעה\\s+", "").trim();
        HebNum.When w = HebNum.parseWhen("ב " + s, Calendar.getInstance(), true);
        if (w != null && w.rest.trim().length() == 0) {
            int h = w.at.get(Calendar.HOUR_OF_DAY), mi = w.at.get(Calendar.MINUTE);
            for (JSONObject o : l) {
                int oh = o.optInt("hour"), om = o.optInt("minute");
                if (om == mi && (oh == h || oh == (h + 12) % 24)) out.add(o);
            }
            return out;
        }
        for (JSONObject o : l) {
            String label = o.optString("label", "");
            if (label.length() > 0 && (label.contains(s) || s.contains(label))) out.add(o);
        }
        return out;
    }

    Reply noClock(String what) {
        Reply r = fail(what + " אפשר רק באפליקציה \"שעון\" של העוזר. את השעון של המכשיר אי אפשר לשנות מבחוץ - "
                + "אפשר לפתוח אותו ולעשות זאת שם.");
        r.sure = true; // הבקשה הובנה: לא מחפשים לה פירוש אחר (טיימר)
        return r.act(Action.Kind.INTENT, "פתח את השעון", uri(new Intent(android.provider.AlarmClock.ACTION_SHOW_ALARMS)));
    }

    Reply cancelAlarm(String q, boolean delete) {
        if (!ClockLink.available(ctx)) return noClock(delete ? "למחוק שעון מעורר" : "לבטל שעון מעורר");
        Link.Result res = ClockLink.list(ctx);
        if (!res.ok) return linkFail(res, Link.CLOCK);
        List<JSONObject> hits = matchAlarms(res.list(), q);
        if (hits.isEmpty()) return fail("לא מצאתי שעון כזה. אפשר לשאול \"מה השעונים המעוררים\".");
        if (hits.size() > 1) {
            Reply r = new Reply("איזה שעון?");
            for (JSONObject o : hits) {
                String time = String.format(Locale.ROOT, "%02d:%02d", o.optInt("hour"), o.optInt("minute"));
                r.choices.add(new Action(Action.Kind.ASK, alarmLine(o), (delete ? "מחק את השעון של " : "בטל את השעון של ") + time));
            }
            return r;
        }
        JSONObject o = hits.get(0);
        long id = o.optLong("id");
        Link.Result done = delete ? ClockLink.delete(ctx, id) : ClockLink.disable(ctx, id);
        if (!done.ok) return linkFail(done, Link.CLOCK);
        Reply r = new Reply(alarmLine(o));
        r.title = delete ? "השעון נמחק" : "השעון כובה";
        r.speech = (delete ? "מחקתי את השעון של " : "כיביתי את השעון של ") + String.format(Locale.ROOT, "%02d:%02d", o.optInt("hour"), o.optInt("minute"));
        return r;
    }

    private static final String ALARMS_OFF = "(?:ת|ל)?כבי?ה|כבי|תכבי|לכבות|(?:ת|ל)?בטלי?|(?:ת|ל)?השבתי?|תשביתי?|להשבית|הפסק|תפסיקי?|להפסיק";
    /** "תפעיל לי את כל השעונים המעוררים (שמכובים)", "תכבה את כל השעונים". בלי "כל" - כששעונים ברבים. */
    private static final Pattern ALL_ALARMS = Pattern.compile("^(הפעל|הפעילי|תפעילי?|להפעיל|הדלק|הדליקי|תדליקי?|להדליק|תחזירי?|החזר|" + ALARMS_OFF + ")(?: לי)?(?: בחזרה)?(?: את)? (?:כל )?(?:ה)?שעונים"
            + "(?: (?:ה)?(?:מעוררים|מעוררות|מאוררים|מעורים))?(?: (?:ש?מכובים|ש?כבויים|ה?כבויים|ש?פעילים|ה?פעילים|ש?דולקים|שלי|שיש לי|האלה|בחזרה|כולם))*$");

    /** כל השעונים ביחד: שואל קודם, עם המספר והשעות. */
    Reply allAlarms(final boolean on) {
        if (!ClockLink.available(ctx)) return noClock(on ? "להפעיל את כל השעונים המעוררים" : "לכבות את כל השעונים המעוררים");
        Link.Result res = ClockLink.list(ctx);
        if (!res.ok) return linkFail(res, Link.CLOCK);
        if (res.list().isEmpty()) return new Reply("אין שעונים מעוררים.");
        final List<JSONObject> l = new ArrayList<>();
        for (JSONObject o : res.list()) if (o.optBoolean("enabled", true) != on) l.add(o);
        if (l.isEmpty()) return new Reply(on ? "כל השעונים המעוררים כבר פעילים." : "כל השעונים המעוררים כבר כבויים.");
        pendingLater = new Later() {
            @Override public Reply run() {
                int done = 0;
                Link.Result bad = null;
                for (JSONObject o : l) {
                    Link.Result x = on ? ClockLink.enable(ctx, o.optLong("id")) : ClockLink.disable(ctx, o.optLong("id"));
                    if (x.ok) done++;
                    else bad = x;
                }
                if (done == 0) return linkFail(bad, Link.CLOCK);
                String n = done == 1 ? "שעון אחד" : done + " שעונים";
                return openButton(new Reply((on ? "הפעלתי " : "כיביתי ") + n + "." + (done < l.size() ? " " + (l.size() - done) + " לא השתנו." : "")), Link.CLOCK, "פתח את השעון");
            }
        };
        StringBuilder b = new StringBuilder(l.size() == 1 ? (on ? "להפעיל שעון אחד שכבוי?" : "לכבות את השעון הפעיל?") : on ? "להפעיל " + l.size() + " שעונים שכבויים?" : "לכבות " + l.size() + " שעונים?");
        String ask = b.toString();
        for (int i = 0; i < l.size() && i < 8; i++) b.append("\n• ").append(alarmLine(l.get(i)).replace(" (כבוי)", ""));
        if (l.size() > 8) b.append("\nועוד ").append(l.size() - 8);
        Reply r = new Reply(b.toString());
        r.title = "שעונים מעוררים";
        r.speech = ask;
        return r.act(Action.Kind.CONFIRM, on ? "כן, להפעיל" : "כן, לכבות", null).act(Action.Kind.CANCEL, "לא", null);
    }

    Reply deleteAllAlarms() {
        if (!ClockLink.available(ctx)) return noClock("למחוק שעונים מעוררים");
        Link.Result res = ClockLink.list(ctx);
        if (!res.ok) return linkFail(res, Link.CLOCK);
        final List<JSONObject> l = res.list();
        if (l.isEmpty()) return new Reply("אין שעונים מעוררים.");
        pendingLater = new Later() {
            @Override public Reply run() {
                Link.Result res = ClockLink.deleteAll(ctx);
                return res.ok ? new Reply("כל השעונים נמחקו (" + res.num("count") + ").") : linkFail(res, Link.CLOCK);
            }
        };
        return new Reply("למחוק את כל " + l.size() + " השעונים המעוררים?")
                .act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
    }

    Reply skipTomorrow() {
        if (!ClockLink.available(ctx)) return noClock("לדלג על שעון מעורר");
        Link.Result res = ClockLink.list(ctx);
        if (!res.ok) return linkFail(res, Link.CLOCK);
        // אחרי חצות ולפני 4 בבוקר, "מחר" בפי המשתמש הוא הבוקר הקרוב - כלומר היום בתאריך
        Calendar tomorrow = Calendar.getInstance();
        if (tomorrow.get(Calendar.HOUR_OF_DAY) >= 4) tomorrow.add(Calendar.DAY_OF_MONTH, 1);
        long day = HebDate.rdOf(tomorrow);
        List<String> done = new ArrayList<>();
        for (JSONObject o : res.list()) {
            long at = o.optLong("next_at");
            if (!o.optBoolean("enabled", true) || at <= 0) continue;
            Calendar c = Calendar.getInstance();
            c.setTimeInMillis(at);
            if (HebDate.rdOf(c) != day) continue;
            if (ClockLink.skipNext(ctx, o.optLong("id")).ok) done.add(hm(at));
        }
        if (done.isEmpty()) return new Reply("אין שעון שמצלצל מחר.");
        Reply r = new Reply("מחר לא יצלצל: " + join(done, ", ") + ".\nבימים הבאים השעון ימשיך כרגיל.");
        r.title = "לא אעיר אותך מחר";
        r.speech = "בסדר, מחר השעון של " + join(done, " ושל ") + " לא יצלצל.";
        return r;
    }

    /** שעון מעורר: עם השעון הנלווה - דרך Link (גם לפי זמני היום); אחרת כמו קודם (השעון של המכשיר). */
    @Override
    Reply alarm(String rest) {
        ZmanSpec z = zmanIn(rest);
        if (z != null) return zmanAlarm(z);
        Reply r = super.alarm(rest);
        if (!ClockLink.available(ctx)) return r;
        Action a = null;
        for (Action x : r.actions) if (x.kind == Action.Kind.ALARM) a = x;
        if (a == null) return r;
        String[] parts = a.arg.split("\\|", 3);
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(Long.parseLong(parts[0]));
        Link.Result res = ClockLink.set(ctx, c.get(Calendar.HOUR_OF_DAY), c.get(Calendar.MINUTE),
                ClockLink.daysMask(parts.length > 2 ? parts[2] : ""), parts.length > 1 ? parts[1] : "");
        if (!res.ok) {
            Files.log("השעון הנלווה לא קבע שעון: " + res.error + " - דרך השעון של המכשיר");
            return r;
        }
        r.actions.remove(a);
        long next = res.num("next_at");
        if (next > 0) {
            boolean once = parts.length < 3 || parts[2].trim().length() == 0;
            java.util.regex.Matcher hm = Pattern.compile("ב-\\d\\d?:\\d\\d").matcher(r.text);
            // פעם אחת: "שעון מעורר: היום ב-06:30" (בלי לחזור על השעה); חוזר: מוסיפים מתי הצלצול הקרוב
            if (once && hm.find()) r.text = r.text.substring(0, hm.start()).replaceFirst("מחר $", "") + whenText(next) + r.text.substring(hm.end());
            else r.text = r.text + "\nהצלצול הקרוב: " + whenText(next) + ".";
        }
        return openButton(r, Link.CLOCK, "פתח את השעון");
    }

    Reply zmanAlarm(ZmanSpec z) {
        String label = z.rest.trim().replaceFirst("^(כדי |ש|ל)\\s+", "").trim();
        boolean daily = label.matches(".*(כל יום|כל בוקר).*");
        label = label.replaceAll("(כל יום|כל בוקר)", "").trim();
        if (ClockLink.available(ctx)) {
            Link.Result res = ClockLink.setZman(ctx, z.idx, z.offset, daily ? 127 : 0, label);
            if (res.ok) {
                long next = res.num("next_at");
                Reply r = new Reply("שעון מעורר " + z.describe() + " (" + city().name + ")"
                        + (next > 0 ? "\nיצלצל " + whenText(next) + "." : "")
                        + (daily ? "\nהשעה מחושבת מחדש בכל יום." : ""));
                r.speech = "קבעתי שעון מעורר " + z.describe() + (next > 0 ? ", " + whenText(next) : "");
                return openButton(r, Link.CLOCK, "פתח את השעון");
            }
            if (!res.unsupported()) return linkFail(res, Link.CLOCK);
        }
        // בלי השעון הנלווה: שעה קבועה, מחושבת לפי היום הקרוב
        Calendar day = Calendar.getInstance();
        long at = Reminders.timeOn(ctx, day, z.time());
        if (at > 0 && at <= System.currentTimeMillis()) {
            day.add(Calendar.DAY_OF_MONTH, 1);
            at = Reminders.timeOn(ctx, day, z.time());
        }
        if (at <= 0) return fail("לא הצלחתי לחשב את זמני היום לעיר שבהגדרות.");
        Reply r = new Reply("שעון מעורר " + whenText(at) + ", " + z.describe() + " (" + city().name + ")."
                + "\nהשעה חושבה ליום הזה בלבד. שעון שמתעדכן לפי הזמנים בכל יום - באפליקציה \"שעון\" של העוזר.");
        r.speech = "קובע שעון מעורר " + whenText(at) + ", " + z.describe();
        r.act(Action.Kind.ALARM, null, at + "|" + label + "|");
        return r;
    }

    @Override
    Reply timer(String rest) {
        Reply r = super.timer(rest);
        if (!ClockLink.available(ctx)) return r;
        Action a = null;
        for (Action x : r.actions) if (x.kind == Action.Kind.TIMER) a = x;
        if (a == null) return r;
        int sec = Integer.parseInt(a.arg.substring(0, a.arg.indexOf('|')));
        Link.Result res = ClockLink.timerSet(ctx, sec, "");
        if (!res.ok) {
            Files.log("השעון הנלווה לא הפעיל טיימר: " + res.error + " - טיימר פנימי");
            return r;
        }
        r.actions.clear();
        r.text = "הטיימר הופעל באפליקציה \"שעון\". כשהזמן ייגמר היא תצלצל.";
        r.act(Action.Kind.ASK, "כמה נשאר", "כמה נשאר בטיימר").act(Action.Kind.ASK, "בטל טיימר", "בטל טיימר");
        return r;
    }

    /** הטיימרים הפנימיים (תזכורות "הטיימר הסתיים" שעוד לא הגיעו). */
    List<Reminders.Item> internalTimers() {
        List<Reminders.Item> out = new ArrayList<>();
        long now = System.currentTimeMillis();
        for (Reminders.Item i : Reminders.all(ctx)) if (TIMER_DONE.equals(i.text) && !i.repeats() && i.at > now) out.add(i);
        return out;
    }

    Reply cancelTimer() {
        int n = 0;
        if (ClockLink.available(ctx)) {
            Link.Result res = ClockLink.timerCancel(ctx, 0);
            if (res.ok) n += (int) res.num("count");
            else if (!res.unsupported()) return linkFail(res, Link.CLOCK);
        }
        for (Reminders.Item i : internalTimers()) {
            Reminders.remove(ctx, i.id);
            n++;
        }
        if (n == 0) return new Reply("אין טיימר פעיל.");
        Reply r = new Reply(n == 1 ? "הטיימר בוטל." : n + " טיימרים בוטלו.");
        r.speech = r.text;
        return r;
    }

    /**
     * הארכת הטיימר הקרוב ב-addMin דקות: מבטלים אותו ומפעילים טיימר חדש לזמן שנשאר ועוד התוספת.
     * אין טיימר פעיל - טיימר חדש לזמן הזה.
     */
    Reply extendTimer(int addMin) {
        long now = System.currentTimeMillis();
        long end = -1, clockId = -1;
        Reminders.Item inner = null;
        if (ClockLink.available(ctx)) {
            Link.Result res = ClockLink.timerList(ctx);
            if (res.ok) for (JSONObject o : res.list()) {
                if (!"running".equals(o.optString("state"))) continue;
                long e = o.optLong("end_at", 0);
                if (e <= 0) e = now + o.optLong("left", 0) * 1000L;
                if (e > now && (end < 0 || e < end)) {
                    end = e;
                    clockId = o.optLong("id", -1);
                }
            }
        }
        for (Reminders.Item i : internalTimers()) {
            if (end < 0 || i.at < end) {
                end = i.at;
                inner = i;
                clockId = -1;
            }
        }
        if (end < 0) return timer(addMin + " דקות");
        int sec = (int) Math.max(60, (end - now) / 1000 + addMin * 60L);
        if (inner != null) Reminders.remove(ctx, inner.id);
        else if (clockId > 0) {
            Link.Result res = ClockLink.timerCancel(ctx, clockId);
            if (!res.ok) return linkFail(res, Link.CLOCK);
            res = ClockLink.timerSet(ctx, sec, "");
            if (!res.ok) return linkFail(res, Link.CLOCK);
            Reply r = new Reply("הוספתי " + addMin + " דקות לטיימר. נשארו עכשיו " + leftText(sec * 1000L) + " (עד " + hm(now + sec * 1000L) + ").");
            r.speech = "הוספתי " + addMin + " דקות. נשארו " + leftText(sec * 1000L) + ".";
            return r.act(Action.Kind.ASK, "כמה נשאר", "כמה נשאר בטיימר");
        }
        Reply r = new Reply("הוספתי " + addMin + " דקות לטיימר. נשארו עכשיו " + leftText(sec * 1000L) + " (עד " + hm(now + sec * 1000L) + ").");
        r.speech = "הוספתי " + addMin + " דקות. נשארו " + leftText(sec * 1000L) + ".";
        r.act(Action.Kind.TIMER, null, sec + "|");
        return r.act(Action.Kind.ASK, "כמה נשאר", "כמה נשאר בטיימר");
    }

    Reply timerLeft() {
        long now = System.currentTimeMillis();
        List<long[]> all = new ArrayList<>(); // {סוף או זמן שנותר, 1 = מושהה}
        if (ClockLink.available(ctx)) {
            Link.Result res = ClockLink.timerList(ctx);
            if (res.ok) for (JSONObject o : res.list()) {
                String state = o.optString("state");
                if ("fired".equals(state)) continue;
                long left = o.optLong("left", 0) * 1000L;
                if ("paused".equals(state)) {
                    if (left > 0) all.add(new long[]{left, 1});
                    continue;
                }
                long end = o.optLong("end_at", 0);
                if (end <= 0 && left > 0) end = now + left;
                if (end > now) all.add(new long[]{end, 0});
            }
        }
        for (Reminders.Item i : internalTimers()) all.add(new long[]{i.at, 0});
        if (all.isEmpty()) return new Reply("אין טיימר פעיל.");
        Collections.sort(all, new java.util.Comparator<long[]>() { // הרצים קודם, לפי הסיום
            @Override public int compare(long[] a, long[] b) {
                if (a[1] != b[1]) return a[1] < b[1] ? -1 : 1;
                long x = a[1] == 1 ? a[0] : a[0] - now, y = b[1] == 1 ? b[0] : b[0] - now;
                return x < y ? -1 : x > y ? 1 : 0;
            }
        });
        StringBuilder sb = new StringBuilder();
        for (long[] e : all) {
            sb.append(sb.length() > 0 ? "\n" : "");
            if (e[1] == 1) sb.append("מושהה - נשארו ").append(leftText(e[0]));
            else sb.append("נשארו ").append(leftText(e[0] - now)).append(" (עד ").append(hm(e[0])).append(")");
        }
        Reply r = new Reply(sb.toString());
        r.title = all.size() == 1 ? "טיימר" : all.size() + " טיימרים";
        long[] f = all.get(0);
        r.speech = (f[1] == 1 ? "הטיימר מושהה, נשארו " + leftText(f[0]) : "נשארו " + leftText(f[0] - now))
                + (all.size() > 1 ? ", ועוד " + (all.size() - 1) + (all.size() == 2 ? " טיימר" : " טיימרים") : "");
        return r.act(Action.Kind.ASK, "בטל טיימר", "בטל טיימר");
    }

    // =====================================================================
    // פנקס
    // =====================================================================

    /** פתק אחד, משני המקורות: uid (בפנקס) או note (פנימי). */
    static final class AnyNote {
        final String uid, text;
        /** כותרת הפתק בפנקס ("" אם אין, או פתק פנימי). */
        String title = "";
        final long time;
        final Notes.Note note;

        AnyNote(String uid, String text, long time, Notes.Note note) {
            this.uid = uid;
            this.text = text;
            this.time = time;
            this.note = note;
        }

        static AnyNote of(JSONObject o) {
            String title = o.optString("title", ""), body = o.optString("text", o.optString("preview", ""));
            if (body.length() == 0) body = o.optString("display", "");
            String text = title.length() > 0 && body.length() > 0 && !body.startsWith(title) ? title + ": " + body : body.length() > 0 ? body : title;
            AnyNote n = new AnyNote(o.optString("uid", null), text, o.optLong("updated"), null);
            n.title = title;
            return n;
        }

        static AnyNote of(Notes.Note n) {
            return new AnyNote(null, n.text, n.time, n);
        }
    }

    boolean notesApp() {
        return NotesLink.available(ctx);
    }

    /** הפתקים החדשים קודם. q = חיפוש (או null). null = שגיאה בפנקס (ואז err[0] מלא). */
    List<AnyNote> findNotes(String q, int limit, Reply[] err) {
        List<AnyNote> l = foundNotes(q, limit, err);
        if (l == null || !l.isEmpty() || q == null || q.trim().indexOf(' ') < 0) return l;
        // "הפתק עם המידות של הארון": אותן מילים, לא אותו רצף
        List<AnyNote> all = foundNotes(null, 300, err);
        if (all != null) for (AnyNote n : all) if (l.size() < limit && sameWords(n.text, q)) l.add(n);
        return l;
    }

    private List<AnyNote> foundNotes(String q, int limit, Reply[] err) {
        List<AnyNote> out = new ArrayList<>();
        if (notesApp()) {
            Link.Result res = NotesLink.list(ctx, q, limit);
            if (res.ok) {
                for (JSONObject o : res.list()) out.add(AnyNote.of(o));
                return out;
            }
            if (!res.unsupported()) {
                err[0] = linkFail(res, Link.NOTES);
                return null;
            }
        }
        for (Notes.Note n : notes.all()) {
            if (q != null && !matches(n.text, q)) continue;
            out.add(AnyNote.of(n));
            if (out.size() >= limit) break;
        }
        return out;
    }

    static boolean matches(String text, String q) {
        for (String w : q.trim().split("\\s+")) {
            String core = w.length() > 2 && "הול".indexOf(w.charAt(0)) >= 0 ? w.substring(1) : w;
            if (!text.contains(w) && !text.contains(core)) return false;
        }
        return true;
    }

    private static final String SUM_VERB = "(?:ת|ל|מ)?סכ(?:ם|מי)|סיכום|ה?סכום|ה?סכומים|סך|(?:ת|ל)?חש(?:ב|בי|וב)|(?:ת|ל)?חבר";
    private static final Pattern SUM_ASK = Pattern.compile("^(?:(?:תגיד|תגידי|אמור|תראה|תעשה|עשה|תן|תביא|מה|מהו|כמה)(?: לי)? )?(?:זה |יוצא |יש )?(?:את )?(?:" + SUM_VERB + ")(?: .*|$)|^(?:כמה|מה) (?:יוצא |יש |זה )?(?:ביחד |יחד |בסך הכל )?ב(?:ה?פתק|ה?רשימה)(?: .*|$)|^(?:כמה|מה) יוצא .*(?:בסך הכל|ביחד|בפנקס|בפתק .*)$|^כמה .*(?:בסך הכל|ביחד|בפנקס|בפתק .*)$");
    private static final Pattern SUM_WORDS = Pattern.compile("(?:" + SUM_VERB + "|ה?כולל|ה?כללי|לי|לנו|את|של|מה|מהו|כמה|יוצא|יש|זה|תגידי?|אמור|תראה|תעשה|עשה|תן|תביא|כל|הכל|הכול|סה\"כ|ביחד|יחד|בסך|בבקשה|ישר|מתוך|מ|ב|שלי"
            + "|ש?[מבשהל]?ה?פתק|ש?[מבשהל]?ה?פנקס|ש?[מבשהל]?ה?רשימה|[מבשהל]?רשימת|שכתוב|שכתובים|שרשום|שרשומים|שרשמתי|שכתבתי|בשם|שנקרא|שנקראת|שם|כתוב|רשום|ב?תוך|ה?מספרים|שב)");

    /** השם של הפתק בבקשה לסכום: "סכם לי את הסכום הכולל בפתק חובות בפנקס" -> "חובות". "" = לא נאמר שם. null = לא בקשה כזו. */
    static String sumNoteName(String t) {
        if (t.matches(".*\\d.*") || !SUM_ASK.matcher(t).matches()) return null;
        StringBuilder b = new StringBuilder();
        for (String w : t.split(" ")) if (!SUM_WORDS.matcher(w).matches()) b.append(b.length() > 0 ? " " : "").append(w);
        return b.toString();
    }

    private static boolean titled(String title, String name) {
        String a = " " + Commands.key(title) + " ", b = Commands.key(name);
        return b.length() > 1 && (a.contains(" " + b + " ") || a.contains(" ה" + b + " ") || b.startsWith("ה") && b.length() > 3 && a.contains(" " + b.substring(1) + " "));
    }

    /** "סכם לי את הסכום הכולל בפתק חובות בפנקס": קורא את הפתק לבד, בלי הדבקה. null = לא בקשה כזו. */
    Reply noteSum(String t) {
        String name = sumNoteName(t);
        if (name == null) return null;
        boolean said = t.matches(".*(?:פתק|פנקס).*"), last = name.matches("(?:ה?אחרון|ה?אחרונה)?");
        if (last && !said) return null;
        Reply[] err = {null};
        List<AnyNote> l = findNotes(null, last ? 1 : 200, err), hits = new ArrayList<>();
        if (l == null) return said ? err[0] : null;
        if (last) hits.addAll(l);
        else for (AnyNote n : l) if (titled(n.title.length() > 0 ? n.title : n.text.split("[\\n,:.]")[0], name)) hits.add(n);
        // "סכם את רשימת החובות", בלי לומר שהיא בפנקס: רק כשיש פתק בשם הזה
        if (hits.isEmpty() && !said) {
            if (!t.matches(".*(?:^| )(?:ה)?רשימ\\S*.*") || t.matches(".*\\d.*")) return null;
            Reply r = fail("לא מצאתי פתק בשם \"" + name + "\". אפשר לומר את השם המדויק: \"סכם את הפתק ...\", או להדביק כאן את הרשימה עצמה.");
            r.sure = true;
            return r;
        }
        if (hits.isEmpty()) {
            List<AnyNote> in = findNotes(name, 5, err);
            if (in != null) hits.addAll(in);
        }
        if (hits.isEmpty()) return fail(last ? "אין פתקים." : "לא מצאתי פתק בשם \"" + name + "\".");
        if (hits.size() > 1) for (AnyNote n : hits) if (Commands.key(n.title).equals(Commands.key(name))) {
            hits = new ArrayList<>(java.util.Collections.singletonList(n));
            break;
        }
        if (hits.size() > 1) {
            Reply r = new Reply("איזה פתק לסכם?");
            for (AnyNote n : hits) {
                String s = n.title.length() > 0 ? n.title : n.text.split("\\n")[0];
                if (s.length() > 40) s = s.substring(0, 40);
                if (r.choices.size() < 6) r.choices.add(new Action(Action.Kind.ASK, s, "סכם את הפתק " + s.replaceAll("[\\d:,.\\-]+", " ").trim()));
            }
            r.secret = true;
            return r;
        }
        AnyNote n = hits.get(0);
        String body = n.text, title = n.title.length() > 0 ? n.title : last ? "הפתק האחרון" : name;
        if (n.uid != null) { // ברשימה יש רק את תחילת הפתק
            Link.Result g = NotesLink.get(ctx, n.uid, 0);
            if (!g.ok) return linkFail(g, Link.NOTES);
            if (g.str("text") != null) body = g.str("text");
            else if (g.str("body") != null) body = g.str("body");
        }
        Reply r = sumOf(body);
        if (r == null) {
            r = new Reply("בפתק \"" + title + "\" לא מצאתי סכומים לספור.");
            r.sure = true;
        } else r.title = title + ": " + r.title;
        r.secret = true;
        if (n.uid != null) r.act(Action.Kind.INTENT, "פתח בפנקס", uri(NotesLink.open(n.uid)));
        return r;
    }

    /** הסכום של טקסט שכולו רשימה (פתק). null = אין בו סכומים. */
    Reply sumOf(String body) {
        Reply r = pastedList("סכם:\n" + body);
        return r != null ? r : body.matches("(?s).*\\d.*") ? sumList(body) : null;
    }

    Reply notesCommands(String t) {
        Matcher m;
        if (t.matches("^(קרא|תקרא|הקרא|תקריא|הקריאי|תקריאי|מה)( לי)?( את)?( כתוב ב| רשום ב)? ?(ה)?פתק (ה)?אחרון$")) return readNote(null);
        if ((m = Pattern.compile("^(קרא|תקרא|הקרא|תקריא|הקריאי|תקריאי)( לי)?( את)? (ה)?פתק (על|של|בנושא|לגבי|עם|ש)\\s*(.+)$").matcher(t)).find()) {
            return readNote(m.group(6));
        }
        if ((m = Pattern.compile("^(הוסף|תוסיף|הוסיפי|תוסיפי|תכתוב|כתוב)\\s+(?:אל\\s+)?ל?ה?פתק\\s+ה?אחרון\\s*(?:את\\s+)?(.+)$").matcher(t)).find()) {
            return appendLast(m.group(2));
        }
        if ((m = Pattern.compile("^(הוסף|תוסיף|הוסיפי|תוסיפי|תכתוב|כתוב|רשום|תרשום)\\s+(?:אל\\s+)?(?:ל|ב)ה?פתק\\s+(?:של\\s+|בשם\\s+|על\\s+)?(.+)$").matcher(t)).find()) {
            return appendNamed(m.group(2));
        }
        if (t.matches("^(מחק|תמחק|מחקי|תמחקי|מרחק)( את)? (ה)?פתק (ה)?אחרון$")) return deleteLastNote();
        if (t.matches("^(כמה|מספר) (ה)?פתקים( יש לי| יש| שלי| שמורים)?$")) return countNotes();
        if (t.matches("^(מחק|נקה|תמחק) (את )?(כל )?(ה)?פתקים$") && notesApp()) {
            return openButton(new Reply("מחיקה של כל הפתקים נעשית רק בפנקס עצמו (יש שם סל מחזור)."), Link.NOTES, "פתח את הפנקס");
        }
        return null;
    }

    Reply readNote(String q) {
        Reply[] err = {null};
        List<AnyNote> l = findNotes(q, 3, err);
        if (l == null) return err[0];
        if (l.isEmpty()) return new Reply(q == null ? "אין פתקים." : "לא מצאתי פתק על \"" + q + "\".");
        AnyNote n = l.get(0);
        Reply r = new Reply(n.text);
        r.title = q == null ? "הפתק האחרון (" + ago(n.time) + ")" : "פתק (" + ago(n.time) + ")";
        r.speech = n.text;
        r.secret = true;
        if (n.uid != null) r.act(Action.Kind.INTENT, "פתח בפנקס", uri(NotesLink.open(n.uid)));
        if (l.size() > 1 && q != null) r.act(Action.Kind.ASK, "כל הפתקים על " + q, "מה רשמתי על " + q);
        return r;
    }

    /**
     * "תוסיף לפתק קניות חלב": הפתק שהכותרת שלו (או תחילת הטקסט, בפתק פנימי) היא תחילת המשפט, והשאר נוסף אליו.
     * קודם "תוסיף לפתק X" לא הובן בכלל (מהיומן, 17.12.2026).
     */
    Reply appendNamed(String rest) {
        Reply[] err = {null};
        List<AnyNote> l = findNotes(null, 60, err);
        if (l == null) return err[0];
        AnyNote best = null;
        int bestLen = 0;
        String restKey = " " + Commands.key(rest) + " ";
        for (AnyNote n : l) {
            String name = n.title.length() > 0 ? n.title : n.text.split("[\\n,:.]")[0];
            String k = Commands.key(name);
            if (k.length() < 2 || k.length() <= bestLen) continue;
            if (restKey.startsWith(" " + k + " ") || restKey.startsWith(" ה" + k + " ")) {
                best = n;
                bestLen = k.length();
            }
        }
        // "לפתק חתונה כיסאות" והפתק מתחיל ב"חתונה אולם ותזמורת": המילה הראשונה, כשיש רק פתק אחד כזה
        if (best == null) {
            String first = Commands.key(rest.trim().split("\\s+")[0]);
            int same = 0;
            if (first.length() > 2) for (AnyNote n : l) {
                String k = Commands.key(n.title.length() > 0 ? n.title : n.text.split("[\\n,:.]")[0]) + " ";
                if (!k.startsWith(first + " ")) continue;
                best = n;
                same++;
            }
            if (same == 1) bestLen = first.length();
            else best = null;
        }
        if (best == null) {
            Reply r = fail("לא מצאתי פתק בשם שבתחילת הבקשה. אפשר לומר \"תוסיף לפתק האחרון ...\" או \"רשום פתק ...\".");
            r.act(Action.Kind.ASK, "רשום כפתק חדש", "רשום פתק " + rest);
            return r;
        }
        String[] restWords = rest.trim().split("\\s+");
        int nameWords = 0, len = 0;
        // כמה מילים מהמשפט הן שם הפתק
        while (nameWords < restWords.length && len < bestLen) {
            len += Commands.key(restWords[nameWords]).length() + (len > 0 ? 1 : 0);
            nameWords++;
        }
        StringBuilder text = new StringBuilder();
        for (int i = nameWords; i < restWords.length; i++) text.append(i > nameWords ? " " : "").append(restWords[i]);
        String add = text.toString().replaceFirst("^(את|ש)\\s+", "").trim();
        String label = best.title.length() > 0 ? best.title : restWords[0];
        if (add.length() == 0) return new Reply("מה להוסיף לפתק \"" + label + "\"?");
        if (best.uid != null) {
            Link.Result a = NotesLink.append(ctx, best.uid, add);
            if (!a.ok) return linkFail(a, Link.NOTES);
            Reply r = new Reply(add);
            r.title = "נוסף לפתק " + label;
            r.speech = "הוספתי לפתק " + label + ": " + add;
            return r.act(Action.Kind.INTENT, "פתח בפנקס", uri(NotesLink.open(best.uid)));
        }
        try {
            Notes.Note n = notes.append(best.note, add);
            if (n == null) return fail("לא מצאתי את הפתק.");
            Reply r = new Reply(n.text);
            r.title = "נוסף לפתק";
            r.speech = "הוספתי לפתק: " + add;
            return r;
        } catch (java.io.IOException e) {
            return fail("לא הצלחתי לשמור: " + Files.why(e));
        }
    }

    Reply appendLast(String more) {
        String text = more.trim();
        if (notesApp()) {
            Link.Result cnt = NotesLink.count(ctx);
            if (cnt.ok && cnt.num("count") == 0) return new Reply("אין פתקים. אפשר לומר \"רשום פתק...\".");
            Link.Result g = NotesLink.get(ctx, null, 1);
            if (g.ok) {
                String uid = g.str("uid");
                Link.Result a = NotesLink.append(ctx, uid, text);
                if (!a.ok) return linkFail(a, Link.NOTES);
                Reply r = new Reply(text);
                r.title = "נוסף לפתק האחרון";
                r.speech = "הוספתי לפתק האחרון: " + text;
                return r.act(Action.Kind.INTENT, "פתח בפנקס", uri(NotesLink.open(uid)));
            }
            if (!g.unsupported()) return linkFail(g, Link.NOTES);
        }
        Notes.Note last = notes.latest();
        if (last == null) return new Reply("אין פתקים. אפשר לומר \"רשום פתק...\".");
        try {
            Notes.Note n = notes.append(last, text);
            if (n == null) return fail("לא מצאתי את הפתק האחרון.");
            Reply r = new Reply(n.text);
            r.title = "נוסף לפתק האחרון";
            r.speech = "הוספתי לפתק האחרון: " + text;
            return r;
        } catch (java.io.IOException e) {
            return fail("לא הצלחתי לשמור: " + Files.why(e));
        }
    }

    Reply deleteLastNote() {
        Reply[] err = {null};
        List<AnyNote> l = findNotes(null, 1, err);
        if (l == null) return err[0];
        if (l.isEmpty()) return new Reply("אין פתקים.");
        final AnyNote n = l.get(0);
        pendingLater = new Later() {
            @Override public Reply run() {
                if (n.uid != null) {
                    Link.Result res = NotesLink.delete(ctx, n.uid);
                    return res.ok ? new Reply("הפתק הועבר לסל המחזור של הפנקס.") : linkFail(res, Link.NOTES);
                }
                try {
                    return notes.remove(n.note) ? new Reply("הפתק נמחק (עותק נשמר בקובץ notes.deleted.txt).") : fail("לא מצאתי את הפתק.");
                } catch (java.io.IOException e) {
                    return fail("המחיקה נכשלה: " + Files.why(e));
                }
            }
        };
        Reply r = new Reply(n.text);
        r.title = "למחוק את הפתק האחרון?";
        r.speech = "למחוק את הפתק: " + n.text + "?";
        return r.act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
    }

    Reply countNotes() {
        int n;
        if (notesApp()) {
            Link.Result res = NotesLink.count(ctx);
            if (!res.ok) return linkFail(res, Link.NOTES);
            n = (int) res.num("count");
        } else {
            n = notes.all().size();
        }
        Reply r = new Reply(n == 0 ? "אין פתקים." : n == 1 ? "יש פתק אחד." : "יש " + n + " פתקים.");
        if (n > 0) r.act(Action.Kind.ASK, "הפתקים שלי", "הפתקים שלי");
        return r;
    }

    @Override
    Reply addNote(String text) {
        if (!notesApp()) return super.addNote(text);
        Link.Result res = NotesLink.add(ctx, text, null);
        if (!res.ok) {
            if (res.unsupported()) return super.addNote(text);
            return linkFail(res, Link.NOTES);
        }
        Reply r = new Reply(text);
        r.title = "נרשם בפנקס";
        r.speech = "רשמתי: " + text;
        String uid = res.str("uid");
        if (uid != null) r.act(Action.Kind.INTENT, "פתח בפנקס", uri(NotesLink.open(uid)));
        return r;
    }

    @Override
    Reply listNotes() {
        if (!notesApp()) return super.listNotes();
        return notesReply(null);
    }

    @Override
    Reply searchNotes(String q) {
        if (!notesApp()) return super.searchNotes(q);
        return notesReply(q.trim());
    }

    Reply notesReply(String q) {
        Reply[] err = {null};
        List<AnyNote> l = findNotes(q, 10, err);
        if (l == null) return err[0];
        if (l.isEmpty()) return new Reply(q == null ? "אין פתקים. אפשר לומר למשל \"רשום פתק לקנות חלב\"." : "לא מצאתי פתק על \"" + q + "\".");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            sb.append("• ").append(l.get(i).text).append("  (").append(ago(l.get(i).time)).append(")\n");
            if (i < 5) sp.append(l.get(i).text).append(". ");
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = l.size() == 1 ? "פתק אחד" : l.size() + " פתקים" + (l.size() >= 10 ? " אחרונים" : "");
        r.speech = r.title + ". " + sp;
        r.secret = true;
        return openButton(r, Link.NOTES, "פתח את הפנקס");
    }

    // =====================================================================
    // לוח: ימי זיכרון וימי הולדת
    // =====================================================================

    static final Pattern ADD_EVENT = Pattern.compile("^(?:תוסיף|הוסף|תוסיפי|הוסיפי|תרשום|רשום|תשמור|שמור|קבע|תקבע)?\\s*(?:לי\\s+)?(?:את\\s+)?"
            + "(יום זיכרון|יום הזיכרון|יארצייט|יאהרצייט|יום השנה|יום פטירה|יום הולדת|יום ההולדת)\\s+(.+)$");

    /** "בי' שבט" -> "י' שבט", "בכ"ה כסלו" -> "כ"ה כסלו" (DateTalk מזהה יום בלי ב' צמודה). */
    static String unglueDate(String s) {
        return (" " + s).replaceAll("\\sב-?(?=[א-ת]{1,2}['\"])", " ").replaceAll("\\sב-(?=\\d)", " ").trim();
    }

    Reply luachCommands(String t) {
        Matcher m;
        if ((m = ADD_EVENT.matcher(t)).find()) {
            DateTalk.Heb h = DateTalk.hebrew(unglueDate(m.group(2)));
            if (h != null) return addYearly(m.group(1).contains("הולדת") ? LuachLink.BIRTHDAY : LuachLink.YAHRZEIT, h);
            return fail("באיזה תאריך עברי? למשל: \"תוסיף יום זיכרון לאבא בי' שבט\" או \"יום הולדת ליוסי בכ\"ה כסלו\".");
        }
        if ((m = Pattern.compile("^(מתי|מה|אילו|איזה|הקרא|תקריא)( לי)?( את)? (ה)?(ימי|יום|אירועי|אירועים)( ה| )?(הולדת|זיכרון|השנה)?\\s*(ה)?(קרובים|קרוב|הבאים|הבא|בלוח)$").matcher(t)).find()) {
            String k = m.group(7);
            return upcoming(k == null ? null : k.equals("הולדת") ? LuachLink.BIRTHDAY : LuachLink.YAHRZEIT);
        }
        if ((m = Pattern.compile("^(מה יש לי|מה יש|מה קורה|מה בלוח|מה כתוב בלוח)\\s+(ביום|בתאריך|ב)?\\s*(.+)$").matcher(t)).find()) {
            DateTalk.Heb h = DateTalk.hebrew(unglueDate(m.group(3)));
            if (h != null && h.rest.trim().length() == 0) return hebrewDay(h);
        }
        return null;
    }

    Reply addYearly(String kind, DateTalk.Heb h) {
        String name = h.rest.trim().replaceFirst("^(של|ל|ל-)\\s+", "").replaceFirst("^ל(?=[א-ת]{2})", "").trim();
        String what = (LuachLink.BIRTHDAY.equals(kind) ? "יום הולדת" : "יום זיכרון") + (name.length() > 0 ? " ל" + name : "");
        String date = HebDate.gematria(h.day) + " ב" + Reminders.kindName(h.kind);
        if (LuachLink.available(ctx)) {
            Link.Result res = LuachLink.addHebrewYearly(ctx, what, kind, h.day, Reminders.kindName(h.kind));
            if (res.ok) {
                Reply r = new Reply(what + "\nכל שנה ב" + date + (res.str("date") != null ? "\nהקרוב: " + res.str("date") : ""));
                r.title = "נשמר בלוח";
                r.speech = "שמרתי בלוח: " + what + ", " + date;
                Intent open = LuachLink.openAt(ctx, res.str("next"));
                if (open != null) r.act(Action.Kind.INTENT, "פתח את הלוח", uri(open));
                return r;
            }
            if (!res.unsupported()) return linkFail(res, Link.LUACH);
        }
        // בלי הלוח: תזכורת שנתית עברית בעוזר (בבוקר של היום עצמו)
        String rule = Reminders.yearlyRule(h.kind, h.day, "09:00");
        long at = Reminders.next(ctx, rule, System.currentTimeMillis());
        if (at <= 0) return fail("לא הצלחתי לחשב את התאריך.");
        try {
            Reminders.Item it = Reminders.add(ctx, at, what + " (" + date + ")", rule);
            boolean adar = h.kind == DateTalk.ADAR;
            Reply r = new Reply(it.text + "\n" + it.when(Calendar.getInstance())
                    + (adar ? "\nבשנה מעוברת: " + Prefs.ADAR_NAMES[Prefs.adarRule(ctx)] + " (אפשר לשנות בהגדרות > זמנים ותזכורות)." : ""));
            r.title = "תזכורת שנתית";
            r.speech = "בסדר, אזכיר לך כל שנה ב" + date + ": " + what;
            return r;
        } catch (java.io.IOException e) {
            return fail("לא הצלחתי לשמור את התזכורת: " + Files.why(e));
        }
    }

    /** הטקסט שהלוח מכין להצגה (עם מספר השנים והשעה); בגרסה בלי label - הכותרת. */
    static String luachLabel(JSONObject o) {
        String l = o.optString("label", "");
        return l.length() > 0 ? l : o.optString("title", "");
    }

    /** "2027-01-17" -> "17.1.2027"; טקסט אחר - כמו שהוא. */
    static String gregShort(String d) {
        java.util.regex.Matcher m = Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})$").matcher(d);
        return m.find() ? Integer.parseInt(m.group(3)) + "." + Integer.parseInt(m.group(2)) + "." + m.group(1) : d;
    }

    Reply upcoming(String kind) {
        String label = LuachLink.BIRTHDAY.equals(kind) ? "ימי הולדת" : LuachLink.YAHRZEIT.equals(kind) ? "ימי זיכרון" : "אירועים";
        List<String> lines = new ArrayList<>();
        if (LuachLink.available(ctx)) {
            Link.Result res = LuachLink.upcoming(ctx, 5, kind);
            if (res.ok) {
                for (JSONObject o : res.list()) {
                    String heb = o.optString("hebrew", o.optString("heb", ""));
                    String date = gregShort(o.optString("date", ""));
                    lines.add(luachLabel(o) + " - " + (heb.length() > 0 ? heb + (date.length() > 0 ? ", " : "") : "") + date);
                }
            } else if (!res.unsupported()) {
                return linkFail(res, Link.LUACH);
            }
        } else {
            List<Reminders.Item> l = new ArrayList<>();
            for (Reminders.Item i : Reminders.all(ctx)) {
                if (Reminders.yearly(i.rule.replaceFirst("@.*", "")) == null) continue;
                if (kind != null && !i.text.startsWith(LuachLink.BIRTHDAY.equals(kind) ? "יום הולדת" : "יום זיכרון")) continue;
                l.add(i);
            }
            Collections.sort(l, new Comparator<Reminders.Item>() {
                @Override public int compare(Reminders.Item a, Reminders.Item b) { return Long.compare(a.at, b.at); }
            });
            for (int k = 0; k < l.size() && k < 5; k++) lines.add(l.get(k).text + " - " + whenText(l.get(k).at).replaceFirst(" ב-\\d\\d:\\d\\d$", ""));
        }
        if (lines.isEmpty()) return new Reply("אין " + label + " שמורים. אפשר לומר למשל \"" + (LuachLink.YAHRZEIT.equals(kind) ? "תוסיף יום זיכרון לאבא בי' שבט" : "תוסיף יום הולדת ליוסי בכ\"ה כסלו") + "\".");
        Reply r = new Reply("• " + join(lines, "\n• "));
        r.title = label + " קרובים";
        r.speech = r.title + ": " + join(lines.subList(0, Math.min(3, lines.size())), ". ");
        return r;
    }

    Reply hebrewDay(DateTalk.Heb h) {
        long today = HebDate.rdOf(Calendar.getInstance());
        List<long[]> rds = DateTalk.hebRds(h, today, DateTalk.UPCOMING);
        if (rds.isEmpty()) return fail("אין תאריך כזה בשנה הקרובה.");
        long rd = rds.get(0)[0];
        Calendar day = HebDate.toCalendar(rd);
        String heb = HebDate.gematria(h.day) + " ב" + HebDate.monthName((int) rds.get(0)[1], (int) rds.get(0)[2]);
        List<String> items = new ArrayList<>();
        String extra = "";
        if (LuachLink.available(ctx)) {
            Link.Result res = LuachLink.day(ctx, new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(day.getTime()));
            if (res.ok) {
                if (res.str("holiday") != null && res.str("holiday").length() > 0) extra += "\n" + res.str("holiday");
                String par = res.str("parasha");
                if (par != null && par.length() > 0) extra += "\n" + (par.startsWith("פרשת") ? par : "פרשת " + par);
                for (JSONObject o : res.list()) items.add(luachLabel(o));
            } else if (!res.unsupported()) {
                return linkFail(res, Link.LUACH);
            }
        }
        long from = day.getTimeInMillis();
        Calendar end = (Calendar) day.clone();
        end.add(Calendar.DAY_OF_MONTH, 1);
        long to = end.getTimeInMillis();
        for (Reminders.Item i : Reminders.all(ctx)) if (i.at >= from && i.at < to) items.add("תזכורת " + hm(i.at) + ": " + i.text);
        if (granted(android.Manifest.permission.READ_CALENDAR)) {
            try {
                List<PhoneCalendar.Event> ev = PhoneCalendar.between(ctx, from, to);
                if (ev != null) for (PhoneCalendar.Event e : ev) items.add(e.time() + ": " + e.title);
            } catch (Throwable ignored) {
            }
        }
        String head = heb + " - " + dayName(day) + ", " + gregText(day) + extra;
        Reply r = new Reply(items.isEmpty() ? head + "\n\nאין אירועים ביום הזה." : head + "\n\n• " + join(items, "\n• "));
        r.title = heb;
        r.speech = items.isEmpty() ? heb + ", " + dayName(day) + ". אין אירועים." : heb + ": " + join(items, ". ");
        return r;
    }

    /** הסיכום היומי: גם האירועים של היום מהלוח הנלווה. */
    @Override
    Reply daily(boolean greet) {
        Reply r = super.daily(greet);
        if (!LuachLink.available(ctx)) return r;
        try {
            Link.Result res = LuachLink.day(ctx, new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(new java.util.Date()));
            if (!res.ok) return r;
            List<String> ev = new ArrayList<>();
            for (JSONObject o : res.list()) ev.add(luachLabel(o));
            if (ev.isEmpty()) return r;
            r.text = r.text + "\n\nבלוח היום:\n• " + join(ev, "\n• ");
            if (r.speech != null) r.speech = r.speech + "בלוח היום: " + join(ev, ". ") + ". ";
        } catch (Throwable ignored) {
        }
        return r;
    }

    // =====================================================================
    // מקליט
    // =====================================================================

    String recorderState() {
        if (!RecorderLink.available(ctx)) return null;
        Link.Result s = RecorderLink.status(ctx);
        return s.ok ? s.str("state") : null;
    }

    Reply recorderCommands(String t) {
        Matcher m;
        if ((m = Pattern.compile("^(הקלט|תקליט|תקליטי|הקליטי|התחל הקלטה של|תתחיל להקליט)( את)? (ה)?(פגישה|שיעור|הרצאה|שיחה|אסיפה|דרשה)( .*)?$").matcher(t)).find()
                || t.matches("^(הקלטה ארוכה|הקלטת פגישה|הקלטה של פגישה)$")) {
            if (!RecorderLink.available(ctx)) return null; // הקלטה רגילה בעוזר
            String name = m != null && m.find(0) && m.group(4) != null ? m.group(4) : "פגישה";
            Link.Result res = RecorderLink.start(ctx, name);
            boolean screen = !res.ok && res.data != null && res.data.getBoolean("need_activity");
            if (!res.ok && !screen) return linkFail(res, Link.RECORDER);
            Reply r = new Reply("ההקלטה ממשיכה גם כשהמסך כבוי. לעצירה: \"עצור הקלטה\".");
            // אנדרואיד 11+: מהרקע אין גישה למיקרופון - המסך של המקליט נפתח ומתחיל להקליט מיד
            if (screen) r.act(Action.Kind.INTENT, null, uri(RecorderLink.recordIntent(name)));
            r.title = "מקליט " + name + " במקליט...";
            r.speech = "";
            r.act(Action.Kind.ASK, "עצור הקלטה", "עצור הקלטה").act(Action.Kind.ASK, "השהה", "השהה הקלטה");
            return r;
        }
        if (t.matches("^(עצור|תעצור|הפסק|תפסיק|סיים|תסיים|עצרי|סיימי)( את)? (ה)?הקלטה$")) {
            String st = recorderState();
            if (st == null || st.equals("idle")) return null; // ההקלטה של העוזר עצמו
            Link.Result res = RecorderLink.stop(ctx);
            if (!res.ok) return linkFail(res, Link.RECORDER);
            if ("saving".equals(res.str("state"))) {
                Reply r = new Reply("ההקלטה נעצרה ונשמרת עכשיו. היא תופיע ב\"ההקלטות שלי\".");
                r.speech = "ההקלטה נעצרה.";
                return r;
            }
            String path = res.str("path"), u = res.str("uri");
            long dur = res.num("duration_ms");
            Reply r = new Reply("ההקלטה נשמרה" + (dur > 0 ? " (" + leftText(dur) + ")" : "") + ".");
            r.speech = r.text;
            if (path != null && path.length() > 0) r.act(Action.Kind.PLAY, "השמע", path);
            else if (u != null && u.length() > 0) {
                android.content.Intent v = new android.content.Intent(android.content.Intent.ACTION_VIEW)
                        .setDataAndType(android.net.Uri.parse(u), "audio/*")
                        .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
                r.act(Action.Kind.INTENT, "השמע", uri(v));
            }
            return r;
        }
        if (t.matches("^(השהה|תשהה|השהי|תשהי|עצור רגע)( את)? (ה)?הקלטה$")) {
            if (!"recording".equals(recorderState())) return fail("השהיה אפשרית רק בהקלטה שרצה באפליקציה \"מקליט\".");
            Link.Result res = RecorderLink.pause(ctx);
            return res.ok ? new Reply("ההקלטה הושהתה. להמשך: \"המשך הקלטה\".") : linkFail(res, Link.RECORDER);
        }
        if (t.matches("^(המשך|תמשיך|המשיכי|תמשיכי)( את)? (ה)?הקלטה$|^(תמשיך|המשך) להקליט$")) {
            if (!"paused".equals(recorderState())) return fail("אין הקלטה מושהית במקליט.");
            Link.Result res = RecorderLink.resume(ctx);
            return res.ok ? new Reply("ממשיך להקליט.") : linkFail(res, Link.RECORDER);
        }
        if (t.matches("^(תסמן|סמן|סמני|תסמני|שים סימנייה|תשים סימנייה|סימנייה|סימניה|תוסיף סימנייה|הוסף סימנייה)( כאן| פה| בהקלטה)?$")) {
            String st = recorderState();
            if (!"recording".equals(st) && !"paused".equals(st)) return null;
            Link.Result res = RecorderLink.bookmark(ctx);
            if (!res.ok) return linkFail(res, Link.RECORDER);
            Reply r = new Reply("סימנייה " + res.num("bookmarks") + " נוספה, אחרי " + leftText(res.num("elapsed_ms")) + " מתחילת ההקלטה.");
            r.speech = "סימנתי.";
            return r;
        }
        if (t.matches("^(מה )?מצב (ה)?הקלטה$|^כמה זמן (אני )?(מקליט|הקלטתי)$")) {
            if (!RecorderLink.available(ctx)) return null;
            Link.Result s = RecorderLink.status(ctx);
            if (!s.ok) return linkFail(s, Link.RECORDER);
            String st = s.str("state");
            if (st == null || st.equals("idle")) return new Reply("אין הקלטה פעילה במקליט.");
            if (st.equals("saving")) return new Reply("ההקלטה האחרונה נשמרת עכשיו.");
            return new Reply((st.equals("paused") ? "ההקלטה מושהית" : "מקליט") + " כבר " + leftText(s.num("elapsed_ms")) + ".");
        }
        return null;
    }

    // =====================================================================
    // פתיחת האפליקציות
    // =====================================================================

    Reply openCompanion(String t) {
        Matcher m = Pattern.compile("^(פתח|תפתח|פתחי|תפתחי|כנס ל|תיכנס ל|תכנס ל)\\s*(את )?(ה)?(שעון|פנקס|לוח|מקליט)$").matcher(t);
        if (!m.find()) return null;
        String pkg = Link.PKGS[java.util.Arrays.asList(Link.NAMES).indexOf(m.group(4))];
        Intent i = Link.launch(ctx, pkg);
        if (i == null) return null; // לא מותקנת - כמו קודם (פתיחת אפליקציה לפי שם)
        return new Reply("פותח את ה" + m.group(4)).act(Action.Kind.INTENT, null, uri(i));
    }

    // =====================================================================
    // תמלול הקלטות (Core.transcribe): "תמלל את ההקלטה האחרונה"
    // =====================================================================

    Reply transcribeCmd(String t) {
        if (!t.matches("^(תמלל|תתמלל|לתמלל|תמללי|תעשה תמלול ל?|תעשה תמלול של|תמלול)( לי)?( את)? (ה)?(הקלטה|ההקלטה)( האחרונה| הקודמת)?$")
                && !t.matches("^(תמלל|תתמלל|תמללי)( לי)?( את)? (ה)?(פגישה|הפגישה)( האחרונה)?$")) return null;
        File last = lastRecording();
        if (last == null) return fail("לא מצאתי הקלטה לתמלול. אפשר להקליט עם \"הקלט פגישה\" או \"תקליט\".");
        int pos = Core.get(ctx).transcribe(last, true);
        String name = last.getName().replaceFirst("\\.[^.]+$", "");
        Reply r = new Reply("מתמלל את \"" + name + "\"" + (pos > 0 ? " (אחרי " + pos + " בתור)" : "")
                + ". זה לוקח בערך כאורך ההקלטה; התמלול יופיע כאן ויישמר בתיקייה Ozer/תמלולים.\n"
                + "בזמן התמלול אי אפשר לדבר אל העוזר - אפשר להקליד.");
        r.title = "תמלול";
        return r;
    }

    /** ההקלטה האחרונה: מהמקליט (אם מותקן) או מההקלטות של העוזר - החדשה מבין שתיהן. */
    File lastRecording() {
        File best = null;
        try {
            List<java.io.File> own = Capture.memos(ctx, 1);
            if (!own.isEmpty()) best = own.get(0);
        } catch (Throwable ignored) {
        }
        if (Link.available(ctx, Link.RECORDER)) {
            Link.Result res = RecorderLink.list(ctx, 1, "all");
            try {
                if (res.ok && res.str("json") != null) {
                    org.json.JSONArray a = new org.json.JSONArray(res.str("json"));
                    if (a.length() > 0) {
                        String p = a.getJSONObject(0).optString("path", "");
                        File f = p.length() > 0 ? new File(p) : null;
                        if (f != null && f.isFile() && (best == null || f.lastModified() > best.lastModified())) best = f;
                    }
                }
            } catch (Throwable e) {
                Files.log("רשימת ההקלטות של המקליט: " + e);
            }
        }
        return best;
    }

    // =====================================================================
    // תחבורה ציבורית - מובידוס (ari.moovidos.com). החוזה: INTENT_API.md שלה, וראה Moovidos
    // =====================================================================

    /** מספר (תחנה/קו) מתחילת הטקסט: ספרות או מילים ("אלפיים מאה שמונים ושש" / "שבעים ואחת"). null אם אין. */
    /** "עלות" של מסלול לסידור: דקות עד ההגעה (מהיציאה הראשונה של כולם) ועוד 8 דקות לכל החלפה. */
    static int journeyCost(JSONObject j) {
        return journeyCost(j.optString("departure"), j.optString("arrival"),
                j.has("duration_minutes") ? j.optInt("duration_minutes") : -1, j.optInt("transfers"));
    }

    /** בלי JSON - כדי שאפשר יהיה לבדוק ב-JVM (ב-CI אין שם org.json אמיתי). durMin < 0 = לא ידוע. */
    static int journeyCost(String departure, String arrival, int durMin, int transfers) {
        int arr = hhmm(arrival);
        int dep = hhmm(departure);
        int dur = durMin >= 0 ? durMin : arr >= 0 && dep >= 0 ? (arr - dep + 1440) % 1440 : 0;
        int base = arr >= 0 ? arr : dep >= 0 ? dep + dur : dur;
        // אחרי חצות: הגעה ב-00:10 מאוחרת מ-23:50
        if (dep >= 0 && arr >= 0 && arr < dep) base += 1440;
        return base + 8 * transfers;
    }

    static int hhmm(String s) {
        java.util.regex.Matcher m = Pattern.compile("^(\\d{1,2}):(\\d{2})").matcher(s == null ? "" : s.trim());
        return m.find() ? Integer.parseInt(m.group(1)) * 60 + Integer.parseInt(m.group(2)) : -1;
    }

    /** מספר החיוג לתחנה ("...,14193#*#") עם קו מסוים ("...,14193#9#"). */
    static String dialForLine(String num, String line) {
        if (!line.matches("[0-9]+[א-ת]?")) return num;
        return num.endsWith("#*#") ? num.substring(0, num.length() - 2) + line + "#" : num;
    }

    /** "2-2, 2, 7, 6, 4" / "2-6 ו-5-6": קבוצות ספרות שהמזהה הפריד - מספר אחד. */
    static String joinDigits(String s) {
        return s == null ? null : s.replaceAll("(?<=[0-9])\\s*(?:[-,.]|ו-?)\\s*(?=[0-9])", "");
    }

    static String leadingNumber(String s) {
        if (s == null) return null;
        String[] w = s.trim().split("\\s+");
        if (w.length == 0 || w[0].length() == 0) return null;
        HebNum.Num big = HebNum.big(w, 0); // "אלפיים חמש מאות שבעים וחמש"
        if (big != null) return String.valueOf(big.value);
        HebNum.Digits d = HebNum.digits(w, 0);
        return d == null ? null : d.digits;
    }

    // ---------- ניווט וחיפוש במפה (17.12.2026) ----------

    /** האפליקציה של הניווט האחרון - ל"בעצם לירושלים" מיד אחריו. */
    String lastNavPkg;

    /** "כתובת הבית שלי היא ...", "תנווט הביתה", "נווט לחיפה (בוייז)", "חפש במפה בית כנסת". */
    Reply navigate(String t) {
        Matcher m = Pattern.compile("^(?:תשמור |שמור |תרשום )?(?:את )?(?:ה)?כתובת (?:ה)?בית(?: שלי)?(?: היא| זו| זה|:)? (\\S.+)$|^(?:ה)?כתובת שלי (?:היא|זו|זה) (\\S.+)$|^אני גר ב(\\S.+)$").matcher(t);
        if (m.find()) {
            String addr = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : m.group(3);
            addr = addr.trim();
            if (addr.matches("^(שלי|היא|הבית)$")) return null;
            Prefs.setHomeAddress(ctx, addr);
            Reply r = new Reply("כתובת הבית: " + addr + ". מעכשיו \"תנווט הביתה\" ינווט לשם.");
            r.title = "נשמר";
            return r;
        }
        String chosen = null, s = t;
        // בחירה מהכפתורים: "... באפליקציה <שם>"
        Matcher pick = Pattern.compile("^(.+) באפליקציה (\\S.*)$").matcher(t);
        List<Navigate.App> apps = null;
        if (pick.find()) {
            apps = Navigate.installed(ctx);
            for (Navigate.App a : apps) {
                if (a.label.equalsIgnoreCase(pick.group(2).trim())) {
                    chosen = a.pkg;
                    s = pick.group(1);
                }
            }
        }
        Navigate.Ask ask = null;
        if (lastNavPkg != null && (m = Pattern.compile("^(?:בעצם|לא|רגע|סליחה)(?:,)? (?:תנווט |נווט )?(?:ל|אל )(\\S.+)$").matcher(s)).find()) {
            ask = new Navigate.Ask();
            ask.dest = m.group(1).trim();
            if (ask.dest.matches("^(הביתה|הבית)$")) {
                ask.dest = null;
                ask.home = true;
            }
            if (chosen == null && lastNavPkg.length() > 0) chosen = lastNavPkg;
        }
        if (ask == null) ask = Navigate.parse(s);
        if (ask == null) {
            lastNavPkg = null;
            return null;
        }
        if (ask.dest != null || ask.home) trace("navigate", ask.home ? "הביתה" : ask.dest);
        // "איך מגיעים ל..." עם מובידוס: תכנון מסלול בתחבורה ציבורית (כמו קודם)
        boolean how = s.matches("^(?:איך|באיזה קו|באיזה אוטובוס).*");
        if ((ask.transit || how) && !ask.map && ask.dest != null && Moovidos.installed(ctx)) {
            return transit("איך מגיעים בתחבורה ציבורית ל" + ask.dest);
        }
        String kind = ask.map ? "מפה" : "ניווט";
        lastNavPkg = "";
        if (ask.there) {
            Reply r = new Reply(Navigate.ASK + " אפשר לומר למשל \"נווט לחיפה\".");
            r.title = "ניווט";
            return r;
        }
        String home = Prefs.homeAddress(ctx);
        if (ask.home && home.length() > 0) ask.dest = home;
        // באיזו אפליקציה
        String pkg = chosen != null ? chosen : ask.app;
        if (apps == null) apps = Navigate.installed(ctx);
        if (pkg != null && Navigate.find(apps, pkg) == null) {
            String name = pkg;
            for (String[] k : Navigate.KNOWN) if (k[1].equals(pkg)) name = k[0];
            if (!(pkg.equals("net.osmand") && Navigate.find(apps, "net.osmand.plus") != null)) {
                Reply r = fail(name + " לא מותקנת בטלפון.");
                r.title = kind;
                return r;
            }
            pkg = "net.osmand.plus";
        }
        if (pkg == null) {
            String pref = Prefs.navApp(ctx);
            if (pref.equals(Navigate.SYSTEM) || (pref.length() > 0 && Navigate.find(apps, pref) != null)) pkg = pref;
        }
        boolean saved = false;
        if (pkg == null) {
            if (apps.isEmpty()) {
                Reply r = fail("לא מצאתי בטלפון אפליקציית ניווט (כמו וייז או OsmAnd). אחרי שתתקין אחת, אפשר לבחור אותה בהגדרות.");
                r.title = kind;
                return r;
            }
            if (apps.size() > 1) {
                Reply r = new Reply("באיזו אפליקציה לנווט? הבחירה תישמר, ואפשר לשנות אותה בהגדרות.");
                r.title = kind;
                for (Navigate.App a : apps) r.choices.add(new Action(Action.Kind.ASK, a.label, s + " באפליקציה " + a.label));
                return r;
            }
            pkg = apps.get(0).pkg;
        }
        if (Prefs.navApp(ctx).length() == 0 && !pkg.equals(Navigate.SYSTEM)) {
            Prefs.setNavApp(ctx, pkg); // הבחירה הראשונה נשמרת
            saved = true;
        }
        Navigate.App app = Navigate.find(apps, pkg);
        String label = app != null ? app.label : "המפה";
        lastNavPkg = pkg;
        Reply r;
        if (ask.map) {
            r = new Reply("מחפש במפה: " + ask.dest + " (ב" + label + ")");
            r.title = "מפה";
            r.act(Action.Kind.INTENT, null, uri(Navigate.search(pkg, ask.dest)));
        } else if (ask.home && ask.dest == null) {
            if (!"com.waze".equals(pkg)) {
                Reply q = new Reply("לא שמורה אצלי כתובת הבית. אפשר לומר למשל \"כתובת הבית שלי היא הרצל 10 חולון\".");
                q.title = "ניווט";
                return q;
            }
            r = new Reply("מנווט הביתה (ב" + label + ")");
            r.title = "ניווט";
            r.act(Action.Kind.INTENT, null, uri(Navigate.route(pkg, null, false, true)));
        } else {
            r = new Reply("מנווט ל" + (ask.home ? "בית: " : "") + ask.dest + (ask.walk ? " ברגל" : "") + " (ב" + label + ")");
            r.title = "ניווט";
            String[] sh = pkg.startsWith("net.osmand") ? Navigate.splitHouse(ask.dest) : new String[]{ask.dest, null};
            if (sh[1] != null) r.text += "\nב-" + label + " בוחרים את הרחוב, ואז את מספר הבית: " + sh[1] + ".";
            r.act(Action.Kind.INTENT, null, uri(Navigate.route(pkg, sh[0], ask.walk, ask.home)));
        }
        if (saved) r.text += "\nמעכשיו אנווט ב" + label + ". אפשר לשנות בהגדרות.";
        return r;
    }

    /**
     * התשובה ל"לאן לנווט?" (20.12.2026: "נווט" ואז "... רחוב ... חמש בני ברק" לא הובן): כתובת עם רחוב,
     * או שם מקום קצר. null = זו לא תשובה למקום (בקשה אחרת).
     */
    Reply navFollowUp(String t) {
        String s = t.trim().replaceAll("[?!.]+$", "").replace(',', ' ').replaceAll("\\s+", " ").trim();
        if (s.length() < 2 || s.matches("^(לא|כן|ביטול|בטל|עזוב|תעזוב|תודה|תודה רבה|כלום|אין|שום מקום)( .*)?$")) return null;
        Matcher st = Navigate.STREET.matcher(s);
        String dest;
        if (st.find()) {
            dest = s.substring(st.start()).replaceFirst("^(?:ב|ל)(?=רחוב|רח'|שדרות|שד'|סמטת|סמטה|כיכר)", "");
        } else {
            if (s.split(" ").length > 4 || s.matches("^(מה|מתי|כמה|איך|למה|מי|האם|איפה|היכן|ת\\S{2,}|הפעל|כבה|הדלק|פתח|שלח|התקשר|חייג|נגן|עצור|עזרה)( .*)?$")) return null;
            dest = s.replaceFirst("^(?:ל|אל |עד )(?=\\S{2})", "");
        }
        return navigate("נווט ל" + dest);
    }

    static final Pattern ROUTE = Pattern.compile("^(איך|באיזה קו|באיזה אוטובוס|איזה אוטובוס|איזה קו)( אני)? "
            + "(מגיעים|מגיע|אגיע|נגיע|להגיע|נוסעים|נוסע|אסע|ניסע|לנסוע|ליסוע|לוקחים|לקחת)"
            + "( באוטובוס| בתחבורה ציבורית| בתחבורה)? (מ(\\S.*?) )?(ל|אל |עד )(\\S.+)$");

    /** "נווט ל...", "תראה במפה את...": פותח את אפליקציית המפות. */
    Reply maps(String t) {
        Maps.Req q = Maps.parse(t);
        if (q == null) return null;
        trace("navigate", t);
        String pkg = q.app;
        if (pkg != null && !Maps.installed(ctx, pkg)) {
            return fail("האפליקציה " + Maps.labelOf(pkg) + " לא מותקנת.");
        }
        if (pkg == null) {
            // אפליקציית הניווט שנבחרה בהגדרות קודמת לראשונה שמותקנת (קודם "נווט ל..." התעלם מהבחירה)
            String pref = Prefs.navApp(ctx);
            if (pref.length() > 0 && !pref.equals(Navigate.SYSTEM) && Maps.installed(ctx, pref)) pkg = pref;
            else pkg = Maps.firstInstalled(ctx);
        }
        if (q.place.length() == 0) {
            Reply r = new Reply(q.navigate ? Navigate.ASK + " אמור למשל: נווט לרחוב הרצל 5 בני ברק." : "מה לחפש במפה?");
            if (pkg != null) r.act(Action.Kind.INTENT, "פתח את " + Maps.labelOf(pkg),
                    uri(ctx.getPackageManager().getLaunchIntentForPackage(pkg)));
            return r;
        }
        if (pkg == null) {
            android.content.Intent any = Maps.anyGeo(ctx, q.place);
            if (any != null) return new Reply("מחפש במפה: " + q.place).act(Action.Kind.INTENT, null, uri(any));
            return fail("לא מצאתי במכשיר אפליקציית מפות. אפשר להתקין OsmAnd או Organic Maps: "
                    + "הן עובדות גם בלי אינטרנט, אחרי שמורידים בהן את מפת ישראל.");
        }
        String what = q.navigate ? "מנווט ל" + q.place : "מחפש במפה: " + q.place;
        String[] sh = pkg.startsWith("net.osmand") ? Navigate.splitHouse(q.place) : new String[]{q.place, null};
        if (q.navigate && !pkg.startsWith("net.osmand") && !"com.waze".equals(pkg) && !"com.google.android.apps.maps".equals(pkg)) {
            what += ". לתחילת הניווט לוחצים שם על \"מסלול\".";
        }
        if (sh[1] != null) what += " (" + Maps.labelOf(pkg) + ")\nבוחרים את הרחוב, ואז את מספר הבית: " + sh[1] + ".";
        else what += " (" + Maps.labelOf(pkg) + ")";
        // OsmAnd עם מספר בית: חיפוש הרחוב (geo) ולא ניווט ישיר - הניווט הישיר לא מוצא את הכתובת המלאה
        android.content.Intent in = sh[1] != null ? Maps.intent(pkg, sh[0], false) : Maps.intent(pkg, q.place, q.navigate);
        return new Reply(what).act(Action.Kind.INTENT, null, uri(in));
    }

    /** כותרת השאלה "באיזו תחנה?": מספר לבד אחריה ("2575") הוא מספר התחנה. */
    static final String STOP_ASK = "תחנת אוטובוס";

    /** המשך ל"באיזו תחנה?": מספר לבד (ספרות או מילים) -> זמני התחנה; null אם זה לא מספר. */
    Reply stopFollowUp(String t) {
        String s = joinDigits(t.trim()).trim();
        String num = null;
        if (s.matches("\\d{1,6}")) num = s;
        else {
            String[] w = s.split("\\s+");
            HebNum.Num n = HebNum.big(w, 0);
            if (n != null && n.words == w.length) num = String.valueOf(n.value);
        }
        if (num == null) return null;
        return transit("תחנה " + num);
    }

    Reply transit(String t) {
        if (t.matches("^(תזכיר|הזכר|תזכירי|תרשום|רשום|תרשמי|רשמי|כתוב|תכתוב|פתק|שלח|תשלח|מה זה|מה פירוש).*")) return null;
        Matcher m;
        String stop = null, line = null;
        if ((m = Pattern.compile("(?<![א-ת])(ו)?(ב|מ|ל|ה|מה|בה|לה)?תחנה( מספר)? (.+)$").matcher(t)).find()) stop = leadingNumber(joinDigits(m.group(4)));
        if ((m = Pattern.compile("(?<![א-ת])(ה|ב|ל)?קו( מספר)? (.+)$").matcher(t)).find()) line = leadingNumber(m.group(3));
        // "מתי האוטובוס 17 בתחנה הרצל"
        if (line == null && (m = Pattern.compile("(?<![א-ת])(?:ה|ב|ל)?אוטובוס( מספר| קו)? (.+)$").matcher(t)).find()) line = leadingNumber(m.group(2));
        Matcher route = ROUTE.matcher(t);
        boolean isRoute = route.find();
        boolean bus = t.matches(".*(?<![א-ת])(ה)?(אוטובוס|אוטובוסים|תחבורה ציבורית)(?![א-ת]).*");
        String place = stop == null && line != null ? stopName(t) : null;
        boolean lineQ = line != null && (place != null || t.matches(".*(מתי|לאן|איפה|מסלול|כיוון|כיוונים|תחנות|עובר|נוסע|יוצא|מגיע|זמני|זמנים|יציאה|יציאות|לוח).*")
                || t.matches("^(ה)?קו( מספר)? \\S+( \\S+)?$|^(ה)?קו( מספר)? .+ (של|חברת) \\S.*$"));
        String[] unclear = unclearLine(t);
        if (unclear != null && Moovidos.installed(ctx)) {
            Reply r = new Reply("קו " + unclear[1] + " או קו " + unclear[0] + "?");
            r.title = "איזה קו?";
            for (int i = 1; i >= 0; i--) r.choices.add(new Action(Action.Kind.ASK, "קו " + unclear[i], unclear[i + 2]));
            return r;
        }
        // "תחנה" / "תחנת אוטובוס" לבד - לשאול איזו תחנה (קודם: "לא הבנתי")
        boolean stopWord = t.matches("^(?:ה|ב|ל)?(?:תחנה|תחנת אוטובוס|תחנות|תחנה של אוטובוס)(?: מספר)?$");
        if (stop == null && !lineQ && !isRoute && !bus && !stopWord) return null;
        if (!Moovidos.installed(ctx)) {
            if (isRoute && stop == null && line == null && !bus) return null; // "איך מגיעים ל..." - אולי שאלה אחרת
            return fail("כדי לדעת זמני אוטובוסים ומסלולים צריך להתקין את האפליקציה \"מובידוס\".");
        }
        trace("transit", (line == null ? "" : line) + " " + (stop == null ? "" : stop) + (isRoute ? " " + route.group(8) : ""));
        try {
            if (stop != null) return moovStop(stop, line);
            if (isRoute) {
                String from = route.group(6), to = route.group(8).trim();
                if (from == null) {
                    Reply r = new Reply("פותח במובידוס תכנון מסלול ל" + to + " מהמיקום הנוכחי.");
                    r.act(Action.Kind.INTENT, null, uri(Moovidos.open("route?to=" + Moovidos.enc(to))));
                    return r;
                }
                return moovRoute(from.trim(), to);
            }
            if (place != null) {
                Reply at = lineAtStop(line, place, t);
                if (at != null) return at;
            }
            if (lineQ) {
                // "קו 9 של חברת דן" - רק הקו של החברה הזו
                return moovLine(line, t);
            }
        } catch (org.json.JSONException e) {
            return fail("משהו השתבש בתשובה של מובידוס.");
        }
        Reply r = new Reply("באיזו תחנה? אפשר לומר למשל: \"מתי האוטובוס בתחנה 2186\", \"מתי קו 71 בתחנה 2186\" או \"איך מגיעים מרמות לגילה\".");
        r.title = STOP_ASK;
        r.act(Action.Kind.INTENT, "פתח את מובידוס", uri(Moovidos.open("search?q=")));
        return r;
    }

    private Reply moovFail(Moovidos.Answer a, Intent open) {
        Reply r = fail(Moovidos.errorText(a.error));
        if (open != null && !"denied".equals(a.error)) r.act(Action.Kind.INTENT, "פתח במובידוס", uri(open));
        return r;
    }

    /** ביום אחר - היום, ולא "בעוד 27 שעות ו-10 דקות" (25.12.2026). השעה עצמה כתובה לידו. */
    static String busIn(int m, Calendar now) {
        if (m <= 0) return "עכשיו";
        Calendar at = (Calendar) now.clone();
        at.add(Calendar.MINUTE, m);
        if (m < 180 || at.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) return inMinutes(m);
        int h = at.get(Calendar.HOUR_OF_DAY), d = at.get(Calendar.DAY_OF_WEEK);
        if (h < 4) { // אחרי חצות: הלילה שלפניו
            d = d == Calendar.SUNDAY ? Calendar.SATURDAY : d - 1;
            Calendar eve = (Calendar) at.clone();
            eve.add(Calendar.DAY_OF_MONTH, -1);
            if (eve.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) return "הלילה";
        }
        if (d == Calendar.SATURDAY && (h >= 17 || h < 4)) return "במוצאי שבת";
        Calendar next = (Calendar) now.clone();
        next.add(Calendar.DAY_OF_MONTH, 1);
        if (h >= 4 && at.get(Calendar.DAY_OF_YEAR) == next.get(Calendar.DAY_OF_YEAR)) return "מחר";
        return d == Calendar.SATURDAY ? "בשבת" : "ביום " + AssistantPeople.WEEK_DAYS[d - 1];
    }

    private static String busIn(int m) {
        return busIn(m, Calendar.getInstance());
    }

    /** בקול גם השעה, כשהיציאה ביום אחר. */
    private static String sayIn(int m, String time) {
        String in = busIn(m);
        return m <= 0 || in.startsWith("בעוד") ? in : in + " בשעה " + time;
    }

    /** "קו השבעה ישראל": המספר בעשרות נשמע לא ברור (אמרו 17). {השלם, העשרוני}; null = ברור. */
    static String[] unclearLine(String t) {
        Matcher m = Pattern.compile("(?<![א-ת])((?:ה|ב|ל)?קו(?: מספר)? )ה?(אחד|אחת|שניים|שתיים|שתים|שלוש|שלושה|ארבע|ארבעה|חמש|חמישה|שש|שישה|שבע|שבעה|שמונה|תשע|תשעה|[1-9]) " + HEARD_TEEN + "(?![א-ת])").matcher(t);
        if (!m.find()) return null;
        String n = leadingNumber(m.group(2));
        if (n == null || n.length() != 1) return null;
        String a = t.substring(0, m.start()) + m.group(1), b = t.substring(m.end());
        return new String[]{n, "1" + n, (a + n + b).trim(), (a + "1" + n + b).trim()};
    }

    private static final String HEARD_TEEN = "(?:ישראל|אשרה|עסרה|עשרי|עשירה|עשירי|אסרה|הסרה|עצרה|אסר|ישר|עשור|עשה|יסרה|שרה|סרה|עשרת|אסרי|אישרה)";

    Reply moovStop(String code, String line) throws org.json.JSONException {
        JSONObject q = new JSONObject().put("type", "stop").put("code", code).put("departures", 3);
        Intent open = Moovidos.open("stop/" + code);
        Moovidos.Answer a = Moovidos.query(ctx, q, 60000);
        if (!a.ok) return moovFail(a, open);
        JSONObject d = a.data;
        String name = d.optString("name", "");
        // כל היציאות מכל הקווים והכיוונים, לפי הזמן
        final List<Object[]> deps = new ArrayList<>();
        org.json.JSONArray lines = d.optJSONArray("lines");
        for (int i = 0; lines != null && i < lines.length(); i++) {
            JSONObject l = lines.getJSONObject(i);
            String ln = l.optString("line");
            if (line != null && !line.equals(ln)) continue;
            org.json.JSONArray dirs = l.optJSONArray("directions");
            for (int j = 0; dirs != null && j < dirs.length(); j++) {
                JSONObject dir = dirs.getJSONObject(j);
                org.json.JSONArray ds = dir.optJSONArray("departures");
                for (int k = 0; ds != null && k < ds.length(); k++) {
                    JSONObject x = ds.getJSONObject(k);
                    deps.add(new Object[]{ln, dir.optString("headsign"), x.optString("time"), x.optInt("in_minutes"), dir.optString("variant_id", "")});
                }
            }
        }
        Collections.sort(deps, new Comparator<Object[]>() {
            @Override public int compare(Object[] x, Object[] y) { return ((Integer) x[3]) - ((Integer) y[3]); }
        });
        String where = "תחנה " + code + (name.length() > 0 ? " - " + name : "");
        if (deps.isEmpty()) {
            Reply r = fail(line != null ? "לא מצאתי יציאות של קו " + line + " ב" + where + "." : "לא מצאתי יציאות קרובות ב" + where + ".");
            r.act(Action.Kind.INTENT, "פתח במובידוס", uri(open));
            return r;
        }
        StringBuilder sb = new StringBuilder(), say = new StringBuilder();
        for (int i = 0; i < deps.size() && i < 8; i++) {
            Object[] x = deps.get(i);
            if (sb.length() > 0) sb.append('\n');
            String head = ((String) x[1]).length() > 0 ? " ל" + x[1] : "";
            sb.append("קו ").append(x[0]).append(head).append(" · ").append(x[2]).append(" · ").append(busIn((Integer) x[3]));
            if (i < 3) say.append(say.length() > 0 ? ". " : "").append("קו ").append(x[0]).append(head).append(", ").append(sayIn((Integer) x[3], (String) x[2]));
        }
        Reply r = new Reply(sb.toString());
        // efrul-port: design - במראה החדש: שורה לכל יציאה (תג הקו, הכיוון, השעה ובעוד כמה זמן)
        for (int i = 0; i < deps.size() && i < 8; i++) {
            Object[] x = deps.get(i);
            r.rows.add(CardRow.departure((String) x[0], (String) x[1], (String) x[2], busIn((Integer) x[3])));
        }
        r.title = (line != null ? "קו " + line + " ב" : "") + where;
        r.speech = (name.length() > 0 ? "בתחנה " + name : "בתחנה " + code) + ": " + say + ".";
        // קו מסוים: נפתח מסך תחנות הכיוון עם התחנה הזו מודגשת (קודם נפתח הקו מהתחנה הראשונה - צילום 9)
        String variant = line != null ? (String) deps.get(0)[4] : "";
        if (variant.length() > 0 && !"null".equals(variant)) {
            open = Moovidos.open("line_stops?variant_id=" + Moovidos.enc(variant) + "&stop=" + Moovidos.enc(code));
        }
        r.act(Action.Kind.INTENT, "פתח במובידוס", uri(open));
        JSONObject dial = d.optJSONObject("dial");
        String num = dial == null ? null : dial.optString("number", null);
        if (num != null && num.length() > 0 && !"null".equals(num)) {
            // קו מסוים: "#9#" במקום "#*#" (כל הקווים); והחיוג עצמו, לא רק הקלדת המספר (צילומים 10-12)
            if (line != null) num = dialForLine(num, line);
            r.act(Action.Kind.CALL, "חייג למוקד הקווים", num);
        }
        return r;
    }

    /** "קו 17 של דן בתחנה הרצל, יוספטל": שם התחנה, או null. */
    static String stopName(String t) {
        Matcher m = Pattern.compile("(?<![א-ת])(?:ב|מ|ל|ה|מה|בה|לה)?תחנ(?:ה|ת)(?: של)? ([א-ת].*)$").matcher(t);
        if (!m.find()) return null;
        String s = m.group(1).replaceAll("(?:^| )(?:ה|ב|ל)?קו( מספר)? .*$", "").replaceAll("[,.?!]+$", "").trim();
        return s.length() < 2 || s.matches("(?:ה)?(?:קרובה|הקרובה|אוטובוס|אוטובוסים|מרכזית|הבאה|שלי|הזו|הזאת)(?: אלי| אליי)?") ? null : s;
    }

    /**
     * "מתי קו 17 מגיע לתחנה הרב לוי, הירקון": מובידוס מחפשת "קו ותחנה" יחד, ומחזירה את מספר התחנה. תחנה אחת - הזמנים;
     * כמה - בחירה. null = לא נמצאה (ואז התשובה על הקו, עם חיפוש במובידוס).
     */
    private Reply lineAtStop(String line, String place, String t) throws org.json.JSONException {
        String name = place.replaceAll("[,/\"'\\-]+", " ").replaceAll("\\s+", " ").trim();
        String agency = null;
        if (t.contains(" של ") || t.contains("חברת")) {
            Moovidos.Answer l = Moovidos.query(ctx, new JSONObject().put("type", "line").put("line", line), 60000);
            org.json.JSONArray routes = l.ok ? l.data.optJSONArray("routes") : null;
            java.util.Map<String, String> ids = new java.util.LinkedHashMap<>();
            for (int i = 0; routes != null && i < routes.length(); i++) ids.put(routes.getJSONObject(i).optString("agency"), routes.getJSONObject(i).optString("agency_id"));
            agency = ids.get(saidAgency(t, ids.keySet()));
        }
        String[] words = name.split(" ");
        List<String[]> stops = new ArrayList<>();
        java.util.Set<String> had = new java.util.HashSet<>();
        final String home = Zmanim.city(Prefs.city(ctx)).name + " " + Prefs.homeAddress(ctx);
        // השם כולו עם הקו; אחר כך בלי הקו; ולבסוף כל חצי לבד ("הרב לוי", "הירקון") - שם הרחוב כתוב לפעמים אחרת
        List<String> qs = new ArrayList<>(java.util.Arrays.asList(line + " " + name, name));
        for (String part : place.split("[,/]| פינת ")) if (part.trim().length() > 2 && !part.trim().equals(name)) qs.add(line + " " + part.trim());
        for (int i = words.length - 1; words.length > 1 && i >= 0; i--) if (words[i].length() > 2 && !qs.contains(line + " " + words[i])) qs.add(line + " " + words[i]);
        for (String q : qs) {
            Moovidos.Answer a = Moovidos.query(ctx, new JSONObject().put("type", "search").put("q", q).put("limit", 30).put("tab", "lines"), 60000);
            if (!a.ok) {
                if ("not_found".equals(a.error)) continue;
                if (!stops.isEmpty()) break;
                return moovFail(a, Moovidos.open("search?q=" + Moovidos.enc(name)));
            }
            for (String[] s : stopsOf(a.data.optJSONArray("stops"), line, agency)) if (had.add(s[0])) stops.add(s);
            // "אבולביא השקד": חיפוש אחד מחזיר תחנות של מילה אחת בלבד - ממשיכים עד שיש תחנה שכל המילים בה
            rankStops(stops, name, home);
            if (!stops.isEmpty() && stopScore(name, stops.get(0)[1]) >= ALL_WORDS) break;
        }
        if (stops.isEmpty()) return null;
        // רק תחנה אחת, או רק אחת שכל מה שנאמר נמצא בשמה
        if (stops.size() == 1 || stopScore(name, stops.get(0)[1]) >= ALL_WORDS && stopScore(name, stops.get(1)[1]) < 0.7) return moovStop(stops.get(0)[0], line);
        Reply r = new Reply("קו " + line + " עוצר בכמה תחנות כאלה. באיזו?");
        r.title = "קו " + line;
        for (int i = 0; i < stops.size() && i < 8; i++) {
            String[] s = stops.get(i);
            r.choices.add(new Action(Action.Kind.ASK, s[1] + (s[2].length() > 0 ? " · " + s[2] : "") + " (" + s[0] + ")", "מתי קו " + line + " בתחנה " + s[0]));
        }
        return r;
    }

    private static final double ALL_WORDS = 0.8;

    /** כמה מהמילים שנאמרו נמצאות בשם התחנה (0 עד 1), גם בכתיב אחר ובחיבור מילים: "אבולביא" - "אבו לביא". */
    static double stopScore(String said, String name) {
        List<String> n = new ArrayList<>(), s = new ArrayList<>();
        for (String w : name.split("[^א-ת0-9]+")) if (w.length() > 0) n.add(w);
        for (String w : said.split("[^א-ת0-9]+")) if (w.length() > 0 && !w.matches("רחוב|פינת|ליד|של|תחנת|תחנה")) s.add(w);
        if (n.isEmpty() || s.isEmpty()) return 0;
        for (int i = 0, k = n.size(); i + 1 < k; i++) n.add(n.get(i) + n.get(i + 1));
        double[] best = new double[s.size()];
        for (int i = 0; i < s.size(); i++) for (String x : n) {
            best[i] = Math.max(best[i], wordSim(s.get(i), x));
            if (i + 1 < s.size()) {
                double two = wordSim(s.get(i) + s.get(i + 1), x);
                best[i] = Math.max(best[i], two);
                best[i + 1] = Math.max(best[i + 1], two);
            }
        }
        double sum = 0;
        for (double b : best) sum += b;
        return sum / best.length;
    }

    private static double wordSim(String a, String b) {
        if (a.equals(b)) return 1;
        String x = a.startsWith("ה") && a.length() > 3 ? a.substring(1) : a, y = b.startsWith("ה") && b.length() > 3 ? b.substring(1) : b;
        if (x.equals(y)) return 0.98;
        if (a.length() < 3 || b.length() < 3) return 0;
        return HebSound.same(a, b) || HebSound.same(x, y) ? 0.92 : a.length() > 3 && b.length() > 3 && HebSound.near(a, b) ? 0.8 : 0;
    }

    /** קודם מה שמתאים ליותר מילים, ובין שווים - התחנה בעיר שבהגדרות או בכתובת הבית. */
    static void rankStops(List<String[]> stops, final String said, final String home) {
        Collections.sort(stops, new Comparator<String[]>() {
            private double of(String[] s) {
                double v = stopScore(said, s[1]);
                for (String c : s[3].split("[,·]")) if (c.trim().length() > 2 && home.contains(c.trim())) return v + 0.15;
                return v;
            }

            @Override public int compare(String[] x, String[] y) { return Double.compare(of(y), of(x)); }
        });
    }

    /** {מספר, שם, כיוון או כתובת, כתובת} של התחנות שהקו עוצר בהן. agency = agency_id, או null. */
    static List<String[]> stopsOf(org.json.JSONArray stops, String line, String agency) {
        List<String[]> out = new ArrayList<>();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 0; stops != null && i < stops.length(); i++) {
            JSONObject s = stops.optJSONObject(i);
            if (s == null) continue;
            JSONObject in = s.optJSONObject("line_context");
            org.json.JSONArray lines = s.optJSONArray("lines");
            boolean here = in != null && line.equals(in.optString("line"));
            for (int j = 0; !here && lines != null && j < lines.length(); j++) here = line.equals(lines.optString(j));
            if (!here || agency != null && in != null && !agency.equals(in.optString("agency_id"))) continue;
            String code = s.optString("code");
            if (code.isEmpty() || !seen.add(code)) continue;
            String head = in == null ? "" : in.optString("headsign");
            out.add(new String[]{code, s.optString("name"), head.length() > 0 ? "ל" + head : s.optString("address").replace("…", ""), s.optString("address").replace("…", "")});
        }
        return out;
    }

    /** החברה שנאמרה בבקשה, מתוך החברות שמפעילות את הקו. null = לא נאמרה. */
    static String saidAgency(String t, java.util.Collection<String> agencies) {
        String best = null;
        String q = " " + t.replaceAll("[^א-ת0-9 ]", " ").replaceAll("\\s+", " ") + " ";
        int at = q.indexOf("תחנ");
        String[] parts = {at > 0 ? q.substring(0, at) + " " : q, at > 0 && q.contains(" קו ") && q.indexOf(" קו ") > at ? q.substring(q.indexOf(" קו ")) : ""};
        for (String a : agencies) {
            String n = a == null ? "" : a.replaceAll("[^א-ת0-9 ]", " ").replaceAll("\\s+", " ").trim();
            if (n.isEmpty()) continue;
            for (String p : parts) {
                boolean whole = p.contains(" " + n + " ") || p.contains(" ב" + n + " ") || p.contains(" ל" + n + " ") || p.contains(" ה" + n + " ");
                if (whole && (best == null || a.length() > best.length())) best = a;
            }
        }
        if (best != null) return best;
        // "של חברת קווים" כששם החברה ברשימה ארוך יותר
        Matcher m = Pattern.compile("(?:חברת|חברה|מפעיל|של(?! חבר)) (\\S{2,})").matcher(q);
        while (m.find()) for (String a : agencies) if (a != null && (" " + a).contains(" " + m.group(1))) return a;
        return null;
    }

    /** מעל זה לא מציגים את כל החברות שיש להן קו עם המספר הזה, אלא שואלים איזו. */
    private static final int AGENCIES = 3;

    Reply moovLine(String line, String t) throws org.json.JSONException {
        Intent open = Moovidos.open("line/" + line);
        Moovidos.Answer a = Moovidos.query(ctx, new JSONObject().put("type", "line").put("line", line), 60000);
        if (!a.ok) return moovFail(a, open);
        org.json.JSONArray routes = a.data.optJSONArray("routes");
        if (routes == null || routes.length() == 0) return moovFail(new Moovidos.Answer(false, null, "not_found"), open);
        StringBuilder sb = new StringBuilder();
        java.util.Set<String> all = new java.util.LinkedHashSet<>();
        for (int i = 0; i < routes.length(); i++) if (routes.getJSONObject(i).optString("agency").length() > 0) all.add(routes.getJSONObject(i).optString("agency"));
        String agency = saidAgency(t, all), stop = stopName(t);
        if (agency == null && all.size() > AGENCIES) {
            Reply r = new Reply("קו " + line + " יש ב-" + all.size() + " חברות. של איזו חברה?");
            r.title = "קו " + line;
            for (String x : all) r.choices.add(new Action(Action.Kind.ASK, x, "קו " + line + " של חברת " + x + (stop == null ? "" : " בתחנת " + stop)));
            return r;
        }
        for (int i = 0; i < routes.length(); i++) {
            JSONObject ro = routes.getJSONObject(i);
            if (agency != null && !ro.optString("agency").equals(agency)) continue;
            List<String> heads = new ArrayList<>();
            org.json.JSONArray dirs = ro.optJSONArray("directions");
            for (int j = 0; dirs != null && j < dirs.length(); j++) {
                String h = dirs.getJSONObject(j).optString("headsign");
                if (h.length() > 0 && !heads.contains(h)) heads.add("ל" + h);
            }
            if (sb.length() > 0) sb.append('\n');
            sb.append("קו ").append(line);
            if (ro.optString("agency").length() > 0) sb.append(" (").append(ro.optString("agency")).append(')');
            sb.append(": ").append(android.text.TextUtils.join(", ", heads));
        }
        Reply r = new Reply(sb.toString() + (stop == null ? "\n\nלזמנים בתחנה: \"מתי קו " + line + " בתחנה\" ומספר התחנה."
                : "\n\nלזמנים בתחנה \"" + stop + "\" צריך את מספר התחנה, שכתוב על השלט. אפשר למצוא אותה במובידוס לפי השם."));
        if (stop != null) r.act(Action.Kind.INTENT, "חפש את התחנה", uri(Moovidos.open("search?q=" + Moovidos.enc(stop))));
        r.title = "קו " + line;
        r.speech = sb.toString().replace('\n', ' ') + ".";
        r.act(Action.Kind.INTENT, "פתח במובידוס", uri(open));
        return r;
    }

    Reply moovRoute(String from, String to) throws org.json.JSONException {
        Intent open = Moovidos.open("route?from=" + Moovidos.enc(from) + "&to=" + Moovidos.enc(to));
        JSONObject q = new JSONObject().put("type", "route").put("from", from).put("to", to).put("limit", 3);
        Moovidos.Answer a = Moovidos.query(ctx, q, 60000);
        if (!a.ok) return moovFail(a, open);
        org.json.JSONArray js = a.data.optJSONArray("journeys");
        if (js == null || js.length() == 0) {
            Reply r = fail("מובידוס לא מצאה מסלול מ" + from + " ל" + to + ".");
            r.act(Action.Kind.INTENT, "פתח במובידוס", uri(open));
            return r;
        }
        // הקצר קודם: לפי שעת ההגעה, וכל החלפה "עולה" 8 דקות (קודם - הסדר של מובידוס, ונסיעה עם החלפה והליכה
        // הופיעה לפני קו ישיר - צילום 21)
        final List<JSONObject> order = new ArrayList<>();
        for (int i = 0; i < js.length(); i++) order.add(js.getJSONObject(i));
        Collections.sort(order, new Comparator<JSONObject>() {
            @Override public int compare(JSONObject x, JSONObject y) { return journeyCost(x) - journeyCost(y); }
        });
        StringBuilder sb = new StringBuilder(), say = new StringBuilder();
        for (int i = 0; i < order.size() && i < 3; i++) {
            JSONObject j = order.get(i);
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(j.optString("departure")).append(" - ").append(j.optString("arrival"))
                    .append(" (").append(j.optInt("duration_minutes")).append(" דקות");
            int tr = j.optInt("transfers");
            sb.append(tr == 0 ? ", בלי החלפות)" : tr == 1 ? ", החלפה אחת)" : ", " + tr + " החלפות)");
            org.json.JSONArray legs = j.optJSONArray("legs");
            for (int k = 0; legs != null && k < legs.length(); k++) {
                JSONObject g = legs.getJSONObject(k);
                JSONObject gt = g.optJSONObject("to");
                String toName = gt == null ? "" : gt.optString("name");
                String step;
                if ("walk".equals(g.optString("type"))) {
                    step = "הליכה " + g.optInt("minutes") + " דקות" + (toName.length() > 0 ? " עד " + toName : "");
                } else {
                    JSONObject gf = g.optJSONObject("from");
                    step = "קו " + g.optString("line") + (g.optString("headsign").length() > 0 ? " לכיוון " + g.optString("headsign") : "")
                            + (gf != null ? " מ" + gf.optString("name") : "") + " ב-" + g.optString("departure")
                            + (toName.length() > 0 ? " עד " + toName : "");
                }
                sb.append("\n• ").append(step);
                if (i == 0) say.append(". ").append(step);
            }
        }
        JSONObject j0 = order.get(0);
        Reply r = new Reply(sb.toString());
        journeyRows(r, j0, to, js); // efrul-port: design
        r.title = "מ" + from + " ל" + to;
        r.speech = "יציאה ב-" + j0.optString("departure") + ", הגעה ב-" + j0.optString("arrival") + say + ".";
        r.act(Action.Kind.INTENT, "פתח במובידוס", uri(open));
        return r;
    }

    /**
     * efrul-port: design - המסלול הראשון כציר זמן במראה החדש (נסיעה, הליכה, יעד); מתחתיו הסיכום ועוד יציאות.
     * הטקסט המלא (כל המסלולים) נשאר ב-text - להעתקה, לשיתוף ולמראה הקודם.
     */
    private static void journeyRows(Reply r, JSONObject j, String to, org.json.JSONArray all) {
        org.json.JSONArray legs = j.optJSONArray("legs");
        for (int k = 0; legs != null && k < legs.length(); k++) {
            JSONObject g = legs.optJSONObject(k);
            if (g == null) continue;
            JSONObject gf = g.optJSONObject("from"), gt = g.optJSONObject("to");
            String fromName = gf == null ? null : gf.optString("name", null);
            String toName = gt == null ? null : gt.optString("name", null);
            if ("walk".equals(g.optString("type"))) {
                r.rows.add(CardRow.walk(g.optInt("minutes"), toName, g.optString("departure", null)));
            } else {
                r.rows.add(CardRow.ride(g.optString("line", null), g.optString("headsign", null), g.optString("departure", null),
                        fromName, toName, g.optString("arrival", null)));
            }
        }
        if (r.rows.isEmpty()) return;
        r.rows.add(CardRow.end(to, j.optString("arrival", null)));
        int tr = j.optInt("transfers");
        StringBuilder foot = new StringBuilder();
        foot.append(j.optInt("duration_minutes")).append(" דקות · ")
                .append(tr == 0 ? "בלי החלפות" : tr == 1 ? "החלפה אחת" : tr + " החלפות");
        for (int i = 1; all != null && i < all.length() && i < 3; i++) {
            JSONObject o = all.optJSONObject(i);
            if (o != null) foot.append(i == 1 ? "\nעוד יציאות: " : ", ").append(o.optString("departure"));
        }
        r.hero(j.optString("departure") + " – " + j.optString("arrival"), foot.toString());
    }
}
