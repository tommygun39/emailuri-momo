package ro.momo.emailuri

import android.app.DatePickerDialog
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.Locale

// ---------- Culori ----------
private val Fundal = Color(0xFFF3F5F9)
private val Alb = Color.White
private val TextPrincipal = Color(0xFF151A2D)
private val Gri = Color(0xFF6B7280)
private val GriDeschis = Color(0xFFE5E7EB)
private val Rosu = Color(0xFFDC2626)
private val RosuFundal = Color(0xFFFDECEC)
private val Portocaliu = Color(0xFFD97706)
private val PortocaliuFundal = Color(0xFFFEF3E2)
private val Verde = Color(0xFF15803D)
private val VerdeFundal = Color(0xFFE7F6EC)
private val CuloareFirma = Color(0xFF2557D6)
private val CuloarePersonal = Color(0xFF0E8A78)

/** Paginile aplicației. */
sealed class Pagina {
    object Acasa : Pagina()
    object DePlatit : Pagina()
    object Platite : Pagina()
    object Remindere : Pagina()
    object Masina : Pagina()
    object Reinnoiri : Pagina()
    object DeVerificat : Pagina()
    object Blocati : Pagina()
    data class Categ(val cheie: String, val nume: String, val icon: String) : Pagina()
    data class Lista(val tip: String, val titlu: String, val icon: String) : Pagina()
    data class Citire(val id: String, val titlu: String, val inapoi: Pagina) : Pagina()
    data class Fisier(val titlu: String, val param: Map<String, String>, val inapoi: Pagina) : Pagina()
}

class MainActivity : ComponentActivity() {

    private val versiuneConfig = mutableIntStateOf(0)
    private val paginaStare = mutableStateOf<Pagina>(Pagina.Acasa)
    private val pdfCitire = mutableStateOf("")

    private val semnalReincarcare = mutableIntStateOf(0)

    private val scopeApp = kotlinx.coroutines.MainScope()

    // ----- „Anulează” după o acțiune (4 secunde) -----
    private val mesajAnulare = mutableStateOf<String?>(null)
    private var deRestaurat: (() -> Unit)? = null
    private var deExecutat: (() -> Unit)? = null
    private var tokenAnulare = 0

    private fun cuAnulare(mesaj: String, restaurare: () -> Unit, executa: () -> Unit) {
        executaAcum()
        val tok = ++tokenAnulare
        mesajAnulare.value = mesaj; deRestaurat = restaurare; deExecutat = executa
        scopeApp.launch { kotlinx.coroutines.delay(4000); if (tok == tokenAnulare) executaAcum() }
    }

    private fun executaAcum() {
        val x = deExecutat
        deExecutat = null; deRestaurat = null; mesajAnulare.value = null
        x?.invoke()
    }

    private fun anuleaza() {
        tokenAnulare++
        val r = deRestaurat
        deExecutat = null; deRestaurat = null; mesajAnulare.value = null
        r?.invoke()
    }

    override fun onStop() { executaAcum(); super.onStop() }

    /** Trimite o acțiune la server în fundal (ecranul e deja schimbat), apoi reîmprospătează. */
    private fun trimite(c: Cont, param: Map<String, String>, mesaj: String?) {
        if (mesaj != null) toast(mesaj)
        scopeApp.launch {
            try { withContext(Dispatchers.IO) { Api.actiune(c, param) }; semnalReincarcare.intValue++ }
            catch (e: Exception) { toast("Nu s-a salvat: ${e.message}") }
        }
    }

    /** Scoate un email din listele ținute minte (după Rezolvat / Blocat). */
    private fun scoateDinListe(cont: Cont, id: String) {
        Memorie.categorii.keys.filter { it.startsWith(cont.cheie + "/") }.forEach { k ->
            Memorie.categorii[k] = Memorie.categorii[k]!!.filter { it.id != id }
        }
    }

    /** Deschide un PDF / atașament direct în aplicație. */
    private var contActiv: Cont? = null
    private val seDeschide = mutableStateOf(false)

    /** Deschide PDF-ul / atașamentul direct în aplicația aleasă pe telefon (Drive, Adobe...).
     *  Se descarcă o singură dată și rămâne pe telefon, ca să nu consume date a doua oară. */
    private fun deschideFisier(@Suppress("UNUSED_PARAMETER") titlu: String, param: Map<String, String>) {
        val c = contActiv ?: return
        val cheie = c.cheie + "/" + param.toString()
        val pref = getSharedPreferences("fisiere", Context.MODE_PRIVATE)
        val salvat = pref.getString(cheie, null)?.split("|", limit = 2)
        if (salvat != null && salvat.size == 2) {
            val f = java.io.File(salvat[0])
            if (f.exists() && f.length() > 0) { deschideExtern(f, salvat[1]); return }
        }
        if (seDeschide.value) return
        seDeschide.value = true
        scopeApp.launch {
            try {
                val dir = java.io.File(cacheDir, "atasamente/" + Integer.toHexString(cheie.hashCode()))
                val (f, mime) = withContext(Dispatchers.IO) { Api.fisier(c, param, dir) }
                val tip = when {
                    mime.isNotBlank() && mime != "application/octet-stream" -> mime
                    f.name.lowercase().endsWith(".pdf") -> "application/pdf"
                    else -> android.webkit.MimeTypeMap.getSingleton()
                        .getMimeTypeFromExtension(f.extension.lowercase()) ?: "*/*"
                }
                pref.edit().putString(cheie, f.absolutePath + "|" + tip).apply()
                deschideExtern(f, tip)
            } catch (e: Exception) {
                toast("Nu am putut deschide fișierul: ${e.message}")
            } finally { seDeschide.value = false }
        }
    }

    /** Șterge fișierele descărcate mai vechi de 60 de zile, ca telefonul să nu se umple. */
    private fun curataFisiereVechi() {
        try {
            val limita = System.currentTimeMillis() - 60L * 24 * 3600 * 1000
            java.io.File(cacheDir, "atasamente").walkBottomUp().forEach { f ->
                if (f.isFile && f.lastModified() < limita) f.delete()
                else if (f.isDirectory && (f.list()?.isEmpty() == true)) f.delete()
            }
        } catch (e: Exception) { }
    }

    /** Deschide emailul direct în aplicație (nu în Gmail / browser). */
    private fun citesteEmail(id: String, titlu: String, pdf: String = "") {
        if (id.isBlank()) return
        pdfCitire.value = pdf
        val cur = paginaStare.value
        paginaStare.value = Pagina.Citire(id, titlu, if (cur is Pagina.Citire) cur.inapoi else cur)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        trateazaLink(intent)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = CuloareFirma, background = Fundal, surface = Alb)) {
                Surface(Modifier.fillMaxSize(), color = Fundal) {
                    Box(Modifier.fillMaxSize().systemBarsPadding()) { Aplicatie(versiuneConfig.intValue) }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        trateazaLink(intent)
    }

    private fun trateazaLink(intent: Intent?) {
        val nume = Config.dinLink(this, intent?.data) ?: return
        toast("Cont conectat: $nume")
        versiuneConfig.intValue++
    }

    // =====================================================================
    //  STRUCTURA
    // =====================================================================

    @Composable
    private fun Aplicatie(versiuneCfg: Int) {
        val ctx = this
        val scope = rememberCoroutineScope()
        var conturi by remember(versiuneCfg) { mutableStateOf(Config.conturi(ctx)) }
        var selectat by remember { mutableIntStateOf(0) }
        val date = remember { mutableStateMapOf<String, Acasa>() }
        var lucrari by remember { mutableIntStateOf(0) }
        val incarca = lucrari > 0
        var eroare by remember { mutableStateOf<String?>(null) }
        var pagina by paginaStare
        var arataUpdate by remember { mutableStateOf(false) }
        var versiuneNoua by remember { mutableStateOf<Actualizari.Versiune?>(null) }
        var conectare by remember { mutableStateOf(false) }
        val memorie = remember { ctx.getSharedPreferences("cache", Context.MODE_PRIVATE) }

        if (selectat >= conturi.size) selectat = 0
        val cont = conturi.getOrNull(selectat)
        contActiv = cont

        // Pornire instantă: arată ultimele date salvate pe telefon (citite în fundal), apoi le actualizează.
        LaunchedEffect(conturi) {
            conturi.forEach { c ->
                if (date[c.cheie] == null) {
                    val a = withContext(Dispatchers.Default) {
                        try { memorie.getString(c.cheie, null)?.let { Api.acasaDinText(it) } } catch (e: Exception) { null }
                    }
                    if (a != null && date[c.cheie] == null) date[c.cheie] = a
                }
            }
        }

        suspend fun aduce(c: Cont) {
            val t = withContext(Dispatchers.IO) { Api.acasaText(c) }
            date[c.cheie] = withContext(Dispatchers.Default) { Api.acasaDinText(t) }
            memorie.edit().putString(c.cheie, t).apply()
        }

        fun reincarca(c: Cont? = cont) {
            if (c == null) return
            lucrari++
            scope.launch {
                try { aduce(c); eroare = null }
                catch (e: Exception) { eroare = e.message ?: "Nu s-au putut încărca datele" }
                finally { lucrari-- }
            }
        }

        /** Acțiune instantă: schimbă ecranul imediat, cu „Anulează” 4 secunde, apoi trimite la server în fundal. */
        fun actiune(param: Map<String, String>, mesaj: String, local: ((Acasa) -> Acasa)? = null) {
            val c = cont ?: return
            val vechi = date[c.cheie]
            if (local != null && vechi != null) date[c.cheie] = local(vechi)
            cuAnulare(mesaj, restaurare = { if (vechi != null) date[c.cheie] = vechi }) {
                lucrari++
                scopeApp.launch {
                    try {
                        withContext(Dispatchers.IO) { Api.actiune(c, param) }
                        aduce(c); eroare = null
                    } catch (e: Exception) {
                        eroare = "Nu s-a salvat: ${e.message}"
                        try { aduce(c) } catch (x: Exception) { }
                    } finally { lucrari-- }
                }
            }
        }

        fun platit(f: Factura): (Acasa) -> Acasa = { a ->
            a.copy(dePlatit = a.dePlatit.filter { it.id != f.id }, deVerificat = a.deVerificat.filter { it.id != f.id },
                platite = listOf(f.copy(stare = "platit")) + a.platite)
        }
        fun neplatit(f: Factura): (Acasa) -> Acasa = { a ->
            a.copy(platite = a.platite.filter { it.id != f.id }, dePlatit = a.dePlatit + f.copy(stare = "deplatit"))
        }
        fun faraFactura(f: Factura): (Acasa) -> Acasa = { a ->
            a.copy(dePlatit = a.dePlatit.filter { it.id != f.id }, platite = a.platite.filter { it.id != f.id },
                deVerificat = a.deVerificat.filter { it.id != f.id }, reinnoiri = a.reinnoiri.filter { it.id != f.id })
        }
        fun faraReminder(r: Reminder): (Acasa) -> Acasa = { a -> a.copy(remindere = a.remindere.filter { it.rand != r.rand }) }
        fun faraEmail(id: String): (Acasa) -> Acasa = { a ->
            a.copy(marcate = a.marcate.filter { it.id != id }, deRaspuns = a.deRaspuns.filter { it.id != id }, astept = a.astept.filter { it.id != id })
        }

        fun conecteazaAutomat() {
            conectare = true
            scope.launch {
                val n = try { withContext(Dispatchers.IO) { Config.automat(ctx) } } catch (e: Exception) { emptyList() }
                conectare = false
                if (n.isNotEmpty()) { conturi = Config.conturi(ctx); toast("Conectat automat: ${n.joinToString()}") }
            }
        }

        LaunchedEffect(Unit) {
            withContext(Dispatchers.IO) { curataFisiereVechi() }
            if (Config.conturi(ctx).isEmpty()) conecteazaAutomat()
            versiuneNoua = try { withContext(Dispatchers.IO) { Actualizari.verifica() } } catch (e: Exception) { null }
        }
        // La pornire: actualizează ambele conturi în paralel, în fundal.
        LaunchedEffect(conturi) { conturi.forEach { reincarca(it) } }
        val semnal = semnalReincarcare.intValue
        LaunchedEffect(semnal) { if (semnal > 0) reincarca() }

        fun inapoi() {
            pagina = when (val x = pagina) { is Pagina.Citire -> x.inapoi; is Pagina.Fisier -> x.inapoi; else -> Pagina.Acasa }
        }
        BackHandler(enabled = pagina != Pagina.Acasa) { inapoi() }

        val accent = if (cont?.esteFirma == false) CuloarePersonal else CuloareFirma
        val a = cont?.let { date[it.cheie] }

        Column(Modifier.fillMaxSize()) {
            if (pagina == Pagina.Acasa) {
                AntetAcasa(conturi, selectat, accent, versiuneNoua != null, incarca,
                    onCont = { selectat = it; pagina = Pagina.Acasa },
                    onUpdate = { arataUpdate = true }, onReincarca = { reincarca() })
            } else {
                AntetPagina(titluPagina(pagina), accent, incarca, onInapoi = { inapoi() }, onReincarca = { reincarca() })
            }
            if (incarca) LinearProgressIndicator(Modifier.fillMaxWidth().height(3.dp), color = accent)
            eroare?.let {
                val limita = it.contains("prea multe ori", true) || it.contains("too many times", true)
                Row(Modifier.fillMaxWidth().background(if (limita) PortocaliuFundal else RosuFundal).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (limita) "ℹ️  Google a limitat temporar citirea emailurilor pe azi. Datele de mai jos sunt cele de la ultima încărcare; se rezolvă singur."
                        else "⚠️  $it",
                        color = if (limita) Portocaliu else Rosu, fontSize = 14.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { reincarca() }) { Text("Reîncearcă") }
                }
            }
            val avert = cont?.let { date[it.cheie] }?.avertisment.orEmpty()
            if (eroare == null && avert.isNotBlank()) {
                Text("ℹ️  $avert", color = Portocaliu, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().background(PortocaliuFundal).padding(12.dp))
            }

            when {
                conturi.isEmpty() -> EcranConectare(conectare, onAutomat = { conecteazaAutomat() }, onLipit = { conturi = Config.conturi(ctx) })
                a == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (incarca || eroare == null) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = accent)
                        Spacer(Modifier.height(12.dp))
                        Text("Încarc datele contului ${cont?.nume ?: ""}…", color = Gri)
                    }
                }
                else -> when (val p = pagina) {
                    Pagina.Acasa -> EcranAcasa(a, cont!!, accent, onDeschide = { pagina = it })
                    Pagina.DePlatit -> EcranFacturi(a.dePlatit, accent, "Nicio factură de plătit. 🎉",
                        onPlatit = { f -> actiune(mapOf("tip" to "platit", "id" to f.id), "Plătită ✓", platit(f)) }, onNeplatit = null,
                        onSterge = { f -> actiune(mapOf("tip" to "sterge", "id" to f.id), "Ștearsă", faraFactura(f)) })
                    Pagina.Platite -> EcranFacturi(a.platite, accent, "Încă nu ai facturi plătite.", onPlatit = null,
                        onNeplatit = { f -> actiune(mapOf("tip" to "neplatit", "id" to f.id), "Mutată la „De plătit”", neplatit(f)) },
                        onSterge = { f -> actiune(mapOf("tip" to "sterge", "id" to f.id), "Ștearsă", faraFactura(f)) })
                    Pagina.Reinnoiri -> EcranFacturi(a.reinnoiri, accent, "Nicio reînnoire în curând.", null, null,
                        onSterge = { f -> actiune(mapOf("tip" to "sterge", "id" to f.id), "Ștearsă", faraFactura(f)) })
                    Pagina.DeVerificat -> EcranFacturi(a.deVerificat, accent, "Nimic de verificat.",
                        onPlatit = { f -> actiune(mapOf("tip" to "platit", "id" to f.id), "Plătită ✓", platit(f)) }, onNeplatit = null,
                        onSterge = { f -> actiune(mapOf("tip" to "sterge", "id" to f.id), "Ștearsă", faraFactura(f)) })
                    Pagina.Remindere -> EcranRemindere(a.remindere, accent, null,
                        onSalveaza = { m -> actiune(mapOf("tip" to "adaugaReminder") + m, "Reminder salvat ✓") },
                        onPlatit = { r -> actiune(mapOf("tip" to "reminderPlatit", "rand" to r.rand.toString()), "Plătit ✓", faraReminder(r)) },
                        onSterge = { r -> actiune(mapOf("tip" to "stergeReminder", "rand" to r.rand.toString()), "Reminder șters", faraReminder(r)) })
                    Pagina.Masina -> EcranMasina(a, cont!!, accent,
                        onSalveaza = { m -> actiune(mapOf("tip" to "adaugaReminder") + m, "Salvat ✓") },
                        onPlatit = { r -> actiune(mapOf("tip" to "reminderPlatit", "rand" to r.rand.toString()), "Marcat ca plătit ✓", faraReminder(r)) })
                    is Pagina.Categ -> EcranCategorie(cont!!, p, accent)
                    Pagina.Blocati -> EcranBlocati(cont!!, accent)
                    is Pagina.Citire -> EcranCitire(cont!!, p, accent)
                    is Pagina.Fisier -> EcranFisier(cont!!, p, accent)
                    is Pagina.Lista -> {
                        val lista = when (p.tip) { "marcate" -> a.marcate; "raspuns" -> a.deRaspuns; else -> a.astept }
                        val (tipAct, eticheta) = when (p.tip) {
                            "marcate" -> "stea" to "Scoate steaua"
                            "raspuns" -> "raspuns" to "Am răspuns"
                            else -> "astept" to "Am primit răspuns"
                        }
                        EcranEmailuri(lista, accent, "Nimic aici.", eticheta,
                            onStanga = { e -> actiune(mapOf("tip" to "sterge", "id" to e.id), "Șters", faraEmail(e.id)) }) { e ->
                            actiune(mapOf("tip" to tipAct, "id" to e.id), "Gata ✓", faraEmail(e.id))
                        }
                    }
                }
            }
        }

        mesajAnulare.value?.let { m ->
            Box(Modifier.fillMaxSize().padding(16.dp), contentAlignment = Alignment.BottomCenter) {
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(TextPrincipal).padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(m, color = Alb, fontSize = 15.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { anuleaza() }) { Text("ANULEAZĂ", color = Color(0xFF8AB4F8), fontWeight = FontWeight.Bold) }
                }
            }
        }
        if (arataUpdate) DialogUpdate(onInchide = { arataUpdate = false })
        if (seDeschide.value) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.25f)).clickable(enabled = false) {}, contentAlignment = Alignment.Center) {
                Row(Modifier.clip(RoundedCornerShape(16.dp)).background(Alb).padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(26.dp), color = accent)
                    Spacer(Modifier.width(14.dp))
                    Text("Deschid documentul…", color = TextPrincipal)
                }
            }
        }
    }

    private fun titluPagina(p: Pagina): String = when (p) {
        Pagina.Acasa -> "Acasă"
        Pagina.DePlatit -> "💸  De plătit"
        Pagina.Platite -> "✅  Plătite"
        Pagina.Remindere -> "🔔  Remindere"
        Pagina.Masina -> "🚗  Mașina (Golf)"
        Pagina.Reinnoiri -> "🔄  Reînnoiri"
        Pagina.DeVerificat -> "🔍  De verificat"
        Pagina.Blocati -> "🚫  Expeditori blocați"
        is Pagina.Categ -> "${p.icon}  ${p.nume}"
        is Pagina.Lista -> "${p.icon}  ${p.titlu}"
        is Pagina.Citire -> "✉️  ${p.titlu}"
        is Pagina.Fisier -> "📄  ${p.titlu}"
    }

    // =====================================================================
    //  ANTET
    // =====================================================================

    @Composable
    private fun AntetAcasa(
        conturi: List<Cont>, selectat: Int, accent: Color, areUpdate: Boolean, incarca: Boolean,
        onCont: (Int) -> Unit, onUpdate: () -> Unit, onReincarca: () -> Unit
    ) {
        Column(Modifier.fillMaxWidth().background(Alb).padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("MOMO • Emailuri", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = TextPrincipal)
                    Text("plăți, facturi și remindere", fontSize = 13.sp, color = Gri)
                }
                ButonMic(if (areUpdate) "⬆ Update" else "Update", if (areUpdate) Rosu else Gri, onUpdate)
                Spacer(Modifier.width(6.dp))
                ButonMic("↻", accent, onReincarca, enabled = !incarca)
            }
            if (conturi.size > 1) {
                Spacer(Modifier.height(12.dp))
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Fundal).padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    conturi.forEachIndexed { i, c ->
                        val activ = i == selectat
                        val cul = if (c.esteFirma) CuloareFirma else CuloarePersonal
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(11.dp))
                                .background(if (activ) cul else Color.Transparent)
                                .clickable { onCont(i) }.padding(vertical = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                (if (c.esteFirma) "🏢  " else "🏠  ") + c.nume,
                                color = if (activ) Alb else TextPrincipal, fontWeight = FontWeight.SemiBold, fontSize = 15.sp
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun AntetPagina(titlu: String, accent: Color, incarca: Boolean, onInapoi: () -> Unit, onReincarca: () -> Unit) {
        Row(
            Modifier.fillMaxWidth().background(Alb).padding(horizontal = 6.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onInapoi) { Text("←  Înapoi", color = accent, fontSize = 15.sp) }
            Text(titlu, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = TextPrincipal,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            ButonMic("↻", accent, onReincarca, enabled = !incarca)
        }
    }

    @Composable
    private fun ButonMic(text: String, culoare: Color, onClick: () -> Unit, enabled: Boolean = true) {
        Box(
            Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, GriDeschis, RoundedCornerShape(10.dp))
                .clickable(enabled = enabled, onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp)
        ) { Text(text, color = if (enabled) culoare else Gri, fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
    }

    // =====================================================================
    //  ACASĂ: rezumat + meniu
    // =====================================================================

    private data class Placa(val icon: String, val titlu: String, val sub: String, val nr: Int, val urgent: Boolean, val pagina: Pagina)

    private fun iconCategorie(cheie: String) = when (cheie) {
        "FACTURI" -> "🧾"; "BANCA" -> "🏦"; "ANAF" -> "🏛️"; "ADS_SITE" -> "🌐"; "CLIENTI" -> "👥"
        "CONTRACTE" -> "📄"; "ADMIN" -> "🏛️"; "CASMB" -> "🏥"; "GOLF" -> "🚗"; else -> "📁"
    }

    @Composable
    private fun EcranAcasa(a: Acasa, cont: Cont, accent: Color, onDeschide: (Pagina) -> Unit) {
        val intarziate = a.dePlatit.count { (it.zile ?: 1) < 0 }
        val total = a.dePlatit.filter { it.sumaNr > 0 }.sumOf { it.sumaNr }
        val remActive = a.remindere.filter { !it.platit }
        val remCurand = remActive.count { it.zile != null && it.zile <= 14 }

        val placi = mutableListOf<Placa>()
        placi += Placa("💸", "De plătit", if (intarziate > 0) "$intarziate întârziate" else "facturi primite", a.dePlatit.size, intarziate > 0, Pagina.DePlatit)
        placi += Placa("✅", "Plătite", "istoric facturi", a.platite.size, false, Pagina.Platite)
        if (!a.firma) placi += Placa("🚗", "Mașina", "RCA • Rovinietă • ITP", 0, false, Pagina.Masina)
        placi += Placa("🔔", "Remindere", if (remCurand > 0) "$remCurand în 14 zile" else "plăți viitoare", remActive.size, remCurand > 0, Pagina.Remindere)
        a.categorii.filter { it.cheie != "FACTURI" && it.cheie != "GOLF" }.forEach { c ->
            val sub = when (c.cheie) {
                "ANAF" -> if (a.contabil > 0) "${a.contabil} de trimis contabilului" else "ANAF, contabil"
                "BANCA" -> "extrase, încasări"
                "ADS_SITE" -> "Ads, domeniu, hosting"
                "CLIENTI" -> "cereri și oferte"
                "CONTRACTE" -> "asigurări, reînnoiri"
                "CASMB" -> "sănătate"
                "ADMIN" -> "impozite, taxe locale"
                else -> "emailuri"
            }
            placi += Placa(iconCategorie(c.cheie), c.nume, sub, if (c.cheie == "ANAF") a.contabil else 0,
                c.cheie == "ANAF" && a.contabil > 0, Pagina.Categ(c.cheie, c.nume, iconCategorie(c.cheie)))
        }
        if (a.reinnoiri.isNotEmpty()) placi += Placa("🔄", "Reînnoiri", "expiră în curând", a.reinnoiri.size, false, Pagina.Reinnoiri)
        placi += Placa("⭐", "Marcate", "emailuri cu stea", a.marcate.size, false, Pagina.Lista("marcate", "Marcate", "⭐"))
        placi += Placa("🚫", "Blocați", "nu mai primești de la ei", 0, false, Pagina.Blocati)
        placi += Placa("✉️", "De răspuns", "aștept să răspunzi", a.deRaspuns.size, false, Pagina.Lista("raspuns", "De răspuns", "✉️"))
        if (a.astept.isNotEmpty()) placi += Placa("⏳", "Aștept răspuns", "de la alții", a.astept.size, false, Pagina.Lista("astept", "Aștept răspuns", "⏳"))
        if (a.deVerificat.isNotEmpty()) placi += Placa("🔍", "De verificat", "facturi nesigure", a.deVerificat.size, false, Pagina.DeVerificat)

        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            // Rezumat
            Column(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(accent).padding(18.dp)
            ) {
                Text(if (a.firma) "🏢  Firmă — MOMO AMANET" else "🏠  Personal", color = Alb.copy(alpha = 0.85f), fontSize = 14.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    if (a.dePlatit.isEmpty()) "Nimic de plătit acum ✓" else "${a.dePlatit.size} facturi de plătit",
                    color = Alb, fontSize = 24.sp, fontWeight = FontWeight.Bold
                )
                if (total > 0) Text("Total cunoscut: ${lei(total)}", color = Alb, fontSize = 16.sp)
                if (intarziate > 0) {
                    Spacer(Modifier.height(8.dp))
                    Text("  ⚠️ $intarziate întârziate  ", color = Rosu, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Alb).padding(vertical = 3.dp))
                }
                Spacer(Modifier.height(8.dp))
                Text("Actualizat: ${a.actualizat}", color = Alb.copy(alpha = 0.75f), fontSize = 12.sp)
            }

            // Urmează
            val urmeaza = (a.dePlatit.filter { it.zile != null }.map { Triple(it.titlu, it.zile!!, it.suma) } +
                remActive.filter { it.zile != null }.map { Triple(it.ce, it.zile!!, it.suma) })
                .sortedBy { it.second }.take(4)
            if (urmeaza.isNotEmpty()) {
                Spacer(Modifier.height(18.dp))
                TitluSectiune("Urmează")
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Alb)) {
                    urmeaza.forEachIndexed { i, (titlu, zile, suma) ->
                        if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(Fundal))
                        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(titlu, fontWeight = FontWeight.SemiBold, color = TextPrincipal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                if (suma.isNotBlank()) Text(suma, color = Gri, fontSize = 13.sp)
                            }
                            EtichetaZile(zile)
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            TitluSectiune("Meniu")
            placi.chunked(2).forEach { rand ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    rand.forEach { p -> PlacaMeniu(p, accent, Modifier.weight(1f)) { onDeschide(p.pagina) } }
                    if (rand.size == 1) Spacer(Modifier.weight(1f))
                }
                Spacer(Modifier.height(12.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text("Versiunea ${Actualizari.versiuneaMea} • cont ${cont.nume}", color = Gri, fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            Spacer(Modifier.height(20.dp))
        }
    }

    @Composable
    private fun PlacaMeniu(p: Placa, accent: Color, modifier: Modifier, onClick: () -> Unit) {
        Column(
            modifier.height(132.dp).clip(RoundedCornerShape(18.dp)).background(Alb)
                .border(1.dp, if (p.urgent) Rosu.copy(alpha = 0.5f) else Color.Transparent, RoundedCornerShape(18.dp))
                .clickable(onClick = onClick).padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).clip(RoundedCornerShape(12.dp)).background(accent.copy(alpha = 0.10f)),
                    contentAlignment = Alignment.Center) { Text(p.icon, fontSize = 22.sp) }
                Spacer(Modifier.weight(1f))
                if (p.nr > 0) {
                    Box(Modifier.clip(CircleShape).background(if (p.urgent) Rosu else accent).padding(horizontal = 9.dp, vertical = 3.dp)) {
                        Text(p.nr.toString(), color = Alb, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(p.titlu, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrincipal, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(p.sub, fontSize = 12.sp, color = if (p.urgent) Rosu else Gri, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }

    @Composable
    private fun TitluSectiune(t: String) {
        Text(t.uppercase(), fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Gri, letterSpacing = 1.sp,
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp))
    }

    @Composable
    private fun EtichetaZile(zile: Int?) {
        val (text, cul, fond) = when {
            zile == null -> Triple("fără scadență", Gri, Fundal)
            zile < 0 -> Triple("întârziat ${-zile} ${if (zile == -1) "zi" else "zile"}", Rosu, RosuFundal)
            zile == 0 -> Triple("azi", Rosu, RosuFundal)
            zile == 1 -> Triple("mâine", Portocaliu, PortocaliuFundal)
            zile <= 7 -> Triple("în $zile zile", Portocaliu, PortocaliuFundal)
            else -> Triple("în $zile zile", Verde, VerdeFundal)
        }
        Text(text, color = cul, fontSize = 12.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(fond).padding(horizontal = 8.dp, vertical = 4.dp))
    }

    // =====================================================================
    //  FACTURI
    // =====================================================================

    @Composable
    private fun EcranFacturi(
        lista: List<Factura>, accent: Color, gol: String,
        onPlatit: ((Factura) -> Unit)?, onNeplatit: ((Factura) -> Unit)?, onSterge: ((Factura) -> Unit)? = null
    ) {
        if (lista.isEmpty()) { Gol(gol); return }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { IndiciuGlisare(if (onPlatit != null) "✓ plătită" else if (onNeplatit != null) "↩ neplătită" else null, onSterge != null) }
            items(lista, key = { it.id }) { f ->
                val dreapta = onPlatit ?: onNeplatit
                Glisare(
                    textDreapta = if (onPlatit != null) "✓ Plătită" else "↩ Neplătită",
                    onDreapta = dreapta?.let { { it(f) } },
                    onStanga = onSterge?.let { { it(f) } }
                ) { CardFactura(f, accent, onPlatit?.let { { it(f) } }, onNeplatit) }
            }
        }
    }

    @Composable
    private fun IndiciuGlisare(dreapta: String?, stanga: Boolean) {
        if (dreapta == null && !stanga) return
        Text(
            listOfNotNull(dreapta?.let { "→ trage spre dreapta = $it" }, if (stanga) "← spre stânga = șterge" else null).joinToString("   •   "),
            fontSize = 12.sp, color = Gri, modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center
        )
    }

    /** Glisare: spre dreapta = acțiunea bună (plătit / rezolvat), spre stânga = șterge. */
    @OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
    @Composable
    private fun Glisare(
        textDreapta: String, onDreapta: (() -> Unit)?, onStanga: (() -> Unit)?, textStanga: String = "🗑 Șterge",
        continut: @Composable () -> Unit
    ) {
        if (onDreapta == null && onStanga == null) { continut(); return }
        val dreapta by androidx.compose.runtime.rememberUpdatedState(onDreapta)
        val stanga by androidx.compose.runtime.rememberUpdatedState(onStanga)
        val stare = androidx.compose.material3.rememberSwipeToDismissBoxState(
            confirmValueChange = { v ->
                when (v) {
                    androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd -> dreapta?.invoke()
                    androidx.compose.material3.SwipeToDismissBoxValue.EndToStart -> stanga?.invoke()
                    else -> {}
                }
                false
            },
            positionalThreshold = { it * 0.4f }
        )
        androidx.compose.material3.SwipeToDismissBox(
            state = stare,
            enableDismissFromStartToEnd = onDreapta != null,
            enableDismissFromEndToStart = onStanga != null,
            backgroundContent = {
                val spreDreapta = stare.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.StartToEnd
                val spreStanga = stare.dismissDirection == androidx.compose.material3.SwipeToDismissBoxValue.EndToStart
                Box(
                    Modifier.fillMaxSize().clip(RoundedCornerShape(16.dp))
                        .background(if (spreDreapta) Verde else if (spreStanga) Rosu else Color.Transparent)
                        .padding(horizontal = 22.dp),
                    contentAlignment = if (spreDreapta) Alignment.CenterStart else Alignment.CenterEnd
                ) {
                    if (spreDreapta) Text(textDreapta, color = Alb, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    if (spreStanga) Text(textStanga, color = Alb, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                }
            }
        ) { continut() }
    }

    @Composable
    private fun CardFactura(f: Factura, accent: Color, onPlatit: (() -> Unit)?, onNeplatit: ((Factura) -> Unit)?) {
        val dunga = when {
            f.stare == "platit" -> Verde
            (f.zile ?: 1) < 0 -> Rosu
            (f.zile ?: 99) <= 7 -> Portocaliu
            else -> accent
        }
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Alb)) {
            Box(Modifier.width(5.dp).heightIn(min = 120.dp).background(dunga))
            Column(Modifier.weight(1f).padding(14.dp)) {
                Row(verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f)) {
                        Text(f.titlu.ifBlank { "Factură" }, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrincipal,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(f.detaliu, fontSize = 13.sp, color = Gri, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Spacer(Modifier.width(8.dp))
                    if (f.suma.isNotBlank()) Text(f.suma, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrincipal)
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (f.stare == "platit") {
                        Text("✓ plătită", color = Verde, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(VerdeFundal).padding(horizontal = 8.dp, vertical = 4.dp))
                    } else EtichetaZile(f.zile)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        (if (f.scad.isNotBlank()) "scadență ${f.scad}" else "primită ${f.primit}") +
                            if (f.categorie.isNotBlank()) " • ${f.categorie}" else "",
                        fontSize = 12.sp, color = Gri, maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (onPlatit != null) {
                        Button(onClick = onPlatit, colors = ButtonDefaults.buttonColors(containerColor = Verde),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)) { Text("✓ Am plătit", fontSize = 14.sp) }
                    }
                    if (onNeplatit != null) {
                        OutlinedButton(onClick = { onNeplatit(f) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) {
                            Text("Neplătită", fontSize = 13.sp, color = Gri)
                        }
                    }
                    if (f.id.isNotBlank()) ButonLink("Email", accent) { citesteEmail(f.id, f.titlu.ifBlank { "Email" }, f.pdf) }
                    if (f.pdf.isNotBlank()) ButonLink("PDF", accent) { deschideFisier(f.titlu.ifBlank { "Factură" }, mapOf("drive" to f.pdf)) }
                }
            }
        }
    }

    @Composable
    private fun ButonLink(text: String, accent: Color, onClick: () -> Unit) {
        OutlinedButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.4f))) { Text(text, fontSize = 13.sp, color = accent) }
    }

    @Composable
    private fun Gol(text: String) {
        Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(text, color = Gri, fontSize = 16.sp, textAlign = TextAlign.Center)
        }
    }

    // =====================================================================
    //  REMINDERE
    // =====================================================================

    @Composable
    private fun EcranRemindere(
        lista: List<Reminder>, accent: Color, presetare: Reminder?,
        onSalveaza: (Map<String, String>) -> Unit, onPlatit: (Reminder) -> Unit, onSterge: (Reminder) -> Unit
    ) {
        var editeaza by remember { mutableStateOf<Reminder?>(null) }
        var adauga by remember { mutableStateOf(false) }
        var sterge by remember { mutableStateOf<Reminder?>(null) }
        val active = lista.filter { !it.platit }
        Box(Modifier.fillMaxSize()) {
            if (active.isEmpty()) {
                Gol("Niciun reminder încă.\n\nApasă „+ Adaugă” ca să pui o plată viitoare\n(asigurare, rovinietă, ITP, impozit, rate...).\nPrimești alertă în Calendar înainte de dată.")
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    item { IndiciuGlisare("✓ plătit", true) }
                    items(active, key = { it.rand }) { r ->
                        Glisare("✓ Plătit", onDreapta = { onPlatit(r) }, onStanga = { onSterge(r) }) {
                            CardReminder(r, accent, onPlatit = { onPlatit(r) }, onEditeaza = { editeaza = r }, onSterge = { sterge = r })
                        }
                    }
                }
            }
            ExtendedFloatingActionButton(
                onClick = { adauga = true }, containerColor = accent, contentColor = Alb,
                modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp)
            ) { Text("+  Adaugă", fontWeight = FontWeight.Bold) }
        }
        if (adauga || editeaza != null) {
            DialogReminder(editeaza ?: presetare, accent, onInchide = { adauga = false; editeaza = null }) { m ->
                onSalveaza(m); adauga = false; editeaza = null
            }
        }
        sterge?.let { r ->
            AlertDialog(onDismissRequest = { sterge = null }, title = { Text("Ștergi reminderul?") }, text = { Text(r.ce) },
                confirmButton = { TextButton(onClick = { onSterge(r); sterge = null }) { Text("Șterge", color = Rosu) } },
                dismissButton = { TextButton(onClick = { sterge = null }) { Text("Nu") } })
        }
    }

    @Composable
    private fun CardReminder(r: Reminder, accent: Color, onPlatit: () -> Unit, onEditeaza: () -> Unit, onSterge: () -> Unit) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Alb).padding(14.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    Text(r.ce, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrincipal)
                    Text(
                        (if (r.data.isNotBlank()) r.data else "fără dată") +
                            when (r.repeta) { "lunar" -> " • se repetă lunar"; "anual" -> " • se repetă anual"; else -> "" },
                        fontSize = 13.sp, color = Gri
                    )
                    if (r.nota.isNotBlank()) Text(r.nota, fontSize = 12.sp, color = Gri)
                }
                Text(r.suma.ifBlank { "" }, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = TextPrincipal)
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EtichetaZile(r.zile)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onSterge) { Text("Șterge", color = Gri, fontSize = 13.sp) }
                ButonLink("Modifică", accent, onEditeaza)
                Button(onClick = onPlatit, colors = ButtonDefaults.buttonColors(containerColor = Verde),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)) { Text("✓ Plătit", fontSize = 13.sp) }
            }
        }
    }

    @Composable
    private fun DialogReminder(initial: Reminder?, accent: Color, onInchide: () -> Unit, onSalveaza: (Map<String, String>) -> Unit) {
        var ce by remember { mutableStateOf(initial?.ce ?: "") }
        var suma by remember { mutableStateOf(initial?.sumaNr?.takeIf { it > 0 }?.let { fmtNr(it) } ?: "") }
        var dataIso by remember { mutableStateOf(initial?.dataIso ?: "") }
        var repeta by remember { mutableStateOf(initial?.repeta?.takeIf { it == "lunar" || it == "anual" } ?: "nu") }
        var zile by remember { mutableStateOf("7") }
        val editare = initial != null && initial.rand > 0

        AlertDialog(
            onDismissRequest = onInchide,
            title = { Text(if (editare) "Modifică reminderul" else "Reminder nou") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(ce, { ce = it }, label = { Text("Ce trebuie plătit") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(suma, { suma = it }, label = { Text("Sumă (lei) — opțional") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(12.dp))
                    Text("Data", fontSize = 13.sp, color = Gri)
                    OutlinedButton(onClick = { alegeData(dataIso) { dataIso = it } }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (dataIso.isBlank()) "📅  Alege data" else "📅  ${isoInRo(dataIso)}", color = accent)
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("Se repetă", fontSize = 13.sp, color = Gri)
                    Spacer(Modifier.height(4.dp))
                    Selector(listOf("nu" to "O dată", "lunar" to "Lunar", "anual" to "Anual"), repeta, accent) { repeta = it }
                    Spacer(Modifier.height(12.dp))
                    Text("Alertă cu câte zile înainte", fontSize = 13.sp, color = Gri)
                    Spacer(Modifier.height(4.dp))
                    Selector(listOf("3" to "3", "7" to "7", "14" to "14", "30" to "30"), zile, accent) { zile = it }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (ce.isBlank()) { toast("Scrie ce trebuie plătit"); return@Button }
                        if (dataIso.isBlank()) { toast("Alege data"); return@Button }
                        onSalveaza(mapOf("ce" to ce.trim(), "suma" to suma.trim(), "data" to dataIso, "repeta" to repeta,
                            "zile" to zile, "rand" to (if (editare) initial!!.rand.toString() else "")))
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) { Text("Salvează") }
            },
            dismissButton = { TextButton(onClick = onInchide) { Text("Anulează") } }
        )
    }

    @Composable
    private fun Selector(optiuni: List<Pair<String, String>>, ales: String, accent: Color, onAles: (String) -> Unit) {
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Fundal).padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            optiuni.forEach { (v, t) ->
                val activ = v == ales
                Box(Modifier.weight(1f).clip(RoundedCornerShape(9.dp)).background(if (activ) accent else Color.Transparent)
                    .clickable { onAles(v) }.padding(vertical = 9.dp), contentAlignment = Alignment.Center) {
                    Text(t, color = if (activ) Alb else TextPrincipal, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }

    private fun alegeData(curenta: String, onAles: (String) -> Unit) {
        val c = Calendar.getInstance()
        Regex("(\\d{4})-(\\d{2})-(\\d{2})").matchEntire(curenta)?.let {
            c.set(it.groupValues[1].toInt(), it.groupValues[2].toInt() - 1, it.groupValues[3].toInt())
        }
        DatePickerDialog(this, { _, y, m, d ->
            onAles(String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d))
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun isoInRo(iso: String): String {
        val p = iso.split("-")
        return if (p.size == 3) "${p[2]}.${p[1]}.${p[0]}" else iso
    }

    // =====================================================================
    //  MAȘINA (personal): RCA, rovinietă, ITP + emailurile despre Golf
    // =====================================================================

    private data class Document(val icon: String, val nume: String, val cheiCautare: List<String>, val implicit: String)

    private val DOCUMENTE_MASINA = listOf(
        Document("🛡️", "Asigurare RCA", listOf("rca", "asigurare"), "Asigurare RCA Golf"),
        Document("🛣️", "Rovinietă", listOf("rovinieta", "rovinietă", "vinieta"), "Rovinietă Golf"),
        Document("🔧", "ITP", listOf("itp"), "ITP Golf"),
        Document("🏛️", "Impozit auto", listOf("impozit auto", "impozit masina", "impozit mașină"), "Impozit auto Golf")
    )

    @Composable
    private fun EcranMasina(a: Acasa, cont: Cont, accent: Color, onSalveaza: (Map<String, String>) -> Unit, onPlatit: (Reminder) -> Unit) {
        var dialog by remember { mutableStateOf<Reminder?>(null) }
        var emailuri by remember { mutableStateOf(Memorie.categorii[cont.cheie + "/GOLF"]) }
        LaunchedEffect(cont.cheie) {
            try { val l = withContext(Dispatchers.IO) { Api.categorie(cont, "GOLF") }; Memorie.categorii[cont.cheie + "/GOLF"] = l; emailuri = l }
            catch (e: Exception) { if (emailuri == null) emailuri = emptyList() }
        }
        val active = a.remindere.filter { !it.platit }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Text("Golf (pe numele Tănase Cristina). Pune data de expirare și primești alertă în Calendar înainte; se reînnoiește automat în fiecare an.",
                    color = Gri, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 4.dp))
            }
            items(DOCUMENTE_MASINA) { d ->
                val r = active.filter { rm -> d.cheiCautare.any { rm.ce.lowercase().contains(it) } }.minByOrNull { it.zile ?: 99999 }
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Alb)
                        .clickable { dialog = r ?: Reminder(0, d.implicit, "", 0.0, "", "", null, "anual", false, "") }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(Modifier.size(48.dp).clip(RoundedCornerShape(14.dp)).background(accent.copy(alpha = 0.10f)),
                        contentAlignment = Alignment.Center) { Text(d.icon, fontSize = 24.sp) }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(d.nume, fontWeight = FontWeight.Bold, fontSize = 17.sp, color = TextPrincipal)
                        if (r != null) {
                            Text("expiră ${r.data}" + if (r.suma.isNotBlank()) " • ${r.suma}" else "", fontSize = 13.sp, color = Gri)
                            Spacer(Modifier.height(6.dp))
                            EtichetaZile(r.zile)
                        } else {
                            Text("Nesetat — apasă ca să pui data", fontSize = 13.sp, color = Portocaliu)
                        }
                    }
                    if (r != null) {
                        TextButton(onClick = { onPlatit(r) }) { Text("✓ Plătit", color = Verde) }
                    } else Text("›", fontSize = 26.sp, color = Gri)
                }
            }
            item { Spacer(Modifier.height(4.dp)); TitluSectiune("Emailuri despre mașină") }
            val e = emailuri
            if (e == null) item { Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = accent) } }
            else if (e.isEmpty()) item { Text("Niciun email despre Golf încă.", color = Gri, modifier = Modifier.padding(4.dp)) }
            else items(e, key = { it.id }) { em -> CardEmail(em, accent, null, null) }
        }
        dialog?.let { r -> DialogReminder(r, accent, onInchide = { dialog = null }) { m -> onSalveaza(m); dialog = null } }
    }

    // =====================================================================
    //  EMAILURI (categorii, marcate, de răspuns)
    // =====================================================================

    @Composable
    private fun EcranCategorie(cont: Cont, p: Pagina.Categ, accent: Color) {
        var rezolvate by remember(p.cheie) { mutableStateOf(false) }
        val k = cont.cheie + "/" + p.cheie + if (rezolvate) "/r" else ""
        var lista by remember(k) { mutableStateOf(Memorie.categorii[k]) }
        var eroare by remember(k) { mutableStateOf<String?>(null) }
        LaunchedEffect(k) {
            try { val l = withContext(Dispatchers.IO) { Api.categorie(cont, p.cheie, rezolvate) }; Memorie.categorii[k] = l; lista = l }
            catch (e: Exception) { if (lista == null) eroare = e.message }
        }
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)) {
                Selector(listOf("0" to "De rezolvat", "1" to "✓ Rezolvate"), if (rezolvate) "1" else "0", accent) { rezolvate = it == "1" }
            }
            val l = lista
            when {
                eroare != null -> Gol("Nu am putut încărca: $eroare")
                l == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = accent); Spacer(Modifier.height(10.dp)); Text("Încarc emailurile…", color = Gri)
                    }
                }
                else -> EcranEmailuri(l, accent,
                    if (rezolvate) "Nimic rezolvat încă aici." else "Totul e rezolvat aici. ✓",
                    if (rezolvate) "↩ Nerezolvat" else "✓ Rezolvat",
                    onStanga = { e ->
                        lista = l.filter { it.id != e.id }
                        cuAnulare("Șters", restaurare = { lista = l }) {
                            scoateDinListe(cont, e.id)
                            trimite(cont, mapOf("tip" to "sterge", "id" to e.id), null)
                        }
                    }) { e ->
                    lista = l.filter { it.id != e.id }
                    cuAnulare(if (rezolvate) "Mutat la „De rezolvat”" else "Rezolvat ✓", restaurare = { lista = l }) {
                        scoateDinListe(cont, e.id)
                        trimite(cont, mapOf("tip" to if (rezolvate) "nerezolvat" else "rezolvat", "id" to e.id), null)
                    }
                }
            }
        }
    }

    @Composable
    private fun EcranBlocati(cont: Cont, accent: Color) {
        var lista by remember(cont.cheie) { mutableStateOf<List<String>?>(null) }
        LaunchedEffect(cont.cheie) { lista = try { withContext(Dispatchers.IO) { Api.blocati(cont) } } catch (e: Exception) { emptyList() } }
        val l = lista
        when {
            l == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = accent) }
            l.isEmpty() -> Gol("Nu ai blocat pe nimeni.\n\nDeschide un email nedorit și apasă „🚫 Blochează”.")
            else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    Text("Emailurile de la aceste adrese sau firme nu mai ajung în Inbox: merg direct la „Zgomot”, fără notificare.",
                        color = Gri, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp))
                }
                items(l) { a ->
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Alb).padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(if (a.contains("@")) a else "toată firma @$a", modifier = Modifier.weight(1f), fontSize = 15.sp,
                            color = TextPrincipal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton(onClick = {
                            lista = l - a
                            trimite(cont, mapOf("tip" to "deblocheaza", "adresa" to a), "Deblocat: $a")
                        }) { Text("Deblochează", color = accent) }
                    }
                }
            }
        }
    }

    @Composable
    private fun EcranEmailuri(
        lista: List<Email>, accent: Color, gol: String, eticheta: String?,
        onStanga: ((Email) -> Unit)? = null, onActiune: ((Email) -> Unit)?
    ) {
        if (lista.isEmpty()) { Gol(gol); return }
        LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { IndiciuGlisare(if (onActiune != null) eticheta?.lowercase() else null, onStanga != null) }
            items(lista, key = { it.id }) { e ->
                Glisare(eticheta ?: "", onDreapta = onActiune?.let { { it(e) } }, onStanga = onStanga?.let { { it(e) } }) {
                    CardEmail(e, accent, eticheta, onActiune)
                }
            }
        }
    }

    @Composable
    private fun CardEmail(e: Email, accent: Color, eticheta: String?, onActiune: ((Email) -> Unit)?) {
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Alb).clickable { citesteEmail(e.id, e.titlu.ifBlank { "Email" }) }.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (e.necitit) { Box(Modifier.size(9.dp).clip(CircleShape).background(accent)); Spacer(Modifier.width(8.dp)) }
                Text(e.titlu, fontWeight = if (e.necitit) FontWeight.Bold else FontWeight.SemiBold, fontSize = 15.sp,
                    color = TextPrincipal, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(e.primit, fontSize = 12.sp, color = Gri)
            }
            Text(e.detaliu, fontSize = 14.sp, color = TextPrincipal, maxLines = 2, overflow = TextOverflow.Ellipsis,
                fontWeight = if (e.necitit) FontWeight.SemiBold else FontWeight.Normal)
            if (e.fragment.isNotBlank()) Text(e.fragment, fontSize = 12.sp, color = Gri, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (e.pdf > 0 || onActiune != null) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (e.pdf > 0) Text("📎 PDF", fontSize = 12.sp, color = accent, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    if (onActiune != null && eticheta != null) ButonLink(eticheta, accent) { onActiune(e) }
                }
            }
        }
    }

    // =====================================================================
    //  CITIRE EMAIL (în aplicație)
    // =====================================================================

    @Composable
    private fun EcranCitire(cont: Cont, p: Pagina.Citire, accent: Color) {
        val k = cont.cheie + "/" + p.id
        var fir by remember(k) { mutableStateOf(Memorie.fire[k]) }
        var eroare by remember(k) { mutableStateOf<String?>(null) }
        var dialogBlocare by remember(k) { mutableStateOf(false) }
        LaunchedEffect(k) {
            if (fir == null) try {
                val f = withContext(Dispatchers.IO) { Api.mesaj(cont, p.id) }; Memorie.fire[k] = f; fir = f
            } catch (e: Exception) { eroare = e.message }
            // citit: scoate punctul de „necitit” din liste
            Memorie.categorii.keys.filter { it.startsWith(cont.cheie + "/") }.forEach { kk ->
                Memorie.categorii[kk] = Memorie.categorii[kk]!!.map { if (it.id == p.id) it.copy(necitit = false) else it }
            }
        }
        val f = fir
        if (dialogBlocare && f != null) DialogBlocare(f.expeditor, accent, onInchide = { dialogBlocare = false }) { adresa ->
            dialogBlocare = false
            scoateDinListe(cont, p.id)
            Memorie.fire.remove(k)
            trimite(cont, mapOf("tip" to "blocheaza", "adresa" to adresa), "Blocat: $adresa — nu mai primești de la ei")
            paginaStare.value = p.inapoi
        }
        when {
            eroare != null -> Gol("Nu am putut deschide emailul: $eroare")
            f == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = accent); Spacer(Modifier.height(10.dp)); Text("Deschid emailul…", color = Gri)
                }
            }
            else -> LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 10.dp)) {
                        Button(onClick = {
                            scoateDinListe(cont, p.id); Memorie.fire.remove(k)
                            trimite(cont, mapOf("tip" to if (f.rezolvat) "nerezolvat" else "rezolvat", "id" to p.id),
                                if (f.rezolvat) "Mutat înapoi la „De rezolvat”" else "Rezolvat ✓")
                            paginaStare.value = p.inapoi
                        }, colors = ButtonDefaults.buttonColors(containerColor = Verde)) {
                            Text(if (f.rezolvat) "↩ Nerezolvat" else "✓ Rezolvat")
                        }
                        if (f.expeditor.isNotBlank() && !f.blocat) {
                            OutlinedButton(onClick = { dialogBlocare = true }, border = BorderStroke(1.dp, Rosu.copy(alpha = 0.5f))) {
                                Text("🚫 Blochează", color = Rosu)
                            }
                        }
                    }
                    Text(f.subiect.ifBlank { "(fără subiect)" }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = TextPrincipal)
                    if (f.expeditor.isNotBlank()) Text(f.expeditor + if (f.blocat) "  • blocat" else "", fontSize = 13.sp, color = Gri)
                    val pdf = pdfCitire.value
                    if (pdf.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = { deschideFisier(p.titlu, mapOf("drive" to pdf)) }, colors = ButtonDefaults.buttonColors(containerColor = accent)) {
                            Text("📄  Deschide factura PDF")
                        }
                    }
                }
                items(f.mesaje) { m ->
                    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Alb).padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val nume = m.de.substringBefore("<").trim().trim('"').ifBlank { m.de }
                            Box(Modifier.size(38.dp).clip(CircleShape).background(accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                                Text(nume.take(1).uppercase(), color = accent, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(nume, fontWeight = FontWeight.Bold, fontSize = 15.sp, color = TextPrincipal, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(m.data, fontSize = 12.sp, color = Gri)
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        androidx.compose.foundation.text.selection.SelectionContainer {
                            Text(m.text.ifBlank { "(email fără text — vezi atașamentele)" }, fontSize = 15.sp, color = TextPrincipal, lineHeight = 22.sp)
                        }
                        if (m.atasamente.isNotEmpty()) {
                            Spacer(Modifier.height(12.dp))
                            m.atasamente.forEachIndexed { i, a ->
                                Text("📎 ${a.nume}  (${a.kb} KB)", fontSize = 14.sp, color = accent, fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp))
                                        .clickable { deschideFisier(a.nume, mapOf("mesaj" to m.id, "i" to i.toString())) }
                                        .padding(vertical = 8.dp, horizontal = 4.dp))
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }

    // =====================================================================
    //  PDF / ATAȘAMENT (arătat direct în aplicație)
    // =====================================================================

    @Composable
    private fun EcranFisier(cont: Cont, p: Pagina.Fisier, accent: Color) {
        var pagini by remember(p) { mutableStateOf<List<android.graphics.Bitmap>?>(null) }
        var fisier by remember(p) { mutableStateOf<java.io.File?>(null) }
        var eroare by remember(p) { mutableStateOf<String?>(null) }
        LaunchedEffect(p) {
            try {
                val kf = cont.cheie + "/" + p.param.toString()
                val dinMem = Memorie.fisiere[kf]?.takeIf { it.first.exists() }
                val (f, mime) = dinMem ?: withContext(Dispatchers.IO) { Api.fisier(cont, p.param, java.io.File(cacheDir, "atasamente")) }
                Memorie.fisiere[kf] = f to mime
                fisier = f
                val esteImg = mime.startsWith("image/")
                val estePdf = mime.contains("pdf") || f.name.lowercase().endsWith(".pdf")
                pagini = withContext(Dispatchers.IO) {
                    when {
                        estePdf -> randeazaPdf(f)
                        esteImg -> listOfNotNull(android.graphics.BitmapFactory.decodeFile(f.absolutePath))
                        else -> emptyList()
                    }
                }
                if (!estePdf && !esteImg) deschideExtern(f, mime)
            } catch (e: Exception) { eroare = e.message ?: "Nu am putut deschide fișierul" }
        }
        val pg = pagini
        when {
            eroare != null -> Gol("Nu am putut deschide: $eroare")
            pg == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = accent); Spacer(Modifier.height(10.dp)); Text("Deschid documentul…", color = Gri)
                }
            }
            pg.isEmpty() -> Gol("Documentul s-a deschis în aplicația potrivită de pe telefon.")
            else -> LazyColumn(contentPadding = PaddingValues(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(pg) { b ->
                    androidx.compose.foundation.Image(
                        bitmap = b.asImageBitmap(), contentDescription = null,
                        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(6.dp)).background(Alb),
                        contentScale = androidx.compose.ui.layout.ContentScale.FillWidth
                    )
                }
                item {
                    fisier?.let { f ->
                        TextButton(onClick = { deschideExtern(f, "application/pdf") }, modifier = Modifier.fillMaxWidth()) {
                            Text("Mărește / trimite (deschide în altă aplicație)", color = Gri, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }

    private fun randeazaPdf(f: java.io.File): List<android.graphics.Bitmap> {
        val pfd = android.os.ParcelFileDescriptor.open(f, android.os.ParcelFileDescriptor.MODE_READ_ONLY)
        val r = android.graphics.pdf.PdfRenderer(pfd)
        val latime = minOf(resources.displayMetrics.widthPixels, 1400)
        val rez = mutableListOf<android.graphics.Bitmap>()
        try {
            for (i in 0 until minOf(r.pageCount, 20)) {
                val pag = r.openPage(i)
                val inaltime = (latime.toFloat() * pag.height / pag.width).toInt()
                val bmp = android.graphics.Bitmap.createBitmap(latime, inaltime, android.graphics.Bitmap.Config.ARGB_8888)
                bmp.eraseColor(android.graphics.Color.WHITE)
                pag.render(bmp, null, null, android.graphics.pdf.PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                pag.close()
                rez += bmp
            }
        } finally { r.close(); pfd.close() }
        return rez
    }

    private fun deschideExtern(f: java.io.File, mime: String) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(this, "$packageName.fisiere", f)
            val vezi = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime.ifBlank { "*/*" })
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            startActivity(Intent.createChooser(vezi, "Deschide cu")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) { toast("Nu există o aplicație care să deschidă fișierul") }
    }

    @Composable
    private fun DialogBlocare(adresa: String, accent: Color, onInchide: () -> Unit, onBlocheaza: (String) -> Unit) {
        val domeniu = adresa.substringAfter("@", "")
        val estePublic = Regex("^(gmail|yahoo|hotmail|outlook|live|icloud|ymail|googlemail|me|aol|proton|protonmail)\\.", RegexOption.IGNORE_CASE).containsMatchIn(domeniu)
        AlertDialog(
            onDismissRequest = onInchide,
            title = { Text("Nu mai vrei emailuri de aici?") },
            text = {
                Column {
                    Text("Emailurile vechi ies din Inbox, iar cele noi merg direct la „Zgomot”, fără notificare. Nu se șterge nimic și poți debloca oricând din meniul „Blocați”.",
                        fontSize = 14.sp, color = Gri)
                    Spacer(Modifier.height(14.dp))
                    Button(onClick = { onBlocheaza(adresa) }, modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Rosu)) { Text("Blochează doar $adresa", maxLines = 2) }
                    if (domeniu.isNotBlank() && !estePublic) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { onBlocheaza("@$domeniu") }, modifier = Modifier.fillMaxWidth(),
                            border = BorderStroke(1.dp, Rosu.copy(alpha = 0.5f))) { Text("Blochează toată firma @$domeniu", color = Rosu, maxLines = 2) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = onInchide) { Text("Anulează") } }
        )
    }

    // =====================================================================
    //  CONECTARE
    // =====================================================================

    @Composable
    private fun EcranConectare(seConecteaza: Boolean, onAutomat: () -> Unit, onLipit: () -> Unit) {
        Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            if (seConecteaza) {
                CircularProgressIndicator()
                Spacer(Modifier.height(16.dp))
                Text("Conectez conturile automat…", fontSize = 17.sp, color = TextPrincipal)
            } else {
                Text("🔌", fontSize = 44.sp)
                Spacer(Modifier.height(12.dp))
                Text("Conturile nu sunt conectate încă", fontSize = 19.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
                Spacer(Modifier.height(8.dp))
                Text("Apasă butonul de mai jos. Dacă tot nu merge, scrie-i lui Claude „aplicația nu se conectează”.",
                    color = Gri, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                Button(onClick = onAutomat) { Text("Conectează automat") }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = {
                    val n = Config.dinText(this@MainActivity, clipboard())
                    toast(if (n.isEmpty()) "Nu am găsit un link de conectare copiat." else "Conectat: ${n.joinToString()}")
                    onLipit()
                }) { Text("Am un link copiat", color = Gri) }
            }
        }
    }

    // =====================================================================
    //  UPDATE
    // =====================================================================

    @Composable
    private fun DialogUpdate(onInchide: () -> Unit) {
        val scope = rememberCoroutineScope()
        var stare by remember { mutableStateOf("Verific dacă există o versiune nouă…") }
        var noua by remember { mutableStateOf<Actualizari.Versiune?>(null) }
        var progres by remember { mutableIntStateOf(-1) }
        var lucreaza by remember { mutableStateOf(true) }
        var aEsuat by remember { mutableStateOf(false) }
        val ctx = this

        fun instaleaza(v: Actualizari.Versiune) {
            if (!Actualizari.poateInstala(ctx)) {
                stare = "Android cere o permisiune o singură dată: activează „Permite din această sursă” pentru Emailuri MOMO, apoi revino aici și apasă din nou „Instalează”."
                Actualizari.cerePermisiuneInstalare(ctx)
                return
            }
            lucreaza = true; progres = 0; aEsuat = false; stare = "Descarc versiunea ${v.nume}…"
            scope.launch {
                try {
                    val f = withContext(Dispatchers.IO) { Actualizari.descarca(ctx, v) { progres = it } }
                    stare = "Descărcat. Apasă „Instalează” în fereastra Android."
                    Actualizari.instaleaza(ctx, f)
                } catch (e: Exception) {
                    aEsuat = true
                    stare = "Nu a mers din aplicație (${e.message}). Apasă „Descarcă din browser”."
                } finally { lucreaza = false }
            }
        }

        LaunchedEffect(Unit) {
            try {
                noua = withContext(Dispatchers.IO) { Actualizari.verifica() }
                stare = if (noua == null) "Ai ultima versiune (${Actualizari.versiuneaMea}). ✓"
                else "Versiune nouă: ${noua!!.nume}  (tu ai ${Actualizari.versiuneaMea})."
            } catch (e: Exception) {
                aEsuat = true
                stare = "Nu am putut verifica (${e.message})."
            } finally { lucreaza = false }
        }

        AlertDialog(
            onDismissRequest = { if (!lucreaza) onInchide() },
            title = { Text("Update aplicație") },
            text = {
                Column {
                    Text(stare)
                    if (progres >= 0) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(progress = { progres / 100f }, modifier = Modifier.fillMaxWidth())
                        Text("$progres%", fontSize = 12.sp, color = Gri)
                    }
                    if (aEsuat || noua != null) {
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = { deschide(Actualizari.LINK_DIRECT) }) { Text("Descarcă din browser") }
                    }
                }
            },
            confirmButton = {
                val v = noua
                if (v != null && !lucreaza) Button(onClick = { instaleaza(v) }) { Text("Instalează") }
            },
            dismissButton = { if (!lucreaza) TextButton(onClick = onInchide) { Text("Închide") } }
        )
    }

    // =====================================================================
    //  UTILE
    // =====================================================================

    private fun lei(x: Double) = String.format(Locale("ro", "RO"), "%,.2f lei", x)
    private fun fmtNr(x: Double) = if (x == Math.floor(x)) x.toLong().toString() else x.toString()

    private fun deschide(link: String) {
        if (link.isBlank()) return
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } catch (e: Exception) { toast("Nu am putut deschide linkul") }
    }

    private fun clipboard(): String? {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
