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
#ifdef __cplusplus
}
#endif
