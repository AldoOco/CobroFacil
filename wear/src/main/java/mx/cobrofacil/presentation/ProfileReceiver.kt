package mx.cobrofacil.presentation
import android.content.Context
import androidx.security.crypto.*
import com.google.android.gms.wearable.*

fun watchPrefs(ctx: Context) = EncryptedSharedPreferences.create(ctx, "perfil",
    MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)

class ProfileReceiver : WearableListenerService() {
    override fun onDataChanged(events: DataEventBuffer) {
        events.filter { it.type == DataEvent.TYPE_CHANGED && it.dataItem.uri.path == "/perfil" }.forEach {
            val m = DataMapItem.fromDataItem(it.dataItem).dataMap
            watchPrefs(this).edit().putString("n", m.getString("n")).putString("k", m.getString("k")).apply()
        }
    }
}