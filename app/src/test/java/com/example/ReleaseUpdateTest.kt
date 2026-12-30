package com.example

import com.example.model.UpdateInfo
import com.example.utils.AppUpdateManager
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ReleaseUpdateTest {
    @get:Rule val temp = TemporaryFolder()
    private val repo = "abhinandanqe/Socialindia-"
    private val name = "SocialIndia-v12.62.0-code189.apk"
    private val tag = "v12.62.0-c189-b1"
    private val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val manifest = """{"versionCode":189,"versionName":"12.62.0","githubRepo":"$repo",
        "apkAssetName":"$name","notes":"Updated timeline","popupEnabled":true,"mandatory":false}"""
    private val release = """{"tag_name":"$tag","draft":false,"prerelease":false,
        "assets":[{"name":"$name","digest":"sha256:$digest","state":"uploaded","size":3,
        "browser_download_url":"https://github.com/$repo/releases/download/$tag/$name"}]}"""

    @Test fun updateFrom188IncludesNotesAndPreservesAdminPolicy() {
        val parsed = requireNotNull(AppUpdateManager.parseGitHubReleaseJson(release, repo, manifest))
        val effective = requireNotNull(AppUpdateManager.resolveEffectiveUpdate(UpdateInfo(versionCode = 188), parsed, 188))
        assertEquals("Updated timeline", effective.notes)
        assertTrue(effective.popupEnabled && effective.versionCode > 188)
        assertFalse(effective.mandatory)
        assertEquals(digest, effective.apkSha256)
        val disabled = UpdateInfo(versionCode = 189, url = parsed.url, popupEnabled = false)
        val same = requireNotNull(AppUpdateManager.resolveEffectiveUpdate(disabled, parsed, 188))
        assertFalse(same.popupEnabled)
        assertEquals(digest, same.apkSha256)
    }

    @Test fun rejectInconsistentReleaseMetadata() {
        for (invalid in listOf(release.replace("false", "true"), release.replace(digest, "abc"),
            release.replace("github.com", "example.org"), release.replace("uploaded", "new"),
            release.replace("c189", "c190"), release.replace("sha256:$digest", ""))) {
            assertNull(AppUpdateManager.parseGitHubReleaseJson(invalid, repo, manifest))
        }
        for (invalid in listOf(manifest.replace("189", "188"), manifest.replace(repo, "another/repo"),
            manifest.replace(name, "wrong.apk"), "{")) {
            assertNull(AppUpdateManager.parseGitHubReleaseJson(release, repo, invalid))
        }
    }

    @Test fun fileIntegrityBeforeAndAfterRetry() {
        val apk = temp.newFile()
        apk.writeText("ab")
        assertFalse(AppUpdateManager.matchesDigest(apk, digest))
        apk.writeText("abc")
        assertTrue(AppUpdateManager.matchesDigest(apk, digest))
        apk.writeText("abd")
        assertFalse(AppUpdateManager.matchesDigest(apk, digest))
        assertFalse(AppUpdateManager.matchesDigest(apk, ""))
    }
}
