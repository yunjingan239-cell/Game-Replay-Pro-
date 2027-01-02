package com.example.util

import android.content.ClipData
import android.content.ContentValues
import android.content.Intent
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.core.content.FileProvider
import com.example.data.local.ReplayClip
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Utility for exporting recorded game highlight videos directly to the system gallery / photo album.
 */
object MediaExportHelper {

    private const val TAG = "MediaExportHelper"

    suspend fun shareVideos(context: Context, clips: List<ReplayClip>) {
        if (clips.isEmpty()) return
        try {
            val intent = withContext(Dispatchers.IO) {
                val uris = ArrayList<Uri>(clips.size)
                for (clip in clips) {
                    val file = File(clip.filePath)
                    check(file.isFile && file.length() > 0L)
                    uris += FileProvider.getUriForFile(context, "${context.packageName}.provider", file)
                }
                val multiple = uris.size > 1
                Intent(if (multiple) Intent.ACTION_SEND_MULTIPLE else Intent.ACTION_SEND).apply {
                    type = "video/mp4"
                    if (multiple) putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                    else putExtra(Intent.EXTRA_STREAM, uris.first())
                    clipData = ClipData("游戏回录", arrayOf("video/mp4"), ClipData.Item(uris.first())).also { data ->
                        for (i in 1 until uris.size) data.addItem(ClipData.Item(uris[i]))
                    }
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            context.startActivity(Intent.createChooser(intent, "分享游戏回录"))
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Toast.makeText(context, "无法分享，请检查所选视频是否可用", Toast.LENGTH_SHORT).show()
        }
    }

    /**
     * Saves an MP4 video file to the system gallery under "Movies/GameReplay".
     * Works on Android 10+ using Scoped Storage (no write permission required)
     * and triggers system media scanner so it immediately appears in the Photos/Gallery app.
     */
    fun saveVideoToGallery(
        context: Context,
        videoFile: File,
        title: String? = null
    ): Result<Uri> {
        if (!videoFile.exists() || videoFile.length() == 0L) {
            return Result.failure(IllegalStateException("视频文件不存在或为空"))
        }

        val clipTitle = title?.substringAfterLast('/')?.replace('\\', '_')?.takeIf { it.isNotBlank() }
            ?: videoFile.nameWithoutExtension
        val fileName = if (clipTitle.endsWith(".mp4", ignoreCase = true)) clipTitle else "$clipTitle.mp4"

        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val contentValues = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                    put(MediaStore.Video.Media.TITLE, clipTitle)
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/GameReplay")
                    put(MediaStore.Video.Media.DATE_ADDED, System.currentTimeMillis() / 1000)
                    put(MediaStore.Video.Media.DATE_MODIFIED, System.currentTimeMillis() / 1000)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }

                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, contentValues)
                    ?: return Result.failure(IllegalStateException("无法创建媒体相册条目"))

                try {
                    val stream = checkNotNull(resolver.openOutputStream(uri)) { "无法写入相册" }
                    stream.use { output ->
                        FileInputStream(videoFile).use { input -> input.copyTo(output) }
                    }
                    contentValues.clear()
                    contentValues.put(MediaStore.Video.Media.IS_PENDING, 0)
                    check(resolver.update(uri, contentValues, null, null) > 0) { "无法完成相册保存" }
                } catch (error: Exception) {
                    // Only the unpublished entry created for this one export belongs to us.
                    runCatching { resolver.delete(uri, null, null) }
                    throw error
                }

                Log.i(TAG, "Video successfully saved to system gallery via MediaStore: $uri")
                Result.success(uri)
            } else {
                // Legacy devices (API < 29)
                val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
                val targetDir = File(moviesDir, "GameReplay").apply { mkdirs() }
                var targetFile = File(targetDir, fileName)
                var index = 1
                while (!targetFile.createNewFile()) {
                    targetFile = File(targetDir, "${fileName.dropLast(4)} (${index++}).mp4")
                }

                FileInputStream(videoFile).use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                }

                var resultUri: Uri? = null
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(targetFile.absolutePath),
                    arrayOf("video/mp4")
                ) { _, uri ->
                    resultUri = uri
                }

                Result.success(resultUri ?: Uri.fromFile(targetFile))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save video to gallery", e)
            Result.failure(e)
        }
    }
}
