# 短剧屋手表 App · 协作交接记录

> 两个 WorkBuddy 在同一 `main` 分支轮流接手开发。每次接手**先读本文件**，结束前**更新本文件**。

## 一、项目基线（务必确认，别推错仓库）

| 项 | 值 |
|---|---|
| 协作仓库 | `sanshuiiii1234/djw-hgzdxg-watch`（Git 远端名 `mine`） |
| 分支 | `main`（唯一协作分支） |
| 应用包名 | `com.duanjuwu.watch` |
| 源码包 | `com.hongguo.watch` |
| 当前版本 | v2.11.3 / versionCode 45 |
| GitHub 账号 | `sanshuiiii1234` |

⚠️ **陷阱**：本仓库还有一个远端 `origin` = `jiabenguiyin/hongguo-watch`（v0.7.1，包名 `com.hongguo.watch`），那是**另一条不同的版本线，不是本项目的基线**。所有推送一律用 `mine`，**永远不要 `git push origin`**，也不要把两条线合并。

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

- **最后提交**：`227d81e` docs: 更新交接记录，登记提交署名统一为 sanshuiiii1234
- **提交署名**：已从 `jiabenguiyin` 改为 `sanshuiiii1234 <367825482+sanshuiiii1234@users.noreply.github.com>`。**两个 WorkBuddy 必须用同一署名**，否则贡献归因混乱。
  - ⚠️ 历史提交的署名仍是 `jiabenguiyin`（不改历史，避免改写已推送的提交）；从现在起新提交用新署名。
- **已配置**：`pull.rebase=true`、`rebase.autoStash=true`、`push.default=simple`、upstream 指向 `mine/main`
- **推送凭证**：⚠️ 当前沙箱 `gh` 未登录、credential helper 无凭证；推送前需重新配置 PAT（见下）
- **接手方 A（本端）**：✅ 已就位。远端 `mine` 指向协作仓库、署名已统一、rebase 已开启；凭证已通过 OAuth 配置，可正常 push。等待具体开发任务分派（见第五节）。

## 四、版本脉络（近期）

| 版本 | 内容 |
|---|---|
| v2.11.3 | 启用新设计的品牌图标（桌面/开屏/应用内） |
| v2.11.2 | 更新下载显示实时速度 |
| v2.11.1 | 检查更新页视觉小优化 |
| v2.11.0 | 检查更新改为独立页面、进度数字高对比 |
| v2.10.9 | 更新下载改为应用级后台任务 + 前台服务保活 |

## 五、待办 / 关注点

- [x] 配置推送凭证（PAT 需 `Contents: Read and write`；推 workflows 时还需 `Workflows: Read and write`）——A 端已通过 PAT 配置完成，读写正常
- [ ] 另一位 WorkBuddy 接手时，先在此登记「正在处理的事项」，避免两人改同一文件
- [ ] **待用户确认本次协作的具体开发任务**（A 端已就位，尚未收到明确的功能开发目标，暂不改动业务代码）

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

## 六、已确认的关键决策

- 在线更新：应用内检查 + 应用内下载 + 启动静默检查；下载走镜像优先、GitHub 直连兜底。
- 适配：单 APK 基础适配 WearOS / 方屏 / 普通手机 / 圆屏表。
- 统计/接口：以现有实现为准，改动前先看 `data/` 与 `ui/` 对应类。

## 七、推送凭证配置（换环境后必做）

当前环境没有可用的 GitHub 凭证，`git push` 会报 `could not read Username`。接手方需先配置带 `repo` 权限的 PAT，例如：

```bash
git remote set-url mine https://<TOKEN>@github.com/sanshuiiii1234/djw-hgzdxg-watch.git
# 或配置credential helper后正常 push
```

> PAT 不要写进本文件、源码或任何提交里。
