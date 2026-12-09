package jp.local.bokashi

import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class LauncherIconTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun render(drawable: Drawable, size: Int = 108): Bitmap =
        Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888).also {
            drawable.setBounds(0, 0, size, size)
            drawable.draw(Canvas(it))
        }

    @Test
    fun launcherAndBothShareTypesResolveToTheApplicationIcon() {
        val pm = context.packageManager
        val expected = render(pm.getApplicationIcon(context.applicationInfo))
        val launcher = requireNotNull(pm.getLaunchIntentForPackage(context.packageName)?.component)
        assertEquals(ComponentName(context, MainActivity::class.java), launcher)
        assertTrue(expected.sameAs(render(pm.getActivityIcon(launcher))))
        for (mime in listOf("image/jpeg", "video/mp4")) {
            val send = Intent(Intent.ACTION_SEND).setType(mime).setPackage(context.packageName)
            val activity = requireNotNull(pm.resolveActivity(send, PackageManager.MATCH_DEFAULT_ONLY))
            assertEquals(ShareActivity::class.java.name, activity.activityInfo.name)
            assertTrue(expected.sameAs(render(activity.loadIcon(pm))))
        }
    }

    @Test
    fun mosaicStaysInsideTheAdaptiveSafeCircleAndHasThemedCoverage() {
        val icon = context.getDrawable(R.mipmap.ic_launcher) as AdaptiveIconDrawable
        val foreground = render(icon.foreground)
        val background = render(icon.background)
        assertEquals(Color.rgb(21, 39, 64), background.getPixel(0, 0))
        val themed = if (Build.VERSION.SDK_INT >= 33) render(requireNotNull(icon.monochrome)) else null
        val palette = mutableSetOf<Int>()
        var ink = 0
        for (y in 0 until 108) for (x in 0 until 108) {
            val color = foreground.getPixel(x, y)
            val alpha = Color.alpha(color)
            if (themed != null) assertEquals(alpha, Color.alpha(themed.getPixel(x, y)))
            if (alpha == 0) continue
            val dx = x + 0.5 - 54
            val dy = y + 0.5 - 54
            assertTrue("mark outside safe circle at ($x, $y)", dx * dx + dy * dy <= 33 * 33)
            if (alpha == 255) palette.add(color)
            ink++
        }
        assertTrue("missing mosaic tiles", ink > 1000)
        assertTrue("expected multiple tile colors", palette.size >= 4)
    }

    @Test
    fun smallNotificationGlyphHasTransparentGapsAndWhiteInk() {
        val glyph = render(requireNotNull(context.getDrawable(R.drawable.ic_notification_mosaic)), 24)
        assertEquals(0, Color.alpha(glyph.getPixel(0, 0)))
        assertEquals(0, Color.alpha(glyph.getPixel(12, 12)))
        assertEquals(Color.WHITE, glyph.getPixel(5, 7))
        assertEquals(Color.WHITE, glyph.getPixel(15, 20))
    }
}
