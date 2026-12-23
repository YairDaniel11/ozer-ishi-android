package il.ozerishi;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * חיפוש שם מבין אלפי שמות (שירים, זמרים, אנשי קשר) לפי מה שנשמע: כל השירים שבטלפון, ולא רק מי שנכנס לרמזים של ההכתבה.
 * לכל מילה נשמר שלד הצליל שלה, וגם השלד בלי אות אחת - כך מילה שנשמעה באות אחרת נמצאת בלי לעבור על כל השמות.
 * {@link #near} מחזיר את המועמדים בלבד; ההשוואה המדויקת נעשית אחר כך ב-{@link Understand}.
 * הכול במערכים של מספרים: ספרייה של 10,000 שירים היא כחצי מגה.
 */
final class NameFinder {
    /** מילה שמופיעה בחלק כזה מהשמות (השיר, של, שלי) לא מביאה מועמדים לבד. */
    private static final int COMMON = 400;
    private static final int KEEP = 80;

    private final String[] names, by;
    /** שלד (גיבוב) << 32 | מספר המילה; ממוין. */
    private final long[] keys;
    /** לכל מילה: השמות שבהם היא מופיעה, מ-start[w] עד start[w+1]. */
    private final int[] start, post;
    private final byte[] size;

    /** names[i], ו-by[i] = הזמר של השיר (או null כשאין). */
    NameFinder(List<String> names, List<String> by) {
        this.names = names.toArray(new String[0]);
        this.by = by == null ? null : by.toArray(new String[0]);
        int n = this.names.length;
        size = new byte[n];
        Map<String, Integer> ids = new HashMap<>();
        int[] pairs = new int[Math.max(16, n * 4)];
        int[] of = new int[pairs.length];
        int k = 0;
        LongList key = new LongList(n * 4);
        for (int i = 0; i < n; i++) {
            String[] w = words(this.names[i]);
            size[i] = (byte) Math.min(100, w.length);
            for (int j = 0; j < w.length; j++) {
                // גם שתי מילים צמודות יחד: "מודהאני", "לכה דודי" / "לכדודי"
                for (int two = 0; two < 2; two++) {
                    if (two == 1 && j + 1 >= w.length) break;
                    String s = Lexicon.sound(two == 0 ? w[j] : w[j] + w[j + 1]);
                    if (s.length() < 2) continue;
                    Integer id = ids.get(s);
                    if (id == null) {
                        ids.put(s, id = ids.size());
                        keys(s, id, key);
                    }
                    if (k == pairs.length) {
                        pairs = Arrays.copyOf(pairs, k * 2);
                        of = Arrays.copyOf(of, k * 2);
                    }
                    pairs[k] = id;
                    of[k++] = i;
                }
            }
        }
        keys = key.sorted();
        start = new int[ids.size() + 1];
        for (int i = 0; i < k; i++) start[pairs[i] + 1]++;
        for (int i = 0; i < ids.size(); i++) start[i + 1] += start[i];
        post = new int[k];
        int[] at = Arrays.copyOf(start, start.length);
        for (int i = 0; i < k; i++) post[at[pairs[i]]++] = of[i];
    }

    int count() {
        return names.length;
    }

    /** כמו {@link Understand.Name}, בלי תבנית: רץ על אלפי שמות. */
    private static String[] words(String s) {
        List<String> w = new ArrayList<>(6);
        int from = -1;
        for (int i = 0; i <= s.length(); i++) {
            boolean cut = i == s.length() || " \t-–_.,()\"׳'״|/".indexOf(s.charAt(i)) >= 0;
            if (!cut && from < 0) from = i;
            if (cut && from >= 0) {
                String f = Lexicon.fold(s.substring(from, i));
                if (f.length() > 0) w.add(f);
                from = -1;
            }
        }
        return w.toArray(new String[0]);
    }

    private static void keys(String s, int id, LongList out) {
        out.add((long) s.hashCode() << 32 | id);
        if (s.length() < 4) return;
        for (int i = 0; i < s.length(); i++) {
            int h = 0; // String.hashCode בלי האות ה-i
            for (int j = 0; j < s.length(); j++) if (j != i) h = 31 * h + s.charAt(j);
            out.add((long) h << 32 | id);
        }
    }

    /** המועמדים לפי המילים שנאמרו (מקופלות), הקרוב קודם. */
    List<Understand.Name> near(List<String> said) {
        float[] score = new float[names.length];
        List<String> q = new ArrayList<>();
        for (int i = 0; i < said.size(); i++) {
            String w = said.get(i);
            q.add(w);
            // אותיות השימוש: "בדודי", "שלמודה"
            if (w.length() > 3 && "הבלמשוכ".indexOf(w.charAt(0)) >= 0) q.add(w.substring(1));
            if (i + 1 < said.size()) q.add(w + said.get(i + 1));
        }
        boolean any = false;
        for (String w : q) {
            String s = Lexicon.sound(w);
            if (s.length() < 2) continue;
            LongList l = new LongList(8);
            keys(s, 0, l);
            float[] best = null; // מילה אחת לא נספרת פעמיים
            for (int i = 0; i < l.n; i++) {
                int h = (int) (l.a[i] >> 32);
                int p = Arrays.binarySearch(keys, (long) h << 32);
                if (p < 0) p = -p - 1;
                for (; p < keys.length && (int) (keys[p] >> 32) == h; p++) {
                    int id = (int) keys[p], n = start[id + 1] - start[id];
                    float v = (i == 0 ? 1f : 0.6f) / (n > COMMON ? 8 : 1);
                    if (best == null) best = new float[start.length];
                    if (best[id] >= v) continue;
                    float add = v - best[id];
                    best[id] = v;
                    any = true;
                    for (int j = start[id]; j < start[id + 1]; j++) score[post[j]] += add;
                }
            }
        }
        List<Understand.Name> out = new ArrayList<>();
        if (!any) return out;
        // הטובים ביותר, ביחס לאורך השם: שיר של שתי מילים ששתיהן נשמעו לפני שיר ארוך שמילה אחת שלו נשמעה
        long[] top = new long[KEEP];
        int n = 0;
        for (int i = 0; i < score.length; i++) {
            if (score[i] < 0.5f) continue;
            long v = (long) (score[i] / (size[i] + 1f) * 1e6f) << 32 | i;
            if (n < KEEP) {
                top[n++] = v;
                if (n == KEEP) Arrays.sort(top);
            } else if (v > top[0]) {
                int p = Arrays.binarySearch(top, v);
                if (p < 0) p = -p - 1;
                System.arraycopy(top, 1, top, 0, p - 1);
                top[p - 1] = v;
            }
        }
        if (n < KEEP) Arrays.sort(top, 0, n);
        for (int i = n - 1; i >= 0; i--) {
            int id = (int) top[i];
            out.add(new Understand.Name(names[id], by == null ? null : by[id]));
        }
        return out;
    }

    private static final class LongList {
        long[] a;
        int n;

        LongList(int k) {
            a = new long[Math.max(8, k)];
        }

        void add(long x) {
            if (n == a.length) a = Arrays.copyOf(a, n * 2);
            a[n++] = x;
        }

        long[] sorted() {
            long[] r = Arrays.copyOf(a, n);
            Arrays.sort(r);
            return r;
        }
    }
}
