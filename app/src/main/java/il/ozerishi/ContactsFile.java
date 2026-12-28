package il.ozerishi;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.ContactsContract;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** גיבוי אנשי הקשר לקובץ vcf בתיקיית העוזר. המערכת עצמה כותבת את הכרטיסים, כך שכל השדות נשמרים. */
final class ContactsFile {
    private ContactsFile() { }

    /** כמה בכל בקשה: כתובת ארוכה מדי לא עוברת בין תהליכים. */
    private static final int CHUNK = 50;

    /** n[0] = כמה נשמרו. null = אין אנשי קשר. */
    static File save(Context c, int[] n, Updater.Progress progress) throws IOException {
        List<String> keys = new ArrayList<>();
        Cursor q = c.getContentResolver().query(ContactsContract.Contacts.CONTENT_URI, new String[]{ContactsContract.Contacts.LOOKUP_KEY}, null, null, null);
        if (q != null) {
            try {
                while (q.moveToNext()) if (q.getString(0) != null) keys.add(q.getString(0));
            } finally {
                q.close();
            }
        }
        if (keys.isEmpty()) return null;
        File d = new File(Files.dataDir(c), "contacts");
        if (!d.isDirectory() && !d.mkdirs()) throw new IOException("התיקייה לא נוצרה: " + d.getPath());
        File f = new File(d, "אנשי קשר " + new SimpleDateFormat("yyyy-MM-dd HH-mm", Locale.US).format(new Date()) + ".vcf"), tmp = new File(d, "contacts.tmp");
        OutputStream out = new FileOutputStream(tmp);
        try {
            for (int i = 0; i < keys.size(); i += CHUNK) {
                if (progress != null) progress.onProgress((int) (100L * i / keys.size()));
                StringBuilder b = new StringBuilder();
                for (int k = i; k < keys.size() && k < i + CHUNK; k++) b.append(k > i ? ":" : "").append(keys.get(k));
                Uri u = Uri.withAppendedPath(ContactsContract.Contacts.CONTENT_MULTI_VCARD_URI, Uri.encode(b.toString())).buildUpon()
                        .appendQueryParameter("no_photo", "true").build();
                android.content.res.AssetFileDescriptor a = c.getContentResolver().openAssetFileDescriptor(u, "r");
                if (a == null) throw new IOException("אין גישה לאנשי הקשר");
                FileInputStream in = a.createInputStream();
                try {
                    byte[] buf = new byte[16 * 1024];
                    for (int r; (r = in.read(buf)) > 0; ) out.write(buf, 0, r);
                } finally {
                    in.close();
                    a.close();
                }
            }
        } finally {
            out.close();
        }
        n[0] = count(tmp);
        if (n[0] == 0) throw new IOException("לא נשמר אף איש קשר");
        if (!tmp.renameTo(f)) throw new IOException("הקובץ לא נשמר: " + f.getPath());
        return f;
    }

    /** כמה כרטיסים באמת נכתבו. */
    private static int count(File f) throws IOException {
        java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new FileInputStream(f), "UTF-8"));
        try {
            int n = 0;
            for (String l; (l = r.readLine()) != null; ) if (l.trim().equalsIgnoreCase("BEGIN:VCARD")) n++;
            return n;
        } finally {
            r.close();
        }
    }
}
