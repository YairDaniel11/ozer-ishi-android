package il.ozerishi;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** כלי טלפון, מצלמה והקלטה, קניות, לוח עברי וזמני היום, מכשיר, מחשבון, מניינים. */
abstract class AssistantPhone extends AssistantPeople {

    static final Pattern HISTORY = Pattern.compile(
            "^((חפש|תחפש|חיפוש) (ב|את ה|את |)?היסטוריה|(הראה|תראה|הצג|תציג)( לי)?( את)? (ה)?היסטוריה|(ה)?היסטוריה|היסטוריית (ה)?בקשות"
            + "|(מה|מתי) (ביקשתי|שאלתי)( ממך)?( על)?|(ה)?בקשות (ה)?אחרונות|(ה)?בקשות (ה)?קודמות)( (.+))?$");

    /** הבקשות האחרונות (או אלה שמתאימות לחיפוש), כל אחת כפתור שמבקש אותה שוב. */
    Reply history(String q) {
        java.util.Set<String> skip = new java.util.HashSet<>();
        List<RequestLog.Item> items = RequestLog.load(ctx);
        for (RequestLog.Item i : items) if (HISTORY.matcher(normalize(i.text)).matches()) skip.add(i.text);
        List<String> found = RequestLog.search(items, q, 8, skip);
        if (found.isEmpty()) {
            return new Reply(q.length() == 0 ? "עוד אין בקשות בהיסטוריה." : "לא מצאתי בהיסטוריה בקשה עם \"" + q + "\".");
        }
        Reply r = new Reply(q.length() == 0 ? "אפשר לבחור בקשה כדי לבקש אותה שוב:" : "נמצאו " + found.size() + " בקשות. אפשר לבחור כדי לבקש שוב:");
        r.title = q.length() == 0 ? "הבקשות האחרונות" : "בהיסטוריה: " + q;
        for (String f : found) r.choices.add(new Action(Action.Kind.ASK, f, f));
        r.speech = r.title + ". " + join(found, ". ");
        return r;
    }

    AssistantPhone(Context c) {
        super(c);
    }


    Reply time() {
        Calendar c = Calendar.getInstance();
        String hm = new SimpleDateFormat("HH:mm", Locale.ROOT).format(c.getTime());
        Reply r = new Reply("השעה " + hm);
        int dow = c.get(Calendar.DAY_OF_WEEK) - 1; // efrul-port: design
        r.hero(hm, "השעה · " + (dow == 6 ? "שבת" : "יום " + DAYS[dow]) + ", " + HebDate.of(c));
        return r;
    }

    Reply date(boolean hebrewFirst) {
        Calendar c = Calendar.getInstance();
        int dow = c.get(Calendar.DAY_OF_WEEK) - 1;
        String day = dow == 6 ? "שבת" : "יום " + DAYS[dow];
        String greg = c.get(Calendar.DAY_OF_MONTH) + " " + MONTHS[c.get(Calendar.MONTH)] + " " + c.get(Calendar.YEAR);
        String heb = HebDate.of(c).toString();
        Reply r = new Reply(hebrewFirst ? "היום " + heb + "\n" + day + ", " + greg : "היום " + day + ", " + greg + "\n" + heb);
        r.hero(hebrewFirst ? heb : greg, "היום " + day + "\n" + (hebrewFirst ? greg : heb)); // efrul-port: design
        return r;
    }

    /** פרשת השבוע (מנהג ארץ ישראל) לשבת הקרובה, או לזו שאחריה. */
    Reply parasha(boolean next) {
        Calendar c = Parasha.nextShabbat(Calendar.getInstance());
        if (next) c.add(Calendar.DAY_OF_MONTH, 7);
        String name = Parasha.of(c);
        String when = "שבת " + HebDate.of(c).toString();
        if (name == null) return new Reply("לא הצלחתי לחשב את הפרשה.");
        String what = Parasha.isPortion(name) ? "פרשת " + name : name;
        Reply r = new Reply(what + "\n" + when);
        r.title = next ? "בשבת הבאה" : "פרשת השבוע";
        r.speech = (next ? "בשבת הבאה: " : "השבת: ") + what;
        return r;
    }

    /** "מתי פרשת וישב", "מתי היה יום שישי של פרשת וישב" - השבת של הפרשה, ואם נאמר יום - אותו יום באותו שבוע. */
    Reply parashaDate(String t) {
        if (!t.contains("פרשת") || t.matches(".*פרשת (ה)?שבוע.*")) return null;
        String name = null;
        for (String n : Parasha.NAMES) {
            if ((name == null || n.length() > name.length()) && t.matches(".*פרשת " + n + "(?![א-ת]).*")) name = n;
        }
        if (name == null) return null;
        boolean past = t.matches(".*(?<![א-ת])(היה|היתה|הייתה|הקודם|הקודמת|שעבר|שעברה|האחרון|האחרונה)(?![א-ת]).*");
        long today = HebDate.rdOf(Calendar.getInstance());
        long s = today;
        while (s % 7 != 6) s++; // השבת הקרובה (RD%7==6 = שבת)
        if (past) s -= 7;
        long found = -1;
        for (int k = 0; k < 60 && found < 0; k++) {
            long d = past ? s - 7L * k : s + 7L * k;
            String p = Parasha.of(d);
            if (p == null) continue;
            for (String part : p.split("-")) if (part.equals(name)) found = d;
        }
        if (found < 0) return null;
        Matcher m = Pattern.compile("(?<![א-ת])(ב|ל)?יום (ראשון|שני|שלישי|רביעי|חמישי|שישי)(?![א-ת])").matcher(t);
        long day = found;
        String dayWord = null;
        if (m.find()) {
            String[] names = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי"};
            for (int i = 0; i < names.length; i++) if (names[i].equals(m.group(2))) day = found - 6 + i;
            dayWord = "יום " + m.group(2);
        }
        Calendar sh = HebDate.toCalendar(found), c = HebDate.toCalendar(day);
        StringBuilder sb = new StringBuilder();
        if (dayWord != null) {
            sb.append(dayWord).append(" בשבוע של פרשת ").append(name).append(":\n")
                    .append(HebDate.of(c)).append("\n").append(gregText(c)).append("\n\n");
        }
        sb.append("שבת פרשת ").append(name).append(": ").append(HebDate.of(sh)).append("\n").append(gregText(sh));
        long left = day - today;
        sb.append("\n").append(left == 0 ? "היום" : left == 1 ? "מחר" : left > 0 ? "בעוד " + left + " ימים" : "לפני " + (-left) + " ימים");
        Reply r = new Reply(sb.toString());
        r.title = "פרשת " + name;
        r.speech = dayWord != null
                ? dayWord + " בשבוע של פרשת " + name + (left < 0 ? " היה ב" : " יחול ב") + HebDate.of(c) + ", " + gregText(c) + "."
                : "שבת פרשת " + name + (left < 0 ? " הייתה ב" : " תחול ב") + HebDate.of(sh) + ", " + gregText(sh) + ".";
        return r;
    }

    // ---------- בקשות נוספות: זמנים, לוח, טלפון, מחשבון ----------

    /** בקשות שנבדקות לפני השעה והתאריך (כדי ש"כמה היום לעומר" לא ייתפס כ"מה היום"). null אם לא מתאים. */
    // ---------- מניינים (דרך האפליקציה "מניינים קרובים") ----------

    Reply minyan(String t) {
        boolean word = t.matches(".*(?<![א-ת])(ה|ב|ל|מ)?(מניין|מנין|מניינים|מנינים|מנייני)(?![א-ת]).*");
        boolean prayerQ = t.matches("^(מתי|איפה|יש|מה|באיזה שעה|באיזו שעה).*(?<![א-ת])(ה)?(שחרית|מנחה|ערבית|מעריב)(?![א-ת]).*")
                && !t.matches(".*(מנחה גדולה|מנחה קטנה|פלג|זמן|זמני).*");
        if (!word && !prayerQ) return null;
        // "תזכיר לי ללכת למניין" / "רשום פתק..." / "מה זה מניין" - לא שאלה על המניין הקרוב
        if (t.matches("^(תזכיר|הזכר|תזכירי|תרשום|רשום|תרשמי|רשמי|כתוב|תכתוב|פתק|שלח|תשלח|מה זה|מה פירוש|מי ).*")) return null;
        if (!Minyanim.installed(ctx)) {
            return fail("כדי לדעת מה המניין הקרוב צריך להתקין את האפליקציה \"מניינים קרובים\" ולהגדיר בה אזור.");
        }
        List<Minyanim.Profile> profiles = Minyanim.profiles(ctx);
        if (profiles == null) {
            return fail("הגרסה של \"מניינים קרובים\" במכשיר ישנה מדי לחיבור עם העוזר. צריך לעדכן אותה.");
        }
        // מיקום שמור לפי שמו ("בית", "עבודה", "ישיבה"...) - גם עם ב/ל/מ/ה לפניו
        Minyanim.Profile chosen = null;
        for (Minyanim.Profile p : profiles) {
            String l = normalize(p.label == null ? "" : p.label);
            if (l.length() == 0) continue;
            if (t.matches(".*(?<![א-ת])(ו)?(ה|ב|ל|מ|מה|בה|לה)?" + Pattern.quote(l) + "(?![א-ת]).*")) {
                if (chosen == null || l.length() > normalize(chosen.label).length()) chosen = p;
            }
        }
        String prayer = null;
        if (t.matches(".*(שחרית).*")) prayer = "shacharit";
        else if (t.matches(".*(מנחה).*")) prayer = "mincha";
        else if (t.matches(".*(ערבית|מעריב).*")) prayer = "arvit";

        // מקום שנאמר בשאלה ("בבני ברק", "ליד רבי עקיבא 100") - חיפוש אופליין דרך "מניינים קרובים"
        Minyanim.Place at = null;
        List<Minyanim.Place> others = null;
        if (chosen == null) {
            String place = Minyanim.place(t);
            if (place != null) {
                List<Minyanim.Place> found = Minyanim.geocode(ctx, place);
                if (found == null) {
                    return fail("כדי לשאול על מניין לפי עיר או כתובת צריך לעדכן את \"מניינים קרובים\" לגרסה חדשה.");
                }
                if (found.isEmpty()) {
                    return fail("לא מצאתי את המקום \"" + place + "\". אפשר לנסות שם עיר, או רחוב ומספר עם שם העיר.");
                }
                at = found.get(0);
                others = found.subList(1, found.size());
            }
        }

        List<Minyanim.Row> rows = Minyanim.next(ctx, chosen == null ? -1 : chosen.slot, at, prayer, 3);
        if (rows == null) return fail("לא הצלחתי לקבל נתונים מ\"מניינים קרובים\".");
        String where = chosen != null ? chosen.label : at != null ? at.label : "";
        if (rows.isEmpty()) {
            return fail("לא מצאתי מניינים" + (where.length() > 0 ? " ב" + where : "")
                    + ". כדאי לבדוק את האזור והרדיוס ב\"מניינים קרובים\".");
        }
        Minyanim.Row first = rows.get(0);
        if (where.length() == 0) where = first.profileLabel;
        Calendar now = Calendar.getInstance();
        int nowMin = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
        StringBuilder sb = new StringBuilder();
        for (Minyanim.Row r : rows) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(r.prayerLabel).append(' ').append(r.time);
            if ("tomorrow".equals(r.day)) sb.append(" (מחר)");
            sb.append(" · ").append(r.shul);
            if (r.nusach.length() > 0) sb.append(" (").append(r.nusach).append(')');
            if ("today".equals(r.day)) sb.append(" · ").append(inMinutes(r.minutes - nowMin));
        }
        Reply rep = new Reply(sb.toString());
        rep.title = (prayer != null ? "המניין הקרוב ל" + first.prayerLabel : "המניין הקרוב") + (where.length() > 0 ? " - " + where : "");
        rep.speech = "המניין הקרוב" + (where.length() > 0 ? " ב" + where : "") + ": " + first.prayerLabel
                + ("tomorrow".equals(first.day) ? " מחר" : "") + " בשעה " + first.time + ", ב" + first.shul
                + ("today".equals(first.day) ? ", " + inMinutes(first.minutes - nowMin) : "") + ".";
        android.content.Intent open = new android.content.Intent(Minyanim.ACTION_NEXT);
        open.setClassName(Minyanim.PKG, Minyanim.PKG + ".MainActivity");
        if (chosen != null) open.putExtra(Minyanim.EXTRA_PROFILE, chosen.slot);
        open.putExtra(Minyanim.EXTRA_SHEET, false); // המסך הראשי, לא כרטיס בית הכנסת
        if (at == null) rep.act(Action.Kind.INTENT, "פתח במניינים קרובים", uri(open));
        // מקומות נוספים באותו שם (למשל אותו רחוב בעיר אחרת)
        if (others != null) {
            for (Minyanim.Place o : others) rep.act(Action.Kind.ASK, o.label, "מה המניין הקרוב ב" + o.label);
        }
        // מיקומים נוספים שאפשר לשאול עליהם
        for (Minyanim.Profile p : profiles) {
            if (chosen != null ? p.slot == chosen.slot : p.active) continue;
            rep.act(Action.Kind.ASK, p.label, "מה המניין הקרוב " + p.label);
        }
        return rep;
    }

    Reply phoneTools(String t, String raw) {
        Matcher m;
        // יומן (לוח השנה של הטלפון): הוספת אירוע - לפני בדיקת "תרשום"
        String calWords = "(ביומן|ליומן|בלוח השנה|ללוח השנה|בלוח שנה|ללוח שנה|ביומן שלי|ליומן שלי)";
        if (t.matches("^(תוסיף|הוסף|תוסיפי|הוסיפי|תרשום|רשום|תרשמי|רשמי|קבע|תקבע|שים|תשים|תכניס|הכנס|תכתוב|כתוב)( לי)? .*")
                && t.matches(".*" + calWords + "( .*|$)")) {
            String rest = t.replaceFirst("^\\S+( לי)? ", "").replaceAll("\\s*" + calWords + "\\s*", " ").trim();
            rest = rest.replaceFirst("^(אירוע|פגישה|את)\\s+", "").trim();
            return calendarEvent(rest);
        }
        // תשובה להודעה - לפני הכול (הטקסט החופשי יכול להכיל כל מילה)
        if ((m = Pattern.compile("^(תענה|ענה|תעני|עני|תשיב|השב|תשיבי|תחזיר|החזר) (לו|לה|להם|להודעה|לאחרונה)( הודעה)?(:)?\\s*(.+)$").matcher(t)).find()) {
            return replySms(m.group(5));
        }
        // כינוי לאיש קשר: "תשמור את רחל כהן בתור אמא" - לפני הפתקים ("תשמור...")
        if ((m = Pattern.compile("^(שמור|תשמור|שמרי|תשמרי|קבע|תקבע)( את)? (.+?) (בתור|ככינוי|בכינוי|עם הכינוי|תחת הכינוי|בשם הכינוי) (.+)$").matcher(t)).find()) {
            return saveNickname(m.group(3), m.group(5));
        }
        // תזכורת/פתק/חיוג/שליחה - לא לגעת (הטקסט יכול להכיל כל מילה)
        if (t.matches("^(תזכיר|הזכר|תזכורת|תזכירי|תעשה לי תזכורת|קבע תזכורת|רשום|תרשום|תרשמי|רשמי|פתק|תכתוב|כתוב|שמור פתק|תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|שלח|תשלח|שלחי|תשלחי).*")
                && !t.matches("^(תתקשר|התקשר|חייג|תחייג) (אליו|אליה|בחזרה|למי שהתקשר|לשיחה האחרונה|לשיחה שפספסתי)( בחזרה)?$")) {
            return null;
        }

        // ---- יומן שיחות ----
        if (t.matches(".*(שיחות שלא נענו|שיחה שלא נענתה|שיחות שפספסתי|שיחה שפספסתי|פספסתי שיחה|שיחות שהחמצתי|מי חיפש אותי|שיחות שלא עניתי).*")) return calls(true);
        if (t.matches(".*(מי התקשר|מי יתקשר|מה התקשר|מי היתקשר|מי צלצל|מי התקשרה|שיחות אחרונות|השיחות האחרונות|יומן השיחות|יומן שיחות|השיחה האחרונה|רשימת השיחות).*")) return calls(false);
        if (t.matches("^(תחזור|חזור|תחזרי|חזרי|תתקשר|התקשר|חייג|תחייג) (אליו|אליה|בחזרה|למי שהתקשר|לשיחה האחרונה|לשיחה שפספסתי)( בחזרה)?$")
                && (lastCaller != null || !t.contains("אלי") || lastPerson == null)) {
            return callBack();
        }

        // ---- הודעות נכנסות ----
        if ((m = Pattern.compile("^(מה|מה הוא|מה היא) (כתב|כתבה|שלח|שלחה|רשם) לי\\s+(.+)$").matcher(t)).find()) return inbox(m.group(3), false);
        if ((m = Pattern.compile("^(מה|מה ש)?(.+?) (כתב|כתבה|שלח|שלחה) לי$").matcher(t)).find()) return inbox(m.group(2), false);
        if ((m = Pattern.compile("^(הקרא |תקריא |הראה |תראה |הצג )?(לי )?(את )?(ה)?(הודעות|הודעה|סמס|מסרונים)( האחרונות| האחרונה)? (מ-|של |מאת |מ)\\s*(.+)$").matcher(t)).find()
                && !t.matches(".*(שלח|תשלח).*")) {
            return inbox(m.group(8), false);
        }
        if (t.matches(".*(הודעות חדשות|הודעה חדשה|הודעות שלא קראתי|הודעות שלא נקראו|יש לי הודעות|יש הודעות|קיבלתי הודעה|קיבלתי הודעות|הגיעה הודעה|הגיעו הודעות).*")) return inbox(null, true);
        if (t.matches("^(הקרא |תקריא |הראה |תראה |הצג |מה )?(לי )?(את )?(ה)?(הודעות|הודעה|מסרונים|סמסים)( ה)?(אחרונות|אחרונה|שלי)?$")) return inbox(null, false);

        // ---- איש קשר חדש ----
        if (t.matches("^(שמור|תשמור|שמרי|תשמרי|הוסף|תוסיף|הוסיפי|תוסיפי|צור|תיצור) (את )?(ה)?(מספר|איש קשר|איש הקשר|כאיש קשר|לאנשי הקשר|לאנשי קשר).*")
                || t.matches(".*(איש קשר חדש).*")) {
            return addContact(t);
        }

        // ---- מצלמה ----
        if (t.matches("^(הראה|תראה|הצג|תציג|פתח|תפתח)( לי)?( את)? (ה)?(תמונה|צילום) (ה)?אחרונ(ה|ו)$")) {
            java.io.File f = Capture.lastPhoto(ctx);
            if (f == null) return new Reply("עוד לא צילמתי תמונות. אפשר לומר \"צלם תמונה\".");
            return new Reply("פותח את התמונה האחרונה").act(Action.Kind.VIEW, null, f.getAbsolutePath());
        }
        if (t.matches("^(פתח|תפתח|פתחי|תפתחי|הפעל|תפעיל)( את)? (ה)?מצלמה( .*)?$") && !t.contains("סלפי")) {
            android.content.Intent cam = new android.content.Intent(android.provider.MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA);
            return new Reply("פותח את המצלמה").act(Action.Kind.INTENT, null, uri(cam));
        }
        if (t.matches(".*(צילום מסך|צלם מסך|צלם את המסך|תצלם את המסך|תצלם מסך|צילום של המסך|סקרינשוט).*")) {
            if (android.os.Build.VERSION.SDK_INT < 28) {
                return fail("העוזר יודע לצלם מסך רק באנדרואיד 9 ומעלה. בטלפון הזה מצלמים בלי העוזר:\n"
                        + "• במסך מגע: לחיצה יחד על כיבוי ועל הנמכת העוצמה, או הכפתור במגירת ההתראות אם יש.\n"
                        + "• במקשים: צירוף מקשים שמשתנה מדגם לדגם.");
            }
            if (!Keys.running()) {
                return fail("כדי לצלם מסך צריך להפעיל את \"עוזר אישי - קיצור מקש\" בהגדרות הנגישות.")
                        .act(Action.Kind.INTENT, "להגדרות הנגישות", uri(new android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)));
            }
            return Keys.screenshot() ? new Reply("צילמתי את המסך") : fail("צילום המסך נכשל.");
        }
        if (t.matches(".*(מסך).*")) {
            // משהו אחר על המסך - לא במצלמה
        } else if (t.matches("^(צלם|תצלם|צלמי|תצלמי|צילום)( .*)?$") || t.matches("^(סלפי|תמונה|תמונת סלפי)$")
                || t.matches("^(תעשה|עשה|תעשי|צור|תיצור|תצלם)( לי)? (תמונה|סלפי|תמונת סלפי)( .*)?$")) {
            return photo(t);
        }

        // ---- הקלטה קולית ----
        if (t.matches(".*(השמע|תשמיע|אשמיע|ישמיע|נשמיע|נגן|תנגן|השמיעי|תשמיעי|שמע|תשמע|הפעל את|תפעיל את)( לי)?( את)? (ה)?הקלטה( .*)?$")) {
            java.io.File f = Capture.lastMemo(ctx);
            if (f == null) return new Reply("אין הקלטות עדיין. אפשר לומר \"תקליט\".");
            return playReply(f);
        }
        if (t.matches("^((ה)?הקלטות( שלי)?|רשימת (ה)?הקלטות|אילו הקלטות יש|מה הקלטתי|תראה (לי )?(את )?ההקלטות|הצג (את )?ההקלטות)$")) return memoList();
        if (t.matches("^(עצור|תעצור|הפסק|תפסיק|סיים|תסיים|עצרי|סיימי)( את)? (ה)?הקלטה$")) {
            return new Reply("עוצר את ההקלטה").act(Action.Kind.MEMO, null, "stop");
        }
        boolean other = !playing() && (externalMusic() || outside());
        if (t.matches("^(עצור|תעצור|הפסק|תפסיק|עצרי|הפסיקי|תעצרי|תפסיקי|תכבה|כבה)( את)? (ה)?(השמעה|ניגון|מוזיקה|מוסיקה|שיר|שירים|נגינה|נגן)$")) {
            if (other) return new Reply("עוצר את המוזיקה").act(Action.Kind.PLAY, null, PLAY_EXT_PAUSE);
            return new Reply("ההשמעה נעצרה").act(Action.Kind.PLAY, null, "");
        }
        if (t.matches("^(ה)?(שיר|שירה) (ה)?(הבא|הבאה)$|^(תדלג|דלג|תעביר|העבר|תעבור|עבור)( על| את)?( ה)? ?(שיר|לשיר הבא|הבא|השיר הבא)$|^(הבא|הבאה|תדלג|דלג)$")) {
            if (other) return new Reply("השיר הבא").act(Action.Kind.PLAY, null, PLAY_EXT_NEXT);
            if (!playing() && !hasList()) return t.contains("שיר") ? notPlaying("הבא") : null; // efrul-port: skills
            return new Reply("השיר הבא").act(Action.Kind.PLAY, null, PLAY_NEXT);
        }
        Reply pl = playlist(t, raw);
        if (pl != null) return pl;
        // efrul-port: skills - שיר קודם, השהיה והמשך
        if (t.matches("^(ה)?(שיר|שירה) (ה)?(קודם|קודמת)$|^(תחזור|חזור|תחזיר|החזר)( ל| אל)? ?(ה)?(שיר )?(ה)?(קודם|קודמת)$|^(הקודם|קודם|אחורה)$")) {
            if (other) return new Reply("השיר הקודם").act(Action.Kind.PLAY, null, PLAY_EXT_PREV);
            if (!playing()) return t.contains("שיר") ? notPlaying("קודם") : null;
            return new Reply("השיר הקודם").act(Action.Kind.PLAY, null, PLAY_PREV);
        }
        if (t.matches("^(תעצור|עצור|השהה|תשהה|השהיה|הפסק|תפסיק|רגע|חכה|תחכה|די|מספיק|סטופ)( רגע| שנייה| את השיר| את המוזיקה| את המוסיקה)?$") && (playing() || other)) {
            if (other) return new Reply("עוצר את המוזיקה").act(Action.Kind.PLAY, null, PLAY_EXT_PAUSE);
            // גם כשמושהה (✱ בזמן שיר משהה אותו עד שהבקשה מטופלת)
            return new Reply("השיר הושהה. להמשך: \"תמשיך\".").act(Action.Kind.PLAY, null, PLAY_PAUSE);
        }
        Reply mlist = musicList(t, raw);
        if (mlist != null) return mlist;
        Reply mus = music(t, raw);
        if (mus != null) return mus;
        if (t.matches("^(אני רוצה |תוכל |אפשר |בוא |)(להקליט|נקליט)( .*)?$") || t.matches("^(תקליט|הקלט|תקליטי|הקליטי|התחל הקלטה|תתחיל הקלטה|הקלטה חדשה|הקלטה קולית|תעשה הקלטה|תפעיל הקלטה|הפעל הקלטה|תפעיל מקליט|הפעל מקליט)( .*)?$")) {
            if (!granted(android.Manifest.permission.RECORD_AUDIO)) {
                return needPerm("כדי להקליט צריך הרשאת מיקרופון.", raw, android.Manifest.permission.RECORD_AUDIO);
            }
            Reply r = new Reply("לעצירה: לחיצה על המיקרופון, על ✱ או על \"עצור הקלטה\"."
                    + (android.os.Build.VERSION.SDK_INT >= 28 ? "\nההקלטה נעצרת אם יוצאים מהאפליקציה או מכבים את המסך." : ""));
            r.title = "מקליט...";
            r.speech = "";
            r.act(Action.Kind.MEMO, null, "start").act(Action.Kind.MEMO, "עצור הקלטה", "stop");
            return r;
        }

        // ---- מיקום ----
        if (t.matches("^(איפה אני|איפה אנחנו|מה המיקום שלי|מה המיקום|המיקום שלי|באיזו עיר אני|באיזה עיר אני|באיזה מקום אני|איפה אני נמצא|איפה אני עכשיו)$")) {
            if (!granted(android.Manifest.permission.ACCESS_FINE_LOCATION)) {
                return needPerm("כדי לדעת איפה אתה צריך הרשאת מיקום.", raw, android.Manifest.permission.ACCESS_FINE_LOCATION);
            }
            Reply r = new Reply("מחפש מיקום (עד דקה וחצי; בחוץ - מהר יותר)...");
            r.speech = "מחפש מיקום";
            r.act(Action.Kind.LOCATE, null, null);
            return r;
        }

        // ---- אחסון ----
        if (t.matches(".*(כמה מקום|מקום פנוי|נפח פנוי|זיכרון פנוי|כמה זיכרון|אחסון פנוי|מצב האחסון|כמה אחסון|נשאר מקום|הזיכרון מלא).*")) {
            try {
                long[] s = Phone.storage();
                int pct = s[1] > 0 ? (int) Math.round(s[0] * 100.0 / s[1]) : 0;
                Reply r = new Reply("פנוי: " + Phone.size(s[0]) + " מתוך " + Phone.size(s[1]) + " (" + pct + "%)");
                r.speech = "פנויים " + Phone.size(s[0]).replace("GB", "ג'יגה").replace("MB", "מגה") + " מתוך " + Phone.size(s[1]).replace("GB", "ג'יגה").replace("MB", "מגה");
                return r;
            } catch (Throwable e) {
                return fail("לא הצלחתי לקרוא את מצב האחסון.");
            }
        }

        // ---- מצב לילה ----
        if (t.matches(".*(מצב לילה|השתקה בלילה|שקט בלילה|מצב שינה).*") && !t.matches("^(מה זה|מה זאת|מה פירוש).*")) {
            boolean off = t.matches(".*(כבה|תכבה|בטל|תבטל|הפסק|תפסיק|לכבות|לבטל|צא מ).*");
            boolean on = !off && t.matches(".*(הפעל|תפעיל|הדלק|תדליק|הכנס|תכניס|להפעיל).*");
            if (!on && !off) {
                return new Reply("מצב לילה " + (Prefs.night(ctx) ? "פועל" : "כבוי") + ": שקט אוטומטי בין "
                        + Prefs.hm(Prefs.nightFrom(ctx)) + " ל-" + Prefs.hm(Prefs.nightTo(ctx))
                        + ". את השעות משנים בהגדרות.")
                        .act(Action.Kind.ASK, Prefs.night(ctx) ? "כבה" : "הפעל", Prefs.night(ctx) ? "כבה מצב לילה" : "הפעל מצב לילה");
            }
            Prefs.setNight(ctx, on);
            Guard.applyNight(ctx);
            if (!on) return new Reply("מצב לילה כבוי.");
            Reply r = new Reply("מצב לילה פועל: הטלפון יושתק בין " + Prefs.hm(Prefs.nightFrom(ctx))
                    + " ל-" + Prefs.hm(Prefs.nightTo(ctx)) + ". את השעות משנים בהגדרות.");
            if (android.os.Build.VERSION.SDK_INT >= 24) {
                android.app.NotificationManager nm = (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                    r.text += "\nצריך לאשר לאפליקציה גישה ל\"נא לא להפריע\" (פעם אחת).";
                    r.act(Action.Kind.OPEN, "פתח הגדרות", "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS");
                }
            }
            return r;
        }

        // ---- מצב שבת ----
        if (t.matches(".*(מצב שבת|מצב השבת).*") && !t.matches("^(מה זה|מה זאת|מה פירוש).*")) {
            boolean off = t.matches(".*(כבה|תכבה|בטל|תבטל|הפסק|תפסיק|לכבות|לבטל).*");
            boolean on = !off && t.matches(".*(הפעל|תפעיל|הדלק|תדליק|להפעיל).*");
            if (on || off) {
                Prefs.setShabbat(ctx, on);
                Shabbat.apply(ctx);
            }
            if (off) return new Reply("מצב שבת כבוי.");
            String[] st = Shabbat.status(ctx);
            Reply r = new Reply((Prefs.shabbat(ctx) ? "מצב שבת פועל" : "מצב שבת כבוי") + ".\n" + st[0] + ": " + st[1]
                    + "\nאת הפרטים משנים בהגדרות > זמנים ותזכורות > מצב שבת.");
            r.speech = (Prefs.shabbat(ctx) ? "מצב שבת פועל. " : "מצב שבת כבוי. ") + st[0] + ": " + st[1].replace(" · ", ", ");
            if (!Prefs.shabbat(ctx)) {
                r.act(Action.Kind.ASK, "הפעל", "הפעל מצב שבת");
            } else if (android.os.Build.VERSION.SDK_INT >= 24) {
                android.app.NotificationManager nm = (android.app.NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
                if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                    r.text += "\nצריך לאשר לאפליקציה גישה ל\"נא לא להפריע\" (פעם אחת).";
                    r.act(Action.Kind.OPEN, "פתח הגדרות", "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS");
                }
            }
            return r;
        }

        // ---- סטופר ----
        boolean sw = t.matches(".*(סטופר|סטאפר|סטופּר|סטופער|שעון עצר|שעון העצר).*") && !t.matches("^(מה זה|מה זאת|מי ).*");
        boolean swQuery = t.matches("^(כמה זמן עבר|כמה זמן עבר בסטופר|מה הזמן בסטופר)$")
                || (sw && t.matches(".*(עצור|תעצור|עצרי|הפסק|תפסיק|כמה|מה הזמן|עצירה).*"));
        if (sw && !swQuery) {
            stopwatchStart = System.currentTimeMillis();
            Reply r = new Reply("הסטופר התחיל. אפשר לשאול \"כמה זמן עבר\" או לומר \"עצור סטופר\".");
            r.speech = "הסטופר התחיל";
            return r;
        }
        if (swQuery) {
            if (stopwatchStart == 0) return new Reply("הסטופר לא פועל. אפשר לומר \"הפעל סטופר\".");
            long sec = (System.currentTimeMillis() - stopwatchStart) / 1000;
            boolean stop = !t.matches(".*(כמה|מה הזמן).*");
            if (stop) stopwatchStart = 0;
            String len = sec >= 3600 ? (sec / 3600) + " שעות ו-" + Capture.duration(sec % 3600) : Capture.duration(sec);
            Reply r = new Reply((stop ? "הסטופר נעצר: " : "עברו ") + len);
            if (!stop) r.act(Action.Kind.ASK, "עצור", "עצור סטופר");
            return r;
        }

        // ---- היסטוריית בקשות: "היסטוריה", "מה ביקשתי", "חפש בהיסטוריה אוטובוס" ----
        Matcher hm = HISTORY.matcher(t);
        if (hm.matches()) return history(hm.group(hm.groupCount()) == null ? "" : hm.group(hm.groupCount()).trim());

        // ---- לוח ההעתקה ----
        if (t.matches("^(מה העתקתי|מה יש בלוח( ה)?העתקה|מה בלוח ההעתקה|(הקרא|תקריא|הראה|תראה)( לי)? (את )?מה שהעתקתי|מה ההעתקה האחרונה|מה הטקסט שהעתקתי)$")) {
            String c = clip;
            if (c == null || c.trim().length() == 0) return new Reply("לוח ההעתקה ריק.");
            Reply r = new Reply(c.trim());
            r.title = "בלוח ההעתקה";
            r.act(Action.Kind.SHARE, "שתף", c.trim());
            return r;
        }

        // ---- תהילים ----
        if (t.matches("^(מה |איזה |אילו |מה ה|תגיד לי |)(ה)?(תהילים|תהלים)( .*)?$") || t.matches(".*(תהילים|תהלים) (יומי|היומי|להיום|של היום|לפי (ימי )?ה?(חודש|שבוע)|שבועי|לשבוע).*")) {
            return tehillim(t);
        }

        // ---- גימטריה ----
        if ((m = Pattern.compile("^(כמה|מה)( זה)?( יוצא)? (ה)?(בגימטריה|בגמטריה|גימטריה|גמטריה)( של)?\\s+(.+)$").matcher(t)).find()) return gematria(m.group(7));
        if ((m = Pattern.compile("^(כמה|מה)( זה)?\\s+(.+?)\\s+(בגימטריה|בגמטריה)$").matcher(t)).find()) return gematria(m.group(3));
        if ((m = Pattern.compile("^(גימטריה|גמטריה)( של)?\\s+(.+)$").matcher(t)).find()) return gematria(m.group(3));

        // ---- מילון ----
        if ((m = Pattern.compile("^(מה )?(ה)?(פירושה של|פירושו של|פירוש|המשמעות של|משמעות של|משמעות|ההגדרה של|הגדרה של)( ה)?(מילה|ביטוי|הביטוי|המילה)?\\s+(.+)$").matcher(t)).find()
                || (m = Pattern.compile("^(מה זה אומר|מה זאת אומרת|מה פירוש)()()()()\\s*(.+)$").matcher(t)).find()) {
            Reply d = dictionary(m.group(6));
            if (d != null) return d;
        }
        return null;
    }

    // ----- יומן שיחות -----

    private static final Pattern CALLED_ME = Pattern.compile("(?:מי|ממי|מתי|מישהו|מישהי|כמה פעמים)(?: .*)? (?:ה|ש)?(?:תקשר(?:ה|ו)?|התקשר(?:ה|ו)?|צלצל(?:ה|ו)?|חיפש(?:ה|ו)?|טלפנ?(?:ה|ו)?|טלפן|חייג(?:ה|ו)?)(?: .*)?|.*(?:נכנסות|נכנסת|קיבלתי (?:טלפון|שיחה|שיחות)).*");
    private static final Pattern I_CALLED = Pattern.compile("(?:למי|לאיזה|מתי|כמה פעמים|מי)(?: .*)? (?:התקשרתי|חייגתי|צלצלתי|טלפנתי)(?: .*)?|.*(?:יוצאות|יוצאת|שחייגתי|שהתקשרתי).*");

    /** הטווח שנאמר: "אתמול", "ביום שלישי" (שעבר), "השבוע". null = לא נאמר. */
    private static long[] past(String s) {
        String p = " " + s + " ";
        if (p.contains(" היום ") || p.contains(" מהיום ")) return new long[]{PhoneCalendar.dayStart(0), Long.MAX_VALUE};
        if (p.contains(" השבוע ") || p.contains(" מהשבוע ")) return new long[]{PhoneCalendar.dayStart(-6), Long.MAX_VALUE};
        int d = DayRef.offset(s.replaceAll("(?<=^| )מ(?=אתמול|שלשום|יום )", ""));
        if (d > 0) d -= 7;
        return d == 0 || d < -7 ? null : new long[]{PhoneCalendar.dayStart(d), PhoneCalendar.dayStart(d + 1), d};
    }

    private static String dayText(long[] w, String s) {
        return w == null ? "" : w.length == 3 ? " " + DayRef.label((int) w[2]) : s.contains("שבוע") ? " השבוע" : " היום";
    }

    Reply calls(boolean missed) {
        String s = said.contains(" ואז ") ? "" : said;
        boolean out = !missed && I_CALLED.matcher(s).matches(), in = !missed && !out && CALLED_ME.matcher(s).matches();
        long[] w = past(s);
        String who = Calls.nameIn(s, (Assistant) this);
        String retry = missed ? "שיחות שלא נענו" : "מי התקשר";
        if (!granted(android.Manifest.permission.READ_CALL_LOG)) {
            return needPerm("כדי לדעת מי התקשר צריך הרשאה ליומן השיחות.", retry, android.Manifest.permission.READ_CALL_LOG);
        }
        List<Phone.Call> l;
        try {
            List<Phone.Call> every = Phone.calls(ctx, missed, in, who != null || w != null || out ? 300 : Prefs.callsCount(ctx));
            l = new ArrayList<>();
            List<Contacts.Person> ps = who == null ? null : people(who, new Reply[1]);
            for (Phone.Call c : every) {
                if (out && c.type != android.provider.CallLog.Calls.OUTGOING_TYPE || w != null && (c.time < w[0] || c.time >= w[1])) continue;
                if (who == null || of(c, who, ps)) l.add(c);
            }
        } catch (SecurityException e) {
            return needPerm("כדי לדעת מי התקשר צריך הרשאה ליומן השיחות.", retry, android.Manifest.permission.READ_CALL_LOG);
        } catch (Throwable e) {
            return fail("לא הצלחתי לקרוא את יומן השיחות.");
        }
        String more = (who == null ? "" : " עם " + who) + dayText(w, s);
        if (l.isEmpty()) return new Reply(missed ? "אין שיחות שלא נענו" + more + "." : more.isEmpty() && !in && !out ? "יומן השיחות ריק." : "לא מצאתי ביומן שיחות" + (in ? " נכנסות" : out ? " יוצאות" : "") + more + ".");
        int found = l.size();
        if (found > Prefs.callsCount(ctx)) l = l.subList(0, Prefs.callsCount(ctx));
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            Phone.Call c = l.get(i);
            sb.append("• ").append(c.who()).append(" - ").append(missed ? "" : c.typeName() + ", ").append(ago(c.time)).append('\n');
            sp.append(c.who()).append(", ").append(missed ? "" : c.typeName() + ", ").append(ago(c.time)).append(". ");
        }
        // "תחזור אליו" = השיחה הנכנסת/שלא נענתה האחרונה
        lastCaller = null;
        lastPerson = null;
        callerAt = System.currentTimeMillis();
        for (Phone.Call c : l) {
            if (c.type != android.provider.CallLog.Calls.OUTGOING_TYPE) {
                lastCaller = c;
                break;
            }
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = (missed ? "שיחות שלא נענו" : in ? "שיחות נכנסות" : out ? "שיחות יוצאות" : "שיחות אחרונות") + more + (who != null || found > l.size() ? " (" + found + ")" : "");
        r.speech = r.title.replaceAll(" \\(\\d+\\)$", "") + ": " + (who != null && found > 1 ? found + " שיחות. " : "") + sp;
        if (lastCaller != null && !lastCaller.number.startsWith("מספר")) {
            r.act(Action.Kind.CALL, "התקשר בחזרה ל" + lastCaller.who(), lastCaller.number);
        }
        return r;
    }

    private static boolean of(Phone.Call c, String who, List<Contacts.Person> ps) {
        if (c.name != null && (" " + Commands.key(c.name) + " ").contains(" " + Commands.key(who) + " ")) return true;
        String a = tail(c.number);
        if (ps != null && a.length() > 6) for (Contacts.Person p : ps) for (String n : p.numbers) if (tail(n).equals(a)) return true;
        return false;
    }

    private static String tail(String n) {
        String d = n.replaceAll("\\D", "");
        return d.length() > 8 ? d.substring(d.length() - 8) : d;
    }

    private static final java.util.Set<String> BACK_WORDS = new java.util.HashSet<>(java.util.Arrays.asList(("תחזור חזור תחזרי תתקשר התקשר תחייג חייג תצלצל צלצל תחזיר תחזירי טלפון צלצול שיחה לשיחה "
            + "השיחה בחזרה חזרה למספר מספר המספר לטלפון למי מי לזה אל לאחרון האחרון האחרונה אחרון אחרונה שהתקשר שהתקשרו שצלצל שצלצלו שחייג שטלפן שניסה להתקשר להשיג אותי אלי אליי לי עכשיו הרגע קודם "
            + "שחיפש שחיפשו שלא נענתה לא נכנסת הנכנסת שנכנסה ביומן את של בבקשה").split(" ")));

    private static final Pattern MORE_OF = Pattern.compile("^(?:(?:אז|תשמיע|תשמיעי|השמע|תנגן|נגן|תנגני|תן|תביא|שים|תשים|תראה|אני|רוצה|לשמוע|בוא|נשמע|יש|מה|אפשר|לי|לך|לנו|את|כל|אולי) )*"
            + "(?:עוד|נוספים|משהו|שיר|שירים|השירים|הכל|הכול)(?: (?:עוד|יש|שיר|שירים|משהו|דברים|אחר|אחרים|נוסף|נוספים|לך|לי|אחד|כמה))* (?:של[והןם]|שלה[םן]|משל[וה]|משלהם|ממנ[וה]|מהם|ל[וה])(?: בבקשה)?$");

    /** "עוד משלה", "יש לך עוד ממנו?", "משהו אחר שלו": הזמר מהתשובה הקודמת, כשהיא הייתה על שירים או שנאמר פועל השמעה. */
    boolean moreOfArtist(String t) {
        if (lastArtist == null || System.currentTimeMillis() - lastArtistAt > 15 * 60 * 1000L || !MORE_OF.matcher(t.replaceAll("[?!.,]+$", "")).matches()) return false;
        return afterMusic || t.matches(".*(?:תשמיע|השמע|תנגן|נגן|לשמוע|נשמע|שיר).*");
    }

    private static final Pattern HIM_TO = Pattern.compile("^((?:תשלח|שלח|תשלחי|שלחי|תכתוב|כתוב|תכתבי|תגיד|תגידי|תמסור|תודיע|תודיעי|תתקשר|התקשר|תחייג|חייג|תצלצל|צלצל)(?: הודעה| סמס| בווטסאפ| מייל)?) (?:לו|לה|אליו|אליה)(?= |$)(.*)$"),
            HIM_OF = Pattern.compile("^(.*(?<![א-ת])(?:מספר|המספר|מספר הטלפון|הטלפון|טלפון|הכתובת|כתובת|המייל|מייל|הפרטים|יום ההולדת|יום הולדת)) של[והןם](?= |$)(.*)$");

    /** "תשלח לו הודעה...", "מה המספר שלה": האדם מהתשובה הקודמת, בשמו. "" = לא דובר על אדם בחצי השעה האחרונה, null = לא בקשה כזו. */
    String him(String t) {
        boolean known = lastPerson != null && lastPerson.name != null && System.currentTimeMillis() - lastPersonAt < 30 * 60 * 1000L;
        Matcher m = HIM_TO.matcher(t);
        // "תתקשר אליו" בלי אדם = השיחה האחרונה; "תגיד לו" בלי אדם - לכללים האחרים
        if (m.matches()) return known ? m.group(1) + " ל" + lastPerson.name + m.group(2) : m.group(1).matches("(?:ת?שלחי?).*") ? "" : null;
        m = HIM_OF.matcher(t);
        if (!m.matches() || m.group(1).matches("^(?:תזכיר|תרשום|רשום|פתק|תכתוב|כתוב|שלח|תשלח).*")) return null;
        return known ? m.group(1) + " של " + lastPerson.name + m.group(2) : m.group(2).isEmpty() && m.group(1).matches("(?:מה |תן לי |תביא לי )?(?:את )?ה?(?:מספר|טלפון)(?: הטלפון)?") ? "" : null;
    }

    /** "תחזור למספר האחרון שהתקשר אליי" (יומן 24.12.2026): רק כשכל המילים מוכרות, כדי ש"תתקשר ליוסי שהתקשר" יישאר יוסי. */
    /** יש בטלפון שירים של הזמר הזה. */
    boolean knowsArtist(String name) {
        try {
            return Phone.songsReady() && !Phone.songsBy(ctx, name, Phone.BY_ARTIST, new String[1]).isEmpty();
        } catch (Throwable e) {
            return false;
        }
    }

    static boolean isCallBack(String t) {
        return t.matches("^(?:תחזור|חזור|תחזרי|תתקשר|התקשר|תחייג|חייג|תצלצל|צלצל|תחזיר|תחזירי) .*")
                && (t.matches(".* (?:שהתקשרו?|שחיפשו?|שצלצלו?|שחייג|שטלפן|שניסה|ה?נכנסת|שנכנסה|נענתה)(?: .*|$)")
                || t.matches(".*(?:תחזור|חזור|תחזרי|תחזיר|תחזירי|חזרה|בחזרה) .*") && t.matches(".* (?:ל|ה)אחרו(?:ן|נה)(?: .*|$)"))
                && BACK_WORDS.containsAll(java.util.Arrays.asList(t.split(" ")));
    }

    abstract Reply again(String name, String num);

    /** מתי נקרא lastCaller. אחרי כמה דקות אולי התקשר מישהו אחר: קוראים שוב מהיומן. */
    private long callerAt;

    Reply callBack() {
        if (System.currentTimeMillis() - callerAt > 3 * 60 * 1000L) lastCaller = null;
        if (lastCaller == null) {
            if (!granted(android.Manifest.permission.READ_CALL_LOG)) {
                return needPerm("כדי לחזור למי שהתקשר צריך הרשאה ליומן השיחות.", "תחזור אליו", android.Manifest.permission.READ_CALL_LOG);
            }
            try {
                List<Phone.Call> l = Phone.calls(ctx, false, true, 1);
                if (!l.isEmpty()) lastCaller = l.get(0);
                callerAt = System.currentTimeMillis();
            } catch (Throwable ignored) {
            }
        }
        if (lastCaller == null) return new Reply("אין שיחה נכנסת ביומן.");
        if (lastCaller.number.startsWith("מספר")) return new Reply("השיחה האחרונה הייתה ממספר חסוי.");
        return again(lastCaller.who(), lastCaller.number);
    }

    // ----- הודעות נכנסות -----

    Reply inbox(String from, boolean unreadOnly) {
        String retry = from != null ? "הודעות מ" + from : unreadOnly ? "יש לי הודעות חדשות" : "הקרא את ההודעות";
        if (!granted(android.Manifest.permission.READ_SMS)) {
            return needPerm("כדי לקרוא הודעות צריך הרשאה להודעות SMS.", retry, android.Manifest.permission.READ_SMS);
        }
        if (from != null) from = from.trim().replaceFirst("^את ", "").trim();
        List<Phone.Sms> l;
        try {
            // "הודעות מהיום", "הודעה אחרונה ממי": לא רק מה שלא נקרא
            String s = said.contains(" ואז ") ? "" : said;
            if (unreadOnly && !s.matches(".*(?:חדש|לא נקרא|לא קראתי|נשלח|הגיע|קיבלתי|יש ).*") && s.matches(".*(?:הודע|סמס|מסרון|כתב|שלח).*")) unreadOnly = false;
            boolean one = s.matches(".*(?:^| )ה?(?:הודעה|סמס|מסרון) (?:ה)?(?:אחרון|אחרונה)(?: .*)?");
            long[] w = past(s);
            l = Phone.inbox(ctx, unreadOnly, from, one && from == null ? 1 : w != null ? 200 : 5);
            if (w != null) {
                List<Phone.Sms> day = new ArrayList<>();
                for (Phone.Sms x : l) if (x.time >= w[0] && x.time < w[1] && day.size() < 10) day.add(x);
                l = day;
                if (l.isEmpty()) return new Reply("לא קיבלת הודעות" + (from != null ? " מ" + from : "") + dayText(w, s) + ".").act(Action.Kind.ASK, "הודעות אחרונות", "הקרא את ההודעות האחרונות");
            }
        } catch (SecurityException e) {
            return needPerm("כדי לקרוא הודעות צריך הרשאה להודעות SMS.", retry, android.Manifest.permission.READ_SMS);
        } catch (Throwable e) {
            return fail("לא הצלחתי לקרוא את ההודעות במכשיר הזה.");
        }
        if (l.isEmpty()) {
            if (unreadOnly) return new Reply("אין הודעות חדשות.").act(Action.Kind.ASK, "הודעות אחרונות", "הקרא את ההודעות האחרונות");
            return new Reply(from != null ? "לא מצאתי הודעות מ" + from + "." : "אין הודעות.");
        }
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (int i = 0; i < l.size(); i++) {
            Phone.Sms s = l.get(i);
            sb.append("• ").append(s.who()).append(" (").append(ago(s.time)).append("):\n").append(s.body).append("\n\n");
            if (i < 3) sp.append("מ").append(s.who()).append(": ").append(s.body).append(". ");
        }
        lastSms = l.get(0);
        Reply r = new Reply(sb.toString().trim() + "\n\nאפשר לענות: \"תענה לו ש...\"");
        r.title = unreadOnly ? (l.size() == 1 ? "הודעה חדשה" : l.size() + " הודעות חדשות") : from != null ? "הודעות מ" + lastSms.who() : "הודעות אחרונות";
        r.speech = r.title + ". " + sp;
        if (lastSms.number != null) r.act(Action.Kind.CALL, "התקשר ל" + lastSms.who(), lastSms.number);
        lastPerson = null;
        return r;
    }

    Reply replySms(String text) {
        if (lastSms == null && lastCaller == null) return new Reply("למי לענות? קודם אפשר לומר \"הקרא את ההודעות\".");
        String number = lastSms != null ? lastSms.number : lastCaller.number;
        String name = lastSms != null ? lastSms.who() : lastCaller.who();
        String body = text.trim();
        if (body.length() >= 3 && body.charAt(0) == 'ש' && "אהיתנ".indexOf(body.charAt(1)) >= 0) body = body.substring(1);
        if (body.length() == 0) return new Reply("מה לכתוב?");
        pendingSmsNumber = number;
        pendingSmsName = name;
        pendingSmsText = body;
        Reply r = new Reply(body);
        r.title = "לשלוח ל" + name + "?";
        r.speech = "לשלוח ל" + name + ": " + body + "? אמור כן או לחץ שלח.";
        r.act(Action.Kind.CONFIRM, "שלח", null).act(Action.Kind.CANCEL, "ביטול", null);
        return r;
    }

    // ----- איש קשר ואירוע -----

    Reply addContact(String t) {
        Matcher n = Pattern.compile("(\\+?\\d[\\d\\- ]{5,}\\d)").matcher(t);
        String number = n.find() ? n.group(1).replaceAll("[\\s\\-]", "") : null;
        String name = null;
        String rest = (number != null ? t.replace(n.group(1), " ") : t).replaceAll("\\s+", " ").trim();
        if (number == null) {
            // מספר שהוכתב במילים: "שמור את המספר אפס חמש אפס... בשם יוסי"
            String[] w = t.split(" ");
            for (int i = 0; i < w.length; i++) {
                HebNum.Digits d = HebNum.digits(w, i);
                if (d == null || d.digits.length() < 7) continue;
                number = d.digits;
                List<String> keep = new ArrayList<>(java.util.Arrays.asList(w));
                keep.subList(i, i + d.words).clear();
                rest = join(keep, " ");
                break;
            }
        }
        Matcher nm = Pattern.compile("(בשם|של|עבור|ל)\\s+([^\\d]+?)$").matcher(rest);
        if (nm.find()) name = nm.group(2).trim();
        if (name != null && name.matches("^(איש קשר|אנשי הקשר|אנשי קשר|איש הקשר)$")) name = null;
        android.content.Intent i = new android.content.Intent(android.provider.ContactsContract.Intents.Insert.ACTION);
        i.setType(android.provider.ContactsContract.RawContacts.CONTENT_TYPE);
        if (name != null) i.putExtra(android.provider.ContactsContract.Intents.Insert.NAME, name);
        if (number != null) i.putExtra(android.provider.ContactsContract.Intents.Insert.PHONE, number);
        Reply r = new Reply((name != null ? name : "איש קשר חדש") + (number != null ? "\n" + number : "")
                + "\n\nנפתח מסך אנשי הקשר - נשאר רק לשמור.");
        r.title = "איש קשר חדש";
        r.speech = "פותח איש קשר חדש" + (name != null ? " בשם " + name : "");
        r.act(Action.Kind.INTENT, null, uri(i));
        return r;
    }

    Reply calendarEvent(String rest) {
        Calendar now = Calendar.getInstance();
        HebNum.When w = rest.length() > 0 ? HebNum.parseWhen(rest, now) : null;
        if (w == null) {
            return fail("מתי? למשל: \"תוסיף ליומן חתונה ביום שלישי בשמונה בערב\" או \"תרשום ביומן מחר בעשר רופא שיניים\".");
        }
        String title = w.rest.trim().replaceFirst("^(ל|ש|על|את)\\s+", "").trim();
        if (title.length() == 0) {
            Matcher kind = Pattern.compile("(?:^| )(פגישה|ישיבה|תור|אסיפה|שיעור|חתונה|ברית|אירוע)(?= |$)").matcher(said);
            title = kind.find() ? kind.group(1) : "אירוע";
        }
        long begin = w.at.getTimeInMillis();
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_INSERT)
                .setData(android.provider.CalendarContract.Events.CONTENT_URI)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_BEGIN_TIME, begin)
                .putExtra(android.provider.CalendarContract.EXTRA_EVENT_END_TIME, begin + 60 * 60 * 1000L)
                .putExtra(android.provider.CalendarContract.Events.TITLE, title);
        Calendar c = w.at;
        // "עוד יומיים" בלי שעה: HebNum משאיר את השעה של עכשיו - אז זה אירוע של כל היום
        boolean hasTime = c.get(Calendar.HOUR_OF_DAY) != now.get(Calendar.HOUR_OF_DAY) || c.get(Calendar.MINUTE) != now.get(Calendar.MINUTE)
                || rest.matches(".*(עכשיו|בשעה|\\d:\\d).*");
        String hm = new SimpleDateFormat("HH:mm", Locale.ROOT).format(c.getTime());
        String when = dayName(c) + ", " + gregText(c) + (hasTime ? " ב-" + hm : "");
        // הלוח (il.ozerishi.luach) - ב-Qin אין אפליקציית יומן שמקבלת ACTION_INSERT (יומן 11.12.2026)
        if (LuachLink.available(ctx)) {
            String iso = new SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(c.getTime());
            Link.Result res = LuachLink.addOnce(ctx, title, iso, hasTime ? c.get(Calendar.HOUR_OF_DAY) + ":" + String.format(Locale.ROOT, "%02d", c.get(Calendar.MINUTE)) : null);
            if (res.ok) {
                Reply r = new Reply(title + "\n" + when);
                r.title = "נשמר בלוח";
                r.speech = "שמרתי בלוח: " + title + ", " + dayName(c) + (hasTime ? " ב" + hm : "");
                android.content.Intent open = LuachLink.openAt(ctx, iso);
                if (open != null) r.act(Action.Kind.INTENT, "פתח את הלוח", uri(open));
                return r;
            }
            if (!res.unsupported()) return fail(res.message(Link.LUACH));
        }
        if (!hasTime) {
            i.putExtra(android.provider.CalendarContract.EXTRA_EVENT_ALL_DAY, true);
        }
        if (ctx.getPackageManager().resolveActivity(i, 0) == null) {
            return fail("אין בטלפון אפליקציית יומן שאפשר להוסיף אליה אירוע. אפשר להתקין את \"לוח\" בהגדרות > טלפון ואפליקציות, והאירוע יישמר בו.");
        }
        Reply r = new Reply(title + "\n" + when + "\n\nנפתח לוח השנה עם האירוע - נשאר רק לשמור.");
        r.title = "אירוע חדש ביומן";
        r.speech = "פותח את לוח השנה: " + title + ", " + dayName(c) + (hasTime ? " ב" + hm : "");
        r.act(Action.Kind.INTENT, null, uri(i));
        return r;
    }

    // ----- מצלמה והקלטות -----

    Reply photo(String t) {
        boolean front = t.matches(".*(סלפי|קדמית|את עצמי).*");
        int delay = front ? 3 : 0;
        Matcher m = Pattern.compile("בעוד (.+?) שניות").matcher(t);
        if (m.find()) {
            String[] w = m.group(1).split("\\s+");
            HebNum.Num n = HebNum.parse(w, 0);
            if (n != null && n.value > 0 && n.value <= 60) delay = n.value;
            else if (m.group(1).matches("\\d{1,2}")) delay = Integer.parseInt(m.group(1));
        } else if (t.matches(".*בעוד (שנייה|שניה).*")) {
            delay = 1;
        }
        if (!Capture.hasCamera(front)) return fail(front ? "אין מצלמה קדמית במכשיר הזה." : "במכשיר הזה אין מצלמה, ולכן אי אפשר לצלם.");
        Reply r = new Reply(delay > 0 ? "מצלם בעוד " + delay + " שניות..." : "מצלם...");
        r.speech = delay > 0 ? "מצלם בעוד " + delay + " שניות" : "";
        r.act(Action.Kind.PHOTO, null, (front ? "front" : "back") + "|" + delay);
        return r;
    }

    // ----- מוזיקה (קבצי שמע בטלפון) -----

    static final Pattern PLAY_SONG = Pattern.compile("^(תפעיל|הפעל|תפעילי|הפעילי|תנגן|נגן|תנגני|נגני|תשמיע|השמע|תשמיעי|השמיעי|תשים|שים|תשימי|שימי|תדליק|הדלק|תדליקי)"
            + "( לי)?( את)?\\s*(ה)?(שיר|שירים|מוזיקה|מוסיקה|מנגינה|ניגון|אלבום|זמר)( של| בשם)?\\s*(.*)$");
    static final Pattern PLAY_BARE = Pattern.compile("^(תנגן|נגן|תנגני|נגני)( לי)?( את)?\\s+(.+)$");

    private static final String PLAY_VERB = "^(תפעיל|הפעל|תפעילי|הפעילי|תנגן|נגן|תנגני|נגני|תשמיע|השמע|תשמיעי|השמיעי|תשים|שים|תשימי|שימי|תדליק|הדלק|תדליקי)( לי)?( את)?\\s*";
    static final Pattern PLAY_ALL = Pattern.compile(PLAY_VERB + "(כל )?(ה)?(שירים|מוזיקה|מוסיקה)( שיש)?( בטלפון)?$");
    static final Pattern PLAY_ARTIST = Pattern.compile(PLAY_VERB + "(כל )?(ה)?(שירים (של|מאת)|זמר|אמן|הזמר|האמן)\\s+(.+)$");
    static final Pattern PLAY_FOLDER = Pattern.compile(PLAY_VERB + "(כל )?(ה)?(שירים )?(ב|מ|מה|שב)?(תיקייה|תיקיה|תיקיית|תקייה|תקיה|אלבום|האלבום|התיקייה|התיקיה)( של| בשם)?\\s+(.+)$");

    /** "הצג את השירים של X", "אילו שירים יש לי של X", "רשימת השירים": להראות, לא לנגן. */
    static final Pattern SHOW_SONGS = Pattern.compile("^(?:(?:הצג|תציג|תציגי|הציגי|תראה|הראה|תראי|הראי)(?: לי)?(?: את)? (?:כל )?(?:רשימת )?ה?שירים"
            + "|רשימת (?:כל )?ה?שירים|(?:אילו|איזה|איזו|אלו|מה|כמה) ה?שירים(?: יש)?(?: לי| לך)?)(?: שיש(?: לי)?)?(?: בטלפון| במכשיר)?(?: (?:של|מאת) (.+?))?(?: יש(?: לי| לך)?)?(?: בטלפון| במכשיר)?$");

    /** הנגן שנאמר בבקשה עצמה ("... בנגן מוזיק מקשים"), או null = הנגן שבהגדרות. */
    private String saidPlayer;

    /** מוריד מהבקשה את הנגן שנאמר בסופה וזוכר אותו לבקשה הזו. */
    private String cutPlayer(String t) {
        saidPlayer = null;
        int i = t.lastIndexOf(" בנגן ");
        if (i < 0) return t;
        String said = Contacts.norm(t.substring(i + 6));
        for (Phone.App a : Phone.players(ctx)) {
            if (!Contacts.norm(a.label).equals(said)) continue;
            saidPlayer = a.pkg;
            return t.substring(0, i).trim();
        }
        return t;
    }

    /** מסך הפתיחה של אפליקציה. null = לא נבחרה או לא מותקנת. */
    private android.content.Intent launch(String pkg) {
        android.content.pm.PackageManager pm = pkg.length() == 0 ? null : ctx.getPackageManager();
        return pm == null ? null : pm.getLaunchIntentForPackage(pkg);
    }

    private String player() {
        return saidPlayer != null ? saidPlayer : Prefs.musicApp(ctx);
    }

    /** אמן / תיקייה / כל השירים. null = לא בקשה כזו. */
    /** "אילו זמרים יש לי": השמות וכמה שירים לכל אחד. קודם הוצגו כל השירים. */
    private Reply singers() {
        List<Phone.Song> all;
        try {
            all = Phone.present(Phone.songsBy(ctx, "", Phone.BY_ALL, new String[1]));
        } catch (Throwable e) {
            return fail("לא הצלחתי לחפש שירים בטלפון.");
        }
        final java.util.Map<String, Integer> n = new java.util.TreeMap<>();
        for (Phone.Song s : all) if (s.artist != null && !s.artist.startsWith("<") && !s.artist.equals("לא ידוע") && s.artist.trim().length() > 0) n.put(s.artist, n.containsKey(s.artist) ? n.get(s.artist) + 1 : 1);
        if (n.isEmpty()) return new Reply(all.isEmpty() ? "לא מצאתי שירים בטלפון." : "בשירים שבטלפון לא רשום שם של זמר.");
        List<String> by = new ArrayList<>(n.keySet());
        java.util.Collections.sort(by, new java.util.Comparator<String>() {
            @Override public int compare(String a, String b) { return n.get(b) - n.get(a); }
        });
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < by.size() && i < 40; i++) b.append("• ").append(by.get(i)).append(": ").append(n.get(by.get(i)) == 1 ? "שיר אחד" : n.get(by.get(i)) + " שירים").append('\n');
        if (by.size() > 40) b.append("ועוד ").append(by.size() - 40);
        Reply r = new Reply(b.toString().trim());
        r.title = "הזמרים בטלפון (" + by.size() + ")";
        r.speech = by.size() == 1 ? "זמר אחד: " + by.get(0) + "." : by.size() + " זמרים. " + join(by.subList(0, Math.min(5, by.size())), ", ") + ".";
        return r;
    }

    Reply musicList(String t, String raw) {
        Matcher m;
        boolean inside = t.endsWith(" בתוך העוזר");
        if (inside) t = t.substring(0, t.length() - " בתוך העוזר".length()).trim();
        t = cutPlayer(t);
        char by;
        String q;
        boolean show = false;
        if (t.equals("רשימת הזמרים")) return singers();
        if ((m = SHOW_SONGS.matcher(t)).matches()) {
            show = true;
            by = m.group(1) == null ? Phone.BY_ALL : Phone.BY_ARTIST;
            q = m.group(1) == null ? "" : m.group(1).trim();
        } else if ((m = PLAY_ALL.matcher(t)).find() && (m.group(4) != null || m.group(6).equals("שירים"))) {
            by = Phone.BY_ALL;
            q = "";
        } else if ((m = PLAY_ARTIST.matcher(t)).find()) {
            by = Phone.BY_ARTIST;
            q = m.group(8).trim();
        } else if ((m = PLAY_FOLDER.matcher(t)).find()) {
            by = Phone.BY_FOLDER;
            q = m.group(10).trim();
        } else {
            return null;
        }
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO"
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (android.os.Build.VERSION.SDK_INT >= 23 && !granted(perm)) {
            return needPerm("כדי למצוא שירים בטלפון צריך הרשאה לקבצי השמע.", raw, perm);
        }
        String[] name = new String[1];
        List<Phone.Song> list;
        try {
            list = Phone.present(Phone.songsBy(ctx, q, by, name));
        } catch (Throwable e) {
            return fail("לא הצלחתי לחפש שירים בטלפון.");
        }
        if (list.isEmpty()) {
            Reply r = fail(by == Phone.BY_ALL ? "לא מצאתי שירים בטלפון."
                    : by == Phone.BY_ARTIST ? "לא מצאתי בטלפון שירים של \"" + q + "\"."
                    : "לא מצאתי בטלפון תיקייה או אלבום בשם \"" + q + "\".");
            if (by != Phone.BY_ALL) r.act(Action.Kind.ASK, "חפש שיר בשם הזה", "תפעיל את השיר " + q);
            return r;
        }
        String who = name[0] != null ? name[0] : q;
        if (by == Phone.BY_ARTIST) {
            lastArtist = who;
            lastArtistAt = System.currentTimeMillis();
        }
        trace(show ? "songs_show" : by == Phone.BY_ARTIST ? "play_artist" : "play_any", who);
        String what = by == Phone.BY_ALL ? "כל השירים בטלפון" : (by == Phone.BY_ARTIST ? "השירים של " : "") + who;
        String all = SongList.arg(by, q);
        if (show) {
            Reply r = new Reply(names(list));
            r.title = what + " (" + list.size() + ")";
            r.speech = list.size() == 1 ? "יש שיר אחד." : "יש " + list.size() + " שירים.";
            return r.act(Action.Kind.SONGS, "רשימת שירים", all)
                    .act(Action.Kind.ASK, "נגן את כולם", by == Phone.BY_ALL ? "תפעיל את כל השירים" : "נגן את כל השירים של " + q);
        }
        String note = "";
        android.content.Intent one = null;
        if (!inside && player().length() > 0) {
            if (by != Phone.BY_ALL && name[0] != null) {
                android.content.Intent ps = new android.content.Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH);
                ps.putExtra(android.app.SearchManager.QUERY, name[0]);
                ps.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                if (by == Phone.BY_ARTIST) {
                    ps.putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, android.provider.MediaStore.Audio.Artists.ENTRY_CONTENT_TYPE);
                    ps.putExtra(android.provider.MediaStore.EXTRA_MEDIA_ARTIST, name[0]);
                } else {
                    ps.putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, android.provider.MediaStore.Audio.Albums.ENTRY_CONTENT_TYPE);
                    ps.putExtra(android.provider.MediaStore.EXTRA_MEDIA_ALBUM, name[0]);
                }
                android.content.Intent app = inMusicApp(ps);
                if (app != null) return inPlayer(app, what, list.size(), raw, all);
            }
            List<String> ps = new ArrayList<>();
            for (Phone.Song s : list) if (ps.size() < 300) ps.add(s.path);
            android.content.Intent pi = Playlists.inPlayer(ctx, player(), by == Phone.BY_ALL ? what : who, ps);
            if (pi != null) return inPlayer(pi, what, list.size(), raw, all);
            // הנגן מקבל רק קובץ אחד: הרשימה מתנגנת כאן, ואומרים את זה
            one = inMusicApp(viewSong(list.get(0)));
            String app = NowPlaying.label(ctx, player());
            if (list.size() == 1 && one != null) return songReply(list.get(0));
            note = one != null ? app + " פותח רק שיר אחד בכל פעם, ולכן הרשימה מתנגנת כאן." : launch(player()) != null ? app + " לא מקבלת שירים מאפליקציות אחרות, ולכן הרשימה מתנגנת כאן."
                    : "הנגן שנבחר בהגדרות לא מותקן, ולכן הרשימה מתנגנת כאן.";
        }
        if (more && lastSong != null) for (int i = 0; i < list.size(); i++) if (lastSong.equals(list.get(i).path)) {
            list = new ArrayList<>(list);
            java.util.Collections.rotate(list, -i - 1);
            break;
        }
        if (list.size() > 300) list = list.subList(0, 300);
        listOf = by == Phone.BY_ARTIST && list.size() > 1 ? who : null;
        lastSong = null;
        StringBuilder paths = new StringBuilder();
        for (int i = 0; i < list.size(); i++) paths.append(i > 0 ? "\n" : "").append(list.get(i).path);
        Reply r = new Reply(what + (by == Phone.BY_ALL ? ", בסדר אקראי" : "") + (note.length() > 0 ? "\n" + note : ""));
        r.title = list.size() == 1 ? "משמיע שיר אחד" : "משמיע " + list.size() + " שירים";
        r.speech = "";
        r.act(Action.Kind.PLAY, null, paths.toString())
                .act(Action.Kind.PLAY, "עצור", "")
                .act(Action.Kind.PLAY, "השיר הבא", PLAY_NEXT)
                .act(Action.Kind.SONGS, "רשימת שירים", all);
        if (one != null) r.act(Action.Kind.INTENT, "הראשון ב" + NowPlaying.label(ctx, player()), uri(one));
        Files.log("משמיע רשימה: " + what + " (" + list.size() + ")");
        return r;
    }

    /** כמה שמות ראשונים; כולם בחלון של "רשימת שירים". */
    private static String names(List<Phone.Song> list) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < list.size() && i < 5; i++) b.append(i > 0 ? "\n" : "").append("• ").append(list.get(i).label());
        return b.toString();
    }

    /** הרשימה נפתחת בנגן שנבחר. */
    private Reply inPlayer(android.content.Intent i, String what, int n, String raw, String all) {
        Reply r = new Reply(what + " (" + n + " שירים)");
        r.title = "פותח ב" + NowPlaying.label(ctx, player());
        r.speech = "";
        i.putExtra(NowPlaying.EXTRA_TITLE, what);
        return r.act(Action.Kind.INTENT, null, uri(i))
                .act(Action.Kind.SONGS, "רשימת שירים", all).act(Action.Kind.ASK, "השמע בתוך העוזר", raw + " בתוך העוזר");
    }

    static final Pattern PLAYLIST = Pattern.compile(
            "^((תפעיל|הפעל|תפעילי|הפעילי|תנגן|נגן|תשמיע|השמע|תשמיעי|תפתח|פתח|תפתחי|פתחי|תשים|שים)( לי)?( את)? )?"
            + "(ה)?(רשימת (ה)?השמעה|רשימות (ה)?השמעה|פלייליסטים|פלייליסט|פליליסט|פלילסט)( של| בשם)?\\s*(.*)$");

    /** "חפש קובץ X", "פתח את המסמך X": חיפוש לפי שם בזיכרון ובכרטיס, ופתיחה באפליקציה מתאימה. null = לא בקשה כזו. */
    Reply findFile(String t, String raw) {
        FileFinder.Req q = FileFinder.parse(FileCmd.plain(t));
        if (q == null) return null;
        if (q.words.isEmpty() && q.exts.isEmpty()) {
            return new Reply("איזה קובץ לחפש? אמור למשל: \"חפש קובץ חוזה שכירות\", או \"חפש קבצי pdf\".");
        }
        if (android.os.Build.VERSION.SDK_INT >= 23 && android.os.Build.VERSION.SDK_INT < 33
                && !granted(android.Manifest.permission.READ_EXTERNAL_STORAGE)) {
            return needPerm("כדי לחפש קבצים בטלפון צריך הרשאה לקבצים.", raw, android.Manifest.permission.READ_EXTERNAL_STORAGE);
        }
        List<FileFinder.Hit> hits = FileFinder.search(ctx, q);
        String what = q.words.isEmpty() ? "קבצים מהסוג הזה" : "קובץ בשם \"" + AssistantBase.join(q.words, " ") + "\"";
        if (hits.isEmpty()) {
            Reply r = new Reply("לא מצאתי " + what + " בטלפון ובכרטיס הזיכרון.");
            if (Files.needAllFiles()) {
                r.text += " באנדרואיד הזה צריך לאשר לעוזר \"גישה לכל הקבצים\" כדי לראות מסמכים.";
                r.act(Action.Kind.INTENT, "אישור גישה לקבצים", uri(Files.allFilesIntent(ctx)));
            }
            return r;
        }
        if (hits.size() == 1 && q.open) {
            java.io.File f = hits.get(0).file;
            Reply r = new Reply("פותח את " + f.getName());
            r.speech = "פותח";
            return r.act(Action.Kind.VIEW, null, f.getAbsolutePath());
        }
        Reply r = new Reply(hits.size() == 1 ? "מצאתי קובץ אחד:" : "מצאתי " + hits.size() + (hits.size() >= FileFinder.MAX_HITS ? " קבצים ויותר" : " קבצים")
                + ". בחר קובץ לפתיחה:");
        r.title = "חיפוש קבצים";
        for (FileFinder.Hit h : hits) r.choices.add(new Action(Action.Kind.VIEW, FileFinder.label(h.file), h.file.getAbsolutePath()));
        return r;
    }

    /** "תפעיל את רשימת ההשמעה X" (קובץ m3u במכשיר); "רשימות השמעה" - מה יש. null = לא בקשה כזו. */
    Reply playlist(String t, String raw) {
        boolean inside = t.endsWith(" בתוך העוזר");
        if (inside) t = t.substring(0, t.length() - " בתוך העוזר".length()).trim();
        Matcher m = PLAYLIST.matcher(t);
        if (!m.matches()) return null;
        String q = m.group(m.groupCount()).trim();
        boolean verb = m.group(1) != null;
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO"
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (android.os.Build.VERSION.SDK_INT >= 23 && !granted(perm)) {
            return needPerm("כדי למצוא רשימות השמעה בטלפון צריך הרשאה לקבצים.", raw, perm);
        }
        List<java.io.File> all = Playlists.find(ctx);
        // רשימות שהעוזר עצמו יצר (כל השירים, אמן...) לא מוצגות ברשימה הכללית
        String mine = Playlists.dir(ctx).getAbsolutePath();
        List<java.io.File> hits = new ArrayList<>();
        for (java.io.File f : all) {
            boolean own = f.getParentFile() != null && f.getParentFile().getAbsolutePath().equals(mine);
            if (q.length() == 0 ? !own : Playlists.matches(Playlists.title(f), q)) hits.add(f);
        }
        if (hits.isEmpty()) {
            return fail(q.length() == 0 ? "לא מצאתי בטלפון קובצי רשימת השמעה (m3u)."
                    : "לא מצאתי בטלפון רשימת השמעה בשם \"" + q + "\".");
        }
        if (hits.size() > 1 || (q.length() == 0 && !verb)) {
            Reply r = new Reply(hits.size() == 1 ? "רשימת השמעה אחת:" : "איזו רשימה להשמיע?");
            r.title = "רשימות השמעה";
            for (int i = 0; i < hits.size() && i < 12; i++) {
                String n = Playlists.title(hits.get(i));
                r.choices.add(new Action(Action.Kind.ASK, n, "תפעיל את רשימת ההשמעה " + n + (inside ? " בתוך העוזר" : "")));
            }
            return r;
        }
        java.io.File f = hits.get(0);
        List<String> songs;
        try {
            songs = Playlists.songs(f);
        } catch (Throwable e) {
            return fail("לא הצלחתי לקרוא את רשימת ההשמעה. " + Files.why(e));
        }
        String name = Playlists.title(f);
        if (songs.isEmpty()) return fail("ברשימת ההשמעה \"" + name + "\" אין שירים שנמצאים בטלפון.");
        if (!inside) {
            android.content.Intent pi = Playlists.inPlayer(ctx, Prefs.musicApp(ctx), name, songs);
            if (pi != null) {
                Reply r = new Reply(name + " (" + songs.size() + " שירים)");
                r.title = "פותח ב" + NowPlaying.label(ctx, Prefs.musicApp(ctx));
                r.speech = "";
                pi.putExtra(NowPlaying.EXTRA_TITLE, name);
                r.act(Action.Kind.INTENT, null, uri(pi)).act(Action.Kind.ASK, "השמע בתוך העוזר", "תפעיל את רשימת ההשמעה " + name + " בתוך העוזר");
                return r;
            }
        }
        if (songs.size() > 300) songs = songs.subList(0, 300);
        StringBuilder paths = new StringBuilder();
        for (int i = 0; i < songs.size(); i++) paths.append(i > 0 ? "\n" : "").append(songs.get(i));
        Reply r = new Reply(name + " (" + songs.size() + " שירים)");
        r.title = "משמיע רשימת השמעה";
        r.speech = "";
        r.act(Action.Kind.PLAY, null, paths.toString())
                .act(Action.Kind.PLAY, "עצור", "")
                .act(Action.Kind.PLAY, "השיר הבא", PLAY_NEXT);
        Files.log("משמיע רשימת השמעה: " + name + " (" + songs.size() + ")");
        return r;
    }

    /** ערך מיוחד לפעולת PLAY: מעבר לשיר הבא ברשימה. */
    static final String PLAY_NEXT = ">next";
    static final String PLAY_PREV = ">prev"; // efrul-port: skills
    /** נגן אחר (למשל keyplayer): מקשי מדיה של המערכת - הבא, הקודם, השהיה, המשך. */
    static final String PLAY_EXT_NEXT = ">ext-next", PLAY_EXT_PREV = ">ext-prev", PLAY_EXT_PAUSE = ">ext-pause", PLAY_EXT_RESUME = ">ext-resume";
    /** מתי נשמעה לאחרונה מוזיקה מנגן אחר כשהתחילה הקשבה (Recognizer); 0 = אף פעם. */
    static volatile long externalMusicAt;

    /** נגן אחר ניגן כשלחצו להכתבה, ב-10 הדקות האחרונות (ההקשבה עצמה משהה אותו, ולכן isMusicActive כבר false). */
    static boolean externalMusic() {
        long at = externalMusicAt;
        return at > 0 && System.currentTimeMillis() - at < 10 * 60 * 1000L;
    }

    /** רשימת שירים שהושמעה כאן, גם אם נעצרה. */
    static boolean hasList() {
        try {
            return Capture.hasList();
        } catch (Throwable e) {
            return false;
        }
    }

    /** "עוד שירים שלו": כשהשירים שלו כבר מתנגנים - השיר הבא; אחרת - השירים שלו, אחרי זה שכבר הושמע. */
    Reply moreSongs() {
        if (lastArtist.equals(listOf) && hasList()) {
            lastArtistAt = System.currentTimeMillis();
            Reply r = new Reply("השיר הבא של " + lastArtist);
            r.speech = "";
            return r.act(Action.Kind.PLAY, null, PLAY_NEXT).act(Action.Kind.PLAY, "עצור", "").act(Action.Kind.PLAY, "השיר הבא", PLAY_NEXT)
                    .act(Action.Kind.SONGS, "רשימת שירים", SongList.arg(Phone.BY_ARTIST, lastArtist));
        }
        more = true;
        try {
            String s = "נגן את כל השירים של " + lastArtist;
            return ((Assistant) this).handleInner(s, normalize(s));
        } finally {
            more = false;
        }
    }

    /** האם העוזר משמיע עכשיו שיר/הקלטה (false גם כשאין נגן, למשל בבדיקות). */
    static boolean playing() {
        try {
            return Capture.isPlaying();
        } catch (Throwable e) {
            return false;
        }
    }

    /** נגן אחר מנגן עכשיו, או הושהה מהעוזר. */
    static boolean outside() {
        try {
            return NowPlaying.outside();
        } catch (Throwable e) {
            return false;
        }
    }

    static boolean paused() {
        try {
            return Capture.isPaused();
        } catch (Throwable e) {
            return false;
        }
    }

    /** "השיר הבא" / "השיר הקודם" כשלא מתנגן כלום אצל העוזר. */
    private static Reply notPlaying(String which) {
        return new Reply("אין שיר " + which + ": כרגע לא מתנגן שיר אצלי. אפשר לבקש למשל \"תנגן שירים של ...\".");
    }
    static final String PLAY_PAUSE = ">pause";
    static final String PLAY_RESUME = ">resume";

    /** "תפעיל את השיר X", "תנגן X", "תפעיל מוזיקה". null = לא בקשה למוזיקה. */
    Reply music(String t, String raw) {
        Matcher m;
        String q;
        t = cutPlayer(t);
        if ((m = PLAY_SONG.matcher(t)).find()) q = m.group(7).trim();
        else if ((m = PLAY_BARE.matcher(t)).find() && !t.contains("הקלטה")) q = m.group(4).trim();
        else return null;
        if (q.length() == 0 || q.matches("^(כלשהו|כלשהי|משהו|רנדומלי|אקראי|אקראית|כלשהן)$")) {
            android.content.Intent i = android.content.Intent.makeMainSelectorActivity(android.content.Intent.ACTION_MAIN,
                    android.content.Intent.CATEGORY_APP_MUSIC).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            String pkg = player();
            android.content.Intent launch = pkg.length() == 0 ? null : ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            if (launch != null) i = launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
            if (ctx.getPackageManager().resolveActivity(i, 0) == null) {
                return fail("לא מצאתי נגן מוזיקה בטלפון. אפשר לבקש שיר בשמו: \"תפעיל את השיר ...\".");
            }
            return new Reply("פותח את נגן המוזיקה").act(Action.Kind.INTENT, null, uri(i));
        }
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO"
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (android.os.Build.VERSION.SDK_INT >= 23 && !granted(perm)) {
            return needPerm("כדי למצוא שירים בטלפון צריך הרשאה לקבצי השמע.", raw, perm);
        }
        // האינדקס שבזיכרון (גם אם מתעדכן ברקע) - מחכים רק כשעוד אין אינדקס בכלל
        List<Phone.Song> hits = Phone.songsQuick(ctx, q, 6);
        if (hits == null || hits.isEmpty()) hits = findSongs(q);
        if (hits == null) return songsBusy();
        hits = Phone.present(hits);
        if (hits.isEmpty()) {
            int n = Phone.songCount();
            Reply r = fail("לא מצאתי בטלפון שיר בשם \"" + q + "\"." + (n == 0 ? " לא מצאתי בטלפון שירים בכלל. אם הם בכרטיס זיכרון, כדאי לבדוק שהוא מחובר."
                    : n == 1 ? " יש בטלפון שיר אחד בלבד." : n > 1 ? " חיפשתי בין " + n + " שירים." : ""));
            r.act(Action.Kind.ASK, "פתח את נגן המוזיקה", "תפעיל מוזיקה");
            return r;
        }
        // מילה שלא נמצאה בשיר: שואלים, לא משמיעים משהו אחר
        if (hits.get(0).miss == 0 && (hits.size() == 1 || hits.get(0).score > hits.get(1).score)) return songReply(hits.get(0));
        Reply r = new Reply("מצאתי כמה שירים. איזה להשמיע?");
        r.title = "שירים: " + q;
        // בחירה מהרשימה נפתחת בנגן שבהגדרות, כמו שיר יחיד (עד 22.12.2026 היא התנגנה תמיד בתוך העוזר - צילום 35)
        for (Phone.Song s : hits) {
            android.content.Intent app = Phone.freshId(ctx, s) > 0 ? inMusicApp(viewSong(s)) : null;
            r.choices.add(app != null ? new Action(Action.Kind.INTENT, s.label(), uri(app)) : new Action(Action.Kind.PLAY, s.label(), s.path));
        }
        // שם של זמר: כל השירים שלו בכפתור, ו"עוד שירים שלו" יודע על מי מדובר
        List<Phone.Song> of = Phone.songsBy(ctx, q, Phone.BY_ARTIST, new String[1]);
        if (of.size() >= hits.size()) {
            lastArtist = q;
            lastArtistAt = System.currentTimeMillis();
            r.act(Action.Kind.SONGS, "רשימת שירים (" + of.size() + ")", SongList.arg(Phone.BY_ARTIST, q));
            r.act(Action.Kind.ASK, "נגן את כולם", "נגן את כל השירים של " + q);
        }
        StringBuilder sp = new StringBuilder("מצאתי כמה שירים: ");
        for (int i = 0; i < hits.size() && i < 4; i++) sp.append(i > 0 ? ", " : "").append(hits.get(i).title);
        r.speech = sp + ".";
        return r;
    }

    /**
     * חיפוש שירים עם הגבלת זמן: מאגר המדיה של המערכת נחסם לפעמים בזמן סריקה (למשל מיד אחרי שנגן נפתח),
     * ואז כל הבקשות שאחרי נתקעו עד דקה. null = לא הסתיים בזמן; רשימה ריקה = אין התאמה (או שגיאה).
     */
    List<Phone.Song> findSongs(final String q) {
        final List<List<Phone.Song>> box = new ArrayList<>();
        final long t0 = System.currentTimeMillis();
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                List<Phone.Song> r;
                try {
                    r = Phone.songs(ctx, q, 6);
                } catch (Throwable e) {
                    Files.log("חיפוש שירים נכשל: " + e);
                    r = new ArrayList<>();
                }
                synchronized (box) {
                    box.add(r);
                    box.notifyAll();
                }
            }
        }, "song-search");
        th.start();
        synchronized (box) {
            long until = t0 + 8000;
            while (box.isEmpty()) {
                long w = until - System.currentTimeMillis();
                if (w <= 0) break;
                try { box.wait(w); } catch (InterruptedException e) { break; }
            }
            long ms = System.currentTimeMillis() - t0;
            if (ms > 1500) Files.log("חיפוש שירים: " + ms + "ms" + (box.isEmpty() ? " - לא הסתיים בזמן" : ""));
            return box.isEmpty() ? null : box.get(0);
        }
    }

    Reply songsBusy() {
        Reply r = fail("רשימת השירים בטלפון מתעדכנת כרגע. כדאי לנסות שוב בעוד רגע.");
        r.act(Action.Kind.ASK, "פתח את נגן המוזיקה", "תפעיל מוזיקה");
        return r;
    }

    /** מוצא אחרון: "תפעיל את X" כשאף כלל לא הבין - רק אם יש שיר מתאים בטלפון (אחרת null). */
    Reply playByNameOnly(String t) {
        Matcher m = Pattern.compile("^(תפעיל|הפעל|תפעילי|הפעילי|תשמיע|השמע|תשמיעי|השמיעי|תשים|שים|תדליק|הדלק|תדליקי)( לי)?( את)? (.{2,})$").matcher(t);
        String q;
        boolean bare = false;
        if (m.find()) {
            q = m.group(4).trim();
        } else {
            // "ראובן כהן ניגון", "ראובן כהן ניגון ישן תפעיל" - בלי פועל, או עם הפועל בסוף:
            // רק אם יש שיר שכל המילים מתאימות לו (שם האמן ושם השיר)
            q = t.replaceFirst("\\s+(תפעיל|תפעילי|תשמיע|תנגן|תדליק)( לי)?( את זה| אותו)?$", "").trim();
            int n = q.split("\\s+").length;
            if (n < 2 || n > 8) return null;
            bare = true;
        }
        String perm = android.os.Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO"
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (android.os.Build.VERSION.SDK_INT >= 23 && !granted(perm)) return null;
        // בלי פועל זו רק ניחוש אחרון לפני "לא הבנתי": לא מחכים לבניית האינדקס
        List<Phone.Song> hits = Phone.songsQuick(ctx, q, 6);
        if (hits == null && !bare) hits = findSongs(q);
        if (hits == null || hits.isEmpty()) return null;
        // "כבה פנסס", "אבא בא, אבא הלך": בלי פועל של נגינה - רק כשזה באמת שם של שיר
        if ((bare || !m.group(1).matches("תפעיל.?|הפעי?לי?|ת?שמיעי?|השמיעי|השמע|תשמיע")) && !Phone.named(hits.get(0), q)) return null;
        return music("תפעיל את השיר " + q, t);
    }

    android.content.Intent viewSong(Phone.Song s) {
        android.content.Intent i = new android.content.Intent(android.content.Intent.ACTION_VIEW);
        i.setDataAndType(android.content.ContentUris.withAppendedId(
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, Phone.freshId(ctx, s)), "audio/*");
        i.putExtra(NowPlaying.EXTRA_TITLE, s.label());
        i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION);
        return i;
    }

    Reply songReply(Phone.Song s) {
        android.content.Intent v = viewSong(s);
        trace("play_song", s.title);
        Files.log("משמיע שיר: " + s.title);
        Phone.addPlayed(ctx, s.title);
        lastSong = s.path;
        listOf = null;
        if (s.artist != null && !s.artist.startsWith("<")) {
            lastArtist = s.artist;
            lastArtistAt = System.currentTimeMillis();
        }
        android.content.Intent app = Phone.freshId(ctx, s) > 0 ? inMusicApp(v) : null;
        if (app == null) app = inMusicApp(searchSong(s)); // נגן שלא פותח קובץ מבחוץ, אבל מחפש שיר בשמו
        if (app != null) {
            // נגן ברירת המחדל מההגדרות: השיר נפתח שם
            Reply r = new Reply(s.label());
            r.title = "פותח ב" + NowPlaying.label(ctx, player());
            r.speech = "";
            r.act(Action.Kind.INTENT, null, uri(app)).act(Action.Kind.PLAY, "השמע בתוך העוזר", s.path);
            return r;
        }
        android.content.Intent open = launch(player());
        String name = open == null ? null : NowPlaying.label(ctx, player());
        Reply r = new Reply(s.label() + (player().length() == 0 ? "" : name == null ? "\nהנגן שנבחר בהגדרות לא מותקן, ולכן השיר מתנגן כאן."
                : "\n" + name + " לא מקבלת שירים מאפליקציות אחרות, ולכן השיר מתנגן כאן."));
        r.title = "משמיע שיר";
        r.speech = "";
        r.act(Action.Kind.PLAY, null, s.path).act(Action.Kind.PLAY, "עצור", "").act(Action.Kind.PLAY, "השמע שוב", s.path);
        if (name != null) r.act(Action.Kind.INTENT, "פתח את " + name, uri(open.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)));
        else if (Phone.freshId(ctx, s) > 0) r.act(Action.Kind.INTENT, "פתח בנגן", uri(v));
        return r;
    }

    private static android.content.Intent searchSong(Phone.Song s) {
        boolean by = s.artist != null && s.artist.length() > 0 && !s.artist.startsWith("<");
        android.content.Intent i = new android.content.Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                .putExtra(android.app.SearchManager.QUERY, by ? s.title + " " + s.artist : s.title)
                .putExtra(android.provider.MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/audio")
                .putExtra(android.provider.MediaStore.EXTRA_MEDIA_TITLE, s.title)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        return by ? i.putExtra(android.provider.MediaStore.EXTRA_MEDIA_ARTIST, s.artist) : i;
    }

    /** i מכוון לנגן שנבחר בהגדרות, אם נבחר ויודע לטפל בבקשה; אחרת null (= השמעה בתוך העוזר). */
    android.content.Intent inMusicApp(android.content.Intent i) {
        String pkg = player();
        if (pkg.length() == 0) return null;
        android.content.Intent c = new android.content.Intent(i).setPackage(pkg);
        try {
            return ctx.getPackageManager().resolveActivity(c, 0) != null ? c : null;
        } catch (Throwable t) {
            return null;
        }
    }

    Reply playReply(java.io.File f) {
        Reply r = new Reply(f.getName().replace(".m4a", "").replace('_', ' '));
        r.title = "משמיע הקלטה";
        r.speech = "";
        r.act(Action.Kind.PLAY, null, f.getAbsolutePath()).act(Action.Kind.PLAY, "עצור", "").act(Action.Kind.PLAY, "השמע שוב", f.getAbsolutePath());
        return r;
    }

    Reply memoList() {
        List<java.io.File> l = Capture.memos(ctx, 8);
        if (l.isEmpty()) return new Reply("אין הקלטות עדיין. אפשר לומר \"תקליט\".");
        Reply r = new Reply(l.size() == 1 ? "הקלטה אחת:" : l.size() + " הקלטות אחרונות:");
        for (java.io.File f : l) {
            r.choices.add(new Action(Action.Kind.PLAY, ago(f.lastModified()), f.getAbsolutePath()));
        }
        r.speech = r.text;
        return r;
    }

    // ----- תהילים, גימטריה, מילון -----

    Reply tehillim(String t) {
        Matcher m = Pattern.compile("(תהילים|תהלים) (פרק |מזמור )?(\\S+)$").matcher(t);
        if (m.find()) {
            String tok = m.group(3);
            boolean explicitCh = m.group(2) != null || tok.matches("\\d+") || tok.length() <= 3 || tok.contains("\"");
            int ch = explicitCh ? Tehillim.parseChapter(tok) : 0;
            if (ch > 0) {
                Reply r = lookupIn("תהלים " + Tehillim.plain(ch), null);
                if (r != null) return r;
                return fail("לא מצאתי את תהילים פרק " + Tehillim.name(ch) + " בקובצי ה-ZIM שבמכשיר. "
                        + "צריך קובץ שמכיל את התנ\"ך (למשל ויקיטקסט).");
            }
        }
        Calendar now = Calendar.getInstance();
        int dow = now.get(Calendar.DAY_OF_WEEK) - 1;
        boolean week = t.matches(".*(שבוע|שבועי).*");
        Reply r;
        int first;
        if (week) {
            String day = dayName(now);
            r = new Reply("תהילים ל" + day + " (לפי ימי השבוע):\n" + Tehillim.byWeek(dow));
            first = Tehillim.firstOfWeekDay(dow);
            r.act(Action.Kind.ASK, "לפי ימי החודש", "תהילים לפי ימי החודש");
        } else {
            HebDate h = HebDate.of(now);
            int days = HebDate.daysInMonth(h.year, h.month);
            r = new Reply("תהילים ליום " + HebDate.gematria(h.day) + " בחודש:\n" + Tehillim.byMonth(h.day, days));
            first = Tehillim.firstOfMonthDay(h.day);
            r.act(Action.Kind.ASK, "לפי ימי השבוע", "תהילים לפי ימי השבוע");
        }
        r.title = "תהילים";
        if (wiki.count(ctx) > 0) r.actions.add(0, new Action(Action.Kind.ASK, "פתח פרק " + Tehillim.name(first), "תהילים פרק " + Tehillim.plain(first)));
        return r;
    }

    Reply dictionary(String word) {
        String q = word.trim().replaceAll("^(של |המילה |הביטוי )", "").replaceAll("^[\"']|[\"']$", "").trim();
        if (q.length() == 0) return null;
        for (String src : new String[]{"wiktionary", "ויקימילון", "מילון", "dictionary"}) {
            if (!wiki.has(ctx, src)) continue;
            Reply r = lookupIn(q, src);
            if (r != null) return r;
        }
        return lookup(q, true);
    }

    /** חיפוש ערך במקור מסוים (או בכולם), כולל "המשך". null אם לא נמצא. */
    Reply lookupIn(String q, String only) {
        if (wiki.count(ctx) == 0) return null;
        Wiki.Article a = wiki.lookup(ctx, q, only);
        if (a == null) return null;
        article = a;
        articlePos = 0;
        return paragraph();
    }

    // ----- WiFi, בלוטות', אפליקציות -----

    Reply radios(String t) {
        boolean wifi = t.matches("(?i).*(וויפי|ווייפיי|וייפיי|ויפי|וואי פיי|ווי פיי|וואיפיי|wifi|wi-fi|אינטרנט אלחוטי|רשת אלחוטית|ה-?wifi).*");
        boolean bt = t.matches("(?i).*(בלוטות|בלוטוס|בלוטוט|bluetooth).*");
        if (!wifi && !bt) return null;
        boolean off = t.matches(".*(כבה|תכבה|כבי|תכבי|לכבות|נתק|תנתק|סגור|תסגור|בטל|תבטל|הפסק|תפסיק).*");
        boolean on = !off && t.matches(".*(הדלק|תדליק|הדליקי|תדליקי|הפעל|תפעיל|פתח|תפתח|חבר|תחבר|להדליק|להפעיל).*");
        String name = wifi ? "ה-WiFi" : "הבלוטות'";
        String settings = wifi ? android.provider.Settings.ACTION_WIFI_SETTINGS : android.provider.Settings.ACTION_BLUETOOTH_SETTINGS;
        boolean screen = (!on && !off) || t.contains("הגדרות");
        // מכשיר שה-WiFi חסום בו: לא מדליקים ולא פותחים. כיבוי - מותר
        String no = wifi && (on || screen) ? WifiGuard.refuse(ctx) : null;
        if (no != null) return fail(no);
        if (screen) {
            return new Reply("פותח את הגדרות " + name).act(Action.Kind.INTENT, null, uri(new android.content.Intent(settings)));
        }
        String err = wifi ? Phone.wifi(ctx, on) : Phone.bluetooth(on);
        if ("settings".equals(err)) {
            if (wifi && !on && (no = WifiGuard.refuse(ctx)) != null) return fail(no); // הכיבוי דורש את המסך החסום
            Reply r = new Reply("באנדרואיד הזה אפליקציות לא יכולות " + (on ? "להדליק" : "לכבות") + " את " + name + " - פותח את ההגדרות.");
            r.act(Action.Kind.INTENT, null, uri(new android.content.Intent(settings)));
            return r;
        }
        if (err != null) return fail(err);
        return new Reply(name + (on ? " הופעל" : " כובה"));
    }

    Reply openApp(String name) {
        String n = name.trim();
        if (n.matches("^(ה)?(הגדרות|הגדרות הטלפון|הגדרות המכשיר)$")) {
            return new Reply("פותח את ההגדרות").act(Action.Kind.INTENT, null, uri(new android.content.Intent(android.provider.Settings.ACTION_SETTINGS)));
        }
        Phone.App a;
        try {
            a = Phone.findApp(ctx, n);
        } catch (Throwable e) {
            a = null;
        }
        if (n.matches("(?:ה)?מנהל (?:ה)?קבצים") && (a == null || !a.pkg.equals(FilesApp.PKG))) {
            android.content.Intent i = Link.launch(ctx, FilesApp.PKG);
            if (i != null) return new Reply("פותח את מנהל הקבצים").act(Action.Kind.INTENT, null, uri(i));
            if (a == null) return new Reply("האפליקציה \"מנהל הקבצים\" לא מותקנת בטלפון.");
        }
        if (a == null) return null; // אולי זו בקשה אחרת (למשל ערך באנציקלופדיה)
        trace("app_open", a.label);
        Reply r = new Reply("פותח את " + a.label);
        r.act(Action.Kind.INTENT, null, uri(a.intent()));
        return r;
    }

    /**
     * "תפתח לי תפילת ערבית בתפילון": אפליקציה בסוף המשפט ועוד משהו בתוכה. אפליקציה אחרת לא חושפת מסכים פנימיים
     * (גם לא מה שהווידג'טים שלה פותחים), ולכן פותחים את האפליקציה ואומרים איך להגיע ישר לשם (17.12.2026).
     */
    Reply openAppFor(String rest) {
        String r = rest.trim().replaceFirst("^לי ", "");
        String[] w = r.split(" ");
        for (int k = Math.min(3, w.length - 1); k >= 1; k--) {
            StringBuilder tail = new StringBuilder();
            for (int i = w.length - k; i < w.length; i++) tail.append(i > w.length - k ? " " : "").append(w[i]);
            String name = tail.toString().replaceFirst("^ב(אפליקציית |אפליקציה |אפליקצית )?", "");
            if (name.equals(tail.toString()) || name.length() < 2) continue;
            StringBuilder what = new StringBuilder();
            for (int i = 0; i < w.length - k; i++) what.append(i > 0 ? " " : "").append(w[i]);
            Phone.App a;
            try {
                a = Phone.findApp(ctx, name);
            } catch (Throwable e) {
                a = null;
            }
            if (a == null) continue;
            // "פתח את <זמר> במיוזיק": הנגן הוא איפה להשמיע, לא מה לפתוח
            if (a.pkg.equals(Prefs.musicApp(ctx)) || name.matches(".*(נגן|מיוזיק|מוזיק|music|player).*") || a.pkg.matches("(?i).*(music|player).*")) {
                Reply song = Meaning.play((Assistant) this, what.toString());
                if (song != null) return song;
            }
            // רק התאמה חזקה לשם האפליקציה: מילה אחרת אחרי ב' (למשל "בבית") לא תפתח אפליקציה בטעות
            String lab = Contacts.norm(a.label).toLowerCase(java.util.Locale.ROOT), q = Contacts.norm(name);
            if (q.length() < 3 || !(lab.startsWith(q) || q.startsWith(lab))) continue;
            trace("app_open", a.label);
            Reply out = new Reply("פותח את " + a.label + ". את \"" + what + "\" אני לא יכול לבחור בתוכה: אפליקציה אחרת"
                    + " לא מאפשרת לפתוח מבחוץ מסך מסוים. אם היא מציעה קיצור דרך, אפשר להוסיף אותו בהגדרות > פקודות ומאקרו > פקודות שלי"
                    + " ולקרוא לו \"" + what + "\".");
            out.speech = "פותח את " + a.label;
            out.act(Action.Kind.INTENT, null, uri(a.intent()));
            return out;
        }
        return null;
    }

    Reply shopping(String t, String raw) {
        if (!t.contains("רשימ") && !t.contains("קניות") && !t.startsWith("קניתי")) return null; // efrul-port: typo - "תרשום ביצים לקניות"
        String s = soft(raw);
        Matcher m;
        try {
            // רשימה חדשה עם פריטים: "תעשה לי רשימה: שני לחם, תבנית ביצים, גבינה"
            if ((m = Pattern.compile("^(תיצור|צור|תכין|הכן|תעשה|עשה|תפתח|פתח|תרשום|רשום|תכתוב|כתוב)( לי)? " + LIST
                    + "( חדשה)?( של| עם| ב)?\\s+(.+)$").matcher(s)).find()) {
                List<String> items = ShoppingList.split(m.group(6));
                shop.replace(items);
                return showList("רשימה חדשה");
            }
            // "תפתח את רשימת הקניות", "הרשימה תפתח": זו שיש, לא חדשה
            if (t.matches("^(תפתח|פתח|תפתחי|פתחי)( לי)?( את)? (רשימת הקניות|הרשימה)$")) return showList(null);
            // רשימה חדשה ריקה
            if (t.matches("^(תיצור|צור|תכין|הכן|תעשה|עשה|תפתח|פתח|תתחיל|התחל)( לי)? " + LIST + "( חדשה)?$")) {
                List<String> old = shop.items();
                if (!old.isEmpty() && !t.endsWith("חדשה")) {
                    Reply r = new Reply("כבר יש רשימת קניות עם " + old.size() + " פריטים.\n"
                            + "אפשר להציג אותה, להתחיל רשימת קניות חדשה, או רשימה רגילה שבה כל משפט הוא שורה (\"רשימה חדשה\").");
                    r.act(Action.Kind.ASK, "הצג", "הצג את רשימת הקניות").act(Action.Kind.ASK, "רשימת קניות חדשה", "צור רשימת קניות חדשה")
                            .act(Action.Kind.ASK, "רשימה רגילה", "רשימה חדשה");
                    return r;
                }
                shop.replace(new ArrayList<String>());
                Reply r = new Reply("אפשר להוסיף, למשל: \"תוסיף ביצים לרשימת הקניות\".");
                r.title = "נוצרה רשימת קניות";
                r.speech = "יצרתי רשימת קניות. מה להוסיף?";
                return r;
            }
            // הוספה: "תוסיף ביצים לרשימת הקניות" / "תוסיף לרשימה ביצים וחלב"
            String verbs = "^(תוסיף|הוסף|תוסיפי|הוסיפי|תכניס|הכנס|תרשום|רשום|תרשמי|שים|תשים)( את)?";
            String LIST = "(רשימת הקניות|רשימת קניות|הרשימה|רשימה|הקניות|קניות)"; // efrul-port: typo - גם "תרשום ביצים לקניות"
            String what = null;
            if ((m = Pattern.compile(verbs + "\\s+(.+?)\\s+(אל |ל-|ל)" + LIST + "$").matcher(s)).find()) what = m.group(3);
            else if ((m = Pattern.compile(verbs + "\\s+(אל |ל-|ל)" + LIST + "\\s+(.+)$").matcher(s)).find()) what = m.group(5);
            if (what != null) {
                List<String> added = shop.add(ShoppingList.split(what));
                int n = shop.items().size();
                Reply r = new Reply(added.isEmpty() ? "כבר ברשימה." : "נוסף: " + join(added, ", "));
                r.title = "רשימת קניות (" + n + ")";
                r.speech = added.isEmpty() ? "זה כבר ברשימה" : "הוספתי " + join(added, ", ");
                r.act(Action.Kind.ASK, "הצג רשימה", "הצג את רשימת הקניות");
                return r;
            }
            // הסרה: "תמחק חלב מהרשימה", "קניתי ביצים"
            String rem = null;
            if ((m = Pattern.compile("^(תמחק|מחק|תסיר|הסר|תוריד|הורד)( את)?\\s+(.+?)\\s+מ(ה)?" + LIST + "$").matcher(t)).find()) rem = m.group(3);
            else if ((m = Pattern.compile("^קניתי( את)?\\s+(.+)$").matcher(t)).find()) rem = m.group(2);
            if (rem != null) {
                List<String> parts = ShoppingList.split(rem);
                List<String> gone = new ArrayList<>();
                for (String p : parts) {
                    String x = shop.remove(p);
                    if (x != null) gone.add(x);
                }
                if (gone.isEmpty()) return new Reply("לא מצאתי את זה ברשימת הקניות.");
                Reply r = new Reply("הוסר: " + join(gone, ", "));
                r.title = "רשימת קניות (" + shop.items().size() + ")";
                return r;
            }
            // ניקוי
            if (t.matches("^(נקה|תנקה|מחק|תמחק|רוקן|תרוקן|אפס|תאפס)( את)?( כל)? (רשימת הקניות|רשימת קניות|הרשימה)$")) {
                shop.clear();
                return new Reply("רשימת הקניות רוקנה (עותק אחרון נשמר ב-shopping.bak.txt).");
            }
            // הצגה
            if (t.matches(".*(רשימת הקניות|רשימת קניות|ברשימה|הרשימה).*")) return showList(null);
        } catch (java.io.IOException e) {
            Reply r = new Reply("לא הצלחתי לשמור את הרשימה: " + Files.why(e));
            r.error = true;
            return r;
        }
        return null;
    }

    Reply showList(String title) {
        List<String> items = shop.items();
        if (items.isEmpty()) {
            Reply r = new Reply("רשימת הקניות ריקה. אפשר לומר \"תוסיף חלב לרשימת הקניות\".");
            r.title = title;
            return r;
        }
        StringBuilder sb = new StringBuilder(), plain = new StringBuilder("רשימת קניות:\n");
        for (int i = 0; i < items.size(); i++) {
            sb.append(i + 1).append(". ").append(items.get(i)).append('\n');
            plain.append("- ").append(items.get(i)).append('\n');
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = (title != null ? title + " - " : "") + "רשימת קניות (" + items.size() + ")";
        r.speech = "ברשימה: " + join(items, ", ");
        String txt = plain.toString().trim();
        r.act(Action.Kind.COPY, "העתק", txt).act(Action.Kind.SHARE, "שתף", txt).act(Action.Kind.SAVE_FILE, "שמור כקובץ", txt);
        return r;
    }

    // ---------- זמני היום ----------

    Zmanim.City city() {
        return Zmanim.city(Prefs.city(ctx));
    }

    Reply zmanim(String t) {
        int off = DayRef.offset(t);
        // כניסת ויציאת שבת
        if (t.matches(".*(הדלקת נרות|כניסת שבת|כניסת השבת|נכנסת שבת|נכנסת השבת|מתי שבת(?! (יוצאת|נגמרת|מסתיימת))).*")) return shabbat(true, NEXT_SHABBAT.matcher(t).find());
        if (t.matches(".*(יציאת שבת|יציאת השבת|מוצאי שבת|צאת שבת|יוצאת שבת|יוצאת השבת|שבת יוצאת|מוצ\"ש).*")) return shabbat(false, NEXT_SHABBAT.matcher(t).find());
        Calendar day = Calendar.getInstance();
        day.add(Calendar.DAY_OF_MONTH, off);
        String when = DayRef.label(off), again = off == 0 ? "זמני היום" : off == 1 ? "זמני מחר" : "זמני " + when.replaceFirst("^ב", "").replaceFirst(" \\(.*", "");
        if (t.matches(".*(זמני היום|זמני תפילה|זמני התפילה|זמנים להיום|זמני מחר|כל הזמנים|לוח זמנים).*|(?:מה )?(?:ה)?זמנים? (?:של |ל|ב)?(?:יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי)|שבת|מחרתיים)|(?:מה )?זמני (?:יום (?:ראשון|שני|שלישי|רביעי|חמישי|שישי)|(?:ה)?שבת|מחרתיים)")) {
            return zmanimList(day, when);
        }
        // חצות הלילה = 12 שעות אחרי חצות היום (באמצע בין השקיעה לנץ). קודם "חצות הלילה" ענה "חצות היום" (צילום 3)
        if (t.matches(".*חצות (ה)?לילה.*|.*חצות בלילה.*|.*לילה.*חצות.*") && !t.matches("^(מה זה|מה זאת|מה פירוש|מה הפירוש).*")) {
            Zmanim.City c = city();
            int[] z = Zmanim.of(day, c);
            if (z == null) return new Reply("לא ניתן לחשב את הזמנים למיקום הזה.");
            String night = off == 0 ? "הלילה" : when + " בלילה";
            Reply r = new Reply("חצות הלילה " + night + ": " + Zmanim.hm(z[Zmanim.CHATZOT] + 720));
            r.title = c.name;
            r.speech = "חצות הלילה " + night + " ב" + Zmanim.hm(z[Zmanim.CHATZOT] + 720);
            r.act(Action.Kind.ASK, "כל " + again, again);
            return r;
        }
        int idx = -1, len = 0;
        for (String[] kw : ZMAN_WORDS) {
            if (kw[0].length() > len && t.contains(kw[0])) {
                idx = Integer.parseInt(kw[1]);
                len = kw[0].length();
            }
        }
        if (idx < 0) return null;
        // "קרא רבינו תם על ברכות" - הספר, לא הזמן
        if (idx == Zmanim.TZEIT_RT && t.matches(".*רבי?נ?ו? ?תם על .*|^(קרא|תקרא|פתח|תפתח|חפש|תחפש) .*")) return null;
        // "מה זה שקיעה" - שאלה על המושג, לא על הזמן
        if (t.matches("^(מה זה|מה זאת|מי זה|מה פירוש|מה הפירוש).*")) return null;
        Zmanim.City c = city();
        int[] z = Zmanim.of(day, c);
        if (z == null) return new Reply("לא ניתן לחשב את הזמנים למיקום הזה.");
        StringBuilder sb = new StringBuilder();
        // ק"ש ותפילה - שתי השיטות לפי סדר הזמנים: מג"א (המוקדם) ואחריו גר"א
        if (idx == Zmanim.SHMA_MGA) idx = Zmanim.SHMA;
        if (idx == Zmanim.TFILA_MGA) idx = Zmanim.TFILA;
        int mga = idx == Zmanim.SHMA ? Zmanim.SHMA_MGA : idx == Zmanim.TFILA ? Zmanim.TFILA_MGA : -1;
        if (mga >= 0) {
            sb.append(Zmanim.NAMES[mga]).append(" ").append(when).append(": ").append(Zmanim.hm(z[mga]));
            sb.append("\n").append(Zmanim.NAMES[idx]).append(" ").append(when).append(": ").append(Zmanim.hm(z[idx]));
        } else {
            sb.append(Zmanim.NAMES[idx]).append(" ").append(when).append(": ").append(Zmanim.hm(z[idx]));
        }
        if (idx == Zmanim.TZEIT) sb.append("\n").append(Zmanim.NAMES[Zmanim.TZEIT_RT]).append(": ").append(Zmanim.hm(z[Zmanim.TZEIT_RT]));
        Reply r = new Reply(sb.toString());
        r.title = c.name;
        if (mga >= 0) {
            r.speech = (idx == Zmanim.SHMA ? "סוף זמן קריאת שמע " : "סוף זמן תפילה ") + when + ": לפי המגן אברהם ב"
                    + Zmanim.hm(z[mga]) + ", ולפי הגר\"א ב" + Zmanim.hm(z[idx]) + ".";
        } else {
            r.speech = Zmanim.NAMES[idx].replaceAll("\\(.*\\)", "") + " " + when + " ב" + Zmanim.hm(z[idx]);
            // היום: כמה זמן עבר / נשאר ("לפני כמה זמן הייתה השקיעה")
            if (off == 0) {
                Calendar now = Calendar.getInstance();
                int diff = z[idx] - (now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE));
                if (diff != 0 && Math.abs(diff) <= 12 * 60) {
                    String rel = AssistantLinks.leftText(Math.abs(diff) * 60000L);
                    rel = diff > 0 ? "בעוד " + rel : "לפני " + rel;
                    r.text = r.text + " (" + rel + ")";
                    r.speech = r.speech + ", " + rel;
                }
            }
            r.hero(Zmanim.hm(z[idx]), r.text.replace(": " + Zmanim.hm(z[idx]), "")); // efrul-port: design
        }
        r.act(Action.Kind.ASK, "כל " + again, again);
        return r;
    }

    Reply zmanimList(Calendar day, String when) {
        Zmanim.City c = city();
        int[] z = Zmanim.of(day, c);
        if (z == null) return new Reply("לא ניתן לחשב את הזמנים למיקום הזה.");
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < z.length; i++) sb.append(Zmanim.NAMES[i]).append(": ").append(Zmanim.hm(z[i])).append("\n");
        sb.append("חצות הלילה: ").append(Zmanim.hm(z[Zmanim.CHATZOT] + 720)).append("\n");
        sb.append("(חישוב אסטרונומי בגובה פני הים - לא תחליף ללוח מוסמך)");
        Reply r = new Reply(sb.toString());
        r.title = "זמני " + when.replaceFirst("^ב", "") + " - " + c.name;
        r.speech = "זמני " + when.replaceFirst("^ב", "") + " ב" + c.name + ": הנץ " + Zmanim.hm(z[Zmanim.NETZ])
                + ", סוף זמן קריאת שמע לפי הגר\"א " + Zmanim.hm(z[Zmanim.SHMA])
                + ", שקיעה " + Zmanim.hm(z[Zmanim.SHKIA]) + ", צאת הכוכבים " + Zmanim.hm(z[Zmanim.TZEIT]);
        return r;
    }

    /** enter: הדלקת נרות ביום שישי הקרוב; אחרת: יציאת שבת. */
    private static final Pattern NEXT_SHABBAT = Pattern.compile("(?:^| )[בהל]?שבת הבאה(?: |$)|(?:^| )ב?שבוע הבא(?: |$)");

    /** next: "השבת הבאה" = זו שאחרי הקרובה, כמו בפרשה. */
    Reply shabbat(boolean enter, boolean next) {
        Zmanim.City c = city();
        Calendar d = Calendar.getInstance();
        int target = enter ? Calendar.FRIDAY : Calendar.SATURDAY;
        while (d.get(Calendar.DAY_OF_WEEK) != target) d.add(Calendar.DAY_OF_MONTH, 1);
        if (next) d.add(Calendar.DAY_OF_MONTH, 7);
        int[] z = Zmanim.of(d, c);
        if (z == null) return new Reply("לא ניתן לחשב את הזמנים למיקום הזה.");
        String date = HebDate.of(d).toString();
        Reply r;
        if (enter) {
            int mins = Zmanim.candleMinutes(c, Prefs.candles(ctx));
            String candle = Zmanim.hm(z[Zmanim.SHKIA] - mins);
            r = new Reply("הדלקת נרות: " + candle + " (" + mins + " דקות לפני השקיעה)\nשקיעה: " + Zmanim.hm(z[Zmanim.SHKIA])
                    + "\nערב שבת, " + date);
            r.speech = "הדלקת נרות ב" + c.name + " בשעה " + candle;
        } else {
            r = new Reply("צאת השבת: " + Zmanim.hm(z[Zmanim.TZEIT]) + "\nלרבנו תם: " + Zmanim.hm(z[Zmanim.TZEIT_RT])
                    + "\nשבת, " + date);
            r.speech = "צאת השבת ב" + c.name + " בשעה " + Zmanim.hm(z[Zmanim.TZEIT]) + ", ולרבנו תם " + Zmanim.hm(z[Zmanim.TZEIT_RT]);
        }
        r.title = c.name;
        return r;
    }

    Reply holiday(Holidays.Holiday h, String t) {
        long today = HebDate.rdOf(Calendar.getInstance());
        // "מתי היה ראש השנה הקודם" - המופע שכבר עבר
        if (t.matches(".*(?<![א-ת])(היה|היתה|הייתה|הקודם|הקודמת|שעבר|שעברה|האחרון|האחרונה)(?![א-ת]).*")) {
            long p = Holidays.prev(h, today);
            Calendar pc = HebDate.toCalendar(p);
            long ago = today - p;
            Reply r = new Reply(h.name + " הקודם: " + dayName(pc) + ", " + HebDate.of(pc) + "\n" + gregText(pc)
                    + "\nלפני " + ago + " ימים");
            r.speech = h.name + " הקודם היה ב" + dayName(pc) + ", " + HebDate.of(pc) + ", לפני " + ago + " ימים.";
            return r;
        }
        long s = Holidays.next(h, today);
        Calendar c = HebDate.toCalendar(s);
        long left = s - today;
        StringBuilder sb = new StringBuilder();
        String speech;
        if (left <= 0) {
            int dayNo = (int) (today - s) + 1;
            sb.append(h.days > 1 ? "היום היום ה-" + dayNo + " של " + h.name : "היום " + h.name);
            speech = sb.toString();
        } else {
            sb.append(h.name).append(": ").append(dayName(c)).append(", ").append(HebDate.of(c)).append("\n").append(gregText(c));
            sb.append("\n").append(left == 1 ? "מחר" : "בעוד " + left + " ימים");
            if (h.evening) sb.append(" (מתחיל בערב שלפני)");
            if (h.name.equals("חנוכה")) sb.append("\nהדלקת נר ראשון: ").append(dayName(HebDate.toCalendar(s - 1))).append(" בערב");
            speech = h.name + " יחול ב" + dayName(c) + ", " + HebDate.of(c) + ", " + (left == 1 ? "מחר" : "בעוד " + left + " ימים");
        }
        Reply r = new Reply(sb.toString());
        r.speech = speech;
        return r;
    }

    Reply omer() {
        Calendar now = Calendar.getInstance();
        long today = HebDate.rdOf(now);
        // אחרי השקיעה סופרים כבר את היום הבא
        boolean night = false;
        int[] z = Zmanim.of(now, city());
        if (z != null) {
            int mins = now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE);
            night = mins >= z[Zmanim.SHKIA];
        }
        int n = Holidays.omer(night ? today + 1 : today);
        if (n == 0) {
            int y = HebDate.yearOf(today);
            long first = HebDate.rdOf(y, HebDate.nisan(y), 16);
            if (first <= today) first = HebDate.rdOf(y + 1, HebDate.nisan(y + 1), 16);
            return new Reply("עכשיו לא בימי ספירת העומר. הספירה מתחילה במוצאי יום ראשון של פסח (בעוד "
                    + (first - today) + " ימים).");
        }
        String txt = (night ? "הלילה סופרים: " : "היום ") + Holidays.omerText(n);
        Reply r = new Reply(txt);
        r.title = "ספירת העומר";
        return r;
    }

    Reply roshChodesh() {
        long today = HebDate.rdOf(Calendar.getInstance());
        long[] rc = Holidays.nextRoshChodesh(today);
        if (rc == null) return new Reply("לא הצלחתי לחשב.");
        String month = HebDate.monthName((int) rc[2], (int) rc[3]);
        Calendar a = HebDate.toCalendar(rc[0]);
        StringBuilder sb = new StringBuilder("ראש חודש " + month + ": ");
        if (rc[1] == 2) {
            Calendar b = HebDate.toCalendar(rc[0] + 1);
            sb.append(dayName(a)).append(" ו").append(dayName(b).replace("יום ", ""));
        } else {
            sb.append(dayName(a));
        }
        sb.append("\n").append(gregText(a));
        long left = rc[0] - today;
        if (left == 0) sb.append("\nהיום");
        else if (left < 0) sb.append("\nהיום (היום השני)");
        else sb.append("\n").append(left == 1 ? "מחר" : "בעוד " + left + " ימים");
        return new Reply(sb.toString());
    }

    // ---------- טלפון ----------

    Reply battery() {
        int[] b = Device.battery(ctx);
        if (b == null) return new Reply("לא הצלחתי לקרוא את מצב הסוללה.");
        Reply r = new Reply("הסוללה: " + b[0] + "%" + (b[1] == 1 ? " (בטעינה)" : ""));
        r.speech = "הסוללה ב-" + b[0] + " אחוז" + (b[1] == 1 ? ", בטעינה" : "");
        r.hero(b[0] + "%", "הסוללה · " + (b[1] == 1 ? "בטעינה" : b[0] <= 15 ? "כדאי לחבר למטען" : "לא בטעינה")); // efrul-port: design
        return r;
    }

    Reply torch(boolean on) {
        String err = Device.torch(ctx, on);
        if (err != null) {
            // אין גישה ישירה לנורה - אולי יש במכשיר אפליקציית פנס
            Phone.App a = null;
            if (on) try { a = Phone.findApp(ctx, "פנס"); } catch (Throwable ignored) { }
            if (a != null && a.label.matches("(?i).*(?:פנס|flash|torch).*")) { // "פנקס" דומה ל"פנס"
                return new Reply("פותח את " + a.label).act(Action.Kind.INTENT, null, uri(a.intent()));
            }
            Reply r = new Reply(err.startsWith("אין פנס")
                    ? "אין לי גישה לפנס במכשיר הזה. אפשר להדליק אותו במקש או בתפריט של הטלפון עצמו."
                    : err);
            r.error = true;
            return r;
        }
        Reply r = new Reply(on ? "הפנס דולק" : "הפנס כבוי");
        if (on) r.act(Action.Kind.ASK, "כבה פנס", "כבה פנס");
        return r;
    }

    private static final Pattern FOR_TIME = Pattern.compile("(?:^| )(?:ל(?:חצי |רבע )?שעה|לשעתיים|ל-?\\S+ (?:דקות|שעות)|עד (?:ה?שעה |מחר|הבוקר|הערב|ש|ב?-?\\d).*)(?= |$)");

    Reply ringer(int mode) {
        String err = Device.ringer(ctx, mode);
        if ("dnd".equals(err)) {
            Reply r = new Reply("כדי להשתיק צריך לאשר לאפליקציה גישה ל\"נא לא להפריע\" (פעם אחת).");
            r.error = true;
            r.act(Action.Kind.OPEN, "פתח הגדרות", "android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS");
            return r;
        }
        if (err != null) {
            Reply r = new Reply(err);
            r.error = true;
            return r;
        }
        if (mode == android.media.AudioManager.RINGER_MODE_SILENT) return new Reply("הטלפון במצב שקט" + (FOR_TIME.matcher(said).find() ? ".\nלהחזיר את הצלצול לבד אחרי זמן אני לא יודע. כשתרצה, אפשר לומר \"תפעיל צלצול\"." : ""));
        if (mode == android.media.AudioManager.RINGER_MODE_VIBRATE) return new Reply("הטלפון במצב רטט");
        return new Reply("הצלצול הופעל");
    }

    // ---------- efrul-port: skills - עוצמה למספר, בהירות ----------

    /** "50", "חמישים", "50 אחוז" -> 50; לא מספר -> null. */
    static Integer pctOf(String x) {
        x = x.replaceAll("( אחוזים| אחוז|%)$", "").trim();
        x = x.replaceAll("^(ל|ב|על |עד )(?=\\S)", "").trim(); // "לחמישים", "בחמישים אחוז"
        if (x.matches("\\d{1,3}")) return Integer.parseInt(x);
        String[] w = x.split("\\s+");
        HebNum.Num n = HebNum.parse(w, 0);
        return n != null && n.words == w.length ? n.value : null;
    }

    private static final Pattern VOL_SET = Pattern.compile("^(?:(?:תשים|שים|תכוון|כוון|תקבע|קבע|תעלה|העלה|תוריד|הורד|תעביר|העבר|תגביר|תנמיך)(?: לי)?(?: את)? )?"
            + "(?:ה)?(ווליום|עוצמה|עוצמת (?:ה)?(?:קול|צלצול|השמע|מוזיקה)|קול|צלצול)(?: (?:על|עד|ל-?|ב-?)| ל-?| ב-?)? ?(\\S+(?: \\S+){0,2})$");

    /** "ווליום על 50", "עוצמת קול 30 אחוז", "תעלה את הווליום ל-80". */
    Reply volumeTo(String t) {
        Matcher m = VOL_SET.matcher(t);
        if (!m.find()) return null;
        String w = m.group(2).replaceFirst("^(ל-?|ב-?|על |עד )", "");
        Integer p = pctOf(w);
        if (p == null || p > 100) return null;
        boolean ring = m.group(1).contains("צלצול");
        int stream = ring ? android.media.AudioManager.STREAM_RING : android.media.AudioManager.STREAM_MUSIC;
        int pct = Device.volumeSet(ctx, stream, p);
        volumeAt = System.currentTimeMillis();
        volumeRing = ring;
        Reply r = new Reply((ring ? "עוצמת הצלצול: " : "עוצמת הקול: ") + pct + "%");
        r.act(Action.Kind.ASK, "חזק יותר", "תגביה").act(Action.Kind.ASK, "חלש יותר", "תנמיך");
        return r;
    }

    /** "תגביר את הבהירות", "בהירות 50", "בהירות מקסימלית", "המסך חשוך מדי". null = לא בקשה לשנות בהירות. */
    Reply brightness(String t) {
        if (!t.matches(".*(בהירות|תאורת (ה)?מסך|(ה)?אור (של |ב)(ה)?מסך|אור המסך|המסך (חשוך|כהה|בהיר|מסנוור)|תחשיך את המסך|תבהיר את המסך|תעמעם( את)? (ה)?מסך).*")) return null;
        int pct = 0, dir;
        Matcher m = Pattern.compile("(?:בהירות|תאורת)(?: (?:ה)?מסך)?(?: (?:על|עד|ל-?|ב-?))? ?(\\d{1,3}%?(?: אחוז(?:ים)?)?|[א-ת]+(?: [א-ת]+){0,3})$").matcher(t);
        if (m.find() && pctOf(m.group(1)) != null && pctOf(m.group(1)) <= 100) {
            dir = 0;
            pct = pctOf(m.group(1));
        } else if (t.matches(".*(מקסימלית|מקסימום|מלאה|הכי חזקה|הכי בהירה|למקסימום).*")) {
            dir = 0;
            pct = 100;
        } else if (t.matches(".*(מינימלית|מינימום|הכי חלשה|הכי נמוכה|למינימום).*")) {
            dir = 0;
            pct = 5;
        } else if (t.matches(".*(תנמיך|הנמך|תוריד|הורד|פחות|בהיר מדי|מסנוור|תחשיך|להנמיך|תעמעם|החלש|תחליש|להחליש|חלש|להוריד).*")) {
            dir = -1;
        } else if (t.matches(".*(תגביר|הגבר|תעלה|העלה|יותר|חשוך|כהה|תבהיר|להגביר|תגביה|חזק|תחזק|לחזק|להעלות).*")) {
            dir = 1;
        } else if (t.matches("^(מה |כמה )?(ה)?בהירות( של)?( (ה)?מסך)?$")) {
            Reply r = new Reply("לשנות את הבהירות של המסך?");
            r.title = "בהירות המסך";
            return r.act(Action.Kind.ASK, "בהיר יותר", "תגביר את הבהירות").act(Action.Kind.ASK, "כהה יותר", "תנמיך את הבהירות");
        } else {
            return null;
        }
        int now = Device.brightness(ctx, pct, dir);
        if (now < 0) {
            Reply r = fail("כדי לשנות את הבהירות צריך לאשר לעוזר \"שינוי הגדרות מערכת\" בהגדרות.");
            if (android.os.Build.VERSION.SDK_INT >= 23) {
                android.content.Intent i = new android.content.Intent("android.settings.action.MANAGE_WRITE_SETTINGS",
                        android.net.Uri.parse("package:" + ctx.getPackageName())).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
                r.act(Action.Kind.INTENT, "פתח את ההגדרה", uri(i));
            }
            return r;
        }
        Reply r = new Reply("בהירות המסך: " + now + "%");
        r.act(Action.Kind.ASK, "בהיר יותר", "תגביר את הבהירות").act(Action.Kind.ASK, "כהה יותר", "תנמיך את הבהירות");
        return r;
    }

    Reply volume(String t, int dir) {
        boolean ring = t.contains("צלצול");
        int stream = ring ? android.media.AudioManager.STREAM_RING : android.media.AudioManager.STREAM_MUSIC;
        int pct = Device.volume(ctx, stream, dir);
        volumeAt = System.currentTimeMillis();
        volumeDir = dir > 0 ? 1 : -1;
        volumeRing = ring;
        Reply r = new Reply((ring ? "עוצמת הצלצול: " : "עוצמת הקול: ") + pct + "%");
        r.act(Action.Kind.ASK, "חזק יותר", "תגביה").act(Action.Kind.ASK, "חלש יותר", "תנמיך");
        return r;
    }

    // ---------- מחשבון ----------

    /** רשימת שמות וסכומים שהודבקה, עם בקשה לסכום או בלעדיה. null = לא רשימה כזו. */
    Reply pastedList(String raw) {
        Calc.Sum s = Calc.list(raw);
        if (s == null) return null;
        Reply r = sumReply(s.items);
        StringBuilder b = new StringBuilder(r.text);
        if (!s.unsure.isEmpty()) b.append("\nיש סימן שאלה ליד: ").append(join(s.unsure, ", ")).append(". הסכום שם נספר.");
        if (!s.none.isEmpty()) b.append("\nלא נספר, כי אין סכום: ").append(join(s.none, ", ")).append('.');
        r.text = b.toString();
        if (!s.unsure.isEmpty() || !s.none.isEmpty()) r.speech += ". יש ברשימה שורות לא ברורות, והן כתובות בסוף";
        return r;
    }

    /** "חשב לי את הסכום הכולל: אבא 60 אמא 35" - כל פריט בשורה, וסך הכל. null = אין מספרים. */
    Reply sumList(String body) {
        List<Calc.Item> items = Calc.items(body);
        if (items.isEmpty()) return null;
        boolean labels = false;
        for (Calc.Item i : items) if (i.label.length() > 0) labels = true;
        // "150 + 142 - 20" בלי שמות: תרגיל רגיל
        if (!labels && body.matches("(?s).*(\\d\\s*[-*/×÷]\\s*\\d|כפול|חלקי|לחלק|פחות|מינוס).*")) {
            Reply c = calc(body.replace('\n', ' '));
            if (c != null) return c;
        }
        return sumReply(items);
    }

    private Reply sumReply(List<Calc.Item> items) {
        double total = 0;
        StringBuilder sb = new StringBuilder();
        for (Calc.Item i : items) {
            total += i.value;
            sb.append("• ").append(i.label.length() > 0 ? i.label + ": " : "").append(Calc.grouped(i.value)).append('\n');
        }
        String sum = Calc.grouped(total);
        sb.append("סך הכל: ").append(sum);
        Reply r = new Reply(sb.toString());
        r.secret = true;
        r.title = "סכום כולל (" + items.size() + (items.size() == 1 ? " פריט)" : " פריטים)");
        r.speech = "סך הכל " + Calc.format(total).replace("-", "מינוס ");
        r.hero(sum, "סך הכל");
        r.act(Action.Kind.COPY, "העתק", Calc.format(total));
        return r;
    }

    Reply calc(String expr) {
        Calc.Result c = Calc.eval(expr);
        if (c == null) return null;
        if (c.error != null) {
            Reply r = new Reply(c.error);
            r.error = true;
            return r;
        }
        String v = Calc.format(c.value);
        Reply r = new Reply(c.expr + " = " + v);
        r.speech = "התוצאה: " + v.replace("-", "מינוס ");
        r.hero(v, c.expr + " ="); // efrul-port: design
        r.act(Action.Kind.COPY, "העתק", v);
        return r;
    }

    // ---------- לוח שנה ----------

    /** days: 0 = היום, -1 = מחר, 7 = שבעת הימים הקרובים. */
    /** day = כמה ימים מהיום, count = כמה ימים (7 = השבוע, מעכשיו). */
    Reply agenda(int day, int count) {
        long from, to;
        String label;
        if (count == 7) { from = System.currentTimeMillis(); to = PhoneCalendar.dayStart(8); label = "בשבוע הקרוב"; }
        else { from = PhoneCalendar.dayStart(day); to = PhoneCalendar.dayStart(day + 1); label = DayRef.label(day); }
        List<PhoneCalendar.Event> ev;
        try {
            ev = PhoneCalendar.between(ctx, from, to);
        } catch (SecurityException e) {
            Reply r = new Reply("אין הרשאה לקרוא את לוח השנה. אפשר לאשר אותה בהגדרות האפליקציה.");
            r.error = true;
            return r;
        }
        if (ev == null) {
            Reply r = new Reply("לא נמצא לוח שנה במכשיר.");
            r.error = true;
            return r;
        }
        // תזכורות של העוזר באותו טווח
        List<Reminders.Item> rem = new ArrayList<>();
        for (Reminders.Item i : Reminders.all(ctx)) if (i.at >= from && i.at < to) rem.add(i);
        if (ev.isEmpty() && rem.isEmpty()) return new Reply("אין אירועים " + label + ".");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (PhoneCalendar.Event e : ev) {
            String when = (count == 7 ? e.day() + " " : "") + e.time();
            sb.append("• ").append(when).append(": ").append(e.title).append('\n');
            sp.append(e.allDay ? "" : "ב-" + e.time() + " ").append(e.title).append(". ");
        }
        Calendar now = Calendar.getInstance();
        for (Reminders.Item i : rem) {
            sb.append("• תזכורת ").append(i.when(now)).append(": ").append(i.text).append('\n');
            sp.append("תזכורת: ").append(i.text).append(". ");
        }
        int n = ev.size() + rem.size();
        Reply r = new Reply(sb.toString().trim());
        r.title = label + ": " + (n == 1 ? "פריט אחד" : n + " פריטים");
        r.speech = r.title + ". " + sp;
        return r;
    }

}
