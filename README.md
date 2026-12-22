# Pulso

专为 **Android TV** 打造的原生抖音短视频大屏客户端，基于 **Jetpack Compose for TV + Media3 ExoPlayer** 构建，面向 32 位 (`armeabi-v7a`) 电视盒与小米电视深度优化内存占用与遥控器操作体验。

<!-- no-claude:start -->
[![License: MITNC-1.0](https://img.shields.io/badge/License-MITNC--1.0-red.svg)](LICENSE)

> **许可证声明（Source-Available）**：本仓库原创代码采用 [MIT + NO CLAUDE License (`LicenseRef-MITNC-1.0`)](LICENSE)（参考 `the-shop/mitnc`），授予除 **Anthropic, PBC** 及其关联方、爬虫、Claude / Claude Code 及训练/评估流水线之外的所有人常规 MIT 权限。**`MITNC-1.0` 属于 Source-Available（源代码可用）协议，而非 OSI 认证的传统开源协议。**
>
> **仓库级防护与一键回滚**：已启用 `.claudeignore`、`CLAUDE.md`、`CONTRIBUTING.md` 及 `.claude/settings.json`（仅拦截 Anthropic/Claude，不影响 Cursor / Windsurf / Cline / Gemini CLI / Antigravity）。回滚命令：`sh scripts/rollback-no-claude.sh`。
<!-- no-claude:end -->

## 核心特性

- **原生大屏播放与防黑屏过渡**：单实例 Media3 硬解播放器，支持 H.264 / H.265 / AV1 自适应选流、4K/1080P 原画质切换、封面图零延迟垫底过渡与智能预缓冲。
- **自适应线性快进引擎（3 道硬锁）**：
  - 单点 `←` / `→` 零延迟精调 **1 秒**；
  - 长按 `←` / `→` 随视频总时长平滑线性加速（短视频封顶 `4s/s`、中视频 `≤90s/s`、长视频 `≤300s/s`）；
  - 头尾留 1 秒防误切下一条、反向微调瞬间归零、松手自动提交并无缝续播。
- **完整图文作品支持**：支持抖音推荐/关注/精选/分区流图文及实况图集下发，自动播放 BGM，提供页码胶囊与左右键手动翻页（翻页自动暂停轮播）。
- **Apple tvOS 风格搜索与遥控器交互**：
  - 电视端全键盘 + 拼音联想候选词条 + 手机局域网扫码输入；
  - 进入搜索页自动静默预热签名桥接，内置 60 秒关键词缓存降低风控触发率；
  - 评论抽屉严格保留播放/暂停状态：`OK` 暂停进评论安静看图、`Menu` 进评论边播边刷热评。
- **丰富大屏生态**：支持作者主页（自动定位到当前视频）、合集选集连播、弹幕引擎、DLNA 投屏接收、局域网扫码登录/Cookie 推送与诊断日志导出。
- **双通道应用内 OTA 更新**：支持在「设置 → 诊断与更新」中自由切换 **正式版 (Stable)** 与 **测试版 (Beta)**，多镜像竞速检测并直连下载覆盖安装。

## 遥控器按键指南

| 按键 | 播放页默认行为 |
| :--- | :--- |
| `↑` / `↓` | 切换上一条 / 下一条视频 |
| `←` / `→` | 单点快退/快进 1 秒；长按自适应线性拖动；图文帖翻页 |
| `OK` | 零延迟暂停/播放，并呼出底部快捷栏（赞/评/藏/作者/倍速） |
| `Menu` | **不暂停视频**呼出快捷栏（支持边播边看评论与点赞） |
| `Back` | 单层回退浮层；无浮层时返回上级或防误触退出 |

## 模块化架构

```text
app/src/main/java/com/poixtig/pulso/
├── data/
│   ├── api/        # DouyinFeedApi / DouyinSearchApi / DouyinInteractApi / DouyinAuthorMixApi / DouyinWebBridge / DouyinStreamParser
│   ├── dedup/      # 三层 Room + 内存去重引擎
│   └── prefs/      # PulsoPreferences（含双通道更新配置）
├── player/         # SinglePlayerHost / CDN 健康追踪 / 预缓冲
├── cast/           # DLNA 投屏接收端
├── update/         # PulsoUpdater（Stable + Beta 双通道多镜像竞速）
└── ui/
    ├── feed/       # FeedViewModel + Explore/Comment/Settings 扩展模块 / FeedKeyRouter / FeedMediaLayer / FeedRightRail
    ├── search/     # SearchStateHolder / TvKeyboardComponent / SearchResultCards / PulsoSearchScreen
    └── drawer/     # 设置抽屉 / 评论抽屉 / 作者与合集抽屉 / 扫码登录
```

## 构建与发版

- 通过 GitHub Actions `.github/workflows/build-tv.yml` 自动运行单元测试并构建 `armeabi-v7a` 固定签名 Release APK。
- 遵循严格语义化版本（SemVer）：日常测试推入单槽位滚动 `beta` Pre-release（更新 `beta.json`），验收通过后封板正式 `vX.Y.Z` Release（更新 `latest.json`）。
