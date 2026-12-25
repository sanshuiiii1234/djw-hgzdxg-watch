# 原生库重建说明（IJK + FFmpeg 7.1 + bvc2 软解）

> 适用版本：v3.1.5-beta 起（v3.1.13-beta 后为当前形态）。仓库内的三个 so：
> `ijkplayer-java/src/main/jniLibs/arm64-v8a/libijkffmpeg.so`、`libijkplayer.so`、`libijksdl.so`
> 就是用本目录脚本重编出来的（旧版来自 ijkplayer 官方 aar，不含 bvc2）。
> 只有需要改原生解码逻辑时才要重建；改 Kotlin 代码不需要。

## 产物来源

| 产物 | 来源 |
|---|---|
| `libijkffmpeg.so` | FFmpeg 7.1 静态库全量 whole-archive 链接（含 `ff_bvc2_decoder`、`ff_vvc_parser`、`ff_hevc_parser`，**不含** `*_mediacodec` 解码器） |
| `libijksdl.so` | ijksdl + ijkj4a + ijkyuv |
| `libijkplayer.so` | ijkplayer + ijksoundtouch + `ijkcrash.c`（原生崩溃现场记录器） |

## 1. 源码

```bash
# ijkplayer 7.1 分支（ShikinChen fork）
git clone https://github.com/ShikinChen/ijkplayer-android.git /tmp/ijkff71
cd /tmp/ijkff71 && git checkout ijk0.8.8--ff7.1
git submodule update --init --recursive   # ijkyuv / ijksoundtouch

# FFmpeg 7.1（同样 ShikinChen fork，分支 ff7.1--ijk0.8.8）
git clone https://github.com/ShikinChen/FFmpeg.git /tmp/ffmpeg-bvc2-arm64-src
cd /tmp/ffmpeg-bvc2-arm64-src && git checkout ff7.1--ijk0.8.8
```

NDK 用 r27d，解压到 `/tmp/android-ndk-r27d`（脚本里写死这个路径，换路径请同步改
`build_ffmpeg_arm64.sh` 顶部与 `CMakeLists.txt`）。

## 2. 给 FFmpeg 打 bvc2 补丁

```bash
python3 /path/to/scripts/native-bvc2/apply_bvc2.py /tmp/ffmpeg-bvc2-arm64-src
```

`apply_bvc2.py` 把 librempeg / wxyzh/ffmpeg-bvc2 的 bvc2 支持（新增 `AV_CODEC_ID_BVC2`、
`bvc2` 解码器入口、`cbs_bvc2`、mov 的 `bvc2` tag 等）适配到 FFmpeg 7.1。
每处替换都有断言，对不上会直接失败，不会静默产出没有 bvc2 的库。

**已包含的关键决策（别改回去）：**

- `AV_CODEC_ID_BVC2` 必须放在视频编码枚举**末尾**（`AV_CODEC_ID_LEAD` 之后）。
- `codec_desc.c` 的描述符必须与枚举顺序一致地插在 `LEAD` 之后、按 id 升序；
  `avcodec_descriptor_get()` 是二分查找，乱序会返回 NULL 并在 `ff_decode_preinit` 崩
  （v3.1.10-beta 的 `pc=libijkffmpeg+0x1f6f00` 崩溃就是它）。
- **不要**在 `mov.c` 注册 `bv2C -> mov_read_glbl`。`bv2C` 盒不是 4 字节长度前缀的 NAL 列表，
  当 extradata 传进去会让 `vvc_decode_init` 报 `Invalid NAL unit size` 并打不开解码器
  （v3.1.11-beta 的现象）。bvc2 参数集在关键帧码流内带内读取，与 librempeg 行为一致。

## 3. 给 ijkplayer 打补丁

```bash
cd /tmp/ijkff71
git apply /path/to/scripts/native-bvc2/ijk.patch      # module.sh / ff_ffplay.c / ijkasync.c
cp /path/to/scripts/native-bvc2/ijkcrash.c ijkmedia/ijkplayer/android/ijkcrash.c
```

补丁内容：

- `config/module.sh`：开 GPLv3，启用 `vvc`、`bvc2` 解码器与 `vvc` parser（`hevc` parser 必须保留）。
- `ff_ffplay.c`：`stream_component_open()` 里原来无视 `mediacodec=0`，对 H264/HEVC/AV1 一律按名找
  `*_mediacodec`；在无 HEVC 硬解的手表上 `avcodec_open2` 失败、视频流永远打不开。
  改为仅当 `mediacodec_all_videos` / `mediacodec_avc` / `mediacodec_hevc` 显式打开时才优先硬解解码器。
- `ijkasync.c`：`av_fifo_write_from_cb()` 第 4 参数在 FFmpeg 7.1 是 `size_t*`，原代码传 `int*`，修正。
- `ijkcrash.c`：信号处理器（只在故障 PC 落在 ijk 库内时接管），把 PC/LR/SP/寄存器/模块基址写到
  `filesDir/ijk_crash.txt`，`PlayerDiagLog` 启动时并入导出日志（`ijk_crash|` 行）。
  排查崩溃用 `llvm-addr2line`/`llvm-objdump` 对这**未剥离**的 `out/libijkffmpeg.so` 反查。

## 4. 编译 FFmpeg

```bash
bash /path/to/scripts/native-bvc2/build_ffmpeg_arm64.sh
# 产物：/tmp/ffmpeg-bvc2-build/arm64/{include,lib}
```

脚本里 `--disable-decoder=av1_mediacodec,h264_mediacodec,hevc_mediacodec` 必须保留：
新编的 FFmpeg 若带上这些解码器，IJK 的软解路径会优先选中它们，无硬解设备不出帧。
同时脚本显式 `--enable-parser=hevc`——`hevc_mediacodec` 在 configure 里 `select` 了 `hevc_parser`，
禁用解码器会连带关掉 parser，缺 parser 时所有 HEVC 流会卡在 `avformat_find_stream_info`（v3.1.12-beta 事故）。
另注意 `mov.c` 里不要有 `bv2C` 注册（见上）。

## 5. 链接 ijk 三个 so

```bash
mkdir -p /tmp/bvc2-ijk-build/build && cd /tmp/bvc2-ijk-build/build
cmake .. -DCMAKE_TOOLCHAIN_FILE=/tmp/android-ndk-r27d/build/cmake/android.toolchain.cmake \
         -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28
cmake --build . -j"$(nproc)"
# 产物：/tmp/bvc2-ijk-build/build/out/libijk{ffmpeg,player,sdl}.so
```

把三个 so 复制到 `ijkplayer-java/src/main/jniLibs/arm64-v8a/`，然后 `./gradlew :app:assembleRelease`。
APK 内 so 的 sha256 应与 `build/out/` 一致：

```bash
unzip -p app/build/outputs/apk/release/app-release.apk lib/arm64-v8a/libijkffmpeg.so | sha256sum
```

## 6. 已知现状（2026-12-25）

- 已验证：arm64 手表上 bytevc1 1080p 软解正常；某剧 480p bytevc2 软解 1.5s 出首帧。
- 未解：另一部剧 480p bytevc2 等 10s 无首帧（`onPrepared` 已完成、`video size` 已拿到，
  但没有解码帧，FFmpeg 层错误被 IJK 消息刷屏淹没，v3.1.17-beta 才加上过滤）；
  此时会话停用 bvc2 并越级 1080p bytevc1 兜底，不影响观看。
- 下一步：拿 3.1.17 过滤后的 `ijk|` 原生日志定位该 VVC 流哪里不支持；改完走上面流程重编。
