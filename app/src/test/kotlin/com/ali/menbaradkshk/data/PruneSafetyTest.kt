package com.ali.menbaradkshk.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [35])
class PruneSafetyTest {
    private fun freshStore(context: Context): LocalStore {
        LocalStore::class.java.getDeclaredField("instance").apply {
            isAccessible = true
            set(null, null)
        }
        return LocalStore.get(context)
    }

    private fun publish(ctx: Context, store: LocalStore, id: String): File {
        val dir = File(ctx.filesDir, "lessons").apply { mkdirs() }
        val file = File(dir, "$id-final.ogg").apply { writeText("audio $id") }
        assertTrue(store.publishDownload(id, file, "a".repeat(64)))
        return file
    }

    @Test fun emptyCatalogNeverWipesUserDownloads() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = freshStore(ctx)
        val kept = publish(ctx, store, "lesson1")
        assertEquals(0, store.pruneForCatalog(emptySet()))
        assertTrue(kept.exists())
        assertNotNull(store.localAudioPath("lesson1"))
    }

    @Test fun nonEmptyCatalogStillRemovesRemovedLessons() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = freshStore(ctx)
        val gone = publish(ctx, store, "removed")
        val kept = publish(ctx, store, "kept")
        assertEquals(1, store.pruneForCatalog(setOf("kept")))
        assertFalse(gone.exists())
        assertNull(store.downloadMeta("removed"))
        assertNotNull(store.downloadMeta("kept"))
        assertTrue(kept.exists())
    }

    @Test fun explicitRemovalClearsBothIndexes() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = freshStore(ctx)
        publish(ctx, store, "explicit")
        store.removeDownload("explicit")
        assertFalse(store.downloads().containsKey("explicit"))
        assertNull(store.downloadMeta("explicit"))
    }

    @Test fun repairClearsMetadataForMissingIndependentFiles() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = freshStore(ctx)
        val missing = publish(ctx, store, "missing")
        val kept = publish(ctx, store, "kept-repair")
        assertTrue(missing.delete())
        store.pruneForCatalog(setOf("missing", "kept-repair"))
        assertFalse(store.downloads().containsKey("missing"))
        assertNull(store.downloadMeta("missing"))
        assertTrue(kept.exists())
        assertNotNull(store.downloadMeta("kept-repair"))
    }

    @Test fun oldUnindexedAudioIsSweptButFreshAndIndexedAreKept() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val store = freshStore(ctx)
        val indexed = publish(ctx, store, "indexed")
        val dir = File(ctx.filesDir, "lessons")
        val stale = File(dir, "orphan-uuid.ogg").apply { writeText("x"); setLastModified(1_000L) }
        val fresh = File(dir, "inflight-uuid.ogg").apply { writeText("y") }
        val partial = File(dir, "queued.ogg.part").apply { writeText("z"); setLastModified(1_000L) }
        assertEquals(1, store.sweepUnindexedAudio())
        assertFalse(stale.exists())
        assertTrue(fresh.exists())
        assertTrue(partial.exists())
        assertTrue(indexed.exists())
    }
}
