package il.ozerishi;

import static org.junit.Assert.assertEquals;

import java.util.Arrays;

import org.junit.Test;

/** פירוק טקסט לפריטי קניות (ShoppingList.split - סטטי, בלי קבצים). */
public class ShoppingListTest {

    @Test
    public void commas() {
        assertEquals(Arrays.asList("חלב", "ביצים", "לחם"), ShoppingList.split("חלב, ביצים, ולחם"));
        assertEquals(Arrays.asList("חלב", "גבינה צהובה"), ShoppingList.split("חלב;גבינה צהובה"));
    }

    @Test
    public void dictationWithoutCommasSplitsOnVav() {
        assertEquals(Arrays.asList("חלב", "ביצים", "לחם"), ShoppingList.split("חלב ביצים ולחם"));
        assertEquals(Arrays.asList("חלב", "לחם", "גבינה"), ShoppingList.split("חלב ולחם וגבינה"));
    }

    @Test
    public void vegam() {
        assertEquals(Arrays.asList("חלב", "לחם"), ShoppingList.split("חלב וגם לחם"));
    }

    @Test
    public void singleItems() {
        assertEquals(Arrays.asList("שני לחם"), ShoppingList.split("שני לחם"));
        assertEquals(Arrays.asList("ורדים"), ShoppingList.split("ורדים"));
        assertEquals(Arrays.asList("חלב"), ShoppingList.split("  חלב  "));
    }
}
