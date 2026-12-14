# V3.0 修复报告 · D2 / D3 / D4 / D8（喜欢栏、红心门控、波点收藏、QQ 检索）

> 修复日期：2026-12-13
> 被测包：com.rmdkotlin.app，versionCode 141(V2.11) → 142(V3.0)，arm64-v8a，已签名
> 测试设备：MuMu 模拟器 127.0.0.1:16384（Android 12 / API 32，1216×2688）；真机 ccb073de 离线，未参与
> 缺陷来源：`TEST-REPORT-V2.7.md` §7 的 D2 / D3 / D4 / D8

## 1. 结论先行

V3.0 把 V2.7 报告遗留的四条缺陷一起收掉：

| 编号 | 缺陷 | 结果 |
|---|---|---|
| D2 | 其余 4 平台「喜欢的歌曲」栏显示热歌兜底 | QQ / 波点改为读服务端「我喜欢」歌单；塞壬 / 本地按本地红心过滤；网易云去掉热歌兜底。**QQ 实测 85 首真实红心** |
| D3 | QQ / 波点有能力却无红心入口 | 检索行的心形从 `supportsLibraryActions` 分支里独立出来，对所有平台开放（与详情页 / 歌词页一致）；「加入歌单」仍只对有账号的平台开放。**波点未登录实测有心形** |
| D4 | 波点歌单收藏心形必然失败 | 波点没有歌单收藏写接口，按「没有就删入口」的口径不再渲染心形。**实测卡片上已无心形** |
| D8 | QQ 检索返回空 | 实测 `search_type=0 → item_song=0`、`search_type=7 → item_song=30`，登录分支走的正是 0。定死 7。**QQ 登录态检索 `adele` 恢复** |

版本 versionCode **142** / versionName **`V3.0`**；单测 **154 项 0 失败**。

## 2. 逐条根因与修复

### 2.1 D2：四个平台的「喜欢的歌曲」栏

**根因**：`tracksForTab` 里只有网易云（且带 `ifEmpty { base }` 热歌兜底）与酷狗有 `"liked"` 分支，QQ / 波点落到 `else -> base`（热歌），
塞壬的 `ArchiveSlotKey.LIKED` 给的是目录切片（`sliceLoop(base, 60, 30)`），本地则四个槽位全都返回 `localTracks`。

**修复**：

- **QQ**：新增 `QqMusicApiClient.fetchLikedTracks()`。QQ 的「我喜欢」是系统歌单 `dirId = 201`，在
  `PlaylistBaseRead/GetPlaylistByUin` 返回的 `v_playlist` 行里带着 tid（实测 `tid=2845240044 / dir=201`），
  拿到 tid 直接走现成的 `fetchPlaylistTracks`（`uniform_get_Dissinfo`），没有另造协议。定位逻辑抽成纯函数
  `pickFavoriteTid` 并加 4 条单测。
- **波点**：新增 `BodianApiClient.fetchLikedTracks()`——红心写的就是 `service/playlist/fond` 那份「我喜欢」，
  读回走同一条链路（`ensureFondPlaylistId()` + `fetchPlaylistTracks`），所以服务端红心与喜欢栏必然一致。
- **塞壬 / 本地**：`ArchiveSlotKey.LIKED` 改为按本地红心清单 `likedKeys` 过滤，不再给目录切片 / 全量本地列表。
- **网易云**：去掉 `.ifEmpty { base }`，没有红心就是空的，不再用热歌冒充。
- 装载点与酷狗同口径：`fetchLikedTracks().onSuccess { … }` 里才 `mergePlatform`，读失败保留本地红心（V2.8 的教训）。
- `toggleLike` 的 `applyLocal()` 增加 QQ / 波点分支，红心成功后就地增删对应栏，省一次整单重取。

### 2.2 D3：红心入口与能力集合错位

**根因**：检索行把心形和「加入歌单」一起放在 `if (supportsLibraryActions)` 里，而该开关只认网易云 / 酷狗，
于是 QQ / 波点（都实现了 `LikeCapable`）以及塞壬 / 本地在检索行里都没有心形——
可是详情页（`canLikeTrack = true`）和歌词页（`canLike = true`）一直是有心形的，同一个动作两套规则。

**修复**：把心形从该分支里独立出来，只留「加入歌单」受 `supportsLibraryActions` 约束（塞壬 / 本地点击会明确提示不支持，不留静默失败）。

### 2.3 D4：波点歌单收藏心形

**根因**：`PlaylistFavorite.bind()` 只绑网易云 / QQ / 酷狗，波点既没有收藏写接口，`fetchFavedPlaylists` 也返回空，
心形点了必然失败——纯空壳入口。

**修复**：新增 `PlaylistFavorite.supportsToggle(platform)`（波点返回 false），`DiscoverFavoriteState` 增加 `enabled`，
发现页两处卡片渲染与队列浮层统一按它决定是否画心形。口径与 V2.11 的 D5 一致：没有数据源就不留入口。

### 2.4 D8：QQ 检索返回空

**取证方式**：临时加诊断日志（已删除），同一关键词同一次会话里对 `DoSearchForQQMusicLite` 分别用 `search_type=0` 与 `7` 各打一次：

```
search type=0 code=0 bodyKeys=[…, item_song, …] item_song=0
search type=7 code=0 bodyKeys=[…, item_song, …] item_song=30
```

**根因**：`searchSongsInternal` 写的是 `val searchType = if (hasCredential()) 0 else 7`——**登录后走 0，而 0 恒返回空**。
未登录走 7 反而正常，所以这个分支把「登录」变成了功能倒退。

**修复**：定死 `searchType = 7`，并把实测结论写进注释，防止以后又被「按登录态分档」改回去。

## 3. 验证

**3.1 单测**：22 个 XML、`tests=154 failures=0`（V2.11 的 150 项 + `QqFavoriteTidTest` 4 项）。

**3.2 D2（QQ，账号 929904317）**：资料库「喜欢的歌曲」栏从热歌兜底变成账号真实红心，`01 / 85`，
首屏是「传奇 (交响乐弦乐版) / 我怀念的 / 趁早 / Life Goes On」。截图 `v30_qq_liked.png`。

**3.3 D8（QQ，同账号）**：检索 `adele` 返回 Rolling in the Deep / Love In The Dark / Someone Like You / Hello / Easy On Me。
截图 `v30_qq_search.png`。

**3.4 D3（波点，未登录）**：检索 `adele` 的每一行都出现心形（此前没有）。截图 `v30_bodian_search.png`。

**3.5 D4（波点，未登录）**：发现页「排行榜」的四张歌单卡封面角上都不再有收藏心形。截图 `v30_bodian_fav.png`。

**3.6 状态复原**：平台已切回「酷狗音乐 · 已登录 2642578334」。酷狗「喜欢的歌曲」现在显示 `00 / 00` + 既有空状态文案，
正是 D2 去掉热歌兜底后的预期表现（该账号云端「我喜欢」本轮仍是 0 首）。本轮**没有任何云端写操作**。

## 4. 未验证 / 遗留

- **波点未登录**：D2 的波点喜欢栏读取、以及 D4 删掉的写接口，都无法在本轮实证——账号未登录，只有游客榜单可用。
  代码路径与波点红心写接口同源（同一份 `service/playlist/fond`），登录后应直接可用，但**未实测**。
- **塞壬 / 本地**：只有代码与口径，没有构造本地红心去实测过滤结果。
- **全量端到端用例未跑**：276 条 `Kotlin/test-e2e/cases/corpus.txt` 在 V3.0 前未执行（用户选择先修缺陷再发版，未插入回归档）。
  这是本次发版最主要的已知风险。
- **未登录的账号平台点心形会失败**：D3 让心形对所有平台可见，波点在未登录时点它仍会被服务端拒绝（图标闪红），
  与详情页既有行为一致，未额外处理。
- **真机未验证**：ccb073de 离线；V2.9 的挖孔提示位置仍待真机确认。

## 5. 发布状态

- V3.0 **已出包并推送**：这是 V2.4 以来第一次对外发布，把 V2.4 ~ V2.11 的 15 个本地提交一并推出。
- Release：`output/RMDKOTLIN.V3.0-android-arm64-v8a-signed.apk`（66,305,782 字节，release 签名；
  包 SHA-256 `3A52C80306EBCEB034A174FE64B44032BFD4FFAD54FDAD30AA264A23A23549EC`）。
- 证据：`Kotlin/test-e2e/evidence/shots/v30_qq_liked.png`、`v30_qq_search.png`、`v30_bodian_search.png`、`v30_bodian_fav.png`。
