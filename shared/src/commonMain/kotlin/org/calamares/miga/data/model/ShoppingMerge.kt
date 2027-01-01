package org.calamares.miga.data.model

/**
 * What adding an item does to the pending rows that already have its name, so the list does not
 * end up with "Peras" and "2 kg de peras" one under the other. Pure, so it can be unit tested.
 */
object ShoppingMerge {

    /** A pending row with the same name: its id, quantity and unit. */
    data class Row(val id: Long, val quantity: Double?, val unit: String?)

    sealed interface Decision {
        /** A row of its own (nothing to join, or another unit: "1 bote" and "500 g"). */
        data object Insert : Decision

        /** Already on the list without anything to add ("sal" again). */
        data object Nothing : Decision

        /** That row takes the new quantity and unit ("Peras" + "2 kg" -> "2 kg de Peras"). */
        data class SetAmount(val id: Long, val quantity: Double, val unit: String?) : Decision

        /** The amount is added to that row's ("1 kg" + "2 kg" -> "3 kg"). */
        data class Add(val id: Long, val quantity: Double) : Decision
    }

    fun decide(pending: List<Row>, quantity: Double?, unit: String?): Decision {
        if (pending.isEmpty()) return Decision.Insert
        if (quantity == null) return Decision.Nothing
        pending.firstOrNull { it.quantity != null && it.unit == unit }?.let { return Decision.Add(it.id, it.quantity!! + quantity) }
        pending.firstOrNull { it.quantity == null }?.let { return Decision.SetAmount(it.id, quantity, unit) }
        return Decision.Insert
    }
}
