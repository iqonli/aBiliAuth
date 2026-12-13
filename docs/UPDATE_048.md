# 0.4.8

## 导入
支持 UID 为键的多账号 JSON、accounts 数组、单账号、Cookie 数组/Header；兼容 access_token/refresh_token 别名。未知字段忽略，type 不推断平台。外层 UID、mid、DedeUserID 冲突的条目拒绝保存，其他条目继续。

粘贴和文件导入都有预览，可逐账号选择 APP 平台，选择验证导入或直接保存。完整备份自动识别，按保留本地备注的合并策略恢复，不恢复当前账号和用途绑定。需要覆盖/跳过策略时仍使用原备份恢复入口。

## 网页
自动 UA：B 站使用电脑 UA，QQ 和其他站点使用系统移动 UA；手动选择优先。关闭自动 QQ CSS 注入，使用硬件图层并禁止旧版 force-dark。新增“原生显示”：同一 WebView 移入原生 Dialog，绕开 Compose 的网页显示容器，保留 Cookie、页面、外部 QQ 拉起和回调逻辑；可以返回网页、刷新、读取 Cookie 或返回原界面。没有替换登录协议。自动检测与手动读取 Cookie 共用同一预览弹窗；手动操作使较早的自动检测响应失效，防止重复弹窗。

QQ/必应缺少控件的根因尚未通过真机调试确认，本次为渲染兼容调整与原生显示替代路径，不能声称已复现并验证修复。

## 包体
删除未使用的 ui-tooling-preview 直接依赖，启用 Release R8 与资源裁剪，保留 ZXing-C++ JNI 类。发布包含 arm64-v8a、armeabi-v7a、x86、x86_64 及 universal APK，工作流逐个验证签名，记录各 APK 文件、DEX 和原生库大小，并上传 mapping 供排错。普通 64 位手机优先安装 arm64-v8a，universal 为兼容包。没有移除二维码生成器或扫描器，没有修改上游许可文件。

本地未构建或运行测试。已添加导入格式、UID 冲突与独立条目失败回归用例，交由 GitHub Actions 执行。网页渲染、QQ 回调、裁剪后登录与扫码 JNI 仍需设备验收。体积减少量以 Actions 报告为准。
