#include "dsd_converter.h"

#include <algorithm>
#include <cmath>

namespace inami::audio {
namespace {

constexpr double kStopbandAttenuationDb = 110.0;
constexpr int kMaxTaps = 16'384;
constexpr uint8_t kDsdSilence = 0x69;
constexpr double kPi = 3.14159265358979323846;

double bessel_i0(double x) {
    double sum = 1.0;
    double term = 1.0;
    const double half = x / 2.0;
    for (int k = 1; k < 64; ++k) {
        term *= (half / k) * (half / k);
        sum += term;
        if (term < sum * 1e-17) break;
    }
    return sum;
}

}  // namespace

bool DsdToPcmConverter::configure(int dsd_rate, int channels, int pcm_rate, float gain, bool limiter) {
    if (dsd_rate <= 0 || channels <= 0 || pcm_rate <= 0 || dsd_rate % pcm_rate != 0) return false;
    const int decimation = dsd_rate / pcm_rate;
    if (decimation % 8 != 0) return false;
    channels_ = channels;
    pcm_rate_ = pcm_rate;
    bytes_per_output_ = decimation / 8;
    gain_ = gain;
    limiter_ = limiter;
    limiter_release_ = 1.0f - std::exp(-1.0f / (0.05f * static_cast<float>(pcm_rate)));

    // Keep the audio band, and stop early enough that what aliases back lands above it.
    const double pass = pcm_rate <= 96'000 ? 24'000.0 : 30'000.0;
    const double stop = std::min(static_cast<double>(pcm_rate) - pass, 80'000.0);
    design_filter(dsd_rate, pass, stop);
    reset();
    return groups_ > 0;
}

void DsdToPcmConverter::design_filter(double dsd_rate, double pass_hz, double stop_hz) {
    const double transition = 2.0 * kPi * (stop_hz - pass_hz) / dsd_rate;
    int taps = static_cast<int>(std::ceil((kStopbandAttenuationDb - 8.0) / (2.285 * transition))) + 1;
    taps = std::clamp((taps + 7) / 8 * 8, 64, kMaxTaps);
    groups_ = taps / 8;

    const double beta = 0.1102 * (kStopbandAttenuationDb - 8.7);
    const double cutoff = (pass_hz + stop_hz) / 2.0 / dsd_rate;
    const double centre = (taps - 1) / 2.0;
    const double window_norm = bessel_i0(beta);
    std::vector<double> h(static_cast<size_t>(taps));
    double sum = 0.0;
    for (int k = 0; k < taps; ++k) {
        const double n = k - centre;
        const double sinc = n == 0.0 ? 2.0 * cutoff : std::sin(2.0 * kPi * cutoff * n) / (kPi * n);
        const double ratio = n / centre;
        const double window = bessel_i0(beta * std::sqrt(std::max(0.0, 1.0 - ratio * ratio))) / window_norm;
        h[static_cast<size_t>(k)] = sinc * window;
        sum += h[static_cast<size_t>(k)];
    }
    for (double& tap : h) tap /= sum;

    // tables_[g][byte]: contribution of the byte `g` bytes back in time. Within a byte the MSB is the
    // oldest sample, so bit j (from the MSB) sits at filter index 8g + 7 - j.
    tables_.assign(static_cast<size_t>(groups_) * 256, 0.0f);
    for (int g = 0; g < groups_; ++g) {
        for (int byte = 0; byte < 256; ++byte) {
            double acc = 0.0;
            for (int j = 0; j < 8; ++j) {
                const bool one = (byte >> (7 - j)) & 1;
                acc += h[static_cast<size_t>(8 * g + 7 - j)] * (one ? 1.0 : -1.0);
            }
            tables_[static_cast<size_t>(g) * 256 + static_cast<size_t>(byte)] = static_cast<float>(acc);
        }
    }
}

void DsdToPcmConverter::reset() {
    // DSD idle pattern averages to zero, so the filter starts from silence rather than a DC step.
    history_.assign(static_cast<size_t>(channels_) * static_cast<size_t>(groups_) * 2, kDsdSilence);
    write_index_ = 0;
    phase_ = 0;
    limiter_gain_ = 1.0f;
}

size_t DsdToPcmConverter::process(const uint8_t* in, size_t byte_frames, float* out, size_t out_capacity_frames) {
    const size_t channels = static_cast<size_t>(channels_);
    const size_t groups = static_cast<size_t>(groups_);
    size_t produced = 0;
    for (size_t frame = 0; frame < byte_frames; ++frame) {
        // Double-written ring: the latest `groups` bytes are always contiguous.
        for (size_t c = 0; c < channels; ++c) {
            uint8_t* ring = history_.data() + c * groups * 2;
            const uint8_t value = in[frame * channels + c];
            ring[write_index_] = value;
            ring[static_cast<size_t>(write_index_) + groups] = value;
        }
        const int newest = write_index_;
        write_index_ = (write_index_ + 1) % groups_;
        if (++phase_ < bytes_per_output_) continue;
        phase_ = 0;
        if (produced == out_capacity_frames) break;

        float* target = out + produced * channels;
        for (size_t c = 0; c < channels; ++c) {
            const uint8_t* ring = history_.data() + c * groups * 2 + static_cast<size_t>(newest) + groups;
            double acc = 0.0;
            for (size_t g = 0; g < groups; ++g) {
                acc += tables_[g * 256 + *(ring - g)];
            }
            target[c] = static_cast<float>(acc) * gain_;
        }
        if (limiter_) limit(target);
        ++produced;
    }
    return produced;
}

void DsdToPcmConverter::limit(float* frame) {
    constexpr float kCeiling = 0.999f;
    float peak = 0.0f;
    for (int c = 0; c < channels_; ++c) peak = std::max(peak, std::fabs(frame[c]));
    const float target = peak > kCeiling ? kCeiling / peak : 1.0f;
    limiter_gain_ = target < limiter_gain_ ? target : limiter_gain_ + (1.0f - limiter_gain_) * limiter_release_;
    if (limiter_gain_ < 0.99999f) {
        for (int c = 0; c < channels_; ++c) frame[c] *= limiter_gain_;
    } else {
        limiter_gain_ = 1.0f;
    }
}

}  // namespace inami::audio
