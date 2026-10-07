#include <jni.h>

#include <cerrno>
#include <chrono>
#include <cstring>
#include <linux/usbdevice_fs.h>
#include <memory>
#include <poll.h>
#include <sys/ioctl.h>
#include <unistd.h>
#include <vector>

#include "usb_audio_engine.h"
#include "usb_io.h"

namespace {

using inami::audio::EngineConfig;
using inami::audio::ResamplerQuality;
using inami::audio::SlotFormat;
using inami::audio::SourceEncoding;
using inami::audio::UsbAudioEngine;

constexpr int kProbePacketCount = 4;
constexpr auto kProbeTimeout = std::chrono::milliseconds(300);

// Probe result header layout shared with UsbAudioNativeBridge.
enum ProbeField : int {
    kProbeCode = 0,
    kProbeClaimed,
    kProbeAlternate,
    kProbeSubmitted,
    kProbeDetached,
    kProbeRangeCount,
    kProbeHeaderSize,
};

UsbAudioEngine* from_handle(jlong handle) {
    return reinterpret_cast<UsbAudioEngine*>(static_cast<intptr_t>(handle));
}

inami::usb::ClockRoute make_route(jint class_version, jint control_interface, jint clock_source_id,
                                  jint clock_selector_id, jint clock_selector_pin, jint endpoint_address) {
    inami::usb::ClockRoute route;
    route.class_version = class_version;
    route.control_interface = control_interface;
    route.clock_source_id = clock_source_id;
    route.clock_selector_id = clock_selector_id;
    route.clock_selector_pin = clock_selector_pin;
    route.endpoint_address = endpoint_address;
    return route;
}

// Sends a few silent isochronous packets and waits for completion; proves the endpoint really streams.
int submit_silence_probe(int fd, int endpoint_address, int maximum_packet_size, int interval,
                         int sample_rate, int bytes_per_frame) {
    const int capacity = inami::usb::effective_packet_size(maximum_packet_size);
    const int units = inami::usb::service_intervals_per_second(fd, interval);
    const size_t storage_size = sizeof(usbdevfs_urb) + kProbePacketCount * sizeof(usbdevfs_iso_packet_desc);
    auto storage = std::make_unique<uint8_t[]>(storage_size);
    std::memset(storage.get(), 0, storage_size);
    auto* urb = reinterpret_cast<usbdevfs_urb*>(storage.get());
    std::vector<uint8_t> silence(static_cast<size_t>(kProbePacketCount) * static_cast<size_t>(capacity));
    urb->type = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint = static_cast<unsigned char>(endpoint_address);
    urb->flags = USBDEVFS_URB_ISO_ASAP;
    urb->buffer = silence.data();
    urb->number_of_packets = kProbePacketCount;
    int accumulator = 0;
    int total = 0;
    for (int packet = 0; packet < kProbePacketCount; ++packet) {
        accumulator += sample_rate;
        const int bytes = (accumulator / units) * bytes_per_frame;
        accumulator %= units;
        if (bytes <= 0 || bytes > capacity) return -EMSGSIZE;
        urb->iso_frame_desc[packet].length = static_cast<unsigned int>(bytes);
        total += bytes;
    }
    urb->buffer_length = total;
    if (ioctl(fd, USBDEVFS_SUBMITURB, urb) < 0) return inami::usb::negative_errno();

    const auto deadline = std::chrono::steady_clock::now() + kProbeTimeout;
    while (std::chrono::steady_clock::now() < deadline) {
        pollfd descriptor{fd, POLLOUT, 0};
        poll(&descriptor, 1, 10);
        void* completed = nullptr;
        if (ioctl(fd, USBDEVFS_REAPURBNDELAY, &completed) == 0 && completed == urb) {
            if (urb->status != 0) return urb->status;
            for (int packet = 0; packet < kProbePacketCount; ++packet) {
                if (urb->iso_frame_desc[packet].status != 0) return urb->iso_frame_desc[packet].status;
            }
            return 0;
        }
        if (errno != EAGAIN && errno != EINTR) return inami::usb::negative_errno();
    }
    ioctl(fd, USBDEVFS_DISCARDURB, urb);
    for (int attempt = 0; attempt < 50; ++attempt) {
        void* completed = nullptr;
        if (ioctl(fd, USBDEVFS_REAPURBNDELAY, &completed) == 0 && completed == urb) break;
        pollfd descriptor{fd, POLLOUT, 0};
        poll(&descriptor, 1, 2);
    }
    return -ETIMEDOUT;
}

}  // namespace

extern "C" JNIEXPORT jintArray JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeProbe(
    JNIEnv* env, jobject,
    jint file_descriptor, jint interface_number, jint alternate_setting, jint endpoint_address,
    jint maximum_packet_size, jint interval, jint control_interface, jint class_version,
    jintArray clock_source_ids, jint clock_source_id, jint clock_selector_id, jint clock_selector_pin,
    jint sample_rate, jint bytes_per_frame) {
    std::vector<jint> header(kProbeHeaderSize, 0);
    std::vector<jint> ranges;
    const int fd = inami::usb::duplicate_fd(file_descriptor);
    if (fd < 0) {
        header[kProbeCode] = inami::usb::negative_errno();
    } else {
        const bool uac2 = class_version >= 0x0200;
        bool control_detached = false;
        bool control_claimed = false;
        if (uac2 && control_interface != interface_number) {
            control_claimed = inami::usb::claim_interface(fd, control_interface, control_detached) == 0;
        }
        bool streaming_detached = false;
        int code = inami::usb::claim_interface(fd, interface_number, streaming_detached);
        const bool claimed = code == 0;
        bool alternate = false;
        bool submitted = false;
        if (claimed) {
            if (uac2 && clock_source_ids != nullptr) {
                const jsize count = env->GetArrayLength(clock_source_ids);
                std::vector<jint> ids(static_cast<size_t>(count));
                env->GetIntArrayRegion(clock_source_ids, 0, count, ids.data());
                std::vector<inami::usb::ClockRange> found;
                for (jint id : ids) {
                    if (inami::usb::uac2_get_rate_ranges(fd, control_interface, id, found) != 0) continue;
                    for (const auto& range : found) {
                        ranges.push_back(id);
                        ranges.push_back(static_cast<jint>(range.minimum));
                        ranges.push_back(static_cast<jint>(range.maximum));
                        ranges.push_back(static_cast<jint>(range.resolution));
                    }
                }
            }
            if (uac2) {
                inami::usb::set_alternate_setting(fd, interface_number, 0);
                code = inami::usb::configure_clock(
                    fd, make_route(class_version, control_interface, clock_source_id, clock_selector_id,
                                   clock_selector_pin, endpoint_address),
                    sample_rate);
            }
            if (code == 0) {
                code = inami::usb::set_alternate_setting(fd, interface_number, alternate_setting);
                alternate = code == 0;
            }
            if (code == 0 && !uac2) {
                code = inami::usb::configure_clock(
                    fd, make_route(class_version, control_interface, 0, 0, 0, endpoint_address), sample_rate);
            }
            if (code == 0) {
                code = submit_silence_probe(fd, endpoint_address, maximum_packet_size, interval,
                                            sample_rate, bytes_per_frame);
                submitted = code == 0;
            }
            if (alternate) inami::usb::set_alternate_setting(fd, interface_number, 0);
            inami::usb::release_interface(fd, interface_number, streaming_detached);
        }
        if (control_claimed) inami::usb::release_interface(fd, control_interface, control_detached);
        close(fd);
        header[kProbeCode] = code;
        header[kProbeClaimed] = claimed ? 1 : 0;
        header[kProbeAlternate] = alternate ? 1 : 0;
        header[kProbeSubmitted] = submitted ? 1 : 0;
        header[kProbeDetached] = (streaming_detached || control_detached) ? 1 : 0;
        header[kProbeRangeCount] = static_cast<jint>(ranges.size() / 4);
    }
    header.insert(header.end(), ranges.begin(), ranges.end());
    jintArray result = env->NewIntArray(static_cast<jsize>(header.size()));
    if (result != nullptr) {
        env->SetIntArrayRegion(result, 0, static_cast<jsize>(header.size()), header.data());
    }
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeReattachKernelDrivers(
    JNIEnv* env, jobject, jint file_descriptor, jintArray interfaces) {
    const int fd = inami::usb::duplicate_fd(file_descriptor);
    if (fd < 0 || interfaces == nullptr) {
        if (fd >= 0) close(fd);
        return;
    }
    const jsize count = env->GetArrayLength(interfaces);
    std::vector<jint> numbers(static_cast<size_t>(count));
    env->GetIntArrayRegion(interfaces, 0, count, numbers.data());
    for (jint number : numbers) {
        usbdevfs_ioctl command{};
        command.ifno = number;
        command.ioctl_code = USBDEVFS_CONNECT;
        command.data = nullptr;
        ioctl(fd, USBDEVFS_IOCTL, &command);
    }
    close(fd);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeOpen(
    JNIEnv*, jobject,
    jint file_descriptor, jint interface_number, jint alternate_setting, jint endpoint_address,
    jint maximum_packet_size, jint interval, jint control_interface, jint class_version,
    jint clock_source_id, jint clock_selector_id, jint clock_selector_pin,
    jint feedback_endpoint_address, jint feedback_maximum_packet_size,
    jint source_rate, jint output_rate, jint channel_count, jint source_encoding,
    jint slot_bytes, jint valid_bits, jint resampler_quality,
    jint ring_buffer_frames, jint packets_per_urb, jint urb_count, jboolean keep_alive, jboolean dop) {
    if (!inami::audio::is_valid_source_encoding(source_encoding)) return -EINVAL;
    EngineConfig config;
    config.fd = file_descriptor;
    config.interface_number = interface_number;
    config.alternate_setting = alternate_setting;
    config.endpoint_address = endpoint_address;
    config.maximum_packet_size = maximum_packet_size;
    config.interval = interval;
    config.feedback_endpoint_address = feedback_endpoint_address;
    config.feedback_maximum_packet_size = feedback_maximum_packet_size;
    config.clock = make_route(class_version, control_interface, clock_source_id, clock_selector_id,
                              clock_selector_pin, endpoint_address);
    config.source_rate = source_rate;
    config.output_rate = output_rate;
    config.channels = channel_count;
    config.source_encoding = static_cast<SourceEncoding>(source_encoding);
    config.slot = SlotFormat{slot_bytes, valid_bits};
    config.quality = resampler_quality == 0 ? ResamplerQuality::kHigh : ResamplerQuality::kVeryHigh;
    config.ring_buffer_frames = ring_buffer_frames;
    config.packets_per_urb = packets_per_urb;
    config.urb_count = urb_count;
    config.keep_alive_while_paused = keep_alive == JNI_TRUE;
    config.dop = dop == JNI_TRUE;
    auto engine = std::make_unique<UsbAudioEngine>(config);
    const int result = engine->initialize();
    if (result != 0) return static_cast<jlong>(result);
    return static_cast<jlong>(reinterpret_cast<intptr_t>(engine.release()));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeWrite(
    JNIEnv* env, jobject, jlong handle, jobject buffer, jint offset, jint length) {
    UsbAudioEngine* engine = from_handle(handle);
    auto* base = static_cast<uint8_t*>(env->GetDirectBufferAddress(buffer));
    const jlong capacity = env->GetDirectBufferCapacity(buffer);
    if (engine == nullptr || base == nullptr || offset < 0 || length < 0 ||
        static_cast<jlong>(offset) + length > capacity) {
        return -EINVAL;
    }
    return static_cast<jint>(engine->write(base + offset, static_cast<size_t>(length)));
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativePlay(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) engine->play();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativePause(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) engine->pause();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeFlush(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) engine->flush();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeDrain(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) engine->drain();
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeSetVolume(
    JNIEnv*, jobject, jlong handle, jfloat volume) {
    if (auto* engine = from_handle(handle)) engine->set_volume(volume);
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeRelease(JNIEnv*, jobject, jlong handle) {
    delete from_handle(handle);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativePositionFrames(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) return engine->position_frames();
    return 0;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeIsStalled(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) return engine->stalled() ? JNI_TRUE : JNI_FALSE;
    return JNI_FALSE;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeIsDrained(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) return engine->drained() ? JNI_TRUE : JNI_FALSE;
    return JNI_TRUE;
}

extern "C" JNIEXPORT jlongArray JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeStats(JNIEnv* env, jobject, jlong handle) {
    std::vector<int64_t> values(inami::audio::kStatCount, 0);
    if (auto* engine = from_handle(handle)) values = engine->stats();
    jlongArray result = env->NewLongArray(static_cast<jsize>(values.size()));
    if (result != nullptr) {
        env->SetLongArrayRegion(result, 0, static_cast<jsize>(values.size()),
                                reinterpret_cast<const jlong*>(values.data()));
    }
    return result;
}
