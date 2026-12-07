package il.ozerishi;

import android.content.ContentUris;
import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.CalendarContract;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** קריאת אירועים מלוח השנה של המכשיר (CalendarContract). אם אין ספק לוח שנה - מחזיר null. */
final class PhoneCalendar {
    private PhoneCalendar() {}

    static final class Event {
        final String title;
        final long begin;
        final boolean allDay;

        Event(String t, long b, boolean a) {
            title = t;
            begin = b;
            allDay = a;
        }

        String time() {
            return allDay ? "כל היום" : new SimpleDateFormat("HH:mm", Locale.ROOT).format(new Date(begin));
        }

        String day() {
            return new SimpleDateFormat("d/M", Locale.ROOT).format(new Date(begin));
        }
    }

    /** אירועים בין from ל-to (מילישניות), לפי הסדר. null = אין לוח שנה במכשיר. זורק SecurityException בלי הרשאה. */
    static List<Event> between(Context c, long from, long to) {
        Uri.Builder b = CalendarContract.Instances.CONTENT_URI.buildUpon();
        ContentUris.appendId(b, from);
        ContentUris.appendId(b, to);
        Cursor cur;
        try {
            cur = c.getContentResolver().query(b.build(),
                    new String[]{CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.ALL_DAY},
                    null, null, CalendarContract.Instances.BEGIN + " ASC");
        } catch (SecurityException e) {
            throw e;
        } catch (Throwable t) {
            return null;
        }
        if (cur == null) return null;
        List<Event> out = new ArrayList<>();
        try {
            while (cur.moveToNext() && out.size() < 30) {
                String title = cur.getString(0);
                if (title == null || title.trim().length() == 0) title = "(בלי כותרת)";
                long begin = cur.getLong(1);
                boolean allDay = cur.getInt(2) != 0;
                if (allDay) {
                    // אירועי "כל היום" שמורים ב-UTC; מתקנים לתאריך המקומי
                    begin -= java.util.TimeZone.getDefault().getOffset(begin);
                }
                out.add(new Event(title.trim(), begin, allDay));
            }
        } finally {
            cur.close();
        }
        return out;
    }

    /** תחילת היום (00:00) בעוד days ימים. */
    static long dayStart(int days) {
        Calendar c = Calendar.getInstance();
        c.set(Calendar.HOUR_OF_DAY, 0);
        c.set(Calendar.MINUTE, 0);
        c.set(Calendar.SECOND, 0);
        c.set(Calendar.MILLISECOND, 0);
        c.add(Calendar.DAY_OF_MONTH, days);
        return c.getTimeInMillis();
    }
}
