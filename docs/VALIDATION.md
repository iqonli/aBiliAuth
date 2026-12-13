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
