package il.ozerishi;

import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.ContextWrapper;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Context לבדיקות JVM ("מבחן העוזר"): העדפות בזיכרון, תיקיית קבצים זמנית, הרשאות מאושרות,
 * ו-null בכל שאר השירותים (אין ContentResolver, אין PackageManager, אין שירותי מערכת).
 * יורש מ-ContextWrapper עם בסיס null: כל מתודה שלא נדרסה כאן - ב-CI (android.jar עם returnDefaultValues)
 * מחזירה ערך ברירת מחדל, ובבדיקה המקומית (android-all אמיתי) זורקת NullPointerException - והמבחן תופס.
 */
final class CorpusContext extends ContextWrapper {
    final File dir;
    private final Map<String, Prefs> prefs = new HashMap<>();
    /** פעולות שהעוזר הפעיל בעצמו (startActivity/sendBroadcast/startService) - כמו "fx" במבחן של המקור. */
    final List<String> fx = new ArrayList<>();

    CorpusContext(File dir) {
        super(null);
        this.dir = dir;
        dir.mkdirs();
    }

    @Override public Context getApplicationContext() { return this; }
    @Override public Context getBaseContext() { return this; }
    @Override public String getPackageName() { return "il.ozerishi"; }
    @Override public String getOpPackageName() { return "il.ozerishi"; }
    @Override public File getFilesDir() { return sub("files"); }
    @Override public File getCacheDir() { return sub("cache"); }
    @Override public File getNoBackupFilesDir() { return sub("nobackup"); }
    @Override public File getExternalCacheDir() { return sub("extcache"); }
    @Override public File getExternalFilesDir(String type) { return sub("ext"); }
    @Override public File[] getExternalFilesDirs(String type) { return new File[]{sub("ext")}; }
    @Override public File getDir(String name, int mode) { return sub("app_" + name); }
    @Override public File getDatabasePath(String name) { return new File(sub("db"), name); }
    @Override public File getFileStreamPath(String name) { return new File(getFilesDir(), name); }
    @Override public Object getSystemService(String name) { return null; }
    @Override public android.content.ContentResolver getContentResolver() { return null; }
    @Override public PackageManager getPackageManager() { return null; }
    @Override public int checkCallingOrSelfPermission(String p) { return PackageManager.PERMISSION_GRANTED; }
    @Override public int checkSelfPermission(String p) { return PackageManager.PERMISSION_GRANTED; }
    @Override public int checkPermission(String p, int pid, int uid) { return PackageManager.PERMISSION_GRANTED; }
    @Override public int checkCallingPermission(String p) { return PackageManager.PERMISSION_GRANTED; }

    @Override public void startActivity(Intent i) { fx.add("activity"); }
    @Override public void sendBroadcast(Intent i) { fx.add("broadcast"); }
    @Override public ComponentName startService(Intent i) { fx.add("service"); return null; }
    @Override public Intent registerReceiver(BroadcastReceiver r, IntentFilter f) { return null; }
    @Override public void unregisterReceiver(BroadcastReceiver r) {}

    @Override
    public SharedPreferences getSharedPreferences(String name, int mode) {
        Prefs p = prefs.get(name);
        if (p == null) {
            p = new Prefs();
            prefs.put(name, p);
        }
        return p;
    }

    private File sub(String name) {
        File f = new File(dir, name);
        f.mkdirs();
        return f;
    }

    /** SharedPreferences בזיכרון (ממשק בלבד - עובד זהה ב-CI ובבדיקה המקומית). */
    static final class Prefs implements SharedPreferences {
        final Map<String, Object> map = new HashMap<>();

        @Override public Map<String, ?> getAll() { return new HashMap<>(map); }
        @Override public String getString(String k, String d) { Object v = map.get(k); return v instanceof String ? (String) v : d; }
        @SuppressWarnings("unchecked")
        @Override public Set<String> getStringSet(String k, Set<String> d) { Object v = map.get(k); return v instanceof Set ? (Set<String>) v : d; }
        @Override public int getInt(String k, int d) { Object v = map.get(k); return v instanceof Integer ? (Integer) v : d; }
        @Override public long getLong(String k, long d) { Object v = map.get(k); return v instanceof Long ? (Long) v : d; }
        @Override public float getFloat(String k, float d) { Object v = map.get(k); return v instanceof Float ? (Float) v : d; }
        @Override public boolean getBoolean(String k, boolean d) { Object v = map.get(k); return v instanceof Boolean ? (Boolean) v : d; }
        @Override public boolean contains(String k) { return map.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}

        @Override
        public Editor edit() {
            return new Editor() {
                final Map<String, Object> put = new HashMap<>();
                final Set<String> del = new HashSet<>();
                boolean clear;

                @Override public Editor putString(String k, String v) { put.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { put.put(k, v == null ? null : new HashSet<>(v)); return this; }
                @Override public Editor putInt(String k, int v) { put.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { put.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { put.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { put.put(k, v); return this; }
                @Override public Editor remove(String k) { del.add(k); return this; }
                @Override public Editor clear() { clear = true; return this; }
                @Override public void apply() { commit(); }

                @Override
                public boolean commit() {
                    if (clear) map.clear();
                    for (String k : del) map.remove(k);
                    for (Map.Entry<String, Object> e : put.entrySet()) {
                        if (e.getValue() == null) map.remove(e.getKey());
                        else map.put(e.getKey(), e.getValue());
                    }
                    return true;
                }
            };
        }
    }
}
