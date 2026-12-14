package com.yilai.stuff

import android.content.Context

/**
 * The stable app. F-Droid owns its updates and it reports nothing, so there is nothing to install
 * and nothing to switch off. The shell falls back to the closed channel, which is what this build
 * is on purpose, not because a flag said so.
 */
object ChannelInstaller {
    fun install(context: Context) = Unit
}
