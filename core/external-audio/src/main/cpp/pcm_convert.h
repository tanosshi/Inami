#pragma once

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdint>

namespace inami::audio {

// Encodings Kotlin hands to the engine. Values are shared with UsbAudioNativeBridge.
enum class SourceEncoding : int {
    kS16 = 1,
    kS24Packed = 2,
    kS32 = 3,
    kFloat = 4,
};

inline int source_bytes_per_sample(SourceEncoding encoding) {
    switch (encoding) {
        case SourceEncoding::kS16: return 2;
        case SourceEncoding::kS24Packed: return 3;
        case SourceEncoding::kS32:
        case SourceEncoding::kFloat: return 4;
    }
    return 0;
}

inline bool is_valid_source_encoding(int value) {
    return value >= static_cast<int>(SourceEncoding::kS16) &&
        value <= static_cast<int>(SourceEncoding::kFloat);
}

// One USB Audio subslot: little-endian, MSB-justified, `valid_bits` of resolution.
struct SlotFormat {
    int bytes = 4;
    int valid_bits = 24;
};

inline int32_t read_s24(const uint8_t* p) {
    const uint32_t raw = static_cast<uint32_t>(p[0]) |
        (static_cast<uint32_t>(p[1]) << 8) |
        (static_cast<uint32_t>(p[2]) << 16);
    return static_cast<int32_t>(raw << 8) >> 8;
}

inline int32_t read_s32(const uint8_t* p) {
    const uint32_t raw = static_cast<uint32_t>(p[0]) |
        (static_cast<uint32_t>(p[1]) << 8) |
        (static_cast<uint32_t>(p[2]) << 16) |
        (static_cast<uint32_t>(p[3]) << 24);
    return static_cast<int32_t>(raw);
}

inline float read_f32(const uint8_t* p) {
    float value;
    __builtin_memcpy(&value, p, sizeof(value));
    return value;
}

// Writes a sample already quantised to `slot.valid_bits` into the MSB-justified subslot.
inline void write_slot(uint8_t* out, int64_t value, const SlotFormat& slot) {
    const int pad = slot.bytes * 8 - slot.valid_bits;
    const uint32_t raw = static_cast<uint32_t>(static_cast<int64_t>(value) << pad);
    out[0] = static_cast<uint8_t>(raw);
    out[1] = static_cast<uint8_t>(raw >> 8);
    if (slot.bytes >= 3) out[2] = static_cast<uint8_t>(raw >> 16);
    if (slot.bytes >= 4) out[3] = static_cast<uint8_t>(raw >> 24);
}

inline int64_t read_slot(const uint8_t* in, const SlotFormat& slot) {
    uint32_t raw = static_cast<uint32_t>(in[0]) | (static_cast<uint32_t>(in[1]) << 8);
    if (slot.bytes >= 3) raw |= static_cast<uint32_t>(in[2]) << 16;
    if (slot.bytes >= 4) raw |= static_cast<uint32_t>(in[3]) << 24;
    const auto aligned = static_cast<int32_t>(raw << (32 - slot.bytes * 8));
    return aligned >> (32 - slot.valid_bits);
}

inline int64_t clamp_to_bits(int64_t value, int bits) {
    const int64_t maximum = (int64_t{1} << (bits - 1)) - 1;
    const int64_t minimum = -(int64_t{1} << (bits - 1));
    return std::clamp(value, minimum, maximum);
}

// Triangular dither, one generator per channel, sized in output LSBs.
class TpdfDither {
public:
    void configure(int channels) {
        channels_ = std::clamp(channels, 1, kMaxChannels);
        for (int c = 0; c < channels_; ++c) {
            state_[c] = 0x6D2B79F5u ^ (static_cast<uint32_t>(c + 1) * 0x9E3779B9u);
        }
    }

    double next(int channel) {
        const int c = channel < channels_ ? channel : 0;
        return uniform(c) - uniform(c);
    }

private:
    static constexpr int kMaxChannels = 8;

    double uniform(int c) {
        uint32_t s = state_[c];
        s ^= s << 13;
        s ^= s >> 17;
        s ^= s << 5;
        state_[c] = s;
        return static_cast<double>(s) / 4294967296.0;
    }

    int channels_ = 1;
    uint32_t state_[kMaxChannels]{};
};

/**
 * Converts source PCM into the DAC subslot format without touching the signal whenever the
 * destination has at least the source resolution: integers are widened by left shift and floats
 * are scaled by an exact power of two then rounded half-to-even (lrint), which recovers the original
 * integers produced by FFmpeg, MediaCodec and Media3's ToFloatPcmAudioProcessor bit for bit.
 * Samples that do not fit, integer or float, get TPDF dither. `inexact` counts samples that could not be carried losslessly so the
 * UI can report whether the stream is really bit-perfect.
 */
class PcmPacker {
public:
    void configure(SourceEncoding source, SlotFormat slot, int channels) {
        source_ = source;
        slot_ = slot;
        channels_ = std::max(channels, 1);
        dither_.configure(channels_);
        float_scale_ = std::ldexp(1.0, slot.valid_bits - 1);
    }

    // Packs `frames` interleaved frames; returns how many samples were not representable exactly.
    int64_t pack(const uint8_t* in, uint8_t* out, size_t frames) {
        const size_t samples = frames * static_cast<size_t>(channels_);
        const int in_bytes = source_bytes_per_sample(source_);
        const int bits = slot_.valid_bits;
        int64_t inexact = 0;
        int channel = 0;
        for (size_t i = 0; i < samples; ++i) {
            const uint8_t* p = in + i * static_cast<size_t>(in_bytes);
            int64_t value = 0;
            switch (source_) {
                case SourceEncoding::kS16:
                    value = rescale(static_cast<int16_t>(p[0] | (p[1] << 8)), 16, bits, channel, inexact);
                    break;
                case SourceEncoding::kS24Packed:
                    value = rescale(read_s24(p), 24, bits, channel, inexact);
                    break;
                case SourceEncoding::kS32:
                    value = rescale(read_s32(p), 32, bits, channel, inexact);
                    break;
                case SourceEncoding::kFloat:
                    value = from_float(read_f32(p), channel, inexact);
                    break;
            }
            write_slot(out + i * static_cast<size_t>(slot_.bytes), value, slot_);
            if (++channel == channels_) channel = 0;
        }
        return inexact;
    }

    // Quantises processed float samples (volume, resampling) with dither below 32 bits.
    void quantize(const float* in, uint8_t* out, size_t frames) {
        const size_t samples = frames * static_cast<size_t>(channels_);
        const bool dither = slot_.valid_bits < 32;
        int channel = 0;
        for (size_t i = 0; i < samples; ++i) {
            double scaled = static_cast<double>(sanitize(in[i])) * float_scale_;
            if (dither) scaled += dither_.next(channel);
            const int64_t value = clamp_to_bits(std::llrint(scaled), slot_.valid_bits);
            write_slot(out + i * static_cast<size_t>(slot_.bytes), value, slot_);
            if (++channel == channels_) channel = 0;
        }
    }

    // Decodes source PCM to normalised float for the processing path.
    void to_float(const uint8_t* in, float* out, size_t frames) const {
        const size_t samples = frames * static_cast<size_t>(channels_);
        const int in_bytes = source_bytes_per_sample(source_);
        for (size_t i = 0; i < samples; ++i) {
            const uint8_t* p = in + i * static_cast<size_t>(in_bytes);
            switch (source_) {
                case SourceEncoding::kS16:
                    out[i] = static_cast<float>(static_cast<int16_t>(p[0] | (p[1] << 8))) / 32768.0f;
                    break;
                case SourceEncoding::kS24Packed:
                    out[i] = static_cast<float>(read_s24(p)) / 8388608.0f;
                    break;
                case SourceEncoding::kS32:
                    out[i] = static_cast<float>(static_cast<double>(read_s32(p)) / 2147483648.0);
                    break;
                case SourceEncoding::kFloat:
                    out[i] = sanitize(read_f32(p));
                    break;
            }
        }
    }

    int output_frame_bytes() const { return slot_.bytes * channels_; }
    int input_frame_bytes() const { return source_bytes_per_sample(source_) * channels_; }

private:
    static float sanitize(float value) {
        if (!std::isfinite(value)) return 0.0f;
        return std::clamp(value, -1.0f, 1.0f);
    }

    int64_t rescale(int64_t value, int source_bits, int target_bits, int channel, int64_t& inexact) {
        if (target_bits >= source_bits) return value << (target_bits - source_bits);
        const int shift = source_bits - target_bits;
        const int64_t dropped_mask = (int64_t{1} << shift) - 1;
        if ((value & dropped_mask) == 0) return value >> shift;
        ++inexact;
        const double scaled = static_cast<double>(value) / static_cast<double>(int64_t{1} << shift) +
            dither_.next(channel);
        return clamp_to_bits(std::llrint(scaled), target_bits);
    }

    int64_t from_float(float sample, int channel, int64_t& inexact) {
        const float clean = std::isfinite(sample) ? sample : 0.0f;
        const double scaled = static_cast<double>(clean) * float_scale_;
        double rounded = std::nearbyint(scaled);
        if (rounded != scaled) {
            ++inexact;
            if (slot_.valid_bits < 32) rounded = std::nearbyint(scaled + dither_.next(channel));
        }
        const int64_t value = clamp_to_bits(static_cast<int64_t>(rounded), slot_.valid_bits);
        // +1.0f lands one step above full scale; that clip is expected, not a precision loss.
        if (value != static_cast<int64_t>(rounded) && clean < 1.0f && clean > -1.0f) ++inexact;
        return value;
    }

    SourceEncoding source_ = SourceEncoding::kS16;
    SlotFormat slot_{};
    int channels_ = 2;
    double float_scale_ = 8388608.0;
    TpdfDither dither_;
};

}  // namespace inami::audio
