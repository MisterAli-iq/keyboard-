package com.example.overlay

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import com.example.R
import com.example.engine.MrCapturedTextBridge
import com.example.engine.MrOverlayActions

/**
 * Android Quick Settings Tile (مركز التحكم / لوحة التحكم السريعة) for toggling the floating
 * Mr in-place translation box from anywhere on the device — even when the keyboard is closed —
 * without keeping a persistent button in the notification shade.
 */
@RequiresApi(Build.VERSION_CODES.N)
class MrQuickSettingsTileService : TileService() {

    override fun onTileAdded() {
        super.onTileAdded()
        syncTileUi()
    }

    override fun onStartListening() {
        super.onStartListening()
        syncTileUi()
    }

    override fun onClick() {
        super.onClick()
        val currentlyPinned = MrCapturedTextBridge.floatingPinned.value
        if (currentlyPinned) {
            MrFloatingCaptureService.sendAction(this, MrOverlayActions.ACTION_UNPIN_FLOATING)
            updateTileState(isActive = false)
            return
        }

        if (!Settings.canDrawOverlays(this)) {
            val permIntent = MrCapturePermissionActivity.createIntent(
                context = this,
                requestOverlay = true,
                requestMediaProjection = !MrCapturedTextBridge.hasAnyScreenCapturePermission(),
                requestNotifications = false,
                followupAction = MrOverlayActions.ACTION_TOGGLE_FROM_NOTIFICATION,
                keepFloatingAfterCapture = true
            )
            launchPermissionActivityAndCollapse(permIntent)
            return
        }

        MrFloatingCaptureService.sendAction(this, MrOverlayActions.ACTION_TOGGLE_FROM_NOTIFICATION)
        updateTileState(isActive = true)
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun launchPermissionActivityAndCollapse(intent: Intent) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val pi = PendingIntent.getActivity(
                this,
                2107,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching { startActivityAndCollapse(pi) }
                .onFailure { runCatching { startActivity(intent) } }
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }.onFailure {
                runCatching { startActivity(intent) }
            }
        }
    }

    private fun syncTileUi() {
        updateTileState(isActive = MrCapturedTextBridge.floatingPinned.value)
    }

    private fun updateTileState(isActive: Boolean) {
        val tile = qsTile ?: return
        tile.label = getString(R.string.mr_qs_tile_label)
        tile.icon = Icon.createWithResource(this, R.drawable.ic_launcher_monochrome)
        tile.state = if (isActive) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = if (isActive) "مفعّل" else "إظهار المربع"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            tile.stateDescription = if (isActive) "مربع الترجمة العائم ظاهر" else "مربع الترجمة العائم مخفي"
        }
        runCatching { tile.updateTile() }
    }

    companion object {
        fun componentName(context: Context): ComponentName =
            ComponentName(context.applicationContext, MrQuickSettingsTileService::class.java)

        fun requestTileSync(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return
            runCatching {
                requestListeningState(context.applicationContext, componentName(context))
            }
        }

        /**
         * Requests Android 13+ Control Center / Quick Settings to add the Mr Floating Translation tile
         * directly into the system Quick Settings panel. Falls back to clear user guidance on older OS versions.
         */
        fun requestAddToControlCenter(
            context: Context,
            onFeedback: (String) -> Unit = {}
        ) {
            val appCtx = context.applicationContext
            requestTileSync(appCtx)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val sbm = appCtx.getSystemService(StatusBarManager::class.java)
                if (sbm != null) {
                    val label = runCatching { appCtx.getString(R.string.mr_qs_tile_label) }
                        .getOrDefault("ترجمة Mr")
                    val icon = Icon.createWithResource(appCtx, R.drawable.ic_launcher_monochrome)
                    val started = runCatching {
                        sbm.requestAddTileService(
                            componentName(appCtx),
                            label,
                            icon,
                            appCtx.mainExecutor
                        ) { resultCode ->
                            val msg = when (resultCode) {
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                                    "تمت إضافة زر (ترجمة Mr) إلى مركز التحكم ✓"
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                                    "زر (ترجمة Mr) موجود بالفعل في مركز التحكم ✓"
                                StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED ->
                                    "لم تتم الإضافة • يمكنك إضافته من تعديل مركز التحكم"
                                else ->
                                    "اسحب مركز التحكم واضغط تعديل لإضافة زر (ترجمة Mr)"
                            }
                            onFeedback(msg)
                        }
                    }.isSuccess
                    if (started) return
                }
            }

            onFeedback("اسحب مركز التحكم من الأعلى واضغط تعديل لإضافة زر (ترجمة Mr)")
        }
    }
}
