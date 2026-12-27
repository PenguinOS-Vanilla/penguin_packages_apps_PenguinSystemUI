/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.popups.ui.compose

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.PhonePaused
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings.POPUP_COLOR_MODE_DEFAULT
import com.android.systemui.statusbar.quickactions.popups.ui.model.CallPopupModel
import com.penguin.systemui.R as PenguinR

private val MenuShape = RoundedCornerShape(38.dp)
private val MenuIconSize = 48.dp
private val MenuIslandGap = 12.dp
private val MenuBlur = 30.dp
private const val MenuGlassTint = 0x8C101014.toInt()

/** The empty island's width against its height on an iPhone. */
private const val IdleIslandAspect = 3.35f

private val AddPeopleBlue = Color(0xFF4DB0F7)
private val RecordRed = Color(0xFFEB4E3D)
private val HoldOrange = Color(0xFFF09A46)

internal val CallPopupModel.hasMenu: Boolean
    get() = onAddPeople != null || onContactCard != null || onRecord != null || onHold != null

/** Lists only what the calling app offers for this call. */
@Composable
internal fun CallIslandMenu(
    call: CallPopupModel,
    name: String,
    stacked: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // The card covers the island, so the menu leaves the bare island in place.
    val showsIsland =
        !stacked && rememberFluidIslandMotion() && rememberIslandCardLayout().topOffset == 0.dp
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (showsIsland) {
            val height = CosIsland.height(rememberDynamicIslandCutoutSpec().holeSize)
            val back = stringResource(PenguinR.string.dynamic_island_call_menu_back)
            Box(
                Modifier.height(height)
                    .width(height * IdleIslandAspect)
                    .background(Color.Black, CircleShape)
                    .pressScale(onClick = onClose)
                    .semantics {
                        role = Role.Button
                        contentDescription = back
                    }
            )
            Box(Modifier.height(MenuIslandGap))
        }
        val glass = islandGlassCards()
        PopupSurface(
            shape = MenuShape,
            // Glass even with the pitch black cards, as on iOS.
            colorMode = if (glass) POPUP_COLOR_MODE_DEFAULT else rememberPopupColorMode(),
            topBlack = false,
            glassTint = MenuGlassTint,
            glassBlur = MenuBlur,
            modifier = Modifier.widthIn(max = CallCardMaxWidth),
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 22.dp)
            ) {
                call.onAddPeople?.let {
                    MenuRow(
                        title = stringResource(PenguinR.string.dynamic_island_call_add_people),
                        onClick = it,
                    ) {
                        MenuGlyph(Icons.Filled.PersonAdd, AddPeopleBlue)
                    }
                }
                call.onContactCard?.let {
                    MenuRow(
                        title = stringResource(PenguinR.string.dynamic_island_call_contact_card),
                        onClick = it,
                    ) {
                        CallAvatar(call, name, MenuIconSize)
                    }
                }
                if (
                    (call.onAddPeople != null || call.onContactCard != null) &&
                        (call.onRecord != null || call.onHold != null)
                ) {
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(horizontal = 36.dp, vertical = 10.dp)
                            .height(0.5.dp)
                            .background(LocalContentColor.current.copy(alpha = 0.22f))
                    )
                }
                call.onRecord?.let { record ->
                    MenuRow(
                        title = stringResource(PenguinR.string.dynamic_island_call_recording),
                        subtitle =
                            stringResource(
                                if (call.recording) PenguinR.string.dynamic_island_call_recording_on
                                else PenguinR.string.dynamic_island_call_recording_off
                            ),
                        onClick = {
                            record()
                            onClose()
                        },
                    ) {
                        RecordGlyph(call.recording)
                    }
                }
                call.onHold?.let { hold ->
                    MenuRow(
                        title =
                            stringResource(
                                if (call.held) PenguinR.string.dynamic_island_call_resume
                                else PenguinR.string.dynamic_island_call_hold
                            ),
                        subtitle =
                            stringResource(
                                if (call.held) PenguinR.string.dynamic_island_call_resume_summary
                                else PenguinR.string.dynamic_island_call_hold_summary
                            ),
                        onClick = {
                            hold()
                            onClose()
                        },
                    ) {
                        MenuGlyph(
                            if (call.held) Icons.Filled.PhoneInTalk else Icons.Filled.PhonePaused,
                            HoldOrange,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(
    title: String,
    onClick: () -> Unit,
    subtitle: String? = null,
    glyph: @Composable () -> Unit,
) {
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .pressScale(pressedScale = 0.96f, onClick = onClick)
                .semantics(mergeDescendants = true) { role = Role.Button }
                .padding(horizontal = 36.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        glyph()
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 19.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Text(
                    it,
                    fontSize = 16.sp,
                    lineHeight = 21.sp,
                    color = LocalContentColor.current.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun MenuGlyph(icon: ImageVector, color: Color) {
    Box(
        Modifier.size(MenuIconSize).background(color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
    }
}

@Composable
private fun RecordGlyph(recording: Boolean) {
    Box(
        Modifier.size(MenuIconSize).border(3.5.dp, LocalContentColor.current, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (recording) {
            Box(Modifier.size(19.dp).background(RecordRed, RoundedCornerShape(5.dp)))
        } else {
            Box(Modifier.size(33.dp).background(RecordRed, CircleShape))
        }
    }
}
