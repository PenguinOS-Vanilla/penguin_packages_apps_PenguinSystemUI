/*
 * SPDX-FileCopyrightText: 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.keyguard.ui.composable.media

import android.content.Context
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/** Look of the lock screen media player, chosen in Settings. Values match Lunaris. */
enum class LockscreenMediaStyle(val settingValue: Int) {
    DEFAULT(0),
    ALBUM_ART(1),
    ONE_UI(2),
    COS(3);

    companion object {
        const val SETTING = "lockscreen_media_player_style"

        fun fromSetting(value: Int): LockscreenMediaStyle =
            entries.firstOrNull { it.settingValue == value } ?: DEFAULT

        fun read(context: Context): LockscreenMediaStyle =
            fromSetting(
                Settings.System.getIntForUser(
                    context.contentResolver,
                    SETTING,
                    DEFAULT.settingValue,
                    UserHandle.USER_CURRENT,
                )
            )
    }
}

/** The lock screen media player style, updated when the setting changes. */
@Composable
fun rememberLockscreenMediaStyle(): State<LockscreenMediaStyle> {
    val context = LocalContext.current
    val state = remember(context) { mutableStateOf(LockscreenMediaStyle.read(context)) }
    DisposableEffect(context) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    state.value = LockscreenMediaStyle.read(context)
                }
            }
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(LockscreenMediaStyle.SETTING),
            false,
            observer,
            UserHandle.USER_ALL,
        )
        state.value = LockscreenMediaStyle.read(context)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return state
}
