package work.lclpnet.game.impl

import kotlinx.coroutines.*
import kotlinx.coroutines.future.await
import kotlinx.coroutines.future.future
import net.fabricmc.fabric.api.networking.v1.PlayerLookup
import net.minecraft.core.registries.Registries
import net.minecraft.resources.Identifier
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import net.minecraft.server.level.ServerLevel
import net.minecraft.server.level.ServerPlayer
import net.minecraft.world.level.Level
import net.minecraft.world.phys.Vec3
import work.lclpnet.game.api.LevelFacade
import work.lclpnet.game.api.LevelOptions
import work.lclpnet.kibu.hook.HookRegistrar
import work.lclpnet.kibu.hook.player.PlayerSpawnLocationCallback
import work.lclpnet.kibu.hook.player.PlayerSpawnLocationCallback.LocationData
import work.lclpnet.kibu.hook.util.PositionRotation
import xyz.nucleoid.fantasy.RuntimeLevelHandle
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean

class LevelFacadeImpl(
    private val server: MinecraftServer,
    private val levelContainer: LevelContainer,
) : LevelFacade {

    private val levelUnloader = LevelUnloader(server, levelContainer)

    private val javaScopeDelegate = lazy { CoroutineScope(SupervisorJob() + Dispatchers.IO) }
    private val javaScope by javaScopeDelegate
    private val closed = AtomicBoolean(false)

    private var mapOptions: LevelOptions? = null
    private var mapKey: ResourceKey<Level>? = null
    private var spawn: PositionRotation? = null

    fun init(registrar: HookRegistrar) {
        PlayerSpawnLocationCallback.HOOK.registerWith(registrar) { data ->
            modifySpawnLocation(data)
        }

        levelUnloader.init(registrar)
    }

    private fun modifySpawnLocation(data: LocationData) {
        val mapKey = mapKey ?: return
        val spawn = spawn ?: return

        val level = server.getLevel(mapKey)

        checkNotNull(level) { "Level ${mapKey.identifier()} is not loaded" }

        data.setWorld(level)
        data.setPosition(Vec3(spawn.x(), spawn.y(), spawn.z()))
        data.setYaw(spawn.yaw)
        data.setPitch(spawn.pitch)
    }

    override fun teleport(player: ServerPlayer) {
        val mapKey = mapKey ?: return
        val spawn = spawn ?: return

        val level = server.getLevel(mapKey)

        checkNotNull(level) { "Level ${mapKey.identifier()} is not loaded" }

        player.teleportTo(
            level,
            spawn.x(),
            spawn.y(),
            spawn.z(),
            setOf(),
            spawn.yaw,
            spawn.pitch,
            true
        )
    }

    override suspend fun changeLevel(
        id: Identifier,
        options: LevelOptions,
        spawnGetter: suspend (ServerLevel) -> PositionRotation,
        factory: suspend (ResourceKey<Level>) -> RuntimeLevelHandle,
    ): ServerLevel {
        val key = ResourceKey.create(Registries.DIMENSION, id)

        val existingLevel = server.getLevel(key)
            ?: return changeToYetUnloadedLevel(options, key, spawnGetter, factory)

        if (options.isCleanMapRequired()) {
            levelUnloader.unloadMap(key)

            return changeToYetUnloadedLevel(options, key, spawnGetter, factory)
        }

        val spawn = spawnGetter(existingLevel)

        onLevelReady(existingLevel, options, spawn)

        return existingLevel
    }

    private suspend fun changeToYetUnloadedLevel(
        options: LevelOptions,
        key: ResourceKey<Level>,
        spawnGetter: suspend (ServerLevel) -> PositionRotation,
        factory: suspend (ResourceKey<Level>) -> RuntimeLevelHandle,
    ): ServerLevel {
        val handle = withContext(server.asCoroutineDispatcher()) {
            factory(key)
        }

        levelContainer.trackHandle(handle)

        val spawn = spawnGetter(handle.asLevel())

        onLevelReady(handle.asLevel(), options, spawn)

        return handle.asLevel()
    }

    private suspend fun onLevelReady(
        level: ServerLevel,
        options: LevelOptions,
        spawn: PositionRotation,
    ) = server.submit {
        val oldKey = this.mapKey
        val oldOptions = this.mapOptions

        val newKey = level.dimension()

        this.mapKey = newKey
        this.mapOptions = options
        this.spawn = spawn

        if (options.shouldTeleportPlayers()) {
            for (player in PlayerLookup.all(server)) {
                player.teleportTo(
                    level,
                    spawn.x(),
                    spawn.y(),
                    spawn.z(),
                    setOf(),
                    spawn.yaw,
                    spawn.pitch,
                    true
                )
            }
        }

        // cleanup current map if requested
        if (oldKey != null && oldOptions != null && oldOptions.shouldBeDeleted() && newKey != oldKey) {
            levelContainer.getHandle(oldKey)?.delete()
        }
    }.await()

    override fun changeLevelAsync(
        id: Identifier,
        options: LevelOptions,
        spawnGetter: (ServerLevel) -> CompletableFuture<PositionRotation>,
        factory: (ResourceKey<Level>) -> CompletableFuture<RuntimeLevelHandle>
    ): CompletableFuture<ServerLevel> = javaScope.future {
        changeLevel(
            id,
            options,
            spawnGetter = { spawnGetter(it).await() },
            factory = { factory(it).await() },
        )
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return

        if (javaScopeDelegate.isInitialized()) {
            javaScope.cancel()
        }
    }
}
