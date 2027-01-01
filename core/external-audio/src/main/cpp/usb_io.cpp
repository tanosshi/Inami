#include "usb_io.h"

#include "usb_quirks.h"

#include <algorithm>
#include <cerrno>
#include <chrono>
#include <cstdlib>
#include <cstring>
#include <fcntl.h>
#include <linux/usbdevice_fs.h>
#include <sys/ioctl.h>
#include <thread>
#include <unistd.h>

namespace inami::usb {
namespace {

constexpr uint8_t kRequestSetCur = 0x01;
constexpr uint8_t kRequestGetCur = 0x81;
constexpr uint8_t kUac2RequestCur = 0x01;
constexpr uint8_t kUac2RequestRange = 0x02;
constexpr uint16_t kSamplingFrequencyControl = 0x0100;
constexpr uint16_t kClockValidControl = 0x0200;
constexpr uint16_t kClockSelectorControl = 0x0100;
constexpr unsigned kControlTimeoutMs = 1000;
constexpr auto kClockSettleTimeout = std::chrono::milliseconds(600);
// Older MOTU interfaces need more than two seconds after a rate change (clock.c uac_clock_source_is_valid_quirk).
constexpr auto kSlowClockSettleTimeout = std::chrono::milliseconds(5000);
constexpr auto kClockPollInterval = std::chrono::milliseconds(20);
constexpr auto kInterfaceDelay = std::chrono::milliseconds(50);
constexpr uint8_t kRolandRateRequest = 3;
constexpr auto kRolandRatePoll = std::chrono::milliseconds(25);
constexpr auto kRolandRateTimeout = std::chrono::milliseconds(1000);

thread_local int control_delay_us = 0;

int control(int fd, uint8_t request_type, uint8_t request, uint16_t value, uint16_t index,
            void* data, uint16_t length) {
    usbdevfs_ctrltransfer transfer{};
    transfer.bRequestType = request_type;
    transfer.bRequest = request;
    transfer.wValue = value;
    transfer.wIndex = index;
    transfer.wLength = length;
    transfer.timeout = kControlTimeoutMs;
    transfer.data = data;
    const int result = ioctl(fd, USBDEVFS_CONTROL, &transfer);
    const int outcome = result < 0 ? negative_errno() : result;
    if (control_delay_us > 0) std::this_thread::sleep_for(std::chrono::microseconds(control_delay_us));
    return outcome;
}

uint16_t entity_index(int entity_id, int control_interface) {
    return static_cast<uint16_t>(((entity_id & 0xff) << 8) | (control_interface & 0xff));
}

uint32_t read_le32(const uint8_t* p) {
    return static_cast<uint32_t>(p[0]) | (static_cast<uint32_t>(p[1]) << 8) |
        (static_cast<uint32_t>(p[2]) << 16) | (static_cast<uint32_t>(p[3]) << 24);
}

bool bound_to_kernel_driver(int fd, int interface_number) {
    usbdevfs_getdriver query{};
    query.interface = static_cast<unsigned int>(interface_number);
    if (ioctl(fd, USBDEVFS_GETDRIVER, &query) != 0) return false;
    return std::strcmp(query.driver, "usbfs") != 0;
}

}

std::string interface_owner(int fd, int interface_number) {
    usbdevfs_getdriver query{};
    query.interface = static_cast<unsigned int>(interface_number);
    if (ioctl(fd, USBDEVFS_GETDRIVER, &query) != 0) return {};
    return std::string(query.driver);
}

int negative_errno() {
    return errno == 0 ? -EIO : -errno;
}

int duplicate_fd(int fd) {
    return fcntl(fd, F_DUPFD_CLOEXEC, 0);
}

ControlDelayScope::ControlDelayScope(int quirks) : previous_us_(control_delay_us) {
    if (quirks & quirk::kControlDelay20Ms) {
        control_delay_us = 20000;
    } else if (quirks & quirk::kControlDelay5Ms) {
        control_delay_us = 5000;
    } else if (quirks & quirk::kControlDelay1Ms) {
        control_delay_us = 1000;
    }
}

ControlDelayScope::~ControlDelayScope() {
    control_delay_us = previous_us_;
}

bool is_high_speed(int fd) {
#if defined(USBDEVFS_GET_SPEED)
    return ioctl(fd, USBDEVFS_GET_SPEED) >= 3;
#else
    (void)fd;
    return true;
#endif
}

int claim_interface(int fd, int interface_number, bool& detached) {
    detached = false;
    unsigned int value = static_cast<unsigned int>(interface_number);
    if (ioctl(fd, USBDEVFS_CLAIMINTERFACE, &value) == 0) return 0;
    if (errno != EBUSY) return negative_errno();

    const bool had_driver = bound_to_kernel_driver(fd, interface_number);
#if defined(USBDEVFS_DISCONNECT_CLAIM)
    usbdevfs_disconnect_claim claim{};
    claim.interface = value;
    claim.flags = 0;
    if (ioctl(fd, USBDEVFS_DISCONNECT_CLAIM, &claim) == 0) {
        detached = had_driver;
        return 0;
    }
#endif
    usbdevfs_ioctl command{};
    command.ifno = interface_number;
    command.ioctl_code = USBDEVFS_DISCONNECT;
    command.data = nullptr;
    if (ioctl(fd, USBDEVFS_IOCTL, &command) < 0 && errno != ENODATA) return negative_errno();
    detached = had_driver;
    if (ioctl(fd, USBDEVFS_CLAIMINTERFACE, &value) < 0) return negative_errno();
    return 0;
}

void release_interface(int fd, int interface_number, bool reattach) {
    if (fd < 0) return;
    unsigned int value = static_cast<unsigned int>(interface_number);
    ioctl(fd, USBDEVFS_RELEASEINTERFACE, &value);
    if (!reattach) return;
    usbdevfs_ioctl command{};
    command.ifno = interface_number;
    command.ioctl_code = USBDEVFS_CONNECT;
    command.data = nullptr;
    ioctl(fd, USBDEVFS_IOCTL, &command);
}

int set_alternate_setting(int fd, int interface_number, int alternate_setting, int quirks) {
    usbdevfs_setinterface setting{};
    setting.interface = static_cast<unsigned int>(interface_number);
    setting.altsetting = static_cast<unsigned int>(alternate_setting);
    const int result = ioctl(fd, USBDEVFS_SETINTERFACE, &setting) < 0 ? negative_errno() : 0;
    if (result == 0 && alternate_setting > 0 && (quirks & quirk::kInterfaceDelay)) {
        std::this_thread::sleep_for(kInterfaceDelay);
    }
    return result;
}

int uac1_set_sample_rate(int fd, int endpoint_address, int sample_rate) {
    uint8_t data[3] = {
        static_cast<uint8_t>(sample_rate),
        static_cast<uint8_t>(sample_rate >> 8),
        static_cast<uint8_t>(sample_rate >> 16),
    };
    const int result = control(fd, 0x22, kRequestSetCur, kSamplingFrequencyControl,
                               static_cast<uint16_t>(endpoint_address), data, sizeof(data));
    if (result < 0) return result;
    return result == static_cast<int>(sizeof(data)) ? 0 : -EIO;
}

int uac1_get_sample_rate(int fd, int endpoint_address) {
    uint8_t data[3] = {};
    const int result = control(fd, 0xA2, kRequestGetCur, kSamplingFrequencyControl,
                               static_cast<uint16_t>(endpoint_address), data, sizeof(data));
    if (result < 0) return result;
    if (result < 3) return -EIO;
    return data[0] | (data[1] << 8) | (data[2] << 16);
}

int uac2_get_rate_ranges(int fd, int control_interface, int clock_id, std::vector<ClockRange>& out) {
    out.clear();
    uint8_t header[2] = {};
    int result = control(fd, 0xA1, kUac2RequestRange, kSamplingFrequencyControl,
                         entity_index(clock_id, control_interface), header, sizeof(header));
    if (result < 0) return result;
    if (result < 2) return -EIO;
    const int count = header[0] | (header[1] << 8);
    if (count <= 0 || count > 64) return -EINVAL;
    std::vector<uint8_t> data(2 + static_cast<size_t>(count) * 12);
    result = control(fd, 0xA1, kUac2RequestRange, kSamplingFrequencyControl,
                     entity_index(clock_id, control_interface), data.data(),
                     static_cast<uint16_t>(data.size()));
    if (result < 0) return result;
    const int available = std::min(count, (result - 2) / 12);
    for (int index = 0; index < available; ++index) {
        const uint8_t* p = data.data() + 2 + index * 12;
        out.push_back({read_le32(p), read_le32(p + 4), read_le32(p + 8)});
    }
    return out.empty() ? -EIO : 0;
}

int uac2_set_sample_rate(int fd, int control_interface, int clock_id, int sample_rate) {
    uint8_t data[4] = {
        static_cast<uint8_t>(sample_rate),
        static_cast<uint8_t>(sample_rate >> 8),
        static_cast<uint8_t>(sample_rate >> 16),
        static_cast<uint8_t>(sample_rate >> 24),
    };
    const int result = control(fd, 0x21, kUac2RequestCur, kSamplingFrequencyControl,
                               entity_index(clock_id, control_interface), data, sizeof(data));
    if (result < 0) return result;
    return result == static_cast<int>(sizeof(data)) ? 0 : -EIO;
}

int uac2_get_sample_rate(int fd, int control_interface, int clock_id) {
    uint8_t data[4] = {};
    const int result = control(fd, 0xA1, kUac2RequestCur, kSamplingFrequencyControl,
                               entity_index(clock_id, control_interface), data, sizeof(data));
    if (result < 0) return result;
    if (result < 4) return -EIO;
    return static_cast<int>(read_le32(data));
}

int uac2_clock_valid(int fd, int control_interface, int clock_id) {
    uint8_t valid = 0;
    const int result = control(fd, 0xA1, kUac2RequestCur, kClockValidControl,
                               entity_index(clock_id, control_interface), &valid, 1);
    if (result < 0) return result;
    return result < 1 ? -EIO : (valid != 0 ? 1 : 0);
}

int uac2_set_clock_selector(int fd, int control_interface, int selector_id, int pin) {
    uint8_t value = static_cast<uint8_t>(pin);
    const int result = control(fd, 0x21, kUac2RequestCur, kClockSelectorControl,
                               entity_index(selector_id, control_interface), &value, 1);
    if (result < 0) return result;
    return result == 1 ? 0 : -EIO;
}

int uac2_get_clock_selector(int fd, int control_interface, int selector_id) {
    uint8_t value = 0;
    const int result = control(fd, 0xA1, kUac2RequestCur, kClockSelectorControl,
                               entity_index(selector_id, control_interface), &value, 1);
    if (result < 0) return result;
    return result < 1 ? -EIO : value;
}

namespace {

// that disagrees (or fails) is logged by Linux and ignored.
int configure_uac1(int fd, const ClockRoute& route, int sample_rate, ClockOutcome& outcome) {
    if (route.endpoint_address <= 0) return 0;
    if ((route.flags & clock_flag::kDescribed) && !(route.flags & clock_flag::kUac1RateControl)) return 0;
    if ((route.quirks & quirk::kFixedRate) && (route.flags & clock_flag::kSingleRate)) return 0;
    const int result = uac1_set_sample_rate(fd, route.endpoint_address, sample_rate);
    if (result != 0) return result;
    if (route.quirks & quirk::kSkipRateReadback) return 0;
    const int readback = uac1_get_sample_rate(fd, route.endpoint_address);
    if (readback > 0) {
        outcome.readback_rate = readback;
        outcome.readback_mismatch = readback != sample_rate;
    }
    return 0;
}

int roland_rate(int fd) {
    uint8_t data[4] = {};
    const int result = control(fd, 0xC0, kRolandRateRequest, 0x0001, 0, data, sizeof(data));
    return result == static_cast<int>(sizeof(data)) ? data[0] | (data[1] << 8) | (data[2] << 16) : -EIO;
}

// quirks.c roland_capture_set_rate: OCTA-CAPTURE and QUAD-CAPTURE take the rate in a request of their own.
int configure_roland(int fd, int sample_rate, ClockOutcome& outcome) {
    int rate = roland_rate(fd);
    if (rate != sample_rate) {
        uint8_t data[4] = {
            0x40,
            static_cast<uint8_t>(sample_rate),
            static_cast<uint8_t>(sample_rate >> 8),
            static_cast<uint8_t>(sample_rate >> 16),
        };
        const int result = control(fd, 0x40, kRolandRateRequest, 0x0008, 0, data, sizeof(data));
        if (result < 0) return result;
        const auto deadline = std::chrono::steady_clock::now() + kRolandRateTimeout;
        while ((rate = roland_rate(fd)) != sample_rate && std::chrono::steady_clock::now() < deadline) {
            std::this_thread::sleep_for(kRolandRatePoll);
        }
    }
    if (rate > 0) {
        outcome.readback_rate = rate;
        outcome.readback_mismatch = rate != sample_rate;
    }
    return 0;
}

int select_clock_pin(int fd, const ClockRoute& route, ClockOutcome& outcome) {
    if (route.clock_selector_id <= 0 || route.clock_selector_pin <= 0) return 0;
    const bool described = route.flags & clock_flag::kDescribed;
    const bool writable = !described || (route.flags & clock_flag::kSelectorWritable);
    const bool readable = !described || (route.flags & clock_flag::kSelectorReadable);
    if ((route.quirks & quirk::kSkipClockSelector) || !writable) {
        outcome.selector_left_alone = true;
        return 0;
    }
    if (readable && route.clock_selector_pins != 1) {
        const int current = uac2_get_clock_selector(fd, route.control_interface, route.clock_selector_id);
        if (current == route.clock_selector_pin) return 0;
    }
    int result = uac2_set_clock_selector(fd, route.control_interface, route.clock_selector_id, route.clock_selector_pin);
    if (result == 0 && readable) {
        const int current = uac2_get_clock_selector(fd, route.control_interface, route.clock_selector_id);
        if (current >= 0 && current != route.clock_selector_pin) result = -EINVAL;
    }
    // A single-pin selector that errors is a firmware bug Linux steps over.
    if (result != 0 && route.clock_selector_pins == 1) return 0;
    return result;
}

bool clock_source_valid(int fd, const ClockRoute& route) {
    const bool described = route.flags & clock_flag::kDescribed;
    if (described && !(route.flags & clock_flag::kSourceValidityReadable)) return true;
    const auto deadline = std::chrono::steady_clock::now() +
        ((route.quirks & quirk::kSlowClock) ? kSlowClockSettleTimeout : kClockSettleTimeout);
    while (true) {
        const int valid = uac2_clock_valid(fd, route.control_interface, route.clock_source_id);
        if (valid == 1) return true;
        // An undescribed source may simply lack the control.
        if (valid < 0) return !described;
        if (std::chrono::steady_clock::now() >= deadline) break;
        std::this_thread::sleep_for(kClockPollInterval);
    }
    return (route.flags & clock_flag::kSourceInternalFixed) && (route.flags & clock_flag::kSingleRate);
}

// clock.c swap_base_rate: this firmware runs the partner rate of the other family.
int swapped_rate(int rate) {
    switch (rate) {
        case 44100: return 48000;
        case 48000: return 44100;
        case 88200: return 96000;
        case 96000: return 88200;
        case 176400: return 192000;
        case 192000: return 176400;
        default: return rate;
    }
}

int configure_uac2(int fd, const ClockRoute& route, int sample_rate, ClockOutcome& outcome) {
    int result = select_clock_pin(fd, route, outcome);
    if (result != 0) return result;
    if (route.clock_source_id <= 0) return 0;
    const bool described = route.flags & clock_flag::kDescribed;
    const bool ignore_source = route.quirks & quirk::kIgnoreClockSource;

    int previous = 0;
    if (!(route.quirks & quirk::kAlwaysSetRate)) {
        previous = std::max(0, uac2_get_sample_rate(fd, route.control_interface, route.clock_source_id));
    }
    if (previous != sample_rate && (!described || (route.flags & clock_flag::kSourceFrequencyWritable))) {
        result = uac2_set_sample_rate(fd, route.control_interface, route.clock_source_id,
                                      (route.quirks & quirk::kSwapRates) ? swapped_rate(sample_rate) : sample_rate);
        if (result != 0) return ignore_source ? 0 : result;
        const int readback = uac2_get_sample_rate(fd, route.control_interface, route.clock_source_id);
        if (readback > 0) {
            outcome.readback_rate = readback;
            outcome.readback_mismatch = readback != sample_rate;
        }
    } else if (previous > 0) {
        outcome.readback_rate = previous;
        outcome.readback_mismatch = previous != sample_rate;
    }
    if (!clock_source_valid(fd, route)) {
        if (ignore_source) {
            outcome.validity_ignored = true;
            return 0;
        }
        return -ENXIO;
    }
    return 0;
}

}

int configure_clock(int fd, const ClockRoute& route, int sample_rate, ClockOutcome* outcome) {
    ClockOutcome local;
    ClockOutcome& result = outcome != nullptr ? *outcome : local;
    result = ClockOutcome{};
    if (route.quirks & quirk::kRolandRate) return configure_roland(fd, sample_rate, result);
    if (route.class_version > 0 && route.class_version < 0x0200) return configure_uac1(fd, route, sample_rate, result);
    if (route.class_version < 0x0200) return 0;
    return configure_uac2(fd, route, sample_rate, result);
}

}
