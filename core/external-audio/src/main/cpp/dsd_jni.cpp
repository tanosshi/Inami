#include <jni.h>

#include <cstdint>
#include <memory>

#include "dsd_converter.h"

namespace {

inami::audio::DsdToPcmConverter* from_handle(jlong handle) {
    return reinterpret_cast<inami::audio::DsdToPcmConverter*>(static_cast<intptr_t>(handle));
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeCreateDsdConverter(
    JNIEnv*, jobject, jint dsd_rate, jint channels, jint pcm_rate, jfloat gain, jboolean limiter) {
    auto converter = std::make_unique<inami::audio::DsdToPcmConverter>();
    if (!converter->configure(dsd_rate, channels, pcm_rate, gain, limiter == JNI_TRUE)) return 0;
    return static_cast<jlong>(reinterpret_cast<intptr_t>(converter.release()));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeDsdProcess(
    JNIEnv* env, jobject, jlong handle, jobject input, jint input_offset, jint byte_frames, jobject output,
    jint output_capacity_frames) {
    auto* converter = from_handle(handle);
    auto* in = static_cast<uint8_t*>(env->GetDirectBufferAddress(input));
    auto* out = static_cast<float*>(env->GetDirectBufferAddress(output));
    if (converter == nullptr || in == nullptr || out == nullptr || byte_frames < 0 || input_offset < 0) return -1;
    return static_cast<jint>(converter->process(in + input_offset, static_cast<size_t>(byte_frames), out,
                                                static_cast<size_t>(output_capacity_frames)));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeDsdTaps(JNIEnv*, jobject, jlong handle) {
    auto* converter = from_handle(handle);
    return converter == nullptr ? 0 : converter->taps();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeDsdReset(JNIEnv*, jobject, jlong handle) {
    if (auto* converter = from_handle(handle)) converter->reset();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeDsdRelease(JNIEnv*, jobject, jlong handle) {
    delete from_handle(handle);
}
