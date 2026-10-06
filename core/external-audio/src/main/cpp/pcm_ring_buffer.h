#pragma once

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <cstring>
#include <mutex>
#include <vector>

namespace inami::audio {

// Byte ring shared by the Media3 writer thread and the USB transfer thread. Critical sections are
// limited to memcpy so the transfer thread never waits on conversion work.
class PcmRingBuffer {
public:
    explicit PcmRingBuffer(size_t capacity) : bytes_(std::max<size_t>(capacity, 1)) {}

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

    size_t free_space() const {
        std::lock_guard<std::mutex> lock(mutex_);
        return bytes_.size() - size_;
    }

    size_t capacity() const { return bytes_.size(); }

private:
    mutable std::mutex mutex_;
    std::vector<uint8_t> bytes_;
    size_t read_index_ = 0;
    size_t write_index_ = 0;
    size_t size_ = 0;
};

}  // namespace inami::audio
