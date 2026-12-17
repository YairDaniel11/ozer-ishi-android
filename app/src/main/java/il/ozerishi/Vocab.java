// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/Vocab.java
package il.ozerishi;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * אוצר המילים שהכללים מכירים - הבסיס לתיקון שגיאות הקלדה ({@link TypoFix}).
 * הקובץ il/ozerishi/vocab.txt (במשאבים) נוצר אוטומטית מהמילים העבריות שבתבניות של הכללים ובקובצי הלקסיקון
 * (Suggest, Holidays, Units, Parasha, HebNum). לא לערוך ביד: VocabTest נכשל כשהקובץ לא תואם את הקוד.
 * המילים שמורות מקופלות (בלי אותיות סופיות) וממוינות - מערך אחד, חיפוש בינארי, בלי HashSet (זיכרון).
 * נטען רק בפעם הראשונה שבקשה לא הובנה.
 */
final class Vocab {
    private Vocab() {
    }

    static final String RESOURCE = "/il/ozerishi/vocab.txt";

    private static String[] words;

    /** כל המילים, מקופלות וממוינות. */
    static synchronized String[] words() {
        if (words == null) words = load();
        return words;
    }

    static boolean contains(String folded) {
        return Arrays.binarySearch(words(), folded) >= 0;
    }

    private static String[] load() {
        List<String> out = new ArrayList<>();
        InputStream in = Vocab.class.getResourceAsStream(RESOURCE);
        if (in != null) {
            try {
                BufferedReader br = new BufferedReader(new InputStreamReader(in, "UTF-8"));
                for (String line; (line = br.readLine()) != null; ) {
                    if (line.startsWith("#")) continue;
                    for (String w : line.trim().split(" ")) if (w.length() > 0) out.add(w);
                }
            } catch (java.io.IOException e) {
                // אוצר חלקי - התיקון פשוט יכיר פחות מילים
            } finally {
                try {
                    in.close();
                } catch (java.io.IOException ignored) {
                }
            }
        }
        String[] a = out.toArray(new String[0]);
        Arrays.sort(a);
        return a;
    }
}
