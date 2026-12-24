package app.brumi.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstructionLightTest {
    @Test
    fun `an instruction is brighter, but never dazzling at night`() {
        listOf(0f, 0.02f, 0.1f, 0.3f, 0.5f, 0.79f).forEach { assertTrue("$it", brighter(it)!! > it) }
        assertTrue(brighter(0.02f)!! < 0.15f)
        assertEquals(1f, brighter(0.79f)!!, 0f)
    }

    @Test
    fun `a screen that is already bright is left to Android`() {
        assertNull(brighter(0.8f))
        assertNull(brighter(1f))
    }
}
