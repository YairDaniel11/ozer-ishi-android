package il.ozerishi;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** תוצאות חיפוש לפי ספר ("איחוד תוצאות לפי ספר"): כל המקומות נספרים, גם אלה שהרשימה הרגילה לא מגיעה אליהם. */
final class SeforimGroup {
    /** יותר מזה מאותו ספר נספרים, אבל לא נשמרים לפתיחה. */
    static final int KEEP = 2000;

    static final class One {
        final long book;
        String title = "";
        /** כל המקומות. */
        int places;
        private int[] lines = new int[4];

        One(long book) {
            this.book = book;
        }

        void add(int line) {
            if (places < KEEP) {
                if (places == lines.length) lines = java.util.Arrays.copyOf(lines, Math.min(KEEP, places * 2));
                lines[places] = line;
            }
            places++;
        }

        /** כמה מקומות אפשר לפתוח. */
        int kept() {
            return Math.min(places, KEEP);
        }

        int line(int i) {
            return lines[i];
        }

        String count() {
            return places == 1 ? "מקום אחד" : places + " מקומות";
        }
    }

    private final Map<Long, One> books = new LinkedHashMap<>();
    int places;
    /** החיפוש נעצר לפני הסוף: ייתכן שיש עוד. */
    boolean partial;
    private One last;

    void add(long book, int line) {
        One o = last;
        if (o == null || o.book != book) {
            o = books.get(book);
            if (o == null) books.put(book, o = new One(book));
            last = o;
        }
        o.add(line);
        places++;
    }

    boolean isEmpty() {
        return places == 0;
    }

    /** לפי סדר הספרים בקבצים, כמו ברשימה הרגילה. */
    List<One> list() {
        return new ArrayList<>(books.values());
    }

    /** "12 ספרים, 340 מקומות". */
    String summary() {
        int n = books.size();
        String s = (n == 1 ? "ספר אחד" : n + " ספרים") + ", " + (places == 1 ? "מקום אחד" : places + " מקומות");
        return partial ? "לפחות " + s : s;
    }
}
