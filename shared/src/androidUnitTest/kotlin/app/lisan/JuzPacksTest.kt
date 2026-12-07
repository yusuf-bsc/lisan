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
