package mx.cobrofacil.sync
import androidx.room.Room
import com.google.android.gms.wearable.*
import kotlinx.coroutines.*
import mx.cobrofacil.data.*

class WatchListener : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        val dao = Room.databaseBuilder(applicationContext, Db::class.java, "db").build().dao()
        events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path?.startsWith(WatchSync.COBRO_RELOJ) == true }
            .forEach {
                val m = DataMapItem.fromDataItem(it.dataItem).dataMap
                CoroutineScope(Dispatchers.IO).launch {
                    dao.insert(Tx(qrId = m.getString("id")!!, amount = m.getDouble("a"), concept = m.getString("o")!!,
                        createdAt = m.getLong("t"), status = "GENERADO", origin = "RELOJ"))
                }
            }
    }
}