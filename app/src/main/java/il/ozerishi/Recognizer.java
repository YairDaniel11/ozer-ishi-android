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
    }

    enum State { LOADING, READY, LISTENING, PROCESSING, IDLE }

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
    private volatile boolean loaded;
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

    /** האם המודל שוחרר מהזיכרון (נטען בעבר ואינו טעון כרגע). */
    boolean isReleased() { return modelDir != null && !loaded; }

    /** רק בתהליכון העבודה. כל הטעינות והשחרורים עוברים בו, ולכן אין ביניהם מרוץ. */
    private boolean loadNow() {
        if (loaded) return true;
        File dir = modelDir;
        if (dir == null) return false;
        listener.onState(State.LOADING);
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
            listener.onError("טעינת מנוע ההכתבה נכשלה: " + t);
            return false;
        }
        if (h == 0) {
            listener.onError("טעינת מודל ההכתבה נכשלה: " + Native.asrError());
            return false;
        }
        handle = h;
        loaded = true;
        int ci = 0;
        try {
            ci = Native.asrCacheInfo();
        } catch (Throwable ignored) {
        }
        Files.log("מודל ההכתבה נטען ב-" + (System.currentTimeMillis() - t0) + "ms" + (direct ? " (ישירות מה-APK)" : "")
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

    /** מתחיל להקשיב. אם המודל עוד נטען - ההקשבה תתחיל מיד בסיום הטעינה. */
    void start(final boolean beep) {
        if (busy) return;
        busy = true;
        recording = true;
        longPause = false;
        worker.execute(new Runnable() {
            @Override public void run() { listen(beep); }
        });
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

    private void listen(boolean beep) {
        try {
            if (!loaded && !loadNow()) { listener.onError("מודל ההכתבה עדיין לא מוכן"); return; }
            if (!recording) return;
            if (!Native.asrReset(handle)) { listener.onError("שגיאה במודל ההכתבה: " + Native.asrError()); return; }
            // מוזיקה שמתנגנת נעצרת לפני הצפצוף, וחוזרת כשהמיקרופון נסגר
            takeFocus();
            // הצפצוף לפני פתיחת המיקרופון: בחלק מהמכשירים אין צליל יציאה כשההקלטה כבר פתוחה
            if (beep) beep();
            int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
            AudioRecord rec;
            try {
                rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT, Math.max(min, SR * 2 * 2));
            } catch (Throwable t) {
                rec = null;
            }
            if (rec == null || rec.getState() != AudioRecord.STATE_INITIALIZED) {
                if (rec != null) rec.release();
                listener.onError("לא ניתן לפתוח את המיקרופון (אין הרשאה או שהוא תפוס)");
                return;
            }
            nearOnly = Prefs.nearOnly(audioCtx);
            android.media.audiofx.NoiseSuppressor ns = null;
            if (nearOnly) {
                try {
                    if (android.media.audiofx.NoiseSuppressor.isAvailable()) {
                        ns = android.media.audiofx.NoiseSuppressor.create(rec.getAudioSessionId());
                        if (ns != null) ns.setEnabled(true);
                    }
                } catch (Throwable t) {
                    Files.log("מסנן רעשים: " + t);
                }
            }
            final LinkedBlockingQueue<short[]> q = new LinkedBlockingQueue<>();
            Thread mic = micThread(rec, q);
            listener.onState(State.LISTENING);
            mic.start();
            process(q);
            if (ns != null) try { ns.release(); } catch (Throwable ignored) { }
        } finally {
            dropFocus();
            recording = false;
            busy = false;
            listener.onState(State.IDLE);
        }
    }

    /** צליל קצר (880Hz, 0.13 שנייה) שנוצר כאן ומושמע ב-AudioTrack - ToneGenerator שותק בחלק מהמכשירים (ב-Qin). */
    private static void beep() {
        AudioTrack t = null;
        try {
            int sr = 16000, n = sr * 13 / 100;
            short[] pcm = new short[n];
            int fade = sr / 100;
            for (int i = 0; i < n; i++) {
                double env = Math.min(1.0, Math.min(i, n - 1 - i) / (double) fade);
                pcm[i] = (short) (Math.sin(2 * Math.PI * 880 * i / sr) * 0.45 * 32767 * env);
            }
            t = new AudioTrack(AudioManager.STREAM_MUSIC, sr, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    n * 2, AudioTrack.MODE_STATIC);
            t.write(pcm, 0, n);
            t.play();
            Thread.sleep(n * 1000L / sr + 60);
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

    /** קורא מהמיקרופון לתור, ומזהה סוף דיבור לפי עוצמה (שקט אחרי דיבור). */
    private Thread micThread(final AudioRecord r, final LinkedBlockingQueue<short[]> q) {
        return new Thread(new Runnable() {
            @Override public void run() {
                int count = 0, silent = 0, loud = 0;
                boolean speech = false;
                final int end = endSilence;
                final boolean manual = end <= 0;
                final int max = manual ? MAX_BUFFERS_MANUAL : MAX_BUFFERS;
                double noise = -1, peak = 0, level = 0;
                try {
                    r.startRecording();
                    while (recording && count < max) {
                        short[] buf = new short[BUF];
                        int n = r.read(buf, 0, buf.length);
                        if (n < 0) { Files.log("שגיאת קריאה מהמיקרופון: " + n); break; }
                        if (n == 0) continue;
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
                        if (rms > peak) peak = rms;
                        // רעש רקע: יורד מיד לקטע השקט ביותר, ועולה לאט רק בקטעים שקטים.
                        // (אם מתחילים לדבר מיד, הקטע הראשון הוא דיבור - לא לקבע אותו כרעש)
                        if (noise < 0) noise = Math.min(rms, 300);
                        // אחרי שהדיבור התחיל - סף נמוך יותר, כדי שמילים שקטות לא ייחשבו להפסקה
                        double thr = speech ? Math.max(150, noise * 1.8) : Math.max(200, noise * 2.5);
                        if (rms < noise) noise = rms;
                        if (rms > thr) {
                            loud++;
                            silent = 0;
                            if (loud >= 2) speech = true;
                        } else {
                            loud = 0;
                            silent++;
                            noise = noise * 0.95 + rms * 0.05;
                        }
                        if (!manual && speech && silent >= (longPause ? Math.max(end, DIAL_SILENCE) : end)) break;
                        if (!speech && count >= (manual ? 2 * MAX_SILENCE_START : MAX_SILENCE_START)) break;
                    }
                } catch (Throwable t) {
                    Files.log("שגיאת מיקרופון: " + t);
                } finally {
                    Files.log(String.format(Locale.ROOT, "מיקרופון: רעש %.0f, שיא %.0f, דיבור %s",
                            noise, peak, speech ? "זוהה" : "לא זוהה"));
                    recording = false;
                    try { r.stop(); } catch (Throwable ignored) { }
                    r.release();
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
        process(q, null, -1, null);
    }

    /** sink != null: תמלול קובץ - ההתקדמות והתוצאה הולכות אליו ולא ל-listener. total = מספר הדגימות הצפוי (-1 = לא ידוע). */
    private void process(LinkedBlockingQueue<short[]> q, FileSink sink, long total, String[] decodeError) {
        int shown = -1, lastPct = -1;
        long samples = 0;
        boolean stopped = false;
        try {
            while (true) {
                short[] pcm = batch(q, q.take());
                boolean fin = pcm == END;
                samples += pcm.length;
                if (fin && !stopped) {
                    stopped = true;
                    if (sink == null) listener.onState(State.PROCESSING);
                }
                if (!Native.asrAccept(handle, fin ? null : pcm, fin ? 0 : pcm.length, fin)) {
                    if (sink != null) sink.error("שגיאה בזיהוי: " + Native.asrError());
                    else listener.onError("שגיאה בזיהוי: " + Native.asrError());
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
                        listener.onPartial(part);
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
        Files.log(String.format(Locale.ROOT, "הכתבה: %.1fs שמע, encoder %dms, מאפיינים %dms, RTF %.2f",
                sec, st[1], st[4], (st[1] + st[2] + st[4]) / 1000.0 / Math.max(sec + 1.5, 0.01)));
        if (sink != null) {
            String text = tokens.text(Native.asrTokens(handle));
            if (decodeError != null && decodeError[0] != null && samples < SR) sink.error(decodeError[0]);
            else sink.done(text, sec);
            return;
        }
        listener.onFinal(tokens.text(Native.asrTokens(handle)));
    }

    // ---------- מילון הטוקנים ----------

    /** tokens.txt: "חלק-מילה מזהה" בכל שורה; '▁' מסמן רווח. */
    static final class Tokens {
        private final List<String> pieces = new ArrayList<>();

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
            return t;
        }

        String text(int[] ids) {
            StringBuilder sb = new StringBuilder();
            for (int id : ids) if (id >= 0 && id < pieces.size()) sb.append(pieces.get(id));
            return sb.toString().replace('▁', ' ').trim();
        }
    }
}
