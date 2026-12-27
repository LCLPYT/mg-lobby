package work.lclpnet.game.api.start

import work.lclpnet.game.api.option.GameStartOptions

@JvmRecord
data class GameStartArgs(
    @JvmField val options: GameStartOptions,
    @JvmField val itemManager: ItemReservationManager,
)
