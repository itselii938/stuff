cmake_minimum_required(VERSION 3.22.1)

project(shallowseek_whisper LANGUAGES C CXX ASM)

set(CMAKE_C_STANDARD 11)
set(CMAKE_C_STANDARD_REQUIRED ON)
set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

# Static build so the only packaged library is libshallowseek_whisper.so. Its ggml
# symbols stay hidden and bound inside this DSO, which keeps llama.cpp's libggml out
# of the way at runtime.
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_TESTS OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(WHISPER_BUILD_SERVER OFF CACHE BOOL "" FORCE)
set(GGML_OPENMP OFF CACHE BOOL "" FORCE)
set(GGML_NATIVE OFF CACHE BOOL "" FORCE)
set(GGML_BACKEND_DL OFF CACHE BOOL "" FORCE)
set(GGML_CPU_ALL_VARIANTS OFF CACHE BOOL "" FORCE)
set(GGML_LLAMAFILE OFF CACHE BOOL "" FORCE)

set(CMAKE_C_VISIBILITY_PRESET hidden)
set(CMAKE_CXX_VISIBILITY_PRESET hidden)
set(CMAKE_VISIBILITY_INLINES_HIDDEN ON)

add_subdirectory(whisper.cpp build-whisper)

add_library(shallowseek_whisper SHARED whisper_jni.cpp)

target_include_directories(shallowseek_whisper PRIVATE
    "${CMAKE_CURRENT_LIST_DIR}/whisper.cpp/include"
    "${CMAKE_CURRENT_LIST_DIR}/whisper.cpp/ggml/include"
)

target_link_libraries(shallowseek_whisper PRIVATE
    whisper
    android
    log
)

add_link_options("-Wl,-z,max-page-size=16384" "-Wl,-Bsymbolic")
