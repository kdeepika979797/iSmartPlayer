cmake_minimum_required(VERSION 3.22.1)
project(ismart_tinyasr C)

set(TINYASR_PREBUILT_LIB "${CMAKE_CURRENT_SOURCE_DIR}/prebuilt/${ANDROID_ABI}/libtinyasr.a")
if(NOT EXISTS "${TINYASR_PREBUILT_LIB}")
    message(FATAL_ERROR "Missing prebuilt TinyASR static library at ${TINYASR_PREBUILT_LIB}")
endif()

add_library(tinyasr STATIC IMPORTED)
set_target_properties(tinyasr PROPERTIES
    IMPORTED_LOCATION "${TINYASR_PREBUILT_LIB}"
)

add_library(ismart_tinyasr SHARED tinyasr_jni.c)

target_include_directories(ismart_tinyasr PRIVATE
    "${CMAKE_CURRENT_SOURCE_DIR}/include"
)

target_compile_options(ismart_tinyasr PRIVATE
    -O3
    -Wall
    -Wextra
    -Wno-unused-parameter
)

target_link_options(ismart_tinyasr PRIVATE
    "-Wl,--gc-sections"
    "-Wl,-z,max-page-size=16384"
)

target_link_libraries(ismart_tinyasr
    tinyasr
    log
    m
    dl
    android
)
