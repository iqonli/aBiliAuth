#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

# Run from a temporary copy because the update archive replaces this script in the repository.
if [ "${A_BILIAUTH_SCRIPT_COPY:-0}" = "1" ]; then
  trap 'rm -f "$0"' EXIT
else
  SELF_COPY="$(mktemp)"
  cp "$0" "$SELF_COPY"
  A_BILIAUTH_SCRIPT_COPY=1 exec bash "$SELF_COPY" "$@"
fi

ZIP_PATH="${1:-$HOME/storage/downloads/aBiliAuth-update.zip}"
REPO_PATH="${2:-$HOME/aBiliAuth}"
REPO_URL="https://github.com/iqonli/aBiliAuth.git"

command -v gh >/dev/null || { echo "请先安装 GitHub CLI：pkg install gh"; exit 1; }
command -v git >/dev/null || { echo "请先安装 Git：pkg install git"; exit 1; }
command -v unzip >/dev/null || { echo "请先安装 unzip：pkg install unzip"; exit 1; }
test -f "$ZIP_PATH" || { echo "找不到更新包：$ZIP_PATH"; exit 1; }

if [ ! -d "$REPO_PATH/.git" ]; then
  mkdir -p "$(dirname "$REPO_PATH")"
  gh repo clone iqonli/aBiliAuth "$REPO_PATH"
fi

cd "$REPO_PATH"
ORIGIN="$(git remote get-url origin)"
case "$ORIGIN" in
  *github.com*iqonli/aBiliAuth*) ;;
  *) echo "当前目录不是 iqonli/aBiliAuth 仓库：$ORIGIN"; exit 1 ;;
esac

unzip -o "$ZIP_PATH" -d .
chmod +x gradlew

echo "将要提交的文件："
git status --short
git add -A

if git diff --cached --quiet; then
  echo "没有检测到需要提交的修改。"
  exit 0
fi

git commit -m "Refine account and browser UI"
git push origin HEAD

BRANCH="$(git branch --show-current)"
if [ "$BRANCH" = "main" ] || [ "$BRANCH" = "master" ]; then
  SHA="$(git rev-parse HEAD)"
  RUN_ID=""
  for _ in $(seq 1 12); do
    RUN_ID="$(gh run list --workflow build.yml --branch "$BRANCH" --commit "$SHA" --event push --limit 1 --json databaseId -q '.[0].databaseId' 2>/dev/null || true)"
    [ -n "$RUN_ID" ] && break
    sleep 5
  done
  if [ -n "$RUN_ID" ]; then
    gh run watch "$RUN_ID" --exit-status
    mkdir -p "$REPO_PATH/apk"
    gh run download "$RUN_ID" -n aBiliAuth-iqonli-1 -D "$REPO_PATH/apk"
    echo "APK 已下载到：$REPO_PATH/apk/"
  else
    echo "已推送。尚未查到对应 Actions 运行，可稍后执行：gh run list --limit 5"
  fi
else
  echo "已推送到 $BRANCH。该分支不会触发 main/master 的 push 构建；请创建 PR 或手动运行 Build APK。"
fi
