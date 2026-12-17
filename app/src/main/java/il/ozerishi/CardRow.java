// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/core/Row.java
package il.ozerishi;

import java.util.ArrayList;
import java.util.List;

/**
 * שורה מסודרת בכרטיס תשובה (המראה החדש) - במקום פסקה ארוכה: קטע נסיעה או הליכה במסלול, יציאה מתחנה.
 * שורות של מסלול (נסיעה, הליכה, יעד) מוצגות כציר זמן אנכי (RailView), והשאר כרשימה.
 * הטקסט המלא נשאר ב-Reply.text (להעתקה, לשיתוף, להקראה ולמראה הקודם); השורות הן רק תצוגה.
 * Java טהור (בלי אנדרואיד) - נבדק ב-CardRowTest.
 */
final class CardRow {
    /** קטע נסיעה במסלול: badge = הקו, time = שעת העלייה. */
    static final String RIDE = "ride";
    /** קטע הליכה במסלול. */
    static final String WALK = "walk";
    /** סוף המסלול: title = היעד, time = שעת ההגעה. */
    static final String END = "end";
    /** יציאה מתחנה: badge = הקו, title = הכיוון, time = השעה, time2 = בעוד כמה זמן. */
    static final String DEPARTURE = "dep";
    /** שורה כללית ברשימה. */
    static final String ITEM = "item";

    final String kind;
    /** מספר הקו (תג בולט בתחילת השורה). */
    String badge;
    String title;
    /** שורה משנית (אפשר כמה, מופרדות ב-\n). */
    String sub;
    /** הערך בצד השורה (או בעמודת השעה בציר הזמן). */
    String time;
    /** מתחת לערך שבצד ("בעוד 4 דקות"). */
    String time2;

    CardRow(String kind, String title) {
        this.kind = kind;
        this.title = empty(title) ? null : title;
    }

    CardRow badge(String b) { badge = empty(b) ? null : b; return this; }
    CardRow sub(String s) { sub = empty(s) ? null : s; return this; }
    CardRow time(String t) { time = empty(t) ? null : t; return this; }
    CardRow time2(String t) { time2 = empty(t) ? null : t; return this; }

    /** שורה של ציר זמן (מסלול) ולא של רשימה. */
    boolean timeline() {
        return RIDE.equals(kind) || WALK.equals(kind) || END.equals(kind);
    }

    // ---------- בניית שורות (לכלי התחבורה) ----------

    /** קטע נסיעה: "לכיוון ...", ומתחת עלייה/ירידה. */
    static CardRow ride(String line, String headsign, String departure, String from, String to, String arrival) {
        StringBuilder sub = new StringBuilder();
        if (!empty(from)) sub.append("עלייה: ").append(from);
        if (!empty(to)) {
            if (sub.length() > 0) sub.append('\n');
            sub.append("ירידה: ").append(to);
            if (!empty(arrival)) sub.append(" · ").append(arrival);
        }
        String title = empty(headsign) ? "נסיעה" : "לכיוון " + headsign;
        return new CardRow(RIDE, title).badge(line).time(departure).sub(sub.toString());
    }

    /** קטע הליכה: "הליכה 5 דקות", ומתחת לאן. */
    static CardRow walk(int minutes, String to, String departure) {
        String title = "הליכה" + (minutes > 0 ? " " + minutes + " דקות" : "");
        return new CardRow(WALK, title).time(departure).sub(empty(to) ? null : "עד " + to);
    }

    /** סוף המסלול. */
    static CardRow end(String place, String arrival) {
        return new CardRow(END, empty(place) ? "היעד" : place).time(arrival);
    }

    /** יציאה מתחנה. */
    static CardRow departure(String line, String headsign, String time, String in) {
        return new CardRow(DEPARTURE, empty(headsign) ? null : "לכיוון " + headsign).badge(line).time(time).time2(in);
    }

    /** מה שקורא המסך אומר על השורה ("8:05, קו 71, לכיוון רמות, עלייה: ..."). */
    String describe() {
        List<String> parts = new ArrayList<>();
        if (time != null) parts.add(time);
        if (badge != null) parts.add("קו " + badge);
        if (title != null) parts.add(title);
        if (sub != null) parts.add(sub.replace('\n', ','));
        if (time2 != null) parts.add(time2);
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(p);
        }
        return sb.toString();
    }

    @Override public String toString() {
        return kind + ":" + describe();
    }

    private static boolean empty(String s) {
        return s == null || s.length() == 0 || "null".equals(s);
    }
}
