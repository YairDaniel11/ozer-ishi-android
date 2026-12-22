package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.service.voice.VoiceInteractionService;
import android.service.voice.VoiceInteractionSession;
import android.service.voice.VoiceInteractionSessionService;
import android.speech.RecognitionService;
import android.speech.SpeechRecognizer;

/**
 * "אפליקציית עוזר דיגיטלי ברירת מחדל" (אנדרואיד 7+): רק אפליקציה עם VoiceInteractionService
 * מופיעה ברשימה של המערכת. לחיצה ארוכה על הבית / תנועת העוזר / לחצן האוזנייה
 * פותחים סשן, והסשן רק פותח את המסך הראשי במצב הקשבה (כמו לחצן המיקרופון בווידג'ט).
 * כל המחלקות כאן נטענות רק מהמערכת, באנדרואיד 5+ - אין להן שימוש בקוד שרץ באנדרואיד 4.4.
 */
public class AssistService extends VoiceInteractionService {

    /** יוצר סשן לכל הפעלה של העוזר. */
    public static class SessionService extends VoiceInteractionSessionService {
        @Override
        public VoiceInteractionSession onNewSession(Bundle args) {
            return new Session(this);
        }
    }

    /** סשן בלי ממשק משלו: פותח את המסך הראשי עם הקשבה, ונסגר מיד. */
    static class Session extends VoiceInteractionSession {
        Session(Context c) {
            super(c);
        }

        @Override
        public void onShow(Bundle args, int showFlags) {
            super.onShow(args, showFlags);
            Intent i = new Intent(getContext(), MainActivity.class);
            i.setAction(Widget.ACTION_LISTEN);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            try {
                getContext().startActivity(i);
            } catch (Throwable t) {
                // חסימת פתיחה מהרקע במכשירים מסוימים - דרך המסלול הרשמי של העוזר
                if (Build.VERSION.SDK_INT >= 23) {
                    try {
                        startAssistantActivity(i);
                    } catch (Throwable t2) {
                        Files.log("פתיחת העוזר מלחיצה ארוכה נכשלה: " + t2);
                    }
                }
            }
            hide();
        }
    }

    /**
     * שירות זיהוי דיבור לאפליקציות אחרות (למשל הכתבה מהמקלדת), עם אותו מודל של העוזר.
     * בקשה אחת בכל פעם: אם ההכתבה כבר בשימוש מוחזר "תפוס".
     */
    public static class Speech extends RecognitionService {
        /** הבקשה הנוכחית, או null כשאין. כל הקריאות בתהליכון הראשי. */
        private Request current;

        @Override
        protected void onStartListening(Intent recognizerIntent, Callback listener) {
            try {
                Core core = Core.get(this);
                if (current != null || core.recognizer.isBusy() || core.recognizer.isRecording()) {
                    listener.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
                    return;
                }
                // גרסה בלי מודל הכתבה
                if (ModelInstaller.packed(this) == null && !ModelInstaller.installed(this)) {
                    listener.error(SpeechRecognizer.ERROR_SERVER);
                    return;
                }
                current = new Request(core, listener);
                current.begin();
            } catch (Throwable t) {
                Files.log("הכתבה לאפליקציה אחרת נכשלה: " + t);
                current = null;
                try {
                    listener.error(SpeechRecognizer.ERROR_CLIENT);
                } catch (Throwable ignored) {
                }
            }
        }

        @Override
        protected void onStopListening(Callback listener) {
            if (current != null) current.stop();
        }

        @Override
        protected void onCancel(Callback listener) {
            if (current != null) current.cancel();
        }

        @Override
        public void onDestroy() {
            if (current != null) current.cancel();
            super.onDestroy();
        }

        /** מחובר ל-Core כמו "מסך" עד סוף ההקשבה, כדי שהתוצאה לא תגיע למסך הראשי. */
        private class Request implements Core.Screen {
            private final Core core;
            private Callback out;          // null אחרי ביטול או אחרי שנשלחה תשובה
            private boolean started;       // המיקרופון הופעל
            private boolean listened;      // הגענו למצב הקשבה

            Request(Core core, Callback out) {
                this.core = core;
                this.out = out;
            }

            void begin() {
                core.attach(this);
                core.boot();
                core.ensureLoaded();
                core.whenReady(new Runnable() {
                    @Override public void run() {
                        if (current != Request.this || out == null) return;
                        if (core.recognizer.isBusy() || core.recognizer.isRecording()) {
                            fail(SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
                            return;
                        }
                        core.speaker.stop();
                        core.recognizer.setPause(Prefs.PAUSES[Prefs.PAUSES.length - 1]);
                        started = true;
                        core.recognizer.start(Prefs.beep(Speech.this));
                    }
                });
            }

            void stop() {
                if (started) core.recognizer.stop();
                else fail(SpeechRecognizer.ERROR_NO_MATCH);
            }

            void cancel() {
                out = null;
                if (started) core.recognizer.stop(); // מתנתקים כשהזיהוי חוזר ל-IDLE
                else close();
            }

            private void close() {
                core.detach(this);
                if (current == this) current = null;
            }

            private void fail(int error) {
                Callback c = out;
                out = null;
                close();
                if (c == null) return;
                try {
                    c.error(error);
                } catch (Throwable ignored) {
                }
            }

            private Bundle bundle(String text) {
                java.util.ArrayList<String> list = new java.util.ArrayList<String>();
                list.add(text);
                Bundle b = new Bundle();
                b.putStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION, list);
                return b;
            }

            @Override public void onRecognizerState(Recognizer.State s) {
                if (!started) return;
                if (s == Recognizer.State.LISTENING) {
                    listened = true;
                    try {
                        if (out != null) out.readyForSpeech(new Bundle());
                    } catch (Throwable ignored) {
                    }
                } else if (s == Recognizer.State.IDLE) {
                    // אחרי ביטול, או שההקשבה נסגרה בלי תוצאה
                    if (out == null) close();
                    else if (listened) fail(SpeechRecognizer.ERROR_NO_MATCH);
                }
            }

            @Override public void onPartial(String t) {
                try {
                    if (started && out != null) out.partialResults(bundle(t));
                } catch (Throwable ignored) {
                }
            }

            @Override public void onFinal(String t) {
                t = t == null ? "" : t.trim();
                if (t.length() == 0) {
                    fail(SpeechRecognizer.ERROR_NO_MATCH);
                    return;
                }
                Callback c = out;
                out = null;
                close();
                if (c == null) return;
                try {
                    c.results(bundle(t));
                } catch (Throwable ignored) {
                }
            }

            @Override public void onError(String message) {
                fail(SpeechRecognizer.ERROR_AUDIO);
            }

            @Override public void onStatus(String status) { }

            @Override public void onSpeechDone() { }

            @Override public void onReply(Assistant.Reply r) { }
        }
    }
}
