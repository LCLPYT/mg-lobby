package work.lclpnet.game.map

import kotlinx.coroutines.runBlocking
import net.minecraft.SharedConstants
import net.minecraft.server.Bootstrap
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.slf4j.LoggerFactory
import work.lclpnet.gaco.asset.AssetFetchResult
import work.lclpnet.gaco.asset.AssetService
import work.lclpnet.gaco.asset.AssetServiceFactory
import work.lclpnet.gaco.asset.config.AssetRepoConfig
import work.lclpnet.gaco.asset.config.AssetRepoConfigParser
import work.lclpnet.gaco.asset.config.ConfigLoadResult
import java.nio.file.Path
import kotlin.io.path.createParentDirectories
import kotlin.io.path.writeText

class MapServiceFetchTest {

    @TempDir
    lateinit var tmp: Path

    private val logger = LoggerFactory.getLogger(MapServiceFetchTest::class.java)
    private lateinit var assetService: AssetService
    private lateinit var mapService: MapService

    @BeforeEach
    fun setUp() {
        file("game/asset.yml", "versions: [{id: 1}]")
        file("game/@1/index.yml", """
            items:
              - asset: game/arena
                properties:
                  name: Listed
                  icon: minecraft:stone
              - asset: game/future
        """.trimIndent())
        file("game/arena/asset.yml", "versions: [{id: 1}]")
        file("game/arena/@1/map.yml", """
            name: Overridden
            source: world.zip
        """.trimIndent())
        file("game/future/asset.yml", "versions: [{id: 1, depends: {minecraft: '>=99.0'}}]")

        assetService = AssetServiceFactory(logger, null, tmp).create(config(), mapOf("minecraft" to "26.4"))
        mapService = MapService(assetService, logger)
    }

    @AfterEach
    fun tearDown() {
        mapService.close()
        assetService.close()
    }

    private fun config(): AssetRepoConfig {
        val res = AssetRepoConfigParser(logger).load("version: 1\nrepositories: [{id: test, uri: .}]")

        return assertInstanceOf(ConfigLoadResult.Success::class.java, res).config
    }

    private fun file(path: String, content: String) {
        tmp.resolve(path).createParentDirectories().writeText(content)
    }

    private suspend fun listedMap(id: String): GameMapRef =
        assertInstanceOf(ListMapsResult.Success::class.java, mapService.listMaps("game")).list.single { it.id == id }

    @Test
    fun `fetchMap with ref merges listing properties, map yml takes precedence`() = runBlocking {
        val map = assertInstanceOf(FetchMapResult.Success::class.java, mapService.fetchMap(listedMap("game/arena"))).map

        assertEquals(
            mapOf("name" to "Overridden", "icon" to "minecraft:stone", "source" to "world.zip"),
            map.properties
        )
    }

    @Test
    fun `fetchMap with id only contains map yml properties`() = runBlocking {
        val map = assertInstanceOf(FetchMapResult.Success::class.java, mapService.fetchMap("game/arena")).map

        assertEquals(mapOf("name" to "Overridden", "source" to "world.zip"), map.properties)
    }

    @Test
    fun `fetchMap with ref reports incompatible maps`() {
        runBlocking {
            val res = mapService.fetchMap(listedMap("game/future"))
            val problem = assertInstanceOf(FetchMapResult.AssetFetchProblem::class.java, res)

            assertInstanceOf(AssetFetchResult.NoCompatibleVersionFound::class.java, problem.reason)
        }
    }

    companion object {
        @JvmStatic
        @BeforeAll
        fun bootstrap() {
            SharedConstants.tryDetectVersion()
            Bootstrap.bootStrap()
        }
    }
}
