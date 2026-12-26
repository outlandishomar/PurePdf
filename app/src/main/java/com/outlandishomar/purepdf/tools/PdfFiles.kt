package com.outlandishomar.purepdf.tools

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.outlandishomar.purepdf.PDFViewer
import com.outlandishomar.purepdf.RecentsManager
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.encryption.InvalidPasswordException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume

const val PDF_MIME = "application/pdf"
private const val SAVE_FOLDER = "PurePdf"
private const val FILE_PROVIDER = "com.outlandishomar.purepdf.fileprovider"

/** PDFBox keeps up to 64 MB of a document in memory and the rest in the cache folder. */
internal fun pdfMemory(): MemoryUsageSetting = MemoryUsageSetting.setupMixed(64L * 1024 * 1024)

/**
 * A PDF the user chose, copied into the cache and with any password already removed, so the
 * tools and the page previews read a plain local file.
 */
class SourcePdf(
    val uri: Uri,
    val name: String,
    val sizeBytes: Long,
    val file: File,
    val pageCount: Int,
) {
    /** The name without ".pdf", to build the result's name from. */
    val baseName: String
        get() = name.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { "Document" }
}

/** Where the tools keep their working files; emptied when a tool closes. */
object ToolFiles {
    private fun dir(context: Context): File = File(context.cacheDir, "tools").apply { mkdirs() }

    fun newTemp(context: Context, ext: String): File = File(dir(context), "t_${System.nanoTime()}.$ext")

    fun clear(context: Context) {
        runCatching { dir(context).deleteRecursively() }
    }
}

fun queryNameAndSize(context: Context, uri: Uri): Pair<String, Long> {
    var name: String? = null
    var size = 0L
    if (uri.scheme == "file") {
        val f = File(uri.path ?: "")
        return (f.name.ifBlank { "Document.pdf" }) to f.length()
    }
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (ni >= 0) name = c.getString(ni)
                val si = c.getColumnIndex(OpenableColumns.SIZE)
                if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
            }
        }
    }
    return (name?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment ?: "Document.pdf") to size
}

fun formatSize(bytes: Long): String = when {
    bytes < 1024L -> "$bytes B"
    bytes < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", bytes / 1024f)
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024f * 1024f))
}

/** Asks for a locked file's password over the tool's screen. */
class PasswordRequest(val fileName: String, val wrong: Boolean, private val reply: (String?) -> Unit) {
    fun answer(password: String?) = reply(password)
}

private sealed interface Unlock {
    class Ok(val file: File, val pages: Int) : Unlock
    object NeedsPassword : Unlock
    object Failed : Unlock
}

/** Opens the PDFs a tool works on, and asks for the password of a locked one. */
class PdfOpener(private val context: Context) {
    var request by mutableStateOf<PasswordRequest?>(null)
        private set

    /** The file ready to work on, or null when it can't be read or the user gave up on its password. */
    suspend fun open(uri: Uri): SourcePdf? {
        val (name, size) = withContext(Dispatchers.IO) { queryNameAndSize(context, uri) }
        val copy = try {
            withContext(Dispatchers.IO) {
                val out = ToolFiles.newTemp(context, "pdf")
                context.contentResolver.openInputStream(uri)?.use { input ->
                    out.outputStream().use { input.copyTo(it) }
                } ?: throw IllegalStateException()
                out
            }
        } catch (e: Exception) {
            toast("Can't read $name")
            return null
        }

        val copiedSize = copy.length()
        var password: String? = null
        while (true) {
            when (val result = withContext(Dispatchers.IO) { unlock(copy, password) }) {
                is Unlock.Ok -> return SourcePdf(uri, name, size.takeIf { it > 0 } ?: copiedSize, result.file, result.pages)
                Unlock.NeedsPassword -> {
                    password = askPassword(name, wrong = password != null)
                    if (password == null) {
                        copy.delete()
                        return null
                    }
                }
                Unlock.Failed -> {
                    copy.delete()
                    toast("Can't open $name")
                    return null
                }
            }
        }
    }

    private suspend fun askPassword(name: String, wrong: Boolean): String? =
        suspendCancellableCoroutine { cont ->
            request = PasswordRequest(name, wrong) { password ->
                request = null
                if (cont.isActive) cont.resume(password)
            }
        }

    private fun unlock(file: File, password: String?): Unlock = try {
        PDDocument.load(file, password ?: "", pdfMemory()).use { doc ->
            when {
                doc.numberOfPages == 0 -> Unlock.Failed
                doc.isEncrypted -> {
                    // work on a copy without the password, so the previews can read it too
                    doc.isAllSecurityToBeRemoved = true
                    val plain = ToolFiles.newTemp(context, "pdf")
                    doc.save(plain)
                    file.delete()
                    Unlock.Ok(plain, doc.numberOfPages)
                }
                else -> Unlock.Ok(file, doc.numberOfPages)
            }
        }
    } catch (e: InvalidPasswordException) {
        Unlock.NeedsPassword
    } catch (e: Throwable) {
        Unlock.Failed
    }

    private suspend fun toast(text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
    }
}

/** A file a tool saved. [shareUri] is the one other apps can open. */
class SavedFile(val uri: Uri, val name: String, val shareUri: Uri, val mime: String)

/** "Downloads/PurePdf", or the folder inside it, as the done screen shows it. */
fun savedFolderLabel(subFolder: String? = null): String =
    if (subFolder == null) "Downloads/$SAVE_FOLDER" else "Downloads/$SAVE_FOLDER/$subFolder"

/**
 * Moves [temp] into Downloads/PurePdf (or a [subFolder] of it) as [fileName], and puts a PDF in
 * Recent. A name that is taken gets a number.
 */
suspend fun saveToDownloads(
    context: Context,
    temp: File,
    fileName: String,
    mime: String = PDF_MIME,
    subFolder: String? = null,
): SavedFile = withContext(Dispatchers.IO) {
    val name = cleanFileName(fileName)
    val folder = if (subFolder == null) SAVE_FOLDER else "$SAVE_FOLDER/${cleanFileName(subFolder)}"
    val saved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$folder")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: throw IllegalStateException("Can't save in Downloads")
        try {
            // "w", not "rwt": some phones leave an empty file with "rwt"
            (resolver.openOutputStream(uri, "w") ?: throw IllegalStateException("Can't save in Downloads")).use { out ->
                temp.inputStream().use { it.copyTo(out) }
            }
        } catch (e: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            throw e
        }
        values.clear()
        values.put(MediaStore.MediaColumns.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        // the system adds a number when the name is taken
        val finalName = queryNameAndSize(context, uri).first
        SavedFile(uri, finalName, uri, mime)
    } else {
        val dir = File(legacyDownloads(context), folder).apply { mkdirs() }
        val dest = uniqueFile(dir, name)
        temp.copyTo(dest)
        MediaScannerConnection.scanFile(context, arrayOf(dest.path), arrayOf(mime), null)
        val share = runCatching { FileProvider.getUriForFile(context, FILE_PROVIDER, dest) }.getOrDefault(Uri.fromFile(dest))
        SavedFile(Uri.fromFile(dest), dest.name, share, mime)
    }
    temp.delete()
    if (mime == PDF_MIME) RecentsManager.saveRecent(context, saved.uri, saved.name)
    saved
}

/** Before Android 10: the public Downloads folder when the app may write there, else its own. */
@Suppress("DEPRECATION")
private fun legacyDownloads(context: Context): File {
    val allowed = ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
        PackageManager.PERMISSION_GRANTED
    if (allowed && Environment.getExternalStorageState() == Environment.MEDIA_MOUNTED) {
        return Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
    }
    return context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir
}

private fun cleanFileName(raw: String): String =
    raw.trim().replace(Regex("""[\\/:*?"<>|]"""), "_").ifBlank { "PurePdf" }

private fun uniqueFile(dir: File, name: String): File {
    var f = File(dir, name)
    val base = name.substringBeforeLast('.')
    val ext = name.substringAfterLast('.', "")
    var i = 1
    while (f.exists()) {
        f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext")
        i++
    }
    return f
}

/** Opens a saved PDF in PurePdf's reader. */
fun openInReader(context: Context, file: SavedFile) {
    val intent = Intent(context, PDFViewer::class.java)
        .setData(file.uri)
        .putExtra("uri", file.uri.toString())
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
    context.startActivity(intent)
}

/** Opens a saved picture in the phone's gallery or viewer. */
fun openInViewer(context: Context, file: SavedFile) {
    val intent = Intent(Intent.ACTION_VIEW)
        .setDataAndType(file.shareUri, file.mime)
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app can open this picture", Toast.LENGTH_SHORT).show()
    }
}

fun shareFiles(context: Context, files: List<SavedFile>) {
    if (files.isEmpty()) return
    val uris = ArrayList(files.map { it.shareUri })
    val mime = files.map { it.mime }.distinct().singleOrNull() ?: "*/*"
    val send = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
    } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
    }
    send.type = mime
    send.clipData = ClipData.newRawUri(null, uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    try {
        context.startActivity(Intent.createChooser(send, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (e: ActivityNotFoundException) {
        Toast.makeText(context, "No app to share with", Toast.LENGTH_SHORT).show()
    }
}
