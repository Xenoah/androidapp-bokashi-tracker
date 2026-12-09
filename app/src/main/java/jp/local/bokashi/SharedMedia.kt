package jp.local.bokashi

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.CancellationSignal
import android.os.Process
import java.io.File
import java.util.UUID

/** The sender's temporary read grant may expire before a background edit is reopened. */
internal object SharedMedia {
    data class Input(val uri: Uri, val declaredType: String?)

    data class Copy(val uri: Uri, val video: Boolean, val photoSignature: String?)

    class InputError(message: String) : IllegalArgumentException(message)

    private inline fun checkInput(condition: Boolean, message: () -> String) {
        if (!condition) throw InputError(message())
    }

    fun errorMessage(e: Exception): String =
        when (e) {
            is InputError -> requireNotNull(e.message)
            is SecurityException -> "共有ファイルを読み取る許可がありません。元のアプリからもう一度共有してください。"
            is java.io.IOException -> "共有ファイルを読み込めません。元のアプリからもう一度共有してください。"
            else -> "この素材を読み込めません。写真か動画を1件選んでください。"
        }

    @Suppress("DEPRECATION")
    fun input(intent: Intent): Input {
        checkInput(intent.action == Intent.ACTION_SEND) { "写真か動画を1件ずつ共有してください。" }
        val clip = intent.clipData
        checkInput(clip == null || clip.itemCount == 1) { "写真か動画を1件ずつ共有してください。" }
        val stream = intent.getParcelableExtra<android.os.Parcelable>(Intent.EXTRA_STREAM)
        checkInput(stream == null || stream is Uri) { "共有された素材を読み取れません。" }
        val item = clip?.getItemAt(0)?.uri
        checkInput(stream == null || item == null || stream == item) { "写真か動画を1件ずつ共有してください。" }
        val uri = (stream as? Uri) ?: item
        checkInput(uri?.scheme == "content" && !uri.authority.isNullOrBlank()) {
            "この共有形式には対応していません。写真か動画のファイルを選んでください。"
        }
        checkInput(intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0) {
            "読み取りが許可されていません。元のアプリからもう一度共有してください。"
        }
        return Input(requireNotNull(uri), intent.type)
    }

    private fun directory(context: Context) = File(context.noBackupFilesDir, "shared-media")

    fun matches(context: Context, id: UUID, uri: Uri?): Boolean =
        uri == Uri.fromFile(File(directory(context), id.toString()))

    fun removeIfUnused(context: Context, uri: Uri?) {
        if (uri?.scheme != "file") return
        val file = uri.path?.let(::File) ?: return
        if (file.parentFile != directory(context)) return
        if (PhotoStore(context).request()?.uri == uri || VideoStore(context).project()?.uri == uri)
            return
        file.delete()
    }

    fun removeInterrupted(context: Context, id: UUID) {
        File(directory(context), "$id.part").delete()
        removeIfUnused(context, Uri.fromFile(File(directory(context), id.toString())))
    }

    fun copy(
        context: Context,
        input: Input,
        id: UUID,
        signal: CancellationSignal,
        progress: (Long, Long) -> Unit,
    ): Copy {
        val resolver = context.contentResolver
        checkInput(
            context.checkUriPermission(
                input.uri,
                Process.myPid(),
                Process.myUid(),
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            ) == PackageManager.PERMISSION_GRANTED
        ) {
            "共有ファイルの読み取り許可が切れています。元のアプリからもう一度共有してください。"
        }
        val providerType = resolver.getType(input.uri)?.substringBefore(';')
        val type =
            if (providerType.isNullOrBlank() || providerType == "application/octet-stream")
                input.declaredType
            else providerType
        val video =
            when {
                type?.startsWith("image/") == true -> false
                type?.startsWith("video/") == true -> true
                else -> throw InputError("この形式には対応していません。写真か動画を選んでください。")
            }
        val folder = directory(context)
        checkInput(folder.isDirectory || folder.mkdirs()) { "取り込み用の空き容量を確認してください。" }
        val final = File(folder, id.toString())
        // Only one incoming share owns the copy slot. Keep the current edit in each editor.
        val keep =
            setOf(
                PhotoStore(context).request()?.uri,
                VideoStore(context).project()?.uri,
                Uri.fromFile(final),
            )
        folder.listFiles()?.filter { Uri.fromFile(it) !in keep }?.forEach { it.delete() }
        val partial = File(folder, "$id.part")
        try {
            if (!final.isFile) {
                signal.throwIfCanceled()
                val descriptor =
                    requireNotNull(resolver.openAssetFileDescriptor(input.uri, "r", signal)) {
                        "共有ファイルを開けません。"
                    }
                descriptor.use {
                    val size = descriptor.length
                    val source = descriptor.createInputStream()
                    signal.setOnCancelListener { runCatching { source.close() } }
                    source.use {
                        partial.outputStream().use { out ->
                            val buffer = ByteArray(128 * 1024)
                            var count = 0L
                            var untilSpaceCheck = 0L
                            while (true) {
                                signal.throwIfCanceled()
                                if (untilSpaceCheck <= 0) {
                                    checkInput(folder.usableSpace > 16L * 1024 * 1024) {
                                        "取り込みに必要な空き容量がありません。"
                                    }
                                    untilSpaceCheck = 4L * 1024 * 1024
                                }
                                val n = source.read(buffer)
                                if (n < 0) break
                                out.write(buffer, 0, n)
                                untilSpaceCheck -= n
                                count += n
                                progress(count, size)
                            }
                            out.fd.sync()
                        }
                    }
                }
                checkInput(partial.length() > 0 && partial.renameTo(final)) { "共有ファイルを取り込めませんでした。" }
            }
            val local = Uri.fromFile(final)
            // Check the actual stream before replacing a previously usable project.
            val signature =
                if (video) {
                    Clips.inspect(context, local)
                    null
                } else {
                    val (preview, digest) =
                        Pictures.checkedDecode(
                            context,
                            local,
                            true,
                            null,
                            check = { signal.throwIfCanceled() },
                        )
                    preview.recycle()
                    digest
                }
            signal.throwIfCanceled()
            return Copy(local, video, signature)
        } catch (e: Exception) {
            removeIfUnused(context, Uri.fromFile(final))
            throw e
        } finally {
            signal.setOnCancelListener(null)
            partial.delete()
        }
    }
}
