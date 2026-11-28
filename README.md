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

## 版本

当前归档版本为 `0.3.9.1`。历史构建 APK 不在此仓库中。

## Notice

角色与素材版权归原作者及权利方所有，详见 `NOTICE.md`。本项目仅用于个人学习与自用。
