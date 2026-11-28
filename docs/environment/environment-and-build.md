# 环境与构建说明

## 版本

- App：`com.nazuna.nightbook`
- versionCode：10
- versionName：0.3.9.1
- compile/target SDK：34
- minSdk：26

## 原始构建环境

```text
JDK: /root/workspace/.nightbook-tools/jdk/zulu17.70.201-ca-jdk17.0.21.1-linux_aarch64
Android SDK: /root/workspace/.nightbook-tools/sdk
Gradle user home: /root/workspace/.nightbook-tools/cache
AAPT2 override: /root/workspace/.nightbook-tools/aapt2
```

这些工具链和缓存**没有**打进 zip，避免体积过大。

## 构建命令

```bash
cd Nightbook
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export GRADLE_USER_HOME=/path/to/gradle-cache

./gradlew \
  -Pandroid.aapt2FromMavenOverride=/path/to/aapt2 \
  --console=plain --offline --max-workers=2 \
  assembleDebug lintDebug
```

`local.properties` 没有打包；把 `local.properties.example` 复制为 `local.properties`，填写：

```properties
sdk.dir=/path/to/android-sdk
```

## 数据库

- 当前 Room 版本：4
- schema 文件：`01_ProjectSource/Nightbook/app/schemas/com.nazuna.nightbook.data.NightbookDatabase/1.json` … `4.json`
- v3→v4：通知日志新增 `title`、`aiScreened`；旧通知标记为已筛。

## 签名

APK 为 debug 签名，适合个人覆盖升级；如需正式分发，请使用自己的 release keystore 重新签名。
