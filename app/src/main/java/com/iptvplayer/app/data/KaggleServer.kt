package com.iptvplayer.app.data

import android.util.Base64
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/**
 * F-STUDIO sunucusunu kullanıcının kendi Kaggle hesabında (ücretsiz GPU, haftada ~30 saat) açar.
 * Uygulama özel bir not defteri gönderir; not defteri bu depoyu indirip `server/kaggle_kernel.py`'ı çalıştırır,
 * adresini eşleşme koduna yayınlar ve istek gelmeyince kendiliğinden kapanır.
 */
object KaggleServer {
    const val SLUG = "fstudio-iptv"
    private const val API = "https://www.kaggle.com/api/v1"
    private const val REPO = "https://github.com/FatihKoc81/IPTV-Player.git"
    const val IDLE_MINUTES = 20

    /** Not defterinin kaynağı: ayarlar base64 içinde, kod depodan gelir. */
    fun bootstrap(cfg: DubConfig, branch: String = "main"): String {
        val params = JSONObject()
            .put("F_STUDIO_PASS", cfg.password)
            .put("F_STUDIO_PAIR_CODE", cfg.pairCode.trim().lowercase())
            .put("F_STUDIO_IDLE_MIN", IDLE_MINUTES.toString())
        // ElevenLabs anahtarı yalnızca kullanıcının kendi özel Kaggle not defterine gider
        if (cfg.elevenKey.isNotBlank()) params.put("ELEVENLABS_API_KEY", cfg.elevenKey.trim())
        val p64 = Base64.encodeToString(params.toString().toByteArray(), Base64.NO_WRAP)
        return """
            |# F-STUDIO dublaj sunucusu (F TV açtı). Sesler telefonda; boşta kalınca kendiliğinden kapanır.
            |import base64, json, os, subprocess, sys
            |os.environ.update(json.loads(base64.b64decode("$p64")))
            |subprocess.run(["git", "clone", "-q", "--depth", "1", "-b", "$branch", "$REPO", "/tmp/iptv"], check=True)
            |sys.exit(subprocess.call([sys.executable, "/tmp/iptv/server/kaggle_kernel.py"]))
            |""".trimMargin()
    }

    /** "running", "queued", "complete", "error", "cancelAcknowledged" … ya da hiç çalışmadıysa "". */
    fun status(cfg: DubConfig): Pair<String, String> {
        val (code, text) = call(cfg, "GET", "$API/kernels/status?userName=${cfg.kaggleUser.trim()}&kernelSlug=$SLUG", null)
        if (code == 404) return "" to ""
        check(cfg, code, text)
        val o = JSONObject(text)
        return o.optString("status") to o.optString("failureMessage")
    }

    fun isActive(status: String) = status in setOf("running", "queued")

    fun push(cfg: DubConfig) {
        val body = JSONObject()
            .put("slug", "${cfg.kaggleUser.trim()}/$SLUG")
            .put("newTitle", SLUG)
            .put("text", bootstrap(cfg))
            .put("language", "python")
            .put("kernelType", "script")
            .put("isPrivate", true)
            .put("enableGpu", true)
            .put("enableInternet", true)
            .put("datasetDataSources", JSONArray())
            .put("competitionDataSources", JSONArray())
            .put("kernelDataSources", JSONArray())
            .put("categoryIds", JSONArray())
        val (code, text) = call(cfg, "POST", "$API/kernels/push", body.toString())
        check(cfg, code, text)
        val err = runCatching { JSONObject(text).optString("error") }.getOrNull().orEmpty()
        if (err.isNotBlank()) throw IOException(explain(err))
    }

    private fun explain(err: String) = when {
        err.contains("phone", true) || err.contains("verif", true) ->
            "Kaggle hesabın telefonla doğrulanmamış; GPU ve internet için kaggle.com → Settings → Phone verification."
        err.contains("quota", true) || err.contains("limit", true) ->
            "Kaggle haftalık GPU süren dolmuş olabilir: $err"
        else -> "Kaggle: $err"
    }

    /** Anahtar alanlarının karışmasını yakalar (ElevenLabs anahtarı "sk_" ile başlar, Kaggle anahtarı KGAT_ ya da 32 haneli). */
    fun keyProblem(cfg: DubConfig): String? {
        val k = cfg.kaggleKey.trim()
        return when {
            k.startsWith("sk_") -> "Kaggle API anahtarı alanına ElevenLabs anahtarı yazılmış. Kaggle anahtarını (kaggle.com → Settings → API) " +
                "Kaggle alanına, ElevenLabs anahtarını alttaki ElevenLabs alanına yaz."
            k.isNotEmpty() && !k.startsWith("KGAT_") && !Regex("^[0-9a-fA-F]{32}$").matches(k) ->
                "Kaggle API anahtarı biçimi tanınmadı. kaggle.com → Settings → API → \"Create New Token\" ile yeni anahtar al."
            else -> null
        }
    }

    private fun check(cfg: DubConfig, code: Int, text: String) {
        if (code == 401 || code == 403) {
            keyProblem(cfg)?.let { throw IOException(it) }
            val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
            throw IOException("Kaggle girişi reddedildi (HTTP $code): kullanıcı adı ya da API anahtarı hatalı ya da süresi dolmuş." +
                (if (msg.isNotBlank()) " Kaggle: $msg" else "") + " kaggle.com → Settings → API'den yeni anahtar alabilirsin.")
        }
        if (code !in 200..299) {
            val msg = runCatching { JSONObject(text).optString("message") }.getOrNull().orEmpty()
            throw IOException(explain(msg.ifBlank { "HTTP $code" }))
        }
    }

    private fun call(cfg: DubConfig, method: String, url: String, body: String?): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 15_000
            c.readTimeout = 60_000
            val key = cfg.kaggleKey.trim()
            // Yeni Kaggle anahtarları (KGAT_…) Bearer, eski kaggle.json anahtarları kullanıcı adı + anahtar
            c.setRequestProperty(
                "Authorization",
                if (key.startsWith("KGAT_")) "Bearer $key"
                else "Basic " + Base64.encodeToString("${cfg.kaggleUser.trim()}:$key".toByteArray(), Base64.NO_WRAP),
            )
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = try {
                c.responseCode
            } catch (e: IOException) {
                throw IOException("Kaggle'a ulaşılamadı: ${e.message}")
            }
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.use { it.readBytes().toString(Charsets.UTF_8) } ?: ""
            return code to text
        } finally {
            c.disconnect()
        }
    }
}
