package work.lclpnet.game.impl

import kotlinx.coroutines.CompletableDeferred
import net.minecraft.resources.ResourceKey
import net.minecraft.server.MinecraftServer
import net.minecraft.world.level.Level
import work.lclpnet.kibu.hook.HookRegistrar
import work.lclpnet.kibu.hook.ServerTickHooks
import java.util.concurrent.ConcurrentLinkedQueue

class LevelUnloader(
    private val server: MinecraftServer,
    private val levelContainer: LevelContainer,
) {
    private val tasks = ConcurrentLinkedQueue<Task>()

    fun init(registrar: HookRegistrar) {
        ServerTickHooks.START_SERVER_TICK.registerWith(registrar) { _ -> tick() }
    }

    private fun tick() {
        tasks.removeIf { task ->
            val unloaded = server.getLevel(task.level) == null
            if (unloaded) task.done.complete(Unit)
            unloaded
        }
    }

    /** Suspends until the level is unloaded. */
    suspend fun unloadMap(key: ResourceKey<Level>) {
        val handle = levelContainer.getHandle(key)

        checkNotNull(handle) { "Level ${key.identifier()} is not managed by this container" }

        handle.delete()

        val task = Task(key)

        tasks.add(task)

        try {
            task.done.await()
        } finally {
            tasks.remove(task) // also clean up if the caller is cancelled
        }
    }

    private class Task(val level: ResourceKey<Level>) {
        val done = CompletableDeferred<Unit>()
    }
}
