# Lumina TV 产品路线与 TODO

核心定位：**体量小 · 性能高 · 适配强** 的轻量 Android TV 媒体客户端（单 ABI Release 包控制在 `8 MB` 以内）。

## v1.1.0 —— 公网 Emby 完善版 + 双 ABI 发布
- [x] 抽象 `MediaServerClient` 接口层（为多平台扩展打底）
- [x] 反代子路径兼容（自动规整 `https://host/emby/`、`/proxy/emby` 等地址，避免重复拼接 `/emby/emby/`）
- [x] 多服务器 / 多账号管理（支持列表展示、一键切换、删除、新增，并无缝兼容旧版单会话迁移）
- [x] 外挂字幕动态挂载（自动识别 Emby `IsExternal` `.ass` / `.srt` / `.vtt` 并挂载到 Media3 + `libass`）
- [x] 公网服策略适配（可切换关闭本地全量片单缓存改走纯服务端搜索；可选 `Lumina TV` / `Emby Android` / `Infuse` 客户端标识与 `User-Agent`）
- [x] 双 ABI 独立分包发布（`armeabi-v7a` + `arm64-v8a`，单包均 `< 8 MB`）

## v1.2.0 —— 原生支持 Jellyfin
- [x] 新增 `JellyfinApiClient` 实现 `MediaServerClient`（无 `/emby` 路径前缀与字段差异兼容）
- [x] 登录/扫码页支持自动探测 Emby / Jellyfin 服务器类型
- [x] 复用现有 UI、拼音/模糊搜索、多季串联与播放器，保持零额外 `.so` 增量

## v1.3.0 —— 液态玻璃 UI、全屏 Hero 首页与分类发现
- [x] 自适应液态玻璃 UI（Android 8–11 零开销高光折射玻璃 + Android 12+ 硬件动态模糊开关）
- [x] 沉浸式全屏 Hero 首页（上固定 Hero 舞台 + 下半屏独立裁边滚动视口 + 顶对齐焦点锚点）
- [x] 推荐 / 随机发现 / 我的收藏 / 分库多海报墙与独立「媒体库」板块
- [x] 「分类发现」页与媒体库内类型（Genre）/ 标签（Tag）四维筛选
- [x] 顶部导航右上角圆形玻璃设置齿轮图标 & 播放页 OSD 右上角时钟
- [x] 局域网自动发现增强（子网定向广播、`MulticastLock`、双轮探测、模拟器探测）
- [x] 移除 `material-icons-extended` 改用轻量内联图标库 `LuminaIcons`

## v1.4.0 —— 数据源扩展与播放细节增强
- [ ] 视反馈接入 **Plex**（支持 TV 端 PIN 码扫码登录）或 **WebDAV / AList（OpenList）轻量目录直播**
- [ ] 多版本片源切换（4K / 1080P / 不同压制版本 `MediaSource` 选择）
- [ ] 全屏播放页片头片尾快捷跳过按钮与合集/收藏夹视图
- [ ] 可选正式签名 Release 密钥配置（CI / GitHub Actions 自动构建）
