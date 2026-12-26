package com.iptvplayer.app.data

import java.io.DataInputStream
import java.io.DataOutputStream

/**
 * Film/dizi kayıtlarını diske yazıp hızlı okur (sahip 2026-12-24: TV'de açılış). Java serileştirmesinden ve JSON'dan kat kat hızlıdır;
 * tür, dil gibi sık yinelenen kısa metinler bellekte tek kopya tutulur. Alan eklenirse [VERSION] artırılır, eski dosya yok sayılır.
 */
object ChannelCodec {
    const val VERSION = 1

    class Writer(private val o: DataOutputStream) {
        fun text(s: String) {
            val b = s.toByteArray(Charsets.UTF_8); o.writeInt(b.size); o.write(b)
        }
        fun list(l: List<Channel>) { o.writeInt(l.size); l.forEach(::channel) }

        fun channel(c: Channel) {
            val opt = arrayOf(c.logo, c.tvgId, c.userAgent, c.referrer, c.language, c.description, c.kind, c.backdrop, c.originalName, c.age, c.platforms)
            val nums = arrayOf(c.year, c.votes, c.runtime, c.seasons, c.episodes)
            val lists = arrayOf(c.alternatives, c.genres, c.cast, c.directors)
            var m = 0
            opt.forEachIndexed { i, v -> if (v != null) m = m or (1 shl i) }
            nums.forEachIndexed { i, v -> if (v != null) m = m or (1 shl (11 + i)) }
            lists.forEachIndexed { i, v -> if (v.isNotEmpty()) m = m or (1 shl (16 + i)) }
            if (c.rating != null) m = m or (1 shl 20)
            if (c.score != null) m = m or (1 shl 21)
            if (c.views != null) m = m or (1 shl 22)
            if (c.logoAlt != null) m = m or (1 shl 23) // 1.0.377: eski dosyalarda bu işaret yoktur, aynen okunur
            o.writeInt(m); text(c.name); text(c.url); text(c.group)
            opt.forEach { v -> v?.let(::text) }
            nums.forEach { v -> v?.let(o::writeInt) }
            lists.forEach { v -> if (v.isNotEmpty()) { o.writeInt(v.size); v.forEach(::text) } }
            c.rating?.let(o::writeDouble); c.score?.let(o::writeDouble); c.views?.let(o::writeLong); c.logoAlt?.let(::text)
        }
    }

    class Reader(private val i: DataInputStream) {
        private var buf = ByteArray(1024)
        private val shared = HashMap<String, String>()

        fun text(): String {
            val n = i.readInt()
            require(n in 0..5_000_000) { "bozuk kayıt" }
            if (buf.size < n) buf = ByteArray(n * 2)
            i.readFully(buf, 0, n)
            return String(buf, 0, n, Charsets.UTF_8)
        }
        private fun short() = text().let { s -> shared.getOrPut(s) { s } }
        fun count(): Int = i.readInt().also { require(it in 0..2_000_000) { "bozuk kayıt" } }
        fun list(): List<Channel> { val n = count(); val l = ArrayList<Channel>(n); repeat(n) { l += channel() }; return l }

        fun channel(): Channel {
            val m = i.readInt()
            fun has(b: Int) = m and (1 shl b) != 0
            val name = text(); val url = text(); val group = short()
            val opt = arrayOfNulls<String>(11)
            for (k in 0 until 11) if (has(k)) opt[k] = if (k == 4 || k == 6 || k == 9 || k == 10) short() else text()
            val num = arrayOfNulls<Int>(5)
            for (k in 0 until 5) if (has(11 + k)) num[k] = i.readInt()
            val lists = Array(4) { k -> if (has(16 + k)) List(count()) { if (k == 0) text() else short() } else emptyList() }
            val rating = if (has(20)) i.readDouble() else null
            val score = if (has(21)) i.readDouble() else null
            val views = if (has(22)) i.readLong() else null
            val logoAlt = if (has(23)) text() else null
            return Channel(name = name, url = url, logo = opt[0], group = group, tvgId = opt[1], userAgent = opt[2], referrer = opt[3],
                alternatives = lists[0], year = num[0], rating = rating, votes = num[1], views = views, language = opt[4], description = opt[5],
                kind = opt[6], backdrop = opt[7], score = score, originalName = opt[8], genres = lists[1], runtime = num[2], cast = lists[2],
                directors = lists[3], age = opt[9], seasons = num[3], platforms = opt[10], episodes = num[4], logoAlt = logoAlt)
        }
    }
}
