// מקור: efrul/ozer-ishi-android ozer13/app/src/main/res/layout/view_dock.xml (+ drawable/dock_bg.xml, dock_listen_bg.xml, ui/MainActivity.java)
package il.ozerishi;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * שורת הבקשה של המראה החדש: "גלולה" אחת, ולידה (בצד הסוף - משמאל) כפתור המיקרופון העגול.
 * בהקלדה - שדה הכתיבה וכפתור השליחה (רק כשיש טקסט); בזמן הקשבה אותה גלולה מקבלת מסגרת בצבע הראשי ומציגה
 * את עוצמת הקול, את מה שנשמע (או את המצב, כרמז) וכפתור מקלדת שעובר להקלדה. אין שורה נפרדת להקשבה.
 * במיקוד על שדה הכתיבה (מקשים) - הגלולה מקבלת טבעת מיקוד.
 */
final class Dock {
    final LinearLayout root;
    private final Ui ui;
    private final LinearLayout pill, typeRow, listenRow;
    private final EditText input;
    private final ImageView send, mic;
    private final LevelBars bars;
    private final TextView partial;
    private final GradientDrawable normal, focused, listening;
    private boolean on, typeInstead;

    /** onKeyboard - כפתור המקלדת בזמן הקשבה (עצירה ומעבר להקלדה); null = בלי הכפתור (מכשיר מקשים). */
    Dock(Context c, Ui ui, EditText input, ImageView mic, ImageView send, boolean compact, final Runnable onKeyboard) {
        this.ui = ui;
        this.input = input;
        this.send = send;
        this.mic = mic;
        float radius = compact ? 22 : 28;
        normal = ui.shape(ui.surfaceHigh, radius);
        focused = ui.shape(ui.surfaceHigh, radius);
        focused.setStroke(ui.dp(3), ui.ring);
        listening = ui.shape(ui.surfaceHigh, radius);
        listening.setStroke(ui.dp(2), ui.primary);

        root = ui.row();
        pill = ui.row();
        pill.setBackgroundDrawable(normal);
        pill.setMinimumHeight(ui.dp(compact ? 40 : 48));

        typeRow = ui.row();
        input.setBackgroundDrawable(null);
        input.setPadding(ui.dp(compact ? 12 : 16), ui.dp(compact ? 6 : 10), ui.dp(8), ui.dp(compact ? 6 : 10));
        input.setMinHeight(ui.dp(compact ? 40 : 48));
        input.setOnFocusChangeListener(new View.OnFocusChangeListener() {
            @Override public void onFocusChange(View v, boolean has) { paint(); }
        });
        typeRow.addView(input, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        // כפתור השליחה בתוך הגלולה, שקוף; מופיע רק כשיש טקסט
        send.setBackgroundDrawable(ui.ghost(compact ? 18 : 22));
        int sz = ui.dp(compact ? 36 : 44);
        typeRow.addView(send, ui.margins(Ui.lp(sz, sz), 0, 0, 4, 0));
        send.setVisibility(View.GONE);
        pill.addView(typeRow, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        listenRow = ui.row();
        bars = new LevelBars(c, ui.primary);
        listenRow.addView(bars, ui.margins(Ui.lp(ui.dp(30), ui.dp(20)), compact ? 12 : 16, 0, 0, 0));
        partial = ui.text("", compact ? 14 : 16, ui.onSurface, false);
        partial.setHintTextColor(ui.primary);
        partial.setMaxLines(4);
        partial.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        partial.setPadding(0, ui.dp(6), 0, ui.dp(6));
        listenRow.addView(partial, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 10, 0, 0, 0));
        if (onKeyboard != null) { // במכשיר מקשים אין כפתור מקלדת: מקלידים ישר במקשים (18.12.2026)
            ImageView kb = ui.icon(R.drawable.ic_keyboard, "הקלדה במקום דיבור", 0, ui.onSurfaceVariant, compact ? 36 : 44);
            kb.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    typeInstead = true;
                    onKeyboard.run();
                }
            });
            listenRow.addView(kb, ui.margins((LinearLayout.LayoutParams) kb.getLayoutParams(), 0, 0, 4, 0));
        }
        listenRow.setVisibility(View.GONE);
        pill.addView(listenRow, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));

        root.addView(pill, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        int m = ui.dp(compact ? 40 : 48);
        root.addView(mic, ui.margins(Ui.lp(m, m), compact ? 6 : 8, 0, 0, 0));
    }

    private void paint() {
        pill.setBackgroundDrawable(on ? listening : input.hasFocus() ? focused : normal);
    }

    /** מצב ההקשבה: listening/processing - הגלולה מציגה עוצמה ומה שנשמע; hint - המצב (כשעוד לא נשמע כלום). */
    void state(boolean listening, boolean processing, String hint) {
        boolean show = listening || processing;
        if (show && !on) {
            typeInstead = false;
            partial.setText("");
        }
        on = show;
        partial.setHint(hint);
        bars.setActive(listening, processing);
        bars.setVisibility(show ? View.VISIBLE : View.GONE);
        // השדה נעלם בזמן ההקשבה: אם הוא היה בפוקוס, הפוקוס עובר למיקרופון ולא קופץ להגדרות שבראש המסך
        if (show && typeRow.findFocus() != null) mic.requestFocus();
        typeRow.setVisibility(show ? View.GONE : View.VISIBLE);
        listenRow.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) textChanged();
        paint();
    }

    void level(float v) {
        bars.setLevel(v);
    }

    void partial(String text) {
        partial.setText(text);
    }

    /** כפתור השליחה רק כשיש מה לשלוח (בשדה ריק - אישור/המיקרופון). */
    void textChanged() {
        boolean has = input.length() > 0 && !on;
        if (!has && send.hasFocus()) input.requestFocus();
        send.setVisibility(has ? View.VISIBLE : View.GONE);
    }

    /** נלחץ "הקלדה" בזמן ההקשבה: הטקסט הסופי נכנס לשדה ולא נשלח (פעם אחת). */
    boolean takeTypeInstead() {
        boolean t = typeInstead;
        typeInstead = false;
        return t;
    }
}
