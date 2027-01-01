#pragma once

// Device workaround bits, shared with UsbAudioQuirks.kt (ported from Linux snd-usb-audio quirk flags).
namespace inami::usb::quirk {

constexpr int kSkipRateReadback = 1 << 0;
constexpr int kControlDelay20Ms = 1 << 1;
constexpr int kControlDelay1Ms = 1 << 2;
constexpr int kControlDelay5Ms = 1 << 3;
constexpr int kInterfaceDelay = 1 << 4;
constexpr int kSkipClockSelector = 1 << 5;
constexpr int kAlwaysSetRate = 1 << 6;
constexpr int kIgnoreClockSource = 1 << 7;
constexpr int kFixedRate = 1 << 8;
constexpr int kInterfaceFirst = 1 << 10;
constexpr int kTxLengthPrefix = 1 << 15;
constexpr int kResetInterfaceOnRestart = 1 << 16;
constexpr int kKeepInterfaceOnRateChange = 1 << 17;
constexpr int kSwapRates = 1 << 18;
constexpr int kTenorFeedback = 1 << 19;
constexpr int kSnapFeedback = 1 << 20;
constexpr int kSkipFirstFeedback = 1 << 21;
constexpr int kSlowClock = 1 << 22;
constexpr int kRateOnCaptureEndpoint = 1 << 23;
constexpr int kRolandRate = 1 << 24;

}

// What the descriptors say the clock entities allow, shared with UsbAudioNativeBridge.CLOCK_*.
namespace inami::usb::clock_flag {

constexpr int kSourceFrequencyWritable = 1 << 0;
constexpr int kSourceValidityReadable = 1 << 1;
constexpr int kSelectorReadable = 1 << 2;
constexpr int kSelectorWritable = 1 << 3;
constexpr int kUac1RateControl = 1 << 4;
constexpr int kSourceInternalFixed = 1 << 5;
constexpr int kSingleRate = 1 << 6;
// Set when the clock source and selector descriptors were found; otherwise every control is assumed present.
constexpr int kDescribed = 1 << 7;

}
