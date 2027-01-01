package il.ozerishi;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** אנשי קשר, ויקיפדיה, פתקים, תזכורות, SMS, שעון מעורר וטיימר. */
abstract class AssistantPeople extends AssistantBase {

    AssistantPeople(Context c) {
        super(c);
    }


    // ---------- שעון מעורר וטיימר ----------

    static final String[] WEEK_DAYS = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
    private static final String DAY_RX = "(ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)";

    /**
     * ימי חזרה של שעון מעורר: "רק בימי ראשון", "בימי ראשון ושלישי", "כל יום", "בימי חול".
     * מחזיר [ימים כמו Calendar.SUNDAY..SATURDAY], ו-rest[0] = הטקסט בלי הביטוי. null = שעון חד-פעמי.
     */
    static List<Integer> alarmDays(String s, String[] rest) {
        rest[0] = s;
        Matcher m = Pattern.compile("(?<![א-ת])(רק |ו?גם )?(בכל יום|כל יום|בימי|ימי|בימים|ימים|ביום|בכל|כל)( ה)? ?((ו|, ?)?" + DAY_RX + "(?![א-ת])[ ,]*)+").matcher(s);
        List<Integer> days = new ArrayList<>();
        // "ביום ראשון" לבד = פעם אחת (לא חזרה); "רק ביום ראשון" / "בימי ראשון" / "כל יום ראשון" = חזרה
        if (m.find() && (!m.group(2).equals("ביום") || m.group(1) != null)) {
            Matcher d = Pattern.compile("(?<![א-ת])ו?" + DAY_RX + "(?![א-ת])").matcher(m.group());
            while (d.find()) {
                for (int i = 0; i < WEEK_DAYS.length; i++) if (WEEK_DAYS[i].equals(d.group(1)) && !days.contains(i + 1)) days.add(i + 1);
            }
            if (!days.isEmpty()) {
                rest[0] = (s.substring(0, m.start()) + " " + s.substring(m.end())).trim();
                java.util.Collections.sort(days);
                return days;
            }
        }
        if ((m = Pattern.compile("(?<![א-ת])(רק |בכל |כל |ב)?(ימי חול|ימות החול|ימי השבוע)(?![א-ת])").matcher(s)).find()) {
            for (int i = 1; i <= 6; i++) days.add(i);
        } else if ((m = Pattern.compile("(?<![א-ת])(כל יום|בכל יום|ב?כל (?:בוקר|ערב|לילה)|כל הימים|כל יום ויום)( חוץ משבת| בלי שבת)?(?![א-ת])").matcher(s)).find()) {
            for (int i = 1; i <= (m.group(2) != null ? 6 : 7); i++) days.add(i);
        } else {
            return null;
        }
        rest[0] = (s.substring(0, m.start()) + " " + s.substring(m.end())).trim();
        return days;
    }

    /** "בימי ראשון ושלישי", "כל יום", "בימי חול". */
    static String daysText(List<Integer> days) {
        if (days.size() == 7) return "כל יום";
        if (days.size() == 6 && !days.contains(7)) return "בימי חול (ראשון עד שישי)";
        StringBuilder sb = new StringBuilder(days.size() == 1 ? "בכל יום " : "בימי ");
        for (int i = 0; i < days.size(); i++) {
            if (i > 0) sb.append(i == days.size() - 1 ? " ו" : ", ");
            sb.append(WEEK_DAYS[days.get(i) - 1]);
        }
        return sb.toString();
    }

    /**
     * השעה הקרובה: "תעיר אותי כל יום בחמש" (31.12.2026: "אם עכשיו לפני 5 בערב, שיהיה 5 בערב, אם אחרי 5 בערב - שיהיה 5 בבוקר").
     * חלק יום שנאמר במקום אחר ("כל בוקר בחמש", "כל ערב בשבע") או "05:00" קובעים. said = הבקשה כולה, rest = בלי ימי החזרה.
     */
    static HebNum.When alarmTime(String said, String rest, Calendar now) {
        // ההכתבה כותבת "946" כשאומרים תשע ארבעים ושש
        rest = rest.replaceAll("(?<![\\d:.])([01]?\\d|2[0-3])([0-5]\\d)(?![\\d:.])(?! (?:דקות|שניות|שעות))", "$1:$2");
        rest = rest.replaceAll("(?<![א-ת])(?:לפנות בוקר|לפני הצהריים)(?![א-ת])", "בבוקר").replaceAll("(?<![א-ת])לפנות ערב(?![א-ת])", "בערב").replaceAll("(?<![א-ת])אחר הצהריים(?![א-ת])", "אחרי הצהריים");
        HebNum.When w = HebNum.parseWhen(rest, now, true);
        if (w == null) w = HebNum.parseWhen("ב " + rest, now, true);
        // "שבע ועשרה בבוקר": השעה נשארה בטקסט, ונקבעה שעת ברירת מחדל - מפרשים שוב, ואם עדיין לא - שואלים
        if (w != null && Understand.startsWithNumber(w.rest)) {
            w = HebNum.parseWhen(Understand.clock("ב" + rest.trim(), now), now, true);
            if (w != null && Understand.startsWithNumber(w.rest)) w = null;
        }
        if (w == null || Pattern.compile("(?<![א-ת])(?:בעוד|עוד|תוך|בתוך)(?![א-ת])").matcher(said).find()) return w;
        int h = w.at.get(Calendar.HOUR_OF_DAY);
        boolean morning = Pattern.compile("(?<![א-ת])ב?כל בוקר(?![א-ת])|(?<!\\d)0\\d[:.]\\d\\d").matcher(said).find();
        boolean evening = Pattern.compile("(?<![א-ת])ב?כל ערב(?![א-ת])").matcher(said).find(), night = Pattern.compile("(?<![א-ת])ב?כל לילה(?![א-ת])").matcher(said).find();
        boolean part = Pattern.compile("(?<![א-ת])(?:ב(?:בוקר|ערב|לילה|צהריים)|אחרי הצהריים)(?![א-ת])").matcher(rest).find();
        if (!part && (morning && h >= 12 || evening && h < 12 || night && (h > 4 && h < 12 || h > 11 && h < 17))) {
            w.at.set(Calendar.HOUR_OF_DAY, (h + 12) % 24);
            if (w.at.before(now)) w.at.add(Calendar.DAY_OF_MONTH, 1);
            Calendar early = (Calendar) w.at.clone();
            early.add(Calendar.DAY_OF_MONTH, -1);
            if (!early.before(now)) w.at.setTimeInMillis(early.getTimeInMillis());
        }
        return w;
    }

    Reply alarm(String rest) {
        Calendar now = Calendar.getInstance();
        String[] left = {rest};
        List<Integer> days = alarmDays(rest, left);
        String said = rest;
        rest = left[0].replaceAll("\\s*,\\s*|\\s*:(?!\\d\\d)\\s*", " ").trim();
        HebNum.When w = alarmTime(said, rest, now);
        // "למחר בצלו בבוקר": השעה השתבשה בהכתבה, ונשארה שעת ברירת מחדל. שואלים
        if (w != null && w.rest.matches("(?:.* )?\\S+ ב(?:בוקר|ערב|לילה|צהריים)(?: .*)?")) w = null;
        if (w == null) {
            Reply r = new Reply("לאיזו שעה? למשל: \"תעיר אותי בשש וחצי\" או \"שעון מעורר לשבע בבוקר\".");
            r.error = true;
            return r;
        }
        // "תעיר אותי ביום חמישי בשש": השעון מצלצל בשעה הקרובה, כלומר ביום אחר ממה שנאמר
        if (days == null && w.at.getTimeInMillis() - now.getTimeInMillis() > 86400000L) {
            String at = new SimpleDateFormat("H:mm", Locale.ROOT).format(w.at.getTime()), day = WEEK_DAYS[w.at.get(Calendar.DAY_OF_WEEK) - 1];
            return fail("שעון חד-פעמי אפשר לקבוע רק ל-24 השעות הקרובות. ליום רחוק יותר אפשר תזכורת, או שעון קבוע בכל שבוע: \"תעיר אותי כל יום " + day + " ב-" + at + "\".")
                    .act(Action.Kind.ASK, "תזכורת ליום " + day, "תזכיר לי ביום " + day + " ב-" + at + " לקום");
        }
        String label = w.rest.trim().replaceFirst("^(כדי |ש|ל)\\s+", "").trim();
        String hm = new SimpleDateFormat("HH:mm", Locale.ROOT).format(w.at.getTime());
        boolean tomorrow = days == null && w.at.get(Calendar.DAY_OF_YEAR) != now.get(Calendar.DAY_OF_YEAR);
        String repeat = days != null ? daysText(days) : null;
        Reply r = new Reply("שעון מעורר: " + (tomorrow ? "מחר " : "") + "ב-" + hm + (repeat != null ? " " + partOfDay(hm) + ", " + repeat : "")
                + (label.length() > 0 ? "\n" + label : ""));
        r.speech = "קובע שעון מעורר ל" + (tomorrow ? "מחר ב" : "") + hm + (repeat != null ? " " + partOfDay(hm) + ", " + repeat : "");
        StringBuilder ds = new StringBuilder();
        if (days != null) for (int d : days) ds.append(ds.length() > 0 ? "," : "").append(d);
        r.act(Action.Kind.ALARM, null, w.at.getTimeInMillis() + "|" + label + "|" + ds);
        return r;
    }

    Reply timer(String rest) {
        String s = rest.trim();
        // "טיימר אחד, זה במשך 60 דקות", "טיימר חדש 35 דקות" (יומן 17.12.2026): מילות מילוי לפני הזמן
        String bare = s.replaceFirst("^(?:(?:אחד|חדש|נוסף|זה|במשך|למשך|של|על|בבקשה|לי)[,.]?\\s+)+", "").trim();
        if (bare.length() > 0 && !bare.equals(s)) s = bare;
        String[] w = s.split("\\s+");
        if (w.length > 0 && w[0].length() > 1 && w[0].startsWith("ל") && !w[0].equals("למשך")) w[0] = w[0].substring(1);
        if (w.length > 0 && w[0].equals("למשך")) w = java.util.Arrays.copyOfRange(w, 1, w.length);
        int[] used = {0};
        int secs = w.length > 0 ? HebNum.seconds(w, 0, used) : 0;
        if (secs <= 0) {
            Reply r = new Reply("לכמה זמן? למשל: \"טיימר לעשר דקות\" או \"טיימר לרבע שעה\".");
            r.error = true;
            return r;
        }
        String len = HebNum.lengthText(secs);
        Reply r = new Reply("הטיימר הופעל ל" + len + ". כשהזמן ייגמר תופיע התראה, והעוזר יגיד שהטיימר הסתיים.");
        r.title = "טיימר: " + len;
        r.speech = "הפעלתי טיימר ל" + len + ".";
        r.act(Action.Kind.TIMER, null, secs + "|");
        r.act(Action.Kind.ASK, "התזכורות והטיימרים", "מה התזכורות");
        return r;
    }

    // ---------- SMS ----------

    Reply sms(String rest) {
        String[] w = rest.trim().split("\\s+");
        if (w.length < 2) return new Reply("מה לכתוב בהודעה? למשל: \"שלח הודעה לאבא שאני מאחר\".");
        // מספר ישיר: "שלח הודעה ל-0501234567 שאני מאחר" / "...לאפס חמש אפס... שאני מאחר"
        HebNum.Digits dg = HebNum.digits(w, 0);
        if (dg != null && dg.digits.replace("+", "").length() >= 7 && dg.words < w.length) {
            String[] body = java.util.Arrays.copyOfRange(w, dg.words, w.length);
            String num = dg.digits;
            List<String> b = new ArrayList<>(java.util.Arrays.asList(body));
            while (!b.isEmpty() && b.get(0).matches("^(הודעה|תכתוב|תכתבי|כתוב|תגיד|תגידי|ש)$")) b.remove(0);
            if (!b.isEmpty()) {
                String f = b.get(0);
                if (f.length() >= 3 && f.charAt(0) == 'ש' && "אהיתנ".indexOf(f.charAt(1)) >= 0) b.set(0, f.substring(1));
            }
            String text = join(b, " ").trim();
            if (text.length() == 0) return new Reply("מה לכתוב בהודעה?");
            pendingSmsNumber = num;
            pendingSmsName = num;
            pendingSmsText = text;
            Reply r = new Reply(text);
            r.title = "לשלוח ל-" + num + "?";
            r.speech = "לשלוח למספר " + Contacts.speakable(num) + ": " + text + "? אמור כן או לחץ שלח.";
            r.act(Action.Kind.CONFIRM, "שלח", null).act(Action.Kind.CANCEL, "ביטול", null);
            return r;
        }
        // שם איש הקשר: 1-3 המילים הראשונות - נבחר הצירוף עם ההתאמה הטובה ביותר (כינוי מההגדרות קודם)
        List<Contacts.Person> best = null;
        int bestK = 0;
        try {
            for (int k = Math.min(3, w.length - 1); k >= 1; k--) {
                String who = join(java.util.Arrays.asList(w).subList(0, k), " ");
                String mapped = nick(who);
                List<Contacts.Person> p = Contacts.find(ctx, mapped, 4);
                if (!p.isEmpty() && !mapped.equals(who)) {
                    // כינוי מפורש גובר על כל התאמה מקורבת
                    best = p;
                    bestK = k;
                    break;
                }
                if (p.isEmpty()) continue;
                if (best == null || p.get(0).score > best.get(0).score) {
                    best = p;
                    bestK = k;
                }
            }
        } catch (SecurityException e) {
            Reply r = new Reply("אין הרשאה לקרוא את אנשי הקשר. אפשר לאשר אותה בהגדרות האפליקציה.");
            r.error = true;
            return r;
        }
        if (best == null) {
            Reply r = new Reply("לא מצאתי איש קשר בשם \"" + w[0] + "\".");
            r.error = true;
            return r;
        }
        List<String> body = new ArrayList<>(java.util.Arrays.asList(w).subList(bestK, w.length));
        // "הודעה", "תכתוב לו", "תגיד לו" אחרי השם
        while (!body.isEmpty() && body.get(0).matches("^(הודעה|תכתוב|תכתבי|כתוב|תגיד|תגידי|ותגיד|ותכתוב|לו|לה|ש)$")) body.remove(0);
        if (!body.isEmpty()) {
            String f = body.get(0);
            // "שאני מאחר" -> "אני מאחר"
            if (f.length() >= 3 && f.charAt(0) == 'ש' && "אהיתנ".indexOf(f.charAt(1)) >= 0) body.set(0, f.substring(1));
        }
        String text = join(body, " ").trim();
        if (text.length() == 0) return new Reply("מה לכתוב בהודעה?");
        if (best.size() > 1 && best.get(0).score == best.get(1).score) {
            Reply r = new Reply("למי לשלוח?");
            for (Contacts.Person p : best) r.choices.add(new Action(Action.Kind.ASK, p.name, "שלח הודעה ל" + p.name + " " + text));
            return r;
        }
        Contacts.Person p = best.get(0);
        pendingSmsNumber = p.numbers.get(0);
        pendingSmsName = p.name;
        pendingSmsText = text;
        Reply r = new Reply(text);
        r.title = "לשלוח ל" + p.name + "?";
        r.speech = "לשלוח ל" + p.name + ": " + text + "? אמור כן או לחץ שלח.";
        r.act(Action.Kind.CONFIRM, "שלח", null).act(Action.Kind.CANCEL, "ביטול", null);
        return r;
    }

    /** efrul-port: whatsapp - האם השם הוא איש קשר (או כינוי) מוכר. */
    boolean knowsContact(String name) {
        try {
            Reply[] err = {null};
            return !people(name, err).isEmpty();
        } catch (Throwable e) {
            return false;
        }
    }

    /** יש איש קשר שהמילים האלה כתובות בשמו, לא רק נשמעות דומה ("מטה" / "משה"). */
    boolean namesContact(String name) {
        try {
            Reply[] err = {null};
            for (Contacts.Person p : people(name, err)) if ((" " + Commands.key(p.name) + " ").contains(" " + Commands.key(name) + " ")) return true;
        } catch (Throwable ignored) { } // אין הרשאה
        return false;
    }

    // efrul-port: whatsapp
    /** "שלח בוואטסאפ לאבא שאני בדרך": אותו אישור כמו SMS, ואחריו וואטסאפ נפתח עם ההודעה. null = לא בקשת וואטסאפ. */
    Reply whatsapp(String t) {
        String rest = WhatsApp.request(t);
        if (rest == null) return null;
        Reply r = sms(rest);
        for (int i = 0; i < r.choices.size(); i++) {
            Action a = r.choices.get(i);
            if (a.arg != null && a.arg.startsWith("שלח הודעה ל")) {
                r.choices.set(i, new Action(a.kind, a.label, "שלח בוואטסאפ ל" + a.arg.substring("שלח הודעה ל".length())));
            }
        }
        if (pendingSmsNumber == null) return r;
        String pkg = WhatsApp.installed(ctx);
        if (pkg == null || WhatsApp.intl(pendingSmsNumber) == null) {
            // אין וואטסאפ במכשיר (או מספר שוואטסאפ לא מכיר): נשאר אישור ל-SMS, ואומרים את זה בכותרת
            r.title = (pkg == null ? "וואטסאפ לא מותקן במכשיר. " : "") + "לשלוח כ-SMS ל" + pendingSmsName + "?";
            r.speech = (pkg == null ? "וואטסאפ לא מותקן במכשיר. " : "") + "לשלוח כהודעת SMS ל" + pendingSmsName + ": "
                    + pendingSmsText + "? אמור כן או לחץ שלח.";
            return r;
        }
        pendingWhatsApp = pkg;
        Reply w = new Reply(pendingSmsText);
        w.title = "לשלוח בוואטסאפ ל" + pendingSmsName + "?";
        w.speech = "לשלוח בוואטסאפ ל" + pendingSmsName + ": " + pendingSmsText + "? אמור כן או לחץ פתח בוואטסאפ.";
        w.act(Action.Kind.CONFIRM, "פתח בוואטסאפ", null).act(Action.Kind.CANCEL, "ביטול", null);
        return w;
    }

    // ---------- חיפוש בפתקים ----------

    Reply searchNotes(String q) {
        String query = q.trim();
        List<Notes.Note> all = notes.all();
        List<Notes.Note> hits = new ArrayList<>();
        String[] words = query.split("\\s+");
        for (Notes.Note n : all) {
            boolean ok = true;
            for (String w : words) {
                String core = w.length() > 2 && "הול".indexOf(w.charAt(0)) >= 0 ? w.substring(1) : w;
                if (!n.text.contains(w) && !n.text.contains(core)) { ok = false; break; }
            }
            if (ok) hits.add(n);
        }
        if (hits.isEmpty()) for (Notes.Note n : all) if (sameWords(n.text, query)) hits.add(n);
        if (hits.isEmpty()) return new Reply("לא מצאתי פתק על \"" + query + "\".");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (int i = 0; i < hits.size() && i < 10; i++) {
            sb.append("• ").append(hits.get(i).text).append("  (").append(hits.get(i).when()).append(")\n");
            if (i < 3) sp.append(hits.get(i).text).append(". ");
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = hits.size() == 1 ? "פתק אחד" : hits.size() + " פתקים";
        r.speech = r.title + ". " + sp;
        return r;
    }

    // ---------- אנשי קשר ----------

    /** כינוי מההגדרות ("אמא" -> "רחל כהן"), או השם כפי שהוא. */
    String nick(String name) {
        String n = Prefs.nickname(ctx, name);
        if (n == null && name.length() > 2 && name.charAt(0) == 'ל') n = Prefs.nickname(ctx, name.substring(1)); // "לאמא"
        return n != null ? n : name;
    }

    /**
     * "תתקשר אלי X" - ההכתבה שומעת "אלי"/"אל" במקום "ל". מחפשים גם בלי המילה הזו, ולוקחים את ההתאמה הטובה יותר
     * (יומן 21.12.2026: "אלי" + שם ושם משפחה התאים בערך לאיש קשר אחר לגמרי, כשההתאמה המדויקת הייתה בלי "אלי").
     */
    List<Contacts.Person> peopleTo(String name, Reply[] err) {
        List<Contacts.Person> list = people(name, err);
        if (name.matches("^(אלי|עלי|עליי|אל) \\S.*")) {
            Reply[] err2 = {null};
            List<Contacts.Person> l2 = people(name.replaceFirst("^\\S+ ", ""), err2);
            int s1 = err[0] == null && !list.isEmpty() ? list.get(0).score : 0;
            int s2 = err2[0] == null && !l2.isEmpty() ? l2.get(0).score : 0;
            if (s2 > s1) {
                err[0] = null;
                return l2;
            }
        }
        return list;
    }

    /**
     * שם של איש קשר לבד ("אבא", "סבתא נייד") - הצעה להתקשר, עם אישור. null = אין התאמה ברורה.
     * יומן 21.12.2026: שמות לבד נענו ב"לא הבנתי".
     */
    Reply bareContact(String t) {
        t = t.trim();
        int type = Contacts.typeOf(t);
        String s = Contacts.withoutType(t);
        if (s.length() < 2 || s.matches(".*\\d.*") || s.split(" ").length > 3) return null;
        // "איך קורא לו" הציע להתקשר לאיש קשר שנשמע דומה (יומן 21.12.2026) - שאלה אינה שם
        if (s.matches("^(איך|מה|מי|מתי|איפה|כמה|למה|האם|איזה|איזו|אילו|אלו) .*")) return null;
        Reply[] err = {null};
        List<Contacts.Person> l;
        try {
            l = people(t, err); // איש קשר ששמור כ"סבתא נייד"
            if (type != 0 && (err[0] != null || l.isEmpty() || !l.get(0).sure)) {
                err[0] = null;
                l = people(s, err);
            } else {
                type = 0;
            }
        } catch (Throwable e) {
            return null;
        }
        if (err[0] != null || l.isEmpty() || l.get(0).score < 67 || l.get(0).numbers.isEmpty()) return null;
        if (l.size() > 1 && l.get(1).score == l.get(0).score) return choose(l, "למי להתקשר?", "תתקשר ל");
        Contacts.Person p = l.get(0);
        lastPerson = p;
        lastPersonAt = System.currentTimeMillis();
        return askType(p, type);
    }

    /** שאלת אישור לחיוג, למספר מהסוג שביקשו (0 = הראשון). אין כזה - המספר שיש, ואומרים את זה. */
    private Reply askType(Contacts.Person p, int type) {
        String n = type == 0 ? null : Contacts.numberOf(p, type);
        String kind = type == Contacts.MOBILE ? " בנייד" : type == Contacts.HOME ? " בבית" : " בעבודה";
        if (n != null) return askCall(p.name + kind, n);
        Reply r = askCall(p.name, p.numbers.get(0));
        if (type != 0) {
            String add = type == Contacts.MOBILE ? "אין מספר נייד" : type == Contacts.HOME ? "אין מספר של הבית" : "אין מספר של העבודה";
            r.text = r.text + "\n(" + add + ", זה המספר ששמור)";
            r.speech = add + ". " + r.speech;
        }
        return r;
    }

    List<Contacts.Person> people(String name, Reply[] err) {
        name = nick(name);
        try {
            List<Contacts.Person> p = Contacts.find(ctx, name, 4);
            if (p.isEmpty()) {
                err[0] = new Reply("לא מצאתי איש קשר בשם \"" + name + "\".");
                err[0].error = true;
            }
            return p;
        } catch (SecurityException e) {
            err[0] = new Reply("אין הרשאה לקרוא את אנשי הקשר. אפשר לאשר אותה בהגדרות האפליקציה.");
            err[0].error = true;
            return new ArrayList<>();
        }
    }

    Reply number(String name) {
        Reply[] err = {null};
        List<Contacts.Person> list = peopleTo(name, err);
        if (err[0] != null) return err[0];
        if (list.size() > 1 && list.get(0).score == list.get(1).score) return choose(list, "למי התכוונת?", "מספר של ");
        Contacts.Person p = list.get(0);
        lastPerson = p;
        lastPersonAt = System.currentTimeMillis();
        lastCaller = null;
        lastSms = null;
        Reply r = new Reply(join(p.numbers, "\n"));
        r.title = p.name;
        r.speech = "המספר של " + p.name + ": " + Contacts.speakable(p.numbers.get(0));
        for (String n : p.numbers) r.act(Action.Kind.CALL, "התקשר " + n, n);
        r.act(Action.Kind.COPY, "העתק", p.numbers.get(0));
        return r;
    }

    /** "... ואז תקיש 1 ואז 3", "... שלוחה 5", "... הקש כוכבית 2". */
    static final Pattern TONES = Pattern.compile(
            "^(.+?)\\s+((ואז |ואחר כך |אחר כך |ו)?(תקיש|תקי|הקש|תקישי|הקישי|תלחץ|לחץ|תלחצי|לחצי|שלוחה|הקשה|הקשות|מקשים"
            // "אחרי שעונים, כוכבית 1 2 34" - בלי "תקיש" (יומן 20.12.2026: נכנס לשם איש הקשר)
            + "|אחרי ש?עונ(?:ים|ה|ו|ת)|כשעונ(?:ים|ה|ו|ת)|כשיענו|אחרי שיענו)(\\s.*)?)$");
    private static final String TONE_SEP = "^(ואז|אז|ואחר|אחר|כך|תקיש|תקי|ותקיש|הקש|והקש|תקישי|הקישי|לחץ|ולחץ|תלחץ|ותלחץ|לחצי|תלחצי|"
            + "שלוחה|ושלוחה|הקשה|הקשות|מקשים|על|את|לי|ו|ו-|אחרי|שעונים|שעונה|שעונו|שעונת|עונים|כשעונים|כשעונה|כשעונו|כשיענו|שיענו)$";

    /**
     * המקשים שיש להקיש אחרי שהשיחה נענית, כמחרוזת חיוג: ספרות, * ו-#, ו-"," = המתנה של כ-2 שניות.
     * "תקיש 1 ואז 3" -> "1,3". null = לא הבנתי.
     */
    static String tones(String s) {
        StringBuilder out = new StringBuilder();
        List<String> run = new ArrayList<>();
        // טעויות שמיעה של "סולמית" (יומן 11.12.2026), ו"2-1" = שתי ספרות
        s = s.replaceAll("סולם אית|סולנית|סולמיט|סולמת", "סולמית").replaceAll("(\\d)-(\\d)", "$1 $2");
        // "1.2, 34" - נקודה ופסיקים של ההכתבה בין ספרות (יומן 20.12.2026)
        s = s.replaceAll("(\\d)[.,](?=\\s*\\d)", "$1 ").replaceAll("[,.;]", " ");
        for (String w : s.replaceAll("([*#])", " $1 ").trim().split("\\s+")) {
            if (w.length() == 0) continue;
            String sym = w.matches("^(ו|ה)?(כוכבית|כוכב|\\*)$") ? "*" : w.matches("^(ו|ה)?(סולמית|סולמיות|#)$") ? "#" : null;
            boolean sep = w.matches(TONE_SEP);
            if (sym == null && !sep) {
                run.add(w);
                continue;
            }
            if (!flushTones(run, out)) return null;
            if (sym != null) out.append(sym);
            else if (w.matches("^(ואז|אז|ואחר)$") && out.length() > 0 && out.charAt(out.length() - 1) != ',') out.append(',');
        }
        if (!flushTones(run, out)) return null;
        String r = out.toString().replaceAll("^,+|,+$", "");
        return r.matches(".*[0-9*#].*") ? r : null;
    }

    private static boolean flushTones(List<String> run, StringBuilder out) {
        if (run.isEmpty()) return true;
        String[] w = run.toArray(new String[0]);
        run.clear();
        HebNum.Digits d = HebNum.digits(w, 0);
        if (d == null || d.words != w.length) return false;
        out.append(d.digits);
        return true;
    }

    /** "1,3#" -> "1, ואז 3 #" (לתצוגה ולהקראה). */
    static String tonesText(String t) {
        return t.replace(",", " ואז ").replace("*", " כוכבית ").replace("#", " סולמית ").replaceAll("\\s+", " ").trim();
    }

    Reply call(String name) {
        // "תתקשר לבנק ואז תקיש 1 ואז 3": המקשים נשלחים אוטומטית אחרי שהשיחה נענית (פסיק בחיוג = המתנה)
        Matcher tm = TONES.matcher(name);
        if (tm.find()) {
            String tn = tones(tm.group(2));
            if (tn == null) return fail("לא הבנתי אילו מקשים להקיש. למשל: \"תתקשר לבנק ואז תקיש 1 ואז 3\".");
            Reply r = call(tm.group(1).trim());
            for (int i = 0; i < r.actions.size(); i++) {
                Action a = r.actions.get(i);
                if ((a.kind == Action.Kind.CALL || a.kind == Action.Kind.CONFIRM) && a.arg != null) {
                    r.actions.set(i, new Action(a.kind, a.label, a.arg + "," + tn));
                }
            }
            if (pendingCall != null && r.actions.size() > 0 && r.actions.get(0).kind == Action.Kind.CONFIRM) pendingCall = r.actions.get(0).arg;
            String add = "אחרי שעונים: " + tonesText(tn);
            r.text = r.text + "\n" + add;
            if (r.speech != null && r.speech.length() > 0) r.speech = r.speech.replace("?", ", ו" + add + "?");
            return r;
        }
        // "תתקשר ל-0501234567", "חייג אפס חמש אפס..." - מספר ישיר, תמיד עם אישור
        String raw = rawNumber(name);
        if (raw != null) {
            lastPerson = null;
            return askCall("מספר " + Contacts.speakable(raw), raw);
        }
        Reply[] err = {null};
        List<Contacts.Person> list = peopleTo(name, err);
        // "תתקשר לסבתא נייד": קודם איש קשר בשם הזה, ובלעדיו המספר הנייד של סבתא
        int type = Contacts.typeOf(name);
        if (type != 0 && (err[0] != null || list.isEmpty() || !list.get(0).sure)) {
            Reply[] e2 = {null};
            List<Contacts.Person> l2 = peopleTo(Contacts.withoutType(name), e2);
            if (e2[0] == null) {
                err[0] = null;
                list = l2;
            } else {
                type = 0;
            }
        } else {
            type = 0;
        }
        if (err[0] != null) return err[0];
        if (list.size() > 1 && list.get(0).score == list.get(1).score) {
            return choose(list, "למי להתקשר?", "תתקשר ל", type == Contacts.MOBILE ? " בנייד" : type == Contacts.HOME ? " בבית" : type == Contacts.WORK ? " בעבודה" : "");
        }
        Contacts.Person p = list.get(0);
        lastPerson = p;
        lastPersonAt = System.currentTimeMillis();
        lastCaller = null;
        lastSms = null;
        String num = type == 0 ? p.numbers.get(0) : Contacts.numberOf(p, type);
        // לפי ההגדרות: התאמה אחת ברורה -> חיוג מיד, בלי שאלת אישור. שם שרק דומה, או בלי מספר מהסוג שביקשו - שואלים
        if (Prefs.autoCall(ctx) && p.sure && num != null) {
            Reply r = new Reply(num);
            r.title = "מתקשר ל" + p.name;
            r.act(Action.Kind.CALL, null, num);
            return r;
        }
        return askType(p, type);
    }

    Reply askCall(String name, String number) {
        pendingCall = number;
        pendingCallName = name;
        Reply r = new Reply(number);
        r.title = "להתקשר ל" + name + "?";
        r.speech = "להתקשר ל" + name + "? אמור כן או לחץ אישור.";
        // המספר נשמר בכפתור: לחיצה עליו גם מאוחר יותר (גלילה אחורה) עדיין מחייגת
        r.act(Action.Kind.CONFIRM, "התקשר", number).act(Action.Kind.CANCEL, "ביטול", null);
        return r;
    }

    Reply choose(List<Contacts.Person> list, String question, String prefix) {
        return choose(list, question, prefix, "");
    }

    private Reply choose(List<Contacts.Person> list, String question, String prefix, String suffix) {
        Reply r = new Reply(question);
        StringBuilder sp = new StringBuilder(question).append(" ");
        for (int i = 0; i < list.size(); i++) {
            String n = list.get(i).name;
            r.choices.add(new Action(Action.Kind.ASK, n, prefix + n + suffix));
            sp.append(i == 0 ? "" : i == list.size() - 1 ? " או " : ", ").append(n);
        }
        r.speech = sp.toString();
        return r;
    }

    Reply lookup(String q, boolean explicit) {
        if ((explicit ? wiki.countFresh(ctx) : wiki.count(ctx)) == 0) {
            if (!explicit) return null;
            if (Files.needAllFiles()) {
                Reply r = new Reply("כדי למצוא את קבצי ה-ZIM צריך לאשר לעוזר \"גישה לכל הקבצים\" (באנדרואיד 11 ומעלה "
                        + "קובץ ZIM אינו תמונה או שיר, ולכן בלי האישור הזה האפליקציה לא רואה אותו).");
                r.error = true;
                r.act(Action.Kind.INTENT, "מתן גישה לקבצים", uri(Files.allFilesIntent(ctx)));
                return r;
            }
            if (android.os.Build.VERSION.SDK_INT >= 23 && android.os.Build.VERSION.SDK_INT < 33
                    && !granted(android.Manifest.permission.READ_EXTERNAL_STORAGE)) {
                return needPerm("כדי למצוא את קבצי ה-ZIM צריך הרשאה לקבצים.", "מה זה " + q,
                        android.Manifest.permission.READ_EXTERNAL_STORAGE);
            }
            Reply r = new Reply("לא מצאתי בטלפון קובצי אנציקלופדיה (ZIM). חיפשתי בכל הזיכרון ובכרטיס, בכל תיקייה (גם \"ויקי\")."
                    + " אם הקבצים בטלפון, אפשר לחפש שוב בהגדרות > ספרים ומאגרים > \"קבצי ZIM\".");
            r.error = true;
            return entryElsewhere(r, q);
        }
        Wiki.Article a = wiki.lookup(ctx, q);
        if (a == null) {
            if (!explicit) return null;
            Reply r = new Reply("לא מצאתי ערך בשם \"" + q + "\" במאגרים שבטלפון: " + joinNames(wiki.names(ctx)) + ".");
            r.speech = "לא מצאתי ערך בשם " + q + ".";
            r.error = true;
            return entryElsewhere(r, q);
        }
        article = a;
        articlePos = 0;
        return paragraph();
    }

    private static String joinNames(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String x : l) b.append(b.length() > 0 ? ", " : "").append(x);
        return b.toString();
    }

    /** אין ערך כזה (23.12.2026: "לא מצא לי ערך ברית מילה" - הוא רק בוויקישיבה): חיפוש בספרים שבטלפון, או הורדת עוד מאגר. */
    private Reply entryElsewhere(Reply r, String q) {
        if (!Seforim.allBooks(ctx, new String[1]).isEmpty()) r.act(Action.Kind.ASK, "חיפוש בספרים", "חפש בספרים " + q);
        r.act(Action.Kind.INTENT, "הורדת מאגרים", uri(DownloadsActivity.intent(ctx, true)));
        return r;
    }

    /** שאלת ידע ("מה בירת צרפת"): המשפט מהערך שעונה עליה, ו"המשך" קורא את הערך מתחילתו. */
    Reply fact(Knowledge.Q k) {
        Wiki.Article a = wiki.count(ctx) == 0 ? null : wiki.lookup(ctx, k.topic);
        if (a == null) return lookup(k.topic, true); // אין קובצי ZIM / אין ערך - ההודעות הרגילות
        article = a;
        articlePos = 0;
        String ans = Knowledge.answer(a.paragraphs, k);
        if (ans == null) return paragraph();
        Reply r = new Reply(ans);
        r.title = a.title;
        r.speech = ans;
        r.act(Action.Kind.MORE, "לקריאת הערך", null);
        r.act(Action.Kind.COPY, "העתק", ans);
        return r;
    }

    /** קטע הבא של הערך: כמה פסקאות, עד כ-600 תווים (פסקה ארוכה - לבד). */
    Reply paragraph() {
        boolean first = articlePos == 0;
        StringBuilder sb = new StringBuilder();
        while (articlePos < article.paragraphs.size()) {
            String p = article.paragraphs.get(articlePos);
            if (sb.length() > 0 && sb.length() + p.length() > 600) break;
            if (sb.length() > 0) sb.append("\n\n");
            sb.append(p);
            articlePos++;
        }
        String chunk = sb.toString();
        Reply r = new Reply(chunk);
        r.title = article.title;
        r.append = !first;
        r.speech = first ? article.title + ". " + chunk : chunk;
        if (articlePos < article.paragraphs.size()) r.act(Action.Kind.MORE, "המשך", null);
        r.act(Action.Kind.COPY, "העתק", chunk);
        return r;
    }

    /** "המשך" כשיש ערך פתוח - לא מוצג כבועת בקשה (ההמשך מצטרף לכרטיס הקיים). */
    /** במצב רשימה כל קלט מצטרף לכרטיס הרשימה (בלי בועת בקשה). */
    boolean isContinue(String raw) {
        if (listItems != null) return true;
        return article != null && articlePos < article.paragraphs.size()
                && normalize(raw).matches("^(המשך|תמשיך|עוד|הלאה|ועוד|המשך לקרוא|תמשיך לקרוא)$");
    }

    Reply more() {
        if (article != null && articlePos < article.paragraphs.size()) return paragraph();
        if (article != null) return new Reply("זה סוף הערך.");
        return new Reply("אין ערך פתוח להמשיך. שאל למשל \"מי היה הרמב\"ם\".");
    }

    // ---------- פתקים ----------

    Reply addNote(String text) {
        try {
            notes.add(text);
            Reply r = new Reply(text);
            r.title = "נרשם";
            r.speech = "רשמתי: " + text;
            return r;
        } catch (java.io.IOException e) {
            Reply r = new Reply("לא הצלחתי לשמור את הפתק: " + Files.why(e));
            r.error = true;
            return r;
        }
    }

    Reply listNotes() {
        List<Notes.Note> all = notes.all();
        if (all.isEmpty()) return new Reply("אין פתקים. אפשר לומר למשל \"רשום פתק לקנות חלב\".");
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        int n = Math.min(all.size(), 10);
        for (int i = 0; i < n; i++) {
            Notes.Note note = all.get(i);
            sb.append("• ").append(note.text).append("  (").append(note.when()).append(")\n");
            if (i < 5) sp.append(note.text).append(". ");
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = all.size() == 1 ? "פתק אחד" : all.size() + " פתקים";
        r.speech = r.title + ". " + sp;
        return r;
    }

    // ---------- תזכורות ----------

    /** "כל שני וחמישי בשמונה שיעור": תזכורת קבועה לכל אחד מהימים. null = לא כמה ימים. */
    private Reply remindDays(String rest) {
        if (!rest.matches("(?:.* )?(?:ב?כל|בימי|ימי) .*")) return null;
        String[] left = new String[1];
        List<Integer> days = alarmDays(rest.replaceAll("(?<= )ו(?:ב|ל)?(?:כל )?(?:ב?יום )(?=" + DAY_RX + ")", "ו"), left);
        if (days == null || days.size() < 2 || days.size() > 5) return null;
        Reply first = null;
        StringBuilder names = new StringBuilder();
        for (int i = 0; i < days.size(); i++) {
            String d = DayRef.NAMES[days.get(i) - 1];
            Reply r = remind((d.equals("שבת") ? "כל " : "כל יום ") + d + " " + left[0]);
            if (r.error || !"תזכורת חוזרת".equals(r.title)) return first == null ? r : first;
            if (first == null) first = r;
            names.append(i == 0 ? "" : i == days.size() - 1 ? " ו" : ", ").append(i == days.size() - 1 && i > 0 ? "יום " : "יום ").append(d);
        }
        String one = DayRef.NAMES[days.get(0) - 1];
        first.text = first.text.replaceFirst("כל (?:יום )?" + one, "כל " + names).replaceFirst(" \\(הבאה:[^)]*\\)", "");
        first.speech = first.text.replace('\n', ' ');
        return first;
    }

    Reply remind(String rest) {
        Calendar now = Calendar.getInstance();
        Reply several = remindDays(rest);
        if (several != null) return several;
        // חוזרת: "כל יום בשמונה...", "כל יום שישי ב...", "כל ערב שבת לפני הדלקת נרות"
        Matcher rp = REPEAT.matcher(rest);
        if (rp.find() && repeatIntended(rest, rp, now)) return remindRepeat(rest, rp, now);
        // לפי זמני היום: "עשר דקות לפני השקיעה", "בצאת הכוכבים", "לפני הדלקת נרות"
        ZmanSpec z = zmanIn(rest);
        if (z != null) return remindZman(z, now);
        HebNum.When w = HebNum.parseWhen(rest, now);
        // "בשעה וחצי": נשמע בלי השעה ("בשבע וחצי"), או "בעוד שעה וחצי"
        Matcher half = w != null ? null : Pattern.compile("(?:^| )ב-?שעה ו(חצי|רבע)(?: (.*))?$").matcher(rest);
        if (half != null && half.find()) {
            String more = (rest.substring(0, half.start()) + " " + (half.group(2) == null ? "" : half.group(2))).trim(), in = "בעוד שעה ו" + half.group(1);
            Reply r = new Reply("מתי להזכיר? שמעתי \"בשעה ו" + half.group(1) + "\", בלי השעה עצמה. אפשר לומר למשל \"בשבע ו" + half.group(1) + "\".");
            r.error = true;
            return r.act(Action.Kind.ASK, in, ("תזכיר לי " + in + " " + more).trim());
        }
        if (w == null) {
            Reply r = new Reply("מתי להזכיר? למשל: \"תזכיר לי בעוד עשר דקות לכבות את הגז\" או \"תזכיר לי מחר בשמונה בבוקר להתקשר לאבא\".");
            r.error = true;
            return r;
        }
        // "מחר בחמש יש לי רופא": בתזכורת ליום אחר, בלי חלק יום, 1 עד 6 הן אחר הצהריים - כמו בתזכורת חוזרת
        int h = w.at.get(Calendar.HOUR_OF_DAY);
        if (w.seconds == 0 && w.at.get(Calendar.DAY_OF_YEAR) != now.get(Calendar.DAY_OF_YEAR) && !rest.matches("(?:.* )?(?:ב?עוד|ב?תוך) .*")) w.at.add(Calendar.HOUR_OF_DAY, repeatHour(h, rest) - h);
        // מסירים רק מילת קישור עומדת בפני עצמה ("על הפגישה", "ש אני") - לא את ה-ל' של "לכבות"
        String what = w.rest.trim().replaceFirst("^(ל|ש|על|את)\\s+", "").trim();
        boolean blank = what.length() == 0;
        if (blank) what = "תזכורת";
        try {
            // "תזכיר לי ב-12 וחצי" (נקטע) ומיד אחריו "תזכיר לי ב-12 וחצי להוריד..." - השנייה במקום הריקה (יומן 21.12.2026)
            if (!blank && blankReminder != null && blankReminder.at == w.at.getTimeInMillis()
                    && System.currentTimeMillis() - blankAt < 3 * 60 * 1000L) {
                Reminders.remove(ctx, blankReminder.id);
            }
            Reminders.Item it = Reminders.add(ctx, w.at.getTimeInMillis(), what);
            blankReminder = blank ? it : null;
            blankAt = System.currentTimeMillis();
            Reply r = new Reply(it.text);
            String when = w.seconds > 0 ? "בעוד " + w.seconds + " שניות" : it.when(now);
            r.title = "אזכיר " + when;
            r.speech = "בסדר, אזכיר לך " + when + ": " + it.text;
            return r;
        } catch (java.io.IOException e) {
            Reply r = new Reply("לא הצלחתי לשמור את התזכורת: " + Files.why(e));
            r.error = true;
            return r;
        }
    }

    /** הבקשה כמו שנאמרה, לפני שהניסוח שלה הוחלף בניסוח מוכר: היום, הכיוון והשם נקראים ממנה. */
    String said = "";

    Reply listReminders() {
        List<Reminders.Item> all = Reminders.all(ctx);
        if (all.isEmpty()) return new Reply("אין תזכורות פתוחות.");
        Calendar now = Calendar.getInstance();
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        // "מה יש לי להזכיר מחר": רק של אותו יום. המספרים נשארים לפי הרשימה המלאה, למחיקה
        int day = DayRef.offset(said);
        boolean one = day > 0 || (" " + said + " ").contains(" היום ");
        long from = PhoneCalendar.dayStart(day), to = PhoneCalendar.dayStart(day + 1);
        int k = 1, n = 0;
        for (Reminders.Item i : all) {
            if (one && (i.at < from || i.at >= to)) {
                k++;
                continue;
            }
            n++;
            sb.append(k++).append(". ").append(i.when(now)).append(": ").append(i.text).append('\n');
            sp.append(i.text).append(", ").append(i.when(now)).append(". ");
        }
        if (n == 0) return new Reply("אין תזכורות " + DayRef.label(day) + ".").act(Action.Kind.ASK, "כל התזכורות", "הצג תזכורות");
        sb.append("\nלמחיקה: \"מחק תזכורת 1\" (לפי המספר), או \"מחק את כל התזכורות\".");
        Reply r = new Reply(sb.toString().trim());
        r.title = (n == 1 ? "תזכורת אחת" : n + " תזכורות") + (one ? " " + DayRef.label(day) : "");
        r.speech = r.title + ". " + sp;
        return r;
    }

    /** תזכורת שנקבעה בלי תוכן, ומתי. */
    private Reminders.Item blankReminder;
    private long blankAt;

    private static final Pattern DELETE_SEVERAL = Pattern.compile("^(?:מחק|מרחק|בטל|תמחק|תבטל|הסר|תסיר|מחקי|בטלי|למחוק)(?: את)? "
            + "(?:(\\S+) )?(?:ה)?תזכורות(?: (האחרונות|הראשונות|הקרובות))?$");

    /** "תמחק את שתי התזכורות האחרונות": האחרונות שנקבעו, אחרי אישור. null = לא הבקשה הזו. */
    Reply deleteReminders(String t) {
        Matcher m = DELETE_SEVERAL.matcher(t.trim().replaceAll("[.!]+$", ""));
        if (!m.find() || m.group(1) == null && m.group(2) == null || "כל".equals(m.group(1))) return null;
        final List<Reminders.Item> all = Reminders.all(ctx);
        if (all.isEmpty()) return new Reply("אין תזכורות פתוחות.");
        Calendar now = Calendar.getInstance();
        int n = 0;
        if (m.group(1) != null) {
            String w = m.group(1);
            HebNum.Num v = w.matches("\\d{1,2}") ? null : HebNum.parse(new String[]{w}, 0);
            n = w.matches("\\d{1,2}") ? Integer.parseInt(w) : w.equals("שתי") || w.equals("שני") ? 2 : w.equals("שלושת") ? 3
                    : w.equals("ארבעת") ? 4 : v != null ? v.value : 0;
            if (n <= 0) return null;
        }
        if (n == 0) { // בלי מספר - בוחרים
            Reply r = new Reply("איזו תזכורת למחוק?");
            for (int i = 0; i < all.size(); i++) {
                r.choices.add(new Action(Action.Kind.ASK, all.get(i).text + " - " + all.get(i).when(now), "מחק תזכורת " + (i + 1)));
            }
            return r;
        }
        List<Reminders.Item> pick = new ArrayList<>(all);
        if (m.group(2) == null || m.group(2).equals("האחרונות")) { // האחרונות שנקבעו - לפי המספר הרץ
            java.util.Collections.sort(pick, new java.util.Comparator<Reminders.Item>() {
                @Override public int compare(Reminders.Item a, Reminders.Item b) { return a.id < b.id ? 1 : a.id > b.id ? -1 : 0; }
            });
        }
        final List<Reminders.Item> del = new ArrayList<>(pick.subList(0, Math.min(n, pick.size())));
        StringBuilder b = new StringBuilder(del.size() == 1 ? "למחוק את התזכורת הזו?" : "למחוק את " + del.size() + " התזכורות האלה?");
        for (Reminders.Item i : del) b.append("\n• ").append(i.text).append(" - ").append(i.when(now));
        pendingLater = new Later() {
            @Override public Reply run() {
                for (Reminders.Item i : del) Reminders.remove(ctx, i.id);
                return new Reply(del.size() == 1 ? "התזכורת נמחקה." : del.size() + " תזכורות נמחקו.");
            }
        };
        Reply r = new Reply(b.toString());
        r.title = "מחיקת תזכורות";
        return r.act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
    }

    /** "מחק תזכורת 2" / "בטל את התזכורת לכבות את הגז". */
    Reply deleteReminder(String q) {
        List<Reminders.Item> all = Reminders.all(ctx);
        if (all.isEmpty()) return new Reply("אין תזכורות פתוחות.");
        Calendar now = Calendar.getInstance();
        String s = q.trim().replaceFirst("^(של|על|ל|ש)\\s+", "").trim();
        String[] w = s.split("\\s+");
        int idx = -1;
        if (s.matches("\\d{1,3}")) idx = Integer.parseInt(s) - 1;
        else {
            HebNum.Num n = HebNum.parse(w, 0);
            if (n != null && n.words == w.length) idx = n.value - 1;
        }
        List<Reminders.Item> hits = new ArrayList<>();
        if (idx >= 0 && idx < all.size()) hits.add(all.get(idx));
        else if (s.equals("האחרונה")) hits.add(all.get(all.size() - 1));
        else if (s.equals("הראשונה")) hits.add(all.get(0));
        else if (idx < 0) {
            for (Reminders.Item i : all) if (i.text.contains(s) || s.contains(i.text)) hits.add(i);
            if (hits.isEmpty()) for (Reminders.Item i : all) if (sameWords(i.text, s)) hits.add(i);
        }
        if (hits.isEmpty()) return fail("לא מצאתי תזכורת כזו. אפשר לומר \"מה התזכורות\" ואז \"מחק תזכורת 2\".");
        if (hits.size() > 1) {
            Reply r = new Reply("איזו תזכורת למחוק?");
            for (Reminders.Item i : hits) {
                r.choices.add(new Action(Action.Kind.ASK, i.text + " - " + i.when(now), "מחק תזכורת " + (all.indexOf(i) + 1)));
            }
            return r;
        }
        Reminders.Item it = hits.get(0);
        Reminders.remove(ctx, it.id);
        Reply r = new Reply(it.text + (it.repeats() ? "\n(" + Reminders.ruleText(it.rule) + ")" : ""));
        r.title = "התזכורת נמחקה";
        r.speech = "מחקתי את התזכורת: " + it.text;
        return r;
    }

    Reply remindZman(ZmanSpec z, Calendar now) {
        Calendar day = (Calendar) now.clone();
        String rest = " " + z.rest + " ";
        boolean tomorrow = rest.contains(" מחר ");
        if (tomorrow) {
            rest = rest.replace(" מחר ", " ");
            day.add(Calendar.DAY_OF_MONTH, 1);
        }
        if (z.dow != 0) while (day.get(Calendar.DAY_OF_WEEK) != z.dow) day.add(Calendar.DAY_OF_MONTH, 1);
        long at = Reminders.timeOn(ctx, day, z.time());
        if (at > 0 && at <= now.getTimeInMillis()) {
            day.add(Calendar.DAY_OF_MONTH, z.dow != 0 ? 7 : 1);
            at = Reminders.timeOn(ctx, day, z.time());
        }
        if (at <= 0) return fail("לא הצלחתי לחשב את זמני היום לעיר שבהגדרות.");
        String what = reminderText(rest);
        try {
            Reminders.Item it = Reminders.add(ctx, at, what);
            Reply r = new Reply(it.text + "\n" + z.describe() + " (" + city().name + ")"
                    + (z.defaulted ? "\nלא נאמר כמה זמן, וקבעתי 10 דקות." : ""));
            r.title = "אזכיר " + it.when(now);
            r.speech = "בסדר, אזכיר לך " + it.when(now) + ", " + z.describe() + ": " + it.text;
            return r;
        } catch (java.io.IOException e) {
            return fail("לא הצלחתי לשמור את התזכורת: " + Files.why(e));
        }
    }

    private static final Pattern PART_SAID = Pattern.compile(
"(^|\\s)(?:ב(?:בוקר|צהריים|צהרים|לילה|ערב|חצות)|כל (?:בוקר|לילה|ערב|צהריים)|לפנות (?:בוקר|ערב)|(?:לפני|אחרי) הצהריים)(?=\\s|$)|אחה\"צ|(^|[^\\d])0\\d[:.]\\d\\d");

    /**
     * "תזכיר לי כל יום בשתיים לקחת ויטמנים" (31.12.2026): בתזכורת חוזרת בלי חלק יום, 1 עד 6 הן אחר הצהריים (קודם נשמר 02:00).
     * "בבוקר", "בצהריים", "בלילה" או "02:00" נשארים כמו שנאמרו. לא בשעון מעורר: שם נקבעת השעה הקרובה (alarmTime).
     */
    static int repeatHour(int h, String said) {
        return h >= 1 && h <= 6 && !PART_SAID.matcher(said).find() ? h + 12 : h;
    }

    /** "14:00" -> "בצהריים". נאמר אחרי השעה, כדי שטעות תישמע מיד. */
    static String partOfDay(String hm) {
        int h = Integer.parseInt(hm.substring(0, 2));
        return h < 1 ? "בלילה" : h < 5 ? "לפנות בוקר" : h < 12 ? "בבוקר" : h < 15 ? "בצהריים" : h < 18 ? "אחר הצהריים" : h < 21 ? "בערב" : "בלילה";
    }

    Reply remindRepeat(String rest, Matcher rp, Calendar now) {
        String phrase = rp.group(2);
        String dayWord = rp.group(3) != null ? rp.group(3) : rp.group(4);
        String days;
        int part = 0; // 1 = ערב, 2 = לילה, 3 = ערב שבת (שעה 1-7 = אחר הצהריים)
        boolean motzash = false;
        if (dayWord != null) days = "W" + (java.util.Arrays.asList(WEEKDAYS).indexOf(dayWord) + 1);
        else if (phrase.equals("ערב שבת")) {
            days = "W6";
            part = 3;
        } else if (phrase.equals("שבת") || phrase.equals("יום שבת")) days = "W7";
        else if (phrase.equals("מוצאי שבת") || phrase.equals("מוצ\"ש")) {
            days = "W7";
            motzash = true;
            part = 1;
        } else {
            days = "D";
            if (phrase.equals("ערב")) part = 1;
            if (phrase.equals("לילה")) part = 2;
        }
        String remaining = (rest.substring(0, rp.start()) + " " + rest.substring(rp.end())).replaceAll("\\s+", " ").trim();
        String time, what;
        ZmanSpec z = zmanIn(remaining);
        if (z != null) {
            if (z.dow != 0) days = "W" + z.dow;
            time = z.time();
            what = z.rest;
        } else {
            Calendar mid = (Calendar) now.clone();
            mid.set(Calendar.HOUR_OF_DAY, 0);
            mid.set(Calendar.MINUTE, 0);
            mid.set(Calendar.SECOND, 0);
            mid.set(Calendar.MILLISECOND, 0);
            HebNum.When w = remaining.length() > 0 ? HebNum.parseWhen(remaining, mid, true) : null;
            if (w == null && motzash) {
                time = "z" + Zmanim.TZEIT + "+0"; // מוצאי שבת בלי שעה - בצאת השבת
                what = remaining;
            } else if (w == null) {
                return fail("באיזו שעה? למשל: \"תזכיר לי כל יום בשמונה בבוקר לקחת כדור\" או \"תזכיר לי כל ערב שבת לפני הדלקת נרות להפריש חלה\".");
            } else {
                int h = w.at.get(Calendar.HOUR_OF_DAY), mi = w.at.get(Calendar.MINUTE);
                if (part == 1 && h >= 1 && h < 12) h += 12;
                if (part == 2 && h >= 6 && h < 12) h += 12;
                if (part == 3 && h >= 1 && h <= 7) h += 12;
                if (part == 0) h = repeatHour(h, rest);
                time = String.format(Locale.ROOT, "%02d:%02d", h, mi);
                what = w.rest;
            }
        }
        String rule = days + "@" + time;
        long at = Reminders.next(ctx, rule, now.getTimeInMillis());
        if (at <= 0) return fail("לא הצלחתי לחשב את מועד התזכורת.");
        try {
            Reminders.Item it = Reminders.add(ctx, at, reminderText(what), rule);
            String at24 = time.startsWith("z") ? "" : "ב-" + time;
            Reply r = new Reply(it.text + "\n" + (at24.isEmpty() ? it.when(now) : it.when(now).replaceFirst(at24, at24 + " " + partOfDay(time)))
                    + (z != null && z.defaulted ? "\nלא נאמר כמה זמן, וקבעתי 10 דקות." : ""));
            r.title = "תזכורת חוזרת";
            r.speech = "בסדר, אזכיר לך " + Reminders.ruleText(rule) + (at24.isEmpty() ? "" : " " + partOfDay(time)) + ": " + it.text;
            return r;
        } catch (java.io.IOException e) {
            return fail("לא הצלחתי לשמור את התזכורת: " + Files.why(e));
        }
    }

}
