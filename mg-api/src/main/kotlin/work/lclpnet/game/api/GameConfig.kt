package work.lclpnet.game.api

import net.minecraft.world.item.ItemStack
import kotlin.time.Duration.Companion.seconds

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

    companion object {
        const val DEFAULT_LOBBY_DURATION_SECONDS: Int = 75
    }
}
