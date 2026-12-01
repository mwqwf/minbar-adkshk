package com.ali.menbaradkshk.media

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.SimpleCache

/**
 * مصادر شبكة المشغّل: مهلات أوسع للشبكة البطيئة، وكاش يُربَط لاحقاً دون
 * حجب الخيط الرئيسي أثناء [androidx.media3.session.MediaSessionService.onCreate].
 *
 * إنشاء [SimpleCache] يقرأ فهرسه من القرص وقد يستغرق ثوانٍ بعد موت العملية،
 * وكان انتظارُه في `onCreate` يمنع `startForeground` فيبلغ مهلة النظام
 * (`ForegroundServiceDidNotStartInTime`) من زرّ السمّاعة أو الودجت.
 */
@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class PlaybackNetworkSources(
    userAgent: String,
    initialCache: SimpleCache?,
) : DataSource.Factory {

    private val http: DefaultHttpDataSource.Factory = DefaultHttpDataSource.Factory()
        .setUserAgent(userAgent)
        .setAllowCrossProtocolRedirects(true)
        .setConnectTimeoutMs(CONNECT_TIMEOUT_MS)
        .setReadTimeoutMs(READ_TIMEOUT_MS)

    private val lock = Any()
    @Volatile private var cache: SimpleCache? = initialCache

    fun attachCache(ready: SimpleCache) {
        synchronized(lock) { cache = ready }
    }

    fun httpFactory(): DefaultHttpDataSource.Factory = http

    override fun createDataSource(): DataSource {
        val ready = cache
        return if (ready == null) {
            http.createDataSource()
        } else {
            CacheDataSource.Factory()
                .setCache(ready)
                .setUpstreamDataSourceFactory(http)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                .createDataSource()
        }
    }

    companion object {
        /// اتصال أطول من افتراضي Media3 (8 ث) — شبكات جمهورنا أبطأ غالباً.
        const val CONNECT_TIMEOUT_MS = 20_000
        /// قراءة أطول لبثّ الصوت: انقطاع قصير لا يُسقط الدرس فوراً.
        const val READ_TIMEOUT_MS = 60_000

        fun userAgent(): String =
            "MinbarAdkassahk/${com.ali.menbaradkshk.BuildConfig.VERSION_NAME}"
    }
}
