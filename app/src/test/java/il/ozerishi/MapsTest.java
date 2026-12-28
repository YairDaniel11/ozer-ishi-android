package il.ozerishi;

import org.junit.Test;

import static org.junit.Assert.*;

public class MapsTest {
    private static Maps.Req p(String t) {
        return Maps.parse(t);
    }

    @Test
    public void navigate() {
        Maps.Req r = p("נווט לרחוב הרצל 5 בני ברק");
        assertTrue(r.navigate);
        assertEquals("רחוב הרצל 5 בני ברק", r.place);
        assertNull(r.app);
        assertEquals("לוד", p("נווט ללוד").place);
        assertEquals("הכותל", p("קח אותי אל הכותל").place);
        assertEquals("הרצל 5", p("תנווט לי לכתובת הרצל 5").place);
    }

    @Test
    public void navigateWithApp() {
        Maps.Req r = p("נווט לירושלים בויז");
        assertEquals("ירושלים", r.place);
        assertEquals("com.waze", r.app);
        assertEquals("app.organicmaps", p("נווט לחיפה באורגניק").app);
        assertEquals("net.osmand.plus", p("נווט לחיפה עם אוסמאנד").app);
    }

    @Test
    public void navigateNoPlace() {
        assertEquals("", p("נווט").place);
        assertEquals("", p("נווט הביתה").place);
    }

    @Test
    public void show() {
        Maps.Req r = p("תראה במפה את לוד");
        assertFalse(r.navigate);
        assertEquals("לוד", r.place);
        assertEquals("רחוב רבי עקיבא", p("חפש ברחוב רבי עקיבא במפה").place.replaceFirst("^ב", ""));
        assertEquals("הכותל", p("איפה נמצא הכותל במפה").place);
        assertEquals("ירושלים", p("מפה של ירושלים").place);
    }

    @Test
    public void notMaps() {
        assertNull(p("מה השעה"));
        assertNull(p("פתח את המצלמה"));
        assertNull(p("תראה לי את ההודעות"));
        assertNull(p("מפת אוטובוסים בירושלים"));
        assertNull(p("איך מגיעים לבני ברק"));
    }
}
