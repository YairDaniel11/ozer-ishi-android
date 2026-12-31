package il.ozerishi.files.engine;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * כתיבה לכרטיס ב-4.4 עם root. מעטפת su אחת נשארת פתוחה, כדי שהאישור יידרש פעם אחת.
 * כל פקודה נוגעת רק בנתיב בתוך הכרטיס שנבדק ב-works.
 */
final class RootDisk extends Disk {
    private static final String END = "__OZ_END__";
    private final File cache;
    private Process p;
    private OutputStream in;
    private LinkedBlockingQueue<String> lines;
    /** הכרטיס, ואיך ה-root רואה אותו */
    private String card, seen;
    /** ליומן: מה ה-su אמר בפעם האחרונה */
    String why = "";

    RootDisk(File cache) {
        this.cache = cache;
    }

    /** פותח את su ובודק שהוא באמת כותב לכרטיס הזה, ושהאפליקציה רואה את מה שנכתב */
    synchronized boolean works(File root) {
        card = root.getAbsolutePath();
        why = "";
        String[] ways = {card, "/mnt/media_rw/" + root.getName()};
        String name = ".oz-" + Long.toString(System.nanoTime(), 36);
        for (String w : ways) {
            try {
                seen = w;
                File t = new File(root, name);
                int code = run("echo 1 > " + q(w + "/" + name), 60000);
                boolean ok = code == 0 && t.exists();
                if (!ok) why += w + ": " + code + (code == 0 ? " לא נראה" : "") + ". ";
                run("rm -f " + q(w + "/" + name), 20000);
                if (ok) return true;
            } catch (IOException e) {
                why += w + ": " + (e.getCause() != null ? e.getCause() : e) + ". ";
                close();
                return false;
            }
        }
        close();
        return false;
    }

    private static String q(String s) {
        return "'" + s.replace("'", "'\\''") + "'";
    }

    private String path(File f) throws FileError {
        String a = f.getAbsolutePath();
        if (!a.startsWith(card + "/") || (a + "/").contains("/../") || a.indexOf('\n') >= 0) throw new FileError(FileError.Code.READ_ONLY, f);
        return q(seen + a.substring(card.length()));
    }

    private void start() throws IOException {
        if (p != null) return;
        try {
            p = new ProcessBuilder("su").redirectErrorStream(true).start();
        } catch (IOException e) {
            throw new FileError(FileError.Code.ROOT_REFUSED, null, e);
        }
        in = p.getOutputStream();
        final LinkedBlockingQueue<String> l = lines = new LinkedBlockingQueue<>();
        final BufferedReader r = new BufferedReader(new InputStreamReader(p.getInputStream(), "UTF-8"));
        Thread t = new Thread(new Runnable() {
            @Override public void run() {
                try {
                    for (String s; (s = r.readLine()) != null; ) l.add(s);
                } catch (IOException ignored) {
                }
                l.add(END + "-1");
            }
        }, "su-out");
        t.setDaemon(true);
        t.start();
    }

    /** מריץ פקודה ומחזיר את קוד היציאה */
    private synchronized int run(String cmd, long ms) throws IOException {
        begin(cmd);
        return await(ms, null);
    }

    private void begin(String cmd) throws IOException {
        start();
        lines.clear();
        try {
            in.write((cmd + "\necho " + END + "$?\n").getBytes("UTF-8"));
            in.flush();
        } catch (IOException e) {
            close();
            throw new FileError(FileError.Code.ROOT_REFUSED, null, e);
        }
    }

    private interface Tick {
        void tick() throws IOException;
    }

    private int await(long ms, Tick tick) throws IOException {
        long end = System.currentTimeMillis() + ms;
        while (true) {
            String s;
            try {
                s = lines.poll(200, TimeUnit.MILLISECONDS);
            } catch (InterruptedException e) {
                close();
                throw new FileError(FileError.Code.CANCELLED, null);
            }
            if (s != null) {
                int i = s.indexOf(END);
                if (i < 0) {
                    if (why.length() < 300) why += s + ". ";
                    continue;
                }
                int code = Integer.parseInt(s.substring(i + END.length()).trim());
                if (code == -1) {
                    close();
                    throw new FileError(FileError.Code.ROOT_REFUSED, null);
                }
                return code;
            }
            if (tick != null) {
                try {
                    tick.tick();
                } catch (IOException e) {
                    // ביטול: סוגרים את המעטפת, וההעתקה שרצה בה נעצרת
                    close();
                    throw e;
                }
            }
            if (ms > 0 && System.currentTimeMillis() > end) {
                close();
                throw new FileError(FileError.Code.ROOT_REFUSED, null);
            }
        }
    }

    synchronized void close() {
        Process x = p;
        p = null;
        if (x == null) return;
        try {
            in.close();
        } catch (IOException ignored) {
        }
        x.destroy();
    }

    private void must(String cmd, File f) throws IOException {
        if (run(cmd, 60000) != 0) throw new FileError(FileError.Code.READ_ONLY, f);
    }

    /** התוכן נכתב לקובץ זמני בטלפון, וב-close עובר לכרטיס */
    @Override public OutputStream create(final File f) throws IOException {
        if (f.exists()) throw new FileError(FileError.Code.EXISTS, f);
        final String to = path(f);
        final File tmp = File.createTempFile("root", null, cache);
        return new FileOutputStream(tmp) {
            private boolean done;

            @Override public void close() throws IOException {
                if (done) return;
                done = true;
                try {
                    super.close();
                    // ה-root קורא את הקובץ הפרטי שלנו
                    if (run("cat " + q(tmp.getAbsolutePath()) + " > " + to, 0) != 0 || f.length() != tmp.length()) {
                        run("rm -f " + to, 20000);
                        throw new FileError(FileError.Code.NO_SPACE, f);
                    }
                } finally {
                    tmp.delete();
                }
            }
        };
    }

    @Override public synchronized boolean copy(File from, final File to, final Job job) throws IOException {
        final long base = job.bytes, size = from.length();
        String a = from.getAbsolutePath();
        if (a.indexOf('\n') >= 0) return false;
        // ל-root יש לפעמים שמות אחרים לזיכרון של הטלפון
        StringBuilder src = new StringBuilder("S=''; for x in " + q(a));
        if (a.startsWith(card + "/")) src.append(' ').append(q(seen + a.substring(card.length())));
        if (a.startsWith("/storage/emulated/0/")) {
            String in = a.substring("/storage/emulated/0/".length());
            src.append(' ').append(q("/mnt/shell/emulated/0/" + in)).append(' ').append(q("/data/media/0/" + in));
        } else if (a.startsWith("/storage/sdcard0/")) {
            src.append(' ').append(q("/data/media/0/" + a.substring("/storage/sdcard0/".length())));
        }
        src.append("; do if [ -z \"$S\" -a -e \"$x\" ]; then S=\"$x\"; fi; done; cat \"$S\" > ").append(path(to));
        begin(src.toString());
        int code;
        try {
            code = await(0, new Tick() {
                @Override public void tick() throws IOException {
                    job.bytes = base + Math.min(size, to.length());
                    job.progress();
                    job.check();
                }
            });
        } catch (IOException e) {
            try {
                run("rm -f " + path(to), 20000);
            } catch (IOException ignored) {
            }
            throw e;
        }
        if (code == 0 && to.length() == size) return true;
        run("rm -f " + path(to), 20000);
        if (to.getParentFile().getUsableSpace() < size) throw new FileError(FileError.Code.NO_SPACE, to);
        throw new FileError(size > 4294967295L ? FileError.Code.TOO_BIG : FileError.Code.IO, from);
    }

    @Override public void mkdir(File d) throws IOException {
        if (!d.isDirectory()) must("mkdir " + path(d), d);
    }

    @Override public boolean rename(File from, File to) throws IOException {
        if (!from.getAbsolutePath().startsWith(card + "/")) return false;
        if (to.exists() && !Paths.same(from, to)) return false;
        return run("mv " + path(from) + " " + path(to), 60000) == 0 && !(from.exists() && !Paths.same(from, to)) && to.exists();
    }

    @Override public void delete(File f) throws IOException {
        // rmdir ולא rm -r: תיקייה שיש בה משהו לא תימחק בטעות
        must((f.isDirectory() ? "rmdir " : "rm ") + path(f), f);
    }

    @Override public void time(File f, long t) {
        if (t <= 0) return;
        try {
            // הפורמט של touch ב-4.4, ואם הוא לא מוכר, הרגיל
            java.util.Date d = new java.util.Date(t);
            String old = new java.text.SimpleDateFormat("yyyyMMdd.HHmmss", java.util.Locale.US).format(d);
            String std = new java.text.SimpleDateFormat("yyyyMMddHHmm.ss", java.util.Locale.US).format(d);
            run("touch -t " + old + " " + path(f) + " 2>/dev/null || touch -t " + std + " " + path(f), 20000);
        } catch (IOException ignored) {
        }
    }
}
