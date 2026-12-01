# RHINE MUSIC DATABASE · Android Fork

**基于莱茵生命终端的音乐面板（Android 适配版）**

> [!NOTE]
> **移植与分支说明**：本仓库基于上游项目 **[MikeQu223/Rhine-Music-Database](https://github.com/MikeQu223/Rhine-Music-Database)**（`v1.3.25`）进行 Android 竖屏适配、性能优化与播放焦点增强（当前版本 **`v1.3.26`**）。完整保留原项目 [MIT License](LICENSE)、原作者及参考项目版权声明；桌面端与 iOS 原版发布请访问上游原仓库。
>
> 本 Git 源码仓库**不包含**第三方音源插件目录（`MusicBridge/local-plugins/`）；GitHub Releases 仅提供本项目面向 Android（`arm64-v8a`）编译与自测的打包产物。

本项目是对《明日方舟》特别映像「莱茵生命：访问」终端界面的非官方复刻。

界面使用 **Qt 6 / QML / C++** 构建，上游支持 macOS、Windows、Linux 与 iOS / iPadOS，本分支重点面向 **Android 9+（`arm64-v8a`，`minSdk 28`）** 使用场景进行适配与持续维护。

Rhine Music Database 提供插件化多来源检索、账号登录、播放、同步歌词、本地音乐与关联 MV（桌面端）。

默认内置支持**塞壬唱片**（官网音源）和**本地音乐**，第三方音乐来源可通过插件方式加载使用。

**音质和播放取决于账号权限；本项目不提供音乐下载。**

[Android 分支改动](#android-分支改动说明) · [界面预览](#界面预览) · [快速开始](#快速开始) · [功能列表](#功能列表) · [图形后端与渲染能力](#图形后端与渲染能力) · [从源码构建](#从源码构建) · [参考项目与上游来源](#参考项目与上游来源)

![面板总览](Assets/previews/panel.png)

## Android 分支改动说明

相对上游 `v1.3.25` 基线，本分支主要包含以下 Android 端专项修改（截至 `v1.3.26`）：

- **竖屏布局与开局引导精简**：默认采用 `sensorPortrait` 竖屏方向，开局动画精简为圆圈扫描段原速（`3.28s`）播放并在末尾平滑淡出衔接资料库场景。
- **滑动帧率与渲染开销优化**：Android 端改用单全屏触摸热区代理替换逐帧重建的 `Repeater`；纯 HUD 滑动时不触发 3D 场景重绘；全屏不透明页面（设置/发现/搜索等）自动遮挡剔除 3D 渲染；修复 `HudDirtyRect` / `Glyphs` 仿射裁剪栈，新增 12 MiB 字形位图缓存与视口外元件跳过。
- **TAA 崩溃与后台假死修复**：开启 Android `RHINE_SINGLE_PASS_MOTION=1` 与深度/运动矢量格式回退保护，修复 OpenGL ES 下启用 `TAA` 抗锯齿的启动崩溃；修复锁屏/下拉通知栏短暂失活触发表面释放造成的恢复卡死问题。
- **系统媒体控制与打断自动恢复**：补充纯白透明底单色状态栏/息屏媒体图标（`ic_stat_rhine`），支持通知栏与锁屏控制；同时兼容短暂音频焦点中断（`AUDIOFOCUS_LOSS_TRANSIENT`）及 Bilibili 等应用抢占永久焦点（`AUDIOFOCUS_LOSS`）在暂停/退出视频后经过防抖检查自动恢复播放，界面或通知栏手动暂停不误触发续播。
- **播放模式完善**：补齐列表循环、单曲循环、随机播放、顺序播放四种模式界面与 `playback-mode` 持久化，修复随机模式下“播放全部”从固定首曲起播的问题。

## 界面预览

<table>
  <tr>
    <td width="50%"><img src="Assets/previews/detail.png" alt="歌曲详情" /></td>
    <td width="50%"><img src="Assets/previews/lyrics.png" alt="同步歌词" /></td>
  </tr>
  <tr>
    <td align="center"><strong>歌曲详情</strong></td>
    <td align="center"><strong>同步歌词</strong></td>
  </tr>
  <tr>
    <td width="50%"><img src="Assets/previews/discover.png" alt="探索" /></td>
    <td width="50%"><img src="Assets/previews/list.png" alt="歌手页与曲目列表" /></td>
  </tr>
  <tr>
    <td align="center"><strong>探索</strong></td>
    <td align="center"><strong>歌手页与曲目列表</strong></td>
  </tr>
  <tr>
    <td width="50%"><img src="Assets/previews/tabmode_dark.png" alt="Tab Mode（暗色）" /></td>
    <td width="50%"><img src="Assets/previews/detail_dark.png" alt="歌曲详情（暗色）" /></td>
  </tr>
  <tr>
    <td align="center"><strong>Tab Mode（暗色）</strong></td>
    <td align="center"><strong>歌曲详情（暗色）</strong></td>
  </tr>
  <tr>
    <td width="50%"><img src="Assets/previews/queue.png" alt="播放队列" /></td>
    <td width="50%"><img src="Assets/previews/settings.png" alt="面板设置" /></td>
  </tr>
  <tr>
    <td align="center"><strong>播放队列</strong></td>
    <td align="center"><strong>面板设置</strong></td>
  </tr>
</table>

## 快速开始

### 获取应用

Android 安装包请前往本仓库 [GitHub Releases](https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases) 下载 `RhineMusicDatabase-vX.Y.Z-android-arm64-v8a.apk`；桌面端及 iOS 原版发布包请前往上游仓库 [MikeQu223/Rhine-Music-Database Releases](https://github.com/MikeQu223/Rhine-Music-Database/releases) 获取。源码构建产物位于：

| 平台         | 程序                                                         |
| ------------ | ------------------------------------------------------------ |
| Android arm64 | `output/RhineMusicDatabase-<构建标识>-android-arm64-v8a.apk` |
| macOS        | `output/RHINE MUSIC DATABASE.app`                            |
| Windows      | `output/RhineMusicDatabase-<构建标识>-Windows-x64-Setup.exe` |
| Linux        | `output/RhineMusicDatabase-<构建标识>-Linux-x86_64.AppImage` |
| iOS / iPadOS | `output/RhineMusicDatabase-<构建标识>-ios-unsigned.ipa`      |

> [!TIP]
> Android 端直接下载 `.apk` 侧载安装（要求 Android 9 / API 28 及以上，arm64-v8a 架构）。若从其它签名来源版本切换覆盖安装遇到签名冲突，请先卸载旧版后再安装。

> [!WARNING]
> 仅在确认桌面/移动端安装包来自对应可信 Releases 后执行以下命令。
>
> macOS 若提示应用已损坏，可移除隔离属性：
>
> ```sh
> xattr -r -d com.apple.quarantine '/Applications/RHINE MUSIC DATABASE.app'
> ```
>
> 随后前往「系统设置 → 隐私与安全性」允许打开。

Windows 运行 `RhineMusicDatabase-<构建标识>-Windows-x64-Setup.exe` 安装程序。

Linux 赋予执行权限后直接运行 AppImage。Qt 运行时、QML 模块、FFmpeg 与 Node 桥接都已随包提供：

```sh
chmod +x 'RhineMusicDatabase-<构建标识>-Linux-x86_64.AppImage'
./'RhineMusicDatabase-<构建标识>-Linux-x86_64.AppImage'
```

没有 FUSE 的环境（容器、部分滚动发行版）可追加 `--appimage-extract-and-run` 参数。

iOS / iPadOS 需要使用自签工具安装，推荐使用 [iloader](https://github.com/nab138/iloader)。

Linux 和 Windows 默认使用 FFmpeg 音频后端。Windows 设置 `QT_MEDIA_BACKEND=windows` 可临时使用原生后端。macOS 和 iOS / iPadOS 使用 AVPlayer 音频后端。



## 功能列表

勾选表示已实现；未勾选表示当前未实现，不代表承诺开发。

### 第三方音乐平台

- [x] 歌曲、专辑、歌单、歌手搜索与分页
- [x] 歌手歌曲分页与发行专辑
- [x] 扫码、手机短信验证码登录
- [x] 喜欢歌曲与收藏歌单、专辑、歌手
- [x] 创建、重命名、删除自己的歌单
- [x] 歌曲加入或移出歌单
- [x] 每日推荐、推荐歌单、排行榜、新专辑、分类歌单
- [x] 面板内播放与插件声明的官方客户端入口
- [x] 同步歌词与逐句滚动
- [x] 歌曲评论浏览：由支持评论 operation 的插件读取；塞壬唱片可匹配可用评论来源
- [x] 关联 MV 自动静音播放、独立窗口、视频版本选择、全屏与透明度调节
- [x] Windows 桌面壁纸模式、显示器选择、桌面进度控制与音乐频谱波浪
- [ ] 云盘、电台
- [ ] 音乐下载

### 本地音乐

- [x] 导入文件或递归导入文件夹并建立索引，支持 MP3、FLAC、M4A、MP4、AAC、OGG、Opus、APE、WAV、AIFF、WV、WMA、MPC
- [x] 读取标题、歌手、专辑、年份、时长、采样率与码率；无标签时从“歌手 - 歌名”文件名推断检索词
- [x] 同目录 `cover`、`folder` 或 `front` 图片优先，其次读取内嵌封面，封面缓存到应用数据目录
- [x] 同名 `.lrc` 歌词优先，其次内嵌歌词；本地歌词来源可选自动、本地或指定平台
- [x] 缺少歌词或封面时复用跨平台录音匹配补充，不改写音频标签或音乐文件
- [x] 按歌曲、歌手、专辑与文件夹分组浏览，支持本地检索
- [x] 面板内播放、播放队列与同步歌词
- [x] 按文件名、编码格式、采样率与码率近似匹配插件提供的音质档位
- [x] `.rhineignore` 或 `.foliaignore` 排除规则，支持 `*`、`?`、`**`、目录末尾 `/`、根路径前导 `/` 与 `!` 否定
- [x] 重新扫描、取消扫描；移除导入位置只删除索引，不删除磁盘文件
- [x] 离线时已导入的曲目、封面与本地歌词仍可播放

### 面板

- [x] 三维光盘盒、唱片与资料库动画
- [x] 原生全屏与窗口模式切换
- [x] 按歌手或专辑分组浏览已载入结果
- [x] 多来源插件直接选择与账号、请求、缓存隔离
- [x] 播放、暂停、切歌、进度与音量控制
- [x] 播放栏歌词入口、当前歌曲歌词页面、点击歌词跳转、单曲时间校准与离线歌词缓存
- [x] 播放队列、删除待播曲目、循环与随机播放
- [x] 搜索历史、播放历史与本机偏好保存
- [x] 亮色、暗色、跟随系统与减少动效
- [x] 音质选择、试听提示与可选替代音源
- [x] macOS 系统媒体按钮
- [x] macOS Apple Silicon、Linux x86_64 与 Windows x64 构建和打包
- [x] 歌曲关联 MV 自动播放（桌面端）

## 图形后端与渲染能力

| Platform     | Vulkan      | Direct3D 12 | OpenGL / GLES | Metal |
| ------------ | ----------- | ----------- | ------------- | ----- |
| Android      | 可选        | -           | ✅ （默认 OpenGL ES） | -     |
| Windows      | ✅ （默认） | ✅          | ✅            | -     |
| macOS        | -           | -           | -             | ✅    |
| iOS / iPadOS | -           | -           | -             | ✅    |
| Linux        | ✅ （默认） | -           | ✅            | -     |

| API         | FXAA   | SSAA   | MSAA   | TAA     | Upscaling        | Frame Generation |
| ----------- | ------ | ------ | ------ | ------- | ---------------- | ---------------- |
| Vulkan      | ✅     | 2x MAX | 8x MAX | ✅      | EASU + RCAS      | ✅               |
| Direct3D 12 | ✅     | 2x MAX | 8x MAX | ✅      | EASU + RCAS / FSR3 | ✅               |
| OpenGL      | ✅     | 2x MAX | 8x MAX | ✅      | EASU + RCAS      | -                |
| Metal       | -      | -      | -      | MetalFX | MetalFX Temporal | MetalFX          |

## 从源码构建

### 构建

**桌面端构建要求：** Qt 6.12+（含 Shader Tools、Multimedia）、CMake 3.24+、Ninja、Python 3、Node.js / npm 及对应平台的 C++ 编译器。官方 CI 统一使用 Qt 6.12.0 和 Node.js 26.11.1。Linux 额外需要 Qt 私有开发头文件。

克隆时请同步子模块（包含 FidelityFX SDK、DXC、glslang 等构建依赖）：

```
git clone --recurse-submodules <仓库地址>
```

**桌面端构建命令：**

```
npm ci
npm run build
npm test
npm run share
```

`QT_ROOT` 可指定 Qt kit 路径；`RHINE_NODE_BINARY` 和 `RHINE_NODE_LICENSE` 用于指定随应用打包的独立 Node.js 运行时。默认构建为 **core-only**，完整开发包可使用 `npm run build -- --plugins=full`。

**平台产物：**

- **Windows x64：** Inno Setup 安装程序（`.exe`），支持 D3D12 / FidelityFX FSR3。
- **macOS：** 使用 Xcode 工具链构建与打包。
- **Linux x86_64：** AppImage，默认采用 DwarFS 压缩；另支持 NixOS 原生构建（`nix-build`）。
- **iOS / iPadOS：** `npm run build:ios`，生成待签名的 IPA。
- **Android arm64：** `npm run build:android`，生成可侧载的 APK，最低支持 Android 9。

移动端需要对应的 Qt kit、SDK 及平台工具链。部分功能（如 FSR3）依赖完整子模块，缺失时可能被跳过或导致构建失败。

### 调试

默认使用 **Release** 构建，Linux 自动启用 LTO 优化（不可用时降级并告警）。CI 使用 `RHINE_REQUIRE_LTO=1` 强制要求 LTO。

可通过以下环境变量控制构建：

- `RHINE_BUILD_TYPE=Debug`：启用调试构建。
- `RHINE_VERSION=vX.Y.Z`：指定正式版本号；未设置时自动生成包含 Git SHA 和提交信息的开发版。
- `QT_ROOT` / `PYTHON`：指定 Qt 路径与 Python 命令。

**常用调试命令：**

```
npm run build     # 构建
npm test          # 运行离线测试
npm run preview   # QML 实时预览（需对应 Qt 工具）
```

`npm test` 覆盖播放状态、账号隔离、输入法交互、窗口行为、依赖锁定及打包资源等核心功能，但**无法替代真实账号、在线音源及跨平台实机测试**。

项目使用 Qt RHI 私有接口，升级 Qt 后需重新编译并验证兼容性。

## 数据与隐私

搜索、歌曲资料、扫码与个人音乐库请求发送至已安装音乐来源插件声明的 API 与图片域名。原始认证记录仅由 C++ 和 Node 桥处理：

- macOS：保存在钥匙串。
- Windows：通过 DPAPI 加密。
- Linux：保存在 `~/.local/share/RhineMusicDatabase/rhine.music.database/account.credential`，权限为 `0600`。

本项目没有自建的数据收集服务器、分析 SDK 或自动上传诊断功能。

登录为可选功能。应用不读取浏览器或官方客户端的登录信息。

## 参考项目与上游来源

- **[MikeQu223 / Rhine-Music-Database](https://github.com/MikeQu223/Rhine-Music-Database)**：本分支所基于的上游主项目（基线版本 `v1.3.25`），核心跨平台架构、音视频桥接与桌面/移动端框架均来自上游仓库。
- **[LBEILC / RhineLabUI](https://github.com/LBEILC/RhineLabUI)**：特别感谢原界面、模型与场景作者，版权声明随项目保留。
- **[LyricsX](https://github.com/MxIris-LyricsX-Project/LyricsX)**：歌词获取、解析与显示分层参考。
- **[LyricsKit](https://github.com/MxIris-LyricsX-Project/LyricsKit)**：LRC、YRC、KRC 格式解析移植，`MusicBridge/lyrics-format.cjs` 单独采用 MPL-2.0，固定版本与许可随包保留。
- **[Lyrimuse](https://github.com/Yudaotor/lyrimuse)**：统一时间轴、歌词同步与录音版本匹配思路参考。

## 声明与许可

本项目在开发过程中广泛使用了 AI 辅助，仍可能存在细微或不易察觉的问题。如遇到问题，欢迎通过 Issue 反馈。

本项目保留 [MIT License](LICENSE) 与原作者版权声明。第三方字体、Qt 和依赖分别遵循各自许可证；相关许可随部署包保留。

《明日方舟》、莱茵生命及其名称、标志与原作视觉设计的相关权利归各自权利人所有。本项目为非官方衍生作品，项目的 MIT 许可不代替第三方内容的授权。
