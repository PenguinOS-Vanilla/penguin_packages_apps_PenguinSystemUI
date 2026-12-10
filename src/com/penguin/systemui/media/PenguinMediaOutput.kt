/*
 * SPDX-FileCopyrightText: The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.penguin.systemui.media

import com.android.systemui.CoreStartable
import com.android.systemui.media.dialog.MediaOutputDialogManager
import com.android.systemui.settings.UserTracker
import javax.inject.Inject

/**
 * Opens the audio output switcher (outputs, Bluetooth devices, audio sharing) from Penguin's
 * Compose cards, which have no injection of their own. Unlike the media card's output chip, it
 * needs no media session, so it works when nothing is playing.
 */
object PenguinMediaOutput {
    @Volatile private var dialogManager: MediaOutputDialogManager? = null
    @Volatile private var userTracker: UserTracker? = null

    /** The system output switcher, above the shade it is opened from. Main thread only. */
    fun showSystemOutputs() {
        dialogManager?.createAndShowForSystemRouting(
            userHandle = userTracker?.userHandle,
            aboveStatusBar = true,
        )
    }

    class Startable
    @Inject
    constructor(
        private val dialogManager: MediaOutputDialogManager,
        private val userTracker: UserTracker,
    ) : CoreStartable {
        override fun start() {
            PenguinMediaOutput.dialogManager = dialogManager
            PenguinMediaOutput.userTracker = userTracker
        }
    }
}
