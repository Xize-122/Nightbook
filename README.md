# 彻夜手帐 / Nightbook

一个个人自用的 Android 夜行手帐：通知筛选与记账、手机状态、每日/阶段复盘、七草荠主题界面。

- 包名：`com.nazuna.nightbook`
- 版本：`0.4.1.1`（versionCode 13），Room v6
- minSdk 26 / targetSdk 34
- Kotlin + Jetpack Compose + Room + OkHttp

## 功能

- **夜行契约**分为通知、模型、复盘、角色和数据五页，各页保留自己的滚动位置。
- **阶段性总结与全天总结**分别开启。阶段支持固定时刻、间隔、星期和跨午夜时段。全天默认在 24:00 结算刚结束的本地日期。旧版自定义日报时刻保留，提前生成的报告显示实际覆盖截止时间。
- **复盘历史**按最新时间排列，每行两张卡片。打开卡片可单独滚动查看正文和来源。工作表复盘按文件独立保存，导入 XLSX 时可查看未读入或被截断的工作表。
- **待确认收件箱**收集支付通知和截图。可以核对账单候选、预览或裁剪截图，并选择补充已有账单、另存或忽略。时间线按交易时间、任务完成时间和总结窗口回看。
- **账本**支持商户搜索、类别与渠道筛选。正式统计使用已确认记录，别处记录的待确认项仍可核对。实际支出是支付的全额，个人承担扣除已记录的垫付份额。关联核销归入收回款，普通收入单列。
- **待办**支持交易关联和任务拆解。复盘建议在添加时可选择今天、明天或自定义日期，有相似待办会显示提示。父任务可展开查看步骤进度，旧待办沿用原数据。使用统计按目标时间窗读取，亮屏和解锁分别计数。内置中国大陆节假日表覆盖 2026–2027 年，其他年份按工作日惯例计算。
- 继续提供 AI 聊天、模型池、DeepSeek 余额与预算、手动与双周复盘、工作表导入和本地角色素材设置。

Android 闹钟和后台任务受权限、省电策略与系统配额影响。缺少精确闹钟权限时允许延迟运行。执行时按原计划截点取数。复盘设置显示下次计划并提供补跑入口。超过保留期的窗口会显示缺口。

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

- 白名单通知在本机脱敏。启用筛选时，监听批次和复盘可将脱敏标题及正文发给配置的模型。复盘还可能使用所选窗口内的账单和待办，以及明确挂载的工作表。
- 高置信度的无关通知从总结中排除，可在设置的「最近排除」中恢复，48 小时后清理。普通通知通常保留七天，历史复盘仍可看到已清理的来源标记。
- 截图可选择「每次提示」「静默收集」或「关闭」。应用先在设备上预览图片，只有点击「识图」才发送所选区域。聊天图片也在发送时提交。
- 凭证保存在设备上，并与配置的服务地址绑定。DeepSeek 余额只使用配置给官方接口的凭证。
- JSON v2 备份包含七张原业务表、账单和待办关联、总结计划与进度。图片、截图队列、设备权限、凭证与缓存留在本机。旧版四表恢复会替换备份包含的四张表并保留其他业务记录。
- 本项目仅供个人学习与自用，角色素材的使用范围见 NOTICE。

## 版本与构建产物

当前归档版本为 `0.4.1.1`。变更见 `CHANGELOG.md`，验证见 `docs/verification/v0.4.1.1.md`。

- [下载最新 APK](https://github.com/Xize-122/Nightbook/releases/download/v0.4.1.1/Nightbook-v0.4.1.1-debug.apk)，沿用原始签名。仓库归档位于 `artifacts/apk/Nightbook-v0.4.1.1-debug.apk`。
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
