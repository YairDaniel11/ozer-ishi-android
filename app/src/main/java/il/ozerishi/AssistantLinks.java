package il.ozerishi;

import android.content.Context;
import android.content.Intent;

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

    Reply clockCommands(String t) {
        Matcher m;
        if (t.matches("^(מה|אילו|איזה|תקריא|הקרא|תראה|הצג)( לי)?( את)? (ה)?שעונים( ה?מעוררים)?( שלי| שיש לי| יש לי)?$")
                || t.matches("^(רשימת (ה)?שעונים|(ה)?שעונים (ה)?מעוררים( שלי)?)$")) {
            return alarmList();
        }
        if (t.matches("^(מתי|באיזו שעה|לאיזו שעה)( מצלצל| יצלצל)? (ה)?שעון( ה?מעורר)?( ה?הבא)?( יצלצל| מצלצל)?$")
                || t.matches("^(מה|מתי) (ה)?שעון (ה)?(מעורר )?(ה)?הבא$")) {
            return nextAlarm();
        }
        if (t.matches("^(מחק|תמחק|מחקי|מרחק)( את)? (כל )?(ה)?שעונים( ה?מעוררים)?$")) return deleteAllAlarms();
        if (t.matches("^(אל|לא) (תעיר|תעירי|להעיר) אותי מחר$|^(בטל|תבטל|דלג על|תדלג על)( את)? (ה)?(שעון|השכמה)( ה?מעורר)? של מחר$")) {
            return skipTomorrow();
        }
        if ((m = Pattern.compile("^(בטל|תבטל|בטלי|כבה|תכבה|כבי|מחק|תמחק|מחקי|מרחק)( את)? (ה)?שעון( ה?מעורר)?( של| ל| ב| שב)?\\s*(.+)$").matcher(t)).find()) {
            boolean delete = m.group(1).contains("מחק") || m.group(1).equals("מרחק");
            return cancelAlarm(m.group(6), delete);
        }
        if (t.matches("^(בטל|תבטל|בטלי|עצור|תעצור|עצרי|הפסק|תפסיק|כבה|תכבה|מחק|תמחק|מחקי|הסר|תסיר)( את)? (כל )?(ה)?(טיימר|טיימרים)$")) return cancelTimer();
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
                    + "\nאת הרשימה המלאה אפשר לקבל רק מהאפליקציה \"שעון\" של העוזר (הגדרות > אפליקציות נלוות).");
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
        String s = q.trim().replaceFirst("^(של|ל|ב|שב)\\s+", "").trim();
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
            if (once && hm.find()) r.text = r.text.substring(0, hm.start()) + whenText(next) + r.text.substring(hm.end());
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
            return new AnyNote(o.optString("uid", null), text, o.optLong("updated"), null);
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

    Reply notesCommands(String t) {
        Matcher m;
        if (t.matches("^(קרא|תקרא|הקרא|תקריא|הקריאי|תקריאי|מה)( לי)?( את)?( כתוב ב| רשום ב)? ?(ה)?פתק (ה)?אחרון$")) return readNote(null);
        if ((m = Pattern.compile("^(קרא|תקרא|הקרא|תקריא|הקריאי|תקריאי)( לי)?( את)? (ה)?פתק (על|של|בנושא|לגבי|עם|ש)\\s*(.+)$").matcher(t)).find()) {
            return readNote(m.group(6));
        }
        if ((m = Pattern.compile("^(הוסף|תוסיף|הוסיפי|תוסיפי|תכתוב|כתוב)\\s+(?:אל\\s+)?ל?ה?פתק\\s+ה?אחרון\\s*(?:את\\s+)?(.+)$").matcher(t)).find()) {
            return appendLast(m.group(2));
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
        if (n.uid != null) r.act(Action.Kind.INTENT, "פתח בפנקס", uri(NotesLink.open(n.uid)));
        if (l.size() > 1 && q != null) r.act(Action.Kind.ASK, "כל הפתקים על " + q, "מה רשמתי על " + q);
        return r;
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
                return openButton(r, Link.LUACH, "פתח את הלוח");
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
                    + (adar ? "\nבשנה מעוברת: " + Prefs.ADAR_NAMES[Prefs.adarRule(ctx)] + " (אפשר לשנות בהגדרות > זמני היום)." : ""));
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
        if (lines.isEmpty()) return new Reply("אין " + label + " שמורים. אפשר לומר למשל \"תוסיף יום הולדת ליוסי בכ\"ה כסלו\".");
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
}
