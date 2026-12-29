# RMDKOTLIN · RHINE MUSIC DATABASE for Android

**基于莱茵生命终端的音乐面板 · Android 竖屏 / 横屏 · 纯 Kotlin + Jetpack Compose 重写版**

> [!NOTE]
> **上游来源**：本项目基于 **[MikeQu223/Rhine-Music-Database](https://github.com/MikeQu223/Rhine-Music-Database)**（`v1.3.25`）针对 **Android 手机竖屏 / 横屏**重写与增强，包名 `com.rmdkotlin.app`。仓库完整保留原项目 [MIT License](LICENSE) 与相关参考项目版权声明；Windows / macOS / Linux / iOS 原版请前往上游仓库获取。
>
> **仓库布局**：仓库根就是 Kotlin 安卓工程（`app/`、`build.gradle.kts`、`settings.gradle.kts`、`gradlew`），克隆后直接构建。上游 Qt 6 / QML / C++ 实现已整体收进 [`legacy-qt/`](legacy-qt/)（历史发布线 `RMD4A.V1.3.33`），仅作对照与资源来源，不再参与构建。
>
> 本仓库**不包含**第三方音源插件目录（`legacy-qt/MusicBridge/local-plugins/`）；Releases 发布的都是面向 **Android `arm64-v8a`** 实机验证过的正式签名 APK。

本项目是对《明日方舟》特别映像「莱茵生命：访问」终端界面的非官方复刻。界面为 Jetpack Compose，3D 资料库存档为 OpenGL ES 3.0，音频走 Media3 / ExoPlayer。运行在 **Android 9 及以上（`arm64-v8a`，`minSdk 28`）**；支持竖屏与横屏，横屏按原项目 iPad / 桌面宽屏布局排布。

六个音源：**网易云 / QQ / 酷狗 / 波点 / 塞壬唱片 / 本地音乐**。四个在线音源协议均为纯 Kotlin 实现，逐接口对标上游插件，运行时不依赖 Node.js。**音质与可播范围取决于账号权限；下载仅限单曲手动缓存与导出，不含批量解析或去 DRM。**

[实机预览](#实机预览) · [下载安装](#下载与安装) · [功能列表](#功能列表) · [源码构建](#从源码构建) · [版本改动](#版本改动) · [上游与致谢](#参考项目与上游来源)

---

## 实机预览

Android 实机截图（竖屏）：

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
    <td width="50%" align="center">
      <strong>面板与音频设置</strong><br /><br />
      <strong>▶ 介绍视频</strong><br />
      <a href="Assets/previews/rmdkotlin-promo.mp4">RMDKOTLIN 介绍视频（MP4 · 900×1600 · 26 秒）</a>
    </td>
  </tr>
</table>

---

## 下载与安装

前往 **[GitHub Releases](https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases)** 下载最新的 `RMDKOTLIN.V4.2-android-arm64-v8a-signed.apk` 侧载安装。

- **系统要求**：Android 9.0（API 28）及以上、`arm64-v8a`、OpenGL ES 3.0+。
- **音频后端**：Media3 / ExoPlayer 1.5.1；`RhineMediaService` 前台媒体服务维护通知栏、锁屏元数据与音频焦点调度。
- **签名**：发布包使用统一发布密钥（`CN=RMDKOTLIN`）。若曾安装过不同签名密钥的构建，需先卸载旧包。
- **与 Qt 版并存**：Qt 历史线包名 `com.rmd4a.app`，与 Kotlin 版 `com.rmdkotlin.app` 可同时安装。
- **其他平台**：Windows / macOS / Linux / iOS 请前往 [上游 Releases](https://github.com/MikeQu223/Rhine-Music-Database/releases)。

---

## 功能列表

已勾选表示当前 Kotlin 版已实装并在设备上验证；未勾选表示尚未提供，不代表后续承诺开发。

### 音源与检索

- [x] 六个音源：网易云 / QQ / 酷狗 / 波点 / 塞壬唱片 / 本地音乐，账号与缓存按平台隔离
- [x] 纯 Kotlin 协议实现（weapi/eapi、musicu.fcg + VKey、gateway Android 签名、kuwo 直连），运行时不依赖 Node
- [x] 歌曲 / 专辑 / 歌单 / 歌手检索与分页；酷狗搜索联想
- [x] 扫码、账号密码、短信验证码登录
- [x] 发现页：排行榜、每日推荐、新专辑、分类歌单、雷达歌单、我的歌单、收藏歌单、历史（按平台裁剪）
- [x] 发现页版式对齐上游 iOS / 窄屏实现：终端页眉、精选档案卡、双列封面网格、工具 chip 选中态
- [x] 音乐下载（单曲手动缓存、离线播放与导出）
- [ ] 云盘、电台、MV 浮窗

### 歌单与收藏

- [x] 网易云：新建 / 重命名 / 删除 / 加歌 / 删曲 / 收藏
- [x] 酷狗：新建 / 重命名 / 删除 / 加歌 / 删曲 / 收藏公开歌单
- [x] 歌单曲目正序 / 倒序切换
- [x] 载入歌单后落在「当前歌单」栏，搜索栏自动换为该栏
- [x] 单曲喜欢 / 取消喜欢（不支持服务端写入的平台落本地收藏）
- [ ] QQ / 波点歌单写操作

### 播放与歌词

- [x] 列表循环 / 单曲循环 / 随机 / 顺序，偏好持久化
- [x] 同步歌词、逐句滚动、点击跳转、时间偏移校准、翻译与逐字高亮
- [x] 切歌 / 暂停 / 恢复淡入淡出与输出增益
- [x] 手动缓存与「导出已缓存音乐」，独立配额
- [x] 加载失败自动重试与回退已缓存
- [x] USB DAC 直通输出：按外接声卡自报能力协商采样率，关闭淡变、音量锁 100%（详见下方说明）
- [x] 被其它应用抢占焦点后自动恢复播放（B 站等打断方结束即续播）
- [x] 网易云听歌时长上报（播放状态 + 明细日志）

### 评论

- [x] 网易云评论（热门 / 最新）
- [x] 酷狗评论（热门 / 最新）与楼层回复
- [x] 评论头像与时间
- [ ] QQ / 波点评论

### 本地音乐

- [x] MediaStore 扫描本机音频与内嵌封面
- [x] 从系统文件选择器导入本地音频，复制到应用私有目录并加入本地音乐（支持 MP3 / FLAC / M4A / OGG / Opus / WAV）
- [x] 无标签时按「歌手 - 歌名」推断检索词，跨来源补封面 / 歌词而不修改原文件
- [x] 离线环境下本地曲目、封面与歌词正常播放

### 界面与系统

- [x] 竖屏 / 横屏 3D 光盘盒 / 唱片 / 资料库交互，莱茵与透明两套场景主题；横屏按原项目 iPad 宽屏布局（右栏档案卡、通栏播放条、居中弹层页）
- [x] 自动旋转开关（开启时遵循手机系统自动旋转设置，关闭锁定竖屏）
- [x] 资料库栏位可配置（第 1~4 栏与搜索栏内容），每个栏位对应 3D 机架上一栏
- [x] 设置二级菜单（12 个分类）与三级浮层，系统返回键逐级回退
- [x] 界面大小无级调节（70%–150%）、CD 盒正面图集高低分辨率
- [x] 界面切换动画与「减少动效」开关
- [x] 亮色 / 暗色 / 跟随系统
- [x] 通知栏与锁屏媒体控制；蓝牙断开防外放暂停
- [x] 本项目更新检查（对比 Releases 与当前版本）

### 关于 USB DAC 直通

「设置 → 音频 → 输出格式」新增第三档 **USB DAC 直通**：用 `AudioDeviceInfo` 自报能力协商采样率，把 `AudioTrack` 钉到外接声卡上，不挂淡变处理器、应用内音量锁定 100%（交给硬件音量）；USB 声卡插拔会自动重新协商。切换输出格式会热重建播放器并从原位置续播，不需要重启应用。

**边界**：这条路径仍经过 Android 的 `AudioTrack`，**不是 UAC 等时直连，不保证 bit-perfect**；真正的采样率协商需要外接 USB DAC 验证，模拟器无法覆盖。

---

## 图形后端与渲染能力

| 发布线 | 图形后端 | 抗锯齿与后处理 |
| --- | --- | --- |
| **Kotlin（当前，`arm64-v8a`）** | **OpenGL ES 3.0** | `FXAA`、`SSAA`、`TAA`（亚像素抖动 + 历史累积 + 邻域夹紧）、`FSR1`（EASU + RCAS） |
| Qt 历史线（`legacy-qt/`） | OpenGL ES 3.0+ / Vulkan（可选） | `FXAA`、`MSAA`、`TAA`、`EASU + RCAS` |

> 上游仓库桌面与 Apple 平台支持 Vulkan / Direct3D 12（含 FSR3）/ Metal，详见上游文档。

---

## 从源码构建

前置：**JDK 21**、**Android SDK**（`platforms/android-36`、`build-tools/36.0.0`）、Python 3（仅在需要重新烘焙 3D 图集时使用）。

```bash
git clone https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android.git
cd RhineMusicDatabase-for-android

export JAVA_HOME="<你的 JDK 21 路径>"
./gradlew :app:testDebugUnitTest      # 单元测试（157 项）
./gradlew :app:assembleRelease        # 正式签名包
```

- 产物：`app/build/outputs/apk/release/app-release.apk`。
- 签名：仓库根存在 `RMDKOTLIN-release.key` 与 `RMDKOTLIN-release.key.password.key` 时自动启用发布签名，否则回落调试签名（两个文件都已 gitignore）。
- 3D 资源来自 `output/android-resources/`，由 `scripts/bake-archive-lighting.py` 离线烘焙；设 `RHINE_BAKE_ATLAS_HI=1` 另出 2048² 高分辨率表面图集。
- 逐版改动、已知问题与验证记录见 [HANDOVER.md](HANDOVER.md)。

### Qt 历史线（已归档）

Qt 实现收在 `legacy-qt/`，**当前布局下无法直接构建**：`CMakeLists.txt`、`cmake/`、`third_party/` 仍按旧的仓库根布局互相引用；`.github/workflows/desktop.yml` 与 `publish.yml` 已改为仅手动触发。要恢复桌面构建，需先把这些路径迁到 `legacy-qt/` 下。归档前的构建步骤与环境变量见 `legacy-qt/NIX.md` 与 `docs/ANDROID.md`。

---

## 版本改动

完整逐版记录见 [HANDOVER.md](HANDOVER.md)。近期：

### `V4.2`（当前发布版）

- **新增横竖屏「自动旋转」开关并遵循系统旋转锁**：清单方向由 `fullSensor` 改为 `user`，并在 设置 → 05 终端偏好 新增「自动旋转」开关（默认「开启（跟随系统）」）：开启时使用 `SCREEN_ORIENTATION_USER`（系统开启自动旋转时横竖屏自动切换，系统关闭自动旋转时保持不旋转）；关闭时使用 `SCREEN_ORIENTATION_PORTRAIT` 锁定竖屏并持久化至冷启动。
- **3D 场景与 OpenGL ES 渲染热路径优化**：消除 `OpticalSceneController` 每帧 `ArrayList<Float>` 装箱与冗余 `Vec3`/`HashSet` 分配；`OpticalArchiveRenderer` 缓存后处理 uniform location 与 VAO 实例 VBO 绑定状态，启动与 GL 创建跳过 KeyStore 解密直读设置，非 TAA 帧跳过重复矩阵求逆，重复封面跳过平均色采样。
- **本地音频导入校验与封面/头像内存优化**：修复 `importOne` 未校验音轨的问题（拒绝无音轨纯视频与损坏文件）；导入曲目扫描增加元数据缓存避免重复解封装；本地内嵌封面 / 专辑图按 512px、评论头像按 128px 降采样；资料库封面 LRU 扩至 24、并发取图去重，选择专辑俯瞰复用封面缓存。
- **3D 场景遮挡自动暂停渲染**：修复进入设置 / 发现 / 搜索 / 队列 / 非玻璃竖屏歌词等全屏页面后 3D 仍在后台满帧渲染，以及 `SideEffect` / 未守卫 setter 触发自激重绘的问题（遮挡态稳态 `0 FPS`，保留 EGL 上下文切回零黑屏；同步消除设置页 `getPackageInfo` 重复 Binder IPC，显著提升设置页滚动帧率）。
- **横屏与俯瞰视角 UI / 交互优化**：俯瞰支持单击 3D 排位切换/确认与快滑惯性翻排，切换自动预取邻排封面；竖屏未选中排收为紧凑单行胶囊、选中排置顶加实底与琥珀边框避免遮挡，底部新增 `↑ / ↓` 与安全区「确认 →」；横屏 `WideArchiveHud` 全比例防重叠、`WideDetailSheet` 动态播放态 + 完整可滚曲目/百科 + 左右切歌 + 真实平台底栏、`WideModalBox` 透明主题圆角裁剪与增高、`WidePlayerBar` 进度条热区加倍与 USB DAC 输出状态联动。
- 单元测试 196 项通过；MuMu 12（Android 12）冒烟、遮挡 0 FPS 与竖屏俯瞰回归测试通过。
- 兼容 V4.1 的全部内容（见下）。

### `V4.1`

- **本地音乐新增「导入本地音频」**：设置 → 01 音乐平台 切到「本地音乐」后出现「导入」入口，从系统文件选择器多选音频复制到应用私有目录（`files/imported_audio`）并加入本地歌曲列表；不修改原文件、不依赖媒体读取权限，重名自动编号，非音频文件会被拒绝。
- **多格式与标签 / 封面**：复制时用 `MediaMetadataRetriever` 校验并在缺扩展名时按 MIME 补齐，实测 MP3 / FLAC / M4A(AAC) / OGG(Vorbis) / Opus / WAV 均可导入并播放；读取内嵌标题、歌手、专辑、时长与内嵌封面，缺失时回退文件名 /「本地音乐」/「本地设备」。
- **播放与缓存**：导入的本地文件以 `file://` 直接播放并提取内嵌封面，`file://` / `content://` 等本地来源不再写入在线流式缓存。
- 兼容 V4.0 的全部内容（见下）。

### `V4.0`

- **竖屏「选择专辑」俯瞰与横屏同版式**：去掉底部四槽列表，改为 3D 场景标签（`编号 + AL/PL + 歌单名 + 分割线 + 曲目数`，选中排琥珀色）、顶部 `选择专辑 / RHINE LAB / ← 返回`、右上「歌单 / 专辑」折角筛选、右下「确认 →」；标签按竖屏宽度收窄并限制在选中排上下各 2 排，底部播放条与导航保留。
- **彻底关闭亚克力衬底的位移采样**：最终合成的底部衬底改为单点取样 + 纸色混合，删除全部按半径偏移的五抽头采样，从根上消除“同一 3D 内容被复制成多份”的重影；浅色主题下 HUD 的纸色衬底保留。
- 兼容 V3.9 的全部内容（见下）。

### `V3.9`

- **修复 3D 资料库「重影」**：根因是最终合成的底部亚克力带用 5 抽头大半径偏移采样，把屏高约 44% 以下的 3D 内容复制成多个错位副本。采样半径压到 3dp 的轻微柔化级别，保留浅色主题下 HUD 的纸色衬底。定位期间临时关闭的架体、地板、封条曲名、贴纸、盘片与邻卡精模全部恢复，「CD 细节视野」设置项回归。
- **选择专辑俯瞰**：窗口始终铺满选中排上下各 4 排，收藏不足时循环补满；直接展开「我的歌单 / 收藏歌单 / 私人雷达」里的具体歌单（如「云村村民…」），不再出现目录名；目录栏不参与选择；新增「选择专辑俯瞰：自动出现 / 手动切换」选项；横屏标签、编号、筛选与竖屏四槽列表对齐上游 iOS 版式。
- **塞壬唱片起播提速**：歌曲详情与歌词文本内存缓存，播放只等一次详情请求；封面并行下载、歌词改为起播后台补词，切歌不再被网络请求串行阻塞。
- **修复详情页打开队列被遮挡**：队列浮层显式抬到详情 UI 之上并改为实底，全主题下不再透出下层按钮。
- **可变分辨率倍率选择**：设置 → 渲染设置新增 50% / 60% / 70% / 80% 运动档倍率。真机（小米 5s Plus）连续滑动对比：开启 60% 后帧时间 50 分位 69ms → 57ms、95 分位 200ms → 150ms，运动中渲染面积约为满档的 50%。
- **网易云听歌时长恢复上报**：新增 eapi `/api/feedback/weblog` 听歌打卡（`startplay` + 带真实播放秒数的 `play`），relay 与 NCBL 明细拆成独立后台任务，互不阻塞；真机验证 `scrobble play time=113s code=200`。
- **其它**：全主题遮挡巡检修复（浅色列表衬底、设置页末行下拉、队列透底），185 项单测通过。

### `V3.8`

- **选中 CD 盒详情过渡改为连续混合**：此前渲染器在 `detail > 0.25` 处把实例 mode 在 `0/1` 间硬切，着色器在 `v_mode > 0.5` 处硬切分支，选中 CD 盒会从资料库金色烘焙外壳瞬间跳成详情透明玻璃 + 象牙边框。现在改为连续聚焦系数：`Frosted_Polymer` 的颜色与透明度、`Ivory_Edges` 的烘焙/象牙外观、受光与背面渲染都随详情进度平滑混合，CD 盒从外壳到透明盘面的过渡逐帧连续。
- **HUD 与 CD 盒节奏同步**：详情 HUD / 资料库层的淡入淡出直接跟随 3D 控制器的 detail 视觉进度（资料库随 CD 盒抬起淡出、随盒子收回同步淡入），不再使用脱节的固定补间。
- **系统栏切换不再造成顶栏跳动**：进入详情时等详情完全显现后才隐藏系统栏，退出时立即恢复，正在淡出的资料库顶栏不会突然贴到状态栏下方。
- 兼容 V3.7 的全部内容（见下）。

### `V3.7`

- **可变分辨率（动态分辨率）**：移植上游 MotionResolution 策略，设置 → 渲染设置新增「可变分辨率」（默认开启）。浏览拖拽、列表滚动、切歌自动跟随、唱片转场与歌单切换按速度/状态降到输出尺寸 60% 渲染，停稳后自动恢复上限；低档复用同一场景纹理，TAA / FSR 自动让路并在恢复后重建历史，FXAA / SSAA 正常放大处理。模拟器实测拖动时 `1920×1080 → 1152×648`，停稳约 150ms 恢复。
- **透明主题液态玻璃**：新增玻璃调色板（深蓝底 + 冰空蓝强调色）与液态玻璃面板/胶囊；竖屏底部改为悬浮玻璃迷你播放器 + 导航胶囊，歌词页加悬浮玻璃播放坞与玻璃操作面板，详情页改为圆角玻璃面板；横屏播放条改为内嵌圆角玻璃浮条，详情 / 歌词 / 弹层改为圆角玻璃面板与胶囊按钮。
- **详情模式平滑过渡**：进入详情时资料库淡出、详情面板淡入滑入；退出时详情保留到淡出结束，资料库同步淡入，同时 3D CD 盒在底层平滑收起（减弱动效时直接切换）。
- **透明主题详情盘面封面**：详情态当前 CD 的盘面由纯色颜料平滑淡入封面印花，玻璃外盖在盘面圆环内同步镂空，退出详情再淡回纯色；盘面随唱片旋转。
- **CD 盒侧面显示歌曲标题选项**：终端偏好新增开关（默认关闭）；开启后前景 CD 盒侧面（封条）显示竖排曲名，纸底取封面平均色并按明度自动选深浅墨色，底端保留刻度标，莱茵 / 透明主题共用。
- **首次启动自动画质**：首次启动关闭垂直同步实测各候选画质档的未封顶帧率，按至少约 12% 余量（≥68 FPS）选择可稳定 60 FPS 的最高画质档（100% TAA → 50% OFF），并保持动态分辨率开启；测速被刷新率封顶时按 GPU / 核心数 / 内存估算兜底。结果持久化，渲染设置页显示「自动画质：已检测」。
- 兼容 V3.6 的全部内容（见下）。

### `V3.6`

- **横屏适配（参考原项目 iPad / 桌面宽屏布局）**：清单方向由 `sensorPortrait` 改为 `fullSensor`；横屏按原项目 1080 高舞台坐标系重排：
  - 资料库：左侧 3D 场景 + 歌单名 / 播放全部 / 大序号与 ↑↓ 选曲 / 来源切换，右栏当前曲目信息与「查看歌曲详情 →」，顶部 发现音乐 / 音乐检索 / 设置 导航，底部通栏播放条（封面、进度时间、传输、词、模式、输出与队列）。
  - 发现 / 搜索 / 设置：改为居中弹层卡片（页眉 + `← 返回` + 标题副标题），背后场景压暗，底部播放条保留。
  - 详情：右侧档案卡（主 / 次操作行、2×2 信息栅格、歌曲百科 / 专辑信息 / 同专辑曲目 / 评论 标签页、缓存 / 模式 / 队列底行），左侧品牌、`← 返回资料库`、曲目 ID 与「歌词 →」。
  - 歌词：右侧歌词面板（标题 / 关闭 / 34 号大字歌词 / 歌词偏移 / 回到当前句），左侧 3D 场景与档案信息；从详情进入歌词时自动补品牌与页脚。
  - 横屏统一沉浸式隐藏系统栏；竖屏布局与行为保持不变。
- 兼容 V3.5 的全部内容（见下）。

### `V3.5`

- **TAA 增加轻量锐化**：TAA 解析后追加一遍对比度自适应锐化（复用 FSR 的 RCAS，强度 50% 档），抵消时域累积带来的轻微发软；静止场景 TAA 相对「关闭」的锐度比从 0.94 回到 0.96–0.97。
- **其余抗锯齿模式的边缘闪烁**：`FXAA` 改为按上游移植的完整 FXAA 3.11（LDR 阶段独立 pass，替换原来的 5 点对角平均近似）；`FSR` 在 EASU / RCAS 前加 FXAA 预滤波（100% 渲染比例下也有抗锯齿）；`SSAA` 降采样后再过 FXAA 抹平 125% 等低倍率的残余阶梯。
- **详情页旋转检视不再带动镜头**：横向拖拽仍会旋转 CD 盒本体（±0.8 rad），但竖屏镜头方向固定沿唱片正面法线，不再跟着盒面转动；退出详情正常复位。
- 兼容 V3.4 的全部内容（见下）。

### `V3.4`

- **应用体积压缩约 55%**：正式包 66.3 MB → 30.0 MB。根因是打包配置把 `.bin` 也列入不压缩，58 MB 图集资源被原样存储；`.bin` 图集全部走 `assets.open().readBytes()` 流式读入，放开压缩后 `archive-baked-surface-hi.bin` 从 21.33 MB 降到 0.64 MB；同时删掉全项目零引用的 `RhineMiSans-light.otf`（−6.48 MB）。字体（`createFromAsset`）与音效 wav（`openFd` + SoundPool）仍保持不压缩。
- **修复 TAA 抗锯齿开启时 3D 场景持续抖动**：根因是深度拷贝 FBO 从未被创建，TAA 历史累积从未生效——每帧直接输出带 ±0.5 px 抖动的当前帧，画面一直在晃（静止停帧或切 SSAA 就不出现，与现象吻合）。补上创建后历史正常参与混合；同时修正重投影口径（用抖动投影的逆矩阵还原深度像素的世界点，再用当前 / 上一帧未抖动 viewProj 求屏幕位移，静止相机下历史落在自身像素）、历史权重固定 0.9 + 3×3 邻域夹紧、16 相位 Halton 抖动。高分辨贴图 + 渲染 100% + TAA 实测：静止 3D 区域相邻帧平均灰度差 1.86 → 0.66（p95 9 → 3）。
- 兼容 V3.3 的全部内容（见下）。

### `V3.3`

- **修复设置三级菜单按返回键退不出去**：缓存目录 / 切换平台 / 登录 / 管理歌单 / 重放开屏动画这些三级浮层都在根层渲染、由宿主处理返回，但设置页自己的 `BackHandler` 后注册会抢先消费返回键——结果只悄悄关掉了被浮层盖住的二级页。现在三级浮层打开时设置页的 `BackHandler` 让路；`showInitOverlay` 也补进了宿主的返回处理。
- 兼容 V3.2 的全部内容（见下）。

### `V3.2`

- **仓库重组**：Kotlin 工程提到仓库根，Qt 实现收进 `legacy-qt/`，重复的 `Kotlin/` 源码树删除；`repoRoot` 改为 `rootProject.projectDir`；Qt 的 CI 工作流改为仅手动触发。
- **性能**：删掉音频线程上无人读取的 RMS 累加；淡变稳态（增益 1.0）改整块拷贝；删掉只写不读的 `currentIsCached` 及其每 250ms 抢 SimpleCache 锁的轮询；`fps` 等 HUD 专用状态与 `positionMs` 按消费方门控，消除无 HUD 时每秒 4 次的全体重组。
- 载入歌单落点改为「当前歌单」栏；播放方式持久化；发现页状态行常驻。

### `V3.1`

- **修长视频打断后不自动恢复播放**：原状态机有 30 分钟硬上限，超时后既不轮询也不清状态。改为前 5 分钟 600ms、之后 5s 轮询且永不停止；焦点重试 5×1s 放宽到 12×2.5s，重试耗尽不再永久放弃，改为等下一次「外部出声→安静」窗口或切回前台。**长视频场景仍需真机 + B 站复验。**
- 两棵源码树同步；V2.4~V3.0 的改动一并入库。

### `V3.0`

- 喜欢（红心）全平台可用且与「喜欢的歌曲」栏一致：酷狗写入官方「我喜欢」云歌单，QQ / 波点读各自系统歌单，塞壬 / 本地按本地红心过滤。
- QQ 检索统一 `search_type=7`（原 `0` 恒返回空）；详情页与正在播放曲目对齐；发现页一致性修正；检索行心形全平台开放。

### 更早

`V2.0` ~ `V2.11` 与 `V1.x` 的全部改动（酷狗云歌单解析与写接口、网易云听歌上报、设置二级菜单、界面缩放、CD 图集分辨率、歌单曲目顺序、搜索结果操作改图标、上游插件对齐等）见 [HANDOVER.md](HANDOVER.md)。

### Qt 历史发布线（`RMD4A.V1.3.33`）

包名 `com.rmd4a.app`，Qt 6 / QML / C++ + 内嵌 Node 桥接，含 Vulkan 可选后端、左 4 右 8 全视野 CD 细节、缩回自转开关等。源码在 `legacy-qt/`，可与 Kotlin 版并存安装。

---

## 已知边界

- **USB DAC 真实采样率协商**：做过无 DAC 时的正确回落验证，外接声卡的实际协商结果需要硬件复验。
- **长视频打断恢复**：状态机已改，但 30 分钟以上的真实打断场景需要真机 + B 站复验。
- 部分平台的评论 / 歌单写操作尚未实现（见功能列表未勾选项）。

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
