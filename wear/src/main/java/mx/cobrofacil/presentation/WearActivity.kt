package mx.cobrofacil.presentation

import android.graphics.Bitmap
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.*
import androidx.wear.compose.material.*
import com.google.android.gms.wearable.*
import com.google.zxing.*
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject

class WearActivity : ComponentActivity() {

    private val PRUEBA = false   // false para uso real

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MaterialTheme { Pantalla() } }
    }

    private val http = OkHttpClient()

    private suspend fun crearQr(key: String, monto: Double): Pair<String, String> =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("amount", monto)
                .put("concept", "Cobro reloj")
                .put("expiration", 600)
                .put("numRef", System.currentTimeMillis().toString().takeLast(7))
                .toString()
                .toRequestBody("application/json".toMediaType())
            val req = Request.Builder()
                .url("https://api.pey.mx/codi/qr")
                .header("Authorization", "Bearer $key")
                .post(body)
                .build()
            http.newCall(req).execute().use { r ->
                val txt = r.body?.string().orEmpty()
                android.util.Log.d("PEY", "HTTP ${r.code}: $txt")
                if (!r.isSuccessful) error(txt)
                JSONObject(txt).let { it.optString("id") to it.getString("qrString") }
            }
        }

    private fun bmp(t: String, n: Int = 360): Bitmap {
        val m = QRCodeWriter().encode(t, BarcodeFormat.QR_CODE, n, n, mapOf(EncodeHintType.MARGIN to 1))
        return Bitmap.createBitmap(n, n, Bitmap.Config.RGB_565).also { b ->
            for (x in 0 until n) for (y in 0 until n)
                b.setPixel(x, y, if (m[x, y]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt())
        }
    }

    // Avisa al teléfono; si no hay conexión, Data Layer lo entrega al reconectar.
    private suspend fun avisarTelefono(id: String, monto: Double) {
        runCatching {
            val req = PutDataMapRequest.create("/cobro_reloj/$id").apply {
                dataMap.putString("id", id)
                dataMap.putDouble("a", monto)
                dataMap.putString("o", "Cobro reloj")
                dataMap.putLong("t", System.currentTimeMillis())
            }.asPutDataRequest()
            Wearable.getDataClient(this).putDataItem(req).await()
        }
    }

    @Composable
    fun Pantalla() {
        val prefs = remember { watchPrefs(this) }
        val key = prefs.getString("k", "").orEmpty()
        val paso = if (PRUEBA) 0.01 else 10.0
        val minimo = if (PRUEBA) 0.01 else 10.0
        var monto by remember { mutableStateOf(if (PRUEBA) 0.01 else 100.0) }
        var qr by remember { mutableStateOf<Bitmap?>(null) }
        var estado by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        val textoMonto = "$" + String.format("%.2f", monto)

        Column(
            Modifier.fillMaxSize().padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            when {
                key.isBlank() -> Text(
                    "Abre CobroFácil en tu teléfono y guarda tus datos para activar el reloj.",
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
                qr != null -> {
                    Image(qr!!.asImageBitmap(), "QR", Modifier.size(150.dp))
                    Text(textoMonto, fontSize = 20.sp)
                    Button({ qr = null }) { Text("Listo") }
                }
                else -> {
                    Text("¿Cuánto cobras?", fontSize = 14.sp)
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button({
                            monto = (Math.round((monto - paso) * 100) / 100.0).coerceAtLeast(minimo)
                        }) { Text("−") }
                        Text(textoMonto, fontSize = 26.sp)
                        Button({
                            monto = Math.round((monto + paso) * 100) / 100.0
                        }) { Text("+") }
                    }
                    Button({
                        estado = "Espera..."
                        scope.launch {
                            runCatching { crearQr(key, monto) }
                                .onSuccess { (id, s) ->
                                    qr = bmp(s)
                                    estado = ""
                                    avisarTelefono(id, monto)
                                }
                                .onFailure { e -> estado = e.message ?: "Error" }
                        }
                    }, Modifier.fillMaxWidth()) { Text("Mostrar QR") }
                    if (estado.isNotEmpty()) Text(estado, fontSize = 12.sp)
                }
            }
        }
    }
}