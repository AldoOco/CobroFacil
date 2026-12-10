package mx.cobrofacil.data
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

data class QrResult(val id: String, val qrString: String)

object PeyClient {
    private val http = OkHttpClient()
    suspend fun createQr(apiKey: String, amount: Double, concept: String): QrResult = withContext(Dispatchers.IO) {
        val body = JSONObject().put("amount", amount).put("concept", concept)
            .put("expiration", 600).put("numRef", System.currentTimeMillis().toString().takeLast(7))
            .toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("https://api.pey.mx/codi/qr")
            .header("Authorization", "Bearer $apiKey").post(body).build()
        http.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            android.util.Log.d("PEY", "HTTP ${r.code}: $txt")
            when {
                r.code == 201 || r.isSuccessful -> JSONObject(txt).let { QrResult(it.optString("id"), it.getString("qrString")) }
                //r.code == 400 -> error("Revisa el monto y los datos")
                r.code == 400 -> error("pey dijo: $txt")
                r.code == 429 -> error("Demasiados cobros seguidos. Espera un momento")
                else -> error("El servicio no está disponible. Intenta de nuevo")
            }
        }
    }

    suspend fun estaPagado(apiKey: String, qrId: String): Boolean = withContext(Dispatchers.IO) {
        val req = Request.Builder().url("https://api.pey.mx/transaction/codi/qr/$qrId")
            .header("Authorization", "Bearer $apiKey").build()
        http.newCall(req).execute().use { r ->
            val txt = r.body?.string().orEmpty()
            android.util.Log.d("PEY", "TX ${r.code}: $txt")
            r.isSuccessful && txt.contains("\"id\"")
        }
    }
}