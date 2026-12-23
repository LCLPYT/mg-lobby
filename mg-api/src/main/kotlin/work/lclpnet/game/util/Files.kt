package work.lclpnet.game.util

import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.deleteExisting
import kotlin.io.path.exists
import kotlin.io.path.isDirectory

@Throws(IOException::class)
fun Path.deleteRecursivelyIfExists() {
    if (!exists()) return

    if (!isDirectory()) {
        deleteExisting()
        return
    }

    Files.walk(this).use { files ->
        files
            .sorted(Comparator.reverseOrder())
            .forEach {
                it.deleteExisting()
            }
    }
}
