#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

# Keep a temporary copy because the update ZIP replaces this script in the repository.
if [ "${A_BILIAUTH_SCRIPT_COPY:-0}" != "1" ]; then
  SELF_COPY="$(mktemp)"
  cp "$0" "$SELF_COPY"
  A_BILIAUTH_SCRIPT_COPY=1 exec bash "$SELF_COPY" "$@"
fi
trap 'rm -f "$0"' EXIT

ZIP_PATH="${1:-$HOME/storage/downloads/aBiliAuth-update.zip}"
REPO_PATH="${2:-$HOME/aBiliAuth}"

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
chmod +x gradlew scripts/termux-submit.sh

echo "将要提交的文件："
git status --short
git add -A

if git diff --cached --quiet; then
  echo "没有检测到需要提交的修改。"
  exit 0
fi

git commit -m "Add credential completion and reorganize account UI"
git push origin HEAD

echo "提交并推送完成。GitHub Actions 将按仓库配置自动运行；脚本到此结束，不等待或下载构建产物。"
