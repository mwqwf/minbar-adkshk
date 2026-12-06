package com.ali.ishaqiyin_admin.data

/* أدوات صغيرة لحجم الملف ونوع محتواه (بقيت من نماذج الرسائل المحذوفة). */

fun formatBytes(bytes: Long): String {
    if (bytes <= 0) return ""
    val units = listOf("بايت", "ك.ب", "م.ب", "غ.ب")
    var v = bytes.toDouble()
    var i = 0
    while (v >= 1024 && i < units.size - 1) {
        v /= 1024
        i++
    }
    val digits = if (v >= 100 || i == 0) 0 else 1
    return "${String.format(java.util.Locale.US, "%.${digits}f", v)} ${units[i]}"
}

/** نوع المحتوى من امتداد الاسم (أدقّ من ContentResolver لأسماء التنزيلات). */
fun guessContentType(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
    "mp3" -> "audio/mpeg"
    "wav" -> "audio/wav"
    "ogg", "oga" -> "audio/ogg"
    "opus" -> "audio/opus"
    "aac" -> "audio/aac"
    "m4a", "m4b" -> "audio/mp4"
    "amr" -> "audio/amr"
    "flac" -> "audio/flac"
    "wma" -> "audio/x-ms-wma"
    "jpg", "jpeg" -> "image/jpeg"
    "png" -> "image/png"
    "webp" -> "image/webp"
    "gif" -> "image/gif"
    "heic", "heif" -> "image/heic"
    "pdf" -> "application/pdf"
    "mp4" -> "video/mp4"
    "3gp", "3gpp" -> "video/3gpp"
    "mkv" -> "video/x-matroska"
    else -> "application/octet-stream"
}
