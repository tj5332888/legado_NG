package io.legado.app.help.config

import io.legado.app.ui.design.theme.InterfaceFontTestApplication
import io.legado.app.utils.GSON
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = InterfaceFontTestApplication::class)
class ReadBookConfigColorFallbackTest {

    @Test
    fun invalidImportedColorStringsFallBackToDefaultsInsteadOfCrashing() {
        val cfg = GSON.fromJson(
            """{
                "textColor": "not-a-color",
                "textColorNight": "",
                "textColorEInk": "badEink",
                "textAccentColor": "xyz",
                "textAccentColorNight": "#ZZZZZZ",
                "textAccentColorEInk": " "
            }""",
            ReadBookConfig.Config::class.java,
        )
        assertEquals(0xFF3E3D3B.toInt(), cfg.textColorForMode(ReadAppearanceMode.DAY))
        assertEquals(0xFFADADAD.toInt(), cfg.textColorForMode(ReadAppearanceMode.NIGHT))
        assertEquals(0xFF000000.toInt(), cfg.textColorForMode(ReadAppearanceMode.EINK))
        assertEquals(0xFFE53935.toInt(), cfg.textAccentColorForMode(ReadAppearanceMode.DAY))
        assertEquals(0xFFFE4D55.toInt(), cfg.textAccentColorForMode(ReadAppearanceMode.NIGHT))
        assertEquals(0xFF000000.toInt(), cfg.textAccentColorForMode(ReadAppearanceMode.EINK))
        // 调用公开入口也不应再抛异常
        assertEquals(0xFF3E3D3B.toInt(), cfg.curTextColor())
        assertEquals(0xFFE53935.toInt(), cfg.curTextAccentColor())
    }

    @Test
    fun validHexColorStringsKeepExactParsedValues() {
        val cfg = GSON.fromJson(
            """{
                "textColor": "#112233",
                "textColorNight": "#445566",
                "textAccentColor": "#778899"
            }""",
            ReadBookConfig.Config::class.java,
        )
        assertEquals(0xFF112233.toInt(), cfg.textColorForMode(ReadAppearanceMode.DAY))
        assertEquals(0xFF445566.toInt(), cfg.textColorForMode(ReadAppearanceMode.NIGHT))
        assertEquals(0xFF778899.toInt(), cfg.textAccentColorForMode(ReadAppearanceMode.DAY))
    }
}
