// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/ui/LevelView.java
package il.ozerishi;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.SystemClock;
import android.view.View;

/**
 * עוצמת הקול בתוך שורת הבקשה בזמן הקשבה (המראה החדש): חמישה עמודים מעוגלים. בלי דיבור הם "נושמים" לאט,
 * כדי שיהיה ברור שהמיקרופון פתוח; כשמכינים את ההכתבה (טעינה/עיבוד) - גל שעובר מצד לצד.
 * מצויר בקוד (בלי תמונות), ומפסיק לצייר כשההקשבה נגמרת - לא צורך מעבד ברקע.
 */
final class LevelBars extends View {
    private static final int N = 5;
    private static final float[] SHAPE = {0.55f, 0.8f, 1f, 0.8f, 0.55f};
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float[] bars = new float[N];
    private final RectF r = new RectF();
    private float level;
    private boolean active, loading;

    LevelBars(Context c, int color) {
        super(c);
        paint.setColor(color);
    }

    /** 0..1 */
    void setLevel(float l) {
        level = Math.max(0f, Math.min(1f, l));
        invalidate();
    }

    void setActive(boolean on, boolean isLoading) {
        active = on;
        loading = isLoading;
        if (!on) level = 0;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        int w = getWidth() - getPaddingLeft() - getPaddingRight();
        int h = getHeight() - getPaddingTop() - getPaddingBottom();
        if (w <= 0 || h <= 0) return;
        float bw = w / (N * 2f - 1);
        float t = SystemClock.uptimeMillis() / 1000f;
        for (int i = 0; i < N; i++) {
            float target;
            if (loading) target = 0.25f + 0.35f * (0.5f + 0.5f * (float) Math.sin(t * 6 - i * 0.9f));
            else if (active) target = Math.max(0.18f + 0.06f * (float) Math.sin(t * 3 + i), level * SHAPE[i]);
            else target = 0.18f;
            bars[i] += (target - bars[i]) * 0.35f;
            float bh = Math.max(bw, bars[i] * h);
            float x = getPaddingLeft() + i * 2 * bw;
            float y = getPaddingTop() + (h - bh) / 2f;
            r.set(x, y, x + bw, y + bh);
            c.drawRoundRect(r, bw / 2f, bw / 2f, paint);
        }
        if ((active || loading) && getVisibility() == VISIBLE) postInvalidateDelayed(50); // ~20 פריימים בשנייה - קל על 4.4
    }
}
