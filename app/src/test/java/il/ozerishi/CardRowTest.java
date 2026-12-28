package il.ozerishi;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** המראה החדש (efrul-port: design): שורות מסודרות בכרטיס, ערך בולט, ושהתשובה עצמה לא משתנה בגללם. */
public class CardRowTest {

    @Test public void rideRow() {
        CardRow r = CardRow.ride("71", "רמות", "08:05", "גבעת שאול", "הר חוצבים", "08:31");
        assertEquals(CardRow.RIDE, r.kind);
        assertTrue(r.timeline());
        assertEquals("71", r.badge);
        assertEquals("לכיוון רמות", r.title);
        assertEquals("08:05", r.time);
        assertEquals("עלייה: גבעת שאול\nירידה: הר חוצבים · 08:31", r.sub);
        assertEquals("08:05, קו 71, לכיוון רמות, עלייה: גבעת שאול,ירידה: הר חוצבים · 08:31", r.describe());
    }

    @Test public void walkAndEnd() {
        CardRow w = CardRow.walk(5, "תחנה מרכזית", null);
        assertTrue(w.timeline());
        assertEquals("הליכה 5 דקות", w.title);
        assertEquals("עד תחנה מרכזית", w.sub);
        assertNull(w.time);
        CardRow w0 = CardRow.walk(0, "", "");
        assertEquals("הליכה", w0.title);
        assertNull(w0.sub);
        CardRow e = CardRow.end("גילה", "09:10");
        assertEquals(CardRow.END, e.kind);
        assertEquals("גילה", e.title);
        assertEquals("09:10", e.time);
        assertEquals("היעד", CardRow.end(null, null).title);
    }

    /** org.json של אנדרואיד מחזיר "null" לערך חסר/ריק ב-optString - לא להציג אותו. */
    @Test public void nullStrings() {
        CardRow r = CardRow.ride("null", "null", "null", "null", null, "null");
        assertNull(r.badge);
        assertEquals("נסיעה", r.title);
        assertNull(r.time);
        assertNull(r.sub);
    }

    @Test public void departureIsListRow() {
        CardRow d = CardRow.departure("4א", "הדר", "12:40", "בעוד 3 דקות");
        assertFalse(d.timeline());
        assertEquals(CardRow.DEPARTURE, d.kind);
        assertEquals("לכיוון הדר", d.title);
        assertEquals("בעוד 3 דקות", d.time2);
        assertEquals("12:40, קו 4א, לכיוון הדר, בעוד 3 דקות", d.describe());
        assertNull(CardRow.departure("4", "", "12:40", null).title);
    }

    @Test public void heroSize() {
        assertEquals(28f, Look.heroSp("14:05"), 0f);
        assertEquals(28f, Look.heroSp("80%"), 0f);
        assertEquals(22f, Look.heroSp("כ\"ו בכסלו תשפ\"ז"), 0f);
        assertEquals(28f, Look.heroSp(null), 0f);
    }

    /** ערך בולט ושורות הם תצוגה בלבד: הטקסט, הכותרת וההקראה נשארים כמו קודם (גם במראה הקודם). */
    @Test public void heroDoesNotChangeReply() {
        Assistant.Reply r = new Assistant.Reply("השעה 14:05");
        assertNull(r.hero);
        assertTrue(r.rows.isEmpty());
        String before = r.speakText();
        r.hero("14:05", "השעה · יום רביעי");
        r.rows.add(CardRow.end("גילה", "09:10"));
        assertEquals("14:05", r.hero);
        assertEquals("השעה · יום רביעי", r.heroNote);
        assertEquals("השעה 14:05", r.text);
        assertNull(r.title);
        assertEquals(before, r.speakText());
        assertEquals(before, r.readText());
    }
}
