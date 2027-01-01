#include <jni.h>

#include <arpa/inet.h>
#include <cerrno>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <netinet/in.h>
#include <netinet/tcp.h>
#include <sys/mman.h>
#include <sys/socket.h>
#include <unistd.h>

// The kernel takes the socket by descriptor number, so connecting and writing to sysfs must happen in one process.
extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_lab_VhciNative_attach(
    JNIEnv* env, jobject, jint tcp_port, jint hub_port, jint device_id, jint speed, jstring attach_path) {
    const int connection = socket(AF_INET, SOCK_STREAM | SOCK_CLOEXEC, 0);
    if (connection < 0) return -errno;
    sockaddr_in address{};
    address.sin_family = AF_INET;
    address.sin_port = htons(static_cast<uint16_t>(tcp_port));
    address.sin_addr.s_addr = htonl(INADDR_LOOPBACK);
    int result = 0;
    const int enabled = 1;
    if (connect(connection, reinterpret_cast<sockaddr*>(&address), sizeof(address)) != 0 ||
        setsockopt(connection, IPPROTO_TCP, TCP_NODELAY, &enabled, sizeof(enabled)) != 0) {
        result = -errno;
    } else {
        const char* path = env->GetStringUTFChars(attach_path, nullptr);
        const int control = open(path, O_WRONLY | O_CLOEXEC);
        if (control < 0) {
            result = -errno;
        } else {
            char command[64];
            const int length = std::snprintf(command, sizeof(command), "%d %d %d %d", hub_port, connection, device_id, speed);
            if (write(control, command, static_cast<size_t>(length)) != length) result = -errno;
            close(control);
        }
        env->ReleaseStringUTFChars(attach_path, path);
    }
    // vhci-hcd holds its own reference from here on.
    close(connection);
    return result;
}

extern "C" JNIEXPORT jint JNICALL
Java_com_tanos_inami_externalaudio_lab_VhciNative_openUsb(JNIEnv* env, jobject, jstring device_path) {
    const char* path = env->GetStringUTFChars(device_path, nullptr);
    const int descriptor = open(path, O_RDWR | O_CLOEXEC);
    const int result = descriptor < 0 ? -errno : descriptor;
    env->ReleaseStringUTFChars(device_path, path);
    return result;
}

extern "C" JNIEXPORT void JNICALL
Java_com_tanos_inami_externalaudio_lab_VhciNative_closeUsb(JNIEnv*, jobject, jint descriptor) {
    close(descriptor);
}

extern "C" JNIEXPORT jlong JNICALL
Java_com_tanos_inami_externalaudio_lab_VhciNative_exhaustUsbMemory(JNIEnv*, jobject, jint descriptor) {
    jlong taken = 0;
    for (size_t size = 1 << 20; size >= 4096; size /= 2) {
        while (mmap(nullptr, size, PROT_READ | PROT_WRITE, MAP_SHARED, descriptor, 0) != MAP_FAILED) {
            taken += static_cast<jlong>(size);
        }
    }
    return taken;
}
