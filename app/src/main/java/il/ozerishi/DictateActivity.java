package il.ozerishi;

import android.Manifest;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.RecognizerIntent;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * הכתבה לתוך שדה הכתיבה של אפליקציה אחרת: נפתח מקיצור המקש (Keys) כשהסמן עומד בשדה טקסט.
 * חלון קטן מקשיב, ובסוף הדיבור (או באישור / ✱) הטקסט נכנס לשדה במקום הסמן. חזור = ביטול.
 * אותו חלון משמש גם אפליקציות אחרות שמבקשות הכתבה (RecognizerIntent.ACTION_RECOGNIZE_SPEECH,
 * דרך VoiceInputActivity): אז הטקסט חוזר אליהן כתוצאה ולא מודבק.
 */
public class DictateActivity extends Activity implements Core.Screen {
    /** חלון ההכתבה פתוח (כפתור המיקרופון הצף לא מוצג בזמן הזה). */
    static volatile boolean open;

    private Core core;
    private Ui ui;
    private TextView text, hint;
    private boolean cancelled, delivered;
    /** כבר הגיע תמלול חלקי בהקשבה הנוכחית (ואז לא מוחקים אותו). */
    private boolean heard;
    /** נפתח בבקשת הכתבה מאפליקציה אחרת - מחזירים תוצאה במקום להדביק */
    private boolean forResult;
    /** efrul-port: design - המראה החדש: כרטיס צף (null = החלון הקודם). */
    private QuickCard quick;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        open = true;
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        forResult = RecognizerIntent.ACTION_RECOGNIZE_SPEECH.equals(getIntent().getAction());
        if (forResult) setResult(RESULT_CANCELED);
        core = Core.get(this);
        ui = new Ui(this);
        if (Look.on(this)) { // efrul-port: design
            quick = new QuickCard(this, ui, forResult ? "הכתבה" : "הכתבה לשדה", new Runnable() {
                @Override public void run() { primaryKey(); }
            }, new Runnable() {
                @Override public void run() { cancel(); }
            });
            text = quick.text;
            hint = quick.hint;
            setContentView(quick.root);
            quick.applyWindow(this);
        } else {
            LinearLayout box = ui.column();
            box.setBackgroundDrawable(ui.shape(ui.surface, 24));
            box.setPadding(ui.dp(20), ui.dp(16), ui.dp(20), ui.dp(16));
            box.addView(ui.text(forResult ? "הכתבה" : "הכתבה לשדה", 18, ui.primary, true));
            text = ui.text("", 20, ui.onSurface, false);
            text.setMinHeight(ui.dp(64));
            text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            box.addView(text);
            hint = ui.text("", 14, ui.onSurfaceVariant, false);
            box.addView(hint);
            setContentView(box);
            getWindow().setLayout(Math.min(getResources().getDisplayMetrics().widthPixels, ui.dp(420)),
                    android.view.ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        core.attach(this);
        core.boot();
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            text.setText("צריך הרשאת מיקרופון: פתח את העוזר פעם אחת ואשר אותה.");
            return;
        }
        // ההקשבה מתחילה מיד, גם אם המודל עוד נטען (הוא נטען בזמן שמדברים)
        core.whenCanListen(new Runnable() {
            @Override public void run() { start(); }
        });
    }

    private void start() {
        if (isFinishing() || cancelled) return;
        heard = false;
        Recognizer rec = core.recognizer;
        if (rec.isRecording() || rec.isBusy()) return;
        core.speaker.stop();
        // ההפסקה הארוכה: באמצע משפט עוצרים לחשוב, וזה לא אמור לחתוך
        rec.setPause(Prefs.dictPause(this));
        rec.start(Prefs.beep(this));
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (Keys.held(e)) return true;
        switch (keyCode) {
            case KeyEvent.KEYCODE_BACK:
                cancel();
                return true;
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
            case KeyEvent.KEYCODE_STAR:
            case KeyEvent.KEYCODE_CALL:
                primaryKey();
                return true;
        }
        return super.onKeyDown(keyCode, e);
    }

    /** אישור / ✱ (וגם הצ'יפ הראשי במראה החדש): בהקשבה - סיום, אחריה - להקשיב שוב. */
    private void primaryKey() {
        if (core.recognizer.isRecording()) core.recognizer.stop(); // הטקסט הסופי יגיע ב-onFinal
        else if (!core.recognizer.isBusy()) start();
    }

    private void cancel() {
        cancelled = true;
        if (core.recognizer.isRecording()) core.recognizer.stop();
        if (!forResult) Keys.dropTarget();
        finish();
    }

    @Override public void onWindowFocusChanged(boolean has) {
        super.onWindowFocusChanged(has);
        if (has && quick != null && getCurrentFocus() == null) quick.focus(this);
    }

    @Override
    protected void onDestroy() {
        if (!delivered && !cancelled) {
            cancelled = true;
            if (core.recognizer.isRecording()) core.recognizer.stop();
            if (!forResult) Keys.dropTarget();
        }
        core.detach(this);
        open = false;
        super.onDestroy();
    }

    // ----- Core.Screen -----

    @Override public void onStatus(String s) {
        if (!core.recognizer.isLoaded() && !core.recognizer.isRecording() && s != null && s.length() > 0) text.setText(s);
    }

    @Override public void onRecognizerState(Recognizer.State s) {
        boolean starting = s == Recognizer.State.STARTING;
        if (quick != null) quick.state(s == Recognizer.State.LISTENING || starting, s == Recognizer.State.PROCESSING, starting ? core.recognizer.startingText() : null); // efrul-port: design
        if (starting) {
            hint.setText("אישור / ✱ = סיום · חזור = ביטול");
        } else if (s == Recognizer.State.LISTENING) {
            if (!heard) text.setText(core.recognizer.isLoaded() ? "" : "שומע אותך, מכין את ההכתבה...");
            hint.setText("מקשיב... · אישור / ✱ = סיום · חזור = ביטול");
        } else if (s == Recognizer.State.PROCESSING) {
            hint.setText("מעבד...");
        } else {
            hint.setText("אישור / ✱ = להקשיב שוב · חזור = סגירה");
        }
    }

    @Override public void onLevel(float level) {
        if (quick != null) quick.level(level); // efrul-port: design
    }

    @Override public void onPartial(String t) {
        heard = t.length() > 0;
        text.setText(t);
    }

    @Override public void onFinal(String t) {
        if (cancelled) return;
        t = t.trim();
        if (t.length() == 0) {
            text.setText("לא נשמע דיבור.");
            return;
        }
        delivered = true;
        if (forResult) {
            Files.log("הכתבה לאפליקציה אחרת: \"" + t + "\"");
            java.util.ArrayList<String> list = new java.util.ArrayList<String>();
            list.add(t);
            Intent data = new Intent();
            data.putStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS, list);
            if (Build.VERSION.SDK_INT >= 14) data.putExtra(RecognizerIntent.EXTRA_CONFIDENCE_SCORES, new float[]{1f});
            setResult(RESULT_OK, data);
        } else {
            Files.log("הכתבה לשדה: \"" + t + "\"");
            Keys.insert(t);
        }
        finish();
    }

    @Override public void onError(String message) {
        text.setText(message);
    }

    @Override public void onSpeechDone() { }

    @Override public void onReply(Assistant.Reply r) { }
}
