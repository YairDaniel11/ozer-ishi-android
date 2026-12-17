cmake_minimum_required(VERSION 3.18.1)
project(ozer)

# ONNX Runtime נבנה ב-CI ומועתק לכאן (ort/include, ort/lib/<abi>)
set(ORT_DIR ${CMAKE_CURRENT_SOURCE_DIR}/ort)

add_library(onnxruntime SHARED IMPORTED)
set_target_properties(onnxruntime PROPERTIES
        IMPORTED_LOCATION ${ORT_DIR}/lib/${ANDROID_ABI}/libonnxruntime.so)

# zstd (רק פענוח, zstd/README.md): שורות דחוסות במאגר הספרים של אוצריא
file(GLOB ZSTD_SRC ${CMAKE_CURRENT_SOURCE_DIR}/zstd/common/*.c ${CMAKE_CURRENT_SOURCE_DIR}/zstd/decompress/*.c)

add_library(ozer SHARED asr_jni.cpp zstd_jni.c zstd_dec.c ${ZSTD_SRC})
target_include_directories(ozer PRIVATE ${ORT_DIR}/include)
target_compile_definitions(ozer PRIVATE ZSTD_DISABLE_ASM ZSTD_TRACE=0)
target_link_libraries(ozer onnxruntime log)

# אנדרואיד 15 ומעלה תומך במכשירים עם דפי זיכרון של 16KB, ושם ספרייה שמיושרת ל-4KB לא נטענת.
# NDK r25c מיישר ל-4KB כברירת מחדל, לכן מבקשים 16KB במפורש (רק ב-64 ביט - 32 ביט לא רץ על מכשירים כאלה).
if(ANDROID_ABI STREQUAL "arm64-v8a" OR ANDROID_ABI STREQUAL "x86_64")
    target_link_options(ozer PRIVATE "-Wl,-z,max-page-size=16384" "-Wl,-z,common-page-size=16384")
endif()
