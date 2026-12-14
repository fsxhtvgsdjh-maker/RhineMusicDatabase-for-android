# RMDKOTLIN · RHINE MUSIC DATABASE for Android

**基于莱茵生命终端的音乐面板（Android 竖屏 · 纯 Kotlin + Jetpack Compose 重写版）**

> [!NOTE]
> **移植与上游来源声明**：本项目基于上游 **[MikeQu223/Rhine-Music-Database](https://github.com/MikeQu223/Rhine-Music-Database)**（`v1.3.25`）针对 **Android 手机竖屏场景**重写与增强。当前开发线为 **`RMDKOTLIN V3.2`（versionCode 144）**，最近发布版为 `V3.1`。**Kotlin 工程已位于仓库根**（`app/`、`build.gradle.kts`、`settings.gradle.kts`），包名 `com.rmdkotlin.app`。仓库完整保留原项目 [MIT License](LICENSE) 及相关参考项目版权声明；Windows / macOS / Linux / iOS 原版发布请前往上游仓库获取。
>
> 上游 Qt 6 / QML / C++ 实现已整体收进 [`legacy-qt/`](legacy-qt/)（含 `Qt/`、`CMakeLists.txt`、`cmake/`、`MusicBridge/`、`third_party/`、`vendor/`、`generated/` 等，历史发布线 `RMD4A.V1.3.33`），仅作对照与资源来源，不再参与构建；**仓库根即 Kotlin 安卓工程，正式包由它产出**。
>
> 本 Git 源码仓库**不包含**第三方音源插件目录（`legacy-qt/MusicBridge/local-plugins/`）；Releases 发布面向 **Android（`arm64-v8a`）** 编译并实测的正式签名 APK。

本项目是对《明日方舟》特别映像「莱茵生命：访问」终端界面的非官方复刻。Kotlin 发布线运行在 **Android 9 及以上（`arm64-v8a`，`minSdk 28`）**，界面为 Jetpack Compose，3D 档案为 OpenGL ES 3.0，音频走 Media3 / ExoPlayer。

四个在线音源（网易云 / QQ / 酷狗 / 波点）的协议均为**纯 Kotlin 实现**，逐接口对标上游插件，运行时不依赖 Node.js。应用默认内置**塞壬唱片**（官网音源）与**本地音乐**管理。**音质和播放取决于账号权限；本项目不提供音乐下载。**

[版本改动说明](#android-分支改动说明) · [实机预览](#界面预览) · [下载安装](#下载与安装) · [功能说明](#功能列表) · [图形能力](#图形后端与渲染能力) · [源码构建](#从源码构建android) · [上游与致谢](#参考项目与上游来源)

---

## Android 分支改动说明

### `V3.2`（当前开发线）

- **仓库重组**：Kotlin 工程从 `android-kotlin/` 提到**仓库根**，上游 Qt 实现整体收进 `legacy-qt/`，重复的 `Kotlin/` 源码树删除。Gradle 的 `repoRoot` 随之改为 `rootProject.projectDir`（签名密钥与 `output/android-resources/` 仍按仓库根定位）；Qt 的两个 CI 工作流改为仅手动触发。
- **修长视频打断后不自动恢复播放**：原状态机有 30 分钟硬上限，超时后既不轮询也不清状态。改为前 5 分钟 600ms、之后 5s 轮询且永不停止；焦点重试 5×1s 放宽到 12×2.5s，重试耗尽不再永久放弃，改为等下一次「外部出声→安静」窗口或切回前台。**长视频场景仍需真机 + B 站验证。**
- **性能**：删掉音频线程上无人读取的 RMS 累加；淡变稳态（增益 1.0）改整块拷贝，不再逐样本乘 1；删掉只写不读的 `currentIsCached` 及其每 250ms 抢 SimpleCache 锁的轮询；`fps` 等 HUD 专用状态与 `positionMs` 按实际消费方门控，消除无 HUD 时每秒 4 次的全体重组。
- 载入歌单落点改为「当前歌单」栏；播放方式持久化；发现页状态行常驻。
- 单测 157 项 0 失败。

### `V3.1`

- 修长视频打断恢复的状态机上限（见上）；两棵源码树同步；V2.4~V3.0 的改动一并入库。已发布。

### `V3.0`

- **喜欢（红心）在所有平台都能用，且与「喜欢的歌曲」栏一致**：酷狗红心写入账号官方「我喜欢」云歌单（`is_def=2`），取消按歌单内 `fileid` 删除；QQ 读系统歌单 `dirId=201`、波点读 `service/playlist/fond`，两者与各自的写接口同源；塞壬唱片 / 本地音乐按本地红心清单过滤。网易云不再用热歌顶替「喜欢的歌曲」。
- **QQ 音乐检索修复**：登录态下原先固定走 `search_type=0`，实测该分支恒返回空；现统一用 `7`，登录 / 未登录都能出结果。
- **详情页与正在播放的曲目对齐**：从播放条进详情页时会把资料库切回播放所在的那一栏，标题、序号、CD 盒贴纸不再自相矛盾；喜欢提示条下移，避开挖孔摄像头。
- **发现页一致性**：网易云首标签「推荐歌单」恢复为个性化推荐（登录后不再被账号歌单顶替）；从发现页载入歌单同样有「已载入歌单」横幅；QQ / 酷狗 / 波点不再显示与「排行榜」内容完全重复的「雷达歌单」标签。
- **检索行的心形对所有平台开放**（与详情页 / 歌词页一致），「加入歌单」仍只对有账号的平台开放；波点没有歌单收藏写接口，因此不再显示点了必然失败的收藏心形。
- 设置页二级操作重新有可见反馈；单测 154 项。

### `V2.5`

- **酷狗「搜索结果 → 歌单」取不到曲目修复**：酷狗搜索接口返回的条目里约有一成 `specialid=0`（无效值），此前解析器把它当有效值去请求歌单接口，必然拿不到曲目（提示「暂无可播曲目」）。现在这类歌单改按 `global_collection_id` 走公开歌单接口取轨，`specialid` 有效但取空时同样自动回退。
- **载入歌单回到资料库落在「我的歌单」**：默认配置下第 2 栏是「每日推荐」，此前载入歌单后仍停在「每日推荐」。现在进入歌单语境时第 2 栏按「我的歌单」呈现并高亮（上游第 2 栏本就是「每日推荐 / 我的歌单」二选一），离开歌单语境后自动恢复你原本的设置，不会改写已保存的偏好。搜索载入与「从我的歌单选择」两条路径一致生效，酷狗 / QQ / 网易云均已实测。

### `V2.4`

- **载入歌单后回到资料库，停在「我的歌单」栏并高亮它**：此前载入歌单只会把资料库留在原栏（甚至被「搜索结果」栏顶掉），现在统一落到「我的歌单」——该栏在「设置 → 04 资料库显示 → 第 2 栏」选「我的歌单」时可见；没有这一栏时才会避开会被歌单顶掉的搜索结果栏。网易云 / QQ / 酷狗 / 波点四个平台均已实测通过。
- **发现页版式对齐上游 iOS / 窄屏实现**（上游 `legacy-qt/Qt/src/ResponsiveHudPages.cpp`）：页眉换成终端页眉（`RHINE LAB` / `AUDIO TERMINAL` / `RL–004` + 琥珀编号块 + `DISCOVER / 音乐观察` + 通栏细线）并固定不随内容滚走；精选卡按上游重排（80×80 封面右置、标题宽 162、纯墨字「▶ 全部」）；双列网格改为 144 封面 + 封面右侧序号条 + 行距 196；工具 chip 补上选中态；标签行随内容滚动。Android 独有的收藏心形、加载更多与分类选择器全部保留。

### `V2.3`

- **USB DAC 直通输出**：检测到外接 USB DAC 时走原生 PCM 直通，绕过系统重采样。
- **歌单曲目编辑修复**：详情页从歌单移除歌曲的链路修正。

### `V2.2`

- **歌曲详情页新增歌单键**：与喜欢键同尺寸并排。当前歌曲不在当前歌单时显示「收藏到歌单」，点击选择目标歌单；已在歌单里时显示「移除该歌曲」，点击直接移出。删曲支持网易云与酷狗。
- **设置二级菜单不再闪**：过渡容器改为占满视口、滚动放进每一页（高度恒定，不再有两页半透明叠加发暗），动画放慢到 400ms 并带方向；去掉「返回设置」行，返回统一走系统返回键 / 手势。
- **二级菜单里按系统返回回到设置分类列表**，而不是退回资料库。

### `V2.1`

- **上游插件对齐（酷狗）**：补齐评论（热门 / 最新两条接口）、楼层回复、搜索联想、歌手专辑、每日推荐 / 新专辑 / 分类歌单三个发现页页签；歌单支持新建、重命名、删除、加歌、删曲、收藏 / 取消收藏。
  - 新建后按 `0/300/900/1800ms` 重试读回列表——云歌单列表会晚于写入回执更新，此前表现为「创建看着失败」。
  - 重命名走通用云请求：**原始密文体 + 无 signature + 回传列表 `total_ver`**，与 `delete_list` 的 Base64 形态不同。
  - 鉴权失效码 `20017/20018/51002` 与「需在官方客户端完成验证」`20028` 单独提示；`Set-Cookie` 里的 `dfid` 回写落盘；加载平台数据前先调 `/v5/login_by_token` 续期。
- **网易云听歌上报**：播放状态中继（weapi `/api/relay/play/state/submit`）+ 听歌时长明细（NCBL 加密 clientlog）。真实播放满 3 秒起报，之后每 30 秒报进度，切歌 / 离开补结算。NCBL 的 ChaCha20 通过 RFC 8439 标准向量校验，封包与上游 JS 逐字节比对。
- **设置二级菜单**：12 个分类入口（编号 + 摘要），点进去只显示该项设置，顶部可返回；长标题收短，不再四行换行。
- **界面切换动画**：主导航页签按序号方向滑动 + 淡入淡出，设置一二级之间淡入横移；尊重「减少动效」。
- **界面大小无级调节**：70%–150% 滑杆，`LocalDensity` + 设计稿 `unit` 同步缩放。
- **CD 盒正面图集分辨率**：低 1024² / 高 2048² 可切换（重启生效），高分辨率丝印更锐利。
- **歌单曲目顺序**：正序（接口原序）/ 倒序可选。
- **搜索结果操作改图标**：缓存 / 喜欢 / 歌单 / 评论四个图标，心形与发现页、歌词页、详情页共用同一套路径。
- **评论头像加载**、**评论时间解析**。
- **入口按真实能力收口**：评论只对已实现的网易云 / 酷狗开放，不再给 QQ / 波点一个永远空的面板。

### `V2.0`

- 修复酷狗云歌单解析（`/v7/get_all_list` 的行在 `data.info`、`/v4/get_list_all_file_v3` 的行在 `data.songs/songlist/info`），此前请求成功但列表永远为空。
- 补齐酷狗歌单收藏 / 取消收藏写接口；公开歌单 id 改用 `gid`。

### `V1.9` 及更早

四平台接口对照插件逐项修正、长歌单名压红心修复、资料库顶部黑块根因修复（清屏色=雾色）、网络中断后重播续位、导出已缓存音乐、界面音效改走媒体流等。逐版细节见 [HANDOVER.md](HANDOVER.md)。

### Qt 历史发布线（`RMD4A.V1.3.33`）

包名 `com.rmd4a.app`，Qt 6 / QML / C++ + 内嵌 Node 桥接，含 Vulkan 可选后端、左 4 右 8 全视野 CD 细节、缩回自转开关等。源码与构建脚本仍在仓库内，可与 Kotlin 版并存安装。

---

## 界面预览

以下为 Android 端竖屏实机截图（V2.5 开发线，均取自 MuMu 模拟器 1216×2688 实跑）：

<table>
  <tr>
    <td width="50%"><img src="Assets/previews/android_archive.png" alt="音乐资料库与 3D 档案" /></td>
    <td width="50%"><img src="Assets/previews/android_discover.png" alt="发现页：精选档案与榜单" /></td>
  </tr>
  <tr>
    <td align="center"><strong>音乐资料库（3D 档案）</strong></td>
    <td align="center"><strong>发现页 · 精选与榜单</strong></td>
  </tr>
  <tr>
    <td width="50%"><img src="Assets/previews/android_detail.png" alt="歌曲详情与 3D 唱片盒" /></td>
    <td width="50%"><img src="Assets/previews/android_lyrics.png" alt="同步歌词界面" /></td>
  </tr>
  <tr>
    <td align="center"><strong>歌曲详情与播放控制</strong></td>
    <td align="center"><strong>同步歌词界面</strong></td>
  </tr>
  <tr>
    <td width="50%"><img src="Assets/previews/android_settings.png" alt="面板设置页" /></td>
    <td width="50%" align="center"><strong>面板与音频设置</strong><br /><br /><strong>▶ 介绍视频</strong><br /><a href="Assets/previews/rmdkotlin-promo.mp4">RMDKOTLIN V2.4 介绍视频（MP4 · 720×1600）</a></td>
  </tr>
</table>

---

## 下载与安装

请前往本仓库 **[GitHub Releases](https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases)** 下载 `RMDKOTLIN.V3.0-android-arm64-v8a-signed.apk` 侧载安装。

- **系统要求**：Android 9.0（API 28）及以上、`arm64-v8a` 架构、支持 OpenGL ES 3.0+。
- **音频后端**：Media3 / ExoPlayer 输出，`RhineMediaService` 前台媒体服务维护通知栏卡片、锁屏元数据与音频焦点调度。
- **包名与并存**：Kotlin 版为 `com.rmdkotlin.app`（显示名 `RMDKOTLIN`），与 Qt 版 `com.rmd4a.app` 可并存安装。发布包使用统一发布密钥（`CN=RMDKOTLIN`），若曾安装不同签名密钥的构建需先卸载旧包。
- **其他平台**：Windows / macOS / Linux / iOS 安装包请前往上游仓库 **[MikeQu223/Rhine-Music-Database Releases](https://github.com/MikeQu223/Rhine-Music-Database/releases)** 下载。

---

## 功能列表

勾选表示当前 Kotlin 版已实装并在设备上验证；未勾选表示尚未提供，不代表后续承诺开发。

### 音源与检索

- [x] 六个音源：网易云 / QQ / 酷狗 / 波点 / 塞壬唱片 / 本地音乐，账号与缓存按平台隔离
- [x] 纯 Kotlin 协议实现（weapi/eapi、musicu.fcg + VKey、gateway Android 签名、kuwo 直连），运行时不依赖 Node
- [x] 歌曲 / 专辑 / 歌单 / 歌手检索与分页；酷狗搜索联想
- [x] 扫码、账号密码、短信验证码登录
- [x] 发现页：排行榜、每日推荐、新专辑、分类歌单、雷达歌单、我的歌单、收藏歌单、历史（按平台裁剪）
- [x] 发现页版式对齐上游 iOS / 窄屏实现：终端页眉、精选档案卡、双列封面网格、工具 chip 选中态
- [ ] 云盘、电台、MV 浮窗
- [x] 音乐下载

### 歌单与收藏

- [x] 网易云：新建 / 重命名 / 删除 / 加歌 / 删曲 / 收藏
- [x] 酷狗：新建 / 重命名 / 删除 / 加歌 / 删曲 / 收藏公开歌单
- [x] 歌单曲目正序 / 倒序切换
- [x] 载入歌单后回到资料库，停在「我的歌单」栏并高亮它（网易云 / QQ / 酷狗 / 波点均已实测）
- [x] 单曲喜欢 / 取消喜欢（不支持服务端写入的平台落本地收藏）
- [ ] QQ / 波点歌单写操作

### 播放与歌词

- [x] 列表循环 / 单曲循环 / 随机 / 顺序，偏好持久化
- [x] 同步歌词、逐句滚动、点击跳转、时间偏移校准、翻译与逐字高亮、离线缓存
- [x] 切歌 / 暂停 / 恢复淡入淡出与输出增益
- [x] 手动缓存与「导出已缓存音乐」，独立配额
- [x] 加载失败自动重试与回退已缓存
- [x] USB DAC 直通输出（外接 DAC 时绕过系统重采样）
- [x] 网易云听歌时长上报（播放状态 + 明细日志）

### 评论

- [x] 网易云评论（热门 / 最新）
- [x] 酷狗评论（热门 / 最新）与楼层回复
- [x] 评论头像与时间
- [ ] QQ / 波点评论

### 本地音乐

- [x] MediaStore 扫描本机音频与内嵌封面
- [x] 无标签时按「歌手 - 歌名」推断检索词，跨来源补封面 / 歌词而不修改原文件
- [x] 离线环境下本地曲目、封面与歌词正常播放

### 界面与系统

- [x] 竖屏 3D 光盘盒 / 唱片 / 资料库交互，莱茵与透明两套场景主题
- [x] 资料库栏位可配置（第 1~4 栏与搜索栏内容），每个栏位对应 3D 机架上一栏
- [x] 设置二级菜单、界面大小无级调节、CD 盒正面图集高低分辨率
- [x] 界面切换动画与「减少动效」开关
- [x] 亮色 / 暗色 / 跟随系统
- [x] 通知栏与锁屏媒体控制；蓝牙断开防外放暂停；其它 app 抢占焦点后自动恢复
- [x] 本项目更新检查（对比 Releases 与当前版本）

---

## 图形后端与渲染能力

| 发布线 | 图形后端 | 抗锯齿与后处理 |
| --- | --- | --- |
| **Kotlin（当前，`arm64-v8a`）** | **OpenGL ES 3.0** | `FXAA`、`SSAA`、`TAA`（亚像素抖动 + 历史累积 + 邻域夹紧）、`FSR1`（EASU + RCAS） |
| Qt 历史线 | OpenGL ES 3.0+ / Vulkan（可选） | `FXAA`、`MSAA`、`TAA`、`EASU + RCAS` |

> 上游仓库桌面与 Apple 平台支持 Vulkan / Direct3D 12（含 FSR3）/ Metal，详见上游文档。

---

## 从源码构建（Android）

### Kotlin 发布线（当前）

前置：**JDK 21**、**Android SDK**（`platforms/android-36`、`build-tools/36.0.0`）、Python 3（仅在需要重新烘焙 3D 图集时）。

```bash
git clone https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android.git
cd RhineMusicDatabase-for-android

export JAVA_HOME="<你的 JDK 21 路径>"
./gradlew :app:testDebugUnitTest      # 单元测试
./gradlew :app:assembleRelease        # 正式签名包
```

- 产物：`app/build/outputs/apk/release/app-release.apk`。
- 签名：仓库根存在 `RMDKOTLIN-release.key` 与 `RMDKOTLIN-release.key.password.key` 时自动启用发布签名，否则回落调试签名。
- 3D 资源来自 `output/android-resources/`，由 `scripts/bake-archive-lighting.py` 离线烘焙；设 `RHINE_BAKE_ATLAS_HI=1` 另出 2048² 高分辨率表面图集。
- 逐版改动、已知问题与验证记录见 [HANDOVER.md](HANDOVER.md)。

### Qt 历史线（已归档，不再维护）

Qt 实现已收进 `legacy-qt/`，**当前仓库布局下无法直接构建**：`CMakeLists.txt`、`cmake/`、
`third_party/` 等仍按旧的仓库根布局互相引用，`.github/workflows/desktop.yml` 与
`publish.yml` 也已改为仅手动触发。要恢复桌面构建，需先把这些路径迁到 `legacy-qt/` 下。

以下为归档前的原始步骤，仅作参考。完整构建原理与环境变量见 [docs/ANDROID.md](docs/ANDROID.md)，需要 Qt 6.12 Android kit、NDK r27+、CMake / Ninja / Node.js：

```powershell
npm ci
npm run build:android -- --check
npm test
$env:RHINE_ANDROID_QT = "<Qt 6.12.0\android_arm64_v8a 路径>"
$env:ANDROID_SDK_ROOT = "<Android SDK 路径>"
npm run build:android
```

---

## 数据与隐私

- 音乐检索、曲库与登录请求仅发送至当前所选音源平台的官方接口。
- 凭据由 Android Keystore 加密后保存在应用私有数据目录，不读取其他客户端登录态；登录完全可选。
- 听歌上报仅在网易云已登录且播放该平台曲目时发生，本地曲目与试听不上报。

---

## 参考项目与上游来源

- **[MikeQu223 / Rhine-Music-Database](https://github.com/MikeQu223/Rhine-Music-Database)**：本分支所基于的上游主项目（基线 `v1.3.25`）。
- **[Rhine-Music-Database / Rhine-Plugin-Market](https://github.com/Rhine-Music-Database/Rhine-Plugin-Market)**：四个在线音源协议的对标来源，Kotlin 客户端逐接口移植自其 `sources/` 与 `plugins/`。
- **[NeteaseCloudMusicApiEnhanced / api-enhanced](https://github.com/NeteaseCloudMusicApiEnhanced/api-enhanced)**：网易云播放状态中继与 NCBL 听歌日志格式参考。
- **[LBEILC / RhineLabUI](https://github.com/LBEILC/RhineLabUI)**：原界面、3D 模型与视觉场景作者，版权声明随项目保留。
- **[LyricsX](https://github.com/MxIris-LyricsX-Project/LyricsX)**：歌词获取、解析与显示分层参考。
- **[LyricsKit](https://github.com/MxIris-LyricsX-Project/LyricsKit)**：LRC、YRC、KRC 格式解析移植（`legacy-qt/MusicBridge/lyrics-format.cjs` 保留 MPL-2.0）。
- **[Lyrimuse](https://github.com/Yudaotor/lyrimuse)**：统一时间轴、歌词同步与录音匹配思路参考。

## 声明与许可

本项目在开发与适配过程中广泛使用了 AI 辅助，仍可能存在细微问题，欢迎通过 Issue 反馈。

本项目严格保留上游 [MIT License](LICENSE) 与原作者版权声明；第三方字体、Qt、nodejs-mobile 与相关开源依赖分别遵循各自许可证并随包保留声明。

《明日方舟》、莱茵生命及其名称、标志与原作视觉设计的相关权利归各自权利人所有。本项目为非官方衍生作品，项目的 MIT 许可不代替第三方内容授权。
