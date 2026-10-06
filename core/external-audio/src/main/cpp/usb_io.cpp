#include "usb_io.h"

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
constexpr auto kClockPollInterval = std::chrono::milliseconds(20);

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
    return result < 0 ? negative_errno() : result;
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

}  // namespace

int negative_errno() {
    return errno == 0 ? -EIO : -errno;
}

int duplicate_fd(int fd) {
    return fcntl(fd, F_DUPFD_CLOEXEC, 0);
}

int effective_packet_size(int raw_maximum_packet_size) {
    const int payload = raw_maximum_packet_size & 0x7ff;
    const int transactions = 1 + ((raw_maximum_packet_size >> 11) & 0x3);
    return payload * transactions;
}

bool is_high_speed(int fd) {
#if defined(USBDEVFS_GET_SPEED)
    return ioctl(fd, USBDEVFS_GET_SPEED) >= 3;
#else
    (void)fd;
    return true;
#endif
}

int service_intervals_per_second(int fd, int interval) {
    if (is_high_speed(fd)) {
        const int exponent = std::clamp(interval - 1, 0, 7);
        return std::max(1, 8000 >> exponent);
    }
    return 1000;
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

int set_alternate_setting(int fd, int interface_number, int alternate_setting) {
    usbdevfs_setinterface setting{};
    setting.interface = static_cast<unsigned int>(interface_number);
    setting.altsetting = static_cast<unsigned int>(alternate_setting);
    return ioctl(fd, USBDEVFS_SETINTERFACE, &setting) < 0 ? negative_errno() : 0;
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

int configure_clock(int fd, const ClockRoute& route, int sample_rate) {
    if (route.class_version > 0 && route.class_version < 0x0200) {
        if (route.endpoint_address <= 0) return 0;
        const int result = uac1_set_sample_rate(fd, route.endpoint_address, sample_rate);
        if (result != 0) return result;
        const int readback = uac1_get_sample_rate(fd, route.endpoint_address);
        // Many UAC1 parts do not implement GET_CUR; only a definite mismatch is an error.
        if (readback > 0 && std::abs(readback - sample_rate) > sample_rate / 1000) return -EINVAL;
        return 0;
    }
    if (route.class_version < 0x0200) return 0;

    if (route.clock_selector_id > 0 && route.clock_selector_pin > 0) {
        const int current = uac2_get_clock_selector(fd, route.control_interface, route.clock_selector_id);
        if (current != route.clock_selector_pin) {
            const int result = uac2_set_clock_selector(
                fd, route.control_interface, route.clock_selector_id, route.clock_selector_pin);
            if (result != 0) return result;
        }
    }
    if (route.clock_source_id <= 0) return 0;

    const int current_rate = uac2_get_sample_rate(fd, route.control_interface, route.clock_source_id);
    if (current_rate != sample_rate) {
        const int result = uac2_set_sample_rate(fd, route.control_interface, route.clock_source_id, sample_rate);
        if (result != 0) return result;
    }

    const auto deadline = std::chrono::steady_clock::now() + kClockSettleTimeout;
    while (true) {
        const int valid = uac2_clock_valid(fd, route.control_interface, route.clock_source_id);
        if (valid != 0) break;  // valid, or the optional control is not implemented
        if (std::chrono::steady_clock::now() >= deadline) return -ETIMEDOUT;
        std::this_thread::sleep_for(kClockPollInterval);
    }
    const int readback = uac2_get_sample_rate(fd, route.control_interface, route.clock_source_id);
    if (readback > 0 && readback != sample_rate) return -EINVAL;
    return 0;
}

}  // namespace inami::usb
