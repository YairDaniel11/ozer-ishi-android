package il.ozerishi;

import android.Manifest;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputType;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * הכתבה לתוך שדה באפליקציה אחרת עם root, בלי נגישות ובלי מקלדת נוספת.
 * אותו רעיון כמו מקלדת: רק "שיטת קלט" יכולה לכתוב לשדה של אפליקציה אחרת (commitText, עם עברית).
 * העוזר מכיל שיטת קלט קטנה משלו, שלא מופיעה כמקלדת רגילה: בלחיצה ארוכה על המקש (RootKeys)
 * העוזר עובר אליה זמנית (su: ime enable/set), מקשיב בחלונית קטנה בתחתית, כותב את הטקסט לשדה,
 * ומחזיר את המקלדת הקודמת. אם אין שדה כתיבה בפוקוס - חוזר מיד ופותח את העוזר במקום.
 */
public class TypeIme extends InputMethodService implements Core.Screen {
    static final String ID = "il.ozerishi/.TypeIme";
    /** כמה מחכים לשדה כתיבה אחרי המעבר לשיטת הקלט, לפני שמחליטים שאין שדה. */
    private static final long PROBE_MS = 1200;

    private static final Handler H = new Handler(Looper.getMainLooper());
    /** המקלדת שהייתה לפני המעבר; null = לא באמצע הכתבה. */
    private static volatile String prev;
    private static volatile boolean gotField;
    /** מתי הוחזרה המקלדת הקודמת: בשניות שאחרי זה המערכת עוד עוברת אליה, וזו לא בחירה ידנית. */
    private static volatile long restoredAt;
    private static TypeIme instance;

    private Core core;
    private Ui ui;
    private TextView text, hint;
    private boolean listening, done;

    // ---------- התחלה מ-RootKeys ----------

    /** לחיצה ארוכה על מקש ה-root: מנסה הכתבה לשדה; אם אין שדה - פותח את העוזר. */
    static void begin(final Context c) {
        if (prev != null) return; // כבר באמצע
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                String cur = firstLine(Link.su("settings get secure default_input_method"));
                if (cur.equals(ID)) {
                    // נשארנו "מקלדת" מהכתבה קודמת שלא הסתיימה (למשל העוזר נסגר באמצע): קודם מחזירים
                    String saved = savedPrev(app);
                    if (saved.length() > 0) Link.su("ime set " + saved + " ; ime disable " + ID);
                    savePrev(app, "");
                }
                // לא "חבילה/מחלקה" = su סירב או נכשל: פותחים את העוזר במקום
                if (cur.indexOf('/') < 0 || cur.equals(ID)) {
                    openAssistant(app);
                    return;
                }
                prev = cur;
                savePrev(app, cur); // אם התהליך נסגר באמצע - יודעים לאן לחזור
                gotField = false;
                final int my = ++session;
                Link.su("ime enable " + ID + " ; ime set " + ID);
                // שומר: הכתבה לא נשארת פתוחה (והמקלדת לא נשארת מוחלפת) יותר מדקה וחצי
                H.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (prev == null || session != my) return;
                        Files.log("הכתבה לשדה (root): לא הסתיימה בזמן - מחזיר את המקלדת");
                        TypeIme t = instance;
                        if (t != null) t.cancel();
                        else restore();
                    }
                }, WATCHDOG_MS);
                H.postDelayed(new Runnable() {
                    @Override public void run() {
                        if (gotField || prev == null) return;
                        Files.log("הכתבה לשדה (root): אין שדה כתיבה בפוקוס - פותח את העוזר");
                        restore();
                        openAssistant(app);
                    }
                }, PROBE_MS);
            }
        }, "type-ime").start();
    }

    private static final long WATCHDOG_MS = 90000;
    private static volatile int session;
    private static Context appCtx;

    private static android.content.SharedPreferences store(Context c) {
        return c.getSharedPreferences("type_ime", Context.MODE_PRIVATE);
    }

    private static String savedPrev(Context c) { return store(c).getString("prev", ""); }

    private static void savePrev(Context c, String p) {
        appCtx = c.getApplicationContext();
        store(c).edit().putString("prev", p).commit();
    }

    /**
     * בפתיחת העוזר: אם הכתבה קודמת נקטעה (התהליך נסגר) והמקלדת נשארה שלנו - מחזירים את הקודמת.
     * רץ רק כשנשמרה מקלדת קודמת, כדי לא להריץ su בכל פתיחה.
     */
    static void repairIfStuck(final Context c) {
        if (prev != null || savedPrev(c).length() == 0) return;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                String saved = savedPrev(app);
                if (prev != null || saved.length() == 0) return;
                String cur = firstLine(Link.su("settings get secure default_input_method"));
                if (cur.equals(ID)) {
                    Files.log("הכתבה לשדה: המקלדת נשארה מוחלפת מהכתבה קודמת - מחזיר");
                    Link.su("ime set " + saved + " ; ime disable " + ID);
                }
                if (prev == null) savePrev(app, "");
            }
        }, "type-ime-repair").start();
    }

    private static String firstLine(String s) {
        if (s == null) return "";
        int n = s.indexOf('\n');
        return (n < 0 ? s : s.substring(0, n)).trim();
    }

    /** מחזיר את המקלדת הקודמת (ברקע). */
    private static void restore() {
        final String p = prev;
        if (p != null) restoredAt = android.os.SystemClock.uptimeMillis();
        prev = null;
        if (p == null) return;
        new Thread(new Runnable() {
            // גם מבטלים את ההפעלה, כדי שלא תישאר "מקלדת" נוספת ברשימה ובהתראה של בחירת המקלדת
            @Override public void run() {
                Link.su("ime set " + p + " ; ime disable " + ID);
                Context c = appCtx;
                if (c != null && prev == null) savePrev(c, "");
            }
        }, "type-ime-restore").start();
    }

    private static void openAssistant(Context c) {
        Intent i = new Intent(c, MainActivity.class);
        i.setAction(Widget.ACTION_LISTEN);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        try {
            c.startActivity(i);
        } catch (Throwable t) {
            Files.log("קיצור מקש (root): " + t);
        }
    }

    // ---------- שיטת הקלט ----------

    @Override public void onCreate() {
        super.onCreate();
        instance = this;
        core = Core.get(this);
    }

    @Override public View onCreateInputView() {
        ui = new Ui(this);
        LinearLayout box = ui.column();
        box.setBackgroundDrawable(ui.shape(ui.surface, 0));
        box.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
        box.addView(ui.text("הכתבה לשדה", 16, ui.primary, true));
        text = ui.text("", 18, ui.onSurface, false);
        text.setMinHeight(ui.dp(48));
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        box.addView(text);
        hint = ui.text("", 13, ui.onSurfaceVariant, false);
        box.addView(hint);
        return box;
    }

    @Override public boolean onEvaluateFullscreenMode() { return false; }

    /** החלונית מוצגת רק באמצע הכתבה - אף פעם לא "לבד" (18.12.2026: "מה זו החלונית שקופצת לי?"). */
    @Override public boolean onEvaluateInputViewShown() { return prev != null && gotField && !done; }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        if (prev == null) {
            if (android.os.SystemClock.uptimeMillis() - restoredAt > 5000) leaveManualChoice();
            return;
        }
        if (gotField || info == null) return;
        if ((info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_NULL) return;
        gotField = true;
        done = false;
        String key = RootKeys.label(Prefs.rootKey(this));
        android.view.inputmethod.InputConnection ic = getCurrentInputConnection();
        // הספרה של המקש שהוחזק כבר נכתבה בשדה
        if (ic != null && key.matches("\\d") && key.contentEquals(String.valueOf(ic.getTextBeforeCursor(1, 0)))) ic.deleteSurroundingText(1, 0);
        H.post(new Runnable() {
            @Override public void run() {
                showWindow(true);
                listen();
            }
        });
    }

    /**
     * נבחרה ידנית כמקלדת (בהגדרות שפה וקלט): אין בה מקשים, ואז אי אפשר להקליד בכלל - רק ספרות
     * (17.12.2026). חוזרים מיד למקלדת הקודמת; אם אין כזו - פותחים את בחירת המקלדת.
     */
    private boolean leaving;

    private void leaveManualChoice() {
        if (leaving) return;
        leaving = true;
        Files.log("הכתבה לשדה: נבחרה ידנית כמקלדת - חוזר למקלדת הקודמת");
        H.post(new Runnable() {
            @Override public void run() {
                android.view.inputmethod.InputMethodManager imm =
                        (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                boolean ok = false;
                try {
                    android.os.IBinder token = getWindow().getWindow().getAttributes().token;
                    ok = token != null && imm.switchToLastInputMethod(token);
                } catch (Throwable t) {
                    Files.log("הכתבה לשדה: חזרה למקלדת נכשלה: " + t);
                }
                if (!ok) {
                    android.widget.Toast.makeText(TypeIme.this,
                            "זו לא מקלדת: ההכתבה מופעלת מלחיצה ארוכה על המקש. בחר מקלדת אחרת.",
                            android.widget.Toast.LENGTH_LONG).show();
                    try {
                        imm.showInputMethodPicker();
                    } catch (Throwable ignored) {
                    }
                }
                leaving = false;
            }
        });
    }

    private void listen() {
        if (text == null) setInputView(onCreateInputView());
        core.attach(this);
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            text.setText("צריך הרשאת מיקרופון: פתח את העוזר פעם אחת ואשר אותה.");
            H.postDelayed(new Runnable() {
                @Override public void run() { finishDictation(); }
            }, 2500);
            return;
        }
        core.boot();
        // ההקשבה מתחילה מיד, גם אם המודל עוד נטען (הוא נטען בזמן שמדברים)
        core.whenCanListen(new Runnable() {
            @Override public void run() { start(); }
        });
    }

    private void start() {
        if (done || prev == null) return;
        Recognizer rec = core.recognizer;
        if (rec.isRecording() || rec.isBusy()) {
            // העוזר כבר מקשיב/מעבד: לא נשארים תקועים עם חלונית ומקלדת מוחלפת
            if (text != null) text.setText("העוזר כבר מקשיב. נסה שוב בעוד רגע.");
            H.postDelayed(new Runnable() {
                @Override public void run() { if (!done) finishDictation(); }
            }, 1500);
            return;
        }
        core.speaker.stop();
        rec.setPause(Prefs.dictPause(this));
        rec.start(Prefs.beep(this));
        listening = true;
    }

    @Override public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (prev == null || done) return super.onKeyDown(keyCode, e);
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
                cancel();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_CALL:
                if (core.recognizer.isRecording()) core.recognizer.stop(); // הטקסט הסופי יגיע ב-onFinal
                else if (!core.recognizer.isBusy()) start();
                return true;
        }
        return super.onKeyDown(keyCode, e);
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent e) {
        if (prev != null && !done && (keyCode == KeyEvent.KEYCODE_BACK || keyCode == KeyEvent.KEYCODE_STAR
                || keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_ENTER)) return true;
        return super.onKeyUp(keyCode, e);
    }

    private void cancel() {
        done = true;
        if (core.recognizer.isRecording()) core.recognizer.stop();
        finishDictation();
    }

    private void finishDictation() {
        done = true;
        listening = false;
        core.detach(this);
        try {
            requestHideSelf(0);
        } catch (Throwable ignored) {
        }
        restore();
    }

    @Override public void onDestroy() {
        if (instance == this) instance = null;
        core.detach(this);
        if (prev != null) restore();
        super.onDestroy();
    }

    // ----- Core.Screen -----

    @Override public void onStatus(String s) {
        if (text != null && !core.recognizer.isLoaded() && !core.recognizer.isRecording() && s != null && s.length() > 0) text.setText(s);
    }

    @Override public void onRecognizerState(Recognizer.State s) {
        if (hint == null) return;
        if (s == Recognizer.State.STARTING) {
            text.setText(core.recognizer.startingText());
        } else if (s == Recognizer.State.LISTENING) {
            text.setText(core.recognizer.isLoaded() ? "" : "שומע אותך, מכין את ההכתבה...");
            hint.setText("מקשיב... · אישור / ✱ = סיום · חזור = ביטול");
        } else if (s == Recognizer.State.PROCESSING) {
            hint.setText("מעבד...");
        }
    }

    @Override public void onLevel(float level) { }

    @Override public void onPartial(String t) {
        if (text != null) text.setText(t);
    }

    @Override public void onFinal(String t) {
        if (done) return;
        t = t == null ? "" : t.trim();
        if (t.length() > 0) {
            InputConnection ic = getCurrentInputConnection();
            boolean ok = false;
            if (ic != null) {
                CharSequence before = ic.getTextBeforeCursor(1, 0);
                String ins = before != null && before.length() > 0 && !Character.isWhitespace(before.charAt(0)) ? " " + t : t;
                ok = ic.commitText(ins, 1);
            }
            Files.log("הכתבה לשדה (root): \"" + t + "\"" + (ok ? "" : " - השדה לא קיבל"));
            if (!ok) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(android.content.ClipData.newPlainText("הכתבה", t));
                android.widget.Toast.makeText(this, "הטקסט הועתק. אפשר להדביק אותו בשדה.", android.widget.Toast.LENGTH_LONG).show();
            }
        }
        finishDictation();
    }

    @Override public void onError(String message) {
        if (text != null) text.setText(message);
        H.postDelayed(new Runnable() {
            @Override public void run() { if (!done) finishDictation(); }
        }, 2500);
    }

    @Override public void onSpeechDone() { }

    @Override public void onReply(Assistant.Reply r) { }
}
