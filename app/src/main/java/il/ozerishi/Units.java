package il.ozerishi;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * המרת יחידות: אורך, משקל, נפח, טמפרטורה.
 * "כמה זה 5 מייל בקילומטרים", "30 מעלות פרנהייט בצלזיוס", "כמה סנטימטר באינץ'", "המר 2 כוסות למיליליטר".
 * מידות מטבח בנפח בלבד: כפית 5 מ"ל, כף 15 מ"ל (המידות המטריות המקובלות), כוס 240 מ"ל (המקובל בארץ).
 * גרמים בכוס של מצרך (קמח, סוכר...) תלויים במצרך ובאופן המילוי - אין ערך אמין, ולכן לא ממירים.
 */
final class Units {
    private Units() { }

    static final int LEN = 0, MASS = 1, VOL = 2, TEMP = 3;

    static final class Unit {
        final String name;     // לתצוגה
        final int dim;
        final double factor;   // ביחידת הבסיס: מטר, ק"ג, ליטר (בטמפרטורה: 0=צלזיוס 1=פרנהייט 2=קלווין)
        final String[] words;

        Unit(String name, int dim, double factor, String... words) {
            this.name = name;
            this.dim = dim;
            this.factor = factor;
            this.words = words;
        }
    }

    static final Unit[] UNITS = {
            new Unit("מילימטר", LEN, 0.001, "מילימטר", "מילימטרים", "מ\"מ"),
            new Unit("סנטימטר", LEN, 0.01, "סנטימטר", "סנטימטרים", "ס\"מ", "סנטים", "סנטי"),
            new Unit("מטר", LEN, 1, "מטר", "מטרים"),
            new Unit("קילומטר", LEN, 1000, "קילומטר", "קילומטרים", "ק\"מ"),
            new Unit("אינץ'", LEN, 0.0254, "אינץ'", "אינץ", "אינצ'", "אינטש", "אינצים", "אינצ'ים"),
            new Unit("רגל", LEN, 0.3048, "רגל", "רגליים", "רגלים", "פיט", "פוט"),
            new Unit("יארד", LEN, 0.9144, "יארד", "יארדים"),
            new Unit("מייל", LEN, 1609.344, "מייל", "מיילים"),
            new Unit("מיליגרם", MASS, 1e-6, "מיליגרם", "מיליגרמים", "מ\"ג"),
            new Unit("גרם", MASS, 0.001, "גרם", "גרמים", "גר'"),
            new Unit("קילוגרם", MASS, 1, "קילוגרם", "קילוגרמים", "ק\"ג", "קילו"),
            new Unit("טון", MASS, 1000, "טון", "טונות", "טונה"),
            new Unit("ליברה", MASS, 0.45359237, "ליברה", "ליברות", "פאונד", "פאונדים", "פאונדס"),
            new Unit("אונקיה", MASS, 0.028349523125, "אונקיה", "אונקיות"),
            new Unit("מיליליטר", VOL, 0.001, "מיליליטר", "מיליליטרים", "מ\"ל", "סמ\"ק", "סי סי"),
            new Unit("ליטר", VOL, 1, "ליטר", "ליטרים"),
            new Unit("גלון", VOL, 3.785411784, "גלון", "גלונים"),   // גלון אמריקאי
            new Unit("כוס", VOL, 0.24, "כוס", "כוסות"),
            new Unit("כף", VOL, 0.015, "כף", "כפות"),
            new Unit("כפית", VOL, 0.005, "כפית", "כפיות"),
            // גם כתיבים שהמזהה הקולי מוציא ("פרנייט", "צלזיס")
            new Unit("צלזיוס", TEMP, 0, "צלזיוס", "צלזיס", "צלסיוס", "צלציוס", "מעלות צלזיוס"),
            new Unit("פרנהייט", TEMP, 1, "פרנהייט", "פרנהיט", "פרנייט", "פרנהט", "פרנהייט", "פרנהיייט",
                    "מעלות פרנהייט", "מעלות פרנהיט", "מעלות פרנייט"),
            new Unit("קלווין", TEMP, 2, "קלווין", "קלוין"),
    };

    private static final class Hit {
        final Unit u;
        final int word;   // מיקום המילה הראשונה
        final int len;

        Hit(Unit u, int word, int len) {
            this.u = u;
            this.word = word;
            this.len = len;
        }
    }

    /** יחידה שמתחילה במילה i (עם או בלי ב/ל/ה/מ בהתחלה), או null. */
    private static Hit unitAt(String[] w, int i) {
        Hit best = null;
        for (Unit u : UNITS) {
            for (String word : u.words) {
                String[] parts = word.split(" ");
                if (i + parts.length > w.length) continue;
                boolean ok = true;
                for (int k = 0; k < parts.length && ok; k++) {
                    String x = w[i + k];
                    if (k == 0) ok = x.equals(parts[0]) || stripPrefix(x).equals(parts[0]);
                    else ok = x.equals(parts[k]);
                }
                if (ok && (best == null || parts.length > best.len)) best = new Hit(u, i, parts.length);
            }
        }
        return best;
    }

    private static String stripPrefix(String x) {
        String s = x;
        if (s.length() > 2 && (s.startsWith("ב-") || s.startsWith("ל-") || s.startsWith("מ-"))) return s.substring(2);
        if (s.length() > 2 && "בלהמ".indexOf(s.charAt(0)) >= 0) s = s.substring(1);
        if (s.length() > 2 && s.charAt(0) == 'ה') s = s.substring(1); // "בקילומטרים", "להקילו"
        return s;
    }

    /** כמות שמתחילה במילה i: ספרות (גם עשרוניות) או מילים. [ערך, מילים] או null. */
    private static double[] amountAt(String[] w, int i) {
        if (i >= w.length) return null;
        String a = w[i].replaceFirst("^(ה-|ב-|ל-|מ-)", "");
        if (a.matches("-?\\d+([.,]\\d+)?")) return new double[]{Double.parseDouble(a.replace(',', '.')), 1};
        if (a.equals("חצי")) return new double[]{0.5, 1};
        HebNum.Num n = HebNum.parse(w, i);
        if (n == null) return null;
        double v = n.value;
        int used = n.words;
        if (i + used < w.length && w[i + used].equals("וחצי")) {
            v += 0.5;
            used++;
        }
        return new double[]{v, used};
    }

    /** תשובה (טקסט) או null אם זו לא בקשת המרה. KITCHEN = גרמים בכוס וכדומה. */
    static final String KITCHEN = "kitchen";

    static String[] convert(String t) {
        String s = t.replaceAll("\\s+", " ").trim()
                .replaceAll("(^| )(ב|ל)?צל (זיוס|סיוס|זיס)( |$)", "$1$2צלזיוס$4");
        String[] w = s.split(" ");
        List<Hit> hits = new ArrayList<>();
        for (int i = 0; i < w.length; i++) {
            Hit h = unitAt(w, i);
            if (h != null) {
                hits.add(h);
                i += h.len - 1;
            }
        }
        if (hits.size() < 2) return null;
        // גם "שלושים מעלות פרנהייט בצלזיוס" - מתחיל במספר במילים
        boolean ask = s.matches("^(כמה|המר|תמיר|תמירי|המירי|המרה|כמה זה|מה זה|תחשב|חשב)( .*)?$") || s.matches("^-?\\d.*")
                || HebNum.parse(w, 0) != null;
        if (!ask) return null;
        // כמות: המספר שלפני אחת היחידות
        Hit from = null, to = null;
        double amount = 1;
        for (Hit h : hits) {
            for (int back = 1; back <= 3 && from == null; back++) {
                int st = h.word - back;
                if (st < 0) break;
                // "30 מעלות פרנהייט": "מעלות" בין המספר ליחידה
                int skip = w[h.word - 1].equals("מעלות") && back > 1 ? 1 : 0;
                double[] a = amountAt(w, st);
                if (a != null && (int) a[1] + skip == back) {
                    from = h;
                    amount = a[0];
                }
            }
            if (from != null) break;
        }
        // "בקילו וחצי", "שני ליטר ורבע"
        for (Hit h : hits) {
            if (from != null && h != from || h.word + h.len >= w.length) continue;
            String more = w[h.word + h.len];
            double add = more.equals("וחצי") ? 0.5 : more.equals("ורבע") ? 0.25 : 0;
            if (add == 0) continue;
            from = h;
            amount += add;
            break;
        }
        if (from != null) {
            for (Hit h : hits) if (h != from) { to = h; break; }
        } else {
            if (!ask) return null;
            // "כמה סנטימטר באינץ'" - מתרגמים יחידה אחת מהשנייה
            to = hits.get(0);
            from = hits.get(1);
        }
        if (to == null || (!ask && from == null)) return null;
        if (from.u.dim != to.u.dim) {
            boolean kitchen = (from.u.dim == MASS && to.u.dim == VOL) || (from.u.dim == VOL && to.u.dim == MASS);
            kitchen &= from.u.name.startsWith("כ") || to.u.name.startsWith("כ"); // כוס / כף / כפית
            return kitchen ? new String[]{KITCHEN} : null;
        }
        if (from.u == to.u) return null;
        double v;
        if (from.u.dim == TEMP) {
            double c = from.u.factor == 0 ? amount : from.u.factor == 1 ? (amount - 32) * 5 / 9 : amount - 273.15;
            v = to.u.factor == 0 ? c : to.u.factor == 1 ? c * 9 / 5 + 32 : c + 273.15;
        } else {
            v = amount * from.u.factor / to.u.factor;
        }
        String a = fmt(amount), r = fmt(v);
        String text = a + " " + from.u.name + " = " + r + " " + to.u.name;
        String speech = a + " " + from.u.name + " הם " + r.replace("-", "מינוס ") + " " + to.u.name;
        return new String[]{text, speech, r};
    }

    static String fmt(double v) {
        if (Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 1e12) return String.valueOf((long) Math.rint(v));
        double av = Math.abs(v);
        String s;
        if (av >= 100) s = String.format(Locale.ROOT, "%.1f", v);
        else if (av >= 1) s = String.format(Locale.ROOT, "%.2f", v);
        else s = String.format(Locale.ROOT, "%.4f", v);
        s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }
}
