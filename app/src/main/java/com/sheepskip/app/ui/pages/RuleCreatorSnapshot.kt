package com.sheepskip.app.ui.pages

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.launch
import com.sheepskip.app.ai.AiSnapshotNode
import com.sheepskip.app.customrule.ElementSelectorBuilder
import com.sheepskip.app.customrule.CustomRuleSpecs
import com.sheepskip.app.customrule.NodeIdentity
import com.sheepskip.app.customrule.NormPoint
import com.sheepskip.app.customrule.RegionRect
import com.sheepskip.app.customrule.SnapshotHitPicker
import com.sheepskip.app.engine.LearningSnapshot
import com.sheepskip.app.engine.LearningSnapshotStore
import com.sheepskip.app.ui.SubpageHeader
import com.sheepskip.app.ui.theme.LsSpace
import com.sheepskip.app.ui.theme.ls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

internal enum class SnapshotPickMode { ELEMENT, RANGE, POINT, SWIPE }

internal sealed interface SnapshotPickResult {
    data class Element(val identity: NodeIdentity) : SnapshotPickResult
    data class Region(val rect: RegionRect) : SnapshotPickResult
    data class Point(val point: NormPoint) : SnapshotPickResult
    data class Swipe(val start: NormPoint, val end: NormPoint, val direction: String) : SnapshotPickResult
}

@Composable
internal fun BuilderPillButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    primary: Boolean = false,
) {
    val c = ls
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = 46.dp),
        shape = RoundedCornerShape(50),
        border = if (primary && enabled) androidx.compose.foundation.BorderStroke(1.5.dp, c.accentText) else null,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (primary) c.actionPillBg else c.choicePillBg,
            contentColor = if (primary) c.accentText else c.choicePillText,
            disabledContainerColor = c.choicePillBg.copy(alpha = 0.45f),
            disabledContentColor = c.textTertiary,
        ),
    ) {
        Text(text, fontSize = 14.sp, fontWeight = if (primary) FontWeight.SemiBold else FontWeight.Normal)
    }
}

/** 快照瀑布流弹窗：只列出 pkg（为空则全部应用）下可保存画面/节点的非录制快照。 */
@Composable
internal fun SnapshotPickerDialog(
    pkg: String?,
    appName: String,
    onDismiss: () -> Unit,
    onPick: (LearningSnapshot) -> Unit,
) {
    val c = ls
    val context = LocalContext.current
    val archive = remember(context) { LearningSnapshotStore(context.noBackupFilesDir) }
    val pager = remember(pkg) { SnapshotPager(archive, pkg) }
    var snapshots by remember(pkg) { mutableStateOf<List<LearningSnapshot>?>(null) }
    var error by remember(pkg) { mutableStateOf<String?>(null) }
    var hasMore by remember(pkg) { mutableStateOf(false) }
    var loadingMore by remember(pkg) { mutableStateOf(false) }
    var scrolled by remember(pkg) { mutableStateOf(false) }
    val gridState = rememberLazyStaggeredGridState()
    val scope = rememberCoroutineScope()
    fun loadMore() {
        if (loadingMore || !hasMore) return
        loadingMore = true
        scope.launch {
            try {
                val more = pager.nextPage()
                if (more.isNotEmpty()) snapshots = snapshots.orEmpty() + more
                hasMore = pager.hasMore
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = e.message ?: "快照读取失败"
            } finally {
                loadingMore = false
            }
        }
    }
    LaunchedEffect(pkg) {
        runCatching { pager.firstPage() }.onSuccess {
            snapshots = it
            hasMore = pager.hasMore
        }.onFailure {
            error = it.message ?: "快照读取失败"
            snapshots = emptyList()
            hasMore = false
        }
    }
    val nearBottom by remember {
        derivedStateOf {
            val info = gridState.layoutInfo
            val total = info.totalItemsCount
            if (total == 0) false
            else (info.visibleItemsInfo.maxOfOrNull { it.index } ?: -1) >= total - 2
        }
    }
    LaunchedEffect(gridState, pkg) {
        snapshotFlow { gridState.firstVisibleItemIndex > 0 || gridState.firstVisibleItemScrollOffset > 0 }
            .collect { if (it) scrolled = true }
    }
    LaunchedEffect(nearBottom, snapshots?.size, hasMore, scrolled) {
        if (scrolled && nearBottom && hasMore && !loadingMore && snapshots != null) loadMore()
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.86f),
            shape = RoundedCornerShape(24.dp),
            color = c.card,
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("选择快照", color = c.textHeading, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "关闭", tint = c.textSecondary) }
                }
                Text(
                    if (pkg == null) "显示全部应用快照 · 点击缩略图选择"
                    else "只显示${appName.ifBlank { "该应用" }}的快照 · 点击缩略图选择",
                    color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 10.dp),
                )
                val list = snapshots
                when {
                    list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = c.accentText)
                            Spacer(Modifier.height(10.dp))
                            Text("正在读取本机快照…", color = c.textSecondary, fontSize = 13.sp)
                        }
                    }
                    list.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(error ?: "暂无可用的快照。请先在目标应用开启快照学习并保存快照。",
                            color = c.textSecondary, fontSize = 13.sp)
                    }
                    else -> LazyVerticalStaggeredGrid(
                        columns = StaggeredGridCells.Fixed(2),
                        state = gridState,
                        modifier = Modifier.fillMaxSize(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalItemSpacing = 10.dp,
                        contentPadding = PaddingValues(bottom = 8.dp),
                    ) {
                        items(list, key = { it.savedAt }) { snapshot ->
                            SnapshotThumbCard(snapshot, showApp = pkg == null) { onPick(snapshot) }
                        }
                        if (hasMore || loadingMore) {
                            item(key = "snapshot-more", span = StaggeredGridItemSpan.FullLine) {
                                Box(Modifier.fillMaxWidth().padding(vertical = 4.dp), contentAlignment = Alignment.Center) {
                                    if (loadingMore) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            CircularProgressIndicator(Modifier.size(16.dp), color = c.accentText, strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                            Text("正在加载更多快照…", color = c.textSecondary, fontSize = 12.sp)
                                        }
                                    } else {
                                        Text("加载更多", color = c.accentText, fontSize = 12.sp,
                                            modifier = Modifier.clickable { loadMore() }.padding(6.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun SnapshotThumbCard(
    snapshot: LearningSnapshot,
    showApp: Boolean = false,
    selected: Boolean? = null,
    onClick: () -> Unit,
) {
    val c = ls
    var bitmap by remember(snapshot.savedAt) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(snapshot.savedAt) {
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = snapshot.screenshotBytes() ?: return@runCatching null
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        bitmap = decoded
    }
    DisposableEffect(bitmap) {
        val owned = bitmap
        onDispose { owned?.recycle() }
    }
    Box(Modifier.fillMaxWidth()) {
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.choicePillBg)
                .clickable(onClick = onClick).padding(8.dp),
        ) {
            val picture = bitmap
            if (picture != null) {
                Image(
                    bitmap = picture.asImageBitmap(),
                    contentDescription = "快照预览",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth()
                        .aspectRatio((snapshot.width.toFloat() / snapshot.height).coerceIn(0.25f, 2.2f))
                        .clip(RoundedCornerShape(10.dp)).background(c.card),
                )
            } else {
                SnapshotFallbackThumb(snapshot)
            }
            Spacer(Modifier.height(6.dp))
            Text(formatSnapshotTime(snapshot.savedAt), color = c.textPrimary, fontSize = 12.sp, maxLines = 1)
            Text("${snapshot.width}×${snapshot.height} · ${snapshot.tree.nodes.size} 个控件",
                color = c.textTertiary, fontSize = 11.sp, maxLines = 1)
            if (showApp) {
                Text(snapshot.tree.appId, color = c.textSecondary, fontSize = 10.sp, maxLines = 1)
            }
        }
        if (selected != null) {
            Box(
                Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape)
                    .background(if (selected) c.accentText else c.card.copy(alpha = 0.9f))
                    .border(1.5.dp, if (selected) c.accentText else c.textTertiary, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) Icon(Icons.Filled.Check, "已选择", tint = c.card, modifier = Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun SnapshotFallbackThumb(snapshot: LearningSnapshot) {
    val c = ls
    Canvas(Modifier.fillMaxWidth().height(120.dp).clip(RoundedCornerShape(10.dp)).background(c.card)) {
        if (snapshot.width <= 0 || snapshot.height <= 0) return@Canvas
        val sx = size.width / snapshot.width
        val sy = size.height / snapshot.height
        val nodes = snapshot.tree.nodes.filter {
            ElementSelectorBuilder.intAttr(it, "right") > ElementSelectorBuilder.intAttr(it, "left") &&
                ElementSelectorBuilder.intAttr(it, "bottom") > ElementSelectorBuilder.intAttr(it, "top")
        }.take(500)
        for (node in nodes) {
            val l = ElementSelectorBuilder.intAttr(node, "left") * sx
            val t = ElementSelectorBuilder.intAttr(node, "top") * sy
            val r = ElementSelectorBuilder.intAttr(node, "right") * sx
            val b = ElementSelectorBuilder.intAttr(node, "bottom") * sy
            drawRect(color = c.accentText.copy(alpha = 0.22f), topLeft = Offset(l, t),
                size = Size(r - l, b - t), style = Stroke(width = 0.6f))
        }
    }
}

internal fun formatSnapshotTime(savedAt: Long): String =
    SimpleDateFormat("MM-dd HH:mm:ss", Locale.CHINA).format(java.util.Date(savedAt))

/**
 * 快照展示界面：元素选点（渲染节点边框 + 上下层级微调）、范围拖拽、坐标落点。
 * 所有坐标都映射回快照源像素。
 */
@Composable
internal fun SnapshotPickViewer(
    snapshot: LearningSnapshot,
    mode: SnapshotPickMode,
    title: String,
    isCurrent: Boolean,
    onBack: () -> Unit,
    onConfirm: (SnapshotPickResult) -> Unit,
    initialNodeId: Int? = null,
    initialRegion: RegionRect? = null,
    initialPoint: NormPoint? = null,
    initialSwipeStart: NormPoint? = null,
    initialSwipeEnd: NormPoint? = null,
) {
    val c = ls
    val layer = remember(snapshot.savedAt) { snapshot.windowLayer(0) }
    val snapW = layer.width
    val snapH = layer.height
    val byId = remember(layer) { layer.tree.nodes.associateBy { it.id } }
    val scroll = rememberScrollState()

    var screenshot by remember(layer) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(layer) {
        val decoded = withContext(Dispatchers.IO) {
            runCatching {
                val bytes = layer.screenshotBytes() ?: return@runCatching null
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            }.getOrNull()
        }
        screenshot = decoded
    }
    DisposableEffect(screenshot) {
        val owned = screenshot
        onDispose { owned?.recycle() }
    }

    // 点击点上的全部可见命中（不仅是树最深节点的祖先链），按面积从小到大排列：
    // 这样浅层小徽标/小文本不会被深层的大容器挡住，与原生快照点选的粒度一致；
    // 上一层级 / 下一层级 在这组候选里由小到大、由大到小切换。
    var candidates by remember(layer) { mutableStateOf<List<Int>>(emptyList()) }
    var level by remember(layer) { mutableIntStateOf(0) }
    var region by remember(layer) { mutableStateOf(initialRegion) }
    var dragStart by remember(layer) { mutableStateOf<Pair<Int, Int>?>(null) }
    var dragEnd by remember(layer) { mutableStateOf<Pair<Int, Int>?>(null) }
    var point by remember(layer) { mutableStateOf(initialPoint) }
    var swipeStart by remember(layer) { mutableStateOf(initialSwipeStart) }
    var swipeEnd by remember(layer) { mutableStateOf(initialSwipeEnd) }

    LaunchedEffect(layer, initialNodeId) {
        val start = initialNodeId?.let { byId[it] }
        if (start != null) {
            val ordered = SnapshotHitPicker.orderedAncestors(start, byId)
            candidates = ordered.map { it.id }
            level = candidates.indexOf(start.id).coerceAtLeast(0)
        }
    }
    val selectedId = candidates.getOrNull(level)
    val selectedNode = selectedId?.let { byId[it] }

    androidx.activity.compose.BackHandler(enabled = isCurrent) { onBack() }

    SubpageHeader(title, onBack, scroll) { top ->
        Column(Modifier.fillMaxSize().navigationBarsPadding()) {
            val pickActivity = layer.tree.activityId?.takeIf { it.isNotBlank() } ?: snapshot.tree.activityId
            Text(
                "Activity：${pickActivity ?: "未识别"}",
                color = c.textSecondary, fontSize = 12.sp, maxLines = 2,
                modifier = Modifier.fillMaxWidth().padding(start = LsSpace.page, end = LsSpace.page, top = top + 4.dp),
            )
            Box(
                modifier = Modifier.fillMaxWidth().weight(1f)
                    .padding(start = LsSpace.page, end = LsSpace.page, top = 6.dp, bottom = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    val ratio = snapW.toFloat() / snapH.toFloat()
                    val cw = if (maxWidth / maxHeight > ratio) maxHeight * ratio else maxWidth
                    val ch = cw / ratio
                    Canvas(
                        Modifier.size(cw, ch).clip(RoundedCornerShape(12.dp)).background(c.card)
                            .pointerInput(layer, mode) {
                                fun source(px: Float, py: Float, viewW: Int, viewH: Int): Pair<Int, Int> {
                                    val x = (px / viewW * snapW).roundToInt().coerceIn(0, snapW - 1)
                                    val y = (py / viewH * snapH).roundToInt().coerceIn(0, snapH - 1)
                                    return x to y
                                }
                                if (mode == SnapshotPickMode.RANGE || mode == SnapshotPickMode.SWIPE) {
                                    detectDragGestures(
                                        onDragStart = { offset ->
                                            val p = source(offset.x, offset.y, size.width, size.height)
                                            dragStart = p; dragEnd = p
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            dragEnd = source(change.position.x, change.position.y, size.width, size.height)
                                        },
                                        onDragEnd = {
                                            val s = dragStart; val e = dragEnd
                                            if (s != null && e != null) {
                                                if (mode == SnapshotPickMode.RANGE) {
                                                    val x1 = minOf(s.first, e.first)
                                                    val x2 = maxOf(s.first, e.first)
                                                    val y1 = minOf(s.second, e.second)
                                                    val y2 = maxOf(s.second, e.second)
                                                    if (x2 - x1 >= 2 && y2 - y1 >= 2) {
                                                        region = RegionRect(x1, y1, x2, y2, snapW, snapH)
                                                    }
                                                } else {
                                                    // 滑动：从起点拖到终点画线，记录两个归一化坐标点（方向由两点计算）。
                                                    val dx = e.first - s.first
                                                    val dy = e.second - s.second
                                                    if (dx * dx + dy * dy >= 16) {
                                                        swipeStart = NormPoint(
                                                            (s.first.toFloat() / snapW).coerceIn(0f, 1f),
                                                            (s.second.toFloat() / snapH).coerceIn(0f, 1f),
                                                        )
                                                        swipeEnd = NormPoint(
                                                            (e.first.toFloat() / snapW).coerceIn(0f, 1f),
                                                            (e.second.toFloat() / snapH).coerceIn(0f, 1f),
                                                        )
                                                    }
                                                }
                                            }
                                            dragStart = null; dragEnd = null
                                        },
                                        onDragCancel = { dragStart = null; dragEnd = null },
                                    )
                                } else {
                                    detectTapGestures { offset ->
                                        val (x, y) = source(offset.x, offset.y, size.width, size.height)
                                        when (mode) {
                                            SnapshotPickMode.ELEMENT -> {
                                                val hits = SnapshotHitPicker.orderedHits(layer.tree.nodes, x, y)
                                                if (hits.isNotEmpty()) {
                                                    candidates = hits.map { it.id }
                                                    level = 0
                                                }
                                            }
                                            SnapshotPickMode.POINT -> {
                                                point = NormPoint(
                                                    (x.toFloat() / snapW).coerceIn(0f, 1f),
                                                    (y.toFloat() / snapH).coerceIn(0f, 1f),
                                                )
                                            }
                                            else -> Unit
                                        }
                                    }
                                }
                            },
                    ) {
                        if (snapW <= 0 || snapH <= 0) return@Canvas
                        val sx = size.width / snapW
                        val sy = size.height / snapH
                        val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
                        val canvas = drawContext.canvas.nativeCanvas
                        canvas.save()
                        canvas.clipRect(0f, 0f, size.width, size.height)
                        screenshot?.let {
                            canvas.drawBitmap(it, null, android.graphics.RectF(0f, 0f, size.width, size.height),
                                android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG))
                        }
                        if (mode == SnapshotPickMode.ELEMENT) {
                            val visible = layer.tree.nodes.filter {
                                ElementSelectorBuilder.attr(it, "editable") != "true" &&
                                    ElementSelectorBuilder.attr(it, "visibleToUser") != "false" &&
                                    ElementSelectorBuilder.intAttr(it, "right") > ElementSelectorBuilder.intAttr(it, "left") &&
                                    ElementSelectorBuilder.intAttr(it, "bottom") > ElementSelectorBuilder.intAttr(it, "top")
                            }.sortedBy { it.attr["depth"]?.toString()?.toIntOrNull() ?: 0 }
                            for (node in visible) {
                                val l = ElementSelectorBuilder.intAttr(node, "left") * sx
                                val t = ElementSelectorBuilder.intAttr(node, "top") * sy
                                val r = ElementSelectorBuilder.intAttr(node, "right") * sx
                                val b = ElementSelectorBuilder.intAttr(node, "bottom") * sy
                                val chosen = node.id == selectedId
                                paint.style = android.graphics.Paint.Style.STROKE
                                paint.color = c.accentText.copy(alpha = if (chosen) 1f else 0.42f).toArgb()
                                paint.strokeWidth = if (chosen) 2.5.dp.toPx() else 0.7.dp.toPx()
                                canvas.drawRect(l, t, r, b, paint)
                            }
                            selectedNode?.let { node ->
                                val l = ElementSelectorBuilder.intAttr(node, "left") * sx
                                val t = ElementSelectorBuilder.intAttr(node, "top") * sy
                                val r = ElementSelectorBuilder.intAttr(node, "right") * sx
                                val b = ElementSelectorBuilder.intAttr(node, "bottom") * sy
                                paint.style = android.graphics.Paint.Style.FILL
                                paint.color = c.accentText.copy(alpha = 0.16f).toArgb()
                                canvas.drawRect(l, t, r, b, paint)
                                val label = nodeSummary(node)
                                paint.textSize = 12.sp.toPx()
                                paint.color = c.textHeading.toArgb()
                                val maxW = (size.width - 8.dp.toPx()).coerceAtLeast(40f)
                                val text = paint.breakText(label, true, maxW, null).let { n -> label.take(n) }
                                canvas.drawText(text, 4.dp.toPx(), (t - 4.dp.toPx()).coerceAtLeast(14.dp.toPx()), paint)
                            }
                        } else if (mode == SnapshotPickMode.RANGE) {
                            val s = dragStart; val e = dragEnd
                            val rect = if (s != null && e != null) {
                                listOf(minOf(s.first, e.first), minOf(s.second, e.second),
                                    maxOf(s.first, e.first), maxOf(s.second, e.second))
                            } else region?.let { listOf(it.x1, it.y1, it.x2, it.y2) }
                            rect?.let { r4 ->
                                val l = r4[0] * sx; val t = r4[1] * sy; val r = r4[2] * sx; val b = r4[3] * sy
                                paint.style = android.graphics.Paint.Style.FILL
                                paint.color = c.accentText.copy(alpha = 0.16f).toArgb()
                                canvas.drawRect(l, t, r, b, paint)
                                paint.style = android.graphics.Paint.Style.STROKE
                                paint.color = c.accentText.toArgb()
                                paint.strokeWidth = 2.dp.toPx()
                                canvas.drawRect(l, t, r, b, paint)
                                paint.style = android.graphics.Paint.Style.FILL
                                paint.textSize = 12.sp.toPx()
                                val label = "${r4[0]},${r4[1]},${r4[2]},${r4[3]}"
                                val w = paint.measureText(label)
                                paint.color = c.card.toArgb()
                                canvas.drawRect(l, t, (l + w + 8.dp.toPx()).coerceAtMost(size.width), t + 18.dp.toPx(), paint)
                                paint.color = c.textHeading.toArgb()
                                canvas.drawText(label, l + 4.dp.toPx(), t + 13.dp.toPx(), paint)
                            }
                        } else if (mode == SnapshotPickMode.SWIPE) {
                            val liveS = dragStart
                            val liveE = dragEnd
                            val startN = if (liveS != null && liveE != null) NormPoint(
                                (liveS.first.toFloat() / snapW).coerceIn(0f, 1f),
                                (liveS.second.toFloat() / snapH).coerceIn(0f, 1f),
                            ) else swipeStart
                            val endN = if (liveS != null && liveE != null) NormPoint(
                                (liveE.first.toFloat() / snapW).coerceIn(0f, 1f),
                                (liveE.second.toFloat() / snapH).coerceIn(0f, 1f),
                            ) else swipeEnd
                            if (startN != null && endN != null) {
                                val sxp = startN.fx * snapW * sx
                                val syp = startN.fy * snapH * sy
                                val exp = endN.fx * snapW * sx
                                val eyp = endN.fy * snapH * sy
                                paint.style = android.graphics.Paint.Style.STROKE
                                paint.color = c.accentText.toArgb()
                                paint.strokeWidth = 2.5.dp.toPx()
                                canvas.drawLine(sxp, syp, exp, eyp, paint)
                                paint.style = android.graphics.Paint.Style.FILL
                                canvas.drawCircle(sxp, syp, 6.dp.toPx(), paint)
                                canvas.drawCircle(exp, eyp, 6.dp.toPx(), paint)
                                paint.textSize = 12.sp.toPx()
                                paint.color = c.textHeading.toArgb()
                                val dir = CustomRuleSpecs.swipeDirectionLabel(CustomRuleSpecs.swipeDirectionOf(startN, endN))
                                canvas.drawText("起点", (sxp + 8.dp.toPx()).coerceAtMost(size.width - 30.dp.toPx()),
                                    (syp - 8.dp.toPx()).coerceAtLeast(14.dp.toPx()), paint)
                                canvas.drawText("终点·$dir", (exp + 8.dp.toPx()).coerceAtMost(size.width - 56.dp.toPx()),
                                    (eyp - 8.dp.toPx()).coerceAtLeast(14.dp.toPx()), paint)
                            }
                        } else if (mode == SnapshotPickMode.POINT) {
                            point?.let { p ->
                                val px = p.fx * snapW * sx
                                val py = p.fy * snapH * sy
                                paint.style = android.graphics.Paint.Style.STROKE
                                paint.color = c.accentText.toArgb()
                                paint.strokeWidth = 2.dp.toPx()
                                val arm = 14.dp.toPx()
                                canvas.drawLine(px - arm, py, px + arm, py, paint)
                                canvas.drawLine(px, py - arm, px, py + arm, paint)
                                canvas.drawCircle(px, py, 9.dp.toPx(), paint)
                                paint.style = android.graphics.Paint.Style.FILL
                                canvas.drawCircle(px, py, 2.5.dp.toPx(), paint)
                            }
                        }
                        canvas.restore()
                    }
                }
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = LsSpace.page, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                when (mode) {
                    SnapshotPickMode.ELEMENT -> {
                        val node = selectedNode
                        val identity = remember(node, layer) {
                            node?.let {
                                ElementSelectorBuilder.identityOf(it, layer.tree.appId, snapshot.savedAt,
                                    snapshot.selectedWindow, layer.tree.nodes)
                            }
                        }
                        Text(
                            if (node == null) "点击画面中的元素进行选择"
                            else "元素：${nodeSummary(node)}",
                            color = c.textPrimary, fontSize = 13.sp, maxLines = 2,
                        )
                        if (node != null) {
                            val b = ElementSelectorBuilder.bounds(node)
                            Text(
                                "层级 ${level + 1}/${candidates.size} · 边界 ${b.joinToString(",")}" +
                                    if (identity == null) " · 该节点缺少可用定位属性，请换一层" else "",
                                color = c.textSecondary, fontSize = 12.sp,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BuilderPillButton("上一层", { if (level < candidates.size - 1) level++ },
                                Modifier.weight(1f), enabled = level < candidates.size - 1)
                            BuilderPillButton("下一层", { if (level > 0) level-- },
                                Modifier.weight(1f), enabled = level > 0)
                        }
                        BuilderPillButton(
                            "确定",
                            {
                                val id = identity ?: return@BuilderPillButton
                                onConfirm(SnapshotPickResult.Element(id))
                            },
                            Modifier.fillMaxWidth(), enabled = identity != null, primary = true,
                        )
                    }
                    SnapshotPickMode.RANGE -> {
                        Text(
                            "在画面上拖动框选范围" + (region?.let { " · 当前 ${it.text()}" } ?: ""),
                            color = c.textPrimary, fontSize = 13.sp,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BuilderPillButton("重新选择", {
                                region = null; dragStart = null; dragEnd = null
                            }, Modifier.weight(1f))
                            BuilderPillButton("确定", {
                                region?.let { onConfirm(SnapshotPickResult.Region(it)) }
                            }, Modifier.weight(1f), enabled = region != null, primary = true)
                        }
                    }
                    SnapshotPickMode.POINT -> {
                        val p = point
                        val summary = p?.let {
                            val x = (it.fx * snapW).roundToInt()
                            val y = (it.fy * snapH).roundToInt()
                            "坐标 ($x, $y) · ${(it.fx * 100).roundToInt()}%, ${(it.fy * 100).roundToInt()}%"
                        } ?: "点击画面任意位置设置坐标（不渲染元素边框）"
                        Text(summary, color = c.textPrimary, fontSize = 13.sp)
                        BuilderPillButton("确定", {
                            p?.let { onConfirm(SnapshotPickResult.Point(it)) }
                        }, Modifier.fillMaxWidth(), enabled = p != null, primary = true)
                    }
                    SnapshotPickMode.SWIPE -> {
                        val s = swipeStart
                        val e = swipeEnd
                        val summary = if (s != null && e != null) {
                            val dir = CustomRuleSpecs.swipeDirectionLabel(CustomRuleSpecs.swipeDirectionOf(s, e))
                            "方向：$dir · 起点(${(s.fx * 100).roundToInt()}%, ${(s.fy * 100).roundToInt()}%) → " +
                                "终点(${(e.fx * 100).roundToInt()}%, ${(e.fy * 100).roundToInt()}%)"
                        } else "在画面上从起点拖动到终点，画出滑动线"
                        Text(summary, color = c.textPrimary, fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            BuilderPillButton("重新选择", {
                                swipeStart = null; swipeEnd = null; dragStart = null; dragEnd = null
                            }, Modifier.weight(1f))
                            BuilderPillButton("确定", {
                                if (s != null && e != null && s != e) {
                                    onConfirm(SnapshotPickResult.Swipe(s, e, CustomRuleSpecs.swipeDirectionOf(s, e)))
                                }
                            }, Modifier.weight(1f), enabled = s != null && e != null && s != e, primary = true)
                        }
                    }
                }
            }
        }
    }
}

private fun nodeSummary(node: AiSnapshotNode): String {
    val text = ElementSelectorBuilder.attr(node, "text")
    val desc = ElementSelectorBuilder.attr(node, "desc")
    val id = ElementSelectorBuilder.attr(node, "id")
    val cls = ElementSelectorBuilder.attr(node, "name")
    val shortClass = cls?.substringAfterLast('.')?.takeIf { it.isNotBlank() } ?: "节点"
    val extra = text?.let { "「$it」" } ?: desc?.let { "描述「$it」" } ?: id?.let { " $it" } ?: ""
    return shortClass + extra
}
