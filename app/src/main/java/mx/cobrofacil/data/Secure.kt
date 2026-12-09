package mx.cobrofacil.data
import android.content.Context
import androidx.security.crypto.*

data class Profile(val name: String = "", val bank: String = "", val clabe: String = "", val apiKey: String = "")

class Secure(ctx: Context) {
    private val sp = EncryptedSharedPreferences.create(ctx, "perfil",
        MasterKey.Builder(ctx).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build(),
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM)
    fun load() = Profile(sp.getString("n","")!!, sp.getString("b","")!!, sp.getString("c","")!!, sp.getString("k","")!!)
    fun save(p: Profile) = sp.edit().putString("n",p.name).putString("b",p.bank).putString("c",p.clabe).putString("k",p.apiKey).apply()
}