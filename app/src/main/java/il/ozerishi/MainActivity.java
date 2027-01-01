package il.ozerishi;

import android.Manifest;
import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.AlphaAnimation;
import android.view.animation.Animation;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * מסך השיחה: פס עליון, רצף בקשות ותשובות (כרטיסים עם פעולות), ושורת כתיבה עם מיקרופון.
 * נבנה כולו בקוד; ההבנה ב-Assistant, הקול ב-Recognizer/Speaker, והעיצוב ב-Ui.
 *
 * מקשים: ✱ (או לחצן האוזנייה) = דיבור, # = הגדרות (אחרי בקשה בקול: תיקון ההכתבה), חיוג = אישור, כל מקש בזמן הקראה = עצירה.
 */
public class MainActivity extends Activity implements Core.Screen {

    private Core core;
    private Ui ui;
    private String looks;

    private TextView status;
    /** פס עוצמת קול דק מתחת לשורת המצב - רואים שהמיקרופון שומע. */
    private View level;
    private LinearLayout feed;
    private ScrollView feedScroll;
    private EditText input;
    private ImageView mic, send, stopSpeech;
    private View hint;
    private View empty;
    private boolean voiceInput;
    /** הבקשה האחרונה שנשלחה (לזיהוי "לא הבנתי" לבקשה בקול ואז תיקון בהקלדה). */
    private String lastAsked;
    /** בקשה בקול שקיבלה "לא הבנתי" - אם הבקשה הבאה מוקלדת/נבחרת ומובנת, מציעים לשמור תיקון שמיעה. */
    private String missHeard;
    private HearingFixes.Fix pendingFix;
    /** להתחיל להקשיב כשההקראה תסתיים (אחרי שאלת כן/לא). */
    private boolean listenAfterSpeech;
    /** מתי נלחץ "חזור" במסך הפתיחה (לחיצה שנייה תוך 2.5 שניות יוצאת). */
    private long backAt;
    /** הקשבה חוזרת שמחכה שהמזהה יסיים את הסבב הקודם. */
    private boolean listenWhenIdle;
    /** הקשבה חוזרת אחת אחרי הכתבה ריקה בזמן שאלה. */
    private boolean emptyRetried;
    private int swallowUp = -1;
    private Recognizer.State recState = Recognizer.State.IDLE;
    /** efrul-port: design - המראה החדש (null = המראה הקודם). */
    private Look look;
    private Dock dock;

    @Override
    protected void onCreate(Bundle b) {
        Files.initLog(this);
        Ui.applyTheme(this);
        super.onCreate(b);
        ui = new Ui(this);
        if (Look.on(this)) look = new Look(this, ui); // efrul-port: design
        looks = Prefs.looksKey(this);
        ui.styleWindow(this);
        core = Core.get(this);
        // "שיחה חדשה בכל פתיחה": פתיחה רגילה (לא בנייה מחדש אחרי סיבוב/החלפת ערכה) מתחילה נקי
        if (b == null && Prefs.openMode(this) == Prefs.OPEN_NEW) core.clearScreen();
        build();
        for (Core.Entry e : core.history) {
            if (e.user != null) addUser(e.user);
            else addReply(e.reply, false);
        }
        updateEmpty();
        core.attach(this);
        core.boot();
        Background.apply(this);
        WakeWord.apply(this); // מילת הפעלה (אם הופעלה) - מהחזית, כי מהרקע אסור להפעיל מיקרופון
        if (b == null) {
            Files.log("פתיחה: " + Build.MANUFACTURER + " " + Build.MODEL + ", אנדרואיד " + Build.VERSION.RELEASE
                    + " (API " + Build.VERSION.SDK_INT + ")");
            if (Prefs.crashAt(this) > Prefs.crashShown(this)) showCrashCard();
            askPermissions();
            handleIntent(getIntent());
            autotest();
            Updater.autoCheck(this, ui);
            if (Prefs.listenOnOpen(this)) {
                core.whenCanListen(new Runnable() {
                    @Override public void run() { if (!isFinishing()) toggleMic(); }
                });
            }
        }
        scrollToEnd();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        handleIntent(intent);
    }

    /** המסך הראשי מוצג (קיצור המקש הגלובלי לא פועל כשכבר נמצאים בעוזר - שם ✱ מקשיב). */
    static volatile boolean foreground;

    /**
     * "המסך לא כבה כשהעוזר פתוח": עד 5 דקות בלי שימוש. בלי הגבלה, אחרי שיחה שחויגה מהעוזר (הטלפון חוזר אליו) או כשהמסך הודלק
     * מעליו, הוא נשאר דלוק בלי סוף (המשתמש, 1.1.2027: "כן, להגביל ל-5 דקות"). שימוש: מקש, נגיעה, הקשבה והקראה.
     */
    private static final long KEEP_MS = 5 * 60 * 1000L;
    private final Runnable letScreenOff = new Runnable() {
        @Override public void run() {
            if (isFinishing()) return;
            if (core.recognizer.isBusy() || core.speaker.isSpeaking()) feed.postDelayed(this, 30 * 1000L);
            else {
                keeping = false;
                getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
                Files.log("המסך יכול להיכבות: 5 דקות בלי שימוש");
            }
        }
    };
    private boolean keeping;
    private long keptAt;

    private void keepScreen() {
        feed.removeCallbacks(letScreenOff);
        keptAt = android.os.SystemClock.uptimeMillis();
        boolean on = Prefs.keepScreenOn(this);
        if (on && !keeping) getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        else if (!on) getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        keeping = on;
        if (on) feed.postDelayed(letScreenOff, KEEP_MS);
    }

    /** מקש או נגיעה. לא יותר מפעם בשנייה: לא להכביד על גלילה. */
    @Override
    public void onUserInteraction() {
        super.onUserInteraction();
        if (foreground && (keeping || Prefs.keepScreenOn(this)) && android.os.SystemClock.uptimeMillis() - keptAt > 1000) keepScreen();
    }

    @Override
    protected void onPause() {
        foreground = false;
        feed.removeCallbacks(letScreenOff);
        NowPlaying.screen(this, null);
        poundHeld = false;
        // מסך שלא בחזית לא פותח הקשבה לבד (18.12.2026: ההקשבה נפתחה "בלי שבחרתי")
        listenAfterSpeech = false;
        listenWhenIdle = false;
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        back = true;
        feed.postDelayed(new Runnable() {
            @Override public void run() { back = false; }
        }, 1500);
        // שוב אחרי שהמסך התייצב: פתיחה מהמשגר מחזירה את המיקוד לשורת הכתיבה
        feed.postDelayed(drawPlayer, 500);
        NowPlaying.screen(this, drawPlayer);
        foreground = true;
        Guard.stopRinging(this); // "מצא את הטלפון": פתיחת העוזר עוצרת את הצלצול
        Migrate.offer(this, ui); // הפנקס/הלוח הותקנו ויש בעוזר מה להעביר - הצעה פעם אחת
        SettingsActivity.askLogReset(this, ui); // חזרה משליחת היומן (מכרטיס השגיאה)
        core.speaker.checkEngine(); // מנוע הקראה שהוחלף בהגדרות המערכת - נקלט מיד
        if (shownClearGen < 0) {
            shownClearGen = core.clearGen;
        } else if (shownClearGen != core.clearGen) {
            // השיחה נוקתה בזמן שהמסך לא היה פתוח (למשל מההגדרות)
            shownClearGen = core.clearGen;
            rebuildFeed();
        }
        if (!looks.equals(Prefs.looksKey(this))) {
            recreate();
            return;
        }
        core.speaker.setRate(Prefs.RATES[Prefs.rate(this)]);
        keepScreen();
        // בקשה שההגדרות השאירו (למשל "תן שם לפקודה החדשה" - ואז המיקרופון נפתח לשם)
        final boolean[] voice = {false};
        final String ask = core.takeReturnAsk(voice);
        if (ask != null) {
            feed.post(new Runnable() {
                @Override public void run() { if (!isFinishing()) { Diag.source(Diag.SETTINGS); submit(ask, voice[0]); } } // efrul-port: diag
            });
        }
    }

    @Override
    protected void onDestroy() {
        core.detach(this);
        super.onDestroy();
    }

    // ---------- בניית המסך ----------

    private void build() {
        LinearLayout root = ui.column();
        root.setBackgroundColor(ui.surface);

        // פס עליון
        LinearLayout top = ui.row();
        top.setPadding(ui.dp(20), ui.dp(10), ui.dp(8), ui.dp(6));
        if (look != null) { // efrul-port: design - פס עליון נמוך יותר, כותרת 18
            top.setPadding(ui.dp(16), ui.dp(4), ui.dp(4), ui.dp(2));
            top.setMinimumHeight(ui.dp(48));
        }
        LinearLayout titles = ui.column();
        titles.addView(ui.text("עוזר אישי", look != null ? 18 : 22, ui.onSurface, true));
        status = ui.text("", 13, ui.onSurfaceVariant, false);
        status.setVisibility(View.GONE);
        titles.addView(status);
        level = new View(this);
        level.setBackgroundColor(ui.primary);
        level.setVisibility(View.INVISIBLE);
        if (look == null) titles.addView(level, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ui.dp(3), 0)); // efrul-port: design - במראה החדש העוצמה בגלולה
        top.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        stopSpeech = ui.icon(R.drawable.ic_stop, "עצור הקראה", ui.primaryContainer, ui.onPrimaryContainer, 44);
        stopSpeech.setVisibility(View.GONE);
        stopSpeech.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                listenAfterSpeech = false;
                core.speaker.stop();
                stopPlayback();
            }
        });
        top.addView(stopSpeech);
        ImageView more = ui.icon(R.drawable.ic_more, "הגדרות", 0, ui.onSurfaceVariant, 48);
        more.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { openSettings(); }
        });
        top.addView(more);
        root.addView(top);

        // רצף השיחה
        feedScroll = new ScrollView(this);
        feedScroll.setFillViewport(true);
        feed = ui.column();
        feed.setPadding(ui.dp(14), ui.dp(4), ui.dp(14), ui.dp(16));
        if (look != null) { // efrul-port: design
            feed.setPadding(ui.dp(10), 0, ui.dp(10), ui.dp(12));
            look.liftOnScroll(this, top, feedScroll);
        }
        feedScroll.addView(feed);
        root.addView(feedScroll, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
        empty = buildEmpty();
        feed.addView(empty);

        // שורת כתיבה
        LinearLayout composer = ui.column();
        GradientDrawable cbg = new GradientDrawable();
        cbg.setColor(ui.surfaceContainer);
        float r = ui.dp(28);
        cbg.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        composer.setBackgroundDrawable(cbg);
        final boolean compact = Prefs.compactBar(this);
        if (look != null) { // efrul-port: design - בלי מגש: רק הגלולה וכפתור המיקרופון על רקע המסך
            composer.setBackgroundDrawable(null);
            composer.setPadding(ui.dp(8), ui.dp(4), ui.dp(8), ui.dp(compact ? 6 : 8));
        } else if (compact) {
            float rc = ui.dp(18);
            cbg.setCornerRadii(new float[]{rc, rc, rc, rc, 0, 0, 0, 0});
            composer.setPadding(ui.dp(6), ui.dp(5), ui.dp(6), ui.dp(5));
        } else {
            composer.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12));
        }

        TextView h = keysHint = ui.text(editOffer != null ? "✱ דיבור   ·   # תיקון ההכתבה" : KEYS, 12, ui.onSurfaceVariant, false);
        h.setGravity(Gravity.CENTER);
        h.setPadding(0, 0, 0, ui.dp(8));
        hint = h;
        hint.setVisibility(showKeyUi() && !Prefs.hideKeyHints(this) ? View.VISIBLE : View.GONE);
        composer.addView(hint, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // השלמה בזמן הקלדה: עד 3 הצעות מעל השדה (חץ למעלה מהשדה מגיע אליהן)
        suggestBox = new ChipFlowLayout(this);
        suggestBox.setPadding(0, 0, 0, ui.dp(compact ? 4 : 8));
        suggestBox.setVisibility(View.GONE);
        composer.addView(suggestBox, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        composer.addView(buildPlayer(), Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout bar = ui.row();
        mic = ui.icon(R.drawable.ic_mic, "דיבור", ui.primary, ui.onPrimary, compact ? 40 : 56);
        mic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { if (!micOverSong()) toggleMic(); }
        });
        if (look == null) bar.addView(mic); // efrul-port: design - במראה החדש המיקרופון בסוף הגלולה (Dock)

        // ✱ ו-# בשדה ריק: קיצורי מקשים. נתפסים לפני המקלדת (במכשירי מקשים היא "בולעת" אותם:
        // ✱ לסמלים, # להחלפת שפה), ולכן לא מגיעים ל-dispatchKeyEvent.
        input = new EditText(this) {
            @Override public boolean onKeyPreIme(int keyCode, KeyEvent e) {
                if (Keys.held(e)) return true;
                // הדבקה: לחיצה ארוכה על המקש הימני (חזור) כשהשדה ריק ויש טקסט בלוח. לחיצה קצרה - כרגיל (21.12.2026)
                if (keyCode == KeyEvent.KEYCODE_BACK && (backHeld || backPasted || (length() == 0 && hasFocus() && clipText() != null))) {
                    if (e.getAction() == KeyEvent.ACTION_DOWN) {
                        if (e.getRepeatCount() == 0) {
                            backHeld = true;
                        } else if (e.getRepeatCount() == 1 && backHeld) {
                            backHeld = false;
                            backPasted = true;
                            pasteClip();
                        }
                        return true;
                    }
                    if (backPasted) {
                        backPasted = false;
                        return true;
                    }
                    if (backHeld) {
                        // לחיצה קצרה: מה שחזור עושה תמיד - שולחים את הלחיצה עכשיו, והשחרור ממשיך כרגיל
                        backHeld = false;
                        MainActivity.this.dispatchKeyEvent(new KeyEvent(e.getDownTime(), e.getEventTime(),
                                KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, 0));
                    }
                    return super.onKeyPreIme(keyCode, e);
                }
                if (keyCode == KeyEvent.KEYCODE_POUND && (length() == 0 || poundHeld) && pound(e)) return true;
                if ((keyCode == KeyEvent.KEYCODE_STAR || keyCode == KeyEvent.KEYCODE_POUND) && length() == 0) {
                    if (e.getAction() == KeyEvent.ACTION_DOWN && e.getRepeatCount() == 0) {
                        if (keyCode == KeyEvent.KEYCODE_POUND && editOffer != null) {
                            userStopSpeech(); // # לעריכה עובד גם באמצע ההקראה של "לא הבנתי"
                            poundKey();
                        } else if (keyCode == KeyEvent.KEYCODE_STAR && micOverSong()) {
                            // ✱ בזמן שיר: השהיה והקשבה (קודם השיר נעצר, ואי אפשר היה לבקש "השיר הבא")
                        } else if (core.speaker.isSpeaking() || songPlaying() && !Capture.music()) {
                            userStopSpeech();
                            stopPlayback();
                        } else if (keyCode == KeyEvent.KEYCODE_STAR) toggleMic();
                        else poundKey();
                    }
                    return true;
                }
                return super.onKeyPreIme(keyCode, e);
            }
        };
        input.setHint(idleHint());
        // מגע: לחיצה ארוכה על השדה מדביקה מיד כשיש טקסט בלוח (בלי תפריט קטן שקשה ללחוץ עליו)
        input.setOnLongClickListener(new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                if (input.length() > 0 || clipText() == null) return false;
                pasteClip();
                return true;
            }
        });
        input.setTextColor(ui.onSurface);
        input.setHintTextColor(ui.onSurfaceVariant);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, (compact ? 14 : 16) * ui.scale);
        input.setBackgroundDrawable(ui.states(ui.surfaceHigh, ui.onSurface, compact ? 20 : 24));
        if (compact) input.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
        else input.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHorizontallyScrolling(false);
        input.setMaxLines(compact ? 3 : 4);
        input.setImeOptions(EditorInfo.IME_ACTION_SEND | EditorInfo.IME_FLAG_NO_EXTRACT_UI);
        input.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        if (Build.VERSION.SDK_INT >= 17) input.setTextDirection(View.TEXT_DIRECTION_RTL);
        input.setOnEditorActionListener(new TextView.OnEditorActionListener() {
            @Override public boolean onEditorAction(TextView v, int actionId, KeyEvent e) {
                boolean enter = e != null && e.getKeyCode() == KeyEvent.KEYCODE_ENTER && e.getAction() == KeyEvent.ACTION_DOWN;
                if (actionId == EditorInfo.IME_ACTION_SEND || actionId == EditorInfo.IME_ACTION_DONE || enter) {
                    sendTyped();
                    return true;
                }
                return false;
            }
        });
        input.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                scheduleSuggest();
                if (dock != null) dock.textChanged(); // efrul-port: design
            }
        });
        send = ui.icon(R.drawable.ic_send, "שליחה", 0, ui.primary, compact ? 36 : 48);
        send.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendTyped(); }
        });
        if (look != null) { // efrul-port: design - שורת בקשה אחת: הקלדה והקשבה באותה גלולה
            dock = new Dock(this, ui, input, mic, send, compact, showKeyUi() ? null : new Runnable() {
                @Override public void run() { typeInstead(); }
            });
            composer.addView(dock.root);
        } else {
            bar.addView(input, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), compact ? 6 : 10, 0, compact ? 4 : 6, 0));
            bar.addView(send);
            composer.addView(bar);
        }
        root.addView(composer);

        if (Build.VERSION.SDK_INT >= 35) root.setFitsSystemWindows(true); // אנדרואיד 15+: התצוגה נמתחת מתחת לפסי המערכת
        setContentView(root);
        mic.requestFocus();
    }

    /** מסך פתיחה: ברכה ודוגמאות ללחיצה. */
    private View buildEmpty() {
        LinearLayout box = ui.column();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        boolean small = Prefs.compactBar(this) || getResources().getDisplayMetrics().heightPixels
                / getResources().getDisplayMetrics().density < 560;
        box.setPadding(ui.dp(8), ui.dp(small ? 8 : 16), ui.dp(8), ui.dp(8));
        ImageView logo = new ImageView(this);
        // הסמל מצויר בקוד בגודל המדויק - חד בכל מסך (תמונה מוקטנת יוצאת מטושטשת)
        logo.setImageDrawable(new Logo());
        logo.setScaleType(ImageView.ScaleType.FIT_XY);
        int logoDp = small ? 48 : 64;
        box.addView(logo, Ui.lp(ui.dp(logoDp), ui.dp(logoDp)));
        TextView hello = ui.text("שלום! במה אפשר לעזור?", 24, ui.onSurface, true);
        hello.setGravity(Gravity.CENTER);
        hello.setPadding(0, ui.dp(small ? 4 : 10), 0, ui.dp(2));
        box.addView(hello, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView sub = ui.text("אפשר לדבר או להקליד. הכול עובד בלי אינטרנט.", 15, ui.onSurfaceVariant, false);
        sub.setGravity(Gravity.CENTER);
        box.addView(sub, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView label = ui.text("לדוגמה", 13, ui.primary, true);
        label.setPadding(ui.dp(4), ui.dp(small ? 8 : 16), ui.dp(4), ui.dp(6));
        box.addView(label, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // הדוגמאות בשתי שורות שגוללים לרוחב (מקשי ימין/שמאל או החלקה) - לא תופסות את כל המסך
        final android.widget.HorizontalScrollView hs = new android.widget.HorizontalScrollView(this);
        hs.setHorizontalScrollBarEnabled(false);
        hs.setHorizontalFadingEdgeEnabled(true);
        hs.setFadingEdgeLength(ui.dp(28));
        final LinearLayout rows = ui.column();
        LinearLayout r1 = ui.row(), r2 = ui.row();
        for (int i = 0; i < Assistant.EXAMPLES.length; i++) {
            final String ex = Assistant.EXAMPLES[i];
            TextView c = ui.chip(ex);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { Diag.source(Diag.CHIP); submit(ex, false); } // efrul-port: diag
            });
            (i % 2 == 0 ? r1 : r2).addView(c, ui.margins(Ui.lp(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT), 3, 3, 3, 3));
        }
        rows.addView(r1);
        rows.addView(r2);
        hs.addView(rows);
        box.addView(hs, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        // בעברית הדוגמה הראשונה בצד ימין - מתחילים משם
        hs.post(new Runnable() {
            @Override public void run() { hs.scrollTo(Math.max(0, rows.getWidth() - hs.getWidth()), 0); }
        });
        TextView more = ui.text("עוד דוגמאות: ימינה ושמאלה ←→", 12, ui.onSurfaceVariant, false);
        more.setGravity(Gravity.CENTER);
        more.setPadding(0, ui.dp(2), 0, 0);
        box.addView(more, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    private void updateEmpty() {
        empty.setVisibility(feed.getChildCount() > 1 ? View.GONE : View.VISIBLE);
    }

    private boolean showKeyUi() {
        android.content.res.Configuration c = getResources().getConfiguration();
        return c.keyboard != android.content.res.Configuration.KEYBOARD_NOKEYS
                || c.navigation == android.content.res.Configuration.NAVIGATION_DPAD
                || c.navigation == android.content.res.Configuration.NAVIGATION_TRACKBALL;
    }

    // ---------- השלמה בזמן הקלדה ----------

    private ChipFlowLayout suggestBox;
    /** הטקסט בשדה שונה בקוד (בחירת הצעה) - לא להציע שוב על אותו טקסט. */
    private boolean suggestMuted;
    private final Runnable suggestTask = new Runnable() {
        @Override public void run() { showSuggestions(); }
    };

    /** נקרא בכל שינוי בשדה: מסתיר מיד, ומחשב הצעות רק אחרי 250ms בלי הקלדה (קל על מכשיר של 2 ליבות). */
    private void scheduleSuggest() {
        if (suggestBox == null) return;
        input.removeCallbacks(suggestTask);
        if (suggestMuted || dictating() || input.getText().toString().trim().length() < 2) {
            hideSuggestions();
            return;
        }
        input.postDelayed(suggestTask, 250);
    }

    /** ההכתבה ממלאת את השדה (תמלול חלקי/סופי) - אז לא מציעים. */
    private boolean dictating() {
        return recState == Recognizer.State.LISTENING || recState == Recognizer.State.PROCESSING
                || core.recognizer.isRecording();
    }

    private void hideSuggestions() {
        if (suggestBox == null || suggestBox.getVisibility() == View.GONE) return;
        // אם ההצעה הייתה ממוקדת - המיקוד חוזר לשדה ולא "נופל" למקום אקראי
        boolean had = suggestBox.findFocus() != null;
        suggestBox.removeAllViews();
        suggestBox.setVisibility(View.GONE);
        if (had) input.requestFocus();
    }

    private void showSuggestions() {
        String typed = input.getText().toString().trim();
        if (typed.length() < 2 || dictating() || !input.hasFocus()) {
            hideSuggestions();
            return;
        }
        List<String> hits = suggestionsFor(typed, 3);
        if (hits.isEmpty()) {
            hideSuggestions();
            return;
        }
        suggestBox.removeAllViews();
        int maxW = (int) (getResources().getDisplayMetrics().widthPixels * 0.85f);
        for (final String s : hits) {
            TextView c = ui.chip(s);
            c.setMaxWidth(maxW);
            c.setEllipsize(TextUtils.TruncateAt.END);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { fillSuggestion(s); }
            });
            suggestBox.addView(c);
        }
        suggestBox.setVisibility(View.VISIBLE);
    }

    /** בחירת הצעה ממלאת את השדה (לא שולחת) - אפשר להשלים, למשל שם של שיר. */
    private void fillSuggestion(String s) {
        input.removeCallbacks(suggestTask);
        suggestMuted = true;
        input.setText(s + " ");
        suggestMuted = false;
        input.setSelection(input.length());
        input.requestFocus();
        hideSuggestions();
    }

    /** מילים מנורמלות של הבקשות המוכרות (פעם אחת). */
    private static List<String[]> catalog;

    private static List<String[]> catalog() {
        if (catalog == null) {
            List<String[]> c = new ArrayList<>();
            for (String[] k : Suggest.KNOWN) c.add(new String[]{k[0], Contacts.norm(k[0])});
            for (String e : Assistant.EXAMPLES) c.add(new String[]{e, Contacts.norm(e)});
            catalog = c;
        }
        return catalog;
    }

    /**
     * הצעות: קודם בקשות קודמות של המשתמש (החדשות קודם), אחר כך בקשות מוכרות.
     * התאמה: הטקסט המנורמל הוא תחילת ההצעה, או תחילה של מילה בה ("פרשת" -> "מה פרשת השבוע").
     */
    private List<String> suggestionsFor(String typed, int max) {
        String q = Contacts.norm(typed);
        List<String> out = new ArrayList<>();
        if (q.length() < 2) return out;
        List<String[]> mine = new ArrayList<>();
        synchronized (core.history) {
            for (int i = core.history.size() - 1; i >= 0 && mine.size() < 30; i--) {
                String u = core.history.get(i).user;
                if (u != null && u.length() <= 120) mine.add(new String[]{u, Contacts.norm(u)});
            }
        }
        List<String> seen = new ArrayList<>();
        seen.add(q);
        // שני סבבים: התאמה מתחילת ההצעה, ואז מתחילת מילה באמצע
        for (int pass = 0; pass < 2 && out.size() < max; pass++) {
            for (int src = 0; src < 2 && out.size() < max; src++) {
                for (String[] c : src == 0 ? mine : catalog()) {
                    if (out.size() >= max) break;
                    String n = c[1];
                    if (n.length() <= q.length() || seen.contains(n)) continue;
                    boolean hit = pass == 0 ? n.startsWith(q) : n.contains(" " + q);
                    if (!hit) continue;
                    seen.add(n);
                    out.add(c[0]);
                }
            }
        }
        return out;
    }

    // ---------- רצף השיחה ----------

    /** "מחפש בתוכן הספרים...", אחרי הבקשה ועד התשובה (23.12.2026). line = כמה קבצים, כמה נמצאו, כמה זמן. */
    private View searchNote;
    private TextView searchText;

    void searching(String line) {
        if (isFinishing()) return;
        if (searchNote == null) {
            LinearLayout r = ui.row();
            r.setBackgroundDrawable(ui.shape(ui.surfaceContainer, 20));
            r.setPadding(ui.dp(14), ui.dp(10), ui.dp(14), ui.dp(10));
            r.addView(new android.widget.ProgressBar(this), ui.margins(Ui.lp(ui.dp(26), ui.dp(26)), 0, 0, 12, 0));
            searchText = ui.text("", 15, ui.onSurfaceVariant, false);
            r.addView(searchText, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
            searchNote = r;
            feed.addView(r, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 10, 24, 2));
            scrollToEnd();
        }
        searchText.setText("מחפש בתוכן הספרים..." + (line.length() > 0 ? "\n" + line : ""));
    }

    private void doneSearching() {
        if (searchNote != null) feed.removeView(searchNote);
        searchNote = null;
    }

    private void addUser(String text) {
        LinearLayout wrap = ui.row();
        wrap.setGravity(Gravity.END);
        TextView bubble = ui.text(text, 16, ui.onPrimaryContainer, false);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(ui.primaryContainer);
        float r = ui.dp(20), s = ui.dp(6);
        // הפינה הקטנה: למטה בצד הסוף (שמאל במסך עברי)
        bg.setCornerRadii(new float[]{r, r, r, r, r, r, s, s});
        bubble.setBackgroundDrawable(bg);
        bubble.setPadding(ui.dp(16), ui.dp(10), ui.dp(16), ui.dp(10));
        bubble.setMaxWidth((int) (getResources().getDisplayMetrics().widthPixels * 0.8f));
        wrap.addView(bubble);
        feed.addView(wrap, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 40, look != null ? 8 : 10, 0, 2));
    }

    // הכרטיס האחרון שנוסף - "המשך" של ערך מצטרף אליו
    private View lastCard;
    private TextView lastBody;
    private ChipFlowLayout lastActions;
    private String lastTitle;

    /** מצרף המשך של ערך לכרטיס האחרון (אם הוא של אותו ערך), אחרת כרטיס חדש. */
    private View appendToLast(Assistant.Reply r) {
        if (lastCard == null || lastCard.getParent() != feed || r.title == null || !r.title.equals(lastTitle)) {
            return addReply(r, true);
        }
        lastBody.setMaxLines(Integer.MAX_VALUE);
        lastBody.setEllipsize(null);
        lastBody.setVisibility(View.VISIBLE); // efrul-port: design - במראה החדש שדה ריק מוסתר
        lastBody.append((r.sep != null ? r.sep : r.tight ? "\n" : "\n\n") + r.text);
        lastActions.removeAllViews();
        View first = fillActions(lastActions, r);
        // גוללים כך שתחילת הקטע החדש תיראה
        final View card = lastCard;
        feedScroll.post(new Runnable() {
            @Override public void run() {
                int y = card.getBottom() - feedScroll.getHeight() + feedScroll.getPaddingBottom();
                feedScroll.smoothScrollTo(0, Math.max(0, y));
            }
        });
        return first;
    }

    /** מוסיף כרטיס תשובה. מחזיר את הפעולה הראשונה (למיקוד), או null. */
    private View addReply(final Assistant.Reply r, boolean fresh) {
        LinearLayout card;
        TextView body;
        if (look != null) { // efrul-port: design - כותרת, ערך בולט, שורות מסודרות וטקסט
            card = look.card(r.error);
            body = look.fill(card, r, Prefs.output(this) == Prefs.OUT_SPEAK);
        } else {
            card = ui.card(r.error ? ui.errorContainer : ui.surfaceContainer);
            int titleColor = r.error ? ui.onErrorContainer : ui.onSurface;
            int bodyColor = r.error ? ui.onErrorContainer : ui.onSurface;
            if (r.title != null) {
                TextView t = ui.text(r.title, 18, titleColor, true);
                t.setPadding(0, 0, 0, ui.dp(4));
                card.addView(t);
            }
            body = ui.text(r.text, 16, bodyColor, false);
            if (Prefs.output(this) == Prefs.OUT_SPEAK && r.text.length() > 140) {
                body.setMaxLines(3);
                body.setEllipsize(TextUtils.TruncateAt.END);
            }
            card.addView(body);
        }
        // לחיצה ארוכה על כל תשובה מעתיקה אותה (במסך מגע; במקשים - "העתק את התשובה")
        final TextView bodyView = body;
        View.OnLongClickListener copyLong = new View.OnLongClickListener() {
            @Override public boolean onLongClick(View v) {
                // הטקסט המלא כפי שמוצג עכשיו (כולל "המשך" שצורף לכרטיס)
                Assistant.Reply now = new Assistant.Reply(bodyView.getText().toString());
                now.title = r.title;
                perform(new Assistant.Action(Assistant.Action.Kind.COPY, "העתק", Assistant.copyText(now)));
                return true;
            }
        };
        card.setOnLongClickListener(copyLong);
        body.setOnLongClickListener(copyLong);

        View first = null;
        if (!r.bars.isEmpty()) Meter.bars(ui, this, card, r);
        if (!r.choices.isEmpty()) {
            LinearLayout list = ui.column();
            list.setPadding(0, ui.dp(8), 0, 0);
            for (final Assistant.Action a : r.choices) {
                CharSequence label = Marks.words(a.label, a.mark, a.markFrom);
                TextView plain = look != null ? look.choice(label) : ui.text(label, 17, ui.onSurface, false); // efrul-port: design
                if (look == null) {
                    plain.setFocusable(true);
                    plain.setClickable(true);
                    plain.setMinHeight(ui.dp(48));
                    plain.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                    plain.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
                    plain.setBackgroundDrawable(ui.ghost(14));
                }
                View row = a.side == null ? plain : Meter.row(ui, this, plain, a);
                row.setOnClickListener(new View.OnClickListener() {
                    // בקשה (ASK) נשלחת כרגיל; בחירה מסוג אחר (שיר, הקלטה) מתבצעת
                    @Override public void onClick(View v) {
                        if (a.kind == Assistant.Action.Kind.ASK) { Diag.source(Diag.BUTTON); submit(a.arg, false); } // efrul-port: diag
                        else perform(a);
                    }
                });
                list.addView(row, look != null ? look.choiceParams() : Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (first == null) first = row;
            }
            card.addView(list, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        ChipFlowLayout actions = new ChipFlowLayout(this);
        actions.setPadding(0, ui.dp(look != null ? 8 : 12), 0, 0);
        View firstAction = fillActions(actions, r);
        if (first == null) first = firstAction;
        card.addView(actions, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (Core.REMINDER.equals(r.title)) card.setTag(Core.REMINDER + r.text);
        feed.addView(card, look != null // efrul-port: design - כרטיס ברוחב מלא
                ? ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 8, 0, 2)
                : ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 10, 24, 2));
        lastCard = card;
        lastBody = body;
        lastActions = actions;
        lastTitle = r.title;

        // לא לתת לרצף לגדול בלי סוף (המסך נשאר קל גם אחרי שיחה ארוכה)
        while (feed.getChildCount() > 41) feed.removeViewAt(1);
        return first;
    }

    /** כפתורי הפעולה של תשובה + "הקרא". מחזיר את הכפתור הראשון, או null. */
    private View fillActions(ChipFlowLayout actions, final Assistant.Reply r) {
        View first = null;
        boolean primaryUsed = false;
        // שאלת אישור (כן/לא, שלח/ביטול): שני הכפתורים חצי-חצי על כל הרוחב - ביטול מימין, אישור משמאל
        Assistant.Action yes = null, no = null;
        for (Assistant.Action a : r.actions) {
            if (a.label == null) continue;
            if (yes == null && a.kind == Assistant.Action.Kind.CONFIRM) yes = a;
            else if (no == null && a.kind == Assistant.Action.Kind.CANCEL) no = a;
        }
        if (yes != null && no != null) {
            final Assistant.Action y = yes, n = no;
            TextView ok = ui.filled(y.label), cancel = ui.tonal(n.label);
            ok.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { perform(y); }
            });
            cancel.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { perform(n); }
            });
            LinearLayout bar = ui.pair(cancel, ok);
            bar.setPadding(0, 0, 0, 0);
            actions.addView(bar, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            first = ok;
            primaryUsed = true;
        } else {
            yes = no = null;
        }
        for (final Assistant.Action a : r.actions) {
            if (a.label == null || a == yes || a == no) continue;
            boolean strong = !primaryUsed && (a.kind == Assistant.Action.Kind.CONFIRM || a.kind == Assistant.Action.Kind.MORE
                    || a.kind == Assistant.Action.Kind.CALL);
            TextView b = look != null ? look.chip(a.label, strong) : strong ? ui.filled(a.label) : ui.tonal(a.label); // efrul-port: design
            if (strong) primaryUsed = true;
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { perform(a); }
            });
            actions.addView(b);
            if (first == null) first = b;
        }
        if (!r.error) {
            TextView speak = look != null ? look.chip("הקרא", false) : ui.chip("הקרא"); // efrul-port: design
            speak.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (core.speaker.isSpeaking()) {
                        core.speaker.stop();
                        return;
                    }
                    // כרטיס של רשימה/הכתבה פעילה: מקריאים את מה שנכתב עד עכשיו, לא את ההוראות
                    String read = core.assistant.inList() && r.title != null && r.title.equals(core.assistant.listCardTitle())
                            ? core.assistant.listReadout() : "";
                    boolean ok = speak(read.length() > 0 ? read : r.readText());
                    Files.log("כפתור הקרא: " + (ok ? "ההקראה התחילה" : core.speaker.available() ? "לא התחילה (טקסט ריק?)" : "אין מנוע הקראה"));
                    if (core.speaker.hebrewMissing()) showTtsHelp();
                    else if (!ok) flash("אין מה להקריא.");
                }
            });
            actions.addView(speak);
        }
        return first;
    }

    /** תשובה חדשה: אם היא גבוהה מהמסך - מראים את תחילתה; אחרת גוללים לסוף כרגיל. */
    private void scrollToNewReply() {
        feedScroll.postDelayed(new Runnable() {
            @Override public void run() {
                View last = feed.getChildAt(feed.getChildCount() - 1);
                if (last != null && lastReplyTall()) feedScroll.scrollTo(0, Math.max(0, last.getTop() - ui.dp(8)));
                else feedScroll.scrollTo(0, feed.getBottom());
            }
        }, 60); // אחרי שהכרטיס נמדד
    }

    private boolean lastReplyTall() {
        View last = feed.getChildAt(feed.getChildCount() - 1);
        return last != null && feedScroll.getHeight() > 0 && last.getHeight() > feedScroll.getHeight() - ui.dp(24);
    }

    private void scrollToEnd() {
        feedScroll.post(new Runnable() {
            // מסך הפתיחה (בלי שיחה) - מלמעלה, כדי שהסמל והברכה ייראו
            @Override public void run() { feedScroll.scrollTo(0, feed.getChildCount() > 1 ? feed.getBottom() : 0); }
        });
    }

    // ---------- בקשות ----------

    private void sendTyped() {
        String t = input.getText().toString().trim();
        if (t.length() == 0) {
            toggleMic();
            return;
        }
        submit(t, false);
    }

    private void submit(String text, boolean byVoice) {
        if (text == null || text.trim().length() == 0) return;
        listenAfterSpeech = false; // בקשה חדשה - לא להקשיב לבד כשההקראה נעצרת
        listenWhenIdle = false;
        core.speaker.stop();
        voiceInput = byVoice;
        offerEdit(null);
        // "לא הבנתי" לבקשה בקול, ועכשיו הבקשה הנכונה בהקלדה או מכפתור: אולי זה מה שהעוזר שמע לא נכון
        pendingFix = null;
        if (!byVoice && missHeard != null) {
            try {
                pendingFix = HearingFixes.suggest(HearingFixes.load(this), missHeard, text.trim());
            } catch (Throwable t) {
                Files.log("הצעת תיקון שמיעה: " + t);
            }
        }
        missHeard = null;
        lastAsked = text.trim();
        input.setText("");
        // "המשך" של ערך פתוח מצטרף לכרטיס הקיים, בלי בועת בקשה
        // לוח ההעתקה נקרא רק כשמבקשים אותו (באנדרואיד 12+ כל קריאה מציגה הודעה)
        Assistant.clip = text.contains("העתק") && !Assistant.isCopyAnswer(Assistant.normalize(text)) ? readClip() : null;
        boolean cont = core.assistant.isContinue(text);
        if (!cont) addUser(text.trim());
        updateEmpty();
        scrollToEnd();
        if (byVoice) Diag.source(Diag.VOICE); // efrul-port: diag
        core.ask(text.trim(), !cont);
    }

    /** אחרי תשובה: לזכור "לא הבנתי" לבקשה בקול, או להציע לשמור תיקון שמיעה כשהבקשה המתוקנת הובנה. */
    private void offerHearingFix(Assistant.Reply r) {
        if (r.notUnderstood) {
            pendingFix = null;
            missHeard = voiceInput ? lastAsked : null;
            return;
        }
        HearingFixes.Fix f = pendingFix;
        pendingFix = null;
        if (f == null || r.error) return;
        Assistant.Reply o = new Assistant.Reply("לשמור שכששומעים \"" + f.heard + "\" הכוונה ל\"" + f.meant + "\"?");
        o.speech = ""; // רק כפתור, בלי הקראה
        o.act(Assistant.Action.Kind.ASK, "כן, לשמור", HearingFixes.command(f));
        Files.log("הצעת תיקון שמיעה");
        core.deliver(o);
    }

    /** הרמז בשדה ההקלדה; בשורה נמוכה - קצר, כדי שייכנס בשורה אחת. */
    private String idleHint() {
        return Prefs.compactBar(this) ? "הקלד או דבר..." : "הקלד שאלה או לחץ על המיקרופון";
    }

    private boolean backHeld, backPasted;

    /** הטקסט שבלוח (לא ריק), או null. */
    private String clipText() {
        String s = readClip();
        return s != null && s.trim().length() > 0 ? s : null;
    }

    /** הדבקת הטקסט שבלוח במקום הסמן בשדה ההקלדה. */
    private void pasteClip() {
        String s = clipText();
        if (s == null) {
            flash("אין טקסט להדבקה");
            return;
        }
        int a = Math.max(0, Math.min(input.getSelectionStart(), input.getSelectionEnd()));
        int b = Math.max(0, Math.max(input.getSelectionStart(), input.getSelectionEnd()));
        input.getText().replace(a, b, s);
        input.requestFocus();
        flash("הודבק");
    }

    private String readClip() {
        try {
            ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (cm == null || !cm.hasPrimaryClip() || cm.getPrimaryClip().getItemCount() == 0) return null;
            CharSequence s = cm.getPrimaryClip().getItemAt(0).coerceToText(this);
            return s == null ? null : s.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override public void onReply(Assistant.Reply r) {
        doneSearching();
        // "לא הבנתי": הבקשה חוזרת לתיקון - בהקלדה ישר לשדה, בקול דרך כפתור "ערוך בהקלדה"
        if (r.notUnderstood && !r.append && lastAsked != null && lastAsked.length() > 0) {
            if (voiceInput) {
                r.act(Assistant.Action.Kind.EDIT, showKeyUi() ? "ערוך בהקלדה (#)" : "ערוך בהקלדה", lastAsked);
                offerEdit(lastAsked);
            } else editRequest(lastAsked, false);
        } else if (voiceInput && !r.append && !Core.REMINDER.equals(r.title) && lastAsked != null && lastAsked.length() > 0) {
            // גם כשהתשובה נראית מובנת, מה שנשמע יכול להיות לא נכון: "קו 17" נשמע "קו השבעה ישראל", והעוזר שאל על קו 7
            // (25.12.2026: "בבקשת קו - אין אפשרות ללחוץ על סולמית לתיקון ההכתבה"). כפתור - רק בשאלה או בשגיאה, כדי לא להעמיס
            boolean asks = r.error || !r.choices.isEmpty();
            for (Assistant.Action a : r.actions) asks |= a.kind == Assistant.Action.Kind.CONFIRM;
            if (asks) r.act(Assistant.Action.Kind.EDIT, showKeyUi() ? "תיקון ההכתבה (#)" : "תיקון ההכתבה", lastAsked);
            offerEdit(lastAsked);
        }
        resumeSongAfterMic(r);
        if (Core.REMINDER.equals(r.title)) {
            View old = feed.findViewWithTag(Core.REMINDER + r.text);
            if (old != null) feed.removeView(old);
        }
        final View first = r.append ? appendToLast(r) : addReply(r, true);
        offerHearingFix(r);
        updateEmpty();
        onStatus(core.status()); // מציג/מסתיר את שורת "מצב הכתבה פעיל"
        if (!r.append) scrollToNewReply();
        // פעולות בלי תווית מתבצעות מיד (חיוג אחרי אישור, שעון מעורר, טיימר...)
        for (Assistant.Action a : r.actions) {
            if (a.label == null) perform(a);
        }
        // שאלת כן/לא אחרי בקשה קולית: להקשיב שוב לבד, כשההקראה מסתיימת
        listenAfterSpeech = voiceInput && !r.error && core.assistant.wantsListen();
        emptyRetried = false;
        boolean spoke = Prefs.output(this) != Prefs.OUT_SHOW && speak(r.speakText());
        // ההקראה מופעלת אבל אין קול עברי: מסבירים מה להתקין (פעם בפתיחה, עד 3 פעמים בסך הכול)
        if (Prefs.output(this) != Prefs.OUT_SHOW && !ttsHelpShown && core.speaker.hebrewMissing() && Prefs.ttsHelpCount(this) < 3) {
            ttsHelpShown = true;
            Prefs.addTtsHelpCount(this);
            showTtsHelp();
        }
        if (listenAfterSpeech && !spoke) {
            listenAfterSpeech = false;
            listenAgain();
        }
        // שחזור הגדרות בקול יכול לשנות את המראה (צבעים, מצב כהה, גודל טקסט) - בונים את המסך מחדש
        if (!looks.equals(Prefs.looksKey(this))) {
            feed.post(new Runnable() {
                @Override public void run() { if (!isFinishing()) recreate(); }
            });
            return;
        }
        // מיקוד: לפעולה הראשונה (המשך / התקשר / בחירה), אחרת חזרה למיקרופון או לשדה
        feed.postDelayed(new Runnable() {
            @Override public void run() {
                // בתשובה ארוכה (למשל "עזרה") לא ממקדים כפתור שבתחתיתה - זה היה גולל לסוף
                if (first != null && !lastReplyTall()) first.requestFocus();
                else if (voiceInput || !showKeyUi()) mic.requestFocus();
                else input.requestFocus();
            }
        }, 90);
    }

    /** מחזיר true אם ההקראה התחילה. */
    private boolean speak(String text) {
        if (!core.speaker.speak(text)) return false;
        stopSpeech.setVisibility(View.VISIBLE);
        return true;
    }

    private void perform(Assistant.Action a) {
        if (a.label != null) listenAfterSpeech = false; // לחיצה על כפתור = התשובה כבר ניתנה
        switch (a.kind) {
            case CALL:
                call(a.arg);
                break;
            case COPY:
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                cm.setPrimaryClip(ClipData.newPlainText("עוזר אישי", a.arg));
                flash("הועתק");
                break;
            case MORE:
                Diag.source(Diag.BUTTON); // efrul-port: diag
                submit("המשך", false);
                break;
            case CONFIRM:
                core.speaker.stop();
                if (a.arg != null) {
                    // כפתור "התקשר" (גם בכרטיס ישן) - מחייגים ישירות למספר שבכפתור
                    core.assistant.clearPending();
                    call(a.arg);
                } else if (core.assistant.hasPending()) {
                    core.confirm();
                } else {
                    flash("השאלה הזו כבר לא בתוקף - אפשר לבקש שוב");
                }
                break;
            case CANCEL:
                if (!core.assistant.hasPending()) {
                    flash("אין מה לבטל");
                    break;
                }
                core.speaker.stop();
                core.assistant.clearPending();
                core.deliver(new Assistant.Reply("בוטל."));
                break;
            case ASK:
                Diag.source(Diag.BUTTON); // efrul-port: diag
                submit(a.arg, false);
                break;
            case EDIT:
                core.speaker.stop();
                offerEdit(null);
                missHeard = a.arg;
                editRequest(a.arg, true);
                break;
            case LISTEN:
                core.speaker.stop();
                if (recState != Recognizer.State.STARTING && recState != Recognizer.State.LISTENING && recState != Recognizer.State.PROCESSING) toggleMic();
                break;
            case ALARM:
                setAlarm(a.arg);
                break;
            case TIMER:
                setTimer(a.arg);
                break;
            case SMS_APP:
                openSms(a.arg);
                break;
            case OPEN:
                try {
                    startActivity(new Intent(a.arg));
                } catch (Throwable t) {
                    flash("לא ניתן לפתוח את ההגדרות");
                }
                break;
            case CLEAR_CHAT:
                core.speaker.stop();
                boolean all = Assistant.HISTORY.equals(a.arg);
                if (all) core.clearHistory();
                else core.clearScreen();
                rebuildFeed();
                flash(all ? "השיחה וההיסטוריה נמחקו" : "השיחה נוקתה");
                break;
            case CLEAR_LAST:
                // פעמיים: הבקשה "מחק את הבקשה האחרונה" עצמה, ואז הבקשה שלפניה
                core.removeLastExchange();
                core.removeLastExchange();
                rebuildFeed();
                flash("הבקשה האחרונה נמחקה");
                break;
            case SHARE:
                Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, a.arg);
                try {
                    startActivity(Intent.createChooser(send, "שיתוף"));
                } catch (Throwable t) {
                    flash("אין אפליקציה לשיתוף");
                }
                break;
            case SAVE_FILE:
                saveTextFile(a.arg);
                break;
            case INTENT:
                Intent it;
                try {
                    it = Intent.parseUri(a.arg, Intent.URI_INTENT_SCHEME);
                } catch (Throwable t) {
                    it = null;
                }
                if (it == null || !launch(it)) flash("אין במכשיר אפליקציה שיכולה לעשות את זה");
                break;
            case SONGS:
                SongList.open(this, ui, a.arg);
                break;
            case PERMIT:
                permit(a.arg);
                break;
            case PHOTO:
                photo(a.arg);
                break;
            case VIEW:
                view(new File(a.arg));
                break;
            case MEMO:
                if ("start".equals(a.arg)) startMemo();
                else stopMemo();
                break;
            case PLAY:
                core.speaker.stop();
                Runnable ended = new Runnable() {
                    @Override public void run() {
                        runOnUiThread(new Runnable() {
                            @Override public void run() {
                                if (!core.speaker.isSpeaking()) stopSpeech.setVisibility(View.GONE);
                            }
                        });
                    }
                };
                if (a.arg == null || a.arg.length() == 0) {
                    stopPlayback();
                } else if (AssistantPhone.PLAY_NEXT.equals(a.arg)) {
                    if (!Capture.next()) flash("זה השיר היחיד ברשימה");
                } else if (AssistantPhone.PLAY_PREV.equals(a.arg)) { // efrul-port: skills
                    if (!Capture.prev()) flash("אין שיר קודם");
                } else if (AssistantPhone.PLAY_PAUSE.equals(a.arg)) {
                    Capture.pause();
                } else if (AssistantPhone.PLAY_RESUME.equals(a.arg)) {
                    if (!Capture.resume()) flash("אין שיר מושהה");
                } else if (a.arg.startsWith(">ext-")) {
                    NowPlaying.ask(this, a.arg);
                } else if (!Capture.memo(new File(a.arg))) {
                    List<File> files = new ArrayList<>();
                    for (String p : a.arg.split("\n")) files.add(new File(p));
                    playFiles(files);
                } else if (Capture.play(new File(a.arg), ended) < 0) {
                    flash("לא הצלחתי להשמיע את ההקלטה");
                } else {
                    stopSpeech.setVisibility(View.VISIBLE); // כפתור העצירה העליון עוצר גם את ההשמעה
                }
                break;
            case LOCATE:
                locate();
                break;
            case CITY:
                int idx = Integer.parseInt(a.arg);
                Prefs.setCity(this, idx);
                Shabbat.apply(this); // זמני מצב שבת לפי העיר החדשה
                MacroRunner.apply(this);
                core.deliver(new Assistant.Reply("מעכשיו זמני היום לפי " + Zmanim.city(idx).name + "."));
                break;
            default:
                break;
        }
    }

    // ---------- הרשאות לפי דרישה ----------

    private String retryAfterPermit;

    /** arg = "הרשאה,הרשאה|בקשה". מבקש את ההרשאה, ואחרי אישור שולח את הבקשה שוב. */
    private void permit(String arg) {
        int bar = arg.indexOf('|');
        String[] perms = arg.substring(0, bar).split(",");
        retryAfterPermit = arg.substring(bar + 1);
        if (Build.VERSION.SDK_INT < 23) return;
        requestPermissions(perms, 10);
    }

    private boolean has(String perm) {
        return Build.VERSION.SDK_INT < 23 || checkSelfPermission(perm) == PackageManager.PERMISSION_GRANTED;
    }

    private void deniedReply() {
        Assistant.Reply r = new Assistant.Reply("בלי ההרשאה אי אפשר לעשות את זה. אפשר לאשר אותה בהגדרות האפליקציה > הרשאות.");
        r.error = true;
        Intent details = new Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", getPackageName(), null));
        r.act(Assistant.Action.Kind.INTENT, "פתח הגדרות", details.toUri(Intent.URI_INTENT_SCHEME));
        core.deliver(r);
    }

    // ---------- מצלמה ----------

    private String pendingPhoto;
    private android.media.MediaActionSound shutter;

    /** arg = "front|שניות". */
    private void photo(final String arg) {
        if (!has(Manifest.permission.CAMERA)) {
            pendingPhoto = arg;
            requestPermissions(new String[]{Manifest.permission.CAMERA}, 11);
            return;
        }
        int bar = arg.indexOf('|');
        final boolean front = arg.substring(0, bar).equals("front");
        int delay = Integer.parseInt(arg.substring(bar + 1));
        if (delay > 0) {
            // ספירה לאחור על המסך
            for (int s = delay; s >= 1; s--) {
                final int left = s;
                feed.postDelayed(new Runnable() {
                    @Override public void run() { flash(String.valueOf(left)); }
                }, (delay - s) * 1000L);
            }
        }
        feed.postDelayed(new Runnable() {
            @Override public void run() { shoot(front); }
        }, delay * 1000L + (delay == 0 && core.speaker.isSpeaking() ? 600 : 0));
    }

    private void shoot(boolean front) {
        if (Device.torchIsOn()) Device.torch(this, false); // המצלמה והפנס לא עובדים יחד
        Capture.photo(this, front, new Capture.Done() {
            @Override public void done(File f, String error) {
                if (f == null) {
                    Assistant.Reply r = new Assistant.Reply(error);
                    r.error = true;
                    core.deliver(r);
                    return;
                }
                try {
                    if (shutter == null) shutter = new android.media.MediaActionSound();
                    shutter.play(android.media.MediaActionSound.SHUTTER_CLICK);
                } catch (Throwable ignored) {
                }
                Assistant.Reply r = new Assistant.Reply(f.getAbsolutePath());
                r.title = "צולם";
                r.speech = "צילמתי";
                r.act(Assistant.Action.Kind.VIEW, "הצג", f.getAbsolutePath())
                        .act(Assistant.Action.Kind.ASK, "צלם שוב", "צלם תמונה");
                core.deliver(r);
            }
        });
    }

    private void view(final File f) {
        if (!f.isFile()) {
            flash("הקובץ לא נמצא");
            return;
        }
        // קובץ תמלול נפתח קודם כתמונה (בגלריה, "ללא תמונה ממוזערת" - צילומים 16-18)
        if (f.getName().endsWith(".txt")) {
            viewText(f);
            return;
        }
        // צילום/הקלטה של העוזר, או קובץ שנמצא בחיפוש ("פתח את הקובץ...") - הסוג לפי הסיומת
        String m = FileFinder.mime(f.getName());
        final String mime = f.getName().endsWith(".m4a") ? "audio/mp4" : "*/*".equals(m) && f.getName().matches("(?i).*\\.jpe?g$") ? "image/jpeg" : m;
        if (Build.VERSION.SDK_INT < 24) {
            openUri(Uri.fromFile(f), mime, f);
            return;
        }
        Capture.contentUri(this, f, mime, new Capture.OnUri() {
            @Override public void uri(Uri u) {
                if (u == null) {
                    flash("נשמר ב: " + f.getAbsolutePath());
                    return;
                }
                openUri(u, mime, f);
            }
        });
    }

    /** פתיחה באפליקציה שמתאימה לסוג; אם הסוג לא ידוע או שאין אפליקציה - תפריט בחירה מכל האפליקציות. */
    private void openUri(Uri u, String mime, File f) {
        Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(u, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
        boolean known = !"*/*".equals(mime) && getPackageManager().resolveActivity(i, 0) != null;
        try {
            startActivity(known ? i : Intent.createChooser(i, "פתיחת " + f.getName()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
        } catch (Throwable t) {
            flash("אין אפליקציה שפותחת את הקובץ " + f.getName());
        }
    }

    /** קובץ טקסט: באפליקציה שמציגה טקסט אם יש, ואם אין - בחלון בתוך העוזר. */
    private void viewText(final File f) {
        if (Build.VERSION.SDK_INT < 24) {
            Intent i = new Intent(Intent.ACTION_VIEW).setDataAndType(Uri.fromFile(f), "text/plain")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            if (getPackageManager().resolveActivity(i, 0) != null && startSafe(i)) return;
            showText(f);
            return;
        }
        Capture.contentUri(this, f, "text/plain", new Capture.OnUri() {
            @Override public void uri(Uri u) {
                Intent i = u == null ? null : new Intent(Intent.ACTION_VIEW).setDataAndType(u, "text/plain")
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                if (i != null && getPackageManager().resolveActivity(i, 0) != null && startSafe(i)) return;
                showText(f);
            }
        });
    }

    private void showText(File f) {
        try {
            String t = Files.readUtf8(f);
            ui.message(f.getName().replaceFirst("\\.txt$", ""), t.length() > 20000 ? t.substring(0, 20000) + "…" : t);
        } catch (Throwable e) {
            flash("לא הצלחתי לקרוא את הקובץ: " + Files.why(e));
        }
    }

    // ---------- הקלטה קולית ----------

    private void startMemo() {
        if (!has(Manifest.permission.RECORD_AUDIO)) {
            permit(Manifest.permission.RECORD_AUDIO + "|תקליט");
            return;
        }
        if (core.recognizer.isRecording()) core.recognizer.stop();
        core.speaker.stop();
        Capture.stopPlay();
        String err = Capture.startMemo(this);
        if (err != null) {
            Assistant.Reply r = new Assistant.Reply(err);
            r.error = true;
            core.deliver(r);
            return;
        }
        Files.log("הקלטה קולית התחילה");
        mic.setImageResource(R.drawable.ic_stop);
    }

    private static boolean within(View v, View parent) {
        if (parent == null) return false;
        for (android.view.ViewParent p = v.getParent(); p != null; p = p.getParent()) if (p == parent) return true;
        return false;
    }

    /** a מתחת ל-b במסך (ולא חזרה למעלה, למשל להצעה בשורה אחרת). */
    private static boolean below(View a, View b) {
        int[] la = new int[2], lb = new int[2];
        a.getLocationOnScreen(la);
        b.getLocationOnScreen(lb);
        return la[1] > lb[1];
    }

    /** פותח מסך של אפליקציה אחרת. שיר או רשימה בנגן - נרשמים, כדי שאפשר יהיה לעצור מכאן. */
    boolean launch(Intent i) {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        try {
            startActivity(i);
        } catch (Throwable t) {
            Files.log("פתיחה נכשלה: " + t);
            return false;
        }
        String what = i.getStringExtra(NowPlaying.EXTRA_TITLE);
        if (what != null && i.getPackage() != null) NowPlaying.opened(this, i.getPackage(), what, Playlists.listType(i.getType()));
        return true;
    }

    /** שיר או רשימה בתוך העוזר, עם הנגן שמעל שורת הכתיבה. */
    void playFiles(List<File> files) {
        if (Capture.playList(files, 0, null) < 0) flash(files.size() == 1 ? "לא הצלחתי להשמיע את השיר" : "לא הצלחתי להשמיע את השירים");
    }

    // ---------- הנגן שמעל שורת הכתיבה ----------

    private LinearLayout player;
    private TextView playerName, playerToggle, playerStop;

    private View buildPlayer() {
        player = ui.column();
        player.setVisibility(View.GONE);
        playerName = ui.text("", 13, ui.onSurface, true);
        playerName.setSingleLine(true);
        playerName.setEllipsize(android.text.TextUtils.TruncateAt.END);
        playerName.setPadding(ui.dp(8), 0, ui.dp(8), ui.dp(2));
        player.addView(playerName);
        LinearLayout row = ui.row();
        playerStop = playerButton("עצור", NowPlaying.STOP);
        playerToggle = playerButton("השהה", NowPlaying.TOGGLE);
        row.addView(playerStop, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        row.addView(playerToggle, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 6, 0, 6, 0));
        row.addView(playerButton("הבא", NowPlaying.NEXT), Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        player.addView(row);
        player.setPadding(0, 0, 0, ui.dp(6));
        return player;
    }

    private TextView playerButton(String label, final String act) {
        TextView v = ui.tonal(label);
        v.setPadding(ui.dp(6), ui.dp(5), ui.dp(6), ui.dp(5));
        v.setMinHeight(ui.dp(showKeyUi() ? 32 : 44));
        v.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View x) { NowPlaying.act(MainActivity.this, act); }
        });
        return v;
    }

    private final Runnable drawPlayer = new Runnable() {
        @Override public void run() {
            boolean on = NowPlaying.state() != NowPlaying.NONE;
            if (!on) {
                if (player.getVisibility() == View.GONE) return;
                boolean had = player.hasFocus();
                player.setVisibility(View.GONE);
                if (had) (showKeyUi() ? input : mic).requestFocus();
                return;
            }
            playerName.setText("♪ " + NowPlaying.line());
            playerToggle.setText(NowPlaying.paused() ? "המשך" : "השהה");
            player.setVisibility(View.VISIBLE);
            // חזרה לעוזר באמצע שיר, במקשים: "עצור" כבר מסומן
            if (back && showKeyUi() && input.length() == 0 && !playerStop.hasFocus()) {
                // אחרי נגיעה במסך רק כפתור כזה מקבל מיקוד; מיד אחר כך חוזרים, כדי שנגיעה אחת תלחץ ולא רק תסמן
                playerStop.setFocusableInTouchMode(true);
                playerStop.requestFocus();
                playerStop.setFocusableInTouchMode(false);
            }
        }
    };
    /** המסך חזר עכשיו לחזית. */
    private boolean back;

    /** ✱ בזמן שיר של העוזר: השיר מושהה בזמן ההקשבה (כדי שאפשר יהיה לבקש "השיר הבא"), ולא נעצר. */
    private boolean songPausedForMic;

    private boolean micOverSong() {
        if (!songPlaying() || core.speaker.isSpeaking() || Capture.isRecording()) return false;
        if (Capture.pause()) songPausedForMic = true;
        toggleMic();
        return true;
    }

    /** אחרי ההקשבה: השיר שהושהה ממשיך, אלא אם הבקשה עצמה עסקה בשיר (הבא / עצור / השהה / שיר אחר). */
    private void resumeSongAfterMic(Assistant.Reply r) {
        if (!songPausedForMic) return;
        songPausedForMic = false;
        if (r == null) {
            Capture.resume();
            return;
        }
        for (Assistant.Action a : r.actions) if (a.kind == Assistant.Action.Kind.PLAY) return;
        // התשובה מוקראת: השיר ממשיך אחרי ההקראה (onSpeechDone), לא עליה
        resumeSongPending = true;
        input.postDelayed(new Runnable() {
            @Override public void run() {
                if (resumeSongPending && !core.speaker.isSpeaking()) {
                    resumeSongPending = false;
                    Capture.resume();
                }
            }
        }, 1500);
    }

    private boolean resumeSongPending;

    /** חזור נלחץ בזמן הקשבה: הטקסט הסופי שיגיע נזרק. */
    private boolean backCancelled;

    /** שיר שמתנגן עכשיו (לא מושהה): שיר מושהה לא נעצר מכל לחיצה. */
    private static boolean songPlaying() {
        return Capture.isPlaying() && !Capture.isPaused();
    }

    /** המשתמש עצר את ההקראה בלחיצה: לא פותחים אחריה הקשבה אוטומטית. */
    private void userStopSpeech() {
        listenAfterSpeech = false;
        listenWhenIdle = false;
        core.speaker.stop();
    }

    private void stopPlayback() {
        Capture.stopPlay();
        if (!core.speaker.isSpeaking()) stopSpeech.setVisibility(View.GONE);
    }

    private void stopMemo() {
        if (!Capture.isRecording()) {
            flash("אין הקלטה פעילה");
            return;
        }
        long sec = Capture.recordingSeconds();
        File f = Capture.stopMemo();
        mic.setImageResource(R.drawable.ic_mic);
        Assistant.Reply r;
        if (f == null) {
            r = new Assistant.Reply("ההקלטה הייתה קצרה מדי ולא נשמרה.");
            r.error = true;
        } else {
            r = new Assistant.Reply(f.getName().replace(".m4a", "").replace('_', ' '));
            r.title = "ההקלטה נשמרה (" + Capture.duration(sec) + ")";
            r.speech = "ההקלטה נשמרה";
            r.act(Assistant.Action.Kind.PLAY, "השמע", f.getAbsolutePath())
                    .act(Assistant.Action.Kind.PLAY, "עצור", "")
                    .act(Assistant.Action.Kind.ASK, "כל ההקלטות", "ההקלטות שלי");
        }
        core.deliver(r);
    }

    // ---------- מיקום ----------

    private void locate() {
        if (!has(Manifest.permission.ACCESS_FINE_LOCATION)) {
            permit(Manifest.permission.ACCESS_FINE_LOCATION + "|איפה אני");
            return;
        }
        final Context app = getApplicationContext();
        android.location.Location last = null;
        try {
            last = Phone.lastLocation(app);
        } catch (Throwable ignored) {
        }
        if (last != null && System.currentTimeMillis() - last.getTime() < 5 * 60 * 1000L) {
            core.deliver(Assistant.locationReply(app, last));
            return;
        }
        final android.location.Location old = last;
        if (!Phone.gpsEnabled(app)) {
            Assistant.Reply r = old != null ? Assistant.locationReply(app, old) : Assistant.locationReply(app, null);
            if (old != null) r.text += "\n(ה-GPS כבוי - זה המיקום הידוע האחרון)";
            core.deliver(r);
            return;
        }
        try {
            Phone.requestLocation(app, new Phone.OnLocation() {
                @Override public void done(android.location.Location l) {
                    core.deliver(Assistant.locationReply(app, l != null ? l : old));
                }
            });
        } catch (Throwable t) {
            core.deliver(Assistant.locationReply(app, old));
        }
    }

    /** שומר טקסט כקובץ בתיקיית ההורדות (או בתיקיית העוזר, אם אין גישה). */
    private void saveTextFile(String text) {
        String name = "רשימת קניות " + new java.text.SimpleDateFormat("yyyy-MM-dd HH-mm", java.util.Locale.ROOT)
                .format(new java.util.Date()) + ".txt";
        File[] dirs = {
                android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS),
                Files.dataDir(this)};
        for (File d : dirs) {
            try {
                if (d == null || (!d.isDirectory() && !d.mkdirs())) continue;
                File f = new File(d, name);
                Files.writeUtf8(f, text + "\n", false);
                core.deliver(new Assistant.Reply("נשמר בקובץ:\n" + f.getAbsolutePath()));
                return;
            } catch (Throwable ignored) {
                // ננסה את התיקייה הבאה
            }
        }
        flash("לא הצלחתי לשמור את הקובץ");
    }

    private int shownClearGen = -1;

    /** בונה את רצף השיחה מחדש מההיסטוריה (אחרי ניקוי). */
    /** פעם אחת אחרי קריסה: כרטיס עם שליחת היומן. */
    private void showCrashCard() {
        Prefs.setCrashShown(this, Prefs.crashAt(this));
        final LinearLayout card = ui.card(ui.errorContainer);
        TextView t = ui.text("האפליקציה נסגרה בגלל שגיאה", 18, ui.onErrorContainer, true);
        t.setPadding(0, 0, 0, ui.dp(4));
        card.addView(t);
        card.addView(ui.text("הפרטים נשמרו ביומן התקלות. שליחת היומן תעזור לתקן את הבעיה.", 16, ui.onErrorContainer, false));
        TextView share = ui.filled("שליחת היומן");
        share.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { SettingsActivity.shareLog(MainActivity.this, ui); }
        });
        TextView close = ui.tonal("סגירה");
        close.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) {
                feed.removeView(card);
                updateEmpty();
                mic.requestFocus();
            }
        });
        LinearLayout actions = ui.pair(close, share); // סגירה מימין, שליחה משמאל
        actions.setPadding(0, ui.dp(12), 0, 0);
        card.addView(actions, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        feed.addView(card, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 10, 24, 2));
        updateEmpty();
    }

    private void rebuildFeed() {
        shownClearGen = core.clearGen;
        while (feed.getChildCount() > 1) feed.removeViewAt(1);
        searchNote = null;
        lastCard = null;
        for (Core.Entry e : core.history) {
            if (e.user != null) addUser(e.user);
            else addReply(e.reply, false);
        }
        updateEmpty();
        scrollToEnd();
    }

    /** arg = "זמן במילישניות|תווית". דרך אפליקציית השעון; אם אין - תזכורת במקום. */
    private void setAlarm(String arg) {
        Intent i = alarmIntent(arg);
        String label = i.getStringExtra(android.provider.AlarmClock.EXTRA_MESSAGE);
        if (!startSafe(i)) fallbackReminder(Long.parseLong(arg.split("\\|", 3)[0]), label != null ? label : "שעון מעורר");
    }

    /** arg = "זמן|תווית|ימים". */
    static Intent alarmIntent(String arg) {
        String[] parts = arg.split("\\|", 3);
        String label = parts.length > 1 ? parts[1] : "";
        ArrayList<Integer> days = new ArrayList<>();
        if (parts.length > 2) for (String d : parts[2].split(",")) if (d.matches("[1-7]")) days.add(Integer.parseInt(d));
        java.util.Calendar c = java.util.Calendar.getInstance();
        c.setTimeInMillis(Long.parseLong(parts[0]));
        Intent i = new Intent(android.provider.AlarmClock.ACTION_SET_ALARM)
                .putExtra(android.provider.AlarmClock.EXTRA_HOUR, c.get(java.util.Calendar.HOUR_OF_DAY))
                .putExtra(android.provider.AlarmClock.EXTRA_MINUTES, c.get(java.util.Calendar.MINUTE))
                .putExtra(android.provider.AlarmClock.EXTRA_SKIP_UI, true);
        if (label.length() > 0) i.putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, label);
        if (!days.isEmpty()) i.putIntegerArrayListExtra(android.provider.AlarmClock.EXTRA_DAYS, days);
        return i;
    }

    /** arg = "שניות|תווית". */
    private void setTimer(String arg) {
        int bar = arg.indexOf('|');
        int sec = Integer.parseInt(arg.substring(0, bar));
        // טיימר משלנו (כמו תזכורת), ולא של אפליקציית השעון: ב-Qin הצפצוף שלה בסיום לא נעצר בשום מקש.
        // בסיום - התראה אחת והעוזר אומר "הטיימר הסתיים"; אפשר לבטל ב"מה התזכורות".
        try {
            Reminders.add(this, System.currentTimeMillis() + sec * 1000L, "הטיימר הסתיים");
        } catch (Throwable t) {
            flash("לא הצלחתי להפעיל טיימר: " + Files.why(t));
        }
    }

    private boolean startSafe(Intent i) {
        if (i.resolveActivity(getPackageManager()) == null) return false;
        try {
            startActivity(i);
            return true;
        } catch (Throwable t) {
            Files.log("פתיחת השעון נכשלה: " + t);
            return false;
        }
    }

    private void fallbackReminder(long at, String text) {
        try {
            Reminders.add(this, at, text);
            flash("אין אפליקציית שעון מתאימה - נקבעה תזכורת במקום");
        } catch (Throwable t) {
            flash("לא הצלחתי לקבוע: " + Files.why(t));
        }
    }

    /** arg = "מספר|טקסט": פותח את אפליקציית ההודעות עם הטקסט מוכן. */
    private void openSms(String arg) {
        int bar = arg.indexOf('|');
        Intent i = new Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + Uri.encode(arg.substring(0, bar))))
                .putExtra("sms_body", arg.substring(bar + 1));
        if (!startSafe(i)) flash("אין אפליקציית הודעות");
    }

    private void call(String number) {
        boolean speaker = number.endsWith(Assistant.SPEAKER);
        if (speaker) number = number.substring(0, number.length() - Assistant.SPEAKER.length());
        boolean can = Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        Intent i = new Intent(can ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)));
        if (speaker) i.putExtra("android.telecom.extra.START_CALL_WITH_SPEAKERPHONE", true);
        try {
            startActivity(i);
            if (speaker && can) speakerOn();
        } catch (Throwable t) {
            flash("לא ניתן לחייג: " + Files.why(t));
        }
    }

    /** מעביר את השיחה לרמקול: בגרסאות ישנות התוספת לחיוג לא קיימת, אז מדליקים את הרמקול אחרי שהשיחה מתחילה. */
    private void speakerOn() {
        final android.media.AudioManager am = (android.media.AudioManager) getSystemService(AUDIO_SERVICE);
        if (am == null) return;
        Runnable on = new Runnable() {
            @Override public void run() {
                try {
                    if (am.getMode() == android.media.AudioManager.MODE_IN_CALL && !am.isSpeakerphoneOn()) {
                        am.setSpeakerphoneOn(true);
                        Files.log("שיחה: הרמקול הודלק");
                    }
                } catch (Throwable t) {
                    Files.log("שיחה: הדלקת רמקול נכשלה: " + t);
                }
            }
        };
        View v = getWindow().getDecorView();
        v.postDelayed(on, 1500);
        v.postDelayed(on, 3500);
        v.postDelayed(on, 6000);
    }

    /** הודעה קצרה בשורת המצב, שנעלמת אחרי רגע. */
    /** מחזיר בקשה לשדה ההקלדה (הסמן בסוף) כדי לתקן אותה ולשלוח שוב. focus - גם להעביר את המיקוד ולפתוח מקלדת. */
    private void editRequest(String text, boolean focus) {
        if (text == null) return;
        input.setText(text);
        input.setSelection(input.length());
        if (!focus) return;
        input.requestFocus();
        try {
            android.view.inputmethod.InputMethodManager im =
                    (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
            if (im != null) im.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
        } catch (Throwable ignored) {
        }
    }

    /** מה שנשמע בבקשה האחרונה בקול: # (בשדה ריק) מחזיר אותו לשדה לתיקון, במקום לפתוח את ההגדרות. מתאפס בבקשה הבאה, ואחרי EDIT_MS. */
    private String editOffer;
    private static final long EDIT_MS = 2 * 60 * 1000L;
    private TextView keysHint;
    private final Runnable editOver = new Runnable() {
        @Override public void run() { offerEdit(null); }
    };

    /** null = # חוזר לפתוח את ההגדרות. שורת המקשים אומרת תמיד מה # עושה עכשיו. */
    private void offerEdit(String heard) {
        editOffer = heard;
        feed.removeCallbacks(editOver);
        if (heard != null) feed.postDelayed(editOver, EDIT_MS);
        if (keysHint != null) keysHint.setText(heard != null ? "✱ דיבור   ·   # תיקון ההכתבה" : KEYS);
    }

    private static final String KEYS = "✱ דיבור   ·   # הגדרות";

    /**
     * # לחוץ, ועוד לא שוחרר. ב-Qin המערכת לוקחת לעצמה את הלחיצה הארוכה על #, ואז לא פותחים כלום מתחתיה.
     * עד 27.12.2026 # פתחה את הספרים. המשתמש: "אפשר להסיר את הקיצור במקש סולמית וכפתור המעבר לספרים, יש אפליקצייה נפרדת לזה".
     */
    private boolean poundHeld;

    /** # = הגדרות. false = לטפל כרגיל (עריכה אחרי "לא הבנתי", עצירת הקראה או שיר). */
    private boolean pound(KeyEvent e) {
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                if (editOffer != null || core.speaker.isSpeaking() || songPlaying()) return false;
                poundHeld = true;
            } else if (poundHeld) {
                poundHeld = false;
                openSettings();
            }
            return true;
        }
        if (!poundHeld) return false;
        poundHeld = false;
        if (!e.isCanceled()) poundKey(); // המערכת לקחה את הלחיצה הארוכה לעצמה: לא פותחים כלום מתחתיה
        return true;
    }

    private void poundKey() {
        if (editOffer != null) {
            String t = editOffer;
            offerEdit(null);
            Files.log("# לתיקון ההכתבה");
            missHeard = t; // אם התיקון יובן - להציע לזכור אותו
            editRequest(t, true);
        } else {
            openSettings();
        }
    }

    private boolean ttsHelpShown;

    /** אין מנוע הקראה עברי: מה להתקין, וכפתור שפותח את הגדרות ההקראה של המערכת. */
    private void showTtsHelp() {
        ui.confirm("אין קול עברי להקראה", Speaker.installHelp(!core.speaker.available()), "הגדרות הקראה", "סגור", new Runnable() {
            @Override public void run() {
                try {
                    startActivity(new Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (Throwable t) {
                    try {
                        startActivity(new Intent(android.provider.Settings.ACTION_SETTINGS));
                    } catch (Throwable ignored) {
                        flash("לא הצלחתי לפתוח את ההגדרות.");
                    }
                }
            }
        }, null);
    }

    void flash(final String msg) {
        status.setText(msg);
        status.setVisibility(View.VISIBLE);
        status.postDelayed(new Runnable() {
            @Override public void run() { onStatus(core.status()); }
        }, 2500);
    }

    // ---------- הכתבה ----------

    /** efrul-port: design - כפתור המקלדת בגלולה בזמן הקשבה: עוצרים, ומה שנשמע עד עכשיו נכנס לשדה לעריכה. */
    private void typeInstead() {
        listenAfterSpeech = false;
        listenWhenIdle = false;
        if (core.recognizer.isRecording()) core.recognizer.stop();
        else if (recState != Recognizer.State.PROCESSING) dock.takeTypeInstead(); // לא יגיע טקסט סופי
        input.requestFocus();
    }

    private void toggleMic() {
        listenAfterSpeech = false; // לחיצה ידנית גוברת על ההאזנה האוטומטית
        listenWhenIdle = false;
        if (Capture.isRecording()) {
            stopMemo(); // בזמן הקלטה קולית המיקרופון / ✱ עוצרים אותה
            return;
        }
        Recognizer rec = core.recognizer;
        if (rec.isRecording()) {
            rec.stop();
            return;
        }
        if (rec.isBusy()) return;
        // גם כשהמודל עוד נטען או שוחרר: ההקשבה מתחילה מיד, והמודל נטען בזמן שמדברים.
        // רק ברגע הראשון אחרי הפתיחה (לפני שהמודל הוגדר) - מחכים להגדרה, זה קצר מאוד.
        if (!rec.hasModel() && ModelImport.missing(this)) { // efrul-port: lite - אין מודל: הסבר והצעת ייבוא במקום לחכות
            core.deliver(ModelImport.info(this, null));
            return;
        }
        if (!rec.hasModel()) {
            String s = core.status();
            flash(s.length() > 0 ? s : "מכין את ההכתבה...");
            core.whenCanListen(new Runnable() {
                @Override public void run() {
                    if (!isFinishing() && !core.recognizer.isRecording() && !core.recognizer.isBusy()) toggleMic();
                }
            });
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
            return;
        }
        core.speaker.stop();
        input.setText("");
        // בהכתבה - תמיד ההפסקה הארוכה: עוצרים לחשוב באמצע משפט, וזה לא אמור לחתוך
        rec.setPause(core.assistant.inDict() ? Prefs.dictPause(this) : Prefs.PAUSES[Prefs.pause(this)]);
        rec.start(Prefs.beep(this));
    }

    @Override public void onRecognizerState(Recognizer.State s) {
        recState = s;
        if (s == Recognizer.State.STARTING || s == Recognizer.State.LISTENING || s == Recognizer.State.PROCESSING) {
            input.removeCallbacks(suggestTask);
            hideSuggestions();
        }
        if (s == Recognizer.State.IDLE && listenWhenIdle) {
            listenWhenIdle = false;
            feed.post(new Runnable() {
                @Override public void run() {
                    if (foreground && core.assistant.wantsListen() && !core.recognizer.isRecording()) toggleMic();
                }
            });
        }
        // הלחיצה נקלטה והמיקרופון עוד נפתח: המסך מגיב מיד, ולחיצה נוספת מבטלת (23.12.2026: "כוכבית הפסיק להפעיל לי את ההכתבה")
        boolean starting = s == Recognizer.State.STARTING;
        boolean listening = s == Recognizer.State.LISTENING || starting;
        boolean processing = s == Recognizer.State.PROCESSING;
        mic.setImageResource(listening || Capture.isRecording() ? R.drawable.ic_stop : R.drawable.ic_mic);
        mic.setBackgroundDrawable(listening
                ? ui.states(ui.error, ui.surface, 28)
                : ui.states(ui.primary, ui.onPrimary, 28));
        mic.setColorFilter(listening ? ui.surface : ui.onPrimary, android.graphics.PorterDuff.Mode.SRC_IN);
        mic.setContentDescription(listening ? "עצור הקשבה" : "דיבור");
        if (listening) {
            AlphaAnimation pulse = new AlphaAnimation(1f, 0.55f);
            pulse.setDuration(650);
            pulse.setRepeatMode(Animation.REVERSE);
            pulse.setRepeatCount(Animation.INFINITE);
            mic.startAnimation(pulse);
            input.setHint(starting ? core.recognizer.startingText() : "מקשיב... דבר עכשיו");
            onLevel(0f);
            level.setVisibility(View.VISIBLE);
        } else {
            level.setVisibility(View.INVISIBLE);
            mic.clearAnimation();
            input.setHint(processing ? "מעבד..." : idleHint());
        }
        // תמלול חלקי מוצג בצבע מעומעם עד שמגיע הטקסט הסופי
        if (foreground && (listening || processing || keeping)) keepScreen(); // גם בקשה בלי מגע (מילת ההפעלה) היא שימוש
        input.setTextColor(listening || processing ? ui.onSurfaceVariant : ui.onSurface);
        if (listening || processing) {
            // המודל עוד נטען: ההקלטה כבר רצה, והזיהוי יתחיל כשיהיה מוכן
            boolean ready = core.recognizer.isLoaded();
            String st = starting ? core.recognizer.startingText() : listening ? (ready ? "מקשיב..." : "שומע אותך, מכין את ההכתבה...")
                    : (ready ? "מעבד את הדיבור..." : "מכין את ההכתבה...");
            if (dock != null) { // efrul-port: design - המצב מוצג בתוך הגלולה, לא בשורה נוספת
                dock.state(listening, processing, st);
                // הודעה קודמת לא נשארת תלויה; תזכורת מצב רשימה/הכתבה כן
                if (!core.assistant.inList() && !core.assistant.naming()) status.setVisibility(View.GONE);
            } else {
                status.setText(st);
                status.setVisibility(View.VISIBLE);
            }
        } else {
            if (dock != null) dock.state(false, false, null); // efrul-port: design
            onStatus(core.status());
        }
    }

    @Override public void onLevel(float v) {
        if (dock != null) dock.level(v); // efrul-port: design
        if (level == null) return;
        // מתמלא מימין (עברית); מינימום קטן כדי שהפס ייראה גם בשקט
        level.setPivotX(level.getWidth());
        level.setScaleX(0.03f + 0.97f * Math.max(0f, Math.min(1f, v)));
    }

    /** תמלול חלקי חי בזמן הדיבור (מתחלף בטקסט הסופי ב-onFinal). */
    @Override public void onPartial(String text) {
        if (dock != null) dock.partial(text); // efrul-port: design
        if (text.equals(input.getText().toString())) return;
        input.setText(text);
        input.setSelection(input.length());
    }

    @Override public void onFinal(String text) {
        input.setTextColor(ui.onSurface);
        if (backCancelled) {
            backCancelled = false;
            if (dock != null) dock.takeTypeInstead();
            resumeSongAfterMic(null);
            input.setText("");
            return;
        }
        if (dock != null && dock.takeTypeInstead()) { // efrul-port: design - "הקלדה" בזמן הקשבה: לשדה, בלי לשלוח
            input.setText(text.trim());
            input.setSelection(input.length());
            input.requestFocus();
            return;
        }
        if (text.trim().length() == 0) {
            resumeSongAfterMic(null);
            input.setText("");
            // תשובה לשאלת אישור ("להתקשר ל...?") שלא נשמעה: מקשיבים פעם נוספת לבד (מהיומן: "כן" זוהה כריק)
            if (!emptyRetried && core.assistant.wantsListen()) {
                emptyRetried = true;
                Files.log("הכתבה ריקה בזמן שאלה - מקשיב שוב");
                flash("לא שמעתי. אפשר לענות שוב.");
                listenAgain();
                return;
            }
            flash("לא נשמע דיבור. אפשר לנסות שוב.");
            return;
        }
        emptyRetried = false;
        if (Prefs.autoSend(this) || core.assistant.inList()) { // במצב רשימה/הכתבה - תמיד ישר
            submit(text, true);
        } else {
            resumeSongAfterMic(null);
            input.setText(text);
            input.setSelection(input.length());
            input.requestFocus();
        }
    }

    /**
     * שגיאה בהכתבה (טעינה, מיקרופון, זיהוי): כרטיס שנשאר בשיחה עם "נסה שוב", ולא רק הודעה
     * שנעלמת אחרי 2.5 שניות בשורת המצב (קל לפספס, במיוחד כשמדברים ולא מסתכלים על המסך).
     */
    @Override public void onError(String message) {
        resumeSongAfterMic(null);
        flash(message);
        if (isFinishing()) return;
        Assistant.Reply r = new Assistant.Reply(message);
        r.error = true;
        r.speech = ""; // שגיאה מוצגת, לא מוקראת (ההקראה הייתה מפריעה לניסיון החוזר)
        r.act(Assistant.Action.Kind.LISTEN, "נסה שוב", null);
        core.deliver(r);
    }

    @Override public void onStatus(String s) {
        if (recState == Recognizer.State.STARTING || recState == Recognizer.State.LISTENING || recState == Recognizer.State.PROCESSING) return;
        // תזכורת קבועה שאנחנו במצב הכתבה/רשימה, ואיך יוצאים ממנו
        if ((s == null || s.length() == 0) && core.assistant.inList()) {
            s = core.assistant.inDict() ? "מצב הכתבה פעיל · \"עצור הכתבה\" או חזור = שמירה ויציאה"
                    : "מצב רשימה פעיל · \"סיים\" או חזור = שמירה ויציאה";
        } else if ((s == null || s.length() == 0) && core.assistant.naming()) {
            s = "מחכה לשם לפקודה · אמור את השם, או \"ביטול\" / חזור";
        }
        status.setText(s);
        status.setVisibility(s == null || s.length() == 0 ? View.GONE : View.VISIBLE);
    }

    @Override public void onSpeechDone() {
        if (resumeSongPending) {
            resumeSongPending = false;
            Capture.resume();
        }
        if (!Capture.isPlaying() || Capture.music()) stopSpeech.setVisibility(View.GONE);
        if (listenAfterSpeech) {
            listenAfterSpeech = false;
            // רק אם עדיין מחכים לתשובה (ולא, למשל, המשתמש כבר לחץ אישור).
            // רגע קצר אחרי ההקראה: אחרת המיקרופון נפתח כשהרמקול עוד מסיים, ותחילת התשובה ("כן") הולכת לאיבוד
            feed.postDelayed(new Runnable() {
                @Override public void run() {
                    if (!isFinishing() && core.assistant.wantsListen()) listenAgain();
                }
            }, 350);
        }
    }

    /**
     * הקשבה חוזרת אוטומטית (מצב רשימה/הכתבה, שאלת אישור). התשובה מגיעה לפעמים כשהמזהה עוד מסיים
     * את הסבב הקודם (busy) - אז toggleMic היה מתעלם בשקט וההכתבה נעצרת. מחכים ל-IDLE.
     */
    private void listenAgain() {
        if (!foreground || isFinishing()) return; // לא פותחים הקשבה כשהעוזר לא מוצג
        Recognizer rec = core.recognizer;
        if (rec.isRecording()) return;
        if (rec.isBusy()) {
            listenWhenIdle = true;
            return;
        }
        toggleMic();
    }

    // ---------- מקשים ----------

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (foreground && e.getAction() == KeyEvent.ACTION_DOWN) onUserInteraction(); // גם מקש שלא ממשיך הלאה
        if (Keys.held(e)) return true;
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (code == KeyEvent.KEYCODE_POUND && !(input.hasFocus() && input.length() > 0 && !poundHeld) && pound(e)) return true;
        if (!down && code == swallowUp) {
            swallowUp = -1;
            return true;
        }
        if (!down) return super.dispatchKeyEvent(e);
        boolean volume = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE;
        // # אחרי "לא הבנתי": עריכה בהקלדה מכל מקום במסך (לא רק כשעומדים על הכפתור), גם באמצע ההקראה
        if (code == KeyEvent.KEYCODE_POUND && editOffer != null && !(input.hasFocus() && input.length() > 0)) {
            if (e.getRepeatCount() == 0) {
                userStopSpeech();
                poundKey();
            }
            swallowUp = code;
            return true;
        }
        // ✱ / מקש החיפוש בזמן שיר (בלי הקראה): השיר מושהה ומקשיבים - "השיר הבא", "עצור"
        if ((code == KeyEvent.KEYCODE_STAR || code == KeyEvent.KEYCODE_SEARCH || code == 231) && e.getRepeatCount() == 0
                && !(input.hasFocus() && input.length() > 0) && micOverSong()) {
            swallowUp = code;
            return true;
        }
        // כל מקש בזמן הקראה או השמעת הקלטה - עוצר אותה (והלחיצה לא עושה שום דבר אחר). שיר לא נעצר: יש לו נגן,
        // והדרך לכפתור "השיר הבא" הייתה עוצרת אותו (23.12.2026: "אין שיר נוסף ברשימה" ברשימה של 44)
        if ((core.speaker.isSpeaking() || songPlaying() && !Capture.music()) && !volume && e.getRepeatCount() == 0) {
            userStopSpeech(); // עצירה ידנית: לא פותחים אחריה הקשבה לבד
            stopPlayback();
            swallowUp = code;
            return true;
        }
        boolean fieldBusy = input.hasFocus() && input.length() > 0;
        switch (code) {
            case KeyEvent.KEYCODE_STAR:
                if (fieldBusy) break;
                // fall through
            case KeyEvent.KEYCODE_HEADSETHOOK:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_SEARCH:
            case 231: // KEYCODE_VOICE_ASSIST
                if (e.getRepeatCount() == 0) toggleMic();
                swallowUp = code;
                return true;
            case KeyEvent.KEYCODE_POUND:
                if (fieldBusy) break;
                if (e.getRepeatCount() == 0) poundKey();
                swallowUp = code;
                return true;
            case KeyEvent.KEYCODE_DPAD_DOWN: {
                // חץ למטה מההצעות (במסך הפתיחה או מעל השדה) - לשדה הטקסט. קודם רק חץ שמאלה הגיע אליו
                View f = getCurrentFocus();
                if (f != null && f != input && input.isShown() && input.isEnabled()) {
                    View next = f.focusSearch(View.FOCUS_DOWN);
                    if (next == null || within(f, suggestBox) || !below(next, f)) {
                        input.requestFocus();
                        return true;
                    }
                }
                break;
            }
            case KeyEvent.KEYCODE_DPAD_CENTER:
            case KeyEvent.KEYCODE_ENTER:
                // לחיצה ארוכה על OK בשדה הטקסט: הדבקה (21.12.2026)
                if (e.getRepeatCount() == 1 && input.hasFocus() && clipText() != null) {
                    pasteClip();
                    swallowUp = code;
                    return true;
                }
                // במכשיר מקשים: לחיצה ארוכה על OK (לא בשדה הטקסט) מעתיקה את התשובה האחרונה - כמו לחיצה ארוכה על כרטיס במגע
                if (e.getRepeatCount() == 1 && !input.hasFocus() && core.assistant.lastReply != null) {
                    perform(new Assistant.Action(Assistant.Action.Kind.COPY, "העתק", Assistant.copyText(core.assistant.lastReply)));
                    swallowUp = code;
                    return true;
                }
                if (e.getRepeatCount() > 1 && swallowUp == code) return true;
                break;
            case KeyEvent.KEYCODE_MENU:
                if (e.getRepeatCount() == 0) openSettings();
                swallowUp = code;
                return true;
            case KeyEvent.KEYCODE_CALL:
                if (core.assistant.hasPending()) {
                    core.confirm();
                    swallowUp = code;
                    return true;
                }
                break;
            case KeyEvent.KEYCODE_BACK:
                if (core.recognizer.isRecording()) {
                    // חזור בזמן הקשבה = ביטול: מה שנשמע לא נשלח, ולא מקשיבים שוב לבד
                    backCancelled = true;
                    listenAfterSpeech = false;
                    listenWhenIdle = false;
                    core.recognizer.stop();
                    swallowUp = code;
                    return true;
                }
                if (e.getRepeatCount() > 0) {
                    swallowUp = code;
                    return true;
                }
                // במצב הכתבה/רשימה - "חזור" שומר ויוצא מהמצב (שלא יהיה אפשר "להיתקע" בו)
                if (core.assistant.inList()) {
                    Diag.source(Diag.KEY); // efrul-port: diag
                    submit(core.assistant.inDict() ? "עצור הכתבה" : "סיים", false);
                    swallowUp = code;
                    return true;
                }
                // מחכים לשם של פקודה - "חזור" מבטל
                if (core.assistant.naming()) {
                    Diag.source(Diag.KEY); // efrul-port: diag
                    submit("ביטול", false);
                    swallowUp = code;
                    return true;
                }
                // יש שיחה על המסך - חזרה למסך הפתיחה עם ההצעות (שיחה חדשה)
                if (feed.getChildCount() > 1) {
                    userStopSpeech();
                    core.clearScreen();
                    offerEdit(null); // # לא פותח עריכה של בקשה שכבר לא על המסך
                    rebuildFeed();
                    backAt = 0;
                    swallowUp = code;
                    return true;
                }
                // במסך הפתיחה - יציאה רק בלחיצה שנייה
                long now = android.os.SystemClock.uptimeMillis();
                if (now - backAt > 2500) {
                    backAt = now;
                    // הודעה קופצת בתחתית המסך (לא בשורת המצב העליונה)
                    android.widget.Toast.makeText(this, "לחץ שוב על חזור כדי לצאת", android.widget.Toast.LENGTH_SHORT).show();
                    swallowUp = code;
                    return true;
                }
                break;
            default:
                break;
        }
        return super.dispatchKeyEvent(e);
    }

    // ---------- שונות ----------

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void handleIntent(Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        // נפתח מרשימת האחרונים: הכוונה המקורית (הקשבה/תזכורת) כבר טופלה, לא מפעילים אותה שוב
        if ((intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
                && (Widget.ACTION_LISTEN.equals(action) || Intent.ACTION_ASSIST.equals(action)
                || Intent.ACTION_VOICE_COMMAND.equals(action) || intent.hasExtra(Reminders.EXTRA_TEXT))) {
            intent.setAction(Intent.ACTION_MAIN);
            intent.removeExtra(Reminders.EXTRA_TEXT);
            return;
        }
        if (Widget.ACTION_TYPE.equals(action)) {
            // מהווידג'ט: הקלדה - מיקוד בשדה ופתיחת המקלדת
            intent.setAction(Intent.ACTION_MAIN);
            input.requestFocus();
            input.postDelayed(new Runnable() {
                @Override public void run() {
                    android.view.inputmethod.InputMethodManager imm =
                            (android.view.inputmethod.InputMethodManager) getSystemService(Context.INPUT_METHOD_SERVICE);
                    if (imm != null) imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
                }
            }, 250);
        }
        if (Widget.ACTION_LISTEN.equals(action) || Intent.ACTION_ASSIST.equals(action) || Intent.ACTION_VOICE_COMMAND.equals(action)) {
            // נפתח מלחצן "עוזר"/"חיפוש קולי" - להתחיל להקשיב מיד (המודל נטען בזמן שמדברים)
            intent.setAction(Intent.ACTION_MAIN);
            if (intent.getBooleanExtra(WakeWord.EXTRA_WAKE, false)) {
                intent.removeExtra(WakeWord.EXTRA_WAKE);
                getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD);
                feed.postDelayed(new Runnable() {
                    @Override public void run() { getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD); }
                }, 5000);
            }
            core.whenCanListen(new Runnable() {
                @Override public void run() {
                    if (!isFinishing() && !core.recognizer.isRecording() && !micOverSong()) toggleMic();
                }
            });
        }
        if (RuleRunner.tapped(core, intent)) return; // efrul-port: rules - לחיצה על התראה של כלל עם פעולה שמחכה
        String text = intent.getStringExtra(Reminders.EXTRA_TEXT);
        if (text == null) return;
        intent.removeExtra(Reminders.EXTRA_TEXT);
        ReminderPopup.dismiss();
        Assistant.Reply r = new Assistant.Reply(text);
        r.title = Core.REMINDER;
        r.speech = "תזכורת: " + text;
        core.deliver(r);
    }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT < 23 || Prefs.askedPermissions(this)) return;
        Prefs.setAskedPermissions(this);
        List<String> want = new ArrayList<>();
        String[] all = {Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALENDAR, Manifest.permission.SEND_SMS};
        for (String p : all) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) want.add(p);
        if (Build.VERSION.SDK_INT >= 33) want.add("android.permission.POST_NOTIFICATIONS");
        else want.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        if (!want.isEmpty()) requestPermissions(want.toArray(new String[0]), 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 2 && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) toggleMic();
        boolean all = res.length > 0;
        for (int g : res) if (g != PackageManager.PERMISSION_GRANTED) all = false;
        if (code == 10) {
            String retry = retryAfterPermit;
            retryAfterPermit = null;
            if (all && retry != null) { Diag.source(Diag.RETRY); core.ask(retry, false); } // efrul-port: diag
            else if (!all) deniedReply();
        }
        if (code == 11) {
            String p = pendingPhoto;
            pendingPhoto = null;
            if (all && p != null) photo(p);
            else if (!all) deniedReply();
        }
        if (code == 1) {
            // אחרי אישור הרשאת האחסון - חיפוש קובצי ZIM מחדש, ברקע
            final Context app = getApplicationContext();
            new Thread(new Runnable() {
                @Override public void run() { core.assistant.wiki().rescan(app); }
            }, "zim-scan").start();
        }
    }

    /**
     * בדיקה אוטומטית: Ozer/autotest.txt - שורה לכל בקשה; "@wav" מתמלל את Ozer/test.wav כשהמודל מוכן.
     * התשובות נרשמות ב-log.txt.
     */
    private void autotest() {
        final File dir = Files.dataDir(this);
        File f = new File(dir, "autotest.txt");
        if (!f.isFile()) return;
        try {
            Files.log("מצב בדיקה אוטומטית");
            for (String line : Files.readUtf8(f).split("\n")) {
                final String t = line.trim();
                if (t.length() == 0 || t.startsWith("//")) continue;
                if (t.equals("@wav")) {
                    core.whenReady(new Runnable() {
                        @Override public void run() { core.recognizer.transcribe(new File(dir, "test.wav")); }
                    });
                } else {
                    Diag.source(Diag.TEST); // efrul-port: diag
                    submit(t, false);
                }
            }
        } catch (Throwable t) {
            Files.log("שגיאה בבדיקה האוטומטית: " + t);
        }
    }
}
