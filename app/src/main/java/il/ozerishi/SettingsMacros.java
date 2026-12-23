package il.ozerishi;

import android.app.Dialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * "מאקרו" בהגדרות: הרשימה, ועורך שכולו רשימות - מתאים למקשים. יצירה: מתי, פעולה ראשונה, ואז חלון המאקרו
 * עם כל השאר (תנאים, עוד פעולות, שם). הכתיבה עצמה נחוצה רק לשם, לשעה ולבקשה שאינה ברשימה.
 */
final class SettingsMacros {
    private final SettingsActivity a;

    SettingsMacros(SettingsActivity a) {
        this.a = a;
    }

    /** יש שינוי שעוד לא נשמר במאקרו שנערך עכשיו. */
    private boolean dirty;

    private void changed(Macros.Macro m, int focus) {
        dirty = true;
        edit(m, focus);
    }

    /**
     * חלונות המשנה של העורך: "חזור" או "ביטול" בהם מחזירים למאקרו שנבנה, ולא זורקים אותו.
     * במאקרו חדש שעוד אין בו פעולה אין מה לשמור, והחלון פשוט נסגר.
     */
    private void backTo(Dialog d, final boolean[] done, final Macros.Macro m) {
        d.setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface di) {
                // הבחירה עצמה רצה מיד אחרי הסגירה, לפני ההודעה הזו
                if (!done[0] && !a.isFinishing() && (m.id != 0 || !m.steps.isEmpty())) edit(m, 0);
            }
        });
    }

    private void choose(Macros.Macro m, String title, String[] items, int sel, final Ui.OnChoose cb) {
        final boolean[] done = {false};
        backTo(a.ui.choose(title, items, sel, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                done[0] = true;
                cb.onChoose(i);
            }
        }), done, m);
    }

    private void input(Macros.Macro m, String title, String value, final Ui.OnText cb) {
        final boolean[] done = {false};
        backTo(a.ui.input(title, value, new Ui.OnText() {
            @Override public void onText(String s) {
                done[0] = true;
                cb.onText(s);
            }
        }), done, m);
    }

    private void confirm(Macros.Macro m, String title, String body, String yes, final Runnable go) {
        final boolean[] done = {false};
        backTo(a.ui.confirm(title, body, yes, "ביטול", new Runnable() {
            @Override public void run() {
                done[0] = true;
                go.run();
            }
        }, null), done, m);
    }

    private interface Pick<T> {
        void on(T v);
    }

    void row() {
        List<Macros.Macro> all = MacroRunner.load(a);
        StringBuilder sum = new StringBuilder();
        for (Macros.Macro m : all) sum.append(sum.length() > 0 ? " · " : "").append(m.name).append(m.on ? "" : " (כבוי)");
        a.row("המאקרו שלי", all.isEmpty() ? "כמה פעולות ברצף, לבד או כשאומרים שם. לחיצה להוספה" : sum.toString(), new Runnable() {
            @Override public void run() { manage(); }
        });
    }

    void manage() {
        final List<Macros.Macro> all = MacroRunner.load(a);
        String[] items = new String[all.size() + 1];
        items[0] = "+ מאקרו חדש";
        for (int i = 0; i < all.size(); i++) items[i + 1] = all.get(i).name + (all.get(i).on ? "" : " (כבוי)") + "\n" + all.get(i).when();
        a.ui.choose("המאקרו שלי", items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i > 0) {
                    dirty = false;
                    edit(all.get(i - 1), 0);
                } else if (all.size() >= Macros.MAX_MACROS) {
                    a.ui.message("מאקרו", "אפשר לשמור עד " + Macros.MAX_MACROS + ".");
                } else {
                    create();
                }
            }
        });
    }

    private void create() {
        final Macros.Macro m = new Macros.Macro();
        askWhen(m, new Runnable() {
            @Override public void run() {
                askStep(m, -1, new Runnable() {
                    @Override public void run() {
                        dirty = true;
                        edit(m, 2 + m.steps.size());
                    }
                });
            }
        });
    }

    // ---------- חלון המאקרו ----------

    /** focus - מספר השורה שחוזרים אליה אחרי שינוי. */
    private void edit(final Macros.Macro m, final int focus) {
        final LinearLayout inner = a.ui.column();
        final List<View> rows = new ArrayList<>();
        final Dialog[] d = new Dialog[1];
        final boolean[] moving = {false};
        final Runnable close = new Runnable() {
            @Override public void run() {
                moving[0] = true;
                d[0].dismiss();
            }
        };
        add(inner, rows, "מתי: " + m.when(), close, new Runnable() {
            @Override public void run() { askWhen(m, back(m, 0)); }
        });
        add(inner, rows, "תנאים: " + m.conditions(), close, new Runnable() {
            @Override public void run() { conditions(m, 0); }
        });
        for (int i = 0; i < m.steps.size(); i++) {
            final int k = i;
            add(inner, rows, (i + 1) + ". " + m.steps.get(i).describe(), close, new Runnable() {
                @Override public void run() { stepMenu(m, k); }
            });
        }
        if (m.steps.size() < Macros.MAX_STEPS) add(inner, rows, "+ הוספת פעולה", close, new Runnable() {
            @Override public void run() { askStep(m, -1, back(m, 2 + m.steps.size() + 1)); }
        });
        add(inner, rows, "שם: " + (m.name.length() == 0 ? "עוד לא נבחר" : m.name), close, new Runnable() {
            @Override public void run() { askName(m, null); }
        });
        add(inner, rows, "להקריא את התשובות: " + (m.aloud ? "כן" : "לא"), close, new Runnable() {
            @Override public void run() {
                m.aloud = !m.aloud;
                changed(m, 4 + m.steps.size());
            }
        });
        if (!m.steps.isEmpty()) add(inner, rows, "הפעל עכשיו", close, new Runnable() {
            @Override public void run() { tryNow(m); }
        });
        if (m.id != 0) {
            if (MacroRunner.isActive(a, m.id)) add(inner, rows, "עצירה (המאקרו באמצע המתנה)", close, new Runnable() {
                @Override public void run() {
                    MacroRunner.stopWaiting(a, m.id);
                    edit(m, 0);
                }
            });
            add(inner, rows, "פועל לבד: " + (m.on ? "כן" : "כבוי"), close, new Runnable() {
                @Override public void run() {
                    m.on = !m.on;
                    changed(m, 5 + m.steps.size());
                }
            });
            add(inner, rows, "מחיקה", close, new Runnable() {
                @Override public void run() {
                    confirm(m, "מחיקת מאקרו", "למחוק את \"" + m.name + "\"?", "מחק", new Runnable() {
                        @Override public void run() {
                            MacroRunner.remove(a, m.id);
                            a.render();
                        }
                    });
                }
            });
        }
        TextView save = a.ui.filled("שמירה"), cancel = a.ui.tonal("ביטול");
        save.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                close.run();
                save(m);
            }
        });
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d[0].dismiss(); }
        });
        d[0] = a.ui.sheet(m.name.length() == 0 ? "מאקרו חדש" : m.name, inner, a.ui.pair(cancel, save),
                focus > 0 && focus < rows.size() ? rows.get(focus) : null);
        d[0].setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface di) {
                // "חזור" או "ביטול" אחרי שינוי: לא מאבדים את מה שנבנה בלי לשאול
                if (moving[0] || !dirty || a.isFinishing()) return;
                a.ui.confirm("המאקרו לא נשמר", "לשמור את השינויים?", "שמירה", "בלי לשמור", new Runnable() {
                    @Override public void run() { save(m); }
                }, null);
            }
        });
    }

    /** שורה בחלון: סוגרת אותו וממשיכה. */
    private void add(LinearLayout inner, List<View> rows, String label, final Runnable close, final Runnable go) {
        View v = a.ui.wide(label, new Runnable() {
            @Override public void run() {
                close.run();
                go.run();
            }
        });
        rows.add(v);
        inner.addView(v);
    }

    private Runnable back(final Macros.Macro m, final int focus) {
        return new Runnable() {
            @Override public void run() {
                dirty = true;
                edit(m, focus);
            }
        };
    }

    private void askName(final Macros.Macro m, final Runnable then) {
        input(m, "שם המאקרו (מה אומרים כדי להפעיל, למשל: לילה טוב)", m.name, new Ui.OnText() {
            @Override public void onText(String s) {
                String n = Commands.clean(s);
                if (n.length() > Macros.MAX_NAME) n = n.substring(0, Macros.MAX_NAME).trim();
                m.name = n;
                if (then != null && n.length() > 0) then.run();
                else changed(m, 3 + m.steps.size());
            }
        });
    }

    private void save(final Macros.Macro m) {
        if (!m.steps.isEmpty() && m.name.length() == 0) {
            askName(m, new Runnable() {
                @Override public void run() { save(m); }
            });
            return;
        }
        String no = Macros.missing(MacroRunner.load(a), m);
        if (no != null) {
            confirm(m, "המאקרו לא נשמר", no, "חזרה למאקרו", back(m, 0));
            return;
        }
        MacroRunner.save(a, m);
        a.render();
        StringBuilder sb = new StringBuilder("\"" + m.name + "\" פועל " + m.when() + ".");
        if (Macros.TIME.equals(m.trigger)) {
            long at = m.on ? MacroRunner.next(a, m, System.currentTimeMillis()) : -1;
            sb.append(at < 0 ? "\nלפי התנאים אין פעם קרובה שהוא יפעל." : "\nהפעם הבאה: " + Shabbat.when(at) + ".");
        }
        if (!Macros.MANUAL.equals(m.trigger)) sb.append("\nאפשר גם לומר את השם.");
        sb.append("\nחיוג והודעה מחכים תמיד לאישור שלך.");
        if (Macros.NOTIF.equals(m.trigger) && !NotifyListener.allowed(a)) {
            sb.append("\n\nכדי לראות הודעות, צריך לתת לעוזר גישה להתראות.");
            a.ui.confirm("המאקרו נשמר", sb.toString(), "גישה להתראות", "אחר כך", new Runnable() {
                @Override public void run() {
                    try {
                        a.startActivity(new Intent(NotifyListener.SETTINGS_ACTION));
                    } catch (Throwable t) {
                        a.ui.message("גישה להתראות", "המסך הזה לא נמצא בטלפון.");
                    }
                }
            }, null);
            return;
        }
        a.ui.message("המאקרו נשמר", sb.toString());
    }

    /** ניסיון: גם מאקרו שעוד לא נשמר, בלי להתחשב בתנאים. */
    private void tryNow(final Macros.Macro m) {
        Macros.Macro copy = Macros.decode(Macros.encode(Collections.singletonList(withId(m)))).get(0);
        for (Macros.Step s : copy.steps) {
            if (m.id == 0 && s.type == Macros.WAIT && s.seconds() > 60) {
                confirm(m, "הפעל עכשיו", "יש במאקרו המתנה של יותר מדקה, ולכן צריך לשמור אותו לפני הניסיון.", "חזרה למאקרו", back(m, 0));
                return;
            }
        }
        boolean ok = MacroRunner.start(a, copy, "");
        android.widget.Toast.makeText(a, ok ? "המאקרו פועל. התשובות במסך הראשי" : "הופעל כמה פעמים בדקה האחרונה. נסה עוד רגע",
                android.widget.Toast.LENGTH_LONG).show();
        edit(m, 5 + m.steps.size());
    }

    private static final int TRY_ID = 999999;

    private static Macros.Macro withId(Macros.Macro m) {
        if (m.id != 0) return m;
        Macros.Macro c = new Macros.Macro();
        c.id = TRY_ID;
        c.name = m.name.length() == 0 ? "מאקרו חדש" : m.name;
        c.trigger = m.trigger;
        c.arg = m.arg;
        c.aloud = m.aloud;
        c.steps.addAll(m.steps);
        return c;
    }

    // ---------- מתי ----------

    private static final String ZMAN = "zman";
    private static final String[] WHEN = {Macros.MANUAL, Macros.TIME, ZMAN, Macros.CHARGE_ON, Macros.CHARGE_OFF, Macros.BATTERY,
            Macros.BT_ON, Macros.BT_OFF, Macros.WIFI_ON, Macros.WIFI_OFF, Macros.CALL, Macros.NOTIF};
    private static final String[] WHEN_NAMES = {"רק כשאומרים את השם", "בשעה קבועה", "בזמן היום (שקיעה, הנץ...)",
            "הטלפון מתחיל להיטען", "הטלפון מתנתק מהמטען", "הסוללה חלשה", "בלוטות' מתחבר", "בלוטות' מתנתק",
            "התחברות לרשת אלחוטית", "ניתוק מרשת אלחוטית", "שיחה נכנסת", "הודעה או התראה"};

    private void askWhen(final Macros.Macro m, final Runnable then) {
        int sel = -1;
        String now = Macros.TIME.equals(m.trigger) && m.arg.startsWith("z") ? ZMAN : m.trigger;
        for (int i = 0; i < WHEN.length; i++) if (WHEN[i].equals(now) && (m.id != 0 || !m.steps.isEmpty())) sel = i;
        choose(m, "מתי המאקרו יפעל?", WHEN_NAMES, sel, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                String t = WHEN[i];
                if (Macros.TIME.equals(t)) askTime(m, "", then);
                else if (ZMAN.equals(t)) askZman(m, then);
                else if (Macros.BT_ON.equals(t) || Macros.BT_OFF.equals(t)) askFrom("איזה מכשיר?", "כל מכשיר", bonded(), m, t, then);
                else if (Macros.WIFI_ON.equals(t) || Macros.WIFI_OFF.equals(t)) askFrom("איזו רשת?", "כל רשת", networks(), m, t, then);
                else if (Macros.CALL.equals(t)) askCall(m, then);
                else if (Macros.NOTIF.equals(t)) askNotif(m, then);
                else set(m, t, "", "", then);
            }
        });
    }

    private static void set(Macros.Macro m, String trigger, String arg, String pkg, Runnable then) {
        m.trigger = trigger;
        m.arg = arg;
        m.pkg = pkg;
        then.run();
    }

    private void askTime(final Macros.Macro m, String error, final Runnable then) {
        input(m, error + "באיזו שעה? (למשל 0730 או 7:30)", Macros.TIME.equals(m.trigger) && !m.arg.startsWith("z") ? m.arg : "", new Ui.OnText() {
            @Override public void onText(String s) {
                String c = Macros.clock(s);
                if (c == null) askTime(m, "זו לא שעה. ", then);
                else set(m, Macros.TIME, c, "", then);
            }
        });
    }

    private void askZman(final Macros.Macro m, final Runnable then) {
        final int[] idx = {0, 2, 4, 6, 7, 8, 9, 10, Reminders.CANDLES, 11, 12, 13, 3, 5};
        String[] names = new String[idx.length];
        for (int i = 0; i < idx.length; i++) names[i] = Reminders.zmanName(idx[i]) + (idx[i] == Reminders.CANDLES ? " (לפי השקיעה, בכל יום שבתנאים)" : "");
        choose(m, "איזה זמן?", names, -1, new Ui.OnChoose() {
            @Override public void onChoose(final int z) {
                final int[] off = {0, -5, -10, -15, -30, -60, 5, 10, 15, 30, 60};
                String[] o = new String[off.length];
                for (int i = 0; i < off.length; i++) o[i] = off[i] == 0 ? "בזמן עצמו" : Reminders.offsetText(Math.abs(off[i]), off[i] < 0).trim();
                choose(m, Reminders.zmanName(idx[z]), o, 0, new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        if (idx[z] == Reminders.CANDLES && m.days == Macros.ALL_DAYS) m.days = 1 << 5; // הדלקת נרות: יום שישי
                        set(m, Macros.TIME, "z" + idx[z] + (off[i] < 0 ? "-" : "+") + Math.abs(off[i]), "", then);
                    }
                });
            }
        });
    }

    private void askFrom(String title, String any, final List<String> names, final Macros.Macro m, final String trigger, final Runnable then) {
        String[] items = new String[names.size() + 1];
        items[0] = any;
        for (int i = 0; i < names.size(); i++) items[i + 1] = names.get(i);
        choose(m, title, items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) { set(m, trigger, i == 0 ? "" : names.get(i - 1), "", then); }
        });
    }

    private List<String> bonded() {
        List<String> out = new ArrayList<>();
        try {
            for (android.bluetooth.BluetoothDevice d : android.bluetooth.BluetoothAdapter.getDefaultAdapter().getBondedDevices()) {
                if (d.getName() != null && !out.contains(d.getName())) out.add(d.getName());
            }
        } catch (Throwable ignored) {
            // אין בלוטות', או אין הרשאה
        }
        return out;
    }

    @SuppressWarnings("deprecation")
    private List<String> networks() {
        List<String> out = new ArrayList<>();
        String now = MacroRunner.ssid(a);
        if (!now.equals("?")) out.add(now);
        try {
            android.net.wifi.WifiManager w = (android.net.wifi.WifiManager) a.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            for (android.net.wifi.WifiConfiguration c : w.getConfiguredNetworks()) {
                String s = c.SSID == null ? "" : c.SSID.replaceAll("^\"|\"$", "").trim();
                if (s.length() > 0 && !out.contains(s)) out.add(s);
            }
        } catch (Throwable ignored) {
            // כשהרשת האלחוטית כבויה הרשימה ריקה
        }
        return out;
    }

    private void askCall(final Macros.Macro m, final Runnable then) {
        choose(m, "שיחה ממי?", new String[]{"כל שיחה", "איש קשר מסוים"}, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) set(m, Macros.CALL, "", "", then);
                else askPerson(m, then);
            }
        });
    }

    private void askPerson(final Macros.Macro m, final Runnable then) {
        input(m, "השם באנשי הקשר, או כינוי", "", new Ui.OnText() {
            @Override public void onText(String s) {
                final String n = Commands.clean(s);
                if (n.length() == 0) return;
                boolean known = Prefs.nickname(a, n) != null;
                try {
                    known |= !Contacts.find(a, n, 1).isEmpty();
                } catch (Throwable ignored) {
                }
                if (known) set(m, Macros.CALL, n, "", then);
                else confirm(m, "איש קשר", "לא מצאתי את \"" + n + "\" באנשי הקשר.", "שם אחר", new Runnable() {
                    @Override public void run() { askPerson(m, then); }
                });
            }
        });
    }

    private void askNotif(final Macros.Macro m, final Runnable then) {
        choose(m, "הודעה ממי?", new String[]{"מאפליקציה מסוימת", "מאדם מסוים (השם כמו שמופיע בהודעה)"}, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    apps(m, "איזו אפליקציה?", new Pick<Phone.App>() {
                        @Override public void on(Phone.App p) { set(m, Macros.NOTIF, p.label, p.pkg, then); }
                    });
                    return;
                }
                input(m, "השם כמו שמופיע בהודעה", "", new Ui.OnText() {
                    @Override public void onText(String s) {
                        if (Commands.clean(s).length() > 0) set(m, Macros.NOTIF, Commands.clean(s), "", then);
                    }
                });
            }
        });
    }

    private void apps(final Macros.Macro m, final String title, final Pick<Phone.App> cb) {
        android.widget.Toast.makeText(a, "טוען את רשימת האפליקציות...", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Phone.App> l = new ArrayList<>();
                try {
                    l.addAll(Phone.apps(a));
                } catch (Throwable ignored) {
                }
                final java.text.Collator col = java.text.Collator.getInstance(new java.util.Locale("he"));
                Collections.sort(l, new Comparator<Phone.App>() {
                    @Override public int compare(Phone.App x, Phone.App y) { return col.compare(x.label, y.label); }
                });
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (a.isFinishing()) return;
                        String[] names = new String[l.size()];
                        for (int i = 0; i < names.length; i++) names[i] = l.get(i).label;
                        final boolean[] done = {false};
                        backTo(a.ui.pick(title, names, new Ui.OnChoose() {
                            @Override public void onChoose(int i) {
                                done[0] = true;
                                cb.on(l.get(i));
                            }
                        }), done, m);
                    }
                });
            }
        }, "apps").start();
    }

    // ---------- תנאים ----------

    private void conditions(final Macros.Macro m, int focus) {
        LinearLayout inner = a.ui.column();
        List<View> rows = new ArrayList<>();
        final Dialog[] d = new Dialog[1];
        final boolean[] moving = {false};
        Runnable close = new Runnable() {
            @Override public void run() {
                moving[0] = true;
                d[0].dismiss();
            }
        };
        add(inner, rows, (m.days & Macros.ALL_DAYS) == Macros.ALL_DAYS ? "ימים: כל יום" : Macros.daysText(m.days), close, new Runnable() {
            @Override public void run() { days(m, 0); }
        });
        add(inner, rows, "שעות: " + (m.from == m.to ? "כל היום" : Macros.hm(m.from) + " עד " + Macros.hm(m.to)), close, new Runnable() {
            @Override public void run() { hours(m); }
        });
        add(inner, rows, "לא בשבת ובחג: " + (m.notShabbat ? "כן" : "לא"), close, new Runnable() {
            @Override public void run() {
                m.notShabbat = !m.notShabbat;
                conditions(m, 2);
            }
        });
        d[0] = a.ui.sheet("תנאים", inner, null, focus > 0 ? rows.get(focus) : null);
        d[0].setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface di) { if (!moving[0] && !a.isFinishing()) changed(m, 1); }
        });
    }

    private void days(final Macros.Macro m, int focus) {
        LinearLayout inner = a.ui.column();
        List<View> rows = new ArrayList<>();
        final Dialog[] d = new Dialog[1];
        final boolean[] moving = {false};
        Runnable close = new Runnable() {
            @Override public void run() {
                moving[0] = true;
                d[0].dismiss();
            }
        };
        String[] n = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
        for (int i = 0; i < 7; i++) {
            final int k = i;
            add(inner, rows, ((m.days & 1 << i) != 0 ? "✓ " : "    ") + n[i], close, new Runnable() {
                @Override public void run() {
                    m.days ^= 1 << k;
                    days(m, k);
                }
            });
        }
        d[0] = a.ui.sheet("באילו ימים?", inner, null, focus > 0 ? rows.get(focus) : null);
        d[0].setOnDismissListener(new DialogInterface.OnDismissListener() {
            @Override public void onDismiss(DialogInterface di) { if (!moving[0] && !a.isFinishing()) conditions(m, 0); }
        });
    }

    private void hours(final Macros.Macro m) {
        choose(m, "באילו שעות?", new String[]{"כל היום", "טווח שעות"}, m.from == m.to ? 0 : 1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    m.from = m.to = 0;
                    conditions(m, 1);
                    return;
                }
                hour(m, "משעה (למשל 0800)", m.from == m.to ? "" : Macros.hm(m.from), new Pick<Integer>() {
                    @Override public void on(final Integer from) {
                        hour(m, "עד שעה (למשל 2200)", m.from == m.to ? "" : Macros.hm(m.to), new Pick<Integer>() {
                            @Override public void on(Integer to) {
                                m.from = from;
                                m.to = to;
                                conditions(m, 1);
                            }
                        });
                    }
                });
            }
        });
    }

    private void hour(final Macros.Macro m, final String title, String value, final Pick<Integer> cb) {
        input(m, title, value, new Ui.OnText() {
            @Override public void onText(String s) {
                String c = Macros.clock(s);
                if (c == null) hour(m, title.startsWith("זו לא") ? title : "זו לא שעה. " + title, s, cb);
                else cb.on(Macros.minutes(c));
            }
        });
    }

    // ---------- פעולות ----------

    /** בקשות מוכנות: מה שמוצג, והבקשה עצמה (MacrosTest בודק שהעוזר מבין כל אחת). */
    static final String[][] READY = {
            {"מצב שקט", "מצב שקט"}, {"מצב רטט", "מצב רטט"}, {"צלצול רגיל", "מצב רגיל"},
            {"הדלקת הפנס", "הדלק פנס"}, {"כיבוי הפנס", "כבה פנס"},
            {"הדלקת הרשת האלחוטית", "הדלק WiFi"}, {"כיבוי הרשת האלחוטית", "כבה WiFi"},
            {"הדלקת בלוטות'", "הדלק בלוטות'"}, {"כיבוי בלוטות'", "כבה בלוטות'"},
            {"הפעלת מוזיקה", "תפעיל מוזיקה"}, {"עצירת המוזיקה", "עצור את המוזיקה"},
            {"כמה סוללה יש", "כמה סוללה"}, {"זמני היום", "זמני היום"}, {"הדף היומי", "מה הדף היומי"}, {"מה יש לי היום", "מה יש לי היום"},
    };

    private void askStep(final Macros.Macro m, final int at, final Runnable then) {
        final boolean event = Macros.CALL.equals(m.trigger) || Macros.NOTIF.equals(m.trigger);
        final List<String> items = new ArrayList<>();
        items.add("בקשה בהקלדה (כל מה שהעוזר מבין)");
        items.add("המתנה");
        items.add("לומר משפט");
        items.add("פתיחת אפליקציה");
        items.add("הפקודות שלי");
        if (event) items.add(Macros.CALL.equals(m.trigger) ? "לומר מי מתקשר" : "להקריא את ההודעה");
        final int fixed = items.size();
        for (String[] r : READY) items.add(r[0]);
        choose(m, "מה לעשות?", items.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i >= fixed) put(m, at, Macros.ASK, READY[i - fixed][1], then);
                else if (i == 0) askText(m, at, Macros.ASK, "הבקשה, כמו שאומרים לעוזר", then);
                else if (i == 1) askWait(m, at, then);
                else if (i == 2) askText(m, at, Macros.SAY, "מה העוזר יגיד", then);
                else if (i == 3) {
                    apps(m, "איזו אפליקציה?", new Pick<Phone.App>() {
                        @Override public void on(Phone.App p) { put(m, at, Macros.ASK, "פתח את " + p.label, then); }
                    });
                } else if (i == 4) askCommand(m, at, then);
                else put(m, at, Macros.ASK, Macros.CALL.equals(m.trigger) ? "תגיד מי מתקשר" : "תקריא את ההודעה", then);
            }
        });
    }

    private static void put(Macros.Macro m, int at, char type, String arg, Runnable then) {
        Macros.Step s = new Macros.Step(type, arg);
        if (at < 0) m.steps.add(s);
        else m.steps.set(at, s);
        then.run();
    }

    private void askText(final Macros.Macro m, final int at, final char type, String title, final Runnable then) {
        input(m, title, at >= 0 && m.steps.get(at).type == type ? m.steps.get(at).arg : "", new Ui.OnText() {
            @Override public void onText(String s) {
                if (s.trim().length() > 0) put(m, at, type, s.trim(), then);
                else if (!m.steps.isEmpty()) then.run();
            }
        });
    }

    private void askWait(final Macros.Macro m, final int at, final Runnable then) {
        final int[] sec = {2, 5, 10, 30, 60, 300, 600, 900, 1800, 3600, 7200};
        String[] n = new String[sec.length + 1];
        for (int i = 0; i < sec.length; i++) n[i] = Macros.waitText(sec[i]);
        n[sec.length] = "מספר אחר של דקות";
        choose(m, "כמה לחכות?", n, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i < sec.length) {
                    put(m, at, Macros.WAIT, String.valueOf(sec[i]), then);
                    return;
                }
                input(m, "כמה דקות? (עד " + Macros.MAX_WAIT / 60 + ")", "", new Ui.OnText() {
                    @Override public void onText(String s) {
                        String d = Rules.digits(s);
                        int min = d.length() == 0 || d.length() > 4 ? 0 : Integer.parseInt(d);
                        if (min < 1 || min > Macros.MAX_WAIT / 60) askWait(m, at, then);
                        else put(m, at, Macros.WAIT, String.valueOf(min * 60), then);
                    }
                });
            }
        });
    }

    private void askCommand(final Macros.Macro m, final int at, final Runnable then) {
        final List<String> names = new ArrayList<>();
        for (Commands.Cmd c : Commands.load(a)) if (!c.names.isEmpty()) names.add(c.names.get(0));
        if (names.isEmpty()) {
            confirm(m, "הפקודות שלי", "עוד אין פקודות. מוסיפים בהגדרות > פקודות ומאקרו > פקודות שלי.", "פעולה אחרת", new Runnable() {
                @Override public void run() { askStep(m, at, then); }
            });
            return;
        }
        choose(m, "איזו פקודה?", names.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) { put(m, at, Macros.ASK, names.get(i), then); }
        });
    }

    private void stepMenu(final Macros.Macro m, final int k) {
        final List<String> items = new ArrayList<>();
        items.add("שינוי");
        items.add("מחיקה");
        if (k > 0) items.add("הזזה למעלה");
        if (k < m.steps.size() - 1) items.add("הזזה למטה");
        choose(m, (k + 1) + ". " + m.steps.get(k).describe(), items.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                String what = items.get(i);
                if (i == 0) {
                    askStep(m, k, back(m, 2 + k));
                } else if (i == 1) {
                    m.steps.remove(k);
                    changed(m, 1 + Math.max(0, k));
                } else {
                    int to = what.equals("הזזה למעלה") ? k - 1 : k + 1;
                    Collections.swap(m.steps, k, to);
                    changed(m, 2 + to);
                }
            }
        });
    }
}
