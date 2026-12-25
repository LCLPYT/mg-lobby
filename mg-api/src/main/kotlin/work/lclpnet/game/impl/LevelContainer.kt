package work.lclpnet.game.impl

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.Level
import work.lclpnet.kibu.hook.level.ServerLevelHooks
import xyz.nucleoid.fantasy.Fantasy
import xyz.nucleoid.fantasy.RuntimeLevelConfig
import xyz.nucleoid.fantasy.RuntimeLevelHandle

class LevelContainer(private val server: MinecraftServer) {

    private val levels = mutableMapOf<ResourceKey<Level>, RuntimeLevelHandle>()

    private val levelUnloadListener = ServerLevelEvents.Unload { _, level ->
        stopTracking(level.dimension())
    }

    fun init() {
        ServerLevelHooks.UNLOAD.register(levelUnloadListener)
    }

    fun unload() {
        ServerLevelHooks.UNLOAD.unregister(levelUnloadListener)

        synchronized(this) {
            levels.values.forEach { it.delete() }
            levels.clear()
        }
    }

    fun createTemporaryLevel(config: RuntimeLevelConfig): RuntimeLevelHandle {
        val fantasy = Fantasy.get(server)

        val handle = fantasy.openTemporaryLevel(config)

        trackHandle(handle)

        return handle
    }

    @Synchronized
    fun trackHandle(handle: RuntimeLevelHandle) {
        levels[handle.registryKey] = handle
    }

    @Synchronized
    private fun stopTracking(key: ResourceKey<Level>) {
        levels.remove(key)
    }

    @Synchronized
    fun getHandle(key: ResourceKey<Level>): RuntimeLevelHandle? {
        return levels[key]
    }
}
