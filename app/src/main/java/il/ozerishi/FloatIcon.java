package il.ozerishi;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.graphics.Point;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageView;

import java.util.HashSet;
import java.util.Set;

/**
 * אייקון צף: סמל העוזר בקצה המסך, מעל כל אפליקציה. לחיצה פותחת את העוזר, גרירה מעבירה אותו לכל מקום בצדדים.
 * למסכי מגע (מולטימדיה ברכב, טאבלט). {@link Background} מחזיק את התהליך בזיכרון כל עוד האייקון דולק.
 * מאנדרואיד 6 צריך אישור "הצגה מעל אפליקציות אחרות"; לפניו האישור ניתן בהתקנה.
 */
final class FloatIcon {
    private FloatIcon() { }

    static final int OFF = 0, OPEN = 1, LISTEN = 2;
    private static final int SIZE_DP = 56, EDGE_DP = 4;

    private static ImageView view;
    private static WindowManager.LayoutParams lp;
    private static boolean registered;
    /** מסכים של העוזר שמוצגים עכשיו: מעליהם האייקון מיותר. */
    private static final Set<Integer> shown = new HashSet<>();

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    static boolean on(Context c) {
        return Prefs.floatIcon(c) != OFF;
    }

    /** תהליכון ראשי: מציג או מסתיר לפי ההגדרה, האישור והמסך שמוצג. */
    static void apply(Context ctx) {
        Context c = ctx.getApplicationContext();
        if (on(c)) watch(c);
        if (on(c) && allowed(c) && shown.isEmpty()) show(c);
        else hide(c);
    }

    private static void watch(final Context c) {
        if (registered || !(c instanceof Application)) return;
        registered = true;
        ((Application) c).registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityResumed(Activity a) {
                if (a instanceof ReminderPopup) return; // חלונית קטנה: האפליקציה שמתחת עדיין מוצגת
                shown.add(System.identityHashCode(a));
                apply(c);
            }
            @Override public void onActivityPaused(Activity a) {
                shown.remove(System.identityHashCode(a));
                apply(c);
            }
            @Override public void onActivityCreated(Activity a, Bundle b) { }
            @Override public void onActivityStarted(Activity a) { }
            @Override public void onActivityStopped(Activity a) { }
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
    }

    private static WindowManager wm(Context c) {
        return (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
    }

    private static int dp(Context c, int v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    @SuppressWarnings("deprecation")
    private static void show(final Context c) {
        try {
            if (view != null) {
                place(c);
                wm(c).updateViewLayout(view, lp);
                return;
            }
            final int size = dp(c, SIZE_DP);
            lp = new WindowManager.LayoutParams(size, size,
                    Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                    PixelFormat.TRANSLUCENT);
            lp.gravity = Gravity.TOP | Gravity.LEFT;
            place(c);
            ImageView v = new ImageView(c);
            v.setImageDrawable(new Logo());
            v.setAlpha(0.88f);
            v.setContentDescription("פתיחת העוזר");
            v.setOnTouchListener(new Drag(c));
            v.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View x) { open(c); }
            });
            wm(c).addView(v, lp);
            view = v;
        } catch (Throwable t) {
            Files.log("אייקון צף: " + t);
            view = null;
        }
    }

    private static void hide(Context c) {
        if (view == null) return;
        try {
            wm(c).removeView(view);
        } catch (Throwable ignored) {
        }
        view = null;
    }

    private static void open(Context c) {
        Intent i = new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        i.setAction(Prefs.floatIcon(c) == LISTEN ? Widget.ACTION_LISTEN : Intent.ACTION_MAIN);
        try {
            c.startActivity(i);
        } catch (Throwable t) {
            Files.log("אייקון צף: " + t);
        }
    }

    // ---------- מקום ----------

    private static Point screen(Context c) {
        Point p = new Point();
        wm(c).getDefaultDisplay().getSize(p);
        return p;
    }

    /** המקום השמור הוא צד וגובה יחסי, כדי שיתאים גם אחרי סיבוב המסך. */
    private static void place(Context c) {
        Point s = screen(c);
        int[] xy = position(Prefs.floatIconPos(c), s.x, s.y, dp(c, SIZE_DP), dp(c, EDGE_DP));
        lp.x = xy[0];
        lp.y = xy[1];
    }

    /** pos = "L0.5": צד וגובה (0 למעלה, 1 למטה). ברירת מחדל: הפינה השמאלית התחתונה. */
    static int[] position(String pos, int w, int h, int size, int edge) {
        boolean right = pos != null && pos.startsWith("R");
        float f = 1f;
        try {
            f = Float.parseFloat(pos.substring(1));
        } catch (RuntimeException ignored) {
            // אין מקום שמור, או שהוא פגום
        }
        if (!(f >= 0f)) f = 0f;
        if (f > 1f) f = 1f;
        int room = Math.max(0, h - size - 2 * edge);
        return new int[]{right ? Math.max(0, w - size - edge) : edge, edge + Math.round(room * f)};
    }

    /** ההפך: מהמקום שבו שחררו את האצבע. */
    static String saved(int x, int y, int w, int h, int size, int edge) {
        int room = Math.max(1, h - size - 2 * edge);
        float f = Math.max(0f, Math.min(1f, (y - edge) / (float) room));
        return (x + size / 2 > w / 2 ? "R" : "L") + Math.round(f * 1000) / 1000f;
    }

    private static final class Drag implements View.OnTouchListener {
        private final Context c;
        private final int slop;
        private float x0, y0;
        private int sx, sy;
        private boolean moving;

        Drag(Context c) {
            this.c = c;
            slop = ViewConfiguration.get(c).getScaledTouchSlop();
        }

        @Override public boolean onTouch(View v, MotionEvent e) {
            switch (e.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    x0 = e.getRawX();
                    y0 = e.getRawY();
                    sx = lp.x;
                    sy = lp.y;
                    moving = false;
                    v.setAlpha(1f);
                    return true;
                case MotionEvent.ACTION_MOVE: {
                    float dx = e.getRawX() - x0, dy = e.getRawY() - y0;
                    if (!moving && Math.abs(dx) < slop && Math.abs(dy) < slop) return true;
                    moving = true;
                    Point s = screen(c);
                    lp.x = Math.max(0, Math.min(s.x - v.getWidth(), sx + Math.round(dx)));
                    lp.y = Math.max(0, Math.min(s.y - v.getHeight(), sy + Math.round(dy)));
                    update(v);
                    return true;
                }
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    v.setAlpha(0.88f);
                    if (moving) {
                        Point s = screen(c);
                        Prefs.setFloatIconPos(c, saved(lp.x, lp.y, s.x, s.y, dp(c, SIZE_DP), dp(c, EDGE_DP)));
                        place(c);
                        update(v);
                    } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                        v.performClick();
                    }
                    return true;
                default:
                    return false;
            }
        }

        private void update(View v) {
            try {
                wm(c).updateViewLayout(v, lp);
            } catch (Throwable ignored) {
                // האייקון הוסר באמצע הגרירה
            }
        }
    }
}
