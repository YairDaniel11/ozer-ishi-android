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
        /** עוצמת הקול במיקרופון בזמן הקשבה, 0..1 (כ-10 פעמים בשנייה). */
        void onLevel(float level);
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

    /** המופע אם כבר נוצר, בלי ליצור (מילת ההפעלה בודקת אם יש הקשבה פעילה). */
    static synchronized Core peek() {
        return instance;
    }

    /** העוזר מקריא עכשיו. */
    static boolean speaking() {
        Core c = instance;
        return c != null && c.speaker.isSpeaking();
    }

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
    /** התמלול החלקי האחרון של ההכתבה הנוכחית (תהליכון ראשי). */
    private String partial = "";
    private boolean booted;
    private final List<Runnable> onReady = new ArrayList<>();
    /** מחכים רק לכך שהמודל יוגדר (boot), לא לסוף הטעינה. תהליכון ראשי. */
    private final List<Runnable> onModel = new ArrayList<>();

    private Core(Context c) {
        app = c;
        installCrashHandler(c);
        Diag.init(c); // efrul-port: diag
        Capture.init(c);
        assistant = new Assistant(c);
        recognizer = new Recognizer(this, c);
        speaker = new Speaker(c);
        speaker.setListener(this);
        speaker.setRate(Prefs.RATES[Prefs.rate(c)]);
        if (Prefs.openMode(c) == Prefs.OPEN_CONTINUE) load();
        trackForeground(c);
        trackMemory(c);
        // אינדקס השירים נבנה ברקע - כדי ש"תפעיל את השיר..." הראשון לא יחכה לו. אם המודל נטען עכשיו,
        // רק אחרי שסיים: בטלפון חלש שתי העבודות יחד האטו את הטעינה (נתקעה על 99%, 17.12.2026)
        final Context ctx = c;
        Runnable warm = new Runnable() {
            @Override public void run() { Phone.warmSongs(ctx); }
        };
        if (Prefs.openMode(c) == Prefs.OPEN_CONTINUE) whenReady(warm);
        else warm.run();
        Learned.afterUpdate(this, c, assistant);
        RootKeys.apply(c);
        Updater.app = c.getApplicationContext();
        TypeIme.repairIfStuck(c); // הכתבה לשדה שנקטעה השאירה את המקלדת מוחלפת
        RuleRunner.start(c); // efrul-port: rules - ה-receiver לפי הכללים, והאזנה למטען באנדרואיד 8+
        // תשובות ממאקרו דרואיד ("פקודות שלי") מגיעות כתשובה רגילה בשיחה
        MacroDroid.init(c, new MacroDroid.Sink() {
            @Override public void reply(Assistant.Reply r) { deliver(r); }
        });
    }

    // ---------- דיווח קריסה ----------

    private static boolean crashHandler;

    /**
     * שגיאה שלא נתפסה: כותבים ללוג (וגם crash.txt בתיקיית העבודה) עם זמן, גרסה, אנדרואיד ודגם,
     * מסמנים בהעדפות (בפתיחה הבאה המסך הראשי מציע לשלוח את היומן), ואז ממשיכים ל-handler הקודם.
     */
    private static synchronized void installCrashHandler(final Context c) {
        if (crashHandler) return;
        crashHandler = true;
        final Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler(new Thread.UncaughtExceptionHandler() {
            @Override public void uncaughtException(Thread t, Throwable e) {
                try {
                    if (Files.logFile() == null) Files.initLog(c);
                    String head = "קריסה " + new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.ROOT)
                            .format(new java.util.Date()) + " · " + SettingsActivity.versionBuild(c)
                            + " · אנדרואיד " + android.os.Build.VERSION.RELEASE + " (API " + android.os.Build.VERSION.SDK_INT + ")"
                            + " · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL
                            + " · תהליכון " + t.getName();
                    String trace = android.util.Log.getStackTraceString(e);
                    Files.log("=== " + head + "\n" + trace);
                    try {
                        Files.writeUtf8(new File(Files.dataDir(c), "crash.txt"), head + "\n" + trace, false);
                    } catch (Throwable ignored) {
                    }
                    Prefs.setCrashAt(c, System.currentTimeMillis());
                } catch (Throwable ignored) {
                }
                if (prev != null) prev.uncaughtException(t, e);
                else System.exit(2);
            }
        });
    }

    // ---------- בקשה שממתינה למסך הראשי ----------

    private String returnAsk;
    private boolean returnVoice;

    /**
     * בקשה שתישלח כשהמסך הראשי יחזור לקדמה (למשל "תן שם לפקודה החדשה" מההגדרות).
     * voice = כאילו נאמרה בקול: אחרי התשובה המיקרופון נפתח לבד. נשאר בתוך התהליך - לא Extra שאפליקציה אחרת יכולה לשלוח.
     */
    void askOnReturn(String text, boolean voice) {
        returnAsk = text;
        returnVoice = voice;
    }

    /** הבקשה הממתינה (פעם אחת), או null. voice[0] = האם להתייחס אליה כבקשה קולית. */
    String takeReturnAsk(boolean[] voice) {
        String t = returnAsk;
        returnAsk = null;
        if (voice != null && voice.length > 0) voice[0] = returnVoice;
        return t;
    }

    // ---------- שחרור מודל ההכתבה ברקע ----------

    /** אחרי כמה זמן ברקע (בלי הקלטה/עיבוד) משחררים את מודל ההכתבה (כ-100MB). הטעינה מחדש כ-35 שניות ב-Qin. */
    static final long RELEASE_AFTER_MS = 10 * 60 * 1000L;
    /** כמה מסכים של האפליקציה פתוחים (onStart בלי onStop). 0 = האפליקציה ברקע. */
    private int started;
    /** כמה מסכים של העוזר בחזית עכשיו (גם ההגדרות): מקש ה-root לא פועל כשהעוזר עצמו פתוח. */
    private static volatile int resumed;

    static boolean ownScreenInFront() { return resumed > 0; }

    /** המערכת ביקשה זיכרון: לשחרר גם כשביקשו להשאיר את המודל טעון בלי סמל. */
    private boolean force;

    private final Runnable releaseModel = new Runnable() {
        @Override public void run() {
            // "פעולה ברקע" פעילה: כל הטעם שלה הוא שהמודל יישאר טעון
            if (started > 0 || Prefs.background(app) || Prefs.keepLoaded(app) && !force) return;
            force = false;
            if (recognizer.isBusy() || recognizer.isRecording()) {
                // עדיין עובד (למשל תמלול) - בודקים שוב בעוד דקה
                main.postDelayed(this, 60 * 1000L);
                return;
            }
            if (recognizer.isLoaded()) recognizer.release();
        }
    };

    /** כל המסכים (גם ההגדרות) נספרים דרך callbacks של Application, בלי לגעת בכל Activity. */
    private void trackForeground(Context c) {
        if (!(c instanceof android.app.Application)) return;
        ((android.app.Application) c).registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityStarted(android.app.Activity a) {
                started++;
                main.removeCallbacks(releaseModel);
                ensureLoaded();
            }

            @Override public void onActivityStopped(android.app.Activity a) {
                if (started > 0) started--;
                if (started == 0) scheduleRelease();
            }

            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityResumed(android.app.Activity a) { resumed++; }
            @Override public void onActivityPaused(android.app.Activity a) { if (resumed > 0) resumed--; }
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
            @Override public void onActivityDestroyed(android.app.Activity a) { }
        });
    }

    /**
     * המערכת מבקשת לפנות זיכרון כשהאפליקציה ברקע (TRIM_MEMORY_BACKGROUND ומעלה, או onLowMemory):
     * משחררים את המודל מיד ולא מחכים ל-10 הדקות, כדי שהמערכת לא תסגור את כל התהליך
     * (אז גם השיחה והאינדקסים נבנים מחדש). 10 הדקות נשארות גבול עליון כשהמערכת לא מבקשת.
     */
    private void trackMemory(Context c) {
        c.registerComponentCallbacks(new android.content.ComponentCallbacks2() {
            @Override public void onTrimMemory(int level) {
                if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_BACKGROUND) releaseNow(level);
            }

            @Override public void onLowMemory() {
                releaseNow(android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE);
            }

            @Override public void onConfigurationChanged(android.content.res.Configuration cfg) { }
        });
    }

    private void releaseNow(int level) {
        il.ozerishi.nlu.Nlu.trim(); // efrul-port: nlu - המסווג הקטן נטען שוב כשיצטרכו
        if (started > 0 || Prefs.background(app) || !recognizer.isLoaded()) return;
        boolean keep = Prefs.keepLoaded(app);
        if (keep) {
            // "מוכנה גם בלי הסמל": מוותרים רק כשהמערכת עומדת לסגור את התהליך, ונטענים שוב כשיש מקום
            if (level < android.content.ComponentCallbacks2.TRIM_MEMORY_COMPLETE) return;
            force = true;
            main.removeCallbacks(reloadQuiet);
            main.postDelayed(reloadQuiet, RELEASE_AFTER_MS);
        }
        Files.log("המערכת ביקשה לפנות זיכרון (רמה " + level + ") - משחרר את מודל ההכתבה עכשיו");
        main.removeCallbacks(releaseModel);
        releaseModel.run();
    }

    private final Runnable reloadQuiet = new Runnable() {
        @Override public void run() { loadQuiet(); }
    };

    /** טעינה כשהעוזר סגור ("מוכנה גם בלי הסמל"), רק אם לא חסר זיכרון; אחרת מנסים שוב אחר כך. */
    void loadQuiet() {
        if (!Prefs.keepLoaded(app) || started > 0 || recognizer.isLoaded()) return;
        if (roomy()) {
            if (recognizer.isReleased()) recognizer.reload();
            else boot();
        } else {
            main.removeCallbacks(reloadQuiet);
            main.postDelayed(reloadQuiet, RELEASE_AFTER_MS);
        }
    }

    private boolean roomy() {
        android.app.ActivityManager.MemoryInfo m = new android.app.ActivityManager.MemoryInfo();
        ((android.app.ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(m);
        return !m.lowMemory && m.availMem > m.threshold + (32L << 20);
    }

    private void scheduleRelease() {
        main.removeCallbacks(releaseModel);
        main.postDelayed(releaseModel, RELEASE_AFTER_MS);
    }

    /** אם המודל שוחרר - טוען אותו מחדש ברקע (עם הודעת הטעינה הרגילה). בטוח לקרוא שוב ושוב. */
    void ensureLoaded() {
        if (recognizer.isReleased()) recognizer.reload();
    }

    // ---------- שמירת השיחה (כדי להמשיך אותה בפתיחה הבאה) ----------

    private final ExecutorService io = Executors.newSingleThreadExecutor();

    private File historyFile() {
        return new File(app.getFilesDir(), "history.json");
    }

    private void load() {
        try {
            File f = historyFile();
            if (!f.isFile()) return;
            org.json.JSONArray a = new org.json.JSONArray(Files.readUtf8(f));
            for (int i = 0; i < a.length(); i++) {
                org.json.JSONObject o = a.getJSONObject(i);
                if (o.has("user")) {
                    history.add(new Entry(o.getString("user"), null));
                    continue;
                }
                Assistant.Reply r = new Assistant.Reply(o.optString("text", ""));
                r.title = o.has("title") ? o.getString("title") : null;
                r.speech = o.has("speech") ? o.getString("speech") : null;
                r.error = o.optBoolean("error", false);
                if (o.has("hero")) r.hero(o.getString("hero"), o.has("heroNote") ? o.getString("heroNote") : null); // efrul-port: design
                org.json.JSONArray bars = o.optJSONArray("bars");
                for (int k = 0; bars != null && k + 1 < bars.length(); k += 2) r.bars.put(bars.getString(k), bars.getInt(k + 1));
                readActions(o.optJSONArray("actions"), r.actions);
                readActions(o.optJSONArray("choices"), r.choices);
                history.add(new Entry(null, r));
            }
            trim();
        } catch (Throwable t) {
            Files.log("טעינת השיחה הקודמת נכשלה: " + t);
            history.clear();
        }
    }

    private static void readActions(org.json.JSONArray a, List<Assistant.Action> out) throws org.json.JSONException {
        if (a == null) return;
        for (int i = 0; i < a.length(); i++) {
            org.json.JSONObject o = a.getJSONObject(i);
            Assistant.Action.Kind k;
            try {
                k = Assistant.Action.Kind.valueOf(o.getString("kind"));
            } catch (IllegalArgumentException e) {
                continue;
            }
            // אישור/ביטול של שאלה ישנה לא שווים כלום אחרי פתיחה מחדש
            if (k == Assistant.Action.Kind.CONFIRM || k == Assistant.Action.Kind.CANCEL) continue;
            Assistant.Action x = new Assistant.Action(k, o.getString("label"), o.has("arg") ? o.getString("arg") : null);
            if (o.has("mark")) {
                x.mark = o.getString("mark");
                x.markFrom = o.optInt("markFrom", 0);
            }
            if (o.has("side")) {
                x.side = o.getString("side");
                x.part = o.optInt("part", 0);
            }
            out.add(x);
        }
    }

    private static org.json.JSONArray writeActions(List<Assistant.Action> list) throws org.json.JSONException {
        org.json.JSONArray a = new org.json.JSONArray();
        for (Assistant.Action x : list) {
            if (x.label == null) continue; // פעולה שכבר בוצעה (חיוג, שעון מעורר)
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("kind", x.kind.name());
            o.put("label", x.label);
            if (x.arg != null) o.put("arg", x.arg);
            if (x.mark != null) o.put("mark", x.mark).put("markFrom", x.markFrom);
            if (x.side != null) o.put("side", x.side).put("part", x.part);
            a.put(o);
        }
        return a;
    }

    /** שומר עותק של ההיסטוריה ברקע. */
    private void save() {
        final List<Entry> copy;
        synchronized (history) {
            copy = new ArrayList<>(history);
        }
        io.execute(new Runnable() {
            @Override public void run() {
                try {
                    org.json.JSONArray a = new org.json.JSONArray();
                    for (Entry e : copy) {
                        org.json.JSONObject o = new org.json.JSONObject();
                        if (e.user != null) {
                            o.put("user", e.user);
                        } else {
                            Assistant.Reply r = e.reply;
                            o.put("text", r.text);
                            if (r.title != null) o.put("title", r.title);
                            if (r.speech != null) o.put("speech", r.speech);
                            if (r.error) o.put("error", true);
                            if (r.hero != null) o.put("hero", r.hero).put("heroNote", r.heroNote); // efrul-port: design
                            if (!r.bars.isEmpty()) {
                                org.json.JSONArray bars = new org.json.JSONArray();
                                for (java.util.Map.Entry<String, Integer> b : r.bars.entrySet()) bars.put(b.getKey()).put(b.getValue());
                                o.put("bars", bars);
                            }
                            o.put("actions", writeActions(r.actions));
                            o.put("choices", writeActions(r.choices));
                        }
                        a.put(o);
                    }
                    File tmp = new File(app.getFilesDir(), "history.tmp");
                    Files.writeUtf8(tmp, a.toString(), false);
                    if (!tmp.renameTo(historyFile())) {
                        historyFile().delete();
                        tmp.renameTo(historyFile());
                    }
                } catch (Throwable t) {
                    Files.log("שמירת השיחה נכשלה: " + t);
                }
            }
        });
    }

    /** המסך שהיה מחובר לפני מסך זמני (חלון "הכתבה לשדה"), וחוזר כשהזמני נסגר. */
    private Screen under;

    void attach(Screen v) {
        if (view != null && view != v) under = view;
        view = v;
        v.onStatus(status);
        v.onRecognizerState(state);
        // מסך שנבנה מחדש באמצע הכתבה - מציגים מיד את התמלול החלקי שכבר יש
        if (partial.length() > 0 && (state == Recognizer.State.LISTENING || state == Recognizer.State.PROCESSING)) {
            v.onPartial(partial);
        }
    }

    /**
     * מסך זמני (הכתבה לאפליקציה אחרת, חלון ההכתבה, מקלדת העוזר) התנתק באמצע הקלטה או פענוח: הטקסט שעוד יגיע שייך לו,
     * ולא לשיחה של העוזר. 21.12.2026: הכתבה ב-T9 (מקש 0) נכתבה גם בשיחה של העוזר ברקע וטופלה כבקשה -
     * כשהאפליקציה השנייה ביטלה, השירות התנתק לפני שהפענוח הסתיים, והטקסט הגיע למסך הראשי.
     */
    private boolean orphanFinal;
    /** התחילה הקלטה, והטקסט שלה עוד לא הגיע (מתאפס בטקסט, בשגיאה, וכשהזיהוי חוזר למנוחה). */
    private boolean awaitingFinal;

    void detach(Screen v) {
        if (under == v) under = null;
        if (view != v) return;
        if (!(v instanceof MainActivity) && awaitingFinal) {
            orphanFinal = true;
            if (recognizer.isRecording()) recognizer.stop();
        }
        view = under;
        under = null;
        if (view != null) {
            view.onStatus(status);
            view.onRecognizerState(state);
        }
    }

    String status() { return status; }

    /** חילוץ המודל (בפעם הראשונה) וטעינתו ברקע. */
    void boot() {
        if (booted) return;
        booted = true;
        brain.execute(new Runnable() {
            @Override public void run() {
                try {
                    // רגיל: המודל נטען ישירות מתוך ה-APK, ורק tokens.txt (קטן) מחולץ - בלי עותק נוסף של 70MB
                    ModelInstaller.Packed pk = ModelInstaller.packed(app);
                    if (pk != null) {
                        ModelInstaller.installTokens(app);
                        recognizer.load(ModelInstaller.dir(app), pk, app);
                        modelKnown();
                        return;
                    }
                    // efrul-port: lite - גרסה קלה בלי מודל: אין מה לחלץ; הסבר והצעת ייבוא (ModelImport)
                    if (ModelImport.missing(app)) {
                        ModelImport.onBoot(Core.this);
                        return;
                    }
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
                    // efrul-port: lite - מודל שיובא: עם ההקשר, כדי שגם הוא ייהנה מהטעינה המהירה (מטמון, Prefs.fastLoad)
                    recognizer.load(dir, null, ModelImport.lite(app) ? app : null);
                    modelKnown();
                } catch (Throwable t) {
                    Files.log("חילוץ המודל נכשל: " + t);
                    setStatus("ההכתבה לא זמינה: " + Files.why(t));
                }
            }
        });
    }

    /** efrul-port: lite - מודל ההכתבה יובא או נמחק: שוכחים את הקודם וטוענים מחדש, בלי להפעיל מחדש. תהליכון ראשי. */
    void modelChanged() {
        recognizer.forget();
        booted = false;
        setStatus("");
        boot();
    }

    // ---------- תמלול קבצים (מהעוזר: "תמלל את ההקלטה האחרונה"; מהמקליט: LinkProvider.transcribe) ----------

    private final java.util.ArrayDeque<File> toTranscribe = new java.util.ArrayDeque<>();
    private boolean transcribing;

    /** הקובץ שבו יישמר התמלול: Ozer/תמלולים/<שם ההקלטה>.txt */
    File transcriptFile(File audio) {
        File dir = new File(Files.dataDir(app), "תמלולים");
        return new File(dir, audio.getName().replaceFirst("\\.[^.]+$", "") + ".txt");
    }

    /** קבצים שאפליקציה אחרת ביקשה לתמלל (המקליט): התוצאה חוזרת אליה, ולא נכנסת לשיחה (צילום 45, 22.12.2026). */
    private final java.util.Set<File> forOthers = new java.util.HashSet<>();

    /**
     * מוסיף לתור תמלול; התוצאה נשמרת ב-transcriptFile. toChat = המשתמש ביקש בעוזר, והתוצאה נכנסת לשיחה;
     * אחרת היא נשלחת רק לאפליקציה שביקשה (LinkProvider.announce). מחזיר את מקומו בתור (0 = מתחיל עכשיו).
     */
    int transcribe(final File audio, boolean toChat) {
        final int pos;
        synchronized (toTranscribe) {
            pos = toTranscribe.size();
            toTranscribe.add(audio);
            if (toChat) forOthers.remove(audio);
            else forOthers.add(audio);
        }
        Files.log("תמלול בתור: " + audio.getAbsolutePath());
        main.post(new Runnable() {
            @Override public void run() { pumpTranscribe(); }
        });
        return pos;
    }

    private void pumpTranscribe() {
        if (transcribing) return;
        final File f;
        synchronized (toTranscribe) {
            f = toTranscribe.peek();
        }
        if (f == null) return;
        if (ModelImport.missing(app)) { // efrul-port: lite - בלי מודל אין תמלול (אחרת התור מחכה לנצח)
            List<File> all;
            boolean mine = false;
            synchronized (toTranscribe) {
                all = new ArrayList<>(toTranscribe);
                toTranscribe.clear();
                for (File x : all) if (!forOthers.contains(x)) mine = true;
                forOthers.clear();
            }
            for (File x : all) LinkProvider.announce(app, x, transcriptFile(x), null, "בעוזר אישי אין מודל הכתבה (גרסה קלה).");
            if (mine) deliver(ModelImport.info(app, "כדי לתמלל הקלטות צריך את מודל ההכתבה."));
            return;
        }
        transcribing = true;
        if (recognizer.hasModel()) {
            startTranscribe(f);
            return;
        }
        boot();
        whenReady(new Runnable() {
            @Override public void run() { startTranscribe(f); }
        });
    }

    private void startTranscribe(final File f) {
        final String name = f.getName().replaceFirst("\\.[^.]+$", "");
        final long t0 = System.currentTimeMillis();
        boolean started = recognizer.transcribeFile(f, new Recognizer.FileSink() {
            @Override public void progress(int pct, String partial) {
                setStatus("מתמלל את \"" + name + "\"" + (pct >= 0 ? "... " + pct + "%" : "..."));
            }

            @Override public void done(String text, double seconds) {
                String t = text == null ? "" : text.trim();
                File out = transcriptFile(f);
                String saved = null;
                try {
                    out.getParentFile().mkdirs();
                    Files.writeUtf8(out, t, false);
                    saved = out.getAbsolutePath();
                } catch (Throwable e) {
                    Files.log("שמירת התמלול נכשלה: " + e);
                }
                Files.log(String.format(java.util.Locale.ROOT, "תמלול: %s, %.0f שניות שמע, %d שניות עבודה",
                        f.getName(), seconds, (System.currentTimeMillis() - t0) / 1000));
                Assistant.Reply r = new Assistant.Reply(t.length() > 0 ? t : "(לא זוהה דיבור בהקלטה)");
                r.title = "תמלול: " + name;
                r.speech = t.length() > 0 ? "התמלול של " + name + " מוכן." : "לא זוהה דיבור בהקלטה " + name + ".";
                if (t.length() > 0) {
                    r.act(Assistant.Action.Kind.COPY, "העתק", t).act(Assistant.Action.Kind.SHARE, "שתף", t);
                }
                if (saved != null) r.act(Assistant.Action.Kind.VIEW, "פתח את הקובץ", saved);
                LinkProvider.announce(app, f, out, t, saved == null ? "לא הצלחתי לשמור את קובץ התמלול." : null);
                finishTranscribe(r);
            }

            @Override public void error(String message) {
                Assistant.Reply r = new Assistant.Reply("לא הצלחתי לתמלל את \"" + name + "\": " + message);
                r.error = true;
                LinkProvider.announce(app, f, transcriptFile(f), null, message);
                finishTranscribe(r);
            }
        });
        if (!started) {
            // הזיהוי עסוק (הקשבה) - מנסים שוב עוד רגע
            transcribing = false;
            main.postDelayed(new Runnable() {
                @Override public void run() { pumpTranscribe(); }
            }, 3000);
        }
    }

    private void finishTranscribe(final Assistant.Reply r) {
        boolean toChat;
        synchronized (toTranscribe) {
            toChat = !forOthers.contains(toTranscribe.peek());
        }
        if (toChat) deliver(r);
        main.post(new Runnable() {
            @Override public void run() {
                synchronized (toTranscribe) {
                    File was = toTranscribe.poll();
                    if (!toTranscribe.contains(was)) forOthers.remove(was);
                }
                transcribing = false;
                setStatus("");
                pumpTranscribe();
            }
        });
    }

    /** פעולה שתרוץ כשמודל ההכתבה מוכן (או מיד אם כבר מוכן). */
    void whenReady(Runnable r) {
        if (recognizer.isLoaded()) r.run();
        else onReady.add(r);
    }

    /**
     * להתחלת הקשבה: מספיק שהמודל הוגדר (boot), גם אם עוד לא נטען או שוחרר - Recognizer.start
     * פותח את המיקרופון מיד וטוען את המודל בזמן שהמשתמש מדבר. תהליכון ראשי.
     */
    void whenCanListen(Runnable r) {
        if (recognizer.hasModel()) r.run();
        else onModel.add(r);
    }

    private void modelKnown() {
        main.post(new Runnable() {
            @Override public void run() { runOnModel(); }
        });
    }

    private void runOnModel() {
        if (onModel.isEmpty()) return;
        List<Runnable> run = new ArrayList<>(onModel);
        onModel.clear();
        for (Runnable r : run) r.run();
    }

    /**
     * אחוזים בזמן טעינת מודל ההכתבה. ONNX Runtime לא מדווח התקדמות, ולכן זו הערכה
     * לפי משך הטעינה הקודמת (נשמר בסיום כל טעינה), עד 99% עד שהטעינה באמת מסתיימת.
     */
    private long loadStart;
    private final Runnable loadTick = new Runnable() {
        @Override public void run() {
            if (loadStart == 0) return;
            long expected = Math.max(5000, Prefs.asrLoadMs(app));
            long el = android.os.SystemClock.uptimeMillis() - loadStart;
            status = loadText(expected, el);
            if (view != null) view.onStatus(status);
            main.postDelayed(this, 700);
        }
    };

    /**
     * שורת המצב בטעינת המודל: אחוזים וכמה שניות נשארו (ספירה לאחור). 20.12.2026: אחרי 99% הוצגו שניות
     * שעולות (5, 6, 7...) - לא מה שהמשתמש רוצה לדעת. כשהטעינה ארוכה מהצפוי (למשל פעם ראשונה אחרי עדכון) -
     * הערכה שנייה, פי שניים מהקודמת, ואחריה "עוד רגע" בלי מספרים. Java טהור - נבדק ב-JVM.
     */
    static String loadText(long expected, long el) {
        long end = expected;
        while (el >= end && end < expected * 4) end *= 2;
        if (el >= end) return "טוען את מודל ההכתבה... עוד רגע";
        long left = (end - el + 999) / 1000;
        int pct = (int) Math.min(99, el * 100 / end);
        return "טוען את מודל ההכתבה... " + pct + "% · עוד " + (left == 1 ? "שנייה" : left + " שניות");
    }

    void setStatus(final String s) { // efrul-port: lite - גם ההתקדמות של ייבוא המודל (ModelImport)
        main.post(new Runnable() {
            @Override public void run() {
                status = s;
                if (view != null) view.onStatus(s);
            }
        });
    }

    // ---------- בקשות ----------

    private volatile boolean asking;
    /** חיווי בשיחה כל עוד הבקשה מחפשת בתוכן הספרים. */
    private final Runnable searchTick = new Runnable() {
        @Override public void run() {
            if (!asking) return;
            if (view instanceof MainActivity && Seforim.searchingSince != 0) ((MainActivity) view).searching(Seforim.searchLine());
            main.postDelayed(this, 500);
        }
    };

    void ask(final String text) {
        ask(text, true);
    }

    /** record=false: בלי בועת בקשה בהיסטוריה (למשל "המשך" שמצטרף לכרטיס הקודם). */
    void ask(final String text, boolean record) {
        if (record) {
            synchronized (history) {
                history.add(new Entry(text, null));
                trim();
            }
            save();
            io.execute(new Runnable() {
                @Override public void run() { RequestLog.add(app, text); }
            });
        }
        Files.log("בקשה: " + DiagText.request(text));
        final String src = Diag.takeSource(); // efrul-port: diag
        brain.execute(new Runnable() {
            @Override public void run() {
                Diag.Req d = Diag.begin(src, text); // efrul-port: diag
                Assistant.Reply r;
                asking = true;
                main.postDelayed(searchTick, 500);
                try {
                    r = assistant.handle(text);
                } catch (Throwable t) {
                    Files.log("שגיאה בטיפול בבקשה: " + android.util.Log.getStackTraceString(t));
                    r = new Assistant.Reply("משהו השתבש בטיפול בבקשה.");
                    r.error = true;
                }
                asking = false;
                main.removeCallbacks(searchTick);
                Diag.done(d, r, assistant); // efrul-port: diag
                deliver(r);
                Diag.record(app, d); // efrul-port: diag (אחרי שהתשובה נשלחה)
            }
        });
    }

    /** efrul-port: rules - כלל אוטומציה רץ בתהליכון של המוח, אחרי הבקשות שכבר בתור (RuleRunner). */
    void onBrain(Runnable r) {
        brain.execute(r);
    }

    void confirm() {
        brain.execute(new Runnable() {
            @Override public void run() {
                Diag.Req d = Diag.begin(Diag.CONFIRM, "(אישור)"); // efrul-port: diag
                Assistant.Reply r = assistant.confirm();
                Diag.done(d, r, assistant); // efrul-port: diag
                deliver(r);
                Diag.record(app, d); // efrul-port: diag
            }
        });
    }

    static final String REMINDER = "תזכורת";

    /** תשובה שלא נוצרה מבקשה (תזכורת שהגיעה, שגיאה). */
    void deliver(final Assistant.Reply r) {
        Files.log("תשובה: " + (r.title != null ? r.title + " | " : "") + (r.secret ? DiagText.PRIVATE : r.text.replace('\n', ' ')));
        main.post(new Runnable() {
            @Override public void run() {
                synchronized (history) {
                    Entry last = history.isEmpty() ? null : history.get(history.size() - 1);
                    if (r.append && last != null && last.reply != null && r.title != null && r.title.equals(last.reply.title)) {
                        // המשך ערך: מאחדים עם הכרטיס הקודם (כך גם בשמירה ובפתיחה מחדש)
                        Assistant.Reply merged = new Assistant.Reply(last.reply.text + "\n\n" + r.text);
                        merged.title = last.reply.title;
                        merged.speech = last.reply.speech;
                        merged.actions.addAll(r.actions);
                        history.set(history.size() - 1, new Entry(null, merged));
                    } else {
                        r.append = false;
                        // תזכורת שנדחתה (או שנפתחה גם מההתראה) היא שורה אחת בשיחה, במקום האחרון
                        if (REMINDER.equals(r.title)) for (int i = history.size() - 1; i >= 0; i--) {
                            Assistant.Reply old = history.get(i).reply;
                            if (old != null && REMINDER.equals(old.title) && old.text.equals(r.text)) history.remove(i);
                        }
                        history.add(new Entry(null, r));
                    }
                    trim();
                }
                save();
                if (view != null) view.onReply(r);
            }
        });
    }

    private void trim() {
        while (history.size() > 40) history.remove(0);
    }

    /** מוחק את הבקשה האחרונה ואת התשובות שאחריה. */
    void removeLastExchange() {
        synchronized (history) {
            while (!history.isEmpty()) {
                Entry e = history.remove(history.size() - 1);
                if (e.user != null) break;
            }
        }
        save();
    }

    /** עולה בכל ניקוי - כדי שהמסך יבנה את השיחה מחדש (גם כשהניקוי נעשה מההגדרות). */
    volatile int clearGen;

    /** ניקוי מלא (מההגדרות "ניקוי השיחה"): גם השיחה על המסך וגם יומן הבקשות ("היסטוריה"). */
    void clearHistory() {
        clearScreen();
        io.execute(new Runnable() {
            @Override public void run() { RequestLog.clear(app); }
        });
    }

    /**
     * ניקוי השיחה שעל המסך בלבד (מקש חזור, "שיחה חדשה בכל פתיחה"): יומן הבקשות נשאר,
     * כדי שהפקודה "היסטוריה" תמצא את הבקשות הקודמות (18.12.2026: ההיסטוריה נמחקה בכל חזור).
     */
    void clearScreen() {
        synchronized (history) {
            history.clear();
        }
        clearGen++;
        assistant.clearPending();
        save();
    }

    // ---------- Recognizer.Listener (תהליכון רקע) ----------

    @Override public void onState(final Recognizer.State s) {
        main.post(new Runnable() {
            @Override public void run() {
                // המודל סיים להיטען באמצע הקשבה: המסך נשאר "מקשיב" (רק מתעדכן שהמודל מוכן)
                final boolean inListen = s == Recognizer.State.READY && recognizer.inListenSession();
                if (!inListen) state = s;
                if (s == Recognizer.State.IDLE) {
                    awaitingFinal = false;
                    orphanFinal = false;
                }
                if (s == Recognizer.State.LISTENING) {
                    awaitingFinal = true;
                    partial = "";
                    AppSearch.warm(app); // אפליקציות החיפוש מתעוררות בזמן הדיבור (הפעלה קרה)
                }
                if (s == Recognizer.State.LOADING) {
                    loadStart = android.os.SystemClock.uptimeMillis();
                    main.removeCallbacks(loadTick);
                    loadTick.run();
                } else if (s == Recognizer.State.READY) {
                    main.removeCallbacks(loadTick);
                    if (loadStart > 0) Prefs.setAsrLoadMs(app, android.os.SystemClock.uptimeMillis() - loadStart);
                    loadStart = 0;
                    status = "";
                    if (view != null) view.onStatus(status);
                    // נטען כשהאפליקציה ברקע - ישוחרר שוב אם לא יחזרו אליה
                    if (started == 0) scheduleRelease();
                    List<Runnable> run = new ArrayList<>(onReady);
                    onReady.clear();
                    for (Runnable r : run) r.run();
                    runOnModel();
                }
                if (view != null) view.onRecognizerState(state);
            }
        });
    }

    @Override public void onLevel(final float level) {
        main.post(new Runnable() {
            @Override public void run() {
                if (view != null && state == Recognizer.State.LISTENING) view.onLevel(level);
            }
        });
    }

    @Override public void onPartial(final String text) {
        main.post(new Runnable() {
            @Override public void run() {
                partial = text;
                if (view != null) view.onPartial(text);
            }
        });
    }

    @Override public void onFinal(final String raw) {
        // תיקוני שמיעה - כאן, במקום אחד, לכל דיבור: בקשה לעוזר, הכתבה, והכתבה לשדה של אפליקציה אחרת
        String fixed = raw;
        try {
            fixed = HearingFixes.apply(app, raw);
        } catch (Throwable t) {
            Files.log("תיקוני שמיעה נכשלו: " + t);
        }
        final String text = fixed == null ? raw : fixed;
        Diag.heard(raw, text); // efrul-port: diag
        Files.log("זוהה: \"" + raw + "\"" + (text == null || text.equals(raw) ? "" : " -> אחרי תיקוני שמיעה: \"" + text + "\""));
        main.post(new Runnable() {
            @Override public void run() {
                partial = "";
                awaitingFinal = false;
                if (orphanFinal) {
                    orphanFinal = false;
                    Files.log("הכתבה שבוטלה (של אפליקציה אחרת) - לא נשלחת לעוזר");
                    return;
                }
                if (view != null) view.onFinal(text);
            }
        });
    }

    @Override public void onError(final String message) {
        Files.log(message);
        main.post(new Runnable() {
            @Override public void run() {
                orphanFinal = false;
                awaitingFinal = false;
                if (!recognizer.isLoaded()) {
                    main.removeCallbacks(loadTick);
                    loadStart = 0;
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
