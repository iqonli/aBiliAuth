# 验证范围

## 0.4.6 凭据补全与账号页整理

0.4.6 针对上一轮 GitHub Actions 编译日志修正了 CredentialCompletionService 的 LoginCandidate 导入路径：该类型定义在 io.github.iqonli.abiliauth.data，而不是 login。AccountDataActivity 的 candidate.apps、lambda it 和 AppCredential.copy 报错是返回类型无法解析后的级联错误；Activity 已通过 data.* 导入该类型。当前执行环境未配置 Android SDK，未在本地运行 Gradle 构建或测试，也未触发 GitHub Actions；已完成源码符号核对、脚本语法检查和 ZIP 完整性检查，不能将其描述为编译或真机通过。

修改范围：
- 账号详情页四个页签：账号信息、HD Token、TV Token、WEB Cookie。
- “获取更多凭据”页，显示当前已有凭据、可补全凭据，支持多选和备用登录入口。
- HD 系列 APP Token + `bili_jct` 自动授权 WEB/TV，并在保存前验证 UID。
- WEB 当前会话和历史会话名称持久化，旧数据只迁移一次。
- 登录方式按指定优先级排序并显示凭据说明。
- 从账号详情启动的登录和导入绑定现有 UID。
- Termux 脚本提交推送后立即结束，不等待或下载构建产物。

## 0.4.6 编译修复

- `CredentialCompletionService.kt` 将 `LoginCandidate` 导入改为 `io.github.iqonli.abiliauth.data.LoginCandidate`。
- `LoginCandidate.apps` 的元素类型为 `AppCredential`，因此 Activity 中对 `platform` 的访问和 `copy(state = ...)` 在类型恢复后可正常解析。
- 版本号更新为 0.4.6 / versionCode 14。

## 协议边界

- 自动补全 WEB：生成 qrcode_key，执行 check、scene、confirm，再轮询 WEB Cookie。
- 自动补全 TV：生成 auth_code，使用现有 Android 系列 APP Token 确认，再轮询 TV Token。
- 授权前验证 APP Token 所属 UID，并检查 Cookie 中存在的 DedeUserID 是否匹配。
- APP 授权确认不要求 SESSDATA；WEB 返回结果仍经过原 Cookie 验证。
- HD Token 不能由现有 TV Token 或 WEB Cookie 自动生成；缺少 HD 时引导使用登录方式。
- 本轮自动 WEB/TV 补全是基于上游公开实现说明组织的调用，尚未进行真机实测。接口参数、风控、授权成功率需由 GitHub Actions 和真实账号流程进一步确认。

## GitHub Actions

提交后由现有 Build APK 工作流执行测试、Release Lint、assembleRelease 和 `apksigner`。发布继续使用 `iqonli-1` 签名 Secrets。未生成新密钥。

## 设备验收

- 四个账号详情页签在 320dp、小屏、大字体、横屏和深浅主题下的排版。
- 当前凭据与缺失凭据列表状态变化；自动获取成功后同 UID 合并。
- HD → WEB、HD → TV 两条自动授权路径及服务端错误码。
- 缺少 `bili_jct`、Token 失效、Cookie UID 不一致时的提示。
- WEB 会话创建、替换、切换、删除和备份恢复后的名称不重新编号。
- 账号详情发起不同登录方式时，返回 UID 不匹配应拒绝保存。
- 密码、短信、HD/WEB/TV 扫码、网页登录、Cookie/APP 导入仍可正常工作。
- GitHub Actions 确认编译、测试、Lint、签名验证及 APK 产物。
