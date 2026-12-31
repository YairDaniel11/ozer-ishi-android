package il.ozerishi;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

/** פס של "כמה מתוך כמה" (מה תופס לי מקום), ושורה עם שם בצד אחד וערך בצד השני. ציור אחד, בלי הנפשה: קל גם לטלפון חלש. */
final class Meter extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final int back, fill, percent;

    Meter(Context c, int back, int fill, int percent) {
        super(c);
        this.back = back;
        this.fill = fill;
        this.percent = Math.max(0, Math.min(100, percent));
    }

    @Override protected void onDraw(Canvas c) {
        float w = getWidth(), h = getHeight(), r = h / 2;
        rect.set(0, 0, w, h);
        paint.setColor(back);
        c.drawRoundRect(rect, r, r, paint);
        if (percent == 0) return;
        // מימין לשמאל, כמו הטקסט
        rect.set(w - Math.max(h, w * percent / 100f), 0, w, h);
        paint.setColor(fill);
        c.drawRoundRect(rect, r, r, paint);
    }

    /** הטקסט והפס של כל אחסון, לכרטיס תשובה. */
    static void bars(Ui ui, Context c, LinearLayout card, Assistant.Reply r) {
        for (java.util.Map.Entry<String, Integer> e : r.bars.entrySet()) {
            boolean full = e.getValue() >= 90;
            card.addView(ui.text(e.getKey(), 16, ui.onSurface, true), ui.margins(wide(), 0, 6, 0, 4));
            card.addView(new Meter(c, Ui.mix(ui.surfaceContainer, ui.onSurface, 0.16f), full ? ui.error : ui.primary, e.getValue()),
                    ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(10)), 0, 0, 0, 6));
        }
    }

    /** שורת בחירה: השם בהתחלה, הערך בסוף, ופס דק מתחת. base = השורה הרגילה, ממנה הרקע והמיקוד. */
    static View row(Ui ui, Context c, TextView base, Assistant.Action a) {
        String label = a.label;
        int cut = label.indexOf("  ·  ");
        LinearLayout box = ui.column();
        box.setFocusable(true);
        box.setClickable(true);
        box.setMinimumHeight(ui.dp(48));
        box.setGravity(Gravity.CENTER_VERTICAL);
        box.setPadding(ui.dp(14), ui.dp(6), ui.dp(14), ui.dp(8));
        box.setBackgroundDrawable(base.getBackground());
        box.setContentDescription(label.replace("  ·  ", ", "));
        LinearLayout line = new LinearLayout(c);
        line.setGravity(Gravity.CENTER_VERTICAL);
        int color = base.getCurrentTextColor();
        line.addView(ui.text(cut < 0 ? label : label.substring(0, cut), 16, color, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView size = ui.text(a.side, 16, color, true);
        size.setSingleLine(true);
        size.setPadding(ui.dp(8), 0, 0, 0);
        line.addView(size);
        box.addView(line, wide());
        box.addView(new Meter(c, 0, ui.primary, a.part), ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(4)), 0, 4, 0, 0));
        return box;
    }

    private static LinearLayout.LayoutParams wide() {
        return Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
