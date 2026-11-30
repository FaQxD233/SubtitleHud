# AGENTS.md

本文件记录在本仓库内工作时必须遵守的项目约定。

## Git 工作流

- 所有提交直接提交到 `main` 分支。
- 不新建分支，不发起 Pull Request。

## 构建与验证

- 不在本机安装 Android SDK、Gradle 等构建环境，也不在本机编译或跑测试；编译和测试只用 GitHub Actions 的 `Build Android` 工作流。
- 商定的改动做完后，直接推到 `main` 并手动触发工作流（开发包版本号用 `v0.1.0-ciN`，不勾「创建 GitHub Release」），不用先问。
- 发正式 Release 前先问。

## 来源

- 本 App 从 LiveBuddy（FaQxD233/live-subtitle-android）的提交 `48821c2` 拆出来，拆分计划见 `docs/plan-split-from-livebuddy.md`。
