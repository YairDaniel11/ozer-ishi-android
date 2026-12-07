package il.ozerishi;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * הליבה ברמת האפליקציה: מודל ההכתבה, ההקראה, ה"מוח" וההיסטוריה.
 * נשארת בחיים כשהמסך נבנה מחדש (החלפת ערכת צבע, סיבוב), כדי לא לטעון שוב את המודל (כ-30 שניות ב-Qin).
 * קריאות חזרה מועברות לתהליכון הראשי ולמסך המחובר כרגע.
 */
final class Core implements Recognizer.Listener, Speaker.Listener {

    /** מה שהמסך צריך לדעת. כל הקריאות בתהליכון הראשי. */
    interface Screen {
        void onStatus(String status);
        void onRecognizerState(Recognizer.State s);
        void onPartial(String text);
        void onFinal(String text);
        void onError(String message);
        void onSpeechDone();
        void onReply(Assistant.Reply r);
    }

    /** פריט בהיסטוריה: בקשה של המשתמש או תשובה. */
    static final class Entry {
        final String user;
        final Assistant.Reply reply;

        Entry(String u, Assistant.Reply r) {
            user = u;
            reply = r;
        }
    }

    private static Core instance;

    static synchronized Core get(Context c) {
        if (instance == null) instance = new Core(c.getApplicationContext());
        return instance;
    }

    final Context app;
    final Assistant assistant;
    final Recognizer recognizer;
    final Speaker speaker;
    private final ExecutorService brain = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    final List<Entry> history = new ArrayList<>();
    private Screen view;
    private String status = "";
    private Recognizer.State state = Recognizer.State.IDLE;
    private boolean booted;
    private final List<Runnable> onReady = new ArrayList<>();

    private Core(Context c) {
        app = c;
        assistant = new Assistant(c);
        recognizer = new Recognizer(this);
        speaker = new Speaker(c);
        speaker.setListener(this);
        speaker.setRate(Prefs.RATES[Prefs.rate(c)]);
    }

    void attach(Screen v) {
        view = v;
        v.onStatus(status);
        v.onRecognizerState(state);
    }

    void detach(Screen v) {
        if (view == v) view = null;
    }

    String status() { return status; }

    /** חילוץ המודל (בפעם הראשונה) וטעינתו ברקע. */
    void boot() {
        if (booted) return;
        booted = true;
        brain.execute(new Runnable() {
            @Override public void run() {
                try {
                    if (!ModelInstaller.installed(app)) {
                        setStatus("מכין את מודל ההכתבה (פעם ראשונה בלבד)...");
                        long t0 = System.currentTimeMillis();
                        ModelInstaller.install(app, new ModelInstaller.Progress() {
                            int last = -1;
                            @Override public void onProgress(int pct) {
                                if (pct / 5 != last) {
                                    last = pct / 5;
                                    setStatus("מכין את מודל ההכתבה... " + pct + "%");
                                }
                            }
                        });
                        Files.log("המודל חולץ ב-" + (System.currentTimeMillis() - t0) + "ms");
                    }
                    File dir = ModelInstaller.dir(app);
                    recognizer.load(dir);
                } catch (Throwable t) {
                    Files.log("חילוץ המודל נכשל: " + t);
                    setStatus("ההכתבה לא זמינה: " + t.getMessage());
                }
            }
        });
    }

    /** פעולה שתרוץ כשמודל ההכתבה מוכן (או מיד אם כבר מוכן). */
    void whenReady(Runnable r) {
        if (recognizer.isLoaded()) r.run();
        else onReady.add(r);
    }

    private void setStatus(final String s) {
        main.post(new Runnable() {
            @Override public void run() {
                status = s;
                if (view != null) view.onStatus(s);
            }
        });
    }

    // ---------- בקשות ----------

    void ask(final String text) {
        synchronized (history) {
            history.add(new Entry(text, null));
            trim();
        }
        Files.log("בקשה: " + text);
        brain.execute(new Runnable() {
            @Override public void run() {
                Assistant.Reply r;
                try {
                    r = assistant.handle(text);
                } catch (Throwable t) {
                    Files.log("שגיאה בטיפול בבקשה: " + android.util.Log.getStackTraceString(t));
                    r = new Assistant.Reply("משהו השתבש בטיפול בבקשה.");
                    r.error = true;
                }
                deliver(r);
            }
        });
    }

    void confirm() {
        brain.execute(new Runnable() {
            @Override public void run() { deliver(assistant.confirm()); }
        });
    }

    /** תשובה שלא נוצרה מבקשה (תזכורת שהגיעה, שגיאה). */
    void deliver(final Assistant.Reply r) {
        Files.log("תשובה: " + (r.title != null ? r.title + " | " : "") + r.text.replace('\n', ' '));
        main.post(new Runnable() {
            @Override public void run() {
                synchronized (history) {
                    history.add(new Entry(null, r));
                    trim();
                }
                if (view != null) view.onReply(r);
            }
        });
    }

    private void trim() {
        while (history.size() > 40) history.remove(0);
    }

    void clearHistory() {
        synchronized (history) {
            history.clear();
        }
    }

    // ---------- Recognizer.Listener (תהליכון רקע) ----------

    @Override public void onState(final Recognizer.State s) {
        main.post(new Runnable() {
            @Override public void run() {
                state = s;
                if (s == Recognizer.State.LOADING) {
                    status = "טוען את מודל ההכתבה...";
                    if (view != null) view.onStatus(status);
                } else if (s == Recognizer.State.READY) {
                    status = "";
                    if (view != null) view.onStatus(status);
                    List<Runnable> run = new ArrayList<>(onReady);
                    onReady.clear();
                    for (Runnable r : run) r.run();
                }
                if (view != null) view.onRecognizerState(s);
            }
        });
    }

    @Override public void onPartial(final String text) {
        main.post(new Runnable() {
            @Override public void run() { if (view != null) view.onPartial(text); }
        });
    }

    @Override public void onFinal(final String text) {
        Files.log("זוהה: \"" + text + "\"");
        main.post(new Runnable() {
            @Override public void run() { if (view != null) view.onFinal(text); }
        });
    }

    @Override public void onError(final String message) {
        Files.log(message);
        main.post(new Runnable() {
            @Override public void run() {
                if (!recognizer.isLoaded()) {
                    status = message;
                    if (view != null) view.onStatus(status);
                }
                if (view != null) view.onError(message);
            }
        });
    }

    // ---------- Speaker.Listener (תהליכון ראשי) ----------

    @Override public void onSpeechDone() {
        if (view != null) view.onSpeechDone();
    }
}
