package il.ozerishi;

import android.content.Intent;
import android.location.Location;
import android.net.Uri;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import il.ozerishi.AssistantBase.Action;
import il.ozerishi.AssistantBase.Reply;

/**
 * השיחה מול אפליקציות חיצוניות (AppSearch): "איפה יש פיצה ברחוב חזון איש בבני ברק" -> רשימה מהאפליקציה,
 * בחירה בקול או בלחיצה ("השנייה", "פיצה X"), כרטיס הפריט עם "פתח ב...", "חייג", "נווט", ו"תפתח את השלישית" - ישר לאפליקציה.
 * שתי נקודות כניסה מ-Assistant.handleInner: early (שם מפורש של אפליקציה, והמשך לתשובה האחרונה) ו-late
 * (ביטויי הפתיחה של האפליקציות - רק אחרי שכל הכללים המובנים לא הבינו). רץ בתהליכון העוזר.
 */
final class AppsChat {
    private final Assistant as;

    AppsChat(Assistant as) {
        this.as = as;
    }

    /** כמה זמן אחרי רשימה אפשר לבחור ממנה ולשאול עליה. */
    static final long CONTEXT_MS = 3 * 60 * 1000L;
    static final int PAGE = 10;

    // הקשר: החיפוש האחרון
    private AppSearch.App lastApp;
    private String lastText, lastQ, lastTrigger;
    private final List<AppSearch.Hit> hits = new ArrayList<>();
    private int nextOffset = -1;
    private long lastAt;
    /** התשובה האחרונה שלנו - "עוד" שייך לנו רק אם היא האחרונה בשיחה. */
    private Reply shown;
    /** הפריט שנבחר. */
    private AppSearch.Hit picked;
    private long pickedAt;
    /** "חפש בנקודות עניין" בלי תוכן: המשפט הבא (עד דקה) הוא החיפוש. */
    private AppSearch.App waitApp;
    private long waitAt;
    /** אפליקציות שכבר הוצע לאשר בשיחה הזו (לא להציע שוב ושוב). */
    private final Map<String, Boolean> offeredApproval = new HashMap<>();

    private boolean recent() {
        return lastApp != null && System.currentTimeMillis() - lastAt < CONTEXT_MS;
    }

    private boolean pickedRecent() {
        return picked != null && lastApp != null && System.currentTimeMillis() - pickedAt < CONTEXT_MS;
    }

    // ---------- נקודות כניסה ----------

    /** לפני הכללים המובנים: שם מפורש של אפליקציה, או המשך לתשובה שלנו. */
    Reply early(String t) {
        if (waitApp != null) {
            AppSearch.App a = waitApp;
            waitApp = null;
            if (System.currentTimeMillis() - waitAt < 60_000 && AssistantBase.pickIndex(t, 0) != AssistantBase.PICK_CANCEL) {
                return search(java.util.Collections.singletonList(a), t, t, null, 0);
            }
        }
        Reply r = byName(t);
        if (r != null) return r;
        if (recent()) {
            r = followUp(t);
            if (r != null) return r;
        }
        return null;
    }

    /** אחרי הכללים המובנים: בקשה שמתחילה בביטוי פתיחה של אפליקציה. */
    Reply late(String t) {
        List<AppSearch.App> all = AppSearch.scan(as.ctx, false);
        if (all.isEmpty()) return null;
        maybeRefreshVocab();
        List<AppSearch.App> on = new ArrayList<>();
        String q = null, trigger = null;
        AppSearch.App offer = null;
        String offerQ = null, offerTrigger = null;
        for (AppSearch.App a : all) {
            if (a.broken || AppSearch.OFF.equals(a.state)) continue;
            String[] m = AppSearch.matchTrigger(t, a.triggers);
            if (m == null || m[1].length() == 0) continue;
            if (a.on()) {
                on.add(a);
                // כל אפליקציה מקבלת את אותו q - מהביטוי הארוך ביותר שהתאים
                if (q == null || m[0].length() > trigger.length()) {
                    trigger = m[0];
                    q = m[1];
                }
            } else if (AppSearch.NEW.equals(a.state) && offer == null && !offeredApproval.containsKey(a.pkg)) {
                offer = a;
                offerQ = m[1];
                offerTrigger = m[0];
            }
        }
        if (!on.isEmpty()) return search(on, t, q, trigger, 0);
        if (offer != null) return askApproval(offer, t, offerQ, offerTrigger);
        return null;
    }

    // ---------- שם מפורש ----------

    private Reply byName(String t) {
        if (!AppSearch.ASK_APP.matcher(t).find()) return null;
        AppSearch.App best = null;
        String q = null;
        for (AppSearch.App a : AppSearch.scan(as.ctx, false)) {
            if (a.name == null || a.name.length() < 2) continue;
            String rest = AppSearch.matchName(t, a.name);
            if (rest != null && (best == null || a.name.length() > best.name.length())) {
                best = a;
                q = rest;
            }
        }
        if (best == null) return null;
        if (best.broken) return fail(best.name + " לא עונה לעוזר. אולי צריך לעדכן אותה.");
        if (AppSearch.OFF.equals(best.state)) {
            return fail("החיפוש ב" + best.name + " כבוי. אפשר להפעיל אותו בהגדרות > אפליקציות שעונות לעוזר.");
        }
        if (!best.on()) return askApproval(best, t, q, null);
        if (q.length() == 0) {
            waitApp = best;
            waitAt = System.currentTimeMillis();
            Reply r = new Reply("מה לחפש ב" + best.name + "?");
            r.speech = r.text;
            return r;
        }
        return search(java.util.Collections.singletonList(best), t, q, null, 0);
    }

    private Reply askApproval(final AppSearch.App a, final String t, final String q, final String trigger) {
        offeredApproval.put(a.pkg, true);
        AppSearch.setState(as.ctx, a.pkg, AppSearch.ASKED);
        as.pendingLater = new AssistantBase.Later() {
            @Override public Reply run() {
                AppSearch.setState(as.ctx, a.pkg, AppSearch.ON);
                a.state = AppSearch.ON;
                if (a.hasVocab) refreshVocabLater();
                if (q == null || q.length() == 0) {
                    waitApp = a;
                    waitAt = System.currentTimeMillis();
                    return new Reply("מעכשיו אפשר לחפש ב" + a.name + ". מה לחפש?");
                }
                return search(java.util.Collections.singletonList(a), t, q, trigger, 0);
            }
        };
        StringBuilder sb = new StringBuilder("האפליקציה ").append(a.name).append(" יכולה לענות על זה. לאפשר לעוזר לשאול אותה?");
        sb.append("\n(העוזר ישלח לה את הבקשה בלבד. אפשר לכבות בהגדרות > אפליקציות שעונות לעוזר.)");
        Reply r = new Reply(sb.toString());
        r.title = "אפליקציה חדשה";
        r.speech = "האפליקציה " + a.name + " יכולה לענות על זה. לאפשר לי לשאול אותה?";
        return r.act(Action.Kind.CONFIRM, "כן, לאפשר", null).act(Action.Kind.CANCEL, "לא", null);
    }

    // ---------- חיפוש ----------

    private Reply search(List<AppSearch.App> targets, String text, String q, String trigger, int offset) {
        String[] hint = AppSearch.hints(q);
        Location loc = null;
        boolean wantsLoc = false;
        for (AppSearch.App a : targets) if (a.wantsLocation && a.location) wantsLoc = true;
        if (wantsLoc && as.granted(android.Manifest.permission.ACCESS_FINE_LOCATION)) loc = Phone.lastLocation(as.ctx);
        boolean voice = Prefs.output(as.ctx) != Prefs.OUT_SHOW;
        String reqId = Long.toString(System.nanoTime() & 0xffffffffL, 36);
        Map<String, JSONObject> args = new HashMap<>();
        try {
            for (AppSearch.App a : targets) {
                boolean send = loc != null && a.wantsLocation && a.location;
                args.put(a.pkg, AppSearch.searchArgs(text, q, trigger, hint,
                        send ? loc.getLatitude() : Double.NaN, send ? loc.getLongitude() : Double.NaN,
                        send && loc.hasAccuracy() ? Math.round(loc.getAccuracy()) : 0,
                        send ? (System.currentTimeMillis() - loc.getTime()) / 1000 : -1,
                        PAGE, offset, voice, System.currentTimeMillis() + (AppSearch.cold(a.pkg) ? AppSearch.COLD_MS : AppSearch.SEARCH_MS), reqId));
            }
        } catch (Throwable e) {
            return fail("לא הצלחתי להכין את החיפוש: " + Files.why(e));
        }
        List<AppSearch.Answer> res = AppSearch.search(as.ctx, targets, args, PAGE);
        AppSearch.Answer best = res.get(0);
        if (!best.ok || !best.handled) {
            // אף אחת לא טיפלה. בחיפוש לפי ביטוי פתיחה - אולי זו בכלל לא בקשה בשבילן: נותנים לעוזר להמשיך
            if (targets.size() > 1 || trigger != null) {
                if (!best.ok && "consent_required".equals(best.error)) return consent(best);
                if (!best.ok && targets.size() == 1) return fail(AppSearch.errorText(best.app.name, best.error, best.message));
                return null;
            }
            if (!best.ok && "consent_required".equals(best.error)) return consent(best);
            if (!best.ok) return fail(AppSearch.errorText(best.app.name, best.error, best.message));
            return fail(best.app.name + " לא יודעת לענות על זה.");
        }
        lastApp = best.app;
        lastText = text;
        lastQ = q;
        lastTrigger = trigger;
        if (offset == 0) hits.clear();
        int base = hits.size();
        hits.addAll(best.results);
        nextOffset = best.nextOffset;
        lastAt = System.currentTimeMillis();
        picked = null;

        String name = best.app.name;
        Reply r;
        if (best.results.isEmpty()) {
            r = new Reply(best.speech != null ? best.speech : "לא מצאתי תוצאות ב" + name + ".");
            r.title = best.title != null ? best.title : name;
            r.speech = r.text;
        } else {
            StringBuilder text0 = new StringBuilder();
            if (best.speech != null && offset == 0) text0.append(best.speech).append('\n');
            text0.append("(מ").append(name).append(") אמור מספר או שם כדי לבחור.");
            r = new Reply(text0.toString());
            r.title = best.title != null ? best.title : "תוצאות מ" + name;
            Map<String, Integer> seen = new HashMap<>();
            for (AppSearch.Hit h : hits) {
                String k = AppSearch.norm(h.title);
                seen.put(k, seen.containsKey(k) ? seen.get(k) + 1 : 1);
            }
            for (int i = base; i < hits.size(); i++) {
                AppSearch.Hit h = hits.get(i);
                // הבחירה נשלחת כבקשה: שם התוצאה (ועם הכתובת אם יש שתיים באותו שם)
                String arg = seen.get(AppSearch.norm(h.title)) > 1 && h.subtitle != null ? h.title + ", " + h.subtitle : h.title;
                r.choices.add(new Action(Action.Kind.ASK, AppSearch.label(i + 1, h), arg));
            }
            StringBuilder sp = new StringBuilder();
            if (offset == 0) sp.append(best.speech != null ? best.speech : "מצאתי ב" + name + ".");
            for (int i = base; i < hits.size() && i < base + 3; i++) {
                AppSearch.Hit h = hits.get(i);
                sp.append(' ').append(i + 1).append(". ").append(h.speech != null ? h.speech : h.title + (h.subtitle != null ? ", " + h.subtitle : "")).append('.');
            }
            sp.append(hits.size() - base > 3 ? " ויש עוד. אמור מספר כדי לבחור." : " אמור מספר כדי לבחור.");
            r.speech = sp.toString();
        }
        if (nextOffset >= 0) r.act(Action.Kind.ASK, "עוד תוצאות", "עוד תוצאות");
        Intent launch = AppSearch.launch(as.ctx, best.app.pkg);
        if (launch != null && best.results.isEmpty()) r.act(Action.Kind.INTENT, "פתח את " + name, AssistantBase.uri(launch));
        for (int i = 1; i < res.size(); i++) {
            AppSearch.Answer o = res.get(i);
            if (o.found()) r.act(Action.Kind.ASK, "גם ב" + o.app.name + " (" + o.results.size() + ")", "חפש ב" + o.app.name + " " + q);
        }
        shown = r;
        return r;
    }

    private Reply consent(AppSearch.Answer a) {
        Reply r = new Reply(AppSearch.errorText(a.app.name, a.error, a.message)
                + "\nאחרי האישור אפשר לשאול שוב.");
        Intent i = a.consent != null ? AppSearch.safeIntent(as.ctx, a.app.pkg, a.consent) : null;
        if (i == null) i = AppSearch.launch(as.ctx, a.app.pkg);
        if (i != null) r.act(Action.Kind.INTENT, "לאישור ב" + a.app.name, AssistantBase.uri(i));
        return r;
    }

    // ---------- המשך: עוד, בחירה, פתיחה, חיוג, ניווט ----------

    private static final String OPEN = "^(תפתח|פתח|תפתחי|פתחי|תראה|תראה לי|הראה לי|תכנס ל|תיכנס ל|כנס ל)( לי)?( את)?\\s*";

    private Reply followUp(String t) {
        // "עוד" - רק אם התשובה האחרונה בשיחה היא הרשימה שלנו
        if (t.matches("^(עוד|עוד תוצאות|תראה עוד|הצג עוד|יש עוד|עוד מקומות|עוד אפשרויות|תמשיך|המשך)$") && as.lastReply == shown && shown != null) {
            if (nextOffset < 0) return new Reply("אין עוד תוצאות.");
            return search(java.util.Collections.singletonList(lastApp), lastText, lastQ, lastTrigger, nextOffset);
        }
        // "תפתח את השנייה" / "תפתח את פיצה X" - ישר לאפליקציה
        if (t.matches(OPEN + ".+$")) {
            String rest = t.replaceFirst(OPEN, "").replaceFirst("^(ה)?(תוצאה|אפשרות|מספר) ", "").trim();
            int i = AssistantBase.pickIndex(rest, hits.size());
            AppSearch.Hit h = i >= 0 && i < hits.size() ? hits.get(i) : byTitle(rest);
            if (h != null) return open(h);
            // "תפתח ב<שם האפליקציה>" / "תפתח אותה" - הפריט שנבחר
            if (pickedRecent() && (rest.matches("^(אותה|אותו|אותם|את זה|זה|את זאת|זאת|באפליקציה|בה)$")
                    || AppSearch.prefixWords(AppSearch.words(rest), "ב" + lastApp.name) > 0)) return open(picked);
        }
        if (pickedRecent() && t.matches("^(תפתח|פתח|תפתחי|פתחי)$")) return open(picked);
        // בחירה בשם (גם מלחיצה על שורה ברשימה, וגם מ"השנייה" - הבחירה בקול שולחת את השם)
        AppSearch.Hit h = byTitle(t.replaceFirst("^(את |בחר |תבחר |אני רוצה (את )?)", ""));
        if (h != null) return select(h);
        if (pickedRecent()) {
            if (t.matches("^(תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל)( אליה| אליו| אליהם| לשם| למקום| לחנות| לעסק)$")) {
                if (picked.phone == null) return fail("אין לי מספר טלפון של " + picked.title + ".");
                return as.askCall(picked.title, picked.phone);
            }
            if (t.matches("^(תנווט|נווט|ניווט|איך מגיעים|איך אני מגיע|קח אותי|תיקח אותי)( לשם| אליה| אליו| אליהם| למקום| לחנות)?$")) {
                Intent nav = navigate(picked);
                if (nav == null) return fail("אין לי את המיקום של " + picked.title + ".");
                Reply r = new Reply("פותח ניווט ל" + picked.title + "...");
                return r.act(Action.Kind.INTENT, null, AssistantBase.uri(nav));
            }
            // שאלה על הפריט: "מה שעות הפתיחה שלה", "עד מתי הם פתוחים", "יש שם חניה"
            if (lastApp.hasItem && t.matches("^(מה|מתי|האם|יש|כמה|עד מתי|מאיזה|איזה|איזו|הם|היא|הוא) .*")
                    && t.matches(".*( שלה| שלו| שלהם| שם| בה| בו| אצלם| אליה| אליו| הם| היא| הוא| פתוח| פתוחה| פתוחים)( .*|$)")) {
                return itemQuestion(picked, t);
            }
        }
        return null;
    }

    private AppSearch.Hit byTitle(String s) {
        String n = AppSearch.norm(s);
        if (n.length() == 0) return null;
        AppSearch.Hit found = null;
        for (AppSearch.Hit h : hits) {
            String title = AppSearch.norm(h.title);
            String full = h.subtitle != null ? AppSearch.norm(h.title + ", " + h.subtitle) : title;
            if (n.equals(full)) return h;
            if (n.equals(title) || n.equals("ה" + title)) {
                if (found != null) return null; // שתי תוצאות באותו שם - לא מנחשים
                found = h;
            }
        }
        return found;
    }

    /** כרטיס הפריט שנבחר, עם "פתח ב...", "חייג", "נווט". */
    private Reply select(AppSearch.Hit h) {
        picked = h;
        pickedAt = System.currentTimeMillis();
        lastAt = pickedAt;
        List<String> lines = new ArrayList<>();
        String answer = null;
        if (lastApp.hasItem) {
            AppSearch.Answer it = AppSearch.item(as.ctx, lastApp, h.id, null);
            if (it.ok) {
                lines.addAll(it.lines);
                answer = it.answer;
                if (!it.results.isEmpty()) merge(h, it.results.get(0));
            }
        }
        if (lines.isEmpty()) {
            if (h.subtitle != null) lines.add(h.subtitle);
            if (h.detail != null) lines.add(h.detail);
        }
        String d = AppSearch.distance(h.distance);
        if (d != null) lines.add("מרחק: " + d);
        if (h.phone != null && !joined(lines).contains(h.phone)) lines.add("טלפון: " + h.phone);
        Reply r = new Reply(lines.isEmpty() ? "(מ" + lastApp.name + ")" : joined(lines));
        r.title = h.title;
        r.speech = (answer != null ? answer + " " : h.title + (h.subtitle != null ? ", " + h.subtitle : "") + ". ")
                + "לפתוח ב" + lastApp.name + "? אמור תפתח.";
        cardActions(r, h);
        shown = r;
        return r;
    }

    private void cardActions(Reply r, AppSearch.Hit h) {
        Intent open = AppSearch.open(as.ctx, lastApp, h);
        if (open == null) open = AppSearch.launch(as.ctx, lastApp.pkg);
        if (open != null) r.act(Action.Kind.INTENT, "פתח ב" + lastApp.name, AssistantBase.uri(open));
        if (h.phone != null) r.act(Action.Kind.CALL, "חייג", h.phone);
        Intent nav = navigate(h);
        if (nav != null) r.act(Action.Kind.INTENT, "נווט", AssistantBase.uri(nav));
    }

    private Reply itemQuestion(AppSearch.Hit h, String q) {
        AppSearch.Answer it = AppSearch.item(as.ctx, lastApp, h.id, q);
        lastAt = System.currentTimeMillis();
        pickedAt = lastAt;
        if (!it.ok) return fail(AppSearch.errorText(lastApp.name, it.error, it.message));
        if (it.answer == null) {
            Reply r = new Reply(it.lines.isEmpty() ? lastApp.name + " לא יודעת לענות על זה." : joined(it.lines));
            r.title = h.title;
            cardActions(r, h);
            return r;
        }
        Reply r = new Reply(it.answer);
        r.title = h.title;
        r.speech = it.answer;
        cardActions(r, h);
        return r;
    }

    private Reply open(AppSearch.Hit h) {
        picked = h;
        pickedAt = System.currentTimeMillis();
        lastAt = pickedAt;
        Intent i = AppSearch.open(as.ctx, lastApp, h);
        String note = "";
        if (i == null) {
            i = AppSearch.launch(as.ctx, lastApp.pkg);
            note = "\n(" + lastApp.name + " לא תומכת בפתיחה ישירה של פריט, אז נפתח המסך הראשי שלה.)";
        }
        if (i == null) return fail(lastApp.name + " לא נפתחת. אולי היא הוסרה.");
        Reply r = new Reply("פותח את " + h.title + " ב" + lastApp.name + "..." + note);
        r.speech = "פותח את " + h.title + ".";
        return r.act(Action.Kind.INTENT, null, AssistantBase.uri(i));
    }

    static Intent navigate(AppSearch.Hit h) {
        if (!h.hasPlace()) return null;
        String ll = String.format(Locale.ROOT, "%.6f,%.6f", h.lat, h.lon);
        return new Intent(Intent.ACTION_VIEW, Uri.parse("geo:" + ll + "?q=" + ll + "(" + Uri.encode(h.title) + ")"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    private static void merge(AppSearch.Hit to, AppSearch.Hit from) {
        if (from.phone != null) to.phone = from.phone;
        if (from.hasPlace()) {
            to.lat = from.lat;
            to.lon = from.lon;
        }
        if (from.open != null) to.open = from.open;
    }

    private static String joined(List<String> l) {
        StringBuilder b = new StringBuilder();
        for (String s : l) b.append(b.length() > 0 ? "\n" : "").append(s);
        return b.toString();
    }

    private void refreshVocabLater() {
        final android.content.Context c = as.ctx;
        new Thread(new Runnable() {
            @Override public void run() { AppSearch.refreshVocab(c, true); }
        }, "app-vocab").start();
    }

    private static long vocabTry;

    /** פעם ביום: המילים מהאפליקציות הפעילות להכתבה (ברקע, לא מעכב את התשובה). */
    private void maybeRefreshVocab() {
        if (System.currentTimeMillis() - vocabTry < 60 * 60 * 1000L) return;
        vocabTry = System.currentTimeMillis();
        final android.content.Context c = as.ctx;
        new Thread(new Runnable() {
            @Override public void run() { AppSearch.refreshVocab(c, false); }
        }, "app-vocab").start();
    }

    private static Reply fail(String text) {
        Reply r = new Reply(text);
        r.error = true;
        return r;
    }
}
