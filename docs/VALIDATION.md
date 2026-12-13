# 验证范围

## 0.4.4 UI 调整

按要求未在本地运行构建或测试，也未触发 GitHub Actions。本轮在上传源码基础上补齐统一的对话框滚动容器、软键盘避让，并将 Cookie 预览列表改为受限高度的惰性列表；同时进行静态核对，不将其描述为编译或真机通过。

修改范围包括账号详情操作入口、UID 位置、Cookie 状态和验证按钮、APP 操作按钮排列、历史会话编号、底部消息、Cookie JSON 导出弹窗、WebView 地址栏/UA/回调入口、自动 Cookie 检测提示及包名。

登录、验证码、风控、签名、扫码授权服务、存储和备份格式没有主动改写。Cookie 自动检测调用现有 `validateCandidate`；用户选择读取后仍经过原有保存验证。

## GitHub Actions

提交后使用现有 Build APK 工作流执行测试、Release Lint、assembleRelease 和 `apksigner`。PR 使用原有调试构建路径。发布仍使用 `iqonli-1` 签名 Secrets。未生成新密钥。

## 设备验收

- 320dp 宽、横屏、深浅主题、大字体、软键盘和对话框内部滚动及软键盘避让，尤其是大量 Cookie 的预览列表。
- WEB Cookie 已登录状态显示“已登录”和同一行验证入口；其他状态显示“未登录，点击验证 Cookie”主按钮。
- APP 凭据操作按钮保持一行，窄屏可横向滚动。
- 历史 WEB 会话编号按 `capturedAt` 时间先后稳定分配。
- 复制、保存、分享 Cookie JSON 后导出弹窗关闭。
- WebView 地址可手动编辑和打开；UA 按钮状态与实际 UA 同步。
- QQ 授权按钮、回调粘贴入口和 Android 链接设置按当前页面条件出现。
- 粘贴/分享回调时保留原 WebView 与 CookieManager 会话。
- Cookie 自动检测只弹出提示，取消不读取，读取进入现有预览和保存流程。
- 包名变更后，从旧版导出公共 JSON，在新包名应用恢复账号及全部凭据。
- GitHub Actions 确认编译、测试、Lint、签名验证及 APK 产物。

## 既有协议范围

本轮未改写 LoginEngine、CaptchaActivity、OfficialQrAuthorizationService、PassportApi、AppSignUtils 和 OAuthReturnPolicy 的认证请求序列。HD、TV、WEB 凭据之间的自动补齐仍不作为已实现功能。
