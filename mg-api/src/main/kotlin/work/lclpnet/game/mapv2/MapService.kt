package work.lclpnet.game.mapv2

import com.charleskorn.kaml.Yaml
import com.charleskorn.kaml.YamlNode
import com.charleskorn.kaml.decodeFromStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.apache.commons.compress.compressors.xz.XZCompressorInputStream
import org.apache.commons.compress.compressors.zstandard.ZstdCompressorInputStream
import org.apache.tika.Tika
import org.slf4j.Logger
import work.lclpnet.gaco.asset.AssetFetchResult
import work.lclpnet.gaco.asset.AssetService
import work.lclpnet.gaco.asset.internal.format.toKotlin
import work.lclpnet.game.mapv2.io.extractTar
import work.lclpnet.game.mapv2.io.extractZip
import java.io.IOException
import java.io.InputStream
import java.nio.file.Path
import java.util.zip.GZIPInputStream

class MapService(
    val assetService: AssetService,
    val logger: Logger,
) {

    suspend fun fetchMap(assetId: String): FetchMapResult {
        // TODO AssetFetchResult.Success should return an AssetDescriptor by itself instead
        (val data, val version, val repoId) = when (val res = assetService.get(assetId, "map.yml")) {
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

        val assetDescriptor = AssetDescriptor(id = assetId, version = version, repoId = repoId)

        val properties = (yml.toKotlin() as? Map<*, *>)?.mapKeys { it.toString() } ?: mapOf()

        return FetchMapResult.Success(GameMap(assetDescriptor, properties))
    }

    /**
     * Fetches the world save of [map] and extracts it into [targetDir].
     * If [targetDir] already exists, it will be deleted first.
     * The archive file should ideally have exactly one wrapper directory containing the level files in the archive root.
     * @param map The map to fetch the world save file of. The `source` property needs to be defined.
     * @param targetDir A path to the target directory, where to extract the contents of the wrapper directory from the archive to.
     * E.g. `lobby/` to extract the save-files of [map] into the `lobby/` dir.
     */
    suspend fun pullMap(map: GameMap, targetDir: Path) : PullMapResult {
        val sourceFile = map.source ?: return PullMapResult.SourceUndefined

        try {
            extractWorld(targetDir) {
                // TODO asset service should probably support the AssetDescriptor as input argument
                when (val res = assetService.get(map.asset.id, sourceFile)) {
                    is AssetFetchResult.Success -> res.data

                    else -> {
                        logger.error("Failed to fetch map archive file {} for asset {}: {}", sourceFile, map.asset.id, res)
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

    suspend inline fun extractWorld(targetDir: Path, inputProvider: () -> InputStream) {
        val initial = inputProvider()

        [val input, val mime] = if (initial.markSupported()) {
            initial to detectMime(initial)
        } else {
            val mime = initial.use { detectMime(it) }

            inputProvider() to mime
        }

        input.use {
            withContext(Dispatchers.IO) {
                when (mime) {
                    "application/zip" -> extractZip(input, targetDir)
                    "application/x-tar", "application/x-gtar" -> extractTar(input, targetDir)
                    "application/gzip" -> extractTar(GZIPInputStream(input), targetDir)
                    "application/x-xz" -> extractTar(XZCompressorInputStream(input), targetDir)
                    "application/zstd" -> extractTar(ZstdCompressorInputStream(input), targetDir)
                    else -> throw IOException("Unsupported archive type: $mime")
                }
            }
        }
    }

    suspend fun detectMime(input: InputStream): String = withContext(Dispatchers.IO) {
        Tika().detect(input)
    }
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