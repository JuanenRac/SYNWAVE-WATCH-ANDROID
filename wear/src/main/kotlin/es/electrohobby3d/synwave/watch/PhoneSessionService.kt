// =============================================================================
// SYNWAVE - PhoneSessionService.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.WearableListenerService
import synwave.watch.HANDOFF_PATH
import synwave.watch.REVOKE_AT
import synwave.watch.REVOKE_PATH
import synwave.watch.receiveHandoff
import synwave.watch.receiveRevocation

/** Counts what the phone has changed, so that an open screen reads the store again. */
internal object PhoneChanges {
    var count by mutableIntStateOf(0)
}

/**
 * Listens to the phone. The Data Layer only delivers what an application with the same identifier and signature sends,
 * on a paired device. Nothing received is written to any log.
 */
class PhoneSessionService : WearableListenerService() {
    override fun onRequest(nodeId: String, path: String, request: ByteArray): Task<ByteArray>? {
        if (path != HANDOFF_PATH) return null
        val kept = receiveHandoff(request, Store(applicationContext))
        if (kept) {
            Alerts.sessionChanged(applicationContext)
            PhoneChanges.count++
        }
        return Tasks.forResult(byteArrayOf(if (kept) 1 else 0))
    }

    override fun onDataChanged(dataEvents: DataEventBuffer) {
        for (event in dataEvents) {
            if (event.type != DataEvent.TYPE_CHANGED || event.dataItem.uri.path != REVOKE_PATH) continue
            val at = DataMapItem.fromDataItem(event.dataItem).dataMap.getLong(REVOKE_AT)
            if (receiveRevocation(at, Store(applicationContext))) {
                Alerts.sessionChanged(applicationContext)
                PhoneChanges.count++
            }
        }
    }
}
