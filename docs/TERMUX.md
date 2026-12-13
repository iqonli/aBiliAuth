# Termux 提交与 GitHub Actions 构建

本项目不要求在 Termux 本地构建。Termux 只负责解压覆盖、提交和推送。推送后脚本立即结束，不等待构建，也不下载 APK。

## 1. 安装工具并登录

```bash
pkg update -y
pkg install git gh unzip -y
termux-setup-storage
gh auth login
```

## 2. 应用更新包并提交

将 `aBiliAuth-0.4.6-update.zip` 放入手机 Download 目录。首次运行会自动克隆仓库：

```bash
bash ~/aBiliAuth-update/scripts/termux-submit.sh \
  ~/storage/downloads/aBiliAuth-0.4.6-update.zip \
  ~/aBiliAuth
```

如果脚本也在更新包内，先解压到临时目录：

```bash
mkdir -p ~/aBiliAuth-update
unzip -o ~/storage/downloads/aBiliAuth-0.4.6-update.zip -d ~/aBiliAuth-update
bash ~/aBiliAuth-update/scripts/termux-submit.sh \
  ~/storage/downloads/aBiliAuth-0.4.6-update.zip \
  ~/aBiliAuth
```

脚本会检查仓库地址、覆盖仓库根目录、显示修改、提交并推送。更新 ZIP 不包含 `.git/`，不会覆盖本地 Git 历史。推送后脚本直接结束，不执行本地 Gradle 构建、不等待 Actions、不下载构建文件。

## 3. 手动查看 Actions（可选）

```bash
cd ~/aBiliAuth
gh run list --limit 5
```

需要查看具体运行时再执行：

```bash
gh run watch <RUN_ID>
```

## 4. 签名配置

现有工作流继续读取仓库已有 Secrets：

- `ABILI_KEYSTORE_BASE64`
- `ABILI_STORE_PASSWORD`
- `ABILI_KEY_ALIAS`
- `ABILI_KEY_PASSWORD`

不要上传 `.jks`、密码或签名材料，不要重新生成密钥。

## 包名与数据兼容

applicationId 为 `com.iqonli.abiliauth`，Kotlin namespace 保留 `io.github.iqonli.abiliauth`。Android 将新包名视为独立应用。安装新包名前，先从旧版导出完整 JSON，再由新版恢复。备份格式版本仍为 1；新增的 WEB 会话名称字段有默认值，旧备份可读取。
