#pragma once

#include <cstddef>

namespace inami::audio {

enum class ResamplerQuality : int {
    kHigh = 0,
    kVeryHigh = 1,
};

/**
 * libsoxr sinc resampler for DACs whose clocks cannot run the source rate (single-crystal parts or
 * rates the hardware lacks). Float in, float out, interleaved; only used when bit-perfect delivery
 * is physically impossible.
 */
class SampleRateConverter {
public:
    SampleRateConverter() = default;
    ~SampleRateConverter();
    SampleRateConverter(const SampleRateConverter&) = delete;
    SampleRateConverter& operator=(const SampleRateConverter&) = delete;

    bool configure(double input_rate, double output_rate, int channels, ResamplerQuality quality);

    // Processes up to `input_frames`; returns false on soxr failure.
    bool process(const float* input, size_t input_frames, size_t& consumed_frames,
                 float* output, size_t output_capacity_frames, size_t& produced_frames);

    // Drains the filter tail at end of stream. Returns produced frames.
    size_t drain(float* output, size_t output_capacity_frames);

    void clear();

    double ratio() const { return output_rate_ / input_rate_; }
    double delay_frames() const;

private:
    void* handle_ = nullptr;
    double input_rate_ = 1.0;
    double output_rate_ = 1.0;
    int channels_ = 2;
    ResamplerQuality quality_ = ResamplerQuality::kVeryHigh;
};

}  // namespace inami::audio
