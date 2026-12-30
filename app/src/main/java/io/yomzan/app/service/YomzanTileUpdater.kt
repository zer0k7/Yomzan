package io.yomzan.app.service

import android.content.ComponentName
import android.content.Context
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import io.yomzan.app.R
import io.yomzan.app.data.local.preferences.AppLockStore

object YomzanTileUpdater {

    fun updateAll(context: Context) {
        updateScreenTimeTile(context)
        updateZenFocusTile(context)
        updateDataBurnTile(context)
    }

    fun updateScreenTimeTile(context: Context) {
        try {
            TileService.requestListeningState(
                context,
                ComponentName(context, ScreenTimeTileService::class.java)
            )
        } catch (_: Exception) { }
    }

    fun updateZenFocusTile(context: Context) {
        try {
            TileService.requestListeningState(
                context,
                ComponentName(context, ZenFocusTileService::class.java)
            )
        } catch (_: Exception) { }
    }

    fun updateDataBurnTile(context: Context) {
        try {
            TileService.requestListeningState(
                context,
                ComponentName(context, DataBurnTileService::class.java)
            )
        } catch (_: Exception) { }
    }
}

/** Clear a previously published value even if the next usage query would fail. */
internal suspend fun TileService.publishUsageTile(tile: Tile, ready: Boolean): Boolean {
    var redacted = false
    AppLockStore.publish(applicationContext) { hidden ->
        redacted = hidden
        if (hidden) {
            tile.state = Tile.STATE_INACTIVE
            tile.label = getString(R.string.lock_screen)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) tile.subtitle = null
        }
        if (hidden || ready) tile.updateTile()
    }
    return redacted
}
