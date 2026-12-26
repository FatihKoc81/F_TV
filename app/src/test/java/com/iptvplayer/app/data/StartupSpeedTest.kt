package com.iptvplayer.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.util.zip.GZIPInputStream

/** Açılış hızlandırması (sahip 2026-12-24) eski sonuçları değiştirmemeli: yeni kod gerçek paketteki 18 bin kayıtta eskisiyle karşılaştırılır. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupSpeedTest {
    private val pack = listOf(File("../paketler/stream.json.gz"), File("paketler/stream.json.gz")).first { it.exists() }
    private val all by lazy {
        StreamSource.parse(GZIPInputStream(pack.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) }) + StreamSource.meta
    }

    // 1.0.367'deki regex'li hâl
    private val year = Regex("\\(?\\b(19|20)\\d{2}\\b\\)?")
    private val tags = Regex("(?iu)\\b(tr|türkçe|dublaj|altyazı|altyazılı|hd|fhd|uhd|4k|1080p|720p)\\b", RegexOption.IGNORE_CASE)
    private fun oldKey(n: String) = M3uParser.cleanName(n).replace(year, "").replace(tags, "")
        .lowercase(java.util.Locale("tr")).filter { it.isLetterOrDigit() }

    @Test fun titleKeyMatchesOldOne() {
        val names = all.flatMap { listOfNotNull(it.name, it.originalName) }.filter { n -> n.all { it.code < 0x250 } } +
            listOf("Coco (2017)", "Dune 2 TR DUBLAJ 1080p", "Kanal D HD", "1917", "2012", "Blade Runner 2049", "Trafik", "TRON", "IŞIK [Geo-blocked]", "4K Film (1080p)", "")
        val diff = names.filter { TitleKey.of(it) != oldKey(it) }
        assertTrue("${diff.size} / ${names.size} farklı: ${diff.take(10).map { "$it → ${TitleKey.of(it)} | ${oldKey(it)}" }}", diff.isEmpty())
    }

    @Test fun adultAndSteamyFiltersMissNothing() {
        val adult = Regex("(?i)(\\bxxx\\b|\\badults?\\b|for adults|\\+18|18\\+|\\bporn|\\beroti[ck]|yeti[şs]kin|\\bnsfw\\b|\\bplayboy\\b|\\bhustler\\b|\\bbrazzers\\b|\\bpenthouse\\b|\\bredlight\\b|\\bprivate\\s*(tv|gold)\\b)")
        val extra = listOf("XXX Gece", "For ADULTS only", "Yetişkin +18", "18+ Sinema", "Playboy TV", "Private Gold", "Erotik Film", "PORN", "Kanal 18")
            .map { Channel(name = it, url = "u") }
        for (c in all + extra) assertEquals(c.name, adult.containsMatchIn(c.group) || adult.containsMatchIn(c.name), Adult.isAdult(c))
        val steamy = Regex("(?i)(\\bsex|\\bseks(?!en)|erot|cinsel|sexual|sensual|şehvet|\\blust\\b|seduc|baştan çıkar|fifty shades|grinin elli|365 (days|gün)|nymphomaniac|\\banora\\b|strip(per|tiz)|\\bescort|fahişe|gigolo|jigolo|swinger|kama ?sutra|tutkulu bir ilişki|yasak (aşk|ilişki))")
        val age = Regex("(?i)^(18\\+?|r18|nc-17|x)$")
        var hits = 0
        for (c in all) {
            val old = (listOf(c.group, c.name, c.originalName.orEmpty(), c.description.orEmpty()) + c.genres).any { steamy.containsMatchIn(it) } ||
                (age.matches(c.age?.trim() ?: "") && c.genres.any { it.startsWith("Romant", ignoreCase = true) })
            assertEquals(c.name, old, Adult.isSteamy(c)); if (old) hits++
        }
        assertTrue("örnekte hiç eşleşme yok, test bir şey ölçmüyor", hits > 20)
    }

    @Test fun attributesMatchOldRegex() {
        val rx = Regex("""([A-Za-z0-9_-]+)\s*=\s*"([^"]*)"""")
        val lines = listOf("-1 tvg-id=\"a.tr\" tvg-logo = \"http://x/y=1&z=2.png\" Group-Title=\"Film • TR ⇒ Aksiyon\" boş=\"\"",
            "-1 kind=\"movie\" year=\"2020\" rating=\"3.4\"", "-1", "-1 x=\"yarım", "-1 =\"adsız\" b=\"2\"", "\"a\" c=\"d\"", "-1 a=b c=\"d e\"f=\"g\"", "-1 desc=\"a = b\" k=\"v\"")
        for (l in lines) assertEquals(l, rx.findAll(l).associate { it.groupValues[1].lowercase() to it.groupValues[2].trim() }, M3uParser.attributes(l))
    }

    /** 1.0.377 yedek afişi ekledi: eski dosyalar (işaretsiz) aynen okunur, sürüm artmadığı için güncellemeden sonra açılış yavaşlamaz. */
    @Test fun spareLogoSurvivesAndOldRecordsStillRead() {
        assertEquals(1, ChannelCodec.VERSION)
        val list = listOf(Channel(name = "Bir", url = "u1", logo = "https://k/1.jpg", logoAlt = "http://iptv/1.jpg", views = 5L), Channel(name = "İki", url = "u2", logo = "l"))
        val b = ByteArrayOutputStream(); DataOutputStream(b).use { ChannelCodec.Writer(it).list(list) }
        assertEquals(list, ChannelCodec.Reader(DataInputStream(ByteArrayInputStream(b.toByteArray()))).list())
    }

    @Test fun codecKeepsEveryField() {
        val full = Channel("Ad ışğ 🎬", "http://u", "l", "g", "id", "ua", "ref", listOf("a", "b"), 2001, 4.5, 0, 99L, "tr", "uzun ".repeat(20_000), "movie",
            "bd", 7.7, "Org", listOf("Dram", "Suç"), 120, listOf("O"), listOf("Y"), "18+", 3, "Netflix", 42)
        val list = listOf(full, Channel("x", "y")) + all
        val b = ByteArrayOutputStream(); DataOutputStream(b).use { ChannelCodec.Writer(it).list(list) }
        assertEquals(list, ChannelCodec.Reader(DataInputStream(ByteArrayInputStream(b.toByteArray()))).list())
    }

    @Test fun fastPackEqualsJsonPack() {
        val dir = File(System.getProperty("java.io.tmpdir"), "ftv-paket-${System.nanoTime()}").apply { mkdirs() }
        val f = File(dir, "stream.json.gz"); pack.copyTo(f)
        val items = StreamSource.parse(GZIPInputStream(f.inputStream()).use { it.readBytes().toString(Charsets.UTF_8) }); val meta = StreamSource.meta
        assertTrue(items.size > 1000 && meta.size > 1000)
        assertNull(StreamSource.readFast(f))
        StreamSource.convert(f, File(dir, "stream.bin"))
        assertEquals(items, StreamSource.readFast(f)); assertEquals(meta, StreamSource.meta)
        f.setLastModified(f.lastModified() - 5000)               // paket yenilendi: eski hızlı kopya kullanılmaz
        assertNull(StreamSource.readFast(f))
        dir.deleteRecursively()
    }
}
