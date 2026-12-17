// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/ui/ReplyBinder.java (+ res/layout/item_reply.xml, row_timeline.xml, row_list.xml, res/values/styles.xml)
package il.ozerishi;

import android.app.Activity;
import android.content.Context;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;

/**
 * "המראה החדש" - העיצוב של הגרסה של efrul, בנוי בקוד בלי Material/AndroidX (עובד מ-API 19):
 * כרטיס תשובה עם כותרת וערך בולט (hero), שורות מסודרות (ציר זמן של מסלול, רשימת יציאות), צ'יפים לפעולות,
 * בחירות ככפתורים טונאליים ברוחב מלא, ופס עליון שמקבל גוון כשהשיחה נגללת מתחתיו.
 * הכול מבוסס על הצבעים של Ui (ערכת הצבע, בהיר/כהה). לכל רכיב שאפשר להגיע אליו במקשים יש מצב מיקוד ברור.
 * כבוי בהגדרות ("מראה חדש") - המסך נבנה בדרך הקודמת (Ui.card, כפתורים מלאים/טונאליים).
 */
final class Look {
    final Ui ui;
    private final Context ctx;
    /** רקע הכרטיס - בין רקע המסך ל-surfaceContainer (כמו colorSurfaceContainerLow). */
    final int cardFill;
    /** בחירה (כפתור טונאלי) - גוון רך של הצבע הראשי (כמו colorSecondaryContainer). */
    final int tonalFill;
    final int divider;

    Look(Context c, Ui ui) {
        ctx = c;
        this.ui = ui;
        cardFill = Ui.mix(ui.surface, ui.surfaceContainer, 0.55f);
        tonalFill = Ui.mix(ui.primaryContainer, ui.surfaceContainer, 0.45f);
        divider = Ui.mix(ui.outline, cardFill, 0.65f);
    }

    static boolean on(Context c) {
        return Prefs.newLook(c);
    }

    /** ערך ארוך ("כ"ו בכסלו תשפ"ז") בגופן קטן יותר, כדי שלא יתפרש על כמה שורות במסך קטן. */
    static float heroSp(String hero) {
        return hero != null && hero.length() > 12 ? 22 : 28;
    }

    // ---------- כרטיס תשובה ----------

    LinearLayout card(boolean error) {
        LinearLayout l = ui.column();
        l.setBackgroundDrawable(ui.shape(error ? ui.errorContainer : cardFill, 20));
        l.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(12));
        return l;
    }

    /**
     * כותרת, ערך בולט, שורות מסודרות וטקסט. מחזיר את שדה הטקסט (ש"המשך" של ערך מצטרף אליו).
     * shortBody: במצב הקראה בלבד - טקסט ארוך מקוצר ל-3 שורות (כמו במראה הקודם).
     */
    TextView fill(LinearLayout card, Assistant.Reply r, boolean shortBody) {
        int fg = r.error ? ui.onErrorContainer : ui.onSurface;
        boolean hasHero = r.hero != null && r.hero.length() > 0;
        boolean hasRows = !r.rows.isEmpty();
        if (r.title != null) {
            TextView t = ui.text(r.title, 16, fg, true);
            card.addView(t);
        }
        if (hasHero) {
            TextView h = ui.text(r.hero, heroSp(r.hero), r.error ? fg : ui.primary, false);
            h.setLineSpacing(0, 1.0f);
            card.addView(h);
        }
        if (hasRows) {
            LinearLayout box = ui.column();
            rows(box, r.rows);
            card.addView(box, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 8, 0, 0));
        }
        // כשיש שורות - מתחתן רק הסיכום; כשיש ערך בולט - השורה שהכלל הכין לו (אם יש)
        String text = hasRows ? r.heroNote : hasHero && r.heroNote != null ? r.heroNote : r.text;
        if (text == null) text = "";
        boolean muted = hasRows || (hasHero && r.heroNote != null);
        TextView body = ui.text(text, muted ? 14 : 16, muted && !r.error ? ui.onSurfaceVariant : fg, false);
        if (shortBody && text.length() > 140) {
            body.setMaxLines(3);
            body.setEllipsize(TextUtils.TruncateAt.END);
        }
        body.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
        boolean first = r.title == null && !hasHero && !hasRows;
        card.addView(body, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, first ? 0 : 4, 0, 0));
        return body;
    }

    /** בחירה מתוך רשימה: כפתור טונאלי ברוחב מלא, הטקסט בתחילת השורה. */
    TextView choice(CharSequence label) {
        TextView b = ui.text(label, 16, ui.onPrimaryContainer, false);
        b.setFocusable(true);
        b.setClickable(true);
        b.setMinHeight(ui.dp(48));
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(ui.dp(16), ui.dp(6), ui.dp(16), ui.dp(6));
        b.setBackgroundDrawable(ui.states(tonalFill, ui.onPrimaryContainer, 24));
        return b;
    }

    LinearLayout.LayoutParams choiceParams() {
        return ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 2, 0, 2);
    }

    /**
     * צ'יפ פעולה מתחת לתשובה. strong - הפעולה העיקרית (המשך, התקשר): מלא בגוון רך, בלי מסגרת.
     * במיקוד: רקע בצבע הבחירה וטבעת עבה, כמו בכל רכיב אחר.
     */
    TextView chip(CharSequence label, boolean strong) {
        TextView b = ui.text(label, 14, strong ? ui.onPrimaryContainer : ui.onSurface, false);
        if (Build.VERSION.SDK_INT >= 16) b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setEllipsize(TextUtils.TruncateAt.END);
        b.setFocusable(true);
        b.setClickable(true);
        b.setMinHeight(ui.dp(40));
        b.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(4));
        int fill = strong ? ui.primaryContainer : Color.TRANSPARENT;
        int base = strong ? ui.primaryContainer : cardFill;
        StateListDrawable s = new StateListDrawable();
        GradientDrawable normal = ui.shape(fill, 10);
        if (!strong) normal.setStroke(Math.max(1, ui.dp(1)), ui.outline);
        GradientDrawable pressed = ui.shape(Ui.mix(base, ui.onSurface, 0.14f), 10);
        GradientDrawable focused = ui.shape(strong ? Ui.mix(ui.primaryContainer, ui.onPrimaryContainer, 0.12f) : ui.primaryContainer, 10);
        focused.setStroke(ui.dp(3), ui.ring);
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, normal);
        b.setBackgroundDrawable(s);
        return b;
    }

    // ---------- שורות מסודרות ----------

    /** מסלול - ציר זמן (שעה, ציר עם סמל, קו ותחנות); יציאות ושאר השורות - רשימה עם קווים מפרידים. */
    void rows(LinearLayout box, List<CardRow> rows) {
        String prev = null;
        for (int i = 0; i < rows.size(); i++) {
            CardRow r = rows.get(i);
            View v;
            if (r.timeline()) {
                v = timelineRow(r, prev, i == rows.size() - 1 ? null : r.kind);
                prev = r.kind;
            } else {
                if (i > 0) {
                    View d = new View(ctx);
                    d.setBackgroundColor(divider);
                    box.addView(d, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, Math.max(1, ui.dp(1) / 2)));
                }
                v = listRow(r);
            }
            v.setContentDescription(r.describe());
            box.addView(v, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
    }

    private TextView badge(String s) {
        TextView b = ui.text(s, 13, ui.onPrimary, true);
        b.setBackgroundDrawable(ui.shape(ui.primary, 6));
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setMinWidth(ui.dp(30));
        b.setPadding(ui.dp(6), ui.dp(1), ui.dp(6), ui.dp(1));
        return b;
    }

    private View timelineRow(CardRow r, String above, String below) {
        LinearLayout row = ui.row();
        row.setGravity(Gravity.TOP);
        // השעה - עמודה ברוחב קבוע, כדי שהציר יישאר ישר גם בלי שעה
        TextView time = ui.text(r.time == null ? "" : r.time, 13, ui.onSurface, true);
        time.setGravity(Gravity.END);
        if (Build.VERSION.SDK_INT >= 17) time.setTextDirection(View.TEXT_DIRECTION_LTR);
        time.setPadding(0, ui.dp(3), 0, 0);
        row.addView(time, Ui.lp(ui.dp(42), ViewGroup.LayoutParams.WRAP_CONTENT));

        boolean walk = CardRow.WALK.equals(r.kind), end = CardRow.END.equals(r.kind);
        FrameLayout axis = new FrameLayout(ctx);
        RailView rail = new RailView(ctx, ui.primary, ui.outline, 12);
        rail.set(above, below);
        axis.addView(rail, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        ImageView node = new ImageView(ctx);
        node.setImageResource(walk ? R.drawable.ic_walk : end ? R.drawable.ic_flag : R.drawable.ic_bus);
        int nodeFill = walk ? ui.surfaceHigh : end ? ui.primary : ui.primaryContainer;
        int nodeTint = walk ? ui.onSurfaceVariant : end ? ui.onPrimary : ui.onPrimaryContainer;
        GradientDrawable oval = new GradientDrawable();
        oval.setShape(GradientDrawable.OVAL);
        oval.setColor(nodeFill);
        node.setBackgroundDrawable(oval);
        node.setColorFilter(nodeTint, PorterDuff.Mode.SRC_IN);
        node.setScaleType(ImageView.ScaleType.FIT_CENTER);
        node.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        axis.addView(node, new FrameLayout.LayoutParams(ui.dp(24), ui.dp(24), Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        row.addView(axis, ui.margins(Ui.lp(ui.dp(28), ViewGroup.LayoutParams.MATCH_PARENT), 6, 0, 0, 0));

        LinearLayout content = ui.column();
        content.setPadding(0, 0, 0, ui.dp(end ? 2 : 14));
        LinearLayout head = ui.row();
        head.setMinimumHeight(ui.dp(24));
        if (r.badge != null) head.addView(badge(r.badge), ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 8, 0));
        if (r.title != null) head.addView(ui.text(r.title, 15, ui.onSurface, true), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        content.addView(head);
        if (r.sub != null) {
            TextView sub = ui.text(r.sub, 14, ui.onSurfaceVariant, false);
            sub.setPadding(0, ui.dp(2), 0, 0);
            content.addView(sub);
        }
        row.addView(content, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 8, 0, 0, 0));
        return row;
    }

    private View listRow(CardRow r) {
        LinearLayout row = ui.row();
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(ui.dp(48));
        row.setPadding(0, ui.dp(6), 0, ui.dp(6));
        if (r.badge != null) row.addView(badge(r.badge));
        LinearLayout mid = ui.column();
        if (r.title != null) mid.addView(ui.text(r.title, 16, ui.onSurface, false));
        if (r.sub != null) mid.addView(ui.text(r.sub, 12, ui.onSurfaceVariant, false));
        row.addView(mid, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), r.badge != null ? 10 : 0, 0, 0, 0));
        if (r.time != null || r.time2 != null) {
            LinearLayout side = ui.column();
            side.setGravity(Gravity.END);
            if (r.time != null) side.addView(ui.text(r.time, 16, ui.primary, true));
            if (r.time2 != null) side.addView(ui.text(r.time2, 12, ui.onSurfaceVariant, false));
            row.addView(side, ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 8, 0, 0, 0));
        }
        return row;
    }

    // ---------- פס עליון ----------

    /**
     * הפס העליון מקבל גוון (surfaceContainer) כשהשיחה נגללת מתחתיו, וחוזר לרקע המסך כשהיא בראש.
     * באנדרואיד 5+ גם שורת המצב מקבלת את אותו גוון. בלי אנימציה - קל על מכשיר חלש.
     */
    void liftOnScroll(final Activity a, final View bar, final ScrollView sv) {
        final int flat = ui.surface, lifted = ui.surfaceContainer;
        bar.setBackgroundDrawable(new ColorDrawable(flat));
        final boolean[] state = {false};
        sv.getViewTreeObserver().addOnScrollChangedListener(new ViewTreeObserver.OnScrollChangedListener() {
            @Override public void onScrollChanged() {
                boolean want = sv.getScrollY() > ui.dp(2);
                if (want == state[0]) return;
                state[0] = want;
                bar.setBackgroundDrawable(new ColorDrawable(want ? lifted : flat));
                if (Build.VERSION.SDK_INT >= 21) a.getWindow().setStatusBarColor(want ? lifted : flat);
            }
        });
    }
}
