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
| 拼音首字母 / 模糊搜索无结果、生僻字或多音字未命中 | **#8 本地模糊与拼音首字母搜索** | `SearchMatcher.kt` (`pinyin4j`)、`EmbyApiClient.kt` (`getSearchCatalog`)、`SearchScreen.kt` (`SearchViewModel`) | 确认 `proguard-rules.pro` 保留了 `net.sourceforge.pinyin4j.**`；检查 Emby 目录缓存 TTL（5 分钟）；单集搜索仍走服务端 `/Items?SearchTerm=` |
| 媒体库/搜索页进入详情返回后光标跳回左上角「返回」 | **#9 媒体库与搜索页焦点恢复** | `MediaCards.kt` (`PosterCard` `focusRequester`)、`LibraryGridScreen.kt` (`LibraryGridViewModel`)、`SearchScreen.kt` (`SearchViewModel`) | 确认 `focusRequester` 挂在 `PosterCard` 内层可点击 `Box` 上；确认返回时未触发 `loadedKey` / `lastSearchKey` 重置导致列表清空 |
| 设置页缓存大小显示不准或清理后未刷新 | **#10 存储与缓存占用统计** | `SettingsScreen.kt` (`computeDirectorySizeBytes`、`formatStorageBytes`、`cacheRefreshTick`) | 统计目录为 `context.cacheDir` 及子目录 `image_cache`，均在 `Dispatchers.IO` 执行 |
| 公网服反代地址 404 或出现 `/emby/emby/` 重复路径 | **#11 `MediaServerClient` 与 URL 规范化** | `MediaServerClient.kt`、`EmbyApiClient.kt` (`normalizeServerUrl`) | 检查末尾 `/emby` 是否已剥离；自定义反代子路径（如 `/media`）会原样保留 |
| 升级后登录态丢失、多服务器切换或删除异常 | **#12 多服务器会话与旧版迁移** | `ServerStore.kt` (`SAVED_SESSIONS_JSON`、`ACTIVE_SESSION_ID`、`readSessionsWithFallback`)、`SettingsScreen.kt`、`MainActivity.kt` (`add_server`) | 旧版单会话键仍同步写入；若多会话 JSON 解析失败会自动回退读取旧版单会话 |
| 外挂 `.ass/.srt/.vtt` 字幕未显示或拉取 401/404 | **#13 外挂字幕动态挂载** | `EmbyModels.kt` (`isExternal`、`deliveryUrl`)、`EmbyApiClient.kt` (`buildExternalSubtitles`)、`ExoPlayerController.kt`、`PlayerScreen.kt` | 仅挂载文本字幕（自动跳过 `pgssub`/`dvdsub`）；确认 `api_key` 与相对路径解析正确 |
| 公网/公益服提示客户端受限或拉取全量片单被限流 | **#14 公网服兼容开关与双 ABI 分包** | `EmbyApiClient.kt` (`CLIENT_IDENTITY_PROFILES`)、`ServerStore.kt` (`LOCAL_CATALOG_SEARCH`、`CLIENT_IDENTITY`)、`SearchScreen.kt`、`app/build.gradle.kts` | 在「设置 → 公网服与兼容性」切到 **仅服务端** 搜索，或切换客户端标识（`Lumina TV` / `Emby Android` / `Infuse`） |
| 亮背景画面 OSD 文字/徽章看不清或起播短闪 `0 KB/s` | **#15 OSD 对比度与缓冲提示优化** | `PlayerScreen.kt` (`TopOsdScrim`、`BottomOsdScrim`、`BufferingSpeedPill`)、`MediaCards.kt` (`SpecBadge` `onVideo`) | 如需微调亮度，调整遮罩色值与 `delay(350)` 阈值 |
| 内置小键盘按键跳转/关闭焦点异常或手动登录校验失败 | **#16 手动登录表单与内置遥控器小键盘** | `TvOnScreenKeyboard.kt`、`SetupScreen.kt` (`SetupField`、`submitLogin`)、`SearchScreen.kt` (`showSoftKeyboard`) | 按返回键可退出小键盘并恢复焦点至原输入框；搜索页保留系统输入框兼容中文全拼输入 |
| Jellyfin 路径 404、图片/外挂字幕拉取失败或客户端标识被拦截 | **#17 Jellyfin 原生支持与 8 种客户端标识** | `JellyfinApiClient.kt`、`EmbyApiClient.kt` (`apiPrefixFor`、`detectServerType`、`CLIENT_IDENTITY_PROFILES`)、`EmbyUdpDiscovery.kt`、`SettingsScreen.kt` (`FlowRow`) | 在登录页手动选择 `Jellyfin`（不要选 Emby）；确认反代子路径（如 `/jellyfin`）未误删；在设置页切换客户端标识预设 |

---

## `.strm` 与网盘流量边界说明

- **本地主机 / Emby 侧（零网盘流量）**：`.strm` 文本文件本身存放在本机设备上，Emby 的片名、原名、简介、海报、季度/集数列表及搜索目录缓存（`getSearchCatalog`）**全部从本地 Emby 读取，不会触发任何网盘请求**。
- **网盘侧（仅播放视频流时访问）**：只有真正打开 `.strm` 指向的视频直链（及拖动进度条发起的 Range 请求）才会经由代理访问网盘。因此客户端侧的防封控重点集中在播放器请求控制（见 `#3`）。

---

## 优化项明细（#1–#7）

1. **移除 `libmpv`** — 删除 `MpvPlayerController.kt`、`libs.versions.toml` 与 `build.gradle.kts` 依赖及 `proguard-rules.pro` 对应规则；去掉播放页 `内核` 按钮，底部保持 9 个圆形按钮。
2. **播放器高频进度状态拆分（零整页重组）** — 将 `positionSec`、`durationSec`、`bufferedAheadSec`、`networkSpeedBytesPerSec` 拆入 `PlaybackProgress`，仅在 `PlayerSeekBar`、`BufferingSpeedPill`、`PlayerInfoLines` 三个叶子组件订阅；同步/跳过逻辑直接读取 `controller.progress.value`。
3. **网盘 `.strm` 防封控策略** — ① `detail.mediaSources` 非空时跳过 `/PlaybackInfo`；② `queueRelativeSeek` 450ms 防抖合并连续按键为单次 Range 请求；③ `cloudSafeErrorPolicy` 对 `403/429/503` 按 `3s / 6s / 12s` 退避重试（最多 3 次），`404/410` 不重试，配合 `setBackBuffer(20_000, true)` 减少短距离回看请求。
4. **`libass` 默认切换至 `OVERLAY_OPEN_GL`** — 独立线程渲染特效字幕（保留 `glyphSize = 5000, cacheSize = 48`），`SettingsScreen` 与 `ServerStore` 保留 `Canvas 兼容模式` 一键回退开关。
5. **共享 `OkHttpClient` 与 Coil 瘦身** — `LuminaApp` 提供共享 `baseOkHttp`（`ConnectionPool(8, 2m)`）给 Emby API、Coil 和 Media3；Coil 启用 `allowRgb565(true)`、固定 `28 MB` 内存缓存、`32 MB` 磁盘缓存与 `crossfade(200)`。
6. **首页与卡片渲染优化** — `HomeScreen` 改为 `async` 并行拉取续播/媒体库/最新添加，增加 `150ms` `heroItem` 防抖并拆分 `HomeHeroBackdrop`/`HomeHeroInfo`；`MediaCards.kt` 提升静态 `Shape` 与 `Brush` 实例。
7. **多季度剧集完整串联** — `EmbyModels.kt` 新增 `sortSeriesSeasons`、`sortSeriesEpisodes`（正片季在前、特别篇 `Season 0` 在后）与 `pickInitialSeasonId`；`DetailScreen`（支持 `Series`/`Season`/`Episode`）和 `PlayerScreen` 一次拉取全季剧集，实现 **0ms 内存切季**及播完/跳过片尾跨季连播（`S01E12 → S02E01`）。
8. **模糊查询 + 拼音首字母搜索（零网盘请求）** — 引入 `com.belerweb:pinyin4j:2.5.1`（保留 ProGuard 规则），新增 `SearchMatcher.kt` 与 `EmbyApiClient.getSearchCatalog`（5 分钟内存缓存）；支持原名/译名精确、子串、多词、拼音首字母（含多音字与跳字子序列）、全拼、跳字模糊与 1 字容错；`SearchScreen` 本地秒出并按需合并 Emby 服务端结果（单集/未缓存项）。
9. **媒体库与搜索页返回焦点精准恢复** — `PosterCard` 支持直接透传 `focusRequester` 至可点击内层 `Box`；`LibraryGridScreen` 与 `SearchScreen` 引入导航级 `ViewModel` 保存列表、滚动位置与 `lastClickedItemId`，从详情/播放返回时不再重新清空列表，并将光标精确恢复到原海报卡片。
10. **设置页显示当前缓存占用** — `SettingsScreen` 在 `Dispatchers.IO` 统计总缓存（`cacheDir`）与海报缓存（`image_cache` / 上限 `32 MB`），清理图片缓存后立即刷新显示数值。
11. **`MediaServerClient` 抽象与反代子路径兼容（v1.1.0）** — 抽象统一 `MediaServerClient` 接口；`EmbyApiClient.normalizeServerUrl` 统一补全协议头并剥离末尾 `/emby`，避免 `/emby/emby/` 重复路径，同时保留 `/media` 等自定义反代子路径。
12. **多服务器 / 多账号管理与无缝迁移（v1.1.0）** — `ServerStore` 新增 `SAVED_SESSIONS_JSON` 与 `ACTIVE_SESSION_ID`，保留旧版单会话键同步与回退读取；`SettingsScreen` 支持查看、一键切换、删除与跳转 `add_server` 新增服务器。
13. **外挂字幕动态挂载（v1.1.0）** — `EmbyApiClient.buildExternalSubtitles` 解析 `IsExternal` 文本字幕（`.ass`/`.srt`/`.vtt`，自动跳过位图字幕），通过 `MediaItem.SubtitleConfiguration` 挂载至 Media3 + `libass`。
14. **公网服兼容开关与双 ABI 发布（v1.1.0）** — 支持在设置页切换「本地全量片单索引 / 仅服务端搜索」与客户端标识（`Lumina TV` / `Emby Android` / `Infuse`，同步应用至 API 与 Media3 `User-Agent`）；`build.gradle.kts` 开启 `armeabi-v7a`（`6.34 MB`）与 `arm64-v8a`（`7.62 MB`）双 ABI 分包（`versionName = "1.1.0"`，单元测试 `29/29`）。
15. **亮背景 OSD 对比度与缓冲提示优化（v1.1.1）** — 加深 `TopOsdScrim` / `BottomOsdScrim` 三段渐变与 `SpecBadge(onVideo = true)` 底色，总时长提亮为 `#E2E8F0`；`BufferingSpeedPill` 增加 `350ms` 缓冲初期防闪并在无速率采样时显示 `连接中…`（替代 `0 KB/s`）。
16. **手动登录表单与内置遥控器小键盘（v1.1.1）** — 新增零依赖 `TvOnScreenKeyboard.kt`（含 URL 快捷胶囊、大小写/符号切换与紧凑搜索模式）；`SetupScreen` 升级为「局域网自动发现 + 直接手动登录表单 + 右侧二维码/小键盘切换」；`SearchScreen` 同步集成紧凑小键盘用于快速输入拼音首字母（APK 增量仅 `+0.01 MB`）。
17. **原生 Jellyfin 支持与 8 种客户端标识（v1.2.0）** — 新增 `JellyfinApiClient`，支持自动探测 `Emby / Jellyfin` 与双协议 UDP 7359 发现；全链路图片/播放/外挂字幕支持按 `serverType` 动态切换 `/emby` 与无前缀路径，并兼容 `/jellyfin` 反代子路径；设置页扩展至 8 种常用客户端标识预设（`FlowRow` 自动换行），零额外 `.so` 增量。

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
