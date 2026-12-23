package work.lclpnet.game.mapv2.io

import java.io.IOException
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

/**
 * Resolves the archive entry [name] against [targetPath].
 * @throws IOException If the entry would be extracted outside of [targetPath] (zip-slip).
 */
internal fun resolveEntry(targetPath: Path, name: String): Path {
    val root = targetPath.toAbsolutePath().normalize()
    val dst = root.resolve(name).normalize()

    if (!dst.startsWith(root)) {
        throw IOException("Archive entry is outside of the target directory: $name")
    }

    return dst
}

private val IGNORED_ROOT_ENTRIES = setOf("__MACOSX", ".DS_Store")

/**
 * If [dir] contains exactly one directory (ignoring OS-specific junk files), returns that directory.
 * Otherwise, returns [dir] itself.
 */
fun unwrapSingleDir(dir: Path): Path {
    val children = dir.listDirectoryEntries().filterNot { it.name in IGNORED_ROOT_ENTRIES }

    return children.singleOrNull()?.takeIf { it.isDirectory() } ?: dir
}
