package com.example.poi;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.TextView;
import android.widget.Toast;

/** כרטיס העסק. נפתח מהעוזר עם il.ozerishi.action.OPEN_ITEM ו-extra בשם id (סעיף 6). */
public class PlaceActivity extends Activity {
    private TextView text;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        text = new TextView(this);
        text.setTextSize(22);
        text.setGravity(Gravity.RIGHT);
        text.setPadding(24, 24, 24, 24);
        setContentView(text);
        show(getIntent());
    }

    @Override protected void onNewIntent(Intent i) {
        super.onNewIntent(i);
        setIntent(i);
        show(i);
    }

    private void show(Intent i) {
        PoiSearch.Place p = PoiSearch.get(i == null ? null : i.getStringExtra("id"));
        if (p == null) {
            Toast.makeText(this, "המקום לא נמצא", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        StringBuilder b = new StringBuilder(p.name).append('\n').append(p.address());
        if (p.hours != null) b.append('\n').append(p.hours);
        if (p.phone != null) b.append('\n').append(p.phone);
        text.setText(b);
    }
}
