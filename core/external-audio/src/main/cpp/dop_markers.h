#pragma once

#include <cstddef>
#include <cstdint>

namespace inami::audio {

constexpr uint8_t kDopMarkerA = 0x05;
constexpr uint8_t kDopMarkerB = 0xFA;
constexpr uint8_t kDopIdle = 0x69;

/**
 * DoP frames carry an alternating 0x05/0xFA marker in the top byte of every channel's 24-bit word. A DAC leaves
 * DSD mode the moment two frames repeat a marker, so the engine owns the sequence: every frame that leaves for
 * the DAC (audio, idle silence after an underrun, pause or flush) gets the next marker in one unbroken chain.
 * Subslots are little-endian and MSB-justified, so the marker is the last byte of each subslot.
 */
class DopMarkerSequence {
public:
    void stamp(uint8_t* frames, size_t frame_count, int channels, int slot_bytes) {
        const size_t frame_bytes = static_cast<size_t>(channels) * static_cast<size_t>(slot_bytes);
        for (size_t frame = 0; frame < frame_count; ++frame) {
            uint8_t* base = frames + frame * frame_bytes;
            for (int channel = 0; channel < channels; ++channel) {
                base[static_cast<size_t>(channel * slot_bytes + slot_bytes - 1)] = next_;
            }
            advance();
        }
    }

    // Idle DoP silence: the marker plus 0x69 bit patterns, which decode to DSD silence.
    void fill_idle(uint8_t* frames, size_t frame_count, int channels, int slot_bytes) {
        const size_t frame_bytes = static_cast<size_t>(channels) * static_cast<size_t>(slot_bytes);
        for (size_t frame = 0; frame < frame_count; ++frame) {
            uint8_t* base = frames + frame * frame_bytes;
            for (int channel = 0; channel < channels; ++channel) {
                uint8_t* slot = base + static_cast<size_t>(channel * slot_bytes);
                for (int byte = 0; byte < slot_bytes; ++byte) slot[byte] = 0;
                slot[slot_bytes - 1] = next_;
                slot[slot_bytes - 2] = kDopIdle;
                slot[slot_bytes - 3] = kDopIdle;
            }
            advance();
        }
    }

    uint8_t next() const { return next_; }

private:
    void advance() { next_ = next_ == kDopMarkerA ? kDopMarkerB : kDopMarkerA; }

    uint8_t next_ = kDopMarkerA;
};

}
