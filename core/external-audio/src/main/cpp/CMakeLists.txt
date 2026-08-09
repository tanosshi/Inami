cmake_minimum_required(VERSION 3.22.1)
project(inami_external_audio LANGUAGES CXX)

add_library(inami_external_audio SHARED jni_bridge.cpp)

target_compile_features(inami_external_audio PRIVATE cxx_std_20)
target_link_libraries(inami_external_audio PRIVATE log)
