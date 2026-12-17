// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/nlu/Utt.kt
package il.ozerishi.nlu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static il.ozerishi.nlu.HebrewNumbers.set;

/**
 * משפט מוכן לחילוץ משבצות: מילים, מספרים, וסימון "תפוס" לכל מילה, כך שמילה שמשבצת אחת לקחה (שעה, תאריך, קו)
 * לא נכנסת שוב למשבצת של טקסט חופשי (שם תחנה, תזכורת).
 */
public final class Utt {

    /** טווח מילים [start, end) עם ערך מפוענח. */
    public static final class Span<T> {
        public final int start, end;
        public final T value;
        public final String cue;

        Span(int start, int end, T value, String cue) {
            this.start = start;
            this.end = end;
            this.value = value;
            this.cue = cue;
        }

        Span(int start, int end, T value) {
            this(start, end, value, "");
        }
    }

    /** שעה. known = האם ידוע בוקר/ערב (ערך 24 שעות); אחרת h הוא 1..12 כפי שנאמר. */
    public static final class TimeVal {
        public final int h, m;
        public final boolean known;

        TimeVal(int h, int m, boolean known) {
            this.h = h;
            this.m = m;
            this.known = known;
        }

        public String format() {
            return known ? String.format(Locale.ROOT, "%02d:%02d", h, m) : String.format(Locale.ROOT, "%d:%02d", h, m);
        }
    }

    public final String surface;
    public final List<TextNorm.Tok> toks;
    public final List<String> w;
    public final int n;
    public final boolean[] used;
    private final boolean[] protectedMask;
    /** המספר שמתחיל בכל מילה, אם יש (שמות כמו באר שבע אינם מספרים). */
    public final HebrewNumbers.Num[] nums;

    public Utt(String text) {
        surface = TextNorm.surface(text);
        toks = TextNorm.tokens(surface);
        List<String> ws = new ArrayList<String>(toks.size());
        for (TextNorm.Tok t : toks) ws.add(t.w);
        w = Collections.unmodifiableList(ws);
        n = w.size();
        used = new boolean[n];
        protectedMask = new boolean[n];
        int i = 0;
        while (i < n) {
            int l = HebrewNumbers.protectedLen(w, i);
            if (l > 0) {
                for (int k = i; k < i + l; k++) protectedMask[k] = true;
                i += l;
            } else {
                i++;
            }
        }
        nums = new HebrewNumbers.Num[n];
        for (int k = 0; k < n; k++) nums[k] = protectedMask[k] ? null : HebrewNumbers.parseAt(w, k);
    }

    /** מילה בתוך שם קבוע שיש בו מילת מספר (באר שבע, מאה שערים). */
    public boolean isProtected(int i) {
        return i >= 0 && i < n && protectedMask[i];
    }

    public HebrewNumbers.Num num(int i) {
        return i >= 0 && i < n ? nums[i] : null;
    }

    public boolean free(int i) {
        return i >= 0 && i < n && !used[i];
    }

    public void mark(int a, int b) {
        for (int k = a; k < b; k++) if (k >= 0 && k < n) used[k] = true;
    }

    public void mark(Span<?> s) {
        mark(s.start, s.end);
    }

    public Character punct(int i) {
        return i >= 0 && i < toks.size() ? toks.get(i).punctAfter : null;
    }

    public String word(int i) {
        return i >= 0 && i < n ? w.get(i) : null;
    }

    public boolean has(String... words) {
        for (String x : w) for (String y : words) if (x.equals(y)) return true;
        return false;
    }

    /** האם אחת המילים במשפט שייכת ל-s. */
    public boolean any(Set<String> s) {
        for (String x : w) if (s.contains(x)) return true;
        return false;
    }

    public int indexOf(String word, int from) {
        for (int i = from; i < n; i++) if (w.get(i).equals(word)) return i;
        return -1;
    }

    public String text(int a, int b) {
        StringBuilder sb = new StringBuilder();
        for (int i = a; i < b; i++) {
            if (i > a) sb.append(' ');
            sb.append(w.get(i));
        }
        return sb.toString();
    }

    /** האם המילים [i, i+phrase.size) שוות לביטוי. */
    public boolean at(int i, List<String> phrase) {
        if (i < 0 || i + phrase.size() > n) return false;
        for (int k = 0; k < phrase.size(); k++) if (!w.get(i + k).equals(phrase.get(k))) return false;
        return true;
    }

    public int containsPhrase(String phrase) {
        List<String> p = Arrays.asList(phrase.split(" ", -1));
        for (int i = 0; i <= n - p.size(); i++) if (at(i, p)) return i;
        return -1;
    }

    static boolean eq(String a, String b) {
        return a != null && a.equals(b);
    }

    // ---------------------------------------------------------------- שעות

    private static final int AM = 0, PM = 1, NOON = 2, NIGHT = 3;
    private static final Set<String> AM_WORDS = set("בבוקר", "בוקר", "לפנה\"צ", "לפנהצ", "am");
    private static final Set<String> NOON_AFTER = set("הצהריים", "הצהרים");
    private static final Set<String> PM_WORDS = set("בערב", "ערב", "אחה\"צ", "אחהצ", "pm");
    private static final Set<String> AFTER = set("אחר", "אחרי");
    private static final Set<String> PM_DASH = set("אחר-הצהריים", "אחרי-הצהריים");
    private static final Set<String> NOON_WORDS = set("בצהריים", "בצהרים", "צהריים", "צהרים");
    private static final Set<String> NIGHT_WORDS = set("בלילה", "לילה");

    /** {תקופה, סוף} או null. */
    private int[] periodAt(int i) {
        String a = word(i);
        if (a == null) return null;
        String b = word(i + 1);
        if (AM_WORDS.contains(a)) return new int[]{AM, i + 1};
        if (a.equals("לפנות") && eq(b, "בוקר")) return new int[]{AM, i + 2};
        if (a.equals("לפני") && NOON_AFTER.contains(b)) return new int[]{AM, i + 2};
        if (PM_WORDS.contains(a)) return new int[]{PM, i + 1};
        if (AFTER.contains(a) && NOON_AFTER.contains(b)) return new int[]{PM, i + 2};
        if (PM_DASH.contains(a)) return new int[]{PM, i + 1};
        if (NOON_WORDS.contains(a)) return new int[]{NOON, i + 1};
        if (NIGHT_WORDS.contains(a)) return new int[]{NIGHT, i + 1};
        return null;
    }

    /** "הערב בשמונה", "מחר בבוקר בשבע": מילת תקופה ממש לפני השעה. {תקופה, התחלה} או null. */
    private int[] periodBefore(int i) {
        String a = word(i - 1);
        if (a == null) return null;
        if (a.equals("הערב") || a.equals("בערב")) return new int[]{PM, i - 1};
        if (a.equals("הבוקר") || a.equals("בבוקר")) return new int[]{AM, i - 1};
        if (a.equals("הלילה") || a.equals("בלילה")) return new int[]{NIGHT, i - 1};
        if (a.equals("בצהריים") || a.equals("בצהרים")) return new int[]{NOON, i - 1};
        if (a.equals("בוקר") && eq(word(i - 2), "לפנות")) return new int[]{AM, i - 2};
        return null;
    }

    private static int applyPeriod(int h, int p) {
        switch (p) {
            case AM: return h == 12 ? 0 : h;
            case PM: return h < 12 ? h + 12 : h;
            case NOON: return h >= 1 && h <= 5 ? h + 12 : h;
            default:
                if (h >= 6 && h <= 11) return h + 12;
                if (h == 12) return 0;
                return h;
        }
    }

    private static final class Core {
        final int end, h, m;
        final boolean strong, known;
        final String prefix;

        Core(int end, int h, int m, boolean strong, String prefix, boolean known) {
            this.end = end;
            this.h = h;
            this.m = m;
            this.strong = strong;
            this.prefix = prefix;
            this.known = known;
        }
    }

    private static final Pattern CLOCK_RE = Pattern.compile("^(ב|ל|וב|ול|מ|עד|כ)?-?(\\d{1,2})[:.](\\d{2})$");
    private static final Set<String> HOUR_PREFIX = set("", "ב", "ל", "וב", "ול", "מ", "עד", "כ", "בסביבות");

    private HebrewNumbers.Num hourNum(int i) {
        HebrewNumbers.Num x = num(i);
        if (x == null) return null;
        if (x.suffix.length() > 0 || x.value > 24) return null;
        if (!x.fromWords && x.digits.length() > 2) return null;
        return x;
    }

    private static HebrewNumbers.Pred is(final String s) {
        return new HebrewNumbers.Pred() {
            @Override
            public boolean ok(String x) {
                return x.equals(s);
            }
        };
    }

    private static final HebrewNumbers.Pred MIDNIGHT = is("חצות"), QUARTER = is("רבע");

    private Core parseCore(int k) {
        String wk = word(k);
        if (wk == null) return null;
        Matcher cm = CLOCK_RE.matcher(wk);
        if (cm.matches()) {
            int h = Integer.parseInt(cm.group(2));
            int mi = Integer.parseInt(cm.group(3));
            if (h > 24 || mi > 59) return null;
            String g1 = cm.group(1) == null ? "" : cm.group(1);
            return new Core(k + 1, h % 24, mi, true, g1, cm.group(2).length() == 2 || h >= 13 || h == 0);
        }
        String[] sp = HebrewNumbers.splitPrefix(wk, MIDNIGHT);
        if (sp != null) return new Core(k + 1, 0, 0, true, sp[0], true);
        // רבע לשמונה = 7:45
        sp = HebrewNumbers.splitPrefix(wk, QUARTER);
        if (sp != null) {
            HebrewNumbers.Num hn = hourNum(k + 1);
            if (hn != null && hn.prefix.equals("ל") && hn.value >= 1 && hn.value <= 12) {
                int h = hn.value == 1 ? 12 : hn.value - 1;
                return new Core(hn.end, h, 45, true, sp[0], false);
            }
        }
        HebrewNumbers.Num hn = hourNum(k);
        if (hn == null) return null;
        if (!HOUR_PREFIX.contains(hn.prefix)) return null;
        // עשרה לתשע = 8:50 ; עשרים לשמונה = 7:40
        if (hn.fromWords && (hn.value == 5 || hn.value == 10 || hn.value == 20 || hn.value == 25)) {
            HebrewNumbers.Num nx = hourNum(hn.end);
            if (nx != null && nx.prefix.equals("ל") && nx.value >= 1 && nx.value <= 12) {
                int h = nx.value == 1 ? 12 : nx.value - 1;
                return new Core(nx.end, h, 60 - hn.value, true, hn.prefix, false);
            }
        }
        int h = hn.value;
        int end = hn.end;
        int m = 0;
        boolean strong = false;
        String nx = word(end);
        HebrewNumbers.Num nn = num(end);
        HebrewNumbers.Num q = num(end + 1);
        if (eq(nx, "וחצי")) {
            m = 30;
            end++;
            strong = true;
        } else if (eq(nx, "ורבע")) {
            m = 15;
            end++;
            strong = true;
        } else if (eq(nx, "בדיוק")) {
            end++;
            strong = true;
        } else if (eq(nx, "פחות") && eq(word(end + 1), "רבע")) {
            m = 45;
            h = h <= 1 ? 12 : h - 1;
            end += 2;
            strong = true;
        } else if (eq(nx, "פחות") && q != null && q.value >= 1 && q.value <= 30 && q.prefix.length() == 0) {
            m = 60 - q.value;
            h = h <= 1 ? 12 : h - 1;
            end = q.end;
            strong = true;
        } else if (nn != null && nn.prefix.equals("ו") && nn.value >= 1 && nn.value <= 59 && nn.suffix.length() == 0) {
            m = nn.value;
            end = nn.end;
            strong = true;
        } else if (nn != null && nn.prefix.length() == 0 && nn.fromWords && hn.fromWords && nn.value >= 10 && nn.value <= 59) {
            m = nn.value;
            end = nn.end;
            strong = true;
        }
        if (strong && (eq(word(end), "דקות") || eq(word(end), "דק"))) end++;
        return new Core(end, h, m, strong, hn.prefix, h >= 13 || h == 0);
    }

    private static final Map<String, String> TIME_CUES = new HashMap<String, String>();

    static {
        String[] cues = {"בשעה", "at", "לשעה", "at", "השעה", "", "בסביבות", "at", "סביבות", "at", "בערך", "at",
                "עד", "by", "לפני", "by", "אחרי", "after", "מאחרי", "after", "לקראת", "by", "החל", "after"};
        for (int i = 0; i < cues.length; i += 2) TIME_CUES.put(cues[i], cues[i + 1]);
    }

    private static final Set<String> NOT_AFTER_TIME = set(
            "דקות", "דקה", "שעות", "שעה", "שניות", "שנייה", "אחוז", "יציאות", "היציאות", "אוטובוסים", "האוטובוסים",
            "נסיעות", "הנסיעות", "זמנים", "הזמנים", "תחנות", "פעמים", "ימים", "שקל", "שקלים", "%");

    public Span<TimeVal> timeAt(int i, boolean allowBare) {
        return timeAt(i, allowBare, true);
    }

    /** שעה שמתחילה במילה i. בלי מילת רמז, ב/ל, דקות או תקופה - רק עם allowBare. */
    public Span<TimeVal> timeAt(int i, boolean allowBare, boolean allowLamed) {
        if (!free(i)) return null;
        int k = i;
        String cue = "";
        for (int r = 0; r < 2; r++) {
            String c = word(k);
            if (c == null) return null;
            String cv = TIME_CUES.get(c);
            if (cv != null && free(k)) {
                if (cue.length() == 0) cue = cv;
                k++;
            } else {
                break;
            }
        }
        if (!free(k)) return null;
        Core core = parseCore(k);
        if (core == null) return null;
        if ((core.prefix.equals("ל") || core.prefix.equals("ול")) && !allowLamed && !core.strong) return null;
        int end = core.end;
        int start = i;
        int per = -1;
        int[] pa = periodAt(end);
        if (pa != null) {
            per = pa[0];
            end = pa[1];
        }
        if (per < 0 && i == k) {
            int[] pb = periodBefore(i);
            if (pb != null) {
                per = pb[0];
                if (free(pb[1])) start = pb[1];
            }
        }
        String prefixCue;
        String cp = core.prefix;
        if (cp.equals("ב") || cp.equals("וב") || cp.equals("כ") || cp.equals("בסביבות")) prefixCue = "at";
        else if (cp.equals("ל") || cp.equals("ול")) prefixCue = "at";
        else if (cp.equals("עד")) prefixCue = "by";
        else if (cp.equals("מ")) prefixCue = "after";
        else prefixCue = "";
        if (cue.length() == 0) cue = prefixCue;
        boolean strong = core.strong || per >= 0 || cue.length() > 0;
        if (!strong && !allowBare) return null;
        if (NOT_AFTER_TIME.contains(word(end))) return null;
        if (core.h > 24) return null;
        int h = core.h;
        boolean known = core.known;
        if (per >= 0) {
            h = applyPeriod(h, per);
            known = true;
        }
        if (h == 24) {
            h = 0;
            known = true;
        }
        if (!known && !(h >= 1 && h <= 12)) return null;
        return new Span<TimeVal>(start, end, new TimeVal(h, core.m, known), cue);
    }

    public Span<TimeVal> findTime(boolean allowBare) {
        return findTime(allowBare, true);
    }

    public Span<TimeVal> findTime(boolean allowBare, boolean allowLamed) {
        for (int i = 0; i < n; i++) {
            Span<TimeVal> t = timeAt(i, allowBare, allowLamed);
            if (t != null) return t;
        }
        return null;
    }

    // ---------------------------------------------------------------- משכי זמן

    private static final Map<String, Integer> UNIT_SECONDS = new HashMap<String, Integer>();

    static {
        Object[] u = {"דקות", 60, "דקה", 60, "דק", 60, "דק'", 60, "שניות", 1, "שנייה", 1, "שניה", 1,
                "שעות", 3600, "שעה", 3600, "ימים", 86400, "יום", 86400};
        for (int i = 0; i < u.length; i += 2) UNIT_SECONDS.put((String) u[i], (Integer) u[i + 1]);
    }

    private static final Set<String> DUR_PREFIX = set("", "ל", "כ", "ו", "של", "לכ");
    private static final Set<String> SPECIAL_DUR = set("רבע", "חצי", "שלושת", "שלושה", "שעתיים", "דקותיים", "יומיים");
    private static final Set<String> PLURAL_UNITS = set("דקות", "שניות", "שעות", "ימים", "דק", "דק'");
    private static final HebrewNumbers.Pred DUR_WORD = new HebrewNumbers.Pred() {
        @Override
        public boolean ok(String s) {
            return SPECIAL_DUR.contains(s) || UNIT_SECONDS.containsKey(s);
        }
    };

    private Integer unitAt(int i) {
        String x = word(i);
        return x == null ? null : UNIT_SECONDS.get(x);
    }

    /** משך בשניות שמתחיל במילה i: "עשר דקות", "רבע שעה", "שעה וחצי", "שלוש דקות ו-20 שניות". */
    public Span<Integer> durationAt(int i) {
        if (!free(i)) return null;
        String w0 = word(i);
        if (w0 == null) return null;
        int secs, unit, end;
        String[] sp = HebrewNumbers.splitPrefix(w0, DUR_WORD);
        if (sp != null && DUR_PREFIX.contains(sp[0])) {
            String stem = sp[1];
            if (stem.equals("רבע") && eq(word(i + 1), "שעה")) {
                secs = 900;
                unit = 60;
                end = i + 2;
            } else if (stem.equals("חצי") && eq(word(i + 1), "שעה")) {
                secs = 1800;
                unit = 60;
                end = i + 2;
            } else if (stem.equals("חצי") && eq(word(i + 1), "דקה")) {
                secs = 30;
                unit = 1;
                end = i + 2;
            } else if ((stem.equals("שלושת") || stem.equals("שלושה")) && eq(word(i + 1), "רבעי") && eq(word(i + 2), "שעה")) {
                secs = 2700;
                unit = 60;
                end = i + 3;
            } else if (stem.equals("שעתיים")) {
                secs = 7200;
                unit = 3600;
                end = i + 1;
            } else if (stem.equals("דקותיים")) {
                secs = 120;
                unit = 60;
                end = i + 1;
            } else if (stem.equals("יומיים")) {
                secs = 172800;
                unit = 86400;
                end = i + 1;
            } else if (UNIT_SECONDS.containsKey(stem) && !PLURAL_UNITS.contains(stem)) {
                // "שעה" לבד, אבל לא רמז השעה "בשעה שבע" או "מה השעה"
                if (stem.equals("שעה") && num(i + 1) != null && sp[0].length() > 0) return null;
                if (stem.equals("יום")) return null;
                secs = UNIT_SECONDS.get(stem);
                unit = secs;
                end = i + 1;
            } else {
                return null;
            }
        } else {
            HebrewNumbers.Num x = num(i);
            if (x == null) return null;
            if (!DUR_PREFIX.contains(x.prefix) || x.suffix.length() > 0) return null;
            int e = x.end;
            boolean half = false;
            if (eq(word(e), "וחצי") && unitAt(e + 1) != null) {
                half = true;
                e++;
            }
            Integer u = unitAt(e);
            if (u == null) return null;
            unit = u;
            secs = x.value * u + (half ? u / 2 : 0);
            end = e + 1;
        }
        // תוספות: וחצי, ורבע, ו-20 שניות, ועשרים (דקות)
        String nx = word(end);
        if (eq(nx, "וחצי")) {
            secs += unit / 2;
            end++;
        } else if (eq(nx, "ורבע") && unit >= 60) {
            secs += unit / 4;
            end++;
        } else {
            HebrewNumbers.Num add = num(end);
            if (add != null && add.prefix.equals("ו") && add.suffix.length() == 0) {
                Integer u2 = unitAt(add.end);
                if (u2 != null && u2 < unit) {
                    secs += add.value * u2;
                    end = add.end + 1;
                } else if (u2 == null && unit >= 60 && add.value >= 1 && add.value <= 59) {
                    secs += add.value * (unit / 60);
                    end = add.end;
                }
            }
        }
        return new Span<Integer>(i, end, secs);
    }

    public Span<Integer> findDuration() {
        for (int i = 0; i < n; i++) {
            Span<Integer> d = durationAt(i);
            if (d != null) return d;
        }
        return null;
    }

    private static final Set<String> RELATIVE = set("בעוד", "עוד", "לעוד", "תוך", "בתוך", "אחרי");

    /** "בעוד עשר דקות", "עוד שעה", "לעוד רבע שעה", "תוך חצי שעה", "אחרי רבע שעה" -> שניות מעכשיו. */
    public Span<Integer> findRelative() {
        for (int i = 0; i < n; i++) {
            if (!free(i)) continue;
            String wi = w.get(i);
            if (RELATIVE.contains(wi)) {
                Span<Integer> d = durationAt(i + 1);
                if (d != null) return new Span<Integer>(i, d.end, d.value, wi);
            }
            // "כעבור עשר דקות"
            if (wi.equals("כעבור")) {
                Span<Integer> d = durationAt(i + 1);
                if (d != null) return new Span<Integer>(i, d.end, d.value, wi);
            }
        }
        return null;
    }

    // ---------------------------------------------------------------- תאריכים

    private static final Map<String, String> WEEKDAYS = new HashMap<String, String>();
    private static final Map<String, String> WEEKDAY_LETTERS = new HashMap<String, String>();
    private static final Map<String, Integer> MONTHS = new HashMap<String, Integer>();

    static {
        String[] wd = {"ראשון", "sun", "שני", "mon", "שלישי", "tue", "רביעי", "wed", "חמישי", "thu", "שישי", "fri", "שבת", "sat"};
        for (int i = 0; i < wd.length; i += 2) WEEKDAYS.put(wd[i], wd[i + 1]);
        String[] wl = {"א'", "sun", "ב'", "mon", "ג'", "tue", "ד'", "wed", "ה'", "thu", "ו'", "fri",
                "א", "sun", "ב", "mon", "ג", "tue", "ד", "wed", "ה", "thu", "ו", "fri"};
        for (int i = 0; i < wl.length; i += 2) WEEKDAY_LETTERS.put(wl[i], wl[i + 1]);
        String[] mo = {"ינואר", "פברואר", "מרץ", "מרס", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר"};
        int[] mv = {1, 2, 3, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12};
        for (int i = 0; i < mo.length; i++) MONTHS.put(mo[i], mv[i]);
    }

    private static final Pattern DATE_RE = Pattern.compile("^(ב|ל|מ|עד)?-?(\\d{1,2})[/.](\\d{1,2})(?:[/.](\\d{2,4}))?$");
    private static final Set<String> DAY_PREFIX = set("", "ב", "ל", "מ", "וב", "ול", "עד", "של");
    private static final Set<String> DATE_WORDS = set(
            "היום", "הלילה", "הערב", "הבוקר", "מחר", "מחרתיים", "יום", "שבת", "שבתות", "מוצאי", "מוצ\"ש", "מוצש", "מוצאש",
            "ערב", "ליל", "סוף", "סופ\"ש", "סופש", "ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי");
    private static final HebrewNumbers.Pred DATE_WORD = new HebrewNumbers.Pred() {
        @Override
        public boolean ok(String s) {
            return DATE_WORDS.contains(s);
        }
    };
    private static final HebrewNumbers.Pred MONTH_WORD = new HebrewNumbers.Pred() {
        @Override
        public boolean ok(String s) {
            return MONTHS.containsKey(s);
        }
    };
    private static final Set<String> NEXT_WORDS = set("הבא", "הבאה", "הקרוב", "הקרובה", "הזה", "הזאת");
    private static final Set<String> MONDAY_OK = set("הבא", "הקרוב", "בבוקר", "בערב", "בצהריים", "בלילה");
    private static final Set<String> WEEK_WORDS = set("השבוע", "שבוע");

    private static String iso(Day ref, int d, int m, Integer y) {
        Day date = Day.of(y != null ? (y < 100 ? 2000 + y : y) : ref.year, m, d);
        if (date == null) return null;
        if (y == null && date.isBefore(ref)) date = date.plusYears(1);
        return date.toString();
    }

    /** {קוד, סוף} או null. */
    private String[] weekdayAfterYom(int i) {
        String a = word(i);
        if (a == null) return null;
        String c = WEEKDAYS.get(a);
        if (c != null) return new String[]{c, String.valueOf(i + 1)};
        c = WEEKDAY_LETTERS.get(a);
        if (c != null) return new String[]{c, String.valueOf(i + 1)};
        return null;
    }

    /** תאריך שמתחיל במילה i -> today | tomorrow | day_after | sun..sat | weekend | YYYY-MM-DD. */
    public Span<String> dateAt(int i, Day ref) {
        if (!free(i)) return null;
        String wi = word(i);
        if (wi == null) return null;
        String[] sp = HebrewNumbers.splitPrefix(wi, DATE_WORD);
        if (sp != null && DAY_PREFIX.contains(sp[0])) {
            String s = sp[1];
            int end = i + 1;
            String v;
            if (s.equals("היום") || s.equals("הלילה") || s.equals("הערב") || s.equals("הבוקר")) {
                v = "today";
            } else if (s.equals("מחר")) {
                v = "tomorrow";
            } else if (s.equals("מחרתיים")) {
                v = "day_after";
            } else if (s.equals("יום")) {
                String[] wd = weekdayAfterYom(i + 1);
                if (wd == null) return null;
                end = Integer.parseInt(wd[1]);
                v = wd[0];
            } else if (s.equals("שבת") || s.equals("שבתות")) {
                if (eq(word(i + 1), "שלום")) return null;
                v = "sat";
            } else if (s.equals("מוצאי") || s.equals("מוצ\"ש") || s.equals("מוצש") || s.equals("מוצאש")) {
                if (s.equals("מוצאי")) {
                    if (!eq(word(i + 1), "שבת")) return null;
                    end = i + 2;
                }
                v = "sat";
            } else if (s.equals("ערב") || s.equals("ליל")) {
                if (!eq(word(i + 1), "שבת")) return null;
                end = i + 2;
                v = "fri";
            } else if (s.equals("סוף")) {
                if (!WEEK_WORDS.contains(word(i + 1))) return null;
                end = i + 2;
                v = "weekend";
            } else if (s.equals("סופ\"ש") || s.equals("סופש")) {
                v = "weekend";
            } else if (s.equals("ראשון")) {
                if (sp[0].length() == 0 || eq(word(i + 1), "לציון")) return null;
                v = "sun";
            } else if (s.equals("שני")) {
                // "בשני" הוא יום שני רק כשלא בא אחריו משהו שדומה למספר
                if (!sp[0].equals("ב")) return null;
                String nx = word(i + 1);
                if (nx != null && !MONDAY_OK.contains(nx) && periodAt(i + 1) == null && timeAt(i + 1, false) == null) return null;
                v = "mon";
            } else {
                String d = WEEKDAYS.get(s);
                if (d == null) return null;
                if (sp[0].length() == 0) return null;
                v = d;
            }
            if (NEXT_WORDS.contains(word(end))) end++;
            return new Span<String>(i, end, v);
        }
        Matcher m = DATE_RE.matcher(wi);
        if (m.matches()) {
            int d = Integer.parseInt(m.group(2));
            int mo = Integer.parseInt(m.group(3));
            String yg = m.group(4);
            Integer y = yg != null && yg.length() > 0 ? Integer.valueOf(yg) : null;
            if (mo >= 1 && mo <= 12 && d >= 1 && d <= 31) {
                String iso = iso(ref, d, mo, y);
                if (iso != null) return new Span<String>(i, i + 1, iso);
            }
        }
        // "ב-25 בדצמבר", "בעשרים וחמישה בדצמבר", "ב-1 לינואר"
        HebrewNumbers.Num x = num(i);
        if (x != null && x.value >= 1 && x.value <= 31 && x.suffix.length() == 0 && DAY_PREFIX.contains(x.prefix)) {
            String mw = word(x.end);
            String[] mm = mw == null ? null : HebrewNumbers.splitPrefix(mw, MONTH_WORD);
            if (mm != null && (mm[0].equals("ב") || mm[0].equals("ל"))) {
                String iso = iso(ref, x.value, MONTHS.get(mm[1]), null);
                if (iso != null) return new Span<String>(i, x.end + 1, iso);
            }
        }
        return null;
    }

    public Span<String> findDate(Day ref) {
        return findDate(ref, true);
    }

    public Span<String> findDate(Day ref, boolean allowLamed) {
        for (int i = 0; i < n; i++) {
            Span<String> d = dateAt(i, ref);
            if (d == null) continue;
            String wi = w.get(i);
            if (allowLamed || !(wi.startsWith("ל") && !wi.equals("למחר") && !wi.equals("למחרתיים"))) return d;
        }
        return null;
    }
}
