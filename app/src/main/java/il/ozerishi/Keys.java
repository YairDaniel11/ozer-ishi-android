package il.ozerishi;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;

/**
 * קיצור מקש מכל מקום בטלפון (שירות נגישות שמסנן מקשים, אנדרואיד 4.3+):
 * לחיצה ארוכה על מקש עוצמה, ✱, # או ספרה (לבחירה בהגדרות) -> העוזר נפתח ומקשיב.
 * לחיצה קצרה עדיין משנה את העוצמה (אנחנו משנים אותה בעצמנו, כי את המקש המקורי כבר "בלענו").
 * באנדרואיד 9+ אותו שירות יודע גם לצלם מסך.
 */
public class Keys extends AccessibilityService {
    private static final long LONG_MS = 600;

    private static volatile Keys instance;
    private final Handler h = new Handler(Looper.getMainLooper());
    private int downKey = -1;
    private boolean fired;

    private final Runnable longPress = new Runnable() {
        @Override public void run() {
            fired = true;
            AccessibilityNodeInfo f = field();
            if (f != null) {
                dropDigit(f); // גם כשנפתח העוזר עצמו: הספרה לא נשארת בשדה שמאחוריו
                again(f, 150); // מקלדת מקשים כותבת את הספרה רק אחרי החזקה, לפעמים מעט אחרי שההקשבה נפתחה
            }
            if (f != null && Prefs.fieldDictation(Keys.this) && startFieldDictation(f)) return;
            Intent i = new Intent(Keys.this, MainActivity.class);
            i.setAction(Widget.ACTION_LISTEN);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            try {
                startActivity(i);
            } catch (Throwable t) {
                Files.log("קיצור מקש: " + t);
            }
        }
    };

    static boolean running() { return instance != null; }

    static final String SERVICE = "il.ozerishi/il.ozerishi.Keys";

    /** רשימת שירותי הנגישות הפעילים (מופרדת ב-:) עם השירות שלנו - בלי לכבות שירותים של אפליקציות אחרות. */
    static String withService(String now) {
        StringBuilder sb = new StringBuilder();
        if (now != null) {
            for (String s : now.split(":")) {
                s = s.trim();
                // רק שמות רכיבים תקינים: השורה נכנסת לפקודת root
                if (!s.matches("[A-Za-z0-9_.$]+/[A-Za-z0-9_.$]+") || s.equals(SERVICE) || s.equals("il.ozerishi/.Keys")) continue;
                sb.append(s).append(':');
            }
        }
        return sb.append(SERVICE).toString();
    }

    // ----- הכתבה לתוך שדה של אפליקציה אחרת -----

    /** שדה הכתיבה שהיה בפוקוס כשנלחץ הקיצור. */
    private static AccessibilityNodeInfo target;

    /** שדה הכתיבה של אפליקציה אחרת שהסמן נמצא בו, או null. */
    private AccessibilityNodeInfo field() {
        if (Build.VERSION.SDK_INT < 18) return null;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root == null) return none("המסך לא נקרא");
            AccessibilityNodeInfo f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            // באנדרואיד 4.4 החיפוש הישיר מחזיר לפעמים null גם כשהסמן בשדה
            int[] left = {400};
            if (f == null || !f.isEditable()) f = focused(root, left);
            if (f == null) return none("אין סמן בשדה (" + root.getPackageName() + ", " + (400 - left[0]) + " רכיבים)");
            if (getPackageName().contentEquals(f.getPackageName()) || f.isPassword()) return none("שדה סיסמה או שלנו");
            return f;
        } catch (Throwable t) {
            return none(t.toString());
        }
    }

    private static AccessibilityNodeInfo none(String why) {
        Files.log("קיצור מקש: בלי הכתבה לשדה: " + why);
        return null;
    }

    private static AccessibilityNodeInfo focused(AccessibilityNodeInfo n, int[] left) {
        if (n == null || --left[0] < 0) return null;
        if (n.isFocused() && n.isEditable()) return n;
        for (int i = 0; i < n.getChildCount(); i++) {
            AccessibilityNodeInfo f = focused(n.getChild(i), left);
            if (f != null) return f;
        }
        return null;
    }

    /** חלון הכתבה קטן מעל השדה. false = לא נפתח. */
    private boolean startFieldDictation(AccessibilityNodeInfo f) {
        if (f == null) return false;
        try {
            target = f;
            Intent i = new Intent(this, DictateActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_HISTORY
                    | Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS | Intent.FLAG_ACTIVITY_MULTIPLE_TASK);
            startActivity(i);
            return true;
        } catch (Throwable t) {
            Files.log("הכתבה לשדה: " + t);
            target = null;
            return false;
        }
    }

    /** הטקסט והסמן בשדה ברגע שהמקש נלחץ. null = לא נקראו. */
    private CharSequence before;
    private int beforeAt;

    /** נקרא רק אחרי הפסקה בהקלדה: באמצע כתיבה מהירה אין צורך, והקריאה לוקחת זמן בטלפון חלש. */
    private void remember(int key, long now) {
        before = null;
        if (now - lastDown < 700 || Build.VERSION.SDK_INT < 18 || !digit(key)) return;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow(), f = root == null ? null : root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
            if (f == null || !f.isEditable() || f.isPassword()) return;
            CharSequence t = f.getText();
            before = t == null || Build.VERSION.SDK_INT >= 26 && f.isShowingHintText() ? "" : t;
            beforeAt = f.getTextSelectionStart();
        } catch (Throwable t) {
            before = null;
        }
    }

    private static boolean digit(int key) {
        return key >= KeyEvent.KEYCODE_0 && key <= KeyEvent.KEYCODE_9;
    }

    /** הספרה של המקש שהוחזק נכתבה בשדה לפני שההקשבה נפתחה (31.12.2026: "עובד. אבל מקליד גם את הספרה"): מוחקים רק אותה. */
    private void dropDigit(AccessibilityNodeInfo f) {
        int key = Prefs.KEY_CODES[Prefs.shortcutKey(this)];
        if (!digit(key)) return;
        try {
            CharSequence cur = f.getText();
            int at = f.getTextSelectionStart();
            if (Build.VERSION.SDK_INT >= 26 && f.isShowingHintText()) return;
            int n = typed(before, beforeAt, cur, at, (char) ('0' + key - KeyEvent.KEYCODE_0));
            // הבדיקה השנייה (אחרי רגע) משווה למה שיש עכשיו, ולא מוחקת עוד ספרה שהייתה שם קודם
            before = cur == null ? "" : cur.subSequence(0, Math.max(0, at - n)).toString() + cur.subSequence(Math.max(0, at), cur.length());
            beforeAt = Math.max(0, at - n);
            if (n == 0) return;
            tell(f, before, beforeAt);
            Bundle sel = new Bundle();
            boolean ok;
            if (Build.VERSION.SDK_INT >= 21) {
                Bundle a = new Bundle();
                a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, cur.subSequence(0, at - n).toString() + cur.subSequence(at, cur.length()));
                ok = f.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a);
                sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, at - n);
                sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, at - n);
                if (ok) f.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
            } else {
                // 4.4: מסמנים את הספרה וגוזרים אותה, ומחזירים את מה שהיה בלוח ההעתקה
                android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                android.content.ClipData old = cm.getPrimaryClip();
                sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, at - n);
                sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, at);
                ok = f.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel) && f.performAction(AccessibilityNodeInfo.ACTION_CUT);
                if (ok) cm.setPrimaryClip(old != null ? old : android.content.ClipData.newPlainText("", ""));
            }
        } catch (Throwable t) {
            Files.log("קיצור מקש: הספרה נשארה בשדה: " + t);
        }
    }

    private Runnable told;

    /**
     * שורה אחת ביומן ללחיצה, לפי מה שיש בשדה בסוף ולא לפי תשובת הפעולה: הבדיקה החוזרת נכשלת כשהספרה כבר נמחקה,
     * והיומן אמר "הוסרה" ומיד אחריו "נשארה" (1.1.2027).
     */
    private void tell(final AccessibilityNodeInfo f, final CharSequence clean, final int at) {
        if (told != null) h.removeCallbacks(told);
        told = new Runnable() {
            private int tries;
            @Override public void run() {
                try {
                    // החלון שלנו מכסה את השדה: עד שהוא נסגר השדה לא תמיד נקרא
                    if (!f.refresh()) {
                        if (++tries < 12) h.postDelayed(this, 1500);
                        return;
                    }
                    CharSequence cur = f.getText();
                    int key = Prefs.KEY_CODES[Prefs.shortcutKey(Keys.this)];
                    boolean left = digit(key) && stayed(clean, at, cur, (char) ('0' + key - KeyEvent.KEYCODE_0));
                    if (left && ++tries < 12) { // כל עוד החלון שלנו מכסה את השדה, ב-4.4 נקרא ממנו טקסט ישן
                        h.postDelayed(this, 1500);
                        return;
                    }
                    Files.log("קיצור מקש: הספרה " + (left ? "נשארה בשדה" : "הוסרה מהשדה"));
                } catch (Throwable ignored) {
                }
            }
        };
        h.postDelayed(told, 1500);
    }

    /** הספרה עדיין בשדה: clean = הטקסט בלעדיה, at = המקום שבו היא נכתבה. */
    static boolean stayed(CharSequence clean, int at, CharSequence cur, char digit) {
        String b = clean == null ? "" : clean.toString(), c = cur == null ? "" : cur.toString();
        return at <= b.length() && c.length() > b.length() && c.startsWith(b.substring(0, at) + digit) && c.endsWith(b.substring(at));
    }

    /**
     * כמה ספרות נוספו מאז שהמקש נלחץ, ממש לפני הסמן. כשהטקסט הקודם ידוע מוחקים רק מה שנוסף ("1999" נשאר);
     * כשהוא לא ידוע - לכל היותר ספרה אחת.
     */
    static int typed(CharSequence before, int beforeAt, CharSequence cur, int at, char digit) {
        if (cur == null || at <= 0 || at > cur.length() || cur.charAt(at - 1) != digit) return 0;
        if (before == null) return 1;
        String c = cur.toString(), b = before.toString();
        int n = c.length() - b.length();
        if (n <= 0 || n > at || beforeAt != at - n || !c.equals(b.substring(0, beforeAt) + c.substring(at - n, at) + b.substring(beforeAt))) return 0;
        for (int i = at - n; i < at; i++) if (c.charAt(i) != digit) return 0;
        return n;
    }

    static void dropTarget() {
        Keys k = instance;
        if (k != null && target != null) k.again(target, 500); // כשהשדה חזר לפוקוס
        target = null;
    }

    private void again(final AccessibilityNodeInfo f, long ms) {
        h.postDelayed(new Runnable() {
            @Override public void run() {
                try {
                    if (before != null && f.refresh()) dropDigit(f); // בלי רענון הטקסט ישן, והספרות נספרות פעמיים
                } catch (Throwable ignored) {
                }
            }
        }, ms);
    }

    /** מכניס את הטקסט לשדה (אחרי שחלון ההכתבה נסגר והשדה חזר לפוקוס). */
    static void insert(final String text) {
        final Keys k = instance;
        if (k == null) return;
        k.h.postDelayed(new Runnable() {
            @Override public void run() { k.paste(text); }
        }, 400);
    }

    private void paste(String text) {
        AccessibilityNodeInfo n = target;
        target = null;
        if (n == null || Build.VERSION.SDK_INT < 18) return;
        boolean ok = false;
        try {
            if (n.refresh() && before != null) dropDigit(n);
            before = null;
            n.refresh();
            CharSequence cur = n.getText();
            int st = n.getTextSelectionStart();
            boolean hintShown = Build.VERSION.SDK_INT >= 26 && n.isShowingHintText();
            String ins = text;
            if (!hintShown && cur != null && st > 0 && st <= cur.length() && !Character.isWhitespace(cur.charAt(st - 1))) ins = " " + text;
            if (Build.VERSION.SDK_INT >= 26) {
                // הכנסה במקום הסמן בלי לגעת בלוח ההעתקה
                String base = hintShown || cur == null ? "" : cur.toString();
                int s = st < 0 || st > base.length() ? base.length() : st;
                int e = n.getTextSelectionEnd();
                if (e < s || e > base.length()) e = s;
                Bundle a = new Bundle();
                a.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, base.substring(0, s) + ins + base.substring(e));
                ok = n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, a);
                if (ok) {
                    Bundle sel = new Bundle();
                    sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, s + ins.length());
                    sel.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, s + ins.length());
                    n.performAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, sel);
                }
            }
            if (!ok) {
                // אנדרואיד 4.3-7: הדבקה דרך לוח ההעתקה, ואחר כך מחזירים את מה שהיה בו
                final android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                final android.content.ClipData old = cm.getPrimaryClip();
                cm.setPrimaryClip(android.content.ClipData.newPlainText("הכתבה", ins));
                ok = n.performAction(AccessibilityNodeInfo.ACTION_PASTE);
                if (ok && old != null) {
                    h.postDelayed(new Runnable() {
                        @Override public void run() {
                            try {
                                cm.setPrimaryClip(old);
                            } catch (Throwable ignored) {
                            }
                        }
                    }, 1500);
                }
            }
        } catch (Throwable t) {
            Files.log("הכתבה לשדה: " + t);
        }
        if (!ok) {
            Files.log("הכתבה לשדה: השדה לא קיבל את הטקסט - הועתק ללוח");
            android.widget.Toast.makeText(this, "הטקסט הועתק. אפשר להדביק אותו בשדה.", android.widget.Toast.LENGTH_LONG).show();
        }
    }

    /** צילום מסך (אנדרואיד 9+ ושירות הנגישות פעיל). */
    static boolean screenshot() {
        Keys k = instance;
        if (k == null || Build.VERSION.SDK_INT < 28) return false;
        return k.performGlobalAction(9); // GLOBAL_ACTION_TAKE_SCREENSHOT
    }

    @Override protected void onServiceConnected() {
        instance = this;
        Files.log("קיצור מקש: שירות הנגישות פעיל, מקש: " + Prefs.KEY_NAMES[Prefs.shortcutKey(this)]);
        applyFloat();
    }

    // ----- כפתור מיקרופון צף ליד שדה כתיבה (Prefs.floatMic, אנדרואיד 5.1+) -----

    private ImageView floatBtn;
    private AccessibilityNodeInfo floatField;

    static boolean floatSupported() {
        return Build.VERSION.SDK_INT >= 22; // TYPE_ACCESSIBILITY_OVERLAY
    }

    /** מפעיל/מכבה את האזנה לשינויי פוקוס לפי ההגדרה (בלי הכפתור - השירות לא מקבל אירועים כאלה). */
    static void applyFloat() {
        Keys k = instance;
        if (k == null) return;
        k.updateEvents();
    }

    private void updateEvents() {
        try {
            AccessibilityServiceInfo info = getServiceInfo();
            if (info == null) return;
            int focus = AccessibilityEvent.TYPE_VIEW_FOCUSED | AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED
                    | AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED;
            boolean on = floatSupported() && Prefs.floatMic(this);
            info.eventTypes = on ? info.eventTypes | focus : info.eventTypes & ~focus;
            setServiceInfo(info);
            if (!on) hideFloat();
        } catch (Throwable t) {
            Files.log("כפתור מיקרופון צף: " + t);
        }
    }

    private long lastCheck;

    private void checkFloat(AccessibilityEvent e) {
        if (!floatSupported() || !Prefs.floatMic(this)) return;
        // תוכן משתנה הרבה (גלילה, הקלדה) - בודקים לכל היותר 4 פעמים בשנייה
        long now = System.currentTimeMillis();
        if (e.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED && now - lastCheck < 250) return;
        lastCheck = now;
        AccessibilityNodeInfo f = null;
        try {
            AccessibilityNodeInfo root = getRootInActiveWindow();
            if (root != null) f = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT);
        } catch (Throwable ignored) {
        }
        if (f == null || !f.isEditable() || f.isPassword() || getPackageName().contentEquals(f.getPackageName())
                || MainActivity.foreground || DictateActivity.open) {
            hideFloat();
            return;
        }
        Rect r = new Rect();
        f.getBoundsInScreen(r);
        if (r.isEmpty()) {
            hideFloat();
            return;
        }
        floatField = f;
        showFloat(r);
    }

    private void showFloat(Rect field) {
        WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        if (wm == null) return;
        int size = (int) (40 * getResources().getDisplayMetrics().density);
        WindowManager.LayoutParams lp = new WindowManager.LayoutParams(size, size,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        // בקצה השמאלי של השדה (בעברית הטקסט מתחיל מימין, כך שהצד השמאלי לרוב ריק), מעל השדה אם הוא נמוך
        lp.x = Math.max(0, field.left + size / 8);
        lp.y = field.height() >= size ? field.top + (field.height() - size) / 2 : Math.max(0, field.top - size);
        try {
            if (floatBtn == null) {
                floatBtn = new ImageView(this);
                floatBtn.setImageResource(R.drawable.ic_mic);
                floatBtn.setBackgroundResource(R.drawable.widget_mic_bg);
                int pad = size / 5;
                floatBtn.setPadding(pad, pad, pad, pad);
                floatBtn.setContentDescription("הכתבה לשדה");
                floatBtn.setOnClickListener(new View.OnClickListener() {
                    @Override public void onClick(View v) {
                        hideFloat();
                        if (!startFieldDictation(field())) Files.log("כפתור מיקרופון צף: השדה כבר לא בפוקוס");
                    }
                });
                wm.addView(floatBtn, lp);
            } else {
                wm.updateViewLayout(floatBtn, lp);
            }
        } catch (Throwable t) {
            Files.log("כפתור מיקרופון צף: " + t);
            floatBtn = null;
        }
    }

    private void hideFloat() {
        floatField = null;
        if (floatBtn == null) return;
        try {
            WindowManager wm = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) wm.removeView(floatBtn);
        } catch (Throwable ignored) {
        }
        floatBtn = null;
    }

    @Override public boolean onUnbind(Intent intent) {
        instance = null;
        return super.onUnbind(intent);
    }

    @Override public void onDestroy() {
        hideFloat();
        instance = null;
        super.onDestroy();
    }

    @Override protected boolean onKeyEvent(KeyEvent e) {
        int key = Prefs.KEY_CODES[Prefs.shortcutKey(this)];
        if (key == 0 || e.getKeyCode() != key) return false;
        if (key != KeyEvent.KEYCODE_VOLUME_UP && key != KeyEvent.KEYCODE_VOLUME_DOWN) return keypad(e, key);
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            if (e.getRepeatCount() == 0) {
                downKey = key;
                fired = false;
                h.postDelayed(longPress, LONG_MS);
            }
            return true;
        }
        if (e.getAction() == KeyEvent.ACTION_UP && downKey == key) {
            downKey = -1;
            h.removeCallbacks(longPress);
            if (!fired) {
                // לחיצה קצרה - שינוי העוצמה כרגיל
                AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
                if (am != null) {
                    am.adjustSuggestedStreamVolume(key == KeyEvent.KEYCODE_VOLUME_UP
                                    ? AudioManager.ADJUST_RAISE : AudioManager.ADJUST_LOWER,
                            AudioManager.USE_DEFAULT_STREAM_TYPE, AudioManager.FLAG_SHOW_UI);
                }
            }
            return true;
        }
        return true;
    }

    /**
     * ✱ / # / ספרה: את הלחיצה הקצרה אי אפשר "להחזיר" לאפליקציה שמתחת (שירות נגישות לא מזריק מקשים),
     * ולכן לא בולעים אותה: הלחיצה עוברת כרגיל, ורק כשהמקש מוחזק LONG_MS העוזר נפתח.
     * המערכת לא מעבירה לשירות נגישות את חזרות המקש (getRepeatCount תמיד 0), ולכן מודדים את הזמן כאן
     * (31.12.2026: לחיצה ארוכה על 0 לא פתחה כלום).
     */
    private final Runnable keypadLong = new Runnable() {
        @Override public void run() {
            if (MainActivity.foreground) return;
            Files.log("קיצור מקש: לחיצה ארוכה");
            stillDown(downKey);
            longPress.run();
        }
    };
    private long lastDown;

    /** המקש שפתח את העוזר עוד לחוץ: החזרות והשחרור שלו מגיעים למסך שנפתח, ובלי זה הם עצרו את ההקשבה והקלידו 0. */
    private static volatile int heldKey = -1;
    private static volatile long firedAt, heldAt;

    static void stillDown(int key) {
        heldKey = key;
        firedAt = heldAt = android.os.SystemClock.uptimeMillis();
    }

    static boolean held(KeyEvent e) {
        long now = android.os.SystemClock.uptimeMillis();
        if (firedAt == 0) return false;
        if (heldKey != -1 && e.getKeyCode() != heldKey || now - Math.max(firedAt, heldAt) > 3000) {
            if (now - firedAt > 3000) firedAt = 0; // המקש שוחרר מזמן
            return false;
        }
        if (!held(e.getDownTime(), firedAt, e.getKeyCode() == heldKey, now - heldAt)) return false;
        heldAt = now;
        if (e.getAction() == KeyEvent.ACTION_UP) firedAt = 0;
        return true;
    }

    /** down: תחילת הלחיצה. מקלדת ששולחת חזרות בעצמה מחדשת אותו בכל חזרה, ולכן גם רצף צפוף של אותו מקש נחשב. */
    static boolean held(long down, long fired, boolean same, long since) {
        // 0: מקש שהמקלדת עצמה "לחצה" (מחיקה ב-T9). עד טיוטה 151 הוא נבלע אחרי כל לחיצה ארוכה, ואי אפשר היה למחוק טקסט
        return down > 0 && down <= fired || same && since < 400;
    }

    private boolean keypad(KeyEvent e, int key) {
        if (MainActivity.foreground && downKey != key) return false;
        if (e.getAction() == KeyEvent.ACTION_DOWN) {
            long now = android.os.SystemClock.uptimeMillis();
            // מקלדת ששולחת חזרות בעצמה: עוד לחיצות "חדשות" בלי שחרור. שחרור שהלך לאיבוד - לחיצה חדשה אחרי הפסקה
            boolean again = downKey == key && now - lastDown < 700;
            if (!again) remember(key, now);
            lastDown = now;
            if (again) return fired;
            downKey = key;
            fired = false;
            h.removeCallbacks(keypadLong);
            h.postDelayed(keypadLong, LONG_MS);
            return false;
        }
        if (e.getAction() == KeyEvent.ACTION_UP) {
            h.removeCallbacks(keypadLong);
            if (!fired) before = null; // לחיצה קצרה: הספרה נכתבה בכוונה
            downKey = -1;
            fired = false;
        }
        return false;
    }

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        if (event == null) return;
        switch (event.getEventType()) {
            case AccessibilityEvent.TYPE_VIEW_FOCUSED:
            case AccessibilityEvent.TYPE_VIEW_TEXT_SELECTION_CHANGED:
            case AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED:
            case AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED:
                checkFloat(event);
                break;
            default:
                break;
        }
    }

    @Override public void onInterrupt() { }
}
