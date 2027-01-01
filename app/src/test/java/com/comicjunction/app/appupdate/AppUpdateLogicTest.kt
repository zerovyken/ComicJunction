package com.comicjunction.app.appupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AppUpdateLogicTest {

    private fun sampleInfo(
        versionName: String = "3.1.0",
        versionCode: Int = 45,
        isPrerelease: Boolean = false,
        isMandatory: Boolean = false,
        minSupportedVersionCode: Int = 0
    ) = AppUpdateInfo(
        versionName = versionName,
        versionCode = versionCode,
        apkUrl = "https://github.com/zerovyken/ComicJunction/releases/download/v$versionName/ComicJunction-v$versionName-release.apk",
        sha256 = "0".repeat(64),
        isPrerelease = isPrerelease,
        isMandatory = isMandatory,
        minSupportedVersionCode = minSupportedVersionCode
    )

    @Test
    fun compareSemVer_handlesPrefixesMultiDigitsAndPrereleases() {
        assertTrue(AppUpdateRules.compareSemVer("3.0.0", "2.7.3-beta") > 0)
        assertTrue(AppUpdateRules.compareSemVer("3.0.10", "3.0.2") > 0)
        assertTrue(AppUpdateRules.compareSemVer("v3.0.0", "3.0.0-beta") > 0)
        assertEquals(0, AppUpdateRules.compareSemVer("v3.0.0", "3.0.0"))
        assertTrue(AppUpdateRules.compareSemVer("2.9.9", "3.0.0") < 0)
    }

    @Test
    fun urlAllowlist_acceptsOnlyHttpsGitHubHosts() {
        assertTrue(AppUpdateRules.isValidUpdateUrl("https://raw.githubusercontent.com/zerovyken/ComicJunction/main/version.json"))
        assertTrue(AppUpdateRules.isValidUpdateUrl("https://github.com/zerovyken/ComicJunction/releases/download/v3.0.0/app.apk"))
        assertTrue(AppUpdateRules.isValidUpdateUrl("https://objects.githubusercontent.com/foo/bar.apk"))
        assertTrue(AppUpdateRules.isValidUpdateUrl("https://release-assets.githubusercontent.com/foo/bar.apk"))
        assertFalse(AppUpdateRules.isValidUpdateUrl("http://github.com/zerovyken/ComicJunction/releases/latest"))
        assertFalse(AppUpdateRules.isValidUpdateUrl("https://evil.example.com/app.apk"))
        assertFalse(AppUpdateRules.isValidUpdateUrl("https://github.com.evil.example.com/app.apk"))
        assertFalse(AppUpdateRules.isValidUpdateUrl(""))
    }

    @Test
    fun sha256ValidationAndHashing_workAccurately() {
        assertTrue(AppUpdateRules.isValidSha256("a".repeat(64)))
        assertTrue(AppUpdateRules.isValidSha256("ABCDEF0123456789".repeat(4)))
        assertFalse(AppUpdateRules.isValidSha256("a".repeat(63)))
        assertFalse(AppUpdateRules.isValidSha256("g".repeat(64)))

        val tmp = File.createTempFile("cj-hash-test", ".bin")
        try {
            tmp.writeBytes("comicjunction".toByteArray(Charsets.UTF_8))
            assertEquals(
                "5a7df8bf2e079885152966635030714b8777791a3e610618020a3c855ebcc3aa",
                AppUpdateDownloader.computeSha256Hex(tmp)
            )
        } finally {
            tmp.delete()
        }
    }

    @Test
    fun evaluate_respectsBetaSkipMandatoryAndManualBypass() {
        // Newer beta filtered out when includeBeta = false
        val beta = sampleInfo(versionName = "3.1.0-beta", versionCode = 45)
        assertEquals(
            UpdateDecision.SKIPPED_PRERELEASE,
            AppUpdateRules.evaluate(beta, 44, "3.0.0", includeBeta = false, skippedVersionCode = 0, skippedVersionName = "", manual = false).decision
        )
        assertEquals(
            UpdateDecision.SHOW_UPDATE,
            AppUpdateRules.evaluate(beta, 44, "3.0.0", includeBeta = true, skippedVersionCode = 0, skippedVersionName = "", manual = false).decision
        )

        // Skipped version suppressed on auto-check, shown on manual check
        val stable = sampleInfo(versionName = "3.1.0", versionCode = 45)
        assertEquals(
            UpdateDecision.SKIPPED_BY_USER,
            AppUpdateRules.evaluate(stable, 44, "3.0.0", includeBeta = false, skippedVersionCode = 45, skippedVersionName = "3.1.0", manual = false).decision
        )
        assertEquals(
            UpdateDecision.SHOW_UPDATE,
            AppUpdateRules.evaluate(stable, 44, "3.0.0", includeBeta = false, skippedVersionCode = 45, skippedVersionName = "3.1.0", manual = true).decision
        )

        // Mandatory update overrides skip & beta
        val mandatory = sampleInfo(versionName = "3.1.0", versionCode = 45, minSupportedVersionCode = 45)
        val eval = AppUpdateRules.evaluate(mandatory, 44, "3.0.0", includeBeta = false, skippedVersionCode = 45, skippedVersionName = "3.1.0", manual = false)
        assertEquals(UpdateDecision.SHOW_UPDATE, eval.decision)
        assertTrue(eval.isMandatory)

        // Same version is up to date
        assertEquals(
            UpdateDecision.UP_TO_DATE,
            AppUpdateRules.evaluate(sampleInfo("3.0.0", 44), 44, "3.0.0", includeBeta = true, skippedVersionCode = 0, skippedVersionName = "", manual = true).decision
        )
    }

    @Test
    fun cooldown_enforcesTwentyFourHourWindow() {
        val now = 1_700_000_000_000L
        assertTrue(AppUpdateRules.isCooldownElapsed(0L, now))
        assertFalse(AppUpdateRules.isCooldownElapsed(now - 10_000L, now))
        assertTrue(AppUpdateRules.isCooldownElapsed(now - AppUpdateConstants.CHECK_COOLDOWN_MS, now))
        assertTrue(AppUpdateRules.isCooldownElapsed(now + 5_000L, now))
    }
}
