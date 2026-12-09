package ro.momo.emailuri

import android.content.Context
import android.net.Uri
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Un cont conectat (Firmă sau Personal): adresa scriptului Google și codul de acces. */
data class Cont(val cheie: String, val nume: String, val url: String, val token: String)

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

    /**
     * Salvează un cont din linkul de conectare:
     * momoemailuri://config?cont=firma&url=https://script.google.com/macros/s/.../exec&token=...
     * Întoarce numele contului salvat sau null dacă linkul nu e valid.
     */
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

    fun sterge(ctx: Context, cheie: String) {
        ctx.getSharedPreferences(PREF, Context.MODE_PRIVATE).edit()
            .remove("${cheie}_url").remove("${cheie}_token").apply()
    }
}

/** Un rând din panou (factură, reminder, email). */
data class Element(
    val id: String, val titlu: String, val detaliu: String, val suma: String,
    val scad: String, val intarziat: Boolean, val link: String, val pdf: String
)

data class Panou(
    val remindere: List<Element>, val plati: List<Element>, val marcate: List<Element>,
    val deRaspuns: List<Element>, val reinnoiri: List<Element>, val astept: List<Element>,
    val deVerificat: List<Element>, val contabil: Int, val esteFirma: Boolean
)

object Api {
    val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS).readTimeout(120, TimeUnit.SECONDS)
        .followRedirects(true).followSslRedirects(true).build()

    fun date(c: Cont): Panou = parse(cere(c, mapOf("op" to "date")))

    fun actiune(c: Cont, tip: String, id: String): Panou =
        parse(cere(c, mapOf("op" to "act", "tip" to tip, "id" to id)))

    private fun cere(c: Cont, param: Map<String, String>): JSONObject {
        val b = c.url.toHttpUrlOrNull()?.newBuilder() ?: throw RuntimeException("Adresa contului nu e validă")
        b.addQueryParameter("api", "1").addQueryParameter("token", c.token)
        param.forEach { (k, v) -> b.addQueryParameter(k, v) }
        val req = Request.Builder().url(b.build()).header("User-Agent", "emailuri-momo-android").build()
        client.newCall(req).execute().use { r ->
            val s = r.body?.string().orEmpty()
            if (!r.isSuccessful) throw RuntimeException("Serverul Google a răspuns ${r.code}")
            val j = try { JSONObject(s) } catch (e: Exception) {
                throw RuntimeException("Răspuns neașteptat de la Google. Reconectează contul.")
            }
            if (j.has("eroare")) throw RuntimeException(j.getString("eroare"))
            return j
        }
    }

    private fun lista(j: JSONObject, cheie: String): List<Element> {
        val a = j.optJSONArray(cheie) ?: return emptyList()
        return (0 until a.length()).map { i ->
            val o = a.getJSONObject(i)
            Element(
                id = o.optString("id"), titlu = o.optString("titlu"), detaliu = o.optString("detaliu"),
                suma = o.optString("suma"), scad = o.optString("scad"), intarziat = o.optBoolean("intarziat"),
                link = o.optString("link"), pdf = o.optString("pdf")
            )
        }
    }

    private fun parse(j: JSONObject) = Panou(
        remindere = lista(j, "remindere"), plati = lista(j, "plati"), marcate = lista(j, "marcate"),
        deRaspuns = lista(j, "deRaspuns"), reinnoiri = lista(j, "reinnoiri"), astept = lista(j, "astept"),
        deVerificat = lista(j, "deVerificat"), contabil = j.optInt("contabil", 0),
        esteFirma = j.optString("cont") == "FIRMA"
    )
}
