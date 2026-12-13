# V2.11 修复报告 · 发现页「雷达歌单」标签（D5）

> 修复日期：2026-12-13
> 被测包：com.rmdkotlin.app，versionCode 140(V2.10) → 141(V2.11)，arm64-v8a，已签名
> 测试设备：MuMu 模拟器 127.0.0.1:16384（Android 12 / API 32，1216×2688）；真机 ccb073de 离线，未参与
> 缺陷来源：`TEST-REPORT-V2.7.md` §7 的 **D5**；处置方式由用户 2026-12-13 拍板

## 1. 结论先行

发现页的「雷达歌单」标签**只对网易云保留**，QQ / 酷狗 / 波点删除这一栏。原因是这三家根本没有私人雷达 / 个性化推荐接口，
原实现用榜单顶替，导致「雷达歌单」与「排行榜」两张标签页内容完全一样。

版本 versionCode **141** / versionName **`V2.11`**；单测 **150 项 0 失败**；模拟器在酷狗与波点两条分支实测标签已消失，
「每日推荐」等真实标签未受影响。

## 2. 决策依据

**用户拍板（2026-12-13）**：「没有就把雷达歌单删掉吧」——即这三家若没有独立数据源就删掉该标签，不做同名空壳。

**接口实查（本轮，`app/src/main/kotlin/.../protocol/`）**：

| 平台 | 可用接口 | 能否当私人雷达 |
|---|---|---|
| 网易云 | `fetchPersonalizedPlaylists(limit)`（个性化推荐歌单）、`fetchPlaylistTracks` | 能，取第一张 + 它的曲目 |
| 酷狗 | `fetchRankCharts`（榜单）、`fetchDailyRecommend`（**已有独立「每日推荐」标签页**）、云歌单、分类、新专辑、搜索、歌词 | 不能 |
| QQ | `fetchToplists` / `fetchToplistTracks`、歌单、专辑、歌手、评论、歌词 | 不能 |
| 波点 | `fetchCharts` / `fetchChartTracks`、自建与收藏歌单、专辑、歌手、评论、歌词 | 不能 |

结论：三家都没有可替代的数据源，按拍板删除标签。

## 3. 根因

- `discoverTabsFor` 给酷狗和 QQ / 波点都列了 `DiscoverTab("radar", "雷达歌单")`；
- `fetchRadarEntries` 对这三家分别调 `qqClient.fetchToplists()` / `kugouClient.fetchRankCharts()` / `bodianClient.fetchCharts()`，
  与「排行榜」标签页（`fetchRemotePage("charts")`）取自同一批榜单数据；酷狗的首标签本身就叫「排行榜」，于是两张标签页一模一样。

## 4. 修复

| 文件 | 改动 |
|---|---|
| `MainActivity.kt` | `discoverTabsFor`：酷狗与 QQ / 波点的标签列表删掉 `DiscoverTab("radar", "雷达歌单")`；函数改 `internal` 供单测锁定 |
| `MainActivity.kt` | `fetchRadarEntries`：删掉 QQ / 酷狗 / 波点三个分支，只留网易云 + `else -> emptyList()`，不留永远走不到的死代码；KDoc 记录拍板结论与边界 |
| `app/build.gradle.kts` | versionCode 140 → 141，versionName V2.10 → V2.11（签名配置未动） |
| `app/src/test/kotlin/.../DiscoverTabsTest.kt` | 新增 4 条 |

**明确不动的边界**：

- 网易云「雷达歌单」保留（有真实数据源）。
- 酷狗「每日推荐」标签保留——它走的是自己的 `fetchDailyRecommend`，与雷达无关。
- **资料库第 3 栏 `ArchiveLane3Mode.RADAR`（界面上也叫「雷达歌单」）没动，也不需要动**：`tracksForTab` 的 `"radar"` 分支对这三家取
  `qqSurgeTracks` / `kugouSurgeTracks` / `bodianNewTracks`，而同一界面的第 2 栏是「每日推荐」（酷狗走 `fetchDailyRecommend`），
  两者内容不同——D5 的重复只发生在发现页的两张标签页之间，资料库内部没有同样的重复。

## 5. 验证

**5.1 单测**：21 个 XML、`tests=150 failures=0`（V2.10 的 146 项 + 本轮 4 项）。

**5.2 酷狗（登录态 2642578334）发现页**：标签为 排行榜 / 每日推荐 / 新专辑 / 分类歌单 / 我的歌单 / 收藏歌单 / 历史，共 7 个——
**「雷达歌单」已消失，「每日推荐」仍在**。截图 `v211_kugou_tabs.png`。

**5.3 波点（与 QQ 共用同一个标签列表字面量）发现页**：排行榜 / 我的歌单 / 收藏歌单 / 历史，共 4 个，无「雷达歌单」。
截图 `v211_bodian_tabs.png`。

**5.4 网易云分支**：由新增单测锁定——`radarTabOnlyExistsForNetease` 断言网易云仍有 `radar`、其余 5 个平台都没有；
`neteaseTabOrderIsUnchanged` 锁住网易云 9 个标签的 id 顺序没被本次改动打乱。

**5.5 状态复原**：平台已切回「酷狗音乐 · 已登录 2642578334」，资料库回到「每日推荐」栏；本轮无任何云端写操作。

## 6. 未验证 / 遗留

- **全量端到端用例未重跑**：276 条 `Kotlin/test-e2e/cases/corpus.txt` 本轮仍未执行，口径与 V2.8 ~ V2.10 相同，计划在 D2–D8 收尾、发版前统一重跑。
- **QQ 没有单独上台**：与波点共用同一个 `MusicPlatform.QQ, MusicPlatform.BODIAN ->` 列表字面量，波点实测即覆盖该分支，QQ 另有单测锁定。
- **资料库第 3 栏不需要跟改**：它在资料库内部与第 2 栏「每日推荐」内容不同，D5 的重复只存在于发现页两张标签页之间（见 §4）。
- **升级后不会落到不存在的标签**：`selectedTab` 不持久化（`remember(platform) { mutableStateOf(tabs.first().id) }`），每次进发现页都取当前平台的首标签。
- **仍开着的缺陷**：D2（其余 4 平台「喜欢的歌曲」栏热歌兜底）、D3（QQ / 波点红心入口门控错位）、D4（波点歌单收藏心形空壳）、
  D8（QQ 检索返回空，成因未定）。

## 7. 发布状态

- V2.11 **已出包，尚未发布**：V2.4 ~ V2.11 均只在本地提交，不推送、不打标签、不建 GitHub Release。
- Release：`output/RMDKOTLIN.V2.11-android-arm64-v8a-signed.apk`（66,289,398 字节，release 签名，可直接覆盖升级；
  包 SHA-256 `86303E2F5EB7F2B64810BE564760389160C06669C7902C352342AA7EB696039A`）。
- 证据：`Kotlin/test-e2e/evidence/shots/v211_kugou_tabs.png`、`v211_bodian_tabs.png`。
