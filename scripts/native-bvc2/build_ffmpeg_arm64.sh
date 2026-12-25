#!/usr/bin/env bash
# 用 NDK r27d 直接交叉编译打过 bvc2 补丁的 FFmpeg 7.1（arm64-v8a 静态库）
set -euo pipefail

NDK=/tmp/android-ndk-r27d
TC=$NDK/toolchains/llvm/prebuilt/linux-x86_64
SRC=/tmp/ffmpeg-bvc2-arm64-src
OUT=/tmp/ffmpeg-bvc2-build/arm64
MOD=/tmp/ijkff71/config/module.sh

mkdir -p "$OUT"
export PATH=$TC/bin:$PATH
export CC=$TC/bin/aarch64-linux-android28-clang
export CXX=$TC/bin/aarch64-linux-android28-clang++
export AR=$TC/bin/llvm-ar
export NM=$TC/bin/llvm-nm
export STRIP=$TC/bin/llvm-strip
export RANLIB=$TC/bin/llvm-ranlib
export SYSROOT=$TC/sysroot

# 复用 ijkplayer 的模块配置
source "$MOD"

FF_CFG_FLAGS="$COMMON_FF_CFG_FLAGS"
# 与旧版 libijkffmpeg 对齐：不编 FFmpeg 自带的 *_mediacodec 解码器。
# 否则 IJK 的软解路径 (stream_component_open) 会优先按名选中 hevc_mediacodec，
# 在本机无 HEVC 硬解的手表上出不了帧（v3.1.11 起的 1080p 首帧超时即此因）。
FF_CFG_FLAGS="$FF_CFG_FLAGS --prefix=$OUT"
FF_CFG_FLAGS="$FF_CFG_FLAGS --disable-decoder=av1_mediacodec,h264_mediacodec,hevc_mediacodec"
# 禁用 hevc_mediacodec 会连带关掉 hevc_parser（configure 里 select="hevc_parser"），
# 缺 parser 会让 avformat_find_stream_info 打不开 HEVC，所有 bytevc1 流卡在 prepare。必须显式打开。
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-parser=hevc"
FF_CFG_FLAGS="$FF_CFG_FLAGS --cc=$CC"
FF_CFG_FLAGS="$FF_CFG_FLAGS --cxx=$CXX"
FF_CFG_FLAGS="$FF_CFG_FLAGS --nm=$NM"
FF_CFG_FLAGS="$FF_CFG_FLAGS --ar=$AR"
FF_CFG_FLAGS="$FF_CFG_FLAGS --strip=$STRIP"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-cross-compile"
FF_CFG_FLAGS="$FF_CFG_FLAGS --target-os=android"
FF_CFG_FLAGS="$FF_CFG_FLAGS --arch=aarch64"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-neon"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-pic"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-pthreads"
FF_CFG_FLAGS="$FF_CFG_FLAGS --disable-vulkan"
FF_CFG_FLAGS="$FF_CFG_FLAGS --disable-shared"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-static"
FF_CFG_FLAGS="$FF_CFG_FLAGS --disable-doc"
FF_CFG_FLAGS="$FF_CFG_FLAGS --sysroot=$SYSROOT"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-asm"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-inline-asm"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-small"
FF_CFG_FLAGS="$FF_CFG_FLAGS --enable-optimizations"
FF_CFG_FLAGS="$FF_CFG_FLAGS --disable-debug"

CFLAGS="-O3 -Wall -pipe -std=c99 -ffast-math -fstrict-aliasing -Wno-psabi -Wa,--noexecstack -DANDROID -DNDEBUG -D__ANDROID_API__=28"

cd "$SRC"
if [ -f config.h ]; then make distclean >/dev/null 2>&1 || true; fi
./configure $FF_CFG_FLAGS --extra-cflags="$CFLAGS" --extra-ldflags="-lm"
make -j"$(nproc)"
make install
mkdir -p "$OUT/include/libffmpeg"
cp -f config.h "$OUT/include/libffmpeg/config.h"
echo "FFMPEG_BVC2_BUILD_OK"
