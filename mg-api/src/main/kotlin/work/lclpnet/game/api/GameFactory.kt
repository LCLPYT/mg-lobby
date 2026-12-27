package work.lclpnet.game.api

import work.lclpnet.activity.Activity
import work.lclpnet.game.api.start.GameStartArgs
import work.lclpnet.translations.loader.TranslationLoader

/**
 * A factory to create a [GameInstance].
 * Every time a [Game] is selected by a game runtime, a [GameFactory] is created to construct a game instance.
 * Optionally, a [TranslationLoader] can be provided.
 * Translations are loaded by the game runtime and are available with [GameEnvironment.translations] at [createInstance].
 *
 * **Implementation note**: This class can have state, e.g. for pre-game votes or configuration.
 */
interface GameFactory {

    /**
     * Provides an optional [TranslationLoader] that loads translations for this game.
     *
     * This method is called before creating the game instance.
     * @return A translation loader, or null if no translations should be loaded (default).
     */
    fun createTranslationLoader(): TranslationLoader? = null

    /**
     * Creates an activity that is active while the lobby has this game selected.
     * The game may also not yet be starting, as start conditions may be not met yet.
     * This may be used to add a voting, a team selector etc.
     * The state resulting from such activities should be passed to [createInstance] in order for it to be used in the actual game instance.
     * @param args The game start arguments from the game runtime.
     * @return The activity that should be active while the lobby has this game selected, or null for no special activity (default).
     */
    fun createGameSelectedActivity(args: GameStartArgs): Activity? = null

    /**
     * Creates a [GameInstance] given a [GameEnvironment].
     * @param environment The [GameEnvironment] provided by the game runtime.
     * @return The [GameInstance] that the game logic will take place in.
     */
    fun createInstance(environment: GameEnvironment): GameInstance
}
