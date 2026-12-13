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
                if (cur.length() == 0 || cur.equals("null") || cur.equals(ID)) {
                    openAssistant(app);
                    return;
                }
                prev = cur;
                gotField = false;
                Link.su("ime enable " + ID + " ; ime set " + ID);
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

    private static String firstLine(String s) {
        if (s == null) return "";
        int n = s.indexOf('\n');
        return (n < 0 ? s : s.substring(0, n)).trim();
    }

    /** מחזיר את המקלדת הקודמת (ברקע). */
    private static void restore() {
        final String p = prev;
        prev = null;
        if (p == null) return;
        new Thread(new Runnable() {
            @Override public void run() { Link.su("ime set " + p); }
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

    @Override public boolean onEvaluateInputViewShown() { return true; }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        if (prev == null || gotField || info == null) return;
        if ((info.inputType & InputType.TYPE_MASK_CLASS) == InputType.TYPE_NULL) return;
        gotField = true;
        done = false;
        H.post(new Runnable() {
            @Override public void run() {
                showWindow(true);
                listen();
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
        if (rec.isRecording() || rec.isBusy()) return;
        core.speaker.stop();
        rec.setPause(Prefs.PAUSES[Prefs.PAUSES.length - 1]);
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
        if (s == Recognizer.State.LISTENING) {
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
