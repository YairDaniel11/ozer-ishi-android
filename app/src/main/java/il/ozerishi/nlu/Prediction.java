// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/nlu/IntentModel.kt (Prediction)
package il.ozerishi.nlu;

import java.util.ArrayList;
import java.util.List;

/** תוצאת הסיווג: הסתברות לכל כוונה. source = מי חישב ("lr" = המסווג הקטן). */
public final class Prediction {
    public final List<String> labels;
    public final double[] probs;
    public final String normalized;
    public final String source;
    public final int best;

    public Prediction(List<String> labels, double[] probs, String normalized, String source) {
        this.labels = labels;
        this.probs = probs;
        this.normalized = normalized;
        this.source = source;
        int b = 0;
        for (int i = 1; i < probs.length; i++) if (probs[i] > probs[b]) b = i;
        this.best = b;
    }

    public String intent() {
        return labels.get(best);
    }

    public double confidence() {
        return probs[best];
    }

    public double margin() {
        double a = Double.NEGATIVE_INFINITY, b = Double.NEGATIVE_INFINITY;
        for (double p : probs) {
            if (p > a) {
                b = a;
                a = p;
            } else if (p > b) {
                b = p;
            }
        }
        return probs.length > 1 ? a - b : a;
    }

    public double prob(String label) {
        int i = labels.indexOf(label);
        return i < 0 ? 0.0 : probs[i];
    }

    /** k הכוונות הסבירות, מהגבוהה; בשוויון - לפי הסדר במודל (כמו sortedByDescending). */
    public List<String> top(int k) {
        List<Integer> idx = new ArrayList<Integer>();
        for (int i = 0; i < probs.length; i++) {
            int pos = idx.size();
            while (pos > 0 && probs[idx.get(pos - 1)] < probs[i]) pos--;
            idx.add(pos, i);
        }
        List<String> out = new ArrayList<String>();
        for (int i = 0; i < Math.min(k, idx.size()); i++) out.add(labels.get(idx.get(i)));
        return out;
    }
}
