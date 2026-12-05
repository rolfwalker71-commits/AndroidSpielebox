package ch.rolfwalker.spielebox.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ReleaseTest {
    private fun json(vararg assets: String) = """{"tag_name":"v0.3.0","name":"Spielebox 0.3.0","body":"Neu","published_at":"2026-12-05T10:00:00Z",
        "assets":[${assets.joinToString(",") { """{"name":"$it","size":123,"browser_download_url":"https://example.test/$it"}""" }}]}"""

    @Test
    fun readsVersionCodeFromApkName() {
        val r = parseRelease(json("icon.png", "Spielebox-0.3.0-2026120502.apk"))!!
        assertEquals(2026120502L, r.versionCode)
        assertEquals("https://example.test/Spielebox-0.3.0-2026120502.apk", r.apkUrl)
        assertEquals("Spielebox 0.3.0", r.name)
        assertEquals(123L, r.size)
    }

    @Test
    fun ignoresReleasesWithoutMatchingApk() {
        assertNull(parseRelease(json("icon.png", "Spielebox-0.2.0.apk")))
        assertNull(parseRelease(json("Andere-1.0-2026120502.apk")))
        assertNull(parseRelease("""{"message":"Not Found"}"""))
    }
}
