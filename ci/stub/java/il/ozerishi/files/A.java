package il.ozerishi.files;
public class A extends android.app.Activity {
    @Override protected void onCreate(android.os.Bundle b) { super.onCreate(b); android.content.Intent i = getIntent(); android.widget.TextView t = new android.widget.TextView(this); t.setText("STUB open=" + i.getStringExtra("open") + " text=" + i.getStringExtra("text") + " path=" + i.getStringExtra("path")); setContentView(t); }
}
