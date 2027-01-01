package top.wenmo.arena.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeSpecTest {

    @Test
    fun testHslRedPrimary() {
        val mColor = hslColor(0f, 1f, 0.5f)
        assertEquals(1f, mColor.red, 0.01f)
        assertEquals(0f, mColor.green, 0.01f)
        assertEquals(0f, mColor.blue, 0.01f)
    }

    @Test
    fun testMintSeedLightSpec() {
        val mTone = deriveTone(139f, 0.44f, false, false)
        val mPrimary = mTone.primary
        assertTrue("薄荷绿主色应偏绿", mPrimary.green > mPrimary.red && mPrimary.green > mPrimary.blue)
        assertTrue("浅色页面背景应较亮", mTone.page.luminance() > 0.8f)
        assertTrue("浅色卡片为白色", mTone.card == Color.White)
        assertTrue("浅色主色应足够深以保证对比度", mPrimary.luminance() < 0.4f)
    }

    @Test
    fun testOceanSeedHueChangesPrimary() {
        val mMint = deriveTone(139f, 0.44f, false, false)
        val mOcean = deriveTone(215f, 0.72f, false, false)
        assertTrue("晴空蓝主色应偏蓝", mOcean.primary.blue > mOcean.primary.red)
        assertNotEquals(mMint.primary, mOcean.primary)
    }

    @Test
    fun testDarkSpecDarkensBackgroundAndLightensPrimary() {
        val mLight = deriveTone(215f, 0.72f, false, false)
        val mDark = deriveTone(215f, 0.72f, true, false)
        assertTrue("深色背景更暗", mDark.page.luminance() < 0.1f)
        assertTrue("深色卡片比页面略亮", mDark.card.luminance() > mDark.page.luminance())
        assertTrue("深色主色应更亮", mDark.primary.luminance() > mLight.primary.luminance())
    }

    @Test
    fun testAmoledDarkUsesPureBlackPage() {
        val mAmoled = deriveTone(139f, 0.44f, true, true)
        assertEquals(Color.Black, mAmoled.page)
        assertTrue("AMOLED 卡片仍略亮于纯黑", mAmoled.card.luminance() > 0f)
    }

    @Test
    fun testPaletteFallbackAndCustomHue() {
        assertEquals(ThemePalette.MINT, ThemePalette.fromId("unknown"))
        val mSettings = UiSettings(paletteId = "custom", customHue = 300f, customSaturation = 0.7f)
        assertEquals(300f, mSettings.hue, 0.01f)
        assertEquals(0.7f, mSettings.saturation, 0.01f)
        val mPreset = UiSettings(paletteId = "ocean")
        assertEquals(ThemePalette.OCEAN, mPreset.palette)
        assertEquals(ThemePalette.OCEAN.hue, mPreset.hue, 0.01f)
    }

    @Test
    fun testPreviewColorDiffersByMode() {
        val mLight = previewColor(ThemePalette.VIOLET, false)
        val mDark = previewColor(ThemePalette.VIOLET, true)
        assertTrue("深色预览色更亮", mDark.luminance() > mLight.luminance())
    }

    @Test
    fun testBackAnimStyleLabelsPresent() {
        assertEquals(5, BackAnimStyle.entries.size)
        assertTrue(BackAnimStyle.entries.all { it.label.isNotBlank() && it.summary.isNotBlank() })
    }
}
