<h1 align="center">羊跳跳-克隆仓库-重写自定义规则功能</h1>


<h2 align="center">羊跳跳 · SheepSkip</h2>

<p align="center"><b>开屏广告，一跳即走</b></p>

<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-GPL--3.0--only-3da639?style=flat-square" alt="License: GPL-3.0-only"></a>
  <img src="https://img.shields.io/badge/Android-7.0%2B-3ddc84?style=flat-square" alt="Android 7.0+">
  <img src="https://img.shields.io/badge/ABI-arm64--v8a-orange?style=flat-square" alt="arm64-v8a">
  <img src="https://img.shields.io/badge/rules-GKD%20native-2f81f7?style=flat-square" alt="GKD native rules">
</p>

---

羊跳跳是一款借助无障碍服务实现模拟点击的自动化工具，帮助用户点击界面上的指定按钮，减少重复操作，节省用户的时间。

**兴趣使然，永久开源，免费使用。**

启用规则后，羊跳跳会根据相应应用的规则自动执行点击。例如自动跳过应用的开屏广告与信息流广告，也会处理聊天软件中的查看原图、自动登录这类重复操作。

> **羊跳跳不是 GKD 官方应用**，与 GKD 项目无隶属关系。规则执行层内联了
> [GKD](https://github.com/gkd-kit/gkd) v1.13.2 的源码并按 GPL-3.0 开源，详见 [上游说明](docs/UPSTREAM.md)。

## 分支来源与差异优化（Fork 说明）

本仓库 <https://github.com/Ghd-0802/SheepSkip> 是个人二次开发 Fork，来源于原作者
[Daoqingjun/SheepSkip](https://github.com/Daoqingjun/SheepSkip) 的 `main` 分支（上游基线提交 `6cc0f13`，
版本 `2.6.204`）。本 Fork 与原作者及 GKD 官方均无隶属关系，上游原始版权归原作者所有，遵循 GPL-3.0-only。
当前差异集中分支：`feature/custom-rule-builder`（由本地 `local/custom-modifications` 同步）。

### 相比上游的主要优化（2026-12-30 整理）

| 类别 | 优化内容 |
|---|---|
| 自定义规则创建器 v2 | 规则页新增规则创建入口：名称/备注/分类/次数重置、匹配窗口快照、元素规则、最终操作的完整创建与编辑流程；支持多元素 AND、存在/不存在/坐标范围/高度/宽度/模糊文本 6 种匹配方式、草稿可保存且内容不完整不能启动、保存后停留当前页继续编辑、规则快捷测试（多选快照只读校验元素命中，不执行动作） |
| 新建规则动作 | 8 种动作对齐 + **偏移点击**：点击坐标、长按坐标、节点点击/长按、**元素中心点点击 / 中心点长按**（触摸命中元素当前中心）、**偏移点击**（快照两步：第1步选元素 → 第2步点选坐标，按元素中心与宽高换算 X/Y 偏移百分比，执行时取命中元素当前中心再偏移点击）、滑动（快照拖线两点 + 方向/时长）、返回；旧版元素点击兼容 |
| 自定义名单增强 | 支持 GKD 兼容配置文件按应用勾选导入/导出；根页（APP 列表）与进入某个应用后的规则页内均新增「添加自定义规则」按钮，应用内创建自动预填该应用；保留草稿显示/删除/返回恢复应用页 |
| 元素规则快照更新与差异对比 | 每条元素规则右上角（删除按钮左侧）新增 `+` 按钮：打开快照瀑布流选新快照 → 自动按语义身份匹配（多候选/找不到时进入快照点选）→ 对比新旧 GKD 选择器，逐项提示如 `height=88 与 height=33 不一致，可能是变化值`、`top=1229 与 top=1455 不一致，可能是变化值` → 展示去除变化值后的建议选择器（如 `[vid="c6c"][visibleToUser=true][width=285][depth=16][index=1][left=831]`）→ 取消或确定应用 |
| 定位规则可编辑 | 元素匹配条件文本框可手动编辑并「恢复自动」；元素类最终动作（中心点点击/长按等）新增「目标元素定位规则」文本框与恢复自动，留空阻止保存 |
| 创建页步骤分组 | 重新划分为 ① 规则描述、② 匹配窗口与命中提示、③ 规则配置、④ 最终操作；匹配窗口、Activity、命中提示从描述组独立 |
| 悬浮层/底部 Dialog 页面识别修复 | 通过无障碍事件 `TYPE_WINDOW_STATE_CHANGED` 的 `className` 识别真实 Dialog 子类（如 `...DesignLabMorePanelBottomSheetDialog`），无需 Shizuku/ADB/root；修复 `READY_FOR_DEVICE` 提前 return 导致缓存永不更新的根因；移除每 500ms 的 dumpsys 特权轮询与由它造成的卡慢。详见 [事故复盘](docs/POSTMORTEM_ACTIVITY_DIALOG.md) |
| 提示气泡统一 | 自定义规则命中提示与主程序跳过提示统一使用 `SkipFeedbackOverlay` 无障碍小气泡（由 `SkipService.showCustomRuleToast` / `PureCompanionController.showSkipFeedback` 渲染），不再用系统大号 Toast |
| 订阅更新 | 每个来源 10 秒硬超时并跳过；主/备/辅助源/镜像并发拉取；修改订阅源页显示上次更新成功/失败与时间 |
| 快照学习体验 | 学习完成 Toast 并回到羊跳跳，最新快照呼吸高亮约 3 秒；快照瀑布流每页 6 张懒加载；悬浮条/定格遮罩/快照选点页显示当前 Activity；跨包 Dialog 类纳入页面身份 |
| 编辑页性能与布局 | 编辑页改用固定 `verticalScroll(Column)`（滚动只改 placement，不逐帧重新组合/测量 Lazy item），第③步「规则配置」与元素规则保持在同一张 `LSCard` 内部；每张 `LSCard` / `ElementRuleCard` 保留 `Modifier.clip(shape)` GraphicsLayer 缓存；标题关闭 Haze 毛玻璃逐帧重模糊，子页面不挂未消费的 `contentHaze` 源（R55，真机确认快速滑动流畅） |
| 发布与留档 | 统一补丁与 `docs/reapply/*.ps1` 留档脚本（重生成/验证/应用/发布构建）；R8 发布版 5.96 MB；`docs/MODIFICATIONS.md`、`docs/CUSTOM_RULE_BUILDER.md`、`docs/POSTMORTEM_ACTIVITY_DIALOG.md` 完整记录 |

### 更新日志（Fork）

- **2026-12-30 · v2.6.204-fork.1（首个 Fork Release）**：同步上游 `2.6.204`（`6cc0f13`）并合入上述全部差异优化；全量单测 1528 项（仅既有 JDK 25 环境用例 `UpdateNetworkTest` 失败，5 跳过）；真机 M098FE（Xiaomi HyperOS / Android 17）验证悬浮层 Dialog 页面识别（关闭特权）与自定义规则提示小气泡；提供 Debug/本地签名 Release APK 与统一补丁。
- **2026-12-30 · v2.6.204-fork.2**：修正元素规则卡视觉层级——卡片与标题「③ 规则配置」同处第③步规则配置卡片内部（不再拆到步骤卡外部），保留关闭标题毛玻璃的性能优化与 `key(rule.id)` 复用；文档与回归测试同步。
- **2026-12-30 · 偏移点击（本地构建）**：最终操作新增「偏移点击」：快照内分两步（先选目标元素，再点选偏移后的点击位置），按元素中心为原点、元素宽高为 100% 计算 X/Y 偏移百分比（如 `X +25.00% / Y -12.50%`），编译为 `clickCenter` + 元素相对 `position: width*(0.5+ox), height*(0.5+oy)`，运行时按命中元素当前边界计算最终点击坐标。
- **2026-12-30 · 规则编辑页滚动优化（本地构建）**：第③步恢复/保持「同一张连续卡片」的视觉层级，同时把每张 `ElementRuleCard` 拆成独立 `itemsIndexed` Lazy 分段（`StepThreeCardSegment` 负责首段/中间段/末段圆角与描边拼接），解决 R49 单卡内部 Column 整体测量导致的上下滑动卡顿；关闭标题毛玻璃优化保留。
- **2026-12-30 · 编辑页层缓存修复（本地构建）**：R52 误删每卡 `clip`/RenderNode 层后反而失去滚动时的硬件层缓存；现恢复 R46 同类做法：第③步分段与其它步骤卡片都通过 `Modifier.clip(shape)` 生成独立 GraphicsLayer，每张元素规则仍是独立 Lazy item，滚动只移动/复用层缓存，不再重绘每个表单节点。
- **2026-12-30 · 层缓存 + 减嵌套（本地构建）**：保留外层步骤卡/分段 `clip(shape)` 缓存层，同时移除元素卡内部的嵌套 clip 层、元素卡底色预合成不透明 `cardBg`；子页面不再挂未消费的 `contentHaze` hazeSource，继续降低快速滚动的每帧 UI 线程开销。
- **2026-12-30 · 编辑器改用 verticalScroll（本地构建）**：定位到 LazyColumn 在快速滑动时逐帧重新测量/组合可见重型表单 item，165Hz 帧预算下稳定超帧；改为 `verticalScroll(Column)` 固定布局，滚动只做 placement 更新，不再触发 item 重测量/重组；元素规则仍位于第③步同一张卡片内，恢复元素卡 clip GraphicsLayer 缓存。
- **2026-12-30 · v2.6.204-fork.3（滚动卡顿修复，真机确认）**：R55 将规则编辑页从 `LazyColumn` 改为 `verticalScroll(Column)` 固定布局并恢复每卡 `clip` GraphicsLayer 缓存，用户真机确认快速上下滑动流畅；根因、真机 framestats 证据、失败版本对比与防复发清单记录在 [编辑页滚动卡顿复盘](docs/POSTMORTEM_EDITOR_SCROLL_JANK.md)。
- **2026-12-29 · R1–R47（内部迭代留档）**：按编号记录在 [docs/MODIFICATIONS.md](docs/MODIFICATIONS.md)，含每次构建产物、测试基线、事故复盘与重打补丁方法。

### 注意事项

- 本 Fork 为自用改版：本地 R7 移除了上游的官方签名校验拦截，自签名包也可运行；Release 产物由本机 debug keystore 对齐签名（证书 SHA-256 `92e6231a6b66c2b486449db906a53d4c0ba17f4ee5550a37b6130b0de3fca17c`），仅适合自用/测试，**不可作为作者官方发布包**；如需正式分发请以原作者仓库及正式 keystore 重新签名。
- 规则创建器像素类条件（范围/宽高）按快照像素生成，跨分辨率设备可能失配；草稿不进入备份导出；无正式发布 keystore 时 Gradle 产物为 `app-release-unsigned.apk`。
- 构建/测试/重打补丁方法与差异详情见 [docs/MODIFICATIONS.md](docs/MODIFICATIONS.md) 与 [docs/CUSTOM_RULE_BUILDER.md](docs/CUSTOM_RULE_BUILDER.md)。



## 环境要求

| 项 | 要求 |
|---|---|
| 运行 | Android 7.0（API 24）及以上，arm64-v8a |
| 构建 | JDK 17、Android SDK Platform 37、Gradle Wrapper（随仓库提供） |



<details>
<summary><b>项目结构</b></summary>

```
app/src/main/java/
├── com/sheepskip/app/      本项目代码：界面、设置、记录、引擎调度、宿主适配
│   ├── ui/                 Compose 界面
│   ├── data/               设置、存储、运行记录
│   ├── engine/             规则运行态、调度、动作保护
│   ├── priv/               特权动作与自动化通道
│   └── ai/                 规则辅助与录制
└── li/gkd/                 内联的 GKD 源码（选择器、匹配、动作、订阅解析）
app/src/main/assets/
├── gkd.json5               内置规则库
├── rules_brand.json        品牌专属规则
├── rules_features.json5    功能规则
└── open_source/            第三方许可证全文
docs/                       软件简介、常见问题、开发记录、上游说明、发布流程
```

`li/gkd/` 保留上游原始包名，便于与上游逐文件比对；`com.sheepskip.app/` 全部为本项目代码。

</details>



## 许可证

本项目以 **GPL-3.0-only** 发布，全文见 [LICENSE](LICENSE)。

内联的 GKD 代码版权归 GKD 作者及贡献者所有，本项目自有代码版权归羊跳跳作者所有。
分发二进制时须按 GPL-3.0 提供完整对应源码。

内置规则库来自社区续更项目 [Lin-arm/GKD_subscription](https://github.com/Lin-arm/GKD_subscription)，
规则订阅均来自互联网收集，产权归原作者所有。


## 免责声明

本应用仅供学习研究与测试，禁止商业化行为。使用本工具可能违反部分应用的服务条款，请自行判断风险；
自动化效果取决于页面结构，不同系统版本与应用版本表现可能不同。
作者不对因使用本工具产生的任何后果承担责任。
