# 《彻夜手帐》v0.3.9.1 工程与会话归档

- 归档时间：2026-11-28
- 应用包名：`com.nazuna.nightbook`
- 版本：`versionName 0.3.9.1` / `versionCode 10`
- 最终 APK：`02_APK/Nightbook-v0.3.9.1-debug.apk`
- 会话：`session-01fa2c28-a070-4d30-8476-d6baf6834f71`

## 目录

| 目录 | 内容 |
|---|---|
| `app/` 等源码目录 | 完整 Gradle 工程源码、资源、Room schema 1–4；已排除 `build/`、`.gradle/`、`local.properties` |
| `artifacts/apk` | v0.3.9.1 成品 APK；`History/` 保留 10 个历史版本；附 APK 清单与 SHA256 |
| `docs/session` | 本次会话的可读 Markdown、完整解压 JSONL、原始 zstd、会话统计 |
| `docs/verification` | lint、最终构建日志、验收记录 |
| `SHA256SUMS.txt` | 本包内全部文件的校验值（不包含自身） |

## 本次版本要点

- 每日复盘、阶段复盘、双周复盘使用“首句人设问候 + 固定机械四段格式”：复盘范围 / 数据概览 / 事实明细 / 分析与结论。
- 通知日志接入 AI 消息筛选：先逐条评估，再由应用按保守门槛删除高置信度的 CASUAL / AD / SPAM；工作、账单、安全、生活、系统与不确定内容保留。
- 筛选只删除 `notif_logs` 通知日志，不删除账单、待办、复盘。
- Room 升到 v4：通知日志新增 `title` 与 `aiScreened`；v3→v4 迁移已验证。升级前的通知标记为已筛，不追溯删除。
- 自动筛选在通知到达后批量触发，并在日/阶段/自动总结前补筛；设置页可关闭或手动“立即筛选”。

## 已知边界

1. 最后一次真机检查时，手机系统仍显示“通知监听未连接”；通知筛选依赖监听已连接。需先按设置页的“强修复监听 / 系统通知使用权”处理，否则没有新通知可筛。
2. 本轮没有用真实模型跑一轮消息分类；代码、Room 迁移、APK 构建和 lint 已闭环，分类效果需在已配置 API Key 的真机上验证。
3. 会话可读稿省略了系统提示、内部推理、审批和任务事件；这些在 `session.v4.jsonl` 完整保留。可读稿的工具输出超长部分截断。
4. 会话记录包含本机路径、手机操作、个人通知/账单等内容；请勿公开分享。未包含 `~/.dsh/.credentials.yaml`、Android SDK/JDK 构建工具或应用私有数据。

## 构建

工程未附带 JDK/SDK/Gradle 缓存。原始构建环境：

```text
JDK: /root/workspace/.nightbook-tools/jdk/zulu17.70.201-ca-jdk17.0.21.1-linux_aarch64
SDK: /root/workspace/.nightbook-tools/sdk
Gradle cache: /root/workspace/.nightbook-tools/cache
AAPT2: /root/workspace/.nightbook-tools/aapt2
```

在工程根目录执行：

```bash
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
./gradlew \
  -Pandroid.aapt2FromMavenOverride=/path/to/aapt2 \
  --console=plain --offline --max-workers=2 \
  assembleDebug lintDebug
```

首次构建前把 `local.properties.example` 复制为 `local.properties`，填写本机 `sdk.dir`。

## 证据链

- 构建与 lint：`04_Verification/build-v0.3.9.1.log`、`04_Verification/lint-results-debug.txt`
- 验收：`04_Verification/验收记录.md`
- 会话：`03_Session/会话记录.md`、`03_Session/会话统计.md`
- 原始事件：`03_Session/session.v4.jsonl`、`03_Session/session.v4.jsonl.zstd`
- APK：`02_APK/APK清单与SHA256.md`
