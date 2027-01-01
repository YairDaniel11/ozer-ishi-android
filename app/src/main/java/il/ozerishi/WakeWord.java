package il.ozerishi;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Build;
import android.os.IBinder;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * מילת הפעלה ("עוזר"): שירות רקע שמקשיב כל הזמן, ומעביר למודל ההכתבה רק קטעים שיש בהם דיבור
 * (לפי עוצמה). כשהמודל שומע את מילת ההפעלה - העוזר נפתח במצב הקשבה.
 * בכל גרסה מאנדרואיד 4.4 (30.12.2026, לבקשת המשתמש; קודם 7, ולפני כן 8) ורק כשהמשתמש מפעיל (כבוי כברירת מחדל): ב-Qin ובמכשירים
 * חלשים זה מרוקן את הסוללה ותופס את המעבד. עד אנדרואיד 9 רק אפליקציה אחת יכולה להקליט, ולכן שם משחררים את
 * המיקרופון בזמן שיחה, ואומרים את זה לפני ההפעלה. כשהמסך של העוזר פתוח, השירות לא מקשיב (שם יש מיקרופון משלו).
 * המודל נטען כאן במופע נפרד (כ-100MB) ומשוחרר בזמן שהעוזר פתוח.
 */
public class WakeWord extends Service {

    static final String DEFAULT_PHRASE = "עוזר";
    private static final String CHANNEL = "wake";
    private static final int ID = 7301;
    private static final int SR = 16000, CHUNK = 1600; // 0.1 שניה
    private static final int PRE = 3;          // 0.3 שניה לפני תחילת הדיבור
    private static final int END_SILENCE = 6;  // 0.6 שניה שקט מסיימת קטע
    private static final int MAX_CHUNKS = 30;  // קטע של 3 שניות לכל היותר

    private volatile boolean running;
    private Thread thread;

    static boolean supported() {
        return true; // minSdk 19: ההתראה, ההרשאה והפעלת השירות מותאמות לגרסה
    }

    /** עד אנדרואיד 9 המיקרופון נתון לאפליקציה אחת: כל עוד מקשיבים, אחרות לא יכולות להקליט. */
    static boolean blocksOthers() {
        return Build.VERSION.SDK_INT < 29;
    }

    /** האם יש שיחה (רגילה או באינטרנט) לפי מצב השמע. */
    static boolean inCall(int mode) {
        return mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION || mode == AudioManager.MODE_RINGTONE;
    }

    /** מפעיל/עוצר לפי ההגדרה. לקרוא כשהאפליקציה בחזית (אנדרואיד 14 לא מתיר להפעיל מיקרופון מהרקע). */
    static void apply(Context c) {
        if (!supported()) return;
        Intent i = new Intent(c, WakeWord.class);
        try {
            if (Prefs.wakeWord(c)
                    && c.checkCallingOrSelfPermission(android.Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                if (Build.VERSION.SDK_INT >= 26) c.startForegroundService(i);
                else c.startService(i);
            } else {
                c.stopService(i);
            }
        } catch (Throwable t) {
            Files.log("מילת הפעלה: " + t);
        }
    }

    /**
     * האם הטקסט שזוהה מכיל את מילת ההפעלה כמילה (או כמה מילים) שלמה. עם ה/ו לפניה ("העוזר") - גם.
     * פונקציה טהורה (נבדקת ב-WakeWordTest).
     */
    static boolean heard(String text, String phrase) {
        if (text == null || phrase == null) return false;
        String t = " " + AssistantBase.normalize(text).replaceAll("[^א-תa-z0-9 ]", " ").replaceAll("\\s+", " ").trim() + " ";
        String p = AssistantBase.normalize(phrase).replaceAll("[^א-תa-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        if (p.length() < 2) return false;
        return t.contains(" " + p + " ") || t.contains(" ה" + p + " ") || t.contains(" ו" + p + " ")
                || t.contains(" היי " + p + " ") || opens(text, phrase); // normalize מקדים את "תפתח" למילה
    }

    /**
     * מילה שנשמעת כמעט כמו מילת ההפעלה, כשהיא נאמרה לבדה (31.12.2026: "עוזר" לבד הוכתב פעם "חוזר"). לא בתוך משפט:
     * שם "הוא חוזר" הוא פשוט "חוזר". האות הראשונה, ואותיות שנשמעות דומה (ז ס צ ש), יכולות להתחלף.
     */
    static boolean near(String text, String phrase) {
        if (text == null || phrase == null) return false;
        String t = AssistantBase.normalize(text).replaceAll("[^א-ת ]", " ").trim().replaceAll("\\s+", " ");
        String p = AssistantBase.normalize(phrase).replaceAll("[^א-ת ]", " ").trim().replaceAll("\\s+", " ");
        if (p.length() < 4 || t.split(" ").length > p.split(" ").length + 1) return false;
        return sound(t).equals(sound(p));
    }

    private static String sound(String s) {
        return s.replace(" ", "").replaceAll("[חעהא]", "א").replaceAll("[סצץש]", "ז").replaceAll("^א+", "א");
    }

    /** רק מילת ההפעלה, בלי עוד מילים לידה ("עוזר", "עוזר עוזר"). */
    static boolean alone(String text, String phrase) {
        String t = " " + AssistantBase.normalize(text).replaceAll("[^א-תa-z0-9 ]", " ").replaceAll("\\s+", " ").trim().replace(" ", "  ") + " ";
        String p = AssistantBase.normalize(phrase).replaceAll("[^א-תa-z0-9 ]", " ").replaceAll("\\s+", " ").trim().replace(" ", "  ");
        return heard(text, phrase) && t.replaceAll(" (?:[הו]|היי  )?" + java.util.regex.Pattern.quote(p) + " ", " ").trim().isEmpty();
    }

    /** המשפט מתחיל במילה ("עוזר, תפתח את..."). "הוא עוזר לי" הוא דיבור רגיל. */
    static boolean opens(String text, String phrase) {
        String t = text.replaceAll("[^א-תa-z0-9 ]", " ").replaceAll("\\s+", " ").trim() + " ";
        String p = AssistantBase.normalize(phrase).replaceAll("[^א-תa-z0-9 ]", " ").replaceAll("\\s+", " ").trim();
        return p.length() > 1 && t.matches("(?:היי )?ה?" + java.util.regex.Pattern.quote(p) + " .+");
    }

    /**
     * 5 שניות (בעשיריות) אחרי דיבור אחר לידו: כנראה שיחה, ואז המילה צריכה להישמע גם בהעדפה רגילה. בלי זה היא נפתחה
     * משיחה ברקע (1.1.2027); על 12 דקות של דיבור רגיל: פעם אחת במקום שש.
     */
    private static final int TALK = 50;

    /** כמה מילים נשמעו בקטע. */
    static int words(String text) {
        String t = text == null ? "" : text.replaceAll("[^א-תa-zA-Z0-9 ]", " ").trim();
        return t.isEmpty() ? 0 : t.split("\\s+").length;
    }

    /**
     * ההעדפה למילת ההפעלה בפענוח. נמדד ב-31.12.2026 על המודל עצמו: ב-2.5 וסף 6- (עד 1.7) המילה לבדה כמעט לא זוהתה בקולות מדומים
     * (11 מתוך 72), וכאן ברובם, בלי שמשפטים רגילים יישמעו כמוה.
     */
    static final float BOOST = 3.8f, GATE = -9f;

    /**
     * סף דיבור לפי רעש הרקע: פי 2.2 מהרעש, ולפחות 200 (שקט בחדר כ-110-160 לפי היומן). עד 1.7 היה פי 3 ולפחות 250,
     * ומי שדיבר לא קרוב לטלפון לא עבר אותו.
     */
    static double threshold(double noise) {
        return Math.max(200, noise * 2.2);
    }

    /** המיקרופון פתוח אצל השירות עכשיו. */
    private static volatile boolean recording;
    /** מתי נשמעה המילה: עד שהעוזר נפתח ומקשיב לא חוזרים לתפוס את המיקרופון. */
    private static volatile long heardAt;
    /** פתיחת העוזר (ובטלפון חלש גם טעינת המודל) יכולה לקחת יותר מ-4 שניות, שהיו כאן עד 1.7. */
    private static final long HANDOVER_MS = 15000;

    /**
     * לפני כל הקלטה של העוזר: מחכה שהשירות ישחרר את המיקרופון (הוא רואה שהעוזר מקשיב ועוצר). עד אנדרואיד 9 רק מקליט
     * אחד יכול לעבוד, ובלי זה ההקשבה שנפתחה אחרי מילת ההפעלה נכשלה. לא מהתהליכון הראשי.
     */
    static void letGo() {
        long until = System.currentTimeMillis() + 2500;
        while (recording && System.currentTimeMillis() < until) sleep(20);
        if (recording) Files.log("מילת הפעלה: המיקרופון לא שוחרר בזמן");
    }

    @Override public void onCreate() {
        super.onCreate();
        Files.initLog(this);
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(ID, note(waiting(Prefs.wakePhrase(this))),
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE);
            } else {
                startForeground(ID, note(waiting(Prefs.wakePhrase(this))));
            }
        } catch (Throwable t) {
            Files.log("מילת הפעלה: השירות לא התחיל: " + t);
            stopSelf();
            return;
        }
        running = true;
        thread = new Thread(new Runnable() {
            @Override public void run() { loop(); }
        }, "wake-word");
        thread.setPriority(Thread.MIN_PRIORITY);
        thread.start();
    }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (!Prefs.wakeWord(this)) {
            stopSelf();
            return START_NOT_STICKY;
        }
        return START_STICKY;
    }

    @Override public void onDestroy() {
        running = false;
        if (thread != null) thread.interrupt();
        super.onDestroy();
    }

    @Override public IBinder onBind(Intent intent) {
        return null;
    }

    // ---------- ההקשבה ----------

    private long handle;
    private Recognizer.Tokens tokens;

    /** העוזר פתוח או מקשיב - לא נוגעים במיקרופון ומשחררים את המודל. */
    private boolean hold() {
        if (MainActivity.foreground || System.currentTimeMillis() - heardAt < HANDOVER_MS) return true;
        if (blocksOthers() && inCall(((AudioManager) getSystemService(Context.AUDIO_SERVICE)).getMode())) return true;
        Core core = Core.peek();
        return core != null && (core.recognizer.isRecording() || core.recognizer.inListenSession());
    }

    private void loop() {
        while (running) {
            if (hold()) {
                free();
                sleep(500);
                continue;
            }
            if (handle == 0 && !load()) {
                tell(false);
                sleep(60000); // המודל עוד לא מותקן / שגיאה - ננסה שוב בעוד דקה
                continue;
            }
            tell(true);
            recording = true;
            int r;
            try {
                r = listen();
            } finally {
                recording = false;
            }
            if (r == 1) {
                heardAt = System.currentTimeMillis();
                trigger();
            } else if (r < 0) {
                sleep(5000); // המיקרופון תפוס (שיחה, אפליקציה אחרת)
            }
        }
        free();
    }

    private Boolean told;

    /** ההתראה הקבועה אומרת אם באמת אפשר לקרוא לעוזר: בלי מודל ההכתבה היא כתבה "מקשיב" ושום דבר לא קרה. */
    private void tell(boolean works) {
        if (told != null && told == works) return;
        told = works;
        try {
            ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).notify(ID, note(works ? waiting(Prefs.wakePhrase(this))
                    : "מילת ההפעלה לא פועלת: אין מודל הכתבה"));
        } catch (Throwable t) {
            Files.log("מילת הפעלה: התראה: " + t);
        }
    }

    /** לא "מקשיב למילה": נקרא כאילו המילה כבר נשמעה והעוזר מקשיב לבקשה. */
    static String waiting(String phrase) {
        return "אומרים \"" + phrase + "\" והעוזר נפתח";
    }

    /** שני תהליכונים, כמו בהכתבה: בטלפון חלש פענוח של שנייה אחת לוקח יותר משנייה גם כך. */
    private static final int THREADS = Math.min(2, Runtime.getRuntime().availableProcessors());

    private boolean load() {
        long t0 = System.currentTimeMillis();
        try {
            File dir = ModelInstaller.dir(this);
            File tk = new File(dir, "tokens.txt");
            if (!tk.exists()) return false;
            tokens = Recognizer.Tokens.load(tk);
            long h = 0;
            ModelInstaller.Packed pk = ModelInstaller.packed(this);
            if (pk != null) h = Native.asrLoadApk(pk.apk, pk.off, pk.len, THREADS);
            if (h == 0) h = Native.asrLoad(dir.getAbsolutePath(), THREADS);
            if (h == 0) {
                Files.log("מילת הפעלה: טעינת המודל נכשלה: " + Native.asrError());
                return false;
            }
            handle = h;
            // העדפת מילת ההפעלה בפענוח (כמו העדפת השמות בהקשבה הרגילה)
            prefer(BOOST, GATE);
            Files.log("מילת הפעלה: מקשיב ל\"" + Prefs.wakePhrase(this) + "\". המודל נטען ב-" + (System.currentTimeMillis() - t0) + " אלפיות");
            return true;
        } catch (Throwable t) {
            Files.log("מילת הפעלה: " + Files.why(t));
            return false;
        }
    }

    private void prefer(float boost, float gate) {
        List<String> ph = new ArrayList<>();
        ph.add(Prefs.wakePhrase(this));
        int[][] enc = Hotwords.encode(ph, tokens, new int[1]);
        if (enc[1].length > 0) Native.asrSetHotwords(handle, enc[0], enc[1], tokens.starts(), boost, gate, Prefs.HOTWORDS_BEAM);
    }

    /** ליד המילה נשמעו עוד מילים: ההעדפה החזקה ממציאה אותה לפעמים בתחילת משפט, ולכן מפענחים שוב בהעדפה רגילה. */
    private boolean sure(List<short[]> seg, String phrase) {
        prefer(2.5f, -6f);
        try {
            Native.asrReset(handle);
            for (short[] x : seg) Native.asrAccept(handle, x, x.length, false);
            Native.asrAccept(handle, null, 0, true);
            return heard(tokens.text(Native.asrTokens(handle)), phrase);
        } finally {
            prefer(BOOST, GATE);
        }
    }

    private void free() {
        if (handle != 0) {
            try {
                Native.asrFree(handle);
            } catch (Throwable ignored) {
            }
            handle = 0;
        }
    }

    /**
     * קורא מהמיקרופון בתהליכון נפרד: בטלפון חלש הפענוח איטי מהדיבור, וכשהקריאה חיכתה לו אבד שמע והמילה נחתכה (עד טיוטה 151).
     * end = הקריאה נגמרה או נכשלה; lost = קטעים של עשירית שנייה שנזרקו כי הפענוח פיגר ביותר מ-15 שניות.
     */
    private static final class Mic extends Thread {
        final java.util.concurrent.LinkedBlockingDeque<short[]> queue = new java.util.concurrent.LinkedBlockingDeque<>(150);
        private final AudioRecord rec;
        volatile boolean stop, end;
        volatile int lost;

        Mic(AudioRecord r) {
            super("wake-mic");
            rec = r;
            setPriority(Thread.MAX_PRIORITY);
        }

        @Override public void run() {
            try {
                while (!stop) {
                    short[] b = new short[CHUNK];
                    int n = 0;
                    while (n < CHUNK) {
                        int k = rec.read(b, n, CHUNK - n);
                        if (k <= 0) return;
                        n += k;
                    }
                    while (!queue.offer(b)) {
                        queue.poll();
                        lost++;
                    }
                }
            } catch (Throwable t) {
                Files.log("מילת הפעלה: המיקרופון: " + t);
            } finally {
                end = true;
            }
        }
    }

    /** 1 = נשמעה מילת ההפעלה; 0 = צריך להמשיך (העוזר נפתח / השירות נעצר); -1 = המיקרופון לא נפתח. */
    private int listen() {
        int min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
        AudioRecord rec;
        try {
            rec = new AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR, AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT, Math.max(min, SR * 2 * 2));
            if (rec.getState() != AudioRecord.STATE_INITIALIZED) {
                rec.release();
                return -1;
            }
            rec.startRecording();
        } catch (Throwable t) {
            Files.log("מילת הפעלה: המיקרופון לא נפתח: " + t);
            return -1;
        }
        Mic mic = new Mic(rec);
        mic.start();
        String phrase = Prefs.wakePhrase(this);
        short[][] pre = new short[PRE][];
        int preN = 0;
        double noise = 150;
        boolean inSpeech = false;
        int silent = 0, chunks = 0, parts = 0;
        double low = 0, top = 0;
        List<short[]> seg = new ArrayList<>();
        StringBuilder missed = new StringBuilder();
        boolean mid = false; // אחרי 3 שניות של דיבור רצוף: לא מתחילים קטע באמצע משפט, עד הפסקה קצרה
        int quiet = 0;
        long clock = 0, talkAt = -TALK; // בעשיריות שנייה של שמע, לא בזמן השעון: בטלפון חלש הפענוח מפגר
        boolean talk = false;
        long work = 0; // זמן הפענוח של הקטע הנוכחי, ליומן
        try {
            while (running && !hold()) {
                short[] b = mic.queue.poll(500, java.util.concurrent.TimeUnit.MILLISECONDS);
                if (b == null) {
                    if (mic.end) return -1;
                    continue;
                }
                clock++;
                double rms = rms(b);
                boolean loud = rms > threshold(noise);
                if (mid) {
                    quiet = loud ? 0 : quiet + 1;
                    low = loud ? Math.min(low, rms) : low;
                    if (loud && ++chunks >= MAX_CHUNKS) {
                        noise = Math.max(noise, low);
                        chunks = 0;
                        low = Double.MAX_VALUE;
                    }
                    if (quiet < 2) continue;
                    mid = false;
                    preN = 0;
                }
                if (!inSpeech) {
                    if (!loud) {
                        noise = noise * 0.95 + rms * 0.05;
                        pre[preN % PRE] = b;
                        preN++;
                        continue;
                    }
                    inSpeech = true;
                    silent = 0;
                    chunks = 0;
                    parts++;
                    talk = clock - talkAt < TALK;
                    low = rms;
                    seg.clear();
                    work = 0;
                    // הפענוח בעדיפות רגילה: בעדיפות הנמוכה של ההמתנה התשובה הגיעה אחרי כמה שניות
                    Thread.currentThread().setPriority(Thread.NORM_PRIORITY);
                    Native.asrReset(handle);
                    for (int i = Math.max(0, preN - PRE); i < preN; i++) {
                        short[] p = pre[i % PRE];
                        if (p == null) continue;
                        seg.add(p);
                        Native.asrAccept(handle, p, p.length, false);
                    }
                }
                seg.add(b);
                long t0 = System.currentTimeMillis();
                Native.asrAccept(handle, b, b.length, false);
                work += System.currentTimeMillis() - t0;
                chunks++;
                low = Math.min(low, rms);
                top = Math.max(top, rms);
                silent = loud ? 0 : silent + 1;
                if (silent == 2 && !talk && alone(tokens.text(Native.asrTokens(handle)), phrase)) return found(seg, work, silent + mic.queue.size(), mic.lost, talk);
                if (silent >= END_SILENCE || chunks >= MAX_CHUNKS) {
                    t0 = System.currentTimeMillis();
                    Native.asrAccept(handle, null, 0, true);
                    work += System.currentTimeMillis() - t0;
                    String text = tokens.text(Native.asrTokens(handle));
                    boolean just = alone(text, phrase);
                    if (just && !talk || (just || opens(text, phrase)) && sure(seg, phrase))
                        return found(seg, work, silent + mic.queue.size(), mic.lost, talk);
                    // מי שחוזר על המילה כי היא לא נקלטה ("חוזר") לא נחשב לשיחה
                    if (words(text) > 0 && !near(text, phrase)) talkAt = clock;
                    Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
                    // ליומן רק מילה בודדת, כדי לדעת מה נשמע במקום מילת ההפעלה. משפטים שנאמרו ליד הטלפון לא נרשמים
                    int n1 = words(text);
                    if (missed.length() < 300) missed.append(missed.length() > 0 ? ", " : "").append(n1 == 1 ? "\"" + text.trim() + "\"" : n1 == 0 ? "כלום" : n1 + " מילים")
                            .append(String.format(java.util.Locale.ROOT, " (%.1f שנ', פענוח %.1f)", seg.size() / 10.0, work / 1000.0));
                    inSpeech = false;
                    preN = 0;
                    // 3 שניות בלי רגע שקט: זה רעש קבוע (מאוורר, רחוב), והסף עולה אליו
                    if (silent == 0) noise = Math.max(noise, low);
                    if (chunks >= MAX_CHUNKS) {
                        mid = true;
                        quiet = chunks = 0;
                        low = Double.MAX_VALUE;
                    }
                }
            }
            return 0;
        } catch (Throwable t) {
            Files.log("מילת הפעלה: " + Files.why(t));
            return -1;
        } finally {
            Thread.currentThread().setPriority(Thread.MIN_PRIORITY);
            if (parts > 0) Files.log(String.format(java.util.Locale.ROOT, "מילת הפעלה: %d קטעי דיבור, עוצמה עד %.0f, רעש %.0f", parts, top, noise)
                    + (missed.length() > 0 ? ". נשמע: " + missed : ""));
            if (mic.lost > 0) Files.log("מילת הפעלה: אבד שמע של " + mic.lost / 10.0 + " שניות");
            mic.stop = true;
            try {
                rec.stop();
            } catch (Throwable ignored) {
            }
            try {
                mic.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            rec.release();
        }
    }

    /** מדידה ליומן: אורך הקטע, זמן הפענוח, וכמה עבר מסוף הדיבור עד הזיהוי. */
    private static int found(List<short[]> seg, long work, int behind, int lost, boolean talk) {
        double top = 0;
        for (short[] x : seg) top = Math.max(top, rms(x));
        int chunks = seg.size();
        Files.log(String.format(java.util.Locale.ROOT, "מילת הפעלה: קטע של %.1f שניות, פענוח %.1f, מסוף הדיבור %.1f, אבד %.1f, עוצמה %.0f%s", chunks / 10.0, work / 1000.0, behind / 10.0, lost / 10.0, top, talk ? ", תוך כדי דיבור" : ""));
        return 1;
    }

    private static double rms(short[] b) {
        double s = 0;
        for (short v : b) s += (double) v * v;
        return Math.sqrt(s / b.length);
    }

    /** פותח את העוזר במצב הקשבה. ברקע באנדרואיד 10+ זה מותר רק לעוזר ברירת המחדל או עם "הצגה מעל אפליקציות". */
    private void trigger() {
        Files.log("מילת הפעלה: נשמעה");
        free(); // המודל של המסך הראשי ייטען במקומו
        Intent i = new Intent(this, MainActivity.class);
        i.setAction(Widget.ACTION_LISTEN).putExtra(EXTRA_WAKE, true);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        screenOn();
        // עוזר ברירת מחדל יש מאנדרואיד 5: ב-4.4 המחלקה לא נטענת, והעוזר קרס כאן ברגע שהמילה נשמעה (עד 1.6)
        if (Build.VERSION.SDK_INT >= 23 && AssistService.showSession()) return;
        boolean canOpen = Build.VERSION.SDK_INT < 29 || android.provider.Settings.canDrawOverlays(this);
        if (canOpen) {
            try {
                startActivity(i);
                return;
            } catch (Throwable t) {
                Files.log("מילת הפעלה: פתיחת העוזר נכשלה: " + t);
            }
        }
        // בלי הרשאה לפתוח מסך מהרקע: התראה בולטת, לחיצה עליה פותחת הקשבה
        try {
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            nm.notify(ID + 1, alert(i));
        } catch (Throwable t) {
            Files.log("מילת הפעלה: התראה: " + t);
        }
    }

    /** העוזר נפתח ממילת ההפעלה: נעילה בלי קוד נפתחת. */
    static final String EXTRA_WAKE = "wake";

    /** מסך כבוי: מדליקים, אחרת העוזר נפתח ומקשיב בלי שרואים. */
    @SuppressWarnings("deprecation")
    private void screenOn() {
        try {
            android.os.PowerManager pm = (android.os.PowerManager) getSystemService(Context.POWER_SERVICE);
            if (pm.isScreenOn()) return;
            pm.newWakeLock(android.os.PowerManager.SCREEN_BRIGHT_WAKE_LOCK | android.os.PowerManager.ACQUIRE_CAUSES_WAKEUP
                    | android.os.PowerManager.ON_AFTER_RELEASE, "ozerishi:wake").acquire(5000);
        } catch (Throwable t) {
            Files.log("מילת הפעלה: הדלקת המסך: " + t);
        }
    }

    /** FLAG_IMMUTABLE רק מאנדרואיד 6 (כמו ב-Background ו-Guard). */
    private static int pendingFlags() {
        int f = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) f |= PendingIntent.FLAG_IMMUTABLE;
        return f;
    }

    /** ערוץ התראה מאנדרואיד 8; לפני כן - עדיפות. */
    @SuppressWarnings("deprecation")
    private Notification.Builder builder(String channel, String name, boolean loud) {
        if (Build.VERSION.SDK_INT < 26) {
            Notification.Builder b = new Notification.Builder(this)
                    .setPriority(loud ? Notification.PRIORITY_HIGH : Notification.PRIORITY_LOW);
            return loud ? b.setDefaults(Notification.DEFAULT_ALL) : b;
        }
        NotificationChannel ch = new NotificationChannel(channel, name,
                loud ? NotificationManager.IMPORTANCE_HIGH : NotificationManager.IMPORTANCE_LOW);
        if (!loud) ch.setShowBadge(false);
        ((NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE)).createNotificationChannel(ch);
        return new Notification.Builder(this, channel);
    }

    private Notification note(String text) {
        Intent open = new Intent(this, MainActivity.class);
        open.setAction(Widget.ACTION_LISTEN);
        open.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return builder(CHANNEL, "מילת הפעלה", false)
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("עוזר אישי")
                .setContentText(text)
                .setOngoing(true)
                .setShowWhen(false)
                .setContentIntent(PendingIntent.getActivity(this, 20001, open,
                        pendingFlags()))
                .build();
    }

    private Notification alert(Intent listen) {
        Notification.Builder b = builder(CHANNEL + "_hit", "מילת הפעלה - נשמעה", true);
        if (Build.VERSION.SDK_INT >= 26) b.setTimeoutAfter(15000);
        return b
                .setSmallIcon(R.drawable.ic_notify)
                .setContentTitle("שמעתי \"" + Prefs.wakePhrase(this) + "\"")
                .setContentText("לחץ כדי לדבר")
                .setAutoCancel(true)
                .setContentIntent(PendingIntent.getActivity(this, 20002, listen,
                        pendingFlags()))
                .build();
    }

    private static void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
        }
    }
}
