package jp.local.bokashi

import android.content.ContentValues
import android.content.Context
import android.graphics.*
import android.net.Uri
import android.provider.MediaStore
import java.io.OutputStream
import java.util.UUID
import kotlin.math.*

object Pictures {
    val outputPixelBudget
        get() = minOf(32_000_000L, Runtime.getRuntime().maxMemory() / 15L)

    fun decode(
        context: Context,
        uri: Uri,
        preview: Boolean,
        outputSize: PhotoSize? = null,
        onSourceSize: (PhotoSize) -> Unit = {},
    ): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) {
            decoder,
            info,
            _ ->
            require(!info.isAnimated) { "アニメーション画像には対応していません。" }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val w = info.size.width
            val h = info.size.height
            val original = PhotoSize(w, h)
            onSourceSize(original)
            if (preview && max(w, h) > 1280) {
                val scale = 1280.0 / max(w, h)
                decoder.setTargetSize(
                    max(1, (w * scale).roundToInt()),
                    max(1, (h * scale).roundToInt()),
                )
            } else if (!preview) {
                val target = outputSize ?: original
                require(target.pixels <= outputPixelBudget) {
                    "この写真は原寸で処理できません。編集画面で保存サイズを確認してください。"
                }
                require(
                    target.width <= w &&
                        target.height <= h &&
                        abs(target.width.toLong() * h - target.height.toLong() * w) <=
                            max(w, h).toLong()
                ) {
                    "写真の大きさが変わりました。素材を選び直してください。"
                }
                if (target != original) decoder.setTargetSize(target.width, target.height)
            }
            decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
        }

    fun checkedDecode(
        context: Context,
        uri: Uri,
        preview: Boolean,
        expected: String?,
        check: () -> Unit = {},
        outputSize: PhotoSize? = null,
        onSourceSize: (PhotoSize) -> Unit = {},
    ): Pair<Bitmap, String> {
        fun signature(): String {
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(128 * 1024)
            requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
                while (true) {
                    check()
                    val count = input.read(buf)
                    if (count < 0) break
                    digest.update(buf, 0, count)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
        val before = signature()
        require(expected == null || before == expected) { "元の写真が変わりました。素材を選び直して範囲を確認してください。" }
        val bitmap = decode(context, uri, preview, outputSize, onSourceSize)
        return try {
            require(signature() == before) { "写真が読み込み中に変更されました。もう一度開いてください。" }
            bitmap to before
        } catch (e: Throwable) {
            bitmap.recycle()
            throw e
        }
    }

    fun pixels(box: Box, w: Int, h: Int) =
        Rect(
            floor(box.left * w).toInt().coerceIn(0, w - 1),
            floor(box.top * h).toInt().coerceIn(0, h - 1),
            ceil(box.right * w).toInt().coerceIn(1, w),
            ceil(box.bottom * h).toInt().coerceIn(1, h),
        )

    fun render(source: Bitmap, boxes: List<Box>, strength: Int): Bitmap {
        val result = source.copy(Bitmap.Config.ARGB_8888, true)
        val canvas = Canvas(result)
        val samplePaint = Paint(Paint.FILTER_BITMAP_FLAG)
        // Replace color and alpha together so transparent PNG blocks cannot reveal the source
        // underneath.
        val blockPaint =
            Paint().apply {
                isFilterBitmap = false
                blendMode = BlendMode.SRC
            }
        val cell =
            (min(source.width, source.height) * (0.012 + strength.coerceIn(1, 10) * 0.008))
                .roundToInt()
                .coerceAtLeast(2)
        for (box in boxes) {
            val area = pixels(box, source.width, source.height)
            val w = ceil(area.width().toDouble() / cell).toInt().coerceAtLeast(1)
            val h = ceil(area.height().toDouble() / cell).toInt().coerceAtLeast(1)
            val tile = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            Canvas(tile).drawBitmap(source, area, Rect(0, 0, w, h), samplePaint)
            canvas.drawBitmap(tile, null, area, blockPaint)
            tile.recycle()
        }
        return result
    }

    fun saveImage(
        context: Context,
        bitmap: Bitmap,
        pending: (Uri?) -> Unit = {},
        check: () -> Unit = {},
    ): Uri {
        require(MediaStore.VOLUME_EXTERNAL_PRIMARY in MediaStore.getExternalVolumeNames(context)) {
            "端末の共有ストレージを開けません。ロックを解除してから再実行してください。"
        }
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "Bokashi-${UUID.randomUUID()}.png")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Bokashi")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val resolver = context.contentResolver
        val uri =
            requireNotNull(
                resolver.insert(
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    values,
                )
            )
        return try {
            pending(uri)
            check()
            requireNotNull(resolver.openOutputStream(uri)).use { stream: OutputStream ->
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) { "画像を保存できませんでした。" }
            }
            check()
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            check(resolver.update(uri, values, null, null) == 1)
            pending(null)
            uri
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            pending(null)
            throw e
        }
    }

    fun peopleSample(context: Context): Bitmap =
        context.assets.open("sample/studio.jpg").use {
            requireNotNull(BitmapFactory.decodeStream(it))
        }

    /** Original procedural artwork. The sample is generated on the device. */
    fun sample(): Bitmap {
        val b = Bitmap.createBitmap(960, 640, Bitmap.Config.ARGB_8888)
        val c = Canvas(b)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        fun fill(color: Int) {
            p.color = color or (0xff shl 24)
        }
        fun circle(x: Float, y: Float, r: Float, color: Int) {
            fill(color)
            c.drawCircle(x, y, r, p)
        }
        c.drawColor(Color.rgb(207, 224, 214))
        circle(780f, 86f, 140f, 0xf4bf71)
        val hills =
            Path().apply {
                moveTo(0f, 450f)
                quadTo(210f, 195f, 490f, 405f)
                quadTo(770f, 190f, 960f, 320f)
                lineTo(960f, 640f)
                lineTo(0f, 640f)
                close()
            }
        fill(0x67908a)
        c.drawPath(hills, p)
        fill(0xe9b694)
        c.drawRect(0f, 493f, 960f, 640f, p)
        fill(0xb77c64)
        c.drawOval(RectF(189f, 519f, 765f, 558f), p)
        fill(0x253b3c)
        c.drawRoundRect(RectF(246f, 230f, 720f, 526f), 34f, 34f, p)
        fill(0x253b3c)
        c.drawRoundRect(RectF(362f, 195f, 530f, 267f), 24f, 24f, p)
        fill(0xe8a76a)
        c.drawRoundRect(RectF(258f, 285f, 708f, 461f), 12f, 12f, p)
        for (i in 0 until 30) {
            fill(if (i % 2 == 0) 0xbe714e else 0xf1bf89)
            c.drawRect(265f + i * 14, 290f, 271f + i * 14, 454f, p)
        }
        circle(487f, 370f, 121f, 0x243637)
        circle(487f, 370f, 100f, 0x9aafa8)
        circle(487f, 370f, 86f, 0x3c5a60)
        circle(487f, 370f, 62f, 0x1c3039)
        circle(462f, 345f, 23f, 0x99c4b9)
        circle(515f, 394f, 13f, 0x597f86)
        fill(0xf7e6c9)
        c.drawRoundRect(RectF(594f, 245f, 678f, 275f), 7f, 7f, p)
        return b
    }
}
