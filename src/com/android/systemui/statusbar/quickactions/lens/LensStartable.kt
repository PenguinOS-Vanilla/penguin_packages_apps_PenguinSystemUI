/*
 * Copyright (C) 2026 The PenguinOS Project
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.systemui.statusbar.quickactions.lens

import android.content.Context
import android.graphics.PixelFormat
import android.os.PowerManager
import android.view.Display
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.snapshotFlow
import com.android.systemui.CoreStartable
import com.android.systemui.common.shared.model.Icon
import com.android.systemui.dagger.SysUISingleton
import com.android.systemui.dagger.qualifiers.Application
import com.android.systemui.dagger.qualifiers.Background
import com.android.systemui.keyguard.domain.interactor.KeyguardInteractor
import com.android.systemui.statusbar.notification.domain.interactor.ActiveNotificationsInteractor
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings.observeDynamicIslandInt
import com.android.systemui.statusbar.quickactions.popups.shared.DynamicIslandFeatureSettings.readDynamicIslandInt
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupChipModel
import com.android.systemui.statusbar.quickactions.popups.ui.model.PopupContentModel
import com.android.systemui.statusbar.quickactions.popups.ui.viewmodel.DynamicIslandChipsViewModelStore
import com.penguin.systemui.R as PenguinR
import javax.inject.Inject
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Shows the lens heads-up and the always-on ring in windows of their own. */
@SysUISingleton
class LensStartable
@Inject
constructor(
    @Application private val context: Context,
    @Application private val scope: CoroutineScope,
    @Background private val background: CoroutineDispatcher,
    private val windowManager: WindowManager,
    private val chipsStore: DynamicIslandChipsViewModelStore,
    private val keyguardInteractor: KeyguardInteractor,
    private val notifications: ActiveNotificationsInteractor,
) : CoreStartable {

    private val wakeLock by lazy {
        context
            .getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SystemUI:LensRing")
    }
    private val iconColors = mutableMapOf<String, Int>()

    override fun start() {
        scope.launch {
            combine(
                    observeDynamicIslandInt(context, LensSettings.STYLE, 0),
                    observeDynamicIslandInt(context, LensSettings.ENGINE, 0),
                    observeDynamicIslandInt(context, LensSettings.ISLAND, 0),
                    observeDynamicIslandInt(context, LensSettings.AOD, 1),
                ) { style, engine, island, aod ->
                    val lens = style == LensSettings.STYLE_LENS && engine == 0 && island != 0
                    lens to (lens && aod != 0)
                }
                .distinctUntilChanged()
                .collectLatest { (lens, aod) ->
                    if (!lens) return@collectLatest
                    coroutineScope {
                        launch { showAlerts() }
                        if (aod) launch { showAlwaysOnRing() }
                    }
                }
        }
    }

    private suspend fun showAlerts() {
        val model = chipsStore.forDisplay(Display.DEFAULT_DISPLAY)
        var view: LensAlertView? = null
        var current: PopupChipModel.Shown? = null
        val seen = LinkedHashMap<String, Long>()

        fun close() {
            view?.let { windowManager.removeViewImmediate(it) }
            view = null
            current?.onPopupHidden?.invoke()
            current = null
        }

        try {
            snapshotFlow { model.lensAlerts }
                .collect { alerts ->
                    if (current != null && alerts.none { it.chipId == current?.chipId }) {
                        view?.dismiss()
                    }
                    val next =
                        alerts.firstOrNull { seen[it.chipId.value] != it.autoPopupRequest }
                            ?: return@collect
                    alerts.forEach { seen[it.chipId.value] = it.autoPopupRequest ?: 0L }
                    while (seen.size > MAX_SEEN) seen.remove(seen.keys.first())
                    val alert = next.toAlert() ?: return@collect
                    if (current?.chipId != next.chipId) current?.onPopupHidden?.invoke()
                    current = next
                    next.onPopupShown()
                    val cord =
                        context.contentResolver.readDynamicIslandInt(LensSettings.ALERT, 0) ==
                            LensSettings.ALERT_CORD
                    val shown =
                        view
                            ?: LensAlertView(context, scope, ::close).also {
                                windowManager.addView(it, alertParams())
                                view = it
                            }
                    // The first layout brings the cutout.
                    if (shown.isLaidOut) shown.show(alert, cord)
                    else shown.post { shown.show(alert, cord) }
                }
        } finally {
            close()
        }
    }

    private fun PopupChipModel.Shown.toAlert(): LensAlert? {
        val event = popupContent as? PopupContentModel.SystemEvent ?: return null
        val openLabel = context.getString(PenguinR.string.dynamic_island_event_open)
        val icon = (event.icon as? Icon.Loaded) ?: (icons.firstOrNull()?.icon as? Icon.Loaded)
        return LensAlert(
            id = chipId.value,
            icon = icon?.drawable,
            title = event.title,
            source =
                listOfNotNull(event.appName, context.getString(PenguinR.string.lens_alert_now))
                    .filter { it.isNotBlank() }
                    .joinToString(" · "),
            text = event.text,
            actions = event.actions.filter { it.label != openLabel },
            onOpen = event.actions.lastOrNull { it.label == openLabel }?.onClick,
        )
    }

    private suspend fun showAlwaysOnRing() {
        var view: LensAodView? = null

        fun close() {
            view?.let { windowManager.removeViewImmediate(it) }
            view = null
        }

        val colors =
            notifications.topLevelRepresentativeNotifications
                .map { list ->
                    list
                        .filterNot {
                            it.isAmbient ||
                                it.isSilent ||
                                it.isSuppressedFromStatusBar ||
                                it.isRowDismissed ||
                                it.isForegroundService
                        }
                        .sortedByDescending { it.whenTime }
                        .map { it.packageName }
                        .distinct()
                        .mapNotNull(::colorFor)
                }
                .flowOn(background)
        try {
            coroutineScope {
                launch {
                    combine(keyguardInteractor.isDozing, colors) { dozing, list ->
                            if (dozing) list else emptyList()
                        }
                        .distinctUntilChanged()
                        .collect { list ->
                            if (list.isEmpty()) {
                                close()
                                return@collect
                            }
                            val ring =
                                view
                                    ?: LensAodView(context).also {
                                        windowManager.addView(it, ringParams())
                                        view = it
                                    }
                            wakeLock.acquire(LensAodView.BREATHE_MILLIS + 500)
                            ring.show(list)
                        }
                }
                launch { keyguardInteractor.dozeTimeTick.collect { view?.nudge() } }
            }
        } finally {
            close()
        }
    }

    private fun colorFor(packageName: String): Int? =
        iconColors[packageName]
            ?: runCatching {
                    LensAodView.colorOf(context.packageManager.getApplicationIcon(packageName))
                }
                .getOrNull()
                ?.also { iconColors[packageName] = it }

    private fun alertParams() =
        params(
            "PenguinLensAlert",
            ALERT_HEIGHT_DP,
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
        )

    private fun ringParams() =
        params("PenguinLensRing", RING_HEIGHT_DP, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)

    private fun params(name: String, heightDp: Int, extraFlags: Int) =
        WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                (heightDp * context.resources.displayMetrics.density).toInt(),
                WindowManager.LayoutParams.TYPE_NAVIGATION_BAR_PANEL,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED or
                    extraFlags,
                PixelFormat.TRANSLUCENT,
            )
            .apply {
                gravity = Gravity.TOP
                title = name
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
                setFitInsetsTypes(0)
                setTrustedOverlay()
                privateFlags =
                    privateFlags or
                        WindowManager.LayoutParams.SYSTEM_FLAG_SHOW_FOR_ALL_USERS or
                        WindowManager.LayoutParams.PRIVATE_FLAG_NO_MOVE_ANIMATION
            }

    private companion object {
        const val ALERT_HEIGHT_DP = 420
        const val RING_HEIGHT_DP = 80
        const val MAX_SEEN = 50
    }
}
