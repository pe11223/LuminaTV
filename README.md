<p align="center">
  <img src="assets/banner.png" alt="Lumina TV" width="100%" />
</p>

<h1 align="center">Lumina TV</h1>

<p align="center">
  <b>体量小 · 性能高 · 适配强</b> —— 专为老旧与低配大屏设备调优的 Android TV <b>Emby</b> 客户端
</p>

<p align="center">
  <img src="https://img.shields.io/badge/APK-6.32%20MB%20(armeabi--v7a)-FBBF24?style=flat-square" alt="APK Size" />
  <img src="https://img.shields.io/badge/Android%20TV-API%2026%2B-34D399?style=flat-square" alt="API 26+" />
  <img src="https://img.shields.io/badge/Media3-1.9.2-38BDF8?style=flat-square" alt="Media3" />
  <img src="https://img.shields.io/badge/libass-0.5.1-0EA5E9?style=flat-square" alt="libass" />
  <img src="https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-TV-4285F4?style=flat-square&logo=android&logoColor=white" alt="Compose TV" />
</p>

---

## 为什么选择 Lumina TV

| 核心优势 | 说明 |
| :--- | :--- |
| **体量极小** | 移除臃肿的第三方解码内核并启用 R8 混淆与资源裁剪，Release 安装包仅 **6.32 MB**，对 4 GB / 8 GB 小存储电视极度友好。 |
| **性能极高** | Media3 零拷贝硬解直出 `SurfaceView`、`libass` OpenGL 独立线程渲染字幕、高频播放进度与 UI 整页状态彻底解耦，播放时 UI 几乎零重组。 |
| **适配极强** | 原生兼容 **Android 8.0+ (API 26+)**、**32 位 `armeabi-v7a`** 与 **1.5 GB RAM** 入门级智能电视；同时覆盖复杂特效 ASS 字幕、MKV `zlib` 压缩字幕、网盘 `.strm` 直链及多季连播场景。 |

### 实测基准（1.5 GB RAM / Android 9 / 32 位 `armeabi-v7a` 电视）

| 指标 | 实测表现 |
| :--- | :--- |
| 安装包体积（Release APK） | **`6.32 MB`**（较重构前 `26.71 MB` 缩减 **76%**） |
| 首页内存占用（`Total PSS`） | **`~43 MB`**（Java Heap `4.3 MB` / Native Heap `8.9 MB`） |
| 播放期 `Native Heap` | **`9.9–11.3 MB`**（较优化前 `21.8 MB` 下降约 **50%**） |
| 稳态播放 UI 渲染（`6s`） | **仅 8 帧**（50 分位 `12ms`，99 分位从 `200ms` 降至 **`44ms`**） |
| 本地图片缓存上限 | 内存 **`28 MB`**（`RGB_565`）/ 磁盘 **`32 MB`**（硬上限防爆盘） |

---

## 核心特性

### 播放与字幕兼容
- **Media3 零拷贝硬件解码**：直接渲染至底层 `SurfaceView`，避免帧拷贝与卡顿，充分发挥老旧 TV 芯片硬解能力。
- **原生 ASS / SSA 特效字幕（`libass`）**：默认 `OVERLAY_OPEN_GL` 独立线程渲染，精准还原动画特效、内嵌字体与复杂排版；设置页提供 **Canvas 兼容模式**，适配个别 GPU 驱动异常机型。
- **MKV `zlib` 字幕无损解压**：内置解压管道，自动兼容部分内封 SRT 因 `ContentCompAlgo=0` 压缩导致的字幕丢失。
- **真实网速与可控预缓冲**：缓冲时显示实时下载速率，进度条展示已缓冲区间，支持 `60s / 120s / 180s / 300s` 纯内存环形缓冲，不写入电视闪存。

### 网盘 `.strm` 友好防封控
> **流量边界说明**：`.strm` 文本文件及 Emby 元数据均存放在**本地设备 / Emby 服务端**，搜索、浏览媒体库、详情与季度列表**不会产生任何网盘流量**；仅在播放视频流与拖动进度条（Range 请求）时才会经由代理访问网盘。

- 详情页已返回 `mediaSources` 时直接构造直链起播，跳过多余的 `/PlaybackInfo` 请求。
- 连续快进 / 快退采用 **450ms 防抖**，停手后合并为单次 Range 请求。
- 内置 **20s 内存回退缓冲**，短距离回看零网络请求。
- 对 `403 / 429 / 503` 限流响应按 `3s / 6s / 12s` 退避重试（最多 3 次）；对 `404 / 410` 立即停止重试。

### 多季串联与智能搜索
- **模糊搜索 & 拼音首字母搜索**：内置 `pinyin4j`，支持译名/原名精确与子串匹配、多词空格检索、拼音首字母缩写（含多音字与常用主读音优先）、全拼、跳字子序列与编辑距离容错；本地片单缓存 5 分钟，**零网盘请求**。
- **多季度完整联动**：详情页与播放页「选集」面板一次并行拉取全部季与剧集，特别篇（`Season 0`）自动后置；支持 **0ms 内存切季**，播完或跳过片尾时自动跨季衔接。
- **Emby 实时同步与续播去重**：播放开始 / 暂停 / 进度 / 停止实时回传至 Emby，首页「继续观看」自动去重。

### 专为电视遥控器打磨
- **低开销现代暗色 UI**：采用渐变遮罩替代高耗能实时模糊；紧凑 9 键圆形 OSD，暂停态 4.5s 自动渐隐。
- **精准焦点记忆**：关闭播放器侧边面板后保留原按钮焦点；从媒体库或搜索页进入详情/播放再返回时，光标精确恢复至原海报卡片。
- **跳过片头片尾**：优先识别 Emby 章节/片头标记，无标记时支持全局与单剧自定义时长。
- **防误触退出**：全屏播放双击返回键退出剧集，首页按返回弹出退出确认弹窗。
- **局域网扫码配置**：支持 UDP 自动发现 Emby 服务器与手机扫码填写登录信息。
- **存储可视与可控**：共享 `OkHttp` 连接池降低建连开销；设置页实时显示总缓存与海报缓存占用，支持一键清理。

---

## 安装

1. 前往 [Releases](https://github.com/pe11223/LuminaTV/releases) 下载 `LuminaTV-v1.0.0-armeabi-v7a-release.apk`。
2. 在电视设置中开启 **ADB 调试**，推荐使用 `adb push` + `pm install` 推送安装（比流式 `adb install` 更稳定）：

```powershell
adb connect <电视IP>:5555
adb -s <电视IP>:5555 push LuminaTV-v1.0.0-armeabi-v7a-release.apk /data/local/tmp/lumina.apk
adb -s <电视IP>:5555 shell pm install -r /data/local/tmp/lumina.apk
adb -s <电视IP>:5555 shell rm -f /data/local/tmp/lumina.apk
```

3. 安装完成后可在电视设置中关闭 **ADB 调试**。

> 当前 Release 包面向 32 位 `armeabi-v7a` Android TV（Android 8.0 / API 26+）构建，广泛兼容主流及老款智能电视与盒子。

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
# 运行单元测试并构建 Release APK
.\gradlew.bat --no-daemon testDebugUnitTest assembleRelease
```

产物位于 `app\build\outputs\apk\release\app-armeabi-v7a-release.apk`。

---

## 优化记录与故障定位

详细的性能优化项明细、回退基线与「症状 → 优化点 → 文件/回退」速查表见 [OPTIMIZATION_LOG.md](OPTIMIZATION_LOG.md)。
