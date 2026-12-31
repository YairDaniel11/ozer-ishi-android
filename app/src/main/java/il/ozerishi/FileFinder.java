package il.ozerishi;

import android.content.Context;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * חיפוש קבצים במכשיר ובכרטיס הזיכרון לפי שם: "חפש קובץ חוזה שכירות", "פתח את המסמך תהילים pdf".
 * החלק הטהור (parse / matches / extOf) נבדק ב-FileFinderTest.
 */
final class FileFinder {
    private FileFinder() { }

    static final int MAX_HITS = 30;
    static final int MAX_DEPTH = 8;
    static final int MAX_VISITED = 40000;
    static final long MAX_MILLIS = 6000;

    static final class Req {
        final List<String> words;
        final Set<String> exts; // ריק = כל סוג
        final boolean open;     // "פתח" - תוצאה יחידה נפתחת מיד

        Req(List<String> words, Set<String> exts, boolean open) {
            this.words = words;
            this.exts = exts;
            this.open = open;
        }
    }

    /** מילה בעברית/אנגלית -> סיומות. */
    static final String[][] TYPES = {
            {"pdf|פי די אף|פידיאף|פדף", "pdf"},
            {"וורד|ורד|word|דוק", "doc docx odt rtf"},
            {"אקסל|excel|גיליון|גליון", "xls xlsx ods csv"},
            {"מצגת|מצגות|פאוורפוינט|powerpoint", "ppt pptx odp"},
            {"טקסט|txt", "txt"},
            {"תמונה|תמונות", "jpg jpeg png gif bmp webp"},
            {"שיר|שירים|אודיו|שמע|הקלטה|הקלטות", "mp3 m4a ogg opus wav amr aac flac 3gp"},
            {"סרטון|סרטונים|וידאו|סרט", "mp4 3gp mkv avi webm"},
            {"ספר|ספרים|epub", "epub pdf mobi fb2"},
            {"זיפ|zip|ארכיון|דחוס", "zip rar 7z"},
            {"אפליקציה|apk", "apk"},
    };

    private static final Pattern REQ = Pattern.compile(
            "^(חפש|תחפש|חפשי|תחפשי|מצא|תמצא|מצאי|תמצאי|איפה|פתח|תפתח|פתחי|תפתחי|הצג|תציג|תראה|הראה)( לי)?( את| נמצא| נמצאים)?\\s+"
                    + "(ה)?(קובץ|קבצים|קובצי|קבצי|מסמך|מסמכים|מסמכי)\\s*(בשם |שנקרא |שקוראים לו |של |עם השם )?(.*)$");

    /** הבקשה, או null אם זו לא בקשת קובץ. */
    static Req parse(String t) {
        Matcher m = REQ.matcher(t.trim());
        if (!m.find()) return null;
        boolean open = m.group(1).matches("פתח|תפתח|פתחי|תפתחי|הצג|תציג|תראה|הראה");
        String rest = " " + m.group(7).trim() + " ";
        Set<String> exts = new HashSet<>();
        for (String[] ty : TYPES) {
            Matcher w = Pattern.compile("\\s(ה)?(" + ty[0] + ")\\s", Pattern.CASE_INSENSITIVE).matcher(rest);
            if (w.find()) {
                Collections.addAll(exts, ty[1].split(" "));
                rest = rest.substring(0, w.start()) + " " + rest.substring(w.end());
            }
        }
        // סיומת שנאמרה מפורשות: "...נקודה pdf" / ".docx"
        Matcher dot = Pattern.compile("(\\s(נקודה|נק)\\s|\\.)([a-zA-Z0-9]{2,5})\\s*$").matcher(rest);
        if (dot.find()) {
            exts.add(dot.group(3).toLowerCase(Locale.ROOT));
            rest = rest.substring(0, dot.start());
        }
        List<String> words = new ArrayList<>();
        for (String w : rest.trim().split("\\s+")) {
            String n = norm(w);
            if (n.length() > 0 && !n.matches("(שלי|בטלפון|במכשיר|בכרטיס|בזיכרון|בכרטיס הזיכרון|הזיכרון)")) words.add(n);
        }
        // "פתח קבצים" / "פתח את הקבצים שלי" - פתיחת מנהל הקבצים, לא חיפוש
        if (open && words.isEmpty() && exts.isEmpty()) return null;
        return new Req(words, exts, open);
    }

    static String norm(String s) {
        return s.toLowerCase(Locale.ROOT).replaceAll("[\"'׳״`]", "").replaceAll("[_\\-.,()\\[\\]]+", " ").trim();
    }

    /** שם בלי "+", "פלוס" ומקפים: "ספרים + אינדקס - אוצריא" הוא "ספרים פלוס אינדקס אוצריא". */
    static String plain(String s) {
        return norm(s).replace('+', ' ').replaceAll("(^| )פלוס(?= |$)", " ").replaceAll("\\s+", " ").trim();
    }

    /** כל המילים של q נמצאות בשם, בכל סדר (גם בלי ה' הידיעה). */
    static boolean allIn(String name, String q) {
        String n = " " + name + " ";
        for (String w : q.split(" ")) if (!n.contains(" " + w + " ") && !(w.startsWith("ה") && w.length() > 3 && n.contains(" " + w.substring(1) + " "))) return false;
        return true;
    }

    static String extOf(String name) {
        int i = name.lastIndexOf('.');
        return i <= 0 || i == name.length() - 1 ? "" : name.substring(i + 1).toLowerCase(Locale.ROOT);
    }

    static String base(String name) {
        int i = name.lastIndexOf('.');
        return i <= 0 ? name : name.substring(0, i);
    }

    /** ציון התאמה: 0 = לא מתאים. כל מילה צריכה להופיע בשם (גם בלי ה' בהתחלה). */
    static int matches(String name, Req q) {
        if (!q.exts.isEmpty() && !q.exts.contains(extOf(name))) return 0;
        if (q.words.isEmpty()) return 1;
        String n = " " + norm(base(name)) + " ";
        int score = 1;
        for (String w : q.words) {
            if (w.equals("+") || w.equals("פלוס")) continue;
            String bare = w.startsWith("ה") && w.length() > 2 ? w.substring(1) : w;
            if (n.contains(" " + w + " ") || n.contains(" " + bare + " ")) score += 3;
            else if (n.contains(w) || n.contains(bare)) score += 1;
            else return 0;
        }
        if (norm(base(name)).equals(AssistantBase.join(q.words, " "))) score += 10;
        return score;
    }

    static final class Hit {
        final File file;
        final int score;

        Hit(File f, int s) {
            file = f;
            score = s;
        }
    }

    /** חיפוש בכל שורשי האחסון. תיקיות מוסתרות ו-Android/data מדולגות. */
    static List<Hit> search(Context c, Req q) {
        List<Hit> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        long until = System.currentTimeMillis() + MAX_MILLIS;
        int[] visited = {0};
        for (File root : Files.storageRoots(c)) walk(root, 0, q, out, seen, visited, until);
        Collections.sort(out, new Comparator<Hit>() {
            @Override public int compare(Hit a, Hit b) {
                if (a.score != b.score) return b.score - a.score;
                return Long.compare(b.file.lastModified(), a.file.lastModified());
            }
        });
        return out.size() > MAX_HITS ? new ArrayList<>(out.subList(0, MAX_HITS)) : out;
    }

    private static void walk(File dir, int depth, Req q, List<Hit> out, Set<String> seen, int[] visited, long until) {
        if (depth > MAX_DEPTH || visited[0] > MAX_VISITED || System.currentTimeMillis() > until) return;
        File[] list = dir.listFiles();
        if (list == null) return;
        for (File f : list) {
            if (++visited[0] > MAX_VISITED) return;
            String name = f.getName();
            if (name.startsWith(".")) continue;
            if (f.isDirectory()) {
                if (depth == 1 && "Android".equals(dir.getName()) && (name.equals("data") || name.equals("obb"))) continue;
                walk(f, depth + 1, q, out, seen, visited, until);
            } else {
                int s = matches(name, q);
                if (s > 0) {
                    String key;
                    try {
                        key = f.getCanonicalPath();
                    } catch (Exception e) {
                        key = f.getAbsolutePath();
                    }
                    if (seen.add(key)) out.add(new Hit(f, s));
                }
            }
        }
    }

    /** "חוזה.pdf · הורדות · 12.3" - לתצוגה ברשימת הבחירה. */
    static String label(File f) {
        File p = f.getParentFile();
        String where = p == null ? "" : p.getName();
        if ("Download".equalsIgnoreCase(where)) where = "הורדות";
        java.util.Calendar cal = java.util.Calendar.getInstance();
        cal.setTimeInMillis(f.lastModified());
        return f.getName() + "  ·  " + where + "  ·  " + cal.get(java.util.Calendar.DAY_OF_MONTH) + "." + (cal.get(java.util.Calendar.MONTH) + 1)
                + "." + (cal.get(java.util.Calendar.YEAR) % 100);
    }

    /** סוג MIME לפי הסיומת (כל סוג, אם לא ידוע). */
    static String mime(String name) {
        String e = extOf(name);
        switch (e) {
            case "txt": return "text/plain";
            case "m4a": return "audio/mp4";
            case "m3u": return "audio/x-mpegurl";
            case "apk": return "application/vnd.android.package-archive";
            case "zim": return "application/octet-stream";
            default: break;
        }
        String m = null;
        try {
            m = android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(e);
        } catch (Throwable ignored) {
        }
        return m != null ? m : "*/*";
    }
}
