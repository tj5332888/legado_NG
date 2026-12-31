package io.legado.app.help.config

import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class ReadBookConfigBoundsTest {

    @Test
    fun invalidImportedNumbersFallBackToDefaultsWhileValidOnesPassThrough() {
        val cfg = ReadBookConfig.config
        val oldText = cfg.textSize
        val oldAlpha = cfg.bgAlpha
        val oldLetter = cfg.letterSpacing
        val oldLine = cfg.lineSpacingExtra
        val oldScale = cfg.titleSegScaling
        try {
            cfg.textSize = 0
            assertEquals(18, ReadBookConfig.textSize)
            cfg.textSize = 24
            assertEquals(24, ReadBookConfig.textSize)

            cfg.bgAlpha = 500
            assertEquals(100, ReadBookConfig.bgAlpha)
            cfg.bgAlpha = -10
            assertEquals(100, ReadBookConfig.bgAlpha)
            cfg.bgAlpha = 80
            assertEquals(80, ReadBookConfig.bgAlpha)

            cfg.letterSpacing = Float.NaN
            assertEquals(0.1f, ReadBookConfig.letterSpacing, 0.0001f)
            cfg.letterSpacing = 0.25f
            assertEquals(0.25f, ReadBookConfig.letterSpacing, 0.0001f)

            cfg.lineSpacingExtra = -3
            assertEquals(12, ReadBookConfig.lineSpacingExtra)
            cfg.lineSpacingExtra = 0
            assertEquals("行距 0 属于合法紧凑设置，不能被改写", 0, ReadBookConfig.lineSpacingExtra)

            cfg.titleSegScaling = Float.POSITIVE_INFINITY
            assertEquals(1f, ReadBookConfig.titleSegScaling, 0.0001f)
            cfg.titleSegScaling = -0.5f
            assertEquals(1f, ReadBookConfig.titleSegScaling, 0.0001f)
        } finally {
            cfg.textSize = oldText
            cfg.bgAlpha = oldAlpha
            cfg.letterSpacing = oldLetter
            cfg.lineSpacingExtra = oldLine
            cfg.titleSegScaling = oldScale
        }
    }
}
