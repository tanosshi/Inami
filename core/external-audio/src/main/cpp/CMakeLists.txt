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

# libogg 1.3.5, libvorbis 1.3.7 and libopus 1.5.2 (BSD), pinned by hash, for in-process decoding of Ogg audio
# during library analysis. Only decoding sources are compiled; they link statically into libinami_codecs.so.
FetchContent_Declare(
    ogg_source
    URL https://github.com/xiph/ogg/releases/download/v1.3.5/libogg-1.3.5.tar.gz
    URL_HASH SHA256=0eb4b4b9420a0f51db142ba3f9c64b333f826532dc0f48c6410ae51f4799b664
)
FetchContent_Declare(
    vorbis_source
    URL https://github.com/xiph/vorbis/releases/download/v1.3.7/libvorbis-1.3.7.tar.gz
    URL_HASH SHA256=0e982409a9c3fc82ee06e08205b1355e5c6aa4c36bca58146ef399621b0ce5ab
)
FetchContent_Declare(
    opus_source
    URL https://downloads.xiph.org/releases/opus/opus-1.5.2.tar.gz
    URL_HASH SHA256=65c1d2f78b9f2fb20082c38cbe47c951ad5839345876e46941612ee87f9a7ce1
)
FetchContent_GetProperties(ogg_source)
if(NOT ogg_source_POPULATED)
    FetchContent_Populate(ogg_source)
endif()
FetchContent_GetProperties(vorbis_source)
if(NOT vorbis_source_POPULATED)
    FetchContent_Populate(vorbis_source)
endif()
FetchContent_GetProperties(opus_source)
if(NOT opus_source_POPULATED)
    FetchContent_Populate(opus_source)
    # soxr forces BUILD_SHARED_LIBS on in the cache; libopus must stay static inside libinami_codecs.so.
    set(BUILD_SHARED_LIBS OFF)
    set(OPUS_BUILD_SHARED_LIBRARY OFF CACHE BOOL "" FORCE)
    set(OPUS_BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
    set(OPUS_BUILD_TESTING OFF CACHE BOOL "" FORCE)
    set(OPUS_INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
    set(OPUS_INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
    set(CMAKE_POSITION_INDEPENDENT_CODE ON)
    add_subdirectory("${opus_source_SOURCE_DIR}" "${opus_source_BINARY_DIR}" EXCLUDE_FROM_ALL)
    set(BUILD_SHARED_LIBS ON)
endif()

set(INAMI_OGG_GENERATED "${CMAKE_CURRENT_BINARY_DIR}/ogg_generated")
file(WRITE "${INAMI_OGG_GENERATED}/ogg/config_types.h"
    "#ifndef __CONFIG_TYPES_H__\n#define __CONFIG_TYPES_H__\n#include <stdint.h>\n"
    "typedef int16_t ogg_int16_t;\ntypedef uint16_t ogg_uint16_t;\ntypedef int32_t ogg_int32_t;\n"
    "typedef uint32_t ogg_uint32_t;\ntypedef int64_t ogg_int64_t;\ntypedef uint64_t ogg_uint64_t;\n#endif\n")

set(INAMI_VORBIS_LIB "${vorbis_source_SOURCE_DIR}/lib")
add_library(
    inami_codecs
    SHARED
    codecs/ffmpeg_layout_jni.cpp
    codecs/xiph_decoder_jni.cpp
    "${ogg_source_SOURCE_DIR}/src/bitwise.c"
    "${ogg_source_SOURCE_DIR}/src/framing.c"
    "${INAMI_VORBIS_LIB}/analysis.c"
    "${INAMI_VORBIS_LIB}/bitrate.c"
    "${INAMI_VORBIS_LIB}/block.c"
    "${INAMI_VORBIS_LIB}/codebook.c"
    "${INAMI_VORBIS_LIB}/envelope.c"
    "${INAMI_VORBIS_LIB}/floor0.c"
    "${INAMI_VORBIS_LIB}/floor1.c"
    "${INAMI_VORBIS_LIB}/info.c"
    "${INAMI_VORBIS_LIB}/lookup.c"
    "${INAMI_VORBIS_LIB}/lpc.c"
    "${INAMI_VORBIS_LIB}/lsp.c"
    "${INAMI_VORBIS_LIB}/mapping0.c"
    "${INAMI_VORBIS_LIB}/mdct.c"
    "${INAMI_VORBIS_LIB}/psy.c"
    "${INAMI_VORBIS_LIB}/registry.c"
    "${INAMI_VORBIS_LIB}/res0.c"
    "${INAMI_VORBIS_LIB}/sharedbook.c"
    "${INAMI_VORBIS_LIB}/smallft.c"
    "${INAMI_VORBIS_LIB}/synthesis.c"
    "${INAMI_VORBIS_LIB}/window.c"
)
target_include_directories(
    inami_codecs
    PRIVATE
    "${INAMI_OGG_GENERATED}"
    "${ogg_source_SOURCE_DIR}/include"
    "${vorbis_source_SOURCE_DIR}/include"
    "${INAMI_VORBIS_LIB}"
)
target_compile_options(inami_codecs PRIVATE -O2 -w)
target_compile_options(opus PRIVATE -O2 -w)
target_link_libraries(inami_codecs PRIVATE opus m dl)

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
