cmake_minimum_required(VERSION 3.22)
project(ijk-bvc2 C CXX)

set(IJKROOT /tmp/ijkff71)
set(IJKMEDIA ${IJKROOT}/ijkmedia)
set(FFMPEG_OUT /tmp/ffmpeg-bvc2-build/arm64)
set(FFMPEG_INC ${FFMPEG_OUT}/include)
set(FFMPEG_LIB ${FFMPEG_OUT}/lib)

# ---- 1. libijkffmpeg.so : whole-archive FFmpeg 静态库 ----
file(GLOB FFMPEG_A ${FFMPEG_LIB}/*.a)
add_library(ijkffmpeg SHARED ${CMAKE_CURRENT_BINARY_DIR}/ijkffmpeg_stub.c)
file(WRITE ${CMAKE_CURRENT_BINARY_DIR}/ijkffmpeg_stub.c "int ijkffmpeg_bvc2_stub(void){return 0;}\n")
target_link_libraries(ijkffmpeg PRIVATE
        "-Wl,-Bsymbolic"
        "-Wl,--whole-archive"
        ${FFMPEG_A}
        "-Wl,--no-whole-archive"
        mediandk z m dl log android)
set_target_properties(ijkffmpeg PROPERTIES
        LIBRARY_OUTPUT_DIRECTORY ${CMAKE_CURRENT_BINARY_DIR}/out
        C_VISIBILITY_PRESET default)

# ---- 2. libijksdl.so : ijksdl + ijkj4a + ijkyuv ----
file(GLOB SDL_C
        ${IJKMEDIA}/ijksdl/*.c
        ${IJKMEDIA}/ijksdl/android/*.c
        ${IJKMEDIA}/ijksdl/dummy/*.c
        ${IJKMEDIA}/ijksdl/ffmpeg/*.c
        ${IJKMEDIA}/ijksdl/ffmpeg/abi_all/*.c
        ${IJKMEDIA}/ijksdl/gles2/*.c
        ${IJKMEDIA}/ijksdl/gles2/fsh/*.c
        ${IJKMEDIA}/ijksdl/gles2/vsh/*.c
        ${IJKMEDIA}/ijkj4a/j4a/*.c
        ${IJKMEDIA}/ijkj4a/j4a/class/android/media/*.c
        ${IJKMEDIA}/ijkj4a/j4a/class/android/os/*.c
        ${IJKMEDIA}/ijkj4a/j4a/class/java/nio/*.c
        ${IJKMEDIA}/ijkj4a/j4a/class/java/util/*.c
        ${IJKMEDIA}/ijkj4a/j4a/class/tv/danmaku/ijk/media/player/misc/*.c
        ${IJKMEDIA}/ijkj4a/j4a/class/tv/danmaku/ijk/media/player/*.c
        ${IJKMEDIA}/ijkj4a/j4au/class/android/media/*.c
        ${IJKMEDIA}/ijkj4a/j4au/class/java/nio/*.c
        )
file(GLOB YUV_CC ${IJKMEDIA}/ijkyuv/source/*.cc)
add_library(ijksdl SHARED ${SDL_C} ${YUV_CC})
target_include_directories(ijksdl PRIVATE
        ${FFMPEG_INC}
        ${IJKMEDIA}
        ${IJKMEDIA}/ijksdl
        ${IJKMEDIA}/ijkj4a
        ${IJKMEDIA}/ijkyuv/include)
target_link_libraries(ijksdl PRIVATE ijkffmpeg EGL GLESv2 OpenSLES android log z m dl)
set_target_properties(ijksdl PROPERTIES
        LIBRARY_OUTPUT_DIRECTORY ${CMAKE_CURRENT_BINARY_DIR}/out
        LINK_OPTIONS "-Wl,-z,max-page-size=16384")

# ---- 3. libijkplayer.so : ijkplayer + ijksoundtouch ----
file(GLOB PLAYER_C
        ${IJKMEDIA}/ijkplayer/*.c
        ${IJKMEDIA}/ijkplayer/android/*.c
        ${IJKMEDIA}/ijkplayer/android/pipeline/*.c
        ${IJKMEDIA}/ijkplayer/ijkavformat/*.c
        ${IJKMEDIA}/ijkplayer/ijkavutil/*.c
        ${IJKMEDIA}/ijkplayer/ijkavutil/*.cpp
        ${IJKMEDIA}/ijkplayer/pipeline/*.c
        ${IJKROOT}/ijkprof/android-ndk-profiler-dummy/jni/*.c
        )
file(GLOB ST_CPP
        ${IJKMEDIA}/ijksoundtouch/*.cpp
        ${IJKMEDIA}/ijksoundtouch/source/SoundTouch/*.cpp
        )
add_library(ijkplayer SHARED ${PLAYER_C} ${ST_CPP})
target_include_directories(ijkplayer PRIVATE
        ${FFMPEG_INC}
        ${IJKMEDIA}
        ${IJKMEDIA}/ijkplayer
        ${IJKMEDIA}/ijksdl
        ${IJKMEDIA}/ijkj4a
        ${IJKMEDIA}/ijksoundtouch
        ${IJKMEDIA}/ijksoundtouch/include)
target_compile_definitions(ijkplayer PRIVATE __STDC_CONSTANT_MACROS)
target_link_libraries(ijkplayer PRIVATE ijkffmpeg ijksdl jnigraphics android log z m dl)
set_target_properties(ijkplayer PROPERTIES
        LIBRARY_OUTPUT_DIRECTORY ${CMAKE_CURRENT_BINARY_DIR}/out
        LINK_OPTIONS "-Wl,-z,max-page-size=16384")
