package com.sheepskip.app.ui.pages

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sheepskip.app.customrule.ActionConfig
import com.sheepskip.app.customrule.ActionType
import com.sheepskip.app.customrule.CompareOp
import com.sheepskip.app.customrule.CustomRuleSpec
import com.sheepskip.app.customrule.CustomRuleDraftStore
import com.sheepskip.app.customrule.CustomRuleSpecs
import com.sheepskip.app.customrule.ElementSelectorBuilder
import com.sheepskip.app.customrule.ElementRule
import com.sheepskip.app.customrule.ElementRuleSelectorComparison
import com.sheepskip.app.customrule.ElementRuleSelectorDiff
import com.sheepskip.app.customrule.FinalAction
import com.sheepskip.app.customrule.MatchMode
import com.sheepskip.app.customrule.NodeIdentity
import com.sheepskip.app.customrule.OffsetClickMath
import com.sheepskip.app.customrule.NormPoint
import com.sheepskip.app.customrule.RegionRect
import com.sheepskip.app.customrule.RuleQuickTest
import com.sheepskip.app.customrule.RuleCreatorHandoff
import com.sheepskip.app.customrule.SnapshotRef
import com.sheepskip.app.customrule.SnapshotTestResult
import com.sheepskip.app.data.AppState
import com.sheepskip.app.data.Settings
import com.sheepskip.app.data.Store
import com.sheepskip.app.engine.GkdRuleDocument
import com.sheepskip.app.engine.LearnedTap
import com.sheepskip.app.engine.LearningSnapshot
import com.sheepskip.app.engine.LearningSnapshotStore
import com.sheepskip.app.engine.Rule
import com.sheepskip.app.engine.RuleRepository
import com.sheepskip.app.engine.SkipType
import com.sheepskip.app.priv.AutomationRuntime
import com.sheepskip.app.ui.ChoiceChip
import com.sheepskip.app.ui.LsAlertDialog
import com.sheepskip.app.ui.LSSwitch
import com.sheepskip.app.ui.SettingRow
import com.sheepskip.app.ui.SubpageHeader
import com.sheepskip.app.ui.SubpageIntro
import com.sheepskip.app.ui.theme.LsSpace
import com.sheepskip.app.ui.theme.ls
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlin.math.roundToInt

private sealed interface PickerDestination {
    data object MatchWindow : PickerDestination
    data object AddElement : PickerDestination
    data object SetTarget : PickerDestination
    data class UpdateElement(val index: Int) : PickerDestination
}

private sealed interface ViewerRequest {
    val snapshot: LearningSnapshot
    data class PickElement(override val snapshot: LearningSnapshot, val target: Boolean) : ViewerRequest
    data class SelectRange(override val snapshot: LearningSnapshot, val elementIndex: Int, val initial: RegionRect?) : ViewerRequest
    data class PickPoint(override val snapshot: LearningSnapshot, val initial: NormPoint?) : ViewerRequest
    data class PickSwipe(override val snapshot: LearningSnapshot, val initialStart: NormPoint?, val initialEnd: NormPoint?) : ViewerRequest
    data class ReplaceElement(override val snapshot: LearningSnapshot, val elementIndex: Int) : ViewerRequest
    /** 偏移点击第 1 步：选择目标元素。 */
    data class OffsetElement(override val snapshot: LearningSnapshot, val initialNodeId: Int?) : ViewerRequest
    /** 偏移点击第 2 步：在同一快照上点选偏移后的点击位置。 */
    data class OffsetPoint(override val snapshot: LearningSnapshot, val element: NodeIdentity, val initialPoint: NormPoint?) : ViewerRequest
}

private data class PendingRuleApply(
    val elementIndex: Int,
    val newIdentity: NodeIdentity,
    val comparison: ElementRuleSelectorComparison,
)

private val specSaver = Saver<CustomRuleSpec, String>(
    save = { Json.encodeToString(CustomRuleSpec.serializer(), it) },
    restore = { runCatching { Json.decodeFromString(CustomRuleSpec.serializer(), it) }.getOrNull() },
)

private fun creatorAppLabel(context: android.content.Context, pkg: String): String = runCatching {
    val pm = context.packageManager
    pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
}.getOrDefault(pkg)

private fun creatorTime(savedAt: Long): String =
    SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(savedAt))

/** 全新规则创建/编辑页面（v2 规则创建器）。 */
@Composable
internal fun RuleCreatorPage(
    settings: Settings,
    repo: RuleRepository,
    store: Store,
    editPkg: String? = null,
    editRuleId: String? = null,
    editDraftId: String? = null,
    newPkg: String? = null,
    newAppName: String = "",
    isCurrent: Boolean = true,
    onBack: () -> Unit,
    /** 保存成功后通知宿主当前正在编辑的规则/草稿身份（不退出页面）。 */
    onPersisted: (pkg: String?, ruleId: String?, draftId: String?) -> Unit = { _, _, _ -> },
) {
    val local by repo.localDocuments.collectAsState()
    val draftRevision by CustomRuleDraftStore.revision.collectAsState()
    if (editDraftId != null) {
        val draft = remember(editDraftId, draftRevision) {
            runCatching { store.customRuleDrafts().firstOrNull { it.id == editDraftId } }.getOrNull()
        }
        if (draft == null) {
            // 草稿补全保存后 Store 会删除草稿并生成规则；过渡期间自动切到编辑新规则，不误报「未找到该草稿」。
            val savedRule = RuleCreatorHandoff.savedFromDraft(editDraftId)
            if (savedRule != null) {
                LaunchedEffect(editDraftId, savedRule.id) {
                    onPersisted(savedRule.pkg, savedRule.id, null)
                }
                BackHandler(enabled = isCurrent) { onBack() }
                SubpageHeader("编辑自定义规则", onBack, rememberScrollState()) { top ->
                    Column(Modifier.padding(top = top, start = LsSpace.page, end = LsSpace.page)) {
                        SubpageIntro("正在打开已保存的规则…")
                    }
                }
                return
            }
            BackHandler(enabled = isCurrent) { onBack() }
            SubpageHeader("编辑自定义规则", onBack, rememberScrollState()) { top ->
                Column(Modifier.padding(top = top, start = LsSpace.page, end = LsSpace.page)) {
                    SubpageIntro("未找到该草稿，可能已被删除。")
                }
            }
            return
        }
        key(draft.id) {
            RuleCreatorContent(store, editing = null, editingDraftId = draft.id, initial = draft.spec,
                isCurrent = isCurrent, onBack = onBack, onPersisted = onPersisted)
        }
    } else if (editPkg != null && editRuleId != null) {
        val rule = remember(local, editPkg, editRuleId) {
            local?.models?.firstOrNull { it.pkg == editPkg && it.id == editRuleId }
                ?: RuleCreatorHandoff.recent(editPkg, editRuleId)
        }
        if (rule == null) {
            var reloaded by remember(editPkg, editRuleId) { mutableStateOf(false) }
            LaunchedEffect(editPkg, editRuleId, local) {
                if (local != null && !reloaded) {
                    withContext(Dispatchers.IO) { runCatching { repo.reloadLocal() } }
                    reloaded = true
                }
            }
            BackHandler(enabled = isCurrent) { onBack() }
            SubpageHeader("编辑自定义规则", onBack, rememberScrollState()) { top ->
                Column(Modifier.padding(top = top, start = LsSpace.page, end = LsSpace.page)) {
                    SubpageIntro(if (local == null || !reloaded) "正在读取规则…" else "未找到这条规则，可能已被删除。")
                }
            }
            return
        }
        val initial = remember(rule.id, rule.nativeRuleJson) { GkdRuleDocument.customBuilder(rule) }
        if (initial == null) {
            BackHandler(enabled = isCurrent) { onBack() }
            SubpageHeader("编辑自定义规则", onBack, rememberScrollState()) { top ->
                Column(Modifier.padding(top = top, start = LsSpace.page, end = LsSpace.page)) {
                    SubpageIntro("该规则不是由规则创建器创建的，请在自定义名单使用旧版编辑。")
                }
            }
            return
        }
        key(rule.id) {
            RuleCreatorContent(store, editing = rule, editingDraftId = null, initial = initial,
                isCurrent = isCurrent, onBack = onBack, onPersisted = onPersisted)
        }
    } else {
        val initial = remember {
            val base = CustomRuleSpecs.newDraft()
            base.copy(
                pkg = newPkg.orEmpty(),
                appName = if (newPkg.isNullOrBlank()) "" else newAppName.ifBlank { newPkg },
                name = store.nextCustomRuleName(),
            )
        }
        RuleCreatorContent(store, editing = null, editingDraftId = null, initial = initial,
            isCurrent = isCurrent, onBack = onBack, onPersisted = onPersisted)
    }
}

@Composable
private fun RuleCreatorContent(
    store: Store,
    editing: Rule?,
    editingDraftId: String?,
    initial: CustomRuleSpec,
    isCurrent: Boolean,
    onBack: () -> Unit,
    onPersisted: (pkg: String?, ruleId: String?, draftId: String?) -> Unit,
) {
    val c = ls
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val archive = remember(context) { LearningSnapshotStore(context.noBackupFilesDir) }
    var spec by rememberSaveable(stateSaver = specSaver) { mutableStateOf(initial) }
    var picker by remember { mutableStateOf<PickerDestination?>(null) }
    var viewer by remember { mutableStateOf<ViewerRequest?>(null) }
    var loadingSnapshot by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var askDiscard by remember { mutableStateOf(false) }
    var showTestPicker by remember { mutableStateOf(false) }
    var testResults by remember { mutableStateOf<List<SnapshotTestResult>?>(null) }
    var testing by remember { mutableStateOf(false) }
    var testError by remember { mutableStateOf<String?>(null) }
    var pendingApply by remember { mutableStateOf<PendingRuleApply?>(null) }
    val scroll = rememberLazyListState()
    val issues = remember(spec) { CustomRuleSpecs.validate(spec) }
    val window = spec.matchWindow
    val needsScopeConfirm = window != null && CustomRuleSpecs.effectiveActivityIds(spec).isEmpty() &&
        (spec.config.matchTimeMs ?: 0L) <= 0L

    fun requestBack() {
        if (saving) return
        when {
            viewer != null -> viewer = null
            picker != null -> picker = null
            spec != initial -> askDiscard = true
            else -> onBack()
        }
    }
    BackHandler(enabled = isCurrent) { requestBack() }

    fun openRangeViewer(index: Int) {
        val rule = spec.elements.getOrNull(index) ?: return
        if (loadingSnapshot) return
        loadingSnapshot = true
        scope.launch {
            try {
                val snapshot = withContext(Dispatchers.IO) {
                    runCatching { archive.load(rule.element.snapshotSavedAt) }.getOrNull()
                }
                if (snapshot == null) error = "原快照已删除，无法重新选择范围；请删除该元素后重新添加"
                else viewer = ViewerRequest.SelectRange(snapshot, index, rule.region)
            } finally { loadingSnapshot = false }
        }
    }

    fun changeMode(index: Int, mode: MatchMode) {
        val current = spec.elements.getOrNull(index) ?: return
        spec = spec.copy(elements = spec.elements.mapIndexed { i, item ->
            if (i != index) item else when (mode) {
                MatchMode.HEIGHT -> item.copy(mode = mode, compare = item.compare ?: CompareOp.GT,
                    value = if (current.mode == MatchMode.HEIGHT) item.value else item.element.height,
                    selectorOverride = null)
    MatchMode.WIDTH -> item.copy(mode = mode, compare = item.compare ?: CompareOp.GT,
        value = if (current.mode == MatchMode.WIDTH) item.value else item.element.width,
        selectorOverride = null)
    MatchMode.FUZZY_TEXT -> item.copy(mode = mode, selectorOverride = null,
        keyword = item.keyword?.takeIf { it.isNotBlank() } ?: item.element.text ?: item.element.desc ?: item.keyword)
    else -> item.copy(mode = mode, selectorOverride = null)
            }
        })
        if (mode == MatchMode.RANGE && current.region == null) openRangeViewer(index)
    }

    /** 用新快照里的元素身份生成新规则，与当前生效选择器做差异比较并弹出确认框。 */
    fun prepareApplyRule(elementIndex: Int, rule: ElementRule, newIdentity: NodeIdentity) {
        if (newIdentity.selector.isBlank()) { error = "该元素缺少可用定位属性，请换一层"; return }
        val oldSelector = ElementSelectorBuilder.effectiveSelector(rule)
        val newSelector = ElementSelectorBuilder.effectiveSelector(
            rule.copy(element = newIdentity, selectorOverride = null)
        )
        pendingApply = PendingRuleApply(
            elementIndex = elementIndex,
            newIdentity = newIdentity,
            comparison = ElementRuleSelectorDiff.compare(oldSelector, newSelector),
        )
        error = null
    }

    fun applyPendingRule(pending: PendingRuleApply) {
        val current = spec.elements.getOrNull(pending.elementIndex) ?: run { pendingApply = null; return }
        val proposed = pending.comparison.proposedSelector
        if (proposed.isBlank()) {
            error = "去重后的选择器为空，无法应用新规则"
            pendingApply = null
            return
        }
        val newIdentity = pending.newIdentity
        val generatedSelector = ElementSelectorBuilder.effectiveSelector(
            current.copy(element = newIdentity, selectorOverride = null)
        )
        val override = if (proposed == generatedSelector) null else proposed
        val updatedElement = if (override == null) newIdentity else newIdentity.copy(selector = proposed)
        spec = spec.copy(elements = spec.elements.mapIndexed { i, item ->
            if (i != pending.elementIndex) item
            else item.copy(element = updatedElement, selectorOverride = override)
        })
        pendingApply = null
    }

    fun beginPicker(dest: PickerDestination) {
        if (saving || loadingSnapshot) return
        when (dest) {
            PickerDestination.MatchWindow -> picker = dest
            is PickerDestination.UpdateElement -> {
                if (spec.elements.getOrNull(dest.index) != null) picker = dest
            }
            PickerDestination.AddElement -> {
                if (spec.matchWindow == null) { error = "请先在规则描述中选择匹配窗口"; return }
                if (spec.elements.size >= CustomRuleSpecs.MAX_ELEMENTS) {
                    error = "元素规则不能超过 ${CustomRuleSpecs.MAX_ELEMENTS} 条"; return
                }
                picker = dest
            }
            PickerDestination.SetTarget -> {
                if (spec.matchWindow == null) { error = "请先在规则描述中选择匹配窗口"; return }
                picker = dest
            }
        }
    }

    fun onSnapshotPicked(snapshot: LearningSnapshot, dest: PickerDestination) {
        picker = null
        when (dest) {
            PickerDestination.MatchWindow -> {
                val ref = SnapshotRef(snapshot.savedAt, snapshot.selectedWindow, snapshot.tree.appId,
                    snapshot.tree.activityId, snapshot.width, snapshot.height)
                if (editing != null && ref.pkg != editing.pkg) {
                    error = "编辑规则时不能更换所属应用"; return
                }
                val label = creatorAppLabel(context, ref.pkg)
                spec = if (spec.pkg == ref.pkg) spec.copy(appName = label, matchWindow = ref, scopeConfirmed = false)
                else spec.copy(pkg = ref.pkg, appName = label, matchWindow = ref, elements = emptyList(),
                    action = FinalAction(type = spec.action.type), scopeConfirmed = false, activityIds = emptyList())
                error = null
            }
            PickerDestination.AddElement -> viewer = ViewerRequest.PickElement(snapshot, target = false)
            is PickerDestination.UpdateElement -> {
                val rule = spec.elements.getOrNull(dest.index)
                if (rule == null) { error = "元素规则不存在，可能已被删除"; return }
                val pkg = snapshot.tree.appId
                if (spec.pkg.isNotBlank() && pkg != spec.pkg) {
                    error = "所选快照属于其他应用（$pkg），不是当前规则的应用"
                    return
                }
                val nodes = snapshot.tree.nodes
                // 先按去掉几何约束后的语义身份在快照里找同一元素；唯一命中直接生成新规则，
                // 多个候选或找不到时再进入快照点选让用户指定。
                val signature = ElementSelectorBuilder.semanticIdentity(rule.element.selector)
                val matches = if (signature.isBlank()) emptyList() else nodes.filter { node ->
                    val selector = ElementSelectorBuilder.identity(node, pkg, nodes) ?: return@filter false
                    ElementSelectorBuilder.semanticIdentity(selector) == signature
                }
                if (matches.size == 1) {
                    val identity = ElementSelectorBuilder.identityOf(
                        matches[0], pkg, snapshot.savedAt, snapshot.selectedWindow, nodes
                    )
                    if (identity == null) error = "该元素缺少可用定位属性，请换一层"
                    else prepareApplyRule(dest.index, rule, identity)
                } else {
                    viewer = ViewerRequest.ReplaceElement(snapshot, dest.index)
                    error = null
                }
            }
            PickerDestination.SetTarget -> {
                viewer = when (spec.action.type) {
                    ActionType.SWIPE -> ViewerRequest.PickSwipe(snapshot, spec.action.swipeStart, spec.action.swipeEnd)
                    ActionType.CLICK, ActionType.LONG_CLICK -> ViewerRequest.PickPoint(snapshot, spec.action.point)
                    ActionType.OFFSET_CLICK -> {
                        val target = spec.action.targetElement
                        val initialNode = target?.takeIf {
                            it.snapshotSavedAt == snapshot.savedAt && it.windowId == snapshot.selectedWindow
                        }?.nodeId
                        ViewerRequest.OffsetElement(snapshot, initialNode)
                    }
                    else -> ViewerRequest.PickElement(snapshot, target = true)
                }
            }
        }
    }

    fun onViewerConfirm(result: SnapshotPickResult) {
        val request = viewer ?: return
        when (request) {
            is ViewerRequest.PickElement -> if (result is SnapshotPickResult.Element) {
                if (request.target) {
                    spec = spec.copy(action = spec.action.copy(targetElement = result.identity, targetSelectorOverride = null))
                } else {
                    val rule = ElementRule(
                        id = UUID.randomUUID().toString(),
                        name = CustomRuleSpecs.nextElementName(spec.elements),
                        element = result.identity,
                        mode = MatchMode.EXISTS,
                    )
                    spec = spec.copy(elements = spec.elements + rule)
                }
            }
            is ViewerRequest.ReplaceElement -> if (result is SnapshotPickResult.Element) {
                val rule = spec.elements.getOrNull(request.elementIndex)
                if (rule == null) error = "元素规则不存在，可能已被删除"
                else prepareApplyRule(request.elementIndex, rule, result.identity)
            }
            is ViewerRequest.OffsetElement -> if (result is SnapshotPickResult.Element) {
                // 第 1 步完成：记录目标元素，清掉旧偏移，立即进入第 2 步点选偏移后的点击位置。
                spec = spec.copy(action = spec.action.copy(
                    targetElement = result.identity,
                    targetSelectorOverride = null,
                    offsetXPercent = null,
                    offsetYPercent = null,
                ))
                viewer = ViewerRequest.OffsetPoint(request.snapshot, result.identity, null)
                error = null
                return
            }
            is ViewerRequest.OffsetPoint -> if (result is SnapshotPickResult.Point) {
                val element = spec.action.targetElement ?: request.element
                val offset = OffsetClickMath.offsetPercent(element, request.snapshot.width, request.snapshot.height, result.point)
                if (offset == null) {
                    error = "无法计算偏移：目标元素缺少有效边界，请重新选择元素"
                } else {
                    spec = spec.copy(action = spec.action.copy(
                        offsetXPercent = offset.first,
                        offsetYPercent = offset.second,
                    ))
                }
            }
            is ViewerRequest.SelectRange -> if (result is SnapshotPickResult.Region) {
                spec = spec.copy(elements = spec.elements.mapIndexed { i, item ->
                    if (i == request.elementIndex) item.copy(region = result.rect, mode = MatchMode.RANGE,
                        selectorOverride = null) else item
                })
            }
            is ViewerRequest.PickPoint -> if (result is SnapshotPickResult.Point) {
                spec = spec.copy(action = spec.action.copy(point = result.point))
            }
            is ViewerRequest.PickSwipe -> if (result is SnapshotPickResult.Swipe) {
                spec = spec.copy(action = spec.action.copy(swipeStart = result.start, swipeEnd = result.end),
                    config = spec.config.copy(swipeDirection = result.direction))
            }
        }
        viewer = null
        error = null
    }

    fun save() {
        if (saving) return
        saving = true
        error = null
        val pending = spec
        scope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    store.saveCustomRuleV2(pending, editingRule = editing, editingDraftId = editingDraftId)
                }
                AppState.userRules.value = store.loadUserRules()
                AppState.learnedRules.value = store.loadLearnedRules()
                AutomationRuntime.reloadCurrentRules()
                // 同步为规范化后的已保存规格，避免名称/备注 trim 后被误判为未保存修改。
                outcome.spec?.let { savedSpec -> if (savedSpec != spec) spec = savedSpec }
                // 保存生效不再弹「规则已生效」提示；仅草稿保存给出提示。
                if (!outcome.active) {
                    Toast.makeText(context, "已保存为草稿；内容完善后才能启用", Toast.LENGTH_LONG).show()
                    onPersisted(null, null, outcome.draft?.id ?: editingDraftId)
                } else {
                    // 不退出页面：把页面切换为「正在编辑刚保存的规则」，后续保存走更新而非重复新建。
                    outcome.rule?.let { savedRule ->
                        RuleCreatorHandoff.remember(savedRule, fromDraftId = editingDraftId)
                        onPersisted(savedRule.pkg, savedRule.id, null)
                    }
                }
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = e.message ?: "保存失败" }
            finally { saving = false }
        }
    }

    /** 规则快捷测试：只用当前草稿的元素条件匹配选中快照，不执行最终操作。 */
    fun runQuickTest(snapshots: List<LearningSnapshot>) {
        if (testing || snapshots.isEmpty()) return
        if (spec.elements.isEmpty()) { testError = "请先添加元素规则后再测试"; return }
        testing = true
        testError = null
        val currentSpec = spec
        scope.launch {
            try {
                val results = withContext(Dispatchers.Default) {
                    snapshots.map { snapshot -> RuleQuickTest.evaluate(currentSpec, snapshot) }
                }
                testResults = results
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { testError = e.message ?: "测试失败" }
            finally { testing = false }
        }
    }

    val currentViewer = viewer
    if (currentViewer != null) {
        val snapshot = currentViewer.snapshot
        when (currentViewer) {
            is ViewerRequest.PickElement -> {
                val target = if (currentViewer.target) spec.action.targetElement else null
                val initialNode = target?.takeIf {
                    it.snapshotSavedAt == snapshot.savedAt && it.windowId == snapshot.selectedWindow
                }?.nodeId
                SnapshotPickViewer(
                    snapshot = snapshot, mode = SnapshotPickMode.ELEMENT,
                    title = if (currentViewer.target) "选择点击目标" else "选择元素",
                    isCurrent = isCurrent, onBack = { viewer = null }, onConfirm = ::onViewerConfirm,
                    initialNodeId = initialNode,
                )
            }
            is ViewerRequest.SelectRange -> SnapshotPickViewer(
                snapshot = snapshot, mode = SnapshotPickMode.RANGE, title = "选择范围",
                isCurrent = isCurrent, onBack = { viewer = null }, onConfirm = ::onViewerConfirm,
                initialRegion = currentViewer.initial,
            )
            is ViewerRequest.PickPoint -> SnapshotPickViewer(
                snapshot = snapshot, mode = SnapshotPickMode.POINT, title = "选择点击坐标",
                isCurrent = isCurrent, onBack = { viewer = null }, onConfirm = ::onViewerConfirm,
                initialPoint = currentViewer.initial,
            )
            is ViewerRequest.PickSwipe -> SnapshotPickViewer(
                snapshot = snapshot, mode = SnapshotPickMode.SWIPE, title = "绘制滑动线",
                isCurrent = isCurrent, onBack = { viewer = null }, onConfirm = ::onViewerConfirm,
                initialSwipeStart = currentViewer.initialStart, initialSwipeEnd = currentViewer.initialEnd,
            )
            is ViewerRequest.ReplaceElement -> SnapshotPickViewer(
                snapshot = snapshot, mode = SnapshotPickMode.ELEMENT, title = "选择新快照中的元素",
                isCurrent = isCurrent, onBack = { viewer = null }, onConfirm = ::onViewerConfirm,
            )
            is ViewerRequest.OffsetElement -> SnapshotPickViewer(
                snapshot = snapshot, mode = SnapshotPickMode.ELEMENT,
                title = "第1步：选择目标元素",
                isCurrent = isCurrent, onBack = { viewer = null }, onConfirm = ::onViewerConfirm,
                initialNodeId = currentViewer.initialNodeId,
            )
            is ViewerRequest.OffsetPoint -> {
                val element = currentViewer.element
                val initial = run {
                    val b = element.bounds
                    val ox = spec.action.offsetXPercent
                    val oy = spec.action.offsetYPercent
                    if (b.size == 4 && ox != null && oy != null && snapshot.width > 0 && snapshot.height > 0) {
                        val w = (b[2] - b[0]).toFloat()
                        val h = (b[3] - b[1]).toFloat()
                        if (w > 0f && h > 0f) {
                            val cx = (b[0] + b[2]) / 2f
                            val cy = (b[1] + b[3]) / 2f
                            NormPoint(
                                ((cx + w * ox / 100f) / snapshot.width).coerceIn(0f, 1f),
                                ((cy + h * oy / 100f) / snapshot.height).coerceIn(0f, 1f),
                            )
                        } else null
                    } else null
                } ?: currentViewer.initialPoint
                SnapshotPickViewer(
                    snapshot = snapshot, mode = SnapshotPickMode.POINT,
                    title = "第2步：点选偏移后的点击位置",
                    isCurrent = isCurrent, onBack = { viewer = null }, onConfirm = ::onViewerConfirm,
                    initialPoint = initial,
                )
            }
        }
        return
    }

    SubpageHeader(
        if (editing == null && editingDraftId == null) "创建自定义规则" else "编辑自定义规则",
        ::requestBack, scroll, backEnabled = !saving, glassBlur = false,
    ) { top ->
        Column(Modifier.fillMaxSize().navigationBarsPadding().imePadding()) {
            LazyColumn(
                Modifier.weight(1f),
                state = scroll,
                contentPadding = PaddingValues(start = LsSpace.page, end = LsSpace.page,
                    top = top + LsSpace.card, bottom = LsSpace.card),
                verticalArrangement = Arrangement.Top,
            ) {
                item {
                    EditorCard(Modifier.padding(bottom = LsSpace.card)) {
                        DescriptionSection(
                            spec = spec, enabled = !saving && !loadingSnapshot,
                            onSpecChange = { spec = it },
                        )
                    }
                }
                item {
                    EditorCard(Modifier.padding(bottom = LsSpace.card)) {
                        MatchWindowSection(
                            spec = spec, enabled = !saving && !loadingSnapshot,
                            onSpecChange = { spec = it },
                            onPickWindow = { beginPicker(PickerDestination.MatchWindow) },
                            scopeConfirmed = spec.scopeConfirmed,
                            onScopeConfirmed = { on -> spec = spec.copy(scopeConfirmed = on) },
                            needsScopeConfirm = needsScopeConfirm,
                        )
                    }
                }
                // ③ 规则配置：标题与元素规则卡片仍属于同一张连续卡片（第一段 + 每张卡片一段），
                // 但每张 ElementRuleCard 是独立 Lazy item：只组合/测量可见卡片，滑动不再整体测量。
                item(key = "creator-step3-header") {
                    StepThreeCardSegment(
                        first = true,
                        last = spec.elements.isEmpty(),
                        modifier = if (spec.elements.isEmpty()) Modifier.padding(bottom = LsSpace.card) else Modifier,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("③ 规则配置", color = c.accentText, fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { beginPicker(PickerDestination.AddElement) },
                                enabled = !saving && !loadingSnapshot,
                            ) { Icon(Icons.Outlined.Add, "添加元素规则", tint = c.accentText) }
                        }
                        if (spec.elements.isEmpty()) {
                            Column(
                                Modifier.fillMaxWidth()
                                    .background(c.choicePillBg.copy(alpha = 0.55f).compositeOver(c.card), RoundedCornerShape(16.dp))
                                    .padding(16.dp),
                            ) {
                                Text("还没有元素规则", color = c.textPrimary, fontSize = 14.sp)
                                Spacer(Modifier.padding(top = 4.dp))
                                Text("点击右上角 + 从快照添加元素；多条元素规则需同时满足。",
                                    color = c.textSecondary, fontSize = 12.sp)
                            }
                        } else {
                            Text("全部元素规则需同时满足（AND）", color = c.textSecondary, fontSize = 12.sp)
                        }
                    }
                }
                itemsIndexed(spec.elements, key = { _, item -> "creator-step3-el:${item.id}" }) { index, rule ->
                    StepThreeCardSegment(
                        first = false,
                        last = index == spec.elements.lastIndex,
                        modifier = if (index == spec.elements.lastIndex) Modifier.padding(bottom = LsSpace.card) else Modifier,
                    ) {
                        key(rule.id) {
                            ElementRuleCard(
                                rule = rule, index = index,
                                enabled = !saving && !loadingSnapshot,
                                onRename = { name ->
                                    spec = spec.copy(elements = spec.elements.map { item ->
                                        if (item.id == rule.id) item.copy(name = name) else item
                                    })
                                },
                                onModeChange = { mode -> changeMode(index, mode) },
                                onCompareChange = { op ->
                                    spec = spec.copy(elements = spec.elements.map { item ->
                                        if (item.id == rule.id) item.copy(compare = op, selectorOverride = null) else item
                                    })
                                },
                                onValueChange = { text ->
                                    spec = spec.copy(elements = spec.elements.map { item ->
                                        if (item.id == rule.id) item.copy(value = text.toIntOrNull(), selectorOverride = null) else item
                                    })
                                },
                                onKeywordChange = { text ->
                                    spec = spec.copy(elements = spec.elements.map { item ->
                                        if (item.id == rule.id) item.copy(keyword = text, selectorOverride = null) else item
                                    })
                                },
                                selectorText = ElementSelectorBuilder.effectiveSelector(rule),
                                customSelector = rule.selectorOverride != null,
                                onSelectorChange = { text ->
                                    spec = spec.copy(elements = spec.elements.map { item ->
                                        if (item.id == rule.id) item.copy(selectorOverride = text) else item
                                    })
                                },
                                onResetSelector = {
                                    spec = spec.copy(elements = spec.elements.map { item ->
                                        if (item.id == rule.id) item.copy(selectorOverride = null) else item
                                    })
                                },
                                onReselectRange = { openRangeViewer(index) },
                                onPickNewSnapshot = { beginPicker(PickerDestination.UpdateElement(index)) },
                                onDelete = {
                                    spec = spec.copy(elements = spec.elements.filterNot { it.id == rule.id })
                                },
                            )
                        }
                    }
                }

                item {
                    EditorCard {
                        FinalActionSection(
                            spec = spec, enabled = !saving && !loadingSnapshot,
                            onSpecChange = { spec = it },
                            onPickTarget = { beginPicker(PickerDestination.SetTarget) },
                        )
                    }
                }
            }
            EditorCard(
                Modifier.padding(horizontal = LsSpace.page, vertical = LsSpace.listGap),
                padding = LsSpace.listGap,
            ) {
                val blocking = error ?: issues.firstOrNull()
                if (blocking != null) {
                    if (error != null) Text(blocking, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    else Text("内容不完整，可保存为草稿（完善后才能启用）：$blocking",
                        color = c.textSecondary, fontSize = 12.sp)
                }
                Button(
                    onClick = ::save,
                    enabled = isCurrent && !saving && !loadingSnapshot,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(50),
                    colors = ButtonDefaults.buttonColors(containerColor = c.actionPillBg, contentColor = c.accentText),
                ) {
                    Text(if (saving) "正在保存…" else if (editing == null && editingDraftId == null) "保存规则" else "保存修改",
                        fontSize = 15.sp, fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.padding(top = 8.dp))
                BuilderPillButton(
                    text = if (testing) "测试中…" else "规则快捷测试",
                    onClick = {
                        if (spec.elements.isEmpty()) testError = "请先添加元素规则后再测试"
                        else { testError = null; showTestPicker = true }
                    },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = isCurrent && !saving && !loadingSnapshot && !testing,
                )
                Text("勾选多个快照，用当前规则只校验元素识别，不执行最终操作", color = c.textSecondary, fontSize = 11.sp)
                testError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
            }
        }
    }

    val currentPicker = picker
    if (currentPicker != null) {
        val filterPkg = when (currentPicker) {
            PickerDestination.MatchWindow -> editing?.pkg
            is PickerDestination.UpdateElement -> spec.pkg.takeIf { it.isNotBlank() }
            else -> spec.matchWindow?.pkg
        }
        SnapshotPickerDialog(
            pkg = filterPkg,
            appName = spec.appName,
            onDismiss = { picker = null },
            onPick = { snapshot -> onSnapshotPicked(snapshot, currentPicker) },
        )
    }
    pendingApply?.let { pending ->
        val comparison = pending.comparison
        LsAlertDialog(
            onDismissRequest = { pendingApply = null },
            title = { Text("应用新规则", color = c.textHeading) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("当前规则：", color = c.textSecondary, fontSize = 12.sp)
                    Text(comparison.oldSelector.ifBlank { "（空）" }, color = c.textPrimary, fontSize = 12.sp)
                    Text("新快照规则：", color = c.textSecondary, fontSize = 12.sp)
                    Text(comparison.newSelector.ifBlank { "（空）" }, color = c.textPrimary, fontSize = 12.sp)
                    if (comparison.changes.isEmpty()) {
                        Text("两条规则一致，无需去除变化值。", color = c.textSecondary, fontSize = 12.sp)
                    } else {
                        Text("发现 ${comparison.changes.size} 处不一致：", color = c.accentText, fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold)
                        comparison.changes.forEach { change ->
                            Text("· ${change.message}", color = c.textPrimary, fontSize = 12.sp)
                        }
                        Text("是否去除变化值并应用新规则？", color = c.textSecondary, fontSize = 12.sp)
                    }
                    Text("建议应用的新规则：", color = c.textSecondary, fontSize = 12.sp)
                    Text(comparison.proposedSelector.ifBlank { "（无可用选择器）" }, color = c.accentText,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            },
            dismissButton = { Text("取消") },
            confirmButton = {
                Text("确定", color = if (comparison.proposedSelector.isBlank()) c.textTertiary else c.accentText)
            },
            onConfirm = {
                if (comparison.proposedSelector.isNotBlank()) applyPendingRule(pending)
                else { error = "去重后的选择器为空，无法应用新规则"; pendingApply = null }
            },
            onDismissClick = { pendingApply = null },
        )
    }
    if (showTestPicker) {
        SnapshotMultiPickerDialog(
            pkg = spec.pkg.takeIf { it.isNotBlank() },
            appName = spec.appName,
            onDismiss = { showTestPicker = false },
            onConfirm = { snapshots ->
                showTestPicker = false
                runQuickTest(snapshots)
            },
        )
    }
    testResults?.let { results ->
        RuleTestResultDialog(ruleName = spec.name, results = results, onDismiss = { testResults = null })
    }
    if (askDiscard) {
        LsAlertDialog(
            onDismissRequest = { askDiscard = false },
            dismissButton = { Text("继续编辑") },
            confirmButton = { Text("放弃修改") },
            title = { Text("放弃未保存的修改？", color = c.textHeading) },
            text = { Text("当前草稿尚未保存，返回后将丢失。", color = c.textSecondary) },
            onConfirm = { askDiscard = false; onBack() },
            onDismissClick = { askDiscard = false },
        )
    }
}

@Composable
private fun DescriptionSection(
    spec: CustomRuleSpec,
    enabled: Boolean,
    onSpecChange: (CustomRuleSpec) -> Unit,
) {
    val c = ls
    val colors = creatorFieldColors()
    Column(verticalArrangement = Arrangement.spacedBy(LsSpace.listGap)) {
        Text("① 规则描述", color = c.accentText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        OutlinedTextField(
            value = spec.name,
            onValueChange = { onSpecChange(spec.copy(name = it.take(CustomRuleSpecs.MAX_NAME))) },
            label = { Text("名称") },
            placeholder = { Text("例如：点击静音") },
            singleLine = true, enabled = enabled, isError = spec.name.isBlank(),
            colors = colors, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = spec.remark,
            onValueChange = { onSpecChange(spec.copy(remark = it.take(CustomRuleSpecs.MAX_REMARK))) },
            label = { Text("备注（可选）") },
            singleLine = true, enabled = enabled, colors = colors,
            shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth(),
        )
        Text("分类", color = c.textSecondary, fontSize = 12.sp)
        val currentType = SkipType.normalize(spec.skipType)
        SkipType.entries.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { type ->
                    ChoiceChip(type.label, currentType == type.key, {
                        if (enabled) onSpecChange(spec.copy(skipType = type.key))
                    }, Modifier.weight(1f), enabled = enabled)
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        Text("次数重置", color = c.textSecondary, fontSize = 12.sp)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf("activity" to "页面切换", "app" to "应用重开", "match" to "重新匹配").forEach { (key, label) ->
                ChoiceChip(label, spec.resetMatch == key, {
                    if (enabled) onSpecChange(spec.copy(resetMatch = key))
                }, Modifier.weight(1f), enabled = enabled)
            }
        }
    }
}

@Composable
private fun MatchWindowSection(
    spec: CustomRuleSpec,
    enabled: Boolean,
    onSpecChange: (CustomRuleSpec) -> Unit,
    onPickWindow: () -> Unit,
    scopeConfirmed: Boolean,
    onScopeConfirmed: (Boolean) -> Unit,
    needsScopeConfirm: Boolean,
) {
    val c = ls
    val colors = creatorFieldColors()
    Column(verticalArrangement = Arrangement.spacedBy(LsSpace.listGap)) {
        Text("② 匹配窗口与命中提示", color = c.accentText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        val window = spec.matchWindow
        val snapshotActivity = window?.activityId?.trim()?.takeIf { it.isNotEmpty() }
        val effectiveActivities = CustomRuleSpecs.effectiveActivityIds(spec)
        SettingRow(
            title = "匹配窗口",
            subtitle = when {
                window == null -> "选择一张快照，作为匹配的目标应用页面（Activity）"
                else -> "${spec.appName.ifBlank { spec.pkg }} · ${creatorTime(window.savedAt)} · ${window.width}×${window.height}"
            },
            trailing = { Text("›", fontSize = 20.sp, color = c.accentText) },
            onClick = { if (enabled) onPickWindow() },
        )
        var activityText by remember { mutableStateOf(spec.activityIds.joinToString("\n")) }
        if (window != null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("快照识别页面：${snapshotActivity ?: "未识别"}", color = c.textSecondary, fontSize = 12.sp,
                    modifier = Modifier.weight(1f))
                if (snapshotActivity != null && spec.activityIds.isEmpty() && enabled) {
                    Text("填入", color = c.accentText, fontSize = 12.sp,
                        modifier = Modifier.clickable {
                            activityText = snapshotActivity
                            onSpecChange(spec.copy(activityIds = listOf(snapshotActivity)))
                        }.padding(4.dp))
                }
            }
        }
        OutlinedTextField(
            value = activityText,
            onValueChange = { text ->
                activityText = text
                onSpecChange(spec.copy(activityIds = CustomRuleSpecs.parseActivityLines(text)))
            },
            label = { Text("Activity（可手动填写多个，每行一个）") },
            placeholder = { Text(snapshotActivity ?: "未识别页面；留空按应用范围匹配") },
            supportingText = {
                Text(
                    if (effectiveActivities.isEmpty()) "当前生效：应用范围（不限定页面）"
                    else "当前生效（${effectiveActivities.size} 个）：${effectiveActivities.joinToString("、")}",
                    fontSize = 11.sp,
                )
            },
            enabled = enabled,
            colors = colors,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.fillMaxWidth(),
            minLines = 1,
            maxLines = 5,
        )
        Text("手填后覆盖快照识别结果；多个页面各写一行，规则只在列出的 Activity 上匹配。",
            color = c.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("命中时 Toast 提示", color = c.textPrimary, fontSize = 13.sp)
                Text("规则命中时弹出 Toast，显示当前规则名称", color = c.textSecondary, fontSize = 11.sp)
            }
            LSSwitch(checked = spec.toastOnMatch, interactive = enabled, onCheckedChange = { on ->
                if (enabled) onSpecChange(spec.copy(toastOnMatch = on))
            })
        }
        if (needsScopeConfirm) {
            Text("未限定页面 Activity（快照未识别且未手动填写），将按应用范围匹配。",
                color = c.textSecondary, fontSize = 12.sp, lineHeight = 18.sp)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = scopeConfirmed, enabled = enabled, onCheckedChange = { on -> onScopeConfirmed(on) })
                Text("我确认按应用范围匹配", color = c.textPrimary, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun EditorCard(
    modifier: Modifier = Modifier,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = ls
    val radiusPx = with(LocalDensity.current) { 22.dp.toPx() }
    val strokeWidth = with(LocalDensity.current) { 1.dp.toPx() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 编辑页专用实色卡片：drawWithCache 缓存 Path，无 clip/RenderEffect/半透明玻璃层，
            // 滚动时只重放已缓存的圆角矩形绘制命令，降低每帧 UI 线程录制开销。
            .drawWithCache {
                val corner = CornerRadius(radiusPx, radiusPx)
                val path = Path().apply {
                    addRoundRect(RoundRect(Rect(0f, 0f, size.width, size.height), corner, corner, corner, corner))
                }
                onDrawBehind {
                    drawPath(path, c.card)
                    drawPath(path, c.glassBorder, style = Stroke(strokeWidth))
                }
            }
            .padding(padding),
        content = content,
    )
}

@Composable
private fun StepThreeCardSegment(
    first: Boolean,
    last: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = ls
    val density = LocalDensity.current
    val radius = 22.dp
    val strokeWidth = with(density) { 1.dp.toPx() }
    Column(
        modifier = modifier
            .fillMaxWidth()
            // 分段卡片同样改用 drawWithCache 缓存 Path + 实色卡面，不创建 clip 层；
            // 滚动时不再每帧 new Path/RoundRect 或做半透明合成。
            .drawWithCache {
                val r = with(density) { radius.toPx() }
                val corner = CornerRadius(r, r)
                val none = CornerRadius(0f, 0f)
                val path = Path().apply {
                    addRoundRect(RoundRect(
                        rect = Rect(0f, 0f, size.width, size.height),
                        topLeft = if (first) corner else none,
                        topRight = if (first) corner else none,
                        bottomRight = if (last) corner else none,
                        bottomLeft = if (last) corner else none,
                    ))
                }
                onDrawBehind {
                    drawPath(path = path, color = c.card)
                    // 只描外轮廓：首段跳过底边、末段跳过顶边、中间段只留左右两条边，
                    // 这样多个 Lazy item 拼起来仍是一张连续的 ③ 规则配置卡片。
                    clipRect(
                        left = 0f,
                        top = if (first) 0f else strokeWidth / 2f,
                        right = size.width,
                        bottom = if (last) size.height else size.height - strokeWidth / 2f,
                    ) {
                        drawPath(path = path, color = c.glassBorder, style = Stroke(width = strokeWidth))
                    }
                }
            }
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = if (first) 16.dp else LsSpace.rulesGap,
                bottom = if (last) 16.dp else 0.dp,
            ),
        content = content,
    )
}

@Composable
private fun FinalActionSection(
    spec: CustomRuleSpec,
    enabled: Boolean,
    onSpecChange: (CustomRuleSpec) -> Unit,
    onPickTarget: () -> Unit,
) {
    val c = ls
    val colors = creatorFieldColors()
    val type = spec.action.type
    val config = spec.config
    var advanced by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(LsSpace.listGap)) {
        Text("④ 最终操作", color = c.accentText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        val actionOrder = listOf(
            ActionType.CLICK, ActionType.CLICK_NODE, ActionType.CLICK_CENTER,
            ActionType.LONG_CLICK, ActionType.LONG_CLICK_NODE, ActionType.LONG_CLICK_CENTER,
            ActionType.OFFSET_CLICK, ActionType.BACK, ActionType.SWIPE,
        )
        val options = if (type == ActionType.LEGACY_CLICK) actionOrder + ActionType.LEGACY_CLICK else actionOrder
        options.chunked(3).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                row.forEach { option ->
                    ChoiceChip(option.label, type == option, {
                        if (enabled) onSpecChange(spec.copy(action = spec.action.copy(type = option)))
                    }, Modifier.weight(1f), enabled = enabled)
                }
                repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
        val elementTargetActions = setOf(
            ActionType.CLICK_NODE, ActionType.CLICK_CENTER, ActionType.LONG_CLICK_NODE,
            ActionType.LONG_CLICK_CENTER, ActionType.OFFSET_CLICK, ActionType.LEGACY_CLICK,
        )
        val pointActions = setOf(ActionType.CLICK, ActionType.LONG_CLICK)
        val needsElementTarget = type in elementTargetActions
        val needsPoint = type in pointActions
        val needsSwipe = type == ActionType.SWIPE
        val needsOffset = type == ActionType.OFFSET_CLICK
        val needsTarget = needsElementTarget || needsPoint || needsSwipe
        if (type == null) {
            BuilderPillButton("设置目标", {}, Modifier.fillMaxWidth(), enabled = false)
            Text("请选择一种执行动作", color = c.textTertiary, fontSize = 12.sp)
        } else if (needsTarget) {
            val chosen = when {
                needsOffset -> spec.action.targetElement != null &&
                    spec.action.offsetXPercent != null && spec.action.offsetYPercent != null
                needsPoint -> spec.action.point != null
                needsSwipe -> spec.action.swipeStart != null && spec.action.swipeEnd != null
                else -> spec.action.targetElement != null
            }
            val buttonLabel = when {
                needsOffset -> if (chosen) "重新设置偏移点击（元素 + 坐标）" else "设置偏移点击（先选元素再选坐标）"
                needsSwipe -> if (chosen) "重新绘制滑动线" else "设置滑动线"
                needsPoint -> if (type == ActionType.LONG_CLICK) {
                    if (chosen) "重新设置长按位置" else "设置长按位置"
                } else if (chosen) "重新设置点击位置" else "设置点击位置"
                else -> if (chosen) "重新设置目标" else "设置目标"
            }
            BuilderPillButton(
                buttonLabel,
                { if (enabled) onPickTarget() },
                Modifier.fillMaxWidth(), enabled = enabled, primary = true,
            )
            val summary = when (type) {
                ActionType.OFFSET_CLICK -> {
                    val element = spec.action.targetElement
                    val ox = spec.action.offsetXPercent
                    val oy = spec.action.offsetYPercent
                    when {
                        element == null -> "尚未设置偏移点击：先选目标元素，再点选偏移坐标"
                        ox == null || oy == null -> "已选目标元素：${element.label()} · 还需点选偏移坐标"
                        else -> "目标：${element.label()} · 偏移 X " +
                            String.format(Locale.US, "%+.2f%%", ox) + " / Y " +
                            String.format(Locale.US, "%+.2f%%", oy) + "（相对元素中心；宽度/高度 = 100%）"
                    }
                }
                ActionType.CLICK -> spec.action.point?.let {
                    "点击位置：(${(it.fx * 100).roundToInt()}%, ${(it.fy * 100).roundToInt()}%)（窗口比例）"
                } ?: "尚未设置点击位置"
                ActionType.LONG_CLICK -> spec.action.point?.let {
                    "长按位置：(${(it.fx * 100).roundToInt()}%, ${(it.fy * 100).roundToInt()}%)（窗口比例）"
                } ?: "尚未设置长按位置"
                ActionType.SWIPE -> {
                    val s = spec.action.swipeStart
                    val e = spec.action.swipeEnd
                    if (s != null && e != null) {
                        "方向：${CustomRuleSpecs.swipeDirectionLabel(config.swipeDirection)} · " +
                            "起点(${(s.fx * 100).roundToInt()}%, ${(s.fy * 100).roundToInt()}%) → " +
                            "终点(${(e.fx * 100).roundToInt()}%, ${(e.fy * 100).roundToInt()}%)"
                    } else "尚未绘制滑动线"
                }
                else -> spec.action.targetElement?.let { "已选：${it.label()}" } ?: "尚未设置点击目标元素"
            }
            Text(summary, color = c.textSecondary, fontSize = 12.sp)
            if (needsElementTarget && spec.action.targetElement != null) {
                val targetSelector = CustomRuleSpecs.effectiveTargetSelector(spec.action).orEmpty()
                OutlinedTextField(
                    value = targetSelector,
                    onValueChange = { text ->
                        if (enabled) onSpecChange(spec.copy(action = spec.action.copy(targetSelectorOverride = text)))
                    },
                    label = { Text("目标元素定位规则（GKD 选择器，可编辑）") },
                    enabled = enabled,
                    isError = targetSelector.isBlank(),
                    colors = colors,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                )
                if (spec.action.targetSelectorOverride != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("已手动编辑定位规则；重新设置目标会恢复自动生成", color = c.textSecondary,
                            fontSize = 11.sp, lineHeight = 16.sp, modifier = Modifier.weight(1f))
                        Text("恢复自动", color = c.accentText, fontSize = 12.sp,
                            modifier = Modifier.clickable(enabled = enabled) {
                                if (enabled) onSpecChange(spec.copy(action = spec.action.copy(targetSelectorOverride = null)))
                            }.padding(4.dp))
                    }
                } else {
                    Text("可手动修改定位规则；留空会阻止保存。", color = c.textSecondary, fontSize = 11.sp)
                }
            }
        } else if (type == ActionType.BACK) {
            Text("命中后执行系统返回按键", color = c.textSecondary, fontSize = 12.sp)
        }
        when (type) {
            ActionType.CLICK -> Text("点击：按快照中选定的自定义位置点击（窗口比例换算，触摸执行），不依赖节点点击事件。",
                color = c.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            ActionType.LONG_CLICK -> Text("长按：在指定坐标位置触摸长按约 500 毫秒。",
                color = c.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            ActionType.CLICK_CENTER, ActionType.LONG_CLICK_CENTER -> Text("中心点点击 / 中心点长按：默认触摸匹配目标元素的当前中心，不发送节点点击事件；与「节点点击 / 节点长按」不同。",
                color = c.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            ActionType.OFFSET_CLICK -> Text("偏移点击：第1步选择目标元素，第2步在快照上点选点击位置；以元素中心为原点按元素宽高换算偏移百分比，执行时获取命中元素当前中心并点击偏移后的位置。",
                color = c.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            ActionType.SWIPE -> Text("滑动：在快照上从起点拖到终点画出滑动线，记录方向与时长，触发时按屏幕比例执行。",
                color = c.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            ActionType.LEGACY_CLICK -> Text("旧版兼容动作：对目标元素执行点击（可点走 ACTION_CLICK，否则触摸中心）。",
                color = c.textSecondary, fontSize = 11.sp, lineHeight = 16.sp)
            else -> Unit
        }
        if (type == ActionType.SWIPE) {
            Text("滑动方向：${CustomRuleSpecs.swipeDirectionLabel(config.swipeDirection)}（由划线起点→终点决定）",
                color = c.textSecondary, fontSize = 12.sp)
            OutlinedTextField(
                value = config.swipeDurationMs.toString(),
                onValueChange = { text ->
                    if (enabled) onSpecChange(spec.copy(config = config.copy(
                        swipeDurationMs = text.filter(Char::isDigit).take(5).toLongOrNull() ?: 0L)))
                },
                label = { Text("滑动时长（毫秒，50-2000）") },
                colors = colors, singleLine = true, shape = RoundedCornerShape(14.dp),
                enabled = enabled, isError = config.swipeDurationMs !in 50..2000,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (type == null) return@Column
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = config.delayMs?.toString().orEmpty(),
                onValueChange = { text ->
                    if (enabled) onSpecChange(spec.copy(config = config.copy(
                        delayMs = text.filter(Char::isDigit).take(10).toLongOrNull())))
                },
                label = { Text("动作延迟（毫秒）") }, placeholder = { Text("继承") },
                colors = colors, singleLine = true, shape = RoundedCornerShape(14.dp),
                enabled = enabled, modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                value = config.maxCount?.toString().orEmpty(),
                onValueChange = { text ->
                    if (enabled) onSpecChange(spec.copy(config = config.copy(
                        maxCount = text.filter(Char::isDigit).take(9).toIntOrNull())))
                },
                label = { Text("最多次数") }, placeholder = { Text("不限") },
                colors = colors, singleLine = true, shape = RoundedCornerShape(14.dp),
                enabled = enabled, modifier = Modifier.weight(1f),
            )
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = config.cooldownMs?.toString().orEmpty(),
                onValueChange = { text ->
                    if (enabled) onSpecChange(spec.copy(config = config.copy(
                        cooldownMs = text.filter(Char::isDigit).take(10).toLongOrNull())))
                },
                label = { Text("动作冷却（毫秒）") }, placeholder = { Text("默认") },
                colors = colors, singleLine = true, shape = RoundedCornerShape(14.dp),
                enabled = enabled, modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.weight(1f))
        }
        if (type == ActionType.CLICK || type == ActionType.CLICK_CENTER ||
            type == ActionType.OFFSET_CLICK || type == ActionType.LEGACY_CLICK) {
            LearnedTapFields(LearnedTap(config.tapRoute, config.tapMillis), enabled) { next ->
                onSpecChange(spec.copy(config = config.copy(tapRoute = next.route, tapMillis = next.millis)))
            }
        }
        Row(
            Modifier.fillMaxWidth().clickable(enabled = enabled) { advanced = !advanced }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(if (advanced) "▾ 高级参数" else "▸ 高级参数", color = c.accentText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Text("  匹配时长 / 匹配延迟", color = c.textTertiary, fontSize = 11.sp)
        }
        if (advanced) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = config.matchTimeMs?.toString().orEmpty(),
                    onValueChange = { text ->
                        if (enabled) onSpecChange(spec.copy(config = config.copy(
                            matchTimeMs = text.filter(Char::isDigit).take(10).toLongOrNull())))
                    },
                    label = { Text("匹配时长（毫秒）") }, placeholder = { Text("不限") },
                    colors = colors, singleLine = true, shape = RoundedCornerShape(14.dp),
                    enabled = enabled, modifier = Modifier.weight(1f),
                )
                OutlinedTextField(
                    value = config.matchDelayMs?.toString().orEmpty(),
                    onValueChange = { text ->
                        if (enabled) onSpecChange(spec.copy(config = config.copy(
                            matchDelayMs = text.filter(Char::isDigit).take(10).toLongOrNull())))
                    },
                    label = { Text("匹配延迟（毫秒）") }, placeholder = { Text("无") },
                    colors = colors, singleLine = true, shape = RoundedCornerShape(14.dp),
                    enabled = enabled, modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
