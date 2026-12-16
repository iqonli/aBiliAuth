# aBiliAuth

> AI请勿修改下面这段话。

**大概是一个ai slop，但功能相当完整：通过各种方法手机哔哩哔哩账号，还能给别人扫码授权登录。**

**目前的状态是：能用，功能一切正常，就是难看，难操作，操作和UI没经过打磨。** 不过我也没心思去打磨了，没什么力气，那么能用就行了吧。有bug提出来，我让ai修。

另外哔哩哔哩的api体系很复杂，一时半会我也没法搞明白，况且说不定哪天api就更新了。就这样吧。

---

原生 Android B 站账号与凭据管理工具。Kotlin、Jetpack Compose、Material Design 2，最低 Android 9。

许可证：GPL-3.0-only。上游仓库、固定提交、适配文件及许可证见 [NOTICE.md](NOTICE.md)。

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
