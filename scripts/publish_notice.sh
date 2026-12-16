#!/usr/bin/env bash
# 发布应用内公告：把 notice.json 改动推到 main，App 冷启动即可拉到，无需发新 APK。
# 用法：改好仓库根目录 notice.json → bash scripts/publish_notice.sh "公告内容变更说明"
set -euo pipefail
cd "$(dirname "$0")/.."

MSG="${1:-chore: 更新应用内公告 notice.json}"

python3 -c "import json,sys; d=json.load(open('notice.json')); assert isinstance(d.get('notices'),list) and d['notices'], 'notice.json 必须含非空 notices 数组'; [(_ for _ in ()).throw(AssertionError('公告缺 id')) for n in d['notices'] if not str(n.get('id','')).strip()]; print('notice.json OK,', len(d['notices']), '条公告')"

git add notice.json
git commit -m "$MSG"
git push mine main

echo "公告已发布：App 下次冷启动生效。"
