package com.sheepskip.app.ui.pages

import com.sheepskip.app.ai.AiSnapshot
import com.sheepskip.app.ai.AiSnapshotNode
import com.sheepskip.app.engine.LearningSnapshot
import com.sheepskip.app.engine.LearningSnapshotStore
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/** 快照瀑布流分页：首屏 6 张，滑到底部再按页解析追加。 */
class SnapshotPagerTest {
    private fun snapshot(savedAt: Long, appId: String): LearningSnapshot {
        val root = AiSnapshotNode(0, -1, buildJsonObject {
            put("childCount", 0); put("index", 0); put("depth", 0)
            put("left", 0); put("top", 0); put("right", 1080); put("bottom", 2400)
            put("width", 1080); put("height", 2400); put("name", "android.widget.FrameLayout")
        })
        return LearningSnapshot(AiSnapshot(appId, "$appId.MainActivity", listOf(root)), 1080, 2400, savedAt)
    }

    @Test fun pagesSixAtATimeAndFiltersByPackage() = runBlocking {
        val dir = Files.createTempDirectory("snapshot-pager").toFile()
        try {
            val archive = LearningSnapshotStore(dir)
            for (i in 1..9) archive.save(snapshot(1000L + i, "com.demo.app"))
            for (i in 1..3) archive.save(snapshot(2000L + i, "com.other.app"))
            val pager = SnapshotPager(archive, "com.demo.app")
            val first = pager.firstPage()
            assertEquals(6, first.size)
            assertTrue(pager.hasMore)
            assertTrue(first.all { it.tree.appId == "com.demo.app" })
            assertTrue(first.zipWithNext().all { (a, b) -> a.savedAt > b.savedAt })
            val second = pager.nextPage()
            assertEquals(3, second.size)
            assertFalse(pager.hasMore)
            assertTrue(pager.nextPage().isEmpty())
            // 轻量清单只按文件名解析时间戳，返回全部快照时间（降序）
            assertEquals(12, archive.savedTimes().size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
