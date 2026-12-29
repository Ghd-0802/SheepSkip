package com.sheepskip.app.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as lazyListItems
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items as staggeredItems
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.sheepskip.app.customrule.MatchMode
import com.sheepskip.app.customrule.SnapshotTestResult
import com.sheepskip.app.engine.LearningSnapshot
import com.sheepskip.app.engine.LearningSnapshotStore
import com.sheepskip.app.ui.theme.ls
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 规则快捷测试：瀑布流多选快照（只选择，不执行任何动作）。 */
@Composable
internal fun SnapshotMultiPickerDialog(
    pkg: String?,
    appName: String,
    onDismiss: () -> Unit,
    onConfirm: (List<LearningSnapshot>) -> Unit,
) {
    val c = ls
    val context = LocalContext.current
    val archive = remember(context) { LearningSnapshotStore(context.noBackupFilesDir) }
    val pager = remember(pkg) { SnapshotPager(archive, pkg) }
    var snapshots by remember(pkg) { mutableStateOf<List<LearningSnapshot>?>(null) }
    var error by remember(pkg) { mutableStateOf<String?>(null) }
    var selected by remember(pkg) { mutableStateOf<Set<Long>>(emptySet()) }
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
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            color = c.card,
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("规则快捷测试 · 选择快照", color = c.textHeading, fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "关闭", tint = c.textSecondary) }
                }
                Text(
                    (if (pkg == null) "显示全部应用快照" else "只显示${appName.ifBlank { "该应用" }}的快照") +
                        " · 勾选多个快照，本地只校验元素识别，不执行最终操作",
                    color = c.textSecondary, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp),
                )
                val list = snapshots
                when {
                    list == null -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator(color = c.accentText)
                            Spacer(Modifier.height(10.dp))
                            Text("正在读取本机快照…", color = c.textSecondary, fontSize = 13.sp)
                        }
                    }
                    list.isEmpty() -> Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text(error ?: "暂无可用的快照。请先在目标应用开启快照学习并保存快照。",
                            color = c.textSecondary, fontSize = 13.sp)
                    }
                    else -> {
                        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("已选 ${selected.size} 张", color = c.accentText, fontSize = 12.sp, modifier = Modifier.weight(1f))
                            if (selected.isNotEmpty()) {
                                Text("清空", color = c.textSecondary, fontSize = 12.sp,
                                    modifier = Modifier.clickable { selected = emptySet() }.padding(4.dp))
                            }
                        }
                        LazyVerticalStaggeredGrid(
                            columns = StaggeredGridCells.Fixed(2),
                            state = gridState,
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalItemSpacing = 10.dp,
                        ) {
                            items(list.size, key = { list[it].savedAt }) { index ->
                                val snapshot = list[index]
                                val isSelected = snapshot.savedAt in selected
                                SnapshotThumbCard(snapshot, showApp = pkg == null, selected = isSelected) {
                                    selected = if (isSelected) selected - snapshot.savedAt
                                    else selected + snapshot.savedAt
                                }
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
                Row(
                    Modifier.fillMaxWidth().padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BuilderPillButton("取消", onDismiss, Modifier.weight(1f))
                    BuilderPillButton(
                        "开始测试（${selected.size}）",
                        {
                            val chosen = snapshots.orEmpty().filter { it.savedAt in selected }
                            if (chosen.isNotEmpty()) onConfirm(chosen)
                        },
                        Modifier.weight(1f),
                        enabled = snapshots != null && selected.isNotEmpty(),
                        primary = true,
                    )
                }
            }
        }
    }
}

/** 规则快捷测试结果：按快照列出每个元素条件的匹配结果，全程不执行最终操作。 */
@Composable
internal fun RuleTestResultDialog(
    ruleName: String,
    results: List<SnapshotTestResult>,
    onDismiss: () -> Unit,
) {
    val c = ls
    val fullyMatched = results.count { it.allMatched }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.95f).fillMaxHeight(0.88f),
            shape = RoundedCornerShape(24.dp),
            color = c.card,
        ) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("规则快捷测试结果", color = c.textHeading, fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Filled.Close, "关闭", tint = c.textSecondary) }
                }
                Text("规则：${ruleName.ifBlank { "自定义规则" }}", color = c.textPrimary, fontSize = 13.sp)
                Text("仅使用当前规则的元素条件匹配快照节点，不执行最终操作。",
                    color = c.textSecondary, fontSize = 12.sp)
                Text("共 ${results.size} 张快照 · 全部满足 $fullyMatched 张 · 未全部满足 ${results.size - fullyMatched} 张",
                    color = c.accentText, fontSize = 12.sp, modifier = Modifier.padding(vertical = 6.dp))
                LazyColumn(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    lazyListItems(results, key = { it.savedAt }) { result ->
                        Column(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp))
                                .background(c.choicePillBg.copy(alpha = 0.55f)).padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(formatSnapshotTime(result.savedAt), color = c.textPrimary,
                                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        result.pkg + (result.activityId?.takeIf { it.isNotBlank() }?.let { " · ${it.substringAfterLast('.')}" } ?: ""),
                                        color = c.textSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Text(
                                    if (result.allMatched) "全部满足" else "未全部满足",
                                    color = if (result.allMatched) c.accentText else MaterialTheme.colorScheme.error,
                                    fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (result.incomplete) {
                                Text("快照节点不完整，「不存在」类判断仅供参考", color = c.textSecondary, fontSize = 11.sp)
                            }
                            result.elements.forEach { element ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(if (element.matched) "✓" else "✗",
                                        color = if (element.matched) c.accentText else MaterialTheme.colorScheme.error,
                                        fontSize = 13.sp)
                                    Spacer(Modifier.width(6.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text("${element.name} · ${element.mode.label}", color = c.textPrimary, fontSize = 12.sp)
                                        Text(
                                            if (element.error != null) element.error
                                            else when {
                                                element.mode == MatchMode.NOT_EXISTS ->
                                                    if (element.matched) "未出现该元素（满足不存在）" else "该元素存在（不满足不存在）"
                                                element.matched -> "命中 ${element.matchedCount} 个节点"
                                                else -> "未命中该元素"
                                            },
                                            color = c.textSecondary, fontSize = 11.sp,
                                        )
                                    }
                                }
                            }
                            if (result.elements.isEmpty()) {
                                Text("当前规则没有元素条件", color = c.textSecondary, fontSize = 12.sp)
                            }
                        }
                    }
                }
                BuilderPillButton("关闭", onDismiss, Modifier.fillMaxWidth().padding(top = 8.dp), primary = true)
            }
        }
    }
}
