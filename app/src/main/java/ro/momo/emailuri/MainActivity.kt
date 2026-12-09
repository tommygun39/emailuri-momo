package ro.momo.emailuri

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Albastru = Color(0xFF1A73E8)
private val Verde = Color(0xFF188038)
private val Rosu = Color(0xFFD93025)
private val Gri = Color(0xFF5F6368)
private val Fundal = Color(0xFFF6F7F9)

class MainActivity : ComponentActivity() {

    private val versiuneConfig = mutableIntStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        trateazaLink(intent)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Albastru)) {
                Surface(Modifier.fillMaxSize(), color = Fundal) { Ecran(versiuneConfig.intValue) }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        trateazaLink(intent)
    }

    private fun trateazaLink(intent: Intent?) {
        val nume = Config.dinLink(this, intent?.data) ?: return
        Toast.makeText(this, "Cont conectat: $nume", Toast.LENGTH_LONG).show()
        versiuneConfig.intValue++
    }

    @Composable
    private fun Ecran(versiuneCfg: Int) {
        val ctx = this
        val scope = rememberCoroutineScope()
        var conturi by remember(versiuneCfg) { mutableStateOf(Config.conturi(ctx)) }
        var selectat by remember { mutableIntStateOf(0) }
        var panou by remember { mutableStateOf<Panou?>(null) }
        var incarca by remember { mutableStateOf(false) }
        var eroare by remember { mutableStateOf<String?>(null) }
        var arataUpdate by remember { mutableStateOf(false) }
        var versiuneNoua by remember { mutableStateOf<Actualizari.Versiune?>(null) }

        if (selectat >= conturi.size) selectat = 0
        val cont = conturi.getOrNull(selectat)

        fun reincarca() {
            val c = cont ?: return
            incarca = true; eroare = null
            scope.launch {
                try {
                    panou = withContext(Dispatchers.IO) { Api.date(c) }
                } catch (e: Exception) {
                    eroare = e.message ?: "Nu s-au putut încărca datele"
                } finally { incarca = false }
            }
        }

        fun actiune(tip: String, id: String) {
            val c = cont ?: return
            incarca = true; eroare = null
            scope.launch {
                try {
                    panou = withContext(Dispatchers.IO) { Api.actiune(c, tip, id) }
                } catch (e: Exception) {
                    eroare = e.message ?: "Acțiunea nu a mers"
                } finally { incarca = false }
            }
        }

        LaunchedEffect(cont) { panou = null; reincarca() }
        LaunchedEffect(Unit) {
            if (Config.conturi(ctx).isEmpty()) {
                val n = try { withContext(Dispatchers.IO) { Config.automat(ctx) } } catch (e: Exception) { emptyList() }
                if (n.isNotEmpty()) { conturi = Config.conturi(ctx); toast("Conectat automat: ${n.joinToString()}") }
            }
        }
        LaunchedEffect(Unit) {
            versiuneNoua = try { withContext(Dispatchers.IO) { Actualizari.verifica() } } catch (e: Exception) { null }
        }

        Column(Modifier.fillMaxSize()) {
            // Bara de sus
            Row(
                Modifier.fillMaxWidth().background(Color.White).padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("📋 Emailuri MOMO", fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = { arataUpdate = true }) {
                    Text(if (versiuneNoua != null) "Update ●" else "Update", color = if (versiuneNoua != null) Rosu else Albastru)
                }
                Spacer(Modifier.width(6.dp))
                OutlinedButton(onClick = { reincarca() }, enabled = cont != null && !incarca) { Text("↻") }
            }
            if (versiuneNoua != null) {
                Text(
                    "Versiune nouă disponibilă: ${versiuneNoua!!.nume} — apasă Update",
                    color = Color.White, fontSize = 13.sp,
                    modifier = Modifier.fillMaxWidth().background(Rosu).padding(8.dp)
                )
            }

            if (conturi.isEmpty()) {
                Conectare(onLipit = { conturi = Config.conturi(ctx) })
            } else {
                if (conturi.size > 1) {
                    TabRow(selectedTabIndex = selectat, containerColor = Color.White) {
                        conturi.forEachIndexed { i, c ->
                            Tab(selected = i == selectat, onClick = { selectat = i },
                                text = { Text(if (c.cheie == "firma") "🏢 ${c.nume}" else "🏠 ${c.nume}") })
                        }
                    }
                }
                if (incarca) LinearProgressIndicator(Modifier.fillMaxWidth())
                eroare?.let {
                    Text("⚠️ $it", color = Rosu, modifier = Modifier.fillMaxWidth().background(Color(0xFFFCE8E6)).padding(10.dp))
                }
                val p = panou
                if (p == null && incarca) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                } else if (p != null) {
                    Lista(p, ::actiune, onAdaugaCont = { conturi = Config.conturi(ctx) }, conturi = conturi)
                }
            }
        }

        if (arataUpdate) DialogUpdate(onInchide = { arataUpdate = false })
    }

    @Composable
    private fun Lista(p: Panou, actiune: (String, String) -> Unit, onAdaugaCont: () -> Unit, conturi: List<Cont>) {
        val sectiuni = buildList {
            add(Sectiune("🔔 Remindere plăți viitoare", p.remindere, "Adaugă plăți viitoare în registru, fila „Remindere”.",
                listOf("✓ Plătit" to "reminderPlatit")))
            add(Sectiune("💳 De plătit", p.plati, "Nimic de plătit. 🎉", listOf("✓ Plătit" to "platit")))
            add(Sectiune("⭐ Marcate de tine", p.marcate, "Nicio steluță.", listOf("✓ Rezolvat" to "stea", "Amână 3 zile" to "amana")))
            add(Sectiune("✉️ De răspuns", p.deRaspuns, "Ai răspuns la tot.", listOf("✓ Am răspuns" to "raspuns", "Amână 3 zile" to "amana")))
            add(Sectiune("🔁 Expiră / reînnoiri", p.reinnoiri, "Nimic care expiră curând.", listOf("✓ Rezolvat" to "platit")))
            add(Sectiune("⏳ Aștepți răspuns", p.astept, "Nu aștepți nimic.", listOf("Nu mai aștept" to "astept")))
            if (p.deVerificat.isNotEmpty())
                add(Sectiune("🔎 De verificat", p.deVerificat, "", listOf("E plătită" to "platit", "NU e plătită" to "neplatit")))
        }
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 12.dp)) {
            sectiuni.forEach { s ->
                item(key = "t_" + s.titlu) { TitluSectiune(s.titlu, s.iteme.size) }
                if (s.iteme.isEmpty()) {
                    item(key = "g_" + s.titlu) { Text(s.gol, color = Gri, fontSize = 14.sp, modifier = Modifier.padding(6.dp)) }
                } else {
                    items(s.iteme, key = { s.titlu + it.id }) { e -> CardElement(e, s.butoane, actiune) }
                }
            }
            if (p.esteFirma) {
                item(key = "contabil") {
                    TitluSectiune("📁 De trimis la contabil", p.contabil)
                    if (p.contabil > 0) {
                        Card(Modifier.fillMaxWidth().padding(bottom = 8.dp), colors = CardDefaults.cardColors(containerColor = Color.White)) {
                            Column(Modifier.padding(12.dp)) {
                                Text("Emailuri cu documente pentru contabil (facturi furnizori, Google Ads, hosting).", color = Gri, fontSize = 13.sp)
                                Spacer(Modifier.height(8.dp))
                                Button(onClick = { actiune("contabilTrimis", "") }, colors = ButtonDefaults.buttonColors(containerColor = Verde)) {
                                    Text("✓ Le-am trimis pe toate")
                                }
                            }
                        }
                    } else Text("Nimic de trimis.", color = Gri, fontSize = 14.sp, modifier = Modifier.padding(6.dp))
                }
            }
            item(key = "subsol") {
                Column(Modifier.padding(vertical = 24.dp)) {
                    if (conturi.size < 2) {
                        Text("Ai conectat doar contul ${conturi.firstOrNull()?.nume}. Pentru al doilea cont deschide pe telefon " +
                            "pagina de conectare a celuilalt cont și apasă „Conectează aplicația”.", color = Gri, fontSize = 13.sp)
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = {
                            val n = Config.dinText(this@MainActivity, clipboard())
                            toast(if (n.isEmpty()) "Nu am găsit un link de conectare copiat." else "Conectat: ${n.joinToString()}")
                            onAdaugaCont()
                        }) { Text("Lipește link de conectare") }
                    }
                    Text("Versiunea ${Actualizari.versiuneaMea}", color = Gri, fontSize = 12.sp, modifier = Modifier.padding(top = 12.dp))
                }
            }
        }
    }

    private data class Sectiune(val titlu: String, val iteme: List<Element>, val gol: String, val butoane: List<Pair<String, String>>)

    @Composable
    private fun TitluSectiune(titlu: String, nr: Int) {
        Row(Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 6.dp, start = 4.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(titlu, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text("$nr", fontSize = 13.sp, modifier = Modifier.background(Color(0xFFE8EAED), RoundedCornerShape(10.dp)).padding(horizontal = 8.dp, vertical = 1.dp))
        }
    }

    @Composable
    private fun CardElement(e: Element, butoane: List<Pair<String, String>>, actiune: (String, String) -> Unit) {
        Card(
            Modifier.fillMaxWidth().padding(bottom = 8.dp),
            colors = CardDefaults.cardColors(containerColor = if (e.intarziat) Color(0xFFFFF4F3) else Color.White),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(Modifier.padding(12.dp)) {
                Text(e.titlu, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
                if (e.detaliu.isNotBlank())
                    Text(e.detaliu, color = Gri, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (e.suma.isNotBlank() || e.scad.isNotBlank()) {
                    Row(Modifier.padding(top = 6.dp)) {
                        if (e.suma.isNotBlank()) Text(e.suma, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        if (e.suma.isNotBlank() && e.scad.isNotBlank()) Text("  ·  ", color = Gri)
                        if (e.scad.isNotBlank())
                            Text((if (e.intarziat) "întârziat · " else "") + e.scad, color = if (e.intarziat) Rosu else Color.Unspecified,
                                fontWeight = if (e.intarziat) FontWeight.Bold else FontWeight.Normal)
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    butoane.forEachIndexed { i, (text, tip) ->
                        Button(
                            onClick = { actiune(tip, e.id) }, modifier = Modifier.weight(1f),
                            colors = ButtonDefaults.buttonColors(containerColor = if (i == 0) Verde else Color(0xFFE8F0FE),
                                contentColor = if (i == 0) Color.White else Albastru)
                        ) { Text(text, fontSize = 13.sp, maxLines = 1) }
                    }
                    if (e.link.isNotBlank())
                        OutlinedButton(onClick = { deschide(e.link) }, modifier = Modifier.weight(1f)) { Text("Deschide", fontSize = 13.sp) }
                    if (e.pdf.isNotBlank())
                        OutlinedButton(onClick = { deschide(e.pdf) }) { Text("PDF", fontSize = 13.sp) }
                }
            }
        }
    }

    @Composable
    private fun Conectare(onLipit: () -> Unit) {
        Column(Modifier.fillMaxSize().padding(20.dp)) {
            Text("Conectează conturile", fontWeight = FontWeight.Bold, fontSize = 20.sp)
            Spacer(Modifier.height(12.dp))
            Text(
                "1. Pe telefon, în Chrome, deschide linkul de conectare al contului de firmă (îl găsești în emailul " +
                    "„Conectează aplicația Emailuri MOMO” sau în fișierul LINKURI din D:\\email si facturi).\n\n" +
                    "2. Apasă butonul albastru „Conectează aplicația”. Aplicația se deschide singură și contul apare aici.\n\n" +
                    "3. Repetă pentru contul personal.",
                fontSize = 15.sp
            )
            Spacer(Modifier.height(20.dp))
            OutlinedButton(onClick = {
                val n = Config.dinText(this@MainActivity, clipboard())
                toast(if (n.isEmpty()) "Nu am găsit un link de conectare copiat." else "Conectat: ${n.joinToString()}")
                onLipit()
            }) { Text("Am copiat linkul — lipește-l") }
        }
    }

    @Composable
    private fun DialogUpdate(onInchide: () -> Unit) {
        val scope = rememberCoroutineScope()
        var stare by remember { mutableStateOf("Verific dacă există o versiune nouă…") }
        var noua by remember { mutableStateOf<Actualizari.Versiune?>(null) }
        var progres by remember { mutableIntStateOf(-1) }
        var lucreaza by remember { mutableStateOf(true) }

        LaunchedEffect(Unit) {
            try {
                noua = withContext(Dispatchers.IO) { Actualizari.verifica() }
                stare = if (noua == null) "Ai ultima versiune (${Actualizari.versiuneaMea}). ✓"
                else "Versiune nouă: ${noua!!.nume} (tu ai ${Actualizari.versiuneaMea})."
            } catch (e: Exception) {
                stare = "Nu am putut verifica: ${e.message}"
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
                }
            },
            confirmButton = {
                val v = noua
                if (v != null && !lucreaza) {
                    TextButton(onClick = {
                        val ctx = this@MainActivity
                        if (!Actualizari.poateInstala(ctx)) {
                            stare = "Permite instalarea pentru „Emailuri MOMO”, apoi întoarce-te și apasă din nou Instalează."
                            Actualizari.cerePermisiuneInstalare(ctx)
                            return@TextButton
                        }
                        lucreaza = true; progres = 0; stare = "Descarc versiunea ${v.nume}…"
                        scope.launch {
                            try {
                                val f = withContext(Dispatchers.IO) { Actualizari.descarca(ctx, v) { progres = it } }
                                stare = "Gata. Confirmă instalarea."
                                Actualizari.instaleaza(ctx, f)
                            } catch (e: Exception) {
                                stare = "Descărcarea a eșuat: ${e.message}"
                            } finally { lucreaza = false }
                        }
                    }) { Text("Instalează") }
                }
            },
            dismissButton = { if (!lucreaza) TextButton(onClick = onInchide) { Text("Închide") } }
        )
    }

    private fun deschide(link: String) {
        try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(link))) } catch (e: Exception) { toast("Nu am putut deschide linkul") }
    }

    private fun clipboard(): String? {
        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        return cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(this)?.toString()
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}
