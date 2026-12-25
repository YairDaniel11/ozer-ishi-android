package il.ozerishi;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.media.MediaScannerConnection;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.FileOutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** צילום תמונה בלי מסך מצלמה (Camera הישן - עובד מ-4.4 ועד היום), הקלטה קולית והשמעה. */
@SuppressWarnings("deprecation")
final class Capture {
    private Capture() { }

    interface Done {
        /** file = null בכישלון (ואז error מתאר). נקרא בתהליכון הראשי. */
        void done(File file, String error);
    }

    private static final Handler main = new Handler(Looper.getMainLooper());

    private static String stamp() {
        return new SimpleDateFormat("yyyyMMdd_HHmmss", Locale.ROOT).format(new Date());
    }

    // ---------- תמונות ----------

    /** תיקיית התמונות: DCIM/Ozer (מופיע בגלריה), ואם אין גישה - Ozer/photos. */
    static File photoDir(Context c) {
        File d = new File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM), "Ozer");
        if ((d.isDirectory() || d.mkdirs()) && d.canWrite()) return d;
        d = new File(Files.dataDir(c), "photos");
        d.mkdirs();
        return d;
    }

    static boolean hasCamera(boolean front) {
        return cameraId(front) >= 0;
    }

    private static int cameraId(boolean front) {
        int want = front ? android.hardware.Camera.CameraInfo.CAMERA_FACING_FRONT : android.hardware.Camera.CameraInfo.CAMERA_FACING_BACK;
        android.hardware.Camera.CameraInfo info = new android.hardware.Camera.CameraInfo();
        int n = android.hardware.Camera.getNumberOfCameras();
        for (int i = 0; i < n; i++) {
            android.hardware.Camera.getCameraInfo(i, info);
            if (info.facing == want) return i;
        }
        return front ? -1 : (n > 0 ? 0 : -1);
    }

    private static boolean busy;

    /** מצלם תמונה ושומר JPEG. לקרוא מהתהליכון הראשי. דורש הרשאת מצלמה. */
    static void photo(final Context ctx, boolean front, final Done cb) {
        if (busy) {
            cb.done(null, "כבר מצלם...");
            return;
        }
        final int id = cameraId(front);
        if (id < 0) {
            cb.done(null, front ? "אין מצלמה קדמית במכשיר." : "אין מצלמה במכשיר.");
            return;
        }
        final android.hardware.Camera cam;
        try {
            cam = android.hardware.Camera.open(id);
        } catch (Throwable t) {
            cb.done(null, "המצלמה תפוסה או לא זמינה.");
            return;
        }
        busy = true;
        final SurfaceTexture st = new SurfaceTexture(10);
        final boolean[] finished = {false};
        final Runnable[] timeout = new Runnable[1];
        final Done finish = new Done() {
            @Override public void done(File f, String err) {
                if (finished[0]) return;
                finished[0] = true;
                busy = false;
                main.removeCallbacks(timeout[0]);
                try {
                    cam.stopPreview();
                } catch (Throwable ignored) {
                }
                cam.release();
                st.release();
                if (f != null) MediaScannerConnection.scanFile(ctx, new String[]{f.getAbsolutePath()}, new String[]{"image/jpeg"}, null);
                cb.done(f, err);
            }
        };
        timeout[0] = new Runnable() {
            @Override public void run() { finish.done(null, "הצילום לא הסתיים בזמן."); }
        };
        main.postDelayed(timeout[0], 15000);
        try {
            android.hardware.Camera.CameraInfo info = new android.hardware.Camera.CameraInfo();
            android.hardware.Camera.getCameraInfo(id, info);
            android.hardware.Camera.Parameters p = cam.getParameters();
            // הגודל הגדול ביותר עד כ-5 מגה-פיקסל (זיכרון מוגבל במכשירים קטנים)
            android.hardware.Camera.Size best = null;
            for (android.hardware.Camera.Size s : p.getSupportedPictureSizes()) {
                long px = (long) s.width * s.height;
                if (px > 5200000) continue;
                if (best == null || px > (long) best.width * best.height) best = s;
            }
            if (best != null) p.setPictureSize(best.width, best.height);
            p.setRotation(info.orientation); // תמונה ישרה כשהטלפון מוחזק לאורך
            p.setJpegQuality(90);
            List<String> fm = p.getSupportedFocusModes();
            final boolean af = fm != null && fm.contains(android.hardware.Camera.Parameters.FOCUS_MODE_AUTO);
            if (af) p.setFocusMode(android.hardware.Camera.Parameters.FOCUS_MODE_AUTO);
            List<String> flash = p.getSupportedFlashModes();
            if (flash != null && flash.contains(android.hardware.Camera.Parameters.FLASH_MODE_AUTO)) {
                p.setFlashMode(android.hardware.Camera.Parameters.FLASH_MODE_AUTO);
            }
            cam.setParameters(p);
            cam.setPreviewTexture(st);
            cam.startPreview();
            final android.hardware.Camera.PictureCallback jpeg = new android.hardware.Camera.PictureCallback() {
                @Override public void onPictureTaken(byte[] data, android.hardware.Camera c) {
                    File f = new File(photoDir(ctx), "IMG_" + stamp() + ".jpg");
                    try {
                        FileOutputStream out = new FileOutputStream(f);
                        try {
                            out.write(data);
                        } finally {
                            out.close();
                        }
                        finish.done(f, null);
                    } catch (Throwable t) {
                        // אולי אין הרשאה ל-DCIM - ננסה את תיקיית העוזר
                        File alt = new File(Files.dataDir(ctx), "photos");
                        alt.mkdirs();
                        File f2 = new File(alt, f.getName());
                        try {
                            FileOutputStream out = new FileOutputStream(f2);
                            try {
                                out.write(data);
                            } finally {
                                out.close();
                            }
                            finish.done(f2, null);
                        } catch (Throwable t2) {
                            finish.done(null, "לא הצלחתי לשמור את התמונה: " + Files.why(t2));
                        }
                    }
                }
            };
            final Runnable shoot = new Runnable() {
                @Override public void run() {
                    try {
                        cam.takePicture(null, null, jpeg);
                    } catch (Throwable t) {
                        finish.done(null, "הצילום נכשל.");
                    }
                }
            };
            // רגע לחשיפה ולאיזון לבן, ואז מיקוד (אם יש) וצילום
            main.postDelayed(new Runnable() {
                @Override public void run() {
                    if (finished[0]) return;
                    if (!af) {
                        shoot.run();
                        return;
                    }
                    try {
                        cam.autoFocus(new android.hardware.Camera.AutoFocusCallback() {
                            @Override public void onAutoFocus(boolean ok, android.hardware.Camera c) { shoot.run(); }
                        });
                    } catch (Throwable t) {
                        shoot.run();
                    }
                }
            }, 900);
        } catch (Throwable t) {
            Files.log("שגיאת מצלמה: " + t);
            finish.done(null, "המצלמה לא נפתחה.");
        }
    }

    static File lastPhoto(Context c) {
        return newest(photoDir(c), ".jpg");
    }

    // ---------- הקלטה קולית ----------

    private static MediaRecorder recorder;
    private static File recording;
    private static long recStart;

    static File memoDir(Context c) {
        File d = new File(Files.dataDir(c), "recordings");
        d.mkdirs();
        return d;
    }

    static boolean isRecording() {
        return recorder != null;
    }

    /** מתחיל הקלטה (AAC בקובץ m4a). מחזיר null בהצלחה או הודעת שגיאה. */
    static synchronized String startMemo(Context c) {
        if (recorder != null) return null;
        File f = new File(memoDir(c), "הקלטה_" + stamp() + ".m4a");
        MediaRecorder r = new MediaRecorder();
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC);
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
            r.setAudioChannels(1);
            r.setAudioSamplingRate(22050);
            r.setAudioEncodingBitRate(48000);
            r.setMaxDuration(60 * 60 * 1000);
            r.setOutputFile(f.getAbsolutePath());
            r.prepare();
            r.start();
        } catch (Throwable t) {
            r.release();
            f.delete();
            Files.log("ההקלטה נכשלה: " + t);
            return "לא הצלחתי להתחיל להקליט (אולי המיקרופון תפוס).";
        }
        recorder = r;
        recording = f;
        recStart = System.currentTimeMillis();
        return null;
    }

    /** עוצר ומחזיר את הקובץ (או null אם לא הקליט). */
    static synchronized File stopMemo() {
        if (recorder == null) return null;
        File f = recording;
        try {
            recorder.stop();
        } catch (Throwable t) {
            // הקלטה קצרה מדי - או שכבר נעצרה לבד בסוף הזמן המרבי (ואז הקובץ תקין)
            if (f != null && f.length() < 2000) {
                f.delete();
                f = null;
            }
        }
        recorder.release();
        recorder = null;
        recording = null;
        return f;
    }

    static long recordingSeconds() {
        return recorder == null ? 0 : (System.currentTimeMillis() - recStart) / 1000;
    }

    static File lastMemo(Context c) {
        List<File> l = memos(c, 1);
        return l.isEmpty() ? null : l.get(0);
    }

    /**
     * תיקיות ההקלטות: של העוזר (ושל המקליט הנלווה - אותה תיקייה, Ozer/recordings),
     * ו-/sdcard/recordings של המקליט המקורי של המכשיר.
     */
    static List<File> memoDirs(Context c) {
        List<File> dirs = new ArrayList<>();
        dirs.add(memoDir(c));
        File shared = new File(Environment.getExternalStorageDirectory(), "Ozer/recordings");
        File orig = new File(Environment.getExternalStorageDirectory(), "recordings");
        for (File d : new File[]{shared, orig}) {
            boolean dup = false;
            for (File x : dirs) dup |= x.getAbsolutePath().equals(d.getAbsolutePath());
            if (!dup && d.isDirectory()) dirs.add(d);
        }
        return dirs;
    }

    private static boolean isAudio(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        return n.endsWith(".m4a") || n.endsWith(".amr") || n.endsWith(".3gpp") || n.endsWith(".3gp") || n.endsWith(".wav")
                || n.endsWith(".aac") || n.endsWith(".ogg") || n.endsWith(".mp3");
    }

    static List<File> memos(Context c, int max) {
        List<File> all = new ArrayList<>();
        for (File d : memoDirs(c)) {
            File[] l = d.listFiles();
            if (l != null) for (File f : l) if (f.isFile() && isAudio(f.getName())) all.add(f);
        }
        java.util.Collections.sort(all, new Comparator<File>() {
            @Override public int compare(File a, File b) { return Long.compare(b.lastModified(), a.lastModified()); }
        });
        return all.size() > max ? new ArrayList<>(all.subList(0, max)) : all;
    }

    private static File newest(File dir, String ext) {
        File[] all = dir.listFiles();
        File best = null;
        if (all == null) return null;
        for (File f : all) {
            if (!f.getName().toLowerCase(Locale.ROOT).endsWith(ext)) continue;
            if (best == null || f.lastModified() > best.lastModified()) best = f;
        }
        return best;
    }

    // ---------- השמעה ----------

    private static MediaPlayer player;
    private static Context app;
    private static File now;
    private static AudioManager audio;
    private static boolean focused, focusPaused;

    /** פעם אחת בעליית העוזר: בלי זה אין החזקת מעבד ואין מיקוד שמע (כך גם בבדיקות). */
    static void init(Context c) {
        app = c.getApplicationContext();
        audio = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
    }

    /** מתנגן שיר (ולא הקלטה קולית): יש לו נגן במסך, והמקשים לא עוצרים אותו. */
    static boolean music() {
        File f = now;
        return f != null && !memo(f);
    }

    static boolean memo(File f) {
        return f.getName().startsWith("הקלטה") || f.getPath().contains("/Ozer/recordings/");
    }

    /** שם השיר שמתנגן: שם הקובץ, בלי הסיומת. */
    static String nowTitle() {
        File f = now;
        if (f == null) return "";
        String known = Phone.songName(f.getAbsolutePath());
        return known != null ? known : f.getName().replaceFirst("\\.[A-Za-z0-9]{2,5}$", "").replace('_', ' ').trim();
    }

    /** שיחה או נגן אחר לוקחים את השמע: משהים, וממשיכים רק מה שהושהה מכאן. הקראה: מנמיכים. */
    private static final AudioManager.OnAudioFocusChangeListener FOCUS = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) {
            synchronized (Capture.class) {
                if (player == null) return;
                try {
                    if (change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK) {
                        player.setVolume(0.3f, 0.3f);
                    } else if (change == AudioManager.AUDIOFOCUS_GAIN) {
                        player.setVolume(1, 1);
                        if (focusPaused) resume();
                    } else {
                        boolean on = !paused;
                        pause();
                        focusPaused = on && change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT;
                        if (change == AudioManager.AUDIOFOCUS_LOSS) focused = false;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    };

    private static void focus(boolean on) {
        if (audio == null || on == focused) return;
        try {
            if (on) focused = audio.requestAudioFocus(FOCUS, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN)
                    == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
            else {
                focused = false;
                audio.abandonAudioFocus(FOCUS);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void changed() {
        if (app != null) NowPlaying.changed();
    }

    /** מחזיר משך בשניות, או -1 בכישלון. */
    static synchronized int play(File f, final Runnable onEnd) {
        release();
        MediaPlayer p = new MediaPlayer();
        try {
            p.setDataSource(f.getAbsolutePath());
            p.prepare();
            p.setOnCompletionListener(new MediaPlayer.OnCompletionListener() {
                @Override public void onCompletion(MediaPlayer mp) {
                    synchronized (Capture.class) {
                        if (player != mp) return; // כבר הוחלף
                        release();
                    }
                    if (onEnd != null) onEnd.run();
                    synchronized (Capture.class) {
                        if (player == null) stopPlay();
                    }
                }
            });
            // מסך כבוי: בלי זה המעבר לשיר הבא מחכה עד שהטלפון מתעורר
            if (app != null) p.setWakeMode(app, android.os.PowerManager.PARTIAL_WAKE_LOCK);
            if (!memo(f)) focus(true);
            p.start();
            player = p;
            now = f;
            changed();
            return p.getDuration() / 1000;
        } catch (Throwable t) {
            p.release();
            Files.log("קובץ שלא מתנגן: " + f.getName() + " " + t);
            return -1;
        }
    }

    // ----- רשימת השמעה (אמן / תיקייה / כל השירים) -----
    private static List<File> list;
    /** הרשימה האחרונה, גם אחרי עצירה: "השיר הבא" ממשיך אותה (ניסיון 25.12.2026: "אין שיר נוסף" ברשימה של 45). */
    private static List<File> lastList;
    private static int listPos;
    private static Runnable listEnd;

    /** משמיע את files מהמקום from ואילך, אחד אחרי השני. קובץ פגום - מדלגים. מחזיר משך הראשון, או -1. */
    static synchronized int playList(final List<File> files, int from, final Runnable onEnd) {
        for (int i = from; i < files.size(); i++) {
            final int next = i + 1;
            int d = play(files.get(i), new Runnable() {
                @Override public void run() {
                    if (next < files.size() && playList(files, next, onEnd) >= 0) return;
                    if (onEnd != null) onEnd.run();
                }
            });
            if (d >= 0) {
                list = lastList = files;
                listPos = i;
                listEnd = onEnd;
                return d;
            }
        }
        stopPlay();
        return -1;
    }

    /** "השיר הבא": גם אחרי עצירה, ואחרי האחרון - הראשון. false = לא הייתה רשימה, או שיש בה שיר אחד (והוא ממשיך להתנגן). */
    static synchronized boolean next() {
        List<File> l = lastList;
        if (l == null || l.size() < 2) return false;
        return playList(l, listPos + 1 < l.size() ? listPos + 1 : 0, listEnd) >= 0 || playList(l, 0, listEnd) >= 0;
    }

    /** יש רשימה של כמה שירים להמשיך בה. */
    static synchronized boolean hasList() {
        return lastList != null && lastList.size() > 1;
    }

    static boolean isPlaying() {
        return player != null;
    }

    // efrul-port: skills - שיר קודם, השהיה והמשך
    private static boolean paused;

    static boolean isPaused() {
        return player != null && paused;
    }

    /** "השיר הקודם": אחרי 5 שניות של שיר (או בשיר הראשון) - מתחילת השיר. false = אין מה להשמיע. */
    static synchronized boolean prev() {
        List<File> l = lastList;
        if (player == null) {
            return l != null && l.size() > 1 && playList(l, Math.max(0, listPos - 1), listEnd) >= 0;
        }
        try {
            if (l == null || listPos == 0 || player.getCurrentPosition() > 5000) {
                player.seekTo(0);
                if (paused) resume();
                return true;
            }
        } catch (Throwable t) {
            return false;
        }
        return playList(l, listPos - 1, listEnd) >= 0;
    }

    static synchronized boolean pause() {
        focusPaused = false;
        if (player == null || paused) return false;
        try {
            player.pause();
            paused = true;
            changed();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static synchronized boolean resume() {
        focusPaused = false;
        if (player == null || !paused) return false;
        try {
            if (music()) focus(true);
            player.start();
            paused = false;
            changed();
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    static synchronized void stopPlay() {
        boolean was = player != null || now != null;
        release();
        list = null;
        now = null;
        focus(false);
        if (was) changed();
    }

    /** סוגר את הנגן בין שיר לשיר, בלי לוותר על השמע. */
    private static void release() {
        paused = false;
        focusPaused = false;
        if (player == null) return;
        try {
            player.stop();
        } catch (Throwable ignored) {
        }
        player.release();
        player = null;
    }

    /** "3 דקות ו-12 שניות" */
    static String duration(long sec) {
        if (sec < 60) return sec + " שניות";
        long m = sec / 60, s = sec % 60;
        return (m == 1 ? "דקה" : m + " דקות") + (s > 0 ? " ו-" + s + " שניות" : "");
    }

    /** כתובת content:// לצפייה/שיתוף (סורק את הקובץ אם צריך). נקרא ב-cb בתהליכון הראשי. */
    interface OnUri {
        void uri(Uri u);
    }

    static void contentUri(Context c, File f, String mime, final OnUri cb) {
        MediaScannerConnection.scanFile(c, new String[]{f.getAbsolutePath()}, new String[]{mime},
                new MediaScannerConnection.OnScanCompletedListener() {
                    @Override public void onScanCompleted(String path, final Uri uri) {
                        main.post(new Runnable() {
                            @Override public void run() { cb.uri(uri); }
                        });
                    }
                });
    }
}
