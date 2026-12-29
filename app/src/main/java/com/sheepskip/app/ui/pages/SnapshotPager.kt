package com.sheepskip.app.ui.pages

import com.sheepskip.app.engine.LearningSnapshot
import com.sheepskip.app.engine.LearningSnapshotStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 快照瀑布流每页数量：首屏只解析 6 张，滑到底部再追加下一页。 */
internal const val SNAPSHOT_PAGE_SIZE = 6

/**
 * 快照分页器：先用 [LearningSnapshotStore.savedTimes] 拿时间戳清单（不解析节点树），
 * 再按游标逐页调用 [LearningSnapshotStore.load]；其他应用、录制或损坏的快照自动跳过。
 */
internal class SnapshotPager(
    private val archive: LearningSnapshotStore,
    private val pkg: String?,
) {
    private var times: List<Long>? = null
    private var cursor = 0
    private var loading = false
    var hasMore: Boolean = false
        private set

    suspend fun firstPage(size: Int = SNAPSHOT_PAGE_SIZE): List<LearningSnapshot> {
        times = withContext(Dispatchers.IO) { archive.savedTimes() }
        cursor = 0
        hasMore = true
        return nextPage(size)
    }

    suspend fun nextPage(size: Int = SNAPSHOT_PAGE_SIZE): List<LearningSnapshot> {
        if (loading) return emptyList()
        loading = true
        try {
            val all = times ?: withContext(Dispatchers.IO) { archive.savedTimes() }.also { times = it }
            val out = ArrayList<LearningSnapshot>(size)
            withContext(Dispatchers.IO) {
                while (cursor < all.size && out.size < size) {
                    val savedAt = all[cursor++]
                    val snapshot = runCatching { archive.load(savedAt) }.getOrNull() ?: continue
                    if (pkg != null && snapshot.tree.appId != pkg) continue
                    out.add(snapshot)
                }
            }
            hasMore = cursor < all.size
            return out
        } finally {
            loading = false
        }
    }
}
