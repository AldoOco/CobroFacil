package mx.cobrofacil
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.*
import androidx.navigation.compose.*
import androidx.room.Room
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mx.cobrofacil.data.*
import java.text.SimpleDateFormat
import java.util.*
import mx.cobrofacil.sync.WatchSync

const val VIGENCIA_MS = 600_000L

class MainActivity : ComponentActivity() {
    override fun onCreate(s: Bundle?) {
        super.onCreate(s)
        enableEdgeToEdge()
        val db = Room.databaseBuilder(applicationContext, Db::class.java, "db").build()
        val sec = Secure(this)
        setContent {
            CobroTheme { App(db.dao(), sec) }
        }
    }
}

@Composable fun CobroTheme(content: @Composable () -> Unit) {
    val oscuro = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val colores = when {
        Build.VERSION.SDK_INT >= 31 -> if (oscuro) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        oscuro -> darkColorScheme()
        else -> lightColorScheme()
    }
    val tipos = Typography().run { copy(bodyLarge = bodyLarge.copy(fontSize = 22.sp), titleLarge = titleLarge.copy(fontSize = 30.sp)) }
    MaterialTheme(colorScheme = colores, typography = tipos) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            content()
        }
    }
}

fun cuentaOculta(clabe: String) = "*****" + clabe.takeLast(4)
fun pesos(v: Double) = "$" + String.format("%.2f", v)

@Composable fun BigButton(text: String, enabled: Boolean = true, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().height(80.dp), enabled = enabled, shape = MaterialTheme.shapes.large) {
        Text(text, fontSize = 26.sp)
    }

@Composable fun Pantalla(
    titulo: String, onAtras: (() -> Unit)? = null, scroll: Boolean = true,
    contenido: @Composable ColumnScope.() -> Unit
) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp)) {
        Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.CenterStart) {
            if (onAtras != null) TextButton(onAtras) { Text("← Regresar", fontSize = 22.sp) }
        }
        Text(titulo, style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))
        val m = if (scroll) Modifier.weight(1f).verticalScroll(rememberScrollState()) else Modifier.weight(1f)
        Column(m.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp), content = contenido)
    }
}

@Composable fun Etiqueta(nombre: String, valor: String) {
    Column { Text(nombre, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant); Text(valor, fontSize = 20.sp) }
}

fun estadoTexto(s: String) = when (s) {
    "PAGADO" -> "✔ Pagado"
    "VENCIDO" -> "✖ No concretado (venció)"
    "CANCELADO" -> "✖ No concretado (cancelado)"
    else -> "⏳ Pendiente"
}

@Composable fun App(dao: TxDao, sec: Secure) {
    val nav = rememberNavController()
    NavHost(nav, "inicio") {
        composable("inicio") { Inicio(nav, sec) }
        composable("cobrar") { Cobrar(nav, dao, sec) }
        composable("historial") { Historial(nav, dao, sec) }
        composable("datos") { Datos(nav, sec) }
    }
}

@Composable fun Inicio(nav: androidx.navigation.NavController, sec: Secure) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    val listo = sec.load().let { it.apiKey.isNotBlank() && it.clabe.isNotBlank() }
    Pantalla("CobroFácil", null, scroll = false) {
        Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
            if (!listo) {
                Text("Primero registra tus datos para poder cobrar.")
                BigButton("1. Registrar mis datos") { nav.navigate("datos") }
            } else {
                BigButton("💲 Cobrar") { nav.navigate("cobrar") }
                BigButton("📋 Mis cobros") { nav.navigate("historial") }
                OutlinedButton({
                    scope.launch {
                        msg = runCatching { WatchSync.pushProfile(ctx, sec.load()) }
                            .fold({ "Reloj sincronizado ✔" }, { "No se encontró el reloj conectado" })
                    }
                }, Modifier.fillMaxWidth().height(64.dp)) { Text("⌚ Sincronizar reloj", fontSize = 22.sp) }
                OutlinedButton({ nav.navigate("datos") }, Modifier.fillMaxWidth().height(64.dp)) { Text("Mis datos", fontSize = 22.sp) }
                if (msg.isNotEmpty()) Text(msg)
            }
        }
    }
}

@Composable fun Cobrar(nav: androidx.navigation.NavController, dao: TxDao, sec: Secure) {
    var monto by remember { mutableStateOf("") }
    var concepto by remember { mutableStateOf("") }
    var qr by remember { mutableStateOf<QrResult?>(null) }
    var montoUsado by remember { mutableStateOf(0.0) }
    var conceptoUsado by remember { mutableStateOf("") }
    var pagado by remember { mutableStateOf(false) }
    var cargando by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val valor = monto.toDoubleOrNull()

    fun cancelar() {
        val q = qr
        scope.launch {
            if (q != null && !pagado) dao.setStatus(q.id, "CANCELADO")
            nav.popBackStack()
        }
    }
    BackHandler(enabled = qr != null) { cancelar() }

    LaunchedEffect(qr) {
        val q = qr ?: return@LaunchedEffect
        val key = sec.load().apiKey
        val fin = System.currentTimeMillis() + VIGENCIA_MS
        while (System.currentTimeMillis() < fin && !pagado) {
            delay(3000)
            if (runCatching { PeyClient.estaPagado(key, q.id) }.getOrDefault(false)) {
                dao.setStatus(q.id, "PAGADO"); pagado = true
            }
        }
        if (!pagado) dao.setStatus(q.id, "VENCIDO")
    }

    Pantalla(if (qr == null) "¿Cuánto vas a cobrar?" else if (pagado) "¡Pago recibido! ✔" else "Pide a tu cliente escanear con su app del banco",
        onAtras = { if (qr == null) nav.popBackStack() else cancelar() }) {
        if (qr == null) {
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
                            montoUsado = valor; conceptoUsado = c
                        }
                    }.onSuccess { qr = it }.onFailure { error = it.message ?: "No se pudo crear el cobro" }
                    cargando = false
                }
            }
        } else {
            Image(qrBitmap(qr!!.qrString).asImageBitmap(), "Código QR", Modifier.fillMaxWidth().aspectRatio(1f))
            Etiqueta("Folio", qr!!.id)
            Etiqueta("Monto", pesos(montoUsado))
            Etiqueta("Concepto", conceptoUsado)
            Etiqueta("Cuenta", cuentaOculta(sec.load().clabe))
            if (pagado) BigButton("Listo") { nav.popBackStack() }
            else OutlinedButton({ cancelar() }, Modifier.fillMaxWidth().height(64.dp)) { Text("Cancelar cobro", fontSize = 22.sp) }
        }
    }
}

@Composable fun Historial(nav: androidx.navigation.NavController, dao: TxDao, sec: Secure) {
    val lista by dao.all().collectAsState(emptyList())
    val fmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("es", "MX")) }
    var sel by remember { mutableStateOf<Tx?>(null) }

    LaunchedEffect(lista.map { it.qrId to it.status }) {
        val key = sec.load().apiKey
        lista.filter { it.status == "GENERADO" }.forEach { t ->
            val ok = runCatching { PeyClient.estaPagado(key, t.qrId) }.getOrDefault(false)
            when {
                ok -> dao.setStatus(t.qrId, "PAGADO")
                System.currentTimeMillis() > t.createdAt + VIGENCIA_MS -> dao.setStatus(t.qrId, "VENCIDO")
            }
        }
    }

    Pantalla("Mis cobros", { nav.popBackStack() }, scroll = false) {
        if (lista.isEmpty()) Text("Todavía no has hecho cobros.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            items(lista) { t ->
                Card(Modifier.fillMaxWidth().clickable { sel = t }) {
                    Column(Modifier.padding(16.dp)) {
                        Text(pesos(t.amount), fontSize = 28.sp)
                        Text(estadoTexto(t.status))
                        Text(t.concept); Text(fmt.format(Date(t.createdAt)))
                        Text(if (t.origin == "RELOJ") "Hecho en el reloj ⌚" else "Hecho en el teléfono 📱")
                    }
                }
            }
        }
    }

    sel?.let { t ->
        AlertDialog(onDismissRequest = { sel = null },
            confirmButton = { TextButton({ sel = null }) { Text("Cerrar") } },
            title = { Text("Detalle del cobro") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Etiqueta("Estado", estadoTexto(t.status))
                    Etiqueta("Folio", t.qrId)
                    Etiqueta("Monto", pesos(t.amount))
                    Etiqueta("Concepto", t.concept)
                    Etiqueta("Cuenta", cuentaOculta(sec.load().clabe))
                }
            })
    }
}

@Composable fun Datos(nav: androidx.navigation.NavController, sec: Secure) {
    val ctx = LocalContext.current
    var p by remember { mutableStateOf(sec.load()) }
    var msg by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val clabeOk = p.clabe.length == 18
    Pantalla("Mis datos", { nav.popBackStack() }) {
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
    }
}