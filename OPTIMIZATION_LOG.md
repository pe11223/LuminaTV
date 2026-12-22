# Lumina TV 优化记录与故障速查

- **优化提交**：`9ef4286`（`perf: zero-recomp player, cloud-safe .strm seeking, multi-season linking, OpenGL libass & remove libmpv`）
- **回退基线**：`9fda439`（优化前最后一个稳定提交）
- **记录日期**：2026-12-23
- **验证设备**：Redmi Smart TV A50 2024（`192.168.1.5:5555`，Android 9 / API 28，`armeabi-v7a`，1.5 GB RAM）

## 实测指标对比

| 指标 | 优化前 (`9fda439`) | 优化后 (`9ef4286`) | 变化 |
| :--- | :--- | :--- | :--- |
| Release APK (`armeabi-v7a`) | `26.71 MB` | **`5.55 MB`** | -79.2% |
| 单元测试 | 20/20 通过 | **21/21 通过** | +1（多季排序/默认季） |
| 首页内存 (`Total PSS`) | — | **`~43 MB`** | Java `4.3 MB` / Native `8.9 MB` |
| 播放 `Native Heap` | `21.8 MB` | **`9.9–11.3 MB`** | -50%（`Total PSS` `105–111 MB`，含 80 MiB 缓冲） |
| 稳态播放 UI 渲染 (`6s`) | 每秒 2 次整页重组 | **仅 8 帧** | `50th: 12ms`，`99th: 200ms → 44ms` |
| `libass` 字幕渲染 | `OVERLAY_CANVAS` | **`OVERLAY_OPEN_GL`** | 实机零 EGL/GL/libass 错误 |

---

## 故障速查表（症状 → 对应优化 → 排查/回退）

| 常见症状 | 怀疑优化点 | 关键文件 / 符号 | 临时规避 / 回退方式 |
| :--- | :--- | :--- | :--- |
| ASS 特效字幕花屏、消失、闪退或报 EGL/GL 错误 | **#4 `libass` OpenGL 渲染** | `ExoPlayerController.kt` (`AssRenderType.OVERLAY_OPEN_GL`)、`ServerStore.kt` (`ASS_RENDER_MODE`)、`SettingsScreen.kt` | **无需重装**：进入「设置 → 特效字幕渲染」切回 **Canvas 兼容模式**；彻底回退则将 `ServerStore.kt` 默认值改为 `"canvas"` |
| 少数特殊编码视频无法硬解、黑屏或无声（以前靠 MPV 兜底） | **#1 移除 `libmpv`** | `gradle/libs.versions.toml`、`app/build.gradle.kts`、`app/proguard-rules.pro`、已删 `MpvPlayerController.kt` | 执行 `git show 9fda439:app/src/main/java/com/lumina/tv/player/MpvPlayerController.kt` 查看原实现或按需恢复依赖 |
| 播放进度条/网速不动、Emby 续播不同步、片头片尾自动跳过失灵 | **#2 `PlaybackProgress` 拆分** | `PlaybackState.kt` (`PlaybackProgress`)、`PlayerEngine.kt` (`progress`)、`ExoPlayerController.kt` (`pollJob`)、`PlayerScreen.kt` (`PlayerSeekBar`、`BufferingSpeedPill`、`PlayerInfoLines`、500ms 跳过循环) | 检查 `_progress` 是否正常更新；确认 `PlayerScreen` 回调和跳过循环读取的是 `controller.progress.value` |
| 部分片源起播失败、一直转圈或 URL 缺 `MediaSourceId` | **#3.1 跳过多余 `/PlaybackInfo`** | `PlayerScreen.kt` (`LaunchedEffect(currentItemId)` 中 `detail.mediaSources` 分支) | 若 Emby `.strm` 未在详情页返回有效源或需服务端预创建会话，改为强制调用 `embyApi.getPlaybackInfo` |
| 快进/快退感觉慢半拍、连按后跳转时间偏差 | **#3.2 450ms 防抖 Seek** | `PlayerScreen.kt` (`queueRelativeSeek`、`delay(450)`、`pendingSeekDeltaSec`) | 调小 `delay(450)`（如 `250ms`），或临时改回直接调用 `controller.seekRelative()` |
| 网盘 `403/429/503` 卡顿等待久、`404/410` 直接报错不重试，或低内存电视 OOM | **#3.3 退避重试 & 20s 回退缓冲** | `ExoPlayerController.kt` (`cloudSafeErrorPolicy`、`setBackBuffer(20_000, true)`) | 在 `cloudSafeErrorPolicy` 调整退避时长；低内存设备可将 `setBackBuffer` 调回 `10_000` 或 `15_000` |
| 海报出现轻微色带/偏模糊，或图片/API 偶发连接超时 | **#5 共享 `OkHttpClient` + Coil `RGB_565` / 28MB 缓存** | `LuminaApp.kt` (`baseOkHttp`、`ConnectionPool(8, 2m)`、`allowRgb565(true)`、`maxSizeBytes(28 * 1024 * 1024)`) | 若介意海报色带可设 `allowRgb565(false)`；连接复用异常可调小 `ConnectionPool` 或为 Coil/API 独立客户端 |
| 首页切焦点背景图慢半拍，或卡片遮罩渐变异常 | **#6 首页并行加载 + 150ms Hero 防抖 + 静态画刷提升** | `HomeScreen.kt` (`focusedHeroCandidate`、`delay(150)`、`HomeHeroBackdrop`、`HomeHeroInfo`)、`MediaCards.kt` (`CardShape*`、`*Scrim`) | 调整 `HomeScreen.kt` 中的防抖 `delay(150)`；并行请求部分失败时注意单独捕获异常以免整页报错 |
| 多季番剧显示不全、默认落到错误季、跨季无法自动连播 | **#7 多季联动与特别篇后置** | `EmbyModels.kt` (`sortSeriesSeasons`、`sortSeriesEpisodes`、`pickInitialSeasonId`)、`DetailScreen.kt`、`PlayerScreen.kt` (`OsdPanel.EPISODES`、`endedEof`) | 先确认 Emby 服务端是否把多季合并在同一 `Series` 下（若被刮削成两个独立顶层剧集需在 Emby 端合并）；再检查 `seasonId` 是否为空 |

---

## 优化项明细（#1–#7）

1. **移除 `libmpv`** — 删除 `MpvPlayerController.kt`、`libs.versions.toml` 与 `build.gradle.kts` 依赖及 `proguard-rules.pro` 对应规则；去掉播放页 `内核` 按钮，底部保持 9 个圆形按钮。
2. **播放器高频进度状态拆分（零整页重组）** — 将 `positionSec`、`durationSec`、`bufferedAheadSec`、`networkSpeedBytesPerSec` 拆入 `PlaybackProgress`，仅在 `PlayerSeekBar`、`BufferingSpeedPill`、`PlayerInfoLines` 三个叶子组件订阅；同步/跳过逻辑直接读取 `controller.progress.value`。
3. **网盘 `.strm` 防封控策略** — ① `detail.mediaSources` 非空时跳过 `/PlaybackInfo`；② `queueRelativeSeek` 450ms 防抖合并连续按键为单次 Range 请求；③ `cloudSafeErrorPolicy` 对 `403/429/503` 按 `3s / 6s / 12s` 退避重试（最多 3 次），`404/410` 不重试，配合 `setBackBuffer(20_000, true)` 减少短距离回看请求。
4. **`libass` 默认切换至 `OVERLAY_OPEN_GL`** — 独立线程渲染特效字幕（保留 `glyphSize = 5000, cacheSize = 48`），`SettingsScreen` 与 `ServerStore` 保留 `Canvas 兼容模式` 一键回退开关。
5. **共享 `OkHttpClient` 与 Coil 瘦身** — `LuminaApp` 提供共享 `baseOkHttp`（`ConnectionPool(8, 2m)`）给 Emby API、Coil 和 Media3；Coil 启用 `allowRgb565(true)`、固定 `28 MB` 内存缓存、`32 MB` 磁盘缓存与 `crossfade(200)`。
6. **首页与卡片渲染优化** — `HomeScreen` 改为 `async` 并行拉取续播/媒体库/最新添加，增加 `150ms` `heroItem` 防抖并拆分 `HomeHeroBackdrop`/`HomeHeroInfo`；`MediaCards.kt` 提升静态 `Shape` 与 `Brush` 实例。
7. **多季度剧集完整串联** — `EmbyModels.kt` 新增 `sortSeriesSeasons`、`sortSeriesEpisodes`（正片季在前、特别篇 `Season 0` 在后）与 `pickInitialSeasonId`；`DetailScreen`（支持 `Series`/`Season`/`Episode`）和 `PlayerScreen` 一次拉取全季剧集，实现 **0ms 内存切季**及播完/跳过片尾跨季连播（`S01E12 → S02E01`）。

---

## 常用排查与回退命令

```powershell
# 查看电视端播放器、Emby 同步与崩溃日志
adb -s 192.168.1.5:5555 logcat -s LuminaExo:V LuminaEmby:V AssHandler:V AssSubtitleView:V AndroidRuntime:E

# 仅恢复某个文件到优化前基线 (9fda439)
git checkout 9fda439 -- app/src/main/java/com/lumina/tv/player/ExoPlayerController.kt

# 整笔回退本次优化提交 (9ef4286)
git revert 9ef4286
```
