package il.ozerishi;
import il.ozerishi.zim.*;
import java.io.File;
import java.util.*;
public class ZimCheck {
    public static void main(String[] a) throws Exception {
        for (String p : a) {
            long t0 = System.currentTimeMillis();
            try {
                final ZimFile z = new ZimFile(new File(p));
                final int[] n = new int[3];
                System.out.println("@@Z " + p + " title=" + z.metadata("Title") + " lang=" + z.metadata("Language") + " new=" + z.newScheme + " ns=" + z.contentNs);
                List<String> ex = new ArrayList<>(), bad = new ArrayList<>();
                for (int i = 0; i < 150; i++) {
                    ZimFile.Entry e = z.randomArticle();
                    if (e == null) break;
                    n[0]++;
                    ZimFile.Entry t = z.resolve(e);
                    if (t == null || t.mime == null || !t.mime.startsWith("text/html")) { n[2]++; continue; }
                    List<String> l = Wiki.paragraphs(new String(z.content(t), ZimFile.UTF8));
                    String title = ZimFile.displayTitle(t);
                    if (l.isEmpty()) { if (bad.size() < 6) bad.add(title); continue; }
                    n[1]++;
                    if (ex.size() < 8) ex.add(title + " => " + l.get(0).substring(0, Math.min(70, l.get(0).length())));
                }
                System.out.println("@@Z   articles " + n[0] + " with text " + n[1] + " not html " + n[2] + " ms " + (System.currentTimeMillis() - t0));
                for (String s : ex) System.out.println("@@Z   + " + s);
                for (String s : bad) System.out.println("@@Z   - " + s);
                for (String q : new String[]{"שבת", "ברירה", "חולין", "בית המקדש", "מזבח"}) {
                    List<ZimFile.Entry> l = z.suggest(q, 3); StringBuilder b = new StringBuilder();
                    for (ZimFile.Entry e : l) b.append(ZimFile.displayTitle(e)).append(" | ");
                    System.out.println("@@Z   ? " + q + ": " + b);
                }
                for (String q : new String[]{"שבת", "חולין", "תנ\"ך/איוב/יב", "אבני נזר/אבן העזר/רעב", "שיטה מקובצת/בבא מציעא/קה/ב", "קטגוריה:ברכות ג."}) {
                    ZimFile.Entry e = z.find(z.contentNs, q.replace(' ', '_')); if (e == null) continue;
                    String h = new String(z.content(z.resolve(e)), ZimFile.UTF8); List<String> l = Wiki.paragraphs(h);
                    System.out.println("@@Z   = " + q + " (" + l.size() + ") " + (l.isEmpty() ? "" : l.get(0).substring(0, Math.min(150, l.get(0).length()))));
                    int i = Math.max(0, h.indexOf("mw-parser-output")); if (p.contains("otzar-") || p.contains("sugya")) System.out.println("@@Z   html " + h.substring(i, Math.min(h.length(), i + 1500)).replace('\n', ' '));
                }
                if (p.contains("sugya") || p.contains("milon")) {
                    ZimFile.Entry e = z.randomArticle(); String h = new String(z.content(z.resolve(e)), ZimFile.UTF8);
                    int i = Math.max(0, h.indexOf("<body")); System.out.println("@@Z   html " + h.substring(i, Math.min(h.length(), i + 900)).replace('\n', ' '));
                }
                z.close();
            } catch (Throwable e) { System.out.println("@@Z " + p + " FAILED " + e); e.printStackTrace(System.out); }
        }
    }
}
