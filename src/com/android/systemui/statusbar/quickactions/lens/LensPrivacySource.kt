/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.privacy.PrivacyItem
import com.android.systemui.privacy.PrivacyItemController
import com.android.systemui.privacy.PrivacyType
import javax.inject.Inject

enum class LensPrivacy { None, Camera, Microphone }

/** Whether an app is using the camera or the microphone. */
@SysUISingleton
class LensPrivacySource @Inject constructor(controller: PrivacyItemController) {
    var current by mutableStateOf(LensPrivacy.None)
        private set

    // The controller only keeps a weak reference to this.
    private val callback =
        object : PrivacyItemController.Callback {
            override fun onPrivacyItemsChanged(privacyItems: List<PrivacyItem>) {
                val active = privacyItems.filterNot { it.paused }.map { it.privacyType }
                current =
                    when {
                        PrivacyType.TYPE_CAMERA in active -> LensPrivacy.Camera
                        PrivacyType.TYPE_MICROPHONE in active -> LensPrivacy.Microphone
                        else -> LensPrivacy.None
                    }
            }
        }

    init {
        controller.addCallback(callback)
    }
}
