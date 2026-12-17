// Native.zstdDictLoad / zstdDecompress / zstdDictFree - קריאת שורות דחוסות במאגר הספרים (Seforim.java)
#include <jni.h>
#include <stdlib.h>
#include <stdint.h>
#include "zstd_dec.h"

JNIEXPORT jlong JNICALL Java_il_ozerishi_Native_zstdDictLoad(JNIEnv* env, jclass cls, jbyteArray dict) {
    (void) cls;
    if (dict == NULL) return 0;
    jsize n = (*env)->GetArrayLength(env, dict);
    jbyte* p = (*env)->GetByteArrayElements(env, dict, NULL);
    if (!p) return 0;
    void* d = ozer_zstd_dict_load(p, (size_t) n);
    (*env)->ReleaseByteArrayElements(env, dict, p, JNI_ABORT);
    return (jlong) (intptr_t) d;
}

JNIEXPORT void JNICALL Java_il_ozerishi_Native_zstdDictFree(JNIEnv* env, jclass cls, jlong h) {
    (void) env; (void) cls;
    ozer_zstd_dict_free((void*) (intptr_t) h);
}

JNIEXPORT jbyteArray JNICALL Java_il_ozerishi_Native_zstdDecompress(JNIEnv* env, jclass cls, jlong h, jbyteArray src) {
    (void) cls;
    if (src == NULL) return NULL;
    jsize n = (*env)->GetArrayLength(env, src);
    jbyte* p = (*env)->GetByteArrayElements(env, src, NULL);
    if (!p) return NULL;
    unsigned char* out = NULL;
    long len = ozer_zstd_decompress((void*) (intptr_t) h, p, (size_t) n, &out);
    (*env)->ReleaseByteArrayElements(env, src, p, JNI_ABORT);
    if (len < 0) return NULL;
    jbyteArray res = (*env)->NewByteArray(env, (jsize) len);
    if (res) (*env)->SetByteArrayRegion(env, res, 0, (jsize) len, (const jbyte*) out);
    free(out);
    return res;
}

// Native.zstdStreamNew / zstdStreamRun / zstdStreamFree - פתיחת אינדקס דחוס בזמן ההורדה
JNIEXPORT jlong JNICALL Java_il_ozerishi_Native_zstdStreamNew(JNIEnv* env, jclass cls) {
    (void) env; (void) cls;
    return (jlong) (intptr_t) ozer_zstd_stream_new();
}

JNIEXPORT void JNICALL Java_il_ozerishi_Native_zstdStreamFree(JNIEnv* env, jclass cls, jlong h) {
    (void) env; (void) cls;
    ozer_zstd_stream_free((void*) (intptr_t) h);
}

JNIEXPORT jlong JNICALL Java_il_ozerishi_Native_zstdStreamRun(JNIEnv* env, jclass cls, jlong h,
        jbyteArray src, jint off, jint len, jbyteArray dst, jintArray io) {
    (void) cls;
    if (!h || src == NULL || dst == NULL || io == NULL || off < 0 || len < 0
            || off + len > (*env)->GetArrayLength(env, src) || (*env)->GetArrayLength(env, io) < 2) return -1;
    jsize dstLen = (*env)->GetArrayLength(env, dst);
    jbyte* s = (*env)->GetByteArrayElements(env, src, NULL);
    if (!s) return -1;
    jbyte* d = (*env)->GetByteArrayElements(env, dst, NULL);
    if (!d) {
        (*env)->ReleaseByteArrayElements(env, src, s, JNI_ABORT);
        return -1;
    }
    size_t consumed = 0, produced = 0;
    long r = ozer_zstd_stream_run((void*) (intptr_t) h, s + off, (size_t) len, &consumed, d, (size_t) dstLen, &produced);
    (*env)->ReleaseByteArrayElements(env, src, s, JNI_ABORT);
    (*env)->ReleaseByteArrayElements(env, dst, d, 0);
    jint v[2] = {(jint) consumed, (jint) produced};
    (*env)->SetIntArrayRegion(env, io, 0, 2, v);
    return (jlong) r;
}
