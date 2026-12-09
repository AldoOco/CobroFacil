package mx.cobrofacil
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.navigation.compose.*
import androidx.room.Room
import kotlinx.coroutines.launch
import mx.cobrofacil.data.*
import java.text.SimpleDateFormat
import java.util.*
import mx.cobrofacil.sync.WatchSync

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        val db = Room.databaseBuilder(applicationContext, Db::class.java, "db").build()
        val sec = Secure(this)
        setContent {
            MaterialTheme(typography = Typography().run { copy(bodyLarge = bodyLarge.copy(fontSize = 22.sp), titleLarge = titleLarge.copy(fontSize = 30.sp)) }) {
                App(db.dao(), sec)
            }
        }
    }
}

@Composable fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().height(80.dp), enabled = enabled, shape = MaterialTheme.shapes.large) {
        Text(text, fontSize = 26.sp)
    }

@Composable fun App(dao: TxDao, sec: Secure) {
    val nav = rememberNavController()
    NavHost(nav, "inicio") {
        composable("inicio") { Inicio(nav, sec) }
        composable("cobrar") { Cobrar(nav, dao, sec) }
        composable("historial") { Historial(nav, dao) }
        composable("datos") { Datos(nav, sec) }
    }
}

@Composable fun Inicio(nav: androidx.navigation.NavController, sec: Secure) {
    val listo = sec.load().let { it.apiKey.isNotBlank() && it.clabe.isNotBlank() }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
        Text("CobroFácil", style = MaterialTheme.typography.titleLarge)
        if (!listo) {
            Text("Primero registra tus datos para poder cobrar.")
            BigButton("1. Registrar mis datos") { nav.navigate("datos") }
        } else {
            BigButton("💲 Cobrar") { nav.navigate("cobrar") }
            BigButton("📋 Mis cobros") { nav.navigate("historial") }
            OutlinedButton({ nav.navigate("datos") }, Modifier.fillMaxWidth().height(64.dp)) { Text("Mis datos", fontSize = 22.sp) }
        }
    }
}

@Composable fun Cobrar(nav: androidx.navigation.NavController, dao: TxDao, sec: Secure) {
    var monto by remember { mutableStateOf("") }
    var concepto by remember { mutableStateOf("") }
    var qr by remember { mutableStateOf<QrResult?>(null) }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val valor = monto.toDoubleOrNull()

    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (qr == null) {
            Text("¿Cuánto vas a cobrar?", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(monto, { monto = it.filter { c -> c.isDigit() || c == '.' } }, Modifier.fillMaxWidth(),
                prefix = { Text("$", fontSize = 32.sp) }, textStyle = androidx.compose.ui.text.TextStyle(fontSize = 36.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), singleLine = true)
            OutlinedTextField(concepto, { concepto = it }, Modifier.fillMaxWidth(), label = { Text("¿Por qué cobras? (opcional)") })
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            BigButton(if (cargando) "Espera..." else "Mostrar código QR", enabled = !cargando && valor != null && valor > 0) {
                cargando = true; error = null
                scope.launch {
                    runCatching {
                        val c = concepto.ifBlank { "Cobro" }
                        PeyClient.createQr(sec.load().apiKey, valor!!, c).also {
                            dao.insert(Tx(qrId = it.id, amount = valor, concept = c, createdAt = System.currentTimeMillis(), status = "GENERADO", origin = "TELEFONO"))
                        }
                    }.onSuccess { qr = it }.onFailure { error = it.message ?: "No se pudo crear el cobro" }
                    cargando = false
                }
            }
        } else {
            Text("Pide a tu cliente escanear con su app del banco", style = MaterialTheme.typography.titleLarge)
            Text("Total: $${"%.2f".format(valor)}", fontSize = 32.sp)
            Image(qrBitmap(qr!!.qrString).asImageBitmap(), "Código QR", Modifier.fillMaxWidth().aspectRatio(1f))
            BigButton("Listo") { nav.popBackStack() }
        }
        if (qr == null) TextButton({ nav.popBackStack() }) { Text("← Regresar", fontSize = 22.sp) }
    }
}

@Composable fun Historial(nav: androidx.navigation.NavController, dao: TxDao) {
    val lista by dao.all().collectAsState(emptyList())
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX")) }
    Column(Modifier.fillMaxSize().padding(24.dp)) {
        Text("Mis cobros", style = MaterialTheme.typography.titleLarge)
        if (lista.isEmpty()) Text("Todavía no has hecho cobros.", Modifier.padding(top = 16.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(lista) { t ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text("$${"%.2f".format(t.amount)}", fontSize = 28.sp)
                        Text(t.concept); Text(fmt.format(Date(t.createdAt)))
                        Text(if (t.origin == "RELOJ") "Hecho en el reloj ⌚" else "Hecho en el teléfono 📱")
                    }
                }
            }
        }
        TextButton({ nav.popBackStack() }) { Text("← Regresar", fontSize = 22.sp) }
    }
}

@Composable fun Datos(nav: androidx.navigation.NavController, sec: Secure) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var p by remember { mutableStateOf(sec.load()) }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val clabeOk = p.clabe.length == 18
    Column(Modifier.fillMaxSize().padding(24.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Mis datos", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(p.name, { p = p.copy(name = it) }, Modifier.fillMaxWidth(), label = { Text("Tu nombre") })
        OutlinedTextField(p.bank, { p = p.copy(bank = it) }, Modifier.fillMaxWidth(), label = { Text("Tu banco") })
        OutlinedTextField(p.clabe, { p = p.copy(clabe = it.filter(Char::isDigit).take(18)) }, Modifier.fillMaxWidth(),
            label = { Text("CLABE (18 números)") }, isError = p.clabe.isNotEmpty() && !clabeOk,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        OutlinedTextField(p.apiKey, { p = p.copy(apiKey = it.trim()) }, Modifier.fillMaxWidth(), label = { Text("Clave de pey (API key)") })
        BigButton("Guardar", enabled = p.name.isNotBlank() && clabeOk && p.apiKey.isNotBlank()) {
            sec.save(p)
            scope.launch { msg = runCatching { WatchSync.pushProfile(ctx, p) }.fold({ "Guardado ✔ y enviado al reloj" }, { "Guardado ✔ (sin reloj conectado)" }) }
        }
        if (msg.isNotEmpty()) Text(msg)
        TextButton({ nav.popBackStack() }) { Text("← Regresar", fontSize = 22.sp) }
    }
}