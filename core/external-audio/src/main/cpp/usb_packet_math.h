#pragma once

#include <algorithm>
#include <cstddef>
#include <cstdint>

// Pure isochronous timing and framing helpers shared by the engine, the probe and the host tests. Kotlin mirrors
// the packet-size rules in UsbPacketMath so the planner never offers a rate the engine rejects.
namespace inami::usb {

constexpr int kLengthPrefixBytes = 4;

// Full speed services every 1 ms frame; high speed every 2^(bInterval-1) microframes.
inline int intervals_per_second(bool high_speed, int interval) {
    if (!high_speed) return 1000;
    return std::max(1, 8000 >> std::clamp(interval - 1, 0, 7));
}

inline int payload_bytes(int raw_maximum_packet_size) {
    const int payload = raw_maximum_packet_size & 0x7ff;
    const int transactions = 1 + ((raw_maximum_packet_size >> 11) & 0x3);
    return payload * transactions;
}

inline int maximum_frames(int raw_maximum_packet_size, int frame_bytes, bool length_prefix) {
    if (frame_bytes <= 0) return 0;
    const int payload = payload_bytes(raw_maximum_packet_size) - (length_prefix ? kLengthPrefixBytes : 0);
    return std::max(0, payload / frame_bytes);
}

inline bool rate_fits(int rate, int raw_maximum_packet_size, int interval, int frame_bytes, bool high_speed,
                      bool length_prefix) {
    if (rate <= 0) return false;
    const int intervals = intervals_per_second(high_speed, interval);
    const int nominal = (rate + intervals - 1) / intervals;
    return nominal <= maximum_frames(raw_maximum_packet_size, frame_bytes, length_prefix);
}

/**
 * Frames per packet. Without feedback the rate is spread exactly: over any second the packets add up to `rate`
 * frames. With feedback (Q16.16 frames per service interval) the fractional remainder carries between packets.
 * Frames above the packet limit are carried rather than dropped so long-term timing stays exact.
 */
class PacketPacer {
public:
    void configure(int rate, int intervals_per_second, int maximum_frames) {
        rate_ = rate;
        intervals_ = std::max(1, intervals_per_second);
        maximum_frames_ = std::max(0, maximum_frames);
        reset();
    }

    void reset() {
        nominal_accumulator_ = 0;
        feedback_accumulator_ = 0;
    }

    int next(int64_t feedback_q16) {
        int frames;
        if (feedback_q16 > 0) {
            feedback_accumulator_ += feedback_q16;
            frames = static_cast<int>(feedback_accumulator_ >> 16);
            feedback_accumulator_ -= static_cast<int64_t>(frames) << 16;
        } else {
            nominal_accumulator_ += rate_;
            frames = static_cast<int>(nominal_accumulator_ / intervals_);
            nominal_accumulator_ %= intervals_;
        }
        if (frames > maximum_frames_) {
            const int excess = frames - maximum_frames_;
            if (feedback_q16 > 0) {
                feedback_accumulator_ += static_cast<int64_t>(excess) << 16;
            } else {
                nominal_accumulator_ += static_cast<int64_t>(excess) * intervals_;
            }
            frames = maximum_frames_;
        }
        return std::max(frames, 0);
    }

private:
    int rate_ = 0;
    int intervals_ = 1000;
    int maximum_frames_ = 0;
    int64_t nominal_accumulator_ = 0;
    int64_t feedback_accumulator_ = 0;
};

/**
 * Explicit feedback decoding (endpoint.c snd_usb_handle_sync_urb): full speed sends 10.14 in three bytes, high
 * speed 16.16 in four bytes per microframe. Some devices use the other layout; the shift that makes the value
 * plausible is found once and kept. Returns Q16.16 frames per service interval, or 0 when implausible.
 */
class FeedbackDecoder {
public:
    /** Known firmware faults, from quirks.c snd_usb_endpoint_start_quirk. */
    struct Faults {
        // Tenor 8802: the value jumps by a whole frame now and then.
        bool tenor = false;
        // Gets stuck a whole frame off, far beyond any real clock difference.
        bool snap = false;
        // Values to ignore at the start of a stream.
        int skip = 0;
    };

    void configure(int rate, int intervals_per_second, int microframes_per_interval) {
        configure(rate, intervals_per_second, microframes_per_interval, Faults{});
    }

    void configure(int rate, int intervals_per_second, int microframes_per_interval, Faults faults) {
        faults_ = faults;
        intervals_ = std::max(1, intervals_per_second);
        microframes_ = std::max(1, microframes_per_interval);
        nominal_q16_ = (static_cast<int64_t>(rate) << 16) / intervals_;
        shift_locked_ = false;
        shift_ = 0;
    }

    int64_t nominal_q16() const { return nominal_q16_; }

    int64_t decode(const uint8_t* data, int length) {
        if (data == nullptr || length < 3) return 0;
        int64_t raw = static_cast<int64_t>(data[0]) | (static_cast<int64_t>(data[1]) << 8) |
            (static_cast<int64_t>(data[2]) << 16);
        int64_t q16 = raw << 2;
        if (length >= 4) {
            raw |= static_cast<int64_t>(data[3]) << 24;
            q16 = raw;
        }
        if (q16 <= 0) return 0;
        if (faults_.skip > 0) {
            --faults_.skip;
            return 0;
        }
        if (faults_.tenor && length >= 4) {
            const int64_t nominal = nominal_q16_ / microframes_;
            if (q16 < nominal - 0x8000) {
                q16 += 0xf000;
            } else if (q16 > nominal + 0x8000) {
                q16 -= 0xf000;
            }
        }
        q16 *= microframes_;
        if (!shift_locked_) {
            for (int shift = -4; shift <= 4; ++shift) {
                if (plausible(apply(q16, shift))) {
                    shift_ = shift;
                    shift_locked_ = true;
                    break;
                }
            }
        }
        const int64_t value = apply(q16, shift_);
        if (!plausible(value)) {
            // The layout may have been learned from a bad first value, so the next one decides again.
            shift_locked_ = false;
            return 0;
        }
        const int64_t limit = nominal_q16_ / 128;
        if (faults_.snap && (value < nominal_q16_ - limit || value > nominal_q16_ + limit)) return nominal_q16_;
        return value;
    }

    bool plausible(int64_t value) const {
        return value > nominal_q16_ * 3 / 4 && value < nominal_q16_ * 5 / 4;
    }

private:
    static int64_t apply(int64_t value, int shift) { return shift >= 0 ? value << shift : value >> -shift; }

    int intervals_ = 1000;
    int microframes_ = 1;
    int64_t nominal_q16_ = 0;
    bool shift_locked_ = false;
    Faults faults_{};
    int shift_ = 0;
};

/**
 * Implicit feedback (implicit.c / endpoint.c): the DAC's own capture stream runs on the playback clock, so the
 * frames it delivers per service interval are the frames playback must send. Returns Q16.16 frames per playback
 * service interval for one completed capture transfer, or 0 if nothing usable arrived.
 */
inline int64_t implicit_feedback_q16(int64_t captured_frames, int captured_packets, int capture_intervals_per_second,
                                     int playback_intervals_per_second) {
    if (captured_frames <= 0 || captured_packets <= 0 || playback_intervals_per_second <= 0) return 0;
    return (captured_frames << 16) * capture_intervals_per_second /
        (static_cast<int64_t>(captured_packets) * playback_intervals_per_second);
}

/**
 * Transfers are sized by time. Packets come every 125 us on a high-speed bus, so a count that covers 8 ms at full
 * speed would cover only 1 ms there, and any scheduling delay on the phone would leave the DAC without audio.
 */
inline int packets_per_transfer(int requested, int intervals_per_second) {
    const int packets = std::clamp(requested, 2, 64);
    return std::clamp(packets * intervals_per_second / 4000, packets, 64);
}

inline int64_t smooth_feedback(int64_t previous, int64_t value) {
    return previous > 0 ? previous + (value - previous) / 8 : value;
}

}
