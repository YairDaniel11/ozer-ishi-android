package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.service.voice.VoiceInteractionService;
import android.service.voice.VoiceInteractionSession;
import android.service.voice.VoiceInteractionSessionService;

/**
 * "אפליקציית עוזר דיגיטלי ברירת מחדל" (אנדרואיד 7+): רק אפליקציה עם VoiceInteractionService
 * מופיעה ברשימה של המערכת. לחיצה ארוכה על הבית / תנועת העוזר / לחצן האוזנייה
 * פותחים סשן, והסשן רק פותח את המסך הראשי במצב הקשבה (כמו לחצן המיקרופון בווידג'ט).
 * כל המחלקות כאן נטענות רק מהמערכת, באנדרואיד 5+ - אין להן שימוש בקוד שרץ באנדרואיד 4.4.
 */
public class AssistService extends VoiceInteractionService {

    /** השירות פעיל (העוזר הוא עוזר ברירת המחדל במכשיר). */
    private static volatile AssistService running;

    @Override public void onReady() {
        super.onReady();
        running = this;
    }

    @Override public void onShutdown() {
        running = null;
        super.onShutdown();
    }

    /** פותח סשן של העוזר (מילת ההפעלה): מותר מהרקע רק לעוזר ברירת המחדל. false = לא פעיל. */
    static boolean showSession() {
        AssistService s = running;
        if (s == null || Build.VERSION.SDK_INT < 23) return false;
        try {
            Bundle b = new Bundle();
            b.putBoolean(WakeWord.EXTRA_WAKE, true);
            s.showSession(b, 0);
            return true;
        } catch (Throwable t) {
            Files.log("פתיחת סשן העוזר: " + t);
            return false;
        }
    }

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
            if (args != null && args.getBoolean(WakeWord.EXTRA_WAKE)) i.putExtra(WakeWord.EXTRA_WAKE, true);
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
}
