cmake_minimum_required(VERSION 3.22.1)

project("layla_sd" VERSION 1.0.0 LANGUAGES C CXX)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

set(SD_BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(SD_BUILD_SHARED_GGML_LIB OFF CACHE BOOL "" FORCE)
set(SD_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(SD_OPENSSL OFF CACHE BOOL "" FORCE)
set(SD_WEBP OFF CACHE BOOL "" FORCE)
set(SD_WEBM OFF CACHE BOOL "" FORCE)
set(SD_BUILD_PCH OFF CACHE BOOL "" FORCE)
set(SD_CUDA OFF CACHE BOOL "" FORCE)
set(SD_VULKAN OFF CACHE BOOL "" FORCE)
set(SD_OPENCL OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)

include(FetchContent)

FetchContent_Declare(
    stable_diffusion
    GIT_REPOSITORY https://github.com/leejet/stable-diffusion.cpp.git
    GIT_TAG        4aaf34b9868d73d60405e241e1f448428e38f941
    GIT_SUBMODULES "ggml"
    GIT_SHALLOW    FALSE
)
FetchContent_MakeAvailable(stable_diffusion)

add_library(layla_sd SHARED
    sd_jni.cpp
)

target_include_directories(layla_sd PRIVATE
    "${CMAKE_CURRENT_LIST_DIR}"
    "${stable_diffusion_SOURCE_DIR}/include"
)

target_link_libraries(layla_sd PRIVATE
    stable-diffusion
    android
    log
)

# Hide all symbols of statically linked dependencies so the library only exports JNI entry points.
target_link_options(layla_sd PRIVATE "-Wl,--exclude-libs,ALL")
