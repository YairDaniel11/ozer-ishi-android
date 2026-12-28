package il.ozerishi;

import android.app.Activity;
import android.app.Dialog;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * מערכת העיצוב: ערכות צבע בסגנון Material 3 שנגזרות מצבע בסיס, ורכיבים (כפתורים, צ'יפים, כרטיסים,
 * דיאלוגים) שנבנים בקוד עם מצבי לחיצה ומיקוד - בלי AndroidX ובלי XML לכל צבע, ועובד מ-API 19.
 * מיקוד במקשים מסומן בטבעת עבה וברקע מודגש, כדי שתמיד יהיה ברור איפה אתה.
 */
final class Ui {

    // ---------- ערכות צבע ----------

    static final String[] PALETTE_NAMES = {"ענבר", "טורקיז", "כחול", "סגול", "ירוק", "אפור"};
    static final int[] PALETTE_SEEDS = {0xFF9A4A16, 0xFF006A60, 0xFF2F5DA8, 0xFF6750A4, 0xFF3B6D11, 0xFF5F5E5A};

    final boolean dark;
    final int primary, onPrimary, primaryContainer, onPrimaryContainer;
    final int surface, surfaceContainer, surfaceHigh, onSurface, onSurfaceVariant, outline;
    final int error, errorContainer, onErrorContainer, ring;
    final float scale;
    private final Context ctx;
    private final float density;

    Ui(Context c) {
        ctx = c;
        density = c.getResources().getDisplayMetrics().density;
        scale = Prefs.SIZES[Math.max(0, Math.min(Prefs.SIZES.length - 1, Prefs.textSize(c)))];
        int p = Math.max(0, Math.min(PALETTE_SEEDS.length - 1, Prefs.palette(c)));
        int seed = PALETTE_SEEDS[p];
        dark = isDark(c);
        int white = Color.WHITE, black = Color.BLACK;
        if (!dark) {
            primary = seed;
            onPrimary = white;
            primaryContainer = mix(seed, white, 0.80f);
            onPrimaryContainer = mix(seed, black, 0.55f);
            surface = mix(seed, white, 0.965f);
            surfaceContainer = mix(seed, white, 0.915f);
            surfaceHigh = mix(seed, white, 0.865f);
            onSurface = mix(seed, black, 0.82f);
            error = 0xFFBA1A1A;
            errorContainer = 0xFFFFDAD6;
            onErrorContainer = 0xFF410002;
            ring = mix(seed, black, 0.45f);
        } else {
            primary = mix(seed, white, 0.50f);
            onPrimary = mix(seed, black, 0.70f);
            primaryContainer = mix(seed, black, 0.45f);
            onPrimaryContainer = mix(seed, white, 0.82f);
            surface = mix(seed, black, 0.90f);
            surfaceContainer = mix(seed, black, 0.84f);
            surfaceHigh = mix(seed, black, 0.77f);
            onSurface = mix(seed, white, 0.90f);
            error = 0xFFFFB4AB;
            errorContainer = 0xFF93000A;
            onErrorContainer = 0xFFFFDAD6;
            ring = mix(seed, white, 0.78f);
        }
        onSurfaceVariant = mix(onSurface, surface, 0.30f);
        outline = mix(onSurface, surface, 0.55f);
    }

    static boolean systemDark(Context c) {
        int night = c.getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        return night == Configuration.UI_MODE_NIGHT_YES;
    }

    static boolean isDark(Context c) {
        int m = Prefs.mode(c);
        if (m == Prefs.MODE_DARK) return true;
        if (m == Prefs.MODE_LIGHT) return false;
        return systemDark(c);
    }

    static int mix(int a, int b, float t) {
        int r = (int) (Color.red(a) + (Color.red(b) - Color.red(a)) * t);
        int g = (int) (Color.green(a) + (Color.green(b) - Color.green(a)) * t);
        int bl = (int) (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * t);
        return Color.rgb(r, g, bl);
    }

    static int alpha(int color, float a) {
        return (color & 0x00FFFFFF) | ((int) (a * 255) << 24);
    }

    int dp(float v) {
        return Math.round(v * density);
    }

    // ---------- ערכת נושא לחלון ----------

    /** לפני super.onCreate: ערכת בסיס כהה/בהירה (שדות טקסט, גלילה). */
    static void applyTheme(Activity a) {
        a.setTheme(isDark(a) ? R.style.AppDark : R.style.AppLight);
    }

    /** צבעי שורת המצב והניווט (API 21+), ואייקונים כהים על רקע בהיר (API 23+/26+). */
    void styleWindow(Activity a) {
        Window w = a.getWindow();
        w.setBackgroundDrawable(new ColorDrawable(surface));
        if (Build.VERSION.SDK_INT >= 21) {
            w.setStatusBarColor(surface);
            w.setNavigationBarColor(surfaceContainer);
        }
        View decor = w.getDecorView();
        if (Build.VERSION.SDK_INT >= 17) decor.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        if (Build.VERSION.SDK_INT >= 23) {
            int f = decor.getSystemUiVisibility();
            f = dark ? f & ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR : f | View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                f = dark ? f & ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR : f | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
            decor.setSystemUiVisibility(f);
        }
    }

    // ---------- רקעים ----------

    GradientDrawable shape(int fill, float radiusDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        return g;
    }

    /** רקע עם מצבי לחיצה ומיקוד: שכבת מצב (כמו M3) וטבעת מיקוד. content = צבע התוכן שעל הרקע. */
    Drawable states(int fill, int content, float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable pressed = shape(mix(fill, content, 0.16f), radiusDp);
        GradientDrawable focused = shape(mix(fill, content, 0.12f), radiusDp);
        focused.setStroke(dp(3), ring);
        GradientDrawable focusedPressed = shape(mix(fill, content, 0.20f), radiusDp);
        focusedPressed.setStroke(dp(3), ring);
        s.addState(new int[]{android.R.attr.state_focused, android.R.attr.state_pressed}, focusedPressed);
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{android.R.attr.state_selected}, focused);
        s.addState(new int[]{}, shape(fill, radiusDp));
        return s;
    }

    /** רקע שקוף שמופיע רק בלחיצה/מיקוד (שורות רשימה, כפתורי אייקון). */
    Drawable ghost(float radiusDp) {
        StateListDrawable s = new StateListDrawable();
        GradientDrawable pressed = shape(alpha(onSurface, 0.12f), radiusDp);
        GradientDrawable focused = shape(alpha(onSurface, 0.08f), radiusDp);
        focused.setStroke(dp(3), ring);
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, new ColorDrawable(Color.TRANSPARENT));
        return s;
    }

    // ---------- טקסט ----------

    TextView text(CharSequence s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp * scale);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setLineSpacing(0, 1.15f);
        t.setGravity(Gravity.START);
        if (Build.VERSION.SDK_INT >= 17) t.setTextDirection(View.TEXT_DIRECTION_RTL);
        return t;
    }

    // ---------- כפתורים ----------

    private TextView button(CharSequence label, int fill, int content, float sp, float radius) {
        TextView b = text(label, sp, content, true);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setFocusable(true);
        b.setClickable(true);
        b.setBackgroundDrawable(states(fill, content, radius));
        b.setMinHeight(dp(44));
        b.setPadding(dp(18), dp(8), dp(18), dp(8));
        return b;
    }

    TextView filled(CharSequence label) {
        return button(label, primary, onPrimary, 15, 22);
    }

    TextView tonal(CharSequence label) {
        return button(label, primaryContainer, onPrimaryContainer, 15, 22);
    }

    /** צ'יפ: רקע עדין עם מסגרת דקה. */
    TextView chip(CharSequence label) {
        TextView b = text(label, 14, onSurface, false);
        b.setGravity(Gravity.CENTER);
        b.setSingleLine(true);
        b.setFocusable(true);
        b.setClickable(true);
        StateListDrawable s = new StateListDrawable();
        GradientDrawable normal = shape(surface, 12);
        normal.setStroke(dp(1), outline);
        GradientDrawable pressed = shape(mix(surface, onSurface, 0.14f), 12);
        pressed.setStroke(dp(1), outline);
        GradientDrawable focused = shape(primaryContainer, 12);
        focused.setStroke(dp(3), ring);
        s.addState(new int[]{android.R.attr.state_pressed}, pressed);
        s.addState(new int[]{android.R.attr.state_focused}, focused);
        s.addState(new int[]{}, normal);
        b.setBackgroundDrawable(s);
        b.setMinHeight(dp(40));
        b.setPadding(dp(14), dp(6), dp(14), dp(6));
        return b;
    }

    /** כפתור אייקון עגול. fill=0 -> שקוף. */
    ImageView icon(int res, String desc, int fill, int tint, float sizeDp) {
        ImageView v = new ImageView(ctx);
        v.setImageResource(res);
        v.setColorFilter(tint, PorterDuff.Mode.SRC_IN);
        v.setScaleType(ImageView.ScaleType.CENTER);
        v.setContentDescription(desc);
        v.setFocusable(true);
        v.setClickable(true);
        v.setBackgroundDrawable(fill == 0 ? ghost(sizeDp / 2) : states(fill, tint, sizeDp / 2));
        v.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return v;
    }

    // ---------- מכלים ----------

    LinearLayout column() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    LinearLayout row() {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    LinearLayout card(int fill) {
        LinearLayout l = column();
        l.setBackgroundDrawable(shape(fill, 22));
        l.setPadding(dp(18), dp(14), dp(18), dp(14));
        return l;
    }

    static LinearLayout.LayoutParams lp(int w, int h) {
        return new LinearLayout.LayoutParams(w, h);
    }

    static LinearLayout.LayoutParams lp(int w, int h, float weight) {
        return new LinearLayout.LayoutParams(w, h, weight);
    }

    LinearLayout.LayoutParams margins(LinearLayout.LayoutParams p, float start, float top, float end, float bottom) {
        p.setMargins(dp(end), dp(top), dp(start), dp(bottom));
        if (Build.VERSION.SDK_INT >= 17) {
            p.setMarginStart(dp(start));
            p.setMarginEnd(dp(end));
        }
        return p;
    }

    /** כותרת מקטע קטנה בצבע הראשי. */
    TextView section(String s) {
        TextView t = text(s, 13, primary, true);
        t.setPadding(dp(20), dp(18), dp(20), dp(6));
        return t;
    }

    // ---------- דיאלוגים ----------

    interface OnChoose {
        void onChoose(int index);
    }

    private Dialog base(String title, View content) {
        final Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = column();
        box.setBackgroundDrawable(shape(surfaceHigh, 28));
        box.setPadding(dp(8), dp(20), dp(8), dp(12));
        if (Build.VERSION.SDK_INT >= 17) box.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        TextView t = text(title, 20, onSurface, true);
        t.setPadding(dp(16), 0, dp(16), dp(12));
        box.addView(t);
        box.addView(content);
        d.setContentView(box);
        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            int width = (int) (ctx.getResources().getDisplayMetrics().widthPixels * 0.92f);
            w.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        return d;
    }

    /** רשימת בחירה; הפריט הנבחר מסומן ומקבל מיקוד ראשוני. */
    Dialog choose(String title, String[] items, int selected, final OnChoose cb) {
        LinearLayout list = column();
        ScrollView sv = new ScrollView(ctx);
        sv.addView(list);
        final Dialog d = base(title, sv);
        View first = null;
        for (int i = 0; i < items.length; i++) {
            final int idx = i;
            boolean sel = i == selected;
            TextView row = text((sel ? "●  " : "○  ") + items[i], 17, sel ? primary : onSurface, sel);
            row.setFocusable(true);
            row.setClickable(true);
            row.setMinHeight(dp(52));
            row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            row.setPadding(dp(16), dp(8), dp(16), dp(8));
            row.setBackgroundDrawable(ghost(16));
            row.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    cb.onChoose(idx);
                }
            });
            list.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            if (sel || first == null) first = row;
        }
        final View focus = first;
        show(d);
        if (focus != null) focus.requestFocus();
        return d;
    }

    /** רשימה ארוכה לבחירה: ListView, כדי שגם מאות שורות ייפתחו מיד בטלפון חלש. חצים גוללים, 1-9 לא בשימוש. */
    Dialog list(String title, final java.util.List<String> items, final OnChoose cb) {
        final android.widget.ListView lv = new android.widget.ListView(ctx);
        lv.setDivider(null);
        lv.setSelector(ghost(12));
        lv.setDrawSelectorOnTop(false);
        lv.setCacheColorHint(Color.TRANSPARENT);
        lv.setFastScrollEnabled(items.size() > 60);
        lv.setAdapter(new android.widget.BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int i) { return items.get(i); }
            @Override public long getItemId(int i) { return i; }
            @Override public View getView(int i, View old, ViewGroup parent) {
                TextView v = (TextView) old;
                if (v == null) {
                    v = text("", 16, onSurface, false);
                    v.setMinHeight(dp(44));
                    v.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                    v.setPadding(dp(14), dp(6), dp(14), dp(6));
                    v.setMaxLines(2);
                    v.setEllipsize(android.text.TextUtils.TruncateAt.END);
                }
                v.setText(items.get(i));
                return v;
            }
        });
        int h = (int) (ctx.getResources().getDisplayMetrics().heightPixels * 0.62f);
        FrameLayout box = new FrameLayout(ctx);
        box.addView(lv, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                items.size() * dp(44) < h ? ViewGroup.LayoutParams.WRAP_CONTENT : h));
        final Dialog d = base(title, box);
        lv.setOnItemClickListener(new android.widget.AdapterView.OnItemClickListener() {
            @Override public void onItemClick(android.widget.AdapterView<?> p, View v, int i, long id) {
                d.dismiss();
                cb.onChoose(i);
            }
        });
        show(d);
        lv.requestFocus();
        lv.setSelection(0);
        return d;
    }

    /** הודעה עם כפתור סגירה (למשל אודות). */
    Dialog message(String title, CharSequence body) {
        return message(title, body, false);
    }

    /**
     * fromTop: טקסט ארוך (למשל הסבר ועזרה) - המיקוד על הגלילה ולא על "סגירה", כדי שהתצוגה תתחיל מלמעלה
     * ומקשי החצים יגללו (בסוף הטקסט - חץ למטה מגיע לכפתור).
     */
    Dialog message(String title, CharSequence body, boolean fromTop) {
        LinearLayout inner = column();
        TextView t = text(body, 15, onSurfaceVariant, false);
        t.setPadding(dp(16), 0, dp(16), dp(12));
        inner.addView(t);
        final ScrollView sv = new ScrollView(ctx);
        sv.addView(inner);
        if (fromTop) {
            sv.setFocusable(true);
            sv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
        }
        final Dialog d = base(title, sv);
        final TextView ok = filled("סגירה");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        FrameLayout wrap = new FrameLayout(ctx);
        wrap.setPadding(dp(16), dp(4), dp(16), dp(4));
        wrap.addView(ok, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END));
        inner.addView(wrap);
        show(d);
        if (fromTop) {
            sv.requestFocus();
            sv.post(new Runnable() {
                @Override public void run() { sv.scrollTo(0, 0); }
            });
        } else {
            ok.requestFocus();
            topFirst(sv, ok);
        }
        return d;
    }

    /**
     * חלון שהתוכן שלו גבוה מהמסך נפתח בהתחלה: המיקוד על הגלילה, והחיצים גוללים עד הכפתור.
     * המיקוד על כפתור שבסוף גלל את החלון ישר לסופו (צילומים 39-40, 22.12.2026). focused = מה שקיבל מיקוד בפתיחה.
     */
    private void topFirst(final ScrollView sv, final View focused) {
        sv.post(new Runnable() {
            @Override public void run() {
                if (sv.getChildCount() == 0 || sv.getHeight() == 0) return;
                android.graphics.Rect r = new android.graphics.Rect(0, 0, focused.getWidth(), focused.getHeight());
                try {
                    sv.offsetDescendantRectToMyCoords(focused, r);
                } catch (IllegalArgumentException e) {
                    return;
                }
                r.offset(0, sv.getScrollY()); // המיקוד אולי כבר גלל
                if (r.bottom <= sv.getHeight() + dp(4)) return; // הכל נראה כבר בפתיחה
                sv.setFocusable(true);
                sv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
                sv.requestFocus();
                sv.scrollTo(0, 0);
            }
        });
    }

    /**
     * מציג דיאלוג רק אם המסך עדיין פתוח. תשובה שמגיעה מתהליכון רקע אחרי שהמסך נסגר (למשל ייבוא/ייצוא
     * בהגדרות) גרמה ל-BadTokenException וסגרה את האפליקציה; עכשיו ההודעה פשוט לא מוצגת ונרשמת ביומן.
     */
    private void show(Dialog d) {
        if (ctx instanceof android.app.Activity) {
            android.app.Activity a = (android.app.Activity) ctx;
            if (a.isFinishing() || (android.os.Build.VERSION.SDK_INT >= 17 && a.isDestroyed())) {
                Files.log("דיאלוג לא הוצג - המסך כבר נסגר");
                return;
            }
        }
        try {
            d.show();
        } catch (android.view.WindowManager.BadTokenException e) {
            Files.log("דיאלוג לא הוצג - המסך כבר נסגר: " + Files.why(e));
        }
    }

    /** שאלה עם שני כפתורים (למשל "עדכן כעת" / "אחר כך"). */
    Dialog confirm(String title, String body, String yes, String no, final Runnable onYes, final Runnable onNo) {
        LinearLayout inner = column();
        TextView t = text(body, 15, onSurfaceVariant, false);
        t.setPadding(dp(16), 0, dp(16), dp(12));
        inner.addView(t);
        final ScrollView sv = new ScrollView(ctx);
        sv.addView(inner);
        final Dialog d = base(title, sv);
        TextView ok = filled(yes);
        TextView later = tonal(no);
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (onYes != null) onYes.run();
            }
        });
        later.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                if (onNo != null) onNo.run();
            }
        });
        d.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
            @Override public void onCancel(android.content.DialogInterface di) {
                if (onNo != null) onNo.run();
            }
        });
        inner.addView(pair(later, ok));
        show(d);
        ok.requestFocus();
        topFirst(sv, ok);
        return d;
    }

    /**
     * שורת כפתורים של חלון אישור - כלל קבוע בכל המסכים: הכפתורים מתחלקים שווה על כל הרוחב,
     * הביטול מימין (ראשון) והאישור/השמירה משמאל (אחרון). סדר הפרמטרים = מימין לשמאל.
     */
    LinearLayout pair(View... rightToLeft) {
        LinearLayout bar = row();
        if (Build.VERSION.SDK_INT >= 17) bar.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        bar.setPadding(dp(16), dp(4), dp(16), dp(4));
        for (int i = rightToLeft.length - 1; i >= 0; i--) { // ב-LTR מוסיפים משמאל לימין
            View b = rightToLeft[i];
            if (b instanceof TextView) {
                ((TextView) b).setGravity(Gravity.CENTER);
                ((TextView) b).setSingleLine(false);
                ((TextView) b).setMaxLines(2);
                // שלושה כפתורים ומעלה: פחות ריפוד בצדדים, כדי שהמילים לא יישברו באמצע
                if (rightToLeft.length >= 3) b.setPadding(dp(6), b.getPaddingTop(), dp(6), b.getPaddingBottom());
            }
            LinearLayout.LayoutParams p = lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            p.setMargins(i == rightToLeft.length - 1 ? 0 : dp(4), 0, i == 0 ? 0 : dp(4), 0);
            bar.addView(b, p);
        }
        return bar;
    }

    static final class Progress {
        Dialog dialog;
        TextView text;
    }

    /** חלון התקדמות (טקסט שמתעדכן) עם כפתור ביטול אופציונלי. */
    Progress progress(String title, String body, final Runnable onCancel) {
        LinearLayout inner = column();
        final Progress p = new Progress();
        p.text = text(body, 17, onSurface, false);
        p.text.setPadding(dp(16), 0, dp(16), dp(12));
        inner.addView(p.text);
        p.dialog = base(title, inner);
        p.dialog.setCancelable(onCancel != null);
        if (onCancel != null) {
            TextView stop = tonal("ביטול");
            stop.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    p.dialog.dismiss();
                    onCancel.run();
                }
            });
            p.dialog.setOnCancelListener(new android.content.DialogInterface.OnCancelListener() {
                @Override public void onCancel(android.content.DialogInterface di) { onCancel.run(); }
            });
            FrameLayout wrap = new FrameLayout(ctx);
            wrap.setPadding(dp(16), dp(4), dp(16), dp(4));
            wrap.addView(stop, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START)); // ביטול - מימין
            inner.addView(wrap);
        }
        show(p.dialog);
        return p;
    }

    interface OnText {
        void onText(String text);
    }

    /** שדה טקסט עם כפתור שמירה. */
    Dialog input(String title, String value, final OnText cb) {
        return input(title, value, cb, null, null);
    }

    /** שדה טקסט עם כפתור שמירה, וכפתור נוסף (למשל "אמור את השם"). altLabel = null - בלי. */
    Dialog input(String title, String value, final OnText cb, String altLabel, final Runnable alt) {
        LinearLayout inner = column();
        final android.widget.EditText e = new android.widget.EditText(ctx);
        e.setText(value);
        e.setSingleLine(true);
        e.setTextColor(onSurface);
        e.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        if (value != null) e.setSelection(value.length());
        LinearLayout.LayoutParams elp = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        elp.setMargins(dp(16), 0, dp(16), dp(8));
        inner.addView(e, elp);
        final Dialog d = base(title, inner);
        TextView ok = filled("שמירה");
        ok.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                d.dismiss();
                cb.onText(e.getText().toString().trim());
            }
        });
        TextView cancel = tonal("ביטול");
        cancel.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { d.dismiss(); }
        });
        if (altLabel != null) {
            TextView other = tonal(altLabel);
            other.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    d.dismiss();
                    alt.run();
                }
            });
            // שלושה כפתורים בשורה אחת נשברו באמצע מילה במסך צר ("שמיר/ה" - צילום 19): הכפתור הנוסף בשורה משלו
            LinearLayout top = pair(other);
            inner.addView(top);
            inner.addView(pair(cancel, ok));
        } else {
            inner.addView(pair(cancel, ok));
        }
        // במקשים: חץ למטה או "סיום" מהשדה מגיעים לשמירה. בלי זה המיקוד עבר ל"ביטול", שמתחת לתחילת הטקסט (צילום 2, 22.12.2026)
        final TextView save = ok;
        if (Build.VERSION.SDK_INT >= 17) {
            save.setId(View.generateViewId());
            e.setNextFocusDownId(save.getId());
        }
        e.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
        e.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, android.view.KeyEvent k) {
                if (k == null || k.getAction() == android.view.KeyEvent.ACTION_DOWN) {
                    android.view.inputmethod.InputMethodManager im = (android.view.inputmethod.InputMethodManager)
                            ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (im != null) im.hideSoftInputFromWindow(e.getWindowToken(), 0);
                    save.requestFocus();
                }
                return true;
            }
        });
        show(d);
        e.requestFocus();
        return d;
    }

    /** רשימה ארוכה (למשל כל האפליקציות) עם שדה סינון מעליה. מוצגות עד 150 שורות מתאימות. */
    Dialog pick(String title, final String[] items, final OnChoose cb) {
        return pick(title, items, cb, false);
    }

    /**
     * searchOnly: חלון חיפוש - מתחת לשדה לא מופיע כלום עד שמקלידים ויש התאמות
     * (21.12.2026: בחיפוש בהגדרות הופיעה כל רשימת ההגדרות לפני שהוקלד משהו).
     */
    Dialog pick(String title, final String[] items, final OnChoose cb, final boolean searchOnly) {
        LinearLayout inner = column();
        final android.widget.EditText filter = new android.widget.EditText(ctx);
        filter.setSingleLine(true);
        filter.setHint("סינון לפי שם...");
        filter.setTextColor(onSurface);
        filter.setHintTextColor(onSurfaceVariant);
        filter.setTextSize(TypedValue.COMPLEX_UNIT_SP, 17);
        LinearLayout.LayoutParams flp = lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        flp.setMargins(dp(16), 0, dp(16), dp(8));
        inner.addView(filter, flp);
        final LinearLayout list = column();
        ScrollView sv = new ScrollView(ctx);
        sv.addView(list);
        inner.addView(sv, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        final Dialog d = base(title, inner);
        final Runnable fill = new Runnable() {
            @Override public void run() {
                list.removeAllViews();
                String q = filter.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
                if (searchOnly && q.length() == 0) return;
                int shown = 0;
                for (int i = 0; i < items.length && shown < 150; i++) {
                    if (q.length() > 0 && !items[i].toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
                    final int idx = i;
                    TextView row = text(items[i], 17, onSurface, false);
                    row.setFocusable(true);
                    row.setClickable(true);
                    row.setMinHeight(dp(52));
                    row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                    row.setPadding(dp(16), dp(8), dp(16), dp(8));
                    row.setBackgroundDrawable(ghost(16));
                    row.setOnClickListener(new View.OnClickListener() {
                        @Override public void onClick(View v) {
                            d.dismiss();
                            cb.onChoose(idx);
                        }
                    });
                    list.addView(row, lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    shown++;
                }
                if (shown == 0) {
                    TextView none = text(items.length == 0 ? "הרשימה ריקה" : "אין התאמות", 15, onSurfaceVariant, false);
                    none.setPadding(dp(16), dp(8), dp(16), dp(8));
                    list.addView(none);
                }
            }
        };
        filter.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void afterTextChanged(android.text.Editable e) { fill.run(); }
        });
        fill.run();
        show(d);
        // במקשים: המיקוד מתחיל ברשימה (חץ למעלה = הסינון); במגע - אפשר להקליד מיד
        View first = !searchOnly && list.getChildCount() > 0 && list.getChildAt(0).isFocusable() ? list.getChildAt(0) : filter;
        first.requestFocus();
        return d;
    }

    /** כפתור לכל רוחב החלון, עם טקסט מיושר לימין (נושא, שאלה). */
    View wide(String label, final Runnable go) {
        TextView b = text(label, 17, onSurface, false);
        b.setFocusable(true);
        b.setClickable(true);
        b.setMinHeight(dp(48));
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(dp(16), dp(8), dp(16), dp(8));
        b.setBackgroundDrawable(ghost(16));
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { go.run(); }
        });
        return b;
    }

    /** מה שבמירכאות (בקשה לדוגמה) - מודגש בצבע. */
    CharSequence quoted(String s) {
        android.text.SpannableString out = new android.text.SpannableString(s);
        java.util.regex.Matcher m = QUOTED.matcher(s);
        while (m.find()) {
            out.setSpan(new android.text.style.ForegroundColorSpan(onSurface), m.start(1), m.end(1), 0);
            out.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), m.start(1), m.end(1), 0);
        }
        return out;
    }

    /** מירכאות פותחות (אחרי רווח) עד סוגרות (לפני רווח/פיסוק) - לא גרשיים בתוך מילה (רמב"ם). */
    static final java.util.regex.Pattern QUOTED = java.util.regex.Pattern.compile(
            "(?<![\\p{L}\\p{N}])(\"[^\"]*(?:(?<=\\p{L})\"(?=\\p{L})[^\"]*)*\")(?!\\p{L})");

    /** חלון עם תוכן חופשי (שורות שנבנו בקוד) וכפתור סגירה, עם גלילה. */
    Dialog sheet(String title, LinearLayout inner) {
        return sheet(title, inner, null, null);
    }

    /** bottom - כפתורים משלו במקום "סגירה" (או null); focus - השורה שמקבלת מיקוד, או null לראשונה. */
    Dialog sheet(String title, LinearLayout inner, View bottom, View focus) {
        final ScrollView sv = new ScrollView(ctx);
        sv.addView(inner);
        final Dialog d = base(title, sv);
        View last = bottom;
        if (bottom == null) {
            TextView ok = filled("סגירה");
            ok.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { d.dismiss(); }
            });
            FrameLayout wrap = new FrameLayout(ctx);
            wrap.setPadding(dp(16), dp(4), dp(16), dp(4));
            wrap.addView(ok, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.END));
            inner.addView(wrap);
            last = ok;
        } else {
            inner.addView(bottom);
        }
        show(d);
        if (focus != null) {
            focus.requestFocus();
            return d;
        }
        // מיקוד ראשון למעלה (ולא בכפתור הסגירה שבסוף), כדי שהחלון לא ייפתח גלול לסוף
        View first = firstFocusable(inner);
        (first != null ? first : last).requestFocus();
        topFirst(sv, first != null ? first : last);
        return d;
    }

    private static View firstFocusable(View v) {
        if (v.getVisibility() != View.VISIBLE) return null; // גם הילדים של קבוצה מוסתרת לא מקבלים פוקוס
        if (v.isFocusable()) return v;
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                View f = firstFocusable(g.getChildAt(i));
                if (f != null) return f;
            }
        }
        return null;
    }
}
