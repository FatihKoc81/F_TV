package com.iptvplayer.app.update

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdaterTest {
    private val source = "FatihKoc81/F_TV"
    private fun release(tag: String, apk: String, prerelease: Boolean = false, draft: Boolean = false,
                        url: String = "https://github.com/$source/releases/download/$tag/$apk", size: Long = 2500000) =
        """{"tag_name":"$tag","draft":$draft,"prerelease":$prerelease,"body":"Notlar","assets":[{"name":"$apk","browser_download_url":"$url","size":$size}]}"""

    @Test fun exactChannelsAndAssetsOnly() {
        val f = release("v1.0.42", "F-TV.apk")
        val i = release("ibrahim-v1.0.43", "IBRAHIM.apk")
        val t = release("ftv-test-v1.0.44", "F-TV-Test.apk", prerelease = true)
        assertEquals(42, Updater.parse(f, "F-TV.apk", source)!!.versionCode)
        assertEquals(43, Updater.parse(i, "IBRAHIM.apk", source)!!.versionCode)
        assertEquals(44, Updater.parse(t, "F-TV-Test.apk", source)!!.versionCode)
        assertNull(Updater.parse(f, "IBRAHIM.apk", source))
        assertNull(Updater.parse(i, "F-TV.apk", source))
        assertNull(Updater.parse(t, "F-TV.apk", source))
        assertNull(Updater.parse(release("v1.0.50", "IPTV-Player.apk"), "F-TV.apk", source))
        assertNull(Updater.parse(release("v1.0.50", "F-TV.apk", prerelease = true), "F-TV.apk", source))
        assertNull(Updater.parse(release("ftv-test-v1.0.50", "F-TV-Test.apk"), "F-TV-Test.apk", source))
        assertNull(Updater.parse(release("v1.0.50", "F-TV.apk", draft = true), "F-TV.apk", source))
        assertNull(Updater.parse(release("v1.0.50", "F-TV.apk", size = 0), "F-TV.apk", source))
    }

    @Test fun highestCompleteMatchingReleaseWins() {
        val normal = release("v1.0.800", "F-TV.apk")
        val foreign = release("ibrahim-v1.0.999", "IBRAHIM.apk")
        val incomplete = release("v1.0.999", "x.apk")
        val newerTest = release("ftv-test-v1.0.950", "F-TV-Test.apk", prerelease = true)
        val old = release("v1.0.799", "F-TV.apk")
        assertEquals("v1.0.800", org.json.JSONObject(Updater.pickRelease("[$foreign,$incomplete,$newerTest,$old,$normal]", "", source)!!).getString("tag_name"))
        assertEquals("ibrahim-v1.0.999", org.json.JSONObject(Updater.pickRelease("[$normal,$foreign,$old]", "ibrahim-", source)!!).getString("tag_name"))
        assertEquals("ftv-test-v1.0.950", org.json.JSONObject(Updater.pickRelease("[$normal,$foreign,$newerTest]", Updater.TEST_PREFIX, source)!!).getString("tag_name"))
        assertNull(Updater.pickRelease("[$normal]", "ibrahim-", source))
        assertNull(Updater.versionFromTag("fake-42"))
        assertNull(Updater.versionFromTag("v1.0.42-junk"))
    }

    @Test fun urlAndRedirectMustStayTrusted() {
        val tag = "v1.0.42"; val apk = "F-TV.apk"
        val link = "https://github.com/$source/releases/download/$tag/$apk"
        assertTrue(Updater.isTrustedAsset(link, source, tag, apk))
        for (bad in listOf(link.replace("https:", "http:"), link.replace("github.com", "evil.github.com"),
                link.replace(source, "someone/else"), link.replace(apk, "IBRAHIM.apk"), link + "?redirect=evil", link.replace("github.com", "evil@github.com"))) {
            assertFalse(bad, Updater.isTrustedAsset(bad, source, tag, apk))
            assertNull(Updater.parse(release(tag, apk, url = bad), apk, source))
        }
        assertTrue(Updater.isTrustedRedirect("https://release-assets.githubusercontent.com/github-production-release-asset/a?token=test"))
        assertFalse(Updater.isTrustedRedirect("http://release-assets.githubusercontent.com/a"))
        assertFalse(Updater.isTrustedRedirect("https://release-assets.githubusercontent.com.evil/a"))
    }

    @Test fun samePackageExactNewerVersionAndSignerNeeded() {
        val good = setOf("signer-a")
        fun compatible(p: String = "com.iptvplayer.app", v: Long = 42, cert: Set<String> = good, expected: Long? = 42) =
            Updater.compatible("com.iptvplayer.app", 41, good, p, v, cert, expected)
        assertTrue(compatible())
        assertFalse(compatible(p = "com.iptvplayer.ibrahim"))
        assertFalse(compatible(v = 41))
        assertFalse(compatible(v = 43))
        assertFalse(compatible(cert = emptySet()))
        assertFalse(compatible(cert = setOf("signer-b")))
        assertFalse(compatible(cert = setOf("signer-a", "signer-b")))
    }
}
