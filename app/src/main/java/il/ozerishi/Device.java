package il.ozerishi;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.SurfaceTexture;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Build;
import android.telephony.SmsManager;

import java.util.ArrayList;

/** פעולות על הטלפון: סוללה, פנס, מצב שקט, עוצמת קול, שליחת SMS. */
final class Device {
    private Device() { }

    // ---------- סוללה ----------

    /** [אחוז, 1 אם בטעינה]. null אם לא ידוע. */
    static int[] battery(Context c) {
        Intent b = c.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        if (b == null) return null;
        int level = b.getIntExtra(BatteryManager.EXTRA_LEVEL, -1), scale = b.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
        if (level < 0 || scale <= 0) return null;
        int st = b.getIntExtra(BatteryManager.EXTRA_STATUS, -1);
        boolean charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL;
        return new int[]{Math.round(level * 100f / scale), charging ? 1 : 0};
    }

    // ---------- פנס ----------

    @SuppressWarnings("deprecation")
    private static android.hardware.Camera camera;
    private static boolean torchOn;

    static boolean torchIsOn() { return torchOn; }

    /** מדליק/מכבה את הפנס. מחזיר null בהצלחה, או הודעת שגיאה. */
    @SuppressWarnings("deprecation")
    static synchronized String torch(Context c, boolean on) {
        if (!c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)) {
            // מכשירים בלי מצלמה (כמו Qin 1s+) - לפעמים הנורה נגישה ישירות דרך sysfs
            if (sysfsTorch(on)) {
                torchOn = on;
                return null;
            }
            return "אין פנס במכשיר הזה.";
        }
        try {
            if (Build.VERSION.SDK_INT >= 23) {
                android.hardware.camera2.CameraManager cm =
                        (android.hardware.camera2.CameraManager) c.getSystemService(Context.CAMERA_SERVICE);
                for (String id : cm.getCameraIdList()) {
                    Boolean f = cm.getCameraCharacteristics(id).get(android.hardware.camera2.CameraCharacteristics.FLASH_INFO_AVAILABLE);
                    if (f != null && f) {
                        cm.setTorchMode(id, on);
                        torchOn = on;
                        return null;
                    }
                }
                return "לא נמצא פנס.";
            }
            if (camera == null && android.hardware.Camera.getNumberOfCameras() == 0) {
                // יש נורה אבל אין מצלמה (Qin 1s+): אין דרך דרך Camera
                if (sysfsTorch(on)) {
                    torchOn = on;
                    return null;
                }
                return "אין פנס במכשיר הזה.";
            }
            if (on) {
                if (camera == null) {
                    camera = android.hardware.Camera.open();
                    android.hardware.Camera.Parameters p = camera.getParameters();
                    if (p.getSupportedFlashModes() == null
                            || !p.getSupportedFlashModes().contains(android.hardware.Camera.Parameters.FLASH_MODE_TORCH)) {
                        camera.release();
                        camera = null;
                        return "המצלמה לא תומכת במצב פנס.";
                    }
                    p.setFlashMode(android.hardware.Camera.Parameters.FLASH_MODE_TORCH);
                    camera.setParameters(p);
                    // חלק מהמכשירים מדליקים את הפנס רק כשהתצוגה המקדימה פעילה
                    camera.setPreviewTexture(new SurfaceTexture(0));
                    camera.startPreview();
                }
            } else if (camera != null) {
                try { camera.stopPreview(); } catch (Throwable ignored) { }
                camera.release();
                camera = null;
            }
            torchOn = on;
            return null;
        } catch (Throwable t) {
            if (camera != null) {
                try { camera.release(); } catch (Throwable ignored) { }
                camera = null;
            }
            torchOn = false;
            return "לא הצלחתי להפעיל את הפנס (אולי המצלמה תפוסה או שאין הרשאה).";
        }
    }

    private static final String[] LED_PATHS = {
            "/sys/class/leds/flashlight/brightness", "/sys/class/leds/torch-light/brightness",
            "/sys/class/leds/torch/brightness", "/sys/class/leds/led:flash_torch/brightness",
            "/sys/class/leds/led:torch_0/brightness", "/sys/class/leds/torch-light0/brightness",
    };

    /** ניסיון לכתוב ישירות לנורה. ברוב המכשירים אין הרשאה - ואז מחזיר false. */
    private static boolean sysfsTorch(boolean on) {
        for (String p : LED_PATHS) {
            java.io.File f = new java.io.File(p);
            if (!f.exists() || !f.canWrite()) continue;
            java.io.FileOutputStream o = null;
            try {
                o = new java.io.FileOutputStream(f);
                o.write((on ? "255" : "0").getBytes());
                return true;
            } catch (Throwable ignored) {
            } finally {
                if (o != null) try { o.close(); } catch (Throwable ignored) { }
            }
        }
        return false;
    }

    // ---------- צלצול ועוצמה ----------

    /** RINGER_MODE_SILENT / VIBRATE / NORMAL. מחזיר null בהצלחה, "dnd" אם צריך גישה ל"נא לא להפריע", או שגיאה. */
    static String ringer(Context c, int mode) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        if (Build.VERSION.SDK_INT >= 24) {
            NotificationManager nm = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null && !nm.isNotificationPolicyAccessGranted()
                    && (mode == AudioManager.RINGER_MODE_SILENT || am.getRingerMode() == AudioManager.RINGER_MODE_SILENT)) {
                return "dnd";
            }
        }
        try {
            am.setRingerMode(mode);
            return null;
        } catch (SecurityException e) {
            return "dnd";
        } catch (Throwable t) {
            return "לא הצלחתי לשנות את מצב הצלצול.";
        }
    }

    /** משנה עוצמה (dir: 1 הגבר, -1 הנמך, 2 מקסימום). מחזיר את האחוז החדש. */
    static int volume(Context c, int stream, int dir) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int max = am.getStreamMaxVolume(stream);
        int cur = am.getStreamVolume(stream);
        int step = Math.max(1, max / 5);
        int v = dir == 2 ? max : Math.max(0, Math.min(max, cur + dir * step));
        try {
            am.setStreamVolume(stream, v, AudioManager.FLAG_SHOW_UI);
        } catch (SecurityException ignored) {
            // שינוי עוצמת הצלצול במצב "נא לא להפריע"
        }
        return max > 0 ? Math.round(am.getStreamVolume(stream) * 100f / max) : 0;
    }

    /** efrul-port: skills - עוצמה באחוזים (0-100). מחזיר את האחוז שנקבע בפועל. */
    static int volumeSet(Context c, int stream, int pct) {
        AudioManager am = (AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
        int max = am.getStreamMaxVolume(stream);
        int v = Math.max(0, Math.min(max, Math.round(max * Math.max(0, Math.min(100, pct)) / 100f)));
        if (pct > 0 && v == 0) v = 1;
        try {
            am.setStreamVolume(stream, v, AudioManager.FLAG_SHOW_UI);
        } catch (SecurityException ignored) {
            // שינוי עוצמת הצלצול במצב "נא לא להפריע"
        }
        return max > 0 ? Math.round(am.getStreamVolume(stream) * 100f / max) : 0;
    }

    /** efrul-port: skills - בהירות המסך באחוזים (מכבה בהירות אוטומטית). -1 = אין הרשאה לשנות הגדרות. */
    static int brightness(Context c, int pct, int dir) {
        android.content.ContentResolver cr = c.getContentResolver();
        if (android.os.Build.VERSION.SDK_INT >= 23 && !android.provider.Settings.System.canWrite(c)) return -1;
        try {
            int cur = android.provider.Settings.System.getInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS, 128);
            int v = dir == 0 ? Math.round(255 * Math.max(0, Math.min(100, pct)) / 100f) : cur + dir * 51;
            v = Math.max(10, Math.min(255, v));
            android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE,
                    android.provider.Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL);
            android.provider.Settings.System.putInt(cr, android.provider.Settings.System.SCREEN_BRIGHTNESS, v);
            return Math.round(v * 100f / 255);
        } catch (Throwable t) {
            return -1;
        }
    }

    // ---------- SMS ----------

    static boolean canSendSms(Context c) {
        return c.checkCallingOrSelfPermission(android.Manifest.permission.SEND_SMS) == PackageManager.PERMISSION_GRANTED
                && c.getPackageManager().hasSystemFeature(PackageManager.FEATURE_TELEPHONY);
    }

    /** שולח (מחולק לחלקים אם ארוך). זורק חריגה בכישלון. */
    static void sendSms(String number, String text) {
        SmsManager sms = SmsManager.getDefault();
        ArrayList<String> parts = sms.divideMessage(text);
        if (parts.size() > 1) sms.sendMultipartTextMessage(number, null, parts, null, null);
        else sms.sendTextMessage(number, null, text, null, null);
    }
}
