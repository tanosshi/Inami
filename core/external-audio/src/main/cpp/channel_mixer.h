#pragma once

#include <algorithm>
#include <cstddef>

namespace inami::audio {

/**
 * Folds Android's channel layouts (FL FR FC LFE BL BR [SL SR]) into what the DAC carries. Surround to stereo uses
 * the ITU-R BS.775 coefficients without LFE, scaled so a full-scale signal on every channel cannot clip; mono is
 * copied to both sides and stereo to mono is averaged. Other combinations keep the channels both sides share.
 */
class ChannelMixer {
public:
    void configure(int source_channels, int output_channels) {
        source_ = std::max(source_channels, 1);
        output_ = std::max(output_channels, 1);
    }

    bool active() const { return source_ != output_; }

    void mix(const float* in, float* out, size_t frames) const {
        for (size_t frame = 0; frame < frames; ++frame) {
            const float* s = in + frame * static_cast<size_t>(source_);
            float* d = out + frame * static_cast<size_t>(output_);
            if (output_ == 2 && source_ >= 6) {
                const float back_left = s[4];
                const float back_right = s[5];
                const float side_left = source_ >= 8 ? s[6] : 0.0f;
                const float side_right = source_ >= 8 ? s[7] : 0.0f;
                const float norm = source_ >= 8 ? kNorm71 : kNorm51;
                d[0] = (s[0] + kMinus3Db * (s[2] + back_left + side_left)) * norm;
                d[1] = (s[1] + kMinus3Db * (s[2] + back_right + side_right)) * norm;
            } else if (source_ == 1) {
                for (int c = 0; c < output_; ++c) d[c] = c < 2 ? s[0] : 0.0f;
            } else if (output_ == 1) {
                d[0] = (s[0] + s[1]) * 0.5f;
            } else {
                for (int c = 0; c < output_; ++c) d[c] = c < source_ ? s[c] : 0.0f;
            }
        }
    }

private:
    static constexpr float kMinus3Db = 0.70710678f;
    static constexpr float kNorm51 = 1.0f / (1.0f + 2.0f * kMinus3Db);
    static constexpr float kNorm71 = 1.0f / (1.0f + 3.0f * kMinus3Db);

    int source_ = 2;
    int output_ = 2;
};

}
