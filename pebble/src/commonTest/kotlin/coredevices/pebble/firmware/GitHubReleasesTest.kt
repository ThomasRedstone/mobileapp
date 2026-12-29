package coredevices.pebble.firmware

import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import io.rebble.libpebblecommon.connection.FirmwareUpdateCheckResult
import io.rebble.libpebblecommon.metadata.WatchColor
import io.rebble.libpebblecommon.metadata.WatchHardwarePlatform
import io.rebble.libpebblecommon.services.FirmwareVersion
import io.rebble.libpebblecommon.services.WatchInfo
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Instant

class GitHubReleasesTest {
    private val requestedUrls = mutableListOf<String>()

    private fun releases(
        body: String = LATEST_RELEASE,
        status: HttpStatusCode = HttpStatusCode.OK,
        contentType: ContentType = ContentType.Application.Json,
    ) = GitHubReleases(client(MockEngine { request ->
        requestedUrls += request.url.toString()
        respond(body, status, headersOf(HttpHeaders.ContentType, contentType.toString()))
    }))

    private fun client(engine: MockEngine) = HttpClient(engine) {
        install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
    }

    private fun firmware(tag: String, isRecovery: Boolean = false) = FirmwareVersion.from(
        tag = tag,
        isRecovery = isRecovery,
        gitHash = "ABCDEF",
        timestamp = Instant.fromEpochSeconds(1_798_114_533),
        isDualSlot = !isRecovery,
        isSlot0 = !isRecovery,
    )!!

    private fun watch(
        running: FirmwareVersion = firmware("v4.23.0"),
        platform: WatchHardwarePlatform = WatchHardwarePlatform.CORE_OBELIX_PVT,
    ) = WatchInfo(
        runningFwVersion = running,
        recoveryFwVersion = firmware("v4.9.0", isRecovery = true),
        platform = platform,
        bootloaderTimestamp = Instant.DISTANT_PAST,
        board = platform.revision,
        serial = "123456789012",
        btAddress = "B7:B8:CD:5E:F9:F5",
        resourceCrc = 0,
        resourceTimestamp = Instant.DISTANT_PAST,
        language = "en_US",
        languageVersion = 2,
        capabilities = emptySet(),
        isUnfaithful = false,
        healthInsightsVersion = 1,
        javascriptVersion = 1,
        color = WatchColor.ClassicFlyBlue,
    )

    @Test
    fun offersTheFullFileForTheExactBoard() = runTest {
        val update = assertIs<FirmwareUpdateCheckResult.FoundUpdate>(
            releases().getLatestFirmware(watch())
        )
        assertEquals("v4.30.7", update.version.stringVersion)
        assertEquals("$DOWNLOADS/normal_obelix_pvt_v4.30.7.pbz", update.url)
        assertEquals("", update.notes)
        assertEquals(false, update.canDowngrade)
        assertEquals(
            listOf("https://api.github.com/repos/coredevices/PebbleOS/releases/latest"),
            requestedUrls,
        )
    }

    @Test
    fun eachBoardGetsItsOwnFile() = runTest {
        listOf(
            WatchHardwarePlatform.CORE_ASTERIX to "normal_asterix_v4.30.7.pbz",
            WatchHardwarePlatform.CORE_OBELIX_DVT to "normal_obelix_dvt_v4.30.7.pbz",
        ).forEach { (platform, file) ->
            val update = assertIs<FirmwareUpdateCheckResult.FoundUpdate>(
                releases().getLatestFirmware(watch(platform = platform))
            )
            assertEquals("$DOWNLOADS/$file", update.url)
        }
    }

    @Test
    fun boardWithoutAFileIsNotOfferedAnotherBoards() = runTest {
        // The release has files for obelix_dvt and obelix_pvt only
        assertEquals(
            FirmwareUpdateCheckResult.FoundNoUpdate,
            releases().getLatestFirmware(watch(platform = WatchHardwarePlatform.CORE_OBELIX_EVT)),
        )
        val onlyPvt2 = LATEST_RELEASE.replace("normal_obelix_pvt_", "normal_obelix_pvt2_")
        assertEquals(
            FirmwareUpdateCheckResult.FoundNoUpdate,
            releases(onlyPvt2).getLatestFirmware(watch()),
        )
    }

    @Test
    fun sameOrNewerFirmwareHasNoUpdate() = runTest {
        listOf("v4.30.7", "v4.48.4").forEach { running ->
            assertEquals(
                FirmwareUpdateCheckResult.FoundNoUpdate,
                releases().getLatestFirmware(watch(running = firmware(running))),
            )
        }
    }

    @Test
    fun recoveryFirmwareIsAlwaysOfferedTheRelease() = runTest {
        assertIs<FirmwareUpdateCheckResult.FoundUpdate>(
            releases().getLatestFirmware(watch(running = firmware("v4.48.4", isRecovery = true)))
        )
    }

    @Test
    fun releaseNotesAreShown() = runTest {
        val withNotes = LATEST_RELEASE.replace("\"body\": null", "\"body\": \"Fixes\"")
        val update = assertIs<FirmwareUpdateCheckResult.FoundUpdate>(
            releases(withNotes).getLatestFirmware(watch())
        )
        assertEquals("Fixes", update.notes)
    }

    @Test
    fun failuresAreReported() = runTest {
        val offline = GitHubReleases(client(MockEngine { throw IOException("offline") }))
        listOf(
            offline,
            releases("""{"message": "API rate limit exceeded"}""", HttpStatusCode.Forbidden),
            releases("""{"message": "Unexpected"}"""),
            releases("<html></html>", contentType = ContentType.Text.Html),
            releases(LATEST_RELEASE.replace("\"tag_name\": \"v4.30.7\"", "\"tag_name\": \"nightly\"")),
        ).forEach {
            assertIs<FirmwareUpdateCheckResult.UpdateCheckFailed>(it.getLatestFirmware(watch()))
        }
    }
}

private const val DOWNLOADS =
    "https://github.com/coredevices/PebbleOS/releases/download/v4.30.7"

/** Recorded on 29 December 2026, with fewer assets and fields. */
private val LATEST_RELEASE = """
{
  "url": "https://api.github.com/repos/coredevices/PebbleOS/releases/496081069",
  "id": 496081069,
  "tag_name": "v4.30.7",
  "name": "v4.30.7",
  "draft": false,
  "prerelease": false,
  "published_at": "2026-12-24T12:24:35Z",
  "assets": [
${
    listOf(
        "firmware_asterix_v4.30.7.bin",
        "normal_asterix_v4.30.7.pbz",
        "normal_obelix_dvt_v4.30.7.pbz",
        "normal_obelix_dvt_v4.30.7_slot0.pbz",
        "normal_obelix_dvt_v4.30.7_slot1.pbz",
        "normal_obelix_pvt_v4.30.7_slot0.pbz",
        "normal_obelix_pvt_v4.30.7_slot1.pbz",
        "normal_obelix_pvt_v4.30.7.pbz",
        "recovery_asterix_v4.30.7.pbz",
        "recovery_obelix_pvt_v4.30.7.pbz",
    ).joinToString(",\n") {
        """    {"name": "$it", "state": "uploaded", "browser_download_url": "$DOWNLOADS/$it"}"""
    }
}
  ],
  "body": null
}
""".trimIndent()
