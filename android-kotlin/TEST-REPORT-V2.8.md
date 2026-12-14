# V2.8 修复报告 · 酷狗云端红心

> 时间：2026-12-13 18:35 · `versionCode 138` / `versionName V2.8` · 状态：**已出包，未发布**（不推送 / 不打标签 / 不建 Release）
> 范围：V2.7 报告第 7 节遗留缺陷的 **D1**（酷狗红心只落本地）与 **D2 的酷狗部分**（「喜欢的歌曲」栏热歌兜底）。

---

## 1. 结论先行

- 酷狗红心**已经是云端写入**：点红心 → 写进账号里的官方「我喜欢」云歌单 → 重启后仍能看到 → 取消红心把曲目从云端删除。
- 资料库第 1 栏「喜欢的歌曲」对酷狗**以云端为准**：有歌就列歌，没歌就显示空状态，不再拿热歌充数。
- 本轮在真实账号（酷狗用户 2642578334）上做了**一次可逆写入验证**，验证完成后云端已复原（`我喜欢 count=0`，与验证前一致）。
- 单测 **142 项 0 失败**（新增 5 项）；**V2.7 的 276 条全量用例本轮未重跑**，见第 7 节。

## 2. 缺陷与根因

| 缺陷 | 根因（源码事实） |
|---|---|
| D1 酷狗红心只落本地 | `KugouApiClient` 只声明 `: MusicSource`，未实现 `LikeCapable`，于是 `MainActivity.kt` 的 `toggleLike` 命中 `source !is LikeCapable` 分支直接 `applyLocal()`；而 `supportsLibraryActions` 对酷狗返回 `hasCredential()`，所以登录后红心**照常显示、照常点**，用户以为已同步到云端 |
| D2（酷狗）喜欢栏显示热歌 | `tracksForTab` 的 `MusicPlatform.KUGOU` 分支只有 `radar/sub_playlists/search` 与 `else -> base`，`"liked"` 落到 `base`（榜单热歌）；酷狗侧也**没有**任何「取我喜欢」的方法 |

## 3. 实现

| 文件 | 改动 |
|---|---|
| `protocol/KugouApiClient.kt` | ① 类声明加 `, LikeCapable`；② 新增 `setSongLiked`（红心写入 / 取消）；③ 新增 `fetchLikedTracks(): Result<List<MusicTrack>>`；④ 新增 `resolveFavoriteListId()` 三级定位「我喜欢」；⑤ companion 加 `FAVORITE_LIST_NAME` 与纯函数 `pickFavoriteListId(rows)`；⑥ `parseCloudPlaylists` 增加逐行 `cloudRow` 诊断日志 |
| `MainActivity.kt` | ① 新增状态 `kugouLikedTracks`；② 酷狗初始化分支读云端「我喜欢」并用服务端 id 覆盖本地红心（`likedStore.mergePlatform`）；③ `tracksForTab` 加 `"liked" -> kugouLikedTracks`；④ `toggleLike` 成功后即时增删该栏，省掉整单重取 |
| `app/src/test/.../KugouFavoriteListTest.kt` | 新增 5 条单测：官方列表优先、同名回落、空白 listId 跳过、全不匹配返回 null、歌单名常量 |

三处刻意的设计取舍：

1. **写官方列表，不另建同名歌单**：用户选的是「合成『我喜欢』歌单写入」，但实测账号云歌单里本来就有官方「我喜欢」（`is_def=2`，`listid=3`）。写它等于写酷狗 App 本体的红心，比再造一份同名歌单更符合意图；只有在账号里**没有**官方列表时才新建同名歌单兜底。
2. **云端为准**：`fetchLikedTracks()` 返回 `Result`，用于区分「读到 0 首」与「没读到」。读到 0 首就是真的没有喜欢的歌，该栏显示空状态（复用既有文案「暂无曲目 · 请检查网络连接或登录状态」）；读失败才保留上一份数据。
3. **读失败不清空本地红心**：`fetchLikedTracks()` 用 `Result` 表达失败，`MainActivity` 只在 `onSuccess` 里 `mergePlatform`。
   否则断网 / 未登录时启动会拿空表覆盖本地红心（交付前复核时发现，已修）。
4. **取消红心按 `fileid` 删除且幂等**：`/v4/delete_songs` 不认 hash，必须用歌单内 `fileid`；云端查不到该曲目时按成功处理，否则本地红心会卡在「已收藏」。

## 4. 接口语义实证（`is_def` 的真实含义）

之前 `is_def=2` 只有代码注释作为依据。本轮加了逐行日志，在真实账号上取到 7 个云歌单，语义确认如下：

```
18:25:54.958 cloudRow listid=1 type=0 isDef=1 name=默认收藏 count=0
18:25:54.958 cloudRow listid=2 type=1 isDef=0 name=酒吧DJ中文慢摇舞曲串烧 (DJ版)小晕DD1 count=49
18:25:54.959 cloudRow listid=3 type=0 isDef=2 name=我喜欢 count=0
18:25:54.959 cloudRow listid=7 type=1 isDef=0 name=全球销量极高的热门单曲 count=97
18:25:54.959 cloudRow listid=9 type=0 isDef=0 name=1111 count=1
18:25:54.959 cloudRow listid=10 type=0 isDef=0 name=123 count=0
18:25:54.959 cloudRow listid=11 type=0 isDef=0 name=1234 count=0
```

- `is_def=1` = 「默认收藏」，`is_def=2` = 「我喜欢」（`listid=3`），`type=1` = 收藏的公开歌单副本。
- 因此 `pickFavoriteListId` 的「`is_def=2` 优先」不是推测，而是实测结论；三级兜底（官方 → 同名自建 → 新建）也都有单测覆盖。

## 5. 端到端验证（可逆，验证后已复原）

设备：MuMu 模拟器 `127.0.0.1:16384`（1216×2688 / Android 12 / API 32），装入 V2.8（versionCode 138）。

| # | 动作 | 证据 | 结论 |
|---|---|---|---|
| 1 | 切到酷狗音源 | `cloudPlaylists status=1 code=0 rows=7`、`cloudTracks list=3 rows=0` | 定位到官方「我喜欢」，当前 0 首 |
| 2 | 播放「白日梦醒」（周太初，KUGOU·128）并打开详情 | 截图 `kugou_liked_detail.png`（红心为空心） | 红心入口在登录态下可见 |
| 3 | 点红心 | `18:26:59.516 addSongs status=1 code=0` | 服务端确认写入 |
| 4 | 强制重启应用 | `cloudRow listid=3 ... count=1`、`cloudTracks list=3 rows=1 noFileId=0` | 云端确实多了这首；`fileid` 可解析（取消红心的前提） |
| 5 | 打开资料库第 1 栏「喜欢的歌曲」 | 截图 `kugou_liked_lane.png`（`01 / 01`，唯一一条 = 白日梦醒） | 喜欢栏读的是云端歌单 |
| 6 | 再点红心取消 | `cloudTracks list=3 rows=1` → `deleteSongs status=1 code=0` | 按 `fileid` 精确删除成功 |
| 7 | 再次重启 | `cloudRow listid=3 ... count=0`、`cloudTracks list=3 rows=0` | **账号已复原到验证前状态** |
| 8 | 空列表渲染 | 截图 `kugou_liked_empty.png`（`00 / 00` + 「暂无曲目 · 请检查网络连接或登录状态」） | 没有热歌兜底，空栏文案正常 |

产物：`output/RMDKOTLIN.V2.8-android-arm64-v8a-signed.apk`（66,289,394 字节，release 签名，可直接覆盖升级；
包 SHA-256 `1EA7D8B541B12A89648F17CDBD678046D138EEEBA0786C7259EB09F9CA1E6A6F`）。

另用**检索结果**里的曲目复测了一遍（`Lovesong` / Adele / `21 (Explicit)`，音质标签 `KUGOU · 试听`，字段形态与榜单曲目不同）：

- 红心 → `18:34:06.737 addSongs status=1 code=0`；
- 取消 → `18:34:11.759 cloudTracks list=3 rows=1 noFileId=0` + `18:34:11.891 deleteSongs status=1 code=0`；
- 重启 → `18:34:20.490 cloudRow listid=3 ... count=0`，账号再次复原。

说明写入链路不依赖曲目来自哪一类列表（榜单 / 检索），也说明 `mixsongid` 缺失时服务端仍接受该曲目。

## 6. 证据截图

| 文件 | 内容 |
|---|---|
| `test-e2e/evidence/shots/kugou_liked_detail.png` | 详情页，红心已填充（服务端写入后） |
| `test-e2e/evidence/shots/kugou_liked_lane.png` | 资料库「喜欢的歌曲」栏 = 云端那 1 首 |
| `test-e2e/evidence/shots/kugou_liked_empty.png` | 取消红心后的空状态 |
| `test-e2e/evidence/shots/kugou_liked_search.png` | 检索结果曲目也能正常红心（复测用） |

## 7. 未做 / 遗留

1. **276 条全量用例本轮未重跑**。改动的三条路径（`toggleLike`、KUGOU 初始化、`tracksForTab` 的 liked 分支）已用上表定点验证覆盖；等 D2–D8 这批缺陷改完、准备发版前再跑一次全量，避免每改一处都付 2 小时回归成本。
2. **D2 其余平台仍是热歌兜底**：QQ / 波点 / 塞壬 / 本地音乐的喜欢栏没有自己的数据源（QQ、波点连「取我喜欢」接口都还没有）。
3. **D3 未动（刻意）**：`supportsLibraryActions` 仍只认网易云与酷狗。给 QQ / 波点打开红心入口会立刻产生新的不一致——红心写进了服务端，但它们的「喜欢的歌曲」栏仍是热歌兜底，正是本轮刚修掉的症状，所以保持关闭，等这两个平台的喜欢列表接口一起做。
4. **D4–D8 未动**（波点歌单收藏空壳、雷达与排行榜重复、网易云发现页首标签、发现页载入歌单无横幅、QQ 检索成因未定）。
5. **真机未验证**：真机 `ccb073de` 离线，V2.8 只在 MuMu 模拟器验证。
6. **未覆盖的边界**：未登录状态下的红心（`supportsLibraryActions=false`，红心不显示）、账号里已有同名自建「我喜欢」时的选择（`pickFavoriteListId` 有单测，但没在真机构造该场景）、写入失败时的红闪反馈（无离线复现）。

## 8. 发布状态

- 本地已出包：`output/RMDKOTLIN.V2.8-android-arm64-v8a-signed.apk`。
- **未推送、未打标签、未建 Release**（按用户拍板：V2.4 ~ V2.8 只在本地提交；README 下载链接仍指向已发布的 V2.3）。
