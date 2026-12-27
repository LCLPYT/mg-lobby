package work.lclpnet.game.api.start

import net.minecraft.network.chat.Component
import net.minecraft.server.level.ServerPlayer
import work.lclpnet.game.api.GameContext
import java.util.function.Function

interface GameStatusManager {

    val context: GameContext

    fun setCannotStartMessage(messageFunction: ((ServerPlayer) -> Component)?)

    fun setCannotStartBossBarValue(value: Any?)
}
