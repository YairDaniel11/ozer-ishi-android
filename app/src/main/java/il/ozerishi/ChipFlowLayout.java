package il.ozerishi;

import android.content.Context;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

/**
 * מיכל פשוט שמסדר ילדים בשורות עוטפות (כמו Flexbox) - בלי ספריות חיצוניות, תואם API 19.
 * תומך RTL: הילד הראשון בצד ההתחלה (ימין במסך עברי).
 */
class ChipFlowLayout extends ViewGroup {

    private final int gap;

    public ChipFlowLayout(Context context) { this(context, null); }

    public ChipFlowLayout(Context context, AttributeSet attrs) {
        super(context, attrs);
        gap = Math.round(8 * context.getResources().getDisplayMetrics().density);
    }

    /** ילד עם רוחב MATCH_PARENT (למשל שורת אישור/ביטול) תופס שורה שלמה. */
    private static boolean full(View c) {
        ViewGroup.LayoutParams p = c.getLayoutParams();
        return p != null && p.width == ViewGroup.LayoutParams.MATCH_PARENT;
    }

    @Override
    protected void onMeasure(int widthSpec, int heightSpec) {
        int maxW = MeasureSpec.getSize(widthSpec);
        int avail = maxW - getPaddingLeft() - getPaddingRight();
        int x = 0, lineH = 0, totalH = 0, usedW = 0;
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            boolean full = full(c);
            c.measure(MeasureSpec.makeMeasureSpec(avail, full ? MeasureSpec.EXACTLY : MeasureSpec.AT_MOST),
                    MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
            int cw = c.getMeasuredWidth();
            int ch = c.getMeasuredHeight();
            if (x > 0 && (full || x + cw > avail)) { // עוטפים לשורה חדשה
                totalH += lineH + gap;
                x = 0;
                lineH = 0;
            }
            x += full ? avail + gap * 2 : cw + gap; // ילד ברוחב מלא - שורה משלו
            usedW = Math.max(usedW, x - gap);
            lineH = Math.max(lineH, ch);
        }
        totalH += lineH;
        int w = MeasureSpec.getMode(widthSpec) == MeasureSpec.EXACTLY
                ? maxW : Math.min(maxW, usedW + getPaddingLeft() + getPaddingRight());
        setMeasuredDimension(w, totalH + getPaddingTop() + getPaddingBottom());
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int width = r - l;
        int avail = width - getPaddingLeft() - getPaddingRight();
        boolean rtl = getLayoutDirection() == LAYOUT_DIRECTION_RTL;
        int x = 0, y = getPaddingTop(), lineH = 0;
        int count = getChildCount();
        for (int i = 0; i < count; i++) {
            View c = getChildAt(i);
            if (c.getVisibility() == GONE) continue;
            int cw = c.getMeasuredWidth();
            int ch = c.getMeasuredHeight();
            boolean full = full(c);
            if (x > 0 && (full || x + cw > avail)) {
                y += lineH + gap;
                x = 0;
                lineH = 0;
            }
            int left = rtl ? width - getPaddingRight() - x - cw : getPaddingLeft() + x;
            c.layout(left, y, left + cw, y + ch);
            x += full ? avail + gap * 2 : cw + gap;
            lineH = Math.max(lineH, ch);
        }
    }
}
