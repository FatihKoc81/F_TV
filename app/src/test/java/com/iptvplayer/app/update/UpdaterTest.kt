package com.iptvplayer.app.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class UpdaterTest {
    @Test
    fun parsesGithubRelease() {
        val json = """{"tag_name":"v1.0.42","body":"Yeni özellikler","assets":[
            {"name":"notes.txt","browser_download_url":"https://x/notes.txt","size":10},
            {"name":"IPTV-Player.apk","browser_download_url":"https://github.com/o/r/releases/download/v1.0.42/IPTV-Player.apk","size":2500000}]}"""
        val u = Updater.parse(json, "F-TV.apk")!!
        assertEquals(42, u.versionCode)
        assertEquals("1.0.42", u.versionName)
        assertEquals(2500000L, u.sizeBytes)
        assertEquals("https://github.com/o/r/releases/download/v1.0.42/IPTV-Player.apk", u.apkUrl)
    }

    @Test
    fun parsesGitlabRelease() {
        val json = """{"tag_name":"v1.0.9","description":"Notlar","assets":{"count":2,"sources":[],"links":[
            {"name":"IPTV-Player.apk","url":"https://gitlab.com/g/p/-/package_files/1/download","direct_asset_url":"https://gitlab.com/g/p/-/releases/v1.0.9/downloads/IPTV-Player.apk"}]}}"""
        val u = Updater.parse(json)!!
        assertEquals(9, u.versionCode)
        assertEquals("https://gitlab.com/g/p/-/releases/v1.0.9/downloads/IPTV-Player.apk", u.apkUrl)
        assertEquals("https://gitlab.com/api/v4/projects/g%2Fp/releases/permalink/latest", Updater.latestUrl("https://gitlab.com/g/p"))
    }

    @Test
    fun buildsApiUrls() {
        assertEquals("https://codeberg.org/api/v1/repos/ali/iptv/releases/latest", Updater.latestUrl("https://codeberg.org/ali/iptv/"))
        assertEquals("https://api.github.com/repos/ali/iptv/releases/latest", Updater.latestUrl("ali/iptv"))
        assertEquals("https://api.github.com/repos/ali/iptv/releases/latest", Updater.latestUrl("github.com/ali/iptv"))
    }

    @Test
    fun noApkMeansNoUpdate() {
        assertNull(Updater.parse("""{"tag_name":"v1.0.3","assets":[]}"""))
        assertEquals(7, Updater.versionFromTag("v1.0.7"))
    }

    @Test
    fun picksOwnApkFromSharedRelease() {
        val json = """{"tag_name":"v1.0.90","assets":[
            {"name":"F-TV.apk","browser_download_url":"https://x/F-TV.apk","size":1},
            {"name":"IBRAHIM.apk","browser_download_url":"https://x/IBRAHIM.apk","size":2}]}"""
        assertEquals("https://x/F-TV.apk", Updater.parse(json, "F-TV.apk")!!.apkUrl)
        assertEquals("https://x/IBRAHIM.apk", Updater.parse(json, "IBRAHIM.apk")!!.apkUrl)
        assertNull(Updater.parse("""{"tag_name":"v1.0.5","assets":[{"name":"F-TV.apk","browser_download_url":"https://x/a.apk"}]}""", "IBRAHIM.apk"))
    }

    @Test
    fun picksIbrahimReleaseFromList() {
        val list = """[{"tag_name":"v1.0.200","assets":[]},{"tag_name":"ibrahim-v1.0.180","assets":[]},{"tag_name":"ibrahim-v1.0.175","assets":[]}]"""
        val r = Updater.pickRelease(list, "ibrahim-")!!
        assertEquals(180, Updater.versionFromTag(org.json.JSONObject(r).getString("tag_name")))
        assertNull(Updater.pickRelease("""[{"tag_name":"v1.0.200"}]""", "ibrahim-"))
        assertEquals("https://api.github.com/repos/a/b/releases?per_page=30", Updater.listUrl("a/b"))
    }

    @Test fun testUygulamasiYalnizOnSurumleriGorur() {
        val list = """[{"tag_name":"v1.0.999"},{"tag_name":"ftv-test-v1.0.998","prerelease":false},{"tag_name":"ftv-test-v1.0.363","prerelease":true}]"""
        assertEquals("ftv-test-v1.0.363", org.json.JSONObject(Updater.pickRelease(list, Updater.TEST_PREFIX)!!).getString("tag_name"))
    }
}
