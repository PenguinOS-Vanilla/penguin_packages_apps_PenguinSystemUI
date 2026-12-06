/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.composefragment

import android.media.AudioAttributes
import android.media.AudioDeviceAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.android.systemui.res.R

private val MediaAttributes =
    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()

private val HeadphoneTypes =
    setOf(
        AudioDeviceInfo.TYPE_WIRED_HEADSET,
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
        AudioDeviceInfo.TYPE_USB_HEADSET,
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO,
        AudioDeviceInfo.TYPE_BLE_HEADSET,
        AudioDeviceInfo.TYPE_HEARING_AID,
    )

/** The device media plays to now, followed as devices connect and as the route changes. */
@Composable
fun rememberMediaOutput(): AudioDeviceAttributes? {
    val context = LocalContext.current
    val audio = remember(context) { context.getSystemService(AudioManager::class.java) }
    var output by remember { mutableStateOf(mediaOutput(audio)) }
    DisposableEffect(audio) {
        val callback =
            object : AudioDeviceCallback() {
                override fun onAudioDevicesAdded(added: Array<out AudioDeviceInfo>?) {
                    output = mediaOutput(audio)
                }

                override fun onAudioDevicesRemoved(removed: Array<out AudioDeviceInfo>?) {
                    output = mediaOutput(audio)
                }
            }
        audio.registerAudioDeviceCallback(callback, Handler(Looper.getMainLooper()))
        // Switching between devices that stay connected (the output switcher) adds or removes
        // none of them.
        val routed =
            AudioManager.OnDevicesForAttributesChangedListener { _, devices ->
                output = devices.firstOrNull()
            }
        val listening =
            try {
                audio.addOnDevicesForAttributesChangedListener(
                    MediaAttributes,
                    context.mainExecutor,
                    routed,
                )
                true
            } catch (e: SecurityException) {
                false
            }
        output = mediaOutput(audio)
        onDispose {
            audio.unregisterAudioDeviceCallback(callback)
            if (listening) audio.removeOnDevicesForAttributesChangedListener(routed)
        }
    }
    return output
}

/** Whether media plays to headphones or earphones, wired or wireless, not to a speaker. */
fun AudioDeviceAttributes?.isHeadphones(): Boolean = this != null && type in HeadphoneTypes

/** The media volume glyph: muted, headphones for where media now plays, else the speaker. */
@DrawableRes
fun mediaVolumeIcon(muted: Boolean, headphones: Boolean, @DrawableRes speaker: Int): Int =
    when {
        muted -> R.drawable.ic_volume_off
        headphones -> R.drawable.ic_headset
        else -> speaker
    }

private fun mediaOutput(audio: AudioManager): AudioDeviceAttributes? =
    try {
        audio.getDevicesForAttributes(MediaAttributes).firstOrNull()
    } catch (e: SecurityException) {
        null
    }
