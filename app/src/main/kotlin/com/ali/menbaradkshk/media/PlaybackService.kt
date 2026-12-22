package com.ali.menbaradkshk.media

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.ali.menbaradkshk.MainActivity
import com.ali.menbaradkshk.MinbarApplication
import com.ali.menbaradkshk.data.ContentRepository
import com.ali.menbaradkshk.data.LocalStore
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class PlaybackService : MediaSessionService() {
    private lateinit var loudness: LessonLoudnessApplier
    private val pauseForPrivateReview: () -> Unit = { if (::player.isInitialized) player.pause() }
    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaSession
    /// يُحمَّل على خيط المخزن بعد بناء الجلسة، حتى لا يُحجب `onCreate`.
    @Volatile private var store: LocalStore? = null
    private lateinit var networkSources: PlaybackNetworkSources
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /**
     * ⚠️ خيط واحد للكتابة في المخزن — لا الخيط الرئيسي.
     *
     * كل كتابة في [LocalStore] تفكّ JSON كاملاً وتُعيد تسلسله (خرائط المواضع
     * والثواني اليوميّة تبلغ مئات المداخل)، وحلقة النبض تفعل ذلك **كل خمس
     * ثوانٍ طوال التشغيل** على `Dispatchers.Main.immediate` — أي على مُرسِل
     * الواجهة نفسه، فتتقطّع الحركة ويهتزّ التمرير بلا سبب ظاهر.
     *
     * والخيط **واحد** لا مجمّع `Dispatchers.IO`: الكتابات متتابعة بطبيعتها
     * (موضع ثم موضع)، ولو تسابقت على مجمّع لكتب نبضٌ متأخّر موضعاً أقدم فوق
     * أحدث منه — أي لعاد الدرس إلى الوراء. التسليم على خيط واحد يحفظ الترتيب
     * كما كان على الخيط الرئيسي تماماً.
     */
    private val storeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val storeScope = CoroutineScope(
        SupervisorJob() + storeExecutor.asCoroutineDispatcher(),
    )
    private var trackingJob: Job? = null
    private var sleepJob: Job? = null
    /// مؤقّت الخمس ثوانٍ المعلَن بين درسٍ والذي يليه — انظر [beginAutoplayCountdown].
    private var autoplayJob: Job? = null
    private var trackedLessonId = ""
    private var lastTrackedPositionMs = 0L
    /// استماع فعليّ متراكم للدرس الحالي — أساس احتساب «استُمع إليه».
    private var listenedMs = 0L
    private var playCounted = false
    /// مرجع ثابت لا لامدا جديدة عند كلّ تسجيل: به يتحقّق `onDestroy` أن التسجيل
    /// القائم تسجيلُه هو، فلا تمحو خدمةٌ محتضِرة تسجيلَ خدمةٍ جديدة حلّت محلّها.
    private val skipSilenceApplier: () -> Unit = { applySkipSilence() }

    override fun onCreate() {
        super.onCreate()
        SkipSilenceState.load(this)
        // الملفات المحلّية (`file://`) تُقرأ مباشرةً بـ`FileDataSource` عبر
        // `DefaultDataSource`، فلا تدخل الكاش أبداً: «تنزيلاتي» فهرس منفصل.
        // الكاش الثقيل يُربَط لاحقاً إن لم يكن جاهزاً: انتظار إنشائه هنا
        // كان يمنع startForeground بعد زرّ السمّاعة (Vitals vc28–40).
        networkSources = PlaybackNetworkSources(
            PlaybackNetworkSources.userAgent(),
            MinbarApplication.mediaCacheIfReady(),
        )
        player = ExoPlayer.Builder(this)
            // ⚠️ إلزاميّ: بلا سمات صوت صريحة وطلب البؤرة الصوتيّة يستمرّ الدرس
            // فوق مكالمة أو تطبيق آخر، وتخفض بعض واجهات المصنّعين صوت التطبيق.
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            // إيقاف تلقائي عند نزع السمّاعة بدل بثّ الدرس على مكبّر الجهاز.
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    PlayPackAudioSource.factory(
                        DefaultDataSource.Factory(this, networkSources),
                        { id -> store?.playableAudio(id) },
                    ),
                ),
            )
            .build()
        loudness = LessonLoudnessApplier(player)
        OrdinaryAudioPause.register(pauseForPrivateReview)
        loudness.onAudioSession(player.audioSessionId)
        player.apply {
            store?.playbackSpeed()?.toFloat()?.let(::setPlaybackSpeed)
            addListener(
                object : Player.Listener {
                    override fun onAudioSessionIdChanged(audioSessionId: Int) {
                        loudness.onAudioSession(audioSessionId)
                    }

                    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                        // علوّ الدرس يُضبط لكلّ عنصر (ويُصفَّر لما لا علوّ له) قبل أيّ خروج مبكّر.
                        loudness.applyFor(mediaItem)
                        val newId = mediaItem?.mediaId.orEmpty()
                        // ⚠️ استبدال الرابط بالمرآة (`tryMirrorFallback`) يُطلق هذا
                        // الحدث بسبب `PLAYLIST_CHANGED` للدرس **نفسه**: تصفيرُ
                        // العدّاد هنا كان يحتسب الدرس مرّتين في «الأكثر استماعاً»
                        // و«حصادك» لكلّ من يصيبه الحجب. العنصر نفسه ⇒ لا شيء يتغيّر.
                        if (newId == trackedLessonId && newId.isNotBlank() &&
                            reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
                        ) {
                            return
                        }
                        com.ali.menbaradkshk.widget.NowPlayingWidget.setActiveMedia(this@PlaybackService, newId)
                        trackedLessonId = newId
                        lastTrackedPositionMs = currentPosition.coerceAtLeast(0L)
                        // درس جديد ⇒ عدّاد الاستماع يبدأ من الصفر، والاحتساب
                        // يُلغى إن غادر المستخدم قبل اكتمال المدّة المطلوبة.
                        listenedMs = 0L
                        playCounted = false
                        // العنصر تبدّل ⇒ نوعه قد يتبدّل معه (درس ⇄ آية)، وعليه
                        // وحده يتوقّف سريان «تخطّي الصمت».
                        this@PlaybackService.applySkipSilence()
                        // ⚠️ المصحف مستثنى من هذين السلوكين: قائمته آياتٌ لا
                        // دروس، فالانتقال التلقائي بين الآيات هو التلاوة نفسها.
                        // لولا الاستثناء لتوقّفت التلاوة عند كل آية لمن عطّل
                        // «التشغيل التلقائي للتالي»، ولقفزت الآية إلى موضع
                        // محفوظ لدرسٍ يحمل معرّفاً مشابهاً.
                        // انتقالٌ بيد المستخدم (زرّ التالي/اختيار درس) يُلغي أيّ
                        // عدٍّ تنازليّ جارٍ: هو اختار بنفسه، فلا معنى لعدٍّ بعده.
                        if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                            autoplayJob?.cancel()
                            AutoplayState.clearCountdown()
                        }
                        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO &&
                            isLesson(trackedLessonId)
                        ) {
                            // 🌙 طرفُ درسٍ وقع فعلاً ⇒ يُنقَص عدّاد «إلى نهاية
                            // الدرس»؛ وإن بلغ الصفر فالنوم أولى من التالي.
                            val sleepNow = consumeSleepItem()
                            // «تشغيل تلقائي للتالي» معطّل → نقف عند نهاية الدرس كما في الأصل.
                            if (!AutoplayState.enabled || sleepNow) {
                                pause()
                            } else {
                                // 📚 وإلّا: توقّفٌ قصير معلَن ثمّ انتقال — كي
                                // يرى المستمع إلى أين يذهب وله أن يمنعه.
                                beginAutoplayCountdown()
                            }
                            // استئناف الدرس التالي من موضعه المحفوظ (نمط playLesson الأصلي).
                            val saved = store?.position(trackedLessonId) ?: 0L
                            if (saved > 3_000L) seekTo(saved)
                        }
                        if (trackedLessonId.isNotBlank() && isLesson(trackedLessonId)) {
                            // السجل يقصد الفتح فعلاً فيبقى فوريّاً؛ أمّا عدّاد
                            // الاستماع والمشاهدة فيؤجَّلان إلى استماع فعليّ
                            // (انظر [countPlayIfListenedEnough]) — كانا يُحتسبان
                            // بمجرّد صيرورة الدرس حالياً، وعليهما تُبنى ريلات
                            // «الأكثر استماعاً» و«الرائج» وتحليلات اللوحة كلّها.
                            // ⚠️ الكتابة على خيط المخزن الواحد لا الرئيسي: كل
                            // كتابة تفكّ JSON كاملاً وتعيد تسلسله (جانك)، وكانت
                            // تتسابق مع كتابات نبضة storeScope على المفاتيح
                            // نفسها (اقرأ-عدّل-اكتب من خيطين فيضيع تحديث).
                            val id = trackedLessonId
                            // ⚠️ تحديث الودجت **بعد** الكتابة لا بجوارها: الودجت
                            // يرسم «آخر درس» من السجلّ نفسه، وكان البثّ يسبق
                            // الكتابة المؤجَّلة فيبقى الودجت على الدرس السابق.
                            storeScope.launch {
                                store?.addRecentPlayed(id)
                                com.ali.menbaradkshk.widget.NowPlayingWidget
                                    .refresh(this@PlaybackService)
                            }
                        } else {
                            com.ali.menbaradkshk.widget.NowPlayingWidget.refresh(this@PlaybackService)
                        }
                    }

                    /// موضع الدرس المغادَر يُحفظ من oldPosition لأن المشغّل صار على الجديد.
                    override fun onPositionDiscontinuity(
                        oldPosition: Player.PositionInfo,
                        newPosition: Player.PositionInfo,
                        reason: Int,
                    ) {
                        val oldId = oldPosition.mediaItem?.mediaId.orEmpty()
                        if (oldId.isBlank() || oldId == newPosition.mediaItem?.mediaId) return
                        if (!isLesson(oldId)) return
                        // القيم مُلتقطة هنا (خيط رئيسي) والكتابة على خيط المخزن
                        // الواحد — كانت مباشرةً على الرئيسي فتتسابق مع نبضة
                        // الخمس ثوانٍ على KEY_POSITIONS نفسه ويضيع موضع
                        // الدرس المغادَر أو يرتدّ، فوق كلفة JSON على خيط الواجهة.
                        val positionMs = oldPosition.positionMs
                        if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION) {
                            storeScope.launch { store?.markCompleted(oldId) }
                        } else {
                            storeScope.launch { store?.setPosition(oldId, positionMs) }
                        }
                    }

                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                        // 📴 فشلُ إدخال/إخراج (انقطاع شبكة، خادم يرفض، بوّابة
                        // أسيرة…) ودروسٌ منزَّلة في القائمة؟ نُكمل منها. المنطق
                        // هنا لا في المتحكّم: الخدمة تعيش بالخلفية بعد موت
                        // الواجهة وتملك قائمة التشغيل نفسها.
                        com.ali.menbaradkshk.util.DiagLog.log(
                            this@PlaybackService, "play",
                            "$trackedLessonId ${error.errorCodeName}",
                        )
                        val isInvalidPack = error.errorCode ==
                            androidx.media3.common.PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND &&
                            PlayPackAudioSource.handles(currentMediaItem?.localConfiguration?.uri)
                        if ((isRecoverableIoError(error) || isInvalidPack) && !tryMirrorFallback()) {
                            tryOfflineFallback()
                        }
                    }

                    override fun onPlaybackStateChanged(playbackState: Int) {
                        // القراءة من المشغّل على الرئيسي (شرط ExoPlayer)
                        // والكتابة على خيط المخزن الواحد — انظر تعليق
                        // onPositionDiscontinuity أعلاه.
                        if (playbackState == Player.STATE_READY && duration > 0L) {
                            val lessonDuration = duration
                            currentMediaItem?.mediaId?.takeIf(::isLesson)?.let { id ->
                                storeScope.launch { store?.setDuration(id, lessonDuration) }
                            }
                        }
                        if (playbackState == Player.STATE_ENDED) {
                            // 🌙 طرفُ القائمة كلّها: هنا ينتهي «إلى نهاية
                            // التلاوة» في المصحف، وهنا أيضاً يُطوى أيّ عدّاد
                            // نومٍ باقٍ فلا يبقى معلّقاً إلى جلسةٍ قادمة.
                            if (store?.sleepAfterItems() ?: 0 != 0) {
                                store?.clearSleepAfterItems()
                                pause()
                            }
                            currentMediaItem?.mediaId
                                ?.takeIf { it.isNotBlank() && isLesson(it) }
                                ?.let { id -> storeScope.launch { store?.markCompleted(id) } }
                        }
                    }
                },
            )
        }
        // بها يصل تبديل المفتاح إلى مشغّلٍ يعمل فوراً لا عند الدرس التالي. ولا
        // نُسري التفضيل هنا: المشغّل خالٍ للتوّ، وأوّلُ `setMediaItems` يُطلق
        // `onMediaItemTransition` فيُسريه عارفاً نوعَ ما يُشغَّل (درس أم آية).
        SkipSilenceState.onChanged = skipSilenceApplier
        val activityIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(activityIntent)
            .setCallback(resumptionCallback)
            .build()
        // أول عمل على خيط المخزن: التحميل نفسه. استئناف التشغيل (الودجت/السمّاعة)
        // ينتظر في الطابور نفسه فيجد المخزن جاهزاً دون حجب onCreate.
        storeScope.launch {
            val loaded = LocalStore.get(this@PlaybackService)
            store = loaded
            // فهرس كاش تالف أو قرص ممتلئ لا يُسقط العملية: التشغيل يعمل بلا كاش.
            runCatching { networkSources.attachCache(MinbarApplication.mediaCache(this@PlaybackService)) }
            kotlinx.coroutines.withContext(Dispatchers.Main.immediate) {
                if (::player.isInitialized) {
                    player.setPlaybackSpeed(loaded.playbackSpeed().toFloat())
                }
            }
        }
        trackingJob = scope.launch {
            var lastTickElapsedMs = android.os.SystemClock.elapsedRealtime()
            while (isActive) {
                delay(TRACK_INTERVAL_MS)
                // ⏱️ سقفُ الزمن الحقيقي: «تخطّي الصمت» يُقدّم موضع الملف أسرع
                // من الساعة، فلا يُحتسب استماعٌ أكثر من الثواني التي مضت فعلاً.
                val nowElapsedMs = android.os.SystemClock.elapsedRealtime()
                val wallMs = (nowElapsedMs - lastTickElapsedMs).coerceAtLeast(0L)
                lastTickElapsedMs = nowElapsedMs
                if (player.isPlaying) {
                    // 📖 قراءة المشغّل تبقى على الخيط الرئيسي (شرط ExoPlayer)،
                    // والكتابات وحدها تنتقل إلى [storeScope] — انظر تعليقه.
                    val current = player.currentPosition.coerceAtLeast(0L)
                    val delta = (current - lastTrackedPositionMs)
                        .coerceIn(0L, TRACK_INTERVAL_MS * 2)
                        .coerceAtMost(wallMs)
                    val counted = delta > 0L &&
                        isLesson(player.currentMediaItem?.mediaId.orEmpty())
                    if (counted) {
                        listenedMs += delta
                        countPlayIfListenedEnough()
                    }
                    lastTrackedPositionMs = current
                    val snapshot = positionSnapshot()
                    storeScope.launch {
                        if (counted) {
                            store?.addListenSeconds(delta / 1_000L)
                            // سلسلة الاستماع تتقدّم بالاستماع الفعلي لا بإتمام الدرس فقط.
                            store?.recordDailyListen()
                        }
                        snapshot?.let(::applySnapshot)
                    }
                }
            }
        }
        sleepJob = scope.launch {
            // مؤقّت النوم مسؤوليّة الخدمة لا نطاق الواجهة: سحب التطبيق من
            // التطبيقات الحديثة كان يقتل المؤقّت ويترك الصوت يعمل طوال الليل.
            while (isActive) {
                val endsAt = store?.sleepEndsAtMs() ?: 0L
                if (endsAt <= 0L) {
                    delay(SLEEP_POLL_MS)
                    continue
                }
                val remaining = endsAt - System.currentTimeMillis()
                if (remaining > 0L) {
                    delay(remaining.coerceAtMost(SLEEP_POLL_MS))
                    continue
                }
                store?.clearSleepTimer()
                player.pause()
                persistPosition()
            }
        }
    }

    /**
     * «تخطّي الصمت» — نُسنده إلى `SilenceSkippingAudioProcessor` الذي في سلسلة
     * معالجات `DefaultAudioSink` أصلاً، عبر `ExoPlayer.skipSilenceEnabled`؛
     * فلا معالج صمت مكتوب بيدنا ولا مصنع عارضات مخصّص ولا بايت واحد يُضاف
     * إلى الحزمة. (ولهذا بقي `ExoPlayer.Builder` أعلاه بلا مساس: تفعيل
     * `setEnableFloatOutput` أو `setEnableAudioTrackPlaybackParams` يُخرج
     * الصوت من هذه السلسلة فيموت التخطّي صامتاً.)
     *
     * ⛔ **المصحف مستثنى مهما كان التفضيل**: سكتات التلاوة وقفٌ مقصود ومعنى
     * مسموع، فتقصيرها تغييرٌ لها. القيمة الفعليّة = رغبة المستخدم **و** كون
     * الجاري درساً لا آية — والمعرّف الفارغ (لا شيء في القائمة) يُحسب «ليس
     * درساً» عمداً: الحارس يُغلق عند الشكّ، ثم يفتحه أوّلُ انتقالٍ إلى درس.
     */
    private fun applySkipSilence() {
        val id = player.currentMediaItem?.mediaId.orEmpty()
        val wanted = SkipSilenceState.enabled && id.isNotBlank() && isLesson(id)
        if (player.skipSilenceEnabled != wanted) player.skipSilenceEnabled = wanted
    }

    /**
     * 📚 توقّفٌ معلَن خمس ثوانٍ قبل الدرس التالي.
     *
     * **لماذا الوقفة أصلاً؟** الانتقال كان يقع صامتاً: يسمع المستمع صوتاً
     * جديداً ولا يدري ما هو ولا كيف يمنعه. والوقفة القصيرة تكفي لأن يقرأ
     * «التالي: …» ويضغط «إيقاف» إن أراد — ولا تكفي لأن تُشعره بالانقطاع.
     *
     * ولا مسار تشغيل ثانٍ هنا: القائمة والمشغّل كما هما، وكلّ ما نفعله
     * `pause()` ثم `play()` على العنصر الذي انتقل إليه المشغّل بنفسه.
     */
    /// آخر محاولة إكمال بلا إنترنت — حارس ضدّ حلقة محاولات متلاحقة.
    private var offlineFallbackAtMs = 0L

    /**
     * 🪞 **مرآة الصوت**: العنصر الحالي درسٌ شبكيٌّ فشل رابطه (R2 على Cloudflare
     * قد يُحجب على بعض الشبكات) وله بصمة ⇒ يُعاد بناؤه على مرآة الموقع من
     * الموضع نفسه، مرّة واحدة لكل عنصر (الرابط الثاني لا مرآة له).
     */
    private fun tryMirrorFallback(): Boolean {
        val index = player.currentMediaItemIndex
        val item = player.currentMediaItem ?: return false
        if (!isLesson(item.mediaId)) return false
        val config = item.localConfiguration ?: return false
        val uri = config.uri.toString()
        if (!uri.startsWith("http", ignoreCase = true)) return false
        val fallback = com.ali.menbaradkshk.data.MinbarApi
            .legacyAudioFallbackUrl(uri, config.customCacheKey.orEmpty()) ?: return false
        val position = player.currentPosition.coerceAtLeast(0L)
        val rebuilt = item.buildUpon()
            .setUri(android.net.Uri.parse(fallback))
            .build()
        player.replaceMediaItem(index, rebuilt)
        player.seekTo(index, position)
        player.prepare()
        player.play()
        com.ali.menbaradkshk.util.DiagLog.log(this, "play", "${item.mediaId} mirror")
        return true
    }

    /// أخطاء الإدخال/الإخراج التي يجدي معها البديل المحلّي: الشبكة صراحةً،
    /// وأخطاء IO غير المصنّفة، وحالات HTTP السيّئة — كلّها «المصدر البعيد
    /// تعذّر» والملفّ المنزَّل يشفيها. أمّا أخطاء فكّ الترميز ونحوها فلا.
    private fun isRecoverableIoError(error: androidx.media3.common.PlaybackException): Boolean =
        error.errorCode in intArrayOf(
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT,
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
            androidx.media3.common.PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE,
        )

    /**
     * 📴 **إكمال بلا إنترنت**: العنصر الفاشل نفسه أولاً (قد يكون منزَّلاً وفشل
     * رابطٌ شبكيّ عابر) ثم ما بعده في القائمة. القائمة تُقصَر على المنزَّل كي
     * لا يقفز المشغّل بعده إلى رابط شبكيّ فيفشل ثانية، وتُعاد روابط عناصرها
     * إلى الملفّات المحلّية. يخصّ الدروس وحدها (تلاوة المصحف ملفّاتها منفصلة).
     */
    private fun tryOfflineFallback(): Boolean {
        // لا أكثر من محاولة كل عشر ثوانٍ: لو فشل البديل أيضاً لا ندور إلى الأبد.
        val now = System.currentTimeMillis()
        if (now - offlineFallbackAtMs < 10_000L) return false
        val count = player.mediaItemCount
        if (count == 0) return false
        val failedId = player.currentMediaItem?.mediaId.orEmpty()
        if (failedId.isNotBlank() && !isLesson(failedId)) return false
        val lookup = store?.playableAudioSnapshot() ?: return false
        val offline = (0 until count).mapNotNull { index ->
            val item = player.getMediaItemAt(index)
            val local = lookup(item.mediaId) ?: return@mapNotNull null
            index to item.buildUpon().setUri(PlayPackAudioSource.uri(item.mediaId, local)).build()
        }
        if (offline.isEmpty()) return false
        val failedIndex = player.currentMediaItemIndex.coerceIn(0, count - 1)
        val fallbackId = (offline.firstOrNull { (index, _) -> index >= failedIndex }
            ?: offline.first()).second.mediaId
        val rebuilt = offline.map { it.second }
        val startIndex = rebuilt.indexOfFirst { it.mediaId == fallbackId }.coerceAtLeast(0)
        offlineFallbackAtMs = now
        // خبرُ نجاةٍ للواجهة إن كانت حيّة — القناة مشتركة فلا تضيع لو ماتت.
        PlaybackNoticeState.notice.value = "انقطع الإنترنت — أُكمل التشغيل من التنزيلات."
        val position = store?.position(fallbackId)?.takeIf { it > 3_000L } ?: 0L
        player.setMediaItems(rebuilt, startIndex, position)
        player.prepare()
        player.play()
        return true
    }

    private fun beginAutoplayCountdown() {
        // 👁️ لا أحد يرى العدّ التنازلي والواجهة مخفيّة: خمس ثوانٍ صمت في
        // السيارة أو الجيب تُفهَم عطلاً — ننتقل مباشرةً (المشغّل انتقل بنفسه
        // أصلاً، فيكفي ألّا نوقفه).
        if (!AutoplayState.uiVisible) return
        val title = player.currentMediaItem?.mediaMetadata?.title?.toString().orEmpty()
        player.pause()
        val token = System.currentTimeMillis()
        AutoplayState.beginCountdown(title, token + AUTOPLAY_DELAY_MS, token)
        autoplayJob?.cancel()
        autoplayJob = scope.launch {
            delay(AUTOPLAY_DELAY_MS)
            // `consume` يفشل إن ألغى المستخدم العدّ أو سبقه بـ«شغّل الآن» —
            // فلا يُستأنف تشغيلٌ أوقفه صاحبه.
            if (AutoplayState.consume(token)) player.play()
        }
    }

    /**
     * 🌙 يُنقص عدّاد «إلى نهاية الدرس» عند طرفٍ فعليّ، ويُرجع هل حان الإيقاف.
     *
     * «إلى نهاية التلاوة» ([LocalStore.SLEEP_UNTIL_QUEUE_END]) لا يُنقَص هنا:
     * آية المصحف عنصرٌ مستقلّ، وطرفُها ليس طرف التلاوة — موعده `STATE_ENDED`.
     */
    private fun consumeSleepItem(): Boolean {
        val remaining = store?.sleepAfterItems() ?: 0
        if (remaining <= 0) return false
        if (remaining == 1) {
            store?.clearSleepAfterItems()
            return true
        }
        store?.setSleepAfterItems(remaining - 1)
        return false
    }

    /// يحتسب الاستماع بعد [COUNT_AFTER_MS] من السماع الفعليّ لا بمجرّد الفتح.
    private fun countPlayIfListenedEnough() {
        val id = trackedLessonId
        if (playCounted || id.isBlank() || !isLesson(id) || listenedMs < COUNT_AFTER_MS) return
        playCounted = true
        // كتابة مخزن ⇒ خارج الخيط الرئيسي كبقيّة كتابات النبضة.
        storeScope.launch { store?.incrementPlayCount(id) }
        scope.launch { ContentRepository.get(this@PlaybackService).incrementView(id) }
    }

    /// استئناف التشغيل بعد موت العملية (زر التشغيل في الودجت/السماعة).
    private val resumptionCallback = object : MediaSession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult =
            if (PlaybackControllerAccess.canConnect(
                    android.os.Process.myUid(), controller.uid, controller.isTrusted,
                )) {
                super.onConnect(session, controller)
            } else {
                MediaSession.ConnectionResult.reject()
            }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // ⚠️ `store.lessons()` يفكّ JSON لمئات الدروس، وهذه الدالة تُنادى
            // على الخيط الرئيسي وهي مطالَبةٌ بردٍّ سريع (زرّ التشغيل في الودجت
            // أو السمّاعة بعد موت العمليّة). الحجب هنا كان يعني تجمّداً مرئيّاً،
            // وربّما ANR على جهازٍ بطيء. الردّ **وعدٌ** يُوفى من خيط خلفيّ —
            // وهو ما تسمح به `ListenableFuture` أصلاً؛ النمط نفسه المستعمل مع
            // `goAsync` في `NowPlayingWidget`.
            val future = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            storeScope.launch {
                runCatching {
                    val current = store ?: LocalStore.get(this@PlaybackService).also { store = it }
                    val target = current.coldLessonResumeTarget()
                    if (target == null) {
                        future.setException(
                            UnsupportedOperationException("لا يوجد درس سابق للاستئناف"),
                        )
                    } else {
                        val audio = current.playableAudio(target.lesson.id)?.takeIf {
                            it.playSha == null || target.lesson.sha256.isBlank() || it.playSha == target.lesson.sha256
                        }
                        check(audio != null || target.lesson.audioUrl.isNotBlank()) { "ملف الدرس غير متاح الآن" }
                        future.set(
                            MediaSession.MediaItemsWithStartPosition(
                                listOf(PlaybackController.mediaItemFor(target.lesson, audio)),
                                0,
                                target.positionMs,
                            ),
                        )
                    }
                }.onFailure { failure -> future.setException(failure) }
            }
            return future
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        // Media3 passes an unverified placeholder here on a cold hardware media-button event.
        // Returning a session for lookup is not connection approval: onConnect always rechecks.
        return if (PlaybackControllerAccess.canReturnSession(
                android.os.Process.myUid(),
                controllerInfo.uid,
                controllerInfo.isTrusted,
                controllerInfo.isPackageNameVerified,
            )) mediaSession else null
    }

    /// لقطة موضعٍ تُلتقط من المشغّل (خيط رئيسي) لتُكتب لاحقاً في خيط آخر.
    private data class PositionSnapshot(val id: String, val position: Long, val duration: Long)

    /// القراءة وحدها — تُنادى على الخيط الرئيسي حصراً (ExoPlayer يشترطه).
    private fun positionSnapshot(): PositionSnapshot? {
        val id = trackedLessonId.takeIf { it.isNotBlank() && isLesson(it) } ?: return null
        return PositionSnapshot(
            id,
            player.currentPosition.coerceAtLeast(0L),
            player.duration.takeIf { it > 0L } ?: 0L,
        )
    }

    /// الكتابة وحدها — لا تلمس المشغّل، فتصلح لأي خيط.
    private fun applySnapshot(snapshot: PositionSnapshot) {
        if (snapshot.duration > 0L && snapshot.position >= snapshot.duration - 3_000L) {
            store?.markCompleted(snapshot.id)
        } else {
            store?.setPosition(snapshot.id, snapshot.position)
        }
    }

    /// حفظ فوريّ متزامن — للحظات الموت (`onTaskRemoved`/`onDestroy`) حيث لا
    /// يبقى وقتٌ لخيطٍ آخر أن يُنهي عمله قبل أن تُقتل العمليّة.
    private fun persistPosition() {
        positionSnapshot()?.let(::applySnapshot)
    }

    private var placeholderJob: Job? = null

    /**
     * ⛔ زرّ السمّاعة على أندرويد 14–15 (Play Vitals، 57):
     * `MediaButtonReceiver` يبدأ الخدمة بـ`startForegroundService`، فإن لم يكن
     * للاستئناف شيء (لا درس سابق) لم تنشر Media3 إشعاراً ولا `startForeground`،
     * فانتهت المهلة بـ`ForegroundServiceDidNotStartInTimeException`.
     * الحلّ: إشعارٌ مؤقّت فوريّ من نوع mediaPlayback يُستبدَل بإشعار Media3 (المعرّف
     * نفسه) إن بدأ تشغيل، وإلا أُزيل وأُوقفت الخدمة بعد مهلة قصيرة.
     */
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == Intent.ACTION_MEDIA_BUTTON) startPlaceholderForeground()
        return super.onStartCommand(intent, flags, startId)
    }

    private fun startPlaceholderForeground() {
        runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                val manager = getSystemService(android.app.NotificationManager::class.java)
                manager.createNotificationChannel(
                    android.app.NotificationChannel(
                        PLACEHOLDER_CHANNEL,
                        getString(com.ali.menbaradkshk.R.string.playback_channel_name),
                        android.app.NotificationManager.IMPORTANCE_LOW,
                    ),
                )
            }
            val notification = androidx.core.app.NotificationCompat.Builder(this, PLACEHOLDER_CHANNEL)
                .setSmallIcon(com.ali.menbaradkshk.R.drawable.ic_stat_minbar)
                .setContentTitle(getString(com.ali.menbaradkshk.R.string.playback_channel_name))
                .setOngoing(true)
                .setSilent(true)
                .build()
            androidx.core.app.ServiceCompat.startForeground(
                this, PLACEHOLDER_NOTIFICATION_ID, notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
            placeholderJob?.cancel()
            placeholderJob = scope.launch {
                delay(PLACEHOLDER_GRACE_MS)
                // لا شيء يُستأنف ولا يعمل: أزل الإشعار المؤقّت وأوقف الخدمة.
                if (::player.isInitialized && player.mediaItemCount == 0) {
                    androidx.core.app.ServiceCompat.stopForeground(
                        this@PlaybackService, androidx.core.app.ServiceCompat.STOP_FOREGROUND_REMOVE,
                    )
                    stopSelf()
                }
            }
        }.onFailure { android.util.Log.w("PlaybackService", "placeholder foreground failed", it) }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistPosition()
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        OrdinaryAudioPause.unregister(pauseForPrivateReview)
        if (::loudness.isInitialized) loudness.release()
        // إلغاء التسجيل قبل كل شيء: تبديلٌ يصل بعد release() يلمس مشغّلاً محرَّراً.
        if (SkipSilenceState.onChanged === skipSilenceApplier) SkipSilenceState.onChanged = null
        persistPosition()
        trackingJob?.cancel()
        sleepJob?.cancel()
        // عدٌّ معلّق بلا خدمة = شريطٌ في الواجهة لن ينطلق أبداً.
        autoplayJob?.cancel()
        AutoplayState.clearCountdown()
        mediaSession.release()
        player.release()
        scope.cancel()
        // ⚠️ الإلغاء يقطع الكتابات المؤجَّلة، ولذلك حُفظ الموضع أعلاه متزامناً
        // قبله. وإغلاق الخيط واجبٌ وإلا بقي حيّاً بعد موت الخدمة.
        storeScope.cancel()
        storeExecutor.shutdown()
        com.ali.menbaradkshk.widget.NowPlayingWidget.clearActiveMedia(this)
        super.onDestroy()
    }

    companion object {
        /**
         * 🕌 بادئة معرّفات آيات المصحف في قائمة التشغيل.
         *
         * المصحف يتشارك المشغّل نفسه مع الدروس (فيربح التشغيل في الخلفية
         * وإشعار التحكّم والسمّاعات بلا شيفرة جديدة)، لكنّه **يجب ألّا يدخل
         * إحصاءات الدروس بحال**: لو دخل لامتلأت «تابع الاستماع» و«الأكثر
         * استماعاً» و«حصادك» بآيات، ولأُرسِلت مشاهدات وهميّة لدروس غير
         * موجودة. فكل كتابة إلى المخزن مشروطة بـ[isLesson].
         */
        const val QURAN_ID_PREFIX = "q:"

        /** هل هذا المعرّف درساً حقيقياً (لا آية مصحف)؟ */
        fun isLesson(mediaId: String): Boolean = !mediaId.startsWith(QURAN_ID_PREFIX)

        /// معرّف إشعار Media3 الافتراضي نفسه (1001) كي يحلّ محلّ المؤقّت.
        private const val PLACEHOLDER_NOTIFICATION_ID = 1001
        private const val PLACEHOLDER_CHANNEL = "minbar_playback_start"
        private const val PLACEHOLDER_GRACE_MS = 8_000L

        private const val TRACK_INTERVAL_MS = 5_000L
        /// دورة فحص مؤقّت النوم حين لا يكون قريباً؛ عند اقترابه ننام مدّته بالضبط.
        private const val SLEEP_POLL_MS = 15_000L
        /// 30 ثانية استماع فعليّ قبل احتساب الدرس «مسموعاً».
        private const val COUNT_AFTER_MS = 30_000L
        /// خمس ثوانٍ معلَنة قبل الدرس التالي — انظر [beginAutoplayCountdown].
        private const val AUTOPLAY_DELAY_MS = 5_000L
    }
}
