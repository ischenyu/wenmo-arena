package top.wenmo.arena.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DesignStyleTest {

    @Test
    fun testDefaultStyleIsMiuiWithHapticsAndDynamicEnabled() {
        val mSettings = UiSettings()
        assertEquals(DesignStyle.MIUI, mSettings.designStyle)
        assertTrue(mSettings.isDynamicColor)
        assertTrue(mSettings.isHapticFeedback)
    }

    @Test
    fun testDesignStyleLabelsAndPersistenceRoundTrip() {
        DesignStyle.entries.forEach { mStyle ->
            assertTrue(mStyle.label.isNotBlank())
            assertTrue(mStyle.summary.isNotBlank())
            assertEquals(mStyle, DesignStyle.valueOf(mStyle.name))
        }
        val mMd3 = UiSettings().copy(designStyle = DesignStyle.MATERIAL_YOU, isHapticFeedback = false)
        assertEquals("Material You", mMd3.designStyle.label)
        assertEquals(false, mMd3.isHapticFeedback)
        assertNotNull(mMd3.palette)
    }
}
