package com.sheepskip.app.engine

import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

/** No probes or background timer. Only user/foreground update requests use these clients. */
internal object UpdateNetwork {
    const val TIMEOUT_MS = 10_000L
    /** 规则订阅：单个来源（URL）从 DNS/连接/读取到完整响应体的硬性总时限。 */
    const val RULE_TIMEOUT_MS = 10_000L
    private val client by lazy { OkHttpClient.Builder()
        .connectTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false).followSslRedirects(false).build() }
    private val metadataClient by lazy { client.newBuilder().callTimeout(TIMEOUT_MS, TimeUnit.MILLISECONDS).build() }
    /** 规则订阅专用：10 秒硬截止（含完整 body），跟随 https/http 重定向。 */
    private val ruleClient by lazy { OkHttpClient.Builder()
        .connectTimeout(RULE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .readTimeout(RULE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .writeTimeout(RULE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .callTimeout(RULE_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false).followRedirects(true).followSslRedirects(true).build() }
    /** 订阅多源并发下载共用线程池（守护线程，超时后被放弃的阻塞请求不会拖住进程）。 */
    val rulePool: java.util.concurrent.ExecutorService by lazy {
        java.util.concurrent.Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "sheepskip-rules-io").apply { isDaemon = true }
        }
    }

    fun ruleCall(url: String): Call = ruleClient.newCall(Request.Builder().url(url)
        .header("User-Agent", "SheepSkip/2.0 (Android)")
        .header("Accept", "application/json, text/plain, */*")
        .header("Cache-Control", "no-cache").build())

    /** 并发执行多个来源；每个来源共享同一个 timeoutMs 硬截止（自任务提交起算），超时的来源直接跳过。 */
    internal fun <T> concurrently(urls: List<String>, timeoutMs: Long = RULE_TIMEOUT_MS,
        task: (String) -> T): List<Result<T>> {
        if (urls.isEmpty()) return emptyList()
        val futures = urls.map { url ->
            rulePool.submit(java.util.concurrent.Callable { runCatching { task(url) } })
        }
        val deadline = System.nanoTime() + timeoutMs * 1_000_000L
        return futures.map { future ->
            val remaining = deadline - System.nanoTime()
            try {
                // 截止时间已到时，先看该 Future 是否其实已经完成（并发任务早已返回结果），完成就直接取。
                if (future.isDone) future.get()
                else if (remaining <= 0L) {
                    future.cancel(true)
                    Result.failure<T>(TimeoutException("${timeoutMs / 1000}秒无响应，已跳过"))
                } else future.get(remaining, TimeUnit.NANOSECONDS)
            } catch (e: TimeoutException) {
                future.cancel(true)
                Result.failure<T>(e)
            } catch (e: ExecutionException) {
                Result.failure<T>(e.cause ?: e)
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                future.cancel(true)
                Result.failure<T>(e)
            }
        }
    }

    // Waiting for headers has a wall-clock budget including DNS, TLS and redirects.
    // Cancel and close late responses rather than leaving a timed-out source running.
    fun open(url: String, metadata: Boolean = false, timeoutMs: Long = TIMEOUT_MS): Response {
        val call = (if (metadata) metadataClient else client).newCall(Request.Builder().url(url)
            .header("User-Agent", "SheepSkip/2.0 (Android)")
            .header("Cache-Control", "no-cache").header("Accept-Encoding", "identity").build())
        val pending = CompletableFuture<Response>()
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { pending.completeExceptionally(e) }
            override fun onResponse(call: Call, response: Response) {
                if (!pending.complete(response)) response.close()
            }
        })
        try { return pending.get(timeoutMs, TimeUnit.MILLISECONDS) }
        catch (e: Exception) {
            // Resolve a completion-vs-timeout race without leaking its body.
            if (!pending.completeExceptionally(e)) runCatching { pending.getNow(null)?.close() }
            call.cancel()
            when (e) {
                is InterruptedException -> { Thread.currentThread().interrupt(); throw e }
                is TimeoutException -> throw java.net.SocketTimeoutException("更新线路连接超过10秒")
                is ExecutionException -> throw (e.cause ?: e)
                else -> throw e
            }
        }
    }

    fun manifest(url: String): String = open(url, metadata = true).use { response ->
        if (response.code != 200) throw IOException("HTTP ${response.code}")
        val body = response.body ?: throw IOException("更新源返回为空")
        require(body.contentLength() <= 256 * 1024) { "更新信息过大" }
        body.byteStream().use { input ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(8192)
            while (true) {
                val n = input.read(buffer)
                if (n < 0) break
                require(out.size() + n <= 256 * 1024) { "更新信息过大" }
                out.write(buffer, 0, n)
            }
            out.toString("UTF-8")
        }
    }
}

/** A short-lived success hint for this actual Android network, never a carrier guess. */
internal class UpdateRouteMemory {
    private data class Success(val network: String, val origin: String, val at: Long)
    private val successes = mutableMapOf<String, Success>()
    private fun origin(url: String): String? = runCatching {
        java.net.URI(url).takeIf { it.host != null && it.scheme in setOf("http", "https") }
            ?.let { "${it.scheme}://${it.rawAuthority}" }
    }.getOrNull()
    @Synchronized fun ordered(kind: String, network: String?, sources: List<UpdateChecker.DownloadSource>,
        now: Long = System.currentTimeMillis()): List<UpdateChecker.DownloadSource> {
        val success = successes[kind]?.takeIf { network != null && it.network == network &&
            now >= it.at && now - it.at < 10 * 60_000 } ?: return sources
        return sources.sortedBy { if (origin(it.url) == success.origin) 0 else 1 }
    }
    @Synchronized fun succeeded(kind: String, network: String?, url: String, now: Long = System.currentTimeMillis()) {
        val origin = origin(url) ?: return
        if (network != null) successes[kind] = Success(network, origin, now)
    }
    @Synchronized fun failed(kind: String, network: String?, url: String) {
        successes[kind]?.takeIf { it.network == network && it.origin == origin(url) }?.let { successes.remove(kind) }
    }
}
