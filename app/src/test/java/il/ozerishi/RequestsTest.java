package il.ozerishi;

import org.junit.AfterClass;
import org.junit.BeforeClass;
import org.junit.Test;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;

import static org.junit.Assert.assertTrue;

/**
 * מאגר של 300 בקשות נפוצות (1.1.2027), כל אחת בשלושה ניסוחים: כמה מהן העוזר מבין, וכמה כשמילה אחת השתבשה בהכתבה.
 * requests-held ו-requests-garbled-held נשמרו בצד: רק המספר הכולל שלהם נמדד. "cannot" = מה שהעוזר לא יודע לעשות.
 */
public class RequestsTest {
    @BeforeClass public static void up() throws IOException { UnderstandTest.phone(); }
    @AfterClass public static void down() { UnderstandTest.restore(); }

    private static final Map<String, String> FILES = new TreeMap<>();

    static {
        String[] m = {"file_list", "FOLDER|LIST", "file_find", "LIST|INSIDE|OPEN|FOLDER", "file_move", "MOVE", "file_copy", "COPY", "file_delete", "DELETE", "file_rename", "RENAME",
                "file_mkdir", "MKDIR", "file_undo", "UNDO", "file_trash", "TRASH|EMPTY"};
        for (int i = 0; i < m.length; i += 2) FILES.put(m[i], m[i + 1]);
    }

    static String outcome(CorpusEvalTest.Res x, List<String> trace, String want, String object) {
        String last = trace.isEmpty() ? "" : trace.get(trace.size() - 1), first = null;
        boolean asks = x.reply != null && ("התכוונת ל…?".equals(x.reply.title) || UnderstandTest.OBJECT_ASK.equals(x.reply.title));
        boolean nu = x.reply != null && x.reply.notUnderstood;
        List<String> labels = new ArrayList<>();
        int re = want.indexOf('~');
        for (String s : (re < 0 ? want : want.substring(0, re)).split("\\|")) if (s.length() > 0) labels.add(s);
        // הסריקה של הקבצים והנגנים לא רצה במחשב: הבקשה הגיעה אליה, וזה מה שנמדד
        if (x.where != null && (x.where.startsWith("FileFinder.") || x.where.startsWith("FileScan.")) && (labels.contains("file_find") || labels.contains("file_list"))) return "right";
        if (x.where != null && x.where.startsWith("Playlists.") && want.contains("פלייליסט")) return "right";
        if (labels.contains("help") && x.reply != null && ("מה אפשר לבקש".equals(x.reply.title) || "נעים להכיר - עוזר אישי".equals(x.reply.title))) return "right";
        if (labels.contains("screenshot") && x.reply != null && UnderstandTest.blob(x.reply).contains("לצלם מסך")) return "right";
        if (labels.contains("messages_read") && last.startsWith("app_open|הודעות")) return "right";
        if (want.contains("contacts_backup") && x.reply != null && UnderstandTest.blob(x.reply).contains("הגיבוי נכשל")) return "right"; // אין אנשי קשר לכתוב במחשב
        if (object.equals("מצלמה") && x.reply != null && UnderstandTest.blob(x.reply).contains("פותח את המצלמה")) return "right";
        if (labels.contains("none") && x.reply != null && x.reply.text != null && x.reply.text.startsWith("עוד לא יודע להגיב")) return "right";
        // במחשב אין הודעות, עוצמת קול ואפליקציות נלוות; ושעון חד-פעמי ליום רחוק מוצע כתזכורת
        String said = x.reply == null ? "" : UnderstandTest.blob(x.reply);
        if (labels.contains("messages_read") && said.contains("לא הצלחתי לקרוא את ההודעות")) return "right";
        if (labels.contains("volume_set") && x.where != null && x.where.startsWith("Device.volumeSet")) return "right";
        if (labels.contains("app_open") && said.contains("\"" + object + "\" לא מותקנת")) return "right";
        if (labels.contains("alarm_set") && said.contains("שעון חד-פעמי אפשר לקבוע רק")) return "right";
        if (labels.contains("none") && x.reply != null && Cannot.TITLE.equals(x.reply.title)) return "right";
        if (re >= 0 && !nu && !asks && Pattern.compile(want.substring(re + 1)).matcher((x.reply == null ? x.where : UnderstandTest.blob(x.reply)) + " " + last).find()) return "right";
        for (String s : labels) {
            String ops = FILES.get(s);
            if (ops != null) {
                if (!nu && !asks && last.matches("(?s)file_(?:" + ops + ")\\|.*")) {
                    boolean all = true;
                    if (!object.equals("-")) for (String o : object.split("\\|")) if (!last.contains(o)) all = false;
                    if (all) return "right";
                }
                if (s.equals("file_find") && x.reply != null && !nu && UnderstandTest.blob(x.reply).matches("(?s).*(?:קובץ|קבצים|תיקי).*") && (object.equals("-") || UnderstandTest.blob(x.reply).contains(object))) return "right";
                continue;
            }
            String o = UnderstandTest.outcome(x, trace, s, object);
            if (o.equals("right")) return o;
            if (first == null || o.equals("offer")) first = o;
        }
        if (asks || nu) for (String s : labels) if (FILES.containsKey(s) && offered(x, s, object)) return "offer";
        if ("offer".equals(first)) return first;
        if (nu) return "nu";
        if (asks) return "wrong";
        return CorpusEvalTest.acted(x) && !last.startsWith("file_") ? "acted" : "wrong";
    }

    private static boolean offered(CorpusEvalTest.Res x, String s, String object) {
        int n = 0;
        for (AssistantBase.Action a : x.reply.actions) {
            if (a.kind != AssistantBase.Action.Kind.ASK || a.arg == null || "עזרה".equals(a.arg) || ++n > 3) continue;
            List<String> trace = AssistantBase.testTrace = new ArrayList<>();
            if (outcome(CorpusEvalTest.run(new CorpusEvalTest.Phone(), a.arg), trace, s, object).equals("right")) return true;
        }
        return false;
    }

    static UnderstandTest.Sum[] measure(List<String[]> rows, PrintWriter out) {
        UnderstandTest.Sum all = new UnderstandTest.Sum(), not = new UnderstandTest.Sum();
        for (String[] p : rows) {
            List<String> trace = AssistantBase.testTrace = new ArrayList<>();
            CorpusEvalTest.Res x = CorpusEvalTest.run(new CorpusEvalTest.Phone(), p[4]);
            String o = outcome(x, trace, p[1], p[2]);
            (p[1].equals("none") ? not : all).add(o);
            if (out != null) out.println(o + "\t" + p[0] + "\t" + p[1] + "\t" + p[3] + "\t" + p[4] + "\t" + (trace.isEmpty() ? UnderstandTest.label(x) : trace.get(trace.size() - 1)) + "\t"
                    + (x.reply == null ? x.where : CorpusEvalTest.cut(CorpusEvalTest.nz(x.reply.title) + " / " + x.reply.text, 120)));
        }
        return new UnderstandTest.Sum[]{all, not};
    }

    /** OZER_REQ = קבצים מופרדים בפסיק (נתיב, או שם ב-corpus); OZER_OUT = לאן לכתוב את הפירוט, רק לקבצים שאינם held. */
    @Test public void requests() throws IOException {
        String want = System.getenv("OZER_REQ");
        for (String n : (want != null ? want : "requests-calls-dev.tsv,requests-calls-held.tsv,requests-dev.tsv,requests-held.tsv,requests-new-dev.tsv,requests-new-held.tsv,requests-garbled-held.tsv,requests-new-garbled-held.tsv").split(",")) {
            InputStream in = n.startsWith("/") ? new FileInputStream(n) : RequestsTest.class.getResourceAsStream("/corpus/" + n);
            PrintWriter w = System.getenv("OZER_OUT") == null || n.contains("held") ? null : new PrintWriter(new File(System.getenv("OZER_OUT"), new File(n).getName()), "UTF-8");
            long t0 = System.nanoTime();
            List<String[]> rows = UnderstandTest.read(in);
            UnderstandTest.Sum[] s = measure(rows, w);
            if (w != null) w.close();
            System.out.println(n + " " + s[0] + (s[1].all > 0 ? " | מה שאין: " + s[1] : "") + " | " + (System.nanoTime() - t0) / 1000000 / rows.size() + "ms לבקשה");
            for (int i = 0; i < FLOOR.length; i += 2) if (n.equals(FLOOR[i])) assertTrue(n + " " + s[0], s[0].pct("right") >= (Integer) FLOOR[i + 1]);
        }
    }

    /** מעט מתחת לתוצאה ביום הכתיבה (1.1.2027: 88%, 76%, 98%; לפני המאגר 77%, 50%, 81%). */
    private static final Object[] FLOOR = {"requests-held.tsv", 84, "requests-new-held.tsv", 71, "requests-dev.tsv", 95, "requests-new-dev.tsv", 94, "requests-calls-dev.tsv", 94, "requests-calls-held.tsv", 90};
}
