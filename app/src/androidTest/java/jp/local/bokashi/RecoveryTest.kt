package jp.local.bokashi

import android.content.ContentValues
import android.content.pm.PackageManager
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class RecoveryTest {
    private val ctx
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun interruptedPendingPhotoIsDiscardedAndBoxesAreRetainedForRetry() {
        val store = PhotoStore(ctx)
        val region = Box(.25f, .25f, .75f, .75f)
        val id = store.prepare(null, listOf(region), 8)
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "Bokashi-recovery-test.png")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/BokashiTests")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val resolver = ctx.contentResolver
        val uri =
            requireNotNull(resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values))
        try {
            store.pending(uri)
            store.state(JobState("photo", "書き出し中", 35))
            val restored = PhotoStore(ctx)
            restored.recover()
            assertEquals("interrupted", restored.state().phase)
            assertEquals(id, restored.request()?.id)
            assertEquals(listOf(region), restored.request()?.boxes)
            resolver.query(uri, arrayOf(MediaStore.MediaColumns._ID), null, null, null)!!.use {
                assertEquals(0, it.count)
            }
            val output = restored.export({}, { _, _ -> })
            try {
                resolver
                    .query(output, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)!!
                    .use {
                        assertTrue(it.moveToFirst())
                        assertEquals(0, it.getInt(0))
                    }
                restored.finish(JobState("done", "保存しました", 100, output.toString()))
            } finally {
                resolver.delete(output, null, null)
            }
        } finally {
            val id = android.content.ContentUris.parseId(uri)
            val exists =
                resolver
                    .query(
                        MediaStore.setIncludePending(MediaStore.Images.Media.EXTERNAL_CONTENT_URI),
                        arrayOf(MediaStore.MediaColumns._ID),
                        "_id=?",
                        arrayOf(id.toString()),
                        null,
                    )
                    ?.use { it.moveToFirst() } == true
            if (exists) resolver.delete(uri, null, null)
        }
    }

    @Test
    fun aPublishedPhotoIsRecoveredWithoutDuplicatingOrDeletingIt() {
        val store = PhotoStore(ctx)
        store.recover()
        store.prepare(null, listOf(Box(.2f, .3f, .7f, .8f)), 7)
        val src = Pictures.sample()
        val saved =
            try {
                Pictures.saveImage(ctx, src, store::pending)
            } finally {
                src.recycle()
            }
        try {
            store.state(JobState("photo", "書き出し中", 99))
            store.recover()
            assertEquals("done", store.state().phase)
            assertEquals(saved.toString(), store.state().output)
            assertNull(store.prefs.getString("pending", null))
            ctx.contentResolver.openInputStream(saved)!!.use { assertTrue(it.read() >= 0) }
        } finally {
            ctx.contentResolver.delete(saved, null, null)
        }
    }

    @Test
    fun installedAppHasNoNetworkOrBroadMediaPermissionsAndAllModelsAreBundled() {
        val info =
            ctx.packageManager.getPackageInfo(ctx.packageName, PackageManager.GET_PERMISSIONS)
        assertTrue(
            ctx.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP == 0
        )
        val requested = info.requestedPermissions.orEmpty().toSet()
        val forbidden =
            setOf(
                android.Manifest.permission.INTERNET,
                android.Manifest.permission.ACCESS_NETWORK_STATE,
                android.Manifest.permission.READ_EXTERNAL_STORAGE,
                android.Manifest.permission.MANAGE_EXTERNAL_STORAGE,
                android.Manifest.permission.READ_MEDIA_IMAGES,
                android.Manifest.permission.READ_MEDIA_VIDEO,
            )
        assertTrue(
            requested.intersect(forbidden).toString(),
            requested.intersect(forbidden).isEmpty(),
        )
        assertEquals(3, ctx.assets.list("models")!!.count { it.endsWith(".onnx") })
    }
}
