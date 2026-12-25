package il.ozerishi;

import android.text.Spannable;
import android.text.SpannableString;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** הדגשה בצהוב של המילים שחיפשו, גם עם אותיות שימוש ("משה" - "ומשה"). */
final class Marks {
    private Marks() {
    }

    private static final int YELLOW = 0xFFFFEB3B, INK = 0xFF1B1B1B;

    /** הקטעים {מהתו, עד התו} ב-s מהתו from. מילים שמחוברות במקף נבדקות אחת אחת. */
    static List<int[]> spots(String s, String query, int from) {
        Set<String> want = new HashSet<>();
        for (String w : SeforimRef.norm(query).split(" ")) if (w.length() > 0) want.addAll(SeforimRef.forms(w));
        List<int[]> out = new ArrayList<>();
        int i = Math.max(0, from), n = s.length();
        while (i < n) {
            while (i < n && gap(s.charAt(i))) i++;
            int e = i;
            while (e < n && !gap(s.charAt(e))) e++;
            // בלי הפיסוק שמסביב למילה
            int a = i, b = e;
            while (a < b && SeforimRef.norm(s.substring(a, a + 1)).length() == 0) a++;
            while (b > a && ".,:;!?()[]{}\"'…".indexOf(s.charAt(b - 1)) >= 0) b--;
            if (b > a && want.contains(SeforimRef.norm(s.substring(a, b)))) out.add(new int[]{a, b});
            i = e;
        }
        return out;
    }

    private static boolean gap(char c) {
        return Character.isWhitespace(c) || c == '\u05BE' || c == '-' || c == '\u2013';
    }

    static CharSequence words(String s, String query, int from) {
        if (query == null || query.length() == 0) return s;
        SpannableString out = new SpannableString(s);
        for (int[] x : spots(s, query, from)) {
            out.setSpan(new BackgroundColorSpan(YELLOW), x[0], x[1], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            out.setSpan(new ForegroundColorSpan(INK), x[0], x[1], Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }
}
