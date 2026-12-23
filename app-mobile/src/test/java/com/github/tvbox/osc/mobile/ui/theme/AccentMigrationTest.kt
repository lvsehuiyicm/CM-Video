package com.github.tvbox.osc.mobile.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class AccentMigrationTest {
    @Test fun legacyAmberDefaultMovesToCobalt() {
        val old = ThemeConfig(accent = AccentPresets.Amber.argb, mode = ThemeMode.DARK)
        val migrated = migrateLegacyDefaultAccent(old)
        assertEquals(AccentPresets.Default.argb, migrated.accent)
        assertEquals(0xFF2F45FF.toInt(), migrated.accent)
        // 其它设置原样保留
        assertEquals(ThemeMode.DARK, migrated.mode)
    }

    @Test fun interimIndigoTestBuildDefaultMovesToCobalt() {
        val migrated = migrateLegacyDefaultAccent(ThemeConfig(accent = 0xFF4B4ACF.toInt()))
        assertEquals(AccentPresets.Default.argb, migrated.accent)
    }

    @Test fun userPickedColorsAreKept() {
        val custom = ThemeConfig(accent = 0xFF10B981.toInt())
        assertSame(custom, migrateLegacyDefaultAccent(custom))
    }

    @Test fun oldThemeCodeStillDecodesAmberSoBackupsRoundTrip() {
        val decoded = requireNotNull(ThemeCodec.decode("""{"v":1,"accent":"#B9821A"}"""))
        assertEquals(AccentPresets.Amber.argb, decoded.accent)
    }
}
