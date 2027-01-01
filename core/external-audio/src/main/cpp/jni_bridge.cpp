#include <jni.h>

#include <algorithm>
#include <cerrno>
#include <chrono>
#include <cstring>
#include <string>
#include <linux/usbdevice_fs.h>
#include <memory>
#include <poll.h>
#include <sys/ioctl.h>
#include <unistd.h>
#include <vector>

#include "usb_audio_engine.h"
#include "usb_io.h"
#include "usb_packet_math.h"
#include "usb_quirks.h"

namespace {

using inami::audio::EngineConfig;
using inami::audio::ResamplerQuality;
using inami::audio::SlotFormat;
using inami::audio::SourceEncoding;
using inami::audio::UsbAudioEngine;

constexpr int kProbePacketCount = 4;
constexpr auto kProbeTimeout = std::chrono::milliseconds(300);

enum ConfigField : int {
    kInterface = 0,
    kAlternate,
    kEndpoint,
    kMaxPacket,
    kInterval,
    kControlInterface,
    kClassVersion,
    kClockSource,
    kClockSelector,
    kClockSelectorPin,
    kClockSelectorPins,
    kClockFlags,
    kQuirks,
    kFeedbackEndpoint,
    kFeedbackMaxPacket,
    kImplicitInterface,
    kImplicitAlternate,
    kImplicitEndpoint,
    kImplicitMaxPacket,
    kImplicitInterval,
    kImplicitFrameBytes,
    kSourceRate,
    kOutputRate,
    kChannels,
    kSourceEncoding,
    kSlotBytes,
    kValidBits,
    kResamplerQuality,
    kRingFrames,
    kPacketsPerUrb,
    kUrbCount,
    kKeepAlive,
    kDop,
    kSourceChannels,
    kConfigSize,
};

enum ProbeField : int {
    kProbeCode = 0,
    kProbeClaimed,
    kProbeAlternate,
    kProbeSubmitted,
    kProbeDetached,
    kProbeHighSpeed,
    kProbeReadbackRate,
    kProbeRangeCount,
    kProbeHeaderSize,
};

UsbAudioEngine* from_handle(jlong handle) {
    return reinterpret_cast<UsbAudioEngine*>(static_cast<intptr_t>(handle));
}

std::vector<jint> read_config(JNIEnv* env, jintArray values) {
    std::vector<jint> config(kConfigSize, 0);
    if (values == nullptr) return config;
    const jsize count = std::min<jsize>(env->GetArrayLength(values), kConfigSize);
    env->GetIntArrayRegion(values, 0, count, config.data());
    return config;
}

inami::usb::ClockRoute make_route(const std::vector<jint>& config) {
    inami::usb::ClockRoute route;
    route.class_version = config[kClassVersion];
    route.control_interface = config[kControlInterface];
    route.clock_source_id = config[kClockSource];
    route.clock_selector_id = config[kClockSelector];
    route.clock_selector_pin = config[kClockSelectorPin];
    route.clock_selector_pins = config[kClockSelectorPins];
    const bool on_capture = (config[kQuirks] & inami::usb::quirk::kRateOnCaptureEndpoint) && config[kImplicitEndpoint] > 0;
    route.endpoint_address = config[on_capture ? kImplicitEndpoint : kEndpoint];
    route.flags = config[kClockFlags];
    route.quirks = config[kQuirks];
    return route;
}

int submit_silence_probe(int fd, const std::vector<jint>& config, int sample_rate, bool high_speed) {
    const int frame_bytes = config[kChannels] * config[kSlotBytes];
    const bool prefix = config[kQuirks] & inami::usb::quirk::kTxLengthPrefix;
    if (!inami::usb::rate_fits(sample_rate, config[kMaxPacket], config[kInterval], frame_bytes, high_speed, prefix)) {
        return -EMSGSIZE;
    }
    const int capacity = inami::usb::payload_bytes(config[kMaxPacket]);
    const int units = inami::usb::intervals_per_second(high_speed, config[kInterval]);
    const size_t storage_size = sizeof(usbdevfs_urb) + kProbePacketCount * sizeof(usbdevfs_iso_packet_desc);
    auto storage = std::make_unique<uint8_t[]>(storage_size);
    std::memset(storage.get(), 0, storage_size);
    auto* urb = reinterpret_cast<usbdevfs_urb*>(storage.get());
    std::vector<uint8_t> silence(static_cast<size_t>(kProbePacketCount) * static_cast<size_t>(capacity));
    urb->type = USBDEVFS_URB_TYPE_ISO;
    urb->endpoint = static_cast<unsigned char>(config[kEndpoint]);
    urb->flags = USBDEVFS_URB_ISO_ASAP;
    urb->buffer = silence.data();
    urb->number_of_packets = kProbePacketCount;
    inami::usb::PacketPacer pacer;
    pacer.configure(sample_rate, units,
                    inami::usb::maximum_frames(config[kMaxPacket], frame_bytes, prefix));
    int total = 0;
    for (int packet = 0; packet < kProbePacketCount; ++packet) {
        const int frame_count = pacer.next(0);
        const int bytes = frame_count * frame_bytes + (prefix ? inami::usb::kLengthPrefixBytes : 0);
        if (prefix) {
            uint8_t* start = silence.data() + total;
            const auto length = static_cast<uint32_t>(frame_count * frame_bytes);
            start[0] = static_cast<uint8_t>(length);
            start[1] = static_cast<uint8_t>(length >> 8);
            start[2] = static_cast<uint8_t>(length >> 16);
            start[3] = static_cast<uint8_t>(length >> 24);
        }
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
            // The first packets after selecting an alternate setting may miss their slot on the bus.
            int failure = 0;
            for (int packet = 0; packet < kProbePacketCount; ++packet) {
                if (urb->iso_frame_desc[packet].status == 0) return 0;
                failure = urb->iso_frame_desc[packet].status;
            }
            return failure;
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

}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeProbe(
    JNIEnv* env, jobject, jint file_descriptor, jintArray config_values, jintArray clock_source_ids, jint sample_rate) {
    std::vector<jint> header(kProbeHeaderSize, 0);
    std::vector<jint> ranges;
    const std::vector<jint> config = read_config(env, config_values);
    const int interface_number = config[kInterface];
    const int control_interface = config[kControlInterface];
    const int quirks = config[kQuirks];
    const int fd = inami::usb::duplicate_fd(file_descriptor);
    if (fd < 0) {
        header[kProbeCode] = inami::usb::negative_errno();
    } else {
        inami::usb::ControlDelayScope delays(quirks);
        const bool high_speed = inami::usb::is_high_speed(fd);
        const bool uac2 = config[kClassVersion] >= 0x0200;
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
        inami::usb::ClockOutcome outcome;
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
            const inami::usb::ClockRoute route = make_route(config);
            const bool interface_first = !uac2 || (quirks & inami::usb::quirk::kInterfaceFirst);
            if (!interface_first) {
                if (!(quirks & inami::usb::quirk::kKeepInterfaceOnRateChange)) {
                    inami::usb::set_alternate_setting(fd, interface_number, 0);
                }
                code = inami::usb::configure_clock(fd, route, sample_rate, &outcome);
            }
            if (code == 0) {
                code = inami::usb::set_alternate_setting(fd, interface_number, config[kAlternate], quirks);
                alternate = code == 0;
            }
            if (code == 0 && interface_first) {
                code = inami::usb::configure_clock(fd, route, sample_rate, &outcome);
            }
            if (code == 0) {
                code = submit_silence_probe(fd, config, sample_rate, high_speed);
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
        header[kProbeHighSpeed] = high_speed ? 1 : 0;
        header[kProbeReadbackRate] = outcome.readback_rate;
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

extern "C" JNIEXPORT jintArray JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeClaimInterfaces(
    JNIEnv* env, jobject, jint file_descriptor, jintArray interfaces) {
    if (interfaces == nullptr) return env->NewIntArray(0);
    const jsize count = env->GetArrayLength(interfaces);
    std::vector<jint> numbers(static_cast<size_t>(count));
    env->GetIntArrayRegion(interfaces, 0, count, numbers.data());
    std::vector<jint> codes(static_cast<size_t>(count), 0);
    const int fd = inami::usb::duplicate_fd(file_descriptor);
    if (fd < 0) {
        std::fill(codes.begin(), codes.end(), inami::usb::negative_errno());
    } else {
        std::vector<int> claimed;
        for (jsize index = 0; index < count; ++index) {
            bool detached = false;
            const int code = inami::usb::claim_interface(fd, numbers[index], detached);
            codes[index] = code;
            if (code == 0) {
                claimed.push_back(numbers[index]);
            } else {
                for (int interface_number : claimed) {
                    inami::usb::release_interface(fd, interface_number, false);
                }
                claimed.clear();
            }
        }
        close(fd);
    }
    jintArray result = env->NewIntArray(count);
    if (result != nullptr) env->SetIntArrayRegion(result, 0, count, codes.data());
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeReleaseInterfaces(
    JNIEnv* env, jobject, jint file_descriptor, jintArray interfaces, jboolean reattach) {
    if (interfaces == nullptr) return;
    const jsize count = env->GetArrayLength(interfaces);
    std::vector<jint> numbers(static_cast<size_t>(count));
    env->GetIntArrayRegion(interfaces, 0, count, numbers.data());
    for (jint number : numbers) {
        inami::usb::release_interface(file_descriptor, number, reattach == JNI_TRUE);
    }
}

extern "C" JNIEXPORT jobjectArray JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeInterfaceOwners(
    JNIEnv* env, jobject, jint file_descriptor, jintArray interfaces) {
    if (interfaces == nullptr) return env->NewObjectArray(0, env->FindClass("java/lang/String"), nullptr);
    const jsize count = env->GetArrayLength(interfaces);
    std::vector<jint> numbers(static_cast<size_t>(count));
    env->GetIntArrayRegion(interfaces, 0, count, numbers.data());
    jclass string_class = env->FindClass("java/lang/String");
    jobjectArray result = env->NewObjectArray(count, string_class, nullptr);
    const int fd = inami::usb::duplicate_fd(file_descriptor);
    for (jsize index = 0; index < count; ++index) {
        std::string owner = fd < 0 ? std::string() : inami::usb::interface_owner(fd, numbers[index]);
        env->SetObjectArrayElement(result, index, env->NewStringUTF(owner.c_str()));
    }
    if (fd >= 0) close(fd);
    return result;
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeOpen(
    JNIEnv* env, jobject, jint file_descriptor, jintArray config_values, jintArray status,
    jintArray claimed_interfaces) {
    // Handles are tagged heap pointers on arm64 and may be negative, so errors go through status with a 0 handle.
    auto fail = [env, status](jint code) -> jlong {
        if (status != nullptr && env->GetArrayLength(status) > 0) env->SetIntArrayRegion(status, 0, 1, &code);
        return 0;
    };
    const std::vector<jint> values = read_config(env, config_values);
    if (!inami::audio::is_valid_source_encoding(values[kSourceEncoding])) return fail(-EINVAL);
    EngineConfig config;
    config.fd = file_descriptor;
    config.interface_number = values[kInterface];
    config.alternate_setting = values[kAlternate];
    config.endpoint_address = values[kEndpoint];
    config.maximum_packet_size = values[kMaxPacket];
    config.interval = values[kInterval];
    config.feedback_endpoint_address = values[kFeedbackEndpoint];
    config.feedback_maximum_packet_size = values[kFeedbackMaxPacket];
    config.implicit_interface = values[kImplicitEndpoint] > 0 ? values[kImplicitInterface] : -1;
    config.implicit_alternate_setting = values[kImplicitAlternate];
    config.implicit_endpoint_address = values[kImplicitEndpoint];
    config.implicit_maximum_packet_size = values[kImplicitMaxPacket];
    config.implicit_interval = values[kImplicitInterval];
    config.implicit_frame_bytes = values[kImplicitFrameBytes];
    config.clock = make_route(values);
    config.source_rate = values[kSourceRate];
    config.output_rate = values[kOutputRate];
    config.channels = values[kChannels];
    config.source_channels = values[kSourceChannels] > 0 ? values[kSourceChannels] : values[kChannels];
    config.source_encoding = static_cast<SourceEncoding>(values[kSourceEncoding]);
    config.slot = SlotFormat{values[kSlotBytes], values[kValidBits]};
    config.quality = values[kResamplerQuality] == 0 ? ResamplerQuality::kHigh : ResamplerQuality::kVeryHigh;
    config.ring_buffer_frames = values[kRingFrames];
    config.packets_per_urb = values[kPacketsPerUrb];
    config.urb_count = values[kUrbCount];
    config.keep_alive_while_paused = values[kKeepAlive] != 0;
    config.dop = values[kDop] != 0;
    if (claimed_interfaces != nullptr) {
        const jsize count = env->GetArrayLength(claimed_interfaces);
        std::vector<jint> claimed(static_cast<size_t>(count));
        env->GetIntArrayRegion(claimed_interfaces, 0, count, claimed.data());
        config.pre_claimed_interfaces.assign(claimed.begin(), claimed.end());
    }
    auto engine = std::make_unique<UsbAudioEngine>(config);
    const int result = engine->initialize();
    if (result != 0) return fail(result);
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

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeClockReadback(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) return engine->clock_readback_rate();
    return 0;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeRepairClock(JNIEnv*, jobject, jlong handle) {
    if (auto* engine = from_handle(handle)) return engine->repair_clock();
    return -EBADF;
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
