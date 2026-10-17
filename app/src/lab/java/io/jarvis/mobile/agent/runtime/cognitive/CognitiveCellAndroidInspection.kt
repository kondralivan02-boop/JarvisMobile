package io.jarvis.mobile.agent.runtime.cognitive

import android.content.Context
import io.jarvis.mobile.cell.LabCellMemory
import io.jarvis.mobile.cell07.MemoryQuery
import io.jarvis.mobile.cell07.MemoryResult
import java.util.concurrent.CompletableFuture

/** Lab-only manual inspection adapter. Intentionally not wired to any UI or live runtime. */
internal object CognitiveCellAndroidInspection {
    fun request(context: Context, query: MemoryQuery): CompletableFuture<MemoryResult> {
        val appContext = context.applicationContext
        return CognitiveCellBridge.inspectReadOnly(
            bridgeFactory = { LabCellMemory.get(appContext).bridge },
            query = query
        )
    }
}
