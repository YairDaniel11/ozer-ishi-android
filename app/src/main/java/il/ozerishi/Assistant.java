package il.ozerishi;

import android.content.Context;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * הבנת בקשות בעברית לפי כללים (בלי מודל שפה): שעה ותאריך, אנשי קשר, ויקיפדיה, פתקים, תזכורות.
 * מקבל טקסט ומחזיר Reply: מה להציג, מה להקריא, ופעולות/בחירות אפשריות.
 * לא נוגע בממשק - MainActivity מציג ומבצע.
 */
final class Assistant extends AssistantLinks {
    /** "תעיר אותי" כפי שההכתבה שומעת אותו. */
    private static final String HEARD_WAKE = "^(?:תאר|תארו|תארי|תאיר|תאירו|תעירו|תעור|תהיר|תעיד|תעידו|טעיר|תאהר|תיאר|תיארו|תעבירו)";


    Assistant(Context c) {
        super(c);
    }

    /** חיפוש באפליקציות חיצוניות (docs/assistant-app-integration.md). */
    final AppsChat apps = new AppsChat(this);
    final FilesTalk files = new FilesTalk(this);
    /** efrul-port: learned - הבקשה האחרונה שלא הובנה וההצעות שלה (Learned). */
    final Learned.Watch learnWatch = new Learned.Watch();
    /** {בקשה, בחירה} שמחכה לראות אם הבחירה הצליחה. */
    String[] learnPending;

    /** כמה זמן אחרי תשובה עם הצעות אפשר עוד לבחור בקול ("השני"). */
    static final long OFFER_MS = 60 * 1000L;
    /** ההצעות מהתשובה האחרונה (null = אין), ומתי הוצעו. */
    List<Action> offered;
    long offeredAt;
    /** ההצעות הן רשימת בחירה ("למי להתקשר?") - מקשיבים שוב לבד אחרי ההקראה. */
    boolean offerListen;
    /** מטפלים עכשיו בחלק של משפט עם "ואז": בקשה לא מובנת מחזירה null במקום ניחוש. */
    boolean stepping;
    /** אחרי "פתק חדש" (בלי תוכן): המשפט הבא, עד דקה, הוא תוכן הפתק. 0 = לא מחכים. */
    long noteAskAt;

    boolean noteAsking() {
        return noteAskAt > 0 && System.currentTimeMillis() - noteAskAt <= 60000;
    }

    boolean offering() {
        return offered != null && !offered.isEmpty() && System.currentTimeMillis() - offeredAt <= OFFER_MS;
    }

    @Override
    boolean wantsListen() {
        // תשובה עם רשימת הצעות/בחירות כבר לא פותחת את המיקרופון לבד (18.12.2026: "כל הזמן מתחיל להקשיב לי"):
        // בוחרים במקשים, או לוחצים ✱ ואומרים "השני". רק שאלה שמחכה לתשובה (אישור, רשימה, פתק) מקשיבה שוב.
        return super.wantsListen() || noteAsking() || booksAsking();
    }

    /** "הראשון" / "השני" / "האחרון" / "כן" / "ביטול" אחרי תשובה עם הצעות. null = זו לא תשובה לבחירה. */
    Reply pickOffered(String t) {
        if (!offering() || commandDepth > 0) return null;
        List<Action> opts = offered;
        int i = pickIndex(t, opts.size());
        if (i == PICK_NONE && offerListen) i = pickLabel(t, opts);
        if (i == PICK_NONE) return null;
        offered = null;
        if (i == PICK_CANCEL) return new Reply("בוטל.");
        if (i >= opts.size()) {
            Reply r = new Reply(opts.size() == 1 ? "יש רק אפשרות אחת. אמור \"כן\" כדי לבחור בה."
                    : "יש רק " + opts.size() + " אפשרויות. אמור למשל \"הראשון\" או \"האחרון\".");
            r.offer = opts; // הבחירה עדיין פתוחה
            return r;
        }
        Action a = opts.get(i);
        Files.log("בחירה בקול: " + (i + 1) + " - " + a.label);
        if (a.kind == Action.Kind.ASK) return handleInner(a.arg, normalize(a.arg));
        Reply r = new Reply(a.label);
        if (a.kind == Action.Kind.PLAY) {
            r.title = "משמיע";
            r.speech = "";
            r.act(Action.Kind.PLAY, null, a.arg).act(Action.Kind.PLAY, "עצור", "");
        } else {
            r.title = "בחרת";
            r.act(a.kind, null, a.arg); // פעולה בלי תווית מתבצעת מיד
        }
        return r;
    }

    /**
     * "תדליק פנס ואז תגביר", "תפתח את צליל ואחר כך תפעיל את השיר ...": כל חלק מטופל לפי הסדר, והתשובות מתאחדות.
     * הפעולות האוטומטיות של כל החלקים מתבצעות ברצף (שתי אפליקציות - השנייה נפתחת מעל הראשונה).
     * null = לא לפצל (אין "ואז", בקשה שבה "ואז" הוא תוכן, או שהחלק הראשון לא הובן - אז המשפט כולו מטופל כרגיל).
     * efrul-port: compound - החיתוך ב-{@link Compound#steps}: גם ו'/פסיק לפני פועל מרשימה סגורה או מילת שאלה.
     */
    Reply multiStep(String raw, String t) {
        if (stepping) return null;
        // efrul-port: compound - גם "תדליק פנס ותזכיר לי...", "מה השעה וכמה סוללה" (Compound.split), לא רק "ואז"
        List<String> parts = Compound.steps(normalize(raw).equals(t) ? raw : t, t);
        if (parts == null) return null;
        // פקודה שלי ששמה עצמו נחתך לחלקים - היא גוברת
        Commands.Match hit = Commands.find(usableCommands(), t, false);
        if (hit != null && Compound.steps(hit.name, normalize(hit.name)) != null) return null;
        List<Reply> done = new ArrayList<>();
        String left = null;
        stepping = true;
        offered = null;
        try {
            for (int i = 0; i < parts.size(); i++) {
                String p = parts.get(i);
                Reply r = handleInner(p, normalize(p));
                // efrul-port: compound - רק חלק ראשון שלא הובן מחזיר את המשפט כולו; שגיאה של בקשה מובנת ("אין WiFi") - ממשיכים
                if (i == 0 && (r == null || r.notUnderstood || r.error && "התכוונת ל…?".equals(r.title))) return null;
                if (r == null) r = fail("לא הבנתי את \"" + p + "\".");
                done.add(r);
                // שאלה שמחכה לתשובה (אישור, בחירה, הרשאה, רשימה) - עוצרים כאן ולא ממשיכים לחלק הבא
                boolean waits = hasPending() || listItems != null || namingId != 0 || pendingAnswer != null || !r.choices.isEmpty();
                for (Action a : r.actions) if (a.kind == Action.Kind.PERMIT) waits = true;
                if (waits && i < parts.size() - 1) {
                    left = join(parts.subList(i + 1, parts.size()), ", ואז ");
                    break;
                }
            }
        } finally {
            stepping = false;
        }
        if (done.size() == 1 && left == null) return done.get(0);
        StringBuilder text = new StringBuilder(), speech = new StringBuilder();
        boolean allErr = true;
        Reply last = done.get(done.size() - 1);
        Reply out = new Reply("");
        out.title = done.get(0).title; // efrul-port: compound - הכרטיס בכותרת של החלק הראשון, כמו תשובה רגילה
        for (Reply r : done) {
            String block = r.title != null && r != done.get(0) ? (r.text != null && r.text.length() > 0 ? r.title + ": " + r.text : r.title) : r.text;
            if (block != null && block.length() > 0) text.append(text.length() > 0 ? "\n" : "").append(block);
            String sp = r.speakText();
            if (sp != null && sp.trim().length() > 0) speech.append(speech.length() > 0 ? " " : "").append(sp.trim());
            out.actions.addAll(r.actions);
            if (!r.error) allErr = false;
        }
        if (left != null) {
            text.append("\n(עוד לא ביצעתי: \"").append(left).append("\" - אפשר לבקש אחרי שתענה.)");
        }
        out.text = text.toString();
        out.speech = speech.toString();
        out.choices.addAll(last.choices);
        out.offer = last.offer;
        out.error = allErr;
        return out;
    }


    /** הנקודה המרכזית: טקסט מהמשתמש -> תשובה. רץ בתהליכון רקע (ויקיפדיה ואנשי קשר יכולים לקחת זמן). */
    /** "תתקשר עוד פעם": האדם האחרון בשיחה, או השיחה היוצאת האחרונה ביומן השיחות. */
    Reply redial() {
        if (lastPerson != null && !lastPerson.numbers.isEmpty()) return again(lastPerson.name, lastPerson.numbers.get(0));
        if (!granted(android.Manifest.permission.READ_CALL_LOG)) {
            return needPerm("כדי לחייג שוב למספר האחרון צריך הרשאה ליומן השיחות.", "תתקשר עוד פעם", android.Manifest.permission.READ_CALL_LOG);
        }
        String num = null;
        try {
            num = android.provider.CallLog.Calls.getLastOutgoingCall(ctx);
        } catch (Throwable e) {
            Files.log("חיוג חוזר: " + e);
        }
        if (num == null || num.trim().length() == 0) return fail("לא מצאתי שיחה יוצאת קודמת.");
        String name = Phone.contactName(ctx, num);
        return again(name != null ? name : num, num);
    }

    /** "תתקשר שוב", "תחזור למספר האחרון": מחייג מיד למי שבחר בהגדרות לחייג בלי אישור. */
    Reply again(String name, String num) {
        if (!Prefs.autoCall(ctx)) return askCall(name, num);
        Reply r = new Reply(num);
        r.title = "מתקשר ל" + name;
        return r.act(Action.Kind.CALL, null, num);
    }

    /** סימון בסוף מספר לחיוג: השיחה תעבור לרמקול (MainActivity.call). */
    static final String SPEAKER = "|רמקול";

    /** חיוג בתשובה r - על רמקול. */
    Reply onSpeaker(Reply r) {
        if (r == null) return null;
        boolean any = false;
        for (int i = 0; i < r.actions.size(); i++) {
            Action a = r.actions.get(i);
            if ((a.kind == Action.Kind.CALL || a.kind == Action.Kind.CONFIRM) && a.arg != null && !a.arg.endsWith(SPEAKER)) {
                r.actions.set(i, new Action(a.kind, a.label, a.arg + SPEAKER));
                any = true;
            }
        }
        if (pendingCall != null && !pendingCall.endsWith(SPEAKER)) pendingCall = pendingCall + SPEAKER;
        if (any) r.text = r.text + "\n(על רמקול)";
        return r;
    }

    /** על התשובה הקודמת: לחזור עליה או להעתיק אותה. null = לא בקשה כזו. */
    private Reply lastAgain(String t) {
        // "חזור על זה" - לפני בדיקת האישורים, כדי לא לבטל שאלה שמחכה לתשובה
        if (t.matches("^(חזור על זה|תחזור על זה|תחזור על זה שוב|תחזור שוב|חזור שוב|תגיד שוב|תגיד עוד פעם|עוד פעם|מה אמרת|לא שמעתי|תקריא שוב|הקרא שוב|תחזור על התשובה)$")) {
            if (lastReply == null) return new Reply("עוד לא אמרתי כלום בשיחה הזו.");
            Reply r = new Reply(lastReply.text);
            r.title = lastReply.title;
            r.speech = lastReply.speech;
            return r;
        }
        // "העתק את התשובה" - גם זה לפני האישורים; פעולה אוטומטית, כך ש-lastReply נשאר התשובה שהועתקה
        if (isCopyAnswer(t)) {
            if (lastReply == null) return new Reply("עוד אין תשובה להעתיק.");
            Reply r = new Reply("הועתק. אפשר להדביק בכל מקום.");
            // "העתק" / "העתק את זה" כשבתשובה יש כפתור "העתק" (מספר, מיקום...) - מעתיקים את מה שבכפתור
            String what = copyText(lastReply);
            if (!t.contains("תשובה") && !t.contains("שאמרת") && !t.contains("הכל") && !t.contains("הכול")) {
                for (Action a : lastReply.actions) {
                    if (a.kind == Action.Kind.COPY && a.label != null && a.arg != null) { what = a.arg; break; }
                }
            }
            r.act(Action.Kind.COPY, null, what);
            return r;
        }
        return null;
    }

    private static final Pattern NO_APP = Pattern.compile("^(?:תפתח|פתח|תפתחי|פתחי|היכנס ל|תיכנס ל|תכנס ל)(?: לי)? ?(?:את )?(?:ה?אפליקצי(?:ה|ית) )?(\\S{2,}(?: \\S+){0,2})$");

    Reply handle(String raw) {
        String t = normalize(raw);
        if (t.contains("אימא")) t = t.replaceAll("(?<![א-ת])(ל|ש|מ|ב|ו)?אימא(?![א-ת])", "$1אמא"); // כך ההכתבה כותבת לפעמים
        said = t;
        Reply last = lastAgain(t);
        if (last != null) return last;
        // הכתבה/רשימה שנשכחה פתוחה (10 דקות בלי דיבור): נשמרת ונסגרת, והבקשה מטופלת כרגיל
        String closed = null;
        if (listItems != null && System.currentTimeMillis() - listAt > 10 * 60 * 1000L) {
            String kind = dictMode ? "ההכתבה" : "הרשימה";
            Reply saved = dictMode ? dictFinish() : listFinish();
            closed = "(" + kind + " הקודמת נסגרה אחרי 10 דקות בלי דיבור" + (saved.error ? "" : " ונשמרה") + ".)";
            Files.log("מצב רשימה/הכתבה נסגר אוטומטית: " + saved.title);
        }
        Learned.before(this, t); // efrul-port: learned - בחירה בהצעה של "לא הבנתי" הקודם נלמדת
        // efrul-port: understanding - "תוסיפו"/"אפשר להוסיף" גם בטקסט המקורי (חלק מהכללים קוראים ממנו), לא בתוך רשימה/הכתבה
        long artistAt = lastArtistAt;
        Reply r = handleInner(listItems == null ? polite(raw.trim()) : raw, t);
        r = Meaning.better(this, raw.trim(), t, r);
        r = Mishear.better(this, t, r);
        if (r.notUnderstood) {
            Matcher open = NO_APP.matcher(t);
            if (open.matches()) {
                r = new Reply("לא מצאתי בטלפון אפליקציה בשם \"" + open.group(1) + "\". אפשר לומר את השם כמו שהוא כתוב מתחת לסמל שלה.");
                r.sure = true;
            }
        }
        Meaning.asked(this, t, r);
        Learned.after(this, t, r); // efrul-port: learned
        if (!r.notUnderstood) afterMusic = lastArtistAt != artistAt;
        if (closed != null) r.text = closed + "\n\n" + r.text;
        // הצעות/בחירות בתשובה: המשפט הבא (עד דקה) יכול לבחור בקול ("השני", "כן", "ביטול")
        offerListen = !r.choices.isEmpty();
        offered = offerListen ? new ArrayList<>(r.choices) : r.offer;
        offeredAt = System.currentTimeMillis();
        boolean auto = false;
        for (Action a : r.actions) if (a.label == null) auto = true;
        if (!auto && !r.error) lastReply = r;
        return r;
    }

    /** תפילה או קטע בסידור "אמרי פי" (SiddurLink). null - לא בקשה כזו, או שהסידור לא מותקן והבקשה לא מפורשת. */
    Reply siddur(String t, String raw) {
        SiddurLink.Req q = SiddurLink.parse(t);
        if (q == null) return null;
        if (!SiddurLink.installed(ctx)) {
            if (!q.needApp) return null;
            // "פתח ברכת המזון" כשיש אפליקציה בשם הזה - פתיחת האפליקציה (הכלל הרגיל)
            if (!q.siddur && appNamed(q.spoken)) return null;
            Reply r = new Reply("כדי לפתוח תפילות וקטעים מהסידור צריך להתקין את האפליקציה \"" + SiddurLink.APP + "\".");
            r.title = "סידור";
            return r;
        }
        if (!q.open) return null;
        String said = raw == null ? t : raw.trim();
        Reply r = new Reply("פותח את " + q.label() + " ב" + SiddurLink.app(ctx) + ".");
        r.act(Action.Kind.INTENT, null, uri(SiddurLink.intent(ctx, q, said)));
        Files.log("סידור: " + q.id());
        return r;
    }

    /** שם מדויק של אפליקציה מותקנת. */
    @Override
    boolean appExact(String name) {
        try {
            Phone.App a = Phone.findApp(ctx, name);
            return a != null && Contacts.norm(a.label).equalsIgnoreCase(Contacts.norm(name));
        } catch (Throwable e) {
            return false;
        }
    }

    /** שם של אפליקציה לבד, בלי "פתח": "הכרזת מתקשר", "הגדרות מסך הבית" (יומן 21-22.12.2026). null = אין כזו. */
    private Reply bareApp(String t) {
        String n = t.trim().replaceAll("[.!?]+$", "");
        return n.length() >= 4 && n.split(" ").length <= 5 && appExact(n) ? openApp(n) : null;
    }

    /** יש אפליקציה ששמה הוא בדיוק name (או מתחיל בו). */
    private boolean appNamed(String name) {
        try {
            Phone.App a = Phone.findApp(ctx, name);
            if (a == null) return false;
            String lab = Contacts.norm(a.label).toLowerCase(java.util.Locale.ROOT), q = Contacts.norm(name);
            return q.length() >= 3 && (lab.startsWith(q) || q.startsWith(lab));
        } catch (Throwable e) {
            return false;
        }
    }

    Reply handleInner(String raw, String t) {
        if (t.length() == 0) return new Reply("לא שמעתי כלום. נסה שוב.");
        if (listItems != null) {
            listAt = System.currentTimeMillis();
            return listStep(raw, t);
        }
        if (pendingAnswer != null) {
            Answer a = pendingAnswer;
            pendingAnswer = null;
            if (System.currentTimeMillis() - answerAt < 60 * 1000L) {
                if (NO.matcher(t).matches()) return new Reply("בסדר, לא שיניתי.");
                Reply said = a.run(raw.trim());
                if (said != null) return said;
            }
        }
        // "פקודות שלי": מחכים לשם של פקודה - המשפט הזה הוא השם (או בקשה רגילה שמבטלת את ההמתנה)
        if (namingId != 0) {
            Reply named = namingStep(t);
            if (named != null) return named;
        }
        // מיד אחרי שנשמר שם: "ביטול" מוחק אותו
        if (undoName != null) {
            Reply undone = undoStep(t);
            if (undone != null) return undone;
        }
        if (t.matches("^(המשך|תמשיך|להמשיך|נמשיך)( את)? (ה)?הכתבה( האחרונה| הקודמת)?$")) return dictContinue();
        // מזג אוויר דורש אינטרנט
        if (t.matches(".*(מזג(?!ן)|תחזית|ירד גשם|יהיה גשם|יורד גשם|כמה מעלות בחוץ|כמה מעלות היום|חם היום|קר היום|יהיה חם|יהיה קר).*")
                && !t.matches(".*(צלזיוס|פרנהייט|פרנהיט).*")) {
            Reply r = new Reply("את מזג האוויר אני לא יודע: הוא דורש חיבור לאינטרנט, ואני עובד בלי אינטרנט.");
            r.title = "מזג האוויר";
            return r;
        }

        Reply confirm = handlePending(t);
        if (confirm != null) return confirm;
        Reply slot = Meaning.answer(this, t);
        if (slot != null) return slot;
        // תשובה בקול לרשימת הצעות מהתשובה הקודמת ("הראשון", "השני", "כן", "ביטול")
        Reply picked = pickOffered(t);
        if (picked != null) return picked;
        if (noteAsking()) {
            noteAskAt = 0;
            if (t.matches("^(ביטול|בטל|תבטל|לא|עזוב|תעזוב|לא משנה|אין צורך)$")) return new Reply("בסדר, לא רשמתי פתק.");
            return addNote(t);
        }
        noteAskAt = 0;
        // רשימת סכומים שהודבקה: לפני הכול, כדי שלא תובן כהודעה לאיש קשר ששמו ברשימה (יומן 31.12.2026)
        Reply pasted = raw.matches("(?s).*\\d.*\\d.*") ? pastedList(raw) : null;
        if (pasted != null) return pasted;
        if (rewording || Meaning.busy()) {
            Reply last = lastAgain(t);
            if (last != null) return last;
        }
        Reply snoozed = snooze(t);
        if (snoozed != null) return snoozed;
        Reply ofNote = noteSum(t);
        if (ofNote != null) return ofNote;
        if (t.matches("^(?:ת?חשבי?|ת?סכ(?:ם|מי))(?: לי)?(?: את)? (?:זה|הרשימה|הסכומים)$|^כמה (?:זה )?(?:יוצא )?(?:סך הכל|סך הכול|ביחד|בסך הכל)$")) {
            return new Reply("איזו רשימה? אפשר להדביק כאן שורות של שם וסכום, ואגיד את סך הכל.");
        }
        // ציטוט מהגמרא: שואלים אם לחפש בספרים, ולא מבצעים מה שנשמע בתוכו (נקבעה תזכורת - יומן 31.12.2026)
        Reply said = talmud(t);
        if (said != null) return said;
        if (booksAsking() && Commands.find(usableCommands(), t, false) == null) {
            Reply found = booksAnswer(t);
            if (found != null) return found;
        }
        booksAskAt = 0;
        // מיד אחרי הצגת רשימת הקניות: "מים, חלב, גבינה" - פריטים להוספה
        if (lastReply != null && lastReply.title != null && lastReply.title.startsWith("רשימת קניות")
                && System.currentTimeMillis() - offeredAt < 2 * 60 * 1000L && raw.contains(",")) {
            List<String> items = ShoppingList.split(raw.replaceAll("[.!?]+", " ").trim());
            boolean shortItems = items.size() >= 2;
            for (String it : items) if (it.trim().split("\\s+").length > 3) shortItems = false;
            if (shortItems) {
                try {
                    shop.add(items);
                    return showList("נוסף לרשימת הקניות");
                } catch (java.io.IOException e) {
                    return fail("לא הצלחתי לשמור את הרשימה: " + Files.why(e));
                }
            }
        }

        // "וגם ביצים", "ועוד לחם" מיד אחרי שנוסף פריט
        if (lastReply != null && lastReply.title != null && lastReply.title.startsWith("רשימת קניות") && System.currentTimeMillis() - offeredAt < 2 * 60 * 1000L
                && t.matches("^(וגם|ועוד|גם) (?!ל)\\S+( \\S+){0,2}$")) {
            String req = "תוסיף " + t.replaceFirst("^\\S+ ", "") + " לרשימת הקניות";
            Reply more = shopping(req, req);
            if (more != null) return more;
        }

        Matcher m;
        // חירום - לפני הכול (גם לפני "עזרה")
        if (t.matches("^(חירום|מצב חירום|עזרה דחופה|הצילו|קריאת חירום|שיחת חירום|אני צריך עזרה דחופה|אני צריכה עזרה דחופה|תעזור לי דחוף|עזרה מהר)$")) {
            return emergency();
        }
        Reply heard = Mishear.skip(this, t) ? null : Calls.heard(this, t);
        if (heard != null) return heard;
        heard = Mishear.early(this, t);
        if (heard != null) return heard;
        // אותה בקשה בסדר מילים אחר ("מחר בחמש יש לי רופא, תזכיר לי"): לפני שכלל אחר תופס את תחילת המשפט
        if (!rewording && !stepping && listItems == null) {
            String again = Reword.early(t, this, Calendar.getInstance());
            if (again != null && !again.equals(t)) {
                rewording = true;
                try {
                    Reply r = handleInner(again, normalize(again));
                    if (r != null && !r.notUnderstood) {
                        r.sure = true; // הניסוח כבר הוחלף: לא מחפשים לו פירוש אחר
                        return r;
                    }
                } finally {
                    rewording = false;
                }
            }
        }
        // efrul-port: rules - "כש-Y תעשה Z", "הכללים שלי", "מחק את הכלל 2"; לפני "ואז" (הפעולה של כלל יכולה לכלול "ואז").
        // "כשאני אומר..." ו"כשאתה שומע..." נשארים לפקודות שלי (Rules.parse מחזיר null)
        Reply rule = RuleSkills.handle(this, t);
        if (rule != null) return rule;
        // "תדליק פנס ואז תגביר": כמה בקשות במשפט אחד, לפי הסדר
        Reply steps = multiStep(raw, t);
        if (steps != null) return steps;
        // מאקרו: השם שלו לבד, "הפעל מאקרו לילה טוב", "המאקרו שלי"
        Reply mac = macros(t);
        if (mac != null) return mac;
        // "פקודות שלי": שם שהמשתמש בחר גובר על הכללים הרגילים; גם ניהול הפקודות בקול
        Reply mine = commands(t);
        if (mine != null) return mine;
        // מה שהעוזר לא יודע לעשות: תשובה ברורה, אחרי הפקודות והמאקרו שהמשתמש הגדיר
        Reply cannot = listItems == null && !appExact(t) ? Cannot.reply(t, this) : null;
        if (cannot != null) return cannot;
        // אפליקציות חיצוניות: "חפש ב<שם> ...", ובחירה/פתיחה/"עוד" אחרי רשימה מהן
        Reply appEarly = apps.early(t);
        if (appEarly != null) return appEarly;
        // efrul-port: learned - "שכח מה שלמדת", "מה למדת"
        Reply learnedCmd = Learned.command(this, t);
        if (learnedCmd != null) return learnedCmd;
        // "מה תופס לי מקום": נספר באפליקציה מנהל הקבצים
        Reply disk = FilesApp.handle(this, t, raw);
        if (disk != null) return disk;
        // ניהול קבצים (1.7): "הצג את תיקיית ההורדות", "מחק את הקובץ השני", "באיזה מסמך כתוב..."
        Reply filesReply = files.handle(t, raw);
        if (filesReply != null) return filesReply;
        // "תפתח את נר לרגלי", "תחפש בנר לרגלי מים אחרונים": אפליקציית הספרים בשמה
        String books = SeforimApp.byName(raw);
        if (books != null) {
            Reply none = books.equals("פתח את אפליקציית ספרים") ? SeforimApp.missing(ctx) : null;
            return none != null ? none : handleInner(books, normalize(books));
        }
        // "סדר ב", "הגעתי לסדר א בתשע ועשרה": רישום בשמירת סדרים, לפני הפתקים ("רשום") והקניות ("תוסיף")
        Reply seder = Sedarim.handle(this, t, raw);
        if (seder != null) return seder;
        // "המשך" / "תמשיך לקרוא" אחרי קטע מספר שהוצג בשיחה: הקטע הבא
        if (article == null && t.matches("^(המשך|תמשיך|הלאה|המשך לקרוא|תמשיך לקרוא)$") && lastReply != null && !paused()) {
            for (Action x : lastReply.actions) if (x.kind == Action.Kind.ASK && "המשך".equals(x.label)) return handleInner(x.arg, normalize(x.arg));
        }
        // "תמשיך לקרוא", "איפה עצרתי", "פירוש רש"י על שמות יג", "הסימניות שלי": נר לרגלי. באמצע ערך "תמשיך לקרוא" ממשיך אותו
        Reply sefer = article != null && articlePos < article.paragraphs.size() && t.matches("^(המשך לקרוא|תמשיך לקרוא)$") ? null : SeforimApp.handle(this, t);
        if (sefer != null) return sefer;
        Reply named = namedPlace(t);
        if (named != null) return named;
        if (!HebNum.fromNow(t).equals(t)) return handleInner(HebNum.fromNow(raw), HebNum.fromNow(t));
        if (t.matches("^(?:תחזור|חזור|תחזיר|תשמיע שוב|השמע שוב)(?: את)? (?:ל|אל ה|ה)שיר ה?(?:אחרון|קודם)$")) return handleInner("השיר הקודם", "השיר הקודם");
        String him = him(t);
        if (him != null) {
            if (him.isEmpty()) return fail("על מי מדובר? אפשר לומר את השם, למשל: \"מה המספר של אמא\".");
            return handleInner(him, normalize(him));
        }
        // "תארו אותי עוד שעה ועשרים": כך נשמע "תעיר אותי" (יומן 25.12.2026). רק כשאחריו באה שעה
        if ((m = Pattern.compile(HEARD_WAKE + " (?:אותי|לי) (.+)$").matcher(t)).matches() && HebNum.parseWhen(m.group(1), Calendar.getInstance(), true) != null) {
            return handleInner("תעיר אותי " + m.group(1), "תעיר אותי " + m.group(1));
        }
        Reply contacts = contactsAll(t);
        if (contacts != null) {
            contacts.sure = true;
            return contacts;
        }
        if (moreOfArtist(t)) return moreSongs();
        if (isCallBack(t)) {
            lastCaller = null; // האחרון עכשיו, לא זה שהוצג קודם
            return callBack();
        }
        // efrul-port: whatsapp - לפני הניסוחים והפתקים ("תכתוב בווטסאפ לרחל..." נרשם כפתק, "...לדני בוואטסאפ ש..." נשלח כ-SMS)
        Reply wa = whatsapp(t);
        if (wa != null) return wa;
        // סידור "אמרי פי": "פתח לי את תפילת ערבית", "תפילת מנחה", "עלינו לשבח" - לפני Phrasing ("תפילת מנחה" -> "מתי מנחה"),
        // לפני המניינים והזמנים ולפני פתיחת אפליקציה לפי שם
        Reply sid = siddur(t, raw);
        if (sid != null) return sid;
        // efrul-port: phrasing - ניסוח נפוץ ("טלפן לאמא", "איזו שעה") -> אותה בקשה בניסוח שהכללים מכירים (נמדד: לפני הכללים עדיף על ניסיון חוזר בסוף)
        Reply phrased = Phrasing.retry(this, t);
        if (phrased != null) return phrased;
        if (t.matches("^(בוא |אני רוצה |תתחיל |התחל |פתח |תפתח )?(נכתיב |להכתיב |לעשות |נעשה )?(הכתבה|הכתבה חדשה|מצב הכתבה|הכתבה ארוכה)$")
                || t.matches("^(אני רוצה להכתיב|תכתוב מה שאני אומר|תקליד מה שאני אומר|כתוב מה שאני אומר)$")) {
            return listStart(false, null, true);
        }
        if ((m = Pattern.compile("^(בוא |אני רוצה |תתחיל |התחל |פתח |תפתח )?(להכתיב |לכתוב |לרשום |נכתוב |נרשום )?"
                + "(רשימה חדשה|רשימת קניות חדשה|מצב רשימה|רשימה ארוכה|רשימה)( של| בשם)?( (.+))?$").matcher(t)).find()
                && (m.group(1) != null || m.group(2) != null || !m.group(3).equals("רשימה") || m.group(4) == null && m.group(6) == null)) {
            return listStart(m.group(3).contains("קניות"), m.group(6), false);
        }
        if (t.matches("^(עזרה|מה אפשר( לעשות)?|איך משתמשים)$")) return help();
        // היכרות: "מי אתה", "מה היכולות שלך", "איך אתה יכול לעזור לי"
        // גם פעמיים ברצף: "תודה רבה. תודה רבה." (יומן 20.12.2026)
        if (t.matches("^(?:(?:(?:תודה|תודות)(?: רבה| לך| רבה לך| ענקית)?|יישר כח|יישר כוח|ישר כח|ישר כוח|כל הכבוד|מצוין|יופי)[ ,.!]*){1,3}$")) {
            Reply r = new Reply(t.startsWith("כל הכבוד") || t.startsWith("מצוין") || t.startsWith("יופי") ? "שמח לעזור." : "בשמחה.");
            r.speech = r.text;
            return r;
        }
        if (t.matches("^(מי אתה|מה אתה|ספר( לי)? על עצמך|תציג את עצמך|הצג את עצמך|מה שמך|איך קוראים לך"
                + "|מה (ה)?יכולות שלך|מה היכולות|(אילו|אלו|אלה|איזה|איזו|מה|היינו) (ה)?יכולות (יש לך|שלך|קיימות)|מה אתה יודע( לעשות)?|מה אתה יכול( לעשות)?"
                + "|(איך|במה) (אתה )?(יכול|תוכל) לעזור( לי)?|במה תוכל לעזור( לי)?|תעזור לי|מה השימושים שלך)$")) {
            return intro();
        }
        // מיד אחרי שינוי עוצמה: "תגביה", "עוד קצת", "פחות" - ממשיכים אותו (לא "עוד" לבד - הוא "המשך")
        if (System.currentTimeMillis() - volumeAt < 3 * 60 * 1000L) {
            if (t.matches("^(עוד קצת|עוד יותר|עוד פעם|יותר|קצת יותר|עוד אחד|תגביה|הגבה|תגביהי|תגבה|להגביה|תעלה|למעלה|חזק|יותר חזק|עוד למעלה|תגביר עוד|עוד חזק)( (את )?(ה)?(קול|עוצמה|ווליום))?$")) {
                return volume(volumeRing ? "צלצול" : "", t.matches(".*(תגביה|הגבה|תגביהי|תגבה|להגביה|תעלה|למעלה|חזק|תגביר).*") ? 1 : volumeDir);
            }
            if (t.matches("^(פחות|קצת פחות|תנמיך|תנמיך עוד|למטה|עוד למטה|תוריד|חלש|יותר חלש|עוד חלש|נמוך|יותר נמוך)( (את )?(ה)?(קול|עוצמה|ווליום))?$")) {
                return volume(volumeRing ? "צלצול" : "", -1);
            }
        }
        // efrul-port: skills - "תמשיך" כשהשיר מושהה = המשך השמעה
        if (t.matches("^(המשך|תמשיך|נגן|תנגן|תמשיך לנגן|המשך לנגן|(?:תמשיך|המשך)(?: עם)?(?: את)? (?:ה)?(?:שיר|שירים|מוזיקה|מוסיקה|ניגון|השמעה)|תמשיך להשמיע|הפעל|תפעיל)$") && paused()) {
            return new Reply("ממשיך").act(Action.Kind.PLAY, null, PLAY_RESUME);
        }
        if (t.matches("^(המשך|תמשיך|תמשיך לנגן|המשך לנגן|תמשיך את השיר|תמשיך להשמיע|תמשיך את המוזיקה)$") && !playing() && externalMusic()) {
            return new Reply("ממשיך").act(Action.Kind.PLAY, null, PLAY_EXT_RESUME);
        }
        if (t.matches("^(המשך|תמשיך|עוד|הלאה|ועוד|המשך לקרוא|תמשיך לקרוא)$")) return more();
        // "מתי פרשת וישב", "מתי היה יום שישי של פרשת וישב"
        Reply pd = parashaDate(t);
        if (pd != null) return pd;
        // תשובה ל"לאן לנווט?" - לפני שאר הבקשות ("תל אביב" לבד לא ינגן שיר)
        if (lastReply != null && lastReply.text != null && lastReply.text.startsWith(Navigate.ASK)
                && System.currentTimeMillis() - offeredAt < 2 * 60 * 1000L && Navigate.parse(t) == null && Maps.parse(t) == null) {
            Reply f = navFollowUp(t);
            lastReply = null; // תשובה אחת לשאלה
            if (f != null) return f;
        }
        Reply ext = extra(t, raw);
        if (ext != null) return ext;
        // תשובה ל"באיזו עיר?" (18.12.2026: "לא יודע שעות בחו\"ל" - "לונדון" לבד לא הובן)
        if (lastReply != null && WorldClock.ASK_TITLE.equals(lastReply.title)
                && System.currentTimeMillis() - offeredAt < 2 * 60 * 1000L) {
            Reply f = WorldClock.followUp(t, System.currentTimeMillis());
            if (f != null) return f;
        }
        // מספר לבד אחרי "באיזו תחנה?" (18.12.2026: "לא מבין את המילה תחנה")
        if (lastReply != null && STOP_ASK.equals(lastReply.title)
                && System.currentTimeMillis() - offeredAt < 2 * 60 * 1000L) {
            Reply f = stopFollowUp(t);
            if (f != null) return f;
        }
        Reply wc = WorldClock.answer(t, System.currentTimeMillis()); // efrul-port: skills - "מה השעה בניו יורק"
        if (wc != null) return wc;
        if (t.matches(".*(מה השעה|מה השעה עכשיו|כמה השעה|השעה עכשיו).*")) return time();
        if (t.matches(".*(פרשת השבוע|פרשת שבוע|איזו פרשה|איזה פרשה|מה הפרשה|פרשה השבוע).*")) return parasha(t.contains("הבא"));
        if (t.matches(".*(תאריך עברי|איזה תאריך עברי|מה התאריך העברי).*")) return date(true);
        if (t.matches(".*(מה התאריך|איזה תאריך|איזה יום היום|מה היום|תאריך היום|איזה יום).*")) return date(false);

        if (t.matches(".*(מה יש לי|מה מתוכנן|מה בלוח|לוח השנה|לוח שנה|יומן|אירועים|פגישות).*")) {
            int off = DayRef.offset(t);
            Matcher bare = Pattern.compile("^(?:מה )?(?:יש לי )?(?:ה|ב)?יומן (?:של |ל|ב)?(ראשון|שני|שלישי|רביעי|חמישי|שישי|שבת)$").matcher(t);
            if (bare.find()) off = DayRef.to(bare.group(1), Calendar.getInstance().get(Calendar.DAY_OF_WEEK));
            return off == 0 && t.contains("שבוע") ? agenda(0, 7) : agenda(off, 1);
        }
        // תוספות לחיוג (מהיומן, 17.12.2026): "תתקשר לאבא עוד ארבע דקות" - תזכורת; "התקשר שוב על רמקול" - רמקול
        if ((m = Pattern.compile("^(תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|תתקשרי|התקשרי)( אליו(?= )| אליה(?= )| אל(?= )| ל-| ל|)\\s*(.+?)\\s+(?:ב)?עוד\\s+(.+?(?:דקות|דקה|שעה|שעות|שניות))$").matcher(t)).find()
                && commandDepth < 3) {
            String req = "תזכיר לי בעוד " + m.group(4) + " להתקשר ל" + stripL(m.group(3));
            commandDepth++;
            try {
                return handleInner(req, normalize(req));
            } finally {
                commandDepth--;
            }
        }
        if (t.matches("^(תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|תתקשרי|התקשרי) .*(רמקול|ספיקר|דיבורית)$")) {
            String rest = t.replaceFirst("\\s*(ש)?(ה)?(שיחה )?(תהיה |יהיה )?(על |ב|עם )(ה)?(רמקול|ספיקר|דיבורית)$", "").trim();
            if (!rest.equals(t)) {
                Reply r = rest.matches("^\\S+( אליו| אליה)?( שוב| עוד פעם| פעם נוספת)?$")
                        ? (rest.matches("^\\S+ (אליו|אליה)$") && lastPerson != null && !lastPerson.numbers.isEmpty()
                            ? askCall(lastPerson.name, lastPerson.numbers.get(0)) : redial())
                        : handleInner(rest, normalize(rest));
                return onSpeaker(r);
            }
        }
        if (t.matches("^(תתקשר|התקשר|חייג|תחייג)( אליו| אליה)? (שוב|עוד פעם|פעם נוספת|בשנית)$|^(חיוג חוזר|חייג שוב)$|^(תתקשר|התקשר|חייג|תחייג)( שוב)? (ל|אל ה)(מספר|מישהו|אחד) (ה)?אחרון( שחייגתי| שהתקשרתי)?( אליו)?$")) {
            return redial();
        }
        if (t.matches("^(תתקשר|התקשר|חייג) אליו$") && lastPerson != null && !lastPerson.numbers.isEmpty()) {
            return askCall(lastPerson.name, lastPerson.numbers.get(0));
        }
        // "תתקשרה" לבד (יומן 20.12.2026: חיפש איש קשר בשם "ה") - שואלים למי
        if (t.matches("^(תתקשר|התקשר|חייג|תחייג|תתקשרי|התקשרי|תתקשרה|התקשרה|תתקשרו)( בבקשה| לי)?$")) {
            Reply r = new Reply("למי להתקשר? למשל: \"תתקשר לאמא\".");
            r.title = "שיחה";
            return r;
        }
        if ((m = Pattern.compile("^(תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|תתקשרי|התקשרי)( אליו(?= )| אליה(?= )| אל(?= )| ל-| ל| (?=\\S))(.+)$").matcher(t)).find()) {
            return call(spelled(stripL(m.group(3))));
        }
        if ((m = Pattern.compile("^(מה )?(ה)?(מספר|טלפון|מספר הטלפון|הטלפון|המספר)( של| ל)\\s*(.+)$").matcher(t)).find()) {
            return number(m.group(5));
        }

        if ((m = Pattern.compile("^(תזכיר לי|הזכר לי|תזכורת|תזכירי לי|תעשה לי תזכורת|קבע תזכורת)\\s*(.*)$").matcher(t)).find()) {
            return remind(m.group(2));
        }
        // "מחק תזכורת" בלי לומר איזו: אחת - נמחקת; כמה - בוחרים מרשימה
        if (t.matches("^(מחק|בטל|תמחק|תבטל|הסר|תסיר|מחקי|בטלי)( את)? (ה)?תזכורת$")) {
            List<Reminders.Item> all = Reminders.all(ctx);
            if (all.isEmpty()) return new Reply("אין תזכורות פתוחות.");
            if (all.size() == 1) return deleteReminder("1");
            java.util.Calendar now = java.util.Calendar.getInstance();
            Reply r = new Reply("איזו תזכורת למחוק?");
            for (int i = 0; i < all.size(); i++) {
                Reminders.Item it = all.get(i);
                r.choices.add(new Action(Action.Kind.ASK, it.text + " - " + it.when(now), "מחק תזכורת " + (i + 1)));
            }
            return r;
        }
        // "תמחק את שתי התזכורות האחרונות" (יומן 21.12.2026: הציע "מתי קו 2")
        Reply several = deleteReminders(t);
        if (several != null) return several;
        // "מרחק" - כך המזהה שומע לפעמים "מחק"
        if ((m = Pattern.compile("^(מחק|מרחק|בטל|תמחק|תבטל|הסר|תסיר|מחקי|בטלי)( את)? (ה)?תזכורת( מספר)?\\s+(.+)$").matcher(t)).find()) {
            return deleteReminder(m.group(5));
        }
        if ((t.matches(".*(אילו|איזה|מה ה|רשימת ה|הקרא את ה|תקריא את ה)?תזכורות.*") || t.matches("^(מה|איזו|אילו|יש) (ה)?תזכורת( יש לי)?$"))
                && !t.contains("מחק") && !t.contains("בטל")) {
            return listReminders();
        }
        if (t.matches("^(מחק|בטל|תמחק|תבטל|נקה) (את )?(כל )?(ה)?תזכורות$")) {
            pendingClearReminders = true;
            return new Reply("למחוק את כל התזכורות?").act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
        }

        // efrul-port: whatsapp - "תכתוב לאבא" בלי תוכן: הודעה לאיש קשר, לא פתק "לאבא"
        if ((m = Pattern.compile("^(תכתוב|כתוב) (?:הודעה )?ל-?(\\S+(?: \\S+)?)$").matcher(t)).find()
                && !m.group(2).matches("^(י|עצמי|רשימה|פתק|יומן|זכרון)( .*)?$") && knowsContact(m.group(2))) {
            return new Reply("מה לכתוב ל" + m.group(2) + "? למשל: \"שלח הודעה ל" + m.group(2) + " שאני בדרך\".");
        }
        if (t.matches("^(תעשה |תיצור |צור |תפתח |פתח |תכתוב |כתוב |תרשום |רשום )?(לי )?(פתק|פתק חדש|פתק בבקשה)( חדש)?$")) {
            noteAskAt = System.currentTimeMillis();
            Reply r = new Reply("מה לרשום בפתק?");
            r.title = "פתק חדש";
            r.speech = "מה לרשום?";
            r.act(Action.Kind.ASK, "הכתבה ארוכה", "הכתבה");
            return r;
        }
        if ((m = Pattern.compile("^(רשום|תרשום|תרשמי|רשמי|פתק|תכתוב|כתוב|שמור פתק|תשמור|רשום פתק|פתק חדש)( ש(?=ה\\S|אני |אנחנו |אבא |אמא |אין |אפשר |יש |לא |צריך|מחר |היום )| לי| פתק|:)?\\s*(.+)$").matcher(t)).find()
                && !m.group(3).matches("^(ים|ים שלי)$")) {
            // efrul-port: understanding - "תכתוב סוכר לרשימה" = רשימת הקניות, לא פתק "סוכר לרשימה"
            Matcher sl = Pattern.compile("^(.+?) (?:אל |ל-?)(?:רשימת הקניות|רשימת קניות|הרשימה|רשימה|הקניות|קניות)$").matcher(m.group(3));
            if (m.group(2) == null && m.group(1).matches("תכתוב|כתוב|רשום|תרשום") && sl.find()) {
                Reply shop = shopping("תוסיף " + sl.group(1) + " לרשימת הקניות", "תוסיף " + sl.group(1) + " לרשימת הקניות");
                if (shop != null) return shop;
            }
            // "תשמור עותק של ההגדרות", "תרשום בקניות סוכר": הפועל כללי, והפירוש המלא ברור יותר מפתק
            Reply other = Meaning.instead(this, raw, "note_add");
            return other != null ? other : addNote(m.group(3));
        }
        if (t.matches(".*(מה רשמתי|הפתקים|פתקים|תקרא פתקים|הקרא פתקים|מה כתבתי).*") && !t.startsWith("מחק")) {
            return listNotes();
        }
        if (t.matches("^(מחק|נקה|תמחק) (את )?(כל )?(ה)?פתקים$")) {
            pendingClearNotes = true;
            return new Reply("למחוק את כל הפתקים?").act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
        }

        // אפליקציות חיצוניות: בקשה שמתחילה בביטוי פתיחה של אחת מהן ("איפה יש...") - רק אחרי הכללים המובנים
        Reply appLate = stepping ? null : apps.late(t);
        if (appLate != null) return appLate;
        String q = wikiQuery(t);
        if (q != null) return lookup(q, true);
        // שאלת ידע ("מה בירת צרפת", "מי המציא את הטלפון") - תשובה מתוך הערך בקובצי ה-ZIM
        Knowledge.Q know = Knowledge.parse(t);
        if (know != null) return fact(know);
        // "שמות יג" - ספר והפניה בלי פועל; שם של אפליקציה בלי "פתח" (22.12.2026)
        Reply place = barePlace(t);
        if (place != null) return place;
        Reply bareApp = bareApp(t);
        if (bareApp != null) return bareApp;
        // שם של פקודה עם שגיאת הכתבה קטנה - כשאף כלל לא הבין, לפני ניחוש ערך מהמשפט כולו
        Reply near = fuzzyCommand(t);
        if (near != null) return near;
        // בקשה מוכרת עם שגיאת הכתבה של אות ("מתי השקיע") - מבצעים אותה במקום להציע
        String fix = Suggest.nearExact(t);
        if (fix != null && commandDepth < 3) {
            commandDepth++;
            try {
                Reply fixed = handleInner(fix, normalize(fix));
                if (fixed != null && !fixed.notUnderstood) {
                    Files.log("תוקן לבקשה מוכרת: " + fix);
                    if (!fixed.error) fixed.text += "\n(הבנתי: \"" + fix + "\")";
                    return fixed;
                }
            } finally {
                commandDepth--;
            }
        }
        // efrul-port: phrasing, learned - בהרצה החוזרת של ניסוח/בחירה שנלמדה: אם לא הובן, לא מנחשים
        if (Phrasing.busy() || Learned.busy()) return null;
        // חלק של משפט עם "ואז" שלא הובן: לא מנחשים ערך - המשפט כולו יטופל כרגיל
        // הבנה כללית: פעולה ונושא בכל הטיה ובכל סדר, לפי מה שיש בטלפון - לפני הניחושים
        if (Meaning.busy()) return null;
        Reply meant = Meaning.run(this, raw, t);
        if (meant != null) return meant;
        if (Mishear.busy()) return null;
        if (stepping && commandDepth == 0) return null;
        // "תפעיל את <שם>" בלי המילה "שיר" - אם יש שיר כזה בטלפון, משמיעים אותו
        Reply song = playByNameOnly(t);
        if (song != null) return song;
        // efrul-port: learned - בקשה שבפעם הקודמת לא הובנה והמשתמש בחר לה הצעה: הבחירה רצה ישר
        Reply learned = Learned.run(this, t);
        if (learned != null) return learned;
        // "תודה רבה. אבא" - תודה ואחריה בקשה (יומן 21.12.2026; "תודה רבה" לפני הבקשה הוא לפעמים רק רעש)
        Matcher th = THANKS.matcher(t);
        if (th.find()) return handleInner(th.group(1), th.group(1));
        // "מים אחרונים חובה": משפט שמופיע ברצף בספרים - חיפוש בהם (איש קשר בשם הזה קודם)
        Reply quote = quote(t);
        if (quote != null) {
            Reply person = bareContact(t);
            return person != null ? person : quote;
        }
        // מילה שההכתבה שיבשה: מילה שנשמעת דומה ומתאימה למשפט
        Reply misheard = Mishear.rescue(this, t);
        if (misheard != null) return misheard;
        // efrul-port: nlu - המסווג הקטן: כוונה בטוחה -> אותה בקשה בניסוח שהכללים מכירים
        Reply nlu = NluHook.fallback(this, t);
        if (nlu != null) return nlu;
        // efrul-port: typo - גרסה מתוקנת (שגיאת הקלדה/הכתבה) שהכללים מבינים; גרסה לא בטוחה תוצע ב"לא הבנתי"
        Reply typo = TypoRescue.rescue(this, t);
        if (typo != null) return typo;
        // לא זוהתה בקשה: אולי זה שם של ערך
        Reply r = lookup(t, false);
        if (r != null) return r;
        // רשימת סכומים בשורה אחת ("לחם 7 גבינה 15 דבק 6") - כשאין לה פירוש אחר
        if (Calc.isAmountPairs(raw)) {
            Reply sr = sumList(raw);
            if (sr != null) return sr;
        }
        // "מצא את ישיבה": בלי המילה "קובץ" או "תיקייה"
        Reply there = files.named(t, true);
        if (there != null) return there;
        // שם של איש קשר לבד ("אבא", "סבתא נייד") - הצעה להתקשר
        Reply who = bareContact(t);
        if (who != null) return who;
        Reply voice = voicemail(t);
        if (voice != null) return voice;
        return offerBooks(t, Meaning.tidy(this, t, TypoRescue.offers(t, NluHook.notUnderstood(this, t, notUnderstood(t, commandNames()))))); // efrul-port: nlu, typo
    }

    private static final java.util.regex.Pattern VOICEMAIL = java.util.regex.Pattern.compile("^(?:[אה]?תה? ?קולי|[עא]תה (?:קולי|קול אי|קורא לי)|ת[אה] ?קול)$");

    /** "אתה קולי", "אתה קורא לי" (31.12.2026): כך נשמע "תא קולי". מציעים, כשיש פקודה או איש קשר בשם הזה. */
    private Reply voicemail(String t) {
        if (!VOICEMAIL.matcher(t).matches()) return null;
        for (String name : new String[]{"תא קולי", "התא הקולי"}) {
            String say = commandNames().contains(name) ? name : null;
            if (say == null) {
                Reply who = bareContact(name);
                if (who == null || who.actions.isEmpty()) continue;
                say = "תתקשר ל" + name;
            }
            Reply r = new Reply("התכוונת ל\"" + name + "\"?");
            r.title = "התכוונת ל…?";
            Action a = new Action(Action.Kind.ASK, say, say);
            r.actions.add(a);
            r.offer = new ArrayList<>();
            r.offer.add(a);
            return r;
        }
        return null;
    }

    /** בהרצה החוזרת אחרי Reword: לא משנים שוב. */
    private boolean rewording;

    Reply extra(String t, String raw) {
        Matcher m;
        Reply clear = clearChat(t);
        if (clear != null) return clear;
        Reply update = updateAsk(t);
        if (update != null) return update;
        // גיבוי/שחזור הגדרות - לפני ה"שומר" (אחרת "תשמור את ההגדרות" נרשם כפתק)
        Reply backup = settingsBackup(t);
        if (backup != null) return backup;
        // סכום של רשימה: "חשב לי את הסכום הכולל הבא: אבא 60 אמא 35" (גם שורות מפתק) - לפני התחבורה
        Matcher sm = Calc.SUM.matcher(raw.trim());
        if (sm.find()) {
            Reply sr = sumList(sm.group(1) != null ? sm.group(1) : sm.group(2));
            if (sr != null) return sr;
        }
        // רשימת סכומים שהודבקה בלי בקשה (שורות "שם 550") - הסכום שלה
        if (raw.indexOf('\n') > 0 && Calc.isAmountList(raw)) {
            Reply sr = sumList(raw);
            if (sr != null) return sr;
        }
        // "מה הגרסה", "איזו גרסה מותקנת"
        if (t.matches("^(מה|איזו|איזה|באיזו|באיזה|מהי)( מספר)? (ה)?גרס[הא]( (של|שלך|שלי|של העוזר|של עוזר אישי|מותקנת|המותקנת|יש לי|יש לך|אתה|זו|זאת|הנוכחית))*$|^(מספר )?(ה)?גרס[הא]( שלך| של העוזר)?$")) {
            String v = SettingsActivity.versionName(ctx);
            Reply r = new Reply(v.length() > 0 ? v : "לא הצלחתי לברר את מספר הגרסה.");
            r.title = "עוזר אישי";
            return r;
        }
        Reply model = ModelImport.command(this, t); // efrul-port: lite - "ייבא את מודל ההכתבה"
        if (model != null) return model;
        // "פתח את קבצי הספרים הדחוסים" - לפני חיפוש הקבצים ("פתח את ... קבצי") (21.12.2026)
        if (t.matches(DELETE_ORIGINALS_RX)) return askOriginals("הקבצים האלה כבר נפתחו.", "אין בטלפון קובצי ספרים דחוסים שכבר נפתחו.");
        if (t.matches("^(פתח|תפתח|חלץ|תחלץ|פרוס|תפרוס)( את)? (ה)?(קבצי|קובצי) (ה)?ספרים (?:ה?דחוסים|ה?דחופים|את רוצים|ה?רוצים)$")) return unpackSeforim();
        // "רשימת הספרים", "איך לחפש בספרים", "חפש בספרים ..." - לפני הקניות ("רשימ") והקבצים ("חפש")
        if (!t.matches("^(פתח|תפתח|תפתחי)( את)? .*") || !appExact(t.replaceFirst("^(פתח|תפתח|תפתחי)( את)? ", ""))) {
            Reply books = booksAsk(t);
            if (books != null) return books;
        }
        Reply minyan = minyan(t);
        if (minyan != null) return minyan;
        // תחבורה ציבורית דרך מובידוס: "מתי האוטובוס בתחנה 2186", "קו 71", "איך מגיעים מ... ל..."
        Reply tr = transcribeCmd(t);
        if (tr != null) return tr;
        // ניווט וחיפוש במפה באפליקציה שהמשתמש בחר ("נווט לחיפה", "חפש במפה בית כנסת") - לפני התחבורה הציבורית
        Reply nav = navigate(t);
        if (nav != null) return nav;
        Reply bus = transit(t);
        if (bus != null) return bus;
        // ניווט וחיפוש כתובת באפליקציית מפות (OsmAnd / Organic Maps / ויז...)
        Reply map = maps(t);
        if (map != null) return map;
        // חיפוש קבצים במכשיר: "חפש קובץ...", "פתח את המסמך..."
        Reply file = findFile(t, raw);
        if (file != null) return file;
        // האפליקציות הנלוות (שעון, פנקס, לוח, מקליט) - לפני הקניות והכלים, כדי ש"הוסף לפתק האחרון..." לא ייתפס כקניות
        Reply comp = companion(t, raw);
        if (comp != null) return comp;
        Reply list = shopping(t, raw);
        if (list != null) return list;
        Reply dev = phoneTools(t, raw);
        if (dev != null) return dev;
        // ספרי אוצריא: "קרא ברכות ב א", "חפש בספרים ..."
        Reply sf = seforim(t, raw);
        if (sf != null) return sf;
        // פתקים: חיפוש
        if ((m = Pattern.compile("^(מה רשמתי|חפש בפתקים|תחפש בפתקים|מצא בפתקים|יש פתק|יש לי פתק)\\s+(על|לגבי|בנושא|עם|של|ש)?\\s*(.+)$").matcher(t)).find()) {
            return searchNotes(m.group(3));
        }
        // שעון מעורר וטיימר
        // "תעשה לי שעון מעורר", וגם "שמעון מאורל" כפי שנשמע (יומן 20.12.2026)
        if ((m = Pattern.compile("^(תעיר אותי|תעירי אותי|הער אותי|תעיר|השכמה|(תכוון |כוון |תקבע |קבע |תפעיל |הפעל |תעשה |תעשה לי |תכין |תכין לי |תשים |שים )?"
                + "(?:שעון מעורר|שמעון מאורל|שמעון מעורר|שעון מאורר|שעון מאורל|שעון מעוררת|שעון מעיר))\\s*(ל|ב-|ל-)?\\s*(.*)$").matcher(t)).find()) {
            return alarm(m.group(4));
        }
        // "תעשה (לי) (את) טיימר ל-36 דקות" (יומן 17.12.2026)
        if ((m = Pattern.compile("^(תפעיל |הפעל |תקבע |קבע |תכוון |כוון |(?:תעשה|תעשי|תכין|תשים|שים)(?: לי)?(?: את)? )?(טיימר)\\s*(של|למשך|ל-|ל)?\\s*(.*)$").matcher(t)).find()) {
            return timer(m.group(4));
        }
        // SMS
        if ((m = Pattern.compile("^(שלח|תשלח|שלחי|תשלחי)((?: (?:הודעה|הודעת|את|סמס|מסרון|טקסט|הודעת טקסט))*)\\s+(ל-|אל |ל)\\s*(.+)$").matcher(t)).find()) {
            return sms(m.group(4));
        }
        // תזכורת או פתק שמזכירים "סוללה"/"חצות" - לא לבצע אותם, רק לרשום
        if (t.matches("^(תזכיר|הזכר|תזכורת|תזכירי|תעשה לי תזכורת|קבע תזכורת|רשום|תרשום|תרשמי|רשמי|פתק|תכתוב|כתוב|שמור פתק|תשמור|תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|תתקשרי|התקשרי|מה המספר|המספר של|מה הטלפון|הטלפון של|מספר של|טלפון של).*")) {
            return null;
        }
        // "מה זה פנס" / "מי היה..." - שאלה לאנציקלופדיה; רק תרגיל חשבון נבדק כאן
        if (t.matches("^(מי |מה זה|מה זאת|מה זו|מה פירוש|מה הפירוש|מה המשמעות).*")) {
            if ((m = Pattern.compile("^(מה זה|מה זאת|מה זו)\\s+(.+)$").matcher(t)).find()) return calc(m.group(2));
            return null;
        }
        // סיכום יומי, דף יומי, המרת תאריכים, המרת יחידות, כינויים
        Reply more = moreTools(t);
        if (more != null) return more;
        // סוללה, פנס, צלצול, עוצמה
        if (t.matches(".*(סוללה|בטריה|בטרייה|כמה טעינה|מצב הטעינה).*")) return battery();
        // "הפנס של האופניים נשבר", "תנמיך את הלהבה": יש במשפט דבר שהטלפון לא מכיר - לא מבצעים מיד, וההבנה הכללית שוקלת
        boolean odd = Understand.foreign(t);
        if (!odd && t.matches(".*(פנס|הפנס)( .*|$)")
                && !t.matches(".*(רחוב|רח'|שדרות|שד'|סמטת|נווט|תנווט|כתובת).*")) { // efrul-port: corpus - "נווט לרחוב הפנס" הדליק את הפנס
            boolean off = t.matches(".*(כבה|תכבה|לכבות|כבי|תכבי|תסגור|סגור|לסגור).*");
            return torch(!off);
        }
        if (t.matches(".*(בטל|תבטל|הפסק|תפסיק|צא מ|לצאת מ)\\s*(את )?(ה)?(מצב שקט|השתקה|מצב רטט|רטט).*")
                || t.matches(".*(מצב רגיל|הפעל צלצול|תפעיל צלצול|החזר צלצול|תחזיר צלצול|תחזיר את הצלצול).*")) {
            return ringer(android.media.AudioManager.RINGER_MODE_NORMAL);
        }
        if (t.matches(".*(מצב רטט|רק רטט|תעביר לרטט|העבר לרטט).*")) return ringer(android.media.AudioManager.RINGER_MODE_VIBRATE);
        if (t.matches(".*(מצב שקט|השתק את הטלפון|תשתיק את הטלפון|השתק|תשתיק).*")) return ringer(android.media.AudioManager.RINGER_MODE_SILENT);
        // efrul-port: skills - בהירות המסך, ועוצמה למספר
        Reply br = brightness(t);
        if (br != null) return br;
        Reply vt = volumeTo(t);
        if (vt != null) return vt;
        if (t.matches(".*(הכי חזק|עוצמה מקסימלית|עוצמה מלאה).*")) return volume(t, 2);
        // efrul-port: typo - "תנמיך את בהירות המסך", "תנמיך את האש" אינם עוצמת הקול (לא לבצע משהו אחר)
        boolean bright = t.matches(".*(הגבר|תגביר|הנמך|תנמיך|תגביה|הגבה|להגביר|להנמיך|להגביה)\\S*( לי)?( קצת)?( את)? (ה)?(בהירות|אש|חימום|תנור|מזגן|תאורה|גז|אור)( .*|$)");
        if (!bright && !odd && t.matches(".*(הגבר|תגביר|הגבירי|תגבירי|תגביה|הגבה|תגביהי|הגביהי|להגביה|יותר חזק|חזק יותר|תעלה את ה?(קול|עוצמה|ווליום|מוזיקה|מוסיקה)|להגביר).*")) return volume(t, 1);
        if (!bright && !odd && t.matches(".*(הנמך|תנמיך|הנמיכי|תנמיכי|יותר חלש|חלש יותר|תוריד את ה?(קול|עוצמה|ווליום|מוזיקה|מוסיקה)|להנמיך).*")) return volume(t, -1);
        // WiFi, בלוטות', פתיחת אפליקציות
        Reply radio = radios(t);
        if (radio != null) return radio;
        if ((m = Pattern.compile("^(פתחי|תפתחי|פתח|תפתח|כנס ל|תיכנס ל|תכנס ל|היכנס ל|הפעל את|תפעיל את)\\s*(את )?(אפליקציית |האפליקציה |אפליקציה |יישום |היישום )?(.+)$").matcher(t)).find()) {
            Reply app = openApp(m.group(4));
            if (app == null) app = openAppFor(m.group(4));
            if (app != null) return app;
        }
        // לוח עברי: עומר, ראש חודש, חגים
        Holidays.Holiday hol = Holidays.find(t);
        if (hol == null && t.matches(".*(ספירת העומר|לעומר|בעומר|העומר).*")) return omer();
        if (t.contains("ראש חודש")) return roshChodesh();
        if (hol != null && t.matches(".*(מתי|כמה ימים|כמה זמן|עוד כמה|באיזה תאריך|באיזה יום|תאריך).*")) return holiday(hol, t);
        // זמני היום
        Reply z = zmanim(t);
        if (z != null) return z;
        // מחשבון
        if ((m = Pattern.compile("^(כמה זה|כמה יוצא|כמה|תחשב לי|תחשב|חשב לי|חשב|תחשבי|חשבי|מה התוצאה של|מה זה|מה יוצא|מה)\\s+(.+)$").matcher(t)).find()) { // "מה" - efrul-port: understanding
            Reply c = calc(m.group(2));
            if (c != null) return c;
        }
        // "חמש בחזקת שתיים", "שורש ממספר 16", "תגיד לי מה החזקה של 5" - לא מתחילים במספר או ב"כמה"
        if (t.matches("^(?:תגיד לי |אמור לי |תגידי לי )?(?:מה )?(?:ה)?(?:שורש|חזקה)( .*|$)") || t.matches("^\\S+(?: \\S+){0,3} (?:בחזקת \\S+(?: \\S+)?|בריבוע|בשלישית)$")) {
            Reply c = calc(t.replaceFirst("^(?:תגיד לי |אמור לי |תגידי לי )?(?:מה )?", ""));
            if (c != null) return c;
        }
        if (t.matches("^[\\d(\\-].*")) {
            Reply c = calc(t);
            if (c != null) return c;
        }
        // "אלף כפול שתיים", "ארבעת אלפים מאתיים לחלק לשתיים" - תרגיל שמתחיל במספר במילים (יומן 17.12.2026)
        if (t.matches(".*(?<![א-ת])(כפול|כפל|חלקי|לחלק|מחולק|ועוד|פלוס|פחות|מינוס|אחוז)(?![א-ת]).*")) {
            String[] fw = t.trim().split("\\s+");
            if (HebNum.big(fw, 0) != null || HebNum.parse(fw, 0) != null) {
                Reply c = calc(t);
                if (c != null) return c;
            }
            // "כמה זה יוצא 10.2 כפול 3": מספר עשרוני אחרי מילים מיותרות (יומן 26.12.2026; במספר שלם זה כבר עבד)
            Matcher dec = Pattern.compile("(?<![\\d.])(\\d+(?:\\.\\d+)?(?: (?:כפול|חלקי|לחלק ל-?|ועוד|פלוס|פחות|מינוס) ?\\d+(?:\\.\\d+)?)+)$").matcher(t.replaceAll("[?!.]+$", ""));
            if (t.matches(".*\\d\\.\\d.*") && dec.find()) {
                Reply c = calc(dec.group(1));
                if (c != null) return c;
            }
        }
        return null;
    }

}
