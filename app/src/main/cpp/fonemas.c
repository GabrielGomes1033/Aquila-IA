/* Liga o Phonemes.kt ao espeak-ng. Só é chamado por uma linha de execução de cada vez. */
#include <jni.h>
#include <stdlib.h>
#include <string.h>
#include <espeak-ng/speak_lib.h>

JNIEXPORT jboolean JNICALL Java_ai_aquila_celular_Phonemes_start(JNIEnv *env, jobject self, jstring folder) {
    const char *path = (*env)->GetStringUTFChars(env, folder, NULL);
    if (!path) return JNI_FALSE;
    int rate = espeak_Initialize(AUDIO_OUTPUT_SYNCHRONOUS, 0, path, espeakINITIALIZE_DONT_EXIT);
    (*env)->ReleaseStringUTFChars(env, folder, path);
    return rate > 0 && espeak_SetVoiceByName("pt-br") == EE_OK;
}

/* Texto e resposta em UTF-8. O elo '^' marca os sons de duas letras. */
JNIEXPORT jbyteArray JNICALL Java_ai_aquila_celular_Phonemes_ipa(JNIEnv *env, jobject self, jbyteArray text) {
    jsize size = (*env)->GetArrayLength(env, text);
    char *input = malloc(size + 1), *out = NULL;
    size_t used = 0;
    if (!input) return NULL;
    (*env)->GetByteArrayRegion(env, text, 0, size, (jbyte *)input);
    input[size] = 0;
    const void *next = input;
    while (next) {
        const char *part = espeak_TextToPhonemes(&next, espeakCHARS_UTF8, espeakPHONEMES_IPA | espeakPHONEMES_TIE | ('^' << 8));
        size_t n = part ? strlen(part) : 0;
        if (!n) continue;
        char *bigger = realloc(out, used + n + 1);
        if (!bigger) break;
        out = bigger;
        memcpy(out + used, part, n);
        out[used + n] = ' ';
        used += n + 1;
    }
    jbyteArray result = (*env)->NewByteArray(env, (jsize)used);
    if (result && used) (*env)->SetByteArrayRegion(env, result, 0, (jsize)used, (const jbyte *)out);
    free(out);
    free(input);
    return result;
}
