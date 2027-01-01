// הטיית הזיהוי לביטויים (hotwords): גרף הקשר (Aho-Corasick על רצפי טוקנים) ו-modified beam search
// למודל transducer, כמו ב-icefall/sherpa-onnx. בלי תלות ב-ORT, כדי שאפשר לבדוק ב-g++ (app/src/test/cpp).
//
// הניקוד: כל טוקן שממשיך התאמה לביטוי מקבל boost. כשההתאמה נקטעת לפני סוף הביטוי - הבונוס החלקי
// מוחזר (ניקוד שלילי), וכשביטוי שלם נגמר - הבונוס נשאר, פעם אחת. כך רק ביטויים שלמים מרוויחים.
//
// 22.12.2026: "חזק" כתב שמות שלא נאמרו (רעש רקע יצא "תודה רבי עקיבא לוי"). שלוש סיבות, ושלושה תיקונים:
//  1. בסוף ביטוי הבונוס נספר לרגע פעמיים, וההשערות הנכונות נזרקו מה-beam. עכשיו פעם אחת.
//  2. ביטוי נחשב שלם גם באמצע מילה ("דן" בתוך "דניאל"). עכשיו רק כשאחריו מתחילה מילה (starts) או שהדיבור נגמר.
//  3. הבונוס ניתן גם לטוקן שהמודל כמעט לא שמע. עכשיו רק מעל סף הסתברות (gate), ורק לטוקנים הראשונים של הביטוי.
#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <unordered_map>
#include <vector>

struct ContextGraph {
    struct Node {
        std::unordered_map<int, int> next;
        int fail = 0;
        int output = -1;          // הצומת הקרוב בשרשרת ה-fail שהוא סוף ביטוי (-1 = אין)
        bool end = false;
        float nodeScore = 0;      // סכום הבונוסים מהשורש עד כאן
        float lockScore = 0;      // הבונוס של ביטוי שלם שכבר נגמר בדרך לכאן - לא מוחזר גם אם ההמשך נקטע
    };

    std::vector<Node> nodes;
    int phrases = 0;
    std::vector<char> starts;     // לכל טוקן: האם הוא מתחיל מילה (או סימן פיסוק). ריק = כל טוקן
    float gate = -1e30f;          // log-הסתברות מינימלית של טוקן כדי לקבל בונוס
    static constexpr int kBoosted = 4;   // כמה טוקנים בתחילת ביטוי מקבלים בונוס: שם ארוך לא צובר בלי סוף

    bool Starts(int t) const { return starts.empty() || (t >= 0 && t < static_cast<int>(starts.size()) && starts[t]); }

    ContextGraph() { nodes.emplace_back(); }

    bool Empty() const { return phrases == 0; }

    // tokens: רצף מזהי טוקנים לכל ביטוי (בלי blank = 0). boost - לכל טוקן.
    void Build(const std::vector<std::vector<int>>& list, float boost) {
        nodes.assign(1, Node());
        phrases = 0;
        for (const auto& p : list) {
            if (p.empty()) continue;
            int cur = 0, depth = 0;
            for (int t : p) {
                const float add = depth++ < kBoosted ? boost : 0.f;
                auto it = nodes[cur].next.find(t);
                if (it == nodes[cur].next.end()) {
                    Node n;
                    n.nodeScore = nodes[cur].nodeScore + add;
                    nodes.push_back(n);
                    const int id = static_cast<int>(nodes.size()) - 1;
                    nodes[cur].next[t] = id;
                    cur = id;
                } else {
                    cur = it->second;
                }
            }
            if (!nodes[cur].end) phrases++;
            nodes[cur].end = true;
        }
        // BFS: fail ו-output, לפי סדר העומק
        std::vector<int> queue;
        for (const auto& kv : nodes[0].next) {
            nodes[kv.second].fail = 0;
            queue.push_back(kv.second);
        }
        for (size_t qi = 0; qi < queue.size(); ++qi) {
            const int u = queue[qi];
            for (const auto& kv : nodes[u].next) {
                const int t = kv.first, v = kv.second;
                nodes[v].lockScore = nodes[u].end && Starts(t) ? nodes[u].nodeScore : nodes[u].lockScore;
                int f = nodes[u].fail;
                while (f != 0 && nodes[f].next.find(t) == nodes[f].next.end()) f = nodes[f].fail;
                auto it = nodes[f].next.find(t);
                nodes[v].fail = (it != nodes[f].next.end() && it->second != v) ? it->second : 0;
                queue.push_back(v);
            }
            // output: הצומת הראשון בשרשרת ה-fail (לא כולל עצמו) שהוא סוף ביטוי
            int o = nodes[u].fail;
            while (o != 0 && !nodes[o].end) o = nodes[o].fail;
            nodes[u].output = o != 0 ? o : -1;
        }
    }

    // הבונוס שנשאר כשיוצאים מהמצב s; wordEnd = המילה האחרונה נגמרה (מילה חדשה, או סוף הדיבור)
    float Keep(int s, bool wordEnd) const {
        const Node& n = nodes[s];
        if (!wordEnd) return n.lockScore;
        if (n.end) return n.nodeScore;
        return n.output >= 0 ? std::max(n.lockScore, nodes[n.output].nodeScore) : n.lockScore;
    }

    // מעבר בטוקן אחד: מחזיר את שינוי הניקוד ומעדכן את המצב. match = false: בלי להתחיל או להמשיך ביטוי
    float Step(int s, int t, int* next, bool match = true) const {
        if (match) {
            auto it = nodes[s].next.find(t);
            if (it != nodes[s].next.end()) {
                *next = it->second;
                return nodes[it->second].nodeScore - nodes[s].nodeScore;
            }
        }
        const float back = Keep(s, Starts(t)) - nodes[s].nodeScore;
        int n = 0;
        if (match) {
            n = nodes[s].fail;
            while (n != 0 && nodes[n].next.find(t) == nodes[n].next.end()) n = nodes[n].fail;
            auto jt = nodes[n].next.find(t);
            n = jt != nodes[n].next.end() ? jt->second : 0;
        }
        *next = n;
        return back + nodes[n].nodeScore;
    }

    // סוף הדיבור: ביטוי שלם נשאר, והתאמה חלקית מוחזרת
    float Final(int s) const { return Keep(s, true) - nodes[s].nodeScore; }

    // טוקנים שעשויים לקבל בונוס חיובי מהמצב s: ילדים של s ושל כל השרשרת עד השורש
    template <typename F>
    void ForBoosted(int s, F f) const {
        for (int n = s;; n = nodes[n].fail) {
            for (const auto& kv : nodes[n].next) f(kv.first);
            if (n == 0) break;
        }
    }
};

struct Hyp {
    std::vector<int64_t> ys;    // מתחיל ב-2 blanks (context_size=2)
    double logp = 0;            // ציון אקוסטי (log)
    double ctx = 0;             // בונוס ההקשר שנצבר
    int state = 0;              // מצב בגרף ההקשר
    int64_t lastFrame = -1;     // הפריים של הטוקן האחרון (לזיהוי סוף דיבור)
    std::vector<int64_t> at;    // הפריים של כל טוקן (בלי שני ה-blanks)
    uint64_t key = 0;           // גיבוב של ys - לאיחוד השערות זהות

    double Total() const { return logp + ctx; }
};

inline double LogAdd(double a, double b) {
    if (a < b) std::swap(a, b);
    return a + std::log1p(std::exp(b - a));
}

// logits -> log-softmax במקום
inline void LogSoftmax(float* x, int n) {
    float m = x[0];
    for (int i = 1; i < n; ++i) m = std::max(m, x[i]);
    double s = 0;
    for (int i = 0; i < n; ++i) s += std::exp(static_cast<double>(x[i] - m));
    const float l = m + static_cast<float>(std::log(s));
    for (int i = 0; i < n; ++i) x[i] -= l;
}

// צעד אחד (פריים אחד) של modified beam search: לכל היותר טוקן אחד לפריים לכל השערה.
// lp[i] = log-softmax של ה-joiner עבור hyps[i] (בגודל V). blank = 0.
inline void BeamStep(const ContextGraph& g, std::vector<Hyp>& hyps, const std::vector<const float*>& lp, int V,
                     int beam, int64_t frame) {
    struct Cand {
        int parent;
        int token;      // 0 = blank
        double logp, ctx;
        int state;
        uint64_t key;
        double Total() const { return logp + ctx; }
    };
    std::vector<Cand> cands;
    std::vector<int> idx(V > 1 ? V - 1 : 0);
    std::vector<char> seen(V, 0);
    for (size_t h = 0; h < hyps.size(); ++h) {
        const Hyp& y = hyps[h];
        const float* p = lp[h];
        cands.push_back({static_cast<int>(h), 0, y.logp + p[0], y.ctx, y.state, y.key});
        // הטוקנים הסבירים ביותר, ועוד הטוקנים שהגרף עשוי לתת להם בונוס
        for (int k = 1; k < V; ++k) idx[k - 1] = k;
        const int top = std::min(beam, V - 1);
        if (top > 0) {
            std::nth_element(idx.begin(), idx.begin() + (top - 1), idx.end(),
                             [p](int a, int b) { return p[a] > p[b]; });
        }
        std::vector<int> toks(idx.begin(), idx.begin() + top);
        if (!g.Empty()) g.ForBoosted(y.state, [&](int t) { if (t > 0 && t < V && p[t] > g.gate) toks.push_back(t); });
        for (int t : toks) {
            if (seen[t]) continue;
            seen[t] = 1;
            int ns = y.state;
            const float d = g.Empty() ? 0.f : g.Step(y.state, t, &ns, p[t] > g.gate);
            const uint64_t key = y.key * 1000003ULL ^ static_cast<uint64_t>(t + 1);
            cands.push_back({static_cast<int>(h), t, y.logp + p[t], y.ctx + d, ns, key});
        }
        for (int t : toks) seen[t] = 0;
    }
    // איחוד השערות עם אותו רצף טוקנים (סכום הסתברויות)
    std::sort(cands.begin(), cands.end(), [](const Cand& a, const Cand& b) {
        return a.key != b.key ? a.key < b.key : a.logp > b.logp;
    });
    std::vector<Cand> merged;
    for (const Cand& c : cands) {
        if (!merged.empty() && merged.back().key == c.key) {
            merged.back().logp = LogAdd(merged.back().logp, c.logp);
        } else {
            merged.push_back(c);
        }
    }
    const size_t keep = std::min(merged.size(), static_cast<size_t>(beam));
    std::partial_sort(merged.begin(), merged.begin() + keep, merged.end(),
                      [](const Cand& a, const Cand& b) { return a.Total() > b.Total(); });
    std::vector<Hyp> out;
    out.reserve(keep);
    for (size_t i = 0; i < keep; ++i) {
        const Cand& c = merged[i];
        Hyp n = hyps[c.parent];
        n.logp = c.logp;
        n.ctx = c.ctx;
        n.state = c.state;
        n.key = c.key;
        if (c.token != 0) {
            n.ys.push_back(c.token);
            n.lastFrame = frame;
            n.at.push_back(frame);
        }
        out.push_back(std::move(n));
    }
    hyps.swap(out);
}

// ההשערה הטובה; בסוף הדיבור (final) - אחרי החזרת בונוסים של התאמות חלקיות
inline const Hyp& BestHyp(const ContextGraph& g, const std::vector<Hyp>& hyps, bool final) {
    size_t best = 0;
    double bs = -1e300;
    for (size_t i = 0; i < hyps.size(); ++i) {
        const double s = hyps[i].Total() + (final && !g.Empty() ? g.Final(hyps[i].state) : 0.0);
        if (s > bs) { bs = s; best = i; }
    }
    return hyps[best];
}
