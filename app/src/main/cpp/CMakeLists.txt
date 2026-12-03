cmake_minimum_required(VERSION 3.22)

# ggml in Debug is dozens of times slower - always build optimized.
set(CMAKE_BUILD_TYPE Release CACHE STRING "" FORCE)

project(samplegen_native C CXX)

# sa3.cpp as a library only, statically linked into libsa3jni.so
set(SA3_BUILD_TOOLS OFF CACHE BOOL "" FORCE)
set(SA3_STATIC ON CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)

# ggml for Android arm64: no -march=native, no OpenMP (ggml has its own threadpool).
# ARMv8.2 + dotprod + fp16 = fast Q8_0/F16 kernels; supported by nearly every phone since 2018.
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ARM_ARCH "armv8.2-a+dotprod+fp16" CACHE STRING "" FORCE)

add_subdirectory(sa3.cpp)

add_library(sa3jni SHARED sa3_jni.cpp)
target_include_directories(sa3jni PRIVATE ${CMAKE_CURRENT_SOURCE_DIR}/sa3.cpp/src)
target_link_libraries(sa3jni PRIVATE sa3_shared log android)
# 16 KB pages (required on Android 15+)
target_link_options(sa3jni PRIVATE "-Wl,-z,max-page-size=16384")
