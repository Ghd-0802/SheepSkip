package com.sheepskip.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeoutException

/** 规则订阅：单个来源 5 秒硬截止 + 多源并发获取下载。 */
class SubscriptionConcurrentRefreshTest {
    @Test fun concurrentlyFastResultWinsWhileHangingSourceIsSkippedAtDeadline() {
        val start = System.nanoTime()
        val results = UpdateNetwork.concurrently(listOf("slow", "fast", "bad"), timeoutMs = 300L) { key ->
            when (key) {
                "slow" -> { Thread.sleep(5_000); "slow-result" }
                "fast" -> "fast-result"
                else -> throw java.io.IOException("boom")
            }
        }
        val elapsedMs = (System.nanoTime() - start) / 1_000_000
        assertTrue("elapsed=$elapsedMs", elapsedMs < 2_000)
        assertEquals("fast-result", results[1].getOrNull())
        assertTrue(results[0].exceptionOrNull() is TimeoutException)
        assertTrue(results[2].exceptionOrNull() is java.io.IOException)
    }

    @Test fun concurrentAuxDownloadSkipsHangingPrimaryAndUsesMirrorWithinTenSeconds() {
        val dir = java.nio.file.Files.createTempDirectory("aux-concurrent").toFile()
        try {
            val valid = """{id:900,name:'a',version:2,apps:[{id:'a.b',groups:[{key:1,name:'a',rules:'[text="a"]'}]}]}"""
            val config = AuxSourceConfig(
                key = "custom-concurrent", name = "c",
                primaryUrl = "https://slow.example/rules.json5",
                mirrorUrls = listOf("https://fast.example/rules.json5"),
                expectedId = 900L, expectedVersion = 0, cacheFile = "aux.json5",
                license = "", attribution = "", builtin = false, enabled = true,
                addressChanged = true,
            )
            val start = System.nanoTime()
            val result = SubscriptionClient.refreshAux(
                config, dir.resolve("aux.json5"), { error(it) }, { _, _ -> error("no probe") },
                { url ->
                    if (url.contains("slow.example")) {
                        Thread.sleep(30_000)
                        error("unreachable")
                    } else valid
                },
                concurrent = true,
            )
            val elapsedMs = (System.nanoTime() - start) / 1_000_000
            assertTrue(result.message, result.ok && result.updated && result.usedMirror && result.status == "mirrored")
            assertEquals("https://fast.example/rules.json5", result.usedUrl)
            assertTrue("elapsed=$elapsedMs", elapsedMs < 12_000)
        } finally {
            dir.deleteRecursively()
        }
    }
}
