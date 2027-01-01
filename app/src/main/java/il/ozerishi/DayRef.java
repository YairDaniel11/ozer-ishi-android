package il.ozerishi;

import java.util.Calendar;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** יום שמוזכר בשאלה: "מחרתיים", "ביום שלישי", "בשבת". בלי זה "מתי השקיעה ביום ראשון" ענתה על היום. */
final class DayRef {
    private DayRef() {
    }

    static final String[] NAMES = {"ראשון", "שני", "שלישי", "רביעי", "חמישי", "שישי", "שבת"};
    private static final Pattern DAY = Pattern.compile("(?:^| )(?:[בלש]|של )?יום (ראשון|שני|שלישי|רביעי|חמישי|שישי)(?= |$)(?! של )( הבא)?|(?:^| )(?:[בל]|של )(שבת)(?= |$)(?! קודש של )( הבאה)?");

    /** כמה ימים מהיום. 0 = היום, או שלא הוזכר יום. */
    static int offset(String t) {
        return offset(t, Calendar.getInstance().get(Calendar.DAY_OF_WEEK));
    }

    static int offset(String t, int today) {
        String s = " " + t + " ";
        if (s.contains("מחרתיים ")) return 2;
        if (s.contains("שלשום ")) return -2;
        if (s.contains("מחר ")) return 1;
        if (s.contains("אתמול ")) return -1;
        Matcher m = DAY.matcher(t);
        if (!m.find()) return 0;
        int d = to(m.group(1) != null ? m.group(1) : m.group(3), today);
        return d == 0 && m.group(2) != null || m.group(4) != null ? d + 7 : d;
    }

    /** מהיום עד היום הקרוב בשבוע בשם הזה. */
    static int to(String name, int today) {
        for (int i = 0; i < 7; i++) if (name.contains(NAMES[i])) return (i + 1 - today + 7) % 7;
        return 0;
    }

    /** "היום", "מחר", "ביום שלישי". */
    static String label(int offset) {
        switch (offset) {
            case 0: return "היום";
            case 1: return "מחר";
            case 2: return "מחרתיים";
            case -1: return "אתמול";
            case -2: return "שלשום";
        }
        Calendar c = Calendar.getInstance();
        c.add(Calendar.DAY_OF_MONTH, offset);
        int d = c.get(Calendar.DAY_OF_WEEK) - 1;
        return (d == 6 ? "בשבת" : "ביום " + NAMES[d]) + " (" + c.get(Calendar.DAY_OF_MONTH) + "/" + (c.get(Calendar.MONTH) + 1) + ")";
    }
}
