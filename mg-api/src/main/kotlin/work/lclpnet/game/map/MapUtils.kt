package work.lclpnet.game.map

import net.minecraft.util.Mth
import net.minecraft.world.phys.Vec3
import work.lclpnet.kibu.hook.util.PositionRotation
import kotlin.math.abs

val GameMap.spawnPosition: Vec3 get() {
    val list = requireProperty<List<*>>("spawn").filterIsInstance<Number>()

    return getSpawnVec3d(list)
}

val GameMap.spawnYaw: Float get() =
    (properties["spawn-yaw"] as? Number)?.angleDegrees ?: 0f

val GameMap.spawnPositions: List<Vec3> get() =requireProperty<List<*>>("spawns")
    .filterIsInstance<List<*>>()
    .map { getSpawnVec3d(it.filterIsInstance<Number>()) }

val GameMap.spawnPositionsAndRotation: List<PositionRotation> get() = requireProperty<List<*>>("spawns")
    .filterIsInstance<Map<*, *>>()
    .mapNotNull { item ->
        getPositionRotation(item.mapKeys { it.key.toString() })
    }

val GameMap.namedSpawnPositions: Map<String, Vec3> get() {
    val obj = requireProperty<Map<*, *>>("spawns")

    val spawns = mutableMapOf<String, Vec3>()

    for ([k, v] in obj.entries) {
        if (k !is String) continue

        spawns[k] = when (v) {
            is List<*> -> getSpawnVec3d(v.filterIsInstance<Number>())

            is Map<*, *> -> {
                val nums = (v["spawns"] as? List<*>)?.filterIsInstance<Number>() ?: continue

                getSpawnVec3d(nums)
            }

            else -> continue
        }
    }

    return spawns
}

val GameMap.namedSpawnPositionsAndRotation: Map<String, PositionRotation> get() {
    val obj = requireProperty<Map<*, *>>("spawns")

    val spawns = mutableMapOf<String, PositionRotation>()

    for ([k, v] in obj.entries) {
        if (k !is String) continue
        if (v !is Map<*, *>) continue

        val posRot = getPositionRotation(v.mapKeys { it.key.toString() }) ?: continue

        spawns[k] = posRot
    }

    return spawns
}

fun getPositionRotation(value: Map<String, *>): PositionRotation? {
    val spawnNums = (value["spawn"] as? List<*>)?.filterIsInstance<Number>() ?: return null
    val spawn = getSpawnVec3d(spawnNums)

    val yaw = (value["yaw"] as? Number)?.angleDegrees ?: 0f
    val pitch = (value["pitch"] as? Number)?.angleDegrees ?: 0f


    return PositionRotation(spawn.x, spawn.y, spawn.z, yaw, pitch)
}

fun getSpawnVec3d(list: List<Number>): Vec3 {
    require(list.size >= 3) { "JSONArray must have at least 3 elements" }

    return Vec3(
        list[0].centeredIfWhole,
        list[1].toDouble(),  // do not center y
        list[2].centeredIfWhole,
    )
}

val Number.centeredIfWhole: Double get() {
    val d = toDouble()
    val i = toInt()

    if (abs(d - i) < 1e-6) {
        // return centered block pos
        return i + 0.5
    }

    return d
}

val Number.angleDegrees: Float get() =
    Mth.wrapDegrees(toFloat())

inline fun <reified T : Any> GameMap.requireProperty(property: String): T {
    val v = properties[property] ?: error("Property \"$property\" is undefined")

    return v as? T ?: error("Property \"$property\" cannot be interpreted as ${T::class.java.simpleName}")
}