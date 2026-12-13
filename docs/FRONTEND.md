# 0.4.4 前端交接

## 信息架构

| 入口 | 页面与操作 |
|---|---|
| 首页 | 账号列表、搜索、排序、扫码授权、添加账号、备份与恢复、关于 |
| 账号行 | 打开 WEB / APP / 账号页签 |
| WEB 页签 | Cookie 状态、验证、Header、JSON 导出、编辑、合并导入、历史会话切换 |
| APP 页签 | 多组 Token、默认凭据、备注、验证、显示、复制、编辑和删除 |
| 账号页签 | UID、添加凭据、备注、当前账号、扫码授权、删除、单账号导出 |
| 网页登录 | 可编辑网址、登录页面、UA 切换、回调设置、QQ 授权、回调粘贴、Cookie 读取 |
| 备份与恢复 | 全量导出、文件/文本恢复、冲突预览和批量删除 |

## 交互调整

- 账号详情工具栏不显示右上角操作按钮；添加凭据及原菜单操作统一放入账号页签。
- UID 不再显示在页签上方。
- WEB Cookie 已登录时，验证入口与状态同一行；需要验证时只显示“未登录，点击验证 Cookie”主按钮。
- APP 凭据操作按钮单行排列，小屏可横向滚动。
- WEB 历史会话编号按 `capturedAt` 从早到晚计算，显示顺序变化不改变编号。
- 操作提示使用底部浮动 Snackbar，约 1.5 秒自动消失。
- Cookie JSON 导出弹窗中复制、保存、分享均会关闭弹窗。
- 对话框长内容使用统一的受限高度滚动容器，并避让软键盘；Cookie 预览使用惰性列表，避免长列表造成空白和滚动异常。
- WebView 地址栏支持手动输入 URL 或搜索词。UA 按钮显示当前实际使用的电脑/手机 UA，并在点击时切换。
- QQ 授权按钮继续由 `QqPageAssist.accepts` 判定显示；粘贴回调入口仅在 QQ 回调页面且已取得本次 state 时显示。
- WebView 自动检测到可用 Cookie 后只提示，不自动写入账号；用户选择“读取”后进入现有 Cookie 预览和保存流程。

## 数据与协议兼容

- `accounts.v2.json`、备份 JSON、AtomicFile、旧版加密文件迁移入口不变。
- `data/`、`login/`、`network/`、`authorization/`、`scanner/`、`transfer/` 中的业务协议和签名流程未重写。
- 登录和扫码授权继续由原 ViewModel、LoginEngine 与 OfficialQrAuthorizationService 处理。
- Cookie 自动检测复用现有 `validateCandidate`，读取后仍经过原有保存验证流程。
- 回调恢复使用原始 state 校验；不构造 OAuth 参数，不清理 CookieManager，不销毁现有 WebView 会话。
- `applicationId` 更新为 `com.iqonli.abiliauth`；Kotlin `namespace` 和源码包保持 `io.github.iqonli.abiliauth`。
- `NOTICE.md`、`third_party/`、固定上游提交和许可证继续保留。Actions 继续使用 `iqonli-1` Secrets。

## 构建与验收

本轮不运行本地构建或测试。GitHub Actions 继续负责测试、Lint、打包和签名验证。真机重点验收：

- 320dp 小屏、横屏、深浅主题、大字体、软键盘和弹窗滚动。
- WEB Cookie 已登录/未登录两种状态与验证入口。
- APP 凭据操作单行横向滚动。
- 多条历史 WEB 会话编号在数据排序变化后保持登录时间编号。
- WebView 地址编辑、电脑/手机 UA 切换、登录页面入口。
- QQ 原生授权按钮、回调粘贴入口、系统链接设置及原 WebView 会话恢复。
- Cookie 自动检测弹窗的取消、读取及后续验证保存。
- 包名变更后的备份导出与新应用恢复。

包名变更会导致 Android 将其识别为独立应用。旧版私有文件不会自动迁移，须通过原有公共 JSON 备份恢复。
