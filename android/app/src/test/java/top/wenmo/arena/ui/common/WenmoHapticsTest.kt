package top.wenmo.arena.ui.common

import android.view.HapticFeedbackConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class WenmoHapticsTest {

    @Test
    fun testBasicHapticConstantsDistinct() {
        assertEquals(HapticFeedbackConstants.KEYBOARD_TAP, hapticConstantFor(WenmoHapticType.LIGHT, 34))
        assertEquals(HapticFeedbackConstants.CLOCK_TICK, hapticConstantFor(WenmoHapticType.TOGGLE, 34))
        assertEquals(HapticFeedbackConstants.VIRTUAL_KEY, hapticConstantFor(WenmoHapticType.CONFIRM, 34))
        assertNotEquals(hapticConstantFor(WenmoHapticType.LIGHT), hapticConstantFor(WenmoHapticType.TOGGLE))
    }

    @Test
    fun testResultHapticsFallbackBelowAndroid11() {
        assertEquals(HapticFeedbackConstants.CONFIRM, hapticConstantFor(WenmoHapticType.SUCCESS, 30))
        assertEquals(HapticFeedbackConstants.REJECT, hapticConstantFor(WenmoHapticType.ERROR, 30))
        assertEquals(HapticFeedbackConstants.LONG_PRESS, hapticConstantFor(WenmoHapticType.SUCCESS, 29))
        assertEquals(HapticFeedbackConstants.LONG_PRESS, hapticConstantFor(WenmoHapticType.ERROR, 26))
    }
}
