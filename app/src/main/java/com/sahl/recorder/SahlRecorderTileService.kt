package com.sahl.recorder

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService

/**
 * Quick Settings Tile for 1-tap start/stop recording directly from the notification shade.
 */
class SahlRecorderTileService : TileService(), RecordingService.Listener {

    override fun onStartListening() {
        super.onStartListening()
        RecordingService.addListener(this)
        updateTile(RecordingService.currentSnapshot)
    }

    override fun onStopListening() {
        RecordingService.removeListener(this)
        super.onStopListening()
    }

    override fun onClick() {
        super.onClick()
        val state = RecordingService.currentSnapshot.state
        if (state != RecordingService.State.IDLE) {
            RecordingService.stop(this)
            return
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            val openApp = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= 34) {
                val pi = android.app.PendingIntent.getActivity(
                    this,
                    501,
                    openApp,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(openApp)
            }
            return
        }

        RecordingService.start(this, SahlUi.qualityPref(this))
    }

    override fun onSnapshot(snapshot: RecordingService.Snapshot) {
        updateTile(snapshot)
    }

    override fun onRecordingSaved(fileName: String) {
        updateTile(RecordingService.currentSnapshot)
    }

    override fun onRecordingError(message: String) {
        updateTile(RecordingService.currentSnapshot)
    }

    private fun updateTile(snap: RecordingService.Snapshot) {
        val tile = qsTile ?: return
        val localized = SahlUi.localize(this)
        val style = SahlUi.numeralStylePref(this)
        when (snap.state) {
            RecordingService.State.IDLE -> {
                tile.state = Tile.STATE_INACTIVE
                tile.label = localized.getString(R.string.tile_label_idle)
                if (Build.VERSION.SDK_INT >= 29) {
                    tile.subtitle = localized.getString(R.string.tile_subtitle_idle)
                }
            }
            RecordingService.State.RECORDING -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = localized.getString(R.string.tile_label_recording)
                if (Build.VERSION.SDK_INT >= 29) {
                    tile.subtitle = TimeFormatter.formatDuration(snap.elapsedMs, style)
                }
            }
            RecordingService.State.PAUSED -> {
                tile.state = Tile.STATE_ACTIVE
                tile.label = localized.getString(R.string.status_paused)
                if (Build.VERSION.SDK_INT >= 29) {
                    tile.subtitle = TimeFormatter.formatDuration(snap.elapsedMs, style)
                }
            }
        }
        tile.updateTile()
    }

    companion object {
        fun refresh(context: Context) {
            runCatching {
                requestListeningState(context, ComponentName(context, SahlRecorderTileService::class.java))
            }
        }
    }
}
