package com.ali.menbaradkshk.data

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** من اختار الدوري أو شعبة أو السوسي قبل حصر الروايات يعود إلى حفص بلا انهيار. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], manifest = Config.NONE)
class RiwayaFallbackTest {
    @Test
    fun removedRiwayatFallBackToHafs() {
        val store = LocalStore.get(RuntimeEnvironment.getApplication())
        assertEquals(setOf("hafs", "warsh", "qalun"), QuranRepository.SUPPORTED_RIWAYAT)
        for (removed in listOf("douri", "shuba", "sousi", "")) {
            store.setQuranRiwaya(removed)
            assertEquals("hafs", store.quranRiwaya())
        }
        for (kept in listOf("warsh", "qalun", "hafs")) {
            store.setQuranRiwaya(kept)
            assertEquals(kept, store.quranRiwaya())
        }
    }
}
