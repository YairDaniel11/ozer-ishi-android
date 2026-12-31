// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/RuleSkills.java
package il.ozerishi;

import android.content.Intent;

import java.util.List;

import il.ozerishi.AssistantBase.Action;
import il.ozerishi.AssistantBase.Reply;

/**
 * כללי אוטומציה בקול: "כשהטלפון מתחיל להיטען, אחרי חצי שעה תזכיר לי לנתק" (כרטיס אישור ואז שמירה),
 * "הכללים שלי", "מחק את הכלל 2" / "מחק את הכלל של אבא". נקרא מ-Assistant.handleInner לפני "ואז" ולפני
 * הפקודות שלי; "כשאני אומר X..." ו"כשאתה שומע X..." לא נחשבים כלל (Rules.parse) ונשארים לפקודות.
 */
final class RuleSkills {
    private RuleSkills() {}

    static final String SUPPORTED = "כשהטלפון מתחיל להיטען / מתנתק מהמטען, כש<איש קשר> מתקשר, כשמישהו מתקשר, "
            + "כשמגיעה הודעה מ<אפליקציה או אדם> - ואפשר להוסיף המתנה: \"חצי שעה אחרי ש...\" או \"כש... אחרי 10 דקות ...\"";

    /** null = זו לא בקשה של כללים. */
    static Reply handle(final Assistant a, String t) {
        if (Rules.LIST.matcher(t).matches()) return list(a);
        java.util.regex.Matcher m = Rules.REMOVE.matcher(t);
        if (m.find()) return remove(a, m.group(6).trim());
        Rules.Rule r = Rules.parse(t);
        if (r == null) return null;
        if (r.trigger == null) {
            // אולי המזהה שמע לא נכון מילה בטריגר ("להיתען"): כרטיס האישור מראה מה הובן
            Rules.Rule fixed = Rules.fixTrigger(t);
            if (fixed == null) {
                Reply no = new Reply("עוד לא יודע להגיב ל\"" + r.arg + "\". אפשר: " + SUPPORTED + ".");
                no.title = "כלל";
                return no;
            }
            r = fixed;
        }
        if (Rules.CALL.equals(r.trigger) && r.arg.length() > 0) {
            // רק איש קשר שקיים (או כינוי שלו) - אחרת הכלל לא יפעל לעולם
            Reply[] err = {null};
            List<Contacts.Person> p = a.people(r.arg, err);
            if (p.isEmpty()) return err[0];
        }
        if (Rules.NOTIF.equals(r.trigger) && Prefs.nickname(a.ctx, r.arg) == null) {
            // "מוואטסאפ" = כל התראה של האפליקציה; אחרת - שם של שולח שמופיע בהתראה
            try {
                Phone.App app = Phone.findApp(a.ctx, r.arg);
                if (app != null && app.pkg != null) r.pkg = app.pkg;
            } catch (Throwable ignored) {
            }
        }
        final Rules.Rule rule = r;
        a.pendingLater = new AssistantBase.Later() {
            @Override public Reply run() { return confirm(a, rule); }
        };
        boolean clear = clear(a, r.action);
        String ask = clear ? "לשמור את הכלל? " : "לא הבנתי את הפעולה שבכלל. לשמור אותו בכל זאת? ";
        Reply q = new Reply(ask + r.describe());
        q.speech = ask + r.describe().replace("\"", "");
        q.act(Action.Kind.CONFIRM, "כן, לשמור", null).act(Action.Kind.CANCEL, "לא", null);
        return q;
    }

    /** פעולה שמתחילה בפועל שהעוזר מכיר: גם אם הפרטים שלה ("תפתח את המפות") תלויים במה שיש בטלפון. */
    private static final java.util.regex.Pattern ACTS = java.util.regex.Pattern.compile("^(?:ת?זכיר|ת?זכירי|הזכר|ת?פתח|ת?פתחי|ת?תקשר|התקשר|ת?חייג|ת?שלח|ת?פעיל|הפעל"
            + "|ת?כבה|ת?דליק|הדלק|ת?שתיק|השתק|ת?נגן|ת?שמיע|השמע|ת?גביר|הגבר|ת?נמיך|הנמך|ת?קריא|הקרא|ת?חפש|ת?עיר|ת?רשום|ת?וסיף|הוסף|ת?עצור|ת?סגור|ת?עבור) ");

    /** העוזר יודע לבצע את הפעולה שבכלל (כל אחד מהצעדים שלה). */
    private static boolean clear(Assistant a, String action) {
        for (String s : action.split(" ואז | ואחר כך | ואחרי זה ")) {
            if (s.trim().isEmpty()) continue;
            String said = s.trim().replaceFirst("^(?:תגיד|תאמר|אמור|תקריא|הקרא)(?: לי)? (?=מה |כמה |מתי |איזה |איזו )", "");
            if (ACTS.matcher(said).find()) continue;
            if (said.startsWith("תגיד ") || said.startsWith("אמור ")) continue; // משפט להקראה
            if (Meaning.understood(a, said) || Commands.find(a.usableCommands(), AssistantBase.normalize(said), false) != null) continue;
            return false;
        }
        return true;
    }

    private static Reply confirm(Assistant a, Rules.Rule r) {
        RuleRunner.AndroidHost h = new RuleRunner.AndroidHost(a.ctx);
        Rules.Rule saved = Rules.add(h, r);
        if (saved == null) return AssistantBase.fail("יש כבר " + Rules.MAX_RULES + " כללים. אפשר למחוק: \"הכללים שלי\".");
        try {
            RuleRunner.sync(a.ctx);
        } catch (Throwable e) {
            Files.log("כללים: " + e);
        }
        StringBuilder sb = new StringBuilder(saved.describe());
        Reply out = new Reply("");
        out.title = "כלל " + saved.id + " נשמר";
        // מה צריך כדי שהכלל באמת יפעל
        if (Rules.NOTIF.equals(saved.trigger) && !NotifyListener.allowed(a.ctx)) {
            sb.append("\n\nכדי לראות התראות, העוזר צריך גישה להתראות (בהגדרות הטלפון).");
            out.act(Action.Kind.INTENT, "גישה להתראות", AssistantBase.uri(new Intent(NotifyListener.SETTINGS_ACTION)));
        } else if (Rules.CALL.equals(saved.trigger) && !a.granted(android.Manifest.permission.READ_PHONE_STATE)) {
            sb.append("\n\nכדי לדעת מי מתקשר, העוזר צריך הרשאת טלפון ויומן שיחות.");
            out.act(Action.Kind.PERMIT, "לאשר", android.Manifest.permission.READ_PHONE_STATE + ","
                    + android.Manifest.permission.READ_CALL_LOG + "|הכללים שלי");
        } else if (android.os.Build.VERSION.SDK_INT >= 26 && (Rules.CHARGE_ON.equals(saved.trigger)
                || Rules.CHARGE_OFF.equals(saved.trigger)) && !Prefs.background(a.ctx) && !NotifyListener.allowed(a.ctx)) {
            sb.append("\n\nבטלפון הזה כלל של מטען פועל רק כשהעוזר רץ ברקע: הסמל בשורת ההתראות (הגדרות > פתיחה מהירה), או גישה להתראות.");
        }
        sb.append("\nכשהעוזר לא פתוח, הכלל מראה התראה; פעולה שצריכה מסך (חיוג, פתיחת אפליקציה) מתבצעת בלחיצה עליה.");
        out.text = sb.toString();
        out.speech = "שמרתי את הכלל.";
        out.act(Action.Kind.ASK, "הכללים שלי", "הכללים שלי");
        return out;
    }

    private static Reply list(Assistant a) {
        List<Rules.Rule> all = Rules.load(new RuleRunner.AndroidHost(a.ctx));
        if (all.isEmpty()) {
            Reply r = new Reply("עוד אין כללים. למשל: \"כשהטלפון מתחיל להיטען, אחרי חצי שעה תזכיר לי לנתק\".\nאפשר: " + SUPPORTED + ".");
            r.title = "הכללים שלי";
            return r;
        }
        StringBuilder sb = new StringBuilder();
        for (Rules.Rule r : all) sb.append(r.id).append(". ").append(r.describe()).append('\n');
        Reply out = new Reply(sb.toString().trim());
        out.title = "הכללים שלי (" + all.size() + ")";
        out.speech = all.size() == 1 ? "יש כלל אחד: " + all.get(0).describe().replace("\"", "") : "יש " + all.size() + " כללים.";
        for (int i = 0; i < all.size() && i < 3; i++) {
            Rules.Rule r = all.get(i);
            out.act(Action.Kind.ASK, "מחק את כלל " + r.id, "מחק את הכלל " + r.id);
        }
        return out;
    }

    /** "2" / "השני" - לפי המספר; אחרת לפי מי שמפעיל או הפעולה ("של אבא", "וואטסאפ"). */
    private static Reply remove(final Assistant a, String which) {
        final RuleRunner.AndroidHost h = new RuleRunner.AndroidHost(a.ctx);
        List<Rules.Rule> all = Rules.load(h);
        int id = Rules.number(which);
        Rules.Rule hit = null;
        if (id > 0) {
            for (Rules.Rule r : all) if (r.id == id) hit = r;
            if (hit == null) return AssistantBase.fail("אין כלל מספר " + id + ". אפשר לומר \"הכללים שלי\".");
        } else {
            List<Rules.Rule> found = Rules.byText(all, which);
            if (found.isEmpty()) return AssistantBase.fail("לא מצאתי כלל של \"" + which + "\". אפשר לומר \"הכללים שלי\".");
            if (found.size() > 1) {
                Reply r = new Reply("איזה כלל למחוק?");
                for (Rules.Rule x : found) r.choices.add(new Action(Action.Kind.ASK, x.id + ". " + x.describe(), "מחק את הכלל " + x.id));
                return r;
            }
            hit = found.get(0);
        }
        final int del = hit.id;
        a.pendingLater = new AssistantBase.Later() {
            @Override public Reply run() {
                if (!Rules.remove(h, del)) return AssistantBase.fail("הכלל כבר לא קיים.");
                try {
                    RuleRunner.sync(a.ctx);
                } catch (Throwable e) {
                    Files.log("כללים: " + e);
                }
                return new Reply("הכלל נמחק.");
            }
        };
        return new Reply("למחוק את כלל " + hit.id + "? " + hit.describe())
                .act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
    }
}
