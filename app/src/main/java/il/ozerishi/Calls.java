package il.ozerishi;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * שיחות טלפון, לפי המילים ולא לפי הסדר שלהן: "יוסי לוי לא ענה, תנסה שוב", "תרים לי צלצול לאמא", "תחזור למי שחיפש אותי".
 * מחזיר את הבקשה בניסוח של הכללים, או null. כל מילה צריכה להיות מוכרת, ומה שנשאר חייב להיות איש קשר: טעות כאן מחייגת
 * לאדם הלא נכון. השאלה "להתקשר ל...?" נשארת כמו שהיא.
 */
final class Calls {
    private Calls() { }

    private static Set<String> set(String s) { return new HashSet<>(Arrays.asList(s.split(" "))); }

    /** בקשה לחייג. */
    private static final Set<String> DIAL = set("תתקשר תתקשרי התקשר התקשרי להתקשר שתתקשר שאתקשר נתקשר מתקשרים תחייג תחייגי חייג חייגי לחייג מחייגים נחייג תצלצל תצלצלי צלצל לצלצל נצלצל תטלפן טלפן לטלפן תקשר תחבר חבר לחבר תשיג השג להשיג");
    private static final Set<String> TALK = set("לדבר דבר תדבר שאדבר נדבר");
    private static final Set<String> BACK = set("תחזור חזור תחזרי לחזור נחזור תחזיר החזר תחזירי להחזיר");
    private static final Set<String> AGAIN = set("שוב מחדש שנית נוספת נוסף חוזר פעם ניסיון");
    private static final Set<String> TRY = set("תנסה נסה תנסי לנסות ננסה");
    private static final Set<String> MAKE = set("תרים הרם תעשה עשה תן תני תפתח פתח תתחיל התחל תעלה העלה תביא להרים לעשות");
    private static final Set<String> NOUN = set("שיחה טלפון צלצול חיוג בטלפון קו הקו בקו");
    private static final Set<String> SPEAKER = set("ברמקול רמקול ספיקר בספיקר דיבורית בדיבורית ותפעיל תפעיל");
    private static final Set<String> LAST = set("אחרון אחרונה האחרון האחרונה לאחרון לאחרונה החיוג המספר מספר למספר אותו לאותו");
    private static final Set<String> FILL = set("בבקשה נא עכשיו מהר דחוף רגע שנייה לי לנו אני אנחנו רוצה צריך צריכים חייב אפשר תוכל בוא אז אותי איתי אליו אליה אליהם לו לה שלי זה כבר עוד על עם את אל ל של הוא היא הם היום מיד ביקש ביקשה שאחזור");
    private static final Pattern TOUCH = Pattern.compile(".*(?:תקשר|חייג|צלצ|טלפ|חיוג|שיח|לדבר|דיבר|תחזור|לחזור|תחזיר|חבר אותי|תשיג|להשיג|(?:^| )קו |הקו|ענ|תפוס|ניתק|נותק|פספס|החמצ|חיפש).*");
    private static final Pattern FAILED = Pattern.compile("(?:^| )(?:ש?(?:ה)?שיחה (?:עם )?)?(?:לא (?:ענה|ענתה|ענו|עונה|עונים|הייתה תשובה|היה מענה)|אין (?:תשובה|מענה)|(?:היה |הייתה |היו )?(?:תפוס|תפוסה|תפוסים|עסוק)|(?:ניתק|נותק|נותקה|התנתק|התנתקה|נפל|נפלה)(?: לי| לנו)?)(?= |$)");
    private static final Pattern CALLER = Pattern.compile("(?:^| )(?:(?:ל|אל )?(?:ה)?(?:מי|מספר|אחרון|שיחה|מישהו|זה)(?: (?:ה)?(?:אחרון|אחרונה))? )?ש(?:(?:ה)?תקשרה?|(?:ה)?תקשרו|צלצלה?|חיפשה?|ניסה|ניסתה|נכנסה|חייגה?|טלפנה?)(?: (?:להשיג|להתקשר|לחייג|אליי|אלי|אותי|עכשיו|קודם|היום|אחרון|אחרונה|לאחרונה))*(?= |$)|(?:^| )(?:מישהו|מישהי) (?:התקשרה?|צלצלה?|חיפשה?)(?: אליי| אותי)?(?= |$)");
    private static final Pattern DIALED = Pattern.compile("(?:^| )(?:(?:ל|אל )?(?:ה)?(?:מי|מספר|אחרון|זה)(?: (?:ה)?אחרון)? )?ש(?:(?:ה)?תקשרתי|חייגתי|צלצלתי|דיברתי|דיברנו|ניסיתי)(?: (?:אליו|אליה|איתו|איתה|עכשיו|קודם|אחרון|לאחרונה|להשיג|לחייג|להתקשר))*(?= |$)");
    private static final Pattern MISSED = Pattern.compile(".*(?:פספס|החמצ|לא (?:עניתי|נענ|הספקתי לענות|שמעתי|שמענו|ענינו)|בזמן שישנתי|כשישנתי).*");
    private static final Pattern ASK = Pattern.compile("^(?:תגיד לי |תראה לי |תבדוק |תראה |אני רוצה לדעת )?(?:מי|ממי|למי|עם מי|מתי|איזה|איזו|אילו|כמה|מה|יש|היו|היה|הייתה|פספסתי|החמצתי|(?:את )?(?:ה)?שיחות|(?:ה)?שיחה|יומן)(?: |$).*");
    private static final Pattern LOG = Pattern.compile(".*(?:התקשרה?|התקשרו|צלצלה?|צלצלו|חיפשו? אותי|חיפשה אותי|דיברתי|דיברנו|להשיג אותי|שיחות|שיחה|קיבלתי טלפון|בטלפון).*");
    private static final Set<String> LOG_FILL = set("תגיד תראה תבדוק לי רוצה לדעת מי ממי למי עם מתי איזה איזו אילו כמה מה יש היו היה הייתה שיחות השיחות שיחה השיחה יומן התקשר התקשרה התקשרו צלצל צלצלה צלצלו חיפש חיפשו חיפשה דיברתי דיברנו להשיג ניסה אותי אליי אלי היום אתמול בבוקר בערב בצהריים קודם עכשיו אחרון האחרון אחרונה האחרונה האחרונות לאחרונה קיבלתי טלפון בטלפון זה אני של את כשלא הייתי לו לה להם להן בזמן שישנתי כשישנתי השבוע פעם פעמים "
            + "שלא עניתי לא ענינו נענו נענתה הספקתי לענות שמעתי שפספסתי שהחמצתי פספסתי החמצתי מישהו מישהי ולא הוא היא");

    static String rewrite(String t, Assistant a) {
        if (!TOUCH.matcher(t).matches() || t.split(" ").length > 12) return null;
        String s = " " + t.replaceAll("[,.!?]", " ").replaceAll("\\s+", " ").trim() + " ";
        boolean order = false;
        for (String w : s.trim().split(" ")) order |= DIAL.contains(w) && !past(w, s) || BACK.contains(w) || TRY.contains(w);
        if (!order && ASK.matcher(t).matches() && !s.startsWith(" שיחה ל")) return log(s.trim(), a);
        if (!order && s.trim().matches(".+ (?:התקשרה?|התקשרו|צלצלה?)(?: (?:אליי|אלי|היום|עכשיו|קודם|אתמול))*")) return log(s.trim(), a);
        // מה שאינו בקשה: "אל תתקשר", "התקשרתי לאמא"
        if (s.matches(" (?:אל|לא) .*") && !s.matches(" לא ענ.*| לא עונ.*") || s.matches(".* (?:תזכיר|תזכורת|תכתוב|רשום|תרשום|כש\\S*|אם|מחר|בערב|הודעה) .*")) return null;
        String rest = s;
        boolean failed = false, caller = false, dialed = false;
        java.util.regex.Matcher m = FAILED.matcher(rest.trim());
        if (m.find()) {
            failed = true;
            rest = " " + rest.trim().substring(0, m.start()) + " " + rest.trim().substring(m.end()) + " ";
        }
        m = DIALED.matcher(rest.trim());
        if (m.find()) {
            dialed = true;
            rest = " " + rest.trim().substring(0, m.start()) + " " + rest.trim().substring(m.end()) + " ";
        }
        m = CALLER.matcher(rest.trim());
        if (!dialed && m.find()) {
            caller = true;
            rest = " " + rest.trim().substring(0, m.start()) + " " + rest.trim().substring(m.end()) + " ";
        }
        boolean dial = false, talk = false, back = false, again = false, tries = false, make = false, noun = false, loud = false, last = false, returned = false, mobile = false;
        StringBuilder left = new StringBuilder();
        for (String w : rest.trim().split("\\s+")) {
            String v = w.startsWith("ו") && (DIAL.contains(w.substring(1)) || BACK.contains(w.substring(1)) || TRY.contains(w.substring(1))) ? w.substring(1) : w;
            if (DIAL.contains(v) && !past(v, s)) dial = true;
            else if (TALK.contains(v)) talk = true;
            else if (BACK.contains(v)) back = true;
            else if (v.equals("חזרה") || v.equals("בחזרה")) returned = true;
            else if (TRY.contains(v)) tries = true;
            else if (AGAIN.contains(v)) again = true;
            else if (MAKE.contains(v)) make = true;
            else if (NOUN.contains(v)) noun = true;
            else if (SPEAKER.contains(v)) loud = true;
            else if (v.equals("בנייד") || v.equals("לנייד")) mobile = true;
            else if (LAST.contains(v)) last = true;
            else if (!FILL.contains(v) && !v.isEmpty()) left.append(left.length() > 0 ? " " : "").append(v);
        }
        boolean act = dial || back || tries || make && noun || talk;
        String name = left.toString();
        if (name.isEmpty()) {
            if (!act) return null;
            if (dialed) return "תחייג שוב";
            if (caller || (returned || back) && !last && !failed && !again && !make) return "תחזור למי שהתקשר";
            if (talk || make) return null;
            if (dial && (again || failed || last) || tries && (failed || dial) || back && last) return "תחייג שוב";
            return null;
        }
        if (caller || dialed || last) return null; // "המספר האחרון שור": מילה ששובשה, לא שם
        // "שיחה לאמא", "אמא בטלפון": בלי פועל
        if (!act && !noun && !loud || name.split(" ").length > 4) return null;
        if (!act && !(s.matches(" (?:שיחה|טלפון|צלצול|חיוג|שיחה ברמקול|שיחה בדיבורית) ל.*") || loud && name.startsWith("ל") || s.matches(".* (?:בטלפון|על הקו)(?: בבקשה| עכשיו| לי)* "))) return null;
        if (talk && !dial && !s.contains(" עם ")) return null;
        // "מטה לחייג עוד פעם": בלי "ל", "את" או "עם" לפני השם הוא צריך להיות כתוב כך באנשי הקשר
        if (!name.startsWith("ל") && !s.matches(".* (?:את|אל|עם|ל|של) " + Pattern.quote(name) + " .*") && !a.namesContact(name)) return null;
        String who = person(name, a);
        return who == null ? null : "תתקשר ל" + who + (mobile ? " בנייד" : "") + (loud ? " ברמקול" : "");
    }

    private static String[] words;
    private static final Pattern PATIENT = Pattern.compile("תחייג שוב|תחזור למי שהתקשר");

    /** מילה אחת שההכתבה שיבשה: "תחייג זרה" (חזרה), "מי הדקשל אליי". חיוג בלי שם אדם מחייג מיד, ולכן כאן שואלים קודם. null = לא. */
    /** שירותי חירום לא עוברים כאן: יש להם תשובה משלהם (Reword). */
    private static final Pattern HELP = Pattern.compile("משטרה|מד\"א|מגן דוד|אמבולנס|כבאות|כבאים|מכבי אש|כיבוי|חירום|הצלה|איחוד");

    static AssistantBase.Reply heard(Assistant a, String t) {
        String[] w = t.split(" ");
        if (w.length < 2 || w.length > 9 || t.startsWith("כש") || HELP.matcher(t).find() || rewrite(t, a) != null) return null;
        if (words == null) {
            Set<String> v = new HashSet<>();
            for (Set<String> x : Arrays.asList(DIAL, BACK, AGAIN, TRY, NOUN, SPEAKER, LAST, LOG_FILL)) v.addAll(x);
            v.addAll(set("שהתקשר שהתקשרה שהתקשרתי שחיפש שצלצל שניסה שחייגתי שדיברתי ענה ענתה ענו עונה עונים תפוס ניתק נותק נותקה חזרה בחזרה תתחיל תעשה תרים לדבר רוצה צריך תוכל אליו אליה"));
            words = v.toArray(new String[0]);
        }
        String best = null, say = null;
        double cost = 0.34;
        int odd = 0;
        // אחרי פועל של חיוג גם מילה אמיתית יכולה להיות שיבוש ("תתקשר שוב לאותו משפת")
        boolean strong = DIAL.contains(w[0]) || BACK.contains(w[0]);
        for (int i = 0; i < w.length; i++) {
            String f = Lexicon.fold(w[i]);
            if (f.length() < 2 || Character.isDigit(f.charAt(0)) || FILL.contains(w[i]) || i == 0 && strong || LAST.contains(w[i])) continue;
            if (!strong && (Vocab.contains(f) || !Lexicon.exact(f).isEmpty() || Lexicon.filler(f) || Mishear.isName(a, f)) || strong && a.knowsContact(w[i].replaceFirst("^ל", ""))) continue;
            if (Lexicon.story(f) || ++odd > 3) return null;
            // בלי המילה הזו עוד משהו צריך לדבר על שיחה, או להיות איש קשר ("מה השעע" אינו "מה השיחה")
            StringBuilder o = new StringBuilder();
            for (int j = 0; j < w.length; j++) if (j != i) o.append(o.length() > 0 ? " " : "").append(w[j]);
            if (!TOUCH.matcher(o).matches() && !o.toString().matches(".*(?:חזרה|אליו|אליה|מי ש|קודם|אחרו).*") && !a.namesContact(w[w.length - 1].replaceFirst("^ל", "")) && !a.namesContact(w[0])) continue;
            for (String x : words) {
                if (Math.abs(x.length() - f.length()) > 2) continue;
                double c = Mishear.distance(f, x, cost * Math.max(x.length(), f.length())) / Math.max(x.length(), f.length());
                if (c >= cost) continue;
                String was = w[i];
                w[i] = x;
                StringBuilder b = new StringBuilder();
                for (String y : w) b.append(b.length() > 0 ? " " : "").append(y);
                String s = b.toString(), r = rewrite(s, a);
                w[i] = was;
                if (r == null) continue;
                best = r;
                say = s;
                cost = c;
            }
        }
        // "תחייג את המספר האחרון שור": מדובר במספר ולא באדם, ולכן לא מחפשים שם שנשמע דומה
        if (best == null && t.matches("(?:תתקשר|התקשר|תחייג|חייג|תצלצל|צלצל|תחזור|חזור) .*(?:^| )(?:(?:ל|ה)?מספר (?:ה)?אחרון|ל?(?:ה)?אחרון ש|ל?מי ש).*|.*(?:^| )למי ש(?:התקשר|צלצל|חיפש|ניסה|חייג|דיברתי).*")) {
            return Mishear.question(new java.util.ArrayList<>(Arrays.asList("תחייג שוב", "תחזור למי שהתקשר")));
        }
        if (best == null) return null;
        Files.log("שיחות, מילה ששובשה: " + best);
        if (PATIENT.matcher(best).matches() || cost > 0.25 || Prefs.autoCall(a.ctx)) return Mishear.question(new java.util.ArrayList<>(Arrays.asList(best)));
        AssistantBase.Reply r = a.handleInner(best, AssistantBase.normalize(best));
        if (r == null || r.notUnderstood) return null;
        if (r.text != null && !r.error) r.text += "\n(הבנתי: \"" + say + "\")";
        r.sure = true;
        return r;
    }

    /** "אבא התקשר", "מי התקשר": סיפור ולא ציווי. ציווי רק בתחילת המשפט. */
    private static boolean past(String w, String s) { return w.startsWith("התקשר") && !s.matches(" (?:בבקשה |נא |אז )?התקשרי? .*"); }

    /** איש קשר, עם או בלי אות שימוש. null = לא אדם שבטלפון. */
    private static String person(String n, Assistant a) {
        if (n.matches("(?:ל|ב)?(?:ה)?(?:בית|ביתה|עבודה|אחור|מקום|מוטב|עצמו|שגרה).*")) return null;
        for (String w : n.split(" ")) if (w.length() < 2 || LOG_FILL.contains(w)) return null;
        if (n.length() < 3) return null;
        String bare = n.replaceFirst("^(?:ל-?|ה)(?=\\S{2})", "");
        if (n.startsWith("ל") && a.knowsContact(bare)) return bare;
        if (a.knowsContact(n)) return n;
        return !bare.equals(n) && a.knowsContact(bare) ? bare : null;
    }

    /** איש הקשר שמוזכר בשאלה על יומן השיחות ("מתי אמא התקשרה"), או null. השם צריך להיות כתוב כך באנשי הקשר. */
    static String nameIn(String s, Assistant a) {
        String[] w = s.split(" ");
        for (int n = 2; n > 0; n--) for (int i = 0; i + n <= w.length; i++) {
            StringBuilder b = new StringBuilder();
            boolean fill = false;
            for (int j = i; j < i + n; j++) {
                fill |= LOG_FILL.contains(w[j]) || w[j].length() < 2;
                b.append(j > i ? " " : "").append(w[j]);
            }
            if (fill) continue;
            String x = b.toString(), y = x.replaceFirst("^(?:מ|ל|של )(?=..)", "");
            if (a.namesContact(x)) return x;
            if (!y.equals(x) && a.namesContact(y)) return y;
        }
        return null;
    }

    /** "ממי קיבלתי טלפון", "למי לא הספקתי לענות", "מתי אמא התקשרה". */
    private static String log(String s, Assistant a) {
        boolean missed = MISSED.matcher(s).matches();
        if (!missed && !LOG.matcher(s).matches()) return null;
        StringBuilder left = new StringBuilder();
        for (String w : s.split(" ")) if (!LOG_FILL.contains(w)) left.append(left.length() > 0 ? " " : "").append(w);
        if (left.length() > 0 && person(left.toString(), a) == null) return null;
        return missed ? "שיחות שלא נענו" : "מי התקשר";
    }
}
