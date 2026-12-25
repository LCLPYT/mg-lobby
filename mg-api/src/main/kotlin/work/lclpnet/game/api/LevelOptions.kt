package work.lclpnet.game.api

interface LevelOptions {

    /**
     * @return Whether the map should be deleted after it was switched for another.
     */
    fun shouldBeDeleted(): Boolean

    /**
     * @return Whether an existing instance of the map should be deleted first before loading a clean version.
     */
    fun isCleanMapRequired(): Boolean

    /**
     * Controls whether players are teleported to the new level.
     * Please note that if this is false and when switching from a level that should be deleted with [shouldBeDeleted], any players still remaining in the old level will be teleported to the overworld automatically.
     * Consumers calling this without teleporting players are thus required to manage the teleportation themselves.
     * @return Whether players should be teleported to the newly loaded map.
     */
    fun shouldTeleportPlayers(): Boolean {
        return true
    }

    companion object {
        /**
         * Open a clean new level and delete it after it was switched.
         */
        @JvmField
        val TEMPORARY: LevelOptions = object : LevelOptions {
            override fun shouldBeDeleted(): Boolean {
                return true
            }

            override fun isCleanMapRequired(): Boolean {
                return true
            }
        }

        /**
         * Open a reusable map will not be deleted after it was switched.
         * When trying to open the map again, the old loaded instance will be reused.
         * However, all maps are deleted after the game ends.
         */
        @JvmField
        val REUSABLE: LevelOptions = object : LevelOptions {
            override fun shouldBeDeleted(): Boolean {
                return false
            }

            override fun isCleanMapRequired(): Boolean {
                return false
            }
        }
    }
}
