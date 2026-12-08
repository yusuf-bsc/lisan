package app.lisan

import app.lisan.data.PackList
import app.lisan.platform.JuzPacks
import java.io.File
import java.security.MessageDigest
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.createTempDirectory
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class JuzPacksTest {
    private val dir = createTempDirectory("packs").toFile()

    private fun zip(vararg entries: Pair<String, String>) = File(dir, "juz01.zip.part").also { f ->
        ZipOutputStream(f.outputStream()).use { z -> for ((n, t) in entries) { z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry() } }
    }
    private fun pack(f: File, sha: String? = null) = PackList.Pack(1, "juz01.zip", f.length(),
        sha ?: MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }, 1, 21)

    @Test fun verifiedPackageIsUnpacked() {
        val f = zip("juz01.json" to "{}", "wbw/001_001_001.ogg" to "x")
        JuzPacks.install(f, pack(f), File(dir, "juz"))
        assertEquals("{}", File(dir, "juz/01/juz01.json").readText())
        assertTrue(File(dir, "juz/01/wbw/001_001_001.ogg").exists())
    }

    @Test fun wrongChecksumIsRejectedAndDeleted() {
        val f = zip("juz01.json" to "{}")
        assertFailsWith<IllegalStateException> { JuzPacks.install(f, pack(f, sha = "0".repeat(64)), File(dir, "juz")) }
        assertFalse(f.exists())
        assertFalse(File(dir, "juz/01").exists())
    }

    @Test fun entryOutsideThePackageIsRejected() {
        val f = zip("../evil.txt" to "x")
        assertFailsWith<IllegalStateException> { JuzPacks.install(f, pack(f), File(dir, "juz")) }
        assertFalse(File(dir, "evil.txt").exists())
    }
}

class DownloadsTest {
    private fun pack(j: Int) = PackList.Pack(j, "juz%02d.zip".format(j), 10, "", 1, 2)

    @Test fun oneDownloadPerJuzAndReloadAfterAllEnded() = kotlinx.coroutines.runBlocking {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        var calls = 0
        val dl: suspend (PackList.Pack, (Float) -> Unit) -> Result<Unit> = { _, p -> calls++; p(0.5f); gate.await(); Result.success(Unit) }
        val a = app.lisan.ui.Downloads.start(pack(1), dl)!!
        assertEquals(null, app.lisan.ui.Downloads.start(pack(1), dl)) // second tap while running: ignored
        val b = app.lisan.ui.Downloads.start(pack(2)) { _, _ -> Result.failure(java.io.IOException("ssl=0x7 I/O error")) }!!
        b.join()
        assertEquals(app.lisan.ui.Downloads.Status.Failed("koneksi terputus atau penyimpanan penuh"), app.lisan.ui.Downloads.status.value[2])
        assertFalse(app.lisan.ui.Downloads.takeReload()) // juz 1 still running
        gate.complete(Unit); a.join()
        assertEquals(1, calls)
        assertTrue(app.lisan.ui.Downloads.takeReload())
        assertFalse(app.lisan.ui.Downloads.takeReload()) // once
    }
}
