package work.lclpnet.game.api

import net.minecraft.world.item.ItemStack
import java.io.InputStream

/**
 * Configuration and metadata for a [Game].
 */
interface GameConfig {

    /**
     * A unique string identifier of the game.
     * @return The game id.
     */
    fun identifier(): String

    /**
     * The translation key of the title of the game
     * @return The game title.
     */
    fun titleKey(): String = "game.${identifier()}.title"

    /**
     * An icon for visually displaying the game in Minecraft UIs.
     * @return The game icon item stack.
     */
    fun icon(): ItemStack

    /**
     * The time for lobby-like game-hosts to wait for players to join, in seconds.
     * @return The wait duration in seconds.
     */
    fun lobbyDurationSeconds(): Int = DEFAULT_LOBBY_DURATION_SECONDS

    /**
     * Opens an InputStream to an icon image for this game.
     * The game runtime may display it in several locations, such as the server icon, if enabled by the runtime.
     *
     * The image format must be readable by [javax.imageio.ImageIO].
     * No guarantees are made to the dimensions of the image.
     * The game runtime will resize and crop the image as needed.
     * It is probably a good idea to pass a square image though.
     */
    fun openIconImage(): InputStream? = null

    companion object {
        const val DEFAULT_LOBBY_DURATION_SECONDS: Int = 75
    }
}
