# aBiliAuth

原生 Android B 站账号与凭据管理工具。Kotlin、Jetpack Compose、Material Design 2，最低 Android 9。

许可证：GPL-3.0-only。上游仓库、固定提交、适配文件及许可证见 [NOTICE.md](NOTICE.md)。

## 0.4.6 凭据补全与账号页整理

- 账号详情页改为“账号信息 / HD Token / TV Token / WEB Cookie”四个页签。
- 原“添加凭据”入口改为“获取更多凭据”，展示已有凭据和缺失凭据，支持多选。
- 已有 HD 系列 APP Token 和 `bili_jct` 时，可尝试静默授权获取 WEB 会话或 TV Token；成功后合并到原 UID。
- 缺少 HD Token 时引导使用现有登录方式；缺少自动授权条件时提供对应扫码登录入口。
- WEB 当前会话和历史会话都持久保存会话名称。新会话按创建顺序命名，切换、排序、删除和恢复不会重新编号。
- 登录方式按密码、短信、HD 扫码、WEB 扫码、网页登录、TV 扫码排序，并展示获取结果说明。
- 从账号详情发起的登录和导入绑定当前 UID，避免误将其他账号合并或新增。
- Termux 提交脚本推送后直接结束，不等待 Actions，也不下载构建产物。

本轮增加 WEB/TV 凭据补全调用组织。协议参考 PiliPlus #2933 的 APP 凭据授权实现；没有复制 Flutter 源码。0.4.6 修正 CredentialCompletionService 对 LoginCandidate 的包导入，LoginCandidate 实际定义于 data 包；此前 AccountDataActivity 中 apps、it 和 credential.copy 的解析错误由该返回类型无法解析连带引起。该修复尚需 GitHub Actions 编译验证。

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
