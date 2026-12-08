package app.lisan.platform

import android.content.Context
import app.lisan.data.PackList
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/**
 * Downloaded juz packages in files/juz/NN/ (docs/ADR/0016). The only network code in the app: a package download the
 * user started, from the release in files/packs.json (the network security config trusts only GitHub's hosts).
 * Nothing is sent; murojaah itself stays offline.
 */
object JuzPacks {
    private fun root(c: Context) = File(c.filesDir, "juz")

    /** Installed package folders, ascending juz. */
    fun installed(c: Context): List<File> =
        root(c).listFiles { f -> File(f, "juz${f.name}.json").exists() }.orEmpty().sortedBy { it.name }

    fun juz(c: Context): Set<Int> = installed(c).mapNotNull { it.name.toIntOrNull() }.toSet()
    fun texts(c: Context, name: (File) -> File) = installed(c).map { name(it) }.filter { it.exists() }.map { it.readText() }
    fun wordAudio(c: Context, key: String) = installed(c).firstNotNullOfOrNull { File(it, "wbw/$key.ogg").takeIf(File::exists) }
    fun pageFont(c: Context, page: Int) = installed(c).firstNotNullOfOrNull { File(it, "font/p$page.ttf").takeIf(File::exists) }

    /**
     * Downloads [p] from [base] into a .part file (an interrupted download resumes there), checks size and SHA-256,
     * then unpacks it. Blocking: call off the main thread. Throws with a short reason on failure.
     */
    fun download(c: Context, base: String, p: PackList.Pack, onProgress: (Float) -> Unit) {
        require(base.startsWith("https://")) { "alamat paket tidak valid" }
        val part = File(c.filesDir, "packs/${p.file}.part").apply { parentFile?.mkdirs() }
        if (part.length() > p.size) part.delete()
        // mobile connections drop mid-file: resume from the .part on our own, give up after RETRIES drops in a row
        // without new bytes (2, 4, 6 ... s apart)
        var fails = 0
        while (part.length() < p.size) {
            val have = part.length()
            try { fetch(base, p, part, onProgress) } catch (e: IOException) {
                if (part.length() > have) fails = 0
                if (++fails >= RETRIES) throw e
                Thread.sleep(2_000L * fails)
            }
        }
        install(part, p, root(c))
    }

    private fun fetch(base: String, p: PackList.Pack, part: File, onProgress: (Float) -> Unit) {
        val have = part.length()
        val conn = (URL(base.trimEnd('/') + "/" + p.file).openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = true; connectTimeout = 15_000; readTimeout = 30_000
            if (have > 0) setRequestProperty("Range", "bytes=$have-")
        }
        try {
            val code = conn.responseCode
            if (code >= 500 || code == 429) throw IOException("server menjawab $code") // busy: try again
            val resumed = have > 0 && code == 206
            check(code == 200 || resumed) { "server menjawab $code" }
            var done = if (resumed) have else 0L
            FileOutputStream(part, resumed).use { out ->
                conn.inputStream.use { inp ->
                    val buf = ByteArray(1 shl 16)
                    while (done < p.size) {
                        val n = inp.read(buf); if (n < 0) break
                        out.write(buf, 0, n); done += n
                        onProgress(done.toFloat() / p.size)
                    }
                }
            }
            if (done < p.size) throw IOException("koneksi terputus") // closed early: resume
        } finally { conn.disconnect() }
    }

    private const val RETRIES = 5

    /** Checks size and SHA-256 of a downloaded [part], then unpacks it into [root]/NN (a bad file is deleted). */
    internal fun install(part: File, p: PackList.Pack, root: File) {
        check(part.length() == p.size) { "unduhan belum lengkap, coba lagi" }
        val sha = MessageDigest.getInstance("SHA-256").let { md ->
            part.inputStream().use { i -> val b = ByteArray(1 shl 16); while (true) { val n = i.read(b); if (n < 0) break; md.update(b, 0, n) } }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        if (sha != p.sha256) { part.delete(); error("checksum tidak cocok, unduh ulang") }
        val dst = File(root, "%02d".format(p.juz)); val tmp = File(root, "%02d.tmp".format(p.juz))
        tmp.deleteRecursively(); tmp.mkdirs()
        ZipInputStream(part.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val f = File(tmp, e.name)
                check(f.canonicalPath.startsWith(tmp.canonicalPath + File.separator)) { "isi paket tidak valid" } // zip slip
                if (e.isDirectory) f.mkdirs() else { f.parentFile?.mkdirs(); f.outputStream().use { z.copyTo(it) } }
            }
        }
        dst.deleteRecursively()
        check(tmp.renameTo(dst)) { "gagal memasang paket" }
        part.delete()
    }
}
