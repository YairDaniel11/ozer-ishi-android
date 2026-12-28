package il.ozerishi;

import android.content.Intent;

import java.util.ArrayList;
import java.util.List;

/**
 * הגדרות > "אפליקציות שעונות לעוזר": אפליקציות של מפתחים אחרים שתומכות בחיבור (AppSearch).
 * לכל אחת: הפעלה/כיבוי, שליחת מיקום (רק אם היא מבקשת), מה אפשר לשאול, ופתיחה.
 * השורות נבנות מהמצב השמור; החיפוש במכשיר רץ ברקע, ואם משהו השתנה - המסך מצטייר מחדש (פעם אחת).
 */
final class SettingsApps {
    private final SettingsActivity a;
    private boolean scanned;

    SettingsApps(SettingsActivity a) {
        this.a = a;
    }

    void rows() {
        List<AppSearch.App> apps = AppSearch.cached(a);
        if (apps.isEmpty()) {
            a.row("אין עדיין אפליקציות כאלה במכשיר", "אפליקציה שתומכת בחיבור לעוזר (למשל נקודות עניין) תופיע כאן אחרי ההתקנה. לחיצה להסבר",
                    new Runnable() {
                        @Override public void run() { explain(); }
                    });
        }
        for (final AppSearch.App app : apps) {
            a.row(app.name, status(app), new Runnable() {
                @Override public void run() { menu(app); }
            });
        }
        if (!scanned && !a.indexing()) {
            scanned = true;
            final String before = signature(apps);
            new Thread(new Runnable() {
                @Override public void run() {
                    final List<AppSearch.App> now = AppSearch.scan(a, true);
                    if (signature(now).equals(before)) return;
                    a.runOnUiThread(new Runnable() {
                        @Override public void run() { if (!a.isFinishing()) a.render(); }
                    });
                }
            }, "apps-scan").start();
        }
    }

    private static String signature(List<AppSearch.App> l) {
        StringBuilder b = new StringBuilder();
        for (AppSearch.App x : l) b.append(x.pkg).append(':').append(x.versionCode).append(':').append(x.broken).append(':').append(x.name).append(';');
        return b.toString();
    }

    static String status(AppSearch.App app) {
        if (app.broken) return "לא עונה לעוזר (אולי צריך לעדכן אותה)";
        String s;
        if (app.on()) s = "פעילה";
        else if (AppSearch.OFF.equals(app.state)) s = "כבויה";
        else s = "עוד לא אושרה · לחיצה לאישור";
        if (app.on() && app.wantsLocation) s += app.location ? " · מקבלת את המיקום" : " · בלי מיקום";
        if (!app.examples.isEmpty()) s += "\nלמשל: \"" + app.examples.get(0) + "\"";
        return s;
    }

    private void menu(final AppSearch.App app) {
        final List<String> items = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        if (!app.broken) {
            if (app.on()) {
                items.add("כיבוי - לא לשאול אותה");
                acts.add(new Runnable() {
                    @Override public void run() { set(app, AppSearch.OFF); }
                });
            } else {
                items.add("הפעלה - לאפשר לעוזר לשאול אותה");
                acts.add(new Runnable() {
                    @Override public void run() { set(app, AppSearch.ON); }
                });
            }
            if (app.wantsLocation) {
                items.add(app.location ? "להפסיק לשלוח לה את המיקום" : "לשלוח לה את המיקום (לתוצאות קרובות)");
                acts.add(new Runnable() {
                    @Override public void run() {
                        AppSearch.setLocation(a, app.pkg, !app.location);
                        app.location = !app.location;
                        a.render();
                    }
                });
            }
            items.add("מה אפשר לשאול");
            acts.add(new Runnable() {
                @Override public void run() { examples(app); }
            });
        }
        final Intent launch = AppSearch.launch(a, app.pkg);
        if (launch != null) {
            items.add("פתיחת " + app.name);
            acts.add(new Runnable() {
                @Override public void run() {
                    try {
                        a.startActivity(launch);
                    } catch (Throwable t) {
                        a.ui.message(app.name, "לא נפתחה: " + Files.why(t));
                    }
                }
            });
        }
        a.ui.choose(app.name + (app.version != null && app.version.length() > 0 ? " " + app.version : ""), items.toArray(new String[0]), -1,
                new Ui.OnChoose() {
                    @Override public void onChoose(int i) { acts.get(i).run(); }
                });
    }

    private void set(AppSearch.App app, String state) {
        AppSearch.setState(a, app.pkg, state);
        app.state = state;
        if (AppSearch.ON.equals(state) && app.hasVocab) {
            new Thread(new Runnable() {
                @Override public void run() { AppSearch.refreshVocab(a, true); }
            }, "app-vocab").start();
        }
        a.render();
    }

    private void examples(AppSearch.App app) {
        StringBuilder b = new StringBuilder();
        for (String e : app.examples) b.append("• ").append(e).append('\n');
        if (!app.triggers.isEmpty()) {
            b.append(b.length() > 0 ? "\n" : "").append("בקשה שמתחילה באחד מאלה נשלחת אליה (אם אף פקודה של העוזר לא מתאימה):\n");
            for (String t : app.triggers) b.append("• ").append(t).append('\n');
        }
        b.append("\nאפשר גם לפנות אליה בשם: \"חפש ב").append(app.name).append(" ...\"");
        a.ui.message("מה אפשר לשאול את " + app.name, b.toString().trim(), true);
    }

    private void explain() {
        a.ui.message("אפליקציות שעונות לעוזר",
                "אפליקציות של מפתחים אחרים יכולות לענות לעוזר מהנתונים שלהן, בלי אינטרנט: למשל אפליקציה של נקודות עניין עונה על "
                        + "\"איפה יש פיצה ברחוב חזון איש בבני ברק\", והעוזר מציג רשימה ופותח את המקום שבחרת באפליקציה.\n\n"
                        + "כשמותקנת אפליקציה כזו, העוזר שואל אם לאפשר לו לפנות אליה. אפשר לכבות כל אחת כאן.\n\n"
                        + "המפרט למפתחים: docs/assistant-app-integration.md במאגר של העוזר.", true);
    }
}
