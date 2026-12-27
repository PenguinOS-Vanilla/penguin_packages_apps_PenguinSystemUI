/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.qs.ui.composable

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Icon
import android.net.Uri
import android.os.Bundle
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.ViewConfiguration
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.android.systemui.plugins.ActivityStarter
import com.android.systemui.qs.composefragment.glassSurface
import com.android.systemui.qs.shared.style.glassRim
import com.android.systemui.qs.shared.style.panelPress
import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Long-press panels for system apps' tiles, described by the content provider named in
 * [TilePanels.META_PANEL] through [TilePanels.METHOD_GET] and [TilePanels.METHOD_SELECT].
 */
object TilePanels {
    const val META_PANEL = "com.penguin.systemui.TILE_PANEL"
    const val METHOD_GET = "get_panel"
    const val METHOD_SELECT = "select"
    const val KEY_TITLE = "title"
    const val KEY_SECTIONS = "sections"
    const val KEY_ID = "id"
    const val KEY_ITEMS = "items"
    const val KEY_SELECTED = "selected"
    const val KEY_LABEL = "label"
    const val KEY_ICON = "icon"
    const val KEY_SETTINGS = "settings"
    const val KEY_SECTION = "section"
    const val KEY_ITEM = "item"

    /** Set by the QS panels host, which Dagger builds with SystemUI. */
    var activityStarter: ActivityStarter? = null

    private const val TAG = "PenguinTilePanels"
    private val authorities = ConcurrentHashMap<String, String>()
    private const val NONE = ""

    /** The panel provider of the app tile [spec], or null when it has none. Blocking. */
    fun authority(context: Context, spec: String): String? {
        authorities[spec]?.let { return it.ifEmpty { null } }
        val found = lookup(context, spec)
        authorities[spec] = found ?: NONE
        return found
    }

    private fun lookup(context: Context, spec: String): String? {
        if (!spec.startsWith("custom(") || !spec.endsWith(")")) return null
        val component =
            ComponentName.unflattenFromString(spec.substring(7, spec.length - 1)) ?: return null
        return try {
            val pm = context.packageManager
            val service = pm.getServiceInfo(component, PackageManager.GET_META_DATA)
            val authority = service.metaData?.getString(META_PANEL) ?: return null
            val provider = pm.resolveContentProvider(authority, 0) ?: return null
            val app = provider.applicationInfo
            if (provider.packageName != component.packageName ||
                    app.flags and ApplicationInfo.FLAG_SYSTEM == 0) {
                Log.w(TAG, "Ignoring the panel of $spec: not a system app")
                return null
            }
            authority
        } catch (e: PackageManager.NameNotFoundException) {
            null
        } catch (e: RuntimeException) {
            Log.w(TAG, "Cannot read the panel of $spec", e)
            null
        }
    }

    /** Asks the provider; null when it is gone or fails. Blocking. */
    fun call(context: Context, authority: String, method: String, extras: Bundle? = null): Panel? =
        try {
            context.contentResolver
                .call(Uri.parse("content://$authority"), method, null, extras)
                ?.let { Panel.from(context, it) }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Panel provider $authority failed", e)
            null
        }

    class Item(val id: String, val label: String, val icon: ImageBitmap?)

    class Section(val id: String, val title: String?, val selected: String?, val items: List<Item>)

    class Panel(val title: String, val sections: List<Section>, val settings: PendingIntent?) {
        companion object {
            private const val ICON_PX = 96

            fun from(context: Context, bundle: Bundle): Panel {
                val sections =
                    bundle.getParcelableArrayList(KEY_SECTIONS, Bundle::class.java).orEmpty().map {
                        section ->
                        Section(
                            id = section.getString(KEY_ID).orEmpty(),
                            title = section.getString(KEY_TITLE),
                            selected = section.getString(KEY_SELECTED),
                            items =
                                section.getParcelableArrayList(KEY_ITEMS, Bundle::class.java)
                                    .orEmpty()
                                    .map { item ->
                                        Item(
                                            id = item.getString(KEY_ID).orEmpty(),
                                            label = item.getString(KEY_LABEL).orEmpty(),
                                            icon =
                                                item.getParcelable(KEY_ICON, Icon::class.java)
                                                    ?.let { icon(context, it) },
                                        )
                                    },
                        )
                    }
                return Panel(
                    title = bundle.getString(KEY_TITLE).orEmpty(),
                    sections = sections,
                    settings = bundle.getParcelable(KEY_SETTINGS, PendingIntent::class.java),
                )
            }

            private fun icon(context: Context, icon: Icon): ImageBitmap? =
                runCatching {
                        icon.loadDrawable(context)?.toBitmap(ICON_PX, ICON_PX)?.asImageBitmap()
                    }
                    .getOrNull()
        }
    }
}

/** Which app tile's panel is open over the grid, by its spec. */
object PenguinTilePanelExpansion {
    var spec by mutableStateOf<String?>(null)
}

/** The provider of [spec]'s panel, looked up off the main thread; null while unknown or none. */
@Composable
internal fun rememberTilePanel(spec: String): String? {
    val context = LocalContext.current
    val authority by
        produceState<String?>(null, spec) {
            value = withContext(Dispatchers.IO) { TilePanels.authority(context, spec) }
        }
    return authority
}

/** Opens a panel on a long press of [content], an ordinary tile. */
@Composable
internal fun TilePanelLongPress(onLongPress: () -> Unit, content: @Composable () -> Unit) {
    val outer = LocalViewConfiguration.current
    val haptics = LocalHapticFeedback.current
    val inner =
        remember(outer) {
            object : ViewConfiguration by outer {
                override val longPressTimeoutMillis: Long = 60_000L
            }
        }
    Box(
        Modifier.pointerInput(onLongPress) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val released =
                    withTimeoutOrNull(outer.longPressTimeoutMillis) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) return@withTimeoutOrNull true
                            if ((change.position - down.position).getDistance() >
                                    outer.touchSlop) {
                                return@withTimeoutOrNull true
                            }
                        }
                        @Suppress("UNREACHABLE_CODE")
                        false
                    }
                if (released != null) return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongPress()
                // The rest of the gesture is the panel's, so the tile does not take it as a tap.
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
    ) {
        CompositionLocalProvider(LocalViewConfiguration provides inner) { content() }
    }
}

private val PanelCorner = 32.dp
private val OptionSize = 56.dp
private val OptionWidth = 80.dp
private val OptionGap = 12.dp

@Composable
internal fun PenguinTilePanelContent(spec: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var panel by remember(spec) { mutableStateOf<TilePanels.Panel?>(null) }
    val authority = rememberTilePanel(spec)
    LaunchedEffect(authority) {
        val from = authority ?: return@LaunchedEffect
        panel = withContext(Dispatchers.IO) { TilePanels.call(context, from, TilePanels.METHOD_GET) }
    }
    val shown = panel
    Column(
        modifier =
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(PanelCorner))
                .background(glassSurface())
                .glassRim(RoundedCornerShape(PanelCorner))
                .padding(vertical = 24.dp, horizontal = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            shown?.title.orEmpty(),
            color = Color.White,
            fontSize = 20.sp,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        shown?.sections?.forEach { section ->
            Spacer(Modifier.height(20.dp))
            section.title?.let {
                Text(it, color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
            }
            OptionGrid(section) { item ->
                val from = authority ?: return@OptionGrid
                // Shown picked at once; the provider's answer then settles every section.
                panel = shown.withSelected(section.id, item.id)
                scope.launch {
                    val extras =
                        Bundle().apply {
                            putString(TilePanels.KEY_SECTION, section.id)
                            putString(TilePanels.KEY_ITEM, item.id)
                        }
                    withContext(Dispatchers.IO) {
                            TilePanels.call(context, from, TilePanels.METHOD_SELECT, extras)
                        }
                        ?.let { panel = it }
                }
            }
        }
        shown?.settings?.let { settings ->
            Spacer(Modifier.height(24.dp))
            Box(
                Modifier.panelPress(RoundedCornerShape(percent = 50))
                    .clip(RoundedCornerShape(percent = 50))
                    .background(Color.White.copy(alpha = 0.16f))
                    .clickable {
                        closeExpansions()
                        TilePanels.activityStarter
                            ?.postStartActivityDismissingKeyguard(settings, null)
                    }
                    .padding(horizontal = 24.dp, vertical = 12.dp)
            ) {
                Text(
                    context.getString(com.android.internal.R.string.global_action_settings),
                    color = Color.White,
                    fontSize = 15.sp,
                )
            }
        }
    }
}

private fun TilePanels.Panel.withSelected(section: String, item: String) =
    TilePanels.Panel(
        title,
        sections.map {
            if (it.id == section) TilePanels.Section(it.id, it.title, item, it.items) else it
        },
        settings,
    )

/** The options of [section] in centred rows, as many to a row as the width holds. */
@Composable
private fun OptionGrid(section: TilePanels.Section, onPick: (TilePanels.Item) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val perRow =
            ((maxWidth + OptionGap) / (OptionWidth + OptionGap)).toInt().coerceAtLeast(1)
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            section.items.chunked(perRow).forEach { row ->
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(OptionGap, Alignment.CenterHorizontally),
                ) {
                    row.forEach { item ->
                        Option(item, item.id == section.selected) { onPick(item) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Option(item: TilePanels.Item, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.width(OptionWidth),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.size(OptionSize)
                .panelPress(CircleShape)
                .clip(CircleShape)
                .background(
                    if (selected) MaterialTheme.colorScheme.primary
                    else Color.White.copy(alpha = 0.16f)
                )
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            item.icon?.let {
                Icon(
                    it,
                    contentDescription = item.label,
                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            item.label,
            color = Color.White,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
