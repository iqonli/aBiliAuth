# 验证记录

构建和测试由 GitHub Actions 执行。本地构建已按用户要求停止，未记录通过结果。

## 工作流

- Build APK：运行 `testDebugUnitTest lintDebug assembleDebug`，上传 APK 和测试报告。
- Signed Release：运行单元测试、Release Lint 和发布构建，上传固定签名 APK。

## 已附测试

- 账号添加不切换、主动切换、删除回退、用途引用清理。
- 重复 UID 保留备注及已有平台凭据。
- 并发保存、磁盘写入失败、读取失败阻止覆盖。
- 删除和重新登录后拒绝旧凭据响应。
- Cookie 等号、域、路径、过期处理。
- BiliPai、PiliPlus 和结构化 Cookie JSON 解析。
- 独立登录客户端 Cookie 隔离。
- 传输加密解密、分块重组、冲突分块拒绝。
- 错误与模型字符串不包含凭据值。

## 设备验收

真实账号的扫码、短信、密码风控和网页登录需在安装后验收。源码中没有内置测试账号。

## 第二批

开发基线：b432606e3bdefe539ffadf2064286ad0b13a60a0。
登录目录、验证码 Activity、浏览器 Activity、BiliPai 迁移目录与基线一致。
新增 AccountBackupTest，覆盖格式完整性、UID 冲突、恢复绑定、原子失败、旧编辑拒绝、排序和批量删除。
按用户要求未在本地运行构建或测试，交由原 GitHub Actions 工作流执行。

## 0.2.1

按用户要求合并扫码授权、QQ 外部拉起和多凭据保留。本次修改 BrowserActivity 的 URL 分发及弹窗处理、AccountRepository 保存合并策略；登录、极验、密码风控协议保持基线。新增授权服务来自已固定的 BiliPai 源码，具体来源见 NOTICE.md。构建与测试仍交给 GitHub Actions。

## 0.2.2

修复 Compose 作用域内 run 函数名称冲突，以及 LoginCandidate 误插入字段导致的位置参数不兼容。增加完整多凭据、WEB 历史和空安装恢复用例。未本地构建，提交 GitHub Actions 执行。

## 0.2.3

Binary Eye CameraActivity 相机帧解码源码已适配为内置扫描器；二维码授权、登录及迁移协议未修改。两处图片识别入口改用同款 ZXing-C++ 引擎。按用户要求，本地不运行构建或测试，GitHub Actions 负责验证依赖解析、编译、测试与 APK 打包。相机硬件行为未实测。

## 0.2.4

普通主分支构建和发布工作流统一使用上传的 iqonli-1 Secrets，构建后用 apksigner 验证 APK 签名。PR 不使用签名密钥。未本地构建，交由 GitHub Actions 验证。

## 0.3.0

新增 OAuthReturnPolicyTest 和 CredentialSelectionTest。未本地构建或测试，交由 GitHub Actions。QQ WebView 页面、QQ App 返回行为需设备验收；HTTPS 回调是否直达应用取决于 Android 支持链接设置。登录、极验、密码风控及授权端点序列保持既有上游实现。
