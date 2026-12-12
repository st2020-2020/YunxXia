package app.yunxia.core.data

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf

/** Hand-written dependency container (no DI framework). One instance per process. */
interface DataGraph {
    val accounts: AccountRepository
    val buckets: BucketRepository
    val objects: ObjectRepository
    val transfers: TransferRepository
    val history: HistoryRepository
    val settings: SettingsRepository
    val appLock: AppLock
}

/** Implemented by the Application class so activities and workers can reach the graph. */
interface DataGraphProvider {
    val dataGraph: DataGraph
}

val Context.dataGraph: DataGraph
    get() = (applicationContext as DataGraphProvider).dataGraph

val LocalDataGraph = staticCompositionLocalOf<DataGraph> {
    error("LocalDataGraph not provided")
}

object DataGraphs {
    fun create(context: Context): DataGraph = app.yunxia.core.data.internal.DefaultDataGraph.create(context)
}
