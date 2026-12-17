// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/NluFallback.kt (handle) ו-Brain.java (offer)
package il.ozerishi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import il.ozerishi.nlu.Day;
import il.ozerishi.nlu.NluFallback;

/**
 * החיבור של המסווג הקטן לשרשרת הכללים (Assistant.handleInner, אחרי שכל הכללים נכשלו): כוונה בטוחה - לפני הניחוש
 * מהאנציקלופדיה, הבקשה נשלחת שוב לכללים בניסוח שהם מכירים; כוונה סבירה - רק אם גם האנציקלופדיה לא מצאה ערך
 * ("ירושלים" הוא ערך, לא שאלה על מזג האוויר), "התכוונת ל...?" עם כפתורים במקום "לא הבנתי"; אחרת - כלום.
 * ההחלטה עצמה ב-{@link NluFallback} (טהור, עם בדיקות). המודל נטען רק בפעם הראשונה שמגיעים לכאן.
 */
final class NluHook {
    private NluHook() {
    }

    /** בתוך הרצה חוזרת של בקשה שהמסווג ניסח (מונע רקורסיה). */
    private static int depth;

    static boolean busy() {
        return depth > 0;
    }

    /** ההצעה שנשמרה ל-{@link #notUnderstood} (הבקשה והניסוח שלנו), כשהמסווג לא היה בטוח מספיק כדי לבצע. */
    private static String offerFor, offerCanon;

    /** תשובה מהמסווג כשהוא בטוח, או null כדי להמשיך כרגיל (ניחוש ערך ו"לא הבנתי"). */
    static Assistant.Reply fallback(Assistant a, String t) {
        // בתוך ההרצה החוזרת: לא מנחשים ערך מהאנציקלופדיה לניסוח שלנו - "לא הבנתי", וההרצה החיצונית ממשיכה כרגיל
        if (depth > 0) return AssistantBase.notUnderstood(t);
        offerFor = offerCanon = null;
        if (a.stepping || a.commandDepth > 0) return null;
        NluFallback.Decision d;
        try {
            d = NluFallback.decide(t, Day.today());
        } catch (Throwable e) {
            Files.log("המסווג הקטן נכשל: " + e);
            return null;
        }
        if (d.kind == NluFallback.Decision.NONE) return null;
        String ct = AssistantBase.normalize(d.canon);
        if (ct.equals(t)) return null;
        if (d.kind == NluFallback.Decision.OFFER) {
            offerFor = t;
            offerCanon = d.canon;
            return null;
        }
        depth++;
        try {
            Assistant.Reply r = a.handleInner(d.canon, ct);
            if (r == null || r.notUnderstood) return null;
            // efrul-port: typo - "חיוג בלי אישור" לא חל על ניחוש של המסווג: מציעים, והבחירה מריצה את הניסוח שלנו
            for (Assistant.Action x : r.actions) {
                if (x.label == null && x.kind == Assistant.Action.Kind.CALL) {
                    offerFor = t;
                    offerCanon = d.canon;
                    return null;
                }
            }
            Files.log("המסווג הקטן: " + d.intent + " " + String.format(Locale.ROOT, "%.2f", d.confidence));
            return r;
        } finally {
            depth--;
        }
    }

    /** "התכוונת ל...?" - לא מבצעים כלום; "כן"/"הראשון" או לחיצה מריצים את הבקשה (pickOffered). */
    static Assistant.Reply offer(String t, String first) {
        List<String> near = new ArrayList<>();
        near.add(first);
        for (String s : suggestions(t)) if (near.size() < 3 && !near.contains(s)) near.add(s);
        Assistant.Reply r = choose("לא בטוח שהבנתי", near);
        r.title = "התכוונת ל…?";
        return r;
    }

    /**
     * במקום "לא הבנתי": "התכוונת ל...?" כשהמסווג זיהה כוונה סבירה; אחרת "לא הבנתי" עם עד שתי כוונות של המסווג
     * (בניסוח שלנו) לפני ההצעות הרגילות.
     */
    static Assistant.Reply notUnderstood(Assistant a, String t, Assistant.Reply nu) {
        String canon = t.equals(offerFor) ? offerCanon : null;
        offerFor = offerCanon = null;
        if (depth > 0 || a.stepping || a.commandDepth > 0) return nu;
        if (canon != null) return offer(t, canon);
        List<String> near = suggestions(t);
        if (near.isEmpty()) return nu;
        if (nu.offer != null) for (Assistant.Action x : nu.offer) if (near.size() < 3 && !near.contains(x.arg)) near.add(x.arg);
        Assistant.Reply r = choose("לא הבנתי את הבקשה", near);
        r.error = true;
        r.notUnderstood = true;
        r.act(Assistant.Action.Kind.ASK, "עזרה", "עזרה");
        return r;
    }

    private static List<String> suggestions(String t) {
        try {
            return NluFallback.suggestions(t, Day.today(), 2);
        } catch (Throwable e) {
            return new ArrayList<>();
        }
    }

    private static Assistant.Reply choose(String head, List<String> near) {
        Assistant.Reply r = new Assistant.Reply(head + ". אולי התכוונת ל:\n• " + AssistantBase.join(near, "\n• "));
        r.speech = (head.startsWith("לא הבנתי") ? "לא הבנתי" : head) + ". אולי התכוונת ל: " + AssistantBase.join(near, ", או ")
                + (near.size() > 1 ? ". אמור 'הראשון' או 'השני'." : ". אמור 'כן' כדי לבחור.");
        r.offer = new ArrayList<>();
        for (String s : near) {
            Assistant.Action x = new Assistant.Action(Assistant.Action.Kind.ASK, s, s);
            r.actions.add(x);
            r.offer.add(x);
        }
        return r;
    }
}
