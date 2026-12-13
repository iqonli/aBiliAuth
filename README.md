# aBiliAuth

原生 Android B 站账号与凭据管理工具。Kotlin、Jetpack Compose、Material Design 2。

许可证：**GPL-3.0-only**。上游提交及来源见 [NOTICE.md](NOTICE.md)。

## 0.3.0 功能收尾

- QQ OAuth 弹窗保留完整 WebView，允许第三方 Cookie；QQ 域名使用移动 UA。
- QQ 授权回调接回原浏览会话，不清理登录 Cookie；校验本次登录 csrf_state。
- Android 12+ 如仍进入默认浏览器，在网页登录页点“接收 QQ 回调”，在系统中允许此应用打开 passport.bilibili.com 的受支持链接。应用无法自行验证不属于自己的域名，也不会更改系统默认浏览器。
- 同时提供浏览器分享链接到 aBiliAuth 和“粘贴回调”入口；已被外部浏览器消费的单次授权 code 不能当成持久凭据恢复。
- APP 凭据支持备注、默认选择；默认凭据过期时选择有效备用项。失败后可换凭据重新读取授权请求，仍需确认授权。
- 二维码图片识别统一使用内置 Binary Eye 引擎。
- 明文全部凭据备份保留默认凭据和备注；更新凭据模式保留已有的其他 Token 和历史 WEB 会话。
- SDK 35、iqonli-1 签名与已有登录/极验/密码风控协议保持不变。

## 0.2.4 更新

向 main/master 推送或手动运行 Build APK，会读取 ABILI_KEYSTORE_BASE64、ABILI_STORE_PASSWORD、ABILI_KEY_ALIAS、ABILI_KEY_PASSWORD，使用上传的 iqonli-1 签名库构建 Release APK。下载附件 aBiliAuth-iqonli-1。PR 仅检查调试构建，不使用发布密钥。Signed Release 使用同一份签名。

本更新包同时包含 0.2.0—0.2.3 全部功能和修复。

## 0.2.3 更新

内置 Binary Eye 源码改造的扫码器：CameraX 相机、ZXing-C++ 识别、补光、缩放。实时扫码和图片识别使用同一原生识别引擎，不需要安装 Binary Eye。授权和迁移协议不变。源码来源与许可证见 NOTICE.md 和 third_party/binaryeye。

GitHub 构建从 JitPack 获取 Binary Eye 同款 ZXing-C++ Android 包。

## 0.2.2 更新

账号数据页提供“导出所有凭据”和“恢复所有凭据”。导出为明文 JSON，包含全部账号、当前 WEB Cookie、历史 WEB 会话及刷新材料、全部平台 APP Token、备注、排序和用途配置。通过系统文件选择器保存到 Download 等公共目录，卸载重装后选择原文件恢复，不依赖旧安装的 Keystore，也不需要先登录账号。

本地账号文件改为明文 `accounts.v2.json`。已有加密账号首次读取时迁移，原文件保留；旧文件读取失败时不会创建空数据覆盖。应用私有目录会随卸载删除，重装恢复使用的是事先导出的公共目录文件。

## 0.2.1 更新

- 指定账号给 WEB/TV 设备扫码授权，支持相机、图片和二维码文本。
- 授权时选择具体平台凭据，不切换当前账号。
- 复用 BiliPai 的授权服务、二维码解析和 Cookie 构造；保留 check、scene、confirm 顺序。
- 网页登录处理 QQ 等外部应用链接和新窗口。
- 同一平台的不同 APP Token 分别保存，重复 Token 更新已有项。
- 不同 WEB 登录会话保留在历史记录，可选为当前 WEB 会话。

## 0.2.0 新增

账号列表右上角“账号数据”管理备份、恢复、排序和批量删除；账号详情“管理凭据”进入资料、Cookie、APP 凭据和用途页面。

- Cookie 逐项显示、复制、编辑、删除、新增，支持原文 JSON 编辑和 Header 合并导入。
- APP Token 按平台显示、复制、编辑、验证和删除。
- 单账号及全部账号明文 JSON 备份，文件保存和系统分享。
- 恢复前预览；重复 UID 可保留本地备注、覆盖或跳过。默认不切换当前账号。
- 恢复以单次原子写入提交。
- 沿用通过构建的第一批登录、验证码、风控及 BiliPai 迁移链路。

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
- 本地账号文件使用明文 JSON 和 AtomicFile 原子写入。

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

打开仓库 Actions，运行 **Build APK**。完成后下载 `aBiliAuth-iqonli-1` 附件，解压安装 APK。
主分支构建需要下方四项签名 Secrets。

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

运行 **Signed Release**，或推送 `v0.1.0` 标签。APK 在工作流附件 `aBiliAuth-iqonli-1` 中。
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

这是第二批源码。指定账号扫码授权已并入第二批。密码加密迁移文件暂未加入；本地账号数据和导出文件均为明文 JSON。
构建和测试交给 GitHub Actions。验证范围见 [docs/VALIDATION.md](docs/VALIDATION.md)。
