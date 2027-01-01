#include "usb_audio_engine.h"

#include <algorithm>
#include <cerrno>
#include <chrono>
#include <cmath>
#include <cstring>
#include <linux/usbdevice_fs.h>
#include <poll.h>
#include <sys/ioctl.h>
#include <sys/resource.h>
#include <unistd.h>

#include "usb_quirks.h"

namespace inami::audio {
namespace {

constexpr int kPollTimeoutMs = 20;
constexpr int kUrgentAudioPriority = -19;
constexpr int kProcessChunkFrames = 2048;
constexpr int64_t kStallTimeoutNs = 750'000'000;
constexpr int kExitReapAttempts = 200;
constexpr int kCaptureUrbCount = 4;

usbdevfs_urb* make_iso_urb(std::unique_ptr<uint8_t[]>& storage, int packets, int endpoint, void* context) {
    const size_t size = sizeof(usbdevfs_urb) + static_cast<size_t>(packets) * sizeof(usbdevfs_iso_packet_desc);
    storage = std::make_unique<uint8_t[]>(size);
    std::memset(storage.get(), 0, size);
    auto* urb = reinterpret_cast<usbdevfs_urb*>(storage.get());
    urb->type = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint = static_cast<unsigned char>(endpoint);
    urb->flags = USBDEVFS_URB_ISO_ASAP;
    urb->number_of_packets = packets;
    urb->usercontext = context;
    return urb;
}

void reset_urb(usbdevfs_urb* urb) {
    urb->status = 0;
    urb->error_count = 0;
    urb->actual_length = 0;
    for (int packet = 0; packet < urb->number_of_packets; ++packet) {
        urb->iso_frame_desc[packet].status = 0;
        urb->iso_frame_desc[packet].actual_length = 0;
    }
}

}

struct UsbAudioEngine::UrbSlot {
    std::unique_ptr<uint8_t[]> storage;
    std::vector<uint8_t> data;
    usbdevfs_urb* urb = nullptr;
    bool submitted = false;
    size_t audio_bytes = 0;
    uint64_t epoch = 0;
};

struct UsbAudioEngine::FeedbackSlot {
    std::unique_ptr<uint8_t[]> storage;
    uint8_t data[8]{};
    usbdevfs_urb* urb = nullptr;
    bool submitted = false;
};

struct UsbAudioEngine::CaptureSlot {
    std::unique_ptr<uint8_t[]> storage;
    std::vector<uint8_t> data;
    usbdevfs_urb* urb = nullptr;
    bool submitted = false;
};

UsbAudioEngine::UsbAudioEngine(const EngineConfig& config)
    : config_(config),
      ring_(static_cast<size_t>(std::max(config.ring_buffer_frames, 1024)) *
            static_cast<size_t>(std::max(config.slot.bytes * config.channels, 1))) {}

UsbAudioEngine::~UsbAudioEngine() {
    release();
}

int64_t UsbAudioEngine::now_ns() {
    return std::chrono::duration_cast<std::chrono::nanoseconds>(
               std::chrono::steady_clock::now().time_since_epoch())
        .count();
}

int UsbAudioEngine::initialize() {
    if (config_.interface_number < 0 || config_.alternate_setting < 0 || config_.endpoint_address <= 0 ||
        config_.maximum_packet_size <= 0 || config_.output_rate <= 0 || config_.source_rate <= 0 ||
        config_.channels <= 0 || config_.source_channels <= 0 || config_.slot.bytes < 2 || config_.slot.bytes > 4 ||
        config_.slot.valid_bits < 16 || config_.slot.valid_bits > config_.slot.bytes * 8) {
        return -EINVAL;
    }
    fd_ = usb::duplicate_fd(config_.fd);
    if (fd_ < 0) return usb::negative_errno();
    const int quirks = config_.clock.quirks;
    usb::ControlDelayScope delays(quirks);

    high_speed_ = usb::is_high_speed(fd_);
    intervals_per_second_ = usb::intervals_per_second(high_speed_, config_.interval);
    microframes_per_interval_ = high_speed_ ? std::max(1, 8000 / intervals_per_second_) : 1;
    packets_per_urb_ = usb::packets_per_transfer(config_.packets_per_urb, intervals_per_second_);
    length_prefix_ = quirks & usb::quirk::kTxLengthPrefix;
    max_packet_bytes_ = usb::payload_bytes(config_.maximum_packet_size);
    feedback_packet_bytes_ = usb::payload_bytes(config_.feedback_maximum_packet_size);
    packer_.configure(config_.source_encoding, config_.slot, config_.channels);
    input_packer_.configure(config_.source_encoding, config_.slot, config_.source_channels);
    mixer_.configure(config_.source_channels, config_.channels);
    output_frame_bytes_ = packer_.output_frame_bytes();
    input_frame_bytes_ = input_packer_.input_frame_bytes();
    underrun_fade_frames_ = std::max(8, config_.output_rate / 200);
    last_output_frame_.assign(static_cast<size_t>(output_frame_bytes_), 0);
    max_frames_per_packet_ = usb::maximum_frames(config_.maximum_packet_size, output_frame_bytes_, length_prefix_);
    if (!usb::rate_fits(config_.output_rate, config_.maximum_packet_size, config_.interval, output_frame_bytes_,
                        high_speed_, length_prefix_)) {
        return -EMSGSIZE;
    }
    pacer_.configure(config_.output_rate, intervals_per_second_, max_frames_per_packet_);
    output_dither_.configure(config_.channels);
    usb::FeedbackDecoder::Faults faults;
    faults.tenor = quirks & usb::quirk::kTenorFeedback;
    faults.snap = quirks & usb::quirk::kSnapFeedback;
    faults.skip = (quirks & usb::quirk::kSkipFirstFeedback) ? 4 : 0;
    feedback_decoder_.configure(config_.output_rate, intervals_per_second_, microframes_per_interval_, faults);

    resampling_ = config_.source_rate != config_.output_rate;
    if (resampling_ && !resampler_.configure(config_.source_rate, config_.output_rate, config_.channels,
                                             config_.quality)) {
        return -ENOTSUP;
    }

    const bool uac2 = config_.clock.class_version >= 0x0200;
    // Kotlin force-claims on the same file description before the engine starts; claiming again would fail
    auto pre_claimed = [this](int interface_number) {
        return std::find(config_.pre_claimed_interfaces.begin(), config_.pre_claimed_interfaces.end(),
                         interface_number) != config_.pre_claimed_interfaces.end();
    };
    if (uac2 && config_.clock.control_interface != config_.interface_number) {
        // Best effort: when the AudioControl interface stays with the kernel the clock controls may
        // still be reachable, and configure_clock reports a definite failure.
        control_claimed_ = pre_claimed(config_.clock.control_interface) ||
            usb::claim_interface(fd_, config_.clock.control_interface, control_detached_) == 0;
    }
    int result = pre_claimed(config_.interface_number)
        ? 0
        : usb::claim_interface(fd_, config_.interface_number, streaming_detached_);
    if (result != 0) {
        release_interfaces();
        return result;
    }
    streaming_claimed_ = true;

    const bool interface_first = !uac2 || (quirks & usb::quirk::kInterfaceFirst);
    usb::ClockRoute route = config_.clock;
    const bool on_capture = (quirks & usb::quirk::kRateOnCaptureEndpoint) && config_.implicit_endpoint_address > 0;
    route.endpoint_address = on_capture ? config_.implicit_endpoint_address : config_.endpoint_address;
    clock_route_ = route;
    if (!interface_first) {
        if (!(quirks & usb::quirk::kKeepInterfaceOnRateChange)) {
            usb::set_alternate_setting(fd_, config_.interface_number, 0);
        }
        result = usb::configure_clock(fd_, route, config_.output_rate, &clock_outcome_);
        if (result != 0) {
            release_interfaces();
            return result;
        }
    }
    result = usb::set_alternate_setting(fd_, config_.interface_number, config_.alternate_setting, quirks);
    if (result != 0) {
        release_interfaces();
        return result;
    }
    if (interface_first) {
        result = usb::configure_clock(fd_, route, config_.output_rate, &clock_outcome_);
        if (result != 0) {
            release_interfaces();
            return result;
        }
    }

    const int packets = packets_per_urb_;
    const int urbs = std::clamp(config_.urb_count, 4, 32);
    for (int index = 0; index < urbs; ++index) {
        auto slot = std::make_unique<UrbSlot>();
        slot->data.resize(static_cast<size_t>(packets) * static_cast<size_t>(max_packet_bytes_));
        slot->urb = make_iso_urb(slot->storage, packets, config_.endpoint_address, slot.get());
        slot->urb->buffer = slot->data.data();
        slots_.push_back(std::move(slot));
    }

    // A failed capture stream leaves playback on its nominal rate rather than failing it.
    if (config_.implicit_interface >= 0 && config_.implicit_endpoint_address > 0 && config_.implicit_frame_bytes > 0) {
        setup_implicit_feedback();
    } else if (config_.feedback_endpoint_address > 0 && feedback_packet_bytes_ >= 3) {
        feedback_slot_ = std::make_unique<FeedbackSlot>();
        auto* urb = make_iso_urb(feedback_slot_->storage, 1, config_.feedback_endpoint_address, feedback_slot_.get());
        urb->buffer = feedback_slot_->data;
        urb->buffer_length = std::min<int>(feedback_packet_bytes_, sizeof(feedback_slot_->data));
        urb->iso_frame_desc[0].length = static_cast<unsigned int>(urb->buffer_length);
        feedback_slot_->urb = urb;
    }

    const size_t scratch_frames = kProcessChunkFrames;
    pack_scratch_.resize(scratch_frames * static_cast<size_t>(output_frame_bytes_) * 2);
    float_input_.resize(scratch_frames * static_cast<size_t>(std::max(config_.channels, config_.source_channels)));
    if (mixer_.active()) float_mixed_.resize(scratch_frames * static_cast<size_t>(config_.channels));
    const double ratio = static_cast<double>(config_.output_rate) / config_.source_rate;
    float_output_.resize((static_cast<size_t>(scratch_frames * std::max(ratio, 1.0)) + 64) *
                         static_cast<size_t>(config_.channels));
    pack_scratch_.resize(std::max(pack_scratch_.size(),
                                  float_output_.size() / static_cast<size_t>(config_.channels) *
                                      static_cast<size_t>(output_frame_bytes_)));

    settled_readback_.store(clock_outcome_.readback_rate);
    running_.store(true);
    last_completion_ns_.store(now_ns());
    transfer_thread_ = std::thread(&UsbAudioEngine::transfer_loop, this);
    return 0;
}

int UsbAudioEngine::setup_implicit_feedback() {
    const int capture_interface = config_.implicit_interface;
    if (capture_interface != config_.interface_number) {
        const bool pre_claimed = std::find(config_.pre_claimed_interfaces.begin(),
                                           config_.pre_claimed_interfaces.end(),
                                           capture_interface) != config_.pre_claimed_interfaces.end();
        const int claimed = pre_claimed ? 0 : usb::claim_interface(fd_, capture_interface, capture_detached_);
        if (claimed != 0) return claimed;
        capture_claimed_ = true;
        const int selected = usb::set_alternate_setting(fd_, capture_interface, config_.implicit_alternate_setting,
                                                        config_.clock.quirks);
        if (selected != 0) {
            usb::release_interface(fd_, capture_interface, false);
            capture_claimed_ = false;
            return selected;
        }
    }
    capture_intervals_per_second_ = usb::intervals_per_second(high_speed_, config_.implicit_interval);
    const int packet_bytes = usb::payload_bytes(config_.implicit_maximum_packet_size);
    const int packets = usb::packets_per_transfer(config_.packets_per_urb, capture_intervals_per_second_);
    for (int index = 0; index < kCaptureUrbCount; ++index) {
        auto slot = std::make_unique<CaptureSlot>();
        slot->data.resize(static_cast<size_t>(packets) * static_cast<size_t>(packet_bytes));
        slot->urb = make_iso_urb(slot->storage, packets, config_.implicit_endpoint_address, slot.get());
        slot->urb->buffer = slot->data.data();
        slot->urb->buffer_length = static_cast<int>(slot->data.size());
        for (int packet = 0; packet < packets; ++packet) {
            slot->urb->iso_frame_desc[packet].length = static_cast<unsigned int>(packet_bytes);
        }
        capture_slots_.push_back(std::move(slot));
    }
    return 0;
}

int UsbAudioEngine::prefill_frames() const {
    const int ring_frames = static_cast<int>(ring_.capacity() / static_cast<size_t>(output_frame_bytes_));
    const int urb_frames = static_cast<int>(slots_.size()) * packets_per_urb_ *
        std::max(1, config_.output_rate / intervals_per_second_);
    return std::min(ring_frames / 2, std::max(config_.output_rate / 25, urb_frames / 2));
}

int64_t UsbAudioEngine::write(const uint8_t* source, size_t length) {
    if (!running_.load()) return last_error_.load() != 0 ? last_error_.load() : -ENODEV;
    if (source == nullptr || length == 0) return 0;
    std::lock_guard<std::mutex> lock(writer_mutex_);
    if (!continue_after_drain()) return 0;
    drained_.store(false);
    const size_t frames = length / static_cast<size_t>(input_frame_bytes_);
    const size_t consumed = resampling_ || mixer_.active() ? write_processed(source, frames) : write_direct(source, frames);
    if (!primed_.load() &&
        ring_.size() / static_cast<size_t>(output_frame_bytes_) >= static_cast<size_t>(prefill_frames())) {
        primed_.store(true);
    }
    return static_cast<int64_t>(consumed * static_cast<size_t>(input_frame_bytes_));
}

size_t UsbAudioEngine::write_direct(const uint8_t* source, size_t frames) {
    size_t done = 0;
    const size_t chunk_limit = pack_scratch_.size() / static_cast<size_t>(output_frame_bytes_);
    while (done < frames) {
        const size_t free_frames = ring_.free_space() / static_cast<size_t>(output_frame_bytes_);
        const size_t chunk = std::min({frames - done, free_frames, chunk_limit});
        if (chunk == 0) break;
        inexact_samples_.fetch_add(packer_.pack(source + done * static_cast<size_t>(input_frame_bytes_),
                                                pack_scratch_.data(), chunk));
        ring_.write(pack_scratch_.data(), chunk * static_cast<size_t>(output_frame_bytes_));
        written_frames_.fetch_add(static_cast<int64_t>(chunk));
        done += chunk;
    }
    return done;
}

size_t UsbAudioEngine::write_processed(const uint8_t* source, size_t frames) {
    const size_t channels = static_cast<size_t>(config_.channels);
    const size_t output_capacity = float_output_.size() / channels;
    size_t done = 0;
    while (done < frames) {
        const size_t free_frames = ring_.free_space() / static_cast<size_t>(output_frame_bytes_);
        if (free_frames == 0) break;
        size_t chunk = std::min<size_t>(frames - done, kProcessChunkFrames);
        if (!resampling_) chunk = std::min(chunk, free_frames);
        input_packer_.to_float(source + done * static_cast<size_t>(input_frame_bytes_), float_input_.data(), chunk);
        const float* samples = float_input_.data();
        if (mixer_.active()) {
            mixer_.mix(float_input_.data(), float_mixed_.data(), chunk);
            samples = float_mixed_.data();
            if (!resampling_) inexact_samples_.fetch_add(static_cast<int64_t>(chunk * channels));
        }
        if (!resampling_) {
            push_float(samples, chunk);
            done += chunk;
            continue;
        }
        // Never let soxr produce more than the ring can take, otherwise output would be dropped.
        const size_t room = std::min(output_capacity, free_frames);
        size_t consumed = 0;
        size_t produced = 0;
        if (!resampler_.process(samples, chunk, consumed, float_output_.data(), room, produced)) {
            last_error_.store(-EIO);
            break;
        }
        push_float(float_output_.data(), produced);
        done += consumed;
        inexact_samples_.fetch_add(static_cast<int64_t>(consumed * channels));
        if (consumed == 0) break;
    }
    return done;
}

void UsbAudioEngine::push_float(const float* samples, size_t frames) {
    if (frames == 0) return;
    packer_.quantize(samples, pack_scratch_.data(), frames);
    ring_.write(pack_scratch_.data(), frames * static_cast<size_t>(output_frame_bytes_));
    written_frames_.fetch_add(static_cast<int64_t>(frames));
}

// milliseconds instead of after the whole buffer. A short one-pole ramp keeps changes click-free.
void UsbAudioEngine::apply_output_gain(uint8_t* data, size_t frames) {
    const float target = target_volume_.load();
    if (target == 1.0f && applied_volume_ == 1.0) return;
    const double coefficient = std::min(1.0, 1.0 / (0.005 * config_.output_rate));
    const int channels = config_.channels;
    const size_t slot_bytes = static_cast<size_t>(config_.slot.bytes);
    for (size_t frame = 0; frame < frames; ++frame) {
        applied_volume_ += (target - applied_volume_) * coefficient;
        if (std::abs(target - applied_volume_) < 1e-6) applied_volume_ = target;
        for (int c = 0; c < channels; ++c) {
            uint8_t* sample = data + (frame * static_cast<size_t>(channels) + static_cast<size_t>(c)) * slot_bytes;
            int64_t value = 0;
            if (applied_volume_ > 0.0) {
                const double scaled = static_cast<double>(read_slot(sample, config_.slot)) * applied_volume_ +
                    output_dither_.next(c);
                value = clamp_to_bits(std::llround(scaled), config_.slot.valid_bits);
            }
            write_slot(sample, value, config_.slot);
        }
    }
    if (applied_volume_ != 1.0) {
        inexact_samples_.fetch_add(static_cast<int64_t>(frames * static_cast<size_t>(channels)));
    }
}

void UsbAudioEngine::play() {
    if (!running_.load()) return;
    drained_.store(false);
    playing_.store(true);
}

void UsbAudioEngine::pause() {
    playing_.store(false);
}

void UsbAudioEngine::flush() {
    std::lock_guard<std::mutex> lock(writer_mutex_);
    ring_.clear();
    epoch_.fetch_add(1);
    if (resampling_) resampler_.clear();
    resampler_ended_ = false;
    draining_.store(false);
    {
        std::lock_guard<std::mutex> tail_lock(tail_mutex_);
        tail_.clear();
        tail_offset_ = 0;
    }
    drained_.store(false);
    primed_.store(false);
    written_frames_.store(0);
    played_frames_.store(0);
    underruns_.store(0);
    inexact_samples_.store(0);
    last_completion_ns_.store(now_ns());
    hole_active_ = false;
    fade_out_frames_remaining_ = 0;
    fade_in_frames_remaining_ = 0;
    last_frame_valid_ = false;
}

void UsbAudioEngine::drain() {
    std::lock_guard<std::mutex> lock(writer_mutex_);
    if (resampling_ && !resampler_ended_) {
        hold_resampler_tail();
        resampler_ended_ = true;
    }
    draining_.store(true);
    primed_.store(true);
}

// Audio written after drain() without a flush belongs behind everything that is still waiting to be played.
bool UsbAudioEngine::continue_after_drain() {
    draining_.store(false);
    if (!resampler_ended_) return true;
    std::lock_guard<std::mutex> lock(tail_mutex_);
    const size_t frame_bytes = static_cast<size_t>(output_frame_bytes_);
    const size_t count = std::min(tail_.size() - tail_offset_, ring_.free_space() / frame_bytes * frame_bytes);
    if (count > 0) ring_.write(tail_.data() + tail_offset_, count);
    tail_offset_ += count;
    if (tail_offset_ < tail_.size()) return false;
    resampler_.clear();
    resampler_ended_ = false;
    return true;
}

void UsbAudioEngine::hold_resampler_tail() {
    const size_t capacity = float_output_.size() / static_cast<size_t>(config_.channels);
    std::vector<uint8_t> packed;
    size_t frames = 0;
    while (true) {
        const size_t produced = resampler_.drain(float_output_.data(), capacity);
        if (produced == 0) break;
        packed.resize((frames + produced) * static_cast<size_t>(output_frame_bytes_));
        packer_.quantize(float_output_.data(), packed.data() + frames * static_cast<size_t>(output_frame_bytes_), produced);
        frames += produced;
    }
    if (frames == 0) return;
    std::lock_guard<std::mutex> lock(tail_mutex_);
    tail_ = std::move(packed);
    tail_offset_ = 0;
    written_frames_.fetch_add(static_cast<int64_t>(frames));
}

size_t UsbAudioEngine::read_tail(uint8_t* destination, size_t bytes) {
    std::lock_guard<std::mutex> lock(tail_mutex_);
    const size_t count = std::min(bytes, tail_.size() - tail_offset_);
    if (count > 0) std::memcpy(destination, tail_.data() + tail_offset_, count);
    tail_offset_ += count;
    return count;
}

bool UsbAudioEngine::tail_pending() const {
    std::lock_guard<std::mutex> lock(tail_mutex_);
    return tail_offset_ < tail_.size();
}

void UsbAudioEngine::set_volume(float volume) {
    target_volume_.store(std::clamp(volume, 0.0f, 1.0f));
}

int64_t UsbAudioEngine::buffered_frames() const {
    return static_cast<int64_t>(ring_.size() / static_cast<size_t>(std::max(output_frame_bytes_, 1)));
}

bool UsbAudioEngine::stalled() const {
    // Counted from when transfers were due, also when the phone refuses every one of them.
    const int64_t since = streaming_since_ns_.load();
    if (since == 0 || !should_stream()) return false;
    return now_ns() - std::max(since, last_completion_ns_.load()) > kStallTimeoutNs;
}

std::vector<int64_t> UsbAudioEngine::stats() const {
    std::vector<int64_t> values(kStatCount, 0);
    values[kStatWrittenFrames] = written_frames_.load();
    values[kStatPlayedFrames] = played_frames_.load();
    values[kStatBufferedFrames] = buffered_frames();
    values[kStatUnderruns] = underruns_.load();
    values[kStatPacketErrors] = packet_errors_.load();
    values[kStatShortTransfers] = short_transfers_.load();
    values[kStatLastError] = last_error_.load();
    values[kStatFeedbackErrors] = feedback_errors_.load();
    values[kStatMeasuredRateMilliHz] = measured_rate_millihz_.load();
    values[kStatDriftPpm] = drift_ppm_.load();
    values[kStatInexactSamples] = inexact_samples_.load();
    values[kStatResampling] = resampling_ ? 1 : 0;
    values[kStatKernelDriverDetached] = (streaming_detached_ || control_detached_ || capture_detached_) ? 1 : 0;
    values[kStatFeedbackMode] = !capture_slots_.empty() ? kFeedbackImplicit
        : feedback_slot_ != nullptr                     ? kFeedbackExplicit
                                                        : kFeedbackNone;
    values[kStatHighSpeed] = high_speed_ ? 1 : 0;
    // Not under clock_mutex_: a slow DAC holds that for a second, and the writer asks for stats.
    values[kStatClockReadbackRate] = settled_readback_.load();
    values[kStatClockRepairs] = clock_repairs_.load();
    return values;
}

int UsbAudioEngine::read_clock_rate_locked() {
    if (fd_ < 0) return 0;
    if (config_.clock.class_version >= 0x0200) {
        if (config_.clock.clock_source_id <= 0) return 0;
        const int rate = usb::uac2_get_sample_rate(fd_, config_.clock.control_interface,
                                                   config_.clock.clock_source_id);
        return rate > 0 ? rate : 0;
    }
    if (config_.endpoint_address <= 0) return 0;
    const int rate = usb::uac1_get_sample_rate(fd_, config_.endpoint_address);
    return rate > 0 ? rate : 0;
}

int UsbAudioEngine::clock_readback_rate() {
    // Some DACs hang when asked for their rate.
    if (config_.clock.quirks & usb::quirk::kSkipRateReadback) return 0;
    std::lock_guard<std::mutex> lock(clock_mutex_);
    usb::ControlDelayScope delays(config_.clock.quirks);
    return read_clock_rate_locked();
}

int UsbAudioEngine::repair_clock() {
    std::lock_guard<std::mutex> lock(clock_mutex_);
    if (fd_ < 0) return -EBADF;
    usb::ControlDelayScope delays(config_.clock.quirks);
    usb::ClockOutcome outcome;
    const int result = usb::configure_clock(fd_, clock_route_, config_.output_rate, &outcome);
    if (result != 0) {
        last_error_.store(result);
        return result;
    }
    clock_outcome_ = outcome;
    settled_readback_.store(outcome.readback_rate);
    clock_repairs_.fetch_add(1);
    const int readback = outcome.readback_rate > 0 ? outcome.readback_rate : read_clock_rate_locked();
    return readback > 0 ? readback : config_.output_rate;
}

bool UsbAudioEngine::should_stream() const {
    if (!running_.load()) return false;
    if (playing_.load() && (primed_.load() || draining_.load()) && !drained_.load()) return true;
    return config_.keep_alive_while_paused && stream_started_.load();
}

void UsbAudioEngine::fill_slot(UrbSlot& slot, bool deliver_audio) {
    size_t offset = 0;
    size_t audio_bytes = 0;
    slot.epoch = epoch_.load();
    const size_t frame_bytes = static_cast<size_t>(output_frame_bytes_);
    const size_t prefix = length_prefix_ ? static_cast<size_t>(usb::kLengthPrefixBytes) : 0;
    const int64_t feedback = feedback_q16_.load();
    const int packets = slot.urb->number_of_packets;
    for (int packet = 0; packet < packets; ++packet) {
        const size_t bytes = static_cast<size_t>(pacer_.next(feedback)) * frame_bytes;
        uint8_t* start = slot.data.data() + offset;
        if (prefix > 0) {
            const auto length = static_cast<uint32_t>(bytes);
            start[0] = static_cast<uint8_t>(length);
            start[1] = static_cast<uint8_t>(length >> 8);
            start[2] = static_cast<uint8_t>(length >> 16);
            start[3] = static_cast<uint8_t>(length >> 24);
        }
        uint8_t* destination = start + prefix;
        size_t copied = 0;
        if (deliver_audio && bytes > 0) {
            copied = ring_.read(destination, bytes);
            if (copied < bytes && draining_.load()) copied += read_tail(destination + copied, bytes - copied);
            const size_t copied_frames = copied / frame_bytes;
            if (copied < bytes && !draining_.load()) {
                if (!hole_active_) {
                    hole_active_ = true;
                    underruns_.fetch_add(1);
                    underrun_episodes_ += 1;
                    fade_out_frames_remaining_ = underrun_fade_frames_;
                    fade_in_frames_remaining_ = underrun_fade_frames_;
                }
            } else if (copied > 0) {
                hole_active_ = false;
            }
            if (config_.dop) {
                dop_markers_.stamp(destination, copied_frames, config_.channels, config_.slot.bytes);
            } else {
                apply_output_gain(destination, copied_frames);
                if (copied_frames > 0 && !hole_active_ && fade_in_frames_remaining_ > 0) {
                    apply_recovery_fade(destination, copied_frames);
                }
                if (copied_frames > 0) remember_last_frame(destination, copied_frames);
            }
        }
        if (copied < bytes) {
            size_t hole_bytes = bytes - copied;
            uint8_t* hole = destination + copied;
            const size_t faded = deliver_audio ? fade_out_hole(hole, hole_bytes / frame_bytes) : 0;
            hole += faded * frame_bytes;
            hole_bytes -= faded * frame_bytes;
            fill_silence(hole, hole_bytes);
        }
        audio_bytes += copied;
        auto& descriptor = slot.urb->iso_frame_desc[packet];
        descriptor.length = static_cast<unsigned int>(bytes + prefix);
        descriptor.actual_length = 0;
        descriptor.status = 0;
        offset += bytes + prefix;
    }
    slot.audio_bytes = audio_bytes;
    slot.urb->buffer_length = static_cast<int>(offset);
    slot.urb->actual_length = 0;
    slot.urb->status = 0;
    slot.urb->error_count = 0;
}

size_t UsbAudioEngine::fade_out_hole(uint8_t* destination, size_t frames) {
    if (config_.dop || !last_frame_valid_ || fade_out_frames_remaining_ <= 0 || frames == 0) return 0;
    const float total = static_cast<float>(underrun_fade_frames_);
    const size_t faded = std::min(frames, static_cast<size_t>(fade_out_frames_remaining_));
    const int channels = config_.channels;
    const size_t slot_bytes = static_cast<size_t>(config_.slot.bytes);
    const size_t frame_bytes = static_cast<size_t>(output_frame_bytes_);
    for (size_t frame = 0; frame < faded; ++frame) {
        const float gain = static_cast<float>(fade_out_frames_remaining_) / total;
        for (int c = 0; c < channels; ++c) {
            const uint8_t* source = last_output_frame_.data() + static_cast<size_t>(c) * slot_bytes;
            const int64_t value = read_slot(source, config_.slot);
            const int64_t scaled = clamp_to_bits(std::llround(static_cast<double>(value) * gain),
                                                 config_.slot.valid_bits);
            write_slot(destination + frame * frame_bytes + static_cast<size_t>(c) * slot_bytes, scaled, config_.slot);
        }
        --fade_out_frames_remaining_;
    }
    return faded;
}

void UsbAudioEngine::apply_recovery_fade(uint8_t* data, size_t frames) {
    if (config_.dop || frames == 0 || fade_in_frames_remaining_ <= 0) return;
    const float total = static_cast<float>(underrun_fade_frames_);
    const size_t faded = std::min(frames, static_cast<size_t>(fade_in_frames_remaining_));
    const int channels = config_.channels;
    const size_t slot_bytes = static_cast<size_t>(config_.slot.bytes);
    const size_t frame_bytes = static_cast<size_t>(output_frame_bytes_);
    for (size_t frame = 0; frame < faded; ++frame) {
        // Real audio returns from silence instead of stepping back to full level.
        const float gain = 1.0f - static_cast<float>(fade_in_frames_remaining_) / total;
        for (int c = 0; c < channels; ++c) {
            uint8_t* sample = data + frame * frame_bytes + static_cast<size_t>(c) * slot_bytes;
            const int64_t value = read_slot(sample, config_.slot);
            write_slot(sample, clamp_to_bits(std::llround(static_cast<double>(value) * gain),
                                             config_.slot.valid_bits),
                       config_.slot);
        }
        --fade_in_frames_remaining_;
    }
}

void UsbAudioEngine::remember_last_frame(const uint8_t* data, size_t frames) {
    if (frames == 0) return;
    const size_t frame_bytes = static_cast<size_t>(output_frame_bytes_);
    if (last_output_frame_.size() != frame_bytes) last_output_frame_.assign(frame_bytes, 0);
    std::memcpy(last_output_frame_.data(), data + (frames - 1) * frame_bytes, frame_bytes);
    last_frame_valid_ = true;
}

void UsbAudioEngine::fill_silence(uint8_t* destination, size_t bytes) {
    if (!config_.dop) {
        std::memset(destination, 0, bytes);
        return;
    }
    const size_t frame = static_cast<size_t>(output_frame_bytes_);
    const size_t frames = bytes / frame;
    dop_markers_.fill_idle(destination, frames, config_.channels, config_.slot.bytes);
    std::memset(destination + frames * frame, 0, bytes - frames * frame);
}

bool UsbAudioEngine::submit(UrbSlot& slot, bool deliver_audio) {
    fill_slot(slot, deliver_audio);
    if (ioctl(fd_, USBDEVFS_SUBMITURB, slot.urb) < 0) {
        last_error_.store(usb::negative_errno());
        return false;
    }
    slot.submitted = true;
    in_flight_.fetch_add(1);
    return true;
}

bool UsbAudioEngine::submit_feedback() {
    if (feedback_slot_ == nullptr || feedback_slot_->submitted) return true;
    reset_urb(feedback_slot_->urb);
    if (ioctl(fd_, USBDEVFS_SUBMITURB, feedback_slot_->urb) < 0) {
        feedback_errors_.fetch_add(1);
        return false;
    }
    feedback_slot_->submitted = true;
    feedback_in_flight_.store(true);
    return true;
}

void UsbAudioEngine::submit_capture() {
    for (const auto& slot : capture_slots_) {
        if (slot->submitted) continue;
        reset_urb(slot->urb);
        if (ioctl(fd_, USBDEVFS_SUBMITURB, slot->urb) < 0) {
            feedback_errors_.fetch_add(1);
            return;
        }
        slot->submitted = true;
        captures_in_flight_.fetch_add(1);
    }
}

void UsbAudioEngine::inspect_audio(UrbSlot& slot) {
    slot.submitted = false;
    in_flight_.fetch_sub(1);
    last_completion_ns_.store(now_ns());
    auto* urb = slot.urb;
    if (urb->status != 0) {
        if (urb->status != -ENOENT && urb->status != -ECONNRESET && urb->status != -ENODEV) {
            packet_errors_.fetch_add(1);
            last_error_.store(urb->status);
        }
        if (urb->status == -ENODEV || urb->status == -ESHUTDOWN) running_.store(false);
        return;
    }
    const size_t prefix = length_prefix_ ? static_cast<size_t>(usb::kLengthPrefixBytes) : 0;
    size_t completed = 0;
    for (int packet = 0; packet < urb->number_of_packets; ++packet) {
        const auto& descriptor = urb->iso_frame_desc[packet];
        if (descriptor.status != 0) {
            packet_errors_.fetch_add(1);
            last_error_.store(descriptor.status);
            // The bus moved on, so the lost frames still count as played time.
            completed += descriptor.length > prefix ? descriptor.length - prefix : 0;
            continue;
        }
        if (descriptor.actual_length != 0 && descriptor.actual_length != descriptor.length) {
            short_transfers_.fetch_add(1);
        }
        const size_t sent = descriptor.actual_length > 0 ? descriptor.actual_length : descriptor.length;
        completed += sent > prefix ? sent - prefix : 0;
    }
    if (slot.epoch == epoch_.load()) {
        played_frames_.fetch_add(static_cast<int64_t>(
            std::min(slot.audio_bytes, completed) / static_cast<size_t>(output_frame_bytes_)));
    }
}

void UsbAudioEngine::accept_feedback(int64_t value_q16) {
    const int64_t smoothed = usb::smooth_feedback(feedback_q16_.load(), value_q16);
    feedback_q16_.store(smoothed);
    const int64_t millihz = smoothed * intervals_per_second_ * 1000 / (int64_t{1} << 16);
    measured_rate_millihz_.store(millihz);
    const int64_t nominal_millihz = static_cast<int64_t>(config_.output_rate) * 1000;
    drift_ppm_.store((millihz - nominal_millihz) * 1'000'000 / nominal_millihz);
}

void UsbAudioEngine::inspect_feedback(FeedbackSlot& slot) {
    slot.submitted = false;
    feedback_in_flight_.store(false);
    auto* urb = slot.urb;
    if (urb->status != 0 || urb->iso_frame_desc[0].status != 0) {
        if (urb->status != -ENOENT && urb->status != -ECONNRESET) feedback_errors_.fetch_add(1);
        return;
    }
    const int64_t value = feedback_decoder_.decode(slot.data, static_cast<int>(urb->iso_frame_desc[0].actual_length));
    if (value <= 0) {
        feedback_errors_.fetch_add(1);
        return;
    }
    accept_feedback(value);
}

void UsbAudioEngine::inspect_capture(CaptureSlot& slot) {
    slot.submitted = false;
    captures_in_flight_.fetch_sub(1);
    auto* urb = slot.urb;
    if (urb->status != 0) {
        if (urb->status != -ENOENT && urb->status != -ECONNRESET && urb->status != -ENODEV) {
            feedback_errors_.fetch_add(1);
        }
        if (urb->status == -ENODEV || urb->status == -ESHUTDOWN) running_.store(false);
        return;
    }
    int64_t frames = 0;
    int packets = 0;
    for (int packet = 0; packet < urb->number_of_packets; ++packet) {
        const auto& descriptor = urb->iso_frame_desc[packet];
        if (descriptor.status != 0) continue;
        frames += descriptor.actual_length / static_cast<unsigned int>(config_.implicit_frame_bytes);
        ++packets;
    }
    const int64_t value = usb::implicit_feedback_q16(frames, packets, capture_intervals_per_second_,
                                                     intervals_per_second_);
    if (feedback_decoder_.plausible(value)) accept_feedback(value);
}

void UsbAudioEngine::reap_available() {
    while (true) {
        void* completed = nullptr;
        if (ioctl(fd_, USBDEVFS_REAPURBNDELAY, &completed) < 0) {
            if (errno == ENODEV || errno == EBADF || errno == ESHUTDOWN) {
                last_error_.store(usb::negative_errno());
                running_.store(false);
            }
            return;
        }
        if (completed == nullptr) return;
        auto* urb = static_cast<usbdevfs_urb*>(completed);
        if (feedback_slot_ != nullptr && urb == feedback_slot_->urb) {
            inspect_feedback(*feedback_slot_);
            continue;
        }
        auto capture = std::find_if(capture_slots_.begin(), capture_slots_.end(),
                                    [urb](const auto& slot) { return slot->urb == urb; });
        if (capture != capture_slots_.end()) {
            inspect_capture(**capture);
        } else if (urb->usercontext != nullptr) {
            inspect_audio(*static_cast<UrbSlot*>(urb->usercontext));
        }
    }
}

void UsbAudioEngine::forget_completed(void* completed) {
    auto* urb = static_cast<usbdevfs_urb*>(completed);
    if (feedback_slot_ != nullptr && urb == feedback_slot_->urb) {
        feedback_slot_->submitted = false;
        feedback_in_flight_.store(false);
        return;
    }
    for (const auto& slot : capture_slots_) {
        if (slot->urb == urb) {
            slot->submitted = false;
            captures_in_flight_.fetch_sub(1);
            return;
        }
    }
    if (urb->usercontext != nullptr) {
        static_cast<UrbSlot*>(urb->usercontext)->submitted = false;
        in_flight_.fetch_sub(1);
    }
}

int UsbAudioEngine::restart_interface() {
    usb::ControlDelayScope delays(config_.clock.quirks);
    int result = usb::set_alternate_setting(fd_, config_.interface_number, 0);
    if (result == 0) {
        result = usb::set_alternate_setting(fd_, config_.interface_number, config_.alternate_setting,
                                            config_.clock.quirks);
    }
    // Selecting the alternate setting can put a class 1 endpoint back on its default rate.
    if (result == 0) result = usb::configure_clock(fd_, clock_route_, config_.output_rate);
    return result;
}

bool UsbAudioEngine::prepare_streaming() {
    if (!should_stream()) {
        if (streaming_since_ns_.exchange(0) != 0) {
            interface_reset_due_ = config_.clock.quirks & usb::quirk::kResetInterfaceOnRestart;
        }
        return false;
    }
    if (interface_reset_due_) {
        if (in_flight_.load() > 0 || feedback_in_flight_.load() || captures_in_flight_.load() > 0) return false;
        const int result = restart_interface();
        if (result != 0) {
            last_error_.store(result);
            running_.store(false);
            return false;
        }
        interface_reset_due_ = false;
    }
    if (streaming_since_ns_.load() == 0) streaming_since_ns_.store(now_ns());
    return true;
}

void UsbAudioEngine::transfer_loop() {
    setpriority(PRIO_PROCESS, static_cast<id_t>(gettid()), kUrgentAudioPriority);
    while (running_.load()) {
        if (prepare_streaming()) {
            const bool deliver = playing_.load() && (primed_.load() || draining_.load());
            if (deliver) stream_started_.store(true);
            submit_capture();
            submit_feedback();
            for (const auto& slot : slots_) {
                if (!slot->submitted && !submit(*slot, deliver)) {
                    if (last_error_.load() == -ENODEV) running_.store(false);
                    break;
                }
            }
        }
        if (draining_.load() && ring_.size() == 0 && !tail_pending()) {
            bool audio_in_flight = false;
            for (const auto& slot : slots_) {
                if (slot->submitted && slot->audio_bytes > 0) audio_in_flight = true;
            }
            if (!audio_in_flight) {
                drained_.store(true);
                draining_.store(false);
                playing_.store(false);
            }
        }
        pollfd descriptor{fd_, POLLOUT, 0};
        const int ready = poll(&descriptor, 1, kPollTimeoutMs);
        if (ready > 0 && (descriptor.revents & (POLLERR | POLLHUP))) {
            last_error_.store(-ENODEV);
            running_.store(false);
            break;
        }
        reap_available();
    }
    discard_submitted();
    for (int attempt = 0; attempt < kExitReapAttempts &&
         (in_flight_.load() > 0 || feedback_in_flight_.load() || captures_in_flight_.load() > 0); ++attempt) {
        pollfd descriptor{fd_, POLLOUT, 0};
        poll(&descriptor, 1, 5);
        void* completed = nullptr;
        while (ioctl(fd_, USBDEVFS_REAPURBNDELAY, &completed) == 0 && completed != nullptr) {
            forget_completed(completed);
            completed = nullptr;
        }
    }
}

void UsbAudioEngine::discard_submitted() {
    if (fd_ < 0) return;
    for (const auto& slot : slots_) {
        if (slot->submitted) ioctl(fd_, USBDEVFS_DISCARDURB, slot->urb);
    }
    for (const auto& slot : capture_slots_) {
        if (slot->submitted) ioctl(fd_, USBDEVFS_DISCARDURB, slot->urb);
    }
    if (feedback_slot_ != nullptr && feedback_slot_->submitted) {
        ioctl(fd_, USBDEVFS_DISCARDURB, feedback_slot_->urb);
    }
}

void UsbAudioEngine::release_interfaces() {
    if (fd_ < 0) return;
    if (!capture_slots_.empty() && config_.implicit_interface != config_.interface_number) {
        usb::set_alternate_setting(fd_, config_.implicit_interface, 0);
    }
    if (capture_claimed_) {
        usb::release_interface(fd_, config_.implicit_interface, false);
        capture_claimed_ = false;
    }
    if (streaming_claimed_) {
        usb::set_alternate_setting(fd_, config_.interface_number, 0);
        // streams (gapless rate changes) never bounce Android's USB audio routing.
        usb::release_interface(fd_, config_.interface_number, false);
        streaming_claimed_ = false;
    }
    if (control_claimed_) {
        usb::release_interface(fd_, config_.clock.control_interface, false);
        control_claimed_ = false;
    }
}

void UsbAudioEngine::release() {
    if (released_.exchange(true)) return;
    running_.store(false);
    playing_.store(false);
    if (transfer_thread_.joinable()) transfer_thread_.join();
    release_interfaces();
    if (fd_ >= 0) {
        close(fd_);
        fd_ = -1;
    }
}

}
