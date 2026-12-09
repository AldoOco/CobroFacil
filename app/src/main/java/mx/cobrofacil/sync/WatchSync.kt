package mx.cobrofacil.sync
import android.content.Context
import com.google.android.gms.wearable.*
import mx.cobrofacil.data.Profile
import kotlinx.coroutines.tasks.await

object WatchSync {
    const val PERFIL = "/perfil"
    const val COBRO_RELOJ = "/cobro_reloj"
    suspend fun pushProfile(ctx: Context, p: Profile) {
        val req = PutDataMapRequest.create(PERFIL).apply {
            dataMap.putString("n", p.name); dataMap.putString("b", p.bank)
            dataMap.putString("c", p.clabe); dataMap.putString("k", p.apiKey)
            dataMap.putLong("t", System.currentTimeMillis())
        }.asPutDataRequest().setUrgent()
        Wearable.getDataClient(ctx).putDataItem(req).await()
    }
}