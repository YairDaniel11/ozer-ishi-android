package il.ozerishi;

import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** מספרים וזמנים בעברית מדוברת: "עשרים וחמש", "רבע שעה", "בשעה שמונה וחצי בערב", "מחר ב-7:30". */
final class HebNum {
    private HebNum() {}

    private static final Map<String, Integer> UNITS = new HashMap<>();
    private static final Map<String, Integer> TENS = new HashMap<>();

    static {
        String[][] u = {
                {"1", "אחד", "אחת"}, {"2", "שניים", "שתיים", "שני", "שתי", "שנים", "שתים"},
                {"3", "שלוש", "שלושה", "שלושת"}, {"4", "ארבע", "ארבעה", "ארבעת"},
                {"5", "חמש", "חמישה", "חמשת"}, {"6", "שש", "שישה", "ששת"},
                {"7", "שבע", "שבעה", "שבעת"}, {"8", "שמונה", "שמונת"},
                {"9", "תשע", "תשעה", "תשעת"}, {"10", "עשר", "עשרה", "עשרת"}};
        for (String[] row : u) for (int i = 1; i < row.length; i++) UNITS.put(row[i], Integer.parseInt(row[0]));
        String[][] t = {{"20", "עשרים"}, {"30", "שלושים"}, {"40", "ארבעים"}, {"50", "חמישים"},
                {"60", "שישים"}, {"70", "שבעים"}, {"80", "שמונים"}, {"90", "תשעים"}, {"100", "מאה"}};
        for (String[] row : t) TENS.put(row[1], Integer.parseInt(row[0]));
    }

    /** תוצאת פענוח: ערך ומספר המילים שנצרכו. */
    static final class Num {
        final int value;
        final int words;

        Num(int v, int w) {
            value = v;
            words = w;
        }
    }

    private static String stripVav(String w) {
        return w.length() > 1 && w.charAt(0) == 'ו' && !UNITS.containsKey(w) && !TENS.containsKey(w) ? w.substring(1) : w;
    }

    /** מספר שמתחיל במילה i (ספרות או מילים), או null. */
    static Num parse(String[] w, int i) {
        if (i >= w.length) return null;
        String a = w[i];
        if (a.matches("\\d{1,4}")) return new Num(Integer.parseInt(a), 1);
        Integer t = TENS.get(a);
        if (t != null) {
            if (i + 1 < w.length) {
                Integer u = UNITS.get(stripVav(w[i + 1]));
                if (u != null && u < 10 && w[i + 1].charAt(0) == 'ו') return new Num(t + u, 2);
            }
            return new Num(t, 1);
        }
        Integer u = UNITS.get(a);
        if (u != null) {
            // אחת עשרה, שנים עשר...
            if (u < 10 && i + 1 < w.length && (w[i + 1].equals("עשרה") || w[i + 1].equals("עשר"))) return new Num(u + 10, 2);
            return new Num(u, 1);
        }
        return null;
    }

    /**
     * מספר גדול במילים מהמילה i: "אלפיים חמש מאות שבעים וחמש" -> 2575, "שלושת אלפים ומאה" -> 3100.
     * null אם אין שם מאות או אלפים (למספר קטן - parse).
     */
    static Num big(String[] w, int i) {
        int k = i, value = 0;
        boolean any = false;
        // אלפים
        if (k < w.length) {
            String a = stripVav(w[k]);
            if (a.equals("אלף")) { value = 1000; k++; any = true; }
            else if (a.equals("אלפיים")) { value = 2000; k++; any = true; }
            else if (k + 1 < w.length && w[k + 1].equals("אלפים") && UNITS.containsKey(a)) { value = UNITS.get(a) * 1000; k += 2; any = true; }
        }
        // מאות
        if (k < w.length) {
            String a = stripVav(w[k]);
            if (a.equals("מאה")) { value += 100; k++; any = true; }
            else if (a.equals("מאתיים")) { value += 200; k++; any = true; }
            else if (k + 1 < w.length && w[k + 1].equals("מאות") && UNITS.containsKey(a) && UNITS.get(a) < 10) { value += UNITS.get(a) * 100; k += 2; any = true; }
        }
        if (!any) return null;
        // עשרות ויחידות ("שבעים וחמש", "וחמש", "ושלושים")
        if (k < w.length) {
            String[] rest = new String[w.length - k];
            for (int j = k; j < w.length; j++) rest[j - k] = j == k ? stripVav(w[j]) : w[j];
            Num n = parse(rest, 0);
            if (n != null && n.value < 100) {
                value += n.value;
                k += n.words;
            }
        }
        return new Num(value, k - i);
    }

    // ---------- מספרי טלפון מדוברים ----------

    /** רצף ספרות שהוכתב: הספרות ומספר המילים שנצרכו. */
    static final class Digits {
        final String digits;
        final int words;

        Digits(String d, int w) {
            digits = d;
            words = w;
        }
    }

    /**
     * רצף מספרים מהמילה i והלאה כמחרוזת ספרות: "אפס חמש אפס שלוש" -> "0503",
     * "חמישים ושתיים" -> "52", "050-1234567" -> "0501234567". null אם המילה הראשונה אינה מספר.
     */
    static Digits digits(String[] w, int i) {
        StringBuilder sb = new StringBuilder();
        int k = i;
        while (k < w.length) {
            String a = w[k];
            String clean = a.replaceAll("[\\-()]", "");
            if (k == i) clean = clean.replaceFirst("^(ל|ב)(?=\\d)", "");
            if (clean.matches("\\+?\\d+")) {
                if (clean.startsWith("+") && sb.length() > 0) break;
                sb.append(clean);
                k++;
                continue;
            }
            if (a.equals("אפס") || a.equals("ואפס") || (k == i && (a.equals("לאפס") || a.equals("באפס")))) {
                sb.append('0');
                k++;
                continue;
            }
            Num n = parse(w, k);
            if (n == null && a.length() > 2 && a.charAt(0) == 'ו') {
                // "שבע ושתיים" - ספרה בודדת עם ו' החיבור
                n = parse(new String[]{a.substring(1)}, 0);
                if (n != null && n.words != 1) n = null;
            }
            if (n == null || n.value > 100) break;
            sb.append(n.value);
            k += n.words;
        }
        return sb.length() == 0 ? null : new Digits(sb.toString(), k - i);
    }

    // ---------- זמנים ----------

    /** זמן שזוהה במשפט, והטקסט שנשאר אחרי הסרת ביטוי הזמן. */
    static final class When {
        final Calendar at;
        final String rest;
        /** "בעוד עשר שניות" = 10; בזמן אחר 0. */
        final int seconds;

        When(Calendar at, String rest) {
            this(at, rest, 0);
        }

        When(Calendar at, String rest, int seconds) {
            this.at = at;
            this.rest = rest;
            this.seconds = seconds;
        }
    }

    /** "9:47", "9.47", ו"9-47" כפי שההכתבה כותבת (יומן 20.12.2026). */
    private static final Pattern CLOCK = Pattern.compile("(\\d{1,2})[:.\\-](\\d{2})(?!\\d)");

    /** מזהה "בעוד ..." או "(מחר) בשעה ..." . now = הזמן הנוכחי. null אם לא נמצא זמן. */
    static When parseWhen(String text, Calendar now) {
        return parseWhen(text, now, false);
    }

    private static final Pattern LESS = Pattern.compile("(^| )(בשעה |לשעה |ב |ל-?|ב-?)?([א-ת]+|\\d{1,2}) פחות (רבע|חמישה|חמש|עשרה|עשר|עשרים)(?: דקות)?(?= |$)"),
            TO = Pattern.compile("(^| )(?:[בל]-?)?(רבע|חמישה|עשרה|עשרים) ל-?([א-ת]+|\\d{1,2})(?= |$)");

    /** "שבע פחות רבע", "רבע לשבע" -> "בשעה 6:45". רק כשהמספר הוא שעה. */
    static String less(String s) {
        if (s.indexOf("פחות") < 0 && !s.matches(".*(רבע|חמישה|עשרה|עשרים) ל.*")) return s;
        Matcher m = LESS.matcher(s);
        if (m.find()) {
            Num n = parse(new String[]{m.group(3)}, 0);
            if (n == null && m.group(3).length() > 2 && "בל".indexOf(m.group(3).charAt(0)) >= 0) n = parse(new String[]{m.group(3).substring(1)}, 0);
            if (n != null && n.value >= 1 && n.value <= 12) return s.substring(0, m.start()) + m.group(1) + before(n.value, m.group(4)) + s.substring(m.end());
        }
        m = TO.matcher(s);
        if (m.find()) {
            Num n = parse(new String[]{m.group(3)}, 0);
            // "עשרה לשתיים" - שעה; "טיימר עשרה לביצה" - לא
            if (n != null && n.value >= 1 && n.value <= 12) return s.substring(0, m.start()) + m.group(1) + before(n.value, m.group(2)) + s.substring(m.end());
        }
        return s;
    }

    private static String before(int hour, String less) {
        int m = less.equals("רבע") ? 15 : less.startsWith("עשרים") ? 20 : less.startsWith("עשר") ? 10 : 5;
        return "בשעה " + (hour == 1 ? 12 : hour - 1) + ":" + (60 - m);
    }

    /** כמה ימים מהיום: "מחר" 1, "מחרתיים" 2, "ביום חמישי" / "יום חמישי" - עד החמישי הקרוב. words[0] = כמה מילים. 0 = לא. */
    private static int dayAhead(String[] w, int i, Calendar now, int[] words) {
        words[0] = 1;
        if (w[i].equals("מחר")) return 1;
        if (w[i].equals("מחרתיים")) return 2;
        if (i + 1 < w.length && (w[i].equals("ביום") || w[i].equals("יום"))) {
            String[] d = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
            for (int k = 0; k < d.length; k++) {
                if (!w[i + 1].equals(d[k])) continue;
                words[0] = 2;
                int a = (k + 1 - now.get(Calendar.DAY_OF_WEEK) + 7) % 7;
                return a == 0 ? 7 : a;
            }
        }
        return 0;
    }

    /** glued = לקבל "בשש" גם בלי "מחר"/חלק יום (בשעון מעורר ברור שזו שעה). */
    static When parseWhen(String text, Calendar now, boolean glued) {
        text = less(text);
        // המזהה כותב "ב-12" / "ב-8:30": מפרידים את הב' כמו "ב 12"
        text = text.replaceAll("(^|\\s)ב-(?=\\d)", "$1ב ");
        String[] w = text.trim().split("\\s+");
        for (int i = 0; i < w.length; i++) {
            if (w[i].equals("בעוד") || w[i].equals("עוד")) {
                int[] used = {0};
                int minutes = duration(w, i + 1, used);
                if (minutes > 0) {
                    Calendar c = (Calendar) now.clone();
                    c.add(Calendar.MINUTE, minutes);
                    return new When(c, join(w, i, i + 1 + used[0]));
                }
                Num n = i + 1 < w.length ? parse(w, i + 1) : null;
                int u = n == null ? w.length : i + 1 + n.words;
                if (u < w.length && n.value > 0 && w[u].matches("שני(?:ות|י?ה)")) {
                    Calendar c = (Calendar) now.clone();
                    c.add(Calendar.SECOND, n.value);
                    return new When(c, join(w, i, u + 1), n.value);
                }
            }
        }
        for (int i = 0; i < w.length; i++) {
            int start = i;
            int j = i;
            int[] dayWords = {0};
            int ahead = dayAhead(w, i, now, dayWords);
            boolean tomorrow = ahead > 0;
            if (tomorrow) j += dayWords[0];
            if (j >= w.length) {
                if (!tomorrow) continue;
                return new When(morning(now, ahead), join(w, start, start + dayWords[0]));
            }
            String word = w[j];
            // "בשמונה", "בשבע וחצי" - ב' צמודה למספר. רק עם "מחר", חלק יום או חצי/רבע,
            // כדי לא לתפוס מילים אחרות שמתחילות בב'. מפרידים את הב' ומנתחים שוב.
            // המזהה שומע לפעמים "בשתיים בצהריים" כ"ושתיים בצהריים" - עם חלק יום אחריו זו אותה ב'
            boolean vavAsBet = word.length() > 2 && word.startsWith("ו") && dayPart(w, j + 1) != 0;
            if (word.length() > 2 && (word.startsWith("ב") || vavAsBet) && !word.equals("בשעה")
                    && parse(new String[]{word.substring(1)}, 0) != null) {
                String nx = j + 1 < w.length ? w[j + 1] : "";
                if (glued || tomorrow || dayPart(w, j + 1) != 0 || nx.equals("וחצי") || nx.equals("ורבע") || nx.equals("אחרי")) {
                    String[] w2 = w.clone();
                    w2[j] = "ב " + word.substring(1);
                    return parseWhen(join(w2, -1, -1), now, false);
                }
            }
            int hour = -1, minute = 0, end;
            Matcher m = CLOCK.matcher(word);
            if ((word.equals("בשעה") || word.equals("שעה") || word.equals("ב")) && j + 1 < w.length) {
                Matcher m2 = CLOCK.matcher(w[j + 1]);
                if (m2.find()) {
                    hour = Integer.parseInt(m2.group(1));
                    minute = Integer.parseInt(m2.group(2));
                    end = j + 2;
                    if (end < w.length && (w[end].equals("דקות") || w[end].equals("דקה"))) end++; // "שעה 9.47 דקות"
                } else {
                    Num n = parse(w, j + 1);
                    if (n == null) continue;
                    hour = n.value;
                    end = j + 1 + n.words;
                    if (end < w.length) {
                        String f = w[end];
                        if (f.equals("וחצי")) { minute = 30; end++; }
                        else if (f.equals("ורבע")) { minute = 15; end++; }
                        else if (f.startsWith("ו")) {
                            Num mm = parse(new String[]{f.substring(1)}, 0);
                            if (mm != null) {
                                String[] tmp = w.clone();
                                tmp[end] = f.substring(1);
                                Num full = parse(tmp, end);
                                minute = full.value;
                                end += full.words;
                                if (end < w.length && (w[end].equals("דקות") || w[end].equals("דקה"))) end++;
                            }
                        } else if (hour <= 12) {
                            // "שבע ארבעים וחמש", "שמונה עשרים" - דקות בלי ו' (10 עד 59)
                            Num mm = parse(w, end);
                            if (mm != null && mm.value >= 10 && mm.value <= 59) {
                                minute = mm.value;
                                end += mm.words;
                                if (end < w.length && (w[end].equals("דקות") || w[end].equals("דקה"))) end++;
                            }
                        }
                    }
                }
            } else if (m.find() && (word.startsWith("ב") || tomorrow) && m.start() <= 2) {
                hour = Integer.parseInt(m.group(1));
                minute = Integer.parseInt(m.group(2));
                end = j + 1;
            } else {
                if (tomorrow) {
                    // "מחר" בלי שעה - תשע בבוקר
                    return new When(morning(now, ahead), join(w, start, start + dayWords[0]));
                }
                continue;
            }
            if (hour < 0 || hour > 23 || minute > 59) continue;
            int pm = dayPart(w, end);
            if (pm != 0) end++;
            if (end < w.length && w[end].equals("אחרי") && end + 1 < w.length && w[end + 1].equals("הצהריים")) {
                pm = 1;
                end += 2;
            }
            Calendar c = (Calendar) now.clone();
            c.set(Calendar.SECOND, 0);
            c.set(Calendar.MILLISECOND, 0);
            if (tomorrow) c.add(Calendar.DAY_OF_MONTH, ahead);
            int h = hour;
            if (pm == 2) {
                // "בלילה": שתים עשרה = חצות, אחת עד ארבע = לפנות בוקר, חמש עד אחת עשרה = ערב
                if (h == 12) h = 0;
                else if (h > 4 && h < 12) h += 12;
            } else if (pm > 0 && h < 12) {
                h += 12;
            }
            if (pm < 0 && h == 12) h = 0;
            c.set(Calendar.HOUR_OF_DAY, h);
            c.set(Calendar.MINUTE, minute);
            if (!tomorrow && c.before(now)) {
                // "בשעה 5" כשכבר 9 בבוקר -> 17:00; אחרת מחר
                if (pm == 0 && h < 12) {
                    c.add(Calendar.HOUR_OF_DAY, 12);
                    if (c.before(now)) c.add(Calendar.HOUR_OF_DAY, 12);
                } else {
                    c.add(Calendar.DAY_OF_MONTH, 1);
                }
            }
            return new When(c, join(w, start, end));
        }
        return null;
    }

    private static Calendar morning(Calendar now, int ahead) {
        Calendar c = (Calendar) now.clone();
        c.add(Calendar.DAY_OF_MONTH, ahead);
        c.set(Calendar.HOUR_OF_DAY, 9);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        return c;
    }

    /** 1 = אחה"צ/ערב, 2 = לילה, -1 = בוקר, 0 = לא צוין. */
    private static int dayPart(String[] w, int i) {
        if (i >= w.length) return 0;
        String s = w[i];
        if (s.equals("בלילה")) return 2;
        if (s.equals("בערב") || s.equals("בצהריים") || s.equals("אחה\"צ")) return 1;
        if (s.equals("בבוקר")) return -1;
        return 0;
    }

    /** משך בדקות מהמילה i: "10 דקות", "שעתיים", "רבע שעה", "שעה וחצי", "דקה". 0 אם לא זוהה. */
    static int duration(String[] w, int i, int[] used) {
        if (i >= w.length) return 0;
        String a = w[i];
        switch (a) {
            case "דקה": used[0] = 1; return 1;
            case "שעתיים": used[0] = 1; return 120;
            case "רבע": if (i + 1 < w.length && w[i + 1].equals("שעה")) { used[0] = 2; return 15; } return 0;
            case "חצי": if (i + 1 < w.length && w[i + 1].equals("שעה")) { used[0] = 2; return 30; } return 0;
            case "שעה": {
                if (i + 1 < w.length && w[i + 1].equals("וחצי")) { used[0] = 2; return 90; }
                if (i + 1 < w.length && w[i + 1].equals("ורבע")) { used[0] = 2; return 75; }
                used[0] = 1;
                return 60;
            }
            case "יום": used[0] = 1; return 24 * 60;
            case "יומיים": used[0] = 1; return 48 * 60;
            default: break;
        }
        Num n = parse(w, i);
        if (n == null || i + n.words >= w.length) return 0;
        String unit = w[i + n.words];
        int mult;
        if (unit.startsWith("דק")) mult = 1;
        else if (unit.startsWith("שע")) mult = 60;
        else if (unit.equals("ימים") || unit.equals("יום")) mult = 24 * 60;
        else if (unit.startsWith("שני")) mult = 0; // שניות - ב-parseWhen
        else return 0;
        used[0] = n.words + 1;
        int total = n.value * mult;
        // "שעתיים וחצי", "3 שעות וחצי"
        if (mult == 60 && i + used[0] < w.length && w[i + used[0]].equals("וחצי")) {
            total += 30;
            used[0]++;
        }
        return total;
    }

    private static String join(String[] w, int cutFrom, int cutTo) {
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < w.length; k++) {
            if (k >= cutFrom && k < cutTo) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(w[k]);
        }
        return sb.toString();
    }
}
