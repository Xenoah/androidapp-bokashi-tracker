package jp.local.bokashi

import android.content.*
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PendingRecoveryTest {
    @Test
    fun anUnacknowledgedDeletionKeepsTheOldUriAndCanBeRetried() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val first = Uri.parse("content://jp.local.bokashi.test.provider/pending/1")
        val next = first.buildUpon().path("pending/2").build()
        var mayDelete = false
        var exists = true
        var deletes = 0
        val provider =
            object : ContentProvider() {
                override fun onCreate() = true

                override fun query(
                    uri: Uri,
                    projection: Array<out String>?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                    sortOrder: String?,
                ): Cursor =
                    MatrixCursor(arrayOf(MediaStore.MediaColumns.IS_PENDING)).apply {
                        if (exists) addRow(arrayOf(1))
                    }

                override fun delete(
                    uri: Uri,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                ): Int {
                    deletes++
                    if (!mayDelete) return 0
                    exists = false
                    return 1
                }

                override fun insert(uri: Uri, values: ContentValues?): Uri? = null

                override fun update(
                    uri: Uri,
                    values: ContentValues?,
                    selection: String?,
                    selectionArgs: Array<out String>?,
                ) = 0

                override fun getType(uri: Uri) = "video/mp4"
            }
        provider.attachInfo(
            ctx,
            ProviderInfo().apply {
                authority = first.authority
                exported = false
            },
        )
        val wrapped = ContentResolver.wrap(provider)
        val testContext =
            object : ContextWrapper(ctx) {
                override fun getContentResolver() = wrapped
            }
        val name = "pending-test-" + UUID.randomUUID()
        val store = JobStorage(testContext, name)
        try {
            store.pending(first)
            store.state(JobState("export", "保存中", 40))
            store.recover()
            val retained = store.prefs.getString("pending", null) == first.toString()
            val replacementBlocked = runCatching { store.pending(next) }.isFailure
            TestEvidence.write(ctx, "unsettled-output.json", "application/json") {
                val row =
                    JSONObject()
                        .put("provider_delete_result", 0)
                        .put("row_still_exists", exists)
                        .put("original_uri_retained", retained)
                        .put("replacement_blocked", replacementBlocked)
                it.write(row.toString(2).toByteArray())
            }
            assertTrue("未削除の保存先を保持する必要があります", retained && replacementBlocked)
            assertEquals("interrupted", store.state().phase)
            assertEquals(1, deletes)
            mayDelete = true
            store.recover()
            assertFalse(exists)
            assertEquals(2, deletes)
            store.pending(next)
            assertEquals(next.toString(), store.prefs.getString("pending", null))
        } finally {
            ctx.deleteSharedPreferences(name)
        }
    }

    @Test
    fun aFinishedOutputFromAnEarlierPhotoIsPreservedWithoutAttachingItToANewerEdit() {
        verifyPreviousPhoto(legacy = false)
    }

    @Test
    fun aPublishedPhotoFromAnOlderAppWithoutAnOwnerStaysInPictures() {
        verifyPreviousPhoto(legacy = true)
    }

    private fun verifyPreviousPhoto(legacy: Boolean) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val store = PhotoStore(ctx)
        store.recover()
        val boxes = listOf(Box(.2f, .3f, .8f, .7f))
        store.prepare(null, boxes, 7)
        val source = Pictures.sample()
        val saved =
            try {
                Pictures.saveImage(ctx, source, store::pending)
            } finally {
                source.recycle()
            }
        try {
            store.state(JobState("photo", "保存中", 99))
            if (legacy) assertTrue(store.prefs.edit().remove("pendingEdit").commit())
            val newEdit = store.prepare(null, emptyList(), 5)
            store.recover()
            assertEquals(newEdit, store.request()?.id)
            assertEquals("interrupted", store.state().phase)
            assertTrue(store.state().message.contains("Pictures/Bokashi"))
            assertTrue(store.state().output.isEmpty())
            assertFalse(store.prefs.contains("pending"))
            ctx.contentResolver.openInputStream(saved)!!.use { assertTrue(it.read() >= 0) }
        } finally {
            ctx.contentResolver.delete(saved, null, null)
        }
    }
}
