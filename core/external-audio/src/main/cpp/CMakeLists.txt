cmake_minimum_required(VERSION 3.22.1)
project(inami_external_audio LANGUAGES C CXX)

set(CMAKE_C_STANDARD 99)

# Android 15+ kernels may use 16 KB pages; keep every shared object loadable there.
add_link_options("-Wl,-z,max-page-size=16384")

# libsoxr 0.1.3, pinned by hash, built as its own LGPL shared library.
include(FetchContent)
FetchContent_Declare(
    soxr_source
    URL https://github.com/chirlu/soxr/archive/refs/tags/0.1.3.tar.gz
    URL_HASH SHA256=db6ca1b1e8405c6ef92f8294fc123d910abf0a114003b3f0f13fa57a95fd62d0
)
FetchContent_GetProperties(soxr_source)
if(NOT soxr_source_POPULATED)
    FetchContent_Populate(soxr_source)
    list(APPEND CMAKE_MODULE_PATH "${soxr_source_SOURCE_DIR}/cmake/Modules")
    set(BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(BUILD_LSR_TESTS OFF CACHE BOOL "" FORCE)
    set(WITH_LSR_BINDINGS OFF CACHE BOOL "" FORCE)
    set(WITH_OPENMP OFF CACHE BOOL "" FORCE)
    set(WITH_CR32S OFF CACHE BOOL "" FORCE)
    set(WITH_CR64S OFF CACHE BOOL "" FORCE)
    set(WITH_PFFFT OFF CACHE BOOL "" FORCE)
    set(BUILD_SHARED_LIBS ON CACHE BOOL "" FORCE)
    add_subdirectory("${soxr_source_SOURCE_DIR}" "${soxr_source_BINARY_DIR}" EXCLUDE_FROM_ALL)
    # Unversioned soname so the APK packages and loads it as libsoxr.so.
    set_target_properties(soxr PROPERTIES VERSION "" SOVERSION "")
endif()

add_library(
    inami_external_audio
    SHARED
    aaudio_output.cpp
    driver_version.cpp
    dsd_converter.cpp
    dsd_jni.cpp
    jni_bridge.cpp
    resampler_jni.cpp
    sample_rate_converter.cpp
    usb_audio_engine.cpp
    usb_io.cpp
)

target_compile_features(inami_external_audio PRIVATE cxx_std_20)
target_compile_options(inami_external_audio PRIVATE -fno-fast-math)
target_include_directories(inami_external_audio PRIVATE "${soxr_source_SOURCE_DIR}/src")
target_link_libraries(inami_external_audio PRIVATE soxr log aaudio)

# Driver build id for Settings > About. Line endings are stripped so CRLF and LF checkouts agree.
file(GLOB INAMI_DRIVER_SOURCES CONFIGURE_DEPENDS "${CMAKE_CURRENT_SOURCE_DIR}/*.cpp" "${CMAKE_CURRENT_SOURCE_DIR}/*.h")
list(REMOVE_ITEM INAMI_DRIVER_SOURCES "${CMAKE_CURRENT_SOURCE_DIR}/driver_version.cpp")
list(SORT INAMI_DRIVER_SOURCES)
set(INAMI_DRIVER_DIGEST "")
foreach(source IN LISTS INAMI_DRIVER_SOURCES)
    file(READ "${source}" source_text)
    string(REPLACE "\r" "" source_text "${source_text}")
    string(SHA256 source_hash "${source_text}")
    string(APPEND INAMI_DRIVER_DIGEST "${source_hash}")
endforeach()
string(SHA256 INAMI_DRIVER_DIGEST "${INAMI_DRIVER_DIGEST}")
string(SUBSTRING "${INAMI_DRIVER_DIGEST}" 0 7 INAMI_DRIVER_BUILD)
set_property(DIRECTORY APPEND PROPERTY CMAKE_CONFIGURE_DEPENDS ${INAMI_DRIVER_SOURCES})
set_source_files_properties(
    driver_version.cpp
    PROPERTIES COMPILE_DEFINITIONS "INAMI_USB_DRIVER_BUILD=\"${INAMI_DRIVER_BUILD}\""
)
