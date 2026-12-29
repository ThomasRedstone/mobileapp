package coredevices.pebble.firmware

import co.touchlab.kermit.Logger
import io.ktor.client.HttpClient
import io.ktor.client.call.NoTransformationFoundException
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.ContentConvertException
import io.rebble.libpebblecommon.connection.FirmwareUpdateCheckResult
import io.rebble.libpebblecommon.services.FirmwareVersion
import io.rebble.libpebblecommon.services.WatchInfo
import kotlinx.io.IOException
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.time.Instant

/**
 * Update check against the public PebbleOS releases, for builds without a Memfault token.
 *
 * Asks for the release which is marked as latest there, not for the highest version: they can
 * differ (v4.30.7 was still marked as latest after v4.48.4 was published).
 */
class GitHubReleases(
    private val httpClient: HttpClient,
) {
    private val logger = Logger.withTag("GitHubReleases")

    suspend fun getLatestFirmware(watch: WatchInfo): FirmwareUpdateCheckResult {
        val release = try {
            val response = httpClient.get(LATEST_RELEASE_URL)
            if (response.status != HttpStatusCode.OK) {
                logger.w { "Error fetching latest release: ${response.status}" }
                return checkFailed()
            }
            response.body<GitHubRelease>()
        } catch (e: IOException) {
            logger.w(e) { "Error fetching latest release: ${e.message}" }
            return checkFailed()
        } catch (e: NoTransformationFoundException) {
            logger.e(e) { "Error reading latest release: ${e.message}" }
            return checkFailed()
        } catch (e: ContentConvertException) {
            logger.e(e) { "Error reading latest release: ${e.message}" }
            return checkFailed()
        }
        val latestVersion = FirmwareVersion.from(
            tag = release.tagName,
            isRecovery = false,
            gitHash = "", // Not in the release
            // Unknown until the file is downloaded. Must not be later than the running firmware's,
            // or the version the watch already has would count as an update.
            timestamp = Instant.DISTANT_PAST,
            isDualSlot = false, // not used from here
            isSlot0 = false, // not used from here
        ) ?: return checkFailed()
        if (!watch.runningFwVersion.isRecovery && latestVersion <= watch.runningFwVersion) {
            logger.d { "No update: latest is ${latestVersion.stringVersion}" }
            return FirmwareUpdateCheckResult.FoundNoUpdate
        }
        // Exact name: "normal_obelix_pvt" is also how the name for the obelix_pvt2 board starts,
        // and the _slot0/_slot1 files hold only half of what the installer chooses from.
        val assetName = "normal_${watch.platform.revision}_${release.tagName}.pbz"
        val asset = release.assets.firstOrNull { it.name == assetName }
        if (asset == null) {
            logger.i { "No $assetName in release ${release.tagName}" }
            return FirmwareUpdateCheckResult.FoundNoUpdate
        }
        return FirmwareUpdateCheckResult.FoundUpdate(
            version = latestVersion,
            url = asset.downloadUrl,
            notes = release.notes.orEmpty(),
        )
    }

    private fun checkFailed() =
        FirmwareUpdateCheckResult.UpdateCheckFailed("Failed to check for PebbleOS update")

    companion object {
        private const val LATEST_RELEASE_URL =
            "https://api.github.com/repos/coredevices/PebbleOS/releases/latest"
    }
}

@Serializable
data class GitHubRelease(
    @SerialName("tag_name")
    val tagName: String,
    @SerialName("body")
    val notes: String? = null,
    val assets: List<GitHubReleaseAsset> = emptyList(),
)

@Serializable
data class GitHubReleaseAsset(
    val name: String,
    @SerialName("browser_download_url")
    val downloadUrl: String,
)
