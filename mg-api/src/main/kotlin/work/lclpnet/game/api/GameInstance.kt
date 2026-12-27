package work.lclpnet.game.api

/**
 * An instance of a [Game].
 * All of the game logic is managed by this entrypoint.
 *
 * A game instance is created when the game-runtime starts the game.
 * If the game-runtime is a lobby (e.g. mg-lobby), the lobby usually has a duration to wait for players to join.
 * In that phase the [GameFactory] of the game is responsible for handling any pre-game configuration, e.g. map-voting, team selection and similar.
 * Those configuration options should then be passed to the [GameInstance] implementation by the [GameFactory] (e.g. using constructor params).
 */
interface GameInstance {
    fun start()
}
