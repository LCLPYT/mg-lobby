package work.lclpnet.game.api

import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.Level
import work.lclpnet.kibu.hook.util.PositionRotation
import xyz.nucleoid.fantasy.RuntimeLevelHandle
import java.util.concurrent.CompletableFuture

interface LevelFacade : AutoCloseable {

    /**
     * Changes the current main level.
     * If the new level is not yet loaded, it will be loaded first.
     * All players will be moved to the new main level by default.
     * Newly joining players will be moved to the new main level as well.
     * @param id The level id.
     * @param options The level options to specify loading behavior.
     * @param spawnGetter A function that computes the spawn position to set as default spawn in the level.
     * @param factory The factory to create the level, if needed.
     * @return The loaded level
     */
    suspend fun changeLevel(
        id: Identifier,
        options: LevelOptions,
        spawnGetter: suspend (ServerLevel) -> PositionRotation,
        factory: suspend (ResourceKey<Level>) -> RuntimeLevelHandle,
    ): ServerLevel

    /**
     * Java-friendly version of [changeLevel].
     * Changes the current main level.
     * If the new level is not yet loaded, it will be loaded first.
     * All players will be moved to the new main level by default.
     * Newly joining players will be moved to the new main level as well.
     * @param id The level id.
     * @param options The level options to specify loading behavior.
     * @param spawnGetter A function that computes the spawn position to set as default spawn in the level.
     * @param factory The factory to create the level, if needed.
     * @return The loaded level
     */
    fun changeLevelAsync(
        id: Identifier,
        options: LevelOptions,
        spawnGetter: (ServerLevel) -> CompletableFuture<PositionRotation>,
        factory: (ResourceKey<Level>) -> CompletableFuture<RuntimeLevelHandle>,
    ): CompletableFuture<ServerLevel>

    /**
     * Teleport a player to the current level.
     * If no level is currently loaded, nothing happens.
     * @param player The player to teleport.
     */
    fun teleport(player: ServerPlayer)
}
