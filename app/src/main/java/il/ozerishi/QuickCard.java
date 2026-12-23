// מקור: efrul/ozer-ishi-android ozer13/app/src/main/res/layout/activity_quick.xml (+ drawable/quick_card_bg.xml, styles.xml Widget.Ozer.Chip.Float)
package il.ozerishi;

import android.app.Activity;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * החלון הקטן של ההכתבה במראה החדש: כרטיס צף בתחתית המסך (שוליים מכל הצדדים, לא גיליון שנצמד לקצה),
 * עם כותרת וכפתור סגירה, וגלולת הקשבה (עוצמה + מה שנשמע). מעליו צ'יפים צפים ואטומים - "סיום" ו"ביטול" -
 * שנראים היטב מעל כל אפליקציה. המיקוד מתחיל בצ'יפ הראשי, כך שאישור עושה בדיוק מה שעשה קודם.
 */
final class QuickCard {
    final LinearLayout root;
    /** מה שנשמע (או הודעה), בתוך הגלולה. */
    final TextView text;
    /** שורת המקשים מתחת לגלולה. */
    final TextView hint;
    /** הצ'יפ הראשי: "סיום" בזמן הקשבה, "הקשב שוב" אחריה. */
    final TextView primary;
    private final Ui ui;
    private final LevelBars bars;
    private final LinearLayout pill;
    private final GradientDrawable idle, listening;

    QuickCard(Activity a, Ui ui, String title, final Runnable onPrimary, final Runnable onCancel) {
        this.ui = ui;
        Look look = new Look(a, ui);
        root = ui.column();
        if (Build.VERSION.SDK_INT >= 17) root.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        root.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(8));

        // צ'יפים צפים מעל הכרטיס
        LinearLayout chips = ui.row();
        primary = floatChip("סיום");
        primary.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onPrimary.run(); }
        });
        TextView cancel = floatChip("ביטול");
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onCancel.run(); }
        });
        chips.addView(primary, ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 4, 8, 4));
        chips.addView(cancel, ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 4, 0, 4));
        root.addView(chips, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 0, 6));

        LinearLayout card = ui.column();
        card.setBackgroundDrawable(ui.shape(look.cardFill, 24));
        card.setPadding(0, ui.dp(4), 0, ui.dp(10));
        if (Build.VERSION.SDK_INT >= 21) card.setElevation(ui.dp(6));

        LinearLayout head = ui.row();
        head.setPadding(ui.dp(16), ui.dp(2), ui.dp(4), 0);
        ImageView logo = new ImageView(a);
        logo.setImageDrawable(new Logo());
        logo.setScaleType(ImageView.ScaleType.FIT_XY);
        head.addView(logo, Ui.lp(ui.dp(22), ui.dp(22)));
        TextView t = ui.text(title, 16, ui.onSurface, true);
        head.addView(t, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 8, 0, 0, 0));
        ImageView close = ui.icon(R.drawable.ic_close, "סגירה", 0, ui.onSurfaceVariant, 44);
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onCancel.run(); }
        });
        head.addView(close);
        card.addView(head);

        idle = ui.shape(ui.surfaceHigh, 28);
        listening = ui.shape(ui.surfaceHigh, 28);
        listening.setStroke(ui.dp(2), ui.primary);
        pill = ui.row();
        pill.setBackgroundDrawable(idle);
        pill.setMinimumHeight(ui.dp(56));
        bars = new LevelBars(a, ui.primary);
        pill.addView(bars, ui.margins(Ui.lp(ui.dp(30), ui.dp(20)), 16, 0, 0, 0));
        text = ui.text("", 18, ui.onSurface, false);
        text.setHintTextColor(ui.primary);
        text.setMaxLines(5);
        text.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        text.setPadding(0, ui.dp(8), 0, ui.dp(8));
        pill.addView(text, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 12, 0, 16, 0));
        card.addView(pill, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 10, 6, 10, 0));

        hint = ui.text("", 12, ui.onSurfaceVariant, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(ui.dp(12), ui.dp(8), ui.dp(12), 0);
        card.addView(hint, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.addView(card, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** הצעה שמרחפת מעל המסך המעומעם: רקע אטום, בלי מסגרת; במיקוד - צבע הבחירה וטבעת. */
    private TextView floatChip(String label) {
        TextView b = ui.text(label, 15, ui.onSurface, false);
        if (Build.VERSION.SDK_INT >= 16) b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setFocusable(true);
        b.setClickable(true);
        b.setMinHeight(ui.dp(40));
        b.setPadding(ui.dp(18), ui.dp(4), ui.dp(18), ui.dp(4));
        StateListDrawable s = new StateListDrawable();
        GradientDrawable pressed = ui.shape(Ui.mix(ui.surfaceHigh, ui.onSurface, 0.14f), 12);
        // 23.12.2026: "לא רואים באיזה כפתור אני נמצא" - מסגרת שחורה (לבנה במצב כהה) ורקע בצבע מלא
        GradientDrawable focused = ui.shape(Ui.mix(ui.primaryContainer, ui.primary, 0.25f), 12);
        focused.setStroke(ui.dp(2.5f), ui.dark ? Color.WHITE : Color.BLACK);
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, ui.shape(ui.surfaceHigh, 12));
        b.setBackgroundDrawable(s);
        if (Build.VERSION.SDK_INT >= 21) b.setElevation(ui.dp(3));
        return b;
    }

    /** חלון שקוף בתחתית המסך, ברוחב המסך (עד 460dp). אחרי setContentView. */
    void applyWindow(Activity a) {
        Window w = a.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        int width = Math.min(a.getResources().getDisplayMetrics().widthPixels, ui.dp(460));
        w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        w.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
        focus(a);
    }

    /** במכשיר מקשים תמיד יש כפתור מסומן, גם כשהחלון נפתח אחרי מגע או מקיצור. */
    void focus(Activity a) {
        if (a.getCurrentFocus() == primary && primary.isFocused()) return;
        if (a.getResources().getConfiguration().touchscreen != android.content.res.Configuration.TOUCHSCREEN_FINGER) primary.requestFocusFromTouch();
        else primary.requestFocus();
    }

    /** starting = מה לכתוב עד שהמיקרופון נפתח, או null. */
    void state(boolean listen, boolean processing, String starting) {
        pill.setBackgroundDrawable(listen || processing ? listening : idle);
        bars.setActive(listen, processing);
        text.setHint(starting != null ? starting : listen ? "מקשיב... דבר עכשיו" : processing ? "מעבד..." : "");
        primary.setText(listen ? "סיום" : processing ? "מעבד..." : "הקשב שוב");
    }

    void level(float v) {
        bars.setLevel(v);
    }
}
