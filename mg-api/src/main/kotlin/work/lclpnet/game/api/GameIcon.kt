package work.lclpnet.game.api

import net.fabricmc.loader.api.FabricLoader
import org.slf4j.Logger
import java.io.InputStream
import java.util.function.Supplier
import kotlin.io.path.inputStream

object GameIcon {
    /**
     * Creates a loader for a game icon from a mod container (jar file or directory).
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