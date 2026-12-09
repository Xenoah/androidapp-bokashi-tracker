package jp.local.bokashi

import android.content.ContextWrapper
import android.content.SharedPreferences
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.util.UUID
import org.junit.Assert.*
import org.junit.Test

class IntervalStoreTest {
    @Test
    fun reopenUndoAndReanalyzeRetainMasksAndRecheckChangedResults() {
        val base = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "interval-test-" + UUID.randomUUID()
        val directory = File(base.cacheDir, name).apply { mkdirs() }
        val ctx =
            object : ContextWrapper(base) {
                override fun getFilesDir() = directory

                override fun getSharedPreferences(key: String, mode: Int): SharedPreferences =
                    base.getSharedPreferences(name + key, mode)
            }
        try {
            val video = VideoStore(ctx)
            val p = video.create(Uri.fromFile(File(directory, "generated.mp4")), true)
            val originalBox = Box(.65f, .1f, .85f, .4f)
            val addition = Box(.14f, .3f, .25f, .47f)
            val original =
                Plan(
                    List(4) {
                        FrameMark(it * 250000L, listOf(originalBox), if (it < 3) "要確認" else "")
                    },
                    "1".repeat(64),
                )
            video.writePlan(p, original)
            val span = 0..2
            val edit =
                IntervalRepair(
                    span,
                    List(3) { addition },
                    p.revision,
                    IntervalRepair.fingerprint(original.frames, span),
                )
            video.editInterval(p, original, edit)
            val reopened = VideoStore(ctx)
            val corrected = requireNotNull(reopened.plan(requireNotNull(reopened.project())))
            assertEquals(listOf(span), corrected.editedSpans)
            assertTrue(corrected.ranges.isEmpty())
            assertEquals(listOf(originalBox, addition), corrected.frames[1].boxes)
            assertTrue(runCatching { reopened.editInterval(p, original, edit) }.isFailure)
            reopened.editInterval(p, corrected, null)
            assertEquals(original, reopened.plan(p))
            reopened.editInterval(p, original, edit.copy(confirmed = false))
            val pending = requireNotNull(reopened.plan(p))
            assertEquals(listOf(span), pending.ranges)
            assertEquals(listOf(originalBox, addition), pending.frames[0].boxes)
            reopened.editInterval(
                p,
                pending,
                IntervalRepair(
                    span,
                    emptyList(),
                    p.revision,
                    IntervalRepair.fingerprint(pending.frames, span),
                ),
            )
            val covered = requireNotNull(reopened.plan(p))
            assertTrue(covered.ranges.isEmpty())
            assertTrue(fullFrame in covered.frames[0].boxes)
            reopened.editInterval(p, covered, null)
            assertEquals(pending, reopened.plan(p))
            reopened.editInterval(p, pending, null)
            reopened.editInterval(p, original, edit)
            val next =
                p.copy(revision = 1, anchors = mapOf(1 to Anchor(listOf(originalBox), false, 1)))
            reopened.save(next)
            reopened.writePlan(
                next,
                original.copy(frames = original.frames.map { it.copy(issue = "") }),
            )
            val revised = requireNotNull(reopened.plan(next))
            assertEquals(listOf(0, 2), revised.gaps)
            assertEquals(listOf(originalBox), revised.frames[1].boxes)
            assertEquals(listOf(originalBox, addition), revised.frames[0].boxes)
            reopened.writePlan(next, original.copy(sourceSignature = "2".repeat(64)))
            assertTrue(runCatching { reopened.plan(next) }.isFailure)
            val other = reopened.create(Uri.fromFile(File(directory, "new.mp4")), true)
            assertNull(reopened.plan(other))
            assertTrue(runCatching { reopened.editInterval(p, original, edit) }.isFailure)
        } finally {
            base.deleteSharedPreferences(name + "video")
            directory.deleteRecursively()
        }
    }
}
