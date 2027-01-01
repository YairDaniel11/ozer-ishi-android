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
            TO = Pattern.compile("(^| )(?:[בל]-?)?(רבע|חמישה|עשרה|עשרים|עשר|חמש) ל-?([א-ת]+|\\d{1,2})(?= |$)");

    /** "שבע פחות רבע", "רבע לשבע" -> "בשעה 6:45". רק כשהמספר הוא שעה. */
    static String less(String s) {
        if (s.indexOf("פחות") < 0 && !s.matches(".*(רבע|חמישה|עשרה|עשרים|עשר|חמש) ל.*")) return s;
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

    private static final String[] MONTHS = {"ינואר", "פברואר", "מרץ", "אפריל", "מאי", "יוני", "יולי", "אוגוסט", "ספטמבר", "אוקטובר", "נובמבר", "דצמבר"};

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
        // "ב-15 בינואר", "ב-15/1", "ב-15 לחודש": קודם נקרא כ"היום בשעה 15:00"
        if (w[i].equals("ב") && i + 1 < w.length) {
            Matcher m = Pattern.compile("(\\d{1,2})(?:/(\\d{1,2})|\\.(\\d))?").matcher(w[i + 1]);
            if (m.matches()) {
                int d = Integer.parseInt(m.group(1)), mon = m.group(2) != null ? Integer.parseInt(m.group(2)) : m.group(3) != null ? Integer.parseInt(m.group(3)) : 0;
                words[0] = 2;
                if (mon == 0 && i + 2 < w.length) {
                    words[0] = 3;
                    for (int k = 0; k < MONTHS.length; k++) if (w[i + 2].equals("ב" + MONTHS[k]) || w[i + 2].equals("ל" + MONTHS[k])) mon = k + 1;
                    if (mon == 0 && w[i + 2].matches("[בל]חודש")) mon = -1;
                }
                if (mon != 0 && mon <= 12 && d >= 1 && d <= 31) {
                    Calendar c = (Calendar) now.clone(), t = (Calendar) now.clone();
                    if (mon > 0) c.set(Calendar.DAY_OF_MONTH, 1);
                    if (mon > 0) c.set(Calendar.MONTH, mon - 1);
                    c.set(Calendar.DAY_OF_MONTH, d);
                    if (c.before(t)) c.add(mon > 0 ? Calendar.YEAR : Calendar.MONTH, 1);
                    int n = (int) Math.round((c.getTimeInMillis() - t.getTimeInMillis()) / 86400000.0);
                    if (n > 0) return n;
                }
                words[0] = 1;
            }
        }
        return 0;
    }

    /** "שעה ועשרים דקות מעכשיו תעיר אותי" -> "בעוד שעה ועשרים דקות תעיר אותי". */
    static String fromNow(String text) {
        if (!text.contains(" מעכשיו")) return text;
        String[] w = text.trim().split("\\s+");
        for (int i = 1; i < w.length; i++) if (w[i].equals("מעכשיו")) for (int j = Math.max(0, i - 7); j < i; j++) {
            int[] used = {0};
            if (seconds(w, j, used) <= 0 || j + used[0] != i) continue;
            if (j > 0 && w[j - 1].matches("ב?עוד")) return join(w, i, i + 1);
            w[i] = null;
            StringBuilder b = new StringBuilder();
            for (int k = 0; k < w.length; k++) if (w[k] != null) b.append(b.length() > 0 ? " " : "").append(k == j ? "בעוד " : "").append(w[k]);
            return b.toString();
        }
        return text;
    }

    /** glued = לקבל "בשש" גם בלי "מחר"/חלק יום (בשעון מעורר ברור שזו שעה). */
    static When parseWhen(String text, Calendar now, boolean glued) {
        text = less(fromNow(text)).replaceAll("(?<![א-ת])((?:ב|ל)?שעה) ([01]?\\d|2[0-3])([0-5]\\d)(?![\\d:.])", "$1 $2:$3"); // "בשעה 946"
        // המזהה כותב "ב-12" / "ב-8:30": מפרידים את הב' כמו "ב 12"
        text = text.replaceAll("(^|\\s)ב-(?=\\d)", "$1ב ");
        String[] w = text.trim().split("\\s+");
        for (int i = 0; i < w.length; i++) {
            if (w[i].equals("בעוד") || w[i].equals("עוד") || w[i].equals("תוך") || w[i].equals("בתוך")) {
                int[] used = {0};
                int secs = seconds(w, i + 1, used);
                if (secs >= 60) {
                    Calendar c = (Calendar) now.clone();
                    c.add(Calendar.SECOND, secs);
                    return new When(c, join(w, i, i + 1 + used[0]));
                }
                if (secs > 0) {
                    Calendar c = (Calendar) now.clone();
                    c.add(Calendar.SECOND, secs);
                    return new When(c, join(w, i, i + 1 + used[0]), secs);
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
            // "מחר בערב בשמונה": חלק היום לפני השעה. "מחר בערב" בלי שעה: שעה רגילה לחלק הזה
            int before = tomorrow ? dayPart(w, j) : 0;
            if (before != 0) {
                String part = w[j];
                String nx = j + 1 < w.length ? w[j + 1] : "";
                if (!(nx.matches("ב|בשעה|שעה|ב\\d.*") || nx.length() > 2 && nx.startsWith("ב") && parse(new String[]{nx.substring(1)}, 0) != null)) {
                    Calendar c = morning(now, ahead);
                    c.set(Calendar.HOUR_OF_DAY, part.equals("בבוקר") ? 8 : part.equals("בצהריים") ? 13 : part.equals("בלילה") ? 21 : part.equals("בערב") ? 19 : 15);
                    return new When(c, join(w, start, j + 1));
                }
                j++;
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
            else pm = before;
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

    /**
     * משך בדקות מהמילה i: "10 דקות", "שעתיים", "רבע שעה", "שעה וחצי", "שעה ועשרים דקות", "שעתיים פחות רבע",
     * "יום ושלוש שעות". 0 אם לא זוהה. used[0] = כמה מילים.
     */
    static int duration(String[] w, int i, int[] used) {
        int total = part(w, i, used);
        if (total == 0) return 0;
        // "שעה ועשרים דקות" (המשתמש, 25.12.2026: נקבע לשעה, ו"ועשרים דקות" הפך לתיאור)
        for (int guard = 0; guard < 3; guard++) {
            int[] u = {0};
            int more = tail(w, i + used[0], total, u);
            if (u[0] == 0 || total + more <= 0) break;
            total += more;
            used[0] += u[0];
        }
        return total;
    }

    /** משך בשניות: כמו duration, וגם "עשרים שניות", "דקה וחצי", "חצי דקה", "שתי דקות ועשר שניות". 0 אם לא זוהה. */
    static int seconds(String[] w, int i, int[] used) {
        if (i + 1 < w.length && w[i].equals("חצי") && w[i + 1].equals("דקה")) {
            used[0] = 2;
            return 30;
        }
        int m = duration(w, i, used);
        if (m == 0) return bareSeconds(w, i, used);
        int at = i + used[0];
        if (at >= w.length || !w[at - 1].startsWith("דק")) return m * 60;
        if (w[at].equals("וחצי")) {
            used[0]++;
            return m * 60 + 30;
        }
        String[] x = w.clone();
        int skip = w[at].equals("ועוד") || w[at].equals("ו") ? 1 : 0;
        if (skip == 0 && w[at].length() > 2 && w[at].startsWith("ו")) x[at] = w[at].substring(1).replaceFirst("^-", "");
        int[] u = {0};
        int more = bareSeconds(x, at + skip, u);
        if (more == 0 || more >= 60) return m * 60;
        used[0] += skip + u[0];
        return m * 60 + more;
    }

    /** "דקה אחת", "20 דקות", "שעה", "שעה ו-20 דקות", "3 שעות", "דקה אחת ו-30 שניות". */
    static String lengthText(int secs) {
        int h = secs / 3600, m = secs / 60 % 60, s = secs % 60;
        StringBuilder b = new StringBuilder(h == 0 ? "" : h == 1 ? "שעה" : h == 2 ? "שעתיים" : h + " שעות");
        if (m > 0) b.append(b.length() > 0 ? " ו-" : "").append(m == 1 ? b.length() > 0 ? "דקה" : "דקה אחת" : m + " דקות");
        if (s > 0) b.append(b.length() > 0 ? " ו-" : "").append(s == 1 ? "שנייה" : s + " שניות");
        return b.toString().replace("ו-דקה", "ודקה").replace("ו-שנייה", "ושנייה");
    }

    private static int bareSeconds(String[] w, int i, int[] used) {
        Num n = i < w.length ? parse(w, i) : null;
        if (n == null || n.value <= 0 || i + n.words >= w.length || !w[i + n.words].matches("שני(?:ות|י?ה)")) return 0;
        used[0] = n.words + 1;
        return n.value;
    }

    /** יחידה אחת: "שעה", "3 שעות", "חצי שעה", "20 דקות", "יומיים". */
    private static int part(String[] w, int i, int[] used) {
        if (i >= w.length) return 0;
        String a = w[i], b = i + 1 < w.length ? w[i + 1] : "", c = i + 2 < w.length ? w[i + 2] : "";
        int one = b.equals("אחת") || b.equals("אחד") ? 2 : 1;
        switch (a) {
            case "דקה": used[0] = one; return 1;
            case "שעתיים": used[0] = 1; return 120;
            case "רבע": if (b.equals("שעה")) { used[0] = 2; return 15; } return 0;
            case "חצי": if (b.equals("שעה")) { used[0] = 2; return 30; } return 0;
            case "שליש": if (b.equals("שעה")) { used[0] = 2; return 20; } return 0;
            case "שלושת": case "שלשת": case "שלושה": case "שלוש": case "3": if (b.equals("רבעי") && c.equals("שעה")) { used[0] = 3; return 45; } break;
            case "שעה": used[0] = one; return 60;
            case "יום": used[0] = one; return 24 * 60;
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
        else return 0; // שניות - ב-parseWhen
        used[0] = n.words + 1;
        return n.value * mult;
    }

    /** מה שמצטרף למשך: "וחצי", "ורבע", "ועשרים דקות", "ו-20 דקות", "ועוד חמש דקות", "עשרים דקות", "פחות עשר דקות", "ועשרים". */
    private static int tail(String[] w, int i, int total, int[] used) {
        if (i >= w.length || total % 60 != 0) return 0;
        boolean days = total % (24 * 60) == 0;
        String a = w[i];
        int skip = 0;
        boolean and = false, less = false;
        if (a.equals("פחות")) {
            less = true;
            skip = 1;
        } else if (a.equals("ועוד") || a.equals("ו") || a.equals("פלוס") || a.equals("ו-")) {
            and = true;
            skip = 1;
        } else if (a.startsWith("ו") && a.length() > 1) {
            and = true;
        }
        int at = i + skip;
        if (at >= w.length) return 0;
        String[] x = w;
        if (and && skip == 0) {
            x = w.clone();
            x[at] = a.substring(1).replaceFirst("^-", "");
            if (x[at].isEmpty()) return 0;
        }
        String next = at + 1 < x.length ? x[at + 1] : "";
        if (and && x[at].equals("חצי") && !next.equals("שעה")) {
            used[0] = skip + 1;
            return days ? 12 * 60 : 30;
        }
        if ((and || less) && !days && x[at].equals("רבע") && !next.equals("שעה")) {
            used[0] = skip + 1;
            return less ? -15 : 15;
        }
        int[] u = {0};
        int m = part(x, at, u);
        // רק יחידה קטנה יותר: "שעה ועשרים דקות", "יום ושלוש שעות", ולא "שעה שעתיים"
        if (m > 0 && m < (days ? 24 * 60 : 60) && (and || less || x[at + u[0] - 1].startsWith("דק"))) {
            used[0] = skip + u[0];
            return less ? -m : m;
        }
        // "בעוד שעה ועשרים", בלי "דקות": רק מספר עגול, ואחריו סוף הבקשה או מה לעשות
        if (and && !days) {
            Num n = parse(x, at);
            String after = n == null || at + n.words >= x.length ? "" : x[at + n.words];
            if (n != null && n.value >= 5 && n.value < 60 && n.value % 5 == 0 && (after.isEmpty() || after.matches("[לש]\\S{2,}|את"))) {
                used[0] = skip + n.words;
                return n.value;
            }
        }
        return 0;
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
