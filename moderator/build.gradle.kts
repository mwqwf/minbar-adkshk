plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ali.ishaqiyin_admin"
    compileSdk = 36
    defaultConfig {
        minSdk = 24
        consumerProguardFiles("consumer-rules.pro")
        buildConfigField("int", "VERSION_CODE", "2030")
        buildConfigField("String", "VERSION_NAME", "\"1.8.7\"")
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}
kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    // صريحة رغم أنّها تأتي غير مباشرة (تُحلّ إلى 1.5.7): فحص AGP 9 الحاسم
    // `InvalidFragmentVersionForActivityResult` لا يرى النسخة المُحلَّلة حين
    // تكون غير مباشرة فيوقف بناء النشر بخطأ كاذب.
    implementation("androidx.fragment:fragment:1.8.9")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.navigation:navigation-compose:2.9.8")
    // طابور رفع الدروس دون اتصال (يستأنف تلقائياً بعد انقطاع أو إغلاق).
    implementation("androidx.work:work-runtime-ktx:2.11.2")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")

    // معاينة الصوت (مساهمات/دروس مشبوهة) وفقاعات صوت الدردشة + فيديو الدردشة.
    val media3Version = "1.10.1"
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-ui:$media3Version")

    // صور الأعضاء وصورة المجموعة (بديل cached_network_image).
    implementation("io.coil-kt.coil3:coil-compose:3.2.0")
    implementation("io.coil-kt.coil3:coil-network-okhttp:3.2.0")
    // قصّ صور صفحات الكتاب في محرر «النص المشروح».
    implementation("com.vanniktech:android-image-cropper:4.6.0")

    val firebaseBom = platform("com.google.firebase:firebase-bom:34.16.0")
    implementation(firebaseBom)
    // ⛔ Firebase Auth وحده يبقى في هذه النسخة الانتقالية (لتبديل الجلسات
    // القائمة صامتاً إلى «جلسة منبر»). لا FCM ولا App Check منذ ٢٠٢٢/١.٨.٠:
    // تنبيهات المشرفين تُستطلع من `/admin/alerts` بعامل دوريّ.
    implementation("com.google.firebase:firebase-auth")
    // ⚓ تثبيت نسخ Play Services التي كانت تصل عبر firebase-messaging: بعد حذفه
    // تطلب credentials-play-services-auth نسخاً أقدم غير موجودة في كاش الجهاز
    // (نتُ المالك ضعيف — قاعدة ٧)، والأحدث المثبَّت هنا هو ما كان يُشحن فعلاً.
    constraints {
        implementation("com.google.android.gms:play-services-base:18.9.0")
        implementation("com.google.android.gms:play-services-basement:18.9.0")
        implementation("com.google.android.gms:play-services-tasks:18.4.0")
        implementation("com.google.firebase:firebase-appcheck-interop:17.1.0")
        implementation("com.google.firebase:firebase-common:22.1.0")
        implementation("com.google.firebase:firebase-components:19.0.0")
        implementation("com.google.firebase:firebase-annotations:17.0.0")
    }

    // تسجيل الدخول بـ Google (بديل google_sign_in) عبر Credential Manager.
    implementation("androidx.credentials:credentials:1.5.0")
    implementation("androidx.credentials:credentials-play-services-auth:1.5.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("com.google.android.libraries.identity.googleid:googleid:1.1.1")

    // ⛔ لا WebRTC: المكالمات أُلغيت (2026-09-11) وبقيت مكتبتها تشحن
    //    `libjingle_peerconnection_so` ‏١١٫٥ م.ب لكل معالج بلا مستدعٍ واحد — حُذفت
    //    2026-09-12، ولم يبقَ في الحزمة إلا مكتبتان صغيرتان من AndroidX (١٧ ك.ب).

    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")

    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")

}
