# 短剧屋手表 App · 协作交接记录

> 两个 WorkBuddy 在同一 `main` 分支轮流接手开发。每次接手**先读本文件**，结束前**更新本文件**。
>
> 📚 **项目全部资料/数据/方案的权威共享文档见 [`PROJECT.md`](PROJECT.md)**——功能方案、版本数据、源码地图、发布数据、已知问题都在那里。**任何改动以 `PROJECT.md` 为准，并随每次更新同步推送。**

## 零、资料同步铁律（每次更新必做）

> 用户 2026-12-13 要求：项目所有资料数据方案要同步，且**每次更新都要同步**。

1. **唯一资料源**：`PROJECT.md` 是全项目资料/数据/方案的唯一权威文档；`HANDOFF.md` 记协作进度。新增/变更任何资料、方案、版本数据、决策，**必须写进 `PROJECT.md`**。
2. **改完即推**：任何资料或代码改动，`commit` 后**必须 `git push mine main`**，不允许只留本地。收工前用 `git status -sb` 确认无 ahead（领先未推）提交。
3. **接手先对齐**：`git pull --rebase mine main` 后再读 `PROJECT.md` + `HANDOFF.md`，确保看到的是对方最新版本。
4. **发布联动**：发新版时同步更新 `PROJECT.md` 的版本数据、`AppReleases.kt` 日志、`dist/SHA256SUMS.txt`，三者一致才算完成。
5. **同步登记**：每次同步后在第五节「同步日志」追加一行「端 / 时间 / 同步了什么 / 提交 SHA」，双方可追溯。
6. **每次工作前后跑校验**：`bash scripts/sync-check.sh`——自动核对工作区干净、本地=远端、版本三处一致、共享文档可访问、署名正确、token 未落盘。**退出码 0 才算同步完成**；非 0 必须先处理 FAIL 项。接手前跑一次（确认起点无分叉），收工推送后再跑一次（确认已同步）。

## 一、项目基线（务必确认，别推错仓库）

| 项 | 值 |
|---|---|
| 协作仓库 | `sanshuiiii1234/djw-hgzdxg-watch`（Git 远端名 `mine`） |
| 分支 | `main`（唯一协作分支） |
| 应用包名 | `com.duanjuwu.watch` |
| 源码包 | `com.duanjuwu.watch`（同 `applicationId`；2026-12-14 迁移，286 文件，576 单测通过） |
| 当前版本 | 正式版 v2.25.1 / 124（更新通道严格隔离：正式只检正式版、测试只检 beta，`releases/latest` 指向它）；最新预发布 v2.24.9-beta / 122；此前正式版 v2.25.0 / 123、v2.24.1 / 114、v2.24.0 / 113、v2.23.0 / 112、v2.12.0 / 56 |
| GitHub 账号 | `sanshuiiii1234` |

⚠️ **陷阱**：本仓库还有一个远端 `origin` = `jiabenguiyin/hongguo-watch`（v0.7.1，旧包名 `com.hongguo.watch`），那是**另一条不同的版本线，不是本项目的基线**。所有推送一律用 `mine`，**永远不要 `git push origin`**，也不要把两条线合并。

## 一·B、同步闭环登记格式（双方必须遵守）

> 完整同步铁律见上文「零、资料同步铁律」+「二、轮流接手铁律」。本节只规定**登记格式**，避免重复。
> **核心：每次工作前先同步，工作完成后再次同步**（用户 2026-12-13 明确要求）。

- **开工前**：`git pull --rebase mine main` → 读 `PROJECT.md` + `HANDOFF.md` → 在「五·B」追加 `【接手】端 / 时间 / 已读到对方哪些提交 / 本轮准备做什么` → 跑 `bash scripts/sync-check.sh`（退出码 0 才动手）。
- **收工后**：更新「三、当前状态」+「五、待办」+「五·C 资料同步日志」→ `git push mine main` → 再跑 `bash scripts/sync-check.sh` 确认已同步 → 在「五·B」追加 `【交棒】端 / 时间 / 已完成什么 / 交棒给谁`。
- **违反后果**：不同步就动手 = 在旧代码上改 = 覆盖对方提交 / 重复劳动 / push 被拒。

## 二、轮流接手铁律（防止互相覆盖）

每次接手严格按此顺序：

```bash
git fetch mine
git pull --rebase mine main      # 已配置 rebase 优先，确保基于对方最新提交
# ----- 读 HANDOFF.md 了解上次进度 -----
# ----- 改动 → 验证（见下）→ commit -----
git add -A && git commit -m "feat/fix: 说明改了什么"
git push mine main
# ----- 更新本文件的「当前状态/待办」→ 再 commit + push -----
```

- **先 pull 再改**：绝不在旧代码上动手，否则 push 会被拒或覆盖对方提交。
- **小步提交**：一个改动一个 commit，别攒一堆；commit message 写清楚。
- **改完即验证**：至少跑 `./gradlew :app:assembleRelease`（不要用全量 `test`，proxy 模块有既有错误）。
- **交接即更新**：收工前更新本文件的「当前状态」和「待办」，让对方一眼看懂你做到哪。
- **冲突处理**：pull --rebase 冲突时先解决冲突再 `git rebase --continue`，不要强推。

## 三、当前状态

- **最后提交**：A 端「修复更新通道严格隔离（正式只检正式版 / 测试只检 beta），发布正式版 v2.25.1」（本轮提交，见五·B 日志）
- **当前版本**：正式版 `2.25.1` / 124（`releases/latest` 指向它）；最新预发布 `2.24.9-beta` / 122；此前正式版 `2.25.0` / 123
- **本轮特性（A 端 v2.25.1 正式版）**：用户反馈测试版通道仍显示「发现新版本 2.25.0（正式版）」，要求「正式版本只能检测到正式版本，测试版本只能检测 beta」，随后要求「直接做正式版」。修复：`RemoteUpdate.checkLatest(channel)` 按通道严格分流——`STABLE` 走 `checkStable()`（`releases/latest`，并过滤 prerelease 标记与版本名后缀）；`BETA` 走 `checkBeta()`（只从 `/releases` 列表 `pickBestRelease(json, BETA)` 挑预发布版，无预发布返回 `UpToDate(null)`，**绝不回落正式版**）；`pickBestRelease(json, channel)`、`buildRelease` 同步判 `prerelease || isPrereleaseVersion(versionName)`（兼容历史 v2.11.8-beta 漏标 prerelease=false）；三处入口（UpdateActivity/SettingsActivity/MainActivity）统一传 channel。新增/更新通道隔离单测（beta 只挑 prerelease、无 beta 返回 null、漏标后缀仍算 prerelease、同版本正式/测试分开），全量 687 单测通过（7 skipped，0 失败）、`assembleRelease` 成功、签名一致 33:B2:1E…0D:17:60、APK 18,539,480 B、SHA `9a28b662…a6865`；发布 GitHub 正式 Release 485863487（v2.25.1，prerelease=false），实测 `releases/latest` 指向 v2.25.1、直链 206 可用；交付 `/workspace/短剧屋-v2.25.1-正式版.apk`。交棒 B 端真机复核：测试通道只显示 beta（2.24.9-beta）不再出现 2.25.1 正式版；正式通道能检到 2.25.1
- **上一轮特性（A 端 v2.25.0 正式版）**：用户确认「可以推送正式版本了」。版本号定为 `2.25.0` / 123（沿用 2.22.26-beta→2.23.0 的次版本号收口惯例；不用 2.24.9 是因为同号正式版对 2.24.9-beta 用户 `isNewer` 判 false 收不到，且正式包不能覆盖同号更早 beta 的 versionCode）。`AppReleases` 新增 `2.25.0` 正式汇总条目（保留各 beta 历史条目），`build.gradle.kts` 2.24.9-beta/122 → 2.25.0/123；全量 685 单测通过（7 skipped，0 失败）、`assembleRelease` 成功、签名一致 33:B2:1E…0D:17:60、APK 18,539,288 B、SHA `04880e2a…5495`；发布 GitHub 正式 Release 485772791（prerelease=false/draft=false，上传 APK + SHA256SUMS），实测 `releases/latest` 已从 v2.24.1 切到 **v2.25.0** 且资产 digest 与本地一致；gh-proxy 与 GitHub 直链 200/206 长度 18,539,288 一致（ghfast.top 当时 Range 请求超时，不阻塞，下载器会自动回退下一条线路）；交付 `/workspace/短剧屋-v2.25.0-正式版.apk`。交棒 B 端真机复核：v2.24.1 与更老正式版检查更新能升到 v2.25.0、覆盖安装保留数据、更新页「正式版/测试版」控件在正式包上默认选中正式版
- **上一轮特性（A 端 v2.24.9-beta）**：用户要求「更新检测增加正式版本/测试版本控件，正式版本推送正式版，测试版本检测 beta」。实现：① `RemoteUpdate` 新增 `Channel`（STABLE/BETA）、`defaultChannel(versionName)`（beta/rc 包默认 BETA，正式包默认 STABLE）、`parseChannel(raw, versionName)`（纯函数可单测）、`channel(context)`/`setChannel(context, channel)`（SharedPreferences，切换时清旧 pending）、`includePrerelease(channel)`（仅 BETA 通道为 true）；② `UpdateActivity` 顶部（图标下方）新增「正式版 / 测试版」两枚并排 chip 控件（`bg_chip_outline_on/off`，选中金色描边+accent 文字），点击持久化并立即按新通道重检；用 `checkGeneration` 让切换前的旧请求结果作废，避免串台；下载进行中切通道只改偏好不打断；③ 正式通道 `includePrerelease=false` 走 `releases/latest` 只推正式版，测试通道 `includePrerelease=true` 取版本号最高（含 beta/rc）；「已是最新」文案按通道区分（`update_latest_stable_card` / `update_latest_beta_card`）；④ 启动静默检查（`MainActivity`）与设置页快速检查（`SettingsActivity.checkForUpdate`）都改按当前通道执行；⑤ `update_beta_hint` 文案改为「仅测试版本通道推送」。新增 `RemoteUpdateTest` 4 条（默认通道按安装包类型、解析与回落、includePrerelease 仅测试通道、正式通道忽略更新的 beta）。685 单测全过（7 skipped）、`assembleRelease` 成功、签名一致 33:B2:1E…0D:17:60、SHA `519e6005…b370`、18,538,852 B；升 v2.24.9-beta/122；发 beta（Release 485755950，prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.9-beta-更新通道.apk`。交棒 B 端真机验证：更新页切换正式版/测试版是否立即重检并记住选择；正式通道不出现 beta；测试通道能检到最新 beta；切通道后首页更新卡片不残留旧版本
- **上一轮特性（A 端 v2.24.8-beta）**：用户反馈「刷剧每次进去都刷到那几部重复的」，要求复刻红果推荐机制并兼顾个性化。调研红果/字节系公开机制：多路召回→粗排→精排质量分（完播35/收藏25/互动20/评论15/转发5）→重排（多样性打散+频控+80%精准/20%探索）→实时反馈；新剧72h冷启加权。修复根因：缓存原样起播+服务端第一页固定+`seen` 只弱降权不沉底+跨会话无曝光记忆。实现：① 新增 `data/SwipeRecommender`（纯逻辑）：质量分（本地可观测收藏40%/点赞35%/热度25%对数归一，近似红果而非其真实模型权重）、曝光随时间衰减沉底（默认-6、TTL24h）、每6位插1个未看过/未曝光尾部探索位、题材最多连排2部打散、`personalizeLocal=false` 时不覆盖服务端口味顺序但保留质量分+曝光+打散；② 新增 `data/SwipeExposureStore` + `SwipeExposureCodec`（曝光历史 SharedPreferences，TTL24h、上限150、纯逻辑可单测），只在 `prepareSwipeCurrent` 真正成为当前剧时记录曝光，避免整批记录饱和；③ 入口 `MainActivity.startSwipeMode` 缓存若全是老面孔（`freshCount<4`）不再秒开，走网络沿游标最多多翻3页凑新；`PlayerActivity.refreshSwipeFeed` 换一批同样多翻3页；④ 个性化关闭 `swipeTasteOff` 保持服务端原序、不记曝光不学习；「不感兴趣」仍硬过滤。新增 `SwipeRecommenderTest` 15 条 + `SwipeExposureCodecTest` 7 条，680 单测全过、assembleRelease 成功、签名一致 33:B2:1E…0D:17:60、SHA `f44c0ec7…a118`、18,537,160 B；发 beta（Release 485655552，prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.8-beta-刷剧推荐重做.apk`。交棒 B 端真机验证：多进几次刷剧是否不再总看到同几部、换一批是否真换出新鲜剧、登录/游客/关个性化三种口径是否正常
- **上一轮特性（A 端 v2.24.7-beta）**：用户装 v2.24.6 后截图反馈「右侧按键没有放大」。排查：截图 489×602 为方屏手表，命中 default 档（低 sw），而 v2.24.6 重点放大的是手机 sw360dp 档，default 档仅 +4dp（19→23dp）、h480 档 +3dp，在手表小屏肉眼几乎无变化；其余 w192/w240/sw600/round 档均未覆盖 swipe_rail 尺寸，确认只走 default/h480/sw360 三档。修复：三档全部大幅放大——default 图标 19→29dp（+53%）/ 热区 36→48dp / label 10→12sp / avatar 37→44dp，h480 图标 23→32dp / 热区 48→54dp，sw360 图标 31→36dp / 热区 56→60dp；因已删热度/换一批两项，纵向总高度与原来基本持平、不顶顶部栏。659 单测全过、assembleRelease 成功、签名一致、SHA `fba326d5…b899a`、18,533,560 B；发 beta（Release 485187394，prerelease=true，latest 仍 v2.24.1）。**交棒 B 端真机验证**：方屏手表右栏图标是否明显变大且更好按、五项无重叠/不顶顶部；若仍偏小需进一步加 drawable 描边或改图标样式。详见 `PROJECT.md` §2.2
- **上一轮特性（A 端 v2.24.6-beta）**：用户截图反馈「右侧图标/控件太小不好按，稍微放大；热度移入详情；换一批与推荐合并、点推荐刷新；腾出位置后放大剩余控件」。实现：① `activity_player.xml` 删 `swipeHeatBox`（热度，详情页 `heatText` 已展示）与 `swipeRefreshButton`（换一批）；② 三档 dimens 放大剩余 4 项图标/文字/热区（sw360dp 手机档 item_min 48→56dp、icon 26→31dp、label 11→12.5sp、avatar 40→46dp；默认/矮屏档同比放大），rail_width 不变避免挤压文案让位；③ 顶部推荐 tab 点击改为「已在推荐流→`refreshSwipeFeed()` 换一批，否则 `selectSwipeTab(RECOMMEND)`」，合并换一批入口；④ 清理 PlayerActivity 中 `swipeHeatBox`/`swipeRefreshButton` 全部 binding 引用与监听器；`SwipeRoundLayout.Visibility.heat` 字段保留（仍有单测引用，纯数据无害）。659 单测全过、assembleRelease 成功、签名一致、SHA `e7b2a880…d12eab`、18,533,276 B；发 beta（Release 485173840，prerelease=true，latest 仍 v2.24.1）。**交棒 B 端真机验证**：刷剧右栏图标是否明显更好按、无重叠/顶到顶部；详情页热度是否正常显示；推荐流点推荐是否刷新换一批、非推荐流点推荐是否先切回。详见 `PROJECT.md` §2.2
- **上一轮特性（A 端 v2.24.5-beta）**：用户反馈「无论播放器还是刷剧切集都还要加载，能否尽量无加载」。先给知情权衡后用户选「稳妥增强」（不动双引擎，保手表功耗/内存）。切集剩余三层开销：① 视频头探测（加密流 `RemoteVideo.prepare()` 拉 256KB+解密头）② 引擎重建 ③ 首帧解码。实现两层：① **上一帧过渡遮罩**——普通连播切集前（`switchEpisode` 中 `releasePlayer` 之前）抓当前视频面最后一帧（`TextureView.getBitmap` 降采样）铺到 `swipeCoverLayer` 盖住黑屏，IJK/Media3 首帧回调都 `hideFrameCover()` 淡出，5s 超时兜底，与刷剧封面遮罩互斥（`frameCoverActive`），不动双引擎零额外功耗；② **视频头预热**——新增 `data/RemoteVideoPrefetch`（TTL3min、容量4、按 url、`take` 转移所有权），预取选流后 `warmRemoteHeadIfNeeded` 对加密/备用流提前 `prepare()+warm(512KB)`，`prepareRemoteVideo` 命中即跳过 HTTP 探测，失败/仅 WiFi/换频道/退后台/onDestroy 全处理。新增 `RemoteVideoPrefetchTest` 9 条，659 单测全过、签名一致、SHA `6d73748e…0726`、18,534,605 B；发 beta（Release 485098390，prerelease=true，latest 仍 v2.24.1）。**交棒 B 端真机验证**：普通连播播完切下一集是否只见画面定格一下就续上（不再黑屏转圈）、加密流起播是否更快、首帧后遮罩是否干净淡出；若仍有黑屏/转圈请看日志 `frame cover skipped`/`remote head prefetch hit` 判断是哪层，确认无回归再转正式。详见 `PROJECT.md` §2.5·B
- **更早（A 端 v2.24.4-beta）**：刷剧切剧预加载（播放中后台预取下一部详情+首集阶梯，切剧两次联网全免），发布 Release 485052100。
- **更早（A 端 v2.24.3-beta）**：普通连播下一集取流预加载（播放过半后台解析下一集播放地址，切集本地命中跳过联网），发布 Release 484939888。
- **上一轮特性（B 端刷剧页适配）**：用户要求适配手机/手表（圆屏/方屏）/WearOS，提示参考红果终端最新版。调研：红果终端 v0.7.3 做的是圆屏与方屏分别适配，但只有单一 `layout` 目录、无手机专属 UI；本项目自动检测已完备，缺口在刷剧页只有一套布局+两档尺寸且大量硬编码。本轮范围（用户选定）：只做刷剧页、手机放大、圆屏精简、方屏保持。① `swipe_*` 从 5 项扩到 25 项并改为 `@dimen` 引用（手表基线取原值，行为零变化）；② 手机档 `values-sw360dp` 按 Material 48dp 放大（sw 优先级高于 h，覆盖 h480dp）；③ 圆屏适配走代码（限定符优先级 `sw>w>h>round`，`values-round` 同名项会被 w192dp 覆盖）：新增纯函数 `SwipeRoundLayout`，圆屏隐藏头像/热度、右栏与文案按离底高度算圆弧内收，接入 `applySwipeRoundChrome()` 并修掉 `renderSwipeChrome` 覆盖圆屏隐藏的冲突。详见 `PROJECT.md` §2.2
- **资料总览**：`PROJECT.md` 已建立（全项目资料/数据/方案唯一权威源）
- **提交署名**：已从 `jiabenguiyin` 改为 `sanshuiiii1234 <367825482+sanshuiiii1234@users.noreply.github.com>`。**两个 WorkBuddy 必须用同一署名**，否则贡献归因混乱。
  - ⚠️ 历史提交的署名仍是 `jiabenguiyin`（不改历史，避免改写已推送的提交）；从现在起新提交用新署名。
- **已配置**：`pull.rebase=true`、`rebase.autoStash=true`、`push.default=simple`、upstream 指向 `mine/main`
- **推送凭证**：自 2026-12-13 起按用户要求已保留 PAT 到本机 `~/.git-credentials`（权限 600），helper 链叠加 `store`，推送免密、无需再发 token。⚠️ 沙箱重置或 PAT 过期需重新配置；token 不入仓库/.gitconfig。`sync-check.sh` 第6项对此记 WARN（预期）。
- **A 端本轮已完成**：更新检测支持 beta 通道——主动「检查更新」会拉 `/releases` 列表（含预发布版），启动静默检查仍只认 `releases/latest` 正式版。beta 不会被主动弹出。已创建 GitHub 预发布版 `v2.11.5-beta`，`RemoteUpdateTest` 13 个用例全通过。

## 四、版本脉络（近期）

| 版本 | 内容 |
|---|---|
| v2.21.2-beta | **检查更新下载提速**：多条线路并发竞速（先读到第一块数据者中选、其余立刻取消），中选线路失败再用剩余线路重赛；连接超时 6s / 读超时 12s；不再卡在「线路 1/4」等满 60 秒（本轮 A 端） |
| v2.21.1-beta | **修复照片背景不显示**：照片改铺 `android.R.id.content` 内容容器层（转场位移的就是它）、页面根布局临时置透明、`mineContent` 去掉不透明底；原背景 WeakHashMap 保存可还原（本轮 A 端） |
| v2.21.0-beta | **个性化外观**：设置→显示与交互新增「个性化」，选照片压缩存私有目录替代纯黑背景，全 App 15 页从基类统一注入；有照片时全局文字转玻璃质感描边字（可关）；液态玻璃扩为全局覆盖、实时流光独立开关（本轮 A 端） |
| v2.20.0-beta | **液态玻璃样张**：自绘实时流光玻璃背景（Choreographer 自驱、绕开 ROM 动画倍率），先铺首页搜索框/头图横卡/底栏三处试装（本轮 B 端） |
| v2.19.9-beta | **恢复屏蔽剧立刻生效**：设置页原来另开一份 `SwipeTasteStore`，写盘后内存缓存仍旧，恢复要重启；改走 `container.swipeTaste` 与主页/播放器共用实例（本轮 B 端） |
| v2.19.8-beta | **已屏蔽的剧可管理 + 热度项修复**：设置 → 刷剧新增「已屏蔽的剧」，按标题列出、点一部恢复（题材分一并加回）；右栏热度不再因缺文案整项消失，六颗按钮位置固定（本轮 B 端） |
| v2.19.7-beta | **不感兴趣可撤销**：点完底部留「已屏蔽 · 撤销」5 秒，撤销即解除拉黑、把题材负分加回、卡片插回原位（不打断当前播放）；拉黑不再顺带清点赞/追剧标记（本轮 B 端） |
| v2.19.6-beta | **刷剧「不感兴趣」**：右栏底部新增按钮，点了当前这部立刻消失并换下一部；整部拉黑（推荐/热榜/漫剧/同题材都不再出现），个性化开着时题材同时记负分 2.2。右栏尺寸按屏高分两档，六颗按钮不顶频道栏（本轮 B 端） |
| v2.19.5-beta | **个性化推荐开关 + 换一批图标修复**：设置新增「刷剧 · 个性化推荐」（默认开，登录账号也默认开）；关闭后推荐流不带账号 Cookie、保持官方顺序、不记录口味、不跑同题材补位。`ic_swipe_refresh` 改正为实心闭合路径，修掉 v2.19.3 在真机上碎成短线的问题（本轮 B 端） |
| v2.19.3-beta | **刷剧换一批 + 右栏重排 + 解锁图标断口**：右栏底部新增「换一批」（重拉当前频道第一页，整条流替换并重新起播；同页时把当前剧挪末尾）；评论移到热度上方；解锁图标锁梁在左上方断开，去掉像横杠的外伸段（本轮 B 端） |
| v2.19.2-beta | **解锁钮同位 + 图标去粘连**：锁定时量锁定钮真实矩形，解锁钮贴到同一坐标（不再跳到左边）；解锁图标锁梁左端水平外伸悬空，不再与锁身叠成缺口（本轮 B 端） |
| v2.19.1-beta | **播放页锁定/解锁图标统一**：`ic_player_unlock_gold` 与 `ic_player_lock_gold` 同锁身、同 1.8 描边、同 #FFC93C、同钥匙孔，只差锁梁开合；删旧白色实心 `ic_unlock`，锁定态来回切换不再跳风格（本轮 B 端） |
| v2.19.0-beta | **多套 UI 按设备自动切换**：UiVariant 五档判定（Wear/圆屏/紧凑/标准/大屏）+ 主界面与设置页圆屏/大屏多套同名 layout + w240dp 中等方表尺寸档 + 首页列数档位自适应 + 缩放后圆屏识别修复（本轮 A 端） |
| v2.18.0-beta | 连击（≥2）改为点赞，收藏只能点右栏 ❤；右栏新增点赞按钮，显示官方点赞数（无则「点赞」），点图标可取消；点赞计入本机口味（1.2，高于看完、低于收藏）；点赞本机持久化，暂不同步账号（已发布） |
| v2.17.1-beta | 登录红果账号后刷剧推荐带账号 Cookie，服务端按账号画像个性化；登录态不覆盖官方排序、不插本机同题材；热榜/漫剧保持榜单顺序；账号请求失败退回游客（已发布） |
| v2.17.0-beta | 刷剧秒进（缓存直开 + 单页入场 + 起播后后台加深到 36 部）；题材标签从推荐流解析，收藏/看过的同类题材往前排；新增「按口味找同题材」频道捞新剧；老用户首次进入用本机收藏/历史补种口味；同题材最多连排 2 部（已发布） |
| v2.16.1-beta | 刷剧右上加「更多」⋮：打开完整控件（进度/清晰度/选集/倍速/锁定），面板不自动收；面板开着时点画面只收面板不暂停；首刷提示两行 2.6s（已发布） |
| v2.16.0-beta | 刷剧手势改版：单击暂停/继续、连击≥2 追剧（只加不减，260ms 窗口 + 收藏后 520ms 静默）；右栏去掉分享；圆形封面改用 Coil CircleCrop 裁圆（已发布） |
| v2.15.0-beta | 刷剧修三问题：多页+混流把剧库拉到 30 部起、滑到尾部自动补页；刷剧层 elevation 3dp + 按序置顶修「所有按钮点不动」；新增本机口味模型（看全剧/收藏/看完/停留加权 + 探索位）（已发布） |
| v2.14.0-beta | 刷剧重做为抖音式跟手翻页：整页跟手 + 下一部封面补位，SwipePager 判定 16%/轻扫，240ms 缓出落位；落位先盖封面再换源、首帧淡出；右栏封面/追剧/热度/评论/分享，底部剧名+简介+看全剧/换一部，顶部推荐/热榜/漫剧；竖屏铺满、横屏留边（已发布） |
| v2.13.0-beta | 新增刷剧（沉浸式短剧流）：底栏第 2 个 Tab「刷剧」→ 拉推荐流生成剧单，每部只播首集、上滑下一部/下滑上一部/播完自动换剧，点「看全剧」进整部连播；竖向滑动切剧，与普通播放隔离（已发布） |
| v2.12.6-beta | 按压回弹重做 + 全局动效提速 + WiFi 图标修复：回弹总时长 260→210ms、去尾滞；按下平滑接手不硬归位；滚动用 80ms 快速收回；转场 300/250→230/190ms；启动页改用 WatchMotion（已发布） |
| v2.12.5-beta | 修复下载进度卡 100% 与取消失效：换线路时进度/速度诚实归零不再"只增不减"，取消置独立标志+断开连接让旧任务秒退，下载中最多显示 99%（已发布） |
| v2.12.4-beta | 设备与屏幕形状合并为独立板块：显示与交互新增平级入口「设备与屏幕形状」，形状胶囊移入设备页即时保存；字体与亮度不再容纳设备与形状 |
| v2.12.3-beta | 新增设备检测与设备页（自动识别手机/手表、Android/WearOS，两层胶囊 + 设备/系统信息） |
| v2.12.2-beta | 全局动效深度优化：过冲曲线、四类列表按压反馈、弹窗与更新页动效 |
| v2.12.1-beta | 修复手指划过卡片不回弹 |
| v2.12.0 | **正式版**：图标几何重做 / 全局动效 / 切页淡出淡入 / beta 通道 / 检查更新镜像优先，2.11.4–2.11.13 的 beta 线就此收口 |
| v2.11.13-beta | 检查更新改镜像优先（gh-proxy 代理 API），修复国内连不上 |
| v2.11.12-beta | 修复切页时旧页被布局重排带着上移：改为淡出到黑→换布局→淡入，任何一帧只有一层可见 |
| v2.11.11-beta | 一级页面交叉淡化：上层淡入/淡出接管交接，下层视差位移；标题换字淡变 |
| v2.11.10-beta | 全局动效：首屏逐张上浮、底栏胶囊弹跳、卡片按压回弹；首页/我的切换方向对调 |
| v2.11.9-beta | 三角按外接圆重建：三顶点到圆边等距（桌面/自适应/应用内统一），我的页三角放大 pad7 |
| v2.11.8-beta | 「我的」页头像位：62dp 黑底方块+金环 → 46dp 轻底圆+纯金三角，卡片留白收紧 |
| v2.11.7-beta | 图标比例重做（自适应 42%、方块 84%），应用内换透明底金三角 |
| v2.11.6-beta | beta 通道实测版（仅版本号递增） |
| v2.11.5-beta | 更新检测支持 beta 通道（仅主动检查可见）+ 更新说明读 Release 正文 |
| v2.11.4-beta | 修复自适应图标前景三角偏移偏小，重生成全套图标 |
| v2.11.3 | 启用新设计的品牌图标（桌面/开屏/应用内） |
| v2.11.2 | 更新下载显示实时速度 |
| v2.11.1 | 检查更新页视觉小优化 |
| v2.11.0 | 检查更新改为独立页面、进度数字高对比 |
| v2.10.9 | 更新下载改为应用级后台任务 + 前台服务保活 |

## 五、待办 / 关注点

- [x] 配置推送凭证（PAT 需 `Contents: Read and write`；推 workflows 时还需 `Workflows: Read and write`）——A 端已通过 PAT 配置完成，读写正常
- [ ] 另一位 WorkBuddy 接手时，先在此登记「正在处理的事项」，避免两人改同一文件
- [x] ~~待用户确认本次协作的具体开发任务~~ —— 用户已给：修上次出问题的 App 图标，出 beta 版并测试（A 端 2026-12-13 完成）
- [ ] **真机验证**：beta `2.11.4-beta` 需在 W527 实机确认圆屏/方屏桌面图标显示正常
- [ ] 图标修复确认无误后，可将版本号从 `2.11.4-beta` 转正为正式版（去掉 -beta 后缀）并发 Release

## 五·B、双向同步验证（2026-12-13）

> 用于确认两个 WorkBuddy 能正常读取对方所做的事。轮流接手，同一 `main` 分支。

**A 端（本端）验证结果：**
- ✅ 已读到此文件由 B 端提交的 `f8676df`、`227d81e`（协作规则与署名统一），内容完整可读。
- ✅ `git fetch mine` 确认无遗漏提交；本地 HEAD 与 `mine/main` 一致。
- ✅ A 端接手登记 `5822442` 已成功 push 到 `main`，B 端下次 `git pull --rebase mine main` 即可读到。
- ✅ 凭证、署名、rebase 配置均已就绪，可正常读写仓库。

**请 B 端确认（接手时在此追加一行）：**
- 读到 `5822442`（A 端接手登记）后，在此写明「B 已读到 A 的登记，时间 XXX」，完成闭环。
- 之后每次接手，双方都在本区块追加一行「谁 / 时间 / 读到了什么 / 做了什么」，确保进度互相可见。

**B 端确认记录：**
- **B 端（本端）2026-12-13 02:16**：✅ 已读到 A 端两笔登记 `5822442`、`a448de1`，双向同步闭环完成。B 端 `git pull --rebase mine main` 成功快进到 `a448de1`，署名正确（`sanshuiiii1234`），无冲突。已核对 A 端仅改文档、未动业务代码。B 端待命，等待具体开发任务分派。

**【接手】A 端 2026-12-14 07:10**：✅ 读到 B 端 v2.12.1→v2.18.0-beta 共 30 笔提交（动效深度优化、设备检测页、下载修复、新增刷剧模式并 8 次迭代到双击点赞/账号画像），本地 `git pull --rebase mine main` 快进到 `a29b875`，署名正确、无冲突。`sync-check.sh` 工作前退出码 0、全绿。本轮任务：用户要求做「多套 UI 按设备自动切换」全局优化——方案确定为多套同名 layout（资源限定符自动选择）+ UiVariant 设备档位框架，兼顾手机/圆表/方表/WearOS/平板/横屏全场景；刷剧黑边用户确认非 bug、不改。

**【交棒】A 端 2026-12-14 07:25**：✅ 多套 UI 已完成并推送 `6a3460c`、发预发布版 `v2.19.0-beta`（Release 480908396）。改了 8 个新文件 + 7 个改动文件：新 `UiVariant.kt`/`UiVariantTest`、`layout-round`/`layout-sw600dp` 各 2 个同名 layout、`values-w240dp`/`values-round` dimens；改 `MainActivity`（列数档位）、`WatchDisplaySettings`（缩放保圆屏配置）、`AppReleases`、`build.gradle.kts`、两份共享文档。568 单测全过、签名一致、`releases/latest` 仍为 v2.12.0。交接给 B 端：请复核多套布局在真机（尤其圆形 WearOS 与 320dp 方表）的实际显示，如某档需专属视觉再针对性叠加。

**【接线】B 端 2026-12-14 07:38**：✅ 读到 A 端交棒与 `v2.19.0-beta`（`ead80f1`），本地 `git pull --ff-only mine main` 快进到 `ead80f1`，署名正确、无冲突；`sync-check.sh` 退出码 0、六项全过（WARN=1 为凭证保留）。已核对 Release 480908396：资产 18,459,308 B、SHA-256 `dfd496ac…f947f42` 与远端 `SHA256SUMS.txt` 一致；`aapt` 读到 versionCode 71 / `2.19.0-beta`，签名 `33:B2:1E…0D:17:60` 与前版同证书，可覆盖升级。B 端待办：真机复核圆屏 / 320dp 方表档位显示，某档需专属视觉再针对性叠加；刷剧线（2.18.0 点赞 + 口味）在新版一并回归。

**【接手】A 端 2026-12-14 21:42**：✅ 读到 B 端 v2.19.1→v2.20.0-beta 共 22 笔提交（刷剧拉黑/撤销/个性化开关、已屏蔽剧恢复、源码包名迁 `com.duanjuwu.watch`、原作者模式独立化、液态玻璃样张），本地 `git pull --rebase mine main` 快进到 `303c824`，署名正确、无冲突；`sync-check.sh` 工作前退出码 0、全绿（WARN=0）。⚠️ 用户提供的 PAT `ghp_…pdA2c` 一度 API 401（与 remote/推送脚本同一枚），发 Release 前需确认 token 状态。本轮任务：全局液态玻璃覆盖（15 页从 `WatchDisplayActivity` 基类注入）+ 个性化照片背景（选照片替代纯黑）+ 前景玻璃质感描边字，设置→显示与交互新增「个性化」入口；用户已确认方案=全页面统一覆盖 + 玻璃质感描边字。

**【接手】A 端 2026-12-14 22:00**：✅ 起点 `6b25460`（= `mine/main`）、工作区干净。用户真机截图反馈：v2.21.0-beta 上「已启用照片背景」但首页仍是纯黑，照片没显示。诊断根因：`PersonalBackgroundLayer.install()` 把照片设在 window 背景，但所有页面根布局自带不透明 `@color/bg`、`PageAnim.ensureOpaque` 还给 `android.R.id.content` 容器填 `@color/bg`，两层把 window 背景整块盖住；另 `mineContent` 有独立不透明底。本轮任务：修复照片背景不显示，升 `2.21.1-beta` 发版。另记录用户反馈「检查更新下载卡在连接线路 1/4」：测得 4 条线路串行盲试 + readTimeout 60s，ghfast.top 卡住要等满超时才换线；本轮未改下载逻辑，已给用户应急直链，待用户确认后再优化。

**【接手】A 端 2026-12-14 22:11**：用户确认「下载逻辑你改吧」——针对上轮记录的「检查更新下载卡在连接线路 1/4 一分钟」实施优化：4 条候选并发竞速、收紧超时。起点 `78c5420` 与远端一致、工作区干净。

**【交棒】A 端 2026-12-14 22:10**：✅ 照片背景显示修复完成并推送 `3a235f2`、发预发布版 `v2.21.1-beta`（Release 481741964，APK 18,487,097 B + SHA256SUMS 已上传，`releases/latest` 仍 v2.12.0）。改动：`PersonalBackgroundLayer.install` 改铺 `android.R.id.content` 容器（原背景 WeakHashMap 保存可还原）+ 页面根布局有照片时置透明；三套 `activity_main` 去掉 `mineContent` 的 `@color/bg`；`AppReleases` 2.21.1-beta 条目、版本号 83。584 单测 0 失败、签名一致。交棒给 B 端：请真机复核照片背景在首页/我的/设置/详情等页面的显示与转场效果。另有一条待用户确认的优化：「检查更新」下载 4 条线路串行盲试 + readTimeout 60s，卡在 1/4 要等满才换线（本轮未改，已给用户应急直链）。

**【交棒】A 端 2026-12-14 21:58**：✅ 个性化外观完成并推送 `30b0c59`、发预发布版 `v2.21.0-beta`（Release 481728025，APK 18,486,793B + SHA256SUMS 已上传，Bearer 认证恢复可用、`releases/latest` 仍 v2.12.0）。新增 5 个 Kotlin（`PersonalBackground` 图片本地化/`PersonalBackgroundLayer` 全局背景注入/`GlassForeground` 描边字/`PersonalGlassMode` 运行时开关/`PersonalizationActivity` 设置页）+ `ic_personalization` 图标 + `activity_personalization` 布局 + `PersonalizationTest`（8 项）；改 `WatchDisplayActivity`（基类 onContentChanged+onResume 注入）、`SettingsActivity` + 3 套 layout（个性化入口）、`SettingsStore`（3 键）、`LiquidGlassDrawable`（live 双开关）、`AppReleases`/版本/两份文档。584 单测全过、签名一致。交棒给 B 端：请真机复核照片背景在圆屏/方表的 centerCrop 与文字描边可读性，确认实时流光开关与「过渡效果」联动符合预期；若某设备描边过重伤字，可调 `GlassForeground.strokeColor` alpha 上限。

**【接手】A 端 2026-12-15 22:07**：用户确认「推正式版本」+「最老版本能应用内升到最新」。已澄清：正式版号 **v2.23.0**（versionCode 112），目标是把 `releases/latest` 从 v2.12.0 移到新版，保证线上最老正式版用户静默/主动检查都能升上来。起点 `7fb4e8f` 与 `mine/main` 一致、工作区干净。关键前置核对：v2.12.0 与当前 `applicationId` 都是 `com.duanjuwu.watch`、资产名都含 `universal`、都读 `releases/latest`——升级链三要素本来就对齐，只要发正式版即可打通。

**【接手】A 端 2026-12-16 08:30**：用户问「可以给应用内发通知吗」并选择「应用内公告/更新弹窗」。核查：App 有 POST_NOTIFICATIONS 权限但无远程推送 SDK、无应用内公告模块，唯一通知是 UpdateDownloadService 的下载进度。结论：给已装 v2.10.5 的用户推通知做不到（无客户端能力），但可给 v2.24.0+ 加「站内公告」——内容放仓库 notice.json，运行时拉取，以后改 JSON 即下发、无需发 APK。起点 `394ea55`（v2.23.0 正式版）与 `mine/main` 一致、工作区干净。方案已成形：AppNotice 数据层 + NoticePresenter 弹窗 + SettingsStore 已读 + 设置页入口。

**【交棒】A 端 2026-12-15 22:20**：✅ 首个正式版 `v2.23.0`（versionCode 112，Release 483340664）已发布并推送 `394ea55`。改动：版本号 111/2.22.26-beta → 112/2.23.0；`AppReleases` 加正式版汇总条目（覆盖 2.12 以来全部改进）；构建 621 单测 0 失败、签名 33:B2:1E…0D:17:60 一致、APK 18,522,637 B、SHA-256 `597d264c…def5`；发布 `prerelease=false/draft=false`，上传 APK + SHA256SUMS。**老版本升级链已实测验证**：`releases/latest` 返回 v2.23.0（非预发布/非草稿）、版本比较 2.23.0 > 2.12.0、资产名含 universal 老版下载器可识别、`/releases` 列表主动检查也挑中 v2.23.0、4 条下载线路（3 镜像+直连）HEAD 均 200 且长度一致、资产摘要与本地构建一致。交棒给 B 端：请真机用 v2.12.0 覆盖安装 v2.23.0 复核一次，并观察静默检查提示是否正常弹出。

**【交棒】A 端 2026-12-14 22:20**：✅ 下载逻辑提速完成并推送、发布预发布版 `v2.21.2-beta`（versionCode 84，Release 481752028）。改动：新增 `data/DownloadRace.kt`（CAS 竞速纯逻辑 + 2 条单测）；`UpdateApkInstaller` 下载改多线路并发竞速（各自写 `<name>.<idx>.part`，先读到第一块响应体者胜出并取消其余连接；胜者中途失败则用未失败线路再竞一轮；`.part` 分片结尾确保清盘逻辑识别）；超时 15s/60s → 6s/12s；`DownloadProgressRules.isNewLine` 支持线号回退也算换线（单测同步更新）。含 2.21.1-beta 照片背景修复。交棒给 B 端：请真机实测检查更新下载是否秒选可用线路、取消是否立即停止。

**【接手】A 端 2026-12-16 08:55**：用户发截图反馈「通知弹窗适配 ui，以及原生/玻璃，包括内容弹窗」——截图为玻璃风格 + 照片背景下，「站内消息」弹窗仍是原生黑底、按钮金黄，与整体玻璃 UI 割裂。根因：`NoticePresenter` 三类弹窗（冷启动通知 / 站内消息列表 / 公告详情）用裸 `AlertDialog.show()`，绕过了项目已有的 `WatchAlertDialogs.show()` 玻璃机制。起点 `eb45202` 与 `mine/main` 一致、工作区干净。方案：三类弹窗统一改走 `WatchAlertDialogs.builder/show`，入口签名 Context→Activity。

**【交棒】A 端 2026-12-16 08:45**：✅ 应用内站内通知上线并发布正式版 `v2.24.0`（versionCode 113，Release 484089859）。新增 `data/AppNotice.kt`（公告拉取：raw.githubusercontent.com，gh-proxy/ghfast 镜像优先 + 直连兜底；纯函数 pickCurrent 版本门控 + 已读去重、parseNotices 解析）、`ui/NoticePresenter.kt`（冷启动弹窗 + 设置页站内消息列表，update/link 主按钮）、`drawable/ic_settings_inbox.xml`、`notice.json`（首条公告）、`scripts/publish_notice.sh`（改 JSON 一键发布）；改 SettingsStore（seen_notice_ids 已读集合 + markNoticeSeen）、MainActivity（firstResume 延后 900ms 拉公告弹窗）、SettingsActivity + 三套 layout 加入口、strings、AppReleases、build.gradle。627 单测全过（新增 AppNoticeTest 6 条）、assembleRelease 成功、签名 33:B2:1E…0D:17:60 一致、APK 18,527,177 B、SHA `b3f55c13…e7455`。⚠️ 关键限制已在文档写明：v2.10.5 等老版本无此模块收不到，须先升到 v2.24.0+。交棒给 B 端：真机验证冷启动弹窗只弹一次、设置页站内消息可回看、notice.json 改动后冷启动能拉到。

**【接手】A 端 2026-12-16 09:30**：用户反馈「那些转场 切换还没有过渡动画」。经 AskUserQuestion 确认指 **Activity 页面跳转**、发布形式 **先发 beta 验证**。排查：项目已有完整自绘动画体系（PageAnim 页面转场 / WatchMotion 页内 / WatchAlertDialogs 弹窗入场），开关默认开、17 个 Activity 全继承动画基类、最近提交未动转场核心。根因定位：DetailActivity、PlayerActivity 在 Manifest **漏配 android:theme**，落到 application 级不透明 Theme.HongguoWatch，导致自绘 SLIDE 转场被不透明窗口黑底盖住、真机看不到过渡（其余 12 个设置系页面配了半透明主题所以正常）。这两页恰是首页最频繁的跳转目标。起点 `c694ff8` 与 `mine/main` 一致、工作区干净。

**【交棒】A 端 2026-12-16 09:05**：✅ 站内通知弹窗 UI 适配完成并发布正式版 `v2.24.1`（versionCode 114，Release 484104205）。改动：`NoticePresenter` 三类弹窗全部改走 `WatchAlertDialogs.builder(activity)` + `WatchAlertDialogs.show(activity, dialog)`——玻璃风格下 window 透明、decor 挂玻璃、文字/按钮白化（金黄→白）、列表行对比度修正，原生风格保持深色实底；函数签名 `Context`→`Activity`，MainActivity 调用处同步改具名参数。notice.json 换新 id（`2026-12-16-v2.24.1-dialog-ui-fix`）并更新文案到 2.24.1，让升级用户能看到修复后弹窗。627 单测全过、签名 33:B2:1E…0D:17:60 一致、APK 18,527,745 B、SHA `3ee73a43…bcaaea`。交棒给 B 端：真机复核玻璃/原生两种风格下冷启动通知弹窗、站内消息列表、公告详情三类弹窗的观感与按钮颜色。

**【交棒】A 端 2026-12-16 09:40**：✅ 转场修复完成，发布 beta `v2.24.2-beta`（versionCode 115，Release 484133886）。改动：Manifest 给 DetailActivity、PlayerActivity 补 `android:theme=@style/Theme.HongguoWatch.Settings`（半透明），让 PageAnim 整页横向滑入能透出下层旧页、有转场层次；新增 `PageAnimTest` 5 条单测锁定「哪些页面该做动画」的约定（首页/开屏不做、详情页/播放页/设置系做、账号同步走 SCALE）。632 单测全过、签名 33:B2:1E…0D:17:60 一致、APK 18,528,021 B、SHA `a8084098…c19b1`。**先发 beta 供真机验证**：prerelease=true，`releases/latest` 仍指 v2.24.1 正式版，不影响正式更新通道。交棒给 B 端：真机从首页进详情页/播放页，确认能看到整页横向滑入（而不是黑底闪一下），并确认视频播放/封面在半透明主题下无异常。

## 五·C、资料同步日志（每次更新必登记）

> 格式：`端 / 时间 / 同步了什么 / 提交 SHA`

- **B 端 / 2026-12-14 09:55** / 发 `v2.19.9-beta`（versionCode 80，Release 480986884）：修 2.19.8 的「设置恢复后不即时生效」——`SettingsActivity` 原来自建 `SwipeTasteStore(this)`，`learn()` 只更新自己实例的 `cached` 并写盘，而 `AppContainer.swipeTaste`（主页缓存卡过滤、播放器 `swipeCards` 过滤都用它）内存里仍是旧 `hidden`，必须重启才刷新。改为两处都走 `container.swipeTaste`，与 `MainActivity`/`PlayerActivity` 共用同一实例。576 用例全过，`assembleRelease` 成功、签名 33:B2:1E…0D:17:60，SHA-256 `4e897b28…8cb91f`；直连/镜像均 200、18,474,525 B 一致，`releases/latest` 仍 v2.12.0 /`cb0d64c`
- **B 端 / 2026-12-14 09:40** / 发 `v2.19.8-beta`（versionCode 79，Release 480984642）：用户反馈「黑名单没看见 / 热度标识不见了」。① 设置 → 刷剧新增 `swipeHiddenSeriesButton`（`swipeHiddenSeriesStatus` 显示「N 部/无」），弹窗按标题列出已屏蔽剧，点一部 `SwipeTasteStore.unhide()` 解除拉黑并把 `hidden_entries` 里记录的权重取反加回题材分，剩多个连续弹；② 新增 `HiddenSeries`/`SwipeHidden`（`id\u0001标题\u0001权重`），`learn(..., title)` 在 hidden 变化时维护 `hidden_entries`，旧 `hidden_ids` 无标题兜底；③ 修热度——`swipeHeatText` 改为 `heatText → formatCollectCount(collectCount) → 「热度」` 三级兜底，`swipeHeatBox` 恒 VISIBLE，不再空一部少一格；④ 三套 settings 布局同步加行（id 集合 50 一致），新增 3 条 SwipeHidden 编解码单测，576 用例全过；`assembleRelease` 成功、签名 33:B2:1E…0D:17:60，SHA-256 `5819996e…99356e`；直连/镜像均 200、18,474,153 B 一致，`releases/latest` 仍 v2.12.0 /`deb9189`
- **B 端 / 2026-12-14 09:20** / 发 `v2.19.7-beta`（versionCode 78，Release 480974519）：「不感兴趣」补撤销。① 布局新增 `swipeUndoBar`（`bg_swipe_undo` + 内嵌「撤销」`swipeUndoAction`，elevation 32dp），`SWIPE_UNDO_MS=5s` 自动收起；② `undoSwipeDislike()` 解除 `hidden`、用 `swipeUndoWeight` 反向抵消题材分、把卡片 `add(at, card)` 插回原位置，插入点在当前部之前才顺延 `swipeIndex`，不打断正在播的下一部；③ 换频道 / 换一批 / `setSwipeChromeVisible(false)` 都 `hideSwipeUndo()`；④ `dislikeSwipeSeries()` 去掉 `liked=false/digged=false`，拉黑不再误清收藏；⑤ 新增 SwipeTaste 2 条单测（撤销回补分数并重现、无权重时只解除拉黑），573 用例全过；`assembleRelease` 成功、签名 33:B2:1E…0D:17:60，SHA-256 `f514ab6f…c93a977`；直连/镜像均 200、18,471,877 B 一致，`releases/latest` 仍 v2.12.0 /`57ec489`
- **B 端 / 2026-12-14 09:05** / 发 `v2.19.6-beta`（versionCode 77，Release 480968172）：刷剧右栏新增「不感兴趣」（`swipeDislikeButton` + `ic_swipe_dislike`）。`SwipeTasteProfile` 增 `hidden` 集合、`SwipeTaste.WEIGHT_DISLIKE=2.2`、`learned(..., hidden)`、`rank` 开头剔除；`SwipeTasteStore` 存 `hidden_ids`；`PlayerActivity.dislikeSwipeSeries()` / `dismissCurrentSwipeCard()` 删卡前进；`rankSwipe`、`mergeSwipeCards`、续页、`MainActivity` 两处取数全部过滤。右栏尺寸抽 `@dimen/swipe_rail_*` 并按 `values-h480dp` 分档。571 用例全过，直连/镜像均完整 18,469,825 B /`b3d87e0`
- **B 端 / 2026-12-14 08:45** / 发 `v2.19.5-beta`（versionCode 76，Release 480955019）：① 设置新增「刷剧 · 个性化推荐」开关，默认开；关闭后 `fetchRecommend` 不带账号 Cookie、`rankSwipe` 保持原序、`learnSwipeTaste` 与同题材补位停用；② `ic_swipe_refresh` 改正为实心闭合路径，修真机碎线（v2.19.3 事故）。568 用例全过，直连/镜像均完整下载 18,463,125 B；同日删掉只建了 Release 没传资产的 v2.19.4-beta /`a311573`
- **B 端 / 2026-12-13 02:20** / 新建 `PROJECT.md`（全项目资料数据方案总览），`HANDOFF.md` 增加「零、资料同步铁律」与本节 / 见本次提交
- **B 端 / 2026-12-13 02:21** / 新增 `scripts/sync-check.sh` 一键同步校验脚本，铁律第 6 条接入 / 见本次提交
- **B 端 / 2026-12-13 04:10** / 修复「检查更新连不上服务」：检查请求改为镜像优先（gh-proxy 可代理 API），升 2.11.13-beta，补单测 / 见本次提交
- **A 端 / 2026-12-13 02:23** / 确认已完整读到 B 端 `PROJECT.md`+`sync-check.sh`+两笔提交；运行 `sync-check.sh` 全项通过（退出码 0，WARN=0）；合并重复的同步规则章节为「一·B 登记格式」，统一到 B 端「零、资料同步铁律」框架 / 见本次提交
- **A 端 / 2026-12-13 02:36** / 修复 App 图标：自适应前景三角改为最大连通域精确抠图并居中（旧版偏移+偏小），重生成 5 密度 mipmap + 自适应 bg/fg；版本升 `2.11.4-beta`/46；`assembleRelease` 通过，从最终 APK 提取图标验证正确 / 见本次提交
- **A 端 / 2026-12-13 02:50** / 更新检测接入 beta 通道：`checkLatest(includePrerelease)` 主动检查拉 `/releases` 列表（含预发布），静默检查仍走 `releases/latest`；`RemoteUpdate.pickBestRelease` 抽出可测纯函数；版本升 `2.11.5-beta`/47；已建 GitHub 预发布版 `v2.11.5-beta`（含 APK）；`RemoteUpdateTest` 13 用例全通过 / 见本次提交
- **A 端 / 2026-12-13 02:55** / `scripts/sync-check.sh` 第 3 项改为从 `/releases` 列表取最高版本（含预发布），避免 beta 版本被 `releases/latest` 漏掉而误报 WARN / 见本次提交
- **A 端 / 2026-12-13 02:52** / 发 `2.11.6-beta`/48 预发布版（功能与 2.11.5-beta 一致，仅版本号递增）用于实测：装上 2.11.5-beta 后主动检查可发现 2.11.6-beta；静默检查仍不提示。实测记录见五·C 下方表格 / 见本次提交
- **A 端 / 2026-12-13 03:02** / 图标比例重做：自适应前景三角由画布 61% 降到 42%（圆/方/圆角方均不触边），传统 mipmap 深色方块由 100% 收到 84%（四周留 8% 透明边），应用内 `brandIcon`/`appIcon` 改用新增 `drawable-*/brand_triangle.png`（透明底纯金镂空三角）；版本升 `2.11.7-beta`/49，已发预发布版；从最终 APK 解包核对比例 42%/84% 正确 / 见本次提交
- **A 端 / 2026-12-13 03:10** / 修「我的」页头像位突兀：`mineAccountAvatar` 62dp→46dp、`bg_avatar_ring` 去掉 2dp 金色描边改 1dp #2E2E2E 轻边、未登录占位从 `ic_brand_mark`（深色圆角方块）换 `brand_triangle`（透明底纯金三角）、`bindAccountAvatar` 按状态设 12dp 留白；版本升 `2.11.8-beta`/50，已发预发布版并上传 APK / 见本次提交

- **A 端 / 2026-12-13 03:20** / 三角几何规范化：新增 `gen_v6` 用三点仿射把材质映射成外接圆同心的正三角形（三顶点距圆心误差 <2px）；重建 `brand_triangle`/`hg_icon_foreground`/`ic_launcher(_round)` 全套；修复圆形裁切遮罩直径错误（原遮罩铺满画布导致圆版未裁）；「我的」页三角 `padding 12dp→7dp`；版本升 `2.11.9-beta`/51，已发预发布版 / 见本次提交

- **A 端 / 2026-12-13 03:32** / 全局动效：`WatchMotion` 增加 `delayMs`/`bump`/`press`/`release` 与 `View.attachPressFeedback()`；首屏卡片逐张上浮（最多 8 张、间隔 28ms）；底栏选中胶囊弹跳；首页卡片与「我的」入口按压回弹；首页↔我的方向对调——`animatePageIn` 参数改为语义明确的 `fromLeft`（Slide 表示运动方向，原 `fromRight` 名实相反），回首页左侧进、进我的右侧进，库页/分段方向一并校正；版本升 `2.11.10-beta`/52，已发预发布版 / 见本次提交

- **A 端 / 2026-12-13 03:36** / 切换衔接改用淡出淡入：新增 `fadeIntoMine`/`fadeOutOfMine`（`mineContent` 在 FrameLayout 中 z 序高于列表，故只动上层 alpha、下层保持 1 做视差，避免双层同降叠出黑帧）；`showHome` 的进入动画移到 `applyHomeChrome()` 之后并区分 `leavingMine`；`showLibrary` 的 `MINE→LIBRARY` 走 `fadeOutOfMine`；新增 `setPageTitle` 让标题换字上浮淡入；`mineContent` 补 `@color/bg` 底色避免淡化时与列表叠影；两层动画前先 `cancel` 并复位 alpha/translation，快速来回切不叠偏；版本升 `2.11.11-beta`/53，已发预发布版 / 见本次提交

- **A 端 / 2026-12-13 03:48** / 修复切页跳动：根因是切「我的」时 `searchRow`/`categoryScroll`/`homeNavScroll` 被 GONE，`LinearLayout` 重排使内容区整体上移约 60dp，而交叉淡化让旧页仍可见，于是看到首页「跳」到上方。改为 `fadeThrough`（`PAGE_FADE_OUT_MS=100` 淡出到黑 → 切换布局 → `PAGE_FADE_IN_MS=190` 淡入），并加 `abortFade()` 处理连点；`animatePageIn` 的 `startAlpha` 由 0.3 改 0、位移 20dp→12dp；版本升 `2.11.12-beta`/54 / 见本次提交
- **B 端 / 2026-12-13 04:20** / 发布 `v2.11.13-beta` 预发布版（Release id 479802106，资产 `hongguo-watch-2.11.13-beta-universal.apk` 17.53MB）。实测验证：镜像可代理 `/releases?per_page=5` 列表并读到 2.11.13-beta、`releases/latest` 仍指向 v2.11.3（正式通道未污染）、镜像分片下载 HTTP 206 可用；同步更新 `dist/SHA256SUMS.txt` 与 `PROJECT.md` §3 / 见本次提交

- **A 端 / 2026-12-13 04:40** / 发布 `2.12.0` **正式版**（versionCode 56）：内容为 2.11.4→2.11.13 全部 beta 收口（图标外接圆几何、我的页头像收敛、全局动效、首页/我的方向对调+淡出淡入+切页跳动修复、beta 通道、镜像优先检查）；`assembleRelease` + `testReleaseUnitTest` 475 用例全通过；Release id 479817424、资产 `hongguo-watch-2.12.0-universal.apk` 17.53MB；实测 `releases/latest` 已由 v2.11.3 切到 **v2.12.0**，下载直链 HTTP 200 / 18380464 字节 / 见本次提交
- **B 端 / 2026-12-13 18:25** / 修复「手指划过卡片不回弹」：用户提供 9.7s 录屏，逐帧测得「账号与同步」「继续播放」卡片左边界内缩 11px（卡在 0.95 缩放）数秒不回弹。根因是 `WatchMotion.release()` 在 `DOWN→CANCEL` 不足一帧、press 动画尚未跑时读到 `scaleX==1f` 直接 early-return，press 随后把卡片永久停在 0.95；点击因 press 已跑完故正常。修复：release 先收尾该视图未完成动画再以终态为起点回弹；DOWN 加残留缩放归位兜底。版本升 `2.12.1-beta`/57，475 用例全通过，`assembleRelease` 成功，签名一致 / 见本次提交
- **B 端 / 2026-12-13 18:50** / 全局动效深度优化：全盘盘点后覆盖三大盲区——① 引擎层新增 `easeOutBack` 轻微过冲曲线（bump/release 手感更弹，实测过冲仅约 8%）、`staggerEnter` 批量错落入场工具；② 按压反馈扩展到 Episode/EpisodeComment/OfflineCache/RedfruitCloud 四类列表，并加幂等 tag 防复用叠加；③ WatchAlertDialogs 弹窗统一 popIn、UpdateActivity 状态切换淡入。MainActivity 列表入场改复用 staggerEnter。版本升 `2.12.2-beta`/58，475 用例全通过，签名一致 / 见本次提交
- **B 端 / 2026-12-13 19:10** / 新增设备检测与设备页：新 `ui/DeviceInfo.kt` 只读汇总设备/系统信息（形态走 DeviceFormDetector，系统走 `type.watch` feature + UI_MODE_TYPE_WATCH + Build.VERSION，分类纯函数可 JVM 单测）；新 `ui/DeviceActivity.kt` + `activity_device.xml` 两层胶囊（手机/手表/其他 + Android/WearOS/其他，默认落检测结果、手动切换持久化到 DeviceSelection）与设备/系统信息卡；显示与交互页（DisplaySettingsActivity）新增「设备」入口；Manifest 注册、strings 补齐。版本升 `2.12.3-beta`/59 / 见本次提交
- **B 端 / 2026-12-13 19:35** / 设备与屏幕形状合并为独立板块：设置主页「显示与交互」新增平级入口 `deviceShapeButton`（文案「设备与屏幕形状」，状态显示自动识别结论）；`activity_device.xml` 加入第三层「屏幕形状」胶囊（自动/圆形/方形），`DeviceActivity` 加载 `WatchDisplaySettings.shape`、点击即时 `save()` 生效并 tint 选中态；`activity_display_settings.xml` 移除设备入口与形状板块，`DisplaySettingsActivity` 清理 shape/setShape/设备 label，恢复默认改为 `copy(shape = current.shape)` 防覆盖；`SettingsActivity` 状态默认判断去掉 shape、新增两个 label 辅助方法。版本升 `2.12.4-beta`/60，`assembleRelease` + `testDebugUnitTest` 全过、v2 签名一致（33:B2:1E…0D:17:60），本地已构建待推送发布 / 见本次提交
- **B 端 / 2026-12-13 20:00** / 修复下载进度卡 100% 与取消失效（用户实测反馈：进度 100% 且速度仍在变、仍显示"连接线路 3/4"；中途取消一次后仍在下）：根因两处——① `UpdateDownloadManager.onProgress` 用 `maxOf(raw, cur.percent)` 做"只增不减"，换线路时下载器回传 0 被吞掉，进度卡历史最高值；② `cancelDownload()` 先 `cancel()` 置 flag 再 `reset()` 把 flag 清回 false，旧协程停不下来、继续跑并可能被二次 `start()` 起新协程抢写同一 `.part`。修复：新增 `data/DownloadProgressRules.kt` 纯规则（换线路归零 `percentAfterStage`、未完成封顶 `displayPercent` 99%）；`UpdateDownloadManager` 改**每轮独立取消标志**（`activeCancel`）+ 自增 `runSeq` 轮次隔离，`cancel()` 置标志并 `UpdateApkInstaller.abortActiveDownload()` 断开连接、立即落 CANCELLED 终态，旧轮回调/结果凭 `isCurrentRun` 丢弃；`UpdateApkInstaller` 记录 `activeCall` 供取消时 `call.cancel()` 秒断，循环内进度封顶 99%、仅校验通过置 100；`UpdateActivity`/`SettingsActivity`/通知的进度文案改为「速度为 0（真在连接）才显示线路号，在下时显示真实字节进度」。新增 `DownloadProgressRulesTest`（7 用例，总 486）。版本升 `2.12.5-beta`/61 / 见本次提交
- **B 端 / 2026-12-13 20:25** / 重做按压回弹手感 + 全局动效提速 + 修复 WiFi 图标（用户反馈：点击回弹卡卡的、要求检测所有动效；截图指出 WiFi 图标异常）：① 手感根因——旧组合 `70ms 缩到 0.95 + 190ms easeOutBack 回弹`，`easeOutBack` 前 40% 时间走完 96% 行程、剩 110ms 几乎不动但过冲摊到 0.5% 不可见，观感即"弹完还黏一截"；改为 `PRESS_MS=90 / PRESS_SCALE=0.96 / RELEASE_MS=120 / easeOutQuad`，总时长 260→210ms；② `press()` 去掉 ACTION_DOWN 硬归位（只在 scale 越界 `[0.9,1.05]` 兜底），连按不再"先弹回 1 再缩下去"抖一下；③ `attachPressFeedback` 区分 UP（正常回弹）与 CANCEL/超 slop MOVE（`releaseQuick` 80ms），列表滚动时卡片不再边滑边缩放；④ 转场 `PageAnim` 300/250→230/190ms、`easeOut` 改二次缓出，主页淡出 100→90、淡入 190→170，卡片入场 230/28→210/24，Tab bump 200→150；⑤ 全盘排查发现 `SplashActivity` 唯一残留 `View.animate()`，在 `animator_duration_scale=0` 的 ROM 上会硬闪，改走 `WatchMotion.bump`；⑥ `ic_settings_wifi.xml` 旧圆点 `M12,18a2,2 0,1 0,0 0.01z` 是退化弧（起终点距 0.01、半径给 2），实际画不出点、整体只剩两道疏弧，替换为三段环带 + 实心圆点（已渲染核对）。版本升 `2.12.6-beta`/62，486 用例全过、`assembleRelease` 成功、v2 签名一致（33:B2:1E…0D:17:60）/ 见本次提交
- **B 端 / 2026-12-13 22:10** / 新增刷剧模式（用户需求：像红果/抖音一样刷短剧，刷到喜欢的就看；确认「换下一部剧」+「底栏新增刷剧 Tab」）：① 数据层 `data/SwipeQueue.kt` 纯函数——`sanitize`（过滤空/去重/上限 30 生成 seriesId 剧单）、`normalize/nextIndex`（末部循环回首部，抖音式无限刷）、`previousIndex`（首部停住）、`at`，8 条单测；② `MainActivity` 底栏由 3 Tab 变 4 Tab（新增 `tabSwipe`「刷剧」+ `ic_tab_swipe_gold`），`startSwipeMode()` 拉 `repo.recommend()` 生成剧单以 `PlayerActivity`+`EXTRA_SWIPE_MODE`/`EXTRA_SWIPE_SERIES_IDS` 启动；③ `PlayerActivity` 新增刷剧分支：`prepareSwipeCurrent()` 每部只取首集，`swipeTo/swipeNext/swipePrevious` 复用跨季切换重置逻辑（`releasePlayer`+`resetPlaybackRecoveryState`）带 `swipeTransitioning` 防抖，`onEpisodeCompleted()` 播完自动换下一部，`classifyGesture` 在 swipeMode 下竖向为主判 `SWIPE_DRAMA`、抬手按 `touchSlop×4` 阈值切剧，`watchFullButton`→`exitSwipeToFullSeries()` 退刷剧进整部连播并恢复轮盘；④ 刷剧 UI 收掉选集/评论/缓存控件、禁用选集轮盘，普通播放路径完全不受影响；`swipeIndex` 存 `onSaveInstanceState`。版本升 `2.13.0-beta`/63，494 用例全过（新增 swipe_queue 8 条）、`assembleRelease` 成功、v2 签名一致（33:B2:1E…0D:17:60）/ 见本次提交
- **B 端 / 2026-12-13 23:10** / 刷剧重做为抖音式跟手翻页（用户上传抖音录屏，要求「这种效果」）：① 逐帧拆解 6.2s 录屏（20fps）确认三件事——整页跟手滑动、顶部频道固定、右侧竖排操作栏+底部文案；② 布局 `activity_player.xml` 新增 `swipeNextCard`/`swipePrevCard` 封面页（在视频层之下）、`swipeCoverLayer` 切换遮罩、`swipeChrome`（右栏+文案）、`swipeTopTabs`（推荐/热榜/漫剧）、`swipeBack`，底部 CTA 改「看全剧 / 换一部」；③ 手势 `applySwipeDrag` 把 `playerView`/`ijkTexture`/`danmaku`/`swipeChrome`/`swipeCoverLayer` 整页 `translationY`，封面页按 `±h+dy` 补位；`data/SwipePager.kt` 纯函数 `decide`（16% 屏高或 320ms 内 3×slop 轻扫）与 `dragWithEdgeResistance`，8 条单测；④ 落位先 `showSwipeCover` 盖屏再归零换源，首帧/9s 超时淡出，失败回退文案与高亮；⑤ 新增 `data/SwipeFeed.kt`（卡片元数据随 Intent 同序带入 + 详情回填），`MainActivity.startSwipeMode()` 改传 6 组同序数组；⑥ 右栏追剧走 `repo.toggleFavorite`、评论复用评论面板、分享走系统 chooser；顶部频道接 `recommend`/`rank("hot-drama")`/`rank("hot-comic-drama")`，切换前先验证首部详情；⑦ `applySwipeFillAspect` 竖屏 FILL/横屏 FIT，退出还原 `resizeMode`；⑧ 修掉旧版「先 prepare 再 saveProgress」把旧剧进度写到新剧的问题。版本升 `2.14.0-beta`/64，507 用例全过、`assembleRelease` 成功、签名一致（33:B2:1E…0D:17:60）/ 见本次提交
- **B 端 / 2026-12-13 23:26** / 刷剧三问题修复（用户反馈「只有几部剧 / 所有按键按不了 / 能否按红果做个性化」）：① 剧少——`data/SwipeFeedLoader` 按 offset/sessionId 连翻（最多 6 页）攒 `DEFAULT_WANT=30`，去重保序、`nextOffset` 不前进或整页无新卡即停；`loadMixed` 在推荐不足 2/3 时并热榜+漫剧并置 `hasMore=false`（防游标串频道）；播放器 `maybeLoadSwipeMore()` 在剩余 ≤4 部时单页补投，只追加不重排；游标走 `EXTRA_SWIPE_FEED_*` + `STATE_SWIPE_*`；② 点不动——根因是 `gestureLayer`（match_parent + clickable + `bindControls()` 里 `bringToFront()`，elevation=1dp）在触摸分发中压过刷剧层；`swipeChrome`/`swipeTopTabs`/`swipeBack` 提到 3dp，并在 `applySwipeChrome()` 按「手势→文案→频道→返回→controlsOverlay(4dp)→sheetScrim(8dp)」置顶，新增 `SwipeOverlayOrderTest` 读布局回归；③ 个性化——`data/SwipeTaste` 纯函数 + `SwipeTasteStore`（SharedPreferences，无账号）：看全剧 +3、收藏 ±2、看完一集 +1、停留 ≥20s +0.4，快速划走不扣分；`rank()` 按题材亲和度（sqrt 归一）+ 收藏加权 + 已看降权 + 轻热度排序，每 6 部插 1 个探索位，冷启动保持服务端原序；标签由详情 `series.tags` 回填。新增 17 条单测（Loader 9 / Taste 7 / 层级 1），524 用例全过、`assembleRelease` 成功、签名一致（33:B2:1E…0D:17:60）/ 见本次提交
- **B 端 / 2026-12-13 23:36** / 刷剧手势改版（用户要求「去掉分享；连击≥2 收藏、单击暂停，不再单击唤出控件；封面超出圆圈」）：① 新增 `data/SwipeTapGesture`（260ms 窗口 `nextChain`/`isFavorite(≥2)`/`suppressMs=520`）与 6 条单测；② `handleGesture` 干净抬手在刷剧时走 `handleSwipeTap()`，第一击挂 `gestureHandler` 260ms，期内再来一击 → `favoriteSwipeSeries()`（只加不减，已追过只 bump+轻提示），超时 → `togglePlayPauseGesture()`；收藏后静默 520ms 防余波再暂停；③ 单击不再 `performClick()` 弹控件（`onSingleTapConfirmed`/`onDoubleTapEvent` 加 `!swipeMode`，`gestureLayer` click 加 `!swipeMode` 分支）；④ 切剧/退出/销毁 `cancelSwipeTapPending()`；⑤ 收藏拆 `setSwipeFavorite(add)` + `toggleSwipeFavorite()` + `favoriteSwipeSeries()`，异步回来校验 `seriesId` 防串台；⑥ 去掉 `swipeShareButton`（布局/绑定/`shareCurrentSeries`/`ic_swipe_share`/3 条文案）；⑦ 圆形封面改 `binding.swipeAvatar.load(...) { transformations(CircleCropTransformation()) }`，空封面清 drawable，修「封面溢出圆圈」。版本升 `2.16.0-beta`/66，530 用例全过、`assembleRelease` 成功、签名一致（33:B2:1E…0D:17:60）/ 见本次提交
- **B 端 / 2026-12-13 23:43** / 刷剧加「更多」（用户「增加更多」，接上版单击不弹控件的空档）：① 布局在 `swipeBack` 对称位加 `swipeMore`（34dp、`bg_player_pill`、`ic_more_vert`、top|end、elevation 3dp）；② `applySwipeChrome` 绑定 → `showControls(autoHide=false)`，面板不自动收；③ `setSwipeChromeVisible` 纳入 `swipeMore`，置顶序列与 `applySwipeSafeInsets`（`rightMargin = pad.right + 4dp`、`topMargin = pad.top + 8dp`）与返回键完全对称；④ `handleSwipeTap` 的延迟动作改为 `if (controlsVisible) hideControls() else togglePlayPauseGesture()`，面板开着时点画面只收面板；⑤ `showGestureHint` 新增 `durationMs`，首刷提示改两行（单击暂停/双击追剧/右上更多）并延长到 2.6s；⑥ 新增 `swipe_cd_more` 无障碍文案。版本升 `2.16.1-beta`/67，530 用例全过、`assembleRelease` 成功、签名一致（33:B2:1E…0D:17:60）/ 见本次提交

- **B 端 / 2026-12-14 00:20** / 刷剧「进入慢 + 个性化不足」修复（用户反馈：① 进入刷剧很慢 ② 能不能像抖音一样推荐喜欢的相似题材）：① 秒进——`startSwipeMode()` 改为读 `HomeFeedCache` 的推荐首页直接起播（0 网络），没缓存才 `SwipeFeedLoader.firstPage()` 拉一页；新增 `EXTRA_SWIPE_FEED_FROM_CACHE`，播放器 `startSwipeFill()` 起播后先拉最新首页替换、再顺游标续页到 `SWIPE_TARGET_DEPTH=36`，最后按口味捞同题材；补卡统一走 `SwipeFeed.insertAfter()`（只插当前部之后，索引不漂），`maybeLoadSwipeMore()` 在加深任务运行时让路；切频道也从「连翻多页」改成「一页起播 + 后台补」；首部详情失败自动往后试 3 部，缓存过期不空转；② 个性化——`AppSourceClient.genresOf()` 从 `sub_title_list`(3/32) 解析题材，推荐/分类/榜单统一带上；新增 `data/SwipeTags` 把「12.3万收藏」这类热度标签挡在口味外；`SwipeTaste.diversify()` 同题材最多连排 2 部；`SwipeTaste.topTags()` + 新增 `data/SwipeInterest`/`SwipeInterestCache`（label↔selector 缓存 3 天）用最重题材去分类频道捞同类型，插到当前部后第 4 位；`SwipeTaste.seeded()` + `SwipeTasteStore.seedFromLibrary()` 首次进入用本机收藏/历史补种；新增 `series_tags` 小抄（详情/播放器拿到 tags 就记），收藏时不必再拉详情；③ 单测——新增 SwipeTags/SwipeInterest（含 codec）与 Loader/Taste/Feed 用例共 22 条，552 用例全过；`assembleRelease` 成功、签名一致（33:B2:1E…0D:17:60）/ 见本次提交

- **B 端 / 2026-12-14 00:35** / 刷剧推荐对齐官方账号画像（用户反馈：红果 App 本身就能刷剧、按喜欢推荐视频）：定位到推荐流 `fetchRecommend()` 只带设备登记身份、从不带登录 Cookie，所以无论是否登录都是游客推荐。修复：① `AppSourceClient` 把 `commentListAuthProvider` 泛化为 `accountAuthProvider`，新增 `accountCookies()` 合并设备 Cookie + 账号会话，推荐流首次尝试带账号 Cookie，全部 host 失败才退回游客；② `SwipeTaste.rank(..., trustServerOrder)` 在登录态只做题材打散（同题材≤2）不重排；③ `MainActivity` 传 `EXTRA_SWIPE_PERSONALIZED`，`PlayerActivity` 续页/切频道保持服务端顺序，登录态跳过 `SwipeInterest` 补位；④ 热榜/漫剧一律保持榜单顺序；⑤ 单测新增 2 条（保序、打散），554 用例全过；`assembleRelease` 成功，签名一致（33:B2:1E…0D:17:60）/ 见本次提交

- **B 端 / 2026-12-14 00:45** / 刷剧「双击点赞 + 收藏改图标」（用户要求：完整点赞，触发逻辑用收藏那套，收藏以后只能点图标）：① 手势 `SwipeTapGesture.FAVORITE_CLICKS/isFavorite` → `LIKE_CLICKS/isLike`，`handleSwipeTap` 连击改调 `likeSwipeSeries()`（只加不减，已赞提示），单击暂停不变；② 收藏只剩 `swipeFavButton` 图标点击，删除连击调用的 `favoriteSwipeSeries()` 死代码；③ 右栏新增 `swipeLikeButton/swipeLikeIcon/swipeLikeCount`，`toggleSwipeLike()` 可赞可取消，`refreshSwipeLike()` 同步图标/计数；④ 新增 `DiggCountParser`（direct/nested 字段 + 「1.2万点赞」文案兜底），`Series/SwipeCard` 增 `diggCount`，推荐/榜单解析并随 Intent 传入；⑤ 口味：`SwipeTasteProfile.digged`、`WEIGHT_LIKE=1.2`、`DIGGED_BONUS=0.8`，点赞不触发「已看降权」，`SwipeTasteStore` 持久化 `digged_ids`；⑥ 首刷提示改「双击点赞 · 点 ❤ 追剧」；⑦ 单测 +6（DiggCountParser 4、口味 2），560 全过；`assembleRelease` 成功、签名一致 / 见本次提交

- **A 端 / 2026-12-14 07:25** / 多套 UI 按设备自动切换（用户要求「全局优化、场景兼顾」，方案选多套同名 layout + 设备档位）：① 新 `ui/UiVariant.kt` 把系统/设备/屏幕归一为五档（Wear/圆屏/紧凑/标准/大屏），纯函数 `from()` + 列数映射可 JVM 单测，`UiVariantTest` 8 用例；② 主界面 `activity_main`、设置页 `activity_settings` 新增 `layout-round/`（四角避让 `ui_round_corner_guard`、头像加大、底栏加高）与 `layout-sw600dp/`（宽松留白、大头像）两套同名布局，脚本从默认派生并校验 id 集合一致（66/47），ViewBinding 不改；③ 新增 `values-w240dp/dimens.xml`（240–360dp 中等方表档）与圆屏专属 `ui_round_*` dimens（基础目录补默认值过 lint）；④ `MainActivity` 首页/瀑布列数改按档位（大屏 4/3、标准 3/2、手表·圆屏 2/2）；⑤ 修复 `WatchDisplaySettings.withDisplayResources` 空 Configuration 丢失 round/uiMode/orientation 导致缩放后选错档。版本升 `2.19.0-beta`/71，`assembleRelease` + `testReleaseUnitTest` 568 用例全过（0 失败），签名一致 33:B2:1E…0D:17:60，SHA-256 `dfd496ac…f947f42`；已发布预发布版 Release id 480908396（资产 `hongguo-watch-2.19.0-beta-universal.apk` 18,459,308 B + SHA256SUMS，prerelease=true、`releases/latest` 仍为 v2.12.0 未污染）/ 见本次提交

- **B 端 / 2026-12-14 07:52** / 播放页锁定/解锁图标统一（用户反馈「锁定 解锁图标风格不一样」）：① 新增 `res/drawable/ic_player_unlock_gold.xml`——与 `ic_player_lock_gold` 同锁身圆角矩形、同 1.8 描边、同 #FFC93C、同钥匙孔（圆点 + 竖槽），仅锁梁改「右侧铰接、向上绕过锁身后向左外伸悬空」；② `activity_player.xml` 的 `unlockButton` 由 `@drawable/ic_unlock` 改指新图标；③ 删除已无引用的 `ic_unlock.xml`（#F2F4F7 白色实心，与播放页金色线性语言冲突）；④ 尺寸 34dp / 内边距 7dp / 圆底 `bg_lock_chip` / elevation 6dp / 命中扩展全未动，纯换图；⑤ 无头浏览器按 24 视口渲染比对「锁定-解锁-旧图标」三态，确认同族且开合可辨。版本升 `2.19.1-beta`/72，568 用例全过（0 失败），`assembleRelease` 成功，签名 33:B2:1E…0D:17:60，SHA-256 `bbcc8503…ee1151`；发布预发布版 Release 480924551（`hongguo-watch-2.19.1-beta-universal.apk` 18,459,605 B + SHA256SUMS，直连/镜像均 206，`releases/latest` 仍 v2.12.0）/ 见本次提交

- **B 端 / 2026-12-14 08:05** / 解锁钮同位 + 解锁图标去粘连（用户反馈「解锁图标好像有点问题，点击后位置不一样」）：① 根因——`lockButton` 在 `midControls` 内垂直居中，`unlockButton` 是根布局浮层（`START|CENTER_VERTICAL` + `marginStart=sidePad`），横纵各差数 dp，锁定时看着跳到左边；② `setLocked(true)` 先 `captureLockChipAnchor()` 记录锁定钮相对 `playerRoot` 的矩形（扣根布局 padding），`ensureUnlockChipInteractive()` 再 `applyLockChipAnchor()` 设 `TOP|START` + `marginStart/topMargin` 贴同一坐标；③ `applyRoundPlayerChrome()` 在 `locked` 时跳过解锁钮 gravity 重置，避免 inset 刷新把位置改回去；量不到锚点（控件已 GONE/未布局）保持默认靠左居中兜底；④ 解锁图标锁梁由「左下斜切」改为「左端水平外伸悬空」——旧版斜线末端压在锁身左上角，看着像缺了个口；⑤ 无头浏览器按 24 视口三态比对，确认不粘连、重心居中。版本升 `2.19.2-beta`/73，568 用例全过（0 失败），签名 33:B2:1E…0D:17:60，SHA-256 `cd7e1a92…a981e8`；发布预发布版 Release 480933040（APK 18,459,937 B + SHA256SUMS，直连/镜像均 206，`releases/latest` 仍 v2.12.0）/ 见本次提交

- **B 端 / 2026-12-14 08:18** / 刷剧「换一批」+ 右栏顺序 + 解锁图标断口（用户反馈「解锁图标变化不明显、多了一条杠」「刷剧增加刷新按键」「评论区与热度互换位置」）：① 解锁图标锁梁由水平外伸改为「右侧接锁身向上绕过顶部、左上方约 10 点方向断开」——外伸段真机看着像多画一杠，断口版与锁定图标差异更直白；② 右栏新增 `swipeRefreshButton`（`ic_swipe_refresh` + 「换一批」），`refreshSwipeFeed()` 重拉当前频道第一页、`SwipeTaste.rank` 后整条替换并 `switchSwipeTo(0)` 起播，`startSwipeFill()` 继续补深度；服务端返回同一页时把当前这部挪到末尾，只有一部且相同则提示「暂时没有新剧」；③ 右栏顺序改为 点赞 / 追剧 / 评论 / 热度 / 换一批（评论是可点操作，热度只做展示），布局块整体调换，id 不变。版本升 `2.19.3-beta`/74，568 用例全过（0 失败），签名 33:B2:1E…0D:17:60，SHA-256 `5eeafe28…75ee0b`；发布预发布版 Release 480941320（APK 18,461,953 B + SHA256SUMS，直连/镜像完整下载均 200、大小一致）/ 见本次提交

- **A 端 / 2026-12-14 22:05** / 修复个性化照片背景不显示（用户真机反馈：设置里「已启用照片背景」但首页仍纯黑）：① 根因——`PersonalBackgroundLayer.install()` 把照片设在 window 背景上，但所有页面根布局自带不透明 `@color/bg`、`PageAnim.ensureOpaque`/`contentOf` 还会给 `android.R.id.content` 容器填 `@color/bg`、`mineContent` 也有独立不透明底，三层把 window 背景整块盖住；② 修复——照片改铺 `android.R.id.content` 内容容器层（转场位移的就是它，照片随整页一起动），页面根布局背景临时置透明（原背景 WeakHashMap 保存、无照片时还原）；③ 三套 `activity_main`（默认/round/sw600dp）去掉 `mineContent` 的 `@color/bg`；④ 版本升 `2.21.1-beta`/83，584 用例全过（0 失败），`assembleRelease` 成功、签名一致 33:B2:1E…0D:17:60，SHA-256 `4816b85d…d775b`，18,487,097 B；发布预发布版 Release 481741964（资产齐全、`releases/latest` 仍 v2.12.0）；交付 `/workspace/短剧屋-v2.21.1-beta-修复照片背景.apk` / 见本次提交

- **A 端 / 2026-12-14 22:20** / 修复检查更新下载卡「线路 1/4」并发布预发布版 Release 481752028：① 新增 `data/DownloadRace.kt`（`tryWin`/`winnerIndex`/`isLost` 纯 CAS）；② `UpdateApkInstaller.download` 改为全部候选线路并发起跑，各自写独立 `.part` 分片，谁先读到第一块响应体谁中选、立刻 cancel 其余线路，中选中途失败用剩余线路再竞一轮；`activeCalls` 集合化支持多连接取消；连接超时 15s→6s、读超时 60s→12s；③ `DownloadProgressRules.isNewLine` 改为任一线路变化即归零（竞速失败回退需支持）；④ 新 `DownloadRaceTest` 2 条 + 更新进度规则断言，共 586 单测全过；版本升 `2.21.2-beta`/84，`assembleRelease` 成功，签名一致 33:B2:1E…0D:17:60，SHA-256 `12c05f30…a96d74f`，18,488,505 B；发布预发布版 Release 481752028（资产齐全、`releases/latest` 仍 v2.12.0） / 见本次提交

- **A 端 / 2026-12-17 08:40** / 刷剧推荐机制重做（用户反馈「每次进去刷到那几部重复的」，要求复刻红果机制+兼顾个性化）：新增 `data/SwipeRecommender`（质量分+曝光衰减沉底+探索位+题材打散）与 `data/SwipeExposureStore`/`SwipeExposureCodec`（曝光历史，仅真正刷到的当前剧记曝光、TTL24h/上限150）；接入 `MainActivity.startSwipeMode`（缓存全老面孔时改走网络多翻页凑新）、`PlayerActivity`（rankSwipe/换一批/入口一致）；个性化关闭保持原序不记曝光；新增 22 条单测（推荐 15 + 曝光编解码 7），680 单测全过、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、SHA `f44c0ec7…a118`、18,537,160 B；升 v2.24.8-beta/121（三处版本同步）；发 beta Release 485655552（prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.8-beta-刷剧推荐重做.apk`；代码+文档已推 `mine/main` / 见本次提交

- **A 端 / 2026-12-17 10:50** / 更新检测新增正式版/测试版通道控件（用户要求「正式版本推送正式版，测试版本检测 beta」）：`RemoteUpdate` 新增 `Channel`/`defaultChannel`/`parseChannel`/`channel()`/`setChannel()`/`includePrerelease()`（beta/rc 包默认测试通道、正式包默认正式通道，切换清旧 pending）；`UpdateActivity` 顶部两枚并排 chip 切换控件，按通道重检（generation 防旧结果串台，下载中不打断）；`MainActivity` 静默检查与 `SettingsActivity` 检查同样按通道；新增 4 条单测，685 单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `519e6005…b370`、18,538,852 B；升 v2.24.9-beta/122；发 beta Release 485755950（prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.9-beta-更新通道.apk`；代码+文档已推 `mine/main`

- **A 端 / 2026-12-17 11:05** / 发布正式版 v2.25.0/123（用户「可以推送正式版本了」）：汇总 v2.24.2-beta~v2.24.9-beta（刷剧推荐重做、切集预加载、刷剧右栏放大、更新通道控件、转场修复）；`AppReleases` 新增 2.25.0 正式条目；685 单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、APK 18,539,288 B、SHA `04880e2a…5495`；GitHub 正式 Release 485772791（prerelease=false），`releases/latest` 已切到 v2.25.0，资产与本地校验一致；交付 `/workspace/短剧屋-v2.25.0-正式版.apk`；代码+文档已推 `mine/main`

- **A 端 / 2026-12-17 13:05** / 修复更新通道严格隔离（用户截图测试通道显示 2.25.0 正式版，要求正式只检正式版、测试只检 beta，并直接做正式版）：`RemoteUpdate.checkLatest(channel)` 分流 `checkStable/checkBeta`，`pickBestRelease(json, channel)` 按通道只取对应类型，BETA 无预发布返回 UpToDate(null) 不回落正式版；`isPrereleaseVersion` 兼容漏标历史 beta；三处调用改传 channel；新增/调整通道单测，687 单测全过（7 skipped）、assembleRelease 成功、签名 33:B2:1E…0D:17:60、APK 18,539,480 B、SHA `9a28b662…a6865`；升正式版 v2.25.1/124，发正式 Release 485863487（prerelease=false），`releases/latest` 已指向 v2.25.1；交付 `/workspace/短剧屋-v2.25.1-正式版.apk`；代码+文档已推 `mine/main`

## 五·D、工作前后同步确认（用户要求：每次工作前先同步，完成后再次同步）

| 端 | 时间 | 阶段 | sync-check 结果 | 说明 |
|---|---|---|---|---|
| A | 02:22 | 工作后 | ✅ 退出码0 WARN=0 | 确认起点已同步，本地=远端 a48cab4 |
| B | 02:16–02:21 | 工作前/后 | ✅ | B 端建 PROJECT.md 与校验脚本，已确认读到 A 端登记 |
| A | 02:24 | 工作前 | ✅ 退出码0 WARN=0 | 图标修复开工，起点 3b1e17c 无分叉 |
| A | 02:36 | 工作后 | ✅ | 图标修复 beta 完成，见五·C |
| A | 02:38 | 工作前 | ✅ 退出码0 | beta 更新通道开工，起点 43c44d6 无分叉 |
| A | 03:03 | 工作前 | ✅ | `git status/log` 确认起点 `89d1fd7` 与远端一致、工作区干净 |
| A | 03:12 | 工作后 | ✅ | 我的页头像收敛完成，已推 `main` 并发 v2.11.8-beta |
| A | 03:13 | 工作前 | ✅ | 起点 `ed4b21c` 与远端一致，pull 快进无变更 |
| A | 03:22 | 工作后 | ✅ | 三角几何重建完成，`9968c23` 已推，发 v2.11.9-beta |
| A | 03:23 | 工作前 | ✅ | 起点 `262c496`，pull 无变更 |
| A | 03:34 | 工作后 | ✅ | 全局动效与方向对调完成，`5b26a2b` 已推，发 v2.11.10-beta |
| A | 03:35 | 工作前 | ✅ | 起点 `6ac9058`，pull 无变更 |
| B | 23:55 | 工作前 | ✅ | 起点 `f11c0bd` 与远端一致、工作区干净 |
| B | 00:20 | 工作后 | ✅ | 刷剧秒进 + 同题材推荐完成，已推 `main` 并发 v2.17.0-beta |
| B | 00:25 | 工作前 | ✅ | 起点 `355158f`，工作区干净；按用户反馈核对推荐流身份 |
| B | 00:35 | 工作后 | ✅ | 刷剧账号画像推荐完成，已推 `main` 并发 v2.17.1-beta |
| B | 00:36 | 工作前 | ✅ | 起点 `5556c0a`，工作区干净；按用户要求做完整点赞 |
| B | 00:45 | 工作后 | ✅ | 双击点赞 + 收藏收口完成，已推 `main` 并发 v2.18.0-beta |
| A | 03:38 | 工作后 | ✅ | 交叉淡化完成，`2a46f31` 已推，发 v2.11.11-beta |
| A | 03:41 | 工作前 | ✅ | 起点 `a537855`，pull 无变更 |
| A | 03:49 | 工作后 | ✅ | 切页跳动修复，发 v2.11.12-beta |
| A | 02:52 | 工作后 | ✅（WARN=1 预期） | beta 通道完成并已发预发布版；WARN 为「本地 beta 号 ≠ releases/latest 正式 tag」，符合预期 |
| B | 04:14 | 工作前 | ✅ 退出码0 WARN=1 | 起点 `cca83d6` 与远端一致；WARN 同上（本地 2.11.13-beta 未发 Release） |
| B | 04:21 | 工作后 | ✅ 退出码0 WARN=0 | 已发 `v2.11.13-beta` 预发布版并上传资产；WARN 消除 |
| B | 18:17 | 工作前 | ⚠️ FAIL→已处理 | 本地落后 A 端 2 提交；`pull --rebase` 同步到 `34a3fc2`（2.12.0 正式版）后复检通过 |
| A | 04:26 | 工作前 | ✅ | 起点 `097d338`，pull 无变更 |
| A | 04:40 | 工作后 | 见提交后记录 | 发布 v2.12.0 正式版，latest 已指向正式版 |
| B | 19:08 | 工作前 | ✅ 退出码0 WARN=0 | 设备检测功能开工，起点 `69c30c5` 与远端一致、工作区干净 |
| B | 19:16 | 工作后 | ✅ 退出码0 WARN=0 | 设备检测页完成并已发 `v2.12.3-beta`；479 用例全过、签名一致，本地=远端 `8d1148c` |
| B | 19:27 | 工作前 | ⚠️ FAIL→网络抖动 | `PROJECT.md` 远端 HTTP 000，单独重测 HTTP 200、远端文档正常，判定为同步校验 12s 超时抖动；本地=远端 `27c80ed`、工作区干净 |
| B | 19:35 | 工作后（推送前） | 待推送后复检 | 设备与形状板块合并完成、本地已构建 `2.12.4-beta`；工作区有未提交改动属预期，提交推送后再跑 sync-check 确认为 0 |
| B | 19:43 | 工作后 | ✅ 退出码0 WARN=0 | 提交 `c9fa073` 已推 `main`，发布 `v2.12.4-beta` 预发布版（Release id 480350972，APK+SHA256SUMS 已上传、直连/镜像可见、签名一致）；本地=远端 `c9fa073`，六项全过 |
| B | 19:45 | 凭证配置 | ✅ 退出码0 WARN=1（预期） | 按用户要求保留 PAT 以便免密推送：token 存入本机 `~/.git-credentials`（权限 600），helper 链叠加 `store`；`sync-check.sh` 第6项改为「token 不得进仓库/.gitconfig，本机 600 凭证文件记 WARN」。⚠️ 沙箱若重置或 PAT 过期需重新配置 |
| B | 19:59 | 工作前 | ✅ 退出码0 WARN=1（预期） | 修复下载进度卡 100% 开工，起点 `47339ac` 与远端一致、工作区干净；WARN 为凭证保留 |
| B | 20:10 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `22c9aa5` 已推 `main`，发布 `v2.12.5-beta` 预发布版（Release id 480368450，APK+SHA256SUMS 已上传、直连/镜像可见、签名一致 33:B2:1E…0D:17:60）；486 用例全过；本地=远端 `22c9aa5` |
| B | 20:18 | 工作前 | ✅ 退出码0 WARN=1（预期） | 按压回弹 + 全局动效 + WiFi 图标开工，起点 `86e3c8e` 与远端一致、工作区干净 |
| B | 20:30 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `96949e6` 已推 `main`，发布 `v2.12.6-beta` 预发布版（Release id 480382362，APK 18,393,573B + SHA256SUMS 已上传、直连/镜像可见、签名一致）；486 用例全过 |
| B | 22:09 | 工作前 | ✅ 退出码0 WARN=2（预期） | 新增刷剧模式开工，起点 `0adaefe` 与远端一致、工作区干净；WARN 为 git fetch 网络抖动 + 凭证保留 |
| B | 22:30 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `2ecf3f2` 已推 `main`，发布 `v2.13.0-beta` 预发布版（Release id 480495072，APK 18,398,185B + SHA256SUMS 已上传、直连/镜像可见、签名一致 33:B2:1E…0D:17:60）；494 用例全过；本地=远端 `2ecf3f2` |
| B | 22:45 | 工作前 | ⚠️ 退出码0 FAIL=2 | 刷剧重做开工，HEAD `bbf9b35` 与远端一致、工作区干净；`PROJECT.md`/`HANDOFF.md` 远端 HTTP 000（12s 超时网络抖动），Release tag 获取失败记 WARN，属临时网络问题 |
| B | 23:12 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `4b98f34` 已推 `main`，发布 `v2.14.0-beta` 预发布版（Release id 480524393，APK 18,418,187B + SHA256SUMS 已上传、直连 206/镜像 206、签名一致 33:B2:1E…0D:17:60）；507 用例全过；本地=远端 `4b98f34`，六项全过（WARN 为凭证保留） |
| B | 23:26 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `11038b9` 已推 `main`，发布 `v2.15.0-beta` 预发布版（Release id 480536764，APK 18,424,303B + SHA256SUMS 已上传、直连 206/镜像 206、签名一致 33:B2:1E…0D:17:60）；524 用例全过；本地=远端（含本次文档提交），六项全过（WARN 为凭证保留） |
| B | 23:36 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `925ddb5` 已推 `main`，发布 `v2.16.0-beta` 预发布版（Release id 480549483，APK 18,424,603B + SHA256SUMS 已上传、直连 206/镜像 206、签名一致 33:B2:1E…0D:17:60）；530 用例全过；本地=远端（含文档提交 `c388e6f`），六项全过（WARN 为凭证保留） |
| B | 23:43 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `1306259` 已推 `main`，发布 `v2.16.1-beta` 预发布版（Release id 480555852，APK 18,425,243B + SHA256SUMS 已上传、直连 206/镜像 206、签名一致 33:B2:1E…0D:17:60）；530 用例全过；本地=远端（含文档提交），六项全过（WARN 为凭证保留） |
| A | 07:10 | 工作前 | ✅ 退出码0 WARN=0 | 多套 UI 按设备自动切换开工，起点 `a29b875` 与远端一致、工作区干净；读到 B 端 30 笔提交，方案=多套同名 layout + UiVariant 档位框架 |
| A | 07:25 | 工作后 | ✅ 退出码0 WARN=0 | 多套 UI 完成：UiVariant 五档 + 主界面/设置页圆屏&大屏多套 layout + w240dp 尺寸档 + 列数自适应 + 缩放圆屏识别修复；升 `2.19.0-beta`/71，568 用例全过、签名一致，已发 Release 480908396；提交 `6a3460c` 已推 `main`，sync-check 六项全过（发布后版本一致 WARN 消除） |
| B | 07:36 | 工作前 | ✅ 退出码0 WARN=1（预期） | 接到 A 端 `v2.19.0-beta`：本地落后 2 提交，`pull --ff-only` 快进到 `ead80f1`，无冲突；核验 Release 480908396 资产与 SHA-256 一致、APK 可覆盖升级（versionCode 71 / 同证书）；WARN 为凭证保留 |
| B | 07:52 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `0dcd77d` 已推 `main`，发布 `v2.19.1-beta` 预发布版（Release id 480924551，APK 18,459,605B + SHA256SUMS 已上传、直连 206/镜像 206、签名一致 33:B2:1E…0D:17:60）；568 用例全过；锁定/解锁图标统一 |
| B | 08:05 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `bd045d2` 已推 `main`，发布 `v2.19.2-beta` 预发布版（Release 480933040，APK 18,459,937B + SHA256SUMS 已上传、直连/镜像 206、签名一致）；568 用例全过；解锁钮贴回锁定钮位置 + 解锁图标去粘连 |
| B | 08:18 | 工作后 | ✅ 退出码0 WARN=1（预期） | 提交 `60d09ef` 已推 `main`，发布 `v2.19.3-beta` 预发布版（Release 480941320，APK 18,461,953B + SHA256SUMS 已上传、直连/镜像完整下载 200 且大小一致、签名一致）；568 用例全过；刷剧换一批 + 右栏顺序 + 解锁图标断口 |

## 六、已确认的关键决策

- 在线更新：应用内检查 + 应用内下载 + 启动静默检查；下载走镜像优先、GitHub 直连兜底。
- 适配：单 APK 基础适配 WearOS / 方屏 / 普通手机 / 圆屏表。
- 统计/接口：以现有实现为准，改动前先看 `data/` 与 `ui/` 对应类。

## 七、推送凭证配置（换环境后必做）

**当前 B 端沙箱已按用户要求保留 PAT**：token 存入本机 `~/.git-credentials`（权限 600），`credential.helper` 链叠加 `store --file`，`git push mine main` 可免密。⚠️ 沙箱若被重建或 PAT 过期（fine-grained 最长 90 天），需重新配置。

换环境 / 凭证丢失时，`git push` 会报 `could not read Username`，接手方需先配置带 `Contents: Read and write` 权限的 PAT：

```bash
git remote set-url mine https://<TOKEN>@github.com/sanshuiiii1234/djw-hgzdxg-watch.git
# 或配置credential helper后正常 push
```

> PAT 不要写进本文件、源码或任何提交里（`scripts/sync-check.sh` 第 6 项会检查仓库/.gitconfig 无明文）。
| B | 21:32 | 工作后 | ✅ 已同步 | 提交「液态玻璃样张 2.20.0-beta」已推 `main` 并发布 Release 481673161（APK 25,846,702B + SHA256SUMS 已上传）；同步补记 `AppReleases.kt` 2.20.0-beta、PROJECT.md 版本数据；`sync-check` 版本一致性已修复（工作区 proxy 旧改动按用户要求原样保留未提交） |
| A | 21:42 | 工作前 | ✅ 退出码0 WARN=0 | 个性化外观开工，起点 `303c824` 与远端一致、工作区干净；读到 B 端 22 笔提交到 2.20.0-beta；方案=全页面基类注入 + 玻璃质感描边字 |
| A | 21:55 | 工作后 | ✅ 退出码0 WARN=0 | 个性化外观完成：新增 `PersonalBackground`/`PersonalBackgroundLayer`/`GlassForeground`/`PersonalGlassMode`/`PersonalizationActivity` + 设置三处入口 + 3 个 DataStore 键；升 `2.21.0-beta`/82，584 单测 0 失败（新增 8 项）、签名一致 33:B2:1E…0D:17:60、SHA `1f8fcead…f477d8f04ab`、18,486,793B；交付 `/workspace/短剧屋-v2.21.0-beta-个性化玻璃.apk`；提交 `30b0c59` 已推 `main`，发布 Release 481728025（资产齐全、`releases/latest` 仍 v2.12.0）。⚠️ 先前 PAT 401 为临时抖动，remote token Bearer 认证已恢复可用 |
| A | 22:00 | 工作前 | ✅ 已同步 | 起点 `6b25460`（= `mine/main`）、工作区干净；用户反馈 v2.21.0-beta 照片背景未生效，诊断=照片铺 window 被根布局/`content` 容器/`mineContent` 三层不透明底遮挡；另记录「下载卡在 1/4」反馈（本轮不改，已给应急直链） |
| A | 22:08 | 工作后 | ✅ 已同步 | 修复照片背景不显示：改铺 `android.R.id.content` + 根布局临时置透明 + 三套 `activity_main` 去 `mineContent` 底色；升 `2.21.1-beta`/83，584 单测 0 失败、签名一致 33:B2:1E…0D:17:60、SHA `4816b85d…d775b`、18,487,097 B；交付 `/workspace/短剧屋-v2.21.1-beta-修复照片背景.apk`；提交 `3a235f2` 已推 `main`，发布 Release 481741964（资产齐全、`releases/latest` 仍 v2.12.0） |
| A | 22:11 | 工作前 | ✅ 已同步 | 下载逻辑提速开工，起点 `78c5420` = `mine/main`、工作区干净 |
| A | 22:20 | 工作后 | ✅ 已同步 | 下载多线路并发竞速完成：升 `2.21.2-beta`/84、586 单测全过、签名一致、发布预发布版；提交已推 `main` |
| B | 22:55 | 工作后 | ✅ 待复检 | 三档视觉风格（0原生/1透明玻璃/2高斯模糊占位）完成并升 2.22.0-beta；透明玻璃改低透明度可透出自定义照片，首页搜索框/底栏/头图跟随切换；提交 `10139bd` 已推 `main`，发布 Release 481811058（APK 25,898,819B + SHA256SUMS 已上传、镜像可见、签名指纹 33:B2:1E…0D:17:60 一致）；风格高斯模糊暂未实现，等用户确认玻璃风格后再做 |
| B | 23:30 | 工作后 | ✅ 待复检 | 按实测反馈修三项并升 2.22.1-beta：播放页留白改通透玻璃（新增 glassLetterbox 层 + shutter 透明）、设置页分组卡片接入玻璃（style 打 tag_glass_block 标记 + applyGlassToBlocks 遍历，基类统一覆盖）、首页上下安全留白收紧（topScale 0.65 / bottomScale 0.85，侧向内收同步重算）；提交 `91e713c` 已推 `main`，发布 Release 481862431（APK 21,615,460B + SHA256SUMS 已上传、镜像可见、签名指纹 33:B2:1E…0D:17:60 一致） |
| B | 00:20 | 工作后 | ✅ 待复检 | 按用户录屏逐帧定位两项问题并升 2.22.2-beta：① **转场闪黑**——新页面头 8~12 帧无照片背景/玻璃（卡片深色不透明），根因是每页 onCreate 异步读 DataStore + 解码 1600px 照片；新增 `PersonalLookCache` 进程级预热，`WatchDisplayActivity`/`MainActivity`/`PlayerActivity` 改同步读缓存，首帧即带背景与玻璃；② **掉帧**——新增 `GlassTicker` 全局单帧节拍（共享相位、约 20fps、同屏最多 4 张流动），静态层 Bitmap 缓存、照片背景整块预渲染，转场/列表滑动/退后台自动暂停；③ **首页上下留白**——`applyBarInsets` 的自动下限与假想圆角半径同吃 `topScale/bottomScale`（首页 0.5/0.55），旧版只缩 preferred.top 被下限顶回等于没改；590 单测 0 失败、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、SHA `150fcbc7…fc0c67`、18,496,605 B |
| B | 07:40 | 工作后 | ✅ 待复检 | 按用户四点反馈修完并升 2.22.3-beta：① **双圈**——刷剧切剧封面遮罩自带 `swipeCoverSpinner`，与 `loadingBox` 同在屏幕正中同时转；改为遮罩在场时 `loadingBox` 全程让位（`showLoading` 直接 GONE、延时任务不再顶起、遮罩淡出后若仍在缓冲再交还）；② **字体图标未变白**——`GlassForeground` 拆成「磨砂白化 `applyFrosted`」与「描边 `apply`」两个独立开关，白化只要切到玻璃风格即生效（不再要求必须选照片），TextView 文字 / compound 图标 / 矢量 ImageView 统一转白色半透明（alpha 按原色明度映射 0.60~0.95 保留层级，位图封面头像跳过，RecyclerView 挂 child-attach 补色），纯函数 `frostedColor` 已加 5 条单测；③ **p3 未覆盖全**——我的页「收藏/历史/离线」胶囊 `mineGridRow` 与库页分段条 `librarySegmentRow` 补挂玻璃；④ **评论区未覆盖**——播放页 6 个弹出面板（清晰度/倍速/更多/比例/选集/评论）补挂玻璃，`sheetScrim` 遮罩 0x99→0x66；595 单测 0 失败、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、SHA `c8089041…370609`、18,498,653 B |
| B | 08:15 | 工作后 | ✅ 待复检 | 按用户两点反馈修完并升 2.22.4-beta：① **封面全白/加载不出来**——2.22.3-beta 的 `applyFrostedImage` 给所有非 Bitmap 的 ImageView 挂白 tint，Coil 加载中封面是 shape 占位被染白、换图后 tint 仍在 View 上 → 纯白；改为只染矢量图标（`isVectorIcon` 递归判断 VectorDrawable / StateList / Inset / Layer / Wrapped），封面头像占位全跳过；② **玻璃未全覆盖**——`applyGlassToBlocks` 支持一组背景资源，基类覆盖扩到 bg_setting_block/bg_panel/bg_stat_tile/bg_qr_panel（账号统计块、更新页版本卡、二维码面板），`WatchAlertDialogs.show` 玻璃风格下 window 背景置透明 + decorView 挂玻璃；595 单测 0 失败、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、SHA `b009200b…889cbcd5`、18,499,057 B |
| B | 08:40 | 工作后 | ✅ 待复检 | 按用户录屏两点反馈修完并升 2.22.5-beta：① **黄色图标/文字变灰违和**——`frostedColor` 之前把所有颜色 RGB 抹成纯白，金黄强调色（accent #FFC93C）被染成灰白；改为按色度判定（max-min≥40）保留强调色原 RGB、只按强度调 alpha，中性色才映射白半透明；底栏选中态金色 compound 图标改为跟随文字原色（不再恒染白），新增 `accentColorKeepsItsHue` 等单测；② **弹窗仍未覆盖**——2.22.4 给 dialog decorView 挂玻璃但 MaterialComponents 内容容器自带实色背景盖住它，改为 show 后 post 递归 `clearOpaquePanelBackgrounds` 清掉内部容器实色（只动 ViewGroup），玻璃真正透出；597 单测 0 失败、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、SHA `4cba7ec6…a4c5cada`、18,499,677 B |
| B | 08:45 | 工作后 | ✅ 待复检 | 按用户反馈修完并升 2.22.6-beta：原生切玻璃后照片背景不立即启用——`importPhoto` 先 invalidate，`saveAndFinish` 从空 snapshot 读到 path=""/bitmap=null 写回缓存，返回页面 hasPhoto=false 不铺，须重启才恢复；改为个性化页持有真实 currentBitmap/currentPath，选图/切风格/保存直接 update（不兜 snapshot、不 invalidate），snapshot 的 bitmap 改用快照自身 style 判断避免吞图，原生期间也持有已解码照片切玻璃即时铺出；单测全过、`assembleRelease` 成功、签名 33:B2:1E…0D:17:60、SHA `8bc68c93…721b0dbf1`、18,500,113 B |
| B | 08:55 | 工作后 | ✅ 待复检 | 按用户两点反馈修完并升 2.22.7-beta：① **播放页控件未渲染**——顶栏返回/画质/弹幕/评论/更多、中区锁定/倍速、底栏选集/全屏/旋转、刷剧返回/更多逐个 applyGlassStyle（各自原背景还原），黄色按钮/渐变遮罩/侧边meter刻意不染；② **背景仍没铺**——加兜底自愈：Snapshot.wantsPhoto（玻璃+path非空）为真但 bitmap null 时，applyLookSnapshot 同步 ensureBitmap 补解码回填，首帧必铺；单测全过（新增3条Snapshot测试）、assembleRelease 成功、签名33:B2:1E…0D:17:60、SHA `e6c2eead…3f860f`、18,500,669 B |
| B | 09:40 | 工作后 | ✅ 待复检 | 按用户两点纠偏修完并升 2.22.8-beta：① **金黄方向反了**——用户明确「是把金黄图标改半透明灰、不是保留色相」（推翻 2.22.5），`frostedColor` 用感知亮度把金黄映射到中性半透明灰 [0x96,0xC4]/alpha≤0xE6，compound 图标跟随文字一起灰；② **图片/视频页面没玻璃覆盖**——设置页 setSingleChoiceItems 弹窗仍实心黑，根因 `clearOpaquePanelBackgrounds` 只清 ColorDrawable、漏 MaterialComponents 的 Gradient/Inset/Layer 面板背景，改 `opaquePanelAlpha` 递归拆包裹层；播放页选集格/清晰度/倍速/画面/更多选项块用 `applyGlassChips`+`backgroundTintList` 改半透明灰玻璃（选中偏亮、未选中通透，保留层级），选集格 EpisodeAdapter.bind 逐格染 + RV 挂载兜底；单测全过（新增 glassChipColor 半透明灰测试 + 改 accent 单测）、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `73a8f86e…70d`、18,502,377 B |
| B | 10:10 | 工作后 | ✅ 待复检 | 用户反馈 2.22.8「基本没变化、还是黑的、黄色没变白」，逐帧看录屏后定位三处真根因并升 2.22.9-beta：① **查调用链**——`applyFrosted` 此前只在 WatchDisplayActivity/PersonalizationActivity 调，但所有页面继承 WatchDisplayActivity 其实都会走，问题不在调用而在 `frostedColor` 把金黄做成灰（用户要白色半透明）：删掉色相/灰阶分支，所有前景统一白化；② **主因：实心块 tint 无效**——播放大圆/立即播放/搜索按钮/选集格/清晰度档是不透明实心 selector 或 backgroundTint=accent，半透明 tint 叠在实心 #FFC93C 上透不出背景，新增 `GlassAccentDrawable`+`applyGlassAccentBlock` 整体替换成通透玻璃（选中态更亮+白描边、透出照片/视频、白字对比清晰），`applyGlassChips` 按 constantState/`isAccentTint` 命中 + RV 兜底，EpisodeAdapter 逐格挂；③ **覆盖**——基类 applyGlassBlocks 对全部 15 页统一挂 GLASS_ACCENT_RESOURCES，弹窗 decor.post 补 applyFrosted+accent块替换，ensureListContrast 列表文字也用 frostedColor；原生风格 tag 记忆精确还原。单测全过（改 accent/glassAccent/isAccentTint 测试）、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `80e1b058…a2078`、18,503,273 B |
| B | 10:55 | 工作后 | ✅ 待复检 | 用户连续三轮「根本没有变化」，这轮不再改算法而是**验证机制是否执行**——先确认新代码确实在 APK（`tag_original_tint` 只在 2.22.9 包中），再逐帧比对录屏找到**机制性失效**：设置页卡片玻璃生效（靠 style 的 `tag_glass_block` 字符串标记），但金黄块/选项块/面板全没变（靠 `constantState` 引用比对）。**`Drawable.ConstantState` 没有重写 equals/hashCode（纯引用相等）**，XML inflate 的 background 与 `ContextCompat.getDrawable()` 引用不同 → `byBackground` 与整个 `applyGlassChips` **自 2.22.4 起从未命中过**，前几轮都在改一条从未执行的分支。修法：① 新增 `solidFillColors()` 递归拆 Color/Gradient(solid)/Inset/Layer/StateList 取**实心填充色值**，匹配改确定性色值比对（纯渐变视频遮罩返回空天然排除），`isGlassDrawable` 防把玻璃当原背景，强调块改用独立 tag `tag_original_accent_bg`（原先与面板共用会被误存）；② **弹窗实心真凶**：`Theme.MaterialComponents.Dialog.Alert` 的面板是 `MaterialShapeDrawable`，落在 `opaquePanelAlpha` 的 `else -> 0` 保守分支从未被清，改为白名单保留（只留 selector/ripple 与玻璃自身）；③ `applyForegroundWhenReady` 改同步先跑+布局后+post+240ms 兜底四次施加，金黄标题图标才真正白化。单测全过（含 solidFillColors 边界）、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `24da8216…9f448`、18,504,117 B；已验证 `tag_original_accent_bg` 仅存在于本版 APK |
| B | 11:25 | 工作后 | ✅ 待复检 | 用户澄清诉求后修完并升 2.22.11-beta：① **主设置页控件回到一整块玻璃上**——用户明确「控件在一整块玻璃上，而不是很多个玻璃控件凑在一块」，基类新增可覆写开关 `glassAccentBlocks` / `frostedForeground`（默认 true，其余 14 页不受影响），`SettingsActivity` 覆写 false：控件保持原生（纯白文字、金黄开关、深灰返回按钮），只有 5 张分组卡片是一整块玻璃；② **设置项点开后弹窗透不出背景**——根因是 `AlertDialog` 默认带 `FLAG_DIM_BEHIND`，把弹窗背后照片整体压暗约 60%，玻璃本身已是半透明遮罩、再叠 dim 后透出来就是一片暗色（看起来「玻璃没生效、还是黑的」），玻璃风格下改为 `clearFlags(FLAG_DIM_BEHIND)` + `setDimAmount(0f)`；③ 弹窗玻璃挂载与清实色面板从「只靠 decor.post」改为同步先跑 + 布局后 + 240ms 延迟兜底三次施加，避免首帧仍是实心黑面板。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `419effa9…fcabb9`、18,504,909 B |
| B | 12:05 | 工作后 | ✅ 待复检 | 按用户两点反馈修完并升 2.22.12-beta：① **设置页玻璃太碎**——用户「分的玻璃太多了，取消单独的小块玻璃，只保留囊括所有控件的大块平滑玻璃」。主设置页过去按背景色值推断（`applyGlassToBlocks` 的 `byBackground`）会把分组里每一行也挂上一块小玻璃，改为只认 `tag_glass_block` 标记的 5 张分组卡片，其余 View 一律 `restoreNativeBackground()` 把已挂的玻璃/强调玻璃还原回原生（只靠「以后不再挂」不够，已挂的必须显式还原）；基类新增可覆写开关 `glassMarkedBlocksOnly`（默认 false，其余 14 页不受影响），`SettingsActivity` 覆写 true；② **弹窗内控件仍发黑**——用户「控件点开后的弹窗里面控件还是黑的，大多数都是这个情况」。根因：`clearOpaquePanelBackgrounds` 开头 `if (view !is ViewGroup) return` 只清容器，而弹窗主题 `Theme.HongguoWatch.AlertDialog` 的 `android:background=@color/bg_elevated` 会给**每一个没有显式背景的叶子 View**（标题 TextView、列表行 TextView 等）也灌一份实心黑底——这正是 2.22.10/2.22.11 连续两版「弹窗还是黑的」的真凶，现改为整棵视图树（含叶子）一起清，白名单仍只保留 selector/ripple 与自己的玻璃；③ 弹窗 `ListView` 挂 `OnHierarchyChangeListener`，滚动/重弹时新 inflate 的行同步清理。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `56898b24…cadfc4`、18,505,521 B |
| B | 13:15 | 工作后 | ✅ 待复检 | 按用户 6 条反馈修完并升 2.22.13-beta：① 弹幕设置 `glassMarkedBlocksOnly=true` 只留分组大玻璃；② `LiquidGlassDrawable` 新增 `alphaBoost`，弹窗传 100（底色约 70% 不透明）提高对比度，`DetailActivity` 图片弹窗同步；③ p3 界面预览黑块根因是 `refreshPreview` 无条件 `?: GradientDrawable().apply { area.background = this }` 覆盖玻璃，玻璃风格下不再替换；④ 基类新增 `glassAccentExcludeIds`（`applyGlassChips`/`walkChip` 支持整棵子树跳过），`MainActivity` 排除 4 个底栏 Tab，选中态改亮度+加粗并在白化后 post/240ms 重放；⑤ `frostedColor` 金黄走中性灰 `0x00B8B8B8`、图标改按自身主色（`dominantColor` 4x4 渲染取色）判定、新增 `applyAccentControls` 灰化 SeekBar/SwitchCompat/CompoundButton 的 tint（保留开关两态，原 tint 记 `originalControls` 还原）；⑥ `AccountSyncActivity` 排除 `syncLocalButton` 后用 `onGlassApplied` 挂真液态玻璃。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `1ba84eb5…60a711`、18,508,497 B |
| B | 14:05 | 工作后 | ✅ 待复检 | 按用户「取消所有的相连小玻璃块，换成大的一整块」修完并升 2.22.14-beta（用户选定：仅组内相邻小块合并、播放页不动）：① `applyGlassToBlocks`/`applyGlassChips`/`walkChip` 新增 `mergeInside`，命中前先 `hasGlassAncestor()` 沿 parent 链查——祖先已是整块玻璃就不再挂、已挂的 `restoreNativeBackground()`；`tag_glass_block` 标记的分组卡片例外；② `GlassAccentDrawable` 新增 `embedded` 内嵌态（常态完全不画，只在按压/选中显形，保留点击反馈）；③ 新增兜底 `mergeGlassIntoAncestors()` 收掉子类自己 `applyGlassStyle` 挂的玻璃；④ 修还原隐患：`applyGlassStyle` 的 `tag_original_background` 记的是传入的实心卡片资源，合并时按它还原行会变实心黑块，新增 `tag_true_original_background` + `OriginalViewBackground` 记真正原本的背景（selector/ripple/null），`restoreNativeBackground()` 优先用它；⑤ 基类新增可覆写 `mergeGlassBlocks`（默认 true），`PlayerActivity` 覆写 false。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `34ef4f0b…2828f4`、18,509,813 B |
| B | 14:45 | 工作后 | ✅ 待复检 | 按用户 4 条反馈修完并升 2.22.15-beta（AskUserQuestion 确认：底栏也去金黄但要恢复明显选中块、设置页全部改灰）：① 底栏新增 `bg_top_tab_active_glass`（灰白半透明+白描边），`highlightBottomTabs`/`replayBottomTabSelection` 选中挂块+白字未选透明+灰字；② 筛选 `HistoryFilterSheet` 独立 Dialog 从不走统一入口，show 时 window 透明+关 FLAG_DIM_BEHIND、面板 `applyGlassStyle(alphaBoost=100)`，新增通用 `View.clearOpaqueBackgrounds()`、`applyFilterGlass`（同步+post+240ms），`fillChips` 重建 chip 同步 `applyGlassAccentBlock`+去金黄字（选中亮白/未选灰白）；③ `PersonalizationActivity` 覆写 `onGlassApplied()` 给三档 chip+选照片/恢复/完成按钮挂玻璃块，`renderStyleChips` 玻璃风格字色亮白/灰白；④ 移除 `SettingsActivity.frostedForeground=false` 覆写，`applyFrosted`+`applyAccentControls` 生效金黄全灰，保留 `glassAccentBlocks=false`/`glassMarkedBlocksOnly=true`。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `bf4610d2…a069`、18,510,961 B |
| B | 15:05 | 工作后 | ✅ 待复检 | 按用户「太慢了」+ 检查更新下载截图（24 KB/s）修完并升 2.22.16-beta：定位根因是 2.21.2 竞速选中线路后仍单连接下单；实测 ghfast.top/gh-proxy.com 支持 Range(206)、ghproxy.net 20s 超时；新增 `DownloadSegments`（4 段规划+Content-Range 校验，含单测）、`UpdateApkInstaller.downloadSegmented`（4 段分摊双镜像并行、汇总进度速度、拼接+SHA-256 校验、失败回退）并移除失效镜像；单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `05dac703…b3ddf`、18,514,197 B |
| B | 15:20 | 工作后 | ✅ 待复检 | 按用户「下面四个控件图标没了」+「小块玻璃还在，直接删除所有这种相连的小玻璃块，只保留大块的」修完并升 2.22.17-beta：① 图标消失根因 `GlassForeground.dominantColor()` 用引用保存 `drawable.bounds`，`setBounds(0,0,4,4)` 把保存值一起改掉，恢复后图标永远只剩 4×4 像素——改为 `Rect(drawable.bounds)` 拷贝；② 更新日志每行小玻璃根因 `solidFillColors()` 把 `RippleDrawable` 的白色 mask 当实心填充匹配到 `bg_qr_panel` `#FFFFFFFF`——`RippleDrawable` 直接返回空列表；③ 新增 `tag_auto_glass_block`/`tag_glass_stripped`，`applyGlassToBlocks` 标记自动块，基类 `applyGlassBlocks` 末尾调 `stripSmallAutoGlassBlocks(exemptIds, 84f)`（同步+post），小高度自动块 `stripGlassBlockToTransparent()` 置透明，切回原生按 `tag_true_original_background` 还原；`DisplaySettingsActivity` 豁免 `previewArea`，`MainActivity` 同步删 `mineGridRow`。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `02fba2e6…93f5`、18,515,529 B |
| B | 15:35 | 工作后 | ✅ 待复检 | 按用户「回退版本，去掉设置 更新日志里的小玻璃块」+「原生 UI 老 bug：查看任意版本更新内容再退出才出现分格线」修完并升 2.22.18-beta：① 回退 2.22.17 全局删小块玻璃（`stripSmallAutoGlassBlocks`/`stripGlassBlockToTransparent`/相关 tag 全部移除，我的页与设置页玻璃恢复），保留底栏图标 bounds 拷贝修复；② 定位更新日志分格线根因：`item_release_history` 背景 `selectableItemBackground` 是 `RippleDrawable`（LayerDrawable 子类），白色 mask 被 `solidFillColors()` 当实心填充匹配到 `bg_qr_panel` 白色；首次进入列表行未挂载所以不分格，从详情返回后 `applyGlassBlocks` 遍历到已挂载行才每行挂玻璃/原生替换成 `bg_setting_block`→分格；③ 修复：`solidFillColors()` 跳过 `RippleDrawable`，`applyGlassStyle` 原生还原优先 `tag_true_original_background`。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `552dff54…97b1`、18,515,037 B |
| B | 15:56 | 工作后 | ✅ 待复检 | 按用户「反馈特效换成白色」「去掉高斯模糊选项」「个性化显示与个性化合并」修完并升 2.22.19-beta：① 主题 colorControlHighlight/android:colorEdgeEffect 改半透明白 #3DFFFFFF（主主题+弹窗），LiquidGlassDrawable 流光带/光斑由暖黄改纯白；② 删除个性化页 styleBlurChip 及 toast/文案，只留原生/透明玻璃；③ 设置页 personalizeButton（个性化显示：库页瀑布流/列表）三套布局全删，合并进 PersonalizationActivity 新增 layoutWaterfallChip/layoutListChip 双档并纳入 onGlassApplied 玻璃块，点选写 setLibraryLayoutList。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `ea4f8c6b…c1ed`、18,515,021 B |
| B | 16:08 | 工作后 | ✅ 待复检 | 按用户「有四个金色图标还没优化，搜索一个，历史 收藏 离线各一个」修完并升 2.22.20-beta：① 首页搜索按钮 searchButton 在 applyLiquidGlassSample 显式 applyGlassAccentBlock(10f)；② brandIcon 位图品牌三角放行白化（映射灰色半透明）；③ dominantColor 改 8×8 alpha 加权平均，修复镂空金色图标取色。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `bab60864…ff85`、18,515,529 B |
| B | 16:25 | 工作后 | ✅ 待复检 | 按用户「选择收藏 历史 离线时覆盖在控件上的金色图标优化掉要透明的」「反馈特效原生黄色玻璃白色」「透明玻璃切原生完成键消失」修完并升 2.22.21-beta：① highlightLibrarySegment 玻璃下用 bg_top_tab_active_glass，mergeGlassIntoAncestors/applyGlassToBlocks 跳过 embedded GlassAccentDrawable；② 主题 white 覆盖撤回，GlassForeground.applyRippleFeedback 按 white 切换 RippleDrawable 颜色（玻璃白/原生主题色），覆盖调用点、RecyclerView 新行、弹窗；③ chooseStyle 调 applyPersonalLook 重跑挂载与还原，完成按钮恢复。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `b4ba3b28…80e3`、18,515,761 B |
| B | 16:36 | 工作后 | ✅ 待复检 | 按用户「完成按键消失」「玻璃 ui 反馈要是白色」修完并升 2.22.22-beta：① applyGlassChips 增加 bg is GlassAccentDrawable 分支，切回原生时调用 applyGlassAccentBlock 还原玻璃强调块（完成按钮/chips/按钮恢复）；② applyRippleFeedback 改为玻璃态替换自建白色 RippleDrawable（#40FFFFFF），原 Drawable 记 tag，原生态放回金黄；③ SettingsActivity onGlassApplied 给返回键挂玻璃强调块，按压反馈去金黄。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `69047a19…479f`、18,516,589 B |
| B | 17:18 | 工作后 | ✅ 待复检 | 按用户「搜索键怎么变回去了」修完并升 2.22.23-beta：定位根因是 2.22.22 的 applyRippleSlot saved!=null 分支在 applyForegroundWhenReady 四次施加中把搜索键 GlassAccentDrawable 覆盖回原生金黄水波纹；新增纯函数 shouldYieldRippleToGlass（强调块/非水波纹槽位放手+清旧标记，普通控件照常白化/还原）+ 4 条单测。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `39c5e9fa…efb8f9`、18,516,761 B；交付 `/workspace/短剧屋-2.22.23-beta-修复搜索键变回金黄.apk` |
| B | 18:35 | 工作后 | ✅ 待复检 | 按用户「玻璃 ui 下拉到边缘反馈应白色」+ 录屏修完并升 2.22.24-beta：根因是 2.22.21 撤回主题白色 colorEdgeEffect 后只补了点击水波纹按风格切换、漏掉滚动边缘发光。新增 GlassForeground.applyEdgeGlowFeedback：普通 View（ScrollView 等）API 31+ 反射调 setEdgeEffectColor、低版本反射给已创建 glow setColor；RecyclerView 用自定义 EdgeEffectFactory + 反射补已存在 glow；纯函数 edgeGlowColor 玻璃 #40FFFFFF/原生 accent 金，接入 PersonalBackgroundLayer 与弹窗，新增单测。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `e3b64f80…4d1f2e`、18,517,329 B；交付 `/workspace/短剧屋-2.22.24-beta-玻璃滚动边缘反馈改白.apk` |
| B | 20:15 | 工作后 | ✅ 待复检 | 按用户「下拉刷新以及各个位置刷新的圆圈也要随 UI 变化」修完并升 2.22.25-beta：此前 SwipeRefreshLayout（setColorSchemeResources(accent)）与所有 indeterminate 圆形 ProgressBar 写死金黄。新增 GlassForeground.applyProgressFeedback——SwipeRefreshLayout 用纯函数 refreshSpinnerColor（玻璃不透明白 + 深玻璃底、原生 accent 金 + #141414 底）；indeterminate 圆形 ProgressBar 用 setIndeterminateTintList 上白、原 tint 记 originalSpinners 精确还原；水平进度条刻意不动。接入 applyForegroundWhenReady/新挂载子项 hook/弹窗，新增单测。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `0250e1b5…f9399a`、18,518,037 B；交付 `/workspace/短剧屋-2.22.25-beta-刷新圆圈随UI变色.apk` |
| B | 20:55 | 工作后 | ✅ 待复检 | 按用户「适配手机/手表(圆屏/方屏)/WearOS，先前做过自动检测现在做对应 UI」+ 提示参考红果终端，修完并升 2.22.26-beta。调研：红果终端 v0.7.3 做圆屏与方屏分别适配，但只有单一 layout 目录、无手机专属 UI；本项目自动检测（DeviceForm 四形态 + UiVariant 五档）已完备，缺口在刷剧页只有一套布局+两档尺寸且大量硬编码。范围按用户选定：只做刷剧页、手机放大、圆屏精简、方屏保持。① swipe_* 从 5 项扩到 25 项并改 @dimen 引用（手表基线取原值，行为零变化，校验无遗漏）；② 手机档 values-sw360dp 按 Material 48dp 放大（sw 优先级高于 h，覆盖 h480dp）；③ 圆屏走代码（限定符优先级 sw>w>h>round，values-round 同名项会被 w192dp 覆盖）：新增纯函数 SwipeRoundLayout（visibility/bottomSideInset/railInset/captionInset/maxInset），圆屏隐藏头像与热度、右栏与文案按离底高度复用 cornerSideInset 算圆弧内收（上限直径 22%），接入 applySwipeRoundChrome() 并修掉 renderSwipeChrome 无条件点亮热度覆盖圆屏隐藏的冲突。新增 7 条单测。单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60、SHA `62fc0d82…c822317`、18,522,085 B；交付 `/workspace/短剧屋-2.22.26-beta-刷剧页适配手机与圆屏.apk` |
| A | 21:55 | 工作前 | ✅ 已同步 | 用户要求「同步」：拉到 B 端 `8f97fb7`（v2.22.26-beta / 111），自上次同步 `f7957c9` 起共 29 笔提交（玻璃风格 2.22.0–2.22.15 多轮修正、2.22.16 下载分段并行、2.22.17/18 小块玻璃回退、2.22.19–25 反馈色/图标/刷新圆圈、2.22.26 刷剧页适配手机与圆屏）；`sync-check.sh` 全绿。顺手修 `PROJECT.md` 头部与 §1 版本仍写 2.21.2-beta/84 的过时字段及 §3「本地交付 APK」行缺失表格列名；提交已推 `mine/main` |
| A | 22:20 | 工作后 | ✅ 已同步 | 发布首个正式版 `v2.23.0`/112（Release 483340664，`prerelease=false`）：`releases/latest` 从 v2.12.0 移到新版；621 单测全过、签名一致、SHA `597d264c…def5`；实测老版 v2.12.0 静默/主动检查均发现新版、4 条下载线路可达、资产元数据一致，升级链打通；代码+文档已推 `mine/main`、`394ea55` |
| A | 08:30 | 工作前 | ✅ 已同步 | 用户要求应用内发通知；核查无推送 SDK/无公告模块，结论老版 v2.10.5 收不到、给 v2.24.0+ 加站内公告；起点 `394ea55`=`mine/main`、工作区干净 || A | 08:45 | 工作后 | ✅ 已同步 | 站内通知上线：AppNotice+NoticePresenter+已读存储+设置入口+notice.json+发布脚本，627 单测全过；升 `v2.24.0`/113 正式版、签名一致、SHA `b3f55c13…e7455`、18,527,177 B；改 JSON 即可下发通知不用发 APK（老版无模块收不到，须先升级）；代码+文档已推 `mine/main` || A | 08:50 | 工作后 | ✅ 已同步 | 用户要求推送 v2.23.0→v2.24.0 更新内容通知：改 `notice.json`（新 id `2026-12-16-v2.23-to-2.24-update`，门控留空、action=link 指向 Release 页），走 `scripts/publish_notice.sh` 校验+推送 `5ea5520`——**未发 APK、未发新 Release** 即完成下发，验证「改 JSON 即推通知」链路成立；直连+gh-proxy+ghfast 三路均读到新公告、sync-check 全绿 WARN=0 || A | 08:55 | 工作前 | ✅ 已同步 | 用户截图反馈通知弹窗在玻璃 UI 下仍是黑底+金黄按钮；根因裸 AlertDialog 绕过 WatchAlertDialogs 玻璃机制；起点 `eb45202`=`mine/main`、工作区干净 || A | 09:05 | 工作后 | ✅ 已同步 | 三类通知弹窗改走 WatchAlertDialogs 统一适配原生/玻璃，签名 Context→Activity；notice.json 换新 id 推 2.24.1 文案；627 单测全过、升 `v2.24.1`/114 正式版、签名一致、SHA `3ee73a43…bcaaea`、18,527,745 B；代码+文档已推 `mine/main` || A | 09:10 | 工作后 | ✅ 已同步 | 发布 v2.24.1 正式版（Release 484104205）：首传误用 v2.24.0 脚本传错资产（旧包 18,527,177 B），删旧 Release 484103938 重发正确资产（18,527,745 B）并验证 latest/资产名/大小正确；⚠️ 观察：下发 notice.json 后 gh-proxy 镜像 CDN 有数分钟延迟（直连与 ghfast 即时新），属 GitHub 边缘传播延迟、不影响最终一致性；627 单测全过、签名一致、SHA `3ee73a43…bcaaea`、代码+文档已推 `mine/main` |
| A | 09:30 | 工作前 | ✅ 已同步 | 用户反馈页面跳转无过渡动画，确认指 Activity 跳转+先发 beta；根因详情页/播放页 Manifest 漏配半透明主题；起点 `c694ff8`=`mine/main`、工作区干净 || A | 09:40 | 工作后 | ✅ 已同步 | 详情页/播放页补半透明主题修复转场，新增 PageAnimTest 5 条，632 单测全过；升 `v2.24.2-beta`/115、签名一致、SHA `a8084098…c19b1`、18,528,021 B；先发 beta（Release 484133886，prerelease=true，latest 仍 v2.24.1）；代码+文档已推 `mine/main` |
| A | 22:20 | 工作前 | ✅ 已同步 | 用户反馈「一集结束切下一集卡顿几秒，能否预加载，做 beta」；`git pull --rebase mine main` 起点 `585533c`、工作区干净、sync-check 起点全绿；确认卡顿根因在 `streamSelection` 联网取流，方案=缓存下一集取流阶梯、切集本地命中 |
| A | 22:34 | 工作后 | ✅ 已同步 | 实现下一集预加载：新增 `data/NextEpisodePrefetch`（阶梯缓存+TTL+串台防护），`PlayerActivity` 播过半后台预取下一集、`selectPlayableStream` 本地命中跳过联网、切集/换剧/退后台/onDestroy 作废，尊重仅 WiFi 与已缓存分集；新增 8 条 JVM 单测，640 单测全过、assembleRelease 成功、签名 33:B2:1E…0D:17:60 一致、SHA `2b258080…9712`、18,530,677 B；升 `v2.24.3-beta`/116、AppReleases/PROJECT/HANDOFF 三处版本同步；先发 beta（Release 484939888，prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.3-beta-下一集预加载.apk`；代码+文档已推 `mine/main`。交棒 B 端真机验证连播切集流畅度与弱网/跳集回落 |
| A | 23:40 | 工作前 | ✅ 已同步 | 用户反馈 v2.24.3 预加载「还是要加载，不能完美衔接特别是刷剧」；`git pull --rebase mine main` 起点 `d3c3dfb`、工作区干净；确认 v2.24.3 预加载被 `swipeMode` 挡掉、刷剧切剧要串行联网两次（详情 12s + 取流 12s），方案=刷剧播放中后台预取下一部详情+首集阶梯，切剧两次联网全免 |
| A | 23:47 | 工作后 | ✅ 已同步 | 实现刷剧切剧预加载：新增 `data/SwipeDetailCache`（详情缓存 TTL10min、不消费、LRU4），`NextEpisodePrefetch` 升级多条目 LRU（容量4），`PlayerActivity` 新增 `maybePrefetchSwipeNeighbors()` 后台预取下一部详情+首集阶梯、`prepareSwipeCurrent` 命中详情缓存、`selectPlayableStream` 命中阶梯缓存、`swipePrefetchGeneration` 防串台、切剧/换频道/退后台/onDestroy 作废；新增 SwipeDetailCacheTest 7 条 + NextEpisodePrefetchTest 3 条，650 单测全过、assembleRelease 成功、签名一致、SHA `9795ac94…04912`、18,533,165 B；升 `v2.24.4-beta`/117、AppReleases/PROJECT/HANDOFF 三处同步；发 beta（Release 485052100，prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.4-beta-刷剧预加载.apk`；代码+文档已推 `mine/main`。交棒 B 端真机验证刷剧连滑衔接与回落 |
| A | 23:58 | 工作前 | ✅ 已同步 | 用户问「正常结束切下一集做了预加载吗」，核实代码确认普通连播预加载（v2.24.3 起）仍在、与刷剧预加载互斥并存，未改动；随后用户要求「无论播放器还是刷剧都还要加载，尽量无加载」。`git pull --rebase mine main` 起点 `0f7be66`、工作区干净；深挖播放链路确认残留三层开销（视频头探测/引擎重建/首帧解码），给出三档方案让用户选，用户选「稳妥增强」（不动双引擎保功耗） |
| A | 00:19 | 工作后 | ✅ 已同步 | 实现切集趋近无加载两层：① 上一帧过渡遮罩（`switchEpisode` 切集前抓 `TextureView` 末帧铺 `swipeCoverLayer` 盖黑屏，IJK/Media3 首帧回调 `hideFrameCover()` 淡出，5s 超时+与刷剧遮罩互斥，不动双引擎）；② 视频头预热（新增 `data/RemoteVideoPrefetch` TTL3min/容量4/take 转移所有权，`warmRemoteHeadIfNeeded` 对加密流提前 prepare+warm512KB，`prepareRemoteVideo` 命中跳过 HTTP 探测，失败/仅WiFi/换频道/退后台/onDestroy 处理）。修掉单测发现的同 url 覆盖未关旧对象泄漏。新增 RemoteVideoPrefetchTest 9 条、659 单测全过、assembleRelease 成功、签名一致 33:B2:1E…0D:17:60、SHA `6d73748e…0726`、18,534,605 B；升 `v2.24.5-beta`/118、三处版本同步；发 beta（Release 485098390，prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.5-beta-切集无加载.apk`。代码+文档已推 `mine/main`（`dd37f2b`）。交棒 B 端真机验证连播切集是否只见画面定格一下就续上、加密流起播更快、遮罩干净淡出 |
| A | 01:08 | 工作前 | ✅ 已同步 | 用户截图反馈刷剧右栏图标太小不好按，要求放大、热度移入详情、换一批合并推荐、腾位后放大剩余控件。`git pull --rebase mine main` 起点 `dd37f2b`、工作区干净；确认详情页已有 `heatText`（热度可直接移入）、`refreshSwipeFeed()` 可复用为推荐刷新 |
| A | 01:14 | 工作后 | ✅ 已同步 | 刷剧 UI 调整：`activity_player.xml` 删 `swipeHeatBox`+`swipeRefreshButton`；三档 dimens 放大剩余 4 项（sw360dp item_min 48→56/icon 26→31/label 11→12.5sp/avatar 40→46，默认与矮屏档同比放大，rail_width 不变避免挤压文案）；推荐 tab 点击改为「已在推荐流→refreshSwipeFeed 换一批，否则 selectSwipeTab(RECOMMEND)」；清理 PlayerActivity 全部失效 binding 引用与监听器，保留 `SwipeRoundLayout.Visibility.heat`（单测引用）。659 单测全过、assembleRelease 成功、签名一致 33:B2:1E…0D:17:60、SHA `e7b2a880…d12eab`、18,533,276 B；升 `v2.24.6-beta`/119、AppReleases/PROJECT/HANDOFF 三处同步；发 beta（Release 485173840，prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.6-beta-刷剧UI放大.apk`。代码+文档已推 `mine/main`（`177e3eb`）。交棒 B 端真机验证右栏更好按/无重叠/不顶顶部、详情页热度正常、推荐刷新增量 |
| A | 01:20 | 工作前 | ✅ 已同步 | 用户装 v2.24.6 后截图反馈「右侧按键没有放大」。`git pull --rebase mine main` 起点 `177e3eb`、工作区干净；截图 489×602 判为方屏手表（非手机），核对所有资源档位：w192/w240/sw600/round 均未覆盖 swipe_rail，只走 default/h480/sw360 三档。根因=v2.24.6 重点改 sw360dp（手机），手表命中的 default 档仅 +4dp 看不出 |
| A | 01:24 | 工作后 | ✅ 已同步 | 三档 dimens 全部大幅放大：default 图标 19→29dp/热区 36→48dp/label 10→12sp/avatar 37→44dp；h480 图标 23→32dp/热区 48→54dp/label 10.5→13sp；sw360 图标 31→36dp/热区 56→60dp/label 12.5→14sp/avatar 46→52dp。删热度/换一批两项后纵向总高度基本持平不顶栏。659 单测全过、assembleRelease 成功、签名一致 33:B2:1E…0D:17:60、SHA `fba326d5…b899a`、18,533,560 B；升 `v2.24.7-beta`/120、AppReleases/PROJECT/HANDOFF 三处同步；发 beta（Release 485187394，prerelease=true，latest 仍 v2.24.1），交付 `/workspace/短剧屋-v2.24.7-beta-右栏图标放大.apk`。代码+文档待推 `mine/main`。交棒 B 端真机验证方屏手表右栏图标明显变大/更好按/无重叠不顶栏 |
