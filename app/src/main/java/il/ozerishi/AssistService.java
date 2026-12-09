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
     * שירות זיהוי דיבור - חובה בהגדרת העוזר של המערכת, אבל לא בשימוש שלנו.
     * לא מחברים אליו את מודל ההכתבה: המודל משותף עם המסך הראשי (Core) ואינו מתאים
     * לבקשות במקביל מאפליקציות אחרות. לכן מחזירים "תפוס" בצורה מסודרת, בלי לקרוס.
     */
    public static class Speech extends RecognitionService {
        @Override
        protected void onStartListening(Intent recognizerIntent, Callback listener) {
            try {
                listener.error(SpeechRecognizer.ERROR_RECOGNIZER_BUSY);
            } catch (Throwable ignored) {
            }
        }

        @Override
        protected void onCancel(Callback listener) {
        }

        @Override
        protected void onStopListening(Callback listener) {
        }
    }
}
