package com.iptvplayer.app

/** Eski Android TV'ler (7.x ve öncesi) bazı IPTV sunucularının sertifikasını/TLS sürümünü tanımaz: Conscrypt öne alınır. */
object Tls {
    @Volatile private var done = false
    fun install() {
        if (done || android.os.Build.VERSION.SDK_INT >= 26) return
        done = true
        runCatching { java.security.Security.insertProviderAt(org.conscrypt.Conscrypt.newProvider(), 1) }
    }
}
