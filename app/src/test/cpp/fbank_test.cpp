// בדיקה במחשב (בלי ONNX Runtime): זרם המאפיינים בזיכרון קבוע (FeatStream) נותן בדיוק את אותם
// פריימים כמו החישוב המקורי על כל השמע בבת אחת, וגודל הזיכרון שלו לא גדל עם האורך.
// הרצה: g++ -std=c++17 -O1 -I app/src/main/cpp app/src/test/cpp/fbank_test.cpp -o fbank_test && ./fbank_test
#include "fbank.h"

#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <random>

using namespace ozerasr;

static int fails = 0;
#define CHECK(c, ...) do { if (!(c)) { std::printf("FAIL %s:%d: ", __FILE__, __LINE__); std::printf(__VA_ARGS__); std::printf("\n"); ++fails; } } while (0)

// החישוב המקורי (לפני התיקון): כל השמע בזיכרון, כל הפריימים מחושבים בסוף.
static std::vector<float> Reference(const Fbank& fb, const std::vector<float>& wav, bool finished) {
    const int64_t n = static_cast<int64_t>(wav.size());
    const int64_t nf = Fbank::FramesReady(n, finished);
    std::vector<float> out(static_cast<size_t>(nf) * kMel);
    for (int64_t i = 0; i < nf; ++i) fb.Frame(wav.data(), 0, n, i, &out[static_cast<size_t>(i) * kMel]);
    return out;
}

static std::vector<int16_t> Signal(size_t n, unsigned seed) {
    std::mt19937 rng(seed);
    std::normal_distribution<double> noise(0, 600);
    std::vector<int16_t> s(n);
    for (size_t i = 0; i < n; ++i) {
        double v = 4000 * std::sin(i * 0.031) * std::sin(i * 0.0007) + noise(rng);
        s[i] = static_cast<int16_t>(std::max(-32768.0, std::min(32767.0, v)));
    }
    return s;
}

// מזרים את האות בקטעים בגודל אקראי, מוחק פריימים שעובדו (כמו Pump), ומשווה לחישוב המקורי.
static void Run(size_t len, unsigned seed, int64_t pad, int64_t dropStep) {
    Fbank fb;
    const std::vector<int16_t> pcm = Signal(len, seed);
    std::vector<float> all(len);
    for (size_t i = 0; i < len; ++i) all[i] = pcm[i] / 32768.0f;
    std::vector<float> full = all;
    full.resize(len + static_cast<size_t>(pad), 0.f);
    const std::vector<float> ref = Reference(fb, full, true);

    FeatStream fs;
    std::mt19937 rng(seed * 7 + 1);
    std::uniform_int_distribution<int> chunk(1, 4000);
    size_t pos = 0, maxWav = 0, maxFeats = 0;
    int64_t processed = 0, compared = 0;
    auto consume = [&]() {
        // כמו Pump: "מעבדים" חלונות של dropStep פריימים כשיש מספיק, משווים ומוחקים
        while (processed + dropStep < fs.numFrames) {
            for (int64_t f = processed; f < processed + dropStep; ++f) {
                const float* a = fs.FrameAt(f);
                const float* b = &ref[static_cast<size_t>(f) * kMel];
                CHECK(std::memcmp(a, b, kMel * sizeof(float)) == 0, "frame %lld differs (len %zu)", (long long) f, len);
                ++compared;
            }
            processed += dropStep;
        }
        fs.DropBefore(processed);
        maxWav = std::max(maxWav, fs.wav.size());
        maxFeats = std::max(maxFeats, fs.feats.size());
    };
    while (pos < len) {
        const size_t n = std::min(len - pos, static_cast<size_t>(chunk(rng)));
        fs.Append(&pcm[pos], static_cast<int>(n));
        pos += n;
        fs.Compute(fb);
        consume();
    }
    fs.AppendSilence(pad);
    fs.finished = true;
    fs.Compute(fb);
    CHECK(fs.numFrames == static_cast<int64_t>(ref.size() / kMel), "frame count %lld vs %zu", (long long) fs.numFrames, ref.size() / kMel);
    // שאר הפריימים (גם אלה שמשתמשים בשיקוף בסוף הזרם)
    for (int64_t f = processed; f < fs.numFrames; ++f) {
        CHECK(std::memcmp(fs.FrameAt(f), &ref[static_cast<size_t>(f) * kMel], kMel * sizeof(float)) == 0,
              "tail frame %lld differs (len %zu)", (long long) f, len);
        ++compared;
    }
    CHECK(compared == fs.numFrames, "compared %lld of %lld", (long long) compared, (long long) fs.numFrames);
    // הזיכרון חסום: עד קטע קלט אחד + חלון, ועד חלון encoder אחד + קטע של פריימים
    CHECK(maxWav <= 4000 + 400, "wav buffer grew to %zu", maxWav);
    CHECK(maxFeats <= static_cast<size_t>(dropStep + 30) * kMel, "feats buffer grew to %zu", maxFeats / kMel);
}

int main() {
    // קצר מאוד (פחות מחלון), קצר, ארוך (5 דקות), עם ובלי ריפוד
    const size_t lens[] = {50, 399, 401, 1600, 16000, 16000 * 7 + 123, 16000 * 300};
    unsigned seed = 1;
    for (size_t len : lens) {
        Run(len, seed++, 24000, 128);
        Run(len, seed++, 0, 128);
        Run(len, seed++, 1234, 1);
    }
    if (fails == 0) std::printf("fbank_test: OK\n");
    return fails == 0 ? 0 : 1;
}
