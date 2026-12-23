package il.ozerishi;

import android.app.Activity;
import android.content.Context;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * העברת נתונים מהעוזר לאפליקציות הנלוות: פתקים לפנקס, ימי זיכרון והולדת ללוח.
 * מהגדרות > טלפון ואפליקציות, וגם הצעה אוטומטית בפתיחת העוזר - פעם אחת אחרי שהאפליקציה הותקנה.
 */
final class Migrate {
    private Migrate() {}

    /** התזכורות השנתיות העבריות (מה שעובר ללוח). */
    static List<Reminders.Item> yearlyReminders(Context c) {
        List<Reminders.Item> out = new ArrayList<>();
        for (Reminders.Item i : Reminders.all(c)) if (Reminders.yearly(i.rule.replaceFirst("@.*", "")) != null) out.add(i);
        return out;
    }

    /** מעביר את כל הפתקים לפנקס. חוסם - מתהליכון רקע. מחזיר הודעה למשתמש. */
    static String moveNotes(Context c) {
        Notes notes = Core.get(c).assistant.notes;
        List<Notes.Note> all = notes.all();
        Collections.reverse(all); // הישן קודם, כדי שהסדר בפנקס יישמר
        int ok = 0;
        for (Notes.Note n : all) if (NotesLink.add(c, n.text, null).ok) ok++;
        if (ok == all.size()) notes.clear(); // עותק אחרון נשמר ב-notes.bak.txt
        return ok == all.size() ? "הועברו " + ok + " פתקים לפנקס. עותק נשמר בקובץ notes.bak.txt."
                : "הועברו " + ok + " מתוך " + all.size() + " פתקים. הפתקים בעוזר לא נמחקו.";
    }

    /** מעביר את ימי הזיכרון וההולדת ללוח. חוסם - מתהליכון רקע. */
    static String moveYearly(Context c) {
        int ok = 0, all = 0;
        for (Reminders.Item i : yearlyReminders(c)) {
            int[] y = Reminders.yearly(i.rule.replaceFirst("@.*", ""));
            String title = i.text.replaceFirst("\\s*\\([^)]*\\)$", "");
            String kind = title.startsWith("יום הולדת") ? LuachLink.BIRTHDAY : LuachLink.YAHRZEIT;
            all++;
            if (LuachLink.addHebrewYearly(c, title, kind, y[1], Reminders.kindName(y[0])).ok) {
                Reminders.remove(c, i.id);
                ok++;
            }
        }
        return "הועברו " + ok + " מתוך " + all + " ללוח." + (ok < all ? " מה שלא הועבר נשאר בתזכורות של העוזר." : "");
    }

    private static boolean busy;

    /**
     * בפתיחת העוזר: אם הפנקס או הלוח מותקנים ויש בעוזר מה להעביר - מציע פעם אחת לכל אפליקציה.
     * "לא עכשיו" לא שואל שוב (אפשר תמיד מהגדרות > טלפון ואפליקציות).
     */
    static void offer(final Activity a, final Ui ui) {
        if (busy) return;
        final Context app = a.getApplicationContext();
        if (Prefs.migrateOffered(app, Link.NOTES) && Prefs.migrateOffered(app, Link.LUACH)) return;
        busy = true;
        new Thread(new Runnable() {
            @Override public void run() {
                try {
                    int notes = 0, yearly = 0;
                    if (!Prefs.migrateOffered(app, Link.NOTES) && Link.available(app, Link.NOTES)) {
                        notes = Core.get(app).assistant.notes.all().size();
                        if (notes == 0) Prefs.setMigrateOffered(app, Link.NOTES); // אין מה להעביר
                    }
                    if (!Prefs.migrateOffered(app, Link.LUACH) && Link.available(app, Link.LUACH)) {
                        yearly = yearlyReminders(app).size();
                        if (yearly == 0) Prefs.setMigrateOffered(app, Link.LUACH);
                    }
                    final int n = notes, y = yearly;
                    if (n == 0 && y == 0) return;
                    a.runOnUiThread(new Runnable() {
                        @Override public void run() {
                            if (a.isFinishing()) return;
                            if (n > 0) ask(a, ui, Link.NOTES, "הפנקס מותקן",
                                    "בעוזר יש " + n + " פתקים. להעביר אותם לפנקס? (עותק נשמר בעוזר בקובץ notes.bak.txt)");
                            else ask(a, ui, Link.LUACH, "הלוח מותקן",
                                    "בעוזר יש " + y + " ימי זיכרון והולדת. להעביר אותם ללוח? (התזכורות יגיעו מהלוח)");
                        }
                    });
                } catch (Throwable t) {
                    Files.log("הצעת העברת נתונים: " + t);
                } finally {
                    busy = false;
                }
            }
        }, "migrate-offer").start();
    }

    private static void ask(final Activity a, final Ui ui, final String pkg, String title, String body) {
        final Context app = a.getApplicationContext();
        Prefs.setMigrateOffered(app, pkg);
        ui.confirm(title, body, "העבר", "לא עכשיו", new Runnable() {
            @Override public void run() {
                new Thread(new Runnable() {
                    @Override public void run() {
                        final String msg = Link.NOTES.equals(pkg) ? moveNotes(app) : moveYearly(app);
                        a.runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (!a.isFinishing()) ui.message(Link.NOTES.equals(pkg) ? "פנקס" : "לוח", msg);
                                offer(a, ui); // אולי יש גם לאפליקציה השנייה
                            }
                        });
                    }
                }, "migrate").start();
            }
        }, new Runnable() {
            @Override public void run() {
                offer(a, ui);
            }
        });
    }
}
