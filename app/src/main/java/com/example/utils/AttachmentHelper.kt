package com.example.utils

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Base64
import androidx.core.content.FileProvider
import com.example.model.AttachmentItem
import java.io.File
import java.io.FileInputStream
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object AttachmentHelper {
  fun createCameraTempUri(context: Context): Uri {
    val dir = File(context.cacheDir, "camera").apply { mkdirs() }
    val file = File(dir, "bee_cam_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
  }

  suspend fun readAttachment(
    context: Context,
    uri: Uri,
    defaultName: String,
  ): AttachmentItem =
    withContext(Dispatchers.IO) {
      var name = defaultName
      runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0 && cursor.moveToFirst()) {
            name = cursor.getString(idx) ?: defaultName
          }
        }
      }
      val mimeType = context.contentResolver.getType(uri) ?: "application/octet-stream"
      val bytes =
        runCatching {
          context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        }.getOrNull() ?: ByteArray(0)

      val base64 =
        if (bytes.isNotEmpty()) {
          "data:$mimeType;base64," + Base64.encodeToString(bytes, Base64.NO_WRAP)
        } else {
          ""
        }

      AttachmentItem(
        uriString = uri.toString(),
        displayName = name,
        mimeType = mimeType,
        base64Payload = base64,
        isImage = mimeType.startsWith("image/"),
        isVideo = mimeType.startsWith("video/"),
      )
    }

  suspend fun saveMediaToGallery(
    context: Context,
    mediaPathOrUrl: String,
  ): Result<String> =
    withContext(Dispatchers.IO) {
      runCatching {
        val bytes =
          if (mediaPathOrUrl.startsWith("/")) {
            FileInputStream(File(mediaPathOrUrl)).use { it.readBytes() }
          } else {
            URL(mediaPathOrUrl).openStream().use { it.readBytes() }
          }

        val fileName = "BeeAi_${System.currentTimeMillis()}.png"
        val values =
          ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
              put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/BeeAi")
            }
          }
        val uri =
          context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: error("Unable to create gallery entry")
        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        "Saved to Pictures/BeeAi/$fileName"
      }
    }
}
