package app.accounting.update

import org.json.JSONException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Runs under Robolectric because org.json is a stub on plain JVM. Synthetic release JSON only. */
@RunWith(RobolectricTestRunner::class)
class UpdateReleaseTest {

    @Test
    fun takesTagNotesAndFirstApkAsset() {
        val json = """
            {"tag_name":"v1.2.0","body":"Fixes","html_url":"https://github.com/gregoriocordero/accounting-app-releases/release",
             "assets":[
               {"name":"notes.txt","browser_download_url":"https://github.com/gregoriocordero/accounting-app-releases/notes.txt"},
               {"name":"app-release.apk","browser_download_url":"https://github.com/gregoriocordero/accounting-app-releases/app.apk"}]}
        """.trimIndent()
        val release = UpdateChecker.parseRelease(json)
        assertEquals("v1.2.0", release.tag)
        assertEquals("Fixes", release.notes)
        assertEquals("https://github.com/gregoriocordero/accounting-app-releases/app.apk", release.link)
    }

    @Test
    fun fallsBackToReleasePageWithoutApkAndAcceptsNullBody() {
        val json = """{"tag_name":"v1.2.0","body":null,"html_url":"https://github.com/gregoriocordero/accounting-app-releases/release","assets":[]}"""
        val release = UpdateChecker.parseRelease(json)
        assertEquals("", release.notes)
        assertEquals("https://github.com/gregoriocordero/accounting-app-releases/release", release.link)
    }

    @Test
    fun missingTagIsAnError() {
        assertThrows(JSONException::class.java) {
            UpdateChecker.parseRelease("""{"html_url":"https://github.com/gregoriocordero/accounting-app-releases/release"}""")
        }
    }

    @Test
    fun linkOutsideTheReleasesRepositoryIsRefused() {
        val json = """{"tag_name":"v1.2.0","html_url":"https://github.com/gregoriocordero/accounting-app-releases/release",
            "assets":[{"name":"app.apk","browser_download_url":"https://example.invalid/app.apk"}]}"""
        assertThrows(IllegalArgumentException::class.java) { UpdateChecker.parseRelease(json) }
    }
}
