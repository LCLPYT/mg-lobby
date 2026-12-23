package work.lclpnet.game.mapv2.io

import work.lclpnet.game.GameApiInit
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.zip.ZipFile
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteIfExists

fun extractZip(input: InputStream, targetPath: Path) {
    // zip needs random access, so buffer the stream into a temp file first
    val tmp = Files.createTempFile(GameApiInit.MOD_ID, ".zip")

    try {
        Files.copy(input, tmp, StandardCopyOption.REPLACE_EXISTING)

        extractZip(tmp, targetPath)
    } finally {
        tmp.deleteIfExists()
    }
}

fun extractZip(zipPath: Path, targetPath: Path) {
    targetPath.createDirectories()

    ZipFile(zipPath.toFile()).use { zip ->
        for (entry in zip.entries()) {
            val dst = resolveEntry(targetPath, entry.name)

            if (entry.isDirectory) {
                dst.createDirectories()
            } else {
                dst.createParentDirectories()

                zip.getInputStream(entry).use {
                    Files.copy(it, dst)
                }
            }
        }
    }
}
