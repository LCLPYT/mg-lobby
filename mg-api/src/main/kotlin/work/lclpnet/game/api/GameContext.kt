package work.lclpnet.game.api

import net.minecraft.server.MinecraftServer
import work.lclpnet.kibu.translate.Translations

interface GameContext {

    val server: MinecraftServer

    val gameConfig: GameConfig

    val translations: Translations
}
