package work.lclpnet.lobby.game

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import net.fabricmc.loader.api.FabricLoader
import net.minecraft.network.protocol.status.ServerStatus
import org.slf4j.Logger
import work.lclpnet.game.api.GameConfig
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.function.Supplier
import javax.imageio.ImageIO
import kotlin.io.path.inputStream

class GameIconLoader(private val logger: Logger) {

    /**
     * Loads the icon image of a game as server icon.
     * @return The server icon, or null if the game has no icon or if it could not be loaded.
     */
    suspend fun load(config: GameConfig): ServerStatus.Favicon? = withContext(Dispatchers.IO) {
        try {
            config.openIconImage()?.use { input ->
                val image = ImageIO.read(input) ?: throw IOException("Unsupported image format")

                ServerStatus.Favicon(encodePng(toServerIcon(image)))
            }
        } catch (e: Exception) {
            if (e is CancellationException) {
                ensureActive()
            }

            logger.error("Failed to load icon image of game '{}'", config.identifier(), e)
            null
        }
    }

    private fun encodePng(image: BufferedImage): ByteArray {
        val out = ByteArrayOutputStream()

        if (!ImageIO.write(image, "png", out)) {
            throw IOException("No PNG writer available")
        }

        return out.toByteArray()
    }

    companion object {
        /** Width and height of server icons, as required by Minecraft clients. */
        const val SIZE = 64

        /**
         * Crops the image to a centered square and resizes it to [SIZE] x [SIZE].
         */
        internal fun toServerIcon(image: BufferedImage): BufferedImage {
            var size = minOf(image.width, image.height)
            var result = image.getSubimage((image.width - size) / 2, (image.height - size) / 2, size, size)

            // interpolation only samples adjacent pixels, therefore shrink large images in multiple steps
            while (size / 2 > SIZE) {
                size /= 2
                result = resize(result, size)
            }

            return resize(result, SIZE)
        }

        private fun resize(image: BufferedImage, size: Int): BufferedImage {
            val result = BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB)
            val graphics = result.createGraphics()

            val interpolation = if (image.width < size) {
                RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
            } else {
                RenderingHints.VALUE_INTERPOLATION_BILINEAR
            }

            try {
                graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, interpolation)
                graphics.drawImage(image, 0, 0, size, size, null)
            } finally {
                graphics.dispose()
            }

            return result
        }

        /**
         * Loads a game icon from a mod container (jar file or directory).
         * The conventional location of the icon is at `assets/$modId/icon.png`, but it can also be customized with the [filename] argument.
         */
        @JvmStatic
        @JvmOverloads
        fun fromAssets(modId: String, logger: Logger, filename: String = "icon.png"): Supplier<InputStream?> {
            return Supplier {
                val container = FabricLoader.getInstance().getModContainer(modId).orElse(null) ?: run {
                    logger.error("Failed to load game icon for mod {}: Mod container not found", modId)
                    return@Supplier null
                }

                val path = container.findPath("assets/$modId/$filename").orElse(null) ?: run {
                    logger.error("Failed to load game icon for mod {}: File {} not found", modId, filename)
                    return@Supplier null
                }

                path.inputStream()
            }
        }
    }
}
