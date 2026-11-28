# 彻夜手帐 / Nightbook

一个个人自用的 Android 夜行手帐：通知筛选与记账、手机状态、每日/阶段复盘、七草荠主题界面。

- 包名：`com.nazuna.nightbook`
- 版本：`0.3.9.1`（versionCode 10）
- minSdk 26 / targetSdk 34
- Kotlin + Jetpack Compose + Room + OkHttp

## 功能

- 白名单通知监听、脱敏、支付/账单识别与 AI 消息筛选
- 手机亮屏/解锁/熬夜状态统计、节假日判断
- 每日 22:30 复盘、阶段复盘、12:00/18:00 或每 2 小时自动总结
- AI 聊天、截屏识图、账单精算、待办拆解
- 模型池、DeepSeek 余额/预算、备份恢复、本地头像/背景替换

## 构建

需要 JDK 17、Android SDK 34 和 Gradle 缓存。把 `local.properties.example` 复制为 `local.properties`：

```properties
sdk.dir=/path/to/android-sdk
```

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew --console=plain assembleDebug
```

`local.properties`、`build/`、`.gradle/`、密钥和本机配置不会提交。

## 数据与隐私

- 大模型 API Key 只保存在设备的 SharedPreferences，不进入仓库。
- `notif_logs` 只存脱敏后的通知内容；AI 筛选默认只删除高置信度闲聊/广告日志。
- 交易、待办、复盘记录不会因消息筛选被删除。
- 这个仓库是个人项目，包含同人角色设定与本地素材说明；请勿直接公开再分发角色原画或素材。

## 版本与构建产物

当前归档版本为 `0.3.9.1`。

- 最新 APK：`artifacts/apk/Nightbook-v0.3.9.1-debug.apk`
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
