<p align="center">
  <img src="assets/banner.png" alt="Lumina TV" width="100%" />
</p>

<h1 align="center">Lumina TV</h1>

<p align="center">
  轻量、现代、专为遥控器打造的 Android TV <b>Emby</b> 客户端（Kotlin + Jetpack Compose for TV + Media3 + libass）
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Kotlin-2.2.21-7F52FF?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin" />
  <img src="https://img.shields.io/badge/Jetpack%20Compose-TV-4285F4?style=flat-square&logo=android&logoColor=white" alt="Compose TV" />
  <img src="https://img.shields.io/badge/Media3-1.9.2-38BDF8?style=flat-square" alt="Media3" />
  <img src="https://img.shields.io/badge/libass-0.5.1-0EA5E9?style=flat-square" alt="libass" />
  <img src="https://img.shields.io/badge/Android%20TV-API%2026%2B-34D399?style=flat-square" alt="API 26+" />
  <img src="https://img.shields.io/badge/APK-~6%20MB%20(armeabi--v7a)-FBBF24?style=flat-square" alt="APK Size" />
</p>

---

## 核心特性

### 播放与字幕
- **Media3 零拷贝硬件解码**：针对低配电视（如 1.5 GB RAM / 32-bit `armeabi-v7a`）深度调优，直接渲染至底层 `SurfaceView`，避免软件拷贝与掉帧。
- **原生 ASS / SSA 特效字幕（`libass`）**：默认采用 `OVERLAY_OPEN_GL` 独立线程渲染，动画特效、OP/ED 歌词与内嵌字体精准还原；设置页提供 **Canvas 兼容模式** 一键回退。
- **MKV `zlib` 字幕无损解压**：内置解压管道，修复部分内封 SRT 因 `ContentCompAlgo=0` 压缩导致的字幕丢失。
- **实时网速与预缓冲**：缓冲时显示真实下载速率，进度条展示已缓冲区间，支持 `60s / 120s / 180s / 300s` 纯内存环形缓冲。

### 网盘 `.strm` 友好防封控
> **架构边界说明**：`.strm` 文本文件及 Emby 元数据均存储在**本地设备 / Emby 服务端**，因此搜索、浏览媒体库、查看详情与季度列表**不会产生任何网盘流量**；只有实际播放视频流与拖动进度条（Range 请求）才会经由代理访问网盘。

- 详情页已含 `mediaSources` 时直接构造直链起播，跳过多余的 `/PlaybackInfo` 请求。
- 遥控器连续快进 / 快退采用 **450ms 防抖**，停手后合并为单次 Range 请求。
- 内置 **20s 内存回退缓冲**，短距离回看零网络请求。
- 对网盘限流/风控状态码（`403 / 429 / 503`）采用 `3s / 6s / 12s` 退避重试（最多 3 次）；对 `404 / 410` 立即停止重试。

### 多季串联与智能搜索
- **多季度完整链接**：详情页与播放页「选集」面板一次并行拉取全部季与剧集，特别篇（`Season 0`）自动后置；支持 **0ms 内存瞬切季**，播完或跳过片尾时自动跨季连播（`S01E12 → S02E01`）。
- **模糊搜索 & 拼音首字母搜索**：内置 `pinyin4j`，支持译名/原名精确与子串、多词空格、**拼音首字母**（如 `bj` → 《冰剑的魔术师将要统一世界》、`clks` → 《Re：从零开始的异世界生活》，支持多音字与主读音优先）、全拼、跳字模糊与容错匹配；本地片单缓存 5 分钟，**零网盘请求**。
- **Emby 实时同步与续播去重**：播放状态（`/Playing` / `/Progress` / `/Stopped`）实时同步至 Emby，首页「继续观看」自动去重。

### 遥控器体验与低内存优化
- **简洁现代暗色 UI**：无模糊开销渐变遮罩、紧凑 9 键圆形 OSD、暂停时 4.5s 自动渐隐。
- **精准焦点记忆**：播放页关闭侧边面板后保留原按钮焦点；媒体库与搜索页进入详情/播放再返回后，光标精确停留在原海报卡片上。
- **跳过片头片尾**：优先识别 Emby 章节/片头标记，无标记时支持全局与单剧自定义时长。
- **防误触退出**：全屏播放时双击返回键退出剧集，首页按返回弹出确认退出对话框。
- **极简轻量**：移除 `libmpv` 后安装包仅约 **6 MB**，首页内存约 **43 MB**，播放时 UI 进度状态独立拆分（稳态 6 秒仅渲染 8 帧）；Coil 启用 `RGB_565` 并限制磁盘缓存上限 `32 MB`，设置页实时显示当前缓存占用并支持一键清理。
- **局域网扫码登录**：首次配置支持局域网 UDP 发现 Emby 服务器与手机扫码填写。

---

## 安装

1. 前往 [Releases](https://github.com/pe11223/LuminaTV/releases) 下载最新的 `LuminaTV-v1.0.0-armeabi-v7a-release.apk`。
2. 在电视设置中开启 **ADB 调试**，通过命令行推送安装（比流式 `adb install` 更稳定）：

```powershell
adb connect <电视IP>:5555
adb -s <电视IP>:5555 push LuminaTV-v1.0.0-armeabi-v7a-release.apk /data/local/tmp/lumina.apk
adb -s <电视IP>:5555 shell pm install -r /data/local/tmp/lumina.apk
adb -s <电视IP>:5555 shell rm -f /data/local/tmp/lumina.apk
```

3. 安装完成后可在电视设置中关闭 **ADB 调试**。

> 当前 Release 包针对 32 位 `armeabi-v7a` Android TV（Android 8.0 / API 26+）构建，兼容绝大多数老款及主流智能电视。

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

完整的性能实测指标、优化项明细与「症状 → 优化点 → 文件/回退」速查表见 [OPTIMIZATION_LOG.md](OPTIMIZATION_LOG.md)。
