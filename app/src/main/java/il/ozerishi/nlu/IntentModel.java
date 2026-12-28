// מקור: efrul/ozer-ishi-android ozer13/app/src/main/java/il/ozer/assistant/nlu/IntentModel.kt
package il.ozerishi.nlu;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * רגרסיה לוגיסטית רב-מחלקתית על תכונות TF-IDF של n-גרמים, משקלים int8 עם סקאלה fp32 אחת לכל מחלקה.
 *
 * מבנה הקובץ (little-endian): "HNLU", u32 גרסה, u32 אורך הכותרת, כותרת JSON (UTF-8); אחר כך לכל בלוק אוצר
 * המילים (u16 אורך בבתים + UTF-8, לפי סדר התכונות); idf כ-fp16 [F]; scale fp32 [C]; bias fp32 [C];
 * weights int8 [C][F].
 */
public final class IntentModel {
    public final List<String> labels;
    public final TextNorm.Options options;
    public final List<FeatureBlock> blocks;
    public final int nFeatures;
    private final byte[] w;
    private final float[] scale;
    private final float[] bias;
    /** הכותרת (JSON מפוענח ב-{@link MiniJson}). */
    public final Map<String, Object> header;

    private IntentModel(List<String> labels, TextNorm.Options options, List<FeatureBlock> blocks, int nFeatures,
                        byte[] w, float[] scale, float[] bias, Map<String, Object> header) {
        this.labels = labels;
        this.options = options;
        this.blocks = blocks;
        this.nFeatures = nFeatures;
        this.w = w;
        this.scale = scale;
        this.bias = bias;
        this.header = header;
    }

    /**
     * תכונות TF-IDF של n-גרמים, מחושבות בדיוק כמו TfidfVectorizer של scikit-learn (analyzer char_wb / char / word,
     * sublinear tf, נרמול l2 לכל בלוק), לאוצר מילים קבוע שיוצא מהאימון.
     */
    public static final class FeatureBlock {
        public final String analyzer;
        public final int minN, maxN;
        public final boolean sublinearTf;
        final HashMap<String, Integer> vocab;
        final float[] idf;
        public final int offset;

        FeatureBlock(String analyzer, int minN, int maxN, boolean sublinearTf, HashMap<String, Integer> vocab, float[] idf, int offset) {
            this.analyzer = analyzer;
            this.minN = minN;
            this.maxN = maxN;
            this.sublinearTf = sublinearTf;
            this.vocab = vocab;
            this.idf = idf;
            this.offset = offset;
        }

        public int size() {
            return idf.length;
        }

        interface Sink {
            void term(String t);
        }

        void forEachTerm(String text, Sink f) {
            if ("char_wb".equals(analyzer)) charWb(text, f);
            else if ("char".equals(analyzer)) chars(text, f);
            else if ("word".equals(analyzer)) word(text, f);
            else throw new IllegalStateException("unknown analyzer " + analyzer);
        }

        // sklearn _char_wb_ngrams
        private void charWb(String text, Sink f) {
            for (String w0 : text.split(" ", -1)) {
                if (w0.length() == 0) continue;
                String w = " " + w0 + " ";
                int len = w.length();
                for (int n = minN; n <= maxN; n++) {
                    int offset = 0;
                    f.term(w.substring(offset, Math.min(offset + n, len)));
                    while (offset + n < len) {
                        offset += 1;
                        f.term(w.substring(offset, offset + n));
                    }
                    if (offset == 0) break;
                }
            }
        }

        // sklearn _char_ngrams
        private void chars(String text, Sink f) {
            int len = text.length();
            int mn = minN;
            if (mn == 1) {
                for (int i = 0; i < len; i++) f.term(String.valueOf(text.charAt(i)));
                mn = 2;
            }
            for (int n = mn; n <= Math.min(maxN, len); n++) for (int i = 0; i <= len - n; i++) f.term(text.substring(i, i + n));
        }

        // sklearn token_pattern (?u)\b\w\w+\b ואחריו _word_ngrams
        private void word(String text, Sink f) {
            List<String> toks = new ArrayList<String>();
            StringBuilder sb = new StringBuilder();
            String s = text + " ";
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (Character.isLetterOrDigit(c) || c == '_') {
                    sb.append(c);
                } else {
                    if (sb.length() >= 2) toks.add(sb.toString());
                    sb.setLength(0);
                }
            }
            int mn = minN;
            if (mn == 1) {
                for (String t : toks) f.term(t);
                mn = 2;
            }
            for (int n = mn; n <= Math.min(maxN, toks.size()); n++) {
                for (int i = 0; i <= toks.size() - n; i++) f.term(TextNorm.join(toks.subList(i, i + n), " "));
            }
        }

        /** מוסיף ל-out את ערכי ה-tf-idf המנורמלים (l2, double) של הבלוק, באינדקסים הגלובליים של התכונות. */
        void featurize(String text, HashMap<Integer, Double> out) {
            final HashMap<Integer, Integer> counts = new HashMap<Integer, Integer>();
            forEachTerm(text, new Sink() {
                @Override
                public void term(String t) {
                    Integer k = vocab.get(t);
                    if (k != null) {
                        Integer c = counts.get(k);
                        counts.put(k, (c == null ? 0 : c) + 1);
                    }
                }
            });
            if (counts.isEmpty()) return;
            double norm = 0.0;
            HashMap<Integer, Double> vals = new HashMap<Integer, Double>(counts.size() * 2);
            for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
                int k = e.getKey();
                int c = e.getValue();
                double tf = sublinearTf ? 1.0 + Math.log((double) c) : (double) c;
                double v = tf * (double) idf[k];
                vals.put(k, v);
                norm += v * v;
            }
            norm = Math.sqrt(norm);
            if (norm == 0.0) return;
            for (Map.Entry<Integer, Double> e : vals.entrySet()) out.put(offset + e.getKey(), e.getValue() / norm);
        }
    }

    /** הטקסט המנורמל ותכונותיו. */
    public HashMap<Integer, Double> features(String norm) {
        HashMap<Integer, Double> x = new HashMap<Integer, Double>();
        for (FeatureBlock b : blocks) b.featurize(norm, x);
        return x;
    }

    public Prediction predict(String text) {
        String norm = TextNorm.forClassifier(text, options);
        HashMap<Integer, Double> x = features(norm);
        int c = labels.size();
        double[] logits = new double[c];
        for (int k = 0; k < c; k++) {
            double s = 0.0;
            int base = k * nFeatures;
            for (Map.Entry<Integer, Double> e : x.entrySet()) s += (double) w[base + e.getKey()] * e.getValue();
            logits[k] = (double) bias[k] + (double) scale[k] * s;
        }
        double m = c > 0 ? logits[0] : 0.0;
        for (int k = 1; k < c; k++) if (logits[k] > m) m = logits[k];
        double z = 0.0;
        double[] p = new double[c];
        for (int k = 0; k < c; k++) {
            p[k] = Math.exp(logits[k] - m);
            z += p[k];
        }
        for (int k = 0; k < c; k++) p[k] /= z;
        return new Prediction(labels, p, norm, "lr");
    }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(256 * 1024);
        byte[] buf = new byte[16 * 1024];
        int n;
        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
        return out.toByteArray();
    }

    private static void require(boolean ok, String what) {
        if (!ok) throw new IllegalArgumentException(what);
    }

    public static IntentModel load(InputStream input) throws IOException {
        byte[] bytes = readAll(input);
        ByteBuffer bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN);
        byte[] magic = new byte[4];
        bb.get(magic);
        require(new String(magic, "US-ASCII").equals("HNLU"), "not a HNLU model");
        int version = bb.getInt();
        require(version == 1, "unsupported model version " + version);
        int hlen = bb.getInt();
        byte[] hbytes = new byte[hlen];
        bb.get(hbytes);
        Map<String, Object> header = MiniJson.obj(MiniJson.parse(new String(hbytes, "UTF-8")));
        require(header != null, "bad model header");
        List<String> labels = new ArrayList<String>();
        for (Object o : MiniJson.arr(header.get("labels"))) labels.add((String) o);
        Map<String, Object> nj = MiniJson.obj(header.get("normalize"));
        TextNorm.Options options = new TextNorm.Options((Boolean) nj.get("num_words"), (Boolean) nj.get("mask_digits"));
        int nFeatures = (int) MiniJson.num(header.get("n_features"), -1);
        List<Object> blocksJ = MiniJson.arr(header.get("blocks"));
        List<HashMap<String, Integer>> vocabs = new ArrayList<HashMap<String, Integer>>();
        for (int bi = 0; bi < blocksJ.size(); bi++) {
            int size = (int) MiniJson.num(MiniJson.obj(blocksJ.get(bi)).get("size"), 0);
            HashMap<String, Integer> v = new HashMap<String, Integer>(size * 2);
            for (int k = 0; k < size; k++) {
                int len = bb.getShort() & 0xffff;
                byte[] tb = new byte[len];
                bb.get(tb);
                v.put(new String(tb, "UTF-8"), k);
            }
            vocabs.add(v);
        }
        float[] idfAll = new float[nFeatures];
        for (int k = 0; k < nFeatures; k++) idfAll[k] = halfToFloat(bb.getShort() & 0xffff);
        int c = labels.size();
        float[] scale = new float[c];
        for (int k = 0; k < c; k++) scale[k] = bb.getFloat();
        float[] bias = new float[c];
        for (int k = 0; k < c; k++) bias[k] = bb.getFloat();
        byte[] w = new byte[c * nFeatures];
        bb.get(w);
        require(!bb.hasRemaining(), "trailing bytes in model file");
        List<FeatureBlock> blocks = new ArrayList<FeatureBlock>();
        int off = 0;
        for (int bi = 0; bi < blocksJ.size(); bi++) {
            Map<String, Object> bj = MiniJson.obj(blocksJ.get(bi));
            int size = (int) MiniJson.num(bj.get("size"), 0);
            List<Object> ng = MiniJson.arr(bj.get("ngram_range"));
            Object sub = bj.get("sublinear_tf");
            float[] idf = new float[size];
            System.arraycopy(idfAll, off, idf, 0, size);
            blocks.add(new FeatureBlock((String) bj.get("analyzer"), (int) MiniJson.num(ng.get(0), 0), (int) MiniJson.num(ng.get(1), 0),
                    sub instanceof Boolean ? (Boolean) sub : true, vocabs.get(bi), idf, off));
            off += size;
        }
        require(off == nFeatures, "block sizes do not add up to n_features");
        return new IntentModel(Collections.unmodifiableList(labels), options, blocks, nFeatures, w, scale, bias, header);
    }

    /** IEEE 754 half precision -> float, מדויק. */
    public static float halfToFloat(int h) {
        int sign = (h & 0x8000) << 16;
        int exp = (h >>> 10) & 0x1f;
        int mant = h & 0x3ff;
        if (exp == 0) {
            if (mant == 0) return Float.intBitsToFloat(sign);
            while ((mant & 0x400) == 0) {
                mant <<= 1;
                exp--;
            }
            exp++;
            mant &= 0x3ff;
        } else if (exp == 31) {
            return Float.intBitsToFloat(sign | 0x7f800000 | (mant << 13));
        }
        return Float.intBitsToFloat(sign | ((exp + 112) << 23) | (mant << 13));
    }
}
