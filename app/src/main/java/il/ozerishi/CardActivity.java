package il.ozerishi;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.widget.Toast;

import java.io.File;

import il.ozerishi.files.engine.Access;

/** אנדרואיד 5 עד 10: החלון של המערכת שבו מאשרים פעם אחת כתיבה לכרטיס הזיכרון. בלי מסך משלו. */
public class CardActivity extends Activity {
    private static final String ROOT = "root";

    static Intent intent(Context c, File root) {
        return new Intent(c, CardActivity.class).putExtra(ROOT, root.getPath()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (b != null) return;
        String root = getIntent().getStringExtra(ROOT);
        Access a = FileJobs.access(this);
        if (root == null || !a.roots().contains(new File(root))) {
            finish();
            return;
        }
        try {
            startActivityForResult(a.askCard(new File(root)), 1);
            if (android.os.Build.VERSION.SDK_INT < 24) Toast.makeText(this, "בחר ברשימה את כרטיס הזיכרון עצמו, ולא תיקייה שבתוכו", Toast.LENGTH_LONG).show();
        } catch (Throwable t) {
            Files.log("אישור כרטיס: " + t);
            Toast.makeText(this, "המכשיר לא נותן לאשר כתיבה לכרטיס", Toast.LENGTH_LONG).show();
            finish();
        }
    }

    @Override protected void onActivityResult(int q, int result, Intent data) {
        boolean ok = result == RESULT_OK && FileJobs.access(this).accept(new File(getIntent().getStringExtra(ROOT)), data);
        Files.log("אישור כרטיס: " + (ok ? "ניתן" : "לא ניתן"));
        Toast.makeText(this, ok ? "אפשר לכתוב לכרטיס. בקש שוב את הפעולה" : "לא ניתן אישור לכרטיס", Toast.LENGTH_LONG).show();
        finish();
    }
}
