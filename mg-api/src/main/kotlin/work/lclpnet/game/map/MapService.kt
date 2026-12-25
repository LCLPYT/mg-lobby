package work.lclpnet.game.map

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlNode
import com.charleskorn.kaml.decodeFromStream
import kotlinx.coroutines.*
import kotlinx.coroutines.future.future
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import org.apache.tika.Tika
import org.slf4j.Logger
import work.lclpnet.gaco.asset.AssetFetchResult
import work.lclpnet.gaco.asset.AssetListingResult
import work.lclpnet.gaco.asset.AssetService
import work.lclpnet.gaco.asset.internal.format.toKotlin
import work.lclpnet.game.util.deleteRecursivelyIfExists
import work.lclpnet.game.util.io.extractTar
import work.lclpnet.game.util.io.extractZip
import work.lclpnet.game.util.io.unwrapSingleDir
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import java.util.zip.GZIPInputStream
import kotlin.io.path.createDirectories
import kotlin.io.path.moveTo

class MapService(
    private val assetService: AssetService,
    private val logger: Logger,
) : AutoCloseable {

    private val javaScopeDelegate = lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    private val javaScope by javaScopeDelegate
    private val closed = AtomicBoolean(false)

    suspend fun fetchMap(assetId: String): FetchMapResult {
        (val data, val asset) = when (val res = assetService.get(assetId, "map.yml")) {
            is AssetFetchResult.Success -> res

            else -> {
                logger.error("Failed to fetch map.json for {}: {}", assetId, res)
                return FetchMapResult.AssetFetchProblem(res)
            }
        }

        val yml = try {
            data.use {
                withContext(Dispatchers.IO) {
                    Yaml.default.decodeFromStream<YamlNode>(it)
                }
            }
        } catch (err: IOException) {
            logger.error("Failed to parse map.yml for asset {}", assetId, err)
            return FetchMapResult.ParseError(err)
        }

        val properties = (yml.toKotlin() as? Map<*, *>)?.mapKeys { it.key.toString() } ?: mapOf()

        return FetchMapResult.Success(GameMap(asset, properties))
    }

    /**
     * Fetches a map that was discovered using [listMaps].
     * The listing properties of [ref] are merged shallow into the properties of the fetched map.
     * Properties defined in `map.yml` take precedence.
     */
    suspend fun fetchMap(ref: GameMapRef): FetchMapResult = when (val res = fetchMap(ref.id)) {
        is FetchMapResult.Success -> FetchMapResult.Success(
            res.map.copy(properties = ref.properties + res.map.properties)
        )

        else -> res
    }

    /**
     * Fetches the world save of [map] and extracts it into [targetDir].
     * If [targetDir] already exists, it will be deleted first.
     * The archive may either contain the level files directly in its root, or have exactly one wrapper directory
     * containing them, in which case the contents of that directory are extracted into [targetDir].
     * @param map The map to fetch the world save file of. The `source` property needs to be defined.
     * @param targetDir A path to the target directory, where to extract the contents of the wrapper directory from the archive to.
     * E.g. `lobby/` to extract the save-files of [map] into the `lobby/` dir.
     */
    suspend fun pullMap(map: GameMap, targetDir: Path): PullMapResult {
        val sourceFile = map.source ?: return PullMapResult.SourceUndefined

        try {
            extractWorld(targetDir) {
                when (val res = assetService.get(map.asset, sourceFile)) {
                    is AssetFetchResult.Success -> res.data

                    else -> {
                        logger.error("Failed to fetch map archive file {} for asset {}: {}", sourceFile, map.asset, res)
                        return PullMapResult.AssetFetchProblem(res)
                    }
                }
            }
        } catch (err: IOException) {
            logger.error("Failed to extract map archive file of map {} to {}", map.id, targetDir, err)
            return PullMapResult.IOProblem(err)
        }

        return PullMapResult.Success
    }

    suspend fun listMaps(assetId: String): ListMapsResult {
        val listing = when (val res = assetService.getListing(assetId)) {
            is AssetListingResult.Success -> res.listing

            else -> return ListMapsResult.AssetFetchProblem(res)
        }

        val refs = listing.items.map {
            GameMapRef(it.item.asset, it.item.properties)
        }

        return ListMapsResult.Success(refs)
    }

    fun fetchMapAsync(assetId: String): CompletableFuture<FetchMapResult> = javaScope.future {
        fetchMap(assetId)
    }

    fun fetchMapAsync(ref: GameMapRef): CompletableFuture<FetchMapResult> = javaScope.future {
        fetchMap(ref)
    }

    fun pullMapAsync(map: GameMap, targetDir: Path): CompletableFuture<PullMapResult> = javaScope.future {
        pullMap(map, targetDir)
    }

    fun listMapsAsync(assetId: String): CompletableFuture<ListMapsResult> = javaScope.future {
        listMaps(assetId)
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return

        if (javaScopeDelegate.isInitialized()) {
            javaScope.cancel()
        }
    }
}

@Throws(IOException::class)
suspend inline fun extractWorld(targetDir: Path, inputProvider: () -> InputStream) {
    val mime = inputProvider().use { detectMime(it) }

    inputProvider().use { input ->
        withContext(Dispatchers.IO) {
            val target = targetDir.toAbsolutePath().normalize()
            val parent = target.parent.also { it.createDirectories() }

            // sibling of target, so that it resides on the same file system and the final move is a rename
            val staging = Files.createTempDirectory(parent, ".${target.fileName}-")

            try {
                when (mime) {
                    "application/zip" -> extractZip(input, staging)
                    "application/x-tar", "application/x-gtar" -> extractTar(input, staging)
                    "application/gzip" -> extractTar(GZIPInputStream(input), staging)
                    "application/x-xz" -> extractTar(XZCompressorInputStream(input), staging)
                    "application/zstd" -> extractTar(ZstdCompressorInputStream(input), staging)
                    else -> throw IOException("Unsupported archive type: $mime")
                }

                val root = unwrapSingleDir(staging)

                target.deleteRecursivelyIfExists()

                root.moveTo(target, StandardCopyOption.ATOMIC_MOVE)
            } finally {
                staging.deleteRecursivelyIfExists()
            }
        }
    }
}

suspend fun detectMime(input: InputStream): String = withContext(Dispatchers.IO) {
    Tika().detect(input)
}

sealed interface FetchMapResult {
    data class Success(val map: GameMap) : FetchMapResult

    data class AssetFetchProblem(val reason: AssetFetchResult) : FetchMapResult

    data class ParseError(val error: Throwable) : FetchMapResult
}

sealed interface PullMapResult {
    data object Success : PullMapResult

    data object SourceUndefined : PullMapResult

    data class AssetFetchProblem(val reason: AssetFetchResult) : PullMapResult

    data class IOProblem(val err: IOException) : PullMapResult
}

sealed interface ListMapsResult {
    data class Success(val list: List<GameMapRef>) : ListMapsResult

    data class AssetFetchProblem(val reason: AssetListingResult) : ListMapsResult
}