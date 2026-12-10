package ro.momo.emailuri

import android.content.Context
import android.net.Uri
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Un cont conectat (Firmă sau Personal): adresa scriptului Google și codul de acces. */
data class Cont(val cheie: String, val nume: String, val url: String, val token: String) {
    val esteFirma get() = cheie == "firma"
}

object Config {
    private const val PREF = "conturi"
    private val ORDINE = listOf("firma" to "Firmă", "personal" to "Personal")

    fun conturi(ctx: Context): List<Cont> {
        val p = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE)
        return ORDINE.mapNotNull { (cheie, nume) ->
            val url = p.getString("${cheie}_url", null)
            val token = p.getString("${cheie}_token", null)
            if (url.isNullOrBlank() || token.isNullOrBlank()) null else Cont(cheie, nume, url, token)
        }
    }

    /** momoemailuri://config?cont=firma&url=https://script.google.com/macros/s/.../exec&token=... */
    fun dinLink(ctx: Context, uri: Uri?): String? {
        if (uri == null || uri.scheme != "momoemailuri") return null
        val cheie = uri.getQueryParameter("cont")?.lowercase() ?: return null
        val url = uri.getQueryParameter("url") ?: return null
        val token = uri.getQueryParameter("token") ?: return null
        val nume = ORDINE.firstOrNull { it.first == cheie }?.second ?: return null
        if (!url.startsWith("https://script.google.com/")) return null
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .putString("${cheie}_url", url).putString("${cheie}_token", token).apply()
        return nume
    }

    fun dinText(ctx: Context, text: String?): List<String> {
        if (text.isNullOrBlank()) return emptyList()
        return Regex("momoemailuri://config\\?[^\\s\"'<>]+").findAll(text)
            .mapNotNull { dinLink(ctx, Uri.parse(it.value)) }.toList()
    }

    /** Conectare automată: cere conturile de la scriptul firmei (fără nimic de făcut de utilizator). */
    fun automat(ctx: Context): List<String> {
        val url = BuildConfig.URL_PERECHE.toHttpUrlOrNull()?.newBuilder()
            ?.addQueryParameter("api", "1")?.addQueryParameter("op", "pereche")?.build() ?: return emptyList()
        val req = Request.Builder().url(url).header("User-Agent", "emailuri-momo-android").build()
        val s = Api.client.newCall(req).execute().use { it.body?.string().orEmpty() }
        val a = JSONObject(s).optJSONArray("conturi") ?: return emptyList()
        val ed = ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
        val salvate = mutableListOf<String>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val cheie = o.optString("cont"); val u = o.optString("url"); val t = o.optString("token")
            val nume = ORDINE.firstOrNull { it.first == cheie }?.second ?: continue
            if (!u.startsWith("https://script.google.com/") || t.isBlank()) continue
            ed.putString("${cheie}_url", u).putString("${cheie}_token", t)
            salvate += nume
        }
        ed.apply()
        return salvate
    }
}

/** O factură din registru. stare: deplatit / platit / reinnoire / verificat */
data class Factura(
    val id: String, val categorie: String, val titlu: String, val detaliu: String,
    val suma: String, val sumaNr: Double, val scad: String, val zile: Int?, val primit: String,
    val stare: String, val link: String, val pdf: String
)

/** Un reminder (asigurare, rovinietă, ITP, rate...) din foaia Remindere. */
data class Reminder(
    val rand: Int, val ce: String, val suma: String, val sumaNr: Double, val data: String, val dataIso: String,
    val zile: Int?, val repeta: String, val platit: Boolean, val nota: String
)

/** Un email (fir de discuție) dintr-o categorie. */
data class Email(
    val id: String, val titlu: String, val detaliu: String, val fragment: String,
    val primit: String, val link: String, val necitit: Boolean, val pdf: Int
)

data class Categorie(val cheie: String, val nume: String)

data class Atasament(val nume: String, val kb: Int)
data class Mesaj(val id: String, val de: String, val catre: String, val data: String, val text: String, val atasamente: List<Atasament>)
data class Fir(val id: String, val subiect: String, val link: String, val mesaje: List<Mesaj>,
               val expeditor: String = "", val blocat: Boolean = false, val rezolvat: Boolean = false)

data class Acasa(
    val firma: Boolean, val actualizat: String,
    val dePlatit: List<Factura>, val platite: List<Factura>, val reinnoiri: List<Factura>, val deVerificat: List<Factura>,
    val remindere: List<Reminder>, val categorii: List<Categorie>,
    val marcate: List<Email>, val deRaspuns: List<Email>, val astept: List<Email>, val contabil: Int,
    val avertisment: String = ""
)

object Api {
    val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(true).build()

    fun acasa(c: Cont): Acasa = parseAcasa(cere(c, mapOf("op" to "acasa")))

    /** Varianta cu textul brut, ca să-l ținem în memoria telefonului (pornire instantă). */
    fun acasaText(c: Cont): String = cere(c, mapOf("op" to "acasa")).toString()
    fun acasaDinText(s: String): Acasa = parseAcasa(JSONObject(s))

    fun categorie(c: Cont, cheie: String, rezolvate: Boolean = false): List<Email> =
        emailuri(cere(c, mapOf("op" to "categorie", "cheie" to cheie, "rezolvate" to if (rezolvate) "1" else "0")).optJSONArray("emailuri"))

    fun blocati(c: Cont): List<String> {
        val a = cere(c, mapOf("op" to "blocati")).optJSONArray("blocati") ?: return emptyList()
        return (0 until a.length()).map { a.getString(it) }
    }

    fun mesaj(c: Cont, id: String): Fir {
        val j = cere(c, mapOf("op" to "mesaj", "id" to id))
        val a = j.optJSONArray("mesaje")
        val mesaje = if (a == null) emptyList() else (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            val at = o.optJSONArray("atasamente")
            Mesaj(o.optString("id"), o.optString("de"), o.optString("catre"), o.optString("data"), o.optString("text"),
                if (at == null) emptyList() else (0 until at.length()).map { k ->
                    val x = at.getJSONObject(k); Atasament(x.optString("nume"), x.optInt("kb"))
                })
        }
        return Fir(j.optString("id"), j.optString("subiect"), j.optString("link"), mesaje,
            j.optString("expeditor"), j.optBoolean("blocat"), j.optBoolean("rezolvat"))
    }

    /** Descarcă un PDF/atașament prin scriptul contului (fără Drive, fără alegere de cont). */
    fun fisier(c: Cont, param: Map<String, String>, dir: java.io.File): Pair<java.io.File, String> {
        val j = cere(c, mapOf("op" to "fisier") + param)
        val bytes = android.util.Base64.decode(j.optString("b64"), android.util.Base64.DEFAULT)
        val nume = j.optString("nume").ifBlank { "fisier.pdf" }.replace(Regex("[^\\w.\\- ]"), "_")
        dir.mkdirs()
        val f = java.io.File(dir, nume)
        f.writeBytes(bytes)
        return f to j.optString("mime")
    }

    fun actiune(c: Cont, param: Map<String, String>) {
        cere(c, mapOf("op" to "act2") + param)
    }

    private fun cere(c: Cont, param: Map<String, String>): JSONObject {
        val b = c.url.toHttpUrlOrNull()?.newBuilder() ?: throw RuntimeException("Adresa contului nu e validă")
        b.addQueryParameter("api", "1").addQueryParameter("token", c.token)
        param.forEach { (k, v) -> b.addQueryParameter(k, v) }
        val req = Request.Builder().url(b.build()).header("User-Agent", "emailuri-momo-android").build()
        client.newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw RuntimeException("Serverul Google a răspuns ${r.code}")
            val j = try { JSONObject(s) } catch (e: Exception) {
                throw RuntimeException("Răspuns neașteptat de la Google. Încearcă din nou.")
            }
            if (j.has("eroare")) throw RuntimeException(j.getString("eroare"))
            return j
        }
    }

    private fun intSauNull(o: JSONObject, k: String): Int? = if (!o.has(k) || o.isNull(k)) null else o.optInt(k)

    private fun facturi(a: JSONArray?): List<Factura> {
        if (a == null) return emptyList()
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Factura(
                o.optString("id"), o.optString("categorie"), o.optString("titlu"), o.optString("detaliu"),
                o.optString("suma"), o.optDouble("sumaNr", 0.0), o.optString("scad"), intSauNull(o, "zile"),
                o.optString("primit"), o.optString("stare"), o.optString("link"), o.optString("pdf")
            )
        }
    }

    private fun remindere(a: JSONArray?): List<Reminder> {
        if (a == null) return emptyList()
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Reminder(
                o.optInt("rand"), o.optString("ce"), o.optString("suma"), o.optDouble("sumaNr", 0.0),
                o.optString("data"), o.optString("dataIso"), intSauNull(o, "zile"), o.optString("repeta", "nu"),
                o.optBoolean("platit"), o.optString("nota")
            )
        }
    }

    private fun emailuri(a: JSONArray?): List<Email> {
        if (a == null) return emptyList()
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Email(
                o.optString("id"), o.optString("titlu"), o.optString("detaliu"), o.optString("fragment"),
                o.optString("primit"), o.optString("link"), o.optBoolean("necitit"), o.optInt("pdf")
            )
        }
    }

    private fun parseAcasa(j: JSONObject): Acasa {
        val ca = j.optJSONArray("categorii")
        val cat = if (ca == null) emptyList() else (0 until ca.length()).map {
            val o = ca.getJSONObject(it); Categorie(o.optString("cheie"), o.optString("nume"))
        }
        return Acasa(
            firma = j.optString("cont") == "FIRMA", actualizat = j.optString("actualizat"),
            dePlatit = facturi(j.optJSONArray("deplatit")), platite = facturi(j.optJSONArray("platite")),
            reinnoiri = facturi(j.optJSONArray("reinnoiri")), deVerificat = facturi(j.optJSONArray("deverificat")),
            remindere = remindere(j.optJSONArray("remindere")), categorii = cat,
            marcate = emailuri(j.optJSONArray("marcate")), deRaspuns = emailuri(j.optJSONArray("deraspuns")),
            astept = emailuri(j.optJSONArray("astept")), contabil = j.optInt("contabil", 0),
            avertisment = j.optString("avertisment")
        )
    }
}

/** Memorie rapidă în aplicație: ce s-a deschis o dată se arată instant a doua oară. */
object Memorie {
    val categorii = HashMap<String, List<Email>>()
    val fire = HashMap<String, Fir>()
    val fisiere = HashMap<String, Pair<java.io.File, String>>()
}
