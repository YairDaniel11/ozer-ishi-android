// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/nlu/SlotExtractor.kt
package il.ozerishi.nlu;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static il.ozerishi.nlu.HebrewNumbers.set;

/**
 * חילוץ משבצות בכללים לכל כוונה. רץ אחרי המסווג ותלוי בכוונה. הסדר בתוך כוונה חשוב: תאריכים, שעות, מספרים
 * וביטויים קבועים נלקחים קודם ומסומנים כתפוסים, כך שמשבצות של טקסט חופשי (תחנה, מקום, איש קשר, תזכורת, הודעה,
 * חיפוש) נבנות ממה שנשאר. תרגום מדויק של SlotExtractor.kt (Kotlin) ל-Java 8.
 */
public final class SlotExtractor {

    public SlotResult extract(String text, String intent, Day ref) {
        Utt u = new Utt(text);
        SlotResult r = new SlotResult();
        if ("GET_DEPARTURES".equals(intent)) departures(u, r, ref);
        else if ("FIND_ROUTE".equals(intent)) route(u, r, ref);
        else if ("NEARBY_STOPS".equals(intent)) nearby(u, r);
        else if ("SEARCH_STOP".equals(intent)) searchStop(u, r);
        else if ("LINE_INFO".equals(intent)) lineInfo(u, r);
        else if ("LINE_SCHEDULE".equals(intent)) schedule(u, r, ref);
        else if ("TRANSIT_DIAL".equals(intent)) dial(u, r);
        else if ("OPEN_APP".equals(intent)) openApp(u, r);
        else if ("MAKE_CALL".equals(intent)) call(u, r);
        else if ("SEND_SMS".equals(intent)) sms(u, r);
        else if ("SET_ALARM".equals(intent)) alarm(u, r, ref);
        else if ("SET_REMINDER".equals(intent)) reminder(u, r, ref);
        else if ("SET_TIMER".equals(intent)) {
            Utt.Span<Integer> d = u.findDuration();
            if (d != null) {
                r.set("duration", String.valueOf(d.value));
                u.mark(d);
            }
        } else if ("GET_TIME_DATE".equals(intent)) timeDate(u, r, ref);
        else if ("TOGGLE_WIFI".equals(intent) || "TOGGLE_BLUETOOTH".equals(intent) || "FLASHLIGHT".equals(intent)) toggle(u, r);
        else if ("SET_VOLUME".equals(intent)) volume(u, r);
        else if ("WEATHER_QUERY".equals(intent)) weather(u, r, ref);
        else if ("WEB_SEARCH".equals(intent)) webSearch(u, r);
        return r;
    }

    // =================================================================== עזרים

    private static boolean eq(String a, String b) {
        return a != null && a.equals(b);
    }

    private static String trimStartDash(String s) {
        int i = 0;
        while (i < s.length() && s.charAt(i) == '-') i++;
        return s.substring(i);
    }

    private static String removePrefix(String s, String p) {
        return s.startsWith(p) ? s.substring(p.length()) : s;
    }

    private static boolean allDigitsOrDash(String s) {
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!Character.isDigit(c) && c != '-') return false;
        }
        return true;
    }

    static Set<String> union(Set<String> a, Set<String> b) {
        Set<String> s = new HashSet<String>(a);
        s.addAll(b);
        return s;
    }

    /** ביטויים מפוצלים למילים; sort = מהארוך לקצר (יציב, כמו sortedByDescending). */
    static List<List<String>> phrases(boolean sort, String... ps) {
        List<List<String>> out = new ArrayList<List<String>>();
        for (String p : ps) out.add(Arrays.asList(p.split(" ", -1)));
        if (sort) {
            Collections.sort(out, new Comparator<List<String>>() {
                @Override
                public int compare(List<String> a, List<String> b) {
                    return b.size() - a.size();
                }
            });
        }
        return out;
    }

    private static final class Hit {
        final int i;
        final String p;

        Hit(int i, String p) {
            this.i = i;
            this.p = p;
        }
    }

    private void putTime(SlotResult r, Utt.Span<Utt.TimeVal> t) {
        r.set("time", t.value.format());
        if (!t.value.known) r.meta.put("time_ambiguous", "true");
        else r.meta.remove("time_ambiguous");
    }

    /** הטקסט של המילים [a, b) בלי prefix במילה הראשונה; ל/ב/כ בולעות ה', אז "ה"+הגזע היא חלופה. */
    private void putName(Utt u, SlotResult r, String slot, int a, int b, String prefix) {
        if (b <= a) return;
        String first = trimStartDash(removePrefix(u.w.get(a), prefix));
        String rest = b > a + 1 ? " " + u.text(a + 1, b) : "";
        String v = first + rest;
        r.set(slot, v);
        if (prefix.length() > 0 && "לבכ".indexOf(prefix.charAt(prefix.length() - 1)) >= 0 && !first.startsWith("ה")) r.alt(slot, "ה" + v);
        if (prefix.length() == 0 && first.startsWith("ה") && first.length() > 3) r.alt(slot, v.substring(1));
        u.mark(a, b);
    }

    private static boolean isNameStem(String stem) {
        return stem.length() >= 2 && !NOT_NAME_STEMS.contains(stem) && !HebrewNumbers.isNumberWord(stem) && !allDigitsOrDash(stem);
    }

    private int nameEnd(Utt u, int start) {
        return nameEnd(u, start, 5, false, false, false);
    }

    /** סוף שם שמתחיל ב-start. */
    private int nameEnd(Utt u, int start, int max, boolean stopAtLamed, boolean stopAtMem, boolean allowNumbers) {
        int e = start;
        while (e < u.n && e - start < max && u.free(e)) {
            String w = u.w.get(e);
            if (e > start) {
                if (BOUNDARY.contains(w) || isClauseStart(w) || CONSTRUCT_HEADS.contains(w) || DEF_HEADS.contains(w)) break;
                HebrewNumbers.Num num = u.nums[e];
                if (num != null && !(allowNumbers && !num.fromWords && num.digits.length() <= 3) && !NAME_LETTERS.contains(w)) break;
                if (stopAtLamed && w.length() >= 3 && w.charAt(0) == 'ל' && !LAMED_NAME_WORDS.contains(w)) break;
                if (stopAtMem && w.length() >= 3 && w.charAt(0) == 'מ' && !MEM_NAME_WORDS.contains(w)) break;
            }
            e++;
            Character p = u.punct(e - 1);
            if (p != null && p != '\'' && p != '"' && p != '-') break;
        }
        return e;
    }

    private static boolean isClauseStart(String w) {
        return CLAUSE_STARTS.contains(w) || w.length() >= 5 && w.startsWith("שת") && !SHIN_WORDS.contains(w)
                || w.length() >= 4 && w.startsWith("ות");
    }

    private static final Set<String> CENTRAL = set("המרכזית", "מרכזית");

    /** אות השימוש (מתוך prefixes) של מילה i אם השאר פותח שם: לבית וגן -> ל; אבל בית (מילת שם), לוקחים (פועל) -> null. */
    private String namePrefixAt(Utt u, int i, List<String> prefixes) {
        if (!u.free(i)) return null;
        String w = u.w.get(i);
        for (String p : prefixes) {
            if (w.length() < p.length() + 2 || !w.startsWith(p)) continue;
            String stem = trimStartDash(w.substring(p.length()));
            if (stem.equals("תחנת") && eq(u.word(i + 1), "הרכבת")) return p;
            if ((stem.equals("התחנה") || stem.equals("תחנה")) && CENTRAL.contains(u.word(i + 1))) return p;
        }
        if (NOT_NAME_TOKENS.contains(w) || ROOT_WORDS.contains(w)) return null;
        if (w.equals("מהר") && (u.word(i + 1) == null || !u.free(i + 1) || BOUNDARY.contains(u.word(i + 1)) || eq(u.word(i - 1), "הכי"))) return null;
        for (String p : prefixes) {
            if (w.length() < p.length() + 2 || !w.startsWith(p)) continue;
            String stem = trimStartDash(w.substring(p.length()));
            if (u.isProtected(i)) return p;
            if (u.nums[i] != null) continue;
            if (isNameStem(stem)) return p;
        }
        return null;
    }

    /** האם מילה k (בלי אות שימוש) יכולה לפתוח שם. */
    private boolean nameStartsAt(Utt u, int k) {
        String w = u.word(k);
        if (w == null) return false;
        if (!u.free(k)) return false;
        if (u.isProtected(k)) return true;
        if (w.equals("תחנת") && eq(u.word(k + 1), "הרכבת")) return true;
        if (w.equals("התחנה") && CENTRAL.contains(u.word(k + 1))) return true;
        return isNameStem(w) && !NOT_NAME_TOKENS.contains(w) && !BOUNDARY.contains(w) && !isClauseStart(w);
    }

    private Hit prefixed(Utt u, List<String> prefixes) {
        return prefixed(u, prefixes, 0, u.n);
    }

    private Hit prefixed(Utt u, List<String> prefixes, int from) {
        return prefixed(u, prefixes, from, u.n);
    }

    /** המילה הפנויה הראשונה ב-[from, until), לפי סדר המשפט, שיש לה אחת מאותיות השימוש ופותחת שם. */
    private Hit prefixed(Utt u, List<String> prefixes, int from, int until) {
        for (int i = from; i < Math.min(until, u.n); i++) {
            String p = namePrefixAt(u, i, prefixes);
            if (p != null) return new Hit(i, p);
        }
        return null;
    }

    private int[] phraseAt(Utt u, List<List<String>> phrases) {
        for (int i = 0; i < u.n; i++) {
            for (List<String> p : phrases) {
                if (!u.at(i, p)) continue;
                boolean free = true;
                for (int k = i; k < i + p.size(); k++) if (!u.free(k)) free = false;
                if (free) return new int[]{i, i + p.size()};
            }
        }
        return null;
    }

    private static final List<String> L = Arrays.asList("ל");
    private static final List<String> B = Arrays.asList("ב");
    private static final Set<String> SCREEN_NEXT = set("המפה", "המסך");

    private void display(Utt u, SlotResult r) {
        boolean screen = false;
        for (int i = 0; i < u.n; i++) {
            String w = u.w.get(i);
            if (SCREEN_WORDS.contains(w)) {
                screen = true;
                u.mark(i, i + 1);
            }
            if (w.equals("על") && SCREEN_NEXT.contains(u.word(i + 1))) {
                screen = true;
                u.mark(i, i + 2);
            }
            if (OPEN_VERBS.contains(w)) {
                screen = true;
                u.mark(i, i + 1);
            }
            if (w.equals("קח") && eq(u.word(i + 1), "אותי")) {
                screen = true;
                u.mark(i, i + 2);
            }
            String nx = u.word(i + 1);
            if (NAV_VERBS.contains(w) && nx != null && (SCREEN_WORDS.contains(nx) || nx.equals("אותי"))) {
                screen = true;
                u.mark(i, i + 1);
            }
        }
        if (screen) r.set("display", "screen");
    }

    private void realtime(Utt u, SlotResult r) {
        boolean rt = u.containsPhrase("כבר עבר") >= 0 || u.containsPhrase("עבר כבר") >= 0 || u.containsPhrase("בזמן אמת") >= 0
                || u.containsPhrase("כבר יצא") >= 0 || u.containsPhrase("יצא כבר") >= 0 || u.has(REALTIME_WORDS);
        if (rt) r.set("realtime", "true");
    }

    private static final Set<String> P_LINE_HEAD = set("", "ה");
    private static final Set<String> P_LINE_DEF = set("ה", "וה", "שה", "מה");
    private static final Set<String> P_LINE_BARE = set("", "ו", "ש", "כש");
    private static final Set<String> NUMBER_WORDS = set("מספר", "מס'", "מס");

    /** {קו, סוף} במילה i: ספרות (71, 5א), מילים (שבעים ואחת) ואות שנאמרה בנפרד (חמש א). */
    private String[] lineAt(Utt u, int i, Set<String> prefixes) {
        if (!u.free(i)) return null;
        HebrewNumbers.Num x = u.nums[i];
        if (x == null) return null;
        if (!prefixes.contains(x.prefix)) return null;
        if (x.value <= 0 || x.value > 999 || !x.fromWords && x.digits.length() > 3) return null;
        if (NOT_AFTER_LINE.contains(u.word(x.end))) return null;
        String v = x.value + x.suffix;
        int end = x.end;
        if (x.suffix.length() == 0) {
            String nx = u.word(end);
            if (eq(nx, "א") || eq(nx, "א'") || eq(nx, "אלף")) {
                v += "א";
                end++;
            } else if (eq(nx, "ב'") || eq(nx, "בית")) {
                if (eq(nx, "ב'") || x.fromWords) {
                    v += "ב";
                    end++;
                }
            }
        }
        return new String[]{v, String.valueOf(end)};
    }

    private int putLine(Utt u, SlotResult r, int start, String[] line) {
        int e = Integer.parseInt(line[1]);
        r.set("line", line[0]);
        u.mark(start, e);
        return e;
    }

    private int findLine(Utt u, SlotResult r) {
        return findLine(u, r, true);
    }

    /** מוצא את הקו; מחזיר את המילה שאחריו, או -1. */
    private int findLine(Utt u, SlotResult r, boolean bare) {
        int[] ctx = phraseAt(u, CONTEXT_LINE);
        if (ctx != null) {
            r.set("line", "@CONTEXT");
            u.mark(ctx[0], ctx[1]);
            return ctx[1];
        }
        for (int i = 0; i < u.n; i++) {
            if (!u.free(i) || !LINE_HEADS.contains(u.w.get(i))) continue;
            int k = i + 1;
            if (NUMBER_WORDS.contains(u.word(k))) k++;
            String[] l = lineAt(u, k, P_LINE_HEAD);
            if (l != null) return putLine(u, r, i, l);
        }
        for (int i = 0; i < u.n; i++) {
            HebrewNumbers.Num x = u.nums[i];
            if (x != null && x.fromWords && x.value <= 2) continue; // השני, האחד: מספרים סודרים, לא קווים
            String[] l = lineAt(u, i, P_LINE_DEF);
            if (l != null) return putLine(u, r, i, l);
        }
        if (bare) {
            for (int i = 0; i < u.n; i++) {
                String[] l = lineAt(u, i, P_LINE_BARE);
                if (l != null) return putLine(u, r, i, l);
            }
        }
        return -1;
    }

    /** הספרות של קוד או טלפון, בספרות או ספרה אחרי ספרה במילים. {ספרות, סוף} או null. */
    private String[] digitRun(Utt u, int k) {
        HebrewNumbers.Num x = u.num(k);
        if (x == null) return null;
        if (!u.free(k)) return null;
        if (!x.fromWords) {
            String digits = x.digits;
            int e = x.end;
            // 050 123 4567
            while (e < u.n && u.free(e) && u.nums[e] != null && !u.nums[e].fromWords && u.nums[e].prefix.length() == 0
                    && u.nums[e].suffix.length() == 0 && digits.length() < 10) {
                digits += u.nums[e].digits;
                e = u.nums[e].end;
            }
            return new String[]{digits, String.valueOf(e)};
        }
        StringBuilder sb = new StringBuilder();
        int e = k;
        while (e < u.n && u.free(e)) {
            HebrewNumbers.Num y = u.nums[e];
            if (y == null) break;
            if (e > k && y.prefix.length() > 0 && !y.prefix.equals("ו")) break;
            if (y.value > 99) break;
            sb.append(y.value);
            e = y.end;
        }
        return sb.length() >= 2 ? new String[]{sb.toString(), String.valueOf(e)} : null;
    }

    private static final Set<String> CODE_FILLERS = set("מספר", "מס'", "מס", "קוד", "תחנה", "שמספרה", "שהקוד", "עם");
    private static final Set<String> CODE_PREFIX = set("", "ב", "ל", "מ", "ה");

    private boolean findStopCode(Utt u, SlotResult r) {
        for (int i = 0; i < u.n; i++) {
            if (!u.free(i) || !CODE_CUES.contains(u.w.get(i))) continue;
            int k = i + 1;
            while (CODE_FILLERS.contains(u.word(k))) k++;
            String[] d = digitRun(u, k);
            if (d == null) continue;
            if (d[0].length() >= 2 && d[0].length() <= 6) {
                r.set("stop_code", d[0]);
                u.mark(i, Integer.parseInt(d[1]));
                return true;
            }
        }
        for (int i = 0; i < u.n; i++) {
            HebrewNumbers.Num x = u.nums[i];
            if (x == null) continue;
            if (u.free(i) && !x.fromWords && x.digits.length() >= 4 && x.digits.length() <= 6 && x.suffix.length() == 0
                    && CODE_PREFIX.contains(x.prefix)) {
                r.set("stop_code", x.digits);
                u.mark(i, x.end);
                return true;
            }
        }
        return false;
    }

    private void findCount(Utt u, SlotResult r) {
        for (int i = 0; i < u.n; i++) {
            HebrewNumbers.Num x = u.nums[i];
            if (x == null) continue;
            if (!u.free(i) || x.value < 1 || x.value > 10 || x.suffix.length() > 0 || x.prefix.length() > 0) continue;
            if (COUNT_NOUNS.contains(u.word(x.end))) {
                r.set("count", String.valueOf(x.value));
                u.mark(i, x.end + 1);
                return;
            }
        }
    }

    // ---------------------------------------------------------------- תחנות

    private static final Set<String> LO_LA = set("לה", "לו");

    private boolean stopByHead(Utt u, SlotResult r) {
        return stopByHead(u, r, false);
    }

    /** תחנת X, התחנה של/בשם/שנקראת X, בתחנה ב-X, התחנה המרכזית. */
    private boolean stopByHead(Utt u, SlotResult r, boolean allowBareHead) {
        for (int i = 0; i < u.n; i++) {
            if (!u.free(i)) continue;
            String w = u.w.get(i);
            if (CONSTRUCT_HEADS.contains(w)) {
                int e = nameEnd(u, i + 1, 5, true, false, false);
                if (e > i + 1 && nameStartsAt(u, i + 1)) {
                    putName(u, r, "stop", i + 1, e, "");
                    u.mark(i, i + 1);
                    return true;
                }
            }
            if (DEF_HEADS.contains(w)) {
                String nx = u.word(i + 1);
                if (nx == null) continue;
                if (CENTRAL.contains(nx)) {
                    r.set("stop", "התחנה המרכזית");
                    r.alt("stop", "תחנה מרכזית");
                    u.mark(i, i + 2);
                    if (eq(u.word(i + 2), "החדשה")) u.mark(i + 2, i + 3);
                    return true;
                }
                int k = i + 1;
                if (NAMING_WORDS.contains(nx)) {
                    k++;
                    if (LO_LA.contains(u.word(k))) k++;
                    if (eq(u.word(k), "של")) k++;
                    int e = nameEnd(u, k, 5, true, false, false);
                    if (e > k && u.free(k)) {
                        putName(u, r, "stop", k, e, "");
                        u.mark(i, k);
                        return true;
                    }
                    continue;
                }
                if (nx.equals("ליד") || nx.equals("על") && eq(u.word(i + 2), "יד")) {
                    k = nx.equals("ליד") ? i + 2 : i + 3;
                    int e = nameEnd(u, k, 5, true, false, false);
                    if (e > k && u.free(k) && isNameStem(u.w.get(k))) {
                        putName(u, r, "stop", k, e, "");
                        u.mark(i, k);
                        return true;
                    }
                    continue;
                }
                if (namePrefixAt(u, i + 1, B) != null) {
                    int e = nameEnd(u, i + 1, 5, true, false, false);
                    putName(u, r, "stop", i + 1, e, "ב");
                    u.mark(i, i + 1);
                    return true;
                }
                if (allowBareHead && u.free(i + 1) && isNameStem(nx) && !NOT_NAME_TOKENS.contains(nx) && !BOUNDARY.contains(nx)
                        && !isClauseStart(nx)) {
                    int e = nameEnd(u, i + 1, 5, true, false, false);
                    putName(u, r, "stop", i + 1, e, "");
                    u.mark(i, i + 1);
                    return true;
                }
            }
        }
        return false;
    }

    private boolean stopRef(Utt u, SlotResult r) {
        int[] p = phraseAt(u, CONTEXT_STOP);
        if (p != null) {
            r.set("stop", "@CONTEXT");
            u.mark(p[0], p[1]);
            return true;
        }
        p = phraseAt(u, HERE_STOP);
        if (p != null) {
            r.set("stop", "@HERE");
            u.mark(p[0], p[1]);
            return true;
        }
        for (int i = 0; i < u.n; i++) {
            if (u.free(i) && BARE_STOP.contains(u.w.get(i))) {
                String nx = u.word(i + 1);
                if (nx == null || !u.free(i + 1) || BOUNDARY.contains(nx) || u.punct(i) != null || isClauseStart(nx)) {
                    r.set("stop", "@HERE");
                    u.mark(i, i + 1);
                    return true;
                }
            }
        }
        return false;
    }

    private static final List<String> MBL = Arrays.asList("מ", "ב", "ל");

    /** "מ X", "ב X", "ל X" (הראשון לפי סדר המשפט) אחרי שהשאר נלקח. */
    private boolean stopByPrefix(Utt u, SlotResult r, List<String> order) {
        Hit h = prefixed(u, order);
        if (h == null) return false;
        int e = nameEnd(u, h.i, 5, h.p.equals("מ"), false, false);
        putName(u, r, "stop", h.i, e, h.p);
        if (h.p.equals("מ") && !r.has("direction")) {
            // "מסילבר לגילה": השאר הוא הכיוון
            Hit d = prefixed(u, L, e, e + 1);
            if (d != null) putName(u, r, "direction", d.i, nameEnd(u, d.i), "ל");
        }
        return true;
    }

    /** "עוד כמה דקות 480 להדסה עין כרם": יעד מיד אחרי הקו, בלי פועל הגעה. */
    private void directionAfterLine(Utt u, SlotResult r, int lineEnd) {
        if (r.has("direction") || lineEnd < 0 || u.any(ARRIVE_VERBS)) return;
        Hit h = prefixed(u, L, lineEnd, lineEnd + 1);
        if (h != null) putName(u, r, "direction", h.i, nameEnd(u, h.i), h.p);
    }

    private void findDirection(Utt u, SlotResult r) {
        for (int i = 0; i < u.n; i++) {
            if (!u.free(i)) continue;
            String w = u.w.get(i);
            if (DIRECTION_HEADS.contains(w)) {
                int k = i + 1;
                if (eq(u.word(k), "של")) k++;
                int e = nameEnd(u, k);
                if (e > k && u.free(k)) {
                    putName(u, r, "direction", k, e, "");
                    u.mark(i, k);
                    return;
                }
            }
            if (DIRECTION_VERBS.contains(w)) {
                Hit d = prefixed(u, L, i + 1, i + 2);
                if (d == null) continue;
                putName(u, r, "direction", d.i, nameEnd(u, d.i), "ל");
                u.mark(i, i + 1);
                return;
            }
        }
    }

    // =================================================================== כוונות התחבורה

    private void departures(Utt u, SlotResult r, Day ref) {
        display(u, r);
        realtime(u, r);
        findStopCode(u, r);
        Utt.Span<String> d = u.findDate(ref);
        if (d != null) {
            r.set("date", d.value);
            u.mark(d);
        }
        findCount(u, r);
        Utt.Span<Utt.TimeVal> t = u.findTime(false, false);
        if (t != null) {
            putTime(r, t);
            u.mark(t);
        }
        findDirection(u, r);
        directionAfterLine(u, r, findLine(u, r));
        if (!stopByHead(u, r) && !stopRef(u, r)) stopByPrefix(u, r, MBL);
    }

    private static final Set<String> VIA_FILLERS = set("גם", "בכלל", "גם כן", "בסוף");
    private static final Set<String> VIA_HEADS = set("דרך", "ליד", "עד", "אל");
    private static final List<String> LB = Arrays.asList("ל", "ב");

    private void lineInfo(Utt u, SlotResult r) {
        display(u, r);
        findDirection(u, r);
        findLine(u, r);
        for (int i = 0; i < u.n; i++) {
            if (!VIA_VERBS.contains(u.w.get(i))) continue;
            int k = i + 1;
            while (k < u.n && VIA_FILLERS.contains(u.w.get(k))) k++;
            String nx = u.word(k);
            if (nx == null) continue;
            if (VIA_HEADS.contains(nx)) {
                int e = nameEnd(u, k + 1);
                if (e > k + 1) {
                    putName(u, r, "via", k + 1, e, "");
                    return;
                }
            } else {
                Hit p = prefixed(u, LB, k, k + 1);
                if (p != null) {
                    putName(u, r, "via", p.i, nameEnd(u, p.i), p.p);
                    return;
                }
            }
        }
    }

    private boolean anyPhrase(Utt u, List<String> phrases) {
        for (String p : phrases) if (u.containsPhrase(p) >= 0) return true;
        return false;
    }

    private boolean anyFree(Utt u, Set<String> words) {
        for (int i = 0; i < u.n; i++) if (u.free(i) && words.contains(u.w.get(i))) return true;
        return false;
    }

    private static final List<String> MB = Arrays.asList("מ", "ב");

    private void schedule(Utt u, SlotResult r, Day ref) {
        display(u, r);
        Utt.Span<String> d = u.findDate(ref);
        if (d != null) {
            r.set("date", d.value);
            u.mark(d);
        }
        String which;
        if (anyPhrase(u, FIRST_PHRASES) || anyFree(u, FIRST_WORDS)) which = "first";
        else if (anyPhrase(u, LAST_PHRASES) || anyFree(u, LAST_WORDS)) which = "last";
        else if (anyPhrase(u, ALL_PHRASES) || u.any(ALL_WORDS)) which = "all";
        else which = null;
        if (which != null) r.set("which", which);
        for (int i = 0; i < u.n; i++) {
            String w = u.w.get(i);
            if (FIRST_WORDS.contains(w) || LAST_WORDS.contains(w) || ALL_WORDS.contains(w)) u.mark(i, i + 1);
        }
        List<String> all = new ArrayList<String>(FIRST_PHRASES);
        all.addAll(LAST_PHRASES);
        all.addAll(ALL_PHRASES);
        for (String ph : all) {
            int a = u.containsPhrase(ph);
            if (a >= 0) u.mark(a, a + ph.split(" ", -1).length);
        }
        findStopCode(u, r);
        findDirection(u, r);
        directionAfterLine(u, r, findLine(u, r));
        if (!stopByHead(u, r) && !stopRef(u, r)) stopByPrefix(u, r, MB);
        // "האוטובוס האחרון הלילה לגילה": בשאלת לוח זמנים ל-X הוא הכיוון
        if (!r.has("direction")) {
            Hit h = prefixed(u, L);
            if (h != null) putName(u, r, "direction", h.i, nameEnd(u, h.i), h.p);
        }
    }

    private static final List<String> LBM = Arrays.asList("ל", "ב", "מ");
    private static final List<String> BLM = Arrays.asList("ב", "ל", "מ");

    private void dial(Utt u, SlotResult r) {
        for (int i = 0; i < u.n; i++) if (DIAL_NOISE.contains(u.w.get(i))) u.mark(i, i + 1);
        findStopCode(u, r);
        findLine(u, r);
        if (!stopByHead(u, r) && !stopRef(u, r)) stopByPrefix(u, r, LBM);
    }

    private void searchStop(Utt u, SlotResult r) {
        display(u, r);
        if (findStopCode(u, r)) return;
        if (stopByHead(u, r, true)) return;
        if (stopRef(u, r)) return;
        // "איפה נמצא X", "תמצא לי את X", "מה הקוד של X"
        for (int i = 0; i < u.n; i++) {
            if (!SEARCH_VERBS.contains(u.w.get(i))) continue;
            int k = i + 1;
            while (k < u.n && SEARCH_FILLERS.contains(u.w.get(k))) k++;
            if (k < u.n && u.free(k)) {
                int e = nameEnd(u, k);
                if (e > k && isNameStem(u.w.get(k))) {
                    putName(u, r, "stop", k, e, "");
                    return;
                }
            }
        }
        stopByPrefix(u, r, BLM);
    }

    private static final Set<String> TO_BE = set("להיות", "אהיה", "שאהיה", "נהיה");
    private static final Set<String> TO_WORDS = set("אל", "עד");

    private void route(Utt u, SlotResult r, Day ref) {
        display(u, r);
        Utt.Span<String> d = u.findDate(ref);
        if (d != null) {
            r.set("date", d.value);
            u.mark(d);
        }
        Utt.Span<Utt.TimeVal> t = u.findTime(false, false);
        if (t != null) {
            putTime(r, t);
            u.mark(t);
            boolean arriveVerb = u.any(ARRIVE_BY_VERBS);
            boolean departVerb = u.any(DEPART_VERBS);
            if (t.cue.equals("by") || arriveVerb && !departVerb) r.set("arrive_by", "true");
        }
        int[] p = phraseAt(u, HERE_FROM);
        if (p != null) {
            r.set("from", "@HERE");
            u.mark(p[0], p[1]);
        }
        p = phraseAt(u, HOME_FROM);
        if (p != null) {
            r.set("from", "@HOME");
            u.mark(p[0], p[1]);
        }
        p = phraseAt(u, WORK_FROM);
        if (p != null) {
            r.set("from", "@WORK");
            u.mark(p[0], p[1]);
        }
        p = phraseAt(u, HOME_TO);
        if (p != null) {
            r.set("to", "@HOME");
            u.mark(p[0], p[1]);
        }
        p = phraseAt(u, WORK_TO);
        if (p != null) {
            r.set("to", "@WORK");
            u.mark(p[0], p[1]);
        }
        for (int i = 0; i < u.n; i++) {
            if (u.free(i) && u.w.get(i).equals("לבית") && (u.word(i + 1) == null || BOUNDARY.contains(u.word(i + 1)) || !u.free(i + 1))) {
                if (!r.has("to")) {
                    r.set("to", "@HOME");
                    u.mark(i, i + 1);
                }
            }
        }
        for (int i = 0; i < u.n; i++) if (u.free(i) && ROUTE_NOISE.contains(u.w.get(i))) u.mark(i, i + 1);
        // "להיות ב X": היעד
        if (!r.has("to")) {
            for (int i = 0; i < u.n; i++) {
                if (TO_BE.contains(u.w.get(i))) {
                    Hit h = prefixed(u, B, i + 1, i + 2);
                    if (h != null) putName(u, r, "to", h.i, nameEnd(u, h.i, 5, false, true, true), h.p);
                    if (r.has("to")) break;
                }
            }
        }
        // "מ X ל Y" ו-"ל Y מ X", לפי סדר המשפט
        int i = 0;
        while (i < u.n && (!r.has("from") || !r.has("to"))) {
            List<String> want = new ArrayList<String>(2);
            if (!r.has("from")) want.add("מ");
            if (!r.has("to")) want.add("ל");
            String pre = namePrefixAt(u, i, want);
            if (pre == null) {
                i++;
                continue;
            }
            if (pre.equals("מ")) {
                int e = nameEnd(u, i, 5, true, false, true);
                putName(u, r, "from", i, e, pre);
                i = e;
            } else {
                int e = nameEnd(u, i, 5, false, true, true);
                putName(u, r, "to", i, e, pre);
                i = e;
            }
        }
        if (!r.has("to")) {
            for (int k = 0; k < u.n; k++) {
                if (u.free(k) && TO_WORDS.contains(u.w.get(k)) && nameStartsAt(u, k + 1)) {
                    putName(u, r, "to", k + 1, nameEnd(u, k + 1, 5, false, true, true), "");
                    u.mark(k, k + 1);
                    break;
                }
            }
        }
    }

    private static final Set<String> CLOSE_WORDS = set("קרוב", "קרובות", "קרובה", "קרובים", "הקרוב", "הקרובה", "הקרובות", "הקרובים", "סמוך", "צמוד");
    private static final Set<String> STOP_WORDS = set("תחנות", "התחנות", "תחנה");

    private void nearby(Utt u, SlotResult r) {
        display(u, r);
        int[] p = phraseAt(u, NEAR_HOME);
        if (p != null) {
            r.set("place", "@HOME");
            u.mark(p[0], p[1]);
            return;
        }
        p = phraseAt(u, NEAR_WORK);
        if (p != null) {
            r.set("place", "@WORK");
            u.mark(p[0], p[1]);
            return;
        }
        for (int i = 0; i < u.n; i++) {
            if (!u.free(i)) continue;
            String w = u.w.get(i);
            int k = -1;
            if (NEAR_HEADS.contains(w)) {
                k = i + 1;
            } else if (w.equals("על") && eq(u.word(i + 1), "יד")) {
                k = i + 2;
            } else if (CLOSE_WORDS.contains(w) && namePrefixAt(u, i + 1, L) != null) {
                int e = nameEnd(u, i + 1, 5, false, false, true);
                putName(u, r, "place", i + 1, e, "ל");
                u.mark(i, i + 1);
                return;
            }
            if (k < 0) continue;
            if (eq(u.word(k), "של")) k++;
            String nx = u.word(k);
            if (nx == null || HERE_WORDS.contains(nx) || !nameStartsAt(u, k)) continue;
            putName(u, r, "place", k, nameEnd(u, k, 5, false, false, true), "");
            u.mark(i, k);
            return;
        }
        p = phraseAt(u, HERE_NEAR);
        if (p != null) {
            r.set("place", "@HERE");
            u.mark(p[0], p[1]);
            return;
        }
        if (anyFree(u, HERE_WORDS)) {
            r.set("place", "@HERE");
            return;
        }
        // "אילו תחנות יש ברמות"
        int ti = -1;
        for (int i = 0; i < u.n; i++) {
            if (STOP_WORDS.contains(u.w.get(i))) {
                ti = i;
                break;
            }
        }
        if (ti >= 0) {
            Hit h = prefixed(u, B, ti + 1);
            if (h != null) putName(u, r, "place", h.i, nameEnd(u, h.i, 5, false, false, true), h.p);
        }
    }

    // =================================================================== כוונות המכשיר

    private void alarm(Utt u, SlotResult r, Day ref) {
        Utt.Span<Integer> rel = u.findRelative();
        if (rel != null) {
            r.set("in", String.valueOf(rel.value));
            u.mark(rel);
        }
        Utt.Span<String> d = u.findDate(ref);
        if (d != null) {
            r.set("date", d.value);
            u.mark(d);
        }
        if (!r.has("in")) {
            Utt.Span<Utt.TimeVal> t = u.findTime(true);
            if (t != null) {
                putTime(r, t);
                u.mark(t);
            }
        }
    }

    private static final Set<String> AFTER_CUE = set("לי", "לנו", "בבקשה", "ש", "על", "חדשה");

    private static String joinFrom(List<String> words, int from) {
        return TextNorm.join(words.subList(from, words.size()), " ");
    }

    private void reminder(Utt u, SlotResult r, Day ref) {
        Utt.Span<Integer> rel = u.findRelative();
        if (rel != null) {
            r.set("in", String.valueOf(rel.value));
            u.mark(rel);
        }
        Utt.Span<String> d = u.findDate(ref, false);
        if (d != null) {
            r.set("date", d.value);
            u.mark(d);
        }
        if (!r.has("in")) {
            Utt.Span<Utt.TimeVal> t = u.findTime(false, false);
            if (t != null) {
                putTime(r, t);
                u.mark(t);
            }
        }
        // התזכורת מתחילה אחרי מילת הרמז האחרונה ("תזכיר לי", "שלא אשכח", "תזכורת"), ואם אין - אחרי מילות הפתיחה
        int cue = -1;
        for (int k = 0; k < Math.min(u.n, 8); k++) {
            String w = u.w.get(k);
            if (REMINDER_CUES.contains(w) || w.startsWith("ש") && REMINDER_CUES.contains(w.substring(1))) cue = k;
        }
        int i = cue >= 0 ? cue + 1 : 0;
        if (cue >= 0) while (i < u.n && (u.used[i] || AFTER_CUE.contains(u.w.get(i)))) i++;
        if (cue >= 0 && i < u.n && u.w.get(i).equals("על")) i++;
        if (cue < 0) while (i < u.n && (u.used[i] || REMINDER_LEAD.contains(u.w.get(i)))) i++;
        List<String> words = new ArrayList<String>();
        for (int k = i; k < u.n; k++) {
            if (u.free(k) && !(k == u.n - 1 && TRAILING_POLITE.contains(u.w.get(k)))) words.add(u.w.get(k));
        }
        if (words.isEmpty()) return;
        String task = TextNorm.join(words, " ");
        String first = words.get(0);
        if (first.equals("על") || first.equals("את")) {
            r.set("task", joinFrom(words, 1));
            r.alt("task", task);
            return;
        }
        if (first.length() >= 3 && first.charAt(0) == 'ש' && !SHIN_WORDS.contains(first)) {
            List<String> stripped = new ArrayList<String>(words);
            stripped.set(0, first.substring(1));
            r.set("task", TextNorm.join(stripped, " "));
            r.alt("task", task);
            return;
        }
        r.set("task", task);
    }

    private static final Set<String> HEB_WORDS = set("עברי", "העברי", "עברית", "בעברית");
    private static final Set<String> DATE_NOUNS = set("תאריך", "התאריך", "בתאריך", "תאריכים");
    private static final Set<String> HOUR_WORDS = set("השעה", "שעה", "שעון", "השעון", "שעות");

    private void timeDate(Utt u, SlotResult r, Day ref) {
        String what;
        if (u.any(HEB_WORDS)) what = "hebrew_date";
        else if (u.any(DATE_NOUNS)) what = "date";
        else if (u.containsPhrase("איזה יום") >= 0 || u.containsPhrase("איזו יום") >= 0 || u.containsPhrase("יום בשבוע") >= 0
                || u.containsPhrase("היום בשבוע") >= 0) what = "weekday";
        else if (u.any(HOUR_WORDS)) what = "time";
        else what = null;
        if (what != null) r.set("what", what);
        Utt.Span<String> d = u.findDate(ref);
        if (d != null && !(d.value.equals("today") && u.w.get(d.start).equals("היום") && "weekday".equals(what)
                && u.containsPhrase("איזה יום היום") >= 0)) r.set("date", d.value);
    }

    private static final List<String> LIGHT_PHRASES = Arrays.asList("תעשה אור", "תעשי אור", "תן אור", "תני אור", "תנו אור", "צריך אור", "צריכה אור");

    private void toggle(Utt u, SlotResult r) {
        for (String w : u.w) {
            if (ON_WORDS.contains(w)) {
                r.set("state", "on");
                return;
            }
            if (OFF_WORDS.contains(w)) {
                r.set("state", "off");
                return;
            }
        }
        if (anyPhrase(u, LIGHT_PHRASES)) r.set("state", "on");
    }

    private static final Set<String> PERCENT = set("אחוז", "אחוזים", "%");
    private static final Set<String> LEVEL_WORDS = set("לרמה", "לעוצמה", "רמה", "עוצמה", "לשלב");
    private static final List<String> DOWN_PHRASES = Arrays.asList("יותר חלש", "חלש יותר", "יותר בשקט", "יותר נמוך", "נמוך יותר", "פחות חזק", "פחות רועש");
    private static final List<String> UP_PHRASES = Arrays.asList("יותר חזק", "חזק יותר", "יותר רועש", "יותר גבוה", "גבוה יותר");

    private void volume(Utt u, SlotResult r) {
        for (int i = 0; i < u.n; i++) {
            HebrewNumbers.Num x = u.nums[i];
            if (x == null) continue;
            if (x.value < 0 || x.value > 100 || x.suffix.length() > 0) continue;
            String nx = u.word(x.end);
            if (PERCENT.contains(nx) || u.w.get(i).endsWith("%")) {
                r.set("level", String.valueOf(x.value));
                u.mark(i, x.end + 1);
                break;
            }
            if (LEVEL_WORDS.contains(u.word(i - 1)) || x.prefix.equals("ל") && nx == null && x.value <= 15) {
                r.set("level", String.valueOf(x.value));
                u.mark(i, x.end);
                break;
            }
        }
        if (!r.has("level") && (u.containsPhrase("לחצי") >= 0 || u.has("לחצי"))) r.set("level", "50");
        boolean downPhrase = anyPhrase(u, DOWN_PHRASES);
        boolean upPhrase = anyPhrase(u, UP_PHRASES);
        String dir;
        if (r.has("level")) dir = "set";
        else if (u.any(MUTE_WORDS) || u.containsPhrase("בלי קול") >= 0 || u.containsPhrase("מצב שקט") >= 0) dir = "mute";
        else if (u.any(VIBRATE_WORDS)) dir = "vibrate";
        else if (u.any(MAX_WORDS) || u.containsPhrase("הכי חזק") >= 0 || u.containsPhrase("עד הסוף") >= 0) dir = "max";
        else if (downPhrase) dir = "down";
        else if (upPhrase) dir = "up";
        else if (u.any(DOWN_WORDS)) dir = "down";
        else if (u.any(UP_WORDS)) dir = "up";
        else dir = null;
        if (dir != null) r.set("vol_dir", dir);
        for (int s = 0; s < STREAM_NAMES.length; s++) {
            Set<String> words = STREAM_WORDS.get(s);
            boolean hit = u.any(words);
            if (!hit) for (String x : words) if (x.contains(" ") && u.containsPhrase(x) >= 0) hit = true;
            if (hit) {
                r.set("stream", STREAM_NAMES[s]);
                break;
            }
        }
    }

    private static final List<List<String>> NOW_PHRASES = Arrays.asList(
            Arrays.asList("עכשיו"), Arrays.asList("כרגע"), Arrays.asList("בחוץ", "עכשיו"));
    private static final Set<String> TONIGHT = set("הלילה", "הערב");

    private void weather(Utt u, SlotResult r, Day ref) {
        int[] now = phraseAt(u, NOW_PHRASES);
        Utt.Span<String> d = u.findDate(ref);
        if (d != null) {
            u.mark(d);
            String when;
            if (d.value.equals("today")) {
                when = TONIGHT.contains(u.w.get(d.start)) ? "tonight" : "today";
            } else if (d.value.equals("day_after")) {
                when = ref.plusDays(2).weekdayCode();
            } else if (d.value.length() == 10) {
                Day day = Day.parse(d.value);
                when = day != null ? day.weekdayCode() : d.value;
            } else {
                when = d.value;
            }
            r.set("when", when);
        } else if (u.has("בלילה", "בערב")) {
            r.set("when", "tonight");
        } else if (now != null) {
            r.set("when", "now");
        }
        if (now != null) u.mark(now[0], now[1]);
        for (int i = 0; i < u.n; i++) if (WEATHER_NOISE.contains(u.w.get(i))) u.mark(i, i + 1);
        Hit p = prefixed(u, LB);
        if (p == null) return;
        putName(u, r, "place", p.i, nameEnd(u, p.i), p.p);
    }

    private void webSearch(Utt u, SlotResult r) {
        int i = 0;
        boolean cue = false;
        while (i < u.n && (SEARCH_LEAD.contains(u.w.get(i)) || i > 0 && SEARCH_LEAD_LATE.contains(u.w.get(i)) && cue)) {
            if (SEARCH_CUE_VERBS.contains(u.w.get(i))) cue = true;
            i++;
        }
        if (!cue) i = 0;
        List<String> words = new ArrayList<String>(u.w.subList(i, u.n));
        while (!words.isEmpty() && (TRAILING_POLITE.contains(words.get(words.size() - 1)) || SEARCH_TRAIL.contains(words.get(words.size() - 1)))) {
            words.remove(words.size() - 1);
        }
        if (words.isEmpty()) return;
        r.set("query", TextNorm.join(words, " "));
    }

    private static final Set<String> APP_PREFIXES = set("ל", "ב", "ה", "את", "ול", "וה");
    private static final Set<String> ENTER_VERBS = set("תיכנס", "להיכנס", "תכנס", "תיכנסי", "תעבור");

    private void openApp(Utt u, SlotResult r) {
        int bestStart = -1, bestEnd = -1;
        String bestId = null;
        for (int i = 0; i < u.n; i++) {
            for (String[] alias : APP_ALIASES) {
                String[] parts = alias[0].split(" ", -1);
                if (i + parts.length > u.n) continue;
                boolean ok = true;
                for (int k = 0; k < parts.length; k++) {
                    String w = u.w.get(i + k);
                    String a0 = parts[0];
                    boolean m;
                    if (k == 0) {
                        m = w.equals(a0) || w.length() > a0.length() && w.endsWith(a0)
                                && APP_PREFIXES.contains(w.substring(0, w.length() - a0.length()))
                                || a0.startsWith("ה") && a0.length() > 3 && (w.equals("ל" + a0.substring(1)) || w.equals("ב" + a0.substring(1)));
                    } else {
                        m = w.equals(parts[k]);
                    }
                    if (!m) {
                        ok = false;
                        break;
                    }
                }
                if (ok && (bestId == null || parts.length > bestEnd - bestStart)) {
                    bestStart = i;
                    bestEnd = i + parts.length;
                    bestId = alias[1];
                }
            }
        }
        if (bestId != null) {
            r.set("app", bestId);
            return;
        }
        for (int i = 0; i < u.n; i++) {
            if (!APP_VERBS.contains(u.w.get(i))) continue;
            int k = i + 1;
            while (k < u.n && APP_FILLERS.contains(u.w.get(k))) k++;
            if (k >= u.n) return;
            int e = nameEnd(u, k, 3, false, false, false);
            String w = u.w.get(k);
            String pre = ENTER_VERBS.contains(u.w.get(i)) && w.startsWith("ל") && w.length() > 3 ? "ל" : "";
            putName(u, r, "app", k, Math.max(e, k + 1), pre);
            r.alts.remove("app");
            return;
        }
    }

    // ---------------------------------------------------------------- שיחות והודעות

    private static final Pattern PHONE_RE = Pattern.compile("^(ל|למספר|ב|מ)?-?(0\\d{1,2})-?(\\d{3})-?(\\d{4})$");
    private static final Set<String> NUMBER_CUES = set("למספר", "מספר", "המספר", "במספר");
    private static final Set<String> NUMBER_CUES3 = set("למספר", "מספר", "המספר");

    private boolean findPhone(Utt u, SlotResult r) {
        for (int i = 0; i < u.n; i++) {
            if (!u.free(i)) continue;
            Matcher m = PHONE_RE.matcher(u.w.get(i));
            if (m.matches()) {
                r.set("phone", m.group(2) + m.group(3) + m.group(4));
                u.mark(i, i + 1);
                if (NUMBER_CUES.contains(u.word(i - 1))) u.mark(i - 1, i);
                return true;
            }
            String[] d = digitRun(u, i);
            if (d == null) continue;
            String digits = d[0];
            if (digits.length() >= 9 && digits.length() <= 10 && digits.startsWith("0")
                    || digits.length() >= 3 && digits.length() <= 5 && NUMBER_CUES3.contains(u.word(i - 1))) {
                r.set("phone", digits);
                u.mark(i, Integer.parseInt(d[1]));
                if (NUMBER_CUES.contains(u.word(i - 1))) u.mark(i - 1, i);
                return true;
            }
        }
        return false;
    }

    private static int firstIn(Utt u, Set<String> words) {
        for (int i = 0; i < u.n; i++) if (words.contains(u.w.get(i))) return i;
        return -1;
    }

    /** איש הקשר: מילת ל/אל הראשונה אחרי הפועל (או את אחרי תעדכן / תשאל); תואר שומר על המילים שאחריו. */
    private int findContact(Utt u, SlotResult r, Set<String> verbs, int until) {
        int[] ctx = phraseAt(u, CONTACT_CONTEXT);
        if (ctx != null) {
            r.set("contact", "@CONTEXT");
            u.mark(ctx[0], ctx[1]);
            return ctx[1];
        }
        int vi = firstIn(u, verbs);
        for (int i = Math.max(vi + 1, 0); i < Math.min(until, u.n); i++) {
            if (!u.free(i)) continue;
            String w = u.w.get(i);
            if (CONTACT_SKIP.contains(w)) continue;
            if (w.equals("לבית") && (u.word(i + 1) == null || BOUNDARY.contains(u.word(i + 1)))) {
                r.set("contact", "@HOME");
                u.mark(i, i + 1);
                return i + 1;
            }
            int a = i;
            String pre = "";
            if (w.equals("אל") || w.equals("את") && vi >= 0 && ACC_VERBS.contains(u.w.get(vi))) a = i + 1;
            else if (w.length() >= 3 && w.charAt(0) == 'ל' && !NOT_NAME_TOKENS.contains(w)) pre = "ל";
            else continue;
            if (a >= u.n || !u.free(a)) continue;
            String stem = removePrefix(u.w.get(a), pre);
            if (stem.length() < 2 || NOT_NAME_STEMS.contains(stem) || HebrewNumbers.isNumberWord(stem)) continue;
            boolean titled = TITLES.contains(stem);
            int maxLen = titled ? 3 : 2;
            int e = a + 1;
            while (e < u.n && e - a < maxLen && u.free(e) && u.punct(e - 1) == null) {
                String nx = u.w.get(e);
                if (CONTACT_STOP.contains(nx) || isClauseStart(nx)) break;
                if (nx.equals("שלי") || nx.equals("שלנו")) {
                    e++;
                    break;
                }
                if (nx.length() > 2 && nx.charAt(0) == 'ש' && !SHIN_WORDS.contains(nx)) break;
                if (nx.equals("של")) {
                    if (e + 1 < u.n && u.free(e + 1)) {
                        e += 2;
                        continue;
                    } else {
                        break;
                    }
                }
                if (u.nums[e] != null) break;
                if (!titled && nx.length() >= 2 && "למבו".indexOf(nx.charAt(0)) >= 0 && !SURNAMES.contains(nx)) break;
                e++;
            }
            if (e < u.n && u.free(e) && (u.w.get(e).equals("שלי") || u.w.get(e).equals("שלנו")) && u.punct(e - 1) == null) e++;
            putName(u, r, "contact", a, e, pre);
            String v = r.get("contact");
            for (String poss : new String[]{" שלי", " שלנו"}) {
                if (v.endsWith(poss)) {
                    String base = v.substring(0, v.length() - poss.length());
                    r.alt("contact", base);
                    if (!base.startsWith("ה")) r.alt("contact", "ה" + v);
                }
            }
            return e;
        }
        return -1;
    }

    private static final Set<String> NAMED = set("בשם", "שנקרא", "שנקראת", "שקוראים");
    private static final Set<String> TALK_VERBS = set("לדבר", "מדבר", "לשוחח", "שיחה", "להתקשר", "קשר");
    private static final Set<String> CONTACT_NOUNS = set("לאיש", "איש", "קשר");

    /** "לאיש קשר בשם אורית", "לדבר עם עמית". */
    private boolean namedContact(Utt u, SlotResult r) {
        for (int i = 0; i < u.n - 1; i++) {
            String wi = u.w.get(i);
            boolean named = NAMED.contains(wi) || wi.equals("עם") && TALK_VERBS.contains(u.word(i - 1));
            if (!named) continue;
            int k = i + 1;
            if (LO_LA.contains(u.word(k))) k++;
            if (k >= u.n || !u.free(k)) continue;
            int e = k + 1;
            if (TITLES.contains(u.w.get(k)) && e < u.n && u.free(e) && !CONTACT_STOP.contains(u.w.get(e))) e++;
            putName(u, r, "contact", k, e, "");
            for (int j = 0; j < i; j++) if (CONTACT_NOUNS.contains(u.w.get(j))) u.mark(j, j + 1);
            return true;
        }
        return false;
    }

    private static final List<List<String>> HOME_PHRASE = Collections.singletonList(Arrays.asList("הביתה"));

    private void call(Utt u, SlotResult r) {
        findPhone(u, r);
        int[] home = phraseAt(u, HOME_PHRASE);
        if (home != null) {
            r.set("contact", "@HOME");
            u.mark(home[0], home[1]);
            return;
        }
        if (namedContact(u, r)) return;
        findContact(u, r, CALL_VERBS, u.n);
    }

    private static final List<List<String>> BODY_CUES = Arrays.asList(
            Arrays.asList("את", "המילים"), Arrays.asList("את", "ההודעה"), Arrays.asList("עם", "הטקסט"),
            Arrays.asList("את", "הטקסט"), Arrays.asList("את", "המשפט"));
    private static final Set<String> SAY_VERBS = set("ותכתוב", "ותגיד", "ותכתבי", "ותגידי", "ותרשום");
    private static final Set<String> TO_THEM = set("לו", "לה", "להם");

    private void sms(Utt u, SlotResult r) {
        findPhone(u, r);
        int ms = -1;
        boolean strip = false;
        for (int i = 0; i < u.n; i++) {
            Character p = u.punct(i);
            if (p != null && p == ':' && i + 1 < u.n) {
                ms = i + 1;
                break;
            }
        }
        if (ms < 0) {
            for (int i = 0; i < u.n - 1; i++) {
                boolean body = false;
                for (List<String> c : BODY_CUES) if (u.at(i, c)) body = true;
                if (body) {
                    u.mark(i, i + 2);
                    ms = i + 2;
                    break;
                }
                if (SAY_VERBS.contains(u.w.get(i))) {
                    int k = i + 1;
                    if (TO_THEM.contains(u.word(k))) k++;
                    u.mark(i, k);
                    ms = k;
                    String wk = u.word(k);
                    strip = wk != null && wk.length() > 2 && wk.charAt(0) == 'ש' && !SHIN_WORDS.contains(wk);
                    break;
                }
            }
        }
        int contactEnd;
        if (r.has("phone")) contactEnd = -1;
        else if (namedContact(u, r)) contactEnd = -1;
        else contactEnd = findContact(u, r, SMS_VERBS, ms >= 0 ? ms : u.n);
        if (ms < 0) {
            int vi = firstIn(u, SMS_VERBS);
            int from = Math.max(Math.max(contactEnd, vi + 1), 0);
            for (int i = from; i < u.n; i++) {
                if (!u.free(i)) continue;
                String w = u.w.get(i);
                if (SMS_FILLERS.contains(w)) continue;
                if (w.length() > 2 && w.charAt(0) == 'ש' && !SHIN_WORDS.contains(w)) {
                    ms = i;
                    strip = true;
                    break;
                }
                if (contactEnd >= 0 || r.has("phone")) {
                    ms = i;
                    break;
                }
            }
        }
        if (ms < 0 || ms >= u.n) return;
        List<String> words = new ArrayList<String>();
        for (int i = ms; i < u.n; i++) if (u.free(i)) words.add(u.w.get(i));
        if (words.isEmpty()) return;
        if (strip) words.set(0, words.get(0).substring(1));
        while (!words.isEmpty() && words.get(words.size() - 1).equals("בבקשה")) words.remove(words.size() - 1);
        if (words.isEmpty()) return;
        r.set("message", TextNorm.join(words, " "));
        if (strip) r.alt("message", "ש" + r.get("message"));
    }

    // =================================================================== מילונים (נוצרו מ-SlotExtractor.kt, אותו סדר)

    static final Set<String> BOUNDARY = set(
            "בבקשה", "עכשיו", "כרגע", "היום", "מחר", "מחרתיים", "הלילה", "הערב", "הבוקר", "בבוקר", "בערב", "בלילה", "בצהריים", "בצהרים", "הבא", "הבאה", "הבאים", "הבאות", "הקרוב", "הקרובה", "הקרובים", "הקרובות", "לכיוון", "בכיוון", "כיוון", "לכוון", "עם", "או", "אני", "אתה", "את", "הוא", "היא", "אנחנו", "הם", "לי", "לנו", "לו", "לה", "להם", "בשבילי", "עבורי", "מתי", "כמה", "איזה", "איזו", "אילו", "איפה", "למה", "לאן", "מאיפה", "דחוף", "תודה", "אם", "כי", "גם", "רק", "עוד", "כבר", "שוב", "בדיוק", "בערך", "בסביבות", "בעוד", "תוך", "עד", "לפני", "אחרי", "בשעה", "לשעה", "קו", "הקו", "בקו", "לקו", "מקו", "קווים", "הקווים", "אוטובוס", "האוטובוס", "באוטובוס", "לאוטובוס", "מספר", "מגיע", "מגיעה", "מגיעים", "יוצא", "יוצאת", "יוצאים", "עובר", "עוברת", "עוברים", "יש", "אין", "נוסע", "נוסעת", "נוסעים", "עוצר", "עוצרת", "עוצרים", "ומה", "ואיך", "ואז", "וגם", "זה", "זאת", "הזה", "הזאת", "הזו", "ההוא", "ההיא", "שלי", "שלנו", "שלו", "שלה", "ליד", "סביב", "באזור", "קרוב", "במובידוס", "באפליקציה", "במפה", "על", "של", "בתחנה", "לתחנה", "מהתחנה", "התחנה", "מפה", "מכאן", "פה", "כאן", "לפה", "לכאן", "ממני", "בזמן", "ברגע", "הכי", "מהר", "בשבילנו", "להגיע", "לנסוע", "ללכת", "לצאת", "לחזור", "יגיע", "תגיע", "אגיע", "נגיע", "מגיעות", "שיגיע", "שמגיע", "אם");
    static final Set<String> NAME_LETTERS = set(
            "א", "ב", "ג", "ד", "א'", "ב'", "ג'", "ד'");
    static final Set<String> LAMED_NAME_WORDS = set(
            "לוי", "לב", "לאומי", "לאומית", "לחם", "לבנון", "לציון", "לאה", "ליבנה", "לונדון", "לוד", "לימון", "ליאו", "לבונה", "לכיש", "לנדאו", "לחי", "לה", "ליד");
    static final Set<String> MEM_NAME_WORDS = set(
            "מרדכי", "משה", "מאיר", "מלכי", "מעלה", "מעלות", "מרכז", "מגדל", "מגדלי", "מוצא", "מזרח", "מערב", "מחנה", "מלחה", "מאה", "מודיעין", "מבשרת", "מירון", "מנחם", "מלך", "משכנות", "מכבים", "מושב", "מלון", "מכללת", "מוזיאון", "משרד", "משטרת", "מתחם", "מסוף", "מרכזית", "מרכזי", "מנדלי", "מוריה", "מגן", "מזכרת", "מבוא", "מגרש", "מכון", "מאוחדת", "מכבי", "מזרחי", "מערבי", "מקומי", "מדעי", "מיוחד", "מחוזי", "מלכותי", "משותף", "מאוחד", "מלאכי", "מוצקין", "מיתר", "מטולה", "מצפה", "מיכאל", "מונטיפיורי", "מאפו", "מצדה", "מלכה", "מוסררה", "מנורה", "מגידו", "מעיין", "משה", "מאיר", "מרדכי", "מנחם", "מלאכים", "מערבית", "מזרחית", "מרכז", "מסחרי", "מסחרית", "מודיעין");
    static final Set<String> CLAUSE_STARTS = set(
            "שאני", "שאתה", "שאת", "שהוא", "שהיא", "שאנחנו", "שאתם", "שהם", "שהן", "שיש", "שאין", "שיביא", "שיתקשר", "שיחזור", "שאגיע", "שנפגש", "שנגיע", "שהגעתי", "שאחזור", "שאאחר", "שאני", "שכבר", "שלא", "שזה", "שהכל", "שהגיע");
    static final Set<String> SHIN_WORDS = set(
            "שלום", "שבת", "שבוע", "שנה", "שמח", "שמחה", "שעה", "שלי", "שלו", "שלה", "שלך", "שלנו", "שם", "שוב", "שתי", "שתיים", "שלוש", "שש", "שבע", "שמונה", "שאלה", "שולחן", "שמש", "שמיים", "שמן", "שוק", "שער", "שערי", "שבטי", "שמואל", "שדרות", "שכונת", "שרה", "שמעון", "שלמה", "שולה", "שירה", "שני", "שקד", "שגיא", "שחר", "שי", "שיר", "שירות", "שלומית", "שבתאי", "שמשון", "שפירא", "שטראוס", "שמגר", "שופרסל", "שיעור", "שיעורי", "שמחות", "שקט", "שתיה", "שקית", "שבתות");
    static final Set<String> NOT_NAME_TOKENS = set(
            "לי", "לך", "לו", "לה", "לנו", "לכם", "להם", "להן", "בי", "בו", "בה", "בנו", "בהם", "מתי", "מה", "מי", "מאיפה", "מאיזה", "מאיזו", "למה", "לאן", "לשם", "לפה", "לכאן", "מכאן", "מפה", "משם", "מעט", "מספר", "מספיק", "לפני", "לפי", "לגבי", "לכיוון", "לכוון", "בכיוון", "לבד", "ביחד", "בבקשה", "בדיוק", "בערך", "בסביבות", "בעוד", "בזמן", "ברגע", "בכלל", "בטוח", "בסדר", "בשביל", "בשבילי", "בשבילך", "מאוד", "ממש", "מעכשיו", "לגמרי", "בעצם", "כמה", "כמו", "כאן", "כבר", "כל", "כרגע", "בחוץ", "ביום", "לשעה", "בשעה", "ממני", "להגיע", "לנסוע", "ללכת", "לצאת", "לחזור", "לעלות", "לרדת", "לתפוס", "להיות", "לדעת", "לבדוק", "לראות", "לשמוע", "לברר", "לקבל", "לחפש", "למצוא", "להתקשר", "לחייג", "להזמין", "לקנות", "לשלוח", "לכתוב", "לעבור", "להחליף", "לשאול", "להספיק", "לחכות", "להמתין", "לקחת", "לשים", "להוריד", "להעלות", "להדליק", "לכבות", "לפתוח", "לסגור", "להפעיל", "לכוון", "להזכיר", "לתכנן", "לנוח", "להתחיל", "לסיים", "לעשות", "לנסות", "לדבר", "להגביר", "להנמיך", "לשמור", "לבטל", "להוסיף", "לעצור", "להיכנס", "לצלצל", "לסמס", "להודיע", "לבוא", "לקום", "להשכים", "לעבוד", "ללמוד", "להתפלל", "לאכול", "לשתות", "לישון", "להתעורר", "לבירור", "לשירות", "למוקד", "למספר", "לטלפון", "לפרטים", "לזמנים", "לשאלה", "בבירור", "בתחנה", "מהתחנה", "לתחנה", "בתחנת", "לתחנת", "מתחנת", "במובידוס", "באפליקציה", "במפה", "במסך", "לפנות", "בבוקר", "בערב", "בלילה", "בצהריים", "בצהרים", "לפנה\"צ", "מהבית", "מהעבודה", "לעבודה", "ממקום", "מהמקום", "מהמיקום", "לוקח", "לוקחת", "לוקחים", "לוקחות", "מהיר", "מהירה", "מהירים", "מהירות", "מוקדם", "מאוחר", "מעדיף", "מעדיפה", "מחכה", "מחפש", "מחפשת", "מבקש", "מבקשת", "מתכנן", "מתכננת", "מנסה", "מעוניין", "מעוניינת", "מתכוון", "מספיק", "מאיזה", "מאיזו", "מתחיל", "מתחילה", "מסתיים", "מגיעות", "לכו", "לך", "לכי", "בא", "באה", "באים", "ברור", "בשבילנו", "מאחר", "מאחרת", "מגיע", "מגיעה", "מגיעים", "לכם", "לתת", "לשמע", "בקו", "לקו", "מקו", "באוטובוס", "לאוטובוס", "מאוטובוס", "בתור", "לתור", "לגלות", "לחשב", "לעדכן", "ליד", "לידי", "לידך", "בסביבה", "באזור", "בעיר", "לעיר", "מהעיר", "בעבודה", "ממוקד", "במוקד", "בטלפון", "בווטסאפ", "בוואטסאפ", "בסמס", "בהודעה", "לנייד", "בנייד", "מהנייד", "לפלאפון", "בפלאפון", "בתחנות", "לתחנות", "מתחנות", "לראשונה", "לאחרונה", "בסוף", "בהתחלה", "כרגיל", "באמת", "בסך", "לגבי", "לשעות", "בשעות", "מהשעה", "משעה");
    static final Set<String> NOT_NAME_STEMS = set(
            "כיוון", "כוון", "מוקד", "בירור", "זמנים", "שירות", "מספר", "טלפון", "תחנה", "תחנות", "קו", "קווים", "אוטובוס", "שעה", "יד", "פני", "גבי", "פי", "מה", "אן", "שם", "פה", "כאן", "בד", "יחד", "עצמי", "תי", "ך", "ו", "נו", "הם", "אוטובוסים", "רכבת", "נסיעה", "מסלול", "כתובת", "מקום", "מיקום", "עכשיו", "זה", "זאת", "כך", "כן", "לא", "זמן", "רגע", "עבודה", "יציאה", "יציאות", "הגעה", "שאלה", "פרטים", "מידע", "אפליקציה", "מפה", "מסך", "הודעה", "מסר", "שיחה", "חיוג", "תחנת", "התחנה", "הקו", "האוטובוס", "כל", "פעם", "מישהו", "משהו", "שום");
    static final Set<String> ROOT_WORDS = set(
            "בית", "בני", "בר", "באר", "בת", "בנימין", "ביאליק", "בגין", "בורוכוב", "בלפור", "בזל", "ביג", "בורסה", "בנק", "בנייני", "ברזיל", "בוכרים", "ברוך", "מאיר", "משה", "מרדכי", "מנחם", "מלכי", "מעלה", "מעלות", "מגדל", "מגדלי", "מרכז", "מוצא", "מחנה", "מלחה", "מבשרת", "מודיעין", "מאה", "משכנות", "מוריה", "מירון", "מזרח", "מערב", "מכבים", "מגן", "מסוף", "מוזיאון", "מלון", "משרד", "משטרת", "מתחם", "מכללת", "מכון", "מרים", "מיכל", "לב", "לוד", "לוי", "לחם", "ליפתא", "לונדון", "לאה");
    static final Set<String> CONSTRUCT_HEADS = set(
            "תחנת", "בתחנת", "לתחנת", "מתחנת", "ותחנת", "שתחנת", "כתחנת");
    static final Set<String> DEF_HEADS = set(
            "התחנה", "בתחנה", "לתחנה", "מהתחנה", "תחנה", "והתחנה");
    static final Set<String> NAMING_WORDS = set(
            "של", "בשם", "שנקראת", "שנקרא", "שקוראים", "שמה", "ששמה", "שנקראית", "הנקראת");
    static final Set<String> LINE_HEADS = set(
            "קו", "הקו", "בקו", "לקו", "מקו", "שקו", "וקו", "אוטובוס", "האוטובוס", "באוטובוס", "לאוטובוס", "מאוטובוס", "קווים", "הקווים", "בקווים", "והקו", "שהקו", "אוטובוסים", "קוו");
    static final Set<String> NOT_AFTER_LINE = set(
            "דקות", "דקה", "שעות", "שעה", "שניות", "אחוז", "היציאות", "יציאות", "האוטובוסים", "אוטובוסים", "פעמים", "תחנות");
    static final List<List<String>> CONTEXT_LINE = Arrays.asList(
            Arrays.asList("הקו", "הזה"),
            Arrays.asList("הקו", "הזאת"),
            Arrays.asList("הקו", "הזו"),
            Arrays.asList("אותו", "קו"),
            Arrays.asList("באותו", "קו"),
            Arrays.asList("לאותו", "קו"),
            Arrays.asList("הקו", "ההוא"),
            Arrays.asList("הקו", "הקודם"),
            Arrays.asList("בקו", "הזה"),
            Arrays.asList("לקו", "הזה"),
            Arrays.asList("האוטובוס", "הזה"),
            Arrays.asList("אותו", "אוטובוס"));
    static final Set<String> CODE_CUES = set(
            "תחנה", "בתחנה", "לתחנה", "מתחנה", "התחנה", "קוד", "בקוד", "הקוד", "וקוד", "מהתחנה", "לתחנת", "תחנת");
    static final Set<String> COUNT_NOUNS = set(
            "היציאות", "יציאות", "האוטובוסים", "אוטובוסים", "הנסיעות", "נסיעות", "זמנים", "הזמנים", "זמני", "הבאים", "הבאות", "הקרובים", "הקרובות");
    static final List<List<String>> HERE_STOP = phrases(true, "בתחנה הזאת", "בתחנה הזו", "בתחנה הזה", "לתחנה הזאת", "לתחנה הזו", "מהתחנה הזאת", "מהתחנה הזו", "התחנה הזאת", "התחנה הזו", "בתחנה שלי", "לתחנה שלי", "מהתחנה שלי", "התחנה שלי", "בתחנה פה", "לתחנה פה", "מהתחנה פה", "בתחנה כאן", "לתחנה כאן", "מהתחנה כאן", "בתחנה הכי קרובה", "לתחנה הכי קרובה", "מהתחנה הכי קרובה", "התחנה הכי קרובה", "בתחנה הקרובה", "לתחנה הקרובה", "מהתחנה הקרובה", "התחנה הקרובה", "בתחנה שלידי", "לתחנה שלידי", "התחנה שלידי", "בתחנה שאני", "התחנה שאני", "לידי", "פה", "כאן", "מפה", "מכאן", "לפה", "לכאן", "ממני", "אצלי", "בתחנה ליד הבית");
    static final List<List<String>> CONTEXT_STOP = phrases(true, "באותה תחנה", "לאותה תחנה", "מאותה תחנה", "אותה תחנה", "בתחנה ההיא", "לתחנה ההיא", "מהתחנה ההיא", "התחנה ההיא", "בתחנה הקודמת", "התחנה הקודמת", "לתחנה הקודמת", "שם");
    static final Set<String> BARE_STOP = set(
            "בתחנה", "לתחנה", "מהתחנה", "התחנה");
    static final Set<String> DIRECTION_HEADS = set(
            "לכיוון", "בכיוון", "כיוון", "לכוון", "בכוון", "כוון");
    static final Set<String> DIRECTION_VERBS = set(
            "שנוסע", "שנוסעת", "שנוסעים", "שהולך", "שהולכת", "שיוצא", "שיוצאת", "שמגיע", "שמגיעה", "שנוסעים");
    static final Set<String> ARRIVE_VERBS = set(
            "מגיע", "מגיעה", "מגיעים", "יגיע", "תגיע", "עובר", "עוברת", "יעבור", "עוצר", "עוצרת", "יעצור", "יוצא", "יוצאת", "יצא");
    static final Set<String> VIA_VERBS = set(
            "מגיע", "מגיעה", "מגיעים", "עובר", "עוברת", "עוברים", "עוצר", "עוצרת", "עוצרים", "נוסע", "נוסעת", "נוסעים", "יגיע", "יעבור", "יעצור", "מגיעות", "עוברות", "עוצרות");
    static final String[] REALTIME_WORDS = {"מתעכב", "מתעכבת", "באיחור", "פספסתי", "התעכב", "מאחר", "מאחרת", "יאחר", "תקוע", "בדרך?"};
    static final Set<String> SCREEN_WORDS = set(
            "במובידוס", "מובידוס", "למובידוס", "באפליקציה", "האפליקציה", "באפליקציית", "אפליקציית", "במפה", "במסך", "מסך", "המסך", "למסך", "עמוד", "העמוד", "לעמוד", "בעמוד", "בתוך", "לפרטי");
    static final Set<String> OPEN_VERBS = set(
            "תפתח", "פתח", "תפתחי", "פתחי", "לפתוח");
    static final Set<String> NAV_VERBS = set(
            "תעבור", "לעבור", "עבור", "תעביר", "תעבירי", "תעברי");
    static final List<String> FIRST_PHRASES = Arrays.asList(
            "מאיזה שעה", "מאיזו שעה", "מאיזה שעה", "הכי מוקדם", "באיזה שעה מתחיל", "באיזו שעה מתחיל", "מתי מתחיל", "מתי מתחילים");
    static final Set<String> FIRST_WORDS = set(
            "הראשון", "הראשונה", "ראשון", "ראשונה", "מתחיל", "מתחילים", "מתחילה", "תחילת", "המוקדם", "הראשונים");
    static final List<String> LAST_PHRASES = Arrays.asList(
            "עד איזה שעה", "עד איזו שעה", "עד מתי", "הכי מאוחר", "עד כמה מאוחר", "מתי נגמר", "מתי מסתיים");
    static final Set<String> LAST_WORDS = set(
            "האחרון", "האחרונה", "אחרון", "אחרונה", "נגמר", "נגמרים", "מסתיים", "מסיים", "המאוחר", "האחרונים");
    static final List<String> ALL_PHRASES = Arrays.asList(
            "לוח הזמנים", "לוח זמנים", "כל הזמנים", "כל היום", "כל השעות", "מערכת שעות", "כל היציאות", "זמני היציאה", "זמני הנסיעות", "כל הנסיעות", "הזמנים של", "מה הזמנים", "כל כמה זמן", "כל כמה דקות", "באיזה תדירות", "באיזו תדירות");
    static final Set<String> ALL_WORDS = set(
            "לו\"ז", "לוז", "תדירות", "לוחות", "הלו\"ז", "הלוז");
    static final Set<String> DIAL_NOISE = set(
            "למוקד", "המוקד", "מוקד", "לבירור", "לברר", "לשמוע", "לדעת", "לשאול", "חיוג", "לחייג", "תחייג", "חייג", "תתקשר", "תחייגי", "תתקשרי", "התקשר", "תחייג", "טלפון", "בטלפון", "זמנים", "זמני", "הקווים", "מידע", "קולי", "הקולי");
    static final Set<String> SEARCH_VERBS = set(
            "איפה", "תמצא", "מצא", "תמצאי", "תחפש", "חפש", "תחפשי", "תאתר", "אתר", "תאתרי", "תראה", "הראה", "תראי", "חיפוש", "מה");
    static final Set<String> SEARCH_FILLERS = set(
            "לי", "את", "נמצא", "נמצאת", "נמצאות", "יש", "זה", "הקוד", "של", "בבקשה", "מיקום", "המיקום", "קוד", "ה");
    static final Set<String> ROUTE_NOISE = set(
            "מסלול", "נסיעה", "דרך", "הדרך", "המסלול", "תחבורה", "ציבורית", "בתחבורה", "הוראות", "הגעה");
    static final Set<String> ARRIVE_BY_VERBS = set(
            "להגיע", "אגיע", "נגיע", "שאגיע", "שנגיע", "להיות", "אהיה", "שאהיה", "נהיה");
    static final Set<String> DEPART_VERBS = set(
            "לצאת", "אצא", "נצא", "יוצא", "יוצאת", "שאצא", "לעזוב", "לזוז");
    static final List<List<String>> HERE_FROM = phrases(true, "מהמקום שלי", "מהמיקום שלי", "מהמקום הנוכחי", "מהמיקום הנוכחי", "מאיפה שאני", "מהמקום שאני", "מפה", "מכאן", "ממני", "מהנקודה הזאת");
    static final List<List<String>> HOME_FROM = phrases(false, "מהבית שלי", "מהבית");
    static final List<List<String>> WORK_FROM = phrases(false, "מהעבודה שלי", "מהעבודה", "ממקום העבודה");
    static final List<List<String>> HOME_TO = phrases(false, "לבית שלי", "הביתה", "אל הבית");
    static final List<List<String>> WORK_TO = phrases(false, "לעבודה שלי", "למקום העבודה", "לעבודה");
    static final List<List<String>> NEAR_HOME = phrases(true, "ליד הבית", "קרוב לבית", "באזור הבית", "בסביבת הבית", "ליד הבית שלי", "קרוב לבית שלי");
    static final List<List<String>> NEAR_WORK = phrases(false, "ליד העבודה", "קרוב לעבודה", "באזור העבודה", "בסביבת העבודה");
    static final Set<String> NEAR_HEADS = set(
            "ליד", "סביב", "בסביבת", "באזור", "באיזור", "בקרבת", "סמוך", "צמוד", "בסמוך", "בסביבה");
    static final List<List<String>> HERE_NEAR = phrases(true, "קרוב אליי", "קרוב אלי", "קרובה אליי", "קרובות אליי", "הכי קרובה", "הכי קרוב", "הכי קרובות", "במרחק הליכה", "בקרבת מקום", "איפה שאני", "במקום שלי", "ליד המקום שלי");
    static final Set<String> HERE_WORDS = set(
            "לידי", "בסביבה", "באזור", "באיזור", "בסביבתי", "סביבי", "בקרבתי", "פה", "כאן", "קרוב", "קרובה", "קרובות", "הקרובה", "הקרובות", "הקרוב", "הקרובים", "בשכונה", "ממני", "אליי", "קרובים");
    static final Set<String> REMINDER_LEAD = set(
            "שים", "תשים", "שימי", "תשימי", "לשים", "תזכיר", "תזכירי", "להזכיר", "הזכר", "תזכורת", "תזכורות", "לי", "לנו", "תוסיף", "תוסיפי", "להוסיף", "הוסף", "תרשום", "תרשמי", "לרשום", "רשום", "תקבע", "תקבעי", "לקבוע", "קבע", "תכין", "תיצור", "צור", "תעשה", "תעשי", "שלא", "אשכח", "נשכח", "אל", "תשכח", "תשכחי", "תדאג", "תדאגי", "בבקשה", "אני", "רוצה", "צריך", "צריכה", "תוכל", "תוכלי", "אפשר", "ש", "חדשה", "חדש", "תזכורת:", "תכניס", "תכניסי");
    static final Set<String> REMINDER_CUES = set(
            "תזכירו", "יזכיר", "תזכיר", "תזכירי", "להזכיר", "הזכר", "תזכורת", "תזכורות", "תזכורת:", "אשכח", "נשכח", "אשכחי", "תזכור", "תזכרי", "זכור");
    static final Set<String> TRAILING_POLITE = set(
            "בבקשה", "תודה", "עכשיו", "בדחיפות");
    static final Set<String> ON_WORDS = set(
            "תדליק", "הדלק", "להדליק", "תדליקי", "הדליקי", "תפעיל", "הפעל", "להפעיל", "תפעילי", "הפעילי", "תחבר", "חבר", "לחבר", "תחברי", "חברי", "תתחבר", "להתחבר", "תתחברי", "התחבר", "תפתח", "פתח", "לפתוח", "תפתחי", "תאפשר", "תאפשרי", "תאיר", "תאירי", "דלוק", "on", "און", "תחזיר", "תחזירי", "להחזיר", "תדליקו", "תפעילו", "הדלקה", "הפעלה", "חיבור");
    static final Set<String> OFF_WORDS = set(
            "תכבה", "כבה", "לכבות", "תכבי", "כבי", "תנתק", "נתק", "לנתק", "תנתקי", "נתקי", "תבטל", "בטל", "לבטל", "תבטלי", "בטלי", "תסגור", "סגור", "לסגור", "תסגרי", "סגרי", "תשבית", "השבת", "להשבית", "תשביתי", "כבוי", "off", "אוף", "תוריד", "תורידי", "להוריד", "תפסיק", "הפסק", "להפסיק", "תפסיקי", "כיבוי", "ניתוק", "תכבו");
    static final Set<String> MUTE_WORDS = set(
            "השתק", "תשתיק", "להשתיק", "תשתיקי", "השתיקי", "השתקה", "mute", "מיוט", "שקט", "בשקט", "לשקט", "תשתקי");
    static final Set<String> VIBRATE_WORDS = set(
            "רטט", "ברטט", "לרטט", "רטטי", "ויברציה", "לויברציה");
    static final Set<String> MAX_WORDS = set(
            "למקסימום", "מקסימום", "מקסימלי", "המקסימום", "מקסימאלי", "לגמרי");
    static final Set<String> UP_WORDS = set(
            "תגביר", "להגביר", "הגבר", "תגבירי", "הגבירי", "תעלה", "להעלות", "העלה", "תעלי", "העלי", "חזק", "תחזק", "הגברה");
    static final Set<String> DOWN_WORDS = set(
            "תנמיך", "להנמיך", "הנמך", "תנמיכי", "הנמיכי", "תוריד", "להוריד", "הורד", "תורידי", "הורידי", "תחליש", "להחליש", "החלש", "תחלישי", "הנמכה", "חלש", "נמוך");
    static final String[] STREAM_NAMES = {"media", "ring", "notification", "alarm"};
    static final List<Set<String>> STREAM_WORDS = Arrays.asList(
            set("מדיה", "המדיה", "מוזיקה", "המוזיקה", "השיר", "שיר", "הסרטון", "סרטון", "וידאו", "הווידאו", "המוסיקה", "מוסיקה", "יוטיוב"),
            set("צלצול", "הצלצול", "צלצולים", "הצלצולים", "רינגטון", "הרינגטון", "השיחות", "שיחות", "הצלצל"),
            set("התראות", "ההתראות", "התראה", "ההתראה", "נוטיפיקציות", "הודעות", "ההודעות"),
            set("השעון המעורר", "שעון מעורר", "ההשכמה", "המעורר", "השעון", "השכמה", "שעון"));
    static final Set<String> WEATHER_NOISE = set(
            "בחוץ", "במעלות", "מעלות", "בשבוע", "בעוד", "בבוקר", "בצהריים", "בערב", "בלילה", "בסביבה", "באזור", "ביום", "בכלל", "לבש", "ללבוש", "לקחת", "להביא", "לצאת", "לי", "לנו", "בבקשה");
    static final Set<String> SEARCH_CUE_VERBS = set(
            "תחפש", "חפש", "תחפשי", "חפשי", "לחפש", "תגגל", "גגל", "תגגלי", "לגגל", "תבדוק", "תבדקי", "בדוק", "תמצא", "מצא", "תמצאי", "חיפוש", "תברר", "תבררי", "תסתכל", "תחפשו");
    static final Set<String> SEARCH_LEAD = union(SEARCH_CUE_VERBS, set("לי", "באינטרנט", "ברשת", "בגוגל", "בגוגל:", "באתר", "בבקשה", "אני", "רוצה", "תוכל", "תוכלי", "אפשר", "תעשה", "תעשי", "את", "מידע", "על", "בויקיפדיה", "בוויקיפדיה", "חיפוש", "אינטרנט", "גוגל", "בדפדפן", "באינטרנט:", "ברשת:"));
    static final Set<String> SEARCH_TRAIL = set(
            "באינטרנט", "ברשת", "בגוגל", "בבקשה", "בוויקיפדיה", "בויקיפדיה");
    static final Set<String> SEARCH_LEAD_LATE = set(
            "על", "את", "מידע", "לי");
    static final Set<String> APP_VERBS = set(
            "תפתח", "פתח", "תפתחי", "פתחי", "לפתוח", "תפעיל", "הפעל", "תפעילי", "להפעיל", "תיכנס", "להיכנס", "תכנס", "תיכנסי", "תריץ", "הרץ", "תעלה", "תעבור", "עבור", "תעברי", "תביא", "תקפיץ");
    static final Set<String> APP_FILLERS = set(
            "לי", "את", "האפליקציה", "אפליקציית", "אפליקציה", "של", "האפליקציית", "היישום", "יישום", "בבקשה", "התוכנה", "תוכנת");
    static final String[][] APP_ALIASES = {
            {"וואטסאפ", "whatsapp"},
            {"ווטסאפ", "whatsapp"},
            {"וואצאפ", "whatsapp"},
            {"ווצאפ", "whatsapp"},
            {"הווטסאפ", "whatsapp"},
            {"הוואטסאפ", "whatsapp"},
            {"whatsapp", "whatsapp"},
            {"מובידוס", "moovidos"},
            {"moovidos", "moovidos"},
            {"מצלמה", "camera"},
            {"המצלמה", "camera"},
            {"גלריה", "gallery"},
            {"הגלריה", "gallery"},
            {"התמונות", "gallery"},
            {"תמונות", "gallery"},
            {"הגדרות", "settings"},
            {"ההגדרות", "settings"},
            {"מחשבון", "calculator"},
            {"המחשבון", "calculator"},
            {"השעון", "clock"},
            {"שעון", "clock"},
            {"היומן", "calendar"},
            {"יומן", "calendar"},
            {"לוח השנה", "calendar"},
            {"אנשי הקשר", "contacts"},
            {"אנשי קשר", "contacts"},
            {"החייגן", "phone"},
            {"חייגן", "phone"},
            {"ההודעות", "messages"},
            {"הודעות", "messages"},
            {"כרום", "chrome"},
            {"chrome", "chrome"},
            {"הדפדפן", "chrome"},
            {"דפדפן", "chrome"},
            {"יוטיוב", "youtube"},
            {"youtube", "youtube"},
            {"ג'ימייל", "gmail"},
            {"גימייל", "gmail"},
            {"gmail", "gmail"},
            {"המייל", "gmail"},
            {"מייל", "gmail"},
            {"הדואר האלקטרוני", "gmail"},
            {"גוגל מפות", "maps"},
            {"המפות", "maps"},
            {"מפות", "maps"},
            {"ווייז", "waze"},
            {"וייז", "waze"},
            {"waze", "waze"},
            {"חנות האפליקציות", "play_store"},
            {"פליי סטור", "play_store"},
            {"הקבצים", "files"},
            {"קבצים", "files"},
            {"הרשמקול", "recorder"},
            {"רשמקול", "recorder"},
            {"ההקלטות", "recorder"},
            {"הקלטות", "recorder"},
            {"הפתקים", "notes"},
            {"פתקים", "notes"},
            {"המוזיקה", "music"},
            {"מוזיקה", "music"},
            {"הרדיו", "radio"},
            {"רדיו", "radio"},
            {"טלגרם", "telegram"},
            {"telegram", "telegram"},
            {"זום", "zoom"},
            {"zoom", "zoom"},
            {"ספוטיפיי", "spotify"},
            {"spotify", "spotify"},
            {"פייסבוק", "facebook"},
            {"אינסטגרם", "instagram"},
            {"מוביט", "moovit"},
            {"גט", "gett"},
            {"פנגו", "pango"},
            {"ביט", "bit"}};
    static final Set<String> CALL_VERBS = set(
            "תתקשר", "התקשר", "להתקשר", "תתקשרי", "התקשרי", "תחייג", "חייג", "לחייג", "תחייגי", "חייגי", "תצלצל", "צלצל", "לצלצל", "תצלצלי", "שיחה", "תוציא", "תוציאי", "תרים", "תעשה", "תתקשרו");
    static final Set<String> SMS_VERBS = set(
            "תשלח", "שלח", "לשלוח", "תשלחי", "שלחי", "תכתוב", "כתוב", "לכתוב", "תכתבי", "כתבי", "תסמס", "סמס", "לסמס", "תסמסי", "תודיע", "להודיע", "תודיעי", "תגיד", "תגידי", "להגיד", "תעביר", "תעבירי", "להעביר", "תעדכן", "תעדכני", "לעדכן", "תשאל", "תשאלי", "לשאול", "תענה", "תעני", "תמסור", "תמסרי");
    static final Set<String> ACC_VERBS = set(
            "תעדכן", "תעדכני", "לעדכן", "תשאל", "תשאלי", "לשאול");
    static final Set<String> CONTACT_SKIP = set(
            "לי", "לו", "לה", "להם", "לנו", "למספר", "לטלפון", "לנייד", "לפלאפון", "בבקשה", "עכשיו", "שיחה", "הודעה", "מסר");
    static final Set<String> CONTACT_STOP = set(
            "בבקשה", "עכשיו", "דחוף", "בוואטסאפ", "בווטסאפ", "בטלפון", "במספר", "לנייד", "בנייד", "בבית", "בעבודה", "הודעה", "מסר", "שיחה", "את", "עם", "ותגיד", "ותכתוב", "אני", "הוא", "היא", "אנחנו", "לו", "לה", "להם", "שוב", "מהר", "תודה", "בסמס", "כי", "אם", "ש", "לפני", "אחרי", "ב", "מחר", "היום", "הערב", "הלילה", "לי");
    static final Set<String> SURNAMES = set(
            "לוי", "מזרחי", "ביטון", "מלכה", "ברק", "ברגר", "בן", "בר", "מימון", "מורד", "לנדאו", "ליברמן", "ברמן", "בלום", "ברנר", "לביא", "מאיר", "מנחם", "ובר", "וולף", "וייס", "ויסמן", "בירנבאום", "מוסקוביץ", "לייבוביץ", "ליבוביץ");
    static final Set<String> SMS_FILLERS = union(set(
            "הודעה", "מסר", "הודעת", "סמס", "וואטסאפ", "בוואטסאפ", "בווטסאפ", "ווטסאפ", "הודעה:", "לו", "לה", "להם", "לי", "בבקשה", "קצרה", "טקסט", "במסרון", "מסרון", "sms", "בסמס"), SMS_VERBS);
    static final List<List<String>> CONTACT_CONTEXT = phrases(false, "אליו", "אליה", "אליהם", "אותו", "אותה");
    static final Set<String> TITLES = set(
            "דוד", "דודה", "הדוד", "הדודה", "הרב", "רב", "הרבנית", "רבנית", "המורה", "מורה", "ד\"ר", "דוקטור", "הדוקטור", "פרופסור", "סבא", "סבתא", "אמא", "אבא", "הגננת", "גננת", "השכן", "השכנה", "החבר", "החברה", "הבן", "הבת", "בן", "בת", "אח", "אחות", "האח", "האחות", "מר", "גברת", "הגבאי", "המנהל", "המנהלת", "הבוס", "עורך", "רופא", "הרופא", "הרופאה");
    static final Set<String> PRONOUNS = set(
            "אני", "אנחנו", "אתה", "את", "הוא", "היא", "אתם", "הם", "תביא", "תקנה", "תתקשר", "תחזור", "תבוא");

}
