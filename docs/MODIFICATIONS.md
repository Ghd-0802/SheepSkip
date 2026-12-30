# SheepSkip 定制修改总说明（复现 / 随官方更新重打）

> 适用基线：官方仓库 `https://github.com/Daoqingjun/SheepSkip`，版本 2.6.204，提交 `6cc0f13`（`main`）。
> 本文档覆盖 2026-12-29 本轮全部定制改动：需求背景、设计方案、技术方案、涉及文件、复现步骤、随官方版本更新后重新应用的方法。
> 完整的统一补丁见 `docs/reapply/custom-modifications.patch`（相对上述基线提交生成）。
> **最终状态（2026-12-29 19:25 构建归档）**
> - 本地分支 `local/custom-modifications`（不 push），最新改动 R1–R47，按 R 编号分 commit 留档；回退用 `git reset --hard <sha>`。
> - Debug APK：41.92 MB，2026-12-30 11:27:19（R55 verticalScroll 编辑器，已安装 360ebfc6 / M098FE 11:27:51，用户真机确认快速滑动流畅）；Release（R55/fork.3）：`app-release-unsigned.apk` 5.96 MB，本机 debug key 签名 `app-release-local-signed.apk` 5.98 MB（2026-12-30 12:18:35，证书 SHA-256 `92e6231a…fca17c`），Fork Release `v2.6.204-fork.3` 资产；设备 M098FE（Android 17 / SDK 37）。
> - 单测：1532 项，仅既有 JDK 25 环境用例 `UpdateNetworkTest.manifestReadsRedirectedBodyAndRejectsHttpErrorsAndOversizedPayloads` 失败，5 跳过。
> - 统一补丁与留档脚本：`docs/reapply/custom-modifications.patch`、`apply-custom-modifications.ps1`、`regenerate-patch.ps1`、`verify-patch.ps1`、`build-release.ps1`；本次已重新生成并验证。

---

## 1. 改动总览

| 编号 | 需求 | 改动摘要 |
|---|---|---|
| R1 | 新增「规则创建器」：自定义规则全新创建流程 | 入口按钮 → 规则创建页（规则描述 / 规则配置 / 最终操作）；快照瀑布流选择；元素/范围/坐标点选；多元素规则 AND；编译为原生 GKD 规则执行 |
| R2 | 默认名称「自定义规则N」；内容不全可保存但不能启动 | 默认命名 + 独立草稿存储 `custom_rule_drafts.json`；草稿无启用开关；补全后转为原生规则才可执行 |
| R3 | 元素层级点选与原生快照点选粒度不一致，小内容点不到 | 新增 `SnapshotHitPicker`：收集点击点全部可见命中按面积从小到大排序，上一层/下一层在候选集内切换 |
| R4 | 开启快照学习有 Toast，移除 | `RulesPage` 成功开启快照学习不再弹 Toast，仅保留失败/门禁提示 |
| R5 | 快照学习完成后不自动进入快照点选界面；给完成提示并回到应用 | `DirectMarkOverlay` 保存成功后 Toast「快照已保存」并拉回 `MainActivity`（不带 `open_learning_snapshot`） |
| R6 | 抓完快照切回应用时最新快照呼吸点亮 3 秒标识最新（仅快照切回触发） | 一次性信号 `LearningSnapshotStore.pendingHighlight`（Intent `highlight_snapshot` 兜底）；列表播放 3 秒柔光泛光 +「最新」徽标；其它返回/进入不闪烁 |
| R7 | 去除「此安装包不是官方发布，跳过功能已停用」校验提示 | 移除 `SkipService` 官方签名闸门与 `signatureRejected` 状态；自签名构建可正常运行 |
| R8 | 保存修改后移除「规则已生效」提示 | 规则创建页保存生效不再弹 `Store.CONFIRMED_RULE_MESSAGE`；仅保存为草稿时保留提示 |
| R9 | 每个自定义规则可开启命中 Toast 提示当前规则名称 | 规则描述新增「命中时 Toast 提示」开关 → `CustomRuleSpec.toastOnMatch` → `_sheepskip.toastOnMatch` → `Rule.toastOnMatch`；成功执行回调里 Toast 显示 `rule.note`（无障碍/自动化两条路径） |
| R10 | 增加第三种点击方式「元素中心点击」：元素中心点计算 + 触摸中心点，解决部分元素不响应点击事件 | 新增 `ActionType.CENTER_CLICK("元素中心点击")`；设置目标同元素点击；编译为 `action = "clickCenter"` 且不写 `position` → 原生按命中节点矩形计算中心点，走 `ClickCenter` 触摸（自动/手势/特权输入）而非 `ACTION_CLICK` |
| R11 | 编辑自定义规则最底部新增「规则快捷测试」：瀑布流多选快照，校验不同场景下每个元素的识别准确度，不执行最终操作 | 新 `RuleQuickTest` 用 GKD 选择器引擎在快照节点树上逐条求值元素条件；`SnapshotMultiPickerDialog` 多选快照；`RuleTestResultDialog` 按快照展示每个元素的通过/未通过与命中节点数；全程只读，不点击/不触摸 |
| R12 | 编辑自定义规则点击保存后不退出页面，点击左上角返回才退出 | 保存成功不调用退出回调；通过 `onPersisted(pkg, ruleId, draftId)` 同步编辑身份（新建完整规则→编辑该规则；新建草稿→编辑该草稿；草稿补全→编辑新规则；规则改不完整→编辑草稿）；`CustomRuleSaveOutcome.spec` 回填规范化规格；仅返回时离开 |
| R13 | 每条元素规则的匹配条件文本框增加显示与编辑功能 | 新增 `ElementRule.selectorOverride` 与 `ElementSelectorBuilder.effectiveSelector`；`ElementRuleCard` 显示可编辑的 OutlinedTextField「匹配条件（GKD 选择器，可编辑）」，手动编辑覆盖自动生成结果并可「恢复自动」；切换匹配方式/比较/数值/范围时恢复自动；校验、编译、快捷测试统一使用生效选择器 |
| R14 | 执行动作与原版统一对齐（点击/节点点击/坐标点击/长按/节点长按/坐标长按/返回/滑动） | `ActionType` 重排为原版 8 动作 + 旧版兼容 `SCREEN_CLICK`；用 `@SerialName` 兼容旧枚举值；编译到原生 `click/clickNode/clickCenter/longClick/longClickNode/longClickCenter/back/swipe`；滑动补齐方向（上/下/左/右）与时长 50–2000ms；触摸方式仅在点击类动作显示；旧版固定屏幕坐标点击仅保留兼容不进入新选项 |
| R15 | 最终动作语义调整：点击/长按改为自定义坐标位置；中心点点击/中心点长按独立命名；滑动改为拖线选两点并记录方向 | `ActionType`：`CLICK`=快照自选坐标点击（根锚点+position 比例）、`LONG_CLICK`=自选坐标长按、`CLICK_CENTER("中心点点击")`、`LONG_CLICK_CENTER("中心点长按")`、`CLICK_NODE`/`LONG_CLICK_NODE` 走目标元素节点事件、`SWIPE` 在快照上拖线记录 `swipeStart/swipeEnd` 归一化两点与 `swipeDirection`、`BACK`；旧 `ELEMENT_CLICK/COORDINATE_CLICK/CENTER_CLICK` 序列化名兼容 |
| R16 | 快照选点生成的 GKD 选择器增强：类名回退（如 ImageView）或同标识不唯一时加入框体尺寸与目标层级，仍冲突再补 index/位置 | `ElementSelectorBuilder.identity(node,pkg,tree)`：仅类名或重复标识时追加 `[width=W && height=H][depth=D]`；仍重复追加 `[index=I]`；再重复追加 `[left=L && top=T]`；强且唯一标识不追加；快照页传整棵树节点 |
| R17 | 修复草稿补全保存后误报「未找到该草稿，可能已被删除」 | 新增 `RuleCreatorHandoff` 短时交接缓存：Store 在删除草稿前登记 `draftId → 新规则`；草稿分支发现草稿已消失但存在该映射时自动 `onPersisted(savedRule.pkg, savedRule.id, null)` 切到新规则（显示「正在打开已保存的规则…」）；规则分支查不到时先用交接缓存兜底并触发一次重载重试，仍缺失才报「未找到这条规则」 |
| R18 | 从编辑自定义规则页返回应回到「应用下的规则」页而不是自定义名单根页 | `CustomRulesPage` 选中包状态提升到 `MainActivity.customListPkg`（`rememberSaveable`），通过 `selectedPkg/onSelectPkg` 受控；进入规则创建页时保留该状态，返回后 `CustomRulesPage` 恢复到该应用的规则列表页 |
| R19 | 「我确认按应用范围匹配」勾选保存后重新进入仍应保持勾选 | `CustomRuleSpec` 新增持久化字段 `scopeConfirmed: Boolean = false`；勾选框读写 `spec.scopeConfirmed`；`CustomRuleSpecs.validate` 直接校验该字段（不再由 Store 单独传参）；更换匹配窗口快照时重置为 `false`；草稿/规则元数据随规格往返保留 |
| R20 | 自定义名单增加导入/导出：可导出全部或勾选应用的自定义规则为配置文件，并可再次导入 | 自定义名单顶部新增「导入」「导出」按钮；导出弹窗按应用勾选（默认全选）→ SAF 创建 `.json` 文件，内容为 GKD 兼容订阅文档（`CustomRuleTransfer.buildExport` → `GkdRuleDocument.fromModels(id=2026122901, name="羊跳跳自定义规则")`，保留 `_sheepskip.builder` 等元数据）；导入用 SAF 选文件 → `RuleBackup.readDocument` + `parseBackup`（兼容 GKD 原生订阅、羊跳跳备份、李跳跳规则库、JSON5/TXT）→ 转出 `nativeRulesText` → `Store.importNativeRules` 按应用/分组 key 合并（同 key 同名组整体替换，不影响草稿与设置）→ 重载仓库与 `AppState` 规则并 `AutomationRuntime.reloadCurrentRules()` |
| R21 | 匹配方式新增「模糊文本」：输入关键字后自动生成文本包含匹配条件 | `MatchMode.FUZZY_TEXT("模糊文本")`；`ElementRule.keyword`（最长 50 字，持久化）；`ElementSelectorBuilder.selectorFor` 生成 `[text*="关键字"]`（转义 `\` 与 `"`、压缩空白）；校验关键字非空；元素规则卡显示「模糊匹配关键字」输入框；切换到该模式自动用元素文本/描述预填关键字；手动编辑匹配条件仍优先 |
| R22 | 修复快照未识别 Activity（如 `com.luna.music` 首页 `com.luna.biz.main.main.MainActivity`），导致自定义规则缺页面限定 | `SkipService` 传给快照页面提示的活动类判定与运行时一致（清单内 Activity 或 `WindowPageClass.isPage(..., declared=false)` 的插件页/代理页）；`RuleEngine.markedActivity` 在 confirm/hint/snapshotActivity 都取不到时，用引擎已确认的 `currentActivity`（同包且目标窗口聚焦）兜底；快照保存后 `tree.activityId` 非空，编译规则带 `activityIds` |
| R23 | 规则创建器支持手动填写 Activity，且可填写多个 | `CustomRuleSpec` 新增持久化字段 `activityIds: List<String> = emptyList()`；规则描述区新增多行输入框「Activity（可手动填写多个，每行一个）」：按换行/逗号/分号分隔去重，支持「填入」快照识别的页面；手填列表非空时覆盖快照 `activityId`，为空时回退快照识别页面；`CustomRuleCompiler` 输出 `activityIds` 数组；`CustomRuleSpecs.effectiveActivityIds` 统一供校验（是否需应用范围确认）与编译使用；切换应用重置手填列表 |
| R24 | 快照悬浮窗改为长方形，内部实时显示当前读取到的页面 Activity 文本，仍点击进行快照 | `DirectMarkOverlay` 学习模式下未定格时的悬浮按钮由 56dp 圆形改为约 252×68dp 的圆角矩形悬浮条（`rectSurface` 自绘背景），第一行「快照 · 点击抓取」，第二行「当前页：<Activity>」每 300ms 从 `RuleEngine.displayActivity()` 刷新，未识别时显示「识别中…」；点击仍调用 `capture()`，长按停止，支持拖动并沿用 `snapshot` 位置记忆 |
| R25 | 订阅更新每个来源最多等待 10 秒，无响应直接跳过；多源并发获取下载 | 新增 OkHttp `ruleClient`（connect/read/write/callTimeout 均为 10s，跟随 http/https 重定向，不自动重试）与 `UpdateNetwork.concurrently`（守护线程池并发 + 统一 10s 截止）；主订阅主/备链接并发拉取并按主→备优先级提交第一个有效结果；辅助源主链接与镜像并发下载（生产 wrapper 传 `concurrent=true`，注入式单测默认串行保持原语义）；前台版本探测两地址并发；失败原因逐源列出，超时项标记「5秒无响应，已跳过」 |
| R26 | 修复矩形快照悬浮窗一直显示「当前页：识别中…」 | 根因：设备上 `GkdExecutionHost.READY_FOR_DEVICE=true`，`RuleEngine.onWindowStateChanged` 首行即 return，`RuleEngine.currentActivity` 永不更新。改为 `SkipService` 无障碍窗口状态分支记录 `displayPageActivity`（`verifiedActivity` 结果，保留上次有效页面；切到新包且无类名时清空），`RuleEngine.displayActivity()` 优先读它，其次 `snapshotHint.current()?.activity`，最后旧 `currentActivity` |
| R27 | 快照点选时在顶部显示当前 Activity | `SnapshotPickViewer` 顶栏下方新增 `Activity：<快照页面或未识别>` 文本（调整顶部 padding 不再叠加）；`DirectMarkOverlay.showMarker` 定格遮罩在 `onDraw` 顶部绘制 34dp 条，显示 `tree.activityId`（无则 `displayActivity()`，再无则「未识别」，超宽 MIDDLE 省略） |
| R28 | 在「修改订阅源」页面显示上次更新成功/失败结果 | `ForegroundUpdateChecks` 新增 `LastUpdate(ok, message, at)`、`mainLastUpdate` StateFlow 及 `rememberMainUpdate`/`lastMainUpdate`（SharedPreferences `main_last_ok/message/at` 持久化）；`updateSource("main")` 成功/失败/异常时写入；`SourcesPage` 主订阅行显示「上次更新成功/失败 · MM-dd HH:mm」+消息（同步中显示「主订阅同步中…」，无记录时回退版本提示/保存提示/默认文案）；辅助源行显示「上次更新成功/失败 · 时间 · 状态」失败 error 色、最多 3 行 |
| R29 | 订阅超时改 10 秒；Activity 立即读取增强；快照点选页顶部显示 Activity；模糊文本按原身份字段选择 desc/text | `UpdateNetwork.RULE_TIMEOUT_MS = 10_000L`（含 OkHttp callTimeout）；`SkipService.resolveWindowActivity()` 读取 focused/active 应用窗口 title + 根包名归属并缓存（事件分支与 `RuleEngine.displayActivity/markedActivity` 兜底，无需切 App）；`SavedLearningControls` 「快照选点」顶部新增 Activity 文本；`ElementSelectorBuilder.selectorFor` 的 `FUZZY_TEXT` 不再拼接原精确 vid/id/desc/text 条件，desc 身份生成 `[visibleToUser=true][desc*="关键词"]`、text 身份生成 `[visibleToUser=true][text*="关键词"]` |
| R30 | 宽度判断不再把高度作为自动条件；高度判断保留固定宽度 + 动态高度参数；悬浮层不再导致 Activity 识别失败 | `ElementSelectorBuilder.selectorFor`：WIDTH 输出 `语义标识+visibleToUser+[width op value]`（去掉固定宽高/层级等 auto 几何块）；HEIGHT 输出 `语义标识+visibleToUser+[width=W][height op value]`；`SkipService` 窗口状态事件忽略本应用/系统UI/输入法对 `displayPageActivity` 的覆盖；`resolveWindowActivity()` 在窗口标题非 Activity 时回退该聚焦/活动窗口所属包 `lastRealActivity`（改用 ConcurrentHashMap）；`RuleEngine.displayActivity()` 优先实时窗口栈解析再回退缓存 |
| R31 | 核心跳过引擎在悬浮层存在时不再被窗口事件干扰 | `GkdExecutionHost.event` 对 `TYPE_WINDOW_STATE_CHANGED` 忽略本应用包及 `windowId` 属于非 `TYPE_APPLICATION` 窗口（辅助功能悬浮条/系统/输入法窗口等）的事件，避免 `input.windowState` 把当前窗口或前台切到悬浮层并 `invalidatePage()`；`SkipService` 传给 `enqueueNativeEvent` 的 activity lambda 在类名不是页面时追加 `resolveWindowActivity(pkg)?.second` 兜底，使悬浮层/弹窗窗口事件仍携带真实前台 Activity，规则按 activityIds 继续匹配 |
| R32 | 快照瀑布流改成分页懒加载：首屏 6 张，滑到底部再加载后续 | `LearningSnapshotStore.savedTimes()` 只按文件名解析时间戳（不读节点树）；新增 `SnapshotPager`（每页 6 张，按游标逐页 `archive.load` 并按应用过滤、跳过损坏/录制快照）；`SnapshotPickerDialog` 与 `SnapshotMultiPickerDialog` 改用 `LazyVerticalStaggeredGrid` state + `derivedStateOf` 检测滚动接近底部自动加载，并有「加载更多」footer；不再调用 `archive.list()` + 全量 `load()` 双重解析全部快照 |
| R33 | 悬浮层/最近任务返回/底部弹窗（DesignLabMorePanelBottomSheetDialog）场景的 Activity 实时识别 + Shizuku 特权探测 | `WINDOWS_CHANGED` 分支同步刷新显示缓存；`resolveWindowActivity` 标题结果写回 `lastRealActivity`、`rememberDisplayActivity` 同步记录；接受跨包的 `Dialog/Fragment/Activity` 页面类（`DesignLabMorePanelBottomSheetDialog`、`AnimatedCommercialSheetDialog`）用于显示与核心引擎 activity，保留包内 `.dialog.` 噪声过滤；新增 `priv/TopActivityProbe`：经 Shizuku/root/ADB 通道执行 `dumpsys window`（`mCurrentFocus/mFocusedApp`）+ `dumpsys activity activities`（`topResumedActivity`），后台节流解析并缓存聚焦窗口类与顶层 Activity，`resolveWindowActivity()` 优先使用 |
| R34 | 主引擎（GkdExecutionHost）也接入 Shizuku/root/ADB 特权页面同步 | 新增 `ForegroundWindowTracker.updateCurrentActivity(appId, activity)`（只修正当前已选窗口的 activity，不新建窗口归属）；`GkdExecutionInput.externalActivity(appId, activity, policy)`（仅接受当前前台/挂起包、更新当前窗口 activity、触发前台观察与 `confirmationBoundary` 更新）；`GkdExecutionHost.confirmPrivilegedPage(pkg, activity)`（不在暂停/无目录时生效，变化时诊断 `native.activity privileged_page` 并 `confirmForeground()` 重新根确认）；`RuleEngine.applyPrivilegedActivity`；`SkipService` 特权探测线程在缓存/显示更新后通过 `engine.post` 调用主引擎同步 |
| R35 | 修正主引擎特权同步：主引擎使用真实顶层 Activity（topResumedActivity），显示仍用聚焦窗口类；修复探测结果被事件时间戳误丢弃 | `SkipService.requestPrivilegedActivityProbe()` 分别缓存 `privilegedPage`（显示：聚焦窗口类优先）与 `privilegedResumed`（主引擎：`topResumedActivity`，无则仅接受 Activity/Fragment 结尾的 focused 类）；`applyPrivilegedActivity` 只传 resumed Activity，避免悬浮层/底部弹窗的 Dialog 类覆盖主引擎 `topActivity` 导致限定 MainActivity 的订阅规则失配；`enqueueNativeEvent` activity lambda 增加 `freshPrivilegedResumed(pkg)` 优先兜底；探测结果不再因同包普通事件更新 `displayPageAt` 而被丢弃，仅在探测期间已切到其他应用（`displayPagePkg != top.pkg`）时丢弃旧包结果 |
| R36 | 撤回 R34/R35 的主引擎特权同步，恢复到 R33 成功版本（悬浮层聚焦窗口类识别正常） | 删除 `RuleEngine.applyPrivilegedActivity`、`GkdExecutionHost.confirmPrivilegedPage`、`GkdExecutionInput.externalActivity`、`ForegroundWindowTracker.updateCurrentActivity`、`SkipService.freshPrivilegedResumed/privilegedResumed` 及对应单测；`SkipService` 探测线程恢复 `now >= displayPageAt` 条件且不再向主引擎推特权结果；`enqueueNativeEvent` activity lambda 恢复 `displayEventPage(pkg, cls) ?: resolveWindowActivity(pkg)?.second`（悬浮层 Dialog 类在显示与主引擎事件 Activity 中重新生效）。R34/R35 仅作为历史记录保留 |
| R37 | 悬浮层识别再次修复：保留 R33 解析路径，修正特权探测结果被同包/系统事件误丢弃 | `SkipService.requestPrivilegedActivityProbe()` 的接受条件由 `now >= displayPageAt` 改为 `!switchedAway`：只有探测期间确实切到另一个真实应用（显示包不是本应用、systemui、桌面 home 包）才丢弃；本应用悬浮条/系统 UI/桌面事件刷新缓存不再丢弃更准确的聚焦窗口类结果；新增 `homePackageName` 缓存。同时建立本地 git 分支与检查点提交 |
| R38 | 悬浮层识别继续增强：从 `dumpsys activity top` 的 Active fragments 提取 DialogFragment/BottomSheetDialog 类 | `TopActivityProbe` 命令追加 `dumpsys activity top | grep -E 'Active fragments\|FragmentRecord\|Dialog\|BottomSheet' | head -n 30`；新增 `fragmentDialogClass(raw)` 提取非框架、以 `Dialog`/`BottomSheetDialog` 结尾的完整类名；`parse()` 中 focusedClass 若已是 Dialog 类优先，否则 fragment 提取到的 Dialog 类覆盖 `mCurrentFocus` 仍显示宿主 Activity 的情况；显示继续优先聚焦/弹窗类，主引擎事件 lambda 恢复 R33 顺序。新增单测覆盖焦点显示 MainActivity 时从 `Active fragments` 识别 `DesignLabMorePanelBottomSheetDialog` |
| R39 | 修复 R38 后识别变慢与弹窗类取不到：快/慢探测分离 | `TopActivityProbe` 拆为 FAST_COMMAND（`dumpsys window` 的 mCurrentFocus/mFocusedApp + `dumpsys activity activities` 的 topResumedActivity，1.2 秒超时，500ms 节流）与独立后台 FRAGMENT_COMMAND（`dumpsys activity top | grep Active fragments|FragmentRecord`，1.5 秒最多一次、2.5 秒超时、4 秒缓存，线程 `sheepskip-fragment-probe`）；`currentFragmentDialog()` 提供缓存的 Dialog/BottomSheetDialog 类；`SkipService` 探测线程只把快通道结果作为本次返回，同时后台刷新 fragment 缓存；聚焦类优先顺序：mCurrentFocus 已是 Dialog → 缓存的 Active fragments Dialog 类 → mCurrentFocus 宿主 Activity；不再让 `dumpsys activity top` 阻塞高频探测 |
| R40 | 回到 R33 成功版本的单快通道探测，并让特权探测优先使用 Shizuku 而非 ADB | 从本地 git 6122177 恢复 R33 版 `TopActivityProbe`（仅 `dumpsys window` 的 mCurrentFocus/mFocusedApp + `dumpsys activity activities` 的 topResumedActivity，1.5 秒超时，无 `dumpsys activity top` 慢通道）；`SkipService` 探测线程恢复 R33 块（`now >= displayPageAt` 条件，无 fragment 缓存/无主引擎同步）；`TopActivityProbe.query` 通道选择：若 `Privilege.shizukuReady()` 为真则固定用 `Channel.SHIZUKU`，否则 `Privilege.detect(context)`，避免有 Shizuku 权限时被较慢的 ADB 通道抢先导致超时/变慢 |
| R41 | 悬浮层/底部弹窗识别改回纯无障碍主路径（不依赖 Shizuku/ADB/root），显示不再被窗口栈标题遮住 | 依据 AOSP `Dialog.dispatchPopulateAccessibilityEvent` 会把事件 className 设为 Dialog 真实子类名：`RuleEngine.displayActivity()` 改为优先 `SkipService.newestResolvedActivity()`（无障碍事件解析页 vs 特权探测结果取较新者，且同包事件已确认 Dialog 时不被较粗的宿主 Activity 覆盖），窗口栈标题降为兜底；`displayEventPage` 接受宿主包内的 `...Dialog` 子类；`acceptableTitle` 不再按 `.dialog.` 过滤 Dialog 类；切到无类名的新应用时清空旧应用残留显示；`TopActivityProbe.query` 恢复 `Privilege.detect(context)` 通道顺序，不再假设 Shizuku |
| R42 | **真机取证后的根因修复**：悬浮层/底部弹窗类名直接取无障碍事件 className，移除高频 dumpsys 特权探测 | 真机（M098FE / Android 17）logcat 实测：弹窗事件 `t=32( TYPE_WINDOW_STATE_CHANGED) pkg=com.luna.music cls=com.luna.common...DesignLabMorePanelBottomSheetDialog`，而 dumpsys 的 mCurrentFocus/topResumedActivity/两个窗口标题全是宿主 MainActivity。根因：`READY_FOR_DEVICE` 分支对窗口事件 `enqueueNativeEvent` 后直接 return，R33 放在 `when(eventType)` 里的显示缓存刷新永远不执行。修复：`dispatchAccessibilityEvent` 在提前返回之前对 `TYPE_WINDOW_STATE_CHANGED` 调用 `recordDisplayFromEvent(evPkg, className)`；删除 `requestPrivilegedActivityProbe()` 与 `privilegedPage*` 字段及调用；`newestResolvedActivity()` 只返回事件缓存；`resolveWindowActivity()` 纯无障碍兜底并优先事件确认的 Dialog；新增 `ActivityDialogDisplayRegressionTest` 5 项 + 复盘文档 `docs/POSTMORTEM_ACTIVITY_DIALOG.md`。真机关闭特权实测通过 |
| R43 | 自定义规则命中提示 Toast 统一成主程序跳过提示的小气泡 | 根因：主程序跳过提示走 `SkipFeedbackOverlay`（TYPE_ACCESSIBILITY_OVERLAY 自绘小气泡，宽 WRAP_CONTENT + 14sp），自定义规则命中提示走系统 `Toast.makeText(... LENGTH_SHORT)`，在 HyperOS/Android 17 上是系统大号 Toast。修复：`SkipService.showCustomRuleToast(text)` 复用 `skipFeedback.show(text, null)`；`RuleEngine` toastOnMatch 改调 `service.showCustomRuleToast(text)`；`AutomationRuntime` 在 `main.post` 中调用 `PureCompanionController.showSkipFeedback(text, null)`（同伴服务不可用才回退系统 Toast）；新增 `SkipFeedbackOverlayTest.customRuleHitToastReusesTheSameSmallFeedbackBubble` |
| R44 | 自定义名单内增加「添加自定义规则」入口 | 自定义名单根页（APP 列表）与进入某个应用后的规则列表页顶部各加一个 `CustomRuleAddButton("添加自定义规则")`；`CustomRulesPage` 新增 `onCreateRule(pkg, appName)`；`RuleCreatorPage` 新增 `newPkg/newAppName` 参数，新建分支据此预填所属应用；`MainActivity` 增加 `ruleCreatorNewPkg/ruleCreatorNewApp` 状态并在返回/编辑/新建入口重置，将当前应用上下文传入创建页。新增 `CustomRulesAddEntryTest` 2 项 |
| R45 | 元素规则卡加号换新快照并差异对比应用、目标元素定位规则可编辑、创建器步骤重新分组 | ① `ElementRuleCard` 删除按钮左侧新增加号按钮：打开 `SnapshotPickerDialog`（按规则应用过滤）→ 按去掉几何约束的语义身份在新快照里自动找同一元素，唯一命中直接生成新规则，多个/缺失则进入 `SnapshotPickViewer` 点选 → `ElementRuleSelectorDiff` 比对新旧选择器，弹窗展示当前规则/新快照规则/不一致项（如 `height=88 与 height=33 不一致，可能是变化值`、`top=1229 与 top=1455 不一致，可能是变化值`）/去除变化值后的建议规则，取消或确定应用；② `FinalAction` 新增 `targetSelectorOverride`，元素目标动作显示「目标元素定位规则（GKD 选择器，可编辑）」文本框与恢复自动，编译/校验使用 `CustomRuleSpecs.effectiveTargetSelector`；③ 创建页步骤重组为 ① 规则描述、② 匹配窗口与命中提示（匹配窗口、Activity、命中 Toast、范围确认）、③ 规则配置、④ 最终操作。新增 `ElementRuleSelectorDiffTest` 4 项、`TargetSelectorOverrideTest` 2 项 |
| R46 | 修复编辑自定义规则界面上下滑动卡顿 | ① 元素规则卡从单个 `item { LSCard { Column(...所有 ElementRuleCard...) } }` 拆成独立 `itemsIndexed(spec.elements, key = { _, item -> item.id })` 懒加载条目，回调按 `id` 更新元素，不再一次性组合/测量全部卡片；② `CollapsingTitle` 新增 `enableBlur`、`SubpageHeader` 新增 `glassBlur`，规则创建/编辑页传 `glassBlur = false`，关闭滚动时每帧对复杂表单内容的重模糊与 hazeSource 采集（标题退回实底渐隐，其它页面保持毛玻璃）；新增 `RuleCreatorScrollPerformanceTest` 2 项 |
| R47 | 发布版构建、文档与留档脚本同步 | 完成 `:app:assembleRelease`（R8 后 `app-release-unsigned.apk` 5.96 MB，19:24:44）并用本机 debug keystore 对齐签名 `app-release-local-signed.apk` 5.98 MB（19:25:09，SHA-256 `92e6231a…fca17c`，已 adb 安装 M098FE）；重写 `docs/CUSTOM_RULE_BUILDER.md` 覆盖四步分组/加号差异应用/目标定位规则/提示气泡/滚动优化；重写 `docs/MODIFICATIONS.md` 第 4–7 节（最新文件清单、构建/测试/发布版签名说明、限制与重打要点）；新增 `docs/reapply/regenerate-patch.ps1`、`verify-patch.ps1`、`apply-custom-modifications.ps1`、`build-release.ps1` 并重新生成/验证统一补丁；单测 1528 项（1 既有 JDK 25 环境失败） |
| R48 | 同步个人 Fork 并发布首版 Release | README 新增「分支来源与差异优化（Fork 说明）」与 Fork 更新日志；推送代码到 `https://github.com/Ghd-0802/SheepSkip`；构建并发布首版 Release `v2.6.204-fork.1`（APK + 统一补丁资产） |
| R49 | 修正元素规则卡层级：回到第③步「规则配置」卡片内部 | R46 把元素规则拆成独立 `itemsIndexed` Lazy item 后视觉上跑到了第③步卡片外部；现恢复为单个 `item { LSCard { 标题 + 添加按钮 + Column(全部 ElementRuleCard) } }`，每张卡片 `key(rule.id)` 稳定复用并按 id 更新；保留 `glassBlur = false` 关闭编辑页标题逐帧毛玻璃的性能优化；更新 `RuleCreatorScrollPerformanceTest` 断言层级关系；README 差异表/更新日志与文档同步，Fork 发布 `v2.6.204-fork.2` |
| R50 | 最终操作新增「偏移点击」：快照两步选元素 + 点坐标，按元素中心与宽高计算偏移百分比，执行时取元素中心并点击偏移位置 | 新增 `ActionType.OFFSET_CLICK("偏移点击")` 与 `FinalAction.offsetXPercent/offsetYPercent`、`OffsetClickMath.offsetPercent`（快照点坐标 − 元素中心像素 ÷ 元素宽/高 × 100%）；创建页两步选点（`ViewerRequest.OffsetElement` 选元素 → `OffsetPoint` 同快照点坐标，点选时实时计算并保存偏移百分比，摘要展示 `目标 + X/Y 偏移%`）；编译为原生 `clickCenter` + `position.left = "width * (0.5 + ox/100)"`、`top = "height * (0.5 + oy/100)"`，运行时由 GKD `RulePositionCompilation` 按命中元素当前 `bounds` 计算；目标定位规则文本框、触摸方式/点击时长继续适用；校验缺元素/缺偏移/定位规则为空；新增 `OffsetClickTest` 3 项。按要求仅本地修改，未提交/推送 GitHub |
| R51 | 规则编辑页上下滑动又卡顿：第③步按连续卡片分段懒加载 | 根因：R49 为把元素规则放回「③ 规则配置」卡片内部，改回单 `item { LSCard { Column(全部 ElementRuleCard) } }`，所有卡片一次性组合/测量导致滚动卡顿。修复：新增 `StepThreeCardSegment(first,last)` 自绘每一段卡片背景/圆角/描边（首段圆角、中间段只描左右边、末段圆角，拼接成一张连续卡片）；`LazyColumn` 改为 `Arrangement.Top` + 各卡片/分段手动底部间距（16dp）；第③步头部分段 `item(key="creator-step3-header")` + 元素规则 `itemsIndexed(spec.elements, key="creator-step3-el:id")` 独立分段，每段内部 `key(rule.id)`；视觉上仍是一张「③ 规则配置」卡片内部，但只组合/测量可见卡片；保留 `glassBlur=false`；更新 `RuleCreatorScrollPerformanceTest` 断言；Debug 41.93 MB（09:35:39），全量 1531 项仅既有 JDK 25 失败。仅本地修改，未推送 GitHub |
| R52 | 编辑页滑动仍卡顿：削减每帧绘制/图层合成开销 | 诊断：仅把元素拆成 Lazy item 仍未解决，说明瓶颈在可视内容每帧 UI 线程绘制记录/图层合成而非仅测量。修复：① `RuleCreatorPage` 不再使用 `LSCard`（其 `clip` 圆角会为每张卡创建裁剪层 + 半透明 `glassFill` 合成），新增编辑页专用 `EditorCard`：实色 `c.card` + `drawWithCache` 缓存 Path 后 `onDrawBehind` 绘制圆角底与 `glassBorder` 描边，无 RenderEffect/裁剪层；② `StepThreeCardSegment` 改为 `drawWithCache` 缓存分段 Path（不再每帧 new Path/RoundRect），卡面改实色；③ `ElementRuleCard` 去掉内层 `Modifier.clip`，底色 `choicePillBg.copy(alpha=.55).compositeOver(c.card)` 预合成为不透明 `cardBg`；空态块、高级参数行同步去掉多余 clip；新增测试断言（`RuleCreatorScrollPerformanceTest` 3/3）。Debug 41.93 MB（10:00:38）；全量 1532 项仅既有 JDK 25 失败。仅本地提交，未推送 GitHub |
| R53 | 编辑页卡顿根因确认：恢复每卡/每段的硬件 GraphicsLayer 缓存（撤回 R52 去层改动） | 真机对比：R46 流畅版本的元素规则是独立 `LSCard`，每个卡片带 `Modifier.clip(RoundedCornerShape)` → 独立 GraphicsLayer/RenderNode 缓存；滚动时只移动/复用已录制层，UI 线程无需重放内容。R49 合成单卡后丢失分段层与懒加载 → 卡；R51 恢复分段懒加载+clip 层；R52 误删 `clip` 改为无层 `EditorCard/drawWithCache`，导致可视表单每帧重新录制到根节点 → 仍卡。修复：`RuleCreatorPage.kt`/`RuleCreatorElements.kt` 回到 R51 实现（a7a6c58）：LSCard（带 clip 层）+ StepThreeCardSegment（`.clip(shape)` 独立层）+ `itemsIndexed` 懒加载；测试改为断言每卡/分段保留 `clip(shape)`。Debug 41.93 MB（10:54:50），已安装 10:55:25；1532 项仅既有 JDK 25 失败。仅本地提交，未推送 GitHub |
| R54 | 快速滑动仍掉帧：保留外层层缓存的同时去掉内层嵌套 clip 与子页 Haze 源 | 依据 R53 安装后的真机 `framestats`：稳态帧 UI 阶段约 3.9ms、整帧 8–10ms（设备 165Hz/6.06ms 帧间隔），每次快速滑动的帧都略超预算并偶发 20–80ms 尖峰；瓶颈为根层 UI 录制/合成及子页面未消费的 contentHaze 采集。修复：① 保留 `LSCard` / `StepThreeCardSegment` 的外层 `.clip(shape)` GraphicsLayer，去除 `ElementRuleCard` 内层 `.clip(RoundedCornerShape(16.dp))` 与点击行 clip，内卡底色用 `choicePillBg.copy(.55).compositeOver(c.card)` 预合成不透明色；② 第③步空态块/高级参数行同步去内层 clip；③ `MainActivity` 仅在 `mainPage` 时给内容挂 `compatHazeSource(contentHaze)`，子页面（规则编辑页）不再挂载无消费者的 hazeSource 节点；测试更新断言外层层缓存保留且内层无嵌套 clip。Debug 41.93 MB（11:19:07），已安装 11:19:42；1532 项仅既有 JDK 25 失败。仅本地提交，未推送 GitHub |
| R55 | 快速滑动仍掉帧：编辑器改用 verticalScroll 固定布局，根治 LazyColumn 逐帧重测量/重组 | 根因：编辑页只有 4 个重型表单区块，却用 LazyColumn；快速滑动时可见 Lazy item 仍被重新测量/组合，165Hz（6.06ms 帧间隔）下每帧都超预算并产生 20–80ms 尖峰。修复：① `RuleCreatorPage` 改用 `Column(Modifier.weight(1f).verticalScroll(scroll))` + `Arrangement.spacedBy(LsSpace.card)` + 原 contentPadding，滚动只改变 ScrollState 的 placement，不触发 item 重新测量/组合；② 第③步「规则配置」与全部 `ElementRuleCard` 放回同一张 `LSCard` 内部（`forEachIndexed` + `key(rule.id)`），层级要求不变；③ 恢复 `ElementRuleCard` 内层 `clip(RoundedCornerShape(16.dp))` 及点击行 clip 的 GraphicsLayer 缓存（R53 实测 legacy jank 15%，优于 R54 去内层 clip 后的 63%）；④ 删除不再使用的 `StepThreeCardSegment` 与 LazyColumn/itemsIndexed；测试更新为断言 verticalScroll 固定布局 + 第③步单卡内元素 + clip 层。Debug 41.92 MB（11:27:19），已安装 11:27:51；1532 项仅既有 JDK 25 失败。仅本地提交，未推送 GitHub | 用户真机确认 11:27 版本快速上下滑动流畅
| R56 | 记录编辑页滚动卡顿的完整解决过程 | 新增 `docs/POSTMORTEM_EDITOR_SCROLL_JANK.md`：现象、真机 gfxinfo/framestats 数据、R49–R54 各失败版本对照、LazyColumn→verticalScroll 根因与 R55 方案、用户真机确认、6 条防复发清单；README 差异表/更新日志与本文档同步，Fork 发布 `v2.6.204-fork.3` |

**未改动**：`UpdateChecker` 对下载更新包的签名校验（提示「安装包签名不符」，与 R7 不是同一处）；手动「打开快照」入口；快照学习/录制主流程；旧自定义规则字段编辑逻辑（仅对 v2 构建规则加了互斥保护）。

---

## 2. 设计与需求方案

### 2.1 规则创建器（R1）

**入口**：规则页 → 自定义规则子页 → 「快照学习」下方新增 `创建自定义规则` 按钮（`RulesPage.kt`）。

**页面（`RuleCreatorPage.kt`）**：全屏子页，三大区块 + 底部保存栏：

1. **规则描述**
   - 名称（必填，≤40 字）、备注（选填，≤200 字）、分类（沿用 `SkipType` 芯片）、次数重置（`activity` 页面切换 / `app` 应用重开 / `match` 重新匹配）。
   - 匹配窗口：从快照瀑布流选择一张快照，锁定 `pkg / appName / activityId / width / height / savedAt / windowId`。未识别 Activity 且未设置匹配时长时，需勾选「我确认按应用范围匹配」。
   - 命中时 Toast 提示：开关（默认关闭）；开启后规则命中并成功执行时弹出 Toast，显示当前规则名称。
2. **规则配置**（标题栏右侧 `+`）
   - 点击 `+`：先要求已选匹配窗口；弹出快照瀑布流弹窗（2 列 `LazyVerticalStaggeredGrid`，截图缩略图，无截图时用节点布局兜底，显示时间/尺寸/控件数）。
   - 点击快照 → 快照展示界面（元素选点模式）：绘制截图 + 节点边框；点击选中；`上一层` / `下一层` 在点击点全部命中候选（按面积从小到大）中切换；显示元素摘要与边界；`确定` 生成元素规则。
   - 元素规则区块（`ElementRuleCard.kt`）：名称默认「元素规则N」（N 取未占用最小序号，可点击编辑，≤20 字）、元素摘要、匹配方式下拉、按模式显示参数、删除。
   - 匹配方式（`MatchMode`）：
     | 模式 | 语义 |
     |---|---|
     | 存在 `EXISTS` | 元素标识在当前窗口树中存在 |
     | 不存在 `NOT_EXISTS` | 元素标识不存在 |
     | 坐标范围判断 `RANGE` | 元素存在，且边界**完整落在**拖拽矩形内（`left>=x1 && top>=y1 && right<=x2 && bottom<=y2`） |
     | 元素高度判断 `HEIGHT` | 大于 / 小于 / 等于输入像素值；默认取快照元素高度 |
     | 元素宽度判断 `WIDTH` | 同上；默认取快照元素宽度 |
     - 坐标范围：切换到该模式且尚无范围时自动打开快照展示界面的范围拖拽模式；像截图一样拖动矩形，实时显示 `x1,y1,x2,y2`，底部 `重新选择` / `确定`；区块内「规则：元素存在，且位于以下范围」「范围：x1,y1,x2,y2」只读展示，可点 `重新选择` 再次拖拽。
   - **匹配条件文本框（R13）**：区块底部新增「匹配条件（GKD 选择器，可编辑）」多行输入框，显示当前生效选择器（自动生成或手动覆盖），可直接编辑；手动编辑后提示「已手动编辑匹配条件；切换匹配方式/参数会恢复自动生成」并出现「恢复自动」；切换匹配方式、比较方式、数值或重新拖拽范围会清除手动覆盖并重新生成。
   - **选择器去重/增强（R16）**：自动生成时若只能回退到类名（如 `[name="android.widget.ImageView"]`）或同标识在快照中不唯一，会追加框体尺寸 `[width=W && height=H]`、目标层级 `[depth=D]` 作为匹配参考；仍无法区分时再追加同级 `[index=I]`，最后追加 `[left=L && top=T]`；有稳定 vid/id/唯一文案/描述时保持精简不变。生成结果直接显示在上面的可编辑文本框中，可再手动调整。
   - 多条元素规则为 **AND** 关系；上限 10 条。
3. **最终操作**
   - **8 种互斥动作**（3 列排列）：点击 / 节点点击 / 中心点点击 / 长按 / 节点长按 / 中心点长按 / 返回 / 滑动。
     - 点击（`CLICK`）：按快照中选定的**自定义位置**点击（快照上点选坐标，归一化后按窗口比例换算，触摸执行；不依赖节点点击事件）。
     - 节点点击（`CLICK_NODE`）：对目标元素直接发送节点 `ACTION_CLICK`（不产生触摸）。
     - 中心点点击（`CLICK_CENTER`）：触摸匹配目标元素当前中心（不发送节点点击事件），按触摸方式（自动/无障碍手势/特权输入）+ 点击时长执行；适合不响应点击事件的控件。
     - 长按（`LONG_CLICK`）：在快照中选定的**自定义坐标位置**长按（触摸约 500ms）。
     - 节点长按（`LONG_CLICK_NODE`）：对目标元素直接发送 `ACTION_LONG_CLICK`。
     - 中心点长按（`LONG_CLICK_CENTER`）：触摸匹配目标元素当前中心长按 500ms。
     - 返回（`BACK`）：系统返回键。
     - 滑动（`SWIPE`）：点击「设置滑动线」进入快照展示界面**拖动划线选择起点与终点**，记录两点归一化坐标与方向（水平/垂直位移绝对值大者决定上滑/下滑/左滑/右滑），设置滑动时长（毫秒，50–2000，默认 300），触发时按两点比例执行滑动。
     - 兼容：旧草稿 `COORDINATE_CLICK`（屏幕点）解码为新 `CLICK`（语义一致）、`CENTER_CLICK` → `CLICK_CENTER`；旧 `ELEMENT_CLICK` → `LEGACY_CLICK("元素点击（旧）")`（可点节点 ACTION_CLICK 否则中心），仅在现有规则为该类型时显示芯片。
     - 触摸方式配置仅在 点击 / 中心点点击 / 旧版元素点击 时显示（长按、滑动、返回不使用触摸路由）。
   - 「设置目标」按钮按动作切换：点击/长按 → 「设置点击位置 / 设置长按位置」，进入快照展示界面点选坐标（不渲染节点边框、十字标记）；节点点击/中心点点击/节点长按/中心点长按 → 「设置目标」进入元素选点（节点边框 + 层级微调）；滑动 → 「设置滑动线」进入拖线选两点；返回不显示目标按钮。摘要分别显示坐标百分比、目标元素或「方向：x滑 · 起点(…) → 终点(…)」。
   - 动作配置（按所选动作显示）：动作延迟（毫秒）、最多次数、动作冷却（毫秒）；滑动额外显示方向（由划线自动得出）与滑动时长；折叠「高级参数」含匹配时长（毫秒）、匹配延迟（毫秒）。
   - 切换动作保留已选目标/坐标/滑动线草稿（切回时恢复显示）。

**编辑已有规则**：自定义名单中点击编辑，若规则元数据带 `_sheepskip.builder` 则进入规则创建页编辑；否则沿用旧弹窗。编辑时不能更换所属应用（快照选择器仅列出该应用快照，Store 再校验）。

### 2.8 页面流转与勾选持久化修复（R17–R19）

- 草稿补全保存：Store 删除草稿并生成规则前，先通过 `RuleCreatorHandoff.remember(saved, fromDraftId = draftId)` 登记映射；即使页面草稿修订号先刷新，草稿分支也能识别「已转为规则」，自动切换到新规则编辑态，不再闪现「未找到该草稿，可能已被删除。」
- 规则分支若暂时读不到刚保存的规则：优先使用 `RuleCreatorHandoff.recent(pkg, id)` 兜底；仍缺失时显示「正在读取规则…」并重载一次本机规则，确认不存在才显示「未找到这条规则，可能已被删除。」
- 返回路径：编辑规则页返回（左上角或系统返回）关闭创建页后，回到进入前的自定义名单层级——若从某应用下的规则页进入，则回到该应用的规则列表（由 `MainActivity.customListPkg` 保留选中包），而不是自定义名单根列表。
- 「我确认按应用范围匹配」：勾选值存入 `CustomRuleSpec.scopeConfirmed`，随完整规则元数据或草稿文件保存；重新进入编辑（规则或草稿）读取规格时复选框保持已勾选；更换匹配窗口快照会重置为未确认。

### 2.9 自定义名单导入导出（R20）

- 入口：自定义名单页 `LazyColumn` 顶部（提示文本之后）新增一行两个按钮「导入」「导出」（`BuilderPillButton`）。列表为空时导出提示「暂无可导出的自定义规则」并 Toast。
- 导出：点击「导出」打开「导出自定义规则」弹窗：顶部「全选（全部应用 · N 条）」复选行，下面按应用名排序列出每个应用（`AppIcon` + 应用名 + 包名 + 规则条数 + 复选框），默认全部应用勾选；确认按钮显示「导出（N 条）」，未勾选时置灰无动作。确认后关闭弹窗并用 SAF `ACTION_CREATE_DOCUMENT` 以 `application/json` 创建默认文件名「羊跳跳-自定义规则-yyyyMMdd-HHmmss.json」，写入 UTF-8 的 GKD 兼容配置；完成后提示「已导出 N 条自定义规则（GKD 兼容配置）」并 Toast。只导出实际规则（`USER` + `LEARNED` 分组，来自 `localDocuments`），草稿不参与导出。
- 导出格式：`GkdRuleDocument.fromModels(selected, id = 2026122901L, name = "羊跳跳自定义规则")` 生成的标准 GKD 订阅文档——`id` / `name` / `version` / `apps[].id` / `apps[].groups[].key, name` / `groups[].rules[]`（含 `matches`、`action`、`position`、`swipeArg`、`actionCd` 等原生字段）以及每条规则的 `_sheepskip` 元数据（`builder` 完整 v2 规格、`id`、`source`、`category`、`type`、`toastOnMatch`、`learnedTap`）。同一文件可被规则创建器继续识别编辑，也可被本应用「导入」或标准 GKD 式导入流程读取。
- 导入：点击「导入」用 SAF `ACTION_OPEN_DOCUMENT`（`type = */*`）选择文件；读取后弹出「导入自定义规则」确认弹窗，显示识别到的来源（如「GKD 规则库」「羊跳跳备份」「李跳跳规则库」）、自学习规则条数、自定义规则条数；存在转换说明或未转换项时展示说明并需勾选「我已了解转换说明，仅导入上述规则」；确认按钮置灰规则：没有可导入规则、解析出错或未确认说明时不可点。确认后调用 `Store.importNativeRules(nativeRulesText)` 合并写入本机 `gkd_local.json`，随后刷新 `repo.reloadLocal()`、`AppState.learnedRules/userRules`、`AutomationRuntime.reloadCurrentRules()`，关闭弹窗并提示「已导入 N 条规则（来源，GKD 兼容配置）」。导入不修改草稿、分类开关与设置。
- 合并语义：`GkdRuleDocument.merge(当前本机文档, 导入文档)` 按应用 `id` 与组 `key` 合并；同 key 同名的组整体替换，未提及的应用/组/规则原样保留。

### 2.10 模糊文本匹配与快照 Activity 识别（R21–R22）

- 规则创建页元素规则的「匹配方式」下拉新增 **模糊文本**：选中后显示「模糊匹配关键字」输入框，输入的关键字随规格保存，并自动生成 GKD 选择器条件 `[text*="关键字"]`（与元素标识拼接在同一节点上，例如 `[vid="btn_close"][visibleToUser=true][text*="明日提示"]`），规则以关键字包含关系触发「元素存在」。
- 关键字最长 50 字；为空时校验给出「请输入模糊匹配关键字」；含 `\`、`"` 或多余空白时自动转义/压缩，保证选择器可被 GKD 引擎解析；手动编辑下方「匹配条件（GKD 选择器，可编辑）」仍优先于自动生成。
- 切换到模糊文本时若关键字为空，自动用元素文本（无文本则描述）预填，可直接改短；再次切换回其他模式不会清空已填关键字。
- 快照 Activity 识别：`SkipService` 事件入口传给 `enqueueNativeEvent` 的类名判定由「清单中声明的 Activity」放宽为与运行时一致（`isDeclaredActivity` 或 `WindowPageClass.isPage(pkg, cls, declared=false)`），插件页、小程序容器、代理 Activity 不再被快照页面提示丢弃；`RuleEngine.markedActivity` 在 confirm / snapshotHint / gkdHost 都取不到时，追加引擎已确认的 `currentActivity`（需 `currentActivityPkg == pkg` 且目标窗口聚焦、页面合法性通过）兜底。快照保存时 `tree.activityId` 记录到真实页面（含跨包类名如 `com.luna.biz.main.main.MainActivity`），编译出的规则带 `activityIds`。
- 已有导出文件里 `activityId: null` 的「关闭明日提示」规则本身可加载、可编译为应用范围匹配（`activityIds` 缺省不拦截）；要让其带上页面限定，需用本版重新拍一次快照。

### 2.11 手动 Activity 列表与矩形快照悬浮窗（R23–R24）

- 规则创建页「① 规则描述」中新增多行输入框 **Activity（可手动填写多个，每行一个）**：
  - 可直接输入一个或多个页面 Activity，按换行、英文/中文逗号、分号自动拆分、去首尾空白并去重（最多 12 个，单个不超过 200 字，名称内不能含空白）；例如首页与弹窗页各写一行：
    - `com.luna.biz.main.main.MainActivity`
    - `com.luna.biz.hybrid.dialog.AnimatedCommercialSheetDialog`
  - 输入框下方显示「当前生效（N 个）：…」；手填列表非空时**覆盖**快照识别的 `activityId`，为空时回退使用快照识别页面；两者都没有时才退回「按应用范围匹配」并需要勾选应用范围确认。
  - 有快照识别页面时显示「快照识别页面：…」与「填入」按钮，可一键把手填列表初始化为该页面再追加；切换所属应用时清空手填列表。
  - 规则保存/草稿元数据持久化 `activityIds` 列表；编排成原生规则时 `activityIds` 写为数组（GKD 兼容），重新编辑时回填输入框。
- 快照学习悬浮窗（未点击快照前）：由圆形按钮改为长方形悬浮条，内部显示两行——「快照 · 点击抓取」和「当前页：<Activity 文本>」；Activity 文本取自引擎最近确认的当前页面（`RuleEngine.currentActivity`，每 300ms 刷新），识别不到显示「当前页：识别中…」。点击悬浮条照旧执行快照抓取（`capture()`），长按停止，按下拖动可移动悬浮条并保存位置。

### 2.12 订阅源 10 秒超时并发与更新结果展示（R25–R28）

- **每个来源 10 秒硬截止（R25）**：所有订阅相关 HTTP（主订阅下载、辅助源下载、版本探测）统一改为 OkHttp：`connectTimeout/readTimeout/writeTimeout/callTimeout = 10s`，不自动重试、跟随 http/https 重定向；`callTimeout` 覆盖 DNS、连接、TLS、响应头与完整 body 读取，超时/非 2xx/非法订阅直接记为该来源失败并跳过，不会再出现 12s/20s × 多个镜像顺序等待的长时间卡住。
- **多源并发下载（R25）**：主订阅的「主链接 + 备用链接」、辅助源（以及版本探测的多个地址）同时发起请求，共用统一 10 秒截止；结果处理仍按候选顺序（主链接→备用/镜像）挑选第一个有效结果，主链接失败才使用备用/镜像并在消息里注明「主链接不可用，已改用备用源」。辅助源的注入式单测接口（5 参 `refreshAux`）保持串行回退语义不变，Android 生产入口 `refreshAux(context, config)` 使用并发模式。手动单源更新仍由 `updateSource` 串行（`_updating` + `subLock`）。
- **悬浮窗 Activity 一直「识别中…」修复（R26）**：设备上 `GkdExecutionHost.READY_FOR_DEVICE = true` 时旧 `RuleEngine.onWindowStateChanged` 直接返回，`currentActivity` 永远为空。现在 `SkipService` 在无障碍 `TYPE_WINDOW_STATE_CHANGED` 分支把 `verifiedActivity(...)` 的结果写入 `displayPageActivity/displayPagePkg`，`RuleEngine.displayActivity()` 按「SkipService 最近事件确认值 → snapshotHint 缓存 → 旧 currentActivity」取值；矩形悬浮条 300ms 轮询随之刷新，切换应用/弹窗事件时能显示当前页面类名。
- **快照点选顶部显示 Activity（R27）**：规则创建器的快照点选界面顶部新增一行 `Activity：<...>`；快照学习点击后冻结画面的点选遮罩在顶部绘制深色条并显示同一信息（超长中间省略）。
- **修改订阅源页面显示上次更新结果（R28）**：主订阅行在手动更新后显示「上次更新成功/失败 · 时间」及具体消息（失败红色）；无更新记录时依次回退版本探测提示、保存提示与默认说明；辅助源行显示「上次更新成功/失败 · 时间 · 状态」，失败红色并保留错误信息（最多 3 行），结果跨重启保留。

### 2.13 Activity 读取增强、选点顶部显示、10 秒超时与模糊字段选择（R29）

- **订阅超时 10 秒**：`UpdateNetwork.RULE_TIMEOUT_MS = 10_000L`，OkHttp ruleClient 的 connect/read/write/callTimeout 同步改为 10 秒；所有超时提示按常量生成「10秒无响应，已跳过」；仍保持多源并发、截止后跳过。
- **Activity 立即读取增强**：除无障碍事件 `TYPE_WINDOW_STATE_CHANGED` 的 className 外，新增窗口栈兜底——`SkipService.resolveWindowActivity(expectedPkg?)` 遍历 `AccessibilityService.windows` 中 `TYPE_APPLICATION` 窗口，按 focused → active → layer 排序，取 `AccessibilityWindowInfo.title` 中形如 Activity 类名（含 `.`、以 `Activity` 结尾、非 `android.*`）且窗口根节点包名一致（或等于期望包）的标题，忽略本应用与 systemui。事件分支在 `verifiedActivity` 为 null 时用它兜底并写入 `displayPageActivity`；`RuleEngine.displayActivity()` 缓存为空时直接调用窗口解析并回写；`markedActivity` 在 confirm/hint/gkdHost 后也加入窗口标题兜底，快照 `tree.activityId` 立即有值，不必反复切换 App。
- **快照点选界面顶部 Activity**：`SavedLearningControls.SnapshotEditor`（标题「快照选点」）在 LazyColumn 顶部新增一行「Activity：<frame.tree.activityId 或 未识别>」；规则创建器的 `SnapshotPickViewer` 顶栏下方与 `DirectMarkOverlay` 定格遮罩顶部条继续保留。
- **模糊文本按原身份字段生成**：`ElementSelectorBuilder.selectorFor` 对 `FUZZY_TEXT` 不再拼接原元素标识（原 desc 定位会生成 `[desc="第3天畅听"][visibleToUser=true][text*="畅听"]`，绝对约束仍在）。当原 selector 以 `[desc=` 开头、或原元素无 text 仅有 desc 时生成 `[visibleToUser=true][desc*="关键词"]`；其余生成 `[visibleToUser=true][text*="关键词"]`。只保留 visibleToUser 守卫与模糊包含条件，无需手动删原精确约束。规则快捷测试验证：desc 定位节点用 `text*=` 不匹配、用生成的 `desc*=` 匹配。

### 2.14 宽高判断选择器与悬浮层 Activity 识别修复（R30）

- **宽度判断（`MatchMode.WIDTH`）**：生成的 GKD 选择器为「语义标识（vid/id/text/desc/name）+ visibleToUser + `[width op value]`」；之前 `identity()` 追加的 `[width=W && height=H]`、`[depth=]`、`[index=]`、`[left=.. && top=..]` 固定几何块全部移除，**高度不再作为自动条件**，固定宽度也由宽度判断参数替代，避免 `width=W` 与 `width>value` 自相矛盾。
- **高度判断（`MatchMode.HEIGHT`）**：生成的 GKD 选择器为「语义标识 + visibleToUser + `[width=W]`（快照固定宽度，`element.width>0` 时）+ `[height op value]`（动态高度参数）」；去掉固定 `height=H`、层级、index、位置等自动条件。界面在“高度/宽度判断”参数上方显示说明：高度判断「保留固定宽度 Wpx，高度按下方动态参数判断」，宽度判断「高度不再作为自动条件，仅按下方宽度参数判断」。
- **悬浮层导致 Activity 识别失败修复**：根因是快照矩形悬浮条（本应用 `TYPE_ACCESSIBILITY_OVERLAY` 窗口）的出现/刷新会产生本应用包名的窗口事件，旧逻辑据此把 `displayPageActivity` 清空并把归属包改成 `com.sheepskip.app`，于是悬浮窗一直显示「识别中…」，关闭悬浮层后目标应用事件恢复才识别。现在：
  - 窗口状态事件分支只更新非本应用、非 `com.android.systemui`、非输入法的包；解析为空时不再清空上一个有效页面，若新包有 `lastRealActivity` 则采用它；
  - `resolveWindowActivity()` 对 focused/active 的 `TYPE_APPLICATION` 窗口，标题不是 Activity 时回退该窗口根包最近确认的 `lastRealActivity`（`lastRealActivity` 改为 `ConcurrentHashMap` 以跨线程安全读取）；
  - `RuleEngine.displayActivity()` 优先实时调用 `resolveWindowActivity()` 并回写缓存，再退回 `displayPageActivity`、`snapshotHint`、旧 `currentActivity`。这样悬浮条存在时也能立即显示目标页面的 Activity，不再依赖关闭悬浮层或切换 App。

### 2.15 核心跳过引擎悬浮层窗口过滤（R31）

- 背景：核心跳过链路（`GkdExecutionHost`，设备上 `READY_FOR_DEVICE=true`）收到 `TYPE_WINDOW_STATE_CHANGED` 时调用 `input.windowState(windowId, pkg, activity, ...)`；悬浮层窗口（本应用快照悬浮条 `TYPE_ACCESSIBILITY_OVERLAY`，或其它应用的浮动/系统窗口）的窗口状态事件会改写当前跟踪窗口、触发 `invalidatePage()`，甚至把前台切换成悬浮层包名，导致规则查询/匹配中断，关闭悬浮层后目标应用事件恢复才重新工作。
- 修复：
  - `GkdExecutionHost.event` 对 `STATE_CHANGED` 事件先判断：`pkg == service.packageName`（本应用）或 `readWindows()` 中该 `event.windowId` 的窗口类型不是 `TYPE_APPLICATION` → 记录诊断 `own_window_state_ignored` / `overlay_window_state_ignored` 并直接返回，不进入 `input.windowState`、`observeWindowSignal` 或内容事件处理。
  - `SkipService` 传给 `enqueueNativeEvent` 的 activity lambda 在类名不是已登记/页面类时，追加 `resolveWindowActivity(pkg)?.second` 兜底：目标应用的弹窗/悬浮层窗口事件仍携带真实前台 Activity（窗口标题或该包最近确认页面），`windowState` 收到同一 Activity 后不会把前台改成未知页面，规则按 `activityIds` 继续匹配。
  - 与 R30 的显示层修复互补：显示用的 `displayPageActivity` 忽略本应用/系统 UI/输入法事件；核心引擎则在事件入口过滤非应用窗口事件，并用窗口栈兜底 Activity。

### 2.16 快照瀑布流分页与 Activity 实时识别增强（R32–R33）

- **快照瀑布流分页（R32）**：规则创建器快照选择器（`SnapshotPickerDialog`）与规则快捷测试多选器（`SnapshotMultiPickerDialog`）不再一次性解析所有快照。`LearningSnapshotStore.savedTimes()` 只看文件名时间戳；`SnapshotPager` 每页 6 张按需 `load()`，跳过损坏、录制与其他应用的快照。瀑布流使用 `LazyVerticalStaggeredGrid` 的 `gridState`：首屏 6 张，用户向下滚动接近底部时通过 `derivedStateOf` 触发自动加载下一页（每页追加 6 张），其余情况可点击底部「加载更多」按钮。
- **最近任务返回/悬浮层 Activity 保持（R33）**：`TYPE_WINDOWS_CHANGED` 分支刷新显示缓存（返回应用时常只有该事件）；`resolveWindowActivity` 接受的窗口标题写回 `lastRealActivity`，`rememberDisplayActivity` 也只在 Activity/Fragment 级页面时写回；最近任务/悬浮层事件不再清空有效页面。
- **底部 Dialog 页面类支持（R33）**：跨包页面类（如 `com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog`、`com.luna.biz.hybrid.dialog.AnimatedCommercialSheetDialog`）被识别为可显示的页面 Activity，同时进入核心引擎的事件 Activity 解析；保留旧保护——本包内的 `.dialog.` 噪声类（如微信 `com.tencent.mm.ui.widget.dialog.*`）不切换页面。`learningPageAllowed` 同步接受跨包 `...Dialog` 类。
- **Shizuku / root / ADB 特权探测（R33）**：新增 `priv/TopActivityProbe`，通过 `Privilege.exec` 执行 `dumpsys window`（`mCurrentFocus`/`mFocusedApp`）与 `dumpsys activity activities`（`topResumedActivity`/`mResumedActivity`），解析出当前**聚焦窗口类名**（可区分 MainActivity 与底部弹窗类）和**顶层 Activity**。`SkipService` 在后台线程节流（约 500ms 请求一次，单次 1.5 秒超时）执行探测，结果缓存 `privilegedPage` 并写入显示缓存；`resolveWindowActivity()` 优先使用 1.5 秒内的特权结果，无障碍窗口栈读不到时退回 10 秒内的最近特权结果。无可用通道时短暂缓存不可用状态，不阻塞主线程。

### 2.17 主引擎接入特权页面同步（R34）

- 背景：R33 的 `TopActivityProbe` 结果此前只驱动悬浮窗/快照显示；核心跳过引擎 `GkdExecutionHost` 仍只依赖无障碍事件活动，最近任务返回、悬浮层、底部弹窗窗口事件缺类名时可能停留在旧 Activity 或缺少 `activityId`，带 `activityIds` 的规则因此不命中。
- 实现：
  - `SkipService.requestPrivilegedActivityProbe()` 在 Shizuku/root/ADB 探测得到当前页面（聚焦窗口类优先、否则 `topResumedActivity`）并写入 `privilegedPage`/显示缓存后，通过 `engine.post { engine.applyPrivilegedActivity(pkg, cls) }` 异步同步给主引擎。
  - `RuleEngine.applyPrivilegedActivity` 过滤本应用/白名单包后调用 `GkdExecutionHost.confirmPrivilegedPage(pkg, activity)`。
  - `GkdExecutionHost.confirmPrivilegedPage` 仅在未关闭、执行允许、未暂停（学习/支付暂停时不干预）、目录已就绪且设置版本未变时，调用 `GkdExecutionInput.externalActivity`；成功后记录诊断并 `confirmForeground()` 触发一次活动根确认，使 `ForegroundRuleSnapshot.topActivity` 立即更新、规则按最新 Activity 重新匹配。
  - `GkdExecutionInput.externalActivity` 只接受与当前前台/挂起包一致的 `appId`（不因特权探测跨应用切换前台包），要求 `ForegroundWindowTracker.updateCurrentActivity` 更新已选当前窗口的 identity；通过 `observe(ForegroundSource.Accessibility, …)` 设置 pending，并刷新 `confirmationBoundary`，重复同一 Activity 不重复触发。
  - `ForegroundWindowTracker.updateCurrentActivity` 只修改当前窗口的 `identities[id]`（`appId` 必须匹配），不新增窗口归属，不改变当前窗口选择。
- 效果：当悬浮窗顶部 Activity/MT 管理器式特权探测显示 `com.luna...DesignLabMorePanelBottomSheetDialog` 等页面时，主引擎当前前台页面的 `activityId` 会随之修正；关闭弹窗回到 MainActivity 或从最近任务返回后也能快速恢复，规则过滤（`AppRule.matchActivity`）使用同一结果。

### 2.18 主引擎特权同步修正：真实顶层 Activity 与聚焦窗口分离（R35）

- **问题**：R34 把特权探测的“聚焦窗口类”（底部弹窗/悬浮层的 Dialog 类，如 `DesignLabMorePanelBottomSheetDialog`）直接同步给主引擎 `topActivity`，导致大量以 `activityIds = [MainActivity]` 限定的订阅规则在弹窗/悬浮层出现时失配，表现为主引擎“又不识别悬浮层”。另外，探测线程使用请求开始时的 `now >= displayPageAt` 判断，探测期间任何同包普通事件刷新显示缓存都会把更准确的探测结果丢弃。
- **修正**：
  - 显示层继续使用 `privilegedPage = focusedClass ?: resumedClass`（MT 管理器式识别底部弹窗/Dialog 类，悬浮窗与快照点选顶部显示它）；
  - 主引擎单独缓存 `privilegedResumed = topResumedActivity`（没有时仅接受 Activity/Fragment 结尾的 focused 类，不接受 Dialog 类），`applyPrivilegedActivity(pkg, resumedActivity)` 只同步真实顶层 Activity；`enqueueNativeEvent` 的 activity lambda 在类名不是页面时优先返回 `freshPrivilegedResumed(pkg)`，再退回 `displayEventPage`/`resolveWindowActivity`；
  - 探测结果只在“探测期间已切到其他应用”（`displayPageAt > now && displayPagePkg != null && displayPagePkg != top.pkg`）时丢弃；同包事件刷新不再丢弃探测结果。
- **效果**：悬浮层/Dialog 出现时，悬浮窗显示聚焦窗口类；主引擎 `ForegroundRuleSnapshot.topActivity` 仍是真实顶层 `MainActivity`，限定 MainActivity 的订阅规则与自定义规则继续匹配；弹窗关闭或从最近任务返回时两者都能快速恢复。

### 2.19 撤回主引擎特权同步，恢复 R33 成功版本（R36）

- 16:54 构建（R33）在真机上可高速识别悬浮层（`DesignLabMorePanelBottomSheetDialog` 等聚焦窗口类）。17:00 的 R34 与 17:09 的 R35 为了“让主引擎也使用特权探测”所加的同步路径反而导致悬浮层识别失效（R34 把聚焦 Dialog 类送入主引擎、R35 又把主引擎改成只取 topResumedActivity 并改写了事件 lambda 优先级），用户确认只有 R33 版本成功。
- 现已完整撤回 R34/R35：
  - 删除 `RuleEngine.applyPrivilegedActivity`、`GkdExecutionHost.confirmPrivilegedPage`、`GkdExecutionInput.externalActivity`、`ForegroundWindowTracker.updateCurrentActivity`、`SkipService.privilegedResumed/privilegedResumedAt` 与 `freshPrivilegedResumed`，以及对应 `GkdExecutionInputTest` 用例；
  - `SkipService.requestPrivilegedActivityProbe()` 恢复 R33 逻辑：`if (!cls.isNullOrBlank() && now >= displayPageAt)` 时缓存 `privilegedPage` 并 `rememberDisplayActivity`，不再调用 `engine.post` 向主引擎推送；
  - `enqueueNativeEvent` 的 activity lambda 恢复 R33 顺序：`direct ?: (displayEventPage(pkg, cls, isDeclaredActivity) ?: resolveWindowActivity(pkg)?.second)`，悬浮层 Dialog 类重新进入显示与主引擎事件 Activity；
  - 保留 R33 已验证有效的功能：TopActivityProbe（Shizuku/root/ADB dumpsys 解析）、`privilegedPage` 优先解析、`displayEventPage`/`acceptableTitle` 接受跨包 Dialog 类、WINDOWS_CHANGED 刷新、lastRealActivity 写回、悬浮窗/快照点选顶部 Activity 显示、瀑布流分页等。
- 验证：撤回后 `GkdExecutionInputTest` 49/49、`GkdNativePrimaryTest` 71/71、`TopActivityProbeTest` 2/2、`SettingsLayoutTest` 61/61、`RuntimeCompatibilityTest` 27/27 通过；全量 1528 项，仅既有 JDK 25 `UpdateNetworkTest` 环境用例失败。APK 41.89 MB（17:15:42）。
- 注意：手工撤回时曾误将 6 个 Kotlin 文件写成 CRLF，导致 3 个源码文本断言单测失败；已恢复 LF，全量测试恢复仅剩既有失败。

### 2.20 特权探测接受条件修正（R37）

- R36 恢复到 R33 路径后，悬浮层仍偶发显示为旧页面/识别中。原因：探测线程用请求开始时的 `now` 与 `displayPageAt` 比较（`now >= displayPageAt`），探测期间任何同包事件、系统 UI/桌面窗口变化刷新显示缓存都会把更准确的聚焦窗口类（如 `DesignLabMorePanelBottomSheetDialog`）丢弃。
- 改为 `switchedAway = displayPageAt > now && displayPagePkg != null && displayPagePkg != top.pkg && displayPagePkg != packageName && displayPagePkg != "com.android.systemui" && displayPagePkg != homePackageName`：只有探测期间确实切到另一个真实应用才丢弃旧包结果；其余情况一律接受特权探测结果并写入 `privilegedPage` 与显示缓存。新增 `homePackageName`（懒加载桌面包名）。
- 保留 R33 其他行为（显示与主引擎事件 lambda 均使用 `displayEventPage → resolveWindowActivity`，不再有 R34/R35 的主引擎强制同步）。
- 本地 git：新建分支 `local/custom-modifications` 并提交当前完整修改（R1–R37），后续每轮修改单独提交，便于本地秒级回退。

### 2.21 DialogFragment 类从 Active fragments 识别（R38）

- 部分 ROM 在弹出 DialogFragment/BottomSheetDialog 时，`dumpsys window` 的 `mCurrentFocus` 仍显示宿主 Activity 类名，弹窗类只出现在 `dumpsys activity top` 的 `Active fragments` / `FragmentRecord` 中（MT 管理器展示的 `DesignLabMorePanelBottomSheetDialog` 即此类）。
- `TopActivityProbe` 探测命令追加 `dumpsys activity top | grep -E 'Active fragments|FragmentRecord|Dialog|BottomSheet' | head -n 30`；`fragmentDialogClass(raw)` 从这些行提取非 android./androidx./com.android./com.google.android.、以 `Dialog` 或 `BottomSheetDialog` 结尾的完整类名；`parse()` 的 focusedClass 选择顺序：`mCurrentFocus` 已是 Dialog 类 → Active fragments 中的 Dialog 类 → `mCurrentFocus` 的宿主 Activity；`topResumedActivity` 继续作为 resumedClass。
- 效果：显示层仍取聚焦/弹窗类（用户选择的 BottomSheetDialog 类优先），主引擎事件 Activity 沿 R33 顺序（`displayEventPage → resolveWindowActivity`），无 R34/R35 的主引擎强制覆盖。
- 单测 `TopActivityProbeTest.dialogFragmentClassIsRecoveredFromActiveFragmentsWhenFocusShowsHostActivity` 验证 mCurrentFocus=MainActivity 时仍能识别 `DesignLabMorePanelBottomSheetDialog`，普通 `XxxFragment` 不被误判为 Dialog。

### 2.22 快慢探测分离（R39）

- R38 将耗时的 dumpsys activity top 合并进每次同步探测，导致探测超时/变慢，快速通道（mCurrentFocus/topResumedActivity）也拿不到新鲜结果，悬浮层识别失败。
- TopActivityProbe 现在把快通道与慢通道拆开：快通道只执行 dumpsys window | grep -E 'mCurrentFocus|mFocusedApp' ; dumpsys activity activities | grep -E 'topResumedActivity|mResumedActivity' | head -n 2（默认 1.2 秒超时）；慢通道在独立守护线程 sheepskip-fragment-probe 执行 dumpsys activity top | grep -E 'Active fragments|FragmentRecord' | head -n 20（每 1.5 秒最多一次、2.5 秒超时、4 秒有效缓存），只补充 DialogFragment/BottomSheetDialog 类。
- SkipService.requestPrivilegedActivityProbe() 只等待快通道结果并立即写入 privilegedPage/显示缓存，同时异步触发慢通道；聚焦类优先顺序：mCurrentFocus 本身是 Dialog 类 → currentFragmentDialog() 缓存 → mCurrentFocus 宿主 Activity。
- 保留 R37 的 switchedAway 接受条件与 R33 的显示/主引擎事件解析路径；未改动主引擎强制同步（保持撤回）。

### 2.23 回到 R33 成功版本 + Shizuku 优先（R40）

- 用户确认 16:54 构建（R33）可高速识别悬浮层。后续 R34/R35 的主引擎同步、R37 的接受条件、R38/R39 的 dumpsys activity top 慢通道与双线程探测都未能改善识别且引入超时/变慢，现已全部撤回：TopActivityProbe 与测试恢复到 6122177 的 R33 版本；SkipService 探测块恢复为 R33 的单通道快探测（
ow >= displayPageAt、无 fragment 缓存、无 ngine.post）。
- 新增通道修正：TopActivityProbe.query 在 Privilege.shizukuReady() 为真时固定使用 Channel.SHIZUKU，不再被 Privilege.detect 的 ADB 优先顺序抢走（无线 ADB 通道执行 dumpsys 慢/易超时，会导致快探测取不到结果）。

### 2.24 悬浮层/底部弹窗识别回归无障碍事件主路径（R41）

- **根因**：底部弹窗/悬浮层出现时，`RuleEngine.displayActivity()` 先调用 `resolveWindowActivity()`，它按 `AccessibilityWindowInfo.title` 取标题；弹窗窗口的 title 往往为空或是应用标题，循环随后退回 `lastRealActivity[pkg]`（宿主 `MainActivity`），把 `SkipService` 已经通过无障碍事件 className 识别到的 `...DesignLabMorePanelBottomSheetDialog` 遮掉。于是只有特权探测（dumpsys）拿到结果时才显示正确；没有 Shizuku/ADB/root 时永远显示宿主 Activity。
- **AOSP 依据**：`frameworks/base/core/java/android/app/Dialog.java` 的 `dispatchPopulateAccessibilityEvent` 会执行 `event.setClassName(getClass().getName()); event.setPackageName(mContext.getPackageName());`，所以 Dialog（含 DialogFragment / BottomSheetDialog 自定义子类）的 `TYPE_WINDOW_STATE_CHANGED` 事件本身就带真实弹窗子类名，不需要任何特权。
- **GKD 对照**：GKD 的 `ActivityLookup.isActivity()` 只把事件类名当 Activity 需 `PackageManager.getActivityInfo` 命中（`gkd-app/.../ActivityLookup.kt:22-27`），不会把 Dialog 子类当作 activityId；它在 `AndroidMatchHost` 中非 Activity 事件回退到窗口 identity。因此「悬浮层类名显示」必须靠事件 className，而不是堆 dumpsys。
- **修改**：
  - `SkipService.newestResolvedActivity()`：无障碍事件解析页与特权探测结果取较新者；若同包事件已确认 Dialog 而特权探测只给出宿主 Activity，保留 Dialog。
  - `RuleEngine.displayActivity()`：优先 `newestResolvedActivity()`，再 `resolveWindowActivity()`，再快照提示；悬浮条每 300ms 刷新即直接反映事件类名。
  - `displayEventPage`：`...Dialog` 子类即使在宿主包内也接受（AOSP 保证其来源是真实 Dialog 类）；`acceptableTitle` 不再按 `.dialog.` 拒绝 Dialog 标题。
  - 切到无类名的新应用时清空 `displayPageActivity`，避免显示上一个应用的残留页面。
  - `TopActivityProbe.query` 恢复 `Privilege.detect(context)`（ADB → Shizuku → root）通道顺序，不再假设 Shizuku 已授权；无特权通道时完全走无障碍事件路径。
- **验证**：`TopActivityProbeTest` 2/2、`SettingsLayoutTest` 61/61、`RuntimeCompatibilityTest` 27/27、`EngineSchedulingIntegrationTest` 36/36 通过；全量 1528 项，仅既有 JDK 25 `UpdateNetworkTest` 用例失败。
### 2.25 悬浮层/弹窗识别根因修复：事件入口直记 className + 移除 dumpsys 探测（R42）

- **真机取证（M098FE / Xiaomi HyperOS / Android 17 / SDK 37）**：
  - 无障碍事件：`12-29 17:57:15.410 ... D SheepSkipA11y: evt t=32 pkg=com.luna.music cls=com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog win=21379 changes=0 full=true`，`t=32` 即 `TYPE_WINDOW_STATE_CHANGED`。
  - `dumpsys window | grep -E 'mCurrentFocus|mFocusedApp'` 与 `dumpsys activity activities | grep topResumedActivity` 均只给出 `com.luna.biz.main.main.MainActivity`；`dumpsys window windows` 中弹窗窗口（`ty=APPLICATION`、`DIM_BEHIND`）与宿主窗口（`ty=BASE_APPLICATION`）标题都是 `MainActivity`。dumpsys 路线在本 ROM 上不可能拿到 Dialog 类名。
- **根因**：`GkdExecutionHost.READY_FOR_DEVICE` 为真时，`SkipService.dispatchAccessibilityEvent` 对窗口事件走 `e.enqueueNativeEvent(event) { ... }` 后直接 `return`，不进入后面的 `when (event.eventType)`；而 R33 加的显示缓存刷新写在 `when` 里，所以本机事件路径永远不更新 `displayPageActivity`。R33 短暂成功只是因为特权探测恰好返回了结果；之后探测超时/滞后（实测返回过 `com.miui.home.launcher.Launcher`）就不再有正确显示。
- **为什么慢**：`resolveWindowActivity()` 每次调用都触发 `requestPrivilegedActivityProbe()`，500ms 节流后起线程执行两条 dumpsys（1.5s 超时），实测每次新建 Shizuku shell 进程约 200ms（`PerfMonitor binderTransact time=201ms interface=moe.shizuku.server.IRemoteProcess`），且返回结果滞后。
- **修复**：
  - `dispatchAccessibilityEvent` 在 `instance / AutomationRuntime` 检查之后、`READY_FOR_DEVICE` 提前返回之前，对 `TYPE_WINDOW_STATE_CHANGED` 调用 `recordDisplayFromEvent(evPkg, event.className?.toString())`；
  - `recordDisplayFromEvent(pkg, cls)` 过滤本应用/`com.android.systemui`/输入法后调用 `displayEventPage(pkg, cls, null)` 并 `rememberDisplayActivity(pkg, page)`；
  - 删除 `requestPrivilegedActivityProbe()`、`privilegedPage/privilegedPageAt/privilegedRequestAt/privilegedProbeInFlight` 与全部调用点；`TopActivityProbe` 仅保留为解析工具与单测对象，不再被运行时调用；
  - `newestResolvedActivity()` 只返回事件缓存 `displayPageActivity`；`RuleEngine.displayActivity()` 顺序为事件缓存 → 无障碍窗口栈 → 快照提示 → 旧字段；
  - `resolveWindowActivity()` 焦点窗口标题无效时优先返回同包的事件缓存（含 Dialog 类），再回退 `lastRealActivity[pkg]`。
- **验证**：用户真机关闭特权实测“这次是对的 并且我没有开启特权就可以”；全量单测 1528 项，仅既有 JDK 25 `UpdateNetworkTest` 用例失败；新增 `ActivityDialogDisplayRegressionTest` 5/5 通过。
- **复盘文档**：[docs/POSTMORTEM_ACTIVITY_DIALOG.md](POSTMORTEM_ACTIVITY_DIALOG.md)
### 2.26 自定义规则命中提示与主程序跳过提示统一为小气泡（R43）

- **现象**：主程序跳过提示（`SkipService.handleSkip → showSkipToast → skipFeedback.show(text, record)`）是 `SkipFeedbackOverlay` 自绘的无障碍悬浮小气泡（`TYPE_ACCESSIBILITY_OVERLAY`、`WRAP_CONTENT`、14sp 文本、圆角白底绿字），而自定义规则开启 `toastOnMatch` 后走系统 `Toast.makeText(..., LENGTH_SHORT)`，在 Xiaomi HyperOS / Android 17 上显示为大号系统 Toast，两者尺寸不一致。
- **修复**：
  - `SkipService.showCustomRuleToast(text)`：直接调用 `skipFeedback.show(text, null)`，复用与主程序跳过提示完全相同的小气泡渲染器，不再调用系统 Toast；
  - `RuleEngine` 的 `rule.toastOnMatch` 分支：`service is SkipService` 时调用 `service.showCustomRuleToast(text)`，只有非 SkipService 的极端情况才回退系统 Toast；
  - `AutomationRuntime`（特权自动化模式）的 `rule.toastOnMatch` 分支：在 `main.post` 中调用 `PureCompanionController.showSkipFeedback(text, null)`（同伴无障碍服务未绑定或作用域暂停时才回退系统 Toast），确保两条运行路径尺寸一致；
  - 提示文本保持原语义：`rule.note.ifBlank { rule.groupName }.ifBlank { "自定义规则" }`。
- **验证**：`SkipFeedbackOverlayTest` 3/3（新增 `customRuleHitToastReusesTheSameSmallFeedbackBubble`）、`ActivityDialogDisplayRegressionTest` 5/5、`GkdNativePrimaryTest` 71/71 通过；全量 1528 项，仅既有 JDK 25 `UpdateNetworkTest` 用例失败。
### 2.27 自定义名单内添加自定义规则按钮（R44）

- **入口位置**：
  - 自定义名单根页（APP 列表）导入/导出行下方新增 `LSCard { CustomRuleAddButton("添加自定义规则") }`，点击以空应用上下文打开规则创建页；
  - 进入某个应用的规则列表页顶部同样新增 `CustomRuleAddButton("添加自定义规则")`，点击时把当前应用 `pkg` 与显示名传给创建页预填。
- **实现**：
  - `CustomRulesPage` 新增参数 `onCreateRule: (pkg: String?, appName: String) -> Unit`；按钮视觉与 `RulesPage` 的添加按钮一致（`accentSoft` 底、`+` 图标、13sp 主色文字），本地定义 `CustomRuleAddButton` 而不再改动 `RulesPage` 私有 `AddActionButton`；
  - `RuleCreatorPage` 新增 `newPkg` / `newAppName` 参数，仅在没有编辑对象/草稿的新建分支使用，把新建草稿的 `pkg/appName` 预填为当前应用；后续选择快照时仍按原逻辑校验或重置所属应用；
  - `MainActivity` 新增 `ruleCreatorNewPkg` / `ruleCreatorNewApp` 状态，在返回、切页、编辑规则、编辑草稿、从学习页新建等入口统一重置；`CustomRulesPage.onCreateRule` 设置后打开创建页。
- **验证**：新增 `CustomRulesAddEntryTest` 2/2；全量 1528 项，仅既有 JDK 25 `UpdateNetworkTest` 用例失败。
### 2.28 元素规则快照对比应用、目标定位规则编辑、步骤分组（R45）

- **元素规则卡加号按钮（删除按钮左侧）**：`ElementRuleCard` 新增 `onPickNewSnapshot` 参数并渲染 `Icons.Outlined.Add` 图标按钮。点击后用 `SnapshotPickerDialog(pkg = 规则所属应用)` 打开快照瀑布流选新快照：
  - 先用 `ElementSelectorBuilder.semanticIdentity(rule.element.selector)`（去掉 width/height、depth、index、left/top 几何块）在新快照节点中查找同语义元素；唯一命中直接用 `identityOf` 生成新规则；多个候选或找不到时进入 `SnapshotPickViewer(mode = ELEMENT)` 让用户点选；
  - `ElementRuleSelectorDiff` 解析 GKD 选择器的方括号块（引号外的顶层 `&&` 拆属性项、跳过引号内符号），同名属性取值不同即列入差异并从建议值删除，新规则独有的属性保留，旧规则独有的属性提示已不再使用；
  - 确认弹窗展示「当前规则」「新快照规则」「发现 N 处不一致」逐条提示（示例：`height=88 与 height=33 不一致，可能是变化值`、`top=1229 与 top=1455 不一致，可能是变化值`）「建议应用的新规则」（示例：`[vid="c6c"][visibleToUser=true][width=285][depth=16][index=1][left=831]`），按钮为「取消」「确定」；
  - 确定后把元素身份更新为新快照的 `NodeIdentity`，生效选择器设为建议规则（与自动生成不同时写入 `selectorOverride`），取消不做任何修改。
- **元素目标定位规则可编辑**：`FinalAction` 新增序列化字段 `targetSelectorOverride: String? = null`；`CustomRuleSpecs.effectiveTargetSelector(action)` 手动优先、否则回退 `targetElement.selector`；`RuleCreatorPage` 的最终操作区对元素目标动作显示「目标元素定位规则（GKD 选择器，可编辑）」多行文本与「恢复自动」；`CustomRuleCompiler` 与 `validate` 改用生效选择器，空白手动值会提示「请填写目标元素定位规则」；重新选目标元素时清空手动覆盖。旧数据反序列化默认 null 兼容。
- **步骤分组**：`RuleCreatorPage` 的步骤从「① 规则描述（含匹配窗口/Toast）② 规则配置 ③ 最终操作」重组为：
  - `① 规则描述`：名称、备注、分类、次数重置；
  - `② 匹配窗口与命中提示`：匹配窗口、快照识别页面、Activity 手动填写、命中时 Toast 提示、范围确认；
  - `③ 规则配置`：元素规则列表与添加入口；
  - `④ 最终操作`：动作选择、目标/坐标设置、目标定位规则、参数与保存。
- **验证**：新增 `ElementRuleSelectorDiffTest`（4 项，含示例 A/B 精确断言）与 `TargetSelectorOverrideTest`（2 项：编译使用手动定位规则并序列化往返、空白校验与恢复自动）；全量 1528 项，仅既有 JDK 25 `UpdateNetworkTest` 失败。
### 2.29 自定义规则编辑页滚动卡顿优化（R46）

- **问题**：编辑自定义规则页上下滑动卡顿；页面上元素规则组件数量并不多，但仍掉帧。
- **根因与优化**：
  1. **元素列表非懒加载**：原来所有 `ElementRuleCard` 都放在同一个 `LazyColumn` item 的普通 `Column` 里，只要该 item 可见就要整体组合/测量，且编辑任何一项都会重建全部卡片。现改为独立的 `itemsIndexed(spec.elements, key = { _, item -> item.id })` Lazy 条目（每张卡片外层 `LSCard`），只组合/测量屏幕内可见的卡片；重命名、修改匹配方式/比较方式/数值/关键字/选择器/重置/删除均按 `rule.id` 定位更新，删除用 `filterNot { it.id == rule.id }`。
  2. **标题毛玻璃每帧重算**：`SubpageHeader` 通过 `compatHazeSource` 采集整页内容并在 `CollapsingTitle` 中以 16dp 半径实时模糊；规则编辑页是大量 OutlinedTextField/选择芯片的重表单，滚动时每帧重模糊和源层采集开销显著。`CollapsingTitle` 新增 `enableBlur: Boolean = true`，`SubpageHeader` 新增 `glassBlur: Boolean = true`，规则编辑页传 `glassBlur = false`：跳过 `compatHazeSource` 与 `hazeBlur`，标题回到实底渐隐，其它页面保持原有毛玻璃效果不变。
- **验证**：新增 `RuleCreatorScrollPerformanceTest` 2/2（断言元素规则使用 `itemsIndexed` 独立条目、旧 `forEachIndexed` 整块写法已移除、编辑页传 `glassBlur = false` 且 `CollapsingTitle` 受 `enableBlur` 控制）；全量 1528 项，仅既有 JDK 25 `UpdateNetworkTest` 用例失败。
- **后续修正（R49）**：R46 将元素规则拆成独立 Lazy item 后，卡片视觉上脱离了第③步「规则配置」卡片；R49 已将全部 `ElementRuleCard` 放回同一张 `LSCard` 内部（`key(rule.id)` 稳定复用，回调仍按 id 更新），保留 `glassBlur = false` 的标题毛玻璃优化，并同步修改 `RuleCreatorScrollPerformanceTest` 断言。

### 2.30 元素规则层级回归第③步规则配置内部（R49）

- **问题**：R46 为滚动性能把每条元素规则拆成独立 `itemsIndexed` 条目，每张卡片各自包 `LSCard`，导致元素规则卡视觉上位于第③步「规则配置」头部卡片之外，破坏了步骤层级。
- **修正**：`RuleCreatorPage` 的第③步恢复为单个 `LazyColumn` item 内的一张 `LSCard`：内部依次为「③ 规则配置」标题行（含右上角 `+` 添加按钮）、空态提示或「全部元素规则需同时满足（AND）」以及 `Column` 包裹的全部 `ElementRuleCard`（`spec.elements.forEachIndexed` + `key(rule.id)`，回调按 `rule.id` 定位更新，删除用 `filterNot { it.id == rule.id }`）；不再使用 `itemsIndexed(spec.elements)`，移除该 import。
- **性能保留**：`SubpageHeader(... glassBlur = false)` 与 `CollapsingTitle.enableBlur` 保持不变，编辑页不再逐帧重模糊；减少元素卡片数量（实际通常仅 1–3 条）时单卡内部 Column 测量成本可控。
- **验证**：`RuleCreatorScrollPerformanceTest` 2/2 通过（改为断言元素规则不再作为独立 Lazy item、`ElementRuleCard` 位于「③ 规则配置」与 `FinalActionSection` 之间、仍保持 `glassBlur = false`）；全量 1528 项，仅既有 JDK 25 `UpdateNetworkTest` 失败。

### 2.31 最终操作新增「偏移点击」（R50）

- **需求**：最终操作增加【偏移点击】；选择后在快照中分两步：第 1 步选择元素，第 2 步点选坐标，计算偏移百分比；最终执行时获取元素中心并点击偏移后的位置。
- **偏移百分比定义**：第 1 步选中的元素在快照中的边界为 `(left, top, right, bottom)`，中心 `cx=(left+right)/2, cy=(top+bottom)/2`，宽 `w=right-left`、高 `h=bottom-top`；第 2 步点选坐标（快照归一化 `point.fx/fy`）换算像素 `px=point.fx*snapshotWidth, py=point.fy*snapshotHeight`；`offsetXPercent = (px-cx)/w*100`、`offsetYPercent = (py-cy)/h*100`（保留两位小数）。即元素宽度/高度分别为 X/Y 的 100%，中心为 0%。
- **数据模型**：`ActionType` 新增 `OFFSET_CLICK("偏移点击")`；`FinalAction` 新增序列化字段 `offsetXPercent: Float?`、`offsetYPercent: Float?`（旧规则默认 null 兼容）；新增纯函数 `OffsetClickMath.offsetPercent(element, snapshotWidth, snapshotHeight, point)` 供创建页与单测共用。
- **创建页交互**：④ 最终操作动作列表新增「偏移点击」芯片（与返回、滑动同处第三行）。点击「设置偏移点击（先选元素再选坐标）」→ 选快照 → `SnapshotPickViewer` 第 1 步标题「第1步：选择目标元素」→ 确认元素后清空旧偏移并自动进入第 2 步`第2步：点选偏移后的点击位置`（同一快照、POINT 模式，可显示旧偏移对应初始点）→ 点击确定后计算并保存偏移百分比；摘要展示 `目标：<元素label> · 偏移 X +25.00% / Y -12.50%（相对元素中心；宽度/高度 = 100%）`；保留目标元素定位规则文本框（手动覆盖/恢复自动）、LearnedTap 触摸方式/点击时长配置。
- **编译与运行**：`CustomRuleCompiler` 将 OFFSET_CLICK 归入元素目标动作（目标选择器 = `effectiveTargetSelector`，即 `targetSelectorOverride` 优先），原生 action 仍为 `clickCenter`，并写入 `position`：
  ```json
  { "left": "width * 0.75000", "top": "height * 0.37500" }
  ```
  其中 `0.5 + offsetXPercent/100`、`0.5 + offsetYPercent/100`。GKD `RulePositionCompilation` 中 `left/top` 相对命中元素边界计算：`x = bounds.left + width * (0.5 + ox/100)`、`y = bounds.top + height * (0.5 + oy/100)`，等价于命中元素当前中心 + 偏移；随元素移动/尺寸变化自动跟随。meta `learnedTap` 同样包含 OFFSET_CLICK。
- **校验**：`ActionType.OFFSET_CLICK` 要求目标元素存在、生效定位规则非空、偏移百分比非空且有限/在合理范围内；缺项提示「请设置偏移点击的目标元素」「请点选偏移坐标（先选元素再点选位置）」等；`tapActions` 点击时长校验包含 OFFSET_CLICK。
- **验证**：新增 `OffsetClickTest` 3/3（偏移百分比按中心/宽高换算、编译 `clickCenter` 表达式与序列化往返、缺元素/缺坐标/空定位规则校验）；`CustomRuleBuilderTest` 23/23、`TargetSelectorOverrideTest` 2/2；全量 1531 项，仅既有 JDK 25 `UpdateNetworkTest` 失败，5 跳过；Debug APK 41.92 MB（2026-12-30 09:26:14）。**按要求未执行任何 GitHub 提交/推送/Release 操作。**

### 2.32 编辑页滚动卡顿修正：连续卡片 + 分段懒加载（R51）

- **问题**：R49 把元素规则卡放回第③步同一张 `LSCard` 内部的 `Column` 后，层级正确了，但全部 `ElementRuleCard` 又变成单 item 一次性组合/测量，上下滑动卡顿复发。
- **解决思路**：同时满足「视觉上在同一张第③步卡片内部」和「每张元素规则卡独立 Lazy item」：
  - 新增 `RuleCreatorPage.kt` 私有 `StepThreeCardSegment(first: Boolean, last: Boolean)`：按当前段落绘制 `RoundedCornerShape`（首段上圆角 22dp、末段下圆角 22dp、中间段直角）与半透明卡面 `glassFill`（未开启模糊时用 `glassFallback()`）；`drawBehind` 自绘外轮廓描边并用 `clipRect` 裁掉段间拼接边（首段不画底边、末段不画顶边、中间段只画左右两边），多段拼接后就是一张连续卡片；内边距左右 16dp、首段上 16dp、非首段上 10dp、末段下 16dp。
  - `LazyColumn` 的 `verticalArrangement` 由 `spacedBy(LsSpace.card)` 改为 `Arrangement.Top`：第①步描述卡、第②步匹配窗口卡各自加底部 16dp，第③步末段（或空态首段）底部 16dp，第④步最终操作卡不加（列表 contentPadding bottom 16 保留），保持原卡片间距。
  - 第③步拆为：`item(key = "creator-step3-header")`（`StepThreeCardSegment(first=true, last=spec.elements.isEmpty())` 包含标题「③ 规则配置」、右上角 `+`、空态提示或「全部元素规则需同时满足（AND）」）+ `itemsIndexed(spec.elements, key = { _, item -> "creator-step3-el:${item.id}" })`，每段 `StepThreeCardSegment(first=false, last=index==spec.elements.lastIndex)` 内部 `key(rule.id) { ElementRuleCard(...) }`；回调仍按 `rule.id` 更新（重命名/比较/数值/关键字/选择器/恢复自动/删除），`onModeChange`、`onReselectRange`、`onPickNewSnapshot` 用当前 index。
  - 保留 `SubpageHeader(... glassBlur = false)`，编辑页仍不做标题逐帧毛玻璃。
- **效果**：视觉层级仍是「③ 规则配置」一张连续卡片内部包含每张元素规则卡；但滚动时 LazyColumn 只组合/测量进入可视范围的元素卡片分段，不再整块测量所有元素组件。
- **验证**：`RuleCreatorScrollPerformanceTest` 2/2（断言 `itemsIndexed(spec.elements, key=...)`、`StepThreeCardSegment` 首/末段逻辑、`ElementRuleCard` 位于第三步片段内、无 `spec.elements.forEachIndexed`、`glassBlur = false`）；全量 1531 项，仅既有 JDK 25 `UpdateNetworkTest` 失败，5 跳过；Debug APK 41.93 MB（2026-12-30 09:35:39）。按要求仅本地提交，未推送 GitHub。
### 2.33 编辑页绘制/图层减负（R52）

- **为什么 R51 仍可能卡**：R51 只解决「单 item 整块测量」；Compose 的整个页面最终绘制在同一个 `AndroidComposeView` 的绘制树里，滚动时可视内容的 DrawModifier/图层合成仍每帧执行。编辑页此前仍大量使用 `LSCard`（`Modifier.clip(RoundedCornerShape)` 会生成裁剪层 + 半透明 `glassFill` 合成）以及每帧 `drawBehind { new Path/RoundRect }`，图层与绘制记录成本不会被 Lazy 分段消除。
- **改动**：
  1. `RuleCreatorPage` 中所有 `LSCard` 替换为私有 `EditorCard`：实色 `c.card` 圆角底 + `glassBorder` 描边，使用 `Modifier.drawWithCache` 缓存 `Path`，`onDrawBehind` 只重放缓存路径绘制；无 `clip` 层、无 `hazeBlur`/半透明玻璃合成（编辑页原有 `LSCard` 的玻璃观感在渐变底上几乎无差别，但每帧 UI/GPU 成本显著降低）。
  2. `StepThreeCardSegment` 同步改为 `drawWithCache` 缓存带分角圆角的 `Path` + 实色底；`onDrawBehind` 中仅用 `clipRect` 裁掉段间描边并 `drawPath`，滚动期间不再分配 `Path/RoundRect/CornerRadius`。
  3. `ElementRuleCard` 内卡去掉 `Modifier.clip(RoundedCornerShape(16.dp))`，改为 `.background(cardBg, RoundedCornerShape(16.dp))`；`cardBg = c.choicePillBg.copy(alpha = 0.55f).compositeOver(c.card)` 预先算成不透明色，绘制时不再做半透明混合。第③步空态块同法处理；高级参数行去掉无意义的 `clip`。
  4. 保留 R51 的连续卡片 + `itemsIndexed` 分段懒加载、`key(rule.id)` 复用、`glassBlur = false` 标题去模糊；没有改动其它页面视觉。
- **验证**：`RuleCreatorScrollPerformanceTest` 3/3 通过（新增断言：`EditorCard` + `drawWithCache`、编辑页不再含 `LSCard {`、元素卡使用合成后的 `cardBg` 且无内层 clip 背景写法）；全量 1532 项，仅既有 JDK 25 `UpdateNetworkTest` 失败，5 跳过；Debug APK 41.93 MB（2026-12-30 10:00:38）。按要求仅本地提交，未推送 GitHub。

### 2.34 卡顿根因确认与修复：恢复每卡/每段硬件层缓存（R53）

- **问题回顾**：用户确认「调整层级之前很流畅」，即 R46（`3e48cab`）流畅，而 R49 之后反复卡顿；R52 安装（用户设备 10:48，APK hash 与本地 10:00 构建一致）后仍卡。
- **真机数据佐证**：安装 R52 后读取系统 `dumpsys gfxinfo com.sheepskip.app framestats`（只读，未操作屏幕）：Total frames=1364，Janky frames=23（1.69%），legacy janky 846（62%），90th=23ms、99th=150ms；`GPU HISTOGRAM` 多在 1–3ms 而 UI 阶段常 3–11ms（设备帧间隔 6.06ms，约 165Hz），说明瓶颈在 UI 线程的层/绘制记录，不在 GPU 像素填充。
- **真正原因**：
  - R46 流畅时：每条元素规则是独立 `itemsIndexed` Lazy item，且包在 `LSCard` 中；`LSCard` 的 `Modifier.clip(RoundedCornerShape)` 会给每张卡生成独立 **GraphicsLayer / RenderNode**，`ElementRuleCard` 子树录制进该层缓存。滚动时 LazyColumn 只改变层的位移/裁剪，UI 线程直接复用已录制层，所以表单控件再多也流畅。
  - R49：把所有元素规则合成一张 `LSCard` 的单个 Lazy item → 既丢失分段懒加载，又丢失每元素独立层，整体测量+重绘 → 卡。
  - R52：为「减层」把 `LSCard` 换成无 `clip` 的 `EditorCard + drawWithCache`，并去掉 `ElementRuleCard` 内层 `clip` → 每个可视表单节点每帧都重新录制到根 Canvas，虽然层少了但 UI 线程录制成本大幅上升 → 更卡。`drawWithCache` 只缓存 Path 对象，不等于缓存整个子树的绘制层。
- **修复（R53）**：
  - `RuleCreatorPage.kt`、`RuleCreatorElements.kt` 回退到 R51 提交 `a7a6c58` 的实现：`LSCard` 带 `.clip(shape)` 层、`StepThreeCardSegment` 带 `.clip(shape)` 独立层 + 圆角拼接、元素规则 `itemsIndexed` + `key(rule.id)` 懒加载、`glassBlur=false`；
  - 测试 `RuleCreatorScrollPerformanceTest.editorKeepsPerCardGraphicsLayersForCheapScrolling` 断言 `LSCard`/`StepThreeCardSegment` 保留 `clip(shape)` 层，防止再次误删。
- **验证**：全量 1532 项，仅既有 JDK 25 `UpdateNetworkTest` 失败，5 跳过；Debug APK 41.93 MB（2026-12-30 10:54:50），已通过 adb 安装到 M098FE（10:55:25）。按要求仅本地提交，未推送 GitHub。

### 2.35 保留外层层缓存 + 去内层嵌套层 / 子页 Haze 源（R54）

- **R53 安装后真机读取 `framestats`（只读）**：稳态滚动帧 UI 阶段约 3.9ms、整帧 8–10ms；设备 165Hz 帧间隔 6.06ms，因此每次快速滑动稳定掉帧；同时偶发 20–80ms 尖峰（新 item 进入视口时的组合/测量）。瓶颈是 UI 线程录制/合成，GPU HISTOGRAM 多数 1–3ms。
- **改动**：
  1. **外层层缓存保留**：`LSCard` 与 `StepThreeCardSegment` 的 `Modifier.clip(shape)` 保持不动（每张步骤卡/分段仍是独立 GraphicsLayer，滚动复用已录制 RenderNode）。
  2. **去内层嵌套 clip**：`RuleCreatorElements.ElementRuleCard` 去掉 `Modifier.clip(RoundedCornerShape(16.dp))` 与两个可点击行的 `.clip(RoundedCornerShape(12.dp))`，底色改为 `cardBg = choicePillBg.copy(alpha=.55).compositeOver(c.card)` 的不透明背景；`RuleCreatorPage` 第③步空态块同样用预合成不透明色、高级参数行去 clip。内层不再新增层，减少合成开销。
  3. **子页不挂 contentHaze**：`MainActivity` 把 `mainPage` 计算移到页面容器前，内容 Box 仅在 `appsTab || !mainPage` 时应用 `compatHazeSource(contentHaze)`；规则编辑等子页面隐藏了底部浮动导航与主页折叠标题，contentHaze 无消费者，不再挂载 HazeSourceNode/预绘制监听链路，使用子页自己的 SubpageHeader（且 `glassBlur=false`）。
  4. 保留 R51/R53 的 `itemsIndexed` 分段懒加载、`key(rule.id)`、`glassBlur=false`。
- **验证**：`RuleCreatorScrollPerformanceTest` 3/3（外层 `LSCard`/`.clip(shape)` 保留，内层 `cardBg` 无嵌套 clip）；全量 1532 项，仅既有 JDK 25 `UpdateNetworkTest` 失败，5 跳过；Debug APK 41.93 MB（2026-12-30 11:19:07），已 adb 安装 M098FE（11:19:42）。按要求仅本地提交，未推送 GitHub。
### 2.36 编辑器改用 verticalScroll 固定布局（R55）

- **根因再定位**：连续多次真机 `framestats` 显示快速滑动稳态帧 UI 阶段 3–4ms、整帧 8–10ms，且伴随 20–80ms 尖峰；编辑页只有 4 个重型表单区块（描述/匹配窗口/规则配置/最终操作），但一直使用 `LazyColumn`。`LazyColumn` 每次滚动都要按可见 item 范围重新执行布局测量与 item 组合/回收，重表单的可见节点数量大，165Hz（帧间隔 6.06ms）下每帧都超预算，快速滑动必然掉帧。
- **关键改动**：`RuleCreatorPage` 由
  ```kotlin
  LazyColumn(state = scroll, contentPadding = ..., verticalArrangement = Arrangement.Top) { item { ... } }
  ```
  改为
  ```kotlin
  Column(Modifier.weight(1f).verticalScroll(scroll).padding(...), verticalArrangement = Arrangement.spacedBy(LsSpace.card)) {
      LSCard { DescriptionSection(...) }
      LSCard { MatchWindowSection(...) }
      LSCard { /* ③ 规则配置：标题 + 元素规则 forEachIndexed + key(rule.id) */ }
      LSCard { FinalActionSection(...) }
  }
  ```
  `scroll` 由 `rememberLazyListState()` 改为 `rememberScrollState()`，`SubpageHeader`/`CollapsingTitle` 已支持 ScrollState（`progress` 走 `ScrollState` 分支）。`verticalScroll` 滚动时只改变滚动偏移/子项 placement，不重新测量/组合整棵表单树；编辑器元素通常只有 1–3 条，内容项固定数量很少，这正是 Compose 对小型静态表单推荐的模式。
- **层级与缓存**：第③步「规则配置」标题、添加按钮、空态/AND 提示与全部 `ElementRuleCard` 同处同一张 `LSCard` 内部，层级要求不变；每张 `LSCard` 与 `ElementRuleCard` 保留 `Modifier.clip(shape)` GraphicsLayer 缓存（R53 的真机 legacy jank 15% 明显优于 R54 去内层 clip 后的 63%，因此恢复内层 clip）；删除不再使用的 `StepThreeCardSegment`、LazyColumn/itemsIndexed 路径。子页面不挂 `contentHaze`（R54）与 `glassBlur=false` 保留。
- **验证**：`RuleCreatorScrollPerformanceTest` 3/3（断言 `rememberScrollState`/`verticalScroll`、无 `LazyColumn(`/`itemsIndexed`/`StepThreeCardSegment`、ElementRuleCard 位于第③步 LSCard 内、clip 层与 `glassBlur=false`）；全量 1532 项，仅既有 JDK 25 `UpdateNetworkTest` 失败，5 跳过；Debug APK 41.92 MB（2026-12-30 11:27:19），已 adb 安装 M098FE（11:27:51）。**用户真机确认该版本快速上下滑动流畅**；完整过程记录于 [POSTMORTEM_EDITOR_SCROLL_JANK.md](POSTMORTEM_EDITOR_SCROLL_JANK.md)。
### 2.37 滚动卡顿解决过程留档（R56）

- 新增 [docs/POSTMORTEM_EDITOR_SCROLL_JANK.md](POSTMORTEM_EDITOR_SCROLL_JANK.md)，记录完整链条：M098FE/165Hz 真机环境、多轮 `gfxinfo framestats` 数据、R49 单卡 / R51 分段 / R52 去层 / R53 层缓存 / R54 去内层 clip 的失败原因对照、LazyColumn 逐帧测量/组合 vs verticalScroll placement-only 的根因分析、R55 具体改法、用户真机确认与 6 条防复发清单。
- Fork 发布 `v2.6.204-fork.3`（R55 修复 + R56 留档；APK 本地 debug key 签名 5.98 MB，2026-12-30 12:18:35），README 更新日志增加该版本与复盘文档链接。
### 2.2 默认名称与草稿（R2）

- 新建规则页自动填名称「自定义规则N」：N 取最小未占用正整数，跨本机规则 `note` 与草稿名称去重（`CustomRuleSpecs.defaultRuleName` / `Store.nextCustomRuleName`）。
- **保存规则**不再因内容不完整而拦截：
  - 完整（校验全部通过 + 范围匹配已确认/不需要确认 + 编译成功）→ 编译为原生 GKD 规则写入 `gkd_local.json` 并启用（原有规则编辑时保留原开关状态，仅分类变化且原先开启时重新确认开启）。
  - 不完整或编译失败 → 原有原生规则（若是在编辑完整规则）先被移除，规格写入独立草稿文件 `custom_rule_drafts.json`；草稿**不进入 `gkd_local.json`**，因此引擎不会加载，无法启动。
- 自定义名单展示草稿：「未指定应用」分组（未选应用时）、「草稿 · 内容不完整，不能启动」、首条未完成原因、创建时间；无启用开关；支持编辑、删除；补全后保存转为原生规则并启用。

### 2.3 快照后处理调整（R4 / R5 / R6）

- 开启快照学习成功：不再弹「目标页面或弹窗出现时点「快照」，长按退出」；失败原因与无障碍门禁提示保留。
- 快照学习（学习模式，`recordingBatch == 0L`）保存成功后：
  - 停止学习（overlay 收起）；
  - Toast「快照已保存」（若截图失败附加 `LearningSnapshotStore.notice` 原因）；
  - 将 `MainActivity` 拉回前台（`NEW_TASK | SINGLE_TOP`，**不带** `open_learning_snapshot` extra）→ 回到之前的页面（通常为快照学习页），不进入快照点选界面；
  - 拉起失败时 Toast「快照已保存，请回羊跳跳查看」。
  - 连续录制 / AI 标记草稿等其它分支保持不变。
- 抓完快照切回应用后，仅对**本次抓到的快照**做一次性呼吸泛光：
  - `DirectMarkOverlay` 在保存成功分支写入 `LearningSnapshotStore.pendingHighlight = frame.savedAt`，并在拉起 `MainActivity` 的 Intent 中附带 `highlight_snapshot`（进程重建时由 `onCreate/onNewIntent` 读回）。
  - 快照列表仅在 `pendingHighlight != null`、宿主处于 RESUMED、且列表中出现该 `savedAt` 时开始动画：3 个 500ms 呼吸周期（共 3 秒），对应该条卡片显示「最新」小徽标并做**多层低透明度柔光叠加的泛光**（边缘向内衰减 + 轻微整体提亮 + 最大 1.015 倍缩放），不使用实心边框；结束后清除信号。
  - 其它返回前台、从桌面再次进入、列表刷新等均不再触发闪烁。

### 2.4 签名校验改动（R7）

- 移除 `SkipService.onServiceConnected` 中的官方证书闸门（原逻辑：`SignatureCheck.isOfficial` 不通过则 `signatureRejected = true`、写错误日志、Toast「此安装包不是官方发布，跳过功能已停用」、直接 return 不启动引擎）。
- 移除 `signatureRejected` 字段、诊断 `entryGate` 的 `signature_rejected` 分支、事件入口的 `if (signatureRejected) return`。
- 结果：任何签名（含自签名/重打包）构建都正常启用无障碍跳过功能。
- `SignatureCheck` 对象保留（`UpdateChecker` 仍用于校验下载的更新 APK）。

### 2.5 保存提示与命中 Toast（R8 / R9）

- **保存提示（R8）**：`RuleCreatorPage` 保存完整规则成功（新建或编辑）后不再弹出「规则已生效，类别也自动同步开启，现在去试试效果吧！」；仅当保存为草稿（`outcome.active == false`）时 Toast「已保存为草稿；内容完善后才能启用」。其它旧流程（旧多步录制、快照点选保存等）的提示保持不变。
- **命中 Toast（R9）**：
  - 「规则描述」区块新增「命中时 Toast 提示」开关（副标题「规则命中时弹出 Toast，显示当前规则名称」），默认关闭，存入 `CustomRuleSpec.toastOnMatch`；草稿/编辑往返保留。
  - 编译时仅在开启时写入 `_sheepskip.toastOnMatch = true`；`GkdRuleDocument.load` 解析为 `Rule.toastOnMatch`（`withMetadata` 也回写）。
  - 执行成功回调（`result.result && result.action != "none"`）里判断 `rule.toastOnMatch`：`Toast.makeText(..., rule.note.ifBlank { rule.groupName }.ifBlank { "自定义规则" }, Toast.LENGTH_SHORT).show()`；无障碍模式 `RuleEngine` 与自动化模式 `AutomationRuntime` 两处 `completed` 回调均接入；动作包括元素点击、坐标点击、返回按键。

### 2.6 规则快捷测试（R11）

- **入口**：规则创建/编辑页最底部（保存按钮下方）新增按钮「规则快捷测试」，附说明「勾选多个快照，用当前规则只校验元素识别，不执行最终操作」。无元素规则时点击提示「请先添加元素规则后再测试」。
- **选择快照**：打开「规则快捷测试 · 选择快照」瀑布流弹窗（2 列缩略图，复用快照选择器与勾选圆圈标记）：
  - 当前草稿已选匹配窗口/应用（`spec.pkg` 非空）时只列出该应用快照；未选应用时列出全部应用快照（卡片显示包名）。
  - 可多选/取消，显示「已选 N 张」、支持「清空」；底部「取消」「开始测试（N）」，未选时禁用。
- **测试执行**：点击「开始测试」后在后台线程逐张快照求值当前草稿（含未保存修改），不写入规则、不弹命中 Toast、不执行任何点击/触摸/返回动作，也不要求最终操作已配置。
- **结果弹窗**：标题「规则快捷测试结果」，显示规则名与说明「仅使用当前规则的元素条件匹配快照节点，不执行最终操作」；汇总「共 N 张快照 · 全部满足 X 张 · 未全部满足 N-X 张」；每张快照卡片：
  - 时间、包名与 Activity 末段、整体「全部满足 / 未全部满足」；
  - 若快照节点不完整提示「快照节点不完整，「不存在」类判断仅供参考」；
  - 逐条元素规则：✓/✗ + 规则名称 + 匹配方式 + 明细（存在/范围/宽高：「命中 N 个节点」或「未命中该元素」；不存在：满足显示「未出现该元素（满足不存在）」，不满足显示「该元素存在（不满足不存在）」；参数缺失/选择器无法编译显示具体错误）。
- **判定语义**：与运行时相同的元素条件选择器（`ElementSelectorBuilder.selectorFor`，不存在类仅用元素标识选择器）经 `SelectorCache.compile` 后，对快照节点树全部节点逐一 `match` 去重收集命中节点 id；`EXISTS / RANGE / HEIGHT / WIDTH` 命中 ≥1 即通过，`NOT_EXISTS` 命中 0 即通过；快照 `adapter.incomplete` 标记不完整。全部元素规则通过时该快照显示「全部满足」（AND）。

### 2.7 保存后停留页面（R12）

- 规则创建/编辑页点击「保存规则」或「保存修改」成功后**停留在当前页面**，不再自动跳回自定义名单；只有点击左上角返回（或系统返回）才退出页面。
- 保存后的页面身份转换（保证再次保存是“更新”而不是重复新建）：
  | 保存前 | 保存结果 | 保存后页面身份 |
  |---|---|---|
  | 新建规则 | 完整生效 | 切换为编辑刚生成的规则（标题变「编辑自定义规则」、按钮变「保存修改」），后续保存更新同一条规则 |
  | 新建规则 | 草稿 | 切换为编辑该草稿，后续保存更新同一条草稿 |
  | 编辑草稿 | 完整生效 | 草稿被删除并生成原生规则，切换为编辑该新规则 |
  | 编辑完整规则 | 修改后仍完整 | 保持编辑该规则（`id` 不变），无重复 |
  | 编辑完整规则 | 改为不完整 | 原规则被移除并存为草稿，切换为编辑该草稿 |
- 返回行为：保存后规格与已保存规格一致时直接退出；若保存后又做了未保存修改，返回仍弹「放弃未保存的修改？」确认框。
- 保存提示不变：完整规则保存静默（无「规则已生效」Toast），草稿保存提示「已保存为草稿；内容完善后才能启用」。

---

## 3. 技术方案

### 3.1 v2 数据模型（`customrule/CustomRuleSpec.kt`）

`@Serializable data class CustomRuleSpec`（第 9 行）：

| 字段 | 类型 | 说明 |
|---|---|---|
| `schemaVersion` | Int = 2 | 版本号 |
| `pkg` / `appName` | String | 目标应用（来自匹配窗口快照） |
| `name` / `remark` | String | 名称 / 备注 |
| `toastOnMatch` | Boolean = false | 命中时 Toast 提示当前规则名称（默认关闭） |
| `scopeConfirmed` | Boolean = false | 未识别 Activity 时已确认按应用范围匹配（持久化，重新进入仍勾选） |
| `skipType` | String | 沿用 `SkipType.key` |
| `resetMatch` | String = "activity" | 次数重置 |
| `matchWindow` | `SnapshotRef?` | 选中的匹配窗口快照：`savedAt/windowId/pkg/activityId/width/height` |
| `elements` | `List<ElementRule>` | 元素规则列表（AND） |
| `action` | `FinalAction` | `type: ActionType?`（CLICK/CLICK_NODE/CLICK_CENTER/LONG_CLICK/LONG_CLICK_NODE/LONG_CLICK_CENTER/SWIPE/BACK + 兼容 LEGACY_CLICK）、`targetElement: NodeIdentity?`、`point: NormPoint?`、`swipeStart: NormPoint?`、`swipeEnd: NormPoint?` |
| `config` | `ActionConfig` | `delayMs/maxCount/cooldownMs/matchTimeMs/matchDelayMs`（可空）+ `tapRoute: TapRoute` + `tapMillis: Long=120` + `swipeDirection: String="left"` + `swipeDurationMs: Long=300` |

- `ElementRule(id, name, element: NodeIdentity, mode: MatchMode, region: RegionRect?, compare: CompareOp?, value: Int?, selectorOverride: String? = null)`；`selectorOverride` 非 null 表示用户手动编辑的完整匹配条件（GKD 选择器），覆盖自动生成结果，此时不再要求 RANGE/HEIGHT/WIDTH 的自动参数。
- `NodeIdentity(snapshotSavedAt, windowId, nodeId, selector, bounds, className, text, viewId, desc)` —— `selector` 在选取时固化，运行时不依赖快照文件。
- `RegionRect(x1,y1,x2,y2,width,height)` 像素值（来自拖拽快照层）；`NormPoint(fx,fy)` 归一化比例。
- 校验 `CustomRuleSpecs.validate(spec)` 返回问题列表（用于草稿提示与“是否完整”判定）；默认命名 `CustomRuleSpecs.defaultRuleName(names)`。

### 3.2 选择器生成（`customrule/ElementSelectorBuilder.kt`）

- 优先级：包内 `vid`（由 `pkg:id/xxx` 或节点 `vid` 提取，去除纯数字/`0_resource_name` 等不稳定值）> 完整 `id` > `text` 精确 > `desc` > 类名 `name`。
- 转义：`\` 与 `"`；属性块格式 `[vid="..."]`。
- 若快照节点 `visibleToUser == "true"`，追加 `[visibleToUser=true]`；不可见容器不带可见性约束，仍可按存在性定位。
- 约束后缀（`selectorFor`）：
  - `RANGE` → `[left>=x1 && top>=y1 && right<=x2 && bottom<=y2]`
  - `HEIGHT` → `[height>v]` / `[height<v]` / `[height=v]`
  - `WIDTH` → `[width>v]` / `[width<v]` / `[width=v]`
  - `EXISTS` / `NOT_EXISTS` → 无后缀
- 多个属性块作用于同一节点（GKD 语义）。
- 去重/增强（R16）：`identity(node, pkg, tree)` 在以下情况追加参考约束——仅类名回退（如 `[name="android.widget.ImageView"]`，无论是否唯一）或同基础标识在 `tree` 中出现多次：`[width=W && height=H]`（框体尺寸）+ `[depth=D]`（目标层级，depth attr 或按 pid 链计算）；若在树中仍不唯一追加 `[index=I]`；仍不唯一追加 `[left=L && top=T]`。有稳定的 vid/id/唯一 text/desc 且不重复时不追加。`identityOf(..., tree)` 保存固化选择器；`RuleCreatorSnapshot` 传入 `layer.tree.nodes`。
- `effectiveSelector(rule)`：`selectorOverride != null` → 返回其 trim 文本；否则 `NOT_EXISTS` 用 `rule.element.selector`，其余用 `selectorFor(rule)`。编译器、校验、快捷测试统一使用该函数。

### 3.3 编译映射（`customrule/CustomRuleCompiler.kt`，`compile(spec, ruleId, createdAt, groupKey)`）

输入规格先过 `CustomRuleSpecs.validate`；产出**单规则的本机原生订阅文档**（`id = GkdRuleDocument.LOCAL_ID = -2`），再交由 `GkdRuleDocument.load` 自检。

| v2 规格 | 原生 GKD 规则字段 |
|---|---|
| 元素规则 `EXISTS` / `RANGE` / `HEIGHT` / `WIDTH` | `effectiveSelector(rule)` 加入 `matches` 条件段（目标之前） |
| 元素规则 `NOT_EXISTS` | `effectiveSelector(rule)`（默认元素标识，手动条件则用覆盖文本）加入 `excludeAllMatches` |
| 最终操作 `CLICK` 点击（@SerialName COORDINATE_CLICK） | `matches` 末位 = 根锚点 `[parent=null]`；`action = "clickCenter"`；`position = {left:"width * <fx 5位小数>", top:"height * <fy>"}`（快照点选的自定义位置按窗口比例换算） |
| 最终操作 `CLICK_NODE` 节点点击 | `matches` 末位 = `targetElement.selector`；`action = "clickNode"` |
| 最终操作 `CLICK_CENTER` 中心点点击（@SerialName CENTER_CLICK） | `matches` 末位 = `targetElement.selector`；`action = "clickCenter"`；**不写 `position`** → 原生按匹配节点矩形中心计算触摸坐标，走 `ClickCenter`（按 `learnedTap` 的 route/millis） |
| 最终操作 `LONG_CLICK` 长按（自定义坐标） | `matches` 末位 = 根锚点 `[parent=null]`；`action = "longClickCenter"`；`position = {left:"width * <fx>", top:"height * <fy>"}`（触摸长按 500ms） |
| 最终操作 `LONG_CLICK_NODE` 节点长按 | `matches` 末位 = `targetElement.selector`；`action = "longClickNode"` |
| 最终操作 `LONG_CLICK_CENTER` 中心点长按 | `matches` 末位 = `targetElement.selector`；`action = "longClickCenter"`；不写 `position`（触摸目标中心长按 500ms） |
| 最终操作 `SWIPE` 滑动（拖线两点） | `matches` 末位 = 根锚点 `[parent=null]`；`action = "swipe"`；`swipeArg = {start:{x:"screenWidth * <start.fx>", y:"screenHeight * <start.fy>"}, end:{x:"screenWidth * <end.fx>", y:"screenHeight * <end.fy>"}, duration: config.swipeDurationMs}`；`config.swipeDirection` 记录由两点算出的方向 |
| 最终操作 `BACK` 返回 | `matches` 末位 = `[parent=null]`；`action = "back"` |
| 最终操作 `LEGACY_CLICK` 元素点击（旧）（@SerialName ELEMENT_CLICK） | `matches` 末位 = `targetElement.selector`；`action = "click"`（可点节点 ACTION_CLICK，否则触摸中心） |
| 匹配窗口 | `activityIds = [activityId]`（为空则省略） |
| `config` | `actionDelay / actionMaximum / actionCd / matchTime / matchDelay`（为空则省略）；`resetMatch` |
| 触摸方式 | `_sheepskip.learnedTap = {route, millis}`（仅 `CLICK` / `CLICK_CENTER` / `LEGACY_CLICK` 写入；长按、滑动、返回不写） |
| 名称 / 备注 | `_sheepskip.note = name.trim()`、`_sheepskip.remark` |
| 编辑态真源 | `_sheepskip.builder = <CustomRuleSpec JSON>` |
| 身份/来源 | `_sheepskip.id = ruleId`、`source = "USER"`、`category` 由 `skipType` 映射（SPLASH→SPLASH；LOCAL_AD/SEGMENT_AD/FEATURE/OTHER→INAPP；其余→POPUP）、`type = skipType`、`appName`、`createdAt` |
| 分组 | 每个规则独立分组，`groupName = "自定义构建-<ruleId 末段>"`（仅用稳定时间戳，改名不换分组），`key = 0`，`rule.key = 0` |
| 命中提示 | `_sheepskip.toastOnMatch = true`（仅开启时写入；默认不写，加载回落 false） |
| 默认 | `fastQuery = false`；动作冷却缺省由原生加载器回落 1000ms |

**为什么这样映射**：
- `GkdNativeLoader` 以 `matches.last()` 为目标节点，前面为 AND 条件选择器；`excludeAllMatches` 任一命中即否决整条规则 → 对应“不存在”。
- `PropertySelector.isMatchRoot` 识别 `[parent=null]` 为根节点选择器；根节点矩形=窗口区域，`ClickCenter` 的 `position` 表达式按匹配节点矩形求值（`ActionPerformer.calculateActionPosition`）→ 比例坐标点击与纯“不存在+返回”触发锚点。
- 触摸路由：`GkdExecutionHost` 已把 `model.learnedTap` 注入 `TapContext`，`ClickCenter` 读取 route/millis（自动→特权输入优先，否则无障碍手势；GESTURE 仅手势；PRIVILEGED 失败不补点）。

### 3.4 存储与事务（`data/Store.kt`，`engine/GkdRuleDocument.kt`，`customrule/CustomRuleDraftStore.kt`）

**存储位置**：`dir = context.filesDir/sheepskip`（`Store.kt:184`）

| 文件 | 内容 | 是否可被引擎执行 |
|---|---|---|
| `gkd_local.json` | 完整原生规则（含 v2 编译后的规则及 `_sheepskip.builder`） | 是（经 `RuleRepository` → `GkdExecutionCatalog`） |
| `custom_rule_drafts.json` | 草稿数组 `CustomRuleDraft(id, createdAt, updatedAt, spec)` | 否（独立文件，不进入规则文档） |

**Store 新方法**（`Store.kt:591-699`）：
- `customRuleDrafts()` / `deleteCustomRuleDraft(id)`（委托 `CustomRuleDraftStore`，写入后递增 `CustomRuleDraftStore.revision` 供列表刷新）。
- `nextCustomRuleName()`：汇总本机 `USER/LEARNED` 规则 `note` 与草稿 `spec.name`，调用 `CustomRuleSpecs.defaultRuleName`。
- `saveCustomRuleV2(spec, editingRule: Rule? = null, editingDraftId: String? = null): CustomRuleSaveOutcome`（范围确认已持久化在 `spec.scopeConfirmed`，由 `CustomRuleSpecs.validate` 统一校验）：
  1. `CustomRuleSpecs.validate(spec)`；范围匹配确认（`activityId` 为空且 `matchTime<=0` 且未勾选确认 → 记问题）；编辑时禁止更换 `pkg`。
  2. 无问题 → `runCatching`：加 `localRulesLock`，读取 `gkd_local.json`；确定 `ruleId/createdAt/groupKey`（编辑原规则沿用原 `id/groupKey/creationTime`；草稿完成则 `user:<pkg>:<createdAt>`，冲突则时间戳递增，`groupKey` 取时间戳低位避开已占用）；`CustomRuleCompiler.compile`；`GkdRuleDocument.load(...).models.single()`；`rule.compile(); require(rule.valid)`；`GkdRuleDocument.replace` 写回并 `writeLocalRuleDocument`；新规则 `settings.enableConfirmedRule(rule, siblings)`，编辑规则仅在原来开启且 `skipType` 变化时重新确认；成功后删除对应草稿（若 `editingDraftId` 非空）→ 返回 `active=true`。
  3. 不完整/编译异常 → 若 `editingRule` 存在：`GkdRuleDocument.currentCustom` 校验一致性后从 `gkd_local.json` `replace` 移除该规则并原子写回（确保旧完整规则立即停止执行）；随后写草稿（`editingDraftId` 复用或新建 `draft:<UUID>`，保留原 `createdAt`；名称为空时用 `nextCustomRuleName()`），返回 `active=false` 与问题列表。
  4. 原生规则写入/移除后：`repo.reloadLocal()`、`publishLocalRules()`（更新 `AppState.userRules/learnedRules`），UI 侧再调用 `AutomationRuntime.reloadCurrentRules()`。
- 旧 `updateCustomRuleV2` 已合并入 `saveCustomRuleV2(editingRule=...)`。

**GkdRuleDocument 改动**（`GkdRuleDocument.kt`）：
- 第 66 行：`learnedTap` 不再只对 `RuleSource.LEARNED` 解析——任何带 `_sheepskip.learnedTap` 元数据的规则都会解析（`LEARNED` 无元数据时仍回落默认 `LearnedTap()`），使 USER 构建规则触摸配置生效。
- 新增 `customBuilder(rule): CustomRuleSpec?`（第 416 行）：从 `nativeRuleJson` 的 `_sheepskip.builder` 解析并缓存规格；旧自定义规则返回 null。
- `changeCustom`（第 433 行起）：`edit != null && customBuilder(current) != null` 时抛出「该规则由规则创建器创建，请使用规则创建器编辑」；`edit == null`（删除）仍放行，保证旧删除通道可用。
- `withMetadata` 保留 raw `_sheepskip` 中未知键（`builder`/`remark` 等），因此 `GkdRuleDocument.replace` 往返后编辑规格与备注不丢（`load` → `fromModels` → `withMetadata` 合并）。
- 命中提示：`load` 中 `toastOnMatch = meta?.get("toastOnMatch")?.jsonPrimitive?.booleanOrNull == true`（第 70 行）；`withMetadata` 在 `model.toastOnMatch` 为真时回写 `toastOnMatch: true`（第 264 行）。`Rule` 数据类末尾新增 `val toastOnMatch: Boolean = false`（`RuleModels.kt:510`）；`RuleCache` 未改格式，主订阅缓存规则该字段默认 false，仅本机原生文档规则携带该标记。

### 3.5 界面架构

| 文件 | 职责 |
|---|---|
| `ui/pages/RuleCreatorPage.kt`（828 行） | 入口页与状态容器：`RuleCreatorPage`（新建 / 编辑规则 / 编辑草稿分流，`editPkg/editRuleId/editDraftId`；`draftRevision` 驱动草稿重载）；`RuleCreatorContent`（草稿状态 `rememberSaveable(stateSaver=specSaver)`、picker/viewer 状态、选择回调 `onSnapshotPicked/onViewerConfirm`、模式切换 `changeMode`、范围查看 `openRangeViewer`、保存 `save()`；保存后不退出，`onPersisted` 同步编辑身份并回填规范化 `spec`）；`DescriptionSection`（含匹配窗口、命中提示开关）、`FinalActionSection`（原版 8 动作 + 滑动方向/时长 + 触摸配置）；未保存返回确认弹窗；底部保存栏（提示不完整原因但允许保存）；保存生效不再弹 Toast、仅草稿提示；`SnapshotPickerPurpose`、`ViewerRequest` 等内部状态类型 |
| `ui/pages/RuleCreatorElements.kt`（203 行） | `ElementRuleCard`：名称编辑、匹配方式下拉（`DropdownMenu`）、范围只读展示 + 重新选择、高度/宽度比较下拉 + 数值输入、可编辑匹配条件文本框（`selectorOverride` + 恢复自动）、删除；`creatorFieldColors()` |
| `ui/pages/RuleCreatorSnapshot.kt`（550 行） | `SnapshotPickerDialog`（快照瀑布流弹窗，2 列 StaggeredGrid）；`SnapshotThumbCard`（截图缩略图 / 节点布局兜底）；`SnapshotPickViewer`（全屏选点：ELEMENT/RANGE/POINT 三态，Canvas 绘制截图+节点框/拖拽框/十字，pointerInput 映射回快照像素，层级切换，`重新选择`/`确定`）；`BuilderPillButton` |
| `customrule/SnapshotHitPicker.kt`（48 行） | 纯逻辑命中集合：`hitsAt`（可见、非 editable、宽高>0、包含点）；`fineToCoarse`（面积升序，同面积深度降序、id 降序）；`orderedHits`；`orderedAncestors`（已有目标回显时祖先链按同一排序） |
| `MainActivity.kt` | 新增 `showRuleCreator`、`ruleCreatorEditPkg`、`ruleCreatorEditId`、`ruleCreatorEditDraftId` 状态；`extraPage = 14` 分支渲染 `RuleCreatorPage`；`mainPage` 判定排除、BackHandler 复位；`CustomRulesPage` 接入 `onEditBuilder/onEditDraft`；RulesPage 学习页接入 `onCreateCustomRule`；`RuleCreatorPage` 传入 `onPersisted` 同步编辑身份（不关闭页面，退出只走 `onBack`） |
| `RulesPage.kt` | 自定义规则子页：快照学习卡片下方新增 `AddActionButton("创建自定义规则", onCreateCustomRule)`；`RulesPage` 新增 `onCreateCustomRule: () -> Unit = {}` 参数；快照学习开启失败路径由 `.fold(...)` 改为 `.onFailure { ... }`（移除成功 Toast） |
| `CustomRulesPage.kt` | 收集 `CustomRuleDraftStore.revision` 并异步加载草稿；合并草稿与原生规则到同一包分组（空 pkg 有草稿时显示「未指定应用」）；包行统计含草稿；草稿行展示「草稿 · 内容不完整，不能启动」+ 首条问题 + 编辑/删除（无开关）；新增 `onEditDraft` 回调；删除草稿确认弹窗；编辑按钮：`GkdRuleDocument.customBuilder(rule) != null` → `onEditBuilder(rule)`，否则旧流程 |
| `SavedLearningControls.kt` | 见 3.6 |

**入口数据流**：`RulesPage`「创建自定义规则」→ `MainActivity` `showRuleCreator=true`（extra=14）→ `RuleCreatorPage`（新建 `initial = CustomRuleSpecs.newDraft().copy(name = store.nextCustomRuleName())`）→ 保存 → `Store.saveCustomRuleV2` → 草稿提示（生效静默）→ `onPersisted` 同步编辑身份、留在页面 → 左上角/系统返回调用 `onBack` 退出页面。

### 3.6 快照流程与高亮实现

- **`ai/DirectMarkOverlay.kt`**：`capture()` 成功回调中，`if (learningMode && recordingBatch == 0L)` 分支：
  - `stop("快照已保存")`；构造 `message = "快照已保存；$notice"` 或 `"快照已保存"`，`Toast.makeText(service, message, LENGTH_LONG).show()`；
  - `LearningSnapshotStore.pendingHighlight.value = frame.savedAt`；`service.startActivity(Intent(service, MainActivity::class.java).putExtra("highlight_snapshot", frame.savedAt).addFlags(NEW_TASK or SINGLE_TOP))`；失败分支清空 `pendingHighlight` 并 `hint("快照已保存，请回羊跳跳查看")`；
  - `return@captureMarkedFrame`。不传 `open_learning_snapshot`。`MainActivity.readDirectMarkDestination` 对该 extra 的处理仍保留（当前无发送方），手动打开快照入口仍使用 `snapshotAt`。
- **`engine/LearningSnapshotStore.kt`**：companion 新增 `val pendingHighlight = MutableStateFlow<Long?>(null)` —— 抓完快照的一次性点亮信号（与 `revision/notice/openSnapshot` 并列）。
- **`MainActivity.kt`（Intent 读回）**：`readDirectMarkDestination` 读取 `highlight_snapshot` long extra → 写入 `LearningSnapshotStore.pendingHighlight` 并移除 extra；`onCreate` 与 `onNewIntent` 都调用该方法（进程被杀后重建也能收到信号）。
- **`ui/pages/SavedLearningControls.kt`**：
  - `LearningCard` 新增参数 `highlight: Float = 0f, latest: Boolean = false`：外层 `Box` 通过 `Modifier.graphicsLayer { scale = 1 + 0.015f * highlight }` 轻微缩放；内部保持 `LSCard(padding = 0.dp)` 原结构（布局单测依赖该字面量）；当 `latest` 时在标题行加 `TinyBadge("最新", color = accentText.copy(alpha=.18f), textColor = accentText)`。
  - 泛光（非实心边框）：`if (latest && highlight > 0.01f)` 时叠加一层 `Canvas(Modifier.matchParentSize())`：先画整体低透明度提亮 `drawRoundRect(alpha = 0.045f * glow)`，再按 5 层由宽到窄的低透明度圆角描边叠加（宽 12/9/6/3.5/1.5dp，alpha 0.055/0.085/0.12/0.16/0.18，全部乘 `glow`），形成边缘向内衰减的柔光泛光；不再使用 `border`。
  - `SavedLearningControls`：`val pendingHighlight by LearningSnapshotStore.pendingHighlight.collectAsState()`；用 `LifecycleEventObserver` 维护 `resumed = lifecycle.currentState.isAtLeast(RESUMED)`（不使用 `repeatOnLifecycle` 反复触发）。
  - `frames = rows.orEmpty()`；`highlightReady = pendingHighlight != null && frames.any { it.savedAt == pendingHighlight }`；
  - `LaunchedEffect(pendingHighlight, highlightReady, resumed)`：仅当 `pendingHighlight != null && resumed && highlightReady` 时 `highlightAt = target`，`Animatable(0f)` 执行 `repeat(3) { animateTo(1f, tween(500ms, FastOutSlowInEasing)); animateTo(0f, tween(500ms)) }`（合计 3s）；`finally { highlightAt = null; if (pendingHighlight.value == target) pendingHighlight.value = null }`，因此只在「抓完快照回到应用」时闪烁一次，后续进入不再触发；
  - 列表 item 中 `highlighted = saved.savedAt == highlightAt`，传入 `highlight = if (highlighted) pulse.value else 0f, latest = highlighted`。
- **`SkipService.kt`**：移除签名闸门（详见 2.4）；`onServiceConnected` 现在直接进入原有初始化流程；`Toast` import 仍用于其它提示。

### 3.7 新增单测

| 文件 | 数量 | 覆盖 |
|---|---|---|
| `customrule/CustomRuleBuilderTest.kt` | 17 | 选择器生成优先级/转义；5 种匹配方式 × 中心点点击的编译与元数据往返；自定义坐标点击/长按根锚点+position；中心点点击/长按无 `position`；节点点击/节点长按；滑动拖线两点编译 `swipeArg`、方向计算、时长校验；旧枚举序列化名兼容；`selectorOverride` 校验/编译/不存在覆盖；类名 `ImageView` 选择器追加尺寸/层级/index/位置并保持唯一且可编译；默认命名序号；替换/删除保护；`GkdExecutionCatalog.hasMatchDemand`；`toastOnMatch`；`scopeConfirmed` 持久化与校验 |
| `customrule/CustomRuleDraftStoreTest.kt` | 2 | 草稿保存/更新/删除/磁盘重载；损坏文件容错 |
| `customrule/SnapshotHitPickerTest.kt` | 4 | 浅层小徽标 vs 深层大容器命中排序；深层小内容可达；不可见/可编辑/零尺寸/范围外排除；初始祖先候选细→粗排序 |
| `customrule/RuleQuickTestTest.kt` | 4 | 快捷测试引擎：五种匹配方式在快照树上的求值（不依赖最终操作）、全部满足与快照不完整标记、空元素列表不通过、`selectorOverride` 手动条件驱动且跳过模式参数 |
| `SettingsLayoutTest.kt`（修改） | — | 移除 `signature_rejected` 诊断断言；断言快照学习完成分支不再含 `open_learning_snapshot` 与「正在打开本机副本」 |

### 3.8 命中 Toast 执行链路（R9）

- `Rule.toastOnMatch`（`engine/RuleModels.kt:510`，默认 false）由 `GkdRuleDocument.load` 从 `_sheepskip.toastOnMatch` 解析；编译端 `CustomRuleCompiler.kt:73` 在开启时写入。
- 无障碍路径：`engine/RuleEngine.kt:229` 的 `completed` 回调在 `result.result && result.action != "none"` 通过后进入 `post { ... }`，若 `rule.toastOnMatch` 为真则 `Toast.makeText(service, rule.note … , LENGTH_SHORT).show()`，与命中记录/HIT 写入同一主线程时机。
- 自动化（特权输入）路径：`priv/AutomationRuntime.kt:453` 的 `completed` 回调 `handler.post { ... }` 中同样判断 `rule.toastOnMatch` 并弹 Toast。
- Toast 文案优先级：`rule.note` → `rule.groupName` → `"自定义规则"`；仅规则创建器 v2 规则可设置该标记，旧规则/订阅规则 `toastOnMatch=false` 不会弹。
- 保存提示：`ui/pages/RuleCreatorPage.kt` 的 `save()` 成功分支仅 `!outcome.active`（草稿）时 Toast「已保存为草稿；内容完善后才能启用」；生效时静默并停留页面（见 3.11）。

### 3.9 最终动作语义（R10 / R14 → R15）

- `ActionType`（`CustomRuleSpec.kt`）：`@SerialName("COORDINATE_CLICK") CLICK("点击")`（自定义坐标点击）、`CLICK_NODE("节点点击")`、`@SerialName("CENTER_CLICK") CLICK_CENTER("中心点点击")`、`LONG_CLICK("长按")`（自定义坐标长按）、`LONG_CLICK_NODE("节点长按")`、`LONG_CLICK_CENTER("中心点长按")`、`SWIPE("滑动")`、`BACK("返回")`、`@SerialName("ELEMENT_CLICK") LEGACY_CLICK("元素点击（旧）")`（兼容旧草稿，仅现有规则为该类型时显示）。
- `FinalAction` 字段：`targetElement`（节点类动作 / 旧元素点击）、`point`（CLICK / LONG_CLICK 自定义坐标，归一化比例）、`swipeStart` / `swipeEnd`（SWIPE 拖线两点，归一化比例）；`ActionConfig.swipeDirection` 记录方向（由 `CustomRuleSpecs.swipeDirectionOf(start,end)` 计算：|dx|≥|dy| 取左右，否则上下）、`swipeDurationMs` 默认 300。
- 校验（`CustomRuleSpecs.validate`）：CLICK / LONG_CLICK 必须有 `point`（0..1）；SWIPE 必须有 `swipeStart`、`swipeEnd`、不同点，方向合法、时长 50..2000；CLICK_NODE / CLICK_CENTER / LONG_CLICK_NODE / LONG_CLICK_CENTER / LEGACY_CLICK 必须有 `targetElement`；BACK 无需目标。`tapMillis` 1..499 仅校验 CLICK / CLICK_CENTER / LEGACY_CLICK。
- 编译（`CustomRuleCompiler`）：目标/动作/附加字段与 3.3 表一致。CLICK、LONG_CLICK、SWIPE、BACK 的 `matches` 末位为根锚点 `[parent=null]`；节点类与旧元素点击末位为 `targetElement.selector`。根锚点使 `position` 以窗口 width/height 换算（自定义坐标比例），SWIPE 的 `swipeArg` 用 `screenWidth * fx` / `screenHeight * fy` 表达式；`learnedTap` 仅 CLICK / CLICK_CENTER / LEGACY_CLICK 写入。
- 原生执行语义（`li/gkd/app/matching/action/ActionPerformer.kt`）：
  - 点击 → `ClickCenter`（根节点 rect=窗口，position 按宽高比例求值），触摸路由由 `TapContext`（learnedTap route/millis）决定，经 transport/特权输入/无障碍手势执行；
  - 长按 → `LongClickCenter`（根锚点 + position，`LONG_DURATION = 500ms`，不走 learnedTap 路由）；
  - 中心点点击 → `ClickCenter`（目标元素无 position → `calculateActionPosition` 返回节点矩形中心），走 learnedTap；
  - 中心点长按 → `LongClickCenter`（目标元素中心，500ms）；
  - 节点点击/节点长按 → `ACTION_CLICK` / `ACTION_LONG_CLICK`（`clickNode` / `longClickNode`）；
  - 旧元素点击 → `Click`（可点走 ACTION_CLICK，否则触摸中心）；
  - 滑动 → `Swipe`：`swipeArg.start/end` 用屏幕宽高比例表达式求值（`screenSize`），经 transport/特权/手势执行 `swipeArg.duration`；
  - 返回 → 系统返回。
- UI（`RuleCreatorPage.FinalActionSection`）：8 个动作芯片（3 列），`LEGACY_CLICK` 仅旧规则显示；`CLICK/LONG_CLICK` 按钮为「设置点击位置/设置长按位置」，进入快照展示界面 POINT 模式点选坐标（不渲染节点边框）；`SWIPE` 按钮为「设置滑动线」，进入新增 SWIPE 模式拖线选起点/终点，实时显示方向与两点百分比，支持「重新选择」；节点类动作按钮为「设置目标」走元素选点；摘要分别显示坐标百分比、目标元素、滑动方向与起止点；SWIPE 显示方向（只读，由划线得出）与时长输入；触摸方式仅 CLICK / CLICK_CENTER / LEGACY_CLICK 显示。
- 快照展示界面新增 `SnapshotPickMode.SWIPE` 与 `SnapshotPickResult.Swipe(start,end,direction)`；`SnapshotPickViewer` 增加 `initialSwipeStart/initialSwipeEnd`，拖动实时画线、圆点起点/终点与方向文字；`ViewerRequest.PickSwipe` 保存两点与方向到 `FinalAction`/`ActionConfig`。
- 兼容：旧草稿反序列化 `ELEMENT_CLICK→LEGACY_CLICK`、`CENTER_CLICK→CLICK_CENTER`、`COORDINATE_CLICK→CLICK`；`oldActionEnumSerialNamesStillDecode` 锁定。

### 3.10 规则快捷测试实现（R11）

- `customrule/RuleQuickTest.kt`（72 行）：`ElementTestResult(name, mode, matched, matchedCount, error)`、`SnapshotTestResult(savedAt, pkg, activityId, incomplete, elements)`（含 `allMatched`/`passedCount`）；`RuleQuickTest.evaluate(spec, snapshot)`：
  - 用 `AiSnapshotAdapter(snapshot.tree)` 适配快照节点树；每次求值新建适配器。
  - 每条元素规则先检查参数完整性（元素未选 / RANGE 缺范围 / 宽高缺比较方式或数值 → 该项 `error` 对应文案，不通过）；`NOT_EXISTS` 取 `element.selector`，其余取 `ElementSelectorBuilder.selectorFor(rule)`。
  - `SelectorCache.compile(selectorText)`；失败则 `error = "选择器无法编译"`；成功则遍历 `snapshot.tree.nodes` 执行 `compiled.match(node, adapter, MatchOptions(false))`，把返回目标 id 去重收集：`NOT_EXISTS` 通过条件为集合为空，其余为集合非空；`matchedCount = ids.size`。
  - 结果记录 `adapter.incomplete`（快照节点树不完整），不读取/不修改 `spec.action`；函数为纯本地只读。
- `ui/pages/RuleTestDialogs.kt`（241 行）：
  - `SnapshotMultiPickerDialog(pkg, appName, onDismiss, onConfirm)`：与单张选择器相同的快照加载逻辑（过滤录制记录与 `pkg`），`selected: Set<Long>` 多选状态，2 列 `LazyVerticalStaggeredGrid`，复用 `SnapshotThumbCard(selected=...)` 绘制右上角勾选圆圈；已选计数/清空；「开始测试（N）」按列表顺序回传所选 `LearningSnapshot`。
  - `RuleTestResultDialog(ruleName, results, onDismiss)`：汇总条 + `LazyColumn`（`lazyListItems`）逐快照卡片，展示时间/包名/Activity、整体满足状态、不完整提示、逐元素 ✓/✗ 与明细；关闭按钮。
- `ui/pages/RuleCreatorSnapshot.kt`（570 行）：`SnapshotThumbCard` 改为 `internal` 并新增 `selected: Boolean? = null`（非空时显示右上角圆形勾选标记，选中为 accent 底 + Check 图标）；`formatSnapshotTime` 改为 `internal` 供结果弹窗复用。
- `ui/pages/RuleCreatorPage.kt`（828 行）：新增状态 `showTestPicker / testResults: List<SnapshotTestResult>? / testing / testError`；`runQuickTest(snapshots)` 在 `Dispatchers.Default` 逐张 `RuleQuickTest.evaluate`，完成后 `testResults` 展示结果弹窗；底部保存按钮下方新增 `BuilderPillButton("规则快捷测试", …)`、说明文案与错误提示；无元素规则时禁止打开选择器并提示；测试选择器/结果对话框挂在页面末尾。

### 3.12 匹配条件文本框显示/编辑实现（R13）

- 模型：`ElementRule.selectorOverride: String? = null`（`CustomRuleSpec.kt:98-99`）；非 null 即手动覆盖完整匹配条件（即使为空白也视为手动，校验报「匹配条件不能为空」）。
- 生效选择器：`ElementSelectorBuilder.effectiveSelector(rule)`（`ElementSelectorBuilder.kt:88`）：override 非 null 取其 trim；否则 `NOT_EXISTS` 用 `rule.element.selector`，其余用 `selectorFor(rule)`。`CustomRuleCompiler`（matches 条件段 / excludeAllMatches）、`RuleQuickTest.evaluate`、`CustomRuleSpecs.validate` 统一使用它；`selectorOverride != null` 时跳过 RANGE/HEIGHT/WIDTH 自动参数校验。
- UI：`RuleCreatorElements.ElementRuleCard` 底部新增 `OutlinedTextField`（label「匹配条件（GKD 选择器，可编辑）」，value = `effectiveSelector(rule)`，onValueChange 写 `selectorOverride`，2–5 行）；`customSelector=true` 时显示「已手动编辑匹配条件；切换匹配方式/参数会恢复自动生成」与「恢复自动」；`RuleCreatorPage` 在切换匹配方式（`changeMode`）、切换比较方式、修改数值、重新拖拽范围（`onViewerConfirm` SelectRange）时清空 `selectorOverride = null` 恢复自动生成。
- 编译/快捷测试对空白手动条件给出明确错误，不会生成空选择器。

### 3.13 草稿切换、返回路径与范围确认持久化（R17–R19）

- `customrule/RuleCreatorHandoff.kt`（33 行，新增）：`Saved(rule, at, fromDraftId)` 短时缓存（默认 15 秒有效）：
  - `remember(rule, fromDraftId)`：`Store.saveCustomRuleV2` 在草稿补全生效、调用 `drafts.delete(editingDraftId)` 之前调用，登记 `draftId → 新规则`；UI 保存成功后同样以 `fromDraftId = editingDraftId` 再登记一次。
  - `recent(pkg, id)`：规则分支查不到规则时作为兜底；`savedFromDraft(draftId)`：草稿分支发现草稿已被删时返回刚生成的规则。
- `ui/pages/RuleCreatorPage.kt`：
  - 草稿分支 `draft == null` 时先查 `RuleCreatorHandoff.savedFromDraft(editDraftId)`，命中则 `LaunchedEffect { onPersisted(savedRule.pkg, savedRule.id, null) }` 自动切到新规则编辑态，渲染「正在打开已保存的规则…」而不是错误；
  - 规则分支 `rule == null` 时用 `RuleCreatorHandoff.recent(editPkg, editRuleId)` 兜底；仍缺失时显示「正在读取规则…」，`LaunchedEffect` 在 `Dispatchers.IO` 调用一次 `repo.reloadLocal()` 后若仍不存在才显示「未找到这条规则，可能已被删除。」；
  - `CustomRuleSpec.scopeConfirmed` 替代页面局部 `scopeConfirmed` 状态：DescriptionSection 复选框绑定该字段，保存规格时随之持久化；`PICK MatchWindow` 更换快照时重置 `scopeConfirmed = false`。
- `data/Store.kt`：`saveCustomRuleV2` 移除 `scopeConfirmed` 参数（改由 `CustomRuleSpecs.validate(spec)` 读取 `spec.scopeConfirmed` 校验）；此前的 `if (...) issues += "请确认按应用范围匹配"` 移入 `CustomRuleSpecs.validate`。
- `CustomRuleSpec.kt`：新增 `scopeConfirmed: Boolean = false`；`validate` 在 `matchWindow.activityId` 为空且 `matchTimeMs<=0` 且未勾选时给出「请确认按应用范围匹配」。
- `MainActivity.kt` / `CustomRulesPage.kt`：新增 `customListPkg`（`rememberSaveable`），`CustomRulesPage(selectedPkg = customListPkg, onSelectPkg = { customListPkg = it })`；包内规则页点击进入时保持该值，返回后恢复到该应用的规则列表页；`CustomRulesPage` 内部 `selected` 改为受控 `selectedPkg`，`back()` 在应用层调用 `onSelectPkg(null)` 回到自定义名单根页，在根页调用 `onBack()` 退出。

### 3.14 自定义名单导入导出实现（R20）

- 新增 `customrule/CustomRuleTransfer.kt`（20 行）：`EXPORT_SUBSCRIPTION_ID = 2_026_122_901L`、`EXPORT_NAME = "羊跳跳自定义规则"`；`buildExport(models: List<Rule>): String` 要求非空，按 `pkg to id` 去重后调用 `GkdRuleDocument.fromModels(unique, id = EXPORT_SUBSCRIPTION_ID, name = EXPORT_NAME).toString()` 输出 GKD 兼容订阅 JSON。
- `ui/pages/CustomRulesPage.kt`：
  - 新增 `exportLauncher`（`StartActivityForResult` → 回调中在 `Dispatchers.IO` 调 `CustomRuleTransfer.buildExport(rules)`，以 `contentResolver.openOutputStream(uri, "wt")` 写入 UTF-8，成功后设置 `transferMessage` 并 Toast；失败提示「导出失败：…」并清空 `pendingExportRules`）。
  - 新增 `importLauncher`（读取所选 URI 文本 `transferBackup.readDocument(uri)` → `pendingImportText`；失败提示「读取文件失败：…」）。
  - 新增 `launchExport(rules)`（生成默认文件名「羊跳跳-自定义规则-yyyyMMdd-HHmmss.json」、`type = RuleBackup.MIME`）与 `launchImport()`（`ACTION_OPEN_DOCUMENT`、`type = */*`）。
  - 列表顶部新增「导入」「导出」按钮；导出弹窗（全选 + 按应用行 + 复选框 + 规则条数，`LsAlertDialog`），导入弹窗（`LaunchedEffect(importText)` 在 IO 收集已安装包 + `RuleBackup.knownPackages(repo.nativeSnapshot())`，在 Default 调 `parseBackup`；`acceptPartial` 复选；确认后 `store.importNativeRules(pp.nativeRulesText)` + `repo.reloadLocal()` + `AppState` 规则刷新 + `AutomationRuntime.reloadCurrentRules()`）。
  - 新增 `transferMessage` / `pendingExportRules` / `showExportPicker` / `exportSelected` / `pendingImportText` 状态与 `context = LocalContext.current`、`transferBackup = remember { RuleBackup(context) }`。
- 复用既有 `RuleBackup.parseBackup(text, knownPackages)`：GKD 原生订阅（`GkdRuleDocument.isNative`）、羊跳跳备份（`app == "sheepskip"`）、李跳跳规则库（`LttNativeImport.parse`）都归一为 `Parsed(learned, user, nativeRulesText, sourceLabel, issues, notices, ...)`；导入只消费 `nativeRulesText`，不调用 `applyBackup`，因此不改设置与分类开关。
- `Store.importNativeRules(text)` 内部 `GkdRuleDocument.merge(readNativeRuleDocument(), GkdRuleDocument.parse(text))` → `writeLocalRuleDocument` → `repo.reloadLocal()`，与导入弹窗后续显式 reload 幂等。
- 单测：`CustomRuleBuilderTest.exportBuildsGkdCompatibleConfigWithMultipleAppsAndRoundTrips`——编译 Demo / Other 两个应用各一条规则，`buildExport` 后 `GkdRuleDocument.parse`、`isNative`、`load` 校验两条规则、`pkg`/`id`、builder 元数据（动作类型、`toastOnMatch`、元素列表）往返保留，`merge(empty, root)` 后仍为 2 条。

### 3.11 保存后停留页面实现（R12）

- `customrule/CustomRuleDraftStore.kt`：`CustomRuleSaveOutcome` 新增 `spec: CustomRuleSpec? = null`（实际落盘的规范化规格）。
- `data/Store.kt:672`（生效）/`:695`（草稿）：`saveCustomRuleV2` 返回 `CustomRuleSaveOutcome` 时分别带 `spec = normalized`（名称/备注已 trim）与 `spec = draftSpec`（草稿名为空时已补默认名）。
- `ui/pages/RuleCreatorPage.kt`：
  - `RuleCreatorPage` 参数移除 `onSaved`，新增 `onPersisted: (pkg: String?, ruleId: String?, draftId: String?) -> Unit`（MainActivity 传入更新 `ruleCreatorEditPkg/Id/DraftId`，不改变 `showRuleCreator`）。
  - `RuleCreatorPage` 收集 `CustomRuleDraftStore.revision`，`remember(editDraftId, draftRevision)` 重载草稿，使同一草稿再次保存后 `initial` 同步更新。
  - `save()` 成功后：`outcome.spec` 回填 `spec` 状态（消除 trim 引起的假脏标记）；若 `!outcome.active` 弹草稿 Toast 并 `onPersisted(null, null, draft.id ?: editingDraftId)`；若生效则 `onPersisted(savedRule.pkg, savedRule.id, null)`；**不再调用退出回调**。
  - 父状态变化驱动 Page 切换到对应分支（编辑规则 / 编辑草稿）并使用新 key 重建 `RuleCreatorContent`，`initial` 为已保存规格；编辑现有规则时 `repo.localDocuments` 更新刷新 `Rule.editing`/`initial`，后续保存始终走 `editingRule` 更新同一 id。
  - 退出仅由 `SubpageHeader` 左上角返回 / 系统返回触发 `requestBack` → `onBack`（若保存后又有未保存修改仍弹放弃确认）。
- `MainActivity.kt`：`RuleCreatorPage(...)` 传 `onPersisted = { pkg, ruleId, draftId -> ruleCreatorEditPkg = pkg; ruleCreatorEditId = ruleId; ruleCreatorEditDraftId = draftId }`；移除原 `onSaved` 关闭页面的逻辑。
- 单测 `RuleQuickTestTest.kt`（3 项）：① 五种匹配方式求值（存在/不存在/范围/高度/宽度、缺失参数报错、计数值）且 `action` 为空也能测试；② 全部满足与 `complete=false` 快照的 `incomplete` 标记；③ 空元素规则不通过。

---

### 3.15 模糊文本与快照 Activity 识别实现（R21–R22）

- `customrule/CustomRuleSpec.kt`：`MatchMode` 新增 `FUZZY_TEXT("模糊文本")`；`ElementRule` 新增 `keyword: String? = null`（@Serializable 默认 null，旧草稿/旧规则可解码）；`CustomRuleSpecs.MAX_KEYWORD = 50`；`validate` 的 `when (rule.mode)` 增加 `FUZZY_TEXT` 分支（trim 后为空报「$label 请输入模糊匹配关键字」，超长报超限）；仅在 `selectorOverride == null` 时校验。
- `customrule/ElementSelectorBuilder.kt`：新增 `keywordText(value)`（trim + 连续空白压缩为单空格）；`selectorFor` 对 `FUZZY_TEXT` 追加 `[text*="${escape(keywordText(rule.keyword))}"]`；`text*=` 为 GKD 选择器内置包含运算符（`CompareOperator.kt`），无需改引擎。
- `ui/pages/RuleCreatorElements.kt`：`ElementRuleCard` 新增 `onKeywordChange: (String) -> Unit` 参数；`when (rule.mode)` 增加 `FUZZY_TEXT` 分支，显示说明文字与 `OutlinedTextField`（label「模糊匹配关键字」，placeholder「例如：跳过」，`isError = keyword.isNullOrBlank()`，输入 `take(CustomRuleSpecs.MAX_KEYWORD)`）。
- `ui/pages/RuleCreatorPage.kt`：`changeMode` 切到 `FUZZY_TEXT` 时保留已有 keyword，否则预填 `item.element.text ?: item.element.desc ?: item.keyword`，并清 `selectorOverride`；`ElementRuleCard` 调用处新增 `onKeywordChange = { text -> spec = spec.copy(elements = ... item.copy(keyword = text, selectorOverride = null) ...) }`。
- `SkipService.kt`（约 1237 行）：`e.enqueueNativeEvent(event) { pkg, cls -> cls?.takeIf { pkg != null && (isDeclaredActivity(pkg, it) || WindowPageClass.isPage(pkg, it, declared = false)) } }`，使快照页面提示（`snapshotHint.observe` / `learning.observe`）与运行时 `verifiedActivity` 使用同一套页面类判定。
- `engine/RuleEngine.kt`：`markedActivity` 把原三级取值链记为 `confirmed`，最终 `activity = confirmed ?: currentActivity?.takeIf { currentActivityPkg == pkg && focused(windowId) && learningPageAllowed(pkg, it, service.packageName) }`；弹窗/浮层窗口事件类名不是页面类、或快照开始时没有新窗口事件时，用引擎已确认的页面 Activity 兜底。
- 单测：`CustomRuleBuilderTest.fuzzyTextModeValidatesKeywordAndCompilesTextContainsSelector`（空关键字校验、自动生成带转义的 `[text*=...]`、编译后 `contextSelectors` 命中、元数据往返保留 keyword、手动覆盖优先）；`CustomRuleBuilderTest.exportedRuleWithoutActivityCompilesAppScopedAndCrossPackageActivityScopesIt`（复现导出配置里「关闭明日提示」的规则：无 activity 可编译；跨包 MainActivity 写入 `activityIds` 后可编译）；`SnapshotLearningTest.crossPackageMainActivityIsKeptForSnapshotPageHintsAndDialogHandoff`（跨包 MainActivity 通过 `learningPageAllowed` 与 `WindowPageClass.isPage`，快照提示与弹窗继承保留该 Activity）。

---

### 3.16 手动 Activity 列表与矩形快照悬浮窗实现（R23–R24）

- `customrule/CustomRuleSpec.kt`：`CustomRuleSpec` 新增 `activityIds: List<String> = emptyList()`（@Serializable 默认空列表，旧草稿/旧规则可解码）；`CustomRuleSpecs` 新增 `MAX_ACTIVITIES = 12`、`MAX_ACTIVITY_LENGTH = 200`、`parseActivityLines(text)`（按 `[\r\n,，;；]+` 拆分、trim、去空、distinct）与 `effectiveActivityIds(spec)`（手填列表优先，否则回退 `matchWindow.activityId`）；`validate` 校验手动项长度/不能含空白/最多 12 个，并用 `effectiveActivityIds(spec).isEmpty()` 判定是否要求「请确认按应用范围匹配」。
- `customrule/CustomRuleCompiler.kt`：`activityIds` 由 `CustomRuleSpecs.effectiveActivityIds(spec)` 生成原生 `activityIds` JSON 数组（多个页面）；为空时不写该字段（应用范围匹配）。
- `ui/pages/RuleCreatorPage.kt`：`needsScopeConfirm` 改用 `effectiveActivityIds(spec).isEmpty()`；`PICK MatchWindow` 切到不同应用时 `activityIds = emptyList()`；`DescriptionSection` 新增多行 `OutlinedTextField`（本地原始文本状态 `activityText`，onValueChange 写入 `spec.copy(activityIds = CustomRuleSpecs.parseActivityLines(text))`，避免回车被即时规范化吞掉）、快照识别页面行与「填入」按钮、supportingText 显示当前生效列表；范围确认提示文案更新为「未限定页面 Activity（快照未识别且未手动填写），将按应用范围匹配。」
- `engine/RuleEngine.kt`：新增只读 `internal fun displayActivity(): String? = currentActivity?.takeIf { it.isNotBlank() }`（读取引擎已确认的当前页 Activity，不抓树、不触发动作）。
- `ai/DirectMarkOverlay.kt`：`showBar()` 新增 `snapshot == null && learningMode` 分支——竖向 `LinearLayout` 悬浮条（252×68dp + gutter，`rectSurface(palette)` 小圆角矩形自绘背景），标题 TextView「快照 · 点击抓取」+ 页面 TextView（`maxLines = 2`、`TruncateAt.MIDDLE`），`activityLine()` 读取 `service.engine?.displayActivity()`，300ms `handler` 轮询更新；点击 `capture()`、长按 `stop()`、拖动更新 `WindowManager` 位置并沿用 `OverlayPosition` 的 `snapshot` key；辅助函数 `rectSurface(palette)` 自绘 `GradientDrawable` 风格矩形（`recordingFill` 填充 + 白色描边 + 阴影）。
- 单测：`CustomRuleBuilderTest.manualActivityIdsOverrideSnapshotAndSupportMultiplePages`——验证未手填时使用快照 Activity；手填 MainActivity + AnimatedCommercialSheetDialog 覆盖并编译出两条 `activityIds`、往返 builder 保留；`parseActivityLines` 拆行/逗号去重；无快照 Activity 时需确认、手填后无需确认；含空格名称被校验拒绝。

---

### 3.17 订阅超时并发、Activity 展示与更新结果实现（R25–R28）

- `engine/UpdateNetwork.kt`（139 行）：新增 `RULE_TIMEOUT_MS = 10_000L`、`ruleClient`（callTimeout 10s、followRedirects/followSslRedirects=true、retryOnConnectionFailure=false）、守护线程池 `rulePool`、`ruleCall(url)`、`concurrently(urls, timeoutMs, task)`：并发提交所有 URL 任务，统一截止时间到点后未完成的 `cancel(true)` 并返回 `Result.failure(TimeoutException)`，已完成但等待晚的 Future 通过 `isDone` 仍可取回成功结果。
- `engine/SubscriptionClient.kt`（598 行）：`checkVersion`/`downloadAux` 改用 `fetchText(url, limit, tooLarge)`（OkHttp 10s 硬截止、32MB 上限、版本信息 16KB 上限）；`refresh` 改为 `UpdateNetwork.concurrently` 并发抓主/备，`MainCandidate.Fetched/Failed` 纯拉取校验后再按顺序 `commitMain`；`refreshOne` 保留单源 5s 实现；`refreshAux` 新增 `concurrent` 重载，生产 wrapper 传 `concurrent = true`，抽出 `accept(index, url, text)` 统一校验/身份不符/up_to_date/写入逻辑，并发分支对每个候选的结果按顺序处理并列出超时原因。
- `engine/ForegroundUpdateChecks.kt`（269 行）：`checkSubscription` 的多个版本探测地址改为 `UpdateNetwork.concurrently` 并发 10 秒；新增 `LastUpdate`、`mainLastUpdate`、`rememberMainUpdate`、`lastMainUpdate`（prefs key `main_last_ok/main_last_message/main_last_at`）；`updateSource` 的 main 分支成功/失败/异常时写入上次结果。
- `ui/pages/RulesPage.kt`（1565 行，`SourcesPage`）：主订阅行收集 `ForegroundUpdateChecks.subscription` 与 `mainLastUpdate`（初始化读取 `lastMainUpdate(context)`），显示上次更新成功/失败 + 时间 + 消息；辅助源行拼接「上次更新成功/失败 · 时间 · 状态」并使用 error 色。
- `SkipService.kt`（2331 行）：窗口状态分支记录 `displayPageActivity/displayPagePkg`（`@Volatile`），新增 `currentPageActivityForDisplay()`。
- `engine/RuleEngine.kt`（13788 行）：`displayActivity()` 改为优先 `SkipService.currentPageActivityForDisplay()`，其次 `snapshotHint.current()?.activity`，最后 `currentActivity`。
- `ai/DirectMarkOverlay.kt`（636 行）：`showMarker` 的 `onDraw` 顶部绘制 Activity 条（`bannerPaint/bannerText`，`TextUtils.ellipsize`）；矩形悬浮条沿用 `displayActivity()` 轮询。
- `ui/pages/RuleCreatorSnapshot.kt`（652 行）：`SnapshotPickViewer` 在 `SubpageHeader` 内顶部加入 `Activity：...` 文本。
- 新增单测 `engine/SubscriptionConcurrentRefreshTest.kt`（57 行，2 项）：`concurrently` 300ms 截止时挂起来源报超时、快速结果与异常各自保留；`refreshAux(concurrent=true)` 主链接挂起 30s 时快速镜像在 10 秒截止内成功采用（`usedMirror=true`、`status="mirrored"`）。

---

### 3.18 R29 实现细节

- `engine/UpdateNetwork.kt`：`RULE_TIMEOUT_MS` 5_000L → 10_000L（注释同步）；`concurrently` 超时文案 `${timeoutMs / 1000}秒无响应，已跳过`。
- `engine/SubscriptionClient.kt`：主订阅与辅助源的超时文案改为 `${UpdateNetwork.RULE_TIMEOUT_MS / 1000}秒无响应，已跳过`。
- `SkipService.kt`（2372 行）：新增 `windowTitleActivity(title)`、`resolveWindowActivity(expectedPkg)`、`rememberDisplayActivity(pkg, activity)`；`TYPE_WINDOW_STATE_CHANGED` 分支 `resolvedActivity = verifiedActivity(...) ?: resolveWindowActivity(evPkg)?.second`。
- `engine/RuleEngine.kt`（13796 行）：`displayActivity()` 增加 `svc.resolveWindowActivity()` 兜底并回写；`markedActivity` 增加 `windowTitle` 兜底（需 focused(windowId) 且 learningPageAllowed）。
- `ui/pages/SavedLearningControls.kt`（904 行）：`SnapshotEditor` 的 `LazyColumn` 顶部新增 Activity 文本项。
- `customrule/ElementSelectorBuilder.kt`（164 行）：`selectorFor` 顶部处理 FUZZY_TEXT：`useDesc = base.startsWith("[desc=") || (!base.startsWith("[text=") && element.text 为空 && element.desc 非空)`；返回 `visible + "[desc*=\"$escaped\"]"` 或 `visible + "[text*=\"$escaped\"]"`；其余模式仍为 `base + suffix`。
- 单测：`CustomRuleBuilderTest.fuzzyTextFuzziesDescWhenIdentityUsedDescAndDropsExactBase`（新增，总 22 项）；`RuleQuickTestTest.fuzzyTextUsesDescOrTextAccordingToOriginalIdentityAndMatchesSnapshot`（新增，总 5 项：desc 节点 `desc*=` 命中、text 节点 `text*=` 命中、desc-only 快照手写 `text*=` 不命中）；`SubscriptionConcurrentRefreshTest` 第二项改为 10 秒截止（主链接 sleep 30s，elapsed < 12s）。

---

### 3.19 R30 实现细节

- `customrule/ElementSelectorBuilder.kt`（176 行）：新增 `identityGeometry` 正则（匹配 `[width=W && height=H]`、`[depth=]`、`[index=]`、`[left=.. && top=..]`）与 `withoutGeometry(selector)`；`selectorFor` 中 `WIDTH/HEIGHT` 单独分支：WIDTH 返回 `withoutGeometry + [width op value]`；HEIGHT 返回 `withoutGeometry + [width=element.width]（>0 时）+ [height op value]`。`RANGE`、`EXISTS`、`NOT_EXISTS`、`FUZZY_TEXT` 逻辑不变。
- `ui/pages/RuleCreatorElements.kt`（226 行）：`MatchMode.HEIGHT, MatchMode.WIDTH` 分支顶部新增说明文本。
- `SkipService.kt`（2383 行）：窗口状态分支对 `displayPageActivity` 的更新加上 `evPkg != packageName && evPkg != "com.android.systemui" && !e.isKeyboardInput(evPkg)` 守卫；解析为空且换包时优先用 `lastRealActivity[evPkg]`、不再清空显示；`lastRealActivity` 类型改为 `java.util.concurrent.ConcurrentHashMap`；`resolveWindowActivity` 增加标题为空时对 focused/active/期望包窗口取 `lastRealActivity[pkg]` 的回退。
- `engine/RuleEngine.kt`（13797 行）：`displayActivity()` 顺序改为实时 `svc.resolveWindowActivity()`（回写）→ `currentPageActivityForDisplay()` → `snapshotHint.current()` → `currentActivity`。
- 单测：`CustomRuleBuilderTest.widthAndHeightModesDropFixedGeometryAndKeepOnlyRequestedParameters`（HEIGHT 生成 `[name="android.widget.ImageView"][visibleToUser=true][width=100][height>50]`，WIDTH 生成 `[name="android.widget.ImageView"][visibleToUser=true][width<120]`，编译有效）；`RuleQuickTestTest.heightJudgementKeepsFixedWidthAndUsesDynamicHeight`（同宽 100、不同高 80/60 的两个 ImageView 都被 `[width=100][height>50]` 命中，宽高判断均计 2 个）；原有 `elementClickCompilesAllFiveModesAndRoundTripsBuilder` 的 HEIGHT 断言更新为带 `[width=80]`。

---

### 3.20 R31 实现细节

- `engine/GkdExecutionHost.kt`（1228 行）：`event()` 在 `allowed()` 检查后新增 `STATE_CHANGED` 过滤：`ownPackage = pkg == service.packageName`；`nonApplication = readWindows().any { it.id == event.windowId && it.type != AccessibilityWindowInfo.TYPE_APPLICATION }`；任一成立即记录诊断并 return。
- `SkipService.kt`（2386 行）：`enqueueNativeEvent` 的 activity lambda 计算 `direct` 后追加 `?: if (pkg != null) resolveWindowActivity(pkg)?.second else null`。
- 验证：`GkdExecutionInputTest` 49/49、`GkdNativePrimaryTest` 71/71、`SnapshotLearningTest` 119/119、`SettingsLayoutTest` 61/61 通过；全量 1509 项，唯一失败仍是既有 JDK 25 环境用例 `UpdateNetworkTest.manifestReadsRedirectedBodyAndRejectsHttpErrorsAndOversizedPayloads`。

---

### 3.21 R32–R33 实现细节

- `engine/LearningSnapshotStore.kt`（462 行）：新增 `savedTimes()`，从 `learning-controls-<timestamp>.json` 文件名解析时间（legacy 文件单独读取 savedAt），不解析节点树。
- `ui/pages/SnapshotPager.kt`（52 行，新增）：`SNAPSHOT_PAGE_SIZE = 6`、`SnapshotPager(archive, pkg)` 的 `firstPage()`/`nextPage()`，游标分页 + `hasMore`；`ui/pages/RuleCreatorSnapshot.kt`（711 行）与 `ui/pages/RuleTestDialogs.kt`（301 行）的弹窗改用分页状态、`rememberLazyStaggeredGridState()`、`snapshotFlow` 检测用户滚动、`derivedStateOf` 检测 `lastVisible >= total - 2` 自动加载、footer「加载更多」；单测 `SnapshotPagerTest`（49 行，1 项）验证首屏 6 张、第二页 3 张、hasMore=false、按应用过滤与时间降序。
- `priv/TopActivityProbe.kt`（72 行，新增）：解析 `Window{... u0 pkg/cls}` 与 `ActivityRecord{... u0 pkg/cls}`；`parse(raw)` 独立可测；单测 `TopActivityProbeTest`（33 行，2 项）覆盖聚焦底部弹窗类与顶层 MainActivity 的区分、短类名补包名、`mCurrentFocus=null` 退化。
- `SkipService.kt`（2489 行）：`rememberDisplayActivity` 记录 `displayPageAt`；新增 `privilegedPage/privilegedPageAt/privilegedRequestAt/privilegedProbeInFlight` 与 `requestPrivilegedActivityProbe()`；`resolveWindowActivity()` 开头请求探测并优先返回 1.5 秒内的特权结果、结尾回退 10 秒内结果；`displayEventPage(pkg, cls, declared)` 与 `acceptableTitle(pkg, title)`；`window-state` / `WINDOWS_CHANGED` 分支使用 `displayEventPage -> resolveWindowActivity -> verifiedActivity` 顺序并触发后台探测；`enqueueNativeEvent` 的 activity lambda 增加 `displayEventPage` 兜底；`learningPageAllowed` 接受 `...Dialog` 结尾类；`windowTitleActivity` 接受 `Activity/Fragment/Dialog` 结尾标题并排除 android./androidx./com.android./com.google.android./java./kotlin. 前缀；`lastRealActivity`/标题写回只记录 Activity/Fragment 级页面。
- 全量单测 1528 项（1 失败为既有 JDK 25 UpdateNetworkTest 环境用例）；APK 41.89 MB（2026-12-29 16:54:16）。

---

### 3.22 R34 实现细节

- `li/gkd/app/matching/input/ForegroundWindowTracker.kt`（58 行）：新增 `updateCurrentActivity(appId, activity)`。
- `engine/GkdExecutionInput.kt`（274 行）：新增 `externalActivity(appId, activity, policy)`。
- `engine/GkdExecutionHost.kt`（1244 行）：新增 `confirmPrivilegedPage(pkg, activity)`，成功后 `diagnostic("native.activity", "privileged_page", …)` + `confirmForeground()`。
- `engine/RuleEngine.kt`（13804 行）：新增 `applyPrivilegedActivity(pkg, activity)`；`SkipService.kt`（2492 行）探测线程 `engine.post { eng.applyPrivilegedActivity(top.pkg, cls) }`。
- 新增单测 `GkdExecutionInputTest.privilegedExternalActivityUpdatesOnlyCurrentForegroundPackage`（GkdExecutionInputTest 共 50 项）：验证其他包被忽略、同包 MainActivity→跨包 BottomSheetDialog 更新当前窗口并进入 pending、重复值不触发、可回切 MainActivity。全量 1513 项（唯一失败为既有 JDK 25 `UpdateNetworkTest` 环境用例）。

---

### 3.23 R35 实现细节

- `SkipService.kt`（2516 行）：新增 `privilegedResumed/privilegedResumedAt` 与 `freshPrivilegedResumed(pkg)`；`requestPrivilegedActivityProbe()` 中 `staleOtherApp` 判定替代 `now >= displayPageAt`；`engineActivity = resumed ?: focused.takeIf { endsWith Activity/Fragment }`；`enqueueNativeEvent` activity lambda 优先 `freshPrivilegedResumed(pkg)`。
- 验证：`GkdExecutionInputTest` 50/50、`GkdNativePrimaryTest` 71/71、`TopActivityProbeTest` 2/2、`RuntimeCompatibilityTest` 27/27 通过；全量 1513 项（唯一失败为既有 JDK 25 `UpdateNetworkTest` 环境用例）。

---

### 3.24 R36 撤回记录

- `engine/GkdExecutionHost.kt`（回退到 1228 行）：移除 R34 添加的 `confirmPrivilegedPage`。
- `engine/GkdExecutionInput.kt`（回退到 257 行）：移除 `externalActivity`。
- `engine/RuleEngine.kt`（回退到 13797 行）：移除 `applyPrivilegedActivity`。
- `li/gkd/app/matching/input/ForegroundWindowTracker.kt`（回退到 46 行）：移除 `updateCurrentActivity`。
- `SkipService.kt`：移除 `privilegedResumed/privilegedResumedAt/freshPrivilegedResumed`，探测线程恢复不调用主引擎，lambda 恢复 R33 顺序。
- `GkdExecutionInputTest.kt`：移除 `privilegedExternalActivityUpdatesOnlyCurrentForegroundPackage`（49 项）。
- 文件行尾已统一恢复为 LF（`core.autocrlf=false`）；全量 1528 项测试仅剩既有 `UpdateNetworkTest` JDK 25 环境失败；APK 2026-12-29 17:15:42，41.89 MB。

---

### 3.25 R37 实现细节

- `SkipService.kt`：`requestPrivilegedActivityProbe()` 的 `if (!cls.isNullOrBlank() && now >= displayPageAt)` 改为 `!switchedAway` 判断；新增 `homePackageName`。
- 验证：全量 1528 项，唯一失败仍是既有 JDK 25 `UpdateNetworkTest` 环境用例；APK 41.89 MB（2026-12-29 17:21:49）。

---

### 3.26 R38 实现细节

- `priv/TopActivityProbe.kt`：COMMAND 增加 `dumpsys activity top` 过滤；新增 `qualifiedClass` 正则与 `fragmentDialogClass(raw)`；`parse()` 的 focusedClass 优先顺序调整；`TopActivityProbeTest` 新增 1 项（共 3 项）。全量 1513 项，唯一失败仍是既有 JDK 25 `UpdateNetworkTest` 环境用例；APK 40.41 MB（2026-12-29 17:25:56）。
- 本轮改动已作为本地分支 `local/custom-modifications` 的第二个提交保存，便于回退。

---

### 3.27 R39 实现细节

- priv/TopActivityProbe.kt：拆 FAST_COMMAND/FRAGMENT_COMMAND，新增 currentFragmentDialog() 与 equestFragmentDialog(context)；query() 默认超时 1.2s。
- SkipService.kt：探测线程读取 currentFragmentDialog() 并与 mCurrentFocus 合并；异步触发慢通道。
- 验证：TopActivityProbeTest 3/3、SettingsLayoutTest 61/61、RuntimeCompatibilityTest 27/27；APK 40.41 MB（2026-12-29 17:32:45）。

---

### 3.28 R40 实现细节

- priv/TopActivityProbe.kt（R33 版，70 行）：仅 FAST 命令；query() 通道优先 Shizuku；TopActivityProbeTest 2 项。
- SkipService.kt：探测块恢复 R33 版（移除 equestFragmentDialog/currentFragmentDialog、switchedAway、homePackageName）。
- 验证：TopActivityProbeTest 2/2、SettingsLayoutTest 61/61、RuntimeCompatibilityTest 27/27；APK 40.41 MB（2026-12-29 17:36:18）。

---

## 4. 涉及文件清单

> 以下清单与 `docs/reapply/custom-modifications.patch`（相对基线 `6cc0f13`）一一对应：新增 36 个文件（含源码、测试、文档与留档脚本）、修改 21 个文件；共 57 个文件（补丁文件自身不计入 diff）。

### 4.1 新增文件

| 文件 | 作用 |
|---|---|
| `app/src/main/java/com/sheepskip/app/customrule/CustomRuleSpec.kt` | v2 规格模型（`toastOnMatch`、`scopeConfirmed`、`keyword`、`activityIds`、`selectorOverride`、`FinalAction.targetSelectorOverride`、滑动起点终点/方向/时长）、校验、默认命名、`effectiveTargetSelector`、`parseActivityLines`/`effectiveActivityIds` |
| `app/src/main/java/com/sheepskip/app/customrule/CustomRuleCompiler.kt` | v2 规格 → 原生 GKD 文档：8 动作 + 旧版兼容、多 `activityIds`、目标定位规则、坐标/滑动比例、`_sheepskip` 元数据 |
| `app/src/main/java/com/sheepskip/app/customrule/CustomRuleDraftStore.kt` | 草稿文件存储、`revision` 信号、结果类型 |
| `app/src/main/java/com/sheepskip/app/customrule/CustomRuleTransfer.kt` | 自定义规则 GKD 兼容配置文件导出构造 |
| `app/src/main/java/com/sheepskip/app/customrule/ElementSelectorBuilder.kt` | 快照节点 → GKD 选择器、`semanticIdentity`（去几何语义身份）、`effectiveSelector`、宽高/模糊条件生成 |
| `app/src/main/java/com/sheepskip/app/customrule/ElementRuleSelectorDiff.kt` | 新旧快照元素选择器差异比较：按引号外顶层 `&&` 拆分属性，输出差异项与去变化值后的建议选择器 |
| `app/src/main/java/com/sheepskip/app/customrule/RuleCreatorHandoff.kt` | 保存生效/草稿转规则的短时交接缓存 |
| `app/src/main/java/com/sheepskip/app/customrule/RuleQuickTest.kt` | 规则快捷测试求值引擎（只读匹配元素条件） |
| `app/src/main/java/com/sheepskip/app/customrule/SnapshotHitPicker.kt` | 快照选点命中集合与排序 |
| `app/src/main/java/com/sheepskip/app/priv/TopActivityProbe.kt` | dumpsys 解析工具与单测对象；R42 起不再被运行时调用（悬浮层页面身份改由无障碍事件 className 提供） |
| `app/src/main/java/com/sheepskip/app/ui/pages/RuleCreatorPage.kt` | 规则创建/编辑页：四步分组、匹配窗口/命中提示独立步骤、懒加载元素规则列表、快照更新与差异应用弹窗、目标定位规则编辑、快捷测试、草稿交接、保存停留页面 |
| `app/src/main/java/com/sheepskip/app/ui/pages/RuleCreatorElements.kt` | 元素规则卡片：改名/删除/加号换新快照、匹配方式参数、匹配条件与目标定位规则文本框 |
| `app/src/main/java/com/sheepskip/app/ui/pages/RuleCreatorSnapshot.kt` | 快照瀑布流选择弹窗与 ELEMENT/RANGE/POINT/SWIPE 四态选点查看器 |
| `app/src/main/java/com/sheepskip/app/ui/pages/RuleTestDialogs.kt` | 快捷测试多选快照弹窗与结果弹窗 |
| `app/src/main/java/com/sheepskip/app/ui/pages/SnapshotPager.kt` | 快照瀑布流每页 6 张懒加载分页状态 |
| `app/src/test/java/com/sheepskip/app/ActivityDialogDisplayRegressionTest.kt` | R42 回归护栏（5 项）：事件入口页面记录必须先于 READY_FOR_DEVICE 提前返回、事件缓存优先、运行期无 dumpsys 探测等 |
| `app/src/test/java/com/sheepskip/app/customrule/CustomRuleBuilderTest.kt` | 规格校验/选择器/编译/动作语义/导出往返等（23 项） |
| `app/src/test/java/com/sheepskip/app/customrule/CustomRuleDraftStoreTest.kt` | 草稿存储单测（2 项） |
| `app/src/test/java/com/sheepskip/app/customrule/ElementRuleSelectorDiffTest.kt` | 选择器差异对比（4 项，含快照 A/B 示例精确断言） |
| `app/src/test/java/com/sheepskip/app/customrule/RuleQuickTestTest.kt` | 快捷测试引擎单测（6 项） |
| `app/src/test/java/com/sheepskip/app/customrule/SnapshotHitPickerTest.kt` | 命中排序单测（4 项） |
| `app/src/test/java/com/sheepskip/app/customrule/TargetSelectorOverrideTest.kt` | 目标元素定位规则手动覆盖编译/往返/校验（2 项） |
| `app/src/test/java/com/sheepskip/app/customrule/OffsetClickTest.kt` | 偏移点击：偏移百分比换算、clickCenter 元素相对 position 编译/往返、缺元素/缺坐标/空定位规则校验（3 项） |
| `app/src/test/java/com/sheepskip/app/engine/SubscriptionConcurrentRefreshTest.kt` | 订阅 10 秒超时与并发刷新（2 项） |
| `app/src/test/java/com/sheepskip/app/priv/TopActivityProbeTest.kt` | TopActivityProbe 解析单测（2 项） |
| `app/src/test/java/com/sheepskip/app/ui/pages/CustomRulesAddEntryTest.kt` | 自定义名单根页/应用规则页添加按钮与创建页预填（2 项） |
| `app/src/test/java/com/sheepskip/app/ui/pages/RuleCreatorScrollPerformanceTest.kt` | 编辑页滚动性能护栏（2 项）：元素独立 Lazy 条目、关闭标题毛玻璃 |
| `app/src/test/java/com/sheepskip/app/ui/pages/SnapshotPagerTest.kt` | 快照分页单测（1 项） |
| `docs/CUSTOM_RULE_BUILDER.md` | 规则创建器 v2 最新使用与实现说明（四步分组、加号差异应用、目标定位规则、存储编译、测试边界） |
| `docs/POSTMORTEM_ACTIVITY_DIALOG.md` | 悬浮层/Dialog 识别事故复盘（真机证据、AOSP 依据、术语更正、防复发清单） |
| `docs/POSTMORTEM_EDITOR_SCROLL_JANK.md` | 编辑页滚动卡顿事故复盘：真机 framestats 证据、失败版本对照、LazyColumn→verticalScroll 根因与 R55 方案、防复发清单 |
| `docs/reapply/custom-modifications.patch` | 相对基线 `6cc0f13` 的统一补丁（本文件不计入补丁自身 diff） |
| `docs/reapply/apply-custom-modifications.ps1` | 应用补丁脚本（默认 dry-run 校验，加 `-Apply` 写入） |
| `docs/reapply/regenerate-patch.ps1` | 重新生成统一补丁脚本（自动排除补丁自身，可 `-Verify`） |
| `docs/reapply/verify-patch.ps1` | 临时 worktree 验证补丁 apply 并逐文件 SHA256 比对 |
| `docs/reapply/build-release.ps1` | 发布版构建脚本：`assembleRelease` + 单测 + 可选 `-LocalSign` / `-Install` |

### 4.2 修改文件

| 文件 | 主要改动 |
|---|---|
| `app/src/main/java/com/sheepskip/app/MainActivity.kt` | 规则创建/编辑/草稿状态与返回复位；`ruleCreatorNewPkg/ruleCreatorNewApp` 应用上下文预填；`CustomRulesPage.onCreateRule` 打开创建页；`customListPkg` 保存选中应用；R42 活动识别相关无回退 |
| `app/src/main/java/com/sheepskip/app/SkipService.kt` | 移除官方签名闸门；R42 关键修复：`dispatchAccessibilityEvent` 在 `READY_FOR_DEVICE` 提前 return 前对 `TYPE_WINDOW_STATE_CHANGED` 调用 `recordDisplayFromEvent`；删除高频 `requestPrivilegedActivityProbe`；`newestResolvedActivity`/`resolveWindowActivity` 纯无障碍；`showCustomRuleToast` 复用 `SkipFeedbackOverlay` |
| `app/src/main/java/com/sheepskip/app/ai/DirectMarkOverlay.kt` | 快照学习完成 Toast + `pendingHighlight` + `highlight_snapshot` 返回主界面；快照浮条/定格遮罩显示当前 Activity |
| `app/src/main/java/com/sheepskip/app/data/Store.kt` | 自定义规则草稿读写/删除、默认命名、`saveCustomRuleV2`、规则命中记录 |
| `app/src/main/java/com/sheepskip/app/engine/ForegroundUpdateChecks.kt` | 主订阅源上次更新成功/失败/时间持久化 |
| `app/src/main/java/com/sheepskip/app/engine/GkdExecutionHost.kt` | 悬浮层窗口事件过滤（忽略本应用/系统窗口）、主引擎事件 activity 解析保持 R33 路径（R34/R35 同步已撤回） |
| `app/src/main/java/com/sheepskip/app/engine/GkdRuleDocument.kt` | `learnedTap`/`toastOnMatch` 解析与回写、`customBuilder`、`changeCustom` 保护、未知元数据保留 |
| `app/src/main/java/com/sheepskip/app/engine/LearningSnapshotStore.kt` | `pendingHighlight` 一次性点亮信号；`savedTimes` 轻量时间戳读取 |
| `app/src/main/java/com/sheepskip/app/engine/RuleEngine.kt` | 规则命中 Toast 改为 `service.showCustomRuleToast(text)`（小气泡）；清除 R34/R35 的主引擎特权同步；显示层 Activity 解析 |
| `app/src/main/java/com/sheepskip/app/engine/RuleModels.kt` | `Rule.toastOnMatch` 字段 |
| `app/src/main/java/com/sheepskip/app/engine/SubscriptionClient.kt` | 订阅更新 10 秒超时与并发辅助 |
| `app/src/main/java/com/sheepskip/app/engine/UpdateNetwork.kt` | `UpdateNetwork.RULE_TIMEOUT_MS = 10_000L` 与 `concurrently` 并发下载 |
| `app/src/main/java/com/sheepskip/app/priv/AutomationRuntime.kt` | 自定义规则命中 Toast 走 `PureCompanionController.showSkipFeedback`（主线程 post，同伴不可用才回退系统 Toast） |
| `app/src/main/java/com/sheepskip/app/ui/CollapsingHeader.kt` | `CollapsingTitle.enableBlur`、`SubpageHeader.glassBlur` 开关，用于编辑页关闭逐帧标题毛玻璃 |
| `app/src/main/java/com/sheepskip/app/ui/pages/CustomRulesPage.kt` | 草稿显示/删除/编辑分流、导入导出、自定义名单根页与应用规则页的「添加自定义规则」按钮、`onCreateRule` 回调 |
| `app/src/main/java/com/sheepskip/app/ui/pages/RulesPage.kt` | 快照学习入口/门禁、创建自定义规则按钮、规则页文案与布局；保留被注释的规则覆盖入口供恢复 |
| `app/src/main/java/com/sheepskip/app/ui/pages/SavedLearningControls.kt` | 快照列表 3 秒呼吸高亮；快照选点顶部 Activity 显示 |
| `app/src/test/java/com/sheepskip/app/SettingsLayoutTest.kt` | 与新行为一致的两处断言更新 |
| `app/src/test/java/com/sheepskip/app/SkipFeedbackOverlayTest.kt` | 新增 `customRuleHitToastReusesTheSameSmallFeedbackBubble`（共 3 项） |
| `app/src/test/java/com/sheepskip/app/engine/SnapshotLearningTest.kt` | 快照学习相关测试更新 |
| `README.md` | 新增「分支来源与差异优化（Fork 说明）」：上游仓库与基线提交、本 Fork 相比上游的差异优化表、Fork 更新日志、签名/使用注意事项（2026-12-30） |

---

## 5. 复现与构建

### 5.1 工具链（来自仓库构建脚本）

- Gradle Wrapper：9.9.1（`gradle/wrapper/gradle-wrapper.properties`）
- Android Gradle Plugin：9.4.1；Kotlin（compose/serialization 插件）：2.4.21
- `compileSdk = 37`、`minSdk = 24`、`targetSdk = 37`；`versionCode = 2026122705`、`versionName = "2.6.204"`
- JDK：README 要求 JDK 17；本机实测 Android Studio 自带 JBR（OpenJDK 25.0.3）构建/单测通过（仅 `UpdateNetworkTest` 一处 HttpServer 行为差异失败）
- 需要 Android SDK Platform 37 与 build-tools 36.0.0（`apksigner` / `zipalign`）。

### 5.2 本地配置注意事项（Windows）

1. `local.properties` 必须用正斜杠写 SDK 路径：`sdk.dir=C:/androidsdk`（反斜杠会被 `.properties` 当转义）。
2. 关闭行尾自动转换：`git config core.autocrlf false`。源码文本断言单测会按字节读取 `RulesPage.kt` / `SkipService.kt` 等文件，CRLF 会导致失败；用脚本改写 Kotlin 文件后务必确认保留 LF。
3. 本仓库本地分支：`local/custom-modifications`（从官方 `6cc0f13` 切出，不 push）；每个 R 编号阶段均有本地 commit，可用 `git log --oneline` / `git reset --hard <sha>` 回退。

### 5.3 应用补丁

```powershell
# 1) 在基线提交上验证/应用（默认 dry-run；加 -Apply 写入）
pwsh -File docs/reapply/apply-custom-modifications.ps1 -Apply

# 2) 或手动：
git clone https://github.com/Daoqingjun/SheepSkip.git
cd SheepSkip
git checkout 6cc0f13
git apply --check <path>/docs/reapply/custom-modifications.patch
git apply <path>/docs/reapply/custom-modifications.patch
```

### 5.4 构建与测试命令

```powershell
# 设置 JDK
$env:JAVA_HOME = "$env:ProgramFiles\Android\Android Studio\jbr"
$env:Path = "$env:JAVA_HOME\bin;$env:Path"

# Debug 构建与全量单测
cmd /c "gradlew.bat :app:assembleDebug --no-daemon"
cmd /c "gradlew.bat :app:testDebugUnitTest --no-daemon"

# 发布版构建（R8 压缩）+ 单测；缺少正式 keystore 时再本机签名/安装
pwsh -File docs/reapply/build-release.ps1 -LocalSign -Install
```

产物（本次 2026-12-29 构建）：

| 产物 | 路径 | 大小/时间 | 说明 |
|---|---|---|---|
| Debug APK | `app/build/outputs/apk/debug/app-debug.apk` | 41.92 MB，19:19:16 | 含最新 R1–R46 改动 |
| Release 未签名 | `app/build/outputs/apk/release/app-release-unsigned.apk` | 5.96 MB，19:24:44 | Gradle `assembleRelease` 原始产物（R8 压缩） |
| Release 本机签名 | `app/build/outputs/apk/release/app-release-local-signed.apk` | 5.98 MB，19:25:09 | `zipalign -p 4` + `~/.android/debug.keystore` 签名；证书 SHA-256 `92e6231a…fca17c` 与原 debug 安装包一致，可覆盖安装 |

**发布版签名说明**：`app/build.gradle.kts` 要求 `keystore/sheepskip-v2.jks` 与 Gradle 属性 `SHEEPSKIP_STORE_PASSWORD` / `SHEEPSKIP_KEY_PASSWORD` 才启用正式 `release` signingConfig；当前仓库未包含该 keystore/密码，因此 Gradle 输出未签名包。需要正式分发时放回 keystore 并设置上述属性重新执行 `build-release.ps1`（或 `gradlew :app:assembleRelease`），且按 `app/build.gradle.kts` 注释用 `apksigner --next-signer <旧 key> --lineage <lineage.bin>` 补 v3.1 轮换签名。`-LocalSign` 产出的包使用 Android debug key，仅适合本机自用/测试，不可作为正式发布签名。

### 5.5 本次验证基线（2026-12-29 19:25）

- 全量 `:app:testDebugUnitTest`：1528 项，1 失败 5 跳过。唯一失败为 `UpdateNetworkTest.manifestReadsRedirectedBodyAndRejectsHttpErrorsAndOversizedPayloads`（JDK 25 内置 HttpServer 行为差异，修复前基线同样失败，与本次改动无关）。
- 新增/专项用例：`ElementRuleSelectorDiffTest` 4/4、`TargetSelectorOverrideTest` 2/2、`CustomRuleBuilderTest` 23/23、`SkipFeedbackOverlayTest` 3/3、`ActivityDialogDisplayRegressionTest` 5/5、`CustomRulesAddEntryTest` 2/2、`RuleCreatorScrollPerformanceTest` 2/2、`TopActivityProbeTest` 2/2、`SettingsLayoutTest` 61/61、`RuntimeCompatibilityTest` 27/27、`EngineSchedulingIntegrationTest` 36/36 等通过。
- `:app:assembleDebug`：BUILD SUCCESSFUL（19:19:16，41.92 MB）。
- `:app:assembleRelease`：BUILD SUCCESSFUL（19:24:44，R8 后 5.96 MB）；本地签名版 5.98 MB（19:25:09），已 `adb install -r` 到设备 `360ebfc6`（M098FE / Xiaomi HyperOS / Android 17，`versionName=2.6.204`、`versionCode=2026122705`、签名方案 v3）。
- 真机取证结论：
  - 悬浮层/底部弹窗页面身份由无障碍事件 `TYPE_WINDOW_STATE_CHANGED` 的 `className` 提供（实测 `com.luna.music` 事件 class 为 `com.luna.common.arch.page.fragment.dialog.actionsheet.DesignLabMorePanelBottomSheetDialog`），无需 Shizuku/ADB/root；之前依赖 dumpsys（mCurrentFocus 只有 MainActivity）是错误方向，详见 `docs/POSTMORTEM_ACTIVITY_DIALOG.md`。
  - 已在真机关闭特权验证页面识别；R46 编辑页滚动优化已合入并包含在 19:24 的发布版中，滚动流畅度以用户实际手感为准（未做低端机基准）。
- 补丁验证：`verify-patch.ps1` 在基线 `6cc0f13` 上 `git apply --check`/`git apply` 通过，逐文件 SHA256 0 差异（详见运行输出；补丁文件自身不在比对范围）。

### 5.6 留档脚本

| 脚本 | 用途 | 示例 |
|---|---|---|
| `docs/reapply/regenerate-patch.ps1` | 重新生成 `custom-modifications.patch`，自动排除自身；`-Verify` 同时验证 | `pwsh -File docs/reapply/regenerate-patch.ps1 -Baseline 6cc0f13 -Verify` |
| `docs/reapply/verify-patch.ps1` | 用临时 git worktree 检出基线，apply 补丁并比对全部文件 SHA256 | `pwsh -File docs/reapply/verify-patch.ps1 -Baseline 6cc0f13` |
| `docs/reapply/apply-custom-modifications.ps1` | 默认只 `git apply --check`，加 `-Apply` 才写入当前工作区 | `pwsh -File docs/reapply/apply-custom-modifications.ps1 -Apply` |
| `docs/reapply/build-release.ps1` | `assembleRelease` + 单测 + 可选 `-LocalSign`（debug key 对齐签名）+ `-Install` | `pwsh -File docs/reapply/build-release.ps1 -LocalSign -Install` |

---

## 6. 已知限制与注意事项

1. **正式发布签名材料缺失**：仓库无 `keystore/sheepskip-v2.jks` 及密码属性，Gradle 只能生成 `app-release-unsigned.apk`；当前可安装的 `app-release-local-signed.apk` 是 debug key 签名，仅限本机自用/测试，不能作为正式商店包分发。正式发布需要恢复正式 keystore + 属性，并按 `app/build.gradle.kts` 注释补 v3.1 签名轮换。
2. **版本号未递增**：`versionName=2.6.204` / `versionCode=2026122705` 仍是基线值；如要对外发布，按 `app/build.gradle.kts` 注释规则递增 `versionCode`（并在更新清单中同步）。
3. **环境相关单测失败**：`UpdateNetworkTest.manifestReadsRedirectedBodyAndRejectsHttpErrorsAndOversizedPayloads` 在 JDK 25 下失败、JDK 17 未复测，属基线已有环境差异。
4. **UI 滚动性能未做多机基准**：R46 从结构上移除了单 item 大 Column 测量与编辑页逐帧 Haze 重模糊；具体手感需用户真机确认，低端机/高刷新率设备可能仍需进一步降低绘制层级。
5. **像素类条件**（范围/宽高）按快照像素编译，跨设备导入可能因分辨率/密度不同失配；坐标点击/滑动已归一化不受影响。
6. **草稿不参与备份导出**：`custom_rule_drafts.json` 为独立本机文件，重装/清数据丢失；草稿不显示启用开关，内容完整保存自动启用。
7. **TopActivityProbe** 仅保留为解析工具与单测对象，运行时不再调用；不要重新把 dumpsys 探测作为页面身份来源（参见 `ActivityDialogDisplayRegressionTest`）。
8. **自动化模式提示**：自定义规则命中 Toast 依赖 `PureCompanionController.showSkipFeedback`，同伴无障碍服务未绑定/作用域暂停时回退系统 Toast（尺寸可能与无障碍模式小气泡不同）。
9. **无障碍事件入口顺序**：`recordDisplayFromEvent` 必须在 `READY_FOR_DEVICE` 分支提前 return 之前；调整 `dispatchAccessibilityEvent` 时先跑 `ActivityDialogDisplayRegressionTest`。

---

## 7. 官方版本更新后再次应用修改

### 7.1 推荐方式

- 本地保留分支 `local/custom-modifications`（不 push），每次同步官方：
  ```powershell
  git fetch origin
  git switch -c sync/upstream-2.6.x origin/main
  pwsh -File docs/reapply/apply-custom-modifications.ps1 -Apply   # 或 git apply --3way docs/reapply/custom-modifications.patch
  # 解决冲突后构建 + 跑 5.4 测试
  ```
- 如果只拿到补丁：在基线 `6cc0f13` 上 `pwsh -File docs/reapply/verify-patch.ps1` 先验证；冲突时 `git apply --3way` 或按第 2/3 节语义手工移植。
- 修改完成后重新生成留档补丁并验证：
  ```powershell
  pwsh -File docs/reapply/regenerate-patch.ps1 -Baseline 6cc0f13 -Verify
  ```

### 7.2 冲突高风险文件与保留要点

| 文件 | 需要保留/核对的行为 |
|---|---|
| `SkipService.kt` | R42 核心：`dispatchAccessibilityEvent` 在 `READY_FOR_DEVICE` 提前 return 之前对 `TYPE_WINDOW_STATE_CHANGED` 调用 `recordDisplayFromEvent`；`newestResolvedActivity` 只读事件缓存；`resolveWindowActivity` 纯无障碍并优先事件确认的 Dialog；运行期不得出现 `requestPrivilegedActivityProbe(`、`TopActivityProbe.query`、`sheepskip-top-activity`；保留官方签名闸门移除与 `showCustomRuleToast` |
| `RuleEngine.kt` | `displayActivity()` 顺序：`newestResolvedActivity()` → `resolveWindowActivity()` → `currentPageActivityForDisplay()` → 快照提示；`toastOnMatch` 调 `service.showCustomRuleToast(text)`；不要恢复 R34/R35 主引擎特权同步 |
| `AutomationRuntime.kt` | `toastOnMatch` 在 `main.post` 中调用 `PureCompanionController.showSkipFeedback(text, null)`，失败才回退系统 Toast |
| `CollapsingHeader.kt` | 保留 `CollapsingTitle.enableBlur` 与 `SubpageHeader.glassBlur` 参数及条件 `compatHazeSource`/`hazeBlur`；`RuleCreatorPage` 必须传 `glassBlur = false` |
| `RuleCreatorPage.kt` | 四步分组 ① 规则描述 ② 匹配窗口与命中提示 ③ 规则配置 ④ 最终操作；`MatchWindowSection` 独立组件；元素规则必须用 `itemsIndexed(spec.elements, key = { _, item -> item.id })` 独立 Lazy item；加号换快照（`PickerDestination.UpdateElement`、`ViewerRequest.ReplaceElement`、`PendingRuleApply`、`ElementRuleSelectorDiff` 弹窗）；目标定位规则文本框与恢复自动；保存不退出页面 |
| `RuleCreatorElements.kt` | `ElementRuleCard` 的 `onPickNewSnapshot` 加号按钮位于删除按钮左侧；条件文本框与模糊文本字段保持 |
| `ElementRuleSelectorDiff.kt` / `ElementSelectorBuilder.kt` | 差异对比按引号外顶层 `&&` 拆属性，输出 `oldTerm 与 newTerm 不一致，可能是变化值` 与去变化属性建议选择器；`semanticIdentity` 去几何身份 |
| `CustomRuleSpec.kt` / `CustomRuleCompiler.kt` | `FinalAction.targetSelectorOverride`、`effectiveTargetSelector`；旧数据默认 null；空白手动定位规则校验；`validate` 目标元素提示文案不得回退为旧逻辑 |
| `CustomRulesPage.kt` / `RulesPage.kt` / `MainActivity.kt` | 自定义名单根页与应用规则页「添加自定义规则」按钮；`onCreateRule(pkg, appName)`；`ruleCreatorNewPkg/ruleCreatorNewApp` 预填与复位；`customListPkg` 选中应用状态；`RulesPage.AddActionButton` 保持 `private`（`SnapshotLearningEntryTest` 断言） |
| `ElementRuleSelectorDiffTest.kt` 等新测试 | 保持随补丁保留；新增测试若断言文本结构，用 LF 行尾 |
| `SkipFeedbackOverlay.kt` / `SkipFeedbackOverlayTest.kt` | 自定义规则命中复用同一个小气泡渲染器；`customRuleHitToastReusesTheSameSmallFeedbackBubble` 断言 `showCustomRuleToast` / `main.post` 调用 |
| `docs/reapply/*.ps1` | 脚本路径均按 `$PSScriptRoot` 推导；`regenerate-patch.ps1` 必须排除补丁自身；`build-release.ps1` 不改正式签名配置 |

### 7.3 回归验证清单

1. 运行 5.4 中全量单测（除已知 `UpdateNetworkTest` 环境用例外应全绿），尤其 `ActivityDialogDisplayRegressionTest`、`RuleCreatorScrollPerformanceTest`、`ElementRuleSelectorDiffTest`、`TargetSelectorOverrideTest`、`CustomRulesAddEntryTest`。
2. `assembleDebug` 与 `assembleRelease` 成功；如做发布包，确认签名证书与版本号。
3. 真机：
   - 编辑规则页上下滑动流畅；元素规则仅可见卡片参与组合；标题无逐帧模糊卡顿；
   - 元素规则卡 `+` → 快照瀑布流 → 选新快照 → 弹窗显示差异与建议选择器 → 取消不修改 / 确定后规则文本框更新为建议值；
   - 中心点点击/长按等元素目标动作可编辑定位规则，留空时不能保存，恢复自动后恢复快照选择器；
   - 规则创建页步骤显示 ① 规则描述 ② 匹配窗口与命中提示 ③ 规则配置 ④ 最终操作；
   - 自定义名单根页与应用规则页均可见「添加自定义规则」；进入某应用的创建页预填该应用；
   - 自定义规则命中提示与主程序跳过提示气泡大小一致；
   - 悬浮层/底部弹窗场景悬浮条显示 Dialog 子类名（无需 Shizuku/ADB/root）。
