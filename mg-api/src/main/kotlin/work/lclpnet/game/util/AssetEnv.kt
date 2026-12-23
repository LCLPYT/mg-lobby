package work.lclpnet.game.util

import net.minecraft.SharedConstants

/**
 * Gets common dependency versions to be passed to [work.lclpnet.gaco.asset.AssetServiceFactory.create]
 */
fun commonProvides(): Map<String, Any> = mapOf(
    "minecraft" to SharedConstants.getCurrentVersion().name(),
)