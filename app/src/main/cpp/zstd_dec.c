#define ZSTD_STATIC_LINKING_ONLY
#include "zstd_dec.h"
#include <stdlib.h>
#include <string.h>
#include "zstd/zstd.h"

void* ozer_zstd_dict_load(const void* dict, size_t len) {
    if (dict == NULL || len == 0) return NULL;
    return ZSTD_createDDict(dict, len);
}

void ozer_zstd_dict_free(void* ddict) {
    if (ddict) ZSTD_freeDDict((ZSTD_DDict*) ddict);
}

long ozer_zstd_decompress(void* ddict, const void* src, size_t len, unsigned char** out) {
    *out = NULL;
    ZSTD_DCtx* dctx = ZSTD_createDCtx();
    if (!dctx) return -1;
    if (ddict && ZSTD_isError(ZSTD_DCtx_refDDict(dctx, (const ZSTD_DDict*) ddict))) {
        ZSTD_freeDCtx(dctx);
        return -1;
    }
    unsigned long long known = ZSTD_getFrameContentSize(src, len);
    size_t cap = (known != ZSTD_CONTENTSIZE_UNKNOWN && known != ZSTD_CONTENTSIZE_ERROR && known < (64u << 20))
            ? (size_t) known + 1 : len * 4 + 256;
    unsigned char* buf = (unsigned char*) malloc(cap);
    if (!buf) {
        ZSTD_freeDCtx(dctx);
        return -1;
    }
    ZSTD_inBuffer in = {src, len, 0};
    ZSTD_outBuffer ob = {buf, cap, 0};
    for (;;) {
        size_t r = ZSTD_decompressStream(dctx, &ob, &in);
        if (ZSTD_isError(r)) {
            free(buf);
            ZSTD_freeDCtx(dctx);
            return -1;
        }
        if (r == 0) break;                         // סוף ה-frame
        if (in.pos == in.size && ob.pos < ob.size) break; // נגמר הקלט
        if (ob.pos == ob.size) {
            if (cap > (256u << 20)) { free(buf); ZSTD_freeDCtx(dctx); return -1; }
            size_t ncap = cap * 2;
            unsigned char* nb = (unsigned char*) realloc(buf, ncap);
            if (!nb) { free(buf); ZSTD_freeDCtx(dctx); return -1; }
            buf = nb;
            ob.dst = buf;
            ob.size = ncap;
            cap = ncap;
        }
    }
    ZSTD_freeDCtx(dctx);
    *out = buf;
    return (long) ob.pos;
}

void* ozer_zstd_stream_new(void) {
    ZSTD_DCtx* d = ZSTD_createDCtx();
    if (d) ZSTD_DCtx_setParameter(d, ZSTD_d_windowLogMax, 27); /* עד 128MB חלון */
    return d;
}

void ozer_zstd_stream_free(void* dctx) {
    if (dctx) ZSTD_freeDCtx((ZSTD_DCtx*) dctx);
}

long ozer_zstd_stream_run(void* dctx, const void* src, size_t srcLen, size_t* consumed,
                          void* dst, size_t dstLen, size_t* produced) {
    ZSTD_inBuffer in = {src, srcLen, 0};
    ZSTD_outBuffer out = {dst, dstLen, 0};
    size_t r = ZSTD_decompressStream((ZSTD_DCtx*) dctx, &out, &in);
    *consumed = in.pos;
    *produced = out.pos;
    if (ZSTD_isError(r)) return -1;
    return (long) r;
}
