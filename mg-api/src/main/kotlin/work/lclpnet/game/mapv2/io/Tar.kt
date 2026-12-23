package work.lclpnet.game.mapv2.io

import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createParentDirectories
import kotlin.io.path.exists

fun extractTar(input: InputStream, targetPath: Path) {
    TarArchiveInputStream(input).use { tar ->
        var entry: TarArchiveEntry?

        while ((tar.nextEntry.also { entry = it }) != null) {
            val dst: Path = targetPath.resolve(entry!!.name)

            if (entry.isDirectory()) {
                if (!dst.exists()) {
                    dst.createDirectories()
                }
            } else {
                dst.createParentDirectories()

                Files.copy(tar, dst)
            }
        }
    }
}