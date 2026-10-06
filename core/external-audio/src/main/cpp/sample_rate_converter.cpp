#include "sample_rate_converter.h"

#include <soxr.h>

namespace inami::audio {
namespace {

soxr_t as_soxr(void* handle) {
    return static_cast<soxr_t>(handle);
}

}  // namespace

SampleRateConverter::~SampleRateConverter() {
    if (handle_ != nullptr) soxr_delete(as_soxr(handle_));
}

bool SampleRateConverter::configure(double input_rate, double output_rate, int channels,
                                    ResamplerQuality quality) {
    if (handle_ != nullptr) {
        soxr_delete(as_soxr(handle_));
        handle_ = nullptr;
    }
    if (input_rate <= 0 || output_rate <= 0 || channels <= 0) return false;
    input_rate_ = input_rate;
    output_rate_ = output_rate;
    channels_ = channels;
    quality_ = quality;

    const soxr_io_spec_t io = soxr_io_spec(SOXR_FLOAT32_I, SOXR_FLOAT32_I);
    const soxr_quality_spec_t q = soxr_quality_spec(
        quality == ResamplerQuality::kVeryHigh ? SOXR_VHQ : SOXR_HQ, 0);
    const soxr_runtime_spec_t runtime = soxr_runtime_spec(1);
    soxr_error_t error = nullptr;
    handle_ = soxr_create(input_rate, output_rate, static_cast<unsigned>(channels), &error, &io, &q, &runtime);
    if (error != nullptr) {
        if (handle_ != nullptr) soxr_delete(as_soxr(handle_));
        handle_ = nullptr;
        return false;
    }
    return handle_ != nullptr;
}

bool SampleRateConverter::process(const float* input, size_t input_frames, size_t& consumed_frames,
                                  float* output, size_t output_capacity_frames, size_t& produced_frames) {
    consumed_frames = 0;
    produced_frames = 0;
    if (handle_ == nullptr) return false;
    if (input_frames == 0) return true;
    const soxr_error_t error = soxr_process(as_soxr(handle_), input, input_frames, &consumed_frames,
                                            output, output_capacity_frames, &produced_frames);
    return error == nullptr;
}

size_t SampleRateConverter::drain(float* output, size_t output_capacity_frames) {
    if (handle_ == nullptr) return 0;
    size_t produced = 0;
    soxr_process(as_soxr(handle_), nullptr, 0, nullptr, output, output_capacity_frames, &produced);
    return produced;
}

void SampleRateConverter::clear() {
    if (handle_ != nullptr) {
        // A NULL-input flush is terminal in soxr, so a cleared stream gets a fresh instance.
        configure(input_rate_, output_rate_, channels_, quality_);
    }
}

double SampleRateConverter::delay_frames() const {
    return handle_ == nullptr ? 0.0 : soxr_delay(as_soxr(handle_));
}

}  // namespace inami::audio
