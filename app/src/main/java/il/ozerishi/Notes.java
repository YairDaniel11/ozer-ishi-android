package il.ozerishi;

import android.content.Context;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** פתקים: קובץ טקסט פשוט (שורה לכל פתק: זמן<TAB>טקסט) בתיקיית העבודה, כדי שאפשר לגבות ולקרוא גם מבחוץ. */
final class Notes {
    private final File file;

    Notes(Context c) {
        file = new File(Files.dataDir(c), "notes.txt");
    }

    static final class Note {
        final long time;
        final String text;

        Note(long t, String s) {
            time = t;
            text = s;
        }

        String when() {
            return new SimpleDateFormat("d/M HH:mm", Locale.ROOT).format(new Date(time));
        }
    }

    synchronized void add(String text) throws java.io.IOException {
        String clean = text.replace('\n', ' ').replace('\t', ' ').trim();
        Files.writeUtf8(file, System.currentTimeMillis() + "\t" + clean + "\n", true);
    }

    /** כל הפתקים, החדש קודם. */
    synchronized List<Note> all() {
        List<Note> out = new ArrayList<>();
        if (!file.isFile()) return out;
        try {
            for (String line : Files.readUtf8(file).split("\n")) {
                int tab = line.indexOf('\t');
                if (tab <= 0) continue;
                try {
                    out.add(0, new Note(Long.parseLong(line.substring(0, tab)), line.substring(tab + 1)));
                } catch (NumberFormatException ignored) {
                }
            }
        } catch (java.io.IOException ignored) {
        }
        return out;
    }

    synchronized void clear() {
        // לא מוחקים לגמרי: שומרים עותק אחרון למקרה של טעות
        if (file.isFile()) {
            File bak = new File(file.getParentFile(), "notes.bak.txt");
            bak.delete();
            file.renameTo(bak);
        }
    }
}
