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

namespace inami::audio {
namespace {

constexpr int kPollTimeoutMs = 20;
constexpr int kUrgentAudioPriority = -19;
constexpr int kProcessChunkFrames = 2048;
constexpr int64_t kStallTimeoutNs = 750'000'000;
constexpr int kExitReapAttempts = 200;

}  // namespace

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
        config_.channels <= 0 || config_.slot.bytes < 2 || config_.slot.bytes > 4 ||
        config_.slot.valid_bits < 16 || config_.slot.valid_bits > config_.slot.bytes * 8) {
        return -EINVAL;
    }
    fd_ = usb::duplicate_fd(config_.fd);
    if (fd_ < 0) return usb::negative_errno();

    high_speed_ = usb::is_high_speed(fd_);
    intervals_per_second_ = usb::service_intervals_per_second(fd_, config_.interval);
    microframes_per_interval_ = high_speed_ ? std::max(1, 8000 / intervals_per_second_) : 1;
    max_packet_bytes_ = usb::effective_packet_size(config_.maximum_packet_size);
    feedback_packet_bytes_ = usb::effective_packet_size(config_.feedback_maximum_packet_size);
    packer_.configure(config_.source_encoding, config_.slot, config_.channels);
    output_frame_bytes_ = packer_.output_frame_bytes();
    input_frame_bytes_ = packer_.input_frame_bytes();
    max_frames_per_packet_ = max_packet_bytes_ / output_frame_bytes_;
    const int nominal_frames = (config_.output_rate + intervals_per_second_ - 1) / intervals_per_second_;
    if (max_frames_per_packet_ < nominal_frames) return -EMSGSIZE;

    resampling_ = config_.source_rate != config_.output_rate;
    if (resampling_ && !resampler_.configure(config_.source_rate, config_.output_rate, config_.channels,
                                             config_.quality)) {
        return -ENOTSUP;
    }

    const bool uac2 = config_.clock.class_version >= 0x0200;
    if (uac2 && config_.clock.control_interface != config_.interface_number) {
        // Best effort: when the AudioControl interface stays with the kernel the clock controls may
        // still be reachable, and configure_clock reports a definite failure.
        control_claimed_ = usb::claim_interface(fd_, config_.clock.control_interface, control_detached_) == 0;
    }
    int result = usb::claim_interface(fd_, config_.interface_number, streaming_detached_);
    if (result != 0) {
        release_interfaces();
        return result;
    }
    streaming_claimed_ = true;

    if (uac2) {
        usb::set_alternate_setting(fd_, config_.interface_number, 0);
        result = usb::configure_clock(fd_, config_.clock, config_.output_rate);
        if (result != 0) {
            release_interfaces();
            return result;
        }
    }
    result = usb::set_alternate_setting(fd_, config_.interface_number, config_.alternate_setting);
    if (result != 0) {
        release_interfaces();
        return result;
    }
    if (!uac2) {
        usb::ClockRoute route = config_.clock;
        route.endpoint_address = config_.endpoint_address;
        result = usb::configure_clock(fd_, route, config_.output_rate);
        if (result != 0) {
            release_interfaces();
            return result;
        }
    }

    const int packets = std::clamp(config_.packets_per_urb, 2, 64);
    const int urbs = std::clamp(config_.urb_count, 4, 32);
    const size_t urb_storage =
        sizeof(usbdevfs_urb) + static_cast<size_t>(packets) * sizeof(usbdevfs_iso_packet_desc);
    for (int index = 0; index < urbs; ++index) {
        auto slot = std::make_unique<UrbSlot>();
        slot->storage = std::make_unique<uint8_t[]>(urb_storage);
        std::memset(slot->storage.get(), 0, urb_storage);
        slot->data.resize(static_cast<size_t>(packets) * static_cast<size_t>(max_packet_bytes_));
        slot->urb = reinterpret_cast<usbdevfs_urb*>(slot->storage.get());
        slot->urb->type = USBDEVFS_URB_TYPE_ISO;
        slot->urb->endpoint = static_cast<unsigned char>(config_.endpoint_address);
        slot->urb->flags = USBDEVFS_URB_ISO_ASAP;
        slot->urb->buffer = slot->data.data();
        slot->urb->number_of_packets = packets;
        slot->urb->usercontext = slot.get();
        slots_.push_back(std::move(slot));
    }

    if (config_.feedback_endpoint_address > 0 && feedback_packet_bytes_ >= 3) {
        feedback_slot_ = std::make_unique<FeedbackSlot>();
        const size_t storage = sizeof(usbdevfs_urb) + sizeof(usbdevfs_iso_packet_desc);
        feedback_slot_->storage = std::make_unique<uint8_t[]>(storage);
        std::memset(feedback_slot_->storage.get(), 0, storage);
        auto* urb = reinterpret_cast<usbdevfs_urb*>(feedback_slot_->storage.get());
        urb->type = USBDEVFS_URB_TYPE_ISO;
        urb->endpoint = static_cast<unsigned char>(config_.feedback_endpoint_address);
        urb->flags = USBDEVFS_URB_ISO_ASAP;
        urb->buffer = feedback_slot_->data;
        urb->buffer_length = std::min<int>(feedback_packet_bytes_, sizeof(feedback_slot_->data));
        urb->number_of_packets = 1;
        urb->iso_frame_desc[0].length = static_cast<unsigned int>(urb->buffer_length);
        urb->usercontext = feedback_slot_.get();
        feedback_slot_->urb = urb;
    }

    const size_t scratch_frames = kProcessChunkFrames;
    pack_scratch_.resize(scratch_frames * static_cast<size_t>(output_frame_bytes_) * 2);
    float_input_.resize(scratch_frames * static_cast<size_t>(config_.channels));
    const double ratio = static_cast<double>(config_.output_rate) / config_.source_rate;
    float_output_.resize((static_cast<size_t>(scratch_frames * std::max(ratio, 1.0)) + 64) *
                         static_cast<size_t>(config_.channels));
    pack_scratch_.resize(std::max(pack_scratch_.size(),
                                  float_output_.size() / static_cast<size_t>(config_.channels) *
                                      static_cast<size_t>(output_frame_bytes_)));

    running_.store(true);
    last_completion_ns_.store(now_ns());
    transfer_thread_ = std::thread(&UsbAudioEngine::transfer_loop, this);
    return 0;
}

int UsbAudioEngine::prefill_frames() const {
    const int ring_frames = static_cast<int>(ring_.capacity() / static_cast<size_t>(output_frame_bytes_));
    const int urb_frames = static_cast<int>(slots_.size()) * std::clamp(config_.packets_per_urb, 2, 64) *
        std::max(1, config_.output_rate / intervals_per_second_);
    return std::min(ring_frames / 2, std::max(config_.output_rate / 25, urb_frames / 2));
}

int64_t UsbAudioEngine::write(const uint8_t* source, size_t length) {
    if (!running_.load()) return last_error_.load() != 0 ? last_error_.load() : -ENODEV;
    if (source == nullptr || length == 0) return 0;
    std::lock_guard<std::mutex> lock(writer_mutex_);
    drained_.store(false);
    const size_t frames = length / static_cast<size_t>(input_frame_bytes_);
    const bool processing = resampling_ || target_volume_.load() != 1.0f || applied_volume_ != 1.0f;
    const size_t consumed = processing ? write_processed(source, frames) : write_direct(source, frames);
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
        packer_.to_float(source + done * static_cast<size_t>(input_frame_bytes_), float_input_.data(), chunk);
        apply_volume(float_input_.data(), chunk);
        if (!resampling_) {
            push_float(float_input_.data(), chunk);
            done += chunk;
            continue;
        }
        // Never let soxr produce more than the ring can take, otherwise output would be dropped.
        const size_t room = std::min(output_capacity, free_frames);
        size_t consumed = 0;
        size_t produced = 0;
        if (!resampler_.process(float_input_.data(), chunk, consumed, float_output_.data(), room, produced)) {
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

void UsbAudioEngine::apply_volume(float* samples, size_t frames) {
    const float target = target_volume_.load();
    if (target == 1.0f && applied_volume_ == 1.0f) return;
    // Short one-pole ramp so volume changes never click.
    const float coefficient = std::min(1.0f, 1.0f / (0.005f * static_cast<float>(config_.source_rate)));
    const size_t channels = static_cast<size_t>(config_.channels);
    for (size_t frame = 0; frame < frames; ++frame) {
        applied_volume_ += (target - applied_volume_) * coefficient;
        if (std::abs(target - applied_volume_) < 1e-6f) applied_volume_ = target;
        for (size_t c = 0; c < channels; ++c) samples[frame * channels + c] *= applied_volume_;
    }
    if (!resampling_ && applied_volume_ != 1.0f) {
        inexact_samples_.fetch_add(static_cast<int64_t>(frames * channels));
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
    draining_.store(false);
    drained_.store(false);
    primed_.store(false);
    written_frames_.store(0);
    played_frames_.store(0);
    underruns_.store(0);
    last_completion_ns_.store(now_ns());
}

void UsbAudioEngine::drain() {
    std::lock_guard<std::mutex> lock(writer_mutex_);
    if (resampling_) {
        const size_t channels = static_cast<size_t>(config_.channels);
        while (true) {
            const size_t free_frames = ring_.free_space() / static_cast<size_t>(output_frame_bytes_);
            const size_t produced = resampler_.drain(
                float_output_.data(), std::min(free_frames, float_output_.size() / channels));
            if (produced == 0) break;
            push_float(float_output_.data(), produced);
        }
    }
    draining_.store(true);
    primed_.store(true);
}

void UsbAudioEngine::set_volume(float volume) {
    target_volume_.store(std::clamp(volume, 0.0f, 1.0f));
}

int64_t UsbAudioEngine::buffered_frames() const {
    return static_cast<int64_t>(ring_.size() / static_cast<size_t>(std::max(output_frame_bytes_, 1)));
}

bool UsbAudioEngine::stalled() const {
    if (!should_stream() || in_flight_.load() == 0) return false;
    return now_ns() - last_completion_ns_.load() > kStallTimeoutNs;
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
    values[kStatKernelDriverDetached] = (streaming_detached_ || control_detached_) ? 1 : 0;
    return values;
}

bool UsbAudioEngine::should_stream() const {
    if (!running_.load()) return false;
    if (playing_.load() && (primed_.load() || draining_.load()) && !drained_.load()) return true;
    return config_.keep_alive_while_paused && stream_started_.load();
}

int UsbAudioEngine::frames_for_next_packet() {
    const int64_t feedback = feedback_q16_.load();
    int frames;
    if (feedback > 0) {
        feedback_accumulator_ += feedback;
        frames = static_cast<int>(feedback_accumulator_ >> 16);
        feedback_accumulator_ -= static_cast<int64_t>(frames) << 16;
    } else {
        nominal_accumulator_ += config_.output_rate;
        frames = static_cast<int>(nominal_accumulator_ / intervals_per_second_);
        nominal_accumulator_ %= intervals_per_second_;
    }
    if (frames > max_frames_per_packet_) {
        // Carry the excess instead of dropping it so long-term timing stays exact.
        const int excess = frames - max_frames_per_packet_;
        if (feedback > 0) {
            feedback_accumulator_ += static_cast<int64_t>(excess) << 16;
        } else {
            nominal_accumulator_ += static_cast<int64_t>(excess) * intervals_per_second_;
        }
        frames = max_frames_per_packet_;
    }
    return std::max(frames, 0);
}

void UsbAudioEngine::fill_slot(UrbSlot& slot, bool deliver_audio) {
    size_t offset = 0;
    size_t audio_bytes = 0;
    slot.epoch = epoch_.load();
    const int packets = slot.urb->number_of_packets;
    for (int packet = 0; packet < packets; ++packet) {
        const size_t bytes = static_cast<size_t>(frames_for_next_packet()) * static_cast<size_t>(output_frame_bytes_);
        uint8_t* destination = slot.data.data() + offset;
        size_t copied = 0;
        if (deliver_audio && bytes > 0) {
            copied = ring_.read(destination, bytes);
            if (copied < bytes && !draining_.load()) underruns_.fetch_add(1);
            if (config_.dop) track_dop_marker(destination, copied);
        }
        if (copied < bytes) fill_silence(destination + copied, bytes - copied);
        audio_bytes += copied;
        auto& descriptor = slot.urb->iso_frame_desc[packet];
        descriptor.length = static_cast<unsigned int>(bytes);
        descriptor.actual_length = 0;
        descriptor.status = 0;
        offset += bytes;
    }
    slot.audio_bytes = audio_bytes;
    slot.urb->buffer_length = static_cast<int>(offset);
    slot.urb->actual_length = 0;
    slot.urb->status = 0;
    slot.urb->error_count = 0;
}

void UsbAudioEngine::track_dop_marker(const uint8_t* audio, size_t bytes) {
    const size_t frame = static_cast<size_t>(output_frame_bytes_);
    if (bytes < frame) return;
    // Marker is the top byte of the MSB-justified subslot of the last whole frame's first channel.
    const uint8_t marker = audio[bytes / frame * frame - frame + static_cast<size_t>(config_.slot.bytes) - 1];
    if (marker == 0x05) dop_next_marker_ = 0xFA;
    else if (marker == 0xFA) dop_next_marker_ = 0x05;
}

void UsbAudioEngine::fill_silence(uint8_t* destination, size_t bytes) {
    if (!config_.dop) {
        std::memset(destination, 0, bytes);
        return;
    }
    constexpr int64_t kDopIdle = 0x6969;
    const size_t frame = static_cast<size_t>(output_frame_bytes_);
    const size_t frames = bytes / frame;
    for (size_t f = 0; f < frames; ++f) {
        const int64_t word = (static_cast<int64_t>(dop_next_marker_) << 16 | kDopIdle) << (config_.slot.valid_bits - 24);
        for (int c = 0; c < config_.channels; ++c) {
            write_slot(destination + f * frame + static_cast<size_t>(c * config_.slot.bytes), word, config_.slot);
        }
        dop_next_marker_ = dop_next_marker_ == 0x05 ? 0xFA : 0x05;
    }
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
    auto* urb = feedback_slot_->urb;
    urb->status = 0;
    urb->error_count = 0;
    urb->actual_length = 0;
    urb->iso_frame_desc[0].status = 0;
    urb->iso_frame_desc[0].actual_length = 0;
    if (ioctl(fd_, USBDEVFS_SUBMITURB, urb) < 0) {
        feedback_errors_.fetch_add(1);
        return false;
    }
    feedback_slot_->submitted = true;
    feedback_in_flight_.store(true);
    return true;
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
    size_t completed = 0;
    for (int packet = 0; packet < urb->number_of_packets; ++packet) {
        const auto& descriptor = urb->iso_frame_desc[packet];
        if (descriptor.status != 0) {
            packet_errors_.fetch_add(1);
            last_error_.store(descriptor.status);
            continue;
        }
        if (descriptor.actual_length != 0 && descriptor.actual_length != descriptor.length) {
            short_transfers_.fetch_add(1);
        }
        completed += descriptor.actual_length > 0 ? descriptor.actual_length : descriptor.length;
    }
    if (slot.epoch == epoch_.load()) {
        played_frames_.fetch_add(static_cast<int64_t>(
            std::min(slot.audio_bytes, completed) / static_cast<size_t>(output_frame_bytes_)));
    }
}

void UsbAudioEngine::inspect_feedback(FeedbackSlot& slot) {
    slot.submitted = false;
    feedback_in_flight_.store(false);
    auto* urb = slot.urb;
    if (urb->status != 0 || urb->iso_frame_desc[0].status != 0) {
        if (urb->status != -ENOENT && urb->status != -ECONNRESET) feedback_errors_.fetch_add(1);
        return;
    }
    const int length = static_cast<int>(urb->iso_frame_desc[0].actual_length);
    if (length < 3) {
        feedback_errors_.fetch_add(1);
        return;
    }
    int64_t raw = static_cast<int64_t>(slot.data[0]) | (static_cast<int64_t>(slot.data[1]) << 8) |
        (static_cast<int64_t>(slot.data[2]) << 16);
    // Full speed: 10.14 in three bytes. High speed: 16.16 in four bytes, per microframe.
    int64_t q16 = raw << 2;
    if (length >= 4) {
        raw |= static_cast<int64_t>(slot.data[3]) << 24;
        q16 = raw;
    }
    if (q16 <= 0) {
        feedback_errors_.fetch_add(1);
        return;
    }
    q16 *= microframes_per_interval_;
    const int64_t nominal = (static_cast<int64_t>(config_.output_rate) << 16) / intervals_per_second_;
    auto plausible = [nominal](int64_t value) { return value > nominal * 3 / 4 && value < nominal * 5 / 4; };
    // Some DACs report in the "wrong" fixed-point format (as Linux works around); find the shift once.
    if (!feedback_shift_locked_) {
        for (int shift = -4; shift <= 4; ++shift) {
            const int64_t candidate = shift >= 0 ? q16 << shift : q16 >> -shift;
            if (plausible(candidate)) {
                feedback_shift_ = shift;
                feedback_shift_locked_ = true;
                break;
            }
        }
    }
    const int64_t value = feedback_shift_ >= 0 ? q16 << feedback_shift_ : q16 >> -feedback_shift_;
    if (!plausible(value)) {
        feedback_errors_.fetch_add(1);
        return;
    }
    const int64_t previous = feedback_q16_.load();
    const int64_t smoothed = previous > 0 ? previous + (value - previous) / 8 : value;
    feedback_q16_.store(smoothed);
    const int64_t millihz = smoothed * intervals_per_second_ * 1000 / (int64_t{1} << 16);
    measured_rate_millihz_.store(millihz);
    const int64_t nominal_millihz = static_cast<int64_t>(config_.output_rate) * 1000;
    drift_ppm_.store((millihz - nominal_millihz) * 1'000'000 / nominal_millihz);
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
        } else if (urb->usercontext != nullptr) {
            inspect_audio(*static_cast<UrbSlot*>(urb->usercontext));
        }
    }
}

void UsbAudioEngine::transfer_loop() {
    setpriority(PRIO_PROCESS, static_cast<id_t>(gettid()), kUrgentAudioPriority);
    while (running_.load()) {
        if (should_stream()) {
            const bool deliver = playing_.load() && (primed_.load() || draining_.load());
            if (deliver) stream_started_.store(true);
            submit_feedback();
            for (const auto& slot : slots_) {
                if (!slot->submitted && !submit(*slot, deliver)) {
                    if (last_error_.load() == -ENODEV) running_.store(false);
                    break;
                }
            }
        }
        if (draining_.load() && ring_.size() == 0) {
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
         (in_flight_.load() > 0 || feedback_in_flight_.load()); ++attempt) {
        pollfd descriptor{fd_, POLLOUT, 0};
        poll(&descriptor, 1, 5);
        void* completed = nullptr;
        while (ioctl(fd_, USBDEVFS_REAPURBNDELAY, &completed) == 0 && completed != nullptr) {
            auto* urb = static_cast<usbdevfs_urb*>(completed);
            if (feedback_slot_ != nullptr && urb == feedback_slot_->urb) {
                feedback_slot_->submitted = false;
                feedback_in_flight_.store(false);
            } else if (urb->usercontext != nullptr) {
                static_cast<UrbSlot*>(urb->usercontext)->submitted = false;
                in_flight_.fetch_sub(1);
            }
            completed = nullptr;
        }
    }
}

void UsbAudioEngine::discard_submitted() {
    if (fd_ < 0) return;
    for (const auto& slot : slots_) {
        if (slot->submitted) ioctl(fd_, USBDEVFS_DISCARDURB, slot->urb);
    }
    if (feedback_slot_ != nullptr && feedback_slot_->submitted) {
        ioctl(fd_, USBDEVFS_DISCARDURB, feedback_slot_->urb);
    }
}

void UsbAudioEngine::release_interfaces() {
    if (fd_ < 0) return;
    if (streaming_claimed_) {
        usb::set_alternate_setting(fd_, config_.interface_number, 0);
        // Kernel drivers are handed back later by Kotlin once the DAC idles, so back-to-back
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

}  // namespace inami::audio
