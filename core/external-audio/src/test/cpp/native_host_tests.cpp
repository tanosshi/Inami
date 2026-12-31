#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstring>
#include <vector>

#include "../../main/cpp/channel_mixer.h"
#include "../../main/cpp/dop_markers.h"
#include "../../main/cpp/pcm_convert.h"
#include "../../main/cpp/pcm_ring_buffer.h"
#include "../../main/cpp/usb_packet_math.h"

namespace {

int failures = 0;
int checks = 0;

#define EXPECT(condition)                                                              \
    do {                                                                               \
        ++checks;                                                                      \
        if (!(condition)) {                                                            \
            ++failures;                                                                \
            std::printf("FAIL %s:%d: %s\n", __FILE__, __LINE__, #condition);           \
        }                                                                              \
    } while (0)

using inami::audio::ChannelMixer;
using inami::audio::DopMarkerSequence;
using inami::audio::PcmPacker;
using inami::audio::PcmRingBuffer;
using inami::audio::SlotFormat;
using inami::audio::SourceEncoding;

void put_s16(uint8_t* p, int16_t v) {
    p[0] = static_cast<uint8_t>(v);
    p[1] = static_cast<uint8_t>(v >> 8);
}

void put_s24(uint8_t* p, int32_t v) {
    p[0] = static_cast<uint8_t>(v);
    p[1] = static_cast<uint8_t>(v >> 8);
    p[2] = static_cast<uint8_t>(v >> 16);
}

void put_f32(uint8_t* p, float v) { std::memcpy(p, &v, sizeof(v)); }

void test_integer_widening_is_exact() {
    const SlotFormat slots[] = {{2, 16}, {3, 24}, {4, 24}, {4, 32}};
    const int16_t values16[] = {0, 1, -1, 32767, -32768, 12345, -23456};
    for (const auto& slot : slots) {
        PcmPacker packer;
        packer.configure(SourceEncoding::kS16, slot, 1);
        for (int16_t value : values16) {
            uint8_t in[2];
            uint8_t out[4]{};
            put_s16(in, value);
            EXPECT(packer.pack(in, out, 1) == 0);
            EXPECT(inami::audio::read_slot(out, slot) == static_cast<int64_t>(value) << (slot.valid_bits - 16));
        }
    }
    const int32_t values24[] = {0, 1, -1, 8388607, -8388608, 1234567, -7654321};
    for (const auto& slot : {SlotFormat{3, 24}, SlotFormat{4, 24}, SlotFormat{4, 32}}) {
        PcmPacker packer;
        packer.configure(SourceEncoding::kS24Packed, slot, 1);
        for (int32_t value : values24) {
            uint8_t in[3];
            uint8_t out[4]{};
            put_s24(in, value);
            EXPECT(packer.pack(in, out, 1) == 0);
            EXPECT(inami::audio::read_slot(out, slot) == static_cast<int64_t>(value) << (slot.valid_bits - 24));
        }
    }
}

// Float produced from integers (value / 2^(bits-1)) must come back as the same integers.
void test_float_recovers_integers() {
    for (const auto& slot : {SlotFormat{2, 16}, SlotFormat{3, 24}, SlotFormat{4, 24}}) {
        PcmPacker packer;
        packer.configure(SourceEncoding::kFloat, slot, 1);
        const int64_t limit = int64_t{1} << (slot.valid_bits - 1);
        for (int64_t value = -limit; value < limit; value += slot.valid_bits == 16 ? 1 : 997) {
            uint8_t in[4];
            uint8_t out[4]{};
            put_f32(in, static_cast<float>(static_cast<double>(value) / static_cast<double>(limit)));
            EXPECT(packer.pack(in, out, 1) == 0);
            EXPECT(inami::audio::read_slot(out, slot) == value);
        }
    }
}

void test_frames_per_second_exact() {
    const int rates[] = {32000, 44100, 48000, 88200, 96000, 176400, 192000, 352800, 384000, 705600, 768000};
    for (bool high_speed : {false, true}) {
        for (int interval : {1, 2, 4}) {
            const int intervals = inami::usb::intervals_per_second(high_speed, interval);
            for (int rate : rates) {
                const int frame_bytes = 8;
                const int bytes = ((rate + intervals - 1) / intervals + 1) * frame_bytes;
                // wMaxPacketSize: 1023 bytes at full speed; up to three 1024-byte transactions at high speed.
                if (!high_speed && bytes > 1023) continue;
                if (high_speed && bytes > 3 * 1024) continue;
                const int transactions = (bytes + 1023) / 1024;
                const int max_packet = ((transactions - 1) << 11) | ((bytes + transactions - 1) / transactions);
                inami::usb::PacketPacer pacer;
                pacer.configure(rate, intervals, inami::usb::maximum_frames(max_packet, frame_bytes, false));
                const int seconds = 600;
                int64_t total = 0;
                bool every_second_exact = true;
                for (int second = 0; second < seconds; ++second) {
                    int64_t in_second = 0;
                    for (int packet = 0; packet < intervals; ++packet) in_second += pacer.next(0);
                    if (in_second != rate) every_second_exact = false;
                    total += in_second;
                }
                EXPECT(every_second_exact);
                EXPECT(total == static_cast<int64_t>(rate) * seconds);
            }
        }
    }
}

void test_rate_fits_matches_packet_limit() {
    // 384 kHz, 32-bit stereo on high speed: exactly 48 frames of 8 bytes fill a 384-byte packet.
    EXPECT(inami::usb::rate_fits(384000, 384, 1, 8, true, false));
    EXPECT(!inami::usb::rate_fits(384000, 383, 1, 8, true, false));
    // Full speed sends 1000 packets a second: 96 kHz, 24-bit stereo needs 576 bytes.
    EXPECT(inami::usb::rate_fits(96000, 582, 1, 6, false, false));
    EXPECT(!inami::usb::rate_fits(192000, 582, 1, 6, false, false));
    // A length prefix takes 4 bytes of the packet.
    EXPECT(!inami::usb::rate_fits(384000, 384, 1, 8, true, true));
    EXPECT(inami::usb::payload_bytes(0x1000 | 1024) == 3 * 1024);
}

void test_feedback_decoding() {
    // Full speed 10.14 in three bytes: 44.1 frames per 1 ms frame.
    {
        inami::usb::FeedbackDecoder decoder;
        decoder.configure(44100, 1000, 1);
        const uint32_t raw = static_cast<uint32_t>(44.1 * (1 << 14));
        const uint8_t data[3] = {static_cast<uint8_t>(raw), static_cast<uint8_t>(raw >> 8), static_cast<uint8_t>(raw >> 16)};
        const int64_t q16 = decoder.decode(data, 3);
        EXPECT(std::llabs(q16 - static_cast<int64_t>(44.1 * 65536)) < 8);
    }
    // High speed 16.16 per microframe, bInterval 1: 5.5125 frames.
    {
        inami::usb::FeedbackDecoder decoder;
        decoder.configure(44100, 8000, 1);
        const uint32_t raw = static_cast<uint32_t>(5.5125 * 65536);
        const uint8_t data[4] = {static_cast<uint8_t>(raw), static_cast<uint8_t>(raw >> 8), static_cast<uint8_t>(raw >> 16),
                                 static_cast<uint8_t>(raw >> 24)};
        EXPECT(std::llabs(decoder.decode(data, 4) - static_cast<int64_t>(raw)) < 2);
    }
    // A device reporting 16.16 shifted left by 2 (as some firmware does) is recognised and corrected.
    {
        inami::usb::FeedbackDecoder decoder;
        decoder.configure(48000, 8000, 1);
        const uint32_t raw = static_cast<uint32_t>(6.0 * 65536) << 2;
        const uint8_t data[4] = {static_cast<uint8_t>(raw), static_cast<uint8_t>(raw >> 8), static_cast<uint8_t>(raw >> 16),
                                 static_cast<uint8_t>(raw >> 24)};
        EXPECT(std::llabs(decoder.decode(data, 4) - static_cast<int64_t>(6.0 * 65536)) < 2);
    }
    {
        inami::usb::FeedbackDecoder decoder;
        decoder.configure(48000, 8000, 1);
        const uint8_t zero[4] = {0, 0, 0, 0};
        EXPECT(decoder.decode(zero, 4) == 0);
        EXPECT(decoder.decode(zero, 2) == 0);
    }
}

void test_faulty_feedback() {
    using inami::usb::FeedbackDecoder;
    auto feed = [](FeedbackDecoder& decoder, double frames) {
        const auto raw = static_cast<uint32_t>(std::llround(frames * 65536));
        const uint8_t data[4] = {static_cast<uint8_t>(raw), static_cast<uint8_t>(raw >> 8),
                                 static_cast<uint8_t>(raw >> 16), static_cast<uint8_t>(raw >> 24)};
        return static_cast<double>(decoder.decode(data, 4)) / 65536;
    };
    auto near = [](double a, double b, double by) { return std::abs(a - b) < by; };
    {
        // A bad first value must not decide the layout for the rest of the stream.
        FeedbackDecoder decoder;
        decoder.configure(48000, 8000, 1);
        feed(decoder, 12.0);
        feed(decoder, 6.001);
        EXPECT(near(feed(decoder, 6.001), 6.001, 0.001));
    }
    {
        FeedbackDecoder decoder;
        decoder.configure(44100, 8000, 1, {.tenor = true});
        EXPECT(near(feed(decoder, 5.5125), 5.5125, 0.001));
        EXPECT(near(feed(decoder, 6.5125), 5.5125, 0.07));
        EXPECT(near(feed(decoder, 4.5125), 5.5125, 0.07));
    }
    {
        FeedbackDecoder decoder;
        decoder.configure(48000, 1000, 1, {.snap = true});
        EXPECT(near(feed(decoder, 49.0), 48.0, 0.0001));
        EXPECT(near(feed(decoder, 48.02), 48.02, 0.001));
    }
    {
        FeedbackDecoder decoder;
        decoder.configure(48000, 8000, 1, {.skip = 2});
        EXPECT(feed(decoder, 5.0) == 0);
        EXPECT(feed(decoder, 5.0) == 0);
        EXPECT(near(feed(decoder, 6.0), 6.0, 0.0001));
    }
}

void test_transfers_cover_time() {
    using inami::usb::packets_per_transfer;
    EXPECT(packets_per_transfer(8, 1000) == 8);
    EXPECT(packets_per_transfer(8, 4000) == 8);
    EXPECT(packets_per_transfer(8, 8000) == 16);
    EXPECT(packets_per_transfer(64, 8000) == 64);
}

void test_implicit_feedback_sizing() {
    // Capture at 44.1 kHz on high speed delivers 5 or 6 frames per microframe; 8 packets carry 44 or 45 frames.
    const int64_t q16 = inami::usb::implicit_feedback_q16(44, 8, 8000, 8000);
    EXPECT(q16 == (int64_t{44} << 16) / 8);
    // Capture every microframe pacing playback every 8 microframes.
    EXPECT(inami::usb::implicit_feedback_q16(6 * 8, 8, 8000, 1000) == int64_t{48} << 16);
    EXPECT(inami::usb::implicit_feedback_q16(0, 8, 8000, 8000) == 0);
    inami::usb::PacketPacer pacer;
    pacer.configure(44100, 8000, 7);
    const int64_t measured = static_cast<int64_t>(44100.5 / 8000.0 * 65536.0);
    int64_t frames = 0;
    for (int packet = 0; packet < 8000 * 60; ++packet) frames += pacer.next(measured);
    EXPECT(std::llabs(frames - measured * 8000 * 60 / 65536) <= 1);
    EXPECT(std::llabs(frames - static_cast<int64_t>(44100.5 * 60)) <= 3);
}

uint8_t marker_of(const uint8_t* frame, int channel, int slot_bytes) {
    return frame[channel * slot_bytes + slot_bytes - 1];
}

void test_dop_markers_alternate_across_gaps() {
    for (int slot_bytes : {3, 4}) {
        DopMarkerSequence sequence;
        const int channels = 2;
        const size_t frame_bytes = static_cast<size_t>(channels * slot_bytes);
        std::vector<uint8_t> stream;
        auto append = [&](size_t frames, bool audio) {
            std::vector<uint8_t> block(frames * frame_bytes, 0x5A);
            if (audio) {
                sequence.stamp(block.data(), frames, channels, slot_bytes);
            } else {
                sequence.fill_idle(block.data(), frames, channels, slot_bytes);
            }
            stream.insert(stream.end(), block.begin(), block.end());
        };
        append(7, true);    // audio
        append(5, false);   // underrun
        append(3, true);    // audio resumes
        append(11, false);  // paused, kept alive
        append(1, true);    // after a flush
        append(4, false);
        const size_t frames = stream.size() / frame_bytes;
        bool alternating = true;
        bool channels_agree = true;
        for (size_t frame = 0; frame < frames; ++frame) {
            const uint8_t* base = stream.data() + frame * frame_bytes;
            const uint8_t expected = frame % 2 == 0 ? inami::audio::kDopMarkerA : inami::audio::kDopMarkerB;
            if (marker_of(base, 0, slot_bytes) != expected) alternating = false;
            if (marker_of(base, 1, slot_bytes) != marker_of(base, 0, slot_bytes)) channels_agree = false;
        }
        EXPECT(alternating);
        EXPECT(channels_agree);
        DopMarkerSequence idle;
        std::vector<uint8_t> silence(frame_bytes);
        idle.fill_idle(silence.data(), 1, channels, slot_bytes);
        EXPECT(silence[static_cast<size_t>(slot_bytes - 2)] == inami::audio::kDopIdle);
        EXPECT(silence[static_cast<size_t>(slot_bytes - 3)] == inami::audio::kDopIdle);
    }
}

void test_channel_mixing() {
    ChannelMixer mixer;
    mixer.configure(6, 2);
    const float full[6] = {1, 1, 1, 1, 1, 1};
    float out[2];
    mixer.mix(full, out, 1);
    EXPECT(std::fabs(out[0] - 1.0f) < 1e-5f && std::fabs(out[1] - 1.0f) < 1e-5f);
    const float centre[6] = {0, 0, 0.5f, 1, 0, 0};
    mixer.mix(centre, out, 1);
    EXPECT(std::fabs(out[0] - out[1]) < 1e-6f && out[0] > 0.0f);
    mixer.configure(8, 2);
    const float seven[8] = {1, 1, 1, 1, 1, 1, 1, 1};
    mixer.mix(seven, out, 1);
    EXPECT(std::fabs(out[0] - 1.0f) < 1e-5f);
    mixer.configure(1, 2);
    const float mono[1] = {0.25f};
    mixer.mix(mono, out, 1);
    EXPECT(out[0] == 0.25f && out[1] == 0.25f);
    mixer.configure(2, 2);
    EXPECT(!mixer.active());
    for (int channels = 3; channels <= 8; ++channels) {
        mixer.configure(channels, 2);
        for (int only = 0; only < channels; ++only) {
            float in[8]{};
            in[only] = 1.0f;
            mixer.mix(in, out, 1);
            const bool lfe = channels >= 6 && only == 3;
            EXPECT((out[0] + out[1] > 0.0f) == !lfe);
        }
    }
    float wide[20];
    mixer.configure(2, 20);
    const float stereo[2] = {0.25f, -0.5f};
    mixer.mix(stereo, wide, 1);
    EXPECT(wide[0] == 0.25f && wide[1] == -0.5f && wide[2] == 0.0f && wide[19] == 0.0f);
}

void test_ring_buffer() {
    PcmRingBuffer ring(10);
    const uint8_t data[8] = {1, 2, 3, 4, 5, 6, 7, 8};
    uint8_t out[16]{};
    EXPECT(ring.write(data, 8) == 8);
    EXPECT(ring.free_space() == 2);
    EXPECT(ring.write(data, 8) == 2);
    EXPECT(ring.read(out, 6) == 6);
    EXPECT(out[0] == 1 && out[5] == 6);
    EXPECT(ring.write(data, 8) == 6);  // wraps around
    EXPECT(ring.size() == 10);
    EXPECT(ring.read(out, 16) == 10);
    EXPECT(out[0] == 7 && out[1] == 8 && out[2] == 1 && out[3] == 2 && out[4] == 1 && out[9] == 6);
    ring.clear();
    EXPECT(ring.size() == 0 && ring.free_space() == 10);
}

}

int main() {
    test_integer_widening_is_exact();
    test_float_recovers_integers();
    test_frames_per_second_exact();
    test_rate_fits_matches_packet_limit();
    test_feedback_decoding();
    test_implicit_feedback_sizing();
    test_faulty_feedback();
    test_transfers_cover_time();
    test_dop_markers_alternate_across_gaps();
    test_channel_mixing();
    test_ring_buffer();
    std::printf("%d checks, %d failures\n", checks, failures);
    return failures == 0 ? 0 : 1;
}
