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
 * מקשים: ✱ (או לחצן האוזנייה) = דיבור, # = הגדרות, חיוג = אישור, כל מקש בזמן הקראה = עצירה.
 */
public class MainActivity extends Activity implements Core.Screen {

    private Core core;
    private Ui ui;
    private String looks;

    private TextView status;
    private LinearLayout feed;
    private ScrollView feedScroll;
    private EditText input;
    private ImageView mic, send, stopSpeech;
    private View hint;
    private View empty;
    private boolean voiceInput;
    private int swallowUp = -1;
    private Recognizer.State recState = Recognizer.State.IDLE;

    @Override
    protected void onCreate(Bundle b) {
        Files.initLog(this);
        Ui.applyTheme(this);
        super.onCreate(b);
        ui = new Ui(this);
        looks = Prefs.looksKey(this);
        ui.styleWindow(this);
        core = Core.get(this);
        build();
        for (Core.Entry e : core.history) {
            if (e.user != null) addUser(e.user);
            else addReply(e.reply, false);
        }
        updateEmpty();
        core.attach(this);
        core.boot();
        if (b == null) {
            Files.log("פתיחה: " + Build.MANUFACTURER + " " + Build.MODEL + ", אנדרואיד " + Build.VERSION.RELEASE
                    + " (API " + Build.VERSION.SDK_INT + ")");
            askPermissions();
            handleIntent(getIntent());
            autotest();
            if (Prefs.listenOnOpen(this)) {
                core.whenReady(new Runnable() {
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

    @Override
    protected void onResume() {
        super.onResume();
        if (!looks.equals(Prefs.looksKey(this))) {
            recreate();
            return;
        }
        core.speaker.setRate(Prefs.RATES[Prefs.rate(this)]);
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
        LinearLayout titles = ui.column();
        titles.addView(ui.text("עוזר אישי", 22, ui.onSurface, true));
        status = ui.text("", 13, ui.onSurfaceVariant, false);
        status.setVisibility(View.GONE);
        titles.addView(status);
        top.addView(titles, Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        stopSpeech = ui.icon(R.drawable.ic_stop, "עצור הקראה", ui.primaryContainer, ui.onPrimaryContainer, 44);
        stopSpeech.setVisibility(View.GONE);
        stopSpeech.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { core.speaker.stop(); }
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
        composer.setPadding(ui.dp(12), ui.dp(10), ui.dp(12), ui.dp(12));

        TextView h = ui.text("✱ דיבור   ·   # הגדרות   ·   אישור = שליחה", 12, ui.onSurfaceVariant, false);
        h.setGravity(Gravity.CENTER);
        h.setPadding(0, 0, 0, ui.dp(8));
        hint = h;
        hint.setVisibility(showKeyUi() ? View.VISIBLE : View.GONE);
        composer.addView(hint, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout bar = ui.row();
        mic = ui.icon(R.drawable.ic_mic, "דיבור", ui.primary, ui.onPrimary, 56);
        mic.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { toggleMic(); }
        });
        bar.addView(mic);

        input = new EditText(this);
        input.setHint("הקלד שאלה או לחץ על המיקרופון");
        input.setTextColor(ui.onSurface);
        input.setHintTextColor(ui.onSurfaceVariant);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16 * ui.scale);
        input.setBackgroundDrawable(ui.states(ui.surfaceHigh, ui.onSurface, 24));
        input.setPadding(ui.dp(16), ui.dp(12), ui.dp(16), ui.dp(12));
        input.setInputType(InputType.TYPE_CLASS_TEXT);
        input.setHorizontallyScrolling(false);
        input.setMaxLines(4);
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
        bar.addView(input, ui.margins(Ui.lp(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1), 10, 0, 6, 0));

        send = ui.icon(R.drawable.ic_send, "שליחה", 0, ui.primary, 48);
        send.setOnClickListener(new View.OnClickListener() {
            @Override public void onClick(View v) { sendTyped(); }
        });
        bar.addView(send);
        composer.addView(bar);
        root.addView(composer);

        setContentView(root);
        mic.requestFocus();
    }

    /** מסך פתיחה: ברכה ודוגמאות ללחיצה. */
    private View buildEmpty() {
        LinearLayout box = ui.column();
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(ui.dp(8), ui.dp(28), ui.dp(8), ui.dp(8));
        ImageView logo = new ImageView(this);
        logo.setImageResource(R.mipmap.ic_launcher);
        box.addView(logo, Ui.lp(ui.dp(72), ui.dp(72)));
        TextView hello = ui.text("שלום! במה אפשר לעזור?", 24, ui.onSurface, true);
        hello.setGravity(Gravity.CENTER);
        hello.setPadding(0, ui.dp(16), 0, ui.dp(4));
        box.addView(hello, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView sub = ui.text("אפשר לדבר או להקליד. הכול עובד בלי אינטרנט.", 15, ui.onSurfaceVariant, false);
        sub.setGravity(Gravity.CENTER);
        box.addView(sub, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView label = ui.text("לדוגמה", 13, ui.primary, true);
        label.setPadding(ui.dp(4), ui.dp(26), ui.dp(4), ui.dp(8));
        box.addView(label, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        ChipFlowLayout chips = new ChipFlowLayout(this);
        for (final String ex : Assistant.EXAMPLES) {
            TextView c = ui.chip(ex);
            c.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { submit(ex, false); }
            });
            chips.addView(c);
        }
        box.addView(chips, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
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

    // ---------- רצף השיחה ----------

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
        feed.addView(wrap, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 40, 10, 0, 2));
    }

    /** מוסיף כרטיס תשובה. מחזיר את הפעולה הראשונה (למיקוד), או null. */
    private View addReply(final Assistant.Reply r, boolean fresh) {
        LinearLayout card = ui.card(r.error ? ui.errorContainer : ui.surfaceContainer);
        int titleColor = r.error ? ui.onErrorContainer : ui.onSurface;
        int bodyColor = r.error ? ui.onErrorContainer : ui.onSurface;
        if (r.title != null) {
            TextView t = ui.text(r.title, 18, titleColor, true);
            t.setPadding(0, 0, 0, ui.dp(4));
            card.addView(t);
        }
        TextView body = ui.text(r.text, 16, bodyColor, false);
        if (Prefs.output(this) == Prefs.OUT_SPEAK && r.text.length() > 140) {
            body.setMaxLines(3);
            body.setEllipsize(TextUtils.TruncateAt.END);
        }
        card.addView(body);

        View first = null;
        if (!r.choices.isEmpty()) {
            LinearLayout list = ui.column();
            list.setPadding(0, ui.dp(8), 0, 0);
            for (final Assistant.Action a : r.choices) {
                TextView row = ui.text(a.label, 17, ui.onSurface, false);
                row.setFocusable(true);
                row.setClickable(true);
                row.setMinHeight(ui.dp(48));
                row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                row.setPadding(ui.dp(12), ui.dp(6), ui.dp(12), ui.dp(6));
                row.setBackgroundDrawable(ui.ghost(14));
                row.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) { submit(a.arg, false); }
                });
                list.addView(row, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                if (first == null) first = row;
            }
            card.addView(list, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        ChipFlowLayout actions = new ChipFlowLayout(this);
        actions.setPadding(0, ui.dp(12), 0, 0);
        boolean primaryUsed = false;
        for (final Assistant.Action a : r.actions) {
            if (a.label == null) continue;
            boolean strong = !primaryUsed && (a.kind == Assistant.Action.Kind.CONFIRM || a.kind == Assistant.Action.Kind.MORE
                    || a.kind == Assistant.Action.Kind.CALL);
            TextView b = strong ? ui.filled(a.label) : ui.tonal(a.label);
            if (strong) primaryUsed = true;
            b.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) { perform(a); }
            });
            actions.addView(b);
            if (first == null) first = b;
        }
        if (!r.error) {
            TextView speak = ui.chip("הקרא");
            speak.setOnClickListener(new View.OnClickListener() {
                @Override public void onClick(View v) {
                    if (core.speaker.isSpeaking()) core.speaker.stop();
                    else speak(r.speakText());
                }
            });
            actions.addView(speak);
        }
        card.addView(actions, Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        feed.addView(card, ui.margins(Ui.lp(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT), 0, 10, 24, 2));

        // לא לתת לרצף לגדול בלי סוף (המסך נשאר קל גם אחרי שיחה ארוכה)
        while (feed.getChildCount() > 41) feed.removeViewAt(1);
        return first;
    }

    private void scrollToEnd() {
        feedScroll.post(new Runnable() {
            @Override public void run() { feedScroll.scrollTo(0, feed.getBottom()); }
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
        core.speaker.stop();
        voiceInput = byVoice;
        input.setText("");
        addUser(text.trim());
        updateEmpty();
        scrollToEnd();
        core.ask(text.trim());
    }

    @Override public void onReply(Assistant.Reply r) {
        final View first = addReply(r, true);
        updateEmpty();
        scrollToEnd();
        for (Assistant.Action a : r.actions) {
            if (a.kind == Assistant.Action.Kind.CALL && a.label == null) call(a.arg);
        }
        if (Prefs.output(this) != Prefs.OUT_SHOW) speak(r.speakText());
        // מיקוד: לפעולה הראשונה (המשך / התקשר / בחירה), אחרת חזרה למיקרופון או לשדה
        feed.post(new Runnable() {
            @Override public void run() {
                if (first != null) first.requestFocus();
                else if (voiceInput || !showKeyUi()) mic.requestFocus();
                else input.requestFocus();
            }
        });
    }

    private void speak(String text) {
        core.speaker.speak(text);
        stopSpeech.setVisibility(View.VISIBLE);
    }

    private void perform(Assistant.Action a) {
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
                submit("המשך", false);
                break;
            case CONFIRM:
                core.speaker.stop();
                core.confirm();
                break;
            case CANCEL:
                core.speaker.stop();
                core.assistant.clearPending();
                core.deliver(new Assistant.Reply("בוטל."));
                break;
            case ASK:
                submit(a.arg, false);
                break;
            default:
                break;
        }
    }

    private void call(String number) {
        boolean can = Build.VERSION.SDK_INT < 23 || checkSelfPermission(Manifest.permission.CALL_PHONE) == PackageManager.PERMISSION_GRANTED;
        Intent i = new Intent(can ? Intent.ACTION_CALL : Intent.ACTION_DIAL, Uri.parse("tel:" + Uri.encode(number)));
        try {
            startActivity(i);
        } catch (Throwable t) {
            flash("לא ניתן לחייג: " + t.getMessage());
        }
    }

    /** הודעה קצרה בשורת המצב, שנעלמת אחרי רגע. */
    private void flash(final String msg) {
        status.setText(msg);
        status.setVisibility(View.VISIBLE);
        status.postDelayed(new Runnable() {
            @Override public void run() { onStatus(core.status()); }
        }, 2500);
    }

    // ---------- הכתבה ----------

    private void toggleMic() {
        Recognizer rec = core.recognizer;
        if (rec.isRecording()) {
            rec.stop();
            return;
        }
        if (rec.isBusy()) return;
        if (!rec.isLoaded()) {
            String s = core.status();
            flash(s.length() > 0 ? s : "מודל ההכתבה עוד נטען...");
            return;
        }
        if (Build.VERSION.SDK_INT >= 23 && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 2);
            return;
        }
        core.speaker.stop();
        input.setText("");
        rec.start(Prefs.beep(this));
    }

    @Override public void onRecognizerState(Recognizer.State s) {
        recState = s;
        boolean listening = s == Recognizer.State.LISTENING;
        boolean processing = s == Recognizer.State.PROCESSING;
        mic.setImageResource(listening ? R.drawable.ic_stop : R.drawable.ic_mic);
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
            input.setHint("מקשיב... דבר עכשיו");
        } else {
            mic.clearAnimation();
            input.setHint(processing ? "מעבד..." : "הקלד שאלה או לחץ על המיקרופון");
        }
        if (listening || processing) {
            status.setText(listening ? "מקשיב..." : "מעבד את הדיבור...");
            status.setVisibility(View.VISIBLE);
        } else {
            onStatus(core.status());
        }
    }

    @Override public void onPartial(String text) {
        input.setText(text);
        input.setSelection(input.length());
    }

    @Override public void onFinal(String text) {
        if (text.trim().length() == 0) {
            input.setText("");
            flash("לא נשמע דיבור. אפשר לנסות שוב.");
            return;
        }
        if (Prefs.autoSend(this)) {
            submit(text, true);
        } else {
            input.setText(text);
            input.setSelection(input.length());
            input.requestFocus();
        }
    }

    @Override public void onError(String message) {
        flash(message);
    }

    @Override public void onStatus(String s) {
        if (recState == Recognizer.State.LISTENING || recState == Recognizer.State.PROCESSING) return;
        status.setText(s);
        status.setVisibility(s == null || s.length() == 0 ? View.GONE : View.VISIBLE);
    }

    @Override public void onSpeechDone() {
        stopSpeech.setVisibility(View.GONE);
    }

    // ---------- מקשים ----------

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        int code = e.getKeyCode();
        boolean down = e.getAction() == KeyEvent.ACTION_DOWN;
        if (!down && code == swallowUp) {
            swallowUp = -1;
            return true;
        }
        if (!down) return super.dispatchKeyEvent(e);
        boolean volume = code == KeyEvent.KEYCODE_VOLUME_UP || code == KeyEvent.KEYCODE_VOLUME_DOWN || code == KeyEvent.KEYCODE_VOLUME_MUTE;
        // כל מקש בזמן הקראה - עוצר אותה (והלחיצה לא עושה שום דבר אחר)
        if (core.speaker.isSpeaking() && !volume && e.getRepeatCount() == 0) {
            core.speaker.stop();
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
                // fall through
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
                    core.recognizer.stop();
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
            // נפתח מלחצן "עוזר"/"חיפוש קולי" - להתחיל להקשיב מיד (או כשהמודל יהיה מוכן)
            intent.setAction(Intent.ACTION_MAIN);
            core.whenReady(new Runnable() {
                @Override public void run() {
                    if (!isFinishing() && !core.recognizer.isRecording()) toggleMic();
                }
            });
        }
        String text = intent.getStringExtra(Reminders.EXTRA_TEXT);
        if (text == null) return;
        intent.removeExtra(Reminders.EXTRA_TEXT);
        Assistant.Reply r = new Assistant.Reply(text);
        r.title = "תזכורת";
        r.speech = "תזכורת: " + text;
        core.deliver(r);
    }

    private void askPermissions() {
        if (Build.VERSION.SDK_INT < 23 || Prefs.askedPermissions(this)) return;
        Prefs.setAskedPermissions(this);
        List<String> want = new ArrayList<>();
        String[] all = {Manifest.permission.RECORD_AUDIO, Manifest.permission.READ_CONTACTS,
                Manifest.permission.CALL_PHONE, Manifest.permission.READ_CALENDAR};
        for (String p : all) if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED) want.add(p);
        if (Build.VERSION.SDK_INT >= 33) want.add("android.permission.POST_NOTIFICATIONS");
        else want.add(Manifest.permission.READ_EXTERNAL_STORAGE);
        if (!want.isEmpty()) requestPermissions(want.toArray(new String[0]), 1);
    }

    @Override
    public void onRequestPermissionsResult(int code, String[] perms, int[] res) {
        super.onRequestPermissionsResult(code, perms, res);
        if (code == 2 && res.length > 0 && res[0] == PackageManager.PERMISSION_GRANTED) toggleMic();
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
                    submit(t, false);
                }
            }
        } catch (Throwable t) {
            Files.log("שגיאה בבדיקה האוטומטית: " + t);
        }
    }
}
