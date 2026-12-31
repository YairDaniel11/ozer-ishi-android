package il.ozerishi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.StateListDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;

/**
 * הורדת ספרים ומאגרי ZIM (23.12.2026: "בצורה ויזואלית יפה יותר, עם חלונית חיפוש למעלה"): שדה חיפוש, כותרת לכל קבוצה,
 * ובכל שורה השם, הגודל והמצב - "הורדה", אחוזים עם פס, או "בטלפון". ההורדות עצמן ב-Downloads וממשיכות ביציאה מהמסך.
 * במקשים: חצים ו-OK, חץ למעלה מהשורה הראשונה או ✱ = שדה החיפוש.
 */
public class DownloadsActivity extends Activity {
    /** רק מאגרי ה-ZIM; בלעדיו - רק ספרים (23.12.2026: "נכנסתי להוריד קובצי ZIM, למה מופיעים הספרים?"). */
    static final String ZIM = "zim";
    /** הורדה גדולה מזה - קודם שואלים. */
    private static final long ASK_FROM = 50L * 1024 * 1024;

    static Intent intent(Context c, boolean zim) {
        Intent i = new Intent(c, DownloadsActivity.class);
        i.putExtra(ZIM, zim);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    private Ui ui;
    private EditText field;
    private TextView empty;
    private ProgressBar spin;
    private ListView list;
    private List<Downloads.Item> books = new ArrayList<>(), zims = new ArrayList<>();
    private String booksError;
    private int loading;
    private boolean zimOnly;
    /** Downloads.Item, או String = כותרת / הודעה. */
    private final List<Object> shown = new ArrayList<>();
    private final Rows rows = new Rows();

    @Override
    protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        ui = new Ui(this);
        ui.styleWindow(this);
        zimOnly = getIntent().getBooleanExtra(ZIM, false);
        build();
        load();
    }

    /** ההתראה של הורדה מהסוג השני, כשהמסך כבר פתוח. */
    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        if (i.getBooleanExtra(ZIM, false) == zimOnly) return;
        setIntent(i);
        recreate();
    }

    @Override
    protected void onResume() {
        super.onResume();
        Downloads.onChange = new Runnable() {
            @Override public void run() { rows.notifyDataSetChanged(); }
        };
        rows.notifyDataSetChanged();
    }

    @Override
    protected void onPause() {
        Downloads.onChange = null;
        super.onPause();
    }

    // ---------- המסך ----------

    private void build() {
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.surface);
        if (android.os.Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true);
        TextView head = ui.text(zimOnly ? "הורדת מאגרים" : "הורדת ספרים", 20, ui.onSurface, true);
        head.setPadding(ui.dp(18), ui.dp(8), ui.dp(18), ui.dp(4));
        root.addView(head);

        field = new EditText(this);
        field.setSingleLine(true);
        field.setHint(zimOnly ? "חיפוש: מילון, ויקי..." : "חיפוש: תנ״ך, הלכה, תלמוד...");
        field.setTextColor(ui.onSurface);
        field.setHintTextColor(ui.onSurfaceVariant);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * ui.scale);
        field.setBackgroundDrawable(ui.states(ui.surfaceHigh, ui.onSurface, 22));
        field.setPadding(ui.dp(16), ui.dp(9), ui.dp(16), ui.dp(9));
        if (android.os.Build.VERSION.SDK_INT >= 17) field.setTextDirection(View.TEXT_DIRECTION_RTL);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        root.addView(field, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 12, 2, 12, 6));
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable e) { fill(); }
        });
        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (e == null || e.getAction() == KeyEvent.ACTION_DOWN) toList();
                return true;
            }
        });

        LinearLayout busy = ui.row();
        busy.setPadding(ui.dp(18), ui.dp(4), ui.dp(18), ui.dp(4));
        spin = new ProgressBar(this, null, android.R.attr.progressBarStyleSmall);
        busy.addView(spin, ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 0, 10, 0));
        empty = ui.text("", 15, ui.onSurfaceVariant, false);
        busy.addView(empty, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(busy);

        list = new ListView(this);
        list.setAdapter(rows);
        list.setDivider(null);
        list.setDividerHeight(ui.dp(6));
        list.setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(10));
        list.setClipToPadding(false);
        list.setScrollBarStyle(View.SCROLLBARS_OUTSIDE_OVERLAY);
        // המסגרת על השורה עצמה (Rows): ברירת המחדל של ListView מצוירת מתחת לכרטיס ולא נראית
        list.setSelector(new android.graphics.drawable.ColorDrawable(0));
        list.setCacheColorHint(0);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> l, View v, int i, long id) {
                if (i >= 0 && i < shown.size() && shown.get(i) instanceof Downloads.Item) tap((Downloads.Item) shown.get(i));
            }
        });
        root.addView(list, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 2; }
        @Override public int getItemViewType(int i) { return shown.get(i) instanceof Downloads.Item ? 0 : 1; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return i < shown.size() && shown.get(i) instanceof Downloads.Item; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            Object o = shown.get(i);
            if (!(o instanceof Downloads.Item)) {
                TextView t = old instanceof TextView ? (TextView) old : ui.text("", 14, ui.primary, true);
                t.setPadding(ui.dp(8), ui.dp(i == 0 ? 4 : 12), ui.dp(8), ui.dp(2));
                t.setText((String) o);
                return t;
            }
            Card c = old instanceof Card ? (Card) old : new Card(DownloadsActivity.this);
            c.set((Downloads.Item) o);
            return c;
        }
    }

    /** שורה: שם וגודל מימין, מצב משמאל, ופס התקדמות בתחתית בזמן הורדה. */
    private final class Card extends LinearLayout {
        private final TextView name, sub, badge;
        private final ProgressBar bar;

        Card(Context c) {
            super(c);
            setOrientation(VERTICAL);
            StateListDrawable s = new StateListDrawable();
            GradientDrawable on = ui.shape(Ui.mix(ui.surfaceContainer, ui.primaryContainer, 0.7f), 16);
            on.setStroke(ui.dp(3), ui.ring);
            s.addState(new int[]{android.R.attr.state_pressed}, ui.shape(ui.surfaceHigh, 16));
            s.addState(new int[]{android.R.attr.state_selected}, on);
            s.addState(new int[]{}, ui.shape(ui.surfaceContainer, 16));
            setBackgroundDrawable(s);
            setPadding(ui.dp(14), ui.dp(9), ui.dp(14), ui.dp(9));
            LinearLayout r = ui.row();
            LinearLayout t = ui.column();
            name = ui.text("", 17, ui.onSurface, true);
            name.setMaxLines(2);
            sub = ui.text("", 13, ui.onSurfaceVariant, false);
            t.addView(name);
            t.addView(sub);
            r.addView(t, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            badge = ui.text("", 13, ui.primary, true);
            badge.setGravity(Gravity.CENTER);
            badge.setSingleLine(true);
            badge.setPadding(ui.dp(10), ui.dp(4), ui.dp(10), ui.dp(4));
            r.addView(badge, ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 8, 0, 0, 0));
            addView(r);
            bar = new ProgressBar(c, null, android.R.attr.progressBarStyleHorizontal);
            LayerDrawable d = new LayerDrawable(new android.graphics.drawable.Drawable[]{ui.shape(ui.surfaceHigh, 3),
                    new ClipDrawable(ui.shape(ui.primary, 3), Gravity.RIGHT, ClipDrawable.HORIZONTAL)});
            d.setId(0, android.R.id.background);
            d.setId(1, android.R.id.progress);
            bar.setProgressDrawable(d);
            bar.setIndeterminate(false);
            bar.setMax(100);
            addView(bar, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(6)), 0, 8, 0, 0));
        }

        void set(Downloads.Item i) {
            Downloads.State s = Downloads.state(i);
            int st = s == null ? Downloads.IDLE : s.state;
            name.setText(i.title);
            String line = st == Downloads.FAILED ? "לא הצליח: " + s.error : i.sizes() + (i.note.length() > 0 ? (i.size > 0 ? " · " : "") + i.note : "");
            sub.setText(line);
            sub.setTextColor(st == Downloads.FAILED ? ui.error : ui.onSurfaceVariant);
            boolean run = st == Downloads.RUNNING || st == Downloads.WAITING;
            boolean here = !run && (st == Downloads.DONE || i.have != null && !i.other);
            badge.setText(st == Downloads.RUNNING ? s.pct + "%" : run ? "ממתין" : here ? "✓ בטלפון" : st == Downloads.FAILED ? "שוב" : i.other ? "עדכון" : i.closed ? "עוד לא" : "הורדה");
            boolean not = i.closed && !here && !run;
            badge.setTextColor(here || not ? ui.onSurfaceVariant : run ? ui.primary : ui.onPrimaryContainer);
            badge.setBackgroundDrawable(here || run || not ? null : ui.shape(ui.primaryContainer, 14));
            bar.setVisibility(st == Downloads.RUNNING ? VISIBLE : GONE);
            if (st == Downloads.RUNNING) bar.setProgress(s.pct);
        }
    }

    // ---------- הרשימה ----------

    private void load() {
        loading = 1;
        booksError = null;
        fill();
        if (zimOnly) {
            new Thread(new Runnable() {
                @Override public void run() {
                    String[] e = {null};
                    List<Downloads.Item> l = Downloads.zims(DownloadsActivity.this, e);
                    got(null, l, e[0]);
                }
            }, "zim-list").start();
            return;
        }
        new Thread(new Runnable() {
            @Override public void run() {
                List<Downloads.Item> l = new ArrayList<>();
                String e = null;
                try {
                    l = Downloads.books(DownloadsActivity.this);
                } catch (Throwable t) {
                    e = Updater.canDownload() ? "לא הצלחתי לקבל את רשימת הספרים: " + Files.why(t) : Downloads.NO_NET;
                }
                got(l, null, e);
            }
        }, "books-list").start();
    }

    private void got(final List<Downloads.Item> b, final List<Downloads.Item> z, final String err) {
        runOnUiThread(new Runnable() {
            @Override public void run() {
                if (isFinishing()) return;
                loading--;
                if (b != null) {
                    books = b;
                } else {
                    zims = z;
                }
                booksError = err;
                boolean first = shown.isEmpty();
                fill();
                if (first && field.length() == 0 && !shown.isEmpty()) select();
            }
        });
    }

    /** ממקד את השורה הראשונה. */
    private void select() {
        for (int i = 0; i < shown.size(); i++) {
            if (!(shown.get(i) instanceof Downloads.Item)) continue;
            list.requestFocus();
            list.setSelectionFromTop(i, ui.dp(34));
            return;
        }
    }

    private void fill() {
        String n = SeforimRef.norm(field.getText().toString());
        shown.clear();
        // הקבוצות לפי הסדר שברשימה ("ספרי יסוד" ראשונים)
        List<Downloads.Item> all = new ArrayList<>(books);
        all.addAll(zims);
        List<String> groups = new ArrayList<>();
        for (Downloads.Item i : all) if (!groups.contains(i.group)) groups.add(i.group);
        for (String g : groups) {
            boolean head = false;
            for (Downloads.Item i : all) {
                if (!i.group.equals(g) || !match(i, n)) continue;
                if (!head) shown.add(g);
                head = true;
                shown.add(i);
            }
        }
        rows.notifyDataSetChanged();
        String m = loading > 0 ? "בודק מה אפשר להוריד..."
                : booksError != null ? booksError + (shown.isEmpty() ? "" : " אלה המאגרים שכבר בטלפון.")
                : shown.isEmpty() ? (n.length() > 0 ? "אין ברשימה \"" + field.getText().toString().trim() + "\"" : "אין עדיין קבצים להורדה.")
                : !zimOnly && n.length() == 0 && !Prefs.otzariaOpen(this) ? "ספרי אוצריא עוד לא נפתחו להורדה. הם מופיעים בסוף הרשימה." : "";
        empty.setText(m);
        ((View) empty.getParent()).setVisibility(m.length() == 0 ? View.GONE : View.VISIBLE);
        spin.setVisibility(loading > 0 ? View.VISIBLE : View.GONE);
    }

    private static boolean match(Downloads.Item i, String n) {
        if (n.length() == 0) return true;
        String x = SeforimRef.norm(i.title + " " + i.group);
        for (String w : n.split(" ")) if (!x.contains(w)) return false;
        return true;
    }

    private void tap(final Downloads.Item i) {
        if (i.closed) {
            ui.message(i.title, (i.have != null ? "כבר בטלפון:\n" + i.have.getAbsolutePath() + "\n\n" : "") + "הספרים של אוצריא מחכים לאישור, ולכן עוד אי אפשר להוריד אותם מכאן."
                    + "\n\nאחרי האישור הם ייפתחו כאן לבד, בלי לעדכן את העוזר.");
            return;
        }
        Downloads.State s = Downloads.state(i);
        if (s != null && (s.state == Downloads.RUNNING || s.state == Downloads.WAITING)) {
            ui.confirm("לעצור את ההורדה?", i.title + (i.kind == Downloads.ZIM ? ". מה שכבר ירד נשמר, ואפשר להמשיך אחר כך." : ""), "לעצור", "להמשיך להוריד", new Runnable() {
                @Override public void run() { Downloads.cancel(i); }
            }, null);
            return;
        }
        final Runnable go = new Runnable() {
            @Override public void run() { Downloads.start(DownloadsActivity.this, i); }
        };
        if (i.have != null && !i.other) {
            ui.confirm(i.title, "כבר בטלפון:\n" + i.have.getAbsolutePath()
                    + (i.kind == Downloads.ZIM ? "\n\nשואלים את העוזר על ערך, למשל \"מה זה חולין\", והוא מחפש גם בקובץ הזה." : ""), "להוריד שוב", "סגירה", go, null);
        } else if (i.size > ASK_FROM) {
            ui.confirm("להוריד את " + i.title + "?", i.sizes() + ". עדיף ברשת WiFi. אפשר לצאת מהמסך, וההורדה תמשיך.", "הורדה", "ביטול", go, null);
        } else {
            go.run();
        }
    }

    // ---------- מקשים ----------

    private void toList() {
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(field.getWindowToken(), 0);
        select();
    }

    @Override
    public void onBackPressed() {
        if (field.getText().length() > 0) field.setText("");
        else super.onBackPressed();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (k == KeyEvent.KEYCODE_STAR || k == KeyEvent.KEYCODE_SEARCH) {
            if (!down && !field.isFocused()) {
                field.requestFocus();
                InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                if (im != null) im.showSoftInput(field, 0);
            }
            return true;
        }
        if (down && k == KeyEvent.KEYCODE_DPAD_UP && list.isFocused() && list.getSelectedItemPosition() <= 1) {
            field.requestFocus();
            return true;
        }
        if (down && k == KeyEvent.KEYCODE_DPAD_DOWN && field.isFocused()) {
            select();
            return true;
        }
        return super.dispatchKeyEvent(e);
    }
}
