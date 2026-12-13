// זיהוי דיבור זורם (streaming) בעברית: zipformer2 transducer (ivrit-ai/zipformer2-66m-streaming-he, יצוא sherpa-onnx int8).
// העתקה של scratchpad/zipf_scripts/ref.py (שנבדק מול sherpa-onnx ו-kaldi-native-fbank):
//  1. fbank בסגנון kaldi: 80 ערוצים, חלון povey 25ms, צעד 10ms, preemph 0.97, הסרת DC, snip_edges=false,
//     דגימות בטווח [-1,1] (בלי הכפלה ב-32768 - כמו sherpa עם normalize_samples).
//  2. encoder על חלונות של T=141 פריימים, התקדמות של decode_chunk_len=128, עם מצבים (states) שעוברים בין חלונות.
//  3. פענוח חמדני: joiner(encoder_out[t], decoder_out) -> argmax; טוקן שאינו blank(0) מעדכן את ה-decoder.
#include <jni.h>
#include <android/log.h>
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cerrno>
#include <cstring>
#include <ctime>
#include <fcntl.h>
#include <sys/mman.h>
#include <unistd.h>
#include <string>
#include <vector>
#include "onnxruntime_c_api.h"
#include "fbank.h"

#define LOG_TAG "OzerAsr"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

namespace {

using namespace ozerasr;

const OrtApi* Api() {
    static const OrtApi* api = OrtGetApiBase()->GetApi(ORT_API_VERSION);
    return api;
}

std::string g_asrError;
OrtEnv* g_asrEnv = nullptr;

bool Ok(OrtStatus* st) {
    if (st == nullptr) return true;
    g_asrError = Api()->GetErrorMessage(st);
    Api()->ReleaseStatus(st);
    return false;
}

int64_t NowNs() {
    timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return static_cast<int64_t>(ts.tv_sec) * 1000000000LL + ts.tv_nsec;
}

std::string JStr(JNIEnv* env, jstring s) {
    const char* c = env->GetStringUTFChars(s, nullptr);
    std::string out(c ? c : "");
    if (c) env->ReleaseStringUTFChars(s, c);
    return out;
}

// ---------- model ----------

struct TensorSpec {
    std::string name;
    ONNXTensorElementDataType type;
    std::vector<int64_t> shape;  // ממדים דינמיים (-1) מוחלפים ב-1
};

struct Asr {
    OrtSession* enc = nullptr;
    OrtSession* dec = nullptr;
    OrtSession* joi = nullptr;
    OrtMemoryInfo* mem = nullptr;
    std::vector<TensorSpec> encIn;       // [0] = x, השאר מצבים
    std::vector<std::string> encOut;     // [0] = encoder_out, השאר מצבים חדשים
    int T = 141, chunkShift = 128, joinerDim = 512, vocab = 0;
    Fbank fb;

    // מצב זרם
    std::vector<OrtValue*> states;
    FeatStream fs;                       // שמע ופריימים - רק מה שעוד נחוץ (זיכרון קבוע בכל אורך)
    int64_t processed = 0;               // הפריים הראשון של חלון ה-encoder הבא
    int64_t lastTokenFrame = -1;         // הפריים (בקצב הקלט, 10ms) שבו נפלט הטוקן האחרון; -1 = אין
    std::vector<int64_t> hyp;            // מתחיל ב-2 blanks (context_size=2)
    std::vector<float> decOut;
    // מדידות
    int chunks = 0;
    int64_t encNs = 0, decodeNs = 0, maxChunkNs = 0, featNs = 0;
};

Asr* FromHandle(jlong h) { return reinterpret_cast<Asr*>(static_cast<intptr_t>(h)); }

// תיקיית מטמון למודלים שעברו אופטימיזציה ("" = כבוי). בטעינה הראשונה ORT שומר שם את הגרף
// אחרי האופטימיזציה, ומהפעם הבאה טוענים אותו בלי אופטימיזציה: במחשב 2.5s -> 0.8s, תוצאה זהה.
std::string g_cacheDir;
int g_cacheHits = 0, g_cacheSaved = 0;

// data != nullptr: המודל מהזיכרון (אזור ממופה מתוך ה-APK); אחרת מהנתיב.
// save != "": לשמור לשם את המודל אחרי האופטימיזציה.
OrtSession* CreateWith(const std::string& path, const void* data, size_t len, int threads,
                       GraphOptimizationLevel level, const std::string& save) {
    OrtSessionOptions* so = nullptr;
    if (!Ok(Api()->CreateSessionOptions(&so))) return nullptr;
    OrtSession* s = nullptr;
    if (Ok(Api()->SetIntraOpNumThreads(so, threads > 0 ? threads : 1)) &&
        Ok(Api()->SetInterOpNumThreads(so, 1)) &&
        Ok(Api()->SetSessionGraphOptimizationLevel(so, level)) &&
        Ok(Api()->DisableCpuMemArena(so)) &&
        Ok(Api()->DisableMemPattern(so)) &&
        (save.empty() || Ok(Api()->SetOptimizedModelFilePath(so, save.c_str())))) {
        bool ok = data != nullptr
                ? Ok(Api()->CreateSessionFromArray(g_asrEnv, data, len, so, &s))
                : Ok(Api()->CreateSession(g_asrEnv, path.c_str(), so, &s));
        if (!ok) {
            g_asrError = path + ": " + g_asrError;
            s = nullptr;
        }
    }
    Api()->ReleaseSessionOptions(so);
    return s;
}

bool Exists(const std::string& p) { return access(p.c_str(), R_OK) == 0; }

OrtSession* OpenSessionImpl(const std::string& path, const void* data, size_t len, int threads) {
    if (g_cacheDir.empty()) return CreateWith(path, data, len, threads, ORT_ENABLE_ALL, "");
    // "encoder", ".../encoder.int8.onnx" -> "encoder"
    std::string name = path.substr(path.find_last_of('/') == std::string::npos ? 0 : path.find_last_of('/') + 1);
    name = name.substr(0, name.find('.'));
    const std::string cache = g_cacheDir + "/" + name + ".opt.onnx";
    const std::string off = g_cacheDir + "/" + name + ".off";
    if (Exists(cache)) {
        OrtSession* s = CreateWith(cache, nullptr, 0, threads, ORT_DISABLE_ALL, "");
        if (s != nullptr) { g_cacheHits++; return s; }
        unlink(cache.c_str()); // פגום - בונים מחדש
    }
    if (Exists(off)) return CreateWith(path, data, len, threads, ORT_ENABLE_ALL, "");
    const std::string tmp = cache + ".tmp";
    OrtSession* s = CreateWith(path, data, len, threads, ORT_ENABLE_ALL, tmp);
    if (s != nullptr && Exists(tmp) && rename(tmp.c_str(), cache.c_str()) == 0) {
        g_cacheSaved++;
        return s;
    }
    unlink(tmp.c_str());
    if (s != nullptr) return s;
    // השמירה נכשלה (למשל אין מקום): לא מנסים לשמור שוב, וטוענים כרגיל
    FILE* f = fopen(off.c_str(), "w");
    if (f != nullptr) { fputs(g_asrError.c_str(), f); fclose(f); }
    g_asrError.clear();
    return CreateWith(path, data, len, threads, ORT_ENABLE_ALL, "");
}

OrtSession* OpenSession(const std::string& path, int threads) {
    return OpenSessionImpl(path, nullptr, 0, threads);
}

// מודל שארוז ב-APK בלי דחיסה (noCompress): ממפים רק את האזור שלו לקריאה, יוצרים ממנו session
// ומשחררים את המיפוי (ORT מעתיק את מה שהוא צריך בזמן היצירה). כך אין עותק נוסף של המודל באחסון.
OrtSession* OpenSessionAt(int fd, int64_t off, int64_t len, const std::string& name, int threads) {
    if (off < 0 || len <= 0) { g_asrError = name + ": bad offset"; return nullptr; }
    long pg = sysconf(_SC_PAGESIZE);
    if (pg <= 0) pg = 4096;
    const int64_t aligned = off - (off % pg);
    const size_t delta = static_cast<size_t>(off - aligned);
    const size_t mapLen = static_cast<size_t>(len) + delta;
    void* p = mmap(nullptr, mapLen, PROT_READ, MAP_PRIVATE, fd, static_cast<off_t>(aligned));
    if (p == MAP_FAILED) {
        g_asrError = name + ": mmap failed: " + std::strerror(errno);
        return nullptr;
    }
    OrtSession* s = OpenSessionImpl(name, static_cast<const char*>(p) + delta, static_cast<size_t>(len), threads);
    munmap(p, mapLen);
    return s;
}

std::string Meta(OrtSession* s, const char* key) {
    OrtModelMetadata* md = nullptr;
    OrtAllocator* alloc = nullptr;
    std::string out;
    if (!Ok(Api()->GetAllocatorWithDefaultOptions(&alloc)) || !Ok(Api()->SessionGetModelMetadata(s, &md))) return out;
    char* v = nullptr;
    if (Ok(Api()->ModelMetadataLookupCustomMetadataMap(md, alloc, key, &v)) && v != nullptr) {
        out = v;
        Ok(Api()->AllocatorFree(alloc, v));
    }
    Api()->ReleaseModelMetadata(md);
    return out;
}

bool ReadInputs(OrtSession* s, std::vector<TensorSpec>& out) {
    OrtAllocator* alloc = nullptr;
    if (!Ok(Api()->GetAllocatorWithDefaultOptions(&alloc))) return false;
    size_t n = 0;
    if (!Ok(Api()->SessionGetInputCount(s, &n))) return false;
    for (size_t i = 0; i < n; ++i) {
        TensorSpec spec;
        char* name = nullptr;
        if (!Ok(Api()->SessionGetInputName(s, i, alloc, &name))) return false;
        spec.name = name;
        Ok(Api()->AllocatorFree(alloc, name));
        OrtTypeInfo* ti = nullptr;
        if (!Ok(Api()->SessionGetInputTypeInfo(s, i, &ti))) return false;
        const OrtTensorTypeAndShapeInfo* tsi = nullptr;
        size_t nd = 0;
        bool ok = Ok(Api()->CastTypeInfoToTensorInfo(ti, &tsi)) && tsi != nullptr &&
                  Ok(Api()->GetTensorElementType(tsi, &spec.type)) &&
                  Ok(Api()->GetDimensionsCount(tsi, &nd));
        if (ok) {
            spec.shape.resize(nd);
            ok = Ok(Api()->GetDimensions(tsi, spec.shape.data(), nd));
            for (auto& d : spec.shape) if (d < 0) d = 1;
        }
        Api()->ReleaseTypeInfo(ti);
        if (!ok) { if (g_asrError.empty()) g_asrError = "bad input " + spec.name; return false; }
        out.push_back(spec);
    }
    return true;
}

bool ReadOutputNames(OrtSession* s, std::vector<std::string>& out) {
    OrtAllocator* alloc = nullptr;
    if (!Ok(Api()->GetAllocatorWithDefaultOptions(&alloc))) return false;
    size_t n = 0;
    if (!Ok(Api()->SessionGetOutputCount(s, &n))) return false;
    for (size_t i = 0; i < n; ++i) {
        char* name = nullptr;
        if (!Ok(Api()->SessionGetOutputName(s, i, alloc, &name))) return false;
        out.emplace_back(name);
        Ok(Api()->AllocatorFree(alloc, name));
    }
    return true;
}

void ReleaseStates(Asr* a) {
    for (OrtValue* v : a->states) if (v) Api()->ReleaseValue(v);
    a->states.clear();
}

bool RunDecoder(Asr* a) {
    int64_t y[2] = {a->hyp[a->hyp.size() - 2], a->hyp[a->hyp.size() - 1]};
    int64_t shape[2] = {1, 2};
    OrtValue* in = nullptr;
    OrtValue* out = nullptr;
    const char* inName = "y";
    const char* outName = "decoder_out";
    bool ok = Ok(Api()->CreateTensorWithDataAsOrtValue(a->mem, y, sizeof(y), shape, 2,
                                                       ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64, &in)) &&
              Ok(Api()->Run(a->dec, nullptr, &inName, &in, 1, &outName, 1, &out));
    if (ok) {
        float* d = nullptr;
        ok = Ok(Api()->GetTensorMutableData(out, reinterpret_cast<void**>(&d)));
        if (ok) a->decOut.assign(d, d + a->joinerDim);
    }
    if (out) Api()->ReleaseValue(out);
    if (in) Api()->ReleaseValue(in);
    return ok;
}

bool ResetStream(Asr* a) {
    ReleaseStates(a);
    a->fs.Reset();
    a->processed = 0;
    a->lastTokenFrame = -1;
    a->hyp.assign(2, 0);
    a->chunks = 0;
    a->encNs = a->decodeNs = a->maxChunkNs = a->featNs = 0;
    OrtAllocator* alloc = nullptr;
    if (!Ok(Api()->GetAllocatorWithDefaultOptions(&alloc))) return false;
    for (size_t i = 1; i < a->encIn.size(); ++i) {
        const TensorSpec& sp = a->encIn[i];
        OrtValue* v = nullptr;
        if (!Ok(Api()->CreateTensorAsOrtValue(alloc, sp.shape.data(), sp.shape.size(), sp.type, &v))) return false;
        a->states.push_back(v);
        void* data = nullptr;
        OrtTensorTypeAndShapeInfo* info = nullptr;
        size_t count = 0;
        if (!Ok(Api()->GetTensorMutableData(v, &data)) || !Ok(Api()->GetTensorTypeAndShape(v, &info))) return false;
        bool ok = Ok(Api()->GetTensorShapeElementCount(info, &count));
        Api()->ReleaseTensorTypeAndShapeInfo(info);
        if (!ok) return false;
        const size_t el = sp.type == ONNX_TENSOR_ELEMENT_DATA_TYPE_INT64 ? 8 : 4;
        std::memset(data, 0, count * el);
    }
    return RunDecoder(a);
}

// מריץ את ה-encoder על חלון אחד ומפענח
bool RunChunk(Asr* a) {
    const int64_t t0 = NowNs();
    int64_t xShape[3] = {1, a->T, kMel};
    OrtValue* x = nullptr;
    if (!Ok(Api()->CreateTensorWithDataAsOrtValue(a->mem, const_cast<float*>(a->fs.FrameAt(a->processed)),
                                                  static_cast<size_t>(a->T) * kMel * sizeof(float), xShape, 3,
                                                  ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, &x))) return false;
    std::vector<const char*> inNames, outNames;
    std::vector<const OrtValue*> inVals;
    inNames.push_back(a->encIn[0].name.c_str());
    inVals.push_back(x);
    for (size_t i = 1; i < a->encIn.size(); ++i) {
        inNames.push_back(a->encIn[i].name.c_str());
        inVals.push_back(a->states[i - 1]);
    }
    for (const auto& n : a->encOut) outNames.push_back(n.c_str());
    std::vector<OrtValue*> outs(a->encOut.size(), nullptr);
    bool ok = Ok(Api()->Run(a->enc, nullptr, inNames.data(), inVals.data(), inVals.size(),
                            outNames.data(), outNames.size(), outs.data()));
    Api()->ReleaseValue(x);
    if (!ok) { for (OrtValue* v : outs) if (v) Api()->ReleaseValue(v); return false; }
    // מצבים חדשים במקום הישנים
    ReleaseStates(a);
    for (size_t i = 1; i < outs.size(); ++i) a->states.push_back(outs[i]);
    const int64_t t1 = NowNs();

    OrtValue* eo = outs[0];
    float* e = nullptr;
    OrtTensorTypeAndShapeInfo* info = nullptr;
    int64_t dims[3] = {0, 0, 0};
    size_t nd = 0;
    ok = Ok(Api()->GetTensorMutableData(eo, reinterpret_cast<void**>(&e))) &&
         Ok(Api()->GetTensorTypeAndShape(eo, &info)) && Ok(Api()->GetDimensionsCount(info, &nd)) && nd == 3 &&
         Ok(Api()->GetDimensions(info, dims, 3));
    if (info) Api()->ReleaseTensorTypeAndShapeInfo(info);
    if (ok && dims[2] != a->joinerDim) { g_asrError = "encoder_out dim mismatch"; ok = false; }

    int64_t jShape[2] = {1, a->joinerDim};
    const char* jIn[2] = {"encoder_out", "decoder_out"};
    const char* jOut = "logit";
    for (int64_t t = 0; ok && t < dims[1]; ++t) {
        OrtValue* jv[2] = {nullptr, nullptr};
        OrtValue* lg = nullptr;
        ok = Ok(Api()->CreateTensorWithDataAsOrtValue(a->mem, e + t * a->joinerDim, a->joinerDim * sizeof(float),
                                                      jShape, 2, ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, &jv[0])) &&
             Ok(Api()->CreateTensorWithDataAsOrtValue(a->mem, a->decOut.data(), a->joinerDim * sizeof(float),
                                                      jShape, 2, ONNX_TENSOR_ELEMENT_DATA_TYPE_FLOAT, &jv[1])) &&
             Ok(Api()->Run(a->joi, nullptr, jIn, jv, 2, &jOut, 1, &lg));
        int best = 0;
        if (ok) {
            float* l = nullptr;
            ok = Ok(Api()->GetTensorMutableData(lg, reinterpret_cast<void**>(&l)));
            if (ok) for (int k = 1; k < a->vocab; ++k) if (l[k] > l[best]) best = k;
        }
        if (lg) Api()->ReleaseValue(lg);
        if (jv[0]) Api()->ReleaseValue(jv[0]);
        if (jv[1]) Api()->ReleaseValue(jv[1]);
        if (ok && best != 0) {
            a->lastTokenFrame = a->processed + t * a->chunkShift / dims[1];
            a->hyp.push_back(best);
            ok = RunDecoder(a);
        }
    }
    Api()->ReleaseValue(eo);
    const int64_t t2 = NowNs();
    a->processed += a->chunkShift;
    a->chunks++;
    a->encNs += t1 - t0;
    a->decodeNs += t2 - t1;
    if (t2 - t0 > a->maxChunkNs) a->maxChunkNs = t2 - t0;
    return ok;
}

bool Pump(Asr* a) {
    const int64_t t0 = NowNs();
    a->fs.Compute(a->fb);
    a->featNs += NowNs() - t0;
    while (a->processed + a->T < a->fs.numFrames) {
        if (!RunChunk(a)) return false;
    }
    a->fs.DropBefore(a->processed);
    return true;
}

// כמה פריימים אחרי סוף הדיבור עוד צריכים לעבור ב-encoder: הטוקן של המילה האחרונה נפלט
// לפעמים קצת אחרי סופה האקוסטי. 0.4 שניה - שמרני; לבדוק ב"גשר" שה-WER לא נפגע.
const int64_t kTailFrames = 40;

// סיום מהיר: speechEnd = הדגימה שבה הדיבור נגמר (אינדקס גלובלי). מריצים רק את החלונות שמכסים
// את הדיבור ועוד kTailFrames, ומרפדים בשקט רק כמה שחסר לחלון האחרון (אם בכלל) - במקום 1.5
// שניות ריפוד קבוע ועוד חלון או שניים על שקט בלבד. אם החלון האחרון שנדרש כבר רץ - מסיימים מיד.
bool Finish(Asr* a, int64_t speechEnd) {
    const int64_t t0 = NowNs();
    int64_t need = speechEnd / kShift + kTailFrames;
    if (a->lastTokenFrame >= 0 && need < a->lastTokenFrame + kTailFrames) need = a->lastTokenFrame + kTailFrames;
    if (a->processed < need) {
        // החלון האחרון שצריך מתחיל ב-lastStart, וצריך פריימים עד lastStart + T (כולל)
        const int64_t chunks = (need - a->processed + a->chunkShift - 1) / a->chunkShift;
        const int64_t lastStart = a->processed + (chunks - 1) * a->chunkShift;
        const int64_t frames = lastStart + a->T + 1;
        a->fs.AppendSilence(frames * kShift - kShift / 2 - a->fs.total);
    }
    a->fs.finished = true;
    a->fs.Compute(a->fb);
    a->featNs += NowNs() - t0;
    while (a->processed < need && a->processed + a->T < a->fs.numFrames) {
        if (!RunChunk(a)) return false;
    }
    a->fs.DropBefore(a->processed);
    return true;
}

void FreeAsr(Asr* a) {
    if (!a) return;
    ReleaseStates(a);
    if (a->enc) Api()->ReleaseSession(a->enc);
    if (a->dec) Api()->ReleaseSession(a->dec);
    if (a->joi) Api()->ReleaseSession(a->joi);
    if (a->mem) Api()->ReleaseMemoryInfo(a->mem);
    delete a;
}

// אחרי שנפתחו שלושת ה-sessions: קריאת הכניסות והמטא-דאטה, ואיפוס הזרם. מחזיר מזהה או 0.
jlong FinishLoad(Asr* a, bool ok) {
    if (ok) ok = ReadInputs(a->enc, a->encIn) && ReadOutputNames(a->enc, a->encOut);
    if (ok && (a->encIn.empty() || a->encIn[0].name != "x" || a->encOut.size() != a->encIn.size())) {
        g_asrError = "unexpected encoder inputs/outputs";
        ok = false;
    }
    if (ok) {
        const std::string t = Meta(a->enc, "T"), c = Meta(a->enc, "decode_chunk_len");
        const std::string v = Meta(a->dec, "vocab_size"), j = Meta(a->joi, "joiner_dim");
        if (!t.empty()) a->T = std::atoi(t.c_str());
        if (!c.empty()) a->chunkShift = std::atoi(c.c_str());
        if (!j.empty()) a->joinerDim = std::atoi(j.c_str());
        a->vocab = v.empty() ? 0 : std::atoi(v.c_str());
        if (a->vocab <= 0 || a->T <= 0 || a->chunkShift <= 0 || a->joinerDim <= 0) {
            g_asrError = "bad model metadata";
            ok = false;
        }
    }
    if (ok) ok = ResetStream(a);
    if (!ok) { FreeAsr(a); return 0; }
    LOGI("asr loaded: T=%d shift=%d vocab=%d states=%zu", a->T, a->chunkShift, a->vocab, a->states.size());
    return static_cast<jlong>(reinterpret_cast<intptr_t>(a));
}

bool InitEnv() {
    if (Api() == nullptr) { g_asrError = "ORT API version mismatch"; return false; }
    return g_asrEnv != nullptr || Ok(Api()->CreateEnv(ORT_LOGGING_LEVEL_WARNING, "ozer-asr", &g_asrEnv));
}

}  // namespace

extern "C" {

/** תיקיית מטמון למודלים אחרי אופטימיזציה ("" = כבוי). להפעיל לפני asrLoad/asrLoadApk. */
JNIEXPORT void JNICALL
Java_il_ozerishi_Native_asrSetCache(JNIEnv* env, jclass, jstring jdir) {
    g_cacheDir = jdir == nullptr ? "" : JStr(env, jdir);
    g_cacheHits = g_cacheSaved = 0;
}

/** כמה מודלים נטענו מהמטמון * 10 + כמה נשמרו אליו בטעינה האחרונה. */
JNIEXPORT jint JNICALL
Java_il_ozerishi_Native_asrCacheInfo(JNIEnv*, jclass) {
    return g_cacheHits * 10 + g_cacheSaved;
}

JNIEXPORT jlong JNICALL
Java_il_ozerishi_Native_asrLoad(JNIEnv* env, jclass, jstring jdir, jint threads) {
    g_asrError.clear();
    if (!InitEnv()) return 0;
    const std::string dir = JStr(env, jdir);
    Asr* a = new Asr();
    bool ok = Ok(Api()->CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &a->mem));
    if (ok) ok = (a->enc = OpenSession(dir + "/encoder.int8.onnx", threads)) != nullptr;
    if (ok) ok = (a->dec = OpenSession(dir + "/decoder.int8.onnx", 1)) != nullptr;
    if (ok) ok = (a->joi = OpenSession(dir + "/joiner.int8.onnx", 1)) != nullptr;
    return FinishLoad(a, ok);
}

/** טעינה ישירות מה-APK: off/len = מיקום encoder, decoder, joiner בקובץ (AssetFileDescriptor). */
JNIEXPORT jlong JNICALL
Java_il_ozerishi_Native_asrLoadApk(JNIEnv* env, jclass, jstring japk, jlongArray joff, jlongArray jlen, jint threads) {
    g_asrError.clear();
    if (!InitEnv()) return 0;
    if (joff == nullptr || jlen == nullptr || env->GetArrayLength(joff) < 3 || env->GetArrayLength(jlen) < 3) {
        g_asrError = "bad arguments";
        return 0;
    }
    jlong off[3], len[3];
    env->GetLongArrayRegion(joff, 0, 3, off);
    env->GetLongArrayRegion(jlen, 0, 3, len);
    const std::string apk = JStr(env, japk);
    int fd = open(apk.c_str(), O_RDONLY);
    if (fd < 0) {
        g_asrError = "open apk failed: " + std::string(std::strerror(errno));
        return 0;
    }
    Asr* a = new Asr();
    bool ok = Ok(Api()->CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &a->mem));
    if (ok) ok = (a->enc = OpenSessionAt(fd, off[0], len[0], "encoder", threads)) != nullptr;
    if (ok) ok = (a->dec = OpenSessionAt(fd, off[1], len[1], "decoder", 1)) != nullptr;
    if (ok) ok = (a->joi = OpenSessionAt(fd, off[2], len[2], "joiner", 1)) != nullptr;
    close(fd);
    return FinishLoad(a, ok);
}

JNIEXPORT jboolean JNICALL
Java_il_ozerishi_Native_asrReset(JNIEnv*, jclass, jlong h) {
    g_asrError.clear();
    Asr* a = FromHandle(h);
    return (a && ResetStream(a)) ? JNI_TRUE : JNI_FALSE;
}

/** מוסיף דגימות (16kHz, 16 ביט) ומעבד כל חלון שמוכן. finished=true מוסיף 1.5 שניות שקט ומסיים. */
JNIEXPORT jboolean JNICALL
Java_il_ozerishi_Native_asrAccept(JNIEnv* env, jclass, jlong h, jshortArray jpcm, jint n, jboolean fin) {
    g_asrError.clear();
    Asr* a = FromHandle(h);
    if (!a) { g_asrError = "no asr"; return JNI_FALSE; }
    if (a->fs.finished) return JNI_TRUE;
    if (jpcm != nullptr && n > 0) {
        std::vector<jshort> buf(static_cast<size_t>(n));
        env->GetShortArrayRegion(jpcm, 0, n, buf.data());
        a->fs.Append(buf.data(), n);
    }
    if (fin) {
        a->fs.AppendSilence(static_cast<int64_t>(kSr) * 3 / 2);
        a->fs.finished = true;
    }
    return Pump(a) ? JNI_TRUE : JNI_FALSE;
}

/**
 * סיום אחרי שקט: trailing = כמה דגימות שקט יש בסוף מה שכבר נשלח (המיקרופון עצר בגלל שקט).
 * trailing < 0: סוף הדיבור לפי הטוקן האחרון (סוף דיבור לפי המודל). ראו Finish.
 */
JNIEXPORT jboolean JNICALL
Java_il_ozerishi_Native_asrFinish(JNIEnv*, jclass, jlong h, jint trailing) {
    g_asrError.clear();
    Asr* a = FromHandle(h);
    if (!a) { g_asrError = "no asr"; return JNI_FALSE; }
    if (a->fs.finished) return JNI_TRUE;
    int64_t end = trailing >= 0 ? a->fs.total - trailing : (a->lastTokenFrame + 1) * kShift;
    if (end < 0) end = 0;
    return Finish(a, end) ? JNI_TRUE : JNI_FALSE;
}

/** הטוקנים שזוהו עד עכשיו (בלי ה-blanks ההתחלתיים). */
JNIEXPORT jintArray JNICALL
Java_il_ozerishi_Native_asrTokens(JNIEnv* env, jclass, jlong h) {
    Asr* a = FromHandle(h);
    const jsize n = a ? static_cast<jsize>(a->hyp.size() - 2) : 0;
    jintArray out = env->NewIntArray(n);
    if (out && n > 0) {
        std::vector<jint> t(static_cast<size_t>(n));
        for (jsize i = 0; i < n; ++i) t[i] = static_cast<jint>(a->hyp[i + 2]);
        env->SetIntArrayRegion(out, 0, n, t.data());
    }
    return out;
}

/** {חלונות, ms encoder, ms פענוח, ms חלון מקסימלי, ms מאפיינים, דגימות, פריים הטוקן האחרון (-1), פריימים שעובדו} */
JNIEXPORT jlongArray JNICALL
Java_il_ozerishi_Native_asrStats(JNIEnv* env, jclass, jlong h) {
    Asr* a = FromHandle(h);
    jlong v[8] = {0, 0, 0, 0, 0, 0, -1, 0};
    if (a) {
        v[0] = a->chunks;
        v[1] = a->encNs / 1000000;
        v[2] = a->decodeNs / 1000000;
        v[3] = a->maxChunkNs / 1000000;
        v[4] = a->featNs / 1000000;
        v[5] = static_cast<jlong>(a->fs.total);
        v[6] = static_cast<jlong>(a->lastTokenFrame);
        v[7] = static_cast<jlong>(a->processed);
    }
    jlongArray out = env->NewLongArray(8);
    if (out) env->SetLongArrayRegion(out, 0, 8, v);
    return out;
}

JNIEXPORT jstring JNICALL
Java_il_ozerishi_Native_asrError(JNIEnv* env, jclass) {
    return env->NewStringUTF(g_asrError.c_str());
}

JNIEXPORT void JNICALL
Java_il_ozerishi_Native_asrFree(JNIEnv*, jclass, jlong h) {
    FreeAsr(FromHandle(h));
}

}  // extern "C"
