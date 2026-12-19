// מקור: efrul/ozer-ishi-android ozer13 (Recognizer.importModel, Core.importModel, SettingsActivity.modelRow) - מותאם למבנה שלנו
package il.ozerishi;

import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.regex.Pattern;

/**
 * efrul-port: lite - הגרסה הקלה (APK בלי מודל ההכתבה, gradle -Plite): ייבוא המודל מקובץ zip.
 * <ul>
 * <li>חיפוש אוטומטי של ozer-ishi-asr-model.zip בהורדות, בשורש הזיכרון, בתיקיית העוזר ובכרטיס (ModelSearch);</li>
 * <li>בחירת קובץ (ModelImportActivity, ACTION_GET_CONTENT - קיים מאנדרואיד 4.4);</li>
 * <li>הבקשה "ייבא את מודל ההכתבה" (הקלדה - בלי המודל אין עוד הכתבה) ושורה בהגדרות.</li>
 * </ul>
 * החילוץ בהזרמה לתיקייה זמנית ליד ModelInstaller.dir (files/asr-import), בדיקה מול רשימת התכולה (ModelZip),
 * ורק אז החלפה בשינוי שם - קובץ פגום לא פוגע במה שכבר יש. אחרי הייבוא המודל נטען בלי להפעיל מחדש.
 * הכול בתהליכון רקע; ההתקדמות בשורת המצב של המסך הראשי.
 */
final class ModelImport {
    private ModelImport() {}

    /** הבקשה שמפעילה את הייבוא (גם הכפתורים שולחים אותה). */
    static final String COMMAND = "ייבא את מודל ההכתבה";
    /** הבקשה שמורידה את הקובץ מדף הגרסאות ומייבאת אותו (כפתור "הורדה אוטומטית"). */
    static final String DOWNLOAD = "הורד את מודל ההכתבה";
    /** מפתח בהעדפות: מה כבר הוצע (intro, או הקובץ שנמצא) - כדי לא להציע שוב בכל פתיחה. ב-Backup.EXCLUDED. */
    static final String PREF_OFFERED = "model_offered";
    static final String STATUS_MISSING = "גרסה קלה: אין מודל הכתבה · לייבוא הקלד \"" + COMMAND + "\"";

    private static final Pattern ASK = Pattern.compile(
            "^(תייבא|ייבא|יבא|תיבא|ייבוא|יבוא|טען|תטען|התקן|תתקין|התקנת|הוסף|תוסיף|להתקין|לייבא)( את)? (ה)?מודל (ה)?(הכתבה|דיבור|זיהוי הדיבור)( מקובץ| מהקובץ| מהכרטיס| מההורדות)?"
            + "|(איפה|איך (מייבאים|מתקינים|משיגים|מורידים)( את)?) (ה)?מודל (ה)?הכתבה"
            + "|(ה)?מודל (ה)?הכתבה$");

    private static final Pattern DL = Pattern.compile(
            "^(הורד|תוריד|להוריד|הורדה של|הורדת|תביא|הבא)( את)? (ה)?מודל (ה)?(הכתבה|דיבור|זיהוי הדיבור)( מהאינטרנט| מהרשת| מגיטהאב| מ-?github)?$");

    private static final AtomicBoolean running = new AtomicBoolean();
    /** השלב הראשון (הורדה) של "הורד את מודל ההכתבה"; אחריו אותו ייבוא כמו מקובץ. */
    private static volatile boolean downloading;
    /** אחרי מחיקה מההגדרות: בלי כרטיס הצעה מיד (הקובץ עוד בטלפון, והמשתמש בדיוק מחק). */
    private static volatile boolean quietOnce;
    private static volatile int percent = -1;
    private static Handler main;

    /** נוצר רק כשצריך (המחלקה נטענת גם בבדיקות ה-JVM, דרך הבקשות של העוזר). */
    private static synchronized Handler main() {
        if (main == null) main = new Handler(Looper.getMainLooper());
        return main;
    }

    // ---------- מצב ----------

    /** הגרסה הקלה: המודל לא ארוז ב-APK. */
    static boolean lite(Context c) {
        return !ModelInstaller.bundled(c);
    }

    /** גרסה קלה ועוד לא יובא מודל - אין הכתבה. */
    static boolean missing(Context c) {
        return lite(c) && !ModelInstaller.installed(c);
    }

    static boolean running() {
        return running.get();
    }

    /** הבקשה היא "ייבא את מודל ההכתבה" (או שאלה עליו). Java טהור - נבדק ב-JVM. */
    static boolean isCommand(String t) {
        return t != null && ASK.matcher(t.trim()).matches();
    }

    /** הבקשה היא "הורד את מודל ההכתבה". Java טהור - נבדק ב-JVM. */
    static boolean isDownload(String t) {
        return t != null && DL.matcher(t.trim()).matches();
    }

    // ---------- הסברים ----------

    /** איפה משיגים את הקובץ. */
    static String where() {
        return "מורידים את הקובץ " + ModelSearch.NAME + " (כ-57MB) מדף הגרסאות של עוזר אישי ב-GitHub - מאותה גרסה"
                + " שממנה הורדת את האפליקציה - ומעבירים אותו לטלפון: לתיקיית ההורדות (Download), לכרטיס הזיכרון"
                + " או לתיקיית Ozer (גם בבלוטות' או בכבל). העוזר מוצא אותו לבד, או שבוחרים אותו מהקבצים.";
    }

    /** כרטיס ההסבר עם הכפתורים (גם בלחיצה על המיקרופון בגרסה הקלה). lead = משפט פתיחה, או null. */
    static Assistant.Reply info(Context c, String lead) {
        if (running()) return progressReply();
        Assistant.Reply r = new Assistant.Reply((lead != null ? lead + "\n\n" : "")
                + "זו הגרסה הקלה של עוזר אישי: בקשות בהקלדה עובדות כרגיל, אבל כדי לדבר צריך את מודל ההכתבה"
                + " (כ-70MB בזיכרון הטלפון; אחרי הייבוא הוא עובד בלי אינטרנט).\n\n"
                + "הכי פשוט: \"הורדה אוטומטית\" - העוזר מוריד את הקובץ מהאינטרנט (כ-57MB, עדיף ב-WiFi) ומייבא אותו לבד.\n\n"
                + "בלי אינטרנט בטלפון, או כשהאתר חסום ברשת: " + where()
                + "\n\nאחר כך: הקלד \"" + COMMAND + "\", או בהגדרות ← הכתבה ← \"מודל ההכתבה\".");
        r.title = "מודל ההכתבה לא מותקן";
        r.speech = (lead != null ? lead + " " : "") + "בגרסה הקלה צריך את מודל ההכתבה. אפשר להוריד אותו אוטומטית - הפרטים על המסך.";
        r.act(Assistant.Action.Kind.ASK, "הורדה אוטומטית", DOWNLOAD);
        r.act(Assistant.Action.Kind.ASK, "חיפוש בטלפון", COMMAND);
        r.act(Assistant.Action.Kind.INTENT, "בחירת קובץ", pickerUri(c));
        r.act(Assistant.Action.Kind.INTENT, "דף ההורדה",
                new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.PAGE)).toUri(Intent.URI_INTENT_SCHEME));
        return r;
    }

    private static Assistant.Reply progressReply() {
        Assistant.Reply r = new Assistant.Reply((downloading ? "הורדת מודל ההכתבה כבר רצה" : "ייבוא מודל ההכתבה כבר רץ")
                + (percent >= 0 ? " (" + percent + "%)" : "")
                + ". אודיע כשיסתיים.");
        r.speech = r.text;
        return r;
    }

    static String pickerUri(Context c) {
        return new Intent(c, ModelImportActivity.class).toUri(Intent.URI_INTENT_SCHEME);
    }

    // ---------- הבקשה בקול/בהקלדה ----------

    /** "ייבא את מודל ההכתבה": מחפש את הקובץ ומתחיל, או מסביר מאיפה להביא אותו. null = לא הבקשה הזו. */
    static Assistant.Reply command(AssistantBase a, String t) {
        boolean dl = isDownload(t);
        if (!dl && !isCommand(t)) return null;
        Context c = a.ctx;
        if (!lite(c)) {
            Assistant.Reply r = new Assistant.Reply("מודל ההכתבה ארוז בגרסה הזו של עוזר אישי - אין צורך לייבא אותו.");
            r.speech = r.text;
            return r;
        }
        if (running()) return progressReply();
        if (ModelInstaller.installed(c)) {
            Assistant.Reply r = new Assistant.Reply("מודל ההכתבה כבר מותקן. להחלפה או למחיקה: הגדרות ← הכתבה ← \"מודל ההכתבה\".");
            r.speech = "מודל ההכתבה כבר מותקן.";
            return r;
        }
        if (dl) return download(c);
        File f = find(c);
        if (f == null) return info(c, "לא מצאתי בטלפון את הקובץ " + ModelSearch.NAME + ".");
        start(c, f);
        Assistant.Reply r = new Assistant.Reply("מייבא את מודל ההכתבה מהקובץ " + f.getAbsolutePath() + " (" + mb(f.length())
                + "MB). זה לוקח דקה-שתיים; ההתקדמות בשורת המצב, ואפשר להמשיך להשתמש בעוזר בינתיים.");
        r.title = "ייבוא מודל ההכתבה";
        r.speech = "מייבא את מודל ההכתבה. אודיע כשיסתיים.";
        return r;
    }

    // ---------- הורדה ----------

    /** "הורד את מודל ההכתבה": מתחיל הורדה ברקע, או מסביר למה אי אפשר. */
    static Assistant.Reply download(Context c) {
        if (!Updater.online(c)) return info(c, "אין עכשיו חיבור לאינטרנט, אז אי אפשר להוריד את מודל ההכתבה.");
        if (!startDownload(c)) return progressReply();
        Assistant.Reply r = new Assistant.Reply("מוריד את מודל ההכתבה (כ-57MB) מדף הגרסאות של עוזר אישי, ואז מייבא אותו."
                + " ההתקדמות בשורת המצב, ואפשר להמשיך להשתמש בעוזר בינתיים. אם ההורדה נקטעת, ניסיון נוסף ימשיך מאיפה שנעצרה.");
        r.title = "הורדת מודל ההכתבה";
        r.speech = "מוריד את מודל ההכתבה. אודיע כשיסתיים.";
        return r;
    }

    /** false = הורדה או ייבוא כבר רצים. */
    static boolean startDownload(Context c) {
        if (!running.compareAndSet(false, true)) return false;
        downloading = true;
        percent = 0;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() { downloadWork(app); }
        }, "asr-download").start();
        return true;
    }

    /** תיקיית ההורדה: התיקייה של האפליקציה בזיכרון החיצוני (בלי הרשאות), או הפנימית. */
    private static File downloadDir(Context c) {
        File d = c.getExternalFilesDir("model");
        if (d == null) d = new File(c.getCacheDir(), "model");
        if (!d.isDirectory()) d.mkdirs();
        return d;
    }

    private static void downloadWork(final Context app) {
        final Core core = Core.get(app);
        core.setStatus("מוריד את מודל ההכתבה...");
        File f = null;
        String err = null;
        long t0 = System.currentTimeMillis();
        try {
            Updater.Info i = Updater.checkModel();
            File dir = downloadDir(app);
            long part = new File(dir, ModelSearch.NAME + ".part").length();
            if (i.size > 0 && dir.getUsableSpace() < i.size - part + (5L << 20)) {
                err = "אין מספיק מקום פנוי בטלפון: צריך כ-" + mb(i.size) + "MB לקובץ, ועוד כ-80MB למודל עצמו.";
            } else {
                Files.log("הורדת מודל ההכתבה: " + i.tag + (i.size > 0 ? " (" + i.size + " בתים)" : "")
                        + (part > 0 ? " · ממשיך מ-" + part : ""));
                f = Updater.fetch(i.url, i.size, new File(dir, ModelSearch.NAME), new Updater.Progress() {
                    int last = -1;
                    @Override public void onProgress(int pct) {
                        percent = pct;
                        if (pct / 2 != last) {
                            last = pct / 2;
                            core.setStatus("מוריד את מודל ההכתבה... " + pct + "%");
                        }
                    }
                }, new AtomicBoolean());
                Files.log("מודל ההכתבה ירד ב-" + (System.currentTimeMillis() - t0) + "ms");
            }
        } catch (Throwable t) {
            Files.log("הורדת מודל ההכתבה נכשלה: " + t);
            err = Files.why(t);
        }
        if (err != null) {
            final String e = err;
            main().post(new Runnable() {
                @Override public void run() {
                    running.set(false);
                    downloading = false;
                    percent = -1;
                    core.setStatus(missing(app) ? STATUS_MISSING : "");
                    Assistant.Reply r = AssistantBase.fail("הורדת מודל ההכתבה נכשלה: " + e
                            + "\n\nאפשר לנסות שוב, או להוריד את הקובץ במחשב או בטלפון אחר: " + where());
                    r.title = "הורדת מודל ההכתבה";
                    r.act(Assistant.Action.Kind.ASK, "לנסות שוב", DOWNLOAD);
                    r.act(Assistant.Action.Kind.INTENT, "בחירת קובץ", pickerUri(app));
                    r.act(Assistant.Action.Kind.INTENT, "דף ההורדה",
                            new Intent(Intent.ACTION_VIEW, Uri.parse(Updater.PAGE)).toUri(Intent.URI_INTENT_SCHEME));
                    core.deliver(r);
                    Toast.makeText(app, "הורדת מודל ההכתבה נכשלה", Toast.LENGTH_LONG).show();
                }
            });
            return;
        }
        downloading = false;
        percent = 0;
        final File zip = f;
        // אותו ייבוא כמו מקובץ (running כבר מסומן; work משחרר אותו בסוף)
        work(app, new Source() {
            @Override public InputStream open() throws IOException { return new FileInputStream(zip); }
        }, zip.length(), zip.getName());
        zip.delete(); // אחרי הייבוא הקובץ מיותר; ואם הוא פגום - שהניסיון הבא יוריד אותו מחדש
    }

    // ---------- בפתיחה ----------

    /**
     * מ-Core.boot כשאין מודל (תהליכון המוח): שורת מצב, והצעה - פעם אחת הסבר, ושוב רק כשמופיע קובץ חדש בטלפון.
     */
    static void onBoot(Core core) {
        Context c = core.app;
        core.setStatus(STATUS_MISSING);
        if (running()) return;
        if (quietOnce) {
            quietOnce = false;
            return;
        }
        String offered = Prefs.store(c).getString(PREF_OFFERED, "");
        File f = find(c);
        if (f != null) {
            String key = f.getAbsolutePath() + "|" + f.lastModified();
            if (key.equals(offered)) return;
            Prefs.store(c).edit().putString(PREF_OFFERED, key).apply();
            Assistant.Reply r = new Assistant.Reply("מצאתי בטלפון את מודל ההכתבה: " + f.getAbsolutePath() + " (" + mb(f.length())
                    + "MB). לייבא אותו עכשיו? זה לוקח דקה-שתיים, ואפשר להמשיך להשתמש בעוזר בינתיים.");
            r.title = "נמצא מודל ההכתבה";
            r.speech = "מצאתי בטלפון את מודל ההכתבה. לייבא אותו?";
            r.act(Assistant.Action.Kind.ASK, "ייבוא", COMMAND);
            core.deliver(r);
        } else if (offered.length() == 0) {
            Prefs.store(c).edit().putString(PREF_OFFERED, "intro").apply();
            core.deliver(info(c, null));
        }
    }

    // ---------- חיפוש ----------

    /** חיפוש הקובץ במקומות הרגילים (רקע - רשימת תיקיות, בלי סריקה עמוקה). null = לא נמצא. */
    static File find(Context c) {
        String primary = null;
        try {
            primary = Environment.getExternalStorageDirectory().getAbsolutePath();
        } catch (Throwable ignored) {
        }
        String[] appDirs = null;
        try {
            File[] ext = c.getExternalFilesDirs(null); // API 19: גם כרטיס הזיכרון
            if (ext != null) {
                appDirs = new String[ext.length];
                for (int i = 0; i < ext.length; i++) appDirs[i] = ext[i] != null ? ext[i].getAbsolutePath() : null;
            }
        } catch (Throwable ignored) {
        }
        String[] storage = null;
        try {
            storage = new File("/storage").list();
        } catch (Throwable ignored) {
        }
        File work = null;
        try {
            work = Files.dataDir(c);
        } catch (Throwable ignored) {
        }
        List<String> roots = ModelSearch.roots(primary, appDirs, storage);
        try {
            File dl = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
            if (dl != null) roots.add(0, dl.getParent()); // לפעמים ההורדות לא תחת getExternalStorageDirectory
        } catch (Throwable ignored) {
        }
        File f = ModelSearch.find(ModelSearch.dirs(dedupe(roots), work));
        Files.log("חיפוש מודל ההכתבה: " + (f != null ? f.getAbsolutePath() : "לא נמצא"));
        return f;
    }

    private static List<String> dedupe(List<String> l) {
        List<String> out = new java.util.ArrayList<>();
        for (String s : l) if (s != null && !out.contains(s)) out.add(s);
        return out;
    }

    // ---------- ייבוא ----------

    /** מקור הקובץ: נפתח בתהליכון הייבוא (קובץ) או כבר פתוח (Uri מבורר הקבצים). */
    private interface Source {
        InputStream open() throws IOException;
    }

    /** ייבוא מקובץ שנמצא בחיפוש. */
    static boolean start(Context c, final File f) {
        return start(c, new Source() {
            @Override public InputStream open() throws IOException { return new FileInputStream(f); }
        }, f.length(), f.getName());
    }

    /** ייבוא מזרם שכבר נפתח (בורר הקבצים: ההרשאה ל-Uri יכולה להיגמר כשהמסך שלו נסגר). */
    static boolean start(Context c, final InputStream in, long length, String name) {
        return start(c, new Source() {
            @Override public InputStream open() { return in; }
        }, length, name);
    }

    /** false = ייבוא אחר כבר רץ. */
    private static boolean start(Context c, final Source src, final long length, final String name) {
        if (!running.compareAndSet(false, true)) return false;
        percent = 0;
        final Context app = c.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() { work(app, src, length, name); }
        }, "asr-import").start();
        return true;
    }

    private static void work(final Context app, Source src, long length, String name) {
        final Core core = Core.get(app);
        final File dir = ModelInstaller.dir(app);
        final File parent = dir.getParentFile();
        File tmp = new File(parent, "asr-import");
        File old = new File(parent, "asr-old");
        String err = null;
        ModelZip.Result res = null;
        long t0 = System.currentTimeMillis();
        Files.log("ייבוא מודל ההכתבה: " + name + (length > 0 ? " (" + length + " בתים)" : ""));
        core.setStatus("מייבא את מודל ההכתבה...");
        InputStream in = null;
        try {
            ModelZip.delete(tmp);
            ModelZip.delete(old);
            in = src.open();
            res = ModelZip.extract(in, tmp, length, new ModelZip.Space() {
                @Override public long usable() { return parent.getUsableSpace(); }
            }, new ModelZip.Progress() {
                int last = -1;
                @Override public void onProgress(int pct) {
                    percent = pct;
                    if (pct / 5 != last) {
                        last = pct / 5;
                        core.setStatus("מייבא את מודל ההכתבה... " + pct + "%");
                    }
                }
            });
            err = res.error;
            if (err == null) {
                // החתימה בתוך התיקייה הזמנית: אחרי שינוי השם התיקייה שלמה בבת אחת (ModelInstaller.installed)
                Files.writeUtf8(new File(tmp, "installed"), ModelZip.stamp(res.sizes), false);
                err = swap(tmp, dir, old);
            }
        } catch (Throwable t) {
            Files.log("ייבוא מודל ההכתבה נכשל: " + t);
            err = ModelZip.why(t);
        } finally {
            try {
                if (in != null) in.close();
            } catch (Throwable ignored) {
            }
            ModelZip.delete(tmp);
            ModelZip.delete(old);
        }
        if (err == null) {
            ModelInstaller.dropOptCache(app); // מטמון טעינה של מודל אחר - לא תקף
            Files.log("מודל ההכתבה יובא ב-" + (System.currentTimeMillis() - t0) + "ms"
                    + (res.manifest != null ? " · גרסה " + res.manifest.version() : " · בלי רשימת תכולה"));
        } else {
            Files.log("ייבוא מודל ההכתבה נכשל: " + err);
        }
        final String e = err;
        final ModelZip.Manifest m = res != null ? res.manifest : null;
        main().post(new Runnable() {
            @Override public void run() {
                running.set(false);
                percent = -1;
                Assistant.Reply r;
                if (e == null) {
                    core.modelChanged(); // טעינה מהקבצים החדשים, בלי להפעיל מחדש
                    r = new Assistant.Reply("מודל ההכתבה הותקן" + (m != null && m.version().length() > 0 ? " (" + m.version() + ")" : "")
                            + ". הוא נטען עכשיו (בפעם הראשונה זה יכול לקחת כחצי דקה), ואז אפשר לדבר - בלי אינטרנט."
                            + " את קובץ ה-zip אפשר למחוק מהטלפון.");
                    r.title = "מודל ההכתבה הותקן";
                    r.speech = "מודל ההכתבה הותקן. עוד רגע אפשר לדבר.";
                    r.act(Assistant.Action.Kind.LISTEN, "לדבר", null);
                } else {
                    core.setStatus(missing(app) ? STATUS_MISSING : "");
                    r = AssistantBase.fail("ייבוא מודל ההכתבה נכשל: " + e);
                    r.title = "ייבוא מודל ההכתבה";
                    r.act(Assistant.Action.Kind.INTENT, "בחירת קובץ אחר", pickerUri(app));
                }
                core.deliver(r);
                Toast.makeText(app, e == null ? "מודל ההכתבה הותקן" : "ייבוא מודל ההכתבה נכשל", Toast.LENGTH_LONG).show();
            }
        });
    }

    /** files/asr-import -> files/asr בשינוי שם (המודל הקודם, אם היה, עובר ל-asr-old ונמחק). null = הצליח. */
    static String swap(File tmp, File dir, File old) {
        if (dir.exists() && !dir.renameTo(old)) return "לא הצלחתי להחליף את המודל הקודם";
        if (!tmp.renameTo(dir)) {
            old.renameTo(dir);
            return "לא הצלחתי לשמור את המודל";
        }
        return null;
    }

    /** מחיקת המודל שיובא (מההגדרות). */
    static void delete(Context c) {
        ModelZip.delete(ModelInstaller.dir(c));
        quietOnce = true;
        Core.get(c).modelChanged();
        Files.log("מודל ההכתבה שיובא נמחק");
    }

    private static long mb(long b) {
        return (b + (1 << 19)) >> 20;
    }

    // ---------- הגדרות ----------

    /** שורת "מודל ההכתבה" בהגדרות - רק בגרסה הקלה (בגרסה המלאה המודל ארוז ואין מה לעשות). */
    static void settingsRow(final SettingsActivity a) {
        if (!lite(a)) return;
        final boolean installed = ModelInstaller.installed(a);
        String value = running() ? (downloading ? "מוריד..." : "מייבא...") + (percent >= 0 ? " " + percent + "%" : "")
                : installed ? "מותקן (יובא מקובץ) · לחיצה להחלפה או למחיקה"
                : "לא מותקן (גרסה קלה) · לחיצה לייבוא - בלעדיו אין הכתבה";
        a.row("מודל ההכתבה", value, new Runnable() {
            @Override public void run() {
                if (running()) {
                    a.ui.message("מודל ההכתבה", (downloading ? "ההורדה רצה" : "הייבוא רץ") + (percent >= 0 ? " (" + percent + "%)" : "") + ". אודיע כשיסתיים.");
                } else if (installed) {
                    a.ui.choose("מודל ההכתבה", new String[]{"ייבוא מחדש מקובץ", "מחיקת המודל"}, -1, new Ui.OnChoose() {
                        @Override public void onChoose(int i) {
                            if (i == 0) {
                                a.startActivity(new Intent(a, ModelImportActivity.class));
                                return;
                            }
                            a.ui.confirm("מחיקת מודל ההכתבה", "למחוק את מודל ההכתבה (כ-70MB)? בלעדיו אין הכתבה עד שתייבא אותו שוב.",
                                    "מחק", "ביטול", new Runnable() {
                                        @Override public void run() {
                                            delete(a);
                                            a.render();
                                        }
                                    }, null);
                        }
                    });
                } else {
                    a.ui.choose("ייבוא מודל ההכתבה", new String[]{"הורדה אוטומטית מהאינטרנט", "חיפוש הקובץ בטלפון", "בחירת קובץ",
                                    "איפה משיגים את הקובץ"}, -1,
                            new Ui.OnChoose() {
                                @Override public void onChoose(int i) {
                                    if (i == 0) downloadFromSettings(a);
                                    else if (i == 1) searchAndStart(a);
                                    else if (i == 2) a.startActivity(new Intent(a, ModelImportActivity.class));
                                    else a.ui.message("מודל ההכתבה", where() + "\n\nדף הגרסאות: " + Updater.PAGE);
                                }
                            });
                }
            }
        });
    }

    /** מההגדרות: הורדה ברקע; התוצאה (הותקן או נכשל) מגיעה כהודעה בשיחה. */
    private static void downloadFromSettings(SettingsActivity a) {
        if (!Updater.online(a)) {
            a.ui.message("מודל ההכתבה", "אין עכשיו חיבור לאינטרנט.\n\n" + where());
            return;
        }
        startDownload(a);
        a.render();
        a.ui.message("מודל ההכתבה", "מוריד את מודל ההכתבה (כ-57MB) ואז מייבא אותו. אפשר להמשיך להשתמש בעוזר,"
                + " ובסוף תופיע הודעה בשיחה.");
    }

    /** מההגדרות: חיפוש ברקע, ואז ייבוא או הסבר. */
    private static void searchAndStart(final SettingsActivity a) {
        final Context app = a.getApplicationContext();
        new Thread(new Runnable() {
            @Override public void run() {
                final File f = find(app);
                main().post(new Runnable() {
                    @Override public void run() {
                        if (a.isFinishing()) return;
                        if (f == null) {
                            a.ui.message("מודל ההכתבה", "לא מצאתי בטלפון את הקובץ " + ModelSearch.NAME + ".\n\n" + where());
                            return;
                        }
                        start(app, f);
                        a.render();
                        a.ui.message("מודל ההכתבה", "מייבא מ-" + f.getAbsolutePath() + ". זה לוקח דקה-שתיים;"
                                + " אפשר להמשיך להשתמש בעוזר, ובסוף תופיע הודעה בשיחה.");
                    }
                });
            }
        }, "asr-find").start();
    }
}
