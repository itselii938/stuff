package com.yilai.stuff

import android.app.Activity

/**
 * The stable app has no second copy of itself to negotiate with, so there is nothing to ask.
 */
object BetaChannelPrompt {
    fun maybeShow(activity: Activity) = Unit
    fun requestSmsRole(activity: Activity) = Unit
}
