package ci.tia.lecteurvideo

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

object Vault {

    fun dir(c: Context): File {
        val d = File(c.filesDir, "vault")
        d.mkdirs()
        return d
    }

    fun hasCode(c: Context): Boolean = Prefs.sp(c).contains("vault_hash")

    private fun hash(code: String, salt: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest((salt + code).toByteArray())
            .joinToString("") { String.format("%02x", it) }

    fun setCode(c: Context, code: String) {
        val salt = UUID.randomUUID().toString()
        Prefs.sp(c).edit()
            .putString("vault_salt", salt)
            .putString("vault_hash", hash(code, salt))
            .apply()
    }

    fun check(c: Context, code: String): Boolean {
        val sp = Prefs.sp(c)
        val salt = sp.getString("vault_salt", "") ?: ""
        return hash(code, salt) == sp.getString("vault_hash", null)
    }

    fun importVideo(c: Context, item: VideoItem) {
        var target = File(dir(c), item.name)
        if (target.exists()) target = File(dir(c), System.currentTimeMillis().toString() + "_" + item.name)
        val input = c.contentResolver.openInputStream(item.uri) ?: throw IOException("lecture impossible")
        try {
            input.use { i -> target.outputStream().use { o -> i.copyTo(o) } }
        } catch (e: Exception) {
            target.delete()
            throw e
        }
    }

    fun list(c: Context): List<VideoItem> {
        val files = dir(c).listFiles() ?: return emptyList()
        return files.filter { it.isFile }
            .sortedByDescending { it.lastModified() }
            .map { VideoItem(it.name.hashCode().toLong(), Uri.fromFile(it), it.name, "Coffre", 0L, it.length()) }
    }

    fun delete(item: VideoItem) {
        val p = item.uri.path ?: return
        File(p).delete()
    }

    fun restore(c: Context, item: VideoItem) {
        val p = item.uri.path ?: throw IOException("chemin invalide")
        val f = File(p)
        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(f.extension.lowercase()) ?: "video/mp4"
        val v = ContentValues()
        v.put(MediaStore.Video.Media.DISPLAY_NAME, f.name)
        v.put(MediaStore.Video.Media.MIME_TYPE, mime)
        v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/TIA")
        v.put(MediaStore.Video.Media.IS_PENDING, 1)
        val resolver = c.contentResolver
        val dest = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v) ?: throw IOException("insertion impossible")
        val out = resolver.openOutputStream(dest) ?: throw IOException("écriture impossible")
        out.use { o -> f.inputStream().use { i -> i.copyTo(o) } }
        val done = ContentValues()
        done.put(MediaStore.Video.Media.IS_PENDING, 0)
        resolver.update(dest, done, null, null)
        f.delete()
    }
}
