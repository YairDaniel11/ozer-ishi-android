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
        int score;

        Person(String n) {
            name = n;
        }
    }

    /** efrul-port: corpus - אנשי קשר מדומים ({שם, מספר}) לבדיקות JVM ("מבחן העוזר"). null באפליקציה. */
    static String[][] testPeople;

    /** עד max תוצאות, הטובות קודם. זורק SecurityException אם אין הרשאה. */
    static List<Person> find(Context c, String query, int max) {
        String q = norm(query);
        List<Person> out = new ArrayList<>();
        if (q.length() == 0) return out;
        Map<String, Person> byName = new LinkedHashMap<>();
        String[][] fake = testPeople; // efrul-port: corpus
        ContentResolver cr = c.getContentResolver();
        Cursor cur = fake != null ? null : cr.query(ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER},
                null, null, null);
        if (cur == null && fake == null) return out;
        try {
            for (int i = 0; fake != null ? i < fake.length : cur.moveToNext(); i++) {
                String name = fake != null ? fake[i][0] : cur.getString(0), num = fake != null ? fake[i][1] : cur.getString(1);
                if (name == null || num == null) continue;
                int s = score(norm(name), q);
                if (s <= 0) continue;
                Person p = byName.get(name);
                if (p == null) {
                    p = new Person(name);
                    p.score = s;
                    byName.put(name, p);
                }
                String clean = num.replaceAll("[^0-9+*#]", "");
                if (!p.numbers.contains(clean)) p.numbers.add(clean);
            }
        } finally {
            if (cur != null) cur.close();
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

    static String norm(String s) {
        return HebText.fold(s).replaceAll("[^\\p{L}\\p{N} ]", " ").replaceAll("\\s+", " ").trim();
    }

    /** 0 = לא מתאים; 100 = זהה. */
    static int score(String name, String q) {
        if (name.equals(q)) return 100;
        String[] nw = name.split(" "), qw = q.split(" ");
        int exact = 0, fuzzy = 0;
        for (String a : qw) {
            int best = 0;
            for (String b : nw) {
                if (b.equals(a)) best = Math.max(best, 3);
                else if (b.startsWith(a) && a.length() >= 2) best = Math.max(best, 2);
                // נשמע אותו דבר ("שרה"/"סרא", "יחזקאל"/"יחזכל") - כמעט כמו התאמה מלאה
                else if (a.length() >= 2 && HebSound.same(a, b)) best = Math.max(best, 2);
                else if (a.length() >= 3 && (editDistance(a, b) <= 1 || HebSound.near(a, b))) best = Math.max(best, 1);
            }
            if (best == 0) return 0; // כל מילה בשאילתה חייבת להתאים
            if (best >= 2) exact += best; else fuzzy++;
        }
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
