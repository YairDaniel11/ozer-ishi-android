// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/ui/RailView.java
package il.ozerishi;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

/**
 * הציר של שורה במסלול (המראה החדש): קו מהשורה הקודמת עד הנקודה (בסגנון של הקטע הקודם) ומהנקודה עד סוף
 * השורה (בסגנון של הקטע הזה). נסיעה - קו רציף בצבע הראשי; הליכה - נקודות. הנקודה עצמה (עיגול עם סימן)
 * היא TextView מעל הציר.
 */
final class RailView extends View {
    private final Paint ride = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint walk = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float node, gap, dot;
    private String above, below;

    /** nodeCenterDp - גובה מרכז הנקודה מראש השורה. */
    RailView(Context c, int rideColor, int walkColor, float nodeCenterDp) {
        super(c);
        float d = c.getResources().getDisplayMetrics().density;
        node = nodeCenterDp * d;
        gap = 7 * d;
        dot = 1.6f * d;
        ride.setColor(rideColor);
        ride.setStrokeWidth(4 * d);
        ride.setStrokeCap(Paint.Cap.ROUND);
        walk.setColor(walkColor);
    }

    /** above = סוג הקטע שלפני (null בשורה הראשונה); below = סוג הקטע הזה (null ביעד). */
    void set(String above, String below) {
        this.above = above;
        this.below = below;
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float x = getWidth() / 2f;
        float h = getHeight();
        line(c, x, 0, node, above);
        if (h > node) line(c, x, node, h, below);
    }

    private void line(Canvas c, float x, float from, float to, String kind) {
        if (kind == null || CardRow.END.equals(kind)) return;
        if (!CardRow.WALK.equals(kind)) {
            c.drawLine(x, from, x, to, ride);
            return;
        }
        for (float y = from + gap / 2; y < to; y += gap) c.drawCircle(x, y, dot, walk);
    }
}
