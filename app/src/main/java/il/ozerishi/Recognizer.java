package il.ozerishi;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.media.ToneGenerator;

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
    private volatile boolean loaded;
    private volatile boolean busy;

    Recognizer(Listener l) {
        listener = l;
    }

    boolean isLoaded() { return loaded; }
    boolean isBusy() { return busy; }
    boolean isRecording() { return recording; }

    /** טעינת המודל ברקע (כ-30 שניות ב-Qin, ולכן כבר בפתיחת האפליקציה). */
    void load(final File dir) {
        worker.execute(new Runnable() {
            @Override public void run() {
                if (loaded) return;
                listener.onState(State.LOADING);
                try {
                    tokens = Tokens.load(new File(dir, "tokens.txt"));
                } catch (Throwable t) {
                    listener.onError("קובץ המילים של מודל ההכתבה פגום: " + t.getMessage());
                    return;
                }
                long t0 = System.currentTimeMillis();
                long h;
                try {
                    h = Native.asrLoad(dir.getAbsolutePath(), 2);
                } catch (Throwable t) {
                    listener.onError("טעינת מנוע ההכתבה נכשלה: " + t);
                    return;
                }
                if (h == 0) {
                    listener.onError("טעינת מודל ההכתבה נכשלה: " + Native.asrError());
                    return;
                }
                handle = h;
                loaded = true;
                Files.log("מודל ההכתבה נטען ב-" + (System.currentTimeMillis() - t0) + "ms");
                listener.onState(State.READY);
            }
        });
    }

    /** מתחיל להקשיב. אם המודל עוד נטען - ההקשבה תתחיל מיד בסיום הטעינה. */
    void start(final boolean beep) {
        if (busy) return;
        busy = true;
        recording = true;
        worker.execute(new Runnable() {
            @Override public void run() { listen(beep); }
        });
    }

    /** עצירה ידנית: מסיים את ההקלטה, והטקסט הסופי יגיע ב-onFinal. */
    void stop() {
        recording = false;
    }

    /** תמלול קובץ WAV (16kHz מונו) - לבדיקה בלי מיקרופון. */
    void transcribe(final File wav) {
        if (busy) return;
        busy = true;
        worker.execute(new Runnable() {
            @Override public void run() {
                try {
                    if (!loaded) { listener.onError("מודל ההכתבה לא נטען"); return; }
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
            if (!loaded) { listener.onError("מודל ההכתבה עדיין לא מוכן"); return; }
            if (!recording) return;
            if (!Native.asrReset(handle)) { listener.onError("שגיאה במודל ההכתבה: " + Native.asrError()); return; }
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
            if (beep) beep();
            final LinkedBlockingQueue<short[]> q = new LinkedBlockingQueue<>();
            Thread mic = micThread(rec, q);
            listener.onState(State.LISTENING);
            mic.start();
            process(q);
        } finally {
            recording = false;
            busy = false;
            listener.onState(State.IDLE);
        }
    }

    private static void beep() {
        try {
            ToneGenerator tg = new ToneGenerator(AudioManager.STREAM_MUSIC, 60);
            tg.startTone(ToneGenerator.TONE_PROP_BEEP, 120);
            Thread.sleep(160);
            tg.release();
        } catch (Throwable ignored) {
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
                double noise = -1, peak = 0;
                try {
                    r.startRecording();
                    while (recording && count < max) {
                        short[] buf = new short[BUF];
                        int n = r.read(buf, 0, buf.length);
                        if (n < 0) { Files.log("שגיאת קריאה מהמיקרופון: " + n); break; }
                        if (n == 0) continue;
                        q.put(n == buf.length ? buf : Arrays.copyOf(buf, n));
                        count++;
                        double rms = rms(buf, n);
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
                        if (!manual && speech && silent >= end) break;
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

    private void process(LinkedBlockingQueue<short[]> q) {
        int shown = -1;
        long samples = 0;
        boolean stopped = false;
        try {
            while (true) {
                short[] pcm = q.take();
                boolean fin = pcm == END;
                samples += pcm.length;
                if (fin && !stopped) {
                    stopped = true;
                    listener.onState(State.PROCESSING);
                }
                if (!Native.asrAccept(handle, fin ? null : pcm, fin ? 0 : pcm.length, fin)) {
                    listener.onError("שגיאה בזיהוי: " + Native.asrError());
                    return;
                }
                int[] t = Native.asrTokens(handle);
                if (t.length != shown) {
                    shown = t.length;
                    listener.onPartial(tokens.text(t));
                }
                if (fin) break;
            }
        } catch (InterruptedException e) {
            return;
        }
        long[] st = Native.asrStats(handle);
        double sec = samples / (double) SR;
        Files.log(String.format(Locale.ROOT, "הכתבה: %.1fs שמע, encoder %dms, מאפיינים %dms, RTF %.2f",
                sec, st[1], st[4], (st[1] + st[2] + st[4]) / 1000.0 / Math.max(sec + 1.5, 0.01)));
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
