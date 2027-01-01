package il.ozerishi;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.AudioTrack;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * הכתבה: מיקרופון 16kHz -> מודל zipformer זורם (asr_jni.cpp) -> טקסט.
 * עצירה אוטומטית אחרי שקט בסוף הדיבור, או ידנית (stop). כל העבודה בתהליכון נפרד.
 */
final class Recognizer {
    interface Listener {
        void onState(State s);
        void onPartial(String text);
        void onFinal(String text);
        void onError(String message);
        /** עוצמת הקול במיקרופון, 0..1, כל 0.1 שניה בזמן ההקשבה (מד עוצמה). תהליכון המיקרופון. */
        void onLevel(float level);
    }

    /** STARTING = לחצו, והמיקרופון עוד נפתח (עם אוזניות בלוטות' זה יכול לקחת רגע). */
    enum State { LOADING, READY, STARTING, LISTENING, PROCESSING, IDLE }

    private static final int SR = 16000;
    private static final int BUF = 1600;          // 0.1 שניה
    private static final int MAX_SILENCE_START = 70;  // 7 שניות בלי דיבור -> עצירה
    private static final int MAX_BUFFERS = 600;    // 60 שניות לכל היותר
    private static final int MAX_BUFFERS_MANUAL = 3000; // הכתבה ארוכה: עד 5 דקות

    /** כמה שקט (ביחידות של 0.1 שניה) אחרי דיבור מסיים את ההקשבה; 0 = רק בלחיצה. */
    private volatile int endSilence = 15;

    void setPause(int tenths) {
        endSilence = tenths;
    }
    private static final short[] END = new short[0];

    /** בקשה שלמה ומוכרת ("מה השעה"): מספיק שקט של 0.7 שניה כדי לסיים. */
    private static final int QUICK_SILENCE = 7;
    /**
     * בקשות קצרות ושלמות - כשזה כל הטקסט החלקי, לא מחכים לשקט המלא. רק ביטויים שכמעט אף פעם
     * לא ממשיכים אחריהם (בלי "לא", שאחריו לעתים קרובות בא תיקון).
     */
    static final java.util.regex.Pattern QUICK = java.util.regex.Pattern.compile(
            "(מה|כמה) (השעה|התאריך|התאריך העברי|התאריך היום|הפרשה|פרשת השבוע|היום בשבוע)"
            + "|(איזה|איזו) (יום|תאריך|פרשה) (היום|השבוע)"
            + "|פרשת השבוע|זמני היום|הדף היומי|דף יומי|מצב הסוללה"
            + "|עצור|תעצור|ביטול|בטל|כן|אישור|סיים|עצור הכתבה|תודה|הבא|הקודם|המשך");
    /**
     * סוף דיבור לפי המודל: אחרי שכבר זוהה טקסט, 2 שניות של שמע שעברו במודל בלי אף טוקן חדש.
     * גיבוי לזיהוי לפי עוצמה, שלא תמיד מזהה שקט כשיש רעש רקע קבוע (מאוורר, רחוב).
     */
    private static final int MODEL_END_FRAMES = 200;
    /**
     * סיום לפי המודל אף פעם לא קצר מההפסקה שנבחרה. עד 31.12.2026 הוא היה 2 שניות תמיד, ולכן מי שבחר 2.5 שניות נחתך
     * באמצע משפט: המודל כותב מילה רק אחרי שהיא נגמרה, ולכן "2 שניות בלי מילה חדשה" הן פחות משנייה וחצי של שקט.
     */
    static int modelEndFrames(int end, boolean dial) {
        return Math.max(dial ? MODEL_END_DIAL_FRAMES : MODEL_END_FRAMES, end <= 15 ? 0 : end * 10 + 150);
    }
    /**
     * בחיוג (longPause) מחכים כפול. עד 22.12.2026 הסיום לפי המודל לא פעל בחיוג בכלל: "תתקשר לאמא" ליד רעש רקע
     * המשיך להקשיב 31 שניות, עד לחיצה.
     */
    private static final int MODEL_END_DIAL_FRAMES = 400;
    /** אחרי הצפצוף: זורקים את 0.1 השניה הראשונה של ההקלטה (הד הצפצוף). */
    private static final int BEEP_ECHO = SR / 10;

    /** הקשבה אחת: התור מהמיקרופון, ומה שתהליכון המיקרופון ותהליכון העבודה מספרים זה לזה. */
    private static final class Session {
        final LinkedBlockingQueue<short[]> q = new LinkedBlockingQueue<>();
        volatile boolean micFailed;
        Thread mic;
        /** דגימות השקט בסוף כשהמיקרופון עצר בגלל שקט; -1 = עצר לפי המודל; 0 = ידני / מגבלת זמן. */
        volatile int trailing;
        /** הטקסט החלקי הוא בקשה שלמה ומוכרת (QUICK). */
        volatile boolean quick;
        /** המודל לא שומע מילים חדשות כבר MODEL_END_FRAMES (בחיוג: MODEL_END_DIAL_FRAMES). */
        volatile boolean modelEnd;
        /** הרצף הארוך ביותר של קטעים (0.1 שניה) חזקים ברציפות: דיבור נמשך, הקלדה היא נקישות קצרות. */
        volatile int maxRun;
        /** אילו עשיריות שנייה של ההקלטה היו מעל הרעש: לבדוק אם נשמע משהו מתחת ל"תודה רבה" שבתחילת הטקסט. */
        final boolean[] loudAt = new boolean[2 * MAX_BUFFERS_MANUAL];
    }

    /** מתחילת start ועד סוף ההקשבה (כולל טעינת המודל אם צריך). */
    private volatile boolean inSession;

    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Listener listener;
    private long handle;
    private Tokens tokens;
    private volatile boolean recording;
    /**
     * הבקשה מתחילה בחיוג ("תתקשר לבנק, תקיש 2 1 1..."): מספרים מוכתבים לאט, עם הפסקות -
     * מחכים יותר שקט לפני סיום (יומן 11.12.2026: היה צריך לדבר מהר מאוד).
     */
    private volatile boolean longPause;
    /** סינון דיבור רחוק (Prefs.nearOnly) בהקשבה הנוכחית. */
    private volatile boolean nearOnly;
    private static final int DIAL_SILENCE = 30; // 3 שניות
    /** בחיוג כשנבחרה הפסקה קצרה משנייה: גם כאן קצר יותר, אבל עדיין יש זמן בין ספרה לספרה. */
    private static final int DIAL_SILENCE_SHORT = 15;

    /** כמה שקט (עשיריות שנייה) מסיים את ההקשבה: end = ההגדרה, quick = בקשה שלמה ומוכרת, dial = חיוג. */
    static int silenceNeeded(int end, boolean quick, boolean dial) {
        if (dial) return Math.max(end, end < 9 ? DIAL_SILENCE_SHORT : DIAL_SILENCE);
        // מי שבחר לחכות הרבה: גם אחרי "כן" או "תודה" יש זמן להמשיך
        return quick ? Math.min(end, end >= 25 ? QUICK_SILENCE * 2 : QUICK_SILENCE) : end;
    }
    private volatile boolean loaded;
    /** ניסוי המנוע שהיה פעיל בטעינה האחרונה (Prefs.asrFlags) - לרישום ביומן. */
    private int flags;
    /** העדפת שמות ופקודות: הביטויים המקודדים {flat, lens}, מתי נאספו, ומה נשלח למנוע. תהליכון העבודה בלבד. */
    private int[][] hwEnc;
    private boolean hwSongs;
    private long hwAt;
    private String hwApplied = "";
    static final long HOTWORDS_REFRESH_MS = 5 * 60 * 1000L;
    private volatile boolean busy;
    /** תיקיית המודל מהטעינה האחרונה - כדי לטעון מחדש אחרי שחרור מהזיכרון. */
    private volatile File modelDir;
    /** מיקום המודל בתוך ה-APK (טעינה ישירה), או null = מהתיקייה. */
    private volatile ModelInstaller.Packed packed;
    private volatile android.content.Context app;

    Recognizer(Listener l, android.content.Context c) {
        listener = l;
        audioCtx = c.getApplicationContext();
    }

    // ---------- עצירת מוזיקה בזמן ההקשבה ----------
    // בקשת "מיקוד שמע" זמני: נגני מוזיקה (ורוב האפליקציות) עוצרים, וממשיכים כשמשחררים.
    // הנגן הפנימי של העוזר (Capture.play) לא מבקש מיקוד שמע, ולכן לא מושפע - כמו קודם.

    private final AudioManager.OnAudioFocusChangeListener focusListener = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) { }
    };
    private boolean focused;
    /** נפרד מ-app (שנקבע רק בטעינה מה-APK ומשפיע על מטמון המודל). */
    private final android.content.Context audioCtx;

    private synchronized void takeFocus() {
        try { // נגן אחר מנגן עכשיו? ("השיר הבא" יישלח אליו כמקש מדיה). הנגן של העוזר נבדק בנפרד
            AudioManager am = (AudioManager) audioCtx.getSystemService(android.content.Context.AUDIO_SERVICE);
            if (am != null && am.isMusicActive() && !Capture.isPlaying()) AssistantPhone.externalMusicAt = System.currentTimeMillis();
        } catch (Throwable ignored) {
        }
        if (focused || !Prefs.pauseMusic(audioCtx)) return;
        try {
            AudioManager am = (AudioManager) audioCtx.getSystemService(android.content.Context.AUDIO_SERVICE);
            if (am != null) focused = am.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (Throwable t) {
            Files.log("בקשת מיקוד שמע נכשלה: " + t);
        }
    }

    /** בטוח לקרוא כמה פעמים (סוף המיקרופון, וגם סוף ההקשבה/שגיאה). */
    private synchronized void dropFocus() {
        if (!focused) return;
        focused = false;
        try {
            AudioManager am = (AudioManager) audioCtx.getSystemService(android.content.Context.AUDIO_SERVICE);
            if (am != null) am.abandonAudioFocus(focusListener);
        } catch (Throwable t) {
            Files.log("שחרור מיקוד שמע נכשל: " + t);
        }
    }

    boolean isLoaded() { return loaded; }
    boolean isBusy() { return busy; }

    /** המודל כבר הוגדר (load נקרא) - גם אם שוחרר מהזיכרון, הזיהוי יטען אותו מחדש בעצמו. */
    boolean hasModel() { return modelDir != null; }
    boolean isRecording() { return recording; }

    /** טעינת המודל ברקע (כ-30 שניות ב-Qin, ולכן כבר בפתיחת האפליקציה). */
    void load(final File dir) {
        load(dir, null, null);
    }

    /** packed != null: טעינה ישירה מה-APK; אם נכשלת - מחלצים לתיקייה (צריך ctx) וטוענים משם. */
    void load(final File dir, ModelInstaller.Packed pk, android.content.Context ctx) {
        modelDir = dir;
        if (pk != null) packed = pk;
        if (ctx != null) app = ctx.getApplicationContext();
        worker.execute(new Runnable() {
            @Override public void run() { loadNow(); }
        });
    }

    /** טעינה מחדש אחרי release (אם המודל כבר נטען פעם אחת). מחזיר false אם אין מה לטעון. */
    boolean reload() {
        File d = modelDir;
        if (d == null) return false;
        if (!loaded) load(d);
        return true;
    }

    /** efrul-port: lite - המודל יובא מחדש או נמחק: שחרור מהזיכרון ושכחת התיקייה (hasModel() = false עד load). */
    void forget() {
        modelDir = null;
        packed = null;
        release();
    }

    /** האם המודל שוחרר מהזיכרון (נטען בעבר ואינו טעון כרגע). */
    boolean isReleased() { return modelDir != null && !loaded; }

    /** רק בתהליכון העבודה. כל הטעינות והשחרורים עוברים בו, ולכן אין ביניהם מרוץ. */
    private boolean loadNow() {
        return loadNow(false);
    }

    /** quiet: טעינה בתוך הקשבה - המסך כבר מציג "מקשיב", בלי מצב LOADING. */
    private boolean loadNow(boolean quiet) {
        if (loaded) return true;
        File dir = modelDir;
        if (dir == null) return false;
        if (!quiet) listener.onState(State.LOADING);
        try {
            tokens = Tokens.load(new File(dir, "tokens.txt"));
        } catch (Throwable t) {
            listener.onError("קובץ המילים של מודל ההכתבה פגום: " + Files.why(t));
            return false;
        }
        long t0 = System.currentTimeMillis();
        long h = 0;
        ModelInstaller.Packed pk = packed;
        boolean direct = false;
        try {
            Native.asrSetCache(app != null ? ModelInstaller.optCache(app) : null);
            flags = app != null ? Prefs.asrFlags(app) : 0;
            Native.asrSetFlags(flags);
            if (pk != null) {
                h = Native.asrLoadApk(pk.apk, pk.off, pk.len, 2);
                if (h != 0) {
                    direct = true;
                    if (app != null) ModelInstaller.dropExtracted(app);
                } else {
                    Files.log("טעינה ישירה מה-APK נכשלה: " + Native.asrError() + " - מחלץ את המודל");
                    packed = null;
                    if (app != null) ModelInstaller.install(app, null);
                }
            }
            if (h == 0) h = Native.asrLoad(dir.getAbsolutePath(), 2);
        } catch (Throwable t) {
            listener.onError("טעינת מנוע ההכתבה נכשלה: " + Files.why(t));
            return false;
        }
        if (h == 0) {
            listener.onError("טעינת מודל ההכתבה נכשלה: " + Native.asrError());
            return false;
        }
        handle = h;
        loaded = true;
        hwEnc = null; // מילון חדש - מקודדים מחדש בהקלטה הבאה
        int ci = 0;
        try {
            ci = Native.asrCacheInfo();
        } catch (Throwable ignored) {
        }
        Files.log("מודל ההכתבה נטען ב-" + (System.currentTimeMillis() - t0) + "ms" + (direct ? " (ישירות מה-APK)" : "")
                + (flags != 0 ? " · ניסוי: " + Prefs.ASR_FLAG_NAMES[flags] : "")
                + (ci / 10 > 0 ? " · " + ci / 10 + "/3 מהמטמון המהיר" : "")
                + (ci % 10 > 0 ? " · " + ci % 10 + "/3 נשמרו למטמון (הטעינה הבאה תהיה מהירה)" : ""));
        listener.onState(State.READY);
        return true;
    }

    /**
     * משחרר את המודל מהזיכרון (כ-100MB) כשהאפליקציה ברקע זמן רב. רץ בתהליכון העבודה,
     * אחרי כל הקלטה/תמלול שכבר בתור; אם בינתיים התחילה הקלטה - לא משחרר.
     * הטעינה הבאה (reload, או לחיצה על המיקרופון) טוענת מחדש.
     */
    void release() {
        worker.execute(new Runnable() {
            @Override public void run() {
                if (!loaded || busy || recording) return;
                long h = handle;
                loaded = false;
                handle = 0;
                tokens = null;
                try {
                    Native.asrFree(h);
                } catch (Throwable t) {
                    Files.log("שחרור מודל ההכתבה נכשל: " + t);
                }
                Files.log("מודל ההכתבה שוחרר מהזיכרון (האפליקציה ברקע)");
                listener.onState(State.IDLE);
            }
        });
    }

    /**
     * מתחיל להקשיב מיד. המיקרופון נפתח בתהליכון משלו, גם אם תהליכון העבודה עוד טוען את המודל
     * (כ-30 שניות ב-Qin): השמע מצטבר בתור (דקה = כ-2MB), וכשהמודל מוכן process מעבד אותו ומדביק את
     * הפער (RTF כ-0.7). זיהוי סוף הדיבור לפי עוצמה רץ בתהליכון המיקרופון ולא תלוי במודל.
     */
    void start(final boolean beep) {
        if (busy) return;
        busy = true;
        recording = true;
        longPause = false;
        inSession = true;
        final Session s = new Session();
        listener.onState(State.STARTING); // סימן מיד בלחיצה, עוד לפני שהמיקרופון נפתח
        s.mic = micThread(s, beep);
        s.mic.start();
        worker.execute(new Runnable() {
            @Override public void run() { listen(s); }
        });
    }

    /** הקשבה פעילה (כולל טעינת המודל בתוכה). כך Core יודע שהמודל נטען באמצע הקשבה ולא מחליף את המצב במסך. */
    boolean inListenSession() { return inSession; }

    /** מה כותבים במסך מהלחיצה ועד שהמיקרופון נפתח. */
    String startingText() {
        return audioCtx != null && BtMic.wanted(audioCtx) ? "רגע, מתחבר לאוזניות..." : "רגע...";
    }

    /** עצירה ידנית: מסיים את ההקלטה, והטקסט הסופי יגיע ב-onFinal. */
    void stop() {
        recording = false;
    }

    /** תוצאת תמלול של קובץ (לא נכנסת לשיחה כבקשה - הולכת ישר למי שביקש). נקרא מתהליכון הזיהוי. */
    interface FileSink {
        void progress(int pct, String partial);
        void done(String text, double seconds);
        void error(String message);
    }

    /**
     * תמלול של קובץ שמע (כל פורמט שהמכשיר יודע לפענח): הפענוח בתהליכון נפרד מזרים 16kHz מונו לתור
     * המוגבל, והזיהוי קורא ממנו - כך גם הקלטה ארוכה לא נטענת כולה לזיכרון. false = הזיהוי עסוק (הקשבה).
     */
    boolean transcribeFile(final File f, final FileSink sink) {
        synchronized (this) {
            if (busy) return false;
            busy = true;
        }
        worker.execute(new Runnable() {
            @Override public void run() {
                Thread dec = null;
                try {
                    if (!loaded && !loadNow()) { sink.error("מודל ההכתבה לא נטען"); return; } 
                    applyHotwords(false); // הקלטה ארוכה: greedy, מהיר יותר
                    if (!Native.asrReset(handle)) { sink.error("שגיאה במודל ההכתבה: " + Native.asrError()); return; }
                    final LinkedBlockingQueue<short[]> q = new LinkedBlockingQueue<>(300); // עד 30 שניות מחכות
                    final String[] err = new String[1];
                    dec = new Thread(new Runnable() {
                        @Override public void run() {
                            try {
                                AudioDecode.stream(f, new AudioDecode.Out() {
                                    @Override public void put(short[] pcm) throws InterruptedException { q.put(pcm); }
                                });
                            } catch (InterruptedException e) {
                                return;
                            } catch (Throwable t) {
                                err[0] = t instanceof IOException && t.getMessage() != null ? t.getMessage() : Files.why(t);
                            }
                            try { q.put(END); } catch (InterruptedException ignored) { }
                        }
                    }, "audio-decode");
                    dec.start();
                    long us = AudioDecode.durationUs(f);
                    process(q, sink, us > 0 ? us * SR / 1000000L : -1, err);
                } catch (Throwable t) {
                    sink.error(Files.why(t));
                } finally {
                    if (dec != null) dec.interrupt();
                    busy = false;
                    listener.onState(State.IDLE);
                }
            }
        });
        return true;
    }

    /** תמלול קובץ WAV (16kHz מונו) - לבדיקה בלי מיקרופון. */
    void transcribe(final File wav) {
        if (busy) return;
        busy = true;
        worker.execute(new Runnable() {
            @Override public void run() {
                try {
                    // אחרי שחרור מהזיכרון - טוענים מחדש כאן (לא אמור לקרות: המסך מוודא טעינה קודם)
                    if (!loaded && !loadNow()) { listener.onError("מודל ההכתבה לא נטען"); return; }
                    int[] sr = {0};
                    short[] pcm = Wav.read16(wav, sr);
                    if (pcm == null || sr[0] != SR) { listener.onError(wav.getName() + " חייב להיות WAV מונו 16kHz"); return; }
                    LinkedBlockingQueue<short[]> q = new LinkedBlockingQueue<>();
                    for (int i = 0; i < pcm.length; i += BUF) q.add(Arrays.copyOfRange(pcm, i, Math.min(pcm.length, i + BUF)));
                    q.add(END);
                    applyHotwords(true);
                    if (!Native.asrReset(handle)) { listener.onError("שגיאה במודל ההכתבה: " + Native.asrError()); return; }
                    process(q);
                } catch (IOException e) {
                    listener.onError("לא ניתן לקרוא את " + wav.getName());
                } finally {
                    busy = false;
                    listener.onState(State.IDLE);
                }
            }
        });
    }

    /**
     * שולח למנוע את הביטויים המועדפים (שמות אנשי קשר, פקודות, תיקוני שמיעה, אפליקציות) לפי ההגדרה.
     * on=false - בלי העדפה (greedy). אוסף מחדש כל 5 דקות לכל היותר. תהליכון העבודה, לפני asrReset.
     */
    private void applyHotwords(boolean on) {
        if (app == null || tokens == null || handle == 0) return;
        final int pref = on ? Prefs.hotwords(app) : 0;
        final long now = System.currentTimeMillis();
        if (pref > 0 && (hwEnc == null || now - hwAt > HOTWORDS_REFRESH_MS || !hwSongs && Phone.songsReady())) {
            try {
                new Thread(new Runnable() {
                    @Override public void run() {
                        Contacts.warm(app);
                        Mishear.warm(); // כללי ההבנה: בפעם הראשונה הם נטענים בזמן הדיבור ולא אחריו
                    }
                }, "contacts").start();
                hwSongs = Phone.songsReady(); // בפתיחה רשימת השירים עוד נבנית: כשתהיה מוכנה - אוספים שוב, פעם אחת
                List<String> phrases = Hotwords.collect(app);
                int[] dropped = {0};
                hwEnc = Hotwords.encode(phrases, tokens, dropped);
                hwAt = now;
                Files.log("העדפת שמות ופקודות: " + hwEnc[1].length + " ביטויים"
                        + (dropped[0] > 0 ? " (" + dropped[0] + " לא במילון)" : "") + ", "
                        + (System.currentTimeMillis() - now) + "ms");
            } catch (Throwable t) {
                Files.log("איסוף השמות והפקודות נכשל: " + Files.why(t));
                hwEnc = new int[][]{new int[0], new int[0]};
                hwAt = now;
            }
        }
        final String key = pref + ":" + hwAt + ":" + handle;
        if (key.equals(hwApplied)) return;
        hwApplied = key;
        try {
            if (pref > 0) Native.asrSetHotwords(handle, hwEnc[0], hwEnc[1], tokens.starts(), Prefs.HOTWORDS_BOOST[pref], Prefs.HOTWORDS_GATE[pref], Prefs.HOTWORDS_BEAM);
            else Native.asrSetHotwords(handle, null, null, null, 0f, 0f, 1);
        } catch (Throwable t) {
            Files.log("העדפת שמות ופקודות נכשלה: " + Files.why(t));
        }
    }

    private void listen(Session s) {
        try {
            if (!loaded && !loadNow(true)) {
                if (modelDir == null) listener.onError("מודל ההכתבה עדיין לא מוכן");
                return;
            }
            if (s.micFailed) return;
            applyHotwords(true);
            if (!Native.asrReset(handle)) { listener.onError("שגיאה במודל ההכתבה: " + Native.asrError()); return; }
            process(s.q, null, -1, null, s);
        } finally {
            recording = false; // אם יצאנו בשגיאה - גם המיקרופון נעצר
            // המיקרופון נסגר לפני שמודיעים שההקשבה נגמרה: אחרת מצב מאוחר שלו נשאר תקוע על המסך
            try { if (s.mic != null) s.mic.join(1500); } catch (InterruptedException ignored) { }
            dropFocus();
            busy = false;
            inSession = false;
            listener.onState(State.IDLE);
        }
    }

    /** צליל קצר שנוצר כאן ומושמע ב-AudioTrack - ToneGenerator שותק בחלק מהמכשירים (ב-Qin). */
    private static void beep(int hz, int ms, double volume, int extraWaitMs) {
        AudioTrack t = null;
        try {
            int sr = 16000, n = sr * ms / 1000;
            short[] pcm = new short[n];
            int fade = sr / 100;
            for (int i = 0; i < n; i++) {
                double env = Math.min(1.0, Math.min(i, n - 1 - i) / (double) fade);
                pcm[i] = (short) (Math.sin(2 * Math.PI * hz * i / sr) * volume * 32767 * env);
            }
            t = new AudioTrack(AudioManager.STREAM_MUSIC, sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    n * 2, AudioTrack.MODE_STATIC);
            t.write(pcm, 0, n);
            t.play();
            Thread.sleep(n * 1000L / sr + extraWaitMs);
        } catch (Throwable e) {
            Files.log("צפצוף נכשל: " + e);
        } finally {
            if (t != null) {
                try {
                    t.stop();
                } catch (Throwable ignored) {
                }
                t.release();
            }
        }
    }

    private static AudioRecord openRecord() {
        int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, SR * 2 * 2));
        } catch (Throwable t) {
            return null;
        }
        if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
            rec.release();
            return null;
        }
        return rec;
    }

    /**
     * עוצמה למד במסך: 0 עד 1 בסולם dB. לפי יומן מ-Qin: רעש חדר כ-RMS 110-160 (כ-42dB) -> כמעט 0,
     * שיא דיבור כ-2000-5800 (66-75dB) -> 0.65-0.9.
     */
    static float level01(double rms) {
        double db = 20 * Math.log10(Math.max(rms, 1));
        return (float) Math.max(0, Math.min(1, (db - 44) / 34));
    }

    /**
     * פותח את המיקרופון וקורא ממנו לתור, ומזהה סוף דיבור לפי עוצמה (שקט אחרי דיבור), לפי בקשה
     * שלמה (שקט קצר) או לפי המודל. בסוף תמיד מכניס END לתור.
     */
    private Thread micThread(final Session s, final boolean beep) {
        return new Thread(new Runnable() {
            @Override public void run() {
                final LinkedBlockingQueue<short[]> q = s.q;
                AudioRecord r = null;
                android.media.audiofx.NoiseSuppressor ns = null;
                boolean started = false, endBeep = false, sco = false;
                int count = 0, silent = 0, silentSamples = 0, loud = 0;
                boolean speech = false;
                final int end = endSilence;
                final boolean manual = end <= 0;
                final int max = manual ? MAX_BUFFERS_MANUAL : end >= 25 ? 2 * MAX_BUFFERS : MAX_BUFFERS;
                double noise = -1, peak = 0, level = 0;
                NoiseFloor floor = new NoiseFloor();
                try {
                    // מוזיקה שמתנגנת נעצרת לפני הצפצוף, וחוזרת כשהמיקרופון נסגר
                    takeFocus();
                    // אוזניות בלוטות' מחוברות: מקליטים מהמיקרופון שלהן (לפני פתיחת ההקלטה)
                    sco = BtMic.start(audioCtx, new BtMic.Wanted() {
                        @Override public boolean go() { return recording; }
                    });
                    if (!recording) { // נעצר בזמן ההמתנה לאוזניות
                        s.micFailed = true;
                        if (!loaded) listener.onState(State.PROCESSING); // המודל עוד נטען: "מכין את ההכתבה..."
                        return;
                    }
                    // ה-AudioRecord נוצר לפני הצפצוף (היצירה לוקחת זמן במכשירים ישנים), אבל ההקלטה
                    // מתחילה רק אחריו: בחלק מהמכשירים אין צליל יציאה כשההקלטה כבר פתוחה.
                    WakeWord.letGo(); // עד אנדרואיד 9 רק מקליט אחד: מילת ההפעלה משחררת קודם
                    r = openRecord();
                    if (r == null) {
                        s.micFailed = true;
                        listener.onError("לא ניתן לפתוח את המיקרופון (אין הרשאה או שהוא תפוס)");
                        return;
                    }
                    nearOnly = Prefs.nearOnly(audioCtx);
                    if (nearOnly) {
                        try {
                            if (android.media.audiofx.NoiseSuppressor.isAvailable()) {
                                ns = android.media.audiofx.NoiseSuppressor.create(r.getAudioSessionId());
                                if (ns != null) ns.setEnabled(true);
                            }
                        } catch (Throwable t) {
                            Files.log("מסנן רעשים: " + t);
                        }
                    }
                    // צפצוף של 0.13 שניה, ומיד אחריו מתחילים להקליט (במקום עוד 60ms ויצירת המיקרופון)
                    if (beep) beep(880, 130, 0.45, 0);
                    if (!recording) { // נעצר עוד לפני שהמיקרופון נפתח - אין מה לזהות
                        s.micFailed = true;
                        return;
                    }
                    r.startRecording();
                    started = true;
                    listener.onState(State.LISTENING);
                    int skip = beep ? BEEP_ECHO : 0;
                    while (recording && count < max) {
                        short[] buf = new short[BUF];
                        int n = r.read(buf, 0, buf.length);
                        if (n < 0) { Files.log("שגיאת קריאה מהמיקרופון: " + n); break; }
                        if (n == 0) continue;
                        if (skip > 0) { // הד הצפצוף - לא נכנס לזיהוי
                            skip -= n;
                            continue;
                        }
                        double rms = rms(buf, n);
                        // סינון דיבור רחוק: מי שמדבר אל המיקרופון חזק בהרבה ממי שמדבר לידו.
                        // רמת הדיבור של המשתמש = שיא שדועך לאט; קטע חלש מ-30% ממנה (כ-10dB) מונמך מאוד.
                        if (nearOnly) {
                            level = Math.max(level * 0.995, rms);
                            if (speech && rms < level * 0.3) {
                                for (int i = 0; i < n; i++) buf[i] = (short) (buf[i] / 8);
                                rms = rms / 8; // וגם לא נחשב דיבור - שיחה ברקע לא מאריכה את ההקשבה
                            }
                        }
                        q.put(n == buf.length ? buf : Arrays.copyOf(buf, n));
                        count++;
                        listener.onLevel(level01(rms));
                        if (rms > peak) peak = rms;
                        // רעש רקע: יורד מיד לקטע השקט ביותר, ועולה לאט רק בקטעים שקטים.
                        // (אם מתחילים לדבר מיד, הקטע הראשון הוא דיבור - לא לקבע אותו כרעש)
                        if (noise < 0) noise = Math.min(rms, 300);
                        noise = floor.add(rms, peak, noise);
                        // אחרי שהדיבור התחיל - סף נמוך יותר, כדי שמילים שקטות לא ייחשבו להפסקה
                        double thr = speech ? Math.max(150, noise * 1.8) : Math.max(200, noise * 2.5);
                        if (rms < noise) noise = rms;
                        if (count <= s.loudAt.length) s.loudAt[count - 1] = rms > thr;
                        if (rms > thr) {
                            loud++;
                            if (loud > s.maxRun) s.maxRun = loud;
                            silent = 0;
                            silentSamples = 0;
                            if (loud >= 2) speech = true;
                        } else {
                            loud = 0;
                            silent++;
                            silentSamples += n;
                            noise = noise * 0.95 + rms * 0.05;
                        }
                        if (!manual && speech) {
                            int need = silenceNeeded(end, s.quick, longPause);
                            if (silent >= need) {
                                s.trailing = silentSamples;
                                endBeep = beep;
                                break;
                            }
                            if (s.modelEnd) {
                                s.trailing = -1;
                                endBeep = beep;
                                Files.log("סוף דיבור לפי המודל (רעש רקע שלא נחשב לשקט)");
                                break;
                            }
                        }
                        if (!speech && count >= (manual ? 2 * MAX_SILENCE_START : MAX_SILENCE_START)) break;
                    }
                } catch (Throwable t) {
                    Files.log("שגיאת מיקרופון: " + t);
                } finally {
                    if (started) Files.log(String.format(Locale.ROOT, "מיקרופון: רעש %.0f, שיא %.0f, דיבור %s, רצף %d",
                            noise, peak, speech ? "זוהה" : "לא זוהה", s.maxRun));
                    recording = false;
                    if (r != null) {
                        try { r.stop(); } catch (Throwable ignored) { }
                        r.release();
                    }
                    if (ns != null) try { ns.release(); } catch (Throwable ignored) { }
                    // ההקלטה נגמרה: "מעבד" כבר עכשיו, ולא רק כשהמודל מגיע לסוף התור. כשהוא נטען בזמן הדיבור
                    // נשארו כמה שניות לעבד, והמסך כתב בהן "מקשיב" (31.12.2026)
                    if (started && !s.micFailed) listener.onState(State.PROCESSING);
                    if (sco) BtMic.stop(audioCtx);
                    // צפצוף סיום, נמוך וקצר יותר: אפשר להפסיק לדבר (רק בעצירה אוטומטית)
                    if (endBeep) beep(587, 90, 0.3, 0);
                    dropFocus(); // המוזיקה ממשיכה כבר עכשיו, בזמן עיבוד הסוף
                    try { q.put(END); } catch (InterruptedException ignored) { }
                }
            }
        }, "mic");
    }

    private static double rms(short[] b, int n) {
        double s = 0;
        for (int i = 0; i < n; i++) s += (double) b[i] * b[i];
        return Math.sqrt(s / n);
    }

    /**
     * כשה-encoder באמצע חלון (כשנייה ב-Qin) מצטברים בתור כמה קטעים של 0.1 שניה.
     * מאחדים אותם לקריאה אחת (עד 2 שניות): פחות מעברי JNI ועדכון תצוגה אחד במקום כמה.
     * END לא מאוחד - הוא נשאר בתור לסיבוב הבא. צרכן יחיד, ולכן peek/poll עקביים.
     */
    private static short[] batch(LinkedBlockingQueue<short[]> q, short[] first) {
        if (first == END) return first;
        short[] next = q.peek();
        if (next == null || next == END) return first;
        List<short[]> parts = new ArrayList<>();
        parts.add(first);
        int total = first.length;
        while (total < SR * 2 && (next = q.peek()) != null && next != END) {
            q.poll();
            parts.add(next);
            total += next.length;
        }
        short[] out = new short[total];
        int pos = 0;
        for (short[] p : parts) {
            System.arraycopy(p, 0, out, pos, p.length);
            pos += p.length;
        }
        return out;
    }

    private void process(LinkedBlockingQueue<short[]> q) {
        process(q, null, -1, null, null);
    }

    private void process(LinkedBlockingQueue<short[]> q, FileSink sink, long total, String[] decodeError) {
        process(q, sink, total, decodeError, null);
    }

    /**
     * sink != null: תמלול קובץ - ההתקדמות והתוצאה הולכות אליו ולא ל-listener. total = מספר הדגימות הצפוי (-1 = לא ידוע).
     * s != null: הקשבה מהמיקרופון (סיום מהיר אחרי שקט, שקט קצר לבקשה מוכרת, סוף דיבור לפי המודל).
     */
    private void process(LinkedBlockingQueue<short[]> q, FileSink sink, long total, String[] decodeError, Session s) {
        int shown = -1, lastPct = -1;
        long samples = 0, finAt = 0;
        boolean stopped = false;
        String endMode = "ידני";
        try {
            while (true) {
                short[] pcm = batch(q, q.take());
                boolean fin = pcm == END;
                samples += pcm.length;
                if (fin && !stopped) {
                    stopped = true;
                    finAt = System.currentTimeMillis();
                    if (sink == null && s == null) listener.onState(State.PROCESSING); // מהמיקרופון: micThread כבר הודיע
                }
                if (s != null && s.micFailed) return;
                // אחרי שקט: בלי ריפוד של 1.5 שניות, ורק החלונות שמכסים את הדיבור (asrFinish)
                int trail = fin && s != null ? s.trailing : 0;
                if (trail != 0) endMode = trail > 0 ? "שקט" : "מודל";
                boolean ok = trail != 0 ? Native.asrFinish(handle, trail)
                        : Native.asrAccept(handle, fin ? null : pcm, fin ? 0 : pcm.length, fin);
                if (!ok) {
                    String why = engineError(Native.asrError());
                    if (sink != null) sink.error(why);
                    else listener.onError(why);
                    return;
                }
                if (sink != null) {
                    if (!fin) {
                        int pct = total > 0 ? (int) Math.min(99, samples * 100 / total) : -1;
                        if (pct != lastPct && (pct < 0 ? samples % (SR * 10) < 1600 : true)) {
                            lastPct = pct;
                            sink.progress(pct, tokens.text(Native.asrTokens(handle)));
                        }
                    }
                    if (fin) break;
                    continue;
                }
                // תמלול חלקי חי: הטוקנים מתווספים חלון-חלון (פענוח חמדני), ולכן רק כשהמספר השתנה
                // בונים טקסט ושולחים למסך. בסוף (fin) לא צריך - onFinal מגיע מיד אחר כך.
                if (!fin) {
                    int[] t = Native.asrTokens(handle);
                    if (t.length != shown) {
                        shown = t.length;
                        String part = tokens.text(t);
                        if (!longPause && part.trim().matches("^(תתקשר|התקשר|חייג|תחייג|צלצל|תצלצל|תתקשרי|התקשרי|להתקשר)(\\s.*|$)")) longPause = true;
                        if (s != null) s.quick = !longPause && QUICK.matcher(part.trim()).matches();
                        // "תודה רבה" מרעש (הקלדה ליד הטלפון): לא להציג בשדה עד שיש דיבור רציף (כמו בסוף - phantom)
                        if (s != null && phantom(part, s.maxRun)) part = "";
                        else if (s != null) part = lead(tokens, part, t, Native.asrFrames(handle), s.loudAt);
                        listener.onPartial(part);
                    }
                    if (s != null && t.length > 0 && !s.modelEnd && endSilence > 0) {
                        long[] st = Native.asrStats(handle);
                        if (st.length > 7 && st[6] >= 0 && st[7] - st[6] >= modelEndFrames(endSilence, longPause)) s.modelEnd = true;
                    }
                }
                if (fin) break;
            }
        } catch (InterruptedException e) {
            if (sink != null) sink.error("התמלול הופסק.");
            return;
        }
        long[] st = Native.asrStats(handle);
        double sec = samples / (double) SR;
        // st[5] = כל הדגימות שעברו במודל, כולל ריפוד השקט בסוף (לחישוב RTF)
        double fed = st.length > 5 && st[5] > 0 ? st[5] / (double) SR : sec + 1.5;
        String stats = String.format(Locale.ROOT, "הכתבה: %.1fs שמע, %d חלונות, encoder %dms, פענוח %dms, מאפיינים %dms, RTF %.2f"
                        + (sink == null ? ", סיום: %s, מסוף ההקלטה לטקסט %dms" : ""),
                sec, st[0], st[1], st[2], st[4], (st[1] + st[2] + st[4]) / 1000.0 / Math.max(fed, 0.01),
                endMode, finAt > 0 ? System.currentTimeMillis() - finAt : 0)
                + (st.length > 9 && st[8] > 0 ? ", decoder " + st[8] + " (" + st[9] + " מהמטמון)" : "")
                + (st.length > 11 && st[10] > 1 ? ", beam " + st[10] + " עם " + st[11] + " ביטויים" : "");
        Files.log(stats);
        if (sink == null) Diag.asrStats(stats); // efrul-port: diag
        if (sink != null) {
            String text = tokens.text(Native.asrTokens(handle));
            if (decodeError != null && decodeError[0] != null && samples < SR) sink.error(decodeError[0]);
            else sink.done(text, sec);
            return;
        }
        int[] all = Native.asrTokens(handle);
        String text = tokens.text(all);
        if (s != null && phantom(text, s.maxRun)) {
            Files.log("\"" + text.trim() + "\" בלי דיבור נמשך (רצף " + s.maxRun + ") - כנראה רעש, לא נשלח");
            text = "";
        } else if (s != null) {
            String rest = lead(tokens, text, all, Native.asrFrames(handle), s.loudAt);
            if (!rest.equals(text)) Files.log("\"תודה רבה\" בתחילת ההכתבה, בלי קול באותו רגע: הוסר");
            text = rest;
        }
        listener.onFinal(text);
    }

    private static final java.util.regex.Pattern THANKS = java.util.regex.Pattern.compile("^\\s*(?:תודה רבה(?: לך| לכם)?[.,!?]*|תודה[.,!?]+)(?=\\s+\\S)");

    /**
     * "תודה רבה. מה השעה" כשרק "מה השעה" נאמר: המודל המציא את ההתחלה מהשקט שלפני הדיבור (1.1.2027). מורידים אותה רק
     * כשלא נשמע קול בזמן שלה: הטוקן הראשון נפלט עד חצי שנייה אחרי תחילת המילה, ו"תודה רבה" אמיתי נמשך לפחות 0.4 שנייה.
     */
    static String lead(Tokens tokens, String text, int[] t, int[] frames, boolean[] loud) {
        java.util.regex.Matcher m = THANKS.matcher(text);
        if (!m.find() || frames.length != t.length) return text;
        int n = 1;
        while (n < t.length && tokens.text(java.util.Arrays.copyOf(t, n)).trim().length() < m.group().trim().length()) n++;
        return heardUnder(frames[0], frames[n - 1], loud) ? text : text.substring(m.end()).trim();
    }

    /** frames של 10ms, loud בעשיריות שנייה. */
    static boolean heardUnder(int first, int last, boolean[] loud) {
        int c = 0;
        for (int i = Math.max(0, first / 10 - 8); i <= last / 10 && i < loud.length; i++) if (loud[i]) c++;
        return c >= 3;
    }

    /** "NaN" מהמנוע (asr_jni.cpp): החישוב עצמו לא תקין במכשיר הזה. */
    static String engineError(String e) {
        if (!"NaN".equals(e)) return "שגיאה בזיהוי: " + e;
        Files.log("מנוע ההכתבה החזיר חישוב לא תקין (NaN), " + System.getProperty("os.arch"));
        return "ההכתבה לא עובדת במכשיר הזה. אפשר להקליד, ולשלוח יומן תקלות מההגדרות כדי שנתקן.";
    }

    /**
     * "תודה רבה" שהמודל "שומע" ברעש בלי דיבור (הקלדה ליד הטלפון - מהיומן, 17.12.2026). דיבור אמיתי של
     * "תודה רבה" נמשך לפחות 0.4 שניה ברציפות; נקישות הן קטעים קצרים. רק לביטויים האלה - "כן" יכול להיות קצר.
     */
    static boolean phantom(String text, int maxRun) {
        if (text == null || maxRun >= 4) return false;
        return text.trim().replaceAll("[.!?,]+$", "").matches("^(תודה|תודה רבה|תודה רבה לכם|תודה רבה לך)$");
    }

    // ---------- מילון הטוקנים ----------

    /** tokens.txt: "חלק-מילה מזהה" בכל שורה; '▁' מסמן רווח. */
    static final class Tokens {
        private final List<String> pieces = new ArrayList<>();
        private final java.util.Map<String, Integer> ids = new java.util.HashMap<>();
        private int maxLen = 1;

        static Tokens load(File f) throws IOException {
            Tokens t = new Tokens();
            for (String line : Files.readUtf8(f).split("\n")) {
                line = line.replace("\r", "");
                int sp = line.lastIndexOf(' ');
                if (sp <= 0) continue;
                int id = Integer.parseInt(line.substring(sp + 1).trim());
                while (t.pieces.size() <= id) t.pieces.add("");
                t.pieces.set(id, line.substring(0, sp));
            }
            if (t.pieces.size() < 100) throw new IOException("רק " + t.pieces.size() + " מילים");
            t.index();
            return t;
        }

        /** לבדיקות: מילון מרשימה (המזהה = המיקום). */
        static Tokens of(String... list) {
            Tokens t = new Tokens();
            for (String p : list) t.pieces.add(p);
            t.index();
            return t;
        }

        /** הטוקנים שמתחילים מילה ('▁') או פיסוק: אחריהם ידוע שהמילה הקודמת נגמרה. */
        int[] starts() {
            List<Integer> l = new ArrayList<>();
            for (int i = 1; i < pieces.size(); i++) {
                String p = pieces.get(i);
                if (p.length() > 0 && (p.charAt(0) == '▁' || !Character.isLetterOrDigit(p.charAt(0)) && p.charAt(0) != '<'
                        && p.charAt(0) != '\'' && p.charAt(0) != '"')) l.add(i);
            }
            int[] out = new int[l.size()];
            for (int i = 0; i < out.length; i++) out[i] = l.get(i);
            return out;
        }

        private void index() {
            for (int i = 1; i < pieces.size(); i++) { // 0 = blank
                String p = pieces.get(i);
                if (p.length() == 0 || p.startsWith("<")) continue;
                if (!ids.containsKey(p)) ids.put(p, i);
                maxLen = Math.max(maxLen, p.length());
            }
        }

        /**
         * ביטוי -> טוקנים, בהתאמה הארוכה ביותר משמאל לכל מילה ('▁' בתחילתה). קירוב לחלוקה של המודל
         * (אין כאן את מודל ה-BPE עצמו), ולכן ביטוי שהמודל מחלק אחרת לא יקבל העדפה. null = אי אפשר לקודד.
         */
        int[] encode(String phrase) {
            String p = Hotwords.clean(phrase);
            if (p.length() == 0) return null;
            List<Integer> out = new ArrayList<>();
            for (String w : p.split(" ")) {
                String s = '▁' + w;
                int i = 0;
                while (i < s.length()) {
                    int found = -1, end = -1;
                    for (int j = Math.min(s.length(), i + maxLen); j > i; j--) {
                        Integer id = ids.get(s.substring(i, j));
                        if (id != null) {
                            found = id;
                            end = j;
                            break;
                        }
                    }
                    if (found < 0) return null;
                    out.add(found);
                    i = end;
                }
            }
            int[] r = new int[out.size()];
            for (int k = 0; k < r.length; k++) r[k] = out.get(k);
            return r;
        }

        String text(int[] ids) {
            StringBuilder sb = new StringBuilder();
            for (int id : ids) {
                if (id < 0 || id >= pieces.size()) continue;
                String p = pieces.get(id);
                if (!(p.length() > 2 && p.charAt(0) == '<' && p.endsWith(">"))) sb.append(p); // <blk>, <unk>: סימנים פנימיים
            }
            return sb.toString().replace('▁', ' ').trim();
        }
    }
}
