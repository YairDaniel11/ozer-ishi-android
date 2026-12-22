package il.ozerishi;

import android.Manifest;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.RemoteException;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

import java.util.ArrayList;

/**
 * שירות זיהוי דיבור רגיל של אנדרואיד (RecognitionService) על מודל ההכתבה של העוזר, בלי חלון ובלי root.
 * מקלדת (למשל QinBoard T9, בלחיצה ארוכה על 0) או כל אפליקציה אחרת מקבלות את הטקסט דרך SpeechRecognizer
 * ומכניסות אותו לשדה בעצמן. זה גם שירות הזיהוי של "העוזר הדיגיטלי" באנדרואיד 5+.
 *
 * המודל משותף עם המסך הראשי (Core), ולכן בקשה אחת בכל פעם: אם העוזר באמצע הקשבה - "תפוס".
 * בזמן הבקשה השירות מחובר ל-Core כמסך זמני, וכשהיא נגמרת המסך הקודם חוזר (כמו חלון "הכתבה לשדה").
 */
public class SpeechService extends RecognitionService implements Core.Screen {
    /** ביטול באמצע: מחכים שהתמלול שכבר בדרך ייבלע כאן, ולא יגיע למסך הראשי כבקשה. */
    private static final long DISCARD_MS = 15000;

    private final Handler h = new Handler(Looper.getMainLooper());
    private Core core;
    /** הבקשה הנוכחית; null = אין. */
    private Callback cb;
    private boolean attached, began, discard;
    /** ההקשבה הופעלה בבקשה הנוכחית. */
    private boolean launched;

    private final Runnable detachLater = new Runnable() {
        @Override public void run() { end(); }
    };

    @Override public void onCreate() {
        super.onCreate();
        core = Core.get(this);
    }

    @Override protected void onStartListening(Intent intent, Callback listener) {
        Recognizer rec = core.recognizer;
        if (cb != null || attached || rec.isRecording() || rec.isBusy()) {
            error(listener, SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            Files.log("הכתבה לאפליקציה אחרת: אין הרשאת מיקרופון לעוזר");
            error(listener, SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS);
            return;
        }
        if (ModelImport.missing(this)) { // efrul-port: lite - בלי מודל ההכתבה: שגיאה מיד, לא להשאיר את האפליקציה השנייה מחכה
            Files.log("הכתבה לאפליקציה אחרת: מודל ההכתבה לא מותקן (גרסה קלה)");
            error(listener, SpeechRecognizer.ERROR_SERVER);
            return;
        }
        cb = listener;
        began = false;
        discard = false;
        attached = true;
        core.attach(this);
        core.boot();
        Files.log("הכתבה לאפליקציה אחרת (שירות זיהוי דיבור): מתחיל");
        // ההקשבה מתחילה מיד, גם אם המודל עוד נטען (הוא נטען בזמן שמדברים)
        core.whenCanListen(new Runnable() {
            @Override public void run() { start(); }
        });
    }

    private void start() {
        Callback c = cb;
        if (c == null || discard) return;
        Recognizer rec = core.recognizer;
        if (rec.isRecording() || rec.isBusy()) {
            fail(SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
            return;
        }
        core.speaker.stop();
        // ההפסקה הארוכה: באמצע משפט עוצרים לחשוב, וזה לא אמור לחתוך (כמו בחלון ההכתבה)
        rec.setPause(Prefs.PAUSES[Prefs.PAUSES.length - 1]);
        rec.start(Prefs.beep(this));
        launched = true;
        try {
            c.readyForSpeech(new Bundle());
        } catch (RemoteException ignored) {
        }
    }

    @Override protected void onStopListening(Callback listener) {
        if (cb == null || discard) return;
        // הטקסט הסופי יגיע ב-onFinal
        if (core.recognizer.isRecording()) core.recognizer.stop();
        else if (!core.recognizer.isBusy()) fail(SpeechRecognizer.ERROR_NO_MATCH); // המודל עוד לא מוכן - לא להתחיל להקשיב אחרי שביקשו לעצור
    }

    @Override protected void onCancel(Callback listener) {
        cb = null;
        if (!attached) return;
        Recognizer rec = core.recognizer;
        if (rec.isRecording() || rec.isBusy()) {
            discard = true;
            if (rec.isRecording()) rec.stop();
            h.postDelayed(detachLater, DISCARD_MS);
        } else {
            end();
        }
    }

    @Override public void onDestroy() {
        cb = null;
        if (attached) end();
        super.onDestroy();
    }

    /** מחזיר את המסך הקודם. */
    private void end() {
        h.removeCallbacks(detachLater);
        cb = null;
        discard = false;
        launched = false;
        if (attached) {
            attached = false;
            core.detach(this);
        }
    }

    private void fail(int code) {
        Callback c = cb;
        end();
        if (c != null) error(c, code);
    }

    private static void error(Callback c, int code) {
        try {
            c.error(code);
        } catch (RemoteException ignored) {
        }
    }

    private static Bundle results(String t) {
        ArrayList<String> list = new ArrayList<String>();
        list.add(t);
        Bundle b = new Bundle();
        b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, list);
        if (Build.VERSION.SDK_INT >= 14) b.putFloatArray(SpeechRecognizer.CONFIDENCE_SCORES, new float[]{1f});
        return b;
    }

    // ----- Core.Screen -----

    @Override public void onStatus(String s) { }

    @Override public void onRecognizerState(Recognizer.State s) {
        // ההקשבה נסגרה בלי תוצאה ובלי שגיאה (נעצרה לפני שהמיקרופון נפתח): בלי זה כל הכתבה אחריה מקבלת "תפוס"
        if (s == Recognizer.State.IDLE && launched && !core.recognizer.isRecording() && !core.recognizer.isBusy()) {
            if (discard) end();
            else fail(SpeechRecognizer.ERROR_NO_MATCH);
            return;
        }
        Callback c = cb;
        if (c == null || discard) return;
        try {
            if (s == Recognizer.State.LISTENING && !began) {
                began = true;
                c.beginningOfSpeech();
            } else if (s == Recognizer.State.PROCESSING) {
                c.endOfSpeech();
            }
        } catch (RemoteException ignored) {
        }
    }

    @Override public void onLevel(float level) {
        Callback c = cb;
        if (c == null || discard) return;
        try {
            // 0..1 -> בערך הטווח שמקלדות מצפות לו (dB, -2..10)
            c.rmsChanged(-2f + 12f * level);
        } catch (RemoteException ignored) {
        }
    }

    @Override public void onPartial(String t) {
        Callback c = cb;
        if (c == null || discard || t == null) return;
        try {
            c.partialResults(results(t));
        } catch (RemoteException ignored) {
        }
    }

    @Override public void onFinal(String t) {
        Callback c = cb;
        boolean drop = discard || c == null;
        end();
        if (drop) {
            Files.log("הכתבה לאפליקציה אחרת: בוטלה");
            return;
        }
        t = t == null ? "" : t.trim();
        if (t.length() == 0) {
            error(c, SpeechRecognizer.ERROR_NO_MATCH);
            return;
        }
        Files.log("הכתבה לאפליקציה אחרת: \"" + t + "\"");
        try {
            c.results(results(t));
        } catch (RemoteException ignored) {
        }
    }

    @Override public void onError(String message) {
        if (discard || cb == null) {
            end();
            return;
        }
        fail(core.recognizer.hasModel() ? SpeechRecognizer.ERROR_CLIENT : SpeechRecognizer.ERROR_SERVER);
    }

    @Override public void onSpeechDone() { }

    @Override public void onReply(Assistant.Reply r) { }
}
