# 彻夜手帐 / Nightbook

一个个人自用的 Android 夜行手帐：通知筛选与记账、手机状态、每日/阶段复盘、七草荠主题界面。

## 一分钟看彻夜手帐

两个人吃了 68 元的宵夜。跟着这笔账，看看怎样核对付款、区分个人承担和垫付，再从阶段复盘找回原始通知。

https://github.com/user-attachments/assets/a1ccfc3b-d421-4995-9b74-3b906b3cb8b3

[下载介绍视频（MP4）](https://github.com/Xize-122/Nightbook/raw/refs/heads/main/docs/media/nightbook-intro.mp4) · 1 分钟 · 普通话旁白与中文字幕 · v0.5.1.1 应用实录，使用虚构演示数据。

- 包名：`com.nazuna.nightbook`
- 版本：`0.5.1.1`（versionCode 22），Room v8
- minSdk 26 / targetSdk 34
- Kotlin + Jetpack Compose + Room + OkHttp

## 功能

- 底部导航分为**夜行看板、啤酒基金、漫游笔记、彻夜对话和夜行契约**。夜行契约支持切换桌面图标、编辑角色人设、管理双档案和查看调度权限状态。
- **阶段性总结与全天总结**分别开启。阶段支持固定时刻、间隔、星期和跨午夜时段。全天默认在 24:00 结算刚结束的本地日期。旧版自定义日报时刻保留，提前生成的报告显示实际覆盖截止时间。
- **漫游笔记**可按类型筛选或搜索复盘，编辑标题与备注，以及删除记录。工作表复盘独立分析文件和导入提示，阶段与全天复盘会在本机过滤通知噪音。
- **待确认收件箱**收集支付通知和截图。可以核对账单候选、预览或裁剪截图，并选择补充已有账单、另存或忽略。时间线按交易时间、任务完成时间和总结窗口回看。
- **账本**支持商户搜索、类别与渠道筛选。正式统计使用已确认记录，别处记录的待确认项仍可核对。实际支出是支付的全额，个人承担扣除已记录的垫付份额。关联核销归入收回款，普通收入单列。
- **待办**支持日历浏览、手动选日期、快速改期和任务拆解。删除主待办会同时删除子步骤。复盘建议在确认时会提示相似待办。
- **双档案**中的已启用条目随聊天、三类复盘和任务拆解请求读取。设置页可以预览实际注入片段。使用统计、模型池、DeepSeek 余额与预算、双周复盘和本地角色素材设置继续可用。

Android 闹钟和后台任务受权限、省电策略与系统配额影响。阶段和全天复盘按原计划截点取数。单个失败窗口独立重试，设置页显示调度权限状态和补跑入口。

## 构建

使用 JDK 17、Android SDK 34、Build Tools 34.0.0 和项目 Gradle Wrapper。在仓库根目录创建 `local.properties`，填入 Android SDK 路径，或设置 `ANDROID_HOME`。

```properties
sdk.dir=/path/to/android-sdk
```

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew --console=plain testDebugUnitTest lintDebug assembleDebug
# 连接测试设备后运行迁移和事务回归
./gradlew --console=plain connectedDebugAndroidTest
```

Windows 下使用 `gradlew.bat`。首次构建需下载依赖。构建产物位于 `app/build/outputs/apk/debug/`。

## 数据与隐私

- 白名单通知在本机脱敏。启用筛选时，监听批次和时段复盘可将脱敏标题及正文发给配置的模型。阶段和全天复盘使用所选窗口内的记录，工作表复盘只使用用户选择的文件作为复盘数据。
- 高置信度的无关通知从总结中排除，可在设置的「最近排除」中恢复，48 小时后清理。普通通知通常保留七天，历史复盘仍可看到已清理的来源标记。
- 截图可选择「每次提示」「静默收集」或「关闭」。应用先在设备上预览图片，只有点击「识图」才发送所选区域。聊天图片也在发送时提交。
- 凭证使用 Android Keystore AES-256-GCM 加密保存在设备上，并与配置的服务地址绑定。DeepSeek 余额只使用配置给官方接口的凭证。
- JSON v2 备份包含业务记录、总结计划与进度、双档案条目以及人设与可移植偏好配置（不包含 API Key）。图片、截图队列、设备权限、凭证与缓存留在本机。旧版备份缺少新字段时使用默认值，缺少双档案表时保留本机条目。
- 本项目仅供个人学习与自用，角色素材的使用范围见 NOTICE。

## 版本与构建产物

当前版本为 `0.5.1.1`。变更见 `CHANGELOG.md`，验证见 `docs/verification/v0.5.1.1.md`。

- [下载最新 APK](https://github.com/Xize-122/Nightbook/releases/download/v0.5.1.1/Nightbook-v0.5.1.1-debug.apk)。仓库归档位于 `artifacts/apk/Nightbook-v0.5.1.1-debug.apk`。
- 历史 APK：`artifacts/apk/history/`
- APK 清单与 SHA256：`artifacts/apk/APK清单与SHA256.md`
- 最新版指针：`artifacts/apk/LATEST.txt`

## 归档内容

- 会话可读稿：`docs/session/会话记录.md`
- 完整会话事件：`docs/session/session.v4.jsonl` 与 `.zstd`
- 会话统计：`docs/session/会话统计.md`
- 构建与 lint：`docs/verification/`
- 环境说明：`docs/environment/environment-and-build.md`
- 归档说明：`docs/ARCHIVE.md`

会话记录包含本机路径、手机操作、通知/账单等个人信息；仓库为私有，请勿公开分享。

## Notice

角色与素材版权归原作者及权利方所有，详见 `NOTICE.md`。本项目仅用于个人学习与自用。
