# 日迹手帐 / Nightbook（Public Edition）

一款本地优先的 Android 智能手帐与复盘助手：通知筛选与自动记账、截屏识图、手机使用统计、每日/阶段/工作表 AI 复盘、待办日历与多模型对话。

本分支（`edition/public-v0.5.2`）为基于 **`v0.5.2`** 完整省流内核重构的**大众公开并行版**：采用现代极简浅色/深色双主题设计，完全去除个人二次元风格与第三方版权素材，使用独立包名与全新正式签名，可与个人版同机并存。

- 应用名：**日迹手帐 / Nightbook**
- 包名：`com.nightbook.journal`
- 版本：`0.5.2`（`versionCode = 23`，Release Tag：`v0.5.2-public`），Room v9
- `minSdk 26` / `targetSdk 34`
- Kotlin + Jetpack Compose + Material 3 + Room + OkHttp

## 核心功能

- **五栏极简导航**：**看板、账本、复盘、助手、设置**。默认极简浅色主题，支持在「设置 → 外观与助手」中一键切换静谧深色主题，并提供三款极简矢量桌面图标（晨曦蓝 / 静谧灰 / 极简素白）。
- **智能复盘体系**：阶段性总结与全天总结独立开关（固定时刻、间隔、星期与跨午夜窗口），以及独立工作表复盘（本机解析 CSV / TSV / TXT / MD / XLSX 含 ZIP64）。内置 `v0.5.1.1` 四端防编号污染清洗与可折叠来源明细核查。
- **自动记账与待确认收件箱**：白名单通知捕获与跨渠道去重、截屏区域预览裁剪识图、一句话速记与 AI 复杂账单精算（区分实际支出、个人承担、待收垫付/报销核销与普通收入）。
- **待办与任务拆解**：支持日历浏览、自选日期、快速改期、复盘建议查重以及交互式 AI 任务拆解（支持级联删除子步骤）。
- **流式 AI 助手与双档案**：支持 SSE 流式输出与思考过程折叠、中断保留已生成内容、模型池切换、DeepSeek 余额与月预算、每日 API 用量账本与失败止血。用户可在设置页自由定制助手称谓、双档案与权重。
- **隐私与本地加密**：白名单通知本机脱敏并屏蔽验证码；API Key 经 Android Keystore `AES-256-GCM` 加密保存；JSON v2 备份包含业务数据、双档案与可移植配置（含主题设置），绝不导出任何 API Key。

## 构建

需要 JDK 17、Android SDK 34、Build Tools 34.0.0。在仓库根目录配置 `local.properties`（`sdk.dir` 及可选的 Release 签名配置）：

```bash
./gradlew --console=plain testDebugUnitTest lintDebug assembleRelease
```

## 发布产物

- GitHub Release：`v0.5.2-public`（独立于个人版 `v0.5.2`，不覆盖个人版文件，可直接覆盖升级 `v0.5.1.1-public`）
- 详细验证报告见 `docs/verification/v0.5.2-public.md`
