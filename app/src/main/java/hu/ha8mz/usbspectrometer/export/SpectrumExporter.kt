package hu.ha8mz.usbspectrometer.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream

/** Result of saving a spectrum: where the files went and whether they can be shared. */
data class ExportResult(val pngUri: Uri, val csvUri: Uri, val shareable: Boolean, val location: String)

/**
 * Saves the PNG to Pictures/USB Spectrometer and the CSV to Download/USB Spectrometer through
 * MediaStore (no storage permission needed). On Android 9, where MediaStore has no relative
 * paths, the files go to the app's own external folder instead.
 */
class SpectrumExporter(private val context: Context) {

    private val renderer = SpectrumImageRenderer(context)

    suspend fun export(snapshot: ExportSnapshot): ExportResult {
        val bitmap = withContext(Dispatchers.Default) { renderer.render(snapshot) }
        val csv = withContext(Dispatchers.Default) { CsvWriter.build(snapshot) }
        return withContext(Dispatchers.IO) {
            try {
                val name = snapshot.baseFileName
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val png = insert(
                        MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                        "$name.png", "image/png", "${Environment.DIRECTORY_PICTURES}/$FOLDER",
                    ) { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    val csvUri = insert(
                        MediaStore.Downloads.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                        "$name.csv", "text/csv", "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER",
                    ) { it.write(csv.toByteArray()) }
                    ExportResult(png, csvUri, shareable = true, location = "Pictures/$FOLDER, Download/$FOLDER")
                } else {
                    val dir = File(context.getExternalFilesDir(null), FOLDER).apply { mkdirs() }
                    val pngFile = File(dir, "$name.png")
                    pngFile.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    val csvFile = File(dir, "$name.csv")
                    csvFile.writeText(csv)
                    ExportResult(Uri.fromFile(pngFile), Uri.fromFile(csvFile), shareable = false, location = dir.absolutePath)
                }
            } finally {
                bitmap.recycle()
            }
        }
    }

    private fun insert(
        collection: Uri,
        displayName: String,
        mimeType: String,
        relativePath: String,
        write: (OutputStream) -> Unit,
    ): Uri {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, displayName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("Could not create $displayName")
        try {
            resolver.openOutputStream(uri)?.use(write) ?: error("Could not open $displayName")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    private companion object {
        const val FOLDER = "USB Spectrometer"
    }
}
