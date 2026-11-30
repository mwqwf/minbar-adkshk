package com.ali.ishaqiyin_admin.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.network.HttpException
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.ali.ishaqiyin_admin.core.AdminPrivateMedia
import com.ali.ishaqiyin_admin.data.AdminSession

private object PrivateImages {
    private var entry: Pair<String, ImageLoader>? = null

    @Synchronized fun forAccount(context: Context, account: String): ImageLoader {
        entry?.takeIf { it.first == account }?.let { return it.second }
        entry?.second?.shutdown()
        val loader = ImageLoader.Builder(context.applicationContext)
            .components { add(OkHttpNetworkFetcherFactory(callFactory = { AdminPrivateMedia.client(account) })) }
            .build()
        entry = account to loader
        return loader
    }
}

@Composable
internal fun AdminMediaImage(
    model: Any?,
    contentDescription: String?,
    contentScale: ContentScale,
    modifier: Modifier = Modifier,
) {
    val privateUrl = (model as? String)?.let(AdminPrivateMedia::url)
    if (privateUrl == null) {
        AsyncImage(model = model, contentDescription = contentDescription, contentScale = contentScale, modifier = modifier)
        return
    }
    val account = AdminSession.accountKey()
    val context = LocalContext.current
    val loader = remember(account, context) { PrivateImages.forAccount(context, account) }
    val request = remember(privateUrl, account, context) {
        ImageRequest.Builder(context).data(privateUrl).memoryCachePolicy(CachePolicy.DISABLED)
            .diskCachePolicy(CachePolicy.DISABLED).build()
    }
    var error by remember(request) { mutableStateOf("") }
    Box(modifier, contentAlignment = Alignment.Center) {
        AsyncImage(
            model = request,
            imageLoader = loader,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
            onError = { state ->
                error = when ((state.result.throwable as? HttpException)?.response?.code) {
                    401, 403 -> "لا تملك صلاحية فتح الصورة."
                    404 -> "الصورة غير موجودة."
                    else -> "تعذّر تحميل الصورة."
                }
            },
        )
        if (error.isNotEmpty()) Text(error)
    }
}
