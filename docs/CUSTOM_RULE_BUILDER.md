# 自定义规则创建器（v2）

入口：
- 规则页 → 快照学习 → 「创建自定义规则」按钮；
- 自定义名单根页（APP 列表）→ 「添加自定义规则」按钮；
- 自定义名单 → 进入某个应用后的规则列表页 → 「添加自定义规则」按钮（自动预填该应用 `pkg` / 显示名）。

## 页面结构（2026-12-29 起为四步分组）

1. **① 规则描述**
   - 名称（默认「自定义规则N」，避开已有规则与草稿名）、备注（可选）、分类、次数重置方式。
2. **② 匹配窗口与命中提示**
   - 匹配窗口：从快照瀑布流选一张快照，锁定目标应用与 Activity；
   - 快照识别页面显示 + 手动 Activity 输入框（可填写多个，每行一个，覆盖快照识别的页面；最多 12 个）；
   - 命中时 Toast 提示开关（`spec.toastOnMatch`）；
   - 未限定页面时显示「我确认按应用范围匹配」勾选（`scopeConfirmed`，持久化）。
3. **③ 规则配置**
   - 右上角 `+` 从快照瀑布流选择元素，每个元素规则是独立的懒加载卡片；
   - 每条元素规则可改名、删除、编辑匹配条件选择器，可选匹配方式：
     - 存在 / 不存在
     - 坐标范围判断（在快照上拖拽矩形，支持重新选择）
     - 元素高度判断 / 元素宽度判断（大于/小于/等于，默认取快照元素数值）
     - 模糊文本（按元素原身份字段生成 `text*=` 或 `desc*=`）
   - 全部元素规则为 AND 关系；元素卡片拆为独立 `itemsIndexed` 条目用于滚动性能。
   - **元素规则卡片右上角 `+`（删除按钮左侧）**：选择新快照更新当前元素规则：
     - 打开快照瀑布流（按当前规则所属应用过滤），选中新快照后先按语义身份（去掉几何块后的 `vid/id/text/desc/name` + `visibleToUser`）在新快照里自动匹配同一元素；唯一命中直接生成新规则，多个候选或找不到时进入快照点选界面手动选择；
     - `ElementRuleSelectorDiff` 对比当前生效选择器与新快照规则选择器，逐项展示不一致属性（例如 `height=88 与 height=33 不一致，可能是变化值`、`top=1229 与 top=1455 不一致，可能是变化值`），并给出以新规则为基础去掉变化属性的建议选择器（例如 `[vid="c6c"][visibleToUser=true][width=285][depth=16][index=1][left=831]`）；
     - 弹窗展示「当前规则 / 新快照规则 / 不一致项 / 建议应用的新规则」，按钮「取消」「确定」；取消不做修改，确定后元素身份更新为新快照节点并应用建议选择器（与自动生成不同时写入 `selectorOverride`）。
   - **匹配条件文本框**：显示当前生效的 GKD 选择器，可直接编辑（写入 `ElementRule.selectorOverride`），有「恢复自动」；切换匹配方式/参数会恢复自动生成。
4. **④ 最终操作**
   - 动作芯片 8 种 + 旧版兼容：点击（自定义坐标）、节点点击、中心点点击、长按（自定义坐标）、节点长按、中心点长按、返回、滑动（拖线两点 + 方向/时长）；
   - 点击/长按/滑动按快照归一化坐标执行；元素类动作从快照选择目标元素；
   - **目标元素定位规则**：元素类动作（节点/中心点/旧版元素点击）显示「目标元素定位规则（GKD 选择器，可编辑）」多行文本框与「恢复自动」，手动值写入 `FinalAction.targetSelectorOverride`，留空会阻塞校验；重新选目标元素时恢复自动；
   - 动作延迟、最多次数、动作冷却、触摸方式/点击时长、匹配时长/匹配延迟（高级折叠）。

底部保留「保存规则 / 保存修改」与「规则快捷测试」（多选快照只读校验元素条件，不执行动作）。

## 存储与编译

- 编辑态真源：`_sheepskip.builder`（`CustomRuleSpec` JSON），随原生规则元数据保存在 `gkd_local.json`。
- **不完整也可保存**：校验未通过时保存为独立草稿（`custom_rule_drafts.json`，不进入 `gkd_local.json`），自定义名单中显示「草稿 · 内容不完整，不能启动」且没有启用开关；补全后再保存才编译为原生规则并启用。把完整规则改成不完整保存时会先移除原原生规则。
- 规则身份：`user:<pkg>:<时间戳>`、`source=USER`；保存生效后停留在创建页并切换编辑身份，仅左上角/系统返回退出。
- 编译（`CustomRuleCompiler`）：
  - `EXISTS` → `matches` 条件段；`NOT_EXISTS` → `excludeAllMatches`
  - `RANGE/HEIGHT/WIDTH/FUZZY_TEXT` → 由 `ElementSelectorBuilder.selectorFor` 生成对应属性/文本条件；手动条件 `selectorOverride` 优先
  - 元素目标动作：`CustomRuleSpecs.effectiveTargetSelector(action)` 决定目标选择器（`targetSelectorOverride` 优先，否则 `targetElement.selector`），编译为 `click` / `clickNode` / `clickCenter` / `longClickNode` / `longClickCenter`
  - 坐标点击/长按/滑动/返回：根锚点 `[parent=null]`，坐标类 `clickCenter`/`longClickCenter` + `position{left:"width * fx", top:"height * fy"}`，滑动 `swipe` + 两点比例 + 方向/时长
  - 触摸方式写入 `_sheepskip.learnedTap`，命中提示写入 `_sheepskip.toastOnMatch`
- 命中提示（`toastOnMatch`）：主程序与自定义规则统一走 `SkipFeedbackOverlay`（`TYPE_ACCESSIBILITY_OVERLAY` 无权限悬浮小气泡），无障碍路径经 `SkipService.showCustomRuleToast`，自动化路径经 `PureCompanionController.showSkipFeedback`；仅在同伴服务不可用时回退系统 Toast。
- 自定义名单支持 GKD 兼容配置文件导入/导出（`CustomRuleTransfer`，保留 `_sheepskip` 元数据）。
- 执行、调度、动作守卫、开关、记录、备份导出导入全部复用现有 GKD 原生链路。

## 测试与已知边界

- 单元测试覆盖：规格校验、选择器生成、匹配方式/动作编译、GKD 文档往返、草稿存储、快捷测试、模糊文本、宽高判断、元素选择器差异对比（`ElementRuleSelectorDiffTest` 4 项，含 A/B 快照示例精确断言）、目标定位规则覆盖（`TargetSelectorOverrideTest` 2 项）、自定义名单添加入口（`CustomRulesAddEntryTest` 2 项）、编辑页滚动性能护栏（`RuleCreatorScrollPerformanceTest` 2 项）。
- 真机（M098FE / Xiaomi HyperOS / Android 17）已验证：Activity/Dialog 页面身份来自无障碍事件 `TYPE_WINDOW_STATE_CHANGED` 的 `className`（`Dialog.dispatchPopulateAccessibilityEvent` 会填入真实 Dialog 子类名）；自定义规则提示小气泡与主程序一致；发布版可安装运行。
- 已知边界：像素类条件（范围/宽高）按快照像素编译，跨设备可能失配；草稿不进备份导出，重装/清数据会丢失；大模型自动化/性能指标以当前真机为准，未做低端机基准。
