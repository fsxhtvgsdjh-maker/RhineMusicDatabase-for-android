# V2.9 修复报告 · 详情页曲目错位 + 提示条避开挖孔摄像头

> 时间：2026-12-13 18:45 · `versionCode 139` / `versionName V2.9` · 状态：**已出包，未发布**（不推送 / 不打标签 / 不建 Release）
> 来源：用户录屏（17.7s，576×1280）+ 源码复核。

---

## 1. 结论先行

- 「歌和详情页不匹配」是**两个来源混用**导致的：详情页的文字层属于**正在播放的曲目**，序号与 3D 唱片（CD 盒贴纸）却属于**当前栏里选中的那一行**。切过栏之后两者不是同一首，页面就自相矛盾。
- 根因已定位到具体语句：从播放条进详情页时，若「正在播放的曲目不在当前栏里」，代码**静默跳过对齐**（`onOpenDetail` 里的 `if (idx >= 0)`），而 `detailIdx` 又**回落成 `selectedIdx`**，于是序号直接指到别的曲目上。
- 红心提示被挖孔摄像头挡住，是因为提示用 `statusBarsPadding()` 定位；详情 / 歌词页会隐藏系统栏，这个内边距归零后提示贴到屏幕顶端，正好落进摄像头挖孔区域。
- 两处都已修（V2.9），模拟器上复现 + 验收通过；**挖孔屏本身本机无法验证**，见第 5 节。

## 2. 现象（录屏逐帧）

| 画面 | 内容 |
|---|---|
| 资料库「喜欢的歌曲」 | 第 02 行「驪雨の狭間」高亮；底部播放条是「Find Me / *Luna」，暂停态 |
| 详情页 | 标题「Find Me」、副行「*Luna / Find Me」、正在播放 00:49；但右上序号是 **02 / 50**，CD 盒左上角贴纸是另一首 |
| 返回列表 | 播放条变播放态，仍在跑 Find Me，位置 00:57 |

也就是：标题 / 进度属于播放曲目，序号与唱片属于栏内选中行。

## 3. 根因（源码位置）

1. `MainActivity.kt` 的 `detailTrack`：`detailTargetPlaying` 为真时取 `currentPlayingTrack`，否则取 `archiveTracks.getOrNull(selectedIdx)`。
2. `detailIdx` 原实现：
   ```kotlin
   val detailIdx = detailTrack?.let { archiveTracks.indexOfFirst { ... }.takeIf { it >= 0 } } ?: selectedIdx
   ```
   播放曲目不在当前栏时 `indexOfFirst` 返回 -1，被 `?: selectedIdx` 吃掉 → 序号变成栏内选中行的编号。
3. 3D 场景 / CD 盒贴纸恒跟随 `selectedIdx`（`LaunchedEffect(... selectedIdx ...) { controller.selectTrack(selectedIdx) }`，贴纸由 `labelTextureFor(actor)` 画在选中卡上）。
4. 从播放条进详情页的入口（`BottomPlayerHost` 的 `onOpenDetail`）只做「能找到就对齐、找不到就算了」：
   ```kotlin
   currentPlayingTrack?.let { playing ->
       val idx = archiveTracks.indexOfFirst { it.cacheKey == playing.cacheKey }
       if (idx >= 0) { onSelectedIdx(idx); controller.selectTrack(idx) }   // 找不到：静默跳过
   }
   ```
   叠加上一条，就出现了录屏里那一屏。
5. 提示位置：`ui/LikeToast.kt` 用 `.statusBarsPadding().padding(top = 12.dp)`；`MainActivity` 在 `isDetail || showLyricsPage` 时 `insetsController.hide(systemBars())`，系统栏内边距变成 0。

## 4. 修复

| 文件 | 改动 |
|---|---|
| `MainActivity.kt` | 新增 `alignArchiveToPlaying()`：先在**当前栏**定位播放曲目；找不到就切回包含它的**播放队列列**；再找不到就切回其它**资料库栏**并选中它。三个入口里从播放条进详情页的那条改为调用它。 |
| `MainActivity.kt` | `detailIdx` 不再回落 `selectedIdx`：详情曲目不在本栏时给 `-1`。 |
| `MainActivity.kt` | `onTogglePlay` 里用 `detailIdx` 播歌的两处加守卫（`detailIdx >= 0` / `coerceAtLeast(0)`），避免 -1 传进播放。 |
| `ui/DetailSheet.kt` | 序号：`selectedIdx` 不在 `0 until totalCount` 时显示 `—`，不再指向别的曲目。 |
| `ui/LikeToast.kt` | 顶部内边距由 `statusBarsPadding()` 改为 `WindowInsets.safeDrawing`（系统栏 ∪ 摄像头挖孔）的顶部内边距。 |

另外清掉了 `BottomPlayerHost` 因改动而不再使用的 3 个参数（`archiveTracks` / `currentPlayingTrack` / `onSelectedIdx`）与对应实参。

> **设计取舍（用户 2026-12-13 拍板保留）**：进详情页时允许资料库自动切回「播放曲目所在的那一栏」，
> 以一致性优先；不采用「只修序号、不动栏位」的轻量方案。

## 5. 验证

设备：MuMu 模拟器 `127.0.0.1:16384`（1216×2688 / Android 12 / API 32），V2.9（versionCode 139）。

| # | 动作 | 结果 |
|---|---|---|
| 1 | 「每日推荐」播第 02 首「白日梦醒」，进详情 | 标题 / 序号 / 贴纸一致：白日梦醒 + `02 / 30` |
| 2 | 返回，切到「收藏歌单」栏（该栏没有这首） | 表面分离：播放条是白日梦醒，栏目是收藏歌单 |
| 3 | 点播放条进详情 | 详情仍是白日梦醒 + `02 / 30`，资料库同时切回「每日推荐」栏 → 三者恢复一致（截图 `v29_detail_aligned.png`） |
| 4 | 在详情页点红心 | 提示条正常出现（截图 `v29_toast.png`）；`addSongs status=1 code=0` |
| 5 | 再点取消 | `deleteSongs status=1 code=0`；重启后 `cloudRow listid=3 … count=0`，账号复原 |

- 全量单测 **142 项 0 失败**。

产物：`output/RMDKOTLIN.V2.9-android-arm64-v8a-signed.apk`（66,289,394 字节，release 签名，可直接覆盖升级；
包 SHA-256 `7509F1709F820C2FE367715F667C9208D3E03E500DAAB2E42D6DDDD14D546479`）。

## 6. 未验证 / 遗留

1. **挖孔摄像头本身没能在本机验证**：MuMu 模拟器没有挖孔，只能确认提示条在无挖孔时会正常出现（截图 4），`safeDrawing` 让它在有挖孔时按挖孔高度下移是 Android 平台语义，需在真机上确认。真机 `ccb073de` 当前离线。
2. **`—` 分支没有构造出场景**：要触发「播放曲目既不在当前栏、也不在播放队列、也不在任何资料库栏」，只在代码路径上覆盖。
3. **276 条全量用例仍未重跑**（与 V2.8 相同，等这批缺陷改完再跑）。
4. 录屏里贴纸文字分辨率太低（576 宽、标签只有约 90×40 像素），是靠「序号 02 / 50 + 列表高亮行」反推出贴纸属于哪一首，未做 OCR。

## 7. 发布状态

- 本地已出包：`output/RMDKOTLIN.V2.9-android-arm64-v8a-signed.apk`。
- **未推送、未打标签、未建 Release**。
