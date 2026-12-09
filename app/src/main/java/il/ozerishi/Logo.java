package il.ozerishi;

import android.graphics.Canvas;
import android.graphics.ColorFilter;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * סמל האפליקציה, מצויר בקוד בגודל המדויק שעל המסך - חד בכל צפיפות מסך.
 * (תמונת PNG שמוקטנת או מוגדלת יוצאת מטושטשת במסכים הקטנים של מכשירי מקשים.)
 * הצורות זהות ל-ic_launcher: ריבוע מעוגל חום, בועת דיבור בהירה עם גלי קול, ועיגול כתום עם i.
 */
final class Logo extends Drawable {
    private static final int BG = 0xFF9A4A16, LIGHT = 0xFFFBEBDD, BADGE = 0xFFEF9F27;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF r = new RectF();
    private final Path path = new Path();

    @Override public void draw(Canvas c) {
        Rect b = getBounds();
        float size = Math.min(b.width(), b.height());
        float x0 = b.left + (b.width() - size) / 2f, y0 = b.top + (b.height() - size) / 2f;
        float k = size / 192f; // הסמל המקורי: 192 פיקסלים
        p.setStyle(Paint.Style.FILL);
        // רקע: ריבוע מעוגל
        p.setColor(BG);
        r.set(x0 + 7 * k, y0 + 7 * k, x0 + 185 * k, y0 + 185 * k);
        c.drawRoundRect(r, 38 * k, 38 * k, p);
        // הצורות בבועה מוגדרות ביחידות של 108 (כמו הווקטור): פיקסל = 1.75 * יחידה + 1
        float u = 1.75f * k;
        float ox = x0 + k, oy = y0 + 1.5f * k;
        p.setColor(LIGHT);
        r.set(ox + 16 * u, oy + 30 * u, ox + 88 * u, oy + 76 * u);
        c.drawRoundRect(r, 8 * u, 8 * u, p);
        path.reset();
        path.moveTo(ox + 48 * u, oy + 75 * u);
        path.lineTo(ox + 34 * u, oy + 88 * u);
        path.lineTo(ox + 34 * u, oy + 75 * u);
        path.close();
        c.drawPath(path, p);
        // גלי הקול
        p.setColor(BG);
        float[][] bars = {{29, 47, 59}, {39, 41, 65}, {49, 37, 69}, {59, 43, 63}};
        for (float[] bar : bars) {
            r.set(ox + bar[0] * u, oy + bar[1] * u, ox + (bar[0] + 6) * u, oy + bar[2] * u);
            c.drawRoundRect(r, 3 * u, 3 * u, p);
        }
        // העיגול הכתום עם i
        float cx = ox + 80 * u, cy = oy + 30 * u;
        p.setColor(BADGE);
        c.drawCircle(cx, cy, 15 * u, p);
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3 * u);
        p.setColor(BG);
        c.drawCircle(cx, cy, 15 * u, p);
        p.setStyle(Paint.Style.FILL);
        p.setColor(LIGHT);
        c.drawCircle(cx, oy + 23.5f * u, 2.6f * u, p);
        r.set(ox + 77.6f * u, oy + 27.8f * u, ox + 82.4f * u, oy + 39.2f * u);
        c.drawRoundRect(r, 2.4f * u, 2.4f * u, p);
    }

    @Override public void setAlpha(int alpha) {
        p.setAlpha(alpha);
    }

    @Override public void setColorFilter(ColorFilter cf) {
        p.setColorFilter(cf);
    }

    @Override public int getOpacity() {
        return PixelFormat.TRANSLUCENT;
    }
}
