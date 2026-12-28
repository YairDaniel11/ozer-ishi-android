// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/Learned.java
package il.ozerishi;

import android.content.Context;

import java.util.ArrayList;
import java.util.List;

/**
 * "התכוונת ל..." שנלמד: אחרי "לא הבנתי"/"התכוונת ל…?" עם הצעות, בחירה באחת ההצעות (לחיצה, אמירת ההצעה, "הראשון",
 * "כן") תוך 3 דקות נשמרת - והפעם הבאה שאותה בקשה נאמרת (אחרי נרמול) היא רצה כמו הבחירה, בלי לשאול. בלי אימון ובלי
 * מודל. נשמר בהעדפה "learned" (בגיבוי): שורה לכל ניסוח, "בקשה\tבחירה", עד {@link #MAX} (הישנים נמחקים).
 * "שכח מה שלמדת" מוחק (באישור), "מה למדת" מציג.
 * <p>
 * החלק הטהור (parse/get/add/Watch) נבדק ב-LearnedTest; החיבורים ל-Assistant: {@link #before}, {@link #after} ב-handle,
 * {@link #command} ו-{@link #run} ב-handleInner.
 */
final class Learned {
    private Learned() {
    }

    static final int MAX = 100;
    static final long WINDOW_MS = 3 * 60 * 1000L;

    // ---------- טהור ----------

    static String key(String t) {
        return AssistantBase.normalize(t == null ? "" : t).replaceAll("\\s+", " ").trim();
    }

    static List<String[]> parse(String s) {
        List<String[]> out = new ArrayList<>();
        if (s == null || s.isEmpty()) return out;
        for (String line : s.split("\n")) {
            int tab = line.indexOf('\t');
            if (tab > 0 && tab < line.length() - 1) out.add(new String[]{line.substring(0, tab), line.substring(tab + 1)});
        }
        return out;
    }

    static String format(List<String[]> l) {
        StringBuilder sb = new StringBuilder();
        for (String[] e : l) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(e[0]).append('\t').append(e[1]);
        }
        return sb.toString();
    }

    /** מה המשתמש בחר בפעם הקודמת שאמר את הבקשה הזו, או null. */
    static String get(String stored, String t) {
        String k = key(t);
        if (k.isEmpty()) return null;
        for (String[] e : parse(stored)) if (key(e[0]).equals(k)) return e[1];
        return null;
    }

    /** הרשימה אחרי הוספת בקשה -> בחירה (ניסוח קיים מוחלף ועובר לסוף; מעל MAX - הישנים נמחקים). */
    static String add(String stored, String request, String choice) {
        if (request == null || choice == null) return stored == null ? "" : stored;
        String k = key(request);
        if (k.isEmpty() || key(choice).isEmpty() || k.equals(key(choice))) return stored == null ? "" : stored;
        List<String[]> l = parse(stored);
        for (int i = l.size() - 1; i >= 0; i--) if (key(l.get(i)[0]).equals(k)) l.remove(i);
        l.add(new String[]{clean(request), clean(choice)});
        while (l.size() > MAX) l.remove(0);
        return format(l);
    }

    /** הרשימה בלי הבקשה הזו. */
    static String remove(String stored, String request) {
        List<String[]> l = parse(stored);
        String k = key(request);
        for (int i = l.size() - 1; i >= 0; i--) if (key(l.get(i)[0]).equals(k)) l.remove(i);
        return format(l);
    }

    private static String clean(String s) {
        return s.replace('\n', ' ').replace('\t', ' ').trim();
    }

    /** הבקשה האחרונה שלא הובנה וההצעות שניתנו לה - כדי לדעת אם המשפט הבא הוא בחירה באחת מהן. */
    static final class Watch {
        String failed;
        List<String> choices;
        long at;

        void failed(String t, List<String> offered, long now) {
            List<String> c = new ArrayList<>();
            if (offered != null) for (String s : offered) if (s != null && !s.equals("עזרה")) c.add(s);
            if (c.isEmpty()) {
                failed = null;
                choices = null;
                return;
            }
            failed = t;
            choices = c;
            at = now;
        }

        /**
         * הבחירה במשפט הזה (t = הנוסח של אחת ההצעות, או picked = ההצעה שנבחרה במספר/"כן"), או null. תמיד מנקה:
         * רק המשפט שמיד אחרי "לא הבנתי" יכול ללמד.
         */
        String pick(String t, String picked, long now) {
            String f = failed;
            List<String> c = choices;
            failed = null;
            choices = null;
            if (f == null || c == null || now - at > WINDOW_MS || now < at) return null;
            String k = key(t);
            for (String s : c) {
                if (key(s).equals(k)) return s;
                if (picked != null && s.equals(picked)) return s;
            }
            return null;
        }
    }

    // ---------- העדפות ----------

    static String get(Context c, String t) {
        return get(Prefs.learned(c), t);
    }

    static void add(Context c, String request, String choice) {
        Prefs.setLearned(c, add(Prefs.learned(c), request, choice));
    }

    // ---------- חיבור ל-Assistant ----------

    /**
     * ב-handle, לפני הטיפול: המשפט הוא בחירה בהצעה של "לא הבנתי" הקודם - נלמד רק ב-{@link #after}, אם הבחירה הצליחה
     * (יומן 23.12.2026: נשמרו בחירות שגם הן לא הובנו).
     */
    static void before(Assistant a, String t) {
        try {
            String picked = null;
            if (a.learnWatch.failed != null && a.offering()) {
                int i = AssistantBase.pickIndex(t, a.offered.size());
                if (i >= 0 && i < a.offered.size() && a.offered.get(i).kind == AssistantBase.Action.Kind.ASK) picked = a.offered.get(i).arg;
            }
            String failed = a.learnWatch.failed;
            String choice = a.learnWatch.pick(t, picked, System.currentTimeMillis());
            a.learnPending = choice == null ? null : new String[]{failed, choice};
        } catch (RuntimeException e) {
            Files.log("נלמד: " + e);
        }
    }

    /** ב-handle, אחרי הטיפול: "לא הבנתי"/"התכוונת ל…?" עם הצעות - זוכרים את הבקשה ואת ההצעות. */
    static void after(Assistant a, String t, AssistantBase.Reply r) {
        String[] p = a.learnPending;
        a.learnPending = null;
        if (p != null && r != null) {
            boolean ok = !r.notUnderstood && !r.error && !"התכוונת ל…?".equals(r.title);
            if (ok) add(a.ctx, p[0], p[1]);
            Files.log((ok ? "נלמד: \"" : "לא נלמד, כי גם הבחירה לא הצליחה: \"") + p[0] + "\" -> \"" + p[1] + "\"");
        }
        if (r == null || r.offer == null || !(r.notUnderstood || "התכוונת ל…?".equals(r.title))) return;
        List<String> c = new ArrayList<>();
        for (AssistantBase.Action x : r.offer) if (x.kind == AssistantBase.Action.Kind.ASK) c.add(x.arg);
        a.learnWatch.failed(t, c, System.currentTimeMillis());
    }

    private static int depth;

    static boolean busy() {
        return depth > 0;
    }

    /** בקשה שנלמדה: מריצים את הבחירה (null = לא נלמדה, או שהבחירה לא הובנה הפעם). */
    static AssistantBase.Reply run(Assistant a, String t) {
        if (depth > 0) return null;
        String choice;
        try {
            choice = get(a.ctx, t);
        } catch (RuntimeException e) {
            return null;
        }
        if (choice == null) return null;
        depth++;
        try {
            AssistantBase.Reply r = a.handleInner(choice, AssistantBase.normalize(choice));
            if (r == null || r.notUnderstood) {
                Prefs.setLearned(a.ctx, remove(Prefs.learned(a.ctx), t));
                Files.log("נמחק ניסוח שנלמד ולא עובד: \"" + t + "\" -> \"" + choice + "\"");
                return null;
            }
            Files.log("ניסוח שנלמד: \"" + t + "\" -> \"" + choice + "\"");
            if (!r.error && r.text != null) r.text += "\n(כמו שבחרת בפעם הקודמת: \"" + choice + "\")";
            return r;
        } finally {
            depth--;
        }
    }

    /** אחרי עדכון, ברקע וכשהשירים כבר נטענו: {@link #clean}, ומה שנמחק מוצג בשיחה. */
    static void afterUpdate(final Core core, final Context c, final Assistant a) {
        try {
            final int now = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionCode;
            if (Prefs.learnedCheck(c) == now) return;
            if (parse(Prefs.learned(c)).isEmpty()) {
                Prefs.setLearnedCheck(c, now);
                return;
            }
            Thread th = new Thread(new Runnable() {
                @Override public void run() {
                    try {
                        for (int i = 0; i < 60 && (i < 5 || Phone.songsWarming); i++) Thread.sleep(1000);
                        AssistantBase.Reply r = clean(a, Meaning.world(a));
                        Prefs.setLearnedCheck(c, now);
                        if (r != null) core.deliver(r);
                    } catch (Throwable e) {
                        Files.log("ניקוי ניסוחים: " + e);
                    }
                }
            }, "learned-clean");
            th.setPriority(Thread.MIN_PRIORITY);
            th.start();
        } catch (Throwable e) {
            Files.log("ניקוי ניסוחים: " + e);
        }
    }

    /**
     * פעם אחת אחרי עדכון: ניסוחים שנלמדו בגרסאות שהציעו גם מה שלא עובד. מה שהעוזר מבין היום אחרת, ומה שהבחירה בו
     * כבר לא מובנת, נמחק - ומוצג בשיחה. null = אין מה למחוק.
     */
    static AssistantBase.Reply clean(Assistant a, Understand.World w) {
        List<String[]> keep = new ArrayList<>(), gone = new ArrayList<>();
        for (String[] e : parse(Prefs.learned(a.ctx))) (stale(e[0], e[1], w) ? gone : keep).add(e);
        if (gone.isEmpty()) return null;
        Prefs.setLearned(a.ctx, format(keep));
        StringBuilder b = new StringBuilder("ניסוחים שלמדתי בגרסאות קודמות וכבר לא מתאימים:");
        for (int i = 0; i < gone.size(); i++) b.append("\n• \"").append(gone.get(i)[0]).append("\" היה \"").append(gone.get(i)[1]).append('"');
        AssistantBase.Reply r = new AssistantBase.Reply(b.append("\n\nמעכשיו אבין אותם מחדש, ואשאל כשלא בטוח.").toString());
        r.title = "מחקתי " + (gone.size() == 1 ? "ניסוח אחד" : gone.size() + " ניסוחים");
        r.speech = "";
        return r;
    }

    /** ההבנה של היום בטוחה במשהו אחר, או שאין לה מושג מה הבחירה, או שיש בבחירה מספר שלא נאמר. */
    static boolean stale(String said, String choice, Understand.World w) {
        List<Understand.Guess> now = Understand.read(said, w), then = Understand.read(choice, w);
        if (!now.isEmpty() && now.get(0).conf >= 0.85 && now.get(0).canon != null) {
            return then.isEmpty() || !now.get(0).intent.equals(then.get(0).intent) || !same(now.get(0).canon, then.get(0).canon);
        }
        // "עוד שירים שלו" תלוי במי שנוגן קודם, ולא תמיד באותו זמר
        String of = ".*(?:^| )(?:שלו|שלה|שלהם|שלהן)(?: .*|$)|^עוד(?: שיר| שירים)?$";
        if (key(said).matches(of) && !key(choice).matches(of)) return true;
        return choice.matches(".*\\d.*") && !said.matches(".*\\d.*");
    }

    private static boolean same(String a, String b) {
        return b != null && key(a).equals(key(b));
    }

    /** "שכח מה שלמדת" (באישור), "מה למדת". null = לא הבקשה הזו. */
    static AssistantBase.Reply command(final Assistant a, String t) {
        if (t.matches("^(תשכח|שכח|תמחק|מחק|נקה|תנקה)( את)?( כל)?( מה)? (ש)?(למדת|לימדתי אותך|למדת ממני)$|^(תשכח|שכח|תמחק|מחק)( את)?( כל)? (ה)?ניסוחים (ש)?(למדת|נלמדו)$")) {
            final int n = parse(Prefs.learned(a.ctx)).size();
            if (n == 0) return new AssistantBase.Reply("עוד לא למדתי ניסוחים, אין מה לשכוח.");
            a.pendingLater = new AssistantBase.Later() {
                @Override
                public AssistantBase.Reply run() {
                    Prefs.setLearned(a.ctx, "");
                    return new AssistantBase.Reply("שכחתי את " + (n == 1 ? "הניסוח שלמדתי." : "כל " + n + " הניסוחים שלמדתי."));
                }
            };
            return new AssistantBase.Reply(n == 1 ? "לשכוח את הניסוח שלמדתי?" : "לשכוח את כל " + n + " הניסוחים שלמדתי?")
                    .act(AssistantBase.Action.Kind.CONFIRM, "כן, לשכוח", null).act(AssistantBase.Action.Kind.CANCEL, "לא", null);
        }
        if (t.matches("^(מה|אילו ניסוחים|איזה ניסוחים) (ש)?למדת( ממני)?$|^(ה)?ניסוחים (ש)?למדת$")) {
            List<String[]> l = parse(Prefs.learned(a.ctx));
            if (l.isEmpty()) {
                return new AssistantBase.Reply("עוד לא למדתי ניסוחים. כשאני לא מבין ומציע \"אולי התכוונת ל...\", "
                        + "הבחירה שלך נשמרת, ובפעם הבאה אני מבצע אותה ישר.");
            }
            StringBuilder sb = new StringBuilder();
            for (int i = l.size() - 1, k = 0; i >= 0 && k < 15; i--, k++) {
                sb.append("• \"").append(l.get(i)[0]).append("\" = \"").append(l.get(i)[1]).append("\"\n");
            }
            if (l.size() > 15) sb.append("ועוד ").append(l.size() - 15).append(".\n");
            sb.append("\"שכח מה שלמדת\" - מוחק הכול.");
            AssistantBase.Reply r = new AssistantBase.Reply(sb.toString());
            r.title = l.size() == 1 ? "ניסוח אחד שלמדתי" : l.size() + " ניסוחים שלמדתי";
            r.speech = "למדתי " + (l.size() == 1 ? "ניסוח אחד" : l.size() + " ניסוחים") + ".";
            return r;
        }
        return null;
    }
}
