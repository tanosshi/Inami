#include <jni.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <memory>

#include "sample_rate_converter.h"

namespace {

using inami::audio::ResamplerQuality;
using inami::audio::SampleRateConverter;

/**
 * Float resampler for the Android output path (speakers, Bluetooth, wired). A sinc resampler can
 * overshoot full scale on loud masters, so its output passes through a peak limiter that only
 * engages above 0 dBFS and releases over ~50 ms, keeping the mixer from hard clipping.
 */
class MixerRateConverter {
public:
    bool configure(int input_rate, int output_rate, int channels, ResamplerQuality quality) {
        channels_ = channels;
        release_ = 1.0f - std::exp(-1.0f / (0.05f * static_cast<float>(output_rate)));
        gain_ = 1.0f;
        return converter_.configure(input_rate, output_rate, channels, quality);
    }

    bool process(const float* in, size_t in_frames, size_t& consumed, float* out, size_t capacity,
                 size_t& produced) {
        const bool ok = converter_.process(in, in_frames, consumed, out, capacity, produced);
        limit(out, produced);
        return ok;
    }

    size_t drain(float* out, size_t capacity) {
        const size_t produced = converter_.drain(out, capacity);
        limit(out, produced);
        return produced;
    }

    void reset() {
        converter_.clear();
        gain_ = 1.0f;
    }

private:
    void limit(float* samples, size_t frames) {
        constexpr float kCeiling = 0.999f;
        const size_t channels = static_cast<size_t>(channels_);
        for (size_t frame = 0; frame < frames; ++frame) {
            float* f = samples + frame * channels;
            float peak = 0.0f;
            for (size_t c = 0; c < channels; ++c) peak = std::max(peak, std::fabs(f[c]));
            const float target = peak > kCeiling ? kCeiling / peak : 1.0f;
            gain_ = target < gain_ ? target : gain_ + (1.0f - gain_) * release_;
            if (gain_ < 0.99999f) {
                for (size_t c = 0; c < channels; ++c) f[c] *= gain_;
            } else {
                gain_ = 1.0f;
            }
        }
    }

    SampleRateConverter converter_;
    int channels_ = 2;
    float release_ = 0.0005f;
    float gain_ = 1.0f;
};

MixerRateConverter* from_handle(jlong handle) {
    return reinterpret_cast<MixerRateConverter*>(static_cast<intptr_t>(handle));
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeCreateConverter(
    JNIEnv*, jobject, jint input_rate, jint output_rate, jint channels, jint quality) {
    auto converter = std::make_unique<MixerRateConverter>();
    const auto level = quality == 0 ? ResamplerQuality::kHigh : ResamplerQuality::kVeryHigh;
    if (!converter->configure(input_rate, output_rate, channels, level)) return 0;
    return static_cast<jlong>(reinterpret_cast<intptr_t>(converter.release()));
}

// Returns (consumed << 32) | produced, or -1 on failure.
extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_NativeSampleRateConverter_nativeProcess(
    JNIEnv* env, jobject, jlong handle, jobject input, jint input_frames, jobject output,
    jint output_capacity_frames) {
    auto* converter = from_handle(handle);
    auto* in = static_cast<float*>(env->GetDirectBufferAddress(input));
    auto* out = static_cast<float*>(env->GetDirectBufferAddress(output));
    if (converter == nullptr || in == nullptr || out == nullptr || input_frames < 0 ||
        output_capacity_frames < 0) {
        return -1;
    }
    size_t consumed = 0;
    size_t produced = 0;
    if (!converter->process(in, static_cast<size_t>(input_frames), consumed, out,
                            static_cast<size_t>(output_capacity_frames), produced)) {
        return -1;
    }
    return (static_cast<jlong>(consumed) << 32) | static_cast<jlong>(produced);
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_NativeSampleRateConverter_nativeDrain(
    JNIEnv* env, jobject, jlong handle, jobject output, jint output_capacity_frames) {
    auto* converter = from_handle(handle);
    auto* out = static_cast<float*>(env->GetDirectBufferAddress(output));
    if (converter == nullptr || out == nullptr || output_capacity_frames <= 0) return 0;
    return static_cast<jint>(converter->drain(out, static_cast<size_t>(output_capacity_frames)));
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_NativeSampleRateConverter_nativeReset(JNIEnv*, jobject, jlong handle) {
    if (auto* converter = from_handle(handle)) converter->reset();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_NativeSampleRateConverter_nativeRelease(JNIEnv*, jobject, jlong handle) {
    delete from_handle(handle);
}
