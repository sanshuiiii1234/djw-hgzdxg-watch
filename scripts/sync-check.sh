#!/usr/bin/env bash
# 短剧屋协作 · 同步数据一致性校验
# 用法：bash scripts/sync-check.sh
# 退出码：0 = 全部通过；1 = 有硬性失败项（必须处理后再交接/推送）
#
# 两个 WorkBuddy 每次工作前后都应跑一次，确保：
#   1) 工作区干净、无未提交改动
#   2) 本地与远端 mine/main 完全一致（无 ahead/behind）
#   3) 版本号三处一致（build.gradle.kts / AppReleases.kt / 远端 Release tag）
#   4) 关键共享文档在远端可访问（PROJECT.md / HANDOFF.md）
#   5) 最新提交署名正确（sanshuiiii1234）
#   6) token 不进仓库/提交历史；本机凭证文件（~/.git-credentials,600）允许但记 WARN
#
# 注意：只读校验，不修改仓库；fetch 公开仓库无需凭证。

set -u
cd "$(dirname "$0")/.." || exit 1

REMOTE="mine"
BRANCH="main"
REPO="sanshuiiii1234/djw-hgzdxg-watch"
EXPECT_EMAIL="sanshuiiii1234"
FAIL=0
WARN=0

ok()   { printf '  [OK]   %s\n' "$1"; }
bad()  { printf '  [FAIL] %s\n' "$1"; FAIL=$((FAIL+1)); }
warn() { printf '  [WARN] %s\n' "$1"; WARN=$((WARN+1)); }
sec()  { printf '\n== %s ==\n' "$1"; }

echo "短剧屋协作同步校验  $(date '+%Y-%m-%d %H:%M:%S')"
echo "仓库：$REPO  分支：$BRANCH"

# 0. 拉取远端引用（公开仓库 fetch 不需要 token）
sec "0. 拉取远端引用"
if GIT_TERMINAL_PROMPT=0 timeout 40 git fetch "$REMOTE" >/dev/null 2>&1; then
  ok "git fetch $REMOTE 成功"
else
  warn "git fetch $REMOTE 失败（可能无网络），后续对比基于本地缓存引用"
fi

# 1. 工作区
sec "1. 工作区状态"
DIRTY="$(git status --porcelain)"
if [ -z "$DIRTY" ]; then
  ok "工作区干净，无未提交改动"
else
  bad "工作区有未提交改动："
  printf '%s\n' "$DIRTY" | sed 's/^/         /'
fi

# 2. 本地 vs 远端
sec "2. 本地与远端一致性"
LOCAL_SHA="$(git rev-parse HEAD 2>/dev/null)"
REMOTE_SHA="$(git rev-parse "$REMOTE/$BRANCH" 2>/dev/null)"
echo "  本地 HEAD   : ${LOCAL_SHA:0:10}"
echo "  远端 $REMOTE/$BRANCH: ${REMOTE_SHA:0:10}"
AHEAD="$(git rev-list --count "$REMOTE/$BRANCH"..HEAD 2>/dev/null || echo '?')"
BEHIND="$(git rev-list --count HEAD.."$REMOTE/$BRANCH" 2>/dev/null || echo '?')"
if [ "$LOCAL_SHA" = "$REMOTE_SHA" ]; then
  ok "本地与远端完全一致"
else
  bad "本地与远端不一致：领先 $AHEAD / 落后 $BEHIND（先 pull --rebase 或 push）"
fi

# 3. 版本号三处一致性
sec "3. 版本号一致性"
GRADLE_VER="$(grep -E 'versionName[[:space:]]*=' app/build.gradle.kts 2>/dev/null | head -1 | sed -E 's/.*"([^"]+)".*/\1/')"
APPREL_VER="$(grep -m1 'versionName[[:space:]]*=' app/src/main/java/com/duanjuwu/watch/data/AppReleases.kt 2>/dev/null | sed -E 's/.*"([^"]+)".*/\1/')"
# 取「已发布版本中版本号最高的一个」，含预发布版：
# releases/latest 只认正式版，beta 版会被漏掉，从而误报 WARN。
TAG_VER="$(curl -s --max-time 12 "https://api.github.com/repos/$REPO/releases?per_page=30" 2>/dev/null | python3 -c "
import json,sys,re
d=json.load(sys.stdin)
best=None
for r in d:
    if r.get('draft'): continue
    t=(r.get('tag_name') or '').lstrip('vV')
    m=re.match(r'(\d+(?:\.\d+)+)',t)
    if not m: continue
    k=[int(x) for x in m.group(1).split('.')]
    k=k+[0]*(4-len(k)) if len(k)<4 else k[:4]
    if best is None or k>best[0]: best=(k,t)
print(best[1] if best else '')
" 2>/dev/null)"
echo "  build.gradle.kts : $GRADLE_VER"
echo "  AppReleases.kt   : $APPREL_VER"
echo "  远端 Release tag : ${TAG_VER:-<获取失败>}"
if [ -z "$GRADLE_VER" ] || [ -z "$APPREL_VER" ]; then
  bad "无法解析本地版本号"
elif [ "$GRADLE_VER" != "$APPREL_VER" ]; then
  bad "build.gradle.kts($GRADLE_VER) 与 AppReleases.kt($APPREL_VER) 版本不一致"
else
  ok "本地两处版本一致：$GRADLE_VER"
  if [ -z "$TAG_VER" ]; then
    warn "未能获取远端 Release tag（网络或限流），跳过三方比对"
  elif [ "$GRADLE_VER" = "$TAG_VER" ]; then
    ok "与远端 Release tag 一致：v$TAG_VER"
  else
    warn "本地 $GRADLE_VER 与远端 Release v$TAG_VER 不同（若已发新版请核对是否漏传 Release）"
  fi
fi

# 4. 关键共享文档远端可访问
sec "4. 关键共享文档"
for f in PROJECT.md HANDOFF.md; do
  CODE="$(curl -s --max-time 12 -o /dev/null -w '%{http_code}' "https://raw.githubusercontent.com/$REPO/$BRANCH/$f" 2>/dev/null)"
  if [ "$CODE" = "200" ]; then ok "$f 远端可访问 (HTTP 200)"; else bad "$f 远端不可访问 (HTTP ${CODE:-超时})"; fi
done

# 5. 提交署名
sec "5. 最新提交署名"
LAST_EMAIL="$(git log -1 --format='%ae' 2>/dev/null)"
LAST_AUTHOR="$(git log -1 --format='%an' 2>/dev/null)"
echo "  $LAST_AUTHOR <$LAST_EMAIL>"
case "$LAST_EMAIL" in
  *"$EXPECT_EMAIL"*) ok "署名包含 $EXPECT_EMAIL" ;;
  *) warn "署名不是 $EXPECT_EMAIL，贡献可能归因到其它账号" ;;
esac

# 6. 凭证安全
#   硬性要求：token 不得进仓库(.git/config)或提交历史。
#   本沙箱按用户要求把 PAT 持久化到 ~/.git-credentials（600，仅 root 可读）以便免密推送，
#   这属于本机凭证存储、不入仓库，记 WARN 提醒，不再判 FAIL。
sec "6. 凭证安全"
REPO_LEAK="$(grep -rl "github_pat_" .git/config 2>/dev/null || true)"
if [ -n "$REPO_LEAK" ]; then
  bad "在仓库 .git/config 中发现 token 明文（会随仓库泄露），请立即移除"
elif grep -q "github_pat_" "$HOME/.gitconfig" 2>/dev/null; then
  bad "在 ~/.gitconfig 中发现 token 明文，请改用 credential store"
elif [ -f "$HOME/.git-credentials" ] && grep -q "github_pat_" "$HOME/.git-credentials" 2>/dev/null; then
  PERM="$(stat -c '%a' "$HOME/.git-credentials" 2>/dev/null)"
  if [ "$PERM" = "600" ] || [ "$PERM" = "400" ]; then
    warn "本机 ~/.git-credentials 已存 token（权限 $PERM，不入仓库）——按用户要求保留以便免密推送"
  else
    bad "本机凭证文件权限为 $PERM（应为 600/400），请收紧：chmod 600 ~/.git-credentials"
  fi
else
  ok "无 token 明文落盘"
fi

# 汇总
sec "汇总"
if [ "$FAIL" -eq 0 ]; then
  echo "  ✅ 全部通过（WARN=$WARN）——可以安全交接 / 推送"
  exit 0
else
  echo "  ❌ 有 $FAIL 项失败（WARN=$WARN）——请先处理 FAIL 项再交接"
  exit 1
fi
