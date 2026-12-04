/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.ui.composable

import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.text.style.TextOverflow
import android.database.ContentObserver
import android.hardware.display.ColorDisplayManager
import android.media.AudioAttributes
import android.media.AudioDeviceAttributes
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.UserHandle
import android.provider.Settings
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.qs.composefragment.BrightnessLayout
import com.android.systemui.qs.composefragment.VolumeLayout
import com.android.systemui.qs.composefragment.glassSurface
import com.android.systemui.qs.shared.style.glassRim
import com.android.systemui.qs.shared.style.liquidGlassOn
import com.android.systemui.res.R
import com.penguin.systemui.R as PenguinR
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The brightness or volume module opened large, as iOS does on a long press. */
enum class PenguinSliderSheet { None, Brightness, Volume }

object PenguinSliderExpansion {
    var sheet by mutableStateOf(PenguinSliderSheet.None)
}

private val SheetCorner = 32.dp
private val SheetSliderWidth = 112.dp
private val ToggleSize = 56.dp

/** Landscape puts the slider beside its options, as iOS does, so it can stand taller. */
@Composable
private fun sheetLandscape(): Boolean =
    LocalConfiguration.current.let { it.screenWidthDp > it.screenHeightDp }

/**
 * The big slider takes a third of the screen height in portrait and the grid height in landscape.
 */
@Composable
private fun sheetSliderHeight(landscape: Boolean) =
    (LocalConfiguration.current.screenHeightDp * if (landscape) 0.6f else 0.32f)
        .dp
        .coerceIn(140.dp, 320.dp)

@Composable
internal fun PenguinSliderSheetContent(sheet: PenguinSliderSheet) {
    val landscape = sheetLandscape()
    val sliderHeight = sheetSliderHeight(landscape)
    val slider: @Composable () -> Unit = {
        SheetTrack {
            if (sheet == PenguinSliderSheet.Volume) {
                VolumeLayout(
                    enable = true,
                    verticalWidth = SheetSliderWidth,
                    sliderHeight = sliderHeight,
                    capsule = true,
                )
            } else {
                BrightnessLayout(
                    enable = true,
                    verticalWidth = SheetSliderWidth,
                    sliderHeight = sliderHeight,
                    capsule = true,
                )
            }
        }
    }
    val toggles: @Composable () -> Unit = {
        if (sheet == PenguinSliderSheet.Volume) {
            SpatialAudioToggle()
        } else {
            AutoBrightnessToggle()
            NightLightToggle()
        }
    }
    if (landscape) {
        // No card: the label, the slider and its options stand on the blurred panel.
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp, horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                if (sheet == PenguinSliderSheet.Volume) {
                    OutputDeviceLabel()
                } else {
                    Icon(
                        painter = painterResource(R.drawable.lg_glyph_sun_max_fill),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(SideIconSize),
                    )
                }
            }
            slider()
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                Column(
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    toggles()
                }
            }
        }
    } else {
        Column(
            modifier =
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(SheetCorner))
                    .background(glassSurface())
                    .glassRim(RoundedCornerShape(SheetCorner))
                    .padding(vertical = 24.dp, horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            slider()
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) { toggles() }
        }
    }
}

private val SideIconSize = 48.dp

/** Where media plays now, as iOS names the AirPods beside its volume slider. */
@Composable
private fun OutputDeviceLabel() {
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
        onDispose { audio.unregisterAudioDeviceCallback(callback) }
    }
    val external = output?.takeIf { it.type != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
    val name =
        external?.name?.takeIf { it.isNotBlank() }
            ?: stringResource(com.android.settingslib.R.string.media_transfer_this_device_name)
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(
            painter =
                painterResource(
                    if (external != null) R.drawable.ic_headset
                    else R.drawable.lg_glyph_speaker_2_fill
                ),
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(SideIconSize),
        )
        Spacer(Modifier.height(12.dp))
        Text(
            name,
            color = Color.White,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun mediaOutput(audio: AudioManager): AudioDeviceAttributes? =
    try {
        audio
            .getDevicesForAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()
            )
            .firstOrNull()
    } catch (e: SecurityException) {
        null
    }

/** Under Liquid Glass the slider gets its own light track and rim. */
@Composable
private fun SheetTrack(content: @Composable () -> Unit) {
    if (!liquidGlassOn) {
        content()
        return
    }
    val shape = RoundedCornerShape(percent = 50)
    androidx.compose.foundation.layout.Box(
        Modifier.clip(shape)
            .background(Color.White.copy(alpha = 0.14f))
            .border(1.dp, Color.White.copy(alpha = 0.35f), shape)
    ) {
        content()
    }
}

@Composable
private fun SheetToggle(
    @DrawableRes icon: Int,
    label: String,
    state: String,
    on: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Column(
        modifier = Modifier.widthIn(max = 96.dp).alpha(if (enabled) 1f else 0.5f),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        androidx.compose.foundation.layout.Box(
            modifier =
                Modifier.size(ToggleSize)
                    .clip(CircleShape)
                    .background(
                        if (on) MaterialTheme.colorScheme.primary
                        else Color.White.copy(alpha = 0.16f)
                    )
                    .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = label,
                tint = if (on) MaterialTheme.colorScheme.onPrimary else Color.White,
                modifier = Modifier.size(26.dp),
            )
        }
        Spacer(Modifier.height(8.dp))
        Text(label, color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center)
        Text(
            state,
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 11.sp,
            textAlign = TextAlign.Center,
        )
    }
}

/** Reads a setting and reads it again whenever it changes. */
@Composable
private fun rememberSetting(uri: android.net.Uri, read: () -> Int): Int {
    val context = LocalContext.current
    var value by remember { mutableIntStateOf(read()) }
    DisposableEffect(uri) {
        val observer =
            object : ContentObserver(Handler(Looper.getMainLooper())) {
                override fun onChange(selfChange: Boolean) {
                    value = read()
                }
            }
        context.contentResolver.registerContentObserver(uri, false, observer, UserHandle.USER_ALL)
        value = read()
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return value
}

@Composable
private fun AutoBrightnessToggle() {
    val context = LocalContext.current
    val resolver = context.contentResolver
    val mode =
        rememberSetting(Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE)) {
            Settings.System.getIntForUser(
                resolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
                UserHandle.USER_CURRENT,
            )
        }
    val on = mode == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
    SheetToggle(
        icon =
            if (on) R.drawable.ic_qs_brightness_auto_on_new
            else R.drawable.ic_qs_brightness_auto_off_new,
        label = stringResource(PenguinR.string.penguin_sheet_auto_brightness),
        state = stringResource(if (on) PenguinR.string.penguin_sheet_on else PenguinR.string.penguin_sheet_off),
        on = on,
    ) {
        Settings.System.putIntForUser(
            resolver,
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            else Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
            UserHandle.USER_CURRENT,
        )
    }
}

@Composable
private fun NightLightToggle() {
    val context = LocalContext.current
    val colorDisplay = remember { context.getSystemService(ColorDisplayManager::class.java) }
    val activated =
        rememberSetting(Settings.Secure.getUriFor(Settings.Secure.NIGHT_DISPLAY_ACTIVATED)) {
            if (colorDisplay?.isNightDisplayActivated == true) 1 else 0
        }
    val on = activated == 1
    SheetToggle(
        // A plain vector: the QS Night Light icons are animated vectors, which painterResource
        // cannot load (it crashed SystemUI).
        icon = R.drawable.lg_glyph_moon_fill,
        label = stringResource(PenguinR.string.penguin_sheet_night_light),
        state = stringResource(if (on) PenguinR.string.penguin_sheet_on else PenguinR.string.penguin_sheet_off),
        on = on,
        enabled = colorDisplay != null,
    ) {
        colorDisplay?.setNightDisplayActivated(!on)
    }
}

private val MediaAttributes =
    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build()

private class SpatialState(val device: AudioDeviceAttributes?, val available: Boolean, val on: Boolean)

/** Spatial audio for the current media device, set like the volume panel does. */
@Composable
private fun SpatialAudioToggle() {
    val context = LocalContext.current
    val audioManager = remember { context.getSystemService(AudioManager::class.java) }
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf(SpatialState(null, false, false)) }
    suspend fun read(): SpatialState =
        withContext(Dispatchers.IO) {
            val spatializer = audioManager?.spatializer
            val device = audioManager?.getDevicesForAttributes(MediaAttributes)?.firstOrNull()
            if (spatializer == null || device == null) return@withContext SpatialState(null, false, false)
            val available = spatializer.isAvailable && spatializer.isAvailableForDevice(device)
            SpatialState(device, available, available && device in spatializer.compatibleAudioDevices)
        }
    // The output can change while the sheet is open (earbuds connected or taken out).
    LaunchedEffect(Unit) {
        while (true) {
            state = read()
            delay(1000)
        }
    }
    val current = state
    SheetToggle(
        icon = if (current.on) R.drawable.ic_spatial_audio else R.drawable.ic_spatial_audio_off,
        label = stringResource(PenguinR.string.penguin_sheet_spatial_audio),
        state =
            stringResource(
                when {
                    !current.available -> PenguinR.string.penguin_sheet_unavailable
                    current.on -> PenguinR.string.penguin_sheet_on
                    else -> PenguinR.string.penguin_sheet_off
                }
            ),
        on = current.on,
        enabled = current.available,
    ) {
        val device = current.device ?: return@SheetToggle
        scope.launch {
            withContext(Dispatchers.IO) {
                val spatializer = audioManager?.spatializer ?: return@withContext
                if (current.on) spatializer.removeCompatibleAudioDevice(device)
                else spatializer.addCompatibleAudioDevice(device)
            }
            state = read()
        }
    }
}
