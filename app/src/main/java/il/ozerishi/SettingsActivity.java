package il.ozerishi;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/** הגדרות: תפריט של תשעה נושאים (SettingsTopics), וכל נושא במסך משלו. כל שורה פותחת בחירה או מחליפה מצב. */
public class SettingsActivity extends Activity {
    /** פתיחה ישר לחלון מסוים (רק מתוך האפליקציה - המסך לא חשוף לאפליקציות אחרות). */
    static final String EXTRA_OPEN = "il.ozerishi.OPEN";
    static final String OPEN_COMMANDS = "commands";
    static final String OPEN_MACROS = "macros";
    static final String OPEN_HEARING = "hearing";
    static final String OPEN_UPDATE = "update";
    private static final int REQ_SHORTCUT = 21;
    static final int REQ_HEARING_FILE = 22;
    private static final int REQ_BACKUP_FILE = 23;

    Ui ui;
    private final SettingsHearing hearing = new SettingsHearing(this);
    private final SettingsMacros macros = new SettingsMacros(this);
    private final SettingsApps apps = new SettingsApps(this);
    private LinearLayout list;
    private View firstRow;
    /** הנושא שמוצג, או MENU. */
    private int topic = MENU;
    private static final int MENU = -1;
    /** נפתח ישר לחלון מתוך נושא: חזור יוצא, ולא עובר בתפריט. */
    private boolean direct;
    /** השורה שתקבל את הסימון אחרי הבנייה הבאה (-1 = מה שהיה מסומן). */
    private int nextFocus = -1;
    private boolean indexing;

    /** השורות נבנות עכשיו לחיפוש, ולא מוצגות. */
    boolean indexing() {
        return indexing;
    }

    @Override
    protected void onSaveInstanceState(Bundle b) {
        super.onSaveInstanceState(b);
        b.putInt("topic", topic);
        b.putInt("row", focusedRowIndex());
        b.putBoolean("direct", direct);
    }

    @Override
    protected void onCreate(Bundle b) {
        Ui.applyTheme(this);
        super.onCreate(b);
        String target = getIntent().getStringExtra(EXTRA_OPEN);
        if (b != null) {
            topic = b.getInt("topic", MENU);
            nextFocus = b.getInt("row", -1);
            direct = b.getBoolean("direct");
        } else if (target != null) {
            topic = OPEN_HEARING.equals(target) ? SettingsTopics.DICTATION : OPEN_UPDATE.equals(target) ? SettingsTopics.HELP : SettingsTopics.COMMANDS;
            direct = true;
        }
        render();
        if (b == null && OPEN_COMMANDS.equals(getIntent().getStringExtra(EXTRA_OPEN))) {
            list.post(new Runnable() {
                @Override public void run() { if (!isFinishing()) manageCommands(); }
            });
        } else if (b == null && OPEN_MACROS.equals(getIntent().getStringExtra(EXTRA_OPEN))) {
            list.post(new Runnable() {
                @Override public void run() { if (!isFinishing()) macros.manage(); }
            });
        } else if (b == null && OPEN_UPDATE.equals(getIntent().getStringExtra(EXTRA_OPEN))) {
            list.post(new Runnable() {
                @Override public void run() { if (!isFinishing()) Updater.manualCheck(SettingsActivity.this, ui); }
            });
        } else if (b == null && OPEN_HEARING.equals(getIntent().getStringExtra(EXTRA_OPEN))) {
            list.post(new Runnable() {
                @Override public void run() { if (!isFinishing()) hearing.manageHearing(); }
            });
        }
    }

    // החלקה משמאל לימין (מסך מגע) - חזרה לתפריט, וממנו למסך הראשי
    private float swipeX, swipeY;
    private boolean swipeLive;

    @Override
    public boolean dispatchTouchEvent(android.view.MotionEvent e) {
        float d = getResources().getDisplayMetrics().density;
        switch (e.getActionMasked()) {
            case android.view.MotionEvent.ACTION_DOWN:
                swipeX = e.getX();
                swipeY = e.getY();
                swipeLive = true;
                break;
            case android.view.MotionEvent.ACTION_MOVE:
            case android.view.MotionEvent.ACTION_UP:
                if (!swipeLive) break;
                float dx = e.getX() - swipeX, dy = Math.abs(e.getY() - swipeY);
                if (dy > 40 * d && dy > Math.abs(dx)) swipeLive = false; // גלילה - לא החלקה
                else if (dx > 100 * d && dx > dy * 2) {
                    swipeLive = false;
                    onBackPressed();
                    return true;
                }
                break;
            default:
                break;
        }
        return super.dispatchTouchEvent(e);
    }

    /** בונה את כל המסך מחדש (אחרי שינוי מראה - בצבעים החדשים, בלי לאבד את המקום). */
    void render() {
        final int focusedIndex = nextFocus >= 0 ? nextFocus : shownTopic == topic ? focusedRowIndex() : -1;
        final boolean reveal = nextFocus >= 0;
        nextFocus = -1;
        ui = new Ui(this);
        ui.styleWindow(this);
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.surface);

        LinearLayout top = ui.row();
        top.setPadding(ui.dp(8), ui.dp(8), ui.dp(20), ui.dp(8));
        if (topic >= 0 && !keypad()) {
            TextView back = ui.tonal("→");
            back.setContentDescription("חזרה לתפריט");
            back.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { show(MENU, topic); }
            });
            top.addView(back, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        TextView title = ui.text(topic < 0 ? "הגדרות" : SettingsTopics.NAMES[topic], topic < 0 && !small() ? 22 : 19, ui.onSurface, true);
        title.setPadding(0, 0, ui.dp(topic >= 0 && !keypad() ? 8 : 0), 0);
        title.setSingleLine(true);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        top.addView(title, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        TextView find = ui.tonal(keypad() ? "✱ חיפוש" : "חיפוש");
        if (small()) {
            top.setPadding(ui.dp(8), ui.dp(4), ui.dp(12), ui.dp(2));
            find.setPadding(ui.dp(12), ui.dp(5), ui.dp(12), ui.dp(5));
            find.setMinHeight(0);
            find.setMinimumHeight(0);
        }
        find.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSearch(); }
        });
        LinearLayout.LayoutParams bp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        bp.setMargins(ui.dp(6), 0, 0, 0);
        top.addView(find, bp);
        root.addView(top);

        final int keepY = scroller != null && shownTopic == topic ? scroller.getScrollY() : 0;
        shownTopic = topic;
        final ScrollView sv = new ScrollView(this);
        list = ui.column();
        list.setPadding(0, 0, 0, topic < 0 && small() ? 0 : ui.dp(24));
        sv.setFillViewport(true);
        sv.addView(list);
        root.addView(sv, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        firstRow = null;
        if (topic < 0) menuRows();
        else topicRows(topic);

        if (Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true); // אנדרואיד 15+: התצוגה נמתחת מתחת לפסי המערכת
        setContentView(root);
        scroller = sv;
        final View target = focusedIndex >= 0 && focusedIndex < list.getChildCount() ? list.getChildAt(focusedIndex) : firstRow;
        if (reveal && topic >= 0) {
            jumpTo(target);
            return;
        }
        // אחרי שינוי הגדרה המסך נבנה מחדש: חוזרים לאותו מיקום גלילה ורק אז ממקדים (אחרת המסך "קופץ")
        sv.post(new Runnable() {
            @Override public void run() {
                sv.scrollTo(0, keepY);
                if (target != null) target.requestFocus();
            }
        });
    }

    /** הנושא שהיה על המסך בבנייה הקודמת (גלילה וסימון נשמרים רק באותו נושא). */
    private int shownTopic = MENU - 1;

    private boolean keypad() {
        return getResources().getConfiguration().touchscreen != android.content.res.Configuration.TOUCHSCREEN_FINGER;
    }

    /** מסך של מכשיר מקשים: כל התפריט צריך להיכנס בלי גלילה. */
    private boolean small() {
        return getResources().getConfiguration().screenHeightDp < 480;
    }

    /** t = MENU או נושא; row = השורה לסימון, -1 = הראשונה. */
    private void show(int t, int row) {
        topic = t;
        nextFocus = row;
        direct = false;
        render();
    }

    @Override
    public void onBackPressed() {
        if (topic < 0 || direct) super.onBackPressed();
        else show(MENU, topic);
    }

    /** התפריט: במקשים או במסך קטן מספר לכל נושא, ובמסך מגע ציור ושורת הסבר. */
    private void menuRows() {
        final boolean small = small(), numbers = small || keypad();
        int[] icons = {R.drawable.ic_set_dictation, R.drawable.ic_set_answers, R.drawable.ic_set_quick, R.drawable.ic_set_phone,
                R.drawable.ic_set_commands, R.drawable.ic_set_times, R.drawable.ic_set_books, R.drawable.ic_set_chat, R.drawable.ic_set_help};
        for (int i = 0; i < SettingsTopics.NAMES.length; i++) {
            final int t = i;
            LinearLayout r = ui.row();
            r.setFocusable(true);
            r.setClickable(true);
            r.setBackgroundDrawable(ui.ghost(16));
            r.setPadding(ui.dp(14), ui.dp(small ? 2 : 10), ui.dp(14), ui.dp(small ? 2 : 10));
            View mark;
            if (numbers) {
                TextView n = ui.text(String.valueOf(i + 1), 16, ui.onPrimary, true);
                n.setGravity(Gravity.CENTER);
                n.setIncludeFontPadding(false);
                n.setBackgroundDrawable(ui.shape(ui.primary, 20));
                mark = n;
            } else {
                android.widget.ImageView v = new android.widget.ImageView(this);
                v.setImageResource(icons[i]);
                v.setColorFilter(ui.onPrimaryContainer);
                v.setPadding(ui.dp(9), ui.dp(9), ui.dp(9), ui.dp(9));
                v.setBackgroundDrawable(ui.shape(ui.primaryContainer, 21));
                mark = v;
            }
            int size = ui.dp(numbers ? 26 : 42);
            r.addView(mark, Ui.lp(size, size));
            LinearLayout text = ui.column();
            TextView name = ui.text(SettingsTopics.NAMES[i], 17, ui.onSurface, true);
            if (small) name.setSingleLine(true);
            text.addView(name);
            if (!small) text.addView(ui.text(SettingsTopics.HINTS[i], 14, ui.onSurfaceVariant, false));
            r.addView(text, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 12, 0, 8, 0));
            r.addView(ui.text("‹", 20, ui.primary, true));
            r.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { show(t, -1); }
            });
            // במסך קטן השורות מתחלקות בגובה שיש; כשהטקסט גדול מדי - המסך נגלל
            list.addView(r, ui.margins(small ? Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, 1)
                    : Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 8, 0, 8, 0));
            if (firstRow == null) firstRow = r;
        }
    }

    private void topicRows(int t) {
        switch (t) {
            case SettingsTopics.DICTATION: dictationRows(); break;
            case SettingsTopics.ANSWERS: answersRows(); break;
            case SettingsTopics.QUICK: quickRows(); break;
            case SettingsTopics.PHONE: phoneRows(); break;
            case SettingsTopics.COMMANDS: commandsRows(); break;
            case SettingsTopics.TIMES: timesRows(); break;
            case SettingsTopics.BOOKS: booksRows(); break;
            case SettingsTopics.CHAT: chatRows(); break;
            default: helpRows(); break;
        }
    }

    // ---------- השורות של כל נושא (הסדר: SettingsTopics) ----------

    private void dictationRows() {
        addSection("ההקשבה");
        ModelImport.settingsRow(this); // efrul-port: lite - רק בגרסה הקלה
        // רק למודל בפורמט הישן (גרסה קלה עם קובץ מודל ישן). במודל שבאפליקציה הטעינה מהירה בלי מקום נוסף
        if (!ModelInstaller.optimized(this)) {
            toggleRow("טעינה מהירה של מודל ההכתבה (תופס עוד כ-70MB)", Prefs.fastLoad(this), new Toggle() {
                @Override public void set(boolean v) {
                    Prefs.setFastLoad(SettingsActivity.this, v);
                    if (!v) ModelInstaller.dropOptCache(SettingsActivity.this);
                }
            });
        }
        String[] pauses = new String[Prefs.PAUSE_ORDER.length];
        int pauseAt = 0;
        for (int i = 0; i < pauses.length; i++) {
            pauses[i] = Prefs.PAUSE_NAMES[Prefs.PAUSE_ORDER[i]];
            if (Prefs.PAUSE_ORDER[i] == Prefs.pause(this)) pauseAt = i;
        }
        choiceRow("הפסקה שמסיימת את ההקשבה", pauses, pauseAt, new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setPause(SettingsActivity.this, Prefs.PAUSE_ORDER[i]); render(); }
        });
        toggleRow("שליחה מיד אחרי הדיבור", Prefs.autoSend(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setAutoSend(SettingsActivity.this, v); }
        });
        toggleRow("להתחיל להקשיב כשהאפליקציה נפתחת", Prefs.listenOnOpen(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setListenOnOpen(SettingsActivity.this, v); }
        });
        toggleRow("צפצוף בתחילת ההקשבה ובסופה", Prefs.beep(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setBeep(SettingsActivity.this, v); }
        });
        toggleRow("לעצור מוזיקה בזמן שהעוזר מקשיב", Prefs.pauseMusic(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setPauseMusic(SettingsActivity.this, v); }
        });
        toggleRow("סינון דיבור של אנשים אחרים בסביבה (רק מי שקרוב למיקרופון)", Prefs.nearOnly(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setNearOnly(SettingsActivity.this, v); }
        });
        toggleRow("להקשיב דרך המיקרופון של אוזניות בלוטות' כשהן מחוברות", Prefs.btMic(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setBtMic(SettingsActivity.this, v); }
        });
        if (Prefs.ASR_FLAGS_ENABLED) {
            choiceRow("ניסוי מנוע ההכתבה (למדידה, פועל מהטעינה הבאה)", Prefs.ASR_FLAG_NAMES, Prefs.asrFlags(this), new Ui.OnChoose() {
                @Override public void onChoose(int i) { Prefs.setAsrFlags(SettingsActivity.this, i); render(); }
            });
        }
        addSection("שמות ותיקונים");
        hearing.hearingRow();
        nicknamesRow(); // ליד תיקוני השמיעה: שניהם "כשאני אומר X - הכוונה ל-Y" (22.12.2026)
        choiceRow("העדפת שמות אנשי קשר ופקודות בזיהוי", Prefs.HOTWORDS_NAMES, Prefs.hotwords(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setHotwords(SettingsActivity.this, i); render(); }
        });
        row("ייצוא תיקוני השמיעה", "שומר קובץ " + HearingFixes.FILE + " בתיקיית העוזר ומשתף אותו (פורום, GitHub)", new Runnable() {
            @Override public void run() { hearing.exportHearing(); }
        });
        row("ייבוא תיקוני שמיעה", "מוסיף מקובץ שמישהו שיתף (מה שכבר קיים - לא משתנה)", new Runnable() {
            @Override public void run() { hearing.importHearing(); }
        });
    }

    private void answersRows() {
        addSection("תשובות");
        choiceRow("תשובות", Prefs.OUT_NAMES, Prefs.output(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setOutput(SettingsActivity.this, i); render(); }
        });
        choiceRow("מהירות הקראה", Prefs.RATE_NAMES, Prefs.rate(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                Prefs.setRate(SettingsActivity.this, i);
                Core c = Core.get(SettingsActivity.this);
                c.speaker.setRate(Prefs.RATES[i]);
                c.speaker.speak("כך נשמעת המהירות הזו.");
                render();
            }
        });
        row("קול ההקראה", "הגדרות ההקראה של המערכת (בחירת \"אהרון\" כברירת מחדל)", new Runnable() {
            @Override public void run() { openTtsSettings(); }
        });
        addSection("מראה");
        choiceRow("גודל טקסט", Prefs.SIZE_NAMES, Prefs.textSize(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setTextSize(SettingsActivity.this, i); render(); }
        });
        choiceRow("מצב תצוגה", Prefs.MODE_NAMES, Prefs.mode(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setMode(SettingsActivity.this, i); recreate(); }
        });
        paletteRow();
        toggleRow("מראה חדש (שורת בקשה אחת, ערך בולט, צ'יפים)", Prefs.newLook(this), new Toggle() { // efrul-port: design
            @Override public void set(boolean v) { Prefs.setNewLook(SettingsActivity.this, v); }
        });
        toggleRow("מסך קטן: להסתיר את שורת המקשים", Prefs.hideKeyHints(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setHideKeyHints(SettingsActivity.this, v); }
        });
        toggleRow("מסך קטן: שורת הקלדה נמוכה", Prefs.compactBar(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setCompactBar(SettingsActivity.this, v); }
        });
        toggleRow("המסך לא כבה כשהעוזר פתוח", Prefs.keepScreenOn(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setKeepScreenOn(SettingsActivity.this, v); }
        });
    }

    private void quickRows() {
        choiceRow("לחיצה ארוכה מכל מקום פותחת הקשבה", Prefs.KEY_NAMES, Prefs.shortcutKey(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                Prefs.setShortcutKey(SettingsActivity.this, i);
                if (i == 0) {
                    Prefs.setRootKey(SettingsActivity.this, "");
                    RootKeys.apply(SettingsActivity.this);
                }
                render();
                if (i != 0 && !Keys.running() && Prefs.rootKey(SettingsActivity.this).length() == 0) shortcutHelp();
            }
        });
        if (Prefs.shortcutKey(this) != 0 && !Keys.running() && Prefs.rootKey(this).length() == 0) {
            row("לחיצה ארוכה על " + Prefs.KEY_NAMES[Prefs.shortcutKey(this)] + " עוד לא פעילה", "צריך להפעיל אותה פעם אחת בטלפון. לחיצה כאן מציגה איך.", new Runnable() {
                @Override public void run() { shortcutHelp(); }
            });
        }
        toggleRow("כשהסמן בשדה כתיבה באפליקציה אחרת - הקיצור מכתיב לתוך השדה", Prefs.fieldDictation(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setFieldDictation(SettingsActivity.this, v); }
        });
        choiceRow("אייקון צף בקצה המסך שפותח את העוזר (במסך מגע)", Prefs.FLOAT_ICON_NAMES, Prefs.floatIcon(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                Prefs.setFloatIcon(SettingsActivity.this, i);
                Background.apply(SettingsActivity.this);
                render();
                if (i != 0) needOverlay("כדי להציג את האייקון מעל אפליקציות אחרות");
            }
        });
        overlayRow(FloatIcon.on(this), "האייקון הצף עוד לא מוצג");
        toggleRow("סמל בשורת ההתראות (פתיחה מהירה, המודל נשאר טעון)", Prefs.background(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setBackground(SettingsActivity.this, v);
                Background.apply(SettingsActivity.this);
            }
        });
        // 27.12.2026: "תאפשר את הטעינה המהירה גם בלי שהסמל יופיע שם"
        toggleRow("הכתבה מוכנה מיד, גם בלי הסמל (כשחסר זיכרון, הטלפון עלול לסגור אותה)", Prefs.keepLoaded(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setKeepLoaded(SettingsActivity.this, v);
                Background.apply(SettingsActivity.this);
            }
        });
        if (Build.VERSION.SDK_INT >= 23) {
            row("עוזר ברירת מחדל (לחיצה ארוכה על הבית)", isDefaultAssistant(this)
                    ? "מוגדר: לחיצה ארוכה על הבית פותחת הקשבה"
                    : "לא מוגדר - לחיצה לבחירה ב\"עוזר דיגיטלי\" של המערכת", new Runnable() {
                @Override public void run() { openAssistSettings(); }
            });
        }
        if (WakeWord.supported()) {
            toggleRow("מילת הפעלה: להקשיב ברקע ל\"" + Prefs.wakePhrase(this) + "\" (צורך סוללה)", Prefs.wakeWord(this), new Toggle() {
                @Override public void set(boolean v) {
                    if (!v || !WakeWord.blocksOthers()) {
                        setWake(v);
                        return;
                    }
                    ui.confirm("מילת הפעלה", "ההקשבה ברקע צורכת סוללה, ובמכשיר חלש היא גם מאטה אותו.\n\n"
                            + "כל עוד היא פועלת, אפליקציות אחרות לא יכולות להקליט, למשל הודעה קולית. בזמן שיחה היא מפסיקה לבד.", "להפעיל", "ביטול", new Runnable() {
                        @Override public void run() { setWake(true); }
                    }, null);
                }
            });
            if (Prefs.wakeWord(this)) {
                row("מילת ההפעלה", Prefs.wakePhrase(this), new Runnable() {
                    @Override public void run() {
                        ui.input("מילת ההפעלה (מילה או שתיים, למשל: עוזר)", Prefs.wakePhrase(SettingsActivity.this), new Ui.OnText() {
                            @Override public void onText(String s) {
                                if (s != null && s.trim().length() >= 2) Prefs.setWakePhrase(SettingsActivity.this, s);
                                // טעינה מחדש של השירות עם המילה החדשה
                                stopService(new Intent(SettingsActivity.this, WakeWord.class));
                                WakeWord.apply(SettingsActivity.this);
                                render();
                            }
                        });
                    }
                });
                if (Build.VERSION.SDK_INT >= 29 && !isDefaultAssistant(this)
                        && !android.provider.Settings.canDrawOverlays(this)) {
                    row("כדי שהעוזר ייפתח מעצמו", "צריך לבחור אותו כעוזר ברירת מחדל, או לאשר \"הצגה מעל אפליקציות אחרות\". "
                            + "בלי זה תופיע התראה ללחיצה. לחיצה לאישור ההצגה", new Runnable() {
                        @Override public void run() {
                            try {
                                startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                        android.net.Uri.parse("package:" + getPackageName())));
                            } catch (Throwable t) {
                                ui.message("הצגה מעל אפליקציות", "לא הצלחתי לפתוח את ההגדרה: " + Files.why(t));
                            }
                        }
                    });
                }
            }
        }
        if (Keys.floatSupported()) {
            toggleRow("כפתור מיקרופון צף ליד שדה כתיבה באפליקציות אחרות", Prefs.floatMic(this), new Toggle() {
                @Override public void set(boolean v) {
                    Prefs.setFloatMic(SettingsActivity.this, v);
                    Keys.applyFloat();
                    if (v && !Keys.running()) shortcutHelp();
                }
            });
        }
    }

    private void phoneRows() {
        addSection("שיחות");
        toggleRow("חיוג מיד כשנמצא איש קשר אחד (בלי אישור)", Prefs.autoCall(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setAutoCall(SettingsActivity.this, v); }
        });
        choiceRow("כמה שיחות להציג ב\"מי התקשר\"", Prefs.CALLS_NAMES, Prefs.callsChoice(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setCallsChoice(SettingsActivity.this, i); render(); }
        });
        String em = Prefs.emergency(this);
        row("איש קשר לחירום", em.length() > 0 ? em + " (\"חירום\" מכין לו SMS עם המיקום)" : "לא הוגדר - לחיצה להגדרה", new Runnable() {
            @Override public void run() {
                contactName("איש קשר לחירום", new Ui.OnText() {
                    @Override public void onText(String s) {
                        Prefs.setEmergency(SettingsActivity.this, s);
                        render();
                    }
                });
            }
        });
        toggleRow("צלצול חזק כשאותו מספר מתקשר 3 פעמים תוך 5 דקות (גם במצב שקט)", Prefs.findCalls(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setFindCalls(SettingsActivity.this, v);
                if (v) ask(android.Manifest.permission.READ_PHONE_STATE, android.Manifest.permission.READ_CALL_LOG);
            }
        });
        toggleRow("צלצול חזק כשמגיע SMS עם מילת הקוד", Prefs.findSms(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setFindSms(SettingsActivity.this, v);
                if (v) ask(android.Manifest.permission.RECEIVE_SMS);
            }
        });
        if (Prefs.findSms(this)) {
            row("מילת הקוד", Prefs.findCode(this), new Runnable() {
                @Override public void run() {
                    ui.input("מילת הקוד (לפחות 3 תווים)", Prefs.findCode(SettingsActivity.this), new Ui.OnText() {
                        @Override public void onText(String s) {
                            if (Guard.normCode(s).length() >= 3) Prefs.setFindCode(SettingsActivity.this, s);
                            render();
                        }
                    });
                }
            });
            toggleRow("לשלוח בחזרה את המיקום ב-SMS", Prefs.findLocation(this), new Toggle() {
                @Override public void set(boolean v) {
                    Prefs.setFindLocation(SettingsActivity.this, v);
                    if (v) ask(android.Manifest.permission.ACCESS_FINE_LOCATION, android.Manifest.permission.SEND_SMS);
                }
            });
        }
        addSection("מוזיקה וניווט");
        musicRow();
        navRow();
        connectedRows();
        addSection("קבצים");
        toggleRow("לחפש גם בתוך מסמכים (הם נקראים בזמן טעינה)", Prefs.docSearch(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setDocSearch(SettingsActivity.this, v);
                if (v) {
                    DocService.daily(SettingsActivity.this);
                    DocService.start(SettingsActivity.this, false);
                } else DocService.forget(SettingsActivity.this);
            }
        });
        if (Build.VERSION.SDK_INT < 21) {
            toggleRow("לכתוב לכרטיס הזיכרון עם root (רק במכשיר שכבר יש בו root)", Prefs.rootCard(this), new Toggle() {
                @Override public void set(boolean v) {
                    Prefs.setRootCard(SettingsActivity.this, v);
                    FileJobs.access(SettingsActivity.this).refresh();
                }
            });
        }
        addSection("אפליקציות נלוות");
        for (int k = 0; k < Link.PKGS.length; k++) companionRow(k);
        addSection("אפליקציות שעונות לעוזר");
        apps.rows();
    }

    /** כל אפליקציה מותקנת שהעוזר יודע לעבוד איתה, מעצמה. */
    private void connectedRows() {
        List<Connected.App> l = Connected.list(this);
        if (l.isEmpty()) return;
        addSection("אפליקציות שהעוזר עובד איתן");
        for (final Connected.App a : l) {
            row(a.name, (a.version.length() > 0 ? "גרסה " + a.version + " · " : "") + a.what, new Runnable() {
                @Override public void run() {
                    Intent i = Connected.launch(SettingsActivity.this, a.pkg);
                    try {
                        if (i != null) startActivity(i);
                        else ui.message(a.name, a.what);
                    } catch (Throwable t) {
                        ui.message(a.name, "לא נפתחה: " + Files.why(t));
                    }
                }
            });
        }
    }

    private void commandsRows() {
        commandsRow();
        macros.row();
        row("חיבור למאקרו דרואיד", MacroDroid.installed(this)
                ? "איך מגדירים מאקרו שהעוזר מפעיל (ושעונה לו)"
                : "לא מותקן. הורדה והוראות", new Runnable() {
            @Override public void run() { macroHelp(null, null); }
        });
    }

    private void timesRows() {
        toggleRow("מצב שבת: השתקה בכניסת שבת וחג, והחזרת הצלצול בצאתם", Prefs.shabbat(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setShabbat(SettingsActivity.this, v);
                Shabbat.apply(SettingsActivity.this);
                if (v && Build.VERSION.SDK_INT >= 24) {
                    android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                        try {
                            startActivity(new Intent("android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS"));
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });
        if (Prefs.shabbat(this)) {
            choiceRow("מתי להשתיק", Prefs.SHABBAT_BEFORE_NAMES, Prefs.shabbatBefore(this), new Ui.OnChoose() {
                @Override public void onChoose(int i) {
                    Prefs.setShabbatBefore(SettingsActivity.this, i);
                    Shabbat.apply(SettingsActivity.this);
                    render();
                }
            });
            choiceRow("מצב הטלפון בשבת", Prefs.SHABBAT_MODE_NAMES, Prefs.shabbatMode(this), new Ui.OnChoose() {
                @Override public void onChoose(int i) {
                    Prefs.setShabbatMode(SettingsActivity.this, i);
                    Shabbat.apply(SettingsActivity.this);
                    render();
                }
            });
            choiceRow("תזכורת לפני הדלקת הנרות", Prefs.CANDLES_NAMES, Prefs.candlesChoice(this), new Ui.OnChoose() {
                @Override public void onChoose(int i) {
                    Prefs.setCandlesChoice(SettingsActivity.this, i);
                    Shabbat.apply(SettingsActivity.this);
                    render();
                    if (i != 0 && Build.VERSION.SDK_INT >= 33) ask("android.permission.POST_NOTIFICATIONS");
                }
            });
            String[] st = Shabbat.status(this);
            row(st[0], st[1], new Runnable() {
                @Override public void run() {
                    ui.message("מצב שבת", "הזמנים לפי העיר והדלקת הנרות שבחרת ב\"זמנים ותזכורות\". "
                            + "צאת השבת והחג - צאת הכוכבים. חג שסמוך לשבת נחשב רצף אחד, והצלצול חוזר רק בסופו. "
                            + "ימים טובים לפי ארץ ישראל.\n"
                            + "אם מצב לילה פועל: הוא לא יחזיר צלצול באמצע שבת, ואם השבת יוצאת בשעות הלילה - "
                            + "הצלצול יחזור בסוף הלילה.\n"
                            + "באנדרואיד 12 ומעלה ההשתקה עלולה להתאחר בכמה דקות - אפשר לבחור להשתיק מוקדם יותר.");
                }
            });
        }
        toggleRow("השתקה אוטומטית בלילה", Prefs.night(this), new Toggle() {
            @Override public void set(boolean v) {
                Prefs.setNight(SettingsActivity.this, v);
                Guard.applyNight(SettingsActivity.this);
                if (v && Build.VERSION.SDK_INT >= 24) {
                    android.app.NotificationManager nm = (android.app.NotificationManager) getSystemService(NOTIFICATION_SERVICE);
                    if (nm != null && !nm.isNotificationPolicyAccessGranted()) {
                        try {
                            startActivity(new Intent("android.settings.NOTIFICATION_POLICY_ACCESS_SETTINGS"));
                        } catch (Throwable ignored) {
                        }
                    }
                }
            }
        });
        if (Prefs.night(this)) {
            timeRow("מ-", true);
            timeRow("עד", false);
        }
        choiceRow("כשמגיעה תזכורת", Prefs.REMINDER_SHOW_NAMES, Prefs.reminderShow(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                Prefs.setReminderShow(SettingsActivity.this, i);
                render();
                if (i == 0) return;
                if (!needOverlay("כדי להציג את החלונית מעל אפליקציות אחרות")) ReminderPopup.demo(SettingsActivity.this);
            }
        });
        overlayRow(Prefs.reminderShow(this) == 1, "החלונית של התזכורות עוד לא מוצגת");
        addSection("לוח");
        choiceRow("עיר", Zmanim.cityNames(), Prefs.city(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setCity(SettingsActivity.this, i); Shabbat.apply(SettingsActivity.this); MacroRunner.apply(SettingsActivity.this); render(); }
        });
        choiceRow("הדלקת נרות לפני השקיעה", Zmanim.CANDLE_NAMES, Prefs.candles(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setCandles(SettingsActivity.this, i); Shabbat.apply(SettingsActivity.this); MacroRunner.apply(SettingsActivity.this); render(); }
        });
        choiceRow("יום זיכרון/הולדת ב\"אדר\" בשנה מעוברת", Prefs.ADAR_NAMES, Prefs.adarRule(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setAdarRule(SettingsActivity.this, i); Reminders.recomputeYearly(SettingsActivity.this); render(); }
        });
        choiceRow("יום ל' בחודש שהשנה יש בו 29 יום", Prefs.DAY30_NAMES, Prefs.day30Rule(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setDay30Rule(SettingsActivity.this, i); Reminders.recomputeYearly(SettingsActivity.this); render(); }
        });
    }

    private void booksRows() {
        // 22.12.2026: "איך אני אמור לחפש, ואיך אני יכול לדעת מה יש"
        // צילום 38: שורה אחת קצרה מתחת לכל כותרת; הנתיבים והפירוט - בחלון שנפתח
        LinearLayout booksRow = row("רשימת הספרים וחיפוש", "לפי נושא, ספר ופרק", new Runnable() {
            @Override public void run() { startActivity(BooksActivity.list(SettingsActivity.this, "").putExtra(BooksActivity.SETTINGS, true)); }
        });
        seforimBooksValue = (TextView) booksRow.getChildAt(1);
        toggleRow("איחוד תוצאות לפי ספר", Prefs.groupBooks(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setGroupBooks(SettingsActivity.this, v); }
        });
        seforimIndexRow = row("הורדת ספרים", "...", new Runnable() {
            @Override public void run() { openDownloads(false); }
        });
        seforimIndexValue = (TextView) seforimIndexRow.getChildAt(1);
        row("הורדת מאגרים", "ויקיסוגיה, ויקישיבה, מילון כלי קודש ועוד", new Runnable() {
            @Override public void run() { openDownloads(true); }
        });
        addSection("הקבצים שבטלפון");
        LinearLayout dbRow = row("קובץ הספרים", "מחפש...", new Runnable() {
            @Override public void run() { chooseSeforimDb(); }
        });
        seforimDbValue = (TextView) dbRow.getChildAt(1);
        LinearLayout zstRow = row("קבצים דחוסים", "מחפש...", new Runnable() {
            @Override public void run() { unpackBooks(); }
        });
        seforimZstValue = (TextView) zstRow.getChildAt(1);
        final Wiki wiki = Core.get(this).assistant.wiki();
        final LinearLayout zimRow = row("קבצי ZIM", "מחפש קבצים...", new Runnable() {
            @Override public void run() {
                // אנדרואיד 11+ בלי "גישה לכל הקבצים" - הקבצים לא נראים; קודם מבקשים גישה
                if (Files.needAllFiles()) {
                    try {
                        startActivity(Files.allFilesIntent(SettingsActivity.this));
                        askedAllFiles = true;
                        return;
                    } catch (Throwable ignored) {
                    }
                }
                scanZims(wiki, true);
            }
        });
        zimValue = (TextView) zimRow.getChildAt(1);
        scanZims(wiki, false);
        seforimStatus();
    }

    private void chatRows() {
        addSection("השיחה");
        // 20.12.2026: הניקוי מחק תמיד גם את הפירוט ביומן - עכשיו המשתמש בוחר
        row("ניקוי השיחה", "מוחק את הבקשות והתשובות שעל המסך. את הפירוט ביומן - לבחירתך", new Runnable() {
            @Override public void run() {
                ui.choose("ניקוי השיחה", new String[]{"רק השיחה (הפירוט ביומן נשאר)", "השיחה וגם הפירוט ביומן"}, -1,
                        new Ui.OnChoose() {
                            @Override public void onChoose(int i) {
                                Core.get(SettingsActivity.this).clearHistory();
                                if (i == 1) Diag.clear(SettingsActivity.this); // efrul-port: diag
                                ui.message("ניקוי השיחה", (i == 1 ? "השיחה והפירוט ביומן נוקו." : "השיחה נוקתה, והפירוט ביומן נשאר.")
                                        + " השיחה תיעלם כשתחזור למסך הראשי.");
                            }
                        });
            }
        });
        // 18.12.2026: "איך אני מגיע להיסטוריה? לא מצאתי" - עד עכשיו רק בקול/בהקלדה "היסטוריה"
        row("היסטוריית בקשות", "הבקשות האחרונות שלך (אפשר גם להגיד \"היסטוריה\" או \"חפש בהיסטוריה...\")", new Runnable() {
            @Override public void run() {
                Core.get(SettingsActivity.this).askOnReturn("היסטוריה", false);
                startActivity(new Intent(SettingsActivity.this, MainActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
                finish();
            }
        });
        choiceRow("בכל פתיחה", Prefs.OPEN_NAMES, Prefs.openMode(this), new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setOpenMode(SettingsActivity.this, i); render(); }
        });
        addSection("גיבוי");
        File bf = Backup.file(this);
        row("גיבוי ההגדרות לקובץ", bf.isFile()
                ? "גיבוי אחרון: " + Backup.dateText(bf.lastModified()) + " · " + bf.getAbsolutePath()
                : "כל ההגדרות, הפקודות, תיקוני השמיעה והכינויים - לקובץ " + bf.getAbsolutePath(), new Runnable() {
            @Override public void run() { backupNow(); }
        });
        row("שחזור הגדרות מקובץ", "מהקובץ בתיקיית העוזר או מקובץ שבוחרים (ההגדרות הנוכחיות יוחלפו, אחרי אישור)", new Runnable() {
            @Override public void run() { restoreMenu(); }
        });
        row("שליחת קובץ הגיבוי", "שומר גיבוי עדכני ושולח אותו דרך תפריט השיתוף", new Runnable() {
            @Override public void run() { shareBackup(); }
        });
    }

    private void helpRows() {
        row(Guide.TITLE, "מה אפשר לבקש, לפי נושאים", new Runnable() {
            @Override public void run() { guideWindow(); }
        });
        row(Faq.TITLE, "שאלות נפוצות ותשובות", new Runnable() {
            @Override public void run() { faqWindow(); }
        });
        row("מקשים", "✱ דיבור · # הגדרות · חיוג = אישור", new Runnable() {
            @Override public void run() { ui.message("מקשים", keysHelp()); }
        });
        row("שליחת יומן תקלות", "שולח את היומן ואת פירוט הבקשות דרך תפריט השיתוף", new Runnable() {
            @Override public void run() { shareLog(); }
        });
        row("עדכון גרסה", "בדיקה אם יש גרסה חדשה", new Runnable() {
            @Override public void run() { Updater.manualCheck(SettingsActivity.this, ui); }
        });
        toggleRow("לבדוק עדכונים אוטומטית כשיש רשת", Prefs.autoUpdate(this), new Toggle() {
            @Override public void set(boolean v) { Prefs.setAutoUpdate(SettingsActivity.this, v); }
        });
        row("אודות", versionName(), new Runnable() {
            @Override public void run() { aboutWindow(); }
        });
    }

    private ScrollView scroller;

    private static final String SECTION_TAG = "section";

    private void addSection(String name) {
        TextView t = ui.section(name);
        t.setTag(SECTION_TAG);
        list.addView(t);
    }

    /** הטקסט הראשון בשורה (הכותרת שלה), או null. */
    private static String firstText(View v) {
        if (v instanceof TextView) {
            CharSequence c = ((TextView) v).getText();
            return c == null || c.length() == 0 ? null : c.toString().replace('\n', ' ').trim();
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                String s = firstText(g.getChildAt(i));
                if (s != null) return s;
            }
        }
        return null;
    }

    /** כל הטקסט בשורה (כותרת וערך) - לחיפוש. */
    private static void allText(View v, StringBuilder out) {
        if (v instanceof TextView) {
            CharSequence c = ((TextView) v).getText();
            if (c != null) out.append(' ').append(c);
        } else if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) allText(g.getChildAt(i), out);
        }
    }

    /** חיפוש בכל ההגדרות: רשימה עם שדה סינון; בחירה פותחת את הנושא ומסמנת את השורה. */
    private void openSearch() {
        final List<int[]> at = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        // השורות של כל הנושאים נבנות בצד, בלי להציג אותן ובלי לסרוק קבצים
        LinearLayout keep = list, index = seforimIndexRow;
        View first = firstRow;
        TextView[] values = {zimValue, seforimDbValue, seforimIndexValue, seforimBooksValue, seforimZstValue};
        indexing = true;
        try {
            for (int t = 0; t < SettingsTopics.NAMES.length; t++) {
                list = ui.column();
                topicRows(t);
                for (int i = 0; i < list.getChildCount(); i++) {
                    View v = list.getChildAt(i);
                    if (SECTION_TAG.equals(v.getTag())) continue;
                    String title = firstText(v);
                    if (title == null || title.length() < 2) continue;
                    StringBuilder all = new StringBuilder();
                    allText(v, all);
                    String extra = all.toString().replace('\n', ' ').replaceAll("\\s+", " ").trim();
                    if (extra.startsWith(title)) extra = extra.substring(title.length()).trim();
                    if (extra.endsWith("...")) extra = ""; // "מחפש קבצים...": השורה נבנתה בלי לסרוק
                    if (extra.length() > 60) extra = extra.substring(0, 60) + "…";
                    String also = searchAlias(title);
                    labels.add(title + "  ·  " + SettingsTopics.NAMES[t] + (extra.length() > 0 ? "\n" + extra : "") + (also.length() > 0 ? "\n(" + also + ")" : ""));
                    at.add(new int[]{t, i});
                }
            }
        } finally {
            indexing = false;
            list = keep;
            firstRow = first;
            seforimIndexRow = index;
            zimValue = values[0];
            seforimDbValue = values[1];
            seforimIndexValue = values[2];
            seforimBooksValue = values[3];
            seforimZstValue = values[4];
        }
        ui.pick("חיפוש בהגדרות", labels.toArray(new String[0]), new Ui.OnChoose() {
            @Override public void onChoose(int i) { show(at.get(i)[0], at.get(i)[1]); }
        }, true);
    }

    /** מילים נוספות שמוצאות שורה בחיפוש (18.12.2026: חיפוש "לוג" לא מצא את שליחת היומן). */
    static String searchAlias(String title) {
        if (title == null) return "";
        if (title.equals("הורדת מאגרים")) return "ZIM, ויקי, אנציקלופדיה";
        if (title.contains("בתוך מסמכים")) return "קבצים, PDF, וורד, אינדקס";
        if (title.contains("יומן")) return "לוג, log, באג, תקלה, שגיאה";
        if (title.contains("היסטוריית")) return "היסטוריה, בקשות קודמות";
        if (title.contains("קיצור מקש") || title.contains("לחיצה ארוכה")) return "מקש, כפתור, קיצור";
        return "";
    }

    private void jumpTo(final View target) {
        if (scroller == null || target == null) return;
        scroller.post(new Runnable() {
            @Override public void run() {
                int y = target.getTop() - ui.dp(40); // גם הכותרת הקטנה שמעל השורה נראית
                scroller.scrollTo(0, Math.max(0, y));
                if (!target.requestFocus()) {
                    View f = target instanceof ViewGroup ? ((ViewGroup) target).getFocusables(View.FOCUS_DOWN).isEmpty() ? null
                            : ((ViewGroup) target).getFocusables(View.FOCUS_DOWN).get(0) : null;
                    if (f != null) f.requestFocus();
                }
            }
        });
    }

    /** מקש "חיפוש" (במכשירים שיש להם) או ✱ במסך ההגדרות: חיפוש בהגדרות. */
    @Override
    public boolean onKeyUp(int keyCode, android.view.KeyEvent event) {
        if (keyCode == android.view.KeyEvent.KEYCODE_SEARCH
                || keyCode == android.view.KeyEvent.KEYCODE_STAR && !(getCurrentFocus() instanceof android.widget.EditText)) {
            openSearch();
            return true;
        }
        int t = SettingsTopics.ofKey(keyCode);
        if (topic < 0 && t >= 0 && !(getCurrentFocus() instanceof android.widget.EditText)) {
            show(t, -1);
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private TextView zimValue;

    /** חיפוש קובצי ZIM ברקע (סריקת הזיכרון והכרטיס יכולה לקחת זמן) ועדכון השורה. */
    /** חזרה ממסך "גישה לכל הקבצים" - סורקים שוב. */
    private boolean askedAllFiles;
    private boolean openedBooks;

    private void openDownloads(boolean zim) {
        openedBooks = true;
        startActivity(DownloadsActivity.intent(this, zim));
    }

    // ---------- אישור "הצגה מעל אפליקציות אחרות" (אייקון צף, חלונית תזכורת) ----------

    private boolean askedOverlay;

    /** שורת תזכורת כל עוד האישור חסר. */
    private void overlayRow(boolean wanted, String what) {
        if (!wanted || FloatIcon.allowed(this)) return;
        row(what, "חסר אישור \"הצגה מעל אפליקציות אחרות\". לחיצה לאישור", new Runnable() {
            @Override public void run() { openOverlay(); }
        });
    }

    /** true = האישור חסר, והוצגה בקשה. */
    private boolean needOverlay(String why) {
        if (FloatIcon.allowed(this)) return false;
        ui.confirm("צריך אישור אחד", why + ", צריך לאשר לעוזר \"הצגה מעל אפליקציות אחרות\" במסך שייפתח.", "למסך האישור", "אחר כך", new Runnable() {
            @Override public void run() { openOverlay(); }
        }, null);
        return true;
    }

    private void openOverlay() {
        askedOverlay = true;
        try {
            startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + getPackageName())));
        } catch (Throwable t) {
            // יש מכשירי מולטימדיה בלי המסך הזה
            ui.message("הצגה מעל אפליקציות", "המסך הזה לא נמצא במכשיר. אפשר לחפש אותו בהגדרות המכשיר, תחת אפליקציות > עוזר אישי.");
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (askedAllFiles) {
            askedAllFiles = false;
            scanZims(Core.get(this).assistant.wiki(), true);
        } else if (openedBooks) { // חזרה ממסך ההורדות
            openedBooks = false;
            seforimStatus();
            scanZims(Core.get(this).assistant.wiki(), false);
        }
        if (askedOverlay) {
            askedOverlay = false;
            Background.apply(this);
            render();
        }
        if (askedAssist) {
            askedAssist = false;
            render(); // חזרה מבחירת העוזר - לעדכן אם הוגדר
        }
        askLogReset(this, ui);
    }

    /** (בלי הפניה ל-AssistService, שלא קיים באנדרואיד 4.4) האם העוזר שלנו מוגדר כרגע כעוזר ברירת המחדל (קריאה זהירה - המפתחות לא מתועדים). */
    private static boolean isDefaultAssistant(android.content.Context c) {
        String pkg = c.getPackageName();
        String[] keys = {"assistant", "voice_interaction_service"};
        for (String k : keys) {
            try {
                String v = android.provider.Settings.Secure.getString(c.getContentResolver(), k);
                if (v != null && v.startsWith(pkg + "/")) return true;
            } catch (Throwable ignored) {
            }
        }
        return false;
    }

    /** חזרה ממסך העוזר הדיגיטלי של המערכת - מעדכנים את השורה. */
    private boolean askedAssist;

    /** פותח את בחירת "עוזר דיגיטלי" במערכת (אנדרואיד 6+). */
    /** מילת ההפעלה. עד אנדרואיד 9 מגיעים לכאן אחרי אישור (סוללה, ומיקרופון שתפוס לאפליקציות אחרות). */
    private void setWake(boolean on) {
        Prefs.setWakeWord(this, on);
        if (on && Build.VERSION.SDK_INT >= 33) ask("android.permission.POST_NOTIFICATIONS");
        WakeWord.apply(this);
        render();
    }

    private void openAssistSettings() {
        String[] actions = Build.VERSION.SDK_INT >= 24
                ? new String[]{"android.settings.VOICE_INPUT_SETTINGS", "android.settings.MANAGE_DEFAULT_APPS_SETTINGS"}
                : new String[]{"android.settings.VOICE_INPUT_SETTINGS"};
        for (String a : actions) {
            try {
                Intent i = new Intent(a);
                i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
                askedAssist = true;
                return;
            } catch (Throwable ignored) {
            }
        }
        ui.message("עוזר ברירת מחדל", "לא ניתן לפתוח את ההגדרה במכשיר הזה. אפשר למצוא אותה בהגדרות > אפליקציות > אפליקציות ברירת מחדל > עוזר דיגיטלי, ולבחור \"עוזר אישי\".");
    }

    private void scanZims(final Wiki wiki, final boolean rescan) {
        final TextView target = zimValue;
        if (target == null || indexing) return;
        target.setText("מחפש קבצים...");
        new Thread(new Runnable() {
            @Override public void run() {
                if (rescan) wiki.rescan(SettingsActivity.this);
                final List<String> names = wiki.names(SettingsActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        target.setText(names.isEmpty()
                                ? (Files.needAllFiles() ? "אין לעוזר גישה לקבצים. לחיצה = מתן \"גישה לכל הקבצים\""
                                        : "לא נמצאו קבצים בזיכרון או בכרטיס. לחיצה = חיפוש מחדש")
                                : join(names) + "  (לחיצה = חיפוש מחדש)");
                    }
                });
            }
        }, "zim-scan").start();
    }

    private int focusedRowIndex() {
        if (list == null) return -1;
        View f = getCurrentFocus();
        for (int i = 0; i < list.getChildCount(); i++) if (list.getChildAt(i) == f) return i;
        return -1;
    }

    // ---------- ספרי אוצריא ----------

    private TextView seforimDbValue, seforimIndexValue, seforimBooksValue, seforimZstValue;
    private LinearLayout seforimIndexRow;

    private void seforimStatus() {
        final TextView dbv = seforimDbValue, ixv = seforimIndexValue, zv = seforimZstValue;
        if (dbv == null || indexing) return;
        new Thread(new Runnable() {
            @Override public void run() {
                final java.io.File f = Seforim.locate(SettingsActivity.this);
                final List<java.io.File> ix = Seforim.indexes(SettingsActivity.this);
                final List<java.io.File> pk = Seforim.packFiles(SettingsActivity.this);
                final String zs = zstText(Seforim.zstFiles(SettingsActivity.this), Seforim.originals(SettingsActivity.this));
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        dbv.setText(Files.needAllFiles() && f == null && pk.isEmpty() ? "צריך לאשר לעוזר גישה לקבצים"
                                : seforimFilesText(f, pk));
                        if (zv != null) zv.setText(zs);
                        ixv.setText(!Prefs.otzariaOpen(SettingsActivity.this) ? "ספרים נוספים: מפרשים, הלכה ועוד" : f != null ? (ix.isEmpty() ? "אינדקס לחיפוש מהיר (לא ירד עדיין)" : "אינדקס לחיפוש מהיר: ירד")
                                : pk.isEmpty() ? "תנ\"ך, משנה, תלמוד ועוד" : "להוסיף עוד ספרים");
                    }
                });
            }
        }, "seforim-scan").start();
        final TextView bv = seforimBooksValue;
        if (bv == null) return;
        new Thread(new Runnable() {
            @Override public void run() {
                final String s = Seforim.describe(SettingsActivity.this);
                if (s == null) return;
                runOnUiThread(new Runnable() {
                    @Override public void run() { bv.setText(s); }
                });
            }
        }, "seforim-describe").start();
    }

    /** "seforim.db · 194 MB", "3 קבצים · 210 MB"; הנתיב המלא - ברשימה שנפתחת בלחיצה. */
    static String seforimFilesText(java.io.File full, List<java.io.File> packs) {
        String s;
        if (full != null) s = full.getName() + " · " + mb(full.length());
        else if (packs.size() == 1) s = packs.get(0).getName() + " · " + mb(packs.get(0).length());
        else if (packs.size() > 1) {
            long sum = 0;
            for (java.io.File x : packs) sum += x.length();
            s = packs.size() + " קבצים · " + mb(sum);
        } else {
            s = "לא נמצא. לחיצה לחיפוש";
        }
        return s;
    }

    private static long size(List<java.io.File> l) {
        long n = 0;
        for (java.io.File f : l) n += f.length();
        return n;
    }

    /** השורה "קבצים דחוסים": כמה מחכים לפתיחה; ואם הכול נפתח - כמה מקום תופסים המקוריים. */
    static String zstText(List<java.io.File> closed, List<java.io.File> originals) {
        if (!closed.isEmpty()) return (closed.size() == 1 ? "קובץ אחד" : closed.size() + " קבצים") + ", " + mb(size(closed)) + ". לחיצה לפתיחה";
        if (!originals.isEmpty()) return "הכול כבר נפתח. המקוריים תופסים " + mb(size(originals)) + ". לחיצה למחיקה";
        return "אין";
    }

    /** פתיחת הקבצים הדחוסים בלחיצה (27.12.2026: "תוסיף אפשרות חילוץ גם בכפתור בהגדרות"). */
    private void unpackBooks() {
        if (Files.needAllFiles()) {
            try {
                startActivity(Files.allFilesIntent(this));
                return;
            } catch (Throwable ignored) {
            }
        }
        if (seforimZstValue != null) seforimZstValue.setText("מחפש...");
        new Thread(new Runnable() {
            @Override public void run() {
                Seforim.rescan();
                final List<java.io.File> closed = Seforim.zstFiles(SettingsActivity.this), originals = Seforim.originals(SettingsActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        if (seforimZstValue != null) seforimZstValue.setText(zstText(closed, originals));
                        if (closed.isEmpty() && originals.isEmpty()) ui.message("קבצים דחוסים", "אין בטלפון קובצי ספרים דחוסים.");
                        else if (closed.isEmpty()) askDeleteOriginals("כל הקבצים הדחוסים כבר נפתחו.", originals);
                        else ui.confirm("קבצים דחוסים", "לפתוח " + (closed.size() == 1 ? "את " + closed.get(0).getName() : closed.size() + " קבצים") + " (" + mb(size(closed)) + ")?\nזה לוקח כמה דקות.",
                                    "פתיחה", "ביטול", new Runnable() {
                                        @Override public void run() { unpackNow(); }
                                    }, null);
                    }
                });
            }
        }, "seforim-find").start();
    }

    private void unpackNow() {
        final java.util.concurrent.atomic.AtomicBoolean cancel = new java.util.concurrent.atomic.AtomicBoolean();
        final Ui.Progress p = ui.progress("פותח את הקבצים", "0%", new Runnable() {
            @Override public void run() { cancel.set(true); }
        });
        p.text.setKeepScreenOn(true);
        new Thread(new Runnable() {
            @Override public void run() {
                final String res = Seforim.unpackAll(SettingsActivity.this, new Updater.Progress() {
                    @Override public void onProgress(final int pct) {
                        runOnUiThread(new Runnable() {
                            @Override public void run() { p.text.setText(pct + "%"); }
                        });
                    }
                }, cancel);
                final List<java.io.File> originals = Seforim.originals(SettingsActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        p.dialog.dismiss();
                        seforimStatus();
                        if (originals.isEmpty() || cancel.get()) ui.message("קבצים דחוסים", res);
                        else askDeleteOriginals(res, originals);
                    }
                });
            }
        }, "seforim-unzstd").start();
    }

    /** אחרי הפתיחה: למחוק את הקבצים הדחוסים המקוריים? רק באישור, ורק כאלה שהקובץ הפתוח שלהם נבדק. */
    private void askDeleteOriginals(String before, final List<java.io.File> originals) {
        ui.confirm("קבצים דחוסים", before + "\n\n" + Seforim.deleteAsk(originals), "מחיקה", "להשאיר", new Runnable() {
            @Override public void run() {
                ui.message("קבצים דחוסים", Seforim.deleteOriginals(originals));
                seforimStatus();
            }
        }, null);
    }

    private static String mb(long bytes) {
        return bytes >= 1024L * 1024 * 1024 ? String.format(java.util.Locale.ROOT, "%.1f GB", bytes / 1073741824.0)
                : (bytes / (1024 * 1024)) + " MB";
    }

    private void chooseSeforimDb() {
        if (Files.needAllFiles()) {
            try {
                startActivity(Files.allFilesIntent(this));
                return;
            } catch (Throwable ignored) {
            }
        }
        seforimDbValue.setText("מחפש...");
        new Thread(new Runnable() {
            @Override public void run() {
                Seforim.rescan();
                final List<java.io.File> all = Seforim.findAll(SettingsActivity.this);
                Seforim.Copy found = null;
                try {
                    found = Seforim.copy(SettingsActivity.this);
                } catch (Throwable t) {
                    Files.log("חיפוש עותק כפול: " + t);
                }
                final Seforim.Copy copy = found;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        final String[] items = new String[all.size() + (copy == null ? 1 : 2)];
                        for (int i = 0; i < all.size(); i++) items[i] = Files.place(SettingsActivity.this, all.get(i)) + " (" + mb(all.get(i).length()) + ")";
                        items[all.size()] = "בחירה מהתיקיות בטלפון";
                        if (copy != null) items[all.size() + 1] = "עותק כפול: " + copy.file.getName() + " (" + mb(copy.file.length()) + ")";
                        seforimStatus();
                        ui.choose("מאגר הספרים", items, -1, new Ui.OnChoose() {
                            @Override public void onChoose(int i) {
                                if (i < all.size()) {
                                    setSeforimDb(all.get(i).getAbsolutePath());
                                    return;
                                }
                                if (i > all.size()) {
                                    ui.confirm("עותק כפול", copy.ask(), "מחיקה", "להשאיר", new Runnable() {
                                        @Override public void run() {
                                            ui.message("עותק כפול", Seforim.deleteCopy(copy.file));
                                            if (Prefs.seforimDb(SettingsActivity.this).equals(copy.file.getAbsolutePath())) Prefs.setSeforimDb(SettingsActivity.this, "");
                                            seforimStatus();
                                        }
                                    }, null);
                                    return;
                                }
                                // 21.12.2026: בלי הקלדת נתיב - בחירה בדפדוף בין התיקיות
                                browseSeforim(null);
                            }
                        });
                    }
                });
            }
        }, "seforim-find").start();
    }

    /**
     * דפדוף בתיקיות הטלפון ובחירת קובץ הספרים (.db), או תיקייה שבה העוזר יחפש את החלקים.
     * dir = null: הזיכרון והכרטיס. נתיב אמיתי (לא Uri) - SQLite צריך קובץ, והמאגר גדול מכדי להעתיק.
     */
    private void browseSeforim(java.io.File from) {
        // זיכרון אחד בלבד: נכנסים אליו ישר, בלי מסך עם שורה אחת (צילום 27: "למה זה מופיע כך?")
        final boolean single = Files.storageRoots(this).size() == 1;
        final java.io.File dir = from == null && single ? Files.storageRoots(this).get(0) : from;
        final List<java.io.File> entries = new ArrayList<>();
        final List<String> labels = new ArrayList<>();
        if (dir == null) {
            for (java.io.File r : Files.storageRoots(this)) {
                entries.add(r);
                labels.add("▸ " + Files.place(this, r));
            }
        } else {
            boolean top = false;
            for (java.io.File r : Files.storageRoots(this)) if (r.equals(dir)) top = true;
            if (!(top && single)) {
                entries.add(top ? null : dir.getParentFile());
                labels.add("↑ תיקייה למעלה");
            }
            entries.add(dir);
            labels.add("✓ לחפש את הספרים בתיקייה הזו");
            java.io.File[] list = dir.listFiles();
            List<java.io.File> dirs = new ArrayList<>(), files = new ArrayList<>();
            if (list != null) {
                for (java.io.File f : list) {
                    if (f.getName().startsWith(".")) continue;
                    if (f.isDirectory()) dirs.add(f);
                    else if (f.getName().toLowerCase(java.util.Locale.ROOT).matches(".*\\.db(\\.zst)?$")) files.add(f);
                }
            }
            java.util.Collections.sort(dirs);
            java.util.Collections.sort(files);
            for (java.io.File f : dirs) {
                entries.add(f);
                labels.add("▸ " + f.getName());
            }
            for (java.io.File f : files) {
                entries.add(f);
                labels.add(f.getName() + " (" + mb(f.length()) + ")");
            }
        }
        final int here = dir == null ? -1 : entries.indexOf(dir);
        ui.choose(dir == null ? "איפה הספרים?" : Files.place(this, dir), labels.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                java.io.File f = entries.get(i);
                if (i == here) {
                    // התיקייה: חיפוש בה (גם בעומק) נוסף לחיפוש הרגיל
                    Prefs.setSeforimDir(SettingsActivity.this, dir.getAbsolutePath());
                    Seforim.rescan();
                    seforimStatus();
                    ui.message("מאגר הספרים", "העוזר יחפש את קובצי הספרים גם בתיקייה \"" + Files.place(SettingsActivity.this, dir) + "\".");
                } else if (f == null || f.isDirectory()) {
                    browseSeforim(f);
                } else if (f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".zst")) {
                    Prefs.setSeforimDir(SettingsActivity.this, f.getParent());
                    Seforim.rescan();
                    seforimStatus();
                    unpackBooks();
                } else if (SeforimFiles.byName(f.getName()) == SeforimFiles.PACK || SeforimFiles.byName(f.getName()) == SeforimFiles.INDEX) {
                    Prefs.setSeforimDir(SettingsActivity.this, f.getParent());
                    Seforim.rescan();
                    seforimStatus();
                    ui.message("מאגר הספרים", "החלקים בתיקייה \"" + Files.place(SettingsActivity.this, f.getParentFile()) + "\" ייפתחו בבקשה הבאה לספרים.");
                } else {
                    setSeforimDb(f.getAbsolutePath());
                }
            }
        });
    }

    private void setSeforimDb(String path) {
        Prefs.setSeforimDb(this, path);
        new Thread(new Runnable() {
            @Override public void run() { Seforim.close(); }
        }).start();
        seforimStatus();
    }

    // ---------- אפליקציות נלוות ----------

    /** שורה לאפליקציה נלווית: מותקנת? גרסה, מחוברת (info דרך Link, ברקע), ולחיצה לתפריט. */
    private void companionRow(final int k) {
        final String pkg = Link.PKGS[k];
        final String ver = Link.version(this, pkg);
        LinearLayout r = row(Link.NAMES[k], ver == null ? "לא מותקנת · לחיצה להורדה" : "גרסה " + ver + " · בודק חיבור...", new Runnable() {
            @Override public void run() { companionMenu(k); }
        });
        if (ver == null || indexing) return;
        final TextView value = (TextView) r.getChildAt(1);
        new Thread(new Runnable() {
            @Override public void run() {
                final String st;
                if (!Link.available(SettingsActivity.this, pkg)) {
                    st = "גרסה " + ver + " · בלי ממשק חיבור לעוזר (צריך לעדכן אותה)";
                } else {
                    Link.Result res = Link.ping(SettingsActivity.this, pkg);
                    String sum = res.str("summary");
                    st = res.ok ? "גרסה " + ver + " · מחוברת" + (sum != null && sum.length() > 0 ? " · " + sum : "")
                            : "גרסה " + ver + " · לא מחוברת: " + res.message(pkg);
                }
                runOnUiThread(new Runnable() {
                    @Override public void run() { value.setText(st); }
                });
            }
        }, "link-info").start();
    }

    private void companionMenu(final int k) {
        final String pkg = Link.PKGS[k];
        final boolean installed = Link.installed(this, pkg);
        final List<String> items = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        if (installed) {
            items.add("פתיחה");
            acts.add(new Runnable() {
                @Override public void run() {
                    Intent i = Link.launch(SettingsActivity.this, pkg);
                    if (i != null) startActivity(i);
                }
            });
        }
        items.add(installed ? "דף ההורדה (לעדכון)" : "הורדה מ-GitHub");
        acts.add(new Runnable() {
            @Override public void run() {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(Link.downloadUrl(pkg))));
                } catch (Throwable t) {
                    ui.message("הורדה", "אין דפדפן במכשיר. הכתובת:\n" + Link.downloadUrl(pkg));
                }
            }
        });
        if (installed && Link.available(this, pkg)) {
            if (k == 1) {
                final int n = Core.get(this).assistant.notes.all().size();
                if (n > 0) {
                    items.add("העברת " + n + " הפתקים מהעוזר לפנקס");
                    acts.add(new Runnable() {
                        @Override public void run() { moveNotes(); }
                    });
                }
            }
            if (k == 2) {
                final int n = yearlyReminders().size();
                if (n > 0) {
                    items.add("העברת " + n + " ימי זיכרון והולדת מהעוזר ללוח");
                    acts.add(new Runnable() {
                        @Override public void run() { moveYearly(); }
                    });
                }
            }
        }
        final Boolean orig = Link.originalEnabled(this, k);
        if (orig != null) {
            if (!Link.hasSu()) {
                items.add("מה עושים עם " + Link.ORIGINAL_NAMES[k]);
                acts.add(new Runnable() {
                    @Override public void run() {
                        ui.message(Link.ORIGINAL_NAMES[k], "במכשיר הזה אין root, ולכן אי אפשר להשבית את " + Link.ORIGINAL_NAMES[k] + " אוטומטית.\n\n"
                                + "מתקינים את ה" + Link.NAMES[k] + " של העוזר ומפסיקים להשתמש במקורי"
                                + (k == 0 ? ": מכבים בו את כל השעונים, כדי שלא יצלצלו פעמיים." : k == 1 ? ": מעבירים את הפתקים בייבוא שבפנקס." : "."));
                    }
                });
            } else if (orig && installed) {
                items.add("החלפת " + Link.ORIGINAL_NAMES[k] + " (root)");
                acts.add(new Runnable() {
                    @Override public void run() { confirmReplace(k); }
                });
            } else if (!orig) {
                items.add("החזרת " + Link.ORIGINAL_NAMES[k] + " (root)");
                acts.add(new Runnable() {
                    @Override public void run() { runRoot(k, false); }
                });
            }
        }
        ui.choose(Link.NAMES[k], items.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) { acts.get(i).run(); }
        });
    }

    private void confirmReplace(final int k) {
        ui.choose("להחליף את " + Link.ORIGINAL_NAMES[k] + "?", new String[]{
                "כן: גיבוי הנתונים שלו ל-Ozer/originals והשבתה (בלי מחיקה - אפשר להחזיר)", "ביטול"}, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) { if (i == 0) runRoot(k, true); }
        });
    }

    private void runRoot(final int k, final boolean replace) {
        android.widget.Toast.makeText(this, "מריץ עם root...", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final String log = replace ? Link.replaceOriginal(SettingsActivity.this, k) : Link.restoreOriginal(k);
                final Boolean now = Link.originalEnabled(SettingsActivity.this, k);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        boolean ok = now != null && now != replace;
                        String head = ok ? (replace ? Link.ORIGINAL_NAMES[k] + " הושבת. הגיבוי ב-Ozer/originals.\n"
                                + "את הייבוא עצמו עושים בהגדרות של ה" + Link.NAMES[k] + "." : Link.ORIGINAL_NAMES[k] + " הוחזר.")
                                : "הפעולה לא הצליחה.";
                        ui.message(Link.NAMES[k], head + "\n\nיומן:\n" + log);
                        render();
                    }
                });
            }
        }, "root").start();
    }

    /** תזכורות שנתיות עבריות בעוזר (ימי זיכרון והולדת). */
    private List<Reminders.Item> yearlyReminders() {
        List<Reminders.Item> out = new ArrayList<>();
        for (Reminders.Item i : Reminders.all(this)) if (Reminders.yearly(i.rule.replaceFirst("@.*", "")) != null) out.add(i);
        return out;
    }

    private void moveNotes() {
        move(true);
    }

    private void moveYearly() {
        move(false);
    }

    /** העברה (Migrate) ברקע, והודעה בסיום. */
    private void move(final boolean notes) {
        new Thread(new Runnable() {
            @Override public void run() {
                final String msg = notes ? Migrate.moveNotes(SettingsActivity.this) : Migrate.moveYearly(SettingsActivity.this);
                runOnUiThread(new Runnable() {
                    @Override public void run() { if (!isFinishing()) ui.message(notes ? "פנקס" : "לוח", msg); }
                });
            }
        }, "move").start();
    }

    // ---------- שורות ----------

    LinearLayout row(String title, String value, final Runnable onClick) {
        LinearLayout r = ui.column();
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackgroundDrawable(ui.ghost(16));
        r.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12));
        r.setMinimumHeight(ui.dp(56));
        r.addView(ui.text(title, 17, ui.onSurface, false));
        // הסבר בסוגריים בסוף השורה - בשורה משלו, כדי שלא ייחתך באמצע (צילום 28)
        if (value != null && value.length() > 0) r.addView(ui.text(value.replaceFirst(" \\((?=[^()]*\\)$)", "\n("), 14, ui.onSurfaceVariant, false));
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { onClick.run(); }
        });
        list.addView(r, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 8, 0, 8, 0));
        if (firstRow == null) firstRow = r;
        return r;
    }

    /** איפה מתנגנים שירים: בתוך העוזר, או באחת מאפליקציות המוזיקה שמותקנות. */
    private void musicRow() {
        final List<String> pkgs = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        pkgs.add("");
        names.add("בתוך העוזר");
        try {
            for (Phone.App a : Phone.players(this)) {
                pkgs.add(a.pkg);
                names.add(a.label);
            }
        } catch (Throwable ignored) {
        }
        String cur = Prefs.musicApp(this);
        int idx = Math.max(0, pkgs.indexOf(cur));
        if (cur.length() > 0 && !pkgs.contains(cur)) { // האפליקציה שנבחרה הוסרה
            pkgs.add(cur);
            names.add(cur + " (לא מותקנת)");
            idx = pkgs.size() - 1;
        }
        final int other = pkgs.size();
        names.add("אפליקציה אחרת...");
        choiceRow("השמעת שירים (\"תפעיל את השיר...\")", names.toArray(new String[0]), idx, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == other) {
                    anyPlayer();
                    return;
                }
                Prefs.setMusicApp(SettingsActivity.this, pkgs.get(i));
                render();
            }
        });
    }

    /** נגן שלא הצהיר על עצמו כנגן: בוחרים מכל האפליקציות. */
    private void anyPlayer() {
        final List<Phone.App> all = new ArrayList<>();
        for (Phone.App a : Phone.apps(this)) if (!a.pkg.equals(getPackageName())) all.add(a);
        java.util.Collections.sort(all, new java.util.Comparator<Phone.App>() {
            @Override public int compare(Phone.App a, Phone.App b) { return a.label.compareTo(b.label); }
        });
        String[] names = new String[all.size()];
        for (int i = 0; i < names.length; i++) names[i] = all.get(i).label;
        ui.choose("באיזו אפליקציה להשמיע שירים?", names, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setMusicApp(SettingsActivity.this, all.get(i).pkg); render(); }
        });
    }

    /** באיזו אפליקציה לנווט ("נווט לחיפה"): וייז, OsmAnd וכל אפליקציית מפות שמותקנת. 17.12.2026. */
    private void navRow() {
        final List<String> pkgs = new ArrayList<>();
        final List<String> names = new ArrayList<>();
        pkgs.add("");
        names.add("לשאול בפעם הראשונה");
        for (Navigate.App a : Navigate.installed(this)) {
            pkgs.add(a.pkg);
            names.add(a.label);
        }
        pkgs.add(Navigate.SYSTEM);
        names.add("אנדרואיד ישאל בכל פעם");
        String cur = Prefs.navApp(this);
        int idx = Math.max(0, pkgs.indexOf(cur));
        if (cur.length() > 0 && !pkgs.contains(cur)) { // האפליקציה שנבחרה הוסרה
            pkgs.add(cur);
            names.add(cur + " (לא מותקנת)");
            idx = pkgs.size() - 1;
        }
        choiceRow("ניווט (\"נווט לחיפה\")", names.toArray(new String[0]), idx, new Ui.OnChoose() {
            @Override public void onChoose(int i) { Prefs.setNavApp(SettingsActivity.this, pkgs.get(i)); render(); }
        });
        final String home = Prefs.homeAddress(this);
        row("כתובת הבית (ל\"תנווט הביתה\")", home.length() > 0 ? home : "לא נשמרה", new Runnable() {
            @Override public void run() {
                ui.input("כתובת הבית (למשל: הרצל 10 חולון)", home, new Ui.OnText() {
                    @Override public void onText(String text) { Prefs.setHomeAddress(SettingsActivity.this, text); render(); }
                });
            }
        });
    }

    private void choiceRow(final String title, final String[] names, final int current, final Ui.OnChoose cb) {
        row(title, names[Math.max(0, Math.min(names.length - 1, current))], new Runnable() {
            @Override public void run() { ui.choose(title, names, current, cb); }
        });
    }

    /** ערכת צבע: שורה עם עיגולי צבע, ובחירה מרשימה. */
    private void paletteRow() {
        final int cur = Prefs.palette(this);
        LinearLayout r = row("ערכת צבע", Ui.PALETTE_NAMES[cur], new Runnable() {
            @Override public void run() {
                ui.choose("ערכת צבע", Ui.PALETTE_NAMES, cur, new Ui.OnChoose() {
                    @Override public void onChoose(int i) { Prefs.setPalette(SettingsActivity.this, i); render(); }
                });
            }
        });
        LinearLayout dots = ui.row();
        dots.setPadding(0, ui.dp(6), 0, 0);
        for (int i = 0; i < Ui.PALETTE_SEEDS.length; i++) {
            View d = new View(this);
            int size = ui.dp(i == cur ? 22 : 16);
            android.graphics.drawable.GradientDrawable g = new android.graphics.drawable.GradientDrawable();
            g.setShape(android.graphics.drawable.GradientDrawable.OVAL);
            g.setColor(ui.dark ? Ui.mix(Ui.PALETTE_SEEDS[i], 0xFFFFFFFF, 0.45f) : Ui.PALETTE_SEEDS[i]);
            if (i == cur) g.setStroke(ui.dp(2), ui.onSurface);
            d.setBackgroundDrawable(g);
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(size, size);
            p.setMargins(ui.dp(4), 0, ui.dp(4), 0);
            dots.addView(d, p);
        }
        r.addView(dots);
    }

    // ---------- גיבוי ושחזור ----------

    /** שומר את כל ההגדרות בקובץ הקבוע. מחזיר את הקובץ, או null אם נכשל (ההודעה כבר הוצגה). */
    private File saveBackup(String title) {
        try {
            return Backup.save(this);
        } catch (Throwable t) {
            Files.log("גיבוי הגדרות נכשל: " + t);
            ui.message(title, "לא הצלחתי לכתוב לקובץ " + Backup.file(this).getAbsolutePath() + ".");
            return null;
        }
    }

    private void backupNow() {
        File f = saveBackup("גיבוי הגדרות");
        if (f == null) return;
        render();
        ui.message("גיבוי הגדרות", "ההגדרות נשמרו בקובץ:\n" + f.getAbsolutePath()
                + "\n\nכדי לשמור עותק מחוץ לטלפון - \"שליחת קובץ הגיבוי\". "
                + "לשחזור בטלפון אחר או אחרי התקנה מחדש: מעתיקים את הקובץ לתיקיית העוזר (או בוחרים אותו) ו\"שחזור הגדרות מקובץ\".");
    }

    /** שולח את הגיבוי (כמו שליחת היומן: הטקסט עצמו, וגם הקובץ עד אנדרואיד 6). */
    private void shareBackup() {
        File f = saveBackup("שליחת קובץ הגיבוי");
        if (f == null) return;
        render();
        String text;
        try {
            text = Files.readUtf8(f);
        } catch (Throwable t) {
            text = "";
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "גיבוי הגדרות - עוזר אישי " + versionName());
        send.putExtra(Intent.EXTRA_TEXT, text);
        // file:// מותר רק עד אנדרואיד 6
        if (Build.VERSION.SDK_INT < 24) send.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
        try {
            startActivity(Intent.createChooser(send, "שליחת קובץ הגיבוי"));
        } catch (Throwable t) {
            ui.message("שליחת קובץ הגיבוי", "אין אפליקציה לשיתוף. הקובץ נמצא ב-" + f.getAbsolutePath());
        }
    }

    /** שחזור: מהקובץ הקבוע בתיקיית העוזר, או מקובץ שבוחרים. */
    private void restoreMenu() {
        final File f = Backup.file(this);
        String[] items = {"מהקובץ " + Backup.FILE + " בתיקיית העוזר", "בחירת קובץ"};
        ui.choose("שחזור הגדרות", items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    if (!f.isFile()) {
                        ui.message("שחזור הגדרות", "לא מצאתי את הקובץ " + f.getAbsolutePath()
                                + ". אפשר להעתיק לשם קובץ גיבוי, או לבחור קובץ.");
                        return;
                    }
                    try {
                        confirmRestore(Files.readUtf8(f));
                    } catch (Throwable t) {
                        ui.message("שחזור הגדרות", "לא הצלחתי לקרוא את הקובץ.");
                    }
                    return;
                }
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                pick.setType("*/*"); // קובץ json מזוהה אחרת בכל מנהל קבצים
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                try {
                    startActivityForResult(Intent.createChooser(pick, "בחירת קובץ גיבוי"), REQ_BACKUP_FILE);
                } catch (Throwable t) {
                    ui.message("שחזור הגדרות", "אין במכשיר אפליקציה לבחירת קבצים. אפשר להעתיק את הקובץ ל-"
                            + f.getAbsolutePath() + " ולבחור \"מהקובץ בתיקיית העוזר\".");
                }
            }
        });
    }

    /** בודק את הקובץ, מציג תקציר ומבקש אישור לפני שמחליפים את ההגדרות. */
    private void confirmRestore(String text) {
        final Backup.Parsed p;
        try {
            p = Backup.parse(text);
        } catch (IllegalArgumentException e) {
            ui.message("שחזור הגדרות", Files.why(e));
            return;
        }
        if (p.values.isEmpty()) {
            ui.message("שחזור הגדרות", "אין בקובץ הגדרות שאפשר לשחזר.");
            return;
        }
        String body = Backup.summary(p) + "."
                + (p.skipped.isEmpty() ? "" : "\n" + p.skipped.size() + " רשומות לא מתאימות לגרסה הזו ולא ישוחזרו.")
                + "\n\nההגדרות הנוכחיות (כולל הפקודות, תיקוני השמיעה והכינויים) יוחלפו בהגדרות שבקובץ. לשחזר?";
        ui.confirm("שחזור הגדרות", body, "שחזר", "ביטול", new Runnable() {
            @Override public void run() { doRestore(p); }
        }, null);
    }

    private void doRestore(Backup.Parsed p) {
        int modeBefore = Prefs.mode(this);
        int n = Backup.restore(this, p);
        android.widget.Toast.makeText(this, "שוחזרו " + n + " הגדרות", android.widget.Toast.LENGTH_LONG).show();
        if (Prefs.mode(this) != modeBefore) {
            recreate(); // מצב בהיר/כהה נקבע רק ביצירת המסך
            return;
        }
        render();
        // הרשאות לתכונות שהגיבוי הפעיל (כמו כשמפעילים אותן כאן)
        List<String> perms = new ArrayList<>();
        if (Prefs.findCalls(this)) {
            perms.add(android.Manifest.permission.READ_PHONE_STATE);
            perms.add(android.Manifest.permission.READ_CALL_LOG);
        }
        if (Prefs.findSms(this)) perms.add(android.Manifest.permission.RECEIVE_SMS);
        if (Prefs.findSms(this) && Prefs.findLocation(this)) {
            perms.add(android.Manifest.permission.ACCESS_FINE_LOCATION);
            perms.add(android.Manifest.permission.SEND_SMS);
        }
        if (Prefs.shabbat(this) && Prefs.shabbatRemind(this) && Build.VERSION.SDK_INT >= 33) perms.add("android.permission.POST_NOTIFICATIONS");
        if (!perms.isEmpty()) ask(perms.toArray(new String[0]));
    }

    // ---------- פקודות שלי ----------

    /** שורה עם השמות של כל הפקודות; לחיצה - רשימת הפקודות. */
    private void commandsRow() {
        List<Commands.Cmd> all = Commands.load(this);
        StringBuilder sum = new StringBuilder();
        for (Commands.Cmd c : all) {
            if (sum.length() > 0) sum.append(" · ");
            sum.append(c.names.isEmpty() ? "(בלי שם)" : c.names.get(0));
        }
        row("פקודות שלי", all.isEmpty()
                ? "שם שתבחר לאפליקציה, לקיצור דרך, למסך, למאקרו או לבקשה. לחיצה להוספה"
                : sum.toString(), new Runnable() {
            @Override public void run() { manageCommands(); }
        });
    }

    private void manageCommands() {
        final List<Commands.Cmd> all = Commands.load(this);
        String[] items = new String[all.size() + 1];
        items[0] = "+ פקודה חדשה";
        for (int i = 0; i < all.size(); i++) {
            Commands.Cmd c = all.get(i);
            items[i + 1] = (c.names.isEmpty() ? "(בלי שם)" : android.text.TextUtils.join(" / ", c.names)) + "  ←  " + c.what();
        }
        ui.choose("פקודות שלי", items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) newCommand();
                else commandMenu(all.get(i - 1));
            }
        });
    }

    private void newCommand() {
        if (Commands.load(this).size() >= Commands.MAX_COMMANDS) {
            ui.message("פקודות שלי", "אפשר לשמור עד " + Commands.MAX_COMMANDS + " פקודות.");
            return;
        }
        String[] types = {
                "אפליקציה - פתיחה של אפליקציה",
                "קיצור דרך - פעולה שאפליקציה מציעה (חיוג מהיר, ניווט, מאקרו...)",
                "מסך באפליקציה - מסך מסוים, למשל הגדרות ה-WiFi",
                "מאקרו של מאקרו דרואיד - לפי השם שלו",
                "בקשה לעוזר - שם קצר לבקשה ארוכה"};
        ui.choose("מה הפקודה תפעיל?", types, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                switch (i) {
                    case 0: pickApp(false); break;
                    case 1: pickShortcut(); break;
                    case 2: pickApp(true); break;
                    case 3: askMacro(); break;
                    default: askRequest(); break;
                }
            }
        });
    }

    /** בחירת אפליקציה (טעינת הרשימה ברקע - ב-Qin זה לוקח רגע). screens = אחר כך בוחרים מסך בתוכה. */
    private void pickApp(final boolean screens) {
        android.widget.Toast.makeText(this, "טוען את רשימת האפליקציות...", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<Phone.App> apps = new ArrayList<>();
                try {
                    for (Phone.App a : Phone.apps(SettingsActivity.this)) if (!a.pkg.equals(getPackageName())) apps.add(a);
                } catch (Throwable ignored) {
                }
                final java.text.Collator col = java.text.Collator.getInstance(new java.util.Locale("he"));
                Collections.sort(apps, new Comparator<Phone.App>() {
                    @Override public int compare(Phone.App a, Phone.App b) { return col.compare(a.label, b.label); }
                });
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        String[] labels = new String[apps.size()];
                        for (int i = 0; i < apps.size(); i++) labels[i] = apps.get(i).label;
                        ui.pick(screens ? "מסך של איזו אפליקציה?" : "איזו אפליקציה?", labels, new Ui.OnChoose() {
                            @Override public void onChoose(int i) {
                                Phone.App a = apps.get(i);
                                if (screens) {
                                    pickScreen(a);
                                    return;
                                }
                                Commands.Cmd c = new Commands.Cmd();
                                c.type = Commands.APP;
                                c.target = a.pkg + "/" + a.cls;
                                c.label = a.label;
                                askName(c);
                            }
                        });
                    }
                });
            }
        }, "apps").start();
    }

    /** המסכים שאפשר לפתוח מבחוץ באפליקציה (exported, בלי הרשאה מיוחדת). */
    private void pickScreen(final Phone.App app) {
        android.widget.Toast.makeText(this, "טוען את המסכים של " + app.label + "...", android.widget.Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final List<String[]> screens = new ArrayList<>(); // {תווית להצגה, מחלקה, תווית לפקודה}
                String error = null;
                try {
                    android.content.pm.PackageManager pm = getPackageManager();
                    android.content.pm.PackageInfo pi = pm.getPackageInfo(app.pkg, android.content.pm.PackageManager.GET_ACTIVITIES);
                    if (pi.activities != null) {
                        for (android.content.pm.ActivityInfo ai : pi.activities) {
                            if (!ai.exported || !ai.enabled) continue;
                            if (ai.permission != null && checkCallingOrSelfPermission(ai.permission)
                                    != android.content.pm.PackageManager.PERMISSION_GRANTED) continue;
                            String shortName = ai.name.substring(ai.name.lastIndexOf('.') + 1).replace('$', ' ');
                            CharSequence l = ai.loadLabel(pm);
                            String label = l == null ? "" : l.toString().trim();
                            String shown = label.length() == 0 || label.equals(app.label) ? shortName : label + " · " + shortName;
                            String cmdLabel = label.length() == 0 || label.equals(app.label) ? app.label + " · " + shortName : label;
                            screens.add(new String[]{shown, ai.name, cmdLabel});
                        }
                    }
                } catch (Throwable t) {
                    error = "לא הצלחתי לקרוא את המסכים של " + app.label + ".";
                }
                Collections.sort(screens, new Comparator<String[]>() {
                    @Override public int compare(String[] a, String[] b) { return a[0].compareToIgnoreCase(b[0]); }
                });
                final String err = error;
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        if (err != null || screens.isEmpty()) {
                            ui.message("מסך באפליקציה", err != null ? err : "באפליקציה הזו אין מסכים שאפשר לפתוח מבחוץ.");
                            return;
                        }
                        String[] labels = new String[screens.size()];
                        for (int i = 0; i < screens.size(); i++) labels[i] = screens.get(i)[0];
                        ui.pick("איזה מסך? (" + app.label + ")", labels, new Ui.OnChoose() {
                            @Override public void onChoose(int i) {
                                Commands.Cmd c = new Commands.Cmd();
                                c.type = Commands.ACTIVITY;
                                c.target = app.pkg + "/" + screens.get(i)[1];
                                c.label = Commands.clean(screens.get(i)[2]);
                                askName(c);
                            }
                        });
                    }
                });
            }
        }, "screens").start();
    }

    /** אפליקציות שמציעות קיצורי דרך (ACTION_CREATE_SHORTCUT); הקיצור עצמו חוזר ב-onActivityResult. */
    private void pickShortcut() {
        final android.content.pm.PackageManager pm = getPackageManager();
        final List<android.content.pm.ResolveInfo> l = new ArrayList<>();
        try {
            l.addAll(pm.queryIntentActivities(new Intent(Intent.ACTION_CREATE_SHORTCUT), 0));
        } catch (Throwable ignored) {
        }
        if (l.isEmpty()) {
            ui.message("קיצור דרך", "אין במכשיר אפליקציות שמציעות קיצורי דרך.");
            return;
        }
        final String[] labels = new String[l.size()];
        for (int i = 0; i < l.size(); i++) {
            android.content.pm.ResolveInfo r = l.get(i);
            String label = String.valueOf(r.loadLabel(pm));
            String app = label;
            try {
                app = String.valueOf(pm.getApplicationLabel(pm.getApplicationInfo(r.activityInfo.packageName, 0)));
            } catch (Throwable ignored) {
            }
            labels[i] = app.equals(label) ? label : label + " (" + app + ")";
        }
        ui.pick("קיצור דרך של איזו אפליקציה?", labels, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                android.content.pm.ActivityInfo ai = l.get(i).activityInfo;
                try {
                    startActivityForResult(new Intent(Intent.ACTION_CREATE_SHORTCUT).setClassName(ai.packageName, ai.name), REQ_SHORTCUT);
                } catch (Throwable t) {
                    ui.message("קיצור דרך", "לא ניתן לפתוח את " + labels[i] + ".");
                }
            }
        });
    }

    /** קיצור דרך שאפליקציה החזירה (נקרא מ-onActivityResult). */
    @SuppressWarnings("deprecation")
    private void onShortcut(int res, Intent data) {
        if (res != RESULT_OK || data == null) return;
        Commands.Cmd c = new Commands.Cmd();
        c.type = Commands.SHORTCUT;
        try {
            Intent si = Commands.clean(this, (Intent) data.getParcelableExtra(Intent.EXTRA_SHORTCUT_INTENT));
            if (si != null) c.target = si.toUri(Intent.URI_INTENT_SCHEME);
            String name = data.getStringExtra(Intent.EXTRA_SHORTCUT_NAME);
            c.label = name != null && name.trim().length() > 0 ? Commands.clean(name) : "קיצור דרך";
        } catch (Throwable t) {
            c.target = "";
        }
        if (c.target.length() == 0) {
            ui.message("קיצור דרך", "האפליקציה לא החזירה קיצור דרך שאפשר להשתמש בו. "
                    + "באנדרואיד חדש יש אפליקציות שיוצרות קיצור רק על מסך הבית.");
            return;
        }
        askName(c);
    }

    private void askMacro() {
        final Runnable go = new Runnable() {
            @Override public void run() {
                ui.input("שם המאקרו (כמו שיוגדר בטריגר במאקרו דרואיד, למשל: אור)", "", new Ui.OnText() {
                    @Override public void onText(String s) {
                        if (s.length() == 0) return;
                        final Commands.Cmd c = new Commands.Cmd();
                        c.type = Commands.MACRO;
                        c.target = c.label = Commands.clean(s);
                        // קודם ההוראות למאקרו דרואיד, ואחרי הסגירה - השם של הפקודה
                        macroHelp(c.target, new Runnable() {
                            @Override public void run() { askName(c); }
                        });
                    }
                });
            }
        };
        if (MacroDroid.installed(this)) {
            go.run();
        } else {
            ui.confirm("מאקרו דרואיד", "מאקרו דרואיד (MacroDroid) לא מותקן בטלפון. אפשר להגדיר את הפקודה כבר עכשיו, והיא תעבוד אחרי ההתקנה.",
                    "להמשיך", "ביטול", go, null);
        }
    }

    private void askRequest() {
        ui.input("הבקשה לעוזר (למשל: מה הדף היומי)", "", new Ui.OnText() {
            @Override public void onText(String s) {
                if (s.length() == 0) return;
                Commands.Cmd c = new Commands.Cmd();
                c.type = Commands.REQUEST;
                c.target = c.label = Commands.clean(s);
                askName(c);
            }
        });
    }

    /** השם של פקודה חדשה: הקלדה, או "אמור את השם" - חזרה לשיחה, והמשפט הבא שנאמר הוא השם. */
    private void askName(final Commands.Cmd c) {
        ui.input("איזה שם יפעיל את " + c.what() + "?", "", new Ui.OnText() {
            @Override public void onText(String s) {
                if (s.length() == 0) return;
                String err = Commands.nameProblem(Commands.load(SettingsActivity.this), null, s);
                if (err == null && c.type == Commands.REQUEST && Commands.key(c.target).equals(Commands.key(s))) {
                    err = "השם זהה לבקשה עצמה.";
                }
                if (err != null) {
                    ui.confirm("השם לא נשמר", err, "שם אחר", "ביטול", new Runnable() {
                        @Override public void run() { askName(c); }
                    }, null);
                    return;
                }
                c.names.add(Commands.clean(s));
                if (Commands.add(SettingsActivity.this, c) == null) {
                    ui.message("פקודות שלי", "אפשר לשמור עד " + Commands.MAX_COMMANDS + " פקודות.");
                    return;
                }
                render();
                ui.message("הפקודה נשמרה", "מעכשיו אפשר לומר \"" + c.names.get(0) + "\" - " + c.action() + ".\n\n"
                        + "כדאי לנסות גם בקול: אם העוזר שומע את השם קצת אחרת, אפשר להוסיף לפקודה שם נוסף באמירה.");
            }
        }, "אמור את השם", new Runnable() {
            @Override public void run() {
                if (Commands.add(SettingsActivity.this, c) == null) {
                    ui.message("פקודות שלי", "אפשר לשמור עד " + Commands.MAX_COMMANDS + " פקודות.");
                    return;
                }
                Core.get(SettingsActivity.this).askOnReturn("תן שם לפקודה החדשה", true);
                finish();
            }
        });
    }

    private void commandMenu(final Commands.Cmd c) {
        final List<String> items = new ArrayList<>();
        final List<Runnable> acts = new ArrayList<>();
        if (!c.names.isEmpty()) {
            items.add("נסה עכשיו");
            acts.add(new Runnable() {
                @Override public void run() {
                    Core.get(SettingsActivity.this).askOnReturn(c.names.get(0), false);
                    finish();
                }
            });
        }
        items.add("הוסף שם (הקלדה)");
        acts.add(new Runnable() {
            @Override public void run() { addNameTyped(c); }
        });
        items.add("הוסף שם (אמירה - כמו שהעוזר שומע)");
        acts.add(new Runnable() {
            @Override public void run() {
                Core.get(SettingsActivity.this).askOnReturn(Commands.nameRequest(Commands.load(SettingsActivity.this), c), true);
                finish();
            }
        });
        for (final String n : c.names) {
            items.add("מחק את השם \"" + n + "\"");
            acts.add(new Runnable() {
                @Override public void run() {
                    c.names.remove(n);
                    Commands.put(SettingsActivity.this, c);
                    render();
                    commandMenu(c);
                }
            });
        }
        if (c.type == Commands.MACRO || c.type == Commands.REQUEST) {
            items.add("מילים שנאמרות אחרי השם נשלחות " + (c.type == Commands.MACRO ? "למאקרו (text)" : "עם הבקשה")
                    + ": " + (c.rest() ? "כן" : "לא"));
            acts.add(new Runnable() {
                @Override public void run() { toggle(c, Commands.REST); }
            });
        }
        if (c.type == Commands.MACRO) {
            items.add("המאקרו עונה (מחכים לתשובה): " + (c.reply() ? "כן" : "לא"));
            acts.add(new Runnable() {
                @Override public void run() { toggle(c, Commands.REPLY); }
            });
            items.add("הוראות חיבור במאקרו דרואיד");
            acts.add(new Runnable() {
                @Override public void run() { macroHelp(c.target, null); }
            });
        }
        items.add("מחק את הפקודה");
        acts.add(new Runnable() {
            @Override public void run() {
                ui.confirm("מחיקת פקודה", "למחוק את הפקודה \"" + c.name() + "\" (" + c.what() + ")?", "מחק", "ביטול", new Runnable() {
                    @Override public void run() {
                        Commands.remove(SettingsActivity.this, c.id);
                        render();
                    }
                }, null);
            }
        });
        ui.choose(c.name() + " - " + c.what(), items.toArray(new String[0]), -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) { acts.get(i).run(); }
        });
    }

    private void toggle(Commands.Cmd c, int flag) {
        c.flags ^= flag;
        Commands.put(this, c);
        render();
        commandMenu(c);
    }

    private void addNameTyped(final Commands.Cmd c) {
        if (c.names.size() >= Commands.MAX_NAMES) {
            ui.message("פקודות שלי", "לפקודה הזו כבר יש " + Commands.MAX_NAMES + " שמות. אפשר למחוק שם ואז להוסיף.");
            return;
        }
        ui.input("שם נוסף עבור " + c.what(), "", new Ui.OnText() {
            @Override public void onText(String s) {
                if (s.length() == 0) return;
                String err = Commands.nameProblem(Commands.load(SettingsActivity.this), c, s);
                if (err != null) {
                    ui.message("השם לא נשמר", err);
                    return;
                }
                if (Commands.addName(SettingsActivity.this, c.id, s) != null) c.names.add(Commands.clean(s));
                render();
            }
        });
    }

    /** הוראות להגדרת מאקרו במאקרו דרואיד, עם כפתורי העתקה. after - אחרי סגירת החלון (או null). */
    private void macroHelp(String macro, final Runnable after) {
        LinearLayout inner = ui.column();
        if (!MacroDroid.installed(this)) macroDroidDownload(inner);
        helpText(inner, (MacroDroid.installed(this) ? "" : "אחרי ההתקנה:\n\n")
                + "1. במאקרו דרואיד יוצרים מאקרו חדש עם הטריגר \"Intent Received\" (התקבל Intent), וממלאים:");
        copyRow(inner, "Action (פעולה)", MacroDroid.ACTION);
        copyRow(inner, "Extra (פרמטר) - שם", MacroDroid.EXTRA_NAME);
        copyRow(inner, "Extra (פרמטר) - ערך: שם המאקרו", macro != null ? macro : "אור");
        helpText(inner, "ואז מוסיפים את הפעולות שהמאקרו יעשה, ושומרים.\n\n"
                + "2. מילים נוספות (לא חובה): אם בפקודה סימנת שהמילים שאחרי השם נשלחות למאקרו, הן מגיעות בפרמטר "
                + MacroDroid.EXTRA_TEXT + ". בטריגר מוסיפים עוד Extra בשם הזה, כותבים בערך * (כל ערך) ובוחרים משתנה "
                + "שישמור אותו - ואז אפשר להשתמש בו בפעולות.\n\n"
                + "3. תשובה בקול (לא חובה): בטריגר מוסיפים גם Extra בשם " + MacroDroid.EXTRA_REPLY_ID
                + ", עם הערך * ומשתנה שישמור אותו. בסוף המאקרו מוסיפים פעולה \"Send Intent\" (שלח Intent) מסוג Broadcast, וממלאים:");
        copyRow(inner, "Action (פעולה)", MacroDroid.ACTION_REPLY);
        copyRow(inner, "Package (חבילה)", getPackageName());
        copyRow(inner, "Extra 1 - שם (הערך: המשתנה ששמרת, מתוך טקסט הקסם)", MacroDroid.EXTRA_REPLY_ID);
        copyRow(inner, "Extra 2 - שם (הערך: מה שהעוזר יגיד, למשל \"האור דלוק\")", MacroDroid.EXTRA_TEXT);
        helpText(inner, "בפקודה כאן מסמנים \"המאקרו עונה\" - ואז, אם התשובה לא מגיעה תוך כמה שניות, העוזר אומר זאת. "
                + "קוד התשובה בתוקף דקה אחת ולשימוש אחד, כך שרק המאקרו שהופעל יכול לענות.\n\n"
                + "אפשר גם לומר לעוזר \"הפעל מאקרו אור\" - בלי להגדיר פקודה.");
        android.app.Dialog d = ui.sheet("חיבור למאקרו דרואיד", inner);
        if (after != null) {
            d.setOnDismissListener(new android.content.DialogInterface.OnDismissListener() {
                @Override public void onDismiss(android.content.DialogInterface di) { after.run(); }
            });
        }
    }

    /** מאיפה להתקין את מאקרו דרואיד. בחנות הוא דורש אנדרואיד 7, ולכן לטלפון ישן - הגרסה האחרונה שמתאימה לו. */
    private void macroDroidDownload(LinearLayout inner) {
        boolean old = Build.VERSION.SDK_INT < 24, six = Build.VERSION.SDK_INT == 23;
        helpText(inner, old ? "מאקרו דרואיד (MacroDroid) לא מותקן. לאנדרואיד של הטלפון הזה מתאימה גרסה ישנה, "
                + (six ? MacroDroid.VERSION_6 : MacroDroid.OLD_VERSION) + ", באתר APKMirror. באתר לוחצים על Download APK."
                + (six ? " יש שם כמה קבצים. לרוב הטלפונים מתאים armeabi-v7a." : "") : "מאקרו דרואיד (MacroDroid) לא מותקן.");
        final String url = six ? MacroDroid.URL_6 : old ? MacroDroid.OLD_URL : MacroDroid.STORE_URL;
        TextView open = ui.filled("פתיחת דף ההורדה");
        open.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                } catch (Throwable t) {
                    ui.message("מאקרו דרואיד", "אין בטלפון דפדפן שיפתח את הדף. אפשר להעתיק את הכתובת ולפתוח במחשב.");
                }
            }
        });
        LinearLayout r = ui.column();
        r.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8));
        r.addView(open, Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        inner.addView(r);
        copyRow(inner, "או להעתיק את הכתובת", url);
    }

    private void helpText(LinearLayout parent, String s) {
        TextView t = ui.text(s, 15, ui.onSurfaceVariant, false);
        t.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(8));
        parent.addView(t);
    }

    /** שורה: כיתוב, הערך עצמו, וכפתור "העתק". */
    private void copyRow(LinearLayout parent, String caption, final String value) {
        // הכיתוב, הערך וכפתור ההעתקה זה מתחת לזה: בשורה אחת הערך הארוך עלה על הכפתור במסך צר (צילום 20)
        LinearLayout r = ui.column();
        r.setPadding(ui.dp(16), ui.dp(2), ui.dp(16), ui.dp(8));
        r.addView(ui.text(caption, 13, ui.onSurfaceVariant, false));
        TextView v = ui.text(value, 16, ui.onSurface, true);
        v.setSingleLine(false);
        if (Build.VERSION.SDK_INT >= 17) v.setTextDirection(View.TEXT_DIRECTION_LTR);
        r.addView(v, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView copy = ui.chip("העתק");
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View view) {
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("עוזר אישי", value));
                android.widget.Toast.makeText(SettingsActivity.this, "הועתק: " + value, android.widget.Toast.LENGTH_SHORT).show();
            }
        });
        LinearLayout.LayoutParams cp = Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.topMargin = ui.dp(4);
        r.addView(copy, cp);
        parent.addView(r, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    /** כינויים לאנשי קשר: "אמא" -> "רחל כהן". לחיצה: הוספה, או מחיקה של כינוי קיים. */
    private void nicknamesRow() {
        final java.util.LinkedHashMap<String, String> m = Prefs.nicknames(this);
        StringBuilder sum = new StringBuilder();
        for (java.util.Map.Entry<String, String> e : m.entrySet()) {
            if (sum.length() > 0) sum.append(" · ");
            sum.append(e.getKey()).append(" = ").append(e.getValue());
        }
        row("כינויים", m.isEmpty() ? "למשל \"אמא\" = רחל כהן. לחיצה להוספה" : sum.toString(), new Runnable() {
            @Override public void run() {
                final java.util.List<String> keys = new java.util.ArrayList<>(m.keySet());
                String[] items = new String[keys.size() + 1];
                items[0] = "+ כינוי חדש";
                for (int i = 0; i < keys.size(); i++) items[i + 1] = keys.get(i) + " = " + m.get(keys.get(i)) + "  (לחיצה = מחיקה)";
                ui.choose("כינויים", items, -1, new Ui.OnChoose() {
                    @Override public void onChoose(int i) {
                        if (i == 0) addNickname();
                        else {
                            Prefs.setNickname(SettingsActivity.this, keys.get(i - 1), null);
                            render();
                        }
                    }
                });
            }
        });
    }

    private void addNickname() {
        ui.input("הכינוי (למשל: אמא)", "", new Ui.OnText() {
            @Override public void onText(final String nick) {
                if (nick.length() == 0) return;
                contactName("למי הכינוי \"" + nick + "\"?", new Ui.OnText() {
                    @Override public void onText(String name) {
                        if (name.length() == 0) return;
                        Prefs.setNickname(SettingsActivity.this, nick, name);
                        render();
                    }
                });
            }
        });
    }

    // ---------- בחירת איש קשר מרשימת אנשי הקשר (במקום להקליד שם ארוך / באנגלית) ----------

    private static final int PICK_CONTACT = 7;
    private Ui.OnText picked;

    /** בחירה: מאנשי הקשר של הטלפון, או הקלדת שם. */
    private void contactName(final String title, final Ui.OnText cb) {
        final Intent pick = new Intent(Intent.ACTION_PICK, android.provider.ContactsContract.Contacts.CONTENT_URI);
        if (pick.resolveActivity(getPackageManager()) == null) {
            ui.input("השם של איש הקשר בטלפון", "", cb);
            return;
        }
        ui.choose(title, new String[]{"בחירה מאנשי הקשר", "הקלדת שם"}, 0, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 1) {
                    ui.input("השם של איש הקשר בטלפון", "", cb);
                    return;
                }
                picked = cb;
                try {
                    startActivityForResult(pick, PICK_CONTACT);
                } catch (Throwable t) {
                    picked = null;
                    ui.input("השם של איש הקשר בטלפון", "", cb);
                }
            }
        });
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req == REQ_SHORTCUT) {
            onShortcut(res, data);
            return;
        }
        if (req == REQ_HEARING_FILE) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            String text;
            java.io.InputStream in = null;
            try {
                in = getContentResolver().openInputStream(data.getData());
                if (in == null) throw new java.io.IOException("אין גישה לקובץ");
                text = Files.readUtf8(in);
            } catch (Throwable t) {
                Files.log("ייבוא תיקוני שמיעה נכשל: " + t);
                ui.message("ייבוא תיקוני שמיעה", "לא הצלחתי לקרוא את הקובץ.");
                return;
            } finally {
                try {
                    if (in != null) in.close();
                } catch (Throwable ignored) {
                }
            }
            hearing.importHearingText(text);
            return;
        }
        if (req == REQ_BACKUP_FILE) {
            if (res != RESULT_OK || data == null || data.getData() == null) return;
            String text;
            java.io.InputStream in = null;
            try {
                in = getContentResolver().openInputStream(data.getData());
                if (in == null) throw new java.io.IOException("אין גישה לקובץ");
                text = Files.readUtf8(in);
            } catch (Throwable t) {
                Files.log("שחזור הגדרות: קריאת הקובץ נכשלה: " + t);
                ui.message("שחזור הגדרות", "לא הצלחתי לקרוא את הקובץ.");
                return;
            } finally {
                try {
                    if (in != null) in.close();
                } catch (Throwable ignored) {
                }
            }
            confirmRestore(text);
            return;
        }
        if (req != PICK_CONTACT) return;
        Ui.OnText cb = picked;
        picked = null;
        if (cb == null || res != RESULT_OK || data == null || data.getData() == null) return;
        String name = null;
        android.database.Cursor c = null;
        try {
            c = getContentResolver().query(data.getData(),
                    new String[]{android.provider.ContactsContract.Contacts.DISPLAY_NAME}, null, null, null);
            if (c != null && c.moveToFirst()) name = c.getString(0);
        } catch (Throwable t) {
            Files.log("בחירת איש קשר: " + t);
        } finally {
            if (c != null) c.close();
        }
        if (name == null || name.trim().length() == 0) {
            ui.message("איש קשר", "לא הצלחתי לקרוא את השם של איש הקשר שנבחר. אפשר להקליד אותו.");
            return;
        }
        cb.onText(name.trim());
    }

    private interface Toggle {
        void set(boolean v);
    }

    private void toggleRow(String title, final boolean value, final Toggle t) {
        LinearLayout r = ui.row();
        r.setFocusable(true);
        r.setClickable(true);
        r.setBackgroundDrawable(ui.ghost(16));
        r.setPadding(ui.dp(20), ui.dp(12), ui.dp(20), ui.dp(12));
        r.setMinimumHeight(ui.dp(56));
        r.addView(ui.text(title.replaceFirst(" \\((?=[^()]*\\)$)", "\n("), 17, ui.onSurface, false), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        r.addView(switchView(value));
        r.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                t.set(!value);
                render();
            }
        });
        list.addView(r, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 8, 0, 8, 0));
        if (firstRow == null) firstRow = r;
    }

    /** מתג בסגנון M3, מצויר (לא Switch של המערכת, שב-4.4 נראה אחרת לגמרי). */
    private View switchView(boolean on) {
        LinearLayout track = ui.row();
        // דלוק = הכפתור בצד שמאל (כמו מתגי המערכת בעברית), כבוי = בצד ימין
        track.setGravity(on ? Gravity.END : Gravity.START);
        android.graphics.drawable.GradientDrawable bg = ui.shape(on ? ui.primary : ui.surfaceHigh, 16);
        if (!on) bg.setStroke(ui.dp(2), ui.outline);
        track.setBackgroundDrawable(bg);
        track.setPadding(ui.dp(4), ui.dp(4), ui.dp(4), ui.dp(4));
        View knob = new View(this);
        android.graphics.drawable.GradientDrawable k = new android.graphics.drawable.GradientDrawable();
        k.setShape(android.graphics.drawable.GradientDrawable.OVAL);
        k.setColor(on ? ui.onPrimary : ui.outline);
        knob.setBackgroundDrawable(k);
        int s = ui.dp(on ? 24 : 18);
        LinearLayout.LayoutParams kp = new LinearLayout.LayoutParams(s, s);
        if (!on) kp.setMargins(ui.dp(3), ui.dp(3), ui.dp(3), ui.dp(3));
        track.addView(knob, kp);
        track.setLayoutParams(new LinearLayout.LayoutParams(ui.dp(56), ui.dp(32)));
        return track;
    }

    // ---------- פעולות ----------

    private void openTtsSettings() {
        try {
            Intent i = new Intent("com.android.settings.TTS_SETTINGS");
            i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            ui.message("קול ההקראה", "לא ניתן לפתוח את הגדרות ההקראה במכשיר הזה. אפשר למצוא אותן בהגדרות > שפה וקלט > פלט טקסט לדיבור.");
        }
    }

    /** שעה של מצב הלילה - הקלדה חופשית (למשל 22:45). */
    private void timeRow(final String title, final boolean from) {
        int cur = from ? Prefs.nightFrom(this) : Prefs.nightTo(this);
        row(title, Prefs.hm(cur), new Runnable() {
            @Override public void run() {
                int now = from ? Prefs.nightFrom(SettingsActivity.this) : Prefs.nightTo(SettingsActivity.this);
                ui.input(from ? "מאיזו שעה (למשל 22:45)" : "עד איזו שעה (למשל 06:30)", Prefs.hm(now), new Ui.OnText() {
                    @Override public void onText(String s) {
                        int m = Prefs.parseTime(s);
                        if (m < 0) {
                            ui.message("שעה לא תקינה", "אפשר לכתוב למשל 22:45, 7:00 או 2330.");
                            return;
                        }
                        if (from) Prefs.setNightFrom(SettingsActivity.this, m);
                        else Prefs.setNightTo(SettingsActivity.this, m);
                        Guard.applyNight(SettingsActivity.this);
                        render();
                    }
                });
            }
        });
    }

    /** מבקש הרשאות שעוד לא ניתנו (אנדרואיד 6+). */
    private void ask(String... perms) {
        if (Build.VERSION.SDK_INT < 23) return;
        java.util.ArrayList<String> want = new java.util.ArrayList<>();
        for (String p : perms) if (checkSelfPermission(p) != android.content.pm.PackageManager.PERMISSION_GRANTED) want.add(p);
        if (!want.isEmpty()) requestPermissions(want.toArray(new String[0]), 5);
    }

    private void shareLog() {
        shareLog(this, ui);
    }

    /** נפתח מסך השיתוף של היומן, ועוד לא נשאל אם לאפס אותו. */
    static boolean logShared;
    private static long logSharedAt;
    private static final long LOG_ASK_AFTER_MS = 30000;

    /** בחזרה מהשיתוף: לאפס את היומן רק אם השליחה הצליחה. */
    static void askLogReset(final Activity a, final Ui ui) {
        if (!logShared) return;
        // לא בחזרה הראשונה אחרי השיתוף: בבלוטות' המסך חוזר לעוזר כשהבלוטות' נדלק, ואז השאלה
        // "נשלח בהצלחה?" קפצה באמצע השליחה (18.12.2026). שואלים רק אחרי שעברה חצי דקה מהשיתוף.
        if (android.os.SystemClock.uptimeMillis() - logSharedAt < LOG_ASK_AFTER_MS) return;
        // לא מיד בחזרה: בשליחה בבלוטות' המסך חוזר לרגע (הפעלת הבלוטות'), ואז נפתחת בחירת המכשיר.
        // שואלים רק אם אחרי 2.5 שניות העוזר עדיין מוצג ובפוקוס; אחרת - בחזרה הבאה (18.12.2026)
        a.getWindow().getDecorView().postDelayed(new Runnable() {
            @Override public void run() {
                if (!logShared || a.isFinishing() || !a.hasWindowFocus()) return;
                logShared = false;
                confirmLogReset(ui);
            }
        }, 2500);
    }

    private static void confirmLogReset(Ui ui) {
        ui.confirm("שליחת היומן", "היומן נשלח בהצלחה?\nאם כן - מתחילים יומן חדש, כדי שבשליחה הבאה יהיה רק מה שקרה מעכשיו. "
                        + "אם השליחה נכשלה - היומן נשאר, ואפשר לשלוח שוב.",
                "כן, נשלח", "לא, להשאיר", new Runnable() {
                    @Override public void run() { Files.resetLog(); }
                }, null);
    }

    /** שליחת log.txt דרך תפריט השיתוף (גם מכרטיס "האפליקציה נסגרה בגלל שגיאה" במסך הראשי). */
    static void shareLog(Activity a, Ui ui) {
        File f = Files.logFile();
        String text = "";
        try {
            if (f != null && f.isFile()) {
                text = Files.readUtf8(f);
                if (text.length() > 60000) text = text.substring(text.length() - 60000);
            }
        } catch (Throwable ignored) {
        }
        text = DiagText.hide(Diag.recentText(a, 20000) + text, Diag.own(a)); // efrul-port: diag (הבקשות האחרונות לפני היומן)
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "יומן עוזר אישי " + versionName(a));
        send.putExtra(Intent.EXTRA_TEXT, "עוזר אישי " + versionBuild(a) + "\n" + Build.MANUFACTURER + " " + Build.MODEL
                + ", אנדרואיד " + Build.VERSION.RELEASE + "\n\n" + text);
        // file:// מותר רק עד אנדרואיד 6. מצרפים עותק - היומן עצמו מתאפס אחרי שהשליחה מאושרת
        if (Build.VERSION.SDK_INT < 24 && f != null && f.isFile()) {
            try {
                File copy = new File(f.getParentFile(), "log-sent.txt");
                Diag.writeExport(a, copy, f); // efrul-port: diag (מכשיר, הגדרות, פירוט הבקשות, קריסות, היומן)
                send.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(copy));
            } catch (Throwable ignored) {
            }
        }
        try {
            a.startActivity(Intent.createChooser(send, "שליחת יומן"));
            // היומן מתאפס רק אחרי שהמשתמש מאשר שהשליחה הצליחה (askLogReset, בחזרה למסך): אנדרואיד לא מדווח
            // אם השיתוף נכשל, ושליחה בבלוטות' שנכשלה מחקה את היומן (17.12.2026)
            logShared = true;
            logSharedAt = android.os.SystemClock.uptimeMillis();
        } catch (Throwable t) {
            ui.message("שליחת יומן", "אין אפליקציה לשיתוף. הקובץ נמצא ב-" + (f != null ? f.getAbsolutePath() : "?"));
        }
    }

    private String versionName() {
        return versionName(this);
    }

    /** "v1.5", 38 -> "v1.5 (38)", עם סימני כיוון. */
    /** מה שמוצג: "v1.7", בלי מספר הבנייה (31.12.2026: "לא אמור להיות רשום מה שבתוך הסוגריים, רק מספר הגרסה"). */
    static String versionText(String name) {
        return name != null && name.startsWith("v") ? name : "v" + name;
    }

    /** ליומן התקלות: "v1.7 (146)", כדי לדעת מאיזו טיוטה הוא. */
    static String versionText(String name, int code) {
        String v = name != null && name.startsWith("v") ? name : "v" + name;
        // סימני כיוון (LRM) משני הצדדים: בלעדיהם הסוגריים קופצים לצד השני בתוך משפט בעברית
        return code > 1 ? "\u200E" + v + " (" + code + ")\u200E" : v;
    }

    static String versionName(android.content.Context c) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return "גרסה " + versionText(pi.versionName);
        } catch (Exception e) {
            return "";
        }
    }

    /** הגרסה עם מספר הבנייה בגיטהאב, שהוא גם מספר הטיוטה. רק ליומן התקלות. */
    static String versionBuild(android.content.Context c) {
        try {
            android.content.pm.PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return "גרסה " + versionText(pi.versionName, pi.versionCode);
        } catch (Exception e) {
            return "";
        }
    }

    private String keysHelp() {
        return "✱ או לחצן האוזנייה - התחלת דיבור, ולחיצה נוספת - עצירה.\n"
                + "#, או מקש התפריט אם יש כזה - ההגדרות.\n"
                + "במסך ההגדרות: 1 עד 9 - פתיחת נושא, ✱ - חיפוש, # - חזרה.\n"
                + "# אחרי בקשה בדיבור, כשהשדה ריק - תיקון מה שנשמע, בהקלדה.\n"
                + "אישור (OK) - שליחת מה שהוקלד, או לחיצה על הכפתור המסומן.\n"
                + "חיוג (המקש הירוק) - אישור חיוג שהעוזר הציע.\n"
                + "חזור - עצירת הקשבה, או יציאה.\n"
                + "כל מקש בזמן הקראה - עוצר את ההקראה.\n"
                + "חיצים - מעבר בין הכפתורים. הכפתור המסומן מוקף במסגרת.";
    }

    /**
     * קיצור מכל מקום דורש שירות נגישות. בחלק מהמכשירים (למשל Qin) אין מסך נגישות בהגדרות.
     * כל הדרכים להפעלה - כפתור לכל אחת, והתוצאה נאמרת אחרי הלחיצה (22.12.2026; קודם היו כאן פקודות adb כטקסט).
     */
    private void shortcutHelp() {
        final Intent acc = new Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS);
        LinearLayout inner = ui.column();
        TextView t = ui.text(Keys.running() ? "הקיצור פעיל. אפשר גם לבחור דרך אחרת:"
                : "כדי שלחיצה ארוכה תעבוד מכל מקום בטלפון, צריך להפעיל אותה פעם אחת. בחר דרך:", 15, ui.onSurfaceVariant, false);
        t.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(4));
        inner.addView(t);
        boolean su = Link.hasSu();
        final android.app.Dialog[] d = {null};
        if (su) {
            way(inner, "הפעלה עם root", "מפעיל את שירות הנגישות של העוזר. בפעם הראשונה הטלפון שואל אם לאשר root.", new Runnable() {
                @Override public void run() { d[0].dismiss(); rootService(); }
            });
            String key = Prefs.rootKey(this);
            way(inner, "root בלי נגישות", "לומדים מקש: לוחצים עליו פעמיים תוך 10 שניות. עדיף מקש ספרה; חצים, אישור, חזור ומקשי שיחה לא נלמדים."
                    + (key.length() > 0 ? " המקש עכשיו: " + RootKeys.label(key) + "." : ""), new Runnable() {
                @Override public void run() { learnRootKey(); }
            });
        }
        if (acc.resolveActivity(getPackageManager()) != null) {
            way(inner, "הגדרות הנגישות", "ברשימה שתיפתח בוחרים \"עוזר אישי\" ומפעילים.", new Runnable() {
                @Override public void run() {
                    try {
                        startActivity(acc);
                    } catch (Throwable e) {
                        ui.message("קיצור מקש", "לא ניתן לפתוח את הגדרות הנגישות במכשיר הזה.");
                    }
                }
            });
        }
        way(inner, "מחשב (ADB)", "שתי פקודות שמריצים במחשב כשהטלפון מחובר בכבל.", new Runnable() {
            @Override public void run() { adbHelp(); }
        });
        if (!Prefs.background(this)) {
            way(inner, "סמל בשורת ההתראות", "בלי root ובלי מחשב: לחיצה על הסמל פותחת הקשבה.", new Runnable() {
                @Override public void run() {
                    d[0].dismiss();
                    Prefs.setBackground(SettingsActivity.this, true);
                    Background.apply(SettingsActivity.this);
                    render();
                    ui.message("סמל בשורת ההתראות", "הסמל הופעל. לחיצה עליו בשורת ההתראות פותחת הקשבה מכל מקום.");
                }
            });
        }
        TextView tail = ui.text((su ? "" : "לא נמצא root בטלפון הזה. ") + "בתוך העוזר עצמו לא צריך את זה: ✱ תמיד מתחיל להקשיב.",
                14, ui.onSurfaceVariant, false);
        tail.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(4));
        inner.addView(tail);
        d[0] = ui.sheet("קיצור מקש", inner);
    }

    /** כפתור לרוחב החלון, ומתחתיו מה הוא עושה. */
    private void way(LinearLayout inner, String label, String what, final Runnable go) {
        TextView b = ui.tonal(label);
        b.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { go.run(); }
        });
        LinearLayout one = ui.pair(b);
        one.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(2));
        inner.addView(one);
        TextView s = ui.text(what, 13, ui.onSurfaceVariant, false);
        s.setPadding(ui.dp(20), 0, ui.dp(20), ui.dp(4));
        inner.addView(s);
    }

    /** הפעלת שירות הנגישות עם root (רק בלחיצה של המשתמש), ובדיקה שהוא באמת עלה. */
    private void rootService() {
        if (Keys.running()) {
            ui.message("קיצור מקש", "הקיצור כבר פעיל.");
            return;
        }
        final Ui.Progress p = ui.progress("הפעלה עם root", "אם הטלפון שואל - לאשר root לעוזר אישי...", null);
        new Thread(new Runnable() {
            @Override public void run() {
                String now = "";
                try {
                    now = android.provider.Settings.Secure.getString(getContentResolver(), "enabled_accessibility_services");
                } catch (Throwable ignored) {
                }
                final String out = Link.su("settings put secure enabled_accessibility_services '" + Keys.withService(now) + "' && settings put secure accessibility_enabled 1 2>&1");
                for (int i = 0; i < 20 && !Keys.running(); i++) android.os.SystemClock.sleep(250);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (isFinishing()) return;
                        p.dialog.dismiss();
                        String res;
                        if (Keys.running()) {
                            if (Prefs.shortcutKey(SettingsActivity.this) == 0) Prefs.setShortcutKey(SettingsActivity.this, 1);
                            res = "הופעל. מעכשיו לחיצה ארוכה על " + Prefs.KEY_NAMES[Prefs.shortcutKey(SettingsActivity.this)] + " מכל מקום פותחת הקשבה.";
                        } else if (out.contains("קוד יציאה 0")) {
                            res = "הפקודה עברה, אבל השירות עוד לא עלה. כדאי להפעיל את הטלפון מחדש ולבדוק שוב.";
                        } else {
                            res = "לא הצליח. כנראה root לא אושר לעוזר. אפשר לאשר באפליקציית ה-root של הטלפון ולנסות שוב, או לבחור דרך אחרת.";
                        }
                        render();
                        ui.message("קיצור מקש", res);
                    }
                });
            }
        }, "root-keys").start();
    }

    /** הפקודות למחשב: העתקה, או שמירה ושליחה. */
    private void adbHelp() {
        String now = "";
        try {
            now = android.provider.Settings.Secure.getString(getContentResolver(), "enabled_accessibility_services");
        } catch (Throwable ignored) {
        }
        final String cmds = "adb shell settings put secure enabled_accessibility_services " + Keys.withService(now) + "\n"
                + "adb shell settings put secure accessibility_enabled 1";
        LinearLayout inner = ui.column();
        TextView t = ui.text("מחברים את הטלפון למחשב עם adb, ומריצים:", 15, ui.onSurfaceVariant, false);
        t.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8));
        inner.addView(t);
        TextView code = ui.text(cmds, 13, ui.onSurface, false);
        code.setTypeface(android.graphics.Typeface.MONOSPACE);
        code.setTextDirection(View.TEXT_DIRECTION_LTR);
        code.setGravity(Gravity.LEFT);
        code.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8));
        inner.addView(code);
        TextView copy = ui.tonal("העתקה");
        copy.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                try {
                    android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("adb", cmds));
                    android.widget.Toast.makeText(SettingsActivity.this, "הפקודות הועתקו", android.widget.Toast.LENGTH_SHORT).show();
                } catch (Throwable e) {
                    ui.message("קיצור מקש", "ההעתקה נכשלה. " + Files.why(e));
                }
            }
        });
        TextView send = ui.filled("שמירה ושליחה");
        send.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendAdbCommands(cmds); }
        });
        inner.addView(ui.pair(copy, send));
        ui.sheet("הפעלה מהמחשב", inner);
    }

    /** לימוד מקש לקיצור עם root: מחכה ללחיצה אחת, שומר את שם המקש ומפעיל את RootKeys. */
    private void learnRootKey() {
        android.widget.Toast.makeText(this, "לחץ עכשיו פעמיים על המקש", android.widget.Toast.LENGTH_LONG).show();
        new Thread(new Runnable() {
            @Override public void run() {
                final String key = RootKeys.learn(10000);
                runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (key == null) {
                            ui.message("קיצור מקש", "לא זוהו שתי לחיצות על אותו מקש מתאים (חצים, אישור, חזור ומקשי שיחה לא נלמדים). אולי ה-root לא אושר לעוזר. אפשר לנסות שוב.");
                            return;
                        }
                        Prefs.setRootKey(SettingsActivity.this, key);
                        RootKeys.apply(SettingsActivity.this);
                        ui.message("קיצור מקש", "המקש נלמד (" + RootKeys.label(key) + "). מעכשיו לחיצה ארוכה עליו (חצי שנייה ושחרור) מכל מקום פותחת הקשבה, ובתוך שדה כתיבה - מכתיבה לתוכו. לחיצה קצרה עובדת כרגיל.\n\n"
                                + "לביטול: \"לחיצה ארוכה מכל מקום\" > כבוי.");
                        render();
                    }
                });
            }
        }, "learn-key").start();
    }

    /** שומר את פקודות ה-adb ל-Ozer/adb-shortcut.txt ופותח שיתוף (מייל, וואטסאפ, בלוטות'...) כדי להעביר למחשב. */
    private void sendAdbCommands(String cmds) {
        File f = new File(Files.dataDir(this), "adb-shortcut.txt");
        try {
            Files.writeUtf8(f, cmds + "\n", false);
        } catch (Throwable e) {
            f = null;
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "פקודות adb - קיצור מקש של עוזר אישי");
        send.putExtra(Intent.EXTRA_TEXT, cmds);
        if (Build.VERSION.SDK_INT < 24 && f != null) send.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
        try {
            startActivity(Intent.createChooser(send, "שליחת הפקודות"));
        } catch (Throwable e) {
            ui.message("קיצור מקש", f != null ? "הפקודות נשמרו בקובץ:\n" + f.getAbsolutePath() : "אין אפליקציה לשיתוף.");
            return;
        }
        if (f != null) android.widget.Toast.makeText(this, "נשמר גם בקובץ " + f.getAbsolutePath(), android.widget.Toast.LENGTH_LONG).show();
    }

    /** אודות: הגרסה, מה העוזר עושה, והקרדיטים בכפתור (22.12.2026). */
    private void aboutWindow() {
        LinearLayout inner = ui.column();
        String ver = versionName();
        TextView v = ui.text(ver, 20, ui.primary, true);
        v.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8));
        inner.addView(v);
        TextView t = ui.text(ABOUT, 15, ui.onSurfaceVariant, false);
        t.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(8));
        inner.addView(t);
        for (String[] a : ABILITIES) ability(inner, a[0], a[1]);
        ability(inner, "הספרים מאוצריא", OTZARIA);
        TextView credits = ui.tonal("קרדיטים ורישיונות");
        credits.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { ui.message("קרדיטים ורישיונות", CREDITS, true); }
        });
        TextView site = ui.tonal("האתר של אוצריא");
        site.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) {
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse(OTZARIA_SITE)));
                } catch (Exception e) {
                    ui.message("האתר של אוצריא", "אין בטלפון הזה דפדפן. הכתובת:\n" + OTZARIA_SITE);
                }
            }
        });
        LinearLayout one = ui.pair(credits, site);
        one.setPadding(ui.dp(16), ui.dp(8), ui.dp(16), ui.dp(4));
        inner.addView(one);
        ui.sheet("עוזר אישי", inner);
    }

    /** כותרת קצרה מודגשת, ומתחתיה שורה רגילה. */
    private void ability(LinearLayout inner, String head, String what) {
        TextView h = ui.text(head, 16, ui.onSurface, true);
        h.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), 0);
        inner.addView(h);
        TextView w = ui.text(what, 14, ui.onSurfaceVariant, false);
        w.setPadding(ui.dp(16), 0, ui.dp(16), ui.dp(6));
        inner.addView(w);
    }

    private static final String ABOUT = "עוזר קולי בעברית. ההבנה, ההכתבה והחישובים נעשים בתוך הטלפון, בלי אינטרנט.";

    static final String[][] ABILITIES = {
            {"זמנים ולוח", "שעה, תאריך עברי, זמני היום, שבתות וחגים, לימוד יומי ומצב שבת"},
            {"שיחות והודעות", "חיוג לפי שם או סוג מספר, הודעות, וואטסאפ, הקראה של מה שהגיע"},
            {"תזכורות ושעון", "תזכורות גם לפי זמני היום, שעון מעורר, טיימר וימי זיכרון"},
            {"פתקים והכתבה", "פתקים, רשימת קניות, הכתבה ארוכה, והכתבה לאפליקציות אחרות"},
            {"ספרים וידע", "רשימת ספרי אוצריא, חיפוש בתוכן וקריאה. ערכים מאנציקלופדיה שבטלפון"},
            {"דרך ותחבורה", "ניווט, זמני אוטובוס ומניינים קרובים, דרך האפליקציות המותקנות"},
            {"קבצים ותמונות", "תיקיות, העתקה, העברה ומחיקה עם סל מחזור, חיפוש בתוך מסמכים"},
            {"הטלפון", "פתיחת אפליקציות, מוזיקה, צילום והקלטה, פנס, עוצמה ורשתות"},
            {"חשבון", "חישובים, סכום של רשימה, המרת יחידות וגימטריה"},
            {"התאמה אישית", "פקודות שלי, כללים, כינויים, תיקוני שמיעה, גיבוי ושחזור"}};

    /** הנוסח שהרישיון של otzaria-library מחייב (סעיף Attribution), מילה במילה - לא לשנות. */
    static final String OTZARIA = "התכנים שלפניכם נאספו, מוינו, סוננו ונערכו בעמל רב ובמסירות על ידי צוות פרויקט 'אוצריא' (otzaria.org).";
    private static final String OTZARIA_SITE = "https://www.otzaria.org/";

    static final String CREDITS = "• הספרים: " + OTZARIA + "\n"
            + "כל מקור נשאר בתנאים שלו: ספריא (GPL-3), דיקטה (CC BY-SA 4.0), פנינים (GNU FDL 1.3), תורת אמת (CC BY-NC-SA 2.5), "
            + "הספרייה הלאומית ואור ברסלב (CC BY-NC-SA 4.0), אוצר הספרים היהודי השיתופי (באישור מיוחד), ועוד. "
            + "הפירוט: github.com/Otzaria/otzaria-library\n\n"
            + "• מודל ההכתבה: ivrit.ai - zipformer2-66m-streaming-he, ברישיון CC-BY-4.0.\n\n"
            + "• ONNX Runtime (Microsoft) - רישיון MIT.\n\n"
            + "• סדר הרמב\"ם היומי ושמות ההלכות: hebcal (@hebcal/learning) - רישיון BSD-2.\n\n"
            + "• פענוח ZIM: zstd-jni (BSD), aircompressor (Apache 2.0), XZ for Java (רשות הציבור).\n\n"
            + "• חיבור מאובטח באנדרואיד ישן: Conscrypt (Google) - רישיון Apache 2.0.\n"
            + "• קריאת קובצי PDF לחיפוש: PdfBox-Android - רישיון Apache 2.0.\n\n"
            + "• ההקראה נעשית במנוע ההקראה המותקן במכשיר.";

    /** ההסבר: רשימת נושאים, וכל נושא בחלון קצר משלו - במקום טקסט אחד ארוך (צילום 42). */
    private void guideWindow() {
        final List<Guide.Topic> all = Guide.topics();
        LinearLayout inner = ui.column();
        for (final Guide.Topic g : all) {
            inner.addView(ui.wide(g.title, new Runnable() {
                @Override public void run() { guideTopic(g); }
            }));
        }
        ui.sheet(Guide.TITLE, inner);
    }

    private void guideTopic(Guide.Topic g) {
        LinearLayout inner = ui.column();
        for (String line : g.lines) {
            TextView t = ui.text(ui.quoted(line), 16, ui.onSurfaceVariant, false);
            t.setPadding(ui.dp(16), ui.dp(4), ui.dp(16), ui.dp(10));
            inner.addView(t);
        }
        ui.sheet(g.title, inner);
    }

    /** שאלות נפוצות: כל שאלה כפתור, והתשובה בחלון. */
    private void faqWindow() {
        LinearLayout inner = ui.column();
        for (final String[] q : Faq.ALL) {
            inner.addView(ui.wide(q[0], new Runnable() {
                @Override public void run() { ui.message(q[0], ui.quoted(q[1])); }
            }));
        }
        ui.sheet(Faq.TITLE, inner);
    }

    private static String join(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) {
            if (sb.length() > 0) sb.append(" · ");
            sb.append(s);
        }
        return sb.toString();
    }

    private boolean closeKeyDown;
    private final long openedAt = android.os.SystemClock.uptimeMillis();

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        // # או תפריט = חזור (מנושא לתפריט, ומהתפריט החוצה) - רק אם הלחיצה התחילה כאן (ולא שחרור המקש שפתח אותן)
        int c = e.getKeyCode();
        if (c == KeyEvent.KEYCODE_POUND || c == KeyEvent.KEYCODE_MENU) {
            // מי שרגיל ל-# פעמיים להגדרות: הלחיצה השנייה לא סוגרת אותן
            if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) closeKeyDown = android.os.SystemClock.uptimeMillis() - openedAt > 700;
            else if (e.getAction() == KeyEvent.ACTION_UP && closeKeyDown) {
                closeKeyDown = false;
                onBackPressed();
            }
            return true;
        }
        // בתפריט: למטה מהנושא האחרון - לראשון, ולמעלה מהראשון - לאחרון
        if (topic < 0 && e.getAction() == KeyEvent.ACTION_DOWN && (c == KeyEvent.KEYCODE_DPAD_DOWN || c == KeyEvent.KEYCODE_DPAD_UP)) {
            int at = focusedRowIndex(), last = list.getChildCount() - 1;
            if (c == KeyEvent.KEYCODE_DPAD_DOWN && at == last || c == KeyEvent.KEYCODE_DPAD_UP && at == 0) {
                list.getChildAt(at == 0 ? last : 0).requestFocus();
                return true;
            }
        }
        return super.dispatchKeyEvent(e);
    }
}
