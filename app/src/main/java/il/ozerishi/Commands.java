package il.ozerishi;

import android.content.Context;
import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

import il.ozerishi.zim.HebText;

/**
 * "פקודות שלי": שם שהמשתמש בחר -> אפליקציה, קיצור דרך, מסך באפליקציה, מאקרו של מאקרו דרואיד, או בקשה לעוזר.
 * נשמר בהעדפות הפרטיות ולא בתיקייה Ozer: Intent של קיצור דרך לא צריך להיות בקובץ שכל אפליקציה יכולה לשנות.
 * שורה לכל פקודה: id \t סוג \t דגלים \t שמות (מופרדים ב-|) \t תווית \t יעד. התווים \t \n | \ מוברחים.
 * ההתאמה לא תלויה בניקוד, בגרשיים ובאותיות סופיות (HebText.fold), ונעשית לפי מילים שלמות.
 */
final class Commands {
    private Commands() { }

    static final int APP = 0, SHORTCUT = 1, ACTIVITY = 2, MACRO = 3, REQUEST = 4;
    static final String[] TYPE_NAMES = {"אפליקציה", "קיצור דרך", "מסך באפליקציה", "מאקרו של מאקרו דרואיד", "בקשה לעוזר"};

    /** המילים שאחרי השם נשלחות הלאה: למאקרו בפרמטר text, ולבקשה - מצורפות בסופה. */
    static final int REST = 1;
    /** מאקרו שעונה: מחכים לתשובה, ואם לא הגיעה - אומרים. */
    static final int REPLY = 2;

    static final int MAX_COMMANDS = 100, MAX_NAMES = 10;

    static final class Cmd {
        long id;
        int type;
        final List<String> names = new ArrayList<>();
        /** APP/ACTIVITY: "חבילה/מחלקה"; SHORTCUT: Intent.toUri; MACRO: שם המאקרו; REQUEST: טקסט הבקשה. */
        String target = "";
        /** שם להצגה: של האפליקציה, הקיצור, המסך, המאקרו או הבקשה. */
        String label = "";
        int flags;

        boolean rest() { return (flags & REST) != 0; }

        boolean reply() { return (flags & REPLY) != 0; }

        /** השם הראשון, או התווית כשאין עדיין שם. */
        String name() { return names.isEmpty() ? label : names.get(0); }

        /** "האפליקציה וואטסאפ", "המאקרו "אור"". */
        String what() {
            switch (type) {
                case APP: return "האפליקציה " + label;
                case SHORTCUT: return "קיצור הדרך \"" + label + "\"";
                case ACTIVITY: return "המסך \"" + label + "\"";
                case MACRO: return "המאקרו \"" + label + "\"";
                default: return "הבקשה \"" + label + "\"";
            }
        }

        /** מה העוזר יעשה כשיגידו את השם. */
        String action() {
            switch (type) {
                case MACRO: return "אפעיל במאקרו דרואיד את המאקרו \"" + label + "\"";
                case REQUEST: return "אבצע את הבקשה \"" + label + "\"";
                case SHORTCUT: return "אפעיל את קיצור הדרך \"" + label + "\"";
                default: return "אפתח את " + what();
            }
        }
    }

    /** פקודה שזוהתה בבקשה. rest = המילים שאחרי השם (רק בפקודה עם REST), או "". */
    static final class Match {
        final Cmd cmd;
        final String rest;
        final String name;

        Match(Cmd c, String name, String rest) {
            cmd = c;
            this.name = name;
            this.rest = rest;
        }
    }

    // ---------- שמירה ----------

    static List<Cmd> parse(String s) {
        List<Cmd> out = new ArrayList<>();
        if (s == null) return out;
        for (String line : s.split("\n")) {
            String[] f = line.split("\t", -1);
            if (f.length < 6) continue;
            try {
                Cmd c = new Cmd();
                c.id = Long.parseLong(f[0].trim());
                c.type = Integer.parseInt(f[1].trim());
                c.flags = Integer.parseInt(f[2].trim());
                if (f[3].length() > 0) {
                    for (String n : f[3].split("\\|", -1)) {
                        String u = unesc(n).trim();
                        if (u.length() > 0) c.names.add(u);
                    }
                }
                c.label = unesc(f[4]);
                c.target = unesc(f[5]);
                if (c.type < APP || c.type > REQUEST || c.target.length() == 0) continue;
                out.add(c);
            } catch (NumberFormatException ignored) {
            }
        }
        return out;
    }

    static String format(List<Cmd> l) {
        StringBuilder sb = new StringBuilder();
        for (Cmd c : l) {
            sb.append(c.id).append('\t').append(c.type).append('\t').append(c.flags).append('\t');
            for (int i = 0; i < c.names.size(); i++) {
                if (i > 0) sb.append('|');
                sb.append(esc(c.names.get(i)));
            }
            sb.append('\t').append(esc(c.label)).append('\t').append(esc(c.target)).append('\n');
        }
        return sb.toString();
    }

    static String esc(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            switch (ch) {
                case '\\': sb.append("\\\\"); break;
                case '\t': sb.append("\\t"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '|': sb.append("\\p"); break;
                default: sb.append(ch);
            }
        }
        return sb.toString();
    }

    static String unesc(String s) {
        if (s.indexOf('\\') < 0) return s;
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\\' && i + 1 < s.length()) {
                char n = s.charAt(++i);
                sb.append(n == 't' ? '\t' : n == 'n' ? '\n' : n == 'r' ? '\r' : n == 'p' ? '|' : n);
            } else {
                sb.append(ch);
            }
        }
        return sb.toString();
    }

    static List<Cmd> load(Context c) {
        return parse(Prefs.commands(c));
    }

    static void save(Context c, List<Cmd> l) {
        Prefs.setCommands(c, format(l));
    }

    static Cmd byId(List<Cmd> l, long id) {
        for (Cmd c : l) if (c.id == id) return c;
        return null;
    }

    /** הפקודה שנוספה אחרונה, או null. */
    static Cmd newest(List<Cmd> l) {
        Cmd best = null;
        for (Cmd c : l) if (best == null || c.id > best.id) best = c;
        return best;
    }

    /** מוסיף פקודה חדשה (מקבלת id). מחזיר null אם הגענו למקסימום. */
    static synchronized Cmd add(Context ctx, Cmd c) {
        List<Cmd> l = load(ctx);
        if (l.size() >= MAX_COMMANDS) return null;
        long id = System.currentTimeMillis();
        for (Cmd x : l) if (x.id >= id) id = x.id + 1;
        c.id = id;
        l.add(c);
        save(ctx, l);
        return c;
    }

    /** מחליף את הפקודה עם אותו id (שינוי שמות או דגלים). */
    static synchronized void put(Context ctx, Cmd c) {
        List<Cmd> l = load(ctx);
        for (int i = 0; i < l.size(); i++) {
            if (l.get(i).id == c.id) {
                l.set(i, c);
                save(ctx, l);
                return;
            }
        }
    }

    static synchronized void remove(Context ctx, long id) {
        List<Cmd> l = load(ctx);
        for (int i = l.size() - 1; i >= 0; i--) if (l.get(i).id == id) l.remove(i);
        save(ctx, l);
    }

    /** מוסיף שם לפקודה. מחזיר את הפקודה המעודכנת, או null אם היא כבר לא קיימת. */
    static synchronized Cmd addName(Context ctx, long id, String name) {
        List<Cmd> l = load(ctx);
        Cmd c = byId(l, id);
        if (c == null) return null;
        c.names.add(clean(name));
        while (c.names.size() > MAX_NAMES) c.names.remove(0);
        save(ctx, l);
        return c;
    }

    /** מוחק שם מהפקודה שיש לה אותו (לפי ההשוואה המקופלת). מחזיר את הפקודה, או null אם אין שם כזה. */
    static synchronized Cmd removeName(Context ctx, String name) {
        List<Cmd> l = load(ctx);
        String k = key(name);
        for (Cmd c : l) {
            for (int i = 0; i < c.names.size(); i++) {
                if (key(c.names.get(i)).equals(k)) {
                    c.names.remove(i);
                    save(ctx, l);
                    return c;
                }
            }
        }
        return null;
    }

    static String clean(String s) {
        return s == null ? "" : s.replace('\t', ' ').replace('\n', ' ').replace('|', ' ').replaceAll("\\s+", " ").trim();
    }

    // ---------- השוואת שמות ----------

    /** מילה מקופלת: בלי ניקוד וגרשיים, אותיות סופיות כרגילות, אותיות קטנות. */
    /**
     * מהודרים פעם אחת: replaceAll/split עם מחרוזת מהדרים ביטוי בכל קריאה, ובטלפון חלש זה מה שהפך את בניית
     * אינדקס השירים (343 שירים) ל-100 שניות של עבודה (מהיומן, 17.12.2026).
     */
    private static final java.util.regex.Pattern NON_WORD = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}]");
    private static final java.util.regex.Pattern SPLIT = java.util.regex.Pattern.compile("[^\\p{L}\\p{M}\\p{N}'\"׳״]+");

    static String key1(String w) {
        String f = HebText.fold(w);
        // רוב המילים כבר נקיות - בלי ביטוי בכלל
        boolean clean = true;
        for (int i = 0; i < f.length() && clean; i++) clean = Character.isLetterOrDigit(f.charAt(i));
        return clean ? f : NON_WORD.matcher(f).replaceAll("");
    }

    /** המילים של הטקסט, כפי שנכתבו (בלי סימנים). */
    static List<String> tokens(String s) {
        List<String> out = new ArrayList<>();
        if (s == null) return out;
        for (String w : SPLIT.split(s)) {
            if (key1(w).length() > 0) out.add(w);
        }
        return out;
    }

    /** הצורה המקופלת של כל הטקסט - להשוואת שמות. */
    static String key(String s) {
        StringBuilder sb = new StringBuilder();
        for (String w : tokens(s)) {
            if (sb.length() > 0) sb.append(' ');
            sb.append(key1(w));
        }
        return sb.toString();
    }

    private static List<String> keys(List<String> words) {
        List<String> out = new ArrayList<>(words.size());
        for (String w : words) out.add(key1(w));
        return out;
    }

    /** פעלים שאפשר לומר לפני השם ("הפעל X", "תפתח את X"). לא "הדלק"/"כבה" - כדי ש"כבה X" לא יפעיל את X. */
    private static final String[] VERBS = {
            "הפעל", "תפעיל", "הפעילי", "תפעילי", "פתח", "תפתח", "פתחי", "תפתחי", "הרץ", "תריץ", "הריצי", "תריצי",
            "בצע", "תבצע", "בצעי", "תבצעי", "עשה", "תעשה", "עשי", "תעשי", "כנס", "תכנס", "תיכנס", "היכנס", "הכנס"};
    /** פעלים שאחריהם אפשר "ל" צמודה ("כנס לבנק"). */
    private static final String[] ENTER = {"כנס", "תכנס", "תיכנס", "היכנס", "הכנס"};

    private static boolean in(String[] list, String k) {
        for (String v : list) if (key1(v).equals(k)) return true;
        return false;
    }

    /**
     * כמה מילים בתחילת הבקשה הן פועל ומילות קישור: "תפעיל לי את הפקודה ..." = 4. 0 = אין פועל.
     * enter[0] = הפועל הוא "כנס" (אז מותרת ל' צמודה לשם).
     */
    static int verbEnd(List<String> kw, boolean[] enter) {
        if (kw.isEmpty() || !in(VERBS, kw.get(0))) return 0;
        enter[0] = in(ENTER, kw.get(0));
        int i = 1;
        if (i < kw.size() && kw.get(i).equals(key1("לי"))) i++;
        if (i < kw.size() && kw.get(i).equals(key1("את"))) i++;
        if (i < kw.size() && kw.get(i).matches(key1("הפקודה") + "|" + key1("פקודה") + "|" + key1("המאקרו") + "|"
                + key1("מאקרו") + "|" + key1("הקיצור") + "|" + key1("קיצור"))) {
            i++;
        }
        return i < kw.size() ? i : 0;
    }

    /** האם השם (מילים מקופלות) מופיע במילים kw החל מ-s. מחזיר את האינדקס שאחריו, או -1. fuzzy = שגיאה של אות אחת במילה אחת. */
    static int matchAt(List<String> kw, int s, List<String> name, boolean afterVerb, boolean enter, boolean fuzzy) {
        if (s + name.size() > kw.size()) return -1;
        int errors = 0;
        for (int i = 0; i < name.size(); i++) {
            String k = kw.get(s + i), n = name.get(i);
            if (k.equals(n)) continue;
            if (i == 0 && afterVerb && (k.equals(key1("ה") + n) || enter && k.equals(key1("ל") + n))) continue;
            // נשמע אותו דבר (ט/ת, כ/ח/ק, א/ע/ה, ס/ש, ב/ו, ו/י חסרות) - לא נחשב שגיאה
            if (fuzzy && n.length() >= 3 && k.length() >= 3 && HebSound.same(k, n)) continue;
            if (fuzzy && errors == 0 && n.length() >= 3 && k.length() >= 3 && (within1(k, n) || HebSound.near(k, n))) {
                errors++;
                continue;
            }
            return -1;
        }
        return s + name.size();
    }

    /** מרחק עריכה של לכל היותר 1 (החלפה, הוספה או מחיקה של אות). */
    static boolean within1(String a, String b) {
        if (a.equals(b)) return true;
        int la = a.length(), lb = b.length();
        if (Math.abs(la - lb) > 1) return false;
        int i = 0;
        while (i < la && i < lb && a.charAt(i) == b.charAt(i)) i++;
        if (la == lb) return a.substring(i + 1).equals(b.substring(i + 1));
        if (la > lb) return a.substring(i + 1).equals(b.substring(i));
        return a.substring(i).equals(b.substring(i + 1));
    }

    /**
     * הפקודה שהשם שלה נאמר בבקשה: השם לבד, או אחרי פועל ("הפעל X", "תפתח את הX").
     * בפקודה עם REST מותרות מילים אחרי השם. השם הארוך גובר. fuzzy = גם שגיאה של אות אחת (רק לבקשה שלמה,
     * ורק לשם של 4 אותיות ומעלה) - בודקים אותו רק בסוף, כשאף כלל אחר לא הבין את הבקשה.
     */
    static Match find(List<Cmd> all, String text, boolean fuzzy) {
        List<String> words = tokens(text);
        if (words.isEmpty()) return null;
        List<String> kw = keys(words);
        boolean[] enter = {false};
        int verb = verbEnd(kw, enter);
        Match best = null;
        int bestScore = -1;
        for (Cmd c : all) {
            for (String n : c.names) {
                List<String> nk = keys(tokens(n));
                if (nk.isEmpty()) continue;
                if (fuzzy && key(n).replace(" ", "").length() < 4) continue;
                for (int pass = 0; pass < 2; pass++) {
                    int s = pass == 0 ? 0 : verb;
                    if (pass == 1 && verb == 0) break;
                    int end = matchAt(kw, s, nk, pass == 1, enter[0], fuzzy);
                    if (end < 0) continue;
                    boolean whole = end == kw.size();
                    if (!whole && (fuzzy || !c.rest())) continue;
                    int score = nk.size() * 4 + (whole ? 2 : 0) + (pass == 0 ? 1 : 0);
                    if (score > bestScore) {
                        bestScore = score;
                        StringBuilder rest = new StringBuilder();
                        for (int i = end; i < words.size(); i++) {
                            if (rest.length() > 0) rest.append(' ');
                            rest.append(words.get(i));
                        }
                        best = new Match(c, n, rest.toString());
                    }
                }
            }
        }
        return best;
    }

    /** כל השמות של כל הפקודות (להצעות ב"לא הבנתי"). */
    static List<String> allNames(List<Cmd> all) {
        List<String> out = new ArrayList<>();
        for (Cmd c : all) out.addAll(c.names);
        return out;
    }

    /** פקודה לפי שם או תווית ("הוסף שם לפקודה וואטסאפ"), או null. */
    static Cmd byName(List<Cmd> all, String name) {
        String k = key(name);
        if (k.length() == 0) return null;
        for (Cmd c : all) for (String n : c.names) if (key(n).equals(k)) return c;
        for (Cmd c : all) if (key(c.label).equals(k)) return c;
        // "לוואטסאפ", "הרדיו" - אות שימוש צמודה
        for (Cmd c : all) {
            for (String n : c.names) {
                String nk = key(n);
                if (k.equals(key1("ה") + nk) || k.equals(key1("ל") + nk)) return c;
            }
        }
        return null;
    }

    /** שמות שתפוסים בעוזר עצמו (אישורים, עזרה, המשך, חירום...). */
    private static final String[] RESERVED = {
            "כן", "לא", "אישור", "ביטול", "בטל", "תבטל", "עזוב", "בטח", "נכון", "אוקיי", "אוקי",
            "עזרה", "המשך", "תמשיך", "עוד", "הלאה", "ועוד", "חירום", "הצילו", "מצב חירום",
            "עצור", "תעצור", "סיים", "סיימתי", "זהו", "מה השעה", "חזור על זה", "תחזור על זה",
            "פקודות", "הפקודות שלי", "פקודה חדשה", "רשימה", "רשימה חדשה", "רשימת קניות", "הכתבה"};

    static boolean reserved(String name) {
        String k = key(name);
        for (String r : RESERVED) if (key(r).equals(k)) return true;
        return emergency(name);
    }

    /** ביטוי חירום ("עזרה דחופה", "שיחת חירום"...): לעולם לא שם, גם לא במצב מתן שם. */
    static boolean emergency(String s) {
        String k = " " + key(s) + " ";
        return k.contains(key("חירום")) || k.contains(key("דחוף")) || k.contains(" " + key("הצילו") + " ")
                || k.contains(" " + key("עזרה מהר") + " ");
    }

    /** הבקשה לעוזר שפותחת מצב מתן שם לפקודה: לפי שם קיים, "החדשה" אם היא האחרונה, אחרת לפי התווית. */
    static String nameRequest(List<Cmd> all, Cmd c) {
        if (!c.names.isEmpty()) return "הוסף שם לפקודה " + c.names.get(0);
        Cmd n = newest(all);
        return n != null && n.id == c.id ? "תן שם לפקודה החדשה" : "הוסף שם לפקודה " + c.label;
    }

    /** בעיה בשם חדש (הודעה למשתמש), או null אם אפשר להשתמש בו. self = הפקודה שמקבלת את השם (או null לפקודה חדשה). */
    static String nameProblem(List<Cmd> all, Cmd self, String name) {
        String k = key(name);
        if (k.replace(" ", "").length() < 2) return "השם קצר מדי.";
        if (name.trim().length() > 40 || k.split(" ").length > 6) return "השם ארוך מדי. עדיף שם של מילה או שתיים.";
        if (reserved(name)) return "\"" + name.trim() + "\" היא מילה שהעוזר כבר משתמש בה. כדאי לבחור שם אחר.";
        for (Cmd c : all) {
            for (String n : c.names) {
                if (!key(n).equals(k)) continue;
                if (self != null && c.id == self.id) return "כבר יש לפקודה הזו את השם הזה.";
                return "כבר יש פקודה בשם הזה (" + c.what() + ").";
            }
        }
        return null;
    }

    // ---------- הפעלה ----------

    /** "חבילה/מחלקה" -> שתי מחרוזות, או null. */
    static String[] component(String target) {
        int slash = target.indexOf('/');
        if (slash <= 0 || slash == target.length() - 1) return null;
        return new String[]{target.substring(0, slash), target.substring(slash + 1)};
    }

    /**
     * Intent מקיצור דרך שאפליקציה אחרת החזירה: בלי selector, בלי ClipData ובלי הרשאות URI,
     * כדי שלא יעביר הלאה גישה לקבצים של העוזר. null אם הוא מכוון לעוזר עצמו.
     */
    static Intent clean(Context ctx, Intent i) {
        if (i == null) return null;
        String own = ctx.getPackageName();
        if (own.equals(i.getPackage()) || i.getComponent() != null && own.equals(i.getComponent().getPackageName())) return null;
        i.setSelector(null);
        i.setClipData(null);
        i.setFlags(i.getFlags() & ~(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION | Intent.FLAG_GRANT_PREFIX_URI_PERMISSION));
        return i;
    }
}
