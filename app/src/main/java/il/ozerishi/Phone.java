package il.ozerishi;

import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.database.Cursor;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Looper;
import android.os.StatFs;
import android.provider.CallLog;
import android.provider.ContactsContract;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** מידע ופעולות מהטלפון: יומן שיחות, הודעות נכנסות, אפליקציות, WiFi/בלוטות', אחסון ומיקום. */
final class Phone {
    private Phone() { }

    // ---------- יומן שיחות ----------

    /** שיר (קובץ שמע) מ-MediaStore. score = כמה טוב הוא מתאים לחיפוש. */
    static final class Song {
        final long id;
        final String title, artist, path;
        int score;
        int miss; // מילים מהבקשה שאין בשיר

        Song(long id, String title, String artist, String path) {
            this.id = id;
            this.title = title;
            this.artist = artist;
            this.path = path;
        }

        String label() {
            return artist != null && artist.length() > 0 && !artist.startsWith("<") ? title + " - " + artist : title;
        }
    }

    /**
     * שירים שמתאימים למילים (בשם השיר, האמן, האלבום או שם הקובץ), הטוב קודם. כל מילה בחיפוש צריכה להתאים
     * (בלי תלות בניקוד ובאותיות סופיות, ושגיאה של אות אחת מותרת במילה ארוכה). זורק SecurityException בלי הרשאה.
     */
    static final char BY_ARTIST = 'a', BY_FOLDER = 'f', BY_ALL = '*';

    /**
     * כל השירים של אמן (by=BY_ARTIST), של תיקייה או אלבום (BY_FOLDER), או כל השירים (BY_ALL).
     * כל מילות החיפוש חייבות להופיע בשם האמן / התיקייה / האלבום. ממוין לפי תיקייה ושם קובץ.
     * name[0] מקבל את השם כפי שנמצא (למשל שם התיקייה המלא).
     */
    static List<Song> songsBy(Context c, String query, char by, String[] name) {
        List<Indexed> all = songIndex(c), more;
        List<Song> l = songsByIndex(all, query, by, name);
        return l.isEmpty() && (more = withDisk(c)) != all ? songsByIndex(more, query, by, name) : l;
    }

    private static List<Song> songsByIndex(List<Indexed> all, String query, char by, String[] name) {
        List<String> qw = new ArrayList<>();
        for (String w : Commands.tokens(query)) {
            String k = Commands.key1(w);
            if (k.length() > 0 && !k.matches("^(של|את|ה|ו)$")) qw.add(k);
        }
        List<Song> out = new ArrayList<>();
        if (by != BY_ALL && qw.isEmpty()) return out;
        for (Indexed e : all) {
            String[] fields = by == BY_ARTIST ? new String[]{e.artist}
                    : by == BY_FOLDER ? new String[]{e.folder, e.album}
                    : new String[0];
            String hit = null;
            for (String field : fields) {
                if (field == null || field.startsWith("<")) continue; // "<unknown>"
                if (allWords(qw, field)) { hit = field; break; }
            }
            if (by != BY_ALL && hit == null) continue;
            if (name != null && name[0] == null) name[0] = hit;
            out.add(new Song(e.id, e.title, e.artist, e.path));
        }
        // אמן שלא רשום בשדה האמן (הרבה קבצים: "ראובן כהן - ניגון" עם אמן <unknown> או באנגלית) - לפי שם השיר והקובץ
        if (by == BY_ARTIST && out.isEmpty()) {
            for (Indexed e : all) {
                if (allWords(qw, e.title) || allWords(qw, e.file) || e.folder != null && allWords(qw, e.folder)) out.add(new Song(e.id, e.title, e.artist, e.path));
            }
            // name[0] נשאר ריק: הנגן לא יכיר אמן כזה, אז הרשימה מושמעת בתוך העוזר
        }
        java.util.Collections.sort(out, new java.util.Comparator<Song>() {
            @Override public int compare(Song a, Song b) { return a.path.compareTo(b.path); }
        });
        if (by == BY_ALL) java.util.Collections.shuffle(out);
        return out;
    }

    /** רק שירים שהקובץ שלהם קיים: אחרי העברה או מחיקה מאגר המדיה עוד מחזיק את הישנים. עד 300 נבדקים. */
    static List<Song> present(List<Song> l) {
        if (testSongs != null) return l;
        List<Song> out = new ArrayList<>();
        int i = 0;
        for (Song s : l) if (i++ >= 300 || new java.io.File(s.path).isFile()) out.add(s);
        return out;
    }

    /** המזהה של השיר במאגר המדיה עכשיו (סריקה מחליפה מזהים, ואז הנגן לא מוצא את הקובץ). */
    static long freshId(Context c, Song s) {
        if (testSongs != null) return s.id;
        android.database.Cursor q = null;
        try {
            q = c.getContentResolver().query(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, new String[]{"_id"}, "_data=?", new String[]{s.path}, null);
            if (q != null && q.moveToFirst()) return q.getLong(0);
        } catch (Throwable ignored) {
        } finally {
            if (q != null) q.close();
        }
        return s.id;
    }

    private static String namedPath, named;

    /** "שיר - זמר" לפי הקובץ, כשהאינדקס כבר נבנה. null = לא ידוע (הקלטה, או שיר חדש). */
    static String songName(String path) {
        if (path.equals(namedPath)) return named;
        List<Indexed> l = songIndex;
        if (l == null) return null;
        String n = null;
        for (Indexed x : l) if (path.equals(x.path)) {
            boolean by = x.artist != null && x.artist.length() > 0 && !x.artist.startsWith("<");
            n = x.title + (by ? " - " + x.artist : "");
            break;
        }
        named = n;
        namedPath = path;
        return n;
    }

    private static List<App> players;
    private static long playersAt;

    static synchronized void playersChanged() { players = null; }

    /**
     * נגני מוזיקה, בשמות שלהם: מי שפותח קובץ שמע, מי שמוגדר כנגן, מי שמקבל חיפוש שיר, ומי שנותן לרכב ולשעון לעיין בשירים שלו.
     * עד 1.7 רק מי שפותח קובץ, ונגן כמו "ספוטי דוס" לא הופיע בבחירה. אפליקציה אחרת שנבחרה בהגדרות נוספת גם היא.
     */
    static synchronized List<App> players(Context c) {
        List<App> out = new ArrayList<>();
        if (testApps != null) {
            for (App a : apps(c)) if (a.pkg.contains("player")) out.add(a);
            return out;
        }
        if (players != null && System.currentTimeMillis() - playersAt < 5 * 60 * 1000L) return players;
        try {
            PackageManager pm = c.getPackageManager();
            java.util.Set<String> seen = new java.util.HashSet<>();
            seen.add(c.getPackageName());
            Intent[] ways = {new Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("content://media/external/audio/media/1"), "audio/*"),
                    new Intent(Intent.ACTION_VIEW).setDataAndType(android.net.Uri.parse("file:///sdcard/a.mp3"), "audio/mpeg"),
                    new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC), new Intent("android.intent.action.MUSIC_PLAYER"),
                    new Intent(android.provider.MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)};
            for (Intent v : ways) for (ResolveInfo r : pm.queryIntentActivities(v, 0)) {
                String p = r.activityInfo.packageName;
                if (seen.add(p)) out.add(new App(NowPlaying.label(c, p), p, r.activityInfo.name));
            }
            for (ResolveInfo r : pm.queryIntentServices(new Intent("android.media.browse.MediaBrowserService"), 0)) {
                String p = r.serviceInfo.packageName;
                // דפדפנים ואפליקציות מערכת בלי מסך משלהן לא נגנים
                if (pm.getLaunchIntentForPackage(p) != null && seen.add(p)) out.add(new App(NowPlaying.label(c, p), p, r.serviceInfo.name));
            }
            String mine = Prefs.musicApp(c);
            if (mine.length() > 0 && pm.getLaunchIntentForPackage(mine) != null && seen.add(mine)) out.add(new App(NowPlaying.label(c, mine), mine, ""));
        } catch (Throwable ignored) {
        }
        players = out;
        playersAt = System.currentTimeMillis();
        return out;
    }

    /** כל מילות החיפוש (אחרי key1) מופיעות בשדה - בדיוק, בטעות של אות אחת, או כתחילת מילה. */
    private static boolean allWords(List<String> qw, String field) {
        List<String> hay = new ArrayList<>();
        for (String w : Commands.tokens(field)) hay.add(Commands.key1(w));
        for (String q : qw) {
            boolean ok = false;
            for (String h : hay) {
                if (h.equals(q) || (q.length() >= 3 && h.length() >= 3 && (Commands.within1(h, q) || h.startsWith(q)))) {
                    ok = true;
                    break;
                }
            }
            if (!ok) return false;
        }
        return true;
    }

    /** שיר באינדקס: המילים המקופלות של השם, האמן, האלבום ושם הקובץ - מחושבות פעם אחת. */
    private static final class Indexed {
        final long id;
        final String title, artist, path, titleKey, album, folder, file;
        final String[] hay;
        /** מתי נוסף לטלפון (שניות). */
        int added;

        Indexed(long id, String title, String artist, String path, String titleKey, String[] hay, String album) {
            this.id = id;
            this.album = album;
            java.io.File f = new java.io.File(path);
            this.folder = f.getParentFile() == null ? null : f.getParentFile().getName();
            this.file = f.getName().replaceFirst("\\.[^.]+$", "");
            this.title = title;
            this.artist = artist;
            this.path = path;
            this.titleKey = titleKey;
            this.hay = hay;
        }
    }

    /**
     * אינדקס השירים נשמר בזיכרון ונבנה מחדש רק כשמאגר המדיה משתנה. קודם כל חיפוש עבר על כל השירים וקיפל
     * כל מילה מחדש - בטלפון חלש עם הרבה שירים זה לקח דקות (מהפורום, 10.12.2026).
     */
    private static volatile List<Indexed> songIndex;
    private static volatile boolean songsBuilding;
    private static volatile boolean songsDirty = true;
    private static boolean songsWatching;
    private static final Object SONG_LOCK = new Object();

    private static List<Indexed> songIndex(Context c) {
        synchronized (SONG_LOCK) {
            if (!songsWatching && testSongs == null) {
                songsWatching = true;
                try {
                    c.getApplicationContext().getContentResolver().registerContentObserver(
                            android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true,
                            new android.database.ContentObserver(null) {
                                @Override public void onChange(boolean self) { songsDirty = true; }
                            });
                } catch (Throwable t) {
                    Files.log("מעקב אחרי שינויים בשירים נכשל: " + t);
                }
            }
            if (songIndex != null && !songsDirty) return songIndex;
            songsDirty = false;
            songsBuilding = true;
            try {
                return buildIndex(c);
            } finally {
                songsBuilding = false;
            }
        }
    }

    /** לבדיקות: שירים מדומים {אמן, שם, תיקייה}, ואפליקציות מדומות {שם, חבילה}. null = הטלפון האמיתי. */
    static String[][] testSongs, testApps;

    static void resetSongs() {
        synchronized (SONG_LOCK) {
            songIndex = null;
            songsDirty = true;
        }
    }

    private static Indexed indexed(long id, String title, String artist, String album, String path) {
        String file = new java.io.File(path).getName().replaceFirst("\\.[^.]+$", "");
        if (title == null || title.length() == 0) title = file;
        List<String> hay = new ArrayList<>();
        for (String part : new String[]{title, artist, album, file}) {
            if (part == null) continue;
            for (String w : Commands.tokens(part)) {
                String k = Commands.key1(w);
                if (!hay.contains(k)) hay.add(k);
            }
        }
        return new Indexed(id, title, artist, path, Commands.key(title), hay.toArray(new String[0]), album);
    }

    // ---------- שירים שמאגר המדיה של אנדרואיד לא מכיר ----------
    // הועתקו מהמחשב ולא נסרקו, או שיש בתיקייה קובץ ‎.nomedia. בלי זה "לא מצאתי" על שיר שנמצא בטלפון (31.12.2026).

    private static volatile List<String> onDisk = new ArrayList<>();
    private static volatile long diskAt;
    private static final java.util.regex.Pattern AUDIO = java.util.regex.Pattern.compile("(?i).*\\.(mp3|m4a|flac|ogg|opus|wma|aac|wav)");

    /** תיקיות שיש בהן שמע שאינו שירים: נתוני אפליקציות, הודעות קוליות, צלצולים והקלטות. */
    static boolean songFolder(String name) {
        return !name.startsWith(".") && !name.matches("(?i)android|.*whatsapp.*|.*telegram.*|ringtones|notifications|alarms|recordings?|voice ?recorder|call ?recordings?|ozer|lost\\.dir");
    }

    /** קובצי שמע שנראים כמו שיר: סיומת מוכרת, ולפחות חצי מגה. עוצר אחרי max קבצים או בזמן until. */
    static void walk(java.io.File dir, int depth, long until, int max, List<String> out) {
        java.io.File[] l = dir.listFiles();
        if (l == null) return;
        for (java.io.File f : l) {
            if (out.size() >= max || System.currentTimeMillis() > until) return;
            if (f.isDirectory()) {
                if (depth > 0 && songFolder(f.getName())) walk(f, depth - 1, until, max, out);
            } else if (AUDIO.matcher(f.getName()).matches() && !f.getName().startsWith(".") && f.length() > 500 * 1024) out.add(f.getPath());
        }
    }

    private static void addFromDisk(Context c, List<Indexed> list) {
        loadDisk(c);
        if (onDisk.isEmpty()) return;
        java.util.Set<String> known = new java.util.HashSet<>();
        for (Indexed x : list) known.add(x.path);
        for (String p : onDisk) if (known.add(p) && new java.io.File(p).isFile()) list.add(indexed(0, null, null, null, p));
    }

    private static final Object DISK_LOCK = new Object();
    private static boolean diskLoaded;

    /** מה שנמצא בסריקה הקודמת: בפתיחה הבאה השירים האלה מוכרים מיד. */
    private static java.io.File diskList(Context c) {
        return new java.io.File(c.getCacheDir(), "songs-on-disk.txt");
    }

    private static void loadDisk(Context c) {
        if (diskLoaded || testSongs != null) return;
        diskLoaded = true;
        java.io.File f = diskList(c);
        if (!f.isFile()) return;
        List<String> l = new ArrayList<>();
        try (java.io.BufferedReader r = new java.io.BufferedReader(new java.io.InputStreamReader(new java.io.FileInputStream(f), "UTF-8"))) {
            for (String p; (p = r.readLine()) != null; ) if (p.length() > 0) l.add(p);
        } catch (Throwable t) {
            Files.log("רשימת שירים מהסריקה: " + t);
        }
        if (onDisk.isEmpty()) onDisk = l;
    }

    private static void saveDisk(Context c, List<String> l) {
        try (java.io.Writer w = new java.io.OutputStreamWriter(new java.io.FileOutputStream(diskList(c)), "UTF-8")) {
            for (String p : l) w.write(p + "\n");
        } catch (Throwable t) {
            Files.log("שמירת שירים מהסריקה: " + t);
        }
    }

    /**
     * פעם בחצי שעה לכל היותר, ברקע או לפני שאומרים "לא מצאתי": מה שנמצא נכנס לאינדקס, ונשלח לסריקה כדי שגם הנגנים
     * יכירו אותו.
     */
    private static void scanDisk(Context c) {
        if (testSongs != null) return;
        synchronized (DISK_LOCK) { // סריקה שכבר רצה: מחכים לה
            long t0 = System.currentTimeMillis();
            if (diskAt > 0 && t0 - diskAt < 30 * 60 * 1000L) return;
            List<String> found = new ArrayList<>();
            for (java.io.File r : FileJobs.access(c).roots()) walk(r, 8, t0 + 20000, 20000, found);
            java.util.Set<String> known = new java.util.HashSet<>();
            for (Indexed x : songIndex(c)) if (x.id > 0) known.add(x.path);
            List<String> fresh = new ArrayList<>();
            for (String p : found) if (!known.contains(p)) fresh.add(p);
            diskAt = System.currentTimeMillis();
            if (fresh.equals(onDisk)) return;
            Files.log("שירים שלא במאגר המדיה: " + fresh.size() + " מתוך " + found.size() + ", " + (diskAt - t0) + "ms");
            onDisk = fresh;
            saveDisk(c, fresh);
            songsDirty = true;
            songIndex(c);
            if (!fresh.isEmpty()) try {
                android.media.MediaScannerConnection.scanFile(c.getApplicationContext(), fresh.subList(0, Math.min(fresh.size(), 2000)).toArray(new String[0]), null, null);
            } catch (Throwable t) {
                Files.log("סריקת שירים: " + t);
            }
        }
    }

    /** האינדקס אחרי סריקת הדיסק, גם אם היא רצה עכשיו ברקע. */
    private static List<Indexed> withDisk(Context c) {
        scanDisk(c);
        return songIndex(c);
    }

    /** כמה שירים יש באינדקס; ‎-1 = עוד לא נבנה. */
    static int songCount() {
        List<Indexed> l = songIndex;
        return l == null ? -1 : l.size();
    }

    private static List<Indexed> buildIndex(Context c) {
        if (testSongs != null) {
            List<Indexed> list = new ArrayList<>();
            for (int i = 0; i < testSongs.length; i++) {
                String[] s = testSongs[i];
                list.add(indexed(i + 1, s[1], s[0], s[2], "/sdcard/Music/" + s[2] + "/" + s[1] + ".mp3"));
            }
            songIndex = list;
            return list;
        }
        {
            long t0 = System.currentTimeMillis();
            List<Indexed> list = new ArrayList<>();
            String[] cols = {android.provider.MediaStore.Audio.Media._ID, android.provider.MediaStore.Audio.Media.TITLE,
                    android.provider.MediaStore.Audio.Media.ARTIST, android.provider.MediaStore.Audio.Media.ALBUM,
                    android.provider.MediaStore.Audio.Media.DATA,
                    android.provider.MediaStore.Audio.Media.DATE_ADDED};
            Cursor cur = c.getContentResolver().query(android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols,
                    // קובץ שהמערכת לא הצליחה לקרוא את האורך שלו (0 או ריק) הוא עדיין שיר
                    "(" + android.provider.MediaStore.Audio.Media.DURATION + ">20000 OR " + android.provider.MediaStore.Audio.Media.DURATION + " IS NULL OR "
                            + android.provider.MediaStore.Audio.Media.DURATION + "=0)", null, null);
            if (cur == null) {
                songsDirty = true;
                return new ArrayList<>();
            }
            try {
                while (cur.moveToNext()) {
                    String title = cur.getString(1), artist = cur.getString(2), album = cur.getString(3), path = cur.getString(4);
                    if (path == null) continue;
                    Indexed x = indexed(cur.getLong(0), title, artist, album, path);
                    x.added = (int) cur.getLong(5);
                    list.add(x);
                }
            } finally {
                cur.close();
            }
            int known = list.size();
            addFromDisk(c, list);
            songIndex = list;
            Files.log("אינדקס שירים: " + list.size() + " שירים" + (list.size() > known ? " (" + (list.size() - known) + " לא במאגר המדיה)" : "") + ", " + (System.currentTimeMillis() - t0) + "ms");
            return list;
        }
    }

    /** בונה את אינדקס השירים ברקע (בפתיחת האפליקציה), כדי שהבקשה הראשונה לשיר תהיה מהירה. */
    static void warmSongs(final Context c) {
        if (testSongs != null) {
            songIndex(c);
            return;
        }
        String perm = Build.VERSION.SDK_INT >= 33 ? "android.permission.READ_MEDIA_AUDIO"
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (Build.VERSION.SDK_INT >= 23 && c.checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) return;
        if (songsBuilding) return;
        Thread th = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    songIndex(c);
                    songsWarming = false;
                    Meaning.warm(c); // החיפוש לפי צליל מוכן לפני הבקשה הראשונה
                    scanDisk(c);
                } catch (Throwable t) {
                    Files.log("בניית אינדקס שירים נכשלה: " + t);
                } finally {
                    songsWarming = false;
                }
            }
        }, "song-index");
        th.setPriority(Thread.MIN_PRIORITY);
        songsWarming = true;
        th.start();
    }

    private static final java.util.regex.Pattern TRACK = java.util.regex.Pattern.compile("^\\d{1,3}[\\s.\\-_]+"),
            BRACKETS = java.util.regex.Pattern.compile("[(\\[][^)\\]]*[)\\]]"), SPACES = java.util.regex.Pattern.compile("\\s+");

    private static String bare(String title) {
        String s = title;
        if (s.length() > 0 && Character.isDigit(s.charAt(0))) s = TRACK.matcher(s).replaceFirst("");
        if (s.indexOf('(') >= 0 || s.indexOf('[') >= 0) s = BRACKETS.matcher(s).replaceAll(" ");
        return (s.indexOf("  ") >= 0 ? SPACES.matcher(s).replaceAll(" ") : s).trim();
    }

    private static List<Indexed> namesOf;
    private static List<String[]> names;

    /**
     * בקשה מיד בפתיחה: האינדקס נבנה ברקע, וזמר או שיר עוד לא מוכרים. מחכה לו קצת, לא מהתהליכון הראשי.
     * true = האינדקס מוכן עכשיו.
     */
    static boolean awaitSongs(long ms) {
        if (songIndex != null) return true;
        if (testSongs != null || android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return false;
        long end = System.currentTimeMillis() + ms;
        while (songIndex == null && System.currentTimeMillis() < end) {
            try {
                Thread.sleep(40);
            } catch (InterruptedException e) {
                return false;
            }
            if (songIndex == null && !songsWarming && !songsBuilding) return false; // אין הרשאה, או שהבנייה נכשלה
        }
        return songIndex != null;
    }

    static volatile boolean songsWarming;

    /** האינדקס כבר בזיכרון (בלי לבנות אותו). */
    static boolean songsReady() {
        return songIndex != null;
    }

    /**
     * {שם השיר, אמן, אמן משם הקובץ, תיקייה} לכל שיר, מהאינדקס שכבר בזיכרון; אותו אובייקט כל עוד האינדקס לא השתנה.
     * null = האינדקס עוד לא נבנה (הבנייה מתחילה ברקע).
     */
    static synchronized List<String[]> songNames(Context c) {
        List<Indexed> idx = songIndex;
        if (songsDirty || idx == null) warmSongs(c);
        idx = songIndex;
        if (idx == null) return null;
        if (idx == namesOf) return names;
        List<String[]> out = new ArrayList<>(idx.size());
        for (Indexed e : idx) {
            // "ראובן כהן - ניגון" בלי שדה אמן: האמן הוא החלק הראשון
            String title = e.title, by = null;
            int dash = title.indexOf(" - ");
            if (dash > 1 && dash < title.length() - 4) {
                by = title.substring(0, dash).trim();
                title = title.substring(dash + 3).trim();
            }
            // "03 - אשרי האיש (קליפ רשמי)": בלי מספר הרצועה ובלי הסוגריים
            String bare = bare(title);
            if (bare.length() > 1) title = bare;
            if (by != null && by.matches("\\d+")) by = null;
            boolean unknown = e.artist == null || e.artist.startsWith("<");
            out.add(new String[]{title, unknown ? by : e.artist, by, e.folder});
        }
        namesOf = idx;
        return names = out;
    }

    /** שמות השירים לרמזים של ההכתבה: מה שהושמע מהעוזר, ואחריו מה שנוסף לאחרונה. */
    static List<String> songHints(Context c) {
        List<Indexed> idx = songIndex;
        List<String> out = new ArrayList<>(played(c));
        if (idx == null) return out;
        idx = new ArrayList<>(idx);
        java.util.Collections.sort(idx, new java.util.Comparator<Indexed>() {
            @Override public int compare(Indexed a, Indexed b) { return a.added == b.added ? 0 : a.added > b.added ? -1 : 1; }
        });
        for (int i = 0; i < idx.size() && i < 6000; i++) {
            String t = idx.get(i).title;
            int dash = t.indexOf(" - ");
            if (dash > 1 && dash < t.length() - 4) t = t.substring(dash + 3);
            out.add(bare(t));
        }
        return out;
    }

    private static final int PLAYED = 200;

    private static synchronized List<String> played(Context c) {
        List<String> out = new ArrayList<>();
        if (testSongs != null) return out;
        java.io.File f = new java.io.File(c.getFilesDir(), "songs-played.txt");
        if (!f.exists()) return out;
        try {
            for (String l : Files.readUtf8(f).split("\n")) if (l.length() > 0) out.add(l);
        } catch (Exception e) {
            Files.log("השירים האחרונים: " + Files.why(e));
        }
        return out;
    }

    /** שיר שהושמע מהעוזר עולה לראש הרשימה של הרמזים. */
    static synchronized void addPlayed(Context c, String title) {
        if (testSongs != null || title == null) return;
        String t = title.replace('\n', ' ').trim();
        List<String> l = played(c);
        l.remove(t);
        l.add(0, t);
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < l.size() && i < PLAYED; i++) b.append(l.get(i)).append('\n');
        try {
            Files.writeUtf8(new java.io.File(c.getFilesDir(), "songs-played.txt"), b.toString(), false);
        } catch (Exception e) {
            Files.log("השירים האחרונים: " + Files.why(e));
        }
    }

    static List<Song> songs(Context c, String query, int max) {
        List<Indexed> all = songIndex(c), more;
        List<Song> l = score(all, query, max);
        // לפני "לא מצאתי": גם מה שמאגר המדיה לא מכיר
        return l.isEmpty() && (more = withDisk(c)) != all ? score(more, query, max) : l;
    }

    /**
     * חיפוש בלי לחכות: באינדקס שכבר בזיכרון, גם אם הוא קצת ישן (ובונה אותו מחדש ברקע אם צריך).
     * null = עדיין אין אינדקס. "לא הבנתי" חיכה 8 שניות לחיפוש שירים בכל בקשה (מהיומן, 16.12.2026).
     */
    static List<Song> songsQuick(Context c, String query, int max) {
        List<Indexed> idx = songIndex;
        if (songsDirty || idx == null) warmSongs(c);
        return idx == null ? null : score(idx, query, max);
    }

    private static List<Song> score(List<Indexed> index, String query, int max) {
        List<String> qw = new ArrayList<>();
        for (String w : Commands.tokens(query)) {
            String k = Commands.key1(w);
            if (k.length() > 0 && !k.matches("^(של|את|ה|ו)$")) qw.add(k);
        }
        List<Song> out = new ArrayList<>();
        if (qw.isEmpty()) return out;
        String qKey = Commands.key(query);
        int allowMiss = qw.size() >= 3 ? 1 : 0; // שם שנשמע לא נכון ("סלסון" במקום "ששון") - מילה אחת יכולה לחסור
        for (Indexed e : index) {
            int score = 0, miss = 0;
            for (String q : qw) {
                int best = 0;
                for (String h : e.hay) {
                    if (h.equals(q)) { best = 3; break; }
                    else if (q.length() >= 3 && h.length() >= 3 && Commands.within1(h, q)) best = Math.max(best, 2);
                    else if (q.length() >= 3 && h.startsWith(q)) best = Math.max(best, 1);
                }
                if (best == 0 && ++miss > allowMiss) break;
                score += best;
            }
            if (miss > allowMiss) continue;
            if (e.titleKey.equals(qKey)) score += 5; // שם השיר בדיוק
            Song s = new Song(e.id, e.title, e.artist, e.path);
            s.score = score;
            s.miss = miss;
            out.add(s);
        }
        java.util.Collections.sort(out, new java.util.Comparator<Song>() {
            @Override public int compare(Song a, Song b) { return b.score - a.score; }
        });
        while (out.size() > max) out.remove(out.size() - 1);
        return out;
    }

    /**
     * המשפט הוא שם השיר, או הזמר והשיר, ולא יותר: "ראובן כהן ניגון". בלי זה כל משפט רגיל דומה לשיר כלשהו
     * כשיש בטלפון אלפי שירים.
     */
    static boolean named(Song s, String query) {
        List<String> q = new ArrayList<>(), title = new ArrayList<>(), by = new ArrayList<>();
        for (String w : Commands.tokens(query)) if (!w.equals("של") && !w.equals("את")) q.add(Commands.key1(w));
        for (String w : Commands.tokens(s.title.replaceAll("[(\\[][^)\\]]*[)\\]]", " "))) if (!w.equals("של") && !w.equals("את") && !w.matches("\\d+")) title.add(Commands.key1(w));
        if (s.artist != null && !s.artist.startsWith("<")) for (String w : Commands.tokens(s.artist)) by.add(Commands.key1(w));
        if (title.isEmpty() || q.size() > title.size() + by.size()) return false;
        int ofTitle = 0, ofBy = 0;
        for (String w : title) if (has(q, w)) ofTitle++;
        for (String w : by) if (!has(title, w) && has(q, w)) ofBy++;
        for (String w : q) if (!has(title, w) && !has(by, w)) return false;
        return ofTitle == title.size() ? title.size() > 1 || ofBy > 0 : ofBy > 0 && ofTitle > 0;
    }

    private static boolean has(List<String> l, String w) {
        for (String x : l) if (x.equals(w) || w.length() >= 4 && x.length() >= 4 && Commands.within1(x, w)) return true;
        return false;
    }

    static final class Call {
        final String number, name;
        final long time;
        final int type;

        Call(String number, String name, long time, int type) {
            this.number = number;
            this.name = name;
            this.time = time;
            this.type = type;
        }

        String who() { return name != null && name.length() > 0 ? name : number; }

        String typeName() {
            switch (type) {
                case CallLog.Calls.MISSED_TYPE: return "לא נענתה";
                case CallLog.Calls.OUTGOING_TYPE: return "יוצאת";
                default: return "נכנסת";
            }
        }
    }

    /** השיחות האחרונות (החדשה קודם). missedOnly = רק שלא נענו. זורק SecurityException בלי הרשאה. */
    static List<Call> calls(Context c, boolean missedOnly, boolean incomingOnly, int max) {
        List<Call> out = new ArrayList<>();
        String sel = missedOnly ? CallLog.Calls.TYPE + "=" + CallLog.Calls.MISSED_TYPE
                : incomingOnly ? CallLog.Calls.TYPE + " IN (" + CallLog.Calls.MISSED_TYPE + "," + CallLog.Calls.INCOMING_TYPE + ")" : null;
        Cursor cur = c.getContentResolver().query(CallLog.Calls.CONTENT_URI,
                new String[]{CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE, CallLog.Calls.TYPE},
                sel, null, CallLog.Calls.DATE + " DESC");
        if (cur == null) return out;
        try {
            while (cur.moveToNext() && out.size() < max) {
                String num = cur.getString(0);
                if (num == null || num.length() == 0) num = "מספר חסוי";
                out.add(new Call(num, cur.getString(1), cur.getLong(2), cur.getInt(3)));
            }
        } finally {
            cur.close();
        }
        return out;
    }

    // ---------- הודעות נכנסות ----------

    static final class Sms {
        final String number, name, body;
        final long time;
        final boolean read;

        Sms(String number, String name, String body, long time, boolean read) {
            this.number = number;
            this.name = name;
            this.body = body;
            this.time = time;
            this.read = read;
        }

        String who() { return name != null ? name : number; }
    }

    /** הודעות מתיבת הדואר הנכנס (החדשה קודם). from = סינון לפי שם/מספר (או null). */
    static List<Sms> inbox(Context c, boolean unreadOnly, String from, int max) {
        List<Sms> out = new ArrayList<>();
        Cursor cur = c.getContentResolver().query(Uri.parse("content://sms/inbox"),
                new String[]{"address", "body", "date", "read"}, unreadOnly ? "read=0" : null, null, "date DESC");
        if (cur == null) return out;
        try {
            int scanned = 0;
            java.util.Map<String, String> names = new java.util.HashMap<>();
            String f = from != null ? Contacts.norm(from) : null;
            while (cur.moveToNext() && out.size() < max && scanned < 300) {
                scanned++;
                String num = cur.getString(0);
                String name;
                if (names.containsKey(num)) name = names.get(num);
                else {
                    name = contactName(c, num);
                    names.put(num, name);
                }
                if (from != null) {
                    boolean match = (name != null && Contacts.score(Contacts.norm(name), f) > 0)
                            || (num != null && num.replaceAll("\\D", "").endsWith(from.replaceAll("\\D", "")) && from.matches(".*\\d{4,}.*"));
                    if (!match) continue;
                }
                out.add(new Sms(num, name, cur.getString(1), cur.getLong(2), cur.getInt(3) != 0));
            }
        } finally {
            cur.close();
        }
        return out;
    }

    /** שם איש הקשר לפי מספר, או null (גם כשאין הרשאה). */
    static String contactName(Context c, String number) {
        if (number == null || number.length() == 0) return null;
        try {
            Cursor cur = c.getContentResolver().query(
                    Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number)),
                    new String[]{ContactsContract.PhoneLookup.DISPLAY_NAME}, null, null, null);
            if (cur == null) return null;
            try {
                return cur.moveToFirst() ? cur.getString(0) : null;
            } finally {
                cur.close();
            }
        } catch (Throwable t) {
            return null;
        }
    }

    // ---------- אפליקציות ----------

    static final class App {
        final String label, pkg, cls;

        App(String label, String pkg, String cls) {
            this.label = label;
            this.pkg = pkg;
            this.cls = cls;
        }

        Intent intent() {
            return new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                    .setClassName(pkg, cls).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        }
    }

    /** כינויים בעברית -> מילים שמופיעות בשם האנגלי או בשם החבילה. */
    private static final String[][] ALIASES = {
            {"מצלמה", "camera"}, {"גלריה", "gallery"}, {"תמונות", "gallery"}, {"מחשבון", "calculator"},
            {"שעון", "clock"}, {"שעון מעורר", "clock"}, {"הגדרות", "settings"}, {"לוח שנה", "calendar"}, {"יומן", "calendar"},
            {"אנשי קשר", "contacts"}, {"הודעות", "messag"}, {"מסרונים", "mms"}, {"טלפון", "dialer"}, {"חייגן", "dialer"},
            {"רדיו", "radio"}, {"מוזיקה", "music"}, {"נגן", "music"}, {"קבצים", "file"}, {"מנהל קבצים", "file"},
            {"ווטסאפ", "whatsapp"}, {"וואטסאפ", "whatsapp"}, {"ויז", "waze"}, {"מפות", "maps"}, {"דפדפן", "browser"},
            {"מקליט", "recorder"}, {"רשמקול", "recorder"}, {"פנס", "flashlight"}, {"מצפן", "compass"}, {"מזג אוויר", "weather"},
            {"הקלטות", "recorder"}, {"וידאו", "video"}, {"פתקים", "notes"}, {"מקלדת", "keyboard"}};

    /** האם מותקנת אפליקציה בשם החבילה הזה, לפי הטלפון המדומה של הבדיקות; null = לשאול את המערכת. */
    static Boolean testHas(String pkg) {
        if (testApps == null) return null;
        for (String[] a : testApps) if (a[1].equals(pkg)) return true;
        return false;
    }

    static List<App> apps(Context c) {
        List<App> out = new ArrayList<>();
        if (testApps != null) {
            for (String[] a : testApps) out.add(new App(a[0], a[1], a[1] + ".Main"));
            return out;
        }
        PackageManager pm = c.getPackageManager();
        Intent i = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        for (ResolveInfo r : pm.queryIntentActivities(i, 0)) {
            CharSequence l = r.loadLabel(pm);
            out.add(new App(l == null ? r.activityInfo.packageName : l.toString(), r.activityInfo.packageName, r.activityInfo.name));
        }
        return out;
    }

    /** האפליקציה שהכי מתאימה לשם שנאמר, או null. */
    static App findApp(Context c, String query) {
        String q = Contacts.norm(query.replaceFirst("^(את |אפליקציית |האפליקציה |אפליקציה |יישום )", ""));
        if (q.length() == 0) return null;
        String alias = null;
        for (String[] a : ALIASES) {
            String k = Contacts.norm(a[0]);
            if (q.equals(k) || q.equals("ה" + k)) alias = a[1];
        }
        // "פתח מוזיקה" / "פתח נגן": הנגן שנבחר בהגדרות, לא נגן המערכת
        if ("music".equals(alias)) {
            String chosen = Prefs.musicApp(c);
            if (chosen.length() > 0) {
                for (App a : apps(c)) if (a.pkg.equals(chosen)) return a;
            }
        }
        App best = null;
        int bestScore = 0;
        for (App a : apps(c)) {
            if (a.pkg.equals(c.getPackageName())) continue;
            String label = Contacts.norm(a.label).toLowerCase(Locale.ROOT);
            if (label.length() < 2) continue;
            String pkg = a.pkg.toLowerCase(Locale.ROOT);
            int s = 0;
            if (label.equals(q)) s = 100;
            else if (label.startsWith(q) || q.startsWith(label)) s = 80;
            else if (label.contains(q)) s = 60;
            else if (alias != null && (label.contains(alias) || pkg.contains(alias))) s = 50;
            else if (q.length() >= 3 && Contacts.editDistance(label, q) <= 1) s = 40;
            else if (q.matches("[a-z0-9 ]+") && pkg.contains(q.replace(" ", ""))) s = 30;
            if (s > bestScore) {
                best = a;
                bestScore = s;
            }
        }
        return best;
    }

    // ---------- WiFi ובלוטות' ----------

    /** null בהצלחה; "settings" אם צריך לפתוח הגדרות (אנדרואיד חדש); אחרת הודעת שגיאה. לפני הדלקה: WifiGuard. */
    @SuppressWarnings("deprecation")
    static String wifi(Context c, boolean on) {
        if (Build.VERSION.SDK_INT >= 29) return "settings";
        try {
            WifiManager wm = (WifiManager) c.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (wm == null) return "אין WiFi במכשיר.";
            return wm.setWifiEnabled(on) ? null : "settings";
        } catch (Throwable t) {
            return "settings";
        }
    }

    @SuppressWarnings({"deprecation", "MissingPermission"})
    static String bluetooth(boolean on) {
        BluetoothAdapter a = BluetoothAdapter.getDefaultAdapter();
        if (a == null) return "אין בלוטות' במכשיר.";
        if (Build.VERSION.SDK_INT >= 31) return "settings";
        try {
            boolean ok = on ? a.enable() : a.disable();
            return ok ? null : "settings";
        } catch (Throwable t) {
            return "settings";
        }
    }

    // ---------- אחסון ----------

    /** [פנוי, סה"כ] בבתים של האחסון הראשי (הזיכרון הפנימי לקבצים). */
    static long[] storage() {
        StatFs s = new StatFs(Environment.getExternalStorageDirectory().getPath());
        return new long[]{s.getAvailableBytes(), s.getTotalBytes()};
    }

    static String size(long bytes) {
        double gb = bytes / (1024.0 * 1024 * 1024);
        if (gb >= 1) return String.format(Locale.ROOT, "%.1f GB", gb);
        return (bytes / (1024 * 1024)) + " MB";
    }

    // ---------- מיקום ----------

    /** המיקום האחרון שידוע למכשיר (החדש מבין הספקים), או null. */
    @SuppressWarnings("MissingPermission")
    static Location lastLocation(Context c) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null) return null;
        Location best = null;
        for (String p : new String[]{LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER}) {
            try {
                Location l = lm.getLastKnownLocation(p);
                if (l != null && (best == null || l.getTime() > best.getTime())) best = l;
            } catch (Throwable ignored) {
            }
        }
        return best;
    }

    interface OnLocation {
        /** l = null אם לא נמצא בזמן. נקרא בתהליכון הראשי. */
        void done(Location l);
    }

    /** מבקש מיקום חדש מה-GPS (עד 90 שניות). זורק SecurityException בלי הרשאה. */
    @SuppressWarnings({"deprecation", "MissingPermission"})
    static void requestLocation(Context c, final OnLocation cb) {
        final LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        if (lm == null || !lm.isProviderEnabled(LocationManager.GPS_PROVIDER)) {
            cb.done(null);
            return;
        }
        final android.os.Handler h = new android.os.Handler(Looper.getMainLooper());
        final boolean[] finished = {false};
        final LocationListener l = new LocationListener() {
            @Override public void onLocationChanged(Location loc) {
                if (finished[0]) return;
                finished[0] = true;
                lm.removeUpdates(this);
                cb.done(loc);
            }
            @Override public void onStatusChanged(String p, int s, Bundle b) { }
            @Override public void onProviderEnabled(String p) { }
            @Override public void onProviderDisabled(String p) { }
        };
        h.post(new Runnable() {
            @Override public void run() {
                try {
                    lm.requestSingleUpdate(LocationManager.GPS_PROVIDER, l, Looper.getMainLooper());
                } catch (Throwable t) {
                    finished[0] = true;
                    cb.done(null);
                }
            }
        });
        h.postDelayed(new Runnable() {
            @Override public void run() {
                if (finished[0]) return;
                finished[0] = true;
                lm.removeUpdates(l);
                cb.done(null);
            }
        }, 90000);
    }

    static boolean gpsEnabled(Context c) {
        LocationManager lm = (LocationManager) c.getSystemService(Context.LOCATION_SERVICE);
        return lm != null && lm.isProviderEnabled(LocationManager.GPS_PROVIDER);
    }

    /** העיר הקרובה ברשימת זמני היום: [אינדקס, מרחק בק"מ]. */
    static double[] nearestCity(double lat, double lon) {
        int best = 0;
        double bestD = Double.MAX_VALUE;
        for (int i = 0; i < Zmanim.CITIES.length; i++) {
            float[] r = new float[1];
            Location.distanceBetween(lat, lon, Zmanim.CITIES[i].lat, Zmanim.CITIES[i].lon, r);
            if (r[0] < bestD) {
                bestD = r[0];
                best = i;
            }
        }
        return new double[]{best, bestD / 1000.0};
    }
}
