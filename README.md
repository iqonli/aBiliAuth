# aBiliAuth

原生 Android B 站账号与凭据管理工具。Kotlin、Jetpack Compose、Material Design 2。

许可证：**GPL-3.0-only**。上游提交及来源见 [NOTICE.md](NOTICE.md)。

## 第一批功能

- 添加、切换、删除多账号，编辑备注，搜索昵称和 UID。
- TV、HD、WEB 二维码登录。
- 密码、短信登录，极验与密码风控短信续接。
- Windows 桌面 UA 内置网页登录，读取 Cookie 后保存账号。
- Cookie Header、Cookie JSON、BiliPai 会话 JSON、PiliPlus 账号 JSON 导入。
- BiliPai 加密迁移接收，支持分块二维码、相机和图片识别。
- 手动导入 APP 凭据并验证 UID。
- WEB Cookie 与多平台 APP 凭据分别保存。
- 添加账号默认保留当前账号；删除当前账号后回退到剩余账号。
- 本地账号文件使用 Android Keystore AES-GCM 加密和 AtomicFile 原子写入。

最低 Android 9。应用 ID：`io.github.iqonli.abiliauth`。

## 上传到 iqonli/aBiliAuth

在 GitHub 创建空仓库 `iqonli/aBiliAuth`，不要初始化 README 或许可证。
解压源码，在包含 `settings.gradle.kts` 的目录执行：

```sh
git init -b main
git add .
git commit -m "Initial aBiliAuth Android app"
git remote add origin https://github.com/iqonli/aBiliAuth.git
git push -u origin main
```

`.github/workflows` 必须一起上传。

打开仓库 Actions，运行 **Build APK**。完成后下载 `aBiliAuth-debug` 附件，解压安装 APK。
首次构建不需要 Secrets。Debug 构建使用构建机的调试签名；长期更新安装使用下方固定发布签名。

## 本地构建

JDK 17、Android SDK 35，Android Studio 导入项目或执行：

```sh
chmod +x gradlew
./gradlew testDebugUnitTest lintDebug assembleDebug
```

APK：`app/build/outputs/apk/debug/app-debug.apk`。

## 发布签名

生成并保管自己的签名文件：

```sh
keytool -genkeypair -keystore release.jks -alias abiliauth -keyalg RSA -keysize 3072 -validity 10000
base64 -w 0 release.jks
```

在 GitHub Settings > Secrets and variables > Actions 添加：

| Secret | 内容 |
|---|---|
| ABILI_KEYSTORE_BASE64 | 签名文件的 Base64 |
| ABILI_STORE_PASSWORD | 签名库密码 |
| ABILI_KEY_ALIAS | abiliauth |
| ABILI_KEY_PASSWORD | 密钥密码 |

运行 **Signed Release**，或推送 `v0.1.0` 标签。APK 在工作流附件 `aBiliAuth-release` 中。
工作流只生成附件，不自动发布 GitHub Release。

## 登录与导入

账号列表右下角添加账号。已有账号时，默认只保存新账号；勾选“设为当前账号”后激活。
重复 UID 更新凭据，保留备注及排序。Cookie 登录不会删除已有 APP 凭据；不同平台 Token 同时保留。

PiliPlus JSON 缺少 Token 平台字段时，在导入页选择获取凭据的平台，默认 `android_hd`。
账号来源与 WEB、APP 状态分别展示。

网页登录使用独立进程和 WebView 数据目录，每次开启清理上次浏览会话。
“读取 Cookie”按已知 B 站 URL 采集；预览显示采集字段与域名。Cookie Header 不含原始过期时间等全部属性。

BiliPai 迁移：让 BiliPai 扫描本机接收码，再用本机扫描对方传输码；多分块连续扫描或逐张识别图片。
仅接收账号会话，忽略设置和插件。

## 范围

这是第一批源码。完整凭据编辑、全量备份导出、用途设置界面和给其他设备扫码授权属于后续批次。
构建和测试交给 GitHub Actions。验证范围见 [docs/VALIDATION.md](docs/VALIDATION.md)。
