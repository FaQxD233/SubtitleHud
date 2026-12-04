# 计划：启动页改版

状态：已确认（2026-12-05）。第 1–3 批一次做完，CI 包 v0.1.0-ci3，待真机验收；第 4 批（打开方式 / 分享到）不做。第 8 节第 1、2、4、5 项按建议。

## 1. 目标与范围

现在的启动页只有标题、一句说明、「打开字幕文件」和一个背景不透明度滑条（`activity_main.xml`）。正在播放什么、权限开了没有、打开过哪些字幕，在这里都看不到；字号只能在控制栏的 ⋮ 里调，调的时候也看不到效果。

**目标**

1. 正在播放时，启动页能看到播的是什么、什么状态，能停止、能叫出控制栏。
2. 打开过的字幕列成「最近打开」，点一下接着播，重启手机后也能打开。
3. 字号和背景不透明度放在一起调，旁边有和悬浮字幕画法一样的预览。
4. 三项权限（悬浮窗、通知、通知使用权）一眼看出开没开，没开的能直接去开。
5. 跟随系统的深色模式；页面延伸到状态栏和导航栏下面（全面屏），为以后 targetSdk 升到 35 做准备。悬浮窗的样子不变。

**验收标准**

- CI：单元测试全过（含新加的），release 包签名校验和权限检查照旧通过。
- 真机：第 7 节逐项通过；浅色、深色模式下启动页都正常，悬浮窗和改版前一样。

**不做**

- Compose：页面不大，XML 加 Material 组件够用，不加新依赖（第 4 节第 1 项）。
- 正在播放卡片上的实时进度（第 3.2 节）。
- 启动页上的「跟随视频」开关：照旧在控制栏的 ⋮ 里。
- 更多字幕样式（黄字、描边粗细、阴影代替底框）：见第 8 节第 4 项。
- 把以前的续播记录搬进最近列表：`SubtitlePositions` 只记了 URI，没有文件名，列表从这一版开始攒。
- targetSdk 升到 35：这次只先把全面屏做好。
- 「打开方式 / 分享到」（原第 4 批，第 8 节第 3 项）：这轮不做。

plan-player-sync-ui.md 第 5 节第 4 项（主界面给播放器单独一块）由这份计划接着做；plan-split-from-livebuddy.md 第 8 节第 4 项（打开方式 / 分享到）仍留着以后做。

## 2. 已核实的事实

| 事实 | 依据 |
|---|---|
| 悬浮窗用服务的 Context inflate。Service 的 Context 不带清单里 `<application android:theme>`，`getTheme()` 回落到系统默认主题（targetSdk 24+ 是 `Theme.DeviceDefault.Light.DarkActionBar`），所以应用主题换成 DayNight 不影响悬浮窗。plan-split-from-livebuddy.md 第 2 节说「控件样式跟着应用主题走」，那条不对 | `SubtitlePlayerOverlay` 里的 `View.inflate(context, …)`；AOSP 的 `Service.createServiceBaseContext` → `ContextImpl.createAppContext` 不设主题，`ContextImpl.getTheme()` 用 `Resources.selectDefaultTheme(0, targetSdk)` |
| 启动页的文字颜色写死成浅色（`text_primary_light`、`text_secondary_light`），状态栏写死成白底黑字 | `activity_main.xml`、`themes.xml` |
| `SubtitlePositions` 按 URI 字符串记续播位置和对齐，最多 20 条，没有文件名；只播了不到 10 秒、播完、对齐为 0 的会被忘掉 | `SubtitlePositions.kt`、`SubtitlePlayerService.savePosition` |
| 现在没有任何地方调 `takePersistableUriPermission`：文件选择器给的读权限只在这次进程里有效，重启后同一个 URI 读不了 | 全仓库 grep |
| 服务的播放 / 暂停 / 跟随状态一变，都会走 `updateNotification()` 或 `updateFollowUi()`；胶囊上的文字在 `updateFollowUi()` 里算出来 | `SubtitlePlayerService.kt` |
| 服务已经有 `ACTION_CONTROLS`（叫出控制栏）和 `ACTION_STOP`，现在是 private 常量，只给通知栏用 | `SubtitlePlayerService.kt` |
| `SubtitlePlayback` 是进程内的单例，启动页和服务本来就通过它传数据 | `SubtitlePlayback.kt` |
| 字号范围 12–40sp，默认 20，A− / A+ 每次 ±2 | `PlayerSettings.kt`、`SubtitlePlayerOverlay.FONT_STEP_SP` |
| Material 1.12 的 `Slider`：`android:valueFrom`、`valueTo`、`stepSize`、`addOnChangeListener { slider, value, fromUser -> }`、`setLabelFormatter`、`app:tickVisible` | Material 1.12.0 的 Slider 文档 |
| `enableEdgeToEdge()` 在项目用的 activity-ktx 1.9.0 里已有；`repeatOnLifecycle` 在 lifecycle-runtime-ktx 2.8.2 里已有 | 依赖版本，androidx 源码 |
| `MainActivity` 是 `singleTask`，点通知回到它 | `AndroidManifest.xml`、`buildNotification()` |

## 3. 方案

### 3.1 页面结构

从上到下，每块一张卡片（`MaterialCardView`，material 1.12 自带）：

```
SubtitleHud
把字幕文件叠在 YouTube、B 站等视频 App 上

┌ 正在播放 ────────────────────────────┐   只在播放器开着时出现
│ 某部电影.zh                            │
│ ● 播放中 · 跟随 哔哩哔哩                │
│              [显示控制栏]  [停止]       │
└──────────────────────────────────────┘

[        打开字幕文件        ]

┌ 最近打开 ────────────────────────────┐
│ 某部电影.zh                         ✕ │
│ 上次停在 12:34 · 对齐：字幕提前 1.5 秒  │
│ 另一部.en                           ✕ │
│ 从头开始                               │
└──────────────────────────────────────┘

┌ 字幕样式 ────────────────────────────┐
│ ┌──────────── 预览 ────────────┐     │
│ │   （深色渐变，像一帧视频）      │     │
│ │      这是一句字幕示例          │     │
│ └──────────────────────────────┘     │
│ 字号                            20    │
│ ────────●──────────                  │
│ 背景不透明度                     60%   │
│ ─────────────●─────                  │
│ 控制栏和小圆点最淡 50%                 │
└──────────────────────────────────────┘

┌ 权限 ────────────────────────────────┐
│ ✓ 显示在其他应用上层    必需            │
│ ✓ 通知                 通知栏按钮要用   │
│ ! 通知使用权            跟随视频要用 [去开启] │
└──────────────────────────────────────┘
```

### 3.2 正在播放

- 卡片只在播放器开着时出现：文件名；一行状态「播放中 / 已暂停 · 胶囊上的文字」（如「跟随 哔哩哔哩」「手动」「等视频」），前面的圆点颜色和胶囊一样；按钮「显示控制栏」「停止」。
- 状态从哪来：`SubtitlePlayback` 加一个 `StateFlow<Status?>`（文件名、是否在播、胶囊文字、圆点颜色）。服务在 `updateNotification()` 和 `updateFollowUi()` 里更新，`onDestroy` 清成 null；启动页用 `repeatOnLifecycle(STARTED)` 收集。同一个进程，不用绑定服务，也不用广播。
- 按钮：服务的 companion 里加 `showControls(context)`、`stop(context)`，发已有的 `ACTION_CONTROLS`、`ACTION_STOP`。
- **回到启动页时收起控制栏**（第 8 节第 1 项）：悬浮窗在启动页上面；控制栏展开时，字幕那一整行还会挡住下面的点击。建议启动页 `onResume` 时让服务把控制栏收成小圆点（新加 `ACTION_FOLD`），字幕随之变成可穿透，页面就都能点。点「显示控制栏」再展开。
- 不显示实时进度：服务只在控制栏展开时每 250ms 刷新一次进度，启动页要的话得另起计时；看文件名和状态就够了。

### 3.3 最近打开

- 新加 `RecentSubtitles`（存在 prefs `subhud_settings` 的一个 JSON 键里，最多 20 条）：key（URI 字符串，和 `SubtitlePositions` 用的一样）和文件名，按最近打开的顺序存。文件读成功、开始播放时记一条，排到最前。
- 每条两行：文件名；「上次停在 12:34 · 对齐：字幕提前 1.5 秒」「对齐：字幕推后 0.5 秒」或「从头开始」（读 `SubtitlePositions.get`）。点一条就重新读这个 URI 并播放，走和「打开字幕文件」一样的 `playSubtitleFile`。右边的 ✕ 把它从列表删掉（第 8 节第 2 项）。
- **持久授权**：从文件选择器（`OpenDocument`）选的文件，开始播放前调 `takePersistableUriPermission(uri, FLAG_GRANT_READ_URI_PERMISSION)`，重启手机后还能打开。被挤出列表或手动删掉的，调 `releasePersistableUriPermission`，所以持有的授权最多 20 个（系统对每个 App 能持有的授权数有上限）。有的文件提供方不给持久授权，这时 `takePersistableUriPermission` 抛 `SecurityException`：照样播放，只是不进列表。
- 打不开时（文件删了、挪了、授权没了）：提示「找不到这个文件了，请重新选择」，从列表删掉。
- 列表空时显示一行灰字「打开过的字幕会列在这里」。
- 最多 20 行，不用 RecyclerView，在 `LinearLayout` 里按需加行（行布局 `item_recent_subtitle.xml`）。
- 列表逻辑（去重、排到最前、截到 20、算出挤掉了哪几条）写成不依赖 Android 的函数，加单元测试。

### 3.4 字幕样式和预览

- **预览**：一块 16:9 的深色渐变（像一帧视频），中下方一句示例字幕（「这是一句字幕示例」/ "This is how subtitles look"），画法和悬浮字幕完全一样：描边层、填充层、背景框。
- **共用画法，不另画一套**：把 `overlay_subtitle_text.xml` 里的字幕框拆成 `subtitle_box.xml`，悬浮窗和预览都 `<include>` 它；把 `SubtitlePlayerOverlay` 里描边的设置和 `applyStyle` 里设字号、描边宽度、背景框不透明度的几行提成 `SubtitleStyle`（`SubtitleStyle(root).apply(字号, 不透明度)`），两边都用。预览和真字幕就不会走样。
- **字号**：Material `Slider`，12–40，步长 2（和 A− / A+ 一样），右边显示当前值。拖动时预览跟着变；改了马上存，正在播放的字幕通过现有的 prefs 监听马上变。⋮ 里的 A− / A+ 保留。
- **背景不透明度**：换成 Material `Slider`，0–100%，步长 5%（第 8 节第 5 项）；下面一行小字「控制栏和小圆点最淡 50%」。
- `Slider` 要求值正好落在步长上，否则会抛异常：设值前先按步长取整（以前存的 63% 显示成 65%，拖一下才存新值）。取整函数加单元测试。

### 3.5 权限

三行，每行：名称、用途、状态（✓ 已开启，或「去开启」按钮）。`onResume` 时刷新。

| 权限 | 用途 | 怎么查 | 「去开启」 |
|---|---|---|---|
| 显示在其他应用上层 | 必需 | `Settings.canDrawOverlays` | 打开 `ACTION_MANAGE_OVERLAY_PERMISSION` |
| 通知（只在 Android 13+ 显示） | 通知栏的按钮要用，不给也能播 | `NotificationManagerCompat.areNotificationsEnabled()` | 还能弹窗就请求 `POST_NOTIFICATIONS`，否则打开本 App 的通知设置 |
| 通知使用权 | 跟随视频 App 要用，可选 | `MediaListenerService.isGranted` | 先在卡片里展开说明（沿用 `player_access_why`、Android 13+ 的 `player_access_restricted`），再点一次打开设置（`MediaListenerService.openSettings`） |

现有流程不变：没授权时点「打开字幕文件」照样先去授权、回来接着播；控制栏里点胶囊照样在面板里说明。

### 3.6 深色模式和全面屏

- 应用主题换成 `Theme.Material3.DayNight.NoActionBar`；启动页的文字颜色改用主题属性（`?attr/colorOnSurface`、`?attr/colorOnSurfaceVariant`），去掉主题里写死的浅色文字和白色状态栏。`text_primary_light`、`text_secondary_light` 两个颜色留着（`ic_more_vert` 还在用）。
- **悬浮窗不跟着变**：悬浮窗用的是服务 Context 的系统默认主题，不是应用主题（第 2 节），不用另建悬浮窗主题。
- **配色**：只设 `colorPrimary` 的话，Material 3 其余的颜色（容器色、表面色、描边）会用它自带的紫色基线。所以按强调色配了一套浅色、一套深色（`values/colors.xml` 和 `values-night/colors.xml` 里的 `ui_*`），主题里的主色、容器色、表面色、描边都指向它们。卡片用描边样式（`Widget.Material3.CardView.Outlined`），滑条没拖到的那段轨道颜色才不会和卡片底色一样。
- **全面屏**：`onCreate` 里调 `enableEdgeToEdge()`，根布局按系统栏和挖孔的 insets 加内边距，内容不会画到状态栏、导航栏下面。

### 3.7 打开方式 / 分享到（原第 4 批，这轮不做）

- `MainActivity` 加 `ACTION_VIEW`、`ACTION_SEND` 的 intent-filter。MIME 类型先只写字幕相关的几种（`application/x-subrip`、`text/vtt`、`text/x-ssa` 等），各文件管理器和微信报的类型不一样，要真机试，不认的再补。不加 `*/*`、`text/plain`、`application/octet-stream`，免得所有文件的打开方式里都有 SubtitleHud。
- 已经开着时，新的 intent 从 `onNewIntent` 收（`singleTask`）。读取、报错、播放都走 `playSubtitleFile`。
- 这种 URI 多半拿不到持久授权：拿得到就进最近列表，拿不到就不进（下次也打不开）；续播位置照旧按 URI 记。

## 4. 设计取舍

4.1 **不用 Compose**。Compose 要加编译器插件和一批库，APK 也会大不少；四张卡片、两个滑条、一个最多 20 行的列表，XML 加 Material 组件写得完。

4.2 **状态用进程内的 StateFlow**。启动页和服务在同一个进程，`SubtitlePlayback` 本来就是两边传数据的地方；绑定服务、广播都比它重。

4.3 **最近列表和续播位置分开存**。`SubtitlePositions` 只留有位置或有对齐的条目，最近列表要留所有打开过的；两边用同一个 key 对上。

4.4 **预览和悬浮字幕共用布局和样式代码**。分开画的话，以后改了一边忘了另一边，预览就不准了。

4.5 **悬浮窗不跟深色模式**。悬浮窗是叠在视频上的深色 HUD，跟系统深浅模式没有关系；它本来就不用应用主题（第 2 节），深色模式只改启动页。

## 5. 改动清单

| 文件 | 改动 |
|---|---|
| `MainActivity.kt`、`res/layout/activity_main.xml` | 重写：3.1–3.5；全面屏 |
| `res/layout/item_recent_subtitle.xml` | 新加，最近列表的一行 |
| `res/layout/subtitle_box.xml`、`res/layout/overlay_subtitle_text.xml` | 新加共用字幕框；悬浮字幕改用 `<include>` |
| `res/drawable/preview_bg.xml`、`ic_perm_granted.xml`、`ic_perm_required.xml`、`ic_perm_optional.xml` | 新加：预览的渐变底；权限的 ✓ 和 ! 图标（颜色取主题属性） |
| `player/RecentSubtitle.kt`、`player/RecentSubtitles.kt`、`SliderSteps.kt` | 新加：最近列表的纯 Kotlin 逻辑和存储（3.3）；滑条取整（3.4） |
| `player/SubtitleStyle.kt` | 新加，3.4 |
| `player/SubtitlePlayback.kt` | 加播放状态的 `StateFlow` |
| `player/SubtitlePlayerService.kt` | 更新播放状态；`showControls`、`stop`、`fold` 三个入口和 `ACTION_FOLD` |
| `player/SubtitlePlayerOverlay.kt` | 用 `SubtitleStyle`；`secondsText` 挪到文件顶层，启动页也用 |
| `res/values/themes.xml`、`res/values/colors.xml`、`res/values-night/colors.xml` | 3.6 |
| `res/values/strings.xml`、`res/values-zh/strings.xml` | 新文字 |
| `app/src/test/java/com/faqxd/subhud/player/RecentSubtitleTest.kt`、`app/src/test/java/com/faqxd/subhud/SliderStepsTest.kt` | 列表逻辑、滑条取整的单元测试 |
| `README.md` | 启动页一节；用法第 7、8 条（字号、不透明度挪到启动页） |

## 6. 步骤

原定每批跑一次 CI、真机看过再做下一批；确认时改成第 1–3 批一次做完，跑一次 CI（`v0.1.0-ci3`，不建 Release）。

1. **外观和字幕样式**：DayNight、悬浮窗固定主题、全面屏、分卡片；两个 Material 滑条、字号、预览（含拆 `subtitle_box.xml` 和 `SubtitleStyle`）。
2. **正在播放和权限**：播放状态 `StateFlow`、正在播放卡片、回到启动页收起控制栏、权限卡片。
3. **最近打开**：`RecentSubtitles`、持久授权、列表和删除。
4. ~~打开方式 / 分享到~~：这轮不做（第 8 节第 3 项）。

全部做完、真机通过后发正式版（建议 v0.2.0），发之前先问你。

## 7. 测试

**CI**

- 现有单元测试全过；新加的最近列表逻辑（去重、排前、截断、挤掉的条目）和滑条取整测试通过。

**真机**

- 第 1 批：浅色、深色模式下启动页文字都看得清；状态栏、导航栏下面没有内容被挡（手势导航和三键导航各看一次）；深色模式下悬浮窗和改版前一样；拖字号滑条，预览马上变，正在播放的字幕也马上变；预览和悬浮字幕看着一样（同字号、同不透明度）；以前存过非 5% 整数倍不透明度的，打开不崩。
- 第 2 批：开着播放器时点通知回到启动页，看到正在播放卡片，控制栏已收成小圆点，页面上的按钮都能点；「显示控制栏」「停止」有效；播放 / 暂停、跟随状态变了，卡片跟着变；关掉悬浮窗权限、通知权限、通知使用权后回到启动页，对应的行变成「去开启」，点了能去开，开完回来变成 ✓。
- 第 3 批：打开两个文件，列表顺序对；看几分钟后关掉，列表里显示「上次停在 …」；重启手机后从列表打开；在文件管理器里删掉一个文件，再从列表点它，提示并消失；✕ 删除后那条消失（按第 8 节第 2 项，续播位置也跟着忘掉或保留）。

## 8. 风险与需要你决定的事

**风险**

- 悬浮窗用系统默认主题，按第 2 节不受 DayNight 影响；真机深色模式下还是对比一次。
- `Slider` 的值没落在步长上会崩：设值前取整，有单元测试。
- 同一个文件从文件选择器的不同入口选（「下载」和「内部存储 → Download」）URI 不同，在最近列表和续播里算两个。README 的已知限制里写了。
- 有的文件提供方（网盘、聊天 App 的临时文件）不给持久授权，这类文件进不了最近列表。
- 改了 `overlay_subtitle_text.xml` 和 `applyStyle`：悬浮字幕的显示（描边、换行、往上长）要在真机上重新看一遍。

**需要你决定**

1. **回到启动页时自动把控制栏收成小圆点**（建议），还是保持原样？
2. **最近列表里点 ✕**：同时忘掉这个字幕的续播位置和对齐（建议，删就删干净），还是只从列表里去掉？
3. **打开方式 / 分享到**：作为这一轮的第 4 批（建议），还是再往后放？
4. **更多字幕样式**（黄字、描边粗细、阴影代替底框）：这轮不做，先把预览做出来（建议），以后加的时候预览直接能用？
5. **不透明度步长 5%**（建议），还是保留 1%（要关掉 `Slider` 的刻度，不然会画 100 个点）？

## 9. 修订记录

- 2026-12-05：起草。
- 2026-12-05：确认。第 1–3 批一次做完，第 4 批不做，第 8 节其余各项按建议。实现时查明悬浮窗不用应用主题（第 2 节），去掉了「悬浮窗固定主题」；加了一套按强调色配的浅色 / 深色配色（3.6）。
