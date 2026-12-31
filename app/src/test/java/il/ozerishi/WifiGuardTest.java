package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** מכשיר שהגרסה שלו חסמה את ה-WiFi (31.12.2026). */
public class WifiGuardTest {
    @Test public void decide() {
        int q = WifiGuard.ROW_UNKNOWN, yes = WifiGuard.ROW_YES, no = WifiGuard.ROW_NO;
        assertEquals(WifiGuard.OK, WifiGuard.decide(true, true, false, yes));
        assertEquals(WifiGuard.OK, WifiGuard.decide(true, true, false, q)); // לא ידוע: לא מנחשים
        assertEquals(WifiGuard.BLOCKED, WifiGuard.decide(true, true, false, no)); // המסך נשאר, השורה נמחקה
        assertEquals(WifiGuard.BLOCKED, WifiGuard.decide(true, false, false, yes));
        assertEquals(WifiGuard.BLOCKED, WifiGuard.decide(true, true, true, yes));
        assertEquals(WifiGuard.NONE, WifiGuard.decide(false, false, false, q));
        assertEquals(WifiGuard.NONE, WifiGuard.decide(false, true, false, no));
        assertEquals(no, WifiGuard.shown(yes, false));
        assertEquals(yes, WifiGuard.shown(yes, true));
        assertEquals(q, WifiGuard.shown(q, false));
    }

    @Test public void settingsRow() {
        List<String> l = new ArrayList<>(Arrays.asList("wireless_section header_category_wireless_networks",
                "wifi_settings com.android.settings.wifi.WifiSettings", "bluetooth_settings com.android.settings.bluetooth.BluetoothSettings",
                "sound_settings com.android.settings.SoundSettings", "display_settings com.android.settings.DisplaySettings",
                "battery_settings com.android.settings.fuelgauge.PowerUsageSummary", "about_settings com.android.settings.DeviceInfoSettings"));
        assertEquals(WifiGuard.ROW_YES, WifiGuard.find(l, true));
        l.remove(1);
        assertEquals(WifiGuard.ROW_NO, WifiGuard.find(l, true));
        assertEquals(WifiGuard.ROW_UNKNOWN, WifiGuard.find(l.subList(0, 3), true)); // לא נראה כמו רשימת ההגדרות
        assertEquals(WifiGuard.ROW_UNKNOWN, WifiGuard.find(new ArrayList<String>(), true));
        assertEquals(WifiGuard.ROW_YES, WifiGuard.find(Arrays.asList("internet_settings", "mobile_network_list"), false));
        assertEquals(WifiGuard.ROW_NO, WifiGuard.find(Arrays.asList("mobile_network_list", "airplane_mode", "tether_settings"), false));
    }

    @Test public void wifiScreens() {
        assertTrue(WifiGuard.opensWifi("android.settings.WIFI_SETTINGS", null, null));
        assertTrue(WifiGuard.opensWifi("android.settings.panel.action.INTERNET_CONNECTIVITY", null, null));
        assertTrue(WifiGuard.opensWifi("android.intent.action.MAIN", "com.android.settings", "com.android.settings.Settings$WifiSettingsActivity"));
        assertFalse(WifiGuard.opensWifi("android.intent.action.MAIN", "com.android.settings", "com.android.settings.Settings$BluetoothSettingsActivity"));
        assertFalse(WifiGuard.opensWifi("android.intent.action.MAIN", "com.example.wifimap", "com.example.wifimap.Main"));
        assertFalse(WifiGuard.opensWifi(null, null, null));
    }
}
