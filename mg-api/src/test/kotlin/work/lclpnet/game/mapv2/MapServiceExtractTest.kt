package work.lclpnet.game.mapv2

import kotlinx.coroutines.runBlocking
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import org.slf4j.LoggerFactory
import work.lclpnet.gaco.asset.AssetService
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.io.path.*

class MapServiceExtractTest {

    @TempDir
    lateinit var tmp: Path

    private val service = MapService(mock(AssetService::class.java), LoggerFactory.getLogger("test"))

    private fun tar(vararg entries: Pair<String, String?>): ByteArray {
        val out = ByteArrayOutputStream()

        TarArchiveOutputStream(out).use { tar ->
            for ([name, content] in entries) {
                val entry = TarArchiveEntry(name)
                val bytes = content?.toByteArray()

                if (bytes != null) entry.size = bytes.size.toLong()

                tar.putArchiveEntry(entry)
                bytes?.let(tar::write)
                tar.closeArchiveEntry()
            }
        }

        return out.toByteArray()
    }

    private fun zip(vararg entries: Pair<String, String?>): ByteArray {
        val out = ByteArrayOutputStream()

        ZipOutputStream(out).use { zip ->
            for ([name, content] in entries) {
                zip.putNextEntry(ZipEntry(name))
                content?.toByteArray()?.let(zip::write)
                zip.closeEntry()
            }
        }

        return out.toByteArray()
    }

    private fun extract(bytes: ByteArray, target: Path) = runBlocking {
        service.extractWorld(target) { ByteArrayInputStream(bytes) }
    }

    private fun assertWorld(target: Path) {
        assertEquals("level", target.resolve("level.dat").readText())
        assertEquals("region", target.resolve("region/r.0.0.mca").readText())
        assertEquals(setOf("level.dat", "region"), target.listDirectoryEntries().map { it.name }.toSet())
        // no staging directories left behind
        assertEquals(listOf(target.name), target.parent.listDirectoryEntries().map { it.name })
    }

    @Test
    fun tarWithWrapperDir() {
        val target = tmp.resolve("world")
        extract(tar("w/" to null, "w/level.dat" to "level", "w/region/" to null, "w/region/r.0.0.mca" to "region"), target)
        assertWorld(target)
    }

    @Test
    fun tarWithWrapperDirWithoutDirEntries() {
        val target = tmp.resolve("world")
        extract(tar("./w/level.dat" to "level", "./w/region/r.0.0.mca" to "region"), target)
        assertWorld(target)
    }

    @Test
    fun tarFlat() {
        val target = tmp.resolve("world")
        extract(tar("level.dat" to "level", "region/r.0.0.mca" to "region"), target)
        assertWorld(target)
    }

    @Test
    fun zipWithWrapperDirAndMacJunk() {
        val target = tmp.resolve("world")
        extract(zip("w/level.dat" to "level", "w/region/r.0.0.mca" to "region", "__MACOSX/w/._level.dat" to "x"), target)
        assertWorld(target)
    }

    @Test
    fun zipFlat() {
        val target = tmp.resolve("world")
        extract(zip("level.dat" to "level", "region/r.0.0.mca" to "region"), target)
        assertWorld(target)
    }

    @Test
    fun replacesExistingTarget() {
        val target = tmp.resolve("world").createDirectories()
        target.resolve("stale.txt").writeText("old")

        extract(tar("w/level.dat" to "level", "w/region/r.0.0.mca" to "region"), target)
        assertWorld(target)
    }

    @Test
    fun rejectsZipSlipAndKeepsTarget() {
        val target = tmp.resolve("world").createDirectories()
        target.resolve("keep.txt").writeText("keep")

        assertThrows(IOException::class.java) {
            extract(tar("w/level.dat" to "level", "../../evil.txt" to "evil"), target)
        }

        assertEquals("keep", target.resolve("keep.txt").readText())
        assertFalse(tmp.parent.resolve("evil.txt").exists())
        assertEquals(listOf("world"), tmp.listDirectoryEntries().map { it.name })
    }
}
