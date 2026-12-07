package il.ozerishi;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.widget.RemoteViews;

/** ווידג'ט במסך הבית: לחיצה על הטקסט פותחת להקלדה, על המיקרופון - פותחת ומתחילה להקשיב. */
public class Widget extends AppWidgetProvider {
    static final String ACTION_LISTEN = "il.ozerishi.LISTEN";
    static final String ACTION_TYPE = "il.ozerishi.TYPE";

    @Override
    public void onUpdate(Context c, AppWidgetManager mgr, int[] ids) {
        RemoteViews v = new RemoteViews(c.getPackageName(), R.layout.widget);
        v.setOnClickPendingIntent(R.id.widget_type, open(c, ACTION_TYPE, 1));
        v.setOnClickPendingIntent(R.id.widget_mic, open(c, ACTION_LISTEN, 2));
        for (int id : ids) mgr.updateAppWidget(id, v);
    }

    private static PendingIntent open(Context c, String action, int code) {
        Intent i = new Intent(c, MainActivity.class);
        i.setAction(action);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) flags |= PendingIntent.FLAG_IMMUTABLE;
        return PendingIntent.getActivity(c, code, i, flags);
    }
}
