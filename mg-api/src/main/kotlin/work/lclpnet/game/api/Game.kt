package work.lclpnet.game.api

import work.lclpnet.game.api.data.GameDataPacks
import work.lclpnet.game.api.start.GameStartScope
import work.lclpnet.game.api.start.GameStatusManager

/** # Game
 * A game that can be selected by the game-host.
 * This class mainly describes the existence of the game, along with a [GameConfig]
 * that contains information such as identifier, title and icon.
 *
 * Instances of this class are treated as singletons in the scope of the game-host.
 *
 * ## GameFactory
 * A game-host will request a [GameFactory] from the game once it is selected.
 * It manages things like game-specific translations, game starting activities while still in lobby (map voting, team selection etc.).
 * Finally, it is also responsible for creating the game instance that will then be started.
 *
 * ## Data Packs
 * Optionally, a game can define bootstrap data packs that are required to play it.
 * All bootstrap data packs of all games are collected and installed before the server starts.
 * Implement [bootstrapDataPacks] to provide data packs.
 *
 * ## Note
 * If possible, implementations should be stateless or at least immutable.
 * This class must not be used to store any game state, use [GameFactory] / [GameInstance] instead as a new instance is
 * created every time the game is selected / started.
 */
interface Game {

    /**
     * Create the game config for this game.
     * It specifies mostly the game id, title translation key and icon.
     * @return The game config.
     */
    val config: GameConfig

    /** Evaluates whether the game can be played / started right now.
     * This may be used to impose a minimum player limit, for example.
     * @param scope The scope of the game start. Containing information like player count etc.
     */
    fun canBePlayed(scope: GameStartScope): Boolean

    /**
     * Creates the [GameFactory] for this game, which creates an [GameInstance] of the game.
     * Called when the game is selected by the game host.
     * @return The [GameFactory] for this game.
     */
    fun createFactory(): GameFactory

    /**
     * Provides minigames the possibility to register required data packs.
     * Those datapacks will be gathered and installed before the server starts, so that all datapack features can be used.
     * Otherwise, non-reloadable Minecraft registries would not be able to be adjusted by datapacks, as those are constructed once at server startup.
     * @return An implementation of the [GameDataPacks] interface.
     */
    val bootstrapDataPacks: GameDataPacks
        get() = GameDataPacks.EMPTY

    /**
     * Provides an API for configuring status messages.
     * Periodic error messages for when the game cannot be started yet and the bossbar title can be configured.
     * [work.lclpnet.game.util.GameStartUtil] can be used to configure commonly used messages.
     * @param manager The [GameStatusManager] that is used to configure status messages.
     */
    fun configureStatusManager(manager: GameStatusManager) {}
}
