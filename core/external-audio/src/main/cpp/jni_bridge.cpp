#include <jni.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <cerrno>
#include <chrono>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <fcntl.h>
#include <linux/usbdevice_fs.h>
#include <memory>
#include <mutex>
#include <sys/ioctl.h>
#include <thread>
#include <unistd.h>
#include <vector>

namespace {

constexpr int kInvalidArgument = -EINVAL;
constexpr int kProbePacketCount = 4;
constexpr auto kReapSleep = std::chrono::milliseconds(1);
constexpr auto kProbeTimeout = std::chrono::milliseconds(300);
constexpr auto kStallTimeout = std::chrono::milliseconds(750);

int negative_errno() {
    return errno == 0 ? -EIO : -errno;
}

int duplicate_fd(int fd) {
#if defined(F_DUPFD_CLOEXEC)
    return fcntl(fd, F_DUPFD_CLOEXEC, 0);
#else
    const int duplicate = dup(fd);
    if (duplicate >= 0) {
        fcntl(duplicate, F_SETFD, FD_CLOEXEC);
    }
    return duplicate;
#endif
}

int effective_packet_size(int raw_maximum_packet_size) {
    const int payload = raw_maximum_packet_size & 0x7ff;
    const int transactions = 1 + ((raw_maximum_packet_size >> 11) & 0x3);
    return payload * transactions;
}

int usb_units_per_second(int fd, int interval) {
    int speed = 2;
#if defined(USBDEVFS_GET_SPEED)
    const int detected_speed = ioctl(fd, USBDEVFS_GET_SPEED);
    if (detected_speed > 0) {
        speed = detected_speed;
    }
#endif
    if (speed >= 3) {
        const int exponent = std::clamp(interval - 1, 0, 7);
        return std::max(1, 8000 >> exponent);
    }
    return std::max(1, 1000 / std::max(1, interval));
}

int set_uac1_sample_rate(int fd, int endpoint_address, int sample_rate) {
    uint8_t frequency[3] = {
        static_cast<uint8_t>(sample_rate & 0xff),
        static_cast<uint8_t>((sample_rate >> 8) & 0xff),
        static_cast<uint8_t>((sample_rate >> 16) & 0xff),
    };
    usbdevfs_ctrltransfer control{};
    control.bRequestType = 0x22;
    control.bRequest = 0x01;
    control.wValue = 0x0100;
    control.wIndex = static_cast<uint16_t>(endpoint_address);
    control.wLength = sizeof(frequency);
    control.timeout = 1000;
    control.data = frequency;
    const int transferred = ioctl(fd, USBDEVFS_CONTROL, &control);
    if (transferred != static_cast<int>(sizeof(frequency))) {
        return transferred < 0 ? negative_errno() : -EIO;
    }
    return 0;
}

int set_uac2_sample_rate(
    int fd,
    int audio_control_interface_number,
    int clock_source_id,
    int sample_rate) {
    uint8_t frequency[4] = {
        static_cast<uint8_t>(sample_rate & 0xff),
        static_cast<uint8_t>((sample_rate >> 8) & 0xff),
        static_cast<uint8_t>((sample_rate >> 16) & 0xff),
        static_cast<uint8_t>((sample_rate >> 24) & 0xff),
    };
    usbdevfs_ctrltransfer control{};
    control.bRequestType = 0x21;
    control.bRequest = 0x01;
    control.wValue = 0x0100;
    control.wIndex = static_cast<uint16_t>(
        (clock_source_id << 8) | (audio_control_interface_number & 0xff));
    control.wLength = sizeof(frequency);
    control.timeout = 1000;
    control.data = frequency;
    const int transferred = ioctl(fd, USBDEVFS_CONTROL, &control);
    if (transferred != static_cast<int>(sizeof(frequency))) {
        return transferred < 0 ? negative_errno() : -EIO;
    }
    return 0;
}

class RingBuffer {
public:
    explicit RingBuffer(size_t capacity)
        : bytes_(std::max<size_t>(capacity, 1)) {}

    size_t write(const uint8_t* source, size_t length) {
        std::lock_guard<std::mutex> lock(mutex_);
        const size_t count = std::min(length, bytes_.size() - size_);
        const size_t first = std::min(count, bytes_.size() - write_index_);
        std::memcpy(bytes_.data() + write_index_, source, first);
        std::memcpy(bytes_.data(), source + first, count - first);
        write_index_ = (write_index_ + count) % bytes_.size();
        size_ += count;
        return count;
    }

    size_t read(uint8_t* destination, size_t length) {
        std::lock_guard<std::mutex> lock(mutex_);
        const size_t count = std::min(length, size_);
        const size_t first = std::min(count, bytes_.size() - read_index_);
        std::memcpy(destination, bytes_.data() + read_index_, first);
        std::memcpy(destination + first, bytes_.data(), count - first);
        read_index_ = (read_index_ + count) % bytes_.size();
        size_ -= count;
        return count;
    }

    void clear() {
        std::lock_guard<std::mutex> lock(mutex_);
        read_index_ = 0;
        write_index_ = 0;
        size_ = 0;
    }

    size_t size() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return size_;
    }

private:
    mutable std::mutex mutex_;
    std::vector<uint8_t> bytes_;
    size_t read_index_ = 0;
    size_t write_index_ = 0;
    size_t size_ = 0;
};

struct UrbContext {
    enum class Type { Audio, Feedback };
    explicit UrbContext(Type type_value) : type(type_value) {}
    Type type;
};

struct UrbSlot : UrbContext {
    UrbSlot() : UrbContext(Type::Audio) {}
    std::unique_ptr<uint8_t[]> urb_storage;
    std::vector<uint8_t> data;
    usbdevfs_urb* urb = nullptr;
    bool submitted = false;
    size_t audio_bytes = 0;
    uint64_t epoch = 0;
};

struct FeedbackSlot : UrbContext {
    FeedbackSlot() : UrbContext(Type::Feedback) {}
    std::unique_ptr<uint8_t[]> urb_storage;
    std::array<uint8_t, 4> data{};
    usbdevfs_urb* urb = nullptr;
    bool submitted = false;
};


class UsbAudioEngine {
public:
    UsbAudioEngine(
        int source_fd,
        int interface_number,
        int alternate_setting,
        int endpoint_address,
        int maximum_packet_size,
        int interval,
        int audio_control_interface_number,
        int clock_source_id,
        int feedback_endpoint_address,
        int feedback_maximum_packet_size,
        int class_version,
        int sample_rate,
        int channel_count,
        int bytes_per_sample,
        int ring_buffer_frames,
        int packets_per_urb,
        int urb_count)
        : fd_(duplicate_fd(source_fd)),
          interface_number_(interface_number),
          audio_control_interface_number_(audio_control_interface_number),
          clock_source_id_(clock_source_id),
          alternate_setting_(alternate_setting),
          endpoint_address_(endpoint_address),
          maximum_packet_size_(effective_packet_size(maximum_packet_size)),
          feedback_endpoint_address_(feedback_endpoint_address),
          feedback_maximum_packet_size_(effective_packet_size(feedback_maximum_packet_size)),
          class_version_(class_version),
          sample_rate_(sample_rate),
          bytes_per_frame_(channel_count * bytes_per_sample),
          usb_units_per_second_(fd_ >= 0 ? usb_units_per_second(fd_, interval) : 1000),
          packets_per_urb_(std::clamp(packets_per_urb, 2, 32)),
          ring_(static_cast<size_t>(std::max(ring_buffer_frames, 256)) *
                static_cast<size_t>(std::max(bytes_per_frame_, 1))),
          buffer_size_frames_(std::max(ring_buffer_frames, 256)) {
        requested_urb_count_ = std::clamp(urb_count, 4, 32);
    }

    ~UsbAudioEngine() {
        release();
    }

    int initialize() {
        if (fd_ < 0 || interface_number_ < 0 || alternate_setting_ < 0 ||
            endpoint_address_ <= 0 || maximum_packet_size_ <= 0 || sample_rate_ <= 0 ||
            bytes_per_frame_ <= 0) {
            return kInvalidArgument;
        }

        unsigned int interface_value = static_cast<unsigned int>(interface_number_);
        if (ioctl(fd_, USBDEVFS_CLAIMINTERFACE, &interface_value) < 0) {
            return negative_errno();
        }
        claimed_ = true;

        usbdevfs_setinterface setting{};
        setting.interface = interface_number_;
        setting.altsetting = alternate_setting_;
        if (ioctl(fd_, USBDEVFS_SETINTERFACE, &setting) < 0) {
            const int result = negative_errno();
            release_interface();
            return result;
        }

        if (class_version_ > 0 && class_version_ < 0x0200) {
            const int result = set_uac1_sample_rate(fd_, endpoint_address_, sample_rate_);
            if (result != 0) {
                release_interface();
                return result;
            }
        } else if (class_version_ >= 0x0200 && clock_source_id_ > 0) {
            const int result = set_uac2_sample_rate(
                fd_, audio_control_interface_number_, clock_source_id_, sample_rate_);
            if (result != 0) {
                release_interface();
                return result;
            }
        }

        const size_t largest_urb =
            static_cast<size_t>(packets_per_urb_) * static_cast<size_t>(maximum_packet_size_);
        slots_.reserve(static_cast<size_t>(requested_urb_count_));
        for (int index = 0; index < requested_urb_count_; ++index) {
            auto slot = std::make_unique<UrbSlot>();
            const size_t storage_size =
                sizeof(usbdevfs_urb) +
                static_cast<size_t>(packets_per_urb_) * sizeof(usbdevfs_iso_packet_desc);
            slot->urb_storage = std::make_unique<uint8_t[]>(storage_size);
            std::memset(slot->urb_storage.get(), 0, storage_size);
            slot->data.resize(largest_urb);
            slot->urb = reinterpret_cast<usbdevfs_urb*>(slot->urb_storage.get());
            slot->urb->type = USBDEVFS_URB_TYPE_ISO;
            slot->urb->endpoint = static_cast<unsigned char>(endpoint_address_);
            slot->urb->flags = USBDEVFS_URB_ISO_ASAP;
            slot->urb->buffer = slot->data.data();
            slot->urb->number_of_packets = packets_per_urb_;
            slot->urb->usercontext = slot.get();
            slots_.push_back(std::move(slot));
        }

        if (feedback_endpoint_address_ > 0 && feedback_maximum_packet_size_ >= 3) {
            feedback_slot_ = std::make_unique<FeedbackSlot>();
            const size_t storage_size = sizeof(usbdevfs_urb) + sizeof(usbdevfs_iso_packet_desc);
            feedback_slot_->urb_storage = std::make_unique<uint8_t[]>(storage_size);
            std::memset(feedback_slot_->urb_storage.get(), 0, storage_size);
            feedback_slot_->urb = reinterpret_cast<usbdevfs_urb*>(feedback_slot_->urb_storage.get());
            feedback_slot_->urb->type = USBDEVFS_URB_TYPE_ISO;
            feedback_slot_->urb->endpoint =
                static_cast<unsigned char>(feedback_endpoint_address_);
            feedback_slot_->urb->flags = USBDEVFS_URB_ISO_ASAP;
            feedback_slot_->urb->buffer = feedback_slot_->data.data();
            feedback_slot_->urb->buffer_length =
                std::min<int>(feedback_maximum_packet_size_, feedback_slot_->data.size());
            feedback_slot_->urb->number_of_packets = 1;
            feedback_slot_->urb->iso_frame_desc[0].length =
                feedback_slot_->urb->buffer_length;
            feedback_slot_->urb->usercontext = feedback_slot_.get();
        }

        running_.store(true);
        last_completion_ns_.store(now_ns());
        transfer_thread_ = std::thread(&UsbAudioEngine::transfer_loop, this);
        return 0;
    }

    size_t write(const uint8_t* source, size_t length) {
        if (!running_.load() || source == nullptr || length == 0) {
            return 0;
        }
        const size_t aligned = length - (length % static_cast<size_t>(bytes_per_frame_));
        const size_t consumed = ring_.write(source, aligned);
        if (consumed > 0) {
            started_.store(true);
            written_frames_.fetch_add(
                static_cast<int64_t>(consumed / static_cast<size_t>(bytes_per_frame_)));
        }
        return consumed;
    }

    void play() {
        if (running_.load()) {
            playing_.store(true);
        }
    }

    void pause() {
        playing_.store(false);
    }

    void flush() {
        ring_.clear();
        epoch_.fetch_add(1);
        fractional_accumulator_ = 0;
        feedback_accumulator_ = 0;
        written_frames_.store(0);
        played_frames_.store(0);
        underruns_.store(0);
        started_.store(false);
        last_completion_ns_.store(now_ns());
    }

    void stop() {
        playing_.store(false);
        flush();
    }

    void release() {
        if (!released_.exchange(true)) {
            running_.store(false);
            playing_.store(false);
            discard_submitted();
            if (transfer_thread_.joinable()) {
                transfer_thread_.join();
            }
            discard_submitted();
            release_interface();
            if (fd_ >= 0) {
                close(fd_);
                fd_ = -1;
            }
        }
    }

    int64_t position_frames() const {
        return played_frames_.load();
    }

    int64_t buffered_frames() const {
        return static_cast<int64_t>(ring_.size() / static_cast<size_t>(bytes_per_frame_));
    }

    int64_t buffer_size_frames() const {
        return buffer_size_frames_;
    }

    bool stalled() const {
        if (!playing_.load() || !started_.load() || in_flight_.load() == 0) {
            return false;
        }
        return now_ns() - last_completion_ns_.load() >
            std::chrono::duration_cast<std::chrono::nanoseconds>(kStallTimeout).count();
    }

    std::vector<int64_t> stats() const {
        return {
            written_frames_.load(),
            played_frames_.load(),
            buffered_frames(),
            underruns_.load(),
            packet_errors_.load(),
            short_transfers_.load(),
            last_error_.load(),
            feedback_errors_.load(),
            measured_rate_millihz_.load(),
            drift_ppm_.load(),
        };
    }

private:
    static int64_t now_ns() {
        return std::chrono::duration_cast<std::chrono::nanoseconds>(
                   std::chrono::steady_clock::now().time_since_epoch())
            .count();
    }

    void fill_slot(UrbSlot& slot) {
        size_t offset = 0;
        size_t audio_bytes = 0;
        slot.epoch = epoch_.load();
        for (int packet = 0; packet < packets_per_urb_; ++packet) {
            int frames = 0;
            const int64_t feedback_value = feedback_value_.load();
            const int feedback_fraction_bits = feedback_fraction_bits_.load();
            if (feedback_value > 0 && feedback_fraction_bits > 0) {
                feedback_accumulator_ += feedback_value;
                frames = static_cast<int>(feedback_accumulator_ >> feedback_fraction_bits);
                feedback_accumulator_ -=
                    static_cast<int64_t>(frames) << feedback_fraction_bits;
            } else {
                fractional_accumulator_ += sample_rate_;
                frames = fractional_accumulator_ / usb_units_per_second_;
                fractional_accumulator_ %= usb_units_per_second_;
            }
            const int requested_bytes = frames * bytes_per_frame_;
            if (requested_bytes <= 0 || requested_bytes > maximum_packet_size_) {
                last_error_.store(-EMSGSIZE);
                slot.urb->iso_frame_desc[packet].length = 0;
                continue;
            }
            const size_t copied =
                ring_.read(slot.data.data() + offset, static_cast<size_t>(requested_bytes));
            if (copied < static_cast<size_t>(requested_bytes)) {
                std::memset(
                    slot.data.data() + offset + copied,
                    0,
                    static_cast<size_t>(requested_bytes) - copied);
                if (started_.load()) {
                    underruns_.fetch_add(1);
                }
            }
            audio_bytes += copied;
            slot.urb->iso_frame_desc[packet].length = requested_bytes;
            slot.urb->iso_frame_desc[packet].actual_length = 0;
            slot.urb->iso_frame_desc[packet].status = 0;
            offset += static_cast<size_t>(requested_bytes);
        }
        slot.audio_bytes = audio_bytes;
        slot.urb->buffer_length = static_cast<int>(offset);
        slot.urb->actual_length = 0;
        slot.urb->status = 0;
        slot.urb->error_count = 0;
    }

    bool submit(UrbSlot& slot) {
        fill_slot(slot);
        if (slot.urb->buffer_length <= 0) {
            return false;
        }
        if (ioctl(fd_, USBDEVFS_SUBMITURB, slot.urb) < 0) {
            last_error_.store(negative_errno());
            return false;
        }
        slot.submitted = true;
        in_flight_.fetch_add(1);
        return true;
    }

    void inspect_audio_completion(UrbSlot& slot) {
        slot.submitted = false;
        in_flight_.fetch_sub(1);
        last_completion_ns_.store(now_ns());

        if (slot.urb->status != 0) {
            if (slot.urb->status != -ENOENT && slot.urb->status != -ECONNRESET &&
                slot.urb->status != -ENODEV) {
                packet_errors_.fetch_add(1);
                last_error_.store(slot.urb->status);
            }
            return;
        }

        size_t completed_bytes = 0;
        for (int packet = 0; packet < packets_per_urb_; ++packet) {
            const auto& descriptor = slot.urb->iso_frame_desc[packet];
            if (descriptor.status != 0) {
                packet_errors_.fetch_add(1);
                last_error_.store(descriptor.status);
                continue;
            }
            if (descriptor.actual_length != descriptor.length && descriptor.actual_length != 0) {
                short_transfers_.fetch_add(1);
            }
            completed_bytes += descriptor.actual_length > 0
                ? static_cast<size_t>(descriptor.actual_length)
                : static_cast<size_t>(descriptor.length);
        }

        if (slot.epoch == epoch_.load()) {
            const size_t media_bytes = std::min(slot.audio_bytes, completed_bytes);
            played_frames_.fetch_add(
                static_cast<int64_t>(media_bytes / static_cast<size_t>(bytes_per_frame_)));
        }
    }

    bool submit_feedback() {
        if (feedback_slot_ == nullptr || feedback_slot_->submitted) {
            return true;
        }
        auto& slot = *feedback_slot_;
        slot.urb->status = 0;
        slot.urb->error_count = 0;
        slot.urb->actual_length = 0;
        slot.urb->iso_frame_desc[0].status = 0;
        slot.urb->iso_frame_desc[0].actual_length = 0;
        if (ioctl(fd_, USBDEVFS_SUBMITURB, slot.urb) < 0) {
            feedback_errors_.fetch_add(1);
            last_error_.store(negative_errno());
            return false;
        }
        slot.submitted = true;
        feedback_in_flight_.store(true);
        return true;
    }

    void inspect_feedback_completion(FeedbackSlot& slot) {
        slot.submitted = false;
        feedback_in_flight_.store(false);
        if (slot.urb->status != 0 || slot.urb->iso_frame_desc[0].status != 0) {
            if (slot.urb->status != -ENOENT && slot.urb->status != -ECONNRESET) {
                feedback_errors_.fetch_add(1);
                last_error_.store(
                    slot.urb->status != 0
                        ? slot.urb->status
                        : slot.urb->iso_frame_desc[0].status);
            }
            return;
        }

        const int length = slot.urb->iso_frame_desc[0].actual_length;
        if (length < 3) {
            feedback_errors_.fetch_add(1);
            return;
        }
        int64_t value =
            static_cast<int64_t>(slot.data[0]) |
            (static_cast<int64_t>(slot.data[1]) << 8) |
            (static_cast<int64_t>(slot.data[2]) << 16);
        int fraction_bits = 14;
        if (length >= 4) {
            value |= static_cast<int64_t>(slot.data[3]) << 24;
            fraction_bits = 16;
        }
        if (value <= 0) {
            feedback_errors_.fetch_add(1);
            return;
        }
        const int64_t normalized_q16 = value << (16 - fraction_bits);
        const int64_t nominal_q16 =
            (static_cast<int64_t>(sample_rate_) << 16) / usb_units_per_second_;
        if (normalized_q16 < nominal_q16 * 3 / 4 ||
            normalized_q16 > nominal_q16 * 5 / 4) {
            feedback_errors_.fetch_add(1);
            return;
        }
        const int64_t previous = feedback_value_.load();
        const int64_t smoothed_q16 = previous > 0
            ? previous + (normalized_q16 - previous) / 8
            : normalized_q16;
        feedback_value_.store(smoothed_q16);
        feedback_fraction_bits_.store(16);
        const int64_t measured_millihz =
            smoothed_q16 * usb_units_per_second_ * 1000 / (1LL << 16);
        measured_rate_millihz_.store(measured_millihz);
        drift_ppm_.store(
            (measured_millihz - static_cast<int64_t>(sample_rate_) * 1000) * 1'000'000 /
            (static_cast<int64_t>(sample_rate_) * 1000));
    }

    void inspect_reaped(void* completed) {
        auto* urb = reinterpret_cast<usbdevfs_urb*>(completed);
        auto* context = static_cast<UrbContext*>(urb->usercontext);
        if (context == nullptr) {
            return;
        }
        if (context->type == UrbContext::Type::Feedback) {
            inspect_feedback_completion(*static_cast<FeedbackSlot*>(context));
        } else {
            inspect_audio_completion(*static_cast<UrbSlot*>(context));
        }
    }

    void transfer_loop() {
        while (running_.load()) {
            if (playing_.load() && started_.load()) {
                submit_feedback();
                for (const auto& slot : slots_) {
                    if (!slot->submitted && !submit(*slot)) {
                        if (last_error_.load() == -ENODEV) {
                            running_.store(false);
                            break;
                        }
                    }
                }
            }

            void* completed = nullptr;
            const int result = ioctl(fd_, USBDEVFS_REAPURBNDELAY, &completed);
            if (result == 0 && completed != nullptr) {
                inspect_reaped(completed);
                continue;
            }
            if (result < 0 && errno != EAGAIN && errno != EINTR) {
                last_error_.store(negative_errno());
                if (errno == ENODEV || errno == EBADF) {
                    running_.store(false);
                    break;
                }
            }
            std::this_thread::sleep_for(kReapSleep);
        }

        for (int attempts = 0; attempts < 100 &&
             (in_flight_.load() > 0 || feedback_in_flight_.load()); ++attempts) {
            void* completed = nullptr;
            if (ioctl(fd_, USBDEVFS_REAPURBNDELAY, &completed) == 0 && completed != nullptr) {
                inspect_reaped(completed);
            } else {
                std::this_thread::sleep_for(kReapSleep);
            }
        }
    }

    void discard_submitted() {
        if (fd_ < 0) {
            return;
        }
        for (const auto& slot : slots_) {
            if (slot->submitted) {
                ioctl(fd_, USBDEVFS_DISCARDURB, slot->urb);
            }
        }
        if (feedback_slot_ != nullptr && feedback_slot_->submitted) {
            ioctl(fd_, USBDEVFS_DISCARDURB, feedback_slot_->urb);
        }
    }

    void release_interface() {
        if (!claimed_ || fd_ < 0) {
            return;
        }
        unsigned int interface_value = static_cast<unsigned int>(interface_number_);
        ioctl(fd_, USBDEVFS_RELEASEINTERFACE, &interface_value);
        claimed_ = false;
    }

    int fd_;
    const int interface_number_;
    const int audio_control_interface_number_;
    const int clock_source_id_;
    const int alternate_setting_;
    const int endpoint_address_;
    const int maximum_packet_size_;
    const int feedback_endpoint_address_;
    const int feedback_maximum_packet_size_;
    const int class_version_;
    const int sample_rate_;
    const int bytes_per_frame_;
    const int usb_units_per_second_;
    const int packets_per_urb_;
    int requested_urb_count_ = 0;
    const int64_t buffer_size_frames_;
    RingBuffer ring_;
    std::vector<std::unique_ptr<UrbSlot>> slots_;
    std::unique_ptr<FeedbackSlot> feedback_slot_;
    std::thread transfer_thread_;
    bool claimed_ = false;
    int fractional_accumulator_ = 0;
    int64_t feedback_accumulator_ = 0;
    std::atomic<bool> running_{false};
    std::atomic<bool> playing_{false};
    std::atomic<bool> started_{false};
    std::atomic<bool> released_{false};
    std::atomic<int> in_flight_{0};
    std::atomic<bool> feedback_in_flight_{false};
    std::atomic<int64_t> feedback_value_{0};
    std::atomic<int> feedback_fraction_bits_{0};
    std::atomic<uint64_t> epoch_{0};
    std::atomic<int64_t> written_frames_{0};
    std::atomic<int64_t> played_frames_{0};
    std::atomic<int64_t> underruns_{0};
    std::atomic<int64_t> packet_errors_{0};
    std::atomic<int64_t> short_transfers_{0};
    std::atomic<int64_t> feedback_errors_{0};
    std::atomic<int64_t> measured_rate_millihz_{0};
    std::atomic<int64_t> drift_ppm_{0};
    std::atomic<int64_t> last_completion_ns_{0};
    std::atomic<int64_t> last_error_{0};
};

UsbAudioEngine* from_handle(jlong handle) {
    return reinterpret_cast<UsbAudioEngine*>(static_cast<intptr_t>(handle));
}

jintArray probe_result(JNIEnv* env, int code, bool claimed, bool alternate, bool submitted) {
    const jint values[] = {
        code,
        claimed ? 1 : 0,
        alternate ? 1 : 0,
        submitted ? 1 : 0,
    };
    jintArray result = env->NewIntArray(4);
    if (result != nullptr) {
        env->SetIntArrayRegion(result, 0, 4, values);
    }
    return result;
}

}  // namespace

extern "C" JNIEXPORT jintArray JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeProbe(
    JNIEnv* env,
    jobject,
    jint file_descriptor,
    jint interface_number,
    jint alternate_setting,
    jint endpoint_address,
    jint maximum_packet_size,
    jint interval,
    jint audio_control_interface_number,
    jint clock_source_id,
    jint class_version,
    jint sample_rate,
    jint bytes_per_frame) {
    const int fd = duplicate_fd(file_descriptor);
    if (fd < 0) {
        return probe_result(env, negative_errno(), false, false, false);
    }

    bool claimed = false;
    bool alternate = false;
    bool submitted = false;
    int code = 0;
    unsigned int interface_value = static_cast<unsigned int>(interface_number);
    if (ioctl(fd, USBDEVFS_CLAIMINTERFACE, &interface_value) < 0) {
        code = negative_errno();
    } else {
        claimed = true;
        usbdevfs_setinterface setting{};
        setting.interface = interface_number;
        setting.altsetting = alternate_setting;
        if (ioctl(fd, USBDEVFS_SETINTERFACE, &setting) < 0) {
            code = negative_errno();
        } else {
            alternate = true;
            if (class_version > 0 && class_version < 0x0200) {
                code = set_uac1_sample_rate(fd, endpoint_address, sample_rate);
            } else if (class_version >= 0x0200 && clock_source_id > 0) {
                code = set_uac2_sample_rate(
                    fd, audio_control_interface_number, clock_source_id, sample_rate);
            }
            if (code != 0) {
                ioctl(fd, USBDEVFS_RELEASEINTERFACE, &interface_value);
                close(fd);
                return probe_result(env, code, claimed, alternate, false);
            }
            const int packet_capacity = effective_packet_size(maximum_packet_size);
            const int units_per_second = usb_units_per_second(fd, interval);
            const size_t storage_size =
                sizeof(usbdevfs_urb) + kProbePacketCount * sizeof(usbdevfs_iso_packet_desc);
            auto storage = std::make_unique<uint8_t[]>(storage_size);
            std::memset(storage.get(), 0, storage_size);
            auto* urb = reinterpret_cast<usbdevfs_urb*>(storage.get());
            std::vector<uint8_t> silence(
                static_cast<size_t>(kProbePacketCount) * static_cast<size_t>(packet_capacity));
            urb->type = USBDEVFS_URB_TYPE_ISO;
            urb->endpoint = static_cast<unsigned char>(endpoint_address);
            urb->flags = USBDEVFS_URB_ISO_ASAP;
            urb->buffer = silence.data();
            urb->number_of_packets = kProbePacketCount;
            int accumulator = 0;
            int total_bytes = 0;
            for (int packet = 0; packet < kProbePacketCount; ++packet) {
                accumulator += sample_rate;
                const int frames = accumulator / units_per_second;
                accumulator %= units_per_second;
                const int packet_bytes = frames * bytes_per_frame;
                if (packet_bytes <= 0 || packet_bytes > packet_capacity) {
                    code = -EMSGSIZE;
                    break;
                }
                urb->iso_frame_desc[packet].length = packet_bytes;
                total_bytes += packet_bytes;
            }
            urb->buffer_length = total_bytes;

            if (code == 0) {
                if (ioctl(fd, USBDEVFS_SUBMITURB, urb) < 0) {
                    code = negative_errno();
                } else {
                    const auto deadline = std::chrono::steady_clock::now() + kProbeTimeout;
                    while (std::chrono::steady_clock::now() < deadline) {
                        void* completed = nullptr;
                        if (ioctl(fd, USBDEVFS_REAPURBNDELAY, &completed) == 0 &&
                            completed == urb) {
                            submitted = urb->status == 0 && urb->error_count == 0;
                            for (int packet = 0; packet < kProbePacketCount; ++packet) {
                                submitted = submitted && urb->iso_frame_desc[packet].status == 0;
                            }
                            if (!submitted && code == 0) {
                                code = urb->status != 0 ? urb->status : -EIO;
                            }
                            break;
                        }
                        if (errno != EAGAIN && errno != EINTR) {
                            code = negative_errno();
                            break;
                        }
                        std::this_thread::sleep_for(kReapSleep);
                    }
                    if (!submitted) {
                        ioctl(fd, USBDEVFS_DISCARDURB, urb);
                        void* completed = nullptr;
                        for (int attempts = 0; attempts < 50; ++attempts) {
                            if (ioctl(fd, USBDEVFS_REAPURBNDELAY, &completed) == 0) {
                                break;
                            }
                            std::this_thread::sleep_for(kReapSleep);
                        }
                        if (code == 0) {
                            code = -ETIMEDOUT;
                        }
                    }
                }
            }
        }
    }

    if (claimed) {
        ioctl(fd, USBDEVFS_RELEASEINTERFACE, &interface_value);
    }
    close(fd);
    return probe_result(env, code, claimed, alternate, submitted);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeOpen(
    JNIEnv*,
    jobject,
    jint file_descriptor,
    jint interface_number,
    jint alternate_setting,
    jint endpoint_address,
    jint maximum_packet_size,
    jint interval,
    jint audio_control_interface_number,
    jint clock_source_id,
    jint feedback_endpoint_address,
    jint feedback_maximum_packet_size,
    jint class_version,
    jint sample_rate,
    jint channel_count,
    jint bytes_per_sample,
    jint ring_buffer_frames,
    jint packets_per_urb,
    jint urb_count) {
    auto engine = std::make_unique<UsbAudioEngine>(
        file_descriptor,
        interface_number,
        alternate_setting,
        endpoint_address,
        maximum_packet_size,
        interval,
        audio_control_interface_number,
        clock_source_id,
        feedback_endpoint_address,
        feedback_maximum_packet_size,
        class_version,
        sample_rate,
        channel_count,
        bytes_per_sample,
        ring_buffer_frames,
        packets_per_urb,
        urb_count);
    const int result = engine->initialize();
    if (result != 0) {
        return static_cast<jlong>(result);
    }
    return static_cast<jlong>(
        reinterpret_cast<intptr_t>(engine.release()));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeWrite(
    JNIEnv* env,
    jobject,
    jlong handle,
    jobject buffer,
    jint offset,
    jint length) {
    UsbAudioEngine* engine = from_handle(handle);
    auto* base = static_cast<uint8_t*>(env->GetDirectBufferAddress(buffer));
    const jlong capacity = env->GetDirectBufferCapacity(buffer);
    if (engine == nullptr || base == nullptr || offset < 0 || length < 0 ||
        static_cast<jlong>(offset) + length > capacity) {
        return kInvalidArgument;
    }
    return static_cast<jint>(
        engine->write(base + offset, static_cast<size_t>(length)));
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativePlay(
    JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) engine->play();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativePause(
    JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) engine->pause();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeFlush(
    JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) engine->flush();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeStop(
    JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) engine->stop();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeRelease(
    JNIEnv*, jobject, jlong handle) {
    delete from_handle(handle);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativePositionFrames(
    JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) return engine->position_frames();
    return 0;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeBufferedFrames(
    JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) return engine->buffered_frames();
    return 0;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeIsStalled(
    JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) return engine->stalled() ? JNI_TRUE : JNI_FALSE;
    return JNI_FALSE;
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeStats(
    JNIEnv* env, jobject, jlong handle) {
    std::vector<int64_t> values(8, 0);
    if (auto* engine = from_handle(handle)) {
        values = engine->stats();
    }
    jlongArray result = env->NewLongArray(static_cast<jsize>(values.size()));
    if (result != nullptr) {
        env->SetLongArrayRegion(
            result,
            0,
            static_cast<jsize>(values.size()),
            reinterpret_cast<const jlong*>(values.data()));
    }
    return result;
}
