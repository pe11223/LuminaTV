<p align="center">
  <img src="assets/banner.png" alt="Lumina TV" width="100%" />
</p>

<h1 align="center">Lumina TV</h1>

<p align="center">
  <b>体量小 · 性能高 · 适配强</b> —— 专为老旧与低配大屏设备调优的 Android TV <b>Emby / Jellyfin</b> 客户端
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Release-v1.3.0-38BDF8?style=flat-square" alt="Release v1.3.0" />
  <img src="https://img.shields.io/badge/Emby%20%7C%20Jellyfin-Native-0EA5E9?style=flat-square" alt="Emby & Jellyfin" />
  <img src="https://img.shields.io/badge/APK-6.38%20MB%20%7C%207.67%20MB-FBBF24?style=flat-square" alt="APK Size" />
  <img src="https://img.shields.io/badge/Android%20TV-API%2026%2B-34D399?style=flat-square" alt="API 26+" />
  <img src="https://img.shields.io/badge/Media3-1.9.2-38BDF8?style=flat-square" alt="Media3" />
  <img src="https://img.shields.io/badge/libass-0.5.1-0EA5E9?style=flat-square" alt="libass" />
  <img src="https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
</p>

---

## 为什么选择 Lumina TV

| 核心优势 | 说明 |
| :--- | :--- |
| **体量极小** | 移除臃肿的第三方解码内核与 `material-icons-extended`，改用轻量内联图标库并启用 R8 混淆与资源裁剪，`armeabi-v7a` 安装包仅 **6.38 MB**（`arm64-v8a` 仅 **7.67 MB**），对 4 GB / 8 GB 小存储电视极度友好。 |
| **性能极高** | Media3 零拷贝硬解直出 `SurfaceView`、`libass` OpenGL 独立线程渲染字幕、高频播放进度与 UI 整页状态彻底解耦，播放时 UI 几乎零重组。 |
| **适配极强** | **原生支持 Emby 与 Jellyfin 双生态**，同时提供 **32 位 `armeabi-v7a`** 与 **64 位 `arm64-v8a`** 分包，覆盖 **Android 8.0+ (API 26+)** 与 **1.5 GB RAM** 入门级智能电视；全面兼容局域网及公网反代服务器、复杂特效 ASS 字幕、外挂字幕、MKV `zlib` 压缩字幕与网盘 `.strm` 直链。 |

### 实测基准（1.5 GB RAM / Android 9 / 32 位 `armeabi-v7a` 电视）

| 指标 | 实测表现 |
| :--- | :--- |
| 安装包体积（Release APK） | `armeabi-v7a` **`6.38 MB`** / `arm64-v8a` **`7.67 MB`**（较重构前 `26.71 MB` 缩减超 **71%–76%**） |
| 首页内存占用（`Total PSS`） | **`~34.7 MB`**（全屏 Hero + 多海报墙真机实测） |
| 播放期 `Native Heap` | **`9.9–11.3 MB`**（较优化前 `21.8 MB` 下降约 **50%**） |
| 稳态播放 UI 渲染（`6s`） | **仅 8 帧**（50 分位 `12ms`，99 分位从 `200ms` 降至 **`44ms`**） |
| 本地图片缓存上限 | 内存 **`28 MB`**（`RGB_565`）/ 磁盘 **`32 MB`**（硬上限防爆盘） |

### 已实测设备与硬件规格参考

| 设备型号 | 系统 / 架构 | 核心硬件规格 | 推荐安装包 | 实测表现 |
| :--- | :--- | :--- | :--- | :--- |
| **小米电视 EA50**<br>（`MiTV-ASTP0` / `mulan`） | Android 9（API 28）<br>32 位 `armeabi-v7a` | Amlogic 四核 ARMv7 · **Mali-G31**（OpenGL ES 3.2）<br>**1.5 GB RAM** · `4.0 GB` `/data` · `1920×1080` (`320 dpi`)<br>固件 `24.7.4.3982` | `armeabi-v7a`<br>（`6.38 MB`） | 首次启动 `~2.0s`、登录页 `Total PSS ~28.1 MB`、局域网直扫 Emby 成功、自适应零开销高光液态玻璃 |
| **红米智能电视 A50 2024**<br>（`MiTV-ASTP0` / `mulan`） | Android 9（API 28）<br>32 位 `armeabi-v7a` | 同平台 Amlogic 四核 · **Mali-G31**<br>**1.5 GB RAM** · `4.0 GB` `/data` · `1920×1080` | `armeabi-v7a`<br>（`6.38 MB`） | 首页 `Total PSS ~34.7 MB`、Media3 零拷贝硬解 + `libass` OpenGL 独立线程稳态流畅、局域网自动发现正常 |
| **MuMu 模拟器（Android 15）**<br>（64 位验证环境） | Android 15（API 35）<br>64 位 `arm64-v8a` | `1920×1080` 横屏测试环境 | `arm64-v8a`<br>（`7.67 MB`） | 冷启动 `~0.7–1.1s`、64 位分包与硬件级 `RenderEffect` 液态玻璃动态模糊验证通过 |

> **选包建议**：老旧或入门级智能电视大多为 **32 位 `armeabi-v7a`**（即使芯片硬件支持 64 位，系统也常以 32 位模式运行），不确定时优先选择 **`armeabi-v7a`** 包；新款 64 位 Android TV / 电视盒子再选 **`arm64-v8a`** 包。

---

## 核心特性

### 播放与字幕兼容
- **Media3 零拷贝硬件解码**：直接渲染至底层 `SurfaceView`，避免帧拷贝与卡顿，充分发挥老旧 TV 芯片硬解能力。
- **原生 ASS / SSA 特效字幕（`libass`）**：默认 `OVERLAY_OPEN_GL` 独立线程渲染，精准还原动画特效、内嵌字体与复杂排版；设置页提供 **Canvas 兼容模式**，适配个别 GPU 驱动异常机型。
- **MKV `zlib` 字幕无损解压**：内置解压管道，自动兼容部分内封 SRT 因 `ContentCompAlgo=0` 压缩导致的字幕丢失。
- **外挂字幕动态挂载**：自动识别服务端 `IsExternal` 外挂 `.ass` / `.srt` / `.vtt` 字幕并动态挂载至 Media3 + `libass` 渲染管道（自动跳过位图字幕）。
- **真实网速与可控预缓冲**：缓冲初期防闪并显示「连接中…」，缓冲时显示实时下载速率，进度条展示已缓冲区间，支持 `60s / 120s / 180s / 300s` 纯内存环形缓冲，不写入电视闪存。

### 多平台（Emby / Jellyfin）与公网服支持
- **原生双生态支持**：基于统一 `MediaServerClient` 抽象，原生支持 **Emby** 与 **Jellyfin**（自动处理 `/emby` 与无前缀路径及 `Authorization` 请求头差异），UDP 7359 双协议自动发现，登录与扫码页支持 **自动识别 / Emby / Jellyfin**。
- **反代子路径兼容**：自动规整 `https://host/emby/`、`/proxy/emby` 等地址避免重复拼接，同时完整保留 `/media`、`/jellyfin` 等自定义反代子路径。
- **多服务器 / 多账号切换**：设置页集中管理多个自建或公网 Emby / Jellyfin 服务器，标注服务器类型，支持一键切换、删除与新增（旧版单会话无缝迁移）。
- **公网服策略与 8 种客户端标识**：支持关闭本地全量片单缓存改走纯服务端搜索，避免触发限流；内置 `Lumina TV`、`Emby Android`、`Emby TV`、`Jellyfin TV`、`Infuse`、`VidHub`、`SenPlayer`、`Yamby` 共 8 种预设，同步应用至 API 与 Media3 `User-Agent`。

### 网盘 `.strm` 友好防封控
> **流量边界说明**：`.strm` 文本文件及服务端元数据均存放在**本地设备 / 媒体服务端**，搜索、浏览媒体库、详情与季度列表**不会产生任何网盘流量**；仅在播放视频流与拖动进度条（Range 请求）时才会经由代理访问网盘。

- 详情页已返回 `mediaSources` 时直接构造直链起播，跳过多余的 `/PlaybackInfo` 请求。
- 连续快进 / 快退采用 **450ms 防抖**，停手后合并为单次 Range 请求。
- 内置 **20s 内存回退缓冲**，短距离回看零网络请求。
- 对 `403 / 429 / 503` 限流响应按 `3s / 6s / 12s` 退避重试（最多 3 次）；对 `404 / 410` 立即停止重试。

### 多季串联与智能搜索
- **模糊搜索 & 拼音首字母搜索**：内置 `pinyin4j`，支持译名/原名精确与子串匹配、多词空格检索、拼音首字母缩写（含多音字与常用主读音优先）、全拼、跳字子序列与编辑距离容错；本地片单缓存 5 分钟，**零网盘请求**。
- **多季度完整联动**：详情页与播放页「选集」面板一次并行拉取全部季与剧集，特别篇（`Season 0`）自动后置；支持 **0ms 内存切季**，播完或跳过片尾时自动跨季衔接。
- **播放进度实时同步与续播去重**：播放开始 / 暂停 / 进度 / 停止实时回传至 Emby / Jellyfin，首页「继续观看」自动去重。

### 专为电视遥控器打磨
- **三种登录方式 + 内置遥控器小键盘**：支持局域网自动发现（一键填入类型与地址）、**直接手动输入登录** 与手机/电脑扫码免打字快连；登录页与搜索页均内置零依赖轻量遥控器小键盘（含 `http://`、`https://`、`192.168.`、`:8096` 等快捷胶囊与大小写/符号切换），避免老旧电视系统输入法遮挡或卡焦点。
- **自适应液态玻璃 UI 与影院级全屏首页**：Android 8–15 全机型零开销高光折射玻璃视觉（Android 12+ 弹窗与详情页支持硬件级 `RenderEffect` 动态模糊开关）；首页采用「上固定 Hero 舞台 + 下半屏独立裁边滚动视口 + 顶对齐焦点锚点」，进入「继续观看」零上提，下切推荐 / 随机发现 / 收藏 / 分库海报墙时全屏背景与简介始终固定联动。
- **独立「媒体库」与「分类发现」**：顶部导航为 `首页 · 媒体库 · 分类 · 搜索 · 刷新`，设置收纳至右上角圆形玻璃齿轮图标；支持按范围 / 类型（Genre）/ 标签（Tag）/ 排序四维筛选海报墙，详情返回精准恢复焦点。
- **播放 OSD 细节打磨**：紧凑 9 键圆形玻璃 OSD，右上角显示独立实时时钟胶囊（`HH:mm`），亮画面高对比徽章与遮罩，暂停态 4.5s 自动渐隐。
- **精准焦点记忆**：关闭播放器侧边面板后保留原按钮焦点；从媒体库或搜索页进入详情/播放再返回时，光标精确恢复至原海报卡片。
- **跳过片头片尾**：优先识别服务端章节/片头标记，无标记时支持全局与单剧自定义时长。
- **防误触退出**：全屏播放双击返回键退出剧集，首页按返回弹出退出确认弹窗。
- **存储可视与可控**：共享 `OkHttp` 连接池降低建连开销；设置页实时显示总缓存与海报缓存占用，支持一键清理。

---

## 安装

1. 前往 [Releases](https://github.com/pe11223/LuminaTV/releases) 按设备架构下载对应的 **v1.3.0** 安装包：
   - **`LuminaTV-v1.3.0-armeabi-v7a-release.apk`**：适配大多数 32 位 / 老旧智能电视（推荐不确定时优先选此包）。
   - **`LuminaTV-v1.3.0-arm64-v8a-release.apk`**：适配新款 64 位 Android TV / 电视盒子。
2. 在电视设置中开启 **ADB 调试**，推荐使用 `adb push` + `pm install` 推送安装（比流式 `adb install` 更稳定）：

```powershell
adb connect <电视IP>:5555
adb -s <电视IP>:5555 push LuminaTV-v1.3.0-armeabi-v7a-release.apk /data/local/tmp/lumina.apk
adb -s <电视IP>:5555 shell pm install -r /data/local/tmp/lumina.apk
adb -s <电视IP>:5555 shell rm -f /data/local/tmp/lumina.apk
```

3. 安装完成后可在电视设置中关闭 **ADB 调试**。

> 支持 Android 8.0 / API 26+，兼容局域网及公网 HTTPS Emby / Jellyfin 服务器。

---

## 遥控器快捷键（播放页）

| 按键 | 全屏播放态 | OSD / 面板态 |
| :--- | :--- | :--- |
| `确认 (OK)` | 暂停 / 继续并唤出 OSD | 执行当前按钮 / 选中项 |
| `左 / 右` | 快退 / 快进 `10s`（450ms 防抖合并请求） | 切换底部按钮 / 季标签 |
| `上 / 下 / 菜单` | 唤出 OSD 控制栏 | 在按钮与面板列表间移动 |
| `返回 (Back)` | 2.5s 内按两次退出当前剧集 | 关闭面板 → 隐藏 OSD |

---

## 本地构建

环境要求：JDK 17+（推荐 JDK 21）、Android SDK（`compileSdk 36`）。

```powershell
# 运行单元测试并构建双 ABI Release APK
.\gradlew.bat --no-daemon testDebugUnitTest assembleRelease
```

产物位于 `app\build\outputs\apk\release\`（包含 `app-armeabi-v7a-release.apk` 与 `app-arm64-v8a-release.apk`）。

---

## 更新日志、路线图与故障定位

- **更新日志**：见 [CHANGELOG.md](CHANGELOG.md)
- **产品路线与 TODO**：见 [TODO.md](TODO.md)（`v1.2.0` Jellyfin 已完成 / `v1.3.0` Plex 或 WebDAV 等）
- **优化记录与故障定位**：详细的性能优化项明细、回退基线与「症状 → 优化点 → 文件/回退」速查表见 [OPTIMIZATION_LOG.md](OPTIMIZATION_LOG.md)
