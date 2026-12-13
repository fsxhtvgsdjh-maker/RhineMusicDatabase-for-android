# V2.10 修复报告 · 发现页首标签数据源 + 载入歌单横幅

> 修复日期：2026-12-13
> 被测包：com.rmdkotlin.app，versionCode 139(V2.9) → 140(V2.10)，arm64-v8a，已签名
> 测试设备：MuMu 模拟器 127.0.0.1:16384（Android 12 / API 32，1216×2688）；真机 ccb073de 离线，未参与
> 缺陷来源：`TEST-REPORT-V2.7.md` §7 的 **D6**、**D7**

## 1. 结论先行

本轮修掉 V2.7 报告 §7 里的两条发现页缺陷：**D6**（网易云发现页首标签名为「推荐歌单」、内容却是账号歌单）与
**D7**（发现页载入歌单没有「已载入歌单」横幅，只有搜索路径有）。两条都在发现页同一层代码，改动全部集中在 `MainActivity.kt`：

- `discoverPlaylists` 的取数 `when` 提成 `internal` 纯函数 `discoverPlaylistsFor()`，网易云首标签固定展示个性化推荐，
  推荐为空才回落账号歌单；
- 「已载入歌单」横幅搬进 `openCustomColumn()` 的 `fromPlaylist` 分支，搜索页 / 发现页 / 歌单管理页三条路径统一，
  拖动切换到既有歌单栏不播报。

版本 versionCode **140** / versionName **`V2.10`**；单测 **146 项 0 失败**；模拟器实测两条缺陷均已消失，账号与平台状态已复原。

## 2. 缺陷来源与原文更正

| 编号 | V2.7 §7 原文 | 本轮核对结果 |
|---|---|---|
| D6 | 网易云发现页首标签登录后由「推荐歌单」变「我的歌单」；证据写作「`discoverTabsFor` 固定返回「推荐歌单」，但 `fetchRemotePage("playlists")` 用的是 `myPlaylists`」 | 缺陷成立，**但证据路径记错了**：`fetchRemotePage` 里没有 `"playlists"` 分支（它只处理 charts / daily / albums / categories / my / fav / radar）。真实取数点是 `MainActivity.kt:3222` 的 `selectedTab == "playlists" -> discoverPlaylists.toDiscoverEntries()`。已在 V2.7 §7 就地更正 |
| D7 | 发现页载入歌单没有「已载入歌单」横幅（搜索路径有）；证据写作「`openPlaylist` 有横幅、`openCustomColumn` 没有」 | 缺陷成立，证据准确 |

## 3. 根因（源码位置）

**D6**

- `MainActivity.kt` 的 `discoverPlaylists`（根 composable 内 `remember` 块）对网易云写的是 `myPlaylists.ifEmpty { neteasePlaylists }`。
- `myPlaylists` 由 `NeteaseApiClient.fetchUserPlaylists(acc.uid)` 填充，该函数签名 `subscribed: Boolean? = null`，`null` 语义是**不过滤**，
  所以 `myPlaylists` 是「自建 ∪ 收藏」的并集。
- 于是登录后首标签「推荐歌单」里装的是账号歌单；真正的推荐歌单 `neteasePlaylists`（`fetchPersonalizedPlaylists(18)`，未登录也能取）被挤掉。
- 同时「我的歌单」标签页走 `fetchMyPlaylists()`（`subscribed = false`）、「收藏歌单」走 `fetchFavedPlaylists()`（`subscribed = true`），
  三者语义本就分工明确，首标签顶替账号歌单属于纯冗余。

**D7**

- 「已载入歌单「X」」原先只在 `openPlaylist()` 里赋值，而 `openPlaylist` 是搜索页 / 歌单管理页的入口。
- 发现页打开歌单走的是 `DiscoverTabHost.openInArchive() → onOpenCustomColumn → openCustomColumn()`，`openCustomColumn` 从不写 `settingsBanner`，
  所以发现页静默载入、无任何反馈。
- 反过来说，两条路径传给 `openCustomColumn` 的 key 都是 `custom:<平台>:pl:<歌单 id>`，判据（`parts[2] == "pl"`）本来就是现成的——
  横幅只是被放在了错误的层级。

## 4. 修复

| 文件 | 位置 | 改动 |
|---|---|---|
| `MainActivity.kt` | `discoverPlaylists` 调用点 | `when` 改为调用新函数 `discoverPlaylistsFor(...)` |
| `MainActivity.kt` | 新增 `internal fun discoverPlaylistsFor(platform, recommended, accountPlaylists, qqPlaylists, kugouPlaylists, bodianPlaylists)`（放在 `discoverTabsFor` 之前） | 网易云 `recommended.ifEmpty { accountPlaylists }`；QQ / 酷狗 / 波点仍是各自的榜单列表；其余平台空。顺带把这段逻辑挪出根 composable，根方法字节码不再增长 |
| `MainActivity.kt` | `openCustomColumn` 签名 | 新增 `announce: Boolean = true` |
| `MainActivity.kt` | `openCustomColumn` 的 `fromPlaylist` 分支 | `if (announce) settingsBanner = "已载入歌单「" + title + "」"` |
| `MainActivity.kt` | `switchToColumn` | 调 `openCustomColumn(..., announce = false)`；切到既有歌单栏属于浏览动作，不播报 |
| `MainActivity.kt` | `openPlaylist` | 删掉重复的横幅赋值（改由 `openCustomColumn` 统一负责）；失败分支「歌单「X」暂无可播曲目」保留 |
| `MainActivity.kt` | 状态声明 | `var settingsBanner` 从原状态块上移到 `setPlaylistContext` 之前——Kotlin 局部函数只能引用已声明的局部变量，`openCustomColumn` 要捕获它 |
| `app/build.gradle.kts` | `defaultConfig` | versionCode 139 → 140，versionName V2.9 → V2.10（签名配置未动） |
| `app/src/test/kotlin/.../DiscoverPlaylistsTest.kt` | 新增 | 4 条：登录态下首标签仍展示推荐、推荐为空时回落账号歌单、QQ / 酷狗 / 波点各取自己的榜单、塞壬 / 本地为空 |

`setAlbumSubscribed` / `setArtistSubscribed` 的空壳问题属于 D2，本轮未动。

## 5. 验证

**5.1 单测**：`:app:testDebugUnitTest` 共 20 个 XML、`tests=146 failures=0`（V2.9 的 142 项 + 本轮 4 项）。

**5.2 D7（酷狗登录态 2642578334）**

- 路径：底栏「发现」→ 首标签「排行榜」→ 点「内地榜」条目。
- 结果：跳回资料库、载入 30 首，资料库顶部出现横幅 **「已载入歌单「内地榜」」**（第 2 帧，点击后约 2.1s 截取）。
- 截图：`v210_loaded_banner.png`。旧版这条路径没有横幅，本轮为新增行为。
- 同一路径的自动播放（「爱很短暂 / 赖伟明」）与「我的歌单」栏高亮行为与 V2.9 一致，无回归。

**5.3 D6（网易云登录态「云村村民163870265428932」，5 个自建歌单）**

- 首标签「推荐歌单」：`SELECTED / 18`，条目 creator 全部为「精选推荐」，FEATURED 卡是「今天从《Shadow of the Sun》听起|私人雷达」
  → 内容是推荐，不再是账号歌单。截图 `v210_ne_recommend.png`。
- 「我的歌单」标签页：仍是那 5 个账号歌单（`云村村民…喜欢的音乐`、`Nicholas Britell`、十二周年精选集、2024 年度歌单、2022 年度歌单）
  → **没有歌单因本次改动而消失**。
- 这一正一反两条同时否掉了「换成推荐后会不会把账号歌单藏起来」的担心：首标签原来那批数据在「我的歌单」（`subscribed = false`）与
  「收藏歌单」（`subscribed = true`）两页都有自己的归属。

**5.4 状态复原**：平台已切回「酷狗音乐 · 已登录 2642578334」，与本轮开始时一致；本轮没有写任何云端数据（无红心 / 歌单写操作）。

## 6. 未验证 / 遗留

- **全量端到端用例未重跑**：276 条 `Kotlin/test-e2e/cases/corpus.txt` 本轮仍未执行，口径与 V2.8 / V2.9 相同，计划在 D2–D8 收尾、发版前统一重跑。
- **D6 只在网易云验证**：QQ / 酷狗 / 波点首标签本来就是榜单，未受 `discoverPlaylistsFor` 的网易云分支影响，未逐个复测。
- **V2.9 的挖孔提示位置仍需真机**：MuMu 无挖孔。本轮补了一条静态依据——`MainActivity.kt:207` 调用了 `enableEdgeToEdge()`，
  androidx.activity 在 API 28+ 会把 `layoutInDisplayCutoutMode` 设为 short-edges，因此隐藏系统栏时 `safeDrawing` 顶部仍会带 displayCutout 值，
  V2.9 那处改动不是空操作；但最终效果必须真机确认。
- **仍开着的缺陷**：D2（其余 4 平台「喜欢的歌曲」栏热歌兜底）、D3（QQ / 波点红心入口门控错位）、D4（波点歌单收藏心形空壳）、
  D5（雷达歌单与排行榜内容重复）、D8（QQ 检索返回空，成因未定）。
- **D5 需要产品决策**：QQ / 酷狗 / 波点没有私人雷达接口，`fetchRadarEntries` 直接复用榜单；可选的修法是「删掉这三个平台的雷达标签页」
  或「换一个不同的数据源」，两者对用户可见结果不同，未擅自决定。

## 7. 发布状态

- V2.10 **已出包，尚未发布**：V2.4 ~ V2.10 均只在本地提交，不推送、不打标签、不建 GitHub Release。
- Release：`output/RMDKOTLIN.V2.10-android-arm64-v8a-signed.apk`（66,289,398 字节，release 签名，可直接覆盖升级；
  包 SHA-256 `6E01DF59BCBCABE0AE0587C7948BFD08851875F352709005DCAC46F935937417`）。
- 证据：`Kotlin/test-e2e/evidence/shots/v210_loaded_banner.png`、`v210_ne_recommend.png`。
