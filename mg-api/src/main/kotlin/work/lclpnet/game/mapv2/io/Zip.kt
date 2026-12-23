package work.lclpnet.game.mapv2.io

import work.lclpnet.game.GameApiInit
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists
import kotlin.io.path.isDirectory

fun extractZip(input: InputStream, targetPath: Path) {
    // download zip file to tmp file
    val tmp = Files.createTempFile(GameApiInit.MOD_ID, ".zip")

    Files.copy(input, tmp)

    extractZip(tmp, targetPath)
}

fun extractZip(zipPath: Path, targetPath: Path) {
    if (!targetPath.isDirectory()) {
        targetPath.createDirectories()
    }

    ZipFile(zipPath.toFile()).use { zip ->
        val iterator: Iterator<ZipEntry> = zip.entries().asIterator()

        while (iterator.hasNext()) {
            val entry = iterator.next()

            val dst: Path = targetPath.resolve(entry.getName())

            if (entry.isDirectory) {
                if (!dst.exists()) {
                    dst.createDirectories()
                }
            } else {
                dst.createParentDirectories()

                zip.getInputStream(entry).use {
                    Files.copy(it, dst)
                }
            }
        }
    }
}