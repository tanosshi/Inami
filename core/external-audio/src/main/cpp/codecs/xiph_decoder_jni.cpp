
#include <jni.h>

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <memory>
#include <new>
#include <vector>

#include <ogg/ogg.h>
#include <opus_multistream.h>
#include <vorbis/codec.h>

namespace {

constexpr int kKindVorbis = 1;
constexpr int kKindOpus = 2;
// 120 ms at 48 kHz, the longest Opus packet; Vorbis blocks top out at 4096 frames per channel.
constexpr int kOpusMaxFrames = 5760;

struct Decoder {
    explicit Decoder(int kind) : kind(kind) {}
    virtual ~Decoder() = default;
    const int kind;
    int channels = 0;
};

struct VorbisPacketDecoder final : Decoder {
    VorbisPacketDecoder() : Decoder(kKindVorbis) {
        vorbis_info_init(&info);
        vorbis_comment_init(&comment);
    }

    ~VorbisPacketDecoder() override {
        if (blockReady) vorbis_block_clear(&block);
        if (dspReady) vorbis_dsp_clear(&dsp);
        vorbis_comment_clear(&comment);
        vorbis_info_clear(&info);
    }

    vorbis_info info{};
    vorbis_comment comment{};
    vorbis_dsp_state dsp{};
    vorbis_block block{};
    bool dspReady = false;
    bool blockReady = false;
    ogg_int64_t packetNumber = 3;
};

struct OpusPacketDecoder final : Decoder {
    OpusPacketDecoder() : Decoder(kKindOpus) {}

    ~OpusPacketDecoder() override {
        if (state != nullptr) opus_multistream_decoder_destroy(state);
    }

    OpusMSDecoder *state = nullptr;
    std::vector<float> scratch;
};

bool headerIn(VorbisPacketDecoder *decoder, unsigned char *data, long size, ogg_int64_t number) {
    ogg_packet packet{};
    packet.packet = data;
    packet.bytes = size;
    packet.b_o_s = number == 0 ? 1 : 0;
    packet.packetno = number;
    packet.granulepos = -1;
    return vorbis_synthesis_headerin(&decoder->info, &decoder->comment, &packet) == 0;
}

inline jshort toShort(float sample) {
    const float scaled = std::clamp(sample, -1.0f, 1.0f) * 32767.0f;
    return static_cast<jshort>(std::lrintf(scaled));
}

int decodeVorbis(VorbisPacketDecoder *decoder, unsigned char *data, long size, jshort *out, int capacity) {
    ogg_packet packet{};
    packet.packet = data;
    packet.bytes = size;
    packet.packetno = decoder->packetNumber++;
    packet.granulepos = -1;
    if (vorbis_synthesis(&decoder->block, &packet) == 0) {
        vorbis_synthesis_blockin(&decoder->dsp, &decoder->block);
    }
    const int channels = decoder->channels;
    int written = 0;
    float **pcm = nullptr;
    int frames;
    while ((frames = vorbis_synthesis_pcmout(&decoder->dsp, &pcm)) > 0) {
        const int room = (capacity - written) / channels;
        const int take = std::min(frames, room);
        for (int frame = 0; frame < take; ++frame) {
            for (int channel = 0; channel < channels; ++channel) {
                out[written++] = toShort(pcm[channel][frame]);
            }
        }
        vorbis_synthesis_read(&decoder->dsp, take);
        if (take < frames) break;
    }
    return written;
}

int decodeOpus(OpusPacketDecoder *decoder, const unsigned char *data, long size, jshort *out, int capacity) {
    const int channels = decoder->channels;
    const int maxFrames = std::min(kOpusMaxFrames, capacity / channels);
    const int frames = opus_multistream_decode_float(
        decoder->state, data, static_cast<opus_int32>(size), decoder->scratch.data(), maxFrames, 0);
    if (frames <= 0) return 0;
    const int count = frames * channels;
    for (int index = 0; index < count; ++index) out[index] = toShort(decoder->scratch[index]);
    return count;
}

}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_XiphPacketDecoder_nativeOpenVorbis(
    JNIEnv *env, jclass, jbyteArray identification, jbyteArray setup) {
    auto decoder = std::unique_ptr<VorbisPacketDecoder>(new (std::nothrow) VorbisPacketDecoder());
    if (!decoder) return 0;
    const jsize idSize = env->GetArrayLength(identification);
    const jsize setupSize = env->GetArrayLength(setup);
    std::vector<unsigned char> idBytes(idSize);
    std::vector<unsigned char> setupBytes(setupSize);
    env->GetByteArrayRegion(identification, 0, idSize, reinterpret_cast<jbyte *>(idBytes.data()));
    env->GetByteArrayRegion(setup, 0, setupSize, reinterpret_cast<jbyte *>(setupBytes.data()));
    unsigned char emptyComment[] = {3, 'v', 'o', 'r', 'b', 'i', 's', 0, 0, 0, 0, 0, 0, 0, 0, 1};
    if (!headerIn(decoder.get(), idBytes.data(), idSize, 0)) return 0;
    if (!headerIn(decoder.get(), emptyComment, sizeof(emptyComment), 1)) return 0;
    if (!headerIn(decoder.get(), setupBytes.data(), setupSize, 2)) return 0;
    if (vorbis_synthesis_init(&decoder->dsp, &decoder->info) != 0) return 0;
    decoder->dspReady = true;
    if (vorbis_block_init(&decoder->dsp, &decoder->block) != 0) return 0;
    decoder->blockReady = true;
    decoder->channels = decoder->info.channels;
    if (decoder->channels <= 0) return 0;
    return reinterpret_cast<jlong>(static_cast<Decoder *>(decoder.release()));
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_XiphPacketDecoder_nativeOpenOpus(JNIEnv *env, jclass, jbyteArray head) {
    const jsize size = env->GetArrayLength(head);
    if (size < 19) return 0;
    std::vector<unsigned char> bytes(size);
    env->GetByteArrayRegion(head, 0, size, reinterpret_cast<jbyte *>(bytes.data()));
    if (std::memcmp(bytes.data(), "OpusHead", 8) != 0) return 0;
    const int channels = bytes[9];
    const int family = bytes[18];
    int streams = 1;
    int coupled = channels == 2 ? 1 : 0;
    unsigned char mapping[255] = {0, 1};
    if (family != 0) {
        if (size < 21 + channels) return 0;
        streams = bytes[19];
        coupled = bytes[20];
        std::memcpy(mapping, bytes.data() + 21, static_cast<size_t>(channels));
    } else if (channels < 1 || channels > 2) {
        return 0;
    }
    auto decoder = std::unique_ptr<OpusPacketDecoder>(new (std::nothrow) OpusPacketDecoder());
    if (!decoder) return 0;
    int error = OPUS_OK;
    decoder->state = opus_multistream_decoder_create(48000, channels, streams, coupled, mapping, &error);
    if (error != OPUS_OK || decoder->state == nullptr) return 0;
    decoder->channels = channels;
    decoder->scratch.resize(static_cast<size_t>(kOpusMaxFrames) * channels);
    return reinterpret_cast<jlong>(static_cast<Decoder *>(decoder.release()));
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_XiphPacketDecoder_nativeChannels(JNIEnv *, jclass, jlong handle) {
    return reinterpret_cast<Decoder *>(handle)->channels;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_XiphPacketDecoder_nativeReset(JNIEnv *, jclass, jlong handle) {
    auto *decoder = reinterpret_cast<Decoder *>(handle);
    if (decoder->kind == kKindVorbis) {
        vorbis_synthesis_restart(&static_cast<VorbisPacketDecoder *>(decoder)->dsp);
    } else {
        opus_multistream_decoder_ctl(static_cast<OpusPacketDecoder *>(decoder)->state, OPUS_RESET_STATE);
    }
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_XiphPacketDecoder_nativeDecode(
    JNIEnv *env, jclass, jlong handle, jobject packet, jint size, jshortArray output) {
    auto *decoder = reinterpret_cast<Decoder *>(handle);
    auto *data = static_cast<unsigned char *>(env->GetDirectBufferAddress(packet));
    if (data == nullptr || size <= 0) return 0;
    const jsize capacity = env->GetArrayLength(output);
    jshort *out = static_cast<jshort *>(env->GetPrimitiveArrayCritical(output, nullptr));
    if (out == nullptr) return -1;
    const int written = decoder->kind == kKindVorbis
        ? decodeVorbis(static_cast<VorbisPacketDecoder *>(decoder), data, size, out, capacity)
        : decodeOpus(static_cast<OpusPacketDecoder *>(decoder), data, size, out, capacity);
    env->ReleasePrimitiveArrayCritical(output, out, 0);
    return written;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_XiphPacketDecoder_nativeRelease(JNIEnv *, jclass, jlong handle) {
    delete reinterpret_cast<Decoder *>(handle);
}
