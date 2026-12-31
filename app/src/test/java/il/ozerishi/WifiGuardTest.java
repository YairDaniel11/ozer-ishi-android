package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** מכשיר שהגרסה שלו חסמה את ה-WiFi (31.12.2026). */
public class WifiGuardTest {
    @Test public void decide() {
        assertEquals(WifiGuard.OK, WifiGuard.decide(true, true, false));
        assertEquals(WifiGuard.BLOCKED, WifiGuard.decide(true, false, false));
        assertEquals(WifiGuard.BLOCKED, WifiGuard.decide(true, true, true));
        assertEquals(WifiGuard.NONE, WifiGuard.decide(false, false, false));
        assertEquals(WifiGuard.OK, WifiGuard.decide(false, true, false)); // יש מסך: לא חוסמים בגלל הצהרה חסרה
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
