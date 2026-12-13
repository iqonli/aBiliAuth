# aBiliAuth

原生 Android B 站账号与凭据工具。Kotlin、Jetpack Compose、Material Design 2，最低 Android 9。

许可证：GPL-3.0-only。上游仓库、固定提交、改造范围见 [NOTICE.md](NOTICE.md)。

## 0.4.0

- 重做 MD2 账号首页、登录入口、凭据页、授权页和网页登录工具栏。支持账号头像、搜索、五种排序、深浅主题。
- Cookie 与 APP 凭据支持字段编辑、原始 JSON 编辑、复制、显示、删除、导出。
- Cookie / Token 可选择“保存为未验证”，提供 UID 即可离线保存；在线验证仍单独保留。
- 相同 Token 重复登录保留凭据 ID、备注和默认选择；不同 Token 分别保存。WEB 历史按 Cookie 与刷新凭据共同区分。
- QQ 页面提供可见的原生“QQ 授权”入口，调用现有网页按钮；定向恢复已知 QQ 控件样式。未找到原控件时显示提示，不构造新 OAuth 参数。
- 删除重复账号详情和图片解码遗留数组；合并 APP 验证逻辑，复用网络连接池，Cookie jar 仍独立；扫码缩放读取实际硬件范围。

## 登录与授权

TV、HD、WEB 扫码，密码、短信、极验、密码风控短信续接，内置网页登录，Cookie / JSON / Token 导入，BiliPai 迁移。

添加账号默认保留当前账号。相同 UID 合并凭据、保留备注和排序。账号详情管理 Cookie、历史 WEB 会话和多平台 APP Token。

底栏“扫码”或账号概览“扫码授权”可指定账号与具体 APP 凭据，为其他设备登录；支持实时扫码、图片和文本。授权请求读取后确认。

Binary Eye CameraActivity 帧解码及相机结构已适配内置，CameraX + ZXing-C++，无需安装外部扫码器。Java ZXing 仅生成登录二维码。

网页登录使用独立进程和 WebView 目录。QQ 域名默认移动 UA；更多菜单可切 UA、恢复按钮、粘贴回调、打开系统链接设置。QQ 官方 HTTPS 回调能否直达应用由 Android 链接处理设置决定。可将浏览器回调链接分享到 aBiliAuth，继续原会话。没有自行替换官方 OAuth 回调地址。

## 数据

本地 `accounts.v2.json` 和备份均为明文 JSON。旧加密文件仅作为兼容读取和迁移入口保留。

底栏“数据”导出所有凭据，包含账号、Cookie、历史 WEB 会话、刷新凭据、APP Token、备注、默认选择、排序和用途配置。将文件保存到 Download 等公共目录，卸载重装后选择原文件恢复。支持单账号导出、系统分享、粘贴恢复和冲突策略。

“高级”中的用途绑定为预留配置，不会修改其他应用的账号或提供视频业务。

## GitHub 构建

推送 main/master 或运行 Build APK，执行单元测试、Release Lint、发布构建及 apksigner 签名验证。四项签名 Secrets：

| Secret | 内容 |
|---|---|
| ABILI_KEYSTORE_BASE64 | iqonli-1.jks 的 Base64 |
| ABILI_STORE_PASSWORD | 签名库密码 |
| ABILI_KEY_ALIAS | 实际密钥别名 |
| ABILI_KEY_PASSWORD | 密钥密码 |

附件 `aBiliAuth-iqonli-1` 内为签名 APK。PR 仅调试构建，不使用发布密钥。Signed Release 使用相同签名，不自动发布 GitHub Release。

本轮未在本地构建或运行测试。QQ 页面渲染、QQ App 回调、相机和触摸表现仍需设备验收。[验证范围](docs/VALIDATION.md)。
