package il.ozerishi;

import org.junit.Test;

import static org.junit.Assert.*;

/** רעש רקע שהתחיל אחרי תחילת ההקשבה (יומן 21.12.2026: הקשבה של 30 שניות עד לחיצה). */
public class NoiseFloorTest {
    @Test public void steadyNoiseIsLearned() {
        NoiseFloor f = new NoiseFloor();
        double noise = 100;
        for (int i = 0; i < 20; i++) noise = f.add(i % 3 == 0 ? 300 : 5000, 5000, noise); // דיבור
        assertEquals(100, noise, 0);
        for (int i = 0; i < 40; i++) noise = f.add(600 + i % 5 * 10, 5000, noise);        // רעש קבוע
        assertEquals(600, noise, 1);
    }

    @Test public void longSpeechIsNotNoise() {
        NoiseFloor f = new NoiseFloor();
        double noise = 80;
        // דיבור רצוף בלי אף רגע שקט: הרמה הנמוכה גבוהה מרבע מהשיא - לא רעש
        for (int i = 0; i < 100; i++) noise = f.add(2000 + i % 7 * 400, 4400, noise);
        assertEquals(80, noise, 0);
        // דיבור רגיל עם רווחים שקטים
        for (int i = 0; i < 100; i++) noise = f.add(i % 12 == 0 ? 70 : 3000, 4400, noise);
        assertEquals(80, noise, 0);
    }
}
