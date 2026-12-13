# Termux 提交与 GitHub Actions 构建

本项目不要求在 Termux 本地构建。Termux 只负责解压覆盖、提交和查看 GitHub Actions。

## 1. 安装工具并登录

```bash
pkg update -y
pkg install git gh unzip -y
gh auth login
termux-setup-storage
```

## 2. 克隆仓库并应用更新包

将 `aBiliAuth-update.zip` 放到手机 Download 目录（Termux 路径为 `~/storage/downloads/`）：

```bash
cd ~
gh repo clone iqonli/aBiliAuth
cd aBiliAuth

unzip -o ~/storage/downloads/aBiliAuth-update.zip -d .
chmod +x gradlew

git status --short
```

更新 ZIP 的内容直接对应仓库根目录，不包含外层 `aBiliAuth-main/` 目录，也不包含 `.git/`，不会覆盖本地 Git 历史。

## 一键提交并等待构建

更新包放入 Download 后，可直接运行仓库附带的脚本：

```bash
bash scripts/termux-submit.sh
```

也可以指定更新包和仓库目录：

```bash
bash scripts/termux-submit.sh ~/storage/downloads/aBiliAuth-update.zip ~/aBiliAuth
```

脚本只在 Termux 解压、提交和推送，不执行本地 Gradle 构建。推送到 `main` / `master` 后会等待对应 GitHub Actions 运行，并下载 `aBiliAuth-iqonli-1` APK artifact 到仓库的 `apk/` 目录。

## 3. 提交

```bash
git add -A
git commit -m "Refine account and browser UI"
git push
```

推送到 `main` 或 `master` 会自动触发 `Build APK`。推送到其他分支时，创建 PR 会触发工作流中的调试构建检查。

## 4. 查看构建并下载 APK

```bash
gh run list --limit 5
gh run watch <RUN_ID> --exit-status
gh run download <RUN_ID> -n aBiliAuth-iqonli-1 -D ./apk
```

将 `<RUN_ID>` 替换为 `gh run list` 显示的运行编号。APK 位于 `./apk/app-release.apk`。

也可以手动触发默认分支构建：

```bash
gh workflow run build.yml --ref main
gh run list --workflow build.yml --limit 5
```

## 5. 签名配置

现有工作流继续读取仓库已有 Secrets：

- `ABILI_KEYSTORE_BASE64`
- `ABILI_STORE_PASSWORD`
- `ABILI_KEY_ALIAS`
- `ABILI_KEY_PASSWORD`

不要上传 `.jks`、密码或签名材料，不要重新生成密钥。

## 包名变更

新 applicationId 为 `com.iqonli.abiliauth`。Android 将它视为独立应用。安装新包名前，先在旧版“备份与恢复”中导出完整 JSON；新版本安装后再恢复。账号 JSON 和备份格式保持兼容。
