// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/nlu/SlotExtractor.kt (SlotResult)
package il.ozerishi.nlu;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** ערכי המשבצות (מחרוזות; בוליאני = "true") וקריאות חלופיות, למשל תחנה עם ה' ובלי. */
public final class SlotResult {
    public final LinkedHashMap<String, String> values = new LinkedHashMap<String, String>();
    public final LinkedHashMap<String, List<String>> alts = new LinkedHashMap<String, List<String>>();
    /** עובדות על הערכים שאינן משבצות, למשל time_ambiguous = "true" כשלא נאמר בוקר/ערב. */
    public final LinkedHashMap<String, String> meta = new LinkedHashMap<String, String>();

    public void set(String k, String v) {
        values.put(k, v);
    }

    public String get(String k) {
        return values.get(k);
    }

    public boolean has(String k) {
        return values.containsKey(k);
    }

    public void alt(String k, String v) {
        if (TextNorm.isBlank(v) || v.equals(values.get(k))) return;
        List<String> l = alts.get(k);
        if (l == null) {
            l = new ArrayList<String>();
            alts.put(k, l);
        }
        if (!l.contains(v)) l.add(v);
    }

    /** הערך הראשי ואחריו החלופות. */
    public List<String> candidates(String k) {
        List<String> out = new ArrayList<String>();
        String v = values.get(k);
        if (v != null) out.add(v);
        List<String> a = alts.get(k);
        if (a != null) out.addAll(a);
        return out;
    }

    /** JSON כמו SlotResult.toJson של המקור (לבדיקות ולהשוואה). */
    public String toJson() {
        StringBuilder sb = new StringBuilder("{\"slots\":{");
        boolean first = true;
        for (Map.Entry<String, String> e : values.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            q(sb, e.getKey()).append(':');
            q(sb, e.getValue());
        }
        sb.append("},\"alts\":{");
        first = true;
        for (Map.Entry<String, List<String>> e : alts.entrySet()) {
            if (!first) sb.append(',');
            first = false;
            q(sb, e.getKey()).append(":[");
            for (int i = 0; i < e.getValue().size(); i++) {
                if (i > 0) sb.append(',');
                q(sb, e.getValue().get(i));
            }
            sb.append(']');
        }
        sb.append('}');
        if (!meta.isEmpty()) {
            sb.append(",\"meta\":{");
            first = true;
            for (Map.Entry<String, String> e : meta.entrySet()) {
                if (!first) sb.append(',');
                first = false;
                q(sb, e.getKey()).append(':');
                q(sb, e.getValue());
            }
            sb.append('}');
        }
        return sb.append('}').toString();
    }

    private static StringBuilder q(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"' || c == '\\') sb.append('\\');
            sb.append(c);
        }
        return sb.append('"');
    }

    @Override
    public String toString() {
        return values.toString();
    }
}
