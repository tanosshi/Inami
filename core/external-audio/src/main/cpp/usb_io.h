#pragma once

#include <cstdint>
#include <string>
#include <vector>

namespace inami::usb {

int negative_errno();
int duplicate_fd(int fd);

bool is_high_speed(int fd);

// Driver bound to an interface ("snd-usb-audio", "usbfs", ...); empty when none is bound.
std::string interface_owner(int fd, int interface_number);

/**
 * Quirk delays for every control request on this thread while in scope (CTL_MSG_DELAY*), mirroring
 * snd_usb_ctl_msg_quirk. Probe and stream setup each open one around their control traffic.
 */
class ControlDelayScope {
public:
    explicit ControlDelayScope(int quirks);
    ~ControlDelayScope();
    ControlDelayScope(const ControlDelayScope&) = delete;
    ControlDelayScope& operator=(const ControlDelayScope&) = delete;

private:
    int previous_us_;
};

/**
 * Claims an interface for exclusive use. When the kernel snd-usb-audio driver holds it, the driver is
 * detached first so Android's mixer (and Samsung's post-processing) cannot touch the stream.
 * `detached` reports whether a kernel driver must be reattached on release.
 */
int claim_interface(int fd, int interface_number, bool& detached);

// Releases the interface and hands it back to the kernel driver when one was detached.
void release_interface(int fd, int interface_number, bool reattach);

int set_alternate_setting(int fd, int interface_number, int alternate_setting, int quirks = 0);

struct ClockRange {
    uint32_t minimum;
    uint32_t maximum;
    uint32_t resolution;
};

// UAC1: sampling frequency is an endpoint control.
int uac1_set_sample_rate(int fd, int endpoint_address, int sample_rate);
int uac1_get_sample_rate(int fd, int endpoint_address);

// UAC2: sampling frequency lives on clock source entities behind the AudioControl interface.
int uac2_get_rate_ranges(int fd, int control_interface, int clock_id, std::vector<ClockRange>& out);
int uac2_set_sample_rate(int fd, int control_interface, int clock_id, int sample_rate);
int uac2_get_sample_rate(int fd, int control_interface, int clock_id);
int uac2_clock_valid(int fd, int control_interface, int clock_id);
int uac2_set_clock_selector(int fd, int control_interface, int selector_id, int pin);
int uac2_get_clock_selector(int fd, int control_interface, int selector_id);

struct ClockRoute {
    int class_version = 0;
    int control_interface = 0;
    int clock_source_id = 0;
    int clock_selector_id = 0;
    int clock_selector_pin = 0;
    int clock_selector_pins = 0;
    int endpoint_address = 0;
    // inami::usb::clock_flag bits.
    int flags = 0;
    // inami::usb::quirk bits.
    int quirks = 0;
};

// Things Linux only warns about; recorded so diagnostics can show them.
struct ClockOutcome {
    int readback_rate = 0;
    bool readback_mismatch = false;
    bool selector_left_alone = false;
    bool validity_ignored = false;
};

/**
 * Programs the DAC's hardware clock for `sample_rate` the way Linux's clock.c does: a dual-crystal UAC2 DAC is
 * switched to the oscillator of the matching rate family through its clock selector (only when the selector is
 * writable and not quirked off, and confirmed by reading it back), the rate is written only when the control is
 * writable and differs, and a source that reports itself invalid fails the setup. A rate readback that disagrees
 * is a warning, as in Linux, not an error.
 */
int configure_clock(int fd, const ClockRoute& route, int sample_rate, ClockOutcome* outcome = nullptr);

}  // namespace inami::usb
