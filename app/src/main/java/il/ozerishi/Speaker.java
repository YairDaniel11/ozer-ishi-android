package il.ozerishi;

import android.content.Context;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.speech.tts.TextToSpeech;
import android.speech.tts.UtteranceProgressListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;

/**
 * הקראה דרך מנוע ההקראה של המערכת ("אהרון" כשהוא מוגדר כברירת מחדל).
 * הטקסט מחולק למשפטים כדי שעצירה תהיה מיידית; מיקוד שמע מנמיך מוזיקה בזמן הדיבור.
 */
final class Speaker {
    interface Listener {
        /** נקרא בתהליכון הראשי כשההקראה הסתיימה או נעצרה. */
        void onSpeechDone();
    }

    private final Context ctx;
    private final AudioManager audio;
    private final android.os.Handler main = new android.os.Handler(android.os.Looper.getMainLooper());
    private TextToSpeech tts;
    private volatile boolean ready;
    /** המנוע לא נטען - אין מה להקריא (למשל אין מנוע הקראה במכשיר). */
    private volatile boolean failed;
    private volatile boolean speaking;
    /** המנוע נטען אבל אמר שאין לו עברית (או שחסרים לו נתוני העברית). */
    private volatile boolean noHebrew;
    private String pending;
    private int gen;
    private Listener listener;
    private float rate = 1f;

    private final AudioManager.OnAudioFocusChangeListener focus = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) {
            if (change == AudioManager.AUDIOFOCUS_LOSS) stop();
        }
    };

    Speaker(Context c) {
        ctx = c.getApplicationContext();
        audio = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        create();
    }

    /** המנוע שהיה ברירת המחדל כשנטען (לזיהוי החלפה בהגדרות המערכת). */
    private volatile String engine;

    private void create() {
        final TextToSpeech[] made = new TextToSpeech[1];
        made[0] = new TextToSpeech(ctx, new TextToSpeech.OnInitListener() {
            @Override public void onInit(int status) {
                if (made[0] != null && made[0] != tts) return; // מנוע ישן שהוחלף בינתיים
                onReady(status);
            }
        });
        tts = made[0];
    }

    /**
     * המשתמש החליף מנוע הקראה בהגדרות המערכת: טוען מחדש את המנוע, בלי לסגור את האפליקציה
     * (קודם ההחלפה נקלטה רק אחרי סגירה ופתיחה). נקרא בחזרה לעוזר (onResume).
     */
    void checkEngine() {
        if (speaking || (!ready && !failed)) return;
        String now;
        try {
            now = android.provider.Settings.Secure.getString(ctx.getContentResolver(), "tts_default_synth");
        } catch (Throwable t) {
            return;
        }
        if (now == null || now.length() == 0 || now.equals(engine)) return;
        Files.log("מנוע ההקראה הוחלף ל-" + now + " - טוען מחדש");
        TextToSpeech old = tts;
        ready = false;
        failed = false;
        noHebrew = false;
        engine = now;
        create();
        try {
            old.shutdown();
        } catch (Throwable ignored) {
        }
    }

    void setListener(Listener l) { listener = l; }

    void setRate(float r) {
        rate = r;
        if (ready) tts.setSpeechRate(r);
    }

    boolean isSpeaking() { return speaking; }

    private void onReady(int status) {
        if (status != TextToSpeech.SUCCESS) {
            Files.log("מנוע ההקראה לא נטען (קוד " + status + ")");
            failed = true;
            main.post(new Runnable() {
                @Override public void run() { pending = null; }
            });
            return;
        }
        int lang = tts.setLanguage(new Locale("he", "IL"));
        noHebrew = lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED;
        engine = tts.getDefaultEngine();
        Files.log("מנוע הקראה: " + engine + ", עברית: " + langName(lang));
        tts.setSpeechRate(rate);
        tts.setOnUtteranceProgressListener(new UtteranceProgressListener() {
            @Override public void onStart(String id) { }
            @Override public void onDone(String id) { finished(id); }
            @Override public void onError(String id) { finished(id); }
        });
        ready = true;
        main.post(new Runnable() {
            @Override public void run() {
                if (pending != null) {
                    String p = pending;
                    pending = null;
                    speak(p);
                }
            }
        });
    }

    private static String langName(int r) {
        switch (r) {
            case TextToSpeech.LANG_MISSING_DATA: return "חסרים נתונים";
            case TextToSpeech.LANG_NOT_SUPPORTED: return "לא נתמכת";
            default: return "נתמכת";
        }
    }

    /** true אם אין מנוע הקראה, או שהמנוע שבמכשיר בלי עברית - אז כדאי להסביר מה להתקין. */
    boolean hebrewMissing() { return failed || noHebrew; }

    /** הסבר מה להתקין כדי שתהיה הקראה בעברית. noEngine - אין מנוע בכלל (אחרת: יש מנוע בלי עברית). */
    static String installHelp(boolean noEngine) {
        return (noEngine ? "אין בטלפון מנוע הקראה, ולכן העוזר לא יכול לדבר."
                : "מנוע ההקראה שבטלפון לא תומך בעברית, ולכן העוזר לא יכול לדבר.")
                + "\n\nבאנדרואיד 4.4 (כמו Qin): מתקינים את \"אהרן TTS\", ואז בהגדרות > שפה וקלט > פלט טקסט לדיבור בוחרים בו כמנוע המועדף. "
                + "בפעם הראשונה הוא יכול לקחת כמה שניות עד שהוא נטען."
                + "\n\nבאנדרואיד חדש אפשר גם את מנוע ההקראה של גוגל, עם הקול העברי שמורידים בהגדרות המנוע."
                + "\n\nעד אז התשובות מוצגות על המסך.";
    }

    /** false אם אין מנוע הקראה פעיל במכשיר. */
    boolean available() { return !failed; }

    /**
     * מקריא את הטקסט (מחליף הקראה קודמת). נקרא מהתהליכון הראשי.
     * מחזיר true אם ההקראה התחילה או ממתינה לטעינת המנוע.
     */
    boolean speak(String text) {
        if (text == null || text.trim().length() == 0 || failed) return false;
        if (!ready) {
            pending = text;
            return true;
        }
        tts.stop();
        final int my = ++gen;
        List<String> parts = sentences(unbracket(text));
        speaking = true;
        audio.requestAudioFocus(focus, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK);
        for (int i = 0; i < parts.size(); i++) {
            String id = my + ":" + (i == parts.size() - 1 ? "last" : String.valueOf(i));
            say(parts.get(i), id);
        }
        return true;
    }

    @SuppressWarnings("deprecation")
    private void say(String s, String id) {
        if (Build.VERSION.SDK_INT >= 21) {
            Bundle b = new Bundle();
            tts.speak(s, TextToSpeech.QUEUE_ADD, b, id);
        } else {
            HashMap<String, String> p = new HashMap<>();
            p.put(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, id);
            tts.speak(s, TextToSpeech.QUEUE_ADD, p);
        }
    }

    private void finished(final String id) {
        main.post(new Runnable() {
            @Override public void run() {
                if (!id.equals(gen + ":last")) return;
                done();
            }
        });
    }

    private void done() {
        if (!speaking) return;
        speaking = false;
        audio.abandonAudioFocus(focus);
        if (listener != null) listener.onSpeechDone();
    }

    /** עוצר מיד. נקרא מהתהליכון הראשי. */
    void stop() {
        pending = null;
        gen++;
        if (ready) tts.stop();
        done();
    }

    void shutdown() {
        stop();
        tts.shutdown();
    }

    /** חלוקה למשפטים: נקודה/שאלה/קריאה/שורה חדשה; משפט ארוך מאוד מחולק בפסיקים. */
    /** יש מנועים שמדלגים על מה שבתוך סוגריים: הופכים אותם להפסקה קצרה (פסיק), כדי שגם הם יוקראו. */
    static String unbracket(String text) {
        return text.replaceAll("\\s*[(\\[]\\s*", ", ").replaceAll("\\s*[)\\]]\\s*([.,;:!?])", "$1").replaceAll("\\s*[)\\]]\\s*", ", ")
                .replaceAll("^,\\s*", "").replaceAll(",\\s*,", ",").trim();
    }

    static List<String> sentences(String text) {
        List<String> out = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n') {
                flush(out, cur);
                continue;
            }
            cur.append(c);
            boolean end = c == '.' || c == '?' || c == '!' || c == ':' || c == ';';
            if (end && (i + 1 >= text.length() || Character.isWhitespace(text.charAt(i + 1)))) flush(out, cur);
            else if (c == ',' && cur.length() > 180) flush(out, cur);
        }
        flush(out, cur);
        return out;
    }

    private static void flush(List<String> out, StringBuilder cur) {
        String s = cur.toString().trim();
        if (s.length() > 0) out.add(s);
        cur.setLength(0);
    }
}
