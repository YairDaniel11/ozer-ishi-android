package il.ozerishi;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** תזכורות שנתיות עבריות (יום זיכרון, יום הולדת): המופעים בשנה, כלל אדר וכלל יום ל'. */
public class YearlyTest {

    // תשפ"ז (5787) מעוברת, תשפ"ו (5786) פשוטה
    @Test public void leapYears() {
        assertTrue(HebDate.isLeap(5787));
        assertTrue(!HebDate.isLeap(5786));
    }

    @Test public void plainDate() {
        long[] r = Reminders.yearlyRds(5, 10, 5787, 0, 0); // י' בשבט
        assertArrayEquals(new long[]{HebDate.rdOf(5787, 5, 10)}, r);
        // ניסן: חודש 8 בשנה מעוברת, 7 בפשוטה
        assertArrayEquals(new long[]{HebDate.rdOf(5787, 8, 1)}, Reminders.yearlyRds(DateTalk.NISAN, 1, 5787, 0, 0));
        assertArrayEquals(new long[]{HebDate.rdOf(5786, 7, 1)}, Reminders.yearlyRds(DateTalk.NISAN, 1, 5786, 0, 0));
    }

    @Test public void adarRule() {
        // שנה פשוטה: אדר אחד בכל כלל
        for (int rule = 0; rule < 3; rule++) {
            assertArrayEquals(new long[]{HebDate.rdOf(5786, 6, 7)}, Reminders.yearlyRds(DateTalk.ADAR, 7, 5786, rule, 0));
        }
        // שנה מעוברת: 0 = שניהם, 1 = אדר א', 2 = אדר ב'
        assertArrayEquals(new long[]{HebDate.rdOf(5787, 6, 7), HebDate.rdOf(5787, 7, 7)}, Reminders.yearlyRds(DateTalk.ADAR, 7, 5787, 0, 0));
        assertArrayEquals(new long[]{HebDate.rdOf(5787, 6, 7)}, Reminders.yearlyRds(DateTalk.ADAR, 7, 5787, 1, 0));
        assertArrayEquals(new long[]{HebDate.rdOf(5787, 7, 7)}, Reminders.yearlyRds(DateTalk.ADAR, 7, 5787, 2, 0));
        // אדר ב' שנאמר במפורש - לא תלוי בכלל
        assertArrayEquals(new long[]{HebDate.rdOf(5787, 7, 7)}, Reminders.yearlyRds(DateTalk.ADAR2, 7, 5787, 1, 0));
    }

    @Test public void day30() {
        int y = 5780;
        while (HebDate.daysInMonth(y, 3) != 29) y++; // שנה שכסלו בה חסר
        long last = HebDate.rdOf(y, 3, 29);
        assertArrayEquals(new long[]{last, last + 1}, Reminders.yearlyRds(3, 30, y, 0, 0));
        assertArrayEquals(new long[]{last}, Reminders.yearlyRds(3, 30, y, 0, 1));
        assertArrayEquals(new long[]{last + 1}, Reminders.yearlyRds(3, 30, y, 0, 2));
        // א' שאחרי כ"ט כסלו = א' טבת
        assertEquals(HebDate.rdOf(y, 4, 1), last + 1);
        int full = 5780;
        while (HebDate.daysInMonth(full, 3) != 30) full++;
        assertArrayEquals(new long[]{HebDate.rdOf(full, 3, 30)}, Reminders.yearlyRds(3, 30, full, 0, 0));
    }

    @Test public void ruleFormat() {
        String r = Reminders.yearlyRule(DateTalk.ADAR1, 14, "09:00");
        assertEquals("Y51.14@09:00", r);
        assertArrayEquals(new int[]{DateTalk.ADAR1, 14}, Reminders.yearly("Y51.14"));
        assertNull(Reminders.yearly("W6"));
        assertNull(Reminders.yearly("D"));
        assertEquals("אדר א'", Reminders.kindName(DateTalk.ADAR1));
        assertEquals("ניסן", Reminders.kindName(DateTalk.NISAN));
        assertEquals("כל שנה בי' בשבט ב-09:00", Reminders.ruleText(Reminders.yearlyRule(5, 10, "09:00")));
    }

    @Test public void unglue() {
        assertEquals("לאבא י' שבט", AssistantLinks.unglueDate("לאבא בי' שבט"));
        assertEquals("ליוסי כ\"ה כסלו", AssistantLinks.unglueDate("ליוסי בכ\"ה כסלו"));
        DateTalk.Heb h = DateTalk.hebrew(AssistantLinks.unglueDate("לאבא בי' שבט"));
        assertEquals(10, h.day);
        assertEquals(5, h.kind);
        assertEquals("לאבא", h.rest);
    }
}
