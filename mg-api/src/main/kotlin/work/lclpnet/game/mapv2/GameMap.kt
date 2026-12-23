package work.lclpnet.game.mapv2

import work.lclpnet.gaco.asset.AssetDescriptor

data class GameMap(
    /** A reference to the asset version that this map information is from. */
    val asset: AssetDescriptor,
    /**
     * Arbitrary properties defined in `map.yml`.
     * When the map was first discovered using [MapService] map listing, properties defined in the
     * corresponding `index.yml` are merged into this map as well.
     * In that case, properties from `map.yml` take precedence over those in `index.yml`.
     */
    val properties: Map<String, Any?>,
) {
    val id: String get() = asset.path

    /**
     * The source file name of the world save in the asset.
     * A reference to the asset is available with [asset].
     */
    val source: String? get() = properties["source"] as? String
}