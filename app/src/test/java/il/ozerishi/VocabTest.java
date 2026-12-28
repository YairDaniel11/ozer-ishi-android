// מקור: efrul/ozer-ishi-android ozer13/app/src/test/java/il/ozer/assistant/core/VocabTest.java
package il.ozerishi;

import org.junit.Test;

import java.io.File;
import java.io.FilenameFilter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import il.ozerishi.zim.HebText;

import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

/**
 * אוצר המילים של תיקון שגיאות ההקלדה ({@link Vocab}, הקובץ app/src/main/resources/il/ozerishi/vocab.txt) תואם את הקוד:
 * כל מילה עברית בתבנית של כלל (מחרוזת עם תווי regex, או ארגומנט ישיר של matches/contains/startsWith/equals/compile...),
 * כל מילה בקובצי הלקסיקון (רשימות מילים, לא תשובות), וכל מילה בדוגמה שבמירכאות בתוך מחרוזת ("עזרה": \"מה השעה\").
 * <p>
 * יצירה מחדש אחרי שינוי בכללים: להריץ את הבדיקה עם המשתנה VOCAB_WRITE=1 (או -Dvocab.write=true), למשל
 * {@code VOCAB_WRITE=1 gradle testDebugUnitTest -PnoNative --tests il.ozerishi.VocabTest}.
 */
public class VocabTest {
    /** קבצים שכל המחרוזות בהם נכנסות (רשימות מילים, לא תשובות). */
    static final Set<String> LEXICON = new HashSet<>(Arrays.asList(
            "Suggest.java", "Holidays.java", "Units.java", "Parasha.java", "HebNum.java"));
    /** קבצים שלא נכנסים: התיקון עצמו, ממשק, הגדרות ואבחון (לא כללים). */
    static final Set<String> SKIP = new HashSet<>(Arrays.asList("Lexicon.java", "Understand.java", "Meaning.java", "Vocab.java", "TypoFix.java", "TypoRescue.java",
            "MainActivity.java", "SettingsActivity.java", "SettingsHearing.java", "Ui.java", "Look.java", "Dock.java",
            "Diag.java", "DiagText.java", "Updater.java", "ModelInstaller.java", "Migrate.java", "Widget.java",
            "QuickCard.java", "CardRow.java", "RailView.java", "LevelBars.java", "Logo.java", "ChipFlowLayout.java",
            "TypeIme.java", "VoiceInputActivity.java", "DictateActivity.java",
            "ModelZip.java", "ModelSearch.java", "ModelImportActivity.java")); // efrul-port: lite - הודעות, לא כללים
    private static final Pattern WORD = Pattern.compile("[א-ת]{2,}");
    private static final Pattern QUOTED = Pattern.compile("\\\\\"([^\"\\\\]{2,80})\\\\\"");
    private static final Pattern CALL = Pattern.compile("(matches|contains|startsWith|endsWith|equals|compile|indexOf|replaceAll|replaceFirst)\\(\\s*$");

    static File srcDir() {
        String[] tries = {"src/main/java/il/ozerishi", "app/src/main/java/il/ozerishi"};
        for (String t : tries) {
            File f = new File(t);
            if (new File(f, "Assistant.java").isFile()) return f;
        }
        return null;
    }

    static File vocabFile(File src) {
        return new File(src, "../../../resources/il/ozerishi/vocab.txt");
    }

    /** המחרוזות בקובץ Java (בלי הערות ובלי תווים בודדים), כל אחת עם הטקסט שלפניה בשורה. */
    static List<String[]> literals(String src) {
        List<String[]> out = new ArrayList<>();
        int i = 0, n = src.length();
        while (i < n) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                while (i < n && src.charAt(i) != '\n') i++;
            } else if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                int e = src.indexOf("*/", i + 2);
                i = e < 0 ? n : e + 2;
            } else if (c == '\'') {
                i++;
                while (i < n && src.charAt(i) != '\'') i += src.charAt(i) == '\\' ? 2 : 1;
                i++;
            } else if (c == '"') {
                int start = ++i;
                StringBuilder sb = new StringBuilder();
                while (i < n && src.charAt(i) != '"') {
                    if (src.charAt(i) == '\\' && i + 1 < n) {
                        sb.append(src.charAt(i)).append(src.charAt(i + 1));
                        i += 2;
                    } else {
                        sb.append(src.charAt(i++));
                    }
                }
                int lineStart = src.lastIndexOf('\n', start - 1) + 1;
                out.add(new String[]{sb.toString(), src.substring(lineStart, start - 1)});
                i++;
            } else {
                i++;
            }
        }
        return out;
    }

    static boolean regexLike(String lit) {
        return lit.matches(".*([|^$\\[]|\\\\\\\\s|\\.\\*).*");
    }

    private static void words(String s, TreeSet<String> into) {
        Matcher m = WORD.matcher(s);
        while (m.find()) into.add(HebText.fold(m.group()));
    }

    /** אוצר המילים כפי שהוא נגזר מהקוד עכשיו (מקופל: בלי אותיות סופיות). */
    static TreeSet<String> derive(File dir) throws IOException {
        TreeSet<String> out = new TreeSet<>();
        File[] files = dir.listFiles(new FilenameFilter() {
            @Override
            public boolean accept(File d, String name) {
                return name.endsWith(".java") && !SKIP.contains(name);
            }
        });
        assertTrue(files != null && files.length > 0);
        for (File f : files) {
            String src = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
            boolean lex = LEXICON.contains(f.getName());
            for (String[] l : literals(src)) {
                if (l[1].contains("String HEARD_")) continue; // מה שההכתבה שומעת לא נכון ("תהיר אותי") - לא מילים לתקן אליהן
                if (lex || regexLike(l[0]) || CALL.matcher(l[1]).find()) {
                    words(l[0], out);
                    continue;
                }
                // דוגמה במירכאות בתוך תשובה ("אפשר לומר \"מה התזכורות\"") היא ניסוח שהכללים מבינים
                Matcher q = QUOTED.matcher(l[0]);
                while (q.find()) words(q.group(1), out);
            }
        }
        dropFeminine(out);
        return out;
    }

    /**
     * בלשון זכר בלבד: בלי צורות נקבה של פועל ("תעירי", "תרשמי", "הדליקי") שהכללים מקבלים בקלט - הן לא יעד לתיקון,
     * כי גרסה מתוקנת יכולה להיות מוצגת כהצעה. רק כשצורת הזכר באוצר: "תעירי" (תעיר), "תרשמי" (תרשום), "תכבי" (תכבה), "הדליקי" (הדליק/הדלק).
     */
    static void dropFeminine(TreeSet<String> words) {
        List<String> drop = new ArrayList<>();
        for (String w : words) {
            int n = w.length();
            if (n < 4 || w.charAt(n - 1) != 'י' || w.endsWith("תי") || REAL_I.contains(w)) continue;
            String s = w.substring(0, n - 1);
            if (words.contains(s)) {
                drop.add(w);                                                   // "שלחי", "חייגי", "תעירי"
            } else if (w.charAt(0) == 'ת') {
                if (words.contains(s + "ה") || words.contains(s.substring(0, s.length() - 1) + "ו" + s.charAt(s.length() - 1))) {
                    drop.add(w);                                               // "תכבי" (תכבה), "תרשמי" (תרשום)
                }
            } else if (w.charAt(0) == 'ה' && n >= 5 && w.charAt(n - 3) == 'י') {
                if (words.contains(s.substring(0, s.length() - 2) + s.charAt(s.length() - 1))) drop.add(w); // "הדליקי" (הדלק)
            }
        }
        words.removeAll(drop);
    }

    /** מילים שמסתיימות ב-י ואינן נקבה ("יומי", "עברי", "אחרי"). */
    static final Set<String> REAL_I = new HashSet<>(Arrays.asList("אוקיי", "אחרי", "אירועי", "אישי", "אליי", "יומי", "היומי",
            "עברי", "העברי", "זמני", "מנייני", "ספרי", "פעמי", "פרקי", "שבועי", "שישי"));

    static String generated(TreeSet<String> words) {
        StringBuilder sb = new StringBuilder("# אוצר המילים של תיקון שגיאות ההקלדה (TypoFix). נוצר אוטומטית מהכללים - לא לערוך ביד.\n"
                + "# יצירה מחדש: VOCAB_WRITE=1 והרצת VocabTest.\n");
        StringBuilder line = new StringBuilder();
        for (String w : words) {
            if (line.length() + w.length() > 100) {
                sb.append(line.toString().trim()).append('\n');
                line.setLength(0);
            }
            line.append(w).append(' ');
        }
        if (line.length() > 0) sb.append(line.toString().trim()).append('\n');
        return sb.toString();
    }

    static boolean writeMode() {
        return Boolean.getBoolean("vocab.write") || "1".equals(System.getenv("VOCAB_WRITE"));
    }

    @Test
    public void vocabularyMatchesRules() throws IOException {
        File dir = srcDir();
        if (dir == null) fail("sources not found from " + new File(".").getAbsolutePath());
        TreeSet<String> derived = derive(dir);
        File vocab = vocabFile(dir);
        if (writeMode()) {
            vocab.getParentFile().mkdirs();
            Files.write(vocab.toPath(), generated(derived).getBytes(StandardCharsets.UTF_8));
            System.out.println("vocab.txt: " + derived.size() + " words");
            return;
        }
        Set<String> have = new HashSet<>(Arrays.asList(Vocab.words()));
        TreeSet<String> missing = new TreeSet<>(derived), stale = new TreeSet<>(have);
        missing.removeAll(have);
        stale.removeAll(derived);
        if (!missing.isEmpty() || !stale.isEmpty()) {
            fail("vocab.txt לא תואם את הכללים - ליצור מחדש: VOCAB_WRITE=1 והרצת VocabTest"
                    + "\nחסרות: " + missing + "\nמיותרות: " + stale);
        }
    }
}
