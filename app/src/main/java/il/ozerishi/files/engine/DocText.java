package il.ozerishi.files.engine;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * הטקסט של מסמך, לחיפוש ולתצוגה. בלי ספריות: TXT, CSV, HTML, RTF, ‏DOCX, XLSX, PPTX, ‏ODT/ODS/ODP, ‏EPUB ו-DOC ישן.
 * PDF נקרא רק כשהאפליקציה חיברה קורא (DocText.pdf), כדי שאפשר יהיה להשתמש במנוע גם בלי הספרייה שלו.
 */
public final class DocText {
    private DocText() { }

    public interface PdfReader {
        /** הטקסט, עד max תווים. ריק: אין בו טקסט (סרוק). LOCKED: מוגן בסיסמה. */
        String read(File f, int max, Job job) throws IOException;
    }

    public static volatile PdfReader pdf;

    private static final Set<String> TEXT = new HashSet<>(Arrays.asList("txt", "csv", "tsv", "md", "log", "ini", "srt", "json", "xml", "tex", "vcf", "ics"));
    private static final Set<String> RICH = new HashSet<>(Arrays.asList("html", "htm", "mht", "rtf", "docx", "docm", "xlsx", "xlsm", "pptx", "pptm", "ppsx", "odt", "ods", "odp", "epub", "doc", "dot"));

    public static boolean supported(String name) {
        String e = Paths.ext(name);
        return TEXT.contains(e) || RICH.contains(e) || e.equals("pdf") && pdf != null;
    }

    /** עד max תווים. זורק FileError: LOCKED, DAMAGED, UNSUPPORTED, MEMORY. */
    public static String read(File f, int max, Job job) throws IOException {
        if (job == null) job = new Job();
        try {
            String e = Paths.ext(f.getName());
            if (e.equals("pdf")) {
                PdfReader p = pdf;
                if (p == null) throw new FileError(FileError.Code.UNSUPPORTED, f);
                String s = p.read(f, max, job);
                return Heb.reversed(s) ? Heb.unreverse(s) : s;
            }
            byte[] h = head(f, 8);
            boolean ole = h.length >= 8 && h[0] == (byte) 0xD0 && h[1] == (byte) 0xCF && h[2] == 0x11 && h[3] == (byte) 0xE0;
            boolean zip = h.length >= 4 && h[0] == 'P' && h[1] == 'K';
            boolean rtf = h.length >= 5 && h[0] == '{' && h[1] == '\\' && h[2] == 'r' && h[3] == 't' && h[4] == 'f';
            if (rtf) return rtf(bytes(f, Math.min(24 << 20, 4L * max + (4 << 20)), job), max);
            if (ole) {
                // DOCX שמוגן בסיסמה נשמר בתוך מעטפת OLE
                if (!e.equals("doc") && !e.equals("dot")) throw new FileError(RICH.contains(e) ? FileError.Code.LOCKED : FileError.Code.UNSUPPORTED, f);
                return DocOld.read(f, max);
            }
            if (zip) return zip(f, max, job);
            if (e.equals("html") || e.equals("htm") || e.equals("mht")) return html(plain(f, max * 2L, job), max);
            // קובץ Word ריק או קובץ טקסט בסיומת doc
            if (h.length == 0) return "";
            if (!TEXT.contains(e) && !e.equals("doc")) throw new FileError(FileError.Code.DAMAGED, f);
            String s = plain(f, max * 2L, job);
            return s.length() > max ? s.substring(0, max) : s;
        } catch (RuntimeException x) {
            throw new FileError(FileError.Code.DAMAGED, f, x);
        } catch (OutOfMemoryError x) {
            throw new FileError(FileError.Code.MEMORY, f, x);
        }
    }

    private static byte[] head(File f, int n) throws IOException {
        byte[] b = new byte[n];
        InputStream in = new FileInputStream(f);
        try {
            int got = 0;
            for (int k; got < n && (k = in.read(b, got, n - got)) > 0; ) got += k;
            return Arrays.copyOf(b, got);
        } finally {
            in.close();
        }
    }

    private static byte[] bytes(File f, long max, Job job) throws IOException {
        ByteArrayOutputStream o = new ByteArrayOutputStream((int) Math.min(f.length() + 1, max));
        InputStream in = new FileInputStream(f);
        try {
            byte[] b = new byte[65536];
            for (int n; o.size() < max && (n = in.read(b, 0, (int) Math.min(b.length, max - o.size()))) > 0; ) {
                o.write(b, 0, n);
                job.check();
            }
        } finally {
            in.close();
        }
        return o.toByteArray();
    }

    private static String plain(File f, long max, Job job) throws IOException {
        byte[] b = bytes(f, max, job);
        return Names8.decode(b, 0, b.length, b.length < f.length());
    }

    // ---------- ZIP: אופיס, OpenDocument, EPUB ----------

    private static String zip(File f, int max, Job job) throws IOException {
        ZipReader z = new ZipReader(f);
        try {
            StringBuilder out = new StringBuilder();
            List<String> parts = new ArrayList<>();
            int mode;
            if (z.find("word/document.xml") != null || has(z, "word/document")) {
                mode = 'w';
                for (Archive.Entry e : z.entries()) if (e.path.matches("word/(document\\d*|footnotes|endnotes|comments|header\\d*|footer\\d*)\\.xml")) parts.add(e.path);
                Collections.sort(parts, (a, b) -> a.contains("document") != b.contains("document") ? a.contains("document") ? -1 : 1 : a.compareTo(b));
            } else if (has(z, "xl/")) {
                mode = 'x';
                for (Archive.Entry e : z.entries()) if (e.path.matches("xl/(sharedStrings|worksheets/sheet\\d+)\\.xml")) parts.add(e.path);
            } else if (has(z, "ppt/slides/")) {
                mode = 'p';
                for (Archive.Entry e : z.entries()) if (e.path.matches("ppt/(slides/slide|notesSlides/notesSlide)\\d+\\.xml")) parts.add(e.path);
                Collections.sort(parts, (a, b) -> a.length() != b.length() ? a.length() - b.length() : a.compareTo(b));
            } else if (z.find("META-INF/container.xml") != null) {
                mode = 'h';
                for (Archive.Entry e : z.entries()) {
                    String x = Paths.ext(e.path);
                    if (x.equals("xhtml") || x.equals("html") || x.equals("htm")) parts.add(e.path);
                }
            } else if (z.find("content.xml") != null) {
                mode = 'o';
                parts.add("content.xml");
            } else {
                throw new FileError(FileError.Code.UNSUPPORTED, f);
            }
            for (String p : parts) {
                if (out.length() >= max) break;
                job.check();
                InputStream in = z.open(z.find(p));
                try {
                    if (mode == 'h') {
                        ByteArrayOutputStream o = new ByteArrayOutputStream();
                        byte[] b = new byte[32768];
                        for (int n; o.size() < 8 << 20 && (n = in.read(b)) > 0; ) o.write(b, 0, n);
                        byte[] all = o.toByteArray();
                        out.append(html(Names8.decode(all, 0, all.length, true), max - out.length())).append('\n');
                    } else {
                        xml(new InputStreamReader(in, "UTF-8"), mode, out, max, job);
                        out.append('\n');
                    }
                } finally {
                    in.close();
                }
            }
            if (out.length() > max) out.setLength(max);
            return out.toString();
        } finally {
            z.close();
        }
    }

    private static boolean has(ZipReader z, String start) {
        for (Archive.Entry e : z.entries()) if (e.path.startsWith(start)) return true;
        return false;
    }

    /** מעבר על XML בלי לבנות עץ, כדי שמסמך גדול לא יתפוס זיכרון. mode: w=Word, x=Excel, p=PowerPoint, o=OpenDocument */
    private static void xml(Reader r, int mode, StringBuilder out, int max, Job job) throws IOException {
        char[] buf = new char[16384];
        StringBuilder tag = new StringBuilder();
        StringBuilder ent = null;
        boolean in = false, take = mode == 'o', shared = false;
        int n;
        while ((n = r.read(buf)) > 0) {
            job.check();
            for (int i = 0; i < n; i++) {
                char c = buf[i];
                if (in) {
                    if (c != '>') {
                        if (tag.length() < 400) tag.append(c);
                        continue;
                    }
                    in = false;
                    String t = tag.toString();
                    boolean close = t.startsWith("/"), single = t.endsWith("/");
                    int a = close ? 1 : 0, b = a;
                    while (b < t.length() && t.charAt(b) > ' ' && t.charAt(b) != '/') b++;
                    String name = t.substring(a, b);
                    if (mode == 'x') {
                        if (name.equals("t")) take = !close && !single;
                        else if (name.equals("c")) shared = t.contains("t=\"s\"");
                        else if (name.equals("v")) take = !close && !single && !shared;
                        if (close && (name.equals("si") || name.equals("c"))) space(out, '\n');
                    } else if (mode == 'o') {
                        if (name.equals("text:tab") || name.equals("text:s") || name.equals("text:line-break")) space(out, ' ');
                        if (close && (name.equals("text:p") || name.equals("text:h"))) space(out, '\n');
                    } else {
                        String l = name.substring(name.indexOf(':') + 1);
                        if (l.equals("t")) take = !close && !single;
                        else if (l.equals("tab") || l.equals("br") || l.equals("cr")) space(out, ' ');
                        else if (close && l.equals("p")) space(out, '\n');
                        else if (l.equals("noBreakHyphen")) out.append('-');
                    }
                    if (out.length() >= max) return;
                } else if (c == '<') {
                    in = true;
                    tag.setLength(0);
                    ent = null;
                } else if (take) {
                    if (ent != null) {
                        if (c == ';') {
                            out.append(entity(ent.toString()));
                            ent = null;
                        } else if (ent.length() < 10) {
                            ent.append(c);
                        } else {
                            ent = null;
                        }
                    } else if (c == '&') {
                        ent = new StringBuilder();
                    } else if (mode == 'o' && (c == '\n' || c == '\r')) {
                        space(out, ' ');
                    } else {
                        out.append(c);
                    }
                }
            }
        }
    }

    private static void space(StringBuilder b, char c) {
        if (b.length() > 0 && b.charAt(b.length() - 1) > ' ') b.append(c);
        else if (c == '\n' && b.length() > 0 && b.charAt(b.length() - 1) != '\n') b.setCharAt(b.length() - 1, c);
    }

    private static String entity(String e) {
        switch (e) {
            case "amp": return "&";
            case "lt": return "<";
            case "gt": return ">";
            case "quot": return "\"";
            case "apos": return "'";
            case "nbsp": return " ";
            case "ndash": case "mdash": return "-";
            case "rlm": case "lrm": return "";
            default:
        }
        if (e.startsWith("#")) {
            try {
                int c = e.length() > 1 && (e.charAt(1) | 32) == 'x' ? Integer.parseInt(e.substring(2), 16) : Integer.parseInt(e.substring(1));
                return c == 160 ? " " : c > 0 && c <= 0x10FFFF ? new String(Character.toChars(c)) : "";
            } catch (NumberFormatException x) {
                return "";
            }
        }
        return "";
    }

    static String html(String s, int max) {
        StringBuilder out = new StringBuilder(Math.min(s.length(), max));
        int i = 0, n = s.length();
        while (i < n && out.length() < max) {
            char c = s.charAt(i);
            if (c == '<') {
                if (s.startsWith("<!--", i)) {
                    int e = s.indexOf("-->", i + 4);
                    i = e < 0 ? n : e + 3;
                    continue;
                }
                int e = s.indexOf('>', i);
                if (e < 0) break;
                int a = i + 1;
                boolean close = a < n && s.charAt(a) == '/';
                if (close) a++;
                int b = a;
                while (b < e && Character.isLetterOrDigit(s.charAt(b))) b++;
                String t = s.substring(a, b).toLowerCase(java.util.Locale.ROOT);
                i = e + 1;
                if (!close && (t.equals("script") || t.equals("style"))) {
                    int x = find(s, "</" + t, i);
                    i = x < 0 ? n : x;
                } else if (t.equals("br") || t.equals("p") || t.equals("div") || t.equals("li") || t.equals("tr") || t.equals("title") || t.matches("h[1-6]")) {
                    space(out, '\n');
                } else if (t.equals("td") || t.equals("th")) {
                    space(out, ' ');
                }
            } else if (c == '&') {
                int e = s.indexOf(';', i);
                if (e > 0 && e - i <= 10) {
                    out.append(entity(s.substring(i + 1, e)));
                    i = e + 1;
                } else {
                    out.append(c);
                    i++;
                }
            } else {
                if (c <= ' ') space(out, ' ');
                else out.append(c);
                i++;
            }
        }
        return out.toString();
    }

    private static int find(String s, String what, int from) {
        for (int i = from; i + what.length() <= s.length(); i++) if (s.regionMatches(true, i, what, 0, what.length())) return i;
        return -1;
    }

    // ---------- RTF ----------

    static String rtf(byte[] b, int max) {
        StringBuilder out = new StringBuilder();
        // לכל קבוצה: האם מדלגים עליה, וכמה תווים באים אחרי \\u
        int[] uc = new int[256];
        boolean[] skip = new boolean[256];
        uc[0] = 1;
        int depth = 0, drop = 0;
        for (int i = 0; i < b.length && out.length() < max; ) {
            int c = b[i] & 255;
            if (c == '{') {
                if (depth < 255) {
                    depth++;
                    uc[depth] = uc[depth - 1];
                    skip[depth] = skip[depth - 1];
                }
                i++;
                drop = 0;
            } else if (c == '}') {
                if (depth > 0) depth--;
                i++;
                drop = 0;
            } else if (c == '\\' && i + 1 < b.length) {
                int d = b[i + 1] & 255;
                if (d == '\'' && i + 3 < b.length) {
                    int v = Character.digit(b[i + 2], 16) << 4 | Character.digit(b[i + 3], 16);
                    if (drop > 0) drop--;
                    else if (!skip[depth] && v > 0) out.append(Names8.win1255(v & 255));
                    i += 4;
                } else if (Character.isLetter(d) && d < 128) {
                    int j = i + 1;
                    while (j < b.length && b[j] >= 'a' && b[j] <= 'z' || j < b.length && b[j] >= 'A' && b[j] <= 'Z') j++;
                    String w = new String(b, i + 1, j - i - 1, java.nio.charset.Charset.forName("US-ASCII"));
                    boolean neg = j < b.length && b[j] == '-';
                    if (neg) j++;
                    int v = 0;
                    boolean num = false;
                    while (j < b.length && b[j] >= '0' && b[j] <= '9') {
                        v = Math.min(99999999, v * 10 + b[j++] - '0');
                        num = true;
                    }
                    if (neg) v = -v;
                    if (j < b.length && b[j] == ' ') j++;
                    i = j;
                    switch (w) {
                        case "bin": i += Math.max(0, v); break;
                        case "uc": uc[depth] = v; break;
                        case "u":
                            if (num && !skip[depth]) out.append((char) (v & 0xFFFF));
                            drop = uc[depth];
                            break;
                        case "par": case "line": case "row": case "sect": case "page": if (!skip[depth]) space(out, '\n'); break;
                        case "tab": case "cell": if (!skip[depth]) space(out, ' '); break;
                        case "fonttbl": case "colortbl": case "stylesheet": case "info": case "pict": case "object": case "themedata":
                        case "colorschememapping": case "latentstyles": case "datastore": case "listtable": case "listoverridetable": case "fldinst": case "rsidtbl":
                            skip[depth] = true;
                            break;
                        default:
                    }
                } else {
                    if (d == '*') skip[depth] = true;
                    else if (d == '~') out.append(' ');
                    else if ((d == '\\' || d == '{' || d == '}') && !skip[depth]) out.append((char) d);
                    i += 2;
                }
            } else {
                i++;
                if (c == '\r' || c == '\n') continue;
                if (drop > 0) drop--;
                else if (!skip[depth]) out.append(Names8.win1255(c));
            }
        }
        return out.toString();
    }
}
