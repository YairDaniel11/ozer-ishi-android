package il.ozerishi;

import android.content.ContentResolver;
import android.content.Context;
import android.database.Cursor;
import android.provider.ContactsContract;

import il.ozerishi.zim.HebText;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * חיפוש אנשי קשר לפי שם מדובר: התאמה מלאה, מילים, תחילית, שם שנשמע אותו דבר (ט/ת, כ/ח/ק, א/ע/ה, ס/ש, ב/ו,
 * ו/י חסרות או עודפות - HebSound), ושגיאת הקלדה/זיהוי של אות אחת.
 */
final class Contacts {
    private Contacts() {}

    static final class Person {
        final String name;
        final List<String> numbers = new ArrayList<>();
        /** סוג המספר בפנקס (Phone.TYPE_*), לפי הסדר של numbers. */
        final List<Integer> types = new ArrayList<>();
        int score;
        /** כל מילה בבקשה נמצאת בשם (לא רק דומה לה) - רק אז מותר לחייג בלי לשאול. */
        boolean sure;

        Person(String n) {
            name = n;
        }
    }

    /** efrul-port: corpus - אנשי קשר מדומים ({שם, מספר}) לבדיקות JVM ("מבחן העוזר"). null באפליקציה. */
    static String[][] testPeople;

    /** השמות. key[0] = אובייקט שמשתנה כשהרשימה משתנה. */
    static List<String> names(Context c, Object[] key) {
        List<Row> r = rows(c);
        key[0] = testPeople != null ? testPeople : r;
        List<String> out = new ArrayList<>(r.size());
        for (Row x : r) out.add(x.name);
        return out;
    }

    /** שורה מאנשי הקשר, מוכנה להשוואה: השם המנורמל, המילים שלו ומפתחות הצליל שלהן. */
    private static final class Row {
        final String name, norm, num;
        final int type;
        final String[] words, keys;

        Row(String name, String num, int type) {
            this.name = name;
            this.num = num.replaceAll("[^0-9+*#]", "");
            this.type = type;
            norm = norm(name);
            words = norm.split(" ");
            keys = keys(words);
        }
    }

    private static String[] keys(String[] words) {
        String[] k = new String[words.length];
        for (int i = 0; i < k.length; i++) k[i] = HebSound.key(words[i]);
        return k;
    }

    private static volatile List<Row> rows;
    private static boolean watching;

    /**
     * אנשי הקשר, נקראים פעם אחת ונשמרים בזיכרון עד שמשהו בהם משתנה. יומן 23.12.2026: כל "תתקשר" ו"מה המספר של" חיכו
     * כמעט 4 שניות, כי כל הרשימה נקראה והושוותה מחדש.
     */
    private static List<Row> rows(Context c) {
        String[][] fake = testPeople; // efrul-port: corpus
        List<Row> out = new ArrayList<>();
        if (fake != null) {
            for (String[] f : fake) if (f[0] != null && f[1] != null) out.add(new Row(f[0], f[1], f.length > 2 ? Integer.parseInt(f[2]) : 0));
            return out;
        }
        List<Row> have = rows;
        if (have != null) return have;
        ContentResolver cr = c.getContentResolver();
        synchronized (Contacts.class) {
            if (!watching) {
                try {
                    cr.registerContentObserver(ContactsContract.AUTHORITY_URI, true, new android.database.ContentObserver(null) {
                        @Override public void onChange(boolean self) {
                            changes++;
                            rows = null;
                        }
                    });
                    watching = true;
                } catch (Throwable ignored) {
                    // בלי מעקב אחרי שינויים - קוראים בכל פעם
                }
            }
        }
        long t0 = System.currentTimeMillis();
        int at = changes;
        Cursor cur = cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER,
                        ContactsContract.CommonDataKinds.Phone.TYPE},
                null, null, null);
        if (cur == null) return out;
        try {
            while (cur.moveToNext()) {
                String name = cur.getString(0), num = cur.getString(1);
                if (name != null && num != null) out.add(new Row(name, num, cur.getInt(2)));
            }
        } finally {
            cur.close();
        }
        if (watching && at == changes) rows = out;
        Files.log("אנשי קשר: " + out.size() + " מספרים, " + (System.currentTimeMillis() - t0) + "ms");
        return out;
    }

    private static volatile int changes;

    /** קורא את אנשי הקשר מראש, ברקע. */
    static void warm(Context c) {
        try {
            rows(c);
        } catch (Throwable ignored) {
            // אין הרשאה
        }
    }

    /** עד max תוצאות, הטובות קודם. זורק SecurityException אם אין הרשאה. */
    static List<Person> find(Context c, String query, int max) {
        String q = norm(query);
        List<Person> out = new ArrayList<>();
        if (q.length() == 0) return out;
        Map<String, Person> byName = new LinkedHashMap<>();
        String[] qw = q.split(" "), qk = keys(qw);
        for (Row r : rows(c)) {
            int[] weak = {0};
            int s = r.norm.equals(q) ? 100 : score(r.words, r.keys, qw, qk, weak);
            if (s <= 0 || weak[0] > 0 && otherKin(q, r.norm)) continue;
            Person p = byName.get(r.name);
            if (p == null) {
                p = new Person(r.name);
                p.score = s;
                p.sure = weak[0] == 0;
                byName.put(r.name, p);
            }
            if (!p.numbers.contains(r.num)) {
                p.numbers.add(r.num);
                p.types.add(r.type);
            }
        }
        out.addAll(byName.values());
        Collections.sort(out, new Comparator<Person>() {
            @Override public int compare(Person a, Person b) { return b.score - a.score; }
        });
        int best = out.isEmpty() ? 0 : out.get(0).score;
        List<Person> top = new ArrayList<>();
        for (Person p : out) {
            // רק תוצאות קרובות לטובה ביותר
            if (top.size() >= max || p.score < best - 15) break;
            top.add(p);
        }
        return top;
    }

    private static final String[] KIN = {"אבא", "אמא", "סבא", "סבתא", "אחי", "אחותי", "בעלי", "אשתי", "חמי", "חמותי"};

    /** "תתקשר לאבא" כשיש רק "אמא": נשמע דומה, אבל זה בטוח אדם אחר. */
    private static boolean otherKin(String q, String name) {
        String a = " " + q + " ", b = " " + name + " ";
        for (String k : KIN) if (a.contains(" " + norm(k) + " ")) return !b.contains(" " + norm(k) + " ");
        for (String k : KIN) if (b.contains(" " + norm(k) + " ")) return true;
        return false;
    }

    private static final java.util.regex.Pattern NOT_NAME = java.util.regex.Pattern.compile("[^\\p{L}\\p{N} ]");

    static String norm(String s) {
        return SeforimRef.squeeze(NOT_NAME.matcher(HebText.fold(s.indexOf("אימא") < 0 ? s : s.replaceAll("(?<![א-ת])(ל|ש|מ|ב|ו)?אימא(?![א-ת])", "$1אמא"))).replaceAll(" "));
    }

    static final int MOBILE = 1, HOME = 2, WORK = 3;

    /** " בנייד", " בבית", " בעבודה" בסוף בקשה -> MOBILE / HOME / WORK; 0 = לא נאמר סוג. */
    static int typeOf(String s) {
        if (s.matches(".* (ה|ב|ל|לה)?(נייד|סלולרי|סלולארי|פלאפון|פלפון)( שלו| שלה)?$")) return MOBILE;
        if (s.matches(".* (בבית|לבית|הביתה|ביתי|בטלפון הביתי|בקו הביתי)$")) return HOME;
        if (s.matches(".* (בעבודה|לעבודה|במשרד)$")) return WORK;
        return 0;
    }

    /** הבקשה בלי סוג המספר. */
    static String withoutType(String s) {
        return s.replaceFirst(" (ה|ב|ל|לה)?(נייד|סלולרי|סלולארי|פלאפון|פלפון)( שלו| שלה)?$", "")
                .replaceFirst(" (בבית|לבית|הביתה|ביתי|בטלפון הביתי|בקו הביתי|בעבודה|לעבודה|במשרד)$", "").trim();
    }

    /** המספר מהסוג שביקשו: לפי הסוג שבפנקס, ובלעדיו לפי הקידומת (05 = נייד, 02/03/04/08/09/07 = בית). null = אין. */
    static String numberOf(Person p, int type) {
        for (int i = 0; i < p.numbers.size(); i++) if (i < p.types.size() && p.types.get(i) == type && fits(p.numbers.get(i), type)) return p.numbers.get(i);
        if (type == WORK) return null;
        for (String n : p.numbers) if (fits(n, type)) return n;
        return null;
    }

    /** רבים שומרים נייד תחת "בית" - הקידומת קובעת. */
    private static boolean fits(String n, int type) {
        String x = n.replaceFirst("^(\\+|00)?972", "0");
        boolean mobile = x.startsWith("05");
        return type == MOBILE ? mobile || !x.startsWith("0") : type == WORK || !mobile;
    }

    static int score(String name, String q) {
        return score(name, q, new int[1]);
    }

    /** 0 = לא מתאים; 100 = זהה. weak[0] = כמה מילים רק דומות (שגיאת אות או צליל קרוב). */
    static int score(String name, String q, int[] weak) {
        if (name.equals(q)) return 100;
        String[] nw = name.split(" "), qw = q.split(" ");
        return score(nw, keys(nw), qw, keys(qw), weak);
    }

    /** nk, qk - מפתחות הצליל של המילים. */
    private static int score(String[] nw, String[] nk, String[] qw, String[] qk, int[] weak) {
        int exact = 0, fuzzy = 0;
        for (int i = 0; i < qw.length; i++) {
            String a = qw[i];
            int best = 0;
            for (int j = 0; j < nw.length; j++) {
                String b = nw[j];
                if (b.equals(a)) best = Math.max(best, 3);
                else if (b.startsWith(a) && a.length() >= 2) best = Math.max(best, 2);
                // נשמע אותו דבר ("שרה"/"סרא", "יחזקאל"/"יחזכל") - כמעט כמו התאמה מלאה
                else if (a.length() >= 2 && qk[i].length() > 0 && qk[i].equals(nk[j])) best = Math.max(best, 2);
                else if (a.length() >= 3 && (editDistance(a, b) <= 1 || HebSound.nearKeys(qk[i], nk[j]))) best = Math.max(best, 1);
            }
            if (best == 0) return 0; // כל מילה בשאילתה חייבת להתאים
            if (best >= 2) exact += best; else fuzzy++;
        }
        weak[0] = fuzzy;
        // כמה מילים, ואף אחת לא באמת בשם: שם פרטי ושם משפחה התאימו לתחנת אוטובוס ששמורה באנשי הקשר (צילום מסך, 22.12.2026)
        if (exact == 0 && qw.length > 1 && nw.length != qw.length) return 0;
        int s = 40 + exact * 10 + fuzzy * 4 - Math.max(0, nw.length - qw.length) * 3;
        return Math.max(1, Math.min(99, s));
    }

    static int editDistance(String a, String b) {
        if (Math.abs(a.length() - b.length()) > 1) return 2;
        int[] prev = new int[b.length() + 1], cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }

    /** מספר להקראה: ספרות מופרדות ברווחים, בקבוצות. */
    static String speakable(String num) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < num.length(); i++) {
            if (i > 0) sb.append(i == 3 || i == 6 ? ", " : " ");
            sb.append(num.charAt(i));
        }
        return sb.toString();
    }
}
