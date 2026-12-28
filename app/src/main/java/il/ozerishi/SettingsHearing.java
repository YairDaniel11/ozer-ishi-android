package il.ozerishi;

import android.content.Intent;
import android.net.Uri;
import android.os.Build;

import java.io.File;
import java.util.List;

/**
 * תיקוני שמיעה בהגדרות: השורה, הרשימה, עריכה, ייצוא וייבוא.
 * הוצא מ-SettingsActivity כצעד ראשון בפיצול המסך (בלי שינוי התנהגות): המסך מחזיק את השורות (row),
 * את ה-Ui ואת render, והמחלקה הזו רק משתמשת בהם.
 */
final class SettingsHearing {
    private final SettingsActivity a;

    SettingsHearing(SettingsActivity a) {
        this.a = a;
    }

    /** שורה עם תיקוני השמיעה; לחיצה - הרשימה. */
    void hearingRow() {
        List<HearingFixes.Fix> all = HearingFixes.load(a);
        StringBuilder sum = new StringBuilder();
        for (HearingFixes.Fix x : all) {
            if (sum.length() > 60) {
                sum.append(" ...");
                break;
            }
            if (sum.length() > 0) sum.append(" · ");
            sum.append(x.heard).append(" ← ").append(x.meant);
        }
        a.row("תיקוני שמיעה", all.isEmpty()
                ? "מילה שהעוזר שומע לא נכון שוב ושוב (\"מרחק\" במקום \"מחק\") - ומה התכוונת. לחיצה להוספה"
                : sum.toString(), new Runnable() {
            @Override public void run() { manageHearing(); }
        });
    }

    void manageHearing() {
        final List<HearingFixes.Fix> all = HearingFixes.load(a);
        String[] items = new String[all.size() + 1];
        items[0] = "+ תיקון חדש";
        for (int i = 0; i < all.size(); i++) items[i + 1] = all.get(i).heard + "  ←  " + all.get(i).meant;
        a.ui.choose("תיקוני שמיעה", items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) askHearing(-1, "", "");
                else hearingMenu(i - 1, all.get(i - 1));
            }
        });
    }

    private void hearingMenu(final int index, final HearingFixes.Fix x) {
        String[] items = {"עריכה", "מחיקה"};
        a.ui.choose(x.heard + "  ←  " + x.meant, items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    askHearing(index, x.heard, x.meant);
                    return;
                }
                a.ui.confirm("מחיקת תיקון", "למחוק את התיקון \"" + x.heard + "\" ← \"" + x.meant + "\"?", "מחק", "ביטול", new Runnable() {
                    @Override public void run() {
                        HearingFixes.remove(a, index);
                        a.render();
                    }
                }, null);
            }
        });
    }

    /** שני שדות בזה אחר זה: מה העוזר שומע, ומה אמרת באמת. index = -1 לתיקון חדש. */
    private void askHearing(final int index, String heard, final String meant) {
        a.ui.input("מה העוזר שומע (למשל: מרחק)", heard, new Ui.OnText() {
            @Override public void onText(final String h) {
                if (h.length() == 0) return;
                a.ui.input("מה אמרת באמת (למשל: מחק)", meant, new Ui.OnText() {
                    @Override public void onText(String m) {
                        if (m.length() == 0) return;
                        String err = index < 0 ? HearingFixes.add(a, h, m)
                                : HearingFixes.set(a, index, h, m);
                        if (err != null) {
                            a.ui.message("תיקוני שמיעה", err);
                            return;
                        }
                        a.render();
                        manageHearing();
                    }
                });
            }
        });
    }

    /** שומר את הרשימה כקובץ טקסט בתיקיית העוזר ומשתף (כמו שליחת היומן: הטקסט עצמו, וקובץ רק עד אנדרואיד 6). */
    void exportHearing() {
        List<HearingFixes.Fix> all = HearingFixes.load(a);
        if (all.isEmpty()) {
            a.ui.message("ייצוא תיקוני שמיעה", "עוד אין תיקוני שמיעה.");
            return;
        }
        String text = HearingFixes.exportText(all);
        File f = HearingFixes.file(a);
        boolean saved = false;
        try {
            Files.writeUtf8(f, text, false);
            saved = true;
            android.widget.Toast.makeText(a, "נשמר ב-" + f.getAbsolutePath(), android.widget.Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Files.log("שמירת תיקוני שמיעה לקובץ נכשלה: " + t);
        }
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_SUBJECT, "תיקוני שמיעה - עוזר אישי");
        send.putExtra(Intent.EXTRA_TEXT, text);
        // file:// מותר רק עד אנדרואיד 6
        if (Build.VERSION.SDK_INT < 24 && saved) send.putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f));
        try {
            a.startActivity(Intent.createChooser(send, "שיתוף תיקוני השמיעה"));
        } catch (Throwable t) {
            a.ui.message("ייצוא תיקוני שמיעה", saved ? "אין אפליקציה לשיתוף. הקובץ נמצא ב-" + f.getAbsolutePath()
                    : "אין אפליקציה לשיתוף, והשמירה לקובץ נכשלה.");
        }
    }

    /** ייבוא: מהקובץ הקבוע בתיקיית העוזר, או מקובץ שבוחרים. */
    void importHearing() {
        final File f = HearingFixes.file(a);
        String[] items = {"מהקובץ " + HearingFixes.FILE + " בתיקיית העוזר", "בחירת קובץ"};
        a.ui.choose("ייבוא תיקוני שמיעה", items, -1, new Ui.OnChoose() {
            @Override public void onChoose(int i) {
                if (i == 0) {
                    if (!f.isFile()) {
                        a.ui.message("ייבוא תיקוני שמיעה", "לא מצאתי את הקובץ " + f.getAbsolutePath()
                                + ". אפשר להעתיק לשם קובץ ששיתפו, או לבחור קובץ.");
                        return;
                    }
                    try {
                        importHearingText(Files.readUtf8(f));
                    } catch (Throwable t) {
                        a.ui.message("ייבוא תיקוני שמיעה", "לא הצלחתי לקרוא את הקובץ.");
                    }
                    return;
                }
                Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
                pick.setType("text/*");
                pick.addCategory(Intent.CATEGORY_OPENABLE);
                try {
                    a.startActivityForResult(Intent.createChooser(pick, "בחירת קובץ תיקוני שמיעה"), SettingsActivity.REQ_HEARING_FILE);
                } catch (Throwable t) {
                    a.ui.message("ייבוא תיקוני שמיעה", "אין במכשיר אפליקציה לבחירת קבצים. אפשר להעתיק את הקובץ ל-"
                            + f.getAbsolutePath() + " ולבחור \"מהקובץ בתיקיית העוזר\".");
                }
            }
        });
    }

    void importHearingText(String text) {
        int[] r = HearingFixes.importText(a, text);
        String msg;
        if (r[1] == 0) msg = "לא נמצאו בקובץ שורות בצורה \"שומע => מתכוון\".";
        else if (r[0] == 0) msg = "כל " + r[1] + " התיקונים שבקובץ כבר קיימים.";
        else msg = "נוספו " + r[0] + " תיקונים" + (r[1] > r[0] ? " (" + (r[1] - r[0]) + " כבר היו)." : ".");
        Files.log("ייבוא תיקוני שמיעה: נוספו " + r[0] + " מתוך " + r[1]);
        a.render();
        a.ui.message("ייבוא תיקוני שמיעה", msg);
    }
}
