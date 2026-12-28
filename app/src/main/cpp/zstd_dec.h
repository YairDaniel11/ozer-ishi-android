// פענוח zstd עם מילון (בלי JNI - כדי לבדוק גם במחשב)
#pragma once
#include <stddef.h>
#ifdef __cplusplus
extern "C" {
#endif
/** מחזיר מצביע ל-ZSTD_DDict (או NULL כשאין מילון/שגיאה). */
void* ozer_zstd_dict_load(const void* dict, size_t len);
void ozer_zstd_dict_free(void* ddict);
/** מפענח frame שלם. מחזיר את האורך (ו-*out שהוקצה ב-malloc), או -1 בשגיאה. ddict יכול להיות NULL. */
long ozer_zstd_decompress(void* ddict, const void* src, size_t len, unsigned char** out);

/** פענוח בזרם (קובץ גדול שיורד מהרשת). מחזיר ZSTD_DCtx* או NULL. */
void* ozer_zstd_stream_new(void);
void ozer_zstd_stream_free(void* dctx);
/**
 * מפענח כמה שאפשר מ-src אל dst. *consumed / *produced = כמה נקרא / נכתב.
 * מחזיר 0 כשה-frame הסתיים, מספר חיובי כשצריך עוד, או -1 בשגיאה.
 */
long ozer_zstd_stream_run(void* dctx, const void* src, size_t srcLen, size_t* consumed,
                          void* dst, size_t dstLen, size_t* produced);
#ifdef __cplusplus
}
#endif
