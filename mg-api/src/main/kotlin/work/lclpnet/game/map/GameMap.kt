package work.lclpnet.game.map

import net.minecraft.core.registries.BuiltInRegistries
import net.minecraft.resources.Identifier
import net.minecraft.world.item.Item
import net.minecraft.world.item.Items
import work.lclpnet.gaco.asset.AssetDescriptor

interface GameMapProps {
    val properties: Map<String, Any?>

    val id: String

    val icon: Item get() {
        val iconStr = properties["icon"] as? String ?: return DEFAULT_ICON

        val iconId = Identifier.tryParse(iconStr) ?: return DEFAULT_ICON

        return BuiltInRegistries.ITEM.getValue(iconId).takeIf { it != Items.AIR } ?: DEFAULT_ICON
    }

    val authors: List<String> get() {
        val author = properties["author"] as? String
        val authorsProp = properties["authors"] as? Iterable<*>

        return author?.let { listOf(it) }.orEmpty() + authorsProp?.filterIsInstance<String>().orEmpty()
    }

    val name: String get() = getName("en_us")

    fun getName(locale: String): String {
        val nameProp = properties["name"] as? String ?: return id

        val translatedProp = properties["name-translated"] as? Map<*, *> ?: return nameProp

        return translatedProp[locale] as? String ?: nameProp
    }

    companion object {
        val DEFAULT_ICON: Item = Items.GRASS_BLOCK
    }
}

data class GameMap(
    /** A reference to the asset version that this map information is from. */
    val asset: AssetDescriptor,
    /**
     * Arbitrary properties defined in `map.yml`.
     * When the map was first discovered using [MapService] map listing, properties defined in the
     * corresponding `index.yml` are merged into this map as well.
     * In that case, properties from `map.yml` take precedence over those in `index.yml`.
     */
    override val properties: Map<String, Any?>,
) : GameMapProps {

    override val id: String get() = asset.path

    /**
     * The source file name of the world save in the asset.
     * A reference to the asset is available with [asset].
     */
    val source: String? get() = properties["source"] as? String
}

data class GameMapRef(
    override val id: String,
    override val properties: Map<String, Any?>,
) : GameMapProps