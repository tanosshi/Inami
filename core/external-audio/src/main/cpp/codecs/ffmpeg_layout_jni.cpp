#include <dlfcn.h>
#include <jni.h>

#include <cstdint>

namespace {

// FFmpeg's public AVChannelLayout (libavutil/channel_layout.h), which Media3's FFmpeg build exports functions for.
struct ChannelLayout {
    int order;
    int nb_channels;
    union {
        uint64_t mask;
        void* map;
    } u;
    void* opaque;
};

constexpr int kNativeOrder = 1;
constexpr const char* kLayoutOption = "ch_layout";

using GetLayout = int (*)(void*, const char*, int, ChannelLayout*);
using SetLayout = int (*)(void*, const char*, const ChannelLayout*, int);
using DefaultLayout = void (*)(ChannelLayout*, int);
using UninitLayout = void (*)(ChannelLayout*);

struct Ffmpeg {
    GetLayout get = nullptr;
    SetLayout set = nullptr;
    DefaultLayout default_layout = nullptr;
    UninitLayout uninit = nullptr;

    Ffmpeg() {
        void* library = dlopen("libffmpegJNI.so", RTLD_NOW | RTLD_NOLOAD);
        if (library == nullptr) return;
        get = reinterpret_cast<GetLayout>(dlsym(library, "av_opt_get_chlayout"));
        set = reinterpret_cast<SetLayout>(dlsym(library, "av_opt_set_chlayout"));
        default_layout = reinterpret_cast<DefaultLayout>(dlsym(library, "av_channel_layout_default"));
        uninit = reinterpret_cast<UninitLayout>(dlsym(library, "av_channel_layout_uninit"));
    }

    bool complete() const { return get && set && default_layout && uninit; }
};

const Ffmpeg& ffmpeg() {
    static const Ffmpeg instance;
    return instance;
}

}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_FfmpegChannelLayout_nativeMask(JNIEnv*, jobject, jlong context) {
    const Ffmpeg& library = ffmpeg();
    if (context == 0 || !library.complete()) return 0;
    ChannelLayout layout{};
    if (library.get(reinterpret_cast<void*>(context), kLayoutOption, 0, &layout) < 0) return 0;
    const jlong mask = layout.order == kNativeOrder ? static_cast<jlong>(layout.u.mask) : 0;
    library.uninit(&layout);
    return mask;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_tanos_inami_externalaudio_FfmpegChannelLayout_nativeDeclare(JNIEnv*, jobject, jlong context, jint channels) {
    const Ffmpeg& library = ffmpeg();
    if (context == 0 || channels <= 0 || !library.complete()) return JNI_FALSE;
    ChannelLayout layout{};
    library.default_layout(&layout, channels);
    const int result = library.set(reinterpret_cast<void*>(context), kLayoutOption, &layout, 0);
    library.uninit(&layout);
    return result >= 0 ? JNI_TRUE : JNI_FALSE;
}
