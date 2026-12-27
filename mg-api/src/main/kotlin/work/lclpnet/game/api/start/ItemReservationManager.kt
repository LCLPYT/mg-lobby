package work.lclpnet.game.api.start

/**
 * Manages player hotbar item slot reservations.
 */
interface ItemReservationManager {

    /**
     * Reserves the first free item slot.
     * @return A reservation for the first free item slot. Null if no slots are available.
     */
    fun reserveFirstFree(): Reservation?

    /**
     * Tries to reserve a preferred slot.
     * If the preferred slot is unavailable, some other slot is still reserved if one is available.
     * The implementation may decide which slot to reserve in that case.
     * @param preferredSlot The preferred item slot.
     * @return A reservation for a free item slot. Prefers the requested slot. Null if no slots are available.
     */
    fun reserve(preferredSlot: Int): Reservation?

    /**
     * Tries to reserver a slot.
     * As opposed to [reserve], if the slot is unavailable, null will be returned.
     * @param slot The slot.
     * @return A reservation for the slot, or null if unavailable.
     */
    fun tryReserve(slot: Int): Reservation?

    /**
     * A reservation for an item slot.
     * May be freed in order to make the slot available for reservation again.
     */
    interface Reservation {

        val slot: Int

        /**
         * Frees the reservation for this slot.
         * Consumers should no longer make use of the slot after calling this.
         */
        fun free()
    }
}
