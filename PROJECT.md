# 短剧屋手表 App · 项目资料与方案总览（共享权威文档）

> **这是两个 WorkBuddy 共享的唯一权威资料源。** 任何资料/方案/数据的变更，都必须 commit + push 到 `main`，对方 pull 后生效。**禁止把改动只留在本地**（详见 `HANDOFF.md` 的同步铁律）。
>
> 最后整理：2026-12-30 · **最新正式版 v3.2.4（versionCode 206）**：修复观看进度偶发回第一集——云端历史缺 `vid_index`（集号解析为 0）或分集 ID 失效时不再覆盖本地有效进度；合并策略改为有效进度优先，10 分钟内视为跨设备并发取最长进度，明显更晚的写入才按最新时间认可重看回退；详情页续播补集号兜底。

---

## 1. 项目基线

| 项 | 值 |
|---|---|
| 协作仓库 | `sanshuiiii1234/djw-hgzdxg-watch`（远端名 `mine`） |
| 唯一协作分支 | `main` |
| 应用名 / 定位 | 短剧屋（红果短剧手表版，非官方开源客户端） |
| 应用包名 | `com.duanjuwu.watch` |
| 源码包 | `com.duanjuwu.watch`（2026-12-14 由 `com.hongguo.watch` 迁移，`namespace` 与 `applicationId` 已统一） |
| 当前版本 | 正式版 **v3.1.1 / versionCode 182（Release 496911429，prerelease=false，`releases/latest` 指向它）**（应用内历史版本与 GitHub Releases 对齐：只展示仍可下载的正式版与里程碑版本，已下架版本不再展示也不再提供回退；GitHub 已同步清理 89 个已下架标签，仅留 29 个可下载版本标签）；此前正式版 **v3.1.0 / versionCode 181（Release 496902282，prerelease=false）**（播放页新增「定时停止」：自选时长或集数，到点自动暂停/播完当前集即停、保存进度并提示；倒计时胶囊随控件层显隐；面板与新增控件通透玻璃适配）；此前正式版 **v3.0.0 / versionCode 178（Release 495976826，prerelease=false）**（汇总 v2.31.0-beta~v2.38.3-beta：Agent 智能推荐——Agnes 内置通道（平台中转，Key 不落客户端）开箱即用、智谱/腾讯混元/OpenRouter/SiliconFlow/ModelScope/DeepSeek 等免费预设与「使用自己的 API」、按用户输入偏好深度分析与推荐、首页与刷剧实时召回并按 3 部感兴趣 : 1 部默认推荐混排、运行状态/测试连接/推荐理由/最近推荐 10 部可见可核验、方案与 Key 绑定、画像文本审核修改保留；Agent 页简洁化并全玻璃化；通透 UI 修复——启动首帧同步玻璃风格消除黄色实心/圆角先方后圆、玻璃胶囊自动继承原生圆角、修复 SDK 28 `GradientDrawable.getCornerRadii` 启动崩溃）；此前预发布 v2.38.3-beta/177（启动崩溃修复）、v2.38.2-beta/176（胶囊圆角继承+首帧预热）、v2.38.1-beta/175（Agent 页通透全覆盖）、v2.38.0-beta/174（实时偏好召回+3:1混排+玻璃修复）、v2.37.0-beta/173（用户偏好深度分析）、v2.36.2-beta/172（画像修改保留）、v2.36.1-beta/171（通透底栏修复）、v2.36.0-beta/170（方案绑定与画像审核）、v2.35.0-beta/169（Agent 可见可核验）、v2.34.0-beta/168（多免费预设与自定义 API）、v2.33.0-beta/167（内置通道开箱即用）、v2.32.x-beta（中转方案与清理硬编码）、v2.31.x-beta（Agnes 接入）；此前正式版 **v2.30.0 / 161**（汇总 v2.29.0-beta~v2.29.7-beta：新剧预约、平板播放全屏与转场修复、gh-proxy.org 镜像、启动失败诊断页与偏好损坏自愈、非 Wear OS 手表启动崩溃修复）；此前正式版 v2.28.0 / 151、v2.27.0 / 139、v2.26.0 / 131、v2.25.1 / 124、v2.25.0 / 123、v2.24.1 / 114、v2.24.0 / 113、v2.23.0 / 112、v2.12.0 / 56 |
| 当前正式版 | **v3.2.4 / versionCode 206**（2026-12-30）：修复观看进度偶发回第一集——云端历史结合最新时间与最长有效进度合并（10 分钟窗口内取最长进度、更晚写入才认可重看回退、缺集号无效行不覆盖），上传/去重忽略无效行，详情页续播补集号兜底；保留 v3.2.3 全部能力（moov 时长探测容错、小圆屏首页适配、ByteVC2 双线软解、401/403/429 换签名重试、切集自动越级） |
| 上游项目 | `jiabenguiyin/hongguo-watch`（原作者 张の梦想，GPL-3.0）；独立化计划见 `docs/independence/README.md` |
| 短剧屋更新群 | QQ 1139828358（本分支安装包只在此 + GitHub Releases 发布） |
| 上游交流群 | QQ 1130845653（原作者维护，与短剧屋无关） |
| 技术栈 | Kotlin · ViewBinding · RecyclerView · Media3 · IJKPlayer/FFmpeg · OkHttp · Coil · Room · DataStore |
| 构建环境 | JDK 17 · Android SDK 34 · Gradle 8.7 (Wrapper)；`compileSdk 34` / `minSdk 24` / `targetSdk 34` |

⚠️ **推错仓库陷阱**：远端 `origin` = `jiabenguiyin/hongguo-watch`（v0.7.1，旧包名 `com.hongguo.watch`）是上游另一条线，**永不推送**。协作仓库叫 `mine`，本地 `main` 的 upstream 已指向 `mine/main`。

---

## 2. 功能方案全景

### 2.1 在线更新系统（重点定制）
- **检查**：设置 → 检查更新 → 解析 GitHub Releases 最新版（`data/RemoteUpdate.kt`），比当前新则提示；启动每天静默检查一次，「我的」页出现入口，不打断观看；连不上服务回退本地 APK 扫描。
  - ⚠️ **检查请求必须镜像优先**：`api.github.com` 国内手表直连必超时（曾导致「连不上更新服务」）。`API_MIRRORS` 用 `gh-proxy.com`（实测可代理 API 与 /releases 列表）；`ghfast.top`/`ghproxy.net` 只支持下载路径、对 API 返回 403，不可用于检查。`fetchLatestTag` 的 302 兜底同样走镜像。
- **beta 通道（2.11.5-beta 起）**：`checkLatest(includePrerelease)` 两个入口分开——用户主动「检查更新」传 `true`，拉 `/releases` 列表并纳入 `prerelease` 版本（更新页标注「测试版」+ 稳定性提示）；启动静默检查传 `false`，仍走 `releases/latest` 只认正式版。**beta 永不主动弹窗**，只在主动检查时出现。挑选逻辑抽为 `pickBestRelease(json, includePrerelease)` 纯函数，由 `app/src/test/.../RemoteUpdateTest.kt` 覆盖（draft 跳过、同版本正式版优先、静默过滤 beta）。
- **布局三选一（2.25.2-beta；瀑布流阶梯 2.25.3-beta）**：`data/LibraryLayoutStyle`（LIST / GRID / WATERFALL）+ 设置新键 `library_layout_style`（兼容旧布尔键 `library_layout_classic`：无新键时 true→LIST、false→WATERFALL）；个性化页「个性化显示」改为「瀑布流 / 宫格 / 列表」三选一。**宫格=严格对齐**：`SeriesListAdapter.posterUniformHeightDp` 统一封面高度（2 列 150dp / 3 列 178dp / 4 列 205dp），标题固定预留两行、副标题缺席保留空位，卡片等高且行列对齐；**瀑布流=阶梯排列**：`data/WaterfallStagger` 按海报在列表中的序号（`posterOrdinal`，跳过 banner/标题通栏行）走四档高度 144/168/192/216dp（步进 24dp），8 项阶梯周期 0,3,1,2,2,1,3,0——两列时偶数列（左列）逐张升高、奇数列（右列）逐张降低，反向错落成台阶，不再按剧集 id 随机分档导致两列齐平；标题/副标题占位同样固定，卡片总高只随封面阶梯变化。**首页从 2.25.4-beta 起也跟随三选一**（`homePosterLayout()` 直接复用 `libraryPosterLayout()`）：瀑布流用双列 `flowSpan` 阶梯，宫格沿用设备列数 `homeSpan`（大屏 4 / 标准 3 / 手表 2）等高对齐；此前首页只区分列表/宫格，选瀑布流仍显示对齐宫格（用户反馈「没变化」）。**瀑布流通栏与续页（2.25.5-beta）**：StaggeredGridLayoutManager 里非海报行（Banner 大横向长卡片、栏目标题、加载页脚）在 `SeriesListAdapter.onBindViewHolder` 显式 `isFullSpan=true`，不再被挤成单列窄卡；`maybeLoadMoreFeed` 改走 `lastVisibleItemPosition()` 兼容 StaggeredGrid（此前只认 `LinearLayoutManager`，瀑布流下直接 return 导致滑到底不加载更多）；首页快照恢复/滚离顶部判断也改为兼容 StaggeredGrid 的 `firstVisibleItemPosition()`。
- **应用图标镂空（2.25.6-beta）**：`mipmap-anydpi-v26/ic_launcher(_round).xml` 的 `<background>` 改为 `@android:color/transparent`（此前为深色渐变底板 `hg_icon_background`），只保留金色播放环前景，背景与三角中心全部透明；`hg_icon_foreground` 各密度重绘，播放环整体放大 1.15 倍（432 画布 glyph 200×198 → 230×228px，仍居中于原视觉中心）；旧版 `mipmap-*/ic_launcher(_round).png` 同步重绘为透明背景；应用内启动页与界面不变。**2.25.7-beta 修正**：真机桌面把自适应图标的透明背景仍渲染成黑色圆底（用户反馈「我想要的是 p3 那种透出背景的镂空」），已移除 `mipmap-anydpi-v26/ic_launcher(_round).xml`（不再走自适应图标），改由各密度透明 PNG 直接作为应用图标；PNG 中播放环占画布约 80%（192 档 glyph 153×152px，保持原视觉中心偏移），桌面直接绘制出「只有金色播放环、内外都透出壁纸」的镂空剪影。 **2.26.1-beta 修正**：手机（红魔 11 Pro+，2.26.0）仍显示黑底金属框图标——该手机桌面把「无自适应图标」的 App 按旧式图标处理，自动套黑色底板+银色边框并缩小图案；现新增 `mipmap-sw280dp-anydpi-v26/ic_launcher(_round).xml`（自适应图标，背景仍透明，前景 `hg_icon_foreground`），最小宽度 ≥280dp 的手机走自适应图标、<280dp 的手表继续走透明 PNG，互不影响。**2.26.2-beta 回退**：用户要求回退到专项处理手机图标之前，已移除 `mipmap-sw280dp-anydpi-v26` 自适应图标，图标资源恢复为 v2.26.0 的透明 PNG 方案。
- **更新通道控件（2.24.9-beta，2.25.1 严格隔离）**：更新页顶部新增「正式版 / 测试版」二选一控件，选择存 SharedPreferences（`RemoteUpdate.Channel` / `channel()` / `setChannel()`）。`checkLatest(channel)` 按通道严格隔离：**正式版通道**只查正式版（`releases/latest`，过滤掉任何 beta/rc）；**测试版通道**只查预发布版（从 `/releases` 列表里只挑 pre-release，没有就显示已是最新测试版，绝不回落正式版）。判定同时看 GitHub `prerelease` 标记与版本名 `-beta/-rc/-alpha` 后缀（防历史漏标）。启动静默检查与首页「发现新版本」卡片、设置页检查同样按所选通道执行；切换通道会清掉旧通道的 pending 提示。默认通道按安装包类型：`*-beta`/`*-rc` 包默认测试版，正式包默认正式版。
- **独立更新页**：`ui/UpdateActivity.kt` + `res/layout/activity_update.xml`，检查/下载/安装全流程在页面内，继承 `WatchDisplayActivity` 复用 `PageAnim` 自绘转场。
- **下载器**：`data/UpdateApkInstaller.kt`，镜像 + GitHub 直连**并发竞速**（2.21.2-beta 起）——全部候选同时起跑，谁先读到第一块响应体谁中选（`data/DownloadRace.kt` 纯 CAS 逻辑 + 单测），其余线路立刻取消连接；中选线路中途失败则用剩余未失败线路再竞一轮。连接超时 6s、读超时 12s（原 15s/60s，避免卡在「线路 1/4」等满一分钟）；显示「线路 n/m」；600ms 节流速率采样 + 轻度平滑（`formatSpeed`）；下载前校验 size + SHA-256；循环内进度最高 99%，校验通过才置 100。**进度语义（2.12.5-beta 修正）**：换线路时进度与速度诚实归零、重新累计，**不做"只增不减"**——旧 `maxOf` 保护会让进度卡在历史最高值，出现「100% 却仍在连接线路 3/4、速度还在变」的假象。规则抽为 `data/DownloadProgressRules.kt` 纯函数并单测覆盖。
- **后台保活**：`data/UpdateDownloadManager.kt`（应用级 StateFlow）、`data/UpdateDownloadService.kt`（前台服务 + 通知），切页/返回/锁屏不中断，重进自动恢复进度，通知栏显示百分比/速度/线路并可取消。**取消语义（2.12.5-beta 修正）**：每轮下载持有**独立取消标志**（`activeCancel`）+ 自增 `runSeq` 轮次隔离；`cancel()` 置标志并 `UpdateApkInstaller.abortActiveDownload()` 断开底层连接，旧协程秒退、回调/结果凭 `isCurrentRun` 丢弃，杜绝"取消后旧任务续跑、再点又起第二个协程抢写 `.part`"。
- **更新页信息**：更新内容、包大小、实时下载速度、金色对勾「已是最新」提示；进度大号高对比数字。

### 2.2 多端适配（单 APK）
- `ui/DeviceForm.kt` / `WatchUi.kt` / `WatchDisplayActivity.kt` / `WearAmbient.kt`：一套 APK 适配圆屏表、方屏手表、普通手机、平板、WearOS。
- 手机竖屏内容居中限宽、字号触控放大、跟随系统旋转；手表锁竖屏；160–192dp 超小圆表收紧间距；WearOS 手势条避让 + AOD 息屏暂停播放。
- 自动内核：手表/脆弱 SoC 优先 IJK+FFmpeg，其他设备默认 Media3。
- **设备与屏幕形状板块**（`ui/DeviceInfo.kt` / `ui/DeviceActivity.kt`，2.12.4-beta 起合并）：`DeviceInfo.collect()` 只读平台 API 汇总设备与系统信息——形态走 `DeviceFormDetector`，系统走 `hasSystemFeature(type.watch)` + `UI_MODE_TYPE_WATCH` + `Build.VERSION.RELEASE`，分类纯函数 `classifyDevice/classifyOs/sdkCodename` 可 JVM 单测。设置主页「显示与交互」分区下新增「设备与屏幕形状」独立入口（`deviceShapeButton`），与「字体与亮度」平级。设备页 = 设备检测 + 屏幕形状合并板块：顶部自动识别结论；两层胶囊（手机/手表/其他 + Android/WearOS/其他）默认落在检测结果上，手动切换持久化到 `DeviceSelection`（SharedPreferences `device_selection`）；第三层「屏幕形状」胶囊（自动/圆形/方形）写回 `WatchDisplaySettings.shape` 即时保存生效；下方展示品牌/型号/硬件/架构/屏幕/系统版本/API 等级等详情。检测只读、失败回落「未知」，不申请额外权限。
  - ⚠️ **形态归口**：屏幕形状只在设备页改；`DisplaySettingsActivity`（字体与亮度）不再展示形状胶囊，其 `current.shape = initial.shape` 仅透传保留，"恢复默认"用 `WatchDisplaySettings().copy(shape = current.shape)` 避免覆盖设备页设置；设置主页 `displaySettingsStatus` 的默认判断也已去掉 shape。改这块务必三处一起看。

### 2.2·B 多套 UI 按设备自动切换（v2.19.0-beta 起）
- **UiVariant 档位**（`ui/UiVariant.kt`）：把「系统 / 设备 / 屏幕」归一成五档 `WEAR / ROUND / COMPACT / EXPANDED / STANDARD`，纯函数 `from()` 供 JVM 单测。优先级与 Android 资源限定符一致：WearOS/uiMode > 圆屏 > 紧凑小方屏 > 大屏 > 标准。
- **多套同名 layout**：主界面 `activity_main`、设置页 `activity_settings` 除默认 `layout/` 外，另有 `layout-round/`（圆屏：更强四角避让 `ui_round_corner_guard`、更大头像、加高底栏）、`layout-sw600dp/`（大屏：宽松留白、加高底栏、更大头像）。同名资源 id 不变，ViewBinding 无需改；各套靠脚本从默认派生、只用 `@+id` 集合校验保证一致（66 + 47 个 id）。
- **尺寸档位**：`values/dimens.xml` 基线 + `values-w192dp`（超小圆表）/`values-w240dp`（240–360dp 中等方表，本次新增）/`values-sw360dp`（手机）/`values-sw600dp`（平板）；圆屏新增专属 `ui_round_*` dimens（基础目录有默认声明，避免 MissingDefaultResource lint 错误）。
- **列数自适应**：首页海报 `homePosterSpan`、瀑布 `waterfallSpan` 按档位取值（大屏 4/3，标准 3/2，手表·圆屏 2/2），替换原硬编码常量。
- **关键修复**：`WatchDisplaySettings.withDisplayResources` 原来用空 `Configuration()`，手动缩放后会丢失 round/uiMode/orientation，导致档位与资源选择错乱；改为从当前 configuration 派生。
- ⚠️ 资源限定符优先级：`sw`/`w` 高于 `round` 高于 `uiMode`。圆形 WearOS 表会被 `layout-round` 承接（`round` > `uiMode`），方形 WearOS 走默认布局。

### 2.2·D 应用内公告 / 站内通知（v2.24.0 起）
- **目的**：在不发 APK 的前提下向用户下发通知（新版本提示、活动告知）。以后改公告内容只需 push `notice.json`，App 冷启动拉到即生效。
- **数据源**：仓库根目录 `notice.json`（`{"notices":[{id,title,body,min_app_version,action,action_url}]}`），raw.githubusercontent.com 读取，镜像（gh-proxy/ghfast）优先 + 直连兜底（`data/AppNotice.kt`，与更新检查同一可达策略）。`id` 唯一用于已读去重；`min_app_version` 表示「当前版本低于它才显示」（升级提示），留空则所有版本显示（活动公告）；`action` = none/update/link 决定主按钮。
- **展示**：`ui/NoticePresenter.kt`——首页冷启动 `firstResume` 拉一次，有未读且符合版本门控的公告就弹窗（延后 900ms 错开开屏/时间锁），点「我知道了」后由 `SettingsStore.markNoticeSeen(id)` 落盘去重（逗号分隔 id 集合）；设置页新增「站内消息」入口（三套 layout 均已加），点开列全部公告可回看历史。`update` 按钮跳 `UpdateActivity`，`link` 按钮打开 `action_url`。
- **下发流程**：改 `notice.json` → `bash scripts/publish_notice.sh "说明"`（校验 JSON + commit + push `mine main`）。**老版本（v2.10.5 等）没有本模块，收不到；用户须先升到 v2.24.0+**；这一点与「v2.10.5 无法推更新」同理，是客户端能力限制。
- **弹窗 UI 适配**（2.24.1 修复）：冷启动通知、站内消息列表、公告详情三类弹窗统一走 `WatchAlertDialogs.show()`（此前用裸 `AlertDialog.show()` 绕过了全局玻璃机制，导致玻璃风格下弹窗仍是黑底 + 金黄按钮）。玻璃风格：window 透明、挂玻璃背景、文字与按钮白色半透明；原生风格：深色实底。入口函数签名从 `Context` 收紧为 `Activity`（玻璃机制需要 Activity）。
- **单测**：`AppNoticeTest` 6 条（镜像顺序、版本门控、已读去重、JSON/顶层数组解析）；选择逻辑 `pickCurrent` 为纯函数。

### 2.2·C 个性化外观与全局玻璃（v2.21.0-beta 起）
- **入口**：设置 → 显示与交互 → 「个性化」（`PersonalizationActivity`），选相册照片 / 恢复纯黑 / 前景玻璃开关 / 实时渲染开关。三套设置页 layout（默认、round、sw600dp）均已加该入口。
- **照片本地化**（`ui/PersonalBackground.kt`）：`OpenDocument("image/*")` 选图 → 按最长边 1600px 算 `inSampleSize`（纯函数 `sampleSize`）→ 压缩 JPEG(82) 原子写入 `filesDir/personal_bg.jpg`，避免 content URI 重启失效；存本地绝对路径于 DataStore（`personal_bg_path`，空串=未启用）。
- **全局注入**（`WatchDisplayActivity.onContentChanged` + `onResume`）：15 个页面全继承该基类，一处覆盖全局。`PersonalBackgroundLayer.install` 把照片铺到 **`android.R.id.content` 内容容器**（`PhotoBackdropDrawable`：centerCrop + 上/下深中间浅的暗色 scrim，保证白字/金标可读），并把页面根布局背景临时置透明（原背景 WeakHashMap 保存、关闭时还原）；从个性化页返回时 `onResume` 即时刷新。
  - ⚠️ v2.21.1-beta 修复：原先铺在 window 背景上，被页面根布局自带的不透明 `@color/bg`、`PageAnim.ensureOpaque` 给 content 容器填的 `@color/bg`、以及 `mineContent` 的不透明底三层盖住，导致「已启用照片背景」但页面仍纯黑。改铺 content 层 + 根布局置透明 + 去掉 `mineContent` 底色后照片真正显示；转场位移的是 content，所以照片会随整页一起动。
- **玻璃前景描边字**（`ui/GlassForeground.kt`）：有照片且开关开时，递归视图树给 TextView 叠 `setShadowLayer` 暗描边（跳过 EditText），原始 shadow 记 WeakHashMap 可幂等还原/关闭；半径/颜色为纯函数（`strokeRadiusPx`/`strokeColor`）并单测。纯黑背景自动停用。
- **实时渲染开关**：`PersonalGlassMode.liveEnabled` 由 DataStore 注入，`LiquidGlassDrawable.animationsEnabled` 改为 `PageAnim.transitionsEnabled && liveEnabled`——实时流光可独立关闭，仍受「过渡效果」总开关约束。
- **存储键**（data/SettingsStore.kt）：`personal_bg_path` / `personal_glass_foreground`(默认开) / `personal_live_glass`(默认开)。
- ⚠️ 性能：照片背景 + 描边遍历对弱手表有成本；实时流光可在个性化页单独关，关掉即静态玻璃。描边只作用于 TextView，不改布局结构。
- **进程级外观缓存**（`ui/PersonalLookCache.kt`，2.22.2-beta）：Application 启动时 `warm()` 读一次 DataStore（风格 / 照片路径 / 描边 / 流光）并解码照片；各页面 `WatchDisplayActivity.applyPersonalLook()` 改为**同步读缓存**，首帧就带照片背景与玻璃，缓存未就绪才退回异步兜底。个性化页改风格/选图/清除后直接 `update()` / `invalidate()`，返回上一页即时生效。
  - ⚠️ 修复的问题：旧实现每页 onCreate/onResume 都起协程读盘 + 解码 1600px 照片，转场动画已开始才挂上背景，录屏里表现为「新页面先黑 8~12 帧、卡片是深色不透明，随后照片与玻璃突然出现」。
- **玻璃性能重做**（`ui/GlassTicker.kt` + `LiquidGlassDrawable` 改造，2.22.2-beta）：
  - 全局**一个** Choreographer 回调驱动所有玻璃卡片，共享相位，限约 20fps；同屏最多 `MAX_ANIMATED=4` 张参与流光，其余保持静态玻璃。
  - 静态层（底色渐变 + 顶部柔光 + 边缘描边）在 bounds 变化时画一次存成 Bitmap，逐帧只 `drawBitmap`；只有流光带与漂移光斑逐帧。
  - **场景闸门**：页面转场（`PageAnim.animate`）、首页列表滑动（`RecyclerView.OnScrollListener`）、应用退后台（`onPause`）期间 `GlassTicker.hold()` 暂停逐帧，结束后自动恢复。
  - 照片背景同样整块预渲染成 Bitmap（`PhotoBackdropDrawable`），不再逐帧重算 centerCrop 矩阵与 scrim。
  - 实时流光仍可在个性化页单独关闭；「过渡效果」总开关照旧约束。
- **首页上下留白收紧**（`WatchUi.applySafePadding` / `applyBarInsets`，2.22.2-beta）：`topScale` / `bottomScale` 现在**同时**作用于 `barVerticalInset` 的自动下限（13% 短边 / 30% 圆角半径）与假想圆角半径；首页传 0.5 / 0.55。旧版只缩放 `preferred.top`，会被自动下限顶回原位，等于没改。仅在系统未上报真实圆角时启用，真实圆角 / 圆屏一律严格按几何来。
- **玻璃前景拆分 + 覆盖补齐**（2.22.3-beta）：
  - `GlassForeground` 拆成两个独立开关：**磨砂白化** `applyFrosted`（切到玻璃风格即生效，**不再要求必须选照片**）与**描边** `apply`（仍由「玻璃描边字」开关 + 是否有照片决定）。白化把 TextView 文字、compound 图标、ImageView 矢量图标统一换成白色半透明，alpha 由原色明度映射到 0.60~0.95 保留层级（纯函数 `frostedColor`）；位图 ImageView（Coil 封面/头像）跳过，避免被染白；RecyclerView 额外挂 child-attach 监听，滚出来的新行同样补色。跳过 EditText。
  - 我的页「收藏 / 历史 / 离线」胶囊（`mineGridRow`，原纯黑 `#141416`）与库页分段条（`librarySegmentRow`）补挂玻璃。
  - 播放页所有弹出面板（`qualitySheet` / `speedSheet` / `moreSheet` / `aspectSheet` / `episodesSheet` / `commentsSheet`）补挂玻璃，`sheetScrim` 遮罩在玻璃风格下由 `0x99` 减淡到 `0x66`，让面板真正透出画面。
  - 刷剧切剧双圈修复：封面遮罩 `swipeCoverSpinner` 在场时 `loadingBox` 自动让位（`showLoading` 直接 GONE、延时任务不再顶起、遮罩淡出后若仍在缓冲再交还），保证屏幕正中只有一个圈。
- **封面白屏回归修复 + 全局玻璃补齐**（2.22.4-beta）：`GlassForeground.applyFrostedImage` 之前对所有非 `BitmapDrawable` 的 ImageView 挂白色 tint——Coil 加载中的封面是 shape 占位图，被染白后即使换成位图 tint 仍在 View 上，导致首页封面/推荐位纯白（看似「加载不出来」）。改为只对矢量图标（`VectorDrawable` 及常见包裹层）染色，封面/头像/占位一律跳过。玻璃覆盖从只匹配 `bg_setting_block` 扩到 `bg_panel` / `bg_stat_tile` / `bg_qr_panel`（账号页统计块、更新页版本卡、二维码面板），确认弹窗 `WatchAlertDialogs` 在玻璃风格下 window 背景置透明 + decorView 挂玻璃，原生风格还原实底。
- **强调色保留 + 弹窗玻璃真覆盖**（2.22.5-beta）：`frostedColor` 之前把所有文字 RGB 抹成纯白，导致金黄强调色（#FFC93C）图标/文字变灰白半透明很违和；现按色度判定——有色相的强调色保留原 RGB、只按强度调 alpha，中性黑白灰才映射白半透明；底栏选中态金色 compound 图标改为跟随文字原色，不再恒染白。弹窗玻璃 2.22.4 未生效是因 MaterialComponents 内容容器自带实色背景盖住 decorView 玻璃，改为 show 后 post 里递归清掉内部容器实色背景（只动 ViewGroup、不动叶子/行 selector），玻璃才真正透出。
- **照片背景即时生效**（2.22.6-beta）：原生切玻璃后背景要杀进程重启才出现——旧实现 `importPhoto` 先 `invalidate()`，`saveAndFinish` 再从空 `snapshot()` 读回 path="" / bitmap=null 写进缓存，返回页面 `hasPhoto=false` 不铺。改为个性化页持有真实解码的 `currentBitmap` / `currentPath`，选图/切风格/保存各处直接用它 `update` 缓存（不再经 snapshot 兜圈、不再 invalidate）；`PersonalLookCache.snapshot()` 的 bitmap 改用快照自身 style 判断（`glassEnabledFor(s)`），避免全局 style 未同步时把刚写入的照片吞成 null；原生风格期间也持有已解码照片，切玻璃即时铺出、无需重复解码。
- **播放页控件玻璃 + 照片背景兜底**（2.22.7-beta）：播放页顶栏/中区/底栏的圆角与圆形按钮逐个按各自原背景挂玻璃（黄色 accent 按钮与视频遮罩、侧边 meter 刻意不染）；照片背景再加一道自愈保险——`Snapshot.wantsPhoto`（玻璃风格 + path 非空）为真但 bitmap 为 null 时，`applyLookSnapshot` 同步调 `PersonalLookCache.ensureBitmap` 补解码并回填，任何缓存/时序不一致都能首帧铺上照片，不再纯黑。新增 3 条 Snapshot 纯逻辑单测。
- **金黄改半透明灰 + 弹窗与选项块玻璃补齐**（2.22.8-beta）：用户纠偏——金黄强调色在磨砂玻璃上太扎眼，要的是「半透明灰」而非保留色相。`GlassForeground.frostedColor` 改为按感知亮度把金黄映射到 `[0x96,0xC4]` 中性灰、alpha 上限 `0xE6`，compound 图标跟随文字一起变灰（推翻 2.22.5 的保留色相）。设置页字体大小/解码方式/画质/播放线路等 `setSingleChoiceItems` 弹窗仍实心黑的根因：`clearOpaquePanelBackgrounds` 只清 `ColorDrawable`，而 MaterialComponents 内容面板来自 `?attr/colorBackground`（`GradientDrawable`/`InsetDrawable`/`LayerDrawable`）漏清；改用 `opaquePanelAlpha` 递归拆包裹层判定任意实色填充。播放页选集格/清晰度档/倍速档/画面档/更多行的金黄/深灰实心 selector 用 `applyGlassChips`+`backgroundTintList` 改成半透明灰玻璃（选中态偏亮、未选中更通透，保留层级），选集格在 `EpisodeAdapter.bind` 里逐格染色 + RecyclerView 挂载监听兜底。原生风格全程精确还原。新增 `glassChipColor` 半透明灰单测。
- **彻底修复「黄色没变白、页面还是黑」**（2.22.9-beta）：用户连续两轮反馈 2.22.5/2.22.8 方向错且「基本没变化」。三处根因一次性纠正——① **方向**：`frostedColor` 删掉色相保留/灰阶分支，所有不透明前景色（含金黄）统一映射白色半透明（按感知亮度定 alpha），回到 2.22.3 原始诉求「所有字体图标白色半透明」；② **实心块 tint 无效**：播放大圆/立即播放/搜索按钮/选集格/清晰度档等是**不透明实心 selector 或 backgroundTint=accent**，2.22.8 用半透明 `backgroundTintList` 叠在实心 `#FFC93C` 上根本透不出背景——新增 `GlassAccentDrawable`，`applyGlassAccentBlock` 把这些块**整体替换**成通透的深色半透明玻璃（透出背后照片/视频，选中态更亮+白描边保留层级；上面文字仍是白色半透明、对比清晰），`applyGlassChips` 按背景 constantState 或 `isAccentTint` 判定命中、含 RecyclerView 挂载兜底；③ **覆盖**：`WatchDisplayActivity.applyGlassBlocks` 基类级对全部 15 个页面统一挂 `GLASS_ACCENT_RESOURCES`，`WatchAlertDialogs.show` 的 `decor.post` 补 `applyFrosted` + 弹窗内 accent 块替换，`ensureListContrast` 玻璃下列表文字也用 frostedColor（避免延迟 post 染回不透明白）。纯函数 `glassAccentColor` / `isAccentColorInt` 便于 JVM 单测；原生风格完整还原（tag 记忆原 drawable/tint）。

- **刷剧页适配手机与圆屏手表**（2.22.26-beta）：用户要求「适配手机 / 手表（圆屏/方屏）/ Android WearOS，先前做过自动检测，现在做对应 UI」，并提示参考红果终端最新版。调研结论：红果终端 v0.7.3 做的是「圆屏和方屏**分别**适配」（圆屏精简播放器、侧边弧条进度），但它是手表客户端，**只有单一 `layout` 目录、无手机专属 UI**；本项目自动检测（`DeviceForm` 四形态 + `UiVariant` 五档）已完备，缺口在刷剧页只有一套布局 + 两档尺寸（右栏 36dp/42dp），大量尺寸硬编码在 `activity_player.xml`。本轮范围按用户选择：**只做刷剧页**、手机端放大优化、圆屏精简、方屏保持。① **尺寸抽离**：`swipe_*` 从 5 项扩到 25 项（`swipe_rail_width`/`swipe_avatar`/`swipe_top_btn`/`swipe_tab_text`/`swipe_title_max_w`/`swipe_cta_h`/`swipe_caption_pad_*`/`swipe_card_*` 等），手表基线取原硬编码值（行为零变化），布局改为 `@dimen` 引用并校验无遗漏；② **手机档**（`values-sw360dp`）：按 Material 48dp 触控标准放大（右栏 58→72dp、图标 19→26dp、每项 36→48dp、标签 8.5→11sp、返回/更多 34→40dp、频道 13→16sp、标题可显 118→220dp、CTA 32→40dp），底部文案区同步加宽让位右栏——注意 `sw` 限定符优先级高于 `h`，故此档覆盖原 `values-h480dp`；③ **圆屏精简**：Android 限定符优先级 `sw > w > h > round`，圆屏手表会命中 `values-w192dp`、**`values-round` 同名项会被覆盖**，故圆屏适配必须走代码。新增纯函数 `SwipeRoundLayout`（`visibility`/`bottomSideInset`/`railInset`/`captionInset`/`maxInset`）：圆屏隐藏头像与热度给五个操作让位，右栏与底部文案按各自离底边高度复用 `WatchDisplayGeometry.cornerSideInset` 算出圆弧内收量并整体内收（上限为直径 22% 封顶防挤没内容）；接入 `PlayerActivity.applySwipeRoundChrome()`（由 `applySwipeSafeInsets` 调用），并修掉 `renderSwipeChrome` 无条件点亮热度项覆盖圆屏隐藏的冲突。方屏与 WearOS 保持原布局。新增 7 条单测，全部单测通过。
- **下拉刷新与刷新圆圈随 UI 风格变色**（2.22.25-beta）：用户反馈「下拉刷新以及各个位置刷新的圆圈也要随 UI 变化」。此前下拉刷新圈（`MainActivity` / `FavoritesFoldersActivity` 里 `setColorSchemeResources(R.color.accent)`）与所有 indeterminate 圆形 `ProgressBar`（首页中心 loading、详情页评论/图片 loading、加载更多 footer 等）都写死金黄，不随风格切换。新增 `GlassForeground.applyProgressFeedback(root, white)`：① `SwipeRefreshLayout` 用纯函数 `refreshSpinnerColor` 上色（玻璃=不透明白 `#FFFFFFFF` 保证转圈清晰 + 刷新底换 `0x66141414` 深玻璃、原生=accent 金 `#FFC93C` + 底 `#141414`）；② indeterminate 圆形 `ProgressBar` 用 `setIndeterminateTintList` 上白，原 tint 记在 `originalSpinners` WeakHashMap（可为 null=跟随主题），切回原生原样放回；水平进度条（播放/下载/观看进度）**刻意不处理**，避免白化后看不清进度。接入 `PersonalBackgroundLayer.applyForegroundWhenReady`（同步/布局/post/240ms 四次）、列表新挂载子项 hook、弹窗 `WatchAlertDialogs`。新增单测覆盖 refreshSpinnerColor。全部单测通过。
- **玻璃风格滚动边缘反馈改白**（2.22.24-beta）：用户反馈透明玻璃风格下把列表拉到边缘时，边缘过度滚动发光（overscroll edge glow）仍是金黄，应为白色。根因：2.22.19 曾在 `themes.xml` 把 `android:colorEdgeEffect` 写死白 `#3DFFFFFF`，2.22.21 为保留原生黄撤回该主题色，但当时只补了点击水波纹 `applyRippleFeedback` 的按风格切换，**漏掉了滚动边缘发光**——玻璃 UI 下拉到边缘仍走主题默认金黄。修复：`GlassForeground.applyEdgeGlowFeedback(root, white)` 遍历视图树按容器类型上色——普通 View（ScrollView/HorizontalScrollView，如设置页）API 31+ 反射调 `setEdgeEffectColor`（作用于已创建+懒创建的四个 glow）、API 24-30 反射给已创建 glow `setColor`；RecyclerView（首页/收藏/历史等列表）的 glow 由 `EdgeEffectFactory` 懒创建、不走基类，改用自定义 factory 给后续新建 glow 上色 + 反射补已存在的。目标色纯函数 `edgeGlowColor(white, nativeColor)`：玻璃 `#40FFFFFF` 半透明白、原生还原 accent 金；同步接入弹窗 `applyDialogGlass`。新增单测覆盖玻璃白/原生还原。全部单测通过。
- **修复搜索按钮变回实心金黄**（2.22.23-beta）：用户反馈透明玻璃风格下首页「搜索」按钮又变回实心金黄。根因在 2.22.22 的水波纹白化改写——`applyRippleSlot` 的 `saved != null` 分支无条件把槽位写回 `saved.glass`，而 `applyForegroundWhenReady` 有同步/布局/post/240ms 四次施加，晚到的那次把搜索按钮已挂好的 `GlassAccentDrawable` 又覆盖回原生 `RippleDrawable`（`backgroundTint=accent` 金黄仍在），按钮即「变回去」。修复：新增纯函数 `shouldYieldRippleToGlass(accentTagged, slotIsRipple, white)`——槽位已非 `RippleDrawable`（玻璃强调块/面板）时两种风格都放手，玻璃风格下打过 `tag_original_accent_bg` 的强调块也放手（其按压反馈由 `GlassAccentDrawable` 自带），仅普通可点控件的纯水波纹继续按风格替换为白色/还原金黄；放手时清掉可能残留的旧 ripple 标记避免误还原。新增 4 条单测覆盖强调块放手、非水波纹放手、原生态照常还原、普通控件照常白化。全部单测通过。
- **修复切回原生控消失 + 玻璃 UI 点击反馈改白**（2.22.22-beta）：用户反馈两条视频：「完成按键消失」「无论哪个 ui，反馈都是黄色，我要求玻璃 ui 下是白色」。① **切回原生「完成」/选中芯片消失根因**：`applyGlassChips()` 里 `byBackground = !isGlassDrawable(bg) && ...` 对已经是 `GlassAccentDrawable` 的 View 直接为 false，玻璃风格下已换过背景的 chip / 底部「完成」/ 按钮在切回原生时既不会被 `applyGlassAccentBlock` 还原、也不再绘制——改为 `if (bg is GlassAccentDrawable || byBackground || byAccentTint)` 一律交给 `applyGlassAccentBlock`（玻璃态幂等跳过，原生态按 `tag_original_accent_bg` 还原原 selector 与 tint）；② **玻璃风格水波纹仍为黄**：2.22.21 只调 `RippleDrawable.setColor()`，部分 ROM / AppCompat 包装链上不生效，且主设置页关闭 `glassAccentBlocks` 后返回键仍是原生 `bg_control_button`（按压态 `accent_soft` 金黄）——`applyRippleFeedback` 改为玻璃态把背景/前景的纯 `RippleDrawable` 直接替换为自建半透明白 `RippleDrawable`（`#40FFFFFF` + 白色 mask），原 Drawable 记在 `tag_ripple_original_bg/fg`，切回原生原样放回（恢复主题金黄）；`SettingsActivity.onGlassApplied()` 给返回键补挂 `applyGlassAccentBlock(10f)`，按压反馈随玻璃块白化/原生态还原。全部单测通过。
- **选中分段去金黄 + 反馈特效按风格切换 + 修复切回原生完成按钮消失**（2.22.21-beta）：用户反馈三件事。① **收藏/历史/离线选中块**：`highlightLibrarySegment()` 以前不管风格都设实心金黄 `bg_top_tab_active`，且 `mergeGlassIntoAncestors()` / `applyGlassToBlocks()` 会把祖先玻璃内的内嵌玻璃块还原成原生金黄——现在玻璃风格下选中块改用灰白半透明胶囊 `bg_top_tab_active_glass`（未选中透明），并在合并/还原逻辑里跳过 `GlassAccentDrawable.embedded`；② **反馈特效按风格**：撤回 2.22.19 在 `themes.xml` 写死的白色 `colorControlHighlight`/`colorEdgeEffect`（恢复原生黄色），`GlassForeground.applyRippleFeedback(root, white)` 在玻璃模式把视图背景/前景里的 `RippleDrawable`（含 Layer/Inset/StateList 包裹、含 RecyclerView 新挂载行与弹窗）`setColor` 为半透明白，原生模式还原为 `android:colorControlHighlight` 主题色；③ **切回原生「完成」按钮消失**：`PersonalizationActivity.chooseStyle()` 只刷了预览区，没重跑整页玻璃还原，底部「完成」的 `GlassAccentDrawable` 在 `!glassEnabled` 时不再绘制且无原生背景——改为切换风格后调用 `applyPersonalLook()`（基类放开为 protected）重新挂载/还原玻璃与前景。全部单测通过。
- **补齐四处金色图标优化**（2.22.20-beta）：用户反馈「有四个金色图标还没优化，搜索一个，历史 收藏 离线各一个」。① **搜索按钮**：首页 `searchButton`（Button + backgroundTint=accent）在部分机型上 `backgroundTintList` 读不到默认金色，`applyGlassChips` 的 `byAccentTint` 未命中导致仍是实心金黄——在 `MainActivity.applyLiquidGlassSample()` 中按 id 显式调用 `applyGlassAccentBlock(10f)`，原生风格自动还原原背景与 tint；② **收藏 / 历史 / 离线标题三角**：顶栏 `brandIcon` 使用位图 `brand_triangle.png`，被 `applyFrostedImage` 的「位图一律跳过」规则漏掉，一直是金色——按 id 放行 `R.id.brandIcon`（其余封面/头像/贴纸仍跳过），同样着色为灰色半透明；③ **镂空描边图标取色**：`dominantColor()` 原来只读缩放后中心一个像素，星形/时钟/下载箭头等镂空图标中心透明被判为 null → 当白色图标；改为 8×8 全部可见像素 alpha 加权平均，准确识别金色并映射成灰色半透明（我的页收藏/历史/离线三枚金色图标同步受益）。全部单测通过。
- **反馈特效白化 + 去掉高斯模糊 + 合并个性化显示**（2.22.19-beta）：① 用户反馈「反馈特效换成白色」：主主题与弹窗主题的 `colorControlHighlight` / `android:colorControlHighlight` / `android:colorEdgeEffect` 从跟随强调色改为半透明白 `#3DFFFFFF`（点击水波纹与滚动边缘反馈统一白）；`LiquidGlassDrawable` 的流光带（原 `0xFFF4D8` 暖白）与光斑（原 `0xFFE6B8`）改为纯白，去掉玻璃上残留的黄色相；② 用户要求「去掉高斯模糊选项」：删除 `activity_personalization.xml` 的 `styleBlurChip`、`PersonalizationActivity` 的 toast 点击与高亮、`visual_style_blur` / `visual_style_blur_soon` 文案，只保留「原生 / 透明玻璃」两档；③ 「个性化显示与个性化合并」：删掉设置页 `personalizeButton`（原「个性化显示」，弹窗选库页瀑布流/列表，含默认/圆屏/宽屏三套 layout），在 `PersonalizationActivity` 内新增「个性化显示」布局样式双档 chip（`layoutWaterfallChip` / `layoutListChip`），点选即写 `setLibraryLayoutList`，并入 `onGlassApplied` 玻璃块与 `markChip` 选中态，设置页只留「个性化」一个入口。全部单测通过。
- **回退全局删玻璃 + 修复更新日志返回后出现分格线**（2.22.18-beta）：用户要求「回退版本，去掉设置 更新日志里的小玻璃块」，并指出这是原生 UI 带来的老 bug——更新日志原本没有分格，查看任意版本更新内容再退出后才出现分格线。① **回退**：撤销 2.22.17-beta 的全局 `stripSmallAutoGlassBlocks(84dp)` / `stripGlassBlockToTransparent()` / `tag_auto_glass_block` / `tag_glass_stripped` 机制（我的页、设置页等恢复原有玻璃卡片样式），仅保留底栏图标 `dominantColor()` bounds 拷贝修复；② **根因**：`item_release_history` 行背景是 `?attr/selectableItemBackground`（`RippleDrawable`，继承 `LayerDrawable`），`solidFillColors()` 递归拆 layer 时把水波纹的白色 mask 当成实心填充，匹配到 `bg_qr_panel` 的 `#FFFFFFFF`；首次进入更新日志时 RecyclerView 行还没挂载，`onResume` 的 `applyGlassToBlocks` 遍历不到，从更新内容页返回后行已在树中，于是每行都被挂上玻璃（原生风格则被替换成 `bg_setting_block` 实心卡片）→ 返回后才有分格线；③ **修复**：`solidFillColors()` 对 `RippleDrawable` 直接返回空列表（此前 2.22.17 已加，本版保留）；`applyGlassStyle` 原生还原改为优先用 `tag_true_original_background` 的真实原背景（而非传入的 firstRes `bg_setting_block`），避免自动匹配块被统一替换成卡片背景。全部单测通过。
- **修复底栏图标消失 + 删除相连小块玻璃只留整块大玻璃**（2.22.17-beta）：用户反馈「下面四个控件图标没了」+ 录屏「小块玻璃还在，直接删除所有这种相连的小玻璃块，只保留大块的」。① **图标消失根因**：`GlassForeground.dominantColor()` 保存 `drawable.bounds` 时拿到的是 Drawable 内部那个**可变 Rect 的引用**，`setBounds(0,0,4,4)` 把保存值一起改掉，恢复后图标永远只剩 4×4 像素（看不见）——改为 `android.graphics.Rect(drawable.bounds)` 拷贝保存；② **列表行各自成小玻璃根因**：`solidFillColors()` 把 `RippleDrawable`（`?attr/selectableItemBackground` 的白色 mask）误当实心填充，匹配到 `bg_qr_panel` 的 `#FFFFFFFF`，更新日志等每一行都被挂玻璃——`RippleDrawable` 分支直接返回空列表；③ **删除相连小块玻璃**：`applyGlassToBlocks` 给自动推断出的块打 `tag_auto_glass_block`，基类在 `applyGlassBlocks` 末尾调新增的 `stripSmallAutoGlassBlocks(exemptIds, maxHeightDp=84f)`（同步 + `root.post` 各一次，解决首帧未测量），高度 <84dp 且不是 `tag_glass_block` 分组卡的自动玻璃块调用 `stripGlassBlockToTransparent()` 把背景置透明并打 `tag_glass_stripped`（再次遍历不再重新挂，切回原生风格仍按 `tag_true_original_background` 精确还原）；显示设置页覆写 `smallGlassKeepIds = setOf(R.id.previewArea)` 豁免 72dp 界面预览，首页「我的」页三宫格胶囊 `mineGridRow` 同步删除，只保留大头像卡等大块玻璃。全部单测通过。
- **更新包下载提速：分段并行 + 双镜像分摊**（2.22.16-beta）：用户反馈「检查更新」下载只有 24 KB/s。根因：2.21.2 的并发竞速只选出「谁先吐出第一块数据」，中选后仍是**单连接单线路**下完，镜像限速时一路慢到底。① 实测镜像 `ghfast.top`、`gh-proxy.com` 均支持 HTTP `Range`（206），单连接约 24–210 KB/s，多连接可叠加；② 新增 `DownloadSegments` 纯逻辑（4 段规划 + `Content-Range` 校验，含单测），`UpdateApkInstaller.downloadSegmented` 把安装包切成最多 4 段（每段 ≥1MB、总长 ≥2MB），分摊到多条镜像同时拉取，进度/速度按总字节实时汇总，下完按序拼接并做大小 + SHA-256 双校验；③ 任一条件不满足（总长未知、不支持 Range、分段失败、校验不过）自动回退原有单连接竞速；④ 移除 20 秒无响应的失效镜像 `ghproxy.net`，只保留实测可用的两条。全部单测通过。
- **底栏选中高亮块恢复 + 筛选玻璃化 + 控件/金黄补齐灰化**（2.22.15-beta）：用户提 4 条并经 AskUserQuestion 确认两处方向——底栏「也去金黄」（不恢复 2.22.10 金胶囊，但要恢复明显选中块），设置页金黄「全部改灰半透明」。① **底栏四 Tab**：2.22.13 起 `highlightBottomTabs`/`replayBottomTabSelection` 玻璃风格下把所有 Tab 设成透明背景只靠亮度区分，选中态没有明显块；新增 `bg_top_tab_active_glass`（灰白半透明胶囊 + 白描边），选中 Tab 挂该块 + 白字、未选中透明 + 灰字，tabBar 外层整块玻璃不变。② **筛选弹窗适配玻璃**：根因 `HistoryFilterSheet` 是独立 `Dialog`（`Theme_HongguoWatch_FilterPanel`），从不走 `WatchAlertDialogs` 统一入口 → 全实心黑块 + 金黄描边；show 时 window 背景透明 + 关 `FLAG_DIM_BEHIND`，面板底挂加实玻璃（alphaBoost=100），抽出通用 `View.clearOpaqueBackgrounds()` 清整棵树实色背景，新增 `applyFilterGlass`（同步 + post + 240ms 三次），`fillChips` 里重建的 chip 也同步挂玻璃块 + 去金黄字（选中亮白/未选灰白，靠块 highlight + 加粗表达选中）。③ **个性化外观页**：三档风格 chip、选照片/恢复/完成按钮此前是实心金黄/深灰块且不在自动遍历里；`PersonalizationActivity` 覆写 `onGlassApplied()` 显式给这 6 个 View 挂 `GlassAccentDrawable`，`renderStyleChips` 玻璃风格下字色改亮白/灰白。④ **设置页金黄全灰化**：移除 `SettingsActivity` 的 `frostedForeground=false` 覆写（它把 `applyFrosted` + `applyAccentControls` 整条灰化链关掉了，导致标题/图标/开关/滑块仍金黄），恢复默认 true；`glassAccentBlocks=false` / `glassMarkedBlocksOnly=true` 保留，整块玻璃布局不变。全部单测通过。
- **取消相连小玻璃块，只留一整块大玻璃**（2.22.14-beta）：用户反馈「取消所有的相连小玻璃块，换成大的一整块」，并选定为「仅组内相邻小块合并」「播放页不动」。根因：玻璃是按**每个控件的背景色值**逐个挂的（`applyGlassToBlocks` 的 `byBackground` / `applyGlassChips`），同一张分组卡片里的行/按钮因此各自成块。① `applyGlassToBlocks` / `applyGlassChips` / `walkChip` 新增 `mergeInside` 参数，命中时先看 `hasGlassAncestor()`（沿 parent 链找是否已有玻璃）：祖先已是整块玻璃就**不再挂**，已挂的调 `restoreNativeBackground()` 还原；显式打 `tag_glass_block` 标记的分组卡片例外，它就是用户要的那块大玻璃。② `GlassAccentDrawable` 新增 `embedded` 内嵌态：常态**完全不画**，只在按压 / 选中时显形，保留点击反馈但不再有一圈独立玻璃。③ 新增兜底 `mergeGlassIntoAncestors()`：子类自己调 `applyGlassStyle` 挂的玻璃也一并收进祖先大块（基类在全部挂载跑完后统一扫一遍）。④ **修一个还原隐患**：`applyGlassStyle` 的 `tag_original_background` 记的是传入的**实心卡片资源**，合并时若按它还原，行会变成一块实心黑块（比小玻璃更糟）；新增 `tag_true_original_background` 记 View 真正原本的背景（selector / ripple / null），`restoreNativeBackground()` 优先用它。⑤ 基类新增可覆写开关 `mergeGlassBlocks`（默认 true），`PlayerActivity` 覆写 false——用户明确要求播放页顶栏按钮、选集网格、清晰度档位保持各自成块。全部单测通过。
- **弹幕设置只留分组大玻璃 + 弹窗加实 + 黄色改灰 + 底栏与同步按钮**（2.22.13-beta）：用户一次性提了 6 条。① **弹幕设置玻璃块太多**——`DanmakuSettingsActivity` 覆写 `glassMarkedBlocksOnly=true`，与 2.22.12 的主设置页同一套机制：只认 `tag_glass_block` 标记的分组卡片，其余已挂玻璃一律还原。② **弹窗太过透明不好看清**——`LiquidGlassDrawable` 新增构造参数 `alphaBoost`（底色额外加实量），`applyGlassStyle` 同步支持；`WatchAlertDialogs` 弹窗传 `alphaBoost=100` 把底色从约 30% 抬到约 70% 不透明，仍隐约透出背景但正文清晰可读；`DetailActivity` 的图片查看弹窗同样接入。③ **p3 界面预览仍黑**——`DisplaySettingsActivity.refreshPreview` 旧代码无条件 `?: GradientDrawable().apply { area.background = this }`，每次刷新都把玻璃覆盖成实心 `bg_elevated`；玻璃风格下改为不再替换背景（玻璃自带圆角描边，只关掉 `clipToOutline`）。④ **p4 底栏选中胶囊取消独立玻璃**——基类新增 `glassAccentExcludeIds`（`applyGlassChips` / `walkChip` 支持整棵子树跳过），`MainActivity` 排除 4 个底栏 Tab；`highlightBottomTabs` 玻璃风格下选中态改由「文字图标更亮 + 加粗」表达，不再挂金黄胶囊，并在全局前景白化之后（post / 240ms）重放选中态。⑤ **所有黄色图标文字改灰色半透明，滑块同理**——`GlassForeground.frostedColor` 对金黄强调色改走中性灰分支（`0x00B8B8B8`，白色/灰色前景仍走白色半透明）；图标颜色改为**按图标自身主色**判断（`dominantColor` 把 Drawable 缩到 4x4 渲染取色），不再跟着文字色走；新增 `applyAccentControls` 把 SeekBar 的 progress/thumb/secondary、SwitchCompat 的 thumb/track、CompoundButton 的 buttonTint 从主题金黄换成灰色半透明（保留开/关两态），原始 tint 记在 `originalControls` 精确还原。⑥ **p5 同步到本机改玻璃**——`AccountSyncActivity` 用 `glassAccentExcludeIds` 排除该按钮，再用新钩子 `onGlassApplied` 单独挂真正的液态玻璃（带流光与描边），此前只是块灰板。全部单测通过。
- **设置页只留分组整块玻璃 + 弹窗内控件彻底玻璃化**（2.22.12-beta）：用户反馈「分的玻璃太多了，取消单独的小块玻璃，只保留囊括所有控件的大块平滑玻璃」，且「控件点开后的弹窗里面控件还是黑的，大多数都是这个情况」。① **玻璃粒度**：主设置页过去按背景色值推断（`applyGlassToBlocks` 的 `byBackground`）会把分组里的每一行也挂上一块小玻璃——改为只认 `tag_glass_block` 显式标记的 5 张分组卡片，其余 View 一律 `restoreNativeBackground()` 把已挂的玻璃/强调玻璃还原回原生（只靠「以后不再挂」不够，已挂的必须显式还原）。基类新增可覆写开关 `glassMarkedBlocksOnly`（默认 false，不影响其余 14 个页面），`SettingsActivity` 覆写为 true。② **弹窗内控件仍发黑的根因**：`clearOpaquePanelBackgrounds` 开头 `if (view !is ViewGroup) return` 只清容器；但弹窗主题 `Theme.HongguoWatch.AlertDialog` 里有 `android:background=@color/bg_elevated`，**这个主题属性会给树里每一个没有显式背景的叶子 View（标题 TextView、列表行 TextView 等）也灌一份实心黑底**——这正是 2.22.10/2.22.11 连续两版「弹窗还是黑的」的真凶。现改为整棵视图树（含叶子）一起清，白名单仍只保留 selector/ripple 点击反馈与自己的玻璃。③ 弹窗 `ListView` 挂 `OnHierarchyChangeListener`，滚动/重弹时新 inflate 的行同步清理。全部单测通过；已验证新 tag 仅存在于本版 APK。
- **主设置页控件回到一整块玻璃上 + 弹窗透出背景**（2.22.11-beta）：用户澄清诉求——设置页的控件应当长在**一整块分组卡片玻璃**上，而不是每个控件各自变成一小块玻璃凑在一起；真正要修的是设置项**点开后的弹窗**没有完全覆盖玻璃、有的还是黑色。① 基类新增两个可覆写开关 `glassAccentBlocks` / `frostedForeground`（默认 true，不影响其余 14 个页面），`SettingsActivity` 覆写为 false：控件保持原生（纯白文字、金黄开关、深灰返回按钮），只有分组卡片是一整块玻璃。② **弹窗透不出背景的根因**：`AlertDialog` 默认带 `FLAG_DIM_BEHIND`，会把弹窗背后的照片整体压暗约 60%——玻璃本身已是半透明遮罩，再叠一层 dim 后透出来的就是一片暗色，看起来「玻璃没生效、还是黑的」；玻璃风格下改为 `clearFlags(FLAG_DIM_BEHIND)` + `setDimAmount(0f)`。③ 弹窗的玻璃挂载与实色面板清理从「只靠 decor.post」改为同步先跑 + 布局后 + 240ms 延迟兜底三次施加，避免首帧仍是实心黑面板。全部单测通过。
- **玻璃匹配机制修复（真正让金黄块与弹窗玻璃化）**（2.22.10-beta）：用户连续三轮反馈「根本没有变化」，逐帧比对录屏后锁定**机制性失效**——`applyGlassToBlocks` 的 `byBackground` 与整个 `applyGlassChips` 都按 `Drawable.ConstantState` 引用比对，而 **ConstantState 没有重写 `equals`/`hashCode`（纯引用相等）**，View 从 XML inflate 的 background 与 `ContextCompat.getDrawable()` 取到的引用不同 → 这两条路径**从 2.22.4 起从未命中过**。设置页卡片此前能生效，只因 `Widget.HongguoWatch.SettingsGroup` 样式里带 `tag_glass_block` 字符串标记走 `byMarker` 另一条路——这也解释了用户看到的「有的地方是玻璃、有的地方全黑」。① 新增纯逻辑 `solidFillColors(drawable)` 递归拆 ColorDrawable/GradientDrawable(solid)/Inset/Layer/StateList 取**实心填充色值**，两块匹配改为确定性色值比对（纯渐变的视频遮罩返回空，天然排除）；`isGlassDrawable` 防止把已挂的玻璃当原背景；强调块改用独立 tag `tag_original_accent_bg`（原先与面板共用 `tag_original_background`，面板先挂玻璃会被误存成原背景）。② **弹窗实心黑根因**：主题是 `Theme.MaterialComponents.Dialog.Alert`，内容面板背景是 `MaterialShapeDrawable`，落在 `opaquePanelAlpha` 的 `else -> 0` 保守分支从未被清；改为白名单保留（只留 selector/ripple 点击反馈与自己的玻璃），其余容器背景一律清空。③ **前景白化**：`applyForegroundWhenReady` 原先只靠「已布局则立即跑 / 否则等 OnGlobalLayout」+ 一次 post，实测 onContentChanged 阶段常两者都不触发（金黄标题始终没白化）；改为同步先跑 + 布局后 + post + 240ms 延迟兜底共四次施加。全部单测通过；已验证新 tag 仅存在于本版 APK。

- 双内核：Media3 / IJK + FFmpeg；软解/硬解可选；双击播停、0.75–2 倍速、长按 2x、进度/亮度/音量手势、双指缩放、防误触锁定。
- 画质五档 360/480/540/720/1080；脆弱 SoC 且内存 ≤192MB 时有效上限锁 480p。
- **锁定/解锁图标同族（2.19.1-beta）**：播放页未锁时的 `lockButton` 与锁定后的 `unlockButton` 原来一个是金色线性、一个是白色实心，切换时跳风格。新增 `ic_player_unlock_gold`，与 `ic_player_lock_gold` 同锁身、同 1.8 描边、同 #FFC93C、同钥匙孔，只把锁梁改成「右侧铰接、左端外伸悬空」；`activity_player.xml` 的 `unlockButton` 改指向它，旧 `ic_unlock`（#F2F4F7 实心）删除。尺寸/圆底/命中范围不变。
- **解锁钮与锁定钮同位（2.19.2-beta）**：`lockButton` 在中区 `midControls` 里居中，`unlockButton` 却是根布局浮层（`START|CENTER_VERTICAL` + `marginStart=sidePad`），横纵都差几 dp，锁定时看着「跳到左边」。改为 `setLocked(true)` 先 `captureLockChipAnchor()` 量锁定钮相对 `playerRoot` 的矩形（扣掉根布局 padding），`ensureUnlockChipInteractive()` 再 `applyLockChipAnchor()` 设 `TOP|START` + `marginStart/topMargin` 贴到同一坐标；`applyRoundPlayerChrome()` 在 `locked` 时不再重置解锁钮 gravity，避免 inset 刷新把它改回去。量不到（控件已 GONE/未布局）则保持默认靠左居中兜底。同版解锁图标锁梁改为左端水平外伸悬空。2.19.3-beta 又把锁梁改成「右侧接锁身向上绕过顶部、在左上方约 10 点方向断开」：水平外伸那段真机看着像多画了一杠，断口版与锁定图标的差异更直白。
- **bytevc2（H.266）实验开关**：默认关闭，仅本机注册对应解码器时生效、强制最高 720p；**红魔 11 Pro+ 无系统 VVC/bytevc2 MediaCodec，字节私有 so 第三方不可调，故该机无法开启**；无解码器时回落 720p HEVC/AVC，不黑屏。
- **刷剧模式（沉浸式短剧流；2.13 新增，2.14.0-beta 重做为抖音式跟手翻页）**：底栏第 2 个 Tab「刷剧」→ `MainActivity.startSwipeMode()` 拉推荐流，`data/SwipeFeed.fromSeries` 把剧名/封面/简介/集数/收藏数/热度随 Intent 同序带入（`EXTRA_SWIPE_TITLES` 等数组），滑动时下一部封面立刻能画，不必等接口。
  - **跟手翻页**：`applySwipeDrag` 把 `playerView`/`ijkTexture`/`danmakuOverlay`/`swipeChrome`/`swipeCoverLayer` 整页 `translationY=dy`，下一部/上一部封面页（`swipeNextCard`/`swipePrevCard`）按同一位移公式从上下补位；`data/SwipePager.decide` 纯函数判定翻页（过 16% 屏高，或 320ms 内且超 3×slop 的轻扫），`animateSwipeOffset` 240ms `DecelerateInterpolator(1.6f)` 落位，首/末部用 `dragWithEdgeResistance(0.26)` 阻尼。
  - **落位不闪黑**：动画到位先 `showSwipeCover(目标封面)` 盖住整屏，再 `setSwipeOffset(0)` 归零，随后 `swipeTo()` 拉详情换源；首帧回调或 9s 超时 `hideSwipeCover()` 淡出，切剧失败会还原文案层，避免标题与画面错位。
  - **信息层**：右侧封面/追剧（`repo.toggleFavorite` 落本地库）/热度/评论（复用播放器评论面板）/分享（系统 chooser）；底部剧名 + 集数 chip + 两行简介（超 42 字给「展开」）+「看全剧 / 换一部」；顶部频道「推荐 / 热榜 / 漫剧」分别走 `repo.recommend`、`repo.rank("hot-drama")`、`repo.rank("hot-comic-drama")`，切换前先验证首部详情，失败保留当前剧单并还原高亮。
  - **画面策略**：`applySwipeFillAspect` 按视频比例自动选 FILL（比屏幕更竖的短剧铺满）或 FIT（横屏素材留边），只改内存 `resizeMode`，退出刷剧还原用户原设置。
  - **播放语义**：每部只播首集（`prepareSwipeCurrent`），播完（`onEpisodeCompleted`）直接换下一部；`SwipeQueue.nextIndex` 末部循环回首部、`previousIndex` 首部停住；`swipeIndex` 存 `onSaveInstanceState`，`swipeTransitioning`/`swipeSettling` 双层防抖。
  - **看全剧**：`exitSwipeToFullSeries()` 退出刷剧、拉全部集按普通连播重开，并恢复选集轮盘与画面比例；普通播放路径（不带 `EXTRA_SWIPE_MODE`）完全不受影响。
  - **剧库深度（2.15.0-beta）**：`data/SwipeFeedLoader` 按 offset/sessionId 连翻最多 6 页攒 30 部；推荐流不足 2/3 时自动混入热榜 + 漫剧（`loadMixed`，混流后 `hasMore=false` 防止游标串频道）；播放器剩余 ≤4 部时 `maybeLoadSwipeMore()` 增量补页，只追加不重排。游标随 Intent（`EXTRA_SWIPE_FEED_*`）与 `onSaveInstanceState` 传递，重建后可继续补。
  - **叠层可点（2.15.0-beta）**：`gestureLayer` 是 match_parent + clickable，且 `bindControls()` 里 `bringToFront()`，elevation=1dp；刷剧的 `swipeChrome`/`swipeTopTabs`/`swipeBack` 必须 elevation=3dp 并在 `applySwipeChrome()` 里按「手势 → 文案 → 频道 → 返回 → controlsOverlay(4dp) → sheetScrim(8dp)」顺序置顶，否则所有按键都会被手势层吞掉（2.14.0-beta 回归）。`SwipeOverlayOrderTest` 读布局钉住这条关系。
  - **双击点赞 + 收藏收口（2.18.0-beta）**：手势语义改为「单击暂停、连击点赞」，收藏不再由连击触发，只能点右栏 ❤。`SwipeTapGesture` 的 `FAVORITE_CLICKS/isFavorite` 改为 `LIKE_CLICKS/isLike`；`PlayerActivity.likeSwipeSeries()` 连击只加不减（已赞给提示），`toggleSwipeLike()` 点图标可赞可取消。新增 `DiggCountParser` 从推荐/榜单行的 `digg_count`/`like_count` 等字段解析官方点赞数，拿不到则按钮显示「点赞」。点赞写入 `SwipeTasteProfile.digged`，`WEIGHT_LIKE=1.2`（高于看完 1、低于收藏 2），并排除「已看降权」；`SwipeTasteStore` 持久化 `digged_ids`。红果暂无公开的剧集点赞写接口，点赞只在本机生效，不同步账号。
  - **图标绘制铁律（2.19.5-beta 事故记录）**：`ic_swipe_refresh` 曾是 `M20,12A8,8 0 1 0 17.6,6.3` + `M20,3.6V10h-6.4` 两条描边路径，浏览器与真机都把它画成几段碎线——**大写 `A` 绝对弧 + 描边 + 开口环**这个组合不可靠（端点几乎落在圆上时更易崩）。改为 Material refresh 的实心闭合路径（`fillColor` 白、无 stroke）后，150/46/23dp 全部正常。今后凡是环形/弧形图标，一律走「实心闭合路径 + 圆环相减」，不要用 `A` 弧线描边；确需描边时改用小写相对 `a` 且端点远离起点的写法（lock/unlock、tab 图标都是这种，渲染正常）。
  - **不感兴趣（2.19.6-beta）**：刷剧右栏最下面新增 `swipeDislikeButton`（`ic_swipe_dislike`，拇指朝下，文案「不感兴趣」）。`dislikeSwipeSeries()` 做两件事：① 无条件把当前剧写进 `SwipeTasteProfile.hidden`（`SwipeTasteStore` 的 `hidden_ids`，上限 400 条），`SwipeTaste.rank` 开头就整部剔除，登录态 `trustServerOrder` 也一样，`mergeSwipeCards` / 续页 / 主界面缓存与首屏四处都再挡一遍，所以从推荐、热榜、漫剧、同题材回来都不会复现；② 个性化开着时给题材记 `-WEIGHT_DISLIKE`（2.2，比点赞的 1.2 重），同类往下压，关掉个性化则 `weight=0` 只拉黑不记口味。记录后 `dismissCurrentSwipeCard()` 直接把这部从剧单删掉、`switchSwipeTo` 前进到下一部（最多连试 3 部，连续下架时跳过），再 `startSwipeFill()` 补深度。右栏尺寸改走 `@dimen/swipe_rail_*`：默认矮屏档 36dp/19dp/8.5sp，`values-h480dp` 覆盖成 42dp/23dp/9sp，六颗按钮在 320dp 高的表上不会顶到频道栏。
  - **不感兴趣可撤销（2.19.7-beta）**：点完按钮底部浮出 `swipeUndoBar`（`bg_swipe_undo` 深色胶囊 + 「撤销」`swipeUndoAction`），`SWIPE_UNDO_MS=5_000` 后自动收起，期间再点「不感兴趣」会覆盖为新的一条。撤销 `undoSwipeDislike()` 做三件事：① `learn(hidden=false)` 解除拉黑；② 按 `swipeUndoWeight` 反向抵消题材分（当时记 -2.2 就加回 +2.2，个性化关着时当时是 0，撤销也不动口味）；③ 把卡片插回原来的 `swipeUndoIndex`，**不打断正在播的下一部**，只有插入点在当前部之前时才把 `swipeIndex` 顺延一格。换频道 / 换一批 / 退出刷剧都会 `hideSwipeUndo()`，避免拿旧剧单的撤销去改新流。同版修正：`dislikeSwipeSeries()` 不再传 `liked=false/digged=false`，拉黑不再顺带清掉点赞与追剧标记，误点也不会丢收藏；撤销条 `elevation=32dp`，压在刷剧层(3dp)与手势层(1dp)之上，可直接点击。
  - **已屏蔽的剧可管理 + 热度项常驻（2.19.8-beta）**：① 设置 → 刷剧新增 `swipeHiddenSeriesButton`（状态显示「N 部 / 无」），点开用 `watchDialogBuilder()` 列出本机拉黑的剧，按标题展示，点一部立刻 `SwipeTasteStore.unhide()`——解除 `hidden` 并按小抄里的 `weight` 取反加回题材分（不只知道删名单，口味也复原）；恢复后若还有剩余接着弹下一轮。② 屏蔽小抄：`SwipeTasteStore.learn(..., title)` 在 `hidden=true` 时写 `hidden_entries`（`HiddenSeries` 编解码 `id\u0001标题\u0001权重`，`SwipeHidden`），`hidden=false` 时删；旧数据只有 `hidden_ids` 时 `hiddenEntries()` 兜底成无标题记录，照样能恢复。③ 修右栏「热度」整项消失：此前 `heatText` 为空就 `INVISIBLE`，服务端没给文案的剧右栏会少一格；改为 `heatText → 收藏数（formatCollectCount）→ 「热度」` 三级兜底并恒设 `VISIBLE`，六颗按钮位置固定。 **2.19.9-beta 补充**：设置页原来自建 `SwipeTasteStore(this)`，写盘了但 `AppContainer.swipeTaste` 的内存缓存仍是旧名单，恢复后要重启才生效；改为统一走 `container.swipeTaste`，与主页/播放器共用同一实例，改完即时同步。
  - **个性化推荐开关（2.19.5-beta）**：设置页新增分区「刷剧」，内含 `swipePersonalizeSwitch`（`SettingsStore.swipePersonalize`，DataStore 键 `swipe_personalize`，默认 `true`，登录账号同样默认开）。关闭后四件事一起停：① `AppSourceClient.fetchRecommend(personalized=false)` 不带账号 Cookie，服务端回到公共口径；② 播放器 `rankSwipe()` 原样返回、`keepServerOrder()` 恒真，进刷剧/换一批/切频道都保持官方顺序；③ `learnSwipeTaste()` 直接 return，停留、看完、点赞、追剧不再写口味档案；④ `SwipeInterest` 同题材补位不跑。参数经由 `SwipeFeedLoader.firstPage/next/load/loadMixed(..., personalized)` → `ContentRepository.recommend(..., personalized)` 一路显式下传，不依赖全局状态。
  - **换一批 + 右栏顺序（2.19.3-beta）**：右栏底部新增 `swipeRefreshButton`（`ic_swipe_refresh`，文案「换一批」）。`refreshSwipeFeed()` 重拉当前频道第一页，整条流替换后 `switchSwipeTo(0)` 重新起播；未登录按本机口味重排，登录态保持官方顺序；服务端返回同一页时把「当前这部」挪到末尾，只有一部且相同则提示「暂时没有新剧」，不假装换过。右栏顺序调整为 点赞 / 追剧 / 评论 / 热度 / 换一批——评论是可点操作，热度只做展示。
  - **账号画像推荐（2.17.1-beta）**：推荐流不再只带设备身份。`AppSourceClient.accountCookies()` 把设备登记 Cookie 与登录会话合并，`fetchRecommend()` 首次带账号 Cookie 请求，红果服务端因此按账号的观看/收藏画像排序（与官方 App 同一套）；账号请求全失败才退回游客请求，登录态不会反而刷不出内容。登录时 `SwipeTaste.rank(trustServerOrder = true)` 只做题材打散、不覆盖官方顺序，`startSwipeFill()` 也不再插本机找的同题材；热榜/漫剧频道一律保持榜单顺序。未登录仍走本机口味兜底。
  - **秒进 + 后台加深（2.17.0-beta）**：入口不再连翻 6 页才开播放器。`startSwipeMode()` 先用 `HomeFeedCache` 里的推荐首页直接起播（0 网络），没缓存才 `SwipeFeedLoader.firstPage()` 拉一页；剩余深度由播放器 `startSwipeFill()` 在起播后后台续页到 36 部（`EXTRA_SWIPE_FEED_FROM_CACHE` 标记缓存起播，先拉一次最新首页替换）。后台补卡一律经 `SwipeFeed.insertAfter()` 插在当前部之后，当前索引不动；`maybeLoadSwipeMore()` 在加深任务运行时让路，避免抢游标。切频道同样先出一页就起播。
  - **题材标签与同题材推荐（2.17.0-beta）**：`AppSourceClient.genresOf()` 从 `sub_title_list`（data_type 3/32）解析题材，推荐/分类/榜单统一带上，刷剧卡片不再只有热度文案。`data/SwipeTags` 把「12.3万收藏」这类热度标签挡在口味模型之外；`data/SwipeInterest` 用口味最重的题材去分类落地页的题材频道捞同类型新剧（`SwipeInterestCache` 缓存 label↔selector 3 天），插到当前部之后第 4 位。`SwipeTaste.seeded()` + `SwipeTasteStore.seedFromLibrary()` 首次进入用本机收藏/历史补种口味（收藏题材 +2/部），`series_tags` 小抄让收藏时无需再拉详情。
  - **口味打散（2.17.0-beta）**：`SwipeTaste.diversify()` 限制同一主题材最多连排 2 部，超了从后面换一张别的题材；有收藏/已读但还没有题材权重时也会按 liked/seen 重排，不再原样返回。
  - **本机口味（2.15.0-beta）**：`data/SwipeTaste` 纯函数 + `SwipeTasteStore`（SharedPreferences，无需账号）。信号：看全剧 +3、收藏 +2/取消 −2、看完一集 +1、停留 ≥20s +0.4；快速划走不扣分。`rank()` 按题材亲和度 + 收藏加权 + 已看降权 + 轻微热度排序，每 6 部插一个探索位；冷启动 `tagScores` 为空时原样返回服务端顺序。标签由详情 `series.tags` 回填到卡片。
  - **刷剧推荐机制重做（2.24.8-beta）**：用户反馈「每次进去都刷到那几部重复的」，调研红果/字节系公开机制（多路召回 → 粗排 → 精排质量分[完播35%/收藏25%/互动20%/评论15%/转发5%] → 重排[多样性打散+频控+80%精准/20%探索] → 实时反馈闭环；新剧72h冷启加权）。本地可落地部分在新增 `data/SwipeRecommender`（纯逻辑、可 JVM 单测）+ `data/SwipeExposureStore`（曝光历史，SharedPreferences）：① **质量分**：用本机可观测的收藏/点赞/播放热度三项对数归一加权（收藏40%/点赞35%/热度25%，是红果质量分思路的近似，完播/评论/转发本地拿不到，不假装复刻了它的真实模型权重）；② **曝光去重**：真正刷到的当前剧才记入曝光（`prepareSwipeCurrent` 提交索引时 `record`，TTL 24h、上限 150），最近曝光过的按时间线性衰减沉底（默认 -6 分，24h 归零），下次进入优先换出没看过的新剧；③ **重排**：题材最多连排 2 部打散 + 每 6 部插 1 部尾部未看过的新鲜剧做探索位（≈20% 探索）；④ **兜底凑新**：入口缓存若全是刚曝光过的老面孔（`freshCount < MIN_FRESH=4`）则不再秒开缓存，改走网络沿游标最多翻 3 页凑新；`refreshSwipeFeed` 换一批同样最多多翻 3 页；⑤ **个性化开关语义不变**：登录态服务端已个性化时 `Config.personalizeLocal=false`（不覆盖官方口味顺序，但曝光去重/质量分/打散/探索仍生效）；关闭个性化时 `swipeTasteOff` 仍原样返回服务端顺序、不记曝光也不学习；`SwipeTaste.diversify` 与「不感兴趣」硬过滤保留。新增 `SwipeRecommenderTest` 15 条 + `SwipeExposureCodecTest` 7 条，全量 680 单测通过。
  - ⚠️ 加密流（bytevc/MediaCrypto）深度绑定 `PlayerActivity` 引擎，刷剧必须复用该 Activity，不可另起轻量播放器，否则加密流播不了。

  - **点按手势（2.16.0-beta）**：刷剧不再走 `GestureDetector` 那套。`handleGesture` 在干净抬手时调 `handleSwipeTap()`，用 `data/SwipeTapGesture` 的 260ms 窗口区分单击与连击——第一击先挂起，窗口内再来一击即 `favoriteSwipeSeries()`（只加不减，已追过给轻提示），窗口过了才 `togglePlayPauseGesture()` 暂停/继续；收藏后静默 520ms 防连击余波又触发暂停。切剧/退出/销毁都会 `cancelSwipeTapPending()`，避免延迟的单击落到新剧上。刷剧时 `gestureLayer` 的 click 不再弹控件。普通播放器手势（单击唤控件、双击暂停）保持不变。
  - **右栏收敛（2.16.0-beta）**：去掉分享入口（`swipeShareButton`/`shareCurrentSeries()`/`ic_swipe_share`），只留圆形封面、追剧、热度、评论；封面用 Coil `CircleCropTransformation` 裁圆，光靠 `clipToOutline` 在部分机型仍会画到描边外。


  - **更多入口（2.16.1-beta）**：刷剧单击不再弹控件，进度/清晰度/选集/倍速收进右上角 `swipeMore`（⋮，`bg_player_pill`，`ic_more_vert`）。点它 `showControls(autoHide=false)`——不自动收，避免调进度中途面板消失；面板开着时抬手走 `hideControls()` 而不是暂停（`handleSwipeTap` 里判 `controlsVisible`）。位置/圆屏避让与左上 `swipeBack` 对称（`applySwipeSafeInsets` 给 `rightMargin = pad.right + 4dp`），并纳入 `setSwipeChromeVisible` 与置顶序列（3dp，低于 controlsOverlay 4dp）。首刷提示改两行、`showGestureHint` 新增 `durationMs`（首刷 2.6s）。
### 2.4 账号与同步（`docs/account-sync.md`）
- 红果账号：扫码 / 手机号登录，凭据 Keystore 加密存 no-backup 目录；每账号独立 Room 库；登录后合并云端历史与收藏（按剧集去重，历史取更后集数）。
- 自动同步默认开：前台恢复、播放进度、收藏变更触发云端读写；每次写入回读确认，失败保留可重试状态。
- 自建同步原型（`hongguoSyncUrl` / `HG_SYNC_URL`）：一次性配对码授权；正式版无配对入口、无预配置生产服务；只同步历史/收藏/取消收藏/清空/游标，**不同步**设备设置、离线视频、播放地址、账号密码、诊断日志。

### 2.5 离线缓存（`docs/video-cache.md`）
- 0.4.27 起改为详情页用户发起（多选分集/全季），播放器不再边看边缓存、不预取下一集**视频数据**。
- 动态存储预算：`headroom=max(128MB,total×5%)`，`usable=max(0,free+usedCache−headroom)`，`budget=min(usable,clamp(min(usable×40%,total×20%),min(256MB,usable),8GB))`。

### 2.5·B 下一集取流预加载（v2.24.3-beta 起）
- **解决的问题**：播完一集切下一集卡几秒——根因是 `switchEpisode → loadCurrent → ContentRepository.streamSelection()` 联网解析播放地址（`fetchMobileLadder` 12s deadline + 多线路探测）。
- **做法**：本集出首帧且播过 50% 后，`PlayerActivity.maybePrefetchNextEpisode()` 在 IO 后台提前 `streamSelection()` 拉好下一集的**完整清晰度阶梯**（renditions + offeredQualities），存入 `data/NextEpisodePrefetch` 内存缓存（key=seriesId+episodeId，TTL 5 分钟防地址过期，只留一条）。切集时 `selectPlayableStream()` 先 `take()` 命中，用 `selectFromLadder()` 按当集实际画质上限本地选档，跳过联网；失败自动回落原联网路径，播不了不会更糟。
- **边界**：只在普通连播（非刷剧 swipeMode）、联网流、非离线-only、非缓存播放时预取；尊重「仅 WiFi」（`wifiOnlyNow && !isWifi` 跳过）；下一集已本地缓存则跳过；切集/换剧/退后台（非息屏续听）/onDestroy 均作废进行中的预取 job 并清缓存；token 用 `playGeneration` 校验，过期结果丢弃。
- **开销**：只缓存几 KB 元数据、不下载视频，`PlayerDiagLog` 记 `prefetched next` / `prefetch hit`。纯逻辑缓存与 TTL/串台/时钟回拨由 `NextEpisodePrefetchTest` JVM 单测锁定。
- **v2.24.4-beta 刷剧预加载（重点）**：刷剧切一部剧原本要**串行联网两次**——`prepareSwipeCurrent` 的 `repo.detail(id)`（video_detail 主路径失败时走 bookapi 目录 12s 兜底）+ `loadCurrent` 的 `streamSelection()`，这是刷剧切剧明显卡顿远大于普通连播的根因（v2.24.3 的预加载被 `swipeMode` 挡掉，对刷剧无效）。做法：当前部出首帧且播放中，`maybePrefetchSwipeNeighbors()` 后台对下一部（`SwipeQueue.nextIndex`，末部退而取前一部）先拉详情存 `data/SwipeDetailCache`（key=seriesId，TTL 10 分钟，不消费可来回滑），再从详情首集 id 取阶梯存入 `NextEpisodePrefetch`。切剧时 `prepareSwipeCurrent` 命中详情缓存、`selectPlayableStream` 命中阶梯缓存，**两次联网全免**，只剩视频流探测 + 首帧解码，由切剧已有的 `showSwipeCover` 封面遮罩（`SWIPE_COVER_TIMEOUT_MS` 超时兜底）平滑覆盖空窗。
  - **防串台/生命周期**：`swipePrefetchGeneration` 递增作废飞行请求；`switchSwipeTo` 成功后重置 `swipePrefetchedIndex=-1` 让新位置重新预取、保留已命中缓存；切剧/换频道（清详情+阶梯缓存）/退后台非续听/onDestroy 均取消 job 并清缓存；仅 WiFi 非 WiFi 跳过。`NextEpisodePrefetch` 同步升级为**多条目 LRU**（默认容量 4），快速连滑时前/后若干部都命中。
  - **边界**：只缓存元数据不下载视频；预取失败静默回落联网；`SwipeDetailCacheTest`（7 条）+ `NextEpisodePrefetchTest`（11 条）锁定 LRU 淘汰、TTL、时钟回拨、串台防护。
- **v2.24.5-beta 切集趋近无加载（重点）**：前几版只省掉「取流地址联网解析」，但用户实测普通连播/刷剧切集仍要加载。剩余三层开销：① 视频头探测（加密流 `RemoteVideo.prepare()` 联网拉 256KB + 解密头）② 引擎重建（`releasePlayer`→`new IjkMediaPlayer`→`prepareAsync`）③ 首帧解码。用户选「稳妥增强」路线（不动引擎架构，保手表功耗/内存）：
  - **上一帧过渡遮罩**：普通连播切集前（`switchEpisode` 中 `releasePlayer` 之前）`showFrameCoverIfPossible()` 抓当前视频面最后一帧（`TextureView.getBitmap`，降采样最大边 320）铺到 `swipeCoverLayer`，盖住切集黑屏；IJK `onFirstFrame` / Media3 `onRenderedFirstFrame` 都调 `hideFrameCover()` 淡出，5s 超时兜底。与刷剧封面遮罩互斥（`frameCoverActive` 标记），抓帧失败/黑帧则回落原行为不更糟。**不动双引擎**，零额外功耗。
  - **视频头预热**：`data/RemoteVideoPrefetch`（TTL 3 分钟，容量 4，按 url 索引，`take` 转移所有权避免已关闭对象复用）缓存后台提前 `prepare()+warm(512KB)` 的 RemoteVideo。`warmRemoteHeadIfNeeded` 在两种预取选流后对加密/备用流预热；`prepareRemoteVideo` 起播先 `take` 命中即跳过 HTTP Range 探测，未命中回落原路径。失败静默、仅 WiFi 跳过、换频道/退后台/onDestroy 清理。
  - **单测**：`RemoteVideoPrefetchTest`（9 条，键匹配/TTL/时钟回拨/容量淘汰/所有权转移/clear/discard/禁用/同 url 覆盖关旧），总 659 全过；签名一致、SHA `6d73748e…0726`、18,534,605 B。

### 2.5·C 设备播放能力分档（`PlaybackTier`，2026-12-18，已发 2.27.2-beta）
- **背景**：原 `WatchDecodePolicy.isFragileSoc()` 用 `unisoc/spreadtrum/sprd/ums/.../w527` 家族关键词一刀切 + `shouldPreferSoftwareDecode` 里 `isWatchLike` 一票判软解，导致 W527 手表被当 fragile → IJK 软解 + `framedrop=8` / `skip_frame=8(AVDISCARD_NONREF)` 激进丢帧掉帧；手选硬解失败后 `tryPlaybackFailover` 又先走清晰度阶梯掉到 360p bytevc1。2.27.1-beta 曾把 W527 归 HIGH 默认硬解，CD56 Max 真机实测硬解无首帧 → 弹「画面异常，正在切换兼容解码…」，故改为 `SOFT` 档。
- **分档表**（`WatchDecodePolicy.playbackTier()`，纯函数）：identity（manufacturer/brand/hardware/board/model/device/product/`SOC_MODEL`）依次匹配 HIGH → SOFT → FRAGILE，否则 MID：
  - `HIGH`：已验证可硬解的高性能平台（当前空名单，保留扩展）→ 默认 Media3 硬解 + AVC 优先 + 不丢帧 + 首帧超时 5s。
  - `SOFT`：W527 家族（`w527` / `cd56` / `cd55`，如 CD56 Max）→ CPU 足够但真机硬解不可靠：**默认 IJK 软解，不开启 `skip_frame=8` 激进丢帧**（只保留普通 `framedrop=4`），首帧超时 4s。
  - `MID`：未知/通用平台（含未收录的新展锐芯片、其他品牌）→ 默认硬解；仅低内存（memoryClass ≤192MB）落回软解；手表形态首帧超时 4s 加速自愈。
  - `FRAGILE`：仅精确平台指纹 `ums / uws / sc98 / sc77 / sp7731 / sp9832 / cd12` 命中（W377E / 8541E / UWS6152 / CD12 等）→ 原软解 + 轻量丢帧兜底。已删 `unisoc/spreadtrum/sprd` 泛品牌词。
- **手表不再一票软解**：`shouldPreferSoftwareDecode(context)` 不再因 `isWatchLike` 返回 true；改为按 tier（HIGH→false，SOFT/FRAGILE→true，MID→低内存才 true）。手表形态仅保留在首帧超时（MID 4s）与默认清晰度上限/文案备注，不再决定软硬解。`preferLightIjkSoftLoad` 仅 FRAGILE 或低内存 MID 才丢帧（SOFT/HIGH 永不开 skip_frame）。`deviceSnapshot()` 诊断字段为 `playbackTier`（HIGH/MID/SOFT/FRAGILE）。
- **硬解失败保画质回退**（`shouldRetryDecodeBeforeFailover()`）：硬解路径遇 `decode_error` / `first_frame_timeout` / `null_video_decoder` 且尚未解码回退（stage==0）→ 先同档同流切软解重试（保住 480p），失败才走清晰度阶梯；网络类失败不触发。
- **验证**：`WatchDecodePolicyTest` 含 `playbackTierSplitsSoftMidFragile`（含 CD56 Max 仅靠型号归 SOFT）、`watchFormFactorNoLongerForcesSoftwareDecode`、`lightSoftLoadOnlyForFragileOrLowMemMid`（SOFT 软解不开 skip_frame）、`firstFrameTimeoutByTierAndWatchForm`、`hardwareDecodeFailureRetriesSoftBeforeQualityDrop`。全量 701 单测通过（7 skipped，0 失败）。

### 2.5·D 玻璃外观（通透 ↔ 雾面由模糊滑块连续调节，2026-12-18，已发 2.27.5-beta）
- **来源**：用户发 DSH 肥鱼 1.15.26 说「这个项目最新版本都模糊效果好好看，可以复刻吗」，选「方案三 · 独立风格」。参考对象其实是「整张背景预模糊 + 卡片自绘玻璃材质」，并非每帧抓背后内容。
- **背景预模糊**（新增 `ui/BackdropBlur.kt`，internal）：把照片按屏幕比例缩到长边 ≤160px → 三遍分离式盒式模糊（近似高斯，边界 clamp）→ 放大铺满再叠 scrim，结果整张缓存进 `PersonalBackgroundLayer.PhotoBackdropDrawable` 的预渲染 Bitmap。只在换照片 / 改尺寸 / 切风格时计算一次，滚动与播放零额外开销；纯像素运算，minSdk 24 全版本可用，不依赖 API 31 `RenderEffect`。`radiusFor` 按缩放比折算保持屏幕等效 12dp；`backdropKeyOf(w,h,style)` 三态缓存 key（原生/通透/雾面）。
- **雾面卡片材质**（`LiquidGlassDrawable.drawFrostedStatic`，仅 `STYLE_BLUR` 分支）：半透明灰白磨砂底（0x66/0x52/0x6E 偏冷灰）+ 顶部大范围乳雾 + 左上径向高光 + 上亮下淡竖向描边（0x96 → 0x14）；流光层保留（仍受实时流光/过渡开关控制）。**`STYLE_GLASS` 的 `drawLiquidStatic` 参数与顺序保持 v2.26.0 原样**，未改动「通透」观感。
- **风格切换重绘**：`LiquidGlassDrawable.isStyleStale()` + `applyGlassStyle` 检测风格变化时 `invalidateSelf()`；`PhotoBackdropDrawable.styleAtCreate` 变化时 `install()` 重建背景 Drawable（触发整层重绘）。解决在「通透 ↔ 雾面」间切换时沿用旧静态层缓存的问题。
- **UI**：`activity_personalization.xml` 视觉风格从两枚 chip 增加第三枚 `styleBlurChip`（原生 / 通透 / 雾面），`PersonalizationActivity` 绑定点击、高亮、说明文案（`visual_style_blur_hint`）；预览区在雾面下用 `BackdropBlur.blurPhoto` 显示预模糊小图。
- **验证**：新增 `BackdropBlurTest`（缩放/半径钳制、均匀图不变、硬边平滑且边界不暗、缓存 key 区分尺寸与风格）；全量 707 单测通过（7 skipped，0 失败）。
- **历史/收藏筛选芯片覆盖（2026-12-18，随 2.27.4-beta）**：用户截图反馈「看10集以上 / 筛选 / 全部 / 收藏夹 / 编辑」仍未覆盖玻璃。这些芯片用 `bg_history_filter_chip` selector，早先已被 `GlassAccentDrawable` 替换，但旧实现只画平涂深灰（`#5C222222`），在虚化背景上仍像实心块；统一改用 `LiquidGlassDrawable` 静态材质后，通透呈柔光描边玻璃、雾面呈乳白磨砂玻璃，选中/按压叠柔白高光与描边。
- **玻璃全覆盖补漏（2026-12-18，已发 2.27.4-beta）**：用户截图反馈首页搜索按钮、更新页「重新检查」、详情页标签与操作/选集按钮仍未覆盖玻璃。根因：① `GlassAccentDrawable` 只画一层平涂深灰半透明（`#5C222222`），在虚化背景上看起来仍是实心块；现改为内嵌 `LiquidGlassDrawable` 静态材质（通透 = 顶部柔光 + 描边玻璃，雾面 = 乳白磨砂玻璃；不注册逐帧流光，保持低开销），选中/按压叠加柔白高光与描边，内嵌态仍仅按压/选中显形；`applyGlassAccentBlock` 幂等分支补 `invalidateSelf()` 保证通透↔雾面切换后重绘。② `GLASS_ACCENT_RESOURCES` 增加 `bg_favorite_action`（详情页下载/剧评/收藏按钮）；详情页 `bindTags` 动态创建的标签立即 `applyGlassAccentBlock(6f)`（基类遍历时 tagRow 为空，动态标签此前漏掉仍为实心金黄底）。覆盖范围：首页搜索按钮、更新页重新检查、详情页标签、立即播放/下载/剧评/收藏、展开/正序/续播与选集格。
- **结合方案 + 可调模糊（2026-12-18，已发 2.27.4-beta）**：用户要求「走结合方案，像大肥鱼一样自己调节模糊」——通透与雾面继续并存，共用同一枚「背景模糊」滑块（0–100%）：① `PersonalGlassMode.blurStrength`（0..1）+ `resolveBlurStrength(saved, style)`（存储值未自定义时通透默认 0% 保持原观感、雾面默认 100%；自定义后两档共用同一强度）；`SettingsStore` 新增 `personal_blur_strength`（负数=未自定义）与 `setPersonalBlurStrength`；② `BackdropBlur.radiusFor/blurPhoto` 增加 `strength` 参数，强度 0 不模糊、>0 按比例折算等效 12dp；`PersonalBackgroundLayer` 缓存 key 加入模糊百分比 `backdropKeyOf(w,h,style,blurPercent)`，滑块实时 `invalidateSelf` 重算背景（只算一次，滚动/播放仍零逐帧开销）；③ 个性化页风格卡片新增 `blurBlock`（`blurSlider` + `blurValue` 百分比 + 提示），通透/雾面均可见，拖动实时刷新本页背景与预览（0% 显示清晰原图），松手/完成持久化；④ **选择「雾面」时默认关闭「实时渲染流光」**（`liveGlass=false` 并写 DataStore，仍可手动再打开）；⑤ 单测补 `radiusFor` 强度缩放/0 关闭、`resolveBlurStrength` 默认与自定义、缓存 key 区分强度；全量 **709 单测通过（7 skipped，0 失败）**。

- **通透/雾面合一 + 推荐标签修复（2026-12-18 16:30，已发 2.27.5-beta）**：用户说明「通透和模糊结合为一个整体，通过滑块调节模糊程度来实现通透/模糊变化」，并要求修复视频中「推荐标签玻璃卡片切换后消失」。① 个性化页风格改回两档「原生 / 玻璃」（移除独立 `styleBlurChip`）；`SettingsStore.visualStyle` 将旧值 2（雾面）归一为 1，旧雾面未自定义模糊时 `personalBlurStrength` 兼容返回 1，实现无感迁移；② `LiquidGlassDrawable` 静态层改为按 `PersonalGlassMode.frostAmountFor(style, blurStrength)` 混合：0 = `drawLiquidStatic`（通透），1 = `drawFrostedStatic`（雾面），中间用 `saveLayerAlpha` 渐变叠加；`styleKey()` 加入模糊百分比，滑块拖动即重算静态层；`PersonalBackgroundLayer` scrim 随强度线性过渡；③ 滑块调到 >0% 时默认关闭实时流光（仍可手动打开）；拖动时调用 `applyGlassBlocks()` 实时刷新整页卡片材质与预览；④ 修复 `MainActivity.highlightHomeNav()`：玻璃风格下不再把导航标签写回原生金线/金字，选中用 `applyGlassAccentBlock(10f)` 保持玻璃胶囊、未选中用 `bg_nav_idle` + 前景柔化灰，切到榜单/分类再切回推荐不再掉玻璃；⑤ 单测 710 全过（7 skipped，0 失败）。APK 18,390,695 B、SHA `9adfcc1f…49ba9`，Release 487591626（prerelease=true，latest 仍 v2.27.0）。

- **弹窗可读性修复（2026-12-18 16:40，已发 v2.27.6-beta）**：用户反馈「模糊后所有的弹窗都会看不清」（截图里公告弹窗透出底层设置页文字）。根因：弹窗走 `alphaBoost=100` 的加实逻辑，但 `LiquidGlassDrawable.drawFrostedStatic` 的磨砂底硬编码 alpha 0x66/0x52/0x6E（约 32–43%），完全没叠加 `alphaBoost`，模糊越高弹窗越透。修复：新增纯函数 `boostedAlpha(base, target, boost)`，`baseAlphas()`（通透）与 `drawFrostedStatic`（磨砂）都按 boost 从卡片值抬向弹窗目标（通透 0xEA/0xDA/0xE2，磨砂 0xE6/0xD8/0xE8，约 85–92% 不透明），磨砂顶部乳雾/高光按 boost 压低至 45% 以免冲淡白字对比度；注释同步更新。覆盖公告/确认/列表弹窗、历史筛选面板、图片查看弹窗；页面卡片 boost=0 观感不变。新增 `LiquidGlassAlphaTest` 3 条；全量 713 单测通过（7 skipped，0 失败）。APK 18,391,155 B、SHA `8c03faac…12c96b`，Release 487603345（prerelease=true，latest 仍 v2.27.0）。

- **页面卡片可读性修复（2026-12-18 17:15，已发 v2.27.7-beta）**：用户截图反馈模糊后设置页、「关于短剧屋」等**页面分组卡片**仍透底、白字看不清（上一版只修了弹窗）。根因：页面卡片 `alphaBoost=0`，`drawFrostedStatic` 磨砂底只有 0x66/0x52/0x6E（约 32–43%）不透明，虚化照片的明暗仍整片透出。修复：新增纯函数 `frostedBoostFor(alphaBoost, blurAmount)`，页面卡片 boost 随模糊强度从 0 线性抬到 `FROST_READABILITY_BOOST=80`（弹窗传 100 取较大值保持原样）；100% 模糊时页面卡片磨砂底约 77–84% 不透明，顶部乳雾/高光按同一 boost 压低 55%，通透（0%）观感不变；`styleKey()` 已含模糊百分比，滑块拖动/重启按新 boost 重建静态层。新增 `LiquidGlassAlphaTest` 第 4 条（0% 不加实、100% 约 77–84%、弹窗恒 100、中间单调）；全量 714 单测通过（7 skipped，0 失败）。APK 18,391,319 B、SHA `c1cc19a1…de0d42`，Release 487640035（prerelease=true，latest 仍 v2.27.0）。

- **诊断日志入口恢复（2026-12-18 17:20，已发 v2.27.8-beta）**：用户澄清此前反馈「设置没找到诊断日志」指设置页根本没有「上传诊断日志」入口。根因：布局模板精简时把 `uploadDiagButton` 及其它冗余控件整体包在 `visibility="gone"` 容器里，只保留 id 供代码绑定，设置页和「关于与更新」分组都看不到。修复：将 `uploadDiagButton` 从隐藏容器移到「关于与更新」分组「站内消息」下方正常显示（`activity_settings.xml`、`layout-round`、`layout-sw600dp` 三套同步），点击仍走原 `confirmUploadDiagnostics()` 确认弹窗与 `PlayerDiagLog.uploadToTerminal` 上传链路。全量 714 单测通过（7 skipped，0 失败）、`assembleRelease` 成功，APK 18,391,755 B、SHA `21253dcc…e48551`，Release 487644200（prerelease=true，latest 仍 v2.27.0）。

- **诊断日志导出（2026-12-18 17:30，已发 v2.27.9-beta）**：用户反馈「我拿不到诊断日志」——自建诊断服务 `121.4.26.60:18766` 只有上传接口、没有给用户的查看/下载途径，而且此前上传成功后 `PlayerDiagLog.uploadToTerminal` 会删除本机已传行，点完上传日志就没了。修复：① 设置页「关于与更新」分组新增 `exportDiagButton`「导出诊断日志」（三套布局 + 新图标 `ic_settings_export`），选择弹窗提供「复制到剪贴板 / 生成分享链接（`DiagUploader.uploadPaste` 走公开粘贴并展示链接）/ 分享文件（FileProvider 共享 `cacheDir/diag-export/短剧屋诊断日志-*.txt`，无分享目标时回退复制文本）」；② 上传成功弹窗新增「复制日志」按钮（上传前先构建报告），`uploadToTerminal` 不再清理本机已传行，磁盘仍由 `DiagLogStore` 按 2000 行/512KB 自动裁剪；③ `buildReport` 的 `--- log ---` 改为优先读取磁盘最近 600 行（含杀进程前记录与结构化事件），不再只看内存缓冲；④ 714 单测全过（7 skipped，0 失败）、`assembleRelease` 成功，APK 18,394,835 B、SHA `188fd39e…f16e71a`，Release 487656107（prerelease=true，latest 仍 v2.27.0）。

- **上游限流缓解（2026-12-18 17:45，已发 v2.27.10-beta）**：用户导出的诊断日志显示 `video_detail` 正常（114 集），但 `preload` / `video-tab` / `primary-a/b/hl/lf` / `video-model` 两轮共 7 条路线全部 `result=empty code=200`（`http=200 bytes=0`），刷新匿名设备身份后仍全空 → 上游对当前设备/出口 IP 的播放接口限流（红果终端亦限流），客户端无法绕过。缓解：① `AppSourceClient.fetchMobileLadder` 记住全局限流截止时间（`System.nanoTime`），15 秒冷却内不再向上游发请求（`throttleRemainingMs` 纯函数 + `ThrottleCooldownTest` 2 条）；② `MobilePlayback.ladder` 新增 `singleRoute` 参数，刷新身份后的第二轮只重试首选 1 条路线（此前再扫全部 7 条），新增 `MobilePlaybackTest.singleRouteRetryOnlyAttemptsOneUpstreamRequest`；③ `error_playback_empty` 文案补充「稍等片刻或切换 Wi-Fi/移动网络」；④ 设置页「播放与画质」分组恢复此前被隐藏的 `playbackProxyButton`「播放代理（实验）」与 `metasecExperimentalSwitch`「MetaSec 真签（实验）」入口（三套布局），可用自建代理换出口 IP 或试新版官方签名（arm64 有效，失败自动回落 V5）；⑤ 717 单测全过（7 skipped，0 失败）、`assembleRelease` 成功，APK 18,395,431 B、SHA `1e52d41a…934da`，Release 487671829（prerelease=true，latest 仍 v2.27.0）。

- **播放协议升级修复（2026-12-18 18:05，已发 v2.27.11-beta）**：用户贴出同源「红果终端」v0.7.6（另一条版本线，非本项目）更新说明「适配最新取流协议与签名」并确认其恢复播放。对照公开仓库 v0.7.6 源码确认：上游播放接口已升级，旧版按 7.4.5.32 / `field21=312` 的 Medusa V5 请求被拒收并返回 HTTP 200 空包（并非账号或设备被封，上一轮「限流」判断需修正为协议/签名过期）。移植三处：① `MobilePlayback` 播放档案改为 `7.4.9.32 / 74932`（详情/搜索/评论仍用 `7.4.5.32`）；② `V5Constants.field21` 312→369；③ `Signer.medusaV5` 补齐设备信封至字段 38（25 位设备令牌 `f5/f16`、启动时间、品牌/型号/屏幕等，`f15` 更新为新结构）。新增/更新测试断言（播放版本 74932、field21 369）；717 单测全过（7 skipped，0 失败）、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、APK 18,396,447 B、SHA `4e1d4708…8b563f`；发 beta Release 487702921（prerelease=true，latest 仍 v2.27.0），交付 `/workspace/短剧屋-v2.27.11-beta-恢复播放适配新协议.apk`；代码+文档推 `mine/main`。

- **启动崩溃自诊断 + v2.29.3-beta（2026-12-19 18:10）**：群友反馈「2.28 能安装但点图标闪一下退回桌面」，仅个别设备、无日志。静态核对 2.27.0→2.28.0 启动路径全部新增同步初始化（PlayerDiagLog.initialize v2.27.9、AppContainer/Room、MetaSecPlayback.bindApp v2.27.10、玻璃背景 v2.27.4+）：未发现确定性 bug，判断为特定设备本地状态（损坏 DB/缓存/存储）或 ROM 兼容，需崩溃堆栈才能定位。即时建议群友先「卸载重装」清残留。新增 `StartupCrashLog`：Application.onCreate 最早期装全局 UncaughtExceptionHandler，崩溃时同步把异常类/message/cause/堆栈(16行)/版本/SDK/机型写入 `filesDir/startup_crash.txt`（8KB 上限，保留原 handler 行为不变）。`PlayerDiagLog.initialize` 灌回历史后并入上次崩溃事件（供上传），`buildReport` 增「--- last startup crash ---」段附完整堆栈（供设置页导出）。新增 `StartupCrashLogTest`（3 例）。729 单测全过（8 skipped，0 失败）、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、APK 18,425,879 B、SHA `2d6ebf59…e5440bd`；发 beta（prerelease=true，latest 仍 v2.28.0），交付 `/workspace/短剧屋-v2.29.3-beta-启动崩溃自诊断.apk`。
- **预约页分段条跟随玻璃外观 + v2.29.2-beta（2026-12-19 12:50）**：用户实测 v2.29.1-beta 反馈两点：① 分段条（广场/待上线/已上线）容器在玻璃风格下仍是实心黑底（`bg_mine_seg_bar` #141416）；② 点击分段项后选中块变纯黄（`highlightTabs` 用 `bg_history_filter_confirm`=accent 金黄，且在 onCreate/点击时 `setBackgroundResource` 把基类异步挂的玻璃覆盖冲掉）。修复：`ReservationsActivity.highlightTabs()` 按 `PersonalGlassMode.glassEnabled` 双态——玻璃用淡玻璃容器 `bg_segment_bar_glass`（新增 #26FFFFFF+白描边）+ 选中 `bg_top_tab_active_glass`（灰白半透明）+ 未选中 `bg_top_tab_idle`（透明）+ `GlassForeground.frostedColor` 白字；非玻璃维持 `bg_mine_seg_bar`+金黄；覆写 `onGlassApplied()` 并在 `onResume()` 重放 `highlightTabs()`，解决异步玻璃挂载与前景白化覆盖导致样式错乱。726 单测全过（8 skipped，0 失败）、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、APK 18,424,895 B、SHA `7365fa31…c5830c`；发 beta（prerelease=true，latest 仍 v2.28.0），交付 `/workspace/短剧屋-v2.29.2-beta-预约页分段条玻璃修复.apk`。
- **预约卡片透明与相关季预约按钮修复 + v2.29.1-beta（2026-12-19 12:10）**：用户实测 v2.29.0-beta 反馈两点。① 预约广场卡片不透明：item_reservation.xml 根布局用 `bg_panel`（#E6141414，90% 不透明），背景模糊透不出、与全 App 通透风格不一致；改为 `bg_row`（默认透明 + 按压半透明反馈），与首页卡片一致。② 相关季待上线剧详情页无预约按钮：截图「庆世少宗主又把反派亲哭了第二季 / 第2季·待上线 / 立即播放+空选集」，从相关季点入时 `RelatedWork` 缺 `explicitlyUpcoming`、`DetailActivity` 缺 `relatedById` 映射，跳转未带 `EXTRA_EXPLICITLY_UPCOMING` 而走普通加载；对照红果终端 v0.7.7：`RelatedWork` 加 `explicitlyUpcoming`（content_type=1007 或带 subscribe_item），`RelatedWorks.toRelatedWork` 计算填充，`DetailActivity` 加 `relatedById = rows.associateBy{id}` 且相关剧点击传 `EXTRA_EXPLICITLY_UPCOMING`/`EXTRA_UPCOMING_HINT`（hint 用 work.label），`applyUpcomingMode` 据标记显示预约按钮并跳过普通加载；预约广场入口原本已正确带标记。③ 新增 `RelatedWorksTest.parse_upcomingByType1007OrSubscribeItem`；726 单测全过（8 skipped，0 失败）、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、APK 18,423,983 B、SHA `312a8f8f…0ca05a`；发 beta（prerelease=true，latest 仍 v2.28.0），交付 `/workspace/短剧屋-v2.29.1-beta-预约卡片透明与相关季预约修复.apk`。
- **新增新剧预约功能 + v2.29.0-beta（2026-12-19 10:05）**：用户要求借鉴同源「红果终端」预约功能，确认其最新 tag v0.7.7 才加入完整预约（详情页预约按钮 + 三 tab 预约页 + 上线提醒通知 + 我的入口），本项目原仅底层有 `reservations()` 读取与相关文案、无 UI。采用「核心闭环先行、上线提醒后续」两步策略：① 数据层完整移植 v0.7.7：`RedfruitCloudLibrary` 新增 `RedfruitReservationTab`(ONLINE/COMING/DISCOVER/EDITOR_DISCOVER/ONLINE_UNREAD_SUMMARY)、`RedfruitReservationPage`、`setReservation`(POST `uncover_subscribe/v1`, op_type 1/2, item_type=18)、`deleteReservations`(`subscribe/delete/v1`)、`reservationsPage`(带 tab_type/is_online/version=1)、`discoverReservations`(广场空降级精选)、`reservationUnreadSummary`；扩展 `RedfruitReservation` 字段与 `parseReservations`，补 `explicitBoolean`/`reservationSubTitle`/`reservationHotText`，companion 由 private 改公开暴露常量；`AccountManager` 加对应 5 个转发；新增 5 个单测覆盖写入路径/op_type/分页/广场降级。② UI 层按本项目玻璃风格简化实现（不依赖通知模块）：新建 `ReservationsActivity`（广场/待上线/已上线三段 + 分页加载 + 空态/游客引导 + 预约/取消/删除）+ `activity_reservations.xml`/`item_reservation.xml` + `strings_reservations.xml` + `ic_reservation_bell`；详情页新增 `EXTRA_EXPLICITLY_UPCOMING` 等 5 个常量、`reserveAction`/`upcomingNotice`，未上线剧隐藏播放选集只显示预约；「我的」页三套布局加 `mineReservationCard` 入口并异步拉云端未读摘要。③ 725 单测全过（8 skipped，0 失败）、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、APK 18,423,615 B、SHA `c723159a…c01d2`；发 beta Release（prerelease=true，latest 仍 v2.28.0），交付 `/workspace/短剧屋-v2.29.0-beta-新剧预约功能.apk`。上线提醒通知（JobService/通知渠道）留待第二步。
- **分类错显推荐内容与空分类异常修复 + v2.28.1-beta（2026-12-18 19:30）**：用户截图反馈「真人剧 魔幻剧推送异常」。① 真人剧错显推荐：冷启动 `categories` 仅兜底「推荐+榜单」，切到分类页时 `resolveSelectedCategoryId` 因无题材芯片返回旧值 `recommend`，`restoreHomeFeedMemoryIfPresent` 命中并恢复推荐流快照（Banner + 为你推荐）；随后 `ensureCategoryChipsIfNeeded` 后台拉到题材后只重绘芯片并高亮「真人剧」，列表未重载。修复：新增 `HomeNavPolicy.canRestoreSnapshot(nav, categoriesReady)`（分类页未就绪不恢复快照，等分类加载后按真实分类加载）；`ensureCategoryChipsIfNeeded` 若选中分类变化则清列表重新加载；`buildHomeRowsForRestore` 分类快照找不到分类时不再回退成推荐布局，保留快照分类标题重建；`loadSelectedCategory` 分类无兜底时直接返回不误拉推荐。② 魔幻空分类：线上探针证实 `category_dim_theme=cate_9164`（魔幻）上游 code=0 正常返回 0 条、has_more=false，其余 25 个题材均有数据（动作/冒险/爱情等 19–24 条）。原 `fetchCategory` 在 items 与 categories 均空时抛「分类未返回内容」，界面误报「网络异常，请重试」。修复：带筛选条件的请求正常返回空列表时返回空 `CatalogPage`，界面显示「该分类暂时没有内容」；`showHome`/`selectHomeNav` 异常分支改用 `feedItems.isNotEmpty()` 判断是否有真实内容（标题行不再被当成已有内容只弹 Toast）；`loadHomeNavigation` 分类拉取失败且无题材时抛网络异常。③ 新增 `LiveCategoryProbe`（`HONGGUO_LIVE_PROBE=1` 才运行）与 `HomeNavPolicyTest.categoryRestoreWaitsUntilGenresLoaded`；720 单测全过（8 skipped，0 失败）、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、APK 18,400,235 B、SHA `acd9a512…900b5`；发 beta Release（prerelease=true，latest 仍 v2.28.0），交付 `/workspace/短剧屋-v2.28.1-beta-分类错显与空分类修复.apk`。
- **设置转场与分类选项修复 + 正式版 v2.28.0（2026-12-18 19:05）**：用户视频反馈「进入设置的动画出了问题」「分类也有问题，有时候要刷新了才能显示选项」。① 设置转场：根因是 `WatchDisplayActivity.onResume` 在窗口尚未完成首次遍历时就启动 `PageAnim.playEnter`，首帧布局/玻璃/背景预渲染耗在动画计时内，录屏只见 1 帧半页随后直接终态；且设置项 15 次串行 `first()` 在动画期间才回填，右侧数值先空后弹。修复：基类新增 `deferEnterAnimation()/releaseEnterAnimation()` + `OnPreDrawListener` 首帧预绘后再播；`SettingsStore.settingsPageSnapshot()` 单次 DataStore 读取并由 `SettingsActivity` 预填所有数值/开关后放行动画；`PersonalBackgroundLayer` 增加最近一次背景合成缓存跨 Activity 复用；`refreshPersonalizationStatus` 优先同步读 `PersonalLookCache`。② 分类选项：根因 `homeCategories()` 失败时返回仅「推荐+榜单」兜底，`ensureCategories` 仍置 `categoriesReady=true` 且覆盖已有题材；之后进入分类页 `selectHomeNav` 恢复内存快照直接 return，芯片永远空着直至下拉刷新。修复：新增 `HomeNavPolicy.categoriesReady/mergeCategories` 纯函数（刷新失败保留旧题材、无题材不置就绪），`ensureCategories` 改用并返回是否就绪；`selectHomeNav` 快照恢复后调用 `ensureCategoryChipsIfNeeded()` 后台补拉并重绘。③ 升正式版 v2.28.0 / 151（`AppReleases` 首条正式说明），718 单测全过（7 skipped，0 失败）、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、APK 18,399,475 B、SHA `0fc16966…596c9f`；发正式 Release 487767553（prerelease=false，`releases/latest` 指向 v2.28.0），交付 `/workspace/短剧屋-v2.28.0-正式版-播放协议适配与转场分类修复.apk`。

### 2.6 诊断与隐私（`docs/compatibility.md`）
- 诊断 NDJSON 本机落盘 `filesDir/diagnostics.ndjson`（超限裁剪），仅用户确认后上传。
- 正式通道默认 `http://121.4.26.60:18766` → `POST /terminal/upload/diagnostics`，`{code:200}` 成功；`HG_DIAG_UPLOAD_URL` 可覆盖，设空降级公共粘贴。**APK 不含上传密钥/Cookie**。Android 9+ 仅对该 IP 放行明文 HTTP。

### 2.7 上游接口巡检（`docs/upstream-contract.md`）
- GitHub Actions `upstream-contract.yml`，每天 UTC 00:17（UTC+8 08:17）+ 手动触发；检查公开契约 CI 与最多 4 条配置线路（`HONGGUO_CONTRACT_TARGETS` Secret，JSON 数组）。

### 2.8 转场与交互
- `ui/PageAnim.kt` / `WatchMotion.kt`：应用内自绘转场，不依赖系统窗口动画；设置系平移、账号缩放淡入淡出；「显示与交互 → 过渡效果」可一键关闭。
  - ⚠️ **按压回弹的时序陷阱（v2.12.1-beta 修复）**：`press()` 是短动画，手指快速划过时 `DOWN→CANCEL` 可能不足一帧，此时 `scaleX` 仍是 1f。旧的 `release()` 据此 early-return，press 随后跑完就把卡片永久停住（「划过不回弹」）。修复：`release()` 必须先 `finish()` 该视图上未完成的动画、再以终态为起点回弹。**改这里务必保持「先收尾旧动画、再读 scale」的顺序。**
  - **手感参数（v2.12.6-beta 重做）**：`PRESS_MS=90 / PRESS_SCALE=0.96 / RELEASE_MS=120 / RELEASE_QUICK_MS=80 / BUMP_MS=150`。
    - 旧组合是 `70ms 缩到 0.95 + 190ms easeOutBack 回弹`：`easeOutBack` 前 40% 时间走完 96% 行程，剩余 110ms 几乎不动，但过冲被摊到 0.5% 肉眼不可见 → 「弹完了还黏一截」，即用户反馈的「回弹卡卡的」。
    - 现在统一用 `easeOutQuad`（起步快、尾段匀速、无尾滞），总时长 210ms。
    - `press()` **不做硬归位**：从视图当前真实 scale 平滑接手，连按不会「先弹回 1 再缩下去」；只有 scale 落在 `[0.9, 1.05]` 之外（列表复用等异常残留）才强制归位。
    - `attachPressFeedback` 区分 `UP`（正常回弹）与 `CANCEL` / 超 slop 的 `MOVE`（`releaseQuick` 80ms），列表滚动时卡片不会边滑边缩放。
  - **转场时长（v2.12.6-beta 收敛）**：`PageAnim` 进入 300→230ms、退出 250→190ms，`easeOut` 由 `pow(1.8)` 改二次缓出；主页淡出 100→90ms、淡入 190→170ms。低帧率手表上减少整页位移的跳格与尾滞。
  - **启动页**：`SplashActivity` 原用 `View.animate()`，在 `animator_duration_scale=0` 的 ROM 上会硬闪；已改为 `WatchMotion.bump`，与全局动效同一套自驱计时。
- 「退出后保留后台」默认开：只回表盘、进程保留，重进恢复上次页；超 30 分钟按新使用处理。
- 选集从 143 起的偏移 bug 已修（v2.9.9）：整季集号按片源偏移自动平移回第 1 集，分集 ID 不变。

---

## 3. 版本发布数据（线上实测）

| 项 | 值 |
|---|---|
| 最新正式版 | **`v3.1.1`**「正式版：历史版本列表只保留可下载版本，已下架版本不再展示与回退」发布 2026-12-25（Release id 496911429，prerelease=false，`releases/latest` 指向它）；此前 `v3.1.0`「正式版：播放页新增「定时停止」」发布 2026-12-25（Release id 496902282）；此前 **`v3.1.0`**「正式版：播放页新增「定时停止」，自选时长/集数到点自动暂停（汇总 v3.1.0-beta 两次构建）」发布 2026-12-25（Release id 496902282，prerelease=false，`releases/latest` 指向它）；此前 `v3.0.0`「3.0.0 大版本：Agent 智能推荐上线、偏好实时 3:1 混排、通透玻璃全面修复」发布 2026-12-24（Release id 495976826）；此前 **`v2.30.0`**「正式版：新剧预约上线，平板播放/转场修复，启动问题与偏好损坏自愈（汇总 v2.29.0-beta~v2.29.7-beta）」，发布 2026-12-19（Release id 489168948，prerelease=false，`releases/latest` 指向它）；此前 `v2.28.0`「正式版：播放服务协议升级 + 设置转场与分类加载修复」（Release 487767553）、`v2.27.0`「正式版：历史版本一键回退 + 过渡效果开关移入「显示与交互」分组（汇总 v2.26.6-beta~v2.26.7-beta，玻璃回退到 v2.26.0 观感）」，发布 2026-12-18（Release id 487372296，prerelease=false，`releases/latest` 指向它，实测资产 digest 与本地一致）；此前 `v2.26.0`「正式版：瀑布流 / 宫格 / 列表三布局升级 + 镂空透明图标（汇总 v2.25.2-beta~v2.25.7-beta）」，发布 2026-12-17（Release id 485982965）；此前 `v2.25.1`「正式版：修复更新通道严格隔离」（Release 485863487）、`v2.25.0`「正式版：刷剧推荐重做 + 切集更顺滑 + 更新通道控件（汇总 v2.24.2-beta~v2.24.9-beta）」（Release 485772791）、`v2.24.1`「修复：站内通知弹窗适配原生 / 玻璃 UI」（Release 484104205）、v2.24.0「应用内站内通知上线」（Release 484089859）、 v2.23.0「全设备适配 + 个性化玻璃外观 + 下载提速」（Release 483340664）、v2.12.0「新图标、全局动效、更新通道」发布 2026-12-13 |
| 最新预发布 | 本地 `v3.1.0-beta` 已转正并入 `v3.1.0`；GitHub 仅保留里程碑预发布，其中最高版本为 `v2.29.7-beta`「修复 OPPO Watch 2 等非 Wear OS 手表启动崩溃（Wear 共享库缺失）」，versionCode 160，发布 2026-12-19（Release 489160537，prerelease=true）；此前 `v2.29.6-beta`、`v2.29.5-beta`、`v2.29.4-beta`、`v2.29.3-beta`、`v2.29.2-beta`、`v2.29.1-beta`、`v2.29.0-beta`、`v2.28.1-beta` |
| 资产 | `hongguo-watch-3.1.1-universal.apk`，18,447,107 B（正式版）；此前 `hongguo-watch-3.1.0-universal.apk`，18,477,299 B（正式版）；此前 `hongguo-watch-3.0.0-universal.apk`，18,470,607 B（正式版）；此前 `hongguo-watch-2.30.0-universal.apk`，18,432,451 B（正式版）；此前 `hongguo-watch-2.29.7-beta-universal.apk`，18,432,179 B（beta）；`hongguo-watch-2.27.2-beta-universal.apk`，18,384,283 B（beta）；此前 `hongguo-watch-2.26.3-beta-universal.apk`，18,382,271 B（已撤 Release） `hongguo-watch-2.26.2-beta-universal.apk` 18,380,915 B（已撤 Release）、`hongguo-watch-2.26.1-beta-universal.apk` 18,502,992 B（已撤 Release）、`hongguo-watch-2.26.0-universal.apk` 18,380,519 B（正式版）、`hongguo-watch-2.25.7-beta-universal.apk` 18,380,435 B、 `hongguo-watch-2.25.6-beta-universal.apk` 18,457,868 B、`hongguo-watch-2.25.5-beta-universal.apk` 18,543,364 B、`hongguo-watch-2.25.4-beta-universal.apk` 18,541,488 B、`hongguo-watch-2.25.3-beta-universal.apk` 18,541,204 B、`hongguo-watch-2.25.2-beta-universal.apk` 18,540,780 B、`hongguo-watch-2.25.1-universal.apk` 18,539,480 B（正式版）、`hongguo-watch-2.25.0-universal.apk` 18,539,288 B、 `hongguo-watch-2.24.9-beta-universal.apk` 18,538,852 B、`hongguo-watch-2.24.7-beta-universal.apk` 18,533,560 B（beta；再此前 `hongguo-watch-2.24.6-beta-universal.apk` 18,533,276 B、`hongguo-watch-2.24.5-beta-universal.apk` 18,534,605 B、`hongguo-watch-2.24.4-beta-universal.apk` 18,533,165 B、`hongguo-watch-2.24.3-beta-universal.apk` 18,530,677 B、`hongguo-watch-2.24.2-beta-universal.apk` 18,528,021 B；正式版资产仍 `hongguo-watch-2.24.1-universal.apk` 18,527,745 B，含 armeabi-v7a + arm64-v8a） |
| 本地交付 APK | 最新 `/workspace/短剧屋-v3.2.4-正式版.apk`，16,945,952 B（3.2.4 正式版）；此前 `/workspace/短剧屋-v3.2.3-正式版.apk`、`/workspace/短剧屋-v3.2.2-正式版.apk`、`/workspace/短剧屋-v3.2.1-正式版.apk`、`/workspace/短剧屋-v3.2.0-正式版.apk`、`/workspace/短剧屋-v3.1.1-正式版.apk`，18,447,107 B（正式版）；此前 `/workspace/短剧屋-v3.1.0-正式版.apk`，18,477,299 B；此前 `/workspace/短剧屋-v3.0.0-正式版.apk`，18,470,607 B；此前 `/workspace/短剧屋-v2.30.0-正式版.apk`，18,432,451 B（正式版）；此前 `/workspace/短剧屋-v2.27.3-beta-雾面外观.apk`，18,387,735 B（beta 验证用）；此前 `/workspace/短剧屋-v2.27.2-beta-CD56Max修复.apk` 18,384,283 B、`/workspace/短剧屋-v2.27.0-正式版.apk`，18,382,379 B（正式版）；此前 `/workspace/短剧屋-v2.26.3-beta-液态玻璃增强.apk`，18,382,271 B（玻璃已回退）、`/workspace/短剧屋-v2.26.2-beta-回退图标改动.apk` 18,380,915 B、`/workspace/短剧屋-v2.26.1-beta-手机图标修复.apk` 18,502,992 B（均已撤 Release）、`/workspace/短剧屋-v2.26.0-正式版.apk` 18,380,519 B（正式版） |
| SHA-256 | `e8458f4471dd2b1610024b2a48f43c54b93e8d63f229142fe87d96e60111e917`（v3.1.1 正式版资产）、`122bbdbd9940cad4057fc65d93d02c95b7ccdead99606cb6f36153dff7d81b19`（v3.1.0 正式版资产）、`637a6d3e1122dc69dca1ed864b2a19c99646d9eb1bfeeff9a96c06bb5fc9ea1c`（v3.0.0 正式版资产）；此前 `7117a43165108ef95cb93a35fe990c0525de4cc03ab2d75d2ef9319bb2b9e12d`（v2.30.0 正式版资产）、`d3d1bf55f3a4af14027d2703da500d6c3b7a113d36ac592c445c70851bde43f6`（v2.29.7-beta 资产）；此前 `31dd88fb8f3b854ac2c7ea808fddbc286309721371e13b3bc740308d5acf7e96`（v2.27.3-beta 资产）；此前 `d208813f9f82368ee206063de8b87a1eb1bd1b4b588bcc4491cb4586740beb96`（v2.27.2-beta 资产）、`208bc77f71dba47200763207db466d62e2be0a11ec5e9339bd394d0e9f452d01`（v2.27.0 正式版资产）；此前 `1f1c1e7049903d5d1f9e45ce05fc82355d98a5c32b9823202729fb425778b673`（v2.26.3-beta 资产，玻璃已回退）；此前 v2.26.2-beta `2635945a4d55ff8771a915b1e8c1d296879ee1af2932e2ed11f604ee1a7c3f36`、v2.26.1-beta `c5a39c64e3127a50837fed36655acad599896c6a65f7bea88c0b5dfc86b4f921`、v2.26.0 正式版 `c9fc4c90a25434d892537be4987d0ea6ed9bc2a616c556aaf4446528c0de0360` |
| 签名指纹 SHA-256 | `33:B2:1E:34:D8:19:88:2B:C0:77:D9:0F:FF:82:5D:0A:59:F7:D7:C5:C2:FE:E4:2B:0F:DB:86:65:73:0D:17:60` |
| 签名方案 | Releases/debug/无正式钥的 release 统一用 `signing/debug.keystore`（公开，可覆盖安装）；正式钥走 `WATCH_RELEASE_*` |
| 校验文件 | 见 Release 资产与本文 SHA-256（dist 为本地临时目录，不入库） |

> 通道隔离说明（v2.25.1 起）：`prerelease=true` 的 Release **不会**被 `releases/latest` 返回。正式版通道只检查正式版（`releases/latest`）；测试版通道只从 `/releases` 列表里挑纯预发布版（beta/rc），**不会把正式版当作测试版更新**，没有新的 beta 时提示已是最新测试版。默认正式包为正式通道、beta 包为测试通道。

> 发布流程：改 `app/build.gradle.kts` 版本号 → `AppReleases.kt` 加日志 → `./gradlew :app:assembleRelease`（**别跑全量 test，proxy 模块有既有错误**）→ 上传 APK 到 GitHub Release → 更新 `SHA256SUMS.txt` → 覆盖安装验证签名一致。

---

## 4. 版本历史（1.0 → 2.11.3，来源 `AppReleases.kt`）

| 版本 | 标题 | 版本 | 标题 |
|---|---|---|---|
| 2.11.3 | 全新应用图标 | 2.10.7 | 手机与 WearOS 适配 |
| 2.11.2 | 下载速度实时可见 | 2.10.6 | 在线检查更新回来了 |
| 2.11.1 | 更新页视觉小优化 | 2.10.5 | 页内动画补全 |
| 2.11.0 | 更新改为独立页面 | 2.10.4 | 清理早期残留 |
| 2.10.9 | 后台下载不再中断 | 2.10.3 | 我的页补回继续播放 |
| 2.10.8 | 修复下载卡在 0% | 2.10.2 | 重进不再弹回首页 |
| 2.10.1 | 退出后保留后台 | 2.10.0 | 继续播放上移到我的 |
| 2.9.9 | 选集集号纠偏 | 2.9.8 | 设置项归位与更新群区分 |
| 2.9.7 | 清晰度五档与 bytevc2 | 2.9.6 | 群内更新与源码声明 |
| 2.9.5 | 本地更新 | 2.9.4 | 过渡开关 |
| 2.9.3 | 转场打磨 | 2.9.2 | 转场重做 |
| 2.9.1 | 转场调校 | 2.9 | 转场与图标 |
| 2.8 | 统一返回 | 2.7 | 返回与淡入 |
| 2.6 | 设置重构 | 2.5 | 新标识与柔和转场 |
| 2.4.2 | 账号入口与转场 | 2.4.1 | 瀑布流修复 |
| 2.4 | 真瀑布流 | 2.3 | 自有日志 |
| 2.2 | 全新视觉 | 2.1 | 布局重构 |
| 2.0 | 三 Tab 改版 | 1.9 | 预览稿改版 |
| 1.8 | 四 Tab 版 | 1.7 | 海报布局 |
| 1.6 | 开源致谢 | 1.5 | 选集稳定版 |
| 1.4 | 选集修复 | 1.3 | 独立包名 |
| 1.2 | 黑金主题 | 1.1 | 黄白主题 |
| 1.0 | 首个定制版 | | |

> 完整逐条更新内容见 `app/src/main/java/com/duanjuwu/watch/data/AppReleases.kt` 和 GitHub Releases。

---

## 5. 核心源码地图

| 目录 | 职责 | 关键文件 |
|---|---|---|
| `data/` | 数据、仓库、更新、下载 | `RemoteUpdate` `UpdateApkInstaller` `UpdateDownloadManager` `UpdateDownloadService` `AppReleases` `ContentRepository` `LocalLibrary` `SettingsStore` `AppSourceClient` |
| `data/sync/` `data/redfruit/` `data/db/` `data/cache/` | 同步、红果账号、数据库、缓存 | 按子目录 |
| `ui/` | 页面与适配 | `MainActivity` `UpdateActivity` `SettingsActivity` `PlayerActivity` `DetailActivity` `DeviceForm` `WatchUi` `WatchDisplayActivity` `PageAnim` `SplashActivity` |
| `player/` | 播放器内核与交互 | `PlayerKernel` `MediaCodecCaps` `IjkPlayerEngine` `VideoDataSource` `DanmakuOverlayView` `PlayerGestureArbiter` `WatchDecodePolicy` |
| `upstream/` | 上游接口与解码 | `UpstreamEndpoints` `RemoteVideo` `PlaybackModels` `ByteVc2Support` `Signer` `AesV3` `MetaSecPlayback` |
| `res/values/` | 文案样式 | `strings.xml`（含 update_* 系列）`themes.xml` `colors.xml` |

---

## 6. 关键决策与已知限制

- **在线更新**：应用内检查 + 应用内下载 + 启动静默检查；镜像优先、直连兜底（用户 2026-12-12 确认）。
- **适配**：单 APK 基础适配，不为 WearOS/方屏单独出包。
- **开源**：GPL-3.0，保留上游署名与第三方许可（`third_party/`）。
- **非官方**：与红果短剧官方无隶属/授权；上游接口可能变化，不保证片源永久可用。
- **不提供**后台连播/保活；跨季连播仅在同标题+连续季号+唯一可播候选时执行，只预取元数据不预取视频流。
- **bytevc2**：v3.1.5-beta 起改为**内置 FFmpeg 7.1 + bvc2 软解**（C2 方案），arm64 可用时默认开；bvc2 解码失败仅当次进程停用，并越级到最低非 bvc2 档兜底（详见第 10 节）。非 arm64 仍无解。

## 7. 待办 / 已知问题

- [x] `README.md` 的「2.10.4 起已移除应用内检查更新」过时文案已修正为在线更新说明（B 端 2026-12-13）。
- [x] `dist/SHA256SUMS.txt` 已同步（本地临时目录，不入库；以 Release 资产与本文 SHA-256 为准）。
- [ ] 两个 WorkBuddy 的具体功能开发任务待用户分派。
- [ ] **bvc2 软解待解（A 端 2026-12-25）**：某剧 480p bytevc2 等 10 秒无首帧（已出 video size、无解码帧），需 3.1.17 过滤后的 `ijk|` 原生日志定因；暂时自动越级 1080p 软解播放。修通后把实验线转正式版替换 v3.1.1。

---

## 8. 资料源索引（改文档时对照原文）

`README.md`（概述/安装/FAQ）· `CONTRIBUTING.md` · `SECURITY.md` · `HANDOFF.md`（协作）· `docs/install.md` · `docs/compatibility.md` · `docs/account-sync.md` · `docs/video-cache.md` · `docs/upstream-contract.md` · `signing/README.md` · `third_party/*-NOTICE.md` · `app/src/main/java/com/duanjuwu/watch/data/AppReleases.kt`（版本日志）。

## 9. 同步校验（每次工作前后必跑）

```bash
bash scripts/sync-check.sh
```

自动核对：工作区干净 · 本地=远端 main · 版本三处一致（gradle/AppReleases/Release tag）· `PROJECT.md`/`HANDOFF.md` 远端可访问 · 署名正确 · token 未落盘。**退出码 0 才算同步完成。**

---

## 10. bytevc2（VVC 变体）内置软解（C2 方案，2026-12-25）

**背景**：部分剧集服务端只给 bytevc2（bvc2，字节私有 VVC 变体）低清档 + bytevc1（HEVC）1080p 高档；手表无系统 VVC 解码器，原策略只能走「1080p（硬扛）」。v3.1.4-beta 的 B 参数实验（8 组业务参数全部失败/被上游拒绝，`lowNonBvc2=0`）确认无法让服务端下发非 bvc2 低清档，用户选择 C2：在 IJK/FFmpeg 7.1 中内置 bvc2 软解。若最终不可行再退回 D（硬扛降温）。

**原生侧**（重建步骤见 `scripts/native-bvc2/README.md`，脚本/补丁均在该目录）：
- FFmpeg 7.1（ShikinChen `ff7.1--ijk0.8.8`）+ bvc2 补丁（`apply_bvc2.py`，源自 librempeg / wxyzh/ffmpeg-bvc2）；`mov.c` 不把 `bv2C` 当 extradata，参数集关键帧内带内读取。
- IJK 三件 so 重链：`libijkffmpeg.so`（whole-archive 全部 FFmpeg 静态库，含 `ff_bvc2_decoder`/`ff_vvc_parser`/`ff_hevc_parser`，**不含** `*_mediacodec`）、`libijksdl.so`、`libijkplayer.so`；`ijkcrash.c` 原生崩溃记录器（写 `files/ijk_crash.txt`）。
- 关键坑（都踩过）：BVC2 枚举必须放视频编码末尾；`codec_desc.c` 描述符必须按枚举升序（否则二分查找返回 NULL 崩在 `ff_decode_preinit`）；禁用 `hevc_mediacodec` 会连带关掉 `hevc_parser`，必须显式 `--enable-parser=hevc`；`ff_ffplay.c` 原来无视 `mediacodec=0` 强制选 `*_mediacodec`，已改为仅在显式开启时生效；FFmpeg 7.1 缺 ijk 自研协议（`protocols.c`/`allformats.c` 补回）。

**应用侧**：
- `upstream/ByteVc2Support.kt`：用户开关默认开，仅 `arm64-v8a` 且内置软解可用时生效；`blockForSession()` 只停用当前进程，不改设置页。
- `upstream/CodecLabels.kt`、`PlaybackModels.kt`：bvc2 标签归一 `bytevc2`，解析保留档位。
- `upstream/StreamFailover.kt`、`data/AppSourceClient.kt`：`avcOnly` 下放行内置软解 bvc2（AVC/HEVC 优先），`selectFromLadder` 对 bvc2 走 IJK 软解。
- `ui/PlayerActivity.kt`：选到 bvc2 强制 IJK + 软解；失败/首帧超时（bvc2 10s、1080p 软解 8s、其余 3.5s）统一走 `prepareBvc2Fallback`：标记本集失败档 → 会话停用 bvc2 → 若上限内无非 bvc2 档，自动越级到最低非 bvc2 档（如 1080p bytevc1），不弹确认、不报无片源。
- `player/IjkPlayerEngine.kt`：`find_stream_info=0`（MP4 moov 已含参数，省掉逐样本 Java 解密探测，prepare 从 3~10s 降到毫秒级）；prepare 看门狗（首会话 25s、之后 12s），超时抓原生日志并回退。
- 诊断：`player/NativeLogDump.kt` 抓本进程 `ijk|` logcat，过滤 `FFP_MSG_*` 等刷屏、相邻去重、优先 error/decode/vvc 行；`PlayerDiagLog` 启动时并入 `ijk_crash|` 行。

**版本演进（实验线，均未发 Release）**：v3.1.5-beta C2 首版 → 3.1.6 avcOnly 误拒 → 3.1.7 诊断+回退 → 3.1.8 回退被 avcOnly 拦死 → 3.1.9 补回 ijk 协议（修复全部 -10000）→ 3.1.10 崩溃记录器 → 3.1.11 描述符空指针 → 3.1.12 去 bv2C/禁 mediacodec → 3.1.13 补回 hevc parser + 修解码器误选 + prepare 看门狗 → 3.1.14 关 find_stream_info（bvc2 首次实测 1.1~1.6s 出帧）→ 3.1.15 冷启动首个 prepare 放宽 25s → 3.1.16 bvc2 首帧 10s + 越级兜底 → **3.1.17 1080p 首帧 8s + 诊断过滤**。

**已验证 / 未解**：480p bvc2 软解在首部剧 1.5s 出帧；另一部剧 480p bvc2 10s 无首帧（onPrepared 已完成、有 video size、无解码帧），待 3.1.17 过滤后的原生日志定因；该剧当前自动越级 1080p bytevc1 软解（632ms）可看。

### 10·B、并行线：W527「Librempeg」独立 bvc2 管线（外部 Agent 产物，2026-12-26 已合并为 v3.1.20-beta）

- 用户转来另一个 Agent 基于 3.1.17/3.1.18 线做的测试包 `短剧屋-v3.1.18-beta-W527解码器测试.apk`（versionCode 199，同签名可覆盖）；只有 APK，**无源码**，远端 `mine/main` 无对应提交。
- 该包不走 IJK 内置解码，而是新增独立管线：`libhg_bvc2.so`（裁剪版 FFmpeg 7.1.4，含 `ff_bvc2_decoder`/`ff_cbs_type_bvc2`，导出 `Java_com_hongguo_watch_player_ByteVc2Native_*`：create/decode/receive/flush/copyYuv/renderYuvToSurface）+ Java 层 MP4 解封装（`ByteVC2 MP4 delegate`/extractor/`Mp4Box`/`seekMap`）+ `ByteVC2SoftwareRenderer`（YUV→Surface 渲染 + 帧率统计），IJK 仅作其它编码兜底。
- 设置文案：「64 位 ARM 进程播放 720p 及以下 ByteVC2 时优先用 Librempeg，在线和带编码记录的缓存都支持。播放器界面和其它编码沿用原有方案」；限制：仅 64 位 ARM、仅 ≤720p、明确 `Encrypted ByteVC2 is not supported`（不解 CENC 加密流）、失败/首帧超时仍回退其它编码。
- 对比主线：主线 IJK+FFmpeg 7.1 复用现有 MediaCrypto 解密链路，支持加密在线 bvc2（用户已实测 480p 可播），但 VVC 解码在个别剧仍无帧；W527 线解码/渲染/缓存独立、但拿不到加密流，且无我的 3.1.18/3.1.19 修复（403 换签名重试、切集越级兜底）。
- **已合并（2026-12-26，v3.1.20-beta / 201）**：对方之后补发完整源码（基线 a1ba1e1，提交 38e4eea，`git archive` 包），已作为分支 `w527-merge` 合入 main，并保留我方 3.1.19 修复。合并要点：`PlayerActivity.kt` 采用 W527 的 ByteVC2 优先 Librempeg 路由（`ensureByteVc2Decoder`/`useLibrempeg`：仅 64 位 ARM + `libhg_bvc2` 成功装载 + ≤720p 时 Librempeg+Media3），IJK 内置 bvc2 软解与失败越级逻辑保留兜底；新增 `player/Bvc2ExtractorsFactory.kt`（MP4 采样条目 m1v 伪装 + 8MiB 索引上限）、`player/ByteVc2VideoRenderer.kt`（Media3 DecoderVideoRenderer，2 解码线程/4 in/4 out，YUV→Surface）、`cpp/bytevc2_jni.cpp`、`jniLibs/arm64-v8a/libhg_bvc2.so`（上游 PR #140 原始字节）、`scripts/build-bytevc2-android.sh`、`third_party/LIBREMPEG-BVC2-NOTICE.md`。
- **合并冲突**：`app/build.gradle.kts`（版本升 201/3.1.20-beta）、`AppReleases.kt`（新增 3.1.20 汇总，保留 3.1.19/3.1.18/3.1.17 条目）、`PlayerActivity.kt` companion（同时保留 `MAX_SOURCE_REFRESH_RETRIES`/`SOURCE_REFRESH_DELAY_MS` 与 `bvc2PreparedOnce`）、`HANDOFF.md`/`PROJECT.md`（取 3.1.19 版文档并追加本段）。

### 10·C、v3.2.0 正式版融合（2026-12-28）

- 收到外部 Agent 的 `短剧屋-v3.1.2-beta-圆屏首页适配-源码.zip`（基线 `v3.1.1` / `bfeb250`，versionCode 183），相对 v3.1.1 仅新增 `ui/RoundHomeLayoutPolicy.kt`、`RoundHomeLayoutPolicyTest.kt`、`docs/round-screen-home.md`，并修改 `MainActivity.kt`、`WatchUi.kt`、`AppReleases.kt`、`build.gradle.kts` 与两份文档。
- 主线 `v3.1.20-beta` 的 `MainActivity.kt`/`WatchUi.kt` 与 v3.1.1 逐字节一致，故零冲突并入；新增 `WatchUi.useCompactRoundHome()`（圆屏且高度 ≤320dp 进入紧凑首页），单测 801 项 0 失败（8 项在线探测跳过）。
- 升 **v3.2.0 / versionCode 202 正式版**，GitHub Release 已发布，APK `dist/hongguo-watch-3.2.0-universal.apk`（16,937,772 B，SHA-256 `5516089a…96f4e`），签名 33:B2:1E…0D:17:60，含 `libhg_bvc2.so` 与 IJK 三件 so。

### 10·D、v3.2.1 正式版：ByteVC2 进度条时长修复（2026-12-29）

- 现象：v3.2.0 播放部分 ByteVC2 视频（如 480p）时右侧总时长恒为 `0:00`，进度条位置与已播时间对不上、拖动 seek 无效。
- 根因：`updateSeekUi()` 仅在 `activeDuration() > 0` 时刷新进度条与总时长；`Bvc2Mp4Extractor` 直接透传 Media3 `Mp4Extractor` 的 `SeekMap`，而上游 MP4 的 `mvhd.duration` 为 0 时 Media3 timeline 时长为 0，导致 `player.duration=0` 且 seek 被 clamp 到 0。
- 修复：`Bvc2Mp4Index.readWithDuration()` / `durationUs()` 从 `mvhd`（timescale+duration）求时长，为 0 时回退 `mdhd` 与 `stts` 采样表累加；`Bvc2Mp4Extractor.init()` 的 `seekMap` 回调在时长缺失时用该值包装 `SeekMap`（保留 `isSeekable`/`getSeekPoints`）；`updateSeekUi()` 在时长未知时显示 `--:--` 并输出 `playback duration unknown` 诊断日志。
- 回归测试：`Bvc2Mp4IndexTest` 新增 2 项（mvhd 为 0 时从 stts 推导、mvhd 正常时优先 mvhd），全量 803 单测 0 失败（8 在线跳过）；APK `dist/hongguo-watch-3.2.1-universal.apk`（16,939,232 B，SHA `2ea15cf0…3f8724`），签名一致。

### 10·E、v3.2.2 正式版：两条管线统一 moov 时长探测（2026-12-29）

- 现象：v3.2.1 安装后部分 480p 视频（如「同檐恨 第 3 集」）右侧总时长仍显示 `--:--`，进度条拖动后滑块停在错误位置且无法跳转。
- 根因：v3.2.1 只修补了 `Bvc2Mp4Extractor` 的 Media3 `SeekMap`，而同一部剧的低清档还可能走 IJK 软解（`find_stream_info=0`），或 moov 时长字段缺失；两条路径下引擎 `duration` 仍为 0，`updateSeekUi()` 与 `seekActive()` 均被拦。
- 修复：
  - 新增 `Mp4DurationReader`：共享 MP4 时长解析（mvhd → mehd → sidx → mdhd → stts），过滤 `0xFFFFFFFF` 占位值；`Bvc2Mp4Index.durationUs` 与其统一，并在索引日志输出 `source/mvhdTs/mvhdDur/mdhdDur/sttsTicks/boxes` 便于定位。
  - 新增 `Mp4DurationProbe`：起播时按 Range 只读取前 1MB（必要时读尾部）解析 moov，离线缓存走 `probeFile`；与播放引擎解耦，同时覆盖 IJK 与 Media3。
  - `PlayerActivity` 新增 `probedDurationMs` / `durationProbeHintUs`：`activeDuration()` 在引擎时长为 0 时回退探测值；Media3 起播前最多等待探测 250ms，`Bvc2ExtractorsFactory(durationHintUs)` 用 moov 解析值或探测提示修补 `SeekMap`；时长确实未知时进度条复位、Toast 明确提示并输出 `duration probe miss` / `playback duration unknown` 诊断。
- 回归测试：`Mp4DurationReaderTest` 新增 7 项（stts 回退、`0xFFFFFFFF` 占位、mehd/sidx、本地文件探测等），全量 810 单测 0 失败（8 在线跳过）；APK `dist/hongguo-watch-3.2.2-universal.apk`（16,944,904 B，SHA `a3a908f0…84e2c2`），签名 `33:B2:1E…0D:17:60` 一致。

### 10·F、v3.2.3 正式版：Range 前缀截断容错（2026-12-29）

- 现象：v3.2.2 真机日志出现 `duration probe miss source=none mvhdTs=0 mvhdDur=0 boxes=`，探测始终为空，进度条仍 `--:--`、拖动无效。
- 根因：HTTP Range 只读前 1MB，通常在 `mdat` 中间截断；旧 `children()` 遇到「声明 size 大于剩余缓冲」的最后一个 box 直接返回 null，把前面已完整读到的 `moov` 一起丢弃；尾部 Range 从文件中间开始，首个 box 头也不是合法盒头。
- 修复：`children()` 容忍末尾截断 box（停止解析并保留已解析结果）；新增 `findBox()` 按 fourcc 扫描定位 `moov`/`sidx` 并校验 size 头，覆盖尾部偏移与任意起始位置；`moovEnd` clamp 到缓冲区末尾。
- 回归测试：`Mp4DurationReaderTest` 新增 2 项（截断前缀、尾部偏移），全量 812 单测 0 失败（8 在线跳过）；APK `dist/hongguo-watch-3.2.3-universal.apk`（16,945,556 B，SHA `3106b4d5…9b0146`），签名 `33:B2:1E…0D:17:60` 一致；Release `501246265`，`releases/latest` 指向它。

### 10·G、v3.2.4 正式版：观看进度回第一集修复（2026-12-30）

- 现象：观看进度偶发「莫名其妙回到第一集」。
- 根因：
  - 云端历史 `parseHistory` 的 `vid_index` 缺失时 `episodeNumber` 默认 0；本地回写合并此前按 `preferLatestWrite`（时间优先）直接用这条时间较新的 0 集记录覆盖本地有效进度，随后 `PlayerStartEpisode.selectInitialEpisode` 只在 `requestedNumber > 0` 时才按集号兜底，最终落到第 1 集。
  - 详情页 `DetailActivity.playPrimary()` / `applyResumeHistory()` 只按 `episodeId` 匹配，分集 ID 失效时也直接首集。
- 修复：
  - `RedfruitSyncPolicy` 新增 `hasUsableProgress`（`episodeNumber > 0`）与 `RECENT_WRITE_WINDOW_MS = 10 分钟`、`combineRecentAndFurthest`：有效进度优先；时间差在窗口内视为跨设备并发上报取最长进度；超过窗口的明显更晚写入才按最新时间认可重看回退；`compareProgress` / `compareRecentWrite` 同步加有效性门槛，上传判定与云端分页去重均忽略无效行。
  - `DetailActivity.applyResumeHistory()` 与 `playPrimary()`：`episodeId` 失效时按 `episodeNumber` 匹配当前分集，并记录 `resumeEpisodeNumber` 兜底。
  - 新增 `RedfruitSyncPolicyTest.combinedSyncUsesBothLatestTimeAndLongestValidProgress` 覆盖无效云端行、窗口内并发（低集数/高集数）与明显更晚重看。
- 回归测试：全量 813 单测 0 失败（8 在线跳过）；APK `dist/hongguo-watch-3.2.4-universal.apk`（16,945,952 B，SHA `b56be19c20782f84893f4a32bd6738a3141f7d37bca0c540b204a3212410725c`），签名 `33:B2:1E…0D:17:60` 一致。
