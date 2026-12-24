package il.ozerishi;

import android.content.Intent;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * החלון של "רשימת שירים": כל השירים של זמר (או כל השירים שבטלפון), ולחיצה על שיר מנגנת אותו - בנגן שבהגדרות,
 * ואם אין כזה, בתוך העוזר, והשירים שאחריו ממשיכים.
 */
final class SongList {
    private SongList() { }

    /** מה להציג: סוג החיפוש (Phone.BY_*) והשם. */
    static String arg(char by, String q) {
        return by + "|" + q;
    }

    static void open(final MainActivity a, final Ui ui, String arg) {
        final char by = arg.charAt(0);
        final String q = arg.substring(2);
        new Thread(new Runnable() {
            @Override public void run() {
                List<Phone.Song> l;
                try {
                    l = Phone.present(Phone.songsBy(a, q, by, new String[1]));
                } catch (Throwable t) {
                    Files.log("רשימת שירים: " + t);
                    l = new ArrayList<>();
                }
                if (by == Phone.BY_ALL) {
                    java.util.Collections.sort(l, new java.util.Comparator<Phone.Song>() {
                        @Override public int compare(Phone.Song x, Phone.Song y) { return x.title.compareTo(y.title); }
                    });
                }
                final List<Phone.Song> songs = l;
                a.runOnUiThread(new Runnable() {
                    @Override public void run() { if (!a.isFinishing()) show(a, ui, q, songs); }
                });
            }
        }, "song-list").start();
    }

    private static void show(final MainActivity a, Ui ui, String q, final List<Phone.Song> songs) {
        if (songs.isEmpty()) {
            a.flash("לא מצאתי שירים");
            return;
        }
        List<String> names = new ArrayList<>();
        for (Phone.Song s : songs) names.add(s.label());
        ui.list((q.length() == 0 ? "כל השירים" : q) + " (" + songs.size() + ")", names, new Ui.OnChoose() {
            @Override public void onChoose(int i) { play(a, songs, i); }
        });
    }

    private static void play(final MainActivity a, final List<Phone.Song> songs, final int at) {
        final AssistantPhone as = Core.get(a).assistant;
        new Thread(new Runnable() {
            @Override public void run() {
                final Phone.Song s = songs.get(at);
                Phone.addPlayed(a, s.title);
                final Intent app = as.inMusicApp(as.viewSong(s));
                a.runOnUiThread(new Runnable() {
                    @Override public void run() {
                        if (app != null && a.launch(app)) return;
                        List<File> files = new ArrayList<>();
                        for (int i = at; i < songs.size() && files.size() < 300; i++) files.add(new File(songs.get(i).path));
                        a.playFiles(files);
                    }
                });
            }
        }, "song-play").start();
    }
}
