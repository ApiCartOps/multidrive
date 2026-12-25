package app.multidrive.ui

/** The dashboard's parts, by the titles they are saved under. */
val DASHBOARD_CARDS = listOf("Storage", "File types", "Recent files")

/** A saved order, repaired so that every card is in it exactly once. */
fun cardOrder(saved: String?): List<String> {
    val known = saved.orEmpty().split(',').filter { it in DASHBOARD_CARDS }.distinct()
    return known + (DASHBOARD_CARDS - known.toSet())
}

/** [card] shifted [by] places, stopping at either end. */
fun moveCard(order: List<String>, card: String, by: Int): List<String> {
    val from = order.indexOf(card)
    if (from < 0) return order
    val to = (from + by).coerceIn(0, order.lastIndex)
    return order.toMutableList().apply { add(to, removeAt(from)) }
}
