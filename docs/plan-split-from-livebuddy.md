# 计划：从 LiveBuddy 拆出 SubtitleHud（独立仓库）

状态：已完成（2026-11-30）。第 8 节四项都按建议；第一批（第 6 节第 1 步）CI 包 v0.1.0-ci1 通过，真机验收通过，已发布 v0.1.0（run #2，tag 指向 `efb03ca`）。「打开方式 / 分享到」（第 8 节第 4 项）留作下一轮。LiveBuddy 那边已经做完（第 0 节）。

## 0. 背景

- 字幕播放器原来是 LiveBuddy（仓库 FaQxD233/live-subtitle-android，本地 `E:\testcode1\gemini-livetranslate\livebuddy-android`）里的功能，从没发布过。它最后的状态是那个仓库的提交 `48821c2`，即 v0.1.9-ci10，2026-11-30 真机验收完成。
- 决定拆成独立 App：名字 SubtitleHud（各语言都叫这个，不翻译）；applicationId 和包名 `com.faqxd.subhud`；仓库 FaQxD233/SubtitleHud，本地就是这个目录；版本号和 Release 都和 LiveBuddy 分开。
- LiveBuddy 已恢复到 `ba4172e` 的状态（v0.1.8 加上 SRT / TXT 导出和无损的字幕记录，不含任何播放器代码），并发布 v0.1.9，见第 10 节。
- `docs/` 里的 plan-mediasession-sync.md、plan-player-sync-ui.md 是播放器在 LiveBuddy 里开发时的计划，从那边搬过来，里面的文件路径都是当时 LiveBuddy 仓库里的。

## 1. 目标与范围

**目标**

1. 把 `48821c2` 里的播放器做成独立的单模块 Android App，功能和 ci10 一样。
2. 不申请联网和录音权限。
3. 有自己的启动页和设置，不再依赖 LiveBuddy 的主界面和设置。
4. 有自己的 CI 和 Release。

**验收标准**

- CI：单元测试全过；release APK 通过 `apksigner verify`；APK 的权限里没有 `INTERNET` 和 `RECORD_AUDIO`（CI 自动检查，有就失败）。
- 真机：打开文件、悬浮窗授权、跟随视频、对齐记住、拖动等待、A− / A+、通知栏按钮都和 ci10 一样；启动页能调背景不透明度，正在播放时马上生效；和 LiveBuddy 同时开着时两边都正常。

**不做**

- 「打开方式 / 分享到」直接打开字幕文件（第 8 节第 4 项）。
- 播放 LiveBuddy 的字幕记录：那是 LiveBuddy 的数据，两个 App 之间不通。要用的话，在 LiveBuddy 里「导出… → 另存为」成 SRT 再打开。
- 搬 git 历史：导入提交里写明来源提交号，历史留在 live-subtitle-android。
- 迁移你手机上 ci 包攒下的播放器数据（字号、位置、续播位置、对齐值、拖动等待样本）：新 App 重新攒，B 站拖两次就重新学会等待。

## 2. 已核实的事实

| 事实 | 依据 |
|---|---|
| 播放器对 LiveBuddy 的依赖只有：`AppSettings`（自己的设置项，借用背景不透明度）、`MainActivity`（选文件、读文件、开始播放；点通知回到它）、`LiveTranslateService`（两者互斥）、`TranscriptsActivity` 和 `TranscriptStore`（播放字幕记录、给正在播放的记录留位置）、`OverlayWindow`（悬浮窗底层）、`SubtitleCue`（字幕条） | `48821c2` 各文件的 import |
| 播放器调 `setClickThrough` 时不传 anchor，`OverlayWindow` 里的解锁按钮（及其图标、文字）播放器用不到 | `48821c2` 的 `SubtitlePlayerOverlay.kt:470` |
| 播放器不用 OkHttp；协程和 `lifecycleScope` 只有 `MainActivity` 读文件时用 | 各文件的 import |
| 悬浮窗用服务的 Context inflate，控件样式跟着应用主题走：主题要照搬 LiveBuddy 的 `Theme.LiveBuddy`，外观才不变 | `View.inflate(context, …)` |
| CI 靠 `-Pandroid.injected.signing.*` 签名，不需要签名块：live-subtitle-android 的 39b9ac3 修签名块之前，那个块是坏的，release 包照样签了名。新仓库要有同名的 4 个 secret：`ANDROID_KEYSTORE_BASE64`、`ANDROID_KEYSTORE_PASSWORD`、`ANDROID_KEY_ALIAS`、`ANDROID_KEY_PASSWORD`，用 SubtitleHud 自己新生成的 key（第 6 节第 0 步）；没有的话工作流只出 debug 包，不建 Release | 39b9ac3 的提交说明；工作流 |
| 版本号来自 CI 的 `VERSION_NAME`、`VERSION_CODE`（运行序号 + 1）。新仓库的运行序号从 1 开始，对新的 applicationId 没有影响 | 工作流、`app/build.gradle.kts` |

## 3. 方案

### 3.1 项目结构

单模块，和 LiveBuddy 一样：

```
subtitlehud-android/
├── app/                                    namespace 和 applicationId：com.faqxd.subhud
├── gradle/wrapper/gradle-wrapper.properties   照抄（Gradle 8.7）
├── build.gradle.kts、gradle.properties、.gitignore   照抄
├── settings.gradle.kts                     rootProject.name = "SubtitleHud"
├── .github/workflows/build-android.yml
├── README.md、CLAUDE.md、AGENTS.md
└── docs/
```

### 3.2 代码（从 48821c2 导入）

| live-subtitle-android@48821c2 | SubtitleHud |
|---|---|
| `app/src/main/java/com/faqxd/livesub/android/player/` 下全部 10 个文件 | `app/src/main/java/com/faqxd/subhud/player/` |
| `…/livesub/android/subtitle/` 下除 `SrtWriter.kt` 外的 7 个文件 | `…/subhud/subtitle/` |
| `…/livesub/android/service/OverlayWindow.kt` | `…/subhud/overlay/OverlayWindow.kt` |
| `app/src/test/…/player/IsolatedDoubleTapTest.kt`，`…/subtitle/` 下除 `SrtWriterTest.kt` 外的 6 个测试 | `app/src/test/java/com/faqxd/subhud/…` 对应位置 |

包名替换：`com.faqxd.livesub.android.player` → `com.faqxd.subhud.player`，`com.faqxd.livesub.android.subtitle` → `com.faqxd.subhud.subtitle`，`com.faqxd.livesub.android.service.OverlayWindow` → `com.faqxd.subhud.overlay.OverlayWindow`，`com.faqxd.livesub.android.R` → `com.faqxd.subhud.R`；`SubtitlePlayerService` 里 Intent action 的前缀也改成 `com.faqxd.subhud.`。

新加：`com.faqxd.subhud.MainActivity`（启动页，3.5）、`com.faqxd.subhud.player.PlayerSettings`（3.4）。

导入后要改的：

- `SubtitlePlayerService`：删和实时翻译互斥的那段和提示；`play()` 去掉 `record` 参数，删 `playingRecord()`；点通知打开新的 `MainActivity`；通知图标换成自己的；类注释里互斥的说法删掉；`AppSettings` 换成 `PlayerSettings`。
- `SubtitlePlayback`：删 `record`。
- `SubtitlePlayerOverlay`、`VideoFollower`、`MediaSessionProbe`、`SubtitlePositions`：`AppSettings` 换成 `PlayerSettings`。
- `OverlayWindow`：删解锁按钮（`setClickThrough` 的 anchor 和 onUnlock 参数、`showUnlockButton`、`removeUnlockButton` 和相关字段），删完就不再用 `R`；类注释改成只讲播放器自己的两个窗。

### 3.3 资源

从 48821c2 的 `app/src/main/res/` 只拷下面这些（有中文的连 `values-zh` 一起）：

- 颜色（17 个）：accent、accent_bright、accent_pressed、text_primary_light、text_secondary_light、card_dark、card_dark_dim、hud_bg_bottom、hud_border、hud_btn_bg、hud_btn_bg_hover、hud_btn_bg_pressed、hud_text_primary、hud_text_secondary、status_idle、status_connecting、status_connected。
- 图形（13 个）：overlay_btn_primary、overlay_btn_secondary、overlay_card_bg、overlay_dot_bg、subtitle_box_bg、status_dot、ic_more_vert、ic_overlay_minimize、ic_overlay_close、ic_player_next、ic_player_pause、ic_player_play、ic_player_previous。
- 布局：overlay_subtitle_controls、overlay_subtitle_text。
- 样式：SubtitleText、SubtitleControl；主题 `Theme.LiveBuddy` 改名 `Theme.SubtitleHud`，内容不变。
- 文字：61 条 `player_*` 里除 player_choose_stream、player_stopped_live 以外的 59 条；pause、stop、overlay_close、overlay_expand、overlay_minimize、err_no_overlay_perm、perm_overlay_rationale、bg_opacity。
- `xml/locales_config.xml`。

新加：`app_name` = SubtitleHud（只写在 `values/` 里，标 `translatable="false"`）；启动页的文字；启动图标和通知图标（第 8 节第 2 项）。

这份清单是按 Kotlin 的 `R.x.y`、XML 的 `@x/y` 和资源之间的互相引用统计出来的；如果漏了哪个，CI 的资源链接会报错。

### 3.4 设置（`PlayerSettings`）

- prefs 文件 `subhud_settings`，键名沿用：字号、字幕（竖屏、横屏）和控制栏的位置、首次提示、跟随开关、报过 seek 的 App、拖动等待样本；`SubtitlePositions` 也存在这里。
- 背景不透明度：以前借用 LiveBuddy 设置里的值，现在自己存一份，默认 0.6，在启动页调。
- 只写悬浮窗位置那几个键的写法（原 `AppSettings.saveWindowGeometry`）、`load()` 和各个读写函数都从 `AppSettings` 原样搬过来；实时翻译的设置项一个都不要。

### 3.5 启动页（`MainActivity`）

- App 名和一句说明（「把字幕文件叠在 YouTube、B 站等视频 App 上」）。
- 「打开字幕文件」按钮：LiveBuddy `MainActivity` 里选文件、读文件、报错和开始播放的代码原样搬过来；回到前台时调 `resumeIfPermitted`，授权悬浮窗后接着播。
- 「背景不透明度」滑条（0–100%）：改了立刻存，正在播放的字幕和控制栏通过已有的 prefs 监听马上变。
- 字号、跟随开关、诊断照旧在控制栏的 ⋮ 里；通知使用权照旧在控制栏的说明面板里引导。
- `singleTask`，点通知回到这里。

plan-player-sync-ui.md 第 5 节第 4 项（主界面给播放器单独一块）由这个页面取代；第 5–7 项照旧留着以后做。

### 3.6 清单和权限

- 权限：`SYSTEM_ALERT_WINDOW`、`FOREGROUND_SERVICE`、`FOREGROUND_SERVICE_SPECIAL_USE`、`POST_NOTIFICATIONS`。没有 `INTERNET`、`RECORD_AUDIO`、`ACCESS_NETWORK_STATE`。
- `<queries>`（有启动器入口的 App）、`SubtitlePlayerService`（specialUse 和它的说明属性）、`MediaListenerService`（通知监听）照搬 LiveBuddy 清单里的写法。
- `allowBackup="false"`、`localeConfig`、主题 `Theme.SubtitleHud`。namespace 就是包名的根，类名可以写相对的（如 `.player.SubtitlePlayerService`）。

### 3.7 构建和 CI

- `app/build.gradle.kts` 照 LiveBuddy 的改：namespace 和 applicationId；依赖 core-ktx、appcompat、activity-ktx、lifecycle-runtime-ktx、material、coroutines，测试用 junit；不要 OkHttp、lifecycle-service、constraintlayout；不开 viewBinding；不要签名块（第 2 节）；版本号照旧读环境变量。`proguard-rules.pro` 只留注释。
- 工作流照 48821c2 的 `build-android.yml` 改：
  - 保留打包前跑单元测试（第 8 节第 3 项）。
  - 新增一步：用 `apkanalyzer manifest permissions`（和 `sdkmanager` 在同一个 cmdline-tools 目录里）读 APK 的权限，有 `INTERNET` 或 `RECORD_AUDIO` 就失败。
  - APK 改名为 `subtitlehud-<版本>.apk`；产物名和 Release 标题改成 SubtitleHud。
  - 版本号输入的示例改成 `v0.1.0`。

### 3.8 文档

- `README.md`：用途；权限（为什么要通知使用权、不读通知内容、受限设置）；用法（LiveBuddy README 里「字幕播放」一节搬过来，去掉字幕记录、和实时翻译互斥、「设置里的背景不透明度」这些说法）；格式与编码；已知限制（跟随视频靠 App 自己的上报、蓝牙耳机延迟、识别不了的编码，再加上「视频暂停时别的 App 开始播放会把跟随抢走」，见 plan-mediasession-sync.md 第 8 节）；编译（只靠 CI）。
- `CLAUDE.md`、`AGENTS.md` 已建好：Git 约定、只靠 CI 编译。

## 4. 设计取舍

4.1 **改包名**。所有文件都要拷进新项目，顺手改成 `com.faqxd.subhud` 花不了多少；namespace 和包名一致，清单也能写相对类名。

4.2 **复制而不共享**。两个仓库各自独立，没法共用模块。LiveBuddy 回到 ba4172e 后不再用 `OverlayWindow`，它整个归 SubtitleHud；两边各有一份的只有 7 行的 `SubtitleCue`，以及一些颜色和背景资源，以后各改各的。

4.3 **不再互斥**。两个 App 是两个进程，服务都没导出，互相停不了；同时开着就是屏幕上两个悬浮窗，各关各的。

4.4 **版本和 Release 各自独立**。SubtitleHud 从 v0.1.0 开始（第 8 节第 1 项），tag 不用加前缀。

## 5. 改动清单（都在本仓库）

| 文件 | 来源和改动 |
|---|---|
| `settings.gradle.kts`、`build.gradle.kts`、`gradle.properties`、`.gitignore`、`gradle/wrapper/gradle-wrapper.properties` | 照抄 LiveBuddy；`rootProject.name` 改成 SubtitleHud |
| `app/build.gradle.kts`、`app/proguard-rules.pro` | 3.7 |
| `app/src/main/AndroidManifest.xml` | 3.6 |
| `app/src/main/java/com/faqxd/subhud/player/`、`subtitle/`、`overlay/` | 3.2 导入并修改 |
| `app/src/main/java/com/faqxd/subhud/MainActivity.kt`、`player/PlayerSettings.kt`、`res/layout/activity_main.xml` | 新加，3.4、3.5 |
| `app/src/main/res/` | 3.3；启动图标、通知图标 |
| `app/src/test/java/com/faqxd/subhud/` | 3.2 导入的 7 个测试 |
| `.github/workflows/build-android.yml` | 3.7 |
| `README.md` | 3.8 |

## 6. 步骤

0. **你先做**：生成 SubtitleHud 自己的签名 key，把 4 个签名 secret（第 2 节）加到 SubtitleHud 仓库。LiveBuddy 那把 key 的密码已经忘了；SubtitleHud 是从没发布过的新 App，也不需要用同一把。在 PowerShell 里依次运行（密码只在 keytool 和 gh 的提示里输入，不写进任何文件）：

   ```powershell
   mkdir E:\testcode1\keys
   keytool -genkeypair -keystore E:\testcode1\keys\subtitlehud.keystore -storetype PKCS12 -alias subtitlehud -keyalg RSA -keysize 4096 -validity 10000 -dname "CN=SubtitleHud"
   [Convert]::ToBase64String([IO.File]::ReadAllBytes("E:\testcode1\keys\subtitlehud.keystore")) | gh secret set ANDROID_KEYSTORE_BASE64 --repo FaQxD233/SubtitleHud
   gh secret set ANDROID_KEY_ALIAS --repo FaQxD233/SubtitleHud --body subtitlehud
   gh secret set ANDROID_KEYSTORE_PASSWORD --repo FaQxD233/SubtitleHud
   gh secret set ANDROID_KEY_PASSWORD --repo FaQxD233/SubtitleHud
   gh secret list --repo FaQxD233/SubtitleHud
   ```

   PKCS12 的 key 密码就是 keystore 密码，后两个 secret 填同一个。`E:\testcode1\keys` 不在任何仓库里。keystore 文件和密码都要备份（比如密码管理器加一份文件副本）：发布以后丢了它们，新版就没法覆盖安装旧版。
1. **第一批**（3 个提交，一起推，跑一次 CI，版本号 `v0.1.0-ci1`，不建 Release）：
   1. 导入：按 3.2–3.7 拷代码、测试、资源、Gradle 文件和工作流，改包名，做 3.2 列的修改，加 `PlayerSettings` 和启动页。提交说明里写明来源 `live-subtitle-android@48821c2`。
   2. 启动图标和通知图标。
   3. README。

   读 48821c2 的文件：`git -C E:/testcode1/gemini-livetranslate/livebuddy-android show 48821c2:<路径>`。LiveBuddy 恢复到 ba4172e 用的是一个新提交，没有改写历史，48821c2 一直在。
2. **真机验收**（第 7 节）。
3. **发 v0.1.0**：跑工作流建 Release，再换上手写的发布说明。发版前先问你。

## 7. 测试

**CI**

- 7 个单元测试全部通过。
- release APK 通过 `apksigner verify`。
- APK 的权限里没有 `INTERNET`、`RECORD_AUDIO`。

**真机**

- 桌面上的图标和名字能和 LiveBuddy 分开。
- 第一次打开文件 → 悬浮窗授权 → 回来接着播；Android 13+ 请求通知权限。
- 点状态胶囊 → 说明 → 去开启通知使用权（侧载要走「允许受限设置」）→ 跟随 YouTube、B 站：播放、暂停、拖动、倍速、广告、换视频。
- 手动对齐：▶、上一句 / 下一句、±0.5、倍速、收起后双击、熄屏暂停。
- A− / A+；启动页的不透明度滑条改了，正在播放的字幕和控制栏马上变。
- 关掉再打开同一个文件，从上次的位置和对齐继续；B 站拖两次以后，拖动等待重新生效。
- 通知栏的播放 / 暂停、控制栏、停止；点通知回到启动页。
- 和 LiveBuddy 同时开着：实时翻译的悬浮窗和字幕都在，各自能关。

## 8. 风险与需要你决定的事

**风险**

- 改包名漏了一处就编译不过：CI 兜底，改完 grep 一遍 `livesub`。
- 资源少拷了一个，CI 的资源链接会报错；多拷了的没人引用，资源压缩会去掉。
- 删解锁按钮改的是 `OverlayWindow` 的公共函数：播放器从来没传过 anchor，行为不变；CI 和真机的点击穿透检查兜底。
- 没加 secret 就跑 CI：只出 debug 包（包名带 `.debug`，可以和正式版共存），不能建 Release。
- 新 App 要重新授权悬浮窗和通知使用权，侧载还要再走一次「允许受限设置」；你手机上攒的播放器数据不带过去（第 1 节）。
- 依赖库在清单合并时带进别的权限：CI 的权限检查兜底。

**需要你决定**

1. **首个版本号**：v0.1.0（开发包用 `v0.1.0-ciN`）？
2. **图标**：新图形「屏幕加两行字幕」，底色用 HUD 卡片的深色 `#1E2530`，和 LiveBuddy 的青色 `#5A8F9E` 区分开；通知栏用同一图形的单色版（建议）？
3. **打包前跑单元测试**：LiveBuddy 那边你不要了；SubtitleHud 建议保留，字幕解析、编码识别、时钟、拖动等待这些测试是播放器主要的保护。
4. **「打开方式 / 分享到」**：在文件管理器或微信里点 .srt 直接用 SubtitleHud 打开。建议这次做完以后单独做一轮。

## 9. 修订记录

- 2026-11-30：起草，替代之前在 LiveBuddy 仓库里写的同仓库拆分方案。
- 2026-11-30：确认，第 8 节四项都按建议；实现第一批（第 6 节第 1 步），待真机验收。
- 2026-11-30：真机验收通过；发布 v0.1.0（run #2，tag 指向 `efb03ca`，即验收用的 v0.1.0-ci1 那个提交），换上手写的发布说明。

## 10. LiveBuddy 那边已经做的

- 提交 `ccde9cc`（2026-11-30）：恢复到 ba4172e 的状态。`app/` 和工作流与 ba4172e 完全一致（不带打包前跑单元测试，也不带改短的英文点击穿透提示），删掉 `docs/`，README 去掉播放器部分。
- 发布 v0.1.9（2026-11-30，run #55，tag 指向 `ccde9cc`）：https://github.com/FaQxD233/live-subtitle-android/releases/tag/v0.1.9 。正文目前只有自动生成的 Full Changelog 链接。
