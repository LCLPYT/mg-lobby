package work.lclpnet.game.api

/**
 * API for ending a [GameInstance].
 *
 * **Reminder**: All open resources associated to a game instance should be closed when a game ends.
 *
 * These functions may be useful to close resources:
 * - [GameEnvironment.whenDone]
 * - [work.lclpnet.activity.Activity.stop]
 */
interface GameFinisher {

    fun finishGame(reason: EndReason)

    fun finishGame() {
        finishGame(EndReason.REGULAR)
    }

    enum class EndReason {
        REGULAR,
        COMMAND
    }
}
