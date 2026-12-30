// בדיקה בלבד: מנוע ההכתבה על קובץ PCM, בלי Java. engine apk off0 len0 off1 len1 off2 len2 threads beam raw...
#include "patched.cpp"
#include <sys/auxv.h>
int main(int n, char** v) {
    printf("hwcap %lx hwcap2 %lx\n", getauxval(AT_HWCAP), getauxval(26));
    if (getenv("F")) g_flags = atoi(getenv("F"));
    if (!InitEnv()) { printf("env %s\n", g_asrError.c_str()); return 1; }
    int fd = open(v[1], O_RDONLY); long o[6]; for (int i = 0; i < 6; i++) o[i] = atol(v[2 + i]);
    int th = atoi(v[8]), beam = atoi(v[9]);
    Asr* a = new Asr();
    bool ok = Ok(Api()->CreateCpuMemoryInfo(OrtArenaAllocator, OrtMemTypeDefault, &a->mem));
    g_opening.encoder = true; if (ok) ok = (a->enc = OpenSessionAt(a, fd, o[0], o[1], "encoder", th)) != nullptr; g_opening.encoder = false;
    if (ok) ok = (a->dec = OpenSessionAt(a, fd, o[2], o[3], "decoder", 1)) != nullptr;
    if (ok) ok = (a->joi = OpenSessionAt(a, fd, o[4], o[5], "joiner", 1)) != nullptr;
    jlong h = FinishLoad(a, ok); if (!h) { printf("LOAD FAILED %s\n", g_asrError.c_str()); return 1; }
    if (beam > 1) { a->ctx.gate = -3.f; a->ctx.Build({{913, 981}, {507, 655}}, 1.5f); a->beam = beam; }
    for (int i = 10; i < n; i++) {
        FILE* f = fopen(v[i], "rb"); std::vector<int16_t> p(16000 * 60); p.resize(fread(p.data(), 2, p.size(), f)); fclose(f);
        ResetStream(a); g_nan = g_tot = g_lnan = 0;
        for (size_t k = 0; k < p.size(); k += 1600) { a->fs.Append(p.data() + k, std::min<size_t>(1600, p.size() - k)); if (!Pump(a)) { printf("ERR %s\n", g_asrError.c_str()); break; } }
        Finish(a, a->fs.total);
        printf("%s th%d beam%d chunks %d enc %lldms nan %ld/%ld logitnan %ld :", strrchr(v[i], '/') + 1, th, beam, a->chunks, (long long) a->encNs / 1000000, g_nan, g_tot, g_lnan);
        for (size_t k = 2; k < a->hyp.size(); k++) printf(" %d", (int) a->hyp[k]);
        printf("\n"); fflush(stdout);
    }
}
