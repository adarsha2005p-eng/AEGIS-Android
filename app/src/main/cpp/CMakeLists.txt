# PocketAI — CMake Build Configuration for llama.cpp Native Integration
# PINNED RELEASE: llama.cpp b3800 (Official Tag)
# Target ABI: arm64-v8a (64-bit ARM with NEON & FP16) — Primary Mobile Target

cmake_minimum_required(VERSION 3.22.1)

project("pocketai_llama" C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

# Compiler optimization flags for mobile edge inference
set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -O3 -DNDEBUG -fPIC")
set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -O3 -DNDEBUG -fPIC -fvisibility=hidden")

# Portable ARMv8-A baseline for arm64-v8a (includes mandatory ARM NEON / ASIMD).
# Optional ARMv8.2+ instructions (FP16, DotProd, I8MM) are intentionally NOT enabled
# globally so llama.cpp b3800 runs safely on older ARM64 SoCs without SIGILL.
if("${ANDROID_ABI}" STREQUAL "arm64-v8a")
    message(STATUS "AEGIS: Targeting portable ABI arm64-v8a (ARMv8-A + NEON baseline)")
    set(CMAKE_C_FLAGS "${CMAKE_C_FLAGS} -march=armv8-a")
    set(CMAKE_CXX_FLAGS "${CMAKE_CXX_FLAGS} -march=armv8-a")
endif()

# Locate Android system logging library (or fallback for host)
if(ANDROID)
    find_library(log-lib log)
else()
    set(log-lib "")
endif()

# Include paths for JNI bridge and llama.cpp b3800 headers
include_directories(
    ${CMAKE_CURRENT_SOURCE_DIR}
    ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp/include
    ${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp/ggml/include
)

# Shared library definition: libpocketai_llama.so
add_library(
    pocketai_llama
    SHARED
    pocketai_llama_jni.cpp
)

# 16 KB ELF segment alignment for Android 15 / 16 / 17 compatibility
target_link_options(pocketai_llama PRIVATE "-Wl,-z,max-page-size=16384")

# Check if pinned llama.cpp b3800 source tree is present
if(EXISTS "${CMAKE_CURRENT_SOURCE_DIR}/llama.cpp/CMakeLists.txt")
    message(STATUS "PocketAI: Found llama.cpp b3800 source tree. Linking llama and ggml targets.")
    set(LLAMA_BUILD_TESTS OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
    set(LLAMA_BUILD_SERVER OFF CACHE BOOL "" FORCE)
    set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
    set(GGML_OPENMP OFF CACHE BOOL "" FORCE)

    add_subdirectory(llama.cpp)

    target_compile_definitions(pocketai_llama PRIVATE HAS_LLAMA_CPP=1)
    target_link_libraries(
        pocketai_llama
        llama
        ggml
        ${log-lib}
    )
else()
    message(STATUS "PocketAI: llama.cpp b3800 source directory is not present yet. Compiling JNI bridge interface.")
    target_compile_definitions(pocketai_llama PRIVATE HAS_LLAMA_CPP=0)
    target_link_libraries(
        pocketai_llama
        ${log-lib}
    )
endif()
