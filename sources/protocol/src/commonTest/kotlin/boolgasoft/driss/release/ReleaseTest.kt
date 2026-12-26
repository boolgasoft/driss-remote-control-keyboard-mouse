package boolgasoft.driss.release

import boolgasoft.driss.protocol.ProgramVersion
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ReleaseTest {

    private fun latest(tag: String) = """
        {"tag_name": "$tag", "html_url": "https://example.org/releases/tag/$tag", "draft": false,
         "assets": [
           {"name": "driss-$tag.apk", "size": 2850000, "browser_download_url": "https://example.org/a.apk"},
           {"name": "versions.json", "size": 55, "browser_download_url": "https://example.org/versions.json"}
         ]}
    """.trimIndent()

    @Test
    fun readsTheLatestRelease() {
        val lRelease = Release.parse(latest("2.2"))!!
        assertEquals("2.2", lRelease.tag)
        assertEquals(2, lRelease.release)
        assertEquals(2, lRelease.build)
        assertEquals("https://example.org/releases/tag/2.2", lRelease.pageUrl)
        assertEquals("https://example.org/versions.json", lRelease.asset(Release.VERSIONS_FILE)!!.url)
        assertEquals(2850000L, lRelease.asset("driss-2.2.apk")!!.size)
    }

    @Test
    fun aTrialTagIsNoRelease() {
        assertNull(Release.parse(latest("2.2-rc1")))
        assertFailsWith<IllegalArgumentException> { Release.parse("""{"name": "x"}""") }
    }

    @Test
    fun comparesReleaseAndBuild() {
        val lRelease = Release.parse(latest("2.10"))!!
        assertTrue(lRelease.isNewerThan(ProgramVersion(2, 9, 6, 6)))
        assertTrue(lRelease.isNewerThan(ProgramVersion(1, 30, 6, 6)))
        assertTrue(!lRelease.isNewerThan(ProgramVersion(2, 10, 6, 6)))
        assertTrue(!lRelease.isNewerThan(ProgramVersion(3, 0, 6, 6)))
    }

    @Test
    fun versionsJsonBothWays() {
        val lText = ReleaseVersions.write(ProgramVersion(2, 2, 6, 7))
        val lRead = ReleaseVersions.parse(lText)
        assertEquals("2.2.6.7", lRead.toString())
        assertFailsWith<IllegalArgumentException> { ReleaseVersions.parse("""{"version": "2.2"}""") }
    }

    private val mApp = ProgramVersion(2, 1, 6, 6)
    private val mRelease = Release.parse(latest("2.3"))!!

    @Test
    fun nothingNewer() {
        assertIs<AppUpdateAdvice.None>(AppUpdateAdvice.advise(mApp, null, null, emptyMap()))
        val lSame = Release.parse(latest("2.1"))!!
        assertIs<AppUpdateAdvice.None>(AppUpdateAdvice.advise(mApp, lSame, null, emptyMap()))
    }

    @Test
    fun offeredWhenEveryServerStaysReachable() {
        // the new app speaks 6 to 8: an old server speaking 6 stays reachable
        val lAdvice = AppUpdateAdvice.advise(mApp, mRelease, ProgramVersion(2, 3, 6, 8),
            mapOf("office" to ProgramVersion(2, 0, 5, 6), "living room" to ProgramVersion(2, 3, 6, 8)))
        assertIs<AppUpdateAdvice.Offer>(lAdvice)
    }

    @Test
    fun serversFirstWhenOneWouldBeLost() {
        // two releases behind: the new app no longer speaks protocol 6
        val lAdvice = AppUpdateAdvice.advise(mApp, mRelease, ProgramVersion(2, 3, 7, 8),
            mapOf("office" to ProgramVersion(2, 1, 6, 6), "living room" to ProgramVersion(2, 3, 7, 8),
                "attic" to ProgramVersion(1, 9, 5, 6)))
        assertIs<AppUpdateAdvice.ServersFirst>(lAdvice)
        assertEquals(listOf("attic", "office"), lAdvice.servers.keys.toList())
    }

    @Test
    fun withoutVersionsJsonOlderServersFirst() {
        val lAdvice = AppUpdateAdvice.advise(mApp, mRelease, null,
            mapOf("office" to ProgramVersion(2, 1, 6, 6), "living room" to ProgramVersion(2, 3, 6, 6)))
        assertIs<AppUpdateAdvice.ServersFirst>(lAdvice)
        assertEquals(listOf("office"), lAdvice.servers.keys.toList())
        assertIs<AppUpdateAdvice.Offer>(AppUpdateAdvice.advise(mApp, mRelease, null, emptyMap()))
    }
}
