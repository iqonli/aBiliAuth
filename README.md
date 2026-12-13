# aBiliAuth

原生 Android B 站账号与凭据管理工具。Kotlin、Jetpack Compose、Material Design 2，最低 Android 9。

许可证：GPL-3.0-only。上游仓库、固定提交、适配文件及许可证见 [NOTICE.md](NOTICE.md)。

## 0.4.4 UI 调整

- Android applicationId 更新为 `com.iqonli.abiliauth`；Kotlin namespace 保留原值，避免不必要地移动业务源码包。
- 账号详情移除右上角操作按钮，将添加凭据、备注、当前账号、扫码授权和删除操作放入账号页；UID 也移入账号页。
- 关于页移除重复的备份入口，备份与恢复仍从首页菜单进入。
- WEB Cookie 状态与验证入口合并显示；APP 凭据操作保持单行并允许横向滚动。
- 历史 WEB 会话编号按 `capturedAt` 登录时间排序计算，不依赖页面显示顺序。
- 全局操作消息改为底部浮动提示，显示约 1.5 秒。
- Cookie JSON 导出弹窗的复制、保存和分享操作都会关闭弹窗；长列表使用受限高度的惰性列表，编辑与恢复弹窗支持内部滚动和键盘避让。
- 内置网页登录增加可编辑地址栏、常驻登录页面入口、电脑/手机 UA 切换和回调链接设置。
- QQ 授权按钮在 QQ 页面可用时显示；回调粘贴入口按 QQ 回调页面状态显示。恢复回调时沿用现有 WebView 和 Cookie 会话。
- 登录页检测到可用 Cookie 时提示“已检测到可用 Cookie”，由用户选择读取或取消。

本轮主要修改 UI 和调用组织。登录、验证码、风控、签名、扫码授权服务、明文存储、备份格式和第三方适配保持原实现。MusicCardX 仅作底部消息样式参考，没有复制 Flutter 源码或引入 Flutter 依赖。

## 功能

- 多账号保存、切换、备注、搜索、排序和删除。
- TV、HD、WEB 扫码登录；密码和短信登录；验证码及密码风控续接。
- 内置网页登录、QQ 外部拉起与官方回调处理。
- Cookie、APP Token、兼容账号 JSON 导入。
- 指定账号和具体凭据，为其他设备扫码授权登录。
- 凭据显示、复制、编辑、原始 JSON 编辑、导出和分享。
- 明文 JSON 备份与恢复，支持文件、粘贴、合并及冲突策略。
- 内置 Binary Eye 源码适配的扫码器，支持相机和图片识别。

## 数据与包名迁移

本地使用明文 `accounts.v2.json` 和 AtomicFile 原子写入。旧版 `EncryptedAccountFile` 保留用于迁移。备份仍包含账号、全部凭据、历史 WEB 会话及元数据，JSON 格式不变。

由于 applicationId 从 `io.github.iqonli.abiliauth` 改为 `com.iqonli.abiliauth`，Android 会将新包名视为另一个应用。旧应用私有目录不会自动迁移。升级前请从旧版“备份与恢复”导出完整 JSON，在新包名应用中恢复；不要先卸载旧应用再尝试读取其私有文件。

## GitHub Actions

推送 `main` / `master` 或手动运行 Build APK，执行现有工作流中的测试、Lint、打包和签名验证。PR 使用调试构建。发布签名继续使用原有 `iqonli-1` Secrets：

| Secret | 内容 |
|---|---|
| `ABILI_KEYSTORE_BASE64` | iqonli-1.jks 的 Base64 |
| `ABILI_STORE_PASSWORD` | 签名库密码 |
| `ABILI_KEY_ALIAS` | 实际密钥别名 |
| `ABILI_KEY_PASSWORD` | 密钥密码 |

签名密钥不在源码包内，不需要重新生成。工作流仍上传签名 APK artifact；是否自动触发取决于推送分支及工作流触发条件。

## 本轮验证

按要求不运行本地构建或测试。本轮交付包含源码静态修改；编译、单元测试、Release Lint、签名连续性和真机交互由 GitHub Actions 与设备验收确认。详细清单见 [docs/VALIDATION.md](docs/VALIDATION.md)，Termux 提交方法见 [docs/TERMUX.md](docs/TERMUX.md)。
