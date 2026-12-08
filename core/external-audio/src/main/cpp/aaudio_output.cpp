#include <jni.h>

#include <aaudio/AAudio.h>
#include <android/api-level.h>

#include <algorithm>
#include <atomic>
#include <cerrno>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <new>
#include <vector>

namespace {

// Status array shared with AaudioNativeBridge. Index 0 carries the failure code.
enum StatusField : int {
    kStatusError = 0,
    kStatusSharingMode,
    kStatusFormat,
    kStatusSampleRate,
    kStatusChannelCount,
    kStatusDeviceId,
    kStatusPerformanceMode,
    kStatusBufferCapacity,
    kStatusFramesPerBurst,
    kStatusCount,
};

// Source encodings, matching UsbPcmEncoding.nativeId.
enum Encoding : int {
    kEncodingS16 = 1,
    kEncodingS24Packed = 2,
    kEncodingS32 = 3,
    kEncodingFloat = 4,
};

constexpr size_t kMaxChunkFrames = 8192;
constexpr int64_t kWriteTimeoutNanos = 200'000'000LL;
constexpr int kTimeoutsBeforeStall = 3;
// AAUDIO_FORMAT_PCM_I32 only exists from Android 12; older releases widen to float instead.
constexpr int kFirstApiWithPcmI32 = 31;

struct Stream {
    AAudioStream* stream = nullptr;
    int channels = 2;
    int source_encoding = kEncodingS16;
    int source_sample_bytes = 2;
    int output_format = AAUDIO_FORMAT_PCM_I16;
    int output_sample_bytes = 2;
    int sample_rate = 0;
    std::atomic<float> volume{1.0f};
    std::atomic<int64_t> frames_written{0};
    std::atomic<int64_t> inexact_samples{0};
    std::atomic<int64_t> last_error{0};
    std::atomic<int> consecutive_timeouts{0};
    std::atomic<bool> stalled{false};
    std::atomic<bool> playing{false};
    std::mutex write_mutex;
    std::vector<uint8_t> converted;
};

Stream* from_handle(jlong handle) {
    return reinterpret_cast<Stream*>(static_cast<intptr_t>(handle));
}

int16_t load_s16(const uint8_t* source) {
    int16_t value = 0;
    std::memcpy(&value, source, sizeof(value));
    return value;
}

int32_t load_s24(const uint8_t* source) {
    const uint32_t raw = static_cast<uint32_t>(source[0]) |
        (static_cast<uint32_t>(source[1]) << 8) |
        (static_cast<uint32_t>(source[2]) << 16);
    return static_cast<int32_t>(raw << 8) >> 8;
}

int32_t load_s32(const uint8_t* source) {
    int32_t value = 0;
    std::memcpy(&value, source, sizeof(value));
    return value;
}

float load_float(const uint8_t* source) {
    float value = 0.0f;
    std::memcpy(&value, source, sizeof(value));
    return value;
}

void store_s16(uint8_t* destination, int value) {
    const auto sample = static_cast<int16_t>(std::clamp(value, -32768, 32767));
    std::memcpy(destination, &sample, sizeof(sample));
}

void store_s32(uint8_t* destination, int32_t value) {
    std::memcpy(destination, &value, sizeof(value));
}

void store_float(uint8_t* destination, float value) {
    std::memcpy(destination, &value, sizeof(value));
}

int32_t scale_int32(int32_t sample, float gain, double limit) {
    const double scaled = static_cast<double>(sample) * static_cast<double>(gain);
    return static_cast<int32_t>(std::lround(std::clamp(scaled, -limit, limit)));
}

/**
 * Packs interleaved source PCM into the format the stream was granted. Unity gain is a straight copy (24-bit
 * sources are only widened into their 32-bit slots), so a bit-perfect route never alters a sample.
 */
const uint8_t* convert(Stream& state, const uint8_t* input, size_t frames) {
    const float gain = state.volume.load(std::memory_order_relaxed);
    const bool unity = gain >= 0.9999f;
    const size_t samples = frames * static_cast<size_t>(state.channels);
    const size_t output_bytes = samples * static_cast<size_t>(state.output_sample_bytes);
    if (state.converted.size() < output_bytes) state.converted.resize(output_bytes);
    uint8_t* out = state.converted.data();
    const bool widening_to_float = state.output_format == AAUDIO_FORMAT_PCM_FLOAT;
    // A 32-bit integer source cannot fit a float mantissa, so that path is never exact.
    if (!unity || (state.source_encoding == kEncodingS32 && widening_to_float)) {
        state.inexact_samples.fetch_add(static_cast<int64_t>(samples), std::memory_order_relaxed);
    }

    switch (state.source_encoding) {
        case kEncodingS16:
            if (unity) {
                std::memcpy(out, input, output_bytes);
                break;
            }
            for (size_t index = 0; index < samples; ++index) {
                store_s16(out + index * 2, static_cast<int>(std::lround(load_s16(input + index * 2) * gain)));
            }
            break;
        case kEncodingS24Packed:
            for (size_t index = 0; index < samples; ++index) {
                const int32_t sample = load_s24(input + index * 3);
                if (state.output_format == AAUDIO_FORMAT_PCM_I32) {
                    const int32_t scaled = unity ? sample : scale_int32(sample, gain, 8'388'607.0);
                    store_s32(out + index * 4, scaled << 8);
                } else {
                    const float scaled = static_cast<float>(sample) / 8'388'608.0f * gain;
                    store_float(out + index * 4, std::clamp(scaled, -1.0f, 1.0f));
                }
            }
            break;
        case kEncodingS32:
            if (state.output_format == AAUDIO_FORMAT_PCM_I32) {
                if (unity) {
                    std::memcpy(out, input, output_bytes);
                    break;
                }
                for (size_t index = 0; index < samples; ++index) {
                    store_s32(out + index * 4, scale_int32(load_s32(input + index * 4), gain, 2'147'483'647.0));
                }
                break;
            }
            for (size_t index = 0; index < samples; ++index) {
                const float scaled = static_cast<float>(load_s32(input + index * 4)) / 2'147'483'648.0f * gain;
                store_float(out + index * 4, std::clamp(scaled, -1.0f, 1.0f));
            }
            break;
        case kEncodingFloat:
            if (unity) {
                std::memcpy(out, input, output_bytes);
                break;
            }
            for (size_t index = 0; index < samples; ++index) {
                store_float(out + index * 4, std::clamp(load_float(input + index * 4) * gain, -1.0f, 1.0f));
            }
            break;
        default:
            std::memset(out, 0, output_bytes);
            break;
    }
    return out;
}

aaudio_format_t format_for_encoding(int encoding, int api_level) {
    switch (encoding) {
        case kEncodingS16:
            return AAUDIO_FORMAT_PCM_I16;
        case kEncodingS24Packed:
        case kEncodingS32:
            return api_level >= kFirstApiWithPcmI32 ? AAUDIO_FORMAT_PCM_I32 : AAUDIO_FORMAT_PCM_FLOAT;
        case kEncodingFloat:
            return AAUDIO_FORMAT_PCM_FLOAT;
        default:
            return AAUDIO_FORMAT_UNSPECIFIED;
    }
}

int sample_bytes_for_format(aaudio_format_t format) {
    switch (format) {
        case AAUDIO_FORMAT_PCM_I16:
            return 2;
        case AAUDIO_FORMAT_PCM_I32:
        case AAUDIO_FORMAT_PCM_FLOAT:
            return 4;
        default:
            return 0;
    }
}

int source_sample_bytes_for_encoding(int encoding) {
    switch (encoding) {
        case kEncodingS16:
            return 2;
        case kEncodingS24Packed:
            return 3;
        case kEncodingS32:
        case kEncodingFloat:
            return 4;
        default:
            return 0;
    }
}

void publish_status(JNIEnv* env, jlongArray status, const jlong (&values)[kStatusCount]) {
    if (status != nullptr && env->GetArrayLength(status) >= kStatusCount) {
        env->SetLongArrayRegion(status, 0, kStatusCount, values);
    }
}

jint write_frames(Stream& state, const uint8_t* data, size_t length) {
    if (state.stream == nullptr) return -EIO;
    const size_t source_frame_bytes = static_cast<size_t>(state.channels) *
        static_cast<size_t>(state.source_sample_bytes);
    if (source_frame_bytes == 0) return -EINVAL;
    const size_t available = length / source_frame_bytes;
    if (available == 0) return 0;

    std::lock_guard<std::mutex> lock(state.write_mutex);
    size_t consumed = 0;
    while (consumed < available) {
        const size_t chunk = std::min(available - consumed, kMaxChunkFrames);
        const uint8_t* input = data + consumed * source_frame_bytes;
        const uint8_t* output = convert(state, input, chunk);
        int32_t written = AAudioStream_write(
            state.stream, output, static_cast<int32_t>(chunk), kWriteTimeoutNanos);
        if (written == AAUDIO_ERROR_TIMEOUT) {
            written = AAudioStream_write(
                state.stream, output, static_cast<int32_t>(chunk), kWriteTimeoutNanos);
        }
        if (written < 0) {
            if (written == AAUDIO_ERROR_DISCONNECTED) {
                state.last_error.store(-ENODEV);
                return consumed > 0 ? static_cast<jint>(consumed) : -ENODEV;
            }
            state.last_error.store(written);
            if (written == AAUDIO_ERROR_TIMEOUT &&
                state.consecutive_timeouts.fetch_add(1) + 1 >= kTimeoutsBeforeStall) {
                state.stalled.store(true);
            }
            return consumed > 0 ? static_cast<jint>(consumed) : -EIO;
        }
        state.consecutive_timeouts.store(0);
        state.stalled.store(false);
        state.last_error.store(0);
        state.frames_written.fetch_add(written, std::memory_order_relaxed);
        consumed += static_cast<size_t>(written);
        if (written < static_cast<int32_t>(chunk)) break;
    }
    return static_cast<jint>(consumed);
}

}  // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativeOpen(
    JNIEnv* env, jobject, jint sample_rate, jint channels, jint encoding,
    jint frames_per_burst, jlongArray status) {
    jlong values[kStatusCount] = {0};
    auto fail = [env, status, &values](jint code) -> jlong {
        values[kStatusError] = code;
        publish_status(env, status, values);
        return 0;
    };
    const aaudio_format_t format = format_for_encoding(encoding, android_get_device_api_level());
    if (format == AAUDIO_FORMAT_UNSPECIFIED || sample_rate <= 0 || channels < 1 || channels > 8) {
        return fail(-EINVAL);
    }
    AAudioStreamBuilder* builder = nullptr;
    if (AAudio_createStreamBuilder(&builder) != AAUDIO_OK || builder == nullptr) {
        return fail(-EIO);
    }
    const int32_t capacity = std::max<int32_t>(frames_per_burst * 2, sample_rate / 10);
    AAudioStreamBuilder_setDirection(builder, AAUDIO_DIRECTION_OUTPUT);
    AAudioStreamBuilder_setSharingMode(builder, AAUDIO_SHARING_MODE_EXCLUSIVE);
    AAudioStreamBuilder_setFormat(builder, format);
    AAudioStreamBuilder_setSampleRate(builder, sample_rate);
    AAudioStreamBuilder_setChannelCount(builder, channels);
    AAudioStreamBuilder_setPerformanceMode(builder, AAUDIO_PERFORMANCE_MODE_LOW_LATENCY);
    AAudioStreamBuilder_setBufferCapacityInFrames(builder, capacity);
    AAudioStream* stream = nullptr;
    const aaudio_result_t result = AAudioStreamBuilder_openStream(builder, &stream);
    AAudioStreamBuilder_delete(builder);
    if (result != AAUDIO_OK || stream == nullptr) {
        if (stream != nullptr) AAudioStream_close(stream);
        return fail(result != AAUDIO_OK ? static_cast<jint>(result) : -EIO);
    }

    const aaudio_sharing_mode_t sharing = AAudioStream_getSharingMode(stream);
    const aaudio_format_t granted_format = AAudioStream_getFormat(stream);
    const int32_t granted_rate = AAudioStream_getSampleRate(stream);
    const int32_t granted_channels = AAudioStream_getChannelCount(stream);
    values[kStatusSharingMode] = sharing;
    values[kStatusFormat] = granted_format;
    values[kStatusSampleRate] = granted_rate;
    values[kStatusChannelCount] = granted_channels;
    values[kStatusDeviceId] = AAudioStream_getDeviceId(stream);
    values[kStatusPerformanceMode] = AAudioStream_getPerformanceMode(stream);
    values[kStatusBufferCapacity] = AAudioStream_getBufferCapacityInFrames(stream);
    values[kStatusFramesPerBurst] = AAudioStream_getFramesPerBurst(stream);

    // Never hand back a stream Android quietly opened as shared or at another format: that is the mixer again.
    if (sharing != AAUDIO_SHARING_MODE_EXCLUSIVE || granted_format != format ||
        granted_rate != sample_rate || granted_channels != channels) {
        AAudioStream_requestStop(stream);
        AAudioStream_close(stream);
        return fail(-EACCES);
    }

    auto* state = new (std::nothrow) Stream();
    if (state == nullptr) {
        AAudioStream_requestStop(stream);
        AAudioStream_close(stream);
        return fail(-ENOMEM);
    }
    state->stream = stream;
    state->channels = granted_channels;
    state->source_encoding = encoding;
    state->source_sample_bytes = source_sample_bytes_for_encoding(encoding);
    state->output_format = granted_format;
    state->output_sample_bytes = sample_bytes_for_format(granted_format);
    state->sample_rate = granted_rate;
    state->converted.resize(kMaxChunkFrames * static_cast<size_t>(granted_channels) *
        static_cast<size_t>(state->output_sample_bytes));
    values[kStatusError] = 0;
    publish_status(env, status, values);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(state));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativeWrite(
    JNIEnv* env, jobject, jlong handle, jobject buffer, jint offset, jint length) {
    Stream* state = from_handle(handle);
    auto* base = static_cast<uint8_t*>(env->GetDirectBufferAddress(buffer));
    const jlong capacity = env->GetDirectBufferCapacity(buffer);
    if (state == nullptr || base == nullptr || offset < 0 || length < 0 ||
        static_cast<jlong>(offset) + length > capacity) {
        return -EINVAL;
    }
    return write_frames(*state, base + offset, static_cast<size_t>(length));
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativePlay(JNIEnv*, jobject, jlong handle) {
    Stream* state = from_handle(handle);
    if (state == nullptr || state->stream == nullptr) return;
    if (AAudioStream_requestStart(state->stream) == AAUDIO_OK) state->playing.store(true);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativePause(JNIEnv*, jobject, jlong handle) {
    Stream* state = from_handle(handle);
    if (state == nullptr || state->stream == nullptr) return;
    AAudioStream_requestPause(state->stream);
    state->playing.store(false);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativeFlush(JNIEnv*, jobject, jlong handle) {
    Stream* state = from_handle(handle);
    if (state == nullptr || state->stream == nullptr) return;
    AAudioStream_requestFlush(state->stream);
    if (state->playing.load()) AAudioStream_requestStart(state->stream);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativeDrain(JNIEnv*, jobject, jlong handle) {
    Stream* state = from_handle(handle);
    if (state == nullptr) return;
    // Writes block until AAudio has the frames, so nothing is pending beyond the device's own buffer.
    state->playing.store(false);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativeSetVolume(
    JNIEnv*, jobject, jlong handle, jfloat volume) {
    if (Stream* state = from_handle(handle)) state->volume.store(std::clamp(volume, 0.0f, 1.0f));
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativeRelease(JNIEnv*, jobject, jlong handle) {
    Stream* state = from_handle(handle);
    if (state == nullptr) return;
    if (state->stream != nullptr) {
        AAudioStream_requestStop(state->stream);
        AAudioStream_close(state->stream);
        state->stream = nullptr;
    }
    delete state;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativePositionFrames(JNIEnv*, jobject, jlong handle) {
    Stream* state = from_handle(handle);
    if (state == nullptr || state->stream == nullptr) return 0;
    const int64_t written = AAudioStream_getFramesWritten(state->stream);
    const int32_t buffered = AAudioStream_getBufferSizeInFrames(state->stream);
    return std::max<int64_t>(0, written - buffered);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativeIsStalled(JNIEnv*, jobject, jlong handle) {
    Stream* state = from_handle(handle);
    return state != nullptr && state->stalled.load() ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_tanos_inami_externalaudio_AaudioNativeBridge_nativeStats(JNIEnv* env, jobject, jlong handle) {
    jlong values[16] = {0};
    Stream* state = from_handle(handle);
    if (state != nullptr && state->stream != nullptr) {
        const int64_t written = AAudioStream_getFramesWritten(state->stream);
        const int32_t buffered = AAudioStream_getBufferSizeInFrames(state->stream);
        values[0] = written;
        values[1] = std::max<int64_t>(0, written - buffered);
        values[2] = buffered;
        values[3] = AAudioStream_getXRunCount(state->stream);
        values[6] = state->last_error.load();
        values[10] = state->inexact_samples.load();
        values[15] = state->sample_rate;
    }
    jlongArray result = env->NewLongArray(16);
    if (result != nullptr) env->SetLongArrayRegion(result, 0, 16, values);
    return result;
}
