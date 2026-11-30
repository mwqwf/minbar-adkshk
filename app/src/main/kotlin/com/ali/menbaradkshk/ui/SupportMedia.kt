package com.ali.menbaradkshk.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaDataSource
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.ali.menbaradkshk.data.ListenerMediaUnavailable
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

/** Android's decoders receive local bytes and never receive a URL or installation credentials. */
internal class SupportAudioSource(bytes: ByteArray) : MediaDataSource() {
    private var content: ByteArray? = bytes

    @Synchronized override fun readAt(position: Long, buffer: ByteArray, offset: Int, size: Int): Int {
        val data = content ?: return -1
        if (size == 0) return 0
        if (position < 0 || position >= data.size) return -1
        val start = position.toInt()
        val count = minOf(size, data.size - start)
        data.copyInto(buffer, offset, start, start + count)
        return count
    }

    @Synchronized override fun getSize(): Long = content?.size?.toLong() ?: 0L
    @Synchronized override fun close() { content = null }
}

internal fun decodeSupportImage(bytes: ByteArray): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("Invalid image")
    val sample = BitmapFactory.Options().apply { inSampleSize = 1 }
    while (maxOf(bounds.outWidth, bounds.outHeight) / sample.inSampleSize > 1600) {
        sample.inSampleSize *= 2
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, sample) ?: throw IOException("Invalid image")
}

internal fun supportMediaError(error: Exception): String =
    if (error is ListenerMediaUnavailable) {
        "تعذّر الوصول إلى المرفق من هذا التثبيت. للمرفقات القديمة يمكنك طلب إعادة إرسالها في محادثة جديدة."
    } else "تعذّر فتح المرفق. تحقّق من اتصالك وأعد المحاولة."

@Composable
internal fun SupportImage(path: String, readMedia: suspend (String) -> ByteArray) {
    var bitmap by remember(path) { mutableStateOf<Bitmap?>(null) }
    var failure by remember(path) { mutableStateOf<String?>(null) }
    var attempt by remember(path) { mutableIntStateOf(0) }
    LaunchedEffect(path, attempt) {
        failure = null
        try {
            val bytes = readMedia(path)
            bitmap = withContext(Dispatchers.Default) { decodeSupportImage(bytes) }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failure = supportMediaError(e) }
    }
    val image = bitmap
    if (image != null) {
        Image(image.asImageBitmap(), contentDescription = "صورة من المطوّر",
            contentScale = ContentScale.FillWidth, modifier = Modifier.fillMaxWidth())
    } else if (failure != null) {
        Text(failure.orEmpty())
        TextButton(onClick = { attempt++ }) { Text("أعد المحاولة") }
    } else {
        Text("تُحمّل الصورة…")
    }
}
