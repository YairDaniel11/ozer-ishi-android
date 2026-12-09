package il.ozerishi;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "תיקוני שמיעה": מילים שמודל ההכתבה שומע לא נכון שוב ושוב ("מרחק" במקום "מחק").
 * כל זוג = מה העוזר שומע -> מה התכוונו. מוחלף רק במילה שלמה / בביטוי שלם, ורק בדיבור (Core.onFinal) - לא בהקלדה.
 * נשמר בהעדפות הפרטיות: שורה לכל זוג "שומע \t מתכוון". לשיתוף - קובץ טקסט "שומע => מתכוון".
 */
final class HearingFixes {
    private HearingFixes() { }

    static final int MAX = 300, MAX_WORDS = 6;
    /** שם קובץ הייצוא/הייבוא בתיקיית העבודה (Ozer). */
    static final String FILE = "hearing-fixes.txt";
    static final String ARROW = "=>";
    static final String HEADER = "# תיקוני שמיעה לעוזר אישי. בכל שורה: מה העוזר שומע => מה התכוונתי";

    static final class Fix {
        final String heard;
        final String meant;

        Fix(String heard, String meant) {
            this.heard = clean(heard);
            this.meant = clean(meant);
        }
    }

    /** בלי טאבים ושורות, רווח אחד בין מילים, ובלי מירכאות מסביב. */
    static String clean(String s) {
        if (s == null) return "";
        String t = s.replace('\t', ' ').replace('\r', ' ').replace('\n', ' ').replaceAll("\\s+", " ").trim();
        t = t.replaceAll("^[\"״]+|[\"״]+$", "").trim();
        return t;
    }

    /** מפתח להשוואה: אותיות קטנות (לטינית), רווח אחד. */
    static String key(String s) {
        return clean(s).toLowerCase(Locale.ROOT);
    }

    private static int words(String s) {
        String c = clean(s);
        return c.length() == 0 ? 0 : c.split(" ").length;
    }

    // ---------- שמירה ----------

    static List<Fix> parse(String s) {
        List<Fix> out = new ArrayList<>();
        if (s == null) return out;
        for (String line : s.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 2) continue;
            Fix x = new Fix(f[0], f[1]);
            if (x.heard.length() > 0 && x.meant.length() > 0) out.add(x);
        }
        return out;
    }

    static String format(List<Fix> l) {
        StringBuilder sb = new StringBuilder();
        for (Fix x : l) sb.append(x.heard).append('\t').append(x.meant).append('\n');
        return sb.toString();
    }

    // ---------- ייצוא וייבוא (קובץ טקסט לשיתוף) ----------

    static String exportText(List<Fix> l) {
        StringBuilder sb = new StringBuilder(HEADER).append('\n');
        for (Fix x : l) sb.append(x.heard).append(' ').append(ARROW).append(' ').append(x.meant).append('\n');
        return sb.toString();
    }

    /** שורות "שומע => מתכוון" (או עם טאב ביניהם). שורות ריקות ושורות שמתחילות ב-# - מדלגים. */
    static List<Fix> parseExport(String s) {
        List<Fix> out = new ArrayList<>();
        if (s == null) return out;
        if (s.length() > 0 && s.charAt(0) == '﻿') s = s.substring(1);
        for (String line : s.split("\n")) {
            String t = line.trim();
            if (t.length() == 0 || t.startsWith("#")) continue;
            int i = t.indexOf(ARROW);
            int len = ARROW.length();
            if (i < 0) {
                i = t.indexOf('\t');
                len = 1;
            }
            if (i <= 0) continue;
            Fix x = new Fix(t.substring(0, i), t.substring(i + len));
            if (problem(new ArrayList<Fix>(), -1, x.heard, x.meant) == null) out.add(x);
        }
        return out;
    }

    /** בעיה בזוג (הודעה למשתמש), או null. self = האינדקס שנערך (או -1 לחדש). */
    static String problem(List<Fix> all, int self, String heard, String meant) {
        String h = key(heard), m = key(meant);
        if (h.length() == 0) return "צריך לכתוב מה העוזר שומע.";
        if (m.length() == 0) return "צריך לכתוב מה התכוונת.";
        if (h.equals(m)) return "המילים זהות - אין מה לתקן.";
        if (words(heard) > MAX_WORDS || words(meant) > MAX_WORDS) return "עד " + MAX_WORDS + " מילים בכל צד.";
        for (int i = 0; i < all.size(); i++) {
            if (i == self) continue;
            Fix x = all.get(i);
            if (key(x.heard).equals(h)) return "כבר יש תיקון ל\"" + x.heard + "\" (" + x.meant + ").";
        }
        if (self < 0 && all.size() >= MAX) return "אפשר לשמור עד " + MAX + " תיקונים.";
        return null;
    }

    /** מוסיף ל-into את מה שאין בו עדיין (לפי מה ששומעים). מחזיר כמה נוספו. */
    static int merge(List<Fix> into, List<Fix> add) {
        int n = 0;
        for (Fix x : add) {
            if (problem(into, -1, x.heard, x.meant) == null) {
                into.add(x);
                n++;
            }
        }
        return n;
    }

    // ---------- החלפה ----------

    /** תו שהוא חלק ממילה: אות (גם עברית), ניקוד, ספרה, גרש וגרשיים. Java \b לא מתאים לעברית. */
    private static final String WORD_CHAR = "[\\p{L}\\p{M}\\p{N}'\"׳״]";

    /** מחליף כל מילה/ביטוי שלם ששמעו לא נכון. פקודה להוספת תיקון ("תיקון שמיעה X זה Y") לא מתוקנת. */
    static String apply(List<Fix> all, String text) {
        if (text == null || all == null || all.isEmpty() || text.trim().length() == 0) return text;
        if (parseCommand(text) != null) return text;
        List<Fix> sorted = new ArrayList<>(all);
        // הביטוי הארוך קודם: "חמישים ושתיים" לפני "ושתיים"
        Collections.sort(sorted, new Comparator<Fix>() {
            @Override public int compare(Fix a, Fix b) { return b.heard.length() - a.heard.length(); }
        });
        Map<String, String> map = new HashMap<>();
        StringBuilder alt = new StringBuilder();
        for (Fix x : sorted) {
            String k = key(x.heard);
            if (k.length() == 0 || x.meant.length() == 0 || map.containsKey(k)) continue;
            map.put(k, x.meant);
            if (alt.length() > 0) alt.append('|');
            String[] ws = k.split(" ");
            for (int i = 0; i < ws.length; i++) {
                if (i > 0) alt.append("\\s+");
                alt.append(Pattern.quote(ws[i]));
            }
        }
        if (alt.length() == 0) return text;
        Pattern p = Pattern.compile("(?<!" + WORD_CHAR + ")(?:" + alt + ")(?!" + WORD_CHAR + ")",
                Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
        // החלפה במעבר אחד: מה שהוחלף לא מוחלף שוב (א->ב, ב->ג)
        Matcher m = p.matcher(text);
        StringBuffer sb = new StringBuffer();
        boolean any = false;
        while (m.find()) {
            String r = map.get(key(m.group()));
            if (r == null) r = m.group();
            m.appendReplacement(sb, Matcher.quoteReplacement(r));
            any = true;
        }
        if (!any) return text;
        m.appendTail(sb);
        return sb.toString();
    }

    // ---------- פקודה קולית ----------

    /** אחרי מה ששומעים: "זה", "התכוונתי ל...", "תכתוב". */
    private static final String MEANT = "(?:(?:אני )?(?:התכוונתי|מתכוון|מתכוונת) ?ל-?|הכוונה (?:היא )?ל-?"
            + "|(?:אז )?(?:זה|תכתוב|תכתבי|תרשום|תרשמי|תבין|תביני) )";
    /** "תיקון שמיעה: מרחק זה מחק", "הוסף תיקון שמיעה מרחק התכוונתי למחק". */
    private static final Pattern CMD_A = Pattern.compile(
            "^(?:הוסף |תוסיף |הוסיפי |תוסיפי )?(?:ה)?תיקון שמיעה(?: חדש)? (.+?) " + MEANT + "(.+)$");
    /** "כשאתה שומע מרחק התכוונתי למחק", "אם אתה שומע מרחק תכתוב מחק". */
    private static final Pattern CMD_B = Pattern.compile(
            "^(?:כש|כאשר |אם |ברגע ש)(?:אתה |את )?(?:שומע|שומעת|תשמע|תשמעי) (.+?) " + MEANT + "(.+)$");
    /** "תיקוני שמיעה", "מה תיקוני השמיעה שלי". */
    static final Pattern LIST = Pattern.compile(
            "^(?:מה |הצג |תציג |הקרא |תקריא |אילו |איזה )?(?:לי )?(?:את )?(?:ה)?תיקוני (?:ה)?שמיעה(?: שלי| שיש לי| שיש)?$");

    /** הזוג מתוך פקודה להוספת תיקון, או null אם זו לא פקודה כזו. */
    static Fix parseCommand(String s) {
        if (s == null) return null;
        String t = s.replaceAll("[?!,.:;]+(\\s|$)", " ").replaceAll("\\s+", " ").trim();
        Matcher m = CMD_A.matcher(t);
        if (!m.find()) {
            m = CMD_B.matcher(t);
            if (!m.find()) return null;
        }
        Fix f = new Fix(m.group(1), m.group(2));
        if (f.heard.length() == 0 || f.meant.length() == 0) return null;
        return f;
    }

    // ---------- עם Context ----------

    static List<Fix> load(Context c) {
        return parse(Prefs.hearingFixes(c));
    }

    static void save(Context c, List<Fix> l) {
        Prefs.setHearingFixes(c, format(l));
    }

    /** מוסיף זוג. מחזיר הודעת בעיה, או null אם נשמר. */
    static synchronized String add(Context c, String heard, String meant) {
        List<Fix> l = load(c);
        String err = problem(l, -1, heard, meant);
        if (err != null) return err;
        l.add(new Fix(heard, meant));
        save(c, l);
        return null;
    }

    /** מחליף את הזוג במקום index. מחזיר הודעת בעיה, או null אם נשמר. */
    static synchronized String set(Context c, int index, String heard, String meant) {
        List<Fix> l = load(c);
        if (index < 0 || index >= l.size()) return "התיקון כבר לא קיים.";
        String err = problem(l, index, heard, meant);
        if (err != null) return err;
        l.set(index, new Fix(heard, meant));
        save(c, l);
        return null;
    }

    static synchronized void remove(Context c, int index) {
        List<Fix> l = load(c);
        if (index < 0 || index >= l.size()) return;
        l.remove(index);
        save(c, l);
    }

    /** ייבוא מטקסט של קובץ: [כמה נוספו, כמה שורות תקינות היו בקובץ]. */
    static synchronized int[] importText(Context c, String text) {
        List<Fix> in = parseExport(text);
        List<Fix> l = load(c);
        int added = merge(l, in);
        if (added > 0) save(c, l);
        return new int[]{added, in.size()};
    }

    /** הטקסט אחרי התיקונים (לדיבור בלבד). */
    static String apply(Context c, String text) {
        return apply(load(c), text);
    }

    /** קובץ הייצוא בתיקיית העבודה. */
    static File file(Context c) {
        return new File(Files.dataDir(c), FILE);
    }
}
