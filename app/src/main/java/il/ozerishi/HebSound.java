package il.ozerishi;

import il.ozerishi.zim.HebText;

/**
 * השוואה "לפי הצליל" של מילים בעברית, לשמות ולפקודות שנאמרו בקול: מודל ההכתבה כותב לפי מה שנשמע,
 * ולכן מתבלבל בין אותיות שנשמעות אותו דבר. מפתח הצליל מאחד:
 * ט/ת, כ/ח/ק, א/ע/ה, ס/ש, ב/ו, ומשמיט ו/י/א/ע/ה שאינן בתחילת המילה (אמות קריאה, "אבי"/"אווי").
 * וו כפולה באמצע מילה היא עיצור (ו) ונשארת.
 */
final class HebSound {
    private HebSound() { }

    /** מפתח הצליל של מילה (או ביטוי - רווחים נשמרים). */
    static String key(String word) {
        String w = HebText.fold(word == null ? "" : word);
        StringBuilder sb = new StringBuilder(w.length());
        boolean start = true;
        for (int i = 0; i < w.length(); i++) {
            char c = w.charAt(i);
            if (c == ' ') {
                sb.append(' ');
                start = true;
                continue;
            }
            if (!start) {
                if (c == 'ו' && i + 1 < w.length() && w.charAt(i + 1) == 'ו') {
                    sb.append('ו'); // וו = עיצור
                    i++;
                    continue;
                }
                if (c == 'ו' || c == 'י' || c == 'א' || c == 'ע' || c == 'ה') continue;
            }
            start = false;
            sb.append(cls(c));
        }
        return sb.toString();
    }

    static char cls(char c) {
        switch (c) {
            case 'ט': return 'ת';
            case 'ח': case 'ק': return 'כ';
            case 'ע': case 'ה': return 'א';
            case 'ס': return 'ש';
            case 'ב': return 'ו';
            default: return c;
        }
    }

    /** נשמעות אותו דבר (מפתח צליל זהה, ולא ריק). */
    static boolean same(String a, String b) {
        String ka = key(a);
        return ka.length() > 0 && ka.equals(key(b));
    }

    /** נשמעות כמעט אותו דבר: מפתחות צליל במרחק אות אחת (ולפחות 2 אותיות במפתח הקצר; ב-2 אותיות הקצוות זהים). */
    static boolean near(String a, String b) {
        return nearKeys(key(a), key(b));
    }

    /** כמו near, כשמפתחות הצליל כבר מחושבים. */
    static boolean nearKeys(String ka, String kb) {
        int min = Math.min(ka.length(), kb.length());
        if (min < 2) return false;
        // מפתח של 2 אותיות: אות אחת היא חצי מהשם, ולכן רק תוספת באמצע ("משה"/"מוישה") ולא "אילן"/"חזון"
        if (min == 2 && (ka.charAt(0) != kb.charAt(0) || ka.charAt(ka.length() - 1) != kb.charAt(kb.length() - 1))) return false;
        return Commands.within1(ka, kb);
    }
}
