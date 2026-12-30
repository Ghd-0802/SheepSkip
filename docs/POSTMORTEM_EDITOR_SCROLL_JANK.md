# 事故复盘：自定义规则编辑页快速滑动掉帧（R45–R54，2026-12-30）

## 结论（一句话）

规则编辑页只有 4 个固定数量的重型表单区块，却一直使用 `LazyColumn`；快速滑动时 `LazyColumn` 会按可见 item 范围反复重新测量、组合/回收重型表单节点，在 165Hz（帧间隔 6.06ms）设备上每帧 UI 工作 3–11ms，稳定超过帧预算并伴随 20–80ms 尖峰。R55 改为 `verticalScroll(Column)` 固定布局：滚动只改变 ScrollState 的 placement，不重新测量、不重新组合整棵表单树；同时恢复每张卡片的 `Modifier.clip(shape)` GraphicsLayer 缓存。用户真机确认 R55 快速上下滑动流畅。

## 环境

- 设备：M098FE，Xiaomi HyperOS，Android 17（SDK 37），屏幕 1200×2608，支持 60/90/120/144/165/185Hz；触摸/前台时实际使用 165Hz 模式，帧间隔约 6.06ms，presentation deadline 约 11.5ms。
- 应用：`com.sheepskip.app`，Debug 构建；复现页面为「创建/编辑自定义规则」表单页。

## 真机证据（读取 gfxinfo，未由我们操作屏幕）

多次会话的 `dumpsys gfxinfo com.sheepskip.app` 显示：

- 典型会话：Total frames 1364–2640，Janky frames（legacy）在 15%–63% 之间，90th percentile 22–23ms，99th 150–200ms。
- `GPU HISTOGRAM` 多数帧 1–3ms，说明 GPU 填充不是瓶颈。
- 快速滑动段 `framestats` 的稳态帧：UI 阶段（AnimationStart→SyncQueued）约 3–4ms，整帧（FrameCompleted−Vsync）8–10ms；而 165Hz 帧间隔仅 6.06ms，因此**每一帧都略超预算**，表现为每次快速滑动都掉帧。
- 偶发尖峰：preTrav（AnimationStart→PerformTraversalsStart）20–83ms、preSync（DrawStart→SyncQueued）43–217ms，对应重型 Lazy item 进入视口时的组合/测量，以及整树绘制/图层录制尖峰。
- 历史对照：保留内层 `clip` 层的 R53 会话 legacy jank 约 15%；R54 去掉内层 clip 后同会话升到 63%，说明内层 GraphicsLayer 缓存是有效优化，不能盲目删层。

## 为什么之前多次修不好

| 版本 | 改法 | 结果 |
|---|---|---|
| R49 | 为把元素规则放回「③ 规则配置」卡片内部，改回单个 `LazyColumn` item + `LSCard { Column(全部 ElementRuleCard) }` | 层级正确但卡顿复发 |
| R51 | 分段 Lazy item + `StepThreeCardSegment` clip 层 | 仍在 LazyColumn 上，快速滑动掉帧 |
| R52 | 去掉 clip 层，改 `EditorCard + drawWithCache` | 更差：真机 legacy jank 约 62% |
| R53 | 恢复每卡/每段 clip GraphicsLayer | 改善但仍在 LazyColumn 上，快速滑动每次仍掉帧 |
| R54 | 保留外层层缓存、去内层 clip、去子页 Haze 源 | 数据反而更差（legacy jank 63%），说明去内层 clip 是反向优化 |
| **R55** | **去掉 LazyColumn，改 `verticalScroll(Column)` 固定布局 + 恢复内层 clip 层** | **用户真机确认流畅** |

所有失败版本的共同点：**都用 `LazyColumn`**。层级、clip、Haze 都只是表象；真正的每帧成本来自 LazyLayout 对可见重型 item 的反复测量/组合，而不是“卡片在层级内还是层级外”。

## 根因说明

- Compose 的 `LazyColumn` 为支持大量/动态数量内容，会在滚动时按可见范围执行布局测量、item 组合/回收。编辑页虽然只有 4 个区块，但每个区块都是重型表单（多个 `OutlinedTextField`、选择芯片、圆角卡片、文本标签），可见节点数量大。
- 在 165Hz 设备上单帧预算约 6ms，而 LazyColumn 每帧的测量+组合+绘制录制稳定需要 3–11ms，必然掉帧；快速滑动时新 item 进入视口还会产生 20–80ms 尖峰。
- 对于固定数量、小型但单节点较重的表单，Compose 的推荐结构是 `Column + verticalScroll`：内容在进入页面时组合一次，滚动只改变 `ScrollState` 的滚动偏移/子项 placement，不重新测量或组合整棵树。

## R55 解决方案

```kotlin
val scroll = rememberScrollState()
Column(
    Modifier
        .weight(1f)
        .verticalScroll(scroll)
        .padding(start = LsSpace.page, end = LsSpace.page, top = top + LsSpace.card, bottom = LsSpace.card),
    verticalArrangement = Arrangement.spacedBy(LsSpace.card),
) {
    LSCard { DescriptionSection(...) }
    LSCard { MatchWindowSection(...) }
    LSCard {
        // ③ 规则配置：标题 + 添加按钮 + AND/空态 + ElementRuleCard forEachIndexed + key(rule.id)
    }
    LSCard { FinalActionSection(...) }
}
```

- `scroll` 从 `rememberLazyListState()` 改为 `rememberScrollState()`；`SubpageHeader`/`CollapsingTitle` 本身支持 `ScrollableState`，其 `progress` 已处理 `ScrollState` 分支。
- 第③步「规则配置」与元素规则卡片仍在同一张 `LSCard` 内部，层级要求不变。
- 恢复 `ElementRuleCard` 内层 `clip(RoundedCornerShape(16.dp))` 及点击行 clip 的 GraphicsLayer 缓存；真机数据证明它优于无层方案。
- 保留 `glassBlur = false`（标题不逐帧 Haze 模糊）与子页不挂 `contentHaze`。
- 删除不再使用的 `StepThreeCardSegment`、`LazyColumn`、`itemsIndexed` 路径。

## 验证

- 用户真机确认：R55 安装后（APK 2026-12-30 11:27:19，设备 `lastUpdateTime=11:27:51`）快速上下滑动流畅。
- 回归护栏：`RuleCreatorScrollPerformanceTest` 3/3，断言 `rememberScrollState`/`verticalScroll`、无 `LazyColumn(`/`itemsIndexed`/`StepThreeCardSegment`、ElementRuleCard 位于第③步 LSCard 内、clip 层与 `glassBlur=false` 保留。
- 全量单测 1532 项，仅既有 JDK 25 环境用例 `UpdateNetworkTest.manifestReadsRedirectedBodyAndRejectsHttpErrorsAndOversizedPayloads` 失败，5 跳过。
- 本地提交：`c584594`（R55）。

## 防复发清单

1. **小型静态表单优先 `Column + verticalScroll`**，不要为了“层级”或“性能”使用 `LazyColumn`；只有内容数量大/动态时才用 Lazy 布局。
2. **先拿真机数据再改**：`adb shell dumpsys gfxinfo <pkg> framestats` 读 UI/绘制/呈现各阶段，区分测量、组合、绘制、GPU 瓶颈；不要凭感觉反复调整层级或 clip。
3. **不要盲目删除 clip GraphicsLayer**：真机对照显示 R53（保留内层 clip）legacy jank 15%，R54（去内层 clip）升到 63%。`Modifier.clip(shape)` 会生成独立 RenderNode 层，滚动时复用已录制层，是复杂表单卡片的有效缓存。
4. **每帧预算要以设备实际刷新率为准**：本机触摸时 165Hz、帧间隔 6.06ms；UI 阶段 3–11ms 就会掉帧，GPU 1–3ms 并不能掩盖 UI 超预算。
5. **不要用“层级调整”掩盖结构问题**：本次 R49–R54 反复调整卡片层级/图层都失败，真正改的是滚动容器类型（R55）。
6. **保留回归测试**：`RuleCreatorScrollPerformanceTest` 会拦住把编辑器改回 LazyColumn 或删除层缓存的回归。
