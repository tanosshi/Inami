#pragma once

#include <algorithm>
#include <cstddef>

namespace inami::audio {

/**
 * Folds a song's channel layout into what the DAC carries. Surround becomes stereo with the ITU-R BS.775
 * coefficients without LFE, scaled so a full-scale signal on every channel cannot clip. Mono goes to both sides.
 * A DAC with more outputs plays the result on its first two, where its main speakers or headphones are.
 */
class ChannelMixer {
public:
    static constexpr int kMaxSources = 8;

    void configure(int source_channels, int output_channels) {
        source_ = std::clamp(source_channels, 1, kMaxSources);
        output_ = std::max(output_channels, 1);
        std::fill_n(&gains_[0][0], 2 * kMaxSources, 0.0f);
        if (source_ == 1) {
            gains_[0][0] = gains_[1][0] = 1.0f;
            return;
        }
        gains_[0][0] = gains_[1][1] = 1.0f;
        const auto both = [this](int channel, float gain) { gains_[0][channel] = gains_[1][channel] = gain; };
        const auto pair = [this](int left) { gains_[0][left] = gains_[1][left + 1] = kMinus3Db; };
        // The layouts of Android, FLAC and FFmpeg for each channel count.
        switch (source_) {
            case 3: both(2, kMinus3Db); break;                              // FL FR FC
            case 4: pair(2); break;                                         // FL FR BL BR
            case 5: both(2, kMinus3Db); pair(3); break;                     // FL FR FC BL BR
            case 6: both(2, kMinus3Db); pair(4); break;                     // FL FR FC LFE BL BR
            // FLAC and FFmpeg put the single back channel before the sides; Android's own order differs.
            case 7: both(2, kMinus3Db); both(4, 0.5f); pair(5); break;      // FL FR FC LFE BC SL SR
            case 8: both(2, kMinus3Db); pair(4); pair(6); break;            // FL FR FC LFE BL BR SL SR
            default: break;
        }
        float sum = 0.0f;
        for (float gain : gains_[0]) sum += gain;
        for (auto& side : gains_) {
            for (float& gain : side) gain /= sum;
        }
    }

    bool active() const { return source_ != output_; }

    void mix(const float* in, float* out, size_t frames) const {
        for (size_t frame = 0; frame < frames; ++frame) {
            const float* s = in + frame * static_cast<size_t>(source_);
            float* d = out + frame * static_cast<size_t>(output_);
            float left = 0.0f;
            float right = 0.0f;
            for (int c = 0; c < source_; ++c) {
                left += s[c] * gains_[0][c];
                right += s[c] * gains_[1][c];
            }
            if (output_ == 1) {
                d[0] = (left + right) * 0.5f;
                continue;
            }
            d[0] = left;
            d[1] = right;
            for (int c = 2; c < output_; ++c) d[c] = 0.0f;
        }
    }

private:
    static constexpr float kMinus3Db = 0.70710678f;

    int source_ = 2;
    int output_ = 2;
    float gains_[2][kMaxSources]{};
};

}  // namespace inami::audio
