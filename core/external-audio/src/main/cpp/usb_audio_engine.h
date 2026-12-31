#pragma once

#include <atomic>
#include <cstddef>
#include <cstdint>
#include <memory>
#include <mutex>
#include <thread>
#include <vector>

#include "channel_mixer.h"
#include "dop_markers.h"
#include "pcm_convert.h"
#include "pcm_ring_buffer.h"
#include "sample_rate_converter.h"
#include "usb_io.h"
#include "usb_packet_math.h"

struct usbdevfs_urb;

namespace inami::audio {

struct EngineConfig {
    int fd = -1;
    int interface_number = -1;
    int alternate_setting = -1;
    int endpoint_address = 0;
    int maximum_packet_size = 0;
    int interval = 1;
    int feedback_endpoint_address = 0;
    int feedback_maximum_packet_size = 0;
    int implicit_interface = -1;
    int implicit_alternate_setting = 0;
    int implicit_endpoint_address = 0;
    int implicit_maximum_packet_size = 0;
    int implicit_interval = 1;
    int implicit_frame_bytes = 0;
    usb::ClockRoute clock;
    int source_rate = 0;
    int output_rate = 0;
    int channels = 2;
    int source_channels = 2;
    SourceEncoding source_encoding = SourceEncoding::kS16;
    SlotFormat slot;
    ResamplerQuality quality = ResamplerQuality::kVeryHigh;
    int ring_buffer_frames = 0;
    int packets_per_urb = 8;
    int urb_count = 8;
    bool keep_alive_while_paused = true;
    // DoP silence must be idle frames, not PCM zeros, or the DAC drops out of DSD mode.
    bool dop = false;
    // Interfaces Kotlin already force-claimed on the same file description; the engine must not claim them again.
    std::vector<int> pre_claimed_interfaces;
};

enum StatIndex : int {
    kStatWrittenFrames = 0,
    kStatPlayedFrames,
    kStatBufferedFrames,
    kStatUnderruns,
    kStatPacketErrors,
    kStatShortTransfers,
    kStatLastError,
    kStatFeedbackErrors,
    kStatMeasuredRateMilliHz,
    kStatDriftPpm,
    kStatInexactSamples,
    kStatResampling,
    kStatKernelDriverDetached,
    kStatFeedbackMode,
    kStatHighSpeed,
    kStatClockReadbackRate,
    kStatClockRepairs,
    kStatCount,
};

enum FeedbackMode : int {
    kFeedbackNone = 0,
    kFeedbackExplicit = 1,
    kFeedbackImplicit = 2,
};

class UsbAudioEngine {
public:
    explicit UsbAudioEngine(const EngineConfig& config);
    ~UsbAudioEngine();
    UsbAudioEngine(const UsbAudioEngine&) = delete;
    UsbAudioEngine& operator=(const UsbAudioEngine&) = delete;

    int initialize();

    int64_t write(const uint8_t* source, size_t length);
    void play();
    void pause();
    void flush();
    void drain();
    void release();
    void set_volume(float volume);

    int64_t position_frames() const { return played_frames_.load(); }
    int64_t buffered_frames() const;
    bool stalled() const;
    bool drained() const { return drained_.load(); }
    std::vector<int64_t> stats() const;

    int clock_readback_rate();
    int repair_clock();

private:
    struct UrbSlot;
    struct FeedbackSlot;
    struct CaptureSlot;

    static int64_t now_ns();
    int prefill_frames() const;
    size_t write_direct(const uint8_t* source, size_t frames);
    size_t write_processed(const uint8_t* source, size_t frames);
    void push_float(const float* samples, size_t frames);
    void hold_resampler_tail();
    bool continue_after_drain();
    size_t read_tail(uint8_t* destination, size_t bytes);
    bool tail_pending() const;
    void apply_output_gain(uint8_t* data, size_t frames);
    void transfer_loop();
    bool prepare_streaming();
    int restart_interface();
    bool should_stream() const;
    void fill_slot(UrbSlot& slot, bool deliver_audio);
    void fill_silence(uint8_t* destination, size_t bytes);
    size_t fade_out_hole(uint8_t* destination, size_t frames);
    void apply_recovery_fade(uint8_t* data, size_t frames);
    void remember_last_frame(const uint8_t* data, size_t frames);
    int read_clock_rate_locked();
    bool submit(UrbSlot& slot, bool deliver_audio);
    bool submit_feedback();
    void submit_capture();
    void reap_available();
    void inspect_audio(UrbSlot& slot);
    void inspect_feedback(FeedbackSlot& slot);
    void inspect_capture(CaptureSlot& slot);
    void accept_feedback(int64_t value_q16);
    void discard_submitted();
    void release_interfaces();
    int setup_implicit_feedback();
    void forget_completed(void* completed);

    EngineConfig config_;
    int fd_ = -1;
    int max_packet_bytes_ = 0;
    int feedback_packet_bytes_ = 0;
    int intervals_per_second_ = 1000;
    int microframes_per_interval_ = 1;
    int packets_per_urb_ = 8;
    bool high_speed_ = false;
    int output_frame_bytes_ = 0;
    int input_frame_bytes_ = 0;
    int max_frames_per_packet_ = 0;
    int capture_intervals_per_second_ = 1000;
    bool resampling_ = false;
    bool length_prefix_ = false;
    usb::ClockOutcome clock_outcome_;
    usb::PacketPacer pacer_;
    usb::FeedbackDecoder feedback_decoder_;
    DopMarkerSequence dop_markers_;
    TpdfDither output_dither_;

    PcmPacker packer_;
    PcmPacker input_packer_;
    ChannelMixer mixer_;
    std::vector<float> float_mixed_;
    SampleRateConverter resampler_;
    PcmRingBuffer ring_;
    std::mutex writer_mutex_;
    // The resampler's last output, played after the ring: the ring is usually full when a song ends.
    mutable std::mutex tail_mutex_;
    std::vector<uint8_t> tail_;
    size_t tail_offset_ = 0;
    // Guarded by writer_mutex_: soxr was told that the song ended and takes no input until it is cleared.
    bool resampler_ended_ = false;
    std::vector<uint8_t> pack_scratch_;
    std::vector<float> float_input_;
    std::vector<float> float_output_;

    std::vector<std::unique_ptr<UrbSlot>> slots_;
    std::unique_ptr<FeedbackSlot> feedback_slot_;
    std::vector<std::unique_ptr<CaptureSlot>> capture_slots_;
    std::thread transfer_thread_;

    bool streaming_claimed_ = false;
    bool streaming_detached_ = false;
    bool control_claimed_ = false;
    bool control_detached_ = false;
    bool capture_claimed_ = false;
    bool capture_detached_ = false;

    // Double, because in single precision the glide stops just short of full volume and never is bit-perfect again.
    double applied_volume_ = 1.0;

    std::vector<uint8_t> last_output_frame_;
    bool last_frame_valid_ = false;
    int underrun_fade_frames_ = 8;
    int fade_out_frames_remaining_ = 0;
    int fade_in_frames_remaining_ = 0;
    bool hole_active_ = false;
    // Transfer thread only: streaming stopped on a DAC that must be set up again before it plays.
    bool interface_reset_due_ = false;
    int64_t underrun_episodes_ = 0;

    // Clock control traffic is rare and must never block the transfer thread, which never takes this lock.
    mutable std::mutex clock_mutex_;
    usb::ClockRoute clock_route_{};

    std::atomic<float> target_volume_{1.0f};
    std::atomic<bool> running_{false};
    std::atomic<bool> playing_{false};
    std::atomic<bool> primed_{false};
    std::atomic<bool> stream_started_{false};
    std::atomic<bool> draining_{false};
    std::atomic<bool> drained_{false};
    std::atomic<bool> released_{false};
    std::atomic<int> in_flight_{0};
    std::atomic<bool> feedback_in_flight_{false};
    std::atomic<int> captures_in_flight_{0};
    std::atomic<int64_t> feedback_q16_{0};
    std::atomic<uint64_t> epoch_{0};
    std::atomic<int64_t> written_frames_{0};
    std::atomic<int64_t> played_frames_{0};
    std::atomic<int64_t> underruns_{0};
    std::atomic<int64_t> packet_errors_{0};
    std::atomic<int64_t> short_transfers_{0};
    std::atomic<int64_t> feedback_errors_{0};
    std::atomic<int64_t> measured_rate_millihz_{0};
    std::atomic<int64_t> drift_ppm_{0};
    std::atomic<int64_t> inexact_samples_{0};
    std::atomic<int64_t> last_completion_ns_{0};
    // When transfers were last due to start; 0 while none are.
    std::atomic<int64_t> streaming_since_ns_{0};
    std::atomic<int64_t> last_error_{0};
    std::atomic<int64_t> clock_repairs_{0};
    std::atomic<int> settled_readback_{0};
};

}
