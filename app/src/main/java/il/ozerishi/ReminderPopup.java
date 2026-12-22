package il.ozerishi;

import android.app.NotificationManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.animation.Animation;
import android.view.animation.RotateAnimation;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * תזכורת שהגיע זמנה בחלונית קטנה עם פעמון, בראש המסך, מעל האפליקציה הפתוחה (ניווט, מוזיקה) - במקום לפתוח
 * את כל העוזר. חלון צף ולא Activity: כך היא נשארת גם כשעוברים מסך באפליקציה שמתחת, ומגע מחוץ לה ממשיך לעבוד שם.
 * צריך את האישור "הצגה מעל אפליקציות אחרות" (לפני אנדרואיד 6 הוא ניתן בהתקנה); בלעדיו - התראה, והעוזר נפתח כמו קודם.
 * במכשיר מקשים החלונית מקבלת את המקשים: המיקוד על "סגירה", חץ ל"עוד 10 דקות", וחזור סוגר. במסך מגע - לא, כדי לא לגעת בניווט.
 * הצליל עצמו מגיע מההתראה (Reminders.Receiver), ואחריו ההקראה.
 */
final class ReminderPopup {
    static final int SNOOZE_MIN = 10;

    private static ReminderPopup open;

    private final Context c;
    private final Ui ui;
    private final LinearLayout box;
    private final LinearLayout texts;
    private final Bell bell;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final List<Integer> ids = new ArrayList<>();
    private final List<String> shown = new ArrayList<>();
    private boolean spoke;

    static boolean on(Context c) {
        return Prefs.reminderShow(c) == 1 && FloatIcon.allowed(c);
    }

    /** תהליכון ראשי. חלונית פתוחה - התזכורת מצטרפת אליה. false = לא הוצגה. */
    static boolean show(Context ctx, int id, String text, boolean sample) {
        Context c = ctx.getApplicationContext();
        try {
            if (open == null) {
                ReminderPopup p = new ReminderPopup(c);
                ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).addView(p.box, p.params());
                open = p;
            }
            open.add(id, text, sample);
            return true;
        } catch (Throwable t) {
            Files.log("חלונית תזכורת: " + t);
            return false;
        }
    }

    /** התזכורת נפתחה בדרך אחרת (לחיצה על ההתראה). */
    static void dismiss() {
        if (open != null) open.close();
    }

    private static boolean keypad(Context c) {
        return c.getResources().getConfiguration().touchscreen != Configuration.TOUCHSCREEN_FINGER;
    }

    @SuppressWarnings("deprecation")
    private WindowManager.LayoutParams params() {
        int flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
        if (!keypad(c)) flags |= WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                Math.min(c.getResources().getDisplayMetrics().widthPixels - ui.dp(16), ui.dp(420)), ViewGroup.LayoutParams.WRAP_CONTENT,
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY : WindowManager.LayoutParams.TYPE_PHONE,
                flags, PixelFormat.TRANSLUCENT);
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.y = ui.dp(12);
        p.setTitle("ReminderPopup");
        return p;
    }

    private ReminderPopup(Context c) {
        this.c = c;
        ui = new Ui(c);
        box = new LinearLayout(c) {
            @Override public boolean dispatchKeyEvent(KeyEvent e) {
                if (e.getKeyCode() == KeyEvent.KEYCODE_BACK) {
                    if (e.getAction() == KeyEvent.ACTION_UP) close();
                    return true;
                }
                return super.dispatchKeyEvent(e);
            }
        };
        box.setOrientation(LinearLayout.VERTICAL);
        if (Build.VERSION.SDK_INT >= 17) box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = ui.shape(ui.surface, 20);
        bg.setStroke(ui.dp(2), ui.primary);
        box.setBackgroundDrawable(bg);
        box.setPadding(0, ui.dp(12), 0, ui.dp(8));

        LinearLayout head = ui.row();
        head.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        bell = new Bell(c, ui.primary);
        head.addView(bell, Ui.lp(ui.dp(40), ui.dp(40)));
        texts = ui.column();
        ScrollView sv = new ScrollView(c) {
            // תזכורת ארוכה (או כמה יחד) נגללת ולא מכסה את המסך
            @Override protected void onMeasure(int w, int h) {
                int max = getResources().getDisplayMetrics().heightPixels * 2 / 5;
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST));
            }
        };
        sv.setFocusable(false); // במקשים: החצים עוברים בין הכפתורים ולא נעצרים בטקסט
        sv.addView(texts);
        head.addView(sv, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 12, 0, 0, 0));
        box.addView(head, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView later = ui.tonal("עוד " + SNOOZE_MIN + " דקות"), close = ui.filled("סגירה");
        later.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { snooze(); }
        });
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { close(); }
        });
        box.addView(ui.pair(later, close), ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 8, 0, 0));
        close.requestFocus();
    }

    private void add(int id, String t, boolean sample) {
        final String text = t == null || t.trim().length() == 0 ? "תזכורת" : t.trim();
        if (!sample) {
            ids.add(id);
            shown.add(text);
        }
        TextView v = ui.text(text, 20, ui.onSurface, true);
        v.setPadding(0, texts.getChildCount() == 0 ? 0 : ui.dp(8), 0, 0);
        texts.addView(v);
        bell.ring();
        if (sample) return;
        final Core core = Core.get(c);
        // נרשמת בשיחה כמו תמיד; ההקראה מכאן, אחרי הצליל
        Assistant.Reply r = new Assistant.Reply(text);
        r.title = "תזכורת";
        r.speech = "";
        core.deliver(r);
        if (Prefs.output(c) == Prefs.OUT_SHOW) return;
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(new Runnable() {
            @Override public void run() {
                // כמה תזכורות באותו רגע: מקריאים את כולן, ולא רק את האחרונה
                spoke = true;
                core.speaker.speak((shown.size() == 1 ? "תזכורת: " : "תזכורות: ") + android.text.TextUtils.join(". ", shown));
            }
        }, 1800);
    }

    private void snooze() {
        try {
            for (String s : shown) Reminders.add(c, System.currentTimeMillis() + SNOOZE_MIN * 60000L, s);
            if (!shown.isEmpty()) {
                android.widget.Toast.makeText(c, "אזכיר שוב בעוד " + SNOOZE_MIN + " דקות", android.widget.Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            // לא סוגרים: אחרת התזכורת הולכת לאיבוד
            android.widget.Toast.makeText(c, "לא הצלחתי לקבוע שוב: " + Files.why(t), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        close();
    }

    private void close() {
        if (open != this) return;
        open = null;
        handler.removeCallbacksAndMessages(null);
        if (spoke) Core.get(c).speaker.stop();
        try {
            ((WindowManager) c.getSystemService(Context.WINDOW_SERVICE)).removeView(box);
        } catch (Throwable ignored) {
        }
        NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        for (int id : ids) nm.cancel(id);
    }

    /** פעמון מצויר, שמתנדנד כמה פעמים כשמגיעה תזכורת. */
    private static final class Bell extends View {
        private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path path = new Path();
        private final RectF r = new RectF();

        Bell(Context c, int color) {
            super(c);
            p.setColor(color);
        }

        void ring() {
            RotateAnimation a = new RotateAnimation(-16, 16, Animation.RELATIVE_TO_SELF, 0.5f, Animation.RELATIVE_TO_SELF, 0.1f);
            a.setDuration(140);
            a.setRepeatMode(Animation.REVERSE);
            a.setRepeatCount(15);
            startAnimation(a);
        }

        @Override protected void onDraw(Canvas c) {
            float k = Math.min(getWidth(), getHeight()) / 24f;
            // הידית
            r.set(10.4f * k, 2 * k, 13.6f * k, 5.2f * k);
            c.drawOval(r, p);
            // הגוף
            path.reset();
            path.moveTo(12 * k, 3.6f * k);
            path.cubicTo(8 * k, 3.6f * k, 6 * k, 6.8f * k, 6 * k, 10.5f * k);
            path.lineTo(6 * k, 15 * k);
            path.lineTo(4 * k, 17.5f * k);
            path.lineTo(4 * k, 18.6f * k);
            path.lineTo(20 * k, 18.6f * k);
            path.lineTo(20 * k, 17.5f * k);
            path.lineTo(18 * k, 15 * k);
            path.lineTo(18 * k, 10.5f * k);
            path.cubicTo(18 * k, 6.8f * k, 16 * k, 3.6f * k, 12 * k, 3.6f * k);
            path.close();
            c.drawPath(path, p);
            // הענבל
            r.set(9.8f * k, 17.6f * k, 14.2f * k, 22 * k);
            c.drawArc(r, 0, 180, true, p);
        }
    }
}
