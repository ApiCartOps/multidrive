package app.multidrive

import app.multidrive.ui.DASHBOARD_CARDS
import app.multidrive.ui.cardOrder
import app.multidrive.ui.moveCard
import org.junit.Assert.assertEquals
import org.junit.Test

class CardOrderTest {
    @Test
    fun aSavedOrderIsRepaired() {
        assertEquals(DASHBOARD_CARDS, cardOrder(null))
        assertEquals(listOf("Recent files", "Storage", "File types"), cardOrder("Recent files,Gone,Recent files"))
    }

    @Test
    fun cardsMoveAndStopAtTheEnds() {
        assertEquals(listOf("File types", "Storage", "Recent files"), moveCard(DASHBOARD_CARDS, "Storage", 1))
        assertEquals(DASHBOARD_CARDS, moveCard(DASHBOARD_CARDS, "Storage", -1))
        assertEquals(listOf("Recent files", "Storage", "File types"), moveCard(DASHBOARD_CARDS, "Recent files", -5))
    }
}
