package il.ozerishi;

import android.app.Activity;
import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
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
 * את כל העוזר. מגע מחוץ לחלונית ממשיך לעבוד באפליקציה שמתחת. במקשים: המיקוד על "סגירה", חץ ל"עוד 10 דקות".
 * הצליל עצמו מגיע מההתראה (Reminders.Receiver), ואחריו ההקראה.
 */
public class ReminderPopup extends Activity {
    static final String EXTRA_ID = "id", EXTRA_SAMPLE = "sample";
    static final int SNOOZE_MIN = 10;

    private static ReminderPopup open;

    private Ui ui;
    private LinearLayout texts;
    private Bell bell;
    private final Handler handler = new Handler();
    private final List<Integer> ids = new ArrayList<>();
    private final List<String> shown = new ArrayList<>();
    private boolean spoke;

    /** מאנדרואיד 10 חלון שנפתח מהרקע דורש אישור "הצגה מעל אפליקציות אחרות". */
    static boolean canShow(Context c) {
        return Build.VERSION.SDK_INT < 29 || MainActivity.foreground || FloatIcon.allowed(c);
    }

    static Intent intent(Context c, int id, String text) {
        return new Intent(c, ReminderPopup.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_USER_ACTION)
                .putExtra(EXTRA_ID, id).putExtra(Reminders.EXTRA_TEXT, text);
    }

    /** התזכורת נפתחה בדרך אחרת (לחיצה על ההתראה). */
    static void dismiss() {
        if (open != null) open.finish();
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        open = this;
        ui = new Ui(this);
        LinearLayout box = ui.column();
        if (Build.VERSION.SDK_INT >= 17) box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        GradientDrawable bg = ui.shape(ui.surface, 20);
        bg.setStroke(ui.dp(2), ui.primary);
        box.setBackgroundDrawable(bg);
        box.setPadding(0, ui.dp(12), 0, ui.dp(8));

        LinearLayout head = ui.row();
        head.setPadding(ui.dp(16), 0, ui.dp(16), 0);
        bell = new Bell(this, ui.primary);
        head.addView(bell, Ui.lp(ui.dp(40), ui.dp(40)));
        texts = ui.column();
        ScrollView sv = new ScrollView(this) {
            // תזכורת ארוכה (או כמה יחד) נגללת ולא מכסה את המסך
            @Override protected void onMeasure(int w, int h) {
                int max = getResources().getDisplayMetrics().heightPixels / 3;
                super.onMeasure(w, View.MeasureSpec.makeMeasureSpec(max, View.MeasureSpec.AT_MOST));
            }
        };
        sv.addView(texts);
        head.addView(sv, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 12, 0, 0, 0));
        box.addView(head, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView later = ui.tonal("עוד " + SNOOZE_MIN + " דקות"), close = ui.filled("סגירה");
        later.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { snooze(); }
        });
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { finish(); }
        });
        LinearLayout bar = ui.pair(later, close);
        box.addView(bar, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 8, 0, 0));
        setContentView(box);

        Window w = getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        w.setLayout(Math.min(getResources().getDisplayMetrics().widthPixels - ui.dp(16), ui.dp(420)), ViewGroup.LayoutParams.WRAP_CONTENT);
        w.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        w.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL);
        WindowManager.LayoutParams p = w.getAttributes();
        p.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        p.y = ui.dp(12);
        w.setAttributes(p);
        close.requestFocus();
        add(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        add(i);
    }

    private void add(Intent i) {
        final String t = i.getStringExtra(Reminders.EXTRA_TEXT);
        final String text = t == null || t.trim().length() == 0 ? "תזכורת" : t.trim();
        int id = i.getIntExtra(EXTRA_ID, 0);
        boolean sample = i.getBooleanExtra(EXTRA_SAMPLE, false);
        if (!sample) {
            ids.add(id);
            shown.add(text);
        }
        TextView v = ui.text(text, 20, ui.onSurface, true);
        v.setPadding(0, texts.getChildCount() == 0 ? 0 : ui.dp(8), 0, 0);
        texts.addView(v);
        bell.ring();
        if (sample) return;
        final Core core = Core.get(this);
        // נרשמת בשיחה כמו תמיד; ההקראה מכאן, אחרי הצליל
        Assistant.Reply r = new Assistant.Reply(text);
        r.title = "תזכורת";
        r.speech = "";
        core.deliver(r);
        if (Prefs.output(this) != Prefs.OUT_SHOW) {
            handler.postDelayed(new Runnable() {
                @Override public void run() {
                    spoke = true;
                    core.speaker.speak("תזכורת: " + text);
                }
            }, 1800);
        }
    }

    private void snooze() {
        try {
            for (String s : shown) Reminders.add(this, System.currentTimeMillis() + SNOOZE_MIN * 60000L, s);
            if (!shown.isEmpty()) {
                android.widget.Toast.makeText(this, "אזכיר שוב בעוד " + SNOOZE_MIN + " דקות", android.widget.Toast.LENGTH_SHORT).show();
            }
        } catch (Throwable t) {
            // לא סוגרים: אחרת התזכורת הולכת לאיבוד
            android.widget.Toast.makeText(this, "לא הצלחתי לקבוע שוב: " + Files.why(t), android.widget.Toast.LENGTH_LONG).show();
            return;
        }
        finish();
    }

    @Override public void finish() {
        handler.removeCallbacksAndMessages(null);
        if (spoke) Core.get(this).speaker.stop();
        NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
        for (int id : ids) nm.cancel(id);
        super.finish();
    }

    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (open == this) open = null;
        super.onDestroy();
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
