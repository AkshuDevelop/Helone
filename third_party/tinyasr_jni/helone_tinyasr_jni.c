#define _GNU_SOURCE
#include <android/log.h>
#include <jni.h>
#include <sched.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#include "tinyasr.h"

#define TAG "HeloneTinyASR"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

static int pin_to_big_cores(void) {
    int cap[CPU_SETSIZE];
    int n = 0;
    int max_cap = 0;
    int big_count = 0;

    for (; n < CPU_SETSIZE; n++) {
        char path[64];
        snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpu_capacity", n);
        FILE *f = fopen(path, "r");
        if (f == NULL) break;
        if (fscanf(f, "%d", &cap[n]) != 1) cap[n] = 0;
        fclose(f);
        if (cap[n] > max_cap) max_cap = cap[n];
    }

    cpu_set_t set;
    CPU_ZERO(&set);
    for (int i = 0; i < n; i++) {
        if (max_cap > 0 && cap[i] * 10 >= max_cap * 9) {
            CPU_SET(i, &set);
            big_count++;
        }
    }
    if (big_count > 0) {
        sched_setaffinity(0, sizeof(set), &set);
    }
    return big_count;
}

static char *append_text(char *dst, size_t *len, size_t *cap, const char *src, size_t src_len) {
    if (src_len == 0) return dst;
    size_t needed = *len + src_len + 2;
    if (needed > *cap) {
        size_t new_cap = (*cap == 0) ? 256 : *cap * 2;
        while (new_cap < needed) new_cap *= 2;
        char *grown = (char *)realloc(dst, new_cap);
        if (!grown) return dst;
        dst = grown;
        *cap = new_cap;
    }
    if (*len > 0 && dst[*len - 1] != ' ' && src[0] != ' ') {
        dst[(*len)++] = ' ';
    }
    memcpy(dst + *len, src, src_len);
    *len += src_len;
    dst[*len] = '\0';
    return dst;
}

/* Extracts concatenated "text" fields from a TinyASR JSON array:
 * [{"text":"Hello,","start":0.1,"end":0.5}, ...] */
static char *extract_json_words(const char *json, char *dst, size_t *len, size_t *cap) {
    if (!json) return dst;
    const char *p = json;
    while ((p = strstr(p, "\"text\":\"")) != NULL) {
        p += 8; /* skip "text":" */
        const char *start = p;
        while (*p != '\0') {
            if (*p == '\\' && *(p + 1) != '\0') {
                p += 2;
                continue;
            }
            if (*p == '"') break;
            p++;
        }
        size_t word_len = (size_t)(p - start);
        if (word_len > 0) {
            /* Strip simple escaped quotes or pass clean UTF-8 token */
            char *tmp = (char *)malloc(word_len + 1);
            if (tmp) {
                size_t ti = 0;
                for (size_t i = 0; i < word_len; i++) {
                    if (start[i] == '\\' && i + 1 < word_len) {
                        i++;
                        if (start[i] == 'n' || start[i] == 'r' || start[i] == 't') {
                            tmp[ti++] = ' ';
                        } else {
                            tmp[ti++] = start[i];
                        }
                    } else {
                        tmp[ti++] = start[i];
                    }
                }
                tmp[ti] = '\0';
                /* Trim leading/trailing spaces */
                char *ts = tmp;
                while (*ts == ' ') ts++;
                size_t tlen = strlen(ts);
                while (tlen > 0 && ts[tlen - 1] == ' ') tlen--;
                if (tlen > 0) {
                    dst = append_text(dst, len, cap, ts, tlen);
                }
                free(tmp);
            }
        }
        if (*p == '"') p++;
    }
    return dst;
}

JNIEXPORT jint JNICALL
Java_com_helone_speech_TinyAsrEngine_nativeVersion(JNIEnv *env, jclass clazz) {
    (void)env;
    (void)clazz;
    return (jint)tinyasr_version();
}

JNIEXPORT jlong JNICALL
Java_com_helone_speech_TinyAsrEngine_nativeLoad(
    JNIEnv *env,
    jclass clazz,
    jstring j_asr_path,
    jstring j_vad_path,
    jint requested_threads
) {
    (void)clazz;
    if (!j_asr_path || !j_vad_path) return 0;

    const char *asr_path = (*env)->GetStringUTFChars(env, j_asr_path, NULL);
    const char *vad_path = (*env)->GetStringUTFChars(env, j_vad_path, NULL);
    if (!asr_path || !vad_path) {
        if (asr_path) (*env)->ReleaseStringUTFChars(env, j_asr_path, asr_path);
        if (vad_path) (*env)->ReleaseStringUTFChars(env, j_vad_path, vad_path);
        return 0;
    }

    char err[512];
    err[0] = '\0';
    tinyasr_models *m = tinyasr_load_file(asr_path, vad_path, err, sizeof(err));

    (*env)->ReleaseStringUTFChars(env, j_asr_path, asr_path);
    (*env)->ReleaseStringUTFChars(env, j_vad_path, vad_path);

    if (!m) {
        LOGE("tinyasr_load_file failed: %s", err[0] ? err : "unknown error");
        return 0;
    }

    int threads = (int)requested_threads;
    if (threads <= 0) {
        int big = pin_to_big_cores();
        threads = big > 0 ? big : 4;
    }
    tinyasr_set_threads(m, (uint32_t)threads);
    LOGI("TinyASR v%u loaded (threads=%d, langs=%u)", tinyasr_version(), threads, tinyasr_lang_count(m));
    return (jlong)(uintptr_t)m;
}

JNIEXPORT void JNICALL
Java_com_helone_speech_TinyAsrEngine_nativeFree(JNIEnv *env, jclass clazz, jlong handle) {
    (void)env;
    (void)clazz;
    if (handle == 0) return;
    tinyasr_models *m = (tinyasr_models *)(uintptr_t)handle;
    tinyasr_free(m);
}

JNIEXPORT jstring JNICALL
Java_com_helone_speech_TinyAsrEngine_nativeTranscribe(
    JNIEnv *env,
    jclass clazz,
    jlong handle,
    jfloatArray j_pcm,
    jstring j_lang,
    jint beam,
    jstring j_context_title,
    jstring j_context_desc,
    jfloat context_score
) {
    (void)clazz;
    if (handle == 0 || !j_pcm) return (*env)->NewStringUTF(env, "");

    tinyasr_models *m = (tinyasr_models *)(uintptr_t)handle;
    jsize n = (*env)->GetArrayLength(env, j_pcm);
    if (n <= 0) return (*env)->NewStringUTF(env, "");

    const char *lang = j_lang ? (*env)->GetStringUTFChars(env, j_lang, NULL) : "en";
    char err[512];
    err[0] = '\0';
    tinyasr_file *f = tinyasr_file_new(m, lang ? lang : "en", (uint32_t)(beam > 0 ? beam : 4), err, sizeof(err));
    if (j_lang && lang) (*env)->ReleaseStringUTFChars(env, j_lang, lang);

    if (!f) {
        LOGE("tinyasr_file_new failed: %s", err[0] ? err : "unknown error");
        return (*env)->NewStringUTF(env, "");
    }

    const char *ctx_title = j_context_title ? (*env)->GetStringUTFChars(env, j_context_title, NULL) : NULL;
    const char *ctx_desc = j_context_desc ? (*env)->GetStringUTFChars(env, j_context_desc, NULL) : NULL;
    if ((ctx_title && ctx_title[0] != '\0') || (ctx_desc && ctx_desc[0] != '\0')) {
        tinyasr_file_set_context(f, ctx_title, ctx_desc, NULL, (float)context_score);
    }
    if (j_context_title && ctx_title) (*env)->ReleaseStringUTFChars(env, j_context_title, ctx_title);
    if (j_context_desc && ctx_desc) (*env)->ReleaseStringUTFChars(env, j_context_desc, ctx_desc);

    jfloat *pcm = (*env)->GetFloatArrayElements(env, j_pcm, NULL);
    if (!pcm) {
        tinyasr_file_free(f);
        return (*env)->NewStringUTF(env, "");
    }

    /* Push in 1-second chunks for bounded memory */
    const size_t chunk = 16000;
    size_t offset = 0;
    size_t total = (size_t)n;
    char *out = NULL;
    size_t out_len = 0;
    size_t out_cap = 0;

    while (offset < total) {
        size_t take = total - offset;
        if (take > chunk) take = chunk;
        tinyasr_file_push(f, pcm + offset, take);
        offset += take;
        const char *json;
        while ((json = tinyasr_file_next(f)) != NULL) {
            out = extract_json_words(json, out, &out_len, &out_cap);
        }
    }

    (*env)->ReleaseFloatArrayElements(env, j_pcm, pcm, JNI_ABORT);

    tinyasr_file_finish(f);
    const char *json;
    while ((json = tinyasr_file_next(f)) != NULL) {
        out = extract_json_words(json, out, &out_len, &out_cap);
    }

    tinyasr_file_free(f);

    jstring result = (*env)->NewStringUTF(env, out ? out : "");
    free(out);
    return result;
}
