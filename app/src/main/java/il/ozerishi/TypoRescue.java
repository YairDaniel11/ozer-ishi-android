// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/Brain.java (rescue, suggestions)
package il.ozerishi;

import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * החיבור של תיקון שגיאות ההקלדה וההכתבה ({@link TypoFix}) לשרשרת הכללים (Assistant.handleInner, אחרי שאף כלל לא
 * הבין, אחרי fuzzyCommand, Suggest.nearExact והמסווג {@link NluHook}, לפני ניחוש ערך מהאנציקלופדיה): כל גרסה
 * מתוקנת "בטוחה" שכל המילים בה מוכרות (או שתוקן בה רק הפועל, המילה הראשונה) רצה שוב דרך הכללים, והראשונה שהובנה
 * זוכה; גרסה לא בטוחה נשמרת ומוצעת בכפתור ב"לא הבנתי" ({@link #offers}).
 * <p>
 * הסדר מול המסווג נקבע במדידה ("מבחן העוזר", 17.12.2026): המסווג קודם - הוא מבין ניסוח אחר (רבים, נרדפות), והתיקון
 * רק שגיאות כתיב; תיקון לפני המסווג "גנב" ממנו בקשות ("טלפן" -> "טלפון", "תכתבו הודעה" -> "תכתוב").
 * <p>
 * לא מבצעים לבד: מחיקה/ביטול/איפוס, "כן"/"לא" (אישור של שאלה פתוחה), וחיוג מיד (הגדרת "חיוג בלי אישור") - כל אלה
 * רק מוצעים. שליחת הודעה תמיד שואלת לפני שליחה (handlePending), גם בלי התיקון.
 */
final class TypoRescue {
    private TypoRescue() {
    }

    /** כמה גרסאות מתוקנות לנסות, וכמה להציע ב"לא הבנתי". */
    static final int TRY = 12, OFFERS = 2;

    /** לבדיקות: לכבות את התיקון (מדידה לפני/אחרי). */
    static boolean off;

    /** בתוך הרצה חוזרת של גרסה מתוקנת (מונע רקורסיה, ומונע ניחוש ערך מהאנציקלופדיה לגרסה). */
    private static int depth;

    static boolean busy() {
        return depth > 0;
    }

    /** "לא הובן" בתוך הרצה חוזרת (בלי ניחוש ערך ובלי "לא הבנתי" עם הצעות). */
    private static AssistantBase.Reply stop() {
        AssistantBase.Reply r = new AssistantBase.Reply("");
        r.notUnderstood = true;
        r.error = true;
        return r;
    }

    /** ההצעות שנשמרו ל-{@link #offers} - לבקשה האחרונה שלא הובנה. */
    private static String offerFor;
    private static List<String> offerList;

    /** מחיקה, ביטול, ניקוי, איפוס: לא מבצעים על סמך ניחוש של מילה ("תמחק את רשימת המשימות" אינה "נקה את השיחה"). */
    static final Pattern DANGER = Pattern.compile("^(אפשר |תוכל )?(מחק|תמחק|תמחוק|למחוק|בטל|תבטל|לבטל|הסר|תסיר|להסיר"
            + "|נקה|תנקה|לנקות|אפס|תאפס|לאפס|שכח|תשכח|לשכוח)( |$)");

    /**
     * תשובה לגרסה מתוקנת שהובנה, או null. בכל מקרה שומר את ההצעות (גרסאות לא בטוחות שכל המילים בהן מוכרות).
     */
    static AssistantBase.Reply rescue(Assistant a, String t) {
        if (depth > 0) return stop(); // בתוך הרצה חוזרת: הגרסה הזו לא הובנה - שהבאה תנסה
        offerFor = null;
        offerList = null;
        if (off || NluHook.busy() || a.stepping || a.commandDepth > 0) return null;
        if (t.length() < 3 || t.length() > 80) return null;
        Set<String> known, extra;
        List<TypoFix.Candidate> cs;
        List<String> cmds;
        try {
            cmds = a.commandNames();
            known = names(a.ctx, cmds);
            extra = extraWords(a.ctx, cmds);
            cs = TypoFix.candidates(t, known, extra, TRY);
        } catch (Throwable e) {
            Files.log("תיקון שגיאות נכשל: " + e);
            return null;
        }
        if (cs.isEmpty()) return null;
        List<String> offers = new ArrayList<>();
        double was = -1;
        depth++;
        try {
            for (TypoFix.Candidate c : cs) {
                if (DANGER.matcher(c.text).find() || AssistantBase.YES.matcher(c.text).matches()
                        || AssistantBase.NO.matcher(c.text).matches()) continue;
                // נשארו מילים לא מוכרות: כנראה משפט על משהו אחר ולא פקודה עם שגיאת הקלדה - חוץ מתיקון של הפועל בלבד,
                // שאחריו בא תוכן חופשי ("תרשמו סוכר לרשימה" -> "תרשום סוכר לרשימה", בלי "לתקן" את הסוכר)
                boolean full = TypoFix.unknownWords(c.text, known, extra) == 0;
                if (!c.sure || !full && !c.firstOnly) {
                    if (!full || offers.size() >= OFFERS || offers.contains(c.text)) continue;
                    // הצעה רק כשהגרסה המתוקנת דומה לבקשה מוכרת יותר מהמקור ("תפעיל את כרום" אינו "תפעיל את כיום")
                    if (was < 0) was = Suggest.bestScore(t, cmds);
                    double now = Suggest.bestScore(c.text, cmds);
                    if (now >= 0.66 && now > was) offers.add(c.text);
                    continue;
                }
                AssistantBase.Reply r = a.handleInner(c.text, AssistantBase.normalize(c.text));
                if (r == null || r.notUnderstood) continue;
                if (immediateCall(r)) {
                    // "חיוג בלי אישור" - לא מחייגים על סמך תיקון: מציעים, והבחירה מריצה את הבקשה המתוקנת
                    offers.remove(c.text);
                    offers.add(0, c.text);
                    if (offers.size() > OFFERS) offers.remove(offers.size() - 1);
                    continue;
                }
                Files.log("תיקון: \"" + t + "\" -> \"" + c.text + "\"");
                if (!r.error && r.text != null) r.text += "\n(הבנתי: \"" + c.text + "\")";
                return r;
            }
        } finally {
            depth--;
        }
        offerFor = t;
        offerList = offers;
        return null;
    }

    private static boolean immediateCall(AssistantBase.Reply r) {
        for (AssistantBase.Action x : r.actions) if (x.label == null && x.kind == AssistantBase.Action.Kind.CALL) return true;
        return false;
    }

    /**
     * "לא הבנתי" / "התכוונת ל...?": הגרסאות המתוקנות קודם (עד 3 הצעות בסך הכול), כל אחת כפתור ASK שאפשר לבחור
     * גם בקול ("הראשון", "כן" - pickOffered). תשובה אחרת חוזרת כמו שהיא.
     */
    static AssistantBase.Reply offers(String t, AssistantBase.Reply r) {
        List<String> fix = t.equals(offerFor) ? offerList : null;
        offerFor = null;
        offerList = null;
        if (fix == null || fix.isEmpty() || r == null || depth > 0) return r;
        boolean unsure = !r.notUnderstood && r.offer != null && !r.offer.isEmpty(); // "לא בטוח שהבנתי" של המסווג
        if (!r.notUnderstood && !unsure) return r;
        List<String> near = new ArrayList<>(fix);
        if (r.offer != null) for (AssistantBase.Action x : r.offer) if (near.size() < 3 && x.arg != null && !near.contains(x.arg)) near.add(x.arg);
        if (near.size() > 3) near = new ArrayList<>(near.subList(0, 3));
        String head = unsure ? "לא בטוח שהבנתי" : "לא הבנתי את הבקשה";
        AssistantBase.Reply out = new AssistantBase.Reply(head + ". אולי התכוונת ל:\n• " + AssistantBase.join(near, "\n• "));
        out.title = r.title;
        out.error = r.error;
        out.notUnderstood = r.notUnderstood;
        out.speech = (unsure ? head : "לא הבנתי") + ". אולי התכוונת ל: " + AssistantBase.join(near, ", או ")
                + (near.size() > 1 ? ". אמור 'הראשון' או 'השני'." : ". אמור 'כן' כדי לבחור.");
        out.offer = new ArrayList<>();
        for (String s : near) {
            AssistantBase.Action x = new AssistantBase.Action(AssistantBase.Action.Kind.ASK, s, s);
            out.actions.add(x);
            out.offer.add(x);
        }
        if (r.notUnderstood) out.act(AssistantBase.Action.Kind.ASK, "עזרה", "עזרה");
        return out;
    }

    // ---------- מילים שאסור "לתקן", ומילים נוספות שאפשר לתקן אליהן ----------

    private static final long CACHE_MS = 5 * 60 * 1000L;
    private static Set<String> cachedNames;
    private static List<String> cachedApps;
    private static long cachedAt;

    /** שמות של אנשי קשר ואפליקציות (מקופלים, מילה מילה) ושל "פקודות שלי": מילים שלא "מתקנים". */
    static Set<String> names(Context c, List<String> cmds) {
        refresh(c);
        Set<String> out = new HashSet<>(cachedNames);
        out.addAll(TypoFix.foldWords(cmds));
        return out;
    }

    /** המילים בשמות של "פקודות שלי" ושל האפליקציות: אפשר לתקן אליהן. */
    static Set<String> extraWords(Context c, List<String> cmds) {
        refresh(c);
        Set<String> out = TypoFix.foldWords(cmds);
        out.addAll(TypoFix.foldWords(cachedApps));
        return out;
    }

    private static synchronized void refresh(Context c) {
        long now = System.currentTimeMillis();
        if (cachedNames != null && now - cachedAt < CACHE_MS && Contacts.testPeople == null) return;
        List<String> people = contactNames(c), apps = new ArrayList<>();
        try {
            for (Phone.App x : Phone.apps(c)) if (x.label != null) apps.add(x.label);
        } catch (Throwable e) {
            // בלי רשימת אפליקציות - התיקון פשוט לא יכיר את השמות שלהן
        }
        Set<String> n = TypoFix.foldWords(people);
        n.addAll(TypoFix.foldWords(apps));
        cachedNames = n;
        cachedApps = apps;
        cachedAt = now;
    }

    private static List<String> contactNames(Context c) {
        List<String> out = new ArrayList<>();
        String[][] fake = Contacts.testPeople; // efrul-port: corpus
        if (fake != null) {
            for (String[] p : fake) out.add(p[0]);
            return out;
        }
        Cursor cur = null;
        try {
            cur = c.getContentResolver().query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                    new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME}, null, null, null);
            if (cur != null) while (cur.moveToNext() && out.size() < 3000) {
                String s = cur.getString(0);
                if (s != null) out.add(s);
            }
        } catch (Throwable e) {
            // בלי הרשאה לאנשי קשר
        } finally {
            if (cur != null) cur.close();
        }
        return out;
    }
}
