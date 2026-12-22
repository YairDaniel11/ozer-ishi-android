// בדיקה של גרף ההקשר וה-beam search (beam.h) - בלי ORT ובלי מודל.
// g++ -std=c++17 -O1 -Wall -I app/src/main/cpp app/src/test/cpp/beam_test.cpp -o beam_test && ./beam_test
#include "beam.h"

#include <cstdio>
#include <cstdlib>

static int failures = 0;
#define CHECK(c) do { if (!(c)) { std::printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, #c); failures++; } } while (0)

static bool Near(double a, double b) { return std::fabs(a - b) < 1e-4; }

// מריץ beam search על רצף פריימים של הסתברויות (לא מנורמלות), ומחזיר את הטוקנים של ההשערה הטובה
static std::vector<int64_t> Decode(const ContextGraph& g, std::vector<std::vector<float>> frames, int beam) {
    std::vector<Hyp> hyps(1);
    hyps[0].ys = {0, 0};
    const int V = static_cast<int>(frames[0].size());
    for (size_t f = 0; f < frames.size(); ++f) {
        std::vector<float> lp = frames[f];
        LogSoftmax(lp.data(), V);
        // במודל אמיתי ה-joiner תלוי בהשערה; כאן אותן הסתברויות לכולן
        std::vector<const float*> ptrs(hyps.size(), lp.data());
        BeamStep(g, hyps, ptrs, V, beam, static_cast<int64_t>(f));
    }
    const Hyp& b = BestHyp(g, hyps, true);
    return std::vector<int64_t>(b.ys.begin() + 2, b.ys.end());
}

int main() {
    // 1. גרף: ביטוי [3,4]. מעבר מלא נותן בונוס, וקטיעה מחזירה אותו
    {
        ContextGraph g;
        g.Build({{3, 4}}, 1.5f);
        CHECK(!g.Empty());
        int s = 0, s2 = 0, s3 = 0;
        float d1 = g.Step(0, 3, &s);
        CHECK(Near(d1, 1.5));
        float d2 = g.Step(s, 4, &s2);
        CHECK(Near(d2, 1.5));           // סוף הביטוי: הבונוס לא נספר פעמיים (22.12.2026)
        float d3 = g.Step(s2, 5, &s3);
        CHECK(Near(d3, 0.0));           // יציאה מסוף הביטוי: הבונוס של 3 נשאר
        CHECK(s3 == 0);
        CHECK(Near(d1 + d2 + d3, 3.0));
        // התאמה חלקית שנקטעה - סך הכול 0
        int p = 0, q = 0;
        float e1 = g.Step(0, 3, &p);
        float e2 = g.Step(p, 5, &q);
        CHECK(Near(e1 + e2, 0.0));
        // סוף הדיבור באמצע ביטוי - החזרה
        CHECK(Near(e1 + g.Final(p), 0.0));
        // טוקן שלא בגרף מהשורש - 0
        int r = 0;
        CHECK(Near(g.Step(0, 7, &r), 0.0) && r == 0);
    }
    // 2. Aho-Corasick: [1,2,3] ו-[2,3] - כשהארוך נקטע אחרי 1,2 עוברים ל-2 ולא מאבדים אותו
    {
        ContextGraph g;
        g.Build({{1, 2, 3}, {2, 3}}, 1.0f);
        CHECK(g.phrases == 2);
        int s = 0;
        double sum = 0;
        sum += g.Step(s, 1, &s);
        sum += g.Step(s, 2, &s);
        sum += g.Step(s, 3, &s);   // שני הביטויים נגמרים כאן
        sum += g.Final(s);
        CHECK(Near(sum, 3.0));     // הארוך מכיל את הקצר - בונוס אחד
        int t = 0;
        double sum2 = 0;
        sum2 += g.Step(t, 1, &t);
        sum2 += g.Step(t, 1, &t);  // שוב 1: נשארים בתחילת הביטוי
        sum2 += g.Step(t, 2, &t);
        sum2 += g.Step(t, 3, &t);
        sum2 += g.Final(t);
        CHECK(Near(sum2, 3.0));
    }
    // 3. בלי הטיה המפענח בוחר 1,2; עם ביטוי [3,4] שקצת פחות סביר אקוסטית - בוחר 3,4
    {
        std::vector<std::vector<float>> frames = {
                {0.f, 3.0f, 0.f, 2.6f, 0.f, 0.f},   // 1 מעט יותר סביר מ-3
                {5.0f, 0.f, 0.f, 0.f, 0.f, 0.f},    // blank
                {0.f, 0.f, 3.0f, 0.f, 2.6f, 0.f},   // 2 מעט יותר סביר מ-4
                {5.0f, 0.f, 0.f, 0.f, 0.f, 0.f}};
        ContextGraph none;
        auto plain = Decode(none, frames, 4);
        CHECK(plain.size() == 2 && plain[0] == 1 && plain[1] == 2);
        ContextGraph g;
        g.Build({{3, 4}}, 1.5f);
        auto biased = Decode(g, frames, 4);
        CHECK(biased.size() == 2 && biased[0] == 3 && biased[1] == 4);
        // בונוס לביטוי שרק מתחיל (3 ואז 2) לא מכריע: 3 בלי 4 לא מרוויח בסוף
        std::vector<std::vector<float>> frames2 = {
                {0.f, 3.0f, 0.f, 2.6f, 0.f, 0.f},
                {5.0f, 0.f, 0.f, 0.f, 0.f, 0.f},
                {0.f, 0.f, 3.0f, 0.f, -9.f, 0.f},   // 4 כמעט בלתי אפשרי
                {5.0f, 0.f, 0.f, 0.f, 0.f, 0.f}};
        auto partial = Decode(g, frames2, 4);
        CHECK(partial.size() == 2 && partial[0] == 1 && partial[1] == 2);
    }
    // 4. איחוד השערות זהות ו-beam 1 (כמו greedy)
    {
        std::vector<std::vector<float>> frames = {
                {0.f, 3.0f, 0.f, 0.f, 0.f, 0.f},
                {5.0f, 0.f, 0.f, 0.f, 0.f, 0.f},
                {0.f, 0.f, 3.0f, 0.f, 0.f, 0.f}};
        ContextGraph none;
        auto one = Decode(none, frames, 1);
        CHECK(one.size() == 2 && one[0] == 1 && one[1] == 2);
        std::vector<Hyp> hyps(1);
        hyps[0].ys = {0, 0};
        std::vector<float> lp = {0.f, 1.f, 1.f, 1.f, 1.f, 1.f};
        LogSoftmax(lp.data(), 6);
        std::vector<const float*> ptrs(1, lp.data());
        BeamStep(none, hyps, ptrs, 6, 4, 0);
        CHECK(hyps.size() == 4);
        // אחרי צעד: אין שתי השערות עם אותו רצף
        for (size_t i = 0; i < hyps.size(); ++i)
            for (size_t j = i + 1; j < hyps.size(); ++j) CHECK(hyps[i].ys != hyps[j].ys);
    }
    // 5. ביטוי נחשב שלם רק בסוף מילה: 3 = "דן", ו-6 ממשיך את אותה מילה ("דניאל")
    {
        ContextGraph g;
        g.starts = {0, 1, 1, 1, 0, 0, 0};
        g.Build({{3}}, 2.0f);
        int s = 0, t = 0, u = 0;
        double a = g.Step(0, 3, &s);
        CHECK(Near(a + g.Step(s, 1, &t), 2.0));   // מילה חדשה - נשאר
        CHECK(Near(a + g.Step(s, 6, &u), 0.0));   // אותה מילה ממשיכה - מוחזר
        CHECK(Near(a + g.Final(s), 2.0));         // סוף הדיבור - נשאר
    }
    // 6. ביטוי שלם שההמשך שלו נקטע ("לוי", ואז התחלה של "לוי יצחק"): הבונוס של השלם נשאר
    {
        ContextGraph g;
        g.starts = {0, 1, 1, 1, 1, 0, 0};
        g.Build({{3}, {3, 4, 5}}, 1.0f);
        int s = 0;
        double sum = g.Step(0, 3, &s);
        sum += g.Step(s, 4, &s);
        sum += g.Step(s, 1, &s);
        CHECK(Near(sum, 1.0));
        CHECK(s == 0);
    }
    // 7. הבונוס מוגבל לטוקנים הראשונים
    {
        ContextGraph g;
        g.Build({{1, 2, 3, 4, 5, 1, 2}}, 1.0f);
        int s = 0;
        double sum = 0;
        for (int t : {1, 2, 3, 4, 5, 1, 2}) sum += g.Step(s, t, &s);
        CHECK(Near(sum + g.Final(s), ContextGraph::kBoosted));
    }
    // 8. סף אקוסטי: רעש שבו "3" כמעט בלתי אפשרי לא נכתב, גם בבונוס גדול ולאורך זמן
    {
        std::vector<std::vector<float>> frames(60, {5.0f, 0.f, 0.f, 0.f, 0.f, 0.f});
        ContextGraph g;
        g.Build({{3, 4}}, 6.0f);
        CHECK(!Decode(g, frames, 4).empty());     // בלי סף - ביטוי מומצא
        g.gate = -4.f;
        CHECK(Decode(g, frames, 4).empty());
    }
    if (failures == 0) std::printf("beam_test: OK\n");
    return failures == 0 ? 0 : 1;
}
