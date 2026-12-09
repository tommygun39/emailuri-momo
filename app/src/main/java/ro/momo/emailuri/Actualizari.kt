package ro.momo.emailuri

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Actualizarea aplicației din interiorul ei: verifică versiune.json din repository-ul public cu APK-uri,
 * descarcă APK-ul nou și deschide instalarea (Android cere confirmarea ta).
 */
object Actualizari {
    data class Versiune(val cod: Int, val nume: String, val urlApk: String)

    private val client = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()

    val versiuneaMea get() = BuildConfig.VERSION_NAME

    /** Link direct spre ultimul APK (se deschide în browser dacă instalarea din aplicație nu merge). */
    val LINK_DIRECT get() = "https://github.com/${BuildConfig.REPO_ACTUALIZARI}/releases/latest/download/emailuri-momo.apk"

    /**
     * Versiunea nouă, dacă există (altfel null). Aruncă excepție dacă nu se poate verifica.
     * Citește versiune.json din repository-ul public cu APK-uri:
     * {"cod": 7, "nume": "1.0.7", "apk": "https://github.com/.../raw/main/emailuri-momo.apk"}
     */
    fun verifica(): Versiune? {
        val repo = BuildConfig.REPO_ACTUALIZARI
        val req = Request.Builder()
            .url("https://raw.githubusercontent.com/$repo/main/versiune.json?t=${System.currentTimeMillis() / 60000}")
            .header("User-Agent", "emailuri-momo-android")
            .header("Cache-Control", "no-cache")
            .build()
        val json = client.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw RuntimeException("pagina de versiuni a răspuns ${r.code}")
            JSONObject(r.body?.string() ?: "{}")
        }
        val cod = json.optInt("cod", 0)
        if (cod <= 0) return null
        val apk = json.optString("apk").ifBlank { "https://github.com/$repo/raw/main/emailuri-momo.apk" }
        val v = Versiune(cod, json.optString("nume", "1.0.$cod"), apk)
        return if (v.cod > BuildConfig.VERSION_CODE) v else null
    }

    /** Descarcă APK-ul; `progres` primește procentul (0-100). */
    fun descarca(context: Context, v: Versiune, progres: (Int) -> Unit): File {
        val dir = File(context.cacheDir, "actualizari").apply { mkdirs() }
        val f = File(dir, "emailuri-momo.apk")
        client.newCall(Request.Builder().url(v.urlApk).header("User-Agent", "emailuri-momo-android").build())
            .execute().use { r ->
                if (!r.isSuccessful) throw RuntimeException("descărcarea a eșuat (${r.code})")
                val body = r.body ?: throw RuntimeException("fișier gol")
                val total = body.contentLength()
                body.byteStream().use { input ->
                    f.outputStream().use { out ->
                        val buf = ByteArray(64 * 1024)
                        var citit = 0L
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            out.write(buf, 0, n)
                            citit += n
                            if (total > 0) progres((citit * 100 / total).toInt())
                        }
                    }
                }
            }
        return f
    }

    /** Android cere o singură dată permisiunea „instalează aplicații necunoscute” pentru aplicația asta. */
    fun poateInstala(context: Context) = context.packageManager.canRequestPackageInstalls()

    fun cerePermisiuneInstalare(context: Context) {
        context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    fun instaleaza(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fisiere", apk)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
