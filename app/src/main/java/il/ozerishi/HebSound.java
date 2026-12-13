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

    private static char cls(char c) {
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

    /** נשמעות כמעט אותו דבר: מפתחות צליל במרחק אות אחת (ולפחות 2 אותיות במפתח הקצר). */
    static boolean near(String a, String b) {
        String ka = key(a), kb = key(b);
        if (Math.min(ka.length(), kb.length()) < 2) return false;
        return Commands.within1(ka, kb);
    }
}
