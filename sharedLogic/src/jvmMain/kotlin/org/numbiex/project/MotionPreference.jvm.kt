package org.numbiex.project

import java.awt.Toolkit

actual fun systemPrefersReducedMotion(): Boolean {
    val desktopPreference =
        runCatching {
            Toolkit.getDefaultToolkit().getDesktopProperty("awt.reduceMotion") as? Boolean
        }.getOrNull()
    return desktopPreference ?: (System.getProperty("numbiex.reducedMotion")?.toBoolean() == true)
}
