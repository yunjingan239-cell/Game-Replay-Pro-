package com.example.update

import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GitHubUpdatesTest {
    @get:Rule val folder = TemporaryFolder()

    private val releases = "https://github.com/yunjingan/Game-Replay-Pro-/releases"
    private val url = "$releases/download/v2.1.23/Game-Replay-Pro-2.1.23-optimized.apk"
    private val digest = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val metadata = """{"tag_name":"v2.1.23","draft":false,"prerelease":false,"body":"更新说明",
        "assets":[{"state":"uploaded","name":"Game-Replay-Pro-2.1.23-optimized.apk",
        "size":3,"browser_download_url":"$url","digest":"$digest"}]}"""
    private val release = Release("2.1.23", url, "更新说明", 3L, digest)

    @Test fun numericVersionsAndLegacyTags() {
        assertEquals("2.1.10", newerVersion("v2.1.10", "2.1.9"))
        assertEquals("3.0.0", newerVersion("3.0.0", "2.99.99"))
        assertNull(newerVersion("GameReplayProv1.5", "2.1.22"))
        assertNull(newerVersion("GameReplayPro-v1.3", "1.3.0"))
        assertNull(newerVersion("v2.1.23", "2.1.23"))
        assertThrows(UpdateError::class.java) { newerVersion("v2.1.24-beta", "2.1.23") }
    }

    @Test fun stableReleaseOnly() {
        assertEquals(release, parseRelease(metadata, "2.1.22"))
        assertNull(parseRelease(metadata, "2.1.23"))
        assertNull(parseRelease(metadata, "2.1.24"))
        for (invalid in listOf(
            metadata.replace("false", "true"),
            metadata.replace("uploaded", "starter"),
            metadata.replace("github.com", "github.com.invalid"),
            metadata.replace(digest, "invalid"),
            metadata.replace("\"size\":3", "\"size\":400000000")
        )) assertThrows(UpdateError::class.java) { parseRelease(invalid, "2.1.22") }
    }

    private fun client(answer: (String, Response.Builder) -> Response.Builder) =
        GitHubUpdates(OkHttpClient.Builder().addInterceptor { chain ->
            val request = chain.request()
            val builder = Response.Builder().request(request).protocol(Protocol.HTTP_1_1)
                .message("OK").code(200).body("".toResponseBody())
            answer(request.url.toString(), builder).build()
        })

    @Test fun apiQuotaUsesOfficialRedirect() = runBlocking {
        val service = client { path, response ->
            if (path == "$releases/latest") response.code(302).header("Location", "$releases/tag/v2.1.23")
            else response.code(403)
        }
        assertEquals(Release("2.1.23", url), service.check("2.1.22"))
        assertNull(service.check("2.1.23"))
        assertThrows(UpdateError::class.java) { fromLatestRedirect("https://example.org/tag/v3.0.0", "2.1.23") }
        Unit
    }

    @Test fun validCdnAndDigest() = runBlocking {
        val file = folder.newFile()
        val service = client { path, response ->
            if (path == url) response.code(302).header("Location", "https://release-assets.githubusercontent.com/test")
            else response.body("abc".toResponseBody())
        }
        var percent = 0
        service.download(release, file) { percent = it }
        assertEquals("abc", file.readText())
        assertEquals(100, percent)
    }

    @Test fun followCanonicalRepoRenameWhenRateLimited() = runBlocking {
        val moved = "https://github.com/new-owner/Game-Replay-Pro-/releases"
        val service = client { path, response ->
            when (path) {
                "https://api.github.com/repositories/1416526830/releases/latest" -> response.code(429)
                "$releases/latest" -> response.code(301).header("Location", "$moved/latest")
                "$moved/latest" -> response.code(302).header("Location", "$moved/tag/v2.1.23")
                else -> error("Unexpected URL")
            }
        }
        assertEquals(url.replace(releases, moved), service.check("2.1.22")?.url)
    }

    @Test fun rejectBadDownloads() {
        for (service in listOf(
            client { _, response -> response.code(302).header("Location", "https://example.org/file.apk") },
            client { _, response -> response.code(302).header("Location", "http://release-assets.githubusercontent.com/test") },
            client { _, response -> response.body("abcx".toResponseBody()) },
            client { _, response -> response.body("ab".toResponseBody()) },
            client { _, response -> response.body("xyz".toResponseBody()) },
            client { _, _ -> throw IOException("interrupted") }
        )) assertThrows(IOException::class.java) {
            runBlocking { service.download(release, folder.newFile()) {} }
        }
    }

    @Test fun cancelDoesNotWriteLateResponse() = runBlocking {
        val file = folder.newFile()
        val started = CountDownLatch(1)
        val finish = CountDownLatch(1)
        val service = client { _, response ->
            started.countDown()
            finish.await(5, TimeUnit.SECONDS)
            response.body("abc".toResponseBody())
        }
        val job = launch { service.download(release, file) {} }
        yield()
        assertTrue(started.await(5, TimeUnit.SECONDS))
        job.cancelAndJoin()
        finish.countDown()
        assertTrue(job.isCancelled)
        assertEquals(0, file.length())
    }
}
