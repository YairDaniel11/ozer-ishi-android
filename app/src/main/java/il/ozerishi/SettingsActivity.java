package il.ozerishi;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.List;

/** הגדרות: מראה, תשובות וקול, הכתבה, אנציקלופדיה, ועזרה. כל שורה פותחת בחירה או מחליפה מצב. */
public class SettingsActivity extends Activity {
    private Ui ui;
    private LinearLayout list;
    private View firstRow;

    @Override
    protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        render();
    }

    // החלקה משמאל לימין (מסך מגע) - חזרה למסך הראשי
    private float swipeX, swipeY;
    private boolean swipeLive;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        float d = getResources().getDisplayMetrics().density;
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                swipeX = e.getX();
                swipeY = e.getY();
                swipeLive = true;
                break;
            case android.view.MotionEvent.ACTION_MOVE:
            case android.view.MotionEvent.ACTION_UP:
                if (!swipeLive) break;
                float dx = e.getX() - swipeX, dy = Math.abs(e.getY() - swipeY);
                if (dy > 40 * d && dy > Math.abs(dx)) swipeLive = false; // גלילה - לא החלקה
                else if (dx > 100 * d && dx > dy * 2) {
                    swipeLive = false;
                    finish();
                    return true;
                }
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    /** בונה את כל המסך מחדש (אחרי שינוי מראה - בצבעים החדשים, בלי לאבד את המקום). */
    private void render() {
        final int focusedIndex = focusedRowIndex();
        ui = new Ui(this);
        ui.styleWindow(this);
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.surface);

        LinearLayout top = ui.row();
        top.setPadding(ui.dp(8), ui.dp(8), ui.dp(20), ui.dp(8));
        TextView title = ui.text("הגדרות", 22, ui.onSurface, true);
        title.setPadding(ui.dp(12), 0, 0, 0);
        top.addView(title, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(top);

        final int keepY = scroller != null ? scroller.getScrollY() : 0;
        final ScrollView sv = new ScrollView(this);
        list = ui.column();
        list.setPadding(0, 0, 0, ui.dp(24));
        sv.addView(list);
        root.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        firstRow = null;

        // השימושיים ביותר - בראש, כדי שלא יהיה צריך לדפדף עד הסוף
        list.addView(ui.section("שיחה ואנשי קשר"));
        row("ניקוי השיחה", "מוחק את הבקשות והתשובות שעל המסך", new Runnable() {
            @Override public void run() {
                Core.get(SettingsActivity.this).clearHistory();
                ui.message("ניקוי השיחה", "השיחה נוקתה. היא תיעלם כשתחזור למסך הראשי.");
            }
        });
        nicknamesRow();
        String em = Prefs.emergency(this);
        row("איש קשר לחירום", em.length() > 0 ? em + " (\"חירום\" מכין לו SMS עם המיקום)" : "לא הוגדר - לחיצה להגדרה", new Runnable() {
            @Override public void run() {
                contactName("איש קשר לחירום", new Ui.OnText() {
                    @Override public void onText(String s) {
                        Prefs.setEmergency(SettingsActivity.this, s);
                        render();
                    }
                });
            }
        });


        list.addView(ui.section("מראה"));
        paletteRow();
        choiceRow("מצב תצוגה", Prefs.MODE_NAMES, Prefs.mode(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setMode(SettingsActivity.this, i); recreate(); }
        });
        choiceRow("גודל טקסט", Prefs.SIZE_NAMES, Prefs.textSize(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setTextSize(SettingsActivity.this, i); render(); }
        });
        toggleRow("מסך קטן: להסתיר את שורת המקשים", Prefs.hideKeyHints(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setHideKeyHints(SettingsActivity.this, v); }
        });
        toggleRow("מסך קטן: שורת הקלדה נמוכה", Prefs.compactBar(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setCompactBar(SettingsActivity.this, v); }
        });
        toggleRow("המסך לא כבה כשהעוזר פתוח", Prefs.keepScreenOn(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setKeepScreenOn(SettingsActivity.this, v); }
        });

        list.addView(ui.section("פעולה ברקע"));
        toggleRow("סמל בשורת ההתראות (פתיחה מהירה, המודל נשאר טעון)", Prefs.background(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setBackground(SettingsActivity.this, v);
                Background.apply(SettingsActivity.this);
            }
        });
        choiceRow("לחיצה ארוכה מכל מקום פותחת הקשבה", Prefs.KEY_NAMES, Prefs.shortcutKey(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                Prefs.setShortcutKey(SettingsActivity.this, i);
                render();
                if (i != 0 && !Keys.running()) shortcutHelp();
            }
        });

        list.addView(ui.section("תשובות וקול"));
        choiceRow("תשובות", Prefs.OUT_NAMES, Prefs.output(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setOutput(SettingsActivity.this, i); render(); }
        });
        choiceRow("מהירות הקראה", Prefs.RATE_NAMES, Prefs.rate(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                Prefs.setRate(SettingsActivity.this, i);
                Core c = Core.get(SettingsActivity.this);
                c.speaker.setRate(Prefs.RATES[i]);
                c.speaker.speak("כך נשמעת המהירות הזו.");
                render();
            }
        });
        row("קול ההקראה", "הגדרות ההקראה של המערכת (בחירת \"אהרון\" כברירת מחדל)", new Runnable() {
            @Override public void run() { openTtsSettings(); }
        });

        list.addView(ui.section("הכתבה"));
        toggleRow("צפצוף כשמתחילים להקשיב", Prefs.beep(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setBeep(SettingsActivity.this, v); }
        });
        choiceRow("הפסקה שמסיימת את ההקשבה", Prefs.PAUSE_NAMES, Prefs.pause(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setPause(SettingsActivity.this, i); render(); }
        });
        toggleRow("שליחה מיד אחרי הדיבור", Prefs.autoSend(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setAutoSend(SettingsActivity.this, v); }
        });
        toggleRow("להתחיל להקשיב כשהאפליקציה נפתחת", Prefs.listenOnOpen(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setListenOnOpen(SettingsActivity.this, v); }
        });

        list.addView(ui.section("שיחה"));
        choiceRow("בכל פתיחה", Prefs.OPEN_NAMES, Prefs.openMode(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setOpenMode(SettingsActivity.this, i); render(); }
        });
        toggleRow("חיוג מיד כשנמצא איש קשר אחד (בלי אישור)", Prefs.autoCall(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setAutoCall(SettingsActivity.this, v); }
        });

        list.addView(ui.section("זמני היום"));
        choiceRow("עיר", Zmanim.cityNames(), Prefs.city(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setCity(SettingsActivity.this, i); render(); }
        });
        choiceRow("הדלקת נרות לפני השקיעה", Zmanim.CANDLE_NAMES, Prefs.candles(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setCandles(SettingsActivity.this, i); render(); }
        });

        list.addView(ui.section("מציאת הטלפון"));
        toggleRow("צלצול חזק כשאותו מספר מתקשר 3 פעמים תוך 5 דקות (גם במצב שקט)", Prefs.findCalls(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setFindCalls(SettingsActivity.this, v);
                if (v) ask(android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.READ_CALL_LOG);
            }
        });
        toggleRow("צלצול חזק כשמגיע SMS עם מילת הקוד", Prefs.findSms(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setFindSms(SettingsActivity.this, v);
                if (v) ask(android.Manifest.permission.RECEIVE_SMS);
            }
        });
        if (Prefs.findSms(this)) {
            row("מילת הקוד", Prefs.findCode(this), new Runnable() {
                @Override public void run() {
                    ui.input("מילת הקוד (לפחות 3 תווים)", Prefs.findCode(SettingsActivity.this), new Ui.OnText() {
                        @Override public void onText(String s) {
                            if (Guard.normCode(s).length() >= 3) Prefs.setFindCode(SettingsActivity.this, s);
                            render();
                        }
                    });
                }
            });
            toggleRow("לשלוח בחזרה את המיקום ב-SMS", Prefs.findLocation(this), new Toggle() {
                @Override public void set(boolean v) {
                    Prefs.setFindLocation(SettingsActivity.this, v);
                    if (v) ask(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.SEND_SMS);
                }
            });
        }

        list.addView(ui.section("מצב לילה"));
        toggleRow("השתקה אוטומטית בלילה", Prefs.night(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setNight(SettingsActivity.this, v);
                Guard.applyNight(SettingsActivity.this);
                if (v && Build.VERSION.SDK_INT >= 24) {
                    android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                        try {
                            startActivity(new Intent("android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS"));
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });
        if (Prefs.night(this)) {
            timeRow("מ-", true);
            timeRow("עד", false);
        }

        list.addView(ui.section("אנציקלופדיה"));
        final Wiki wiki = Core.get(this).assistant.wiki();
        final LinearLayout zimRow = row("קבצי ZIM", "מחפש קבצים...", new Runnable() {
            @Override public void run() { scanZims(wiki, true); }
        });
        zimValue = (TextView) zimRow.getChildAt(1);
        scanZims(wiki, false);

        list.addView(ui.section("עזרה"));
        row("מקשים", "✱ דיבור · # הגדרות · חיוג = אישור · כל מקש עוצר הקראה", new Runnable() {
            @Override public void run() { ui.message("מקשים", keysHelp()); }
        });
        row("שליחת יומן תקלות", "שולח את log.txt דרך תפריט השיתוף", new Runnable() {
            @Override public void run() { shareLog(); }
        });
        row("אודות", versionName(), new Runnable() {
            @Override public void run() { ui.message("עוזר אישי", about(), true); }
        });
        row(Guide.TITLE, "מה העוזר יודע לעשות - הסבר פשוט עם דוגמאות", new Runnable() {
            @Override public void run() { ui.message(Guide.TITLE, Guide.TEXT, true); }
        });
        row("עדכון גרסה", "בדיקה אם יש גרסה חדשה והתקנה (דורש רשת)", new Runnable() {
            @Override public void run() { Updater.manualCheck(SettingsActivity.this, ui); }
        });
        toggleRow("לבדוק עדכונים אוטומטית כשיש רשת", Prefs.autoUpdate(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setAutoUpdate(SettingsActivity.this, v); }
        });

        setContentView(root);
        scroller = sv;
        final View target = focusedIndex >= 0 && focusedIndex < list.getChildCount() ? list.getChildAt(focusedIndex) : firstRow;
        // אחרי שינוי הגדרה המסך נבנה מחדש: חוזרים לאותו מיקום גלילה ורק אז ממקדים (אחרת המסך "קופץ")
        sv.post(new Runnable() {
            @Override public void run() {
                sv.scrollTo(0, keepY);
                if (target != null) target.requestFocus();
            }
        });
    }

    private ScrollView scroller;

    private TextView zimValue;

    /** חיפוש קובצי ZIM ברקע (סריקת הזיכרון והכרטיס יכולה לקחת זמן) ועדכון השורה. */
    private void scanZims(final Wiki wiki, final boolean rescan) {
        final TextView target = zimValue;
        if (target == null) return;
        target.setText("מחפש קבצים...");
        new Thread(new Runnable() {
            @Override public void run() {
                if (rescan) wiki.rescan(SettingsActivity.this);
                final List<String> names = wiki.names(SettingsActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        target.setText(names.isEmpty()
                                ? "לא נמצאו קבצים בזיכרון או בכרטיס. לחיצה = חיפוש מחדש"
                                : join(names) + "  (לחיצה = חיפוש מחדש)");
                    }
                });
            }
        }, "zim-scan").start();
    }

    private int focusedRowIndex() {
        if (list == null) return -1;
        View f = getCurrentFocus();
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i) == f) return i;
        return -1;
    }

    // ---------- שורות ----------

    private LinearLayout row(String title, String value, final Runnable onClick) {
        LinearLayout r = ui.column();
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackgroundDrawable(ui.ghost(16));
        r.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12));
        r.setMinimumHeight(ui.dp(56));
        r.addView(ui.text(title, 17, ui.onSurface, false));
        if (value != null && value.length() > 0) r.addView(ui.text(value, 14, ui.onSurfaceVariant, false));
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onClick.run(); }
        });
        list.addView(r, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 8, 0, 8, 0));
        if (firstRow == null) firstRow = r;
        return r;
    }

    private void choiceRow(final String title, final String[] names, final int current, final Ui.OnChoose cb) {
        row(title, names[Math.max(0, Math.min(names.length - 1, current))], new Runnable() {
            @Override public void run() { ui.choose(title, names, current, cb); }
        });
    }

    /** ערכת צבע: שורה עם עיגולי צבע, ובחירה מרשימה. */
    private void paletteRow() {
        final int cur = Prefs.palette(this);
        LinearLayout r = row("ערכת צבע", Ui.PALETTE_NAMES[cur], new Runnable() {
            @Override public void run() {
                ui.choose("ערכת צבע", Ui.PALETTE_NAMES, cur, new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setPalette(SettingsActivity.this, i); render(); }
                });
            }
        });
        LinearLayout dots = ui.row();
        dots.setPadding(0, ui.dp(6), 0, 0);
        for (int i = 0; i < Ui.PALETTE_SEEDS.length; i++) {
            View d = new View(this);
            int size = ui.dp(i == cur ? 22 : 16);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(ui.dark ? Ui.mix(Ui.PALETTE_SEEDS[i], 0xFFFFFFFF, 0.45f) : Ui.PALETTE_SEEDS[i]);
            if (i == cur) g.setStroke(ui.dp(2), ui.onSurface);
            d.setBackgroundDrawable(g);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(size, size);
            p.setMargins(ui.dp(4), 0, ui.dp(4), 0);
            dots.addView(d, p);
        }
        r.addView(dots);
    }

    /** כינויים לאנשי קשר: "אמא" -> "רחל כהן". לחיצה: הוספה, או מחיקה של כינוי קיים. */
    private void nicknamesRow() {
        final java.util.LinkedHashMap<String, String> m = Prefs.nicknames(this);
        StringBuilder sum = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : m.entrySet()) {
            if (sum.length() > 0) sum.append(" · ");
            sum.append(e.getKey()).append(" = ").append(e.getValue());
        }
        row("כינויים", m.isEmpty() ? "למשל \"אמא\" = רחל כהן. לחיצה להוספה" : sum.toString(), new Runnable() {
            @Override public void run() {
                final java.util.List<String> keys = new java.util.ArrayList<>(m.keySet());
                String[] items = new String[keys.size() + 1];
                items[0] = "+ כינוי חדש";
                for (int i = 0; i < keys.size(); i++) items[i + 1] = keys.get(i) + " = " + m.get(keys.get(i)) + "  (לחיצה = מחיקה)";
                ui.choose("כינויים", items, -1, new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        if (i == 0) addNickname();
                        else {
                            Prefs.setNickname(SettingsActivity.this, keys.get(i - 1), null);
                            render();
                        }
                    }
                });
            }
        });
    }

    private void addNickname() {
        ui.input("הכינוי (למשל: אמא)", "", new Ui.OnText() {
            @Override public void onText(final String nick) {
                if (nick.length() == 0) return;
                contactName("למי הכינוי \"" + nick + "\"?", new Ui.OnText() {
                    @Override public void onText(String name) {
                        if (name.length() == 0) return;
                        Prefs.setNickname(SettingsActivity.this, nick, name);
                        render();
                    }
                });
            }
        });
    }

    // ---------- בחירת איש קשר מרשימת אנשי הקשר (במקום להקליד שם ארוך / באנגלית) ----------

    private static final int PICK_CONTACT = 7;
    private Ui.OnText picked;

    /** בחירה: מאנשי הקשר של הטלפון, או הקלדת שם. */
    private void contactName(final String title, final Ui.OnText cb) {
        final Intent pick = new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI);
        if (pick.resolveActivity(getPackageManager()) == null) {
            ui.input("השם של איש הקשר בטלפון", "", cb);
            return;
        }
        ui.choose(title, new String[]{"בחירה מאנשי הקשר", "הקלדת שם"}, 0, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 1) {
                    ui.input("השם של איש הקשר בטלפון", "", cb);
                    return;
                }
                picked = cb;
                try {
                    startActivityForResult(pick, PICK_CONTACT);
                } catch (Throwable t) {
                    picked = null;
                    ui.input("השם של איש הקשר בטלפון", "", cb);
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK_CONTACT) return;
        Ui.OnText cb = picked;
        picked = null;
        if (cb == null || res != RESULT_OK || data == null || data.getData() == null) return;
        String name = null;
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(data.getData(),
                    new String[]{android.provider.ContactsContract.Contacts.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Throwable t) {
            Files.log("בחירת איש קשר: " + t);
        } finally {
            if (c != null) c.close();
        }
        if (name == null || name.trim().length() == 0) {
            ui.message("איש קשר", "לא הצלחתי לקרוא את השם של איש הקשר שנבחר. אפשר להקליד אותו.");
            return;
        }
        cb.onText(name.trim());
    }

    private interface Toggle {
        void set(boolean v);
    }

    private void toggleRow(String title, final boolean value, final Toggle t) {
        LinearLayout r = ui.row();
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackgroundDrawable(ui.ghost(16));
        r.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12));
        r.setMinimumHeight(ui.dp(56));
        r.addView(ui.text(title, 17, ui.onSurface, false), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(switchView(value));
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                t.set(!value);
                render();
            }
        });
        list.addView(r, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 8, 0, 8, 0));
        if (firstRow == null) firstRow = r;
    }

    /** מתג בסגנון M3, מצויר (לא Switch של המערכת, שב-4.4 נראה אחרת לגמרי). */
    private View switchView(boolean on) {
        LinearLayout track = ui.row();
        track.setGravity(on ? Gravity.START : Gravity.END);
        android.graphics.drawable.GradientDrawable bg = ui.shape(on ? ui.primary : ui.surfaceHigh, 16);
        if (!on) bg.setStroke(ui.dp(2), ui.outline);
        track.setBackgroundDrawable(bg);
        track.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        View knob = new View(this);
        android.graphics.drawable.GradientDrawable k = new android.graphics.drawable.GradientDrawable();
        k.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        k.setColor(on ? ui.onPrimary : ui.outline);
        knob.setBackgroundDrawable(k);
        int s = ui.dp(on ? 24 : 18);
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(s, s);
        if (!on) kp.setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
        track.addView(knob, kp);
        track.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(56), ui.dp(32)));
        return track;
    }

    // ---------- פעולות ----------

    private void openTtsSettings() {
        try {
            Intent i = new Intent("com.android.settings.TTS_SETTINGS");
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            ui.message("קול ההקראה", "לא ניתן לפתוח את הגדרות ההקראה במכשיר הזה. אפשר למצוא אותן בהגדרות > שפה וקלט > פלט טקסט לדיבור.");
        }
    }

    /** שעה של מצב הלילה - הקלדה חופשית (למשל 22:45). */
    private void timeRow(final String title, final boolean from) {
        int cur = from ? Prefs.nightFrom(this) : Prefs.nightTo(this);
        row(title, Prefs.hm(cur), new Runnable() {
            @Override public void run() {
                int now = from ? Prefs.nightFrom(SettingsActivity.this) : Prefs.nightTo(SettingsActivity.this);
                ui.input(from ? "מאיזו שעה (למשל 22:45)" : "עד איזו שעה (למשל 06:30)", Prefs.hm(now), new Ui.OnText() {
                    @Override public void onText(String s) {
                        int m = Prefs.parseTime(s);
                        if (m < 0) {
                            ui.message("שעה לא תקינה", "אפשר לכתוב למשל 22:45, 7:00 או 2330.");
                            return;
                        }
                        if (from) Prefs.setNightFrom(SettingsActivity.this, m);
                        else Prefs.setNightTo(SettingsActivity.this, m);
                        Guard.applyNight(SettingsActivity.this);
                        render();
                    }
                });
            }
        });
    }

    /** מבקש הרשאות שעוד לא ניתנו (אנדרואיד 6+). */
    private void ask(String... perms) {
        if (Build.VERSION.SDK_INT < 23) return;
        java.util.ArrayList<String> want = new java.util.ArrayList<>();
        for (String p : perms) if (checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) want.add(p);
        if (!want.isEmpty()) requestPermissions(want.toArray(new String[0]), 5);
    }

    private void shareLog() {
        File f = Files.logFile();
        String text = "";
        try {
            if (f != null && f.isFile()) {
                text = Files.readUtf8(f);
                if (text.length() > 60000) text = text.substring(text.length() - 60000);
            }
        } catch (Throwable ignored) {
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "יומן עוזר אישי " + versionName());
        send.putExtra(Intent.EXTRA_TEXT, "עוזר אישי " + versionName() + "\n" + Build.MANUFACTURER + " " + Build.MODEL
                + ", אנדרואיד " + Build.VERSION.RELEASE + "\n\n" + text);
        // file:// מותר רק עד אנדרואיד 6
        if (Build.VERSION.SDK_INT < 24 && f != null && f.isFile()) send.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
        try {
            startActivity(Intent.createChooser(send, "שליחת יומן"));
        } catch (Throwable t) {
            ui.message("שליחת יומן", "אין אפליקציה לשיתוף. הקובץ נמצא ב-" + (f != null ? f.getAbsolutePath() : "?"));
        }
    }

    private String versionName() {
        try {
            android.content.pm.PackageInfo pi = getPackageManager().getPackageInfo(getPackageName(), 0);
            String v = pi.versionName;
            return "גרסה " + (v != null && v.startsWith("v") ? v : "v" + v);
        } catch (Exception e) {
            return "";
        }
    }

    private String keysHelp() {
        return "✱ או לחצן האוזנייה - התחלת דיבור, ולחיצה נוספת - עצירה.\n"
                + "# או תפריט - הגדרות.\n"
                + "אישור (OK) - שליחת מה שהוקלד, או לחיצה על הכפתור המסומן.\n"
                + "חיוג (המקש הירוק) - אישור חיוג שהעוזר הציע.\n"
                + "חזור - עצירת הקשבה, או יציאה.\n"
                + "כל מקש בזמן הקראה - עוצר את ההקראה.\n"
                + "חיצים - מעבר בין הכפתורים. הכפתור המסומן מוקף במסגרת.";
    }

    /**
     * קיצור מכל מקום דורש שירות נגישות. בחלק מהמכשירים (למשל Qin) אין מסך נגישות בהגדרות -
     * אז אפשר להפעיל דרך מחשב, ובינתיים יש את הסמל בשורת ההתראות.
     */
    private void shortcutHelp() {
        final Intent acc = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
        boolean hasScreen = acc.resolveActivity(getPackageManager()) != null;
        String body = "כדי שהלחיצה הארוכה תעבוד מכל מקום בטלפון, צריך להפעיל את \"עוזר אישי\" בהגדרות הנגישות של הטלפון.\n\n"
                + "בתוך העוזר עצמו זה לא נחוץ: שם ✱ תמיד מתחיל להקשיב.\n\n"
                + "אם אין במכשיר מסך נגישות (יש מכשירים כאלה, למשל Qin), אפשר להפעיל את השירות דרך מחשב עם adb:\n"
                + "adb shell settings put secure enabled_accessibility_services il.ozerishi/il.ozerishi.Keys\n"
                + "adb shell settings put secure accessibility_enabled 1\n\n"
                + "בלי זה אפשר להשתמש בסמל שבשורת ההתראות (\"פעולה ברקע\" למעלה) - לחיצה עליו פותחת הקשבה.";
        if (!hasScreen) {
            ui.message("קיצור מקש", body, true);
            return;
        }
        ui.confirm("קיצור מקש", body, "פתח את הגדרות הנגישות", "סגירה", new Runnable() {
            @Override public void run() {
                try {
                    startActivity(acc);
                } catch (Throwable t) {
                    ui.message("קיצור מקש", "לא ניתן לפתוח את הגדרות הנגישות במכשיר הזה.");
                }
            }
        }, null);
    }

    /** אודות: מספר הגרסה מודגש ובגדול בראש. */
    private CharSequence about() {
        String ver = versionName();
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder(ver);
        sb.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD), 0, ver.length(), 0);
        sb.setSpan(new android.text.style.RelativeSizeSpan(1.3f), 0, ver.length(), 0);
        sb.setSpan(new android.text.style.ForegroundColorSpan(ui.primary), 0, ver.length(), 0);
        return sb.append(aboutBody());
    }

    private String aboutBody() {
        return "\n\nעוזר קולי בעברית שעובד בלי אינטרנט: הכתבה, אנשי קשר, אנציקלופדיה, תזכורות, פתקים ולוח שנה.\n\n"
                + "קרדיטים:\n"
                + "• מודל ההכתבה: ivrit.ai - zipformer2-66m-streaming-he, ברישיון CC-BY-4.0.\n"
                + "• ONNX Runtime (Microsoft) - רישיון MIT.\n"
                + "• סדר הרמב\"ם היומי ושמות ההלכות: hebcal (@hebcal/learning) - רישיון BSD-2.\n"
                + "• פענוח ZIM: zstd-jni (BSD), aircompressor (Apache 2.0), XZ for Java (רשות הציבור).\n"
                + "• ההקראה נעשית במנוע ההקראה המותקן במכשיר.";
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(s);
        }
        return sb.toString();
    }

    private boolean closeKeyDown;

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // # או תפריט סוגרים את ההגדרות - רק אם הלחיצה התחילה כאן (ולא שחרור המקש שפתח אותן)
        int c = e.getKeyCode();
        if (c == KeyEvent.KEYCODE_POUND || c == KeyEvent.KEYCODE_MENU) {
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) closeKeyDown = true;
            else if (e.getAction() == KeyEvent.ACTION_UP && closeKeyDown) finish();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
