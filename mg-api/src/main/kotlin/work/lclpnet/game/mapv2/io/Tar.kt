package work.lclpnet.game.mapv2.io

import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories

fun extractTar(input: InputStream, targetPath: Path) {
    targetPath.createDirectories()

    TarArchiveInputStream(input).use { tar ->
        while (true) {
            val entry = tar.nextEntry ?: break

            // links are not supported, skip them
            if (entry.isSymbolicLink || entry.isLink) continue

            val dst = resolveEntry(targetPath, entry.name)

            if (entry.isDirectory) {
                dst.createDirectories()
            } else if (entry.isFile) {
                dst.createParentDirectories()

                Files.copy(tar, dst)
            }
        }
    }
}
