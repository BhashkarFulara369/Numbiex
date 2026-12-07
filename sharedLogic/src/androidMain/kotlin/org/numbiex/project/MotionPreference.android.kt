package org.numbiex.project

import android.animation.ValueAnimator
import android.os.Build

actual fun systemPrefersReducedMotion(): Boolean =
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !ValueAnimator.areAnimatorsEnabled()
