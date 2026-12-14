<div align="center">

<img src="app/src/main/res/mipmap-xxxhdpi/ic_launcher.png" alt="红果终端 Logo" width="112" height="112" />

# 红果终端 · 红果短剧手表版（hongguo-watch）

**安卓手表短剧与漫剧播放器 · 开源非官方客户端**

[![Release](https://img.shields.io/github/v/release/sanshuiiii1234/djw-hgzdxg-watch?label=Release&color=E85D4C)](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/sanshuiiii1234/djw-hgzdxg-watch/total?label=Downloads)](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84)](#设备要求)
[![License](https://img.shields.io/badge/License-GPL--3.0-blue)](LICENSE)

红果终端（hongguo-watch）是一款面向安卓手表与小屏 Android 设备的非官方红果短剧手表客户端，支持圆屏、方屏手表追剧、离线下载、弹幕、分集评论与账号历史续播。  
Lightweight short-drama player for Android watches and small-screen devices.

**[项目官网](https://jiabenguiyin.github.io/hongguo-watch/)** · **[红果终端 APK 下载（最新版）](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases/latest)** · [安装指南](docs/install.md) · [更新记录](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases) · [问题反馈](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/issues/new/choose)

</div>

---

> **关于本项目**
>
> 短剧屋是面向紫光展锐 W527 手表与同类小屏设备的红果短剧客户端，由本项目独立维护与发行。
> 客户端基于上游 [hongguo-watch](https://github.com/jiabenguiyin/hongguo-watch)（原作者：张の梦想，GPL-3.0）二次开发，
> 遵循 GPL-3.0，保留上游署名与许可声明；播放协议与签名实现参考 `hongguoTV` 等开源项目，来源逐条登记在
> [`third_party/`](third_party/)。
>
> - **短剧屋更新群：QQ 群 1139828358**（本项目的安装包只在这里和 GitHub Releases 发布）
> - 上游项目交流群：QQ 群 1130845653（由原作者维护）
>
> 两个群互相独立。短剧屋版本的问题请反馈到短剧屋群，不要向上游作者索要本版本。

---

## 手表看红果短剧：功能亮点

| 小屏追剧 | 播放体验 |
| --- | --- |
| 推荐 Banner 轮播、榜单、分类、搜索 | Media3 / IJK + FFmpeg 双内核 |
| 分集选择、长剧分段选集、自动下一集 | 软解 / 硬解选择、双击播停 |
| 库（收藏 / 观看历史）、断点续播 | 适应/铺满/拉伸、双指缩放与放大后拖动、横竖屏、防误触锁定 |
| 条件满足时自动接续下一季 | 0.75–2 倍速、长按临时 2x、进度 / 亮度 / 音量手势 |
| 圆屏与大圆角方屏适配 | 诊断反馈、后台驻留与回到上次页面 |
| 「我的」红果账号：扫码 / 手机号登录 | 查看云端观看历史与收藏，支持续播和打开详情 |
| 库页面管理收藏、历史与离线下载 | 详情页多选分集 / 全季下载，离线内容管理 |
| 显示设置：界面缩放、字体大小及安全边距 | 首页、库、我的统一圆角底栏 |
| 云端收藏夹管理、离线分集管理 | 只读时间轴弹幕、分集评论、每日使用时长限制 |

## 红果账号与本机记录

在「我的 → 红果账号」中可通过扫码或手机号登录，查看手机红果账号的云端观看历史与收藏，并从云端历史续播或打开收藏剧集详情。观看记录和收藏可按账号同步设置与云端同步；云端收藏夹支持查看与管理。请根据自身需求选择同步方式。

## 红果终端下载：安卓手表 APK 安装

打开 [最新正式发布页](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases/latest)，下载 **`hongguo-watch-*-universal.apk`**（同时含 `armeabi-v7a` + `arm64-v8a`，无需区分架构）。

支持 ADB 安装与同证书覆盖升级。有系统安装器的设备也可打开 APK 并按提示授权安装。Wear OS 无线安装步骤见 [安卓手表安装教程](docs/install.md)。

0.4.4 起的同证书安装包通常可覆盖升级。遇到签名冲突先查看 [安装指南](docs/install.md)，卸载会清除本地数据。当前测试发行签名的私钥公开，请只从本仓库 Releases 下载；详见 [安全说明](SECURITY.md)。

## 设备要求

- Android 7.0（API 24）或以上，支持 ARM32 / ARM64。
- 面向可以侧载 APK 的安卓手表及小屏设备；非独立 Wear OS 专用应用。
- 自动内核：手表 / 脆弱 SoC 优先 IJK + FFmpeg，其他设备默认 Media3。
- 默认清晰度请求上限 480p；支持手动选择 720p / 1080p。低内存脆弱设备可能限制有效请求上限，实际画质取决于片源。
- 不保证全部机型、封闭式手表系统或视频编码均可兼容。极低内存设备可能启动闪退；Android 4 等旧系统不在本仓正式版本支持范围内。

## 常见问题与交流

### 怎么更新红果终端？

2.10.6 起应用内恢复在线检查更新：设置 → 检查更新进入独立更新页，自动比对 GitHub Releases 最新版，可在应用内下载并安装（镜像优先、可后台下载、显示实时速度）。也可打开 [最新正式发布页](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/releases/latest) 下载完整 APK 覆盖升级。

### 安装后打不开或闪退怎么办？

确认系统为 Android 7.0+、设备支持 ARM APK，并检查剩余存储和运行内存。先重新下载完整安装包；部分设备需要卸载旧版本才能安装，卸载会清除本地历史、收藏、设置及离线内容。仍闪退请提供设备型号、系统版本、运行内存和软件版本。

有声无画、卡顿、封面异常？先查看 [常见问题](docs/install.md#常见问题)，再按 [兼容性测试指南](docs/compatibility.md) 提交设备与播放信息。上游项目交流群：QQ群 1130845653（原作者维护，与短剧屋版本无关；短剧屋更新群见文首）。

诊断事件留在本机。需要反馈时，可在设置中确认并手动上传至项目诊断服务，详情见 [诊断与隐私](docs/compatibility.md#诊断与隐私)。

## 开发

[![Android CI](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/actions/workflows/android-ci.yml/badge.svg?branch=main)](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/actions/workflows/android-ci.yml)

Kotlin · ViewBinding · RecyclerView · Media3 · IJKPlayer / FFmpeg · OkHttp · Coil · Room · DataStore

```sh
git clone https://github.com/sanshuiiii1234/djw-hgzdxg-watch.git
cd hongguo-watch
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

环境：JDK 17、Android SDK 34、Gradle 8.7（Wrapper）。Windows 使用 `gradlew.bat`。

[参与开发](CONTRIBUTING.md) · [签名与发布](signing/README.md) · [CI 构建记录](https://github.com/sanshuiiii1234/djw-hgzdxg-watch/actions)

## 开源与声明

本项目为独立开源项目，与红果短剧官方无隶属或授权关系。内容版权及商标归相应权利人所有，请遵守内容授权与平台条款。上游接口可能变化，不保证片源永久可用。

不提供后台连播或保活；跨季连播仅在同标题、连续季号、唯一可播候选成立时执行，只预取相关季元数据而非视频流。

本仓采用 [GPL-3.0](LICENSE) 许可，第三方组件保留各自许可。来源及归因：[hongguoTV](third_party/hongguoTV-NOTICE.md)、[IJKPlayer](third_party/IJKPLAYER-NOTICE.md)、[其他上游说明](third_party/SIGNING_V5.md)。另参考 [hongguo-drama](https://github.com/jackotom/hongguo-drama) 和 [Media3](https://github.com/androidx/media)。

## Star History

<a href="https://www.star-history.com/?repos=sanshuiiii1234%2Fdjw-hgzdxg-watch&amp;type=date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/chart?repos=sanshuiiii1234%2Fdjw-hgzdxg-watch&amp;type=date&amp;theme=dark">
    <img alt="红果终端的 GitHub Star 趋势" src="https://api.star-history.com/chart?repos=sanshuiiii1234%2Fdjw-hgzdxg-watch&amp;type=date">
  </picture>
</a>
