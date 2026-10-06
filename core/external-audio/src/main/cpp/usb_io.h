#pragma once

#include <cstdint>
#include <vector>

namespace inami::usb {

int negative_errno();
int duplicate_fd(int fd);

// wMaxPacketSize decoded into bytes per service interval (high-bandwidth aware).
int effective_packet_size(int raw_maximum_packet_size);

// Service intervals per second for an isochronous endpoint with the given bInterval.
int service_intervals_per_second(int fd, int interval);

bool is_high_speed(int fd);

/**
 * Claims an interface for exclusive use. When the kernel snd-usb-audio driver holds it, the driver is
 * detached first so Android's mixer (and Samsung's post-processing) cannot touch the stream.
 * `detached` reports whether a kernel driver must be reattached on release.
 */
int claim_interface(int fd, int interface_number, bool& detached);

// Releases the interface and hands it back to the kernel driver when one was detached.
void release_interface(int fd, int interface_number, bool reattach);

int set_alternate_setting(int fd, int interface_number, int alternate_setting);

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
    int endpoint_address = 0;
};

/**
 * Programs the DAC's hardware clock for `sample_rate`. Dual-crystal UAC2 DACs are switched to the
 * oscillator of the matching rate family through the clock selector before the rate is written; the
 * result is read back and the clock validity flag is awaited so a DAC that silently refused the rate
 * is reported instead of playing at the wrong speed.
 */
int configure_clock(int fd, const ClockRoute& route, int sample_rate);

}  // namespace inami::usb
