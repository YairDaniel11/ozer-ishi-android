// מאפייני fbank בסגנון kaldi וזרם מאפיינים בזיכרון קבוע. נפרד מ-asr_jni.cpp כדי שאפשר יהיה
// לבדוק אותו במחשב בלי ONNX Runtime (tests/fbank_test.cpp).
#pragma once
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace ozerasr {

// ---------- fbank (kaldi) ----------

const double kPi = 3.14159265358979323846;
const int kSr = 16000, kWin = 400, kShift = 160, kFft = 512, kMel = 80;

double MelScale(double f) { return 1127.0 * std::log(1.0 + f / 700.0); }

struct Fbank {
    std::vector<float> povey;            // kWin
    std::vector<float> bank;             // kMel * (kFft/2)
    std::vector<int> binLo, binHi;       // לכל פילטר: [lo, hi) - התדרים שמשקלם אינו אפס
    std::vector<float> cosT, sinT;       // twiddles kFft/2
    std::vector<int> rev;                // bit reversal kFft

    Fbank() {
        povey.resize(kWin);
        for (int i = 0; i < kWin; ++i)
            povey[i] = static_cast<float>(std::pow(0.5 - 0.5 * std::cos(2.0 * kPi * i / (kWin - 1)), 0.85));
        const int nb = kFft / 2;
        bank.assign(static_cast<size_t>(kMel) * nb, 0.f);
        const double ml = MelScale(20.0), mh = MelScale(kSr / 2.0 - 400.0);
        const double dm = (mh - ml) / (kMel + 1);
        for (int b = 0; b < kMel; ++b) {
            const double l = ml + b * dm, c = ml + (b + 1) * dm, r = ml + (b + 2) * dm;
            for (int i = 0; i < nb; ++i) {
                const double m = MelScale(static_cast<double>(kSr) / kFft * i);
                if (m > l && m < r)
                    bank[static_cast<size_t>(b) * nb + i] =
                            static_cast<float>(m <= c ? (m - l) / (c - l) : (r - m) / (r - c));
            }
        }
        // לכל פילטר רק טווח קטן של תדרים אינו אפס - שומרים את הטווח כדי לא לעבור על כל 256 התדרים
        binLo.assign(kMel, 0);
        binHi.assign(kMel, 0);
        for (int b = 0; b < kMel; ++b) {
            const float* w = &bank[static_cast<size_t>(b) * nb];
            int lo = 0, hi = nb;
            while (lo < nb && w[lo] == 0.f) ++lo;
            while (hi > lo && w[hi - 1] == 0.f) --hi;
            binLo[b] = lo;
            binHi[b] = hi;
        }
        cosT.resize(nb); sinT.resize(nb);
        for (int i = 0; i < nb; ++i) {
            cosT[i] = static_cast<float>(std::cos(-2.0 * kPi * i / kFft));
            sinT[i] = static_cast<float>(std::sin(-2.0 * kPi * i / kFft));
        }
        rev.resize(kFft);
        int bits = 0;
        while ((1 << bits) < kFft) ++bits;
        for (int i = 0; i < kFft; ++i) {
            int r = 0;
            for (int k = 0; k < bits; ++k) if (i & (1 << k)) r |= 1 << (bits - 1 - k);
            rev[i] = r;
        }
    }

    // פריים i של הזרם: out[kMel]. n = כל הדגימות שהגיעו עד עכשיו (אינדקס גלובלי);
    // wav מחזיק רק את הדגימות [base, n) - מה שלפני base כבר נמחק (FeatStream).
    void Frame(const float* wav, int64_t base, int64_t n, int64_t i, float* out) const {
        float x[kWin];
        const int64_t st = i * kShift + kShift / 2 - kWin / 2;
        double mean = 0;
        for (int j = 0; j < kWin; ++j) {
            int64_t s = st + j;
            if (s < 0) s = -s - 1;
            if (s >= n) s = 2 * n - 1 - s;
            if (s < 0) s = 0;  // הגנה לקלט קצר מאוד
            s -= base;
            if (s < 0) s = 0;  // לא אמור לקרות: FeatStream שומר את כל מה שהפריים הבא צריך
            x[j] = wav[s];
            mean += x[j];
        }
        mean /= kWin;
        for (int j = 0; j < kWin; ++j) x[j] -= static_cast<float>(mean);
        for (int j = kWin - 1; j > 0; --j) x[j] -= 0.97f * x[j - 1];
        x[0] -= 0.97f * x[0];
        float re[kFft], im[kFft];
        for (int j = 0; j < kFft; ++j) {
            const int r = rev[j];
            re[j] = r < kWin ? x[r] * povey[r] : 0.f;
            im[j] = 0.f;
        }
        for (int len = 2; len <= kFft; len <<= 1) {
            const int half = len >> 1, step = kFft / len;
            for (int s = 0; s < kFft; s += len) {
                for (int k = 0; k < half; ++k) {
                    const float wr = cosT[k * step], wi = sinT[k * step];
                    const int a = s + k, b = a + half;
                    const float tr = re[b] * wr - im[b] * wi;
                    const float ti = re[b] * wi + im[b] * wr;
                    re[b] = re[a] - tr; im[b] = im[a] - ti;
                    re[a] += tr; im[a] += ti;
                }
            }
        }
        const int nb = kFft / 2;
        float pw[kFft / 2];
        for (int k = 0; k < nb; ++k) pw[k] = re[k] * re[k] + im[k] * im[k];
        const float eps = 1.1920929e-07f;  // FLT_EPSILON
        for (int b = 0; b < kMel; ++b) {
            const float* w = &bank[static_cast<size_t>(b) * nb];
            double e = 0;
            for (int k = binLo[b]; k < binHi[b]; ++k) e += w[k] * pw[k];
            out[b] = std::log(std::max(static_cast<float>(e), eps));
        }
    }

    static int64_t FramesReady(int64_t n, bool finished) {
        int64_t nf = (n + kShift / 2) / kShift;
        if (finished) return nf;
        while (nf > 0 && (nf - 1) * kShift + kShift / 2 - kWin / 2 + kWin > n) --nf;
        return nf;
    }
};

// ---------- זרם מאפיינים בזיכרון קבוע ----------
// עד עכשיו כל השמע וכל הפריימים נשמרו עד סוף ההקשבה: 5 דקות הכתבה = כ-30MB, ותמלול של שעה
// = מאות MB. כאן נשמר רק מה שעוד נחוץ: השמע שהפריים הבא צריך (חלון אחד, 400 דגימות),
// והפריימים מהחלון הבא של ה-encoder והלאה. האינדקסים (דגימות, פריימים) נשארים גלובליים.
struct FeatStream {
    std::vector<float> wav;       // הדגימות [wavBase, total)
    int64_t wavBase = 0;
    int64_t total = 0;            // כל הדגימות שהגיעו (כולל ריפוד שקט בסוף)
    std::vector<float> feats;     // הפריימים [featBase, numFrames), kMel לכל אחד
    int64_t featBase = 0;
    int64_t numFrames = 0;
    bool finished = false;

    void Reset() {
        wav.clear();
        feats.clear();
        wavBase = total = featBase = numFrames = 0;
        finished = false;
    }

    void Append(const int16_t* pcm, int n) {
        const size_t old = wav.size();
        wav.resize(old + static_cast<size_t>(n));
        for (int i = 0; i < n; ++i) wav[old + i] = pcm[i] / 32768.0f;
        total += n;
    }

    void AppendSilence(int64_t n) {
        if (n <= 0) return;
        wav.resize(wav.size() + static_cast<size_t>(n), 0.f);
        total += n;
    }

    // מחשב את כל הפריימים שמוכנים, ומוחק שמע שכבר לא נחוץ.
    void Compute(const Fbank& fb) {
        const int64_t ready = Fbank::FramesReady(total, finished);
        if (ready > numFrames) {
            feats.resize(static_cast<size_t>(ready - featBase) * kMel);
            for (int64_t i = numFrames; i < ready; ++i)
                fb.Frame(wav.data(), wavBase, total, i, &feats[static_cast<size_t>(i - featBase) * kMel]);
            numFrames = ready;
        }
        // הפריים הבא (numFrames) מתחיל בדגימה הזו. שיקוף הקצה בסוף הזרם נופל תמיד אחריה.
        int64_t keep = numFrames * kShift + kShift / 2 - kWin / 2;
        if (keep > total) keep = total;
        if (keep > wavBase) {
            wav.erase(wav.begin(), wav.begin() + static_cast<size_t>(keep - wavBase));
            wavBase = keep;
        }
    }

    const float* FrameAt(int64_t f) const { return &feats[static_cast<size_t>(f - featBase) * kMel]; }

    // הפריימים שלפני f כבר עובדו (חלון ה-encoder התקדם) - מוחקים אותם.
    void DropBefore(int64_t f) {
        if (f <= featBase) return;
        if (f > numFrames) f = numFrames;
        feats.erase(feats.begin(), feats.begin() + static_cast<size_t>(f - featBase) * kMel);
        featBase = f;
    }
};

}  // namespace ozerasr
