package il.ozerishi;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * המשך של {@link Understand}: שעונים, תזכורות, פתקים, קניות, הקלטות, קבצים, זמנים והמרות - לפי המושגים שבמשפט ולא לפי הסדר
 * שלהם. כל יכולת שיש לה כלל מקבלת כאן גם "הכול", "האחרון" ו"השלישי". כמו ב-Understand: התוצאה היא ניסוח שהכללים מכירים,
 * ולכן האישורים (מחיקה, העברה) נשארים שלהם. טהור.
 */
final class Frames {
    private final Understand u;
    private final List<Understand.Tok> t;

    private Frames(Understand u) {
        this.u = u;
        this.t = u.t;
    }

    static void add(Understand u) {
        Frames f = new Frames(u);
        f.alarms();
        f.reminders();
        f.notes();
        f.shopping();
        f.records();
        f.music();
        f.zmanim();
        f.messages();
        f.call();
        f.files();
        f.device();
        f.more();
    }

    /** מושג שנאמר במדויק. מילה שרק נשמעת דומה ("הארון" / "האחרון", "עזרה" / "עצור") לא מספיקה כאן; לזה יש Mishear. */
    private boolean has(String... c) {
        for (Understand.Tok k : t) if (!k.heard) for (String x : c) if (k.c.contains(x)) return true;
        return false;
    }

    private boolean any(String words) {
        for (String x : words.split(" ")) if (u.word(x)) return true;
        return false;
    }

    private boolean many(String... c) {
        for (String x : c) if (u.plural(x)) return true;
        return has("ALL");
    }

    /** מחיקה: גם "תוריד", "תנקה", "תזרוק" כשיש מה למחוק. */
    private boolean del() { return has("DELETE", "CLEAN") || has("DOWN") && !has("SOUND", "SCREEN", "BRIGHT", "DOWNLOAD") || has("OUT") && !has("SOUND"); }

    private static final String[] DEL = {"DELETE", "CLEAN", "DOWN", "OUT"}, SEE = {"SHOW", "Q", "KNOW", "LIST", "READALOUD", "READ", "OPEN", "GET", "ALL", "SAY", "WHERE"};

    private Set<Integer> used(String[] a, String... b) {
        Set<Integer> s = u.used(a);
        u.mark(s, b);
        return s;
    }

    /** "הראשונה", "השלישי": מספר מ-1. 0 = אין, -1 = האחרון. */
    private int ordinal(Set<Integer> s) {
        String[] o = {"ראשונ|ראשונה", "שני|שניה|שנייה|שנייה", "שלישי|שלישית", "רביעי|רביעית", "חמישי|חמישית", "שישי|שישית", "שביעי|שביעית", "שמיני|שמינית"};
        for (int i = 0; i < t.size(); i++) {
            String f = t.get(i).f;
            if (i > 0 && t.get(i - 1).f.matches("[בל]?יומ")) continue;
            if (f.matches("ה?אחרו(?:נ|נה)")) {
                s.add(i);
                return -1;
            }
            for (int k = 0; k < o.length; k++) if (f.matches("ה?(?:" + o[k] + ")")) {
                s.add(i);
                return k + 1;
            }
            if (i > 0 && t.get(i - 1).c.contains("NUMBER") && f.matches("\\d{1,2}")) {
                s.add(i);
                s.add(i - 1);
                return Integer.parseInt(f);
            }
        }
        return 0;
    }

    private boolean told() {
        for (Understand.Tok k : t) if (k.story && !k.f.startsWith("ש") && !k.f.matches("אתמול|ישנ|ישנה|סגור|סגורה")) return true;
        return false;
    }

    // ---------- שעונים ----------

    private void alarms() {
        boolean clock = has("ALARM") || has("CLOCK") && !has("MEASURE", "TIMER", "BEEP");
        if (!clock || has("REMIND", "REMINDER", "NOTE", "MSG", "SONG")) return;
        boolean all = many("ALARM", "CLOCK");
        Set<Integer> s = u.used("ALARM", "CLOCK", "ALL", "PHONE");
        u.drop(s, "שלי שיש לי האלה כולם שמכוונים מכוונים פעילים הפעילים");
        Set<Integer> when = new HashSet<>(s);
        u.mark(when, "DELETE", "CLEAN", "DOWN", "OUT", "OFF", "STOP", "ON", "ACTIVATE", "RETURN");
        String hour = u.time(when);
        if (all && hour == null) {
            if (del() && !has("OFF")) {
                u.mark(s, DEL);
                u.add("alarm_delete", "תמחק את כל השעונים המעוררים", 0.92, s);
            } else if (has("OFF", "STOP", "MUTE")) {
                u.mark(s, "OFF", "STOP", "MUTE");
                u.add("alarm_off", "תכבה את כל השעונים המעוררים", 0.93, s);
            } else if (has("ON", "ACTIVATE", "RETURN")) {
                u.mark(s, "ON", "ACTIVATE", "RETURN");
                u.add("alarm_on", "תפעיל את כל השעונים המעוררים", 0.93, s);
            } else if (has("SHOW", "Q", "KNOW", "LIST", "READALOUD", "OPEN") || t.size() <= 3 && (u.plural("ALARM") || u.plural("CLOCK"))) {
                u.mark(s, SEE);
                u.add("alarms_show", "אילו שעונים מעוררים יש לי", 0.92, s);
            }
            return;
        }
        if (hour != null && !has("ON", "ACTIVATE", "PUT") && (del() || has("OFF", "STOP"))) u.add("alarm_off", "בטל את השעון של " + hour.replaceFirst("^ב-?", ""), 0.9, when);
        if (hour == null && has("NEXT", "ARRIVE", "WHEN", "Q", "KNOW", "SHOW") && !del() && !has("SNOOZE", "WORLD", "PUT", "STOPN", "BUS", "OFF", "STOP") && (has("NEXT") || any("קרוב הקרוב יצלצל מצלצל יעיר יפעל מכוון מוגדר") || has("WHEN"))) {
            u.mark(s, "NEXT", "ARRIVE", "WHEN", "Q", "KNOW", "SHOW", "WAKE", "TIME", "CALL");
            u.drop(s, "יצלצל מצלצל יעיר יפעל מכוון מוגדר קבוע");
            u.add("alarms_next", "מתי השעון הבא", 0.9, s);
        }
    }

    // ---------- תזכורות ----------

    private void reminders() {
        if (!has("REMINDER")) return;
        Set<Integer> s = used(DEL, "REMINDER", "ALL");
        u.drop(s, "שלי שיש לי כולם");
        if (!del()) {
            if (u.plural("REMINDER") && !has("ADD", "PUT", "WRITE", "MAKE") && t.size() <= 3) u.add("reminders_list", "מה התזכורות", 0.85, s);
            return;
        }
        int n = ordinal(s);
        if (n != 0 && !u.plural("REMINDER")) {
            u.add("reminder_delete", n > 0 ? "מחק תזכורת " + n : "תמחק את התזכורת האחרונה", 0.92, s);
            return;
        }
        String what = u.rest(s, true).replaceFirst("^(?:של|על|עם|לגבי) ", "");
        if (many("REMINDER") && what.length() < 2) u.add("reminder_delete", "תמחק את כל התזכורות", 0.93, s);
        else if (what.length() > 1 && what.split(" ").length <= 4) u.out.add(new Understand.Guess("reminder_delete", "מחק תזכורת " + what, 0.84));
    }

    // ---------- פתקים ----------

    private void notes() {
        if (!has("NOTE") || has("SHOP", "SEND", "TIMER", "REMIND")) return;
        int at = u.at("NOTE");
        boolean all = many("NOTE"), write = has("WRITE", "ADD", "PUT", "KEEP"), last = has("LAST");
        Set<Integer> s = u.used("NOTE", "ALL");
        u.drop(s, "שלי שיש לי שרשמתי שכתבתי");
        if (last && !u.plural("NOTE")) {
            u.mark(s, "LAST");
            if (del()) {
                u.mark(s, DEL);
                u.add("note_delete", "מחק את הפתק האחרון", 0.93, s);
            } else {
                Set<Integer> w = new HashSet<>(s);
                u.mark(w, "WRITE", "ADD", "PUT", "KEEP", "MORE");
                for (int i : new HashSet<>(w)) u.around(w, i);
                u.drop(w, "גם ועוד");
                String more = u.rest(w, true);
                if (more.length() > 1 && !has("SHOW", "READALOUD", "READ", "Q", "KNOW", "HEAR", "OPEN") && (write || t.get(at).f.startsWith("ל"))) {
                    u.out.add(new Understand.Guess("note_append", "הוסף לפתק האחרון " + more, 0.93));
                } else if (!write) {
                    u.mark(s, SEE);
                    u.mark(s, "HEAR");
                    u.drop(s, "כתוב רשום");
                    u.add("note_read", "קרא את הפתק האחרון", 0.92, s);
                }
            }
            return;
        }
        if (del() && all) {
            u.mark(s, DEL);
            u.add("note_delete", "מחק את כל הפתקים", 0.93, s);
            return;
        }
        if (!write && !del() && any("כמה מספר") && u.plural("NOTE")) {
            u.mark(s, "Q", "NUMBER");
            u.drop(s, "יש שמורים");
            u.add("notes_count", "כמה פתקים יש לי", 0.93, s);
            return;
        }
        if (!write && !del() && has("SEARCH", "WHERE", "SHOW", "Q", "READALOUD", "READ", "KNOW")) {
            u.mark(s, SEE);
            u.mark(s, "SEARCH");
            u.drop(s, "על של לגבי בנושא כתוב רשום שכתוב יש בו עם בשם");
            String what = u.rest(s, true);
            if (what.length() > 1 && what.split(" ").length <= 4) u.out.add(new Understand.Guess("notes_search", "מה רשמתי על " + what, 0.84));
        }
    }

    // ---------- קניות ----------

    private void shopping() {
        boolean shop = has("SHOP"), list = has("LIST") && !has("SONG", "BOOK", "NOTE", "FILE", "REMINDER", "ALARM", "CLOCK", "APP", "PLAYER", "DUPN");
        if (!shop && !list || has("REMIND", "REMINDER", "TIMER", "ALARM", "MSG", "NAV", "PICTURE", "FILE", "FOLDER", "SONG")) return;
        Set<Integer> s = u.used("SHOP", "LIST", "ALL");
        for (int i : new HashSet<>(s)) u.around(s, i);
        if (del()) {
            u.mark(s, DEL);
            for (int i : new HashSet<>(s)) u.around(s, i);
            u.drop(s, "שכבר קניתי כבר מתוך מה");
            String what = u.rest(s, true);
            if (what.length() < 2) {
                if (shop) u.add("shop_clear", "תמחק את כל רשימת הקניות", 0.92, s);
            } else if (what.split(" ").length <= 4) u.out.add(new Understand.Guess("shop_remove", "תוריד את " + what.replaceFirst("^את ", "") + " מרשימת הקניות", 0.88));
            return;
        }
        // "קניות חלב", "לסופר: לחם וביצים"
        if (shop && u.at("SHOP") == 0 && !t.get(0).f.startsWith("ה") && !has("SHOW", "Q", "KNOW", "READALOUD", "READ", "OPEN", "WHEN", "WHERE", "ADD", "WRITE", "PUT", "STOP", "OFF") && !told()) {
            Set<Integer> a = u.used("SHOP", "LIST");
            String what = u.rest(a, true);
            boolean verb = false;
            for (String x : what.split(" ")) verb |= Lexicon.verb(Lexicon.fold(x));
            if (what.length() > 1 && what.split(" ").length <= 5 && !verb) u.out.add(new Understand.Guess("shop_add", "תוסיף " + what + " לרשימת הקניות", 0.82));
        }
    }

    // ---------- הקלטות ומוזיקה ----------

    private void records() {
        if (!has("RECORD") || has("CALLN", "STOP", "MSG", "SONG", "REMIND")) return;
        Set<Integer> s = u.used("RECORD", "ALL");
        u.drop(s, "שלי שיש לי שהקלטתי");
        if (u.plural("RECORD") && !has("LAST", "DELETE")) {
            u.mark(s, SEE);
            u.mark(s, "HEAR");
            u.add("records_list", "ההקלטות שלי", 0.88, s);
        } else if (!has("DELETE") && (has("LAST") || any("שהקלטתי")) ) {
            u.mark(s, "LAST", "PLAY", "HEAR", "SHOW", "GET", "ACTIVATE", "PUT");
            u.add("record_play", "השמע את ההקלטה האחרונה", 0.92, s);
        }
    }

    private void music() {
        int song = u.at("SONG");
        if (has("SINGERS") && has("LIST", "SHOW", "Q", "KNOW") && !has("PLAY", "MSG")) {
            Set<Integer> z = u.used("SINGERS", "LIST", "SHOW", "Q", "KNOW", "PHONE", "ALL", "SONG");
            u.add("songs_list", "אילו שירים יש לי", 0.9, z);
        }
        if (has("MSG", "REMIND", "RECORD", "FILE", "BOOK", "ALARM", "TIMER")) return;
        Set<Integer> s = u.used("SONG");
        if (has("SHUFFLE")) {
            u.mark(s, "SHUFFLE", "PLAY", "HEAR", "PUT", "ACTIVATE");
            u.add("play_any", "נגן אקראי", song >= 0 ? 0.92 : 0.6, s);
        }
        boolean stopped = any("שעצרתי שעצרת שהפסקתי שהפסקת שעצר שהפסיק שנעצר מאיפה");
        if (song >= 0 && (has("CONT") || stopped && has("RETURN", "ACTIVATE", "PLAY", "ON"))) {
            u.mark(s, "CONT", "RETURN", "ACTIVATE", "PLAY", "ON", "HEAR");
            u.drop(s, "שעצרתי שעצרת שהפסקתי שהפסקת שעצר שהפסיק שנעצר מאיפה את");
            for (int i : s) t.get(i).story = false;
            u.add("music_resume", "תמשיך את המוזיקה", 0.95, s);
        }
        // "לא אוהב את השיר הזה, תעבור הלאה"
        if (has("SKIP", "MOVE") && has("NEXT") && (song >= 0 || t.size() <= 3)) {
            u.mark(s, "SKIP", "MOVE", "NEXT");
            u.drop(s, "לא אוהב אוהבת רוצה את הזה");
            u.add("music_next", "השיר הבא", song >= 0 ? 0.95 : 0.84, s);
        } else if (has("SKIP") && content() == 1 && any("דלג תדלג דלגי תדלגי לדלג")) u.out.add(new Understand.Guess("music_next", "השיר הבא", 0.8));
        if (content() == 1 && any("השהה תשהה השהיה להשהות פאוזה")) u.out.add(new Understand.Guess("music_pause", "עצור את המוזיקה", 0.85));
        if (song >= 0 && has("SILENT") && !has("PLAY", "HEAR", "Q")) {
            u.mark(s, "SILENT", "MOVE", "PUT");
            u.add("music_pause", "עצור את המוזיקה", 0.9, s);
        }
    }

    private int content() {
        int n = 0;
        for (Understand.Tok k : t) if (!k.filler) n++;
        return n;
    }

    // ---------- זמנים ----------

    private void zmanim() {
        if (has("REMIND", "REMINDER", "WAKE", "ALARM", "MSG", "SEND", "WRITE", "NOTE", "FILE", "PICTURE", "CALL", "PLAY")) return;
        boolean when = has("WHEN", "UNTIL", "TIME", "Q", "KNOW"), start = any("ממתי מתחיל מתחילה מאיזו מאיזה התחלת תחילת מוקדם מוקדמת אפשר"), end = has("UNTIL") || any("מאוחר נגמר סוף");
        Set<Integer> s = u.used("WHEN", "UNTIL", "TIME", "Q", "KNOW", "SAY", "PRAY");
        u.drop(s, "מתחיל מתחילה מאיזו מאיזה התחלת תחילת מוקדם מאוחר הכי מותר אפשר היום של זה תפילה תפילת התפילה להתפלל כבר");
        if (when && any("מנחה למנחה המנחה")) {
            u.drop(s, "מנחה למנחה המנחה גדולה");
            if (start && !end && !any("קטנה פלג")) u.add("zmanim", "מתי מנחה גדולה", 0.9, s);
            else if (end) u.add("zmanim", "מתי השקיעה", 0.8, s);
        }
        if (when && end && any("שחרית לשחרית")) {
            u.drop(s, "שחרית לשחרית");
            u.add("zmanim", "סוף זמן תפילה", 0.93, s);
        }
        if (has("PARASHA") && (has("NEXT") || any("אחרי הבאה")) && !has("BOOK")) {
            Set<Integer> p = u.used("PARASHA", "NEXT", "Q", "KNOW", "SHOW", "SHABBAT", "WHEN");
            u.drop(p, "שבוע השבוע בשבוע לשבוע הבאה הבא אחרי תהיה של");
            u.add("parasha", "מה הפרשה בשבוע הבא", 0.93, p);
        }
        if (any("דף הדף") && any("מחר היום אתמול") && !has("BOOK", "SCREEN") && (has("Q", "LEARN", "KNOW") || any("יומי היומי יהיה לומדים"))) {
            Set<Integer> p = u.used("Q", "LEARN", "KNOW", "WHEN");
            u.drop(p, "דף הדף מחר היום אתמול של יומי היומי יהיה היה לומדים בגמרא");
            u.add("dafyomi", "מה הדף היומי" + (any("מחר") ? " מחר" : any("אתמול") ? " אתמול" : ""), 0.9, p);
        }
        // "היום יום שלישי או רביעי"
        int days = 0;
        for (Understand.Tok k : t) if (k.f.matches("ראשונ|שני|שלישי|רביעי|חמישי|שישי|שבת")) days++;
        if (any("היום") && days > 0 && (days > 1 || has("Q")) && t.size() <= 7 && !has("WHEN", "SONG", "OPEN")) {
            Set<Integer> p = u.used("Q", "KNOW", "SHABBAT");
            u.drop(p, "היום יום ראשון שני שלישי רביעי חמישי שישי שבת או זה האם");
            u.add("date", "איזה יום היום", 0.9, p);
        }
        // שעה במקום אחר: "מה השעה עכשיו אצלם בפריז", "פריז שעה"
        if (any("שעה השעה מאוחר") || has("CLOCK")) for (int i = 0; i < t.size(); i++) for (int len = 2; len >= 1; len--) {
            if (i + len > t.size()) continue;
            String p = t.get(i).raw + (len == 2 ? " " + t.get(i + 1).raw : ""), z = null;
            for (String x : new String[]{p, p.length() > 3 && "בל".indexOf(p.charAt(0)) >= 0 ? p.substring(1) : p}) if (z == null && WorldClock.zone(x) != null) z = x;
            if (z == null) continue;
            Set<Integer> q = u.used("Q", "TIME", "CLOCK", "KNOW", "SAY", "SHOW");
            for (int j = i; j < i + len; j++) q.add(j);
            u.drop(q, "עכשיו אצלם אצל שם כרגע השעה שעה");
            u.add("world_time", "מה השעה ב" + z, 0.95, q);
            return;
        }
        // חגים: "בעוד כמה זמן פורים", "חנוכה, מתי זה"
        boolean bare = !has("WHEN", "PLAY", "HEAR", "SONG", "OPEN", "NOTE", "SHOP", "ADD") && any("צום תענית הצום התענית");
        if ((has("WHEN") || any("כמה עוד נשאר באיזה יוצא חל") || bare) && !has("CALC", "MUL", "PLUS", "SONG", "NOTE")) {
            StringBuilder b = new StringBuilder();
            for (Understand.Tok k : t) b.append(k.raw).append(' ');
            Holidays.Holiday h = Holidays.find(b.toString().trim());
            if (h != null) {
                Set<Integer> q = u.used("WHEN", "Q", "LEFT", "MORE", "TIME", "KNOW", "EXIT", "ARRIVE", "UNTIL");
                String name = h.aliases[0];
                for (String a : h.aliases) if (b.indexOf(a) >= 0 && a.length() > 2) {
                    name = a;
                    for (String x : a.split(" ")) for (int i = 0; i < t.size(); i++) if (t.get(i).raw.endsWith(x)) q.add(i);
                }
                u.drop(q, "צום תענית הצום התענית ימים יום זמן השנה שנה ערב ליל חג בעוד יוצא חל זה יהיה עד שבוע בשבוע");
                u.add("holiday", (any("כמה") && any("ימים זמן") ? "כמה ימים ל" : "מתי ") + name, 0.9, q);
            }
        }
    }

    // ---------- הודעות ושיחות ----------

    private void messages() {
        if (has("MSG") && !has("SEND", "DELETE", "REMIND", "SMSV", "TELL") && !has("SONG")) {
            Set<Integer> s = u.used("MSG", "ALL", "LAST", "NEW", "READALOUD", "READ", "SHOW", "Q", "KNOW", "HEAR", "OPEN", "GET", "SAY", "WRITE");
            u.drop(s, "שקיבלתי קיבלתי שהגיעה שהגיעו שהגיע הגיעו הגיעה הגיע שנכנסו שנכנסה נכנסה כתוב כתבו רשום לי אליי שלי יש היום מהיום");
            for (int i : s) t.get(i).story = false;
            Understand.Hit h = u.find(u.w.people, true, 0.86);
            if (h != null && t.get(h.from).f.startsWith("ל")) return; // "הודעה לדוד להביא מפתחות": לשלוח
            if (h != null && h.from >= 1) {
                Understand.span(s, h);
                u.drop(s, "מ של מאת");
                u.add("messages_read", "מה כתב לי " + h.name.name, 0.93, s);
            } else u.add("messages_read", "יש לי הודעות חדשות", 0.9, s);
            return;
        }
        // "מה משה כתב", "תקריא מה ששלח לי דני", "מה אבא רצה"
        if (any("כתב כתבה שלח שלחה ביקש ביקשה רצה רצתה ענה ענתה ששלח ששלחה שכתב שכתבה רוצה") && (has("READALOUD", "SHOW", "READ", "KNOW") || t.get(0).f.equals("מה")) && !has("CALL", "CALLN", "NOTE", "BOOK", "FILE")) {
            Understand.Hit h = u.find(u.w.people, true, 0.9);
            if (h != null) {
                Set<Integer> s = u.used("READALOUD", "SHOW", "READ", "KNOW", "Q", "SEND", "WRITE", "GET");
                Understand.span(s, h);
                u.drop(s, "כתב כתבה שלח שלחה ביקש ביקשה רצה רצתה ענה ענתה ששלח ששלחה שכתב שכתבה לי אליי רוצה ממני האחרונה");
                for (int i : s) t.get(i).story = false;
                u.add("messages_read", "מה כתב לי " + h.name.name, 0.88, s);
            }
        }
        // "מתי אמא התקשרה", "מישהו צלצל אליי"
        if (any("התקשרה התקשר התקשרו צלצלה צלצל צלצלו חייג טלפן דיברתי") && (has("WHEN", "WHO", "Q", "KNOW", "TIME") || any("מישהו")) && !has("RETURN", "MSG", "REMIND")) {
            Set<Integer> s = u.used("WHEN", "WHO", "Q", "KNOW", "TRIED", "CALL", "TIME", "LAST", "TALK");
            Understand.Hit h = u.find(u.w.people, true, 0.86);
            if (h != null) Understand.span(s, h);
            u.drop(s, "התקשרה התקשר התקשרו צלצלה צלצל צלצלו חייג טלפן דיברתי אליי אלי מישהו פעם עם היום לאחרונה");
            for (int i : s) t.get(i).story = false;
            u.add("calls_log", "מי התקשר", 0.9, s);
        }
    }

    /** "תנסה עוד פעם את יוסי לוי", "תשיג לי את דני": חיוג, שתמיד שואל קודם. */
    private void call() {
        if (!has("TRY", "GET") || has("MSG", "SONG", "NUMBER", "PHONE", "APP", "OPEN", "PLAY", "SEND", "BOOK", "Q", "NOTE")) return;
        Understand.Hit h = u.find(u.w.people, false, 0.92);
        if (h == null) return;
        Set<Integer> s = u.used("TRY", "GET", "CALL", "CONNECT");
        Understand.span(s, h);
        u.drop(s, "עוד פעם שוב להשיג תפוס לתפוס");
        for (int i : s) t.get(i).story = false;
        u.add("call", "תתקשר ל" + h.name.name, 0.9, s);
    }

    // ---------- קבצים ----------

    /** הפועל לתחילת המשפט ("את התמונות מהיום תעביר לשמחות"), ומילים אחרות לאותה פעולה. רק מה ש-FileCmd מבין, ורק כשיש קובץ, תמונה, תיקייה או יעד של קבצים. */
    private void files() {
        boolean noun = has("FILE", "PICTURE", "VIDEO", "FOLDER") || any("צילומים הצילומים צילומי"), card = has("CARD") && !has("PRICE"), trash = has("TRASHN") && any("סל הסל בסל שבסל מהסל לסל מחזור");
        if (!noun && !card && !trash && !any("במסמכים למסמכים להורדות בהורדות הורדות ירד ירדו שירד שירדו") || has("MSG", "SEND", "SMSV", "REMIND", "REMINDER", "NOTE", "BOOK", "APP", "SETTINGS", "CONTACTS", "PHOTO", "CAMERA") || has("SONG") && !has("FOLDER") || has("WRITE") && !any("שכתוב כתוב")) return;
        if (trash) {
            Set<Integer> s = u.used("TRASHN", "ALL", "FILE", "PICTURE");
            u.drop(s, "מה שבסל שב יש לגמרי מחזור המחזור לצמיתות סופית");
            if (del()) {
                u.mark(s, DEL);
                u.add("file_trash", "רוקן סל", 0.92, s);
            } else if (!has("RETURN", "MOVE")) {
                u.mark(s, SEE);
                u.add("file_trash", "סל המחזור", 0.88, s);
            }
            return;
        }
        if ((has("RETURN") || has("DELETE") && any("בטל תבטל לבטל")) && (any("למקום במקום חזרה בחזרה שהיו שהיה שהעברתי שמחקתי העברה מחיקה המחיקה ההעברה") || has("PREV"))) {
            u.out.add(new Understand.Guess("file_undo", any("שמחקתי מחיקה המחיקה") ? "בטל מחיקה" : "בטל העברה", 0.9));
            return;
        }
        if (told() && !any("הגיע הגיעו")) return;
        int v = -1;
        String verb = null;
        boolean wishTo = any("שכל שה") && any("יהיו יהיה") || any("יהיו");
        for (int i = 0; i < t.size() && v < 0; i++) {
            Set<String> c = t.get(i).c;
            if (c.contains("COPYV") || c.contains("BACKUP") && (card || any("למחשב"))) verb = "תעתיק";
            else if (c.contains("MOVE") && !t.get(i).f.startsWith("מ") || c.contains("PUT") || c.contains("ADD") || c.contains("KEEP") && (card || any("במסמכים בהורדות") || has("FOLDER")) || t.get(i).f.equals("יהיו") && wishTo) verb = "תעביר";
            else if (c.contains("DELETE") || c.contains("CLEAN") || c.contains("DOWN") && t.get(i).f.matches("(?:ת|ל)?ה?וריד[וי]?|הורד") && !card) verb = "תמחק";
            else continue;
            v = i;
        }
        StringBuilder b = new StringBuilder();
        if (verb != null) {
            boolean after = false;
            for (int i = 0; i < t.size(); i++) {
                if (i == v) {
                    after = true;
                    continue;
                }
                Understand.Tok k = t.get(i);
                if (k.filler && !k.f.matches("של|את|על|ב|ל|כל|אחד|היומ") && !(i > 0 && t.get(i - 1).f.startsWith("שקורא")) || k.f.matches("רוצה|צריכ|שאנ[יו]|שיהיו")) continue;
                b.append(b.length() > 0 ? " " : "").append(k.raw);
            }
            String s = phrase(b.toString());
            if (!verb.equals("תמחק")) { // "תשים ... במסמכים" -> "למסמכים"
                int last = s.lastIndexOf(' ');
                Matcher m = Pattern.compile("^(.+) ב(תיקייה|תיקיה|תיקיית|תיקית|כרטיס(?: ה?זיכרון)?|מסמכים|הורדות|תמונות|זיכרון|טלפון)( .+)?$").matcher(s);
                if (last > 0 && m.matches()) s = m.group(1) + " ל" + m.group(2) + (m.group(3) == null ? "" : m.group(3));
                if (!Pattern.compile("(?:^| )(?:ל|אל )\\S").matcher(s).find()) return;
            }
            command(verb + " " + s, verb.equals("תמחק") ? 0.86 : 0.9);
            return;
        }
        if (has("MAKE") || any("תפתח פתח תעשה") && any("שקוראים ששמה חדשה בשם שנקראת") && has("FOLDER")) {
            Set<Integer> s = u.used("MAKE", "OPEN", "FOLDER", "NEW", "PUT");
            for (int i : new HashSet<>(s)) u.around(s, i);
            u.drop(s, "שקוראים לה ששמה בשם שנקראת תעשה בשביל עבור");
            String name = u.rest(s, true);
            if (has("FOLDER") && name.length() > 1) command("תיצור תיקייה חדשה בשם " + name, 0.92);
            return;
        }
        // הצגה: "איפה התמונות שצילמתי אתמול", "מה ירד לטלפון היום", "קובצי PDF", "תיקיית מוזיקה"
        boolean came = any("ירד ירדו שירד שירדו הגיע הגיעו שהגיעו");
        for (int i = 0; i < t.size(); i++) {
            Understand.Tok k = t.get(i);
            if (k.c.contains("SHOW") || k.c.contains("WHERE") || k.c.contains("Q") || k.c.contains("OPEN") || k.c.contains("KNOW") || k.c.contains("SEARCH") || k.c.contains("GET") || k.c.contains("LIST") && !k.c.contains("FILE")
                    || k.c.contains("PHONE") || k.filler && !k.f.matches("של|את|היומ|כל|ב") && !(i > 0 && t.get(i - 1).f.startsWith("שקורא")) || came && k.f.matches("ש?ירדו?|ש?הגיעו?")) continue;
            b.append(b.length() > 0 ? " " : "").append(k.raw);
        }
        String s = phrase(b.toString()).replaceFirst("^(?:את )?(?:כל )?ה?", "");
        if (s.length() < 2) return;
        if (has("FOLDER")) {
            Matcher m = Pattern.compile("^(?:תיקייה|תיקיה|תיקיית|תיקית) (?:של )?(.+)$").matcher(s);
            if (m.matches()) command("תראה את תיקיית " + m.group(1), 0.88);
        } else if (came && !has("PICTURE", "VIDEO", "FILE")) {
            String when = s.replaceFirst("^(?:מה )?(?:חדש )?", "").trim();
            command("אילו קבצים הגיעו " + when, 0.86);
        } else command("תראה לי " + s, has("SHOW", "WHERE", "Q", "KNOW", "SEARCH", "GET") || t.size() <= 3 ? 0.86 : 0.62);
    }

    /** ניסוחים שמשתנים רק במילות הקישור. */
    private static String phrase(String s) {
        s = (" " + s + " ").replaceAll(" (?:שצילמתי|שצולמו|שצילמנו) ", " ").replaceAll(" של (אתמול|היום|השבוע|שלשום) ", " מ$1 ").replaceAll(" (?:מ)?(אתמול|היום) ", " מ$1 ").replace(" מהשבוע ", " מהשבוע ").replaceAll(" השבוע ", " מהשבוע ")
                .replaceAll(" (?:את )?(?:כל )?מה שב(?=תיקי|כרטיס|הורדות)", " את כל הקבצים מ").replaceAll(" (?:את )?כל הקבצים שב(?=תיקי|כרטיס|הורדות)", " את כל הקבצים מ").replaceAll(" שכל ", " את כל ").replaceAll(" (תיקי(?:ה|יה)) (?:שקוראים לה|ששמה|בשם|שנקראת) ", " תיקיית ")
                .replaceAll(" ה(תיקי(?:ה|יה)) (?:שקוראים לה|ששמה|בשם|שנקראת) ", " תיקיית ").replaceAll(" (ל|ב|מ)(?:ה)?תיקי(?:ה|יה) (?:של |בשם )?", " $1תיקיית ").replaceAll("\\s+", " ").trim();
        return s.startsWith("כל ") ? "את " + s : s;
    }

    private void command(String s, double conf) {
        String n = s.replaceAll("\\s+", " ").trim();
        FileCmd c = FileCmd.parse(n, false, u.w.now.getTimeInMillis());
        if (c == null && n.matches("^(?:תעביר|תעתיק|תמחק) .*")) {
            // "את חוזה השכירות תעביר למסמכים": בלי המילה "קובץ", כשהיעד ברור
            String m = n.replaceFirst("^(תעביר|תעתיק|תמחק) (?:את )?(?:ה)?", "$1 את הקובץ ");
            if (FileCmd.destination(m) != null && Pattern.compile(" ל(?:תיקי|כרטיס|מסמכים|הורדות|תמונות|זיכרון)").matcher(m).find()) {
                c = FileCmd.parse(m, false, u.w.now.getTimeInMillis());
                n = m;
                conf -= 0.08;
            }
        }
        if (c == null) {
            // "קובצי PDF": חיפוש לפי סוג (FileFinder)
            if (n.matches("^תראה לי (?:קובצי|קבצי|מסמכי|קבצים|מסמכים) .+")) u.out.add(new Understand.Guess("file_find", n.replaceFirst("^תראה לי", "חפש"), conf));
            return;
        }
        if ((c.op == FileCmd.Op.MOVE || c.op == FileCmd.Op.COPY) && c.dest == null) return;
        u.out.add(new Understand.Guess("file_" + c.op.name().toLowerCase(java.util.Locale.ROOT), n, conf));
    }

    // ---------- הטלפון ----------

    private void device() {
        if (has("SOUND") && !has("SONG", "MSG", "RECORD", "REMIND", "CALL")) {
            Set<Integer> s = u.used("SOUND", "UP", "PUT", "MOVE", "RAISE", "DOWN", "ACTIVATE", "MORE", "PHONE", "HIGH", "LOW", "UNTIL");
            u.drop(s, "מקסימום למקסימום מקסימלי מקסימלית מינימום למינימום מלא מלאה הכי הסוף לסוף חצי לחצי לחמישים באמצע אמצע בינוני בינונית הגבוה ביותר שיש");
            if (any("מקסימום למקסימום מקסימלי מקסימלית מלא מלאה הסוף לסוף") || any("הכי") && has("HIGH")) u.add("volume_set", "עוצמה 100", 0.92, s);
            else if (any("מינימום למינימום") || any("הכי") && has("LOW")) u.add("volume_set", "עוצמה 10", 0.9, s);
            else if (any("חצי לחצי אמצע באמצע בינוני בינונית")) u.add("volume_set", "עוצמה 50", 0.92, s);
        }
        if (any("להשתמש משתמשים משתמש עובדים") && (any("בך איך") || any("בעוזר העוזר"))) {
            Set<Integer> s = new HashSet<>();
            u.drop(s, "להשתמש משתמשים משתמש עובדים בך איך בעוזר העוזר");
            u.add("help", "עזרה", 0.9, s);
        }
        if (any("פקודות הפקודות") && !has("DELETE")) {
            Set<Integer> s = used(SEE);
            u.drop(s, "פקודות הפקודות שלי שהגדרתי הגדרתי שיש לי קיימות הוספתי שהוספתי");
            for (int i : s) t.get(i).story = false;
            u.add("my_commands", "הפקודות שלי", 0.9, s);
        }
        if (any("כללים הכללים") && !has("DELETE")) {
            Set<Integer> s = used(SEE);
            u.drop(s, "כללים הכללים שלי שהגדרתי הגדרתי שיש לי");
            for (int i : s) t.get(i).story = false;
            u.add("rules", "הכללים שלי", 0.9, s);
        }
        if (has("RETURN", "SAY", "READALOUD") && any("שאמרת אמרת ששאלת")) {
            Set<Integer> s = u.used("RETURN", "SAY", "READALOUD", "Q");
            u.drop(s, "שאמרת אמרת מה על עוד פעם שוב האחרון");
            for (int i : s) t.get(i).story = false;
            u.add("repeat", "חזור על זה", 0.93, s);
        }
        if (del() && any("כאן פה השיחה שיחה הבקשות ההיסטוריה היסטוריה") && !has("FILE", "NOTE", "REMINDER", "ALARM", "CLOCK", "SHOP", "PICTURE", "CONTACTS", "NUMBER") && !any("שיחות")) {
            Set<Integer> s = used(DEL, "ALL", "CALLN", "SCREEN");
            u.drop(s, "מה שכתוב כתוב כאן פה השיחה שיחה הבקשות ההיסטוריה היסטוריה שכתבתי שאמרנו");
            for (int i : s) t.get(i).story = false;
            u.add("clear_chat", "תנקה את השיחה", 0.92, s);
        }
    }

    // ---------- המרות, חשבון, לוח ----------

    private void more() {
        StringBuilder b = new StringBuilder();
        for (Understand.Tok k : t) if (!k.c.contains("CONVERT")) b.append(b.length() > 0 ? " " : "").append(k.raw);
        String s = b.toString();
        // "תהפוך 30 פרנהייט לצלזיוס", "קילו וחצי לגרם", "כוס במיליליטר"
        if (t.size() <= 9 && !has("REMIND", "SHOP", "ADD", "NOTE", "MSG")) {
            Matcher m = Pattern.compile("^(?:מה |כמה |כמה זה |תגיד לי )?(.+?) (?:ל|ב)-?(\\S+)$").matcher(s);
            if (m.matches()) {
                String n = m.group(1).replaceFirst("^(ק?ילו|ליטר|כוס|מטר|מייל|טון) וחצי$", "1.5 $1").replaceFirst("^חצי (.+)$", "0.5 $1").replaceFirst("^רבע (.+)$", "0.25 $1");
                if (!n.matches(".*\\d.*") && HebNum.parse(n.split(" "), 0) == null) n = "1 " + n;
                String say = "כמה זה " + n + " ב" + m.group(2);
                String[] r = Units.convert(say);
                if (r != null && !Units.KITCHEN.equals(r[0])) u.out.add(new Understand.Guess("units", say, 0.93));
            }
            if (s.matches("^(?:מה זה |כמה |תחשב )?(?:חצי|רבע|שליש|עשירית) (?:מ|של ).+$")) {
                String e = "כמה זה " + s.replaceFirst("^(?:מה זה |כמה |תחשב )", "");
                if (Calc.eval(e.substring(7)) != null) u.out.add(new Understand.Guess("calc", e, 0.92));
            }
        }
        if (has("MEASURE", "BEEP", "TIMER", "PUT") && any("שניות")) {
            Matcher d = Pattern.compile("(?:^| )ל?-?(\\S+) שניות").matcher(s);
            if (d.find() && HebNum.parse(new String[]{d.group(1)}, 0) != null) u.out.add(new Understand.Guess("timer", "טיימר ל-" + d.group(1) + " שניות", 0.9));
        }
        Matcher m = Pattern.compile("^(.+?) (נולדה?|יום (?:ה)?הולדת|יום (?:ה)?זיכרון|יארצייט|נפטרה?) (?:שלו |שלה )?ב-?(.+?)(?:,? (?:תרשום|תזכור|תשמור|תוסיף|רשום)(?: לי)?(?: את זה)?)?$").matcher(s);
        if (m.matches() && m.group(1).split(" ").length <= 3 && !has("Q", "WHEN", "WHO")) {
            String kind = m.group(2).matches("נולדה?|.*הולדת") ? "יום הולדת" : "יום זיכרון";
            u.out.add(new Understand.Guess("memorial_add", "תוסיף " + kind + " ל" + m.group(1) + " ב" + m.group(3), 0.86));
        }
    }
}
