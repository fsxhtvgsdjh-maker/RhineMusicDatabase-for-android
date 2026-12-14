# 交接文档 · RMDKOTLIN（仓库根即 Kotlin 工程）

> 更新时间：2026-12-14 22:30
> 工作区 / 仓库根：`E:/antigravity/upstream-v1.3.25`（V3.2 起 Kotlin 工程已提到仓库根；上游 Qt 实现收进 `legacy-qt/`，重复的 `Kotlin/` 树已删除）

---

## 1. 当前状态一句话

RMDKOTLIN V2.2 正式版已签名出包并推送 GitHub（V1.0.0 曾在真机验证通过；V1.1.1 ~ V1.1.5 在 MuMu 模拟器验证；
V1.1.6 的 QQ / 波点扫码登录修复、V1.1.7 的红心跨平台修复、V1.1.8 的三个缺陷修复与喜欢按钮反馈均已在真机验证；
V1.1.9 的透明主题、CD 盒透明度与歌曲目录滑动手感、V1.1.10 的发现页 Qt 窄屏改版、
V1.2.0 的发现页布局优化与雷达歌单标签在 MuMu 模拟器验证；
V1.3.0 的账号密码 / 短信验证码登录只验证了失败反馈，成功路径待真机或真实账号验证）；
V1.4 的歌单同步 / 收藏 / 蓝牙媒体键 / 加载失败重试已在真机验证；
V1.5 修复了网易云手机号发码一直报「手机号格式错误」的问题；V1.6 修复了网易云删除歌单一直失败的问题；
V1.7 修复了发现页选歌单放不出内容与开屏左上角黑弧 / 出线的问题；
V1.8 补齐波点歌单曲目接口与酷狗云歌单链路（酷狗云歌单接口仍回 30227，需重新登录后再验）；
V1.8 修掉了资料库页面左上角那团黑色锯齿块）；
V1.9 对照四个 Qt 插件逐项修正 QQ / 网易云 / 波点 / 酷狗 接口，修掉长歌单名压红心，
并把资料库顶部黑块从「色带遮住」改成根因修复（清屏色=雾色）、修掉网络中断后重播从头开始的问题；
新增「资料库搜索结果栏可替换成《当前歌单》」选项，重做喜欢 / 取消喜欢提示弹窗的动画与 UI，
并新增「导出已缓存音乐」，修复界面音效在系统流被静音的机型上无声的问题
（黑块、当前歌单栏、单曲喜欢 / 取消喜欢弹窗、导出已在模拟器验证，界面音效已在真机 NX733J 验证；
断网续播与歌单收藏成功弹窗未能在模拟器复现）。
V2.0 修掉酷狗云歌单「拉不到歌单 / 无法收藏 / 新建后不刷新」的问题：根因是响应解析读错了 JSON 键
（`/v7/get_all_list` 的行在 `data.info` 而不是 `data.list`，`/v4/get_list_all_file_v3` 的行在 `data.songs/songlist/info`），
并补上酷狗歌单收藏 / 取消收藏的写接口（`/pubsongs/v2/get_other_list_file_nofilt` + `/cloudlist.service/v5/add_list` type=1，
取消收藏删云歌单里的副本 listid）。已在 MuMu 模拟器验证：我的歌单 / 收藏歌单正常列出、新建歌单成功、
取轨成功、公开歌单收藏成功。
V2.3 新增 USB DAC 直通输出（按设备自报能力协商采样率，切换输出格式热重建播放器并续播）与歌单曲目编辑修复；
V2.4 修掉「载入歌单后回到资料库不落在『我的歌单』栏」的问题，并把发现页版式对齐上游 iOS / 窄屏实现
（终端页眉、精选档案卡、双列封面网格、工具 chip 选中态）。V2.4 已出正式包，**尚未打标签发布**。
V2.5 修掉酷狗「搜索结果里的歌单取不到曲目」（`specialid=0` 的歌单改走 pubsongs 的 global_collection_id），
并把载入歌单后的落点改成「歌单语境」：第 2 栏按「我的歌单」呈现并高亮，离开歌单语境自动恢复每日推荐。
V2.5 已出正式包，**尚未打标签发布**。

V2.6 修了「设置二级页操作没有任何可见反馈」（横幅块被关在 `if (section == "access")` 分支里），并做了 V2.5/V2.6 A/B 截图对照；

V2.7 是本轮「按源码的全流程测试 + 三路独立顾问复核」的产物：执行器重写（`s=NNN` 被忽略、二级页无法导航、下拉无法选择、

底栏判定浮层、详情页导航不可点、用例 ID 冲突、82 行旧用例导航写死），修了 3 处代码（设置页横幅位置、QQ 榜单硬编码「巅峰榜单」、

发现页区块标题恒为「音乐档案」），新增 46 条补测用例并把 272 条用例合并成单一权威清单，全量重跑且把结果与证据归档进仓库。

V2.6 / V2.7 已出正式包，**均尚未打标签发布**。

V2.8 修掉了复核确认的「酷狗红心只落本地」：`KugouApiClient` 实现 `LikeCapable`，红心写进账号里官方「我喜欢」云歌单（`is_def=2`，本账号实测 `listid=3`），取消红心按歌单内 `fileid` 删除；资料库「喜欢的歌曲」栏改成读这份云端歌单、不再用热歌兜底。
V2.8 已出正式包，**尚未打标签发布**。

V2.9 修掉「歌和详情页不匹配」（详情页文字取播放曲目、序号与 3D 唱片却跟着栏内选中行，切过栏就自相矛盾）与喜欢提示被挖孔摄像头挡住的问题。
V2.9 已出正式包，**尚未打标签发布**。

V2.10 修掉 V2.7 报告 §7 的 D6（网易云发现页首标签名为「推荐歌单」、内容却是账号歌单）与 D7（发现页载入歌单没有「已载入歌单」横幅）：首标签取数提成 `discoverPlaylistsFor()` 并改成推荐优先，载入歌单横幅统一放进 `openCustomColumn`。
V2.10 已出正式包，**尚未打标签发布**。

V2.11 删掉了发现页的「雷达歌单」标签（只保留网易云）：QQ / 酷狗 / 波点没有私人雷达接口，原来用榜单顶替，「雷达歌单」与「排行榜」内容完全一样；用户 2026-12-13 拍板「没有就删掉」。
V2.11 已出正式包，**尚未打标签发布**。

V3.0 把 V2.7 遗留的四条缺陷一起收掉：QQ / 波点「喜欢的歌曲」栏改读服务端「我喜欢」（QQ 实测 85 首真实红心）、塞壬 / 本地按本地红心过滤、网易云不再热歌兜底；检索行心形对所有平台开放；波点去掉必然失败的歌单收藏心形；QQ 检索定死 `search_type=7`（实测 0 恒返回空，登录后原走 0）。**V3.0 是本轮第一个对外发布版本**，V2.4 ~ V2.11 的本地提交一并推送。
**下一步是 Vulkan 后端（尚未开始，有架构前提待决策）与背景架降级着色（见 4.3）**。

---

## 2. 本轮已完成

### 2.6 V3.0（2026-12-13）D2 / D3 / D4 / D8（**已出包并对外发布**）

- 版本号 versionCode **142** / versionName **`V3.0`**。

**A. D2「喜欢的歌曲」栏**

- QQ：`fetchLikedTracks()` 走系统歌单 `dirId=201`（实测 `tid=2845240044`）→ 现成的 `fetchPlaylistTracks`；定位抽成纯函数
  `pickFavoriteTid` + 4 条单测。
- 波点：`fetchLikedTracks()` = `ensureFondPlaylistId()` + `fetchPlaylistTracks`，与红心写的是同一份 `service/playlist/fond`。
- 塞壬 / 本地：`ArchiveSlotKey.LIKED` 按 `likedKeys` 过滤，不再用目录切片 / 全量本地列表。
- 网易云：去掉 `.ifEmpty { base }` 热歌兜底。装载一律 `onSuccess` 才 `mergePlatform`。

**B. D3 心形入口**：检索行的心形从 `if (supportsLibraryActions)` 独立出来（该开关只认网易云 / 酷狗），只留「加入歌单」受约束。

**C. D4 波点歌单收藏**：新增 `PlaylistFavorite.supportsToggle(platform)`，波点不渲染歌单收藏心形（无写接口，属空壳）；
`DiscoverFavoriteState` 加 `enabled`，发现页两处卡片与队列浮层统一按它决定。

**D. D8 QQ 检索**：临时诊断日志实测 `search_type=0 → item_song=0`、`7 → item_song=30`，而代码是 `if (hasCredential()) 0 else 7`，
登录后恰好走恒空分支。定死 `7` 并把实测结论写进注释；诊断日志已删净。

**E. 验证**：单测 154 项 0 失败；QQ 喜欢栏 `01 / 85`（`v30_qq_liked.png`）、QQ 检索 `adele` 恢复（`v30_qq_search.png`）、
波点未登录检索行有心形（`v30_bodian_search.png`）、波点发现页歌单卡无心形（`v30_bodian_fav.png`）；平台已切回酷狗，无云端写操作。

**F. 未验证**：波点未登录 → 其喜欢栏读回与收藏写接口都无法实证；塞壬 / 本地只有代码与口径；
**276 条全量端到端用例本次未跑**（本次发版的主要风险）；真机未测。

### 2.5 V2.11（2026-12-13）发现页「雷达歌单」标签（**已出包，未发布**）

- 版本号 versionCode **141** / versionName **`V2.11`**。修掉 V2.7 报告 §7 的 **D5**。

**A. 决策**

- 用户 2026-12-13 拍板「没有就把雷达歌单删掉吧」：这三家若没有独立数据源就删标签，不做同名空壳。
- 接口实查：网易云 `fetchPersonalizedPlaylists` 是真推荐；酷狗只有 `fetchRankCharts` + `fetchDailyRecommend`
  （已有独立「每日推荐」标签页）；QQ 只有 `fetchToplists` / `fetchToplistTracks`；波点只有 `fetchCharts` / `fetchChartTracks`。
  三家都没有私人雷达 / 个性化推荐接口。

**B. 修复**

- `discoverTabsFor`：酷狗与 QQ / 波点的标签列表删掉 `DiscoverTab("radar", "雷达歌单")`，函数改 `internal` 供单测锁定。
- `fetchRadarEntries`：删掉三家分支，只留网易云 + `else -> emptyList()`，不留死代码。
- 网易云「雷达歌单」与酷狗「每日推荐」保留；**资料库第 3 栏 `ArchiveLane3Mode.RADAR` 未动，也不需要动**——`tracksForTab`
  的 `"radar"` 分支对这三家取 `qqSurgeTracks` / `kugouSurgeTracks` / `bodianNewTracks`，与同界面第 2 栏「每日推荐」内容不同，
  D5 的重复只发生在发现页两张标签页之间。
- 新增 `DiscoverTabsTest`（4 条）。

**C. 验证（模拟器）**

- 单测 21 个 XML、**150 项 0 失败**。
- 酷狗发现页 7 个标签：排行榜 / 每日推荐 / 新专辑 / 分类歌单 / 我的歌单 / 收藏歌单 / 历史（`v211_kugou_tabs.png`）。
- 波点发现页 4 个标签：排行榜 / 我的歌单 / 收藏歌单 / 历史（`v211_bodian_tabs.png`）。
- 平台已切回酷狗，资料库回到「每日推荐」栏；无云端写操作。

**D. 未做**：276 条全量用例仍未重跑；QQ 未单独上台（与波点共用同一个标签列表字面量，另有单测锁定）；
D2 / D3 / D4 / D8 仍开着。

### 2.4 V2.10（2026-12-13）发现页首标签数据源 + 载入歌单横幅（**已出包，未发布**）

- 版本号 versionCode **140** / versionName **`V2.10`**。修掉 V2.7 报告 §7 的 **D6**、**D7**。

**A. 根因**

- D6：`discoverPlaylists` 对网易云写的是 `myPlaylists.ifEmpty { neteasePlaylists }`，而 `myPlaylists` 由 `fetchUserPlaylists(uid)` 填充、
  `subscribed` 默认 `null`（不过滤），是「自建 ∪ 收藏」的并集。于是登录后首标签「推荐歌单」装的是账号歌单，真正的推荐歌单被挤掉。
  （V2.7 §7 把取数点记成 `fetchRemotePage("playlists")`，该分支并不存在，已就地更正为 `MainActivity.kt:3222`。）
- D7：「已载入歌单「X」」原先只在 `openPlaylist()`（搜索页 / 歌单管理页）里赋值；发现页走
  `openInArchive → onOpenCustomColumn → openCustomColumn`，而 `openCustomColumn` 从不写横幅。

**B. 修复**

- `discoverPlaylists` 的 `when` 提成 `internal fun discoverPlaylistsFor(...)`（放在 `discoverTabsFor` 之前），网易云改
  `recommended.ifEmpty { accountPlaylists }`，QQ / 酷狗 / 波点仍取各自榜单；顺带把这段逻辑挪出根 composable，根方法不再增长。
- `openCustomColumn` 加 `announce: Boolean = true`，在 `fromPlaylist` 分支写横幅；`switchToColumn` 传 `announce = false`
  （切到已有歌单栏属浏览动作，不播报）；删掉 `openPlaylist` 里重复的那行。
- `var settingsBanner` 声明上移到 `setPlaylistContext` 之前（Kotlin 局部函数只能引用已声明的局部变量）。
- 新增 `DiscoverPlaylistsTest`（4 条）。

**C. 验证（模拟器）**

- 单测 20 个 XML、**146 项 0 失败**。
- D7：发现页「排行榜」→ 点「内地榜」→ 资料库顶部出现「已载入歌单「内地榜」」（`v210_loaded_banner.png`）。
- D6：网易云登录态（5 个自建歌单）下首标签「推荐歌单」= `SELECTED / 18` 精选推荐；「我的歌单」仍是那 5 个 → 无歌单丢失
  （`v210_ne_recommend.png`）。
- 平台已切回酷狗 2642578334；本轮无任何云端写操作。

**D. 未做**：276 条全量用例仍未重跑；D6 只在网易云验证；挖孔提示位置仍需真机（静态依据：`enableEdgeToEdge()` 使
`safeDrawing` 顶部带 displayCutout 值）；D2 / D3 / D4 / D5 / D8 仍开着（D5 需产品决策：删雷达标签页还是换数据源）。

### 2.2 V2.9（2026-12-13）详情页曲目错位 + 提示条避开挖孔摄像头（**已出包，未发布**）

- 版本号 versionCode **139** / versionName **`V2.9`**。来自用户录屏（17.7s）：列表高亮第 02 行「驪雨の狭間」，播放条与详情页标题却是「Find Me」，详情页序号仍是 `02 / 50`。

**A. 根因**

- 详情页文字层取 `detailTrack`（播放语境下 = `currentPlayingTrack`），序号取 `detailIdx`，而 3D 唱片 / CD 盒贴纸恒跟随 `selectedIdx`；
- `detailIdx` 原本在「播放曲目不在当前栏」时回落成 `selectedIdx`，序号就指到了别的曲目上；
- 从播放条进详情页的入口只做「找得到才对齐」，找不到直接静默跳过——两者叠加即录屏里的自相矛盾。
- 提示条用 `statusBarsPadding()`；详情 / 歌词页隐藏系统栏后该内边距归零，提示贴到屏幕顶端被挖孔摄像头压住。

**B. 修复**

- 新增 `alignArchiveToPlaying()`：当前栏 → 播放队列列 → 其它资料库栏 三级对齐，从播放条进详情页前调用；
  **行为经用户 2026-12-13 拍板保留**（一致性优先，不改回「只修序号、不动栏位」）；
- `detailIdx` 不再回落 `selectedIdx`（不在本栏给 -1），`DetailSheet` 序号在 -1 时显示 `—`；
- `onTogglePlay` 用 `detailIdx` 播歌的两处加守卫；
- `LikeToast` 顶部内边距改用 `WindowInsets.safeDrawing`（系统栏 ∪ 摄像头挖孔）。

**C. 验证（模拟器）**

- 每日推荐播「白日梦醒」→ 切「收藏歌单」→ 点播放条进详情：标题 / 序号 / 贴纸一致（白日梦醒 + `02 / 30`），资料库同时切回「每日推荐」；
- 红心复测 `addSongs` / `deleteSongs` 均 `status=1 code=0`，重启 `count=0`（账号复原）；单测 142 项 0 失败；
- 证据：`Kotlin/test-e2e/evidence/shots/v29_detail_aligned.png`、`v29_toast.png`；详见 `TEST-REPORT-V2.9.md`。

**D. 未做**：挖孔屏本身未在真机验证（MuMu 无挖孔）；`—` 分支只在代码路径覆盖；276 条全量用例仍未重跑。

---
### 2.1 V2.8（2026-12-13）酷狗云端红心（**已出包，未发布**）

- 版本号 versionCode **138** / versionName **`V2.8`**。修掉 V2.7 报告 §7 的 **D1**（酷狗红心只落本地）与 **D2 的酷狗部分**（喜欢栏热歌兜底）。

**A. 实现**

- `KugouApiClient` 实现 `LikeCapable`：红心走 `addCloudPlaylistTracks`（`/cloudlist.service/v6/add_song`）；
  取消红心先按 hash 找到歌单内 `fileid`，再走 `deleteCloudPlaylistTracks`（`/v4/delete_songs`），云端查不到该曲目时按幂等成功处理。
- 目标歌单由 `resolveFavoriteListId()` 三级定位：官方 `is_def=2`「我喜欢」→ 同名自建 → 新建；纯函数 `pickFavoriteListId` 有 5 条单测。
- 新增 `fetchLikedTracks(): Result<List<MusicTrack>>`（区分「读到 0 首」与「没读到」）；`tracksForTab` 的 KUGOU 分支加 `"liked" -> kugouLikedTracks`，**去掉热歌兜底**。
- `parseCloudPlaylists` 增加逐行 `cloudRow` 诊断日志（listid / type / is_def / 名称 / 数量）。
- 读失败不清空本地红心：`fetchLikedTracks()` 用 `Result` 表达失败，只在 `onSuccess` 里 `mergePlatform`（否则断网启动会拿空表覆盖本地红心）。

**B. 实测得出的接口语义**

- `is_def=1` = 「默认收藏」；`is_def=2` = 「我喜欢」（本账号 `listid=3`）；`type=1` = 收藏的公开歌单副本。
- 此前 `is_def=2` 只有代码注释作为依据，本轮用真实账号的逐行日志坐实。

**C. 验证（模拟器 + 真实账号，可逆）**

- 红心 → `addSongs status=1 code=0`；重启 → `listid=3 count=1`、`cloudTracks rows=1 noFileId=0`；
  取消 → `deleteSongs status=1 code=0`；重启 → `count=0`，**账号已复原到验证前状态**。
- 另用检索结果曲目（`Lovesong` / Adele，音质标签 `KUGOU · 试听`）复测一遍：`addSongs status=1 code=0` → `deleteSongs status=1 code=0` → `count=0`，
  说明写入不依赖曲目来源，`mixsongid` 缺失时服务端仍接受。
- 全量单测 **142 项 0 失败**（新增 5 项）；截图 `Kotlin/test-e2e/evidence/shots/kugou_liked_{detail,lane,empty}.png`，详见 `TEST-REPORT-V2.8.md`。

**D. 未做**

- V2.7 的 276 条全量用例本轮未重跑（发版前补跑）；D2 其余 4 个平台、D4–D8 未动。
- D3 刻意保持关闭：给 QQ / 波点打开红心入口会立刻复现「写进服务端但喜欢栏看不到」的不一致。
- 真机 `ccb073de` 离线，V2.8 只在 MuMu 模拟器验证。

---
### 2.0 V2.7（2026-12-13）三路顾问复核 + 执行器重写 + 3 处修复（**已出包，未发布**）

- 版本号提升到 versionCode **137** / versionName **`V2.7`**。本轮由「按页面随手点」升级为「对着源码的全流程测试」。
- **用户要求**：①派独立顾问复核 V2.6 的全流程测试清单与 43 条 FAIL 归类；②补测可能遗漏的功能。

**A. 三路独立复核（只读 verifier 子代理）**

| 复核 | 对象 | 结论 |
|---|---|---|
| A | 43 条 FAIL 的归类 | 报告需实质性修正：约 14 条归类错误或理由不成立、7 条证据不足，且存在「§4 说已修好、§5 又把修复验证用例列为 FAIL」的自相矛盾 |
| B | 覆盖度 | PARTIAL：22 项缺口（P0 8 项、P1 8 项、P2 5 项），并给出可直接粘贴的新用例行 |
| C | 六平台矩阵与空壳入口 | PARTIAL：撤回报告 1 条源码误读；确认「酷狗红心只落本地」为真实缺陷且风险被低估；新挖 9 项 |

**B. 按复核意见的 3 处代码修复**

1. **设置页横幅位置（W13）**：V2.6 把 `statusBanner` 块放在 `if (section == null)` 的 12 行分类之后，
   设置主页这一屏横幅落在滚动内容最底部（看不到），从二级页退回时还会看到一条飘在页尾的提示。
   已把横幅块移到设置内容区**顶部**（`TabScreens.kt` 的 `SettingsScreen`），所有分区通用。不触碰根 composable。
2. **QQ 榜单副标题硬编码「巅峰榜单」**：`QqMusicApiClient.kt:204` 对所有 QQ 榜单写死 creator，
   导致「内地榜 / 飙升榜 / 热歌榜」全显示成「巅峰榜单」。改为「更新于 X」/「QQ 音乐榜单」。
   （这同时纠正了 V2.6 报告 §6.1「发现页排行榜取网易云榜单」的源码误读——QQ 的排行榜本来取的就是 QQ 自己的榜单。）
3. **发现页区块标题恒为「音乐档案」**：`DiscoverScreen.kt` 的区块标题写死，改为跟随当前标签。

**C. 端到端执行器重写（工具链自身缺陷）**

- `s=NNN`（等号写法）此前被静默忽略 → 步骤解析同时接受 `:` 与 `=`。
- 设置二级页无法进入 → 新增 `sethome`（回设置主页）/ `srow`（按编号进二级页，内部自动滚动定位）。
- 设置页下拉无法选择 → 新增 `dd`（打开下拉）/ `opt`（选下拉项，优先选弹出后才出现的节点，避免和值胶囊同名）。
- `Close-Overlay` 用底栏文案判定浮层，底栏一直在 → 改为按页眉锚点判定当前页。
- 详情页打开时底部导航不可点 → `Open-Detail` 改为 3 次重试 + 锚点校验。
- 旧用例里 82 行把二级页导航写死成 `tt:存储与缓存` + 手工滚动 → 统一改写为 `sethome;srow:NN`。

- `detail` 只会点列表首行（首行是本地占位曲时进不去详情）→ 改为优先点迷你播放条标题并校验 `TRACK RECORD /` 锚点。

- `plat:` 点完就记成功、实际可能没切平台 → 改为切换后**校验页面上能看到该平台名**，不满足则重试一次。
- 用例 ID 跨文件冲突（26 个 ID 重复）→ 合并为单一 `Kotlin/test-e2e/cases/corpus.txt`，272 条 ID 全局唯一。

**D. 补测**

- 新增 46 条用例（N01–N46）覆盖复核 B 的 P0 缺口：设置项「改后看效果」全族（第 1/2/3/4 栏 + 搜索栏改→看效果→复位）、
  12 个二级页条目、歌词页「歌词操作」面板、队列面板、详情页与更多面板、歌单管理页只读、登录入口、设置持久化。
- 全量 **276 条重跑**（226 历史 + 46 补测 + 4 取证/复位）：**PASS 180 / 取证 96 / FAIL 0**。

  结果 CSV（含每条用例当时的完整界面文本）+ 18 张取证截图归档进 `Kotlin/test-e2e/evidence/`（此前结果不可复核是复核 A 的阻断项）。

- 首轮跑出 91 条 FAIL，逐条拉「当时界面文本」定位后：**3 条是真实产品缺陷**（已修），其余 88 条是断言写法 / 用例写法 / 执行器自身缺陷；

  处置后重跑 FAIL 清零。根因与处置见 `Kotlin/TEST-REPORT-V2.7.md` 第 5.2 节。

**E. 本轮确认但未修的缺陷（需产品决策）**

- **D1 酷狗红心只落本地**：`KugouApiClient` 未实现 `LikeCapable`，`MainActivity.kt:1424` 的 `toggleLike` 命中 `source !is LikeCapable` 分支只写本地；
  而 `supportsLibraryActions`（MainActivity.kt:554）对酷狗返回 `hasCredential()`，登录后照常显示红心 → 用户以为已同步云端。
- **D2 5 个平台的「喜欢的歌曲」栏都显示热歌兜底**：`tracksForTab` 只有网易云有 `"liked" -> neteaseLikedTracks` 分支；
  `setAlbumSubscribed` / `setArtistSubscribed` 全工程无调用点（空壳）。
- **D3** QQ / 波点实现了 `LikeCapable` 但 UI 不给红心入口（能力集合与门控集合错位）。
- **D4** 波点歌单收藏心形必然失败（`fetchFavedPlaylists` 返回空）。
- **D5** QQ / 酷狗 / 波点的「雷达歌单」与「排行榜」内容完全重复。
- **D6** 网易云发现页首标签登录后由「推荐歌单」变「我的歌单」。
- **D7** 发现页载入歌单没有「已载入歌单」横幅（搜索路径有）。
- **D8** QQ 检索在当前网络/IP 返回空；`search_type = if (hasCredential()) 0 else 7`，登录态与未登录走不同分支，成因未定，需登录态复测。

---

### 2.0 V2.5（2026-12-13）酷狗搜索歌单取轨回退 + 资料库落点二次修复（**已出包，未发布**）

- 版本号提升到 versionCode **135** / versionName **`V2.5`**。
- **酷狗「搜索结果 → 歌单」取不到曲目**（用户提出的 BUG）：
  - 复现（MuMu 1216×2688，酷狗）：搜索「周杰伦」→ 歌单 → 点开「周杰伦十三张专辑 零碎单曲全收录」
    「陪伴青春的周杰伦歌曲精选。」，提示「暂无可播曲目」。
  - 根因：`mobilecdn /api/v3/search/special` 返回的条目里约有一成 `specialid=0`（无效值），
    解析器把它当有效值存进 `MusicPlaylistSummary.specialId`，取轨时 `specialId.ifBlank { globalId }`
    于是拿 `specialid=0` 请求 `/api/v3/special/song`，必然返回空列表。
  - 修复：`protocol/KugouApiClient.kt` 的 `fetchPublicPlaylistTracks` 把 `specialid <= 0` 判为无效，
    直接改走 `/pubsongs/v2/get_other_list_file_nofilt`（Android 签名 + `global_collection_id`）；
    `specialid` 有效但取空时同样回退。收藏副本取轨的 `fetchCollectedPlaylistTracks` 顺势改名
    `fetchPubsongsTracks`（两条路径共用一套实现），并补 `ensureDeviceId()`（匿名态也需要真实 dfid）。
  - 实测：`pubsongsTracks id=collection_3_509004661_18_0 … code=0 rows=50`，歌单载入 39 首并正常播放。
- **载入歌单回到资料库仍停在「每日推荐」**（V2.4 的遗留问题）：
  - 复现：默认配置（第 2 栏 = 每日推荐）载入歌单后，回到资料库仍停在「每日推荐」。
  - 根因：V2.4 的落点规则只在「我的歌单」栏可见时落在它，而该栏仅在「设置 → 第 2 栏」选「我的歌单」时
    才会出现，默认配置下这一栏根本不存在。
  - 修复：新增运行时「歌单语境」标记 `RhineAppSettings.playlistContext`（**只在内存生效，不写回设置**）：
    歌单载入时第 2 栏按「我的歌单」呈现并高亮（上游第 2 栏本就是「每日推荐 / 我的歌单」二选一，
    见 `Qt/src/MusicLibrary.cpp:565`、`Qt/src/SettingsSchema.cpp:113`）；离开歌单语境（切到别的栏 / 关闭歌单）
    自动恢复用户原本的第 2 栏设置。
  - 落点规则简化为 `archiveSlotAfterPlaylistLoad()` → `ArchiveSlotKey.LANE2`；页签切换抽成根里的局部函数
    `selectArchiveTab`，根方法 `RhineDatabaseApp` **零增长**。
  - 实测：酷狗（搜索 → 歌单）、QQ（发现 → 我的歌单）、网易云（搜索 → 歌单）三条路径回到资料库
    均停在并高亮「我的歌单」；切到别的栏后「每日推荐」自动回来。
- 单测 **137 项 0 失败**（`ArchiveSlotRoutingTest` 改为覆盖「每日推荐 → 我的歌单」的切换）；正式包
  `output/RMDKOTLIN.V2.5-android-arm64-v8a-signed.apk`（66,289,394 字节，
  SHA-256 `0f3cd16e39683bfb0f642b5817402ded052f7cc2478999b6ba304e7543100222`，签名 `CN=RMDKOTLIN`，
  证书 SHA-256 `2936b1d9…e3d70a`）。
- **V2.5 全功能回归**（MuMu 1216×2688，覆盖网易云 / QQ / 酷狗 / 波点 / 塞壬 / 本地）：
  - 通过：资料库五栏切换、发现页五个标签、搜索四种类型（网易云 / 酷狗）、歌曲详情页、
    歌词页（逐行高亮）、播放队列页（共 30 首 / 移除 / 当前歌曲）、评论页（网易云 15 条 / 最热·最新）、
    加入歌单弹层（列出网易云 5 个歌单 + 创建）、搜索行内四个按钮（缓存到本地 ✓ / 喜欢 ↔ 取消 /
    加入歌单 / 查看评论）、设置主列表与二级页（04 资料库显示 / 02 音频 / 08 存储与缓存 /
    09 性能与诊断）、3D 机架上下滑动浏览、播放模式四态循环（列表循环 → 单曲循环 → 随机播放 → 顺序播放）、
    缓存本单与「清除音频缓存」（977.9 MiB → 0.0 MiB）、六个平台的资料库与发现页可达性。
  - 环境限制（**不是代码问题**）：**QQ 搜索四种类型全部返回空**。直连 `DoSearchForQQMusicLite`
    复核：`code=0`、`meta.estimate_sum=3269`，但 `body.item_song` 是空数组；应用解析路径
    （`data.body.item_song`）与真实响应结构一致，属 QQ 侧风控，需换网络 / 换账号复测。
  - 本轮回归只在 MuMu 模拟器上做，真机 `ccb073de` 当时离线。
- **未发布**：2026-12-13 用户明确决定**暂不发布**。V2.4 / V2.5 都只留在本地提交里
  （V2.4 = `370e9fa`，V2.5 = `89d5523`），没有推送、没有标签、没有 GitHub Release；
  README 的下载链接仍指向已发布的 V2.3，等用户拍板后再打标签推送。
- 环境备注：模拟器上的酷狗账号云歌单本来是空的（默认收藏 / 我喜欢都返回 0 条），
  所以「从我的歌单选择」这条路径是在 QQ（6 个歌单）上验证的；真机 `ccb073de` 当时离线，
  本轮只做了 MuMu 模拟器验证。

### 2.0 V2.4（2026-12-13）资料库落点修复 + 发现页对齐上游 iOS 版式（**已出包，未发布**）

- 版本号提升到 versionCode **134** / versionName **`V2.4`**。
- **载入歌单后回到资料库，停在「我的歌单」栏并高亮它**（用户提出的问题）：
  - 复现（MuMu 1216×2688）：资料库停在「收藏歌单」时，从发现页载入歌单，回到资料库仍停在「收藏歌单」；
    搜索栏处于「搜索结果」模式时还会被歌单内容顶掉。
  - 根因：`openPlaylist` 与发现页 `openInArchive` 只在「搜索栏 = 搜索结果」时把归档键设成 `ArchiveSlotKey.LANE2`，
    而 LANE2 的标题随设置变化（第 2 栏 = 每日推荐 / 我的歌单 / 隐藏），所以载入歌单后既不落在「我的歌单」，
    也没有稳定落点。
  - 修复：新增 `ui/ArchiveSlotRouting.kt` → `archiveSlotAfterPlaylistLoad(tabs, current, searchSlotIsResults)`：
    「我的歌单」栏（`dataSource == "my_playlists"`）可见时优先落在它；没有这一栏时，
    只有「搜索结果」栏会被顶掉才换栏，其余情况留在原栏。搜索页 / 歌单管理 / 发现页三条载入路径统一走这条规则。
  - 单测：`ArchiveSlotRoutingTest`（落在我的歌单 / 没有该栏时留在原栏 / 搜索栏两种模式）。
  - 实测：酷狗、网易云、QQ、波点四个平台分别载入公开歌单，资料库均回到并高亮「我的歌单」。
- **发现页版式对齐上游 iOS / 窄屏实现**（上游依据 `Qt/src/ResponsiveHudPages.cpp` 的 `ResponsiveHudLayout::discover`、
  `Qt/src/ResponsiveHudLayout.cpp` 的终端页眉分支）：
  - 页眉换成上游终端页眉（`RHINE LAB` 17pt bold + `AUDIO TERMINAL` 7pt + 右上 `RL–004`、大标题 23pt demibold、
    琥珀底墨字 `01` 编号块 + `DISCOVER / 音乐观察`、0.6pt 通栏细线），并移出 LazyColumn，固定不随内容滚走。
  - 精选档案卡：标题宽 236 → 162、封面 80×80 右置到 x=259、「▶ 全部」由墨底徽章改成纯墨字。
  - 双列网格：卡 169×208 → 169×186，封面 169×169 → 144×144，序号由覆盖角标改成封面右侧的 muted 序号条，
    标题 y+177 → y+153（宽 104），艺术家 y+173，行距 218 → 196。
  - 工具 chip 补选中态（raised 底 + ink 字）；分类页 chip 常驻，点击可开合分类选择器。
  - 列表行：标题宽 198、心形命中区 252..296、「▶ 全部」按上游文字 x=309 / 命中区 302..373，三者不重叠。
  - 标签行改为随内容滚动（对齐上游，不吸顶）；收藏心形、加载更多、分类选择器、封面缓存全部保留。
  - 根 composable `RhineDatabaseApp` 未增加任何参数；发现页只在独立宿主 `DiscoverTabHost` 内改了 chip 分支。
- **README 重做**：截图换成 V2.4 实机图（资料库 / 发现 / 详情 / 歌词 / 设置），补齐「已实现项目」清单，
  新增介绍视频入口（`Assets/previews/rmdkotlin-promo.mp4`）。
- 单测 **137 项 0 失败**；正式包 `output/RMDKOTLIN.V2.4-android-arm64-v8a-signed.apk`
  （66,289,394 字节，SHA-256 `e571af39…ddd4802`，签名 `CN=RMDKOTLIN`，证书 SHA-256 `2936b1d9…e3d70a`）。
- **未发布**：等用户确认后再打标签、建 GitHub Release 并推送。

### 2.0 V2.3（2026-12-11）USB DAC 直通 + 歌单曲目编辑修复（已发布）

- 输出格式新增「USB DAC 直通」：按 `AudioDeviceInfo` 自报能力协商采样率，AudioTrack 钉到 DAC 上，
  不挂淡变、音量锁 100%，插拔自动重协商。仍走 AudioTrack（非 UAC 直连），界面明确标注不保证 bit-perfect。
- 切换输出格式改为热重建播放器并续播，不再要求重启应用；重建前丢弃半截流式缓存 span，
  避免 seek 越界导致 Source error。
- 歌单修复：删末尾曲目后选中项未随列表收缩夹紧（详情页被弹回第一首）；酷狗收藏歌单改走原歌单公开接口取轨
  （云歌单接口对收藏副本恒返回空）；只读歌单不再显示必然失败的删曲键，网易云补齐 `accountPlaylist` 标记。

### 2.0 V2.2（2026-12-11）详情页歌单键 + 设置二级菜单交互修复（已发布）

- 版本号提升到 versionCode **132** / versionName **`V2.2`**。
  Debug：`output/RMDKOTLIN.V2.2-debug.apk`（96,418,557 字节，SHA-256 `a5cd9df4…f31f`）；
  Release：`output/RMDKOTLIN.V2.2-android-arm64-v8a-signed.apk`（66,256,626 字节，release 签名，
  SHA-256 `28ba4edb…bef7`），已上传到 GitHub Release `V2.2`。
- **详情页新增歌单收藏 / 移除键**：喜欢键左侧 8 单位，同尺寸 33×35、同描边、同 44dp 点击区。
  - 当前歌曲不在当前歌单 → 列表+加号，点击弹「添加到歌单」；
  - 已在当前歌单 → 列表+减号（琥珀），点击从歌单移除。
  - 新增 `SearchPlaylistRemoveIcon`，与加入图标同一套 24 格画法。
  - `PlaylistCatalog.currentKeys` 记录当前歌单的曲目 cacheKey 集合，打开 / 关闭歌单时同步；
    详情页据此判 membership，**不用给已顶到 JVM 方法上限的 `RhineDatabaseApp` 再加参数**。
  - **删曲扩展到网易云**（原来只支持酷狗），走 `removeTracksFromPlaylist`，删后重取列表并刷新集合。
  - 标题宽度在有该键时 310 → 269，**测量与渲染共用同一个值**，否则换行判断会错。
  - 平台按真实能力开放：网易云 / 酷狗显示，QQ / 波点无歌单写接口不显示。
- **设置二级菜单闪一下修复**：三处叠加——
  `AnimatedContent` 默认尺寸动画在分类列表与单分类之间插值导致整块跳动；
  内容高度突变时旧滚动偏移被夹回；过渡期对齐方式变化。
  改为 `(fadeIn togetherWith fadeOut).using(null)` + `contentAlignment = TopStart` +
  切分类时 `scrollTo(0)`。注意 `sizeTransform` 不是 `AnimatedContent` 的参数，
  要用 `ContentTransform.using(null)`。
- **设置二级菜单的系统返回键**：页内 `BackHandler(enabled = settingsSection != null)`，
  比宿主的后注册所以先拿到事件；按返回回分类列表而不是资料库。
- **设置二级菜单过渡重做**（同版内追加）：
  - 上一版只把淡入淡出调到 160ms 并关掉尺寸动画，仍然会闪。根因是结构——
    `AnimatedContent` 被套在 `verticalScroll` 的 Column 里，高度随内容走，
    过渡期两页半透明叠加导致整块发暗，分类列表与单分类高度差又大，还会跳。
  - 改为 **容器 `weight(1f)` 占满视口**（高度恒定）、**滚动挪进每一页**
    （每页各自 `rememberScrollState()`，切换天然从头开始，删掉手动 `scrollTo(0)` 的 LaunchedEffect）。
  - 动画放慢到 **400ms**，并加方向：进分类从右滑入、返回向左滑出（位移 1/3 屏）。
    「减少动效」仍为 0ms。
  - **去掉「返回设置」那一行**（连同分隔线），二级页直接从分类标题开始；
    返回统一走系统返回键 / 手势，页内 `BackHandler` 已处理。
- 验证（MuMu 模拟器，网易云账号）：
  新建歌单 → 详情页加号加歌（列表 1 首）→ 打开歌单按键自动变减号 → 点减号 → 列表 01/0、
  按键翻回加号、服务端确认 0 首；4 个分类逐一进返均回分类列表，再返回回资料库；
  页签切换 / 搜索四图标 / 评论 / 歌词回归通过；全程 0 崩溃，单测全绿。

### 2.0 V2.1（2026-12-11）上游插件对齐 + 听歌上报 + 设置改版（已发布）

- 版本号提升到 versionCode **131** / versionName **`V2.1`**。
  Debug：`output/RMDKOTLIN.V2.1-debug.apk`（96,402,173 字节，SHA-256 `28f12feb…c017`）；
  Release：`output/RMDKOTLIN.V2.1-android-arm64-v8a-signed.apk`（66,256,626 字节，release 签名，
  SHA-256 `8c33a6e7…8b9e`）。`output/` 已被 gitignore，包只在本机。
  包体比 V2.0 大约 22 MB：多带了一份 2048² 高分辨率表面图集。
- **酷狗对齐上游 `sources/kugou/*.mjs`**：
  - 评论 `/mcomment/v1/cmtlist`（热门）与 `/mcomment/v1/cmt_classify_list`（最新，需先取该歌曲自己的分类 id），
    楼层回复 `/mcomment/v1/hot_replylist`（`childrenid` 用评论的 `special_child_id`），评论时间按 +08:00 解析。
  - 搜索联想 `/v2/getSearchTip`；歌手专辑 `/kmr/v1/author/albums`（openapi 路由 + `kg-tid:36`）。
  - 发现页补三个页签：每日推荐 `/everyday_song_recommend`、新专辑 `/musicadservice/v1/mobile_newalbum_sp`、
    分类歌单 `/v2/special_recommend` + 分类 `/pubsongs/v1/get_tags_by_type`。
    **每日推荐的行没有统一 `hash` 字段**，拆成 `hash_128/hash_320/hash_flac`，需归一化后再解析。
  - 加歌 `/cloudlist.service/v6/add_song`；重命名 `/v1/modify_list`。
  - **重命名踩了三个坑**：通用云请求参数集与 `delete_list` 不同且**不带 signature**；
    `total_ver` 必须回传列表响应里的版本号（传 0 判 20010）；**body 是原始密文字节，不是 Base64**。
  - 鉴权失效码 20017/20018/51002 与 20028 单独提示；`Set-Cookie` 的 `dfid` 回写落盘；
    加载平台数据前先 `/v5/login_by_token` 续期（`p3` 用固定 key/iv，不做 md5 派生）。
- **网易云听歌上报**：
  - 播放状态 weapi `/api/relay/play/state/submit`；
  - 听歌明细 NCBL 加密后 multipart 上传 `clientlog3.music.163.com/api/clientlog/encrypt/upload`。
  - 新增 `protocol/NeteaseNcbl.kt`（ChaCha20 + RSA-256 wrap + NCBL 封包 + multipart），
    9 条单测：ChaCha20 对 RFC 8439 标准向量、与上游 JS 固定随机源逐字节比对（gzip 的 OS 字节归一化）。
  - **两个上传坑**：手设 `Accept-Encoding` 会让 OkHttp 放弃透明解压；
    **OkHttp 用 RequestBody 的 contentType 覆盖手设的 Content-Type**，boundary 必须写进 `toRequestBody(...)`。
  - 设备身份进程内固定（WNMCID/nuid/nnid/NMTID/deviceId），`os/channel` 强制伪装 PC。
- **设置二级菜单**：12 个分类入口 + 返回；长标题收短。
- **界面切换动画**：主导航按页签序号方向滑动 + 淡入淡出；设置一二级淡入横移；尊重减少动效。
- **界面大小无级调节**：`LocalDensity` + `LocalUiScale`，70%–150%。
- **CD 盒正面图集高/低**：`RHINE_BAKE_ATLAS_HI=1` 另出 2048²，着色器用 `normalParams.w` 当倍率；重启生效。
- **歌单曲目正序/倒序**、**搜索结果四图标**（心形复用 `DiscoverHeartIcon`）、**评论头像加载**。
- **入口按真实能力收口**：评论只对网易云/酷狗开放（QQ/波点/塞壬/本地的 `fetchComments` 仍是空实现）。
- **JVM 单方法上限**：`RhineDatabaseApp` 已两次撞顶，靠抽出 `CommentsSection()` / `LyricsSection()` /
  `PlaybackReportSection()` 局部 composable 化解。**再往这个函数加东西还会撞，建议整体拆分。**
- 验证（MuMu 模拟器）：网易云起播/进度/切歌结算四步全 200；酷狗 token 续期、8 页签、联想、评论、
  楼层回复、新建/重命名/加歌/删除全通过；QQ 搜索与播放正常；全程 0 崩溃，单测全绿。

### 2.0 V2.0（2026-12-09）酷狗云歌单解析修复 + 歌单收藏写接口（已发布）

- 版本号提升到 versionCode **130** / versionName **`V2.0`**。
  Debug：`output/RMDKOTLIN.V2.0-debug.apk`（73,770,260 字节，debug 签名，SHA-256 `05d75d70…5347`）；
  Release：`output/RMDKOTLIN.V2.0-android-arm64-v8a-signed.apk`（43,739,401 字节，release 签名，
  SHA-256 `2956dffc…e600`）。`output/` 已被 gitignore，两个包只在本机；正式版已上传到
  GitHub Release `V2.0`（<https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases/tag/V2.0>）。
- **酷狗云歌单拉取**（`KugouApiClient.kt`）：
  - `parseCloudPlaylists` 之前读 `data.list`，实际行在 `data.info`（兜底 `data.lists`），所以请求成功但永远 0 行 →
    「我的歌单 / 收藏歌单」全空，新建成功后刷新也看不到。现在按 `info → lists → list` 读取，
    并按插件对齐 `listid / specialname|listname|list_name|name / count|songcount` 与多个封面字段。
  - `parseCloudTracks` 同理，之前只读 `data.files`；现在读 `data` / `data.songs` / `data.songlist` / `data.info` / `data.files`，
    并补齐 hash / 标题 / 歌手 / 专辑 / 封面 / 时长 / `album_audio_id` 的多字段映射。
  - 两个接口都补了分页（歌单 30/页，曲目 100/页，按 id 去重），并加上 `RhineKugou` 日志便于复测。
- **酷狗歌单收藏 / 取消收藏**（新增 `subscribeCloudPlaylist` + `PlaylistFavorite` 酷狗分支）：
  之前直接返回「当前平台暂不支持收藏歌单」。现在收藏 = 先取源歌单 `list_info` 再以 `type=1` 复制进云歌单；
  取消收藏 = 删云歌单里那份副本的 `listid`。公开歌单的 `id` 改用 `gid`（`global_collection_id`），
  `MusicPlaylistSummary` 新增 `specialId` 供取轨使用。
- 验证（MuMu 模拟器 `127.0.0.1:16384`）：`cloudPlaylists rows=4` → 我的歌单 3 个 + 收藏歌单 1 个；
  打开收藏歌单 `cloudTracks rows=40`；新建歌单 `createCloud status=1 code=0` 且列表刷新；
  公开歌单收藏 `subscribe status=1 code=0`。
- 全量单测通过。

### 2.0 V1.9（2026-12-09）四平台接口对照插件逐项修正 + 长歌单名压红心修复 + 导出已缓存音乐（已发布）

- 版本号提升到 versionCode **129** / versionName **`V1.9`**。
  Debug：`output/RMDKOTLIN.V1.9-debug.apk`（74,797,714 字节，debug 签名，SHA-256 `685d561f…bb445`）；
  Release：`output/RMDKOTLIN.V1.9-android-arm64-v8a-signed.apk`（43,723,017 字节，release 签名，
  SHA-256 `9f4fe59d…3ce8c6`），随本次提交推送 GitHub。
- 参照插件：`qq-2.0.2.rhineplugin` / `netease-2.1.6.rhineplugin` / `kugou-2.0.10.rhineplugin` / `bodian-0.1.8-2.rhineplugin`。
- **QQ 音乐**（`QqMusicApiClient.kt`）：
  - **读回校验一直失效**：`IsSongFanByMid` 的返回结构是 `data.m_fan = {<mid>: true/false}`，旧解析只找 `isFan` / 数组，
    永远拿不到结果 → 喜欢 / 取消喜欢的写后校验被静默跳过。现优先解析 `m_fan[mid]`（Boolean / Number / String 兼容），
    旧字段保留兜底。
  - **Cookie 头与插件 `credentialCookieHeader` 对齐**：`uin` 用数字 musicid（原来写成 `uin=o<uin>`），并补 `qqmusic_uin`；
    网页与原始两条请求路径都改了。
  - 其余逐项核对一致，未改：`PlaylistDetailWrite` 的 `AddSonglist/DelSonglist`（dirId 201）、`PlaylistFavWrite`
    （`{uin, v_playlistId:[tid]}`）、`DelPlaylist`（201–206 系统歌单拒删）、搜索 `DoSearchForQQMusicLite` +
    `remoteplace=search.android.keyboard`、`UrlGetVkey`、`fcg_query_lyric_new.fcg`。
- **网易云**（`NeteaseApiClient.kt`，11 处）：
  - 喜欢：`/api/song/like` → 插件同款 weapi **`/api/radio/like`** `{alg:"itembased", trackId, like, time:"3"}`；
  - 删除歌单：`/api/playlist/delete` → weapi **`/api/playlist/remove`** `{ids:"[id]"}`（以插件为准；
    V1.6 的 `delete`+`pid` 实测也通，保留记录在 2.0 V1.6）；
  - 重命名：→ eapi **`/api/playlist/update/name`** `{id, name}`；
  - 增删曲目：→ eapi **`/api/playlist/manipulate/tracks`** `{op, pid, trackIds:"[...]", imme:"true"}`；
  - 密码登录：→ weapi **`/api/w/login/cellphone`** `{type:"1", https:"true", phone, countrycode:"86",
    password(md5), remember:"true", secureCaptcha:""}`；验证码登录同端点带 `captcha`；
  - 发码补 `secrete:"music_middleuser_pclogin"`；
  - 专辑 / 歌手订阅：→ **`/api/album/sub|unsub`**、**`/api/artist/sub|unsub`**（歌手带 `artistIds` 数组串）；
  - 歌单订阅：拆分 **`/api/playlist/subscribe` / `unsubscribe`**；
  - 新建歌单补 `type:"NORMAL"`；用户歌单 limit 40 → **2000**；歌单曲目 n 1000 → **100000**。
  - 保守未动：eapi `/api/song/url/v1`（插件已转 xeapi，eapi 仍有效）、weapi `/api/v6/playlist/detail`、
    `/api/song/like/get`；歌单订阅插件的 eapi + `X-antiCheatToken` v2 未跟进。
- **波点**（`BodianApiClient.kt`）：
  - `fetchPlaylistTracks` 按插件 `resolvePlaylist` 重写：支持 `pl-{source}-{raw}` 编码 id；未编码时按 **5 / 4 / 13**
    顺序探测 `service/playlist/info`；曲目走 `service/playlist/{raw}/musicList?pn=&rn=100[&source=]` 分页，
    上限 1000 首。原实现不带 `source` 且只取单页 200 首。
- **酷狗**（`KugouApiClient.kt`）：
  - `deleteCloudPlaylist` 改用插件 `playlist_del` 同款：android 签名（`signature = md5(salt + 排序 k=v + body + salt)`）+
    AES-Base64 body 的 **`/v2/delete_list`**，参数含 `last_area / last_time / key`；原实现复用了 `/v2/get_all_list`
    那套未加密的 `createCloudRequest`。**是否解决 30227 仍需真机复测**（本环境无 adb 设备）。
- **UI 长歌单名压红心**（`ui/DiscoverScreen.kt` 的 `DiscoverRow`）：
  - 行内红心按钮固定占 x=236..280dp，标题从 x=34 起、原宽延伸到 272/280dp，长歌单名直接压到红心上。
  - 可播放行的标题 / 副标题统一收窄到 **198dp**（止于 x=232，留 4dp 间隙）；非可播放行维持原宽度。
    其余发现页红心（网格卡 / 精选卡 / 搜索行 / 播放队列）经排查无固定坐标文字共存问题。
- **资料库顶部黑块：改为根因修复，删掉 V1.7 的色带遮罩**：
  - 根因：深色主题下清屏色用的是 `background`（#11181B），而远处背景架会淡入雾色 `fog`（#263136）；
    屏幕纵横比很高时（1216×2688 → viewSpan≈18.6）背景架轮廓探到天空上，就露出一圈锯齿黑块。
    V1.7 的「顶部 5% 色带」只是把它盖住，所以用户反馈「现在只是遮住了」。
  - 修复：`OpticalArchiveRenderer` 清屏色改为 `snap.fogColor`（莱茵主题）；透明主题的玻璃场景仍用
    `snap.backgroundColor`；`FINAL_FRAG` 的 `uBandTop` 色带、`setTopBandUniform()`、`TOP_BAND_RATIO` 全部删除。
    浅色主题清屏色与雾色本来就相同（#EAE5E1），不受影响。
  - 验证：MuMu 1216×2688 暗色主题，资料库**详情态**顶部干净无锯齿
    （`output/v19-test/final_home.png`、`relaunch.png`）；浏览态在「清屏=雾色」的早期包上已验证
    （`output/v19-test/fogclear.png`），删除色带后的新包未再单独截图（安装后直接进了详情态）。
- **网络中断后手动重播从头开始（改为续播）**：
  - 根因：网络错误后 `PlaybackRetry` 每 5 秒自动重试一次，用户手动重播也走同一条路 ——
    `playTrack()` → `setMediaItem(item)`，播放位置被重置为 0。
  - 修复（`audio/RhineAudioPlayer.kt`）：`onPlayerError` 记录中断位置 `errorResumeMs`（READY / ENDED 时清零）；
    `playTrack()` 新增 `resumeAtMs`，改用 `setMediaItem(item, startPositionMs)`；
    `togglePlayPause()` 在错误后的 IDLE 态先 `prepare()` 再 `play()`（同一 MediaItem 保留中断位置），并 `PlaybackRetry.cancel()`
    把恢复动作交给用户。
  - 修复（`MainActivity.loadAndPlayTrack`）：进入时记下 `previousKey`，同一曲目重试 / 重播时把
    `audioPlayer.resumePositionOnErrorMs` 作为 `resumeAtMs` 传入；换歌仍从 0 开始。
  - 追加（`audio/RhineMediaService.dropStreamCacheEntry`）：`onPlayerError` 里把流式 key 的
    SimpleCache 条目删掉 —— 中断的加载会留下半截 span，长度元数据不可信，续播 seek 会被它顶成 Source error。
  - 验证：编译 + 全量单测通过；**未能在设备上复现整条链路**（模拟器内用 Private DNS 断网后
    已建立的 keep-alive 连接不会断，拿不到播放错误）。需真机断网复测。
- **资料库「搜索结果」栏可替换成《当前歌单》**（设置 → 搜索结果 / 当前歌单（搜索栏））：
  - 设置项由布尔 `showSearchTab` 换成三态 `ArchiveSearchSlotMode`：`SEARCH`（搜索结果）/
    `CURRENT_PLAYLIST`（当前歌单）/ `OFF`（隐藏此栏）；旧 `archive_show_search` 键做迁移兜底。
  - `CURRENT_PLAYLIST` 时该栏的数据源直接返回 `customPlaylistTracks`（正在播放的歌单）。
  - 队列语义：新增 `customColumnActive` 标记区分「自定义栏顶替资料库选项」与「内容仍保留」；
    搜索栏换成当前歌单后，浏览其它资料库选项只 `parkCustomColumn()`（停用但保留内容），
    选中当前歌单栏本身不动队列。
  - 验证：模拟器上三档下拉可切换、第 5 个标签变成「当前歌单」并显示 30 首队列、
    切到每日推荐再切回内容仍在、重启后设置保持。
- **喜欢 / 取消喜欢提示弹窗重做**（新文件 `ui/LikeToast.kt`）：
  - 抽出独立文件 + `LikeToastEvents` 事件总线（`MainActivity` 只加一个 3 参调用），
    否则 `RhineDatabaseApp` 会撞 JVM 64KB 方法上限（`MethodTooLargeException`）。
  - 观感：顶部居中紧凑卡片（最宽 300dp），琥珀 / 低饱和描边 + 横向渐变底，入场 280ms 缩放上浮、
    心形 1.32 倍回弹关键帧、底部 1.9s 倒计时条，退场 240ms 淡出上移。
  - 取消喜欢用描边心 + 低饱和色；歌单收藏成功也走同一弹窗（`PlaylistFavorite.successEvents`）。
  - 验证：模拟器上单曲「喜欢成功」「已取消喜欢」两种弹窗均已截图确认；
    **歌单收藏成功弹窗未验证**（酷狗 / 波点无收藏写接口，只走闪红失败反馈）。
- **喜欢歌单「无反馈」复核**：失败反馈是 0.6 秒闪红 + 抖动（酷狗 / 波点没有收藏写接口，恒走失败；
  网易 / QQ 成功后红心填充），录屏逐帧确认动画确实触发（`output/v19-test/like.mp4`），用户已在模拟器上确认能看到。
  本轮复测：列表布局与网格布局的发现页红心点击后都会闪红（截图窗口 0.6 秒内才能抓到）。
- **导出已缓存音乐**（新文件 `audio/CachedAudioExporter.kt`）：
  - 资料库「已缓存」页操作行改为三按钮：播放全部 / **导出全部** / 清空已缓存；导出中按钮显示「导出中…」，
    按钮下方状态行实时显示「正在导出 x/y」，完成后显示「已导出 N 首 → 音乐/RMDKOTLIN」（有失败时带失败数）。
  - **成功文案长时间保留**：导出状态提升为进程级（`CachedExportFeedback`，反馈按用户要求停留更久），
    关闭 / 重新打开已缓存页、切换页面都不丢，直到下一次导出才更新；导出协程也改为进程级，
    导出中关闭页面不会中断任务（`exporting` 在 `finally` 中复位）。
  - Android 10+ 走 MediaStore 写入公共音乐 `Music/RMDKOTLIN/`（无需权限），写前先删同名 DISPLAY_NAME，
    重复导出不会产生「(1)」副本；Android 9 写入 `getExternalFilesDir(DIRECTORY_MUSIC)/RMDKOTLIN`。
  - 音频字节从手动缓存经 CacheDataSource（`setKey(cacheKey)`）读取，未缓存的条目跳过并计入失败，
    单曲失败不中断整批。文件名 `$title - $artist [$qualityTag].$ext`，非法字符替换为空格、截断 96 字符；
    扩展名按流式 URL 后缀猜（flac/wav/m4a/aac/ogg/opus，其余按 mp3）。
  - 验证：模拟器（Android 12）缓存 1 首酷狗试听 → 导出 → `/sdcard/Music/RMDKOTLIN/错的时间遇见对的你 - 郑大钱 [KUGOU · 试听].mp3`
    （960,142 字节与缓存一致）；重复导出无「(1)」副本；关闭再打开已缓存页成功文案仍在
    （`output/v19-test/export_fb12.png`、`export_fb13.png`）。Android 9 路径未在设备验证。
- **界面音效在部分手机无声**（真机 NX733J 复现并修复）：
  - 根因：`UiSoundFeedback` 的 SoundPool 使用 `USAGE_ASSISTANCE_SONIFICATION`，该 usage 路由到系统流
    （STREAM_SYSTEM / STREAM_SYSTEM_ENFORCED）。真机 `dumpsys audio`：系统流 `Muted:true`、`streamVolume:0`，
    媒体流 150/150 正常 → 所有界面音效被静音。部分机型默认静音系统流，所以表现为「部分手机没有声音」。
  - 修复（`audio/UiSoundFeedback.kt`）：`AudioAttributes` 改为 **`USAGE_MEDIA + CONTENT_TYPE_SONIFICATION`**，
    走媒体流，与音乐播放天然混音、音量跟随媒体音量；顺手修掉 `AssetFileDescriptor` 在 `SoundPool.load`
    完成前被 close 的竞态（改为 `onLoadComplete` 回调后关闭；加载失败记入 `failedLoads`，
    下次 `preload()` / `playCue()` 会重试）。
  - 验证：NX733J 真机安装后打开播放队列面板，`dumpsys audio` 出现本应用（uid 10639）的 SoundPool 播放器
    `usage=USAGE_MEDIA content=CONTENT_TYPE_SONIFICATION` 且已播放过；媒体流未静音（150/150）。
- 验证：`:app:compileDebugKotlin` / `:app:assembleRelease` / `:app:assembleDebug` 均通过；
  全量单测 **125 项 0 失败**（`LikeProbeTest` 端点断言同步改为 `/api/radio/like`；
  `NeteaseProtocolParsingTest` 的 `showSearchTab` 断言改为 `searchSlotMode = ArchiveSearchSlotMode.SEARCH` 并补导入）；
  协议正确性以插件实现为准。

### 2.0 V1.7（2026-12-09）资料库顶部黑色锯齿块修复（**已被 V1.9 的根因修复取代**）

- 版本号提升到 versionCode **127** / versionName **`V1.7`**。
- **现象**：资料库页面左上角（右上角也有一小块）有一团黑色锯齿块，会跟着 3D 场景一起动；
  只在高纵横比屏幕上出现：模拟器 1440×2560 没有，1216×2688 有；手机 1200×2608 有。
- **定位**：
  - 关掉 `drawRackInstances`（背景密集 CD 架的实例化绘制）后黑块消失 → 来源是背景卡片，不是 Compose 层；
  - 逐项排除都无效：候选视锥放宽 18%（改用真实视锥）、剔除镜头侧面栏位、按纵深剔除近距卡片，都没命中它；
  - 像素取样：黑块处 (11,20,24)，正常背景 (20,31,36) → 确实是场景几何，而不是清屏色。
- **修复**（按「用同色块盖住」的思路做，色值取自画面本身，所以没有接缝）：
  - `FINAL_FRAG` 增加 `uBandTop`：画面顶部 5% 改用「色带下沿那一行」的画面颜色填充，
    等于把那小块几何体换成背景，CD 盒位置与取景完全不动；
  - 合成阶段填充，明暗主题都自适应；详情态（镜头很近）不启用该色带。
- 验证：MuMu 模拟器（1216×2688）暗色与浅色主题下顶部都干净，色带像素与背景完全一致
  （暗色 (20,31,36)、浅色 (208,206,204)）；全量单测 125 项 0 失败。改动文件见 7.15。
### 2.0 V1.8（2026-12-09）波点歌单曲目补齐 + 酷狗云歌单链路（**未闭环，尚未发布**）

- 版本号提升到 versionCode **128** / versionName **`V1.8`**（**本版尚未发布**，包已打好待命）。
- **波点歌单点开没有内容**（已修好）：`BodianApiClient.fetchPlaylistTracks` 之前是空实现（注释写着「波点暂未开放歌单曲目接口」）。
  对照 Qt 插件 `bodian-0.1.8-2.rhineplugin` 后确认接口是开放的，已补齐 `service/playlist/{id}/musicList`（`pn` / `rn` 分页）。
  逐项核对结果：基址 `https://bd-api.kuwo.cn/api/`、请求头（`plat=win` / `channel=W1` / `ver=1.1.7` / `svrver=13` /
  `api-ver=application/json` / `brand=Windows` / `net=wifi` / `devid` / `qimei36` / UA `Dart/3.3 (dart:io)`）、
  歌曲字段映射（`id`/`rid`/`musicRid`、`name`/`songName`、`artists[]`、`album`、`albumPic`/`albumPic120`/`pic`、`duration`）
  都与插件一致；`service/playlist/fond`、`service/playlist/music`、`.../delete`、`service/playlist/userCreate`、
- **波点验证状态（务必复核）**：模拟器切到波点后搜索能出歌单（302 / 615 首 ✓）、每日推荐 30 首 ✓；
  但**点开搜索结果里的歌单后没有载入曲目栏**（两次点击都没打开自定义栏，可能是点击没命中，也可能是该接口还需复核）——
  发版前必须再确认这一条，不能只看代码就发。
  `service/collect/4/list`、`service/bang/{id}/musics` 原本就一致。**波点接口本身没问题，缺的只是歌单曲目这一个。**
- **酷狗「我的歌单 / 收藏歌单」列不出来**（**未闭环**）：
  - 根因方向：酷狗账号歌单走**云歌单体系（`listid`）**，与公开歌单（`specialid`，mobilecdn）不是一套 id，混用必然对不上；
    之前完全没接这套接口，所以「我的歌单」恒为空（账号本身没有歌单时为空是正常的）。
  - 已按 Qt 插件 `kugou-2.0.10.rhineplugin` 补齐整条链路：
    - 设备注册 `userservice.kugou.com/risk/v3/r_register_dev`（请求体歌单 AES、响应体同 key 解密）→ **实测能拿到真实 dfid**；
    - 用户歌单 `/v7/get_all_list`（`x-router: cloudlist.service.kugou.com`、明文 body + android 签名、`plat/userid/token` 进 query）；
    - 歌单曲目 `/v4/get_list_all_file_v3`（按 `listid`）；
    - 新建 `/cloudlist.service/v5/add_list`、删除 `/v2/delete_list`（云歌单加密协议：`key=md5(appid+appkey+clientver+clienttime)`、
      `p=RSA(PKCS1){aes,uid,token}`、请求体与响应体都用 `md5(aes)[0:16]` / `[16:32]` 做 AES-CBC）；
    - 设备指纹（guid / mid / dfid）与登录响应 `Set-Cookie` 落盘持久化（`rhine_kugou_device`），后续请求带 `Cookie` 头——
      原来指纹每次启动都换、登录 Cookie 也不带，这两点与插件行为不一致，是这次新发现并已补上的。
    - 发现页 / 资料库 / 歌单管理按「平台 + 是否榜单 + 是否账号歌单」分流（`MusicPlaylistSummary` 新增 `accountPlaylist`）。
  - **仍未闭环**：用户歌单与新建接口都回 `{"status":0,"error_code":30227}`。已逐项排除：路径前缀、`x-router` 有无、
    明文 android 签名 vs 云歌单加密协议、`Cookie` 请求头、`dfid` 请求头、`Content-Type`，以及「退出登录后重新扫码登录」——结果一致。
    设备注册本身成功，所以更像是**账号态与设备指纹的绑定关系**没对齐（插件侧还有 `KUGOU_API_MID`、WebGL 指纹与完整 Cookie 罐）。
  - 结论：本版**不建议发布**酷狗部分，建议回退酷狗云歌单相关代码，只发波点修复（见 4.5）。
- 全量单测 125 项 0 失败。改动文件见 7.16。
### 2.0 V1.7（2026-12-09）发现页歌单取轨分流 + 开屏黑弧修复

- 版本号提升到 versionCode **126** / versionName **`V1.7`**。
- **发现页选歌单没有内容**：同一个平台下「榜单」与「用户歌单」是两套取轨接口，
  此前发现页一律按榜单接口取：QQ 榜单要 `ToplistInfoServer/GetDetail`（topid），
  QQ 自建 / 收藏歌单要 `srfDissInfo`（tid），酷狗榜单要 `rank/info`、波点榜单要 `service/bang/{id}/musics`。
  混用后 QQ 的自建 / 收藏歌单取不到歌，表现为「点了没反应、也没有内容」。
  - `MusicPlaylistSummary` 增加 `isChart` 标记，各平台的榜单入口置位（网易云榜单 id 本身也能按歌单读，不分流）。
  - 新增 `playlistTrackRoute` / `fetchPlaylistTracksOf` 按「平台 + 是否榜单」分流，发现页与歌单管理共用。
  - 取不到曲目时不再静默：在发现页状态栏提示「歌单「x」暂无可播曲目」。
- **开屏左上角黑色东西 / 屏幕上出线**：开屏 2D 层的「白色」扫描弧（`scanWhiteRadius`，
  开屏前段半径高达 1500）在暗色主题下被画成近黑（17,24,27），会横穿屏幕角落形成一道黑弧，
  浅色主题下它是白色、贴在米色背景上看不见所以没暴露。
  - 定位方法：把这条弧临时染成品红，一帧即确认来源（不是 3D 场景本身）。
  - 修复：给扫描层传入「扫描中心到屏幕边缘的安全半径」，纸色弧超出范围时先淡出，收进画面后再画，
    终段的环形构图与挖缺口效果不变。
- 验证：MuMu 模拟器实测网易云精选卡（48 首）、QQ 飙升榜（30 首）、QQ 自建歌单「我喜欢」（85 首）均能载入并播放；
  开屏首帧不再出现角落黑弧。全量单测 125 项 0 失败。改动文件见 7.15。
### 2.0 V1.6（2026-12-08）网易云删除歌单修复 + 歌单管理按类型区分

- 版本号提升到 versionCode **125** / versionName **`V1.6`**。
- **根因**：网易云删除接口 `/api/playlist/delete` 必须同时传 `id` 与 `pid`（都要数字）。
  V1.4 起只把 `id` 从字符串改成数字，`pid` 一直没传，服务端对任何歌单都返回
  `{"code":400,"message":"请求参数错误"}`，表现为「删除失败：请求参数错误」。
  实测同一歌单：只传 `id` → 400；传 `id` + `pid` → `{"code":200,"id":...}`，歌单真的从列表消失。
- **修复**：
  - 删除请求体补上 `pid`（`id` / `pid` 同值、都是数字）。
  - 歌单管理浮层按歌单类型区分动作（依据 `/api/user/playlist` 的 `subscribed` 与 `specialType`）：
    - 自建歌单（`specialType=0`）→ 「重命名 / 删除」；
    - 收藏的歌单（`subscribed=true`，`specialType=300`）→ 「取消收藏」，走 `/api/playlist/subscribe` 的 `t=2`；
    - 系统歌单（`specialType=5` 我喜欢的音乐、`specialType=20` 年度 / 周年精选集）→ 只读，标注「系统歌单」。
  - 删除成功提示区分「已删除歌单」与「已取消收藏」。
- 验证：临时探针实测两种请求体的服务端返回（探针与临时日志已删除）；真机新建 → 删除成功；
  全量单测 122 项 0 失败。改动文件见 7.14。
### 2.0 V1.5（2026-12-08）网易云手机号登录修复

- 版本号提升到 versionCode **124** / versionName **`V1.5`**。
- **根因**：网易云发码接口 `/api/sms/captcha/sent` 的参数名必须是 `cellphone`，V1.3.0 起一直传的是 `phone`，
  服务端对任何号码都返回 `{"msg":"参数错误","code":400}`，而 V1.4 把 400 一律显示成「手机号格式错误」——
  表现就是「手机号登录一直提示手机号码格式不对」。实测同一号码：`phone` → 400 参数错误；`cellphone` → `{"code":200,"data":true}`；
  真·格式错误才返回 `{"code":400,"message":"手机号码不符合规范"}`。
- **修复**：
  - 发码请求体改为 `cellphone` + `ctcode`（抽出 `neteaseSmsSendPayload`，单测锁死参数名）。
  - 网易云 / 酷狗的手机号入口（发码、验证码登录、密码登录）统一先过 `normalizePhone`：
    去掉空格 / 短横线 / `+86` 前缀，必须是 11 位且以 1 开头的数字，否则本地直接提示「请输入 11 位手机号（纯数字，可带 +86）」。
  - 失败文案不再把所有参数错误都说成手机号格式问题：优先显示服务端原文（`message` 或 `msg`），并带上业务码。
  - 酷狗发码失败文案同步改准（20006 / 20010 从「手机号格式错误」改为「请求参数被拒绝（错误码 N）」）。
- 验证：临时探针实测网易云与酷狗服务端真实返回（探针已删除）；全量单测 122 项 0 失败。改动文件见 7.13。
### 2.0 V1.4（2026-12-08）歌单同步 / 收藏 / 蓝牙 / 失败重试 / 心形统一

- 版本号提升到 versionCode **123** / versionName **`V1.4`**。
- 本版汇总了此前未发布的改动：
  - **QQ 音乐歌单同步**：新增 `fetchMyPlaylists()`（自建 `PlaylistBaseRead/GetPlaylistByUin` + 收藏 `PlaylistFavRead`，
    收藏需要登录响应的 `encryptUin`，老凭据没有就只显示自建）；歌单曲目改走 `music.srfDissInfo.aiDissInfo / uniform_get_Dissinfo`
    （旧的 `fcg_v8_playlist_read.fcg` 已下线，表现为「歌单 0 首」）；搜索结果歌单的曲目数字段是 `song_count`。
  - **发现页新增「我的歌单 / 收藏歌单」标签**，雷达按平台取数（网易云 = 推荐歌单第一张 + 曲目，其它平台用榜单顶替）。
  - **蓝牙耳机无法控制**：Manifest 补 `androidx.media3.session.MediaButtonReceiver`。
  - **加载失败不再立刻切歌**：新增 `audio/PlaybackRetry.kt`（每 5 秒重试、最多 4 次约 20 秒）+ 设置项「加载失败处理」
    （切到已缓存歌曲 / 继续等待）。
  - **歌单收藏按钮**：发现页（行 / 网格卡 / 精选卡）、搜索结果歌单行、播放队列标题行「共 N 首音轨」旁边，
    状态由 `data/PlaylistFavorite.kt` 全局共享。网易云走 `setPlaylistSubscribed`，QQ 走 `PlaylistFavWrite` 的
    `FavPlaylist` / `CancelFavPlaylist`；酷狗与波点没有可用写接口，点击走失败反馈。
  - **心形样式统一**：详情页 `DetailHeartIcon` 与歌单收藏的 `DiscoverHeartIcon` 改为歌词页 `LyricsHeartIcon` 的 24 单位折线路径。
  - **歌单删除修复**：QQ 新增 `PlaylistBaseWrite/DelPlaylist`（先按 tid 反查 dirId，系统歌单 201–206 拒绝删除）；
    网易云 `/api/playlist/delete` 的 `id` 必须传数字（原来传字符串，表现为「删不掉」）。
- 验证：真机（MI 5s Plus / QQ 音乐）实测发现页收藏与取消收藏、QQ 歌单列表与曲目、媒体键上一首 / 下一首 / 暂停；
  搜索页与队列的收藏按钮、两个平台的删除未能实机确认。全量单测 119 项 0 失败。改动文件见 7.12。

### 2.0 未发布（2026-12-08）QQ 歌单同步 / 蓝牙媒体按键 / 加载失败重试

- **QQ 音乐歌单不同步（已修）**：
  - `loadPlatformData` 的 QQ 分支原本只拉榜单，从不拉用户歌单；「我的歌单」入口又被写死成只在网易云显示。
  - 新增 `QqMusicApiClient.fetchMyPlaylists()`：自建歌单走 `music.musicasset.PlaylistBaseRead / GetPlaylistByUin`，
    收藏歌单走 `music.musicasset.PlaylistFavRead / CgiGetPlaylistFavInfo`（要登录响应里的 `encryptUin`，老凭据没有就先只显示自建）。
  - 歌单曲目改走 `music.srfDissInfo.aiDissInfo / uniform_get_Dissinfo`（按 tid 分页）；旧的 `fcg_v8_playlist_read.fcg` 已下线，
    表现为「歌单打开 0 首」。
  - QQ 歌单只读：新建 / 重命名 / 删除 / 加入歌单在非网易云平台只给横幅提示。
- **蓝牙耳机无法控制（已修）**：Manifest 补 `androidx.media3.session.MediaButtonReceiver`（`MEDIA_BUTTON` 意图过滤）。
  之前没有这个接收器，耳机 / 线控按键送不到会话，应用未在前台时也唤不起服务。
- **加载失败不再立刻切歌**：新增 `audio/PlaybackRetry.kt`——失败后每 5 秒重试同一首、最多 4 次（约 20 秒），
  期间横幅提示「加载失败，正在重试（n/4）…」；窗口结束仍失败时按设置项「加载失败处理」：
  「切到已缓存歌曲」（默认，先同一首的已缓存版本，没有就往后找列表里第一首已缓存的）或「继续等待」（一直重试）。
  播放成功或用户主动换歌会取消重试。
- **真机验证（MI 5s Plus）**：QQ 的 7 个自建歌单全部显示，打开「我喜欢」队列 84 首并能播放；
  `dumpsys media_session` 显示 `MediaButtonReceiver` 已注册，媒体键 下一首 / 上一首 / 播放暂停 均生效；
  设置 → 03 播放 → 「加载失败处理」默认「切到已缓存歌曲」。
- **未验证**：加载失败重试的完整流程（需要一次真实的加载失败）；QQ 收藏歌单（老凭据缺 `euin`，重新登录后才有）。
- **踩坑**：根 composable `RhineDatabaseApp` 已顶到单方法 64KB 上限，这轮改动全部按「根方法零增长」实现
  （平台判断与门控放进各宿主 / 本地函数，状态复用现有 `myPlaylists`）。
- 改动文件见 7.11。

### 2.0 V1.3.0（2026-12-08）登录方式改版：账号密码 + 短信验证码

- 版本号提升到 versionCode **122** / versionName **`V1.3.0`**（新增登录方式按次版本号走）。
- **范围**：网易云、酷狗两个平台；波点与 QQ 音乐找不到可用的密码 / 验证码登录协议，保留扫码。
- **登录浮层**（`ui/TabScreens.kt` 的 `PlatformLoginOverlay`）：新增方式切换（扫码 / 账号密码 / 验证码）、
  单行输入框（密码掩码）、操作按钮（不可用时置灰）、验证码 60 秒倒计时、结果反馈行（失败红字、成功琥珀色）。
- **网易云**（`protocol/NeteaseApiClient.kt`）：`loginWithPassword`（weapi `/api/login/cellphone`，密码 md5）、
  `sendLoginSms`（weapi `/api/sms/captcha/sent`）、`loginWithSms`（验证码登录）；失败按业务码映射文案，验证码与密码分开提示。
- **酷狗**（`protocol/KugouApiClient.kt`）：`loginWithPassword`（网关 `/v9/login_by_pwd` + `x-router`）、
  `sendLoginSms`（网关 `/v7/send_mobile_code`）、`loginWithSms`（`loginserviceretry.kugou.com/v7/login_by_verifycode`）；
  参数走 AES/CBC/PKCS7（随机 16 位 key → md5 作 key、末 16 位作 IV）与 RSA 原始模幂，JSON body 原样参与 android 签名。
  - **踩坑**：`login.user.kugou.com` 的 HTTPS 证书不受信任，登录与发码都必须走 `gateway.kugou.com` 并带 `x-router` 头；
    参考实现里 `login_by_pwd` 没写 baseURL，默认就是网关。
- **反馈**：成功 → 浮层显示成功文案、落库凭据、1.2 秒后自动关闭并刷新数据；失败 → 浮层红字 + 状态文案。
- 验证：模拟器上用酷狗实测密码登录与发码的失败反馈（服务端 `error_code` 20028 / 20010）；
  网易云用临时探针单测真实调用三条失败路径（400 参数错误 / 400 手机号格式错误 / 503 验证码错误），探针已删除；
  新增 `PlatformLoginTest` 覆盖 AES / RSA / 脱敏 / 签名与两家的失败文案；全量单测通过。
- **未验证**：两个平台的成功登录路径（需要真实账号或手机验证码）。改动文件见 7.10。

### 2.0 V1.2.0（2026-12-08）

- 版本号提升到 versionCode **121** / versionName **`V1.2.0`**（布局改版按次版本号走）。
- **发现页布局优化**（针对 V1.1.10 窄屏版式的四处问题）：
  - **网格卡封面占满卡宽**：封面由 144pt 放大到 169pt（与卡宽一致），不再右侧留 25pt 空白；
    序号改为封面左上角墨色角标（与分组标题的编号块同一套样式）。
  - **标题不再被挤断**：「▶ 全部」由标题行右侧移到**封面右下角角标**（墨底纸字），标题与副标题都占满 169pt；
    精选卡同样改为角标，标题宽度 162 → 236pt。
  - **标签页吸顶**：页眉（`RHINE LAB / AUDIO ARCHIVE` + 大标题）改为随内容滚动，标签页用 `stickyHeader` 吸顶，
    滚到下面也能直接换标签（原来必须滚回顶部）。
  - **页眉收紧**：顶部留白 40 → 24pt，页眉与标签间距 14 → 12pt。
- **发现页新增「雷达歌单」标签**（网易云，共七标签）：与资料库第 3 栏同源——`fetchPersonalizedPlaylists(18)` 的
  第一张歌单 + 它的曲目（`take(30)`）；第 01 条是歌单本身（带「▶ 全部」），其后是曲目；工具 chip「在资料库打开 ↗」。
  首次进入该标签时按需拉取，不改根 composable（`discoverPlaylists` 登录后是「我的歌单」，不能拿来当雷达源）。
  - **依据说明**：Qt 侧 `radar` 只出现在资料库第 3 栏逻辑（`MusicLibrary.cpp:345` / `SettingsSchema.cpp:130`），
    网易云 provider 描述文件不在本检出（`MusicBridge/plugins/descriptors/` 只有 `local.json`、`siren.json`），
    因此**无法从代码证实 Qt 网易云发现页是否有 radar 标签**；V1.1.10 的六标签是按 `MusicDiscover.cpp` 里出现过的
    tab id 定的。「雷达歌单」标签是按用户要求补的，不是 Qt 对齐结论。
- 验证：MuMu 模拟器（1440×2560）安装正式包逐项截图——推荐歌单（封面占满卡宽 / 序号与「▶ 全部」角标 / 标题占满）、
  滚动后标签吸顶、每日推荐 / 排行榜 / 分类歌单 / 历史列表行、分类选择器（3 列 chip，「全部」选中态）、
  雷达歌单（歌单行 + 曲目行）；点封面角标「▶ 全部」直接开始播放整张歌单且不跳页；
  logcat 无 FATAL / 着色器报错；全量单测 110 项 0 失败。
- **帧数监测面板**：设置 → 09 性能与诊断 → 实时性能诊断面板（`showPerformanceHud`，默认关闭）会盖住右上角标签，
  验证时已关掉；本版未改其行为。
- 改动文件见 7.9。

### 2.0 V1.1.10（2026-12-08）

- 版本号提升到 versionCode **120** / versionName **`V1.1.10`**。
- **发现页改为 Qt 安卓端窄屏版式**（`ResponsiveHudLayout::discover`，393pt，与已移植的详情页 / 歌词页一致；
  桌面 5 列 `DiscoverMusicCard` 版式未采用）：
  - 新增 `ui/DiscoverScreen.kt`：固定页眉（`RHINE LAB / AUDIO ARCHIVE` + 大标题）+ 4 列标签（83×44，琥珀下划线 76×2，
    0.24s 缓动）+ 3 列分类 chip（113×36）+ 2 列工具 chip（172×36）+ 精选卡（353×116，左琥珀条、`FEATURED / 今日档案`、
    右侧 80pt 封面）+ 墨色编号块小节头（右侧 `SELECTED / N`）+ 双列网格（169×186，封面 144）+ 68pt 列表行 + 「加载更多 ↓」。
  - 标签按平台能力裁剪（对齐 Qt `ProviderRegistry::discoverTabs`）：网易云六标签（推荐歌单 / 每日推荐 / 排行榜 / 新专辑 /
    分类歌单 / 历史）；QQ / 酷狗 / 波点把现有榜单数据挂在 `playlists` id 上复用精选卡 + 网格；塞壬 / 本地用 `catalog` 标签显示行列表。
  - 新增 `NeteaseApiClient.fetchPlaylistCategories()`（`/api/playlist/catalogue` 的 `sub[].name`，去重保序）；
    分类选择器一次显示全部分类（Qt 窄屏 `CategoryPageSize = 40` 且窄屏不画翻页按钮，实际也只显示首页）。
  - 封面按 url 走独立 `LruCache<String, Bitmap>(48)`（`maxDim = 256`），网格 / 行放进 `LazyColumn`，只加载可见封面。
  - 删除 `ui/TabScreens.kt` 里旧的 `DiscoverScreen`；`TerminalPageHeader` / `TerminalSectionHeader` /
    `RhineArrowRightIcon` / `itemsIndexed` 仍被其他页面使用，无死代码。
- **踩坑**：
  - 三个 `List<T>.toDiscoverEntries()` 扩展函数 JVM 签名冲突（`Platform declaration clash`）→ 改名
    `toDiscoverAlbumEntries` / `toDiscoverTrackEntries` 并补导入。
  - 往根 composable `RhineDatabaseApp` 加状态触发 `MethodTooLargeException`（单方法 64KB 上限）→ 把封面下载提到顶层
    `private suspend fun downloadCoverBitmap(client, url, maxDim)`，封面缓存与 `loadCover` 移入 `DiscoverTabHost`，
    根 composable 体积小于改动前。**后续再往根 composable 加代码可能再次撞上限，方向是继续拆小根 composable。**
- 验证：MuMu 模拟器（1440×2560）安装正式包逐标签截图核对——推荐歌单（页眉 / 4 列标签 / 精选卡 / 双列网格 / `SELECTED / 6`）、
  每日推荐（工具 chip「在资料库打开 ↗」+ 68pt 行）、排行榜（行 + 「▶ 全部」）、新专辑、分类歌单（chip「分类：全部 ↓」）、
  分类选择器（3 列 chip，「全部」选中态）、历史（标题「播放历史」）；logcat 无 FATAL / 着色器报错；全量单测 110 项 0 失败。
- 改动文件见 7.8。

### 2.0 V1.1.9（2026-12-08）

- 版本号提升到 versionCode **119** / versionName **`V1.1.9`**。
- **透明主题（新增）**：从上游 v2.0.0 同步「透明」CD 架模型与着色（`output/android-resources/glass/glass-cassette.*`
  + `glass-surface.png`，着色器 type 13 / 14 / 15 / 16 / 17），设置 → 05 终端偏好 → 主题可在「莱茵 / 透明」间切换；
  透明主题固定使用暗色画面（只影响最终呈现，不改动已保存的「界面配色」）；不含液态玻璃播放控制栏。
- **透明主题光盘改纯色**：光盘不再采样封面贴图，改为与封条同色的纯色（封面 8×8 网格平均色 `sealColorFor(actor)`），
  玻璃外盖不再挖洞（`coverWeight = 0`），光盘作为盒内实体透过玻璃可见。
- **透明主题新增「CD 盒透明度」**：设置项位于「主题」下方，±10 步进、范围 0–100、默认 60%（原观感），
  只作用于玻璃外盖（type 15）的 alpha，映射 `opacity = (100 - T) / 40`（0..2.5）。
- **歌曲目录滑动手感**：步长由固定 56px 改为 46dp（约一行高度，1:1 跟手）；手势由 `detectVerticalDragGestures`
  改为 `Modifier.scrollable`（松手带惯性）；选中项变化时列表用 `animateScrollToItem` 平滑滚动；
  累加器保留余量，慢拖与惯性滑行都不丢步。
  - **方向符号（踩过）**：`scrollable` 的 delta 与手指同向（手指上滑为负），必须取反才与旧手势一致
    （手指上滑 → 选中项下移）。首版写反了（实测上滑 400px 选中项 17 → 15），已改为 `onScrollStep(-steps)`。
- **莱茵主题正面曲目标签贴纸保持不变**：开发中曾误删，验证后已还原（`DiscGeometry.kt` / `LabelGlyphs.kt`
  回到 HEAD，渲染器与 `MainActivity` 的标签调用全部插回），因此相对 V1.1.8 无差异；玻璃主题仍不画贴纸。
- 验证：MuMu 模拟器（1440×2560 @640dpi）实测——透明主题资料库 / 详情页光盘为纯色且与封条同色；
  CD 盒透明度 0 / 60 / 80 / 100 四档均生效且两端钳制（0% 盒体最实、100% 最通透）；
  莱茵主题资料库与详情页正面曲目标签贴纸正常；歌曲目录慢速上滑 400px → 选中项 +2 步（约 1:1），
  快速轻拂松手后选中项继续滑动（惯性生效）。logcat 无 FATAL / 着色器报错；全量单测 110 项 0 失败。
- 改动文件见 7.7。

### 2.0 V1.1.8（2026-12-07）

- 版本号提升到 versionCode **118** / versionName **`V1.1.8`**。
- **播完一首不跳下一首（已修复）**：`DisposableEffect(Unit)` 只注册一次播放器回调，闭包捕获的是首次组合时的
  `stepPlayback` / `archiveTracks`（那时列表还是空的），`stepPlayback` 首行 `if (archiveTracks.isEmpty()) return`
  直接返回。现在用 `rememberUpdatedState` 让回调读「最新一次组合」的闭包（`latestOnTrackEnded` / `latestOnNext` /
  `latestOnPrev` / `latestOnPlaybackError`），不改 `stepPlayback` 内部引用，避免影响 3D 场景的
  `controller.onCellChanged / onCellTapped`。真机实测 `track ended mode=SHUFFLE idx=1 size=30`，并观测到 02/30 → 21/30 跳曲。
- **详情页播放顺序图标画错（已修复）**：详情页「随机播放」两条路径都经过同一点（`w*0.84, h*0.50`）没有交叉，
  画成了「>」；列表循环 / 单曲循环箭头不对称；「1」角标压在图标右下。现在详情页与歌词页统一用
  `ui/RhineTheme.kt` 的共用图标 `RhineRepeatIcon` / `RhineShuffleIcon`（歌词页那套正确的 24 网格路径，
  描边 `1.5f * k`，`StrokeCap.Butt` + `StrokeJoin.Miter`），「1」角标改 `Alignment.Center`、字号 `6f * unit`。
  四张图标截图判读通过（顺序「→」、列表循环箭头对称、单曲循环「1」居中、随机播放真正的交叉「✕」）。
- **被 B 站等应用打断后不恢复播放（已修复）**：ExoPlayer 收到 `AUDIO_FOCUS_LOSS` 后已放弃焦点并暂停，
  而 B 站这类应用结束时不会再发 `AUDIOFOCUS_GAIN`，系统也不补发，所以自己盯着外部播放、等它停下来再续播。
  按 Qt 版 `RhineMediaService.java` 移植状态机：`AudioPlaybackCallback` 事件驱动 + 必须先见过外部出声
  （`sawExternalPlayback`）再安静满 1200 ms 才重新申请焦点，拿到 `GRANTED` 才 `player.play()`，
  `DELAYED` 转等系统 GAIN，`FAILED` 有限次重试（5 次 × 1 s）后放弃。
  - 外部忙判定：通话中 / 有导航·助手·语音通话·闹钟类活跃配置 /（`pauseConfirmed` 且过 450 ms 尾部窗口）且
    `isMusicActive()`；故意跳过 `USAGE_MEDIA` / `GAME` / `UNKNOWN`（B 站视频内暂停会留 `state:paused` 配置，
    公开 API 区分不了）。
  - **Android 15 后台焦点限制（关键坑，见 5.9）**：targetSdk ≥ 35 的应用必须是「顶层应用」或「正在运行前台服务」
    才能请求音频焦点，否则 `requestAudioFocus()` 直接返回 `AUDIOFOCUS_REQUEST_FAILED`。media3 在播放暂停后会
    `stopForeground`，于是后台自动续播永远拿不到焦点（实测焦点栈空、`mode=0`、`isMusicActive=false` 仍返回 0；
    切回前台立刻返回 1）。现在重写 `onUpdateNotification`，被打断等待期间把 `startInForegroundRequired`
    钉成 `true`，恢复或放弃后交回 media3 默认判断。
  - 真机实测（MI 5s Plus + B 站官方包 `tv.danmaku.bili`）两轮：打断后 20 秒内不抢焦点（B 站持续播放、
    焦点栈只有 B 站）；退出视频后 `external audio playback ended` → `resume focus request result=1` → `resuming`，
    我们的应用恢复 `PLAYING` 且 B 站仍在前台；媒体键主动暂停后 6 秒内不会被误恢复，服务正常退出前台。
- **喜欢按钮反馈（已修复）**：成功变实心琥珀心；失败改为**闪红 + 震动，不再弹「操作失败」横幅**。
  失败信号用 `SharedFlow<Unit>`（`likeFailFlow`）跨层传递 —— 用 `mutableStateOf` 计数时子层 `DetailSheet`
  只收到 `tick=0` 不重组；动画必须在 `LaunchedEffect` 里用 `coroutineScope { launch {...}; launch {...} }` 包裹，
  直接 `launch` 会被父协程完成立刻取消（0 反馈的根因之一）。震动 360 ms、闪红 620 ms。
  录屏 140 帧中抓到 32 个红色帧（4 次失败对应 4 次闪烁），整屏无横幅。
- 全量单测 110 项 0 失败；改动文件见 7.6。
### 2.0 V1.1.7（2026-12-06）

- 版本号提升到 versionCode **117** / versionName **`V1.1.7`**：V1.1.6 标签已推送，红心修复按正式版改为 1.1.7 重出包。
- **红心「喜欢」跨平台失效（已修复）**：非网易云平台点红心**完全无反应**，原因是两处硬闸门——
  `DetailSheet.kt` 的 `onClick = { if (canLike) onToggleLike() }`，而 `canLike = supportsLibraryActions`
  只对「网易云且已登录网易云」为真；即便进了 `toggleLike`，`MainActivity` 里还有
  `if (track.platform != MusicPlatform.NETEASE) return`，且红心状态只存在 `neteaseLikedIds`（键 `netease:<id>`）。
  现在抽出 `LikeCapable` 接口 + `LikedSongsStore`（`平台id:歌曲id` 落 SharedPreferences），
  红心门控改为 `canLikeTrack`（所有平台可点，未登录时给明确失败提示），
  `canLike` 继续只门控「＋ 加入歌单」，K7 语义不变。
  - **QQ 音乐**：`music.musicasset.PlaylistDetailWrite` 的 `AddSonglist` / `DelSonglist`（`dirId 201` 即「我喜欢」歌单）。
    写入与读回必须用**官方 Android 身份 comm**（`ct=11` / `cv=v=14090008` / `chid=10003505` /
    `tmeAppID=qqmusic` / `qq=<uin>` / `authst=<musickey>` / `tmeLoginType=1`）；网页身份
    （`ct=20` / `cv=1803` / `tmeLoginType=2`）写接口一律返回 `code=80105`
    （两套独立开源实现记录同一现象：2026 年起 QQ 对明文 musicu 写请求统一拦截，调参无效）。
    写后用 `SongFavRead/IsSongFanByMid` 读回校验，避免「返回 0 但未生效」；
    数字 songId 缺失时用 `pf_song_detail_svr/get_song_detail_yqq` 按 mid 反查。
  - **波点音乐**：`playlist/fond` 取「我喜欢」歌单 id，`playlist/music`（加）/ `playlist/music/delete`（删），走桌面协议签名。
  - **酷狗 / 塞壬 / 本地**：没有可用的服务端写接口，红心落本地清单，不伪造服务端成功。
  - 真机实测（MI 5s Plus，QQ 音乐已登录）：点心形 →「已添加到喜欢的歌曲」且心形琥珀实心（琥珀像素 657，空心态 0）；
    `am force-stop` 冷启动后仍实心；再点 →「已取消喜欢「연애의 조건 (LOVE OPTIONS) (恋爱的条件)」」且空心。
- 全量单测 110 项 0 失败；改动文件见 7.5。

### 2.0 V1.1.6（2026-12-06）

- **QQ 音乐扫码二维码加载不出来（已修复）**：`QqMusicApiClient` 把 ptlogin 路径写成 `/ssl/ptqrshow`、`/ssl/ptqrlogin`，
  这两个路径现在一律 302 到 https://www.qq.com（空 body、无 `qrsig`），于是图片解不出来、轮询 key 为空，
  界面只剩一个空框加一句误导性的「请使用手机 QQ 扫码确认」。改为 `/ptqrshow`、`/ptqrlogin` 后分别返回
  200 image/png + `qrsig` 与 `ptuiCB('66',…)`；另外没取到二维码时直接报错，不再显示空框。
- **波点音乐扫码后打不开（已修复）**：二维码本身能显示，但编码的 `h5app.kuwo.cn/m/bodian-qr/index.html`
  已 404（COS NoSuchKey）。改用波点 App 现在识别的载荷
  `https://bodian-oia.kuwo.cn/bodian/download.html?pageName=login_pc&pt=3&id=<qrCode>`；
  「已扫码但手机端未确认」（业务码 11027）不再作废二维码，改为继续轮询并提示确认。
- **真机实测**（覆盖安装）：QQ 与波点二维码均正常显示，截图解码核对载荷无误
  （QQ 为 `http://txz.qq.com/p?k=…&f=716027609`，波点为上面的 bodian-oia 链接）；
  未用账号实际扫码完成登录，「扫码 → 确认 → 换取凭据」后半段未验证。
- 全量单测 110 项 0 失败；改动文件见 7.4。
### 2.0 V1.1.5（2026-12-06）

- **红心「未找到接口」（已修复）**：`NeteaseApiClient.setSongLiked` 原走 weapi `/api/like`，该路径已下线，
  服务端返回 `{"code":404,"message":"接口未找到！"}`，被 `runMutation` 原样显示成「操作失败：接口未找到！」。
  匿名探测确认 `/api/song/like` 路径存在（301 需登录）、参数名必须是 `trackId`（用 `id` 会 400）。
  现在改走 `LIKE_ENDPOINT = "/api/song/like"`，请求体由 `likeRequestPayload()` 构造（`trackId` / `like` / `alg=itembased` / `time=3`）；
  `runMutation` 对 301 / 302 提示「登录状态已失效，请重新登录」。新增离线回归测试 `LikeProbeTest`（3 项）。
  实测：点心形 →「已添加到喜欢的歌曲」，强制重启后心形仍实心（服务端确实写入），再点一次可取消。
- **歌曲手动缓存（独立配额）+「已缓存」列表页**：
  - 手动缓存是独立的 `SimpleCache`（`filesDir/song-cache/audio`，上限 512 / 1024 / 2048 / 4096 MiB，默认 1024），
    与播放时的流式缓存互不挤占；缓存键 `rmd-song:<平台>:<歌曲 id>:<音质档>`，播放侧由 `SongCacheRouting` 按键分流。
  - 清单落 `filesDir/song-cache/cached-songs.json`（放 filesDir 而非 cacheDir，避免系统回收缓存目录时把清单一起删掉）。
  - 入口：详情页操作面板、搜索结果行、资料库「缓存本单」、歌手 / 专辑浮层「缓存全部」、设置「08 存储与缓存」。
  - 「已缓存」列表页：下载中（进度条 + 取消）/ 失败 / 已完成三态，支持播放全部、清空、单首删除。
  - 离线播放：命中「当前音质档 + 已完整落盘」的条目时不再在线解析，直接用清单里的直链并带上稳定缓存键。
  - 实测（MuMu）：单曲 26,954,183 字节落盘并写清单；整单缓存跑到 9 首 / 285.1 MiB；删除、取消、清空均与磁盘一致
    （清空后目录 32K、无 `*.exo` 残留、批次中止）。
- 全量单测 106 项 0 失败；改动文件见 7.3。
### 2.0 V1.1.4（2026-12-06）

- **快速拖动 3D 场景切换歌单卡顿（已修复）**：拖动时每跨一格都会触发一次 `loadAndPlayTrack`（网络解析播放地址 + 两张标签位图），
  并让封面预取 effect 重启（一轮约 43 次）；渲染器又在一帧内把封面 / 标签队列全部上传完（`texImage2D` + `glGenerateMipmap`），
  同一张封面位图还会被反复重传。
- **修法**：渲染器按封面键记录已上传位图的弱引用，重复投递不再重传；每帧最多上传 2 张封面、生成 2 张标签，
  队列没清空就主动要下一帧。宿主侧 `onCellChanged` 不再逐格解析曲目，改为停手 160 ms 后按当前栏与选中项解析一次
  （点击卡片时取消待定加载）；选中音效节流 70 ms；封面预取在同步栏位后延迟 120 ms 形成防抖。
- **实测**（MuMu，同一组 8 次横滑）：拖动中 HUD 帧率由 59 / 23 / 41 / 57 FPS 变为 59 / 60 / 61 / 60 FPS；
  停手后回到 0 FPS；点击卡片仍立即播放；封面与标签正常。
- 全量单测 95 项 0 失败；改动文件见 7.2。
### 2.0 V1.1.3（2026-12-06）

- **资料库一选项一列 CD**：`ui/RhineTheme.kt` 的 `ArchiveSlotKey` 带 `archiveLane`（搜索 0 / 喜欢 1 / 每日 2 / 雷达 3 / 专辑 4），
  `MainActivity.kt` 改用固定列模型 `sceneColumns` / `columnSpecs` / `liveSceneColumns`，`archiveTracks = tracksForTab(activeArchiveTab)`。
  模拟器实测切换 5 个选项时机架区域像素差 21.1%–25.9%（改动前 4.3%–7.5%），UI 区域差 0.0%。
- **闲置 0 FPS / 后台停渲染**：`RENDERMODE_WHEN_DIRTY` + `onInvalidate` / `needsFrame()`，环境量静止冻结、相机收敛按位移判定；
  `OpticalArchiveView` 的失效回调改为实例字段，`onPause` 不解绑（暂停态 `requestRender()` 只置位，解绑会掐断续帧链），
  `onDetachedFromWindow` 按 `===` 身份比对解绑；开屏时钟改跟墙钟（`bootDt` 上限 1.0 秒/帧）。
  实测前台暂停播放 HUD 0 FPS、GLThread / RenderThread 0.0%；HOME 后台同样 0.0%。
- **启动不默认续播**：先建后拆的启动顺序下旧逻辑会漏判。现在延迟 400 ms 后按「存活实例数 ≤ 1 且最近一次销毁不是配置变更」判定，
  再比较服务侧 `lastPlayReadyAtMs` 与 `uiDestroyedAtMs`，命中则 `RhineMediaService.pauseLegacyPlayback(...)` 淡出后暂停。
  实测播放中销毁界面重开，`dumpsys media_session` 由 `state=3` 变 `state=2`。
- **切回前台后 3D 整屏拉花（已修复）**：EGL 上下文重建时 `onSurfaceCreated` 漏重置 HDR 离屏 FBO 句柄，
  `rebuildHdrFbo` 见 `fboId != 0` 且尺寸相同就直接返回，合成遍继续采样旧编号 → 采到别的纹理（开屏品牌字贴图）并拉伸铺满。
  现在上下文重建后所有 GL 句柄一律作废（HDR / LDR / TAA 历史 / FSR / 深度拷贝的 fbo + tex 成对清零），
  封面只清句柄、由宿主读 `consumeCoverTexturesLost()` 重送。验证：两次「返回 → 切回前台」画面干净；
  临时关闭 `setPreserveEGLContextOnPause` 复现真实上下文丢失后仍干净（已恢复该设置）。
- 全量单测 95 项 0 失败；改动文件见 7.1。
### 2.0 V1.1.2（2026-12-06）

- **详情页播放/暂停圆环过小（已修复）**：根因在 `ui/DetailSheet.kt` 的两个 `Canvas`（进度条 + 传输区圆环）——
  `unit` 是 dp，而 `DrawScope` 内部是**像素**坐标，直接 `40f * unit` 会把整组图形缩成 1/密度
  （模拟器 density 4 → 圆环只有 Qt 的 1/4）。
- **修法**：新增 `unitPx = unit * density.density`，两个 Canvas 内的半径 / 线宽 / 刻度 / 播放头全部改用 `unitPx`；
  圆环同时改成与 Qt `ellipse` 一致的画法（line 色实心圆 + 内缩 0.6 的 paper 圆）。
- **实测**（MuMu 1440×2560）：外环 293 px = 80 单位、墨盘 213 px = 58 单位、琥珀点轨道 127.8 px ≈ 35 单位、
  刻度 26 px = 7 单位、播放头 37 px = 10 单位；与 Qt 参考图逐像素吻合（外环 574–865 vs Qt 574–866）。
- 全量单测 86 项 0 失败。改动文件：`ui/DetailSheet.kt`、`app/build.gradle.kts`、`MainActivity.kt`（版本兜底）。

### 2.0.1 V1.1.1（2026-12-06）

- 详情页与新增的全屏歌词页按 **Qt 安卓端**（`com.rmd4a.app` v1.3.33 窄屏版）重排；
  歌曲操作 / 歌词操作面板内聚在各自页面里。
- CD 盒贴纸改为动态文字（`scene3d/LabelGlyphs.kt` + `DiscGeometry.musicLabelPlane()`）。
- 暂停键圆点：暂停时停在当前位置，不再回到原点；只有换曲目才归位（`DetailOrbitState`）。
- 歌词请求加代数守卫（切歌 / 重取后旧结果丢弃）；「重新查找歌词」不再预删磁盘缓存；
  本地歌曲支持按「歌名 歌手」跨平台补词。
- 音质标签按 Qt 两套文案映射（`ui/QualityLabels.kt`）；`MusicTrack.artistId` 补齐。
- 全量单测 86 项 0 失败；MuMu 模拟器（Adreno 640）对照 Qt 参考图验证通过；真机仍未验证。

### 2.1 开屏动画跑到左上角（已修复）

- **根因**：`ui/BootOverlay.kt` 里 5 处 `withTransform { scale(...) }` 没传 pivot。
  Compose 的 `DrawTransform.scale(scaleX, scaleY, pivot = center)` 默认绕**画布中心**缩放，
  而开屏层是以左上角 (0,0) 为原点、按「舞台高度 = 1080」换算铺满全屏绘制的；手机端
  `unit`（1 舞台单位对应的像素）> 1，于是整层被甩到屏幕左上方之外。
- **修法**：5 处 `scale(...)` 全部显式传 `pivot = Offset.Zero`（外层舞台缩放、品牌三行 0.76、
  scan 的 sceneScale、ringScale、PERMISSION 字形缩放）。
- **验证**：真机抓 4 帧截图，圆圈扫描 / PERMISSION AUTHORIZED / 品牌三行 / 底部
  POWERED BY / ENTER SYSTEM 全部归位；点 ENTER SYSTEM 热区（屏幕约 870,1713）可正常跳过。

### 2.2 包名 / 版本 / 正式版签名

| 项 | 旧值 | 新值 |
|---|---|---|
| applicationId | `rhine.music.database` | `com.rmdkotlin.app` |
| 应用名（label） | Rhine Music | **RMDKOTLIN** |
| versionCode / versionName | 10331 / `1.3.31-kt` | 119 / **`V1.1.9`** |
| 签名 | `Rhine-Music-Database.key` | **`RMDKOTLIN-release.key`**（新建） |

- 新密钥在仓库根：`RMDKOTLIN-release.key` + `RMDKOTLIN-release.key.password.key`
  （PKCS12，alias `rmdkotlin-release`，RSA 4096，有效期至 2056-11-27，
  SHA-256 `29:36:B1:D9:07:9B:75:1E:15:7C:83:8B:AA:A3:76:99:7A:10:16:4B:FE:88:75:26:96:85:0B:2E:AB:E3:D7:0A`）
- ⚠️ 签名与旧正式版不同，**无法覆盖升级旧版**，需卸载后安装。
- ⚠️ `.gitignore` 只忽略 `*.key`，**口令文件 `*.password.key` 不会被忽略，不要提交**。

### 2.3 抗锯齿新增 TAA / FSR

- `protocol/MusicModels.kt`：`AaMode` 追加 `TAA("taa")`、`FSR("fsr")`（追加在末尾，不影响已有 ordinal）。
- `data/RhineSettingsStore.kt`：新增 `fsrSharpnessPercent`（默认 50，键 `fsr_sharpness_percent`）。
- `scene3d/OpticalShaders.kt`：
  - `FINAL_FRAG` 增加 `aaColor` / `useAa` / `skipAcrylic` 三个 uniform，一个着色器兼作
    「LDR 中间结果」与「呈现」；
  - 新增 `TAA_FRAG`、`EASU_FRAG`、`RCAS_FRAG`，移植自 `Qt/shaders/{taa,fsr1_easu,fsr1_rcas}.frag`。
- `scene3d/OpticalArchiveRenderer.kt`：
  - **TAA**：Halton(2,3) 8 相位抖动投影 + LDR 中间目标 + 历史双缓冲；历史按**深度 + 上一帧
    viewProj** 做相机重投影（**没有**桌面版的 velocity 几何通道——那要多画一遍全部几何），
    3×3 邻域夹紧，历史权重 0.9。深度用 `glBlitFramebuffer` 从场景 FBO 拷到深度纹理，
    不改动原 FBO 的深度附件。
  - **FSR**：LDR（渲染分辨率）→ EASU → 显示分辨率 → RCAS；锐度按 `Qt/src/fsr/FsrSharpness.h`
    的 1/√放大倍数 衰减。
  - 后处理着色器**按需创建**（`ensurePostPrograms()` + `runCatching`），失败只让 TAA / FSR
    退回「关闭」，不影响启动。
- `ui/TabScreens.kt`：抗锯齿下拉自动带出 TAA / FSR；TAA / FSR 各有一句说明文案；
  FSR 模式多一行「FSR 锐化」步进器（±10%）。
- `MainActivity.kt`：下发 `fsrSharpnessPercent`、新增 `onStepFsrSharpness` 回调、
  版本号兜底字符串改 `V1.1.2`。

---

## 3. 真机验证结论

**设备**：小米 MI 5s Plus（`lineage_natrium`），Android 15，1080×1920，density 420，
adb serial `ccb073de`。（骁龙 821 + Adreno 530，老机型。）

- 安装、冷启动 848 ms，无 FATAL，进程常驻，logcat 无着色器编译/链接报错。
- TAA / FSR 场景均正常渲染，无花屏 / 黑屏 / 错位；FSR 边缘比 TAA 更干净。

### 帧率（渲染分辨率 60% → FBO 648×1152）

| 抗锯齿模式 | FPS |
|---|---|
| 关闭 | 15 |
| FXAA | 15 |
| **TAA** | **15** |
| **FSR** | **11** |

→ TAA 在这台机器上几乎零开销；FSR 因 EASU + RCAS 跑在 1080×1920 全屏分辨率，约掉 27%。

### 与手机上另一个版本对比

手机上另装的是 **Qt 版**（包名 `rhine.music.database`，versionName 1.3.26，
启动活动 `org.qtproject.qt.android.bindings.QtActivity`，后端 **Vulkan / Adreno 530**）。

| | Qt 版 1.3.26 | Kotlin V1.1.1（渲染路径与 V1.1.2 相同） |
|---|---|---|
| 渲染后端 | Vulkan | OpenGL ES 3.0 |
| 空闲 | **2.0 FPS「按需休眠」**（帧间隔 973.8 ms，约 1 Hz 心跳，不是渲染速度） | 15 FPS（持续满帧渲染） |
| 持续滚动列表 | **18.6 FPS**（渲染 75%，画质模式关闭，Draw calls 21，常驻内存 303.3 MiB，主进程 CPU 4.0%） | 15 FPS @60%（Hero 3 / Rack 244）<br>**11 FPS @75%**（810×1440，空闲 10 FPS，Hero 6 / Rack 238） |

- **同为 810×1440 时，Kotlin 版比 Qt 版慢约 40%（11 vs 18.6 FPS）**。
- Kotlin 版用 GLSurfaceView 持续渲染，空闲也满帧跑（费电）；Qt 版空闲几乎不画。
- 非完全等价对比：后端不同（GLES 3.0 vs Vulkan）、场景实例数不同、Qt 侧「画质模式」为关闭。
- 帧率随分辨率近似线性下降（60%→75% 像素 ×1.56，FPS 15→11）→ **主要是填充率瓶颈**。

---

## 4. 待办

### 4.1 渲染性能剖析（**已完成**，工具已内置）

**做法**：`OpticalArchiveRenderer` 增加 `profilingEnabled` 开关；开启后每段绘制后调 `glFinish()`，
把每段的「CPU 提交」与「等待 GPU 完成」拆开计时，每 30 帧往 logcat 输出汇总（tag `RhineOpticalGLES3`）。
开关入口：设置 → 09 性能与诊断 → **渲染剖析**（`renderProfiling` 设置项，键 `render_profiling`）。

**实测结果**（648×1152，抗锯齿关闭，滚动列表时）：

| 段 | CPU 提交 | GPU（排序前） | GPU（排序后） |
|---|---|---|---|
| prep | 0.01 ms | ~1 ms | ~0.03 ms |
| floor | ~0.8 ms | ~5.9 ms | ~5.9 ms |
| **rack（背景 CD 架）** | ~1.1 ms | **~47.5 ms** | **~31.6 ms** |
| hero（精模 CD） | ~2.2 ms | ~3.9 ms | ~4.0 ms |
| post（色调映射 + 亚克力） | ~0.7 ms | ~8.5 ms | ~8.6 ms |
| **合计** | **~4.6 ms** | **~67 ms** | **~50 ms** |

**结论**
- **GPU 占 ~93%，CPU 只占 ~5 ms** —— 每帧 CPU 提交完全不是瓶颈，Vulkan 对此帮助有限。
- **背景 CD 架一段独占 70% 的 GPU 时间**：244 个实例 × 3 个部件（Frosted / Ivory / Diffuser），
  用的是最贵的表面着色器（3D 光场 + 法线图集），且实例按格子遍历顺序提交、没有深度排序，
  远处卡片先画、近处再整片盖掉，等于白算。
- **已落地的优化**：`drawRackInstances` 按到相机距离**从近到远排序**后提交，利用 early-z。
  rack 段 GPU 47.5 → 31.6 ms（−33%），整帧 78 → 61 ms，滚动帧率 15 → 16 FPS。
- 排序后 rack 仍占 GPU 的 63%，**下一笔大优化是给背景架做降级着色**（见 4.3）。

### 4.2 Vulkan 后端（尚未开始 · 有架构前提待决策）

⚠️ **关键前提：Kotlin 无法直接调用 Vulkan**——它是 `libvulkan.so` 的 C API，JVM 侧必须经 JNI。
可选路线：

| 路线 | 说明 | 代价 |
|---|---|---|
| A. JNI + C++/NDK | 常规做法；工程需新增 CMake + NDK 构建链 | **打破本工程「纯 Kotlin 架构重写」的定位**；工作量最大（管线/描述符/SPIR-V/纹理上传/实例化绘制/深度/混合全量移植） |
| B. JNA 映射 `libvulkan.so` | 不写 C++ | 需手工映射上百个 Vulkan 结构体，Android 上有兼容与性能风险 |
| C. 不上 Vulkan，改为优化 GLES | 剖析后针对热点优化 | 可能追不平 Vulkan 的 40% 差距，但不破坏架构 |

**建议先做完 4.1 的剖析再定**：如果瓶颈在着色器/填充率，GLES 侧优化可能就能追回大部分差距；
如果瓶颈在每帧 CPU 提交或驱动路径，Vulkan 的收益才确定。

### 4.3 其它可选优化（按剖析结论排序）

1. **背景架降级着色**（最大剩余项，rack 仍占 GPU 63%）：背景实例当前与精模共用最贵的表面着色器，
   可为背景架出一个精简变体（省掉 3D 光场采样 / 法线图集 / 透射分支），预计再砍 10~20 ms；
   需保证观感与桌面版一致。
2. **post 段精简**（8.5 ms）：`FINAL_FRAG` 的 soften 是 4~8 次采样，底部亚克力 frosted 是 5 次采样。
3. ~~**空闲按需渲染**~~（**V1.1.3 已落地**：闲置 0 FPS、后台停渲染，见 2.0）。
4. **削减每帧实例数**（背景 Rack 约 238~244 个）。

### 4.4 正式包状态



**V3.0（versionCode 142）**：

- Release：`output/RMDKOTLIN.V3.0-android-arm64-v8a-signed.apk`（66,305,782 字节，release 签名

  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；

  包 SHA-256 `3A52C80306EBCEB034A174FE64B44032BFD4FFAD54FDAD30AA264A23A23549EC`）。

- 全量单测 154 项 0 失败；D2 / D3 / D4 / D8 已在模拟器验收（波点未登录，其服务端读回未验证）。

- **本版对外发布**：tag `V3.0` + GitHub Release `RMDKOTLIN V3.0`，最后一次发布的版本是 V2.3。
  Release 页：https://github.com/fsxhtvgsdjh-maker/RhineMusicDatabase-for-android/releases/tag/V3.0 （2026-12-13T12:16:35Z 发布，`draft=false`，资产 1 个 66,305,782 字节）。


**V2.11（versionCode 141）**：

- Release：`output/RMDKOTLIN.V2.11-android-arm64-v8a-signed.apk`（66,289,398 字节，release 签名

  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；

  包 SHA-256 `86303E2F5EB7F2B64810BE564760389160C06669C7902C352342AA7EB696039A`）。

- 全量单测 150 项 0 失败；D5 已在模拟器验收，证据见 `Kotlin/test-e2e/evidence/shots/v211_*.png`。

- **尚未上传 GitHub Release**（V2.4 ~ V2.11 均只在本地提交）。


**V2.10（versionCode 140）**：

- Release：`output/RMDKOTLIN.V2.10-android-arm64-v8a-signed.apk`（66,289,398 字节，release 签名

  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；

  包 SHA-256 `6E01DF59BCBCABE0AE0587C7948BFD08851875F352709005DCAC46F935937417`）。

- 全量单测 146 项 0 失败；D6 / D7 已在模拟器验收，证据见 `Kotlin/test-e2e/evidence/shots/v210_*.png`。

- **尚未上传 GitHub Release**（V2.4 ~ V2.10 均只在本地提交）。


**V2.9（versionCode 139）**：

- Release：`output/RMDKOTLIN.V2.9-android-arm64-v8a-signed.apk`（66,289,394 字节，release 签名

  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；

  包 SHA-256 `7509F1709F820C2FE367715F667C9208D3E03E500DAAB2E42D6DDDD14D546479`）。

- 全量单测 142 项 0 失败；详情页曲目错位与提示条位置已在模拟器验收，证据见 `Kotlin/test-e2e/evidence/shots/v29_*.png`。

- **尚未上传 GitHub Release**（V2.4 ~ V2.9 均只在本地提交）。


**V2.8（versionCode 138）**：

- Release：`output/RMDKOTLIN.V2.8-android-arm64-v8a-signed.apk`（66,289,394 字节，release 签名

  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；

  包 SHA-256 `1EA7D8B541B12A89648F17CDBD678046D138EEEBA0786C7259EB09F9CA1E6A6F`）。

- 全量单测 142 项 0 失败；酷狗红心写入 / 取消已在真实账号完成可逆验证（`addSongs` / `deleteSongs` 均 `status=1 code=0`，验证后账号已复原），

  证据见 `Kotlin/test-e2e/evidence/shots/kugou_liked_*.png`（含检索曲目复测图）与 `TEST-REPORT-V2.8.md`。

- **尚未上传 GitHub Release**（V2.4 ~ V2.8 均只在本地提交，不推送 / 不打标签）。


**V2.7（versionCode 137）**：

- Release：`output/RMDKOTLIN.V2.7-android-arm64-v8a-signed.apk`（66,289,394 字节，release 签名

  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；

  包 SHA-256 `189AAD7B1B75022C8E1F5F387AFB0CC1227CD64D26C83A0E47E683D8B6E1E697`）。

- 全量单测 137 项 0 失败；272 条端到端用例全量重跑，结果与证据归档在 `Kotlin/test-e2e/evidence/`。

- **尚未上传 GitHub Release**（按用户拍板，V2.4 ~ V2.7 均只在本地提交，不推送 / 不打标签）。



**V2.5 / V2.6（versionCode 135 / 136）**：

- Release：`output/RMDKOTLIN.V2.5-android-arm64-v8a-signed.apk`、`output/RMDKOTLIN.V2.6-android-arm64-v8a-signed.apk`

  （均 66,289,394 字节；V2.6 包 SHA-256 `09C8018BA254C09E6EC7F4535EFE5E4600F95451D21E6A86F87B385AAE30A33B`）。

- **同样尚未上传 GitHub Release**。

**V2.4（versionCode 134）**：
- Release：`output/RMDKOTLIN.V2.4-android-arm64-v8a-signed.apk`（66,289,394 字节，release 签名
  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；
  包 SHA-256 `e571af3939003d350a48873470bf43955beaeb71c232652b01ab9dc05ddd4802`）。
- 全量单测 137 项 0 失败；已在 MuMu 模拟器逐平台验证（酷狗 / 网易云 / QQ / 波点）。
- **尚未上传 GitHub Release**（等用户确认后打标签发布）。

**V2.3（versionCode 133）**：
- Release：`output/RMDKOTLIN.V2.3-android-arm64-v8a-signed.apk`（66,273,010 字节，已上传 GitHub Release `V2.3`，
  资产名 `RMDKOTLIN.V2.3-android-arm64-v8a-signed.apk`）。

**V2.2（versionCode 132）**:
- Debug：`output/RMDKOTLIN.V2.2-debug.apk`（96,418,557 字节，
  包 SHA-256 `a5cd9df4fec7c83e8b224d4374e5df43f634f42b75b7be9b225da7b843e0f31f`）。
- Release：`output/RMDKOTLIN.V2.2-android-arm64-v8a-signed.apk`（66,256,626 字节，release 签名
  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；
  包 SHA-256 `28ba4edbf84dc4d87d63af56e63138d3b7c598ee79b901e32fdf9e195baebef7`）。
- 全量单测通过。

**V2.1（versionCode 131）**：
- Debug：`output/RMDKOTLIN.V2.1-debug.apk`（96,402,173 字节，
  包 SHA-256 `28f12feb4eac9a867255caf4f2bb77cd73d0734a19cb8a11ec0c8a706723c017`）。
- Release：`output/RMDKOTLIN.V2.1-android-arm64-v8a-signed.apk`（66,256,626 字节，release 签名
  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；
  包 SHA-256 `8c33a6e7e23761bee599a2ff31854062348cf8df6ffaefff147aae205ae58b9e`），已上传到 GitHub Release `V2.1`，资产摘要与本地包一致。
- 全量单测通过（含新增 9 条 NCBL 加密校验）。

**V2.0（versionCode 130）**：
- Debug：`output/RMDKOTLIN.V2.0-debug.apk`（73,770,260 字节，debug 签名，
  包 SHA-256 `05d75d7071cebe319f998b30053618193c0bd3de0dafef4a3b8a976a3d9a5347`）。
- Release：`output/RMDKOTLIN.V2.0-android-arm64-v8a-signed.apk`（43,739,401 字节，release 签名
  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；
  包 SHA-256 `2956dffc02aee56849df5e32db9d9642fe304785cdcff31dcfd1d8d9a197e600`）。
  正式版已上传到 GitHub Release `V2.0`，资产摘要与本地包 SHA-256 一致；Debug 包只在本机 `output/`。
- 全量单测通过。

**V1.9（versionCode 129）**：
- Debug：`output/RMDKOTLIN.V1.9-debug.apk`（74,797,714 字节，debug 签名，
  包 SHA-256 `685d561fca302c6c8e5dc22e8aed3f6e42d8afd7b3d66fb94a696d316c4bb445`）。
- Release：`output/RMDKOTLIN.V1.9-android-arm64-v8a-signed.apk`（43,723,017 字节，release 签名
  `CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，证书 SHA-256 `2936b1d9…e3d70a`，可直接覆盖升级；
  包 SHA-256 `9f4fe59dd5899f9694bff8179ac6a29c61417b029fd91d253bc0d76fbb3ce8c6`），已推送 GitHub。
- 全量单测 125 项 0 失败。

**V1.8（versionCode 128）**：

- 在 V1.7 基础上加入：波点歌单曲目接口（`service/playlist/{id}/musicList`）、酷狗云歌单整套链路（设备注册 / 用户歌单 / 曲目 / 新建 / 删除）
- 签名校验通过：`CN=RMDKOTLIN, OU=Rhine Lab, O=Rhine Lab, C=CN`，
  证书 SHA-256 `2936b1d9…e3d70a`（与 2.2 的发布密钥一致，可直接覆盖升级）
- 包 SHA-256：`118618313138ea91ba7235244b9600aba809f5fe8dabed8eced8e02c46816897`
- 全量单测 125 项 0 失败

上一版：`output/RMDKOTLIN.V1.7-android-arm64-v8a-signed.apk`（43,673,865 字节，versionCode 127 / V1.7，
包 SHA-256 `8b21d549…90386a`）

### 4.5 酷狗云歌单接口未闭环（V1.8 未决，**V2.0 已闭环**）

- 现象：登录酷狗后「我的歌单 / 收藏歌单」仍为空，新建歌单失败，服务端 `error_code=30227`。
- **V2.0 结论**：30227 不是主因——请求一直是成功的（`status=1 code=0`），真正的缺陷是响应解析读错了 JSON 键
  （`data.list` vs `data.info`、`data.files` vs `data.songs/songlist/info`）。修正解析并补上分页后，
  我的歌单 / 收藏歌单 / 取轨 / 新建 / 收藏全部在 MuMu 模拟器验证通过。
- 已完成：设备注册（成功拿到 dfid）、请求形态与 Qt 插件逐项对齐、设备指纹与登录 Cookie 持久化、退出后重新登录复测。
- 仍可继续核对的点（不影响当前功能）：`mid` 的真实算法（插件用 `KUGOU_API_MID` + WebGL 指纹，不是 md5(guid)）、
  登录响应带回来的完整 Cookie 集合。
---

### 4.6 已知问题（V2.4 实测发现，未修）

- **酷狗「搜索结果 → 歌单」里的公开歌单取不到曲目**：点歌单行会弹「歌单『xxx』暂无可播曲目」，
  停在搜索页不跳转。同一平台在发现页的榜单（TOP500 / 飙升榜）取轨正常，网易云同一路径也正常，
  所以问题在酷狗**搜索结果返回的歌单 id 与取轨接口不匹配**（榜单走 listid，搜索结果可能是 specialid / 另一套 id）。
  待查：`KugouApiClient` 里搜索歌单与 `fetchPlaylistTracks` 的入参约定。
- 载入歌单的落点修复只在该栏**确实可见**时生效：资料库第 2 栏若不是「我的歌单」，
  载入歌单后仍留在原栏（见 `archiveSlotAfterPlaylistLoad` 的单测）。

## 5. 关键坑（踩过的，别再踩）

1. **GLSL ES 3.00 不做 int→float 隐式转换**。从桌面 GLSL 440 直接搬过来的 `(1 - pp.x)`、
   `float len = 0;` 在设备上**编译失败**。必须写 `1.0` / `0.0`。
2. **可选渲染路径不要在启动路径上硬失败**。后处理着色器曾被写成启动时无条件创建，
   `createProgram` 失败直接抛异常 → 应用启动即崩（与当前选的抗锯齿模式无关）。
   现已改为按需创建 + `runCatching` 降级。
3. **新增着色器先离线校验再装机**。用 NDK 自带
   `ndk/27.2.12479018/shader-tools/windows-x86_64/glslc.exe`；
   它固定输出 SPIR-V，所以 `#version 310`、`location`、`binding` 这几类报错是**噪声**
   （原有的 SURFACE / QUAD 着色器同样会报），要过滤后只看真实语法错误。
4. **`adb root` 会让这台手机从 USB 设备列表彻底掉线**，需要重插数据线并重新授权。
   改设置项一律用 `adb shell input tap / swipe`。
5. **Qt 版列表滑动带惯性**，一次快速 swipe 会甩到页面底部；定位要用慢速 swipe（duration ≥ 500 ms）。
6. **Git Bash 路径转换**：`/sdcard/x.png` 会被当本地路径改写，必须 `export MSYS_NO_PATHCONV=1`；
   `adb pull` 的本地路径要用 Windows 绝对路径（`E:/...`），不要用 `/tmp`。
7. **共享资源依赖**：`app/build.gradle.kts` 的 `syncRhineAssets` 要求
   `repoRoot/output/android-resources` 存在，否则构建失败。
8. **Compose `Canvas` 的 `DrawScope` 内部是像素坐标**。设计稿换算出来的 `unit` 是 dp，
   直接乘进 `drawCircle` / `drawRect` 会让图形缩成 1/密度（密度越高越小）。
   要么 `dp.toPx()`（或 `unit * density.density`），要么用 `size.width / 设计宽` 的比例；
   `Modifier.size(x.dp)` 只决定画布大小，**不会**把内部坐标变成 dp。
9. **Android 15 起后台应用拿不到音频焦点**。targetSdk ≥ 35 的应用必须是「顶层应用」或「正在运行前台服务」
   才能 `requestAudioFocus()`，否则**不抛异常、直接返回 `AUDIOFOCUS_REQUEST_FAILED`**，logcat 里没有任何线索，
   只能看返回值。media3 的 `MediaSessionService` 在播放暂停后会自动 `stopForeground`，
   于是「被打断后在后台自动续播」必然失败；需要自己重写 `onUpdateNotification` 保持前台服务。
   排查：`adb shell dumpsys activity services <包名>` 看 `isForeground`，配合 `dumpsys audio` 的焦点栈。

---

## 6. 环境与常用命令

```bash
# 环境
SDK="C:/Users/92990/Documents/kimi/tasks/2026-10-28/14-45-10-fd450ae6/tools/android-sdk"
ADB="$SDK/platform-tools/adb.exe"
export MSYS_NO_PATHCONV=1

# 构建正式版并出包
cd E:/antigravity/upstream-v1.3.25
./gradlew :app:assembleRelease
cp app/build/outputs/apk/release/app-release.apk \
   "E:/antigravity/upstream-v1.3.25/output/RMDKOTLIN.V1.1.8-android-arm64-v8a-signed.apk"

# 安装 / 启动
"$ADB" install -r "E:/antigravity/upstream-v1.3.25/output/RMDKOTLIN.V1.1.8-android-arm64-v8a-signed.apk"
"$ADB" shell am start -W -n com.rmdkotlin.app/rhine.music.database.kotlin.MainActivity

# 截图
"$ADB" shell screencap -p /sdcard/x.png
"$ADB" pull /sdcard/x.png "E:/antigravity/upstream-v1.3.25/output/aa-test/x.png"

# 抓崩溃 / 着色器报错
"$ADB" logcat -d -t 400 | grep -i -E "FATAL|AndroidRuntime|Shader compile|Program link|RhineOptical"

# 着色器离线校验：从 OpticalShaders.kt 提取 const val 原始字符串（替换 $COMMON_BLOCK）后
#   glslc -fshader-stage=fragment --target-env=opengl X.frag -o /dev/null
```

**JDK**：`C:/Program Files/Java/jdk-21.0.11`（keytool / javap 在此，`javapath` 里没有 keytool）。

---

## 7. 历史批次改动文件清单（TAA / FSR / 开屏批次）

| 文件 | 改动 |
|---|---|
| `app/src/main/kotlin/.../ui/BootOverlay.kt` | 5 处 `scale` 传 `pivot = Offset.Zero` |
| `app/build.gradle.kts` | applicationId / versionCode / versionName / signingConfig（`rmdKotlinRelease`） |
| `app/src/main/AndroidManifest.xml` | `android:label="RMDKOTLIN"` |
| `.../MainActivity.kt` | 版本号兜底、FSR 锐化下发与回调 |
| `.../protocol/MusicModels.kt` | `AaMode` 增加 TAA / FSR |
| `.../data/RhineSettingsStore.kt` | `fsrSharpnessPercent` 读写；新增 `renderProfiling` |
| `.../scene3d/OpticalShaders.kt` | `FINAL_FRAG` 三 uniform；新增 `TAA_FRAG` / `EASU_FRAG` / `RCAS_FRAG` |
| `.../scene3d/OpticalArchiveRenderer.kt` | 深度拷贝、抖动、LDR / TAA 历史 / FSR 目标与各 pass、按需创建着色器；**渲染剖析埋点**；**背景实例前向排序** |
| `.../ui/TabScreens.kt` | 抗锯齿说明文案、FSR 锐化步进器、`onStepFsrSharpness`；新增「渲染剖析」行与 `onSelectRenderProfiling` |
### 7.1 V1.1.3 改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 113 / versionName `V1.1.3` |
| `.../MainActivity.kt` | 分栏固定列模型；启动暂停 effect（`uiLiveInstances` 等）；封面代数 `coverGeneration`；版本兜底 `V1.1.3` |
| `.../scene3d/OpticalArchiveView.kt` | 整文件重写：失效回调实例字段、按身份解绑、`setPreserveEGLContextOnPause(true)` |
| `.../scene3d/OpticalSceneController.kt` | `wallDt` / `bootDt` 开屏墙钟；`needsFrame()` 等按需渲染 |
| `.../scene3d/OpticalArchiveRenderer.kt` | 上下文重建后全部 GL 句柄作废；`resetCoverTexturesForNewContext()` / `consumeCoverTexturesLost()` |
| `.../audio/RhineMediaService.kt` | `lastPlayReadyAtMs` + `pauseLegacyPlayback(uiDestroyedAtMs)` |
| `.../ui/RhineTheme.kt` | `ArchiveSlotKey.archiveLane` |
| `app/src/test/.../OpticalSceneControllerTest.kt` | 按需渲染 / 开屏时钟相关用例 |
### 7.2 本轮（V1.1.4）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 114 / versionName `V1.1.4` |
| `.../MainActivity.kt` | 拖动停手后加载（`scheduleScrollSettleLoad`）、选中音效节流、封面预取防抖、版本兜底 `V1.1.4` |
| `.../scene3d/OpticalArchiveRenderer.kt` | 封面位图弱引用去重、每帧上传限额（封面 / 标签各 2）、队列未清空要下一帧 |
### 7.3 本轮（V1.1.5）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 115 / versionName `V1.1.5` |
| `.../MainActivity.kt` | 手动缓存状态与动作（`cacheOne` / `cacheTracks` / `cancelCacheTask` / `removeCached` / `clearAllCached`）、离线播放命中、整单批次令牌、已缓存页宿主、版本兜底 `V1.1.5` |
| `.../protocol/NeteaseApiClient.kt` | 喜欢接口改走 `/api/song/like`（`trackId`），`runMutation` 识别 301 / 302 |
| `.../audio/SongCacheKeys.kt`（新） | 稳定缓存键与曲目身份键 |
| `.../audio/SongCacheEngine.kt`（新） | 独立配额的手动缓存实例、下载 / 取消 / 删除 / 清空、上限持久化 |
| `.../audio/SongCacheRouting.kt`（新） | 播放侧按缓存键分流 |
| `.../audio/RhineMediaService.kt` | 数据源工厂改走分流工厂；`isCached(url, key)` 支持稳定键；`isPlayerBusy()` |
| `.../audio/RhineAudioPlayer.kt` | `playTrack(..., cacheKey)`、`currentCacheKey`、`isCurrentCached()` |
| `.../data/CachedSongsStore.kt`（新） | 已缓存清单 JSON 与 `CachedSong.toTrack()` |
| `.../data/RhineSettingsStore.kt` | `songCacheLimitMb` 读写 |
| `.../ui/CachedSongsPage.kt`（新） | 「已缓存」列表页 |
| `.../ui/DetailSheet.kt` | 操作面板新增「⬇ 缓存到本地 / ✕ 删除缓存」 |
| `.../ui/TabScreens.kt` | 设置「手动缓存上限 / 已缓存歌曲 / 清除手动缓存」；搜索行「缓存 / 已缓存」 |
| `.../ui/ArchiveScreen.kt` | 「⬇ 缓存本单」 |
| `.../ui/DirectoryOverlay.kt` | 歌手 / 专辑浮层「⬇ 缓存全部」 |
| `app/src/test/.../LikeProbeTest.kt`（新） | 喜欢接口端点与请求体回归（3 项） |
| `app/src/test/.../SongCacheStoreTest.kt`（新） | 缓存键与清单读写回归（8 项） |
### 7.4 本轮（V1.1.6）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 116 / versionName `V1.1.6` |
| `.../MainActivity.kt` | 版本兜底 `V1.1.6` |
| `.../protocol/QqMusicApiClient.kt` | ptlogin 地址改用 `/ptqrshow`、`/ptqrlogin`（抽出 `ptqrShowUrl` / `ptqrLoginUrl`）；未取到二维码时报错 |
| `.../protocol/BodianApiClient.kt` | 扫码载荷改用 `bodian-oia.kuwo.cn`（`qrScanUrl`）；`request` 拆出 `requestEnvelope`；11027 视为已扫码待确认 |
| `app/src/test/.../QrEndpointTest.kt`（新） | 扫码端点与载荷回归（4 项） |



### 7.5 本轮（V1.1.7）红心跨平台修复改动文件清单

| 文件 | 改动 |
|---|---|
| `.../protocol/LikeCapable.kt`（新） | 跨平台红心接口 `setSongLiked(track, liked)`，失败 message 直接展示 |
| `.../data/LikedSongsStore.kt`（新） | `平台id:歌曲id` 本地红心清单（SharedPreferences） |
| `.../protocol/NeteaseApiClient.kt` | 实现 `LikeCapable`（委托原 `setSongLiked`，行为不变） |
| `.../protocol/QqMusicApiClient.kt` | 实现 `LikeCapable`：`PlaylistDetailWrite` + `dirId 201`、`IsSongFanByMid` 读回、Android 身份 comm、`resolveNumericSongId()`、`callMusicuRaw()` |
| `.../protocol/BodianApiClient.kt` | 实现 `LikeCapable`：`playlist/fond` + `playlist/music`（加）/ `music/delete`（删） |
| `.../protocol/MusicModels.kt` | `MusicTrack.platformSongId`（QQ 写接口要的数字 songId） |
| `.../ui/DetailSheet.kt` | 新增 `canLikeTrack` 专用于红心门控；`canLike` 只门控「＋ 加入歌单」 |
| `.../MainActivity.kt` | `likedKeys` 统一红心状态（取代 `neteaseLikedIds` 驱动红心）；`toggleLike` 按音源分派；网易云登录/回调时合并服务端红心 |

### 7.6 本轮（V1.1.8）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 118 / versionName `V1.1.8` |
| `.../MainActivity.kt` | 播放器回调改读最新组合闭包（4 个 `rememberUpdatedState`）；`likeFailFlow` 失败事件流、`toggleLike` 失败不再设横幅；版本兜底 `V1.1.8` |
| `.../audio/RhineMediaService.kt` | Qt 版打断恢复状态机；`onUpdateNotification` 被打断期间保持前台服务；焦点重试与诊断日志 |
| `.../ui/RhineTheme.kt` | 新增共用 `RhineRepeatIcon` / `RhineShuffleIcon`；`RhineLikeFailRed` |
| `.../ui/DetailSheet.kt` | 模式图标改用共用图标、「1」角标居中；喜欢失败闪红震动 |
| `.../ui/LyricsPage.kt` | 模式图标改用共用图标；喜欢失败闪红震动 |

### 7.7 本轮（V1.1.9）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 119 / versionName `V1.1.9`；`syncRhineAssets` 增加 `glass/*` 四个资产 |
| `.../protocol/MusicModels.kt` | 新增 `ArchiveTheme`（莱茵 / 透明），独立于「界面配色」 |
| `.../data/RhineSettingsStore.kt` | 新增 `archiveTheme`（键 `archive_scene_theme`）与 `glassBoxTransparencyPercent`（默认 60，键 `glass_box_transparency_percent`） |
| `.../scene3d/BakedAssets.kt` | 新增 `GlassAssets`（透明 CD 架模型 / 索引 / 元数据 / 表面贴图） |
| `.../scene3d/OpticalShaders.kt` | 新增 `GLASS_VERT` / `GLASS_FRAG`（type 13 / 14 / 15 / 16 / 17）；type 17 为光盘纯色分支 |
| `.../scene3d/OpticalArchiveRenderer.kt` | `glassTheme` / `glassBoxOpacity` 属性；`drawGlassScene` / `createGlassResources` / `uploadGlassSurface(boxOpacity)` / `sealColorFor`；封面 8×8 平均色缓存 `sealColorBySong` |
| `.../ui/ArchiveScreen.kt` | 歌曲目录手势改 `Modifier.scrollable` + 46dp 步长 + `animateScrollToItem`；方向取反 |
| `.../ui/TabScreens.kt` | `SettingsCallbacks` 新增 `onSelectArchiveTheme` / `onStepGlassBoxTransparency`；主题下拉与「CD 盒透明度」步进行 |
| `.../MainActivity.kt` | 透明主题固定暗色画面；下发 `glassTheme` / `glassBoxOpacity`；两个新回调与横幅文案 |

### 7.8 本轮（V1.1.10）发现页 Qt 窄屏改版改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 120 / versionName `V1.1.10` |
| `.../ui/DiscoverScreen.kt`（新） | Qt 窄屏发现页全套组件（标签 / 分类 / 工具 chip、精选卡、小节头、网格、列表行、按钮、封面） |
| `.../MainActivity.kt` | 重写 `DiscoverTabHost` + 新增 `discoverTabsFor(platform)`；顶层 `downloadCoverBitmap`；版本兜底 `V1.1.10` |
| `.../ui/TabScreens.kt` | 删除旧 `DiscoverScreen` |
| `.../protocol/NeteaseApiClient.kt` | 新增 `fetchPlaylistCategories()`（`/api/playlist/catalogue`） |

### 7.9 本轮（V1.2.0）发现页布局优化 + 雷达歌单改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 121 / versionName `V1.2.0` |
| `.../ui/DiscoverScreen.kt` | 页眉并入 `LazyColumn`、标签改 `stickyHeader` 吸顶；封面占满卡宽（169pt）；新增 `DiscoverIndexBadge` / `DiscoverPlayBadge` 角标；精选卡标题区放宽到 236pt；页眉留白收紧 |
| `.../MainActivity.kt` | `discoverTabsFor` 增加 `radar` 标签（网易云七标签）；`DiscoverTabHost` 新增雷达歌单状态与按需拉取、条目派生、标题 / 工具 / 状态；版本兜底 `V1.2.0` |

### 7.10 本轮（V1.3.0）登录方式改版改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 122 / versionName `V1.3.0` |
| `.../protocol/MusicModels.kt` | 新增 `PlatformLoginResult` |
| `.../protocol/NeteaseApiClient.kt` | 密码 / 验证码登录与发码；失败文案映射（验证码与密码分开） |
| `.../protocol/KugouApiClient.kt` | AES / RSA 登录加密与三个登录接口；错误码文案 |
| `.../ui/TabScreens.kt` | 登录浮层方式切换、输入框、按钮、结果反馈 |
| `.../MainActivity.kt` | `LoginOverlayHost` 接入三种登录动作、成功落库与自动关闭、验证码倒计时 |
| `app/src/test/.../PlatformLoginTest.kt`（新） | 登录纯函数与文案回归 |

### 7.11 本轮（未发布）QQ 歌单 / 蓝牙 / 加载失败重试改动文件清单

| 文件 | 改动 |
|---|---|
| `app/src/main/AndroidManifest.xml` | 新增 `androidx.media3.session.MediaButtonReceiver` |
| `.../protocol/QqMusicApiClient.kt` | 新增 `fetchMyPlaylists()`（自建 + 收藏）、`callMusicuWeb()`；`fetchPlaylistTracks` 改走 `uniform_get_Dissinfo`；凭据保存 `euin` |
| `.../audio/PlaybackRetry.kt`（新） | `PlaybackFailurePolicy` 设置枚举 + 失败重试控制器 |
| `.../data/RhineSettingsStore.kt` | 新增 `playbackFailurePolicy` 读写 |
| `.../ui/TabScreens.kt` | 「我的歌单」对所有可登录平台显示（QQ 只读）；新增「加载失败处理」下拉 |
| `.../MainActivity.kt` | `myPlaylists` 按平台取数；歌单写操作门控；失败回调改走 `PlaybackRetry`；成功 / 主动换歌取消重试 |

### 7.12 本轮（V1.4）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 123 / versionName `V1.4` |
| `app/src/main/AndroidManifest.xml` | 新增 `MediaButtonReceiver` |
| `.../protocol/QqMusicApiClient.kt` | 自建 / 收藏 / 曲目接口、搜索歌单字段、收藏写接口、删除歌单 |
| `.../protocol/NeteaseApiClient.kt` | 删除歌单 `id` 传数字 |
| `.../protocol/BodianApiClient.kt` | 自建 / 收藏歌单读取 |
| `.../audio/PlaybackRetry.kt`（新） | 失败重试与策略 |
| `.../data/PlaylistFavorite.kt`（新） | 跨页面共享的收藏状态与写操作 |
| `.../data/RhineSettingsStore.kt` | `playbackFailurePolicy` |
| `.../ui/DiscoverScreen.kt` | 我的 / 收藏 / 雷达标签数据、收藏按钮、心形图标 |
| `.../ui/TabScreens.kt` | 「我的歌单」入口、加载失败处理、搜索结果与队列的收藏按钮 |
| `.../ui/DetailSheet.kt` | 心形改歌词页样式 |
| `.../MainActivity.kt` | 各平台歌单接线、门控、失败重试、版本兜底 |
| `app/src/test/.../PlatformLoginTest.kt`（新） | 登录纯函数回归 |

### 7.13 本轮（V1.5）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 124 / versionName `V1.5` |
| `.../protocol/NeteaseApiClient.kt` | 发码改用 `cellphone`；新增 `neteaseSmsSendPayload` / `neteaseServerMessage`；三处手机号入口加 `normalizePhone` |
| `.../protocol/KugouApiClient.kt` | 发码 / 验证码登录加 `normalizePhone`；20006 / 20010 文案改准 |
| `app/src/test/.../PlatformLoginTest.kt` | 新增参数名 / 服务端文案 / 号码规范化三组断言 |
### 7.14 本轮（V1.6）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 125 / versionName `V1.6` |
| `.../protocol/MusicModels.kt` | `MusicPlaylistSummary` 增加 `subscribed` / `special` 字段 |
| `.../protocol/NeteaseApiClient.kt` | 删除歌单补 `pid`；按 `subscribed` / `specialType` 分流；歌单列表填充新字段 |
| `.../ui/PlaylistOverlay.kt` | 管理浮层按类型显示「重命名 / 删除」「取消收藏」「系统歌单」 |
| `.../MainActivity.kt` | 删除入口改走新签名；提示文案区分删除 / 取消收藏 |
### 7.15 本轮（V1.7）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 126 / versionName `V1.7` |
| `.../protocol/MusicModels.kt` | `MusicPlaylistSummary` 增加 `isChart` 字段 |
| `.../protocol/NeteaseApiClient.kt` | 榜单置 `isChart` |
| `.../protocol/QqMusicApiClient.kt` | 榜单置 `isChart` |
| `.../protocol/KugouApiClient.kt` | 榜单置 `isChart` |
| `.../protocol/BodianApiClient.kt` | 榜单置 `isChart` |
| `.../MainActivity.kt` | `playlistTrackRoute` / `fetchPlaylistTracksOf` 分流；发现页空内容提示 |
| `.../ui/BootOverlay.kt` | 纸色扫描弧按安全半径淡出，不再横穿屏幕角落 |
| `app/src/test/.../PlaylistRoutingTest.kt`（新） | 取轨分流断言 |
### 7.16 本轮（V1.8）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 128 / versionName `V1.8` |
| `.../protocol/BodianApiClient.kt` | 补齐波点歌单曲目接口 `service/playlist/{id}/musicList` |
| `.../protocol/KugouApiClient.kt` | 云歌单链路：设备注册、用户歌单、歌单曲目、新建、删除；歌单 AES / RSA(PKCS1) / `key` 签名 |
| `.../protocol/MusicModels.kt` | `MusicPlaylistSummary` 增加 `accountPlaylist` 字段 |
| `.../MainActivity.kt` | 酷狗接进发现页 / 资料库 / 歌单管理；取轨分流新增账号歌单一路 |
| `.../ui/PlaylistOverlay.kt` | 歌单管理按类型显示动作（重命名 / 删除 / 取消收藏 / 系统歌单） |
### 7.17 本轮（V1.9）改动文件清单

| 文件 | 改动 |
|---|---|
| `app/build.gradle.kts` | versionCode 129 / versionName `V1.9` |
| `.../protocol/QqMusicApiClient.kt` | `isSongFav` 解析官方 `data.m_fan[mid]`；Cookie 头补 `qqmusic_uin`、`uin` 改数字（两条请求路径） |
| `.../protocol/NeteaseApiClient.kt` | 喜欢改 `/api/radio/like`；删除改 `/api/playlist/remove`；重命名 / 增删曲目改 eapi 新路径；登录改 `/api/w/login/cellphone`；发码补 `secrete`；专辑 / 歌手 / 歌单订阅端点修正；limit 2000、n=1e5、`type:"NORMAL"` |
| `.../protocol/BodianApiClient.kt` | `fetchPlaylistTracks` 支持 `pl-{source}-{raw}`、source 探测（5/4/13）、`rn=100` 分页至 1000 首 |
| `.../protocol/KugouApiClient.kt` | `deleteCloudPlaylist` 改插件同款 android 签名 + AES body 的 `/v2/delete_list`（新增 `deleteListRequest`） |
| `.../ui/DiscoverScreen.kt` | `DiscoverRow` 可播放行标题 / 副标题收窄到 198dp，修长歌单名压红心 |
| `.../scene3d/OpticalArchiveRenderer.kt` | 清屏色改 `snap.fogColor`（玻璃主题仍 `backgroundColor`）；删除 `setTopBandUniform()` / `TOP_BAND_RATIO` |
| `.../scene3d/OpticalShaders.kt` | 删除 `FINAL_FRAG` 的 `uBandTop` 顶部色带（uniform + 填充分支） |
| `.../audio/RhineAudioPlayer.kt` | 错误中断位置记录与续播：`errorResumeMs` / `resumePositionOnErrorMs`、`playTrack(resumeAtMs)`、`togglePlayPause` 错误后先 `prepare()`；`onPlayerError` 里丢弃坏掉的流式缓存 |
| `.../audio/RhineMediaService.kt` | 新增 `dropStreamCacheEntry(url)`，删除中断留下的半截 SimpleCache span |
| `.../protocol/MusicModels.kt` | 新增 `ArchiveSearchSlotMode`（搜索结果 / 当前歌单 / 隐藏） |
| `.../data/RhineSettingsStore.kt` | `showSearchTab: Boolean` → `searchSlotMode: ArchiveSearchSlotMode`（旧键迁移） |
| `.../ui/RhineTheme.kt` | `buildArchiveTabs` 按 `searchSlotMode` 决定第 5 个标签 |
| `.../ui/TabScreens.kt` | 设置行改成三档下拉 `onSelectSearchSlot` |
| `.../ui/ArchiveScreen.kt` | 当前歌单栏的空状态文案 |
| `.../data/PlaylistFavorite.kt` | 新增 `successEvents: SharedFlow<PlaylistFavoriteSuccess>`，`toggle` 带 `title` |
| `.../ui/LikeToast.kt` | **新文件**：喜欢 / 取消喜欢弹窗 + `LikeToastEvents` 事件总线 |
| `.../audio/CachedAudioExporter.kt` | **新文件**：导出已缓存音乐（MediaStore `Music/RMDKOTLIN` / Android 9 私有目录；CacheDataSource 读缓存；同名去重；格式猜测） |
| `.../audio/UiSoundFeedback.kt` | 界面音效改 `USAGE_MEDIA` 走媒体流（修系统流静音机型无声）；AFD 延迟到 onLoadComplete 关闭，失败可重试 |
| `.../ui/CachedSongsPage.kt` | 操作行改三按钮（播放全部 / 导出全部 / 清空）；新增导出状态行 `exportText` / `exporting` |
| `.../MainActivity.kt` | 续播传 `resumeAtMs`；`customColumnActive` / `parkCustomColumn()` / 当前歌单数据源；弹窗宿主与设置回调；`CachedSongsPageHost` 接导出（进程级 `CachedExportFeedback`，文案关闭页面后仍保留、导出不被页面关闭中断） |
| `app/src/test/.../LikeProbeTest.kt` | 端点断言更新为 `/api/radio/like`、`time:"3"` |
| `app/src/test/.../NeteaseProtocolParsingTest.kt` | `showSearchTab` → `searchSlotMode = ArchiveSearchSlotMode.SEARCH`，补导入 |
**产物与临时文件**
- `output/RMDKOTLIN.V1.9-android-arm64-v8a-signed.apk` — 本轮正式包（已推送 GitHub）
- `output/RMDKOTLIN.V1.9-debug.apk` — 本轮 Debug 包（安装验证用）
- `output/RMDKOTLIN.V1.8-android-arm64-v8a-signed.apk` — 上一版正式包
- `output/RMDKOTLIN.V1.7-android-arm64-v8a-signed.apk` — 上一版正式包
- `output/RMDKOTLIN.V1.6-android-arm64-v8a-signed.apk` — 上一版正式包
- `output/RMDKOTLIN.V1.5-android-arm64-v8a-signed.apk` — 上一版正式包
- `output/RMDKOTLIN.V1.4-android-arm64-v8a-signed.apk` — 上一版正式包
- `output/RMDKOTLIN.V1.3.0-android-arm64-v8a-signed.apk` — 上一版正式包
- `output/RMDKOTLIN.V1.2.0-android-arm64-v8a-signed.apk` — 上一版正式包
- `output/RMDKOTLIN.V1.1.10-android-arm64-v8a-signed.apk` — 更早一版正式包
- `output/RMDKOTLIN.V1.1.8-android-arm64-v8a-signed.apk` — 上一版正式包
- `output/RMDKOTLIN.V1.1.7-android-arm64-v8a-signed.apk` — 上一版正式包（红心跨平台修复）
- `output/RMDKOTLIN.V1.1.6-android-arm64-v8a-signed.apk` — 更早一版正式包
- `output/boot-test/` — 开屏验证截图
- `output/aa-test/` — TAA / FSR / 帧率对比截图
- `output/shader-check/` — 离线校验用的 GLSL 导出件（**可删**）

**会话记忆**：`.workbuddy/memory/2026-12-05.md`

---

### 7.18 本轮（V2.4）改动文件清单

| 文件 | 改动 |
| --- | --- |
| `app/build.gradle.kts` | versionCode 133 → 134，versionName `V2.3` → `V2.4` |
| `app/src/main/kotlin/rhine/music/database/kotlin/ui/ArchiveSlotRouting.kt` | **新增**：载入歌单后资料库的落点规则 |
| `app/src/main/kotlin/rhine/music/database/kotlin/MainActivity.kt` | `openPlaylist` 与发现页 `openInArchive` 改用落点规则；发现页分类 chip 常驻；根 composable 未加参数 |
| `app/src/main/kotlin/rhine/music/database/kotlin/ui/DiscoverScreen.kt` | 发现页版式对齐上游窄屏实现（终端页眉、精选卡、双列网格、chip 选中态、命中区） |
| `app/src/test/kotlin/rhine/music/database/kotlin/ArchiveSlotRoutingTest.kt` | **新增**：落点规则单测 3 项 |
| `HANDOVER.md` | 进度更新到 V2.4 |
| `../README.md` | 截图、已实现项目清单、版本说明、介绍视频入口 |
| `../Assets/previews/android_*.png` | V2.4 实机截图（资料库 / 发现 / 详情 / 歌词 / 设置） |
| `../Assets/previews/rmdkotlin-promo.mp4` | **新增**：V2.4 介绍视频 |

### 7.19 本轮（V2.5 / V2.6）改动文件清单

| 文件 | 改动 |
| --- | --- |
| `app/src/main/kotlin/rhine/music/database/kotlin/protocol/KugouApiClient.kt` | 酷狗公开歌单取轨：`specialid <= 0` 判为无效并回退 pubsongs 接口；收藏副本取轨改名 `fetchPubsongsTracks` 并补 `ensureDeviceId()` |
| `app/src/main/kotlin/rhine/music/database/kotlin/data/RhineSettingsStore.kt` | 新增 `playlistContext`（只在内存生效，不写回设置） |
| `app/src/main/kotlin/rhine/music/database/kotlin/ui/RhineTheme.kt` | 歌单语境下第 2 栏按「我的歌单」呈现 |
| `app/src/main/kotlin/rhine/music/database/kotlin/ui/ArchiveSlotRouting.kt` | **新增**：载入歌单后的落点规则（LANE2） |
| `app/src/main/kotlin/rhine/music/database/kotlin/MainActivity.kt` | 落点改用规则；`setPlaylistContext` / `selectArchiveTab` 局部函数；根 composable 零增长 |
| `app/src/main/kotlin/rhine/music/database/kotlin/ui/TabScreens.kt` | **V2.6 修复**：横幅块从「01 音乐平台」分支移到所有分区通用位置 |
| `app/src/test/kotlin/rhine/music/database/kotlin/ArchiveSlotRoutingTest.kt` | **新增**：落点规则单测 3 项 |
| `app/build.gradle.kts` | versionCode 135 → 136，versionName `V2.5` → `V2.6` |
| `HANDOVER.md` | 进度更新到 V2.6 |
| `TEST-REPORT-V2.6.md` | **新增**：全功能测试报告（158 条用例） |

### 7.20 V2.6 修复：设置二级页操作没有任何可见反馈

- **现象**：设置 → 08 存储与缓存 → 「清除音频缓存」等操作点击后画面完全不变，用户无法确认是否生效。
- **根因**：全局横幅在 `activeNavTab == SETTINGS` 时被显式置空（`MainActivity.kt:2724`），
  而 `SettingsScreen` 里的 `statusBanner` 横幅块只写在 `if (section == "access")` 分支内，
  其余分区（存储 / 播放 / 终端偏好 / 渲染设置…）没有横幅可渲染。
- **修复**：把横幅块移到所有分区通用的位置（设置页头部下方），其余逻辑不动。
- **验证**：V2.5 / V2.6 双版本 A/B 截图对照 —— V2.5 点击清除后无任何提示，V2.6 显示琥珀色「已清除音频缓存」。

## 8. 手机上的当前状态

- **模拟器（MuMu，`127.0.0.1:16384`，1216×2688）**：`com.rmdkotlin.app` = **V2.6（versionCode 136）**，
  平台 = 酷狗音乐（已登录 酷狗用户 2642578334，账号内 0 个歌单），音质 = 无损 SQ，输出格式 = 跟随系统（推荐），
  音频缓存上限 = 2048 MiB，手动缓存上限 = 1024 MiB，抗锯齿 = 关闭，渲染分辨率 = 85%。
  资料库第 3 栏 = 收藏歌单、搜索栏 = 当前歌单（用户既有偏好，本轮未改动）。
  本轮全功能测试期间清过音频缓存（现 0.0 MiB）与手动缓存，手动缓存现为 49 首 / 1000.2 MiB。
- **真机（MI 5s Plus，`ccb073de`）**：当前 **不在线**（adb 设备列表里没有）。最近一次记录是
  `com.rmdkotlin.app` = V1.1.8（versionCode 118）、平台 = QQ 音乐（已登录 929904317）、无损 SQ、
  抗锯齿关闭、渲染分辨率 85%、手动缓存上限 1024 MiB；V1.1.8 之后的版本都还没在真机上跑过。
- `rhine.music.database`（Qt 版 1.3.26）：它的性能面板已关闭。
