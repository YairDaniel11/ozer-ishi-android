package il.ozerishi;

/**
 * רעש הרקע בזמן ההקשבה: העוצמה הנמוכה ביותר ב-3 השניות האחרונות. בדיבור יש תמיד רגעים שקטים בין המילים,
 * ולכן כשגם הרגע השקט ביותר חזק - זה רעש קבוע (רחוב, מאוורר) שהתחיל או התגבר אחרי תחילת ההקשבה.
 * עד 22.12.2026 הרעש עלה רק מקטעים שקטים: רעש חזק מהסף לא נחשב שקט אף פעם, וההקשבה נמשכה 30 שניות עד לחיצה.
 * טהור - נבדק ב-NoiseFloorTest.
 */
final class NoiseFloor {
    private static final int WINDOW = 30; // קטעים של 0.1 שניה

    private final double[] last = new double[WINDOW];
    private int n;

    /** קטע חדש. מחזיר את רמת הרעש: noise, או רמה גבוהה ממנו כשהרקע התגבר (לא יותר מרבע משיא הדיבור). */
    double add(double rms, double peak, double noise) {
        last[n++ % WINDOW] = rms;
        if (n < WINDOW) return noise;
        double min = last[0];
        for (double x : last) min = Math.min(min, x);
        return min > noise && min <= peak * 0.25 ? min : noise;
    }
}
