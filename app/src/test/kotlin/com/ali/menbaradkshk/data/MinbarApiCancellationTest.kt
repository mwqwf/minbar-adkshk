package com.ali.menbaradkshk.data

import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test

class MinbarApiCancellationTest {

    @Test(timeout = 10_000) fun cancellingAStalledRequestReturnsWithoutWaitingForReadTimeout() = runBlocking {
        val server = ServerSocket().apply {
            reuseAddress = true
            bind(InetSocketAddress("127.0.0.1", 0))
        }
        val accepted = CountDownLatch(1)
        val release = CountDownLatch(1)
        val serverError = AtomicReference<Throwable?>()
        val held = AtomicReference<Socket?>()
        val acceptor = thread(name = "stalled-http") {
            try {
                val socket = server.accept()
                held.set(socket)
                accepted.countDown()
                // نبقي الاتصال مفتوحاً بلا رد حتى يُلغى الطلب فيقطع العميل.
                release.await(15, TimeUnit.SECONDS)
            } catch (e: Exception) {
                serverError.set(e)
                accepted.countDown()
            } finally {
                runCatching { held.get()?.close() }
            }
        }
        try {
            val port = server.localPort
            val job = async(Dispatchers.IO) {
                MinbarApi.cancellable {
                    MinbarApi.requestAtForTest("http://127.0.0.1:$port", "/v1/probe")
                }
            }
            val connected = accepted.await(3, TimeUnit.SECONDS)
            if (!connected) {
                throw AssertionError(
                    "الخادم لم يقبل اتصال الواجهة. خطأ الخادم=${serverError.get()} مكتمل=${job.isCompleted}",
                )
            }
            delay(200)
            val started = System.currentTimeMillis()
            job.cancelAndJoin()
            val elapsed = System.currentTimeMillis() - started
            assertTrue("الإلغاء استغرق ${elapsed}ms، أي أن المهلة لم تُقطع", elapsed < 2_000L)
            val outcome = runCatching { job.await() }
            assertTrue(
                "المتوقع إلغاء أو انقطاع، لا نجاح: $outcome",
                outcome.isFailure &&
                    (outcome.exceptionOrNull() is CancellationException ||
                        outcome.exceptionOrNull() is java.io.IOException),
            )
        } finally {
            release.countDown()
            runCatching { server.close() }
            acceptor.join(2_000)
        }
    }
}
