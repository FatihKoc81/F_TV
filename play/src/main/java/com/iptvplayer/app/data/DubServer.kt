package com.iptvplayer.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException

/**
 * Ses kayıtlarının telefondaki kopyası. Kaggle sunucusu her açılışta boş başlar; uygulama profili ve
 * kayıtları buradan yeniden yükler, böylece sesini bir kez kaydetmen yeter.
 */
class VoiceCache(context: Context) {
    private val root = File(context.filesDir, "voices").apply { mkdirs() }

    private fun dir(slug: String) = File(root, slug.replace(Regex("[^a-z0-9-]"), "_")).apply { mkdirs() }
    private fun metaFile(slug: String) = File(dir(slug), "meta.json")

    private fun meta(slug: String): JSONObject =
        runCatching { JSONObject(metaFile(slug).readText()) }.getOrElse { JSONObject().put("samples", JSONArray()) }

    private fun save(slug: String, m: JSONObject) = metaFile(slug).writeText(m.toString())

    fun has(slug: String) = samples(slug).isNotEmpty()

    private fun samples(slug: String): List<JSONObject> {
        val a = meta(slug).optJSONArray("samples") ?: JSONArray()
        return List(a.length()) { a.getJSONObject(it) }
    }

    /** Sunucuya gönderilen kaydı sakla ([serverId] sunucudaki kimliği). */
    fun add(slug: String, name: String, file: File, note: String, serverId: String) {
        val local = serverId + "." + file.extension.ifBlank { "wav" }
        file.copyTo(File(dir(slug), local), overwrite = true)
        val m = meta(slug).put("name", name)
        m.getJSONArray("samples").put(JSONObject().put("file", local).put("note", note).put("server", serverId))
        save(slug, m)
    }

    fun remove(slug: String, serverId: String) {
        val m = meta(slug)
        val keep = JSONArray()
        samples(slug).forEach { s ->
            if (s.optString("server") == serverId) File(dir(slug), s.getString("file")).delete() else keep.put(s)
        }
        save(slug, m.put("samples", keep))
    }

    fun setReference(slug: String, serverId: String) = save(slug, meta(slug).put("ref", serverId))

    /** Sunucuda bu ses yoksa profili oluşturup kayıtları yükler. Sunucudaki profil adını döndürür. */
    fun restore(client: DubClient, slug: String, progress: (String) -> Unit = {}): String {
        if (slug.isBlank() || client.voices().any { it.slug == slug }) return slug
        val list = samples(slug)
        if (list.isEmpty()) return slug
        val m = meta(slug)
        progress("Sesin sunucuya yükleniyor…")
        val profile = client.createProfile(m.optString("name").ifBlank { slug })
        val oldRef = m.optString("ref")
        var newRef: String? = null
        val updated = JSONArray()
        list.forEachIndexed { i, s ->
            progress("Sesin sunucuya yükleniyor (${i + 1}/${list.size})…")
            val f = File(dir(slug), s.getString("file"))
            if (!f.exists()) return@forEachIndexed
            val added = client.uploadSample(profile.slug, f, s.optString("note")).added ?: return@forEachIndexed
            if (s.optString("server") == oldRef) newRef = added.id
            updated.put(JSONObject().put("file", s.getString("file")).put("note", s.optString("note")).put("server", added.id))
        }
        newRef?.let { client.setReference(profile.slug, it) }
        save(slug, m.put("samples", updated).put("ref", newRef ?: ""))
        return profile.slug
    }
}

/** Sunucuyu hazır eder: açıksa bağlanır, kapalıysa (Kaggle ayarlıysa) Kaggle'da açar ve bekler. */
object DubServer {

    fun ensure(context: Context, cfg: DubConfig, progress: (String) -> Unit): DubClient {
        val client = DubClient(cfg)
        val up = runCatching { client.health() }
        if (up.isSuccess) return client
        if (!cfg.hasKaggle) throw up.exceptionOrNull() ?: IOException("Dublaj sunucusuna ulaşılamadı.")

        progress("Kaggle'a bağlanılıyor…")
        val (st, _) = KaggleServer.status(cfg)
        val started = System.currentTimeMillis()
        // Zaten çalışıyorsa adresini bekle; değilse yeni bir sunucu aç
        val since = if (KaggleServer.isActive(st)) started / 1000 - 12 * 3600 else started / 1000 - 30
        if (!KaggleServer.isActive(st)) KaggleServer.push(cfg)
        var lastStatus = ""
        while (System.currentTimeMillis() - started < 25 * 60_000L) {
            if (client.tryNewServer(since)) {
                restoreVoice(context, client, cfg, progress)
                return client
            }
            val (s, fail) = runCatching { KaggleServer.status(cfg) }.getOrDefault(lastStatus to "")
            if (s in setOf("error", "complete", "cancelAcknowledged") && System.currentTimeMillis() - started > 60_000L) {
                throw IOException("Kaggle'da sunucu açılamadı${if (fail.isNotBlank()) ": $fail" else "."} " +
                    "Kaggle'da 'fstudio-iptv' not defterinin günlüğüne bak.")
            }
            lastStatus = s
            val sec = (System.currentTimeMillis() - started) / 1000
            progress(
                (if (s == "queued") "Kaggle'da sırada bekleniyor" else "Kaggle'da dublaj sunucusu kuruluyor") +
                    " · %d:%02d (ilk açılış 10-15 dk)".format(sec / 60, sec % 60),
            )
            Thread.sleep(10_000)
        }
        throw IOException("Kaggle sunucusu 25 dakikada açılmadı. Biraz sonra tekrar dene.")
    }

    private fun restoreVoice(context: Context, client: DubClient, cfg: DubConfig, progress: (String) -> Unit) {
        val slug = cfg.voice
        if (slug.isBlank()) return
        val newSlug = VoiceCache(context).restore(client, slug, progress)
        if (newSlug != slug) {
            val store = PlaylistStore(context)
            store.setDubConfig(store.dubConfig().copy(voice = newSlug))
        }
    }
}
