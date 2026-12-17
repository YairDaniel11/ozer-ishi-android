package il.ozerishi;

import android.app.Activity;
import android.content.Intent;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;
import android.provider.OpenableColumns;
import android.widget.Toast;

import java.io.InputStream;

/**
 * efrul-port: lite - בחירת קובץ מודל ההכתבה (zip) ומסירתו ל-ModelImport. מסך שקוף בלי תצוגה משלו:
 * פותח את בורר הקבצים (ACTION_GET_CONTENT - קיים מאנדרואיד 4.4, ומציג גם את מנהל הקבצים של המכשיר),
 * פותח את הקובץ שנבחר מיד (ההרשאה ל-Uri יכולה להיגמר כשהמסך נסגר) ונסגר. הייבוא עצמו ברקע.
 */
public final class ModelImportActivity extends Activity {
    private static final int PICK = 1;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return; // חזרה אחרי סיבוב מסך - הבורר כבר פתוח
        if (!ModelImport.lite(this)) {
            done("מודל ההכתבה ארוז בגרסה הזו - אין צורך לייבא אותו");
            return;
        }
        if (ModelImport.running()) {
            done("ייבוא מודל ההכתבה כבר רץ");
            return;
        }
        Intent pick = new Intent(Intent.ACTION_GET_CONTENT);
        pick.setType("*/*"); // במכשירים רבים zip לא מזוהה כ-application/zip
        pick.addCategory(Intent.CATEGORY_OPENABLE);
        try {
            startActivityForResult(Intent.createChooser(pick, "בחירת הקובץ " + ModelSearch.NAME), PICK);
        } catch (Throwable t) {
            done("אין במכשיר אפליקציה לבחירת קבצים. העתק את " + ModelSearch.NAME
                    + " לתיקיית ההורדות והקלד \"" + ModelImport.COMMAND + "\"");
        }
    }

    @Override
    protected void onActivityResult(int req, int res, Intent data) {
        super.onActivityResult(req, res, data);
        if (req != PICK) return;
        Uri u = res == RESULT_OK && data != null ? data.getData() : null;
        if (u == null) {
            finish();
            return;
        }
        String name = u.getLastPathSegment();
        long size = 0;
        Cursor c = null;
        try {
            c = getContentResolver().query(u, new String[]{OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE}, null, null, null);
            if (c != null && c.moveToFirst()) {
                if (!c.isNull(0)) name = c.getString(0);
                if (!c.isNull(1)) size = c.getLong(1);
            }
        } catch (Throwable ignored) {
            // file:// ממנהלי קבצים ישנים - בלי שם וגודל, ההתקדמות לפי רשימת התכולה
        } finally {
            if (c != null) c.close();
        }
        if (size <= 0 && "file".equals(u.getScheme()) && u.getPath() != null) size = new java.io.File(u.getPath()).length();
        InputStream in;
        try {
            in = getContentResolver().openInputStream(u);
            if (in == null) throw new java.io.IOException("אין גישה לקובץ");
        } catch (Throwable t) {
            Files.log("ייבוא מודל ההכתבה: פתיחת הקובץ נכשלה: " + t);
            done("לא הצלחתי לפתוח את הקובץ");
            return;
        }
        if (!ModelImport.start(this, in, size, name != null ? name : "קובץ שנבחר")) {
            try {
                in.close();
            } catch (Throwable ignored) {
            }
            done("ייבוא מודל ההכתבה כבר רץ");
            return;
        }
        done("מייבא את מודל ההכתבה... (דקה-שתיים; בסוף תופיע הודעה בשיחה)");
    }

    private void done(String msg) {
        Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_LONG).show();
        finish();
    }
}
