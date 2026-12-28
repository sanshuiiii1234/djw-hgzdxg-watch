# 小圆屏首页适配（已并入 v3.2.0 正式版）

## 问题

小米圆屏手表等小尺寸设备在 `layout-round/activity_main.xml` 中，顶部品牌栏、常驻搜索框、首页导航、分类芯片和 50dp 底栏一起占用几乎全部屏幕高度。列表所在 `FrameLayout` 使用 `layout_height="0dp"` + `layout_weight="1"`，在约 233dp 高的圆屏上剩余高度接近或等于 0，导致：

- 首页列表内容看不到或只露出极窄一条；
- 列表区域无法点击、无法上下滑动；
- 顶部标签仍可点击，因此看起来只有“上面的标签”正常。

## 方案

新增 `ui/RoundHomeLayoutPolicy.kt`（纯逻辑，单测覆盖）与 `WatchUi.useCompactRoundHome()`。圆屏且屏幕高度 ≤ 320dp 时进入紧凑首页：

- 隐藏 `brandRow`（品牌和时钟）与常驻 `searchRow`，把“搜索”显示为首页顶部导航的第四个入口；
- 搜索页仍显示搜索输入框，列表可滚动；小圆屏上不显示搜索热度/品类芯片，优先保证搜索结果高度；
- 顶部导航压缩为 26dp 最小高度、10sp 文字、4dp 左右内边距、无额外间隔；
- 分类/榜单芯片压缩为约 26dp 高、10sp 文字；普通圆屏保持原尺寸；
- 底栏由圆屏的 50dp 降至 38dp，文字 9sp，避免底栏占用过多纵向空间；
- 搜索框高度 34dp，搜索按钮最小宽度 42dp、10sp 文字；
- 保持非圆屏、方屏、手机、大圆屏（>320dp）及原 beta 安装包行为不变；
- 切回首页或从设置页修改显示设置后重新应用显隐与尺寸，避免残留旧布局状态。

预计在 233dp 圆屏上，分类/榜单页列表可视高度约 70dp；192dp 圆屏约 40dp，均大于 0，可点击并可滑动。

## 验证

- `:app:testDebugUnitTest --tests RoundHomeLayoutPolicyTest --tests HomeNavPolicyTest --tests WatchDisplayGeometryTest` 通过；
- 全量 `:app:testDebugUnitTest`：780 项，772 项通过，8 项在线探测跳过，0 失败；
- `:app:assembleRelease` 成功；APK 18,448,187 字节，SHA-256 `a55d274be5efafbe30ae8ee5a8e93ebcf8e751f89ff150be7ef80dfa3a7a3b3e`；
- APK 版本 `3.1.2-beta / versionCode 183`，签名证书 SHA-256 `33b21e34d819882bc077d90fff825d0a59f7d7c5c2fee42b0fdb8665730d1760`，仅包含原正式版 IJK 库，不含 W527 实验 `libhg_bvc2.so`；
- 尚未在小圆屏真机上复测，需要用户安装 `v3.1.2-beta` 后确认首页列表可点击、可滑动、搜索入口可用及底栏无裁切。

## 分支与合并

原分支 `fix/round-screen-v311` 从正式版标签 `v3.1.1`（commit `bfeb250`）创建，版本 `v3.1.2-beta / 183`。2026-12-28 收到源码后，已零冲突并入主线 `v3.1.20-beta / 201`，融合发布为 **v3.2.0 / versionCode 202 正式版**（保留 ByteVC2 双线软解与 403 重试/切集越级）。
