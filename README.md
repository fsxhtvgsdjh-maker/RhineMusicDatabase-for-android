# RHINE MUSIC DATABASE · Android

**基于莱茵生命终端的音乐面板（Android 竖屏适配版）**

> [!NOTE]
> **移植与上游来源声明**：本项目基于上游 **[MikeQu223/Rhine-Music-Database](https://github.com/MikeQu223/Rhine-Music-Database)**（`v1.3.25`）针对 **Android 手机竖屏场景**进行专项适配、性能优化与播放焦点增强（当前版本 **`v1.3.26`**）。仓库完整保留原项目 [MIT License](LICENSE) 及相关参考项目版权声明；Windows / macOS / Linux / iOS 原版发布请前往上游仓库获取。
>
> 本 Git 源码仓库**不包含**第三方音源插件目录（`MusicBridge/local-plugins/`）；Releases 仅发布面向 **Android（`arm64-v8a`）** 编译并实测的签名 APK。

本项目是对《明日方舟》特别映像「莱茵生命：访问」终端界面的非官方复刻，基于 **Qt 6 / QML / C++** 与内嵌 Node.js 桥接运行在 **Android 9 及以上（`arm64-v8a`，`minSdk 28`）** 设备上。

应用默认内置**塞壬唱片**（官网音源）与**本地音乐**管理，支持通过第三方插件扩展多平台检索、同步歌词、歌单与播放队列控制。**音质和播放取决于账号权限；本项目不提供音乐下载。**

[Android 改动](#android-分支改动说明) · [实机预览](#界面预览) · [下载安装](#下载与安装) · [功能说明](#功能列表) · [图形能力](#图形后端与渲染能力) · [源码构建](#从源码构建android) · [上游与致谢](#参考项目与上游来源)

---

## Android 分支改动说明

相对上游 `v1.3.25` 基线，本仓库目前包含以下 Android 专项适配与修复（截至 `v1.3.26`）：

- **竖屏布局与开局引导精简**：默认锁定 `sensorPortrait` 竖屏布局，开局引导精简为圆圈扫描段原速播放（`3.28s`）并在末尾平滑淡出衔接主档案界面。
- **滑动帧率与渲染性能提升**：Android 端改用全屏单触摸代理替代每帧重建 `Repeater`；纯 HUD 滑动跳过 3D 场景重绘；全屏不透明页面（设置 / 发现 / 搜索等）自动遮挡剔除 3D 渲染；修复 `HudDirtyRect` 与 `Glyphs` 仿射裁剪栈，新增 12 MiB 字形位图缓存与视口外元素裁剪。
- **TAA 抗锯齿崩溃与切后台假死修复**：开启 Android `RHINE_SINGLE_PASS_MOTION=1` 与深度/运动矢量格式回退保护，修复 OpenGL ES 下开启 `TAA` 抗锯齿的启动闪退；修复锁屏、下拉通知栏短暂失活拆表面引发的恢复卡死问题。
- **系统媒体控制与 Bilibili 等打断自动恢复**：新增纯白透明底单色状态栏/息屏图标（`ic_stat_rhine`），支持锁屏与通知栏媒体控制；除系统短暂焦损（`AUDIOFOCUS_LOSS_TRANSIENT`）外，还针对 Bilibili 等直接申请 `AUDIOFOCUS_GAIN` 抢占焦点的视频应用，在对方停止或视频内暂停放音并稳定静默 `1200ms` 后自动重获焦点续播（切回前台同样可在 `350ms` 校验空闲后自动恢复，界面/通知栏/拔耳机手动暂停绝不误恢复）。
- **播放模式完善**：补齐列表循环、单曲循环、随机播放、顺序播放界面指示与 `playback-mode` 持久化，修复随机模式下「播放全部」固定从首曲起播的问题。

---

## 界面预览

以下为 Android 端竖屏实机截图：

<table>
  <tr>
    <td width="50%"><img src="Assets/previews/android_archive.png" alt="音乐资料库与 3D 档案" /></td>
    <td width="50%"><img src="Assets/previews/android_detail.png" alt="歌曲详情与 3D 唱片盒" /></td>
  </tr>
  <tr>
    <td align="center"><strong>音乐资料库（3D 档案）</strong></td>
    <td align="center"><strong>歌曲详情与播放控制</strong></td>
  </tr>
  <tr>
    <td width="50%"><img src="Assets/previews/android_lyrics.png" alt="同步歌词界面" /></td>
    <td width="50%"><img src="Assets/previews/android_settings.png" alt="面板设置页" /></td>
  </tr>
  <tr>
    <td align="center"><strong>同步歌词界面</strong></td>
    <td align="center"><strong>面板与音频设置</strong></td>
  </tr>
</table>

---

## 下载与安装

请前往本仓库 **[GitHub Releases](https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases)** 下载对应版本的 `RhineMusicDatabase-vX.Y.Z-android-arm64-v8a.apk` 侧载安装。

- **系统要求**：Android 9.0（API 28）及以上、`arm64-v8a` 架构、支持 OpenGL ES 3.0+。
- **音频与保活后端**：使用 Android 原生 `MediaPlayer` 输出音频，并通过 `RhineMediaService` 前台媒体服务维护通知栏卡片、锁屏元数据与音频焦点调度。
- **覆盖升级提示**：本仓库 Releases 安装包由维护者统一调试密钥签名；若你手机上先前装过其他来源、不同签名证书或高版本号的 APK，覆盖安装报错时请先卸载旧版本再安装。
- **其他平台**：Windows / macOS / Linux / iOS 安装包请前往上游仓库 **[MikeQu223/Rhine-Music-Database Releases](https://github.com/MikeQu223/Rhine-Music-Database/releases)** 下载。

---

## 功能列表

勾选表示当前 Android 版已实装可用；未勾选表示尚未提供或属于上游桌面端特性，不代表后续承诺开发。

### 音乐来源与在线检索

- [x] 内置塞壬唱片（官网曲库）与第三方来源插件扩展加载
- [x] 歌曲、专辑、歌单、歌手检索与分页浏览
- [x] 扫码、短信验证码登录与各平台账号/缓存隔离（取决于所用插件能力）
- [x] 推荐歌单、每日推荐、排行榜、新专辑、分类歌单与歌手页
- [x] 同步歌词显示、逐句滚动、点击歌词跳转、单曲时间偏移校准与离线歌词缓存
- [x] 歌曲收藏、歌单管理与评论浏览（取决于对应来源插件支持）
- [ ] 云盘、电台
- [ ] 音乐下载

### 本地音乐

- [x] 导入音频文件或递归导入本地目录并建立索引（支持 MP3、FLAC、M4A、MP4、AAC、OGG、Opus、APE、WAV、AIFF、WV、WMA、MPC）
- [x] 读取内嵌标签与同目录/内嵌封面，无标签时按「歌手 - 歌名」推断检索词
- [x] 同名 `.lrc` 与内嵌歌词优先加载，支持跨来源匹配补充封面/歌词而不修改原文件
- [x] 按歌曲、歌手、专辑与文件夹分组浏览，支持 `.rhineignore` / `.foliaignore` 过滤规则
- [x] 离线环境下已导入本地曲目、封面与歌词正常播放

### Android 面板与系统特性

- [x] 竖屏 3D 光盘盒、唱片与资料库交互动画
- [x] 列表循环、单曲循环、随机播放、顺序播放（含偏好持久化）
- [x] 系统状态栏 / 锁屏单色图标与媒体控制通知（上一曲 / 播放暂停 / 下一曲 / 进度拖拽）
- [x] 蓝牙/耳机断开防外放自动暂停，通话/语音/视频 app（如 Bilibili）打断后自动恢复播放
- [x] 亮色、暗色、跟随系统主题与减少动效选项
- [ ] 关联 MV 独立浮窗与桌面壁纸频谱模式（上游桌面端特性，Android 暂不启用）

---

## 图形后端与渲染能力

| 平台 | 图形后端 | 抗锯齿与后处理 |
| --- | --- | --- |
| **Android (`arm64-v8a`)** | **OpenGL ES 3.0+**（默认） / Vulkan（可选） | `FXAA`、`MSAA`、`TAA`（已适配 ES 运动矢量与格式回退）、`EASU + RCAS` |

> 上游仓库桌面与 Apple 平台支持 Vulkan / Direct3D 12（含 FSR3）/ Metal，详细说明可参见上游仓库原文档。

---

## 从源码构建（Android）

完整构建原理、环境变量与打包细节见仓库内 [docs/ANDROID.md](docs/ANDROID.md)。

### 前置依赖

- **Qt 6.12.0 Android (`android_arm64_v8a`)**：含 `qtbase`、`qtshadertools`、`qtdeclarative`、`qtsvg`、`qtmultimedia`（可按 [docs/ANDROID.md](docs/ANDROID.md) 从子模块交叉编译，或使用本地已部署的 Qt 6.12 Android kit）。
- **Android SDK & NDK**：建议 `platforms/android-36`、`build-tools/36.0.0`、`NDK` r27+。
- **JDK**：JDK 17–21（推荐 **JDK 21**，不兼容过高的 JDK 27）。
- **其他工具**：CMake 3.24+、Ninja、Python 3、Node.js / npm。
- **插件包准备**：仓库默认构建脚本 [scripts/build-android.cjs](scripts/build-android.cjs) 传入 `--plugins=netease`，若本地源码树未放置对应插件，需先自行准备 `MusicBridge/local-plugins/<id>/` 或按需调整打包参数。

### 构建命令示例

```powershell
# 1. 拉取代码并同步子模块
git clone --recurse-submodules https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android.git
cd RhineMusicDatabase-for-android
npm ci

# 2. 体检 Android 构建环境依赖
npm run build:android -- --check

# 3. 运行离线单元测试与工程校验
npm test

# 4. 构建并签名 Release APK（按本机实际路径设置环境变量）
$env:RHINE_ANDROID_QT = "<你的 Qt 6.12.0\android_arm64_v8a 路径>"
$env:ANDROID_SDK_ROOT = "<你的 Android SDK 路径>"
$env:JAVA_HOME = "<你的 JDK 21 路径>"
$env:RHINE_VERSION = "v1.3.26"
$env:RHINE_DEBUG_KEYSTORE = "<你的调试/发布 keystore 路径>"
$env:RHINE_DEBUG_ALIAS = "<keystore alias>"

npm run build:android
```

打包产物位于 `output/RhineMusicDatabase-v1.3.26-android-arm64-v8a.apk`，脚本会自动调用 `scripts/audit-android.py` 校验 ABI、权限清单、竖屏声明与签名信息。

---

## 数据与隐私

- 搜索、曲库与登录请求仅发送至已启用音源插件声明的对应平台接口。
- 凭据信息仅由本地 C++ 与 Node 桥接处理，保存在 Android 应用私有数据目录的 `account.credential` 中，不读取其他客户端登录态。
- 本应用不含任何自建收集服务器、分析统计 SDK 或自动诊断上传功能，登录完全可选。

---

## 参考项目与上游来源

- **[MikeQu223 / Rhine-Music-Database](https://github.com/MikeQu223/Rhine-Music-Database)**：本分支所基于的上游主项目（基线 `v1.3.25`），跨平台架构、音视频桥接与桌面/移动端底座均源自上游仓库。
- **[LBEILC / RhineLabUI](https://github.com/LBEILC/RhineLabUI)**：原界面、3D 模型与视觉场景作者，版权声明随项目保留。
- **[LyricsX](https://github.com/MxIris-LyricsX-Project/LyricsX)**：歌词获取、解析与显示分层参考。
- **[LyricsKit](https://github.com/MxIris-LyricsX-Project/LyricsKit)**：LRC、YRC、KRC 格式解析移植（`MusicBridge/lyrics-format.cjs` 保留 MPL-2.0）。
- **[Lyrimuse](https://github.com/Yudaotor/lyrimuse)**：统一时间轴、歌词同步与录音匹配思路参考。

## 声明与许可

本项目在开发与适配过程中广泛使用了 AI 辅助，仍可能存在细微问题，欢迎通过 Issue 反馈。

本项目严格保留上游 [MIT License](LICENSE) 与原作者版权声明；第三方字体、Qt、nodejs-mobile 与相关开源依赖分别遵循各自许可证并随包保留声明。

《明日方舟》、莱茵生命及其名称、标志与原作视觉设计的相关权利归各自权利人所有。本项目为非官方衍生作品，项目的 MIT 许可不代替第三方内容授权。
