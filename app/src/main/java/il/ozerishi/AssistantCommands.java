package il.ozerishi;

import android.content.Context;
import android.content.Intent;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * "פקודות שלי": הפעלה לפי שם שהמשתמש בחר (אפליקציה, קיצור דרך, מסך באפליקציה, מאקרו של מאקרו דרואיד, בקשה לעוזר),
 * ניהול בקול ("כשאני אומר X תפעיל Y", "הוסף שם לפקודה...", "הפקודות שלי", "מחק פקודה..."), ומצב מתן שם:
 * המשפט הבא הוא השם - כך הוא נשמר בדיוק כמו שמודל ההכתבה שומע אותו.
 */
abstract class AssistantCommands extends AssistantTools {

    AssistantCommands(Context c) {
        super(c);
    }

    /** מצב מתן שם נגמר לבד - כדי שבקשה רגילה, הרבה אחר כך, לא תהפוך לשם. */
    static final long NAMING_MS = 5 * 60 * 1000L;

    static final String SAY = "(כשאני אומר|כשאני אומרת|כשאני אגיד|כשאגיד|כשאומר|אם אני אומר|אם אני אומרת|אם אגיד|ברגע שאני אומר|ברגע שאני אומרת)";
    static final String RUN_VERBS = "(תפעיל|הפעל|תפעילי|הפעילי|תפתח|פתח|תפתחי|פתחי|נפתח|תתקשר|התקשר|תתקשרי|התקשרי|תחייג|חייג|תחייגי|חייגי|תשלח|שלח|תשלחי|שלחי|תעשה|עשה|תעשי|עשי|תבצע|בצע|תבצעי|בצעי|תריץ|הרץ|תריצי|הריצי)";
    static final Pattern WHEN_I_SAY = Pattern.compile("^" + SAY + "( לך)? (.+?) (אז )?" + RUN_VERBS + "( לי)?( את)? (.+)$");
    static final Pattern LIST_CMDS = Pattern.compile(
            "^(מה |הצג |תציג |תראה |הראה |תקריא |הקרא |אילו |איזה )?(לי )?(את )?(ה)?(פקודות|פקודות קוליות|פקודות מיוחדות)( שלי| שיש לי| שהגדרתי| יש לי| יש)?$");
    static final Pattern NEW_CMD = Pattern.compile(
            "^(הוסף|תוסיף|הוסיפי|תוסיפי|צור|תיצור|צרי|תצרי|הגדר|תגדיר|הגדירי|תגדירי)( לי)? (פקודה|פקודה חדשה|פקודה קולית)( חדשה| קולית)?$");
    static final Pattern ADD_NAME = Pattern.compile("^(תן|תני|הוסף|תוסיף|הוסיפי|תוסיפי|קבע|תקבע)( עוד)? (שם|שם נוסף|שם חדש) (לפקודה|לפקודת|ל)\\s*(.+)$");
    static final Pattern DEL_CMD = Pattern.compile("^(מחק|תמחק|מחקי|תמחקי|בטל|תבטל|הסר|תסיר)( את)? (ה)?פקודה (.+)$");
    static final Pattern DEL_NAME = Pattern.compile("^(מחק|תמחק|מחקי|תמחקי|הסר|תסיר)( את)? (ה)?שם (.+)$");
    static final Pattern MACRO_RUN = Pattern.compile("^(הפעל|תפעיל|הפעילי|תפעילי|הרץ|תריץ|הריצי|תריצי)( לי)?( את)? (ה)?מא?קרו (.+)$");
    /** "מאקרו לילה" בלי פועל: רק עד שלוש מילים, ולא "המאקרו לא עובד" / "מאקרו לא...". */
    static final Pattern MACRO_BARE = Pattern.compile("^מא?קרו (?!לא(?: |$))(\\S+(?: \\S+){0,2})$");

    @Override
    boolean wantsListen() {
        return super.wantsListen() || namingId != 0 || pendingAnswer != null;
    }

    /** מחכים עכשיו לשם של פקודה (המשפט הבא הוא השם). */
    boolean naming() {
        return namingId != 0 && System.currentTimeMillis() - namingAt <= NAMING_MS;
    }

    List<Commands.Cmd> commandList() {
        return Commands.load(ctx);
    }

    List<String> commandNames() {
        return Commands.allNames(commandList());
    }

    /** הפקודות שאפשר להפעיל עכשיו: בלי אלה שכבר רצות (בקשה של פקודה שמזכירה את שמה - לכללים הרגילים). */
    List<Commands.Cmd> usableCommands() {
        List<Commands.Cmd> all = commandList();
        if (runningCmds.isEmpty()) return all;
        List<Commands.Cmd> l = new java.util.ArrayList<>();
        for (Commands.Cmd c : all) if (!runningCmds.contains(c.id)) l.add(c);
        return l;
    }

    /** "תיקון שמיעה: מרחק זה מחק", "כשאתה שומע מרחק התכוונתי למחק", "תיקוני שמיעה". */
    Reply hearingFix(String t) {
        if (HearingFixes.LIST.matcher(t).matches()) {
            List<HearingFixes.Fix> all = HearingFixes.load(ctx);
            Reply r;
            if (all.isEmpty()) {
                r = new Reply("עוד אין תיקוני שמיעה. אם אני שומע מילה לא נכון שוב ושוב, אפשר לומר למשל: "
                        + "\"כשאתה שומע מרחק התכוונתי למחק\", או להוסיף בהגדרות > הכתבה > תיקוני שמיעה.");
            } else {
                StringBuilder sb = new StringBuilder();
                for (HearingFixes.Fix x : all) sb.append("• ").append(x.heard).append(" - ").append(x.meant).append('\n');
                r = new Reply(sb.toString().trim());
                r.speech = "יש " + all.size() + " תיקוני שמיעה. אפשר לראות ולשנות אותם בהגדרות.";
            }
            r.title = "תיקוני שמיעה";
            r.act(Action.Kind.INTENT, "ניהול בהגדרות", uri(hearingIntent()));
            return r;
        }
        HearingFixes.Fix f = HearingFixes.parseCommand(t);
        if (f == null) {
            if (t.matches("^(הוסף |תוסיף )?(ה)?תיקון שמיעה( חדש)?$")) {
                Reply r = new Reply("כדי שאבין מילה שאני שומע לא נכון, אפשר לומר למשל:\n"
                        + "• \"תיקון שמיעה: מרחק זה מחק\"\n• \"כשאתה שומע מרחק התכוונתי למחק\"\n"
                        + "או להוסיף בהגדרות > הכתבה > תיקוני שמיעה.");
                r.title = "תיקון שמיעה";
                return r;
            }
            return null;
        }
        if (HearingFixes.notAFix(f)) {
            Reply r = new Reply("לא שמרתי את זה כתיקון שמיעה: הוא היה מחליף את המילה \"" + f.heard + "\" בכל משפט."
                    + " תיקון שמיעה הוא מילה שאני שומע לא נכון, למשל: \"כשאתה שומע מרחק התכוונתי למחק\".");
            r.title = "תיקון שמיעה";
            return r;
        }
        String err = HearingFixes.add(ctx, f.heard, f.meant);
        Reply r;
        if (err != null) {
            r = fail(err);
        } else {
            r = new Reply("נשמר: כשאשמע \"" + f.heard + "\" אבין \"" + f.meant + "\". "
                    + "אפשר לשנות או למחוק בהגדרות > הכתבה > תיקוני שמיעה.");
            Files.log("תיקון שמיעה נוסף: " + f.heard + " => " + f.meant);
        }
        r.title = "תיקון שמיעה";
        r.act(Action.Kind.INTENT, "ניהול בהגדרות", uri(hearingIntent()));
        return r;
    }

    Intent hearingIntent() {
        return new Intent(ctx, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_OPEN, SettingsActivity.OPEN_HEARING);
    }

    /** "תבדוק אם יש עדכון", "עדכן את העוזר": אותה בדיקה כמו בהגדרות. ההתקנה עצמה רק אחרי אישור שם. */
    static final String UPDATE_RX = "^(?:(?:תבדוק|בדוק|תבדקי|בדקי|לבדוק)(?: לי)? (?:אם )?(?:(?:יש|קיים|יצא|יצאה) )?(?:עדכון|עדכונים|גרסה חדשה|עדכון גרסה)(?: חדש| חדשים)?(?: (?:לעוזר|לאפליקציה|של העוזר|בעוזר)(?: האישי| אישי)?)?"
            + "|(?:יש|יצא|יצאה)(?: לך)? (?:עדכון|עדכונים|גרסה חדשה)(?: חדש| חדשים)?(?: (?:לעוזר|של העוזר)(?: האישי| אישי)?)?"
            + "|(?:עדכן|תעדכן|לעדכן|תעדכני) (?:את העוזר(?: האישי)?|את עצמך|את עוזר אישי|גרסה)|עדכון גרסה|עדכון העוזר)$";

    Reply updateAsk(String t) {
        if (!t.replaceAll("[?.!,]+", "").trim().matches(UPDATE_RX)) return null;
        Reply r = new Reply("בודק אם יש גרסה חדשה.");
        r.title = "עדכון גרסה";
        return r.act(Action.Kind.INTENT, null, uri(new Intent(ctx, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_OPEN, SettingsActivity.OPEN_UPDATE)));
    }

    Intent settingsIntent() {
        return new Intent(ctx, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_OPEN, SettingsActivity.OPEN_COMMANDS);
    }

    static String unquote(String s) {
        return s.trim().replaceAll("^[\"'״׳]+|[\"'״׳]+$", "").trim();
    }

    // ---------- מתן שם ----------

    Reply startNaming(Commands.Cmd c) {
        namingId = c.id;
        namingAt = System.currentTimeMillis();
        Reply r = new Reply("אמור את השם שיפעיל את " + c.what() + " (או הקלד אותו).\nשם קצר, של מילה או שתיים, עובד הכי טוב.");
        r.title = "שם לפקודה";
        r.speech = "אמור את השם לפקודה.";
        r.act(Action.Kind.ASK, "ביטול", "ביטול");
        return r;
    }

    /** המשפט שנאמר במצב מתן שם. null = זו בקשה רגילה (המצב בוטל, ממשיכים בכללים הרגילים). */
    Reply namingStep(String t) {
        long id = namingId;
        namingId = 0;
        if (System.currentTimeMillis() - namingAt > NAMING_MS) return null;
        if (t.matches("^(ביטול|בטל|תבטל|עזוב|תעזוב|לא משנה|לא|אל תשמור|בטל את זה)$")) return new Reply("בסדר, לא נשמר שם.");
        String name = unquote(t.replaceFirst("^(השם (הוא|יהיה|שלה|שלו)|תקרא לזה|קרא לזה|תקרא לה|תקרא לו|תקראי לה|תקראי לו|בשם)\\s+", ""));
        // "עזרה", "מה השעה", "עזרה דחופה", שאלה או משפט ארוך - בקשה רגילה, לא שם
        if (Commands.reserved(name) || Commands.key(name).split(" ").length > 4
                || name.matches("^(מה|מי|איך|כמה|מתי|איפה|למה|לאן|מאיפה|האם|תזכיר|הזכר|תתקשר|התקשר|חייג|תחייג|שלח|תשלח|רשום|תרשום)( .*)?$")) {
            return null;
        }
        List<Commands.Cmd> all = commandList();
        Commands.Cmd c = Commands.byId(all, id);
        if (c == null) return fail("הפקודה כבר לא קיימת.");
        String err = Commands.nameProblem(all, c, name);
        if (err != null) {
            namingId = id; // אפשר לנסות שם אחר
            namingAt = System.currentTimeMillis();
            Reply r = fail(err + "\nאפשר לומר שם אחר, או \"ביטול\".");
            r.speech = err + " אמור שם אחר, או ביטול.";
            r.act(Action.Kind.ASK, "ביטול", "ביטול");
            return r;
        }
        Commands.addName(ctx, id, name);
        undoName = Commands.clean(name);
        undoNameAt = System.currentTimeMillis();
        Reply r = new Reply("מעכשיו, כשתגיד \"" + name + "\" - " + c.action() + ".\n(טעות? \"ביטול\" מוחק את השם.)");
        r.title = "השם נשמר";
        r.speech = "השם נשמר. מעכשיו כשתגיד " + name + ", " + c.action() + ".";
        r.act(Action.Kind.ASK, "נסה עכשיו", name);
        r.act(Action.Kind.ASK, "עוד שם", "הוסף שם לפקודה " + name);
        r.act(Action.Kind.ASK, "ביטול", "ביטול");
        return r;
    }

    /** המשפט שאחרי שמירת שם: "ביטול" מוחק את השם ששמרנו. null = כל משפט אחר (ואז אי אפשר כבר לבטל). */
    Reply undoStep(String t) {
        String n = undoName;
        undoName = null;
        if (n == null || System.currentTimeMillis() - undoNameAt > NAMING_MS) return null;
        if (!t.matches("^(ביטול|בטל|תבטל|בטל את זה|תבטל את זה|בטל את השם|תבטל את השם|טעות|זו טעות|לא נכון)$")) return null;
        Commands.Cmd c = Commands.removeName(ctx, n);
        if (c == null) return null;
        Reply r = new Reply("השם \"" + n + "\" נמחק." + (c.names.isEmpty() ? "" : " נשארו: " + join(c.names, ", ") + "."));
        r.speech = "השם " + n + " נמחק.";
        r.act(Action.Kind.ASK, "שם אחר", Commands.nameRequest(commandList(), c));
        return r;
    }

    // ---------- זיהוי והפעלה ----------

    /** הפעלת מאקרו שנבנה בהגדרות לפי השם, והרשימה שלהם. null = לא קשור למאקרו. */
    Reply macros(String t) {
        List<Macros.Macro> all = MacroRunner.load(ctx);
        if (Macros.LIST.matcher(t).matches()) {
            StringBuilder sb = new StringBuilder();
            for (Macros.Macro m : all) sb.append("• ").append(m.name).append(" - ").append(m.when()).append(m.on ? "" : " (כבוי)").append('\n');
            Reply r = new Reply(all.isEmpty() ? "עוד אין מאקרו. מאקרו הוא כמה פעולות ברצף, שפועלות לבד או כשאומרים את השם שלו." : sb.toString().trim());
            r.title = all.isEmpty() ? "המאקרו שלי" : "המאקרו שלי (" + all.size() + ")";
            r.speech = all.isEmpty() ? r.text : all.size() == 1 ? "יש מאקרו אחד: " + all.get(0).name : "יש " + all.size() + " מאקרו.";
            return r.act(Action.Kind.INTENT, all.isEmpty() ? "מאקרו חדש" : "עריכה והוספה",
                    uri(new Intent(ctx, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_OPEN, SettingsActivity.OPEN_MACROS)));
        }
        if (all.isEmpty()) return null;
        Macros.Macro m = Macros.named(all, t);
        if (m == null) return null;
        if (!MacroRunner.start(ctx, m, "")) return fail("המאקרו \"" + m.name + "\" הופעל כמה פעמים בדקה האחרונה, ולכן עצרתי אותו.");
        Reply r = new Reply("מפעיל: " + m.name);
        r.speech = "";
        return r;
    }

    /** ניהול הפקודות בקול, או פקודה שנאמרה בשמה (או "הפעל מאקרו X"). null = לא קשור לפקודות. */
    Reply commands(String t) {
        Matcher m;
        Reply hf = hearingFix(t);
        if (hf != null) return hf;
        if (LIST_CMDS.matcher(t).matches()) return listCommands();
        if (NEW_CMD.matcher(t).matches()) return newCommandHelp();
        if ((m = WHEN_I_SAY.matcher(t)).find()) {
            boolean justDo = m.group(5).matches("^(תעשה|עשה|תעשי|עשי|תבצע|בצע|תבצעי|בצעי)$");
            // "תתקשר ל..." / "תשלח ..." - תמיד בקשה לעוזר כמו שנאמרה, בלי חיפוש אפליקציה
            boolean call = m.group(5).matches("^(תתקשר|התקשר|תתקשרי|התקשרי|תחייג|חייג|תחייגי|חייגי|תשלח|שלח|תשלחי|שלחי)$");
            // בקשה לעוזר נשמרת כמו שנאמרה ("תפעיל לי טיימר..."), חוץ מ"תעשה/תבצע" שלפניה
            String req = justDo ? m.group(8) : t.substring(m.start(5)).replaceFirst("^נפתח", "תפתח");
            return createFromChat(m.group(3), m.group(8), req, justDo || call);
        }
        if (t.matches("^" + SAY + " .*")) {
            Reply r = new Reply("כדי להגדיר פקודה אפשר לומר למשל:\n• \"כשאני אומר רדיו תפתח את אפליקציית הרדיו\"\n"
                    + "• \"כשאני אומר לילה טוב תפעיל מאקרו לילה\"\n• \"כשאני אומר שיעור תעשה מה הדף היומי\"");
            r.title = "פקודה חדשה";
            return r;
        }
        if ((m = ADD_NAME.matcher(t)).find()) {
            Reply r = addNameRequest(m.group(4), m.group(5));
            if (r != null) return r;
        }
        if ((m = DEL_CMD.matcher(t)).find()) {
            Reply r = deleteCommand(m.group(4));
            if (r != null) return r;
        }
        if ((m = DEL_NAME.matcher(t)).find()) {
            Reply r = deleteName(m.group(4));
            if (r != null) return r;
        }
        List<Commands.Cmd> all = usableCommands();
        if (!all.isEmpty()) {
            Commands.Match hit = Commands.find(all, t, false);
            if (hit != null) return run(hit.cmd, hit.rest);
        }
        // מאקרו לפי שמו במאקרו דרואיד, גם בלי פקודה שהוגדרה כאן
        if ((m = MACRO_RUN.matcher(t)).find()) return macro(m.group(5).trim(), "", null, false);
        if ((m = MACRO_BARE.matcher(t)).find() && MacroDroid.installed(ctx)) return macro(m.group(1).trim(), "", null, false);
        return null;
    }

    /**
     * אחרי כל הכללים ולפני ניחוש ערך מהמשפט כולו ("מה זה X" כבר טופל): שם של פקודה עם שגיאה של אות אחת
     * (הכתבה לא מדויקת). שם שלך קרוב יותר לכוונה מערך באנציקלופדיה שרק דומה לו.
     */
    Reply fuzzyCommand(String t) {
        List<Commands.Cmd> all = usableCommands();
        if (all.isEmpty()) return null;
        Commands.Match hit = Commands.find(all, t, true);
        if (hit == null) return null;
        Reply r = run(hit.cmd, "");
        if (r != null && !r.error) r.text += "\n(הבנתי: \"" + hit.name + "\")";
        return r;
    }

    Reply run(Commands.Cmd c, String rest) {
        Files.log("פקודה: " + c.name() + " -> " + c.what());
        String more = c.rest() ? rest : "";
        switch (c.type) {
            case Commands.APP: return runApp(c);
            case Commands.ACTIVITY: return runActivity(c);
            case Commands.SHORTCUT: return runShortcut(c);
            case Commands.MACRO: return macro(c.target, more, "מאקרו: " + c.label, c.reply());
            default: return runRequest(c, more);
        }
    }

    Reply runApp(Commands.Cmd c) {
        String[] pc = Commands.component(c.target);
        if (pc == null) return fail("הפקודה פגומה. אפשר למחוק אותה ולהוסיף מחדש בהגדרות > פקודות ומאקרו > פקודות שלי.");
        android.content.pm.PackageManager pm = ctx.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setClassName(pc[0], pc[1])
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (pm.resolveActivity(i, 0) == null) {
            // אחרי עדכון של האפליקציה המסך הראשי שלה יכול להחליף שם
            i = pm.getLaunchIntentForPackage(pc[0]);
            if (i == null) return fail("האפליקציה " + c.label + " לא מותקנת בטלפון.");
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
        return new Reply("פותח את " + c.label).act(Action.Kind.INTENT, null, uri(i));
    }

    Reply runActivity(Commands.Cmd c) {
        String[] pc = Commands.component(c.target);
        if (pc == null) return fail("הפקודה פגומה. אפשר למחוק אותה ולהוסיף מחדש בהגדרות > פקודות ומאקרו > פקודות שלי.");
        Intent i = new Intent(Intent.ACTION_MAIN).setClassName(pc[0], pc[1]).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        String no = WifiGuard.refuse(ctx, i);
        if (no != null) return fail(no);
        return new Reply("פותח את " + c.label).act(Action.Kind.INTENT, null, uri(i));
    }

    Reply runShortcut(Commands.Cmd c) {
        Intent i;
        try {
            i = Commands.clean(ctx, Intent.parseUri(c.target, Intent.URI_INTENT_SCHEME));
        } catch (Throwable e) {
            i = null;
        }
        if (i == null) return fail("קיצור הדרך פגום. אפשר למחוק אותו ולהוסיף מחדש בהגדרות > פקודות ומאקרו > פקודות שלי.");
        String no = WifiGuard.refuse(ctx, i);
        if (no != null) return fail(no);
        if (Intent.ACTION_CALL.equals(i.getAction()) && !granted(android.Manifest.permission.CALL_PHONE)) {
            return needPerm("כדי לחייג מקיצור הדרך צריך הרשאת חיוג.", c.name(), android.Manifest.permission.CALL_PHONE);
        }
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        // קיצור דרך של איש קשר: "מתקשר ל..." ולא "מפעיל את..." (צילום 26)
        boolean call = Intent.ACTION_CALL.equals(i.getAction()) || Intent.ACTION_DIAL.equals(i.getAction())
                || "android.intent.action.CALL_PRIVILEGED".equals(i.getAction())
                || i.getData() != null && "tel".equals(i.getData().getScheme());
        String label = c.label.replaceFirst("^(התקשר|תתקשר|חייג|שיחה)\\s*(ל|אל\\s+|ל-)?", "").trim();
        if (label.length() == 0) label = c.label;
        Reply r = new Reply(call ? "מתקשר ל" + label : "מפעיל את " + c.label).act(Action.Kind.INTENT, null, uri(i));
        if (call) r.speech = "מתקשר ל" + label;
        return r;
    }

    /** בקשה לעוזר בשם אחר. המילים שאחרי השם (אם מותר) מצטרפות בסוף הבקשה. */
    Reply runRequest(Commands.Cmd c, String rest) {
        if (commandDepth >= 3 || runningCmds.contains(c.id)) {
            return fail("הפקודה \"" + c.name() + "\" מפעילה פקודות בלולאה. אפשר לתקן בהגדרות > פקודות ומאקרו > פקודות שלי.");
        }
        String req = (c.target + (rest.length() > 0 ? " " + rest : "")).trim();
        commandDepth++;
        runningCmds.add(c.id);
        try {
            Reply r = handleInner(req, normalize(req));
            if (r != null && r.notUnderstood) {
                // לא מציעים את הפקודה עצמה כ"אולי התכוונת" - זה נכנס ללולאה (מהיומן: "לילה טוב")
                Reply bad = fail("הפקודה \"" + c.name() + "\" שולחת את הבקשה \"" + req
                        + "\", ואותה לא הבנתי. אפשר לתקן את הפקודה בהגדרות > פקודות ומאקרו > פקודות שלי.");
                bad.notUnderstood = true;
                return bad;
            }
            return r;
        } finally {
            commandDepth--;
            runningCmds.remove(Long.valueOf(c.id));
        }
    }

    /** שליחה למאקרו דרואיד. title = כותרת הכרטיס (גם של התשובה מהמאקרו, שמצטרפת אליו). */
    Reply macro(String name, String text, String title, boolean wait) {
        if (name.length() == 0) return null;
        if (title == null) title = "מאקרו: " + name;
        if (!MacroDroid.installed(ctx)) {
            return fail("מאקרו דרואיד (MacroDroid) לא מותקן בטלפון, ולכן אי אפשר להפעיל את המאקרו \"" + name + "\".");
        }
        Boolean on = MacroDroid.running(ctx);
        MacroDroid.send(ctx, name, text, title, wait && on != Boolean.FALSE);
        Reply r;
        if (on == Boolean.FALSE) {
            // באנדרואיד ישן אפשר לדעת שהמערכת סגרה את מאקרו דרואיד - ואז הוא לא יקבל את הבקשה
            r = new Reply("שלחתי, אבל נראה שמאקרו דרואיד לא פועל כרגע, ולכן ייתכן שהמאקרו לא יופעל. כדאי לפתוח את מאקרו דרואיד ולנסות שוב.");
            r.error = true;
            Intent open = MacroDroid.launch(ctx);
            if (open != null) r.act(Action.Kind.INTENT, "פתח את מאקרו דרואיד", uri(open));
        } else {
            r = new Reply(wait ? "שלחתי. מחכה לתשובה..." : "שלחתי למאקרו דרואיד.");
            r.speech = wait ? "" : "שלחתי.";
        }
        if (text != null && text.length() > 0) r.text += "\n(עם: " + text + ")";
        r.title = title;
        return r;
    }

    // ---------- ניהול בקול ----------

    Reply listCommands() {
        List<Commands.Cmd> all = commandList();
        if (all.isEmpty()) {
            Reply r = new Reply("עוד אין פקודות משלך. אפשר להוסיף בהגדרות > פקודות ומאקרו > פקודות שלי (אפליקציה, קיצור דרך, מסך באפליקציה, "
                    + "מאקרו של מאקרו דרואיד או בקשה), או לומר למשל: \"כשאני אומר רדיו תפתח את אפליקציית הרדיו\".");
            r.title = "הפקודות שלי";
            r.act(Action.Kind.INTENT, "הוספה בהגדרות", uri(settingsIntent()));
            return r;
        }
        StringBuilder sb = new StringBuilder(), sp = new StringBuilder();
        for (Commands.Cmd c : all) {
            sb.append("• ").append(c.names.isEmpty() ? "(בלי שם)" : join(c.names, " / ")).append(" - ").append(c.what()).append('\n');
            if (!c.names.isEmpty()) sp.append(sp.length() > 0 ? ", " : "").append(c.names.get(0));
        }
        Reply r = new Reply(sb.toString().trim());
        r.title = "הפקודות שלי (" + all.size() + ")";
        r.speech = sp.length() > 0 ? "הפקודות שלך: " + sp + "." : "לפקודות שלך עוד אין שמות.";
        int n = 0;
        for (Commands.Cmd c : all) {
            if (c.names.isEmpty() || n >= 6) continue;
            r.act(Action.Kind.ASK, c.names.get(0), c.names.get(0));
            n++;
        }
        r.act(Action.Kind.INTENT, "ניהול בהגדרות", uri(settingsIntent()));
        return r;
    }

    Reply newCommandHelp() {
        Reply r = new Reply("פקודה = שם שאתה בוחר, שמפעיל אפליקציה, קיצור דרך, מסך באפליקציה, מאקרו של מאקרו דרואיד או בקשה לעוזר.\n"
                + "בהגדרות > פקודות ומאקרו > פקודות שלי בוחרים מה להפעיל, ואז מקלידים או אומרים את השם.\n"
                + "אפשר גם לומר: \"כשאני אומר רדיו תפתח את אפליקציית הרדיו\".");
        r.title = "פקודה חדשה";
        r.speech = "אפשר להוסיף פקודה בהגדרות, בפקודות שלי. או לומר למשל: כשאני אומר רדיו, תפתח את אפליקציית הרדיו.";
        r.act(Action.Kind.INTENT, "הוספה בהגדרות", uri(settingsIntent()));
        return r;
    }

    /** "כשאני אומר X תפעיל Y": מאקרו, אפליקציה, או בקשה לעוזר. */
    Reply createFromChat(String rawName, String what, String request, boolean justDo) {
        String name = unquote(rawName);
        what = unquote(what);
        List<Commands.Cmd> all = commandList();
        String err = Commands.nameProblem(all, null, name);
        if (err != null) return fail(err);
        Commands.Cmd c = new Commands.Cmd();
        Matcher m;
        String appName = null; // לא null = חיפשנו אפליקציה בשם הזה
        if ((m = Pattern.compile("^(ה)?מא?קרו (.+)$").matcher(what)).find()) {
            c.type = Commands.MACRO;
            c.target = c.label = unquote(m.group(2));
        } else {
            m = Pattern.compile("^(ה)?(אפליקציה|אפליקציית|יישום) (.+)$").matcher(what);
            boolean explicitApp = m.find();
            String app = explicitApp ? m.group(3).trim() : what;
            // "תפתח רדיו" - אפליקציה; "תפעיל טיימר לעשר דקות" (יותר משתי מילים) - בקשה לעוזר
            if (explicitApp || !justDo && app.split("\\s+").length <= 2) {
                appName = app;
                Phone.App a = null;
                try {
                    a = Phone.findApp(ctx, appName);
                } catch (Throwable ignored) {
                }
                if (a != null) {
                    c.type = Commands.APP;
                    c.target = a.pkg + "/" + a.cls;
                    c.label = a.label;
                } else if (explicitApp) {
                    return fail("לא מצאתי אפליקציה בשם \"" + appName + "\".");
                }
            }
            if (c.target.length() == 0) {
                c.type = Commands.REQUEST;
                c.target = c.label = unquote(request);
            }
        }
        // בקשה שמזכירה את השם ("רדיו" -> "תפתח רדיו") בסדר: כשהיא רצה, הפקודה עצמה לא נבדקת (runningCmds).
        // אבל בקשה שהיא בדיוק השם - לא תעשה כלום
        if (c.type == Commands.REQUEST && Commands.key(c.target).equals(Commands.key(name))) {
            return fail("הפקודה לא יכולה להפעיל את עצמה.");
        }
        c.names.add(Commands.clean(name));
        if (Commands.add(ctx, c) == null) return fail("אפשר לשמור עד " + Commands.MAX_COMMANDS + " פקודות.");
        String noApp = appName != null && c.type == Commands.REQUEST
                ? "לא מצאתי אפליקציה בשם \"" + appName + "\", אז זו תהיה בקשה לעוזר.\n" : "";
        Reply r = new Reply(noApp + "מעכשיו, כשתגיד \"" + name + "\" - " + c.action() + ".\nאפשר לשנות ולמחוק בהגדרות > פקודות ומאקרו > פקודות שלי.");
        r.title = "פקודה חדשה";
        r.speech = (noApp.length() > 0 ? "לא מצאתי אפליקציה בשם " + appName + ", אז זו תהיה בקשה. " : "בסדר. ")
                + "מעכשיו כשתגיד " + name + ", " + c.action() + ".";
        r.act(Action.Kind.ASK, "נסה עכשיו", name);
        return r;
    }

    /** "תן שם לפקודה החדשה", "הוסף שם לוואטסאפ". null = לא נמצאה פקודה והבקשה לא הזכירה "פקודה". */
    Reply addNameRequest(String prep, String x) {
        String q = x.trim();
        boolean explicit = !prep.equals("ל") || q.startsWith("פקודה");
        q = q.replaceFirst("^(ה)?פקודה\\s*", "").replaceFirst("^(של|בשם)\\s+", "").trim();
        List<Commands.Cmd> all = commandList();
        Commands.Cmd c = q.length() == 0 || q.matches("^(החדשה|האחרונה|שהוספתי|החדשה שהוספתי|האחרונה שהוספתי|החדשה ביותר)$")
                ? Commands.newest(all) : Commands.byName(all, q);
        if (c == null) {
            if (!explicit) return null;
            return fail(all.isEmpty() ? "עוד אין פקודות. אפשר להוסיף בהגדרות > פקודות ומאקרו > פקודות שלי."
                    : "לא מצאתי פקודה בשם \"" + q + "\". אפשר לומר \"הפקודות שלי\".");
        }
        if (c.names.size() >= Commands.MAX_NAMES) {
            return fail("לפקודה הזו כבר יש " + Commands.MAX_NAMES + " שמות. אפשר למחוק שם בהגדרות > פקודות ומאקרו > פקודות שלי.");
        }
        return startNaming(c);
    }

    Reply deleteCommand(String x) {
        String q = x.trim().replaceFirst("^(של|בשם)\\s+", "").trim();
        if (q.matches("^(ה)?(אחרונה|קודמת)( .*)?$")) return null; // "מחק את הפקודה האחרונה (ששלחתי)" = מחיקה מהשיחה
        Commands.Cmd c = Commands.byName(commandList(), q);
        if (c == null) return fail("לא מצאתי פקודה בשם \"" + q + "\". אפשר לומר \"הפקודות שלי\".");
        pendingDeleteCmd = c;
        Reply r = new Reply("למחוק את הפקודה \"" + c.name() + "\" (" + c.what() + ")?");
        r.speech = "למחוק את הפקודה " + c.name() + "?";
        r.act(Action.Kind.CONFIRM, "כן, למחוק", null).act(Action.Kind.CANCEL, "לא", null);
        return r;
    }

    /** "מחק את השם X" - רק אם X הוא שם של פקודה (אחרת זו בקשה אחרת). */
    Reply deleteName(String x) {
        String q = unquote(x.replaceFirst("\\s+(מהפקודה|מפקודה|של הפקודה)( .*)?$", ""));
        String k = Commands.key(q);
        Commands.Cmd owner = null;
        for (Commands.Cmd c : commandList()) for (String n : c.names) if (Commands.key(n).equals(k)) owner = c;
        if (owner == null) return null;
        if (owner.names.size() == 1) {
            return fail("זה השם היחיד של " + owner.what() + ". כדי למחוק את כל הפקודה אפשר לומר \"מחק פקודה " + q + "\".");
        }
        Commands.Cmd after = Commands.removeName(ctx, q);
        Reply r = new Reply("השם \"" + q + "\" נמחק." + (after != null ? " נשארו: " + join(after.names, ", ") + "." : ""));
        r.speech = "השם " + q + " נמחק.";
        return r;
    }
}
