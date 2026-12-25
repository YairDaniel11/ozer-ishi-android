package il.ozerishi;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;

/**
 * מה מתנגן עכשיו, ואיך עוצרים: שיר שהעוזר משמיע בעצמו (Capture), או שיר בנגן אחר - שהעוזר פתח, או שהמשתמש פתח לבד.
 * המסך הראשי מציג לפי זה נגן קטן, ו-Background מחזיק התראה עם כפתורים כל עוד מתנגן משהו שהעוזר הפעיל (23.12.2026:
 * "אם אני יוצא מהעוזר הוא ממשיך להשמיע, ואין לי איך לעצור").
 * תהליכון ראשי, חוץ מ-outside.
 */
final class NowPlaying {
    private NowPlaying() { }

    static final int NONE = 0, INSIDE = 1, OUTSIDE = 2;
    static final String STOP = "il.ozerishi.play.STOP", TOGGLE = "il.ozerishi.play.TOGGLE", NEXT = "il.ozerishi.play.NEXT";
    /** שם השיר או הרשימה, על ה-Intent שנשלח לנגן. */
    static final String EXTRA_TITLE = "il.ozerishi.title";
    /** כמה זמן נגן שהעוזר פתח נחשב "מתנגן" לפני שנשמע ממנו משהו (פתיחה של נגן בטלפון איטי). */
    private static final long GRACE_MS = 15000;
    /** שיר שהושהה מכאן בנגן אחר נשאר עם כפתור "המשך". */
    private static final long PAUSED_MS = 10 * 60 * 1000L;

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    /** הנגן שהעוזר פתח, שמו ומה ביקשו ממנו. */
    private static String pkg, app, title;
    private static boolean list;
    private static long openedAt, pausedAt;
    private static boolean heard;
    private static int shown = NONE;
    private static Runnable screen;
    private static Context ctx;

    /** המסך הראשי בחזית (r מצייר את הנגן), או null כשיצא. */
    static void screen(Context c, Runnable r) {
        ctx = c.getApplicationContext();
        screen = r;
        MAIN.removeCallbacks(TICK);
        if (r != null) MAIN.post(TICK);
        else if (shown != NONE) MAIN.postDelayed(TICK, 2000);
    }

    /** שיר או רשימה נשלחו לנגן אחר. */
    static void opened(Context c, String player, String what, boolean playlist) {
        ctx = c.getApplicationContext();
        pkg = player;
        app = label(ctx, player);
        title = what;
        list = playlist;
        heard = false;
        pausedAt = 0;
        openedAt = System.currentTimeMillis();
        Capture.stopPlay();
        changed();
    }

    static int state() {
        try {
            if (Capture.isPlaying() && Capture.music()) return INSIDE;
            if (ctx == null) return NONE;
            long now = System.currentTimeMillis();
            if (active()) return OUTSIDE;
            if (pausedAt > 0 && now - pausedAt < PAUSED_MS) return OUTSIDE;
            if (pkg != null && !heard && now - openedAt < GRACE_MS) return OUTSIDE;
        } catch (Throwable ignored) {
            // אין שירות שמע
        }
        return NONE;
    }

    /** מוזיקה נשמעת עכשיו מאפליקציה אחרת (לא ההקראה ולא ההקלטות של העוזר). */
    private static boolean active() {
        if (Capture.isPlaying() || Core.speaking()) return false; // ההקראה והצלילים של העוזר הם באותו ערוץ
        AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        return am != null && am.isMusicActive();
    }

    /** נגן אחר מנגן, או הושהה מכאן (לבקשות "עצור", "השיר הבא", "תמשיך"). */
    static boolean outside() {
        return state() == OUTSIDE;
    }

    static boolean paused() {
        return state() == INSIDE ? Capture.isPaused() : pausedAt > 0;
    }

    /** להחזיק התראה: מה שהעוזר עצמו משמיע או פתח. */
    static boolean notified() {
        int s = state();
        return s == INSIDE || s == OUTSIDE && pkg != null;
    }

    /** השורה של הנגן: שם השיר, ובנגן אחר - גם שמו. */
    static String line() {
        if (state() == INSIDE) return Capture.nowTitle();
        if (pkg == null) return "מוזיקה מתנגנת באפליקציה אחרת";
        return title == null || title.length() == 0 ? app : title;
    }

    private static String where() {
        return state() == INSIDE ? (paused() ? "מושהה" : "מתנגן בעוזר") : (paused() ? "מושהה ב" : "ב") + (app == null ? "נגן" : app);
    }

    /** משהו השתנה (התחיל, הושהה, נעצר, שיר הבא). מכל תהליכון. */
    static void changed() {
        MAIN.removeCallbacks(TICK);
        MAIN.post(TICK);
    }

    private static final Runnable TICK = new Runnable() {
        @Override public void run() {
            if (ctx == null) return;
            boolean on = false;
            try {
                on = active();
            } catch (Throwable ignored) {
            }
            if (on) {
                heard = true;
                pausedAt = 0;
            } else if (pkg != null && list && !heard && System.currentTimeMillis() - openedAt > GRACE_MS && !Capture.isPlaying()) {
                // הרשימה לא התנגנה: בפעם הבאה פותחים בנגן הזה את השיר הראשון
                Files.log("הנגן " + pkg + " לא השמיע את הרשימה");
                Prefs.setListsFail(ctx, pkg);
                pkg = null;
            }
            int s = state();
            if (s != OUTSIDE) pkg = null;
            if (s != shown || s == INSIDE) Background.apply(ctx);
            else if (notified()) Background.refresh();
            shown = s;
            if (screen != null) screen.run();
            MAIN.removeCallbacks(this);
            if (screen != null || s == OUTSIDE) MAIN.postDelayed(this, screen != null ? 2000 : 5000);
        }
    };

    // ---------- פעולות ----------

    /** בקשה בקול או בהקלדה על נגן אחר (AssistantPhone.PLAY_EXT_*). העצירה היא השהיה, כדי ש"תמשיך" יעבוד. */
    static void ask(Context c, String what) {
        ctx = c.getApplicationContext();
        if (AssistantPhone.PLAY_EXT_PREV.equals(what)) {
            key(KeyEvent.KEYCODE_MEDIA_PREVIOUS);
            changed();
            return;
        }
        if (AssistantPhone.PLAY_EXT_RESUME.equals(what)) pausedAt = System.currentTimeMillis();
        else if (AssistantPhone.PLAY_EXT_PAUSE.equals(what)) pausedAt = 0;
        act(c, AssistantPhone.PLAY_EXT_NEXT.equals(what) ? NEXT : TOGGLE);
    }

    /** STOP / TOGGLE / NEXT, מהנגן שבמסך, מההתראה או מבקשה. */
    static void act(Context c, String what) {
        ctx = c.getApplicationContext();
        int s = state();
        if (s == INSIDE) {
            if (STOP.equals(what)) Capture.stopPlay();
            else if (NEXT.equals(what)) {
                if (!Capture.next()) toast("זה השיר היחיד ברשימה");
            } else if (Capture.isPaused()) Capture.resume();
            else Capture.pause();
            changed();
            return;
        }
        if (NEXT.equals(what)) {
            key(KeyEvent.KEYCODE_MEDIA_NEXT);
        } else if (TOGGLE.equals(what) && pausedAt > 0) {
            pausedAt = 0;
            heard = false;
            openedAt = System.currentTimeMillis();
            play(0);
        } else {
            boolean keep = TOGGLE.equals(what);
            pausedAt = keep ? System.currentTimeMillis() : 0;
            pause(0, keep);
        }
        AssistantPhone.externalMusicAt = 0;
        changed();
    }

    /** ממשיך בנגן אחר; נגן שלא מכיר "נגן" מקבל את המקש המשותף. */
    private static void play(final int step) {
        key(step == 0 ? KeyEvent.KEYCODE_MEDIA_PLAY : KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        if (step > 0) return;
        MAIN.postDelayed(new Runnable() {
            @Override public void run() { if (!active()) play(1); }
        }, 1500);
    }

    private static final AudioManager.OnAudioFocusChangeListener FOCUS = new AudioManager.OnAudioFocusChangeListener() {
        @Override public void onAudioFocusChange(int change) { }
    };

    /**
     * עוצר נגן אחר ובודק שבאמת השתתק: מקש "השהה", המקש המשותף, ולבסוף לקיחת השמע (כל נגן תקין נעצר).
     * נגן שלא מקבל אף אחד מהם - אומרים את זה ופותחים אותו.
     */
    private static void pause(final int step, final boolean keep) {
        final AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
        if (step == 0) key(KeyEvent.KEYCODE_MEDIA_PAUSE);
        else if (step == 1) key(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE);
        else if (step == 2) am.requestAudioFocus(FOCUS, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
        else {
            am.abandonAudioFocus(FOCUS);
            pausedAt = 0;
            Files.log("הנגן לא נעצר: " + pkg);
            toast((app == null ? "הנגן" : app) + " לא נעצר מכאן");
            Intent i = pkg == null ? null : ctx.getPackageManager().getLaunchIntentForPackage(pkg);
            try {
                if (i != null) ctx.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            } catch (Throwable ignored) {
            }
            changed();
            return;
        }
        MAIN.postDelayed(new Runnable() {
            @Override public void run() {
                if (active()) {
                    pause(step + 1, keep);
                    return;
                }
                if (step == 2) am.abandonAudioFocus(FOCUS);
                if (!keep) pkg = null;
                changed();
            }
        }, 1500);
    }

    private static void key(int code) {
        try {
            AudioManager am = (AudioManager) ctx.getSystemService(Context.AUDIO_SERVICE);
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, code));
            am.dispatchMediaKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, code));
        } catch (Throwable t) {
            Files.log("מקש מדיה נכשל: " + t);
        }
    }

    private static void toast(String s) {
        android.widget.Toast.makeText(ctx, s, android.widget.Toast.LENGTH_SHORT).show();
    }

    static String label(Context c, String p) {
        try {
            android.content.pm.PackageManager pm = c.getPackageManager();
            return String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(p, 0)));
        } catch (Throwable t) {
            return "הנגן";
        }
    }

    /** הטקסט והכפתורים של ההתראה הקבועה. לחיצה עליה פותחת את העוזר, בלי הקשבה. */
    @SuppressWarnings("deprecation")
    static void fill(Context c, Notification.Builder b) {
        b.setContentTitle(line()).setContentText(where());
        b.addAction(R.drawable.ic_stop, "עצור", action(c, STOP, 1));
        b.addAction(0, paused() ? "המשך" : "השהה", action(c, TOGGLE, 2));
        b.addAction(0, "הבא", action(c, NEXT, 3));
    }

    private static PendingIntent action(Context c, String a, int id) {
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getService(c, 20010 + id, new Intent(c, Background.class).setAction(a), flags);
    }
}
