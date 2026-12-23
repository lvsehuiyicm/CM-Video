package com.github.tvbox.osc.mobile.plugins

import com.github.tvbox.osc.mobile.MainActivity
import com.github.tvbox.osc.mobile.security.ReleaseIntegrity

/** The Activity owns Android registration; business UI is mounted through this boundary. */
interface MobileUiPlugin {
    fun fontScale(): Float
    fun mount(activity: MainActivity)
    fun onUserLeave(activity: MainActivity)
    fun onPictureInPicture(active: Boolean)
    fun unmount(activity: MainActivity)
}

object MobileUiPlugins {
    @Volatile private var loaded: MobileUiPlugin? = null

    @Synchronized
    fun load(): MobileUiPlugin? {
        loaded?.let { ReleaseIntegrity.requireCapability("ui"); return it }
        if (!com.github.tvbox.osc.mobile.bootstrap.CapabilityBootstrap.hasCapability("ui")) return null
        val entry = ReleaseIntegrity.uiEntry()
        val instance = Class.forName(entry, true, MobileUiPlugins::class.java.classLoader)
            .getDeclaredConstructor().newInstance() as MobileUiPlugin
        loaded = instance
        return instance
    }
}
