#include <jni.h>

// Bump on behavioural changes to the USB engine. The build suffix is a digest of every native source,
// set by CMakeLists.txt, so any driver edit shows up even without a bump.
#define INAMI_USB_DRIVER_VERSION "1.0.0"

#ifndef INAMI_USB_DRIVER_BUILD
#define INAMI_USB_DRIVER_BUILD "dev"
#endif

extern "C" JNIEXPORT jstring JNICALL
Java_com_tanos_inami_externalaudio_UsbAudioNativeBridge_nativeDriverVersion(JNIEnv* env, jobject) {
    return env->NewStringUTF(INAMI_USB_DRIVER_VERSION "+" INAMI_USB_DRIVER_BUILD);
}
