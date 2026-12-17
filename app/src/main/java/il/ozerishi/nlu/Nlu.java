// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/nlu/Nlu.kt
package il.ozerishi.nlu;

import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * "המסווג הקטן": רגרסיה לוגיסטית על n-גרמים של אותיות (245KB, 22 כוונות, בלי ONNX) וחילוץ משבצות בכללים לפי
 * הכוונה. רץ אחרי הכללים של העוזר, לא במקומם. המודל נטען מהמשאבים (il/ozerishi/nlu/intent_v2.bin) רק בפעם
 * הראשונה שצריך אותו, ו-{@link #trim()} משחרר אותו כשחסר זיכרון (ייטען שוב כשיצטרכו).
 *
 * האימון, הנתונים והדוח - במאגר של efrul (ozer13/nlu: README.md, REPORT.md). הקובץ זהה לשם, ו-NluTest
 * מוודא שההסתברויות כאן זהות לאלה שחושבו באימון.
 */
public final class Nlu {
    private Nlu() {
    }

    public static final String MODEL_RESOURCE = "intent_v2.bin";

    public static final Set<String> TRANSIT = Collections.unmodifiableSet(new HashSet<String>(Arrays.asList(
            "GET_DEPARTURES", "FIND_ROUTE", "NEARBY_STOPS", "SEARCH_STOP", "LINE_INFO", "LINE_SCHEDULE", "TRANSIT_DIAL")));

    private static IntentModel model;
    private static final SlotExtractor EXTRACTOR = new SlotExtractor();

    /** המודל (נטען בפעם הראשונה). זורק IllegalStateException אם המשאב חסר או פגום. */
    public static synchronized IntentModel model() {
        if (model == null) {
            InputStream in = Nlu.class.getResourceAsStream(MODEL_RESOURCE);
            if (in == null) throw new IllegalStateException("missing NLU model resource " + MODEL_RESOURCE);
            try {
                model = IntentModel.load(in);
            } catch (IOException e) {
                throw new IllegalStateException("cannot read NLU model: " + e, e);
            } finally {
                try {
                    in.close();
                } catch (IOException ignored) {
                }
            }
        }
        return model;
    }

    /** האם המודל כבר בזיכרון. */
    public static synchronized boolean loaded() {
        return model != null;
    }

    /** משחרר את המודל (כמגה בזיכרון: המשקלים ועוד מילון של 7,324 n-גרמים) - בזיכרון נמוך. ייטען שוב בשימוש הבא. */
    public static synchronized void trim() {
        model = null;
    }

    private static double threshold(String key, double def) {
        Map<String, Object> t = MiniJson.obj(model().header.get("thresholds"));
        return t == null ? def : MiniJson.num(t.get(key), def);
    }

    /** סף לביצוע בלי לשאול (נקבע באימון: דיוק 97% ומעלה בתחזיות out-of-fold). */
    public static double executeAt() {
        return threshold("execute", 0.56);
    }

    /** מתחת לזה - לא להציע בכלל. */
    public static double askAt() {
        return threshold("ask", 0.2);
    }

    public static Prediction classify(String text) {
        return model().predict(text);
    }

    public static SlotResult slots(String text, String intent, Day today) {
        return EXTRACTOR.extract(text, intent, today);
    }
}
