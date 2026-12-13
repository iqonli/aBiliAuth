# 0.4.6 前端交接

## 信息架构

| 入口 | 页面与操作 |
|---|---|
| 首页 | 账号列表、搜索、排序、扫码授权、添加账号、备份与恢复、关于 |
| 账号详情 | 账号信息、HD Token、TV Token、WEB Cookie 四个页签 |
| 获取更多凭据 | 已有凭据、可尝试补全的缺失凭据、多选、自动授权、备用登录入口 |
| WEB Cookie | Cookie 状态、验证、Header、JSON 导出、编辑、合并导入、历史会话切换 |
| HD / TV Token | 多组 Token、默认凭据、备注、验证、显示、复制、编辑和删除 |
| 登录方式 | 密码、短信、HD 扫码、WEB 扫码、网页登录、TV 扫码 |
| 已有凭据 | Cookie / JSON、APP 凭据、BiliPai 迁移 |

## 交互调整

- 账号详情页的“添加凭据”入口替换为“获取更多凭据”。
- 获取更多凭据页分别展示已有凭据和缺失凭据；只允许勾选当前材料满足自动授权条件的项目。
- HD Token 缺失时提供重新登录入口；WEB/TV 自动授权条件不足时提供对应扫码登录入口。
- 获取成功后写入同一 UID；WEB/TV 凭据不会创建重复账号。
- 已有凭据状态使用约 12% 透明度的绿色背景。
- 账号页签顺序为“账号信息 / HD Token / TV Token / WEB Cookie”。
- 历史 WEB 会话名称在会话创建时持久化。迁移旧数据时按 `capturedAt` 一次性分配名称；后续排序、切换和删除不重排名称。
- 登录方式按密码、短信、HD 扫码、WEB 扫码、网页登录、TV 扫码排列，并显示各自可获取的凭据说明。
- 从账号详情打开的登录/导入页绑定当前 UID；返回其他 UID 时拒绝保存。

## 数据与协议

- `BiliAccount` 新增 `webSessionAlias`、`webCapturedAt`，均带默认值；旧版 JSON 可解码，备份格式版本仍为 1。
- 历史会话仍由 `WebSession` 保存 Cookie、Refresh Token、来源、创建时间和固定名称。
- `CredentialCompletionService` 使用已有 Android 系列 APP Token 与 `bili_jct` 执行 WEB check/scene/confirm/poll 或 TV auth_code/confirm/poll。
- 自动补全前通过 `/api/oauth2/info` 验证 APP Token UID，并检查 Cookie 中可用的 `DedeUserID` 是否匹配。
- APP 授权不把 SESSDATA 作为前置条件；WEB 会话最终仍经过原 `validateCandidate` 验证。
- 自动补全只覆盖 HD 系列 APP Token 到 WEB/TV。不能从 TV Token 或 WEB Cookie 生成 HD Token；条件不足时使用独立登录方式。
- 密码、短信、验证码、风控、基础登录二维码和现有授权服务保持原实现。

## 构建与验收

本轮不运行本地构建或测试。由 GitHub Actions 执行测试、Lint、Release 打包和签名验证。真机重点验收自动 WEB/TV 授权、UID 匹配、历史会话名称稳定、四个页签和大字体/小屏滚动。
