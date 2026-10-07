#pragma once

#include <cstddef>
#include <cstdint>
#include <vector>

namespace inami::audio {

class DsdToPcmConverter {
public:
    bool configure(int dsd_rate, int channels, int pcm_rate, float gain, bool limiter);

    size_t process(const uint8_t* in, size_t byte_frames, float* out, size_t out_capacity_frames);

    void reset();

    int pcm_rate() const { return pcm_rate_; }
    int taps() const { return groups_ * 8; }

private:
    void design_filter(double dsd_rate, double pass_hz, double stop_hz);
    void limit(float* frame);

    int channels_ = 2;
    int pcm_rate_ = 176'400;
    int bytes_per_output_ = 2;
    int groups_ = 0;
    int write_index_ = 0;
    int phase_ = 0;
    float gain_ = 1.0f;
    bool limiter_ = false;
    float limiter_gain_ = 1.0f;
    float limiter_release_ = 0.0f;
    std::vector<float> tables_;
    std::vector<uint8_t> history_;
};

}  // namespace inami::audio
