package il.ozerishi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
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
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * הספרים שבטלפון (22.12.2026: "איך אני יכול לדעת מה יש"): נושא > ספר > פרק > קריאה, עם סינון וחיפוש בתוכן.
 * בנוי למקשים: חצים ו-OK ברשימה, חזור = רמה אחת למעלה, חץ למעלה מראש הרשימה = שדה ההקלדה, ✱ = ישר לשדה.
 * בקריאה (23.12.2026): למעלה/למטה (גם 2/8) מדפדפים מסך, ובקצה הקטע עוברים לקטע הסמוך; שמאלה (4) = הקטע הבא, ימינה (6) = הקודם;
 * במגע - החלקה לצדדים. תמיד רק קטע אחד בזיכרון (עד 5,000 תווים), ולכן ספר ארוך לא מכביד על המכשיר.
 * כל הגישה לקבצים בתהליכון אחד (io); רשימות ארוכות ב-ListView, שמחזיק רק את השורות שעל המסך.
 */
public class BooksActivity extends Activity {
    private static final String FILTER = "filter", QUERY = "query", BOOK = "book", LINE = "line";
    /** נפתח מההגדרות (ולא מהשיחה): חזור מחזיר לשם. */
    static final String SETTINGS = "settings";
    /** נפתח ב-# מהשיחה: בפעמים הראשונות אומרים ש-# נוספת פותחת את ההגדרות. */
    static final String POUND = "pound";

    static Intent list(Context c, String filter) {
        Intent i = new Intent(c, BooksActivity.class);
        i.putExtra(FILTER, filter == null ? "" : filter);
        return i;
    }

    static Intent search(Context c, String q) {
        Intent i = new Intent(c, BooksActivity.class);
        i.putExtra(QUERY, q);
        return i;
    }

    static Intent at(Context c, long bookId, int line) {
        Intent i = new Intent(c, BooksActivity.class);
        i.putExtra(BOOK, bookId);
        i.putExtra(LINE, line);
        return i;
    }

    /** שורה ברשימה. */
    private static final class Item {
        final String text, sub;
        final Runnable go;
        /** המילים להדגשה בצהוב ב-sub; null = בלי. */
        String mark;
        /** שורת פעולה (חיפוש, מיון) - נשארת גם בסינון. */
        final boolean action;

        Item(String text, String sub, boolean action, Runnable go) {
            this.text = text;
            this.sub = sub;
            this.action = action;
            this.go = go;
        }
    }

    /** מסך אחד במסלול: רשימה או קריאה. */
    private abstract class Page {
        String title;
        String filter = "";
        int first, top, selected;     // המקום ברשימה, לחזרה
        /** הספרים שהחיפוש בתוכן מוגבל אליהם; null = כולם. */
        List<SeforimRef.Book> scope;

        /** השורות (בתהליכון io). */
        abstract List<Item> items();

        /** בסינון: שורות שאינן ברמה הזו (כל הספרים שמתחת לנושא). null = רק items. */
        List<Item> deep() { return null; }
    }

    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final ArrayList<Page> stack = new ArrayList<>();
    private Ui ui;
    private TextView head, empty, body;
    private EditText field;
    private ListView listView;
    private ScrollView scroll;
    private ProgressBar spin;
    private LinearLayout busy;
    private float touchX, touchY;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<Item> shown = new ArrayList<>();
    private List<Item> all = new ArrayList<>(), deep;
    private final Rows rows = new Rows();
    private int job;          // מספר הטעינה האחרונה - תוצאה של טעינה ישנה נזרקת
    private boolean filling;

    @Override
    protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        ui = new Ui(this);
        ui.styleWindow(this);
        build();
        start(getIntent());
        if (b == null && getIntent().getBooleanExtra(POUND, false) && Prefs.poundHelpCount(this) < 3) {
            Prefs.addPoundHelpCount(this);
            hint("# שוב: ההגדרות");
        }
    }

    @Override
    protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        start(i);
    }

    @Override
    protected void onResume() {
        super.onResume();
        // קבצים שנוספו או נמחקו מאז הפעם הקודמת מתגלים ברקע: רשימת הנושאים מתעדכנת לבד
        Seforim.onChange = new Runnable() {
            @Override public void run() {
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (!isFinishing() && page() instanceof Root && page().filter.trim().length() == 0) show(true);
                    }
                });
            }
        };
    }

    @Override
    protected void onPause() {
        Seforim.onChange = null;
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (counting) Seforim.stop = true;
        io.shutdownNow();
        super.onDestroy();
    }

    // ---------- המסך ----------

    private void build() {
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.surface);
        if (android.os.Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true);
        head = ui.text("הספרים בטלפון", 19, ui.onSurface, true);
        head.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(2));
        head.setMaxLines(2);
        head.setEllipsize(android.text.TextUtils.TruncateAt.END);
        root.addView(head);

        field = new EditText(this);
        field.setSingleLine(true);
        field.setHint("סינון, או מילים לחיפוש בתוכן");
        field.setTextColor(ui.onSurface);
        field.setHintTextColor(ui.onSurfaceVariant);
        field.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * ui.scale);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        LinearLayout.LayoutParams fp = Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        fp.setMargins(ui.dp(12), 0, ui.dp(12), 0);
        root.addView(field, fp);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void onTextChanged(CharSequence c, int a, int b, int n) { }
            @Override public void afterTextChanged(Editable e) {
                Page p = page();
                if (filling || p == null) return;
                p.filter = e.toString();
                fill(false);
            }
        });
        // OK / אישור בשדה: חיפוש בתוכן (הסינון קורה תוך כדי הקלדה)
        field.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int id, KeyEvent e) {
                if (e != null && e.getAction() != KeyEvent.ACTION_DOWN) return true;
                find(field.getText().toString());
                return true;
            }
        });

        // חיווי: טעינה וחיפוש בתוכן (23.12.2026: "אני רוצה חיווי בעת החיפוש שלו בתוכן")
        busy = ui.row();
        busy.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        spin = new ProgressBar(this);
        busy.addView(spin, ui.margins(Ui.lp(ui.dp(30), ui.dp(30)), 0, 0, 12, 0));
        empty = ui.text("", 16, ui.onSurfaceVariant, false);
        busy.addView(empty, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        root.addView(busy);

        listView = new ListView(this);
        listView.setAdapter(rows);
        listView.setDivider(null);
        listView.setSelector(ui.ghost(14));
        listView.setCacheColorHint(0);
        listView.setFastScrollEnabled(true);
        listView.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override public void onItemClick(AdapterView<?> l, View v, int i, long id) {
                if (i >= 0 && i < shown.size() && shown.get(i).go != null) shown.get(i).go.run();
            }
        });
        root.addView(listView, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        scroll = new ScrollView(this);
        scroll.setFocusable(true);
        body = ui.text("", 18, ui.onSurface, false);
        body.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(16));
        scroll.addView(body);
        root.addView(scroll, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        setContentView(root);
    }

    /** שורת החיווי. text ריק = להסתיר. */
    private void note(String text, boolean working) {
        empty.setText(text);
        spin.setVisibility(working ? View.VISIBLE : View.GONE);
        busy.setVisibility(text.length() == 0 ? View.GONE : View.VISIBLE);
    }

    /** מתעדכן כל עוד החיפוש רץ: באיזה קובץ, כמה נמצאו, כמה שניות. */
    private void searching(final String what, final int mine) {
        if (mine != job || isFinishing()) return;
        String l = Seforim.searchLine();
        note(what + (l.length() > 0 ? "\n" + l : ""), true);
        handler.postDelayed(new Runnable() {
            @Override public void run() { if (mine == job && spin.getVisibility() == View.VISIBLE) searching(what, mine); }
        }, 400);
    }

    private final class Rows extends BaseAdapter {
        @Override public int getCount() { return shown.size(); }
        @Override public Object getItem(int i) { return shown.get(i); }
        @Override public long getItemId(int i) { return i; }

        @Override
        public View getView(int i, View old, ViewGroup parent) {
            LinearLayout l = (LinearLayout) old;
            if (l == null) {
                l = ui.column();
                l.setPadding(ui.dp(16), ui.dp(9), ui.dp(16), ui.dp(9));
                TextView t = ui.text("", 17, ui.onSurface, false);
                TextView s = ui.text("", 13, ui.onSurfaceVariant, false);
                t.setMaxLines(4);
                s.setMaxLines(3);
                l.addView(t);
                l.addView(s);
            }
            Item it = shown.get(i);
            TextView t = (TextView) l.getChildAt(0), s = (TextView) l.getChildAt(1);
            t.setText(it.text);
            t.setTextColor(it.action ? ui.primary : ui.onSurface);
            s.setText(it.sub == null ? "" : Marks.words(it.sub, it.mark, 0));
            s.setVisibility(it.sub == null || it.sub.length() == 0 ? View.GONE : View.VISIBLE);
            return l;
        }
    }

    private Page page() {
        return stack.isEmpty() ? null : stack.get(stack.size() - 1);
    }

    private void push(Page p) {
        keep();
        stack.add(p);
        show(false);
    }

    /** המקום ברשימה הנוכחית נשמר לחזרה אליה. */
    private void keep() {
        Page p = page();
        if (p == null || p instanceof Text) return;
        p.first = listView.getFirstVisiblePosition();
        View v = listView.getChildAt(0);
        p.top = v == null ? 0 : v.getTop();
        p.selected = Math.max(0, listView.getSelectedItemPosition());
    }

    private boolean back() {
        if (stack.size() <= 1) return false;
        stack.remove(stack.size() - 1);
        show(true);
        // 23.12.2026: "חיווי קטן - לחץ שוב על חזור בכדי לחזור לשיחה"
        if (stack.size() == 1) {
            hint(getIntent().getBooleanExtra(SETTINGS, false) ? "לחץ שוב על חזור כדי לחזור להגדרות" : "לחץ שוב על חזור כדי לחזור לשיחה");
        }
        return true;
    }

    private Toast toast;

    private void hint(String s) {
        if (toast != null) toast.cancel();
        toast = Toast.makeText(this, s, Toast.LENGTH_SHORT);
        toast.show();
    }

    private void show(final boolean restore) {
        final Page p = page();
        head.setText(p.title);
        hideKeyboard();
        boolean text = p instanceof Text;
        listView.setVisibility(View.GONE);
        field.setVisibility(text ? View.GONE : View.VISIBLE);
        scroll.setVisibility(View.GONE);
        filling = true;
        field.setText(p.filter);
        filling = false;
        final int mine = ++job;
        if (counting) Seforim.stop = true;
        if (p instanceof Results) searching("מחפש \"" + ((Results) p).q + "\" בתוך הספרים...", mine);
        else note("טוען...", true);
        io.execute(new Runnable() {
            @Override public void run() {
                if (mine != job) return; // יצאו מהמסך הזה עוד לפני שהתור הגיע אליו
                List<Item> l = new ArrayList<>();
                List<Item> d = null;
                String err = null;
                try {
                    l = p.items();
                    d = p.deep();
                } catch (Throwable t) {
                    Files.log("מסך הספרים: " + t);
                    err = "לא הצלחתי לקרוא מקובצי הספרים: " + Files.why(t);
                }
                final List<Item> fl = l, fd = d;
                final String fe = err;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (mine != job || isFinishing()) return;
                        head.setText(p.title);
                        if (fe != null) {
                            note(fe, false);
                            return;
                        }
                        if (p instanceof Text) {
                            showText((Text) p, false);
                            return;
                        }
                        all = fl;
                        deep = fd;
                        fill(restore);
                        listView.requestFocus();
                    }
                });
            }
        });
    }

    /** השורות לפי הסינון. */
    private void fill(boolean restore) {
        Page p = page();
        if (p == null || p instanceof Text) return;
        shown.clear();
        final String q = p.filter.trim();
        String n = SeforimRef.norm(q);
        if (n.length() > 0) {
            shown.add(new Item("לחפש \"" + q + "\" בתוך הספרים", p.scope == null ? "בכל הספרים" : "רק ב" + p.title, true, new Runnable() {
                @Override public void run() { find(q); }
            }));
        }
        String[] w = n.split(" ");
        Set<String> seen = new HashSet<>();
        add(all, n, w, seen);
        if (n.length() > 0 && deep != null) add(deep, n, w, seen);
        rows.notifyDataSetChanged();
        boolean none = shown.isEmpty();
        note(none ? "אין כאן כלום" : "", false);
        listView.setVisibility(none ? View.GONE : View.VISIBLE);
        if (restore && p.first < shown.size()) {
            final int sel = Math.min(p.selected, shown.size() - 1), first = p.first, top = p.top;
            listView.setSelectionFromTop(first, top);
            listView.post(new Runnable() {
                @Override public void run() {
                    // הבחירה חוזרת לשורה שממנה נכנסו, והגלילה נשארת
                    View v = listView.getChildAt(sel - listView.getFirstVisiblePosition());
                    listView.setSelectionFromTop(sel, v == null ? top : v.getTop());
                }
            });
        } else {
            listView.setSelection(0);
        }
    }

    private void add(List<Item> from, String n, String[] w, Set<String> seen) {
        for (Item it : from) {
            if (n.length() > 0) {
                if (it.action) continue;
                String x = SeforimRef.norm(it.text);
                boolean ok = true;
                for (String k : w) if (!x.contains(k)) ok = false;
                if (!ok || !seen.add(x)) continue;
            }
            shown.add(it);
        }
    }

    // ---------- הדפים ----------

    private void start(Intent i) {
        stack.clear();
        final String filter = i.getStringExtra(FILTER), query = i.getStringExtra(QUERY);
        Root r = new Root();
        r.filter = filter == null ? "" : filter;
        stack.add(r);
        if (query != null && query.trim().length() > 0) {
            stack.add(new Results(query.trim(), null, null));
        } else if (i.hasExtra(BOOK)) {
            stack.add(new Text(i.getLongExtra(BOOK, 0), "", i.getIntExtra(LINE, 0), null));
        }
        show(false);
    }

    /** "רש"י על שמות" וכו' - שורות של ספרים. */
    private List<Item> bookItems(List<SeforimRef.Book> l) {
        List<Item> out = new ArrayList<>();
        for (final SeforimRef.Book b : l) {
            out.add(new Item(b.title, null, false, new Runnable() {
                @Override public void run() { push(new Toc(b.id, b.title, null, -1)); }
            }));
        }
        return out;
    }

    private List<Item> nodeItems(List<SeforimCat.Node> l) {
        List<Item> out = new ArrayList<>();
        for (final SeforimCat.Node k : l) {
            int n = k.count();
            out.add(new Item("▸ " + k.title, n == 1 ? "ספר אחד" : n + " ספרים", false, new Runnable() {
                @Override public void run() { push(new Topic(k, false)); }
            }));
        }
        return out;
    }

    /** הנושאים (כל קבצי הספרים שבטלפון). */
    private final class Root extends Page {
        private List<SeforimRef.Book> books = new ArrayList<>();

        Root() {
            title = "הספרים בטלפון";
        }

        @Override
        List<Item> items() {
            String[] err = new String[1];
            books = Seforim.allBooks(BooksActivity.this, err);
            List<Item> out = new ArrayList<>();
            if (books.isEmpty()) {
                String e = err[0] == null ? "אין ספרים בקבצים שבטלפון." : err[0];
                out.add(new Item(e, null, false, null));
                if (e.contains("דחוסים")) out.add(ask("לפתוח את הקבצים הדחוסים", Seforim.UNPACK));
            } else {
                title = "הספרים בטלפון (" + books.size() + ")";
                SeforimCat.Node t = Seforim.tree(BooksActivity.this);
                if (t.kids.size() == 1) { // קובץ אחד: ישר לתוכן שלו
                    SeforimCat.Node only = t.kids.get(0);
                    title = only.title + " (" + books.size() + ")";
                    out.addAll(new Topic(only, false).items());
                } else {
                    out.addAll(nodeItems(t.kids));
                }
            }
            out.add(new Item("הורדת ספרים נוספים", "תנ״ך, משנה, תלמוד בבלי ועוד. צריך אינטרנט", true, new Runnable() {
                @Override public void run() { startActivity(DownloadsActivity.intent(BooksActivity.this, false)); }
            }));
            return out;
        }

        @Override List<Item> deep() { return bookItems(books); }
    }

    /** בקשה שנשלחת לעוזר, וחזרה למסך הראשי. */
    private Item ask(String label, final String request) {
        return new Item(label, null, true, new Runnable() {
            @Override public void run() {
                Core.get(BooksActivity.this).askOnReturn(request, false);
                startActivity(new Intent(BooksActivity.this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
            }
        });
    }

    /** נושא: תתי-נושאים (או מפרשים) וספרים. byTarget - אותם ספרים, לפי הספר שעליו הפירוש. */
    private final class Topic extends Page {
        private final SeforimCat.Node node;
        private final boolean byTarget;

        Topic(SeforimCat.Node node, boolean byTarget) {
            this.node = node;
            this.byTarget = byTarget;
            title = node.title + (byTarget ? " · לפי הספר" : "");
            scope = node.all();
        }

        @Override
        List<Item> items() {
            List<Item> out = new ArrayList<>();
            if (byTarget) {
                out.addAll(nodeItems(SeforimCat.byTarget(node.all()).kids));
                return out;
            }
            // "כל הפירושים על שמות": רק בנושא שמחולק למפרשים
            if (node.kids.size() > 1 && node.count() > SeforimCat.GROUP_FROM) {
                final SeforimCat.Node t = SeforimCat.byTarget(node.all());
                if (t.kids.size() > 1) {
                    out.add(new Item("לפי הספר שעליו הפירוש", t.kids.get(0).title + ", " + t.kids.get(1).title + "...", true, new Runnable() {
                        @Override public void run() { push(new Topic(node, true)); }
                    }));
                }
            }
            out.addAll(nodeItems(node.kids));
            out.addAll(bookItems(node.books));
            return out;
        }

        @Override List<Item> deep() { return bookItems(node.all()); }
    }

    /** הפרקים של ספר, או הסעיפים של פרק. */
    private final class Toc extends Page {
        private final long book;
        private final String name;
        private List<SeforimRef.Entry> toc;
        private final int parent;

        Toc(long book, String name, List<SeforimRef.Entry> toc, int parent) {
            this.book = book;
            this.name = name;
            this.toc = toc;
            this.parent = parent;
            title = name + (parent >= 0 ? " · " + SeforimRef.pathOf(toc, parent) : "");
            scope = new ArrayList<>();
            scope.add(new SeforimRef.Book(book, name, SeforimRef.norm(name)));
        }

        @Override
        List<Item> items() {
            if (toc == null) toc = Seforim.contents(BooksActivity.this, book);
            List<Item> out = new ArrayList<>();
            final int from = parent >= 0 ? toc.get(parent).line : 0;
            out.add(new Item(parent >= 0 ? "לקרוא את כל " + SeforimRef.clean(toc.get(parent).text) : "לקרוא מההתחלה", null, true, new Runnable() {
                @Override public void run() { push(library(new Text(book, name, from, toc))); }
            }));
            boolean[] has = new boolean[toc.size()];
            for (SeforimRef.Entry e : toc) if (e.parent >= 0 && e.parent < has.length) has[e.parent] = true;
            for (final int i : SeforimRef.children(toc, parent)) {
                final boolean deeper = has[i];
                String t = SeforimRef.clean(toc.get(i).text);
                out.add(new Item((deeper ? "▸ " : "") + (t.length() > 0 ? t : "(בלי כותרת)"), null, false, new Runnable() {
                    @Override public void run() {
                        push(deeper ? new Toc(book, name, toc, i) : library(new Text(book, name, toc.get(i).line, toc)));
                    }
                }));
            }
            return out;
        }
    }

    private static Text library(Text t) {
        t.fromLibrary = true;
        return t;
    }

    /** תוצאות חיפוש בתוכן. */
    private final class Results extends Page {
        private final String q;
        private final Set<Long> only;

        Results(String q, List<SeforimRef.Book> in, String where) {
            this.q = q;
            Set<Long> ids = null;
            if (in != null) {
                ids = new HashSet<>();
                for (SeforimRef.Book b : in) ids.add(b.id);
            }
            only = ids;
            scope = in;
            title = "חיפוש: " + q + (where != null ? " · " + where : "");
        }

        @Override
        List<Item> items() {
            String[] err = new String[1];
            if (grouped()) return byBook(err);
            List<Seforim.Hit> hits = Seforim.search(BooksActivity.this, q, only, Seforim.FORMS, 100, err);
            List<Item> out = new ArrayList<>();
            if (hits.isEmpty()) {
                out.add(new Item(err[0] != null ? err[0] : "לא מצאתי \"" + q + "\"." + (Seforim.cutShort ? " החיפוש נעצר באמצע כי המילים נפוצות מדי." : ""), null, false, null));
                return out;
            }
            title = "חיפוש: " + q + " · " + (hits.size() >= 100 ? "100 הראשונים" : hits.size() == 1 ? "מקום אחד" : hits.size() + " מקומות");
            for (final Seforim.Hit h : hits) out.add(place(h, h.book + (h.where.length() > 0 ? " · " + h.where : ""), q));
            return out;
        }

        /** "איחוד תוצאות לפי ספר" בהגדרות. בתוך ספר אחד אין מה לאחד. */
        private boolean grouped() {
            return Prefs.groupBooks(BooksActivity.this) && (scope == null || scope.size() > 1);
        }

        /** נספרו פעם אחת: חזרה מספר לרשימה היא מיידית, ולאותה שורה. */
        private SeforimGroup group;

        /** שורה לכל ספר. */
        private List<Item> byBook(String[] err) {
            SeforimGroup g = group;
            if (g == null) {
                counting = true;
                try {
                    g = Seforim.groups(BooksActivity.this, q, only, err);
                } finally {
                    counting = false;
                }
                if (!Seforim.stop) group = g; // ספירה שנעצרה כי יצאו מהמסך לא נשמרת
            }
            List<Item> out = new ArrayList<>();
            if (g.isEmpty()) {
                out.add(new Item(err[0] != null ? err[0] : "לא מצאתי \"" + q + "\"." + (g.partial ? " החיפוש נעצר באמצע כי המילים נפוצות מדי." : ""), null, false, null));
                return out;
            }
            title = "חיפוש: " + q + " · " + g.summary();
            if (g.partial) out.add(new Item("הספירה חלקית", "החיפוש נעצר לפני הסוף, וייתכן שיש עוד ספרים ומקומות. אפשר להוסיף מילה לחיפוש", true, null));
            for (final SeforimGroup.One o : g.list()) {
                out.add(new Item(o.title, o.count(), false, new Runnable() {
                    @Override public void run() {
                        if (o.places == 1) push(marked(o.book, o.title, o.line(0), q));
                        else push(new InBook(q, o, 0));
                    }
                }));
            }
            return out;
        }
    }

    /** סופרים עכשיו את כל המקומות (עד 25 שניות): מעבר למסך אחר עוצר את הספירה. */
    private volatile boolean counting;

    private Text marked(long book, String name, int line, String q) {
        Text t = new Text(book, name, line, null);
        t.mark = q;
        return t;
    }

    private Item place(final Seforim.Hit h, String name, final String q) {
        Item it = new Item(name, h.snippet, false, new Runnable() {
            @Override public void run() { push(marked(h.bookId, h.book, h.line, q)); }
        });
        it.mark = q;
        return it;
    }

    /** המקומות בספר אחד, 50 בכל מסך. */
    private final class InBook extends Page {
        private static final int STEP = 50;
        private final String q;
        private final SeforimGroup.One o;
        private final int from;

        InBook(String q, SeforimGroup.One o, int from) {
            this.q = q;
            this.o = o;
            this.from = from;
            scope = new ArrayList<>();
            scope.add(new SeforimRef.Book(o.book, o.title, SeforimRef.norm(o.title)));
            title = o.title + " · " + o.count() + (from > 0 ? " · מ-" + (from + 1) : "");
        }

        @Override
        List<Item> items() {
            List<Item> out = new ArrayList<>();
            for (Seforim.Hit h : Seforim.hits(BooksActivity.this, q, o, from, STEP)) out.add(place(h, h.where.length() > 0 ? h.where : h.book, q));
            final int next = from + STEP;
            if (next < o.kept()) {
                out.add(new Item("עוד מקומות", (o.places - next) + " נשארו", true, new Runnable() {
                    @Override public void run() { push(new InBook(q, o, next)); }
                }));
            } else if (o.places > o.kept()) out.add(new Item("נפתחים רק " + o.kept() + " המקומות הראשונים", "אפשר להוסיף מילה לחיפוש", true, null));
            return out;
        }
    }

    /** קריאה: קטע אחד בכל פעם, עם מעבר לקטע הבא והקודם. */
    private final class Text extends Page {
        private final long book;
        private String name;
        private List<SeforimRef.Entry> toc;
        private int line;
        private int stop = -1; // הקטע נגמר כאן גם אם הפרק ממשיך (כשחזרנו אחורה, עד המקום שממנו באנו); -1 = לא
        private final ArrayList<int[]> before = new ArrayList<>(); // מאיפה הגענו {line, stop}, ל"הקודם"
        private Seforim.Passage p;
        String mark;
        /** נפתח מרשימת הפרקים (ולא מתשובה או מחיפוש): שם מוצג ההסבר. */
        boolean fromLibrary, helped;

        Text(long book, String name, int line, List<SeforimRef.Entry> toc) {
            this.book = book;
            this.name = name;
            this.line = line;
            this.toc = toc;
            title = name;
        }

        /** הקטע: מהשורה עד סוף הפרק (SeforimRef.readEnd), לכל היותר קטע אחד מלא. */
        @Override
        List<Item> items() {
            if (toc == null) toc = Seforim.contents(BooksActivity.this, book);
            p = Seforim.readAt(BooksActivity.this, book, line, end());
            if (p == null) throw new IllegalStateException("הספר לא נמצא");
            // אחורה: הקטע חייב להסתיים בדיוק במקום שממנו באנו, אחרת מדלגים על שורות
            for (int guard = 0; stop >= 0 && p.next >= 0 && p.next < stop && guard < 20; guard++) {
                line = p.next;
                p = Seforim.readAt(BooksActivity.this, book, line, end());
            }
            if (name.length() == 0) name = p.book;
            String w = SeforimRef.whereAt(toc, line);
            title = name + (w.length() > 0 ? " · " + w : "");
            return new ArrayList<>();
        }

        private int end() {
            int e = SeforimRef.readEnd(toc, line);
            return stop >= 0 && (e < 0 || stop < e) ? stop : e;
        }

        boolean forward() {
            if (p == null || p.next < 0) return false;
            before.add(new int[]{line, stop});
            line = p.next;
            stop = -1;
            return true;
        }

        boolean backward() {
            if (!before.isEmpty()) {
                int[] b = before.remove(before.size() - 1);
                line = b[0];
                stop = b[1];
                return true;
            }
            if (line <= 0) return false;
            // הכותרת הקודמת, ובלעדיה - 20 שורות אחורה
            int to = Math.max(0, line - 20);
            for (SeforimRef.Entry e : toc) if (e.line < line && e.line > to) to = e.line;
            stop = line;
            line = to;
            return true;
        }
    }

    /** atEnd: הגענו בדפדוף אחורה - מתחילים מסוף הקטע. */
    private void showText(final Text t, final boolean atEnd) {
        String s = t.p.text.length() > 0 ? t.p.text : "(אין טקסט בקטע הזה)";
        body.setText(Marks.words(s, t.mark, 0));
        note("", false);
        scroll.setVisibility(View.VISIBLE);
        scroll.requestFocus();
        scroll.scrollTo(0, 0);
        scroll.post(new Runnable() {
            @Override public void run() { scroll.scrollTo(0, atEnd ? bottom() : 0); }
        });
        if (t.fromLibrary && !t.helped) {
            t.helped = true;
            if (Prefs.booksHelpCount(this) < 2) {
                Prefs.addBooksHelpCount(this);
                ui.message("איך קוראים כאן", help(this));
            }
        }
    }

    /** ההסבר בשתי הפתיחות הראשונות: מקשים או מגע, לפי המכשיר (מכשיר עם שניהם - שניהם). */
    static String help(Context c) {
        android.content.res.Configuration g = c.getResources().getConfiguration();
        boolean touch = g.touchscreen == android.content.res.Configuration.TOUCHSCREEN_FINGER;
        boolean keys = !touch || g.keyboard == android.content.res.Configuration.KEYBOARD_12KEY;
        String s = "";
        if (keys) s = "• שמאלה או מקש 4: הקטע הבא.\n• ימינה או מקש 6: הקטע הקודם.\n"
                + "• למטה ולמעלה: דפדוף מסך אחרי מסך. בסוף הקטע עוברים לקטע הבא.";
        if (touch) s += (s.length() > 0 ? "\n" : "") + "• החלקה ימינה: הקטע הבא, כמו דפדוף בספר.\n• החלקה שמאלה: הקטע הקודם.";
        return s + (keys ? "\n• לספרייה ישר מהשיחה: מקש #. # נוספת: ההגדרות." : "\n• לספרייה ישר מהשיחה: סמל הספר למעלה.");
    }

    private int bottom() {
        return Math.max(0, body.getHeight() - scroll.getHeight());
    }

    private void turn(boolean fwd) {
        turn(fwd, false);
    }

    /** מעבר קטע. הטקסט הנוכחי נשאר על המסך עד שהבא מוכן, בלי הבהוב. */
    private void turn(boolean fwd, final boolean atEnd) {
        final Page p = page();
        if (!(p instanceof Text) || ((Text) p).p == null || turning) return;
        final Text t = (Text) p;
        if (!(fwd ? t.forward() : t.backward())) {
            hint(fwd ? "זה סוף הספר" : "זו תחילת הספר");
            return;
        }
        turning = true;
        final int mine = ++job;
        handler.postDelayed(new Runnable() {
            @Override public void run() { if (turning && mine == job) note("טוען...", true); }
        }, 500);
        io.execute(new Runnable() {
            @Override public void run() {
                String err = null;
                try {
                    t.items();
                } catch (Throwable x) {
                    Files.log("מסך הספרים: " + x);
                    err = "לא הצלחתי לקרוא מקובצי הספרים: " + Files.why(x);
                }
                final String fe = err;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        turning = false;
                        if (mine != job || isFinishing()) return;
                        head.setText(t.title);
                        if (fe != null) note(fe, false);
                        else showText(t, atEnd);
                    }
                });
            }
        });
    }

    private boolean turning;

    /** דפדוף במקשים: מסך אחד (פחות שורה, כדי לא לאבד את המקום), ובקצה - הקטע הסמוך. */
    private void page(boolean down, boolean held) {
        int y = scroll.getScrollY(), max = bottom(), step = Math.max(ui.dp(40), scroll.getHeight() - body.getLineHeight() * 2);
        if (down ? y >= max - 1 : y <= 0) {
            if (!held) turn(down, !down); // מקש שנשאר לחוץ עוצר בקצה הקטע
            return;
        }
        scroll.smoothScrollTo(0, down ? Math.min(max, y + step) : Math.max(0, y - step));
    }

    private void find(String q) {
        q = q.trim();
        Page p = page();
        if (SeforimRef.norm(q).length() == 0 || p == null) return;
        push(new Results(q, p.scope, p.scope == null ? null : p.scope.size() == 1 ? p.scope.get(0).title : p instanceof Topic ? p.title : null));
    }

    // ---------- מקשים ----------

    private void hideKeyboard() {
        InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
        if (im != null) im.hideSoftInputFromWindow(field.getWindowToken(), 0);
    }

    @Override
    public void onBackPressed() {
        if (!back()) super.onBackPressed();
    }

    private boolean poundDown;

    /** # = ההגדרות (מהשיחה: # פעמיים). כשהמסך נפתח מההגדרות - חזרה אליהן. */
    private void settings() {
        if (getIntent().getBooleanExtra(SETTINGS, false)) finish();
        else startActivity(new Intent(this, SettingsActivity.class));
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int k = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        // רק לחיצה שהתחילה כאן (ולא השחרור של המקש שפתח את המסך)
        if (k == KeyEvent.KEYCODE_MENU || k == KeyEvent.KEYCODE_POUND && !(field.isFocused() && field.length() > 0)) {
            if (down && e.getRepeatCount() == 0) poundDown = true;
            else if (!down && poundDown) {
                poundDown = false;
                if (!e.isCanceled()) settings();
            }
            return true;
        }
        if (page() instanceof Text) {
            // המסך מימין לשמאל: שמאלה = קדימה
            boolean fwd = k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_4;
            if (fwd || k == KeyEvent.KEYCODE_DPAD_RIGHT || k == KeyEvent.KEYCODE_6) {
                if (down && e.getRepeatCount() == 0) turn(fwd);
                return true;
            }
            boolean dn = k == KeyEvent.KEYCODE_DPAD_DOWN || k == KeyEvent.KEYCODE_8;
            if (dn || k == KeyEvent.KEYCODE_DPAD_UP || k == KeyEvent.KEYCODE_2) {
                if (down && scroll.getVisibility() == View.VISIBLE && !turning) page(dn, e.getRepeatCount() > 0);
                return true;
            }
        } else if (!field.isFocused()) {
            if (k == KeyEvent.KEYCODE_STAR || k == KeyEvent.KEYCODE_SEARCH) {
                if (!down) {
                    field.requestFocus();
                    InputMethodManager im = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
                    if (im != null) im.showSoftInput(field, 0);
                }
                return true;
            }
            // חץ למעלה מהשורה הראשונה - לשדה ההקלדה (ListView לבד נשאר בשורה הראשונה)
            if (k == KeyEvent.KEYCODE_DPAD_UP && down && listView.isFocused() && listView.getSelectedItemPosition() <= 0) {
                field.requestFocus();
                return true;
            }
        } else if (k == KeyEvent.KEYCODE_STAR) {
            return true; // כבר בשדה: ✱ לא נכתבת בו (מכשיר מדומה, 22.12.2026)
        } else if (k == KeyEvent.KEYCODE_DPAD_DOWN && down && listView.getVisibility() == View.VISIBLE) {
            listView.requestFocus();
            listView.setSelection(0);
            return true;
        }
        return super.dispatchKeyEvent(e);
    }

    /** מגע: החלקה לצדדים עוברת קטע. ימינה = הבא, כמו דפדוף בספר בעברית. הגלילה למעלה ולמטה ממשיכה כרגיל. */
    @Override
    public boolean dispatchTouchEvent(MotionEvent e) {
        if (page() instanceof Text) {
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) {
                touchX = e.getX();
                touchY = e.getY();
            } else if (e.getActionMasked() == MotionEvent.ACTION_UP) {
                float dx = e.getX() - touchX, dy = e.getY() - touchY;
                if (Math.abs(dx) > ui.dp(60) && Math.abs(dx) > Math.abs(dy) * 2 && e.getEventTime() - e.getDownTime() < 900) turn(dx > 0);
            }
        }
        return super.dispatchTouchEvent(e);
    }
}
