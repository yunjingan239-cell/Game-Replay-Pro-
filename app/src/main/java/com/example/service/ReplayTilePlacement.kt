package com.example.service

import android.app.StatusBarManager
import android.content.ComponentName
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Build
import android.util.Log
import android.widget.Toast
import androidx.annotation.MainThread
import com.example.R
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** Placement in Quick Settings is separate from whether recording is on. */
internal object ReplayTilePlacement {
    enum class State { CHECKING, AVAILABLE, REQUESTING, ADDED }

    private val placement = MutableStateFlow(State.CHECKING)
    val state = placement.asStateFlow()
    // This device's Quick Settings layout must not follow an app backup onto another phone.
    private val disk = CoroutineScope(Dispatchers.IO.limitedParallelism(1))
    private const val FILE = "replay_tile_added"

    fun restore(context: Context) {
        if (placement.value != State.CHECKING) return
        val app = context.applicationContext
        disk.launch {
            val added = try {
                val file = app.noBackupFilesDir.resolve(FILE)
                file.isFile && file.readText() == "1"
            } catch (_: IOException) {
                false
            }
            // A live system callback takes priority over the cached value.
            placement.compareAndSet(State.CHECKING, if (added) State.ADDED else State.AVAILABLE)
        }
    }

    @MainThread
    fun setAdded(context: Context, added: Boolean) {
        val next = if (added) State.ADDED else State.AVAILABLE
        if (placement.value == next) return
        placement.value = next
        val app = context.applicationContext
        disk.launch {
            try {
                app.noBackupFilesDir.resolve(FILE).writeText(if (added) "1" else "0")
            } catch (e: IOException) {
                Log.w("ReplayTilePlacement", "Could not persist tile placement", e)
            }
        }
    }

    @MainThread
    fun requestAdd(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (!placement.compareAndSet(State.AVAILABLE, State.REQUESTING)) return
        val app = context.applicationContext
        fun failed() {
            if (placement.compareAndSet(State.REQUESTING, State.AVAILABLE)) {
                Toast.makeText(app, "可在控制中心编辑快捷开关，添加「游戏回录」", Toast.LENGTH_SHORT).show()
            }
        }
        try {
            val manager = context.getSystemService(StatusBarManager::class.java) ?: return failed()
            manager.requestAddTileService(
                ComponentName(app, ReplayTileService::class.java),
                app.getString(R.string.tile_replay_label),
                Icon.createWithResource(app, R.drawable.ic_qs_replay),
                app.mainExecutor
            ) { result ->
                // onTileAdded/onTileRemoved may already have resolved this request.
                if (placement.value != State.REQUESTING) return@requestAddTileService
                when (result) {
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED,
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED -> setAdded(app, true)
                    StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED -> placement.value = State.AVAILABLE
                    else -> failed()
                }
            }
        } catch (e: RuntimeException) {
            Log.w("ReplayTilePlacement", "Unable to request Quick Settings tile", e)
            failed()
        }
    }
}
